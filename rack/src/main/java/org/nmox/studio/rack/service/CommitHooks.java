package org.nmox.studio.rack.service;

import java.awt.AWTEvent;
import java.awt.Component;
import java.awt.Container;
import java.awt.Toolkit;
import java.awt.event.WindowEvent;
import java.io.File;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.BiFunction;
import java.util.function.BiPredicate;
import java.util.function.Supplier;
import java.util.logging.Level;
import java.util.logging.Logger;
import java.util.stream.Collectors;
import javax.swing.JDialog;
import org.nmox.studio.core.trust.TrustRule;
import org.openide.util.Lookup;
import org.openide.util.NbBundle.Messages;
import org.openide.windows.OnShowing;

/**
 * Asks about trust before the platform's git window commits in a repository
 * whose hooks would run (ledger 166).
 *
 * <p>A commit starts {@code pre-commit}, {@code commit-msg} and
 * {@code post-commit}, programs that lie in the repository. The commit is
 * the platform's (JGit, not git), so nothing of ours stood before it.
 *
 * <p><b>Why the window and not the action.</b> The commit action is reached
 * from the Team menu, a file's context menu, the toolbar, a shortcut and the
 * git chip, and the Commit button of the Show Changes and Diff windows calls
 * it directly, past everything that is registered. Every one of them opens
 * the same commit window before anything is committed ({@code CommitAction}
 * is the only caller of the commit, and only after that window said yes;
 * read from the bytecode of RELEASE310). So the question is asked when that
 * window opens, and a No closes it.
 *
 * <p><b>What would run is asked of JGit</b>, through the calls the commit
 * itself makes: the same repository, {@code core.hooksPath} from wherever
 * JGit reads it (an included file too), the common directory of a linked
 * worktree, and the hook files it would find. A second reading of git's
 * settings would be one that could differ. Looking starts nothing of the
 * repository's.
 *
 * <p><b>The rule is Workspace Trust's own</b> ({@link WorkspaceTrust#startHere(File, boolean)}),
 * the one the GIT device goes by: in a trusted repository hooks run as they
 * do in a terminal and nobody is asked, and a yes to its question is the yes
 * to the folder.
 *
 * <p><b>Where that question cannot help, there is one for this commit</b>
 * ({@link #once}). No trust is ever stored for the home folder, for
 * {@code ~/NMOX} or for a folder above home, and people keep their settings
 * in a repository there; and on a slow disk it may not be known in time
 * whether the folder is trusted. A refusal would close a window that worked
 * before, with no yes to give. So the hooks are named and the person says
 * yes to this commit. <b>That yes is not a grant:</b> it is stored nowhere,
 * no listener hears of it, {@link WorkspaceTrust} goes on answering as
 * before for every other tool and every folder beneath, and the next commit
 * window asks again. What it lets run is what a commit in a terminal would.
 *
 * <p>Merge, revert, cherry-pick, rebase, pull and push run hooks as well and
 * open other windows or none. {@link HookGate} asks about those, at the place
 * where JGit looks for a hook. The commit comes by there too, and the yes
 * given here is the yes there ({@link #yesOfTheWindow}); a hook that was
 * written while the window was open was not named and is asked about there.
 *
 * <p>If a new platform renames the panel, no commit window is recognised
 * here and nothing says so while the app runs; the build is what notices
 * ({@code CommitHooksPlatformTest}).
 */
@OnShowing
@Messages({
    "# Stands in front of the question \"Do you trust the files in this folder?\". {0} - lines the program makes: the path of each hook",
    "CommitHooks_runs=A commit here starts these programs, the git hooks of this repository:<br><br>{0}<br><br>",
    "# Stands in front of the question \"Do you trust the files in this folder?\". core.hooksPath is the name of a git setting and is not translated. {0} - a folder, a path",
    "CommitHooks_folder=A commit here starts the programs it finds in this folder, which the git setting core.hooksPath names:<br><br>{0}<br><br>",
    "# Stands in the question CommitHooks_once where the hooks could not be listed",
    "CommitHooks_unknown=It could not be found out in time whether this repository has git hooks. Those are programs, and a commit starts them.<br><br>",
    "CommitHooks_onceTitle=Git Hooks",
    "# {0} - one of CommitHooks_runs, CommitHooks_folder and CommitHooks_unknown, {1} - the repository, a path",
    "CommitHooks_once=<html><b>Commit here this once?</b><br><br>{0}Repository: <code>{1}</code><br><br>A yes is for this commit only. It does not trust the folder, nothing is<br>remembered, and the next commit here asks again.</html>",
    "CommitHooks_allowOnce=Allow Once"
})
public final class CommitHooks implements Runnable {

    /** The commit window's contents, and the repository it commits to. {@code CommitHooksPlatformTest} holds both names. */
    static final String PANEL = "org.netbeans.modules.git.ui.commit.GitCommitPanel";
    static final String REPOSITORY = "repository";
    /** Opens the repository the way the git window does. */
    private static final String REPOSITORIES = "org.netbeans.libs.git.jgit.Utils";

    /** The hooks JGit runs for a commit ({@code CommitCommand.call}). It knows no {@code prepare-commit-msg}. */
    static final List<String> HOOKS = List.of("pre-commit", "commit-msg", "post-commit");

    private static final Logger LOG = Logger.getLogger(CommitHooks.class.getName());

    /**
     * What a commit would start.
     *
     * @param files the hook files that are there and would be run
     * @param folder the folder {@code core.hooksPath} names, or null when it is not set or is no folder
     * @param known false when it could not be found out
     */
    record Runs(List<File> files, File folder, boolean known) {

        static final Runs UNKNOWN = new Runs(List.of(), null, false);

        boolean nothing() {
            return known && files.isEmpty() && folder == null;
        }

        /** Whether a yes to this is a yes to {@code hook}: it was named, or only its folder was, or nothing could be and the person was told so. */
        boolean covers(String hook) {
            return files.isEmpty() && (folder != null || !known) || files.stream().anyMatch(file -> file.getName().equals(hook));
        }
    }

    /** What would run in a repository. A test puts one of its own here. */
    static volatile BiFunction<File, List<String>, Runs> look = CommitHooks::lookWithJGit;

    /** The question: the folder it is about, and the words in front of it. A test answers here. */
    static volatile BiPredicate<File, String> question = WorkspaceTrust::askThePerson;

    /** The question for one commit: the repository and all its words. A test answers here. */
    static volatile BiPredicate<File, String> once = CommitHooks::askForThisCommit;

    /** Where the platform's classes are found: the loader that sees every module. A test names the packaged ones. */
    static volatile Supplier<ClassLoader> loader = CommitHooks::everyModule;

    /**
     * The yes of the commit window that was open last, for the commit that
     * follows it ({@link HookGate}): the commit is made later, on another
     * thread, and is not asked about twice. A yes that no commit followed
     * serves nobody else: only what the commit window starts asks for it, and
     * the next one that opens clears it.
     */
    private record Yes(File repository, Runs shown) {
    }

    private static final AtomicReference<Yes> YES = new AtomicReference<>();

    /** Taken once: what the person said yes to at the commit window of {@code repository}, or null. */
    static Runs yesOfTheWindow(File repository) {
        Yes yes = YES.get();
        return yes != null && yes.repository().equals(repository) && YES.compareAndSet(yes, null) ? yes.shown() : null;
    }

    static void resetForTest() {
        YES.set(null);
        loader = CommitHooks::everyModule;
        look = CommitHooks::lookWithJGit;
        question = WorkspaceTrust::askThePerson;
        once = CommitHooks::askForThisCommit;
    }

    @Override
    public void run() {
        Toolkit.getDefaultToolkit().addAWTEventListener(CommitHooks::opened, AWTEvent.WINDOW_EVENT_MASK);
        TrustRule.later(HookGate::stand); // the window is up, and this loads JGit
    }

    private static void opened(AWTEvent event) {
        if (event.getID() == WindowEvent.WINDOW_OPENED && event.getSource() instanceof JDialog dialog) {
            // a transfer that ran while it was put up takes it down again with GIT_SSH set, and most commands open a window first
            TrustRule.later(HookGate::stand);
            String refused = refusal(dialog, dialog.getTitle(), PANEL);
            if (refused != null) {
                // the way its own close button goes: disposing of it would read as the default answer, which is Commit
                dialog.dispatchEvent(new WindowEvent(dialog, WindowEvent.WINDOW_CLOSING));
                SpokenRefusal.say(refused);
            }
        }
    }

    /**
     * Why the commit window that has just opened must close again, or null
     * when it may stay or is no commit window. Its first key or click is
     * still to come: the question is asked here and now, on the event
     * thread, so that none arrives before the answer.
     */
    static String refusal(Container window, String title, String panelType) {
        Component panel = find(window, panelType);
        if (panel == null) {
            return null;
        }
        try {
            return askToCommit(repositoryOf(panel, panelType));
        } catch (ReflectiveOperationException | RuntimeException | LinkageError ex) {
            LOG.log(Level.WARNING, "the repository of the commit window could not be told", ex);
            return Bundle.WorkspaceTrust_unsure(String.valueOf(title));
        }
    }

    /** How long the event thread looks before it asks, both looks together; the last of them may add {@link TrustRule#EDT_WAIT_LOOK_MS}. */
    static final int WAIT_MS = 1500;

    /**
     * Null when a commit in {@code repository} may go on, else why not, as a
     * sentence. Asks the person where hooks would run and the repository is
     * not trusted. Only the person's own No is a reason not to go on.
     */
    static String askToCommit(File repository) {
        YES.set(null);
        long until = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(WAIT_MS);
        TrustRule.Start start = WorkspaceTrust.startHere(repository, false);
        if (start.starts()) {
            return null;
        }
        Runs runs = lookBriefly(repository, HOOKS, TimeUnit.NANOSECONDS.toMillis(until - System.nanoTime()));
        if (runs.nothing()) {
            return null;
        }
        start = settled(repository, start, null, until);
        // each yes is followed by another look, as in WorkspaceTrust: the folder, then the repository it is part of
        for (int asked = 0; asked < 5 && start.answer() == TrustRule.StartAnswer.ASK; asked++) {
            File folder = start.folder();
            if (!question.test(folder, words(runs))) {
                return keptSafe(repository);
            }
            until = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(WAIT_MS);
            start = settled(repository, WorkspaceTrust.startHereAssuming(repository, false, folder), folder, until);
        }
        // never trusted as a whole, not known in time, or anything else a yes to the folder does not change
        if (!start.starts() && !once.test(repository, onceWords(repository, runs))) {
            return keptSafe(repository);
        }
        YES.set(new Yes(repository, runs));
        return null;
    }

    /** The answer about trust, waited for until {@code until} where it is still being worked out. */
    private static TrustRule.Start settled(File repository, TrustRule.Start start, File assumed, long until) {
        if (start.answer() != TrustRule.StartAnswer.NOT_YET) {
            return start;
        }
        TrustRule.Start now;
        do { // once at least: it may have come while the hooks were looked for
            now = WorkspaceTrust.startHereAssuming(repository, false, assumed);
        } while (now.answer() == TrustRule.StartAnswer.NOT_YET && System.nanoTime() < until);
        return now;
    }

    private static String keptSafe(File repository) {
        return Bundle.WorkspaceTrust_keptSafe(WorkspaceTrust.plainly(repository.getAbsolutePath(), 160));
    }

    /** The words of the question for one commit. */
    static String onceWords(File repository, Runs runs) {
        String first = words(runs);
        return Bundle.CommitHooks_once(first.isEmpty() ? Bundle.CommitHooks_unknown() : first,
                WorkspaceTrust.leftToRight(repository.getAbsolutePath()));
    }

    /** Stores nothing, whatever the answer. */
    private static boolean askForThisCommit(File repository, String words) {
        return WorkspaceTrust.askWith(repository, Bundle.CommitHooks_onceTitle(), words, Bundle.CommitHooks_allowOnce());
    }

    /** What stands in front of the question: every file by name, or the folder where none is there yet. */
    static String words(Runs runs) {
        if (!runs.files().isEmpty()) {
            return Bundle.CommitHooks_runs(named(runs.files()));
        }
        return runs.folder() == null ? ""
                : Bundle.CommitHooks_folder("<code>" + WorkspaceTrust.leftToRight(runs.folder().getPath()) + "</code>");
    }

    /** The hook files, one to a line. */
    static String named(List<File> files) {
        return files.stream().map(file -> "<code>" + WorkspaceTrust.leftToRight(file.getPath()) + "</code>")
                .collect(Collectors.joining("<br>"));
    }

    /** The disk is read by a worker. One that does not answer in time is a reason to ask, not to go on. */
    static Runs lookBriefly(File repository, List<String> hooks, long forMs) {
        AtomicReference<Runs> answer = new AtomicReference<>(Runs.UNKNOWN);
        BiFunction<File, List<String>, Runs> now = look;
        try {
            TrustRule.later(() -> answer.set(now.apply(repository, hooks))).waitFinished(Math.max(1, forMs));
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
        }
        return answer.get();
    }

    /** The command's own way of finding its hooks, asked and not run. */
    static Runs lookWithJGit(File repository, List<String> hooks) {
        try {
            ClassLoader classes = loader.get();
            Class<?> repositoryType = Class.forName("org.eclipse.jgit.lib.Repository", true, classes);
            Class<?> fileSystemType = Class.forName("org.eclipse.jgit.util.FS", true, classes);
            Class<?> settingsType = Class.forName("org.eclipse.jgit.lib.Config", true, classes);
            Method findHook = fileSystemType.getMethod("findHook", repositoryType, String.class);
            try (AutoCloseable opened = (AutoCloseable) Class.forName(REPOSITORIES, true, classes)
                    .getMethod("getRepositoryForWorkingDir", File.class).invoke(null, repository)) {
                Object fileSystem = repositoryType.getMethod("getFS").invoke(opened);
                List<File> files = new ArrayList<>();
                for (String hook : hooks) {
                    if (findHook.invoke(fileSystem, opened, hook) instanceof File file) {
                        files.add(file);
                    }
                }
                Object settings = repositoryType.getMethod("getConfig").invoke(opened);
                String set = (String) settingsType.getMethod("getString", String.class, String.class, String.class)
                        .invoke(settings, "core", null, "hooksPath");
                File folder = set == null ? null : repository.toPath().resolve(set).normalize().toFile();
                return new Runs(List.copyOf(files), folder != null && folder.isDirectory() ? folder : null, true);
            }
        } catch (Exception | LinkageError ex) { // AutoCloseable.close is declared to throw anything
            LOG.log(Level.INFO, "what git would run in " + repository + " could not be found out", ex);
            return Runs.UNKNOWN;
        }
    }

    private static ClassLoader everyModule() {
        ClassLoader system = Lookup.getDefault().lookup(ClassLoader.class);
        return system != null ? system : CommitHooks.class.getClassLoader();
    }

    /** The first component in {@code in} whose class is, or extends, the one called {@code type}. */
    private static Component find(Container in, String type) {
        for (Component child : in.getComponents()) {
            if (declaring(child, type) != null) {
                return child;
            }
            Component inside = child instanceof Container container ? find(container, type) : null;
            if (inside != null) {
                return inside;
            }
        }
        return null;
    }

    private static Class<?> declaring(Component component, String type) {
        Class<?> c = component.getClass();
        while (c != null && !c.getName().equals(type)) {
            c = c.getSuperclass();
        }
        return c;
    }

    private static File repositoryOf(Component panel, String type) throws ReflectiveOperationException {
        Field field = declaring(panel, type).getDeclaredField(REPOSITORY);
        field.setAccessible(true);
        if (field.get(panel) instanceof File repository) {
            return repository;
        }
        throw new NoSuchFieldException(REPOSITORY + " holds no folder");
    }
}
