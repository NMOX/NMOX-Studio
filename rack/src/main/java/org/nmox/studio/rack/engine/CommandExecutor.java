package org.nmox.studio.rack.engine;

import org.nmox.studio.core.util.Threads;
import org.nmox.studio.core.process.PlainServer;
import org.nmox.studio.core.process.ProcessSupport;
import org.nmox.studio.core.process.ProjectPython;

import java.io.BufferedReader;
import java.io.File;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import java.util.function.IntConsumer;
import org.openide.windows.IOProvider;
import org.openide.windows.InputOutput;
import org.openide.windows.OutputWriter;

/**
 * Runs external tool processes for rack devices: streams stdout and
 * stderr line by line to the device (for meters and LCDs), publishes
 * every line on the {@link RackBus} tagged with its stream, and mirrors
 * everything into a NetBeans Output window tab per device - stderr in
 * the error color, exactly as a terminal would.
 */
public final class CommandExecutor {

    private CommandExecutor() {
    }

    /** A running process that can be killed from a STOP button. */
    public interface Handle {
        void kill();

        /**
         * Kills synchronously: TERM, wait up to the grace period, then
         * KILL the whole tree and wait again. For shutdown paths (the
         * JVM exits when the hooks return, so async escalation threads
         * never get their turn) - guarantees no orphaned dev servers.
         */
        void killAndWait(long graceMillis);

        boolean isAlive();
    }

    /**
     * Every process this executor has spawned and not yet seen exit. One
     * JVM shutdown hook reaps the whole set — TERM to every tree, one
     * bounded grace for all of them together, then KILL the stragglers.
     *
     * Why this exists (2026-08-15, the orphan audit): the Rack's own
     * shutdown reaper panics only devices, so it covers the {@code running}
     * handle a device tracks — but several lanes hold a Handle OUTSIDE any
     * rack (the IDE's F6 Run button, NPM Explorer's run-script, the config
     * dialog's installs), and a dev server launched there outlived the JVM
     * on every exit, clean quit included ({@code python3 -m http.server}
     * instances were found orphaned after a {@code pkill}-stopped walk).
     * Registering at the one choke point every spawn already routes
     * through covers every caller, present and future; the Rack reaper
     * stays as the device-state half (double-kill is harmless).
     */
    private static final java.util.Set<Process> LIVE =
            java.util.concurrent.ConcurrentHashMap.newKeySet();

    /** Test seam: proves the hook exists without waiting for a JVM exit. */
    static volatile boolean reaperHookRegistered;

    static {
        try {
            Runtime.getRuntime().addShutdownHook(
                    new Thread(CommandExecutor::reapLiveNow, "nmox-exec-reaper"));
            reaperHookRegistered = true;
        } catch (IllegalStateException ignored) {
            // already shutting down; nothing to protect
        }
    }

    /**
     * The shutdown hook's body, callable directly by tests. Snapshot every
     * live tree first, TERM them all, then spend ONE bounded grace across
     * the whole set (hooks are the last code that runs — a per-process
     * grace would let a rack full of servers exhaust the walk's patience),
     * and KILL whatever ignored the TERM.
     */
    static void reapLiveNow() {
        java.util.List<ProcessHandle> tree = new java.util.ArrayList<>();
        for (Process p : LIVE) {
            if (p.isAlive()) {
                p.descendants().forEach(tree::add);
                tree.add(p.toHandle());
            }
        }
        tree.forEach(ProcessHandle::destroy);
        long deadline = System.currentTimeMillis() + 1_500;
        for (ProcessHandle h : tree) {
            long left = deadline - System.currentTimeMillis();
            if (left <= 0) {
                break;
            }
            try {
                h.onExit().get(left, java.util.concurrent.TimeUnit.MILLISECONDS);
            } catch (InterruptedException ex) {
                Thread.currentThread().interrupt();
                break;
            } catch (java.util.concurrent.ExecutionException
                    | java.util.concurrent.TimeoutException ignored) {
                // fall through to the forced pass
            }
        }
        for (ProcessHandle h : tree) {
            if (h.isAlive()) {
                h.destroyForcibly();
            }
        }
    }

    /** Test seam: the processes the reaper currently tracks. */
    static java.util.Set<Process> liveSnapshot() {
        return java.util.Set.copyOf(LIVE);
    }

    /** A listener of a run that wants to know which stream each line came from. On a worker thread. */
    @FunctionalInterface
    public interface Lines extends Consumer<String> {

        void line(String line, boolean err);

        @Override
        default void accept(String line) {
            line(line, false);
        }
    }

    /** How long a stopped run's processes get to exit on SIGTERM before SIGKILL. */
    static final long KILL_GRACE_NANOS = java.util.concurrent.TimeUnit.SECONDS.toNanos(3);

    /**
     * Launches a command asynchronously.
     *
     * @param tabName output window tab title (usually the device title)
     * @param dir     working directory
     * @param env     extra environment variables (may be empty)
     * @param command the command line
     * @param onLine  called for every output line (worker thread!)
     * @param onExit  called once with the exit code, or -1 if launch failed
     */
    public static Handle run(String tabName, File dir, Map<String, String> env,
            List<String> command, Consumer<String> onLine, IntConsumer onExit) {
        return run(tabName, dir, env, command, PlainServer.shown(command), onLine, onExit);
    }

    /**
     * {@link #run(String, File, Map, List, Consumer, IntConsumer)} with the
     * launch line WRITTEN for the reader instead of joined from the argv.
     * The "$ …" header goes to the Output window and onto the bus, and
     * the bus is the flight recorder's journal on disk, the Agent Port's
     * {@code run_history} and what KVASIR is sent about a failure.
     * A caller whose argv carries something that must reach the process
     * and nothing else — a password a VS Code task asked for — passes the
     * line it wants read, with the secret left as it was written
     * ({@code ${input:token}}). {@code shown} null means the argv itself.
     */
    public static Handle run(String tabName, File dir, Map<String, String> env,
            List<String> asked, String shown, Consumer<String> onLine, IntConsumer onExit) {

        List<String> command = ProjectPython.inPlaceOf(asked, dir);
        String header = "$ " + (shown == null ? String.join(" ", command) : shown);
        InputOutput io = getIO(tabName);
        OutputWriter out = io == null ? null : io.getOut();
        if (out != null) {
            out.println(header);
        }
        // lifecycle markers travel the bus too, so the flight recorder
        // (and an all-tap MONITOR) sees launches, not just output
        RackBus.publishLaunch(tabName, header, dir);

        Process process;
        try {
            // shared hardening (PATH augment, empty stdin, no-color/non-interactive
            // env); see ProcessSupport. Per-launch env overrides go on top.
            ProcessBuilder pb = ProcessSupport.startIn(ProcessSupport.builder(command), dir);
            // on top of the git limits startIn set, not beneath them: env is
            // the trusted project's own .env and the rack's variables, and a
            // project that sets a GIT_ variable for its own tools means it
            env.forEach((name, value) -> ProcessSupport.setVariable(pb.environment(), name, value));
            process = org.nmox.studio.core.process.StartedIn.start(dir, pb);
            // the JVM-exit reaper tracks every spawn until the OS reports
            // it gone; onExit rides the JDK's process-reaper thread, so
            // the set shrinks even for lanes that never call waitFor
            LIVE.add(process);
            Process spawned = process;
            process.onExit().thenRun(() -> LIVE.remove(spawned));
        } catch (IOException | RuntimeException ex) {
            // RuntimeException too: ProcessBuilder refuses an environment
            // name holding '=' (on POSIX) or a NUL, and a NUL in a value, with an
            // IllegalArgumentException, which once escaped this method —
            // the caller's progress bar spun on and nothing was said. It is
            // a launch that did not happen, and ends the way one does.
            String msg = friendlyLaunchFailure(command, dir, ex);
            if (out != null) {
                out.println(msg);
            }
            safeAccept(onLine, msg, true);
            RackBus.publish(tabName, msg, true);
            onExit.accept(-1);
            return new Handle() {
                @Override
                public void kill() {
                }

                @Override
                public void killAndWait(long graceMillis) {
                }

                @Override
                public boolean isAlive() {
                    return false;
                }
            };
        }

        OutputWriter err = io == null ? null : io.getErr();
        Thread errPump = Threads.daemon(
                () -> pumpStream(process.getErrorStream(), err, true, tabName, dir, onLine),
                "nmox-rack-errpump-" + tabName);
        errPump.start();

        // a kill through this handle is a DELIBERATE end — the user's ■,
        // a row's Stop, Stop All, a re-run's replace — and the exit line
        // says so (v2.84.0): the flight recorder reads it as STOPPED, not a
        // failure, so run_history stays honest and last_failure/KVASIR never
        // treat a user's own stop as something to explain
        java.util.concurrent.atomic.AtomicBoolean stopped = new java.util.concurrent.atomic.AtomicBoolean();
        Thread pump = Threads.daemon(() -> {
            pumpStream(process.getInputStream(), out, false, tabName, dir, onLine);
            int code;
            try {
                errPump.join(5_000);
                code = process.waitFor();
            } catch (InterruptedException ex) {
                Thread.currentThread().interrupt();
                code = -1;
            }
            if (code != 0 && org.nmox.studio.core.process.StartedIn.refusal(dir) != null) {
                stopped.set(true); // it was ended with the folder's trust, which is no failure (3.24.0)
            }
            String verdict = "[exit " + code + "]" + (stopped.get() ? " stopped" : "");
            if (out != null) {
                out.println(verdict);
            }
            RackBus.publish(tabName, verdict, code != 0 && !stopped.get());
            onExit.accept(code);
        }, "nmox-rack-pump-" + tabName);
        pump.start();

        return new Handle() {
            @Override
            public void kill() {
                stopped.set(true);
                // the tree as it is NOW (3.4): a child that ignores SIGTERM is
                // reparented to init once its shell dies, and a later
                // descendants() no longer finds it — the escalation used to
                // re-read the tree after the grace, see only the dead root, and
                // leave a dev server holding its port while the UI said stopped
                java.util.List<ProcessHandle> tree = new java.util.ArrayList<>();
                process.descendants().forEach(tree::add);
                tree.forEach(ProcessHandle::destroy);
                process.destroy();
                long deadline = System.nanoTime() + KILL_GRACE_NANOS;
                Threads.daemon(() -> {
                    try {
                        if (!process.waitFor(KILL_GRACE_NANOS, java.util.concurrent.TimeUnit.NANOSECONDS)) {
                            process.descendants().forEach(ProcessHandle::destroyForcibly);
                            process.destroyForcibly();
                        }
                        // whatever of the snapshot outlives the SAME grace dies, root
                        // dead or not — a server shutting down cleanly on TERM keeps
                        // the rest of its grace after its shell has already gone
                        for (ProcessHandle h : tree) {
                            long left = deadline - System.nanoTime();
                            if (left > 0 && h.isAlive()) {
                                try {
                                    h.onExit().get(left, java.util.concurrent.TimeUnit.NANOSECONDS);
                                } catch (java.util.concurrent.TimeoutException
                                        | java.util.concurrent.ExecutionException ignore) {
                                    // still alive at the deadline: forced below
                                }
                            }
                            if (h.isAlive()) {
                                h.destroyForcibly();
                            }
                        }
                    } catch (InterruptedException ex) {
                        Thread.currentThread().interrupt();
                    }
                }, "nmox-rack-kill").start();
            }

            @Override
            public void killAndWait(long graceMillis) {
                stopped.set(true);
                java.util.List<ProcessHandle> tree = new java.util.ArrayList<>();
                process.descendants().forEach(tree::add);
                tree.forEach(ProcessHandle::destroy);
                process.destroy();
                // ONE deadline for the whole tree, as kill() keeps (3.4 review):
                // a shell root that dies on TERM at once made waitFor return
                // immediately, and the sweep then SIGKILLed children still
                // inside their grace, shutting down cleanly
                long deadline = System.nanoTime()
                        + java.util.concurrent.TimeUnit.MILLISECONDS.toNanos(graceMillis);
                try {
                    if (!process.waitFor(graceMillis, java.util.concurrent.TimeUnit.MILLISECONDS)) {
                        tree.forEach(ProcessHandle::destroyForcibly);
                        process.destroyForcibly();
                        process.waitFor(1, java.util.concurrent.TimeUnit.SECONDS);
                    }
                    // descendants may outlive the parent's exit; each gets what is
                    // left of the grace, then the sweep
                    for (ProcessHandle h : tree) {
                        long left = deadline - System.nanoTime();
                        if (left > 0) {
                            try {
                                h.onExit().get(left, java.util.concurrent.TimeUnit.NANOSECONDS);
                            } catch (java.util.concurrent.TimeoutException
                                    | java.util.concurrent.ExecutionException notYet) {
                                // still alive at the deadline: the sweep below
                            }
                        }
                        if (h.isAlive()) {
                            h.destroyForcibly();
                        }
                    }
                } catch (InterruptedException ex) {
                    Thread.currentThread().interrupt();
                }
            }

            @Override
            public boolean isAlive() {
                return process.isAlive();
            }
        };
    }

    /**
     * Translates launch IOExceptions into something a developer can act
     * on: the usual cause is simply that the tool is not installed or
     * not on the PATH the IDE sees.
     */
    static String friendlyLaunchFailure(List<String> command, File dir, Exception ex) {
        if (ex instanceof RuntimeException) {
            // never its message: the JDK's quotes the offending environment
            // VALUE, and this line goes to the Output window and onto the bus
            return "launch failed: the command or its environment cannot be handed to a process ("
                    + ex.getClass().getSimpleName() + ")";
        }
        String tool = command.isEmpty() ? "?" : command.get(0);
        String raw = String.valueOf(ex.getMessage());
        if (ex instanceof org.nmox.studio.core.process.StartedIn.TakenBack) {
            return raw; // a sentence already
        }
        if (dir != null && !dir.isDirectory()) {
            return "launch failed: the folder " + dir + " is not there any more"; // the system says it in the words for a missing tool
        }
        if (raw.contains("error=2") || raw.contains("No such file")) {
            String name = new File(tool).getName();
            String by = org.nmox.studio.core.process.InstallHints.broughtBy(name);
            String hint = org.nmox.studio.core.process.InstallHints.of(name);
            return tool.toUpperCase(java.util.Locale.ROOT) + " NOT FOUND — "
                    + (by.equals(name) ? "" : "it comes with " + by + ". ")
                    + (hint.isEmpty() ? "Install it and press Run again. If it is installed, launch the IDE from a terminal so your PATH carries it"
                    : "To get it: " + hint + ". Then press Run again; the IDE need not be restarted");
        }
        if (raw.contains("error=13") || raw.contains("Permission denied")) {
            return tool.toUpperCase(java.util.Locale.ROOT) + " IS NOT EXECUTABLE — check its permissions";
        }
        return "launch failed: " + raw;
    }

    /**
     * Per-line ceiling for {@link #readLineBounded}. The pump has no output
     * accumulator (each line dispatches and drops — the streaming design),
     * but {@code readLine()} itself buffered one logical line unbounded: a
     * pathological child emitting gigabytes with no line terminator grew a
     * single String until OOM (ledger 60). 200k chars is far beyond any
     * honest log line and caps the worst case at ~400 KB per pump.
     */
    static final int MAX_LINE_CHARS = 200_000;

    /**
     * Drains one of the process's streams: ANSI-stripped lines go to the
     * device callback (devices parse markers from either stream - vite
     * logs to stderr), onto the rack bus tagged with their origin, and
     * into the Output window, where stderr prints in the error color and
     * file:line references become clickable links.
     */
    private static void pumpStream(java.io.InputStream stream, OutputWriter writer,
            boolean isErr, String tabName, File dir, Consumer<String> onLine) {
        boolean portExplained = false;
        boolean nodeFloorExplained = false;
        boolean stripTypesExplained = false;
        boolean compilerExplained = false;
        boolean debugpyExplained = false;
        try (BufferedReader reader = new BufferedReader(
                new InputStreamReader(stream, StandardCharsets.UTF_8))) {
            String line;
            while ((line = readLineBounded(reader, MAX_LINE_CHARS)) != null) {
                String clean = stripAnsi(line);
                if (writer != null) {
                    FileLink.Location loc = FileLink.find(clean, dir);
                    if (loc != null) {
                        try {
                            writer.println(clean, FileLink.opener(loc));
                        } catch (IOException ex) {
                            writer.println(clean);
                        }
                    } else {
                        writer.println(clean);
                    }
                }
                // The one failure every beginner hits eventually, translated
                // where EVERY lane's output flows (v1.264.0): the rack's
                // DevServerDevice had its own LCD message since v1.11, but
                // the IDE Run button — the lane the status bar tells a new
                // user to press — showed only node's raw errno dump. Once
                // per pump so a stack trace can't repeat the explanation.
                if (!portExplained && looksLikePortInUse(clean)) {
                    portExplained = true;
                    PortBusy.say(PortBusy.portIn(clean));
                    String human = friendlyPortInUse(clean);
                    if (writer != null) {
                        writer.println(human);
                    }
                    RackBus.publish(tabName, human, isErr);
                }
                // The second wall of the same class (v1.318.0, found by the
                // Angular walk in the shipped app): a toolchain that
                // hard-refuses the user's Node. npm install sails through —
                // npm doesn't enforce engines — so the refusal appears only
                // at first Run, as raw red CLI text. Angular's CLI and Vite
                // both print a "requires ... Node.js version" line; translate
                // it once with the concrete way out.
                if (!nodeFloorExplained && looksLikeNodeTooOld(clean)) {
                    nodeFloorExplained = true;
                    String human = friendlyNodeTooOld();
                    if (writer != null) {
                        writer.println(human);
                    }
                    RackBus.publish(tabName, human, isErr);
                }
                // The third wall (v2.69.0, futures F7): a .ts entry runs
                // through Node's own type stripping, and a Node older than
                // 22.6 refuses the flag with "bad option" — the same
                // beginner-facing raw red text, translated once.
                String stripWall = !stripTypesExplained
                        ? org.nmox.studio.core.util.NodeTypeStripping.wall(clean) : null;
                if (stripWall != null) {
                    stripTypesExplained = true;
                    if (writer != null) {
                        writer.println(stripWall);
                    }
                    RackBus.publish(tabName, stripWall, isErr);
                }
                // The fourth wall (v2.155.0, ledger 12): slither ends a
                // missing-compiler run in a Python traceback whose last
                // line is the only clue. Translated once, naming the tool.
                if (!compilerExplained && looksLikeSolidityCompilerMissing(clean)) {
                    compilerExplained = true;
                    String human = friendlySolidityCompilerMissing(clean);
                    if (writer != null) {
                        writer.println(human);
                    }
                    RackBus.publish(tabName, human, isErr);
                }
                // The fifth wall (v2.155.1): slither's build read an artifact
                // with no Solidity AST, which is what Vyper output looks like
                // to it. The walk hit it on a Foundry project holding a .vy.
                if (!compilerExplained && looksLikeSlitherNoAst(clean)) {
                    compilerExplained = true;
                    String human = friendlySlitherNoAst();
                    if (writer != null) {
                        writer.println(human);
                    }
                    RackBus.publish(tabName, human, isErr);
                }
                // The sixth wall (3.24.36, ledger 195): INSPECTOR starts the
                // project's own Python, and an environment mostly has no
                // debugger in it. Python names itself in that line.
                String debugpyWall = debugpyExplained ? null : debugpyMissing(clean, org.openide.util.BaseUtilities.isWindows());
                if (debugpyWall != null) {
                    debugpyExplained = true;
                    if (writer != null) {
                        writer.println(debugpyWall);
                    }
                    RackBus.publish(tabName, debugpyWall, isErr);
                }
                safeAccept(onLine, clean, isErr);
                RackBus.publish(tabName, clean, isErr);
            }
        } catch (IOException ignored) {
            // stream closes when the process dies or is killed
        }
    }

    private static final String NO_DEBUGPY = ": No module named debugpy";

    /** What to do about a Python without debugpy, for the line in which it says so; null for every other line. */
    static String debugpyMissing(String line, boolean windows) {
        if (!line.endsWith(NO_DEBUGPY)) {
            return null;
        }
        String python = line.substring(0, line.length() - NO_DEBUGPY.length());
        return "\u21b3 This Python has no debugger yet. Run this in a terminal, then start it again: "
                + org.nmox.studio.core.process.ProjectPython.installs("debugpy", python,
                        org.nmox.studio.core.process.ProjectPython.isManaged(python), windows);
    }

    /** True when a tool line reports the address-already-in-use failure. */
    static boolean looksLikePortInUse(String line) {
        return line.contains("EADDRINUSE")
                || line.toLowerCase(java.util.Locale.ROOT)
                        .contains("address already in use");
    }

    /**
     * The plain-language translation, with the port number when the line
     * carries one ("...0.0.0.0:8080", "port: 8080").
     */
    static String friendlyPortInUse(String line) {
        int port = PortBusy.portIn(line);
        return "\u21b3 " + (port != 0 ? "Port " + port : "This port")
                + " is already being used by another program \u2014 maybe an"
                + " earlier run that is still going. Stop that program and Run"
                + " again, or change the port. (Task Rack \u25b8 SONAR shows"
                + " who owns every port.)";
    }

    /**
     * True when a tool line reports that the running Node.js is below the
     * tool's minimum. Pinned to the two spellings measured live (both name
     * the same 20.19/22.12 floor): the Angular CLI's
     * {@code "The Angular CLI requires a minimum Node.js version of ..."}
     * and Vite's {@code "Vite requires Node.js version 20.19+ ..."}. The
     * shared shape is {@code requires ... Node.js version}; npm's
     * {@code EBADENGINE} WARNING is deliberately out — installs proceed
     * past it, and a warning that didn't stop anything needs no rescue.
     */
    static boolean looksLikeNodeTooOld(String line) {
        return line.contains("Node.js version")
                && line.contains("requires");
    }

    /**
     * The plain-language way out. The refusing tool's own line (printed
     * just above this one) already names the exact minimum, so this
     * message carries the ACTIONS: how to get a newer Node, and where to
     * see which Node the IDE found.
     */
    static String friendlyNodeTooOld() {
        return "↳ Your Node.js is older than this tool's minimum (the"
                + " line above names it). Install a newer Node —"
                + " nvm install --lts, or " + org.nmox.studio.core.process.InstallHints.of("node") + " — then Run"
                + " again. (Tools ▸ Environment Doctor shows which node"
                + " the IDE found.)";
    }

    /** The compiler slither's crytic-compile could not start, quoted as Python prints it. */
    private static final java.util.regex.Pattern SOLIDITY_COMPILER_MISSING =
            java.util.regex.Pattern.compile("No such file or directory: '(forge|solc)'");

    /**
     * True when a line reports that slither's compile step could not find its
     * compiler (ledger 12, v2.155.0). Measured on slither 0.11.6: a Foundry
     * project with no {@code forge} on PATH ends in a Python traceback whose
     * last line is {@code FileNotFoundError: [Errno 2] No such file or
     * directory: 'forge'}; crytic-compile's solc path fails with the same
     * {@code No such file or directory: 'solc'} tail. Pinned to those two
     * names so an unrelated missing file never reads as a compiler wall.
     * Public for PURITY, which reads the same line to explain why no report
     * arrived.
     */
    public static boolean looksLikeSolidityCompilerMissing(String line) {
        return line != null && SOLIDITY_COMPILER_MISSING.matcher(line).find();
    }

    /** The way out, naming the compiler the line named. */
    static String friendlySolidityCompilerMissing(String line) {
        java.util.regex.Matcher m = SOLIDITY_COMPILER_MISSING.matcher(line);
        String tool = m.find() ? m.group(1) : "forge";
        String install = "forge".equals(tool)
                ? "install Foundry (curl -L https://foundry.paradigm.xyz | bash)"
                : "install a solc (pip3 install solc-select, then solc-select install latest"
                        + " and solc-select use latest)";
        return "↳ slither could not compile the contracts: " + tool
                + " is not on the IDE's PATH. To fix it, " + install
                + ", then run the lint again. (Tools ▸ Environment Doctor shows"
                + " which tools the IDE found.)";
    }

    /**
     * True when a line is the end of slither's traceback for a build artifact
     * with no Solidity AST (v2.155.1). Measured on slither 0.11.6 with vyper
     * 0.4.3 on PATH: a Foundry project holding a {@code .vy} file ends in
     * {@code KeyError: 'ast'} raised from {@code slither.py}'s
     * {@code parse(ast["ast"])}, because crytic-compile's
     * {@code forge build --build-info} includes the Vyper output; the same
     * project without the {@code .vy} file reports its findings. Pinned to
     * the exact line so no other KeyError reads as this wall. Public for
     * PURITY, which reads the same line to explain the missing report.
     */
    public static boolean looksLikeSlitherNoAst(String line) {
        return line != null && line.trim().equals("KeyError: 'ast'");
    }

    /** The way out: the usual cause, and what to do about it. */
    static String friendlySlitherNoAst() {
        return "↳ slither could not read this build: a compiled contract has no"
                + " Solidity AST. The usual cause is Vyper (.vy) sources in the"
                + " project, which slither does not analyze. Run the lint on a"
                + " checkout without the .vy files, or keep them outside the"
                + " Foundry sources.";
    }

    /**
     * {@code readLine} with a ceiling: same terminator handling
     * ({@code \n}, {@code \r}, {@code \r\n}), but a line that exceeds
     * {@code max} chars is returned truncated (marked so the log is honest)
     * and the remainder of that physical line is drained and discarded —
     * the child keeps writing into a moving pipe (no deadlock) while the
     * IDE's memory stays bounded. Package-private for the flood test.
     */
    static String readLineBounded(java.io.BufferedReader reader, int max)
            throws IOException {
        StringBuilder sb = new StringBuilder(120);
        int c;
        while ((c = reader.read()) != -1) {
            if (c == '\n') {
                return sb.toString();
            }
            if (c == '\r') {
                // swallow the \n of a \r\n pair without consuming a lone \r's successor
                reader.mark(1);
                int next = reader.read();
                if (next != '\n' && next != -1) {
                    reader.reset();
                }
                return sb.toString();
            }
            if (sb.length() >= max) {
                // ceiling hit: discard the rest of this physical line,
                // still reading so the child never blocks on a full pipe
                while ((c = reader.read()) != -1 && c != '\n') {
                    if (c == '\r') {
                        reader.mark(1);
                        int next = reader.read();
                        if (next != '\n' && next != -1) {
                            reader.reset();
                        }
                        break;
                    }
                }
                return sb.append(" …[line truncated]").toString();
            }
            sb.append((char) c);
        }
        return sb.length() == 0 ? null : sb.toString(); // EOF: last unterminated line
    }

    /** ANSI CSI/OSC escape sequences, e.g. color codes from vite/vitest. */
    private static final java.util.regex.Pattern ANSI = java.util.regex.Pattern.compile(
            "\\u001B(?:\\[[0-9;?]*[ -/]*[@-~]|\\][^\\u0007\\u001B]*(?:\\u0007|\\u001B\\\\)?)");

    /** Removes ANSI escapes so LCDs and the output window show clean text. */
    static String stripAnsi(String line) {
        return line.indexOf('\u001B') < 0 ? line : ANSI.matcher(line).replaceAll("");
    }

    private static void safeAccept(Consumer<String> onLine, String line, boolean err) {
        try {
            if (onLine instanceof Lines both) {
                both.line(line, err);
            } else {
                onLine.accept(line);
            }
        } catch (RuntimeException ignored) {
            // a misbehaving device must not stall the output pump
        }
    }

    private static InputOutput getIO(String tabName) {
        try {
            // never select(): stealing focus on every run is hostile, and a
            // select before the window system settles detaches the output
            // into a broken floating window. The failure toast offers an
            // explicit way in instead.
            return IOProvider.getDefault().getIO("Rack: " + tabName, false);
        } catch (RuntimeException ex) {
            return null; // headless (tests) or window system not ready
        }
    }

    /** Focuses a device's output tab - for explicit user requests only. */
    public static void showOutput(String tabName) {
        try {
            IOProvider.getDefault().getIO("Rack: " + tabName, false).select();
        } catch (RuntimeException ignored) {
            // headless (tests) or window system not ready, as in outputFor
            // above: a request to FOCUS a tab that cannot be focused is not
            // a refusal the caller needs to hear about.
        }
    }
}
