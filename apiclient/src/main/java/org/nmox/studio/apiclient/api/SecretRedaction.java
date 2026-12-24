package org.nmox.studio.apiclient.api;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.nmox.studio.apiclient.model.ApiModel.AuthType;
import org.nmox.studio.apiclient.model.ApiModel.Pair;
import org.nmox.studio.apiclient.model.ApiModel.Request;

/**
 * Takes a send's secret values back out of text that is about to be shown,
 * logged or disclosed.
 *
 * <p>The first cut replaced the raw value and its {@code URLEncoder} form,
 * and a review measured what that left: a server that echoes the request
 * back had {@code base64(user:value)} in its body (Basic auth made from a
 * secret), and the same value came through JSON-escaped, percent-encoded in
 * lower case, with {@code %20} for a space, and trimmed (the Bearer token is
 * trimmed before it is sent, so the echo no longer matched). So this is
 * built from what was SENT: every header value, query pair, URL and body a
 * secret was substituted into, in the form it had on the wire, plus each
 * value's own common encodings.
 *
 * <p><b>What it cannot do.</b> A value shorter than {@link #MIN_LENGTH}
 * characters cannot be told from ordinary text (a one-character secret
 * "found" in every word mangled the body), and a response that is not text
 * can carry a value in a form nobody can list. In both cases nothing is
 * guessed: {@link #disclosable} hands over NO headers and NO body and says
 * why, and a failure message that holds a short value is withheld whole.
 */
public final class SecretRedaction {

    /** Below this a value is not searched for: it would match ordinary text. */
    public static final int MIN_LENGTH = 8;

    /** A wire form is only worth listing below this size; a larger body is covered by its values. */
    private static final int MAX_WIRE_FORM = 64 * 1024;

    static final String WITHHELD = "failed (the message is withheld: it may quote a secret variable"
            + " whose value is too short to tell from ordinary text)";

    /** Why {@link #disclosable} handed over no headers and no body. */
    public enum Withheld {
        /** Nothing was withheld. */
        NOTHING,
        /** A secret this send used is shorter than {@link #MIN_LENGTH}. */
        SHORT_SECRET,
        /** The response is not text. */
        NOT_TEXT
    }

    /** What may leave the machine, and why it is less than the response when it is. */
    public record Disclosable(ApiResponse response, Withheld withheld) {
    }

    /** Longest first: {@code text} is replaced by {@code with}. */
    private final List<String[]> forms = new ArrayList<>();
    private final List<String> shortValues = new ArrayList<>();
    private final boolean secrets;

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
        if (values.isEmpty()) {
            return r;
        }
        Map<String, String> found = new LinkedHashMap<>();
        values.forEach((name, value) -> {
            if (value == null || value.isEmpty()) {
                return;
            }
            if (value.trim().length() < MIN_LENGTH) {
                r.shortValues.add(value);
                return;
            }
            String placeholder = "{{" + name + "}}";
            for (String form : forms(value)) {
                found.putIfAbsent(form, placeholder);
            }
            if (!value.trim().equals(value)) {
                for (String form : forms(value.trim())) {
                    found.putIfAbsent(form, placeholder);
                }
            }
        });
        if (request != null && r.shortValues.isEmpty()) {
            wireForms(request, resolved, found);
        }
        found.forEach((text, with) -> {
            if (text.length() >= MIN_LENGTH && !text.equals(with)) {
                r.forms.add(new String[]{text, with});
            }
        });
        r.forms.sort((a, b) -> Integer.compare(b[0].length(), a[0].length()));
        return r;
    }

    /** True when this send used a secret too short to search for. */
    public boolean hasShortSecret() {
        return !shortValues.isEmpty();
    }

    // ---- the forms ----

    /** One value's own encodings: as typed, in a query, in JSON, in base64, in HTML. */
    static List<String> forms(String value) {
        List<String> out = new ArrayList<>();
        out.add(value);
        String plus = URLEncoder.encode(value, StandardCharsets.UTF_8);
        // URLEncoder is the form encoding; RFC 3986 differs on four characters
        String strict = plus.replace("+", "%20").replace("*", "%2A").replace("%7E", "~");
        for (String encoded : new String[]{plus, plus.replace("+", "%20"), strict}) {
            out.add(encoded);
            out.add(lowerEscapes(encoded));
        }
        String json = json(value, false);
        out.add(json);
        out.add(json.replace("/", "\\/"));
        out.add(json(value, true));
        out.add(json(value, true).replace("/", "\\/"));
        byte[] bytes = value.getBytes(StandardCharsets.UTF_8);
        out.add(Base64.getEncoder().encodeToString(bytes));
        out.add(Base64.getEncoder().withoutPadding().encodeToString(bytes));
        out.add(Base64.getUrlEncoder().encodeToString(bytes));
        out.add(Base64.getUrlEncoder().withoutPadding().encodeToString(bytes));
        String html = value.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;");
        out.add(html.replace("'", "&#39;"));
        out.add(html.replace("'", "&#x27;"));
        out.add(html.replace("'", "&apos;"));
        out.add(html);
        return out;
    }

    /** {@code %2F} as {@code %2f}: the hex digits of each escape, and nothing else, in lower case. */
    static String lowerEscapes(String encoded) {
        StringBuilder sb = new StringBuilder(encoded.length());
        for (int i = 0; i < encoded.length(); i++) {
            char c = encoded.charAt(i);
            if (c == '%' && i + 2 < encoded.length()) {
                sb.append('%').append(encoded.substring(i + 1, i + 3).toLowerCase(Locale.ROOT));
                i += 2;
            } else {
                sb.append(c);
            }
        }
        return sb.toString();
    }

    /** The value as the inside of a JSON string. */
    static String json(String value, boolean asciiOnly) {
        StringBuilder sb = new StringBuilder(value.length() + 8);
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            switch (c) {
                case '"' -> sb.append("\\\"");
                case '\\' -> sb.append("\\\\");
                case '\n' -> sb.append("\\n");
                case '\r' -> sb.append("\\r");
                case '\t' -> sb.append("\\t");
                case '\b' -> sb.append("\\b");
                case '\f' -> sb.append("\\f");
                default -> {
                    if (c < 0x20 || (asciiOnly && c > 0x7e)) {
                        sb.append(String.format("\\u%04x", (int) c));
                    } else {
                        sb.append(c);
                    }
                }
            }
        }
        return sb.toString();
    }

    /**
     * The request's own texts that a secret went into, as {@link
     * ApiClient#build} put them on the wire. Each is replaced by what the
     * user typed there, so {@code Basic ZGVwbG95Oi4uLg==} reads
     * {@code Basic deploy:{{api_key}}}.
     */
    private static void wireForms(Request request, SecretVariables.Resolved resolved, Map<String, String> found) {
        Map<String, String> vars = resolved.vars();
        java.util.Set<String> names = resolved.secretValues().keySet();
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
                    String wire = Variables.resolve(authored, vars);
                    add.accept(wire, authored);
                    for (String form : forms(wire)) {
                        add.accept(form, authored);
                    }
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
                add.accept(Base64.getUrlEncoder().withoutPadding().encodeToString(bytes), request.authToken);
            }
        }
    }

    private static boolean uses(String authored, java.util.Set<String> names) {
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

    // ---- the uses ----

    /**
     * Text for the screen or a log: each value, in any listed form, put
     * back to its {@code {{name}}}. A text that holds a value too short to
     * search for safely is withheld whole.
     */
    public String text(String text) {
        if (text == null || text.isEmpty() || !secrets) {
            return text;
        }
        for (String value : shortValues) {
            if (text.contains(value) || (!value.trim().isEmpty() && text.contains(value.trim()))) {
                return WITHHELD;
            }
        }
        String out = text;
        for (String[] form : forms) {
            if (out.contains(form[0])) {
                out = out.replace(form[0], form[1]);
            }
        }
        return out;
    }

    /**
     * The exception as it may be logged: itself when no secret was in
     * play, otherwise a stand-in with the same stack whose text is redacted
     * and whose causes (which may quote the same URL) are left behind.
     */
    public Throwable throwable(Throwable t) {
        if (t == null || !secrets) {
            return t;
        }
        RuntimeException safe = new RuntimeException(text(String.valueOf(t)));
        safe.setStackTrace(t.getStackTrace());
        return safe;
    }

    /** The response with its failure text redacted; what a server sent back is the server's, on screen. */
    public ApiResponse failure(ApiResponse r) {
        if (r == null || r.error() == null || !secrets) {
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
     * sends a prefix of it to an AI service. So: every listed form is put
     * back to {@code {{name}}}, and where that cannot be trusted (a short
     * secret, a response that is not text) the headers and the body are
     * left out altogether and the reason is returned for the prompt and
     * the consent dialog to say. The same instance when no secret was used.
     */
    public Disclosable disclosable(ApiResponse r) {
        if (r == null || !secrets) {
            return new Disclosable(r, Withheld.NOTHING);
        }
        Withheld why = hasShortSecret() ? Withheld.SHORT_SECRET : !isText(r) ? Withheld.NOT_TEXT : Withheld.NOTHING;
        if (why != Withheld.NOTHING) {
            String error = r.error() == null ? null : hasShortSecret() ? text(r.error()) : r.error();
            return new Disclosable(new ApiResponse(r.status(), r.millis(), r.bytes(), Map.of(), "",
                    error, r.truncated(), r.headStatus()), why);
        }
        Map<String, List<String>> headers = new LinkedHashMap<>();
        r.headers().forEach((name, values) -> {
            List<String> clean = new ArrayList<>();
            for (String v : values) {
                clean.add(text(v));
            }
            headers.put(name, clean);
        });
        return new Disclosable(new ApiResponse(r.status(), r.millis(), r.bytes(), headers, text(r.body()),
                text(r.error()), r.truncated(), r.headStatus()), Withheld.NOTHING);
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
