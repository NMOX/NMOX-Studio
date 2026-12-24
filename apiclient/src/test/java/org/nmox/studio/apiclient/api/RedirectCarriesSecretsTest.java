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
 * <p>The rule now ({@link ApiClient#exchange}; the client follows nothing
 * by itself):
 * <pre>
 *   same origin                         followed (301/302/303: GET without
 *                                       a body unless GET or HEAD; 307/308:
 *                                       method and body kept)
 *   another origin, nothing that could  followed, except a 307/308 that
 *   be a credential                     would carry a body
 *   another origin, a credential        not followed
 *   https to http                       never followed
 *   a sixth redirect                    not followed
 * </pre>
 * An origin is {@code scheme://host:port}. "Could be a credential" is a
 * secret variable, an Auth-tab credential, user information in the URL,
 * or a header or query parameter whose NAME {@link CredentialNames} flags.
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
        return new ApiClient().exchange(r, resolved);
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

    @Test
    @DisplayName("another origin, a key typed into an X-Api-Key row (no variable at all): not followed. The JDK forwarded it")
    void aLiteralCredentialHeaderDoesNotCrossOrigins() {
        for (String name : new String[] {"X-Api-Key", "Cookie", "Authorization", "X-Auth-Token", "Proxy-Authorization"}) {
            Request r = plain("GET", "/go/301/other");
            r.headers.add(new Pair(name, "typed-in-9931"));

            Outcome got = send(r, NONE);

            assertThat(got.stop()).as(name).isEqualTo(Stop.CREDENTIAL);
            assertThat(otherHeard).as(name).isEmpty();
            assertThat(got.response().status()).isEqualTo(301);
        }
        // a row that is switched off is not sent, so it stops nothing
        Request off = plain("GET", "/go/301/other");
        Pair row = new Pair("X-Api-Key", "typed-in-9931");
        row.enabled = false;
        off.headers.add(row);
        assertThat(send(off, NONE).stop()).isEqualTo(Stop.NONE);
        assertThat(otherHeard).containsExactly("GET /landed X-Api-Key=null Authorization=null body=");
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
    @DisplayName("https to http is never followed: not on the same host, not without a credential; http to https is another origin")
    void httpsToHttpIsNeverFollowed() {
        Request r = plain("GET", "/x");
        // the decision, row by row: a TLS server is more than this test stands up
        assertThat(ApiClient.stop(r, NONE, "https://api.example.com/x", "http://api.example.com/x", 301, false, 0))
                .as("the same name, the lock taken off").isEqualTo(Stop.CLEARTEXT);
        assertThat(ApiClient.stop(r, NONE, "https://api.example.com/x", "http://api.example.com:443/x", 302, false, 0))
                .as("the same port, in clear").isEqualTo(Stop.CLEARTEXT);
        assertThat(ApiClient.stop(r, NONE, "https://api.example.com/x", "http://other.example/x", 302, false, 0))
                .isEqualTo(Stop.CLEARTEXT);
        assertThat(ApiClient.stop(r, NONE, "http://api.example.com/x", "https://api.example.com/x", 301, false, 0))
                .as("up to https, nothing to carry: followed").isEqualTo(Stop.NONE);
        assertThat(ApiClient.stop(secret("GET", "/x"), WITH_SECRET, "http://api.example.com/x",
                "https://api.example.com/x", 301, false, 0))
                .as("up to https with a secret: another origin, and nobody was asked about it").isEqualTo(Stop.CREDENTIAL);
        assertThat(ApiClient.stop(secret("GET", "/x"), WITH_SECRET, "https://api.example.com/x",
                "https://api.example.com:443/y", 308, true, 0))
                .as("443 written out is the same origin").isEqualTo(Stop.NONE);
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
    @DisplayName("a 302 that names no place, or a place that is not http: it is the answer, and nothing is called refused")
    void aRedirectToNowhereIsTheAnswer() {
        for (String path : new String[] {"/nowhere", "/mail"}) {
            Outcome got = send(plain("GET", path), NONE);
            assertThat(got.response().status()).as(path).isEqualTo(302);
            assertThat(got.stop()).as(path).isEqualTo(Stop.NONE);
            assertThat(got.hops()).isZero();
            assertThat(got.pointedTo()).isNull();
        }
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

    private static ApiResponse redirect(int status, String location) {
        return new ApiResponse(status, 1, 0, Map.of("location", List.of(location)), "", null, false);
    }
}
