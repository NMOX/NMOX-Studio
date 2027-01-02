package org.nmox.studio.rack.engine;

import java.io.File;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.DisabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.nmox.studio.rack.JavaChild;

import static org.assertj.core.api.Assertions.assertThat;

class CommandExecutorTest {

    @Test
    @DisplayName("a folder that is gone is called gone, and no tool missing")
    void folderGone() {
        java.io.File gone = new java.io.File("target/no-such-folder");
        for (String system : List.of("error=2, No such file or directory", "CreateProcess error=267, The directory name is invalid")) {
            assertThat(CommandExecutor.friendlyLaunchFailure(List.of("npm"), gone, new java.io.IOException(system)))
                    .isEqualTo("launch failed: the folder " + gone + " is not there any more");
        }
        assertThat(CommandExecutor.friendlyLaunchFailure(List.of("npm"), new java.io.File("target"), new java.io.IOException("error=2")))
                .startsWith("NPM NOT FOUND");
    }

    @Test
    @DisplayName("Should strip ANSI color and OSC sequences")
    void shouldStripAnsi() {
        assertThat(CommandExecutor.stripAnsi("[32m✓ built in 1.2s[0m"))
                .isEqualTo("✓ built in 1.2s");
        assertThat(CommandExecutor.stripAnsi("]0;titleplain")).isEqualTo("plain");
        assertThat(CommandExecutor.stripAnsi("no escapes")).isEqualTo("no escapes");
    }

    @Test
    @DisplayName("an environment no process can take ends the run as a failed launch: exit -1, said, no throw, no value printed")
    void anEnvironmentNoProcessCanTakeIsAFailedLaunch() throws Exception {
        // a NUL in a value is refused on every OS; a name holding '=' only
        // on POSIX (Windows' ProcessEnvironment hands it on, and the
        // process runs — seen on the windows-latest lane)
        List<Map<String, String>> refused = org.openide.util.Utilities.isWindows()
                ? List.of(Map.of("X", "a\u0000secret-value"))
                : List.of(Map.of("A=B", "x"), Map.of("X", "a\u0000secret-value"));
        for (Map<String, String> env : refused) {
            List<Integer> exits = new java.util.concurrent.CopyOnWriteArrayList<>();
            List<String> lines = new java.util.concurrent.CopyOnWriteArrayList<>();
            CommandExecutor.Handle h = CommandExecutor.run("bad-env", new File("."), env, List.of("true"),
                    lines::add, exits::add);
            assertThat(exits).as(env.keySet() + ": the caller hears its end, so its progress bar stops")
                    .containsExactly(-1);
            assertThat(h.isAlive()).isFalse();
            assertThat(lines).as("and the Output window says so").singleElement().asString()
                    .startsWith("launch failed:").doesNotContain("secret-value");
        }
    }

    @Test
    @DisplayName("python is the project's own: the .venv of a trusted folder is what is started")
    void pythonOfTheProject(@org.junit.jupiter.api.io.TempDir java.nio.file.Path work) throws Exception {
        boolean windows = org.openide.util.Utilities.isWindows();
        java.nio.file.Path home = java.nio.file.Files.createDirectories(work.resolve(".venv"));
        java.nio.file.Files.writeString(home.resolve("pyvenv.cfg"), "home = nowhere\n");
        // no program at all, so that it cannot run and the refusal names it
        java.nio.file.Path own = java.nio.file.Files.createDirectories(home.resolve(windows ? "Scripts" : "bin"))
                .resolve(windows ? "python.exe" : "python3");
        java.nio.file.Files.writeString(own, "nothing");
        org.nmox.studio.core.trust.TrustRule.clearForTest(); // or the blanket grant of the tests is what is proven
        assertThat(org.nmox.studio.core.trust.TrustRule.trust(work.toFile())).isTrue();
        List<String> lines = new java.util.concurrent.CopyOnWriteArrayList<>();
        List<Integer> exits = new java.util.concurrent.CopyOnWriteArrayList<>();
        CommandExecutor.run("own-python", work.toFile(), Map.of(), List.of("python3", "-c", "1"), lines::add, exits::add);
        assertThat(exits).containsExactly(-1);
        assertThat(lines).singleElement().asString().containsIgnoringCase(own.toString());
    }

    @Test
    @DisplayName("Children must get the non-interactive guard environment")
    void shouldInjectGuardEnvironment() throws Exception {
        CountDownLatch done = new CountDownLatch(1);
        StringBuilder output = new StringBuilder();
        CommandExecutor.run("test", new File("."), Map.of(),
                JavaChild.command(JavaChild.Prints.class, "npm_config_yes", "GIT_TERMINAL_PROMPT", "NO_COLOR"),
                output::append, code -> done.countDown());

        assertThat(done.await(30, TimeUnit.SECONDS)).isTrue();
        assertThat(output.toString()).isEqualTo("npm_config_yes=true GIT_TERMINAL_PROMPT=0 NO_COLOR=1");
    }

    @Test
    @DisplayName("stderr keeps its identity: bus lines are tagged by stream, devices see both")
    void shouldSeparateStderrOnTheBus() throws Exception {
        List<String> busLines = new java.util.concurrent.CopyOnWriteArrayList<>();
        RackBus.Listener tap = (device, line, err) -> busLines.add(device + "|" + line + "|" + err);
        RackBus.subscribe(tap);
        try {
            CountDownLatch done = new CountDownLatch(1);
            List<String> deviceLines = new java.util.concurrent.CopyOnWriteArrayList<>();
            CommandExecutor.run("streams", new File("."), Map.of(),
                    JavaChild.command(JavaChild.Says.class, "plain", "err:broken"),
                    deviceLines::add, code -> done.countDown());

            assertThat(done.await(30, TimeUnit.SECONDS)).isTrue();
            assertThat(busLines).contains(
                    "streams|plain|false", "streams|broken|true");
            // lifecycle markers ride the bus too - the flight recorder needs them
            assertThat(busLines).anyMatch(l -> l.startsWith("streams|$ " + JavaChild.command(JavaChild.Says.class).get(0)));
            assertThat(busLines).anyMatch(l -> l.startsWith("streams|[exit 0]"));
            // the device callback still hears both streams (parsers need both)
            assertThat(deviceLines).containsExactlyInAnyOrder("plain", "broken");
        } finally {
            RackBus.unsubscribe(tap);
        }
    }

    @Test
    @DisplayName("a launch line written for the reader replaces the argv in the header; the process still gets the argv")
    void shownLineReplacesTheArgvInTheHeader() throws Exception {
        List<String> busLines = new java.util.concurrent.CopyOnWriteArrayList<>();
        RackBus.Listener tap = (device, line, err) -> {
            if ("shown".equals(device)) {
                busLines.add(line);
            }
        };
        RackBus.subscribe(tap);
        try {
            CountDownLatch done = new CountDownLatch(1);
            CommandExecutor.run("shown", new File("."), Map.of(),
                    JavaChild.command(JavaChild.Says.class, "hunter2"),
                    "say ${input:token}", line -> { }, code -> done.countDown());
            assertThat(done.await(30, TimeUnit.SECONDS)).isTrue();
            assertThat(busLines).as("the header is the line it was given, the argv reached the process")
                    .containsExactly("$ say ${input:token}", "hunter2", "[exit 0]");

            busLines.clear();
            CountDownLatch again = new CountDownLatch(1);
            List<String> argv = JavaChild.command(JavaChild.Says.class);
            CommandExecutor.run("shown", new File("."), Map.of(), argv,
                    null, line -> { }, code -> again.countDown());
            assertThat(again.await(30, TimeUnit.SECONDS)).isTrue();
            assertThat(busLines).as("no line given: the argv, as every caller before this had it")
                    .containsExactly("$ " + String.join(" ", argv), "[exit 0]");
        } finally {
            RackBus.unsubscribe(tap);
        }
    }

    @Test
    @DisplayName("A command that reads stdin must finish instantly, not hang")
    void shouldNotHangOnStdinReads() throws Exception {
        CountDownLatch done = new CountDownLatch(1);
        AtomicInteger exit = new AtomicInteger(99);
        CommandExecutor.run("test", new File("."), Map.of(),
                JavaChild.command(JavaChild.Repeats.class),
                line -> { }, code -> {
                    exit.set(code);
                    done.countDown();
                });

        // stdin is the null device: there is nothing to read, so it is over at once
        assertThat(done.await(30, TimeUnit.SECONDS))
                .as("process must not wait for interactive input")
                .isTrue();
        assertThat(exit.get()).isZero();
    }

    @org.junit.jupiter.api.Test
    @org.junit.jupiter.api.DisplayName("EADDRINUSE is recognized and translated with the port (v1.264.0)")
    void portInUseSpeaksHuman() {
        // node's shape and the plain-english shape both trip the detector
        org.assertj.core.api.Assertions.assertThat(CommandExecutor.looksLikePortInUse(
                "Error: listen EADDRINUSE: address already in use 0.0.0.0:8080")).isTrue();
        // each branch ALONE must also trip it: node's full line satisfies
        // both OR'd conditions at once, and a mutant that killed only the
        // EADDRINUSE half survived exactly that redundancy (caught by
        // javap during this fix's own mutation proof)
        org.assertj.core.api.Assertions.assertThat(CommandExecutor.looksLikePortInUse(
                "code: 'EADDRINUSE',")).isTrue();
        org.assertj.core.api.Assertions.assertThat(CommandExecutor.looksLikePortInUse(
                "bind: Address already in use")).isTrue();
        org.assertj.core.api.Assertions.assertThat(CommandExecutor.looksLikePortInUse(
                "compiled successfully")).isFalse();
        String human = CommandExecutor.friendlyPortInUse(
                "Error: listen EADDRINUSE: address already in use 0.0.0.0:8080");
        org.assertj.core.api.Assertions.assertThat(human)
                .contains("Port 8080")
                .contains("already being used")
                .contains("SONAR");
        // no port on the line -> still a full sentence, no nulls
        org.assertj.core.api.Assertions.assertThat(
                CommandExecutor.friendlyPortInUse("EADDRINUSE"))
                .startsWith("\u21b3 This port");
    }

    @org.junit.jupiter.api.Test
    @org.junit.jupiter.api.DisplayName("a Node-too-old refusal is recognized and translated (v1.318.0)")
    void nodeFloorSpeaksHuman() {
        // The two spellings measured live on node 22.9.0 \u2014 the Angular
        // walk in the shipped 1.317.0 hit the first one at first Run,
        // raw and red, after npm install had sailed through (npm does
        // not enforce engines). Verbatim lines, not paraphrases.
        org.assertj.core.api.Assertions.assertThat(CommandExecutor.looksLikeNodeTooOld(
                "The Angular CLI requires a minimum Node.js version of v20.19 or v22.12."))
                .isTrue();
        org.assertj.core.api.Assertions.assertThat(CommandExecutor.looksLikeNodeTooOld(
                "Vite requires Node.js version 20.19+ or 22.12+. "
                + "Please upgrade your Node.js version."))
                .isTrue();
        // the CLI's preceding "detected" line must NOT trip it \u2014 only the
        // refusal names a requirement
        org.assertj.core.api.Assertions.assertThat(CommandExecutor.looksLikeNodeTooOld(
                "Node.js version v22.9.0 detected."))
                .isFalse();
        // npm's EBADENGINE is a WARNING the install proceeds past \u2014
        // deliberately not rescued
        org.assertj.core.api.Assertions.assertThat(CommandExecutor.looksLikeNodeTooOld(
                "npm warn EBADENGINE Unsupported engine"))
                .isFalse();
        org.assertj.core.api.Assertions.assertThat(CommandExecutor.looksLikeNodeTooOld(
                "compiled successfully"))
                .isFalse();
        org.assertj.core.api.Assertions.assertThat(CommandExecutor.friendlyNodeTooOld())
                .startsWith("\u21b3 ")
                .contains("nvm install --lts")
                .contains("Environment Doctor");
    }

    @org.junit.jupiter.api.Test
    @org.junit.jupiter.api.DisplayName("all three humanizers are wired into the pump, not just defined")
    void humanizersAreWiredIntoThePump() throws Exception {
        // A predicate with green tests and no call site is a payload
        // without a gate (the v1.216.0 class): deleting the pump block
        // would leave every test above passing while the product says
        // nothing. Pin the WIRING for both translations.
        String src = java.nio.file.Files.readString(java.nio.file.Path.of(
                "src/main/java/org/nmox/studio/rack/engine/CommandExecutor.java"));
        org.assertj.core.api.Assertions.assertThat(src)
                .contains("looksLikePortInUse(clean)")
                .contains("looksLikeNodeTooOld(clean)");
        // the third wall (v2.69.0): the strip-types refusal is consulted on the same pump path
        org.assertj.core.api.Assertions.assertThat(src)
                .as("NodeTypeStripping.wall must be consulted by the pump — a wall with no call site is a payload without a gate")
                .contains("NodeTypeStripping.wall(clean)");
        // the fourth wall (v2.155.0): slither's missing compiler
        org.assertj.core.api.Assertions.assertThat(src)
                .as("the slither compiler wall must be consulted by the pump")
                .contains("looksLikeSolidityCompilerMissing(clean)");
        // the fifth wall (v2.155.1): slither's no-AST traceback (Vyper output in the build)
        org.assertj.core.api.Assertions.assertThat(src)
                .as("the slither no-AST wall must be consulted by the pump")
                .contains("looksLikeSlitherNoAst(clean)");
    }

    @org.junit.jupiter.api.Test
    @org.junit.jupiter.api.DisplayName("slither's no-AST traceback is recognized and names Vyper as the usual cause (v2.155.1)")
    void slitherNoAstWallSpeaksHuman() {
        // Verbatim: the last line of slither 0.11.6's traceback on a Foundry
        // project holding a .vy file with vyper on PATH (walked 2026-09-15).
        String line = "KeyError: 'ast'";
        org.assertj.core.api.Assertions.assertThat(CommandExecutor.looksLikeSlitherNoAst(line)).isTrue();
        org.assertj.core.api.Assertions.assertThat(CommandExecutor.looksLikeSlitherNoAst("  " + line + "  ")).isTrue();
        // another KeyError is not this wall
        org.assertj.core.api.Assertions.assertThat(CommandExecutor.looksLikeSlitherNoAst("KeyError: 'abi'")).isFalse();
        org.assertj.core.api.Assertions.assertThat(CommandExecutor.looksLikeSlitherNoAst(
                "ast_nodes = parse(ast[\"ast\"])")).isFalse();
        org.assertj.core.api.Assertions.assertThat(CommandExecutor.looksLikeSlitherNoAst(null)).isFalse();
        org.assertj.core.api.Assertions.assertThat(CommandExecutor.friendlySlitherNoAst())
                .startsWith("↳ ")
                .contains("Vyper (.vy)")
                .contains("does not analyze");
    }

    @org.junit.jupiter.api.Test
    @org.junit.jupiter.api.DisplayName("slither's missing-compiler traceback is recognized and translated, naming the tool (v2.155.0)")
    void solidityCompilerWallSpeaksHuman() {
        // Verbatim: the last line of slither 0.11.6's traceback in a Foundry
        // project with no forge on PATH (measured, ledger 12).
        String forge = "FileNotFoundError: [Errno 2] No such file or directory: 'forge'";
        org.assertj.core.api.Assertions.assertThat(CommandExecutor.looksLikeSolidityCompilerMissing(forge))
                .isTrue();
        org.assertj.core.api.Assertions.assertThat(CommandExecutor.looksLikeSolidityCompilerMissing(
                "crytic_compile.platform.exceptions.InvalidCompilation: [Errno 2] No such file or directory: 'solc'"))
                .isTrue();
        // an unrelated missing file is not a compiler wall
        org.assertj.core.api.Assertions.assertThat(CommandExecutor.looksLikeSolidityCompilerMissing(
                "FileNotFoundError: [Errno 2] No such file or directory: 'remappings.txt'"))
                .isFalse();
        org.assertj.core.api.Assertions.assertThat(CommandExecutor.looksLikeSolidityCompilerMissing(null))
                .isFalse();
        org.assertj.core.api.Assertions.assertThat(CommandExecutor.friendlySolidityCompilerMissing(forge))
                .startsWith("↳ ")
                .contains("forge is not on the IDE's PATH")
                .contains("foundry.paradigm.xyz")
                .contains("Environment Doctor");
        org.assertj.core.api.Assertions.assertThat(CommandExecutor.friendlySolidityCompilerMissing(
                "No such file or directory: 'solc'"))
                .contains("solc is not on the IDE's PATH")
                .contains("solc-select");
    }

    @Test
    @DisplayName("a kill through the handle exits as '[exit N] stopped' — the recorder reads STOPPED, not a failure (v2.84.0)")
    void stopThroughTheHandleReadsStopped() throws Exception {
        String device = "stopverdict-" + System.nanoTime();
        List<String> busLines = new java.util.concurrent.CopyOnWriteArrayList<>();
        RackBus.Listener tap = (d, line, err) -> {
            if (d.equals(device)) {
                busLines.add(line + "|" + err);
            }
        };
        // the recorder subscribes to the bus when it is first created, so it
        // must exist BEFORE the run: created after the kill, it never hears
        // the events, and this test passed only when an earlier test in the
        // same fork happened to create it first (failed every time alone)
        FlightRecorder rec = FlightRecorder.getDefault();
        RackBus.subscribe(tap);
        try {
            CountDownLatch done = new CountDownLatch(1);
            CommandExecutor.Handle h = CommandExecutor.run(device, new File("."), Map.of(),
                    JavaChild.command(JavaChild.Waits.class), l -> { }, code -> done.countDown());
            long deadline = System.currentTimeMillis() + 5_000;
            while (!h.isAlive() && System.currentTimeMillis() < deadline) {
                Thread.sleep(20);
            }
            h.kill();
            assertThat(done.await(10, TimeUnit.SECONDS)).as("the killed run exits").isTrue();
            assertThat(busLines).as("the exit line carries the stop mark and is not an error line")
                    .anyMatch(l -> l.startsWith("[exit ") && l.endsWith("] stopped|false"));
            // the real recorder classifies it — poll: the bus fans out on the pump thread
            FlightRecorder.Event last = null;
            deadline = System.currentTimeMillis() + 5_000;
            while (System.currentTimeMillis() < deadline) {
                last = rec.timeline().stream().filter(e -> e.device().equals(device))
                        .reduce((a, b) -> b).orElse(null);
                if (last != null && last.kind() != FlightRecorder.Kind.LAUNCH) {
                    break;
                }
                Thread.sleep(20);
            }
            assertThat(last).isNotNull();
            assertThat(last.kind()).isEqualTo(FlightRecorder.Kind.STOPPED);
            assertThat(rec.statistics().get(device)).as("a stop is not a run for the stats").isNull();
        } finally {
            RackBus.unsubscribe(tap);
        }
    }

    @Test
    @DisplayName("Stop ends what the program started too, by either door, on every system")
    void stopEndsTheWholeTree() throws Exception {
        for (boolean waits : new boolean[] {false, true}) {
            CountDownLatch started = new CountDownLatch(1);
            CountDownLatch done = new CountDownLatch(1);
            java.util.concurrent.atomic.AtomicLong child = new java.util.concurrent.atomic.AtomicLong();
            CommandExecutor.Handle h = CommandExecutor.run("tree-" + waits, new File("."), Map.of(),
                    JavaChild.command(JavaChild.WaitsWithAChild.class), line -> {
                        child.set(Long.parseLong(line.strip()));
                        started.countDown();
                    }, code -> done.countDown());
            try {
                assertThat(started.await(30, TimeUnit.SECONDS)).as("the program's own program runs").isTrue();
                assertThat(ProcessHandle.of(child.get()).map(ProcessHandle::isAlive)).contains(true);

                if (waits) {
                    h.killAndWait(5_000); // Stop All, and the IDE's own end
                } else {
                    h.kill();
                }

                assertThat(done.await(15, TimeUnit.SECONDS)).isTrue();
                assertThat(h.isAlive()).isFalse();
                ProcessHandle behind = ProcessHandle.of(child.get()).orElse(null);
                if (behind != null) {
                    assertThat(behind.onExit()).as("a dev server behind npm would keep its port")
                            .succeedsWithin(10, TimeUnit.SECONDS);
                }
            } finally {
                h.kill();
                ProcessHandle.of(child.get()).ifPresent(ProcessHandle::destroyForcibly);
            }
        }
    }

    @Test
    @DisabledOnOs(value = OS.WINDOWS, disabledReason = "LAW_DOES_NOT_APPLY: Windows has no way to ask a program to end, so none can refuse or take its time")
    @DisplayName("Stop kills a child that ignores SIGTERM even after its shell has died (3.4: it outlived the UI's 'stopped')")
    void stopKillsATermIgnoringOrphan() throws Exception {
        CountDownLatch done = new CountDownLatch(1);
        CommandExecutor.Handle h = CommandExecutor.run("term-orphan-" + System.nanoTime(), new File("."), Map.of(),
                List.of("sh", "-c", "(trap '' TERM; exec sleep " + seconds("1103") + ") & wait"), l -> { }, code -> done.countDown());
        ProcessHandle child = null;
        long deadline = System.currentTimeMillis() + 5_000;
        while (child == null && System.currentTimeMillis() < deadline) {
            child = sleeper(seconds("1103"));
            Thread.sleep(20);
        }
        assertThat(child).as("the TERM-ignoring child started").isNotNull();
        try {
            h.kill();
            assertThat(done.await(10, TimeUnit.SECONDS)).as("the shell exits on TERM").isTrue();
            deadline = System.currentTimeMillis() + 8_000;
            while (child.isAlive() && System.currentTimeMillis() < deadline) {
                Thread.sleep(50);
            }
            assertThat(child.isAlive()).as("the child that ignored SIGTERM is gone after the grace").isFalse();
        } finally {
            child.destroyForcibly();
        }
    }

    @Test
    @DisabledOnOs(value = OS.WINDOWS, disabledReason = "LAW_DOES_NOT_APPLY: Windows has no way to ask a program to end, so none can refuse or take its time")
    @DisplayName("a child that exits cleanly on SIGTERM keeps its grace after its shell has gone (not SIGKILLed at once)")
    void stopGivesAGracefulChildItsGrace() throws Exception {
        java.nio.file.Path marker = java.nio.file.Files.createTempFile("nmox-graceful", ".txt");
        java.nio.file.Files.delete(marker);
        CountDownLatch done = new CountDownLatch(1);
        // the child takes a second to shut down on TERM, then writes its marker
        String child = "trap 'sleep 1; echo clean > " + marker + "; exit 0' TERM; sleep " + seconds("1104") + " & wait";
        CommandExecutor.Handle h = CommandExecutor.run("graceful-" + System.nanoTime(), new File("."), Map.of(),
                List.of("sh", "-c", "sh -c \"" + child + "\" & wait"), l -> { }, code -> done.countDown());
        long deadline = System.currentTimeMillis() + 5_000;
        // the real sleep, not a shell whose -c text mentions it: the sleep
        // starts after the trap is installed, so the TERM finds the handler
        while (sleeper(seconds("1104")) == null && System.currentTimeMillis() < deadline) {
            Thread.sleep(20);
        }
        try {
            h.kill();
            assertThat(done.await(10, TimeUnit.SECONDS)).isTrue();
            deadline = System.currentTimeMillis() + 6_000;
            while (!java.nio.file.Files.exists(marker) && System.currentTimeMillis() < deadline) {
                Thread.sleep(50);
            }
            assertThat(marker).as("the child finished its TERM handler instead of being SIGKILLed").exists();
        } finally {
            ProcessHandle stray = sleeper(seconds("1104"));
            if (stray != null) {
                stray.destroyForcibly();
            }
            java.nio.file.Files.deleteIfExists(marker);
        }
    }

    @Test
    @DisabledOnOs(value = OS.WINDOWS, disabledReason = "LAW_DOES_NOT_APPLY: Windows has no way to ask a program to end, so none can refuse or take its time")
    @DisplayName("Stop All and the panic give a graceful child its grace too (killAndWait; the 3.4 review)")
    void stopAllGivesAGracefulChildItsGrace() throws Exception {
        java.nio.file.Path marker = java.nio.file.Files.createTempFile("nmox-graceful-all", ".txt");
        java.nio.file.Files.delete(marker);
        String child = "trap 'sleep 0.5; echo clean > " + marker + "; exit 0' TERM; sleep " + seconds("1105") + " & wait";
        CommandExecutor.Handle h = CommandExecutor.run("graceful-all-" + System.nanoTime(), new File("."), Map.of(),
                List.of("sh", "-c", "sh -c \"" + child + "\" & wait"), l -> { }, code -> { });
        long deadline = System.currentTimeMillis() + 5_000;
        while (sleeper(seconds("1105")) == null && System.currentTimeMillis() < deadline) {
            Thread.sleep(20);
        }
        try {
            h.killAndWait(3_000);
            assertThat(marker).as("killAndWait waited out the child's TERM handler instead of SIGKILLing it").exists();
        } finally {
            ProcessHandle stray = sleeper(seconds("1105"));
            if (stray != null) {
                stray.destroyForcibly();
            }
            java.nio.file.Files.deleteIfExists(marker);
        }
    }

    /**
     * This run's own number: a test run cut short leaves its TERM-ignoring
     * child behind for eighteen minutes, and the next run found that one and
     * waited for it to die (3.20.0).
     */
    private static String seconds(String whole) {
        return whole + "." + ProcessHandle.current().pid();
    }

    /** The {@code sleep <seconds>} process itself — never a shell whose command text merely names it. */
    private static ProcessHandle sleeper(String seconds) {
        return ProcessHandle.allProcesses()
                .filter(p -> p.info().command().map(c -> c.endsWith("/sleep")).orElse(false))
                .filter(p -> p.info().arguments().map(a -> a.length == 1 && a[0].equals(seconds)).orElse(false))
                .findFirst().orElse(null);
    }

    @Test
    @DisplayName("a Python without debugpy is told of with the command for that very Python, and no other line is")
    void aPythonWithoutItsDebugger(@org.junit.jupiter.api.io.TempDir java.nio.file.Path tmp) throws Exception {
        assertThat(CommandExecutor.debugpyMissing("/work/shop/.venv/bin/python3: No module named debugpy", false))
                .endsWith("/work/shop/.venv/bin/python3 -m pip install debugpy");
        assertThat(CommandExecutor.debugpyMissing("C:\\Jo Doe\\python.exe: No module named debugpy", true))
                .endsWith("& \"C:\\Jo Doe\\python.exe\" -m pip install debugpy");
        java.nio.file.Path owned = java.nio.file.Files.createDirectories(tmp.resolve("usr/bin")).resolve("python3.13");
        java.nio.file.Files.writeString(owned, "");
        java.nio.file.Files.writeString(java.nio.file.Files.createDirectories(tmp.resolve("usr/lib/python3.13")).resolve("EXTERNALLY-MANAGED"), "");
        assertThat(CommandExecutor.debugpyMissing(owned + ": No module named debugpy", false)).as("a package manager owns this one")
                .contains(" --user --break-system-packages debugpy");
        for (String other : List.of("/usr/bin/python3: No module named flask", "ModuleNotFoundError: No module named 'debugpy.adapter'", "")) {
            assertThat(CommandExecutor.debugpyMissing(other, false)).as(other).isNull();
        }
    }
}
