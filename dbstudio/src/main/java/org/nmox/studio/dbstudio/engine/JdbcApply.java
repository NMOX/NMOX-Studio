package org.nmox.studio.dbstudio.engine;

import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.logging.Level;
import java.util.logging.Logger;
import org.nmox.studio.dbstudio.model.DbEngine;
import org.nmox.studio.dbstudio.model.TableInfo;
import org.openide.util.NbBundle.Messages;

/**
 * Apply's promise for an in-grid edit on a JDBC connection: every
 * statement changes exactly one row, or nothing is changed.
 *
 * <p><b>Why.</b> Twice in one week a measured defect made one edited cell
 * rewrite rows the user was not looking at: a typed value that closed its
 * own quote under {@code standard_conforming_strings=off} (3.13.3), and a
 * table chosen by name in the wrong schema (3.13.4). Each rewrote two or
 * more rows and Apply called it done, because it read an update count of
 * 0 as failure and any other count as success. This class is the rule
 * that would have refused every one of them, and the next cause nobody
 * has thought of (ledger 146).
 *
 * <p><b>How.</b> The statements run inside one transaction that belongs
 * to Apply. Each must come back as one UPDATE with a count of exactly 1.
 * If all do, the transaction is committed. Otherwise it is rolled back,
 * all of it, and the refusal says which statement, how many rows it would
 * have changed, and that nothing was changed. The session is left as it
 * was found.
 *
 * <p><b>Whose transaction.</b> Apply never ends a transaction it did not
 * start. A session already inside one (autocommit off, or a
 * {@code BEGIN} typed into the console, which the driver or the server
 * reveals) is refused before anything runs. The connection is DB
 * Studio's own for a workspace connection ({@link DbClient} opens it and
 * nothing else in the IDE holds it). A Services connection is shared with
 * the whole IDE, and gets the same rule by the same means the platform's
 * own data grid uses on it: read from its bytecode for this change,
 * {@code SQLStatementExecutor.run} in {@code db.dataview} turns autocommit
 * off, runs its row update, rolls back when the count is not 1, and puts
 * autocommit back. So this is how that connection is already written to.
 *
 * <p><b>What is not pretended.</b>
 * <ul>
 *   <li>A connection that will not leave autocommit gets no statement.</li>
 *   <li>A MySQL or MariaDB table whose engine has no transactions (MyISAM,
 *       MEMORY, Aria) is still edited, as it always was, but a refused
 *       statement there is reported as what it is: rows changed, not
 *       undone.</li>
 *   <li>When the rollback itself fails, the message says DB Studio cannot
 *       tell whether anything was changed. Autocommit is NOT turned back
 *       on then: JDBC commits a pending transaction when it is, and that
 *       would keep the very rows the rollback was for. The backend that
 *       owns the connection closes it instead ({@link Ran#connectionSuspect}).</li>
 * </ul>
 *
 * <p><b>The backslash mode.</b> The edit gate reads a MySQL or MariaDB
 * session's {@code sql_mode} when it arms the grid, and Apply runs later.
 * A statement written for the default mode and run under
 * {@code NO_BACKSLASH_ESCAPES} stores every backslash twice. So when the
 * statements were written for the default mode and hold a backslash, the
 * mode is read again inside the transaction, and a session that no longer
 * escapes gets nothing run: {@link ApplyOutcome.State#REWRITE_NEEDED},
 * which {@link EditSession#applyTo} turns into statements written the
 * other way. The user sees those in the next preview before they run;
 * the statement shown is always the statement run.
 */
@Messages({
    // 3.14: what Apply says when it does not go through. Each is a whole
    // sentence that reads after "Apply stopped: ", and the two halves of a
    // refusal (what was wrong, what state the database is in) are separate
    // sentences so that no language has to splice a clause.
    "JdbcApply_inTransaction=This session is already inside a transaction, or has autocommit off. Apply commits its own change or rolls it back, and will do neither to work it did not start. Nothing was run. Commit or roll back in the console, then press Apply again.",
    "JdbcApply_noTransaction=This connection would not start a transaction ({0}), so a wrong statement could not be undone. Nothing was run.",
    "JdbcApply_modeChanged=The session's sql_mode changed after this grid was loaded, and the statements were written for the old one. Nothing was run. Press Apply again to see them rewritten for the session as it is now.",
    "JdbcApply_manyRows=Statement {0,number,0} of {1,number,0} would have changed {2,number,0} rows. An edit may change exactly one.",
    "JdbcApply_zeroRows=Statement {0,number,0} of {1,number,0} matched 0 rows: the row may have changed since the grid loaded. Re-run the query and try again.",
    // the four that carry the driver's own words close after them, so the
    // sentence joined on behind does not read as more of what the driver said
    "JdbcApply_failed=Statement {0,number,0} of {1,number,0} failed ({2}).",
    "JdbcApply_notOneUpdate=Statement {0,number,0} of {1,number,0} is not one UPDATE: it reads as more than one statement, or the database answered it with rows.",
    "JdbcApply_commitFailed=The commit failed ({0}).",
    "JdbcApply_rolledBack=Nothing was changed: the transaction was rolled back.",
    "JdbcApply_notUndone=What had already run could not be undone: {0} is stored by the {1} engine, which has no transactions. Re-run the query to see the table as it is.",
    "JdbcApply_rollbackFailed=The rollback failed ({0}).",
    "JdbcApply_cannotTell=DB Studio cannot tell whether anything was changed. Re-run the query to see the table as it is.",
    "JdbcApply_notRestored=The connection could not be put back into autocommit ({0})."
})
final class JdbcApply {

    private static final Logger LOG = Logger.getLogger(JdbcApply.class.getName());

    private JdbcApply() {
    }

    /**
     * What Apply did, and whether the connection it ran on can still be
     * trusted: false is the rule, true means a rollback or the return to
     * autocommit failed, and the connection may still hold a transaction.
     */
    record Ran(ApplyOutcome outcome, boolean connectionSuspect) {
    }

    /** The session is inside a transaction that is not Apply's. */
    static final class AlreadyOpen extends SQLException {
        private static final long serialVersionUID = 1L;

        AlreadyOpen() {
            super("a transaction is already open");
        }
    }

    /** How a transaction of Apply's own is opened and ended on one kind of connection. */
    enum Tx {
        /**
         * The JDBC way, for the servers: autocommit off, {@code commit()}
         * or {@code rollback()}, autocommit on again.
         */
        JDBC {
            @Override
            void begin(Connection c) throws SQLException {
                if (JdbcCore.driverSaysInTransaction(c)) {
                    throw new AlreadyOpen();
                }
                try {
                    c.setAutoCommit(false);
                    if (c.getAutoCommit()) {
                        throw new SQLException("getAutoCommit() = true");
                    }
                } catch (SQLException | RuntimeException e) {
                    try {
                        if (!c.getAutoCommit()) {
                            c.setAutoCommit(true); // nothing of ours is pending: leave it as found
                        }
                    } catch (SQLException | RuntimeException again) {
                        LOG.log(Level.FINE, "autocommit could not be read back after a refused begin", again);
                    }
                    throw e;
                }
            }

            @Override
            void commit(Connection c) throws SQLException {
                c.commit();
            }

            @Override
            void rollback(Connection c) throws SQLException {
                c.rollback();
            }

            @Override
            void end(Connection c) throws SQLException {
                c.setAutoCommit(true);
            }
        },

        /**
         * SQLite's way: the statements {@code BEGIN}, {@code COMMIT} and
         * {@code ROLLBACK}, and the driver's autocommit flag never touched.
         *
         * <p>Measured on sqlite-jdbc 3.55 (3.14), in a session where
         * {@code BEGIN} had been typed into the console:
         * {@code setAutoCommit(false)} throws "cannot start a transaction
         * within a transaction" and flips the driver's flag anyway;
         * {@code rollback()} then discards the typed transaction, and
         * {@code setAutoCommit(true)} commits it. Either one ends work
         * Apply did not start. A {@code BEGIN} of Apply's own fails the
         * same way and changes nothing, which is the refusal wanted.
         */
        SQLITE {
            @Override
            void begin(Connection c) throws SQLException {
                try (Statement st = c.createStatement()) {
                    st.execute("BEGIN");
                } catch (SQLException e) {
                    String said = e.getMessage() == null ? "" : e.getMessage().toLowerCase(Locale.ROOT);
                    if (said.contains("within a transaction")) {
                        throw new AlreadyOpen();
                    }
                    throw e;
                }
            }

            @Override
            void commit(Connection c) throws SQLException {
                try (Statement st = c.createStatement()) {
                    st.execute("COMMIT");
                }
            }

            @Override
            void rollback(Connection c) throws SQLException {
                try (Statement st = c.createStatement()) {
                    st.execute("ROLLBACK");
                }
            }

            @Override
            void end(Connection c) {
                // the flag was never changed
            }
        };

        /**
         * Starts Apply's transaction.
         *
         * @throws AlreadyOpen  when the session is inside someone else's
         * @throws SQLException when the connection would not start one; it
         *                      is left as it was found
         */
        abstract void begin(Connection c) throws SQLException;

        abstract void commit(Connection c) throws SQLException;

        abstract void rollback(Connection c) throws SQLException;

        /** Puts the connection back as {@link #begin} found it, after a commit or a rollback. */
        abstract void end(Connection c) throws SQLException;

        static Tx of(DbEngine engine) {
            return engine == DbEngine.SQLITE ? SQLITE : JDBC;
        }
    }

    /**
     * What Apply asks a session from inside its transaction. Only MySQL
     * and MariaDB have anything to answer; the seam lets the rule be run
     * for real against SQLite with their answers supplied.
     */
    interface Probe {

        /** Every engine with no such questions: PostgreSQL, SQLite. */
        Probe NONE = new Probe() {
        };

        /** MySQL and MariaDB, asked on the connection itself. */
        Probe MYSQL_FAMILY = new Probe() {
            @Override
            public boolean backslashEscapes(Connection c) {
                return JdbcCore.backslashEscapes(c);
            }

            @Override
            public String engineWithoutTransactions(Connection c, TableInfo table) {
                return table == null ? null : JdbcCore.engineWithoutTransactions(c, table);
            }

            @Override
            public String incompleteRollback(Connection c) {
                return JdbcCore.incompleteRollback(c);
            }
        };

        /** Whether the session reads a backslash in a literal as an escape, right now. */
        default boolean backslashEscapes(Connection c) {
            return true;
        }

        /** The table's storage engine when it has no transactions, else null. */
        default String engineWithoutTransactions(Connection c, TableInfo table) {
            return null;
        }

        /** The server's words when the rollback just run left changes behind, else null. */
        default String incompleteRollback(Connection c) {
            return null;
        }

        static Probe of(DbEngine engine) {
            return engine == DbEngine.MYSQL || engine == DbEngine.MARIADB ? MYSQL_FAMILY : NONE;
        }
    }

    /** What has reached the server so far. */
    private static final class Tally {
        /** Statements handed to the driver. */
        int sent;
        /** True once a statement changed a row, or came back in a way that does not say. */
        boolean mayHaveChanged;
    }

    /**
     * Runs the statements of one Apply on a modeled engine's connection.
     *
     * @param table                      the table the statements write to
     * @param statements                 exactly what the preview showed
     * @param writtenForBackslashEscapes how the statements' literals were
     *                                   written (MySQL and MariaDB only)
     * @param hook                       where the running statement is
     *                                   parked for Cancel
     */
    static Ran run(Connection c, DbEngine engine, TableInfo table, List<String> statements,
            boolean writtenForBackslashEscapes, JdbcCore.CancelHook hook) {
        return run(c, Tx.of(engine), Probe.of(engine), table, statements, writtenForBackslashEscapes, hook);
    }

    static Ran run(Connection c, Tx tx, Probe probe, TableInfo table, List<String> statements,
            boolean writtenForBackslashEscapes, JdbcCore.CancelHook hook) {
        // a transaction of Apply's own, or nothing at all
        try {
            if (!c.getAutoCommit()) {
                return notRun(Bundle.JdbcApply_inTransaction());
            }
            tx.begin(c);
        } catch (AlreadyOpen e) {
            return notRun(Bundle.JdbcApply_inTransaction());
        } catch (SQLException | RuntimeException e) {
            return notRun(Bundle.JdbcApply_noTransaction(JdbcCore.message(e)));
        }

        int total = statements.size();
        Tally tally = new Tally();
        ApplyOutcome.State refusal = ApplyOutcome.State.NOTHING_CHANGED;
        String head = null;
        String withoutTransactions = null;
        boolean committed = false;
        try {
            if (writtenForBackslashEscapes && holdsBackslash(statements) && !probe.backslashEscapes(c)) {
                head = Bundle.JdbcApply_modeChanged();
                refusal = ApplyOutcome.State.REWRITE_NEEDED;
            } else {
                withoutTransactions = probe.engineWithoutTransactions(c, table);
            }
            for (int i = 0; head == null && i < total; i++) {
                head = runOne(c, statements.get(i), i + 1, total, hook, tally);
            }
            if (head == null) {
                try {
                    tx.commit(c);
                    committed = true;
                } catch (SQLException | RuntimeException e) {
                    head = Bundle.JdbcApply_commitFailed(JdbcCore.message(e));
                }
            }
        } catch (RuntimeException e) {
            // nothing here is meant to throw; if something does, the transaction still ends below
            tally.mayHaveChanged = tally.sent > 0;
            head = Bundle.JdbcApply_failed(Math.max(1, tally.sent), total, JdbcCore.message(e));
        }

        ApplyOutcome.State state = ApplyOutcome.State.APPLIED;
        List<String> said = new ArrayList<>();
        boolean rollbackThrew = false;
        if (!committed) {
            said.add(head);
            state = refusal;
            String rollbackError = null;
            try {
                clearWarnings(c);
                tx.rollback(c);
                rollbackError = tally.sent > 0 ? probe.incompleteRollback(c) : null;
            } catch (SQLException | RuntimeException e) {
                rollbackError = JdbcCore.message(e);
                rollbackThrew = true;
            }
            if (rollbackError != null) {
                said.add(Bundle.JdbcApply_rollbackFailed(rollbackError));
            }
            if (tally.mayHaveChanged && withoutTransactions != null) {
                state = ApplyOutcome.State.NOT_UNDONE;
                said.add(Bundle.JdbcApply_notUndone(table == null ? "" : table.name(), withoutTransactions));
            } else if (rollbackError != null && tally.sent > 0) {
                state = ApplyOutcome.State.NOT_UNDONE;
                said.add(Bundle.JdbcApply_cannotTell());
            } else if (rollbackError == null && refusal == ApplyOutcome.State.NOTHING_CHANGED) {
                said.add(Bundle.JdbcApply_rolledBack());
            }
        }

        // Back to autocommit, but never after a rollback that threw: turning
        // autocommit on commits whatever is pending, and what is pending then
        // is exactly what the rollback was for.
        boolean suspect = rollbackThrew;
        if (!rollbackThrew) {
            try {
                tx.end(c);
            } catch (SQLException | RuntimeException e) {
                said.add(Bundle.JdbcApply_notRestored(JdbcCore.message(e)));
                suspect = true;
            }
        }
        return new Ran(new ApplyOutcome(state, String.join(" ", said)), suspect);
    }

    /** One statement: null when it changed exactly one row, else the sentence that says what it did instead. */
    private static String runOne(Connection c, String statement, int n, int total,
            JdbcCore.CancelHook hook, Tally tally) {
        // the same reading the console gives it; before 3.14 Apply ran every piece it found
        List<String> pieces = SqlSplitter.split(statement);
        if (pieces.size() != 1) {
            return Bundle.JdbcApply_notOneUpdate(n, total);
        }
        tally.sent++;
        JdbcCore.EditRun ran;
        try {
            ran = JdbcCore.executeEdit(c, pieces.get(0), hook);
        } catch (SQLException | RuntimeException e) {
            tally.mayHaveChanged = true; // a statement that failed part-way does not say how far it got
            return Bundle.JdbcApply_failed(n, total, JdbcCore.message(e));
        }
        if (ran.answeredWithRows() || ran.more() || ran.count() < 0) {
            tally.mayHaveChanged = true;
            return Bundle.JdbcApply_notOneUpdate(n, total);
        }
        if (ran.count() == 0) {
            return Bundle.JdbcApply_zeroRows(n, total);
        }
        tally.mayHaveChanged = true;
        return ran.count() == 1 ? null : Bundle.JdbcApply_manyRows(n, total, ran.count());
    }

    private static boolean holdsBackslash(List<String> statements) {
        for (String statement : statements) {
            if (statement.indexOf('\\') >= 0) {
                return true;
            }
        }
        return false;
    }

    private static void clearWarnings(Connection c) {
        try {
            c.clearWarnings();
        } catch (SQLException | RuntimeException e) {
            LOG.log(Level.FINE, "warnings could not be cleared before the rollback", e);
        }
    }

    private static Ran notRun(String message) {
        return new Ran(ApplyOutcome.nothingChanged(message), false);
    }
}
