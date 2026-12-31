package org.nmox.studio.dbstudio.engine;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.nmox.studio.dbstudio.model.ColumnInfo;
import org.nmox.studio.dbstudio.model.ConnectionSpec;
import org.nmox.studio.dbstudio.model.DbEngine;
import org.nmox.studio.dbstudio.model.TableInfo;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * What only a REAL MariaDB or MySQL can answer, asked of both through
 * the one driver DB Studio ships for them (MariaDB Connector/J).
 * {@link MariaDbLiveTest} and {@link MySqlLiveTest} are the two servers;
 * each is skipped unless its system property names one. A test signs in
 * as {@code root} and OWNS two databases, which it drops and makes
 * again: {@code nmox_live} and {@code nmox_live_other}.
 *
 * <p>First run: 3.13.3 against MariaDB 11.8 (the two questions it asked
 * then are the first two tests here). 3.13.4 added MySQL 8.4 and the
 * third test, which failed on both servers before that release's fix.
 */
abstract class MySqlFamilyLive {

    /** The system property that names this server as {@code host:port}. */
    abstract String property();

    abstract DbEngine engine();

    /** MariaDB lists a temporary table in its catalog; MySQL 8.4 keeps it out of every catalog. */
    abstract boolean listsTemporaryTables();

    private DbClient client() {
        return client(false);
    }

    /** {@code secure} is the dialog's Use TLS; the server's certificate is the one it made itself at its first start. */
    DbClient client(boolean secure) {
        String[] hostPort = System.getProperty(property()).split(":");
        return new DbClient(new ConnectionSpec("live", "live", engine(),
                hostPort[0], Integer.parseInt(hostPort[1]), "nmox_live", "root", "", secure),
                LivePassword.of(property()).toCharArray());
    }

    /** What a MySQL-family server is asked about a table when its grid is armed. */
    private static Undo undoOf(DbClient client, String table) {
        return client.undo(new TableInfo("nmox_live", "", table, "TABLE"));
    }

    private static void run(DbClient client, String script) {
        for (QueryResult r : client.runConsole(script, 10)) {
            assertThat(r.error()).as(r.statement()).isNull();
        }
    }

    private static List<List<String>> rows(DbClient client, String select) {
        QueryResult r = client.runConsole(select, 10).get(0);
        assertThat(r.error()).as(select).isNull();
        return r.rows();
    }

    /** What the console answers a grid with, once a statement has run on its connection that is not known harmless. */
    static final ApplyOutcome LATER_STATEMENT = new ApplyOutcome(ApplyOutcome.State.LATER_STATEMENT,
            "A later statement on this connection may have changed which table a name means or how a value reads,"
            + " so nothing was run. Re-run the query to edit.");

    /** Runs on the client's own session without the console seeing it. */
    private static void unseen(DbClient client, String sql) {
        try {
            java.lang.reflect.Field held = DbClient.class.getDeclaredField("connection");
            held.setAccessible(true);
            exec((Connection) held.get(client), sql);
        } catch (ReflectiveOperationException | SQLException e) {
            throw new AssertionError(sql, e);
        }
    }

    /**
     * The fourth review's {@code Win}, without the window: a name means
     * another table by the time Apply runs, in the same script and by a
     * later run. And the words that end a transaction, which change no
     * name on this family.
     */
    @Test
    @DisplayName("live: a grid read before its name could come to mean another table is not edited, in the same script or by a later run; COMMIT and ROLLBACK take no table back here")
    void aNameThatMayMeanAnotherTable() throws SQLException {
        String make = "CREATE TEMPORARY TABLE plain (id int primary key, body text); INSERT INTO plain VALUES (1, 'temp one');";
        java.util.Map<String, String> scripts = new java.util.LinkedHashMap<>();
        scripts.put(make + " SELECT * FROM plain; DROP TEMPORARY TABLE plain;", "");
        scripts.put("SELECT * FROM plain; " + make, "DROP TEMPORARY TABLE plain;");
        scripts.put("SELECT * FROM plain; CREATE TABLE next LIKE plain; INSERT INTO next VALUES (1, 'other');"
                + " RENAME TABLE plain TO old, next TO plain;", "RENAME TABLE plain TO next, old TO plain; DROP TABLE next;");
        try (DbClient client = client(); Connection admin = raw("")) {
            assertThat(client.open()).isNull();
            seed(client);
            for (java.util.Map.Entry<String, String> script : scripts.entrySet()) {
                QueryResult grid = client.runConsole(script.getKey(), 10).stream().filter(QueryResult::isResultSet)
                        .findFirst().orElseThrow();
                EditGate.Decision decision = EditGate.decide(engine(), DbEngine.Kind.SQL, grid, client.listTables(),
                        EditGate.Source.of(client));
                assertThat(decision.reason()).as(script.getKey()).isEqualTo("Read-only \u2014 run the query again to"
                        + " edit: a later statement on this connection may have changed which table a name means or"
                        + " how a value reads");
                if (!script.getValue().isEmpty()) {
                    run(client, script.getValue());
                }
            }
            EditSession before = armedForReal(client, "SELECT * FROM plain;").session();
            before.edit(0, 1, "typed");
            List<String> shown = before.statements(engine());
            run(client, make);
            assertThat(before.applyTo(client, shown)).as("a later run").isEqualTo(LATER_STATEMENT);
            assertThat(before.stale()).isTrue();

            // nothing open: COMMIT and ROLLBACK end nothing, and a temporary table outlives both
            for (String end : List.of("COMMIT", "ROLLBACK")) {
                run(client, "REPLACE INTO plain VALUES (1, 'temp one');");
                EditSession held = armedForReal(client, "SELECT * FROM plain;").session();
                held.edit(0, 1, "typed");
                run(client, end + "; REPLACE INTO plain VALUES (1, 'temp one');");
                assertThat(held.applyTo(client, held.statements(engine())).state()).as(end)
                        .isEqualTo(ApplyOutcome.State.APPLIED);
                assertThat(rows(client, "SELECT body FROM plain;")).as("the temporary one").containsExactly(List.of("typed"));
            }
            try (Statement st = admin.createStatement();
                 java.sql.ResultSet rs = st.executeQuery("SELECT group_concat(body ORDER BY id) FROM plain")) {
                assertThat(rs.next()).isTrue();
                assertThat(rs.getString(1)).as("the real table, from a second connection").isEqualTo("one,two");
            }
        }
    }

    /**
     * The fifth review's first blocker, on this family: what a statement
     * did, not what it says. The state of the transaction is read from the
     * driver's own copy of the server's last answer, so a person's
     * {@code FOUND_ROWS()} and {@code SHOW WARNINGS} still answer them.
     */
    @Test
    @DisplayName("live: a statement that failed or was cancelled, and one after which the open transaction is over, end the grids before them; asking disturbs no counter")
    void whatBecameOfAStatementEndsGrids() throws Exception {
        try (DbClient client = client()) {
            assertThat(client.open()).isNull();
            seed(client);
            java.util.Map<String, Boolean> after = new java.util.LinkedHashMap<>();
            after.put("SELECT * FROM nowhere", true);
            after.put("INSERT INTO plain VALUES (1, 'again')", true);
            after.put("SELECT 1; INSERT INTO plain VALUES (3, 'three')", false);
            after.put("START TRANSACTION", false);
            after.put("SELECT 1", false); // the transaction is still open, and this grid was read in it
            after.put("COMMIT", true);
            after.put("COMMIT WORK", false); // nothing open
            after.put("BEGIN", false);
            after.put("ROLLBACK", true);
            for (java.util.Map.Entry<String, Boolean> one : after.entrySet()) {
                QueryResult grid = client.runConsole("SELECT * FROM plain ORDER BY id", 10).get(0);
                client.runConsole(one.getKey(), 10);
                assertThat(client.movedOnFrom(grid.session())).as(one.getKey()).isEqualTo(one.getValue());
            }

            QueryResult grid = client.runConsole("SELECT * FROM plain", 10).get(0);
            java.util.concurrent.CompletableFuture<List<QueryResult>> sleeping =
                    java.util.concurrent.CompletableFuture.supplyAsync(() -> client.runConsole("SELECT SLEEP(20)", 10));
            Thread.sleep(700);
            client.cancel();
            QueryResult slept = sleeping.get(15, java.util.concurrent.TimeUnit.SECONDS).get(0);
            System.out.println("[live] a cancelled SLEEP: " + slept.error() + " " + slept.rows());
            assertThat(client.movedOnFrom(grid.session())).as("cancelled, with an error or without one").isTrue();
            assertThat(client.isOpen()).isTrue();

            List<QueryResult> counted = client.runConsole("SELECT SQL_CALC_FOUND_ROWS id FROM plain LIMIT 1;"
                    + " SELECT FOUND_ROWS(); UPDATE plain SET body = concat(body, '!'); SELECT ROW_COUNT();"
                    + " SELECT CAST('x' AS SIGNED); SHOW WARNINGS", 10);
            assertThat(counted).extracting(QueryResult::error).containsOnlyNulls();
            assertThat(counted.get(1).rows()).containsExactly(List.of("3"));
            assertThat(counted.get(3).rows()).containsExactly(List.of("3"));
            assertThat(counted.get(5).rows()).hasSize(1).first().asString().contains("1292");
        }
    }

    private static void seed(DbClient client) {
        run(client, "DROP DATABASE IF EXISTS nmox_live; CREATE DATABASE nmox_live; USE nmox_live;"
                + " DROP DATABASE IF EXISTS nmox_live_other; CREATE DATABASE nmox_live_other;"
                + " CREATE TABLE plain (id int primary key, body text);"
                + " INSERT INTO plain VALUES (1, 'one'), (2, 'two');"
                + " CREATE VIEW plain_view AS SELECT * FROM plain;");
    }

    private EditGate.Decision gate(DbClient client, String select) {
        QueryResult grid = client.runConsole(select, 10).get(0);
        assertThat(grid.error()).as(select).isNull();
        return EditGate.decide(engine(), DbEngine.Kind.SQL, grid, client.listTables(),
                client::columns, client::backslashEscapes);
    }

    /** Edits the grid's first row through the gate and Apply's own path; returns the statements run. */
    private List<String> editFirstRow(DbClient client, String select, int column, String typed) {
        EditGate.Decision decision = gate(client, select);
        assertThat(decision.reason()).as(select).isNull();
        decision.session().edit(0, column, typed);
        List<String> statements = decision.session().statements(engine());
        statements.forEach(sql -> System.out.println("[live] " + sql));
        assertThat(decision.session().applyTo(client, statements))
                .as("one cell edited, one row written and committed: %s", statements)
                .isEqualTo(new ApplyOutcome(ApplyOutcome.State.APPLIED, ""));
        assertThat(rows(client, "SELECT @@autocommit;")).as("and the session is back in autocommit")
                .containsExactly(List.of("1"));
        return statements;
    }

    private static final String ROLLED_BACK = "Nothing was changed: the transaction was rolled back.";
    private static final String IN_TRANSACTION = "This session is already inside a transaction."
            + " Apply commits its own change or rolls it back, and will do neither to work it did not start."
            + " Nothing was run. Commit or roll back in the console, then run the query again."
            + " A transaction begun with XA START is ended with XA END, and then XA ROLLBACK or"
            + " XA COMMIT \u2026 ONE PHASE. After XA PREPARE it is ended with XA ROLLBACK or XA COMMIT alone.";
    private static final String AUTOCOMMIT_OFF = "This session has autocommit off, so whatever Apply ran would join"
            + " a transaction it did not start. Nothing was run. Run SET autocommit=1 in the console (it commits"
            + " what is pending), then run the query again.";
    private static final String CANNOT_TELL = "DB Studio cannot tell whether anything was changed."
            + " Re-run the query to see the table as it is.";
    private static final String DROPPED = " DB Studio closed this connection, because it could not vouch for the"
            + " state it was left in. The next query opens a new one, without anything that was SET in the old session. Changes that were not committed there are undone.";
    private static final TableInfo PLAIN = new TableInfo("nmox_live", "", "plain", "TABLE");
    private static final List<List<String>> PLAIN_SEEDED = List.of(List.of("1", "one"), List.of("2", "two"));

    /**
     * The 3.14 review's statement for this family. In the default mode
     * {@code '\''} is one literal holding a quote, so what follows it is
     * SQL: the UPDATE has lost its WHERE, and a COMMIT and a DELETE come
     * after. On a URL with {@code allowMultiQueries=true} (a Services
     * connection can carry one) the driver sends all of it.
     */
    private static final String SMUGGLED = "UPDATE `nmox_live`.`plain` SET `body` = '\\''; COMMIT;"
            + " DELETE FROM nmox_live.plain WHERE id = 2; -- ' WHERE `id` = 1;";

    /** A connection of this test's own, on the URL DbClient writes plus {@code extra}. */
    private Connection raw(String extra) throws SQLException {
        String[] hostPort = System.getProperty(property()).split(":");
        java.util.Properties sign = new java.util.Properties();
        sign.setProperty("user", "root");
        sign.setProperty("password", LivePassword.of(property()));
        return DriverManager.getConnection("jdbc:mariadb://" + hostPort[0] + ":" + hostPort[1]
                + "/nmox_live?sslMode=disable&allowPublicKeyRetrieval=true" + extra, sign);
    }

    private static void exec(Connection c, String... statements) throws SQLException {
        try (Statement st = c.createStatement()) {
            for (String sql : statements) {
                st.execute(sql);
            }
        }
    }

    /** {@link JdbcApply.Probe#MYSQL_FAMILY} with one answer changed: how the session is said to read its quotes. */
    private static final class Misreading implements JdbcApply.Probe {
        private static final JdbcApply.Probe REAL = JdbcApply.Probe.MYSQL_FAMILY;

        @Override
        public JdbcApply.Literals literals(Connection c) {
            return new JdbcApply.Literals(true, Boolean.TRUE, List.of(OneUpdate.Reading.mySql(false, false)));
        }

        @Override
        public JdbcApply.Standing standing(Connection c) {
            return REAL.standing(c);
        }

        @Override
        public String autocommitOff() {
            return REAL.autocommitOff();
        }

        @Override
        public JdbcCore.TableEngine engine(Connection c, TableInfo table) {
            return REAL.engine(c, table);
        }

        @Override
        public boolean mustBeOpen(boolean answered, boolean changedRow, JdbcCore.TableEngine engine) {
            return REAL.mustBeOpen(answered, changedRow, engine);
        }

        @Override
        public Answer transactionOpen(Connection c) {
            return REAL.transactionOpen(c);
        }

        @Override
        public String incompleteRollback(Connection c) {
            return REAL.incompleteRollback(c);
        }

        @Override
        public boolean countsChangedRowsOnly(Connection c) {
            return REAL.countsChangedRowsOnly(c);
        }
    }

    /**
     * {@link JdbcApply.Probe#MYSQL_FAMILY}, with someone else committing
     * on the connection the first time Apply asks whether its transaction
     * is still open: after statement 1 has changed a row, before statement
     * 2 is sent.
     */
    private static final class Interrupted implements JdbcApply.Probe {
        private static final JdbcApply.Probe REAL = JdbcApply.Probe.MYSQL_FAMILY;
        private int asked;

        @Override
        public JdbcApply.Literals literals(Connection c) {
            return REAL.literals(c);
        }

        @Override
        public JdbcApply.Standing standing(Connection c) {
            return REAL.standing(c);
        }

        @Override
        public JdbcCore.TableEngine engine(Connection c, TableInfo table) {
            return REAL.engine(c, table);
        }

        @Override
        public boolean mustBeOpen(boolean answered, boolean changedRow, JdbcCore.TableEngine engine) {
            return REAL.mustBeOpen(answered, changedRow, engine);
        }

        @Override
        public Answer transactionOpen(Connection c) {
            if (++asked == 1) {
                try {
                    c.commit();
                } catch (SQLException e) {
                    throw new IllegalStateException(e);
                }
            }
            return REAL.transactionOpen(c);
        }

        @Override
        public String incompleteRollback(Connection c) {
            return REAL.incompleteRollback(c);
        }
    }

    /**
     * A {@code java.sql.Connection} and nothing more: no
     * {@code getContext()}, and an autocommit flag that is the wrapper's
     * own. That is the shape of Oracle's Connector/J as the 3.14 review
     * traced it (no jar here to run): a typed {@code START TRANSACTION} or
     * {@code SET autocommit=0} never reaches anything the driver reports.
     */
    private static Connection silentDriver(Connection real) {
        boolean[] autocommit = {true};
        return (Connection) java.lang.reflect.Proxy.newProxyInstance(MySqlFamilyLive.class.getClassLoader(),
                new Class<?>[]{Connection.class}, (proxy, method, args) -> {
                    if (method.getName().equals("getAutoCommit")) {
                        return autocommit[0];
                    }
                    if (method.getName().equals("setAutoCommit")) {
                        autocommit[0] = (Boolean) args[0];
                    }
                    return JdbcApplyTest.invoke(real, method, args);
                });
    }

    /** Leaves the server as it was handed over: the one database the container was started with, empty. */
    @org.junit.jupiter.api.AfterEach
    void leaveNothingBehind() {
        try (DbClient client = client()) {
            if (client.open() == null) {
                client.runConsole("DROP DATABASE IF EXISTS nmox_live_other; DROP DATABASE IF EXISTS nmox_live;"
                        + " CREATE DATABASE nmox_live;", 10);
            }
        }
    }

    @Test
    @DisplayName("live: a COMMIT smuggled past the console's reading is refused before it runs, on a connection that would have sent all of it")
    void aSmuggledCommitIsRefusedBeforeItRuns() throws SQLException {
        try (DbClient client = client()) {
            assertThat(client.open()).isNull();
            seed(client);
            assertThat(SqlSplitter.split(SMUGGLED)).as("the console's reading: one statement").hasSize(1);

            try (Connection c = raw("&allowMultiQueries=true")) {
                JdbcApply.Ran ran = JdbcApply.run(c, engine(), PLAIN, List.of(SMUGGLED), true, new JdbcCore.CancelHook());

                System.out.println("[live] " + ran);
                assertThat(ran.outcome()).isEqualTo(ApplyOutcome.nothingChanged("Statement 1 of 1 does not read as"
                        + " one UPDATE in this session, so none of the statements was run. " + ROLLED_BACK));
                assertThat(ran.connectionSuspect()).isFalse();
                assertThat(c.getAutoCommit()).isTrue();
                assertThat(rows(client, "SELECT id, body FROM plain ORDER BY id;"))
                        .as("and it is true: every row is as it was").isEqualTo(PLAIN_SEEDED);

                // under NO_BACKSLASH_ESCAPES the same text is one UPDATE of one row, and runs as one
                exec(c, "SET SESSION sql_mode = 'NO_BACKSLASH_ESCAPES'");
                assertThat(JdbcApply.run(c, engine(), PLAIN, List.of(SMUGGLED), false, new JdbcCore.CancelHook())
                        .outcome()).isEqualTo(new ApplyOutcome(ApplyOutcome.State.APPLIED, ""));
                assertThat(rows(client, "SELECT id, body FROM plain ORDER BY id;")).containsExactly(
                        List.of("1", "\\'; COMMIT; DELETE FROM nmox_live.plain WHERE id = 2; -- "), List.of("2", "two"));
            }
            // and through DB Studio's own connection, which does not allow multi-queries
            run(client, "UPDATE plain SET body = 'one' WHERE id = 1;");
            assertThat(client.applyEdits(PLAIN, List.of(SMUGGLED), true).message())
                    .startsWith("Statement 1 of 1 does not read as one UPDATE in this session");
            assertThat(rows(client, "SELECT id, body FROM plain ORDER BY id;")).isEqualTo(PLAIN_SEEDED);
        }
    }

    /**
     * The second net, held against the real server by taking the first
     * one away: a probe that says the session does not escape when it
     * does. The driver then sends all three statements.
     */
    @Test
    @DisplayName("live: when the server did run more than one statement, Apply says it cannot tell, never that nothing was changed")
    void whenMoreThanOneStatementRanNobodyClaimsARollback() throws SQLException {
        try (DbClient client = client()) {
            assertThat(client.open()).isNull();
            seed(client);
            try (Connection c = raw("&allowMultiQueries=true")) {
                JdbcApply.Ran ran = JdbcApply.run(c, JdbcApply.Tx.JDBC, new Misreading(), PLAIN, List.of(SMUGGLED),
                        true, new JdbcCore.CancelHook());

                System.out.println("[live] " + ran);
                assertThat(ran.outcome()).isEqualTo(new ApplyOutcome(ApplyOutcome.State.CANNOT_TELL,
                        "Statement 1 of 1 did not run as one UPDATE: the database ran more than one statement,"
                        + " or answered with rows. " + CANNOT_TELL));
                assertThat(ran.connectionSuspect()).isTrue();
            }
            List<List<String>> after = rows(client, "SELECT id, body FROM plain ORDER BY id;");
            System.out.println("[live] the table after it: " + after);
            assertThat(after).as("the measured damage, the same on both servers: the UPDATE that lost its WHERE"
                    + " was committed by the COMMIT that followed it (the DELETE fell into a new transaction, which"
                    + " Apply's rollback did undo). That is why 'nothing was changed' may never be said here")
                    .containsExactly(List.of("1", "'"), List.of("2", "'"));
        }
    }

    /**
     * Item 3 of the 3.14 review. MariaDB answers {@code @@in_transaction};
     * MySQL 8.4 has no such variable and answers by refusing
     * {@code SET TRANSACTION}; both answer {@code @@autocommit}. The last
     * block is a driver that reports nothing, in front of the real server.
     */
    @Test
    @DisplayName("live: the SERVER says whether the session is in a transaction or has autocommit off, to a driver that reports neither")
    void theServerIsAskedNotOnlyTheDriver() throws SQLException {
        try (DbClient client = client()) {
            assertThat(client.open()).isNull();
            seed(client);
            try (Connection c = raw("")) {
                assertThat(JdbcCore.mySqlAutocommit(c)).isEqualTo(Answer.YES);
                assertThat(JdbcCore.mySqlInTransaction(c)).as("idle").isEqualTo(Answer.NO);
                String isolation = rows(client, "SELECT @@transaction_isolation;").get(0).get(0);

                exec(c, "START TRANSACTION");
                assertThat(JdbcCore.mySqlInTransaction(c)).as("after a typed START TRANSACTION").isEqualTo(Answer.YES);
                assertThat(JdbcCore.driverTransactionOpen(c)).as("the driver's bit agrees").isEqualTo(Answer.YES);
                exec(c, "COMMIT");
                assertThat(JdbcCore.mySqlInTransaction(c)).isEqualTo(Answer.NO);

                exec(c, "SET autocommit=0");
                assertThat(JdbcCore.mySqlAutocommit(c)).isEqualTo(Answer.NO);
                assertThat(JdbcCore.mySqlInTransaction(c)).as("autocommit off alone opens nothing").isEqualTo(Answer.NO);
                exec(c, "UPDATE plain SET body = 'pending' WHERE id = 2");
                assertThat(JdbcCore.mySqlInTransaction(c)).as("a write to InnoDB does").isEqualTo(Answer.YES);
                assertThat(JdbcCore.driverTransactionOpen(c)).isEqualTo(Answer.YES);
                exec(c, "ROLLBACK", "SET autocommit=1");
                assertThat(JdbcCore.mySqlInTransaction(c)).isEqualTo(Answer.NO);
                exec(c, "START TRANSACTION");
                assertThat(JdbcCore.mySqlInTransaction(c)).isEqualTo(Answer.YES);
                exec(c, "ROLLBACK");
                try (Statement st = c.createStatement();
                     java.sql.ResultSet rs = st.executeQuery("SELECT @@transaction_isolation")) {
                    assertThat(rs.next()).isTrue();
                    assertThat(rs.getString(1)).as("asking changed nothing about the session").isEqualTo(isolation);
                }

                // the driver that says nothing
                Connection silent = silentDriver(c);
                List<String> edit = List.of("UPDATE `nmox_live`.`plain` SET `body` = 'EDITED' WHERE `id` = 1;");
                assertThat(JdbcCore.driverTransactionOpen(silent)).as("this driver has no answer").isEqualTo(Answer.UNKNOWN);

                exec(c, "START TRANSACTION", "UPDATE plain SET body = 'typed' WHERE id = 2");
                assertThat(silent.getAutoCommit()).as("and its flag still says autocommit").isTrue();
                assertThat(JdbcApply.run(silent, engine(), PLAIN, edit, true, new JdbcCore.CancelHook()).outcome())
                        .isEqualTo(ApplyOutcome.nothingChanged(IN_TRANSACTION));
                assertThat(JdbcCore.mySqlInTransaction(c)).as("the typed transaction is still open").isEqualTo(Answer.YES);
                assertThat(rows(client, "SELECT id, body FROM plain ORDER BY id;"))
                        .as("neither committed nor joined").isEqualTo(PLAIN_SEEDED);
                exec(c, "ROLLBACK");

                exec(c, "SET autocommit=0");
                assertThat(silent.getAutoCommit()).isTrue();
                assertThat(JdbcApply.run(silent, engine(), PLAIN, edit, true, new JdbcCore.CancelHook()).outcome())
                        .isEqualTo(ApplyOutcome.nothingChanged(AUTOCOMMIT_OFF));
                exec(c, "SET autocommit=1");

                assertThat(JdbcApply.run(silent, engine(), PLAIN, edit, true, new JdbcCore.CancelHook()).outcome())
                        .as("and through that driver a clear session is edited, the server being asked instead")
                        .isEqualTo(new ApplyOutcome(ApplyOutcome.State.APPLIED, ""));
                assertThat(rows(client, "SELECT id, body FROM plain ORDER BY id;"))
                        .containsExactly(List.of("1", "EDITED"), List.of("2", "two"));
            }
        }
    }

    /**
     * Item 4 of the 3.14 review, on this family: a Services connection is
     * shared, and a {@code commit()} by someone else between two of
     * Apply's statements keeps the first. It is noticed twice over here:
     * by the driver's own bit, and, through a driver that reports nothing,
     * by the server (MariaDB's {@code @@in_transaction}, MySQL's refusal
     * or acceptance of {@code SET TRANSACTION}).
     */
    @Test
    @DisplayName("live: a commit by someone else between Apply's statements is noticed, by the driver's bit and by the server alone, and the next statement is not sent")
    void aForeignCommitBetweenStatementsIsNoticed() throws SQLException {
        List<String> edits = List.of("UPDATE `nmox_live`.`plain` SET `body` = 'KEPT' WHERE `id` = 1;",
                "UPDATE `nmox_live`.`plain` SET `body` = 'EDITED' WHERE `id` = 2;");
        ApplyOutcome lost = new ApplyOutcome(ApplyOutcome.State.CANNOT_TELL,
                "The transaction Apply began was ended before Apply ended it: by a statement that commits,"
                + " or by something else using this connection. " + CANNOT_TELL);
        try (DbClient client = client()) {
            assertThat(client.open()).isNull();
            seed(client);
            try (Connection c = raw("")) {
                JdbcApply.Ran ran = JdbcApply.run(c, JdbcApply.Tx.JDBC, new Interrupted(), PLAIN, edits, true,
                        new JdbcCore.CancelHook());
                System.out.println("[live] " + engine() + " foreign commit, driver's bit: " + ran);
                assertThat(ran.outcome()).isEqualTo(lost);
                assertThat(ran.connectionSuspect()).isTrue();
                assertThat(rows(client, "SELECT id, body FROM plain ORDER BY id;"))
                        .as("statement 1 was kept by that commit, and statement 2 was never sent")
                        .containsExactly(List.of("1", "KEPT"), List.of("2", "two"));
                assertThat(c.getAutoCommit()).isTrue();

                exec(c, "UPDATE plain SET body = 'one' WHERE id = 1");
                Connection silent = silentDriver(c);
                assertThat(JdbcCore.driverTransactionOpen(silent)).as("this driver has no answer").isEqualTo(Answer.UNKNOWN);
                ran = JdbcApply.run(silent, JdbcApply.Tx.JDBC, new Interrupted(), PLAIN, edits, true,
                        new JdbcCore.CancelHook());
                System.out.println("[live] " + engine() + " foreign commit, server alone: " + ran);
                assertThat(ran.outcome()).isEqualTo(lost);
                assertThat(ran.connectionSuspect()).isTrue();
                assertThat(rows(client, "SELECT id, body FROM plain ORDER BY id;"))
                        .containsExactly(List.of("1", "KEPT"), List.of("2", "two"));
                assertThat(JdbcCore.mySqlAutocommit(c)).as("and the session is back in autocommit")
                        .isEqualTo(Answer.YES);
            }
        }
    }

    @Test
    @DisplayName("live: Cancel while a statement of Apply's waits on someone else's lock stops it, rolls back, and says that it was a Cancel")
    void cancelDuringALockWaitRollsBack() throws Exception {
        java.util.concurrent.ExecutorService pool = java.util.concurrent.Executors.newSingleThreadExecutor();
        try (DbClient client = client(); DbClient holder = client(); DbClient watcher = client()) {
            assertThat(client.open()).isNull();
            seed(client);
            assertThat(holder.open()).isNull();
            assertThat(watcher.open()).isNull();
            String applies = rows(client, "SELECT connection_id();").get(0).get(0);
            run(holder, "START TRANSACTION; UPDATE plain SET body = 'held' WHERE id = 2;");
            try {
                java.util.concurrent.Future<ApplyOutcome> applying = pool.submit(() -> client.applyEdits(PLAIN, List.of(
                        "UPDATE `nmox_live`.`plain` SET `body` = 'EDITED 1' WHERE `id` = 1;",
                        "UPDATE `nmox_live`.`plain` SET `body` = 'EDITED 2' WHERE `id` = 2;"), true));
                long deadline = System.nanoTime() + java.util.concurrent.TimeUnit.SECONDS.toNanos(15);
                // this Apply's own wait: someone else on the server may be waiting on a lock too
                while (!rows(watcher, "SELECT count(*) FROM information_schema.innodb_trx WHERE trx_state = 'LOCK WAIT'"
                        + " AND trx_mysql_thread_id = " + applies + ";").equals(List.of(List.of("1")))) {
                    if (applying.isDone()) {
                        org.junit.jupiter.api.Assertions.fail("Apply came back without waiting: " + applying.get());
                    }
                    if (System.nanoTime() > deadline) {
                        org.junit.jupiter.api.Assertions.fail("statement 2 never came to wait on the lock: " + rows(watcher,
                                "SELECT trx_state, trx_query FROM information_schema.innodb_trx;"));
                    }
                    // not faster: InnoDB serves innodb_trx from a cache it refreshes only when
                    // the table has not been READ for 100 ms, so a 50 ms poll never sees a change
                    // (measured on both servers, 2026-12-23: fifteen seconds of [RUNNING] alone)
                    Thread.sleep(300);
                }
                assertThat(applying.isDone()).as("Apply is waiting, inside its transaction").isFalse();

                client.cancel(); // what the Cancel button does, from another thread, without the monitor

                ApplyOutcome outcome = applying.get(15, java.util.concurrent.TimeUnit.SECONDS);
                System.out.println("[live] " + outcome);
                assertThat(outcome).isEqualTo(ApplyOutcome.nothingChanged(
                        "Apply was cancelled at statement 2 of 2. " + ROLLED_BACK));
            } finally {
                holder.runConsole("ROLLBACK;", 10);
            }
            assertThat(rows(watcher, "SELECT id, body FROM plain ORDER BY id;"))
                    .as("statement 1 went back too").isEqualTo(PLAIN_SEEDED);
            assertThat(rows(client, "SELECT @@autocommit;")).containsExactly(List.of("1"));
            assertThat(client.applyEdits(PLAIN, List.of(
                    "UPDATE `nmox_live`.`plain` SET `body` = 'EDITED' WHERE `id` = 1;"), true).applied())
                    .as("and the same connection applies the next edit: that Cancel is not remembered").isTrue();
        } finally {
            pool.shutdownNow();
        }
    }

    private CancelRoute route(CancelRoute.Does does) throws java.io.IOException {
        return new CancelRoute(Integer.parseInt(System.getProperty(property()).split(":")[1]), does);
    }

    private DbClient over(CancelRoute route) {
        return new DbClient(new ConnectionSpec("live", "live", engine(), "127.0.0.1", route.port(), "nmox_live",
                "root", "", false), LivePassword.of(property()).toCharArray());
    }

    @Test
    @DisplayName("live: ten seconds from the press on a route that goes silent under the statement, on one that swallows the Cancel; a Cancel answered after four seconds costs nothing")
    void tenSecondsFromThePress() throws Exception {
        try (DbClient admin = client()) {
            assertThat(admin.open()).isNull();
            seed(admin);
        }
        TenSeconds.check(this::route, this::over, "SELECT SLEEP(30)", "INSERT INTO plain VALUES (3, 'after')",
                "SELECT count(*) FROM plain", this::client);
    }

    /** The fourth review's {@code Kill killcut}: 45 seconds, and still waiting. */
    @org.junit.jupiter.params.ParameterizedTest(name = "in the middle of a statement: {0}")
    @org.junit.jupiter.params.provider.ValueSource(booleans = {false, true})
    @DisplayName("live: a Cancel whose connection opens and never answers is waited for ten seconds; the edit is rolled back, the connection closed, and its grids are done with")
    void aCancelThatIsNeverAnsweredIsNotWaitedForForever(boolean running) throws Exception {
        java.util.concurrent.ExecutorService pool = java.util.concurrent.Executors.newCachedThreadPool();
        try (CancelRoute proxy = route(CancelRoute.Does.SWALLOW);
             DbClient holder = client(); DbClient watcher = client();
             DbClient client = over(proxy)) {
            assertThat(watcher.open()).isNull();
            seed(watcher);
            assertThat(holder.open()).isNull();
            EditSession session = armedForReal(client, "SELECT * FROM plain ORDER BY id;").session();
            session.edit(0, 1, "EDITED 1");
            session.edit(1, 1, "EDITED 2");
            java.lang.reflect.Field held = DbClient.class.getDeclaredField("connection");
            held.setAccessible(true);
            assertThat(((Connection) held.get(client)).getNetworkTimeout())
                    .as("the limit is on the Cancel's connection, not on the user's own statements").isZero();
            String applies = rows(client, "SELECT connection_id();").get(0).get(0);
            run(holder, "START TRANSACTION; UPDATE plain SET body = 'held' WHERE id = 2;");
            java.util.concurrent.Future<ApplyOutcome> applying = pool.submit(
                    // with a grid behind them the rows are asked about first, and that is what waits
                    () -> running ? client.applyEdits(PLAIN, session.statements(engine()), true)
                            : session.applyTo(client, session.statements(engine())));
            long deadline = System.nanoTime() + java.util.concurrent.TimeUnit.SECONDS.toNanos(15);
            while (!rows(watcher, "SELECT count(*) FROM information_schema.innodb_trx WHERE trx_state = 'LOCK WAIT'"
                    + " AND trx_mysql_thread_id = " + applies + ";").equals(List.of(List.of("1")))) {
                assertThat(System.nanoTime()).as("statement 2 comes to wait on the lock").isLessThan(deadline);
                Thread.sleep(300);
            }

            long pressed = System.nanoTime();
            java.util.concurrent.Future<?> cancel = pool.submit(client::cancel);
            while (!proxy.cancelSeen) {
                assertThat(System.nanoTime()).as("the KILL is sent").isLessThan(deadline);
                Thread.sleep(20);
            }
            holder.runConsole("ROLLBACK;", 10); // the statement comes back by itself; the kill never arrives

            ApplyOutcome outcome = applying.get(40, java.util.concurrent.TimeUnit.SECONDS);
            long waited = java.util.concurrent.TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - pressed);
            System.out.println("[live] after " + waited + " ms: " + outcome);
            String tooLate = " The server did not answer the Cancel, or did not stop in time." + DROPPED;
            if (!running) {
                assertThat(outcome.state()).as("nothing had run").isEqualTo(ApplyOutcome.State.NOTHING_CHANGED);
                assertThat(outcome.message()).isIn("Apply was cancelled at statement 1 of 2. " + ROLLED_BACK + tooLate,
                        "Apply was cancelled at statement 1 of 2. This connection stopped answering before anything was"
                        + " run. Nothing was changed." + tooLate,
                        "Apply was cancelled at statement 2 of 2. This connection stopped answering before anything was"
                        + " run. Nothing was changed." + tooLate);
            } else if (outcome.state() == ApplyOutcome.State.NOTHING_CHANGED) {
                // on a busy machine the abort can be given up on before the socket is closed: the
                // rollback was then asked for, and answered (sixth review: this test alone, under load)
                assertThat(outcome.message()).isEqualTo(
                        "Apply was cancelled at statement 2 of 2. " + ROLLED_BACK + tooLate);
            } else {
                // aborted at the limit, so the rollback could not be asked for: the server does it, and cannot say so
                assertThat(outcome.state()).isEqualTo(ApplyOutcome.State.CANNOT_TELL);
                assertThat(outcome.message()).startsWith("Apply was cancelled at statement 2 of 2. The rollback failed (")
                        .endsWith(CANNOT_TELL + tooLate);
            }
            assertThat(outcome.sessionEnded()).isTrue();
            assertThat(waited).isBetween(9_000L, 15_000L);
            assertThat(client.isOpen()).isFalse();
            assertThat(session.stale()).isEqualTo(!running);
            cancel.get(20, java.util.concurrent.TimeUnit.SECONDS); // and the thread that pressed it is let go
            assertThat(rows(watcher, "SELECT id, body FROM plain ORDER BY id;")).isEqualTo(PLAIN_SEEDED);
        } finally {
            pool.shutdownNow();
        }
    }

    @Test
    @DisplayName("live: a connection the server killed while it was idle ran nothing and says so; the next Apply dials a new one")
    void aConnectionThatDiedWhileIdleRanNothing() {
        try (DbClient client = client(); DbClient other = client()) {
            assertThat(client.open()).isNull();
            seed(client);
            assertThat(other.open()).isNull();
            String id = rows(client, "SELECT CONNECTION_ID();").get(0).get(0);
            other.runConsole("KILL CONNECTION " + Long.parseLong(id) + ";", 10);
            List<String> edit = List.of("UPDATE `nmox_live`.`plain` SET `body` = 'EDITED' WHERE `id` = 1;");

            ApplyOutcome outcome = client.applyEdits(PLAIN, edit, true);

            System.out.println("[live] " + outcome);
            assertThat(outcome).isEqualTo(ApplyOutcome.nothingChanged("This connection stopped answering before"
                    + " anything was run. Nothing was changed.").andSessionEnded(DROPPED.strip()));
            assertThat(rows(other, "SELECT id, body FROM plain ORDER BY id;")).isEqualTo(PLAIN_SEEDED);
            assertThat(client.applyEdits(PLAIN, edit, true))
                    .as("pressing Apply again works: the dead connection was dropped, not kept")
                    .isEqualTo(new ApplyOutcome(ApplyOutcome.State.APPLIED, ""));
        }
    }

    /**
     * What {@code JdbcCore.tableEngine} reads, asked of every engine this
     * server has that it calls non-transactional, and of DDL written to
     * mislead a reader that looked for {@code ENGINE=} anywhere.
     */
    @Test
    @DisplayName("live: every engine the server says has no transactions is named for its table, and an ENGINE= inside a comment is not taken for the table's")
    void theServerNamesEveryEngineWithoutTransactions() {
        try (DbClient client = client()) {
            assertThat(client.open()).isNull();
            seed(client);
            List<String> without = rows(client, "SELECT ENGINE FROM information_schema.ENGINES"
                    + " WHERE SUPPORT IN ('YES', 'DEFAULT') AND TRANSACTIONS = 'NO' ORDER BY ENGINE;").stream()
                    .map(r -> r.get(0)).toList();
            System.out.println("[live] engines without transactions here: " + without);
            assertThat(without).contains("MyISAM", "MEMORY", "CSV");

            int tried = 0;
            for (String engine : List.of("MyISAM", "MEMORY", "Aria", "CSV", "ARCHIVE")) {
                if (!without.contains(engine)) {
                    System.out.println("[live] " + engine + " is not an engine of this server: not tried");
                    continue;
                }
                String table = "e_" + engine.toLowerCase(java.util.Locale.ROOT);
                run(client, "CREATE TABLE " + table + " (id int not null, body varchar(20) not null) ENGINE=" + engine + ";");
                assertThat(undoOf(client, table).promise()).as(engine).isEqualTo(Undo.Promise.NONE);
                assertThat(undoOf(client, table).engine()).as(engine).isEqualToIgnoringCase(engine);
                tried++;
            }
            assertThat(tried).isGreaterThanOrEqualTo(3);

            // a comment that holds a line break and then what the table options line looks like
            run(client, "CREATE TABLE says_myisam (id int primary key,"
                    + " body text COMMENT 'x\n) ENGINE=MyISAM DEFAULT CHARSET=latin1') ENGINE=InnoDB"
                    + " COMMENT='y\n) ENGINE=MyISAM';"
                    + " CREATE TABLE says_innodb (id int primary key,"
                    + " body text COMMENT 'x\n) ENGINE=InnoDB') ENGINE=MyISAM COMMENT='y\n) ENGINE=InnoDB';");
            System.out.println("[live] " + rows(client, "SHOW CREATE TABLE says_innodb;").get(0).get(1));
            assertThat(undoOf(client, "says_myisam")).as("InnoDB, whatever its comments say").isEqualTo(Undo.WHOLE);
            assertThat(undoOf(client, "says_innodb")).as("MyISAM, whatever its comments say")
                    .isEqualTo(new Undo(Undo.Promise.NONE, "MyISAM"));
            // a COLUMN that is named like the options line: the DDL prints it as it is, before the real one
            run(client, "CREATE TABLE named_innodb (id int primary key, `x\n) ENGINE=InnoDB` text) ENGINE=MyISAM;");
            assertThat(undoOf(client, "named_innodb")).as("MyISAM, whatever its columns are called")
                    .isEqualTo(new Undo(Undo.Promise.NONE, "MyISAM"));
            assertThat(undoOf(client, "plain_view").promise()).as("a view has no engine to read")
                    .isEqualTo(Undo.Promise.UNKNOWN);
            assertThat(undoOf(client, "plain")).isEqualTo(Undo.WHOLE);
            assertThat(undoOf(client, "PLAIN").promise()).as("the server's names are case-sensitive here: no such table")
                    .isEqualTo(Undo.Promise.UNKNOWN);
        }
    }

    /**
     * The third review's third blocker. An account that may read and write
     * columns and nothing else is refused {@code SHOW CREATE TABLE}, so
     * the engine could not be read and was taken for one with
     * transactions: statement 1 was kept by MyISAM, statement 2 refused,
     * and Apply said "Nothing was changed". The catalog answers that
     * account. Where even the catalog does not know the table (MySQL's
     * temporary tables), the report says it cannot tell.
     */
    @Test
    @DisplayName("live: an account with column privileges only is refused a MyISAM table like any other; a table whose engine the server names to nobody is edited, and what a refusal leaves there is not called undone")
    void anAccountThatMayNotReadTheDdlIsToldTheTruth() throws SQLException {
        String user = "rv4_columns";
        try (DbClient root = client(); Connection admin = raw("")) {
            assertThat(root.open()).isNull();
            seed(root);
            exec(admin, "DROP USER IF EXISTS " + user);
            exec(admin, "CREATE TABLE narrow (id int primary key, body varchar(20)) ENGINE=MyISAM",
                    "INSERT INTO narrow VALUES (1, 'a'), (2, 'b')");
            try (java.sql.PreparedStatement ps = admin.prepareStatement("CREATE USER " + user + " IDENTIFIED BY ?")) {
                ps.setString(1, LivePassword.of(property()));
                ps.execute();
            }
            exec(admin, "GRANT SELECT (id, body), UPDATE (body) ON nmox_live.narrow TO " + user,
                    "GRANT CREATE TEMPORARY TABLES ON nmox_live.* TO " + user);
            String[] hostPort = System.getProperty(property()).split(":");
            try (DbClient client = new DbClient(new ConnectionSpec("narrow", "narrow", engine(), hostPort[0],
                    Integer.parseInt(hostPort[1]), "nmox_live", user, "", false),
                    LivePassword.of(property()).toCharArray())) {
                assertThat(client.runConsole("SHOW CREATE TABLE narrow;", 10).get(0).error())
                        .as("the server refuses the DDL").isNotNull();
                assertThat(undoOf(client, "narrow")).isEqualTo(new Undo(Undo.Promise.NONE, "MyISAM"));

                ApplyOutcome outcome = client.applyEdits(new TableInfo("nmox_live", "", "narrow", "TABLE"), List.of(
                        "UPDATE `nmox_live`.`narrow` SET `body` = 'KEPT' WHERE `id` = 1;"), true);

                System.out.println("[live] " + engine() + ": " + outcome);
                assertThat(outcome.state()).isEqualTo(ApplyOutcome.State.NOTHING_CHANGED);
                assertThat(outcome.message()).startsWith("narrow is stored by the MyISAM engine");
                assertThat(rows(root, "SELECT id, body FROM narrow ORDER BY id;"))
                        .containsExactly(List.of("1", "a"), List.of("2", "b"));
            } finally {
                exec(admin, "DROP USER IF EXISTS " + user);
            }
            if (!listsTemporaryTables()) {
                run(root, "CREATE TEMPORARY TABLE passing (id int primary key, body text) ENGINE=MyISAM;"
                        + " INSERT INTO passing VALUES (1, 'a');");
                assertThat(undoOf(root, "passing").promise()).isEqualTo(Undo.Promise.UNKNOWN);
                ApplyOutcome outcome = root.applyEdits(new TableInfo("nmox_live", "", "passing", "TABLE"), List.of(
                        "UPDATE `nmox_live`.`passing` SET `body` = 'KEPT' WHERE `id` = 1;",
                        "UPDATE `nmox_live`.`passing` SET `body` = 'never' WHERE `id` = 99;"), true);
                System.out.println("[live] " + engine() + ": " + outcome);
                assertThat(outcome.state()).isEqualTo(ApplyOutcome.State.CANNOT_TELL);
                assertThat(rows(root, "SELECT body FROM passing;")).containsExactly(List.of("KEPT"));
            }
        }
    }

    @Test
    @DisplayName("live: on a connection that counts only changed rows, an unchanged value's count of 0 is not blamed on a changed row alone")
    void aConnectionThatCountsOnlyChangedRowsSaysSo() throws SQLException {
        try (DbClient client = client()) {
            assertThat(client.open()).isNull();
            seed(client);
            String sameValue = "UPDATE `nmox_live`.`plain` SET `body` = 'one' WHERE `id` = 1;";
            assertThat(client.applyEdits(PLAIN, List.of(sameValue), true).applied())
                    .as("DB Studio's own connection counts the rows a statement FOUND: the same value is one row").isTrue();

            try (Connection c = raw("&useAffectedRows=true")) {
                assertThat(JdbcCore.countsChangedRowsOnly(c)).as("the driver's URL says so").isTrue();

                JdbcApply.Ran ran = JdbcApply.run(c, engine(), PLAIN, List.of(sameValue), true, new JdbcCore.CancelHook());

                System.out.println("[live] " + ran);
                assertThat(ran.outcome()).isEqualTo(ApplyOutcome.nothingChanged("Statement 1 of 1 changed 0 rows."
                        + " This connection counts only the rows whose values change (useAffectedRows=true), so"
                        + " the row has changed since the grid loaded, or it already holds this value, or the key"
                        + " as the grid shows it does not find the row (a key the grid cannot show exactly)."
                        + " Re-run the query and try again. " + ROLLED_BACK));
                assertThat(JdbcApply.run(c, engine(), PLAIN, List.of(
                        "UPDATE `nmox_live`.`plain` SET `body` = 'EDITED' WHERE `id` = 1;"), true,
                        new JdbcCore.CancelHook()).outcome().applied()).isTrue();
            }
            try (Connection c = raw("")) {
                assertThat(JdbcCore.countsChangedRowsOnly(c)).isFalse();
            }
        }
    }

    /**
     * Ledger 146's second paragraph, closed in 3.14. Every wrong-table edit
     * 3.13.4 fixed rewrote two rows and Apply called it done. This is the
     * same statement shape, handed to Apply as it is: a key that is not
     * this table's key. Ran green on 2026-12-23 against MariaDB 11.8 and
     * MySQL 8.4; the same rule is also run for real against SQLite in
     * {@code JdbcApplyTest}.
     */
    @Test
    @DisplayName("live: a statement that would change two rows is refused, both rows stand, and the session is back in autocommit holding no lock")
    void aStatementThatWouldChangeTwoRowsChangesNone() {
        try (DbClient client = client(); DbClient other = client()) {
            assertThat(client.open()).isNull();
            seed(client);
            run(client, "CREATE TABLE nmox_live_other.acct (code varchar(5), id int, body text);"
                    + " INSERT INTO nmox_live_other.acct VALUES ('a', 1, 'other a'), ('b', 1, 'other b');");
            TableInfo acct = new TableInfo("nmox_live_other", "", "acct", "TABLE");
            String twoRows = "UPDATE `nmox_live_other`.`acct` SET `body` = 'EDITED' WHERE `id` = 1;";
            List<List<String>> asSeeded = List.of(List.of("a", "other a"), List.of("b", "other b"));

            ApplyOutcome outcome = client.applyEdits(acct, List.of(twoRows), true);

            System.out.println("[live] " + outcome);
            assertThat(outcome).isEqualTo(ApplyOutcome.nothingChanged("Statement 1 of 1 would have changed 2 rows."
                    + " An edit may change exactly one. " + ROLLED_BACK));
            assertThat(rows(client, "SELECT code, body FROM nmox_live_other.acct ORDER BY code;")).isEqualTo(asSeeded);
            assertThat(rows(client, "SELECT @@autocommit;")).containsExactly(List.of("1"));
            assertThat(other.open()).isNull();
            assertThat(rows(other, "SELECT code, body FROM nmox_live_other.acct ORDER BY code;"))
                    .as("a second session reads both rows as they were").isEqualTo(asSeeded);
            run(other, "SET SESSION innodb_lock_wait_timeout = 2;"
                    + " UPDATE nmox_live_other.acct SET body = 'theirs' WHERE code = 'b';"
                    + " UPDATE nmox_live_other.acct SET body = 'other b' WHERE code = 'b';");

            // a batch is all or nothing: the good statement before the bad one is undone with it
            String good = "UPDATE `nmox_live`.`plain` SET `body` = 'EDITED' WHERE `id` = 1;";
            assertThat(client.applyEdits(acct, List.of(good, twoRows), true)).isEqualTo(ApplyOutcome.nothingChanged(
                    "Statement 2 of 2 would have changed 2 rows. An edit may change exactly one. " + ROLLED_BACK));
            assertThat(rows(other, "SELECT id, body FROM nmox_live.plain ORDER BY id;"))
                    .containsExactly(List.of("1", "one"), List.of("2", "two"));

            // a row that is gone
            assertThat(client.applyEdits(acct, List.of(
                    "UPDATE `nmox_live`.`plain` SET `body` = 'EDITED' WHERE `id` = 99;"), true).message())
                    .startsWith("Statement 1 of 1 changed no row, the server reported.").endsWith(ROLLED_BACK);

            // the server's own refusal of a value
            run(client, "CREATE TABLE narrow (id int primary key, code varchar(3));"
                    + " INSERT INTO narrow VALUES (1, 'abc'); SET SESSION sql_mode = 'STRICT_ALL_TABLES';");
            ApplyOutcome tooLong = client.applyEdits(new TableInfo("nmox_live", "", "narrow", "TABLE"), List.of(good,
                    "UPDATE `nmox_live`.`narrow` SET `code` = 'too long' WHERE `id` = 1;"), true);
            System.out.println("[live] " + tooLong);
            assertThat(tooLong.state()).isEqualTo(ApplyOutcome.State.NOTHING_CHANGED);
            assertThat(tooLong.message()).startsWith("Statement 2 of 2 failed (").endsWith("). " + ROLLED_BACK);
            assertThat(rows(other, "SELECT id, body FROM nmox_live.plain ORDER BY id;"))
                    .containsExactly(List.of("1", "one"), List.of("2", "two"));
            assertThat(rows(client, "SELECT @@autocommit;")).containsExactly(List.of("1"));
        }
    }

    /**
     * Apply commits or rolls back its own transaction, so it must never
     * find itself inside someone else's. Ran green on 2026-12-23 against
     * MariaDB 11.8 and MySQL 8.4. What is asked of the driver here is held
     * against the shipped jar by {@code DriverTransactionStateTest}; what
     * is asked of the SERVER, by {@link #theServerIsAskedNotOnlyTheDriver}.
     */
    @Test
    @DisplayName("live: inside a typed START TRANSACTION, or with autocommit off, Apply runs nothing, names the remedy that works, and the typed work is still the user's to end")
    void aTypedTransactionIsNotApplysToEnd() {
        try (DbClient client = client(); DbClient other = client()) {
            assertThat(client.open()).isNull();
            seed(client);
            TableInfo plain = new TableInfo("nmox_live", "", "plain", "TABLE");
            List<String> edit = List.of("UPDATE `nmox_live`.`plain` SET `body` = 'EDITED' WHERE `id` = 1;");
            assertThat(other.open()).isNull();

            // autocommit off and nothing pending: COMMIT would not cure it, and the refusal does not say COMMIT
            run(client, "SET autocommit = 0;");
            assertThat(client.applyEdits(plain, edit, true)).isEqualTo(ApplyOutcome.nothingChanged(AUTOCOMMIT_OFF));
            run(client, "COMMIT;");
            assertThat(client.applyEdits(plain, edit, true)).as("measured: a COMMIT leaves autocommit off")
                    .isEqualTo(ApplyOutcome.nothingChanged(AUTOCOMMIT_OFF));
            run(client, "SET autocommit=1;");
            assertThat(client.applyEdits(plain, edit, true).applied()).as("the remedy the refusal names works").isTrue();
            run(client, "UPDATE plain SET body = 'one' WHERE id = 1;");

            for (String opened : List.of("START TRANSACTION;", "BEGIN;", "SET autocommit = 0;")) {
                run(client, opened + " UPDATE plain SET body = 'typed' WHERE id = 2;");

                ApplyOutcome outcome = client.applyEdits(plain, edit, true);

                System.out.println("[live] " + opened + " " + outcome);
                assertThat(outcome).as(opened).isEqualTo(ApplyOutcome.nothingChanged(
                        opened.startsWith("SET") ? AUTOCOMMIT_OFF : IN_TRANSACTION));
                assertThat(rows(other, "SELECT id, body FROM plain ORDER BY id;"))
                        .as("%s the typed work was not committed, and the edit did not run", opened)
                        .containsExactly(List.of("1", "one"), List.of("2", "two"));
                assertThat(rows(client, "SELECT body FROM plain WHERE id = 2;"))
                        .as("%s and not rolled back", opened).containsExactly(List.of("typed"));
                run(client, "ROLLBACK; SET autocommit = 1;");
                assertThat(rows(client, "SELECT id, body FROM plain ORDER BY id;"))
                        .containsExactly(List.of("1", "one"), List.of("2", "two"));
            }
            assertThat(client.applyEdits(plain, edit, true).applied()).as("and afterwards Apply goes through").isTrue();
            run(client, "UPDATE plain SET body = 'one' WHERE id = 1;");

            // XA: neither COMMIT nor ROLLBACK ends it, which is why the sentence names what does
            for (String end : List.of("XA ROLLBACK 'rv4x';", "XA COMMIT 'rv4x' ONE PHASE;")) {
                run(client, "XA START 'rv4x'; UPDATE plain SET body = 'typed' WHERE id = 2;");
                assertThat(client.applyEdits(plain, edit, true)).as("inside XA START")
                        .isEqualTo(ApplyOutcome.nothingChanged(IN_TRANSACTION));
                for (String refused : List.of("COMMIT;", "ROLLBACK;")) {
                    assertThat(client.runConsole(refused, 10).get(0).error()).as(refused).isNotNull();
                }
                run(client, "XA END 'rv4x'; " + end);
                assertThat(client.applyEdits(plain, edit, true).applied()).as("%s ended it", end).isTrue();
                run(client, "UPDATE plain SET body = 'one' WHERE id = 1; UPDATE plain SET body = 'two' WHERE id = 2;");
            }

            // prepared: MariaDB keeps it on this session and refuses both the XA END and the ONE PHASE that
            // the first half of the advice names; MySQL 8.4 lets go of it, so there is nothing to refuse
            for (String end : List.of("XA ROLLBACK 'rv5x';", "XA COMMIT 'rv5x';")) {
                run(client, "XA START 'rv5x'; UPDATE plain SET body = 'typed' WHERE id = 2; XA END 'rv5x';"
                        + " XA PREPARE 'rv5x';");
                if (engine() == DbEngine.MARIADB) {
                    assertThat(client.applyEdits(plain, edit, true)).as("prepared")
                            .isEqualTo(ApplyOutcome.nothingChanged(IN_TRANSACTION));
                    for (String refused : List.of("XA END 'rv5x';", "XA COMMIT 'rv5x' ONE PHASE;", "COMMIT;", "ROLLBACK;")) {
                        assertThat(client.runConsole(refused, 10).get(0).error()).as(refused).isNotNull();
                    }
                }
                run(client, end);
                assertThat(client.applyEdits(plain, edit, true).applied()).as("%s ended it", end).isTrue();
                run(client, "UPDATE plain SET body = 'one' WHERE id = 1; UPDATE plain SET body = 'two' WHERE id = 2;");
            }
        }
    }

    /** What one session has {@code SET}, a grid read under it, and the one sentence that comes of it. */
    private EditGate.Decision armedForReal(DbClient client, String select) {
        QueryResult grid = client.runConsole(select, 10).get(0);
        assertThat(grid.error()).as(select).isNull();
        return EditGate.decide(engine(), DbEngine.Kind.SQL, grid, client.listTables(), EditGate.Source.of(client));
    }

    /** The columns the next two tests type into: name and declaration. */
    private static final List<List<String>> TYPED = List.of(
            List.of("e", "ENUM('x','y','z','it''s')"), List.of("s", "SET('a','b','c')"), List.of("i", "INT"),
            List.of("m", "MEDIUMINT"), List.of("d", "DECIMAL(10,2)"), List.of("f", "FLOAT"), List.of("f52", "FLOAT(5,2)"),
            List.of("dd", "DOUBLE"), List.of("y", "YEAR"), List.of("t", "TIME"), List.of("dt", "DATETIME"),
            List.of("da", "DATE"), List.of("ts", "TIMESTAMP NULL"), List.of("c5", "CHAR(5)"), List.of("v5", "VARCHAR(5)"),
            List.of("tx", "TEXT"), List.of("b3", "BINARY(3)"), List.of("vb", "VARBINARY(9)"), List.of("b8", "BIT(8)"),
            List.of("tf", "TINYINT(1)"));

    private void typedTable(DbClient client) {
        run(client, "DROP TABLE IF EXISTS typed; CREATE TABLE typed (id INT PRIMARY KEY, " + String.join(", ",
                TYPED.stream().map(c -> c.get(0) + " " + c.get(1)).toList()) + ") ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;"
                + " INSERT INTO typed (id) VALUES (1);");
    }

    private ApplyOutcome type(DbClient client, String column, String text) {
        EditSession session = armedForReal(client, "SELECT * FROM typed;").session();
        session.edit(0, session.columnNames().indexOf(column), text);
        return session.applyTo(client, session.statements(engine()));
    }

    /** The fourth review's {@code Warn}: fifty-odd edits said to be applied, one of them with a warning. */
    @Test
    @DisplayName("live: what the server would store differently and not say is read back and rolled back; a label that is none of the column's is refused before anything runs, naming them")
    void whatIsStoredIsWhatWasTyped() throws SQLException {
        String none = ", which takes one of these values only: x, y, z, it's. Nothing was run.";
        String commas = ", which takes only these values, with commas between them: a, b, c. Nothing was run.";
        try (DbClient client = client()) {
            assertThat(client.open()).isNull();
            typedTable(client);
            for (String[] label : new String[][]{{"e", "2", none}, {"e", "X", none}, {"e", "", none},
                {"s", "3", commas}, {"s", "a,q", commas}, {"s", "a, b", commas}}) {
                assertThat(type(client, label[0], label[1])).as("%s %s", label[0], label[1])
                        .isEqualTo(ApplyOutcome.nothingChanged("Statement 1 of 1 puts \"" + label[1] + "\" into "
                        + label[0] + label[2]));
            }
            String[][] silent = {{"i", "1.5", "2"}, {"m", "1.5", "2"}, {"y", "26", "2026"}, {"t", "10", "00:00:10"},
                {"t", "10:11:12.9", engine() == DbEngine.MYSQL ? "10:11:13" : null}, {"da", "26-1-2", "2026-01-02"},
                {"c5", "ab  ", "ab"}, {"f52", "1.239", "1.24"}, {"b8", "5", "53"}, {"b3", "ab", "0x616200"}};
            for (String[] one : silent) {
                ApplyOutcome outcome = type(client, one[0], one[1]);
                if (one[2] == null) { // MariaDB cuts the fraction off, with a note
                    assertThat(outcome.applied()).as("%s %s", one[0], one[1]).isFalse();
                    continue;
                }
                assertThat(outcome).as("%s %s", one[0], one[1]).isEqualTo(ApplyOutcome.nothingChanged("Statement 1 of 1"
                        + " would have stored a different value from the one typed: " + one[0] + " reads back as \""
                        + one[2] + "\". " + ROLLED_BACK));
            }
            assertThat(rows(client, "SELECT * FROM typed").get(0).stream().skip(1)).as("not one of them was kept")
                    .allMatch("NULL"::equals);
        }
    }

    @Test
    @DisplayName("live: a value that is stored as typed is applied, however it is written: labels, sets in any order, short times, trailing zeros, a FLOAT's nearest number")
    void whatIsTheSameValueIsApplied() throws SQLException {
        String[][] same = {{"e", "y"}, {"e", "it's"}, {"s", "c,a"}, {"s", ""}, {"i", "1.0"}, {"i", "1e3"}, {"d", "1.5"},
            {"d", "1.50"}, {"f", "0.1"}, {"f", "1.23456789"}, {"f", "16777217"}, {"f52", "1.23"}, {"dd", "0.1"},
            {"dd", "1.7976931348623157e308"}, {"dd", "1.2345678901234567e-300"}, {"dd", "-7.426816395469157E-268"},
            {"y", "1999"}, {"t", "10:30"}, {"t", "-1:02:03"}, {"dt", "2026-1-2 3:04"},
            {"dt", "2026-01-02T10:11:12"}, {"da", "2026-1-2"}, {"da", "20260102"}, {"ts", "2026-01-02"}, {"c5", "ab"},
            {"c5", " ab"}, {"v5", "ab  "}, {"tx", "C:\\x\ty\nz \u00e9\u65e5\ud83d\ude00 'q'"}, {"tx", ""}, {"b3", "abc"},
            {"vb", "\u00e9"}, {"tf", "2"}, {"tf", "TRUE"}, {"tf", "0"}, {"tf", "NULL"}};
        try (DbClient client = client()) {
            for (String mode : List.of("DEFAULT", "''", "'PAD_CHAR_TO_FULL_LENGTH,NO_BACKSLASH_ESCAPES'")) {
                run(client, "SET sql_mode = " + mode + ";");
                typedTable(client);
                for (String[] one : same) {
                    if (mode.contains("PAD") && one[0].equals("c5") && one[1].startsWith(" ")) {
                        continue;
                    }
                    // each into an empty cell: one that holds more digits than its grid shows takes no edit (3.24)
                    run(client, "UPDATE typed SET " + one[0] + " = NULL;");
                    ApplyOutcome outcome = type(client, one[0], one[1]);
                    assertThat(outcome).as("%s: %s typed into %s", mode, one[1], one[0])
                            .isEqualTo(new ApplyOutcome(ApplyOutcome.State.APPLIED, ""));
                }
            }
        }
    }

    /** Review four, items 3 and 5: the warnings that were not known, and the ones that were about something else. */
    @Test
    @DisplayName("live: the servers' warnings 1299 and 1906 are known for a changed value; one about a generated column, or a trigger's own table, stops no edit of another column")
    void theWarningsThatAreAboutTheEdit() throws SQLException {
        TableInfo typed = new TableInfo("nmox_live", "", "typed", "TABLE");
        try (DbClient client = client(); Connection admin = raw("")) {
            // 02:30 on the night Berlin's clocks go forward is no hour there is
            run(client, "SET sql_mode = ''; SET time_zone = 'Europe/Berlin';");
            typedTable(client);
            ApplyOutcome skipped = client.applyEdits(typed,
                    List.of("UPDATE `nmox_live`.`typed` SET `ts` = '2026-03-29 02:30:00' WHERE `id` = 1;"), true);
            System.out.println("[live] " + skipped);
            assertThat(skipped.state()).isEqualTo(ApplyOutcome.State.NOTHING_CHANGED);
            assertThat(skipped.message()).startsWith("Statement 1 of 1 would have stored a different value from the one"
                    + " typed: the server would have changed it to fit the column (").endsWith(ROLLED_BACK);
            assertThat(type(client, "ts", "2026-03-29 02:30:00")).as("in the window's way").isEqualTo(skipped);

            run(client, "DROP TABLE IF EXISTS made; CREATE TABLE made (id INT PRIMARY KEY, raw VARCHAR(20),"
                    + " n INT AS (CAST(raw AS SIGNED)) STORED, v VARCHAR(20)) ENGINE=InnoDB;"
                    + " INSERT INTO made (id, raw, v) VALUES (1, '12abc', 'a');"
                    + " DROP TABLE IF EXISTS noted; CREATE TABLE noted (msg VARCHAR(3)) ENGINE=InnoDB;");
            // a trigger runs in the sql_mode it was made in
            exec(admin, "SET sql_mode = ''", "CREATE TRIGGER nmox_live.made_noted AFTER UPDATE ON nmox_live.made FOR EACH ROW"
                    + " INSERT INTO nmox_live.noted VALUES (CONCAT('changed to ', NEW.v))");
            if (engine() == DbEngine.MARIADB) {
                assertThat(client.applyEdits(new TableInfo("nmox_live", "", "made", "TABLE"),
                        List.of("UPDATE `nmox_live`.`made` SET `n` = 7 WHERE `id` = 1;"), true).message())
                        .contains("(The value specified for generated column 'n' in table 'made' has been ignored)");
            }
            EditSession session = armedForReal(client, "SELECT * FROM made;").session();
            session.edit(0, 3, "typed");
            assertThat(session.applyTo(client, session.statements(engine())))
                    .isEqualTo(new ApplyOutcome(ApplyOutcome.State.APPLIED, ""));
            assertThat(rows(client, "SELECT v, n FROM made")).containsExactly(List.of("typed", "12"));
        }
    }

    /**
     * With {@code lower_case_table_names=0}, which both servers here have,
     * {@code casing}, {@code CASING} and {@code Casing} are three tables.
     * Compared without case, each grid was judged by whichever the list
     * gives first: the wrong key, or a reason that belongs to another.
     */
    @Test
    @DisplayName("live: three tables whose names differ only by case are each judged by their own key, because the server says names are exact")
    void aTableIsNotTakenForItsNamesakeInAnotherCase() throws SQLException {
        try (DbClient client = client(); Connection admin = raw("")) {
            assertThat(client.open()).isNull();
            seed(client);
            assertThat(client.tableNamesAreExact()).isTrue();
            exec(admin, "CREATE TABLE casing (id int primary key, other int, v varchar(20))",
                    "CREATE TABLE CASING (id int, other int primary key, v varchar(20))",
                    "CREATE TABLE Casing (id int, other int, v varchar(20))",
                    "INSERT INTO casing VALUES (1, 7, 'lower')", "INSERT INTO CASING VALUES (1, 7, 'UPPER')",
                    "INSERT INTO Casing VALUES (1, 7, 'Mixed')");
            java.util.Map<String, String> keyed = java.util.Map.of("casing", "`id` = 1", "CASING", "`other` = 7");
            for (java.util.Map.Entry<String, String> own : keyed.entrySet()) {
                EditGate.Decision decision = armedForReal(client, "SELECT * FROM " + own.getKey() + ";");
                assertThat(decision.reason()).as(own.getKey()).isNull();
                decision.session().edit(0, 2, "typed");
                assertThat(decision.session().statements(engine())).containsExactly("UPDATE `nmox_live`.`"
                        + own.getKey() + "` SET `v` = 'typed' WHERE " + own.getValue() + ";");
            }
            assertThat(armedForReal(client, "SELECT * FROM Casing;").reason())
                    .isEqualTo("Read-only \u2014 no primary key on Casing");
        }
    }

    /**
     * The third review's first blocker. Only {@code character_set_client}
     * was read, and Connector/J closes the connection itself when that one
     * changes, so the sentence was never reached. The other three can be
     * moved while the session lives on, and each lost an emoji: a typed
     * one was stored as {@code ?}, a shown key read as an unmarked
     * {@code ?}, and an edit of the emoji row changed the row whose key
     * really is {@code ?}.
     */
    @Test
    @DisplayName("live: a session with any of its four character-set settings away from utf8mb4 is not edited, before or after the grid is armed, and SET NAMES utf8mb4 typed in the console cures it in the same session")
    void everyCharacterSetSettingIsHeld() throws SQLException {
        java.util.Map<String, String> moved = new java.util.LinkedHashMap<>();
        moved.put("SET character_set_connection = latin1;", "character_set_connection is latin1");
        moved.put("SET collation_connection = utf8mb3_unicode_ci;", "character_set_connection is utf8mb3");
        moved.put("SET NAMES utf8mb3;", "character_set_client is utf8mb3");
        moved.put("SET character_set_results = utf8mb3;", "character_set_results is utf8mb3");
        moved.put("SET character_set_results = NULL;", "character_set_results is NULL");
        try (DbClient client = client(); Connection admin = raw("")) {
            assertThat(client.open()).isNull();
            seed(client);
            exec(admin, "CREATE TABLE faces (k varchar(20) primary key, v varchar(40)) ENGINE=InnoDB"
                    + " CHARACTER SET utf8mb4 COLLATE utf8mb4_bin");
            try (java.sql.PreparedStatement ps = admin.prepareStatement(
                    "INSERT INTO faces VALUES (?, 'grin row'), ('?', 'question row')")) {
                ps.setString(1, "\ud83d\ude00");
                ps.executeUpdate();
            }
            String select = "SELECT k, v FROM faces ORDER BY v;";
            String truth = "SELECT v FROM faces ORDER BY v;";
            for (java.util.Map.Entry<String, String> set : moved.entrySet()) {
                EditGate.Decision before = armedForReal(client, select);
                assertThat(before.reason()).as("before %s", set.getKey()).isNull();
                before.session().edit(0, 1, "typed \ud83d\ude00");
                List<String> statements = before.session().statements(engine());
                String session = rows(client, "SELECT connection_id();").get(0).get(0);
                run(client, set.getKey());

                assertThat(before.session().applyTo(client, statements)).as("the grid itself is over: %s", set.getKey())
                        .isEqualTo(LATER_STATEMENT);
                // and the net under that, for a session moved where the console could not see it
                ApplyOutcome outcome = client.applyEdits(before.session().table(), statements, true);
                System.out.println("[live] " + engine() + ", " + set.getKey() + " " + outcome);
                assertThat(outcome).as(set.getKey()).isEqualTo(ApplyOutcome.nothingChanged("This session's "
                        + set.getValue() + ". DB Studio writes its statements as UTF-8, and a server reading them as"
                        + " anything else can read a different statement from the one shown. Nothing was run."
                        + " Run SET NAMES utf8mb4 in the console, then run the query again."));
                assertThat(armedForReal(client, select).reason()).as("a grid read now is not armed at all").isEqualTo(
                        "Read-only \u2014 this session's " + set.getValue() + ", so the text shown here may not be"
                        + " the text the table stores; run SET NAMES utf8mb4 in the console, then run the query again");
                assertThat(armedForReal(client, select).session()).isNull();

                run(client, "SET NAMES utf8mb4;");
                assertThat(rows(client, "SELECT connection_id();").get(0).get(0))
                        .as("the remedy did not cost the session").isEqualTo(session);
                EditSession again = armedForReal(client, select).session();
                again.edit(0, 1, "typed \ud83d\ude00");
                assertThat(again.applyTo(client, again.statements(engine())).applied())
                        .as("the remedy in the sentence works: the query is run again, and the edit goes through").isTrue();
                try (Statement st = admin.createStatement(); java.sql.ResultSet rs = st.executeQuery(truth)) {
                    assertThat(rs.next()).isTrue();
                    assertThat(rs.getString(1)).as("the row whose key is '?' is as it was").isEqualTo("question row");
                    assertThat(rs.next()).isTrue();
                    assertThat(rs.getString(1)).as("and the emoji is stored").isEqualTo("typed \ud83d\ude00");
                }
                exec(admin, "UPDATE faces SET v = 'grin row' WHERE k <> '?'");
            }
        }
    }

    /**
     * The third review's second blocker, on one backend: a connection the
     * server killed is dropped and the next Apply dialed a new one, where
     * the table the grid showed is another table of the same name.
     */
    @Test
    @DisplayName("live: a grid of a temporary table is not applied to the real table of that name after the connection was replaced")
    void aGridDoesNotOutliveTheSessionThatReadIt() throws SQLException {
        try (DbClient client = client(); Connection admin = raw("")) {
            assertThat(client.open()).isNull();
            seed(client);
            for (boolean anotherDial : new boolean[]{false, true}) {
                run(client, "CREATE TEMPORARY TABLE plain (id int primary key, body text);"
                        + " INSERT INTO plain VALUES (1, 'temporary');");
                EditGate.Decision decision = armedForReal(client, "SELECT * FROM plain;");
                assertThat(decision.reason()).isNull();
                decision.session().edit(0, 1, "typed into the temporary table");
                List<String> statements = decision.session().statements(engine());
                exec(admin, "KILL " + rows(client, "SELECT connection_id();").get(0).get(0));
                if (anotherDial) {
                    // the console dials again before Apply is pressed, as a person browsing would
                    client.runConsole("SELECT 1;", 10);
                    client.runConsole("SELECT 1;", 10);
                    assertThat(rows(client, "SELECT body FROM plain WHERE id = 1;")).containsExactly(List.of("one"));
                }

                ApplyOutcome first = decision.session().applyTo(client, statements);
                ApplyOutcome second = decision.session().applyTo(client, statements);

                System.out.println("[live] " + engine() + ": " + first + " / " + second);
                assertThat(first.applied()).isFalse();
                assertThat(second).isEqualTo(ApplyOutcome.sessionGone("This grid was read on a connection that has"
                        + " since been closed or changed, so nothing was run. Re-run the query to edit."));
                assertThat(decision.session().stale()).isTrue();
                try (Statement st = admin.createStatement();
                     java.sql.ResultSet rs = st.executeQuery("SELECT body FROM nmox_live.plain ORDER BY id")) {
                    assertThat(rs.next()).isTrue();
                    assertThat(rs.getString(1)).as("the real table's row 1").isEqualTo("one");
                }
            }
        }
    }

    /**
     * A key whose text can be another key's. Measured in the third review:
     * a FLOAT key of 1.0000001 is shown as 1 and its edit changed the row
     * whose key is 1; in a zone with daylight saving two TIMESTAMP keys an
     * hour apart are both shown as 02:30, and the edit of the second
     * changed the first.
     */
    @Test
    @DisplayName("live: FLOAT, DOUBLE, TIMESTAMP and BIT keys, alone or in a composite key, make the grid read-only with the column named; DATETIME and DECIMAL keys are edited")
    void aKeyThatIsNotItsTextMakesTheGridReadOnly() throws SQLException {
        String mayBeAnother = ", so two different keys can read the same here and an edit could change the wrong row";
        java.util.Map<String, String> refused = new java.util.LinkedHashMap<>();
        refused.put("k FLOAT PRIMARY KEY", "the key column k is an approximate number (FLOAT)" + mayBeAnother);
        refused.put("k DOUBLE PRIMARY KEY", "the key column k is an approximate number (DOUBLE)" + mayBeAnother);
        refused.put("k REAL PRIMARY KEY", "the key column k is an approximate number (DOUBLE)" + mayBeAnother);
        refused.put("k TIMESTAMP PRIMARY KEY", "the key column k is a TIMESTAMP, shown in this session's time zone"
                + mayBeAnother);
        refused.put("k BIT(8) PRIMARY KEY",
                "the key column k is a BIT, which the grid shows in a form that does not find the row again");
        refused.put("id INT, k FLOAT, PRIMARY KEY (id, k)",
                "the key column k is an approximate number (FLOAT)" + mayBeAnother);
        try (DbClient client = client()) {
            assertThat(client.open()).isNull();
            seed(client);
            for (java.util.Map.Entry<String, String> key : refused.entrySet()) {
                run(client, "DROP TABLE IF EXISTS keyed; CREATE TABLE keyed (" + key.getKey() + ", v text);"
                        + " INSERT INTO keyed SET k = " + (key.getKey().contains("TIMESTAMP") ? "'2026-10-25 02:30:00'"
                        : "1") + ", v = 'a'" + (key.getKey().startsWith("id") ? ", id = 1;" : ";"));
                EditGate.Decision decision = armedForReal(client, "SELECT * FROM keyed;");
                assertThat(decision.reason()).as(key.getKey()).isEqualTo("Read-only \u2014 " + key.getValue());
                assertThat(decision.session()).isNull();
            }
            for (String key : List.of("k DATETIME(3) PRIMARY KEY", "k DECIMAL(20,8) PRIMARY KEY", "k DATE PRIMARY KEY")) {
                run(client, "DROP TABLE IF EXISTS keyed; CREATE TABLE keyed (" + key + ", v text);"
                        + " INSERT INTO keyed VALUES (" + (key.contains("DATE") ? "'2026-10-25'" : "1.00000001")
                        + ", 'a');");
                EditGate.Decision decision = armedForReal(client, "SELECT * FROM keyed;");
                assertThat(decision.reason()).as(key).isNull();
                decision.session().edit(0, 1, "EDITED");
                assertThat(decision.session().applyTo(client, decision.session().statements(engine())).applied())
                        .as(key).isTrue();
            }
        }
    }

    /**
     * Outside strict mode the server changes a value to fit its column,
     * counts one row and says so only in a warning. Measured: ten letters
     * into a {@code varchar(5)} were stored as five, and Apply called it
     * done.
     */
    @Test
    @DisplayName("live: with sql_mode='' a value the server would store differently is rolled back and named; one it stores as typed goes through")
    void aValueTheServerWouldChangeIsRolledBack() throws SQLException {
        try (DbClient client = client()) {
            assertThat(client.open()).isNull();
            seed(client);
            run(client, "CREATE TABLE tight (id int primary key, v varchar(5), n tinyint, d date, nn varchar(5) not null)"
                    + " ENGINE=InnoDB; INSERT INTO tight VALUES (1, 'one', 1, '2026-01-01', 'x'); SET sql_mode='';");
            List<String> seeded = List.of("1", "one", "1", "2026-01-01", "x");
            java.util.Map<Integer, String> typed = new java.util.LinkedHashMap<>();
            typed.put(1, "abcdefghij");      // 1265 Data truncated
            typed.put(2, "999");             // 1264 Out of range value
            typed.put(3, "not a date");      // 1265 on a date
            for (java.util.Map.Entry<Integer, String> cell : typed.entrySet()) {
                EditGate.Decision decision = armedForReal(client, "SELECT * FROM tight;");
                assertThat(decision.reason()).isNull();
                decision.session().edit(0, cell.getKey(), cell.getValue());
                ApplyOutcome outcome = decision.session().applyTo(client, decision.session().statements(engine()));
                System.out.println("[live] " + engine() + ": " + outcome);
                assertThat(outcome.state()).as(cell.getValue()).isEqualTo(ApplyOutcome.State.NOTHING_CHANGED);
                assertThat(outcome.message()).startsWith("Statement 1 of 1 would have stored a different value from the"
                        + " one typed: the server would have changed it to fit the column (").endsWith(ROLLED_BACK);
                assertThat(rows(client, "SELECT * FROM tight;")).containsExactly(seeded);
                assertThat(client.isOpen()).isTrue();
            }
            // a warning list the session keeps empty hides nothing: the count is asked first
            run(client, "SET max_error_count = 0;");
            ApplyOutcome hidden = client.applyEdits(new TableInfo("nmox_live", "", "tight", "TABLE"), List.of(
                    "UPDATE `nmox_live`.`tight` SET `v` = 'abcdefghij' WHERE `id` = 1;"), true);
            System.out.println("[live] " + engine() + ": " + hidden);
            assertThat(hidden).isEqualTo(ApplyOutcome.nothingChanged("DB Studio could not read whether the server"
                    + " changed the value of statement 1 of 1 to fit the column. " + ROLLED_BACK));
            assertThat(rows(client, "SELECT * FROM tight;")).containsExactly(seeded);
            run(client, "SET max_error_count = DEFAULT;");

            assertThat(editFirstRow(client, "SELECT * FROM tight;", 1, "five5")).hasSize(1);
            assertThat(rows(client, "SELECT v FROM tight;")).containsExactly(List.of("five5"));
        }
    }

    /**
     * No row of a MyISAM table can be locked between Apply's look at it and
     * its statement, so a newer value was overwritten there (ledger 149),
     * and nothing that ran could be undone. So its grid is read-only, and
     * Apply refuses it whoever asks. The engine is read as both servers
     * answer ({@link #theServerNamesEveryEngineWithoutTransactions} asks
     * about the others).
     */
    @Test
    @DisplayName("live: a MyISAM table is not edited: the grid says why, Apply refuses it whoever asks, nothing is written, and after ALTER TABLE \u2026 ENGINE=InnoDB it is")
    void aTableWithoutTransactionsIsNotEdited() {
        try (DbClient client = client()) {
            assertThat(client.open()).isNull();
            seed(client);
            run(client, "CREATE TABLE keyed_flat (id int primary key, body text) ENGINE=MyISAM;"
                    + " INSERT INTO keyed_flat VALUES (1, 'a');");
            assertThat(armedForReal(client, "SELECT * FROM keyed_flat;").reason()).isEqualTo("Read-only \u2014 keyed_flat is"
                    + " stored by the MyISAM engine, which has no transactions, so an edit made here could overwrite a"
                    + " newer value or stop half done; change it with an UPDATE in the console");

            // a grid armed by a source that does not say: the floor under the gate
            EditSession session = gate(client, "SELECT * FROM keyed_flat;").session();
            session.edit(0, 1, "mine");
            ApplyOutcome outcome = session.applyTo(client, session.statements(engine()));
            System.out.println("[live] " + outcome);
            assertThat(outcome).isEqualTo(ApplyOutcome.nothingChanged("keyed_flat is stored by the MyISAM engine, which"
                    + " has no transactions: a newer value could be overwritten unseen, and an edit that failed could not"
                    + " be undone. Nothing was run. Change it with an UPDATE in the console."));
            assertThat(session.valueAt(0, 1)).as("the edit stays in the grid").isEqualTo("mine");
            assertThat(rows(client, "SELECT body FROM keyed_flat;")).containsExactly(List.of("a"));
            assertThat(rows(client, "SELECT @@autocommit;")).containsExactly(List.of("1"));

            run(client, "ALTER TABLE keyed_flat ENGINE=InnoDB;");
            EditSession now = armedForReal(client, "SELECT * FROM keyed_flat;").session();
            assertThat(now.undo()).isEqualTo(Undo.WHOLE);
            now.edit(0, 1, "mine");
            assertThat(now.applyTo(client, now.statements(engine())).applied()).isTrue();
            assertThat(rows(client, "SELECT body FROM keyed_flat;")).containsExactly(List.of("mine"));
        }
    }

    @Test
    @DisplayName("live: a FLOAT whose digits the grid cannot show is not overwritten, changed since or not; one the grid shows whole is edited")
    void aFloatIsComparedWithAllOfItsDigits() {
        try (DbClient client = client(); DbClient theirs = client()) {
            assertThat(client.open()).isNull();
            seed(client);
            assertThat(theirs.open()).isNull();
            run(client, "CREATE TABLE approx (id int primary key, f float, f52 float(5,2), n float);"
                    + " INSERT INTO approx VALUES (1, 1234567, 123.456, 0.1), (2, 19.99, 1.5, NULL), (3, 1234570, 7, 1e20),"
                    + " (4, 1e-20, -3.1, 16777216);");
            String select = "SELECT * FROM approx ORDER BY id;";
            EditSession stale = armedForReal(client, select).session();
            String shown = stale.valueAt(0, 1);
            run(theirs, "UPDATE approx SET f = 1234571 WHERE id = 1;");
            assertThat(armedForReal(client, select).session().valueAt(0, 1)).as("the two read the same").isEqualTo(shown);
            stale.edit(0, 1, "5");
            ApplyOutcome outcome = stale.applyTo(client, stale.statements(engine()));
            System.out.println("[live] " + outcome);
            assertThat(outcome).isEqualTo(ApplyOutcome.nothingChanged("Statement 1 of 1 was not run: f holds 1234571, which"
                    + " the grid shows as \"" + shown + "\", so DB Studio cannot tell whether it has changed since. Nothing"
                    + " was run. Change it with an UPDATE in the console."));
            assertThat(rows(theirs, "SELECT f * 1e0 FROM approx WHERE id = 1;").get(0).get(0)).startsWith("1234571");

            // every FLOAT the grid shows whole takes an edit, whatever its size or scale
            for (int[] cell : new int[][]{{0, 2}, {0, 3}, {1, 1}, {1, 2}, {1, 3}, {2, 1}, {2, 2}, {2, 3}, {3, 1}, {3, 2}}) {
                EditSession fresh = armedForReal(client, select).session();
                fresh.edit(cell[0], cell[1], "5");
                assertThat(fresh.applyTo(client, fresh.statements(engine())))
                        .as("row %s, column %s, shown as %s", cell[0], cell[1], fresh.valueAt(cell[0], cell[1]))
                        .isEqualTo(new ApplyOutcome(ApplyOutcome.State.APPLIED, ""));
            }
        }
    }

    /**
     * The law a kind must pass before the tree shows it: what is listed
     * opens. 3.13.3 measured that MariaDB lists a temporary table and its
     * driver then has no columns for it, and left the kind out. 3.13.4
     * reads those columns from the server, so the kind is in; and on
     * MySQL, where nothing lists a temporary table, a query on one still
     * gets a grid that knows its key.
     */
    @Test
    @DisplayName("live: every table the tree lists opens its columns, and a temporary table is described and editable")
    void whatTheTreeListsOpens() {
        try (DbClient client = client()) {
            assertThat(client.open()).as("the server answers").isNull();
            seed(client);
            run(client, "CREATE TEMPORARY TABLE scratch (id int primary key, note text, n decimal(10,2) not null);"
                    + " INSERT INTO scratch VALUES (1, 'a', 1.5), (2, 'b', 2.5);");

            if (listsTemporaryTables()) {
                // MariaDB's own kind of table: it is a TABLE to the driver, and stays one
                run(client, "CREATE TABLE history (id int primary key, body text) WITH SYSTEM VERSIONING;");
            }

            List<TableInfo> listed = client.listTables();
            listed.forEach(t -> System.out.println("[live] " + t.name() + " = " + t.type()));

            if (listsTemporaryTables()) {
                assertThat(listed).extracting(TableInfo::name, TableInfo::type, TableInfo::kindLabel).containsExactly(
                        org.assertj.core.groups.Tuple.tuple("history", "TABLE", ""),
                        org.assertj.core.groups.Tuple.tuple("plain", "TABLE", ""),
                        org.assertj.core.groups.Tuple.tuple("scratch", "LOCAL TEMPORARY", "temporary table"),
                        org.assertj.core.groups.Tuple.tuple("plain_view", "VIEW", "view"));
            } else {
                assertThat(listed).extracting(TableInfo::name, TableInfo::type).containsExactly(
                        org.assertj.core.groups.Tuple.tuple("plain", "TABLE"),
                        org.assertj.core.groups.Tuple.tuple("plain_view", "VIEW"));
            }
            for (TableInfo t : listed) {
                assertThat(client.columns(t)).as("%s opens: its columns are read", t.name()).isNotEmpty();
            }

            for (String type : List.of("LOCAL TEMPORARY", "TABLE")) {
                assertThat(client.columns(new TableInfo("nmox_live", "", "scratch", type)))
                        .as("a temporary table's columns and key, asked for as %s", type)
                        .extracting(ColumnInfo::name, ColumnInfo::typeName, ColumnInfo::nullable,
                                ColumnInfo::primaryKey)
                        .containsExactly(
                                org.assertj.core.groups.Tuple.tuple("id", "INT", false, true),
                                org.assertj.core.groups.Tuple.tuple("note", "TEXT", true, false),
                                org.assertj.core.groups.Tuple.tuple("n", "DECIMAL", false, false));
            }

            assertThat(editFirstRow(client, "SELECT * FROM scratch ORDER BY id;", 1, "edited")).containsExactly(
                    "UPDATE `nmox_live`.`scratch` SET `note` = 'edited' WHERE `id` = 1;");
            assertThat(rows(client, "SELECT id, note FROM scratch ORDER BY id;"))
                    .containsExactly(List.of("1", "edited"), List.of("2", "b"));
            assertThat(gate(client, "SELECT * FROM plain_view;").reason())
                    .isEqualTo("Read-only — plain_view is a view");
            for (String renamed : List.of("SELECT id + 1 AS id, body FROM plain;",
                    "SELECT id + 1 AS 'id', body FROM plain;", "SELECT id + 1 `id`, body FROM plain;")) {
                assertThat(gate(client, renamed).reason()).as(renamed)
                        .isEqualTo("Read-only — the id shown here is not the id column of the table");
            }
        }
    }

    /**
     * Ledger 145's first line. 3.13.3 held only that nothing broke out:
     * under NO_BACKSLASH_ESCAPES the doubled backslash was stored as two.
     * The gate now reads the session's mode when it arms the edit, and
     * the value is stored as typed in both.
     */
    @Test
    @DisplayName("live: a typed value with a backslash is stored as typed and edits one row, in either backslash mode")
    void aBackslashValueIsStoredAsTyped() {
        for (String mode : List.of("", "NO_BACKSLASH_ESCAPES", "ANSI")) {
            try (DbClient client = client()) {
                assertThat(client.open()).isNull();
                seed(client);
                run(client, "SET SESSION sql_mode = '" + mode + "';");
                assertThat(client.backslashEscapes()).as("the session's mode is read: [%s]", mode)
                        .isEqualTo(!mode.equals("NO_BACKSLASH_ESCAPES"));

                for (String typed : List.of("C:\\", "x\\'; DELETE FROM plain WHERE id = 2; --",
                        "C:\\Users\\ann", "\\\\", "é\\ü", "no backslash, it's plain")) {
                    List<String> statements = editFirstRow(client, "SELECT id, body FROM plain ORDER BY id;", 1,
                            typed);

                    assertThat(statements).as("[%s] one statement", mode).hasSize(1);
                    if (mode.equals("NO_BACKSLASH_ESCAPES")) {
                        assertThat(statements.get(0)).as("no backslash inside a literal").doesNotContain("\\");
                    }
                    assertThat(rows(client, "SELECT id, body FROM plain ORDER BY id;"))
                            .as("[%s] stored as typed, and row 2 is untouched", mode)
                            .containsExactly(List.of("1", typed), List.of("2", "two"));
                }
            }
        }
    }

    /**
     * The mode is read when the grid loads and Apply runs later. If the
     * session's mode is different by then (since the fourth review of 3.14
     * a {@code SET} in the console ends the grid by itself, so here it is
     * sent past the console, as something DB Studio cannot see would), a statement written for "no
     * escapes" is still right, because it holds no backslash. The other
     * crossing is the one 3.13.3 and 3.13.4 measured: run as written, the
     * value was kept with its backslash doubled (ledger 146). Since 3.14
     * Apply reads the mode again inside its transaction: that statement is
     * not run, the session's edits are kept, and the next preview shows the
     * statement rewritten for the mode the session is in. Ran green on
     * 2026-12-23 against MariaDB 11.8 and MySQL 8.4; the last block is the
     * old measurement, kept, of what the console path still does with that
     * statement.
     */
    @Test
    @DisplayName("live: when the backslash mode changes between the grid and Apply, nothing runs until the statement has been rewritten and shown")
    void aModeThatChangedBeforeApply() {
        try (DbClient client = client()) {
            assertThat(client.open()).isNull();
            seed(client);
            TableInfo plain = new TableInfo("nmox_live", "", "plain", "TABLE");
            List<ColumnInfo> columns = client.columns(plain);
            String hostile = "x\\'; DELETE FROM plain WHERE id = 2; --";
            List<List<String>> asSeeded = List.of(List.of("1", "one"), List.of("2", "two"));

            // written for no escapes, applied in the default mode: right as it is, and not asked about
            String forNoEscapes = UpdateBuilder.update(engine(), plain, columns, List.of("id", "body"),
                    List.of("1", "one"), java.util.Map.of(1, hostile), false);
            run(client, "SET SESSION sql_mode = '';");
            assertThat(client.applyEdits(plain, List.of(forNoEscapes), false).applied()).isTrue();
            assertThat(rows(client, "SELECT id, body FROM plain ORDER BY id;"))
                    .as("written for no escapes, run in the default mode: stored as typed")
                    .containsExactly(List.of("1", hostile), List.of("2", "two"));
            run(client, "UPDATE plain SET body = 'one' WHERE id = 1;");

            // the crossing: armed in the default mode, the mode moves, then Apply
            EditGate.Decision armed = gate(client, "SELECT id, body FROM plain ORDER BY id;");
            assertThat(armed.reason()).isNull();
            armed.session().edit(0, 1, hostile);
            List<String> shown = armed.session().statements(engine());
            assertThat(shown).hasSize(1);
            assertThat(shown.get(0)).as("written for the default mode: the backslash is doubled inside a literal")
                    .contains("'x\\\\''; DELETE");
            unseen(client, "SET SESSION sql_mode = 'NO_BACKSLASH_ESCAPES'");

            ApplyOutcome refused = armed.session().applyTo(client, shown);

            System.out.println("[live] " + refused);
            assertThat(refused.state()).isEqualTo(ApplyOutcome.State.REWRITE_NEEDED);
            assertThat(refused.message()).startsWith("The session's sql_mode changed after this grid was loaded")
                    .contains("Nothing was run.");
            assertThat(rows(client, "SELECT id, body FROM plain ORDER BY id;")).as("nothing ran").isEqualTo(asSeeded);
            assertThat(rows(client, "SELECT @@autocommit;")).containsExactly(List.of("1"));
            assertThat(armed.session().dirtyCount()).as("the edit is kept").isEqualTo(1);

            List<String> rewritten = armed.session().statements(engine());
            System.out.println("[live] " + rewritten);
            assertThat(rewritten).as("the next preview shows a different statement").isNotEqualTo(shown);
            assertThat(rewritten.get(0)).as("with no backslash inside a literal").doesNotContain("\\");
            assertThat(armed.session().applyTo(client, rewritten).applied()).isTrue();
            assertThat(rows(client, "SELECT id, body FROM plain ORDER BY id;"))
                    .as("and that one stores the value as typed, in the mode the session is in")
                    .containsExactly(List.of("1", hostile), List.of("2", "two"));

            // back the other way: the session escapes again, and the rewritten statement is still right
            run(client, "UPDATE plain SET body = 'one' WHERE id = 1;");
            unseen(client, "SET SESSION sql_mode = ''");
            assertThat(armed.session().applyTo(client, rewritten).applied()).isTrue();
            assertThat(rows(client, "SELECT id, body FROM plain ORDER BY id;"))
                    .containsExactly(List.of("1", hostile), List.of("2", "two"));

            // what Apply no longer does (measured in 3.13.3 and 3.13.4): the statement written for
            // the default mode, run without escapes through the console, keeps the backslash twice
            run(client, "UPDATE plain SET body = 'one' WHERE id = 1; SET SESSION sql_mode = 'NO_BACKSLASH_ESCAPES';");
            List<QueryResult> ran = client.runConsole(shown.get(0), 10);
            assertThat(ran).as("one statement reached the server").hasSize(1);
            assertThat(ran.get(0).error()).isNull();
            assertThat(ran.get(0).updateCount()).isEqualTo(1);
            assertThat(rows(client, "SELECT id, body FROM plain ORDER BY id;"))
                    .as("the console path: the backslash is kept twice, row 2 stands")
                    .containsExactly(List.of("1", "x\\\\'; DELETE FROM plain WHERE id = 2; --"), List.of("2", "two"));
        }
    }

    /**
     * Found by running what ledger 145 said had not been run. Before
     * 3.13.4 the gate described the table of that NAME in the
     * connection's own database. Measured on MariaDB 11.8 and MySQL 8.4,
     * one cell edited each time: a table in another database named in
     * full, the same table after {@code USE}, and a keyless temporary
     * copy over a real table each had two rows rewritten, by the key of a
     * table the rows did not come from.
     */
    @Test
    @DisplayName("live: an edit reaches the table its rows came from: another database, a moved session, a temporary copy")
    void anEditReachesTheTableItsRowsCameFrom() {
        try (DbClient client = client()) {
            assertThat(client.open()).isNull();
            seed(client);
            run(client, "CREATE TABLE acct (id int primary key, body text);"
                    + " INSERT INTO acct VALUES (1, 'live row');"
                    + " CREATE TABLE nmox_live_other.acct (code varchar(5), id int, body text);"
                    + " INSERT INTO nmox_live_other.acct VALUES ('a', 1, 'other a'), ('b', 1, 'other b');"
                    + " CREATE TABLE nmox_live_other.keyed (code varchar(5) primary key, id int, body text);"
                    + " INSERT INTO nmox_live_other.keyed VALUES ('a', 1, 'keyed a'), ('b', 1, 'keyed b');");

            // named in full, in another database
            assertThat(gate(client, "SELECT * FROM nmox_live_other.acct;").reason())
                    .as("the table the rows came from has no key; nmox_live.acct's is not its key")
                    .isEqualTo("Read-only — no primary key on acct");
            assertThat(editFirstRow(client, "SELECT * FROM nmox_live_other.keyed ORDER BY code;", 2, "EDITED"))
                    .containsExactly("UPDATE `nmox_live_other`.`keyed` SET `body` = 'EDITED' WHERE `code` = 'a';");
            assertThat(rows(client, "SELECT code, body FROM nmox_live_other.keyed ORDER BY code;"))
                    .containsExactly(List.of("a", "EDITED"), List.of("b", "keyed b"));

            // the session moved to the other database
            run(client, "USE nmox_live_other;");
            assertThat(gate(client, "SELECT * FROM acct;").reason())
                    .isEqualTo("Read-only — no primary key on acct");
            EditGate.Decision moved = gate(client, "SELECT * FROM keyed ORDER BY code;");
            assertThat(moved.reason()).isNull();
            moved.session().edit(1, 2, "EDITED TOO");
            List<String> statements = moved.session().statements(engine());
            assertThat(statements).containsExactly(
                    "UPDATE `nmox_live_other`.`keyed` SET `body` = 'EDITED TOO' WHERE `code` = 'b';");
            run(client, "USE nmox_live;");
            assertThat(client.runConsole(statements.get(0), 10).get(0).updateCount())
                    .as("the statement names its database, so it holds after the session moves again").isEqualTo(1);
            assertThat(rows(client, "SELECT code, body FROM nmox_live_other.keyed ORDER BY code;"))
                    .containsExactly(List.of("a", "EDITED"), List.of("b", "EDITED TOO"));

            // a temporary copy with no key, over the real table
            run(client, "CREATE TEMPORARY TABLE acct (id int, body text);"
                    + " INSERT INTO acct VALUES (1, 'temp a'), (1, 'temp b');");
            assertThat(rows(client, "SELECT * FROM acct;")).as("a query reads the temporary table").hasSize(2);
            assertThat(gate(client, "SELECT * FROM acct;").reason())
                    .as("and the gate describes the temporary table, which has no key")
                    .isEqualTo("Read-only — no primary key on acct");

            // a temporary table with a key takes the edit, and the real table is untouched
            run(client, "DROP TEMPORARY TABLE acct; CREATE TEMPORARY TABLE acct (id int primary key, body text);"
                    + " INSERT INTO acct VALUES (1, 'temp row');");
            assertThat(editFirstRow(client, "SELECT * FROM acct;", 1, "C:\\tmp")).hasSize(1);
            assertThat(rows(client, "SELECT body FROM acct;")).containsExactly(List.of("C:\\tmp"));
            run(client, "DROP TEMPORARY TABLE acct;");
            assertThat(rows(client, "SELECT body FROM acct;")).as("the real table was never written")
                    .containsExactly(List.of("live row"));
        }
    }

    /**
     * JDBC reads the table name it is given as a LIKE pattern, in which an
     * underscore stands for any one character.
     */
    @Test
    @DisplayName("live: a table with an underscore in its name is described by its own columns only")
    void anUnderscoreIsNotAWildcard() {
        try (DbClient client = client()) {
            assertThat(client.open()).isNull();
            seed(client);
            run(client, "CREATE TABLE a_b (id int primary key, body text);"
                    + " CREATE TABLE a1b (id varchar(5), other int);"
                    + " CREATE TABLE `a%b` (pct int primary key);");

            assertThat(client.columns(new TableInfo("nmox_live", "", "a_b", "TABLE")))
                    .extracting(ColumnInfo::name, ColumnInfo::typeName, ColumnInfo::primaryKey).containsExactly(
                            org.assertj.core.groups.Tuple.tuple("id", "INT", true),
                            org.assertj.core.groups.Tuple.tuple("body", "TEXT", false));
            assertThat(client.columns(new TableInfo("nmox_live", "", "a%b", "TABLE")))
                    .extracting(ColumnInfo::name).containsExactly("pct");
            assertThat(client.columns(new TableInfo("nmox_live", "", "a1b", "TABLE")))
                    .extracting(ColumnInfo::name).containsExactly("id", "other");
        }
    }

    // ---- the second review of ledger 146 (2026-12-23) -----------------

    private static final String SHARED = EditGateTest.SHARED;
    private static final String STANDING_UNKNOWN = "DB Studio could not tell whether this session is inside a"
            + " transaction or has autocommit off, and Apply will not commit or roll back work it may not have"
            + " started. Nothing was run.";
    private static final List<String> EDIT_ROW_1 = List.of(
            "UPDATE `nmox_live`.`plain` SET `body` = 'EDITED' WHERE `id` = 1;");

    /**
     * The review's Svc2 on this family: a write from elsewhere in the IDE
     * that had answered "1 row" was rolled back together with Apply's
     * refusal, 1785 times of 2969 on MariaDB and 1142 of 2091 on MySQL.
     * Apply runs nothing on the shared connection now; the counts are
     * taken from a second connection.
     */
    @Test
    @org.junit.jupiter.api.Timeout(180)
    @DisplayName("live: on the connection the IDE shares, Apply runs nothing and says why; every write from elsewhere that answered is kept, and the grid there is read-only with the same sentence")
    void aSharedConnectionIsNeverAppliedOn() throws Exception {
        String[] hostPort = System.getProperty(property()).split(":");
        org.netbeans.api.db.explorer.JDBCDriver driver = org.netbeans.api.db.explorer.JDBCDriver.create(
                "nmox-live-" + engine(), "MariaDB Connector/J (live test)", "org.mariadb.jdbc.Driver",
                new java.net.URL[]{org.mariadb.jdbc.Driver.class.getProtectionDomain().getCodeSource().getLocation()});
        org.netbeans.api.db.explorer.DatabaseConnection dbconn = org.netbeans.api.db.explorer.DatabaseConnection
                .create(driver, "jdbc:mariadb://" + hostPort[0] + ":" + hostPort[1]
                        + "/nmox_live?sslMode=disable&allowPublicKeyRetrieval=true", "root", null,
                        LivePassword.of(property()), false);
        try (DbClient own = client(); Connection witness = raw("")) {
            assertThat(own.open()).isNull();
            seed(own);
            run(own, "CREATE TABLE elsewhere (id int primary key, n int); INSERT INTO elsewhere VALUES (1, 0);");
            org.netbeans.api.db.explorer.ConnectionManager.getDefault().addConnection(dbconn);
            try {
                ServicesBackend backend = new ServicesBackend(dbconn);
                assertThat(backend.open()).as("the platform connects it").isNull();
                Connection shared = dbconn.getJDBCConnection();
                java.util.concurrent.atomic.AtomicBoolean stop = new java.util.concurrent.atomic.AtomicBoolean();
                java.util.concurrent.atomic.AtomicInteger answered = new java.util.concurrent.atomic.AtomicInteger();
                java.util.concurrent.atomic.AtomicReference<Throwable> failed =
                        new java.util.concurrent.atomic.AtomicReference<>();
                Thread elsewhere = new Thread(() -> {
                    while (!stop.get()) {
                        try (Statement st = shared.createStatement()) {
                            answered.addAndGet(st.executeUpdate(
                                    "UPDATE nmox_live.elsewhere SET n = n + 1 WHERE id = 1"));
                        } catch (SQLException | RuntimeException e) {
                            failed.compareAndSet(null, e);
                            return;
                        }
                    }
                }, "elsewhere in the IDE");
                elsewhere.start();
                int rounds = 100;
                int refused = 0;
                try {
                    for (int round = 0; round < rounds; round++) {
                        int before = answered.get();
                        long deadline = System.nanoTime() + java.util.concurrent.TimeUnit.SECONDS.toNanos(20);
                        while (answered.get() == before && failed.get() == null) {
                            assertThat(System.nanoTime()).as("elsewhere goes on").isLessThan(deadline);
                            Thread.onSpinWait();
                        }
                        if (backend.applyEdits(PLAIN, EDIT_ROW_1, List.of(), true, () -> false, backend.session()).equals(ApplyOutcome.nothingChanged(SHARED))) {
                            refused++;
                        }
                    }
                } finally {
                    stop.set(true);
                    elsewhere.join(20_000);
                }
                assertThat(failed.get()).as("nothing of elsewhere's was broken into").isNull();
                assertThat(refused).as("every Apply was refused with the sentence").isEqualTo(rounds);
                try (Statement st = witness.createStatement()) {
                    try (java.sql.ResultSet rs = st.executeQuery("SELECT n FROM nmox_live.elsewhere WHERE id = 1")) {
                        assertThat(rs.next()).isTrue();
                        assertThat(rs.getInt(1)).as("every write that answered '1 row' is there, from a second"
                                + " connection").isEqualTo(answered.get());
                        System.out.println("[live] " + engine() + " shared connection: " + refused + " of " + rounds
                                + " Applies refused, " + answered.get() + " writes from elsewhere, n=" + rs.getInt(1));
                    }
                    try (java.sql.ResultSet rs = st.executeQuery("SELECT body FROM nmox_live.plain WHERE id = 1")) {
                        assertThat(rs.next()).isTrue();
                        assertThat(rs.getString(1)).as("and the edited table is as it was").isEqualTo("one");
                    }
                }

                QueryResult grid = backend.runConsole("SELECT * FROM nmox_live.plain ORDER BY id;", 10).get(0);
                assertThat(grid.rows()).as("reading is what it was").isEqualTo(PLAIN_SEEDED);
                EditGate.Decision decision = EditGate.decide(backend.spec().engine(), backend.kind(), grid,
                        backend.listContainers(), EditGate.Source.of(backend));
                assertThat(decision.editable()).isFalse();
                assertThat(decision.reason()).isEqualTo(SHARED);
                assertThat(EditGate.decide(backend.spec().engine(), backend.kind(), grid, backend.listContainers(),
                        backend::columns, () -> true).editable()).as("nothing else is in the way").isTrue();
            } finally {
                org.netbeans.api.db.explorer.ConnectionManager.getDefault().disconnect(dbconn);
                org.netbeans.api.db.explorer.ConnectionManager.getDefault().removeConnection(dbconn);
            }
        }
    }

    /** A driver that reports nothing, in front of a server that refuses the given questions with the given codes. */
    private static Connection silentAndRefusing(Connection real, java.util.Map<String, Integer> refuse) {
        return JdbcApplyTest.faulty(silentDriver(real), new JdbcApplyTest.Fault() {
            @Override
            public Object statement(java.lang.reflect.Method method, Object[] args) throws SQLException {
                if (args != null && args.length > 0 && args[0] instanceof String sql) {
                    for (java.util.Map.Entry<String, Integer> refused : refuse.entrySet()) {
                        if (sql.contains(refused.getKey())) {
                            throw new SQLException("simulated refusal of " + refused.getKey(), "HY000",
                                    refused.getValue());
                        }
                    }
                }
                return PASS;
            }
        });
    }

    /**
     * The review's Unknown. A driver that reports no transaction state
     * (the shape of Oracle's Connector/J), in front of the real server
     * with one of its answers taken away: a MySQL older than 5.7.20 has
     * no {@code @@transaction_isolation}; a proxy or a fork can refuse
     * {@code SET TRANSACTION} with a code that is not 1568. "Could not
     * tell" was read as "not in a transaction", and Apply's COMMIT made
     * the person's typed {@code START TRANSACTION; UPDATE} permanent:
     * their ROLLBACK then did nothing.
     */
    @Test
    @DisplayName("live: UNKNOWN is not NO: when neither the server nor the driver will say whether a transaction is open, or whether autocommit is on, nothing is run and the person's typed transaction is still theirs to roll back")
    void aSessionNobodyCanSpeakForIsNotEdited() throws SQLException {
        java.util.Map<String, java.util.Map<String, Integer>> cases = new java.util.LinkedHashMap<>();
        cases.put("no @@in_transaction, no @@transaction_isolation and no @@tx_isolation",
                java.util.Map.of("@@in_transaction", 1193, "@@transaction_isolation", 1193, "@@tx_isolation", 1193));
        cases.put("SET TRANSACTION refused with a code that is not 1568",
                java.util.Map.of("@@in_transaction", 1193, "SET TRANSACTION ISOLATION", 1235));
        try (DbClient client = client()) {
            assertThat(client.open()).isNull();
            seed(client);
            for (java.util.Map.Entry<String, java.util.Map<String, Integer>> refused : cases.entrySet()) {
                try (Connection real = raw("")) {
                    Connection c = silentAndRefusing(real, refused.getValue());
                    assertThat(JdbcCore.driverTransactionOpen(c)).isEqualTo(Answer.UNKNOWN);
                    exec(real, "START TRANSACTION", "UPDATE plain SET body = 'typed, not committed' WHERE id = 2");
                    assertThat(JdbcApply.Probe.MYSQL_FAMILY.standing(c)).as(refused.getKey())
                            .isEqualTo(JdbcApply.Standing.UNKNOWN);

                    JdbcApply.Ran ran = JdbcApply.run(c, engine(), PLAIN, EDIT_ROW_1, true, new JdbcCore.CancelHook());

                    System.out.println("[live] " + engine() + ", " + refused.getKey() + ": " + ran);
                    assertThat(ran.outcome()).as(refused.getKey())
                            .isEqualTo(ApplyOutcome.nothingChanged(STANDING_UNKNOWN));
                    assertThat(ran.connectionSuspect()).isFalse();
                    assertThat(rows(client, "SELECT id, body FROM plain ORDER BY id;"))
                            .as("%s: nothing was committed for them", refused.getKey()).isEqualTo(PLAIN_SEEDED);
                    assertThat(JdbcCore.mySqlInTransaction(real)).as("their transaction is still open")
                            .isEqualTo(Answer.YES);
                    exec(real, "ROLLBACK");
                    assertThat(rows(client, "SELECT id, body FROM plain ORDER BY id;"))
                            .as("%s: and their ROLLBACK does what it says", refused.getKey()).isEqualTo(PLAIN_SEEDED);
                }
            }
            // without the newer name alone: the older one is asked where the server has it (MariaDB does,
            // MySQL 8.4 does not)
            try (Connection real = raw("")) {
                java.util.Map<String, Integer> older = java.util.Map.of("@@in_transaction", 1193,
                        "@@transaction_isolation", 1193);
                Connection silent = silentAndRefusing(real, older);
                boolean hasTheOlder = engine() == DbEngine.MARIADB;
                assertThat(JdbcApply.Probe.MYSQL_FAMILY.standing(silent)).isEqualTo(
                        hasTheOlder ? JdbcApply.Standing.CLEAR : JdbcApply.Standing.UNKNOWN);
                exec(real, "START TRANSACTION", "UPDATE plain SET body = 'typed, not committed' WHERE id = 2");
                assertThat(JdbcApply.Probe.MYSQL_FAMILY.standing(silent)).isEqualTo(
                        hasTheOlder ? JdbcApply.Standing.IN_TRANSACTION : JdbcApply.Standing.UNKNOWN);
                exec(real, "ROLLBACK");
            }
            // and autocommit that could not be read is not autocommit on: SET autocommit=0 was typed
            try (Connection real = raw("")) {
                Connection c = silentAndRefusing(real, java.util.Map.of("@@autocommit", 1105));
                exec(real, "SET autocommit=0");
                assertThat(JdbcCore.mySqlAutocommit(c)).isEqualTo(Answer.UNKNOWN);
                assertThat(JdbcApply.Probe.MYSQL_FAMILY.standing(c)).isEqualTo(JdbcApply.Standing.UNKNOWN);

                assertThat(JdbcApply.run(c, engine(), PLAIN, EDIT_ROW_1, true, new JdbcCore.CancelHook()).outcome())
                        .isEqualTo(ApplyOutcome.nothingChanged(STANDING_UNKNOWN));
                exec(real, "ROLLBACK");
                assertThat(rows(client, "SELECT id, body FROM plain ORDER BY id;")).isEqualTo(PLAIN_SEEDED);
            }
        }
    }

    /**
     * The review's Marker: a 16-byte binary key (a UUID) is shown as
     * {@code [16 bytes]}, and that text was written into the WHERE. With
     * a second row whose key is those ten characters, the edit of one row
     * changed the other; without it every edit was refused with a
     * sentence about a row that had "changed since the grid loaded".
     */
    @Test
    @DisplayName("live: a binary key the grid shows as a byte count addresses no row: the grid is read-only and says so, and the row planted under the shown text is not reached; a binary cell beside a real key is simply not edited")
    void aKeyTheGridDoesNotShowIsNotAnAddress() throws SQLException {
        try (DbClient client = client(); Connection admin = raw("")) {
            assertThat(client.open()).isNull();
            seed(client);
            exec(admin, "CREATE TABLE bin (k varbinary(64) primary key, v varchar(30))",
                    "CREATE TABLE pics (id int primary key, pic varbinary(64), body varchar(30))",
                    "INSERT INTO pics VALUES (1, x'0102', 'one')");
            try (java.sql.PreparedStatement ps = admin.prepareStatement("INSERT INTO bin VALUES (?, 'the row edited')")) {
                ps.setBytes(1, new byte[]{1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12, 13, 14, 15, 16});
                ps.executeUpdate();
            }
            String shown = rows(client, "SELECT k, v FROM bin;").get(0).get(0);
            assertThat(shown).isEqualTo("[16 bytes]");
            try (java.sql.PreparedStatement ps = admin.prepareStatement("INSERT INTO bin VALUES (?, 'another row')")) {
                ps.setBytes(1, shown.getBytes(java.nio.charset.StandardCharsets.UTF_8));
                ps.executeUpdate();
            }

            QueryResult grid = client.runConsole("SELECT k, v FROM bin ORDER BY v DESC;", 10).get(0);
            assertThat(grid.rows()).containsExactly(List.of("[16 bytes]", "the row edited"),
                    List.of("[10 bytes]", "another row"));
            assertThat(grid.marks().at(0, 0)).isEqualTo(CellMarks.Shown.BINARY);
            EditGate.Decision decision = EditGate.decide(engine(), DbEngine.Kind.SQL, grid, client.listTables(),
                    EditGate.Source.of(client));
            assertThat(decision.editable()).isFalse();
            assertThat(decision.reason()).isEqualTo("Read-only \u2014 the grid does not show the key column k as the"
                    + " value the table stores (it is binary or cut short), so no row here could be addressed");

            QueryResult pics = client.runConsole("SELECT * FROM pics;", 10).get(0);
            EditGate.Decision picsGate = EditGate.decide(engine(), DbEngine.Kind.SQL, pics, client.listTables(),
                    EditGate.Source.of(client));
            assertThat(picsGate.reason()).isNull();
            assertThat(picsGate.session().editable(0, 1)).isFalse();
            assertThat(picsGate.session().readOnlyReason(0, 1)).isEqualTo("This cell cannot be edited here: it does"
                    + " not show the value the table stores (it is binary or cut short).");
            picsGate.session().edit(0, 1, "over the bytes");
            picsGate.session().edit(0, 2, "EDITED");
            List<String> statements = picsGate.session().statements(engine());
            assertThat(statements).containsExactly("UPDATE `nmox_live`.`pics` SET `body` = 'EDITED' WHERE `id` = 1;");
            assertThat(picsGate.session().applyTo(client, statements).applied()).isTrue();

            assertThat(rows(client, "SELECT HEX(k), v FROM bin ORDER BY v DESC;")).containsExactly(
                    List.of("0102030405060708090A0B0C0D0E0F10", "the row edited"),
                    List.of("5B31362062797465735D", "another row"));
            assertThat(rows(client, "SELECT id, HEX(pic), body FROM pics;"))
                    .containsExactly(List.of("1", "0102", "EDITED"));
        }
    }

    /**
     * The review's Cs. Under {@code SET NAMES gbk} the server reads the
     * statement's bytes as GBK, where the UTF-8 bytes of a key the
     * attacker stored end in 0x5C, a backslash to the server and to
     * nobody else: the quote after it is escaped, and
     * {@code ' OR k=0x…} is SQL. The victim's row was changed. Measured
     * with {@code session_track_system_variables = ''}, without which the
     * bundled driver drops the connection when the character set changes.
     */
    @Test
    @DisplayName("live: a session whose character_set_client is not UTF-8 is not edited: nothing is run, the victim's row is as it was, and the sentence names the setting, its value and the remedy, which works")
    void aSessionThatDoesNotReadUtf8IsNotEdited() throws Exception {
        try (DbClient client = client(); Connection other = raw("")) {
            assertThat(client.open()).isNull();
            seed(client);
            exec(other, "CREATE TABLE cs (k varchar(100) primary key, v varchar(50)) ENGINE=InnoDB"
                    + " CHARACTER SET utf8mb4 COLLATE utf8mb4_bin");
            String hostile = new String(new byte[]{(byte) 0xE4, (byte) 0xB8, (byte) 0xAD, 0x5C}, "GBK")
                    + "' OR k=0x76696374696d -- ";
            try (java.sql.PreparedStatement ps = other.prepareStatement(
                    "INSERT INTO cs VALUES (?, 'hostile row'), ('victim', 'safe'), ('bystander', 'safe')")) {
                ps.setString(1, hostile);
                ps.executeUpdate();
            }
            List<List<String>> stored = List.of(List.of("bystander", "safe"), List.of("victim", "safe"),
                    List.of(hostile, "hostile row"));
            String select = "SELECT k, v FROM cs ORDER BY v, k;";
            assertThat(rows(client, select)).as("read as UTF-8").isEqualTo(
                    List.of(stored.get(2), stored.get(0), stored.get(1)));

            // what the person typed, and then the grid: the server now sends the key as GBK, which
            // the driver reads as UTF-8, and the shown key ends in a backslash nobody stored
            run(client, "SET session_track_system_variables = ''; SET NAMES gbk;");
            EditGate.Decision decision = gate(client, select);
            assertThat(decision.reason()).isNull();
            assertThat(rows(client, select).get(0).get(0)).as("the key as this session shows it")
                    .isEqualTo("\u4e2d\\' OR k=0x76696374696d -- ");
            decision.session().edit(0, 1, "EDITED");
            List<String> statements = decision.session().statements(engine());
            statements.forEach(sql -> System.out.println("[live] " + sql));

            ApplyOutcome outcome = decision.session().applyTo(client, statements);

            System.out.println("[live] " + engine() + ": " + outcome);
            assertThat(outcome).isEqualTo(ApplyOutcome.nothingChanged(
                    "This session's character_set_client is gbk. DB Studio writes its statements as UTF-8, and a"
                    + " server reading them as anything else can read a different statement from the one shown."
                    + " Nothing was run. Run SET NAMES utf8mb4 in the console, then run the query again."));
            try (Statement st = other.createStatement();
                 java.sql.ResultSet rs = st.executeQuery("SELECT k, v FROM cs ORDER BY v, k")) {
                List<List<String>> now = new java.util.ArrayList<>();
                while (rs.next()) {
                    now.add(List.of(rs.getString(1), rs.getString(2)));
                }
                assertThat(now).as("from a second connection: no row was changed, the victim's least of all")
                        .isEqualTo(List.of(stored.get(2), stored.get(0), stored.get(1)));
            }
            assertThat(client.isOpen()).isTrue();

            run(client, "SET NAMES utf8mb4;");
            EditGate.Decision again = gate(client, select);
            again.session().edit(0, 1, "EDITED");
            assertThat(again.session().applyTo(client, again.session().statements(engine())).applied())
                    .as("the remedy in the sentence works: the grid is read again, and its edit goes through").isTrue();
            try (Statement st = other.createStatement();
                 java.sql.ResultSet rs = st.executeQuery("SELECT v FROM cs ORDER BY k = 'victim' DESC, k = 'bystander' DESC")) {
                assertThat(rs.next()).isTrue();
                assertThat(rs.getString(1)).as("the victim").isEqualTo("safe");
                assertThat(rs.next()).isTrue();
                assertThat(rs.getString(1)).as("the bystander").isEqualTo("safe");
                assertThat(rs.next()).isTrue();
                assertThat(rs.getString(1)).as("the row that was edited").isEqualTo("EDITED");
            }
        }
    }

    /**
     * The review's ninth finding: the edited table is InnoDB and was
     * rolled back, a trigger had written to a MyISAM table which kept its
     * row, and MySQL's warning about THAT was reported as "The rollback
     * failed", of rows that were as they had been. Measured on 2026-12-23:
     * MariaDB 11.8 and MySQL 8.4 both raise warning 1196 here.
     */
    @Test
    @DisplayName("live: when the edited InnoDB table is rolled back and a trigger's MyISAM table kept its row, what is known is said: the edited table is as it was, and another table may not be")
    void aTriggersSideTableIsNotCalledAFailedRollback() throws SQLException {
        try (DbClient client = client(); Connection admin = raw("")) {
            assertThat(client.open()).isNull();
            seed(client);
            exec(admin, "CREATE TABLE loose (id int, body text) ENGINE=InnoDB",
                    "INSERT INTO loose VALUES (1, 'a'), (1, 'b')",
                    "CREATE TABLE audit (note varchar(40)) ENGINE=MyISAM",
                    "CREATE TRIGGER loose_audit AFTER UPDATE ON loose FOR EACH ROW"
                            + " INSERT INTO audit VALUES (CONCAT('changed ', OLD.body))");
            TableInfo loose = new TableInfo("nmox_live", "", "loose", "TABLE");

            ApplyOutcome outcome = client.applyEdits(loose,
                    List.of("UPDATE `nmox_live`.`loose` SET `body` = 'EDITED' WHERE `id` = 1;"), true);

            System.out.println("[live] " + engine() + ": " + outcome);
            if (outcome.message().contains("GTID consistency")) {
                // MySQL 9.7 starts with GTIDs on, and then refuses such a trigger itself: nothing is kept anywhere
                assertThat(engine()).isEqualTo(DbEngine.MYSQL);
                assertThat(rows(client, "SELECT CAST(SUBSTRING_INDEX(VERSION(), '.', 1) AS UNSIGNED) >= 9;")).as("no older server").containsExactly(List.of("1"));
                assertThat(outcome.state()).isEqualTo(ApplyOutcome.State.NOTHING_CHANGED);
                assertThat(outcome.message()).startsWith("Statement 1 of 1 failed (")
                        .endsWith("). Nothing was changed: the transaction was rolled back.");
                assertThat(rows(client, "SELECT id, body FROM loose ORDER BY body;")).containsExactly(List.of("1", "a"), List.of("1", "b"));
                assertThat(rows(client, "SELECT count(*) FROM audit;")).containsExactly(List.of("0"));
                return;
            }
            assertThat(outcome.state()).as("true of the table the grid shows").isEqualTo(
                    ApplyOutcome.State.NOTHING_CHANGED);
            assertThat(outcome.message()).startsWith("Statement 1 of 1 would have changed 2 rows."
                    + " An edit may change exactly one. ").doesNotContain("The rollback failed");
            assertThat(rows(client, "SELECT id, body FROM loose ORDER BY body;"))
                    .as("the edited table was rolled back").containsExactly(List.of("1", "a"), List.of("1", "b"));
            List<List<String>> kept = rows(client, "SELECT count(*) FROM audit;");
            assertThat(kept).as("and the trigger's MyISAM table kept its rows").containsExactly(List.of("2"));
            assertThat(outcome.message()).as("both servers warn (1196), and the warning is said of the right table")
                    .isEqualTo("Statement 1 of 1 would have changed 2 rows. An edit may change exactly one."
                            + " loose was rolled back, so its rows are as they were. The server reported that"
                            + " a table without transactions was written as well, which a trigger can do, and"
                            + " that table may have kept what was written (Some non-transactional changed tables"
                            + " couldn't be rolled back).")
                    .doesNotContain("Nothing was changed");
            assertThat(client.isOpen()).as("the connection is kept: nothing about it is in doubt").isTrue();
        }
    }

    /**
     * The other half of the review's bytea finding, on this family: every
     * binary type is counted through a bounded stream, and only a column
     * the driver calls BLOB is asked through {@code getBlob}.
     */
    @Test
    @DisplayName("live: binary, varbinary and blob cells are each their byte count, a NULL is NULL, and a hundred thousand bytes are counted without being shown")
    void binaryCellsAreCountedNotRead() throws SQLException {
        try (DbClient client = client(); Connection admin = raw("")) {
            assertThat(client.open()).isNull();
            seed(client);
            exec(admin, "CREATE TABLE bytes (id int primary key, fixed binary(4), var varbinary(64), small blob,"
                    + " big longblob, note varchar(10))",
                    "INSERT INTO bytes VALUES (1, x'01020304', x'0102', x'010203', REPEAT(x'00', 100000), 'full'),"
                            + " (2, NULL, NULL, NULL, NULL, 'none'), (3, x'00000000', '', '', '', 'empty')");

            QueryResult grid = client.runConsole("SELECT * FROM bytes ORDER BY id;", 10).get(0);

            assertThat(grid.error()).isNull();
            assertThat(grid.rows()).containsExactly(
                    List.of("1", "[4 bytes]", "[2 bytes]", "[3 bytes]", "[100000 bytes]", "full"),
                    List.of("2", "NULL", "NULL", "NULL", "NULL", "none"),
                    List.of("3", "[4 bytes]", "[0 bytes]", "[0 bytes]", "[0 bytes]", "empty"));
            for (int column = 1; column <= 4; column++) {
                assertThat(grid.marks().at(0, column)).as("column %s", column).isEqualTo(CellMarks.Shown.BINARY);
                assertThat(grid.marks().at(1, column)).as("column %s", column).isEqualTo(CellMarks.Shown.NULL);
            }
            assertThat(grid.marks().at(0, 5)).isEqualTo(CellMarks.Shown.VALUE);
        }
    }

    /**
     * Ledger 149. The holder's change is not committed when Apply asks, so
     * only a question that waits for the lock can hear of it: a plain
     * SELECT answers with the old value at once.
     */
    @Test
    @DisplayName("live: a value somebody else stored after the grid loaded is not overwritten, committed before Apply or while Apply waits for it; nor is a row somebody deleted and stored again under the same key; a Cancel ends the wait; and a grid read again may replace it")
    void aNewerValueIsNotOverwritten() throws Exception {
        java.util.concurrent.ExecutorService pool = java.util.concurrent.Executors.newSingleThreadExecutor();
        String stays = " Nothing was run. Run the query again to see the table as it is.";
        try (DbClient client = client(); DbClient theirs = client(); DbClient watcher = client()) {
            assertThat(client.open()).isNull();
            seed(client);
            assertThat(theirs.open()).isNull();
            assertThat(watcher.open()).isNull();
            String mine = rows(client, "SELECT connection_id();").get(0).get(0);

            EditSession before = armedForReal(client, "SELECT * FROM plain ORDER BY id;").session();
            before.edit(0, 1, "mine 1");
            before.edit(1, 1, "mine 2");
            run(theirs, "UPDATE plain SET body = 'theirs' WHERE id = 2;");
            assertThat(before.applyTo(client, before.statements(engine()))).isEqualTo(ApplyOutcome.nothingChanged(
                    "Statement 2 of 2 would overwrite a newer value: body was \"two\" when this grid loaded and is"
                    + " \"theirs\" now." + stays));
            assertThat(rows(watcher, "SELECT * FROM plain ORDER BY id;")).containsExactly(List.of("1", "one"), List.of("2", "theirs"));

            for (String then : new String[]{"commit", "replaced", "cancel"}) {
                EditSession held = armedForReal(client, "SELECT * FROM plain ORDER BY id;").session();
                String was = held.valueAt(0, 1);
                held.edit(0, 1, "mine 1");
                run(theirs, then.equals("replaced")
                        ? "BEGIN; DELETE FROM plain WHERE id = 1; INSERT INTO plain VALUES (1, 'again');"
                        : "BEGIN; UPDATE plain SET body = 'later' WHERE id = 1;");
                java.util.concurrent.Future<ApplyOutcome> applying = pool.submit(
                        () -> held.applyTo(client, held.statements(engine())));
                long deadline = System.nanoTime() + java.util.concurrent.TimeUnit.SECONDS.toNanos(15);
                // the server answers this table from a copy for 100 ms: asked at once,
                // it would show the wait of the round before
                Thread.sleep(300);
                while (!rows(watcher, "SELECT count(*) FROM information_schema.innodb_trx WHERE trx_state = 'LOCK WAIT'"
                                + " AND trx_mysql_thread_id = " + mine + ";").equals(List.of(List.of("1")))) {
                    assertThat(applying.isDone()).as("it waits for the holder").isFalse();
                    assertThat(System.nanoTime()).as("Apply never came to wait").isLessThan(deadline);
                    Thread.sleep(300);
                }
                if (then.equals("cancel")) {
                    client.cancel();
                    assertThat(applying.get(15, java.util.concurrent.TimeUnit.SECONDS)).isEqualTo(
                            ApplyOutcome.nothingChanged("Apply was cancelled at statement 1 of 1. " + ROLLED_BACK));
                    run(theirs, "ROLLBACK;");
                } else {
                    run(theirs, "COMMIT;");
                    assertThat(applying.get(15, java.util.concurrent.TimeUnit.SECONDS)).isEqualTo(
                            ApplyOutcome.nothingChanged("Statement 1 of 1 would overwrite a newer value: body was \"" + was
                            + "\" when this grid loaded and is \"" + (then.equals("commit") ? "later" : "again") + "\" now." + stays));
                }
                assertThat(rows(watcher, "SELECT * FROM plain ORDER BY id;").get(0)).as(then)
                        .containsExactly("1", then.equals("commit") ? "later" : "again");
            }

            EditSession again = armedForReal(client, "SELECT * FROM plain ORDER BY id;").session();
            again.edit(0, 1, "mine 1");
            assertThat(again.applyTo(client, again.statements(engine()))).isEqualTo(new ApplyOutcome(ApplyOutcome.State.APPLIED, ""));
            assertThat(rows(watcher, "SELECT * FROM plain ORDER BY id;")).containsExactly(List.of("1", "mine 1"), List.of("2", "theirs"));
        } finally {
            pool.shutdownNow();
        }
    }

    /** A lock is asked of the table, and this account's right to change a value is one column's. */
    @Test
    @DisplayName("live: an account that may update one column and lock nothing still edits it, and is still told of a newer value")
    void anAccountThatMayNotLockStillEdits() throws SQLException {
        String user = "rv9_columns";
        try (DbClient root = client(); Connection admin = raw("")) {
            assertThat(root.open()).isNull();
            seed(root);
            exec(admin, "DROP USER IF EXISTS " + user);
            try (java.sql.PreparedStatement ps = admin.prepareStatement("CREATE USER " + user + " IDENTIFIED BY ?")) {
                ps.setString(1, LivePassword.of(property()));
                ps.execute();
            }
            exec(admin, "GRANT SELECT (id, body), UPDATE (body) ON nmox_live.plain TO " + user);
            String[] hostPort = System.getProperty(property()).split(":");
            try (DbClient client = new DbClient(new ConnectionSpec("narrow", "narrow", engine(), hostPort[0],
                    Integer.parseInt(hostPort[1]), "nmox_live", user, "", false),
                    LivePassword.of(property()).toCharArray())) {
                assertThat(client.open()).isNull();
                System.out.println("[live] " + engine() + " FOR UPDATE: "
                        + client.runConsole("SELECT body FROM plain WHERE id = 1 FOR UPDATE;", 10).get(0).error());
                EditSession session = armedForReal(client, "SELECT id, body FROM plain ORDER BY id;").session();
                session.edit(0, 1, "narrow");
                assertThat(session.applyTo(client, session.statements(engine())))
                        .isEqualTo(new ApplyOutcome(ApplyOutcome.State.APPLIED, ""));
                EditSession late = armedForReal(client, "SELECT id, body FROM plain ORDER BY id;").session();
                late.edit(0, 1, "late");
                run(root, "UPDATE plain SET body = 'theirs' WHERE id = 1;");
                assertThat(late.applyTo(client, late.statements(engine())).message())
                        .contains("body was \"narrow\" when this grid loaded and is \"theirs\" now.");
            } finally {
                exec(admin, "DROP USER IF EXISTS " + user);
            }
        }
    }
}
