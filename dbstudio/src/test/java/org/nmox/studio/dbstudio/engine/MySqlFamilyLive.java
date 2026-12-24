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
        String[] hostPort = System.getProperty(property()).split(":");
        return new DbClient(new ConnectionSpec("live", "live", engine(),
                hostPort[0], Integer.parseInt(hostPort[1]), "nmox_live", "root", "", false),
                System.getProperty(property() + ".password", "").toCharArray());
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
            + " Nothing was run. Commit or roll back in the console, then press Apply again.";
    private static final String AUTOCOMMIT_OFF = "This session has autocommit off, so whatever Apply ran would join"
            + " a transaction it did not start. Nothing was run. Run SET autocommit=1 in the console (it commits"
            + " what is pending), then press Apply again.";
    private static final String CANNOT_TELL = "DB Studio cannot tell whether anything was changed."
            + " Re-run the query to see the table as it is.";
    private static final String DROPPED = " DB Studio closed this connection, because it could not vouch for the"
            + " state it was left in. The next query opens a new one, without anything that was SET in the old session.";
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
        sign.setProperty("password", System.getProperty(property() + ".password", ""));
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
            run(holder, "START TRANSACTION; UPDATE plain SET body = 'held' WHERE id = 2;");
            try {
                java.util.concurrent.Future<ApplyOutcome> applying = pool.submit(() -> client.applyEdits(PLAIN, List.of(
                        "UPDATE `nmox_live`.`plain` SET `body` = 'EDITED 1' WHERE `id` = 1;",
                        "UPDATE `nmox_live`.`plain` SET `body` = 'EDITED 2' WHERE `id` = 2;"), true));
                long deadline = System.nanoTime() + java.util.concurrent.TimeUnit.SECONDS.toNanos(15);
                while (!rows(watcher, "SELECT count(*) FROM information_schema.innodb_trx WHERE trx_state = 'LOCK WAIT';")
                        .equals(List.of(List.of("1")))) {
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
                    + " anything was run. Nothing was changed." + DROPPED));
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
                assertThat(client.engineWithoutTransactions(new TableInfo("nmox_live", "", table, "TABLE")))
                        .as(engine).isEqualToIgnoringCase(engine);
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
            assertThat(client.engineWithoutTransactions(new TableInfo("nmox_live", "", "says_myisam", "TABLE")))
                    .as("InnoDB, whatever its comments say").isNull();
            assertThat(client.engineWithoutTransactions(new TableInfo("nmox_live", "", "says_innodb", "TABLE")))
                    .as("MyISAM, whatever its comments say").isEqualTo("MyISAM");
            assertThat(client.engineWithoutTransactions(new TableInfo("nmox_live", "", "plain_view", "VIEW")))
                    .as("a view has no engine").isNull();
            assertThat(client.engineWithoutTransactions(PLAIN)).isNull();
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
                        + " either the row has changed since the grid loaded, or it already holds this value."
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
                    .startsWith("Statement 1 of 1 matched 0 rows").endsWith(ROLLED_BACK);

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
        }
    }

    /**
     * A MyISAM table ignores ROLLBACK. Apply still edits it, as it always
     * did, and a statement it has to refuse there is reported as what it
     * is: "changed", not "would have changed". Ran green on 2026-12-23
     * against MariaDB 11.8 and MySQL 8.4: the DDL's engine line and
     * {@code information_schema.ENGINES} are read as both servers answer
     * them ({@link #theServerNamesEveryEngineWithoutTransactions} asks about
     * the other engines).
     */
    @Test
    @DisplayName("live: on a MyISAM table a refused statement is reported as changed and not undone, which is what happened")
    void aTableWithoutTransactionsIsNotCalledUnchanged() {
        try (DbClient client = client()) {
            assertThat(client.open()).isNull();
            seed(client);
            run(client, "CREATE TABLE flat (id int, body text) ENGINE=MyISAM;"
                    + " INSERT INTO flat VALUES (1, 'a'), (1, 'b'), (2, 'c');"
                    + " CREATE TABLE keyed_flat (id int primary key, body text) ENGINE=MyISAM;"
                    + " INSERT INTO keyed_flat VALUES (1, 'a');");
            TableInfo flat = new TableInfo("nmox_live", "", "flat", "TABLE");

            ApplyOutcome outcome = client.applyEdits(flat,
                    List.of("UPDATE `nmox_live`.`flat` SET `body` = 'EDITED' WHERE `id` = 1;"), true);

            System.out.println("[live] " + outcome);
            assertThat(outcome).isEqualTo(new ApplyOutcome(ApplyOutcome.State.NOT_UNDONE,
                    "Statement 1 of 1 changed 2 rows. An edit may change exactly one. What had already run could"
                    + " not be undone: flat is stored by the MyISAM engine, which has no transactions."
                    + " Re-run the query to see the table as it is."));
            assertThat(rows(client, "SELECT id, body FROM flat ORDER BY id, body;"))
                    .as("the message is true: MyISAM kept both rows")
                    .containsExactly(List.of("1", "EDITED"), List.of("1", "EDITED"), List.of("2", "c"));
            assertThat(rows(client, "SELECT @@autocommit;")).containsExactly(List.of("1"));
            assertThat(client.isOpen()).as("the connection itself is fine, and is kept").isTrue();

            // what the preview is told before Apply is pressed
            assertThat(client.engineWithoutTransactions(flat)).isEqualTo("MyISAM");
            assertThat(client.engineWithoutTransactions(new TableInfo("nmox_live", "", "plain", "TABLE"))).isNull();

            // a batch: statement 1 is kept the moment it runs, and statement 2's refusal says so
            // (the 3.14 review: the window then said "your edits are kept; fix and retry")
            run(client, "INSERT INTO keyed_flat VALUES (2, 'b');");
            TableInfo keyedFlat = new TableInfo("nmox_live", "", "keyed_flat", "TABLE");
            ApplyOutcome batch = client.applyEdits(keyedFlat, List.of(
                    "UPDATE `nmox_live`.`keyed_flat` SET `body` = 'KEPT' WHERE `id` = 1;",
                    "UPDATE `nmox_live`.`keyed_flat` SET `body` = 'never' WHERE `id` = 99;"), true);
            System.out.println("[live] " + batch);
            assertThat(batch.state()).isEqualTo(ApplyOutcome.State.NOT_UNDONE);
            assertThat(batch.tableMayHaveChanged()).isTrue();
            assertThat(batch.message()).startsWith("Statement 2 of 2 matched 0 rows")
                    .endsWith("What had already run could not be undone: keyed_flat is stored by the MyISAM engine,"
                            + " which has no transactions. Re-run the query to see the table as it is.");
            assertThat(rows(client, "SELECT id, body FROM keyed_flat ORDER BY id;"))
                    .containsExactly(List.of("1", "KEPT"), List.of("2", "b"));
            run(client, "UPDATE keyed_flat SET body = 'a' WHERE id = 1; DELETE FROM keyed_flat WHERE id = 2;");

            assertThat(editFirstRow(client, "SELECT * FROM keyed_flat;", 1, "edited"))
                    .as("a keyed MyISAM table is edited as before").hasSize(1);
            assertThat(rows(client, "SELECT body FROM keyed_flat;")).containsExactly(List.of("edited"));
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
     * session's mode is different by then (a {@code SET} in the console, a
     * reconnect onto the server's default), a statement written for "no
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
            run(client, "SET SESSION sql_mode = 'NO_BACKSLASH_ESCAPES';");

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
            run(client, "UPDATE plain SET body = 'one' WHERE id = 1; SET SESSION sql_mode = '';");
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
}
