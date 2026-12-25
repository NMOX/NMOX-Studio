package org.nmox.studio.apiclient.api;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import com.sun.net.httpserver.HttpsConfigurator;
import com.sun.net.httpserver.HttpsServer;
import java.io.File;
import java.io.InputStream;
import java.net.InetSocketAddress;
import java.net.http.HttpClient;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyStore;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import javax.net.ssl.KeyManagerFactory;
import javax.net.ssl.SSLContext;
import javax.net.ssl.TrustManagerFactory;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.nmox.studio.apiclient.api.ApiClient.Outcome;
import org.nmox.studio.apiclient.api.ApiClient.Stop;
import org.nmox.studio.apiclient.api.SecretVariables.Resolved;
import org.nmox.studio.apiclient.model.ApiModel.AuthType;
import org.nmox.studio.apiclient.model.ApiModel.Pair;
import org.nmox.studio.apiclient.model.ApiModel.Request;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The two rows of the redirect rule that need TLS to be measured, on real
 * sockets: a plain-http server and an https one on the SAME host
 * ({@code 127.0.0.1}, two ports), and the same https server reached under
 * another name ({@code localhost}).
 *
 * <p>The decision: http to https on the same host is followed with
 * everything the request carries, a secret included. The party that
 * received the request is the one sending the person on, and the secret has
 * already gone to it in clear; refusing the upgrade protected nothing and
 * broke every API that answers port 80 with "use 443". The reverse is never
 * followed, and an upgrade that changes the host is another site.
 *
 * <p>The certificate is made here, by this JDK's own {@code keytool}, for
 * {@code 127.0.0.1} and {@code localhost}, into the test's folder; the
 * client under test trusts it through a context of its own
 * ({@code ApiClient(HttpClient)}), not through a system property that the
 * JVM may have read already.
 */
class RedirectOverTlsTest {

    private static final String SECRET = "TLSSECRET-9034-over-the-wire";
    private static final char[] PASSWORD = "changeit".toCharArray();

    @TempDir
    static Path keys;

    private static HttpServer plain;
    private static HttpsServer tls;
    private static SSLContext trusting;
    private static final List<String> plainHeard = Collections.synchronizedList(new ArrayList<>());
    private static final List<String> tlsHeard = Collections.synchronizedList(new ArrayList<>());

    private static String heard(HttpExchange ex) throws java.io.IOException {
        String body = new String(ex.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
        return ex.getRequestMethod() + " " + ex.getRequestURI()
                + " X-Api-Key=" + ex.getRequestHeaders().getFirst("X-Api-Key")
                + " Authorization=" + ex.getRequestHeaders().getFirst("Authorization")
                + " body=" + body;
    }

    @BeforeAll
    static void serve() throws Exception {
        File store = keys.resolve("test.p12").toFile();
        String keytool = Path.of(System.getProperty("java.home"), "bin",
                System.getProperty("os.name", "").toLowerCase(java.util.Locale.ROOT).contains("win")
                        ? "keytool.exe" : "keytool").toString();
        Process made = new ProcessBuilder(keytool, "-genkeypair", "-alias", "test", "-keyalg", "EC",
                "-groupname", "secp256r1", "-validity", "2", "-dname", "CN=localhost",
                "-ext", "san=ip:127.0.0.1,dns:localhost", "-storetype", "PKCS12",
                "-keystore", store.getAbsolutePath(), "-storepass", new String(PASSWORD),
                "-keypass", new String(PASSWORD))
                .redirectErrorStream(true).redirectOutput(keys.resolve("keytool.log").toFile()).start();
        assertThat(made.waitFor(60, TimeUnit.SECONDS)).as("keytool finished").isTrue();
        assertThat(made.exitValue()).as("keytool: %s", Files.readString(keys.resolve("keytool.log"))).isZero();

        KeyStore ks = KeyStore.getInstance("PKCS12");
        try (InputStream in = Files.newInputStream(store.toPath())) {
            ks.load(in, PASSWORD);
        }
        KeyManagerFactory kmf = KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm());
        kmf.init(ks, PASSWORD);
        TrustManagerFactory tmf = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm());
        tmf.init(ks);
        SSLContext serving = SSLContext.getInstance("TLS");
        serving.init(kmf.getKeyManagers(), null, null);
        trusting = SSLContext.getInstance("TLS");
        trusting.init(null, tmf.getTrustManagers(), null);

        tls = HttpsServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        tls.setHttpsConfigurator(new HttpsConfigurator(serving));
        plain = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        tls.createContext("/landed", ex -> {
            tlsHeard.add(heard(ex));
            byte[] body = "over tls".getBytes(StandardCharsets.UTF_8);
            boolean head = ex.getRequestMethod().equals("HEAD");
            ex.sendResponseHeaders(200, head ? -1 : body.length);
            if (!head) {
                ex.getResponseBody().write(body);
            }
            ex.close();
        });
        // https pointing DOWN to the plain server on the same host
        tls.createContext("/down", ex -> {
            tlsHeard.add(heard(ex));
            ex.getResponseHeaders().add("Location", "http://127.0.0.1:" + plain.getAddress().getPort() + "/landed");
            ex.sendResponseHeaders(307, -1);
            ex.close();
        });
        // /up/<status>/<same|other>: plain http pointing UP, to the same host or to the same server's other name
        plain.createContext("/up/", ex -> {
            plainHeard.add(heard(ex));
            String[] parts = ex.getRequestURI().getPath().split("/");
            ex.getResponseHeaders().add("Location", "https://" + (parts[3].equals("same") ? "127.0.0.1" : "localhost")
                    + ":" + tls.getAddress().getPort() + "/landed");
            ex.sendResponseHeaders(Integer.parseInt(parts[2]), -1);
            ex.close();
        });
        plain.createContext("/landed", ex -> {
            plainHeard.add(heard(ex));
            ex.sendResponseHeaders(204, -1);
            ex.close();
        });
        tls.start();
        plain.start();
    }

    @AfterAll
    static void stop() {
        if (plain != null) {
            plain.stop(0);
        }
        if (tls != null) {
            tls.stop(0);
        }
    }

    @BeforeEach
    void quiet() {
        plainHeard.clear();
        tlsHeard.clear();
    }

    private static final Resolved NONE = Resolved.plain(Map.of());
    private static final Resolved WITH_SECRET =
            new Resolved(Map.of("api_key", SECRET), List.of(), Map.of("api_key", SECRET));

    private static ApiClient client() {
        return new ApiClient(HttpClient.newBuilder().sslContext(trusting)
                .followRedirects(HttpClient.Redirect.NEVER).connectTimeout(Duration.ofSeconds(10)).build());
    }

    private static String http() {
        return "http://127.0.0.1:" + plain.getAddress().getPort();
    }

    private static String https() {
        return "https://127.0.0.1:" + tls.getAddress().getPort();
    }

    /** A POST that carries a secret variable in a header, an Auth-tab token and a body. */
    private static Request loaded(String url) {
        Request r = new Request();
        r.method = "POST";
        r.url = url;
        r.headers.add(new Pair("X-Api-Key", "{{api_key}}"));
        r.authType = AuthType.BEARER;
        r.authToken = "typed-token-123456";
        r.body = "{\"name\":\"Rex\"}";
        return r;
    }

    @Test
    @DisplayName("the fixture: the https server answers this client over TLS, with the certificate made for the test")
    void theTlsServerIsReal() {
        Request r = new Request();
        r.method = "GET";
        r.url = https() + "/landed";

        Outcome got = client().exchange(r, NONE, null);

        assertThat(got.response().error()).isNull();
        assertThat(got.response().body()).isEqualTo("over tls");
        assertThat(tlsHeard).hasSize(1);
    }

    @Test
    @DisplayName("http to https on the SAME host (another port) is followed with the secret, the token and, on 307/308, the body: it arrives over TLS")
    void httpToHttpsOnTheSameHostIsFollowedWithASecret() {
        for (int code : new int[] {301, 302, 303, 307, 308}) {
            quiet();
            Outcome got = client().exchange(loaded(http() + "/up/" + code + "/same"), WITH_SECRET, null);

            assertThat(got.stop()).as(String.valueOf(code)).isEqualTo(Stop.NONE);
            assertThat(got.hops()).as(String.valueOf(code)).isEqualTo(1);
            assertThat(got.response().body()).as("the response shown is the https one").isEqualTo("over tls");
            boolean keeps = code == 307 || code == 308;
            assertThat(tlsHeard).as(String.valueOf(code)).containsExactly((keeps ? "POST" : "GET")
                    + " /landed X-Api-Key=" + SECRET + " Authorization=Bearer typed-token-123456 body="
                    + (keeps ? "{\"name\":\"Rex\"}" : ""));
            assertThat(plainHeard).as("the plain server heard the first request and nothing after").hasSize(1);
        }
    }

    @Test
    @DisplayName("http to https on the same host: every method and status arrives as it does through a client set to Redirect.NORMAL")
    void theUpgradeKeepsTheMethodAsTheJdkDoes() throws Exception {
        HttpClient jdk = HttpClient.newBuilder().sslContext(trusting)
                .followRedirects(HttpClient.Redirect.NORMAL).connectTimeout(Duration.ofSeconds(10)).build();
        ApiClient ours = client();
        for (String method : new String[] {"GET", "HEAD", "POST", "PUT", "PATCH", "DELETE", "OPTIONS"}) {
            for (int code : new int[] {301, 302, 303, 307, 308}) {
                Request r = new Request();
                r.method = method;
                r.url = http() + "/up/" + code + "/same";
                r.body = "PAYLOAD";
                quiet();
                jdk.send(ApiClient.build(r, Map.of()), java.net.http.HttpResponse.BodyHandlers.ofString());
                List<String> expected = List.copyOf(tlsHeard);
                assertThat(expected).as("%s %s through the JDK", method, code).hasSize(1);
                quiet();

                assertThat(ours.exchange(r, NONE, null).stop()).as("%s %s", method, code).isEqualTo(ApiClient.Stop.NONE);
                // HEAD on a 303 stays a HEAD here and becomes a GET in the JDK: the one difference, on purpose
                assertThat(tlsHeard).as("%s %s", method, code).isEqualTo(method.equals("HEAD") && code == 303
                        ? List.of(expected.get(0).replace("GET /landed", "HEAD /landed")) : expected);
            }
        }
    }

    @Test
    @DisplayName("http to https under ANOTHER host name is another site: with a secret it is not followed, and the https server hears nothing")
    void httpToHttpsOnAnotherHostIsNotFollowedWithASecret() {
        for (int code : new int[] {301, 307}) {
            quiet();
            Outcome got = client().exchange(loaded(http() + "/up/" + code + "/other"), WITH_SECRET, null);

            assertThat(got.stop()).as(String.valueOf(code)).isEqualTo(Stop.CREDENTIAL);
            assertThat(got.pointedTo()).isEqualTo("https://localhost:" + tls.getAddress().getPort() + "/landed");
            assertThat(got.response().status()).isEqualTo(code);
            assertThat(tlsHeard).as("%s: nothing went to the other name", code).isEmpty();
        }
        // the same redirect with nothing to carry is followed there: the fixture's other name is real
        Request bare = new Request();
        bare.method = "GET";
        bare.url = http() + "/up/302/other";
        Outcome followed = client().exchange(bare, NONE, null);
        assertThat(followed.stop()).isEqualTo(Stop.NONE);
        assertThat(followed.response().body()).isEqualTo("over tls");
    }

    @Test
    @DisplayName("https to http is never followed, on the same host too: with a secret, and with nothing at all")
    void httpsToHttpOnTheSameHostIsNeverFollowed() {
        Outcome got = client().exchange(loaded(https() + "/down"), WITH_SECRET, null);

        assertThat(got.stop()).isEqualTo(Stop.CLEARTEXT);
        assertThat(got.response().status()).isEqualTo(307);
        assertThat(got.pointedTo()).isEqualTo(http() + "/landed");
        assertThat(tlsHeard).as("it went to the https server, once").hasSize(1);
        assertThat(plainHeard).as("and nothing went on in clear").isEmpty();

        quiet();
        Request bare = new Request();
        bare.method = "GET";
        bare.url = https() + "/down";
        assertThat(client().exchange(bare, NONE, null).stop()).as("nothing to carry, and still not").isEqualTo(Stop.CLEARTEXT);
        assertThat(plainHeard).isEmpty();
    }

    @Test
    @DisplayName("a file was agreed to for one origin: an upgrade to https on the same host is not followed with it, a form without one is")
    void aFileIsNotUpgraded(@TempDir Path dir) throws Exception {
        Files.writeString(dir.resolve("a.png"), "FILE-CONTENT-77");
        for (int status : new int[] {307, 308, 301}) {
            tlsHeard.clear();
            Request whole = new Request();
            whole.method = "PUT";
            whole.url = http() + "/up/" + status + "/same";
            FormBody.useFile(whole, "a.png");
            assertThat(FormFiles.attach(whole, dir.toFile(), FormFiles.find(whole, dir.toFile()).files())).isNull();
            assertThat(client().exchange(whole, NONE, null).stop()).as("%d, the whole body", status).isEqualTo(Stop.BODY);
            assertThat(tlsHeard).isEmpty();
            for (boolean file : new boolean[] {true, false}) {
                tlsHeard.clear();
                Request r = new Request();
                r.method = "POST";
                r.url = http() + "/up/" + status + "/same";
                r.sendsForm = true;
                r.form.add(new org.nmox.studio.apiclient.model.ApiModel.Part("photo", file ? "a.png" : "text", file));
                assertThat(FormFiles.attach(r, dir.toFile(), FormFiles.find(r, dir.toFile()).files())).isNull();
                Outcome got = client().exchange(r, NONE, null);
                boolean goes = !file || status == 301; // a 301 becomes a GET, which carries nothing
                assertThat(got.stop()).as("%d, file %s", status, file).isEqualTo(goes ? Stop.NONE : Stop.BODY);
                assertThat(tlsHeard).hasSize(goes ? 1 : 0);
                assertThat(tlsHeard.toString()).doesNotContain("FILE-CONTENT-77");
            }
        }
    }
}
