package org.nmox.studio.dbstudio.engine;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.nmox.studio.dbstudio.model.ColumnInfo;
import org.nmox.studio.dbstudio.model.ConnectionSpec;
import org.nmox.studio.dbstudio.model.DbEngine;
import org.nmox.studio.dbstudio.model.TableInfo;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * What only a REAL PostgreSQL can answer: which relations its driver
 * hands the tree, and how the server reads the literal an in-grid edit
 * writes. Skipped unless {@code -Dnmox.pg.live=host:port} names a server
 * (CI has none). Run it against a throwaway container:
 * {@code docker run --rm -p 127.0.0.1:55432:5432 -e POSTGRES_PASSWORD=…
 * postgres:16-alpine}, then {@code -Dnmox.pg.live=127.0.0.1:55432
 * -Dnmox.pg.live.password=…}. It signs in as {@code postgres}, and works
 * in a schema of its own, {@code nmox_live}, which it drops first.
 *
 * <p>First run: 3.13.3, pgJDBC 42.7.15 against PostgreSQL 16. Both tests
 * failed before that release's fixes (debt ledger 144).
 */
@EnabledIfSystemProperty(named = "nmox.pg.live", matches = ".+:\\d+")
class PostgresLiveTest {

    private static String host() {
        return System.getProperty("nmox.pg.live").split(":")[0];
    }

    private static int port() {
        return Integer.parseInt(System.getProperty("nmox.pg.live").split(":")[1]);
    }

    private static char[] password() {
        return System.getProperty("nmox.pg.live.password", "").toCharArray();
    }

    private static DbClient client() {
        return new DbClient(new ConnectionSpec("live", "live", DbEngine.POSTGRES,
                host(), port(), "postgres", "postgres", "", false), password());
    }

    @BeforeEach
    void seed() throws SQLException {
        String url = "jdbc:postgresql://" + host() + ":" + port() + "/postgres";
        try (Connection admin = DriverManager.getConnection(url, "postgres", new String(password()));
             Statement st = admin.createStatement()) {
            for (String sql : List.of(
                    "DROP SCHEMA IF EXISTS nmox_live CASCADE",
                    "CREATE SCHEMA nmox_live",
                    "CREATE TABLE nmox_live.plain (id int primary key, body text)",
                    "INSERT INTO nmox_live.plain VALUES (1, 'one'), (2, 'two')",
                    "CREATE VIEW nmox_live.plain_view AS SELECT * FROM nmox_live.plain",
                    "CREATE TABLE nmox_live.events (id int, at date, primary key (id, at)) PARTITION BY RANGE (at)",
                    "CREATE TABLE nmox_live.events_2026 PARTITION OF nmox_live.events"
                            + " FOR VALUES FROM ('2026-01-01') TO ('2027-01-01')",
                    "CREATE MATERIALIZED VIEW nmox_live.plain_totals AS SELECT count(*) AS n FROM nmox_live.plain",
                    "CREATE EXTENSION IF NOT EXISTS file_fdw",
                    "DROP SERVER IF EXISTS nmox_live_files CASCADE",
                    "CREATE SERVER nmox_live_files FOREIGN DATA WRAPPER file_fdw",
                    "CREATE FOREIGN TABLE nmox_live.outside (line text) SERVER nmox_live_files"
                            + " OPTIONS (filename '/etc/hostname')")) {
                st.execute(sql);
            }
        }
    }

    /** The server is somebody's: the schema and the foreign server this class made are taken away again. */
    @org.junit.jupiter.api.AfterAll
    static void leaveNothingBehind() throws SQLException {
        String url = "jdbc:postgresql://" + host() + ":" + port() + "/postgres";
        try (Connection admin = DriverManager.getConnection(url, "postgres", new String(password()));
             Statement st = admin.createStatement()) {
            st.execute("DROP SCHEMA IF EXISTS nmox_live CASCADE");
            st.execute("DROP SCHEMA IF EXISTS nmox_live_b CASCADE");
            st.execute("DROP SERVER IF EXISTS nmox_live_files CASCADE");
        }
    }

    @Test
    @DisplayName("live: a partitioned parent, a materialized view, a foreign table and a temporary table are in the tree")
    void theTreeShowsEveryKindThatHoldsOrShowsRows() {
        try (DbClient client = client()) {
            assertThat(client.open()).as("the server answers").isNull();
            assertThat(client.runConsole("CREATE TEMP TABLE scratch (id int primary key, note text);", 10)
                    .get(0).isError()).isFalse();

            List<TableInfo> ours = client.listTables().stream()
                    .filter(t -> t.schema().equals("nmox_live") || t.name().equals("scratch")).toList();
            ours.forEach(t -> System.out.println("[live] " + t.schema() + "." + t.name() + " = " + t.type()));

            assertThat(ours).extracting(TableInfo::name, TableInfo::type).containsExactly(
                    org.assertj.core.groups.Tuple.tuple("events_2026", "TABLE"),
                    org.assertj.core.groups.Tuple.tuple("plain", "TABLE"),
                    org.assertj.core.groups.Tuple.tuple("events", "PARTITIONED TABLE"),
                    org.assertj.core.groups.Tuple.tuple("outside", "FOREIGN TABLE"),
                    org.assertj.core.groups.Tuple.tuple("scratch", "TEMPORARY TABLE"),
                    org.assertj.core.groups.Tuple.tuple("plain_view", "VIEW"),
                    org.assertj.core.groups.Tuple.tuple("plain_totals", "MATERIALIZED VIEW"));
            for (TableInfo t : ours) {
                assertThat(client.columns(t)).as("%s opens: its columns are read", t.name()).isNotEmpty();
            }

            TableInfo totals = ours.get(6);
            QueryResult grid = client.runConsole("SELECT * FROM nmox_live.plain_totals;", 10).get(0);
            assertThat(grid.rows()).containsExactly(List.of("2"));
            assertThat(EditGate.decide(DbEngine.POSTGRES, DbEngine.Kind.SQL, grid, ours, client::columns).reason())
                    .as("a materialized view is refused as a view").isEqualTo("Read-only — plain_totals is a view");
            assertThat(totals.isView()).isTrue();

            QueryResult events = client.runConsole("SELECT * FROM nmox_live.events;", 10).get(0);
            assertThat(EditGate.decide(DbEngine.POSTGRES, DbEngine.Kind.SQL, events, ours, client::columns).editable())
                    .as("a partitioned parent has its key and takes an edit").isTrue();
        }
    }

    /**
     * The measurement behind {@code UpdateBuilder}'s E'' literal. Before
     * 3.13.3, with the setting off, the second value ran as
     * {@code UPDATE … SET body = 'x'''} with no WHERE, then the DELETE:
     * update count 2, row 2 gone. The first value was a syntax error.
     */
    @Test
    @DisplayName("live: a typed value with a backslash edits one row and stays a value, with standard_conforming_strings on or off")
    void aBackslashValueStaysAValueUnderEitherSetting() {
        TableInfo plain = new TableInfo("", "nmox_live", "plain", "TABLE");
        for (String setting : List.of("on", "off")) {
            try (DbClient client = client()) {
                assertThat(client.open()).isNull();
                List<ColumnInfo> columns = client.columns(plain);
                assertThat(client.runConsole("SET standard_conforming_strings = " + setting + ";", 10)
                        .get(0).isError()).isFalse();
                for (String typed : List.of("C:\\", "x\\'; DELETE FROM nmox_live.plain WHERE id = 2; --",
                        "no backslash, it's plain")) {
                    String sql = UpdateBuilder.update(DbEngine.POSTGRES, plain, columns, List.of("id", "body"),
                            List.of("1", "one"), Map.of(1, typed));
                    System.out.println("[live] " + setting + ": " + sql);

                    List<QueryResult> ran = client.runConsole(sql, 10);

                    assertThat(ran).as("%s: one statement reached the server", setting).hasSize(1);
                    assertThat(ran.get(0).error()).as(setting).isNull();
                    assertThat(ran.get(0).updateCount()).as("%s: one row, the WHERE held", setting).isEqualTo(1);
                    assertThat(client.runConsole("SELECT id, body FROM nmox_live.plain ORDER BY id;", 10)
                            .get(0).rows()).as("%s: the value is stored as typed and row 2 is untouched", setting)
                            .containsExactly(List.of("1", typed), List.of("2", "two"));
                }
            }
        }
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

    /** Edits the grid's first row through the gate and Apply's own path; returns the statements run. */
    private static List<String> editFirstRow(DbClient client, String select, int column, String typed) {
        QueryResult grid = client.runConsole(select, 10).get(0);
        EditGate.Decision decision = EditGate.decide(DbEngine.POSTGRES, DbEngine.Kind.SQL, grid,
                client.listTables(), client::columns, client::backslashEscapes);
        assertThat(decision.reason()).as(select).isNull();
        decision.session().edit(0, column, typed);
        List<String> statements = decision.session().statements(DbEngine.POSTGRES);
        statements.forEach(sql -> System.out.println("[live] " + sql));
        assertThat(decision.session().applyTo(client, statements))
                .as("one cell edited, one row written and committed: %s", statements)
                .isEqualTo(new ApplyOutcome(ApplyOutcome.State.APPLIED, ""));
        return statements;
    }

    private static final String ROLLED_BACK = "Nothing was changed: the transaction was rolled back.";

    /**
     * Ledger 146's second paragraph, closed in 3.14: "exactly one row or
     * roll back". The statement shapes are the measured ones. A key that
     * is not the table's own is what every wrong-table edit of 3.13.4
     * came to. The plain-literal statement is the one 3.13.3 measured
     * with {@code standard_conforming_strings} off: it ran as an UPDATE
     * without its WHERE and then a DELETE. Ran green on 2026-12-23 against
     * PostgreSQL 16 (pgJDBC 42.7.15); the rule itself is also run for real
     * against SQLite in {@code JdbcApplyTest}.
     */
    @Test
    @DisplayName("live: a statement that would change two rows, or that reads as two statements, is refused and nothing is changed")
    void aStatementThatWouldChangeTwoRowsChangesNone() {
        try (DbClient client = client(); DbClient other = client()) {
            assertThat(client.open()).isNull();
            assertThat(other.open()).isNull();
            run(client, "CREATE TABLE nmox_live.loose (code text, id int, body text);"
                    + " INSERT INTO nmox_live.loose VALUES ('a', 1, 'loose a'), ('b', 1, 'loose b');");
            TableInfo loose = new TableInfo("", "nmox_live", "loose", "TABLE");
            String twoRows = "UPDATE \"nmox_live\".\"loose\" SET \"body\" = 'EDITED' WHERE \"id\" = 1;";
            String good = "UPDATE \"nmox_live\".\"plain\" SET \"body\" = 'EDITED' WHERE \"id\" = 1;";
            List<List<String>> looseSeeded = List.of(List.of("a", "loose a"), List.of("b", "loose b"));
            List<List<String>> plainSeeded = List.of(List.of("1", "one"), List.of("2", "two"));

            ApplyOutcome outcome = client.applyEdits(loose, List.of(twoRows), true);

            System.out.println("[live] " + outcome);
            assertThat(outcome).isEqualTo(ApplyOutcome.nothingChanged("Statement 1 of 1 would have changed 2 rows."
                    + " An edit may change exactly one. " + ROLLED_BACK));
            assertThat(rows(client, "SELECT code, body FROM nmox_live.loose ORDER BY code;")).isEqualTo(looseSeeded);
            assertThat(rows(other, "SELECT code, body FROM nmox_live.loose ORDER BY code;"))
                    .as("a second session reads both rows as they were").isEqualTo(looseSeeded);
            run(other, "SET lock_timeout = '2s'; UPDATE nmox_live.loose SET body = 'loose b' WHERE code = 'b';");

            // all or nothing, and a statement the server rejects ends the batch the same way
            assertThat(client.applyEdits(loose, List.of(good, twoRows), true)).isEqualTo(ApplyOutcome.nothingChanged(
                    "Statement 2 of 2 would have changed 2 rows. An edit may change exactly one. " + ROLLED_BACK));
            ApplyOutcome rejected = client.applyEdits(loose, List.of(good,
                    "UPDATE \"nmox_live\".\"plain\" SET \"id\" = 2 WHERE \"id\" = 1;"), true);
            System.out.println("[live] " + rejected);
            assertThat(rejected.message()).startsWith("Statement 2 of 2 failed (").endsWith("). " + ROLLED_BACK);
            assertThat(client.applyEdits(loose, List.of(
                    "UPDATE \"nmox_live\".\"plain\" SET \"body\" = 'EDITED' WHERE \"id\" = 99;"), true).message())
                    .startsWith("Statement 1 of 1 matched 0 rows").endsWith(ROLLED_BACK);
            assertThat(rows(other, "SELECT id, body FROM nmox_live.plain ORDER BY id;")).isEqualTo(plainSeeded);

            // 3.13.3's statement, as it was written before that release's fix
            run(client, "SET standard_conforming_strings = off;");
            ApplyOutcome brokeOut = client.applyEdits(new TableInfo("", "nmox_live", "plain", "TABLE"), List.of(
                    "UPDATE \"nmox_live\".\"plain\" SET \"body\" = 'x\\''; DELETE FROM nmox_live.plain WHERE id = 2; --'"
                    + " WHERE \"id\" = 1;"), true);
            System.out.println("[live] " + brokeOut);
            assertThat(brokeOut).as("since the 3.14 review it is not even sent: this session reads it as two")
                    .isEqualTo(ApplyOutcome.nothingChanged(NOT_ONE_UPDATE));
            assertThat(rows(other, "SELECT id, body FROM nmox_live.plain ORDER BY id;"))
                    .as("neither the UPDATE that lost its WHERE nor the DELETE is kept").isEqualTo(plainSeeded);

            assertThat(client.applyEdits(loose, List.of(good), true).applied())
                    .as("and the same connection applies a good edit afterwards").isTrue();
            assertThat(rows(other, "SELECT body FROM nmox_live.plain WHERE id = 1;")).containsExactly(List.of("EDITED"));
        }
    }

    /**
     * Apply commits or rolls back its own transaction, so it must not find
     * itself inside a {@code BEGIN} someone typed. pgJDBC knows the
     * session's state from the server's last answer. Ran green on
     * 2026-12-23 against PostgreSQL 16.
     */
    @Test
    @DisplayName("live: inside a typed BEGIN, Apply runs nothing and the typed transaction is still the user's to end")
    void aTypedTransactionIsNotApplysToEnd() {
        try (DbClient client = client(); DbClient other = client()) {
            assertThat(client.open()).isNull();
            assertThat(other.open()).isNull();
            TableInfo plain = new TableInfo("", "nmox_live", "plain", "TABLE");
            List<String> edit = List.of("UPDATE \"nmox_live\".\"plain\" SET \"body\" = 'EDITED' WHERE \"id\" = 1;");
            List<List<String>> seeded = List.of(List.of("1", "one"), List.of("2", "two"));
            run(client, "BEGIN; UPDATE nmox_live.plain SET body = 'typed' WHERE id = 2;");

            ApplyOutcome outcome = client.applyEdits(plain, edit, true);

            System.out.println("[live] " + outcome);
            assertThat(outcome.state()).isEqualTo(ApplyOutcome.State.NOTHING_CHANGED);
            assertThat(outcome.message()).startsWith("This session is already inside a transaction");
            assertThat(rows(other, "SELECT id, body FROM nmox_live.plain ORDER BY id;"))
                    .as("the typed work was not committed, and the edit did not run").isEqualTo(seeded);
            assertThat(rows(client, "SELECT body FROM nmox_live.plain WHERE id = 2;"))
                    .as("and not rolled back").containsExactly(List.of("typed"));
            run(client, "ROLLBACK;");
            assertThat(rows(client, "SELECT id, body FROM nmox_live.plain ORDER BY id;")).isEqualTo(seeded);

            // a transaction that has failed is still open, and still not Apply's
            client.runConsole("BEGIN; SELECT 1/0;", 10);
            assertThat(client.applyEdits(plain, edit, true).message())
                    .startsWith("This session is already inside a transaction");
            run(client, "ROLLBACK;");
            assertThat(client.applyEdits(plain, edit, true).applied()).as("and afterwards Apply goes through").isTrue();
        }
    }

    private static final String NOT_ONE_UPDATE = "Statement 1 of 1 does not read as one UPDATE in this session,"
            + " so none of the statements was run. " + ROLLED_BACK;
    private static final String CANNOT_TELL = "DB Studio cannot tell whether anything was changed."
            + " Re-run the query to see the table as it is.";
    private static final String DROPPED = " DB Studio closed this connection, because it could not vouch for the"
            + " state it was left in. The next query opens a new one, without anything that was SET in the old session.";
    private static final TableInfo PLAIN = new TableInfo("", "nmox_live", "plain", "TABLE");
    private static final List<List<String>> PLAIN_SEEDED = List.of(List.of("1", "one"), List.of("2", "two"));

    /**
     * The 3.14 review's statement, as it ran through {@code DbClient.applyEdits}
     * on PostgreSQL 16 with {@code standard_conforming_strings=off}: the
     * console's splitter reads it as one statement, the session reads three,
     * the UPDATE lost its WHERE, the COMMIT kept it, the DELETE ran, and Apply
     * said "Nothing was changed: the transaction was rolled back".
     */
    private static final String SMUGGLED = "UPDATE \"nmox_live\".\"plain\" SET \"body\" = 'x\\''; COMMIT;"
            + " DELETE FROM nmox_live.plain WHERE id = 2; --' WHERE \"id\" = 1;";

    private static Connection raw() throws SQLException {
        return DriverManager.getConnection("jdbc:postgresql://" + host() + ":" + port() + "/postgres",
                "postgres", new String(password()));
    }

    /**
     * What the driver and the server say of a session, for a failure
     * message: its transaction state on both sides, the statement the
     * server ran on it last, and the threads that are on a database
     * connection right now. A shared connection that is found inside a
     * transaction nobody in the test began is only half a finding without
     * who began it.
     */
    private static String sessionAsSeen(Connection shared, String pid) {
        StringBuilder seen = new StringBuilder();
        try {
            seen.append("driver ").append(shared.getClass().getMethod("getTransactionState").invoke(shared))
                    .append(", autocommit ").append(shared.getAutoCommit());
        } catch (ReflectiveOperationException | SQLException e) {
            seen.append("the driver would not say (").append(e).append(')');
        }
        try (Connection other = raw(); Statement st = other.createStatement();
             java.sql.ResultSet rs = st.executeQuery("SELECT state, xact_start IS NOT NULL, query"
                     + " FROM pg_stat_activity WHERE pid = " + Integer.parseInt(pid))) {
            while (rs.next()) {
                seen.append("; server ").append(rs.getString(1)).append(", transaction open ")
                        .append(rs.getBoolean(2)).append(", last ran: ").append(rs.getString(3));
            }
        } catch (SQLException | RuntimeException e) {
            seen.append("; the server would not say (").append(e).append(')');
        }
        Thread.getAllStackTraces().forEach((thread, stack) -> {
            if (thread != Thread.currentThread() && java.util.Arrays.stream(stack).anyMatch(frame ->
                    frame.getClassName().startsWith("org.postgresql")
                            || frame.getClassName().startsWith("org.netbeans.modules.db"))) {
                seen.append("; thread ").append(thread.getName()).append(' ').append(java.util.Arrays.asList(stack));
            }
        });
        return seen.toString();
    }

    @Test
    @DisplayName("live: a COMMIT smuggled past the console's reading is refused before it runs, because the session is asked how it reads its quotes")
    void aSmuggledCommitIsRefusedBeforeItRuns() {
        try (DbClient client = client(); DbClient other = client()) {
            assertThat(client.open()).isNull();
            assertThat(other.open()).isNull();
            assertThat(SqlSplitter.split(SMUGGLED)).as("the console's reading: one statement").hasSize(1);
            run(client, "SET standard_conforming_strings = off;");

            ApplyOutcome outcome = client.applyEdits(PLAIN, List.of(SMUGGLED), true);

            System.out.println("[live] " + outcome);
            assertThat(outcome).isEqualTo(ApplyOutcome.nothingChanged(NOT_ONE_UPDATE));
            assertThat(rows(other, "SELECT id, body FROM nmox_live.plain ORDER BY id;"))
                    .as("and it is true: every row is as it was").isEqualTo(PLAIN_SEEDED);
            assertThat(client.isOpen()).as("nothing ran, so the connection is kept").isTrue();

            // a good statement behind it is not run either: all are read before any is sent
            assertThat(client.applyEdits(PLAIN, List.of(
                    "UPDATE \"nmox_live\".\"plain\" SET \"body\" = 'EDITED' WHERE \"id\" = 2;", SMUGGLED), true))
                    .isEqualTo(ApplyOutcome.nothingChanged("Statement 2 of 2 does not read as one UPDATE in this"
                            + " session, so none of the statements was run. " + ROLLED_BACK));
            assertThat(rows(other, "SELECT id, body FROM nmox_live.plain ORDER BY id;")).isEqualTo(PLAIN_SEEDED);

            // with the setting on, the same text IS one UPDATE of one row, and it runs as one
            run(client, "SET standard_conforming_strings = on;");
            assertThat(client.applyEdits(PLAIN, List.of(SMUGGLED), true))
                    .isEqualTo(new ApplyOutcome(ApplyOutcome.State.APPLIED, ""));
            assertThat(rows(other, "SELECT id, body FROM nmox_live.plain ORDER BY id;")).containsExactly(
                    List.of("1", "x\\'; COMMIT; DELETE FROM nmox_live.plain WHERE id = 2; --"), List.of("2", "two"));
        }
    }

    /**
     * The second net, held against the real server by taking the first one
     * away: a probe that answers "this session does not escape" when it
     * does. pgJDBC then sends the three statements, and what Apply must not
     * do is what it did before the review.
     */
    @Test
    @DisplayName("live: when the driver did run more than one statement, Apply says it cannot tell, never that nothing was changed")
    void whenMoreThanOneStatementRanNobodyClaimsARollback() throws SQLException {
        JdbcApply.Probe misreads = new JdbcApply.Probe() {
            @Override
            public JdbcApply.Literals literals(Connection c) {
                // the session is asked, as it always is (that question is also what opens the
                // transaction on the server), and then its answer is replaced by the wrong one
                assertThat(JdbcApply.Probe.POSTGRES.literals(c).readings())
                        .containsExactly(OneUpdate.Reading.postgres(false));
                return new JdbcApply.Literals(true, Boolean.TRUE, List.of(OneUpdate.Reading.postgres(true)));
            }

            @Override
            public boolean mustBeOpen(boolean answered, boolean changedRow, JdbcCore.TableEngine engine) {
                return JdbcApply.Probe.POSTGRES.mustBeOpen(answered, changedRow, engine);
            }
        };
        try (Connection c = raw(); DbClient other = client()) {
            assertThat(other.open()).isNull();
            try (Statement st = c.createStatement()) {
                st.execute("SET standard_conforming_strings = off");
            }

            JdbcApply.Ran ran = JdbcApply.run(c, JdbcApply.Tx.POSTGRES, misreads, PLAIN, List.of(SMUGGLED), true,
                    new JdbcCore.CancelHook());

            System.out.println("[live] " + ran);
            assertThat(ran.outcome()).as("both nets speak: the driver reported more results, and the server's"
                    + " own state shows that the transaction Apply began is over")
                    .isEqualTo(new ApplyOutcome(ApplyOutcome.State.CANNOT_TELL,
                    "Statement 1 of 1 did not run as one UPDATE: the database ran more than one statement,"
                    + " or answered with rows. The transaction Apply began was ended before Apply ended it:"
                    + " by a statement that commits, or by something else using this connection. " + CANNOT_TELL));
            assertThat(ran.connectionSuspect()).isTrue();
            assertThat(rows(other, "SELECT id, body FROM nmox_live.plain ORDER BY id;"))
                    .as("the measured damage: the UPDATE without its WHERE was committed and row 2 deleted,"
                            + " which is why 'nothing was changed' may never be said here")
                    .containsExactly(List.of("1", "x'"));
        }
    }

    /**
     * The third net: the transaction Apply began is no longer open when it
     * comes to use it. On a Services connection this is a {@code COMMIT}
     * run from the platform's SQL editor between two of Apply's statements;
     * here the probe sends one on the same connection, at that moment. (A
     * JDBC {@code commit()} from elsewhere no longer can: Apply leaves
     * pgJDBC's autocommit flag on, and pgJDBC refuses to commit then.)
     * Before the review statement 1 was kept and Apply said "Nothing was
     * changed" on the strength of statement 2's rollback.
     */
    @Test
    @DisplayName("live: a commit by someone else between Apply's statements is noticed from the server's own state, and the next statement is not sent")
    void aForeignCommitBetweenStatementsIsNoticed() throws SQLException {
        try (Connection c = raw(); DbClient other = client()) {
            assertThat(other.open()).isNull();
            try (Statement st = c.createStatement()) {
                st.execute("CREATE TABLE nmox_live.loose (code text, id int, body text)");
                st.execute("INSERT INTO nmox_live.loose VALUES ('a', 1, 'loose a'), ('b', 1, 'loose b')");
            }
            int[] asked = {0};
            JdbcApply.Probe shared = new JdbcApply.Probe() {
                @Override
                public JdbcApply.Literals literals(Connection connection) {
                    return JdbcApply.Probe.POSTGRES.literals(connection);
                }

                @Override
                public boolean mustBeOpen(boolean answered, boolean changedRow, JdbcCore.TableEngine engine) {
                    return JdbcApply.Probe.POSTGRES.mustBeOpen(answered, changedRow, engine);
                }

                @Override
                public Answer transactionOpen(Connection connection) {
                    if (++asked[0] == 2) { // before statement 2: statement 1 has run
                        try (Statement elsewhere = connection.createStatement()) {
                            assertThat(org.assertj.core.api.Assertions.catchThrowable(connection::commit))
                                    .as("pgJDBC's own commit() is refused while its flag says autocommit")
                                    .isInstanceOf(SQLException.class);
                            elsewhere.execute("COMMIT");
                        } catch (SQLException e) {
                            throw new IllegalStateException(e);
                        }
                    }
                    return JdbcApply.Probe.POSTGRES.transactionOpen(connection);
                }
            };

            JdbcApply.Ran ran = JdbcApply.run(c, JdbcApply.Tx.POSTGRES, shared, PLAIN, List.of(
                    "UPDATE \"nmox_live\".\"plain\" SET \"body\" = 'KEPT' WHERE \"id\" = 1;",
                    "UPDATE \"nmox_live\".\"loose\" SET \"body\" = 'EDITED' WHERE \"id\" = 1;"), true,
                    new JdbcCore.CancelHook());

            System.out.println("[live] " + ran);
            assertThat(ran.outcome()).isEqualTo(new ApplyOutcome(ApplyOutcome.State.CANNOT_TELL,
                    "The transaction Apply began was ended before Apply ended it: by a statement that commits,"
                    + " or by something else using this connection. " + CANNOT_TELL));
            assertThat(ran.connectionSuspect()).isTrue();
            assertThat(rows(other, "SELECT id, body FROM nmox_live.plain ORDER BY id;"))
                    .as("statement 1 was kept by that commit").containsExactly(List.of("1", "KEPT"), List.of("2", "two"));
            assertThat(rows(other, "SELECT code, body FROM nmox_live.loose ORDER BY code;"))
                    .as("and statement 2 was never sent into a transaction that was not Apply's")
                    .containsExactly(List.of("a", "loose a"), List.of("b", "loose b"));
            assertThat(c.getAutoCommit()).isTrue();
        }
    }

    /**
     * A Services connection is one {@code java.sql.Connection} for the
     * whole IDE, so a statement can arrive from another thread while Apply
     * holds its transaction. Measured on 2026-12-23 (pgJDBC 42.7.15,
     * PostgreSQL 16): when Apply turned pgJDBC's autocommit off and on
     * again, such a statement was given a {@code BEGIN} of its own by the
     * driver and nobody ended it; the connection came back in autocommit
     * AND inside a transaction after 1892 of 2000 rounds, and whatever ran
     * on it later stayed uncommitted. The ping is what makes that visible:
     * it waits behind the statement in flight, and the server's answer to
     * it carries the session's state. With {@code BEGIN} and
     * {@code COMMIT} sent as statements the count is 0.
     */
    @Test
    @DisplayName("live: a statement from another thread during Apply is never left a transaction of its own; the connection comes back in autocommit and outside any transaction")
    void aStatementFromElsewhereIsNotLeftATransactionOfItsOwn() throws Exception {
        try (Connection c = raw()) {
            java.util.concurrent.atomic.AtomicBoolean stop = new java.util.concurrent.atomic.AtomicBoolean();
            java.util.concurrent.atomic.AtomicInteger arrived = new java.util.concurrent.atomic.AtomicInteger();
            java.util.concurrent.atomic.AtomicReference<Throwable> failed =
                    new java.util.concurrent.atomic.AtomicReference<>();
            Thread elsewhere = new Thread(() -> {
                while (!stop.get()) {
                    try (Statement st = c.createStatement()) {
                        st.execute("SELECT 1");
                        arrived.incrementAndGet();
                    } catch (SQLException | RuntimeException e) {
                        failed.compareAndSet(null, e);
                        return;
                    }
                }
            }, "elsewhere in the IDE");
            elsewhere.start();
            int rounds = 300;
            int leftInATransaction = 0;
            int notApplied = 0;
            try {
                for (int round = 0; round < rounds; round++) {
                    JdbcApply.Ran ran = JdbcApply.run(c, DbEngine.POSTGRES, PLAIN, List.of(
                            "UPDATE \"nmox_live\".\"plain\" SET \"body\" = 'round " + round + "' WHERE \"id\" = 1;"),
                            true, new JdbcCore.CancelHook());
                    if (!ran.outcome().applied() || ran.connectionSuspect()) {
                        notApplied++;
                    }
                    assertThat(c.isValid(3)).isTrue();
                    if (JdbcCore.driverTransactionOpen(c) != Answer.NO) {
                        leftInATransaction++;
                        try (Statement st = c.createStatement()) {
                            st.execute("COMMIT"); // what a user would have had to type, had they known
                        }
                    }
                }
            } finally {
                stop.set(true);
                elsewhere.join(10_000);
            }
            System.out.println("[live] " + rounds + " rounds, " + arrived.get() + " statements from elsewhere, left in a"
                    + " transaction " + leftInATransaction + ", not applied " + notApplied);
            assertThat(failed.get()).as("the other thread's statements all ran").isNull();
            assertThat(arrived.get()).as("and there were enough of them to arrive during an Apply").isGreaterThan(rounds);
            assertThat(leftInATransaction).as("rounds after which the connection was in autocommit AND in a transaction")
                    .isZero();
            assertThat(notApplied).as("rounds that did not apply cleanly").isZero();
            assertThat(c.getAutoCommit()).isTrue();
        }
    }

    @Test
    @DisplayName("live: Apply's BEGIN inside a transaction somebody else opened is a refusal, not a warning read past, and that transaction is left open")
    void aBeginInsideSomeoneElsesTransactionIsRefused() throws SQLException {
        try (Connection c = raw(); Statement st = c.createStatement()) {
            st.execute("BEGIN");
            st.execute("UPDATE nmox_live.plain SET body = 'typed' WHERE id = 2");

            assertThat(org.assertj.core.api.Assertions.catchThrowable(() -> JdbcApply.Tx.POSTGRES.begin(c)))
                    .isInstanceOf(JdbcApply.AlreadyOpen.class);

            assertThat(JdbcCore.driverTransactionOpen(c)).as("neither committed nor rolled back").isEqualTo(Answer.YES);
            st.execute("ROLLBACK");
            assertThat(JdbcCore.driverTransactionOpen(c)).isEqualTo(Answer.NO);
        }
    }

    /**
     * Measured in the 3.14 review: another session held a row lock,
     * Apply's second statement waited on it, and the window offered
     * nothing to press. Cancel now reaches the statement in flight.
     */
    @Test
    @DisplayName("live: Cancel while a statement of Apply's waits on someone else's lock stops it, rolls back, and says that it was a Cancel")
    void cancelDuringALockWaitRollsBack() throws Exception {
        java.util.concurrent.ExecutorService pool = java.util.concurrent.Executors.newSingleThreadExecutor();
        try (DbClient client = client(); DbClient holder = client(); DbClient watcher = client()) {
            assertThat(client.open()).isNull();
            assertThat(holder.open()).isNull();
            assertThat(watcher.open()).isNull();
            run(holder, "BEGIN; UPDATE nmox_live.plain SET body = 'held' WHERE id = 2;");
            try {
                java.util.concurrent.Future<ApplyOutcome> applying = pool.submit(() -> client.applyEdits(PLAIN, List.of(
                        "UPDATE \"nmox_live\".\"plain\" SET \"body\" = 'EDITED 1' WHERE \"id\" = 1;",
                        "UPDATE \"nmox_live\".\"plain\" SET \"body\" = 'EDITED 2' WHERE \"id\" = 2;"), true));
                long deadline = System.nanoTime() + java.util.concurrent.TimeUnit.SECONDS.toNanos(15);
                while (!rows(watcher, "SELECT count(*) FROM pg_locks WHERE NOT granted;").equals(List.of(List.of("1")))) {
                    if (applying.isDone()) {
                        org.junit.jupiter.api.Assertions.fail("Apply came back without waiting: " + applying.get());
                    }
                    assertThat(System.nanoTime()).as("statement 2 came to wait on the lock").isLessThan(deadline);
                    Thread.sleep(50);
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
            assertThat(rows(watcher, "SELECT id, body FROM nmox_live.plain ORDER BY id;"))
                    .as("statement 1 went back too").isEqualTo(PLAIN_SEEDED);
            assertThat(client.isOpen()).as("a Cancel leaves the connection as good as it was").isTrue();
            assertThat(client.applyEdits(PLAIN, List.of(
                    "UPDATE \"nmox_live\".\"plain\" SET \"body\" = 'EDITED' WHERE \"id\" = 1;"), true).applied())
                    .as("and the same connection applies the next edit: that Cancel is not remembered").isTrue();
        } finally {
            pool.shutdownNow();
        }
    }

    @Test
    @DisplayName("live: a commit the server refuses (a deferred constraint) changed nothing, and is not mistaken for a transaction somebody else ended")
    void aCommitTheServerRefusesChangedNothing() {
        try (DbClient client = client(); DbClient other = client()) {
            assertThat(client.open()).isNull();
            assertThat(other.open()).isNull();
            run(client, "CREATE TABLE nmox_live.late (id int primary key,"
                    + " code text UNIQUE DEFERRABLE INITIALLY DEFERRED);"
                    + " INSERT INTO nmox_live.late VALUES (1, 'a'), (2, 'b');");

            ApplyOutcome outcome = client.applyEdits(new TableInfo("", "nmox_live", "late", "TABLE"),
                    List.of("UPDATE \"nmox_live\".\"late\" SET \"code\" = 'a' WHERE \"id\" = 2;"), true);

            System.out.println("[live] " + outcome);
            assertThat(outcome.state()).isEqualTo(ApplyOutcome.State.NOTHING_CHANGED);
            assertThat(outcome.message()).startsWith("The commit failed (").endsWith("). " + ROLLED_BACK);
            assertThat(client.isOpen()).isTrue();
            assertThat(rows(other, "SELECT id, code FROM nmox_live.late ORDER BY id;"))
                    .containsExactly(List.of("1", "a"), List.of("2", "b"));
            assertThat(client.applyEdits(PLAIN, List.of(
                    "UPDATE \"nmox_live\".\"plain\" SET \"body\" = 'EDITED' WHERE \"id\" = 1;"), true).applied()).isTrue();
        }
    }

    @Test
    @DisplayName("live: a connection the server ended while it was idle ran nothing and says so; the next Apply dials a new one")
    void aConnectionThatDiedWhileIdleRanNothing() {
        try (DbClient client = client(); DbClient other = client()) {
            assertThat(client.open()).isNull();
            assertThat(other.open()).isNull();
            String pid = rows(client, "SELECT pg_backend_pid();").get(0).get(0);
            run(other, "SELECT pg_terminate_backend(" + Integer.parseInt(pid) + ");");
            List<String> edit = List.of("UPDATE \"nmox_live\".\"plain\" SET \"body\" = 'EDITED' WHERE \"id\" = 1;");

            ApplyOutcome outcome = client.applyEdits(PLAIN, edit, true);

            System.out.println("[live] " + outcome);
            assertThat(outcome).as("before the review: NOT_UNDONE, 'the rollback failed (This connection has been closed.)'")
                    .isEqualTo(ApplyOutcome.nothingChanged("This connection stopped answering before anything was"
                            + " run. Nothing was changed." + DROPPED));
            assertThat(rows(other, "SELECT id, body FROM nmox_live.plain ORDER BY id;")).isEqualTo(PLAIN_SEEDED);
            assertThat(client.applyEdits(PLAIN, edit, true))
                    .as("pressing Apply again works: the dead connection was dropped, not kept")
                    .isEqualTo(new ApplyOutcome(ApplyOutcome.State.APPLIED, ""));
        }
    }

    /**
     * Why the preview says "of this table" and "rows that a trigger or a
     * rule changes elsewhere are not counted". Measured in the review: a
     * {@code DO ALSO} rule rewrote three rows of another table under an
     * APPLIED. The count Apply judges is the statement's own.
     */
    @Test
    @DisplayName("live: the count Apply judges is this table's: a rule that rewrites another table's rows rides along under APPLIED")
    void theCountIsOfThisTablesRows() {
        try (DbClient client = client()) {
            assertThat(client.open()).isNull();
            run(client, "CREATE TABLE nmox_live.audit (id int primary key, note text);"
                    + " INSERT INTO nmox_live.audit VALUES (1, 'a'), (2, 'b'), (3, 'c');"
                    + " CREATE RULE also AS ON UPDATE TO nmox_live.plain DO ALSO UPDATE nmox_live.audit SET note = 'ruled';");

            ApplyOutcome outcome = client.applyEdits(PLAIN, List.of(
                    "UPDATE \"nmox_live\".\"plain\" SET \"body\" = 'EDITED' WHERE \"id\" = 1;"), true);

            System.out.println("[live] " + outcome);
            assertThat(outcome).isEqualTo(new ApplyOutcome(ApplyOutcome.State.APPLIED, ""));
            assertThat(rows(client, "SELECT note FROM nmox_live.audit ORDER BY id;"))
                    .containsExactly(List.of("ruled"), List.of("ruled"), List.of("ruled"));
        }
    }

    /**
     * Found by running what ledger 145 said had not been run. Before
     * 3.13.4 the gate looked the statement's table name up in its own
     * list and took the first of that name. With {@code acct} in two
     * schemas the grid showed the row of the one the search path reaches
     * and Apply rewrote the row of the other; with a temporary
     * {@code acct} over a real one, the grid showed the temporary row and
     * Apply rewrote the real table. Both measured on PostgreSQL 16.
     */
    @Test
    @DisplayName("live: an edit reaches the table its rows came from, with the name in two schemas and under a temporary table")
    void anEditReachesTheTableItsRowsCameFrom() {
        try (DbClient client = client()) {
            assertThat(client.open()).isNull();
            run(client, "DROP SCHEMA IF EXISTS nmox_live_b CASCADE; CREATE SCHEMA nmox_live_b;"
                    + " CREATE TABLE nmox_live.acct (id int primary key, body text);"
                    + " INSERT INTO nmox_live.acct VALUES (1, 'first schema');"
                    + " CREATE TABLE nmox_live_b.acct (id int primary key, body text);"
                    + " INSERT INTO nmox_live_b.acct VALUES (1, 'second schema');"
                    + " SET search_path = nmox_live_b, nmox_live;");

            QueryResult grid = client.runConsole("SELECT * FROM acct;", 10).get(0);
            assertThat(grid.rows()).as("the search path reaches the second schema first")
                    .containsExactly(List.of("1", "second schema"));
            assertThat(grid.origin()).as("and the driver says so for this very result")
                    .isEqualTo(new TableOrigin("", "nmox_live_b", "acct"));

            assertThat(editFirstRow(client, "SELECT * FROM acct;", 1, "EDITED")).containsExactly(
                    "UPDATE \"nmox_live_b\".\"acct\" SET \"body\" = 'EDITED' WHERE \"id\" = 1;");
            assertThat(rows(client, "SELECT body FROM nmox_live_b.acct;")).containsExactly(List.of("EDITED"));
            assertThat(rows(client, "SELECT body FROM nmox_live.acct;"))
                    .as("the table of the same name that the grid did not show is untouched")
                    .containsExactly(List.of("first schema"));

            run(client, "CREATE TEMPORARY TABLE acct (id int primary key, body text);"
                    + " INSERT INTO acct VALUES (1, 'temporary row');");
            assertThat(rows(client, "SELECT * FROM acct;")).containsExactly(List.of("1", "temporary row"));

            List<String> statements = editFirstRow(client, "SELECT * FROM acct;", 1, "C:\\tmp");
            assertThat(statements).hasSize(1);
            assertThat(statements.get(0)).as("the temporary table's own schema is named")
                    .startsWith("UPDATE \"pg_temp_").endsWith(".\"acct\" SET \"body\" = E'C:\\\\tmp' WHERE \"id\" = 1;");
            assertThat(rows(client, "SELECT body FROM acct;")).containsExactly(List.of("C:\\tmp"));
            assertThat(rows(client, "SELECT body FROM nmox_live_b.acct;")).containsExactly(List.of("EDITED"));
            assertThat(rows(client, "SELECT body FROM nmox_live.acct;")).containsExactly(List.of("first schema"));

            run(client, "DROP TABLE pg_temp.acct; DROP SCHEMA nmox_live_b CASCADE;");
        }
    }

    @Test
    @DisplayName("live: a foreign table has no key and says so; a result of expressions names no table")
    void whatStaysReadOnly() {
        try (DbClient client = client()) {
            assertThat(client.open()).isNull();
            List<TableInfo> listed = client.listTables();

            QueryResult outside = client.runConsole("SELECT * FROM nmox_live.outside;", 10).get(0);
            assertThat(outside.error()).isNull();
            assertThat(outside.origin()).isEqualTo(new TableOrigin("", "nmox_live", "outside"));
            assertThat(EditGate.decide(DbEngine.POSTGRES, DbEngine.Kind.SQL, outside, listed, client::columns)
                    .reason()).isEqualTo("Read-only — no primary key on outside");

            assertThat(client.runConsole("SELECT 1 AS one, now() AS at;", 10).get(0).origin()).isNull();
            QueryResult renamed = client.runConsole("SELECT id + 1 AS id, body FROM nmox_live.plain;", 10).get(0);
            assertThat(EditGate.decide(DbEngine.POSTGRES, DbEngine.Kind.SQL, renamed, listed, client::columns)
                    .reason()).as("the column labelled id is not the key")
                    .isEqualTo("Read-only — the id shown here is not the id column of the table");

            // the server's own label for a function call is the function's name
            run(client, "CREATE TABLE nmox_live.sized (id int primary key, length int, body text);"
                    + " INSERT INTO nmox_live.sized VALUES (1, 99, 'four');");
            QueryResult labelled = client.runConsole("SELECT id, length(body), body FROM nmox_live.sized;", 10).get(0);
            assertThat(labelled.columnNames()).containsExactly("id", "length", "body");
            assertThat(labelled.rows()).containsExactly(List.of("1", "4", "four"));
            assertThat(labelled.origin()).isEqualTo(new TableOrigin("", "nmox_live", "sized", List.of(1)));
            assertThat(EditGate.decide(DbEngine.POSTGRES, DbEngine.Kind.SQL, labelled, listed, client::columns)
                    .reason()).as("the 4 in the grid is not the table's 99")
                    .isEqualTo("Read-only — the length shown here is not the length column of the table");
            QueryResult own = client.runConsole("SELECT id, length, body FROM nmox_live.sized;", 10).get(0);
            assertThat(EditGate.decide(DbEngine.POSTGRES, DbEngine.Kind.SQL, own, listed, client::columns)
                    .editable()).isTrue();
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
            run(client, "CREATE TABLE nmox_live.a_b (id int primary key, body text);"
                    + " CREATE TABLE nmox_live.\"aXb\" (id text, other int);"
                    + " CREATE TABLE nmox_live.\"a%b\" (pct int primary key);");

            assertThat(client.columns(new TableInfo("", "nmox_live", "a_b", "TABLE")))
                    .extracting(ColumnInfo::name, ColumnInfo::typeName, ColumnInfo::primaryKey).containsExactly(
                            org.assertj.core.groups.Tuple.tuple("id", "int4", true),
                            org.assertj.core.groups.Tuple.tuple("body", "text", false));
            assertThat(client.columns(new TableInfo("", "nmox_live", "a%b", "TABLE")))
                    .extracting(ColumnInfo::name).containsExactly("pct");
            assertThat(client.columns(new TableInfo("", "nmox_live", "aXb", "TABLE")))
                    .extracting(ColumnInfo::name).containsExactly("id", "other");
        }
    }

    /**
     * A connection the Services window owns reaches the server through
     * {@link ServicesBackend}, which 3.13.3 left unexercised against a
     * PostgreSQL. This is that path without the window: the platform's
     * own Database Explorer API, connecting with the bundled driver.
     */
    @Test
    @DisplayName("live: a Services connection lists the same kinds, opens each, and edits the table its rows came from")
    void aServicesConnectionBehavesTheSame() throws Exception {
        org.netbeans.api.db.explorer.JDBCDriver driver = org.netbeans.api.db.explorer.JDBCDriver.create(
                "nmox-live-pg", "PostgreSQL (live test)", "org.postgresql.Driver",
                new java.net.URL[]{org.postgresql.Driver.class.getProtectionDomain().getCodeSource().getLocation()});
        org.netbeans.api.db.explorer.DatabaseConnection dbconn = org.netbeans.api.db.explorer.DatabaseConnection
                .create(driver, "jdbc:postgresql://" + host() + ":" + port() + "/postgres",
                        "postgres", "nmox_live", new String(password()), false);
        org.netbeans.api.db.explorer.ConnectionManager.getDefault().addConnection(dbconn);
        try {
            ServicesBackend backend = new ServicesBackend(dbconn);
            assertThat(backend.spec().engine()).isEqualTo(DbEngine.POSTGRES);
            assertThat(backend.open()).as("the platform connects it").isNull();
            String pid = backend.runConsole("SELECT pg_backend_pid();", 10).get(0).rows().get(0).get(0);

            // a Services connection lists its own schema; the name is not a pattern
            assertThat(backend.runConsole("DROP SCHEMA IF EXISTS \"nmoxXlive\" CASCADE;"
                    + " CREATE SCHEMA \"nmoxXlive\"; CREATE TABLE \"nmoxXlive\".stranger (id int);", 10))
                    .allSatisfy(r -> assertThat(r.error()).isNull());
            List<TableInfo> ours = backend.listContainers();
            assertThat(ours).extracting(TableInfo::schema).containsOnly("nmox_live");
            assertThat(ours).extracting(TableInfo::name, TableInfo::type).containsExactly(
                    org.assertj.core.groups.Tuple.tuple("events_2026", "TABLE"),
                    org.assertj.core.groups.Tuple.tuple("plain", "TABLE"),
                    org.assertj.core.groups.Tuple.tuple("events", "PARTITIONED TABLE"),
                    org.assertj.core.groups.Tuple.tuple("outside", "FOREIGN TABLE"),
                    org.assertj.core.groups.Tuple.tuple("plain_view", "VIEW"),
                    org.assertj.core.groups.Tuple.tuple("plain_totals", "MATERIALIZED VIEW"));
            for (TableInfo t : ours) {
                assertThat(backend.columns(t)).as("%s opens: its columns are read", t.name()).isNotEmpty();
            }

            QueryResult grid = backend.runConsole("SELECT * FROM nmox_live.plain ORDER BY id;", 10).get(0);
            assertThat(grid.origin()).isEqualTo(new TableOrigin("", "nmox_live", "plain"));
            EditGate.Decision decision = EditGate.decide(backend.spec().engine(), backend.kind(), grid,
                    backend.listContainers(), backend::columns, backend::backslashEscapes);
            assertThat(decision.reason()).isNull();
            decision.session().edit(0, 1, "C:\\services");
            List<String> statements = decision.session().statements(DbEngine.POSTGRES);
            assertThat(statements).containsExactly(
                    "UPDATE \"nmox_live\".\"plain\" SET \"body\" = E'C:\\\\services' WHERE \"id\" = 1;");
            // 3.14: Apply's transaction on the connection the whole IDE shares. Ran green on
            // 2026-12-23 against PostgreSQL 16: the platform hands this connection over in
            // autocommit. Were it ever to hand one over with autocommit off, the first
            // assertion fails, and that is the finding.
            //
            // The same day this test failed ONCE in about sixteen runs, further down: the
            // second Apply found the connection in autocommit and inside a transaction. Who
            // ran a statement on it from another thread was not found (sixty repetitions in
            // one JVM did not show it again); what such a statement does was measured, and
            // is why Apply no longer turns pgJDBC's autocommit off (JdbcApply.Tx.POSTGRES,
            // aStatementFromElsewhereIsNotLeftATransactionOfItsOwn). Each Apply here now
            // says what the driver and the server see if it happens again.
            assertThat(dbconn.getJDBCConnection().getAutoCommit()).as("the explorer's connection is in autocommit").isTrue();
            assertThat(decision.session().applyTo(backend, statements))
                    .as(() -> sessionAsSeen(dbconn.getJDBCConnection(), pid))
                    .isEqualTo(new ApplyOutcome(ApplyOutcome.State.APPLIED, ""));
            assertThat(JdbcCore.driverTransactionOpen(dbconn.getJDBCConnection()))
                    .as(() -> "after the first Apply: " + sessionAsSeen(dbconn.getJDBCConnection(), pid))
                    .isEqualTo(Answer.NO);
            assertThat(backend.runConsole("SELECT id, body FROM nmox_live.plain ORDER BY id;", 10).get(0).rows())
                    .containsExactly(List.of("1", "C:\\services"), List.of("2", "two"));
            assertThat(dbconn.getJDBCConnection().getAutoCommit()).as("and is handed back in autocommit").isTrue();

            assertThat(backend.runConsole("CREATE TABLE nmox_live.loose (id int, body text);"
                    + " INSERT INTO nmox_live.loose VALUES (1, 'a'), (1, 'b');", 10))
                    .allSatisfy(r -> assertThat(r.error()).isNull());
            ApplyOutcome twoRows = backend.applyEdits(new TableInfo("", "nmox_live", "loose", "TABLE"),
                    List.of("UPDATE \"nmox_live\".\"loose\" SET \"body\" = 'EDITED' WHERE \"id\" = 1;"), true);
            assertThat(twoRows).as(() -> sessionAsSeen(dbconn.getJDBCConnection(), pid))
                    .isEqualTo(ApplyOutcome.nothingChanged("Statement 1 of 1 would have changed 2 rows."
                            + " An edit may change exactly one. " + ROLLED_BACK));
            assertThat(backend.runConsole("SELECT body FROM nmox_live.loose ORDER BY body;", 10).get(0).rows())
                    .containsExactly(List.of("a"), List.of("b"));
            assertThat(dbconn.getJDBCConnection().getAutoCommit()).isTrue();

            // a typed BEGIN on the shared connection is someone's work: nothing is run in it
            assertThat(backend.runConsole("BEGIN;", 10).get(0).error()).isNull();
            assertThat(backend.applyEdits(new TableInfo("", "nmox_live", "plain", "TABLE"), statements, true).message())
                    .startsWith("This session is already inside a transaction.");
            assertThat(backend.runConsole("ROLLBACK;", 10).get(0).error()).isNull();

            // an Apply this backend cannot vouch for SAYS so, with the remedy that works here,
            // and the IDE's connection is neither closed nor left out of autocommit
            ApplyOutcome answeredWithRows = backend.applyEdits(new TableInfo("", "nmox_live", "plain", "TABLE"),
                    List.of("UPDATE \"nmox_live\".\"plain\" SET \"body\" = 'x' WHERE \"id\" = 2 RETURNING \"id\";"), true);
            System.out.println("[live] " + answeredWithRows);
            assertThat(answeredWithRows.state()).isEqualTo(ApplyOutcome.State.CANNOT_TELL);
            assertThat(answeredWithRows.message()).startsWith("Statement 1 of 1 did not run as one UPDATE")
                    .endsWith(" This connection may have been left inside a transaction, or with autocommit off."
                            + " Disconnect it and connect it again in the Services window before using it.");
            assertThat(backend.isOpen()).isTrue();
            assertThat(dbconn.getJDBCConnection().getAutoCommit()).isTrue();
            assertThat(backend.runConsole("SELECT id, body FROM nmox_live.plain ORDER BY id;", 10).get(0).rows())
                    .as("and here the rollback did undo it").containsExactly(List.of("1", "C:\\services"), List.of("2", "two"));

            QueryResult totals = backend.runConsole("SELECT * FROM nmox_live.plain_totals;", 10).get(0);
            assertThat(EditGate.decide(backend.spec().engine(), backend.kind(), totals,
                    backend.listContainers(), backend::columns, backend::backslashEscapes).reason())
                    .isEqualTo("Read-only — plain_totals is a view");
            assertThat(backend.runConsole("DROP SCHEMA \"nmoxXlive\" CASCADE;", 10).get(0).error()).isNull();
        } finally {
            org.netbeans.api.db.explorer.ConnectionManager.getDefault().disconnect(dbconn);
            org.netbeans.api.db.explorer.ConnectionManager.getDefault().removeConnection(dbconn);
        }
    }
}
