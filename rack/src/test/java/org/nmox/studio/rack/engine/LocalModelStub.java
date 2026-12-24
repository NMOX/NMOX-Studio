package org.nmox.studio.rack.engine;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.io.PrintStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.Executors;

/**
 * A walk aid, never shipped: the smallest thing that answers like an
 * OpenAI-compatible model server, so KVASIR's "your own model" provider
 * can be walked in the assembled app without installing a model.
 *
 * <p>JDK only. It binds a LOOPBACK address and nothing else, answers
 * {@code POST …/chat/completions} with a fixed two-sentence explanation
 * that says how many characters it was sent, and prints one line per
 * request. It never prints the {@code Authorization} value: only whether
 * one came, and whether it was the one asked for.
 *
 * <pre>
 * java rack/src/test/java/org/nmox/studio/rack/engine/LocalModelStub.java 11434
 * java -cp rack/target/test-classes org.nmox.studio.rack.engine.LocalModelStub 11434
 *
 *   LocalModelStub &lt;port&gt; [delay-seconds] [required-key] [bind-address]
 *
 *   delay-seconds   wait this long before answering (to walk STOP, and "took too long")
 *   required-key    answer 401 unless the request carries "Authorization: Bearer &lt;this&gt;"
 *                   ("-" for none)
 *   bind-address    127.0.0.1 (the default) or ::1, to walk a server that
 *                   listens on one stack only
 * </pre>
 */
public final class LocalModelStub implements AutoCloseable {

    private final HttpServer server;
    private final int delaySeconds;
    private final String requiredKey;
    private final PrintStream log;

    /**
     * Starts the stub.
     *
     * @param bind a loopback address; anything else is refused
     * @param port 0 for any free port
     * @param requiredKey null or empty for "no key asked"
     */
    public LocalModelStub(InetAddress bind, int port, int delaySeconds, String requiredKey, PrintStream log)
            throws IOException {
        if (!bind.isLoopbackAddress()) {
            throw new IllegalArgumentException("the stub listens on this machine only: " + bind.getHostAddress());
        }
        this.delaySeconds = Math.max(0, delaySeconds);
        this.requiredKey = requiredKey == null ? "" : requiredKey;
        this.log = log;
        server = HttpServer.create(new InetSocketAddress(bind, port), 0);
        server.createContext("/", this::handle);
        // its own threads, so a delayed answer does not hold up the next request
        server.setExecutor(Executors.newCachedThreadPool(r -> {
            Thread t = new Thread(r, "local-model-stub");
            t.setDaemon(true);
            return t;
        }));
        server.start();
    }

    /** The port it is listening on. */
    public int port() {
        return server.getAddress().getPort();
    }

    /** The fixed answer for a request of {@code characters} characters. */
    static String explanation(int characters) {
        return "This is the walk stub, not a model: your request was " + characters + " characters long. "
                + "A real model server at this address would explain the failure here.";
    }

    /** The line printed for one request. The Authorization VALUE is never part of it. */
    static String logLine(String method, String path, int characters, String authorization, String requiredKey) {
        String key;
        if (authorization == null) {
            key = "no Authorization header";
        } else if (requiredKey.isEmpty()) {
            key = "an Authorization header (value not shown)";
        } else {
            key = ("Bearer " + requiredKey).equals(authorization)
                    ? "the expected key" : "an Authorization header that is NOT the expected key";
        }
        return method + " " + path + " | " + characters + " characters | " + key;
    }

    private void handle(HttpExchange exchange) throws IOException {
        try {
            String body = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
            String authorization = exchange.getRequestHeaders().getFirst("Authorization");
            String path = exchange.getRequestURI().getRawPath();
            log.println(logLine(exchange.getRequestMethod(), path, body.length(), authorization, requiredKey));
            log.flush();
            if (!"POST".equals(exchange.getRequestMethod()) || !path.endsWith("/chat/completions")) {
                answer(exchange, 404, "{\"error\":{\"message\":\"the stub answers POST /v1/chat/completions only\"}}");
                return;
            }
            if (!requiredKey.isEmpty() && !("Bearer " + requiredKey).equals(authorization)) {
                answer(exchange, 401, "{\"error\":{\"message\":\"this stub was started with a required key\"}}");
                return;
            }
            if (delaySeconds > 0) {
                try {
                    Thread.sleep(delaySeconds * 1000L);
                } catch (InterruptedException stopped) {
                    Thread.currentThread().interrupt();
                    return;
                }
            }
            try {
                answer(exchange, 200, "{\"model\":\"walk-stub\",\"choices\":[{\"index\":0,\"finish_reason\":\"stop\","
                        + "\"message\":{\"role\":\"assistant\",\"content\":\"" + explanation(body.length()) + "\"}}]}");
            } catch (IOException hungUp) {
                // the asker closed the connection while this waited: that is what STOP does
                log.println("  the connection was closed before the answer could be written");
                log.flush();
            }
        } finally {
            exchange.close();
        }
    }

    private static void answer(HttpExchange exchange, int status, String json) throws IOException {
        byte[] out = json.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().add("Content-Type", "application/json");
        exchange.sendResponseHeaders(status, out.length);
        exchange.getResponseBody().write(out);
    }

    @Override
    public void close() {
        server.stop(0);
    }

    /** {@code LocalModelStub <port> [delay-seconds] [required-key|-] [bind-address]}. */
    public static void main(String[] args) throws IOException {
        if (args.length < 1) {
            System.err.println("usage: LocalModelStub <port> [delay-seconds] [required-key|-] [bind-address]");
            System.exit(2);
            return;
        }
        int port = Integer.parseInt(args[0]);
        int delay = args.length > 1 ? Integer.parseInt(args[1]) : 0;
        String key = args.length > 2 && !"-".equals(args[2]) ? args[2] : "";
        String bind = args.length > 3 ? args[3] : "127.0.0.1";
        if (!"127.0.0.1".equals(bind) && !"::1".equals(bind)) {
            System.err.println("bind-address is 127.0.0.1 or ::1; the stub never listens beyond this machine");
            System.exit(2);
            return;
        }
        // a literal, so no resolver is asked
        LocalModelStub stub = new LocalModelStub(InetAddress.getByName(bind), port, delay, key, System.out);
        String host = bind.contains(":") ? "[" + bind + "]" : bind;
        System.out.println("LocalModelStub listening at http://" + host + ":" + stub.port() + "/v1"
                + (delay > 0 ? " | answers after " + delay + " s" : "")
                + (key.isEmpty() ? " | asks for no key" : " | asks for a key")
                + " | Ctrl+C stops it");
        Runtime.getRuntime().addShutdownHook(new Thread(stub::close));
        // the server's own threads are daemons; hold the process open
        try {
            Thread.currentThread().join();
        } catch (InterruptedException ended) {
            Thread.currentThread().interrupt();
        }
    }
}
