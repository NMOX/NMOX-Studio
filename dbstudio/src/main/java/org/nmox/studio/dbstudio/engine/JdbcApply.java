package org.nmox.studio.dbstudio.engine;

import java.sql.Connection;
import java.sql.SQLException;
import java.sql.SQLWarning;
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
 * to Apply. Before any of them runs, each is read the way the session
 * itself reads its quotes ({@link OneUpdate}) and must be one UPDATE.
 * Each must then come back as one UPDATE with a count of exactly 1. If
 * all do, the transaction is committed. Otherwise it is rolled back, all
 * of it, and the refusal says which statement, how many rows it would
 * have changed, and that nothing was changed. The session is left as it
 * was found.
 *
 * <p><b>Whose transaction.</b> Apply never ends a transaction it did not
 * start. A session already inside one, or with autocommit off, is refused
 * before anything runs; who is asked is {@link Probe#standing}. The
 * connection is DB Studio's own for a workspace connection
 * ({@link DbClient} opens it and nothing else in the IDE holds it). A
 * Services connection is shared with the whole IDE, and gets the same
 * rule by the same means the platform's own data grid uses on it: read
 * from its bytecode for this change, {@code SQLStatementExecutor.run} in
 * {@code db.dataview} turns autocommit off, runs its row update, rolls
 * back when the count is not 1, and puts autocommit back. So this is how
 * that connection is already written to. On PostgreSQL Apply does NOT
 * do it that way: pgJDBC's autocommit is a flag of the driver's own, and
 * turning it off on a shared connection hands a transaction to whatever
 * statement arrives next from elsewhere (measured; see {@link Tx#POSTGRES},
 * which sends {@code BEGIN} and {@code COMMIT} itself and leaves the flag
 * alone).
 *
 * <p><b>"Nothing was changed" is said only when it is known.</b> A
 * rollback proves nothing about a transaction that is no longer the one
 * Apply began. Measured against PostgreSQL 16, MariaDB 11 and MySQL 8.4
 * on 2026-12-23: a {@code COMMIT} inside text that reads as one statement
 * kept every change before it, and Apply's rollback then had nothing to
 * undo and reported success at undoing it. So there are three nets, and
 * any one of them alone would have caught it:
 * <ul>
 *   <li>the reading before the run, above;</li>
 *   <li>a statement that came back as more than one result, or with rows,
 *       is {@link ApplyOutcome.State#CANNOT_TELL}, never "rolled back";</li>
 *   <li>before each statement after the first, and before Apply ends its
 *       transaction, the server or the driver is asked whether that
 *       transaction is still open ({@link Probe#transactionOpen}); if it
 *       is not, something else ended it, and that is CANNOT_TELL too.
 *       This is also what catches a {@code commit()} from elsewhere in
 *       the IDE on a Services connection.</li>
 * </ul>
 * In each of those cases the connection is reported as one Apply cannot
 * vouch for ({@link Ran#connectionSuspect}).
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
 *       would keep the very rows the rollback was for. The one exception
 *       is measured: SQLite rolls the transaction back itself on
 *       {@code RAISE(ROLLBACK)} and {@code ON CONFLICT ROLLBACK}, Apply's
 *       own ROLLBACK then fails with "no transaction is active", and
 *       asking shows that none is. That is a rollback, and it is said as
 *       one.</li>
 *   <li>A count of exactly 1 is the count of rows of THIS table that the
 *       statement itself changed. What a trigger or a rule did to other
 *       rows is not in it (measured: a PostgreSQL {@code DO ALSO} rule
 *       rewrote three rows of another table under a count of 1). The
 *       preview says so.</li>
 * </ul>
 *
 * <p><b>The backslash mode.</b> The edit gate reads a MySQL or MariaDB
 * session's {@code sql_mode} when it arms the grid, and Apply runs later.
 * A statement written for the default mode and run under
 * {@code NO_BACKSLASH_ESCAPES} stores every backslash twice. So the mode
 * is read again inside the transaction, and when the statements were
 * written for the default mode and hold a backslash, a session that no
 * longer escapes gets nothing run:
 * {@link ApplyOutcome.State#REWRITE_NEEDED}, which
 * {@link EditSession#applyTo} turns into statements written the other
 * way. The user sees those in the next preview before they run; the
 * statement shown is always the statement run. A mode that could not be
 * READ is a different refusal, and rewrites nothing.
 *
 * <p><b>Cancel.</b> Apply holds locks while it runs, and a statement of
 * its own can wait on someone else's. Cancel interrupts the statement in
 * flight and stops the ones not yet run; the transaction is rolled back
 * like any other refusal.
 */
@Messages({
    // 3.14: what Apply says when it does not go through. Each is a whole
    // sentence that reads after "Apply stopped: ", and the two halves of a
    // refusal (what was wrong, what state the database is in) are separate
    // sentences so that no language has to splice a clause.
    "JdbcApply_inTransaction=This session is already inside a transaction. Apply commits its own change or rolls it back, and will do neither to work it did not start. Nothing was run. Commit or roll back in the console, then press Apply again.",
    // autocommit off is not cured by a COMMIT: the remedy names what is
    "JdbcApply_autocommitOff=This session has autocommit off, so whatever Apply ran would join a transaction it did not start. Nothing was run. Run SET autocommit=1 in the console (it commits what is pending), then press Apply again.",
    "JdbcApply_autocommitOffDriver=This connection has autocommit off, so whatever Apply ran would join a transaction it did not start. Nothing was run. Reconnect it, then press Apply again.",
    "JdbcApply_noTransaction=This connection would not start a transaction ({0}), so a wrong statement could not be undone. Nothing was run.",
    "JdbcApply_connectionLost=This connection stopped answering before anything was run. Nothing was changed.",
    "JdbcApply_modeChanged=The session's sql_mode changed after this grid was loaded, and the statements were written for the old one. Nothing was run. Press Apply again to see them rewritten for the session as it is now.",
    "JdbcApply_modeUnread=The session's sql_mode could not be read, so DB Studio cannot tell how it reads the backslashes in these statements. Nothing was run.",
    "JdbcApply_notOneUpdate=Statement {0,number,0} of {1,number,0} does not read as one UPDATE in this session, so none of the statements was run.",
    "JdbcApply_ranAsMore=Statement {0,number,0} of {1,number,0} did not run as one UPDATE: the database ran more than one statement, or answered with rows.",
    "JdbcApply_manyRows=Statement {0,number,0} of {1,number,0} would have changed {2,number,0} rows. An edit may change exactly one.",
    // the same refusal on a table with no transactions, where it DID
    "JdbcApply_manyRowsKept=Statement {0,number,0} of {1,number,0} changed {2,number,0} rows. An edit may change exactly one.",
    "JdbcApply_zeroRows=Statement {0,number,0} of {1,number,0} matched 0 rows: the row may have changed since the grid loaded. Re-run the query and try again.",
    "JdbcApply_zeroRowsChanged=Statement {0,number,0} of {1,number,0} changed 0 rows. This connection counts only the rows whose values change (useAffectedRows=true), so either the row has changed since the grid loaded, or it already holds this value. Re-run the query and try again.",
    // the four that carry the driver's own words close after them, so the
    // sentence joined on behind does not read as more of what the driver said
    "JdbcApply_failed=Statement {0,number,0} of {1,number,0} failed ({2}).",
    "JdbcApply_cancelled=Apply was cancelled at statement {0,number,0} of {1,number,0}.",
    "JdbcApply_commitFailed=The commit failed ({0}).",
    "JdbcApply_transactionLost=The transaction Apply began was ended before Apply ended it: by a statement that commits, or by something else using this connection.",
    "JdbcApply_rolledBack=Nothing was changed: the transaction was rolled back.",
    "JdbcApply_rolledBackByDatabase=Nothing was changed: the database rolled the transaction back itself.",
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
     * trusted: false is the rule. True means the connection is dead, or a
     * rollback or the return to autocommit failed, or the transaction
     * Apply ended may not have been the one it began; the backend that
     * owns the connection closes it, and the one that borrows it says so.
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
         * The JDBC way, for MySQL and MariaDB: autocommit off,
         * {@code commit()} or {@code rollback()}, autocommit on again.
         */
        JDBC {
            @Override
            void begin(Connection c) throws SQLException {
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

            @Override
            Answer openAfterFailedRollback(Connection c) {
                return Answer.UNKNOWN; // a server whose rollback failed is not asked anything more
            }
        },

        /**
         * PostgreSQL's way: the statements {@code BEGIN}, {@code COMMIT}
         * and {@code ROLLBACK}, and pgJDBC's autocommit flag never touched.
         *
         * <p>The flag is pgJDBC's own, not the server's: while it is off,
         * the driver puts a {@code BEGIN} in front of the next statement
         * that finds the session idle, whoever sent it. On a Services
         * connection the whole IDE holds the same {@code Connection}, and
         * a statement from elsewhere that read the flag while Apply had
         * it off, and reached the server after Apply's commit, was given
         * a transaction of its own that nobody ends: the connection came
         * back in autocommit AND inside a transaction, and everything run
         * on it afterwards stayed uncommitted until it was disconnected.
         *
         * <p>Measured on 2026-12-23, pgJDBC 42.7.15 against PostgreSQL 16,
         * one connection and two threads, one doing what Apply does and
         * one running {@code SELECT 1}: the JDBC way left the connection
         * like that after 1892 of 2000 rounds (626 of 2000 with one
         * foreign statement a millisecond), never visibly at the moment
         * autocommit was turned back on. This way: 0 of 2000. A statement
         * from elsewhere still JOINS Apply's transaction while it is
         * open; it can no longer be left one of its own. MariaDB and
         * MySQL need none of this: there the flag is the server's, and
         * turning it back on commits (0 of 1000 on each, same day).
         */
        POSTGRES {
            @Override
            void begin(Connection c) throws SQLException {
                try (Statement st = c.createStatement()) {
                    st.execute("BEGIN");
                    // inside a transaction BEGIN is no error, only a warning
                    // (25001), and what follows would be done to that one
                    for (SQLWarning w = st.getWarnings(); w != null; w = w.getNextWarning()) {
                        if (ACTIVE_TRANSACTION.equals(w.getSQLState())) {
                            throw new AlreadyOpen();
                        }
                    }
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

            @Override
            Answer openAfterFailedRollback(Connection c) {
                return Answer.UNKNOWN; // a server whose rollback failed is not asked anything more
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
                    if (saysAlreadyOpen(e)) {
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

            /**
             * Asked the only way SQLite answers: a {@code BEGIN} that
             * succeeds proves no transaction was open (and is rolled back
             * at once, having done nothing); one refused as "within a
             * transaction" proves one still is, and changes nothing.
             */
            @Override
            Answer openAfterFailedRollback(Connection c) {
                try (Statement st = c.createStatement()) {
                    st.execute("BEGIN");
                    st.execute("ROLLBACK");
                    return Answer.NO;
                } catch (SQLException e) {
                    return saysAlreadyOpen(e) ? Answer.YES : Answer.UNKNOWN;
                } catch (RuntimeException e) {
                    return Answer.UNKNOWN;
                }
            }
        };

        /**
         * Starts Apply's transaction. Whether someone else's is open has
         * been asked already ({@link Probe#standing}); SQLite's
         * {@code BEGIN} answers it again.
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

        /**
         * After a rollback that threw: NO when no transaction is open any
         * more, YES when one still is, UNKNOWN when this kind of
         * connection is not asked.
         */
        abstract Answer openAfterFailedRollback(Connection c);

        /** PostgreSQL's SQLSTATE for "there is already a transaction in progress". */
        private static final String ACTIVE_TRANSACTION = "25001";

        static Tx of(DbEngine engine) {
            if (engine == DbEngine.SQLITE) {
                return SQLITE;
            }
            return engine == DbEngine.POSTGRES ? POSTGRES : JDBC;
        }

        private static boolean saysAlreadyOpen(SQLException e) {
            String said = e.getMessage() == null ? "" : e.getMessage().toLowerCase(Locale.ROOT);
            return said.contains("within a transaction");
        }
    }

    /** What a session is in before Apply touches it. */
    enum Standing {
        /** Autocommit on and no transaction open, as far as anyone will say. */
        CLEAR,
        /** Inside a transaction someone else began. */
        IN_TRANSACTION,
        /** The server has autocommit off for this session. */
        AUTOCOMMIT_OFF
    }

    /**
     * How a session reads the literals of a statement, asked from inside
     * Apply's transaction.
     *
     * @param answered         false when the session would not say
     * @param backslashEscapes MySQL and MariaDB: whether a backslash in a
     *                         literal escapes, null when not read. TRUE
     *                         for the engines where a statement is never
     *                         rewritten for it
     * @param readings         the reading it reported, or every reading it
     *                         could be using when it would not say
     */
    record Literals(boolean answered, Boolean backslashEscapes, List<OneUpdate.Reading> readings) {
    }

    /**
     * What Apply asks a session. The seam lets the rule be run for real
     * against SQLite with another engine's answers supplied.
     */
    interface Probe {

        /** SQLite, and any engine with nothing to ask. */
        Probe NONE = new Probe() {
        };

        /**
         * PostgreSQL. Whether a transaction is open is pgJDBC's answer,
         * which is the server's own: the state byte PostgreSQL sends with
         * every reply. There is no query that asks it (measured:
         * {@code now() <> statement_timestamp()} is true outside a
         * transaction as well, under the extended protocol).
         */
        Probe POSTGRES = new Probe() {
            @Override
            public Literals literals(Connection c) {
                Answer conforming = JdbcCore.standardConformingStrings(c);
                if (!conforming.known()) {
                    return new Literals(false, Boolean.TRUE,
                            List.of(OneUpdate.Reading.postgres(true), OneUpdate.Reading.postgres(false)));
                }
                return new Literals(true, Boolean.TRUE, List.of(OneUpdate.Reading.postgres(conforming.yes())));
            }

            @Override
            public boolean mustBeOpen(boolean answered, boolean changedRow, JdbcCore.TableEngine engine) {
                return answered; // the driver sends BEGIN with the first thing asked
            }
        };

        /** MySQL and MariaDB, asked on the connection itself. */
        Probe MYSQL_FAMILY = new Probe() {
            /**
             * The SERVER is asked first: a driver's autocommit flag can
             * be its own, and Oracle's Connector/J reports no transaction
             * state at all (traced, not run: no jar here). The driver is
             * the second opinion, and either one saying "in a
             * transaction" is enough to refuse.
             */
            @Override
            public Standing standing(Connection c) {
                if (JdbcCore.mySqlAutocommit(c).no()) {
                    return Standing.AUTOCOMMIT_OFF;
                }
                boolean server = JdbcCore.mySqlInTransaction(c).yes();
                return server || JdbcCore.driverSaysInTransaction(c) ? Standing.IN_TRANSACTION : Standing.CLEAR;
            }

            @Override
            public String autocommitOff() {
                return Bundle.JdbcApply_autocommitOff();
            }

            @Override
            public Literals literals(Connection c) {
                String mode = JdbcCore.sqlMode(c);
                if (mode == null) {
                    return new Literals(false, null, List.of(
                            OneUpdate.Reading.mySql(true, false), OneUpdate.Reading.mySql(true, true),
                            OneUpdate.Reading.mySql(false, false), OneUpdate.Reading.mySql(false, true)));
                }
                boolean escapes = JdbcCore.backslashEscapes(mode);
                return new Literals(true, escapes,
                        List.of(OneUpdate.Reading.mySql(escapes, JdbcCore.hasMode(mode, "ANSI_QUOTES"))));
            }

            @Override
            public JdbcCore.TableEngine engine(Connection c, TableInfo table) {
                return table == null ? null : JdbcCore.tableEngine(c, table);
            }

            /**
             * With autocommit off, a transaction is open once a
             * transactional engine has been written to, and not before
             * (measured on both servers): so only a changed row of a
             * table the server calls transactional has to show one.
             */
            @Override
            public boolean mustBeOpen(boolean answered, boolean changedRow, JdbcCore.TableEngine engine) {
                return changedRow && engine != null && engine.transactional();
            }

            /**
             * The driver's bit when it has one: it is the status the
             * server sent with the statement just run. Otherwise the
             * server is asked.
             */
            @Override
            public Answer transactionOpen(Connection c) {
                Answer driver = JdbcCore.driverTransactionOpen(c);
                return driver.known() ? driver : JdbcCore.mySqlInTransaction(c);
            }

            @Override
            public String incompleteRollback(Connection c) {
                return JdbcCore.incompleteRollback(c);
            }

            @Override
            public boolean countsChangedRowsOnly(Connection c) {
                return JdbcCore.countsChangedRowsOnly(c);
            }
        };

        /** What the session is in, before Apply begins: the driver's answer unless an engine has a better one. */
        default Standing standing(Connection c) {
            return JdbcCore.driverSaysInTransaction(c) ? Standing.IN_TRANSACTION : Standing.CLEAR;
        }

        /** The refusal for a session with autocommit off, with a remedy that works on this engine. */
        default String autocommitOff() {
            return Bundle.JdbcApply_autocommitOffDriver();
        }

        /** How the session reads its literals, right now. */
        default Literals literals(Connection c) {
            return new Literals(true, Boolean.TRUE, List.of(OneUpdate.Reading.SQLITE));
        }

        /** The table's storage engine and whether it has transactions; null when there is nothing to say. */
        default JdbcCore.TableEngine engine(Connection c, TableInfo table) {
            return null;
        }

        /**
         * Whether Apply's transaction has to be open by now, so that
         * finding none means someone else ended it.
         *
         * @param answered   something was asked inside the transaction and answered
         * @param changedRow a statement of Apply's has changed a row
         * @param engine     what {@link #engine} said
         */
        default boolean mustBeOpen(boolean answered, boolean changedRow, JdbcCore.TableEngine engine) {
            return false;
        }

        /** YES inside a transaction, NO outside one, UNKNOWN when nobody says. */
        default Answer transactionOpen(Connection c) {
            return JdbcCore.driverTransactionOpen(c);
        }

        /** The server's words when the rollback just run left changes behind, else null. */
        default String incompleteRollback(Connection c) {
            return null;
        }

        /** Whether a count of 0 can also mean "the row already holds this value". */
        default boolean countsChangedRowsOnly(Connection c) {
            return false;
        }

        static Probe of(DbEngine engine) {
            if (engine == DbEngine.MYSQL || engine == DbEngine.MARIADB) {
                return MYSQL_FAMILY;
            }
            return engine == DbEngine.POSTGRES ? POSTGRES : NONE;
        }
    }

    /** What has reached the server so far, and what came back. */
    private static final class Tally {
        /** Statements handed to the driver. */
        int sent;
        /** Something asked inside the transaction was answered. */
        boolean answered;
        /** True once a statement changed a row, or came back in a way that does not say. */
        boolean mayHaveChanged;
        /** A statement came back with a count of one or more. */
        boolean changedRow;
        /** The driver ran more than the one UPDATE it was handed, or rows came back. */
        boolean ranMore;
        /** The transaction Apply began was found ended by something else. */
        boolean lost;
        /** The last statement sent threw. */
        boolean lastFailed;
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
        hook.arm();
        // a transaction of Apply's own, or nothing at all
        try {
            if (!c.getAutoCommit()) {
                return notRun(probe.autocommitOff());
            }
            Standing standing = probe.standing(c);
            if (standing == Standing.AUTOCOMMIT_OFF) {
                return notRun(probe.autocommitOff());
            }
            if (standing == Standing.IN_TRANSACTION) {
                return notRun(Bundle.JdbcApply_inTransaction());
            }
            tx.begin(c);
        } catch (AlreadyOpen e) {
            return notRun(Bundle.JdbcApply_inTransaction());
        } catch (SQLException | RuntimeException e) {
            // a connection that died while idle is found here or just below, before anything ran
            boolean dead = !JdbcCore.alive(c);
            return new Ran(ApplyOutcome.nothingChanged(dead ? Bundle.JdbcApply_connectionLost()
                    : Bundle.JdbcApply_noTransaction(JdbcCore.message(e))), dead);
        }

        int total = statements.size();
        Tally tally = new Tally();
        ApplyOutcome.State refusal = ApplyOutcome.State.NOTHING_CHANGED;
        String head = null;
        JdbcCore.TableEngine engine = null;
        boolean committed = false;
        boolean commitTried = false;
        boolean dead = false;
        boolean saysNothingRan = false;
        try {
            Literals literals = probe.literals(c);
            tally.answered = literals.answered();
            if (!literals.answered() && !JdbcCore.alive(c)) {
                dead = true;
                saysNothingRan = true;
                head = Bundle.JdbcApply_connectionLost();
            } else if (writtenForBackslashEscapes && holdsBackslash(statements)
                    && !Boolean.TRUE.equals(literals.backslashEscapes())) {
                saysNothingRan = true;
                if (literals.backslashEscapes() == null) {
                    head = Bundle.JdbcApply_modeUnread(); // not known to have changed: nothing is rewritten
                } else {
                    head = Bundle.JdbcApply_modeChanged();
                    refusal = ApplyOutcome.State.REWRITE_NEEDED;
                }
            } else {
                engine = probe.engine(c, table);
                // every statement is read before any of them is run
                for (int i = 0; head == null && i < total; i++) {
                    if (!isOneUpdate(statements.get(i), literals.readings())) {
                        head = Bundle.JdbcApply_notOneUpdate(i + 1, total);
                    }
                }
            }
            boolean kept = engine != null && !engine.transactional();
            for (int i = 0; head == null && i < total; i++) {
                head = stopBefore(c, probe, hook, tally, engine, i + 1, total);
                if (head == null) {
                    head = runOne(c, probe, statements.get(i), i + 1, total, hook, tally, kept);
                }
            }
            if (head == null) {
                head = stopBefore(c, probe, hook, tally, engine, total, total);
            }
            if (head == null) {
                commitTried = true;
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
        boolean suspect = false;
        boolean endable = true;
        if (!committed) {
            said.add(head);
            state = refusal;
            if (dead) {
                // nothing was sent and nothing answers: nothing to roll back, and no one to ask
                suspect = true;
                endable = false;
            } else {
                // Not after a commit that failed: a server ends the transaction
                // when it refuses to commit it (measured, PostgreSQL 16 and a
                // deferred constraint), and that ending is a rollback.
                if (!commitTried && !tally.lost && lost(c, probe, tally, engine)) {
                    tally.lost = true;
                    said.add(Bundle.JdbcApply_transactionLost());
                }
                String rollbackError = null;
                boolean rolledBackItself = false;
                boolean kept = engine != null && !engine.transactional();
                try {
                    clearWarnings(c);
                    tx.rollback(c);
                    // On a table already known to have no transactions the server's
                    // warning says nothing new, and "the rollback failed" in front
                    // of "could not be undone" says it twice (MySQL 8.4 raises the
                    // warning for a MyISAM write; MariaDB 11.8 does not: measured).
                    rollbackError = tally.sent > 0 && !kept ? probe.incompleteRollback(c) : null;
                } catch (SQLException | RuntimeException e) {
                    // a statement that failed may have taken the transaction with it
                    if (tally.lastFailed && !tally.ranMore
                            && tx.openAfterFailedRollback(c).no()) {
                        rolledBackItself = true;
                    } else {
                        rollbackError = JdbcCore.message(e);
                        // Never back to autocommit after a rollback that threw:
                        // turning it on commits whatever is pending, and what is
                        // pending then is exactly what the rollback was for.
                        suspect = true;
                        endable = false;
                    }
                }
                if (rollbackError != null) {
                    said.add(Bundle.JdbcApply_rollbackFailed(rollbackError));
                }
                if (tally.ranMore || tally.lost) {
                    state = ApplyOutcome.State.CANNOT_TELL;
                    said.add(Bundle.JdbcApply_cannotTell());
                    suspect = true;
                } else if (tally.mayHaveChanged && kept) {
                    state = ApplyOutcome.State.NOT_UNDONE;
                    said.add(Bundle.JdbcApply_notUndone(table == null ? "" : table.name(), engine.name()));
                } else if (rollbackError != null && tally.sent > 0) {
                    state = ApplyOutcome.State.CANNOT_TELL;
                    said.add(Bundle.JdbcApply_cannotTell());
                } else if (rolledBackItself) {
                    said.add(Bundle.JdbcApply_rolledBackByDatabase());
                } else if (rollbackError == null && !saysNothingRan) {
                    said.add(Bundle.JdbcApply_rolledBack());
                }
            }
        }

        if (endable) {
            try {
                tx.end(c);
            } catch (SQLException | RuntimeException e) {
                said.add(Bundle.JdbcApply_notRestored(JdbcCore.message(e)));
                suspect = true;
            }
        }
        return new Ran(new ApplyOutcome(state, String.join(" ", said)), suspect);
    }

    /**
     * What stops Apply before statement {@code n} is sent, or before the
     * commit: a Cancel, or a transaction that is no longer open when it
     * has to be. Null when nothing does.
     */
    private static String stopBefore(Connection c, Probe probe, JdbcCore.CancelHook hook, Tally tally,
            JdbcCore.TableEngine engine, int n, int total) {
        if (hook.cancelRequested()) {
            return Bundle.JdbcApply_cancelled(n, total);
        }
        if (lost(c, probe, tally, engine)) {
            tally.lost = true;
            return Bundle.JdbcApply_transactionLost();
        }
        return null;
    }

    /** True when Apply's transaction has to be open by now and the server or the driver says none is. */
    private static boolean lost(Connection c, Probe probe, Tally tally, JdbcCore.TableEngine engine) {
        return probe.mustBeOpen(tally.answered, tally.changedRow, engine)
                && probe.transactionOpen(c).no();
    }

    /**
     * True when the text is one UPDATE both as the console reads it and
     * as the session does. The console's reading is kept because it is
     * the one the user has always seen applied to this text; the
     * session's is the one that decides what the server will run.
     */
    private static boolean isOneUpdate(String statement, List<OneUpdate.Reading> readings) {
        return SqlSplitter.split(statement).size() == 1 && OneUpdate.reads(statement, readings);
    }

    /** One statement: null when it changed exactly one row, else the sentence that says what it did instead. */
    private static String runOne(Connection c, Probe probe, String statement, int n, int total,
            JdbcCore.CancelHook hook, Tally tally, boolean kept) {
        List<String> pieces = SqlSplitter.split(statement);
        if (pieces.size() != 1) {
            return Bundle.JdbcApply_notOneUpdate(n, total); // read already; belt and braces
        }
        tally.sent++;
        tally.lastFailed = false;
        JdbcCore.EditRun ran;
        try {
            ran = JdbcCore.executeEdit(c, pieces.get(0), hook);
        } catch (SQLException | RuntimeException e) {
            tally.lastFailed = true;
            tally.mayHaveChanged = true; // a statement that failed part-way does not say how far it got
            return hook.cancelRequested() ? Bundle.JdbcApply_cancelled(n, total)
                    : Bundle.JdbcApply_failed(n, total, JdbcCore.message(e));
        }
        if (ran.answeredWithRows() || ran.more() || ran.count() < 0) {
            tally.mayHaveChanged = true;
            tally.ranMore = true;
            return Bundle.JdbcApply_ranAsMore(n, total);
        }
        if (ran.count() == 0) {
            return probe.countsChangedRowsOnly(c) ? Bundle.JdbcApply_zeroRowsChanged(n, total)
                    : Bundle.JdbcApply_zeroRows(n, total);
        }
        tally.mayHaveChanged = true;
        tally.changedRow = true;
        if (ran.count() == 1) {
            return null;
        }
        return kept ? Bundle.JdbcApply_manyRowsKept(n, total, ran.count())
                : Bundle.JdbcApply_manyRows(n, total, ran.count());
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
