package org.nmox.studio.apiclient.api;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import org.nmox.studio.apiclient.model.ApiModel;
import org.nmox.studio.apiclient.model.ApiModel.AuthType;
import org.nmox.studio.apiclient.model.ApiModel.Pair;

/**
 * curl in, curl out. {@link #parse} turns a pasted curl command line
 * into a saved request; {@link #render} turns a request into the exact
 * command a terminal would run. Pure string work — no network, no IO,
 * no process.
 *
 * <p>Parsing is honest about its limits: ANSI-C quoting and
 * {@code @file} bodies are refused with a reason (importing them would
 * silently drop or surprise-read files), unknown flags are ignored and
 * reported in the import notes rather than guessed at, and an
 * {@code Authorization: Bearer/Basic} header is lifted into the Auth
 * field so the secret lands in the OS keychain instead of the
 * committable workspace file (the v1.97.0 secrets law).
 */
@org.openide.util.NbBundle.Messages({
    "CurlCodec_dataUrlencodeVerbatim=--data-urlencode imported verbatim — curl would URL-encode it on send.",
    "CurlCodec_cookieFilesNotImported=Cookie files (-b {0}) aren''t imported — paste name=value pairs.",
    "CurlCodec_dataFileAsItIs=curl leaves out a file’s line breaks with -d; here the file goes as it is.",
    "# {0} - the method",
    "CurlCodec_noBodyWithMethod=curl sends the file with {0}; a request here sends a body only with POST, PUT and PATCH.",
    "CurlCodec_ignoredTransportFlag=Ignored {0} (transport/output flag).",
    "CurlCodec_ignoredUnknownFlag=Ignored unknown flag {0}.",
    "CurlCodec_ignoredExtraArgument=Ignored extra argument ''{0}'' — URL already set.",
    "CurlCodec_authorizationKept=Authorization header kept as a header — consider the Auth field, which stores the secret in the OS keychain.",
    "# {0} - the option as written",
    "CurlCodec_formOptionIgnored=Ignored in the form: {0}."
})
public final class CurlCodec {

    private CurlCodec() {
    }

    /** A parsed request plus anything the import wants the user to know. */
    public record Imported(ApiModel.Request request, List<String> notes) {
    }

    /** Transport/output flags that change nothing about the saved request. */
    private static final java.util.Set<String> IGNORED_FLAGS = java.util.Set.of(
            "-s", "-S", "--silent", "--show-error", "-v", "--verbose",
            "-L", "--location", "-k", "--insecure", "--compressed",
            "-f", "--fail", "-i", "--include", "-#", "--progress-bar",
            "--no-progress-meter", "--http1.1", "--http2", "--http3",
            "-4", "-6", "--globoff", "-g");

    /** Ignored flags that consume the following value token. */
    private static final java.util.Set<String> IGNORED_WITH_VALUE = java.util.Set.of(
            "-o", "--output", "-w", "--write-out", "-m", "--max-time",
            "--connect-timeout", "--retry", "-c", "--cookie-jar",
            "-x", "--proxy", "--cacert", "--capath");

    public static Imported parse(String text) {
        List<String> tokens = tokenize(text);
        if (tokens.isEmpty() || !"curl".equals(tokens.get(0))) {
            throw new IllegalArgumentException(
                    "Not a curl command — the first word must be 'curl'.");
        }
        ApiModel.Request r = new ApiModel.Request();
        List<String> notes = new ArrayList<>();
        List<String> dataParts = new ArrayList<>();
        List<ApiModel.Part> form = new ArrayList<>();
        boolean explicitMethod = false;
        boolean asGet = false;
        boolean json = false;
        List<String> dataFiles = new ArrayList<>();
        String upload = null;

        for (int i = 1; i < tokens.size(); i++) {
            String t = tokens.get(i);
            switch (t) {
                case "-X", "--request" -> {
                    r.method = need(tokens, ++i, t).toUpperCase(java.util.Locale.ROOT);
                    explicitMethod = true;
                }
                case "-H", "--header" -> header(r, need(tokens, ++i, t), notes);
                case "-d", "--data", "--data-raw", "--data-binary", "--data-ascii" -> {
                    String v = need(tokens, ++i, t);
                    if (v.startsWith("@") && !"--data-raw".equals(t)) {
                        dataFiles.add(dataFile(v.substring(1)));
                        if (!"--data-binary".equals(t)) {
                            notes.add(Bundle.CurlCodec_dataFileAsItIs());
                        }
                    } else {
                        dataParts.add(v);
                    }
                }
                case "--data-urlencode" -> {
                    dataParts.add(need(tokens, ++i, t));
                    notes.add(Bundle.CurlCodec_dataUrlencodeVerbatim());
                }
                case "--json" -> {
                    String v = need(tokens, ++i, t);
                    if (v.startsWith("@")) {
                        dataFiles.add(dataFile(v.substring(1)));
                    } else {
                        dataParts.add(v);
                    }
                    json = true;
                }
                case "-u", "--user" -> {
                    r.authType = AuthType.BASIC;
                    r.authToken = need(tokens, ++i, t);
                }
                case "--oauth2-bearer" -> {
                    r.authType = AuthType.BEARER;
                    r.authToken = need(tokens, ++i, t);
                }
                case "-G", "--get" -> asGet = true;
                case "-I", "--head" -> {
                    r.method = "HEAD";
                    explicitMethod = true;
                }
                case "-b", "--cookie" -> {
                    String v = need(tokens, ++i, t);
                    if (!v.contains("=")) {
                        throw new IllegalArgumentException(
                                Bundle.CurlCodec_cookieFilesNotImported(v));
                    }
                    r.headers.add(new Pair("Cookie", v));
                }
                case "-A", "--user-agent" -> r.headers.add(new Pair("User-Agent", need(tokens, ++i, t)));
                case "-e", "--referer" -> r.headers.add(new Pair("Referer", need(tokens, ++i, t)));
                case "-F", "--form" -> formRows(need(tokens, ++i, t), form, notes);
                case "--form-string" -> {
                    String v = need(tokens, ++i, t);
                    int eq = formName(v);
                    form.add(new ApiModel.Part(v.substring(0, eq), v.substring(eq + 1), false));
                }
                case "-T", "--upload-file" -> {
                    if (upload != null) {
                        throw new IllegalArgumentException("Two uploads (-T) in one command aren't imported — paste one at a time.");
                    }
                    upload = dataFile(need(tokens, ++i, t));
                }
                case "--url" -> r.url = need(tokens, ++i, t);
                default -> {
                    if (IGNORED_FLAGS.contains(t)) {
                        // transport/output tuning — nothing to save
                    } else if (IGNORED_WITH_VALUE.contains(t)) {
                        need(tokens, ++i, t);
                        notes.add(Bundle.CurlCodec_ignoredTransportFlag(t));
                    } else if (t.startsWith("-") && t.length() > 1) {
                        // unknown flag: never guess its arity — skipping a
                        // value it owns could eat the URL, so leave the next
                        // token alone and say so
                        notes.add(Bundle.CurlCodec_ignoredUnknownFlag(t));
                    } else if (r.url.isEmpty()) {
                        r.url = t;
                    } else {
                        notes.add(Bundle.CurlCodec_ignoredExtraArgument(t));
                    }
                }
            }
        }
        if (r.url.isEmpty()) {
            throw new IllegalArgumentException("No URL found in the curl command.");
        }
        if (!form.isEmpty()) {
            if (!dataParts.isEmpty()) {
                throw new IllegalArgumentException("A form (-F) and data (-d) in one command: curl sends only one of them.");
            }
            FormBody.use(r, form);
        }
        if (upload != null || !dataFiles.isEmpty()) {
            if (asGet || !form.isEmpty() || !dataParts.isEmpty() || dataFiles.size() > (upload == null ? 1 : 0)) {
                throw new IllegalArgumentException(
                        "A file as the body, and more to send with it, isn't imported — a request here sends the one file.");
            }
            FormBody.useFile(r, upload == null ? dataFiles.get(0) : upload);
            if (upload != null) {
                r.url = uploadUrl(r.url, upload);
            }
        }
        String body = String.join("&", dataParts);
        if (asGet && !body.isEmpty()) {
            r.url = r.url + (r.url.contains("?") ? "&" : "?") + body;
            body = "";
        }
        r.body = body;
        if (json) {
            if (r.headers.stream().noneMatch(h -> "Content-Type".equalsIgnoreCase(h.name))) {
                r.headers.add(new Pair("Content-Type", "application/json"));
            }
            if (r.headers.stream().noneMatch(h -> "Accept".equalsIgnoreCase(h.name))) {
                r.headers.add(new Pair("Accept", "application/json"));
            }
        }
        if (!explicitMethod) {
            r.method = upload != null ? "PUT" : r.sendsFile || !r.body.isEmpty() || !form.isEmpty() ? "POST" : "GET";
        }
        if (r.sendsFile && !ApiClient.sendsBody(r.method)) {
            notes.add(Bundle.CurlCodec_noBodyWithMethod(r.method));
        }
        // no method prefix: the collections tree renderer already shows
        // the method, so a prefixed name displayed as "POST POST host/…"
        // (2026-07-26 gauntlet find)
        // a command line names nothing: this name is made, so it is kept short
        r.name = ImportedNames.made(r.url.replaceFirst("^https?://", ""));
        return new Imported(r, notes);
    }

    /** The path a flag names, or a refusal of what no path is: standard input, and -T's list of files. */
    private static String dataFile(String path) {
        if (path.isBlank() || path.equals("-") || path.equals(".")) {
            throw new IllegalArgumentException(
                    "A body read from standard input isn't imported — paste the payload itself.");
        }
        return path;
    }

    /**
     * What curl does with {@code -T} and an address that ends in a slash, or
     * names only a host: the file's name goes on its end. An address with a
     * query is left alone.
     */
    private static String uploadUrl(String url, String path) {
        String at = url.replaceFirst("#.*", "");
        boolean hostOnly = at.replaceFirst("^[A-Za-z][A-Za-z0-9+.-]*://", "").indexOf('/') < 0;
        if (at.contains("?") || !hostOnly && !at.endsWith("/")) {
            return url;
        }
        String name = java.net.URLEncoder.encode(FormBody.fileName(path), java.nio.charset.StandardCharsets.UTF_8)
                .replace("+", "%20");
        return at + (hostOnly ? "/" : "") + name;
    }

    private static int formName(String field) {
        int eq = field.indexOf('=');
        if (eq < 1) {
            throw new IllegalArgumentException("Malformed form field (expected 'name=value'): " + field);
        }
        return eq;
    }

    /** One {@code -F}: a text, or one or more files ({@code name=@a.jpg;type=image/jpeg,b.jpg}). */
    private static void formRows(String field, List<ApiModel.Part> form, List<String> notes) {
        int eq = formName(field);
        String rest = field.substring(eq + 1);
        if (rest.startsWith("<")) {
            throw new IllegalArgumentException(
                    "A form text read from a file (" + rest + ") isn't imported — paste the text itself.");
        }
        if (rest.startsWith("(")) {
            throw new IllegalArgumentException("A form inside a form (" + field + ") isn't imported.");
        }
        boolean file = rest.startsWith("@");
        FormField f = new FormField(rest, file ? ',' : '\0', notes);
        do {
            f.at += file ? 1 : 0; // the @, then each comma
            ApiModel.Part part = f.next();
            part.name = field.substring(0, eq);
            part.file = file;
            form.add(part);
        } while (file && f.at < rest.length());
    }

    /**
     * The value of a {@code -F}, read the way curl reads it (its
     * {@code get_param_part}): a word, quoted or up to a semicolon and
     * without the spaces round it, then options, where what follows a type
     * belongs to the type ({@code ;type=text/plain;charset=utf-8}).
     */
    private static final class FormField {

        private final String s;
        /** What ends one file and begins the next. */
        private final char end;
        private final List<String> notes;
        private int at;

        FormField(String s, char end, List<String> notes) {
            this.s = s;
            this.end = end;
            this.notes = notes;
        }

        ApiModel.Part next() {
            blanks();
            ApiModel.Part part = new ApiModel.Part("", word(), false);
            int from = -1;
            while (at < s.length() && s.charAt(at) == ';') {
                at++;
                blanks();
                int begin = at;
                if (from < 0 && option("type=")) {
                    at += 5;
                    blanks();
                    from = at;
                    raw();
                    part.type = s.substring(from, at).stripTrailing();
                } else if (from >= 0 && !option("filename=") && !option("headers=") && !option("encoder=")) {
                    raw();
                    part.type = s.substring(from, at).stripTrailing();
                } else {
                    from = -1;
                    at = option("filename=") ? at + 9 : option("headers=") || option("encoder=") ? at + 8 : at;
                    word();
                    if (at > begin) {
                        notes.add(Bundle.CurlCodec_formOptionIgnored(s.substring(begin, at)));
                    }
                }
            }
            return part;
        }

        private boolean option(String name) {
            return s.regionMatches(true, at, name, 0, name.length());
        }

        private void blanks() {
            while (at < s.length() && (s.charAt(at) == ' ' || s.charAt(at) == '\t')) {
                at++;
            }
        }

        private void raw() {
            while (at < s.length() && s.charAt(at) != ';' && s.charAt(at) != end) {
                at++;
            }
        }

        private String word() {
            int begin = at;
            if (at < s.length() && s.charAt(at) == '"') {
                StringBuilder value = new StringBuilder();
                for (at++; at < s.length(); at++) {
                    char c = s.charAt(at);
                    if (c == '"') {
                        raw(); // whatever follows the quote, curl drops
                        return value.toString();
                    }
                    if (c == '\\' && at + 1 < s.length() && "\\\"".indexOf(s.charAt(at + 1)) >= 0) {
                        c = s.charAt(++at);
                    }
                    value.append(c);
                }
                at = begin; // never closed: it is an ordinary character
            }
            raw();
            return s.substring(begin, at).stripTrailing();
        }
    }

    /**
     * The names of the form's rows that no curl command can hold, for the
     * person who copies one: a name ends at its first {@code =} there, and a
     * type is followed by options of its own. {@link #render} leaves them out.
     */
    public static String leftOut(ApiModel.Request r, Map<String, String> vars) {
        return !FormBody.used(r) || !ApiClient.sendsBody(r.method) ? "" : FormFiles.said(String.join(", ",
                r.form.stream().filter(p -> FormBody.sent(p) && !holds(p, vars)).map(p -> p.name).toList()));
    }

    private static final java.util.regex.Pattern TYPE = java.util.regex.Pattern.compile(
            "[^/\\s;,]+/[^;,\\s]+(\\s*;(?!\\s*(type|filename|headers|encoder)=)[^;,]*)*", java.util.regex.Pattern.CASE_INSENSITIVE);

    private static boolean holds(ApiModel.Part p, Map<String, String> vars) {
        return !Variables.resolve(p.name, vars).contains("=")
                && (p.type == null || p.type.isBlank() || TYPE.matcher(p.type.trim()).matches());
    }

    /** An Authorization header becomes the keychain-backed Auth field. */
    private static void header(ApiModel.Request r, String raw, List<String> notes) {
        int colon = raw.indexOf(':');
        if (colon < 1) {
            throw new IllegalArgumentException("Malformed header (expected 'Name: value'): " + raw);
        }
        String name = raw.substring(0, colon).trim();
        String value = raw.substring(colon + 1).trim();
        if (AuthorizationHeader.is(name)) {
            if (AuthorizationHeader.lift(r, value)) {
                return;
            }
            notes.add(Bundle.CurlCodec_authorizationKept());
        }
        r.headers.add(new Pair(name, value));
    }

    private static String need(List<String> tokens, int i, String flag) {
        if (i >= tokens.size()) {
            throw new IllegalArgumentException("Flag " + flag + " needs a value.");
        }
        return tokens.get(i);
    }

    /**
     * Renders the exact command a terminal would run for this request —
     * the same URL, headers, auth, and body {@code send()} would use,
     * with the active environment's {@code {{vars}}} resolved.
     */
    public static String render(ApiModel.Request request, Map<String, String> vars) {
        ApiModel.Request r = OAuth.asSent(request);
        StringBuilder sb = new StringBuilder("curl");
        boolean file = r.sendsBodyFile() && ApiClient.sendsBody(r.method)
                && r.bodyFile.value != null && !r.bodyFile.value.isBlank();
        boolean rows = FormBody.used(r) && ApiClient.sendsBody(r.method);
        boolean bodied = ApiClient.sendsBody(r.method) && r.sendsText() && r.body != null && !r.body.isBlank();
        // -X whenever it carries information: any non-GET method, or a
        // GET with a body (bare --data would flip curl to POST)
        if (!"GET".equals(r.method) || bodied) {
            sb.append(" -X ").append(r.method);
        }
        sb.append(' ').append(quote(
                ApiClient.appendParamsForCopy(Variables.resolve(r.url, vars), r.params, vars)));
        for (Pair h : r.headers) {
            if (h.enabled && h.name != null && !h.name.isBlank()
                    && !(rows && h.name.trim().equalsIgnoreCase("Content-Type"))) {
                cont(sb).append("-H ").append(quote(
                        h.name + ": " + Variables.resolve(h.value == null ? "" : h.value, vars)));
            }
        }
        if (r.authType == AuthType.BEARER && !r.authToken.isBlank()) {
            cont(sb).append("-H ").append(quote(
                    "Authorization: Bearer " + Variables.resolve(r.authToken, vars).trim()));
        } else if (r.authType == AuthType.BASIC && !r.authToken.isBlank()) {
            cont(sb).append("-u ").append(quote(Variables.resolve(r.authToken, vars)));
        }
        for (ApiModel.Part p : rows ? r.form : List.<ApiModel.Part>of()) {
            if (FormBody.sent(p) && holds(p, vars)) {
                String name = Variables.resolve(p.name, vars) + "=";
                String type = p.type == null || p.type.isBlank() ? "" : ";type=" + p.type.trim();
                if (p.file) {
                    cont(sb).append("-F ").append(quote(name + "@" + formQuote(p.value) + type));
                } else {
                    String text = Variables.resolve(p.value == null ? "" : p.value, vars);
                    cont(sb).append(type.isEmpty() ? "--form-string " + quote(name + text)
                            : "-F " + quote(name + formQuote(text) + type));
                }
            }
        }
        if (file) {
            if (r.headers.stream().noneMatch(h -> h.enabled && h.name != null
                    && Variables.resolve(h.name, vars).equalsIgnoreCase("Content-Type"))) {
                cont(sb).append("-H ").append(quote("Content-Type: " + FormBody.typeOf(r.bodyFile.value)));
            }
            cont(sb).append("--data-binary ").append(quote("@" + r.bodyFile.value));
        }
        if (bodied) {
            cont(sb).append("--data ").append(quote(ApiClient.text(r, vars)));
        }
        return sb.toString();
    }

    private static StringBuilder cont(StringBuilder sb) {
        return sb.append(" \\\n  ");
    }

    /** curl's own quoting inside a {@code -F}: a comma or a semicolon there is text. */
    private static String formQuote(String s) {
        return '"' + (s == null ? "" : s).replace("\\", "\\\\").replace("\"", "\\\"") + '"';
    }

    /** Single-quote shell quoting; embedded quotes via the '\'' idiom. */
    private static String quote(String s) {
        return "'" + s.replace("'", "'\\''") + "'";
    }

    /**
     * Shell-style tokenizer: single quotes are literal, double quotes
     * honor backslash escapes, a bare backslash escapes the next
     * character (a backslash-newline is the classic line continuation).
     * ANSI-C quoting ({@code $'…'}) is refused rather than mis-read.
     */
    static List<String> tokenize(String text) {
        List<String> out = new ArrayList<>();
        StringBuilder cur = new StringBuilder();
        boolean started = false;
        int i = 0;
        int n = text.length();
        while (i < n) {
            char c = text.charAt(i);
            if (c == '$' && i + 1 < n && text.charAt(i + 1) == '\'') {
                throw new IllegalArgumentException(
                        "ANSI-C quoting ($'…') isn't supported — use plain quotes.");
            }
            if (c == '\'') {
                started = true;
                int end = text.indexOf('\'', i + 1);
                if (end < 0) {
                    throw new IllegalArgumentException("Unclosed single quote.");
                }
                cur.append(text, i + 1, end);
                i = end + 1;
            } else if (c == '"') {
                started = true;
                i++;
                while (i < n && text.charAt(i) != '"') {
                    char d = text.charAt(i);
                    if (d == '\\' && i + 1 < n
                            && "\"\\$`\n".indexOf(text.charAt(i + 1)) >= 0) {
                        i++;
                        d = text.charAt(i);
                        if (d == '\n') {
                            i++;
                            continue; // continuation inside quotes
                        }
                    }
                    cur.append(d);
                    i++;
                }
                if (i >= n) {
                    throw new IllegalArgumentException("Unclosed double quote.");
                }
                i++;
            } else if (c == '\\') {
                if (i + 1 < n && text.charAt(i + 1) == '\n') {
                    i += 2; // line continuation
                } else if (i + 1 < n) {
                    started = true;
                    cur.append(text.charAt(i + 1));
                    i += 2;
                } else {
                    i++;
                }
            } else if (Character.isWhitespace(c)) {
                if (started) {
                    out.add(cur.toString());
                    cur.setLength(0);
                    started = false;
                }
                i++;
            } else {
                started = true;
                cur.append(c);
                i++;
            }
        }
        if (started) {
            out.add(cur.toString());
        }
        return out;
    }
}
