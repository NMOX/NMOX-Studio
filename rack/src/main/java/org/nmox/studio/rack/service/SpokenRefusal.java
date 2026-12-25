package org.nmox.studio.rack.service;

import org.nmox.studio.core.util.PlainStatus;
import org.openide.awt.StatusDisplayer;

/**
 * A refusal said on the status line where a faceplate cannot say it, so
 * that it is seen (3.17.0).
 *
 * <p>A plain {@code setStatusText} is outranked by any message set with an
 * importance above zero, and the sentence a folder's rack arrives with
 * ("this folder is not trusted yet…") is one of those and stays fifteen
 * seconds. Found by a test that failed only when it ran within fifteen
 * seconds of another: a person who opened an untrusted folder, pressed RUN
 * SEQUENCE and answered Keep Safe would have been shown the arrival
 * sentence still, and nothing about what they had just refused. A refusal
 * is therefore said at the same importance: the newest message of an
 * importance replaces the one before it, and this one is the newest.
 *
 * <p>The numbers are {@code RackService}'s for its own lingering sentence,
 * and for its reasons: above zero so the message does not delete itself
 * after five seconds, far under the platform's own family so an editor
 * annotation still wins the strip, and bounded because while it stays it
 * hides ordinary status text.
 */
public final class SpokenRefusal {

    static final int IMPORTANCE = 100;
    static final int LINGER_MS = 15_000;

    /** Held so the message is not collected, and so removed, before its time: the displayer holds it weakly. */
    private static volatile StatusDisplayer.Message shown;

    /** The status line. A test puts one of its own here: the real one is one line for the whole JVM. */
    static volatile java.util.function.Supplier<StatusDisplayer> line = StatusDisplayer::getDefault;

    private SpokenRefusal() {
    }

    /**
     * Holds the sentence now lingering and takes the one before it off the
     * strip, whichever of the two places said it.
     *
     * <p>The platform means to replace a message of the same importance,
     * and compares only with the first in its list, over and over. With
     * anything else in front (a find, an editor annotation, or a message
     * already collected and not yet removed) the newer sentence goes to
     * the END, behind the older one, and is not seen until that one's
     * fifteen seconds are over: "you chose Keep Safe" stayed over "this
     * folder is trusted now" (read from the platform's bytecode after a
     * test failed on two CI machines and on no other, 3.17.0).
     */
    static void hold(StatusDisplayer.Message message) {
        StatusDisplayer.Message before;
        synchronized (SpokenRefusal.class) {
            before = shown;
            shown = message;
        }
        if (before != null) {
            before.clear(0);
        }
    }

    /**
     * Hears every refusal as it is said. Production has none. A test sets
     * one, because the status line is one line for the whole JVM: a test
     * that read it back was reading whatever any other test had said last,
     * and failed four whole-suite runs in six under load (3.17.0).
     */
    static volatile java.util.function.Consumer<String> heard = text -> {
    };

    /** Puts the listener back to production: nobody. */
    static void resetHeard() {
        heard = text -> {
        };
    }

    /** What has been said since the last press: see {@link #refused}. */
    private static final java.util.Set<String> SAID = java.util.concurrent.ConcurrentHashMap.newKeySet();

    /**
     * Says why a device started nothing. A press is always answered. What
     * a cable, a clock or a saved file started is answered once for each
     * thing there is to say, until the next press: a TEMPO wired to a
     * device that may not start would otherwise hold the status line for as
     * long as it ticks, and RUN SEQUENCE over six devices in a folder that
     * is no project would say one sentence six times.
     *
     * @param relayed whether the start was nobody's own press ({@link TrustAnswers#isRelayed})
     */
    public static void refused(String text, boolean relayed) {
        if (!relayed) {
            pressed();
        }
        if (SAID.add(text) || !relayed) {
            say(text);
        }
    }

    /** A person pressed: what was said before is said again if it is so again. */
    public static void pressed() {
        SAID.clear();
    }

    /** Says {@code text} on the status line as plain characters. Any thread. */
    public static void say(String text) {
        heard.accept(text);
        try {
            StatusDisplayer.Message message = line.get().setStatusText(PlainStatus.text(text), IMPORTANCE);
            message.clear(LINGER_MS);
            hold(message);
        } catch (RuntimeException | LinkageError ignored) {
            // no status line (a stripped platform): the caller's own refusal still stands
        }
    }
}
