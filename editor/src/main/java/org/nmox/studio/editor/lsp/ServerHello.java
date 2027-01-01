package org.nmox.studio.editor.lsp;

import java.io.ByteArrayOutputStream;
import java.io.EOFException;
import java.io.File;
import java.io.FilterOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;
import java.util.logging.Level;
import java.util.logging.Logger;
import org.json.JSONObject;
import org.nmox.studio.core.process.StartedIn;
import org.nmox.studio.core.util.Threads;
import org.openide.filesystems.FileObject;
import org.openide.filesystems.FileUtil;
import org.openide.util.Lookup;
import org.openide.util.RequestProcessor;

/**
 * Says hello to a language server beside the platform's client, and hands
 * it over when it has answered (3.24.0, ledger 159).
 *
 * <p>The client starts a server and waits for its answer to
 * {@code initialize} while it holds the lock of its {@code LSPBindings}
 * class, with no limit. A caret that moves, a key that may open the
 * completion, a tab that closes and the fold builder, which itself holds
 * what a paint needs, all wait for that lock. So the window stood still for
 * as long as the first server of a kind took to answer: up to three seconds
 * for the servers on a fast Mac that had not run that day, longer for one on
 * a Java machine of its own, and for ever for one that never answered.
 *
 * <p>So a server that is asked for <em>while that lock is held</em>
 * ({@link #platformWaits}) is started and greeted here, on a thread of its
 * own, with the words the client itself would use ({@link #platformsWords}),
 * and the client is told "none yet", which it does not count as a failure.
 * When the answer has come the open editors are sent to their servers again
 * ({@link ServerRestart}, the way a grant of trust starts them); the client
 * asks a second time and is given the server, and its own
 * {@code initialize} is answered at once from what was said here. The server
 * hears one hello, and every byte after it.
 *
 * <p>A server that dies before it is handed over, answered or not, is left
 * alone for a while, longer each time ({@link #PAUSE_MILLIS}): the client
 * never saw it, so its own limit of five deaths does not count it. One that
 * says nothing for {@link #ANSWER_MILLIS} is ended; nobody waits for it, and
 * some build themselves first. One that answered and was never asked for
 * again (its editor was closed meanwhile) is ended after
 * {@link #KEEP_MILLIS}. One that asks something before it answers may be
 * waiting for the reply, which only the client can give: it is handed over
 * as it stands, and the client waits for it as it did before 3.24.0. A file
 * in no project is still greeted by the client, once, for
 * {@link #loneMillis} at most ({@link #limited}). When the
 * client's own words cannot be had, because a
 * platform bump moved the method they are read from, everything is as it was
 * before 3.24.0, and {@code ServerHelloTest} fails the build.
 */
final class ServerHello {

    static final String BINDINGS = "org.netbeans.modules.lsp.client.LSPBindings";
    private static final String SERVER = "org.eclipse.lsp4j.services.LanguageServer";
    /**
     * The id of the hello said here: the one the client gives its own, which
     * is the first thing it ever says. So the server's bytes can be passed on
     * as they are, and a server that makes a number of it is understood.
     */
    static final String ID = "1";

    static final long ANSWER_MILLIS = 600_000;
    static final long KEEP_MILLIS = 60_000;
    static final long PAUSE_MILLIS = 10_000;
    /** How long a line before a message may be. */
    static final int MAX_LINE = 64 * 1024;
    static final int MAX_BODY = 16 * 1024 * 1024;

    /** {@link #ANSWER_MILLIS}. Shortened by tests. */
    static volatile long answerMillis = ANSWER_MILLIS;

    private static final Logger LOG = Logger.getLogger(ServerHello.class.getName());

    /** What was asked for: the same words, for the same folder, with the same options. */
    record Key(List<String> command, File dir, String options) {
    }

    private static final Map<Key, Server> SERVERS = new ConcurrentHashMap<>();
    private static final Map<Key, Pause> PAUSES = new ConcurrentHashMap<>();
    private static final ThreadLocal<Boolean> LATER = new ThreadLocal<>();

    /** How often a server ended before it answered, and until when it is left alone. */
    private record Pause(int times, long until) {
    }

    /** Whether the client is waiting under its lock. Swapped by tests. */
    static BooleanSupplier platformWaits = ServerHello::holdsTheClientsLock;

    /** Sends the open editors to their servers again. Swapped by tests. */
    static BooleanSupplier again = ServerRestart::reopenEditorsInServers;

    private static final java.util.concurrent.ScheduledExecutorService CLOCK =
            new RequestProcessor("Language server time limits", 1);

    private ServerHello() {
    }

    private static ClassLoader loader() {
        ClassLoader system = Lookup.getDefault().lookup(ClassLoader.class);
        return system != null ? system : ServerHello.class.getClassLoader();
    }

    private static boolean holdsTheClientsLock() {
        try {
            return Thread.holdsLock(Class.forName(BINDINGS, false, loader()));
        } catch (ClassNotFoundException | LinkageError moved) {
            return false;
        }
    }

    /**
     * What the client says in {@code initialize} for a folder, as it would
     * be written: its own method is called with a server that only listens.
     *
     * @throws ReflectiveOperationException when the platform has moved it
     */
    static JSONObject platformsWords(FileObject root) throws ReflectiveOperationException {
        ClassLoader loader = loader();
        Class<?> server = Class.forName(SERVER, true, loader);
        Object[] said = new Object[1];
        InvocationHandler listens = (proxy, method, args) -> {
            if (method.getName().equals("initialize")) {
                said[0] = args[0];
                return CompletableFuture.completedFuture(null);
            }
            return null;
        };
        Object ear = Proxy.newProxyInstance(server.getClassLoader(), new Class<?>[]{server}, listens);
        Method greets = Class.forName(BINDINGS, true, loader)
                .getDeclaredMethod("initServer", Process.class, server, FileObject.class);
        greets.setAccessible(true);
        greets.invoke(null, null, ear, root);
        if (said[0] == null) {
            throw new NoSuchMethodException("the client said nothing");
        }
        Object handler = Class.forName("org.eclipse.lsp4j.jsonrpc.json.MessageJsonHandler", true, server.getClassLoader())
                .getConstructor(Map.class).newInstance(Map.of());
        Object gson = handler.getClass().getMethod("getGson").invoke(handler);
        return new JSONObject((String) gson.getClass().getMethod("toJson", Object.class).invoke(gson, said[0]));
    }

    // ---- what a launch asks ------------------------------------------

    /**
     * A server that has answered, to be handed over; null when there is
     * none, or it has ended meanwhile.
     */
    static Server take(Key key) {
        Server[] taken = new Server[1];
        SERVERS.computeIfPresent(key, (k, server) -> {
            if (!server.process.isAlive()) {
                leaveAlone(k); // before it leaves the map, so that nobody sees neither
                return null;
            }
            if (!server.answered) {
                return server;
            }
            server.kept.cancel(false);
            taken[0] = server;
            PAUSES.remove(k);
            return null;
        });
        return taken[0];
    }

    /** It ended and the client never saw it: not again with the next key that is pressed. */
    private static void leaveAlone(Key key) {
        PAUSES.compute(key, (k, was) -> {
            int times = was == null ? 1 : Math.min(30, was.times() + 1);
            return new Pause(times, System.currentTimeMillis() + times * PAUSE_MILLIS);
        });
    }

    /** Whether a server is being greeted, or is left alone after it ended; the caller then returns none ({@link #isLater}). */
    static boolean notYet(Key key) {
        Pause pause = PAUSES.get(key);
        boolean waits = SERVERS.containsKey(key) || pause != null && System.currentTimeMillis() < pause.until();
        if (waits) {
            LATER.set(true);
        }
        return waits;
    }

    static boolean isGreeting(Key key) {
        return SERVERS.containsKey(key);
    }

    /**
     * Whether the last launch or question on this thread came to nothing
     * because the server or the answer is on its way: it is not missing,
     * and nothing else is started in its place.
     */
    static boolean isLater() {
        return Boolean.TRUE.equals(LATER.get());
    }

    /** A new launch begins on this thread. */
    static void begins() {
        LATER.remove();
    }

    /** How long a server may be silent before a grant or an install gives it up for a new one. */
    static volatile long patienceMillis = 60_000;

    /**
     * Trust was given or taken, or a server was installed: what ended before
     * may be tried at once, and one that has been silent for long is not
     * waited for any more.
     */
    static void forgetPauses() {
        SERVERS.values().removeIf(server -> {
            boolean silent = !server.answered && System.nanoTime() - server.since >= TimeUnit.MILLISECONDS.toNanos(patienceMillis);
            if (silent) {
                end(server.process);
            }
            return silent;
        });
        PAUSES.clear();
        SILENT.clear();
        forgetAnswers();
    }

    private static void forgetAnswers() {
        synchronized (ASKED) {
            ASKED.clear(); // one still being asked answers into nothing, and is asked afresh
        }
    }

    /**
     * Greets a server that has just been started, on a thread of its own.
     *
     * @return whether it was; false when the client's words cannot be had,
     *         and then the caller hands the server over as it is
     */
    static boolean greet(Key key, String name, Process process, OutputStream toServer, InputStream fromServer) {
        FileObject root = FileUtil.toFileObject(FileUtil.normalizeFile(key.dir()));
        JSONObject words;
        try {
            words = root == null ? null : platformsWords(root);
        } catch (ReflectiveOperationException | LinkageError | RuntimeException moved) {
            LOG.log(Level.WARNING, "a language server is greeted by the platform, which holds the window until it answers", moved);
            return false;
        }
        if (words == null) {
            return false;
        }
        Server server = new Server(process, toServer, fromServer);
        SERVERS.put(key, server);
        LATER.set(true);
        Threads.startDaemon(() -> greeting(key, name, server, words), "nmox-lsp-hello-" + name);
        return true;
    }

    private static void greeting(Key key, String name, Server server, JSONObject words) {
        ScheduledFuture<?> limit = CLOCK.schedule(() -> {
            LOG.log(Level.WARNING, "{0} did not answer in {1} seconds and is ended", new Object[]{name, answerMillis / 1000});
            end(server.process);
        }, answerMillis, TimeUnit.MILLISECONDS);
        try {
            server.toServer.write(frame(new JSONObject().put("jsonrpc", "2.0").put("id", ID).put("method", "initialize").put("params", words)));
            server.toServer.flush();
            server.answer = answer(server.fromServer, server.before);
        } catch (IOException | RuntimeException ended) {
            LOG.log(Level.INFO, "{0} ended before it had answered: {1}", new Object[]{name, ended.toString()});
            end(server.process);
            SERVERS.computeIfPresent(key, (k, is) -> {
                if (is != server) {
                    return is; // take saw it first
                }
                leaveAlone(k);
                return null;
            });
            return;
        } finally {
            limit.cancel(false);
        }
        server.kept = CLOCK.schedule(() -> {
            if (SERVERS.remove(key, server)) {
                LOG.log(Level.INFO, "{0} answered and no editor asked for it again: it is ended", name);
                end(server.process);
            }
        }, KEEP_MILLIS, TimeUnit.MILLISECONDS);
        server.answered = true;
        again.getAsBoolean();
    }

    /** How long the window may be held for a server that is greeted by the client itself. */
    static volatile long loneMillis = 30_000;

    /** What was silent for that long, by its command: the window is not held for it a second time. */
    private static final java.util.Set<List<String>> SILENT = ConcurrentHashMap.newKeySet();

    /** Whether this one held the window to the limit before; the caller then returns none ({@link #isLater}). */
    static boolean wasSilent(List<String> command) {
        boolean was = SILENT.contains(command);
        if (was) {
            LATER.set(true);
        }
        return was;
    }

    /**
     * For a server the client greets itself, because its file is in no
     * project and the client alone knows where it roots it: one that has
     * said nothing in {@link #loneMillis} is ended, and the window with it
     * goes on. The client waits for ever otherwise. It is not started
     * again until trust or an install changes something.
     *
     * @return {@code fromServer}, every byte of it
     */
    static InputStream limited(List<String> command, String name, Process process, InputStream fromServer) {
        ScheduledFuture<?> limit = CLOCK.schedule(() -> {
            SILENT.add(List.copyOf(command));
            LOG.log(Level.WARNING, "{0} said nothing in {1} seconds and is ended", new Object[]{name, loneMillis / 1000});
            end(process);
        }, loneMillis, TimeUnit.MILLISECONDS);
        return new java.io.FilterInputStream(fromServer) {
            @Override
            public int read() throws IOException {
                int b = super.read();
                limit.cancel(false);
                return b;
            }

            @Override
            public int read(byte[] b, int off, int len) throws IOException {
                int n = super.read(b, off, len);
                limit.cancel(false);
                return n;
            }
        };
    }

    /** Asks it and what it started to end, and makes them after a while. Waits for nothing here. */
    private static void end(Process process) {
        Threads.startDaemon(() -> StartedIn.end(List.of(process), java.time.Duration.ofSeconds(3)), "nmox-lsp-end");
    }

    // ---- frames ------------------------------------------------------

    static byte[] frame(JSONObject message) {
        return frame(message.toString().getBytes(StandardCharsets.UTF_8));
    }

    private static byte[] frame(byte[] body) {
        byte[] head = ("Content-Length: " + body.length + "\r\n\r\n").getBytes(StandardCharsets.US_ASCII);
        byte[] whole = java.util.Arrays.copyOf(head, head.length + body.length);
        System.arraycopy(body, 0, whole, head.length, body.length);
        return whole;
    }

    /**
     * Reads to the answer; what the server says before it is kept for the
     * client, in order.
     *
     * @return the answer as it was written; null when the server has asked
     *         something first, and that is for the client to answer
     */
    private static byte[] answer(InputStream in, ByteArrayOutputStream before) throws IOException {
        while (true) {
            byte[] body = body(in);
            JSONObject message = read(body);
            if (message != null && !message.has("method") && ID.equals(message.optString("id"))) {
                return body;
            }
            if (before.size() + body.length > MAX_BODY) {
                throw new IOException("too much was said before the answer");
            }
            before.writeBytes(frame(body));
            if (message != null && message.has("method") && message.has("id")) {
                return null;
            }
        }
    }

    /** A message, read as forgivingly as the client reads it; null when it is none, which is the client's to say. */
    private static JSONObject read(byte[] body) {
        try {
            return new JSONObject(new String(body, StandardCharsets.UTF_8),
                    new org.json.JSONParserConfiguration().withOverwriteDuplicateKey(true));
        } catch (org.json.JSONException none) {
            return null;
        }
    }

    /**
     * The next message's bytes. Its header is read the way the client reads
     * one (lsp4j's StreamMessageProducer): a line ends with a newline, with
     * or without a return before it, a line that is no header is passed over,
     * and an empty line that follows no length begins nothing.
     */
    private static byte[] body(InputStream in) throws IOException {
        StringBuilder line = new StringBuilder();
        int length = -1;
        while (true) {
            int b = in.read();
            if (b < 0) {
                throw new EOFException("the server's output ended");
            }
            if (b == '\n') {
                if (line.length() == 0 && length >= 0) {
                    break;
                }
                int colon = line.indexOf(":");
                if (colon >= 0 && line.substring(0, colon).trim().equalsIgnoreCase("Content-Length")) {
                    try {
                        length = Integer.parseInt(line.substring(colon + 1).trim());
                    } catch (NumberFormatException bad) {
                        length = -1;
                    }
                }
                line.setLength(0);
            } else if (b != '\r') {
                line.append((char) b);
                if (line.length() > MAX_LINE) {
                    throw new IOException("a header without an end");
                }
            }
        }
        if (length > MAX_BODY) {
            throw new IOException("a message of " + length + " bytes");
        }
        byte[] body = in.readNBytes(length);
        if (body.length < length) {
            throw new EOFException("the server's output ended");
        }
        return body;
    }

    /** A server that was started here: its streams as the client is to see them. */
    static final class Server {

        final Process process;
        private final OutputStream toServer;
        private final InputStream fromServer;
        private final ByteArrayOutputStream before = new ByteArrayOutputStream();
        /** As the server wrote it; null for one that asked something first. */
        private byte[] answer;
        private ScheduledFuture<?> kept;
        private volatile boolean answered;
        private final long since = System.nanoTime();
        /** The bytes the client reads first; there once it has said its own hello. */
        private final CompletableFuture<byte[]> first = new CompletableFuture<>();

        private Server(Process process, OutputStream toServer, InputStream fromServer) {
            this.process = process;
            this.toServer = toServer;
            this.fromServer = fromServer;
        }

        /** What the client writes to: its hello is kept back, and every byte after it goes through. */
        OutputStream in() {
            return new FilterOutputStream(toServer) {

                private ByteArrayOutputStream hello = new ByteArrayOutputStream();

                @Override
                public void write(int b) throws IOException {
                    write(new byte[]{(byte) b}, 0, 1);
                }

                @Override
                public void write(byte[] b, int off, int len) throws IOException {
                    if (hello == null) {
                        out.write(b, off, len);
                        return;
                    }
                    hello.write(b, off, len);
                    byte[] so = hello.toByteArray();
                    java.io.ByteArrayInputStream read = new java.io.ByteArrayInputStream(so);
                    byte[] body;
                    try {
                        body = body(read);
                    } catch (EOFException more) {
                        return; // the rest of it is still to come
                    }
                    hello = null;
                    helloWas(body);
                    out.write(so, so.length - read.available(), read.available());
                }

                private void helloWas(byte[] body) throws IOException {
                    JSONObject said = read(body);
                    ByteArrayOutputStream reads = new ByteArrayOutputStream();
                    reads.writeBytes(before.toByteArray());
                    if (said != null && said.optString("method").equals("initialize")) {
                        boolean same = ID.equals(said.opt("id"));
                        if (answer != null) {
                            reads.writeBytes(frame(same ? answer
                                    : read(answer).put("id", said.get("id")).toString().getBytes(StandardCharsets.UTF_8)));
                        } else if (!same) {
                            throw new IOException("the client counts otherwise: the answer to come would not be its own");
                        }
                    } else {
                        out.write(frame(body)); // not a hello: the server's business
                    }
                    first.complete(reads.toByteArray());
                }

                @Override
                public void close() throws IOException {
                    first.complete(new byte[0]);
                    super.close();
                }
            };
        }

        /** What the client reads from: the server's answer under the client's own number, and every byte after it. */
        InputStream out() {
            return new InputStream() {

                private InputStream now;

                private InputStream now() throws IOException {
                    if (now == null) {
                        try {
                            now = new java.io.SequenceInputStream(new java.io.ByteArrayInputStream(first.get()), fromServer);
                        } catch (InterruptedException ex) {
                            Thread.currentThread().interrupt();
                            throw new java.io.InterruptedIOException();
                        } catch (ExecutionException ex) {
                            throw new IOException(ex);
                        }
                    }
                    return now;
                }

                @Override
                public int read() throws IOException {
                    return now().read();
                }

                @Override
                public int read(byte[] b, int off, int len) throws IOException {
                    return now().read(b, off, len);
                }

                @Override
                public void close() throws IOException {
                    first.complete(new byte[0]);
                    fromServer.close();
                }
            };
        }
    }

    // ---- a tool that is asked before the server is started -----------

    /** How long a tool that answered "no" is taken at its word. */
    static volatile long noMillis = 10_000;

    /** What a tool answered last, and when; null while it has not. */
    private static final class Asked {
        private boolean running;
        private Boolean said;
        private long at;
    }

    private static final Map<String, Asked> ASKED = new java.util.HashMap<>();

    /**
     * What a tool answers, without the client waiting for it: a probe that
     * takes seconds is made beside the client, and the open editors are sent
     * to their servers again when it has said something new. Only then: a
     * tool that is not there says "no" each time, and a "no" that was news
     * each time would ask itself for ever.
     *
     * @param probe true when it is there, which is believed for good; may take its time
     * @return the answer, or null when it is on its way ({@link #isLater})
     */
    static Boolean asked(String what, BooleanSupplier probe) {
        return asked(what, probe, noMillis);
    }

    /** @param noMillis how long a "no" is believed */
    static Boolean asked(String what, BooleanSupplier probe, long noMillis) {
        begins();
        if (!platformWaits.getAsBoolean()) {
            return probe.getAsBoolean();
        }
        synchronized (ASKED) {
            Asked it = ASKED.computeIfAbsent(what, w -> new Asked());
            boolean stale = it.said == null || !it.said && System.currentTimeMillis() - it.at >= noMillis;
            if (stale && !it.running) {
                it.running = true;
                Threads.startDaemon(() -> ask(it, probe), "nmox-lsp-ask-" + what);
            }
            if (it.said == null) {
                LATER.set(true);
            }
            return it.said;
        }
    }

    /** The answer to this was for one start, and the next one asks anew. */
    static void forget(String what) {
        synchronized (ASKED) {
            ASKED.remove(what);
        }
    }

    private static void ask(Asked it, BooleanSupplier probe) {
        boolean said = false;
        boolean news;
        try {
            said = probe.getAsBoolean();
        } finally {
            synchronized (ASKED) {
                news = it.said == null || it.said != said;
                it.said = said;
                it.at = System.currentTimeMillis();
                it.running = false;
            }
        }
        if (news) {
            again.getAsBoolean();
        }
    }

    static void forgetForTest() {
        SERVERS.values().forEach(s -> end(s.process));
        SERVERS.clear();
        forgetPauses();
        noMillis = 10_000;
        loneMillis = 30_000;
        answerMillis = ANSWER_MILLIS;
        patienceMillis = 60_000;
        LATER.remove();
        platformWaits = ServerHello::holdsTheClientsLock;
        again = ServerRestart::reopenEditorsInServers;
    }
}
