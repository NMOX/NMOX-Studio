package org.nmox.studio.rack.mcp;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.logging.Level;
import java.util.logging.Logger;
import java.util.concurrent.atomic.AtomicInteger;
import org.json.JSONObject;
import org.nmox.studio.core.util.Containment;
import org.nmox.studio.core.util.Threads;

/**
 * Resource subscriptions and the SSE streams that carry them (v2.84.0):
 * an agent that subscribed to {@code nmox://runs} learns a run started
 * without polling; the same streams carry log messages. The push is
 * READ-ONLY by nature — a {@code notifications/resources/updated} frame
 * names a URI and nothing more; the agent re-reads.
 *
 * <p>Every stream has its OWN writer daemon (the shift review's find):
 * a socket write blocks when the client stops reading, and one writer
 * for all streams meant one stuck agent stalled every other agent's
 * pushes — and the keepalive that would have noticed it. Now a stuck
 * stream stalls only itself: its pending count climbs to the cap, its
 * overflow is counted, the others keep flowing. A stream that fails is
 * dropped, never retried; a keepalive comment rides every stream on a
 * schedule so a client that vanished without closing is noticed in
 * a quiet IDE too — the cap must never count ghosts.
 */
final class McpSubscriptions {

    /** The spec's log levels, least to most severe (logging/setLevel, v2.84.0). */
    static final List<String> LEVELS = List.of("debug", "info", "notice", "warning",
            "error", "critical", "alert", "emergency");
    /** Nothing floods unless asked: lifecycle lines only until a client lowers the level. */
    static final String DEFAULT_LEVEL = "info";
    /** Frames queued for one stream but not yet written; past this a log line is counted, not queued. */
    static final int MAX_PENDING = 1_000;

    /** Outline subscriptions that follow a file on disk: at most this many, polled on a schedule. */
    static final int MAX_FILE_WATCHES = 32;
    static final long FILE_POLL_MILLIS = 2_000;

    /** One watched file: its path and the stamp last seen. */
    private static final class Watched {
        final java.nio.file.Path path;
        volatile long mtime;
        volatile long size;

        Watched(java.nio.file.Path path, long mtime, long size) {
            this.path = path;
            this.mtime = mtime;
            this.size = size;
        }
    }

    /** The SSE comment a client's parser ignores and a dead socket refuses. */
    static final String KEEPALIVE = ": keepalive\n\n";
    static final long KEEPALIVE_MILLIS = 15_000;

    /** One attached GET stream: its socket, its close hook, its own writer and backlog. */
    private final class Sink {
        final OutputStream out;
        final Runnable onClose;
        final ExecutorService writer = Executors.newSingleThreadExecutor(
                r -> Threads.daemon(r, "nmox-agent-port-sse"));
        final AtomicInteger pending = new AtomicInteger();
        final AtomicInteger dropped = new AtomicInteger();

        Sink(OutputStream out, Runnable onClose) {
            this.out = out;
            this.onClose = onClose;
        }

        /**
         * Queues one write behind the same backlog accounting for EVERY
         * frame kind (v2.85.0 review: resource updates and keepalives
         * used to bypass it, so a client whose socket blocked while it
         * received only those never read as stuck and its queue grew one
         * task per event without a cap). A frame past {@link #MAX_PENDING}
         * is counted and announced as ONE line when the stream moves
         * again. A sink whose writer is already shut down (dropped under
         * a snapshot iteration) is left alone.
         */
        void submit(byte[] frames) {
            if (pending.get() >= MAX_PENDING) {
                dropped.incrementAndGet();
                return;
            }
            pending.incrementAndGet();
            try {
                writer.execute(() -> {
                    try {
                        int lost = dropped.getAndSet(0);
                        if (lost > 0) {
                            out.write(logFrame("warning", "agent-port",
                                    lost + " frames dropped — the stream fell behind").getBytes(StandardCharsets.UTF_8));
                        }
                        out.write(frames);
                        out.flush();
                    } catch (IOException gone) {
                        drop(this);
                    } finally {
                        pending.decrementAndGet();
                    }
                });
            } catch (java.util.concurrent.RejectedExecutionException alreadyDropped) {
                // this sink was dropped between the sinks snapshot and the
                // submit — it is already closed; the frame dies with it.
                // The only guard: a flag check before execute would leave
                // the same window open, so the catch IS the mechanism
                pending.decrementAndGet();
            }
        }
    }

    private final Set<String> subscribed = ConcurrentHashMap.newKeySet();
    private final List<Sink> sinks = new CopyOnWriteArrayList<>();
    /** Stream slots claimed: reserved-but-not-yet-attached plus attached. */
    private final java.util.concurrent.atomic.AtomicInteger taken =
            new java.util.concurrent.atomic.AtomicInteger();
    private final long keepaliveMillis;
    private final long filePollMillis;
    private final java.util.Map<String, Watched> watched = new ConcurrentHashMap<>();
    private volatile java.util.concurrent.ScheduledExecutorService filePoll;
    private volatile int level = LEVELS.indexOf(DEFAULT_LEVEL);
    private volatile java.util.concurrent.ScheduledExecutorService keepalive;
    private volatile boolean closed;

    McpSubscriptions() {
        this(KEEPALIVE_MILLIS, FILE_POLL_MILLIS);
    }

    /** Test seam: a short keepalive period. */
    McpSubscriptions(long keepaliveMillis) {
        this(keepaliveMillis, FILE_POLL_MILLIS);
    }

    /** Test seam: short keepalive and file-poll periods. */
    McpSubscriptions(long keepaliveMillis, long filePollMillis) {
        this.keepaliveMillis = keepaliveMillis;
        this.filePollMillis = filePollMillis;
    }

    void subscribe(String uri) {
        subscribed.add(uri);
    }

    void unsubscribe(String uri) {
        subscribed.remove(uri);
        watched.remove(uri);
    }

    /**
     * Subscribes an outline instance ({@code nmox://outline/{file}}) that
     * FOLLOWS its file on disk (v2.84.0): the file must be a regular file
     * inside {@code root} (a path that escapes is refused, never read);
     * at most {@link #MAX_FILE_WATCHES}. Returns null on success, else
     * the refusal — "not found" shapes for the protocol's -32002, the
     * cap for its -32602.
     *
     * <p>The containment half is {@link Containment}'s (ledger 111, swept
     * here by 117). This site spelled the rule correctly for itself —
     * real paths on both sides, so a symlink inside the project pointing
     * out was already refused — but correctly is not the same as once,
     * and one home is what keeps the next reader from having to check.
     * The guard's answer is the CANONICAL path, which is the one watched
     * below: the check and the stat name the same file.
     *
     * <p>Two policies arrive with it. An ABSOLUTE {@code file} used to be
     * honored by {@code Path.resolve} and then refused for lying outside;
     * it is joined under the root now, so it is refused a step later by
     * the existence test unless the project really holds that path — the
     * platform's own {@code File(File, String)} rule, and the same answer
     * either way. And the guard refuses the root itself, which this
     * surface refused one line later anyway: a directory is not a file.
     */
    String subscribeFile(String uri, java.io.File root, String file) {
        if (root == null || file == null || file.isBlank()) {
            return "not found: no aimed project";
        }
        java.nio.file.Path target = Containment.resolvePath(root, file);
        // EXISTENCE is asked HERE, not inherited: the guard deliberately
        // answers for a leaf that does not exist yet, because the write
        // paths need that. A subscription is the opposite question — there
        // must be something to watch — so this surface keeps its own test
        // rather than leaning on which helper happens to throw.
        if (target == null || !java.nio.file.Files.isRegularFile(target)) {
            return "not found: " + file;
        }
        if (!watched.containsKey(uri) && watched.size() >= MAX_FILE_WATCHES) {
            return "capped: at most " + MAX_FILE_WATCHES + " file subscriptions";
        }
        try {
            watched.put(uri, new Watched(target,
                    java.nio.file.Files.getLastModifiedTime(target).toMillis(), java.nio.file.Files.size(target)));
        } catch (IOException gone) {
            return "not found: " + file;
        }
        subscribed.add(uri);
        if (filePoll == null) {
            synchronized (this) {
                if (filePoll == null && !closed) {
                    java.util.concurrent.ScheduledExecutorService f = Executors.newSingleThreadScheduledExecutor(
                            r -> Threads.daemon(r, "nmox-agent-port-files"));
                    f.scheduleAtFixedRate(this::pollFiles, filePollMillis, filePollMillis, TimeUnit.MILLISECONDS);
                    filePoll = f;
                }
            }
        }
        return null;
    }

    int watchedFiles() {
        return watched.size();
    }

    /** One poll: a file whose stamp moved (or that vanished) announces its URI; a vanished file announces once and is dropped. */
    void pollFiles() {
        for (java.util.Map.Entry<String, Watched> e : watched.entrySet()) {
            Watched w = e.getValue();
            try {
                long m = java.nio.file.Files.getLastModifiedTime(w.path).toMillis();
                long s = java.nio.file.Files.size(w.path);
                if (m != w.mtime || s != w.size) {
                    w.mtime = m;
                    w.size = s;
                    updated(e.getKey());
                }
            } catch (IOException vanished) {
                watched.remove(e.getKey());
                updated(e.getKey());
                subscribed.remove(e.getKey());
            }
        }
    }

    boolean isSubscribed(String uri) {
        return subscribed.contains(uri);
    }

    Set<String> subscribed() {
        return Set.copyOf(subscribed);
    }

    /** logging/setLevel: false for a level the spec does not name. */
    boolean setLevel(String name) {
        int i = LEVELS.indexOf(name);
        if (i < 0) {
            return false;
        }
        level = i;
        return true;
    }

    String level() {
        return LEVELS.get(level);
    }

    /** The SSE frame for an updated resource — the whole of what a client learns. */
    static String frame(String uri) {
        JSONObject msg = new JSONObject()
                .put("jsonrpc", "2.0")
                .put("method", "notifications/resources/updated")
                .put("params", new JSONObject().put("uri", uri));
        return "event: message\ndata: " + msg + "\n\n";
    }

    /** The SSE frame for one log message: level, logger, the line as data. */
    static String logFrame(String level, String logger, String data) {
        JSONObject msg = new JSONObject()
                .put("jsonrpc", "2.0")
                .put("method", "notifications/message")
                .put("params", new JSONObject().put("level", level).put("logger", logger).put("data", data));
        return "event: message\ndata: " + msg + "\n\n";
    }

    /** Attaches a client stream; {@code onClose} runs once when it is dropped. After {@link #close()} a stream is refused at once — the port is stopping and nothing would ever keep it alive. */
    void attach(OutputStream out, Runnable onClose) {
        if (closed) {
            try {
                out.close();
            } catch (IOException ignored) {
                // already gone
            }
            onClose.run();
            return;
        }
        sinks.add(new Sink(out, onClose));
        // PAST THIS LINE ATTACH MUST NOT THROW (v2.114.0, the v2.109.0 arc
        // review). The sink is in the list now, so its onClose belongs to
        // the drop that will remove it — and AgentPort's caller releases the
        // stream slot in its own catch. If a throw escaped here, BOTH would
        // run for one reservation, and a counter walked below the number of
        // live streams stops being a cap. The keepalive is a convenience:
        // it drops ghosts early, and without it a ghost is still found on
        // the next real write, so a stream that works is never thrown away
        // because its timer would not start.
        if (keepalive == null) {
            synchronized (this) {
                if (keepalive == null && !closed) {
                    try {
                        // schedule on the LOCAL, publish after (SpotBugs
                        // DC_PARTIALLY_CONSTRUCTED: a field read between the
                        // assignment and the schedule would see an idle executor)
                        java.util.concurrent.ScheduledExecutorService k = Executors.newSingleThreadScheduledExecutor(
                                r -> Threads.daemon(r, "nmox-agent-port-keepalive"));
                        k.scheduleAtFixedRate(this::keepalive, keepaliveMillis, keepaliveMillis, TimeUnit.MILLISECONDS);
                        keepalive = k;
                    } catch (RuntimeException e) {
                        // refusals speak: the stream stays, the ghost sweep
                        // is the next write instead of a timer
                        Logger.getLogger(McpSubscriptions.class.getName()).log(Level.INFO,
                                "agent port: no keepalive timer; ghost streams drop on the next write", e);
                    }
                }
            }
        }
    }

    int attachedCount() {
        return sinks.size();
    }

    /**
     * Takes one of {@code max} stream slots, or refuses because they are all
     * taken (v2.109.0).
     *
     * <p>The cap has to be decided and CLAIMED in one step. Reading
     * {@link #attachedCount()} and attaching afterwards leaves a window
     * between the two in which a second GET reads the same room and takes it
     * as well, so the port can end up carrying more streams than the cap
     * exists to allow — and each one owns a writer thread. Reserving first
     * also means the slot is counted BEFORE the client is told 200, which is
     * the order an observer needs to see.
     */
    boolean reserve(int max) {
        while (true) {
            int now = taken.get();
            if (now >= max) {
                return false;
            }
            if (taken.compareAndSet(now, now + 1)) {
                return true;
            }
        }
    }

    /** Gives a slot back: the stream is gone, or never attached at all. */
    void release() {
        taken.decrementAndGet();
    }

    /** Slots taken right now — reservations included, so it leads the attach. */
    int slotsTaken() {
        return taken.get();
    }

    /**
     * Announces that {@code uris} changed: every attached client gets a
     * frame for each URI it subscribed to. Returns at once — each
     * stream's writer does the work.
     */
    void updated(String... uris) {
        StringBuilder frames = new StringBuilder();
        for (String u : uris) {
            if (subscribed.contains(u)) {
                frames.append(frame(u));
            }
        }
        if (frames.length() == 0 || sinks.isEmpty()) {
            return;
        }
        byte[] bytes = frames.toString().getBytes(StandardCharsets.UTF_8);
        for (Sink s : sinks) {
            s.submit(bytes);
        }
    }

    /**
     * A log line for every attached stream, if {@code level} reaches the
     * set one. Bounded per stream the honest way: a build printing
     * faster than a client reads never grows that stream's backlog past
     * {@link #MAX_PENDING} — the overflow is counted and announced as
     * ONE line when the stream moves again, never silently lost. A line
     * is pending until it is WRITTEN, so a client that stops reading
     * holds its count at the cap.
     */
    void log(String level, String logger, String data) {
        if (!wants(level)) {
            return;
        }
        byte[] line = logFrame(level, logger, data).getBytes(StandardCharsets.UTF_8);
        for (Sink s : sinks) {
            s.submit(line);
        }
    }

    /** Whether a line of this level would reach anybody: what it costs to make one is spent only then. */
    boolean wants(String level) {
        int i = LEVELS.indexOf(level);
        return i >= 0 && i >= this.level && !sinks.isEmpty();
    }

    /** One keepalive pass: a comment to every stream that is not already known stuck; the dead are dropped. */
    void keepalive() {
        if (closed) {
            return;
        }
        byte[] bytes = KEEPALIVE.getBytes(StandardCharsets.UTF_8);
        for (Sink s : sinks) {
            if (s.pending.get() < MAX_PENDING) {
                s.submit(bytes);
            }
        }
    }

    /** Test barrier: every queued write on every stream has run. */
    void awaitIdle() throws InterruptedException {
        for (Sink s : sinks) {
            await(s);
        }
    }

    /**
     * Test barrier for ONE stream: every frame queued for {@code out} has
     * been written. A test that deliberately wedges one client cannot use
     * {@link #awaitIdle()} — it would wait on the wedged writer and time
     * out — so it rendezvous with the stream it asserts on instead of
     * racing a deadline against a frame the cap may legitimately drop.
     * A stream already dropped has nothing left to wait for.
     */
    void awaitIdle(OutputStream out) throws InterruptedException {
        for (Sink s : sinks) {
            if (s.out == out) {
                await(s);
                return;
            }
        }
    }

    private void await(Sink s) throws InterruptedException {
        try {
            s.writer.submit(() -> { }).get(5, TimeUnit.SECONDS);
        } catch (java.util.concurrent.RejectedExecutionException dropped) {
            // dropped meanwhile: nothing left to wait for
        } catch (java.util.concurrent.ExecutionException | java.util.concurrent.TimeoutException e) {
            throw new IllegalStateException(e);
        }
    }

    private void drop(Sink s) {
        if (sinks.remove(s)) {
            // shutdown, not shutdownNow: drop() runs INSIDE the sink's own
            // writer task, and shutdownNow would discard the frames queued
            // behind it — including a test barrier's no-op, whose future then
            // never completes (seen as a 5 s awaitIdle timeout under load).
            // Queued writes to the closed stream fail harmlessly into a
            // second drop that finds nothing to remove
            s.writer.shutdown();
            try {
                s.out.close();
            } catch (IOException ignored) {
                // already gone
            }
            s.onClose.run();
        }
    }

    /** Closes every stream and stops the keepalive — the port is stopping. */
    void close() {
        closed = true;
        java.util.concurrent.ScheduledExecutorService k = keepalive;
        if (k != null) {
            k.shutdownNow();
        }
        java.util.concurrent.ScheduledExecutorService f = filePoll;
        if (f != null) {
            f.shutdownNow();
        }
        watched.clear();
        for (Sink s : new ArrayList<>(sinks)) {
            drop(s);
        }
    }
}
