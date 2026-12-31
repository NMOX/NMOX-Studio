package org.nmox.studio.rack.service;

import org.nmox.studio.core.util.PlainText;
import java.io.File;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.prefs.BackingStoreException;
import java.util.prefs.Preferences;
import org.openide.DialogDisplayer;
import org.openide.NotifyDescriptor;

/**
 * Manages trusted workspace directories. Running terminal/process tools (like npm,
 * databases, docker, make) on untrusted external repositories presents safety risks.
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
 * <p>Deliberately stored in GLOBAL {@code java.util.prefs}, not
 * {@code NbPreferences.forModule}: trust must survive userdir wipes/resets (a
 * fresh userdir must not silently re-trust nothing the user granted), so do
 * not "normalize" this to NbPreferences.
 */
@org.openide.util.NbBundle.Messages({
    "# {0} - the folder a tool was to be started in, a path",
    "WorkspaceTrust_gone=Nothing was started in {0}: this folder is a link that leads nowhere, or it cannot be read.",
    "# {0} - the folder a tool was to be started in, a path. Said on the status line after the person answered the question with the button Keep Safe.",
    "WorkspaceTrust_keptSafe=Nothing was started in {0}: you chose Keep Safe. Start it again to be asked again.",
    "WorkspaceTrust_message=<html><b>Do you trust the files in this folder?</b><br><br>Running this project''s tasks — npm installs, watchers, database<br>scripts, compilers — executes its code on your machine.<br><br>Project: <code>{0}</code></html>",
    "# {0} - the folder asked about, a path; {1} - the folder that is open, a path. Asked when the open folder is part of a git repository whose top folder is {0}.",
    "WorkspaceTrust_messageAround=<html><b>Do you trust the files in this folder?</b><br><br>The folder you opened, <code>{1}</code>, is part of the git<br>repository kept here. Tools started in your folder read this whole<br>repository''s settings, and those can name programs to run.<br><br>Repository: <code>{0}</code></html>",
    "# {0} - the folder asked about, a path; {1} - the folder its git repository is kept in, a path. Asked for a linked git worktree: Trust Workspace covers both folders.",
    "WorkspaceTrust_messageKept=<html><b>Do you trust the files in these two folders?</b><br><br>This folder keeps its git repository in another folder. Tools started<br>here read the settings of both, and those can name programs to run.<br><br>Folder: <code>{0}</code><br>Its repository: <code>{1}</code><br><br>One answer covers both.</html>",
    "# {0} - the folder, a path. File, New Project… and Open Folder… are the menu and its two items, as the bundles of the ui module name them.",
    "WorkspaceTrust_notOffered=Nothing is started in {0}. That folder holds your other projects, so it is never trusted as a whole. Open one project instead: File \u25b8 New Project\u2026 or File \u25b8 Open Folder\u2026",
    "# {0} - the folder a tool was to start in, a path; {1} - where its git repository is kept, a path",
    "WorkspaceTrust_outside=Nothing is started in {0}: its git repository is kept in {1}, which you have not trusted. Open {1} and trust it, or open a folder that has a repository of its own.",
    "# {0} - the folder a tool was to start in, a path; {1} - where its git repository is kept, a path: the home folder or one above it",
    "WorkspaceTrust_outsideNever=Nothing is started in {0}: its git repository is kept in {1}, and that folder is never trusted as a whole. Open a folder that has a repository of its own.",
    "# {0} - the folder a tool was to start in, a path; {1} - the name of the folder with the odd character in it",
    "WorkspaceTrust_rename=Nothing is started in {0}: the folder name \u201c{1}\u201d has a colon, a semicolon or a line break in it, and git cannot be used safely there. Rename that folder, then open the project again.",
    "# {0} - the folder a tool was to start in, a path; {1} - the top folder of the git repository it is part of, a path",
    "WorkspaceTrust_around=Nothing is started in {0}: it is part of the git repository at {1}, which you have not trusted.",
    "# {0} - the folder, a path",
    "WorkspaceTrust_unsure=Nothing is started in {0}: git did not say where this folder\u2019s repository is. Try again.",
    "# {0} - the folder, a path",
    "WorkspaceTrust_notYet=Still checking {0}. Try again in a moment.",
    "# {0} - the folder a tool was to be started in, a path",
    "# {1} - lines the program makes: each folder above it, a path, and beneath that the names of the files found there",
    "WorkspaceTrust_messageAbove=<html><b>Do you trust these files above your folder?</b><br><br>Tools look for programs and settings in the folders above the one<br>they start in. Here they would take these, and that can run code:<br><br>{1}<br>Your folder: <code>{0}</code><br><br>A yes covers what is listed here and nothing else in those folders.</html>",
    "WorkspaceTrust_aboveUnreadable=something that cannot be read",
    "# The button that says yes to the question WorkspaceTrust_messageAbove",
    "WorkspaceTrust_allowAbove=Allow These",
    "# {0} - the folder a tool was to start in, a path",
    "# {1} - names of files",
    "# {2} - the folder above it that holds them, a path",
    "WorkspaceTrust_above=Nothing is started in {0}: tools there would also take {1} from {2}, a folder above it, and you have not been asked about that. Start a tool there yourself to be asked.",
    "WorkspaceTrust_trustWorkspace=Trust Workspace",
    "WorkspaceTrust_keepSafe=Keep Safe",
    "WorkspaceTrust_title=Workspace Trust"
})
public final class WorkspaceTrust {

    /**
     * Legacy storage: every trusted path joined into ONE preference value with
     * {@link File#pathSeparator}. java.util.prefs caps a single value at
     * {@link Preferences#MAX_VALUE_LENGTH} (8 KB); a long-lived install that
     * trusted enough projects would overflow it and every subsequent trust()
     * would throw "Value too long". Read once for migration, then removed.
     */
    private static final String LEGACY_JOINED_KEY = "trusted_workspaces";
    /** Every stored yes: the path as stored, and the same path with {@code .} and {@code ..} worked out. */
    private static final Map<String, Path> trustedPaths = new LinkedHashMap<>();
    /**
     * Where every version has kept the grants. A name on people's machines,
     * like a keychain name: it never changes, wherever this class lies.
     * Asked for by the class it would move with the class, and every grant
     * would be forgotten with no error.
     */
    static final String NODE = "org/nmox/studio/rack/service";
    private static final Preferences prefs = Preferences.userRoot().node(NODE);
    /**
     * Current storage: one entry per trusted path under this child node —
     * key = a short stable hash (Preferences keys are capped at 80 chars, and
     * paths are not), value = the path (a single path is always well under the
     * per-value limit). This grows one small entry at a time and can never
     * overflow a value the way the joined string could.
     */
    private static final Preferences trustedNode = prefs.node("trusted");

    /**
     * Ledger 69 (fixed v1.225.0): tests used to clear the REAL trusted
     * node, so every local {@code mvn verify} deleted the developer's
     * own trust grants — and the dev app's trust-gated features
     * silently stopped until re-granted. The first {@link
     * #clearForTest} call now flips the class into test mode for the
     * rest of the JVM: the in-memory set is cleared and every
     * subsequent write lands in this scratch child instead, leaving
     * the real grants untouched. Production never calls clearForTest,
     * so nothing changes for users. (Since 3.17.0 a test JVM has a
     * preference store of its own as well: {@code TestPreferencesGateTest}.)
     */
    private static final Preferences testScratchNode = prefs.node("trusted-test");
    private static volatile boolean testMode = false;

    static {
        load();
    }

    /** The node writes go to: the real store, or the test scratch. */
    private static Preferences store() {
        return testMode ? testScratchNode : trustedNode;
    }

    private WorkspaceTrust() {
    }

    private static synchronized void load() {
        // Migrate the legacy joined value (if any) to per-path entries, then
        // drop it so the overflow-prone key never comes back.
        String legacy = prefs.get(LEGACY_JOINED_KEY, "");
        if (!legacy.isEmpty()) {
            for (String path : legacy.split(File.pathSeparator)) {
                if (!path.isBlank()) {
                    remember(path.trim());
                }
            }
            prefs.remove(LEGACY_JOINED_KEY);
            flush(prefs);
            flush(trustedNode);
        }
        try {
            for (String key : trustedNode.keys()) {
                String path = trustedNode.get(key, "");
                if (!path.isBlank()) {
                    trustedPaths.put(path, OwnFolders.written(new File(path)));
                }
            }
        } catch (BackingStoreException ignore) {
            // best effort; the in-memory set still holds for this session
        }
    }

    /** Records one trusted path as its own preference entry (in memory + store). */
    private static void remember(String path) {
        trustedPaths.put(path, OwnFolders.written(new File(path)));
        store().put(keyFor(path), path);
    }

    /** A short, stable, collision-resistant key for a path (fits the 80-char key cap). */
    static String keyFor(String path) {
        try {
            byte[] h = java.security.MessageDigest.getInstance("SHA-256")
                    .digest(path.getBytes(java.nio.charset.StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder(24);
            for (int i = 0; i < 12; i++) {
                sb.append(Character.forDigit((h[i] >> 4) & 0xF, 16));
                sb.append(Character.forDigit(h[i] & 0xF, 16));
            }
            return sb.toString();
        } catch (java.security.NoSuchAlgorithmException impossible) {
            // SHA-256 is a required algorithm on every conformant JVM (JCA spec),
            // so this branch is unreachable — fail loudly rather than fall back
            // to a weaker key.
            throw new AssertionError("SHA-256 unavailable", impossible);
        }
    }

    static void flush(Preferences node) {
        try {
            // Persist now. java.util.prefs flushes lazily / on clean exit, so
            // without this an abrupt quit loses the grant and the user is asked
            // to trust the same folder again on the next launch.
            node.flush();
        } catch (BackingStoreException ignore) {
            // best effort; the in-memory set still holds for this session
        }
    }

    /**
     * Test hook: start from an empty trust state WITHOUT touching the
     * developer's real grants (ledger 69). The first call switches
     * this JVM to the scratch store; the in-memory set and the scratch
     * node are cleared so each test starts clean. Public so
     * cross-module tests (the editor's LSP/Prettier trust gates) can
     * seed and reset trust hermetically.
     */
    public static synchronized void clearForTest() {
        testMode = true;
        trustedPaths.clear();
        TrustAnswers.forgetForTest(); // a new session: no Keep Safe is remembered either
        TrustWithdrawal.forgetForTest();
        OwnFolders.forgetForTest();
        FoldersAbove.clearForTest();
        forgetGitAnswers();
        try {
            testScratchNode.clear();
            flush(testScratchNode);
        } catch (BackingStoreException ignore) {
            // best effort
        }
    }

    /** Test hook: the paths in the store itself, which is what the next start of the app reads. */
    static List<String> storedForTest() throws BackingStoreException {
        List<String> out = new ArrayList<>();
        for (String key : store().keys()) {
            out.add(store().get(key, ""));
        }
        out.sort(null);
        return out;
    }

    /**
     * Test hook: a yes as an earlier version stored it, with none of
     * {@link #trust}'s checks. Before 3.17.0 nothing stopped a yes for the
     * home folder from being stored, and such entries are still out there.
     */
    static synchronized void storeAsAnOlderVersionDid(File dir) {
        remember(dir.getAbsolutePath());
        forgetGitAnswers();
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
            new org.openide.util.RequestProcessor("rack-trust-look", 2);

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
    static File place(File folder) {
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

    private static synchronized Map<String, Path> grants() {
        return new LinkedHashMap<>(trustedPaths);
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
            java.util.logging.Logger.getLogger(WorkspaceTrust.class.getName()).log(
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
        synchronized (WorkspaceTrust.class) {
            remember(place.getPath());
            flush(store());
        }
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
        for (String name : grants().keySet()) {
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
     * by {@link TrustWithdrawal}, the one caller.
     *
     * @return whether the store kept it: false, and the yes is gone for this
     *         session and may be back in the next
     */
    static boolean withdraw(java.util.Collection<File> folders) {
        boolean kept = true;
        synchronized (WorkspaceTrust.class) {
            for (File folder : folders) {
                if (trustedPaths.remove(folder.getPath()) != null) {
                    store().remove(keyFor(folder.getPath()));
                }
            }
            try {
                store().flush();
            } catch (BackingStoreException ex) {
                java.util.logging.Logger.getLogger(WorkspaceTrust.class.getName()).log(
                        java.util.logging.Level.WARNING, "what was taken back could not be stored", ex);
                kept = false;
            }
        }
        forgetGitAnswers();
        return kept;
    }

    /** What was allowed above a folder goes with the last trusted folder that needed it. Reads the disk. */
    static void forgetAboveNoFolder() {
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
                java.util.logging.Logger.getLogger(WorkspaceTrust.class.getName()).log(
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
            new org.openide.util.RequestProcessor("rack-trust-wake", 1);

    /** Test hook: returns once everybody was told. */
    static void awaitWakeForTest() {
        WAKE.post(() -> { }).waitFinished();
    }

    private static void wakeBeneath(File dir, List<Above> shown) {
        java.util.Set<File> wake = new java.util.LinkedHashSet<>();
        File root = trustedRoot(GitWhere.real(dir), null);
        wake.add(root != null ? root : dir);
        for (String name : grants().keySet()) {
            if (wake.size() >= WAKE_AT_MOST) {
                break;
            }
            // by the one rule: a stored name that no longer counts (~/NMOX, from an older version) wakes nobody
            File granted = trustedRoot(GitWhere.real(new File(name)), null);
            if (granted != null && shown.stream().anyMatch(above -> granted.toPath().startsWith(above.folder().toPath()))) {
                wake.add(granted);
            }
        }
        wake.forEach(WorkspaceTrust::tellGranted);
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
     * For a tool that a save or a timer wanted to start and that may ask
     * nobody: where {@code dir} is trusted and what lies above it is what
     * waits, says so on the status line, once until the next press.
     */
    public static void sayIfAbove(File dir) {
        Start start = start(dir, false);
        if (start.answer() == StartAnswer.ABOVE) {
            SpokenRefusal.refused(sentence(dir, start), true);
        }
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
     * Whether a tool may be started in {@code dir}, asking the person
     * where a yes would make it so. THE door for everything outside the
     * rack's own devices: Run, a script, a schematic, a formatter's first
     * use, a debug session.
     *
     * <p>It is {@link #start} with the question attached. A folder already
     * trusted, whose repository is trusted too, answers yes without a
     * dialog. Where the answer is no and a yes cannot change it, nothing is
     * asked and the status line says why and what to do: the home folder
     * and the default workspace (a yes there would cover every clone
     * beneath), a folder whose repository is kept somewhere nobody trusted,
     * a git that did not answer.
     */
    public static boolean requestTrust(File dir) {
        if (dir == null) {
            return false;
        }
        String refused = askToStart(dir);
        if (refused != null) {
            SpokenRefusal.say(refused);
        }
        return refused == null;
    }

    /**
     * {@link #requestTrust} about the folder and its repository alone, and
     * not about what lies above them (3.23.0): for git, which takes nothing
     * from there, and for a device, which asks about what lies above itself
     * once this is answered.
     */
    public static boolean requestTrustHere(File dir) {
        if (dir == null) {
            return false;
        }
        String refused = askToStartHere(dir);
        if (refused != null) {
            SpokenRefusal.say(refused);
        }
        return refused == null;
    }

    /**
     * {@link #requestTrust} for a window that has a line of its own to say
     * the refusal on: null when a tool may start, else why not, as a
     * sentence.
     */
    public static String askToStart(File dir) {
        return whileAsking(dir, () -> ask(dir, true));
    }

    /** {@link #askToStart} for a tool that takes nothing from the folders above: {@code docker build} is handed one folder. */
    public static String askToStartHere(File dir) {
        return ask(dir, false);
    }

    private static String ask(File dir, boolean aboveToo) {
        Start start = null;
        File assumed = null;
        // each yes is followed by another look: the folder, the repository it is part of, what lies
        // above it, and what was put there while the question was up
        for (int look = 0; look < 5; look++) {
            start = start(dir, true, assumed, aboveToo);
            switch (start.answer()) {
                case STARTS -> {
                    return null;
                }
                case ASK -> {
                    if (!question.test(start.folder())) {
                        // the answer is the person's own, and a button that then does nothing still
                        // reads as a broken button: every door says it, because this one does (3.17.0)
                        return Bundle.WorkspaceTrust_keptSafe(plainly(dir.getAbsolutePath(), 160));
                    }
                    assumed = start.folder();
                }
                case ABOVE -> {
                    if (!aboveQuestion.test(dir, start.above())) {
                        return Bundle.WorkspaceTrust_keptSafe(plainly(dir.getAbsolutePath(), 160));
                    }
                    allowAbove(dir, start.above()); // what was shown, and nothing found since
                }
                default -> {
                    return sentence(dir, start);
                }
            }
        }
        return sentence(dir, start);
    }

    /** The folders a person is being asked about now, from the first question to the last. */
    private static final java.util.Queue<Path> ASKING = new java.util.concurrent.ConcurrentLinkedQueue<>();

    /**
     * Runs {@code questions} about {@code dir}. A yes to the folder tells
     * its listeners at once, and what they start is refused until the next
     * question, about what lies above, is answered too: a notice that says
     * so would come up behind the very dialog that asks
     * ({@link #isBeingAsked}).
     */
    public static <T> T whileAsking(File dir, java.util.function.Supplier<T> questions) {
        Path asked = OwnFolders.written(dir);
        ASKING.add(asked);
        try {
            return questions.get();
        } finally {
            ASKING.remove(asked);
        }
    }

    /** Whether a question about {@code dir}, a folder in it or one around it is on its way to the person. */
    public static boolean isBeingAsked(File dir) {
        Path at = OwnFolders.written(dir);
        return ASKING.stream().anyMatch(asked -> asked.startsWith(at) || at.startsWith(asked));
    }

    /**
     * The folder a tool started for ONE file is started in and asked about:
     * the nearest folder at or above the file's own that {@code isProject}
     * recognises, or the file's own folder when none does.
     *
     * <p>The look upward stops beneath the folders nobody is asked about
     * ({@link #neverOffered}). It used to go on: a stray
     * {@code package.json} in the home folder (one {@code npm install} run
     * in the wrong window leaves it) made the home folder the "project" of
     * every folder beneath that had no manifest of its own, so F5 there
     * asked to trust the whole home folder, and once that question was
     * withdrawn (3.17.0) would have refused for ever with a remedy that
     * could not work.
     */
    public static File folderFor(File file, java.util.function.Predicate<File> isProject) {
        File own = file.getAbsoluteFile().getParentFile();
        for (File d = own; d != null && !neverOffered(d); d = d.getParentFile()) {
            if (isProject.test(d)) {
                return d;
            }
        }
        return own;
    }

    /**
     * {@link #requestTrust} for a tool the person started BY HAND for one
     * file (Debug File, Run Focused Test), to be started in {@code folder}.
     *
     * <p>One case differs. A file that lies directly in the home folder or
     * directly in the default workspace is started with nobody asked and
     * nothing stored. Those two folders are never trusted as a whole, so
     * the ordinary question cannot be put there; 3.14 put it, and its yes
     * covered every clone beneath. Refusing instead made the first thing a
     * newcomer does (New File in the workspace the product opens with,
     * then F5) a wall. What starts is the one file the gesture names, and
     * what its runtime reads beside it (a module next to it, a settings
     * file above it) comes from those same two folders, which are the
     * person's own: nothing beneath them is read because of where the file
     * lies. A folder ABOVE home is not one of the two and is refused in
     * words like everything else there.
     */
    public static boolean requestTrustForFile(File file, File folder) {
        if (folder == null) {
            return false;
        }
        // no one file (a launch a configuration describes): the ordinary question
        File lies = file == null ? null : file.getAbsoluteFile().getParentFile();
        // each OR-branch alone: the file's own folder is one of the two, and so is the folder the tool starts in
        if (lies != null && isOwnFolder(lies) && isOwnFolder(folder)) {
            return true;
        }
        // and then the file's own folder: a link inside a trusted project can
        // lead out of it, and the tool is started, or loads, where the file lies
        return requestTrust(folder) && (lies == null || requestTrust(lies));
    }

    /** Why nothing was started in {@code dir}, as a sentence for the status line. */
    public static String sentence(File dir, Start start) {
        String where = plainly(dir.getAbsolutePath(), 160);
        String other = start.folder() == null ? "" : plainly(start.folder().getPath(), 160);
        return switch (start.answer()) {
            case NEVER -> Bundle.WorkspaceTrust_notOffered(other);
            case OUTSIDE -> neverOffered(start.folder()) ? Bundle.WorkspaceTrust_outsideNever(where, other)
                    : Bundle.WorkspaceTrust_outside(where, other);
            case RENAME -> Bundle.WorkspaceTrust_rename(where, plainly(start.folder().getName(), 80));
            case UNSURE -> Bundle.WorkspaceTrust_unsure(where);
            case GONE -> Bundle.WorkspaceTrust_gone(where);
            case NOT_YET -> Bundle.WorkspaceTrust_notYet(where);
            case ABOVE -> Bundle.WorkspaceTrust_above(where,
                    plainly(shownNames(start.above().get(0).names()), 120), other);
            default -> Bundle.WorkspaceTrust_around(where, other);
        };
    }

    /**
     * The main repository that a yes to {@code asked} covers too, or null:
     * {@code asked} is a linked worktree of a repository nobody trusted.
     */
    private static File askedWith(File asked) {
        File real = GitWhere.real(asked);
        KeptElsewhere.Question question = real == null ? null
                : KeptElsewhere.question(real, part -> trustedRoot(part) != null);
        return question != null && real.equals(question.ask()) ? question.with() : null;
    }

    /** The words of the question about {@code asked}, for a test that stands in for the person. */
    static String wordsFor(File asked, File open) {
        return questionText(asked, open, askedWith(asked));
    }

    /** Stores a yes to the question that was shown: the folder's, and the repository's it named with it. */
    static boolean answeredYes(File asked, File with) {
        // the repository first: who hears of the folder's yes may start git in it at once
        return (with == null || trust(with)) && trust(asked);
    }

    /** Stores the person's yes about {@code asked} as the dialog does: for a test that stands in for the person. */
    static boolean answeredYes(File asked) {
        return answeredYes(asked, askedWith(asked));
    }

    /** A name from the disk for a line of text: one line, no character that is not seen, and not too long. */
    static String plainly(String name, int max) {
        return PlainText.oneLine(PlainText.visible(name), max);
    }

    /** The question about what lies above a folder: the dialog. Tests replace it. */
    static volatile java.util.function.BiPredicate<File, List<Above>> aboveQuestion = WorkspaceTrust::askAboutAbove;

    /** The question itself: the dialog. Tests replace it. */
    static volatile java.util.function.Predicate<File> question = WorkspaceTrust::askThePerson;

    /** Puts the question back to production: the dialog. */
    static void resetQuestion() {
        question = WorkspaceTrust::askThePerson;
        aboveQuestion = WorkspaceTrust::askAboutAbove;
    }

    private static boolean askAboutAbove(File dir, List<Above> above) {
        return askWith(dir, Bundle.WorkspaceTrust_title(), aboveText(dir, above), Bundle.WorkspaceTrust_allowAbove());
    }

    /**
     * The words of the question about what lies above {@code dir}: every
     * folder and every name, because the yes is for what is shown.
     */
    static String aboveText(File dir, List<Above> above) {
        List<String> rows = new ArrayList<>();
        for (Above one : above) {
            rows.add("<code>" + leftToRight(one.folder().getPath()) + "</code>");
            List<String> row = new ArrayList<>();
            int width = 0;
            for (String name : one.names()) {
                String shown = shownNames(List.of(name));
                if (width > 0 && width + shown.length() > NAMES_WIDTH) {
                    rows.add(INDENT + String.join(", ", row) + ",");
                    row.clear();
                    width = 0;
                }
                row.add(leftToRight(shown));
                width += shown.length() + 2;
            }
            rows.add(INDENT + String.join(", ", row));
        }
        return Bundle.WorkspaceTrust_messageAbove(leftToRight(dir.getAbsolutePath()), String.join("<br>", rows) + "<br>");
    }

    /**
     * A path or a file's name for a dialog in any language: characters that
     * can be seen, begun with a mark that holds its first one in place (in
     * Hebrew and Arabic {@code /Users} was drawn {@code Users/}), and
     * broken over lines where it is long.
     */
    static String leftToRight(String name) {
        String seen = PlainText.visible(name);
        List<String> lines = new ArrayList<>();
        int from = 0;
        while (seen.length() - from > PATH_WIDTH) {
            int cut = seen.lastIndexOf(File.separatorChar, from + PATH_WIDTH - 1) + 1;
            if (cut <= from + PATH_WIDTH / 2) {
                cut = seen.offsetByCodePoints(from, seen.codePointCount(from, from + PATH_WIDTH)); // no pair is parted
            }
            lines.add("\u200E" + PlainText.escape(seen.substring(from, cut)));
            from = cut;
        }
        lines.add("\u200E" + PlainText.escape(seen.substring(from)));
        return String.join("<br>", lines);
    }

    /** About how many characters of a path stand on one line of a question. */
    private static final int PATH_WIDTH = 90;

    /**
     * A question's words as they are shown: a scroll pane where they are
     * taller than a small screen, since a yes covers every one of them. The
     * keys that scroll work while a button has the focus.
     */
    static javax.swing.JComponent shown(String words) {
        // a JLabel renders <html> text (the v1.208.0 fetch class); every
        // path in it was escaped, so it can only ever paint as characters
        javax.swing.JLabel label = new javax.swing.JLabel(words);
        java.awt.Dimension size = label.getPreferredSize();
        if (size.height <= TALLEST) {
            return label;
        }
        label.setVerticalAlignment(javax.swing.SwingConstants.TOP);
        javax.swing.JScrollPane pane = new javax.swing.JScrollPane(label);
        pane.setBorder(null);
        pane.getVerticalScrollBar().setUnitIncrement(16);
        pane.setPreferredSize(new java.awt.Dimension(size.width + pane.getVerticalScrollBar().getPreferredSize().width + 8, TALLEST));
        pane.getAccessibleContext().setAccessibleName(PlainText.words(words));
        javax.swing.InputMap keys = pane.getInputMap(javax.swing.JComponent.WHEN_IN_FOCUSED_WINDOW);
        keys.put(javax.swing.KeyStroke.getKeyStroke("PAGE_DOWN"), "scrollDown");
        keys.put(javax.swing.KeyStroke.getKeyStroke("PAGE_UP"), "scrollUp");
        keys.put(javax.swing.KeyStroke.getKeyStroke("DOWN"), "unitScrollDown");
        keys.put(javax.swing.KeyStroke.getKeyStroke("UP"), "unitScrollUp");
        return pane;
    }

    /** How tall a question's words may be before they scroll. */
    static final int TALLEST = 440;

    private static final String INDENT = "&nbsp;&nbsp;&nbsp;&nbsp;";

    /** About how many characters of names stand on one line of the question. */
    private static final int NAMES_WIDTH = 52;

    /** Names as a person reads them. */
    private static String shownNames(List<String> names) {
        return names.stream().map(name -> name.equals(FoldersAbove.UNREADABLE) ? Bundle.WorkspaceTrust_aboveUnreadable() : name)
                .collect(java.util.stream.Collectors.joining(", "));
    }

    private static boolean askThePerson(File dir) {
        return askThePerson(dir, "");
    }

    /** The question with {@code first} in front of its words: markup, and why it is asked now. */
    static boolean askThePerson(File dir, String first) {
        File with = java.awt.GraphicsEnvironment.isHeadless() ? null : askedWith(dir);
        String words = questionText(dir, openFolder(), with);
        if (askWith(dir, Bundle.WorkspaceTrust_title(), words.replaceFirst("(?i)^<html>", "$0" + java.util.regex.Matcher.quoteReplacement(first)), Bundle.WorkspaceTrust_trustWorkspace())) {
            answeredYes(dir, with);
            return true;
        }
        return false;
    }

    /** One dialog: {@code words}, a button that says {@code yes}, and Keep Safe, which is the default answer. */
    static boolean askWith(File dir, String title, String words, String yes) {
        if (java.awt.GraphicsEnvironment.isHeadless()) {
            // With no screen there is nobody to ask, and nobody answered
            // (3.17.0). Until then the answer was yes, so that a launch with
            // no display could run commands; it ran them in any folder at
            // all, asked by nobody. Nothing the product ships starts it
            // without a screen and then needs a tool started: the boot
            // check, the documentation run and the gauntlet all have one.
            java.util.logging.Logger.getLogger(WorkspaceTrust.class.getName()).log(
                    java.util.logging.Level.INFO,
                    "no screen to ask about trusting {0} on: nothing is started there", dir);
            return false;
        }

        // Platform dialog (themed with the rest of the IDE), not a bare
        // Swing window; DialogDisplayer is safe to call from any thread and
        // blocks until the user answers.
        // the message MEANS its markup; the project path is external (a
        // directory can be named <img src=…>) and rides leftToRight
        Object trustOption = yes;
        Object keepSafe = Bundle.WorkspaceTrust_keepSafe();
        javax.swing.JComponent body = shown(words);
        NotifyDescriptor nd = new NotifyDescriptor(
                body,
                title,
                NotifyDescriptor.DEFAULT_OPTION,
                NotifyDescriptor.WARNING_MESSAGE,
                new Object[]{trustOption, keepSafe},
                keepSafe);
        return trustOption.equals(DialogDisplayer.getDefault().notify(nd));
    }

    /**
     * The question's words. For a linked worktree they name both folders
     * the yes covers. Where the folder asked about is ABOVE the one
     * that is open, the person did not open it and is told why it is the
     * one in question: their folder is part of its repository.
     */
    static String questionText(File asked, File open, File with) {
        if (with != null) {
            return Bundle.WorkspaceTrust_messageKept(leftToRight(asked.getAbsolutePath()),
                    leftToRight(with.getAbsolutePath()));
        }
        if (isBeneath(open, asked)) {
            return Bundle.WorkspaceTrust_messageAround(leftToRight(asked.getAbsolutePath()),
                    leftToRight(open.getAbsolutePath()));
        }
        return Bundle.WorkspaceTrust_message(leftToRight(asked.getAbsolutePath()));
    }

    /**
     * Whether {@code open} lies inside {@code asked} and is not it, by name
     * or by where both really are. A project opened through a link is
     * asked about by the repository's real path, which the person may never
     * have seen: that is the question that most needs its reason, and by
     * name alone it did not give one (found by the 3.17.0 walk).
     */
    private static boolean isBeneath(File open, File asked) {
        if (open == null) {
            return false;
        }
        Path inner = OwnFolders.written(open);
        Path outer = OwnFolders.written(asked);
        if (!inner.equals(outer) && inner.startsWith(outer)) {
            return true;
        }
        File realOpen = GitWhere.real(open);
        File realAsked = GitWhere.real(asked);
        return realOpen != null && realAsked != null && !realOpen.equals(realAsked)
                && realOpen.toPath().startsWith(realAsked.toPath());
    }

    /** The folder the IDE is aimed at, or null. */
    private static File openFolder() {
        try {
            org.nmox.studio.core.spi.ProjectAim aim = org.nmox.studio.core.spi.ProjectAim.find();
            return aim == null ? null : aim.projectDir();
        } catch (RuntimeException | LinkageError ex) {
            return null;
        }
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

    /** Forgets what git said about where repositories are: the rack was aimed again, or a yes was stored. */
    public static void forgetGitAnswers() {
        GitWhere.forget();
        SpokenRefusal.pressed(); // and what was refused before may be said again
        SEEN.clear();
        LOOKING.clear();
        OWED.clear();
        GRANT_REAL.clear();
        GRANTS_VERSION.incrementAndGet();
        TRUSTED.clear();
    }

    public static Start start(File folder, boolean fresh) {
        return start(folder, fresh, null);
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

    /** {@link #startHere(File, boolean)}, with {@code assumed} as in {@link #start(File, boolean, File)}. */
    public static Start startHere(File folder, boolean fresh, File assumed) {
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
     *        that stores nothing (a test's)
     */
    public static Start start(File folder, boolean fresh, File assumed) {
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
        Seen before = SEEN.get(key);
        if (before != null && !fresh && now - before.at() < SEEN_FOR_NANOS) {
            return before.start();
        }
        // a press that was told "still checking" is owed the answer that arrives behind it
        Looking behind = fresh ? OWED.get(key) : LOOKING.get(key);
        Looking looking;
        if (behind != null && !behind.task().isFinished()) {
            looking = behind; // still being worked out: waited for again, not asked again
        } else {
            long pressed = fresh && behind != null ? behind.since() : now;
            Long since = fresh ? Long.valueOf(pressed) : null;
            java.util.concurrent.atomic.AtomicReference<Start> answer = new java.util.concurrent.atomic.AtomicReference<>();
            long version = GRANTS_VERSION.get();
            looking = new Looking(GitWhere.later(() -> {
                Start decided = decide(folder, since, assumed, aboveToo);
                if (version == GRANTS_VERSION.get()) {
                    SEEN.put(key, new Seen(decided, System.nanoTime()));
                }
                answer.set(decided);
            }), answer, pressed);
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
            java.util.concurrent.atomic.AtomicReference<Start> answer, long since) {
    }

    /** What is being worked out for a folder now: the next look waits for that, and does not start another. */
    private static final Map<String, Looking> LOOKING = new java.util.concurrent.ConcurrentHashMap<>();

    /** The presses that were told NOT YET and have not been answered since. */
    private static final Map<String, Looking> OWED = new java.util.concurrent.ConcurrentHashMap<>();

    /** What the event thread saw last for a folder, and when. */
    private record Seen(Start start, long at) {
    }

    private static final Map<String, Seen> SEEN = new java.util.concurrent.ConcurrentHashMap<>();

    /** How long the event thread goes by what it saw before it looks again: a repository can be made in a terminal. */
    private static final long SEEN_FOR_NANOS = java.util.concurrent.TimeUnit.SECONDS.toNanos(3);

    /** How long a press on the event thread waits for the answer. Git answers in hundredths of a second. */
    static final int EDT_WAIT_PRESS_MS = 1500;

    /** How long a look on the event thread waits before showing what was last known. */
    static final int EDT_WAIT_LOOK_MS = 250;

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
        List<String> named = new ArrayList<>(grants().keySet());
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
        for (String name : grants().keySet()) {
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
}
