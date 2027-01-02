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
import java.util.List;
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
@org.openide.util.NbBundle.Messages({
    "ApiClient_nothingThere=Nothing answers at this address. If the server is your own, start it first.",
    "ApiClient_noSuchHost=There is no server by this name."
})
public final class ApiClient {

    /** The error of an answer that the user did not wait for. */
    public static final String CANCELLED = "cancelled";

    /** Follows no redirect on its own: {@link #exchange} decides each one. */
    private final HttpClient client;

    public ApiClient() {
        this(org.nmox.studio.core.http.HttpClientFactory.sharedNoRedirects());
    }

    /**
     * For a test that needs a client of its own: one that trusts a
     * certificate made for the test, so the https side of the redirect rule
     * is measured on a real TLS socket. It must follow no redirect itself.
     */
    ApiClient(HttpClient client) {
        this.client = client;
    }

    /** Builds the wire request from a saved request + resolved variables. */
    public static HttpRequest build(Request request, Map<String, String> vars) {
        try {
            return build(request, vars, resolvedUrl(request, vars), request.method, List.of());
        } catch (java.io.FileNotFoundException notAgreed) {
            throw new java.io.UncheckedIOException(notAgreed);
        }
    }

    private static boolean bodyMethod(String method) {
        return method.equals("POST") || method.equals("PUT") || method.equals("PATCH");
    }

    /** True for a method whose body {@link #build} puts on the wire (when there is one). */
    public static boolean sendsBody(String method) {
        return method != null && bodyMethod(method);
    }

    /**
     * True when the Body tab has a text or a form that {@link #build} leaves
     * out because of the method (ledger 152). A file and a sign-in say it
     * themselves: such a request is not sent at all.
     */
    public static boolean leavesBodyOut(Request request) {
        return request.method != null && !bodyMethod(request.method)
                && (FormBody.used(request) || request.sendsText() && !request.body.isBlank());
    }

    /** True when {@link #build} puts a body on the wire for this method. */
    private static boolean hasBody(Request request, Map<String, String> vars, String method) {
        if (request.sendsForm) {
            return bodyMethod(method) && FormBody.used(request);
        }
        if (request.sendsFile) {
            return bodyMethod(method);
        }
        return bodyMethod(method) && !text(request, vars).isBlank();
    }

    /** The text body as it goes on the wire, "" when the body is something else. */
    static String text(Request request, Map<String, String> vars) {
        return !request.sendsText() ? "" : request.bodyEncoded ? Variables.resolveEncoded(request.body, vars, ApiClient::enc)
                : Variables.resolve(request.body, vars);
    }

    /**
     * One hop: the request's headers and auth, to {@code url} with
     * {@code method}. The first hop's are the request's own; a followed
     * redirect's are what the redirect named.
     *
     * @param cookies the jar's for this URL; a Cookie row of the request's own goes instead of them
     */
    private static HttpRequest build(Request request, Map<String, String> vars, String url, String method,
            List<Map.Entry<String, String>> cookies)
            throws java.io.FileNotFoundException {
        // localhost may resolve to a stack the dev server did not bind
        // (v1.259.0/v1.260.0: HttpClient dials only the first address;
        // ng serve binds only [::1]) — probe-and-rewrite before dialing
        HttpRequest.Builder b = CleartextHttp.pinVersion(HttpRequest.newBuilder(
                URI.create(LoopbackUrls.resolve(url.trim()))), url.trim())
                .timeout(FormBody.files(request, method).isEmpty() ? Duration.ofSeconds(30) : UPLOAD);

        boolean bodyMethod = bodyMethod(method);
        String body = text(request, vars);
        boolean whole = request.sendsBodyFile() && bodyMethod;
        String boundary = request.sendsForm && hasBody(request, vars, method) ? FormBody.boundary() : null;
        if (boundary != null) {
            b.method(method, FormBody.publisher(request, vars, boundary));
        } else if (whole) {
            b.method(method, FormBody.whole(request));
        } else if (hasBody(request, vars, method)) {
            b.method(method, HttpRequest.BodyPublishers.ofString(body));
        } else {
            b.method(method, HttpRequest.BodyPublishers.noBody());
        }

        boolean hasContentType = false;
        if (boundary != null) {
            // the boundary is made here, so no Content-Type row can know it
            b.header("Content-Type", "multipart/form-data; boundary=" + boundary);
        }
        for (Pair h : request.headers) {
            if (h != null && h.enabled && h.name != null && !h.name.isBlank()) {
                String name = Variables.resolve(h.name, vars);
                if (boundary != null && name.trim().equalsIgnoreCase("Content-Type")) {
                    continue;
                }
                b.header(name, Variables.resolve(h.value == null ? "" : h.value, vars));
                hasContentType |= name.equalsIgnoreCase("Content-Type");
            }
        }
        if (whole && !hasContentType) {
            b.header("Content-Type", FormBody.typeOf(request.bodyFile.value));
        } else if (bodyMethod && !hasContentType && looksJson(body)) {
            b.header("Content-Type", "application/json");
        }
        applyAuth(b, request, vars);
        if (!cookies.isEmpty()) {
            b.header("Cookie", CookieJar.header(cookies));
        }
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

    static String enc(String s) {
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

    /**
     * How long a request with a file in it may take to be answered: the
     * JDK's limit covers the upload too, and thirty seconds is a few
     * megabytes on a slow line. Cancel ends it at any time.
     */
    static final Duration UPLOAD = Duration.ofMinutes(10);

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
        return exchange(request, resolved, null).response();
    }

    /** How many redirects one send follows before it stops and shows the next one. */
    public static final int MAX_HOPS = 5;

    /**
     * One send, with what became of its redirects.
     *
     * @param response the LAST response: the answer, or the redirect that
     *        was not followed
     * @param hops how many redirects were followed
     * @param stop why the last response, a redirect, was not followed
     * @param pointedTo where that redirect pointed, absolute; null unless
     *        {@code stop} says one was refused. A server wrote it: redact
     *        it before it is shown
     * @param header for {@link Stop#HEADER}, the name of the header that
     *        stopped it, as it would have gone on the wire; else null
     * @param cookies what the jar added, over every hop
     * @param origin where the last response came from, or null when none did
     */
    public record Outcome(ApiResponse response, int hops, Stop stop, String pointedTo, String header,
            CookieJar.Sent cookies, String origin) {

        Outcome(ApiResponse response) {
            this(response, 0, Stop.NONE, null, null);
        }

        public Outcome(ApiResponse response, int hops, Stop stop, String pointedTo, String header) {
            this(response, hops, stop, pointedTo, header, CookieJar.Sent.NOTHING, null);
        }
    }

    /** Why a redirect was not followed. */
    public enum Stop {
        /** Nothing was refused. */
        NONE,
        /**
         * It led to another origin and the request carries a secret
         * variable, an Auth-tab credential, user information or a
         * credential-named parameter in its URL, or a plain variable whose
         * name says credential.
         */
        CREDENTIAL,
        /** It led to another origin and the request sets a header that is not on {@link #SAFE_ACROSS_ORIGINS}. */
        HEADER,
        /**
         * It led to another origin and asked for the request's body again: a
         * 307 or 308, or a 301 or 302 to a PUT or a PATCH, which keep their
         * method and so their body.
         */
        BODY,
        /** It led from https to plain http. */
        CLEARTEXT,
        /** {@link #MAX_HOPS} were followed already. */
        TOO_MANY,
        /** It pointed at something that cannot be read as an address at all: malformed, with no host, or absurdly long. */
        UNREADABLE,
        /** It pointed at something that is not an http or https address ({@code file:}, {@code javascript:}, {@code ws:}). */
        SCHEME
    }

    /**
     * The only request headers that go with a redirect to ANOTHER origin.
     * A request that sets any other header is not followed there at all.
     *
     * <p>The first rule went by the header's NAME ({@link CredentialNames}),
     * and a review measured what a list of credential names is worth: 26 of
     * 94 real ones were not on it, and {@code Fastly-Key},
     * {@code x-functions-key}, {@code X-Honeycomb-Team}, {@code X-Key} and
     * {@code X-Signature} crossed to another site on real sockets. The
     * names of credentials cannot be listed; the names of headers that are
     * NOT credentials can. Each of these says how to read or produce a
     * representation and nothing about who is asking:
     * <ul>
     * <li>{@code Accept}, {@code Accept-Language}, {@code Accept-Encoding}:
     *     what the client can read. A browser sends them to every site.</li>
     * <li>{@code Content-Type}: what the body is. Across origins the body
     *     itself is not sent (see {@link Stop#BODY}), so this describes
     *     nothing.</li>
     * <li>{@code User-Agent}: the client's name, sent to every site.</li>
     * <li>{@code Cache-Control}, {@code Pragma}: whether a cache may
     *     answer.</li>
     * </ul>
     * Not here, on purpose: {@code Referer} and {@code Origin} (a URL the
     * author typed, which may hold a key), {@code If-None-Match} and
     * {@code If-Match} (an opaque tag a server issued to this client),
     * {@code Range} (harmless, and of no use at an address the author
     * never named). A VALUE is not judged: one that names a secret
     * variable, or a plain variable called like a credential, has stopped
     * the redirect already ({@link #carriesCredential}); a literal is the
     * author's own text under a name that says what it is for.
     */
    static final java.util.Set<String> SAFE_ACROSS_ORIGINS = java.util.Set.of(
            "accept", "accept-language", "accept-encoding", "content-type", "user-agent",
            "cache-control", "pragma");

    /**
     * The send, following redirects itself by ONE rule for every request.
     * The JDK's client is told to follow none ({@code HttpClientFactory.
     * sharedNoRedirects}): left to itself it took every header but
     * Authorization and Cookie to another host, and on 307 and 308 the body
     * too (measured, {@code RedirectCarriesSecretsTest}), while the first
     * fix, "a request with a secret variable follows nothing", broke a
     * trailing-slash redirect on the same host and still let a literal
     * {@code X-Api-Key} row go wherever a server pointed.
     *
     * <ul>
     * <li>A redirect to the SAME origin ({@code scheme://host:port},
     *     {@link SecretLedger#originOf}) is followed, with the method
     *     {@link #methodAfter} gives; the body goes with a method that is
     *     kept and stays behind with one that is not.</li>
     * <li>http to https on the SAME host is followed the same way, whatever
     *     the two ports: the party that received the request is the one
     *     sending the person on, and everything in the request has already
     *     gone to it in clear.</li>
     * <li>A redirect to ANOTHER origin carries nothing the author added.
     *     It is followed only when the request carries no secret variable,
     *     no Auth-tab credential, no credential in its URL ({@link
     *     #carriesCredential}), no header outside a short fixed list
     *     ({@link #SAFE_ACROSS_ORIGINS}), and no body that the redirect
     *     would carry on.</li>
     * <li>https to http is never followed, the same host included.</li>
     * <li>A redirect to something that is not http or https is not
     *     followed, and is said as that.</li>
     * <li>At most {@link #MAX_HOPS}; each hop has the first one's timeout,
     *     and only the last response's body is read, under the first
     *     one's cap.</li>
     * </ul>
     * A redirect that is not followed comes back as the answer, with where
     * it pointed.
     *
     * @param jar the cookies of the project this is sent for, or null: each
     *        hop sends those its own address set, and what each answer sets
     *        goes in before the next hop is dialled, so a login that answers
     *        with a redirect arrives logged in. They are never the previous
     *        address's, so they do not come into the rule above
     */
    public Outcome exchange(Request request, SecretVariables.Resolved resolved, CookieJar jar) {
        if (!resolved.missing().isEmpty()) {
            return new Outcome(ApiResponse.failure(0, "not sent: secret variable with no value on this machine "
                    + SecretVariables.braced(resolved.missing())));
        }
        Outcome out = follow(request, resolved, jar);
        // a failure that quotes the resolved URL: each secret back to its {{name}}
        return new Outcome(resolved.redaction(request).failure(out.response()),
                out.hops(), out.stop(), out.pointedTo(), out.header(), out.cookies(), out.origin());
    }

    /**
     * True when the request carries something that must not follow a
     * redirect to another origin whatever its headers are: a secret
     * variable, an Auth-tab credential, a plain variable whose NAME says
     * credential ({@link CredentialNames}; a review sent a plain
     * {@code {{api_key}}} across in a header called {@code X-Tenant}), user
     * information in the URL, or a query parameter named like a
     * credential ({@code ?access_token=}). The headers themselves are
     * {@link #unlistedHeader}'s: a name list could never be complete.
     *
     * @param url the URL of the hop about to be left, as dialled
     */
    static boolean carriesCredential(Request request, SecretVariables.Resolved resolved, String url) {
        if (!resolved.secretValues().isEmpty() || !resolved.kept().isEmpty()) {
            return true;
        }
        if (request.foreignAuthType != null || (request.authType != AuthType.NONE
                && request.authToken != null && !request.authToken.isBlank())) {
            return true;
        }
        if (namesAPlainCredential(request)) {
            return true;
        }
        try {
            URI uri = URI.create(url);
            if (uri.getRawUserInfo() != null) {
                return true;
            }
            String query = uri.getRawQuery();
            for (String pair : query == null ? new String[0] : query.split("[&;]")) {
                int eq = pair.indexOf('=');
                String name = java.net.URLDecoder.decode(eq < 0 ? pair : pair.substring(0, eq),
                        StandardCharsets.UTF_8);
                if (CredentialNames.looksLikeCredential(name)) {
                    return true;
                }
            }
        } catch (IllegalArgumentException unreadable) {
            return true; // what cannot be read is not waved through
        }
        return false;
    }

    /**
     * True when any text of the request that {@link #build} sends names a
     * variable called like a credential. A secret variable has stopped the
     * redirect before this is asked; this is the PLAIN one, which an import
     * or an older workspace may have left in the file.
     */
    private static boolean namesAPlainCredential(Request request) {
        java.util.List<String> texts = new java.util.ArrayList<>();
        texts.add(request.url);
        texts.add(request.sendsText() ? request.body : "");
        for (org.nmox.studio.apiclient.model.ApiModel.Part p : request.form) {
            if (request.sendsForm && FormBody.sent(p)) {
                texts.add(p.name);
                texts.add(p.file ? "" : p.value);
            }
        }
        for (Pair p : request.params) {
            if (p != null && p.enabled) {
                texts.add(p.name);
                texts.add(p.value);
            }
        }
        for (Pair h : request.headers) {
            if (h != null && h.enabled) {
                texts.add(h.name);
                texts.add(h.value);
            }
        }
        for (String text : texts) {
            for (String name : Variables.referenced(text)) {
                if (CredentialNames.looksLikeCredential(name)) {
                    return true;
                }
            }
        }
        return false;
    }

    /**
     * The first header this request sets whose name is not on
     * {@link #SAFE_ACROSS_ORIGINS}, as it would go on the wire; null when
     * every header is on the list.
     */
    static String unlistedHeader(Request request, Map<String, String> vars) {
        for (Pair h : request.headers) {
            if (h != null && h.enabled && h.name != null && !h.name.isBlank()) {
                String name = Variables.resolve(h.name, vars).trim();
                if (!SAFE_ACROSS_ORIGINS.contains(name.toLowerCase(java.util.Locale.ROOT))) {
                    return name;
                }
            }
        }
        return null;
    }

    private static boolean redirect(int status) {
        return status == 301 || status == 302 || status == 303 || status == 307 || status == 308;
    }

    /**
     * The method a followed redirect is asked with: 301 and 302 change only
     * a POST, into a GET; 303 changes everything but GET and HEAD into a
     * GET; 307 and 308 change nothing. That is what the JDK's client did
     * for this studio through 3.16.0 ({@code Redirect.NORMAL}) and what a
     * browser does. The first cut of {@link #follow} turned EVERY method
     * into a GET on 301 and 302: a review sent {@code DELETE /items/5},
     * was pointed at {@code /items/5/}, and got a 200 for a GET that had
     * deleted nothing.
     */
    static String methodAfter(int status, String method) {
        return switch (status) {
            case 301, 302 -> method.equals("POST") ? "GET" : method;
            case 303 -> method.equals("HEAD") ? method : "GET";
            default -> method;
        };
    }

    /** Where a redirect points, absolute; null when the response is no redirect or names no place that can be read. */
    private static String target(String askedUrl, HttpResponse<?> response) {
        if (!redirect(response.statusCode())) {
            return null;
        }
        String location = response.headers().firstValue("location").orElse(null);
        if (location == null || location.isBlank()) {
            return null;
        }
        try {
            return URI.create(askedUrl.trim()).resolve(location.trim()).toString();
        } catch (IllegalArgumentException malformed) {
            return location.trim(); // as sent: not dialable, and said to be so
        }
    }

    /** True for an absolute URL this client dials: http or https, with a host. */
    private static boolean dialable(String absolute) {
        String origin = SecretLedger.originOf(absolute);
        return origin != null && (origin.startsWith("http://") || origin.startsWith("https://"));
    }

    /** True for a target that names a scheme, and not one this client dials: {@code file:}, {@code javascript:}, {@code ws:}. */
    private static boolean otherScheme(String absolute) {
        try {
            String scheme = URI.create(absolute).getScheme();
            return scheme != null && !scheme.equalsIgnoreCase("http") && !scheme.equalsIgnoreCase("https");
        } catch (IllegalArgumentException malformed) {
            return false;
        }
    }

    /**
     * http to https on one host, whatever the ports: the same party, now
     * encrypted. By the host's text as the two URLs spell it; nothing is
     * looked up.
     */
    static boolean upgradeOnTheSameHost(String from, String to) {
        try {
            URI a = URI.create(from.trim());
            URI b = URI.create(to.trim());
            return "http".equalsIgnoreCase(a.getScheme()) && "https".equalsIgnoreCase(b.getScheme())
                    && a.getHost() != null && a.getHost().equalsIgnoreCase(b.getHost());
        } catch (IllegalArgumentException malformed) {
            return false;
        }
    }

    /**
     * The table: may a redirect from {@code from} to {@code to} be
     * followed, and if not, why. {@code NONE} is yes.
     *
     * @param body following it would send the request's body again, to {@code to}
     */
    static Stop stop(Request request, SecretVariables.Resolved resolved, String from, String to,
            boolean body, int hops) {
        String here = SecretLedger.originOf(from);
        String there = SecretLedger.originOf(to);
        if (here != null && here.startsWith("https://") && there.startsWith("http://")) {
            return Stop.CLEARTEXT;
        }
        if (hops >= MAX_HOPS) {
            return Stop.TOO_MANY;
        }
        if (there.equals(here)) {
            return Stop.NONE;
        }
        if (body && (request.sendsSignIn() // a yes named the address the code goes to, port and all
                || request.sendsBodyFile()
                || request.sendsForm && request.form.stream().anyMatch(p -> FormBody.sent(p) && p.file))) {
            return Stop.BODY; // a file was agreed to for one origin, port and all (FormFiles): not even an upgrade takes it on
        }
        if (upgradeOnTheSameHost(from, to)) {
            return Stop.NONE;
        }
        if (carriesCredential(request, resolved, from)) {
            return Stop.CREDENTIAL;
        }
        if (unlistedHeader(request, resolved.vars()) != null) {
            return Stop.HEADER;
        }
        return body ? Stop.BODY : Stop.NONE;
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
        return exchange(request, SecretVariables.Resolved.plain(vars), null).response();
    }

    private Outcome follow(Request request, SecretVariables.Resolved resolved, CookieJar jar) {
        Map<String, String> vars = resolved.vars();
        Credential credential = credential(request, vars);
        if (credential != Credential.PRESENT) {
            return new Outcome(ApiResponse.failure(0, "not sent: credential " + credential));
        }
        if (request.sendsSignIn() && !request.bodyEncoded) {
            return new Outcome(ApiResponse.failure(0, "not sent: a sign-in that was not made into a request"));
        }
        long start = System.nanoTime();
        int hops = 0;
        Stop stop = Stop.NONE;
        String pointedTo = null;
        String header = null;
        java.util.Set<Map.Entry<String, String>> sent = new java.util.LinkedHashSet<>(); // one cookie over two hops is one
        boolean ownCookies = request.headers.stream().anyMatch(h -> h != null && h.enabled && h.name != null
                && Variables.resolve(h.name, vars).trim().equalsIgnoreCase("Cookie"));
        try {
            String url = resolvedUrl(request, vars);
            String method = request.method;
            HttpResponse<java.io.InputStream> response;
            while (true) {
                List<Map.Entry<String, String>> cookies = jar == null || ownCookies ? List.of() : jar.forUrl(url);
                HttpRequest wire = build(request, vars, url, method, cookies);
                sent.addAll(cookies);
                response = client.send(wire, HttpResponse.BodyHandlers.ofInputStream());
                if (jar != null) {
                    jar.take(url, response.headers().allValues("set-cookie"));
                }
                String to = target(url, response);
                if (to == null) {
                    break;
                }
                if (!dialable(to)) {
                    stop = otherScheme(to) ? Stop.SCHEME : Stop.UNREADABLE;
                    pointedTo = to;
                    break; // nowhere this client goes: the redirect is the answer
                }
                String next = methodAfter(response.statusCode(), method);
                boolean body = next.equals(method) && hasBody(request, vars, method);
                stop = stop(request, resolved, url, to, body, hops);
                if (stop != Stop.NONE) {
                    pointedTo = to;
                    header = stop == Stop.HEADER ? unlistedHeader(request, vars) : null;
                    break;
                }
                // not read: closing it lets go of the rest of a redirect's body
                response.body().close();
                hops++;
                url = to;
                method = next;
            }
            ApiResponse last = read(response, start);
            return new Outcome(last, hops, stop, pointedTo, header, CookieJar.Sent.of(sent),
                    SecretLedger.originOf(url));
        } catch (InterruptedException cancelled) {
            // a Cancel press interrupts the send worker (the RP is
            // created interruptible) — this is a user verdict, not a
            // network failure, and the flag must be restored for the
            // pool thread
            Thread.currentThread().interrupt();
            long ms = (System.nanoTime() - start) / 1_000_000;
            return new Outcome(ApiResponse.failure(ms, CANCELLED), hops, Stop.NONE, null, null,
                    CookieJar.Sent.of(sent), null);
        } catch (Exception ex) {
            long ms = (System.nanoTime() - start) / 1_000_000;
            return new Outcome(ApiResponse.failure(ms, why(ex)), hops, Stop.NONE, null, null,
                    CookieJar.Sent.of(sent), null);
        }
    }

    /**
     * What went wrong, in words. The JDK reports the two commonest failures,
     * a server that is not running and a name that does not exist, as a
     * {@code ConnectException} with no message. The address is not repeated:
     * it can hold a secret.
     */
    static String why(Exception ex) {
        if (ex instanceof java.net.ConnectException && ex.getMessage() == null) {
            for (Throwable t = ex; t != null; t = t.getCause()) {
                if (t instanceof java.nio.channels.UnresolvedAddressException) {
                    return Bundle.ApiClient_noSuchHost();
                }
            }
            return Bundle.ApiClient_nothingThere();
        }
        Throwable said = ex;
        for (Throwable in = said.getCause(); in != null && said.getMessage() != null && (said.getMessage().equals(in.toString())
                || said.getMessage().equals(in.getMessage())); in = said.getCause()) {
            said = in; // the JDK's wrapping puts a class name in front of the words
        }
        return said.getMessage() == null ? said.getClass().getSimpleName() : said.getMessage();
    }

    /** The last response of a send, its body read under the cap. */
    private static ApiResponse read(HttpResponse<java.io.InputStream> response, long start)
            throws java.io.IOException {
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
