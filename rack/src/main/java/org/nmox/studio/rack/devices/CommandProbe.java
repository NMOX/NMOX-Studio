package org.nmox.studio.rack.devices;

import org.nmox.studio.core.util.Threads;
import java.io.File;
import java.io.IOException;
import java.time.Duration;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.IntConsumer;
import java.util.function.Predicate;
import java.util.logging.Level;
import java.util.logging.Logger;
import org.nmox.studio.core.process.ProcessSupport;
import org.nmox.studio.rack.service.WorkspaceTrust;

/**
 * A quiet helper for short status probes (current git branch, version
 * checks). Unlike CommandExecutor it opens no Output tab and is meant
 * for commands that finish in milliseconds. Runs are bounded: a wedged
 * probe (git waiting on a dead network mount) is killed after
 * {@link #TIMEOUT} instead of leaking a thread and a child process on
 * every project switch.
 *
 * <p><b>A probe waits for Workspace Trust (3.14.0).</b> Its argv is fixed,
 * and until 3.14.0 that was taken to mean nothing of a project's could
 * run. It can: the tool is started IN the project folder, and every one
 * of these tools reads that folder before it answers. Measured on an
 * untrusted clone whose own saved rack mounted the devices: {@code mix
 * hex.info} evaluated the clone's {@code mix.exs}, {@code npm view} asked
 * the registry the clone's {@code .npmrc} named (with a value of this
 * machine's environment spliced into the address), and {@code git status}
 * ran the program the clone's {@code .git/config} named as its
 * {@code core.fsmonitor}. So the question asked before every spawn is the
 * one asked before a Run: is this folder trusted. git asks its own form
 * of it ({@link WorkspaceTrust#gitMayRun}: the folder and the repository
 * git itself names from it, both inside a trusted folder; 3.17.0).
 * A probe that waits spawns nothing and answers {@link #NOT_TRUSTED};
 * the device says so on its faceplate, and probes again when the grant
 * arrives ({@code RackService} re-announces the project to the rack).
 */
final class CommandProbe {

    private static final Logger LOGGER = Logger.getLogger(CommandProbe.class.getName());

    /** Probes are `git branch`-sized; anything slower is wedged, not busy. */
    private static final Duration TIMEOUT = Duration.ofSeconds(15);

    /** The exit code of a probe that never ran: its folder is not trusted. No process answers this. */
    static final int NOT_TRUSTED = -2;

    /**
     * What a version read-out says while its probe waits for trust. Short on
     * purpose: the read-out shows about 24 characters, and "trust to check"
     * after "vite 7.0.0 → " was cut to "trust to ch…" (seen in the walk).
     */
    static final String WAITS_FOR_TRUST = "needs trust";

    /** Whether a tool may be started in a folder without asking. Tests replace these. */
    static volatile Predicate<File> trusted = WorkspaceTrust::mayStart;

    /** The same question in git's form. */
    static volatile Predicate<File> gitTrusted = WorkspaceTrust::gitMayRun;

    private CommandProbe() {
    }

    /** True when {@code command} is git, by its tool's file name, whatever folder it was found in. */
    static boolean isGit(List<String> command) {
        if (command.isEmpty()) {
            return false;
        }
        String tool = new File(command.get(0)).getName().toLowerCase(java.util.Locale.ROOT);
        return tool.equals("git") || tool.equals("git.exe");
    }

    /** Whether {@code command} may be started in {@code dir} now. Reads the disk for git: never on the EDT. */
    static boolean mayRun(File dir, List<String> command) {
        return dir != null && (isGit(command) ? gitTrusted : trusted).test(dir);
    }

    /**
     * What a version read-out shows where the registry's answer will go:
     * that the answer is on its way, or that it waits for trust. A
     * faceplate asks this on the event thread, where the decision
     * ({@code WorkspaceTrust.start}) reads the disk and may ask git on a
     * worker and is waited for a quarter of a second at most. An answer not
     * ready by then reads "needs trust" until the probe itself reports.
     */
    static String pending(File dir) {
        return dir != null && trusted.test(dir) ? "checking\u2026" : WAITS_FOR_TRUST;
    }

    static void run(File dir, List<String> command, Consumer<String> onLine, IntConsumer onExit) {
        Thread t = Threads.daemon(() -> {
            int code = -1;
            try {
                if (!mayRun(dir, command)) {
                    // nothing is spawned: the finally reports why
                    code = NOT_TRUSTED;
                    return;
                }
                // ProcessSupport.runBounded: PATH augment, GIT_TERMINAL_PROMPT=0,
                // null-device stdin, both streams drained, waitFor FIRST with a
                // forcible kill on timeout — the whole probe preamble, once.
                ProcessSupport.BoundedResult r =
                        ProcessSupport.runBounded(command, dir, TIMEOUT);
                // the old probe merged stderr into stdout; preserve line-by-line
                // delivery of both (probes are tiny-output), stdout first
                deliverLines(r.stdout(), onLine);
                deliverLines(r.stderr(), onLine);
                code = r.timedOut() ? -1 : r.exitCode();
            } catch (IOException ex) {
                // command unavailable: report failure code
            } finally {
                // onExit fires exactly once, even when a line consumer threw
                onExit.accept(code);
            }
        }, "nmox-rack-probe");
        t.start();
    }

    /** Splits captured output into lines; a throwing consumer skips nothing. */
    private static void deliverLines(String output, Consumer<String> onLine) {
        if (output.isEmpty()) {
            return;
        }
        for (String line : output.split("\n")) {
            String clean = line.endsWith("\r")
                    ? line.substring(0, line.length() - 1) : line;
            try {
                onLine.accept(clean);
            } catch (RuntimeException ex) {
                // the CommandExecutor.safeAccept law: a misbehaving consumer
                // must not swallow the remaining lines or the exit callback
                LOGGER.log(Level.WARNING, "Probe line consumer failed", ex);
            }
        }
    }
}
