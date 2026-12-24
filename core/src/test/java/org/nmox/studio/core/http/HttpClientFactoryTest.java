package org.nmox.studio.core.http;

import java.net.http.HttpClient;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The one-pool law: every HTTP-speaking subsystem shares a single
 * {@link HttpClient}, so the factory must hand back the same instance
 * every time, with the connect deadline baked in and redirects followed
 * the way the consumers were written for. No request leaves this test —
 * building a client opens no connection.
 */
class HttpClientFactoryTest {

    @Test
    @DisplayName("shared() is one client for the whole IDE, not a client per call")
    void sharedIsASingleton() {
        assertThat(HttpClientFactory.shared()).isSameAs(HttpClientFactory.shared());
    }

    @Test
    @DisplayName("unredirected() is one client too, with a connect timeout, and it never follows a redirect")
    void unredirectedNeverFollows() {
        assertThat(HttpClientFactory.unredirected()).isSameAs(HttpClientFactory.unredirected())
                .isNotSameAs(HttpClientFactory.shared());
        assertThat(HttpClientFactory.unredirected().followRedirects()).isEqualTo(HttpClient.Redirect.NEVER);
        assertThat(HttpClientFactory.unredirected().connectTimeout()).isPresent();
        assertThat(HttpClientFactory.shared().followRedirects())
                .as("the shared pool keeps the behaviour its callers were written for")
                .isEqualTo(HttpClient.Redirect.NORMAL);
    }

    @Test
    @DisplayName("unredirectedDirect() asks no proxy selector: whatever the JVM default says, the answer is DIRECT")
    void directNeverAsksAProxy() {
        HttpClient direct = HttpClientFactory.unredirectedDirect();
        assertThat(direct).isSameAs(HttpClientFactory.unredirectedDirect())
                .isNotSameAs(HttpClientFactory.unredirected());
        assertThat(direct.followRedirects()).isEqualTo(HttpClient.Redirect.NEVER);
        assertThat(direct.connectTimeout()).isPresent();
        java.net.ProxySelector before = java.net.ProxySelector.getDefault();
        java.util.List<java.net.URI> asked = new java.util.concurrent.CopyOnWriteArrayList<>();
        java.net.ProxySelector.setDefault(recording(asked));
        try {
            assertThat(direct.proxy()).as("a client with no selector of its own uses the JVM default").isPresent();
            for (String url : java.util.List.of("http://127.0.0.1:11434/v1", "http://[::1]:11434/v1",
                    "http://127.0.0.2:11434/v1", "http://[::ffff:127.0.0.1]:11434/v1")) {
                assertThat(direct.proxy().get().select(java.net.URI.create(url))).as(url)
                        .containsExactly(java.net.Proxy.NO_PROXY);
            }
            assertThat(asked).as("the JVM default selector was never consulted").isEmpty();
        } finally {
            java.net.ProxySelector.setDefault(before);
        }
    }

    @Test
    @DisplayName("unredirected() asks the JVM default selector at request time, so one installed after the client was built is heard")
    void unredirectedHearsALateSelector() {
        HttpClient client = HttpClientFactory.unredirected(); // built now, before the selector below exists
        java.net.ProxySelector before = java.net.ProxySelector.getDefault();
        java.util.List<java.net.URI> asked = new java.util.concurrent.CopyOnWriteArrayList<>();
        java.net.ProxySelector.setDefault(recording(asked));
        try {
            java.net.URI gateway = java.net.URI.create("https://gateway.example.com/v1");
            assertThat(client.proxy().orElseThrow().select(gateway)).hasSize(1)
                    .first().extracting(java.net.Proxy::type).isEqualTo(java.net.Proxy.Type.HTTP);
            assertThat(asked).containsExactly(gateway);
            java.net.ProxySelector.setDefault(null);
            assertThat(client.proxy().orElseThrow().select(gateway))
                    .as("no default selector at all means direct").containsExactly(java.net.Proxy.NO_PROXY);
        } finally {
            java.net.ProxySelector.setDefault(before);
        }
    }

    /** A selector that sends everything to a proxy nothing listens on, and writes down what it was asked. */
    private static java.net.ProxySelector recording(java.util.List<java.net.URI> asked) {
        return new java.net.ProxySelector() {
            @Override
            public java.util.List<java.net.Proxy> select(java.net.URI uri) {
                asked.add(uri);
                return java.util.List.of(new java.net.Proxy(java.net.Proxy.Type.HTTP,
                        java.net.InetSocketAddress.createUnresolved("proxy.invalid", 3128)));
            }

            @Override
            public void connectFailed(java.net.URI uri, java.net.SocketAddress sa, java.io.IOException e) {
            }
        };
    }

    @Test
    @DisplayName("the shared client carries a real connect timeout")
    void connectTimeoutIsSet() {
        assertThat(HttpClientFactory.shared().connectTimeout()).isPresent();
    }

    @Test
    @DisplayName("sharedNoRedirects() is a second single client that follows NO redirect, with the same connect timeout")
    void theStayingClientFollowsNothing() {
        HttpClient staying = HttpClientFactory.sharedNoRedirects();
        assertThat(staying).isSameAs(HttpClientFactory.sharedNoRedirects()).isNotSameAs(HttpClientFactory.shared());
        assertThat(staying.followRedirects()).isEqualTo(HttpClient.Redirect.NEVER);
        assertThat(staying.connectTimeout()).isEqualTo(HttpClientFactory.shared().connectTimeout());
        assertThat(HttpClientFactory.shared().followRedirects())
                .as("the ordinary client still follows, as its consumers were written for")
                .isEqualTo(HttpClient.Redirect.NORMAL);
    }
}
