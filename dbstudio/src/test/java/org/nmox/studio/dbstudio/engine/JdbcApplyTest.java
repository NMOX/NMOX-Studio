package org.nmox.studio.dbstudio.engine;

import java.lang.reflect.InvocationHandler;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.nmox.studio.dbstudio.model.DbEngine;
import org.nmox.studio.dbstudio.model.TableInfo;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Apply's rule, run for real: every statement changes exactly one row, or
 * nothing is changed (ledger 146). The database is a SQLite file, the
 * transactions are real ones, and what a refusal left behind is read back
 * through a SECOND connection, which sees only what was committed.
 *
 * <p>Both ways of holding the transaction are held to the same law: the
 * JDBC way the servers get (SQLite's driver honours it too) and the
 * statements SQLite itself gets. A fault a real database will not produce
 * on demand (a rollback that fails, a connection that will not leave
 * autocommit) is put in front of the real connection by a proxy that
 * changes that one call and passes every other one through.
 */
class JdbcApplyTest {

    private static final TableInfo ACCT = new TableInfo("", "", "acct", "TABLE");
    private static final JdbcCore.CancelHook HOOK = new JdbcCore.CancelHook();

    private static final String ONE_ROW = "UPDATE acct SET body = 'edited' WHERE id = 2;";
    /** The shape of every wrong-table edit 3.13.4 measured: a key that is not this table's key. */
    private static final String TWO_ROWS = "UPDATE acct SET body = 'edited' WHERE id = 1;";
    private static final String NO_ROW = "UPDATE acct SET body = 'edited' WHERE id = 99;";

    private static final String ROLLED_BACK = "Nothing was changed: the transaction was rolled back.";
    private static final String IN_TRANSACTION = "This session is already inside a transaction, or has autocommit"
            + " off. Apply commits its own change or rolls it back, and will do neither to work it did not start."
            + " Nothing was run. Commit or roll back in the console, then press Apply again.";

    private static final List<List<String>> SEEDED = List.of(
            List.of("1", "first"), List.of("1", "second"), List.of("2", "third"));

    private static String url(Path dir) {
        return "jdbc:sqlite:" + dir.resolve("apply.db");
    }

    /** A table with no key and two rows under one id: the statement an edit of "row 1" would be matches both. */
    private static Connection seeded(Path dir) throws SQLException {
        Connection c = DriverManager.getConnection(url(dir));
        try (Statement st = c.createStatement()) {
            st.execute("CREATE TABLE acct (id INTEGER, body TEXT)");
            st.execute("INSERT INTO acct VALUES (1, 'first'), (1, 'second'), (2, 'third')");
        }
        return c;
    }

    private static List<List<String>> rows(Connection c) throws SQLException {
        List<List<String>> rows = new ArrayList<>();
        try (Statement st = c.createStatement();
             ResultSet rs = st.executeQuery("SELECT id, body FROM acct ORDER BY rowid")) {
            while (rs.next()) {
                rows.add(List.of(rs.getString(1), rs.getString(2)));
            }
        }
        return rows;
    }

    /** What is in the file for anyone else: only what was committed. */
    private static List<List<String>> committed(Path dir) throws SQLException {
        try (Connection other = DriverManager.getConnection(url(dir))) {
            return rows(other);
        }
    }

    /** The connection is in autocommit and holds no transaction: a plain statement on it is seen by others at once. */
    private static void assertBackInAutocommit(Connection c, Path dir) throws SQLException {
        assertThat(c.getAutoCommit()).as("autocommit is back on").isTrue();
        try (Statement st = c.createStatement()) {
            st.execute("INSERT INTO acct VALUES (7, 'after')");
        }
        assertThat(committed(dir)).as("and a statement run after Apply is committed by itself")
                .contains(List.of("7", "after"));
        try (Statement st = c.createStatement()) {
            st.execute("DELETE FROM acct WHERE id = 7");
        }
    }

    private static JdbcApply.Ran apply(Connection c, JdbcApply.Tx tx, String... statements) {
        return JdbcApply.run(c, tx, JdbcApply.Probe.NONE, ACCT, List.of(statements), true, HOOK);
    }

    // ---- which engine gets what -------------------------------------

    @Test
    @DisplayName("SQLite's transaction is opened in SQL and the servers' through JDBC; only MySQL and MariaDB are asked MySQL's questions")
    void eachEngineGetsItsOwnTransactionAndQuestions() {
        assertThat(JdbcApply.Tx.of(DbEngine.SQLITE)).isSameAs(JdbcApply.Tx.SQLITE);
        assertThat(JdbcApply.Probe.of(DbEngine.SQLITE)).isSameAs(JdbcApply.Probe.NONE);
        assertThat(JdbcApply.Tx.of(DbEngine.POSTGRES)).isSameAs(JdbcApply.Tx.JDBC);
        assertThat(JdbcApply.Probe.of(DbEngine.POSTGRES)).isSameAs(JdbcApply.Probe.NONE);
        for (DbEngine family : List.of(DbEngine.MYSQL, DbEngine.MARIADB)) {
            assertThat(JdbcApply.Tx.of(family)).isSameAs(JdbcApply.Tx.JDBC);
            assertThat(JdbcApply.Probe.of(family)).isSameAs(JdbcApply.Probe.MYSQL_FAMILY);
        }
    }

    @ParameterizedTest
    @EnumSource(JdbcApply.Tx.class)
    @DisplayName("MySQL's questions really go to the session: one that will not say its sql_mode is not trusted to escape, and gets nothing run")
    void aSessionThatWillNotSayItsModeIsNotTrusted(JdbcApply.Tx tx, @TempDir Path dir) throws SQLException {
        // SQLite has no @@SESSION.sql_mode, which is as close as a test without a server gets
        // to a session whose mode cannot be read; MySqlFamilyLive asks a real one
        try (Connection c = seeded(dir)) {
            JdbcApply.Ran ran = JdbcApply.run(c, tx, JdbcApply.Probe.MYSQL_FAMILY, ACCT,
                    List.of("UPDATE acct SET body = 'C:\\\\' WHERE id = 2;"), true, HOOK);

            assertThat(ran.outcome().state()).isEqualTo(ApplyOutcome.State.REWRITE_NEEDED);
            assertThat(committed(dir)).isEqualTo(SEEDED);
            assertBackInAutocommit(c, dir);

            // and its other two questions are quiet where there is nothing to answer
            assertThat(JdbcApply.run(c, tx, JdbcApply.Probe.MYSQL_FAMILY, ACCT, List.of(TWO_ROWS), true, HOOK)
                    .outcome()).isEqualTo(ApplyOutcome.nothingChanged("Statement 1 of 1 would have changed 2 rows."
                    + " An edit may change exactly one. Nothing was changed: the transaction was rolled back."));
            assertThat(committed(dir)).isEqualTo(SEEDED);
        }
    }

    @Test
    @DisplayName("what a MySQL-family session answers about the table's engine, and about its rollback, reaches the refusal")
    void mySqlsAnswersReachTheRule(@TempDir Path dir) throws SQLException {
        String myisam = "CREATE TABLE `acct` (\n  `id` int(11) DEFAULT NULL\n) ENGINE=MyISAM DEFAULT CHARSET=utf8mb4";
        try (Connection sqlite = seeded(dir)) {
            // statements written for "no escapes", so the mode is not asked of a SQLite that has none
            Connection saysMyIsam = JdbcCoreTest.answeringAsMySql(sqlite, myisam, "NO", new ArrayList<>());
            ApplyOutcome onMyIsam = JdbcApply.run(saysMyIsam, JdbcApply.Tx.SQLITE, JdbcApply.Probe.MYSQL_FAMILY,
                    ACCT, List.of(TWO_ROWS), false, HOOK).outcome();
            assertThat(onMyIsam).isEqualTo(new ApplyOutcome(ApplyOutcome.State.NOT_UNDONE,
                    "Statement 1 of 1 would have changed 2 rows. An edit may change exactly one."
                    + " What had already run could not be undone: acct is stored by the MyISAM engine, which has"
                    + " no transactions. Re-run the query to see the table as it is."));

            Connection warns = faulty(sqlite, new Fault() {
                @Override
                public Object connection(Method method, Object[] args) {
                    return method.getName().equals("getWarnings") ? new java.sql.SQLWarning(
                            "Some non-transactional changed tables couldn't be rolled back", "HY000", 1196) : PASS;
                }
            });
            ApplyOutcome warned = JdbcApply.run(warns, JdbcApply.Tx.SQLITE, JdbcApply.Probe.MYSQL_FAMILY,
                    ACCT, List.of(TWO_ROWS), false, HOOK).outcome();
            assertThat(warned).isEqualTo(new ApplyOutcome(ApplyOutcome.State.NOT_UNDONE,
                    "Statement 1 of 1 would have changed 2 rows. An edit may change exactly one."
                    + " The rollback failed (Some non-transactional changed tables couldn't be rolled back)."
                    + " DB Studio cannot tell whether anything was changed."
                    + " Re-run the query to see the table as it is."));
        }
    }

    // ---- the rule ---------------------------------------------------

    @ParameterizedTest
    @EnumSource(JdbcApply.Tx.class)
    @DisplayName("a statement that changes exactly one row is committed, and the connection is back in autocommit")
    void exactlyOneRowIsCommitted(JdbcApply.Tx tx, @TempDir Path dir) throws SQLException {
        try (Connection c = seeded(dir)) {
            JdbcApply.Ran ran = apply(c, tx, ONE_ROW);

            assertThat(ran.outcome()).isEqualTo(new ApplyOutcome(ApplyOutcome.State.APPLIED, ""));
            assertThat(ran.outcome().applied()).isTrue();
            assertThat(ran.connectionSuspect()).isFalse();
            assertThat(committed(dir)).as("another connection sees the edit: it was committed")
                    .containsExactly(List.of("1", "first"), List.of("1", "second"), List.of("2", "edited"));
            assertBackInAutocommit(c, dir);
        }
    }

    @ParameterizedTest
    @EnumSource(JdbcApply.Tx.class)
    @DisplayName("a statement that would change two rows is refused in words, both rows stand, and the connection is back in autocommit")
    void aStatementThatWouldChangeTwoRowsChangesNone(JdbcApply.Tx tx, @TempDir Path dir) throws SQLException {
        try (Connection c = seeded(dir)) {
            JdbcApply.Ran ran = apply(c, tx, TWO_ROWS);

            assertThat(ran.outcome().applied()).isFalse();
            assertThat(ran.outcome().state()).isEqualTo(ApplyOutcome.State.NOTHING_CHANGED);
            assertThat(ran.outcome().message()).isEqualTo("Statement 1 of 1 would have changed 2 rows."
                    + " An edit may change exactly one. " + ROLLED_BACK);
            assertThat(rows(c)).as("both rows stand, as this connection reads them").isEqualTo(SEEDED);
            assertThat(committed(dir)).as("and as any other connection does").isEqualTo(SEEDED);
            assertThat(ran.connectionSuspect()).isFalse();
            assertBackInAutocommit(c, dir);
        }
    }

    @ParameterizedTest
    @EnumSource(JdbcApply.Tx.class)
    @DisplayName("a statement that matches no row is refused with its own words: the row changed underneath")
    void zeroRowsIsARefusal(JdbcApply.Tx tx, @TempDir Path dir) throws SQLException {
        try (Connection c = seeded(dir)) {
            JdbcApply.Ran ran = apply(c, tx, NO_ROW);

            assertThat(ran.outcome().state()).isEqualTo(ApplyOutcome.State.NOTHING_CHANGED);
            assertThat(ran.outcome().message()).isEqualTo("Statement 1 of 1 matched 0 rows: the row may have"
                    + " changed since the grid loaded. Re-run the query and try again. " + ROLLED_BACK);
            assertThat(committed(dir)).isEqualTo(SEEDED);
            assertBackInAutocommit(c, dir);
        }
    }

    @ParameterizedTest
    @EnumSource(JdbcApply.Tx.class)
    @DisplayName("a statement the database rejects is rolled back, said in the database's words, and the connection stays usable")
    void aStatementThatFailsRollsBack(JdbcApply.Tx tx, @TempDir Path dir) throws SQLException {
        try (Connection c = seeded(dir)) {
            JdbcApply.Ran ran = apply(c, tx, ONE_ROW, "UPDATE nowhere SET body = 'x' WHERE id = 1;");

            assertThat(ran.outcome().state()).isEqualTo(ApplyOutcome.State.NOTHING_CHANGED);
            assertThat(ran.outcome().message()).startsWith("Statement 2 of 2 failed (")
                    .contains("nowhere").endsWith("). " + ROLLED_BACK);
            assertThat(committed(dir)).as("the first statement's row went back with it").isEqualTo(SEEDED);
            assertBackInAutocommit(c, dir);
        }
    }

    @ParameterizedTest
    @EnumSource(JdbcApply.Tx.class)
    @DisplayName("a batch is all or nothing: one statement that would change two rows undoes the good ones around it")
    void aBatchWithOneBadStatementChangesNothing(JdbcApply.Tx tx, @TempDir Path dir) throws SQLException {
        try (Connection c = seeded(dir)) {
            JdbcApply.Ran ran = apply(c, tx, ONE_ROW, TWO_ROWS, ONE_ROW);

            assertThat(ran.outcome().state()).isEqualTo(ApplyOutcome.State.NOTHING_CHANGED);
            assertThat(ran.outcome().message()).isEqualTo("Statement 2 of 3 would have changed 2 rows."
                    + " An edit may change exactly one. " + ROLLED_BACK);
            assertThat(committed(dir)).as("row 2 was changed by the first statement and is back").isEqualTo(SEEDED);
            assertThat(rows(c)).isEqualTo(SEEDED);
            assertBackInAutocommit(c, dir);
        }
    }

    @ParameterizedTest
    @EnumSource(JdbcApply.Tx.class)
    @DisplayName("a batch whose statements each change one row is committed whole")
    void aGoodBatchIsCommittedWhole(JdbcApply.Tx tx, @TempDir Path dir) throws SQLException {
        try (Connection c = seeded(dir)) {
            JdbcApply.Ran ran = apply(c, tx, ONE_ROW, "UPDATE acct SET body = 'one' WHERE body = 'first';");

            assertThat(ran.outcome()).isEqualTo(new ApplyOutcome(ApplyOutcome.State.APPLIED, ""));
            assertThat(committed(dir)).containsExactly(
                    List.of("1", "one"), List.of("1", "second"), List.of("2", "edited"));
        }
    }

    // ---- what a count means ----------------------------------------

    @ParameterizedTest
    @EnumSource(JdbcApply.Tx.class)
    @DisplayName("rows a trigger writes elsewhere are not counted: one edited row is still exactly one")
    void aTriggerThatWritesElsewhereIsStillOneRow(JdbcApply.Tx tx, @TempDir Path dir) throws SQLException {
        try (Connection c = seeded(dir)) {
            try (Statement st = c.createStatement()) {
                st.execute("CREATE TABLE audit (note TEXT)");
                st.execute("CREATE TRIGGER acct_audit AFTER UPDATE ON acct BEGIN"
                        + " INSERT INTO audit VALUES ('a'); INSERT INTO audit VALUES ('b'); END");
            }

            assertThat(apply(c, tx, ONE_ROW).outcome().applied())
                    .as("executeUpdate answers 3 here on sqlite-jdbc 3.55; the UPDATE changed 1").isTrue();
            assertThat(committed(dir)).contains(List.of("2", "edited"));
        }
    }

    @ParameterizedTest
    @EnumSource(JdbcApply.Tx.class)
    @DisplayName("text that reads as two statements is refused before any of it runs")
    void textThatReadsAsTwoStatementsIsRefused(JdbcApply.Tx tx, @TempDir Path dir) throws SQLException {
        try (Connection c = seeded(dir)) {
            JdbcApply.Ran ran = apply(c, tx, "UPDATE acct SET body = 'x' WHERE id = 2; DELETE FROM acct;");

            assertThat(ran.outcome().state()).isEqualTo(ApplyOutcome.State.NOTHING_CHANGED);
            assertThat(ran.outcome().message()).isEqualTo("Statement 1 of 1 is not one UPDATE: it reads as more"
                    + " than one statement, or the database answered it with rows. " + ROLLED_BACK);
            assertThat(committed(dir)).isEqualTo(SEEDED);
            assertBackInAutocommit(c, dir);
        }
    }

    @Test
    @DisplayName("a statement the driver ran as two (a second result is waiting) is refused and rolled back, whatever the first count was")
    void aSecondResultFromTheDriverIsRefused(@TempDir Path dir) throws SQLException {
        try (Connection real = seeded(dir)) {
            // pgJDBC's shape for "UPDATE …; DELETE …": the first count, then another result
            Connection c = faulty(real, new Fault() {
                @Override
                public Object statement(Method method, Object[] args) {
                    return method.getName().equals("getMoreResults") ? Boolean.TRUE : PASS;
                }
            });

            JdbcApply.Ran ran = apply(c, JdbcApply.Tx.JDBC, ONE_ROW);

            assertThat(ran.outcome().state()).isEqualTo(ApplyOutcome.State.NOTHING_CHANGED);
            assertThat(ran.outcome().message()).startsWith("Statement 1 of 1 is not one UPDATE").endsWith(ROLLED_BACK);
            assertThat(committed(dir)).as("the one row it did change went back").isEqualTo(SEEDED);
        }
    }

    @ParameterizedTest
    @EnumSource(JdbcApply.Tx.class)
    @DisplayName("a statement the database answers with rows is not an UPDATE and is refused")
    void anAnswerOfRowsIsRefused(JdbcApply.Tx tx, @TempDir Path dir) throws SQLException {
        try (Connection c = seeded(dir)) {
            JdbcApply.Ran ran = apply(c, tx, "SELECT * FROM acct;");

            assertThat(ran.outcome().state()).isEqualTo(ApplyOutcome.State.NOTHING_CHANGED);
            assertThat(ran.outcome().message()).startsWith("Statement 1 of 1 is not one UPDATE");
            assertBackInAutocommit(c, dir);
        }
    }

    // ---- whose transaction -----------------------------------------

    @Test
    @DisplayName("a connection found with autocommit off gets nothing run, and its pending work is neither committed nor rolled back")
    void aConnectionWithAutocommitOffGetsNothingRun(@TempDir Path dir) throws SQLException {
        try (Connection c = seeded(dir)) {
            c.setAutoCommit(false);
            try (Statement st = c.createStatement()) {
                st.execute("UPDATE acct SET body = 'pending' WHERE id = 2");
            }

            JdbcApply.Ran ran = apply(c, JdbcApply.Tx.JDBC, ONE_ROW);

            assertThat(ran.outcome()).isEqualTo(ApplyOutcome.nothingChanged(IN_TRANSACTION));
            assertThat(c.getAutoCommit()).as("left as it was found").isFalse();
            assertThat(committed(dir)).as("the pending work was not committed").isEqualTo(SEEDED);
            assertThat(rows(c)).as("and not rolled back").contains(List.of("2", "pending"));
            c.rollback();
            assertThat(rows(c)).as("it is still its owner's to end").isEqualTo(SEEDED);
        }
    }

    @Test
    @DisplayName("SQLite: after a BEGIN typed into the console, Apply runs nothing and the typed transaction is still open and still the user's")
    void aTypedBeginIsNotApplysToEnd(@TempDir Path dir) throws SQLException {
        try (Connection c = seeded(dir)) {
            try (Statement st = c.createStatement()) {
                st.execute("BEGIN");
                st.execute("UPDATE acct SET body = 'typed' WHERE id = 2");
            }

            JdbcApply.Ran ran = apply(c, JdbcApply.Tx.SQLITE, ONE_ROW);

            assertThat(ran.outcome()).isEqualTo(ApplyOutcome.nothingChanged(IN_TRANSACTION));
            assertThat(c.getAutoCommit()).as("the driver's flag was never touched").isTrue();
            assertThat(committed(dir)).as("the typed work was not committed").isEqualTo(SEEDED);
            assertThat(rows(c)).as("and not rolled back").contains(List.of("2", "typed"));
            try (Statement st = c.createStatement()) {
                st.execute("ROLLBACK"); // throws if Apply had ended the transaction either way
            }
            assertThat(rows(c)).isEqualTo(SEEDED);
        }
    }

    @Test
    @DisplayName("a driver that knows the session is inside a typed transaction (pgJDBC's state, MariaDB's status bit) gets nothing run")
    void aTransactionTheDriverKnowsOfIsNotApplysToEnd(@TempDir Path dir) throws SQLException {
        try (Connection real = seeded(dir)) {
            Connection c = DriverTransactionStateTest.pgShaped(real, "OPEN");

            JdbcApply.Ran ran = apply(c, JdbcApply.Tx.JDBC, ONE_ROW);

            assertThat(ran.outcome()).isEqualTo(ApplyOutcome.nothingChanged(IN_TRANSACTION));
            assertThat(real.getAutoCommit()).as("autocommit was not touched").isTrue();
            assertThat(committed(dir)).isEqualTo(SEEDED);
        }
    }

    @Test
    @DisplayName("a connection that will not leave autocommit gets no statement, and the refusal says it could not have been undone")
    void aConnectionThatWillNotLeaveAutocommitGetsNoStatement(@TempDir Path dir) throws SQLException {
        try (Connection real = seeded(dir)) {
            AtomicInteger statements = new AtomicInteger();
            Connection ignores = faulty(real, new Fault() {
                @Override
                public Object connection(Method method, Object[] args) {
                    if (method.getName().equals("createStatement")) {
                        statements.incrementAndGet();
                    }
                    return method.getName().equals("setAutoCommit") ? null : PASS; // accepted and ignored
                }
            });

            assertThat(apply(ignores, JdbcApply.Tx.JDBC, TWO_ROWS).outcome()).isEqualTo(ApplyOutcome.nothingChanged(
                    "This connection would not start a transaction (getAutoCommit() = true), so a wrong statement"
                    + " could not be undone. Nothing was run."));
            assertThat(statements).as("no statement was created, let alone run").hasValue(0);

            Connection refuses = faulty(real, new Fault() {
                @Override
                public Object connection(Method method, Object[] args) throws SQLException {
                    if (method.getName().equals("setAutoCommit") && Boolean.FALSE.equals(args[0])) {
                        throw new SQLException("read-only replica");
                    }
                    return PASS;
                }
            });
            assertThat(apply(refuses, JdbcApply.Tx.JDBC, TWO_ROWS).outcome().message()).isEqualTo(
                    "This connection would not start a transaction (read-only replica), so a wrong statement"
                    + " could not be undone. Nothing was run.");
            assertThat(committed(dir)).isEqualTo(SEEDED);
            assertThat(real.getAutoCommit()).isTrue();
        }
    }

    // ---- what is not pretended -------------------------------------

    @Test
    @DisplayName("JDBC: when the rollback fails, the message says nobody can tell what changed, and autocommit is NOT turned on over the pending rows")
    void aFailedRollbackIsSaidAndNothingIsCommitted(@TempDir Path dir) throws SQLException {
        List<Object> autocommitCalls = new ArrayList<>();
        try (Connection real = seeded(dir)) {
            Connection c = faulty(real, new Fault() {
                @Override
                public Object connection(Method method, Object[] args) throws SQLException {
                    if (method.getName().equals("rollback")) {
                        throw new SQLException("the link went down");
                    }
                    if (method.getName().equals("setAutoCommit")) {
                        autocommitCalls.add(args[0]);
                    }
                    return PASS;
                }
            });

            JdbcApply.Ran ran = apply(c, JdbcApply.Tx.JDBC, TWO_ROWS);

            assertThat(ran.outcome().state()).as("never NOTHING_CHANGED: that is not known")
                    .isEqualTo(ApplyOutcome.State.NOT_UNDONE);
            assertThat(ran.outcome().message()).isEqualTo("Statement 1 of 1 would have changed 2 rows."
                    + " An edit may change exactly one. The rollback failed (the link went down)."
                    + " DB Studio cannot tell whether anything was changed."
                    + " Re-run the query to see the table as it is.");
            assertThat(ran.outcome().message()).doesNotContain("Nothing was changed");
            assertThat(ran.connectionSuspect()).as("the owner of the connection is told to close it").isTrue();
            assertThat(autocommitCalls).as("turning autocommit on would have committed both rows")
                    .containsExactly(false);
        }
        assertThat(committed(dir)).as("closed instead, the two rows were never committed").isEqualTo(SEEDED);
    }

    @Test
    @DisplayName("SQLite: when ROLLBACK fails, the same is said, and closing the connection leaves the rows as they were")
    void aFailedRollbackStatementIsSaid(@TempDir Path dir) throws SQLException {
        try (Connection real = seeded(dir)) {
            Connection c = faulty(real, new Fault() {
                @Override
                public Object statement(Method method, Object[] args) throws SQLException {
                    if (method.getName().equals("execute") && "ROLLBACK".equals(args[0])) {
                        throw new SQLException("disk I/O error");
                    }
                    return PASS;
                }
            });

            JdbcApply.Ran ran = apply(c, JdbcApply.Tx.SQLITE, TWO_ROWS);

            assertThat(ran.outcome().state()).isEqualTo(ApplyOutcome.State.NOT_UNDONE);
            assertThat(ran.outcome().message()).contains("The rollback failed (disk I/O error).")
                    .endsWith("DB Studio cannot tell whether anything was changed."
                            + " Re-run the query to see the table as it is.")
                    .doesNotContain("Nothing was changed");
            assertThat(ran.connectionSuspect()).isTrue();
        }
        assertThat(committed(dir)).isEqualTo(SEEDED);
    }

    @Test
    @DisplayName("a rollback that fails before any statement was sent is reported, and nothing is claimed either way beyond what is known")
    void aFailedRollbackWithNothingSentIsStillReported(@TempDir Path dir) throws SQLException {
        try (Connection real = seeded(dir)) {
            Connection c = faulty(real, new Fault() {
                @Override
                public Object connection(Method method, Object[] args) throws SQLException {
                    if (method.getName().equals("rollback")) {
                        throw new SQLException("the link went down");
                    }
                    return PASS;
                }
            });

            JdbcApply.Ran ran = apply(c, JdbcApply.Tx.JDBC, "UPDATE acct SET body = 'x' WHERE id = 2; DELETE FROM acct;");

            assertThat(ran.outcome().state()).as("nothing was sent, so nothing was changed")
                    .isEqualTo(ApplyOutcome.State.NOTHING_CHANGED);
            assertThat(ran.outcome().message()).endsWith("The rollback failed (the link went down).");
            assertThat(ran.connectionSuspect()).isTrue();
        }
    }

    @Test
    @DisplayName("a connection that will not go back to autocommit is reported after a refusal and after a commit, and flagged to its owner")
    void autocommitThatWillNotComeBackIsSaid(@TempDir Path dir) throws SQLException {
        try (Connection real = seeded(dir)) {
            Connection c = faulty(real, new Fault() {
                @Override
                public Object connection(Method method, Object[] args) throws SQLException {
                    if (method.getName().equals("setAutoCommit") && Boolean.TRUE.equals(args[0])) {
                        throw new SQLException("server has gone away");
                    }
                    return PASS;
                }
            });

            JdbcApply.Ran refused = apply(c, JdbcApply.Tx.JDBC, TWO_ROWS);
            assertThat(refused.outcome().state()).as("the rollback itself went through")
                    .isEqualTo(ApplyOutcome.State.NOTHING_CHANGED);
            assertThat(refused.outcome().message()).endsWith(ROLLED_BACK
                    + " The connection could not be put back into autocommit (server has gone away).");
            assertThat(refused.connectionSuspect()).isTrue();
            real.setAutoCommit(true);

            JdbcApply.Ran applied = apply(c, JdbcApply.Tx.JDBC, ONE_ROW);
            assertThat(applied.outcome()).isEqualTo(new ApplyOutcome(ApplyOutcome.State.APPLIED,
                    "The connection could not be put back into autocommit (server has gone away)."));
            assertThat(applied.connectionSuspect()).isTrue();
        }
        assertThat(committed(dir)).contains(List.of("2", "edited"));
    }

    @Test
    @DisplayName("a commit that fails is said, rolled back, and leaves nothing changed")
    void aCommitThatFailsIsSaidAndRolledBack(@TempDir Path dir) throws SQLException {
        try (Connection real = seeded(dir)) {
            Connection c = faulty(real, new Fault() {
                @Override
                public Object connection(Method method, Object[] args) throws SQLException {
                    if (method.getName().equals("commit")) {
                        throw new SQLException("could not serialize access");
                    }
                    return PASS;
                }
            });

            JdbcApply.Ran ran = apply(c, JdbcApply.Tx.JDBC, ONE_ROW);

            assertThat(ran.outcome()).isEqualTo(ApplyOutcome.nothingChanged(
                    "The commit failed (could not serialize access). " + ROLLED_BACK));
            assertThat(committed(dir)).isEqualTo(SEEDED);
            assertBackInAutocommit(real, dir);
        }
    }

    @ParameterizedTest
    @EnumSource(JdbcApply.Tx.class)
    @DisplayName("on a table whose engine has no transactions, a refused statement is reported as changed and not undone, never as nothing changed")
    void aTableWithoutTransactionsIsNotCalledUnchanged(JdbcApply.Tx tx, @TempDir Path dir) throws SQLException {
        JdbcApply.Probe myIsam = new JdbcApply.Probe() {
            @Override
            public String engineWithoutTransactions(Connection c, TableInfo table) {
                return "MyISAM";
            }
        };
        try (Connection c = seeded(dir)) {
            JdbcApply.Ran ran = JdbcApply.run(c, tx, myIsam, ACCT, List.of(TWO_ROWS), true, HOOK);

            assertThat(ran.outcome().state()).isEqualTo(ApplyOutcome.State.NOT_UNDONE);
            assertThat(ran.outcome().message()).isEqualTo("Statement 1 of 1 would have changed 2 rows."
                    + " An edit may change exactly one. What had already run could not be undone: acct is stored"
                    + " by the MyISAM engine, which has no transactions. Re-run the query to see the table as it is.");

            JdbcApply.Ran noRow = JdbcApply.run(c, tx, myIsam, ACCT, List.of(NO_ROW), true, HOOK);
            assertThat(noRow.outcome().state()).as("a statement that matched nothing changed nothing, on any engine")
                    .isEqualTo(ApplyOutcome.State.NOTHING_CHANGED);

            assertThat(JdbcApply.run(c, tx, myIsam, ACCT, List.of(ONE_ROW), true, HOOK).outcome().applied())
                    .as("and such a table is still edited, as it always was").isTrue();
        }
    }

    @Test
    @DisplayName("the server's own warning that a rollback left changes behind is believed over the rollback's return")
    void theServersWarningAfterARollbackIsBelieved(@TempDir Path dir) throws SQLException {
        JdbcApply.Probe warns = new JdbcApply.Probe() {
            @Override
            public String incompleteRollback(Connection c) {
                return "Some non-transactional changed tables couldn't be rolled back";
            }
        };
        try (Connection c = seeded(dir)) {
            JdbcApply.Ran ran = JdbcApply.run(c, JdbcApply.Tx.JDBC, warns, ACCT, List.of(TWO_ROWS), true, HOOK);

            assertThat(ran.outcome().state()).isEqualTo(ApplyOutcome.State.NOT_UNDONE);
            assertThat(ran.outcome().message()).isEqualTo("Statement 1 of 1 would have changed 2 rows."
                    + " An edit may change exactly one. The rollback failed (Some non-transactional changed tables"
                    + " couldn't be rolled back). DB Studio cannot tell whether anything was changed."
                    + " Re-run the query to see the table as it is.");
            assertThat(ran.connectionSuspect()).as("the rollback call itself returned: the transaction is over").isFalse();
            assertThat(c.getAutoCommit()).isTrue();
        }
    }

    // ---- the backslash mode ----------------------------------------

    @ParameterizedTest
    @EnumSource(JdbcApply.Tx.class)
    @DisplayName("a session that stopped escaping backslashes since the grid was armed gets nothing run: the mode is read again, inside the transaction")
    void aModeThatCrossedGetsNothingRun(JdbcApply.Tx tx, @TempDir Path dir) throws SQLException {
        List<Boolean> autocommitWhenAsked = new ArrayList<>();
        JdbcApply.Probe noEscapesNow = new JdbcApply.Probe() {
            @Override
            public boolean backslashEscapes(Connection c) {
                try {
                    autocommitWhenAsked.add(c.getAutoCommit());
                } catch (SQLException e) {
                    throw new IllegalStateException(e);
                }
                return false;
            }
        };
        String withBackslash = "UPDATE acct SET body = 'C:\\\\' WHERE id = 2;";
        try (Connection c = seeded(dir)) {
            JdbcApply.Ran ran = JdbcApply.run(c, tx, noEscapesNow, ACCT, List.of(ONE_ROW, withBackslash), true, HOOK);

            assertThat(ran.outcome()).isEqualTo(new ApplyOutcome(ApplyOutcome.State.REWRITE_NEEDED,
                    "The session's sql_mode changed after this grid was loaded, and the statements were written"
                    + " for the old one. Nothing was run. Press Apply again to see them rewritten for the session"
                    + " as it is now."));
            assertThat(autocommitWhenAsked).as("asked once").hasSize(1);
            if (tx == JdbcApply.Tx.JDBC) {
                assertThat(autocommitWhenAsked).as("and inside Apply's transaction").containsExactly(false);
            }
            assertThat(committed(dir)).as("not even the statement without a backslash ran").isEqualTo(SEEDED);
            assertBackInAutocommit(c, dir);

            // written for "no escapes": right under either reading, so the mode is not asked
            autocommitWhenAsked.clear();
            assertThat(JdbcApply.run(c, tx, noEscapesNow, ACCT, List.of(withBackslash), false, HOOK)
                    .outcome().applied()).isTrue();
            // no backslash anywhere: both ways of writing give the same text
            assertThat(JdbcApply.run(c, tx, noEscapesNow, ACCT,
                    List.of("UPDATE acct SET body = 'plain' WHERE id = 2;"), true, HOOK).outcome().applied()).isTrue();
            assertThat(autocommitWhenAsked).as("neither asked the session anything").isEmpty();
        }
    }

    @Test
    @DisplayName("a session that still escapes backslashes runs the statement it was shown")
    void aModeThatHeldRuns(@TempDir Path dir) throws SQLException {
        try (Connection c = seeded(dir)) {
            JdbcApply.Ran ran = JdbcApply.run(c, JdbcApply.Tx.JDBC, JdbcApply.Probe.NONE, ACCT,
                    List.of("UPDATE acct SET body = 'C:\\\\' WHERE id = 2;"), true, HOOK);

            assertThat(ran.outcome().applied()).isTrue();
            assertThat(committed(dir)).as("SQLite keeps both backslashes: the text ran as shown")
                    .contains(List.of("2", "C:\\\\"));
        }
    }

    // ---- a fault in front of a real connection ----------------------

    /** Changes one call; {@link #PASS} lets the real object answer. */
    interface Fault {
        Object PASS = new Object();

        default Object connection(Method method, Object[] args) throws SQLException {
            return PASS;
        }

        default Object statement(Method method, Object[] args) throws SQLException {
            return PASS;
        }
    }

    static Connection faulty(Connection real, Fault fault) {
        InvocationHandler handler = (proxy, method, args) -> {
            Object answer = fault.connection(method, args);
            if (answer != Fault.PASS) {
                return answer;
            }
            Object result = invoke(real, method, args);
            if (result instanceof Statement st && method.getName().equals("createStatement")) {
                return Proxy.newProxyInstance(JdbcApplyTest.class.getClassLoader(), new Class<?>[]{Statement.class},
                        (p, m, a) -> {
                            Object over = fault.statement(m, a);
                            return over != Fault.PASS ? over : invoke(st, m, a);
                        });
            }
            return result;
        };
        return (Connection) Proxy.newProxyInstance(JdbcApplyTest.class.getClassLoader(),
                new Class<?>[]{Connection.class}, handler);
    }

    static Object invoke(Object target, Method method, Object[] args) throws Throwable {
        try {
            return method.invoke(target, args);
        } catch (InvocationTargetException e) {
            throw e.getCause();
        }
    }
}
