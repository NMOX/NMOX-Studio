package org.nmox.studio.rack.service;

import java.io.File;
import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.BiPredicate;
import java.util.function.Function;
import java.util.logging.Level;
import java.util.logging.Logger;
import java.util.stream.Collectors;
import org.eclipse.jgit.lib.Config;
import org.eclipse.jgit.lib.Repository;
import org.eclipse.jgit.storage.file.FileRepositoryBuilder;
import org.nmox.studio.core.trust.TrustRule;
import org.openide.util.NbBundle.Messages;

/**
 * Asks about trust before a transfer to a repository on this computer starts
 * a program that the settings name: a fetch, a pull, a push and the list of a
 * remote's branches (ledger 166).
 *
 * <p>Git lets a repository's settings say which program answers for a remote
 * ({@code remote.<name>.uploadpack} and {@code .receivepack}). For a remote on
 * another computer the name is sent there. For one that is a path on this
 * computer JGit runs it here, in a shell. A clone brings no settings; an
 * archive unpacked with its {@code .git} folder does.
 *
 * <p>JGit asks for the settings while it makes such a transfer
 * ({@link #TRANSFER}), before it starts anything, and {@link HookGate} hears
 * of it there. Which remote the command goes to is not known at that place,
 * so what any remote of the repository names is asked about, and nobody is
 * asked where none names a program.
 */
@Messages({
    "# Stands in front of the question \"Do you trust the files in this folder?\". A remote is git's word. {0} - lines the program makes: a command each",
    "RemotePrograms_runs=The git command you started runs these programs. The settings of this repository name them for its remotes:<br><br>{0}<br><br>",
    "# Stands in the question RemotePrograms_once where the settings could not be read",
    "RemotePrograms_unknown=It could not be found out whether the settings of this repository name programs for its remotes. The git command you started runs those.<br><br>",
    "# {0} - RemotePrograms_runs or RemotePrograms_unknown, and the repository, a path",
    "RemotePrograms_once=<html><b>Run these programs this once?</b><br><br>{0}A yes is for this git command only. It does not trust the folder, nothing is<br>remembered, and the next command here asks again.</html>",
    "# Said when the person did not say yes",
    "RemotePrograms_stopped=The git command stopped before it reached the remote: a program that the settings of the repository name would have run, and there was no yes to it."
})
final class RemotePrograms {

    /** JGit's transfer between two repositories on this computer. {@code GitHooksPlatformTest} holds the name. */
    static final String TRANSFER = "org.eclipse.jgit.transport.TransportLocal";

    private static final Logger LOG = Logger.getLogger(RemotePrograms.class.getName());

    /** The settings, and the values that name no program: JGit does the work itself then ({@code TransportLocal}). */
    private static final Map<String, List<String>> SETTINGS = new TreeMap<>(Map.of(
            "uploadpack", List.of("git-upload-pack", "git upload-pack"),
            "receivepack", List.of("git-receive-pack", "git receive-pack")));

    /** How much of one command is shown. */
    private static final int LONGEST = 300;

    /**
     * What the settings name.
     *
     * @param commands as the settings hold them
     * @param known false when they could not be read
     */
    record Named(List<String> commands, boolean known) {

        static final Named UNKNOWN = new Named(List.of(), false);
    }

    /** What the person said, and about which command. */
    private record Answer(WeakReference<Object> command, boolean yes) {
    }

    private static final ThreadLocal<Answer> ANSWERED = new ThreadLocal<>();

    /** What the settings of a repository name. A test puts one of its own here. */
    static volatile Function<File, Named> look = RemotePrograms::read;

    /** The question for one command: the repository, or null, and all its words. A test answers here. */
    static volatile BiPredicate<File, String> once = RemotePrograms::askForThisCommand;

    private RemotePrograms() {
    }

    static void resetForTest() {
        look = RemotePrograms::read;
        once = RemotePrograms::askForThisCommand;
        ANSWERED.remove();
    }

    /** Returns when the transfer of {@code command} may go on, else throws {@link Refused}. */
    static void before(HookGate.Command command) {
        File repository = command.repository();
        if (repository == null) {
            if (!HookGate.onEventThread(() -> once.test(null, Bundle.RemotePrograms_once(Bundle.RemotePrograms_unknown())))) {
                throw new Refused();
            }
            return;
        }
        Answer answer = ANSWERED.get();
        if (answer == null || !answer.command().refersTo(command.itself())) {
            Named named = lookBriefly(repository);
            if (named.known() && named.commands().isEmpty()) {
                return;
            }
            answer = new Answer(new WeakReference<>(command.itself()), ask(repository, named));
            ANSWERED.set(answer);
        }
        if (!answer.yes()) {
            throw new Refused();
        }
    }

    private static boolean ask(File repository, Named named) {
        String first = named.commands().isEmpty() ? Bundle.RemotePrograms_unknown() : Bundle.RemotePrograms_runs(lines(named.commands()));
        String where = "<code>" + WorkspaceTrust.leftToRight(repository.getAbsolutePath()) + "</code><br><br>";
        return HookGate.ask(repository, first, () -> once.test(repository, Bundle.RemotePrograms_once(first + where)));
    }

    /** The commands, one to a line: text and never markup. */
    private static String lines(List<String> commands) {
        return commands.stream().map(command -> "<code>" + WorkspaceTrust.leftToRight(WorkspaceTrust.plainly(command, LONGEST)) + "</code>")
                .collect(Collectors.joining("<br>"));
    }

    private static boolean askForThisCommand(File repository, String words) {
        return WorkspaceTrust.askWith(repository, "Git", words, Bundle.CommitHooks_allowOnce());
    }

    /** How long the git thread waits for a look at the settings. */
    private static final long LOOK_MS = 10_000;

    /** The disk is read by a worker. One that does not answer in time is a reason to ask. */
    private static Named lookBriefly(File repository) {
        AtomicReference<Named> answer = new AtomicReference<>(Named.UNKNOWN);
        Function<File, Named> now = look;
        try {
            TrustRule.later(() -> answer.set(now.apply(repository))).waitFinished(LOOK_MS);
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
        }
        return answer.get();
    }

    /** Read as JGit reads them: with what they include, and for a linked worktree the main one's. */
    static Named read(File repository) {
        try (Repository opened = new FileRepositoryBuilder().setWorkTree(repository).build()) {
            Config settings = opened.getConfig();
            List<String> commands = new ArrayList<>();
            for (String remote : settings.getSubsections("remote")) {
                for (Map.Entry<String, List<String>> setting : SETTINGS.entrySet()) {
                    for (String command : settings.getStringList("remote", remote, setting.getKey())) {
                        if (command != null && !setting.getValue().contains(command) && !commands.contains(command)) {
                            commands.add(command);
                        }
                    }
                }
            }
            return new Named(List.copyOf(commands), true);
        } catch (java.io.IOException | RuntimeException | LinkageError ex) {
            LOG.log(Level.INFO, "which programs the settings of " + repository + " name could not be read", ex);
            return Named.UNKNOWN;
        }
    }

    /**
     * Stops the transfer. Of this kind because the git window makes "could
     * not be opened" of it and shows the message; an exception of another
     * kind becomes "an unexpected error" with a stack trace.
     */
    static final class Refused extends IllegalArgumentException {

        private static final long serialVersionUID = 1L;

        Refused() {
            super(HookRefused.inLines(Bundle.RemotePrograms_stopped()));
        }
    }
}
