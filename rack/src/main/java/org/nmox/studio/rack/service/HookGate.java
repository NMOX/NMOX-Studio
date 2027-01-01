package org.nmox.studio.rack.service;

import java.io.File;
import java.util.List;
import java.util.Map;
import java.util.function.BiPredicate;
import java.util.logging.Filter;
import java.util.logging.Level;
import java.util.logging.LogRecord;
import java.util.logging.Logger;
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
 * <p><b>Which repository.</b> {@link GitCommand} tells it from the thread.
 * Where it cannot be told, the question says so and is about that one hook.
 *
 * <p><b>One command, one question</b>, the filters' question among it
 * ({@link GitAnswer}, {@link FilterGate}); how it is asked is in
 * {@link GitQuestion}.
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
    "HookGate_without=The hook {0} did not run: there was no yes to it. Nothing else was left out.",
    "# Said after FilterGate_without. {0} - the name of a hook, as git spells it: post-commit",
    "HookGate_neither=The hook {0} did not run either."
})
final class HookGate {

    private static final Logger LOG = Logger.getLogger(HookGate.class.getName());

    /** JGit's class for each hook, and the hook's file. {@code GitHooksPlatformTest} holds the list whole. */
    static final Map<String, String> HOOKS = Map.of("PreCommitHook", "pre-commit", "CommitMsgHook", "commit-msg",
            "PostCommitHook", "post-commit", "PrePushHook", "pre-push");
    private static final String JGIT_HOOKS = "org.eclipse.jgit.hooks.";
    static final String POST_COMMIT = "post-commit";

    /** How many frames lie between the settings and the hook at the most: 13 were counted with JGit 7.6. */
    static final int DEEPEST = 40;

    /** Who logs that a post-commit hook failed, as an error with its trace. */
    private static final Logger COMMITS = Logger.getLogger("org.eclipse.jgit.api.CommitCommand");

    /** The question where the repository could not be told: the hook and all its words. A test answers here. */
    static volatile BiPredicate<String, String> somewhere = HookGate::askAboutOne;

    private HookGate() {
    }

    static void resetForTest() {
        somewhere = HookGate::askAboutOne;
        GitAnswer.resetForTest();
        GitCommand.resetForTest();
        GitQuestion.resetForTest();
        FilterPrograms.resetForTest();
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
        try {
            FilterRegistry.stand();
        } catch (ReflectiveOperationException | RuntimeException | LinkageError ex) {
            LOG.log(Level.WARNING, "the git window's commands run a repository's filter programs unasked: JGit could not be reached", ex);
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
            RemotePrograms.before(GitCommand.whose());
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

    /** A hook JGit has learnt since is a hook too, and is asked about by the name of its class. */
    private static String hookOf(String type) {
        String simple = type.substring(JGIT_HOOKS.length());
        return HOOKS.getOrDefault(simple, simple);
    }

    /** Returns when {@code hook} may run or there is none, else throws {@link HookRefused}. */
    static void before(String hook) {
        GitCommand command = GitCommand.whose();
        File repository = command.repository();
        if (repository == null) {
            if (!GitQuestion.onEventThread(() -> somewhere.test(hook, Bundle.HookGate_somewhere(hook)))) {
                if (hook.equals(POST_COMMIT)) {
                    SpokenRefusal.say(Bundle.HookGate_without(hook)); // as below
                }
                stop(hook, null);
            }
            return;
        }
        GitAnswer answer = GitAnswer.about(command);
        CommitHooks.Runs shown = answer.hooks();
        if (shown.covers(hook)) {
            return;
        }
        CommitHooks.Runs runs = CommitHooks.lookBriefly(repository, fromHereOn(hook), GitQuestion.LOOK_MS);
        List<File> others = runs.files().stream().filter(file -> !shown.covers(file.getName())).toList();
        if (runs.known() && others.isEmpty()) {
            return; // nothing would run that was not said yes to
        }
        // a rebase comes by once for each commit, and a No to its filters is a No here
        if (answer.isNo() || !ask(repository, others, answer)) {
            if (hook.equals(POST_COMMIT)) {
                answer.hookLeftOut(hook); // JGit goes on and shows nobody the exception
            }
            stop(hook, repository);
        }
    }

    /** The hooks that may still run once JGit has come to {@code hook}: what it has passed, it was told to leave out. */
    private static List<String> fromHereOn(String hook) {
        int at = CommitHooks.HOOKS.indexOf(hook);
        return at < 0 ? List.of(hook) : CommitHooks.HOOKS.subList(at, CommitHooks.HOOKS.size());
    }

    /** One question, and its answer is kept for the command. What goes on to write files after a commit names its filters too. */
    private static boolean ask(File repository, List<File> hooks, GitAnswer answer) {
        List<String> filters = List.of("RebaseCommand", "CherryPickCommand").contains(GitCommand.committing())
                ? FilterGate.toCome(repository, answer) : List.of();
        String runs = hooks.isEmpty() ? "" : Bundle.HookGate_runs(CommitHooks.named(hooks));
        boolean yes;
        if (filters.isEmpty()) {
            String words = Bundle.HookGate_once(runs.isEmpty() ? Bundle.HookGate_unknown() : runs,
                    WorkspaceTrust.leftToRight(repository.getAbsolutePath()));
            yes = GitQuestion.ask(repository, runs, () -> CommitHooks.once.test(repository, words));
        } else {
            yes = GitQuestion.ask(repository, (runs.isEmpty() ? Bundle.HookGate_unknown() : runs) + FilterGate.words(filters));
        }
        answer.said(yes, hooks.isEmpty() ? CommitHooks.Runs.UNKNOWN : new CommitHooks.Runs(hooks, null, true), filters);
        return yes;
    }

    private static boolean askAboutOne(String hook, String words) {
        return WorkspaceTrust.askWith(new File(hook), Bundle.CommitHooks_onceTitle(), words, Bundle.CommitHooks_allowOnce());
    }

    // ---- no yes ------------------------------------------------------

    private static void stop(String hook, File repository) {
        HookGate.<RuntimeException>sneak(new HookRefused(sentence(hook, repository, GitCommand.committing()), hook));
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
}
