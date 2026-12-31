package org.nmox.studio.rack.service;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;
import java.util.function.Predicate;
import org.nmox.studio.core.process.StartedIn;
import org.nmox.studio.core.trust.TrustRule;
import org.openide.util.NbBundle;
import org.openide.util.RequestProcessor;

/**
 * Takes a yes back (3.24.0), so that it means something: the grant leaves
 * the store, what it let run in the folder is ended, and the next start
 * there asks again.
 *
 * <p>What is ended is every program {@link StartedIn} knows for a folder
 * that was covered and is covered no longer: a device's, Run's, a language
 * server, a debugger and what it debugs. A folder that another yes still
 * covers keeps what it runs. What this cannot end: a container a compose
 * file started (docker keeps it, HARBOR shows it), a program the person
 * typed in the Terminal, and one that has cut itself loose from the program
 * that started it.
 *
 * <p>A start that was allowed just before and happens just after is refused
 * where it happens ({@link StartedIn#start}), and so is the next step of
 * something that asked once for all its steps.
 *
 * <p>The rack needs no more than that. A rack in an untrusted folder
 * carries nothing on its cables, and it asks the store at every signal.
 */
@NbBundle.Messages({
    "# after trust was taken back in Options; {0} = how many folders, {1} = how many running programs were stopped",
    "TrustWithdrawal_done=Folders whose trust was taken back: {0}. Programs stopped there: {1}.",
    "# {0} = how many programs did not end",
    "TrustWithdrawal_still=Trust was taken back, but some programs started there could not be stopped: {0}. They end when NMOX Studio closes.",
    "# {0} = the folder a tool was to be started in, a path",
    "TrustWithdrawal_refused=Nothing was started in {0}: its trust was taken back. Start it again to be asked again.",
    "TrustWithdrawal_notStored=Trust was taken back for this session, but that could not be saved: the folders may be trusted again after a restart."
})
public final class TrustWithdrawal {

    /** How long a program has to end by itself. */
    private static final Duration GRACE = Duration.ofSeconds(3);

    private static final RequestProcessor STORE = new RequestProcessor("Workspace Trust taken back", 1);
    private static final RequestProcessor LANE = new RequestProcessor("Programs end with their folder's trust", 1);

    private static final List<Consumer<Collection<File>>> LISTENERS = new CopyOnWriteArrayList<>();

    /** Ends what the rack runs, and returns when it is over. Tests replace it. */
    static volatile Runnable stopRack = TrustWithdrawal::stopRackAndWait;

    private TrustWithdrawal() {
    }

    /** Told, off the event thread, once a yes was taken back and what ran on it is over. */
    public static void addListener(Consumer<Collection<File>> listener) {
        LISTENERS.add(listener);
    }

    static void removeListenerForTest(Consumer<Collection<File>> listener) {
        LISTENERS.remove(listener);
    }

    /**
     * The places of every yes taken back this session. Nothing that runs on
     * trust starts in one of them until there is a new yes for it.
     */
    private static final java.util.Set<Path> TAKEN_BACK = java.util.concurrent.ConcurrentHashMap.newKeySet();

    static {
        StartedIn.fence(TrustWithdrawal::refusal);
    }

    /** The sentence for a start in a folder whose trust was taken back and that no yes covers now; null for every other. */
    static String refusal(File folder) {
        if (TAKEN_BACK.isEmpty() || !within(folder, TAKEN_BACK) || WorkspaceTrust.isTrusted(folder)) {
            return null;
        }
        return Bundle.TrustWithdrawal_refused(WorkspaceTrust.plainly(folder.getAbsolutePath(), 160));
    }

    /** Whether it lies in one of {@code places}, as it is written or where its links lead. The disk is asked last. */
    private static boolean within(File folder, Collection<Path> places) {
        Path written = TrustRule.written(folder);
        if (places.stream().anyMatch(written::startsWith)) {
            return true;
        }
        File place = TrustRule.place(folder);
        return place != null && places.stream().anyMatch(place.toPath()::startsWith);
    }

    static void forgetForTest() {
        TAKEN_BACK.clear();
    }

    /**
     * Takes the yeses back at once, and ends what ran on them on a lane of
     * its own: that waits for programs and may wait for a disk, and a second
     * OK must not wait for the first one's programs.
     */
    public static void withdraw(Collection<File> folders) {
        List<File> these = List.copyOf(folders);
        STORE.post(() -> {
            boolean stored = takeBack(these);
            LANE.post(() -> SpokenRefusal.say(endWhatRan(these, stored)));
        });
    }

    /**
     * Both halves, one after the other.
     *
     * @param folders the yeses to take back, as {@link WorkspaceTrust#trustedFolders} names them
     * @return what to tell the person
     */
    static String withdrawNow(Collection<File> folders) {
        return endWhatRan(folders, takeBack(folders));
    }

    /** The store's half. No disk is asked where a folder is: one that does not answer must not keep the others trusted. */
    private static boolean takeBack(Collection<File> folders) {
        // the fence first, the grant second: a start in between still goes ahead, and is on the list that is read next
        folders.forEach(folder -> TAKEN_BACK.add(TrustRule.written(folder)));
        TrustAnswers.withdrew(folders);
        return TrustRule.withdraw(folders);
    }

    private static String endWhatRan(Collection<File> folders, boolean stored) {
        java.util.Set<Process> programs = new java.util.LinkedHashSet<>();
        java.util.Set<ProcessHandle> left = new java.util.LinkedHashSet<>();
        quietly("what was allowed above the folders", TrustRule::forgetAboveNoFolder);
        quietly("where the folders are", () -> {
            for (File folder : folders) {
                File place = TrustRule.place(folder);
                if (place != null) {
                    TAKEN_BACK.add(place.toPath());
                }
            }
        });
        List<Path> places = new ArrayList<>();
        for (File folder : folders) {
            places.add(TrustRule.written(folder));
            File place = TrustRule.place(folder);
            if (place != null) {
                places.add(place.toPath());
            }
        }
        // asked of the store now, so that a folder another yes covers is left alone
        Predicate<File> ended = dir -> within(dir, places) && !WorkspaceTrust.isTrusted(dir);
        quietly("the programs that run there", () -> programs.addAll(StartedIn.running(ended)));
        quietly("the rack", () -> {
            File aimed = aimed();
            if (aimed != null && ended.test(aimed)) {
                stopRack.run(); // first: its devices then say they were stopped, and not that they failed
            }
        });
        quietly("the programs that ran there", () -> {
            // again, for one that came on the list while the others were ended;
            // the fence ends one that comes later still
            for (int look = 0; look < 3; look++) {
                List<Process> there = StartedIn.running(ended);
                if (there.isEmpty()) {
                    break;
                }
                programs.addAll(there);
                left.addAll(StartedIn.end(there, GRACE));
            }
        });
        for (Consumer<Collection<File>> listener : LISTENERS) {
            quietly("a listener", () -> listener.accept(folders));
        }
        List<String> said = new ArrayList<>();
        if (!stored) {
            said.add(Bundle.TrustWithdrawal_notStored());
        }
        long still = left.stream().filter(ProcessHandle::isAlive).count();
        if (still > 0) {
            said.add(Bundle.TrustWithdrawal_still(String.valueOf(still)));
        }
        if (said.isEmpty()) {
            long over = folders.stream().filter(folder -> !WorkspaceTrust.isTrusted(folder)).count();
            said.add(Bundle.TrustWithdrawal_done(String.valueOf(over), String.valueOf(programs.size())));
        }
        return String.join(" ", said);
    }

    /** One step's failure does not keep the others from being taken: the grant is gone already. */
    private static void quietly(String what, Runnable step) {
        try {
            step.run();
        } catch (RuntimeException | LinkageError ex) {
            java.util.logging.Logger.getLogger(TrustWithdrawal.class.getName()).log(java.util.logging.Level.WARNING,
                    "after trust was taken back, this failed: " + what, ex);
        }
    }

    /** The folder the rack is aimed at. Tests replace it. */
    static volatile java.util.function.Supplier<File> aim = () -> RackService.getDefault().getRack().getProjectDir();

    private static File aimed() {
        return aim.get();
    }

    private static void stopRackAndWait() {
        CountDownLatch over = new CountDownLatch(1);
        if (RackService.getDefault().getRack().stopAllAsync(over::countDown)) {
            try {
                over.await(10, TimeUnit.SECONDS);
            } catch (InterruptedException ex) {
                Thread.currentThread().interrupt();
            }
        }
    }

    /** Where macOS and Linux hang other disks and servers, under the root. */
    private static final List<String> MOUNTS = List.of("Volumes", "media", "run/media", "mnt", "net", "Network");

    /**
     * Whether {@code folder} is gone, and not merely out of reach: a folder
     * on a disk that is not plugged in, or on a server that is away, is not
     * there either and is trusted for when it is back. So it counts as gone
     * only where the folder it would be a disk's or a server's own part of
     * is there. Reads the disk, and may wait for a slow one.
     */
    public static boolean isGone(File folder) {
        Path at = TrustRule.written(folder);
        if (!Files.notExists(at)) {
            return false; // there, or the disk would not say
        }
        Path root = at.getRoot();
        if (root == null || !Files.isDirectory(root)) {
            return false; // a drive letter or a share that is away
        }
        if (File.separatorChar == '\\') {
            return true; // its other disks have roots of their own, and that one is there
        }
        for (String name : MOUNTS) {
            Path mounts = root.resolve(name);
            if (at.startsWith(mounts)) {
                // /Volumes/Disk, /mnt/disk; /media/person/Disk and /run/media/person/Disk
                int own = mounts.getNameCount() + (mounts.endsWith("media") ? 2 : 1);
                return at.getNameCount() > own && Files.isDirectory(root.resolve(at.subpath(0, own)));
            }
        }
        return true;
    }
}
