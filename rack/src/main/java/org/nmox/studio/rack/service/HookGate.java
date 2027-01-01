package org.nmox.studio.rack.service;

import java.awt.EventQueue;
import java.io.File;
import java.lang.ref.WeakReference;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.BiPredicate;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;
import java.util.logging.Filter;
import java.util.logging.Level;
import java.util.logging.LogRecord;
import java.util.logging.Logger;
import java.util.stream.Stream;
import org.nmox.studio.core.trust.TrustRule;
import org.openide.util.NbBundle.Messages;
import org.openide.util.RequestProcessor;

/**
 * Asks about trust before a command of the platform's git window starts a
 * hook of the repository (ledger 166): a merge, a revert, a cherry-pick, a
 * rebase, a pull and a push. A commit is asked about at its own window
 * ({@link CommitHooks}), and that yes counts here.
 *
 * <p><b>One place.</b> JGit looks for a hook at one place, and asks for the
 * settings on its way there. {@link HookReader} stands in those settings and
 * calls {@link #beforeSettings}, which looks at who is asking: only a hook
 * that is about to be looked for goes on from there, and a transfer that may
 * start a program the settings name ({@link RemotePrograms}).
 *
 * <p><b>Which repository.</b> The settings do not say. Every command of the
 * git window is a {@code GitProgressSupport} that runs as one task of a
 * {@code RequestProcessor}; the thread knows its task, the task its command
 * and the command its repository ({@link #ofThisThread}). Where that cannot
 * be told, because somebody else uses JGit or because the platform has
 * changed, the question says so and is about that one hook.
 *
 * <p><b>One command, one question.</b> A command begins when its task begins
 * to run and ends with it: one press in the git window. What was answered is
 * kept on the thread beside the command it was for, so no other command
 * finds it, and is good for the hooks that were named. A hook that comes
 * later and was not named is asked about.
 *
 * <p><b>The rule is Workspace Trust's own</b>, as at the commit window:
 * trusted runs unasked, a folder that may be asked about is asked about, and
 * for the rest there is a yes that is stored nowhere.
 *
 * <p><b>The question is asked on the event thread, and no lock of ours is
 * held meanwhile.</b> The platform holds one of its own for the repository
 * while a command runs. Should the event thread be waiting for that, nobody
 * could answer: the wait ends after {@link #STUCK_MS} without a sign of life
 * and counts as no yes.
 *
 * <p><b>No yes</b> stops the command as a hook that refuses would
 * ({@link HookRefused}), and what is left behind is said. Only after
 * {@code post-commit} is there nothing to stop: the commit is made, and
 * stands without its hook.
 */
@Messages({
    "# Stands in front of the question \"Do you trust the files in this folder?\". {0} - lines the program makes: the path of each hook",
    "HookGate_runs=The git command you started runs these programs, the git hooks of this repository:<br><br>{0}<br><br>",
    "# Stands in the question HookGate_once where the hooks could not be listed",
    "HookGate_unknown=It could not be found out in time whether this repository has git hooks. Those are programs, and the git command you started runs them.<br><br>",
    "# {0} - one of HookGate_runs and HookGate_unknown, {1} - the repository, a path",
    "HookGate_once=<html><b>Run git hooks here this once?</b><br><br>{0}Repository: <code>{1}</code><br><br>A yes is for this git command only. It does not trust the folder, nothing is<br>remembered, and the next command here asks again.</html>",
    "# {0} - the name of a hook, as git spells it: pre-push",
    "HookGate_somewhere=<html><b>Run a git hook this once?</b><br><br>A git command is about to run the hook <code>{0}</code>, if its repository has one.<br>A hook is a program that lies in the repository. Which repository it is could<br>not be found out.<br><br>A yes is for this one hook only, and nothing is remembered.</html>",
    "# This and the next five: said when the person did not say yes. {0} - the repository, a path",
    "HookGate_notCommitted=Nothing was committed in {0}: its git hooks would have run, and there was no yes to them.",
    "# {0} - the repository, a path",
    "HookGate_notPushed=Nothing was pushed from {0}: its git hooks would have run, and there was no yes to them.",
    "# {0} - the repository, a path",
    "HookGate_mergeWaits=The merge in {0} is not finished: the git hooks there would have run, and there was no yes to them. The merged files are staged. Commit them to finish the merge.",
    "# {0} - the repository, a path",
    "HookGate_revertWaits=The revert in {0} is not committed: the git hooks there would have run, and there was no yes to them. The changes are staged. Commit them to finish it.",
    "# {0} - the repository, a path",
    "HookGate_rebaseWaits=The rebase in {0} is not finished: the git hooks there would have run, and there was no yes to them. The resolved files are staged. Continue the rebase to finish it.",
    "# {0} - the repository, a path",
    "HookGate_stopped=The git command in {0} stopped: the git hooks there would have run, and there was no yes to them.",
    "# {0} - the name of a hook, as git spells it: pre-push",
    "HookGate_stoppedSomewhere=The git command stopped: it would have run the hook {0}, and there was no yes to it.",
    "# {0} - the name of a hook, as git spells it: post-commit",
    "HookGate_without=The hook {0} did not run: there was no yes to it. Nothing else was left out."
})
final class HookGate {

    private static final Logger LOG = Logger.getLogger(HookGate.class.getName());

    /** JGit's class for each hook, and the hook's file. {@code GitHooksPlatformTest} holds the list whole. */
    static final Map<String, String> HOOKS = Map.of("PreCommitHook", "pre-commit", "CommitMsgHook", "commit-msg",
            "PostCommitHook", "post-commit", "PrePushHook", "pre-push");
    private static final String JGIT_HOOKS = "org.eclipse.jgit.hooks.";
    private static final String POST_COMMIT = "post-commit";

    /** How many frames lie between the settings and the hook at the most: 13 were counted with JGit 7.6. */
    static final int DEEPEST = 40;

    /** Who logs that a post-commit hook failed, as an error with its trace. */
    private static final Logger COMMITS = Logger.getLogger("org.eclipse.jgit.api.CommitCommand");

    /**
     * A command of the git window.
     *
     * @param itself what it is known by, or null when it could not be told
     * @param repository its repository, or null when it could not be told
     * @param fromCommitWindow whether the commit window started it
     */
    record Command(Object itself, File repository, boolean fromCommitWindow) {

        static final Command UNKNOWN = new Command(null, null, false);
    }

    /** What the person said, and about which command. The command is not kept alive for it. */
    private record Answer(WeakReference<Object> command, boolean yes, CommitHooks.Runs shown) {
    }

    /** One command is one task on one thread. */
    private static final ThreadLocal<Answer> ANSWERED = new ThreadLocal<>();

    /** The command this thread runs. A test names one. */
    static volatile Supplier<Command> who = HookGate::ofThisThread;

    /** The question where the repository could not be told: the hook and all its words. A test answers here. */
    static volatile BiPredicate<String, String> somewhere = HookGate::askAboutOne;

    private HookGate() {
    }

    static void resetForTest() {
        who = HookGate::ofThisThread;
        somewhere = HookGate::askAboutOne;
        ANSWERED.remove();
    }

    /** A thread of its own: what stands in a queue behind a disk that does not answer would leave every hook unasked. */
    private static final RequestProcessor LANE = new RequestProcessor("git-hook-gate", 1, true);

    /** How long until it is looked again whether a transfer has ended. */
    private static final int TRANSFER_MS = 1000;

    static void standSoon() {
        LANE.post(HookGate::stand);
    }

    /** From here on JGit asks. Any thread but the event thread: it loads JGit. */
    static void stand() {
        try {
            quiet();
            HookReader.stand();
            if (HookReader.standsOnATransfer()) {
                LANE.post(HookGate::stand, TRANSFER_MS);
            }
        } catch (RuntimeException | LinkageError ex) {
            LOG.log(Level.WARNING, "the git window's commands run hooks unasked: JGit could not be reached", ex);
        }
    }

    /** Called whenever JGit wants a repository's settings: does nothing unless it is on its way to a program. */
    static void beforeSettings() {
        String type = onTheWay();
        if (type == null) {
            return;
        }
        if (type.startsWith(JGIT_HOOKS)) {
            before(hookOf(type));
        } else {
            RemotePrograms.before(whose());
        }
    }

    private static final StackWalker STACK = StackWalker.getInstance();

    /** JGit's class for what this thread is about to do, a hook or a transfer on this computer; null for all the rest. */
    private static String onTheWay() {
        return STACK.walk(frames -> frames.limit(DEEPEST).filter(HookGate::mayStartAProgram).findFirst())
                .map(StackWalker.StackFrame::getClassName).orElse(null);
    }

    private static boolean mayStartAProgram(StackWalker.StackFrame frame) {
        return switch (frame.getMethodName()) {
            case "call" -> frame.getClassName().startsWith(JGIT_HOOKS);
            case "<init>" -> frame.getClassName().equals(RemotePrograms.TRANSFER);
            default -> false;
        };
    }

    /**
     * The command this thread runs. A submodule is another repository than
     * the command's, with hooks and settings of its own, so there it cannot
     * be told.
     */
    private static Command whose() {
        boolean submodule = STACK.walk(frames -> frames.anyMatch(frame -> frame.getClassName().equals(SUBMODULE)));
        return submodule ? Command.UNKNOWN : who.get();
    }

    private static final String SUBMODULE = "org.eclipse.jgit.api.SubmoduleUpdateCommand";

    /** A hook JGit has learnt since is a hook too, and is asked about by the name of its class. */
    private static String hookOf(String type) {
        String simple = type.substring(JGIT_HOOKS.length());
        return HOOKS.getOrDefault(simple, simple);
    }

    /** Returns when {@code hook} may run or there is none, else throws {@link HookRefused}. */
    static void before(String hook) {
        Command command = whose();
        if (command.repository() == null) {
            if (!onEventThread(() -> somewhere.test(hook, Bundle.HookGate_somewhere(hook)))) {
                refuse(hook, command);
            }
            return;
        }
        Answer answer = answerFor(command);
        if (answer != null && !answer.yes()) {
            stop(hook, command); // a rebase comes by once for each commit, and it has been said
        }
        CommitHooks.Runs shown = answer == null ? NONE_YET : answer.shown();
        if (shown.covers(hook)) {
            return;
        }
        CommitHooks.Runs runs = CommitHooks.lookBriefly(command.repository(), fromHereOn(hook), LOOK_MS);
        List<File> others = runs.files().stream().filter(file -> !shown.covers(file.getName())).toList();
        if (runs.known() && others.isEmpty()) {
            return; // nothing would run that was not said yes to
        }
        boolean yes = ask(command.repository(), others);
        ANSWERED.set(new Answer(new WeakReference<>(command.itself()), yes, others.isEmpty() ? CommitHooks.Runs.UNKNOWN
                : new CommitHooks.Runs(Stream.concat(shown.files().stream(), others.stream()).toList(), null, true)));
        if (!yes) {
            refuse(hook, command);
        }
    }

    /** Said yes to so far, where nothing was: covers no hook. */
    private static final CommitHooks.Runs NONE_YET = new CommitHooks.Runs(List.of(), null, true);

    /** What was said to {@code command}, here or at the commit window that started it; null when it has not been asked about. */
    private static Answer answerFor(Command command) {
        Answer last = ANSWERED.get();
        if (last != null && last.command().refersTo(command.itself())) {
            return last;
        }
        CommitHooks.Runs said = command.fromCommitWindow() ? CommitHooks.yesOfTheWindow(command.repository()) : null;
        Answer answer = said == null ? null : new Answer(new WeakReference<>(command.itself()), true, said);
        ANSWERED.set(answer);
        return answer;
    }

    /** How long the git thread waits for a look at the hook files. */
    private static final long LOOK_MS = 10_000;

    /** The hooks that may still run once JGit has come to {@code hook}: what it has passed, it was told to leave out. */
    private static List<String> fromHereOn(String hook) {
        int at = CommitHooks.HOOKS.indexOf(hook);
        return at < 0 ? List.of(hook) : CommitHooks.HOOKS.subList(at, CommitHooks.HOOKS.size());
    }

    private static boolean ask(File repository, List<File> hooks) {
        String first = hooks.isEmpty() ? "" : Bundle.HookGate_runs(CommitHooks.named(hooks));
        String words = Bundle.HookGate_once(first.isEmpty() ? Bundle.HookGate_unknown() : first,
                WorkspaceTrust.leftToRight(repository.getAbsolutePath()));
        return ask(repository, first, () -> CommitHooks.once.test(repository, words));
    }

    /**
     * Workspace Trust's answer, and the person's where it leaves it to them.
     *
     * @param first why it is asked now, in front of the question about the folder
     * @param once the question for this one command, where no yes to the folder can be stored or known
     */
    static boolean ask(File repository, String first, BooleanSupplier once) {
        TrustRule.Start start = WorkspaceTrust.startHere(repository, true);
        // each yes is followed by another look, as in WorkspaceTrust: the folder, then the repository it is part of
        for (int asked = 0; asked < 5 && start.answer() == TrustRule.StartAnswer.ASK; asked++) {
            File folder = start.folder();
            if (!onEventThread(() -> CommitHooks.question.test(folder, first))) {
                return false;
            }
            start = WorkspaceTrust.startHereAssuming(repository, true, folder);
        }
        return start.starts() || onEventThread(once);
    }

    private static boolean askAboutOne(String hook, String words) {
        return WorkspaceTrust.askWith(new File(hook), Bundle.CommitHooks_onceTitle(), words, Bundle.CommitHooks_allowOnce());
    }

    // ---- the event thread --------------------------------------------

    /** How long the event thread may give no sign of life before the question counts as not answered. A test shortens it. */
    static volatile long STUCK_MS = 30_000;

    /**
     * What the person says to {@code question}, asked on the event thread.
     * False when nobody could be asked: the event thread is stuck, it may be
     * waiting for the very command that waits here, or the command was
     * cancelled. A question that is open then stays, and its yes lets
     * nothing run any more.
     */
    static boolean onEventThread(BooleanSupplier question) {
        if (EventQueue.isDispatchThread()) {
            return question.getAsBoolean();
        }
        AtomicBoolean taken = new AtomicBoolean();
        AtomicBoolean yes = new AtomicBoolean();
        CountDownLatch over = new CountDownLatch(1);
        EventQueue.invokeLater(() -> {
            if (taken.compareAndSet(false, true)) {
                try {
                    yes.set(question.getAsBoolean());
                } finally {
                    over.countDown();
                }
            }
        });
        try {
            while (!over.await(Math.min(1000, STUCK_MS), TimeUnit.MILLISECONDS)) {
                CountDownLatch alive = new CountDownLatch(1);
                EventQueue.invokeLater(alive::countDown); // a dialog that is open lets this through
                if (!alive.await(STUCK_MS, TimeUnit.MILLISECONDS)) {
                    LOG.warning("the event thread did not answer, so the question about a git hook was not asked to its end");
                    break;
                }
            }
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt(); // the person cancelled the command
        }
        taken.set(true); // whoever has not been asked by now is not asked any more
        return over.getCount() == 0 && yes.get();
    }

    // ---- no yes ------------------------------------------------------

    private static void refuse(String hook, Command command) {
        if (hook.equals(POST_COMMIT)) {
            SpokenRefusal.say(Bundle.HookGate_without(hook)); // JGit goes on and shows nobody the exception
        }
        stop(hook, command);
    }

    private static void stop(String hook, Command command) {
        HookGate.<RuntimeException>sneak(new HookRefused(sentence(hook, command.repository(), commandOnTheStack()), hook));
    }

    /** JGit declares no exception here and hands this one on: it is its own, for a hook that refuses. */
    @SuppressWarnings("unchecked")
    private static <T extends Throwable> void sneak(Throwable refused) throws T {
        throw (T) refused;
    }

    /** What is left behind, in words. */
    static String sentence(String hook, File repository, String command) {
        if (hook.equals(POST_COMMIT)) {
            return Bundle.HookGate_without(hook);
        }
        if (repository == null) {
            return Bundle.HookGate_stoppedSomewhere(hook);
        }
        String where = WorkspaceTrust.plainly(repository.getAbsolutePath(), 160);
        return switch (hook.equals("pre-push") ? "push" : command) {
            case "push" -> Bundle.HookGate_notPushed(where);
            case "MergeCommand" -> Bundle.HookGate_mergeWaits(where);
            case "RevertCommand" -> Bundle.HookGate_revertWaits(where);
            case "CommitCommand" -> Bundle.HookGate_notCommitted(where);
            case "RebaseCommand" -> Bundle.HookGate_rebaseWaits(where);
            default -> Bundle.HookGate_stopped(where);
        };
    }

    /** The outermost of the commands that make a commit: a rebase commits, and so does a merge. */
    private static String commandOnTheStack() {
        return STACK.walk(frames -> frames.map(StackWalker.StackFrame::getClassName)
                .filter(name -> name.startsWith("org.eclipse.jgit.api.") || name.startsWith("org.netbeans.libs.git.jgit.commands."))
                .map(name -> name.substring(name.lastIndexOf('.') + 1))
                .filter(List.of("CommitCommand", "MergeCommand", "RevertCommand", "CherryPickCommand", "RebaseCommand")::contains)
                .reduce((inner, outer) -> outer)).orElse("");
    }

    /**
     * JGit logs a post-commit hook that failed as an error, and the platform
     * shows an error with a trace in a window. One that was not said yes to
     * did not fail, and the person has been told.
     */
    private static void quiet() {
        Filter before = COMMITS.getFilter();
        if (!(before instanceof Unless)) {
            COMMITS.setFilter(new Unless(before));
        }
    }

    private record Unless(Filter before) implements Filter {

        @Override
        public boolean isLoggable(LogRecord entry) {
            return !(entry.getThrown() instanceof HookRefused) && (before == null || before.isLoggable(entry));
        }
    }

    // ---- which command, which repository -----------------------------

    /** The platform's names. {@code GitHooksPlatformTest} holds each. */
    static final String COMMAND = "org.netbeans.modules.git.client.GitProgressSupport";
    static final String COMMIT = "org.netbeans.modules.git.ui.commit.CommitAction$CommitProgressSupport";

    /** The command of the git window that this thread runs. */
    static Command ofThisThread() {
        try {
            Object task = value(Thread.currentThread(), "org.openide.util.RequestProcessor$Processor", "todo").orElse(null);
            return task == null ? Command.UNKNOWN : of(value(task, "org.openide.util.Task", "run").orElse(null));
        } catch (ReflectiveOperationException | RuntimeException ex) {
            LOG.log(Level.WARNING, "the git command of this thread could not be told", ex);
            return Command.UNKNOWN;
        }
    }

    /** What {@code running} is, when it is a command of the git window. */
    static Command of(Object running) throws ReflectiveOperationException {
        Class<?> type = running == null ? null : named(running.getClass(), COMMAND);
        if (type == null) {
            return Command.UNKNOWN;
        }
        Method repository = type.getDeclaredMethod("getRepositoryRoot");
        repository.setAccessible(true);
        return new Command(running, (File) repository.invoke(running), named(running.getClass(), COMMIT) != null);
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
