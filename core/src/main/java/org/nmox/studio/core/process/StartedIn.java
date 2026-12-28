package org.nmox.studio.core.process;

import java.io.File;
import java.io.IOException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
import java.util.function.Function;
import java.util.function.Predicate;

/**
 * The programs that are running, each with the folder it was started for
 * (3.24.0), so that a folder whose trust is taken back can be cleared of
 * them whoever started them: a device, Run, a language server, a debugger.
 *
 * <p>A program that runs because a folder is trusted is started through
 * {@link #start}, which asks again at the moment of the start: whoever asked
 * the person did so a little earlier, and trust can have been taken back in
 * between. A program that may run in a folder nobody trusts (a git that
 * reads, a language server that only looks) is handed to {@link #keep}.
 * {@code SpawnSiteTrustLedgerTest} holds the list of starters.
 *
 * <p>The folder is the one the program works for, which is not always its
 * working directory: the JavaScript debugger runs beside its own files.
 */
public final class StartedIn {

    private static final Map<Process, File> RUNNING = new ConcurrentHashMap<>();

    /** Says why nothing may start in a folder whose trust was taken back; null for every other. */
    private static volatile Function<File, String> fence = folder -> null;

    /** A start that was refused because the folder's trust was taken back. Its message is for the person. */
    public static final class TakenBack extends IOException {

        private static final long serialVersionUID = 1L;

        TakenBack(String sentence) {
            super(sentence);
        }
    }

    private StartedIn() {
    }

    /**
     * Puts up the fence, which Workspace Trust does.
     *
     * @param why the sentence that refuses a start in a folder, or null. Asked for every start; it may read the disk
     */
    public static void fence(Function<File, String> why) {
        fence = why;
    }

    /** Why nothing may start in {@code folder}: its trust was taken back. Null when it was not. */
    public static String refusal(File folder) {
        return folder == null ? null : fence.apply(folder);
    }

    /**
     * Starts a program that runs because {@code folder} is trusted, and
     * remembers it until it is over.
     *
     * @param folder what it is started for; null for a program that belongs to no folder, which is not remembered
     * @throws TakenBack when the folder's trust was taken back before, or while, it was started; it does not run on
     */
    public static Process start(File folder, ProcessBuilder builder) throws IOException {
        String refused = refusal(folder);
        if (refused != null) {
            throw new TakenBack(refused);
        }
        Process process = keep(folder, builder.start());
        // it is on the list first and the fence is asked second, and whoever
        // takes trust back puts up the fence first and reads the list second:
        // one of the two sees the other
        refused = refusal(folder);
        if (refused != null) {
            ProcessSupport.killTree(process);
            throw new TakenBack(refused);
        }
        return process;
    }

    /**
     * Remembers a program until it is over, whether or not the folder is trusted.
     *
     * @return {@code process}
     */
    public static Process keep(File folder, Process process) {
        if (folder != null) {
            RUNNING.put(process, folder.getAbsoluteFile());
            process.onExit().thenRun(() -> RUNNING.remove(process));
        }
        return process;
    }

    /** The programs still running for a folder that {@code which} names. It may read the disk. */
    public static List<Process> running(Predicate<File> which) {
        List<Process> out = new ArrayList<>();
        for (Map.Entry<Process, File> each : RUNNING.entrySet()) {
            if (each.getKey().isAlive() && which.test(each.getValue())) {
                out.add(each.getKey());
            }
        }
        return out;
    }

    /**
     * Asks every one of {@code programs}, and what each has started, to end;
     * what is still there after {@code grace} is made to. One deadline for
     * all of them. Off the event thread: it waits.
     *
     * <p>What they start meanwhile counts too: a program that looks after
     * another starts it again when it ends, and that one is nobody's child
     * once its keeper is gone.
     *
     * @return what is still running, which is nothing unless the system would not end it
     */
    public static List<ProcessHandle> end(List<Process> programs, Duration grace) {
        Set<ProcessHandle> all = new LinkedHashSet<>();
        for (Process program : programs) {
            // the children first, and while their parent is there to be asked for them
            program.descendants().forEach(all::add);
            all.add(program.toHandle());
        }
        List.copyOf(all).forEach(ProcessHandle::destroy);
        if (!gone(all, System.nanoTime() + grace.toNanos(), false)) {
            gone(all, System.nanoTime() + TimeUnit.SECONDS.toNanos(2), true);
        }
        for (Process program : programs) {
            try {
                // the system's word that it is over comes a moment before Java's (killTreeAndWait)
                program.waitFor(program.toHandle().isAlive() ? 0 : 1000, TimeUnit.MILLISECONDS);
            } catch (InterruptedException ex) {
                Thread.currentThread().interrupt();
            }
        }
        return all.stream().filter(ProcessHandle::isAlive).toList();
    }

    /** Waits for all of them, and for what they start meanwhile, which joins them. */
    private static boolean gone(Set<ProcessHandle> all, long until, boolean force) {
        while (true) {
            List<ProcessHandle> keepers = new ArrayList<>();
            for (ProcessHandle each : List.copyOf(all)) {
                List<ProcessHandle> its = each.isAlive() ? each.descendants().toList() : List.of();
                if (!its.isEmpty()) {
                    keepers.add(each);
                    all.addAll(its);
                }
            }
            if (force) {
                // whoever could start another goes first
                keepers.forEach(ProcessHandle::destroyForcibly);
                all.forEach(ProcessHandle::destroyForcibly);
            }
            if (all.stream().noneMatch(ProcessHandle::isAlive)) {
                return true;
            }
            if (System.nanoTime() - until >= 0) {
                return false;
            }
            try {
                Thread.sleep(40);
            } catch (InterruptedException ex) {
                Thread.currentThread().interrupt();
                return false;
            }
        }
    }
}
