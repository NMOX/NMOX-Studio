package org.nmox.studio.apiclient.api;

import org.nmox.studio.core.http.CleartextHttp;
import org.nmox.studio.core.http.LoopbackUrls;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.Map;
import org.nmox.studio.apiclient.model.ApiModel.AuthType;
import org.nmox.studio.apiclient.model.ApiModel.Pair;
import org.nmox.studio.apiclient.model.ApiModel.Request;

/**
 * Fires a saved {@link Request} over {@code java.net.http}, resolving
 * variables first, appending enabled query params, applying enabled
 * headers and auth. Pure enough to build the request in a unit test;
 * the send itself is a blocking call meant for a worker thread.
 */
public final class ApiClient {

    private final HttpClient client = org.nmox.studio.core.http.HttpClientFactory.shared();

    /** Builds the wire request from a saved request + resolved variables. */
    public static HttpRequest build(Request request, Map<String, String> vars) {
        String url = appendParams(Variables.resolve(request.url, vars), request.params, vars);
        // localhost may resolve to a stack the dev server did not bind
        // (v1.259.0/v1.260.0: HttpClient dials only the first address;
        // ng serve binds only [::1]) — probe-and-rewrite before dialing
        HttpRequest.Builder b = CleartextHttp.pinVersion(HttpRequest.newBuilder(
                URI.create(LoopbackUrls.resolve(url.trim()))), url)
                .timeout(Duration.ofSeconds(30));

        boolean bodyMethod = request.method.equals("POST") || request.method.equals("PUT")
                || request.method.equals("PATCH");
        String body = Variables.resolve(request.body, vars);
        if (bodyMethod && body != null && !body.isBlank()) {
            b.method(request.method, HttpRequest.BodyPublishers.ofString(body));
        } else {
            b.method(request.method, HttpRequest.BodyPublishers.noBody());
        }

        boolean hasContentType = false;
        for (Pair h : request.headers) {
            if (h != null && h.enabled && h.name != null && !h.name.isBlank()) {
                String name = Variables.resolve(h.name, vars);
                b.header(name, Variables.resolve(h.value == null ? "" : h.value, vars));
                hasContentType |= name.equalsIgnoreCase("Content-Type");
            }
        }
        if (bodyMethod && !hasContentType && looksJson(body)) {
            b.header("Content-Type", "application/json");
        }
        applyAuth(b, request, vars);
        return b.build();
    }

    private static void applyAuth(HttpRequest.Builder b, Request request, Map<String, String> vars) {
        if (request.authType == AuthType.BEARER && request.authToken != null && !request.authToken.isBlank()) {
            b.header("Authorization", "Bearer " + Variables.resolve(request.authToken, vars).trim());
        } else if (request.authType == AuthType.BASIC && request.authToken != null && !request.authToken.isBlank()) {
            // Resolve {{vars}} FIRST, then check for the user:password
            // colon — the credential is commonly a single {{creds}} var
            // (the Auth tab advertises it), and the raw "{{creds}}" has
            // no colon, so a pre-resolution check silently sent no
            // Authorization header at all (v1.97.0).
            String creds = Variables.resolve(request.authToken, vars);
            if (creds.contains(":")) {
                b.header("Authorization", "Basic "
                        + Base64.getEncoder().encodeToString(creds.getBytes(StandardCharsets.UTF_8)));
            }
        }
    }

    static String appendParams(String url, java.util.List<Pair> params, Map<String, String> vars) {
        return appendParams(url, params, vars, false);
    }

    /**
     * The URL for a COPY (cURL, fetch): as {@link #appendParams}, except
     * that a {@code {{variable}}} the map does not fill (a secret variable
     * is never filled into a copy) stays readable in a Params row instead
     * of being percent-encoded.
     */
    static String appendParamsForCopy(String url, java.util.List<Pair> params, Map<String, String> vars) {
        return appendParams(url, params, vars, true);
    }

    private static String appendParams(String url, java.util.List<Pair> params, Map<String, String> vars,
            boolean keepReferences) {
        java.util.function.UnaryOperator<String> encode = keepReferences
                ? text -> Variables.aroundReferences(text, ApiClient::enc) : ApiClient::enc;
        StringBuilder query = new StringBuilder();
        for (Pair p : params) {
            if (p == null || !p.enabled || p.name == null || p.name.isBlank()) {
                continue;
            }
            query.append(query.length() == 0 ? "" : "&")
                    .append(encode.apply(Variables.resolve(p.name, vars)))
                    .append('=')
                    .append(encode.apply(Variables.resolve(p.value == null ? "" : p.value, vars)));
        }
        if (query.length() == 0) {
            return url;
        }
        return url + (url.contains("?") ? "&" : "?") + query;
    }

    private static String enc(String s) {
        return java.net.URLEncoder.encode(s, StandardCharsets.UTF_8);
    }

    static boolean looksJson(String body) {
        return org.nmox.studio.core.util.JsonUtil.looksJson(body);
    }

    /**
     * The response-body capture cap. {@code ofString()} buffered the
     * whole body unbounded, so a runaway endpoint (a misconfigured file
     * download, a log-streaming route) could OOM the IDE. Everything a
     * response viewer and test runner need fits well under this; the
     * truncation is flagged honestly on the {@link ApiResponse}.
     */
    public static final int MAX_BODY_BYTES = 8 * 1024 * 1024;

    /** Whether a request carries the credential its auth type needs (3.4). */
    public enum Credential {
        /** No auth, or auth with a token in hand. */
        PRESENT,
        /** Bearer or Basic with no token: this machine's keychain holds none. */
        MISSING,
        /** An auth type a newer NMOX Studio wrote, which this version cannot apply. */
        UNKNOWN_TYPE,
        /** A token that is there but resolves to nothing: a {{variable}} unset in the environment. */
        EMPTY,
        /** Basic credentials with no user:password colon once resolved: no header would go out. */
        NO_COLON,
        /** An Authorization header row that resolves to no credential ("Bearer " and nothing). */
        HEADER_EMPTY
    }

    /**
     * Before 3.4 a Bearer or Basic request whose token was not in this
     * machine's keychain — a teammate's clone of the shared
     * {@code .nmoxapi.json}, where every token stays on its author's
     * machine — was SENT with no Authorization header and no warning, so
     * the server's 401 read like the API's fault. The send path asks this
     * first and refuses anything but {@link Credential#PRESENT}.
     */
    public static Credential credential(Request request) {
        if (request.foreignAuthType != null) {
            return Credential.UNKNOWN_TYPE;
        }
        boolean needsToken = request.authType == AuthType.BEARER
                || request.authType == AuthType.BASIC;
        if (needsToken && (request.authToken == null || request.authToken.isBlank())) {
            return Credential.MISSING;
        }
        return Credential.PRESENT;
    }

    /**
     * The whole-body deadline. The request's 30 s timeout ends when the
     * headers arrive; a server that then stops sending held the send lane
     * forever (3.4). A slow download gets a minute, then speaks.
     */
    static final Duration BODY_DEADLINE = Duration.ofSeconds(60);

    /**
     * {@link #credential(Request)} with the variables resolved, the way the
     * send will see them. A token of {@code {{token}}} with the variable unset
     * used to go out as {@code Bearer } and nothing, and a Basic credential
     * without its colon went out with no header at all — each a 401 that
     * read like the server's fault. A hand-made {@code Authorization}
     * header row is the user's own literal and goes out as written, unless
     * it resolves to a bare scheme word or nothing.
     */
    public static Credential credential(Request request, Map<String, String> vars) {
        Credential stored = credential(request);
        if (stored != Credential.PRESENT) {
            return stored;
        }
        Map<String, String> v = vars == null ? Map.of() : vars;
        if (request.authType == AuthType.BEARER || request.authType == AuthType.BASIC) {
            String resolved = Variables.resolve(request.authToken, v).trim();
            if (noCredential(resolved)) {
                return Credential.EMPTY;
            }
            if (request.authType == AuthType.BASIC && !resolved.contains(":")) {
                return Credential.NO_COLON;
            }
        }
        for (Pair h : request.headers) {
            if (h == null || !h.enabled || h.name == null
                    || !Variables.resolve(h.name, v).trim().equalsIgnoreCase("Authorization")) {
                continue;
            }
            String value = Variables.resolve(h.value == null ? "" : h.value, v).trim();
            String credentialPart = value.replaceFirst("(?i)^(bearer|basic|token|digest)\\b", "").trim();
            if (noCredential(credentialPart)) {
                return Credential.HEADER_EMPTY;
            }
        }
        return Credential.PRESENT;
    }

    /**
     * Nothing to authenticate with: an empty string, or one still holding a
     * {@code {{variable}}} the environment does not define ({@link
     * Variables#resolve} leaves those as written, so they went out literally).
     */
    private static boolean noCredential(String resolved) {
        return resolved.isEmpty() || !Variables.referenced(resolved).isEmpty();
    }

    /**
     * The send with its secret variables resolved. A secret the request
     * names that has no value on this machine is refused here as well as in
     * the window (which says it in words; this is the floor): it would
     * otherwise go out as the literal {@code {{name}}}. And a failure that
     * quotes the resolved URL comes back with each secret's value put back
     * to its {@code {{name}}}, because that text is shown and may be copied.
     */
    public ApiResponse send(Request request, SecretVariables.Resolved resolved) {
        if (!resolved.missing().isEmpty()) {
            return ApiResponse.failure(0, "not sent: secret variable with no value on this machine "
                    + SecretVariables.braced(resolved.missing()));
        }
        if (resolved.secretValues().isEmpty()) {
            return send(request, resolved.vars());
        }
        // A request that carries a secret goes to the host it names and no
        // further: the shared client follows a redirect to ANOTHER host with
        // every header but Authorization and Cookie still on it, and on 307
        // and 308 with the body (measured, RedirectCarriesSecretsTest). The
        // 3xx comes back as the answer; redirectTarget says where it pointed.
        return resolved.redaction(request).failure(
                send(request, resolved.vars(), org.nmox.studio.core.http.HttpClientFactory.sharedNoRedirects()));
    }

    /**
     * Where a response that was not followed wanted to go: the absolute
     * {@code Location} of a 301, 302, 303, 307 or 308, resolved against the
     * URL that was asked. Null for any other response.
     */
    public static String redirectTarget(String askedUrl, ApiResponse response) {
        if (response == null || askedUrl == null) {
            return null;
        }
        int s = response.status();
        if (s != 301 && s != 302 && s != 303 && s != 307 && s != 308) {
            return null;
        }
        for (Map.Entry<String, java.util.List<String>> h : response.headers().entrySet()) {
            if (h.getKey() != null && h.getKey().equalsIgnoreCase("location") && !h.getValue().isEmpty()) {
                try {
                    return URI.create(askedUrl.trim()).resolve(h.getValue().get(0).trim()).toString();
                } catch (IllegalArgumentException malformed) {
                    return h.getValue().get(0);
                }
            }
        }
        return null;
    }

    /** The URL a request goes to once its variables are resolved: what {@link #build} dials, before the loopback probe. */
    public static String resolvedUrl(Request request, Map<String, String> vars) {
        return appendParams(Variables.resolve(request.url, vars), request.params, vars).trim();
    }

    /**
     * Sends the request and captures timing, size, headers, and body. A
     * request without the credential its auth type needs is refused here
     * too, never sent (the UI refuses first, in words; this is the floor).
     */
    public ApiResponse send(Request request, Map<String, String> vars) {
        return send(request, vars, client);
    }

    private ApiResponse send(Request request, Map<String, String> vars, HttpClient http) {
        Credential credential = credential(request, vars);
        if (credential != Credential.PRESENT) {
            return ApiResponse.failure(0, "not sent: credential " + credential);
        }
        long start = System.nanoTime();
        try {
            HttpResponse<java.io.InputStream> response = http.send(build(request, vars),
                    HttpResponse.BodyHandlers.ofInputStream());
            org.nmox.studio.core.http.HttpBodies.Capped capped;
            try (java.io.InputStream in = response.body()) {
                capped = org.nmox.studio.core.http.HttpBodies.read(in, MAX_BODY_BYTES,
                        charsetOf(response.headers().firstValue("content-type").orElse("")),
                        BODY_DEADLINE);
                // closing the stream aborts the rest of the transfer —
                // we never drain what we won't show
            } catch (org.nmox.studio.core.http.HttpBodies.StalledException
                    | org.nmox.studio.core.http.HttpBodies.BrokenBodyException bodyFailed) {
                // the server answered; its body did not arrive whole. Say
                // that — HttpBodies names the shortfall — not "No route — closed"
                long ms = (System.nanoTime() - start) / 1_000_000;
                return ApiResponse.bodyBroken(ms, response.statusCode(),
                        new LinkedHashMap<>(response.headers().map()), bodyFailed.getMessage());
            }
            long ms = (System.nanoTime() - start) / 1_000_000;
            Map<String, java.util.List<String>> headers = new LinkedHashMap<>(response.headers().map());
            return new ApiResponse(response.statusCode(), ms,
                    capped.byteLength(), headers, capped.text(), null, capped.truncated());
        } catch (InterruptedException cancelled) {
            // a Cancel press interrupts the send worker (the RP is
            // created interruptible) — this is a user verdict, not a
            // network failure, and the flag must be restored for the
            // pool thread
            Thread.currentThread().interrupt();
            long ms = (System.nanoTime() - start) / 1_000_000;
            return ApiResponse.failure(ms, "cancelled");
        } catch (Exception ex) {
            long ms = (System.nanoTime() - start) / 1_000_000;
            return ApiResponse.failure(ms,
                    ex.getMessage() == null ? ex.getClass().getSimpleName() : ex.getMessage());
        }
    }

    /** Charset from a Content-Type header value; UTF-8 when absent or unknown. */
    static java.nio.charset.Charset charsetOf(String contentType) {
        int i = contentType.toLowerCase(java.util.Locale.ROOT).indexOf("charset=");
        if (i >= 0) {
            String name = contentType.substring(i + "charset=".length()).trim();
            int end = name.indexOf(';');
            if (end >= 0) {
                name = name.substring(0, end);
            }
            name = name.replace("\"", "").trim();
            try {
                return java.nio.charset.Charset.forName(name);
            } catch (RuntimeException unknown) {
                // fall through to UTF-8
            }
        }
        return StandardCharsets.UTF_8;
    }
}
