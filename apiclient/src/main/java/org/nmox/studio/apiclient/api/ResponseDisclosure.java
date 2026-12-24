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
 *       a 400 explainable.</li>
 *   <li><b>The body is a capped prefix</b>, code-point-safe (the
 *       v1.149.0 lone-surrogate lesson), marked when truncated.</li>
 * </ul>
 */
@org.openide.util.NbBundle.Messages({
    "ResponseDisclosure_what=the request''s method and URL (query values masked), the response status, its headers with credentials removed, and up to {0,number,0} characters of the response body",
    "ResponseDisclosure_whatShortSecret=the request''s method and URL (query values masked) and the response status. NOT the headers and NOT the body: this request used a secret variable shorter than {0,number,0} characters, which cannot be told from ordinary text, so it could not be taken out of them",
    "ResponseDisclosure_whatNotText=the request''s method and URL (query values masked) and the response status. NOT the headers and NOT the body: this request used a secret variable and the response is not text, so the secret could not be searched for in it"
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

    /** The URL with query VALUES masked, path and parameter names intact. */
    public static String maskQuery(String url) {
        if (url == null) {
            return "";
        }
        int q = url.indexOf('?');
        if (q < 0) {
            return url;
        }
        StringBuilder sb = new StringBuilder(url.substring(0, q + 1));
        String[] pairs = url.substring(q + 1).split("&", -1);
        for (int i = 0; i < pairs.length; i++) {
            if (i > 0) {
                sb.append('&');
            }
            int eq = pairs[i].indexOf('=');
            sb.append(eq < 0 ? pairs[i] : pairs[i].substring(0, eq + 1) + "…");
        }
        return sb.toString();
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
        return switch (withheld == null ? SecretRedaction.Withheld.NOTHING : withheld) {
            case SHORT_SECRET -> Bundle.ResponseDisclosure_whatShortSecret(SecretRedaction.MIN_LENGTH);
            case NOT_TEXT -> Bundle.ResponseDisclosure_whatNotText();
            case NOTHING -> Bundle.ResponseDisclosure_what(MAX_BODY_CHARS);
        };
    }

    /**
     * The opening turn for a response a send with secret variables got
     * back: the redacted response, or, when redaction could not be trusted,
     * no headers and no body and a line that says why (the model is told
     * what it was not shown, so it does not guess at a body).
     */
    public static String body(String method, String url, SecretRedaction.Disclosable disclosable) {
        String text = body(method, url, disclosable.response());
        String why = switch (disclosable.withheld()) {
            case SHORT_SECRET -> "[The response headers and body are withheld: the request used a secret variable"
                    + " shorter than " + SecretRedaction.MIN_LENGTH + " characters, which cannot be told from"
                    + " ordinary text and so cannot be removed from them.]";
            case NOT_TEXT -> "[The response headers and body are withheld: the request used a secret variable"
                    + " and the response is not text, so the secret cannot be searched for in it.]";
            case NOTHING -> null;
        };
        if (why == null) {
            return text;
        }
        int question = text.lastIndexOf("\n\nWhat does this");
        return question < 0 ? text + "\n" + why
                : text.substring(0, question) + "\n" + why + text.substring(question);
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
                .append(' ').append(maskQuery(url)).append('\n');
        if (r == null || !r.reached()) {
            sb.append("Result: no route — ")
                    .append(r == null ? "unknown error" : String.valueOf(r.error()))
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
