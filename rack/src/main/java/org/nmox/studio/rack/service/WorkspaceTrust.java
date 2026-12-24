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

    /** Prompts the user to trust the workspace folder (blocking Swing Dialog). */
    public static boolean requestTrust(File dir) {
        if (dir == null) {
            return false;
        }
        if (isTrusted(dir)) {
            return true;
        }
        // Workspace trust is an interactive guard: it asks a human before
        // running a stranger's tasks. With no human present - CI, tests,
        // headless/automation launches - there is no prompt to answer, and
        // silently denying would break every command instead of guarding
        // one. No interaction, no interactive attack to defend, so allow.
        if (java.awt.GraphicsEnvironment.isHeadless()) {
            return true;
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
     * Whether git may be spawned for a folder without asking (3.5.13): the
     * one question the git chip, line blame and the Standup ask.
     *
     * <p>The anchor is the REPOSITORY's root, the folder holding
     * {@code .git}, because that is where the configuration git honours
     * lives (3.5.7): a trusted sub-folder of a repository nobody trusted
     * does not make its {@code .git/config} trustworthy. The Standup had
     * asked about the board's own folder, so a trusted project inside an
     * untrusted repository still ran {@code git log} under that
     * repository's configuration.
     *
     * <p>A repository rooted at the user's home folder, or above it, is the
     * user's own: its configuration is as much theirs as
     * {@code ~/.gitconfig}, which git reads for every command anyway, and
     * nobody else can write there. People who keep their dotfiles in git
     * have exactly this. Without the rule every folder under home that is
     * not a repository of its own resolved to that root, the notice asked
     * for trust in the whole home folder on every start, and granting it
     * would have trusted every clone beneath it.
     *
     * @param folder any folder; false when it is in no repository
     */
    public static boolean gitMayRun(File folder) {
        return gitMayRun(folder, System.getProperty("user.home"), WorkspaceTrust::isTrusted);
    }

    static boolean gitMayRun(File folder, String home, java.util.function.Predicate<File> trusted) {
        File root = org.nmox.studio.core.util.GitFacts.honouredRoot(folder);
        if (root == null) {
            return false;
        }
        return ownWorkingTree(root, home) || trusted.test(root);
    }

    /**
     * The folder that must be trusted before git may be started in
     * {@code folder}, or null when none must be: there is no repository
     * there, or the repository is the person's own.
     *
     * <p>It is the folder whose configuration git will honour, found the
     * way git finds it ({@code GitFacts.honouredRoot}, 3.15.0). Until then
     * the search knew only {@code .git} entries, so a plain folder dressed
     * as a bare repository beneath a home folder kept in git resolved to
     * the home repository and passed as the person's own, while git read
     * the folder's own {@code config}: measured, its {@code core.fsmonitor}
     * ran when a rack was merely aimed there.
     *
     * <p>The person's own is a working tree (a {@code .git} entry, never the
     * bare layout) rooted at the home folder or above it.
     */
    public static File gitRootToTrust(File folder) {
        return gitRootToTrust(folder, System.getProperty("user.home"));
    }

    static File gitRootToTrust(File folder, String home) {
        File root = org.nmox.studio.core.util.GitFacts.honouredRoot(folder);
        return root == null || ownWorkingTree(root, home) ? null : root;
    }

    /** A working tree (never the bare layout) rooted at the home folder or above it. */
    private static boolean ownWorkingTree(File root, String home) {
        return org.nmox.studio.core.util.GitFacts.hasDotGit(root) && holdsHome(root, home);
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

    /**
     * Whether {@code root} is the home folder or one above it, on a path
     * boundary. Only {@link #gitRootToTrust} asks this, about a working
     * tree's root, and "above" stays for it: a person whose dotfiles
     * repository sits one level up is still looking at their own
     * configuration, which git reads for every command anyway. An unusable
     * {@code user.home} answers false here too (3.15.0): resolved against
     * the launch folder it had made a repository at or above THAT folder
     * the person's own.
     */
    static boolean holdsHome(File root, String home) {
        File usable = usableHome(home);
        if (usable == null) {
            return false;
        }
        String h = usable.getAbsolutePath();
        String r = root.getAbsolutePath();
        return h.equals(r) || h.startsWith(r.endsWith(File.separator) ? r : r + File.separator);
    }
}
