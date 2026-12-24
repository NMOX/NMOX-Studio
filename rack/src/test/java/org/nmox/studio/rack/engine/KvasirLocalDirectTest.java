package org.nmox.studio.rack.engine;

import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.io.InputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.Proxy;
import java.net.ProxySelector;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.SocketAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.nmox.studio.rack.engine.KvasirClient.Turn;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * A model server on this machine is reached DIRECTLY, as an address.
 *
 * <p>Measured on 2026-12-23 against the first cut of this provider: with a
 * proxy configured for the JVM, the whole POST to
 * {@code http://127.0.0.1:PORT} (the body, and {@code Authorization: Bearer}
 * with the key) was delivered to the PROXY, and the model server saw no
 * request at all. The URL law lets plain http through for this machine on
 * the grounds that the bytes never leave it; a proxy selector is somebody
 * else's decision about where they go. So for every accepted loopback form
 * the client is built with no selector, for Test Connection and for a send
 * alike, and {@code localhost} is turned into a loopback address by this
 * product, not by the machine's resolver.
 *
 * <p>Everything here stays on the loopback interface. The "proxy" is a
 * socket of this test's that only counts what reaches it.
 */
class KvasirLocalDirectTest {

    private static final String KEY = "sk-TEST-direct";
    private static final String ANSWER = "{\"model\":\"served\",\"choices\":[{\"message\":"
            + "{\"role\":\"assistant\",\"content\":\"OK\"}}]}";

    /** Counts whatever connects to it, and answers like a chat server so nothing hangs if something does. */
    private static final class CountingProxy implements AutoCloseable {

        final ServerSocket socket;
        final AtomicInteger connections = new AtomicInteger();
        final List<String> firstLines = new CopyOnWriteArrayList<>();

        CountingProxy() throws IOException {
            socket = new ServerSocket(0, 50, InetAddress.getByName("127.0.0.1"));
            Thread t = new Thread(() -> {
                while (!socket.isClosed()) {
                    try (Socket s = socket.accept()) {
                        connections.incrementAndGet();
                        s.setSoTimeout(2_000);
                        InputStream in = s.getInputStream();
                        StringBuilder line = new StringBuilder();
                        int b;
                        while ((b = in.read()) >= 0 && b != '\n') {
                            line.append((char) b);
                        }
                        firstLines.add(line.toString().strip());
                        byte[] out = ANSWER.getBytes(StandardCharsets.UTF_8);
                        s.getOutputStream().write(("HTTP/1.1 200 OK\r\nContent-Type: application/json\r\n"
                                + "Content-Length: " + out.length + "\r\nConnection: close\r\n\r\n")
                                .getBytes(StandardCharsets.ISO_8859_1));
                        s.getOutputStream().write(out);
                        s.getOutputStream().flush();
                    } catch (IOException closedOrBroken) {
                        // the count above is the whole point
                    }
                }
            }, "kvasir-test-proxy");
            t.setDaemon(true);
            t.start();
        }

        int port() {
            return socket.getLocalPort();
        }

        @Override
        public void close() throws IOException {
            socket.close();
        }
    }

    /** A chat server on one loopback address; records the Host and Authorization it was sent. */
    private static final class Model implements AutoCloseable {

        final HttpServer server;
        final List<String> hosts = new CopyOnWriteArrayList<>();
        final List<String> auths = new CopyOnWriteArrayList<>();

        Model(String bindAddress, int port) throws IOException {
            server = HttpServer.create(new InetSocketAddress(InetAddress.getByName(bindAddress), port), 0);
            server.createContext("/", exchange -> {
                exchange.getRequestBody().readAllBytes();
                hosts.add(String.valueOf(exchange.getRequestHeaders().getFirst("Host")));
                auths.add(String.valueOf(exchange.getRequestHeaders().getFirst("Authorization")));
                byte[] out = ANSWER.getBytes(StandardCharsets.UTF_8);
                exchange.getResponseHeaders().add("Content-Type", "application/json");
                exchange.sendResponseHeaders(200, out.length);
                exchange.getResponseBody().write(out);
                exchange.close();
            });
            server.start();
        }

        int port() {
            return server.getAddress().getPort();
        }

        @Override
        public void close() {
            server.stop(0);
        }
    }

    private ProxySelector before;
    private final List<URI> asked = new CopyOnWriteArrayList<>();
    private CountingProxy proxy;

    @BeforeEach
    void installARecordingSelector() throws IOException {
        KvasirProvider.resetForTest();
        proxy = new CountingProxy();
        before = ProxySelector.getDefault();
        ProxySelector.setDefault(new ProxySelector() {
            @Override
            public List<Proxy> select(URI uri) {
                asked.add(uri);
                return List.of(new Proxy(Proxy.Type.HTTP, new InetSocketAddress("127.0.0.1", proxy.port())));
            }

            @Override
            public void connectFailed(URI uri, SocketAddress sa, IOException e) {
                // nothing to do: this selector exists to be asked, or not
            }
        });
    }

    @AfterEach
    void restore() throws IOException {
        ProxySelector.setDefault(before);
        proxy.close();
        KvasirProvider.resetForTest();
    }

    private static KvasirEndpoint endpoint(String url) {
        KvasirEndpoint.Verdict v = KvasirEndpoint.parse(url);
        assertThat(v.ok()).as("%s is an accepted address", url).isTrue();
        return v.endpoint();
    }

    private static Model v6ModelOrNull() {
        try {
            return new Model("::1", 0);
        } catch (IOException noV6Loopback) {
            return null;
        }
    }

    @Test
    @DisplayName("NO PROXY, BY CONSTRUCTION: for every accepted loopback form the client has no selector to ask, and the JVM's is never asked")
    void noLoopbackFormHasAProxySelector() {
        for (String url : List.of(
                "http://localhost:11434/v1",
                "http://127.0.0.1:11434/v1",
                "http://127.0.0.2:11434/v1",
                "http://127.255.255.254:11434/v1",
                "http://[::1]:11434/v1",
                "http://[0:0:0:0:0:0:0:1]:11434/v1",
                "http://[::ffff:127.0.0.1]:11434/v1",
                "https://localhost:8443/v1",
                "https://127.0.0.1:8443/v1",
                "https://[::1]:8443/v1")) {
            KvasirEndpoint at = endpoint(url);
            assertThat(at.onThisMachine()).as(url).isTrue();
            ProxySelector selector = KvasirClient.clientFor(at).proxy().orElseThrow();
            assertThat(selector.select(URI.create(at.chatCompletionsUrl())))
                    .as("%s goes direct", url).containsExactly(Proxy.NO_PROXY);
        }
        assertThat(asked).as("the JVM's own selector was never consulted for an address on this machine").isEmpty();
    }

    @Test
    @DisplayName("an https address ELSEWHERE still uses the machine's proxy settings: a company gateway is often reachable no other way")
    void elsewhereStillHearsTheSelector() {
        KvasirEndpoint at = endpoint("https://gateway.example.com/v1");
        assertThat(at.onThisMachine()).isFalse();
        ProxySelector selector = KvasirClient.clientFor(at).proxy().orElseThrow();
        assertThat(selector.select(URI.create(at.chatCompletionsUrl())))
                .extracting(Proxy::type).containsExactly(Proxy.Type.HTTP);
        assertThat(asked).hasSize(1);
    }

    @Test
    @DisplayName("ON THE WIRE, TEST CONNECTION: with a proxy configured, every loopback form reaches the MODEL SERVER with its key, and the proxy sees nothing")
    void testConnectionNeverReachesTheProxy() throws IOException {
        try (Model v4 = new Model("127.0.0.1", 0); Model v6 = v6ModelOrNull()) {
            List<String> forms = new ArrayList<>(List.of(
                    "http://127.0.0.1:" + v4.port() + "/v1",
                    "http://localhost:" + v4.port() + "/v1",
                    "http://[::ffff:127.0.0.1]:" + v4.port() + "/v1"));
            if (v6 != null) {
                forms.add("http://[::1]:" + v6.port() + "/v1");
                forms.add("http://[0:0:0:0:0:0:0:1]:" + v6.port() + "/v1");
            }
            for (String url : forms) {
                int served = v4.auths.size() + (v6 == null ? 0 : v6.auths.size());
                KvasirClient.LocalProbe probe = KvasirClient.testLocal(url, "m", KEY.toCharArray());
                assertThat(probe.ok()).as("%s: %s", url, probe.sentence()).isTrue();
                assertThat(v4.auths.size() + (v6 == null ? 0 : v6.auths.size()))
                        .as("%s reached a model server", url).isEqualTo(served + 1);
            }
            assertThat(proxy.connections.get())
                    .as("the proxy was sent: %s", proxy.firstLines).isZero();
            assertThat(asked).as("and its selector was never asked").isEmpty();
            assertThat(v4.auths).allMatch(("Bearer " + KEY)::equals);
        }
    }

    @Test
    @DisplayName("ON THE WIRE, A SEND: the question and the key go to the model server on this machine, never to the proxy")
    void aSendNeverReachesTheProxy() throws IOException {
        KvasirClient client = new KvasirClient(KvasirClient.httpTransport(), () -> KvasirProvider.LOCAL);
        try (Model v4 = new Model("127.0.0.1", 0); Model v6 = v6ModelOrNull()) {
            List<String> forms = new ArrayList<>(List.of(
                    "http://127.0.0.1:" + v4.port() + "/v1",
                    "http://localhost:" + v4.port() + "/v1"));
            if (v6 != null) {
                forms.add("http://[::1]:" + v6.port() + "/v1");
            }
            for (String url : forms) {
                assertThat(KvasirLocal.save(url, "m", "")).as(url).isEmpty();
                assertThat(client.converse(List.of(new Turn("user", "why did it fail?")), "m", KEY.toCharArray()))
                        .as(url).isEqualTo("OK");
            }
            assertThat(v4.auths).hasSize(2).allMatch(("Bearer " + KEY)::equals);
            assertThat(proxy.connections.get())
                    .as("the proxy was sent: %s", proxy.firstLines).isZero();
            assertThat(asked).isEmpty();
        }
    }

    @Test
    @DisplayName("localhost is never a NAME on the wire: the request is made to a loopback address, and says so in its Host")
    void localhostIsSentAsAnAddress() throws IOException {
        try (Model v4 = new Model("127.0.0.1", 0)) {
            KvasirEndpoint at = endpoint("http://localhost:" + v4.port() + "/v1/");
            assertThat(KvasirClient.wireUrl(at))
                    .isEqualTo("http://127.0.0.1:" + v4.port() + "/v1/chat/completions");
            assertThat(KvasirClient.testLocal("http://localhost:" + v4.port() + "/v1", "m", null).ok()).isTrue();
            assertThat(v4.hosts).containsExactly("127.0.0.1:" + v4.port());
        }
        // over https the name is kept: the certificate is checked against it
        assertThat(KvasirClient.wireUrl(endpoint("https://localhost:8443/v1")))
                .isEqualTo("https://localhost:8443/v1/chat/completions");
        // and an address that is already an address is sent as typed
        assertThat(KvasirClient.wireUrl(endpoint("http://127.0.0.1:1234")))
                .isEqualTo("http://127.0.0.1:1234/v1/chat/completions");
    }

    @Test
    @DisplayName("http://localhost:PORT finds a server that bound [::1] ONLY (it used to say nothing was listening)")
    void localhostFindsAV6OnlyServer() throws IOException {
        Model v6 = null;
        // an ephemeral port on ::1 whose 127.0.0.1 twin is closed
        for (int attempt = 0; attempt < 5 && v6 == null; attempt++) {
            Model candidate = v6ModelOrNull();
            Assumptions.assumeTrue(candidate != null, "this machine has no IPv6 loopback to bind");
            try (Socket s = new Socket()) {
                s.connect(new InetSocketAddress("127.0.0.1", candidate.port()), 300);
                candidate.close(); // something else holds the v4 side; try another port
            } catch (IOException v4IsClosed) {
                v6 = candidate;
            }
        }
        Assumptions.assumeTrue(v6 != null, "no port free on 127.0.0.1 and bound on ::1 was found");
        try (Model server = v6) {
            KvasirClient.LocalProbe probe =
                    KvasirClient.testLocal("http://localhost:" + server.port() + "/v1", "m", KEY.toCharArray());
            assertThat(probe.ok()).as(probe.sentence()).isTrue();
            assertThat(server.auths).containsExactly("Bearer " + KEY);
            assertThat(server.hosts).containsExactly("[::1]:" + server.port());
            assertThat(proxy.connections.get()).isZero();
        }
    }
}
