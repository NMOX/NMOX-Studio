package org.nmox.studio.rack.service;

import java.io.File;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Predicate;
import org.nmox.studio.core.trust.TrustRule;

/**
 * A Keep Safe answer is remembered for the session, so that nothing but the
 * person's own press asks the same question again (3.17.0).
 *
 * <p>The trust question is asked wherever a process is about to start, and
 * not every start is a press. A TEMPO tick, a REFLEX firing on a save and a
 * device wired on another's DONE all arrive on the rack's router thread.
 * With no memory each of them raised the modal question again: one dialog
 * per tick, the ticks queued behind it, and the switch that would stop the
 * clock was behind the dialog. A chain of three devices asked three times
 * for one press.
 *
 * <p>So an answer of Keep Safe for a folder is kept until the session ends
 * or the folder is trusted through any door. While it is kept, a start that
 * is not a press is refused without a question, and the device says the
 * same refusal it says after the dialog. A press asks again: the person who
 * pressed is there to answer, and may have changed their mind.
 *
 * <p>The refused device still emits {@code fail} and {@code done}, as every
 * refusal in the rack does ({@code CommandDevice.refuseLaunch}: a QUORUM
 * wired on DONE waited forever on a silent one). What that reaches is
 * refused the same quiet way, so one press asks one question.
 *
 * <p>What is not a press is marked, not guessed: the rack delivers every
 * signal that travels a cable through {@link #asRelayed}, and a start
 * decided inside one is a relayed start. Everything else is a press: a
 * button on the event thread, or the lane a button moved its work to (the
 * git buttons decide off the event thread, because deciding reads the disk).
 */
public final class TrustAnswers {

    private static final Set<String> KEPT_SAFE = ConcurrentHashMap.newKeySet();
    /**
     * Folders whose trust was taken back this session (3.24.0). That is an
     * answer too, and it covers what lies in them: a cable or a clock that
     * was running when it was given does not ask the question again.
     */
    private static final Set<java.nio.file.Path> WITHDRAWN = ConcurrentHashMap.newKeySet();
    private static final ThreadLocal<Boolean> RELAYED = new ThreadLocal<>();

    static {
        // a grant through any door ends every remembered refusal it covers,
        // and one above or beside it costs at most one more question
        WorkspaceTrust.addGrantListener(granted -> {
            KEPT_SAFE.clear();
            WITHDRAWN.clear();
        });
    }

    private TrustAnswers() {
    }

    /**
     * Asks {@code question} about {@code folder}, unless the person already
     * answered Keep Safe for it this session and this is not their press.
     *
     * @param question the trust question; true is a yes
     * @return whether a process may start
     */
    public static boolean ask(File folder, Predicate<File> question) {
        if (folder == null) {
            return false;
        }
        if (isRelayed() && withdrawn(folder)) {
            return false;
        }
        return ask(folder.getAbsolutePath(), () -> question.test(folder));
    }

    /**
     * The same for what lies above a folder (3.23.0). The answer is kept
     * for what was shown, so a relayed start in another folder of the same
     * project is not asked again, and something new above is.
     */
    public static boolean askAbove(java.util.List<TrustRule.Above> above, java.util.function.BooleanSupplier question) {
        return ask("above\n" + above, question);
    }

    private static boolean ask(String key, java.util.function.BooleanSupplier question) {
        if (isRelayed() && KEPT_SAFE.contains(key)) {
            return false;
        }
        boolean yes = question.getAsBoolean();
        if (yes) {
            KEPT_SAFE.remove(key);
        } else {
            KEPT_SAFE.add(key);
        }
        return yes;
    }

    /** Whether the current thread is delivering a signal, and so is nobody's press. */
    public static boolean isRelayed() {
        return Boolean.TRUE.equals(RELAYED.get());
    }

    /** Runs a signal's delivery: whatever it starts was started by a cable, a clock or a saved file, not by a press. */
    public static void asRelayed(Runnable delivery) {
        Boolean before = RELAYED.get();
        RELAYED.set(Boolean.TRUE);
        try {
            delivery.run();
        } finally {
            if (before == null) {
                RELAYED.remove();
            } else {
                RELAYED.set(before);
            }
        }
    }

    /** Whether Keep Safe is remembered for {@code folder}. */
    public static boolean keptSafe(File folder) {
        return folder != null && (KEPT_SAFE.contains(folder.getAbsolutePath()) || withdrawn(folder));
    }

    /** The person took back their yes for {@code folders}. */
    static void withdrew(java.util.Collection<File> folders) {
        folders.forEach(f -> WITHDRAWN.add(TrustRule.written(f)));
    }

    private static boolean withdrawn(File folder) {
        if (WITHDRAWN.isEmpty()) {
            return false;
        }
        java.nio.file.Path written = TrustRule.written(folder);
        File real = TrustRule.real(folder);
        return WITHDRAWN.stream().anyMatch(w -> written.startsWith(w) || real != null && real.toPath().startsWith(w));
    }

    /** Test hook: a new session. */
    public static void forgetForTest() {
        WITHDRAWN.clear();
        KEPT_SAFE.clear();
    }
}
