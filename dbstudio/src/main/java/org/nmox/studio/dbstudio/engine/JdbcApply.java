package org.nmox.studio.dbstudio.engine;

import java.sql.Connection;
import java.sql.SQLException;
import java.sql.SQLWarning;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.BooleanSupplier;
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
 * before anything runs; who is asked is {@link Probe#standing}, and an
 * answer nobody would give is a refusal too: "not known to be in a
 * transaction" is not "not in one" (measured in the second review: with
 * a driver that reports no state and a server that would not answer,
 * Apply committed the {@code START TRANSACTION; UPDATE} a person had
 * typed, and their ROLLBACK then undid nothing).
 *
 * <p><b>Whose connection.</b> DB Studio's own, always: {@link DbClient}
 * opens it, nothing else in the IDE holds it, and its monitor keeps the
 * tree, the console and Apply off it at the same time. Apply does not
 * run on a Services connection at all. It did, for the length of one
 * review: that connection is the platform's shared
 * {@code java.sql.Connection}, and a statement from the SQL editor or
 * the platform's data grid can fail inside Apply's transaction, be
 * rolled back with it, or end it, whatever Apply asks before and after
 * (the numbers are in {@link ServicesBackend#applyEdits}). The edit gate
 * arms no grid there. Two of the nets built for it stay, because they
 * are cheap and true on any connection: {@link Tx#POSTGRES} sends
 * {@code BEGIN} and {@code COMMIT} itself and leaves pgJDBC's autocommit
 * flag alone, and a transaction is asked whether it is still Apply's,
 * and still good, before each statement and before the commit.
 *
 * <p><b>The commit's answer.</b> PostgreSQL answers the {@code COMMIT} of
 * a transaction that a failed statement aborted with a {@code ROLLBACK}
 * tag, no error and no warning, and JDBC cannot read a command tag. So
 * the transaction's state is asked just before the commit
 * ({@link Probe#transactionFailed}), and one that has failed is rolled
 * back and reported as what it is: nothing changed. A {@code COMMIT} or
 * a {@code ROLLBACK} that the server answers with "there is no
 * transaction in progress" (warning 25P01) found Apply's transaction
 * already ended by something else, and that is
 * {@link ApplyOutcome.State#CANNOT_TELL}, never "Applied".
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
 *       So is an answer that stops coming.</li>
 * </ul>
 * In each of those cases the connection is reported as one Apply cannot
 * vouch for ({@link Ran#connectionSuspect}).
 *
 * <p><b>What is not pretended.</b>
 * <ul>
 *   <li>A connection that will not leave autocommit gets no statement.</li>
 *   <li>A MySQL or MariaDB table whose engine has no transactions (MyISAM,
 *       MEMORY, Aria) is not edited: no row there can be held between the
 *       look at it and the statement, so a value somebody stored in
 *       between was overwritten (measured, ledger 149), and nothing that
 *       had run could be undone. The gate says so when the grid loads
 *       ({@link EditGate}) and this class refuses it all the same.</li>
 *   <li>A table whose engine could not be read, or is not one known to
 *       have transactions ({@link JdbcCore#tableEngine}), is edited too,
 *       and once anything has run there a refusal is
 *       {@link ApplyOutcome.State#CANNOT_TELL}. It used to be taken for
 *       transactional: measured in the third review, an account that may
 *       see only some columns of a MyISAM table was told "Nothing was
 *       changed: the transaction was rolled back" over a row that had
 *       been.</li>
 *   <li>A value the server changed to fit its column is not the value
 *       the person typed. Outside the strict modes MySQL and MariaDB
 *       store it all the same and only warn, so each statement's
 *       warnings are read ({@link JdbcCore#stored}) and such a statement
 *       is refused like a wrong count. Most changes come with no warning,
 *       in the strict modes too, so the edited cells are also read back by
 *       their key before the commit, on every engine
 *       ({@link ReadBack}): each after its own statement, and all of them
 *       again after the last ({@link #lastLook}).</li>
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
 * <p><b>Somebody else's change.</b> The key finds the row whatever its
 * other cells hold by then. So each edited cell is asked for once more
 * before anything runs, with the row locked, and one that no longer reads
 * as the grid showed it is a refusal that names both values
 * ({@link AsShown}).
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
 * <p><b>The letters on both sides.</b> The statements are written as
 * UTF-8, and the reading above is of their characters. A session whose
 * client character set is anything else reads other characters from the
 * same bytes: measured on 2026-12-23 under {@code SET NAMES gbk}, a
 * stored key ending in a character whose second GBK byte is {@code 5C}
 * was one literal as the builder wrote it and a literal that ends early
 * as the server read it, the {@code OR k=0x...} behind it ran, and
 * another row was changed. The settings that decide what a literal is
 * converted to, and a result, can do the same with no odd byte at all
 * ({@link SessionCharset}). So all of them are asked next to the
 * {@code sql_mode}, inside the transaction, and anything but UTF-8 gets
 * nothing run, in a sentence that names the setting.
 *
 * <p><b>Cancel.</b> Apply holds locks while it runs, and a statement of
 * its own can wait on someone else's. Cancel interrupts the statement in
 * flight and stops the ones not yet run; the transaction is rolled back
 * like any other refusal. There are two Cancels and they are not the
 * same one: the hook's is the backend's, shared with the console, and
 * is forgotten as an Apply begins so that a Cancel pressed for an
 * earlier run does not stop this one; {@code cancelled} is this Apply's
 * own ({@link ApplyTicket}), set from the moment its button is enabled,
 * and is never forgotten.
 */
@Messages({
    // 3.14: what Apply says when it does not go through. Each is a whole
    // sentence that reads after "Apply stopped: ", and the two halves of a
    // refusal (what was wrong, what state the database is in) are separate
    // sentences so that no language has to splice a clause.
    // "run the query again", not "press Apply again": a console run replaces
    // the result tabs, so the grid whose Apply this was is no longer there
    "JdbcApply_inTransaction=This session is already inside a transaction. Apply commits its own change or rolls it back, and will do neither to work it did not start. Nothing was run. Commit or roll back in the console, then run the query again.",
    // MySQL and MariaDB refuse COMMIT and ROLLBACK inside an XA transaction, before
    // its XA END and after it (measured on both): the plain remedy is false there.
    // MariaDB keeps a prepared one on the session and refuses XA END and ONE PHASE for it
    "JdbcApply_inTransactionMySql=This session is already inside a transaction. Apply commits its own change or rolls it back, and will do neither to work it did not start. Nothing was run. Commit or roll back in the console, then run the query again. A transaction begun with XA START is ended with XA END, and then XA ROLLBACK or XA COMMIT \u2026 ONE PHASE. After XA PREPARE it is ended with XA ROLLBACK or XA COMMIT alone.",
    // autocommit off is not cured by a COMMIT: the remedy names what is
    "JdbcApply_autocommitOff=This session has autocommit off, so whatever Apply ran would join a transaction it did not start. Nothing was run. Run SET autocommit=1 in the console (it commits what is pending), then run the query again.",
    "JdbcApply_autocommitOffDriver=This connection has autocommit off, so whatever Apply ran would join a transaction it did not start. Nothing was run. Reconnect it, then run the query again.",
    "JdbcApply_noTransaction=This connection would not start a transaction ({0}), so a wrong statement could not be undone. Nothing was run.",
    "JdbcApply_connectionLost=This connection stopped answering before anything was run. Nothing was changed.",
    "JdbcApply_modeChanged=The session's sql_mode changed after this grid was loaded, and the statements were written for the old one. Nothing was run. Press Apply again to see them rewritten for the session as it is now.",
    "JdbcApply_modeUnread=The session's sql_mode could not be read, so DB Studio cannot tell how it reads the backslashes in these statements. Nothing was run.",
    "JdbcApply_notOneUpdate=Statement {0,number,0} of {1,number,0} does not read as one UPDATE in this session, so none of the statements was run.",
    "JdbcApply_ranAsMore=Statement {0,number,0} of {1,number,0} did not run as one UPDATE: the database ran more than one statement, or answered with rows.",
    "JdbcApply_manyRows=Statement {0,number,0} of {1,number,0} would have changed {2,number,0} rows. An edit may change exactly one.",
    // the same refusal on a table not known to have transactions, where it DID
    "JdbcApply_manyRowsKept=Statement {0,number,0} of {1,number,0} changed {2,number,0} rows. An edit may change exactly one.",
    // not "matched 0 rows": a count of 0 is all the server says, and a row that
    // matched and was left alone by a trigger answers the same (measured, PostgreSQL 16);
    // so does a row that row security lets the session read and not change (same server)
    "JdbcApply_zeroRows=Statement {0,number,0} of {1,number,0} changed no row, the server reported. The row has changed since the grid loaded, or a trigger or a rule on the table left it as it was, or the key as the grid shows it does not find the row (row security, or a key the grid cannot show exactly). Re-run the query and try again.",
    "JdbcApply_zeroRowsChanged=Statement {0,number,0} of {1,number,0} changed 0 rows. This connection counts only the rows whose values change (useAffectedRows=true), so the row has changed since the grid loaded, or it already holds this value, or the key as the grid shows it does not find the row (a key the grid cannot show exactly). Re-run the query and try again.",
    // {2} is the server's own warning; the Kept one is for a table that may not have been rolled back
    "JdbcApply_valueChanged=Statement {0,number,0} of {1,number,0} would have stored a different value from the one typed: the server would have changed it to fit the column ({2}).",
    "JdbcApply_valueChangedKept=Statement {0,number,0} of {1,number,0} stored a different value from the one typed: the server changed it to fit the column ({2}).",
    // fourth review: the row read back by its key before the commit. {2} the column, {3} what it holds
    "JdbcApply_readsBack=Statement {0,number,0} of {1,number,0} would have stored a different value from the one typed: {2} reads back as \"{3}\".",
    "JdbcApply_readsBackKept=Statement {0,number,0} of {1,number,0} stored a different value from the one typed: {2} reads back as \"{3}\".",
    "JdbcApply_rowUnread=The row that statement {0,number,0} of {1,number,0} changed could not be read back, so DB Studio cannot tell whether it holds what was typed.",
    // fifth review: the same row, read again when every statement had run. True of a table that
    // was rolled back and of one that was not; {2} the column, {3} what it held
    "JdbcApply_changedAgain=The value that statement {0,number,0} of {1,number,0} stored was changed again before the commit, by another statement or by a trigger: {2} read back as \"{3}\".",
    // PostgreSQL: a constraint put off to the commit. {0} what the server said
    "JdbcApply_deferredRefused=The database refused the change when it checked what it checks last, before the commit ({0}).",
    // {2} the column, {3} what was typed, {4} the labels it was declared with
    "JdbcApply_notALabel=Statement {0,number,0} of {1,number,0} puts \"{3}\" into {2}, which takes one of these values only: {4}. Nothing was run.",
    "JdbcApply_notLabels=Statement {0,number,0} of {1,number,0} puts \"{3}\" into {2}, which takes only these values, with commas between them: {4}. Nothing was run.",
    // 3.18: someone else stored a value in an edited cell after the grid loaded ({@link AsShown}).
    // {2} the column, {3} what the grid showed, {4} what the table holds
    "JdbcApply_changedSince=Statement {0,number,0} of {1,number,0} would overwrite a newer value: {2} was \"{3}\" when this grid loaded and is \"{4}\" now. Nothing was run. Run the query again to see the table as it is.",
    // MySQL and MariaDB print a FLOAT with six digits. {2} the column, {3} what the grid showed, {4} all of its digits
    "JdbcApply_moreDigits=Statement {0,number,0} of {1,number,0} was not run: {2} holds {4}, which the grid shows as \"{3}\", so DB Studio cannot tell whether it has changed since. Nothing was run. Change it with an UPDATE in the console.",
    "JdbcApply_warningsUnread=DB Studio could not read whether the server changed the value of statement {0,number,0} of {1,number,0} to fit the column.",
    // the four that carry the driver's own words close after them, so the
    // sentence joined on behind does not read as more of what the driver said
    "JdbcApply_failed=Statement {0,number,0} of {1,number,0} failed ({2}).",
    "JdbcApply_cancelled=Apply was cancelled at statement {0,number,0} of {1,number,0}.",
    "JdbcApply_commitFailed=The commit failed ({0}).",
    "JdbcApply_transactionLost=The transaction Apply began was ended before Apply ended it: by a statement that commits, or by something else using this connection.",
    "JdbcApply_rolledBack=Nothing was changed: the transaction was rolled back.",
    "JdbcApply_rolledBackByDatabase=Nothing was changed: the database rolled the transaction back itself.",
    // {0} the edited table, {1} its engine: the grid is read-only there, and this is the floor under it
    "JdbcApply_noTransactions={0} is stored by the {1} engine, which has no transactions: a newer value could be overwritten unseen, and an edit that failed could not be undone. Nothing was run. Change it with an UPDATE in the console.",
    // {0} the edited table: its engine was not read, or is not one known to have transactions
    "JdbcApply_undoUnknown=DB Studio could not confirm that {0} is stored by an engine that has transactions, so it cannot tell whether what had already run was undone. Re-run the query to see the table as it is.",
    "JdbcApply_rollbackFailed=The rollback failed ({0}).",
    "JdbcApply_cannotTell=DB Studio cannot tell whether anything was changed. Re-run the query to see the table as it is.",
    "JdbcApply_notRestored=The connection could not be put back into autocommit ({0}).",
    // 3.14, second review
    "JdbcApply_standingUnknown=DB Studio could not tell whether this session is inside a transaction or has autocommit off, and Apply will not commit or roll back work it may not have started. Nothing was run.",
    "JdbcApply_transactionUnread=The database stopped saying whether the transaction Apply began is still open, so Apply did not commit it.",
    "JdbcApply_transactionAborted=A statement that failed aborted the transaction Apply began, and the database would have answered a commit by rolling it back.",
    // {0} the setting's name, {1} its value, {2} the statement that puts it right
    "JdbcApply_clientCharset=This session''s {0} is {1}. DB Studio writes its statements as UTF-8, and a server reading them as anything else can read a different statement from the one shown. Nothing was run. Run {2} in the console, then run the query again.",
    "JdbcApply_clientCharsetUnread=This session''s {0} could not be read, so DB Studio cannot tell whether the server reads these statements as they are shown. Nothing was run.",
    // {0} the edited table, {1} the server's own words
    "JdbcApply_sideTableKept={0} was rolled back, so its rows are as they were. The server reported that a table without transactions was written as well, which a trigger can do, and that table may have kept what was written ({1})."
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
            boolean commit(Connection c) throws SQLException {
                c.commit();
                return true;
            }

            @Override
            boolean rollback(Connection c) throws SQLException {
                c.rollback();
                return true;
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
            boolean commit(Connection c) throws SQLException {
                return endedOne(c, "COMMIT");
            }

            @Override
            boolean rollback(Connection c) throws SQLException {
                return endedOne(c, "ROLLBACK");
            }

            /**
             * Sends the statement and reads what can be read of the
             * answer: outside a transaction PostgreSQL answers both with
             * success and the warning 25P01, "there is no transaction in
             * progress". False then: there was none of Apply's to end.
             */
            private boolean endedOne(Connection c, String statement) throws SQLException {
                try (Statement st = c.createStatement()) {
                    st.execute(statement);
                    for (SQLWarning w = st.getWarnings(); w != null; w = w.getNextWarning()) {
                        if (NO_ACTIVE_TRANSACTION.equals(w.getSQLState())) {
                            return false;
                        }
                    }
                    return true;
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
         *
         * <p>{@code IMMEDIATE}: Apply reads the edited rows before it
         * writes, and SQLite does not wait for another writer on behalf of
         * a transaction that has read; it fails at once. Taking the right
         * to write first waits as an UPDATE always did (measured in the
         * 3.18 review), and nobody can write between the reading and it.
         */
        SQLITE {
            @Override
            void begin(Connection c) throws SQLException {
                try (Statement st = c.createStatement()) {
                    st.execute("BEGIN IMMEDIATE");
                } catch (SQLException e) {
                    if (saysAlreadyOpen(e)) {
                        throw new AlreadyOpen();
                    }
                    throw e;
                }
            }

            @Override
            boolean commit(Connection c) throws SQLException {
                try (Statement st = c.createStatement()) {
                    st.execute("COMMIT"); // outside a transaction SQLite refuses it with an error
                }
                return true;
            }

            @Override
            boolean rollback(Connection c) throws SQLException {
                try (Statement st = c.createStatement()) {
                    st.execute("ROLLBACK");
                }
                return true;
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

        /**
         * Commits. False when the server said there was no transaction to
         * commit: Apply's had been ended by something else, and what
         * became of its statements is not known.
         */
        abstract boolean commit(Connection c) throws SQLException;

        /** Rolls back. False when the server said there was no transaction to roll back. */
        abstract boolean rollback(Connection c) throws SQLException;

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

        /** PostgreSQL's SQLSTATE for "there is no transaction in progress". */
        private static final String NO_ACTIVE_TRANSACTION = "25P01";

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
        AUTOCOMMIT_OFF,
        /**
         * Nobody would say. Not CLEAR: Apply ends the transaction it
         * finds itself in, and that may be someone's (second review of
         * 3.14).
         */
        UNKNOWN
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

            /**
             * A driver that reports no state is refused before anything
             * runs: whether Apply's transaction is still open, and still
             * good, could not be asked later either. Whether SOMEONE
             * ELSE's is open is not asked here at all: {@code BEGIN}
             * answers that itself, with the server's own warning.
             */
            @Override
            public Standing standing(Connection c) {
                Answer open = JdbcCore.driverTransactionOpen(c);
                return open.yes() ? Standing.IN_TRANSACTION : open.no() ? Standing.CLEAR : Standing.UNKNOWN;
            }

            @Override
            public Answer transactionFailed(Connection c) {
                return JdbcCore.driverTransactionFailed(c);
            }

            /** For this transaction only, and an error now is the one the commit would have had. */
            @Override
            public boolean runDeferred(Connection c, JdbcCore.CancelHook hook) throws SQLException {
                JdbcCore.executeEdit(c, "SET CONSTRAINTS ALL IMMEDIATE", hook);
                return true;
            }

            @Override
            public String clientCharsetRefusal(Connection c) {
                return charsetRefusal(SessionCharset.problem(c, false), SessionCharset.POSTGRES_REMEDY);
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
             *
             * <p>CLEAR takes an answer: autocommit read as on, and at
             * least one of the two saying "not in a transaction" with
             * the other not contradicting it. When neither will say, the
             * standing is UNKNOWN and nothing is run. Measured in the
             * second review with a {@code Connection}-only proxy in front
             * of MySQL 8.4 and the server's answer withheld: both were
             * read as "no", and Apply committed the person's open
             * {@code START TRANSACTION; UPDATE} with its own.
             */
            @Override
            public Standing standing(Connection c) {
                Answer autocommit = JdbcCore.mySqlAutocommit(c);
                if (autocommit.no()) {
                    return Standing.AUTOCOMMIT_OFF;
                }
                // between the two: this answer came back whole, and the questions
                // to the server below can fail, after which the driver says "in
                // a transaction" whatever is true (see driverTransactionOpen)
                Answer driver = autocommit.known() ? JdbcCore.driverTransactionOpen(c) : Answer.UNKNOWN;
                Answer server = JdbcCore.mySqlInTransaction(c);
                if (server.yes() || driver.yes()) {
                    return Standing.IN_TRANSACTION;
                }
                return autocommit.yes() && (server.no() || driver.no()) ? Standing.CLEAR : Standing.UNKNOWN;
            }

            @Override
            public String clientCharsetRefusal(Connection c) {
                return charsetRefusal(SessionCharset.problem(c, true), SessionCharset.MYSQL_REMEDY);
            }

            @Override
            public String autocommitOff() {
                return Bundle.JdbcApply_autocommitOff();
            }

            @Override
            public String inTransaction() {
                return Bundle.JdbcApply_inTransactionMySql();
            }

            @Override
            public JdbcCore.Stored stored(Connection c) {
                return JdbcCore.stored(c);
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
                return table == null ? JdbcCore.TableEngine.UNREAD : JdbcCore.tableEngine(c, table);
            }

            /**
             * With autocommit off, a transaction is open once a
             * transactional engine has been written to, and not before
             * (measured on both servers): so only a changed row of a
             * table the server calls transactional has to show one.
             */
            @Override
            public boolean mustBeOpen(boolean answered, boolean changedRow, JdbcCore.TableEngine engine) {
                return changedRow && engine != null && engine.transactional().yes();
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

        /**
         * What the session is in, before Apply begins. This default is
         * SQLite's, whose driver reports no state and needs none: its
         * {@code BEGIN} is refused inside a transaction, by the engine
         * itself, and that refusal is the answer ({@link Tx#SQLITE}). An
         * engine whose begin does not answer the question must override
         * this and say UNKNOWN when nobody will.
         */
        default Standing standing(Connection c) {
            return JdbcCore.driverTransactionOpen(c).yes() ? Standing.IN_TRANSACTION : Standing.CLEAR;
        }

        /**
         * YES when Apply's transaction has been aborted by a statement
         * that failed in it, so that a commit would be answered with a
         * rollback. NO on the engines that have no such state.
         */
        default Answer transactionFailed(Connection c) {
            return Answer.NO;
        }

        /**
         * The refusal for a session that does not read its statements as
         * UTF-8, or that would not say; null when it does, and on the
         * engines that have no such setting.
         */
        default String clientCharsetRefusal(Connection c) {
            return null;
        }

        /** The refusal for a session with autocommit off, with a remedy that works on this engine. */
        default String autocommitOff() {
            return Bundle.JdbcApply_autocommitOffDriver();
        }

        /** How the session reads its literals, right now. */
        default Literals literals(Connection c) {
            return new Literals(true, Boolean.TRUE, List.of(OneUpdate.Reading.SQLITE));
        }

        /** The refusal for a session inside someone else's transaction, with a remedy that works on this engine. */
        default String inTransaction() {
            return Bundle.JdbcApply_inTransaction();
        }

        /**
         * What the server says it did to the value of the statement just
         * run; "as written" on the engines that refuse a value that does
         * not fit instead of changing it (PostgreSQL), and on SQLite,
         * which stores what it is given.
         */
        default JdbcCore.Stored stored(Connection c) {
            return JdbcCore.Stored.AS_WRITTEN;
        }

        /**
         * The table's storage engine and whether it has transactions;
         * null on the engines where every table does. Never null for one
         * that could not be read: that is
         * {@link JdbcCore.TableEngine#UNREAD}.
         */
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

        /**
         * Makes what the engine keeps for the commit run now; false on an
         * engine that keeps nothing that could write a row. (SQLite puts
         * a foreign key off to the commit, and MySQL and MariaDB nothing;
         * a check that fails there fails the commit, and is reported so.)
         *
         * @throws SQLException when a constraint put off to the commit does not hold
         */
        default boolean runDeferred(Connection c, JdbcCore.CancelHook hook) throws SQLException {
            return false;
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
        /** Whether that transaction is still open could not be asked any more. */
        boolean unread;
        /** The last statement sent threw. */
        boolean lastFailed;
        /** A row was asked for by its key and is not there. */
        boolean rowMissing;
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
        return run(c, engine, table, statements, writtenForBackslashEscapes, hook, () -> false);
    }

    /**
     * The same run with this Apply's own Cancel.
     *
     * @param cancelled true once Cancel has been asked for this Apply;
     *                  never cleared here (see the class comment)
     */
    static Ran run(Connection c, DbEngine engine, TableInfo table, List<String> statements,
            boolean writtenForBackslashEscapes, JdbcCore.CancelHook hook, BooleanSupplier cancelled) {
        return run(c, engine, table, statements, List.of(), writtenForBackslashEscapes, hook, cancelled);
    }

    /**
     * The same run, with the question that goes with each statement
     * ({@link ReadBack}): asked when the statement has changed its one
     * row, and a row that does not hold what was typed is a refusal.
     *
     * @param readBacks in the order of the statements; shorter, or null
     *                  in places, where there is none to ask
     */
    static Ran run(Connection c, DbEngine engine, TableInfo table, List<String> statements, List<ReadBack> readBacks,
            boolean writtenForBackslashEscapes, JdbcCore.CancelHook hook, BooleanSupplier cancelled) {
        return run(c, Tx.of(engine), Probe.of(engine), table, statements, readBacks, writtenForBackslashEscapes,
                hook, cancelled);
    }

    static Ran run(Connection c, Tx tx, Probe probe, TableInfo table, List<String> statements,
            boolean writtenForBackslashEscapes, JdbcCore.CancelHook hook) {
        return run(c, tx, probe, table, statements, writtenForBackslashEscapes, hook, () -> false);
    }

    static Ran run(Connection c, Tx tx, Probe probe, TableInfo table, List<String> statements,
            boolean writtenForBackslashEscapes, JdbcCore.CancelHook hook, BooleanSupplier cancelled) {
        return run(c, tx, probe, table, statements, List.of(), writtenForBackslashEscapes, hook, cancelled);
    }

    static Ran run(Connection c, Tx tx, Probe probe, TableInfo table, List<String> statements,
            List<ReadBack> readBacks, boolean writtenForBackslashEscapes, JdbcCore.CancelHook hook,
            BooleanSupplier ticketCancelled) {
        // the hook's Cancel is the backend's, and one left over from an
        // earlier run is forgotten here; this Apply's own is not
        hook.arm();
        try {
            return runArmed(c, tx, probe, table, statements, readBacks, writtenForBackslashEscapes, hook,
                    () -> ticketCancelled.getAsBoolean() || hook.cancelRequested());
        } finally {
            hook.disarm();
        }
    }

    private static Ran runArmed(Connection c, Tx tx, Probe probe, TableInfo table, List<String> statements,
            List<ReadBack> readBacks, boolean writtenForBackslashEscapes, JdbcCore.CancelHook hook,
            BooleanSupplier cancelled) {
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
                return notRun(probe.inTransaction());
            }
            if (standing != Standing.CLEAR) {
                // nobody answered; a connection that died while idle answers
                // nothing either, and that has a truer sentence of its own
                if (!JdbcCore.alive(c)) {
                    return new Ran(ApplyOutcome.nothingChanged(Bundle.JdbcApply_connectionLost()), true);
                }
                return notRun(Bundle.JdbcApply_standingUnknown());
            }
            tx.begin(c);
        } catch (AlreadyOpen e) {
            return notRun(probe.inTransaction());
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
            } else if ((head = probe.clientCharsetRefusal(c)) != null) {
                // the reading below is of characters; the server reads bytes
                saysNothingRan = true;
            } else {
                // every statement is read before any of them is run
                for (int i = 0; head == null && i < total; i++) {
                    if (!isOneUpdate(statements.get(i), literals.readings())) {
                        head = Bundle.JdbcApply_notOneUpdate(i + 1, total);
                    }
                }
                for (int i = 0; head == null && i < total; i++) {
                    head = notALabel(c, table, at(readBacks, i), i + 1, total);
                    saysNothingRan = head != null;
                }
                // the last question before anything runs, and all of them before the first
                // statement: a trigger of Apply's own is not somebody else
                for (int i = 0; head == null && i < total; i++) {
                    head = changedSince(c, at(readBacks, i), i + 1, total, hook, cancelled, tally);
                    saysNothingRan = head != null && !tally.lastFailed && !tally.rowMissing;
                }
                // The engine last of all (3.24.0's review): from the look above on, the table
                // keeps its shape until the transaction ends. Asked before it, the answer
                // could be old: an ALTER by somebody else still copying is waited for BY the
                // look (measured on both servers: InnoDB when asked, MyISAM when written,
                // and a rollback that undid nothing). And asked twice, MySQL answers the
                // second time from the snapshot the first one opened.
                if (head == null) {
                    engine = probe.engine(c, table);
                    if (engine != null && engine.transactional().no()) {
                        head = Bundle.JdbcApply_noTransactions(table == null ? "" : table.name(), engine.name());
                        saysNothingRan = true;
                    }
                }
            }
            // "would have changed" is said only where what ran is known to be undone
            boolean mayBeKept = engine != null && !engine.transactional().yes();
            for (int i = 0; head == null && i < total; i++) {
                head = stopBefore(c, probe, cancelled, tally, engine, i + 1, total);
                if (head == null) {
                    head = runOne(c, probe, statements.get(i), at(readBacks, i), i + 1, total, hook, cancelled, tally,
                            mayBeKept);
                }
            }
            if (head == null) {
                head = stopBefore(c, probe, cancelled, tally, engine, total, total);
            }
            if (head == null) {
                head = lastLook(c, probe, readBacks, total, hook, cancelled, tally);
            }
            if (head == null) {
                // what the last look set off may have ended the transaction, and Cancel works until the commit
                head = stopBefore(c, probe, cancelled, tally, engine, total, total);
            }
            if (head == null) {
                commitTried = true;
                try {
                    if (tx.commit(c)) {
                        committed = true;
                    } else {
                        // the server had no transaction to commit: Apply's was
                        // ended by something else, and this is not "Applied"
                        tally.lost = true;
                        head = Bundle.JdbcApply_transactionLost();
                    }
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
                if (!commitTried && !tally.lost && !tally.unread && lost(c, probe, tally, engine)) {
                    tally.lost = true;
                    said.add(Bundle.JdbcApply_transactionLost());
                }
                String rollbackError = null;
                String sideTable = null;
                boolean rolledBackItself = false;
                boolean undoUnknown = engine != null && !engine.transactional().known();
                try {
                    clearWarnings(c);
                    if (!tx.rollback(c) && !commitTried && !tally.lost) {
                        // the server had no transaction to roll back, and no
                        // commit of Apply's ended it: something else did
                        tally.lost = true;
                        said.add(Bundle.JdbcApply_transactionLost());
                    }
                    String incomplete = tally.sent > 0 ? probe.incompleteRollback(c) : null;
                    if (incomplete != null && engine != null && engine.transactional().yes() && table != null) {
                        // the edited table HAS transactions, so the rollback did
                        // not fail for it: what the server is warning about is
                        // some other table, written by a trigger (measured, InnoDB
                        // with a trigger into MyISAM: "The rollback failed" was
                        // said of rows that were in fact rolled back)
                        sideTable = incomplete;
                    } else {
                        rollbackError = incomplete;
                    }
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
                    // a connection taken away while Apply was still asking: nothing had run to roll back
                    said.add(tally.sent == 0 && closed(c) ? Bundle.JdbcApply_connectionLost()
                            : Bundle.JdbcApply_rollbackFailed(rollbackError));
                }
                // unread with nothing sent is no doubt at all: nothing of Apply's ran
                if (tally.ranMore || tally.lost || (tally.unread && tally.sent > 0)) {
                    state = ApplyOutcome.State.CANNOT_TELL;
                    said.add(Bundle.JdbcApply_cannotTell());
                    suspect = true;
                } else if (sideTable != null) {
                    // What is known is said. The state stays NOTHING_CHANGED,
                    // which is true of the table the grid shows: its edits are
                    // kept and it still takes them. "Nothing was changed" is
                    // NOT said: something else may have been.
                    said.add(Bundle.JdbcApply_sideTableKept(table.name(), sideTable));
                } else if (undoUnknown && tally.sent > 0) {
                    state = ApplyOutcome.State.CANNOT_TELL;
                    said.add(Bundle.JdbcApply_undoUnknown(table == null ? "" : table.name()));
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
                if (!closed(c)) { // one that is gone has no autocommit to be left in, and its end is said by who ended it
                    said.add(Bundle.JdbcApply_notRestored(JdbcCore.message(e)));
                }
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
    private static String stopBefore(Connection c, Probe probe, BooleanSupplier cancelled, Tally tally,
            JdbcCore.TableEngine engine, int n, int total) {
        if (cancelled.getAsBoolean()) {
            return Bundle.JdbcApply_cancelled(n, total);
        }
        if (probe.mustBeOpen(tally.answered, tally.changedRow, engine)) {
            Answer open = probe.transactionOpen(c);
            if (open.no()) {
                tally.lost = true;
                return Bundle.JdbcApply_transactionLost();
            }
            if (!open.known()) {
                // asked and answered when Apply began, and not now: nothing
                // more is run into a transaction nobody can speak for
                tally.unread = true;
                return Bundle.JdbcApply_transactionUnread();
            }
        }
        // only a YES stops here: UNKNOWN is the answer of an engine whose
        // driver has no such state to report, and it was asked at the start
        if (probe.transactionFailed(c).yes()) {
            return Bundle.JdbcApply_transactionAborted();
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
    private static String runOne(Connection c, Probe probe, String statement, ReadBack readBack, int n, int total,
            JdbcCore.CancelHook hook, BooleanSupplier cancelled, Tally tally, boolean mayBeKept) {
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
            return cancelled.getAsBoolean() ? Bundle.JdbcApply_cancelled(n, total)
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
        if (ran.count() > 1) {
            return mayBeKept ? Bundle.JdbcApply_manyRowsKept(n, total, ran.count())
                    : Bundle.JdbcApply_manyRows(n, total, ran.count());
        }
        // the warnings first: the next query on this connection forgets them
        JdbcCore.Stored stored = probe.stored(c);
        ReadBack.Answered row = readBack == null
                ? new ReadBack.Answered(ReadBack.Verdict.SAME_AS_FAR_AS_JUDGED, "", "") : readBack.ask(c);
        if (row.verdict() == ReadBack.Verdict.SAME) {
            // Every edited cell holds what was typed. A warning is then about
            // something else the statement did: a generated column of the row,
            // or a table a trigger writes to (measured on both servers)
            return null;
        }
        if (stored.changed().yes()) {
            return mayBeKept ? Bundle.JdbcApply_valueChangedKept(n, total, stored.words())
                    : Bundle.JdbcApply_valueChanged(n, total, stored.words());
        }
        if (row.verdict() == ReadBack.Verdict.DIFFERENT) {
            return mayBeKept ? Bundle.JdbcApply_readsBackKept(n, total, row.column(), row.stored())
                    : Bundle.JdbcApply_readsBack(n, total, row.column(), row.stored());
        }
        if (row.verdict() == ReadBack.Verdict.UNREAD) {
            // a Cancel that missed its limit took the connection away under the question
            return cancelled.getAsBoolean() ? Bundle.JdbcApply_cancelled(n, total) : Bundle.JdbcApply_rowUnread(n, total);
        }
        if (stored.changed().known()) {
            return null;
        }
        return cancelled.getAsBoolean() ? Bundle.JdbcApply_cancelled(n, total) : Bundle.JdbcApply_warningsUnread(n, total);
    }

    /**
     * The refusal of an edit whose cell no longer holds what the grid
     * showed when it was typed, or whose row is gone, or null. The row
     * stays locked until the transaction ends, so what was asked is still
     * true when the statement runs. A table without transactions, where
     * nothing would be held, does not get this far.
     */
    private static String changedSince(Connection c, ReadBack readBack, int n, int total,
            JdbcCore.CancelHook hook, BooleanSupplier cancelled, Tally tally) {
        if (readBack == null || readBack.before() == null) {
            return null;
        }
        tally.lastFailed = false;
        try {
            if (cancelled.getAsBoolean()) {
                throw new SQLException("cancelled"); // between two questions; said as any Cancel is, below
            }
            AsShown.Change change = readBack.before().ask(c, hook);
            if (change == AsShown.NO_ROW) {
                tally.rowMissing = true;
                return Bundle.JdbcApply_zeroRows(n, total);
            }
            return change == null ? null
                    : change.moreDigits()
                    ? Bundle.JdbcApply_moreDigits(n, total, change.column(), change.was(), change.now())
                    : Bundle.JdbcApply_changedSince(n, total, change.column(), change.was(), change.now());
        } catch (SQLException | RuntimeException e) {
            tally.lastFailed = true; // it may have taken the transaction with it, like any statement
            return cancelled.getAsBoolean() ? Bundle.JdbcApply_cancelled(n, total)
                    : Bundle.JdbcApply_failed(n, total, JdbcCore.message(e));
        }
    }

    /**
     * Every row once more, when nothing but the commit is left: null when
     * each still holds what was typed, else the sentence that says which
     * does not.
     *
     * <p>A row read back after its own statement is not yet the row that
     * is committed. Measured in the fifth review: with a trigger that
     * allows one default address, two rows set to true were each true
     * when read, and the first was false at the commit; an
     * {@code ON UPDATE CASCADE} rewrote a cell typed one statement
     * earlier; and a PostgreSQL constraint trigger that is
     * {@code DEFERRABLE INITIALLY DEFERRED} runs at the commit itself.
     * "Applied" was said of all of them. So what waits for the commit is
     * made to run now ({@link Probe#runDeferred}), and then every row is
     * read again. A row whose key a cascade changed is not found by it,
     * and that is a refusal too.
     *
     * <p>With one statement and nothing deferred, nothing has run since
     * its row was read.
     */
    private static String lastLook(Connection c, Probe probe, List<ReadBack> readBacks, int total,
            JdbcCore.CancelHook hook, BooleanSupplier cancelled, Tally tally) {
        boolean ran;
        try {
            tally.lastFailed = false;
            ran = probe.runDeferred(c, hook);
        } catch (SQLException | RuntimeException e) {
            tally.lastFailed = true;
            return cancelled.getAsBoolean() ? Bundle.JdbcApply_cancelled(total, total)
                    : Bundle.JdbcApply_deferredRefused(JdbcCore.message(e));
        }
        for (int i = 0; (ran || total > 1) && i < total; i++) {
            ReadBack readBack = at(readBacks, i);
            if (readBack == null) {
                continue;
            }
            ReadBack.Answered row = readBack.ask(c);
            if (row.verdict() == ReadBack.Verdict.DIFFERENT) {
                return Bundle.JdbcApply_changedAgain(i + 1, total, row.column(), row.stored());
            }
            if (row.verdict() == ReadBack.Verdict.UNREAD) {
                return cancelled.getAsBoolean() ? Bundle.JdbcApply_cancelled(total, total)
                        : Bundle.JdbcApply_rowUnread(i + 1, total);
            }
        }
        return null;
    }

    private static ReadBack at(List<ReadBack> readBacks, int i) {
        return i < readBacks.size() ? readBacks.get(i) : null;
    }

    /**
     * The refusal of a text typed into an ENUM or a SET that is none of
     * the column's labels, or null. Asked before anything runs: MySQL and
     * MariaDB read a number there as the label's position, so {@code 2}
     * stores the second one without a word. Labels the server would not
     * say, or that were not understood, refuse nothing here; the row is
     * read back all the same.
     */
    private static String notALabel(Connection c, TableInfo table, ReadBack readBack, int n, int total) {
        if (readBack == null) {
            return null;
        }
        for (ReadBack.Cell cell : readBack.cells()) {
            if (!ReadBack.takesLabels(cell)) {
                continue;
            }
            List<String> labels = JdbcCore.labels(c, table, cell.column());
            if (labels != null && !ReadBack.isOfLabels(cell, labels)) {
                String all = ReadBack.listed(labels);
                String typed = ReadBack.cut(cell.typed());
                return cell.how() == ReadBack.How.LABEL
                        ? Bundle.JdbcApply_notALabel(n, total, cell.column(), typed, all)
                        : Bundle.JdbcApply_notLabels(n, total, cell.column(), typed, all);
            }
        }
        return null;
    }

    /** Apply's sentence for what stands between a session and UTF-8; null for null. */
    private static String charsetRefusal(SessionCharset problem, String remedy) {
        if (problem == null) {
            return null;
        }
        return problem.read() ? Bundle.JdbcApply_clientCharset(problem.setting(), problem.value(), remedy)
                : Bundle.JdbcApply_clientCharsetUnread(problem.setting());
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

    /** The driver's own word, with nothing asked of the server. */
    private static boolean closed(Connection c) {
        try {
            return c.isClosed();
        } catch (SQLException | RuntimeException e) {
            return false;
        }
    }

    private static Ran notRun(String message) {
        return new Ran(ApplyOutcome.nothingChanged(message), false);
    }
}
