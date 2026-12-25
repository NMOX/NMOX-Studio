package org.nmox.studio.apiclient.api;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.nmox.studio.apiclient.api.ApiClient.Outcome;
import org.nmox.studio.apiclient.api.ApiClient.Stop;
import org.nmox.studio.apiclient.api.SecretVariables.Resolved;
import org.nmox.studio.apiclient.model.ApiModel.AuthType;
import org.nmox.studio.apiclient.model.ApiModel.Pair;
import org.nmox.studio.apiclient.model.ApiModel.Request;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Where a request goes when a server points it somewhere else, measured
 * against two real in-JVM servers: one rule for every request, one test
 * per row of its table.
 *
 * <p>The history. Left to the JDK's client ({@code Redirect.NORMAL}), a
 * cross-host 301, 302, 303, 307 or 308 dropped {@code Authorization} and
 * {@code Cookie} but forwarded every other header, so an {@code X-Api-Key}
 * arrived at the new host, and on 307 and 308 the POST body went too
 * (measured on JDK 25.0.5 by this class's first version). The first rule
 * built on that, "a request with a secret VARIABLE follows nothing", was
 * wrong twice: it broke a trailing-slash redirect on the same host, and a
 * key typed into a header row was no variable, so it still went wherever
 * a server said.
 *
 * <p>The second rule went by a header's NAME ({@link CredentialNames}),
 * and a third review measured that too: {@code Fastly-Key},
 * {@code x-functions-key}, {@code X-Honeycomb-Team}, {@code X-Key} and
 * {@code X-Signature} crossed on real sockets, and 26 of 94 real credential
 * header names were not on the list. A list of credential names cannot be
 * complete; the list of headers that are NOT credentials is seven long.
 *
 * <p>The rule now ({@link ApiClient#exchange}; the client follows nothing
 * by itself):
 * <pre>
 *   same origin                         followed (301/302: a POST goes on as
 *                                       a GET without its body, any other
 *                                       method and its body are kept; 303: a
 *                                       GET unless HEAD; 307/308: kept)
 *   http to https on the same host      followed the same way, whatever the
 *                                       two ports
 *   another origin: no secret, no       followed, except where the body
 *   credential, no header outside the   would go with it
 *   safe list
 *   another origin, a secret or a       not followed
 *   credential
 *   another origin, a header outside    not followed, and the header named
 *   the safe list
 *   https to http                       never followed, the same host included
 *   something that is not http(s)       not followed, and said as that
 *   a sixth redirect                    not followed
 * </pre>
 * An origin is {@code scheme://host:port}. "A secret or a credential" is a
 * secret variable, an Auth-tab credential, a plain variable named like a
 * credential, user information in the URL, or a query parameter whose NAME
 * {@link CredentialNames} flags. The safe list is
 * {@link ApiClient#SAFE_ACROSS_ORIGINS}.
 */
class RedirectCarriesSecretsTest {

    private static final String SECRET = "HEADERSECRET-4471";

    private HttpServer first;
    private HttpServer other;
    private final List<String> firstHeard = Collections.synchronizedList(new ArrayList<>());
    private final List<String> otherHeard = Collections.synchronizedList(new ArrayList<>());

    private static String heard(HttpExchange ex) throws java.io.IOException {
        String body = new String(ex.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
        return ex.getRequestMethod() + " " + ex.getRequestURI()
                + " X-Api-Key=" + ex.getRequestHeaders().getFirst("X-Api-Key")
                + " Authorization=" + ex.getRequestHeaders().getFirst("Authorization")
                + " body=" + body;
    }

    @BeforeEach
    void serve() throws Exception {
        other = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        other.createContext("/", ex -> {
            otherHeard.add(heard(ex));
            byte[] body = "the other site".getBytes(StandardCharsets.UTF_8);
            ex.sendResponseHeaders(200, ex.getRequestMethod().equals("HEAD") ? -1 : body.length);
            if (!ex.getRequestMethod().equals("HEAD")) {
                ex.getResponseBody().write(body);
            }
            ex.close();
        });
        other.start();
        first = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        // /go/<status>/<same|other>: one redirect, to this server's /landed or the other one's
        first.createContext("/go/", ex -> {
            firstHeard.add(heard(ex));
            String[] parts = ex.getRequestURI().getPath().split("/");
            // "localhost", not 127.0.0.1: another HOST as the client sees it, not only another port
            ex.getResponseHeaders().add("Location", parts[3].equals("same") ? "/landed"
                    : "http://localhost:" + other.getAddress().getPort() + "/landed");
            ex.sendResponseHeaders(Integer.parseInt(parts[2]), -1);
            ex.close();
        });
        first.createContext("/landed", ex -> {
            firstHeard.add(heard(ex));
            byte[] body = "the same site".getBytes(StandardCharsets.UTF_8);
            ex.sendResponseHeaders(200, ex.getRequestMethod().equals("HEAD") ? -1 : body.length);
            if (!ex.getRequestMethod().equals("HEAD")) {
                ex.getResponseBody().write(body);
            }
            ex.close();
        });
        // a directory without its slash: the commonest redirect there is
        first.createContext("/pets", ex -> {
            firstHeard.add(heard(ex));
            if (ex.getRequestURI().getPath().equals("/pets")) {
                ex.getResponseHeaders().add("Location", "/pets/");
                ex.sendResponseHeaders(301, -1);
            } else {
                ex.sendResponseHeaders(204, -1);
            }
            ex.close();
        });
        first.createContext("/loop", ex -> {
            firstHeard.add(heard(ex));
            ex.getResponseHeaders().add("Location", "/loop");
            ex.sendResponseHeaders(302, -1);
            ex.close();
        });
        // here first, and only then away
        first.createContext("/chain", ex -> {
            firstHeard.add(heard(ex));
            ex.getResponseHeaders().add("Location", "/go/302/other");
            ex.sendResponseHeaders(302, -1);
            ex.close();
        });
        first.createContext("/nowhere", ex -> {
            firstHeard.add(heard(ex));
            ex.sendResponseHeaders(302, -1);
            ex.close();
        });
        first.createContext("/mail", ex -> {
            firstHeard.add(heard(ex));
            ex.getResponseHeaders().add("Location", "mailto:someone@example.com");
            ex.sendResponseHeaders(302, -1);
            ex.close();
        });
        first.start();
    }

    @AfterEach
    void stop() {
        first.stop(0);
        other.stop(0);
    }

    private String here() {
        return "http://127.0.0.1:" + first.getAddress().getPort();
    }

    private String there() {
        return "http://localhost:" + other.getAddress().getPort() + "/landed";
    }

    private static final int[] ALL = {301, 302, 303, 307, 308};

    /** A request with nothing in it that could be a credential. */
    private Request plain(String method, String path) {
        Request r = new Request();
        r.method = method;
        r.url = here() + path;
        r.headers.add(new Pair("Accept", "application/json"));
        if (method.equals("POST")) {
            r.body = "{\"name\":\"Rex\"}";
        }
        return r;
    }

    /** The same, with a secret variable in a header. */
    private Request secret(String method, String path) {
        Request r = plain(method, path);
        r.headers.add(new Pair("X-Api-Key", "{{api_key}}"));
        return r;
    }

    private static final Resolved NONE = Resolved.plain(Map.of());
    private static final Resolved WITH_SECRET =
            new Resolved(Map.of("api_key", SECRET), List.of(), Map.of("api_key", SECRET));

    private Outcome send(Request r, Resolved resolved) {
        firstHeard.clear();
        otherHeard.clear();
        return new ApiClient().exchange(r, resolved, null);
    }

    // ---- same origin ----

    @Test
    @DisplayName("same origin, with a secret: a missing trailing slash is followed, and the secret goes where it was already going")
    void sameOriginIsFollowedWithASecret() {
        Outcome got = send(secret("GET", "/pets"), WITH_SECRET);

        assertThat(got.response().status()).as("the final response is the one shown").isEqualTo(204);
        assertThat(got.hops()).isEqualTo(1);
        assertThat(got.stop()).isEqualTo(Stop.NONE);
        assertThat(got.pointedTo()).isNull();
        assertThat(firstHeard).containsExactly(
                "GET /pets X-Api-Key=" + SECRET + " Authorization=null body=",
                "GET /pets/ X-Api-Key=" + SECRET + " Authorization=null body=");
        assertThat(otherHeard).isEmpty();
    }

    @Test
    @DisplayName("same origin, 301/302/303: a POST goes on as a GET without its body; a GET and a HEAD stay what they were")
    void sameOrigin301To303TurnAPostIntoAGet() {
        for (int code : new int[] {301, 302, 303}) {
            Outcome got = send(secret("POST", "/go/" + code + "/same"), WITH_SECRET);
            assertThat(got.response().body()).as(String.valueOf(code)).isEqualTo("the same site");
            assertThat(got.hops()).isEqualTo(1);
            assertThat(firstHeard).as(String.valueOf(code)).containsExactly(
                    "POST /go/" + code + "/same X-Api-Key=" + SECRET + " Authorization=null body={\"name\":\"Rex\"}",
                    "GET /landed X-Api-Key=" + SECRET + " Authorization=null body=");

            send(plain("GET", "/go/" + code + "/same"), NONE);
            assertThat(firstHeard.get(1)).as("GET %s", code).startsWith("GET /landed ");
            Outcome head = send(plain("HEAD", "/go/" + code + "/same"), NONE);
            assertThat(firstHeard.get(1)).as("HEAD %s", code).startsWith("HEAD /landed ");
            assertThat(head.response().status()).isEqualTo(200);
        }
    }

    @Test
    @DisplayName("same origin, 307/308: the method and the body are kept, and an Auth-tab token with them")
    void sameOrigin307And308KeepMethodAndBody() {
        for (int code : new int[] {307, 308}) {
            Request r = secret("POST", "/go/" + code + "/same");
            r.authType = AuthType.BEARER;
            r.authToken = "typed-token-123";

            Outcome got = send(r, WITH_SECRET);

            assertThat(got.response().status()).as(String.valueOf(code)).isEqualTo(200);
            assertThat(got.hops()).isEqualTo(1);
            assertThat(firstHeard).as(String.valueOf(code)).containsExactly(
                    "POST /go/" + code + "/same X-Api-Key=" + SECRET
                            + " Authorization=Bearer typed-token-123 body={\"name\":\"Rex\"}",
                    "POST /landed X-Api-Key=" + SECRET
                            + " Authorization=Bearer typed-token-123 body={\"name\":\"Rex\"}");
        }
    }

    private static final String[] METHODS = {"GET", "HEAD", "POST", "PUT", "PATCH", "DELETE", "OPTIONS"};

    /**
     * R1/M1 of the fourth review: every method and every status, through
     * this client and through one set to {@code Redirect.NORMAL}, which is
     * what 3.16.0 sent with. What the second server request was, method,
     * path and body, must be the same.
     */
    @Test
    @DisplayName("every method on every redirect status arrives as it does through a client set to Redirect.NORMAL (a HEAD on a 303 stays a HEAD): a DELETE stays a DELETE")
    void everyMethodAndStatusAsTheJdkFollowsIt() throws Exception {
        java.net.http.HttpClient jdk = java.net.http.HttpClient.newBuilder()
                .followRedirects(java.net.http.HttpClient.Redirect.NORMAL).build();
        for (String method : METHODS) {
            for (int code : ALL) {
                Request r = plain(method, "/go/" + code + "/same");
                r.body = "PAYLOAD";
                firstHeard.clear();
                jdk.send(ApiClient.build(r, Map.of()), java.net.http.HttpResponse.BodyHandlers.ofString());
                List<String> expected = List.copyOf(firstHeard);
                assertThat(expected).as("%s %s through the JDK", method, code).hasSize(2);

                Outcome got = send(r, NONE);

                assertThat(got.stop()).as("%s %s", method, code).isEqualTo(Stop.NONE);
                if (method.equals("HEAD") && code == 303) {
                    // the one difference, on purpose: the JDK asks a HEAD on as a GET and downloads the page
                    assertThat(expected.get(1)).startsWith("GET /landed ");
                    assertThat(firstHeard.get(1)).startsWith("HEAD /landed ");
                    continue;
                }
                assertThat(firstHeard).as("%s %s", method, code).isEqualTo(expected);
            }
        }
    }

    @Test
    @DisplayName("the method table, as decided: 301 and 302 change only POST, 303 everything but GET and HEAD, 307 and 308 nothing")
    void theMethodTable() {
        for (String method : METHODS) {
            for (int code : new int[] {301, 302}) {
                assertThat(ApiClient.methodAfter(code, method)).as("%s %s", method, code)
                        .isEqualTo(method.equals("POST") ? "GET" : method);
            }
            assertThat(ApiClient.methodAfter(303, method)).as("%s 303", method)
                    .isEqualTo(method.equals("HEAD") ? "HEAD" : "GET");
            for (int code : new int[] {307, 308}) {
                assertThat(ApiClient.methodAfter(code, method)).as("%s %s", method, code).isEqualTo(method);
            }
        }
    }

    @Test
    @DisplayName("another origin, 301/302 with a PUT or PATCH body: the method is kept, so the body would go along, so it is not followed; a DELETE is, as a DELETE")
    void crossOrigin301KeepsTheBodyOfAPutHome() {
        for (int code : new int[] {301, 302}) {
            for (String method : new String[] {"PUT", "PATCH"}) {
                Request r = plain(method, "/go/" + code + "/other");
                r.body = "PAYLOAD";
                Outcome got = send(r, NONE);
                assertThat(got.stop()).as("%s %s", method, code).isEqualTo(Stop.BODY);
                assertThat(otherHeard).as("%s %s", method, code).isEmpty();
                r.body = "";
                assertThat(send(r, NONE).stop()).as("%s %s, no body", method, code).isEqualTo(Stop.NONE);
                assertThat(otherHeard.get(0)).startsWith(method + " /landed ");
            }
            Request delete = plain("DELETE", "/go/" + code + "/other");
            delete.body = "typed, and never sent by a DELETE";
            assertThat(send(delete, NONE).stop()).as("DELETE %s", code).isEqualTo(Stop.NONE);
            assertThat(otherHeard).containsExactly("DELETE /landed X-Api-Key=null Authorization=null body=");
        }
        Request put = plain("PUT", "/go/303/other");
        put.body = "PAYLOAD";
        assertThat(send(put, NONE).stop()).as("a 303 leaves the body behind").isEqualTo(Stop.NONE);
        assertThat(otherHeard).containsExactly("GET /landed X-Api-Key=null Authorization=null body=");
    }

    // ---- another origin, nothing that could be a credential ----

    @Test
    @DisplayName("another origin, no credential: a GET is followed on every status, and the response shown is the other site's")
    void crossOriginIsFollowedWithoutACredential() {
        for (int code : ALL) {
            Outcome got = send(plain("GET", "/go/" + code + "/other"), NONE);

            assertThat(got.response().body()).as(String.valueOf(code)).isEqualTo("the other site");
            assertThat(got.hops()).isEqualTo(1);
            assertThat(got.stop()).isEqualTo(Stop.NONE);
            assertThat(otherHeard).as(String.valueOf(code))
                    .containsExactly("GET /landed X-Api-Key=null Authorization=null body=");
        }
    }

    @Test
    @DisplayName("another origin, no credential, 301/302/303: a POST is followed as a GET, and its body stays behind")
    void crossOrigin301To303DropTheBody() {
        for (int code : new int[] {301, 302, 303}) {
            Outcome got = send(plain("POST", "/go/" + code + "/other"), NONE);

            assertThat(got.hops()).as(String.valueOf(code)).isEqualTo(1);
            assertThat(otherHeard).as(String.valueOf(code))
                    .containsExactly("GET /landed X-Api-Key=null Authorization=null body=");
        }
    }

    @Test
    @DisplayName("another origin, 307/308 with a body: NOT followed, the body goes nowhere it was not sent; without a body it is")
    void crossOrigin307WithABodyIsNotFollowed() {
        for (int code : new int[] {307, 308}) {
            Outcome got = send(plain("POST", "/go/" + code + "/other"), NONE);

            assertThat(otherHeard).as("%s: the other site heard nothing", code).isEmpty();
            assertThat(got.response().status()).as("the redirect is the answer").isEqualTo(code);
            assertThat(got.stop()).isEqualTo(Stop.BODY);
            assertThat(got.hops()).isZero();
            assertThat(got.pointedTo()).isEqualTo(there());

            Request empty = plain("POST", "/go/" + code + "/other");
            empty.body = "";
            Outcome followed = send(empty, NONE);
            assertThat(followed.stop()).as("%s with nothing to carry", code).isEqualTo(Stop.NONE);
            assertThat(otherHeard).containsExactly("POST /landed X-Api-Key=null Authorization=null body=");
        }
    }

    // ---- another origin, with something that could be a credential ----

    @Test
    @DisplayName("another origin, a secret variable: not followed on any status or method; the other site hears nothing")
    void aSecretVariableDoesNotCrossOrigins() {
        for (int code : ALL) {
            for (String method : new String[] {"GET", "POST"}) {
                Request r = secret(method, "/go/" + code + "/other");

                Outcome got = send(r, WITH_SECRET);

                assertThat(otherHeard).as("%s %s: nothing reached the other site", method, code).isEmpty();
                assertThat(got.response().status()).isEqualTo(code);
                assertThat(got.stop()).isEqualTo(Stop.CREDENTIAL);
                assertThat(got.pointedTo()).isEqualTo(there());
                assertThat(ApiClient.redirectTarget(ApiClient.resolvedUrl(r, WITH_SECRET.vars()), got.response()))
                        .isEqualTo(there());
            }
        }
    }

    @Test
    @DisplayName("another origin, a secret variable that this request does not even name: still not followed")
    void aSecretInPlayIsEnough() {
        // the URL names it; the header that would cross does not. The rule does not try to tell
        Request r = plain("GET", "/go/302/other?note={{api_key}}");

        Outcome got = send(r, WITH_SECRET);

        assertThat(got.stop()).isEqualTo(Stop.CREDENTIAL);
        assertThat(otherHeard).isEmpty();
    }

    @Test
    @DisplayName("another origin, an Auth-tab token: not followed (the JDK dropped the header; the rule does not send the request at all)")
    void anAuthTabCredentialDoesNotCrossOrigins() {
        for (AuthType type : new AuthType[] {AuthType.BEARER, AuthType.BASIC}) {
            Request r = plain("GET", "/go/302/other");
            r.authType = type;
            r.authToken = type == AuthType.BASIC ? "deploy:hunter2" : "typed-token-123";

            Outcome got = send(r, NONE);

            assertThat(got.stop()).as(type.name()).isEqualTo(Stop.CREDENTIAL);
            assertThat(otherHeard).as(type.name()).isEmpty();
        }
        // An auth type this release does not know is never sent at all (credential() refuses it
        // first), so no send can show this row: the decision is asked directly, to keep it true
        // on the day such a request can be sent.
        Request foreign = plain("GET", "/x");
        foreign.foreignAuthType = "oauth2";
        assertThat(ApiClient.carriesCredential(foreign, NONE, here() + "/x")).isTrue();
    }

    /**
     * R3: the names the review sent across, and more of the kind no list
     * had. None is on {@link CredentialNames}' mind for the rule now; what
     * stops each is that it is not one of the seven.
     */
    private static final String[] NOT_ON_ANY_LIST = {
        "X-Api-Key", "Cookie", "Authorization", "X-Auth-Token", "Proxy-Authorization",
        "Fastly-Key", "x-functions-key", "X-Honeycomb-Team", "X-Key", "X-Signature",
        "X-Tenant", "DD-API-KEY", "X-Shopify-Access-Token", "Ocp-Apim-Subscription-Key", "PRIVATE-TOKEN",
        "X-Vault-Token", "CF-Access-Client-Secret", "X-Request-Id", "Referer", "Origin", "If-None-Match"};

    @Test
    @DisplayName("another origin, ANY header outside the safe list (typed in, no variable at all): not followed, and the header is named. The JDK forwarded each")
    void aHeaderOutsideTheSafeListDoesNotCrossOrigins() {
        for (String name : NOT_ON_ANY_LIST) {
            Request r = plain("GET", "/go/301/other");
            r.headers.add(new Pair(name, "typed-in-9931"));

            Outcome got = send(r, NONE);

            assertThat(got.stop()).as(name).isEqualTo(Stop.HEADER);
            assertThat(got.header()).as("the sentence names it as the request spells it").isEqualTo(name);
            assertThat(otherHeard).as(name + " did not cross").isEmpty();
            assertThat(got.response().status()).isEqualTo(301);
            assertThat(got.pointedTo()).isEqualTo(there());
        }
        // a row that is switched off is not sent, so it stops nothing
        Request off = plain("GET", "/go/301/other");
        Pair row = new Pair("X-Api-Key", "typed-in-9931");
        row.enabled = false;
        off.headers.add(row);
        Outcome followed = send(off, NONE);
        assertThat(followed.stop()).isEqualTo(Stop.NONE);
        assertThat(followed.header()).isNull();
        assertThat(otherHeard).containsExactly("GET /landed X-Api-Key=null Authorization=null body=");
        // a header whose NAME is a plain variable is judged by what the name comes to
        Request named = plain("GET", "/go/301/other");
        named.headers.add(new Pair("{{h}}", "v"));
        Outcome byName = send(named, Resolved.plain(Map.of("h", "X-Team")));
        assertThat(byName.stop()).isEqualTo(Stop.HEADER);
        assertThat(byName.header()).isEqualTo("X-Team");
        assertThat(send(named, Resolved.plain(Map.of("h", "accept-language"))).stop())
                .as("and one that comes to a safe name is followed").isEqualTo(Stop.NONE);
    }

    @Test
    @DisplayName("another origin: each of the seven safe headers, alone and in any letter case, is followed and arrives; the list is exactly those seven")
    void eachSafeHeaderAloneIsFollowed() {
        assertThat(ApiClient.SAFE_ACROSS_ORIGINS).containsExactlyInAnyOrder("accept", "accept-language",
                "accept-encoding", "content-type", "user-agent", "cache-control", "pragma");
        other.createContext("/landed", ex -> {
            StringBuilder all = new StringBuilder("GET /landed");
            for (String name : new String[] {"Accept", "Accept-Language", "Accept-Encoding", "Content-Type",
                "User-Agent", "Cache-Control", "Pragma"}) {
                String value = ex.getRequestHeaders().getFirst(name);
                if ("sent-7".equals(value)) {
                    all.append(' ').append(name).append('=').append(value);
                }
            }
            otherHeard.add(all.toString());
            ex.sendResponseHeaders(204, -1);
            ex.close();
        });
        Map<String, String> spelled = new java.util.LinkedHashMap<>();
        spelled.put("Accept", "Accept");
        spelled.put("accept-language", "Accept-Language");
        spelled.put("ACCEPT-ENCODING", "Accept-Encoding");
        spelled.put("Content-Type", "Content-Type");
        spelled.put("user-agent", "User-Agent");
        spelled.put("Cache-control", "Cache-Control");
        spelled.put("pRAGMA", "Pragma");
        spelled.forEach((typed, canonical) -> {
            Request r = new Request();
            r.method = "GET";
            r.url = here() + "/go/302/other";
            r.headers.add(new Pair(typed, "sent-7"));

            Outcome got = send(r, NONE);

            assertThat(got.stop()).as(typed).isEqualTo(Stop.NONE);
            assertThat(got.hops()).as(typed).isEqualTo(1);
            assertThat(otherHeard).as(typed).containsExactly("GET /landed " + canonical + "=sent-7");
        });
    }

    @Test
    @DisplayName("R8: a PLAIN variable named like a credential, wherever the request uses it: not followed to another origin, under a safe header too")
    void aPlainVariableNamedLikeACredentialDoesNotCross() {
        // an import or an older workspace leaves {{api_key}} plain: in the file, and no secret by the model's rule
        Resolved plainKey = Resolved.plain(Map.of("api_key", "plain-but-a-key-5512", "page", "2"));
        java.util.function.Consumer<Request> stops = r -> {
            Outcome got = send(r, plainKey);
            assertThat(got.stop()).as(r.url + " " + r.headers.size()).isEqualTo(Stop.CREDENTIAL);
            assertThat(otherHeard).isEmpty();
        };
        Request header = plain("GET", "/go/302/other");
        header.headers.add(new Pair("Accept-Language", "{{api_key}}"));
        stops.accept(header);

        stops.accept(plain("GET", "/go/302/other?note={{api_key}}"));

        Request param = plain("GET", "/go/302/other");
        param.params.add(new Pair("note", "{{api_key}}"));
        stops.accept(param);

        Request body = plain("POST", "/go/302/other");
        body.body = "{\"k\":\"{{api_key}}\"}";
        stops.accept(body);

        // an ordinary plain variable, and a credential-named one in a row that is switched off: followed
        Request ordinary = plain("GET", "/go/302/other?page={{page}}");
        Pair off = new Pair("Accept-Language", "{{api_key}}");
        off.enabled = false;
        ordinary.headers.add(off);
        assertThat(send(ordinary, plainKey).stop()).isEqualTo(Stop.NONE);
        assertThat(otherHeard).hasSize(1);
        // a text the request keeps and does not send, behind its form
        Request behind = plain("POST", "/go/302/other");
        behind.body = "{{api_key}}";
        FormBody.use(behind, List.of(new org.nmox.studio.apiclient.model.ApiModel.Part("page", "2", false)));
        assertThat(send(behind, plainKey).stop()).isEqualTo(Stop.NONE);
    }

    @Test
    @DisplayName("another origin, a query parameter named like a credential, or user:password@ in the URL: not followed")
    void aCredentialInTheUrlDoesNotCrossOrigins() {
        Request param = plain("GET", "/go/302/other");
        param.params.add(new Pair("access_token", "typed-in-9931"));
        assertThat(send(param, NONE).stop()).isEqualTo(Stop.CREDENTIAL);
        assertThat(otherHeard).isEmpty();

        Request inline = plain("GET", "/go/302/other?api_key=typed-in-9931");
        assertThat(send(inline, NONE).stop()).isEqualTo(Stop.CREDENTIAL);
        assertThat(otherHeard).isEmpty();

        Request ordinary = plain("GET", "/go/302/other");
        ordinary.params.add(new Pair("page", "2"));
        assertThat(send(ordinary, NONE).stop()).as("?page=2 is nobody's credential").isEqualTo(Stop.NONE);

        assertThat(ApiClient.carriesCredential(plain("GET", "/x"), NONE, "http://deploy:pw@127.0.0.1:1/x"))
                .as("user information").isTrue();
        assertThat(ApiClient.carriesCredential(plain("GET", "/x"), NONE, "http://127.0.0.1:1/x?q=a b"))
                .as("a URL that cannot be read is not waved through").isTrue();
        assertThat(ApiClient.carriesCredential(plain("GET", "/x"), NONE, "http://127.0.0.1:1/x?page=2")).isFalse();
    }

    // ---- https to http, and too many ----

    @Test
    @DisplayName("the decision, row by row: https to http is never followed; http to https on the SAME host is, with a secret and whatever the ports; to another host it is not")
    void httpsToHttpIsNeverFollowed() {
        Request r = plain("GET", "/x");
        // the table itself; the same rows are sent over real TLS sockets in RedirectOverTlsTest
        assertThat(ApiClient.stop(r, NONE, "https://api.example.com/x", "http://api.example.com/x", false, 0))
                .as("the same name, the lock taken off").isEqualTo(Stop.CLEARTEXT);
        assertThat(ApiClient.stop(r, NONE, "https://api.example.com/x", "http://api.example.com:443/x", false, 0))
                .as("the same port, in clear").isEqualTo(Stop.CLEARTEXT);
        assertThat(ApiClient.stop(r, NONE, "https://api.example.com/x", "http://other.example/x", false, 0))
                .isEqualTo(Stop.CLEARTEXT);
        assertThat(ApiClient.stop(r, NONE, "http://api.example.com/x", "https://api.example.com/x", false, 0))
                .as("up to https, nothing to carry: followed").isEqualTo(Stop.NONE);
        Request s = secret("POST", "/x");
        assertThat(ApiClient.stop(s, WITH_SECRET, "http://api.example.com/x", "https://api.example.com/x", false, 0))
                .as("up to https on the same host with a secret: the party that received it in clear"
                        + " is the one sending the person on").isEqualTo(Stop.NONE);
        assertThat(ApiClient.stop(s, WITH_SECRET, "http://api.example.com:8080/x", "https://API.example.com:8443/x",
                true, 0)).as("the ports may differ, the name's case too, and a 308 keeps its body")
                .isEqualTo(Stop.NONE);
        assertThat(ApiClient.stop(s, WITH_SECRET, "http://api.example.com/x", "https://api.example.com.evil.test/x",
                false, 0)).as("another host, up to https: another site").isEqualTo(Stop.CREDENTIAL);
        assertThat(ApiClient.stop(s, WITH_SECRET, "http://api.example.com/x", "https://example.com/x",
                false, 0)).as("the parent domain is another host").isEqualTo(Stop.CREDENTIAL);
        assertThat(ApiClient.stop(s, WITH_SECRET, "http://api.example.com/x", "http://api.example.com:8080/x",
                false, 0)).as("http to http on another port is another origin: only the upgrade is excused")
                .isEqualTo(Stop.CREDENTIAL);
        assertThat(ApiClient.stop(s, WITH_SECRET, "https://api.example.com/x", "https://api.example.com:8443/x",
                false, 0)).as("https to https on another port: another origin").isEqualTo(Stop.CREDENTIAL);
        assertThat(ApiClient.stop(s, WITH_SECRET, "https://api.example.com/x", "http://api.example.com/x",
                false, 0)).as("never the reverse").isEqualTo(Stop.CLEARTEXT);
        assertThat(ApiClient.stop(s, WITH_SECRET, "https://api.example.com/x",
                "https://api.example.com:443/y", true, 0))
                .as("443 written out is the same origin").isEqualTo(Stop.NONE);
        assertThat(ApiClient.upgradeOnTheSameHost("http://a.example/x", "https://a.example/y")).isTrue();
        assertThat(ApiClient.upgradeOnTheSameHost("https://a.example/x", "https://a.example:8443/y")).isFalse();
        assertThat(ApiClient.upgradeOnTheSameHost("http://a.example/x", "http://a.example:81/y")).isFalse();
        assertThat(ApiClient.upgradeOnTheSameHost("http://a.example/x", "https://b.example/y")).isFalse();
        assertThat(ApiClient.upgradeOnTheSameHost("http://a.example/x", "https:///y")).as("no host").isFalse();
        assertThat(ApiClient.upgradeOnTheSameHost("http://a.example/x", "https://a b/y")).as("unreadable").isFalse();
    }

    @Test
    @DisplayName("five redirects are followed and the sixth is shown: a loop ends, and says where it was still pointing")
    void aSixthRedirectIsNotFollowed() {
        Outcome got = send(plain("GET", "/loop"), NONE);

        assertThat(firstHeard).as("the first request and five followed").hasSize(6);
        assertThat(got.hops()).isEqualTo(5).isEqualTo(ApiClient.MAX_HOPS);
        assertThat(got.stop()).isEqualTo(Stop.TOO_MANY);
        assertThat(got.response().status()).isEqualTo(302);
        assertThat(got.pointedTo()).isEqualTo(here() + "/loop");
    }

    @Test
    @DisplayName("a chain: here first (followed), then away with a secret (not followed): one hop, and the other site hears nothing")
    void aChainStopsWhereItLeavesTheOrigin() {
        Outcome got = send(secret("GET", "/chain"), WITH_SECRET);

        assertThat(got.hops()).isEqualTo(1);
        assertThat(got.stop()).isEqualTo(Stop.CREDENTIAL);
        assertThat(got.pointedTo()).isEqualTo(there());
        assertThat(firstHeard).hasSize(2);
        assertThat(otherHeard).isEmpty();

        // and with nothing to carry the whole chain is walked
        Outcome walked = send(plain("GET", "/chain"), NONE);
        assertThat(walked.hops()).isEqualTo(2);
        assertThat(walked.response().body()).isEqualTo("the other site");
    }

    @Test
    @DisplayName("a 302 that names no place is the answer, and nothing is called refused; one that names a place that is not http(s) says so (X08)")
    void aRedirectToNowhereIsTheAnswer() {
        Outcome nowhere = send(plain("GET", "/nowhere"), NONE);
        assertThat(nowhere.response().status()).isEqualTo(302);
        assertThat(nowhere.stop()).isEqualTo(Stop.NONE);
        assertThat(nowhere.hops()).isZero();
        assertThat(nowhere.pointedTo()).isNull();

        Outcome mail = send(plain("GET", "/mail"), NONE);
        assertThat(mail.response().status()).as("the redirect is the response shown").isEqualTo(302);
        assertThat(mail.stop()).as("it named a place, and not one this client goes to").isEqualTo(Stop.SCHEME);
        assertThat(mail.pointedTo()).isEqualTo("mailto:someone@example.com");
        assertThat(mail.hops()).isZero();
        assertThat(firstHeard).as("nothing more was dialled").hasSize(1);

        for (String location : new String[] {"file:///etc/hosts", "javascript:alert(1)", "ws://127.0.0.1:1/x",
            "ftp://127.0.0.1/x"}) {
            first.createContext("/to-" + Integer.toHexString(location.hashCode()), ex -> {
                ex.getResponseHeaders().add("Location", location);
                ex.sendResponseHeaders(307, -1);
                ex.close();
            });
            Outcome got = send(secret("POST", "/to-" + Integer.toHexString(location.hashCode())), WITH_SECRET);
            assertThat(got.stop()).as(location).isEqualTo(Stop.SCHEME);
            assertThat(got.pointedTo()).as(location).isEqualTo(location);
            assertThat(otherHeard).isEmpty();
        }
    }

    @Test
    @DisplayName("a Location that cannot be read is called that, as the server wrote it, and nothing is dialled")
    void anUnreadableLocationIsSaid() {
        String[] locations = {"http://[not an address/x", "http://", "http:///x", "%%%", "https://a b/",
            "http://" + "h".repeat(2_000) + "/x"};
        for (int i = 0; i < locations.length; i++) {
            String location = locations[i];
            first.createContext("/unreadable" + i, ex -> {
                ex.getResponseHeaders().add("Location", location);
                ex.sendResponseHeaders(302, -1);
                ex.close();
            });
            Outcome got = send(plain("GET", "/unreadable" + i), NONE);
            assertThat(got.response().status()).as(location).isEqualTo(302);
            assertThat(got.stop()).as(location).isEqualTo(Stop.UNREADABLE);
            assertThat(got.pointedTo()).as(location).isEqualTo(location);
            assertThat(got.hops()).isZero();
        }
        assertThat(otherHeard).isEmpty();
    }

    @Test
    @DisplayName("send() is exchange()'s response: the old door follows by the same rule")
    void theOldDoorFollowsTheSameRule() {
        firstHeard.clear();
        otherHeard.clear();
        Request typed = plain("GET", "/go/302/other");
        typed.headers.add(new Pair("X-Api-Key", SECRET));

        ApiResponse got = new ApiClient().send(typed, Map.of());

        assertThat(got.status()).isEqualTo(302);
        assertThat(otherHeard).isEmpty();
        assertThat(new ApiClient().send(plain("GET", "/go/302/other"), Map.of()).status()).isEqualTo(200);
    }

    // ---- where it pointed ----

    @Test
    @DisplayName("redirectTarget: an absolute Location as it is, a relative one against the asked URL, nothing for other statuses")
    void redirectTargetResolves() {
        assertThat(ApiClient.redirectTarget("https://api.example.com/v1/pets?k=1", redirect(302, "/v2/pets")))
                .isEqualTo("https://api.example.com/v2/pets");
        assertThat(ApiClient.redirectTarget("https://api.example.com/v1/pets", redirect(308, "https://evil.example/x")))
                .isEqualTo("https://evil.example/x");
        assertThat(ApiClient.redirectTarget("https://api.example.com/v1/", redirect(307, "next")))
                .isEqualTo("https://api.example.com/v1/next");
        assertThat(ApiClient.redirectTarget("https://api.example.com/", redirect(200, "/x"))).isNull();
        assertThat(ApiClient.redirectTarget("https://api.example.com/", redirect(304, "/x"))).isNull();
        assertThat(ApiClient.redirectTarget("https://api.example.com/",
                new ApiResponse(302, 1, 0, Map.of(), "", null, false))).as("a 302 with no Location").isNull();
        assertThat(ApiClient.redirectTarget(null, redirect(302, "/x"))).isNull();
        assertThat(ApiClient.redirectTarget("https://api.example.com/", null)).isNull();
        assertThat(ApiClient.redirectTarget("not a url", redirect(302, "/x"))).as("the Location as sent").isEqualTo("/x");
    }

    @Test
    @DisplayName("a SECRET variable stops a redirect to another site by itself: a name that says nothing, in a header every site gets, in the path, in a body")
    void aSecretVariableOfAnyNameDoesNotCross() {
        Resolved tenant = new Resolved(Map.of("tenant", SECRET), List.of(), Map.of("tenant", SECRET));
        Request header = plain("GET", "/go/302/other");
        header.headers.add(new Pair("Accept-Language", "{{tenant}}"));
        Request query = plain("GET", "/go/302/other?note={{tenant}}");
        Request body = plain("POST", "/go/302/other");
        body.body = "{\"k\":\"{{tenant}}\"}";
        for (Request r : List.of(header, query, body)) {
            Outcome got = send(r, tenant);
            assertThat(got.stop()).as(r.url + " " + r.headers.size()).isEqualTo(Stop.CREDENTIAL);
            assertThat(otherHeard).isEmpty();
        }
    }

    private static ApiResponse redirect(int status, String location) {
        return new ApiResponse(status, 1, 0, Map.of("location", List.of(location)), "", null, false);
    }
}
