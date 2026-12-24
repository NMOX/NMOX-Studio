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

    /**
     * MySQL's questions put to a SQLite connection, with the two a SQLite
     * cannot answer at all answered for it: its standing is clear, and it
     * reads UTF-8. Left unanswered they are refusals now
     * ({@link #aSessionNobodyCanSpeakForGetsNothingRun}), and the tests
     * that use this are about the questions that come after.
     */
    private static final JdbcApply.Probe MYSQL_ON_SQLITE = new JdbcApply.Probe() {
        private final JdbcApply.Probe mySql = JdbcApply.Probe.MYSQL_FAMILY;

        @Override
        public JdbcApply.Standing standing(Connection c) {
            return JdbcApply.Standing.CLEAR;
        }

        @Override
        public String clientCharsetRefusal(Connection c) {
            return null;
        }

        @Override
        public String autocommitOff() {
            return mySql.autocommitOff();
        }

        @Override
        public JdbcApply.Literals literals(Connection c) {
            return mySql.literals(c);
        }

        @Override
        public JdbcCore.TableEngine engine(Connection c, TableInfo table) {
            return mySql.engine(c, table);
        }

        @Override
        public boolean mustBeOpen(boolean answered, boolean changedRow, JdbcCore.TableEngine engine) {
            return false; // nobody here can say whether one is: SQLite's driver reports no state
        }

        @Override
        public String incompleteRollback(Connection c) {
            return mySql.incompleteRollback(c);
        }

        @Override
        public boolean countsChangedRowsOnly(Connection c) {
            return mySql.countsChangedRowsOnly(c);
        }
    };
    private static final String IN_TRANSACTION = "This session is already inside a transaction."
            + " Apply commits its own change or rolls it back, and will do neither to work it did not start."
            + " Nothing was run. Commit or roll back in the console, then run the query again.";
    private static final String CANNOT_TELL = "DB Studio cannot tell whether anything was changed."
            + " Re-run the query to see the table as it is.";
    private static final String NOT_ONE_UPDATE = "Statement 1 of 1 does not read as one UPDATE in this session,"
            + " so none of the statements was run. " + ROLLED_BACK;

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
    @DisplayName("SQLite's and PostgreSQL's transactions are opened in SQL, MySQL's and MariaDB's through JDBC; each engine is asked its own questions")
    void eachEngineGetsItsOwnTransactionAndQuestions() {
        assertThat(JdbcApply.Tx.of(DbEngine.SQLITE)).isSameAs(JdbcApply.Tx.SQLITE);
        assertThat(JdbcApply.Probe.of(DbEngine.SQLITE)).isSameAs(JdbcApply.Probe.NONE);
        assertThat(JdbcApply.Tx.of(DbEngine.POSTGRES)).isSameAs(JdbcApply.Tx.POSTGRES);
        assertThat(JdbcApply.Probe.of(DbEngine.POSTGRES)).isSameAs(JdbcApply.Probe.POSTGRES);
        for (DbEngine family : List.of(DbEngine.MYSQL, DbEngine.MARIADB)) {
            assertThat(JdbcApply.Tx.of(family)).isSameAs(JdbcApply.Tx.JDBC);
            assertThat(JdbcApply.Probe.of(family)).isSameAs(JdbcApply.Probe.MYSQL_FAMILY);
        }
    }

    private static final String STANDING_UNKNOWN = "DB Studio could not tell whether this session is inside a"
            + " transaction or has autocommit off, and Apply will not commit or roll back work it may not have"
            + " started. Nothing was run.";

    /** Records every statement text handed to the driver, and passes it on. */
    private static Connection recording(Connection c, List<String> sent) {
        return faulty(c, new Fault() {
            @Override
            public Object statement(Method method, Object[] args) {
                if (args != null && args.length > 0 && args[0] instanceof String sql) {
                    sent.add(sql);
                }
                return PASS;
            }
        });
    }

    @Test
    @DisplayName("UNKNOWN is not NO: a session nobody can speak for gets nothing run, not even a BEGIN, and the sentence says why")
    void aSessionNobodyCanSpeakForGetsNothingRun(@TempDir Path dir) throws SQLException {
        // the second review's Unknown probe without a server: SQLite answers none of MySQL's
        // questions (@@autocommit, @@in_transaction, SET TRANSACTION) and its driver reports no
        // state, which is a Connection-only driver in front of a server that will not say
        try (Connection c = seeded(dir)) {
            assertThat(JdbcApply.Probe.MYSQL_FAMILY.standing(c)).isEqualTo(JdbcApply.Standing.UNKNOWN);
            assertThat(JdbcApply.Probe.POSTGRES.standing(c))
                    .as("and a PostgreSQL connection whose driver reports no state could not be asked later either")
                    .isEqualTo(JdbcApply.Standing.UNKNOWN);
            for (JdbcApply.Probe probe : List.of(JdbcApply.Probe.MYSQL_FAMILY, JdbcApply.Probe.POSTGRES)) {
                List<String> sent = new ArrayList<>();
                JdbcApply.Ran ran = JdbcApply.run(recording(c, sent), JdbcApply.Tx.SQLITE, probe, ACCT,
                        List.of(ONE_ROW), true, HOOK);

                assertThat(ran.outcome()).isEqualTo(ApplyOutcome.nothingChanged(STANDING_UNKNOWN));
                assertThat(ran.connectionSuspect()).isFalse();
                assertThat(sent).as("questions only: no BEGIN, no UPDATE, no COMMIT, no ROLLBACK")
                        .noneMatch(sql -> sql.startsWith("BEGIN") || sql.startsWith("UPDATE")
                                || sql.startsWith("COMMIT") || sql.startsWith("ROLLBACK"));
            }
            assertThat(committed(dir)).isEqualTo(SEEDED);
        }
    }

    /** A MySQL-family session as two askers see it: what the server says of autocommit and of a transaction. */
    private static Connection mySqlSaying(Connection sqlite, String autocommit, String inTransaction) {
        return faulty(sqlite, new Fault() {
            @Override
            public Object statement(Method method, Object[] args) throws SQLException {
                if (!method.getName().equals("executeQuery")) {
                    return PASS;
                }
                String sql = (String) args[0];
                String says = sql.contains("@@autocommit") ? autocommit
                        : sql.contains("@@in_transaction") ? inTransaction : "pass";
                if ("pass".equals(says)) {
                    return PASS;
                }
                if (says == null) {
                    throw new SQLException("the server would not say", "HY000", 1105);
                }
                return sqlite.createStatement().executeQuery("SELECT " + says);
            }
        });
    }

    @Test
    @DisplayName("a MySQL-family standing is CLEAR only on answers: autocommit read as on, and somebody saying 'not in a transaction'")
    void aClearStandingTakesAnAnswer(@TempDir Path dir) throws SQLException {
        JdbcApply.Probe mySql = JdbcApply.Probe.MYSQL_FAMILY;
        try (Connection c = seeded(dir)) {
            // the driver here (SQLite's, behind a proxy) reports no state: the server is all there is
            assertThat(mySql.standing(mySqlSaying(c, "1", "0"))).isEqualTo(JdbcApply.Standing.CLEAR);
            assertThat(mySql.standing(mySqlSaying(c, "1", "1"))).isEqualTo(JdbcApply.Standing.IN_TRANSACTION);
            assertThat(mySql.standing(mySqlSaying(c, "0", "0"))).isEqualTo(JdbcApply.Standing.AUTOCOMMIT_OFF);
            assertThat(mySql.standing(mySqlSaying(c, "1", null)))
                    .as("the reviewer's case: nobody says whether a transaction is open")
                    .isEqualTo(JdbcApply.Standing.UNKNOWN);
            assertThat(mySql.standing(mySqlSaying(c, null, "0")))
                    .as("and autocommit that could not be read is not autocommit on")
                    .isEqualTo(JdbcApply.Standing.UNKNOWN);
            assertThat(mySql.standing(mySqlSaying(c, null, "1")))
                    .as("a YES is a YES whoever else is silent").isEqualTo(JdbcApply.Standing.IN_TRANSACTION);
        }
    }

    @ParameterizedTest
    @EnumSource(JdbcApply.Tx.class)
    @DisplayName("a transaction that a failed statement aborted is rolled back and reported as nothing changed: COMMIT is never sent to be answered with a silent ROLLBACK")
    void aTransactionAStatementAbortedIsNotCommitted(JdbcApply.Tx tx, @TempDir Path dir) throws SQLException {
        AtomicInteger asked = new AtomicInteger();
        JdbcApply.Probe aborted = new JdbcApply.Probe() {
            @Override
            public Answer transactionFailed(Connection c) {
                // good before the statement; aborted, by something that failed in it, before the commit
                return Answer.of(asked.getAndIncrement() > 0);
            }
        };
        try (Connection c = seeded(dir)) {
            List<String> sent = new ArrayList<>();
            JdbcApply.Ran ran = JdbcApply.run(recording(c, sent), tx, aborted, ACCT, List.of(ONE_ROW), true, HOOK);

            assertThat(ran.outcome()).isEqualTo(ApplyOutcome.nothingChanged(
                    "A statement that failed aborted the transaction Apply began, and the database would have"
                    + " answered a commit by rolling it back. " + ROLLED_BACK));
            assertThat(ran.connectionSuspect()).isFalse();
            assertThat(sent).as("the UPDATE ran, and no COMMIT followed it")
                    .anyMatch(sql -> sql.startsWith("UPDATE acct")).doesNotContain("COMMIT");
            assertThat(committed(dir)).isEqualTo(SEEDED);
            assertBackInAutocommit(c, dir);
        }
    }

    @Test
    @DisplayName("a COMMIT that PostgreSQL answers with 'there is no transaction in progress' is never Applied: something else ended Apply's transaction")
    void aCommitAnsweredWithNoTransactionIsNotApplied(@TempDir Path dir) throws SQLException {
        try (Connection c = seeded(dir)) {
            List<String> sent = new ArrayList<>();
            Connection warns = faulty(c, new Fault() {
                private String last = "";

                @Override
                public Object statement(Method method, Object[] args) {
                    if (method.getName().equals("execute")) {
                        last = String.valueOf(args[0]);
                        sent.add(last);
                        if (last.equals("ROLLBACK")) {
                            return false; // PostgreSQL accepts one outside a transaction; SQLite would throw
                        }
                    }
                    // PostgreSQL's COMMIT outside a transaction: success, and this warning
                    return method.getName().equals("getWarnings") && last.equals("COMMIT")
                            ? new java.sql.SQLWarning("there is no transaction in progress", "25P01") : PASS;
                }
            });

            JdbcApply.Ran ran = JdbcApply.run(warns, JdbcApply.Tx.POSTGRES, JdbcApply.Probe.NONE, ACCT,
                    List.of(ONE_ROW), true, HOOK);

            assertThat(ran.outcome()).isEqualTo(new ApplyOutcome(ApplyOutcome.State.CANNOT_TELL,
                    "The transaction Apply began was ended before Apply ended it: by a statement that commits,"
                    + " or by something else using this connection. " + CANNOT_TELL));
            assertThat(ran.connectionSuspect()).isTrue();
            assertThat(sent).contains("COMMIT");
        }
    }

    @Test
    @DisplayName("a ROLLBACK that PostgreSQL answers with 'there is no transaction in progress' is not 'rolled back': what the refused Apply had written may have been committed by whatever ended its transaction")
    void aRollbackAnsweredWithNoTransactionIsNotCalledRolledBack(@TempDir Path dir) throws SQLException {
        try (Connection c = seeded(dir)) {
            List<String> sent = new ArrayList<>();
            Connection warns = faulty(c, new Fault() {
                private String last = "";

                @Override
                public Object statement(Method method, Object[] args) {
                    if (method.getName().equals("execute")) {
                        last = String.valueOf(args[0]);
                        sent.add(last);
                        if (last.equals("ROLLBACK")) {
                            // somebody else's COMMIT got there first; PostgreSQL accepts the ROLLBACK
                            try (Statement st = c.createStatement()) {
                                st.execute("COMMIT");
                            } catch (SQLException e) {
                                throw new IllegalStateException(e);
                            }
                            return false;
                        }
                    }
                    return method.getName().equals("getWarnings") && last.equals("ROLLBACK")
                            ? new java.sql.SQLWarning("there is no transaction in progress", "25P01") : PASS;
                }
            });

            // the second statement changes no row, which is a refusal; the first had changed one
            JdbcApply.Ran ran = JdbcApply.run(warns, JdbcApply.Tx.POSTGRES, JdbcApply.Probe.NONE, ACCT,
                    List.of(ONE_ROW, NO_ROW), true, HOOK);

            assertThat(sent).contains("ROLLBACK").doesNotContain("COMMIT");
            assertThat(ran.outcome().state()).as("a row was committed, and Apply cannot say it was not")
                    .isEqualTo(ApplyOutcome.State.CANNOT_TELL);
            assertThat(ran.outcome().message())
                    .startsWith("Statement 2 of 2 changed no row, the server reported.")
                    .contains("The transaction Apply began was ended before Apply ended it: by a statement that"
                            + " commits, or by something else using this connection.")
                    .endsWith(CANNOT_TELL)
                    .doesNotContain(ROLLED_BACK);
            assertThat(ran.connectionSuspect()).isTrue();
            assertThat(rows(c)).as("and it is so: the first statement's row was kept").isNotEqualTo(SEEDED);
        }
    }

    @Test
    @DisplayName("a session that does not read its statements as UTF-8 gets nothing run, and the sentence names the setting, its value and the remedy")
    void aSessionThatDoesNotReadUtf8GetsNothingRun(@TempDir Path dir) throws SQLException {
        try (Connection c = seeded(dir)) {
            Connection gbk = JdbcCoreTest.answering(c, sql -> "SELECT 'gbk', 'utf8mb4', 'utf8mb4_bin', 'utf8mb4'");
            assertThat(JdbcApply.Probe.MYSQL_FAMILY.clientCharsetRefusal(gbk)).isEqualTo(
                    "This session's character_set_client is gbk. DB Studio writes its statements as UTF-8, and a"
                    + " server reading them as anything else can read a different statement from the one shown."
                    + " Nothing was run. Run SET NAMES utf8mb4 in the console, then run the query again.");
            assertThat(JdbcApply.Probe.MYSQL_FAMILY.clientCharsetRefusal(c)).as("SQLite has no such variable")
                    .isEqualTo("This session's character_set_client, character_set_connection, collation_connection,"
                    + " character_set_results could not be read, so DB Studio cannot tell"
                    + " whether the server reads these statements as they are shown. Nothing was run.");
            assertThat(JdbcApply.Probe.POSTGRES.clientCharsetRefusal(c))
                    .startsWith("This session's client_encoding could not be read");

            JdbcApply.Probe refuses = new JdbcApply.Probe() {
                @Override
                public String clientCharsetRefusal(Connection connection) {
                    return "the refusal";
                }
            };
            List<String> sent = new ArrayList<>();
            JdbcApply.Ran ran = JdbcApply.run(recording(c, sent), JdbcApply.Tx.SQLITE, refuses, ACCT,
                    List.of(ONE_ROW), true, HOOK);

            assertThat(ran.outcome()).as("its own sentence says nothing was run; 'rolled back' is not added to it")
                    .isEqualTo(ApplyOutcome.nothingChanged("the refusal"));
            assertThat(sent).as("no statement of the edit reached the server").noneMatch(s -> s.startsWith("UPDATE"));
            assertThat(committed(dir)).isEqualTo(SEEDED);
        }
    }

    @Test
    @DisplayName("a Cancel asked for THIS Apply before it reached the driver is kept; a Cancel left over from an earlier run is not")
    void aCancelBeforeTheDriverIsKept(@TempDir Path dir) throws SQLException {
        try (Connection c = seeded(dir)) {
            JdbcCore.CancelHook hook = new JdbcCore.CancelHook();
            hook.cancel(); // pressed for an earlier run on this backend, long over
            assertThat(JdbcApply.run(c, DbEngine.SQLITE, ACCT, List.of(ONE_ROW), true, hook).outcome().applied())
                    .as("the backend's own flag is forgotten as an Apply begins").isTrue();
            assertThat(committed(dir)).contains(List.of("2", "edited"));

            // this Apply's own: asked while the worker was still on its way here
            ApplyTicket ticket = new ApplyTicket("c1");
            ticket.cancel();
            hook.cancel();
            List<String> sent = new ArrayList<>();
            JdbcApply.Ran ran = JdbcApply.run(recording(c, sent), DbEngine.SQLITE, ACCT,
                    List.of("UPDATE acct SET body = 'late' WHERE id = 2;"), true, hook, ticket::cancelled);

            assertThat(ran.outcome()).isEqualTo(ApplyOutcome.nothingChanged(
                    "Apply was cancelled at statement 1 of 1. " + ROLLED_BACK));
            assertThat(sent).noneMatch(sql -> sql.startsWith("UPDATE"));
            assertThat(committed(dir)).as("nothing of the cancelled Apply was kept").contains(List.of("2", "edited"));
        }
    }

    @Test
    @DisplayName("PostgreSQL answers a BEGIN inside a transaction with a warning, not an error: Apply reads the warning as 'somebody else's', and ends nothing")
    void aBeginThatOnlyWarnsIsARefusal(@TempDir Path dir) throws SQLException {
        try (Connection c = seeded(dir)) {
            List<String> sent = new ArrayList<>();
            Connection warns = faulty(c, new Fault() {
                @Override
                public Object statement(Method method, Object[] args) {
                    if (method.getName().equals("execute")) {
                        sent.add(String.valueOf(args[0]));
                        return false; // PostgreSQL's BEGIN inside a transaction: accepted
                    }
                    return method.getName().equals("getWarnings")
                            ? new java.sql.SQLWarning("there is already a transaction in progress", "25001") : PASS;
                }
            });

            assertThat(org.assertj.core.api.Assertions.catchThrowable(() -> JdbcApply.Tx.POSTGRES.begin(warns)))
                    .isInstanceOf(JdbcApply.AlreadyOpen.class);
            JdbcApply.Ran ran = JdbcApply.run(warns, JdbcApply.Tx.POSTGRES, JdbcApply.Probe.NONE, ACCT,
                    List.of(ONE_ROW), true, HOOK);

            assertThat(ran.outcome()).isEqualTo(ApplyOutcome.nothingChanged(
                    "This session is already inside a transaction. Apply commits its own change or rolls it back,"
                    + " and will do neither to work it did not start. Nothing was run."
                    + " Commit or roll back in the console, then run the query again."));
            assertThat(ran.connectionSuspect()).isFalse();
            assertThat(sent).as("no statement, no COMMIT and no ROLLBACK went after it").containsExactly("BEGIN", "BEGIN");
        }
    }

    @ParameterizedTest
    @EnumSource(JdbcApply.Tx.class)
    @DisplayName("MySQL's questions really go to the session: one that will not say its sql_mode gets nothing run, and is NOT told the mode changed")
    void aSessionThatWillNotSayItsModeIsNotTrusted(JdbcApply.Tx tx, @TempDir Path dir) throws SQLException {
        // SQLite has no @@SESSION.sql_mode, which is as close as a test without a server gets
        // to a session whose mode cannot be read; MySqlFamilyLive asks a real one
        try (Connection c = seeded(dir)) {
            JdbcApply.Ran ran = JdbcApply.run(c, tx, MYSQL_ON_SQLITE, ACCT,
                    List.of("UPDATE acct SET body = 'C:\\\\' WHERE id = 2;"), true, HOOK);

            assertThat(ran.outcome()).as("unread is not changed: the session is not flipped to the other form")
                    .isEqualTo(ApplyOutcome.nothingChanged("The session's sql_mode could not be read, so DB Studio"
                            + " cannot tell how it reads the backslashes in these statements. Nothing was run."));
            assertThat(ran.connectionSuspect()).as("the connection answers; only that question did not").isFalse();
            assertThat(committed(dir)).isEqualTo(SEEDED);
            assertBackInAutocommit(c, dir);

            // SQLite cannot say the table's engine either, and that too is not taken for a yes
            assertThat(JdbcApply.run(c, tx, MYSQL_ON_SQLITE, ACCT, List.of(TWO_ROWS), true, HOOK)
                    .outcome().state()).isEqualTo(ApplyOutcome.State.CANNOT_TELL);
            assertThat(committed(dir)).isEqualTo(SEEDED);
        }
    }

    @Test
    @DisplayName("what a MySQL-family session answers about the table's engine, and about its rollback, reaches the refusal")
    void mySqlsAnswersReachTheRule(@TempDir Path dir) throws SQLException {
        String ddl = "CREATE TABLE `acct` (\n  `id` int(11) DEFAULT NULL\n)";
        String innodb = JdbcCoreTest.catalog("acct", "BASE TABLE", "InnoDB");
        try (Connection sqlite = seeded(dir)) {
            // statements written for "no escapes", so the mode is not asked of a SQLite that has none
            Connection saysMyIsam = JdbcCoreTest.answeringAsMySql(sqlite, ddl,
                    JdbcCoreTest.catalog("acct", "BASE TABLE", "MyISAM"), "NO", new ArrayList<>());
            ApplyOutcome onMyIsam = JdbcApply.run(saysMyIsam, JdbcApply.Tx.SQLITE, MYSQL_ON_SQLITE,
                    ACCT, List.of(TWO_ROWS), false, HOOK).outcome();
            assertThat(onMyIsam).as("on such a table the rows WERE changed, and the sentence says so")
                    .isEqualTo(new ApplyOutcome(ApplyOutcome.State.NOT_UNDONE,
                    "Statement 1 of 1 changed 2 rows. An edit may change exactly one."
                    + " What had already run could not be undone: acct is stored by the MyISAM engine, which has"
                    + " no transactions. Re-run the query to see the table as it is."));

            Connection warns = faulty(sqlite, new Fault() {
                @Override
                public Object connection(Method method, Object[] args) {
                    return method.getName().equals("getWarnings") ? new java.sql.SQLWarning(
                            "Some non-transactional changed tables couldn't be rolled back", "HY000", 1196) : PASS;
                }
            });
            ApplyOutcome warned = JdbcApply.run(warns, JdbcApply.Tx.SQLITE, MYSQL_ON_SQLITE,
                    ACCT, List.of(TWO_ROWS), false, HOOK).outcome();
            assertThat(warned).as("the engine is not read here, so the warning may be about this very table")
                    .isEqualTo(new ApplyOutcome(ApplyOutcome.State.CANNOT_TELL,
                    "Statement 1 of 1 changed 2 rows. An edit may change exactly one."
                    + " The rollback failed (Some non-transactional changed tables couldn't be rolled back)."
                    + " DB Studio could not confirm that acct is stored by an engine that has transactions, so it"
                    + " cannot tell whether what had already run was undone. Re-run the query to see the table as it is."));

            // MySQL 8.4's shape (measured): the table is known to be MyISAM AND the warning is raised.
            // What the server adds there is nothing new, and it is not said in front of the same fact.
            Connection both = faulty(saysMyIsam, new Fault() {
                @Override
                public Object connection(Method method, Object[] args) {
                    return method.getName().equals("getWarnings") ? new java.sql.SQLWarning(
                            "Some non-transactional changed tables couldn't be rolled back", "HY000", 1196) : PASS;
                }
            });
            assertThat(JdbcApply.run(both, JdbcApply.Tx.SQLITE, MYSQL_ON_SQLITE,
                    ACCT, List.of(TWO_ROWS), false, HOOK).outcome()).isEqualTo(onMyIsam);

            // The edited table is InnoDB and the warning is raised all the same: a trigger wrote to a
            // table without transactions. The rollback did not fail for the table the grid shows,
            // and it is not said to have; what may have been kept is said, and is somewhere else.
            Connection sideTable = faulty(JdbcCoreTest.answeringAsMySql(sqlite, ddl, innodb, "NO", new ArrayList<>()),
                    new Fault() {
                        @Override
                        public Object connection(Method method, Object[] args) {
                            return method.getName().equals("getWarnings") ? new java.sql.SQLWarning(
                                    "Some non-transactional changed tables couldn't be rolled back", "HY000", 1196)
                                    : PASS;
                        }
                    });
            ApplyOutcome side = JdbcApply.run(sideTable, JdbcApply.Tx.SQLITE, MYSQL_ON_SQLITE,
                    ACCT, List.of(TWO_ROWS), false, HOOK).outcome();
            assertThat(side).isEqualTo(new ApplyOutcome(ApplyOutcome.State.NOTHING_CHANGED,
                    "Statement 1 of 1 would have changed 2 rows. An edit may change exactly one."
                    + " acct was rolled back, so its rows are as they were. The server reported that a table"
                    + " without transactions was written as well, which a trigger can do, and that table may have"
                    + " kept what was written (Some non-transactional changed tables couldn't be rolled back)."));
            assertThat(side.message()).as("'nothing was changed' is not said: something else may have been")
                    .doesNotContain("Nothing was changed").doesNotContain("The rollback failed");
            assertThat(committed(dir)).isEqualTo(SEEDED);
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
            assertThat(ran.outcome().message()).as("a count of 0 is all the server says: it is not called 'matched 0'")
                    .isEqualTo("Statement 1 of 1 changed no row, the server reported. The row has changed"
                    + " since the grid loaded, or a trigger or a rule on the table left it as it was, or the key as"
                    + " the grid shows it does not find the row (row security, or a key the grid cannot show exactly)."
                    + " Re-run the query and try again. " + ROLLED_BACK);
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

            assertThat(ran.outcome()).isEqualTo(ApplyOutcome.nothingChanged(NOT_ONE_UPDATE));
            assertThat(committed(dir)).isEqualTo(SEEDED);
            assertBackInAutocommit(c, dir);
        }
    }

    @ParameterizedTest
    @EnumSource(JdbcApply.Tx.class)
    @DisplayName("every statement is read before ANY is run: a good first statement does not run when the third is not one UPDATE")
    void nothingRunsUntilEveryStatementHasBeenRead(JdbcApply.Tx tx, @TempDir Path dir) throws SQLException {
        try (Connection real = seeded(dir)) {
            List<String> executed = new ArrayList<>();
            Connection c = faulty(real, new Fault() {
                @Override
                public Object statement(Method method, Object[] args) {
                    if (method.getName().equals("execute") && args[0].toString().startsWith("UPDATE")) {
                        executed.add(args[0].toString());
                    }
                    return PASS;
                }
            });

            JdbcApply.Ran ran = apply(c, tx, ONE_ROW, ONE_ROW, "UPDATE acct SET body = 'x' WHERE id = 2 -- and more");

            assertThat(ran.outcome()).isEqualTo(ApplyOutcome.nothingChanged("Statement 3 of 3 does not read as"
                    + " one UPDATE in this session, so none of the statements was run. " + ROLLED_BACK));
            assertThat(executed).as("not one of them reached the database").isEmpty();
            assertThat(committed(dir)).isEqualTo(SEEDED);
            assertBackInAutocommit(real, dir);
        }
    }

    @ParameterizedTest
    @EnumSource(JdbcApply.Tx.class)
    @DisplayName("a session that reads a backslash as an escape gets nothing run for text whose quote it would not close where the console does")
    void aStatementIsReadTheWayTheSessionReadsIt(JdbcApply.Tx tx, @TempDir Path dir) throws SQLException {
        // the 3.14 review's statement, measured on PostgreSQL 16 with standard_conforming_strings=off:
        // one statement to the splitter, three to that session, and the COMMIT in the middle kept
        // everything before it. A SQLite session reads it as the splitter does, and would run it.
        String smuggled = "UPDATE acct SET body = 'x\\''; COMMIT; DELETE FROM acct WHERE id = 2; --' WHERE id = 2;";
        assertThat(SqlSplitter.split(smuggled)).as("the console's reading: one statement").hasSize(1);
        JdbcApply.Probe escaping = new JdbcApply.Probe() {
            @Override
            public JdbcApply.Literals literals(Connection c) {
                return new JdbcApply.Literals(true, Boolean.TRUE, List.of(OneUpdate.Reading.postgres(false)));
            }
        };
        try (Connection c = seeded(dir)) {
            JdbcApply.Ran ran = JdbcApply.run(c, tx, escaping, ACCT, List.of(smuggled), true, HOOK);

            assertThat(ran.outcome()).isEqualTo(ApplyOutcome.nothingChanged(NOT_ONE_UPDATE));
            assertThat(committed(dir)).isEqualTo(SEEDED);
            assertBackInAutocommit(c, dir);

            // and when the session will not say how it reads them, every reading has to agree
            JdbcApply.Probe silent = new JdbcApply.Probe() {
                @Override
                public JdbcApply.Literals literals(Connection c) {
                    return new JdbcApply.Literals(false, Boolean.TRUE,
                            List.of(OneUpdate.Reading.postgres(true), OneUpdate.Reading.postgres(false)));
                }
            };
            assertThat(JdbcApply.run(c, tx, silent, ACCT, List.of(smuggled), true, HOOK).outcome())
                    .isEqualTo(ApplyOutcome.nothingChanged(NOT_ONE_UPDATE));
            assertThat(JdbcApply.run(c, tx, silent, ACCT, List.of(ONE_ROW), true, HOOK).outcome().applied())
                    .as("a statement every reading agrees on still runs").isTrue();
        }
    }

    @Test
    @DisplayName("a statement the driver ran as two (a second result is waiting) is never called rolled back: nobody can tell, and the connection is not vouched for")
    void aSecondResultFromTheDriverIsRefused(@TempDir Path dir) throws SQLException {
        try (Connection real = seeded(dir)) {
            // pgJDBC's shape for "UPDATE …; COMMIT; DELETE …": the first count, then another result.
            // What ran between them may have been a COMMIT, and a rollback after a COMMIT undoes nothing.
            Connection c = faulty(real, new Fault() {
                @Override
                public Object statement(Method method, Object[] args) {
                    return method.getName().equals("getMoreResults") ? Boolean.TRUE : PASS;
                }
            });

            JdbcApply.Ran ran = apply(c, JdbcApply.Tx.JDBC, ONE_ROW);

            assertThat(ran.outcome()).isEqualTo(new ApplyOutcome(ApplyOutcome.State.CANNOT_TELL,
                    "Statement 1 of 1 did not run as one UPDATE: the database ran more than one statement,"
                    + " or answered with rows. " + CANNOT_TELL));
            assertThat(ran.outcome().message()).doesNotContain("Nothing was changed");
            assertThat(ran.connectionSuspect()).as("its owner is told").isTrue();
            assertThat(committed(dir)).as("the rollback was still run, and here it had something to undo")
                    .isEqualTo(SEEDED);
            assertThat(real.getAutoCommit()).as("and autocommit was put back, since the rollback returned").isTrue();
        }
    }

    @ParameterizedTest
    @EnumSource(JdbcApply.Tx.class)
    @DisplayName("a statement the database answers with rows did not run as one UPDATE: the same answer")
    void anAnswerOfRowsIsRefused(JdbcApply.Tx tx, @TempDir Path dir) throws SQLException {
        try (Connection c = seeded(dir)) {
            JdbcApply.Ran ran = apply(c, tx, "UPDATE acct SET body = 'x' WHERE id = 2 RETURNING id;");

            assertThat(ran.outcome().state()).isEqualTo(ApplyOutcome.State.CANNOT_TELL);
            assertThat(ran.outcome().message()).startsWith("Statement 1 of 1 did not run as one UPDATE")
                    .endsWith(CANNOT_TELL);
            assertThat(ran.connectionSuspect()).isTrue();
            assertThat(committed(dir)).isEqualTo(SEEDED);
            assertBackInAutocommit(c, dir);
        }
    }

    @ParameterizedTest
    @EnumSource(JdbcApply.Tx.class)
    @DisplayName("text that is not an UPDATE at all is refused before it runs")
    void textThatIsNotAnUpdateIsRefused(JdbcApply.Tx tx, @TempDir Path dir) throws SQLException {
        try (Connection c = seeded(dir)) {
            assertThat(apply(c, tx, "DELETE FROM acct WHERE id = 2;").outcome())
                    .isEqualTo(ApplyOutcome.nothingChanged(NOT_ONE_UPDATE));
            assertThat(committed(dir)).isEqualTo(SEEDED);
            assertBackInAutocommit(c, dir);
        }
    }

    // ---- the transaction is still Apply's own ----------------------

    @Test
    @DisplayName("a transaction that something else ended between two statements is never called rolled back, and the next statement is not sent")
    void aTransactionEndedBySomeoneElseIsNotCalledRolledBack(@TempDir Path dir) throws SQLException {
        try (Connection real = seeded(dir)) {
            // a Services connection is shared: here the "someone else" commits after Apply's
            // first statement, the way a commit() from the platform's SQL editor would
            AtomicInteger updates = new AtomicInteger();
            Connection c = faulty(real, new Fault() {
                @Override
                public Object statement(Method method, Object[] args) throws SQLException {
                    if (method.getName().equals("execute") && updates.incrementAndGet() == 2) {
                        throw new AssertionError("the second statement was sent into a transaction that was not Apply's");
                    }
                    return PASS;
                }
            });
            JdbcApply.Probe shared = new JdbcApply.Probe() {
                private int asked;

                @Override
                public boolean mustBeOpen(boolean answered, boolean changedRow, JdbcCore.TableEngine engine) {
                    return changedRow;
                }

                @Override
                public Answer transactionOpen(Connection connection) {
                    if (asked++ == 0) {
                        try {
                            real.commit(); // the foreign commit: statement 1 is now kept
                        } catch (SQLException e) {
                            throw new IllegalStateException(e);
                        }
                    }
                    return Answer.NO;
                }
            };

            JdbcApply.Ran ran = JdbcApply.run(c, JdbcApply.Tx.JDBC, shared, ACCT, List.of(ONE_ROW, TWO_ROWS), true, HOOK);

            assertThat(ran.outcome()).isEqualTo(new ApplyOutcome(ApplyOutcome.State.CANNOT_TELL,
                    "The transaction Apply began was ended before Apply ended it: by a statement that commits,"
                    + " or by something else using this connection. " + CANNOT_TELL));
            assertThat(ran.connectionSuspect()).isTrue();
            assertThat(committed(dir)).as("statement 1 WAS kept, which is why this is not 'nothing was changed'")
                    .contains(List.of("2", "edited"));
            assertThat(real.getAutoCommit()).isTrue();
        }
    }

    @Test
    @DisplayName("a refusal that ends an Apply is not 'rolled back' when the transaction was ended under the refused statement")
    void aRefusalInsideATransactionThatWasEndedIsNotCalledRolledBack(@TempDir Path dir) throws SQLException {
        try (Connection real = seeded(dir)) {
            // the foreign commit lands after Apply last asked and before statement 2 runs: nothing
            // stands between them to ask again, so it is found only when Apply comes to roll back
            AtomicInteger updates = new AtomicInteger();
            boolean[] ended = {false};
            Connection c = faulty(real, new Fault() {
                @Override
                public Object statement(Method method, Object[] args) throws SQLException {
                    if (method.getName().equals("execute") && updates.incrementAndGet() == 2) {
                        real.commit(); // statement 1 is now kept
                        ended[0] = true;
                    }
                    return PASS;
                }
            });
            JdbcApply.Probe shared = new JdbcApply.Probe() {
                @Override
                public boolean mustBeOpen(boolean answered, boolean changedRow, JdbcCore.TableEngine engine) {
                    return changedRow;
                }

                @Override
                public Answer transactionOpen(Connection connection) {
                    return Answer.of(!ended[0]);
                }
            };

            JdbcApply.Ran ran = JdbcApply.run(c, JdbcApply.Tx.JDBC, shared, ACCT, List.of(ONE_ROW, TWO_ROWS), true, HOOK);

            assertThat(ran.outcome()).isEqualTo(new ApplyOutcome(ApplyOutcome.State.CANNOT_TELL,
                    "Statement 2 of 2 would have changed 2 rows. An edit may change exactly one."
                    + " The transaction Apply began was ended before Apply ended it: by a statement that commits,"
                    + " or by something else using this connection. " + CANNOT_TELL));
            assertThat(ran.connectionSuspect()).isTrue();
            assertThat(committed(dir)).as("statement 1 WAS kept; statement 2's two rows were rolled back")
                    .containsExactly(List.of("1", "first"), List.of("1", "second"), List.of("2", "edited"));
        }
    }

    @Test
    @DisplayName("a transaction found ended when Apply comes to commit is the same answer, and no commit is sent")
    void aTransactionFoundEndedBeforeTheCommitIsNotCommitted(@TempDir Path dir) throws SQLException {
        try (Connection real = seeded(dir)) {
            List<String> ended = new ArrayList<>();
            Connection c = faulty(real, new Fault() {
                @Override
                public Object connection(Method method, Object[] args) {
                    if (method.getName().equals("commit") || method.getName().equals("rollback")) {
                        ended.add(method.getName());
                    }
                    return PASS;
                }
            });
            JdbcApply.Probe gone = new JdbcApply.Probe() {
                @Override
                public boolean mustBeOpen(boolean answered, boolean changedRow, JdbcCore.TableEngine engine) {
                    return changedRow;
                }

                @Override
                public Answer transactionOpen(Connection connection) {
                    return Answer.NO;
                }
            };

            JdbcApply.Ran ran = JdbcApply.run(c, JdbcApply.Tx.JDBC, gone, ACCT, List.of(ONE_ROW), true, HOOK);

            assertThat(ran.outcome().state()).isEqualTo(ApplyOutcome.State.CANNOT_TELL);
            assertThat(ran.outcome().message()).startsWith("The transaction Apply began was ended").endsWith(CANNOT_TELL);
            assertThat(ended).as("rolled back, never committed").containsExactly("rollback");
            assertThat(ran.connectionSuspect()).isTrue();
        }
    }

    @Test
    @DisplayName("a transaction that need not be open yet is not called lost; one that has to be open and that nobody will speak for is not committed, and is not called 'nothing changed' either")
    void aTransactionNobodyCanSpeakForIsNotCommitted(@TempDir Path dir) throws SQLException {
        AtomicInteger asked = new AtomicInteger();
        JdbcApply.Probe silent = new JdbcApply.Probe() {
            @Override
            public boolean mustBeOpen(boolean answered, boolean changedRow, JdbcCore.TableEngine engine) {
                return true;
            }

            @Override
            public Answer transactionOpen(Connection connection) {
                // it says so before the statement, and then neither server nor driver says
                return asked.getAndIncrement() == 0 ? Answer.YES : Answer.UNKNOWN;
            }
        };
        JdbcApply.Probe neverSays = new JdbcApply.Probe() {
            @Override
            public boolean mustBeOpen(boolean answered, boolean changedRow, JdbcCore.TableEngine engine) {
                return true;
            }

            @Override
            public Answer transactionOpen(Connection connection) {
                return Answer.UNKNOWN;
            }
        };
        JdbcApply.Probe notYet = new JdbcApply.Probe() {
            @Override
            public Answer transactionOpen(Connection connection) {
                return Answer.NO; // but mustBeOpen is the default: never
            }
        };
        try (Connection c = seeded(dir)) {
            JdbcApply.Ran unread = JdbcApply.run(c, JdbcApply.Tx.JDBC, silent, ACCT, List.of(ONE_ROW), true, HOOK);
            assertThat(unread.outcome()).as("UNKNOWN is not YES: what ran is not committed, and is not vouched for")
                    .isEqualTo(new ApplyOutcome(ApplyOutcome.State.CANNOT_TELL,
                    "The database stopped saying whether the transaction Apply began is still open, so Apply did"
                    + " not commit it. " + CANNOT_TELL));
            assertThat(unread.connectionSuspect()).isTrue();
            assertThat(committed(dir)).as("and here it was rolled back").isEqualTo(SEEDED);

            JdbcApply.Ran nothingSent = JdbcApply.run(c, JdbcApply.Tx.JDBC, neverSays, ACCT, List.of(ONE_ROW),
                    true, HOOK);
            assertThat(nothingSent.outcome()).as("asked before the first statement: nothing ran, and that is known")
                    .isEqualTo(ApplyOutcome.nothingChanged(
                    "The database stopped saying whether the transaction Apply began is still open, so Apply did"
                    + " not commit it. " + ROLLED_BACK));
            assertThat(nothingSent.connectionSuspect()).isFalse();
            assertThat(committed(dir)).isEqualTo(SEEDED);

            assertThat(JdbcApply.run(c, JdbcApply.Tx.JDBC, notYet, ACCT,
                    List.of("UPDATE acct SET body = 'again' WHERE id = 2;"), true, HOOK).outcome().applied()).isTrue();
            assertThat(committed(dir)).contains(List.of("2", "again"));
        }
    }

    @Test
    @DisplayName("each engine says when its transaction has to be open: PostgreSQL from the first answer, MySQL once a transactional table was written")
    void eachEngineSaysWhenItsTransactionMustBeOpen() {
        JdbcCore.TableEngine innodb = new JdbcCore.TableEngine("InnoDB", Answer.YES);
        JdbcCore.TableEngine myisam = new JdbcCore.TableEngine("MyISAM", Answer.NO);

        assertThat(JdbcApply.Probe.POSTGRES.mustBeOpen(true, false, null)).isTrue();
        assertThat(JdbcApply.Probe.POSTGRES.mustBeOpen(false, false, null)).isFalse();

        assertThat(JdbcApply.Probe.MYSQL_FAMILY.mustBeOpen(true, true, innodb)).isTrue();
        assertThat(JdbcApply.Probe.MYSQL_FAMILY.mustBeOpen(true, false, innodb))
                .as("measured: autocommit off alone opens nothing").isFalse();
        assertThat(JdbcApply.Probe.MYSQL_FAMILY.mustBeOpen(true, true, myisam))
                .as("measured on MariaDB: a MyISAM write opens none").isFalse();
        assertThat(JdbcApply.Probe.MYSQL_FAMILY.mustBeOpen(true, true, JdbcCore.TableEngine.UNREAD))
                .as("an engine the server would not name (a view) is not held to it").isFalse();
        assertThat(JdbcApply.Probe.MYSQL_FAMILY.engine(null, null))
                .as("no table to ask about is an engine not read, never 'every table has transactions'")
                .isEqualTo(JdbcCore.TableEngine.UNREAD);

        assertThat(JdbcApply.Probe.NONE.mustBeOpen(true, true, innodb)).isFalse();
    }

    // ---- Cancel -----------------------------------------------------

    @ParameterizedTest
    @EnumSource(JdbcApply.Tx.class)
    @DisplayName("a Cancel that lands between two statements stops the rest, and everything is rolled back")
    void cancelBetweenStatementsRollsBack(JdbcApply.Tx tx, @TempDir Path dir) throws SQLException {
        JdbcCore.CancelHook hook = new JdbcCore.CancelHook();
        try (Connection real = seeded(dir)) {
            List<String> executed = new ArrayList<>();
            Connection c = faulty(real, new Fault() {
                @Override
                public Object statement(Method method, Object[] args) {
                    if (method.getName().equals("execute") && args[0].toString().startsWith("UPDATE")) {
                        executed.add(args[0].toString());
                    }
                    if (method.getName().equals("close") && executed.size() == 1) {
                        hook.cancel(); // pressed as the first statement finishes: nothing is in flight
                    }
                    return PASS;
                }
            });

            JdbcApply.Ran ran = JdbcApply.run(c, tx, JdbcApply.Probe.NONE, ACCT,
                    List.of(ONE_ROW, "UPDATE acct SET body = 'one' WHERE body = 'first';"), true, hook);

            assertThat(ran.outcome()).isEqualTo(ApplyOutcome.nothingChanged(
                    "Apply was cancelled at statement 2 of 2. " + ROLLED_BACK));
            assertThat(executed).as("the second statement was never sent").hasSize(1);
            assertThat(committed(dir)).as("and the first went back").isEqualTo(SEEDED);
            assertThat(ran.connectionSuspect()).isFalse();
            assertBackInAutocommit(real, dir);
        }
    }

    @Test
    @DisplayName("a statement interrupted by Cancel is said as a Cancel, not as the driver's error, and a Cancel from before this Apply is forgotten")
    void aCancelledStatementIsSaidAsCancelled(@TempDir Path dir) throws SQLException {
        JdbcCore.CancelHook hook = new JdbcCore.CancelHook();
        try (Connection real = seeded(dir)) {
            Connection c = faulty(real, new Fault() {
                @Override
                public Object statement(Method method, Object[] args) throws SQLException {
                    if (method.getName().equals("execute") && args[0].toString().startsWith("UPDATE")) {
                        hook.cancel();
                        throw new SQLException("canceling statement due to user request", "57014");
                    }
                    return PASS;
                }
            });

            assertThat(JdbcApply.run(c, JdbcApply.Tx.JDBC, JdbcApply.Probe.NONE, ACCT, List.of(ONE_ROW), true, hook)
                    .outcome()).isEqualTo(ApplyOutcome.nothingChanged(
                    "Apply was cancelled at statement 1 of 1. " + ROLLED_BACK));

            // the hook is the backend's, and outlives one Apply: that Cancel must not stop the next
            assertThat(hook.cancelRequested()).isTrue();
            assertThat(JdbcApply.run(real, JdbcApply.Tx.JDBC, JdbcApply.Probe.NONE, ACCT, List.of(ONE_ROW), true, hook)
                    .outcome().applied()).isTrue();
        }
    }

    @Test
    @DisplayName("a Cancel that lands after the last statement and before the commit still rolls back")
    void cancelBeforeTheCommitRollsBack(@TempDir Path dir) throws SQLException {
        JdbcCore.CancelHook hook = new JdbcCore.CancelHook();
        try (Connection real = seeded(dir)) {
            Connection c = faulty(real, new Fault() {
                @Override
                public Object statement(Method method, Object[] args) {
                    if (method.getName().equals("close")) {
                        hook.cancel();
                    }
                    return PASS;
                }
            });

            JdbcApply.Ran ran = JdbcApply.run(c, JdbcApply.Tx.JDBC, JdbcApply.Probe.NONE, ACCT, List.of(ONE_ROW), true, hook);

            assertThat(ran.outcome()).isEqualTo(ApplyOutcome.nothingChanged(
                    "Apply was cancelled at statement 1 of 1. " + ROLLED_BACK));
            assertThat(committed(dir)).isEqualTo(SEEDED);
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

            assertThat(ran.outcome()).as("the remedy is not COMMIT: that leaves autocommit off")
                    .isEqualTo(ApplyOutcome.nothingChanged("This connection has autocommit off, so whatever Apply"
                            + " ran would join a transaction it did not start. Nothing was run. Reconnect it,"
                            + " then run the query again."));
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
    @DisplayName("a MySQL or MariaDB session is refused by what the SERVER says: autocommit off names SET autocommit=1, an open transaction names COMMIT")
    void theServersStandingDecidesAndEachRefusalNamesItsRemedy(@TempDir Path dir) throws SQLException {
        try (Connection c = seeded(dir)) {
            // the two answers a driver with a flag of its own never shows (Oracle's Connector/J, traced)
            JdbcApply.Probe autocommitOff = new JdbcApply.Probe() {
                @Override
                public JdbcApply.Standing standing(Connection connection) {
                    return JdbcApply.Standing.AUTOCOMMIT_OFF;
                }

                @Override
                public String autocommitOff() {
                    return JdbcApply.Probe.MYSQL_FAMILY.autocommitOff();
                }
            };
            JdbcApply.Ran off = JdbcApply.run(c, JdbcApply.Tx.JDBC, autocommitOff, ACCT, List.of(ONE_ROW), true, HOOK);
            assertThat(off.outcome()).isEqualTo(ApplyOutcome.nothingChanged("This session has autocommit off, so"
                    + " whatever Apply ran would join a transaction it did not start. Nothing was run."
                    + " Run SET autocommit=1 in the console (it commits what is pending), then run the query again."));

            JdbcApply.Probe typedStart = new JdbcApply.Probe() {
                @Override
                public JdbcApply.Standing standing(Connection connection) {
                    return JdbcApply.Standing.IN_TRANSACTION;
                }
            };
            assertThat(JdbcApply.run(c, JdbcApply.Tx.JDBC, typedStart, ACCT, List.of(ONE_ROW), true, HOOK).outcome())
                    .isEqualTo(ApplyOutcome.nothingChanged(IN_TRANSACTION));

            assertThat(c.getAutoCommit()).as("neither refusal touched the connection").isTrue();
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
                    .isEqualTo(ApplyOutcome.State.CANNOT_TELL);
            assertThat(ran.outcome().message()).isEqualTo("Statement 1 of 1 would have changed 2 rows."
                    + " An edit may change exactly one. The rollback failed (the link went down). " + CANNOT_TELL);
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

            assertThat(ran.outcome().state()).isEqualTo(ApplyOutcome.State.CANNOT_TELL);
            assertThat(ran.outcome().message()).contains("The rollback failed (disk I/O error).")
                    .endsWith(CANNOT_TELL)
                    .doesNotContain("Nothing was changed");
            assertThat(ran.connectionSuspect()).isTrue();

            // a statement that FAILED, and then a ROLLBACK that fails while the transaction is
            // still open: SQLite is asked, says one is, and it is the same answer
            try (Statement st = real.createStatement()) {
                st.execute("ROLLBACK");
            }
            JdbcApply.Ran afterFailure = apply(c, JdbcApply.Tx.SQLITE, ONE_ROW, "UPDATE nowhere SET body = 'x' WHERE id = 1;");
            assertThat(afterFailure.outcome().state()).isEqualTo(ApplyOutcome.State.CANNOT_TELL);
            assertThat(afterFailure.outcome().message()).contains("The rollback failed (disk I/O error).");
            assertThat(afterFailure.connectionSuspect()).isTrue();
        }
        assertThat(committed(dir)).isEqualTo(SEEDED);
    }

    @Test
    @DisplayName("SQLite: a statement that takes the transaction down with it (RAISE(ROLLBACK), ON CONFLICT ROLLBACK) is a rollback, and is said as one")
    void sqliteRollingBackItselfIsARollback(@TempDir Path dir) throws SQLException {
        try (Connection c = seeded(dir)) {
            try (Statement st = c.createStatement()) {
                st.execute("CREATE TABLE guard (id INTEGER PRIMARY KEY, body TEXT)");
                st.execute("INSERT INTO guard VALUES (1, 'g')");
                st.execute("CREATE TRIGGER guarded BEFORE UPDATE ON guard BEGIN SELECT RAISE(ROLLBACK, 'guarded'); END");
                st.execute("CREATE TABLE u (id INTEGER PRIMARY KEY, code TEXT UNIQUE ON CONFLICT ROLLBACK)");
                st.execute("INSERT INTO u VALUES (1, 'a'), (2, 'b')");
            }
            for (String takesItDown : List.of("UPDATE guard SET body = 'x' WHERE id = 1;",
                    "UPDATE u SET code = 'a' WHERE id = 2;")) {
                // measured (3.14 review): SQLite has rolled back, Apply's own ROLLBACK then fails with
                // "cannot rollback - no transaction is active", and before this that was reported as a
                // failed rollback over a connection that was then dropped
                JdbcApply.Ran ran = apply(c, JdbcApply.Tx.SQLITE, ONE_ROW, takesItDown);

                assertThat(ran.outcome().state()).as(takesItDown).isEqualTo(ApplyOutcome.State.NOTHING_CHANGED);
                assertThat(ran.outcome().message()).startsWith("Statement 2 of 2 failed (")
                        .endsWith("). Nothing was changed: the database rolled the transaction back itself.")
                        .doesNotContain("The rollback failed");
                assertThat(ran.connectionSuspect()).as("nothing is wrong with the connection").isFalse();
                assertThat(committed(dir)).as("the first statement went back with it").isEqualTo(SEEDED);
                assertBackInAutocommit(c, dir);
            }
        }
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
            public JdbcCore.TableEngine engine(Connection c, TableInfo table) {
                return new JdbcCore.TableEngine("MyISAM", Answer.NO);
            }
        };
        JdbcApply.Probe innoDb = new JdbcApply.Probe() {
            @Override
            public JdbcCore.TableEngine engine(Connection c, TableInfo table) {
                return new JdbcCore.TableEngine("InnoDB", Answer.YES);
            }
        };
        try (Connection c = seeded(dir)) {
            JdbcApply.Ran ran = JdbcApply.run(c, tx, myIsam, ACCT, List.of(TWO_ROWS), true, HOOK);

            assertThat(ran.outcome().state()).isEqualTo(ApplyOutcome.State.NOT_UNDONE);
            assertThat(ran.outcome().message()).as("not 'would have changed': on this engine it did")
                    .isEqualTo("Statement 1 of 1 changed 2 rows."
                    + " An edit may change exactly one. What had already run could not be undone: acct is stored"
                    + " by the MyISAM engine, which has no transactions. Re-run the query to see the table as it is.");
            assertThat(ran.connectionSuspect()).as("the connection itself is fine").isFalse();

            assertThat(JdbcApply.run(c, tx, innoDb, ACCT, List.of(TWO_ROWS), true, HOOK).outcome())
                    .as("an engine WITH transactions keeps the words and the promise it always had")
                    .isEqualTo(ApplyOutcome.nothingChanged("Statement 1 of 1 would have changed 2 rows."
                            + " An edit may change exactly one. " + ROLLED_BACK));

            JdbcApply.Ran noRow = JdbcApply.run(c, tx, myIsam, ACCT, List.of(NO_ROW), true, HOOK);
            assertThat(noRow.outcome().state()).as("a statement that matched nothing changed nothing, on any engine")
                    .isEqualTo(ApplyOutcome.State.NOTHING_CHANGED);

            assertThat(JdbcApply.run(c, tx, myIsam, ACCT, List.of(ONE_ROW), true, HOOK).outcome().applied())
                    .as("and such a table is still edited, as it always was").isTrue();
        }
    }

    @ParameterizedTest
    @EnumSource(JdbcApply.Tx.class)
    @DisplayName("on a table whose engine could not be read, a refusal after anything ran is 'cannot tell', never 'rolled back'")
    void anUnreadableEngineIsNotTakenForOneWithTransactions(JdbcApply.Tx tx, @TempDir Path dir) throws SQLException {
        JdbcApply.Probe unread = new JdbcApply.Probe() {
            @Override
            public JdbcCore.TableEngine engine(Connection c, TableInfo table) {
                return JdbcCore.TableEngine.UNREAD;
            }
        };
        String cannotTell = " DB Studio could not confirm that acct is stored by an engine that has transactions, so"
                + " it cannot tell whether what had already run was undone. Re-run the query to see the table as it is.";
        try (Connection c = seeded(dir)) {
            assertThat(JdbcApply.run(c, tx, unread, ACCT, List.of(TWO_ROWS), true, HOOK).outcome())
                    .isEqualTo(new ApplyOutcome(ApplyOutcome.State.CANNOT_TELL,
                    "Statement 1 of 1 changed 2 rows. An edit may change exactly one." + cannotTell));
            ApplyOutcome noRow = JdbcApply.run(c, tx, unread, ACCT, List.of(NO_ROW), true, HOOK).outcome();
            assertThat(noRow.state()).as("one statement ran, and that is enough").isEqualTo(ApplyOutcome.State.CANNOT_TELL);
            assertThat(noRow.message()).endsWith(cannotTell);

            assertThat(JdbcApply.run(c, tx, unread, ACCT, List.of("DELETE FROM acct WHERE id = 2;"), true, HOOK).outcome())
                    .as("nothing ran, and that is known on any engine")
                    .isEqualTo(ApplyOutcome.nothingChanged(NOT_ONE_UPDATE));
            assertThat(JdbcApply.run(c, tx, unread, ACCT, List.of(ONE_ROW), true, HOOK).outcome().applied()).isTrue();
        }
    }

    @Test
    @DisplayName("a value the server changed to fit is refused like a wrong count, and so is a warning list nobody could read")
    void aValueStoredDifferentlyIsNotApplied(@TempDir Path dir) throws SQLException {
        JdbcCore.Stored[] says = {JdbcCore.Stored.AS_WRITTEN};
        JdbcCore.TableEngine[] engine = {new JdbcCore.TableEngine("InnoDB", Answer.YES)};
        JdbcApply.Probe warns = new JdbcApply.Probe() {
            @Override
            public JdbcCore.TableEngine engine(Connection c, TableInfo table) {
                return engine[0];
            }

            @Override
            public JdbcCore.Stored stored(Connection c) {
                return says[0];
            }
        };
        try (Connection c = seeded(dir)) {
            assertThat(JdbcApply.Probe.MYSQL_FAMILY.stored(c))
                    .as("the MySQL family IS asked: a SQLite that cannot answer is unread, not 'as written'")
                    .isEqualTo(JdbcCore.Stored.UNREAD);

            says[0] = new JdbcCore.Stored(Answer.YES, "Data truncated for column 'body' at row 1");
            assertThat(JdbcApply.run(c, JdbcApply.Tx.JDBC, warns, ACCT, List.of(ONE_ROW), true, HOOK).outcome())
                    .isEqualTo(ApplyOutcome.nothingChanged("Statement 1 of 1 would have stored a different value from"
                    + " the one typed: the server would have changed it to fit the column (Data truncated for column"
                    + " 'body' at row 1). " + ROLLED_BACK));
            assertThat(committed(dir)).isEqualTo(SEEDED);

            says[0] = JdbcCore.Stored.UNREAD;
            assertThat(JdbcApply.run(c, JdbcApply.Tx.JDBC, warns, ACCT, List.of(ONE_ROW), true, HOOK).outcome())
                    .isEqualTo(ApplyOutcome.nothingChanged("DB Studio could not read whether the server changed the"
                    + " value of statement 1 of 1 to fit the column. " + ROLLED_BACK));
            assertThat(committed(dir)).isEqualTo(SEEDED);

            engine[0] = new JdbcCore.TableEngine("MyISAM", Answer.NO);
            says[0] = new JdbcCore.Stored(Answer.YES, "Out of range");
            assertThat(JdbcApply.run(c, JdbcApply.Tx.JDBC, warns, ACCT, List.of(ONE_ROW), true, HOOK).outcome().message())
                    .as("where it cannot be undone it is not 'would have'")
                    .startsWith("Statement 1 of 1 stored a different value from the one typed: the server changed it"
                    + " to fit the column (Out of range). What had already run could not be undone");

            says[0] = JdbcCore.Stored.AS_WRITTEN;
            assertThat(JdbcApply.run(c, JdbcApply.Tx.JDBC, warns, ACCT, List.of(ONE_ROW), true, HOOK).outcome().applied())
                    .isTrue();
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

            assertThat(ran.outcome().state()).isEqualTo(ApplyOutcome.State.CANNOT_TELL);
            assertThat(ran.outcome().message()).isEqualTo("Statement 1 of 1 would have changed 2 rows."
                    + " An edit may change exactly one. The rollback failed (Some non-transactional changed tables"
                    + " couldn't be rolled back). " + CANNOT_TELL);
            assertThat(ran.connectionSuspect()).as("the rollback call itself returned: the transaction is over").isFalse();
            assertThat(c.getAutoCommit()).isTrue();
        }
    }

    @ParameterizedTest
    @EnumSource(JdbcApply.Tx.class)
    @DisplayName("a count of 0 on a connection that counts only changed rows is not blamed on a changed row alone")
    void zeroRowsOnAConnectionThatCountsOnlyChangesSaysSo(JdbcApply.Tx tx, @TempDir Path dir) throws SQLException {
        JdbcApply.Probe affectedRows = new JdbcApply.Probe() {
            @Override
            public boolean countsChangedRowsOnly(Connection c) {
                return true;
            }
        };
        try (Connection c = seeded(dir)) {
            assertThat(JdbcApply.run(c, tx, affectedRows, ACCT, List.of(NO_ROW), true, HOOK).outcome())
                    .isEqualTo(ApplyOutcome.nothingChanged("Statement 1 of 1 changed 0 rows. This connection counts"
                            + " only the rows whose values change (useAffectedRows=true), so the row has"
                            + " changed since the grid loaded, or it already holds this value, or the key as the"
                            + " grid shows it does not find the row (a key the grid cannot show exactly). Re-run"
                            + " the query and try again. " + ROLLED_BACK));
        }
    }

    @Test
    @DisplayName("a connection that died before anything ran is said as that: nothing was run, no failed rollback, and its owner is told")
    void aConnectionThatDiedWhileIdleRanNothing(@TempDir Path dir) throws SQLException {
        try (Connection real = seeded(dir)) {
            // pgJDBC's shape, measured: the server ended the session while it was idle, autocommit
            // goes off without a round trip, and the first thing asked fails
            List<String> called = new ArrayList<>();
            Connection dead = faulty(real, new Fault() {
                @Override
                public Object connection(Method method, Object[] args) throws SQLException {
                    called.add(method.getName());
                    if (method.getName().equals("isValid")) {
                        return Boolean.FALSE;
                    }
                    if (method.getName().equals("rollback") || method.getName().equals("createStatement")) {
                        throw new SQLException("This connection has been closed.");
                    }
                    return PASS;
                }
            });
            JdbcApply.Probe unanswered = new JdbcApply.Probe() {
                @Override
                public JdbcApply.Literals literals(Connection c) {
                    return new JdbcApply.Literals(false, Boolean.TRUE,
                            List.of(OneUpdate.Reading.postgres(true), OneUpdate.Reading.postgres(false)));
                }
            };

            JdbcApply.Ran ran = JdbcApply.run(dead, JdbcApply.Tx.JDBC, unanswered, ACCT, List.of(TWO_ROWS), true, HOOK);

            assertThat(ran.outcome()).isEqualTo(ApplyOutcome.nothingChanged(
                    "This connection stopped answering before anything was run. Nothing was changed."));
            assertThat(ran.connectionSuspect()).as("so that its owner opens another").isTrue();
            assertThat(called).as("nothing is rolled back on a connection that does not answer")
                    .doesNotContain("rollback", "commit");
        }
        assertThat(committed(dir)).isEqualTo(SEEDED);
    }

    @Test
    @DisplayName("a connection that is found dead when Apply tries to begin is the same answer")
    void aConnectionDeadAtBeginRanNothing(@TempDir Path dir) throws SQLException {
        try (Connection real = seeded(dir)) {
            // MariaDB Connector/J's shape, measured: setAutoCommit(false) is a round trip, and fails
            Connection dead = faulty(real, new Fault() {
                @Override
                public Object connection(Method method, Object[] args) throws SQLException {
                    if (method.getName().equals("isValid")) {
                        return Boolean.FALSE;
                    }
                    if (method.getName().equals("setAutoCommit")) {
                        throw new SQLException("Socket error");
                    }
                    return PASS;
                }
            });

            JdbcApply.Ran ran = apply(dead, JdbcApply.Tx.JDBC, TWO_ROWS);

            assertThat(ran.outcome()).isEqualTo(ApplyOutcome.nothingChanged(
                    "This connection stopped answering before anything was run. Nothing was changed."));
            assertThat(ran.connectionSuspect()).isTrue();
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
            public JdbcApply.Literals literals(Connection c) {
                try {
                    autocommitWhenAsked.add(c.getAutoCommit());
                } catch (SQLException e) {
                    throw new IllegalStateException(e);
                }
                return new JdbcApply.Literals(true, Boolean.FALSE, List.of(OneUpdate.Reading.mySql(false, false)));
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

            // written for "no escapes": right for this session, so it runs
            assertThat(JdbcApply.run(c, tx, noEscapesNow, ACCT, List.of(withBackslash), false, HOOK)
                    .outcome().applied()).isTrue();
            // no backslash anywhere: both ways of writing give the same text
            assertThat(JdbcApply.run(c, tx, noEscapesNow, ACCT,
                    List.of("UPDATE acct SET body = 'plain' WHERE id = 2;"), true, HOOK).outcome().applied()).isTrue();
            assertThat(autocommitWhenAsked).as("the session is asked how it reads its quotes on every Apply:"
                    + " the answer is also what each statement is read with before it runs").hasSize(3);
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
