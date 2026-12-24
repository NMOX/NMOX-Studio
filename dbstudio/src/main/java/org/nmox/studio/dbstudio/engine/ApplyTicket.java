package org.nmox.studio.dbstudio.engine;

import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

/**
 * One Apply, from the moment its Cancel button is enabled until it
 * reports: the Cancel that was asked for it, and the report that ends it.
 * Since the sixth review a console run has one too, for the first of the
 * two reasons below (an UPDATE ran after a Cancel pressed while Run was
 * still connecting), and so has everything else the window's Cancel can
 * end: a connect, a listing, a Test.
 *
 * <p>Before this, Cancel was a flag on the backend's cancel hook, and
 * Apply cleared that flag as it began, so that a Cancel pressed for an
 * earlier run would not stop this one. Measured in the second review of
 * 3.14, two ways that lost a Cancel that WAS for this Apply:
 * <ul>
 *   <li>pressed after the button was enabled and before the worker
 *       reached the driver (the connection was still being opened, or
 *       the backend's monitor was held), it was cleared with the stale
 *       ones, and Apply committed after the status line had said
 *       "Cancel requested";</li>
 *   <li>after a re-aim or a closed window had emptied the window's map
 *       of backends, Cancel found no backend to tell, and the Apply
 *       committed when its lock wait ended.</li>
 * </ul>
 * A ticket belongs to one Apply and to nothing else, so its Cancel needs
 * no clearing and cannot be lost: it is asked before every statement and
 * before the commit ({@link JdbcApply}). The backend's own hook still
 * interrupts the statement in flight.
 *
 * <p>Thread-safe: the window cancels on the EDT, the worker reads and
 * reports off it.
 */
public final class ApplyTicket {

    /** How long a backend that is leaving waits for its Apply to report before it is closed. */
    public static final long REPORT_WAIT_SECONDS = 10;

    private final String specId;
    private final CountDownLatch reported = new CountDownLatch(1);
    private volatile boolean cancelled;
    private volatile DbBackend backend;

    /** @param specId the connection this Apply runs on */
    public ApplyTicket(String specId) {
        this.specId = specId;
    }

    /** The id of the connection this Apply runs on. */
    public String specId() {
        return specId;
    }

    /** Asks for this Apply to stop; kept until it reports. */
    public void cancel() {
        cancelled = true;
    }

    /**
     * {@link #cancel()}, and the backend told, off the EDT. Whoever works
     * under this ticket names the backend first ({@link #runningOn}) and
     * asks {@link #cancelled()} after: then either it is found here, or
     * the Cancel is found there.
     */
    public void stop() {
        cancel();
        DbBackend on = backend;
        if (on != null) {
            on.cancel();
        }
    }

    /** Whether Cancel was asked for this Apply, at any moment since it was made. */
    public boolean cancelled() {
        return cancelled;
    }

    /** The worker's: the backend the Apply is about to run on. */
    public void runningOn(DbBackend running) {
        this.backend = running;
    }

    /** The worker's: the Apply has an outcome. */
    public void reported() {
        reported.countDown();
    }

    /** True once the Apply has an outcome. */
    public boolean hasReported() {
        return reported.getCount() == 0;
    }

    /**
     * Closes backends that are leaving the window, off the EDT. When an
     * Apply is still running on one of them it is cancelled first: the
     * ticket's Cancel stops the statements not yet sent, the backend's
     * own cancel interrupts the one in flight, and its report is waited
     * for, for at most {@code wait}, before anything is closed. A backend
     * closed under a running Apply used to wait for it on the monitor
     * instead, and the Apply then committed.
     *
     * @param running the Apply running on a connection that is leaving
     *                ({@link #runsOn}), or null when there is none
     * @param doomed  the backends to close
     */
    public static void retire(ApplyTicket running, List<DbBackend> doomed, long wait, TimeUnit unit) {
        if (running != null && !running.hasReported()) {
            running.stop();
            // and whatever it is waiting behind: until that ends there is no report
            doomed.stream().filter(leaving -> leaving != running.backend).forEach(DbBackend::cancel);
            try {
                if (!running.reported.await(wait, unit)) {
                    // close() below still waits for the backend's monitor; the
                    // Apply was told to stop before it could be reached
                    java.util.logging.Logger.getLogger(ApplyTicket.class.getName())
                            .fine("an Apply did not report in time before its connection was closed");
                }
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        }
        doomed.forEach(DbBackend::close);
    }

    /**
     * The window's question on the EDT, when connections leave: this
     * ticket when its Apply runs on one of them, else null. Null-safe so
     * the caller needs no branch for "no Apply is running".
     *
     * @param specId the one connection leaving, or null when all are
     */
    public static ApplyTicket runsOn(ApplyTicket running, String specId) {
        if (running == null || running.hasReported()) {
            return null;
        }
        return specId == null || specId.equals(running.specId) ? running : null;
    }
}
