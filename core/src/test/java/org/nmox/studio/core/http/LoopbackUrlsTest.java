package org.nmox.studio.core.http;

import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The localhost dual-stack law (v1.259.0): the WebView loader dials only
 * the FIRST address localhost resolves to, and Angular 21's `ng serve`
 * binds only [::1] — measured live on the shipped 1.258.0 runtime as
 * "Connection refused by server" for the exact URL the CLI prints.
 * These tests pin resolve()'s three verdicts (as-typed works / only the
 * other stack works / nothing works) in both resolution orders, through
 * the prober seam so no test opens a socket.
 */
class LoopbackUrlsTest {

    private final List<String> probed = new ArrayList<>();

    private void arm(boolean v4First, boolean v4Answers, boolean v6Answers) {
        LoopbackUrls.firstResolvedIsV4 = () -> v4First;
        LoopbackUrls.prober = (host, port) -> {
            probed.add(host + ":" + port);
            return "127.0.0.1".equals(host) ? v4Answers : v6Answers;
        };
    }

    @AfterEach
    void restoreSeams() {
        LoopbackUrls.prober = (host, port) -> {
            throw new AssertionError("test forgot to arm the prober");
        };
        LoopbackUrls.firstResolvedIsV4 = () -> true;
    }

    @Test
    @DisplayName("non-localhost URLs are never probed and never touched")
    void nonLocalhostUntouched() {
        arm(true, false, false);
        assertThat(LoopbackUrls.needsProbe("https://example.com/")).isFalse();
        assertThat(LoopbackUrls.needsProbe("http://127.0.0.1:3000/")).isFalse();
        assertThat(LoopbackUrls.needsProbe("file:///tmp/x.html")).isFalse();
        assertThat(LoopbackUrls.needsProbe("not a url")).isFalse();
        assertThat(LoopbackUrls.resolve("https://example.com/"))
                .isEqualTo("https://example.com/");
        assertThat(probed).as("no socket ever opened for a foreign host").isEmpty();
    }

    @Test
    @DisplayName("when the first-resolved stack answers, the URL stays as typed")
    void asTypedWinsWhenFirstStackAnswers() {
        arm(true, true, false);
        assertThat(LoopbackUrls.resolve("http://localhost:4321/"))
                .isEqualTo("http://localhost:4321/");
        assertThat(probed).as("second stack never probed when the first works")
                .containsExactly("127.0.0.1:4321");
    }

    @Test
    @DisplayName("v4-first, only [::1] listening -> host rewritten to [::1] (the ng serve case)")
    void rewritesToV6WhenOnlyV6Listens() {
        arm(true, false, true);
        assertThat(LoopbackUrls.resolve("http://localhost:4321/path?q=1#f"))
                .isEqualTo("http://[::1]:4321/path?q=1#f");
        assertThat(probed).containsExactly("127.0.0.1:4321", "::1:4321");
    }

    @Test
    @DisplayName("v6-first, only 127.0.0.1 listening -> the mirror rewrite")
    void rewritesToV4WhenOnlyV4Listens() {
        arm(false, true, false);
        assertThat(LoopbackUrls.resolve("http://localhost:3000/app"))
                .isEqualTo("http://127.0.0.1:3000/app");
        assertThat(probed).containsExactly("::1:3000", "127.0.0.1:3000");
    }

    @Test
    @DisplayName("neither stack listening -> unchanged, so the error names what was typed")
    void honestFailureStaysAsTyped() {
        arm(true, false, false);
        assertThat(LoopbackUrls.resolve("http://localhost:9999/"))
                .isEqualTo("http://localhost:9999/");
    }

    @Test
    @DisplayName("literal(): http://localhost is always answered with a loopback ADDRESS, and the resolver is never asked")
    void literalNeverNamesLocalhost() {
        LoopbackUrls.firstResolvedIsV4 = () -> {
            throw new AssertionError("literal() must not ask the resolver, not even which stack comes first");
        };
        LoopbackUrls.prober = (host, port) -> {
            probed.add(host + ":" + port);
            return "127.0.0.1".equals(host);
        };
        assertThat(LoopbackUrls.literal("http://localhost:11434")).isEqualTo("http://127.0.0.1:11434");
        assertThat(probed).as("the second stack is asked only when the first is silent")
                .containsExactly("127.0.0.1:11434");

        probed.clear();
        LoopbackUrls.prober = (host, port) -> {
            probed.add(host + ":" + port);
            return "::1".equals(host);
        };
        assertThat(LoopbackUrls.literal("http://LOCALHOST:11434")).as("a server bound to [::1] only")
                .isEqualTo("http://[::1]:11434");
        assertThat(probed).containsExactly("127.0.0.1:11434", "::1:11434");

        LoopbackUrls.prober = (host, port) -> false;
        assertThat(LoopbackUrls.literal("http://localhost:11434"))
                .as("nothing listening: still an address, so the connect fails on this machine")
                .isEqualTo("http://127.0.0.1:11434");
        assertThat(LoopbackUrls.literal("http://localhost")).as("the scheme's port is probed, none is written")
                .isEqualTo("http://127.0.0.1");
    }

    @Test
    @DisplayName("literal() rewrites nothing but http://localhost: not https (the certificate names the host), not another host")
    void literalLeavesTheRestAlone() {
        LoopbackUrls.prober = (host, port) -> {
            throw new AssertionError("nothing here is probed");
        };
        for (String untouched : List.of("https://localhost:8443/v1", "http://127.0.0.1:11434",
                "http://[::1]:11434", "http://localhost.example.com:80", "https://models.example.com/v1",
                "not a url")) {
            assertThat(LoopbackUrls.literal(untouched)).isEqualTo(untouched);
        }
        assertThat(LoopbackUrls.literal(null)).isNull();
    }

    @Test
    @DisplayName("portless URLs probe the scheme default (80 / 443)")
    void schemeDefaultPorts() {
        arm(true, true, false);
        LoopbackUrls.resolve("http://localhost/");
        LoopbackUrls.resolve("https://localhost/");
        assertThat(probed).containsExactly("127.0.0.1:80", "127.0.0.1:443");
    }

    @Test
    @DisplayName("THE PROBE IS DIRECT: the real prober connects to this machine's loopback without asking the JVM's proxy selector (a SOCKS proxy would answer for ITS loopback)")
    void theRealProbeNeverAsksAProxySelector() throws Exception {
        java.net.ProxySelector before = java.net.ProxySelector.getDefault();
        List<java.net.URI> asked = new java.util.concurrent.CopyOnWriteArrayList<>();
        try (java.net.ServerSocket listening = new java.net.ServerSocket(0, 5,
                java.net.InetAddress.getByName("127.0.0.1"))) {
            int open = listening.getLocalPort();
            int closed;
            try (java.net.ServerSocket taken = new java.net.ServerSocket(0, 1,
                    java.net.InetAddress.getByName("127.0.0.1"))) {
                closed = taken.getLocalPort();
            }
            java.net.ProxySelector.setDefault(new java.net.ProxySelector() {
                @Override
                public List<java.net.Proxy> select(java.net.URI uri) {
                    asked.add(uri);
                    // a SOCKS proxy on a port nothing listens on: a probe sent
                    // through it could only fail
                    return List.of(new java.net.Proxy(java.net.Proxy.Type.SOCKS,
                            new java.net.InetSocketAddress("127.0.0.1", closed)));
                }

                @Override
                public void connectFailed(java.net.URI uri, java.net.SocketAddress sa, java.io.IOException e) {
                    // nothing to do
                }
            });
            assertThat(LoopbackUrls.DIRECT.connects("127.0.0.1", open))
                    .as("something listens on this machine, and the probe finds it itself").isTrue();
            assertThat(LoopbackUrls.DIRECT.connects("127.0.0.1", closed)).isFalse();
            assertThat(asked).as("the selector was never asked where to send a loopback probe").isEmpty();
        } finally {
            java.net.ProxySelector.setDefault(before);
        }
    }

    @Test
    @DisplayName("Gate: every localhost-capable HTTP seam routes through LoopbackUrls.resolve")
    void sitesRouteThroughResolver() throws Exception {
        // The six seams a localhost URL can actually reach: the Browser
        // (the v1.259.0 original), API Studio sends (the {{baseUrl}}
        // offer announces "http://localhost:<port>" verbatim), the rack
        // HTTP console and BEACON (user-pointed URLs), CouchDB (the
        // stock install is localhost:5984) and JSON-RPC (localhost
        // devnets). A seventh since KVASIR gained a model server the user
        // names (localhost:11434 is the commonest one): KvasirClient, which
        // takes literal(), the form that never asks the resolver.
        // Deliberately OUT, endpoints fixed remote by construction:
        // UpdateCheck (github.com), DigitalOceanClient (api.digitalocean.com).
        java.util.List<String> sites = java.util.List.of(
                "../rack/src/main/java/org/nmox/studio/rack/engine/KvasirClient.java",
                "../ui/src/main/java/org/nmox/studio/ui/browser/fx/FxBrowserPanel.java",
                "../apiclient/src/main/java/org/nmox/studio/apiclient/api/ApiClient.java",
                "../rack/src/main/java/org/nmox/studio/rack/devices/HttpDevice.java",
                "../rack/src/main/java/org/nmox/studio/rack/devices/BeaconDevice.java",
                "../dbstudio/src/main/java/org/nmox/studio/dbstudio/engine/CouchBackend.java",
                "../web3/src/main/java/org/nmox/studio/web3/engine/JsonRpcClient.java");
        for (String site : sites) {
            String src = java.nio.file.Files.readString(java.nio.file.Path.of(site));
            assertThat(src).as("%s routes through LoopbackUrls", site)
                    .contains("LoopbackUrls.");
        }
    }
}
