package org.nmox.studio.core.http;

import java.net.http.HttpClient;
import java.time.Duration;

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

    private HttpClientFactory() {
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

    /** Lazy holder: no second pool, no second selector thread, at class load. */
    private static final class Unredirected {

        static final HttpClient CLIENT = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(10))
                .followRedirects(HttpClient.Redirect.NEVER)
                .build();
    }
}
