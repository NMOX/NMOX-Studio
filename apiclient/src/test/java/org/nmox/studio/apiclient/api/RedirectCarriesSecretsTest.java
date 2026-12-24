package org.nmox.studio.apiclient.api;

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
import org.nmox.studio.apiclient.api.SecretVariables.Resolved;
import org.nmox.studio.apiclient.model.ApiModel.AuthType;
import org.nmox.studio.apiclient.model.ApiModel.Pair;
import org.nmox.studio.apiclient.model.ApiModel.Request;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * A redirect to another host, measured against two real in-JVM servers:
 * what the JDK's HttpClient carries across it under the shared client's
 * {@code Redirect.NORMAL}, and what a request that holds a secret variable
 * does instead.
 *
 * <p>The measurement (JDK 25.0.5, the first tests below hold it): across a
 * cross-host 301, 302, 303, 307 or 308 the client drops {@code
 * Authorization} and {@code Cookie}, but it forwards every other header,
 * so an {@code X-Api-Key} arrives at the new host; and on 307 and 308 it
 * forwards the POST body too. The original query string does not follow:
 * the {@code Location} decides the new URL.
 *
 * <p>So a secret would follow a redirect, to a host the user was never
 * asked about. A request that carries one therefore uses a client that
 * follows nothing: the 3xx is the answer, and {@link
 * ApiClient#redirectTarget} says where it pointed.
 */
class RedirectCarriesSecretsTest {

    private static final String SECRET = "HEADERSECRET-4471";

    private HttpServer first;
    private HttpServer other;
    private final List<String> otherHeard = Collections.synchronizedList(new ArrayList<>());

    @BeforeEach
    void serve() throws Exception {
        other = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        other.createContext("/", ex -> {
            String body = new String(ex.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
            otherHeard.add(ex.getRequestMethod() + " " + ex.getRequestURI()
                    + " X-Api-Key=" + ex.getRequestHeaders().getFirst("X-Api-Key")
                    + " Authorization=" + ex.getRequestHeaders().getFirst("Authorization")
                    + " body=" + body);
            ex.sendResponseHeaders(204, -1);
            ex.close();
        });
        other.start();
        first = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        for (int code : new int[] {301, 302, 303, 307, 308}) {
            first.createContext("/r" + code, ex -> {
                ex.getRequestBody().readAllBytes();
                // "localhost", not 127.0.0.1: another HOST as the client sees it, not only another port
                ex.getResponseHeaders().add("Location", "http://localhost:" + other.getAddress().getPort() + "/landed");
                ex.sendResponseHeaders(code, -1);
                ex.close();
            });
        }
        first.start();
    }

    @AfterEach
    void stop() {
        first.stop(0);
        other.stop(0);
    }

    private Request request(String method, int code, String key) {
        Request r = new Request();
        r.method = method;
        r.url = "http://127.0.0.1:" + first.getAddress().getPort() + "/r" + code;
        r.params.add(new Pair("k", key));
        r.headers.add(new Pair("X-Api-Key", key));
        r.authType = AuthType.BEARER;
        r.authToken = key;
        if (method.equals("POST")) {
            r.body = "{\"key\":\"" + key + "\"}";
        }
        return r;
    }

    // ---- what the JDK client does: the reason for the rule ----

    @Test
    @DisplayName("measured: the shared client follows a cross-host redirect WITH a custom header, without Authorization, without the query")
    void theSharedClientCarriesACustomHeaderAcross() {
        for (int code : new int[] {301, 302, 303, 307, 308}) {
            otherHeard.clear();
            // no secret variable in play: the value is typed into the request, so the shared client sends it
            ApiResponse got = new ApiClient().send(request("GET", code, SECRET), Map.of());

            assertThat(got.status()).as("followed: %s", code).isEqualTo(204);
            assertThat(otherHeard).as(String.valueOf(code)).containsExactly(
                    "GET /landed X-Api-Key=" + SECRET + " Authorization=null body=");
        }
    }

    @Test
    @DisplayName("measured: on 307 and 308 the shared client re-sends the POST body to the other host")
    void theSharedClientCarriesTheBodyAcrossA307() {
        for (int code : new int[] {307, 308}) {
            otherHeard.clear();
            new ApiClient().send(request("POST", code, SECRET), Map.of());
            assertThat(otherHeard).as(String.valueOf(code)).containsExactly(
                    "POST /landed X-Api-Key=" + SECRET + " Authorization=null body={\"key\":\"" + SECRET + "\"}");
        }
    }

    // ---- the rule ----

    @Test
    @DisplayName("a request that carries a secret variable is NOT redirected: the other host hears nothing, and the 3xx comes back")
    void aSecretDoesNotFollowARedirect() {
        Resolved resolved = new Resolved(Map.of("api_key", SECRET), List.of(), Map.of("api_key", SECRET));
        for (int code : new int[] {301, 302, 303, 307, 308}) {
            for (String method : new String[] {"GET", "POST"}) {
                otherHeard.clear();
                Request r = request(method, code, "{{api_key}}");

                ApiResponse got = new ApiClient().send(r, resolved);

                assertThat(otherHeard).as("%s %s: nothing reached the other host", method, code).isEmpty();
                assertThat(got.status()).isEqualTo(code);
                assertThat(ApiClient.redirectTarget(ApiClient.resolvedUrl(r, resolved.vars()), got))
                        .isEqualTo("http://localhost:" + other.getAddress().getPort() + "/landed");
            }
        }
    }

    @Test
    @DisplayName("with no secret in play the resolved send still follows redirects: the stop is for secrets only")
    void aPlainRequestStillFollows() {
        ApiResponse got = new ApiClient().send(request("GET", 302, "typed-in"), Resolved.plain(Map.of()));
        assertThat(got.status()).isEqualTo(204);
        assertThat(otherHeard).hasSize(1);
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
