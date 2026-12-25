package org.nmox.studio.apiclient.api;

import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

/**
 * Assembles what API Studio is willing to send KVASIR about a response —
 * and, more importantly, what it strips first.
 *
 * <p>Pure and side-effect free, because this text IS the disclosure the
 * consent dialog promises: it must be readable in one screen and
 * testable without a network. The redaction rules:
 *
 * <ul>
 *   <li><b>Credential headers never leave</b> — Authorization, Cookie,
 *       Set-Cookie, Proxy-Authorization, and any header whose name
 *       contains "token", "secret", "api-key" or "apikey" are dropped
 *       and counted, so the user sees that something was withheld
 *       rather than wondering.</li>
 *   <li><b>The URL keeps its shape, not its secrets</b> — query VALUES
 *       are replaced with {@code …}, since API keys ride query strings
 *       constantly; the parameter names stay because they are what makes
 *       a 400 explainable. A user name and password in front of the host
 *       are masked too, however the URL was typed ({@link #maskUrl}), and so
 *       is the URL a failure's text quotes.</li>
 *   <li><b>The body is a capped prefix</b>, code-point-safe (the
 *       v1.149.0 lone-surrogate lesson), marked when truncated.</li>
 * </ul>
 */
@org.openide.util.NbBundle.Messages({
    "ResponseDisclosure_what=the request''s method and URL (query values masked), the response status, its headers with credentials removed, and up to {0,number,0} characters of the response body",
    "ResponseDisclosure_whatSecretUsed=the request's method and URL as written (variables not filled in, query values masked), the response status, and which of the usual response headers are present (their names, and a count of any others). NOT header values and NOT the body: this request sent a secret, and a server can send a secret back in a form that cannot be recognised",
    "ResponseDisclosure_whatIncluded=the request''s method and URL as written (query values masked), the response status, its headers with credentials removed, and up to {0,number,0} characters of the response body, as shown to you before sending, with the forms of this request''s secrets that can be recognised taken out"
})
public final class ResponseDisclosure {

    /** Enough of a body to diagnose an error; small enough to read. */
    public static final int MAX_BODY_CHARS = 4_000;

    private static final Set<String> DENIED = Set.of(
            "authorization", "cookie", "set-cookie", "proxy-authorization");
    private static final List<String> DENIED_FRAGMENTS =
            List.of("token", "secret", "api-key", "apikey", "password");

    private ResponseDisclosure() {
    }

    /** True when a header name must never be sent. */
    public static boolean isSensitive(String name) {
        if (name == null) {
            return false;
        }
        String lower = name.toLowerCase(Locale.ROOT);
        if (DENIED.contains(lower)) {
            return true;
        }
        for (String fragment : DENIED_FRAGMENTS) {
            if (lower.contains(fragment)) {
                return true;
            }
        }
        return false;
    }

    /** What stands before the host in a URL as typed: a scheme (or a variable in its place) and its slashes, or nothing. */
    private static final java.util.regex.Pattern BEFORE_AUTHORITY = java.util.regex.Pattern.compile(
            "\\s*(?:(?:[A-Za-z][A-Za-z0-9+.\\-]*|(?:\\{\\{[^{}]*\\}\\})+):[/\\\\]+|(?:(?i)https?|wss?):|[/\\\\]+)?");
    private static final java.util.regex.Pattern VARIABLE = java.util.regex.Pattern.compile("\\{\\{[^{}]*\\}\\}");
    /** How the JDK quotes a URL it could not parse: the reason, then the whole text. */
    private static final java.util.regex.Pattern QUOTED_BY_THE_PARSER =
            java.util.regex.Pattern.compile("(?s)(.*? at index [0-9]+: )(.*)");
    private static final java.util.regex.Pattern SCHEME =
            java.util.regex.Pattern.compile("[A-Za-z][A-Za-z0-9+.\\-]*:[/\\\\]{2}");

    /**
     * The URL with its user name and password and its query VALUES masked,
     * host, path and parameter names intact.
     *
     * <p>The text is what the person TYPED, not a parsed URL: no scheme, a
     * variable for the scheme or for the password, a password with a slash,
     * a question mark or an at sign in it that was never percent-encoded. A
     * review saw {@code https://deploy:hunter2@host} go out as written. So
     * whatever stands before an at sign, back to the last slash, is masked
     * wherever it is; and when the text before the first slash cannot be a
     * host and a port, or may not be, everything up to the last at sign is
     * the password's. That hides a little of an unusual path, and never the
     * other way round.
     */
    public static String maskUrl(String url) {
        if (url == null) {
            return "";
        }
        java.util.regex.Matcher before = BEFORE_AUTHORITY.matcher(url);
        int start = before.lookingAt() ? before.end() : 0;
        int cut = passwordEnd(url, start);
        if (cut >= 0) {
            return url.substring(0, start) + "…" + maskQuery(url.substring(cut));
        }
        return maskQuery(url);
    }

    /** Host and port, or host alone, with every variable already replaced by the letter v? */
    private static boolean hostAndPort(String authority) {
        int end = firstOf(authority, 0, ":[]");
        if (authority.startsWith("[")) {
            end = authority.indexOf(']') + 1;
            if (end == 0 || !authority.substring(1, end - 1).matches("[0-9A-Fa-f:.%]*")) {
                return false;
            }
        }
        String port = authority.substring(end);
        return port.isEmpty() || port.equals(":v") || port.matches(":[0-9]*");
    }

    /** The index of the at sign that ends a password with a slash, a {@code ?} or a {@code #} in it, or -1. */
    private static int passwordEnd(String url, int start) {
        int slash = firstOf(url, start, "/\\?#");
        if (slash == url.length() || url.lastIndexOf('@') < slash) {
            return -1;
        }
        String authority = VARIABLE.matcher(url.substring(start, slash)).replaceAll("v");
        boolean signedIn = authority.indexOf('@') >= 0; // deploy:hunter@host, and any run before an at sign is masked
        if (!signedIn && !hostAndPort(authority)) {
            return url.lastIndexOf('@');
        }
        boolean plainlyAHost = authority.isEmpty() || authority.equals("v")
                || (!signedIn && authority.indexOf(':') < 0 && (authority.indexOf('.') >= 0
                        || authority.equalsIgnoreCase("localhost") || authority.startsWith("[")));
        if (plainlyAHost) {
            return -1;
        }
        // host:80/users/@me is an address; deploy:80/x@host and deploy:p@s/x@host may be a password
        int query = firstOf(url, slash, "?");
        int at = url.lastIndexOf('@', query);
        if (at > slash && url.charAt(at - 1) != '/') {
            return at;
        }
        int end = firstOf(url, query, "=&");
        int bare = url.lastIndexOf('@', end);
        return bare > query ? bare : -1;
    }

    private static int firstOf(String text, int from, String any) {
        for (int i = from; i < text.length(); i++) {
            if (any.indexOf(text.charAt(i)) >= 0) {
                return i;
            }
        }
        return text.length();
    }

    /** Whatever stands before an at sign, back to one of {@code stops}, as an ellipsis; {@code /@me} stays. */
    private static String maskUsers(String text, String stops) {
        StringBuilder out = new StringBuilder();
        int from = 0;
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (stops.indexOf(c) >= 0) {
                out.append(text, from, i + 1);
                from = i + 1;
            } else if (c == '@') {
                int last = i;
                for (int k = i + 1; k < text.length() && stops.indexOf(text.charAt(k)) < 0; k++) {
                    last = text.charAt(k) == '@' ? k : last;
                }
                out.append(last > from ? "…" : "").append('@');
                from = last + 1;
                i = last;
            }
        }
        return out.append(text, from, text.length()).toString();
    }

    /** The URL with the values of its query masked, and anybody's user name and password. */
    private static String maskQuery(String url) {
        int q = url.indexOf('?');
        if (q < 0) {
            return maskUsers(url, "/\\");
        }
        StringBuilder sb = new StringBuilder(maskUsers(url.substring(0, q), "/\\")).append('?');
        String[] pairs = url.substring(q + 1).split("&", -1);
        for (int i = 0; i < pairs.length; i++) {
            if (i > 0) {
                sb.append('&');
            }
            int eq = pairs[i].indexOf('=');
            sb.append(maskUsers(eq < 0 ? pairs[i] : pairs[i].substring(0, eq + 1), "/\\"))
                    .append(eq < 0 ? "" : "…");
        }
        return sb.toString();
    }

    /**
     * A failure's text is made on this machine, and the JDK quotes the whole
     * URL in some of them ({@code Illegal character in authority at index 7:
     * http://deploy:hunter 2@host}). The URL in it is masked like the
     * request's own.
     */
    static String maskError(String error) {
        if (error == null) {
            return "unknown error";
        }
        java.util.regex.Matcher quoted = QUOTED_BY_THE_PARSER.matcher(error);
        if (quoted.matches()) {
            return quoted.group(1) + maskUrl(quoted.group(2));
        }
        java.util.regex.Matcher scheme = SCHEME.matcher(error);
        if (scheme.find()) {
            return maskUsers(error.substring(0, scheme.start()), "") + maskUrl(error.substring(scheme.start()));
        }
        return maskUsers(error, "");
    }

    /** A code-point-safe prefix: never splits a surrogate pair. */
    public static String cap(String text, int max) {
        if (text == null) {
            return "";
        }
        if (text.length() <= max) {
            return text;
        }
        int end = text.offsetByCodePoints(0, text.codePointCount(0, max));
        return text.substring(0, end);
    }

    /**
     * The one-line summary shown verbatim in the consent dialog. Written
     * as the user would want to read it, and true by construction: the
     * same method's {@link #body} produces exactly these pieces.
     */
    public static String what(SecretRedaction.Withheld withheld) {
        return withheld == null || withheld == SecretRedaction.Withheld.NOTHING
                ? Bundle.ResponseDisclosure_what(MAX_BODY_CHARS) : Bundle.ResponseDisclosure_whatSecretUsed();
    }

    /**
     * The summary for a response the person read in the preview and chose
     * to include: what {@link #included} produces.
     */
    public static String whatIncluded() {
        return Bundle.ResponseDisclosure_whatIncluded(MAX_BODY_CHARS);
    }

    /**
     * The opening turn as it goes BY DEFAULT. For a request that used no
     * secret variable that is the response ({@link #body(String, String,
     * ApiResponse)}). For one that did, it is the request line, the status
     * and the response header NAMES, and a line that says the rest was left
     * out (the model is told what it was not shown, so it does not guess at
     * a body). No header value and no byte of the body is in it, whatever
     * the search for the secret would or would not have found: two reviews
     * each found a form of a secret the search did not know.
     *
     * @param url the URL as the person typed it, with {@code {{name}}} for
     *        every variable: never the resolved one
     */
    public static String body(String method, String url, SecretRedaction.Disclosable disclosable) {
        if (disclosable.withheld() == SecretRedaction.Withheld.NOTHING) {
            return body(method, url, disclosable.response());
        }
        ApiResponse r = disclosable.response();
        StringBuilder sb = new StringBuilder("An HTTP response I need explained.\n\n")
                .append("Request: ").append(method == null ? "GET" : method)
                .append(' ').append(maskUrl(url)).append('\n');
        if (r == null || !r.reached()) {
            // the failure text is this machine's own, with the secret searched for and taken out
            sb.append("Result: no route — ").append(maskError(r == null ? null : r.error()));
        } else {
            sb.append("Status: ").append(r.status()).append('\n');
            // only names from a fixed list, in this build's own spelling; a
            // server chooses its header names, so any other is a count
            List<String> names = new java.util.ArrayList<>(disclosable.headerNames());
            names.sort(String.CASE_INSENSITIVE_ORDER);
            int others = disclosable.otherHeaders();
            if (!names.isEmpty() || others > 0) {
                sb.append("Response header names: ").append(names.isEmpty() ? "none of the usual ones"
                        : String.join(", ", names));
                if (others > 0) {
                    sb.append(" (and ").append(others).append(others == 1 ? " other header" : " other headers")
                            .append(')');
                }
                sb.append('\n');
            }
            sb.append("[The response header values and the body are not included: the request used a secret,"
                    + " and a server can send a secret back in a form that cannot be recognised.]");
        }
        return sb.append("\n\nWhat does this response mean, and what should I check first?").toString();
    }

    /**
     * The opening turn with the response in it, for the person to READ
     * before it is sent: the redacted response of a request that used a
     * secret variable. Null when it may not be included at all (a secret
     * too short to search for, or a response that is not text).
     */
    public static String included(String method, String url, SecretRedaction.Disclosable disclosable) {
        return disclosable.withheld().mayInclude() ? body(method, url, disclosable.response()) : null;
    }

    /**
     * The text sent as the conversation's opening turn: request line,
     * status, safe headers, capped body — and an honest note about what
     * was withheld.
     */
    public static String body(String method, String url, ApiResponse r) {
        StringBuilder sb = new StringBuilder();
        sb.append("An HTTP response I need explained.\n\n")
                .append("Request: ").append(method == null ? "GET" : method)
                .append(' ').append(maskUrl(url)).append('\n');
        if (r == null || !r.reached()) {
            sb.append("Result: no route — ")
                    .append(maskError(r == null ? null : r.error()))
                    .append("\n\nWhat does this mean, and what should I check first?");
            return sb.toString();
        }
        sb.append("Status: ").append(r.status()).append('\n')
                .append("Time: ").append(r.millis()).append("ms\n");

        int withheld = 0;
        Map<String, String> safe = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);
        for (Map.Entry<String, List<String>> e : r.headers().entrySet()) {
            if (isSensitive(e.getKey())) {
                withheld++;
            } else {
                safe.put(e.getKey(), String.join(", ", e.getValue()));
            }
        }
        if (!safe.isEmpty()) {
            sb.append("\nResponse headers:\n");
            safe.forEach((k, v) -> sb.append("  ").append(k).append(": ").append(v).append('\n'));
        }
        if (withheld > 0) {
            sb.append("  [").append(withheld)
                    .append(withheld == 1 ? " credential header" : " credential headers")
                    .append(" withheld]\n");
        }

        String capped = cap(r.body(), MAX_BODY_CHARS);
        if (!capped.isBlank()) {
            sb.append("\nBody:\n").append(capped);
            if (capped.length() < r.body().length()) {
                sb.append("\n[body truncated]");
            }
            sb.append('\n');
        }
        sb.append("\nWhat does this response mean, and what should I check first?");
        return sb.toString();
    }
}
