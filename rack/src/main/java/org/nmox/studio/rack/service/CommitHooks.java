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
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.BiPredicate;
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.logging.Level;
import java.util.logging.Logger;
import java.util.stream.Collectors;
import javax.swing.JDialog;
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
 * <p><b>The rule is Workspace Trust's own</b> ({@link WorkspaceTrust#askToStartHere(File)}),
 * the one the GIT device goes by: in a trusted repository hooks run as they
 * do in a terminal and nobody is asked, and a yes here is the yes to the
 * folder.
 *
 * <p>Merge, revert, rebase and push run hooks as well and open other windows
 * or none. They are not asked about here: item 166 says so.
 */
@OnShowing
@Messages({
    "# Stands in front of the question \"Do you trust the files in this folder?\". {0} - lines the program makes: the path of each hook",
    "CommitHooks_runs=A commit here starts these programs, the git hooks of this repository:<br><br>{0}<br><br>",
    "# Stands in front of the question \"Do you trust the files in this folder?\". core.hooksPath is the name of a git setting and is not translated. {0} - a folder, a path",
    "CommitHooks_folder=A commit here starts the programs it finds in this folder, which the git setting core.hooksPath names:<br><br>{0}<br><br>"
})
public final class CommitHooks implements Runnable {

    /** The commit window's contents, and the repository it commits to. {@code CommitHooksPlatformTest} holds both names. */
    static final String PANEL = "org.netbeans.modules.git.ui.commit.GitCommitPanel";
    static final String REPOSITORY = "repository";
    /** Opens the repository the way the git window does. */
    private static final String REPOSITORIES = "org.netbeans.libs.git.jgit.Utils";

    /** The hooks JGit runs for a commit ({@code CommitCommand.call}). It knows no {@code prepare-commit-msg}. */
    private static final List<String> HOOKS = List.of("pre-commit", "commit-msg", "post-commit");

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
    }

    /** What would run in a repository. A test puts one of its own here. */
    static volatile Function<File, Runs> look = CommitHooks::lookWithJGit;

    /** The question: the folder it is about, and the words in front of it. A test answers here. */
    static volatile BiPredicate<File, String> question = WorkspaceTrust::askThePerson;

    /** Where the platform's classes are found: the loader that sees every module. A test names the packaged ones. */
    static volatile Supplier<ClassLoader> loader = CommitHooks::everyModule;

    static void resetForTest() {
        loader = CommitHooks::everyModule;
        look = CommitHooks::lookWithJGit;
        question = WorkspaceTrust::askThePerson;
    }

    @Override
    public void run() {
        Toolkit.getDefaultToolkit().addAWTEventListener(CommitHooks::opened, AWTEvent.WINDOW_EVENT_MASK);
    }

    private static void opened(AWTEvent event) {
        if (event.getID() == WindowEvent.WINDOW_OPENED && event.getSource() instanceof JDialog dialog) {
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

    /**
     * Null when a commit in {@code repository} may go on, else why not, as a
     * sentence. Asks the person where hooks would run and the repository is
     * not trusted.
     */
    static String askToCommit(File repository) {
        if (WorkspaceTrust.startHere(repository, false).starts()) {
            return null;
        }
        Runs runs = lookBriefly(repository);
        return runs.nothing() ? null
                : WorkspaceTrust.askToStartHere(repository, folder -> question.test(folder, words(runs)));
    }

    /** What stands in front of the question: every file by name, or the folder where none is there yet. */
    static String words(Runs runs) {
        if (!runs.files().isEmpty()) {
            return Bundle.CommitHooks_runs(runs.files().stream()
                    .map(file -> "<code>" + WorkspaceTrust.leftToRight(file.getPath()) + "</code>")
                    .collect(Collectors.joining("<br>")));
        }
        return runs.folder() == null ? ""
                : Bundle.CommitHooks_folder("<code>" + WorkspaceTrust.leftToRight(runs.folder().getPath()) + "</code>");
    }

    /** The disk is read by a worker. One that does not answer in time is a reason to ask, not to go on. */
    private static Runs lookBriefly(File repository) {
        AtomicReference<Runs> answer = new AtomicReference<>(Runs.UNKNOWN);
        Function<File, Runs> now = look;
        try {
            GitWhere.later(() -> answer.set(now.apply(repository))).waitFinished(WorkspaceTrust.EDT_WAIT_PRESS_MS);
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
        }
        return answer.get();
    }

    /** The commit's own way of finding its hooks, asked and not run. */
    static Runs lookWithJGit(File repository) {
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
                for (String hook : HOOKS) {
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
            LOG.log(Level.INFO, "what a commit would run in " + repository + " could not be found out", ex);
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
