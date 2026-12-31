package org.nmox.studio.editor.debug.dap;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.io.TempDir;

import org.nmox.studio.core.process.ProcessSupport;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/**
 * The recon transcript as a permanent regression test: the REAL vendored
 * js-debug adapter, a real node debuggee, and this test playing the
 * NetBeans client through the proxy. If js-debug's multi-session protocol
 * shifts under us on a version bump, this is the test that says so.
 */
@Timeout(120)
class RealJsDebugIntegrationTest {

    /** The vendored adapter, straight from the module's release dir. */
    private static final File SERVER_JS = new File(
            "src/main/release/jsdebug/js-debug/src/dapDebugServer.js").getAbsoluteFile();

    private JsDebugServer server;
    private DapProxy proxy;

    @AfterEach
    void tearDown() {
        if (proxy != null) {
            proxy.close();
        }
        if (server != null) {
            server.stop();
        }
    }

    @Test
    @DisplayName("a browser that never comes is said, in the adapter's own words")
    @org.junit.jupiter.api.condition.DisabledOnOs(value = org.junit.jupiter.api.condition.OS.WINDOWS,
            disabledReason = "the browser that never comes is a shell script")
    void aBrowserThatNeverComes(@TempDir Path dir) throws Exception {
        assumeTrue(nodePresent(), "node not installed");
        Path browser = Files.writeString(dir.resolve("chrome"), "#!/bin/sh\nexec sleep 60\n");
        assertThat(browser.toFile().setExecutable(true)).isTrue();
        java.util.concurrent.CompletableFuture<String> why = new java.util.concurrent.CompletableFuture<>();
        server = JsDebugServer.start(SERVER_JS, (java.io.File) null);
        proxy = DapProxy.start(server.port(), () -> { });
        proxy.onRefused(answered -> why.complete(answered + server.lastError()));
        Client nb = new Client(proxy.clientInput(), proxy.clientOutput());
        nb.request("initialize", new JSONObject().put("clientID", "test").put("adapterID", "test")
                .put("pathFormat", "path").put("linesStartAt1", true).put("columnsStartAt1", true));
        nb.awaitResponse("initialize");
        nb.request("launch", new JSONObject().put("type", "pwa-chrome").put("request", "launch").put("name", "none")
                .put("url", "http://127.0.0.1:1/").put("webRoot", dir.toString())
                .put("runtimeExecutable", browser.toString()).put("userDataDir", dir.resolve("profile").toString())
                .put("timeout", 1_000));
        nb.awaitEvent("initialized");
        nb.request("configurationDone", new JSONObject());

        assertThat(why.get(30, java.util.concurrent.TimeUnit.SECONDS)).contains("Unable to launch browser");
    }

    @Test
    @DisplayName("a quick program's output, args and env reach the client through the real adapter (3.1.0)")
    void argsAndEnvReachTheProgram(@TempDir Path dir) throws Exception {
        assumeTrue(nodePresent(), "node not installed");
        Path probe = dir.resolve("probe.js");
        Files.writeString(probe, """
                console.log('ARGS=' + process.argv.slice(2).join('|') + ' ENV=' + process.env.NMOX_PROBE);
                """, StandardCharsets.UTF_8);

        server = JsDebugServer.start(SERVER_JS, (java.io.File) null);
        proxy = DapProxy.start(server.port(), () -> { });
        Client nb = new Client(proxy.clientInput(), proxy.clientOutput());
        nb.request("initialize", new JSONObject()
                .put("clientID", "test").put("adapterID", "test")
                .put("pathFormat", "path")
                .put("linesStartAt1", true).put("columnsStartAt1", true));
        nb.awaitResponse("initialize");

        // the exact request DapDebugAction sends. The program prints and exits
        // at once: with js-debug's default output capture its line never
        // reached the client (walked in 3.1.0 - Debug on hello.js showed
        // only the command line), so this also holds outputCapture: std.
        // cwd is not dir, for the Windows @TempDir reason given below.
        java.util.Map<String, Object> launch = org.nmox.studio.editor.debug.DapDebugAction.nodeLaunchRequest(
                probe.toFile(), SERVER_JS.getParentFile(),
                java.util.List.of("--port", "3000", "two words"), java.util.Map.of("NMOX_PROBE", "yes"));
        nb.request("launch", new JSONObject(launch));
        nb.awaitEvent("initialized");
        nb.request("configurationDone", new JSONObject());

        JSONObject out = nb.awaitOutput("ARGS=");
        assertThat(out.getJSONObject("body").getString("output"))
                .contains("ARGS=--port|3000|two words ENV=yes");
    }

    @Test
    @DisplayName("breakpoint in a node script: verified, hit, stack visible, continues to exit")
    void shouldHitBreakpointEndToEnd(@TempDir Path dir) throws Exception {
        assumeTrue(nodePresent(), "node not installed");
        assertThat(SERVER_JS).as("vendored adapter present").exists();

        Path hello = dir.resolve("hello.js");
        Files.writeString(hello, """
                const greeting = 'hello';
                const target = 'world';
                console.log(greeting + ' ' + target);
                console.log('done');
                """, StandardCharsets.UTF_8);

        server = JsDebugServer.start(SERVER_JS, (java.io.File) null);
        proxy = DapProxy.start(server.port(), () -> { });
        Client nb = new Client(proxy.clientInput(), proxy.clientOutput());

        nb.request("initialize", new JSONObject()
                .put("clientID", "test").put("adapterID", "test")
                .put("pathFormat", "path")
                .put("linesStartAt1", true).put("columnsStartAt1", true));
        nb.awaitResponse("initialize");

        nb.request("launch", new JSONObject()
                .put("type", "pwa-node").put("request", "launch")
                .put("name", "hello.js")
                .put("program", hello.toAbsolutePath().toString())
                // NOT dir: whatever js-debug spawns inherits this cwd, and on
                // Windows a process's cwd handle blocks the directory's
                // deletion — @TempDir cleanup lost that race twice on CI
                // (files inside deleted fine, the ROOT stayed locked). A
                // durable cwd keeps the temp dir deletable no matter what
                // outlives the session by a beat.
                .put("cwd", SERVER_JS.getParentFile().getAbsolutePath())
                .put("console", "internalConsole")
                .put("autoAttachChildProcesses", false));

        nb.awaitEvent("initialized");
        nb.request("setBreakpoints", new JSONObject()
                .put("source", new JSONObject()
                        .put("path", hello.toAbsolutePath().toString()))
                .put("breakpoints", new JSONArray()
                        .put(new JSONObject().put("line", 3))));
        nb.awaitResponse("setBreakpoints");
        nb.request("configurationDone", new JSONObject());

        // the child session spins up behind the proxy; the stop arrives flat
        JSONObject stopped = nb.awaitEvent("stopped");
        assertThat(stopped.getJSONObject("body").getString("reason"))
                .isEqualTo("breakpoint");
        int threadId = stopped.getJSONObject("body").getInt("threadId");

        nb.request("stackTrace", new JSONObject().put("threadId", threadId));
        JSONObject stack = nb.awaitResponse("stackTrace");
        JSONObject topFrame = stack.getJSONObject("body")
                .getJSONArray("stackFrames").getJSONObject(0);
        assertThat(topFrame.getInt("line")).isEqualTo(3);

        nb.request("continue", new JSONObject().put("threadId", threadId));
        nb.awaitEvent("terminated");
    }

    @Test
    @DisplayName("a forked child process and a worker thread each get their own session and hit their breakpoints")
    void shouldDebugChildProcessesAndWorkersAsSessions(@TempDir Path tmp) throws Exception {
        assumeTrue(nodePresent(), "node not installed");
        assertThat(SERVER_JS).as("vendored adapter present").exists();
        // toRealPath: macOS hands @TempDir a /var symlink but js-debug reports
        // canonical /private/var paths back — compare like for like
        Path dir = tmp.toRealPath();

        // the ledger-25 shape: the program forks a child, then starts a worker
        Path parent = dir.resolve("parent.js");
        Path child = dir.resolve("child.js");
        Path worker = dir.resolve("worker.js");
        Files.writeString(parent, """
                const { fork } = require('child_process');
                const { Worker } = require('worker_threads');
                const c = fork(__dirname + '/child.js');
                c.on('exit', () => {
                  const w = new Worker(__dirname + '/worker.js');
                  w.on('exit', () => console.log('all done'));
                });
                """, StandardCharsets.UTF_8);
        Files.writeString(child, """
                const x = 1;
                console.log('child', x);
                """, StandardCharsets.UTF_8);
        Files.writeString(worker, """
                const y = 2;
                console.log('worker', y);
                """, StandardCharsets.UTF_8);

        server = JsDebugServer.start(SERVER_JS, (java.io.File) null);
        proxy = DapProxy.start(server.port(), () -> { });
        // every session's breakpoint wishes — the platform sets the SAME
        // breakpoints on every session from its one Breakpoints window
        List<Path> breakpointFiles = List.of(parent, child, worker);
        Map<Path, Integer> breakpointLines = Map.of(parent, 3, child, 2, worker, 2);
        BlockingQueue<String> hits = new LinkedBlockingQueue<>();

        Client nb = new Client(proxy.clientInput(), proxy.clientOutput());
        nb.request("initialize", new JSONObject()
                .put("clientID", "test").put("adapterID", "test")
                .put("pathFormat", "path")
                .put("linesStartAt1", true).put("columnsStartAt1", true));
        nb.awaitResponse("initialize");
        nb.request("launch", new JSONObject()
                .put("type", "pwa-node").put("request", "launch")
                .put("name", "parent.js")
                .put("program", parent.toAbsolutePath().toString())
                .put("cwd", SERVER_JS.getParentFile().getAbsolutePath())
                .put("console", "internalConsole"));
        nb.awaitEvent("initialized");
        for (Path f : breakpointFiles) {
            nb.request("setBreakpoints", breakpoints(f, breakpointLines.get(f)));
            nb.awaitResponse("setBreakpoints");
        }
        nb.request("configurationDone", new JSONObject());

        // the flat session stops in parent.js like before …
        JSONObject stopped = nb.awaitEvent("stopped");
        int threadId = stopped.getJSONObject("body").getInt("threadId");
        nb.request("stackTrace", new JSONObject().put("threadId", threadId));
        JSONObject top = nb.awaitResponse("stackTrace").getJSONObject("body")
                .getJSONArray("stackFrames").getJSONObject(0);
        assertThat(ReportedPaths.of(top)).isEqualTo(parent.toAbsolutePath().toString());
        nb.request("continue", new JSONObject().put("threadId", threadId));

        // … then the fork asks for a second session, the way the platform
        // answers attachedChildSession: dial the port, initialize, bare attach
        JSONObject offer = nb.awaitRequest("attachedChildSession");
        nb.answer(offer);
        String childName = offer.getJSONObject("arguments").getJSONObject("config").getString("name");
        assertThat(childName).contains("child.js");
        new PlatformChildSession(offeredPort(offer), breakpointFiles, breakpointLines, hits);
        assertThat(hits.poll(60, TimeUnit.SECONDS)).as("the child's breakpoint hit in its own session")
                .isEqualTo(child.toAbsolutePath() + ":2");

        // the worker is started by parent.js (after the child exits), so
        // js-debug raises it on the PROGRAM's link — the flat root session —
        // not on the child's; the grandchild shape is pinned in DapProxyTest
        JSONObject workerOffer = nb.awaitRequest("attachedChildSession");
        nb.answer(workerOffer);
        assertThat(workerOffer.getJSONObject("arguments").getJSONObject("config").getString("name")).contains("worker");
        new PlatformChildSession(offeredPort(workerOffer), breakpointFiles, breakpointLines, hits);
        assertThat(hits.poll(60, TimeUnit.SECONDS)).as("the worker's breakpoint hit in its own session")
                .isEqualTo(worker.toAbsolutePath() + ":2");

        nb.awaitEvent("terminated");
    }

    /* ------------------------------------------- what a launch.json can ask for */

    /** A session opened and initialized, the way every test here begins. */
    private Client open() throws Exception {
        server = JsDebugServer.start(SERVER_JS, (java.io.File) null);
        proxy = DapProxy.start(server.port(), () -> { });
        Client nb = new Client(proxy.clientInput(), proxy.clientOutput());
        nb.request("initialize", new JSONObject()
                .put("clientID", "test").put("adapterID", "test")
                .put("pathFormat", "path")
                .put("linesStartAt1", true).put("columnsStartAt1", true));
        nb.awaitResponse("initialize");
        return nb;
    }

    /**
     * A project folder under this module's {@code target}, not a {@code
     * @TempDir}: these launches run IN the folder (a runtime is looked for
     * under it, {@code npm run} reads its package.json), and on Windows a
     * process's working directory cannot be deleted while it lives — the
     * reason every other test here keeps its cwd out of the temp dir.
     */
    private static Path workspace(String name) throws IOException {
        return Files.createDirectories(Path.of("target", "real-jsdebug", name + "-" + System.nanoTime())
                .toAbsolutePath()).toRealPath();
    }

    @Test
    @DisplayName("runtimeArgs reach node itself, ahead of the program and its own args — the exact request, the real adapter")
    void runtimeArgsReachTheRuntime(@TempDir Path dir) throws Exception {
        assumeTrue(nodePresent(), "node not installed");
        Path probe = dir.resolve("probe.js");
        Files.writeString(probe, """
                console.log('EXEC=' + process.execArgv.join('|') + ' ARGS=' + process.argv.slice(2).join('|'));
                """, StandardCharsets.UTF_8);

        Client nb = open();
        nb.request("launch", new JSONObject(org.nmox.studio.editor.debug.DapDebugAction.nodeLaunchRequest(
                "probe", probe.toFile(), SERVER_JS.getParentFile(), List.of("after"), Map.of(),
                null, List.of("--stack-trace-limit=7"), SERVER_JS.getParentFile())));
        nb.awaitEvent("initialized");
        nb.request("configurationDone", new JSONObject());

        // the adapter adds flags of its own on a newer Node
        // (--experimental-network-inspection on 24): the runtimeArgs are
        // among the runtime's arguments, not necessarily the only ones
        String out = nb.awaitOutput("EXEC=").getJSONObject("body").getString("output").strip();
        String exec = out.substring("EXEC=".length(), out.indexOf(" ARGS="));
        assertThat(exec.split("\\|")).contains("--stack-trace-limit=7");
        assertThat(out).endsWith("ARGS=after");
    }

    @Test
    @DisplayName("a runtime named without a path is found in the workspace's node_modules/.bin, as under VS Code")
    void bareRuntimeIsFoundInNodeModulesBin() throws Exception {
        assumeTrue(nodePresent(), "node not installed");
        Path dir = workspace("bare-runtime");
        Path runtime = Files.createDirectories(dir.resolve("node_modules/.bin")).resolve("nmox-standin-runtime");
        Files.writeString(runtime, "#!/bin/sh\nNMOX_STANDIN=ran\nexport NMOX_STANDIN\nexec node \"$@\"\n", StandardCharsets.UTF_8);
        if (org.openide.util.BaseUtilities.isWindows()) {
            // npm leaves the script there too, and beside it the batch file that can be started
            Files.writeString(runtime.resolveSibling("nmox-standin-runtime.cmd"), "@SET NMOX_STANDIN=ran\r\n@node %*\r\n", StandardCharsets.UTF_8);
        } else {
            assertThat(runtime.toFile().setExecutable(true)).isTrue();
        }
        Path probe = dir.resolve("probe.js");
        Files.writeString(probe, "console.log('STANDIN=' + process.env.NMOX_STANDIN);\n", StandardCharsets.UTF_8);

        Client nb = open();
        nb.request("launch", new JSONObject(org.nmox.studio.editor.debug.DapDebugAction.nodeLaunchRequest(
                "probe", probe.toFile(), dir.toFile(), List.of(), Map.of(),
                "nmox-standin-runtime", List.of(), dir.toFile())));
        nb.awaitEvent("initialized");
        nb.request("configurationDone", new JSONObject());

        assertThat(nb.awaitOutput("STANDIN=").getJSONObject("body").getString("output"))
                .as("the program ran under the runtime the workspace carries, not under plain node")
                .contains("STANDIN=ran");
    }

    @Test
    @DisplayName("a runtime that is the whole command (npm run dev): the script it runs gets a session and hits its breakpoint")
    void npmRunDevDebugsTheScriptItRuns() throws Exception {
        assumeTrue(nodePresent(), "node not installed");
        assumeTrue(npmPresent(), "npm not installed");
        Path dir = workspace("npm-run-dev");
        Files.writeString(dir.resolve("package.json"),
                "{\"name\":\"nmox-probe\",\"private\":true,\"scripts\":{\"dev\":\"node server.js\"}}\n",
                StandardCharsets.UTF_8);
        Path script = dir.resolve("server.js");
        Files.writeString(script, """
                const mode = process.env.NMOX_PROBE;
                console.log('DEV=' + mode);
                """, StandardCharsets.UTF_8);
        List<Path> files = List.of(script);
        Map<Path, Integer> lines = Map.of(script, 2);
        BlockingQueue<String> hits = new LinkedBlockingQueue<>();

        Client nb = open();
        // no program: the runtime and its arguments are the command
        nb.request("launch", new JSONObject(org.nmox.studio.editor.debug.DapDebugAction.nodeLaunchRequest(
                "npm run dev", null, dir.toFile(), List.of(), Map.of("NMOX_PROBE", "yes"),
                "npm", List.of("run", "dev"), dir.toFile())));
        nb.awaitEvent("initialized");
        nb.request("setBreakpoints", breakpoints(script, 2));
        nb.awaitResponse("setBreakpoints");
        nb.request("configurationDone", new JSONObject());

        // npm itself is the first target — the flat session — and the script
        // it starts is offered as a session of its own, like any child process
        JSONObject offer = nb.awaitRequest("attachedChildSession");
        nb.answer(offer);
        assertThat(offer.getJSONObject("arguments").getJSONObject("config").getString("name")).contains("server.js");
        new PlatformChildSession(offeredPort(offer), files, lines, hits);
        assertThat(hits.poll(60, TimeUnit.SECONDS)).as("the script's breakpoint hit in its own session")
                .isEqualTo(script.toAbsolutePath() + ":2");
        assertThat(nb.awaitOutput("DEV=").getJSONObject("body").getString("output"))
                .as("and the configuration's env reached it through npm").contains("DEV=yes");
        nb.awaitEvent("terminated");
    }

    @Test
    @DisplayName("attach: a node already running with its inspector open is attached to, stops at a breakpoint, and is left running")
    void attachesToARunningNodeAndLeavesItRunning() throws Exception {
        assumeTrue(nodePresent(), "node not installed");
        Path dir = workspace("attach");
        Path script = dir.resolve("loop.js");
        Files.writeString(script, """
                let n = 0;
                setInterval(() => {
                  n++;
                  console.log('tick ' + n);
                }, 200);
                """, StandardCharsets.UTF_8);

        // the user's own process: started before the debugger, by someone else
        ProcessBuilder pb = ProcessSupport.builder(List.of("node", "--inspect-brk=0", script.toString()));
        pb.directory(SERVER_JS.getParentFile());
        pb.redirectOutput(ProcessBuilder.Redirect.DISCARD);
        Process node = pb.start();
        try {
            int port = inspectorPort(node);
            assertThat(org.nmox.studio.editor.debug.DapDebugAction.listening("localhost", port))
                    .as("the question the launcher asks before it spawns an adapter").isTrue();

            Client nb = open();
            // the address the launcher hands over: the loopback that answered
            nb.request("attach", new JSONObject(org.nmox.studio.editor.debug.DapDebugAction.nodeAttachRequest(
                    "Attach", org.nmox.studio.editor.debug.DapDebugAction.answeringAddress("localhost", port),
                    port, SERVER_JS.getParentFile())));
            nb.awaitEvent("initialized");
            nb.request("setBreakpoints", breakpoints(script, 4));
            nb.awaitResponse("setBreakpoints");
            nb.request("configurationDone", new JSONObject());

            // an --inspect-brk process may first report its wait at the
            // entry; whatever stops come before, the breakpoint's is the one
            JSONObject stopped;
            try {
                stopped = nb.awaitEvent("stopped");
            } catch (AssertionError none) {
                // the macOS lane (Node 24.20) once saw the thread exit right after the
                // breakpoint verified: say what became of the program, not only the frames
                throw new AssertionError("no stop; program alive=" + node.isAlive()
                        + (node.isAlive() ? "" : " exit=" + node.exitValue())
                        + " stderr=" + NODE_STDERR, none);
            }
            while (!"breakpoint".equals(stopped.getJSONObject("body").optString("reason"))) {
                nb.request("continue", new JSONObject().put("threadId", stopped.getJSONObject("body").getInt("threadId")));
                stopped = nb.awaitEvent("stopped");
            }
            int threadId = stopped.getJSONObject("body").getInt("threadId");
            nb.request("stackTrace", new JSONObject().put("threadId", threadId));
            JSONObject top = nb.awaitResponse("stackTrace").getJSONObject("body")
                    .getJSONArray("stackFrames").getJSONObject(0);
            assertThat(top.getInt("line")).isEqualTo(4);
            assertThat(ReportedPaths.of(top)).isEqualTo(script.toString());

            // ending the session ends the SESSION: the program was the
            // user's before the debugger came and is still theirs after
            nb.request("disconnect", new JSONObject());
            // js-debug ends a detached session with "terminated" here; on the macOS
            // runner (Node 24.20) it said only that the thread exited (PR 848). Either
            // is the end of the SESSION; the law is what happens to the program
            nb.await(f -> "event".equals(f.optString("type"))
                    && ("terminated".equals(f.optString("event"))
                        || "thread".equals(f.optString("event"))
                            && "exited".equals(f.optJSONObject("body") == null ? null
                                    : f.optJSONObject("body").optString("reason"))));
            proxy.close();
            server.stop();
            assertThat(node.isAlive()).as("an attached program outlives the debugger that attached to it").isTrue();
        } finally {
            ProcessSupport.killTreeAndWait(node, java.time.Duration.ofSeconds(5));
        }
    }

    /** What the attached program printed on stderr, kept so a failure can say why the program went away. */
    private static final List<String> NODE_STDERR = new java.util.concurrent.CopyOnWriteArrayList<>();

    /** The port node's inspector chose ({@code --inspect-brk=0}), read from the line it prints on stderr. */
    private static int inspectorPort(Process node) throws Exception {
        NODE_STDERR.clear();
        BlockingQueue<Integer> found = new LinkedBlockingQueue<>();
        Thread reader = new Thread(() -> {
            java.util.regex.Pattern listening = java.util.regex.Pattern.compile("ws://[^/]*:(\\d+)/");
            try (java.io.BufferedReader err = new java.io.BufferedReader(new java.io.InputStreamReader(
                    node.getErrorStream(), StandardCharsets.UTF_8))) {
                String line;
                // read to the end: a full stderr pipe would stall the program
                while ((line = err.readLine()) != null) {
                    if (NODE_STDERR.size() < 200) {
                        NODE_STDERR.add(line);
                    }
                    java.util.regex.Matcher m = listening.matcher(line);
                    if (m.find()) {
                        found.add(Integer.parseInt(m.group(1)));
                    }
                }
            } catch (IOException ended) {
                // the process is gone
            }
        }, "test-node-stderr");
        reader.setDaemon(true);
        reader.start();
        Integer port = found.poll(30, TimeUnit.SECONDS);
        assertThat(port).as("node printed where its inspector listens").isNotNull();
        return port;
    }

    private static boolean npmPresent() {
        try {
            return ProcessSupport.runBounded(
                    java.util.List.of("npm", "--version"), null,
                    java.time.Duration.ofSeconds(20)).ok();
        } catch (IOException ex) {
            return false;
        }
    }

    private static JSONObject breakpoints(Path file, int line) {
        return new JSONObject()
                .put("source", new JSONObject().put("path", file.toAbsolutePath().toString()))
                .put("breakpoints", new JSONArray().put(new JSONObject().put("line", line)));
    }

    private static int offeredPort(JSONObject offer) {
        return Integer.parseInt(offer.getJSONObject("arguments").getJSONObject("config")
                .getString("__jsDebugChildServer"));
    }

    /**
     * What {@code DAPDebugger.attachedChildSession} does, sans UI: dial the
     * offered port, initialize, send a bare attach, set the shared
     * breakpoints on initialized, configurationDone, and on every stop read
     * the top frame then continue. Reports each hit as {@code path:line}.
     */
    private static final class PlatformChildSession {
        private final Client client;

        PlatformChildSession(int port, List<Path> files, Map<Path, Integer> lines,
                BlockingQueue<String> hits) throws IOException {
            java.net.Socket socket = new java.net.Socket(java.net.InetAddress.getLoopbackAddress(), port);
            client = new Client(socket.getInputStream(), socket.getOutputStream());
            Thread driver = new Thread(() -> {
                try {
                    client.request("initialize", new JSONObject().put("clientID", "nb").put("adapterID", "nb")
                            .put("pathFormat", "path").put("linesStartAt1", true).put("columnsStartAt1", true));
                    client.awaitResponse("initialize");
                    client.request("attach", null);
                    client.awaitEvent("initialized");
                    for (Path f : files) {
                        client.request("setBreakpoints", breakpoints(f, lines.get(f)));
                        client.awaitResponse("setBreakpoints");
                    }
                    client.request("configurationDone", new JSONObject());
                    JSONObject stopped = client.awaitEvent("stopped");
                    int thread = stopped.getJSONObject("body").getInt("threadId");
                    JSONObject top = topFrame(thread);
                    // Under npm on Windows the adapter's own pause at a script's
                    // first line reaches the client in about one start of three
                    // (20 of 60 measured, none of 30 on a Mac: tech-debt 156).
                    // That one stop, which names no breakpoint, is gone past
                    if (org.openide.util.BaseUtilities.isWindows() && top.getInt("line") == 1
                            && "pause".equals(stopped.getJSONObject("body").optString("reason"))) {
                        client.request("continue", new JSONObject().put("threadId", thread));
                        client.awaitEvent("stopped");
                        top = topFrame(thread);
                    }
                    hits.add(ReportedPaths.of(top) + ":" + top.getInt("line"));
                    client.request("continue", new JSONObject().put("threadId", thread));
                } catch (IOException | InterruptedException | RuntimeException | AssertionError ex) {
                    hits.add("FAILED: " + ex);
                }
            }, "test-platform-child-session");
            driver.setDaemon(true);
            driver.start();
        }

        private JSONObject topFrame(int thread) throws IOException, InterruptedException {
            client.request("stackTrace", new JSONObject().put("threadId", thread));
            return client.awaitResponse("stackTrace").getJSONObject("body").getJSONArray("stackFrames").getJSONObject(0);
        }

        JSONObject awaitRequest(String command) throws InterruptedException {
            return client.awaitRequest(command);
        }

        void answer(JSONObject request) throws IOException {
            client.answer(request);
        }
    }

    private static boolean nodePresent() {
        try {
            return ProcessSupport.runBounded(
                    java.util.List.of("node", "--version"), null,
                    java.time.Duration.ofSeconds(10)).ok();
        } catch (IOException ex) {
            return false;
        }
    }

    /** Minimal DAP client — what DAPConfiguration does, sans UI. */
    private static final class Client {
        private final OutputStream out;
        private final BlockingQueue<JSONObject> frames = new LinkedBlockingQueue<>();
        private final AtomicInteger seq = new AtomicInteger();
        /** What await() passed over, for a failure message worth reading. */
        private final List<String> skipped = java.util.Collections.synchronizedList(new java.util.ArrayList<>());

        Client(InputStream in, OutputStream out) {
            this.out = out;
            Thread reader = new Thread(() -> {
                try {
                    String json;
                    while ((json = DapFrames.read(in)) != null) {
                        frames.add(new JSONObject(json));
                    }
                } catch (IOException ignored) {
                    // stream closed at teardown
                }
            }, "test-nb-client");
            reader.setDaemon(true);
            reader.start();
        }

        void request(String command, JSONObject arguments) throws IOException {
            synchronized (out) {
                JSONObject frame = new JSONObject()
                        .put("seq", seq.incrementAndGet()).put("type", "request")
                        .put("command", command);
                if (arguments != null) {
                    frame.put("arguments", arguments);
                }
                DapFrames.write(out, frame.toString());
            }
        }

        /** The platform's success reply to a reverse request (attachedChildSession). */
        void answer(JSONObject request) throws IOException {
            synchronized (out) {
                DapFrames.write(out, new JSONObject()
                        .put("seq", seq.incrementAndGet()).put("type", "response")
                        .put("command", request.optString("command"))
                        .put("request_seq", request.optInt("seq"))
                        .put("success", true).put("body", new JSONObject()).toString());
            }
        }

        JSONObject awaitRequest(String command) throws InterruptedException {
            return await(f -> "request".equals(f.optString("type"))
                    && command.equals(f.optString("command")));
        }

        JSONObject awaitResponse(String command) throws InterruptedException {
            return await(f -> "response".equals(f.optString("type"))
                    && command.equals(f.optString("command")));
        }

        /** An output event whose text contains {@code fragment}. */
        JSONObject awaitOutput(String fragment) throws InterruptedException {
            return await(f -> "event".equals(f.optString("type")) && "output".equals(f.optString("event"))
                    && f.optJSONObject("body") != null
                    && f.getJSONObject("body").optString("output").contains(fragment));
        }

        JSONObject awaitEvent(String event) throws InterruptedException {
            return await(f -> "event".equals(f.optString("type"))
                    && event.equals(f.optString("event")));
        }

        private JSONObject await(java.util.function.Predicate<JSONObject> match)
                throws InterruptedException {
            long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(60);
            while (System.nanoTime() < deadline) {
                JSONObject f = frames.poll(250, TimeUnit.MILLISECONDS);
                if (f != null && match.test(f)) {
                    return f;
                }
                if (f != null && skipped.size() < 200) {
                    String t = f.toString();
                    skipped.add(t.length() > 300 ? t.substring(0, 300) : t);
                }
            }
            throw new AssertionError("expected frame never arrived; passed over: " + skipped);
        }
    }
}
