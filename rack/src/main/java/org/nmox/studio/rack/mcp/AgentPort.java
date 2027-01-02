package org.nmox.studio.rack.mcp;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.HexFormat;
import java.util.ArrayList;
import java.util.List;
import org.nmox.studio.core.http.HttpBodies;
import org.nmox.studio.core.spi.LiveRuns;
import org.nmox.studio.core.spi.LiveServings;

/**
 * The Agent Port's transport (futures-2031 F4): a loopback-witnessed
 * MCP Streamable-HTTP endpoint over the JDK's httpserver — the
 * SiteServer recipe with the trust laws rewritten for a caller that is
 * not the user at the keyboard. OFF by default and started only by an
 * explicit gesture; binds loopback and WITNESSES it; demands the
 * per-start bearer token on every request (constant-time compare, 401
 * otherwise); REFUSES any request carrying an Origin header outright —
 * a browser page rebinding to localhost sends one, a native MCP client
 * does not (the spec's own DNS-rebinding defense, made total); caps
 * the request body; and answers exactly two verbs — POST for every
 * request/response exchange, and GET for the Streamable HTTP event
 * stream (v2.84.0), which is served only when the SAME checks pass and
 * the client actually asks for {@code text/event-stream}. Any other GET
 * is 405. This sentence used to say the port answered POST alone and
 * that GET was "honestly 405, not half-implemented": true when it was
 * written, false from v2.84.0 onward, and the kind of stale claim an
 * auditor reads first — the inline comment at the 405 has said "the SSE
 * GET was served above" ever since.
 */
public final class AgentPort {

    /** Request bodies past this are refused — no MCP message is 1 MB. */
    static final int MAX_REQUEST_BYTES = 1024 * 1024;
    /** Open GET streams past this are refused (503) — one agent needs one;
     *  an unbounded count is an unbounded set of sockets and buffers (v2.84.0 review). */
    static final int MAX_STREAMS = 8;

    // a process-lifetime CSPRNG, seeded once and reused for every port
    // start (a per-call new SecureRandom is used-only-once — sharing it
    // is both the lint fix and the correct shape)
    private static final SecureRandom TOKEN_RANDOM = new SecureRandom();

    private final HttpServer server;
    private final String token;
    private final String productVersion;
    private final McpTools tools;
    private final McpSubscriptions subs = new McpSubscriptions();
    private final List<Runnable> unwatch = new ArrayList<>();
    // the completion/complete resolver (v2.84.0): the symbol index and the
    // aim, looked up lazily per request — nothing at construction
    private final McpCompletions completions = McpCompletions.production();

    private AgentPort(HttpServer server, String token, McpTools tools,
            String productVersion) {
        this.server = server;
        this.token = token;
        this.tools = tools;
        this.productVersion = productVersion;
    }

    /**
     * Binds loopback on an ephemeral port with a fresh SecureRandom
     * token and starts serving. The caller shows the user the port and
     * token ONCE; the token is never logged, and it is persisted only
     * when the user asks for it to be kept — and then only in the OS
     * keychain ({@link AgentPortKeep}, 3.2), never in a file of ours.
     */
    public static AgentPort start(McpTools tools, String productVersion)
            throws IOException {
        return start(tools, productVersion, 0, newToken());
    }

    /**
     * The kept-address start (3.2): binds loopback on exactly
     * {@code port} (0 = ephemeral) and demands exactly {@code token}.
     * A taken port is a {@link java.net.BindException}, not a silent
     * move — the caller decides what a moved address means and says so.
     * A token outside {@link #wellFormedToken} is refused: a kept value
     * read back from the keychain is still input.
     */
    public static AgentPort start(McpTools tools, String productVersion,
            int port, String token) throws IOException {
        if (!wellFormedToken(token)) {
            throw new IOException("Refused to serve: the token is not well-formed.");
        }
        if (port < 0 || port > 65535) {
            throw new IOException("Refused to serve: no such port " + port + ".");
        }
        HttpServer server = HttpServer.create(
                new InetSocketAddress(InetAddress.getLoopbackAddress(), port), 0);
        if (!server.getAddress().getAddress().isLoopbackAddress()) {
            // the witness: never trust the request, verify the bind
            server.stop(0);
            throw new IOException("Refused to serve: bind is not loopback.");
        }
        AgentPort agentPort = new AgentPort(server, token, tools, productVersion);
        server.createContext("/mcp", agentPort::handle);
        agentPort.watch();
        server.start();
        return agentPort;
    }

    /** A fresh 256-bit token, hex — a subset of the url-safe alphabet a shell passes untouched. */
    static String newToken() {
        byte[] raw = new byte[32];
        TOKEN_RANDOM.nextBytes(raw);
        return HexFormat.of().formatHex(raw);
    }

    /**
     * True for a token this port will demand: 32 to 256 characters of
     * {@code [A-Za-z0-9_-]} — the alphabet {@link #newToken} draws from
     * (hex) and url-safe base64 both fit, and nothing a shell, a JSON
     * string or an HTTP header would reinterpret does.
     */
    static boolean wellFormedToken(String token) {
        if (token == null || token.length() < 32 || token.length() > 256) {
            return false;
        }
        for (int i = 0; i < token.length(); i++) {
            char c = token.charAt(i);
            boolean ok = (c >= 'A' && c <= 'Z') || (c >= 'a' && c <= 'z')
                    || (c >= '0' && c <= '9') || c == '_' || c == '-';
            if (!ok) {
                return false;
            }
        }
        return true;
    }

    public int port() {
        return server.getAddress().getPort();
    }

    public String token() {
        return token;
    }

    public String url() {
        return "http://127.0.0.1:" + port() + "/mcp";
    }

    public void stop() {
        for (Runnable r : unwatch) {
            r.run();
        }
        unwatch.clear();
        subs.close();
        server.stop(0);
    }

    /** GET streams attached right now — agents listening for pushes. */
    public int attachedStreams() {
        return subs.attachedCount();
    }

    // the last AUTHORIZED request's clock (v2.85.0): a POST-only agent
    // never streams, so the chip's "no agent streaming" was true and
    // uninformative — "last request 3 s ago" is the liveness a user can read
    private volatile long lastRequestAt = -1;

    /** Millis since the last authorized request, or -1 when none yet. */
    public long sinceLastRequestMillis() {
        long at = lastRequestAt;
        return at < 0 ? -1 : Math.max(0, System.currentTimeMillis() - at);
    }

    /** The port's subscriptions — tests read them. */
    McpSubscriptions subscriptions() {
        return subs;
    }

    /**
     * The registries whose changes become {@code resources/updated} frames
     * (v2.84.0), each with the URIs it moves; listener symmetry — every
     * add here has its remove in {@link #stop}. Absent registries (no
     * rack in the session) are simply not watched.
     */
    private void watch() {
        Runnable runs = () -> subs.updated("nmox://runs", "nmox://context");
        LiveRuns.addListener(runs);
        unwatch.add(() -> LiveRuns.removeListener(runs));
        LiveServings servings = LiveServings.find();
        if (servings != null) {
            LiveServings.Listener l = () -> subs.updated("nmox://servers", "nmox://context");
            servings.addListener(l);
            unwatch.add(() -> servings.removeListener(l));
        }
        // the editor: what the user looks at (v2.84.0) — the window registry
        // fires on the EDT; the frame write rides the push daemon, so the EDT
        // never waits on a socket
        java.beans.PropertyChangeListener editor = evt -> {
            String p = evt.getPropertyName();
            if (org.openide.windows.TopComponent.Registry.PROP_ACTIVATED.equals(p)
                    || org.openide.windows.TopComponent.Registry.PROP_OPENED.equals(p)
                    || org.openide.windows.TopComponent.Registry.PROP_TC_OPENED.equals(p)
                    || org.openide.windows.TopComponent.Registry.PROP_TC_CLOSED.equals(p)) {
                subs.updated("nmox://editor", "nmox://context");
            }
        };
        org.openide.windows.TopComponent.getRegistry().addPropertyChangeListener(editor);
        unwatch.add(() -> org.openide.windows.TopComponent.getRegistry().removePropertyChangeListener(editor));
        // a save (or the first edit) changes editor_state's unsaved flags
        // without moving a window: the loaders' modified set is that signal
        javax.swing.event.ChangeListener saved = evt -> subs.updated("nmox://editor", "nmox://context");
        org.openide.loaders.DataObject.getRegistry().addChangeListener(saved);
        unwatch.add(() -> org.openide.loaders.DataObject.getRegistry().removeChangeListener(saved));
        try {
            // every line every run prints, as MCP log messages (v2.84.0):
            // lifecycle at info (a failed exit at error), stderr at warning,
            // output at debug — so the default level carries only starts and
            // ends, and an agent that wants the firehose asks for it
            StreamSecrets secrets = new StreamSecrets();
            org.nmox.studio.rack.engine.RackBus.Listener bus = (device, line, err) -> {
                String level = logLevel(line, err);
                // heard whether or not anybody listens: a key lies across lines
                java.util.function.Supplier<String> told = secrets.heard(device, line, err);
                if (subs.wants(level)) {
                    subs.log(level, device, told.get());
                }
            };
            org.nmox.studio.rack.engine.RackBus.subscribe(bus);
            unwatch.add(() -> org.nmox.studio.rack.engine.RackBus.unsubscribe(bus));
            org.nmox.studio.rack.engine.DiagnosticsBus.Listener d =
                    (tool, problems) -> subs.updated("nmox://diagnostics", "nmox://context");
            org.nmox.studio.rack.engine.DiagnosticsBus.addListener(d);
            unwatch.add(() -> org.nmox.studio.rack.engine.DiagnosticsBus.removeListener(d));
            Runnable rec = () -> subs.updated("nmox://history", "nmox://last-failure", "nmox://context");
            org.nmox.studio.rack.engine.FlightRecorder.getDefault().addChangeListener(rec);
            unwatch.add(() -> org.nmox.studio.rack.engine.FlightRecorder.getDefault().removeChangeListener(rec));
        } catch (RuntimeException | LinkageError absent) {
            // a session without the rack's engine: those resources never change
        }
    }

    private void handle(HttpExchange exchange) throws IOException {
        // the GET stream stays open past this method — it must not sit
        // inside the try-with-resources that closes every other exchange
        if ("GET".equals(exchange.getRequestMethod())
                && exchange.getRequestHeaders().getFirst("Origin") == null
                && authorized(exchange)
                && acceptsEventStream(exchange)) {
            lastRequestAt = System.currentTimeMillis();
            openStream(exchange);
            return;
        }
        try (exchange) {
            // a browser-originated request carries Origin; no native MCP
            // client does — refuse the whole class before anything else
            if (exchange.getRequestHeaders().getFirst("Origin") != null) {
                refuse(exchange, 403, "Refused: this request has an Origin header, which a browser's page sends. "
                        + "The Agent Port answers programs, not pages.");
                return;
            }
            if (!authorized(exchange)) {
                refuse(exchange, 401, "The Agent Port does not know this token. It makes a new one at each start, "
                        + "unless \"Keep this address and token\" is on. "
                        + "The one that counts now is in NMOX Studio under Tools > Agent Port (MCP)...");
                return;
            }
            if (!"POST".equals(exchange.getRequestMethod())) {
                // a plain GET is not a page (405); the SSE GET was served above
                refuse(exchange, 405, "Send messages with POST, or open the stream with GET and Accept: text/event-stream.");
                return;
            }
            lastRequestAt = System.currentTimeMillis();
            String body;
            try (InputStream in = exchange.getRequestBody()) {
                // a client that sends headers and then stalls must not hold a
                // server thread forever: ten seconds for a request body
                HttpBodies.Capped capped = HttpBodies.readUtf8(in, MAX_REQUEST_BYTES,
                        java.time.Duration.ofSeconds(10));
                if (capped.truncated()) {
                    refuse(exchange, 413, "This message is larger than " + MAX_REQUEST_BYTES + " bytes."); // over-cap is refused, never clipped
                    return;
                }
                body = capped.text();
            }
            String version = exchange.getRequestHeaders().getFirst("MCP-Protocol-Version");
            if (!McpProtocol.speaks(version) && !McpProtocol.isInitialize(body)) {
                // not in the words of a newer server: a client that speaks both reads this as "begin with initialize"
                refuse(exchange, 400, "This Agent Port does not speak the MCP-Protocol-Version of this request. Send initialize first; it speaks "
                        + String.join(", ", McpProtocol.VERSIONS) + ".");
                return;
            }
            String response;
            try {
                response = McpProtocol.handleBody(body, version, tools, productVersion, subs, completions);
            } catch (RuntimeException ex) {
                // defense in depth under the every-refusal-speaks law: an
                // uncaught throw here would make httpserver DROP the
                // connection — silence, the one thing this port must
                // never answer with. Every protocol path guards its own
                // handlers; this net is for whatever a future path forgets.
                response = "{\"jsonrpc\":\"2.0\",\"id\":null,\"error\":{\"code\":-32603,"
                        + "\"message\":\"Internal error\"}}";
            }
            if (response == null) {
                // a notification: acknowledged with 202 and no body
                exchange.sendResponseHeaders(202, -1);
                return;
            }
            byte[] bytes = response.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().set("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, bytes.length);
            try (OutputStream out = exchange.getResponseBody()) {
                out.write(bytes);
            }
        }
    }

    /** The log level of one bus line — the flight recorder's own reading of the lifecycle marks. */
    static String logLevel(String line, boolean err) {
        if (line.startsWith("$ ")) {
            return "info";
        }
        if (line.startsWith("[exit ")) {
            return err ? "error" : "info";
        }
        return err ? "warning" : "debug";
    }

    private static boolean acceptsEventStream(HttpExchange exchange) {
        String accept = exchange.getRequestHeaders().getFirst("Accept");
        return accept != null && accept.contains("text/event-stream");
    }

    /**
     * The Streamable HTTP GET stream (v2.84.0): server-to-client frames —
     * here only {@code notifications/resources/updated} for subscribed
     * URIs. Chunked, kept open until the client leaves or the port stops.
     */
    private void openStream(HttpExchange exchange) throws IOException {
        // claimed, not merely counted: two GETs arriving together would both
        // read room under a bare count and both take it (v2.109.0)
        if (!subs.reserve(MAX_STREAMS)) {
            // refused out loud, with the reason a client can read
            try (exchange) {
                refuse(exchange, 503, "This Agent Port has " + MAX_STREAMS + " open streams already. Close one first.");
            }
            return;
        }
        try {
            exchange.getResponseHeaders().set("Content-Type", "text/event-stream");
            exchange.getResponseHeaders().set("Cache-Control", "no-cache");
            exchange.sendResponseHeaders(200, 0);
            OutputStream out = exchange.getResponseBody();
            out.write(": connected\n\n".getBytes(StandardCharsets.UTF_8));
            out.flush();
            // the slot goes back when the stream goes, whichever way it goes:
            // dropped, or refused by a subscriptions registry already closed
            subs.attach(out, () -> {
                subs.release();
                exchange.close();
            });
        } catch (IOException | RuntimeException e) {
            // the client left between the reservation and the first byte
            subs.release();
            throw e;
        }
    }

    private boolean authorized(HttpExchange exchange) {
        String header = exchange.getRequestHeaders().getFirst("Authorization");
        if (header == null || !header.startsWith("Bearer ")) {
            return false;
        }
        // constant-time: a timing kvasir on a secret is still an kvasir
        return MessageDigest.isEqual(
                header.substring("Bearer ".length()).getBytes(StandardCharsets.UTF_8),
                token.getBytes(StandardCharsets.UTF_8));
    }

    /** Says no, and in one line why: an empty 401 is read as "the server is broken". Never a word about the token's value. */
    private static void refuse(HttpExchange exchange, int status, String why) throws IOException {
        byte[] said = (why + "\n").getBytes(StandardCharsets.UTF_8);
        boolean head = "HEAD".equals(exchange.getRequestMethod()); // its answer has no body
        exchange.getResponseHeaders().set("Content-Type", "text/plain; charset=utf-8");
        exchange.sendResponseHeaders(status, head ? -1 : said.length);
        if (!head) {
            exchange.getResponseBody().write(said);
        }
    }
}
