package org.nmox.studio.editor.lsp;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.assertj.core.api.Assertions.assertThat;

/** A server hears of the files that something else than this editor wrote (ledger 201). */
class ChangedOutsideTest {

    private static final String TOLD = "workspace/didChangeWatchedFiles";

    @TempDir
    Path dir;

    /** What the server would read. */
    private final ByteArrayOutputStream server = new ByteArrayOutputStream() {
        @Override
        public synchronized void write(byte[] b, int off, int len) {
            super.write(b, off, len);
        }
    };
    private final CompletableFuture<Process> ended = new CompletableFuture<>();

    @AfterEach
    void end() {
        ended.complete(null);
    }

    /** A server that only ever ends. */
    private final class Ends extends Process {

        @Override
        public OutputStream getOutputStream() {
            return server;
        }

        @Override
        public java.io.InputStream getInputStream() {
            return java.io.InputStream.nullInputStream();
        }

        @Override
        public java.io.InputStream getErrorStream() {
            return java.io.InputStream.nullInputStream();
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
            ended.complete(this);
        }

        @Override
        public CompletableFuture<Process> onExit() {
            return ended;
        }
    }

    private OutputStream client(String command) {
        return ChangedOutside.of(command, dir.toFile(), new Ends(), server);
    }

    private static byte[] frame(String method, JSONObject params) {
        return ServerHello.frame(new JSONObject().put("jsonrpc", "2.0").put("method", method).put("params", params));
    }

    private byte[] opened(String method, String file) {
        return frame("textDocument/" + method, new JSONObject().put("textDocument", new JSONObject().put("uri", dir.resolve(file).toUri().toString())));
    }

    /** The messages the server has been sent, whole ones only: a word inside another's frame would break it. */
    private List<JSONObject> heard() {
        List<JSONObject> out = new ArrayList<>();
        byte[] all = server.toByteArray();
        for (int at = 0; at < all.length;) {
            String rest = new String(all, at, all.length - at, StandardCharsets.ISO_8859_1);
            int blank = rest.indexOf("\r\n\r\n");
            if (blank < 0) {
                break;
            }
            int length = DiagnosticsTap.contentLength(rest.substring(0, blank));
            if (rest.length() < blank + 4 + length) {
                break;
            }
            out.add(new JSONObject(new String(all, at + blank + 4, length, StandardCharsets.UTF_8)));
            at += blank + 4 + length;
        }
        return out;
    }

    private List<String> changes() {
        List<String> out = new ArrayList<>();
        for (JSONObject message : heard()) {
            if (message.getString("method").equals(TOLD)) {
                JSONArray files = message.getJSONObject("params").getJSONArray("changes");
                for (int i = 0; i < files.length(); i++) {
                    String uri = files.getJSONObject(i).getString("uri");
                    assertThat(uri).startsWith("file:///");
                    out.add(files.getJSONObject(i).getInt("type") + " " + uri.substring(uri.lastIndexOf('/') + 1));
                }
            }
        }
        return out;
    }

    private long saves() {
        return heard().stream().filter(m -> m.getString("method").equals("textDocument/didSave")).count();
    }

    private static void until(String what, BooleanSupplier there) throws InterruptedException {
        long end = System.nanoTime() + TimeUnit.SECONDS.toNanos(30);
        while (!there.getAsBoolean()) {
            assertThat(System.nanoTime()).as(what).isLessThan(end);
            TimeUnit.MILLISECONDS.sleep(20);
        }
    }

    private static ChangedOutside.Change change(Path file, int type) {
        return new ChangedOutside.Change(file, type);
    }

    @Test
    @DisplayName("a file written, made and deleted by something else is told, with what happened to it; what a program writes all the time is not")
    void theDisk() throws Exception {
        Files.writeString(dir.resolve("b.ts"), "export const other = 1;\n");
        Files.writeString(dir.resolve("gone.ts"), "export const gone = 1;\n");
        OutputStream client = client("gopls");
        client.write(frame("initialized", new JSONObject()));
        // the watcher's first look is its own: what is there then is nothing new
        until("it watches", () -> {
            try {
                Files.writeString(dir.resolve("b.ts"), "export const needed = " + System.nanoTime() + ";\n");
            } catch (IOException ex) {
                throw new java.io.UncheckedIOException(ex);
            }
            return changes().contains("2 b.ts");
        });
        Files.writeString(dir.resolve("server.log"), "a line\n");
        Files.writeString(dir.resolve("new.ts"), "export const made = 1;\n");
        Files.delete(dir.resolve("gone.ts"));
        until("the other two", () -> changes().containsAll(List.of("1 new.ts", "3 gone.ts")));
        assertThat(changes()).noneMatch(c -> c.endsWith("server.log"));
        assertThat(saves()).as("gopls needs no more than that").isZero();

        ended.complete(null);
        int before = heard().size();
        ChangedOutside.of("gopls", null, new Ends(), server).write(frame("initialized", new JSONObject()));
        assertThat(heard()).as("a server of no folder is passed through").hasSize(before + 1);
    }

    @Test
    @DisplayName("nothing is said before the client is through with its hello, nor after it said shutdown, nor of a file that is open there")
    void whenItMaySpeak() throws Exception {
        ChangedOutside client = (ChangedOutside) client("gopls");
        Path b = dir.resolve("b.go");
        client.write(ServerHello.frame(new JSONObject().put("jsonrpc", "2.0").put("id", "1").put("method", "initialize")));
        client.tell(List.of(change(b, 2)));
        client.awaitSpoken();
        assertThat(changes()).isEmpty();

        client.write(frame("initialized", new JSONObject()));
        client.awaitSpoken();
        assertThat(changes()).as("what changed while it was greeted is told then").containsExactly("2 b.go");
        client.write(opened("didOpen", "a.go"));
        client.tell(List.of(change(dir.resolve("a.go"), 2)));
        client.awaitSpoken();
        assertThat(changes()).as("the client speaks for that one").containsExactly("2 b.go");
        client.tell(List.of(change(dir.resolve("a.go"), 3)));
        client.awaitSpoken();
        assertThat(changes()).as("but not of its end").containsExactly("2 b.go", "3 a.go");
        client.write(opened("didClose", "a.go"));
        client.tell(List.of(change(dir.resolve("a.go"), 1), change(dir.resolve("a.go"), 2)));
        client.awaitSpoken();
        assertThat(changes()).as("one word for a file, and it is new there").containsExactly("2 b.go", "3 a.go", "1 a.go");

        client.write(ServerHello.frame(new JSONObject().put("jsonrpc", "2.0").put("id", "9").put("method", "shutdown")));
        client.tell(List.of(change(b, 2)));
        client.awaitSpoken();
        assertThat(changes()).hasSize(3);
    }

    @Test
    @DisplayName("a word never lands inside a frame of the client's, which is passed on whole")
    void betweenFrames() throws Exception {
        ChangedOutside client = (ChangedOutside) client("gopls");
        client.write(frame("initialized", new JSONObject()));
        byte[] whole = opened("didOpen", "\u00e4 b.go");
        client.write(whole, 0, 30);
        client.tell(List.of(change(dir.resolve("b.go"), 2)));
        client.awaitSpoken();
        assertThat(heard()).as("the half of a frame is kept").extracting(m -> m.getString("method")).containsExactly("initialized", TOLD);
        for (int i = 30; i < whole.length; i++) {
            client.write(whole[i]);
        }
        assertThat(heard()).extracting(m -> m.getString("method")).containsExactly("initialized", TOLD, "textDocument/didOpen");

        // two frames in one write, and bytes nobody can read as frames
        byte[] two = new byte[whole.length * 2];
        System.arraycopy(whole, 0, two, 0, whole.length);
        System.arraycopy(whole, 0, two, whole.length, whole.length);
        client.write(two);
        assertThat(heard()).hasSize(5);
        int before = server.size();
        client.write("X: y\r\n\r\nabc".getBytes(StandardCharsets.US_ASCII));
        client.write(whole);
        client.tell(List.of(change(dir.resolve("b.go"), 2)));
        client.awaitSpoken();
        assertThat(server.size()).as("every byte passes, and nothing is added").isEqualTo(before + 11 + whole.length);
    }

    @Test
    @DisplayName("clangd and rust-analyzer look again when the open file is called saved, and only for a file that is theirs")
    void whoNeedsASave() throws Exception {
        ChangedOutside client = (ChangedOutside) client("/usr/bin/clangd");
        client.write(frame("initialized", new JSONObject()));
        client.tell(List.of(change(dir.resolve("b.h"), 2)));
        client.awaitSpoken();
        assertThat(saves()).as("nothing is open").isZero();
        client.write(opened("didOpen", "a.cpp"));
        client.tell(List.of(change(dir.resolve("notes.md"), 2)));
        client.awaitSpoken();
        assertThat(saves()).isZero();
        client.tell(List.of(change(dir.resolve("b.h"), 2), change(dir.resolve("c.H"), 2)));
        client.awaitSpoken();
        assertThat(saves()).as("once is enough").isEqualTo(1);
        assertThat(heard().get(heard().size() - 1).getJSONObject("params").getJSONObject("textDocument").getString("uri")).endsWith("/a.cpp");
        client.tell(List.of(change(dir.resolve("a.cpp"), 2)));
        client.awaitSpoken();
        assertThat(saves()).as("the client saved it itself").isEqualTo(1);
        assertThat(ChangedOutside.WHEN_SAVED.keySet()).containsExactlyInAnyOrder("clangd", "lua-language-server", "rust-analyzer");
    }

    @Test
    @DisplayName("a checkout of thousands of files is a few messages, and a server that reads nothing keeps nobody waiting")
    void many() throws Exception {
        ChangedOutside client = (ChangedOutside) client("gopls");
        client.write(frame("initialized", new JSONObject()));
        List<ChangedOutside.Change> all = new ArrayList<>();
        for (int i = 0; i < 4_500; i++) {
            all.add(change(dir.resolve("f" + i + ".go"), 2));
        }
        client.tell(all);
        client.awaitSpoken();
        assertThat(heard()).hasSize(1 + 45);
        assertThat(changes()).hasSize(4_500).doesNotHaveDuplicates();

        java.util.concurrent.CountDownLatch reads = new java.util.concurrent.CountDownLatch(1);
        OutputStream stuck = new OutputStream() {
            @Override
            public void write(int b) {
                // the hello is read
            }

            @Override
            public void write(byte[] b, int off, int len) throws IOException {
                if (new String(b, off, len, StandardCharsets.UTF_8).contains(TOLD)) {
                    try {
                        reads.await();
                    } catch (InterruptedException ex) {
                        throw new java.io.InterruptedIOException();
                    }
                }
            }
        };
        ChangedOutside deaf = (ChangedOutside) ChangedOutside.of("gopls", dir.toFile(), new Ends(), stuck);
        deaf.write(frame("initialized", new JSONObject()));
        try {
            deaf.tell(List.of(change(dir.resolve("b.go"), 2)));
            deaf.tell(List.of(change(dir.resolve("b.go"), 2)));
        } finally {
            reads.countDown();
        }
        deaf.awaitSpoken();
    }

    /** A hundred of these are more than the 8 KB that a process's stream keeps, whatever the folder is called. */
    private static final String LONG_NAME = "f".repeat(100);

    /** A server that is a program of one thread: it reads, and it asks, and what it writes waits for a reader. */
    private static final class Pipes {

        private final java.io.PipedInputStream toServer = new java.io.PipedInputStream(4 * 1024);
        private final OutputStream stdin;

        Pipes() throws IOException {
            // as the one of a process is: who flushes it waits for who writes
            stdin = new java.io.BufferedOutputStream(new java.io.PipedOutputStream(toServer));
        }

        JSONObject next() throws IOException {
            StringBuilder header = new StringBuilder();
            while (header.indexOf("\r\n\r\n") < 0) {
                int b = toServer.read();
                if (b < 0) {
                    throw new IOException("ended");
                }
                header.append((char) b);
            }
            return new JSONObject(new String(toServer.readNBytes(DiagnosticsTap.contentLength(header.substring(0, header.indexOf("\r\n\r\n")))),
                    StandardCharsets.UTF_8));
        }
    }

    @Test
    @org.junit.jupiter.api.Timeout(60)
    @DisplayName("the client never waits for a word of ours: what it writes meanwhile lies until its turn, in its order")
    void theClientDoesNotWait() throws Exception {
        Pipes server = new Pipes();
        ChangedOutside client = (ChangedOutside) ChangedOutside.of("gopls", dir.toFile(), new Ends(), server.stdin);
        client.write(frame("initialized", new JSONObject()));
        List<ChangedOutside.Change> all = new ArrayList<>();
        for (int i = 0; i < 1_000; i++) {
            all.add(change(dir.resolve(LONG_NAME + i + ".go"), 2));
        }
        client.tell(all);
        assertThat(server.next().getString("method")).isEqualTo("initialized");
        atWork(server);
        Thread types = new Thread(() -> {
            try {
                for (int i = 0; i < 50; i++) {
                    client.write(opened("didOpen", "g" + i + ".go"));
                    client.flush();
                }
            } catch (IOException ex) {
                throw new java.io.UncheckedIOException(ex);
            }
        });
        types.start();
        types.join(10_000);
        boolean stuck = types.isAlive();
        int told = 0;
        List<String> typed = new ArrayList<>();
        while (told < 1_000 || typed.size() < 50) {
            JSONObject message = server.next();
            if (message.getString("method").equals(TOLD)) {
                told += message.getJSONObject("params").getJSONArray("changes").length();
                assertThat(typed.size()).as("the client's turn comes after one message of ours").isIn(0, 50);
                assertThat(told <= 100 || typed.size() == 50).isTrue();
            } else {
                String uri = message.getJSONObject("params").getJSONObject("textDocument").getString("uri");
                typed.add(uri.substring(uri.lastIndexOf('/') + 2));
            }
        }
        assertThat(stuck).as("it waited for a server that reads nothing").isFalse();
        assertThat(typed).isEqualTo(java.util.stream.IntStream.range(0, 50).mapToObj(i -> i + ".go").toList());
        client.write(frame("textDocument/didChange", new JSONObject()));
        client.flush();
        assertThat(server.next().getString("method")).as("and writes by itself again").isEqualTo("textDocument/didChange");
    }

    @Test
    @DisplayName("closed under our hands the stream is closed by our lane, and what our lane met is told to the client's next write")
    void theEnd() throws Exception {
        java.util.concurrent.CountDownLatch writes = new java.util.concurrent.CountDownLatch(1);
        java.util.concurrent.CountDownLatch goesOn = new java.util.concurrent.CountDownLatch(1);
        java.util.concurrent.atomic.AtomicInteger closed = new java.util.concurrent.atomic.AtomicInteger();
        OutputStream breaks = new OutputStream() {
            @Override
            public void write(int b) {
                // whole frames only
            }

            @Override
            public void write(byte[] b, int off, int len) throws IOException {
                if (new String(b, off, len, StandardCharsets.UTF_8).contains(TOLD)) {
                    writes.countDown();
                    try {
                        goesOn.await();
                    } catch (InterruptedException ex) {
                        throw new java.io.InterruptedIOException();
                    }
                    throw new IOException("Broken pipe");
                }
            }

            @Override
            public void close() {
                closed.incrementAndGet();
            }
        };
        ChangedOutside client = (ChangedOutside) ChangedOutside.of("gopls", dir.toFile(), new Ends(), breaks);
        client.write(frame("initialized", new JSONObject()));
        client.tell(List.of(change(dir.resolve("b.go"), 2)));
        writes.await();
        client.write(opened("didOpen", "a.go"));
        client.close();
        assertThat(closed).as("our lane holds it").hasValue(0);
        goesOn.countDown();
        client.awaitSpoken();
        assertThat(closed).hasValue(1);
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> client.write(opened("didClose", "a.go"))).hasMessage("Broken pipe");
    }

    @Test
    @DisplayName("Cargo is asked again only for a file that holds something else, and not twice in a moment")
    void cargoIsNotKeptAtWork(@TempDir Path elsewhere) throws Exception {
        ChangedOutside client = (ChangedOutside) ChangedOutside.of("rust-analyzer", dir.toFile(), new Ends(), server, 400);
        client.write(frame("initialized", new JSONObject()));
        client.awaitSpoken(); // else that look takes the change below, and sees no open file yet
        client.write(opened("didOpen", "main.rs"));
        Path made = Files.writeString(elsewhere.resolve("made.rs"), "// 1"); // where no watcher speaks as well;
        client.tell(List.of(change(made, 2)));
        client.awaitSpoken();
        assertThat(saves()).isEqualTo(1);
        client.tell(List.of(change(made, 2)));
        client.awaitSpoken();
        assertThat(saves()).as("a build script wrote the same again").isEqualTo(1);
        Files.writeString(made, "// 2");
        long from = System.nanoTime();
        client.tell(List.of(change(made, 2)));
        until("the check that was due", () -> saves() == 2);
        assertThat(System.nanoTime() - from).as("later, and not never").isGreaterThan(TimeUnit.MILLISECONDS.toNanos(50));
    }

    @Test
    @DisplayName("a file that was renamed by its case only is gone under the old name and new under the other")
    void theVeryName() throws Exception {
        Path now = Files.writeString(dir.resolve("case.ts"), "");
        Path was = dir.resolve("Case.ts"); // which a Mac and Windows would open
        Path kept = Files.writeString(dir.resolve("kept.ts"), "");
        assertThat(ChangedOutside.Folder.cameOf(List.of(was, now, kept, dir.resolve("gone/x.ts"), dir.resolve("note.txt")), now::equals))
                .containsExactly(change(was, 3), change(now, 1), change(kept, 2), change(dir.resolve("gone/x.ts"), 3));
    }

    @Test
    @DisplayName("two names that differ by their case are told as two, on Windows too, where they are one path")
    void twoNames() throws Exception {
        ChangedOutside client = (ChangedOutside) ChangedOutside.of("gopls", dir.toFile(), new Ends(), server);
        client.tell(List.of(change(dir.resolve("Case.go"), 3), change(dir.resolve("case.go"), 1)));
        client.write(frame("initialized", new JSONObject()));
        client.awaitSpoken();
        assertThat(changes()).containsExactly("3 Case.go", "1 case.go");
    }

    /** Nobody reads the server now, and its pipe of 4 KB is full of our first message. */
    private static void atWork(Pipes server) throws Exception {
        until("our lane is at work", () -> {
            try {
                return server.toServer.available() == 4 * 1024;
            } catch (IOException ex) {
                throw new java.io.UncheckedIOException(ex);
            }
        });
    }

    @Test
    @org.junit.jupiter.api.Timeout(60)
    @DisplayName("after the client's goodbye nothing more is told, though more was waiting")
    void goodbye() throws Exception {
        Pipes server = new Pipes();
        ChangedOutside client = (ChangedOutside) ChangedOutside.of("gopls", dir.toFile(), new Ends(), server.stdin);
        client.write(frame("initialized", new JSONObject()));
        List<ChangedOutside.Change> all = new ArrayList<>();
        for (int i = 0; i < 1_000; i++) {
            all.add(change(dir.resolve(LONG_NAME + i + ".go"), 2));
        }
        client.tell(all);
        assertThat(server.next().getString("method")).isEqualTo("initialized");
        atWork(server);
        client.write(frame("shutdown", new JSONObject()));
        assertThat(server.next().getString("method")).as("the one that was being written").isEqualTo(TOLD);
        assertThat(server.next().getString("method")).isEqualTo("shutdown");
        client.awaitSpoken();
        client.write(frame("exit", new JSONObject()));
        client.flush();
        assertThat(server.next().getString("method")).isEqualTo("exit");
    }
}
