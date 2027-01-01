package org.nmox.studio.rack.service;

import java.awt.EventQueue;
import java.io.File;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.BiPredicate;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;
import java.util.logging.Logger;
import java.util.stream.Collectors;
import org.nmox.studio.core.trust.TrustRule;

/**
 * The question that a git command waits for on its own thread: about hooks
 * ({@link HookGate}), filters ({@link FilterGate}) and the programs of a
 * remote ({@link RemotePrograms}).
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
 */
final class GitQuestion {

    private static final Logger LOG = Logger.getLogger(GitQuestion.class.getName());

    /** The question for one command: the repository, or null, and all its words. A test answers here. */
    static volatile BiPredicate<File, String> once = GitQuestion::askForThisCommand;

    /** How long the event thread may give no sign of life before the question counts as not answered. A test shortens it. */
    static volatile long STUCK_MS = 30_000;

    /** How long the git thread waits for a look at the disk. */
    static final long LOOK_MS = 10_000;

    /** How much of one command is shown. */
    private static final int LONGEST = 300;

    private GitQuestion() {
    }

    static void resetForTest() {
        once = GitQuestion::askForThisCommand;
        STUCK_MS = 30_000;
    }

    private static boolean askForThisCommand(File repository, String words) {
        return WorkspaceTrust.askWith(repository, "Git", words, Bundle.CommitHooks_allowOnce());
    }

    /**
     * Whether the programs that {@code first} names may run.
     *
     * @param repository whose they are, or null when it could not be told
     */
    static boolean ask(File repository, String first) {
        if (repository == null) {
            return onEventThread(() -> once.test(null, Bundle.RemotePrograms_once(first)));
        }
        String where = "<code>" + WorkspaceTrust.leftToRight(repository.getAbsolutePath()) + "</code><br><br>";
        return ask(repository, first, () -> once.test(repository, Bundle.RemotePrograms_once(first + where)));
    }

    /**
     * Workspace Trust's answer, and the person's where it leaves it to them.
     *
     * @param first why it is asked now, in front of the question about the folder
     * @param forThisCommand the question where no yes to the folder can be stored or known
     */
    static boolean ask(File repository, String first, BooleanSupplier forThisCommand) {
        TrustRule.Start start = WorkspaceTrust.startHere(repository, true);
        // each yes is followed by another look, as in WorkspaceTrust: the folder, then the repository it is part of
        for (int asked = 0; asked < 5 && start.answer() == TrustRule.StartAnswer.ASK; asked++) {
            File folder = start.folder();
            if (!onEventThread(() -> CommitHooks.question.test(folder, first))) {
                return false;
            }
            start = WorkspaceTrust.startHereAssuming(repository, true, folder);
        }
        return start.starts() || onEventThread(forThisCommand);
    }

    /** Commands as the settings hold them, one to a line: text and never markup. */
    static String lines(List<String> commands) {
        return commands.stream().map(command -> "<code>" + WorkspaceTrust.leftToRight(WorkspaceTrust.plainly(command, LONGEST)) + "</code>")
                .collect(Collectors.joining("<br>"));
    }

    /** The disk is read by a worker. {@code unknown} when it does not answer in time, which is a reason to ask. */
    static <T> T briefly(Supplier<T> look, T unknown) {
        AtomicReference<T> answer = new AtomicReference<>(unknown);
        try {
            TrustRule.later(() -> answer.set(look.get())).waitFinished(LOOK_MS);
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
        }
        return answer.get();
    }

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
                    LOG.warning("the event thread did not answer, so the question about a program of git's was not asked to its end");
                    break;
                }
            }
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt(); // the person cancelled the command
        }
        taken.set(true); // whoever has not been asked by now is not asked any more
        return over.getCount() == 0 && yes.get();
    }
}
