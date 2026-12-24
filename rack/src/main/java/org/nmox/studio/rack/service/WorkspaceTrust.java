package org.nmox.studio.rack.service;

import org.nmox.studio.core.util.PlainText;
import java.awt.GraphicsEnvironment;
import java.io.File;
import java.util.HashSet;
import java.util.Set;
import java.util.prefs.BackingStoreException;
import java.util.prefs.Preferences;
import org.openide.DialogDisplayer;
import org.openide.NotifyDescriptor;

/**
 * Manages trusted workspace directories. Running terminal/process tools (like npm,
 * databases, docker, make) on untrusted external repositories presents safety risks.
 *
 * Deliberately stored in GLOBAL {@code java.util.prefs}, not
 * {@code NbPreferences.forModule}: trust must survive userdir wipes/resets (a
 * fresh userdir must not silently re-trust nothing the user granted), so do
 * not "normalize" this to NbPreferences.
 */
@org.openide.util.NbBundle.Messages({
    "WorkspaceTrust_message=<html><b>Do you trust the files in this folder?</b><br><br>Running this project''s tasks — npm installs, watchers, database<br>scripts, compilers — executes its code on your machine.<br><br>Project: <code>{0}</code></html>",
    "# {0} - the folder, a path",
    "WorkspaceTrust_notOffered=Nothing of a project is started in {0}: this folder is never trusted as a whole, because that would cover every project inside it. Open a project folder.",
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
    private static final Set<String> trustedPaths = new HashSet<>();
    private static final Preferences prefs = Preferences.userNodeForPackage(WorkspaceTrust.class);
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
     * so nothing changes for users.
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
                    trustedPaths.add(path);
                }
            }
        } catch (BackingStoreException ignore) {
            // best effort; the in-memory set still holds for this session
        }
    }

    /** Records one trusted path as its own preference entry (in memory + store). */
    private static void remember(String path) {
        trustedPaths.add(path);
        store().put(keyFor(path), path);
    }

    /** A short, stable, collision-resistant key for a path (fits the 80-char key cap). */
    private static String keyFor(String path) {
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

    private static void flush(Preferences node) {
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
        forgetGitAnswers();
        try {
            testScratchNode.clear();
            flush(testScratchNode);
        } catch (BackingStoreException ignore) {
            // best effort
        }
    }

    /** True if the directory (or a parent) has been trusted by the user. */
    public static synchronized boolean isTrusted(File dir) {
        if (dir == null) {
            return false;
        }
        // ABSOLUTE, not canonical, and that is the security-side choice
        // (blessed in writing v2.112.0): canonicalizing would resolve
        // symlinks, so a grant on a real directory would silently cover
        // every link pointing at it — the user grants the path they were
        // SHOWN. The cost is an i18n one and it errs safe: on macOS the
        // same accented directory can be spelled composed or decomposed,
        // and the two spellings are two strings here, so the worst case is
        // a second trust prompt rather than a grant the user never gave.
        String absolute = dir.getAbsolutePath();
        for (String path : trustedPaths) {
            // match on a path boundary, so trusting /a/foo doesn't also
            // trust the unrelated sibling /a/foobar
            if (absolute.equals(path) || absolute.startsWith(path + File.separator)) {
                return true;
            }
        }
        return false;
    }

    /** Adds the directory to the trusted list and persists it, then tells whoever was waiting. */
    public static void trust(File dir) {
        if (dir == null) {
            return;
        }
        synchronized (WorkspaceTrust.class) {
            remember(dir.getAbsolutePath());
            flush(store());
        }
        forgetGitAnswers(); // what git may use has changed
        // outside the lock: a listener asks isTrusted, and may start a process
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
     * Asks the person whether to trust {@code dir}. A folder already trusted
     * answers yes without a dialog. The home folder and the default
     * workspace are NEVER asked about here or anywhere (3.15.0): a yes
     * would be stored as a grant, and a grant there covers every clone
     * beneath it. Whoever would have asked says instead that a project
     * folder is needed.
     */
    public static boolean requestTrust(File dir) {
        if (dir == null) {
            return false;
        }
        if (isTrusted(dir)) {
            return true;
        }
        if (neverOffered(dir)) {
            sayNotOffered(dir);
            return false;
        }
        return question.test(dir);
    }

    /**
     * Refusals speak: a door that would have asked is told no here, with no
     * dialog, so the status line says why and what to do. The rack's own
     * devices say it on their faceplates and do not come this way.
     */
    private static void sayNotOffered(File dir) {
        SpokenRefusal.say(Bundle.WorkspaceTrust_notOffered(PlainText.oneLine(dir.getAbsolutePath(), 160)));
    }

    /** The question itself: the dialog. Tests replace it. */
    static volatile java.util.function.Predicate<File> question = WorkspaceTrust::askThePerson;

    /** Puts the question back to production: the dialog. */
    static void resetQuestion() {
        question = WorkspaceTrust::askThePerson;
    }

    /**
     * With no screen there is nobody to ask, and the answer has always been
     * yes: a silent no would break every command of a CI or an automation
     * launch instead of guarding one. Nothing is STORED by that yes.
     *
     * <p>A test JVM is headless too, and there the yes proved things that
     * were not so: a test that meant "this folder is trusted" passed with
     * its grant deleted, because the question answered for it (3.15.0). A
     * module's tests set this property, and then a folder is trusted when
     * the store says so and at no other time.
     */
    public static final String HEADLESS_ANSWERS_NO = "nmox.trust.headless.keepsSafe";

    private static boolean askThePerson(File dir) {
        if (java.awt.GraphicsEnvironment.isHeadless()) {
            return !Boolean.getBoolean(HEADLESS_ANSWERS_NO);
        }

        // Platform dialog (themed with the rest of the IDE), not a bare
        // Swing window; DialogDisplayer is safe to call from any thread and
        // blocks until the user answers.
        // the message MEANS its markup; the project path is external (a
        // directory can be named <img src=…>) and rides PlainText.escape
        String message = Bundle.WorkspaceTrust_message(PlainText.escape(dir.getAbsolutePath()));
        Object trustOption = Bundle.WorkspaceTrust_trustWorkspace();
        Object keepSafe = Bundle.WorkspaceTrust_keepSafe();
        NotifyDescriptor nd = new NotifyDescriptor(
                // a JLabel renders <html> text (the v1.208.0 fetch class); the
                // path above is escaped so it can only ever paint as characters
                new javax.swing.JLabel(message),
                Bundle.WorkspaceTrust_title(),
                NotifyDescriptor.DEFAULT_OPTION,
                NotifyDescriptor.WARNING_MESSAGE,
                new Object[]{trustOption, keepSafe},
                keepSafe);
        if (trustOption.equals(DialogDisplayer.getDefault().notify(nd))) {
            trust(dir);
            return true;
        }
        return false;
    }

    /**
     * Whether git may be started in {@code folder}: the one question the git
     * device, the status line's chip, line blame, the ship check and the
     * Standup ask. See {@link #gitVerdict}.
     */
    public static boolean gitMayRun(File folder) {
        return gitVerdict(folder, false).answer() == GitAnswer.RUNS;
    }

    /** Forgets what git said about where repositories are: the rack was aimed again. */
    public static void forgetGitAnswers() {
        GitWhere.forget();
        VERDICTS.clear();
    }

    /** What {@link #gitVerdict} found. */
    public enum GitAnswer {
        /** Git may be started in the folder. */
        RUNS,
        /** Git finds no repository to work in from the folder. */
        NO_REPOSITORY,
        /** Git waits until {@link GitVerdict#folder} is trusted, and that folder may be asked about. */
        ASK,
        /** Git waits, and {@link GitVerdict#folder} is never asked about: the home folder, the default workspace, a folder above home. */
        NEVER,
        /** Asked on the event thread before git has answered: not yet. */
        NOT_YET
    }

    /**
     * @param folder the folder that would have to be trusted, for
     *        {@link GitAnswer#ASK} and {@link GitAnswer#NEVER}; else null
     * @param repository true when the folder itself is trusted and it is
     *        its REPOSITORY, which git found at {@code folder}, that is not
     */
    public record GitVerdict(GitAnswer answer, File folder, boolean repository) {
    }

    /**
     * Whether git may be started in {@code folder}, and if not, which
     * folder it waits for (3.15.0). Two things must hold, and no folder is
     * exempt from either:
     *
     * <p><b>One: the folder's real path is inside a folder the person
     * trusted.</b> A stored grant, nothing else. The home folder and the
     * default workspace are not trusted for git and are never offered as a
     * grant. Until 3.15.0 a repository rooted at the home folder or above
     * it passed as the person's own (people who keep their dotfiles in git
     * have one), and that pass reached every folder beneath home that was
     * not a repository of its own. Measured, each with the folder's own
     * program run and nobody asked: a folder there dressed as a bare
     * repository; a folder that is a link into a repository elsewhere; and,
     * once the home repository had been staged with {@code git add -A}, a
     * {@code git status} ANYWHERE in it, which starts a status inside every
     * clone beneath it under the clone's configuration.
     *
     * <p><b>Two: the repository git itself would use from there is inside
     * a trusted folder too</b>: its git directory, its common directory (a
     * worktree's is elsewhere) and its top level. The IDE does not work out
     * where those are. It asks git ({@link GitWhere}), and only once the
     * first thing holds, so that no process is started in a folder nobody
     * trusted.
     *
     * <p>Reads the disk and may start git: never on the event thread,
     * where an answer not already known is {@link GitAnswer#NOT_YET}.
     *
     * @param fresh ask git again even where its answer is remembered
     */
    public static GitVerdict gitVerdict(File folder, boolean fresh) {
        if (folder == null) {
            return new GitVerdict(GitAnswer.NO_REPOSITORY, null, false);
        }
        String key = folder.getAbsolutePath();
        if (java.awt.EventQueue.isDispatchThread()) {
            // the last verdict worked out off this thread, or none yet
            GitVerdict known = VERDICTS.get(key);
            if (known == null) {
                GitWhere.later(() -> VERDICTS.put(key, decide(folder, false)));
                return new GitVerdict(GitAnswer.NOT_YET, null, false);
            }
            return known;
        }
        GitVerdict verdict = decide(folder, fresh);
        VERDICTS.put(key, verdict);
        return verdict;
    }

    /** What the event thread may read: the verdicts last worked out, forgotten with git's answers. */
    private static final java.util.Map<String, GitVerdict> VERDICTS = new java.util.concurrent.ConcurrentHashMap<>();

    private static GitVerdict decide(File folder, boolean fresh) {
        File real = GitWhere.real(folder);
        if (real == null) {
            return new GitVerdict(GitAnswer.NO_REPOSITORY, null, false);
        }
        if (!trustedReal(real)) {
            return new GitVerdict(neverOffered(folder) || neverOffered(real)
                    ? GitAnswer.NEVER : GitAnswer.ASK, folder, false);
        }
        GitWhere.Answer where = GitWhere.of(real, fresh);
        if (where.none()) {
            return new GitVerdict(GitAnswer.NO_REPOSITORY, null, false);
        }
        for (File part : java.util.List.of(where.topLevel(), where.commonDir(), where.gitDir())) {
            if (!trustedReal(part)) {
                // a directory called .git names the folder that holds it
                File needed = part != where.topLevel() && part.getName().equals(".git")
                        && part.getParentFile() != null ? part.getParentFile() : part;
                return new GitVerdict(neverOffered(needed) ? GitAnswer.NEVER : GitAnswer.ASK, needed, true);
            }
        }
        return new GitVerdict(GitAnswer.RUNS, null, false);
    }

    /**
     * Whether {@code real}, a real path, is a trusted folder or inside one,
     * the grants read by their real paths too. Git's rule and nobody
     * else's: a rack aimed through a link at a trusted project is ordinary
     * use, and a link INSIDE a trusted project that leads out of it is not
     * covered by the grant.
     */
    private static boolean trustedReal(File real) {
        java.util.List<String> grants;
        synchronized (WorkspaceTrust.class) {
            grants = java.util.List.copyOf(trustedPaths);
        }
        java.nio.file.Path path = real.toPath();
        for (String grant : grants) {
            File granted = GitWhere.real(new File(grant));
            if (granted != null && path.startsWith(granted.toPath())) {
                return true;
            }
        }
        return false;
    }

    /**
     * Whether {@code folder} is one the person is never asked to trust: the
     * home folder, the default workspace, or a folder ABOVE home. A grant on
     * any of them would cover every clone beneath it; a folder above home
     * ({@code C:\}, {@code /tmp} over a home of {@code /tmp/x}) is not the
     * person's alone. Nothing is one of them when {@code user.home} cannot
     * be believed.
     */
    public static boolean neverOffered(File folder) {
        return neverOffered(folder, System.getProperty("user.home"));
    }

    static boolean neverOffered(File folder, String home) {
        File h = usableHome(home);
        if (folder == null || h == null) {
            return false;
        }
        if (isOwnFolder(folder, home)) {
            return true;
        }
        File realHome = GitWhere.real(h);
        java.nio.file.Path f = folder.getAbsoluteFile().toPath();
        return h.toPath().startsWith(f) || (realHome != null && (realHome.toPath().startsWith(f)
                || f.equals(realHome.toPath().resolve(DEFAULT_WORKSPACE))));
    }

    /**
     * Whether {@code folder} is one of the two folders nothing is ever asked
     * about (3.15.0): the person's home folder EXACTLY, and the default
     * workspace {@code ~/NMOX} EXACTLY, which the rack aims at when nothing
     * else has been opened.
     *
     * <p>They are the person's own and the product's own, a REPL or a tunnel
     * started there with no project open ran unasked before 3.15.0, and the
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
        File f = folder.getAbsoluteFile();
        return f.equals(h) || f.equals(new File(h, DEFAULT_WORKSPACE));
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
