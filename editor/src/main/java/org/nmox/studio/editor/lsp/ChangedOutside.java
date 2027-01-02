package org.nmox.studio.editor.lsp;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FilterOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.logging.Level;
import java.util.logging.Logger;
import org.json.JSONArray;
import org.json.JSONObject;
import org.nmox.studio.core.util.BoundedReads;
import org.nmox.studio.rack.engine.FileWatcher;
import org.openide.util.RequestProcessor;

/**
 * Tells a language server of the files that something else than this editor
 * wrote: a {@code git checkout}, a generator, an agent (ledger 201).
 *
 * <p>The platform's client says nothing of them, so what a server had
 * reported of an open file stayed after the other file had been mended, until
 * the person typed. What each server needs was measured
 * ({@code scripts/probes/servers-that-see}): most look again when they are
 * told ({@code workspace/didChangeWatchedFiles}), a few only when a file that
 * is open is called saved ({@link #WHEN_SAVED}), and some look by themselves,
 * which a word more does not disturb. The client does not announce that it
 * can be asked to watch, and that stays so: a server that is told it can
 * stops looking where no watcher of ours goes. Vue's server 2 and Solargraph
 * hear neither word, nor a key in the open file: their files have to be opened again.
 *
 * <p>It stands where the client writes, and passes every byte on, in whole
 * frames, so that a word of ours never lands inside one of the client's.
 * Nothing is said before the client has said {@code initialized}, nor after
 * {@code shutdown}. A file that is open in the server is left out, unless it
 * was deleted: for that one the client speaks.
 *
 * <p>The client never waits for a word of ours. It answers a server's
 * questions on the thread that reads the server, so a wait there would stop the
 * reading, and a server whose answers nobody reads stops reading too: a
 * checkout of two thousand files held such a pair for good. While our lane
 * writes, the client's frames are laid in {@link #later} and written by it,
 * between our messages, which are small.
 */
final class ChangedOutside extends FilterOutputStream {

    static final String METHOD = "workspace/didChangeWatchedFiles";

    /** How often the folder is looked at; a file written in place is seen every second time. */
    static final int LOOK_MILLIS = 1500;
    /** One message holds this many files at most, so that a key the person types gets its turn. */
    static final int TOGETHER = 100;
    /** Cargo is not asked more often than this: a build script that writes a source each time would keep it at work for good. */
    static final int BETWEEN_CHECKS = 20_000;
    private static final int MAX_HEADER = 8 * 1024;
    private static final int MAX_READ = 16 * 1024 * 1024;

    /** What a server reads of a project by these endings, and nothing that a running program writes all the time. */
    private static final Set<String> SOURCES = Set.of(
            "js", "mjs", "cjs", "jsx", "ts", "mts", "cts", "tsx", "vue", "svelte", "astro", "html", "htm", "css", "scss", "sass", "less",
            "json", "jsonc", "yaml", "yml", "toml", "xml", "graphql", "gql", "proto", "sql", "md", "mdx", "go", "mod", "sum", "work",
            "rs", "lock", "py", "pyi", "cfg", "ini", "rb", "rbs", "erb", "rake", "gemspec", "php", "phtml", "java", "kt", "kts", "scala", "sbt",
            "groovy", "gradle", "properties", "clj", "cljs", "cljc", "edn", "c", "h", "cc", "cpp", "cxx", "c++", "hh", "hpp", "hxx", "m", "mm",
            "cs", "csproj", "sln", "fs", "fsi", "fsx", "fsproj", "ex", "exs", "heex", "erl", "hrl", "gleam", "hs", "lhs", "cabal", "ml", "mli",
            "lua", "pl", "pm", "r", "jl", "nim", "nimble", "zig", "zon", "d", "v", "vsh", "odin", "cr", "dart", "swift", "adb", "ads", "gpr",
            "f90", "f95", "f03", "f08", "f", "for", "sh", "bash", "zsh", "tf", "tfvars", "sol", "vy", "move", "cairo", "rkt", "lisp", "janet");

    /**
     * The servers that look at the other files again only when one that is
     * open is saved, and what makes them: {@code clangd} parses its open files
     * again, and {@code rust-analyzer} runs {@code cargo check}, which is why
     * it is not asked for just any file.
     */
    static final Map<String, Set<String>> WHEN_SAVED = Map.of(
            "clangd", Set.of("c", "h", "cc", "cpp", "cxx", "c++", "hh", "hpp", "hxx", "m", "mm"),
            "lua-language-server", Set.of("lua"), "rust-analyzer", Set.of("rs", "toml", "lock"));

    private static final Logger LOG = Logger.getLogger(ChangedOutside.class.getName());

    private static final RequestProcessor LANE = new RequestProcessor("nmox-lsp-changed", 32, false, false);

    private final Set<String> whenSaved;
    private final int betweenSaves;
    /** What is to be said of which file. Guarded by itself, for the lock of the stream may be held while a server reads nothing. */
    private final Map<String, Change> waiting = new LinkedHashMap<>(); // by the written name: two that differ by case are one Path on Windows
    private final RequestProcessor.Task speak = LANE.create(this::speak);
    /** Files the client has open there, the newest last. */
    private final Set<String> open = new LinkedHashSet<>();
    private final ByteArrayOutputStream held = new ByteArrayOutputStream();
    /** How many held bytes make the frame whole; 0 while its header is not. */
    private int need;
    private boolean speaks;
    /** The client's frames can no longer be told apart: bytes pass, and nothing is said. */
    private boolean lost;
    /** Our lane writes, outside the lock; what the client has to say meanwhile lies in {@link #later}. */
    private boolean writing;
    private final Deque<byte[]> later = new ArrayDeque<>();
    /** What the client's next write is told, when our lane met it. */
    private IOException refused;
    private boolean closed;
    /** What a file that makes a server look again held when that was last seen. Our lane's alone, as the two below. */
    private final Map<Path, Integer> contents = new HashMap<>();
    private long savedAt;
    private boolean owesASave;

    private ChangedOutside(OutputStream toServer, String server, int betweenChecks) {
        super(toServer);
        whenSaved = WHEN_SAVED.getOrDefault(server, Set.of());
        betweenSaves = server.equals("rust-analyzer") ? betweenChecks : 0;
    }

    /** @return {@code toServer} itself for a server of no folder */
    static OutputStream of(String command, File dir, Process process, OutputStream toServer) {
        return of(command, dir, process, toServer, BETWEEN_CHECKS);
    }

    static OutputStream of(String command, File dir, Process process, OutputStream toServer, int betweenChecks) {
        if (dir == null) {
            return toServer;
        }
        ChangedOutside tells = new ChangedOutside(toServer, new File(command).getName(), betweenChecks);
        Folder.watch(dir, tells);
        process.onExit().thenRun(() -> Folder.leave(dir, tells));
        return tells;
    }

    // ---- what the client writes ---------------------------------------

    @Override
    public void write(int b) throws IOException {
        write(new byte[]{(byte) b}, 0, 1);
    }

    @Override
    public synchronized void write(byte[] b, int off, int len) throws IOException {
        if (refused != null) {
            throw refused;
        }
        if (lost) {
            pass(java.util.Arrays.copyOfRange(b, off, off + len));
            return;
        }
        held.write(b, off, len);
        while (held.size() > 0 && held.size() >= need) {
            byte[] buf = held.toByteArray();
            int blank = blankLine(buf);
            int length = blank < 0 ? 0 : DiagnosticsTap.contentLength(new String(buf, 0, blank, StandardCharsets.US_ASCII));
            if (length < 0 || blank < 0 && buf.length > MAX_HEADER) {
                lost = true;
                held.reset();
                pass(buf);
                return;
            }
            if (blank < 0) {
                return;
            }
            int end = blank + 4 + length;
            if (buf.length < end) {
                need = end;
                return;
            }
            need = 0;
            pass(java.util.Arrays.copyOf(buf, end));
            heard(buf, blank + 4, length);
            held.reset();
            held.write(buf, end, buf.length - end);
        }
    }

    private void pass(byte[] whole) throws IOException {
        if (writing) {
            later.add(whole);
        } else {
            out.write(whole);
        }
    }

    @Override
    public synchronized void flush() throws IOException {
        if (!writing) {
            out.flush(); // else our lane does, when it is through
        }
    }

    @Override
    public void close() throws IOException {
        synchronized (this) {
            speaks = false;
            closed = true;
            if (writing) {
                return; // our lane closes it, or the end of the server ends both
            }
        }
        out.close();
    }

    private static int blankLine(byte[] buf) {
        for (int i = 0; i + 3 < buf.length; i++) {
            if (buf[i] == '\r' && buf[i + 1] == '\n' && buf[i + 2] == '\r' && buf[i + 3] == '\n') {
                return i;
            }
        }
        return -1;
    }

    private void heard(byte[] buf, int from, int length) {
        if (length > MAX_READ) {
            return;
        }
        String body = new String(buf, from, length, StandardCharsets.UTF_8);
        if (!body.contains("\"initialized\"") && !body.contains("\"shutdown\"") && !body.contains("/didOpen\"") && !body.contains("/didClose\"")) {
            return;
        }
        JSONObject message;
        try {
            message = new JSONObject(body);
        } catch (RuntimeException notJson) {
            return;
        }
        JSONObject params = message.optJSONObject("params");
        JSONObject document = params == null ? null : params.optJSONObject("textDocument");
        String uri = document == null ? "" : document.optString("uri");
        switch (message.optString("method")) {
            case "initialized" -> {
                speaks = true;
                speak.schedule(0); // of what changed while the server was greeted
            }
            case "shutdown" -> speaks = false;
            case "textDocument/didOpen" -> {
                open.remove(uri);
                open.add(uri);
            }
            case "textDocument/didClose" -> open.remove(uri);
            default -> {
                // it only holds the word
            }
        }
    }

    // ---- what is said to the server -----------------------------------

    /** A file of the folder and what happened to it, as the protocol counts it. */
    record Change(Path file, int type) {

        static final int CREATED = 1;
        static final int CHANGED = 2;
        static final int DELETED = 3;
    }

    /** Takes note and comes back at once: a server that reads nothing must not keep the others from hearing. */
    void tell(List<Change> changes) {
        synchronized (waiting) {
            for (Change change : changes) {
                // new to the server as long as it was not told of it
                waiting.merge(change.file().toString(), change,
                        (before, now) -> before.type() == Change.CREATED && now.type() == Change.CHANGED ? before : now);
            }
        }
        speak.schedule(0);
    }

    /** For tests: what was to be said has been. */
    void awaitSpoken() {
        speak.waitFinished();
    }

    private void speak() {
        List<String> openThere;
        synchronized (this) {
            if (!speaks || lost || closed) {
                return; // what is there is kept until it may
            }
            openThere = List.copyOf(open);
            writing = true;
        }
        try {
            speakOf(openThere);
        } catch (IOException ended) {
            LOG.log(Level.FINE, "a server that has ended is told nothing", ended);
            synchronized (this) {
                refused = ended;
            }
        } finally {
            handBack();
        }
    }

    private void speakOf(List<String> openThere) throws IOException {
        List<Change> changes = new ArrayList<>();
        synchronized (waiting) {
            changes.addAll(waiting.values());
            waiting.clear();
        }
        Set<Path> spoken = new HashSet<>();
        for (String uri : openThere) {
            try {
                spoken.add(Path.of(java.net.URI.create(uri)));
            } catch (RuntimeException notAFile) {
                // an address of something else
            }
        }
        List<Change> others = changes.stream().filter(change -> change.type() == Change.DELETED || !spoken.contains(change.file())).toList();
        for (int from = 0; from < others.size(); from += TOGETHER) {
            JSONArray files = new JSONArray();
            for (Change change : others.subList(from, Math.min(others.size(), from + TOGETHER))) {
                files.put(new JSONObject().put("uri", change.file().toUri().toString()).put("type", change.type()));
            }
            say(METHOD, new JSONObject().put("changes", files));
            theClientsTurn();
            synchronized (this) {
                if (!speaks) {
                    return; // the client said goodbye between two of them
                }
            }
        }
        for (Change change : others) {
            owesASave |= whenSaved.contains(ending(change.file())) && isNew(change.file());
        }
        long early = savedAt == 0 ? 0 : betweenSaves - (System.nanoTime() - savedAt) / 1_000_000;
        if (!owesASave || openThere.isEmpty()) {
            owesASave = false; // the next file that is opened is read as it is
        } else if (early > 0) {
            speak.schedule((int) early);
        } else {
            owesASave = false;
            savedAt = System.nanoTime();
            say("textDocument/didSave", new JSONObject().put("textDocument",
                    new JSONObject().put("uri", openThere.get(openThere.size() - 1))));
        }
    }

    /** Whether it holds something else than when it was last seen: what Cargo runs may write a source again as it was. */
    private boolean isNew(Path file) {
        int now;
        try {
            now = BoundedReads.read(file).hashCode();
        } catch (BoundedReads.TooLarge nobodyCompares) {
            return true;
        } catch (IOException gone) {
            now = 0;
        }
        Integer before = contents.put(file, now);
        return before == null || before != now;
    }

    /** Writes what the client laid down while our lane wrote. */
    private void theClientsTurn() throws IOException {
        for (;;) {
            byte[] next;
            synchronized (this) {
                next = later.poll();
            }
            if (next == null) {
                out.flush();
                return;
            }
            out.write(next);
        }
    }

    /** The client writes by itself again, after the last of what it laid down. */
    private void handBack() {
        for (;;) {
            try {
                theClientsTurn();
            } catch (IOException ended) {
                synchronized (this) {
                    refused = ended;
                    later.clear();
                }
            }
            boolean close;
            synchronized (this) {
                if (!later.isEmpty()) {
                    continue;
                }
                writing = false;
                close = closed;
            }
            if (close) {
                try {
                    out.close();
                } catch (IOException ended) {
                    LOG.log(Level.FINE, "a server that has ended", ended);
                }
            }
            return;
        }
    }

    private void say(String method, JSONObject params) throws IOException {
        out.write(ServerHello.frame(new JSONObject().put("jsonrpc", "2.0").put("method", method).put("params", params)));
    }

    static String ending(Path file) {
        String name = file.getFileName().toString();
        return name.substring(name.lastIndexOf('.') + 1).toLowerCase(Locale.ROOT);
    }

    /** Whether a server could care: a source, a setting, or a name without an ending such as {@code Gemfile}. */
    static boolean isSource(Path file) {
        return SOURCES.contains(ending(file)) || file.getFileName().toString().indexOf('.') <= 0;
    }

    // ---- who watches --------------------------------------------------

    /** One watcher for a folder, however many servers it has; it ends with the last of them. */
    static final class Folder {

        private static final Map<File, Folder> ALL = new HashMap<>();

        private final Set<ChangedOutside> servers = new LinkedHashSet<>();
        private final FileWatcher watcher;

        private Folder(File dir) {
            FileWatcher[] self = new FileWatcher[1];
            self[0] = new FileWatcher(dir, LOOK_MILLIS, null, paths -> changed(self[0], paths)).contentEvery(2);
            watcher = self[0];
        }

        static void watch(File dir, ChangedOutside server) {
            synchronized (ALL) {
                Folder folder = ALL.computeIfAbsent(dir, Folder::new);
                folder.servers.add(server);
                folder.watcher.start();
            }
        }

        static void leave(File dir, ChangedOutside server) {
            synchronized (ALL) {
                Folder folder = ALL.get(dir);
                if (folder != null && folder.servers.remove(server) && folder.servers.isEmpty()) {
                    folder.watcher.stop();
                    ALL.remove(dir);
                }
            }
        }

        /**
         * Under that very name: a Mac and Windows find {@code Case.ts} after it
         * became {@code case.ts}. Each folder is listed once, for a Mac lists
         * every folder on the way to tell the true name of one file.
         */
        private static boolean isThere(Path file, Map<Path, Set<String>> names) {
            return names.computeIfAbsent(file.getParent(), dir -> {
                String[] held = dir.toFile().list();
                return held == null ? Set.of() : Set.of(held);
            }).contains(file.getFileName().toString());
        }

        /** What came of the files that a look at the folder found different. */
        static List<Change> cameOf(List<Path> paths, java.util.function.Predicate<Path> appeared) {
            Map<Path, Set<String>> names = new HashMap<>();
            Set<String> seen = new HashSet<>();
            return paths.stream().filter(path -> seen.add(path.toString())).filter(ChangedOutside::isSource)
                    .filter(path -> !path.toFile().isDirectory())
                    .map(path -> new Change(path, !isThere(path, names) ? Change.DELETED
                            : appeared.test(path) ? Change.CREATED : Change.CHANGED)).toList();
        }

        private void changed(FileWatcher watcher, List<Path> paths) {
            List<Change> changes = cameOf(paths, watcher::appeared);
            if (changes.isEmpty()) {
                return;
            }
            List<ChangedOutside> told;
            synchronized (ALL) {
                told = List.copyOf(servers);
            }
            for (ChangedOutside server : told) {
                server.tell(changes);
            }
        }
    }
}
