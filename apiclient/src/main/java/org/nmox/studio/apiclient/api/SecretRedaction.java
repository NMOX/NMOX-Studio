package org.nmox.studio.apiclient.api;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Base64;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import org.nmox.studio.apiclient.model.ApiModel.AuthType;
import org.nmox.studio.apiclient.model.ApiModel.Pair;
import org.nmox.studio.apiclient.model.ApiModel.Request;

/**
 * Takes a send's secret values back out of text that is about to be shown,
 * logged or disclosed.
 *
 * <p><b>Twice a list of forms lost.</b> The first cut replaced the raw value
 * and its {@code URLEncoder} form; a review found {@code base64(user:value)},
 * JSON escapes and lower-case percent escapes coming through. The second
 * listed those, and the next review found what an HONEST server does with a
 * request: it form-decodes a query ({@code abc+def} comes back
 * {@code abc def}), and its JSON library writes {@code \u002B}, {@code \u003d},
 * {@code \u00C9}, or its template writes {@code &#43;} and {@code &#x2B;}.
 * Each was one more string nobody had listed.
 *
 * <p>So two things changed. <b>What leaves by default</b> no longer depends
 * on this class at all: a response to a request that used a secret is
 * disclosed as its status and header NAMES only ({@link Withheld#BY_DEFAULT},
 * {@link ResponseDisclosure}), and the body goes only after the person has
 * read exactly what would be sent. <b>And the search is a matcher, not a
 * list</b>: a value is looked for character by character, and each character
 * may stand in the text as itself or as any of
 * <ul>
 * <li>{@code \}{@code uXXXX} in either hex case (a surrogate pair for a
 *     character beyond the BMP), {@code \xHH}, and the JSON short escapes
 *     including {@code \/};</li>
 * <li>{@code %HH} of its UTF-8 bytes in either case, and {@code +} for a
 *     space;</li>
 * <li>an HTML numeric entity, decimal or hex, and {@code &amp; &lt; &gt;
 *     &quot; &apos;}.</li>
 * </ul>
 * What is searched for is the value, the value trimmed, the value
 * percent-decoded and form-decoded (what a server holds after reading it
 * from a query or a form), each of those in the four base64 alphabets, and
 * every text of the request a secret was substituted into, as it went on
 * the wire.
 *
 * <p><b>What it still cannot do</b>, and says: a form made by encoding twice
 * ({@code %252B}), a value split across lines, a value inside a larger
 * base64 blob, a hash of it, or anything a server derives. A value shorter
 * than {@link #MIN_LENGTH} characters, in any of its decoded forms, cannot
 * be told from ordinary text; a response that is not text cannot be
 * searched. In those two cases the body cannot be included at all.
 */
public final class SecretRedaction {

    /** Below this a value is not searched for: it would match ordinary text. */
    public static final int MIN_LENGTH = 8;

    /** A wire form is only worth searching for below this size; a larger body is covered by its values. */
    private static final int MAX_WIRE_FORM = 64 * 1024;

    /** What a request's own Auth-tab credential is replaced by: it has no name to be put back to. */
    static final String TOKEN_PLACEHOLDER = "[this request's token or password]";

    static final String WITHHELD = "failed (the message is withheld: it may quote a secret variable"
            + " whose value is too short to tell from ordinary text)";

    /** What {@link #disclosable} holds back, and whether the person may add it. */
    public enum Withheld {
        /** No secret variable was used: the response goes as it always did. */
        NOTHING,
        /**
         * A secret variable was used. By default only the status and the
         * header names go; the response carried here is the redacted one
         * the person may read and choose to include.
         */
        BY_DEFAULT,
        /** A secret this send used is shorter than {@link #MIN_LENGTH}: the response cannot be included. */
        SHORT_SECRET,
        /** The response is not text: it cannot be included. */
        NOT_TEXT;

        /** True when the person may read the redacted response and include it. */
        public boolean mayInclude() {
            return this == BY_DEFAULT;
        }
    }

    /**
     * What may leave the machine.
     *
     * @param response for {@link Withheld#NOTHING} and {@link
     *        Withheld#BY_DEFAULT} the response with every recognised form of
     *        a secret put back to its name; otherwise one with no headers
     *        and no body
     * @param headerNames the response's header names (never their values),
     *        which is all of the headers that goes by default
     */
    public record Disclosable(ApiResponse response, Withheld withheld, List<String> headerNames) {

        public Disclosable(ApiResponse response, Withheld withheld) {
            this(response, withheld, response == null ? List.of() : List.copyOf(response.headers().keySet()));
        }
    }

    /** One thing to look for, as code points, and what it is replaced by. */
    private record Needle(int[] points, String with) {
    }

    /** Longest first. */
    private final List<Needle> needles = new ArrayList<>();
    private final List<String> shortValues = new ArrayList<>();
    /** True when a secret VARIABLE was used: what makes a response names-only by default. */
    private final boolean secrets;
    /** Characters a match can start with, below 128; {@code other} holds the rest. */
    private final boolean[] first = new boolean[128];
    private final Set<Integer> firstOther = new HashSet<>();

    private SecretRedaction(boolean secrets) {
        this.secrets = secrets;
    }

    /**
     * @param request the request as it was sent, or null when only the
     *        values' own forms are wanted (a refusal before anything was built)
     */
    public static SecretRedaction of(SecretVariables.Resolved resolved, Request request) {
        Map<String, String> values = resolved == null ? Map.of() : resolved.secretValues();
        SecretRedaction r = new SecretRedaction(!values.isEmpty());
        Map<String, String> found = new LinkedHashMap<>();
        values.forEach((name, value) -> {
            if (value == null || value.isEmpty()) {
                return;
            }
            List<String> bases = bases(value);
            for (String base : bases) {
                if (base.length() < MIN_LENGTH) {
                    r.shortValues.add(base);
                }
            }
            if (value.trim().length() < MIN_LENGTH) {
                return;
            }
            for (String base : bases) {
                if (base.length() >= MIN_LENGTH) {
                    addValue(found, base, "{{" + name + "}}");
                }
            }
        });
        if (request != null && resolved != null && r.shortValues.isEmpty()) {
            if (!values.isEmpty()) {
                wireForms(request, resolved, found);
            }
            tokenForms(request, resolved, found);
        }
        found.forEach((text, with) -> {
            if (text.length() >= MIN_LENGTH && !text.equals(with)) {
                r.needles.add(new Needle(text.codePoints().toArray(), with));
            }
        });
        r.needles.sort((a, b) -> Integer.compare(b.points().length, a.points().length));
        for (Needle n : r.needles) {
            int cp = n.points()[0];
            if (cp < 128) {
                r.first[cp] = true;
            } else {
                r.firstOther.add(cp);
            }
        }
        if (!r.needles.isEmpty()) {
            // any character may arrive as an escape, a percent byte or an entity
            r.first['\\'] = true;
            r.first['%'] = true;
            r.first['&'] = true;
            r.first['+'] = true;
        }
        return r;
    }

    /** True when this send used a secret too short to search for, as typed or as a server would decode it. */
    public boolean hasShortSecret() {
        return !shortValues.isEmpty();
    }

    // ---- what is looked for ----

    /**
     * The texts one value is known by: as typed, trimmed (a Bearer token is
     * trimmed before it is sent), and as a server holds it after reading it
     * out of a query or a form, where {@code +} is a space and {@code %2F}
     * is a slash.
     */
    static List<String> bases(String value) {
        List<String> out = new ArrayList<>();
        for (String v : new String[]{value, value.trim()}) {
            for (String form : new String[]{v, decode(v, false), decode(v, true)}) {
                if (!form.isEmpty() && !out.contains(form)) {
                    out.add(form);
                }
            }
        }
        return out;
    }

    /** Percent-decoding that never fails: a {@code %} that starts no escape stays as it is. */
    static String decode(String value, boolean plusIsSpace) {
        if (value.indexOf('%') < 0 && !(plusIsSpace && value.indexOf('+') >= 0)) {
            return value;
        }
        java.io.ByteArrayOutputStream bytes = new java.io.ByteArrayOutputStream(value.length());
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            int hi = c == '%' && i + 2 < value.length() ? hex(value.charAt(i + 1)) : -1;
            int lo = hi >= 0 ? hex(value.charAt(i + 2)) : -1;
            if (hi >= 0 && lo >= 0) {
                bytes.write(hi * 16 + lo);
                i += 2;
            } else if (c == '+' && plusIsSpace) {
                bytes.write(' ');
            } else {
                byte[] utf8 = String.valueOf(c).getBytes(StandardCharsets.UTF_8);
                if (Character.isHighSurrogate(c) && i + 1 < value.length()) {
                    utf8 = value.substring(i, i + 2).getBytes(StandardCharsets.UTF_8);
                    i++;
                }
                bytes.write(utf8, 0, utf8.length);
            }
        }
        String decoded = bytes.toString(StandardCharsets.UTF_8);
        // bytes that are not UTF-8 decode to U+FFFD: not a form a server would echo as text
        return decoded.indexOf('\uFFFD') >= 0 && value.indexOf('\uFFFD') < 0 ? value : decoded;
    }

    private static int hex(char c) {
        return c >= '0' && c <= '9' ? c - '0' : c >= 'a' && c <= 'f' ? c - 'a' + 10
                : c >= 'A' && c <= 'F' ? c - 'A' + 10 : -1;
    }

    /** One text and its four base64 spellings. */
    private static void addValue(Map<String, String> found, String text, String with) {
        found.putIfAbsent(text, with);
        byte[] bytes = text.getBytes(StandardCharsets.UTF_8);
        found.putIfAbsent(Base64.getEncoder().encodeToString(bytes), with);
        found.putIfAbsent(Base64.getEncoder().withoutPadding().encodeToString(bytes), with);
        found.putIfAbsent(Base64.getUrlEncoder().encodeToString(bytes), with);
        found.putIfAbsent(Base64.getUrlEncoder().withoutPadding().encodeToString(bytes), with);
    }

    /**
     * The request's own texts that a secret went into, as {@link
     * ApiClient#build} put them on the wire. Each is replaced by what the
     * user typed there, so {@code Basic ZGVwbG95Oi4uLg==} reads
     * {@code Basic deploy:{{api_key}}}.
     */
    private static void wireForms(Request request, SecretVariables.Resolved resolved, Map<String, String> found) {
        Map<String, String> vars = resolved.vars();
        Set<String> names = resolved.secretValues().keySet();
        java.util.function.BiConsumer<String, String> add = (wire, authored) -> {
            if (wire != null && wire.length() <= MAX_WIRE_FORM) {
                found.putIfAbsent(wire, authored);
                found.putIfAbsent(wire.trim(), authored.trim());
            }
        };
        if (uses(request.url, names)) {
            add.accept(Variables.resolve(request.url, vars), request.url);
        }
        for (Pair p : request.params) {
            if (p == null) {
                continue;
            }
            for (String authored : new String[]{p.name, p.value}) {
                if (uses(authored, names)) {
                    add.accept(Variables.resolve(authored, vars), authored);
                }
            }
        }
        for (Pair h : request.headers) {
            if (h != null && uses(h.value, names)) {
                add.accept(Variables.resolve(h.value, vars), h.value);
            }
        }
        if (uses(request.body, names)) {
            add.accept(Variables.resolve(request.body, vars), request.body);
        }
        if (request.authType != AuthType.NONE && uses(request.authToken, names)) {
            String token = Variables.resolve(request.authToken, vars);
            add.accept(token, request.authToken);
            for (String credentials : new String[]{token, token.trim()}) {
                byte[] bytes = credentials.getBytes(StandardCharsets.UTF_8);
                add.accept(Base64.getEncoder().encodeToString(bytes), request.authToken);
                add.accept(Base64.getEncoder().withoutPadding().encodeToString(bytes), request.authToken);
                add.accept(Base64.getUrlEncoder().encodeToString(bytes), request.authToken);
                add.accept(Base64.getUrlEncoder().withoutPadding().encodeToString(bytes), request.authToken);
            }
        }
    }

    /**
     * The Auth tab's own credential, when it is typed there and not a
     * variable: a server that echoes the Authorization header has it in its
     * body. It has no name to be put back to, and one too short to search
     * for is left alone (it does not make the response names-only: that
     * rule is about secret variables).
     */
    private static void tokenForms(Request request, SecretVariables.Resolved resolved, Map<String, String> found) {
        if (request.authType == AuthType.NONE || request.authToken == null
                || uses(request.authToken, resolved.secretValues().keySet())) {
            return;
        }
        String token = Variables.resolve(request.authToken, resolved.vars()).trim();
        if (token.length() < MIN_LENGTH || !Variables.referenced(token).isEmpty()) {
            return;
        }
        for (String base : bases(token)) {
            if (base.length() >= MIN_LENGTH) {
                addValue(found, base, TOKEN_PLACEHOLDER);
            }
        }
        if (request.authType == AuthType.BASIC && token.indexOf(':') >= 0) {
            String password = token.substring(token.indexOf(':') + 1);
            if (password.length() >= MIN_LENGTH) {
                addValue(found, password, TOKEN_PLACEHOLDER);
            }
        }
    }

    private static boolean uses(String authored, Set<String> names) {
        if (authored == null || authored.isEmpty()) {
            return false;
        }
        for (String name : Variables.referenced(authored)) {
            if (names.contains(name)) {
                return true;
            }
        }
        return false;
    }

    // ---- the matcher ----

    /**
     * Where a match of {@code needle} that starts at {@code start} ends, or
     * -1. Each of the needle's characters may stand in the text as itself
     * or escaped (see the class comment). Two readings can both fit one
     * place ({@code \\} is one escaped backslash or two plain ones), so the
     * other reading is kept and tried when the first runs out; a place
     * already tried is not tried again, which keeps a text of nothing but
     * backslashes from costing more than its length.
     */
    static int matchEnd(CharSequence text, int start, int[] needle) {
        return matchEnd(text, start, needle, new int[2]);
    }

    private static int matchEnd(CharSequence text, int start, int[] needle, int[] alt) {
        int p = start;
        int k = 0;
        long[] stack = null;
        int top = 0;
        Set<Long> tried = null;
        while (true) {
            if (k == needle.length) {
                return p;
            }
            int n = tried != null && !tried.add(((long) k << 32) | p) ? 0 : alternatives(text, p, needle[k], alt);
            if (n == 0) {
                if (top == 0) {
                    return -1;
                }
                long state = stack[--top];
                k = (int) (state >>> 32);
                p = (int) state;
                continue;
            }
            if (n == 2) {
                if (stack == null) {
                    stack = new long[8];
                    tried = new HashSet<>();
                }
                if (top == stack.length) {
                    stack = java.util.Arrays.copyOf(stack, top * 2);
                }
                stack[top++] = ((long) (k + 1) << 32) | alt[1];
            }
            p = alt[0];
            k++;
        }
    }

    /** The places the text may continue from once {@code cp} has been read at {@code p}: none, one or two. */
    private static int alternatives(CharSequence text, int p, int cp, int[] alt) {
        int length = text.length();
        if (p >= length) {
            return 0;
        }
        int n = 0;
        char c = text.charAt(p);
        int here = Character.isHighSurrogate(c) && p + 1 < length && Character.isLowSurrogate(text.charAt(p + 1))
                ? Character.toCodePoint(c, text.charAt(p + 1)) : c;
        if (here == cp) {
            alt[n++] = p + Character.charCount(cp);
        }
        int end = switch (c) {
            case '\\' -> backslash(text, p, cp);
            case '%' -> percent(text, p, cp);
            case '&' -> entity(text, p, cp);
            case '+' -> cp == ' ' ? p + 1 : -1;
            default -> -1;
        };
        if (end > 0) {
            alt[n++] = end;
        }
        return n;
    }

    /** {@code \n}, {@code \/}, {@code \}{@code uXXXX} (a pair of them beyond the BMP), {@code \xHH}. */
    private static int backslash(CharSequence text, int p, int cp) {
        if (p + 1 >= text.length()) {
            return -1;
        }
        char e = text.charAt(p + 1);
        int named = switch (e) {
            case '"' -> '"';
            case '\\' -> '\\';
            case '/' -> '/';
            case '\'' -> '\'';
            case 'n' -> '\n';
            case 'r' -> '\r';
            case 't' -> '\t';
            case 'b' -> '\b';
            case 'f' -> '\f';
            default -> -1;
        };
        if (named == cp) {
            return p + 2;
        }
        if (e == 'x') {
            return hexAt(text, p + 2, 2) == cp ? p + 4 : -1;
        }
        if (e != 'u') {
            return -1;
        }
        int unit = hexAt(text, p + 2, 4);
        if (unit == cp) {
            return p + 6;
        }
        if (Character.isSupplementaryCodePoint(cp) && unit == Character.highSurrogate(cp)
                && p + 7 < text.length() && text.charAt(p + 6) == '\\' && text.charAt(p + 7) == 'u'
                && hexAt(text, p + 8, 4) == Character.lowSurrogate(cp)) {
            return p + 12;
        }
        return -1;
    }

    /** {@code %HH} for each UTF-8 byte of the character. */
    private static int percent(CharSequence text, int p, int cp) {
        if (cp < 0x80) {
            return hexAt(text, p + 1, 2) == cp ? p + 3 : -1;
        }
        byte[] utf8 = new String(Character.toChars(cp)).getBytes(StandardCharsets.UTF_8);
        int at = p;
        for (byte b : utf8) {
            if (at >= text.length() || text.charAt(at) != '%' || hexAt(text, at + 1, 2) != (b & 0xff)) {
                return -1;
            }
            at += 3;
        }
        return at;
    }

    /** {@code &#43;}, {@code &#x2B;}, and the five named entities. */
    private static int entity(CharSequence text, int p, int cp) {
        int length = text.length();
        if (p + 2 < length && text.charAt(p + 1) == '#') {
            boolean hex = text.charAt(p + 2) == 'x' || text.charAt(p + 2) == 'X';
            int at = p + (hex ? 3 : 2);
            long value = 0;
            int digits = 0;
            while (at < length && digits < 8) {
                int d = hex ? hex(text.charAt(at)) : Character.digit(text.charAt(at), 10);
                if (d < 0) {
                    break;
                }
                value = value * (hex ? 16 : 10) + d;
                digits++;
                at++;
            }
            return digits > 0 && at < length && text.charAt(at) == ';' && value == cp ? at + 1 : -1;
        }
        String name = switch (cp) {
            case '&' -> "&amp;";
            case '<' -> "&lt;";
            case '>' -> "&gt;";
            case '"' -> "&quot;";
            case '\'' -> "&apos;";
            default -> null;
        };
        if (name == null || p + name.length() > length) {
            return -1;
        }
        for (int i = 0; i < name.length(); i++) {
            if (text.charAt(p + i) != name.charAt(i)) {
                return -1;
            }
        }
        return p + name.length();
    }

    /** {@code count} hex digits at {@code at} as a number, or -1. */
    private static int hexAt(CharSequence text, int at, int count) {
        if (at + count > text.length()) {
            return -1;
        }
        int value = 0;
        for (int i = 0; i < count; i++) {
            int d = hex(text.charAt(at + i));
            if (d < 0) {
                return -1;
            }
            value = value * 16 + d;
        }
        return value;
    }

    // ---- the uses ----

    /**
     * Text for the screen or a log: each value, in any form the matcher
     * reads, put back to its {@code {{name}}}. A text that holds a value
     * too short to search for safely is withheld whole.
     */
    public String text(String text) {
        if (text == null || text.isEmpty() || (needles.isEmpty() && shortValues.isEmpty())) {
            return text;
        }
        for (String value : shortValues) {
            if (text.contains(value) || (!value.trim().isEmpty() && text.contains(value.trim()))) {
                return WITHHELD;
            }
        }
        StringBuilder out = null;
        int copied = 0;
        int length = text.length();
        int[] alt = new int[2];
        for (int i = 0; i < length; i++) {
            char c = text.charAt(i);
            if (c < 128 ? !first[c] : !startsOther(text, i)) {
                continue;
            }
            for (Needle needle : needles) {
                int end = matchEnd(text, i, needle.points(), alt);
                if (end > i) {
                    if (out == null) {
                        out = new StringBuilder(length);
                    }
                    out.append(text, copied, i).append(needle.with());
                    copied = end;
                    i = end - 1;
                    break;
                }
            }
        }
        return out == null ? text : out.append(text, copied, length).toString();
    }

    private boolean startsOther(String text, int i) {
        return !firstOther.isEmpty() && firstOther.contains(text.codePointAt(i));
    }

    /**
     * The exception as it may be logged: itself when nothing is searched
     * for, otherwise a stand-in with the same stack whose text is redacted
     * and whose causes (which may quote the same URL) are left behind.
     */
    public Throwable throwable(Throwable t) {
        if (t == null || (needles.isEmpty() && shortValues.isEmpty())) {
            return t;
        }
        RuntimeException safe = new RuntimeException(text(String.valueOf(t)));
        safe.setStackTrace(t.getStackTrace());
        return safe;
    }

    /** The response with its failure text redacted; what a server sent back is the server's, on screen. */
    public ApiResponse failure(ApiResponse r) {
        if (r == null || r.error() == null) {
            return r;
        }
        String clean = text(r.error());
        return clean.equals(r.error()) ? r : new ApiResponse(r.status(), r.millis(), r.bytes(),
                r.headers(), r.body(), clean, r.truncated(), r.headStatus());
    }

    /**
     * The response as it may be DISCLOSED to someone other than the user.
     * A server can send a request back (an echo or debug endpoint does
     * exactly that), and then a secret is in the body or a header. On
     * screen that is the server's answer and the user's to read; Explain
     * sends a prefix of it to an AI service.
     *
     * <p>When a secret variable was used, what goes by default is decided
     * by {@link Withheld#BY_DEFAULT} and not by how good the search is: the
     * header names and nothing else of the response. The response returned
     * with it is the redacted one, for the person to read before choosing
     * to include it; with a short secret or a response that is not text
     * there is nothing they could be shown that the search stands behind,
     * so it has no headers and no body. The same instance when nothing is
     * searched for.
     */
    public Disclosable disclosable(ApiResponse r) {
        if (r == null || (needles.isEmpty() && shortValues.isEmpty() && !secrets)) {
            return new Disclosable(r, Withheld.NOTHING);
        }
        List<String> names = new ArrayList<>();
        for (String name : r.headers().keySet()) {
            // a name is not a value, but a server chose it: one that reads as a secret is not passed on
            if (name != null && name.equals(text(name))) {
                names.add(name);
            }
        }
        Withheld why = !secrets ? Withheld.NOTHING : hasShortSecret() ? Withheld.SHORT_SECRET
                : !isText(r) ? Withheld.NOT_TEXT : Withheld.BY_DEFAULT;
        if (why == Withheld.SHORT_SECRET || why == Withheld.NOT_TEXT) {
            return new Disclosable(new ApiResponse(r.status(), r.millis(), r.bytes(), Map.of(), "",
                    r.error() == null ? null : text(r.error()), r.truncated(), r.headStatus()), why, names);
        }
        Map<String, List<String>> headers = new LinkedHashMap<>();
        r.headers().forEach((name, values) -> {
            List<String> clean = new ArrayList<>();
            for (String v : values) {
                clean.add(text(v));
            }
            headers.put(name == null ? null : text(name), clean);
        });
        ApiResponse clean = new ApiResponse(r.status(), r.millis(), r.bytes(), headers, text(r.body()),
                text(r.error()), r.truncated(), r.headStatus());
        // nothing found: the response itself, so "no secret, same instance" stays true of a plain send
        return new Disclosable(clean.equals(r) ? r : clean, why, names);
    }

    /**
     * Is the body text? By the Content-Type when there is one; without
     * one, by whether the decoded body holds what only a failed decode or
     * binary data leaves behind.
     */
    static boolean isText(ApiResponse r) {
        String body = r.body() == null ? "" : r.body();
        if (body.isEmpty()) {
            return true;
        }
        String type = null;
        for (Map.Entry<String, List<String>> h : r.headers().entrySet()) {
            if (h.getKey() != null && h.getKey().equalsIgnoreCase("content-type") && !h.getValue().isEmpty()) {
                type = h.getValue().get(0).toLowerCase(Locale.ROOT);
            }
            if (h.getKey() != null && h.getKey().equalsIgnoreCase("content-encoding") && !h.getValue().isEmpty()
                    && !h.getValue().get(0).trim().equalsIgnoreCase("identity")) {
                return false; // compressed bytes read as text: nothing in them can be searched
            }
        }
        if (type != null) {
            int semi = type.indexOf(';');
            String mime = (semi < 0 ? type : type.substring(0, semi)).trim();
            if (!(mime.startsWith("text/") || mime.endsWith("json") || mime.endsWith("xml")
                    || mime.endsWith("javascript") || mime.equals("application/x-www-form-urlencoded")
                    || mime.endsWith("+json") || mime.endsWith("+xml") || mime.endsWith("yaml"))) {
                return false;
            }
        }
        int limit = Math.min(body.length(), 64 * 1024);
        for (int i = 0; i < limit; i++) {
            char c = body.charAt(i);
            if (c == '\uFFFD' || (c < 0x09) || (c > 0x0d && c < 0x20 && c != 0x1b)) {
                return false;
            }
        }
        return true;
    }
}
