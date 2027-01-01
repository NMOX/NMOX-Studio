package org.nmox.studio.rack.service;

import java.io.File;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.logging.Level;
import java.util.logging.Logger;
import org.eclipse.jgit.attributes.FilterCommand;
import org.eclipse.jgit.lib.Repository;
import org.openide.util.NbBundle.Messages;

/**
 * Asks about trust before a command of the platform's git window starts a
 * filter program (ledgers 187 and 188): switching a branch, a merge, a
 * rebase, a stash, an annotation and whatever else writes or compares files.
 * The person's own filters are asked about too ({@link FilterPrograms}).
 *
 * <p><b>One place.</b> JGit starts a filter at three places, and at each it
 * first asks its registry whether the program is one of its own.
 * {@link FilterRegistry} stands there and asks {@link #mayRun}.
 *
 * <p><b>No yes, and the file passes as it is</b>, as git itself lets it pass
 * when a filter fails. The command is not stopped, because JGit is in the
 * middle of writing files by then. Measured with 7.6.0: a branch switch and a
 * rebase that are stopped there leave half of the files of one commit and
 * half of the other, and a merge leaves a repository that says "merging" with
 * nothing merged, where the next commit would drop the other side's work.
 * Passed as they are, the same commands either end, or find that a file
 * differs and refuse before they have written anything. That holds for a
 * filter the settings call {@code required} as well. The price is said
 * ({@link #without}): the file on the disk is the repository's own form of
 * it.
 *
 * <p><b>But a stash stops.</b> It would keep the file as it lay on the disk,
 * and a later apply with a yes would send that through the filter a second
 * time. JGit reads every file into the stash before it changes one, so
 * nothing has happened by then.
 *
 * <p><b>Nobody is asked where nobody pressed anything.</b> The platform calls
 * JGit by itself too, when a file is deleted, renamed or made, on threads
 * that are no command's. JGit compares files there whose entry in the index
 * says nothing of their length. What is trusted runs, and the rest does not.
 *
 * <p><b>One question for the command</b> ({@link GitAnswer}). It names every
 * filter the settings hold and the hooks that will run later in the same
 * command, where they are known.
 */
@Messages({
    "# Stands in front of the question \"Do you trust the files in this folder?\". A filter is git's word. {0} - lines the program makes: a command each",
    "FilterGate_runs=The git command you started can run these programs. Git settings, yours or those of this repository, name them as filters for its files:<br><br>{0}<br><br>",
    "# Said when the person did not say yes. {0} - the repository, a path",
    "FilterGate_without=The filter programs of {0} did not run: there was no yes to them. Files went through unchanged, so git may take some for changed.",
    "# Said when the person did not say yes. {0} - the repository, a path",
    "FilterGate_notStashed=Nothing was stashed in {0}: its filter programs would have run, and there was no yes to them. Your files are as they were.",
    "# Said when the person did not say yes",
    "FilterGate_withoutSomewhere=A git filter program did not run: there was no yes to it. The file went through unchanged, so git may take it for changed."
})
final class FilterGate {

    private static final Logger LOG = Logger.getLogger(FilterGate.class.getName());

    /** How many filters one question names. One that is not named is asked about when it comes. */
    static final int MOST = 10;

    private FilterGate() {
    }

    /**
     * Whether JGit may start {@code line}, a command as it would go to the
     * shell. Where its repository is not known here the answer is no, and
     * JGit comes to {@link #filter} with the repository.
     */
    static boolean mayRun(String line) {
        try {
            GitCommand command = GitCommand.whose();
            return command.repository() != null && !line.isBlank() && decide(command, line);
        } catch (RuntimeException | LinkageError ex) {
            LOG.log(Level.WARNING, "it could not be asked about a git filter, so it does not run", ex);
            return false;
        }
    }

    /** What JGit runs in place of {@code line}, after {@link #mayRun} said no. */
    static FilterCommand filter(String line, Repository repository, InputStream in, OutputStream out) {
        return mayRunIn(repository, line) ? FilterPasses.through(repository, line, in, out) : FilterPasses.unchanged(in, out);
    }

    private static boolean mayRunIn(Repository repository, String line) {
        try {
            GitCommand command = GitCommand.whose();
            if (command.repository() != null || line.isBlank()) {
                return false; // that one was asked about
            }
            File folder = repository == null || repository.isBare() ? null : repository.getWorkTree();
            if (command.itself() != null && folder != null) {
                return decide(new GitCommand(command.itself(), folder, false), line);
            }
            if (folder != null && WorkspaceTrust.startHere(folder, true).starts()) {
                return true;
            }
            SpokenRefusal.refused(without(folder), true); // once, not for each file
            return false;
        } catch (RuntimeException | LinkageError ex) {
            LOG.log(Level.WARNING, "it could not be told whether a git filter may run, so it does not", ex);
            return false;
        }
    }

    private static boolean decide(GitCommand command, String line) {
        GitAnswer answer = GitAnswer.about(command);
        if (FilterPrograms.make(answer.filters(), line) || !answer.isNo() && ask(command.repository(), answer, line)) {
            return true;
        }
        if (GitCommand.fillsAStash()) {
            HookRefused.refuse(Bundle.FilterGate_notStashed(WorkspaceTrust.plainly(command.repository().getAbsolutePath(), 160)), "filter");
        }
        answer.filterLeftOut();
        return false;
    }

    private static boolean ask(File repository, GitAnswer answer, String line) {
        FilterPrograms.Named named = look(repository);
        List<String> filters = toShow(named, answer, line);
        List<File> hooks = hooksToCome(repository, named.merging());
        boolean yes = GitQuestion.ask(repository, words(filters) + (hooks.isEmpty() ? "" : Bundle.HookGate_runs(CommitHooks.named(hooks))));
        answer.said(yes, hooks.isEmpty() ? null : new CommitHooks.Runs(hooks, null, true), filters);
        return yes;
    }

    private static FilterPrograms.Named look(File repository) {
        var now = FilterPrograms.look;
        return GitQuestion.briefly(() -> now.apply(repository), FilterPrograms.Named.UNKNOWN);
    }

    /** What stands in front of the question about {@code filters}. */
    static String words(List<String> filters) {
        return Bundle.FilterGate_runs(GitQuestion.lines(filters));
    }

    /** The filters of {@code repository} that a command may come to and that were not said yes to. */
    static List<String> toCome(File repository, GitAnswer answer) {
        return toShow(look(repository), answer, null);
    }

    /**
     * What a question names: what makes {@code line} first, the line itself
     * where the settings do not say, then the others that were not said yes
     * to.
     */
    private static List<String> toShow(FilterPrograms.Named named, GitAnswer answer, String line) {
        List<String> show = new ArrayList<>();
        if (line != null) {
            show.add(named.commands().stream().filter(command -> FilterPrograms.makes(command, line)).findFirst().orElse(line));
        }
        named.commands().stream()
                .filter(command -> !show.contains(command) && !answer.filters().contains(command))
                .limit(MOST - (long) show.size()).toList().forEach(show::add);
        return List.copyOf(show);
    }

    /**
     * The hook files this command will run once the files are written. A
     * merge that only moves the branch forward makes no commit and runs none.
     */
    private static List<File> hooksToCome(File repository, boolean merging) {
        List<String> hooks = switch (GitCommand.committing()) {
            case "MergeCommand" -> merging ? CommitHooks.HOOKS : List.of();
            case "RevertCommand" -> CommitHooks.HOOKS;
            case "CherryPickCommand", "RebaseCommand" -> List.of(HookGate.POST_COMMIT);
            default -> List.of();
        };
        return hooks.isEmpty() ? List.of() : CommitHooks.lookBriefly(repository, hooks, GitQuestion.LOOK_MS).files();
    }

    /** What is left behind without them, in words. */
    static String without(File repository) {
        return repository == null ? Bundle.FilterGate_withoutSomewhere()
                : Bundle.FilterGate_without(WorkspaceTrust.plainly(repository.getAbsolutePath(), 160));
    }
}
