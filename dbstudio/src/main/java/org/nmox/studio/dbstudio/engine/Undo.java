package org.nmox.studio.dbstudio.engine;

import java.util.Objects;

/**
 * What Apply can promise about undoing a refused edit of one table,
 * asked when the grid is armed so that the preview says it before Apply
 * is pressed.
 *
 * <p>Three answers, and the third is not the first. Until the third
 * review of 3.14 a MySQL or MariaDB table whose storage engine could
 * not be read was treated as one that has transactions: an account
 * holding column privileges only is refused {@code SHOW CREATE TABLE},
 * the table was MyISAM, statement 1 of 2 was kept, statement 2 was
 * refused, and Apply said "Nothing was changed: the transaction was
 * rolled back" (measured on MariaDB 11.8 and MySQL 8.4).
 *
 * @param promise which of the three
 * @param engine  the storage engine's name as the server gave it;
 *                empty when there is none to give
 */
public record Undo(Promise promise, String engine) {

    /** What a rollback does for the table. */
    public enum Promise {
        /** A refused Apply leaves the table as it was. */
        WHOLE,
        /** The engine has no transactions: each statement is kept as soon as it runs. */
        NONE,
        /** The engine could not be read, or is not one known to have transactions. */
        UNKNOWN
    }

    /** Everything is undone: every engine but MySQL's and MariaDB's, and their InnoDB. */
    public static final Undo WHOLE = new Undo(Promise.WHOLE, "");

    public Undo {
        Objects.requireNonNull(promise, "promise");
        engine = engine == null ? "" : engine;
    }

    static Undo of(JdbcCore.TableEngine read) {
        if (read == null || read.transactional().yes()) {
            return WHOLE;
        }
        return new Undo(read.transactional().no() ? Promise.NONE : Promise.UNKNOWN, read.name());
    }
}
