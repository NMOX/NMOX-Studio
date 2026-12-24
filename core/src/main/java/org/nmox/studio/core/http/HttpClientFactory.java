package org.nmox.studio.core.http;

import java.io.IOException;
import java.net.Proxy;
import java.net.ProxySelector;
import java.net.SocketAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.time.Duration;
import java.util.List;

/**
 * The IDE's one HTTP connection pool. Every subsystem that speaks HTTP
 * (PING and BEACON devices, API Studio, the cloud clients) used to
 * build its own {@link HttpClient} — four pools, four executors, one
 * per classloader. An HttpClient is thread-safe and made to be shared;
 * per-request deadlines belong on the request, not the client.
 */
public final class HttpClientFactory {

    private static final HttpClient SHARED = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(10))
            .followRedirects(HttpClient.Redirect.NORMAL)
            .build();

    /**
     * The same, for a request that must not be carried anywhere its author
     * did not name. Measured on JDK 25 against two servers: across a
     * redirect to another host, {@link HttpClient.Redirect#NORMAL} drops
     * {@code Authorization} and {@code Cookie} but sends every other header
     * the request had (an {@code X-Api-Key}), and on 307 and 308 the body
     * too. Built on first use: most sessions never need the second pool.
     */
    private static final class Staying {
        static final HttpClient CLIENT = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(10))
                .followRedirects(HttpClient.Redirect.NEVER)
                .build();
    }

    private HttpClientFactory() {
    }

    /** A shared client that follows no redirect: the 3xx is the answer, and the caller says where it pointed. */
    public static HttpClient sharedNoRedirects() {
        return Staying.CLIENT;
    }

    /** The shared client. Set timeouts per request via HttpRequest.timeout(). */
    public static HttpClient shared() {
        return SHARED;
    }

    /**
     * The one client that never follows a redirect, for a request whose
     * recipient the user was asked about by name: KVASIR's own-model
     * provider posts a key and a selection of source code to the
     * {@code host:port} its consent names, and a followed 307 or 308
     * re-sends the request body to wherever the answer points: a host
     * nobody agreed to. A 3xx comes back to the caller as an
     * answer to report, not a place to go. Still one instance, built on
     * first use, so the second pool costs nothing until that provider is
     * asked.
     */
    public static HttpClient unredirected() {
        return Unredirected.CLIENT;
    }

    /**
     * {@link #unredirected()} that asks NO proxy selector: the connection
     * is made to the address in the request and to nothing else. For a
     * request to THIS MACHINE (a literal loopback address).
     *
     * <p>A client built without {@code proxy(...)} hands every request to
     * the JVM's default {@link ProxySelector}, and the platform installs
     * its own there at boot. Measured 2026-12-23 against a recording
     * selector: a plain-http POST to {@code 127.0.0.1} went to the PROXY,
     * body and {@code Authorization} header and all, and the server it was
     * addressed to saw nothing. The platform's selector exempts
     * {@code localhost} and {@code 127.0.0.1} by name and nothing else:
     * {@code [::1]}, {@code 127.0.0.2} and the mapped form all go to a
     * configured proxy. "Plain http is accepted only for this machine"
     * means nothing if the bytes are then handed to another machine to
     * deliver, so a loopback request never consults a selector at all.
     */
    public static HttpClient unredirectedDirect() {
        return Direct.CLIENT;
    }

    /**
     * The JVM's default selector, asked at REQUEST time. A client built
     * with no {@code proxy(...)} captures whichever selector is the default
     * when the client is BUILT; the platform installs its own during boot,
     * and a client built a moment earlier would never hear of it. Asking
     * late costs one static read per request.
     */
    private static final ProxySelector DEFAULT_AT_REQUEST = new ProxySelector() {
        @Override
        public List<Proxy> select(URI uri) {
            ProxySelector now = ProxySelector.getDefault();
            return now == null ? List.of(Proxy.NO_PROXY) : now.select(uri);
        }

        @Override
        public void connectFailed(URI uri, SocketAddress address, IOException failure) {
            ProxySelector now = ProxySelector.getDefault();
            if (now != null) {
                now.connectFailed(uri, address, failure);
            }
        }
    };

    /** Lazy holder: no second pool, no second selector thread, at class load. */
    private static final class Unredirected {

        static final HttpClient CLIENT = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(10))
                .followRedirects(HttpClient.Redirect.NEVER)
                .proxy(DEFAULT_AT_REQUEST)
                .build();
    }

    /** Lazy holder for the client that asks no selector. */
    private static final class Direct {

        static final HttpClient CLIENT = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(10))
                .followRedirects(HttpClient.Redirect.NEVER)
                .proxy(HttpClient.Builder.NO_PROXY)
                .build();
    }
}
