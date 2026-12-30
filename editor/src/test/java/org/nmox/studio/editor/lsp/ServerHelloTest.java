package org.nmox.studio.editor.lsp;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Stream;
import org.json.JSONObject;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.openide.filesystems.FileUtil;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * A language server is greeted beside the platform's client (3.24.0,
 * ledger 159). The platform's side is real where it can be: the words are
 * read from its own class. The server is a pair of pipes.
 */
@org.junit.jupiter.api.Timeout(value = 30, threadMode = org.junit.jupiter.api.Timeout.ThreadMode.SEPARATE_THREAD)
class ServerHelloTest {

    @TempDir
    Path dir;

    private final CountDownLatch again = new CountDownLatch(1);
    private final AtomicInteger times = new AtomicInteger();

    @BeforeEach
    void seams() {
        ServerHello.forgetForTest();
        ServerHello.again = () -> {
            times.incrementAndGet();
            again.countDown();
            return true;
        };
    }

    @AfterEach
    void restore() throws InterruptedException {
        // a tool that is still being asked calls "again" when it answers, and
        // by then that is the next test's (the first Soak run, on Windows)
        for (Thread asking : Thread.getAllStackTraces().keySet()) {
            if (asking.getName().startsWith("nmox-lsp-ask-")) {
                asking.join(15_000);
                assertThat(asking.isAlive()).as(asking.getName() + " has ended").isFalse();
            }
        }
        ServerHello.forgetForTest();
    }

    /** A pipe that does not mind which threads use it, or that one of them is over; Java's own does. */
    private static final class Pipe {

        private final java.util.concurrent.BlockingQueue<Integer> bytes = new java.util.concurrent.LinkedBlockingQueue<>();

        final InputStream reads = new InputStream() {
            @Override
            public int read() throws IOException {
                try {
                    int b = bytes.take();
                    if (b < 0) {
                        bytes.add(b); // it stays ended
                    }
                    return b;
                } catch (InterruptedException ex) {
                    throw new java.io.InterruptedIOException();
                }
            }

            @Override
            public int read(byte[] b, int off, int len) throws IOException {
                if (len == 0) {
                    return 0;
                }
                int first = read();
                if (first < 0) {
                    return -1;
                }
                b[off] = (byte) first;
                return 1;
            }
        };

        final OutputStream writes = new OutputStream() {
            @Override
            public void write(int b) {
                bytes.add(b & 0xff);
            }

            @Override
            public void close() {
                bytes.add(-1);
            }
        };
    }

    /** A process that is two pipes: what it is told can be read, and what it says is written here. */
    private static final class Pipes extends Process {

        private final Pipe toIt = new Pipe();
        private final Pipe fromIt = new Pipe();
        final InputStream told = toIt.reads;
        final OutputStream says = fromIt.writes;
        private final OutputStream in = toIt.writes;
        private final InputStream out = fromIt.reads;
        volatile boolean over;

        JSONObject hears() throws IOException {
            return read(told);
        }

        void say(JSONObject message) throws IOException {
            says.write(ServerHello.frame(message));
            says.flush();
        }

        @Override
        public OutputStream getOutputStream() {
            return in;
        }

        @Override
        public InputStream getInputStream() {
            return out;
        }

        @Override
        public InputStream getErrorStream() {
            return InputStream.nullInputStream();
        }

        @Override
        public int waitFor() {
            return 0;
        }

        @Override
        public int exitValue() {
            return 0;
        }

        @Override
        public void destroy() {
            over = true;
            try {
                says.close();
            } catch (IOException ignored) {
                // a test's pipe
            }
        }

        @Override
        public boolean isAlive() {
            return !over;
        }

        @Override
        public Stream<ProcessHandle> descendants() {
            return Stream.empty();
        }

        @Override
        public ProcessHandle toHandle() {
            return (ProcessHandle) java.lang.reflect.Proxy.newProxyInstance(ProcessHandle.class.getClassLoader(),
                    new Class<?>[]{ProcessHandle.class}, (proxy, method, args) -> switch (method.getName()) {
                        case "destroy", "destroyForcibly" -> {
                            Pipes.this.destroy();
                            yield true;
                        }
                        case "isAlive" -> !over;
                        case "descendants" -> Stream.empty();
                        case "hashCode" -> System.identityHashCode(proxy);
                        case "equals" -> proxy == args[0];
                        default -> throw new UnsupportedOperationException(method.getName());
                    });
        }
    }

    private static JSONObject read(InputStream in) throws IOException {
        StringBuilder head = new StringBuilder();
        while (head.indexOf("\r\n\r\n") < 0) {
            int b = in.read();
            if (b < 0) {
                throw new IOException("ended after " + head);
            }
            head.append((char) b);
        }
        int length = Integer.parseInt(head.toString().replaceAll("(?s).*Content-Length: (\\d+).*", "$1"));
        return new JSONObject(new String(in.readNBytes(length), StandardCharsets.UTF_8));
    }

    private ServerHello.Key key() {
        return new ServerHello.Key(List.of("some-server", "--stdio"), dir.toFile(), "null");
    }

    private static JSONObject message(Object id) {
        return new JSONObject().put("jsonrpc", "2.0").put("id", id);
    }

    @Test
    @DisplayName("the platform's own words are had from its own class: a bump that moves them fails here, and not in front of a person")
    void theClientsWords() throws Exception {
        JSONObject words = ServerHello.platformsWords(FileUtil.toFileObject(FileUtil.normalizeFile(dir.toFile())));
        assertThat(words.getString("rootUri")).contains(dir.getFileName().toString());
        assertThat(words.getString("rootPath")).endsWith(dir.getFileName().toString());
        assertThat(words.getJSONObject("capabilities").getJSONObject("textDocument").keySet())
                .contains("completion", "documentSymbol", "publishDiagnostics", "semanticTokens");
        assertThat(words.getJSONObject("capabilities").getJSONObject("workspace").keySet()).contains("workspaceEdit", "symbol");
    }

    @Test
    @DisplayName("a server is greeted beside the client only while the client's own lock is held")
    void onlyUnderTheLock() throws Exception {
        assertThat(ServerHello.platformWaits.getAsBoolean()).isFalse();
        synchronized (Class.forName(ServerHello.BINDINGS)) {
            assertThat(ServerHello.platformWaits.getAsBoolean()).isTrue();
        }
        assertThat(ServerHello.platformWaits.getAsBoolean()).isFalse();
    }

    @Test
    @DisplayName("one hello reaches the server; the client's own is answered with what the server said, under the client's number, and all the rest passes both ways")
    void handedOver() throws Exception {
        Pipes server = new Pipes();
        assertThat(ServerHello.notYet(key())).isFalse();
        assertThat(ServerHello.greet(key(), "some-server", server, server.getOutputStream(), server.getInputStream())).isTrue();
        assertThat(ServerHello.isLater()).as("not missing: on its way").isTrue();
        JSONObject hello = server.hears();
        assertThat(hello.getString("method")).isEqualTo("initialize");
        assertThat(hello.getJSONObject("params").getString("rootUri")).contains(dir.getFileName().toString());
        assertThat(ServerHello.take(key())).as("it has not answered").isNull();
        assertThat(ServerHello.notYet(key())).as("and no second one is started").isTrue();

        server.say(new JSONObject().put("jsonrpc", "2.0").put("method", "window/logMessage").put("params", new JSONObject().put("message", "warming")));
        assertThat(again.await(200, TimeUnit.MILLISECONDS)).as("that was not the answer").isFalse();
        server.say(message(hello.get("id")).put("result", new JSONObject().put("capabilities", new JSONObject().put("hoverProvider", true))));
        assertThat(again.await(10, TimeUnit.SECONDS)).as("the open editors are sent to their servers again").isTrue();

        ServerHello.Server ready = ServerHello.take(key());
        assertThat(ready).isNotNull();
        assertThat(ready.process).isSameAs(server);
        assertThat(ServerHello.take(key())).as("handed over once").isNull();
        InputStream clientReads = ready.out();
        CompletableFuture<List<JSONObject>> heard = CompletableFuture.supplyAsync(() -> {
            try {
                return List.of(read(clientReads), read(clientReads), read(clientReads));
            } catch (IOException ex) {
                throw new java.io.UncheckedIOException(ex);
            }
        });
        // the client's writer hands its bytes over as it likes: here three pieces, the last with the next message in it
        ByteArrayOutputStream said = new ByteArrayOutputStream();
        said.writeBytes(ServerHello.frame(message("1").put("method", "initialize").put("params", new JSONObject())));
        int first = said.size();
        said.writeBytes(ServerHello.frame(new JSONObject().put("jsonrpc", "2.0").put("method", "initialized").put("params", new JSONObject())));
        byte[] all = said.toByteArray();
        OutputStream clientWrites = ready.in();
        clientWrites.write(all, 0, 7);
        clientWrites.write(all, 7, first - 20);
        clientWrites.write(all, first - 13, all.length - first + 13);
        clientWrites.write(ServerHello.frame(message("2").put("method", "shutdown")));
        clientWrites.flush();
        assertThat(server.hears().getString("method")).as("no second hello").isEqualTo("initialized");
        assertThat(server.hears().getString("method")).isEqualTo("shutdown");
        server.say(message("2").put("result", JSONObject.NULL));

        List<JSONObject> messages = heard.get(10, TimeUnit.SECONDS);
        assertThat(messages.get(0).getString("method")).as("what was said before the answer, first").isEqualTo("window/logMessage");
        assertThat(messages.get(1).get("id")).isEqualTo("1");
        assertThat(messages.get(1).getJSONObject("result").getJSONObject("capabilities").getBoolean("hoverProvider")).isTrue();
        assertThat(messages.get(2).get("id")).isEqualTo("2");
        assertThat(times).as("asked again once").hasValue(1);
    }

    @Test
    @DisplayName("a server that ends before it answers is left alone for a while and nobody is asked again; a grant or an install tries it at once")
    void endedEarly() throws Exception {
        Pipes server = new Pipes();
        ServerHello.greet(key(), "some-server", server, server.getOutputStream(), server.getInputStream());
        server.hears();
        server.destroy();
        long until = System.nanoTime() + 10_000_000_000L;
        while (ServerHello.isGreeting(key()) && System.nanoTime() < until) {
            Thread.sleep(10);
        }
        assertThat(ServerHello.isGreeting(key())).isFalse();
        ServerHello.begins();
        assertThat(ServerHello.notYet(key())).as("not started again with every key that is pressed").isTrue();
        assertThat(ServerHello.isLater()).as("nor said to be missing").isTrue();
        assertThat(times).hasValue(0);
        ServerHello.forgetPauses();
        assertThat(ServerHello.notYet(key())).isFalse();
    }

    @Test
    @DisplayName("one that ended after it answered is not handed over, and is left alone like one that never did: the client saw no death to count")
    void endedAfter() throws Exception {
        Pipes server = new Pipes();
        ServerHello.greet(key(), "some-server", server, server.getOutputStream(), server.getInputStream());
        server.say(message(server.hears().get("id")).put("result", new JSONObject()));
        assertThat(again.await(10, TimeUnit.SECONDS)).isTrue();
        server.destroy();
        assertThat(ServerHello.take(key())).isNull();
        assertThat(ServerHello.notYet(key())).as("no next one with every round of the editors").isTrue();
        assertThat(ServerHello.isGreeting(key())).isFalse();
        ServerHello.forgetPauses();
        assertThat(ServerHello.notYet(key())).isFalse();
    }

    @Test
    @DisplayName("the server's bytes are the client's: noise and bare newlines before a message, a key said twice, an id made a number")
    void asForgivingAsTheClient() throws Exception {
        Pipes server = new Pipes();
        ServerHello.greet(key(), "some-server", server, server.getOutputStream(), server.getInputStream());
        assertThat(server.hears().get("id")).as("the client's own first id").isEqualTo("1");
        String answer = "{\"jsonrpc\":\"2.0\",\"id\":1,\"result\":{\"a\":1,\"a\":2,\"n\":\"caf\u00e9\"}}";
        byte[] bytes = answer.getBytes(StandardCharsets.UTF_8);
        server.says.write(("starting up\n\nContent-Type: x\nContent-Length: " + bytes.length + "\n\n").getBytes(StandardCharsets.US_ASCII));
        server.says.write(bytes);
        assertThat(again.await(10, TimeUnit.SECONDS)).isTrue();
        ServerHello.Server ready = ServerHello.take(key());
        ready.in().write(ServerHello.frame(message("1").put("method", "initialize").put("params", new JSONObject())));
        byte[] whole = ("Content-Length: " + bytes.length + "\r\n\r\n" + answer).getBytes(StandardCharsets.UTF_8);
        assertThat(ready.out().readNBytes(whole.length)).as("untouched").isEqualTo(whole);
    }

    @Test
    @DisplayName("a server that asks before it answers is handed over as it stands: only the client can reply, and the answer comes after")
    void asksFirst() throws Exception {
        Pipes server = new Pipes();
        ServerHello.greet(key(), "some-server", server, server.getOutputStream(), server.getInputStream());
        server.hears();
        server.say(message(7).put("method", "window/showMessageRequest").put("params", new JSONObject()));
        assertThat(again.await(10, TimeUnit.SECONDS)).isTrue();
        ServerHello.Server ready = ServerHello.take(key());
        OutputStream clientWrites = ready.in();
        InputStream clientReads = ready.out();
        clientWrites.write(ServerHello.frame(message("1").put("method", "initialize").put("params", new JSONObject())));
        assertThat(read(clientReads).getString("method")).isEqualTo("window/showMessageRequest");
        clientWrites.write(ServerHello.frame(message(7).put("result", JSONObject.NULL)));
        assertThat(server.hears().get("id")).as("the reply, and no second hello before it").isEqualTo(7);
        server.say(message("1").put("result", new JSONObject()));
        assertThat(read(clientReads).get("id")).isEqualTo("1");
    }

    @Test
    @DisplayName("the first thing the platform's client asks has the id the hello here is said under")
    void theClientsFirstId() throws Exception {
        List<String> ids = new java.util.concurrent.CopyOnWriteArrayList<>();
        ClassLoader loader = getClass().getClassLoader();
        Class<?> consumer = Class.forName("org.eclipse.lsp4j.jsonrpc.MessageConsumer", true, loader);
        Class<?> endpoint = Class.forName("org.eclipse.lsp4j.jsonrpc.Endpoint", true, loader);
        Object out = java.lang.reflect.Proxy.newProxyInstance(loader, new Class<?>[]{consumer}, (proxy, method, args) -> {
            if (method.getName().equals("consume")) {
                ids.add((String) args[0].getClass().getMethod("getId").invoke(args[0]));
            }
            return null;
        });
        Object nobody = java.lang.reflect.Proxy.newProxyInstance(loader, new Class<?>[]{endpoint}, (proxy, method, args) -> null);
        Class<?> remote = Class.forName("org.eclipse.lsp4j.jsonrpc.RemoteEndpoint", true, loader);
        Object client = remote.getConstructor(consumer, endpoint).newInstance(out, nobody);
        remote.getMethod("request", String.class, Object.class).invoke(client, "initialize", null);
        assertThat(ids).containsExactly(ServerHello.ID);
    }

    @Test
    @DisplayName("one that never answers is ended when its time is up, also when it will not end for being asked")
    void neverAnswers() throws Exception {
        ServerHello.answerMillis = 300;
        // on Windows no program can refuse to end; there it is one that does not listen to its input
        Process deaf = (org.openide.util.BaseUtilities.isWindows() ? new ProcessBuilder("ping", "-n", "60", "127.0.0.1")
                : new ProcessBuilder("/bin/sh", "-c", "trap '' TERM; while :; do sleep 1; done")).start();
        try {
            Thread.sleep(300); // the trap is set
            ServerHello.greet(key(), "deaf", deaf, deaf.getOutputStream(), deaf.getInputStream());
            assertThat(deaf.waitFor(12, TimeUnit.SECONDS)).isTrue();
        } finally {
            deaf.destroyForcibly();
        }
    }

    @Test
    @DisplayName("a grant or an install does not wait for a server that has been silent for long, and leaves one alone that has only just been greeted")
    void aSilentOneMakesWay() throws Exception {
        Pipes server = new Pipes();
        ServerHello.greet(key(), "some-server", server, server.getOutputStream(), server.getInputStream());
        ServerHello.forgetPauses();
        assertThat(ServerHello.isGreeting(key())).isTrue();
        ServerHello.patienceMillis = 0;
        ServerHello.forgetPauses();
        assertThat(ServerHello.notYet(key())).as("another may be started at once").isFalse();
        until(() -> !server.isAlive());
        Thread.sleep(100);
        assertThat(ServerHello.notYet(key())).as("and the end of the old one holds nothing against it").isFalse();
    }

    @Test
    @DisplayName("a launcher that finds nothing to launch says so, whatever was on its way before on the same thread")
    void withoutALaunch() {
        ServerHello.greet(key(), "other", new Pipes(), OutputStream.nullOutputStream(), InputStream.nullInputStream());
        assertThat(ServerHello.isLater()).isTrue();
        LanguageServers.without("ngserver");
        assertThat(ServerHello.isLater()).isFalse();
    }

    @Test
    @DisplayName("a package that is there is asked for once; one that is not is looked for again, so that installing it by hand needs no restart")
    void aPackageInsideAnInterpreter() throws Exception {
        LanguageServers.Hosted.forgetForTest();
        ServerHello.platformWaits = () -> true;
        ServerHello.noMillis = 0;
        Path there = dir.resolve("installed");
        List<String> probe = org.openide.util.BaseUtilities.isWindows()
                ? List.of(java.nio.file.Files.writeString(dir.resolve("probe.cmd"),
                        "@if exist \"" + there + "\" exit 0\r\n@exit 1\r\n").toString())
                : List.of("/bin/sh", "-c", "test -e '" + there + "'");
        try {
            assertThat(LanguageServers.Hosted.absent("pkg", probe)).isTrue();
            assertThat(ServerHello.isLater()).isTrue();
            until(() -> times.get() == 1);
            assertThat(LanguageServers.Hosted.absent("pkg", probe)).isTrue();
            assertThat(ServerHello.isLater()).as("missing, and said to be").isFalse();
            java.nio.file.Files.createFile(there);
            until(() -> !LanguageServers.Hosted.absent("pkg", probe));
        } finally {
            LanguageServers.Hosted.forgetForTest();
        }
    }

    @Test
    @DisplayName("another folder, another option, another program: another server")
    void whatMakesItTheSame() throws Exception {
        Pipes server = new Pipes();
        ServerHello.greet(key(), "some-server", server, server.getOutputStream(), server.getInputStream());
        assertThat(ServerHello.notYet(new ServerHello.Key(key().command(), new File("/elsewhere"), "null"))).isFalse();
        assertThat(ServerHello.notYet(new ServerHello.Key(key().command(), key().dir(), "{}"))).isFalse();
        assertThat(ServerHello.notYet(new ServerHello.Key(List.of("other"), key().dir(), "null"))).isFalse();
    }

    @Test
    @DisplayName("a tool that is asked first is asked beside the client, once, and its answer is given when the client comes again")
    void asked() throws Exception {
        CountDownLatch slow = new CountDownLatch(1);
        AtomicInteger probed = new AtomicInteger();
        java.util.function.BooleanSupplier probe = () -> {
            probed.incrementAndGet();
            try {
                return slow.await(10, TimeUnit.SECONDS);
            } catch (InterruptedException ex) {
                return false;
            }
        };
        ServerHello.platformWaits = () -> true;
        assertThat(ServerHello.asked("racket", probe)).isNull();
        assertThat(ServerHello.isLater()).isTrue();
        assertThat(ServerHello.asked("racket", probe)).isNull();
        slow.countDown();
        assertThat(again.await(10, TimeUnit.SECONDS)).isTrue();
        assertThat(ServerHello.asked("racket", probe)).isTrue();
        assertThat(ServerHello.isLater()).as("this is an answer").isFalse();
        assertThat(ServerHello.asked("racket", probe)).as("and it stays the answer").isTrue();
        assertThat(probed).hasValue(1);
        ServerHello.platformWaits = () -> false;
        assertThat(ServerHello.asked("racket", () -> false)).as("where nobody waits, at once").isFalse();
    }

    @Test
    @DisplayName("a tool that is not there is not asked for ever: its no is kept a while, and only a new answer sends the editors round again")
    void aNoIsNotNewsTwice() throws Exception {
        java.util.concurrent.atomic.AtomicBoolean there = new java.util.concurrent.atomic.AtomicBoolean();
        AtomicInteger probed = new AtomicInteger();
        java.util.function.BooleanSupplier probe = () -> {
            probed.incrementAndGet();
            return there.get();
        };
        ServerHello.platformWaits = () -> true;
        // as the client does: being sent round again asks again
        ServerHello.again = () -> {
            times.incrementAndGet();
            ServerHello.asked("racket", probe);
            return true;
        };
        assertThat(ServerHello.asked("racket", probe)).isNull();
        until(() -> times.get() == 1);
        assertThat(ServerHello.asked("racket", probe)).isFalse();
        assertThat(ServerHello.isLater()).as("it is missing, and said to be").isFalse();
        Thread.sleep(200);
        assertThat(probed).hasValue(1);

        ServerHello.noMillis = 0;
        assertThat(ServerHello.asked("racket", probe)).as("asked again beside the client, which has the old answer meanwhile").isFalse();
        until(() -> probed.get() == 2);
        Thread.sleep(200);
        assertThat(times).as("no news").hasValue(1);

        there.set(true);
        ServerHello.asked("racket", probe);
        until(() -> times.get() == 2);
        assertThat(ServerHello.asked("racket", probe)).isTrue();

        ServerHello.forgetPauses();
        assertThat(ServerHello.asked("racket", probe)).as("something was installed: afresh").isNull();
    }

    @Test
    @DisplayName("a server the client greets itself holds the window for a limited time: one that says nothing is ended, one that speaks is not")
    void aLoneFile() throws Exception {
        ServerHello.loneMillis = 300;
        Pipes silent = new Pipes();
        InputStream nothing = ServerHello.limited(List.of("silent"), "silent", silent, silent.getInputStream());
        assertThat(nothing.read()).as("its output ends, and with it the client's wait").isEqualTo(-1);
        assertThat(silent.isAlive()).isFalse();
        assertThat(ServerHello.wasSilent(List.of("silent"))).as("the window is not held for it twice").isTrue();
        assertThat(ServerHello.isLater()).as("nor is it said to be missing").isTrue();

        Pipes speaks = new Pipes();
        InputStream words = ServerHello.limited(List.of("speaks"), "speaks", speaks, speaks.getInputStream());
        speaks.say(message("1"));
        assertThat(read(words).get("id")).isEqualTo("1");
        Thread.sleep(600);
        assertThat(speaks.isAlive()).isTrue();
        assertThat(ServerHello.wasSilent(List.of("speaks"))).isFalse();
        ServerHello.forgetPauses();
        assertThat(ServerHello.wasSilent(List.of("silent"))).as("trust or an install: tried again").isFalse();
    }

    private static void until(java.util.function.BooleanSupplier so) throws InterruptedException {
        long until = System.nanoTime() + 10_000_000_000L;
        while (!so.getAsBoolean() && System.nanoTime() < until) {
            Thread.sleep(10);
        }
        assertThat(so.getAsBoolean()).isTrue();
    }
}
