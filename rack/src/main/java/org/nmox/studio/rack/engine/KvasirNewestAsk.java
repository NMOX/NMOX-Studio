package org.nmox.studio.rack.engine;

import java.util.concurrent.atomic.AtomicReference;

/**
 * One ask at a time for a face that has no window to close: beginning a
 * new ask stops the one that is still out, and only the newest may show
 * its result.
 *
 * <p>Complete with KVASIR is a keystroke and a line in the status bar.
 * Its sends ride one worker thread, and a model of the user's own may
 * take up to {@link KvasirLocal#TIMEOUT_SECONDS} seconds: a second press
 * used to wait behind the first for all of it, and then the first, which
 * nobody was waiting for any more, armed its suggestion. Now the second
 * press ends the first send (the client closes the connection) and the
 * first's result is dropped.
 *
 * <p>Thread-safe. {@link #begin} is called where the gesture happens,
 * before the send is queued, so a press is heard at once.
 */
public final class KvasirNewestAsk {

    private final AtomicReference<KvasirClient> newest = new AtomicReference<>();

    /** Makes {@code next} the ask in force and stops the one before it, if it is still out. */
    public KvasirClient begin(KvasirClient next) {
        KvasirClient before = newest.getAndSet(next);
        if (before != null) {
            before.stop();
        }
        return next;
    }

    /** Whether {@code client} is still the ask in force: only then is its result shown. */
    public boolean isNewest(KvasirClient client) {
        return newest.get() == client;
    }

    /** {@code client}'s ask is over; a later {@link #begin} has nothing of it to stop. */
    public void end(KvasirClient client) {
        newest.compareAndSet(client, null);
    }
}
