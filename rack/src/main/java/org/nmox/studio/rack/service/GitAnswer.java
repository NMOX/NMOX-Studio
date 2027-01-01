package org.nmox.studio.rack.service;

import java.io.File;
import java.lang.ref.WeakReference;
import java.util.List;
import java.util.Objects;
import java.util.stream.Stream;

/**
 * What the person said about one command of the git window: to its hooks
 * ({@link HookGate}), to its filters ({@link FilterGate}) and to the programs
 * of its remotes ({@link RemotePrograms}).
 *
 * <p><b>One command, one question.</b> A command begins when its task begins
 * to run and ends with it: one press in the git window. What was answered is
 * kept on the thread beside the command it was for, so no other command
 * finds it. A yes is good for the programs that were named, and one that
 * comes later and was not named is asked about. A No to hooks or filters is a
 * No to both for the rest of the command.
 *
 * <p>Where the command could not be told nothing is kept.
 */
final class GitAnswer {

    /** One command is one task on one thread. One for each repository it comes to: its own and the submodules. */
    private static final ThreadLocal<List<GitAnswer>> LAST = ThreadLocal.withInitial(List::of);

    /** Said yes to so far, where nothing was: covers no hook. */
    static final CommitHooks.Runs NO_HOOK = new CommitHooks.Runs(List.of(), null, true);

    /** The command is not kept alive for its answer. */
    private final WeakReference<Object> command;
    private final File repository;
    private boolean no;
    private CommitHooks.Runs atTheWindow = NO_HOOK;
    private CommitHooks.Runs hooks = NO_HOOK;
    private List<String> filters = List.of();
    private boolean remotesAsked;
    private boolean remotesYes;
    private boolean filterLeftOut;
    private String hookLeftOut;

    private GitAnswer(GitCommand command) {
        this.command = new WeakReference<>(command.itself());
        this.repository = command.repository();
    }

    /** What was said so far about {@code command}, here or at the commit window that started it. */
    static GitAnswer about(GitCommand command) {
        List<GitAnswer> last = command.itself() == null ? List.of()
                : LAST.get().stream().filter(answer -> answer.command.refersTo(command.itself())).toList();
        for (GitAnswer answer : last) {
            if (Objects.equals(answer.repository, command.repository())) {
                return answer;
            }
        }
        GitAnswer fresh = new GitAnswer(command);
        fresh.no = last.stream().anyMatch(GitAnswer::isNo); // a No is for the rest of the command, its submodules too
        CommitHooks.Runs said = command.fromCommitWindow() ? CommitHooks.yesOfTheWindow(command.repository()) : null;
        if (said != null) {
            fresh.atTheWindow = said;
            fresh.hooks = said;
        }
        if (command.itself() == null) {
            LAST.remove();
        } else {
            LAST.set(Stream.concat(last.stream(), Stream.of(fresh)).toList());
        }
        return fresh;
    }

    static void resetForTest() {
        LAST.remove();
    }

    /** Whether the person said no to the hooks or the filters of this command. */
    boolean isNo() {
        return no;
    }

    /** The hooks the person said yes to. A No that came after the commit window does not take back what was said there. */
    CommitHooks.Runs hooks() {
        return no ? atTheWindow : hooks;
    }

    /** The filters the person said yes to, as the settings hold them. */
    List<String> filters() {
        return no ? List.of() : filters;
    }

    /** What was said to a question that named these; the hooks are null where the question was not about any. */
    void said(boolean yes, CommitHooks.Runs shownHooks, List<String> shownFilters) {
        no = !yes;
        if (shownHooks != null) {
            hooks = shownHooks.known()
                    ? new CommitHooks.Runs(Stream.concat(hooks.files().stream(), shownHooks.files().stream()).toList(), null, true) : shownHooks;
        }
        filters = Stream.concat(filters.stream(), shownFilters.stream()).toList();
    }

    boolean remotesAsked() {
        return remotesAsked;
    }

    boolean remotesYes() {
        return remotesYes;
    }

    void saidToRemotes(boolean yes) {
        remotesAsked = true;
        remotesYes = yes;
    }

    /** A filter did not run. It is said once for a command. */
    void filterLeftOut() {
        if (!filterLeftOut) {
            filterLeftOut = true;
            say();
        }
    }

    /** {@code hook} did not run, and the command goes on without it. It is said once for a command. */
    void hookLeftOut(String hook) {
        if (!hook.equals(hookLeftOut)) {
            hookLeftOut = hook;
            say();
        }
    }

    /** All of it each time: the newest message takes the place of the last. */
    private void say() {
        if (!filterLeftOut) {
            SpokenRefusal.say(Bundle.HookGate_without(hookLeftOut));
        } else if (hookLeftOut == null) {
            SpokenRefusal.say(FilterGate.without(repository));
        } else {
            SpokenRefusal.say(FilterGate.without(repository) + " " + Bundle.HookGate_neither(hookLeftOut));
        }
    }
}
