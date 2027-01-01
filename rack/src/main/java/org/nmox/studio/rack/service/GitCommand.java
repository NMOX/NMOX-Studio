package org.nmox.studio.rack.service;

import java.io.File;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.List;
import java.util.Optional;
import java.util.function.Supplier;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * A command of the platform's git window, told from the thread that runs it
 * (ledgers 166 and 187).
 *
 * <p>JGit does not say for which repository it is about to start a program.
 * Every command of the git window is a {@code GitProgressSupport} that runs
 * as one task of a {@code RequestProcessor}; the thread knows its task, the
 * task its command and the command its repository ({@link #ofThisThread}).
 * Where that cannot be told, because somebody else uses JGit or because the
 * platform has changed, the questions say so.
 *
 * @param itself what it is known by, or null when it could not be told
 * @param repository its repository, or null when it could not be told
 * @param fromCommitWindow whether the commit window started it
 */
record GitCommand(Object itself, File repository, boolean fromCommitWindow) {

    static final GitCommand UNKNOWN = new GitCommand(null, null, false);

    private static final Logger LOG = Logger.getLogger(GitCommand.class.getName());

    /** The platform's names. {@code GitHooksPlatformTest} holds each. */
    static final String COMMAND = "org.netbeans.modules.git.client.GitProgressSupport";
    static final String COMMIT = "org.netbeans.modules.git.ui.commit.CommitAction$CommitProgressSupport";

    /** The command this thread runs. A test names one. */
    static volatile Supplier<GitCommand> who = GitCommand::ofThisThread;

    static void resetForTest() {
        who = GitCommand::ofThisThread;
    }

    private static final StackWalker STACK = StackWalker.getInstance();

    private static final String SUBMODULE = "org.eclipse.jgit.api.SubmoduleUpdateCommand";

    /**
     * The command this thread runs. A submodule is another repository than
     * the command's, with hooks and settings of its own, so there the
     * repository cannot be told.
     */
    static GitCommand whose() {
        GitCommand command = who.get();
        boolean submodule = STACK.walk(frames -> frames.anyMatch(frame -> frame.getClassName().equals(SUBMODULE)));
        return submodule ? new GitCommand(command.itself(), null, false) : command;
    }

    /** The outermost of the commands that make a commit, or "": a rebase commits, and so does a merge. */
    static String committing() {
        return STACK.walk(frames -> frames.map(StackWalker.StackFrame::getClassName)
                .filter(name -> name.startsWith("org.eclipse.jgit.api.") || name.startsWith("org.netbeans.libs.git.jgit.commands."))
                .map(name -> name.substring(name.lastIndexOf('.') + 1))
                .filter(List.of("CommitCommand", "MergeCommand", "RevertCommand", "CherryPickCommand", "RebaseCommand")::contains)
                .reduce((inner, outer) -> outer)).orElse("");
    }

    /**
     * Whether JGit reads files into a stash and has not changed one yet. It
     * puts the files back to the last commit in the same call, when the
     * stash is made.
     */
    static boolean fillsAStash() {
        List<String> types = STACK.walk(frames -> frames.map(StackWalker.StackFrame::getClassName).toList());
        return types.contains(STASH) && !types.contains(WRITES_FILES);
    }

    /** JGit's names. {@code GitFiltersPlatformTest} drives a real stash. */
    private static final String STASH = "org.eclipse.jgit.api.StashCreateCommand";
    private static final String WRITES_FILES = "org.eclipse.jgit.dircache.DirCacheCheckout";

    /** The command of the git window that this thread runs. */
    static GitCommand ofThisThread() {
        try {
            Object task = value(Thread.currentThread(), "org.openide.util.RequestProcessor$Processor", "todo").orElse(null);
            return task == null ? UNKNOWN : of(value(task, "org.openide.util.Task", "run").orElse(null));
        } catch (ReflectiveOperationException | RuntimeException ex) {
            LOG.log(Level.WARNING, "the git command of this thread could not be told", ex);
            return UNKNOWN;
        }
    }

    /** What {@code running} is, when it is a command of the git window. */
    static GitCommand of(Object running) throws ReflectiveOperationException {
        Class<?> type = running == null ? null : named(running.getClass(), COMMAND);
        if (type == null) {
            return UNKNOWN;
        }
        Method repository = type.getDeclaredMethod("getRepositoryRoot");
        repository.setAccessible(true);
        return new GitCommand(running, (File) repository.invoke(running), named(running.getClass(), COMMIT) != null);
    }

    /** The field of {@code of} that the class called {@code type} declares; empty when it is no such thing. */
    private static Optional<Object> value(Object of, String type, String name) throws ReflectiveOperationException {
        Class<?> declares = named(of.getClass(), type);
        if (declares == null) {
            return Optional.empty();
        }
        Field field = declares.getDeclaredField(name);
        field.setAccessible(true);
        return Optional.ofNullable(field.get(of));
    }

    private static Class<?> named(Class<?> type, String name) {
        Class<?> at = type;
        while (at != null && !at.getName().equals(name)) {
            at = at.getSuperclass();
        }
        return at;
    }
}
