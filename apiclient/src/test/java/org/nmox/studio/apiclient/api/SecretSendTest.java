package org.nmox.studio.apiclient.api;

import com.sun.net.httpserver.HttpServer;
import java.io.File;
import java.net.InetSocketAddress;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.nmox.studio.apiclient.api.SecretVariables.Op;
import org.nmox.studio.apiclient.api.SecretVariables.Resolved;
import org.nmox.studio.apiclient.api.SecretVariables.Snapshot;
import org.nmox.studio.apiclient.model.ApiModel.AuthType;
import org.nmox.studio.apiclient.model.ApiModel.Environment;
import org.nmox.studio.apiclient.model.ApiModel.Pair;
import org.nmox.studio.apiclient.model.ApiModel.Request;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The send, against a real in-JVM server that records what reached it: a
 * secret's value arrives where {@code {{name}}} was typed, and a secret
 * with no value on this machine means NOTHING arrives. The alternative,
 * measured on the code before the floor existed: {@link Variables#resolve}
 * leaves an unknown name as written, so {@code ?key={{api_key}}} went to
 * the server as typed.
 */
class SecretSendTest {

    private static HttpServer server;
    private static int port;
    /** Every request line and the headers that matter, as the server saw them. */
    private static final List<String> SEEN = new ArrayList<>();

    private boolean was;

    @BeforeAll
    static void serve() throws Exception {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", ex -> {
            synchronized (SEEN) {
                SEEN.add(ex.getRequestURI() + " | X-Api-Key=" + ex.getRequestHeaders().getFirst("X-Api-Key")
                        + " | Authorization=" + ex.getRequestHeaders().getFirst("Authorization")
                        + " | " + new String(ex.getRequestBody().readAllBytes(),
                                java.nio.charset.StandardCharsets.UTF_8));
            }
            ex.sendResponseHeaders(204, -1);
            ex.close();
        });
        server.start();
        port = server.getAddress().getPort();
    }

    @AfterAll
    static void stop() {
        server.stop(0);
    }

    @BeforeEach
    void memoryKeyring(@TempDir java.nio.file.Path personal) {
        was = MemoryKeyring.force();
        org.nmox.studio.core.util.PersonalState.setBaseForTest(personal);
        synchronized (SEEN) {
            SEEN.clear();
        }
    }

    @AfterEach
    void restore() {
        org.nmox.studio.core.util.PersonalState.setBaseForTest(null);
        MemoryKeyring.restore(was);
    }

    private static Environment env(String... secrets) {
        Environment e = new Environment();
        e.name = "Local";
        e.variables.put("base_url", "http://127.0.0.1:" + port);
        e.secrets.addAll(List.of(secrets));
        return e;
    }

    private static List<String> seen() {
        synchronized (SEEN) {
            return new ArrayList<>(SEEN);
        }
    }

    @Test
    @DisplayName("a secret's value reaches the server in the query, a header, the body and the Bearer token")
    void theValueIsSent(@TempDir File dir) {
        Environment e = env("api_key", "token");
        StoredSecrets.written(dir, e.id, List.of(Op.save("api_key", "k-123"), Op.save("token", "t-456")));
        Request r = new Request();
        r.method = "POST";
        r.url = "{{base_url}}/pets?key={{api_key}}";
        r.headers.add(new Pair("X-Api-Key", "{{api_key}}"));
        r.body = "{\"k\":\"{{api_key}}\"}";
        r.authType = AuthType.BEARER;
        r.authToken = "{{token}}";

        ApiResponse got = new ApiClient().send(r, SecretVariables.resolve(Snapshot.of(dir, e), r));

        assertThat(got.status()).isEqualTo(204);
        assertThat(seen()).containsExactly(
                "/pets?key=k-123 | X-Api-Key=k-123 | Authorization=Bearer t-456 | {\"k\":\"k-123\"}");
    }

    @Test
    @DisplayName("a missing secret is NOT sent as an empty string, nor as {{api_key}}: nothing is sent, and the refusal names it")
    void aMissingSecretIsNotSent(@TempDir File dir) {
        Environment e = env("api_key");
        Request r = new Request();
        r.method = "GET";
        r.url = "{{base_url}}/pets?key={{api_key}}";

        Resolved resolved = SecretVariables.resolve(Snapshot.of(dir, e), r);
        ApiResponse got = new ApiClient().send(r, resolved);

        assertThat(seen()).as("the server heard nothing").isEmpty();
        assertThat(got.reached()).isFalse();
        assertThat(got.error()).isEqualTo(
                "not sent: secret variable with no value on this machine {{api_key}}");
    }

    @Test
    @DisplayName("without the floor the same request DOES go out as typed: what the refusal is for")
    void whatTheFloorIsFor(@TempDir File dir) {
        Environment e = env("api_key");
        Request r = new Request();
        r.method = "GET";
        r.url = "{{base_url}}/pets";
        r.headers.add(new Pair("X-Api-Key", "{{api_key}}"));

        new ApiClient().send(r, Snapshot.of(dir, e).plain());

        assertThat(seen()).containsExactly("/pets | X-Api-Key={{api_key}} | Authorization=null | ");
    }

    @Test
    @DisplayName("a failure that quotes the resolved URL comes back saying {{api_key}}, not the value")
    void aFailureDoesNotQuoteTheValue(@TempDir File dir) {
        Environment e = env("api_key");
        // a space is not legal in a URL: URI.create quotes its whole input
        StoredSecrets.written(dir, e.id, List.of(Op.save("api_key", "MARKER 9c1e")));
        Request r = new Request();
        r.method = "GET";
        r.url = "{{base_url}}/pets/{{api_key}}/x";

        Resolved resolved = SecretVariables.resolve(Snapshot.of(dir, e), r);
        ApiResponse raw = new ApiClient().send(r, resolved.vars());
        ApiResponse got = new ApiClient().send(r, resolved);

        assertThat(raw.error()).as("the unredacted send is what would have been shown").contains("MARKER 9c1e");
        assertThat(got.error()).doesNotContain("MARKER").contains("{{api_key}}");
        assertThat(seen()).isEmpty();
    }

    @Test
    @DisplayName("with no secrets in play the resolved send is the plain send")
    void plainStaysPlain() {
        Request r = new Request();
        r.method = "GET";
        r.url = "http://127.0.0.1:" + port + "/plain";
        assertThat(new ApiClient().send(r, Resolved.plain(Map.of())).status()).isEqualTo(204);
        assertThat(seen()).hasSize(1);
    }
}
