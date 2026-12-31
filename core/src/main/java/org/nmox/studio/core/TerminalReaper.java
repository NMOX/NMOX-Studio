package org.nmox.studio.core;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.stream.Stream;
import org.nmox.studio.core.process.WaitingInNmox;
import org.openide.modules.OnStart;
import org.openide.util.BaseUtilities;

/**
 * Hangs up the Terminal's shells when the IDE quits.
 *
 * <p>The platform's Terminal runs each shell under a small helper, the
 * native-execution module's {@code pty}, a child of the IDE's JVM that
 * holds the pseudo-terminal. Walked in 3.2 on the assembled app: after
 * Quit NMOX Studio, and after a TERM, the helper and its {@code zsh}
 * went on running under launchd with nothing attached — an invisible
 * shell per Terminal ever opened, still holding whatever it had started
 * (a dev server keeps its port). Four such pairs from two days earlier
 * were found on the machine that measured it.
 *
 * <p>Only the helper is ended, never the shell: when it exits the kernel
 * hangs up the session, so the shell and its jobs get SIGHUP exactly as
 * they would from closing a terminal window — which is also why a job
 * started with {@code nohup} survives, as it would anywhere else
 * (measured: TERM to the helper, and its {@code zsh} was gone within a
 * second). A process the IDE did not start is never touched: the census
 * is the JVM's own children.
 *
 * <p>A {@code git} still running under a Terminal WITH AN {@code nmox}
 * EDITOR beneath it gets a short grace first: quitting hands every commit
 * message the IDE is holding back to the {@code nmox -w} waiting for it
 * (the edit-request watcher's own shutdown hook), and a hang-up arriving
 * in the same instant would end the {@code git commit} before it could
 * use the message the user saved. Any other git — a {@code git log} in
 * its pager, a commit open in vim — would only hold the quit up, so it
 * gets none (3.2 eighth review).
 *
 * <p>Windows tells Java neither the command line of a process nor, beneath a
 * Cygwin shell, who started it: the helper there has no git among its
 * descendants. So no commit got its grace, and quitting with a message open
 * ended it: {@code git commit} exited 130, nothing was committed and
 * {@code .git/index.lock} was left (measured twice on a runner, 3.24.16).
 * There the edit-request watcher says that somebody waits
 * ({@link WaitingInNmox}), and the git is one with a command file beneath it,
 * which {@code nmox.cmd} is; beneath git itself the chain holds.
 */
@OnStart
public class TerminalReaper implements Runnable {

    /** Registered once per JVM; also the test seam that the hook exists. */
    private static final java.util.concurrent.atomic.AtomicBoolean REGISTERED =
            new java.util.concurrent.atomic.AtomicBoolean();

    @Override
    public void run() {
        register();
    }

    /** Adds the shutdown hook, once. */
    static boolean register() {
        if (REGISTERED.compareAndSet(false, true)) {
            try {
                Runtime.getRuntime().addShutdownHook(new Thread(TerminalReaper::hangUp, "nmox-terminal-reaper"));
            } catch (IllegalStateException alreadyStopping) {
                REGISTERED.set(false); // nothing left to protect
            }
        }
        return REGISTERED.get();
    }

    /** Ends every pty helper among this JVM's children; returns how many were asked. */
    static int hangUp() {
        return hangUp(ProcessHandle.current().children());
    }

    /** How long a git under a Terminal may take to finish once the IDE is quitting. */
    static final long GIT_GRACE_MS = 3_000;

    /** The same on Windows, where {@code nmox.cmd} looks for its answer once a second and starts two programs to do so. */
    static final long GIT_GRACE_WINDOWS_MS = 5_000;

    static int hangUp(Stream<ProcessHandle> children) {
        List<ProcessHandle> helpers = new ArrayList<>();
        children.forEach(h -> {
            if (isPtyHelper(h.info().command().orElse(null))) {
                helpers.add(h);
            }
        });
        awaitGit(helpers, BaseUtilities.isWindows() ? GIT_GRACE_WINDOWS_MS : GIT_GRACE_MS);
        helpers.forEach(ProcessHandle::destroy);
        return helpers.size();
    }

    /** Waits, at most {@code graceMs} in all, for every git that waits in nmox to exit. */
    static void awaitGit(List<ProcessHandle> helpers, long graceMs) {
        long deadline = System.currentTimeMillis() + graceMs;
        for (ProcessHandle git : waitingGits(helpers)) {
            long left = deadline - System.currentTimeMillis();
            if (left <= 0) {
                return;
            }
            try {
                git.onExit().get(left, java.util.concurrent.TimeUnit.MILLISECONDS);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return;
            } catch (java.util.concurrent.ExecutionException
                    | java.util.concurrent.TimeoutException stillRunning) {
                return; // the grace is spent; the hang-up goes ahead
            }
        }
    }

    /** Every git beneath the helpers whose editor is nmox; on Windows every one on the machine, while there is a Terminal. */
    private static List<ProcessHandle> waitingGits(List<ProcessHandle> helpers) {
        if (helpers.isEmpty() || BaseUtilities.isWindows() && !WaitingInNmox.anybody()) {
            return List.of();
        }
        Stream<ProcessHandle> among = BaseUtilities.isWindows() ? ProcessHandle.allProcesses()
                : helpers.stream().flatMap(ProcessHandle::descendants);
        return among.filter(p -> isGit(p.info().command().orElse(null)) && editsInNmox(p)).toList();
    }

    /** Whether a process beneath {@code git} is an {@code nmox} editor request, or on Windows a command file, as nmox.cmd is. */
    static boolean editsInNmox(ProcessHandle git) {
        if (BaseUtilities.isWindows()) {
            return git.descendants().anyMatch(d -> d.info().command()
                    .map(c -> c.toLowerCase(Locale.ROOT).endsWith("\\cmd.exe")).orElse(false));
        }
        return git.descendants().anyMatch(d -> d.info().commandLine()
                .or(() -> d.info().command()).map(TerminalReaper::namesNmox).orElse(false));
    }

    /** Whether a command line runs the {@code nmox} launcher (any spelling of its path or wrapper). */
    static boolean namesNmox(String commandLine) {
        for (String word : commandLine.split("\\s+")) {
            String name = word.replace('\\', '/');
            name = name.substring(name.lastIndexOf('/') + 1);
            if (name.startsWith("nmox")) {
                return true;
            }
        }
        return false;
    }

    /** Whether {@code command} is git itself (any install: Xcode's, Homebrew's, Git for Windows'). */
    static boolean isGit(String command) {
        if (command == null) {
            return false;
        }
        String name = command.replace('\\', '/');
        name = name.substring(name.lastIndexOf('/') + 1);
        return "git".equals(name) || "git.exe".equalsIgnoreCase(name);
    }

    /**
     * Whether {@code command} is the native-execution module's pty helper:
     * a file named {@code pty} in a folder under {@code dlight_<user>} (it
     * is unpacked to {@code $TMPDIR/dlight_<user>/<hash>/<version>/pty}).
     */
    static boolean isPtyHelper(String command) {
        if (command == null) {
            return false;
        }
        // Linux names a running executable whose file was removed
        // "…/pty (deleted)"; Windows would name it pty.exe (7th review)
        String path = command.endsWith(" (deleted)")
                ? command.substring(0, command.length() - " (deleted)".length()) : command;
        String[] parts = path.replace('\\', '/').split("/");
        if (parts.length < 2) {
            return false;
        }
        String name = parts[parts.length - 1];
        if (!("pty".equals(name) || "pty.exe".equalsIgnoreCase(name))) {
            return false;
        }
        for (int i = 0; i < parts.length - 1; i++) {
            if (parts[i].startsWith("dlight_")) {
                return true;
            }
        }
        return false;
    }
}
