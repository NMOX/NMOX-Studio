package org.nmox.studio.core.trust;

import java.io.File;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Whether a tool may be started in a folder. Running terminal/process tools
 * (like npm, databases, docker, make) on untrusted external repositories
 * presents safety risks.
 *
 * <p>Two questions live here. {@link #isTrusted} is the store's: has the
 * person said yes to this folder or one that holds it. {@link #start} is
 * the one every door that starts a tool asks (3.17.0): that same answer,
 * then where git says the folder's repository is, and then what lies above
 * the trusted folder that a tool would take (3.23.0, {@link FoldersAbove}).
 * Both go by where the
 * folder really is ({@link #trustedRoot(File)}): its name may be a link's,
 * or written in another letter case.
 *
 * <p>Nobody is asked here. The question, its words and the refusals are
 * {@code WorkspaceTrust}'s, in the rack; whoever has no rack to name asks
 * through {@link org.nmox.studio.core.spi.TrustQuestion}. What changes the
 * store ({@link #trust}, {@link #allowAbove}, {@link #withdraw}) is for the
 * person's own answer and has the callers {@code SpawnSiteTrustLedgerTest}
 * names.
 */
public final class TrustRule {

    private TrustRule() {
    }

    /**
     * True if the person has said yes to the directory or to a folder that
     * holds it. A yes stored for the home folder, the default workspace or
     * a folder above home is not counted, whichever version stored it
     * ({@link #neverOffered}).
     *
     * <p><b>By where the folder really is</b>, the rule {@link #start} goes
     * by too ({@link #trustedRoot(File)}): this is what a rack's cables, a
     * notice and MAESTRO go by, and two rules for one yes disagreed. It
     * compared names until the 3.17.0 review. A project opened through a
     * link, or in another letter case, was trusted for every tool while its
     * cables carried nothing, and the notice that said "not trusted yet"
     * led to a question that was already answered. The other way round, a
     * link inside a trusted project that leads out of it was trusted by its
     * name.
     *
     * <p>Reads the disk. It is asked for every signal a cable carries, so
     * an answer is gone by for two seconds, or until a yes is stored; the
     * event thread waits a short bounded while for a worker, and a folder
     * whose disk does not answer in that time is not trusted.
     */
    public static boolean isTrusted(File dir) {
        if (dir == null) {
            return false;
        }
        String key = dir.getAbsolutePath();
        long version = GRANTS_VERSION.get();
        Trusted known = TRUSTED.get(key);
        if (known != null && known.version() == version && System.nanoTime() - known.at() < TRUSTED_FOR_NANOS) {
            return known.yes();
        }
        java.util.function.BooleanSupplier look = () -> {
            boolean yes = trustedRoot(place(dir), null) != null;
            TRUSTED.put(key, new Trusted(yes, version, System.nanoTime()));
            return yes;
        };
        if (!java.awt.EventQueue.isDispatchThread()) {
            return look.getAsBoolean();
        }
        java.util.concurrent.atomic.AtomicBoolean answer = new java.util.concurrent.atomic.AtomicBoolean();
        try {
            LOOK.post(() -> answer.set(look.getAsBoolean())).waitFinished(EDT_WAIT_LOOK_MS);
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
        }
        return answer.get();
    }

    /** One answer of {@link #isTrusted}, the version of the stored yeses it was worked out from, and when. */
    private record Trusted(boolean yes, long version, long at) {
    }

    private static final Map<String, Trusted> TRUSTED = new java.util.concurrent.ConcurrentHashMap<>();

    /** Moves whenever a yes is stored: an answer worked out before it is not an answer after it. */
    private static final java.util.concurrent.atomic.AtomicLong GRANTS_VERSION = new java.util.concurrent.atomic.AtomicLong();

    /** How long an answer is gone by: which folder a name leads to changes when a link is re-pointed. */
    private static final long TRUSTED_FOR_NANOS = java.util.concurrent.TimeUnit.SECONDS.toNanos(2);

    private static final org.openide.util.RequestProcessor LOOK =
            new org.openide.util.RequestProcessor("trust-look", 2);

    /**
     * Whether a folder {@code dir} is spelled beneath is really inside a
     * trusted one, so that an untrusted {@code dir} is a link leading out:
     * for the words of a question, never for its answer.
     */
    private static boolean leadsOutOfATrustedFolder(File dir) {
        for (File f = OwnFolders.written(dir).toFile().getParentFile(); f != null; f = f.getParentFile()) {
            if (trustedRoot(GitWhere.real(f), null) != null) {
                return true;
            }
        }
        return false;
    }

    /**
     * Where {@code folder} really is: its real path, links followed. For a
     * folder that is not there, the real path of the nearest folder above
     * it that is, and the rest as written. Null for a link that leads
     * nowhere, and where the disk will not say.
     */
    public static File place(File folder) {
        java.util.ArrayDeque<String> missing = new java.util.ArrayDeque<>();
        // by path: \\server above \\server\share is no folder (see FoldersAbove.of), and one
        // project trusted on a server that is away would have failed every question here
        for (Path at = OwnFolders.written(folder); at != null; at = at.getParent()) {
            File f = at.toFile();
            // the folder as it is spelled first: a ".." after a link is the disk's to work out
            File real = GitWhere.real(missing.isEmpty() ? folder.getAbsoluteFile() : f);
            if (real != null) {
                Path there = real.toPath();
                for (String name : missing) {
                    there = there.resolve(name);
                }
                return there.toFile();
            }
            if (java.nio.file.Files.exists(f.toPath(), java.nio.file.LinkOption.NOFOLLOW_LINKS)) {
                return null; // it is there and leads nowhere, or cannot be read
            }
            missing.push(f.getName());
        }
        return null;
    }

    /**
     * Stores a yes for the directory, then tells whoever was waiting.
     *
     * <p>Not for the home folder, the default workspace or a folder above
     * home, whoever asks and however the folder is spelled (3.17.0): this
     * is the one place a yes is stored, so the refusal is here and not
     * only in the doors that lead to it.
     *
     * @return whether the yes was stored
     */
    public static boolean trust(File dir) {
        if (dir == null) {
            return false;
        }
        if (neverOffered(dir)) {
            java.util.logging.Logger.getLogger(TrustRule.class.getName()).log(
                    java.util.logging.Level.INFO,
                    "no yes is stored for {0}: it is the home folder, the default workspace or a folder above home", dir);
            return false;
        }
        // where the folder really is, not the name it was opened by: a yes given through a
        // link would otherwise follow the link to wherever it is pointed next
        File place = place(dir);
        if (place == null) {
            return false; // a link that leads nowhere: there is nothing to say yes to
        }
        TrustStore.keep(place.getPath());
        forgetGitAnswers(); // what git may use has changed
        tellGranted(dir);
        return true;
    }

    /**
     * The folders the person said yes to and that count, as they are stored,
     * in the order of their names (3.24.0). An old yes for the home folder
     * is not among them: it is not used ({@link #setAside}). Reads the disk.
     */
    public static List<File> trustedFolders() {
        List<File> out = new ArrayList<>();
        for (String name : TrustStore.names()) {
            File folder = new File(name);
            if (!neverOffered(folder)) {
                out.add(folder);
            }
        }
        out.sort(org.nmox.studio.core.util.Collate.byDisplayName(File::getPath)); // a person reads the list
        return out;
    }

    /**
     * Takes back the yes for each of {@code folders}, as {@link
     * #trustedFolders} names them. The next start there asks again.
     *
     * <p>This is the store's half: what is running in the folders is ended
     * by {@code TrustWithdrawal} (rack), the one caller.
     *
     * @return whether the store kept it: false, and the yes is gone for this
     *         session and may be back in the next
     */
    public static boolean withdraw(java.util.Collection<File> folders) {
        boolean kept = TrustStore.drop(folders);
        forgetGitAnswers();
        return kept;
    }

    /** What was allowed above a folder goes with the last trusted folder that needed it. Reads the disk. */
    public static void forgetAboveNoFolder() {
        List<Path> left = new ArrayList<>();
        for (File folder : trustedFolders()) {
            File place = place(folder);
            left.add(place == null ? OwnFolders.written(folder) : place.toPath());
        }
        FoldersAbove.keepOnlyFor(left);
    }

    /** Outside every lock: a listener asks isTrusted, and may start a process. */
    private static void tellGranted(File dir) {
        for (java.util.function.Consumer<File> listener : GRANT_LISTENERS) {
            try {
                listener.accept(dir);
            } catch (RuntimeException | LinkageError ex) {
                java.util.logging.Logger.getLogger(TrustRule.class.getName()).log(
                        java.util.logging.Level.INFO, "a trust listener failed for " + dir, ex);
            }
        }
    }

    /**
     * Stores a yes to what lies above {@code dir} ({@link FoldersAbove}),
     * then tells whoever was waiting. What wakes is every trusted folder
     * beneath the folders in question, {@code dir}'s first, and each is
     * named itself: a listener takes the folder it is handed for trusted
     * with all that is in it, and the folders above are not.
     *
     * <p>The yes counts when this returns. The telling is a worker's: it
     * looks up where every trusted folder really is, and with some thousand
     * of them, or one on a disk that does not answer, that held the event
     * thread a button was pressed on.
     */
    public static void allowAbove(File dir, List<Above> shown) {
        FoldersAbove.allow(shown);
        forgetGitAnswers();
        WAKE.post(() -> wakeBeneath(dir, shown));
    }

    private static final org.openide.util.RequestProcessor WAKE =
            new org.openide.util.RequestProcessor("trust-wake", 1);

    /** Test hook: returns once everybody was told. */
    static void awaitWakeForTest() {
        WAKE.post(() -> { }).waitFinished();
    }

    private static void wakeBeneath(File dir, List<Above> shown) {
        java.util.Set<File> wake = new java.util.LinkedHashSet<>();
        File root = trustedRoot(GitWhere.real(dir), null);
        wake.add(root != null ? root : dir);
        for (String name : TrustStore.names()) {
            if (wake.size() >= WAKE_AT_MOST) {
                break;
            }
            // by the one rule: a stored name that no longer counts (~/NMOX, from an older version) wakes nobody
            File granted = trustedRoot(GitWhere.real(new File(name)), null);
            if (granted != null && shown.stream().anyMatch(above -> granted.toPath().startsWith(above.folder().toPath()))) {
                wake.add(granted);
            }
        }
        wake.forEach(TrustRule::tellGranted);
    }

    /** How many trusted folders one yes wakes; the others are looked at when something is next started in them. */
    private static final int WAKE_AT_MOST = 32;

    /** Whether everything a tool would take from {@code folder} itself, a folder above a project, was allowed by the person. */
    public static boolean allowedAbove(File folder) {
        return folder != null && FoldersAbove.allowed(folder);
    }

    /**
     * Whether a formatter that looks above for itself ({@link #mayStartHere})
     * must wait all the same: a version manager's file lies above, and a
     * shim that stands in front of the formatter would do as it says.
     */
    public static boolean versionChosenAbove(File dir) {
        Start start = start(dir, false);
        return start.answer() == StartAnswer.NOT_YET || FoldersAbove.choosesAVersion(start.above());
    }

    /**
     * What waits for trust hears of a grant here (3.5.10), from whichever
     * door it came through: the Run prompt, the git chip's menu, a
     * notification's click. Before this each door refreshed only its own
     * surface: trusting a folder at the Run prompt left the git chip without
     * its count until the next poll and the language servers off until the
     * file was reopened. The folder handed over is the one that was trusted;
     * its subfolders are trusted with it. Called on the thread that granted,
     * which may be the event thread: a listener posts its work.
     */
    public static void addGrantListener(java.util.function.Consumer<File> listener) {
        GRANT_LISTENERS.add(listener);
    }

    public static void removeGrantListener(java.util.function.Consumer<File> listener) {
        GRANT_LISTENERS.remove(listener);
    }

    private static final java.util.List<java.util.function.Consumer<File>> GRANT_LISTENERS =
            new java.util.concurrent.CopyOnWriteArrayList<>();

    /**
     * The main repository that a yes to {@code asked} covers too, or null:
     * {@code asked} is a linked worktree of a repository nobody trusted.
     * The question names both.
     */
    public static File coveredWith(File asked) {
        File real = GitWhere.real(asked);
        KeptElsewhere.Question question = real == null ? null
                : KeptElsewhere.question(real, part -> trustedRoot(part) != null);
        return question != null && real.equals(question.ask()) ? question.with() : null;
    }

    /** What {@link #start} decided. */
    public enum StartAnswer {
        /** A tool may be started in the folder. */
        STARTS,
        /** Not until {@link Start#folder} is trusted, and that folder may be asked about. */
        ASK,
        /** No: {@link Start#folder} is the home folder, the default workspace or a folder above home, which nobody is asked about. */
        NEVER,
        /** No: the folder is trusted and its repository is kept in {@link Start#folder}, which is not. A yes to the folder itself would not change it. */
        OUTSIDE,
        /** No: git did not say where the folder's repository is (it was silent, or its answer could not be read). */
        UNSURE,
        /** No: {@link Start#folder} is a link that leads nowhere, or cannot be read. */
        GONE,
        /**
         * No: {@link Start#folder}'s name has a character in it that git
         * cannot be told apart from its own: the separator of a list of
         * folders, or a line break.
         */
        RENAME,
        /**
         * Not until the person has been asked about {@link Start#above}: the
         * folder is trusted, and a tool started there would take programs
         * or settings from folders above it that nobody was asked about.
         * {@link Start#folder} is the nearest.
         */
        ABOVE,
        /** Asked on the event thread, and the answer was not ready within the short wait allowed there. */
        NOT_YET
    }

    /** What git said about the folder, where it was asked. */
    public enum Git {
        /** Git was not asked: the folder is not trusted, or is not there. */
        NOT_ASKED,
        /** No repository at the folder or between it and the trusted folder. */
        NONE,
        /** A repository git will use from the folder. */
        HERE,
        /** There may be a repository, and no git on this computer to use it. */
        NOT_INSTALLED,
        /** Git would not or could not say; {@link Start#said} is its first line, where it gave one. */
        COULD_NOT_SAY
    }

    /**
     * @param folder for {@link StartAnswer#ASK}, {@link StartAnswer#NEVER}
     *        and {@link StartAnswer#OUTSIDE}, the folder the answer turns
     *        on. For {@link StartAnswer#STARTS} with {@link Git#NONE}, the
     *        top folder of a repository AROUND the trusted folder that git
     *        is kept from using, or null when there is none
     * @param said git's own first line for {@link Git#COULD_NOT_SAY}, else empty
     * @param repository true when {@code folder} is not the folder that was
     *        asked about but the repository it is part of or kept in
     * @param above for {@link StartAnswer#ABOVE}, the folders above and what was found in each, nearest first; else empty
     */
    public record Start(StartAnswer answer, File folder, Git git, String said, boolean repository, List<Above> above) {

        public Start(StartAnswer answer, File folder, Git git, String said, boolean repository) {
            this(answer, folder, git, said, repository, List.of());
        }

        public boolean starts() {
            return answer == StartAnswer.STARTS;
        }
    }

    /**
     * A folder above a trusted one, by its real path, and the names of what lies in it that a tool would take.
     */
    public record Above(File folder, List<String> names) {

        /** Among the names, stands for "something here could not be looked at": doubt is asked about, like a name. */
        public static final String UNREADABLE = "?";
    }

    /**
     * Whether a tool may be started in {@code folder} now, nobody asked:
     * {@link #start} with nothing but its yes or no. For whoever works in
     * the background (a save, a timer, a status line), where a question
     * would interrupt.
     */
    public static boolean mayStart(File folder) {
        return folder != null && start(folder, false).starts();
    }

    /**
     * {@link #mayStart} without the look at what lies above: the folder is
     * trusted, and so is its repository. For git, for reading a file of the
     * folder's own, and for a formatter that looks above for itself.
     */
    public static boolean mayStartHere(File folder) {
        return folder != null && startHere(folder, false).starts();
    }

    /**
     * Whether git itself may be started in {@code folder} by the IDE on
     * its own account (a count for the status line, a line's author, a
     * ship check): a tool may start there, and git has a repository to
     * work in from there.
     */
    public static boolean gitMayRun(File folder) {
        if (folder == null) {
            return false;
        }
        Start start = startHere(folder, false);
        return start.starts() && start.git() == Git.HERE;
    }

    /** Run each time git's answers are forgotten: see {@link #whenForgotten}. */
    private static volatile Runnable forgotten = () -> {
    };

    /**
     * What is to happen whenever git's answers are forgotten, because the
     * IDE was aimed again or what is trusted has changed, and before anybody
     * hears of a new yes. Workspace Trust has one thing: a refusal it said
     * once may be said again. One hook and no list: a second caller takes the
     * first one's place, and {@code SpawnSiteTrustLedgerTest} names the one.
     */
    public static void whenForgotten(Runnable then) {
        forgotten = then;
    }

    /** Forgets what git said about where repositories are: another project was opened, or a yes was stored. */
    public static void forgetGitAnswers() {
        // first of all: whatever was worked out before this line is of an older version from here on
        GRANTS_VERSION.incrementAndGet();
        GitWhere.forget();
        SEEN.clear();
        LOOKING.clear();
        OWED.clear();
        GRANT_REAL.clear();
        TRUSTED.clear();
        try {
            forgotten.run(); // and what was refused before may be said again
        } catch (RuntimeException | LinkageError ex) {
            // somebody else's code: what it throws must not keep an old yes
            java.util.logging.Logger.getLogger(TrustRule.class.getName()).log(
                    java.util.logging.Level.INFO, "what follows a change of trust failed", ex);
        }
    }

    /** {@link #startAssuming}, with nothing assumed: what every door asks. */
    public static Start start(File folder, boolean fresh) {
        return startAssuming(folder, fresh, null);
    }

    /**
     * {@link #start} for a tool that takes nothing from the folders above
     * the one it starts in (3.23.0): git, which finds its settings through
     * the repository, and the few others that say why where they ask. It
     * never answers {@link StartAnswer#ABOVE}.
     */
    public static Start startHere(File folder, boolean fresh) {
        return start(folder, fresh, null, false);
    }

    /** {@link #startHere}, with {@code assumed} as in {@link #startAssuming}. */
    public static Start startHereAssuming(File folder, boolean fresh, File assumed) {
        return start(folder, fresh, assumed, false);
    }

    /**
     * THE question before a tool is started in a folder (3.17.0), for every
     * door: a rack device (the ones a person dropped in included), the git
     * device and the status line's chip, Run, a formatter, a language
     * server, a debug session.
     *
     * <p>Until 3.17.0 the question was "is the folder trusted", and its
     * first cuts added a second one only for the git commands the IDE
     * issued itself. Every tool is free to start git, and measured, they
     * do: {@code git status} from a device a person dropped in,
     * {@code go build}, a build script. Each found a repository the person
     * was never asked about and ran the program its configuration named.
     *
     * <p><b>One: the folder's real path is inside a folder the person
     * trusted.</b> A stored yes, nothing else; none is stored or counted
     * for the home folder, the default workspace or a folder above home.
     * The real path, because a link inside a trusted project can lead out
     * of it. Where this fails the answer is {@link StartAnswer#ASK} about
     * the folder (about where it LEADS, when it is spelled inside a
     * trusted folder), or about the top folder of the git repository the
     * folder is part of, when there is one in sight above it: a tool
     * started in a part of a repository reads the whole repository's
     * settings.
     *
     * <p><b>Two: the repository git would use from there is inside a
     * trusted folder too</b>: its git directory, its common directory (a
     * worktree's is elsewhere) and its top level. The IDE does not work
     * out where those are. It asks git ({@link GitWhere}), under the
     * ceiling every tool will run under, and only once the first thing
     * holds, so that no process is started in a folder nobody trusted.
     * Where it fails the answer is {@link StartAnswer#OUTSIDE}: the folder
     * is a worktree of, or points at, a repository kept somewhere else.
     *
     * <p><b>Three: no repository nobody was asked about sits above the
     * trusted folder.</b> Git itself is kept from looking there
     * ({@code ProcessSupport.startIn}), and a tool that looks for itself
     * is not: {@code go build} finds the repository by its own walk and
     * starts git in it (measured: that repository's filter ran). So the
     * answer is {@link StartAnswer#ASK} about that repository's top folder.
     * The exception is a repository at the home folder or above it, which
     * nobody is asked about: people who keep their settings in git have
     * one, and every folder they own is inside it. There a tool starts,
     * git started by it finds no repository, and what a tool that looks
     * for itself can reach is the person's own home repository, with the
     * clones beneath it kept out ({@code ProcessSupport.gitFence}).
     *
     * <p><b>Four: nothing a tool would take lies in a folder above the
     * trusted one that nobody was asked about</b> (3.23.0,
     * {@link FoldersAbove}). npm, npx, ESLint, Maven, Cargo and most others
     * look upward for programs and settings, past the folder the person
     * said yes to. The answer is {@link StartAnswer#ABOVE}, and a yes to it
     * is for the files that were shown and not for the folders.
     *
     * <p>Reads the disk and may start git. On the event thread the work is
     * handed to a worker and waited for briefly; an answer that does not
     * come in that time is {@link StartAnswer#NOT_YET}.
     *
     * @param fresh ask git again even where its answer is remembered: a person pressed
     * @param assumed a folder to count as trusted for this one decision,
     *        or null: the person has just said yes to it, through a door
     *        that stores nothing (a test's, or the question about one
     *        commit). A caller's own word for a yes, so it has a name of its
     *        own, and {@code SpawnSiteTrustLedgerTest} lists who uses it
     */
    public static Start startAssuming(File folder, boolean fresh, File assumed) {
        return start(folder, fresh, assumed, true);
    }

    private static Start start(File folder, boolean fresh, File assumed, boolean aboveToo) {
        if (folder == null) {
            return new Start(StartAnswer.ASK, null, Git.NOT_ASKED, "", false);
        }
        long now = System.nanoTime();
        if (!java.awt.EventQueue.isDispatchThread()) {
            return decide(folder, fresh ? (Long) now : null, assumed, aboveToo);
        }
        String key = folder.getAbsolutePath() + '\n' + (assumed == null ? "" : assumed.getAbsolutePath())
                + (aboveToo ? "\nabove" : "");
        long version = GRANTS_VERSION.get();
        Seen before = SEEN.get(key);
        if (before != null && before.version() != version) {
            // put there by a look that ended while a yes was taken back, between that look's last
            // question and the clearing. No test holds this or the same line below: the gap is
            // between two statements of two threads, and everywhere else the clearing hides it
            before = null;
        }
        if (before != null && !fresh && now - before.at() < SEEN_FOR_NANOS) {
            return before.start();
        }
        // a press that was told "still checking" is owed the answer that arrives behind it
        Looking behind = fresh ? OWED.get(key) : LOOKING.get(key);
        if (behind != null && behind.version() != version) {
            behind = null;
        }
        Looking looking;
        if (behind != null && !behind.task().isFinished()) {
            looking = behind; // still being worked out: waited for again, not asked again
        } else {
            long pressed = fresh && behind != null ? behind.since() : now;
            Long since = fresh ? Long.valueOf(pressed) : null;
            java.util.concurrent.atomic.AtomicReference<Start> answer = new java.util.concurrent.atomic.AtomicReference<>();
            looking = new Looking(GitWhere.later(() -> {
                Start decided = decide(folder, since, assumed, aboveToo);
                if (version == GRANTS_VERSION.get()) {
                    SEEN.put(key, new Seen(decided, System.nanoTime(), version));
                }
                answer.set(decided);
            }), answer, pressed, version);
            LOOKING.put(key, looking);
        }
        try {
            looking.task().waitFinished(fresh ? EDT_WAIT_PRESS_MS : EDT_WAIT_LOOK_MS);
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
        }
        Start answered = looking.answer().get();
        if (answered != null) {
            if (fresh) {
                OWED.remove(key);
            }
            return answered;
        }
        if (fresh) {
            OWED.put(key, looking);
        }
        // a look (a tooltip, a menu) shows what was last known; a press does not act on it
        return before != null && !fresh ? before.start()
                : new Start(StartAnswer.NOT_YET, null, Git.NOT_ASKED, "", false);
    }

    /** A decision being worked out off the event thread: where its answer lands, and when the press it is for was made. */
    private record Looking(org.openide.util.RequestProcessor.Task task,
            java.util.concurrent.atomic.AtomicReference<Start> answer, long since, long version) {
    }

    /** What is being worked out for a folder now: the next look waits for that, and does not start another. */
    private static final Map<String, Looking> LOOKING = new java.util.concurrent.ConcurrentHashMap<>();

    /** The presses that were told NOT YET and have not been answered since. */
    private static final Map<String, Looking> OWED = new java.util.concurrent.ConcurrentHashMap<>();

    /** What the event thread saw last for a folder, when, and by which grants: another number, and it is worth nothing. */
    private record Seen(Start start, long at, long version) {
    }

    private static final Map<String, Seen> SEEN = new java.util.concurrent.ConcurrentHashMap<>();

    /** How long the event thread goes by what it saw before it looks again: a repository can be made in a terminal. */
    private static final long SEEN_FOR_NANOS = java.util.concurrent.TimeUnit.SECONDS.toNanos(3);

    /** How long a press on the event thread waits for the answer. Git answers in hundredths of a second. */
    static final int EDT_WAIT_PRESS_MS = 1500;

    /** How long a look on the event thread waits before showing what was last known. */
    public static final int EDT_WAIT_LOOK_MS = 250;

    /** The folder and its repository, and then what lies above them where the tool would look there. */
    private static Start decide(File folder, Long since, File assumed, boolean aboveToo) {
        Start here = decideHere(folder, since, assumed);
        File real = aboveToo && here.starts() ? GitWhere.real(folder) : null;
        if (real == null) {
            return here; // not looked for; no; or nothing is there to start in
        }
        File root = trustedRoot(real, assumed);
        if (root == null) {
            return new Start(StartAnswer.ASK, folder, Git.NOT_ASKED, "", false); // pointed elsewhere since
        }
        List<Above> above = FoldersAbove.of(root, folder);
        return above.isEmpty() ? here
                : new Start(StartAnswer.ABOVE, above.get(0).folder(), here.git(), here.said(), false, above);
    }

    /** @param since null for a look; for a press, when it was made: see {@link GitWhere#of(File, File, Long)} */
    private static Start decideHere(File folder, Long since, File assumed) {
        File real = GitWhere.real(folder);
        if (real == null) {
            // nothing is there to start in or to ask git about: the store's answer for where it would be
            File place = place(folder);
            if (place == null) {
                return new Start(StartAnswer.GONE, folder, Git.NOT_ASKED, "", false);
            }
            if (trustedRoot(place, assumed) != null) {
                return new Start(StartAnswer.STARTS, null, Git.NOT_ASKED, "", false);
            }
            return neverOffered(folder) ? new Start(StartAnswer.NEVER, folder, Git.NOT_ASKED, "", false)
                    : new Start(StartAnswer.ASK, folder, Git.NOT_ASKED, "", false);
        }
        File root = trustedRoot(real, assumed);
        if (root == null) {
            if (neverOffered(folder)) {
                return new Start(StartAnswer.NEVER, folder, Git.NOT_ASKED, "", false);
            }
            // spelled inside a trusted folder and leading out of it: the question is about where it leads
            File about = leadsOutOfATrustedFolder(folder) ? real : folder;
            File around = org.nmox.studio.core.util.GitFacts.repositoryAround(real);
            if (around != null && !neverOffered(around)) {
                Start kept = askAboutKept(around, real, about, assumed);
                if (kept != null) {
                    return kept;
                }
                if (!around.equals(real)) {
                    return new Start(StartAnswer.ASK, around, Git.NOT_ASKED, "", true);
                }
            }
            return new Start(StartAnswer.ASK, about, Git.NOT_ASKED, "", false);
        }
        File ceiling = root.getParentFile() != null ? root.getParentFile() : root;
        GitWhere.Answer where = GitWhere.of(real, ceiling, since);
        switch (where.kind()) {
            case LOCATED -> {
                for (File part : where.parts()) {
                    if (trustedRoot(part, assumed) == null) {
                        return untrustedRepository(real, root, ceiling, where.topLevel(), part, assumed);
                    }
                }
                return new Start(StartAnswer.STARTS, null, Git.HERE, "", false);
            }
            case NO_GIT -> {
                return aroundTheTrusted(root, Git.NOT_INSTALLED, "");
            }
            case SILENT, UNREADABLE -> {
                if (where.kind() == GitWhere.Kind.UNREADABLE && oddName(real, LINE_BREAKS) != null) {
                    return new Start(StartAnswer.RENAME, oddName(real, LINE_BREAKS), Git.COULD_NOT_SAY, "", false);
                }
                return new Start(StartAnswer.UNSURE, real, Git.COULD_NOT_SAY, "", false);
            }
            default -> {
                // none found, or one git itself refuses to use
            }
        }
        return aroundTheTrusted(root, where.kind() == GitWhere.Kind.NONE ? Git.NONE : Git.COULD_NOT_SAY, where.said());
    }

    /** The third thing: whether a repository nobody was asked about sits above the trusted folder. */
    private static Start aroundTheTrusted(File root, Git git, String said) {
        File around = root.getParentFile() == null ? null
                : org.nmox.studio.core.util.GitFacts.repositoryAround(root.getParentFile());
        if (around != null && !neverOffered(around)) {
            return new Start(StartAnswer.ASK, around, Git.NOT_ASKED, "", true);
        }
        return new Start(StartAnswer.STARTS, around, git, said, false);
    }

    /**
     * What to ask about a working tree whose repository is kept somewhere
     * else and is not trusted ({@link KeptElsewhere}), or null when that is
     * not so. A submodule: the project around it. A linked worktree: the
     * worktree, in a question that names the main repository too and whose
     * yes covers both. One the folder cannot speak for: nothing is asked,
     * because a yes would be followed by a refusal.
     *
     * @param real the folder the tool is to start in, and {@code about} the same folder as the person knows it
     */
    private static Start askAboutKept(File top, File real, File about, File assumed) {
        KeptElsewhere.Question question = KeptElsewhere.question(top, part -> trustedRoot(part, assumed) != null);
        if (question == null) {
            return null;
        }
        if (question.ask() == null) {
            return new Start(StartAnswer.OUTSIDE, question.kept(), Git.NOT_ASKED, "", true);
        }
        return question.ask().equals(real) ? new Start(StartAnswer.ASK, about, Git.NOT_ASKED, "", false)
                : new Start(StartAnswer.ASK, question.ask(), Git.NOT_ASKED, "", true);
    }

    /** Git named a repository, and {@code part} of it is not inside a trusted folder. */
    private static Start untrustedRepository(File real, File root, File ceiling, File top, File part, File assumed) {
        if (!GitWhere.ceilingHolds(ceiling) && top != null && !root.equals(top)
                && root.toPath().startsWith(top.toPath())) {
            // git looked above the trusted folder, because the ceiling could not be told to it
            return neverOffered(top)
                    ? new Start(StartAnswer.RENAME, oddName(ceiling, File.pathSeparator), Git.HERE, "", false)
                    : new Start(StartAnswer.ASK, top, Git.HERE, "", true);
        }
        Start kept = top == null ? null : askAboutKept(top, real, real, assumed);
        return kept != null && kept.answer() == StartAnswer.ASK ? kept
                : new Start(StartAnswer.OUTSIDE, KeptElsewhere.holder(part), Git.HERE, "", true);
    }

    private static final String LINE_BREAKS = "\n\r";

    /** The folder at or above {@code folder} whose own name has one of {@code characters} in it; null for none. */
    private static File oddName(File folder, String characters) {
        for (File f = folder; f != null; f = f.getParentFile()) {
            String name = f.getName();
            if (characters.chars().anyMatch(c -> name.indexOf(c) >= 0)) {
                return f;
            }
        }
        return null;
    }

    /**
     * The one rule for "is this trusted": the outermost folder the person
     * trusted that holds {@code real}, a real path, the stored names read by
     * their real paths too (an earlier version stored the name a folder was
     * opened by); null when none does. A rack aimed through a link at a trusted project is
     * ordinary use, and a link INSIDE a trusted project that leads out of
     * it is not covered. Reads the disk.
     */
    public static File trustedRoot(File real) {
        return trustedRoot(real, null);
    }

    private static File trustedRoot(File real, File assumed) {
        if (real == null) {
            return null;
        }
        Path path = real.toPath();
        File outermost = null;
        List<String> named = TrustStore.names();
        if (assumed != null) {
            named.add(assumed.getAbsolutePath());
        }
        for (String name : named) {
            File granted = GRANT_REAL.computeIfAbsent(name, n -> {
                File r = place(new File(n));
                return r == null ? NOT_THERE : r;
            });
            if (granted != NOT_THERE && path.startsWith(granted.toPath())
                    && (outermost == null || outermost.toPath().startsWith(granted.toPath()))
                    && !neverOffered(new File(name))) {
                outermost = granted;
            }
        }
        return outermost;
    }

    /** Each stored name's real path, read once; forgotten with git's answers. */
    private static final Map<String, File> GRANT_REAL = new java.util.concurrent.ConcurrentHashMap<>();

    private static final File NOT_THERE = new File("");

    /**
     * The stored yeses that are no longer counted: the home folder, the
     * default workspace, a folder above home (3.17.0). An earlier version
     * stored them when asked, and each made every clone beneath it trusted
     * with nobody asked. They are left in the store, which is the person's
     * record, and read past. Reads the disk.
     */
    public static List<File> setAside() {
        List<File> out = new ArrayList<>();
        for (String name : TrustStore.names()) {
            File folder = new File(name);
            if (neverOffered(folder)) {
                out.add(folder);
            }
        }
        return out;
    }

    /**
     * Whether {@code folder} is one the person is never asked to trust: the
     * home folder, the default workspace, or a folder ABOVE home, however
     * it is spelled ({@link OwnFolders}). A grant on any of them would
     * cover every clone beneath it; a folder above home ({@code C:\},
     * {@code /tmp} over a home of {@code /tmp/x}) is not the person's
     * alone. Nothing is one of them when {@code user.home} cannot be
     * believed.
     */
    public static boolean neverOffered(File folder) {
        return neverOffered(folder, System.getProperty("user.home"));
    }

    static boolean neverOffered(File folder, String home) {
        File h = usableHome(home);
        if (folder == null || h == null) {
            return false;
        }
        return OwnFolders.isOneOf(folder, OwnFolders.neverOffered(h), "never");
    }

    /**
     * Whether {@code folder} is one of the person's own two (3.17.0): the
     * home folder EXACTLY, and the default workspace {@code ~/NMOX}
     * EXACTLY, which the rack aims at when nothing else has been opened;
     * the same folder under another spelling is the same folder.
     *
     * <p>They are the person's own and the product's own, a REPL or a tunnel
     * started there with no project open ran unasked before 3.17.0, and the
     * question itself is the hazard: a yes to "trust your home folder" would
     * be stored as a grant that covers every clone beneath it, and a yes to
     * {@code ~/NMOX} every project later made there, which New Project
     * deliberately leaves to be trusted one at a time. So no grant is
     * stored for either; they are named here instead.
     *
     * <p>Exactly: not a folder above home ({@code C:\} is writable by every
     * account on a stock Windows, and {@code /tmp} is above a home of
     * {@code /tmp/x}), not one beneath, and nothing at all when
     * {@code user.home} is unusable. A JVM that cannot find the home folder
     * reports {@code ?}, which as a relative path would have named a folder
     * inside the one the IDE was started from.
     */
    public static boolean isOwnFolder(File folder) {
        return isOwnFolder(folder, System.getProperty("user.home"));
    }

    static boolean isOwnFolder(File folder, String home) {
        File h = usableHome(home);
        if (folder == null || h == null) {
            return false;
        }
        return OwnFolders.isOneOf(folder, OwnFolders.own(h), "own");
    }

    /**
     * Whether {@code folder} is the home folder itself: not the default
     * workspace, not a folder above home. What lies directly there was put
     * there by the person, or by somebody who can write their shell's
     * start file as well.
     */
    public static boolean isHome(File folder) {
        File h = usableHome(System.getProperty("user.home"));
        return folder != null && h != null && OwnFolders.isOneOf(folder, java.util.List.of(h), "home");
    }

    /** The default workspace's name under home: {@code Rack}'s construction default and {@code RackService}'s fallback aim. */
    public static final String DEFAULT_WORKSPACE = "NMOX";

    /** The home folder as an absolute file, or null when {@code user.home} cannot be believed. */
    static File usableHome(String home) {
        if (home == null) {
            return null;
        }
        // blank, "?" and every other relative name fail the one test: absolute or not a home
        File h = new File(home);
        return h.isAbsolute() ? h : null;
    }

    /** The folder's name as written: absolute, with {@code .} and {@code ..} worked out, nothing read from the disk. */
    public static Path written(File folder) {
        return OwnFolders.written(folder);
    }

    /** The folder's real path, links followed; null when it cannot be read. Where it may be gone, {@link #place}. */
    public static File real(File folder) {
        return GitWhere.real(folder);
    }

    /** Runs {@code work}, which reads the disk, off the event thread: on the lane where a decision asked for there is worked out. */
    public static org.openide.util.RequestProcessor.Task later(Runnable work) {
        return GitWhere.later(work);
    }

    /**
     * Test hook: nobody was asked about anything, and from here on this JVM
     * writes to a store of the tests' own (ledger 69). Public so that the
     * other modules' tests can seed and reset trust.
     */
    public static synchronized void clearForTest() {
        OwnFolders.forgetForTest();
        FoldersAbove.clearForTest();
        TrustStore.clearForTest();
        forgetGitAnswers();
    }

    /**
     * Test hook: a yes as an earlier version stored it, with none of
     * {@link #trust}'s checks. Before 3.17.0 nothing stopped a yes for the
     * home folder from being stored, and such entries are still out there.
     */
    static void storeAsAnOlderVersionDid(File dir) {
        TrustStore.remember(dir.getAbsolutePath());
        forgetGitAnswers();
    }
}
