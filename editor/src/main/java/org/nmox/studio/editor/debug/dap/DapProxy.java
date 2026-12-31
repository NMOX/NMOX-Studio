package org.nmox.studio.editor.debug.dap;

import org.nmox.studio.core.util.Threads;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.logging.Level;
import java.util.logging.Logger;

import org.json.JSONObject;

/**
 * Flattens js-debug's multi-session protocol into the single DAP session
 * the NetBeans debugger client speaks.
 *
 * js-debug's first connection is only a coordinator: after {@code launch}
 * it sends a {@code startDebugging} reverse request and expects the client
 * to open a SECOND connection for the real target — the platform client
 * (stream-based, no ability to dial) can never do that, so the debuggee
 * sits paused forever. This proxy sits between them: pass-through until
 * {@code startDebugging}, then it answers the reverse request itself,
 * dials the child, replays the client's breakpoints, and from then on
 * routes client requests to the child and both connections' events back
 * up — one flat session as far as NetBeans can tell.
 *
 * <p>Every FURTHER target — a child process the program forks, a worker
 * thread, a page's Web Worker — arrives as another {@code startDebugging},
 * on whichever link spawned it. Those become real NetBeans sessions of
 * their own (v2.156.0): the platform's DAP client cannot dial a socket for
 * a {@code startDebugging}, but it does implement js-debug's OLDER child
 * protocol, an {@code attachedChildSession} request naming a loopback port
 * it dials itself, opening a new session with {@code initialize} and a bare
 * {@code attach}. A {@link ChildRelay} is that port: it accepts the platform
 * once, dials the adapter, and pumps both ways, rewriting the bare attach
 * into the launch that names the pending target and answering any
 * {@code startDebugging} the adapter raises on that link with yet another
 * relay — so grandchildren work by construction.
 *
 * Every outgoing frame gets a fresh per-link {@code seq}; responses map
 * back to the client's original seq via per-link pending tables. All
 * threads are named daemons; nothing here ever touches the EDT.
 */
public final class DapProxy {

    private static final Logger LOG = Logger.getLogger(DapProxy.class.getName());
    /** Pending-table marker: the proxy itself sent this request. */
    private static final int PROXY = -1;

    private final Socket parentSocket;
    private final Socket proxySideClient;
    private final Socket actionSideClient;
    private final int adapterPort;
    private final Runnable onClosed;

    private volatile Socket childSocket;
    private volatile boolean spliced;
    /** Session over: pumps stopped, client half-closed. Set once. */
    private final AtomicBoolean sessionEnded = new AtomicBoolean();
    /** onClosed fires exactly once, from whichever path gets there first. */
    private final AtomicBoolean adapterStopped = new AtomicBoolean();
    private volatile JSONObject childConfiguration;
    /**
     * The verb the first target asked to be started with: {@code launch}
     * for a program the adapter started, {@code attach} for one it attached
     * to. js-debug says which in its {@code startDebugging}, and the splice
     * answers with the same word.
     */
    private volatile String childRequest = "launch";
    private final AtomicBoolean closed = new AtomicBoolean();
    /** Every extra target handed to the platform as its own session. */
    private final List<ChildRelay> relays = new CopyOnWriteArrayList<>();
    /** How long a relay waits for the platform to dial its port. */
    static final int ACCEPT_TIMEOUT_MS = 30_000;
    /** How long the platform has to read a child session's last words before its socket goes. */
    private static final long READ_OUT_MILLIS = 10_000;
    /** How long a child's last words are read after the run is over, if its link does not end by itself. */
    private static final long LAST_WORDS_MILLIS = 1_500;
    /** How long a child's session that has ended is still answered. */
    private static final long LATE_ANSWERS_MILLIS = 3_000;

    private final Object toClientLock = new Object();
    private final Object toParentLock = new Object();
    private final Object toChildLock = new Object();
    private int toClientSeq;
    private int toParentSeq;
    private int toChildSeq;
    private final Map<Integer, Integer> parentPending = new ConcurrentHashMap<>();
    private final Map<Integer, Integer> childPending = new ConcurrentHashMap<>();
    /** Latest setBreakpoints arguments per source path, replayed to the child. */
    private final Map<String, JSONObject> breakpointsBySource = new ConcurrentHashMap<>();
    private volatile JSONObject exceptionBreakpoints;

    private DapProxy(Socket parentSocket, Socket proxySideClient,
            Socket actionSideClient, int adapterPort, Runnable onClosed) {
        this.parentSocket = parentSocket;
        this.proxySideClient = proxySideClient;
        this.actionSideClient = actionSideClient;
        this.adapterPort = adapterPort;
        this.onClosed = onClosed;
    }

    /**
     * Dials the adapter, builds the loopback socket pair whose action side
     * is handed to {@code DAPConfiguration}, and starts the pumps.
     */
    public static DapProxy start(int adapterPort, Runnable onClosed) throws IOException {
        Socket parent = dial(adapterPort);
        Socket proxySide = null;
        Socket actionSide = null;
        try (ServerSocket rendezvous = new ServerSocket(
                0, 1, InetAddress.getLoopbackAddress())) {
            actionSide = new Socket(InetAddress.getLoopbackAddress(),
                    rendezvous.getLocalPort());
            proxySide = rendezvous.accept();
        } catch (IOException ex) {
            parent.close();
            if (actionSide != null) {
                actionSide.close();
            }
            throw ex;
        }
        DapProxy proxy = new DapProxy(parent, proxySide, actionSide, adapterPort, onClosed);
        proxy.pump("nmox-dap-client", proxySide, proxy::onClientFrame);
        proxy.pump("nmox-dap-parent", parent, proxy::onParentFrame, proxy::onParentGone);
        return proxy;
    }

    /**
     * Visible for tests: true once the child dance has completed and client
     * requests route to the child. The flag flips just after the proxy writes
     * {@code configurationDone}, so a test that infers the splice from that
     * frame's arrival on the child can race ahead of it — await this instead.
     */
    boolean spliced() {
        return spliced;
    }

    /** Visible for tests: the loopback pair is fully reaped — the per-session
     *  FD leak ledger 55 M1 named. True only after the client closed its
     *  socket and the client pump swept up on clean EOF. */
    boolean clientPairClosed() {
        return proxySideClient.isClosed() && actionSideClient.isClosed();
    }

    /** Visible for tests: the extra targets opened as sessions of their own. */
    int childSessions() {
        return relays.size();
    }

    /** Stream pair for {@code DAPConfiguration.create} — the client side. */
    public InputStream clientInput() throws IOException {
        return actionSideClient.getInputStream();
    }

    public OutputStream clientOutput() throws IOException {
        return actionSideClient.getOutputStream();
    }

    // --- routing ---------------------------------------------------------

    private void onClientFrame(JSONObject frame) throws IOException {
        PlatformPaths.own(frame, windows);
        if (!"request".equals(frame.optString("type"))) {
            if ("response".equals(frame.optString("type"))
                    && "attachedChildSession".equals(frame.optString("command"))) {
                noteChildSessionAnswer(frame);
            } else {
                LOG.log(Level.FINE, "dropping non-request from client: {0}", frame.optString("type"));
            }
            return;
        }
        String command = frame.optString("command");
        int clientSeq = frame.optInt("seq");
        if ("launch".equals(command) || "attach".equals(command)) {
            startUnanswered = true;
        }
        switch (command) {
            case "disconnect", "terminate" -> {
                startUnanswered = false;
                // Both connections must hear it; the client gets one reply.
                // Gated on childSocket, NOT spliced: a disconnect can land
                // while the child dance is still running (spliced flips only
                // after the initialized/replay handshake), and a child that
                // exists but never hears disconnect keeps the debuggee
                // alive. Found by the Windows lane, where the runner's
                // scheduling lands the client's disconnect in that window.
                if (childSocket != null) {
                    send(Link.CHILD, frame, clientSeq);
                    send(Link.PARENT, frame, PROXY);
                } else {
                    send(Link.PARENT, frame, clientSeq);
                }
            }
            case "setBreakpoints" -> {
                cacheBreakpoints(frame);
                routeConfigRequest(frame, clientSeq);
            }
            case "setExceptionBreakpoints" -> {
                exceptionBreakpoints = frame.optJSONObject("arguments");
                routeConfigRequest(frame, clientSeq);
            }
            default -> {
                if (spliced && childSocket != null) {
                    send(Link.CHILD, frame, clientSeq);
                } else {
                    send(Link.PARENT, frame, clientSeq);
                }
            }
        }
    }

    /** Breakpoint-ish requests go wherever the client's reply comes from,
     *  plus a fire-and-forget copy so both sessions agree. */
    private void routeConfigRequest(JSONObject frame, int clientSeq) throws IOException {
        if (spliced && childSocket != null) {
            send(Link.CHILD, frame, clientSeq);
            send(Link.PARENT, frame, PROXY);
        } else {
            send(Link.PARENT, frame, clientSeq);
        }
    }

    private void onParentFrame(JSONObject frame) throws IOException {
        switch (frame.optString("type")) {
            case "response" -> {
                String command = frame.optString("command");
                if ("launch".equals(command) || "attach".equals(command)) {
                    startUnanswered = false;
                    if (!frame.optBoolean("success", true)) {
                        refused.accept(whyRefused(frame));
                    }
                }
                Integer origin = parentPending.remove(frame.optInt("request_seq"));
                if (origin != null && origin != PROXY) {
                    forwardToClient(frame, origin);
                }
            }
            case "event" -> {
                if ("terminated".equals(frame.optString("event"))) {
                    // the launcher's end is the session's: whatever the
                    // target's end was waiting for has been said
                    heldEnd.set(null);
                    endTold.set(true);
                    forwardToClient(frame, null);
                    endSession();
                } else {
                    forwardToClient(frame, null);
                }
            }
            case "request" -> onReverseRequest(Link.PARENT, frame);
            default -> LOG.log(Level.FINE, "unknown parent frame type");
        }
    }

    /** The adapter's own sentence for a launch it did not do; the platform's client drops it. */
    private static String whyRefused(JSONObject response) {
        JSONObject body = response.optJSONObject("body");
        JSONObject error = body == null ? null : body.optJSONObject("error");
        String said = error == null ? "" : error.optString("format");
        return said.isBlank() ? response.optString("message") : said;
    }

    /**
     * The launcher's link is gone. js-debug's server does not answer a launch
     * that failed: it prints why and hangs up (measured with 1.151.0 and a
     * browser that ended at once). So a link that goes with the launch still
     * open is a refusal, unless the client had asked for the end itself.
     */
    private void onParentGone() {
        if (startUnanswered && !sessionEnded.get()) {
            startUnanswered = false;
            refused.accept("");
        }
    }

    /** From the client's launch or attach to its answer; asking for the end takes it back. */
    private volatile boolean startUnanswered;

    /**
     * Hears why the adapter did not start, or attach to, what it was asked
     * to. Empty when it hung up without an answer: what it printed is then
     * all there is ({@link JsDebugServer#lastError}).
     */
    public void onRefused(java.util.function.Consumer<String> refused) {
        this.refused = refused;
    }

    private volatile java.util.function.Consumer<String> refused = why -> { };

    private void onChildFrame(JSONObject frame) throws IOException {
        switch (frame.optString("type")) {
            case "response" -> {
                Integer origin = childPending.remove(frame.optInt("request_seq"));
                if (origin == null) {
                    return;
                }
                if (origin == PROXY) {
                    onChildDanceResponse(frame);
                } else {
                    forwardToClient(frame, origin);
                }
            }
            case "event" -> {
                String event = frame.optString("event");
                if ("initialized".equals(event)) {
                    // the client already ran its configuration phase against
                    // the parent — replay its outcome, never the event
                    replayConfiguration();
                } else if ("terminated".equals(event)) {
                    holdEnd(frame);
                } else {
                    forwardToClient(frame, null);
                }
            }
            case "request" -> onReverseRequest(Link.CHILD, frame);
            default -> LOG.log(Level.FINE, "unknown child frame type");
        }
    }

    // --- the child dance --------------------------------------------------

    private void onReverseRequest(Link from, JSONObject frame) throws IOException {
        String command = frame.optString("command");
        if (!"startDebugging".equals(command)) {
            respond(from, frame, false, "unsupported by NMOX DAP proxy");
            LOG.log(Level.FINE, "declined reverse request {0}", command);
            return;
        }
        // parse BEFORE acking success: a malformed configuration used to be
        // acked first, so the parent believed a child launched that never
        // would (the getJSONObject throw landed in the pump's catch)
        JSONObject configuration;
        try {
            configuration = frame.getJSONObject("arguments")
                    .getJSONObject("configuration");
        } catch (org.json.JSONException ex) {
            respond(from, frame, false, "malformed startDebugging configuration");
            LOG.log(Level.INFO, "refused malformed startDebugging", ex);
            return;
        }
        if (childSocket != null) {
            // the program's OWN process is the flat session above; every
            // further target (a forked child, a worker) gets a session of
            // its own through the platform's child-session door
            respond(from, frame, true, null);
            spawnChildSession(configuration, requestKind(frame), f -> forwardToClient(f, null));
            return;
        }
        respond(from, frame, true, null);
        childConfiguration = configuration;
        childRequest = requestKind(frame);
        Socket child = dial(adapterPort);
        childSocket = child;
        pump("nmox-dap-child", child, this::onChildFrame);
        JSONObject init = new JSONObject()
                .put("type", "request").put("command", "initialize")
                .put("arguments", new JSONObject()
                        .put("clientID", "nmox").put("adapterID", "nmox-proxy")
                        .put("pathFormat", "path")
                        .put("linesStartAt1", true).put("columnsStartAt1", true)
                        .put("supportsRunInTerminalRequest", false));
        send(Link.CHILD, init, PROXY);
    }

    /** js-debug says whether the target wants {@code launch} or {@code attach}. */
    private static String requestKind(JSONObject startDebugging) {
        JSONObject args = startDebugging.optJSONObject("arguments");
        String kind = args == null ? "" : args.optString("request", "");
        return "attach".equals(kind) ? "attach" : "launch";
    }

    /**
     * Opens a relay for one extra target and asks the platform — on the
     * link {@code platformWriter} writes to — to open a session on it. The
     * request shape is the platform's own {@code attachedChildSession}
     * contract: the port as a STRING (it parses it) and a name for the
     * session tab.
     */
    private void spawnChildSession(JSONObject configuration, String request,
            FrameWriter platformWriter) throws IOException {
        ChildRelay relay = new ChildRelay(configuration, request);
        relays.add(relay);
        relay.start();
        platformWriter.write(new JSONObject()
                .put("type", "request").put("command", "attachedChildSession")
                .put("arguments", new JSONObject().put("config", new JSONObject()
                        .put("__jsDebugChildServer", String.valueOf(relay.port()))
                        .put("name", configuration.optString("name", "child")))));
        LOG.log(Level.FINE, "child session offered on port {0}", relay.port());
    }

    private static void noteChildSessionAnswer(JSONObject response) {
        if (!response.optBoolean("success")) {
            // the adapter was already told its target may start, so a
            // declined offer leaves that target waiting for a session that
            // never comes (the ledger 39 shape, for this one case); the relay
            // closes itself when nobody dials — say why, where a person looks
            LOG.log(Level.WARNING, "the platform declined a child debug session ({0}); "
                    + "that child process or worker will stay paused until the run is finished",
                    response.optString("message", "no reason given"));
        }
    }

    private interface FrameWriter {
        void write(JSONObject frame) throws IOException;
    }

    /**
     * One extra target as the platform's own session. The platform dials
     * {@link #port()} (once), we dial the adapter, and the two are pumped
     * against each other with three translations: the platform's bare
     * {@code attach} becomes the {@code launch}/{@code attach} carrying the
     * target's configuration (its {@code __pendingTargetId} is what the
     * adapter matches); the platform's answer to our
     * {@code attachedChildSession} is ours and never reaches the adapter;
     * and a {@code startDebugging} the adapter raises on THIS link spawns
     * another relay, offered on this link's platform session.
     *
     * <p>The platform ends a session on the word {@code terminated} and on
     * nothing else: a closed stream leaves it standing, its actions still lit
     * (3.24.18; read in its {@code DAPDebugger}, and seen on Linux one run in
     * four). So whatever ends a relay, that word is written first, once.
     */
    private final class ChildRelay {
        private final ServerSocket server;
        private final JSONObject configuration;
        private final String request;
        private final Object toPlatformLock = new Object();
        private final Object toAdapterLock = new Object();
        /** Our own reverse requests and answers on the adapter link — far
         *  above any seq the adapter or the platform will reach. */
        private int injected = 1_000_000;
        /** The seq of the platform's bare attach, so its answer comes back
         *  under the command the platform sent, not the one the adapter saw. */
        private volatile int attachSeq = Integer.MIN_VALUE;
        private volatile Socket platform;
        private volatile Socket adapter;
        /** What the platform asked and has no answer to: the seq and the command. */
        private final java.util.Map<Integer, String> pending = new java.util.concurrent.ConcurrentHashMap<>();
        /** {@link #sayTheEnd} has begun: whoever asks from now on is answered by us. */
        private final AtomicBoolean finished = new AtomicBoolean();
        /** The adapter's link was read to its end, and the platform told. */
        private final java.util.concurrent.CountDownLatch heard = new java.util.concurrent.CountDownLatch(1);
        /** The run is over, whether or not the platform has dialed yet. */
        private volatile boolean over;
        /** The platform was told the end; guarded by {@link #toPlatformLock}. */
        private boolean endSaid;

        ChildRelay(JSONObject configuration, String request) throws IOException {
            this.configuration = configuration;
            this.request = request;
            this.server = new ServerSocket(0, 1, InetAddress.getLoopbackAddress());
            this.server.setSoTimeout(ACCEPT_TIMEOUT_MS);
        }

        int port() {
            return server.getLocalPort();
        }

        void start() {
            Threads.daemon(this::accept, "nmox-dap-child-server").start();
        }

        private void accept() {
            Socket p;
            try {
                p = server.accept();
            } catch (IOException ex) {
                if (over) {
                    return; // the run ended first, and end() closed the port
                }
                LOG.log(Level.WARNING, "the platform never dialed the child debug session offered on port "
                        + port() + " within " + ACCEPT_TIMEOUT_MS / 1000 + " s; the target \""
                        + configuration.optString("name", "child")
                        + "\" will stay paused until the run is finished", ex);
                return;
            } finally {
                closeServer();   // one-shot: the port exists for one session
            }
            Socket a = null;
            try {
                a = dial(adapterPort);
            } catch (IOException ex) {
                LOG.log(over ? Level.FINE : Level.INFO, "could not reach the adapter for a child session", ex);
            }
            platform = p;
            adapter = a;
            if (a == null || over) { // the run ended between the two dials
                closeQuietly(a);
                sayTheEnd();
                pumpPlatform();
                return;
            }
            pumpPlatform();
            pumpFrames("nmox-dap-child-adapter", a, this::onAdapterFrame, () -> {
                sayTheEnd();
                heard.countDown();
            });
        }

        private void pumpPlatform() {
            pumpFrames("nmox-dap-child-platform", platform, this::onPlatformFrame, () -> {
                closeQuietly(adapter);
                closeQuietly(platform);
            });
        }

        /**
         * The run is over. The adapter is about to be stopped, so its link
         * ends by itself behind the target's last words, and the pump that
         * reads them says the end. Nobody waits for that here: a session that
         * does not read would keep the adapter alive (the 3.24.18 review).
         * One that still has not read after a while loses its link.
         */
        void end() {
            over = true;
            closeServer();
            Socket a = adapter;
            if (a == null) {
                return; // nobody dialed yet, and accept() looks at over when somebody has
            }
            Threads.startDaemon(() -> {
                try {
                    if (!heard.await(LAST_WORDS_MILLIS, java.util.concurrent.TimeUnit.MILLISECONDS)) {
                        closeQuietly(a);
                        if (heard.await(READ_OUT_MILLIS, java.util.concurrent.TimeUnit.MILLISECONDS)) {
                            return;
                        }
                        closeQuietly(platform);
                    }
                } catch (InterruptedException ex) {
                    Thread.currentThread().interrupt();
                    closeQuietly(a);
                    closeQuietly(platform);
                }
            }, "nmox-dap-child-end");
        }

        /**
         * The last word, after an answer to everything the platform still
         * waits for: it greets a session on the thread that reads the main
         * one, so a greeting left open kept the main session from hearing its
         * own end. For a moment more its requests are answered too, then the
         * stream ends, and later the socket is closed if the platform has not
         * closed its own.
         */
        private void sayTheEnd() {
            Socket p = platform;
            if (!finished.compareAndSet(false, true)) {
                return;
            }
            Threads.startDaemon(() -> {
                try {
                    Thread.sleep(LATE_ANSWERS_MILLIS);
                    p.shutdownOutput();
                    Thread.sleep(READ_OUT_MILLIS - LATE_ANSWERS_MILLIS);
                } catch (InterruptedException ex) {
                    Thread.currentThread().interrupt();
                } catch (IOException ex) {
                    LOG.log(Level.FINE, "a child session's link was closed already", ex);
                }
                closeQuietly(p);
            }, "nmox-dap-child-read-out");
            try {
                for (Integer seq : pending.keySet()) {
                    answerEnded(seq);
                }
                writeInjected(new JSONObject().put("type", "event").put("event", "terminated"));
            } catch (IOException ex) {
                LOG.log(Level.FINE, "the end did not reach a child session", ex);
            }
        }

        /** Answers one of the platform's requests, unless somebody has. */
        private void answerEnded(Integer seq) throws IOException {
            String command = pending.remove(seq);
            if (command != null) {
                writeInjected(new JSONObject().put("type", "response").put("command", command)
                        .put("request_seq", seq.intValue()).put("success", false).put("message", "the program has ended"));
            }
        }

        private void onPlatformFrame(JSONObject frame) throws IOException {
            PlatformPaths.own(frame, windows);
            String type = frame.optString("type");
            if ("response".equals(type)
                    && "attachedChildSession".equals(frame.optString("command"))) {
                noteChildSessionAnswer(frame);
                return;
            }
            if ("request".equals(type)) {
                Integer seq = frame.optInt("seq");
                pending.put(seq, frame.optString("command"));
                if (finished.get()) {
                    answerEnded(seq);
                    return;
                }
            }
            if ("request".equals(type) && "attach".equals(frame.optString("command"))) {
                attachSeq = frame.optInt("seq", Integer.MIN_VALUE);
                JSONObject copy = new JSONObject(frame.toString());
                copy.put("command", request);
                copy.put("arguments", new JSONObject(configuration.toString()));
                writeAdapter(copy);
                return;
            }
            writeAdapter(frame);
        }

        private void onAdapterFrame(JSONObject frame) throws IOException {
            if (!"request".equals(frame.optString("type"))) {
                if ("response".equals(frame.optString("type"))) {
                    pending.remove(frame.optInt("request_seq"));
                }
                // attachSeq is MIN_VALUE until the platform's attach arrives,
                // and optInt answers MIN_VALUE for a response missing its
                // request_seq — never let those two sentinels match
                if ("response".equals(frame.optString("type"))
                        && attachSeq != Integer.MIN_VALUE
                        && frame.optInt("request_seq", Integer.MIN_VALUE) == attachSeq) {
                    JSONObject copy = new JSONObject(frame.toString());
                    copy.put("command", "attach");
                    writePlatform(copy);
                    return;
                }
                writePlatform(frame);
                return;
            }
            String command = frame.optString("command");
            if (!"startDebugging".equals(command)) {
                answerAdapter(frame, false, "unsupported by NMOX DAP proxy");
                return;
            }
            JSONObject configuration;
            try {
                configuration = frame.getJSONObject("arguments").getJSONObject("configuration");
            } catch (org.json.JSONException ex) {
                answerAdapter(frame, false, "malformed startDebugging configuration");
                return;
            }
            answerAdapter(frame, true, null);
            spawnChildSession(configuration, requestKind(frame), this::writeInjected);
        }

        private void answerAdapter(JSONObject request, boolean success, String message)
                throws IOException {
            JSONObject response = new JSONObject()
                    .put("type", "response")
                    .put("command", request.optString("command"))
                    .put("request_seq", request.optInt("seq"))
                    .put("success", success);
            if (message != null) {
                response.put("message", message);
            }
            synchronized (toAdapterLock) {
                response.put("seq", injected++);
                DapFrames.write(adapter.getOutputStream(), response.toString());
            }
        }

        private void writeInjected(JSONObject frame) throws IOException {
            synchronized (toPlatformLock) {
                frame.put("seq", injected++);
                writePlatform(frame);
            }
        }

        private void writePlatform(JSONObject frame) throws IOException {
            synchronized (toPlatformLock) {
                if ("terminated".equals(frame.optString("event"))) {
                    if (endSaid) {
                        return;
                    }
                    endSaid = true;
                }
                DapFrames.write(platform.getOutputStream(), frame.toString());
            }
        }

        private void writeAdapter(JSONObject frame) {
            Socket a = adapter;
            if (a == null) {
                return; // it was never reached, and the platform has been told the end
            }
            synchronized (toAdapterLock) {
                try {
                    DapFrames.write(a.getOutputStream(), frame.toString());
                } catch (IOException ex) {
                    // its link is gone, which the pump that reads it hears as well: that one
                    // answers what is open and says the end, on a link this must not close
                    LOG.log(Level.FINE, "the adapter's link to a child session is gone", ex);
                }
            }
        }

        void close() {
            closeServer();
            closeQuietly(adapter);
            closeQuietly(platform);
        }

        private void closeServer() {
            try {
                server.close();
            } catch (IOException ignored) {
                // teardown is best-effort by design
            }
        }
    }

    private void onChildDanceResponse(JSONObject response) throws IOException {
        if ("initialize".equals(response.optString("command"))) {
            JSONObject launch = new JSONObject()
                    .put("type", "request").put("command", childRequest)
                    .put("arguments", childConfiguration);
            send(Link.CHILD, launch, PROXY);
        }
        // launch/setBreakpoints/configurationDone acks need no action
    }

    private void replayConfiguration() throws IOException {
        for (JSONObject args : breakpointsBySource.values()) {
            send(Link.CHILD, new JSONObject()
                    .put("type", "request").put("command", "setBreakpoints")
                    .put("arguments", args), PROXY);
        }
        if (exceptionBreakpoints != null) {
            send(Link.CHILD, new JSONObject()
                    .put("type", "request").put("command", "setExceptionBreakpoints")
                    .put("arguments", exceptionBreakpoints), PROXY);
        }
        send(Link.CHILD, new JSONObject()
                .put("type", "request").put("command", "configurationDone")
                .put("arguments", new JSONObject()), PROXY);
        spliced = true;
    }

    private void cacheBreakpoints(JSONObject frame) {
        JSONObject args = frame.optJSONObject("arguments");
        if (args == null) {
            return;
        }
        JSONObject source = args.optJSONObject("source");
        String path = source != null ? source.optString("path", "") : "";
        if (!path.isEmpty()) {
            breakpointsBySource.put(path, args);
        }
    }

    // --- plumbing ----------------------------------------------------------

    private enum Link { CLIENT, PARENT, CHILD }

    private void send(Link link, JSONObject frame, int origin) throws IOException {
        JSONObject copy = new JSONObject(frame.toString());
        switch (link) {
            case PARENT -> {
                synchronized (toParentLock) {
                    int seq = ++toParentSeq;
                    copy.put("seq", seq);
                    if ("request".equals(copy.optString("type"))) {
                        parentPending.put(seq, origin);
                    }
                    DapFrames.write(parentSocket.getOutputStream(), copy.toString());
                }
            }
            case CHILD -> {
                synchronized (toChildLock) {
                    int seq = ++toChildSeq;
                    copy.put("seq", seq);
                    if ("request".equals(copy.optString("type"))) {
                        childPending.put(seq, origin);
                    }
                    DapFrames.write(childSocket.getOutputStream(), copy.toString());
                }
            }
            case CLIENT -> throw new IllegalArgumentException("use forwardToClient");
        }
    }

    /** originalClientSeq restores request_seq for responses; null for events. */
    private void forwardToClient(JSONObject frame, Integer originalClientSeq) throws IOException {
        JSONObject copy = new JSONObject(frame.toString());
        synchronized (toClientLock) {
            copy.put("seq", ++toClientSeq);
            if (originalClientSeq != null) {
                copy.put("request_seq", (int) originalClientSeq);
            }
            DapFrames.write(proxySideClient.getOutputStream(), copy.toString());
        }
    }

    private void respond(Link link, JSONObject request, boolean success, String message)
            throws IOException {
        JSONObject response = new JSONObject()
                .put("type", "response")
                .put("command", request.optString("command"))
                .put("request_seq", request.optInt("seq"))
                .put("success", success);
        if (message != null) {
            response.put("message", message);
        }
        send(link, response, PROXY);
    }

    private void pump(String name, Socket socket, FrameHandler handler) {
        pump(name, socket, handler, () -> { });
    }

    private void pump(String name, Socket socket, FrameHandler handler, Runnable beforeTheEnd) {
        boolean[] peerClosed = new boolean[1];
        pumpFrames(name, socket, handler, () -> {
            beforeTheEnd.run();
            // a dropped link ends the session; it must not slam the
            // client's socket shut on top of frames it hasn't read
            endSession();
            // ...but once the CLIENT's own socket has hit clean EOF, the
            // client is gone and has read everything it ever will — the
            // loopback pair can be reaped. Nothing else ever closes it in
            // production (close() is the owner's call and no owner holds
            // the proxy), so this is where the per-session FD pair used
            // to leak.
            if (socket == proxySideClient && peerClosed[0]) {
                closeQuietly(proxySideClient);
                closeQuietly(actionSideClient);
            }
        }, peerClosed);
    }

    private void pumpFrames(String name, Socket socket, FrameHandler handler, Runnable onEnd) {
        pumpFrames(name, socket, handler, onEnd, new boolean[1]);
    }

    /** Reads frames until EOF or error; {@code peerClosed[0]} is true on a
     *  clean EOF at a frame boundary when {@code onEnd} runs. */
    private void pumpFrames(String name, Socket socket, FrameHandler handler,
            Runnable onEnd, boolean[] peerClosed) {
        Thread t = Threads.daemon(() -> {
            try {
                InputStream in = socket.getInputStream();
                String json;
                while ((json = DapFrames.read(in)) != null) {
                    try {
                        handler.handle(new JSONObject(json));
                    } catch (RuntimeException ex) {
                        // one bad frame must not kill the session
                        LOG.log(Level.INFO, "DAP frame handling failed", ex);
                    }
                }
                peerClosed[0] = true;   // clean EOF: the far side closed its socket
            } catch (IOException ex) {
                LOG.log(Level.FINE, name + " pump ended", ex);
            } finally {
                onEnd.run();
            }
        }, name);
        t.start();
    }

    private interface FrameHandler {
        void handle(JSONObject frame) throws IOException;
    }

    private static Socket dial(int port) throws IOException {
        Socket s = new Socket();
        s.connect(new InetSocketAddress(InetAddress.getLoopbackAddress(), port), 5_000);
        return s;
    }

    /**
     * The session is over — `terminated` arrived, or a link dropped. The
     * client must still be able to read what we already wrote to it: closing
     * its socket here discards bytes sitting unread in the receive buffer,
     * and the last thing written is precisely the `terminated` event. (macOS
     * usually lost that race harmlessly because the reader thread had already
     * drained; Linux loses it every time.) So half-close: the FIN queues
     * *behind* the buffered frames, the client drains them, reads EOF, and
     * ends the session on its own terms. The socket pair belongs to whoever
     * took clientInput()/clientOutput() — {@link #close()} is theirs to call.
     */
    private void endSession() {
        if (!sessionEnded.compareAndSet(false, true)) {
            return;
        }
        JSONObject held = heldEnd.getAndSet(null);
        if (endTold.compareAndSet(false, true)) {
            // the launcher never said its own: the client still hears the end,
            // in the target's words when it had some. An adapter that hangs up
            // without a word is said here too: its links close in no order, and
            // the reply to a `disconnect` can be left unread on the second
            // (the macOS lane, Node 24.24, 2026-12-24)
            try {
                forwardToClient(held != null ? held : new JSONObject()
                        .put("type", "event").put("event", "terminated"), null);
            } catch (IOException ex) {
                LOG.log(Level.FINE, "the held end did not reach the client", ex);
            }
        }
        try {
            proxySideClient.shutdownOutput();
        } catch (IOException ex) {
            LOG.log(Level.FINE, "client half-close failed", ex);
        }
        closeQuietly(childSocket);
        closeQuietly(parentSocket);
        relays.forEach(ChildRelay::end);
        stopAdapter();
    }

    /**
     * The target says it has ended. Its end is HELD, not delivered: the
     * launcher may still be speaking.
     *
     * <p>js-debug speaks on two sockets. The launcher (the parent link)
     * reports what the program printed and, last of all, its own
     * {@code terminated}; the target (this link) reports its threads and
     * its end. Two sockets have no order between them. For a program that
     * prints and exits, the target's {@code terminated} can be read before
     * the launcher's {@code output}, and ending the session on it closed the
     * parent link with the program's words unread: Debug File on a short
     * script showed its command line and nothing else, some of the time.
     * The macOS runner did it twice running on Node 24 (3.5.2), which is
     * how a race that had been there since the child session was spliced
     * came to be read.
     *
     * <p>So the session ends when the LAUNCHER says so, and the client
     * hears one {@code terminated}, after everything else. A launcher that
     * says nothing more is waited for {@link #END_GRACE_MILLIS}; a launcher
     * whose link drops releases the held end at once ({@link #endSession}).
     * The client is told nothing in the meantime, because a client that has
     * heard {@code terminated} stops listening.
     */
    private void holdEnd(JSONObject terminated) {
        if (sessionEnded.get() || !heldEnd.compareAndSet(null, terminated)) {
            return;
        }
        long grace = endGraceMillis;
        Threads.startDaemon(() -> {
            try {
                Thread.sleep(grace);
            } catch (InterruptedException ex) {
                Thread.currentThread().interrupt();
            }
            endSession();
        }, "nmox-dap-end-grace");
    }

    /** How long a target's end waits for the launcher's: its output is a socket away, not a second. */
    static final long END_GRACE_MILLIS = 1_500;

    /** Test seam: how long a target's end waits for the launcher's. */
    void endGraceMillisForTest(long millis) {
        endGraceMillis = millis;
    }

    private volatile long endGraceMillis = END_GRACE_MILLIS;

    /** Test seam: speaks as it does on Windows. */
    void windowsForTest() {
        windows = true;
    }

    private volatile boolean windows = org.openide.util.BaseUtilities.isWindows();

    /** Whether the client has been told, by anyone, that the session ended. */
    private final AtomicBoolean endTold = new AtomicBoolean();

    /** A target's {@code terminated}, held until the launcher's or the grace. */
    private final java.util.concurrent.atomic.AtomicReference<JSONObject> heldEnd =
            new java.util.concurrent.atomic.AtomicReference<>();

    /** Idempotent; closes every socket and fires onClosed exactly once. */
    public void close() {
        if (!closed.compareAndSet(false, true)) {
            return;
        }
        sessionEnded.set(true);
        closeQuietly(childSocket);
        closeQuietly(parentSocket);
        closeQuietly(proxySideClient);
        closeQuietly(actionSideClient);
        relays.forEach(ChildRelay::close);
        stopAdapter();
    }

    /** onClosed stops the adapter; it must fire exactly once across both paths. */
    private void stopAdapter() {
        if (adapterStopped.compareAndSet(false, true) && onClosed != null) {
            onClosed.run();
        }
    }

    private static void closeQuietly(Socket s) {
        if (s != null) {
            try {
                s.close();
            } catch (IOException ignored) {
                // teardown is best-effort by design
            }
        }
    }
}
