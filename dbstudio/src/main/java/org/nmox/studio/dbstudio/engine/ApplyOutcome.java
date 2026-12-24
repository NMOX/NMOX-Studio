package org.nmox.studio.dbstudio.engine;

import java.util.Objects;

/**
 * What one Apply of an in-grid edit did to the database, in a state the
 * window can branch on and a sentence it can show as it is.
 *
 * <p>Before 3.14 Apply had two answers, "it failed" and "it worked", and
 * "it worked" meant only that the update count was not zero. A statement
 * that rewrote two rows was reported as applied (ledger 146). The states
 * here are the ones a person needs to tell apart after pressing Apply:
 * the rows are changed as shown; nothing is changed; nothing is changed
 * and the statements need writing again; rows are changed that could
 * not be changed back; or DB Studio cannot tell. The window gives each
 * its own title and its own advice ({@code ApplyReport}), and after the
 * last two the grid is out of date ({@link EditSession#stale()}).
 *
 * <p>A sixth came with the third review: nothing was run, because the
 * connection the grid was read on is no longer the backend's. And any of
 * the others can END that connection (Apply could not vouch for it, and
 * DB Studio closed it): {@link #sessionEnded}. Either way the grid takes
 * no more edits, since the next connection is another session.
 *
 * @param state        which of the seven it was
 * @param message      the sentence for the status line. When
 *                     {@link State#APPLIED} it is empty, except for the
 *                     one thing that can go wrong after a commit: the
 *                     connection would not go back into autocommit
 * @param sessionEnded true when the session the grid was read on is gone:
 *                     it was not there to apply on, or this Apply's
 *                     backend closed it afterwards
 */
public record ApplyOutcome(State state, String message, boolean sessionEnded) {

    /** The seven things an Apply can have done. */
    public enum State {
        /** Every statement changed exactly one row, and the transaction was committed. */
        APPLIED,
        /**
         * The table the grid shows is as it was: nothing was run, or what
         * ran was rolled back and nothing says the rollback fell short
         * for that table. One thing can ride with it, in the message's
         * own words: a MySQL or MariaDB trigger wrote to another table
         * that has no transactions, and that table may have kept the
         * write.
         */
        NOTHING_CHANGED,
        /**
         * Nothing was run, because the session no longer reads a backslash
         * the way the statements were written for. The statements have to
         * be built again, and shown again, before they run.
         */
        REWRITE_NEEDED,
        /**
         * Rows were changed and could not be changed back: the table's
         * engine has no transactions, so what ran before the refusal is
         * kept.
         */
        NOT_UNDONE,
        /**
         * DB Studio cannot tell what was changed: the rollback failed, or
         * the database ran more than the one UPDATE it was handed, or the
         * transaction Apply began was ended by something else before
         * Apply ended it. Never reported as "nothing was changed" (3.14,
         * measured: a {@code COMMIT} inside the text kept every change).
         */
        CANNOT_TELL,
        /**
         * Nothing was run: the grid was read on a connection that has
         * since been closed or changed, and a grid is applied on the
         * session that read it or not at all ({@link SessionIds}).
         */
        SESSION_GONE,
        /**
         * Nothing was run: the connection is the one the grid was read
         * on, and a console statement has run on it since that may have
         * changed what the grid's names mean ({@link LaterStatements}).
         * The session is not over: what was read after that statement is
         * edited on it.
         */
        LATER_STATEMENT
    }

    /** True when the table may no longer be what the grid shows. */
    public boolean tableMayHaveChanged() {
        return state == State.NOT_UNDONE || state == State.CANNOT_TELL;
    }

    public ApplyOutcome {
        Objects.requireNonNull(state, "state");
        message = message == null ? "" : message;
        sessionEnded = sessionEnded || state == State.SESSION_GONE;
    }

    /** An outcome that left the session it ran on as it was. */
    public ApplyOutcome(State state, String message) {
        this(state, message, false);
    }

    /** Nothing was run: the session the grid was read on is no longer there. */
    public static ApplyOutcome sessionGone(String message) {
        return new ApplyOutcome(State.SESSION_GONE, message, true);
    }

    /** The same outcome on a session that was then closed, with the sentence that says so. */
    public ApplyOutcome andSessionEnded(String said) {
        return new ApplyOutcome(state, message.isEmpty() ? said : message + " " + said, true);
    }

    /** True only when the edits are in the database, committed. */
    public boolean applied() {
        return state == State.APPLIED;
    }

    /** A refusal that left the database as it was. */
    public static ApplyOutcome nothingChanged(String message) {
        return new ApplyOutcome(State.NOTHING_CHANGED, message);
    }
}
