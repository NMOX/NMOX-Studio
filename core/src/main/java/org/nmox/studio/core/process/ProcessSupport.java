package org.nmox.studio.core.process;

import org.nmox.studio.core.util.Threads;
import java.io.BufferedReader;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;

/**
 * One place to launch a developer tool correctly. Every process the IDE
 * spawns — build commands, lsof, docker — needs the same hardening, and
 * it used to be copy-pasted at each launch site (one copy even hardcoded
 * {@code /dev/null}, breaking on Windows). This is that preamble, once:
 *
 * <ul>
 *   <li>the command resolved against the augmented PATH — a Finder-launched
 *       IDE has a bare PATH with no node/npm/git on it;</li>
 *   <li>on Windows, a batch file's arguments quoted for {@code cmd.exe},
 *       which reads them again ({@link BatchCommand});</li>
 *   <li>that same PATH in the child's environment;</li>
 *   <li>empty stdin from the OS null device, so an interactive prompt can't
 *       hang a process that has no terminal attached;</li>
 *   <li>the no-color / non-interactive environment that keeps output clean.</li>
 * </ul>
 */
public final class ProcessSupport {

    private ProcessSupport() {
    }

    /**
     * The per-stream capture ceiling for {@link #runBounded}, in chars
     * (~8 MB at 2 bytes/char). runBounded is for probes and one-shot tool
     * invocations that emit a line or two; a runaway or hostile child that
     * floods stdout — {@code yes}, a build stuck in a reload loop, a probe
     * that hit a spewing server — would otherwise grow the capture buffer
     * without limit until the timeout fires and OOM the whole IDE. Past this
     * ceiling the drains keep reading (so the child still can't deadlock on a
     * full pipe) but stop appending, and the result is flagged truncated.
     */
    static final int MAX_CAPTURE_CHARS = 4 * 1024 * 1024;

    /** The OS null device: {@code /dev/null}, or {@code NUL} on Windows. */
    public static File nullDevice() {
        // BaseUtilities, not Utilities: the latter lives in org-openide-util-ui,
        // which core deliberately does not depend on
        return new File(org.openide.util.BaseUtilities.isWindows() ? "NUL" : "/dev/null");
    }

    /**
     * Where a tool is started when its caller names no folder (3.14.0): the
     * person's own home, never the folder the IDE happened to be started
     * from.
     *
     * <p>A child with no folder of its own inherits the IDE's, and the IDE's
     * is wherever it was launched: {@code /} from the Finder, but the
     * terminal's current folder from the {@code nmox} command, and that is
     * often the clone somebody just made. A tool asked only for its version
     * reads the folder it is started in before it answers. Measured:
     * {@code yarn --version} ran the program a folder's {@code .yarnrc.yml}
     * named as {@code yarnPath}, and {@code python3 -c "import pylsp"}
     * imported the folder's own {@code pylsp.py}. Those are the Environment
     * Doctor's and the language-server probes' exact questions, and both
     * were asked with no folder. What sits in the home folder is the
     * person's own configuration, which their tools read everywhere anyway.
     *
     * <p>A home that is not an absolute path is no home (3.17.0): a JVM
     * that cannot find one reports {@code ?}, and a relative name resolves
     * against the launch folder, the one place this method exists to avoid.
     */
    public static File neutralDir() {
        return neutralDir(System.getProperty("user.home"), System.getProperty("java.io.tmpdir"));
    }

    static File neutralDir(String home, String tmp) {
        File dir = home == null || home.isBlank() ? null : new File(home);
        return dir != null && dir.isAbsolute() && dir.isDirectory() ? dir : new File(tmp);
    }

    /**
     * A hardened ProcessBuilder for a dev-tool command line. It starts in
     * {@link #neutralDir()} until the caller names the folder it means, with
     * {@link #startIn}.
     */
    public static ProcessBuilder builder(List<String> command) {
        ProcessBuilder pb = new ProcessBuilder(
                        BatchCommand.toStart(ToolLocator.resolveCommand(command)))
                .redirectInput(nullDevice());
        Map<String, String> env = pb.environment();
        setVariable(env, "PATH", ToolLocator.augmentedPath());
        env.put("npm_config_yes", "true");   // npx auto-confirms downloads
        env.put("NO_COLOR", "1");             // tools that honor it skip ANSI
        // -u is for one Python only: Django's server starts a second one that
        // kept its address to itself until its buffer was full
        env.put("PYTHONUNBUFFERED", "1");
        return startIn(pb, null);
    }

    /**
     * Names the folder a process starts in, and with it what any git that
     * process starts may find (3.17.0). THE way a folder is set: a
     * {@code ProcessBuilder.directory(File)} anywhere else in the product
     * fails the build ({@code SpawnSiteTrustLedgerTest}).
     *
     * <p><b>Why here.</b> Until 3.17.0 the IDE guarded the git commands it
     * issued itself, and every tool it started was free to start git on its
     * own: {@code git status} from a rack device a person dropped in,
     * {@code go build} (which stamps the binary with the repository's
     * state), a build script that runs {@code git describe}. Each of those
     * looked for a repository by walking UP from the folder it was started
     * in, found one the person had never been asked about, and ran the
     * program that repository's configuration named. What a tool will ask
     * git cannot be read off its command line, so the limit is put where
     * every child inherits it: the environment.
     *
     * <p><b>What every child gets</b> ({@link #gitFence}), measured with git
     * 2.54.0, go 1.27.5, cargo 1.95.0 and npm 11.21.3 before it was relied on:
     * <ul>
     *   <li>{@code GIT_CEILING_DIRECTORIES}: git does not look for a
     *       repository above the folder the person trusted. A trusted
     *       folder inside somebody else's repository is, to git, a folder
     *       with no repository.</li>
     *   <li>{@code core.fsmonitor=false}, handed over as
     *       {@code GIT_CONFIG_COUNT/KEY/VALUE}: the one setting that makes a
     *       plain {@code git status} run a program. Git reads this form
     *       above every configuration FILE (the repository's, an included
     *       one, a worktree's), and hands it on to the git it starts inside
     *       a nested repository.</li>
     *   <li>none of this process's own {@code GIT_*} variables except the
     *       person's preferences ({@link #keepsInherited}): a
     *       {@code GIT_DIR} the IDE happened to be launched with would
     *       answer for every folder.</li>
     * </ul>
     *
     * <p><b>What this does not do</b>, each measured: a tool that passes
     * its own {@code -c core.fsmonitor=…} on git's command line wins (git
     * reads the command line above the environment); a folder whose
     * {@code .git} is a pointer to a repository elsewhere is found whatever
     * the ceiling, which is why such a folder is not started in at all
     * ({@code WorkspaceTrust.start}); and a tool that finds the enclosing
     * repository BY ITSELF and starts git there ({@code go build} does) is
     * not stopped by a ceiling, which only limits git's own search.
     *
     * <p>On Windows a batch file started here does not take a program from
     * a folder nobody was asked about: {@link BatchCommand#looksInFolder}.
     *
     * <p>There too, a program named by a path from this folder
     * ({@code ./vendor/bin/phpunit}) is looked for in it:
     * {@link BatchCommand#ofFolder}.
     *
     * @param dir the folder; null for {@link #neutralDir()}
     */
    public static ProcessBuilder startIn(ProcessBuilder pb, File dir) {
        File folder = dir != null ? dir : neutralDir();
        pb.directory(folder);
        Map<String, String> env = pb.environment();
        env.keySet().removeIf(name -> isGitVariable(name) && !keepsInherited(name));
        env.putAll(gitFence(folder));
        if (dir != null) {
            pb.command(BatchCommand.ofFolder(pb.command(), dir, org.openide.util.BaseUtilities.isWindows()));
        }
        BatchCommand.limitSearch(pb, folder);
        return pb;
    }

    /**
     * Sets a variable of a process that is about to start, in place of the
     * one it has. THE way {@code PATH} is set: {@code environment().put}
     * anywhere else fails the build ({@code ProgramLookupLedgerTest}).
     *
     * <p>Windows takes {@code Path} and {@code PATH} for one variable. The
     * map of {@link ProcessBuilder#environment()} does not: it kept the
     * machine's {@code Path} and {@code put} added a second, so every tool
     * was started with both. Measured (3.24.1): git put its own folder into
     * one, the shell it starts read the other, and {@code git submodule}
     * failed on every Windows machine when the IDE started it.
     */
    public static void setVariable(Map<String, String> environment, String name, String value) {
        setVariable(environment, name, value, org.openide.util.BaseUtilities.isWindows());
    }

    static void setVariable(Map<String, String> environment, String name, String value, boolean windows) {
        if (windows) {
            environment.keySet().removeIf(there -> there.equalsIgnoreCase(name));
        }
        environment.put(name, value);
    }

    private static boolean isGitVariable(String name) {
        return name.toUpperCase(java.util.Locale.ROOT).startsWith("GIT_");
    }

    /**
     * Whether a {@code GIT_*} variable of the IDE's own environment reaches
     * a child. An allowlist: the person's identity, editor, pager, the way
     * they reach a remote, and their large-file settings. Everything else is dropped, and that is
     * what points git at a repository ({@code GIT_DIR},
     * {@code GIT_WORK_TREE}, {@code GIT_COMMON_DIR}, {@code GIT_INDEX_FILE},
     * {@code GIT_OBJECT_DIRECTORY}, {@code GIT_NAMESPACE}), hands it
     * configuration ({@code GIT_CONFIG*}) or moves its ceiling: a git hook
     * or alias that launches the IDE exports several of them.
     */
    public static boolean keepsInherited(String name) {
        String n = name.toUpperCase(java.util.Locale.ROOT);
        return n.startsWith("GIT_AUTHOR_") || n.startsWith("GIT_COMMITTER_")
                || n.startsWith("GIT_SSH") || n.startsWith("GIT_SSL_") || n.startsWith("GIT_HTTP_")
                || n.startsWith("GIT_LFS_")
                || KEPT.contains(n);
    }

    private static final java.util.Set<String> KEPT = java.util.Set.of(
            "GIT_EDITOR", "GIT_SEQUENCE_EDITOR", "GIT_PAGER", "GIT_ASKPASS",
            "GIT_EXEC_PATH", "GIT_MERGE_AUTOEDIT", "GIT_PROXY_COMMAND");

    /**
     * The git variables a process started in {@code folder} carries: see
     * {@link #startIn}. For the one start that is not a
     * {@code ProcessBuilder} (the Ops Hub's terminal).
     *
     * <p>The ceiling is the PARENT of the outermost folder the person
     * trusted that holds {@code folder}, by real path: git resolves the
     * folder it starts in before it compares, so a ceiling spelled through
     * a link does not bind (measured). With no trusted folder around it
     * the ceiling is the folder itself: git may use a repository right
     * there ({@code git init} in a folder the IDE just made) and none
     * above.
     *
     * <p>{@code diff.ignoreSubmodules=dirty} joins only where a
     * repository sits at or above the ceiling, that is, where the
     * process starts inside a repository nobody was asked about (a trusted
     * folder beneath a home folder kept in git; a tool with no folder,
     * started in such a home). A tool that finds that repository by itself
     * and asks git for its status there ({@code go build}) would otherwise
     * have git start a second git inside every clone the outer repository
     * has recorded, under the CLONE's configuration: measured, the clone's
     * hook and filter ran. With it nothing of the clone's ran. Everywhere
     * else it stays out, because it also stops status from telling of
     * uncommitted work in a person's own submodule.
     */
    public static Map<String, String> gitFence(File folder) {
        File real = real(folder != null ? folder : neutralDir());
        return gitFence(real, FolderTrust.find().trustedRoot(real));
    }

    /**
     * {@link #gitFence(File)} with the trust store's answer handed in.
     *
     * @param real the start folder's real path
     * @param root the outermost trusted folder that holds it, a real path, or null
     */
    static Map<String, String> gitFence(File real, File root) {
        File ceiling = root != null && root.getParentFile() != null ? root.getParentFile() : real;
        boolean enclosed = org.nmox.studio.core.util.GitFacts.repositoryAround(ceiling) != null;
        Map<String, String> fence = new java.util.LinkedHashMap<>();
        fence.put("GIT_TERMINAL_PROMPT", "0"); // git fails fast, never prompts
        fence.put("GIT_CEILING_DIRECTORIES", ceiling.getPath());
        fence.put("GIT_CONFIG_COUNT", enclosed ? "2" : "1");
        fence.put("GIT_CONFIG_KEY_0", "core.fsmonitor");
        fence.put("GIT_CONFIG_VALUE_0", "false");
        if (enclosed) {
            fence.put("GIT_CONFIG_KEY_1", "diff.ignoreSubmodules");
            fence.put("GIT_CONFIG_VALUE_1", "dirty");
        }
        return fence;
    }

    /** The folder's real path, links followed; the folder as given where it cannot be read. */
    private static File real(File folder) {
        try {
            return folder.toPath().toRealPath().toFile();
        } catch (IOException | java.nio.file.InvalidPathException | SecurityException ex) {
            return folder.getAbsoluteFile();
        }
    }

    /**
     * What {@link #runBounded} came back with. {@code exitCode} is -1 on
     * timeout; {@code truncated} is true if either stream hit
     * {@link #MAX_CAPTURE_CHARS} and the tail was dropped.
     */
    public record BoundedResult(int exitCode, String stdout, String stderr,
            boolean timedOut, boolean truncated) {
        public boolean ok() {
            return !timedOut && exitCode == 0;
        }
    }

    /**
     * Run a short tool command with a timeout that is actually real.
     *
     * The trap this exists to close: reading a child's output to EOF and only
     * then calling {@code waitFor(timeout)} means the timeout clock never
     * starts while the child sits silent with its pipe open — a wedged tool
     * hangs the caller forever. Here both streams drain on their own threads
     * while {@code waitFor} runs first on the caller's thread; on timeout the
     * child is forcibly killed, which closes both pipes and unblocks the
     * drains. Both streams are always consumed, so a chatty child can never
     * deadlock on a full pipe either.
     *
     * For long-lived or streaming processes (dev servers, REPLs) use
     * CommandExecutor / InteractiveProcess in the rack instead — this is for
     * probes and one-shot tool invocations.
     */
    public static BoundedResult runBounded(List<String> command, File workingDir, Duration timeout)
            throws IOException {
        return runBounded(command, workingDir, timeout, environment -> {
        });
    }

    /**
     * {@link #runBounded(List, File, Duration)} for a caller that must say
     * what the child may inherit: {@code environment} is handed the child's
     * environment after {@link #builder} has prepared it, to remove from or
     * add to. The one caller asks git where a folder's repository is, and
     * a {@code GIT_DIR} or {@code GIT_CONFIG_COUNT} this process happened to
     * inherit would answer for the folder.
     */
    public static BoundedResult runBounded(List<String> command, File workingDir, Duration timeout,
            java.util.function.Consumer<Map<String, String>> environment) throws IOException {
        return runBounded(command, workingDir, timeout, environment, false);
    }

    /**
     * {@link #runBounded(List, File, Duration)} for a command that runs
     * because {@code workingDir} is trusted: refused, with the reason as
     * the exception's message, once that trust was taken back
     * ({@link StartedIn#start}).
     */
    public static BoundedResult runTrusted(List<String> command, File workingDir, Duration timeout) throws IOException {
        return runBounded(command, workingDir, timeout, environment -> {
        }, true);
    }

    private static BoundedResult runBounded(List<String> command, File workingDir, Duration timeout,
            java.util.function.Consumer<Map<String, String>> environment, boolean onTrust) throws IOException {
        ProcessBuilder pb = builder(command);
        if (workingDir != null) {
            startIn(pb, workingDir);
        }
        environment.accept(pb.environment());
        Process p = onTrust ? StartedIn.start(workingDir, pb) : StartedIn.keep(workingDir, pb.start());
        StringBuilder out = new StringBuilder();
        StringBuilder err = new StringBuilder();
        java.util.concurrent.atomic.AtomicBoolean outCut =
                new java.util.concurrent.atomic.AtomicBoolean();
        java.util.concurrent.atomic.AtomicBoolean errCut =
                new java.util.concurrent.atomic.AtomicBoolean();
        Thread outDrain = drain(p.getInputStream(), out, outCut, "nmox-bounded-out");
        Thread errDrain = drain(p.getErrorStream(), err, errCut, "nmox-bounded-err");
        boolean finished;
        try {
            finished = p.waitFor(timeout.toMillis(), TimeUnit.MILLISECONDS);
        } catch (InterruptedException e) {
            killTree(p);
            Thread.currentThread().interrupt();
            throw new IOException("Interrupted waiting for " + command.get(0), e);
        }
        if (!finished) {
            killTree(p);
        }
        joinQuietly(outDrain);
        joinQuietly(errDrain);
        return new BoundedResult(finished ? p.exitValue() : -1,
                snapshot(out), snapshot(err), !finished, outCut.get() || errCut.get());
    }

    private static String snapshot(StringBuilder sb) {
        synchronized (sb) {
            return sb.toString();
        }
    }

    /**
     * Kill the child AND its descendants — descendants first. Killing only
     * the direct child is not enough: a shell that spawned (rather than
     * exec'd) its command — dash on Linux, any {@code cmd &} — leaves a
     * grandchild holding the pipe's write end, and the read side never
     * sees EOF; likewise a debug server whose debuggee must not outlive it.
     * Same lesson the rack's killAndWait descendant sweep encodes.
     *
     * <p>Known limit, Windows only: a grandchild spawned THROUGH an MSYS
     * shell (Git Bash) is invisible to this sweep — MSYS implements exec by
     * starting a new Windows process and exiting the old one, which breaks
     * the parent-PID chain {@link ProcessHandle#descendants()} walks (the
     * same reason taskkill /T fails on Git-Bash trees; a real fix needs Job
     * Objects, outside pure Java). Native Windows process trees — node,
     * npm.cmd→cmd→node, docker — keep intact chains and are swept. Either
     * way runBounded still returns on time: its drain joins are bounded, so
     * a surviving grandchild costs up to 2×5s of tail-drain wait, no hang.
     */
    public static void killTree(Process p) {
        p.descendants().forEach(ProcessHandle::destroyForcibly);
        p.destroyForcibly();
    }

    /**
     * {@link #killTree}, then wait — boundedly — for the whole tree to have
     * actually exited. destroyForcibly is asynchronous: it returns while the
     * OS is still tearing the process down, and on Windows the dying process
     * keeps its open files and working directory locked until it is truly
     * gone — a caller that deletes those files next (a debug session's
     * teardown, JUnit's @TempDir cleanup) races that lock and loses. The
     * descendant snapshot is taken BEFORE the kill, while the parent-PID
     * chain is still walkable.
     *
     * @return true when every process in the tree is confirmed dead within
     *         the timeout; false means something may still be exiting (the
     *         caller can proceed, but file locks may linger)
     */
    public static boolean killTreeAndWait(Process p, Duration timeout) {
        List<ProcessHandle> descendants = p.descendants().toList();
        descendants.forEach(ProcessHandle::destroyForcibly);
        p.destroyForcibly();
        long deadline = System.nanoTime() + timeout.toNanos();

        // Wait for the direct child through the PROCESS api, not its handle.
        // A ProcessHandle's view of "alive" and the Process object's view are
        // NOT the same thing: the handle can report dead (its pid is gone from
        // the OS table) while Process.isAlive() still returns true because the
        // Process has not reaped its exit status yet. Waiting on the handle
        // alone let this method answer "confirmed dead" about a Process the
        // caller can still see alive — which defeats the entire point of the
        // API, since callers delete the files that process was holding open
        // (v1.42.0's Windows file-lock lesson). waitFor() forces the reap, so
        // the verdict below and the caller's own isAlive() agree.
        // Caught on windows-latest by the JDK 25 baseline move (v1.253.0).
        try {
            long left = deadline - System.nanoTime();
            if (left > 0) {
                p.waitFor(left, TimeUnit.NANOSECONDS);
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }

        for (ProcessHandle ph : descendants) {
            long left = deadline - System.nanoTime();
            if (left <= 0) {
                break;
            }
            try {
                ph.onExit().get(left, TimeUnit.NANOSECONDS);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                break;
            } catch (java.util.concurrent.ExecutionException
                    | java.util.concurrent.TimeoutException ignored) {
                // ExecutionException cannot really happen (onExit completes
                // normally); timeout falls through to the aliveness verdict
            }
        }
        // the verdict speaks the caller's language: the Process they hold,
        // plus every descendant handle
        return !p.isAlive() && descendants.stream().noneMatch(ProcessHandle::isAlive);
    }

    private static Thread drain(InputStream stream, StringBuilder into,
            java.util.concurrent.atomic.AtomicBoolean truncated, String name) {
        Thread t = Threads.daemon(() -> {
            try (BufferedReader r = new BufferedReader(
                    new InputStreamReader(stream, StandardCharsets.UTF_8))) {
                char[] buf = new char[4096];
                int n;
                while ((n = r.read(buf)) >= 0) {
                    synchronized (into) {
                        // Append up to the ceiling, then keep looping to drain
                        // the pipe to EOF (discarding the rest) so a chatty child
                        // still can't deadlock — but the heap can't grow without
                        // bound and OOM the IDE. See MAX_CAPTURE_CHARS.
                        int room = MAX_CAPTURE_CHARS - into.length();
                        if (room >= n) {
                            into.append(buf, 0, n);
                        } else {
                            if (room > 0) {
                                into.append(buf, 0, room);
                            }
                            truncated.set(true);
                        }
                    }
                }
            } catch (IOException ignored) {
                // pipe closed by the kill path — the drain's job is done
            }
        }, name);
        t.start();
        return t;
    }

    private static void joinQuietly(Thread t) {
        try {
            // After exit or forcible kill the pipe is closed/closing; this is
            // just letting the last buffered bytes land. Daemon thread — if it
            // somehow outlives the wait, it cannot pin the JVM.
            t.join(5_000);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
