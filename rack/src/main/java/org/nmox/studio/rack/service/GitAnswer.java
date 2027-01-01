package org.nmox.studio.rack.service;

import java.io.File;
import java.lang.ref.WeakReference;
import java.util.List;
import java.util.Objects;
import java.util.function.Supplier;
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

    /** One command is one task on one thread. */
    private static final ThreadLocal<GitAnswer> LAST = new ThreadLocal<>();

    /** Said yes to so far, where nothing was: covers no hook. */
    static final CommitHooks.Runs NO_HOOK = new CommitHooks.Runs(List.of(), null, true);

    /** The command is not kept alive for its answer. */
    private final WeakReference<Object> command;
    private final File repository;
    private boolean no;
    private CommitHooks.Runs hooks = NO_HOOK;
    private List<String> filters = List.of();
    private List<String> own;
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
        GitAnswer last = LAST.get();
        if (last != null && command.itself() != null && last.command.refersTo(command.itself())
                && Objects.equals(last.repository, command.repository())) {
            return last;
        }
        GitAnswer fresh = new GitAnswer(command);
        CommitHooks.Runs said = command.fromCommitWindow() ? CommitHooks.yesOfTheWindow(command.repository()) : null;
        if (said != null) {
            fresh.hooks = said;
        }
        if (command.itself() == null) {
            LAST.remove();
        } else {
            LAST.set(fresh);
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

    /** The hooks the person said yes to. */
    CommitHooks.Runs hooks() {
        return no ? NO_HOOK : hooks;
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

    /** The person's own filters, read once for a command. */
    List<String> own(Supplier<List<String>> read) {
        if (own == null) {
            own = read.get();
        }
        return own;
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
