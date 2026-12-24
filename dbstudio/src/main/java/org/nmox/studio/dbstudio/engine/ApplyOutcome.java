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
 * and the statements need writing again; or something may be changed
 * that should not be.
 *
 * @param state   which of the four it was
 * @param message the sentence for the status line. When
 *                {@link State#APPLIED} it is empty, except for the one
 *                thing that can go wrong after a commit: the connection
 *                would not go back into autocommit
 */
public record ApplyOutcome(State state, String message) {

    /** The four things an Apply can have done. */
    public enum State {
        /** Every statement changed exactly one row, and the transaction was committed. */
        APPLIED,
        /**
         * The database is as it was: nothing was run, or what ran was
         * rolled back and nothing says the rollback fell short.
         */
        NOTHING_CHANGED,
        /**
         * Nothing was run, because the session no longer reads a backslash
         * the way the statements were written for. The statements have to
         * be built again, and shown again, before they run.
         */
        REWRITE_NEEDED,
        /**
         * Rows were changed, or may have been, and could not be changed
         * back: the table's engine has no transactions, or the rollback
         * itself failed. The message says which.
         */
        NOT_UNDONE
    }

    public ApplyOutcome {
        Objects.requireNonNull(state, "state");
        message = message == null ? "" : message;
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
