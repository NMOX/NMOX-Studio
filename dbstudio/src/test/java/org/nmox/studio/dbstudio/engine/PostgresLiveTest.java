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
 * -Dnmox.live.passwordFile=…} (see {@link LivePassword}). It signs in as {@code postgres}, and works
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
        return LivePassword.of("nmox.pg.live").toCharArray();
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
                if (setting.equals("off") && !quotesCanBeRead(client)) {
                    continue;
                }
                run(client, "SET standard_conforming_strings = " + setting + ";");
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

    /**
     * Whether this server still has the setting that makes a backslash
     * escape a quote. PostgreSQL 19 took it away, and with it the whole
     * hazard the tests of it are about; what it says instead is held here,
     * so a server that refused for another reason is not passed over.
     */
    private static boolean quotesCanBeRead(DbClient client) {
        String refused = client.runConsole("SET standard_conforming_strings = off;", 10).get(0).error();
        if (refused != null) {
            assertThat(refused).contains("non-standard string literals are not supported");
            assertThat(rows(client, "SHOW server_version_num;").get(0).get(0)).satisfies(v -> assertThat(Integer.parseInt(v)).isGreaterThanOrEqualTo(190000));
        }
        return refused == null;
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
                    .startsWith("Statement 1 of 1 changed no row, the server reported.").endsWith(ROLLED_BACK);
            assertThat(rows(other, "SELECT id, body FROM nmox_live.plain ORDER BY id;")).isEqualTo(plainSeeded);

            // 3.13.3's statement, as it was written before that release's fix
            if (quotesCanBeRead(client)) {
                ApplyOutcome brokeOut = client.applyEdits(new TableInfo("", "nmox_live", "plain", "TABLE"), List.of(
                        "UPDATE \"nmox_live\".\"plain\" SET \"body\" = 'x\\''; DELETE FROM nmox_live.plain WHERE id = 2; --'"
                        + " WHERE \"id\" = 1;"), true);
                System.out.println("[live] " + brokeOut);
                assertThat(brokeOut).as("since the 3.14 review it is not even sent: this session reads it as two")
                        .isEqualTo(ApplyOutcome.nothingChanged(NOT_ONE_UPDATE));
                assertThat(rows(other, "SELECT id, body FROM nmox_live.plain ORDER BY id;"))
                        .as("neither the UPDATE that lost its WHERE nor the DELETE is kept").isEqualTo(plainSeeded);
            }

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
            + " state it was left in. The next query opens a new one, without anything that was SET in the old session. Changes that were not committed there are undone.";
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
            if (quotesCanBeRead(client)) {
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
            }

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
            if (!quotesCanBeRead(other)) {
                return; // no session of this server can be brought to read the text as three statements
            }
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
        // The verdict is the SERVER's, read from a second connection: what pg_stat_activity
        // says of this backend once the other thread is between statements. (Until the second
        // review it was the product's own reading of the driver, on the connection under test.)
        try (Connection c = raw(); Connection witness = raw();
             java.sql.PreparedStatement seen = witness.prepareStatement(
                     "SELECT state, xact_start IS NOT NULL FROM pg_stat_activity WHERE pid = ?")) {
            try (Statement st = c.createStatement(); java.sql.ResultSet rs = st.executeQuery("SELECT pg_backend_pid()")) {
                assertThat(rs.next()).isTrue();
                seen.setInt(1, rs.getInt(1));
            }
            java.util.concurrent.Semaphore betweenStatements = new java.util.concurrent.Semaphore(1, true);
            java.util.concurrent.atomic.AtomicBoolean stop = new java.util.concurrent.atomic.AtomicBoolean();
            java.util.concurrent.atomic.AtomicInteger arrived = new java.util.concurrent.atomic.AtomicInteger();
            java.util.concurrent.atomic.AtomicReference<Throwable> failed =
                    new java.util.concurrent.atomic.AtomicReference<>();
            Thread elsewhere = new Thread(() -> {
                while (!stop.get()) {
                    betweenStatements.acquireUninterruptibly();
                    try (Statement st = c.createStatement()) {
                        st.execute("SELECT 1");
                        arrived.incrementAndGet();
                    } catch (SQLException | RuntimeException e) {
                        failed.compareAndSet(null, e);
                        return;
                    } finally {
                        betweenStatements.release();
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
                    betweenStatements.acquireUninterruptibly();
                    try (java.sql.ResultSet rs = seen.executeQuery()) {
                        assertThat(rs.next()).as("the backend is there").isTrue();
                        if (!"idle".equals(rs.getString(1)) || rs.getBoolean(2)) {
                            leftInATransaction++;
                            System.out.println("[live] round " + round + ": the server says " + rs.getString(1));
                            try (Statement st = c.createStatement()) {
                                st.execute("COMMIT"); // what a user would have had to type, had they known
                            }
                        }
                    } finally {
                        betweenStatements.release();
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
            assertThat(leftInATransaction)
                    .as("rounds after which the server, asked from another connection, had this one in a transaction")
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
    @DisplayName("live: a deferred constraint the edit breaks is checked before the commit: the sentence says so in the server's words, nothing is changed, and the connection is as good as it was")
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
            assertThat(outcome.message()).startsWith("The database refused the change when it checked what it checks"
                    + " last, before the commit (").contains("late_code_key").endsWith("). " + ROLLED_BACK);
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
                            + " run. Nothing was changed.").andSessionEnded(DROPPED.strip()));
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
    @DisplayName("live: a Services connection lists the same kinds, opens each and runs what is typed; its grids are read-only with the one sentence, and Apply runs nothing on it")
    void aServicesConnectionReadsTheSameAndEditsNothing() throws Exception {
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
            // The grid is read-only, for the one reason that it is on this connection: the same
            // grid asked of a source that owns its connection is armed. Until the second review
            // of ledger 146 Apply ran here, inside a transaction anybody else in the IDE could
            // end, join or abort (aSharedConnectionIsNeverAppliedOn has the three measured ways).
            EditGate.Decision decision = EditGate.decide(backend.spec().engine(), backend.kind(), grid,
                    backend.listContainers(), EditGate.Source.of(backend));
            assertThat(decision.editable()).isFalse();
            assertThat(decision.reason()).isEqualTo(SHARED);
            assertThat(EditGate.decide(backend.spec().engine(), backend.kind(), grid,
                    backend.listContainers(), backend::columns, () -> true).editable())
                    .as("nothing else about this grid is in the way").isTrue();
            List<String> statements = List.of(
                    "UPDATE \"nmox_live\".\"plain\" SET \"body\" = E'C:\\\\services' WHERE \"id\" = 1;");
            assertThat(backend.applyEdits(PLAIN, statements, List.of(), true, () -> false, backend.session()))
                    .as("and the backend itself runs nothing, whoever asks")
                    .isEqualTo(ApplyOutcome.nothingChanged(SHARED));
            try (DbClient second = client()) {
                assertThat(rows(second, "SELECT id, body FROM nmox_live.plain ORDER BY id;"))
                        .as("seen from a second connection").isEqualTo(PLAIN_SEEDED);
                assertThat(rows(second, "SELECT state FROM pg_stat_activity WHERE pid = " + Integer.parseInt(pid) + ";"))
                        .as(() -> sessionAsSeen(dbconn.getJDBCConnection(), pid))
                        .containsExactly(List.of("idle"));
            }
            assertThat(dbconn.getJDBCConnection().getAutoCommit()).as("the explorer's connection is as it was").isTrue();

            // a transaction the person typed in the console of this connection is theirs still
            assertThat(backend.runConsole("BEGIN; UPDATE nmox_live.plain SET body = 'typed' WHERE id = 2;", 10))
                    .allSatisfy(r -> assertThat(r.error()).isNull());
            assertThat(backend.applyEdits(PLAIN, statements, List.of(), true, () -> false, backend.session())).isEqualTo(ApplyOutcome.nothingChanged(SHARED));
            assertThat(backend.runConsole("SELECT body FROM nmox_live.plain WHERE id = 2;", 10).get(0).rows())
                    .as("neither committed nor rolled back by the refusal").containsExactly(List.of("typed"));
            assertThat(backend.runConsole("ROLLBACK;", 10).get(0).error()).isNull();
            assertThat(backend.isOpen()).isTrue();

            // RUN still writes through this connection, as the SQL editor does
            assertThat(backend.runConsole("UPDATE nmox_live.plain SET body = 'by RUN' WHERE id = 2;", 10).get(0).error())
                    .isNull();
            try (DbClient second = client()) {
                assertThat(rows(second, "SELECT id, body FROM nmox_live.plain ORDER BY id;"))
                        .containsExactly(List.of("1", "one"), List.of("2", "by RUN"));
            }

            QueryResult totals = backend.runConsole("SELECT * FROM nmox_live.plain_totals;", 10).get(0);
            assertThat(EditGate.decide(backend.spec().engine(), backend.kind(), totals,
                    backend.listContainers(), EditGate.Source.of(backend)).reason())
                    .as("a grid nobody could edit keeps its own reason").isEqualTo("Read-only — plain_totals is a view");
            assertThat(backend.runConsole("DROP SCHEMA \"nmoxXlive\" CASCADE;", 10).get(0).error()).isNull();
        } finally {
            org.netbeans.api.db.explorer.ConnectionManager.getDefault().disconnect(dbconn);
            org.netbeans.api.db.explorer.ConnectionManager.getDefault().removeConnection(dbconn);
        }
    }

    // ---- the second review of ledger 146 (2026-12-23) -----------------

    private static final String SHARED = EditGateTest.SHARED;
    private static final String STANDING_UNKNOWN = "DB Studio could not tell whether this session is inside a"
            + " transaction or has autocommit off, and Apply will not commit or roll back work it may not have"
            + " started. Nothing was run.";
    private static final List<String> EDIT_ROW_1 = List.of(
            "UPDATE \"nmox_live\".\"plain\" SET \"body\" = 'EDITED' WHERE \"id\" = 1;");

    private static void exec(Connection c, String... statements) throws SQLException {
        try (Statement st = c.createStatement()) {
            for (String sql : statements) {
                st.execute(sql);
            }
        }
    }

    private interface SqlWork {
        void on(Connection c) throws SQLException;
    }

    /** {@link JdbcApply.Probe#POSTGRES}, with something done on the connection the n-th time one question is asked. */
    private static JdbcApply.Probe postgresWith(String question, int nth, SqlWork work) {
        int[] asked = {0};
        return (JdbcApply.Probe) java.lang.reflect.Proxy.newProxyInstance(PostgresLiveTest.class.getClassLoader(),
                new Class<?>[]{JdbcApply.Probe.class}, (proxy, method, args) -> {
                    if (method.getName().equals(question) && ++asked[0] == nth) {
                        work.on((Connection) args[0]);
                    }
                    return JdbcApplyTest.invoke(JdbcApply.Probe.POSTGRES, method, args);
                });
    }

    /**
     * The three ways the second review broke the promise through a real
     * {@code ServicesBackend}, as they are now: while statements from
     * elsewhere in the IDE fail (SvcWait: 147 of 150 Applies said
     * "Applied" with nothing changed), write (Svc2: 1185 of 1704 writes
     * that had answered "1 row" were rolled back with Apply's refusal)
     * and begin and end transactions (Svc3: "Nothing was changed" with
     * rows committed 249 times of 1500, "Applied" with rows missing 104
     * times) on the one connection, Apply runs nothing on it. So nothing
     * of anybody's is aborted, rolled back or committed by it; every
     * count is taken from a second connection.
     */
    @Test
    @org.junit.jupiter.api.Timeout(180)
    @DisplayName("live: on the connection the IDE shares, while statements from elsewhere fail, write and end transactions, Apply runs nothing and says why; what elsewhere wrote is all kept and the edited table is as it was")
    void aSharedConnectionIsNeverAppliedOn() throws Exception {
        org.netbeans.api.db.explorer.JDBCDriver driver = org.netbeans.api.db.explorer.JDBCDriver.create(
                "nmox-live-pg-shared", "PostgreSQL (live test, shared)", "org.postgresql.Driver",
                new java.net.URL[]{org.postgresql.Driver.class.getProtectionDomain().getCodeSource().getLocation()});
        org.netbeans.api.db.explorer.DatabaseConnection dbconn = org.netbeans.api.db.explorer.DatabaseConnection
                .create(driver, "jdbc:postgresql://" + host() + ":" + port() + "/postgres",
                        "postgres", "nmox_live", new String(password()), false);
        org.netbeans.api.db.explorer.ConnectionManager.getDefault().addConnection(dbconn);
        try (Connection witness = raw()) {
            ServicesBackend backend = new ServicesBackend(dbconn);
            assertThat(backend.open()).isNull();
            exec(witness, "CREATE TABLE nmox_live.elsewhere (id int primary key, n int)",
                    "INSERT INTO nmox_live.elsewhere VALUES (1, 0)");
            Connection shared = dbconn.getJDBCConnection();
            int rounds = 100;
            for (String shape : List.of("fails", "writes", "ends transactions")) {
                java.util.concurrent.atomic.AtomicBoolean stop = new java.util.concurrent.atomic.AtomicBoolean();
                java.util.concurrent.atomic.AtomicInteger answered = new java.util.concurrent.atomic.AtomicInteger();
                java.util.concurrent.atomic.AtomicReference<Throwable> failed =
                        new java.util.concurrent.atomic.AtomicReference<>();
                Thread elsewhere = new Thread(() -> {
                    String write = "UPDATE nmox_live.elsewhere SET n = n + 1 WHERE id = 1";
                    while (!stop.get()) {
                        try (Statement st = shared.createStatement()) {
                            if (shape.equals("fails")) {
                                try {
                                    st.execute("SELECT 1/0");
                                } catch (SQLException expected) {
                                    answered.incrementAndGet();
                                }
                            } else if (shape.equals("writes")) {
                                answered.addAndGet(st.executeUpdate(write));
                            } else {
                                st.execute("BEGIN");
                                int wrote = st.executeUpdate(write);
                                st.execute("COMMIT");
                                answered.addAndGet(wrote);
                            }
                        } catch (SQLException | RuntimeException e) {
                            failed.compareAndSet(null, e);
                            return;
                        }
                    }
                }, "elsewhere in the IDE: " + shape);
                elsewhere.start();
                int refused = 0;
                try {
                    for (int round = 0; round < rounds; round++) {
                        int before = answered.get();
                        long deadline = System.nanoTime() + java.util.concurrent.TimeUnit.SECONDS.toNanos(20);
                        while (answered.get() == before && failed.get() == null) {
                            assertThat(System.nanoTime()).as("elsewhere goes on (%s)", shape).isLessThan(deadline);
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
                assertThat(failed.get()).as("%s: nothing of elsewhere's was broken into", shape).isNull();
                assertThat(refused).as("%s: every Apply was refused with the sentence", shape).isEqualTo(rounds);
                try (Statement st = witness.createStatement()) {
                    try (java.sql.ResultSet rs = st.executeQuery("SELECT id, body FROM nmox_live.plain ORDER BY id")) {
                        assertThat(rs.next()).isTrue();
                        assertThat(rs.getString(2)).as("%s: the edited table, from a second connection", shape)
                                .isEqualTo("one");
                    }
                    try (java.sql.ResultSet rs = st.executeQuery("SELECT n FROM nmox_live.elsewhere WHERE id = 1")) {
                        assertThat(rs.next()).isTrue();
                        if (shape.equals("fails")) {
                            assertThat(answered.get()).isGreaterThanOrEqualTo(rounds);
                        } else {
                            assertThat(rs.getInt(1)).as("%s: every write that answered '1 row' is there", shape)
                                    .isEqualTo(answered.get());
                        }
                        System.out.println("[live] shared connection, elsewhere " + shape + ": " + refused + " of "
                                + rounds + " Applies refused, " + answered.get() + " statements from elsewhere, n="
                                + rs.getInt(1));
                    }
                    exec(witness, "UPDATE nmox_live.elsewhere SET n = 0 WHERE id = 1");
                }
            }
            QueryResult grid = backend.runConsole("SELECT * FROM nmox_live.plain ORDER BY id;", 10).get(0);
            assertThat(EditGate.decide(backend.spec().engine(), backend.kind(), grid, backend.listContainers(),
                    EditGate.Source.of(backend)).reason()).isEqualTo(SHARED);
        } finally {
            org.netbeans.api.db.explorer.ConnectionManager.getDefault().disconnect(dbconn);
            org.netbeans.api.db.explorer.ConnectionManager.getDefault().removeConnection(dbconn);
        }
    }

    /**
     * The mechanism of the review's first finding, on a connection of DB
     * Studio's own. Measured on 2026-12-23 (PostgreSQL 16, pgJDBC
     * 42.7.15): a {@code COMMIT} sent into a transaction a failed
     * statement had aborted came back as a success with the row
     * unchanged, and the driver keeps no command tag to read. So the
     * state is asked before the commit, and a failed transaction is
     * rolled back and reported as what it is.
     */
    @Test
    @DisplayName("live: a transaction that a failed statement aborted is rolled back and reported as nothing changed; COMMIT is not sent to be answered ROLLBACK")
    void aTransactionAStatementAbortedIsNotCommitted() throws SQLException {
        try (Connection c = raw(); DbClient other = client()) {
            JdbcApply.Probe aborting = postgresWith("transactionOpen", 2, connection -> {
                // after the statement ran, before the commit: something fails in Apply's transaction
                assertThat(org.assertj.core.api.Assertions.catchThrowable(() -> exec(connection, "SELECT 1/0")))
                        .isInstanceOf(SQLException.class);
                assertThat(JdbcCore.driverTransactionFailed(connection)).isEqualTo(Answer.YES);
                assertThat(JdbcCore.driverTransactionOpen(connection)).as("aborted is still inside").isEqualTo(Answer.YES);
            });

            JdbcApply.Ran ran = JdbcApply.run(c, JdbcApply.Tx.POSTGRES, aborting, PLAIN, EDIT_ROW_1, true,
                    new JdbcCore.CancelHook());

            System.out.println("[live] " + ran);
            assertThat(ran.outcome()).isEqualTo(ApplyOutcome.nothingChanged(
                    "A statement that failed aborted the transaction Apply began, and the database would have"
                    + " answered a commit by rolling it back. " + ROLLED_BACK));
            assertThat(ran.connectionSuspect()).isFalse();
            assertThat(rows(other, "SELECT id, body FROM nmox_live.plain ORDER BY id;")).isEqualTo(PLAIN_SEEDED);
            assertThat(JdbcCore.driverTransactionOpen(c)).isEqualTo(Answer.NO);
            assertThat(JdbcCore.driverTransactionFailed(c)).isEqualTo(Answer.NO);
            assertThat(JdbcApply.run(c, DbEngine.POSTGRES, PLAIN, EDIT_ROW_1, true, new JdbcCore.CancelHook())
                    .outcome().applied()).as("and the connection is good for the next Apply").isTrue();
        }
    }

    @Test
    @DisplayName("live: a COMMIT the server answers with 'there is no transaction in progress' (25P01) is never Applied")
    void aCommitAnsweredWithNoTransactionIsNotApplied() throws SQLException {
        try (Connection c = raw(); DbClient other = client()) {
            // after the last question Apply asks, before its COMMIT: somebody else commits
            JdbcApply.Probe committing = postgresWith("transactionFailed", 2, connection -> exec(connection, "COMMIT"));

            JdbcApply.Ran ran = JdbcApply.run(c, JdbcApply.Tx.POSTGRES, committing, PLAIN, EDIT_ROW_1, true,
                    new JdbcCore.CancelHook());

            System.out.println("[live] " + ran);
            assertThat(ran.outcome()).isEqualTo(new ApplyOutcome(ApplyOutcome.State.CANNOT_TELL,
                    "The transaction Apply began was ended before Apply ended it: by a statement that commits,"
                    + " or by something else using this connection. " + CANNOT_TELL));
            assertThat(ran.connectionSuspect()).isTrue();
            assertThat(rows(other, "SELECT id, body FROM nmox_live.plain ORDER BY id;"))
                    .as("that commit kept the row, and Apply does not claim it")
                    .containsExactly(List.of("1", "EDITED"), List.of("2", "two"));

            exec(c, "BEGIN");
            assertThat(JdbcApply.Tx.POSTGRES.rollback(c)).as("a rollback of a real transaction").isTrue();
            assertThat(JdbcApply.Tx.POSTGRES.rollback(c)).as("and of none: the server's warning is read").isFalse();
            assertThat(JdbcApply.Tx.POSTGRES.commit(c)).isFalse();
        }
    }

    @Test
    @DisplayName("live: UNKNOWN is not NO: through a driver that reports no transaction state, a typed transaction is neither joined nor committed, and nothing is run")
    void aDriverThatReportsNoStateIsNotEdited() throws SQLException {
        try (Connection c = raw(); DbClient other = client()) {
            Connection silent = JdbcApplyTest.faulty(c, new JdbcApplyTest.Fault() {
            });
            assertThat(JdbcCore.driverTransactionOpen(silent)).isEqualTo(Answer.UNKNOWN);
            exec(c, "BEGIN", "UPDATE nmox_live.plain SET body = 'typed, not committed' WHERE id = 2");

            JdbcApply.Ran ran = JdbcApply.run(silent, DbEngine.POSTGRES, PLAIN, EDIT_ROW_1, true,
                    new JdbcCore.CancelHook());

            assertThat(ran.outcome()).isEqualTo(ApplyOutcome.nothingChanged(STANDING_UNKNOWN));
            assertThat(ran.connectionSuspect()).isFalse();
            assertThat(rows(other, "SELECT id, body FROM nmox_live.plain ORDER BY id;"))
                    .as("the person's transaction was not committed for them").isEqualTo(PLAIN_SEEDED);
            assertThat(JdbcCore.driverTransactionOpen(c)).as("and is still theirs to end").isEqualTo(Answer.YES);
            exec(c, "ROLLBACK");
            assertThat(rows(other, "SELECT id, body FROM nmox_live.plain ORDER BY id;"))
                    .as("their ROLLBACK does what it says").isEqualTo(PLAIN_SEEDED);
        }
    }

    @Test
    @DisplayName("live: a session whose client_encoding is not UTF8 is not edited, and the sentence names the setting, its value and the remedy")
    void aSessionThatDoesNotReadUtf8IsNotEdited() throws SQLException {
        try (Connection c = DriverManager.getConnection("jdbc:postgresql://" + host() + ":" + port()
                + "/postgres?allowEncodingChanges=true", "postgres", new String(password()));
             DbClient other = client()) {
            assertThat(SessionCharset.problem(c, false)).as("a server's own name for it is UTF8").isNull();
            exec(c, "SET client_encoding = 'unicode'");
            assertThat(SessionCharset.problem(c, false))
                    .as("and it answers UTF8 when it was asked for by its alias").isNull();
            exec(c, "SET client_encoding = 'LATIN1'");

            JdbcApply.Ran ran = JdbcApply.run(c, DbEngine.POSTGRES, PLAIN, EDIT_ROW_1, true, new JdbcCore.CancelHook());

            assertThat(ran.outcome()).isEqualTo(ApplyOutcome.nothingChanged(
                    "This session's client_encoding is LATIN1. DB Studio writes its statements as UTF-8, and a"
                    + " server reading them as anything else can read a different statement from the one shown."
                    + " Nothing was run. Run SET client_encoding = 'UTF8' in the console, then run the query again."));
            assertThat(ran.connectionSuspect()).isFalse();
            assertThat(rows(other, "SELECT id, body FROM nmox_live.plain ORDER BY id;")).isEqualTo(PLAIN_SEEDED);
            assertThat(JdbcCore.driverTransactionOpen(c)).as("Apply's transaction was ended").isEqualTo(Answer.NO);

            exec(c, "SET client_encoding = 'UTF8'");
            assertThat(JdbcApply.run(c, DbEngine.POSTGRES, PLAIN, EDIT_ROW_1, true, new JdbcCore.CancelHook())
                    .outcome().applied()).as("the remedy the sentence gives works").isTrue();
        }
    }

    /**
     * The review's Marker and Marker2: the grid shows a {@code bytea} key
     * as a byte count and a long text key cut short, and the SHOWN text
     * was written into the WHERE. With a second row planted under that
     * very text as its key, the edit of one row changed the other.
     */
    @Test
    @DisplayName("live: a key the grid shows as a byte count, or cut short, addresses no row: the grid is read-only and says so, a row beside it is edited, and the planted row is not reached")
    void aKeyTheGridDoesNotShowIsNotAnAddress() throws SQLException {
        try (Connection admin = raw(); DbClient client = client()) {
            exec(admin, "CREATE TABLE nmox_live.bin (k bytea primary key, v text)",
                    "CREATE TABLE nmox_live.longkey (k text primary key, v text)",
                    "INSERT INTO nmox_live.longkey VALUES (repeat('x', 70000), 'the row edited')");
            try (java.sql.PreparedStatement ps = admin.prepareStatement(
                    "INSERT INTO nmox_live.bin VALUES (?, 'the row edited')")) {
                ps.setBytes(1, new byte[]{1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12, 13, 14, 15, 16});
                ps.executeUpdate();
            }
            QueryResult bin = client.runConsole("SELECT k, v FROM nmox_live.bin;", 10).get(0);
            assertThat(bin.error()).as("a bytea column is read at all").isNull();
            String shownBytes = bin.rows().get(0).get(0);
            assertThat(shownBytes).isEqualTo("[16 bytes]");
            String shownText = rows(client, "SELECT k, v FROM nmox_live.longkey;").get(0).get(0);
            assertThat(shownText).endsWith("\u2026[70000 chars, truncated]");
            try (java.sql.PreparedStatement ps = admin.prepareStatement(
                    "INSERT INTO nmox_live.bin VALUES (?, 'another row')")) {
                ps.setBytes(1, shownBytes.getBytes(java.nio.charset.StandardCharsets.UTF_8));
                ps.executeUpdate();
            }
            try (java.sql.PreparedStatement ps = admin.prepareStatement(
                    "INSERT INTO nmox_live.longkey VALUES (?, 'another row')")) {
                ps.setString(1, shownText);
                ps.executeUpdate();
            }

            QueryResult binGrid = client.runConsole("SELECT k, v FROM nmox_live.bin ORDER BY v DESC;", 10).get(0);
            assertThat(binGrid.marks().at(0, 0)).isEqualTo(CellMarks.Shown.BINARY);
            EditGate.Decision binGate = EditGate.decide(DbEngine.POSTGRES, DbEngine.Kind.SQL, binGrid,
                    client.listTables(), EditGate.Source.of(client));
            assertThat(binGate.editable()).isFalse();
            assertThat(binGate.reason()).isEqualTo("Read-only \u2014 the grid does not show the key column k as the"
                    + " value the table stores (it is binary or cut short), so no row here could be addressed");

            exec(admin, "INSERT INTO nmox_live.longkey VALUES ('short', 'a row with a key that is itself')");
            QueryResult longGrid = client.runConsole(
                    "SELECT k, v FROM nmox_live.longkey ORDER BY length(k) DESC;", 10).get(0);
            assertThat(longGrid.rows()).extracting(row -> row.get(1)).containsExactly(
                    "the row edited", "another row", "a row with a key that is itself");
            EditGate.Decision longGate = EditGate.decide(DbEngine.POSTGRES, DbEngine.Kind.SQL, longGrid,
                    client.listTables(), EditGate.Source.of(client));
            assertThat(longGate.reason()).as("one row can be addressed").isNull();
            EditSession session = longGate.session();
            assertThat(session.editable(0, 1)).isFalse();
            assertThat(session.readOnlyReason(0, 1)).startsWith("This row cannot be edited here: the grid does not"
                    + " show its key column k as the value the table stores");
            assertThat(session.editable(1, 1)).as("the planted key is cut short too").isFalse();
            session.edit(0, 1, "EDITED");
            session.edit(1, 1, "EDITED");
            session.edit(2, 1, "EDITED");
            List<String> statements = session.statements(DbEngine.POSTGRES);
            assertThat(statements).containsExactly(
                    "UPDATE \"nmox_live\".\"longkey\" SET \"v\" = 'EDITED' WHERE \"k\" = 'short';");
            assertThat(session.applyTo(client, statements).applied()).isTrue();

            try (Statement st = admin.createStatement()) {
                try (java.sql.ResultSet rs = st.executeQuery("SELECT v FROM nmox_live.bin ORDER BY v")) {
                    assertThat(rs.next()).isTrue();
                    assertThat(rs.getString(1)).isEqualTo("another row");
                    assertThat(rs.next()).isTrue();
                    assertThat(rs.getString(1)).isEqualTo("the row edited");
                }
                try (java.sql.ResultSet rs = st.executeQuery(
                        "SELECT string_agg(v, ' | ' ORDER BY length(k) DESC) FROM nmox_live.longkey")) {
                    assertThat(rs.next()).isTrue();
                    assertThat(rs.getString(1)).isEqualTo("the row edited | another row | EDITED");
                }
            }
        }
    }

    /** The review's PgCase: {@code "ID"} beside {@code "id"}, {@code "Note"} beside {@code "note"}. */
    @Test
    @DisplayName("live: a table with two columns that differ only by letter case is read-only and names them; a table whose names merely have capitals is edited by exactly those names")
    void namesThatDifferOnlyByCaseAreNotGuessedAt() throws SQLException {
        try (Connection admin = raw(); DbClient client = client()) {
            exec(admin, "CREATE TABLE nmox_live.twins (\"ID\" int primary key, \"id\" int, \"Note\" text, \"note\" text)",
                    "INSERT INTO nmox_live.twins VALUES (1, 2, 'upper 1', 'lower 1'), (2, 1, 'upper 2', 'lower 2')",
                    "CREATE TABLE nmox_live.capitals (\"ID\" int primary key, \"Body\" text)",
                    "INSERT INTO nmox_live.capitals VALUES (1, 'one'), (2, 'two')");

            QueryResult grid = client.runConsole("SELECT * FROM nmox_live.twins ORDER BY \"ID\";", 10).get(0);
            assertThat(grid.columnNames()).containsExactly("ID", "id", "Note", "note");
            EditGate.Decision decision = EditGate.decide(DbEngine.POSTGRES, DbEngine.Kind.SQL, grid,
                    client.listTables(), EditGate.Source.of(client));
            assertThat(decision.editable()).isFalse();
            assertThat(decision.reason()).isEqualTo("Read-only \u2014 the columns ID and id of twins differ only by"
                    + " letter case, and an edit could be written to the wrong one");

            QueryResult capitals = client.runConsole("SELECT * FROM nmox_live.capitals ORDER BY \"ID\";", 10).get(0);
            EditGate.Decision exact = EditGate.decide(DbEngine.POSTGRES, DbEngine.Kind.SQL, capitals,
                    client.listTables(), EditGate.Source.of(client));
            assertThat(exact.reason()).isNull();
            exact.session().edit(1, 1, "EDITED");
            List<String> statements = exact.session().statements(DbEngine.POSTGRES);
            assertThat(statements).containsExactly(
                    "UPDATE \"nmox_live\".\"capitals\" SET \"Body\" = 'EDITED' WHERE \"ID\" = 2;");
            assertThat(exact.session().applyTo(client, statements).applied()).isTrue();
            try (Statement st = admin.createStatement();
                 java.sql.ResultSet rs = st.executeQuery("SELECT (SELECT string_agg(\"ID\" || ':' || \"id\" || ':' ||"
                         + " \"Note\" || ':' || \"note\", ' | ' ORDER BY \"ID\") FROM nmox_live.twins),"
                         + " (SELECT string_agg(\"Body\", ' | ' ORDER BY \"ID\") FROM nmox_live.capitals)")) {
                assertThat(rs.next()).isTrue();
                assertThat(rs.getString(1)).isEqualTo("1:2:upper 1:lower 1 | 2:1:upper 2:lower 2");
                assertThat(rs.getString(2)).isEqualTo("one | EDITED");
            }
        }
    }

    /**
     * Measured in the second review: with a {@code DO INSTEAD} rule the
     * edit's UPDATE answered 1, for the shadow table's row, and Apply said
     * "Applied" over a row that had not changed. And where a trigger
     * declines the row, "matched 0 rows: the row may have changed" named
     * a reason that was not the one.
     */
    @Test
    @DisplayName("live: a table with a rule that runs in place of an UPDATE is read-only and names the rule; a rule that runs beside it is not in the way; a trigger that declines the row is reported as the server reported it")
    void aRuleOrATriggerThatAnswersForTheRowIsSaid() throws SQLException {
        try (Connection admin = raw(); DbClient client = client()) {
            exec(admin, "CREATE TABLE nmox_live.ruled (id int primary key, body text)",
                    "INSERT INTO nmox_live.ruled VALUES (1, 'one')",
                    "CREATE TABLE nmox_live.shadow (id int primary key, body text)",
                    "INSERT INTO nmox_live.shadow VALUES (1, 'shadow')",
                    "CREATE RULE instead_shadow AS ON UPDATE TO nmox_live.ruled"
                            + " DO INSTEAD UPDATE nmox_live.shadow SET body = NEW.body WHERE id = OLD.id",
                    "CREATE TABLE nmox_live.also (id int primary key, body text)",
                    "INSERT INTO nmox_live.also VALUES (1, 'one')",
                    "CREATE RULE also_told AS ON UPDATE TO nmox_live.also DO ALSO NOTIFY nmox_live_also",
                    "CREATE TABLE nmox_live.guarded (id int primary key, body text)",
                    "INSERT INTO nmox_live.guarded VALUES (1, 'one')",
                    "CREATE FUNCTION nmox_live.decline() RETURNS trigger LANGUAGE plpgsql"
                            + " AS $$ BEGIN RETURN NULL; END $$",
                    "CREATE TRIGGER declines BEFORE UPDATE ON nmox_live.guarded"
                            + " FOR EACH ROW EXECUTE FUNCTION nmox_live.decline()");
            assertThat(client.open()).isNull();
            assertThat(client.insteadOfUpdateRule(new TableInfo("", "nmox_live", "ruled", "TABLE")))
                    .isEqualTo("instead_shadow");
            assertThat(client.insteadOfUpdateRule(new TableInfo("", "nmox_live", "also", "TABLE"))).isEmpty();
            assertThat(client.insteadOfUpdateRule(PLAIN)).isEmpty();
            assertThat(client.insteadOfUpdateRule(new TableInfo("", "nmox_live", "plain_view", "VIEW")))
                    .as("a view's own rule is ON SELECT").isEmpty();

            QueryResult ruled = client.runConsole("SELECT * FROM nmox_live.ruled;", 10).get(0);
            assertThat(EditGate.decide(DbEngine.POSTGRES, DbEngine.Kind.SQL, ruled, client.listTables(),
                    EditGate.Source.of(client)).reason()).isEqualTo("Read-only \u2014 ruled has a rule"
                    + " (instead_shadow) that runs in place of an UPDATE, so an edit made here would not change"
                    + " the row it shows");

            QueryResult also = client.runConsole("SELECT * FROM nmox_live.also;", 10).get(0);
            EditGate.Decision alsoGate = EditGate.decide(DbEngine.POSTGRES, DbEngine.Kind.SQL, also,
                    client.listTables(), EditGate.Source.of(client));
            assertThat(alsoGate.reason()).isNull();
            alsoGate.session().edit(0, 1, "EDITED");
            assertThat(alsoGate.session().applyTo(client, alsoGate.session().statements(DbEngine.POSTGRES)).applied())
                    .isTrue();

            QueryResult guarded = client.runConsole("SELECT * FROM nmox_live.guarded;", 10).get(0);
            EditGate.Decision guardedGate = EditGate.decide(DbEngine.POSTGRES, DbEngine.Kind.SQL, guarded,
                    client.listTables(), EditGate.Source.of(client));
            assertThat(guardedGate.reason()).isNull();
            guardedGate.session().edit(0, 1, "EDITED");
            ApplyOutcome declined = guardedGate.session().applyTo(client,
                    guardedGate.session().statements(DbEngine.POSTGRES));
            System.out.println("[live] " + declined);
            assertThat(declined).isEqualTo(ApplyOutcome.nothingChanged("Statement 1 of 1 changed no row, the server"
                    + " reported. " + ZERO_ROWS + ROLLED_BACK));

            assertThat(rows(client, "SELECT (SELECT body FROM nmox_live.ruled), (SELECT body FROM nmox_live.shadow),"
                    + " (SELECT body FROM nmox_live.also), (SELECT body FROM nmox_live.guarded);"))
                    .containsExactly(List.of("one", "shadow", "EDITED", "one"));
        }
    }

    /**
     * Seen in passing by the second review: {@code SELECT} of a
     * {@code bytea} column failed with "Bad value for type long". pgJDBC
     * reports {@code bytea} as BINARY and reads {@code getBlob} on it as a
     * large-object oid.
     */
    @Test
    @DisplayName("live: a bytea column is read: each cell is its byte count, a NULL is NULL, and a hundred thousand bytes are counted without being shown")
    void binaryCellsAreCountedNotRead() throws SQLException {
        try (Connection admin = raw(); DbClient client = client()) {
            exec(admin, "CREATE TABLE nmox_live.bytes (id int primary key, b bytea, note text)",
                    "INSERT INTO nmox_live.bytes VALUES (1, '\\x010203', 'three'), (2, NULL, 'none'),"
                            + " (3, decode(repeat('00', 100000), 'hex'), 'many'), (4, '', 'empty')");

            QueryResult grid = client.runConsole("SELECT id, b, note FROM nmox_live.bytes ORDER BY id;", 10).get(0);

            assertThat(grid.error()).isNull();
            assertThat(grid.rows()).containsExactly(List.of("1", "[3 bytes]", "three"), List.of("2", "NULL", "none"),
                    List.of("3", "[100000 bytes]", "many"), List.of("4", "[0 bytes]", "empty"));
            assertThat(grid.marks().at(0, 1)).isEqualTo(CellMarks.Shown.BINARY);
            assertThat(grid.marks().at(1, 1)).isEqualTo(CellMarks.Shown.NULL);
            assertThat(grid.marks().at(2, 1)).isEqualTo(CellMarks.Shown.BINARY);
            assertThat(grid.marks().at(0, 2)).isEqualTo(CellMarks.Shown.VALUE);
            EditGate.Decision decision = EditGate.decide(DbEngine.POSTGRES, DbEngine.Kind.SQL, grid,
                    client.listTables(), EditGate.Source.of(client));
            assertThat(decision.reason()).isNull();
            assertThat(decision.session().editable(0, 1)).as("a byte count is not edited over").isFalse();
            assertThat(decision.session().editable(0, 2)).isTrue();
        }
    }

    private static final String ZERO_ROWS = "The row has changed since the grid loaded, or a trigger or a rule on the"
            + " table left it as it was, or the key as the grid shows it does not find the row (row security, or a"
            + " key the grid cannot show exactly). Re-run the query and try again. ";

    /** One table's grid, asked of the gate with the backend's own answers. */
    private static EditGate.Decision armed(DbClient client, String select) {
        QueryResult grid = client.runConsole(select, 10).get(0);
        assertThat(grid.error()).as(select).isNull();
        return EditGate.decide(DbEngine.POSTGRES, DbEngine.Kind.SQL, grid, client.listTables(),
                EditGate.Source.of(client));
    }

    private static ApplyOutcome type(DbClient client, String column, String text) {
        EditSession session = armed(client, "SELECT * FROM nmox_live.typed;").session();
        session.edit(0, session.columnNames().indexOf(column), text);
        return session.applyTo(client, session.statements(DbEngine.POSTGRES));
    }

    /** PostgreSQL rounds and cuts as well, and gives no warning. */
    @Test
    @DisplayName("live: what PostgreSQL would round, cut or drop without a word is read back and rolled back; a value it stores as typed is applied, however it is written")
    void whatIsStoredIsWhatWasTyped() throws SQLException {
        String[][] silent = {{"i", "1.5", "2"}, {"n", "1.239", "1.24"}, {"ts0", "2026-01-02 10:11:12.9", "2026-01-02 10:11:13"},
            {"ts", "2026-01-02 10:11:12+05:00", "2026-01-02 10:11:12"}, {"da", "2026-01-02 10:11", "2026-01-02"},
            {"t", "10:30+05", "10:30:00"}, {"t", "10:30 PST", "10:30:00"}, {"t", "2026-01-02 10:30", "10:30:00"},
            {"ttz", "2026-01-02 10:30+05", "10:30:00+05"}, {"mood", "held", "open"},
            {"v5", "abcde  ", "abcde"}, {"o", "abc", "a"}, {"iv", "1.9 seconds", "00:00:02"}, {"low", "ABC", "abc"},
            {"f4", "1.5e-60", null}};
        String[][] same = {{"i", "1.0"}, {"i", "-7"}, {"n", "1.5"}, {"n", "1.50"}, {"f4", "0.1"}, {"f4", "1.23456789"},
            {"f8", "0.1"}, {"f8", "1e300"}, {"b", "t"}, {"b", "f"}, {"b", "1"}, {"b", "TRUE"}, {"ts0", "2026-1-2 10:11"},
            {"ts", "2026-01-02 10:11:12.123456"}, {"ts", "today"}, {"tz", "2026-01-02 10:11:12+05"}, {"da", "Jan 2, 2026"},
            {"da", "today"}, {"t", "10:30"}, {"t", "103000"}, {"t", "4:05 pm"}, {"t", "10:30:00.5"}, {"t", "24:00"},
            {"ttz", "10:30+05"}, {"ttz", "10:30:00.5 UTC"}, {"ttz", "10:30-03:30"}, {"mood", "open"}, {"mood", "closed"},
            {"v5", "ab  "}, {"c5", "ab"}, {"c5", "ab  "}, {"o", "a"}, {"iv", "90 minutes"},
            {"low", "abc"}, {"low", "C:\\x 'q' \u00e9\u65e5\n"}, {"low", ""}, {"low", "NULL"}, {"j", "{\"a\":1,\"a\":2}"},
            {"u", "A0EEBC99-9C0B-4EF8-BB6D-6BB9BD380A11"}, {"dom", "1.5"}, {"arr", "{1,2}"}, {"sr", "9"}};
        try (DbClient client = client(); Connection admin = raw()) {
            exec(admin, "CREATE DOMAIN nmox_live.cents AS numeric(5,2)",
                    "CREATE TYPE nmox_live.\"Mood\" AS ENUM ('open', 'closed', 'held')",
                    "CREATE TABLE nmox_live.typed (id int primary key, i int, n numeric(5,2), f4 float4, f8 float8, b bool,"
                    + " ts0 timestamp(0), ts timestamp, tz timestamptz, da date, t time, ttz timetz, mood nmox_live.\"Mood\","
                    + " iv interval(0), v5 varchar(5),"
                    + " c5 char(5), o \"char\", low text, j jsonb, u uuid, dom nmox_live.cents, arr int[], sr serial)",
                    "INSERT INTO nmox_live.typed (id) VALUES (1)",
                    "CREATE FUNCTION nmox_live.lowered() RETURNS trigger LANGUAGE plpgsql AS"
                    + " 'BEGIN IF NEW.low = ''ABC'' THEN NEW.low := lower(NEW.low); END IF;"
                    + " IF NEW.mood = ''held'' THEN NEW.mood := ''open''; END IF; RETURN NEW; END'",
                    "CREATE TRIGGER lowers BEFORE UPDATE ON nmox_live.typed FOR EACH ROW EXECUTE FUNCTION nmox_live.lowered()");
            run(client, "SET TimeZone = 'Europe/Berlin';");
            for (String[] one : silent) {
                ApplyOutcome outcome = type(client, one[0], one[1]);
                if (one[2] == null) {
                    assertThat(outcome.message()).as("PostgreSQL's own refusal").contains("out of range");
                    continue;
                }
                assertThat(outcome).as("%s typed into %s", one[1], one[0]).isEqualTo(ApplyOutcome.nothingChanged(
                        "Statement 1 of 1 would have stored a different value from the one typed: " + one[0]
                        + " reads back as \"" + one[2] + "\". " + ROLLED_BACK));
            }
            for (String style : List.of("ISO, MDY", "ISO, DMY")) { // pgJDBC takes no other kind
                run(client, "SET datestyle = '" + style + "'; SET standard_conforming_strings = "
                        + (style.endsWith("DMY") && quotesCanBeRead(client) ? "off" : "on") + "; UPDATE nmox_live.typed SET b = NULL, low = 'x', da = NULL,"
                        + " ts = NULL, sr = 1;");
                for (String[] one : same) {
                    assertThat(type(client, one[0], one[1])).as("%s: %s typed into %s", style, one[1], one[0])
                            .isEqualTo(new ApplyOutcome(ApplyOutcome.State.APPLIED, ""));
                }
            }
        }
    }

    /** The fifth review's V20: compared by the column's own collation, the two texts below are the same one. */
    @Test
    @DisplayName("live: in a column that does not tell case apart, a trigger that changed the case of what was typed is noticed")
    void theComparisonIsNotTheColumnsOwn() throws SQLException {
        try (DbClient client = client(); Connection admin = raw()) {
            exec(admin, "CREATE COLLATION nmox_live.nocase (provider = icu, locale = 'und-u-ks-level2', deterministic = false)",
                    "CREATE TABLE nmox_live.typed (id int primary key, v text COLLATE nmox_live.nocase)",
                    "INSERT INTO nmox_live.typed VALUES (1, 'one')",
                    "CREATE FUNCTION nmox_live.up() RETURNS trigger LANGUAGE plpgsql AS"
                    + " 'BEGIN NEW.v := upper(NEW.v); RETURN NEW; END'",
                    "CREATE TRIGGER ups BEFORE UPDATE ON nmox_live.typed FOR EACH ROW EXECUTE FUNCTION nmox_live.up()");
            assertThat(rows(client, "SELECT v = 'ONE' FROM nmox_live.typed;")).as("the column's own answer")
                    .containsExactly(List.of("t"));

            assertThat(type(client, "v", "two").message()).contains("v reads back as \"TWO\"");
            assertThat(type(client, "v", "TWO").applied()).isTrue();
        }
    }

    /** The fifth review's second blocker: read back, and changed after that. */
    @Test
    @DisplayName("live: a cell changed again after it was read back, by a later statement's trigger, a cascade or a trigger put off to the commit, is refused, and a key a cascade changed is not found")
    void aCellChangedAfterItWasReadBack() throws SQLException {
        try (DbClient client = client(); Connection admin = raw()) {
            exec(admin, "CREATE TABLE nmox_live.adr (id int primary key, dflt bool, v text)",
                    "INSERT INTO nmox_live.adr VALUES (1, false, 'a'), (2, false, 'b')",
                    "CREATE FUNCTION nmox_live.one() RETURNS trigger LANGUAGE plpgsql AS 'BEGIN IF NEW.dflt THEN"
                    + " UPDATE nmox_live.adr SET dflt = false WHERE id <> NEW.id AND dflt; END IF; RETURN NULL; END'",
                    "CREATE TRIGGER ones AFTER UPDATE ON nmox_live.adr FOR EACH ROW EXECUTE FUNCTION nmox_live.one()",
                    "CREATE TABLE nmox_live.cat (code text primary key, alias text UNIQUE, v text)",
                    "ALTER TABLE nmox_live.cat ADD FOREIGN KEY (code) REFERENCES nmox_live.cat (alias) ON UPDATE CASCADE",
                    "INSERT INTO nmox_live.cat VALUES ('a', 'b', 'one'), ('b', 'a', 'two')",
                    "CREATE TABLE nmox_live.late (id int primary key, v text)",
                    "INSERT INTO nmox_live.late VALUES (1, 'a')",
                    "CREATE FUNCTION nmox_live.up() RETURNS trigger LANGUAGE plpgsql AS 'BEGIN UPDATE nmox_live.late"
                    + " SET v = upper(v) WHERE id = NEW.id AND v <> upper(v); RETURN NULL; END'",
                    "CREATE CONSTRAINT TRIGGER ups AFTER UPDATE ON nmox_live.late DEFERRABLE INITIALLY DEFERRED"
                    + " FOR EACH ROW EXECUTE FUNCTION nmox_live.up()");
            String again = " stored was changed again before the commit, by another statement or by a trigger: ";

            EditSession two = armed(client, "SELECT * FROM nmox_live.adr ORDER BY id;").session();
            two.edit(0, 1, "true");
            two.edit(1, 1, "true");
            assertThat(two.applyTo(client, two.statements(DbEngine.POSTGRES))).isEqualTo(ApplyOutcome.nothingChanged(
                    "The value that statement 1 of 2" + again + "dflt read back as \"false\". " + ROLLED_BACK));
            assertThat(rows(client, "SELECT id FROM nmox_live.adr WHERE dflt;")).isEmpty();
            two.revert();
            two.edit(0, 1, "true");
            two.edit(1, 2, "other");
            assertThat(two.applyTo(client, two.statements(DbEngine.POSTGRES)).applied()).as("nothing in each other's way").isTrue();

            EditSession late = armed(client, "SELECT * FROM nmox_live.late;").session();
            late.edit(0, 1, "typed");
            assertThat(late.applyTo(client, late.statements(DbEngine.POSTGRES))).as("one statement, and still")
                    .isEqualTo(ApplyOutcome.nothingChanged("The value that statement 1 of 1" + again
                            + "v read back as \"TYPED\". " + ROLLED_BACK));
            late.revert();
            late.edit(0, 1, "TYPED");
            assertThat(late.applyTo(client, late.statements(DbEngine.POSTGRES)).applied()).isTrue();

            // the second statement renames the first row's key under it
            EditSession cat = armed(client, "SELECT * FROM nmox_live.cat ORDER BY code;").session();
            cat.edit(0, 2, "typed");
            cat.edit(1, 1, "z");
            assertThat(cat.applyTo(client, cat.statements(DbEngine.POSTGRES))).isEqualTo(ApplyOutcome.nothingChanged(
                    "The row that statement 1 of 2 changed could not be read back, so DB Studio cannot tell whether it"
                    + " holds what was typed. " + ROLLED_BACK));
            assertThat(rows(client, "SELECT * FROM nmox_live.cat ORDER BY code;"))
                    .containsExactly(List.of("a", "b", "one"), List.of("b", "a", "two"));
        }
    }

    private static CancelRoute route(CancelRoute.Does does) throws java.io.IOException {
        return new CancelRoute(port(), does);
    }

    private static DbClient over(CancelRoute route) {
        return new DbClient(new ConnectionSpec("live", "live", DbEngine.POSTGRES, "127.0.0.1", route.port(),
                "postgres", "postgres", "", false), password());
    }

    /** pgJDBC says nothing of a Cancel nobody answered: the fifth review's third finding on the limit. */
    @Test
    @DisplayName("live: ten seconds from the press on a route that goes silent under the statement, on one that swallows the Cancel; a Cancel answered after four seconds costs nothing")
    void tenSecondsFromThePress() throws Exception {
        TenSeconds.check(PostgresLiveTest::route, PostgresLiveTest::over, "SELECT pg_sleep(30)",
                "INSERT INTO nmox_live.plain VALUES (3, 'after')", "SELECT count(*) FROM nmox_live.plain",
                PostgresLiveTest::client);
    }

    /** The fifth review's first blocker, here: what became of a statement, not what it says. */
    @Test
    @DisplayName("live: a statement that failed or was cancelled ends the grids before it, and so does a name written with escapes")
    void whatBecameOfAStatementEndsGrids() throws Exception {
        try (DbClient client = client()) {
            assertThat(client.open()).isNull();
            java.util.Map<String, Boolean> after = new java.util.LinkedHashMap<>();
            after.put("SELECT * FROM nmox_live.nowhere", true);
            after.put("INSERT INTO nmox_live.plain VALUES (1, 'again')", true);
            after.put("INSERT INTO nmox_live.plain VALUES (3, 'three')", false);
            after.put("SELECT U&\"set\\005fconfig\"('intervalstyle', 'sql_standard', false)", true);
            after.put("SELECT u&'\\0061'", true);
            after.put("BEGIN", false);
            after.put("SELECT 1", false);
            after.put("SELECT 1/0", true);
            for (java.util.Map.Entry<String, Boolean> one : after.entrySet()) {
                QueryResult grid = client.runConsole("SELECT * FROM nmox_live.plain", 10).get(0);
                assertThat(grid.error()).isNull();
                client.runConsole(one.getKey(), 10);
                assertThat(client.movedOnFrom(grid.session())).as(one.getKey()).isEqualTo(one.getValue());
            }
            client.runConsole("ROLLBACK", 10);

            QueryResult grid = client.runConsole("SELECT * FROM nmox_live.plain", 10).get(0);
            java.util.concurrent.CompletableFuture<List<QueryResult>> sleeping =
                    java.util.concurrent.CompletableFuture.supplyAsync(() -> client.runConsole("SELECT pg_sleep(20)", 10));
            Thread.sleep(700);
            client.cancel();
            assertThat(sleeping.get(15, java.util.concurrent.TimeUnit.SECONDS).get(0).error()).contains("cancel");
            assertThat(client.movedOnFrom(grid.session())).isTrue();
            assertThat(client.isOpen()).isTrue();
        }
    }

    /**
     * The fourth review's {@code Sess} case (an interval key whose text
     * another {@code intervalstyle} reads as another row's), and what this
     * list of harmless statements had to be measured for: a COMMIT that
     * drops a table, a ROLLBACK that takes one back, and texts the driver
     * runs as more statements than the console sees.
     */
    @Test
    @DisplayName("live: a grid read before its name or its key could come to mean another row is not edited: SET intervalstyle, a temporary table, COMMIT and ROLLBACK of one, a hidden second statement")
    void aNameThatMayMeanAnotherTable() throws SQLException {
        String temp = "CREATE TEMP TABLE plain (id int primary key, body text) ON COMMIT DROP; INSERT INTO plain VALUES (1, 'temp');";
        String path = "SET search_path = nmox_live;";
        List<String> scripts = List.of(
                "SET intervalstyle = 'sql_standard'; SELECT * FROM nmox_live.spans ORDER BY v; SET intervalstyle = 'postgres';",
                path + "SELECT * FROM plain;" + temp.replace(" ON COMMIT DROP", ""),
                path + "BEGIN;" + temp + "SELECT * FROM plain; COMMIT;",
                path + "BEGIN;" + temp + "SELECT * FROM plain; ROLLBACK;",
                path + "SELECT * FROM plain; SELECT 9 AS id INTO TEMP plain;",
                path + "SELECT * FROM plain; SELECT E'\\'' ; CREATE TEMP TABLE plain (id int primary key, body text); SELECT '';",
                path + "SELECT * FROM plain; SELECT set_config('search_path', 'pg_catalog', false);",
                path + "SELECT * FROM plain; UPDATE pg_settings SET setting = 'pg_catalog' WHERE name = 'search_path';");
        try (Connection admin = raw()) {
            exec(admin, "CREATE TABLE nmox_live.spans (id interval primary key, v text)",
                    "INSERT INTO nmox_live.spans VALUES ('-1 day -02:00:00', 'aa'), ('-1 day +02:00:00', 'bb')");
            for (String script : scripts) {
                try (DbClient client = client()) {
                    List<QueryResult> ran = client.runConsole(script, 10);
                    assertThat(ran).as(script).allMatch(r -> r.error() == null);
                    QueryResult grid = ran.stream().filter(QueryResult::isResultSet).findFirst().orElseThrow();
                    EditGate.Decision decision = EditGate.decide(DbEngine.POSTGRES, DbEngine.Kind.SQL, grid,
                            client.listTables(), EditGate.Source.of(client));
                    assertThat(decision.reason()).as(script).isNotNull();
                    assertThat(client.movedOnFrom(grid.session())).as(script).isTrue();
                }
            }
            try (DbClient client = client()) {
                run(client, "SET intervalstyle = 'sql_standard';");
                EditSession session = armed(client, "SELECT * FROM nmox_live.spans ORDER BY v;").session();
                session.edit(0, 1, "typed");
                List<String> shown = session.statements(DbEngine.POSTGRES);
                run(client, "SET intervalstyle = 'postgres';");
                assertThat(session.applyTo(client, shown).state()).as("a later run")
                        .isEqualTo(ApplyOutcome.State.LATER_STATEMENT);
                assertThat(rows(client, "SELECT v FROM nmox_live.spans ORDER BY v;"))
                        .containsExactly(List.of("aa"), List.of("bb"));

                EditSession plain = armed(client, "SELECT * FROM nmox_live.plain ORDER BY id;").session();
                plain.edit(0, 1, "typed");
                run(client, "BEGIN; SELECT 1; EXPLAIN ANALYZE SELECT 1; INSERT INTO nmox_live.spans VALUES ('1 day', 'c');"
                        + " SHOW search_path;");
                assertThat(plain.applyTo(client, plain.statements(DbEngine.POSTGRES)).message())
                        .as("these end no grid: what refuses is the open transaction").contains("inside a transaction");
            }
        }
    }

    /**
     * The third review's {@code Pg1 rls}: a policy that lets an account
     * read a row and not change it. The row had not changed and nothing
     * had left it as it was, and the sentence knew no third cause.
     */
    @Test
    @DisplayName("live: a row that row security lets the account read and not change is refused, and the sentence names that cause")
    void rowSecurityIsNamedWhenNoRowIsFound() throws SQLException {
        String role = "rv4_reader";
        try (Connection admin = raw()) {
            exec(admin, "DROP ROLE IF EXISTS " + role);
            try {
                exec(admin, "CREATE ROLE " + role + " LOGIN PASSWORD '" + new String(password()).replace("'", "''") + "'",
                        "CREATE TABLE nmox_live.ours (id int primary key, owner text, body text)",
                        "INSERT INTO nmox_live.ours VALUES (1, 'them', 'one'), (2, '" + role + "', 'two')",
                        "ALTER TABLE nmox_live.ours ENABLE ROW LEVEL SECURITY",
                        "CREATE POLICY seen ON nmox_live.ours FOR SELECT USING (true)",
                        "CREATE POLICY own ON nmox_live.ours FOR UPDATE USING (owner = current_user)",
                        "GRANT USAGE ON SCHEMA nmox_live TO " + role,
                        "GRANT SELECT, UPDATE ON nmox_live.ours TO " + role);
                try (DbClient client = new DbClient(new ConnectionSpec("rls", "rls", DbEngine.POSTGRES,
                        host(), port(), "postgres", role, "", false), password())) {
                    EditGate.Decision decision = armed(client, "SELECT * FROM nmox_live.ours ORDER BY id;");
                    assertThat(decision.reason()).isNull();
                    decision.session().edit(0, 2, "EDITED");
                    ApplyOutcome outcome = decision.session().applyTo(client,
                            decision.session().statements(DbEngine.POSTGRES));
                    System.out.println("[live] " + outcome);
                    assertThat(outcome).isEqualTo(ApplyOutcome.nothingChanged("Statement 1 of 1 changed no row, the"
                            + " server reported. " + ZERO_ROWS + ROLLED_BACK));
                    decision.session().revert();
                    decision.session().edit(1, 2, "EDITED");
                    assertThat(decision.session().applyTo(client, decision.session().statements(DbEngine.POSTGRES))
                            .applied()).as("their own row is theirs to edit").isTrue();
                }
                try (DbClient other = client()) {
                    assertThat(rows(other, "SELECT body FROM nmox_live.ours ORDER BY id;"))
                            .containsExactly(List.of("one"), List.of("EDITED"));
                }
            } finally {
                exec(admin, "DROP TABLE IF EXISTS nmox_live.ours", "DROP OWNED BY " + role, "DROP ROLE " + role);
            }
        }
    }

    /** {@code extra_float_digits} is the session's own setting: under it 1.0000001 is shown as 1. */
    @Test
    @DisplayName("live: real, float8 and a domain over float8 as keys, alone or in a composite key, make the grid read-only with the column named; numeric and timestamptz keys are edited")
    void aKeyThatIsNotItsTextMakesTheGridReadOnly() throws SQLException {
        try (Connection admin = raw(); DbClient client = client()) {
            exec(admin, "CREATE DOMAIN nmox_live.price AS float8");
            java.util.Map<String, String> refused = new java.util.LinkedHashMap<>();
            refused.put("k real PRIMARY KEY", "float4");
            refused.put("k float8 PRIMARY KEY", "float8");
            refused.put("k nmox_live.price PRIMARY KEY", "price");
            refused.put("id int DEFAULT 1, k float8, PRIMARY KEY (id, k)", "float8");
            for (java.util.Map.Entry<String, String> key : refused.entrySet()) {
                exec(admin, "DROP TABLE IF EXISTS nmox_live.keyed",
                        "CREATE TABLE nmox_live.keyed (" + key.getKey() + ", v text)",
                        "INSERT INTO nmox_live.keyed (k, v) VALUES (1, 'a')");
                EditGate.Decision decision = armed(client, "SELECT * FROM nmox_live.keyed;");
                assertThat(decision.session()).as(key.getKey()).isNull();
                assertThat(decision.reason()).as(key.getKey())
                        .startsWith("Read-only \u2014 the key column k is an approximate number (")
                        .contains(key.getValue())
                        .endsWith("), so two different keys can read the same here and an edit could change the wrong row");
            }
            for (String key : List.of("k numeric PRIMARY KEY", "k timestamptz PRIMARY KEY")) {
                exec(admin, "DROP TABLE IF EXISTS nmox_live.keyed", "CREATE TABLE nmox_live.keyed (" + key + ", v text)",
                        "INSERT INTO nmox_live.keyed VALUES (" + (key.contains("time")
                                ? "'2026-10-25 01:30:00.123456+00'" : "1.00000001") + ", 'a')");
                EditGate.Decision decision = armed(client, "SELECT * FROM nmox_live.keyed;");
                assertThat(decision.reason()).as(key).isNull();
                decision.session().edit(0, 1, "EDITED");
                assertThat(decision.session().applyTo(client, decision.session().statements(DbEngine.POSTGRES)).applied())
                        .as(key).isTrue();
            }
        }
    }

    /** The third review's {@code Redial}: the backend's next connection is another session. */
    @Test
    @DisplayName("live: a grid read on a connection the server ended is not applied on the one that replaced it")
    void aGridDoesNotOutliveTheSessionThatReadIt() throws SQLException {
        try (Connection admin = raw(); DbClient client = client()) {
            run(client, "CREATE TEMPORARY TABLE plain (id int primary key, body text);"
                    + " INSERT INTO plain VALUES (1, 'temporary');");
            EditGate.Decision decision = armed(client, "SELECT * FROM plain;");
            assertThat(decision.reason()).isNull();
            decision.session().edit(0, 1, "typed");
            List<String> statements = decision.session().statements(DbEngine.POSTGRES);
            exec(admin, "SELECT pg_terminate_backend("
                    + rows(client, "SELECT pg_backend_pid();").get(0).get(0) + ")");

            ApplyOutcome first = decision.session().applyTo(client, statements);
            ApplyOutcome second = decision.session().applyTo(client, statements);

            assertThat(first.applied()).isFalse();
            assertThat(second.state()).isEqualTo(ApplyOutcome.State.SESSION_GONE);
            assertThat(rows(client, "SELECT id, body FROM nmox_live.plain ORDER BY id;")).isEqualTo(PLAIN_SEEDED);
        }
    }

    /** The review's PgTyped: Cancel pressed before the worker reached the driver. */
    @Test
    @DisplayName("live: a Cancel asked for this Apply before it reached the driver stops it at statement 1 and nothing is changed; a Cancel left over on the backend does not stop the next Apply")
    void aCancelAskedBeforeTheDriverIsReached() {
        try (DbClient client = client(); DbClient other = client()) {
            assertThat(client.open()).isNull();
            ApplyTicket ticket = new ApplyTicket("live");
            ticket.cancel();
            client.cancel(); // what the button also does; the Apply forgets this one as it begins

            ApplyOutcome outcome = client.applyEdits(PLAIN, EDIT_ROW_1, true, ticket::cancelled);

            assertThat(outcome).isEqualTo(ApplyOutcome.nothingChanged(
                    "Apply was cancelled at statement 1 of 1. " + ROLLED_BACK));
            assertThat(rows(other, "SELECT id, body FROM nmox_live.plain ORDER BY id;")).isEqualTo(PLAIN_SEEDED);
            assertThat(client.isOpen()).isTrue();

            client.cancel(); // pressed when nothing was running
            assertThat(client.applyEdits(PLAIN, EDIT_ROW_1, true).applied()).isTrue();
        }
    }

    /**
     * The review's second Cancel finding: a re-aim or a window close in
     * the middle of an Apply emptied the window's map, Cancel found no
     * backend, and the Apply committed when its lock wait ended, after
     * the window had gone. Here the connection leaves the way the window
     * now makes it leave.
     */
    @Test
    @org.junit.jupiter.api.Timeout(120)
    @DisplayName("live: a connection that leaves while its Apply waits on someone else's lock cancels the Apply, waits for its report, and only then closes; nothing is committed afterwards")
    void aConnectionThatLeavesCancelsItsApplyFirst() throws Exception {
        java.util.concurrent.ExecutorService pool = java.util.concurrent.Executors.newFixedThreadPool(2);
        try (DbClient client = client(); DbClient holder = client(); DbClient watcher = client()) {
            assertThat(client.open()).isNull();
            assertThat(watcher.open()).isNull();
            QueryResult grid = client.runConsole("SELECT * FROM nmox_live.plain ORDER BY id;", 10).get(0);
            EditSession session = EditGate.decide(DbEngine.POSTGRES, DbEngine.Kind.SQL, grid, client.listTables(),
                    EditGate.Source.of(client)).session();
            session.edit(0, 1, "EDITED 1");
            session.edit(1, 1, "EDITED 2");
            List<String> statements = session.statements(DbEngine.POSTGRES);
            run(holder, "BEGIN; UPDATE nmox_live.plain SET body = 'held' WHERE id = 2;");
            ApplyTicket ticket = new ApplyTicket("live");
            try {
                java.util.concurrent.Future<ApplyOutcome> applying =
                        pool.submit(() -> session.applyTo(client, statements, ticket));
                long deadline = System.nanoTime() + java.util.concurrent.TimeUnit.SECONDS.toNanos(15);
                while (!rows(watcher, "SELECT count(*) FROM pg_locks WHERE NOT granted;").equals(List.of(List.of("1")))) {
                    if (applying.isDone()) {
                        org.junit.jupiter.api.Assertions.fail("Apply came back without waiting: " + applying.get());
                    }
                    assertThat(System.nanoTime()).as("statement 2 came to wait on the lock").isLessThan(deadline);
                    Thread.sleep(50);
                }

                // the window is closed, or the workspace re-aimed: every backend goes
                java.util.concurrent.Future<?> leaving = pool.submit(() -> ApplyTicket.retire(ticket,
                        List.of(client), ApplyTicket.REPORT_WAIT_SECONDS, java.util.concurrent.TimeUnit.SECONDS));
                leaving.get(30, java.util.concurrent.TimeUnit.SECONDS);

                assertThat(applying.isDone()).as("the Apply had reported before its connection was closed").isTrue();
                System.out.println("[live] " + applying.get());
                assertThat(applying.get()).isEqualTo(ApplyOutcome.nothingChanged(
                        "Apply was cancelled at statement 2 of 2. " + ROLLED_BACK));
                assertThat(ticket.hasReported()).isTrue();
                assertThat(client.isOpen()).as("and then it went").isFalse();
            } finally {
                holder.runConsole("ROLLBACK;", 10);
            }
            Thread.sleep(300); // a commit that was going to follow the lock would have landed by now
            assertThat(rows(watcher, "SELECT id, body FROM nmox_live.plain ORDER BY id;"))
                    .as("nothing was committed once the lock was let go").isEqualTo(PLAIN_SEEDED);
        } finally {
            pool.shutdownNow();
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
            assertThat(theirs.open()).isNull();
            assertThat(watcher.open()).isNull();
            String mine = rows(client, "SELECT pg_backend_pid();").get(0).get(0);

            EditSession before = armed(client, "SELECT * FROM nmox_live.plain ORDER BY id;").session();
            before.edit(0, 1, "mine 1");
            before.edit(1, 1, "mine 2");
            run(theirs, "UPDATE nmox_live.plain SET body = 'theirs' WHERE id = 2;");
            assertThat(before.applyTo(client, before.statements(DbEngine.POSTGRES))).isEqualTo(ApplyOutcome.nothingChanged(
                    "Statement 2 of 2 would overwrite a newer value: body was \"two\" when this grid loaded and is"
                    + " \"theirs\" now." + stays));
            assertThat(rows(watcher, "SELECT * FROM nmox_live.plain ORDER BY id;")).containsExactly(List.of("1", "one"), List.of("2", "theirs"));

            for (String then : new String[]{"commit", "replaced", "cancel"}) {
                EditSession held = armed(client, "SELECT * FROM nmox_live.plain ORDER BY id;").session();
                String was = held.valueAt(0, 1);
                held.edit(0, 1, "mine 1");
                run(theirs, then.equals("replaced")
                        ? "BEGIN; DELETE FROM nmox_live.plain WHERE id = 1; INSERT INTO nmox_live.plain VALUES (1, 'again');"
                        : "BEGIN; UPDATE nmox_live.plain SET body = 'later' WHERE id = 1;");
                java.util.concurrent.Future<ApplyOutcome> applying = pool.submit(
                        () -> held.applyTo(client, held.statements(DbEngine.POSTGRES)));
                long deadline = System.nanoTime() + java.util.concurrent.TimeUnit.SECONDS.toNanos(15);
                while (!rows(watcher, "SELECT count(*) FROM pg_stat_activity WHERE pid = " + mine + " AND wait_event_type = 'Lock';").equals(List.of(List.of("1")))) {
                    assertThat(applying.isDone()).as("it waits for the holder").isFalse();
                    assertThat(System.nanoTime()).as("Apply never came to wait").isLessThan(deadline);
                    Thread.sleep(300);
                }
                if (then.equals("cancel")) {
                    client.cancel();
                    assertThat(applying.get(15, java.util.concurrent.TimeUnit.SECONDS)).isEqualTo(
                            ApplyOutcome.nothingChanged("Apply was cancelled at statement 1 of 1. " + ROLLED_BACK));
                    run(theirs, "ROLLBACK;");
                } else if (then.equals("replaced")) {
                    run(theirs, "COMMIT;");
                    ApplyOutcome gone = applying.get(15, java.util.concurrent.TimeUnit.SECONDS);
                    assertThat(gone.state()).isEqualTo(ApplyOutcome.State.NOTHING_CHANGED);
                    assertThat(gone.message()).startsWith("Statement 1 of 1 changed no row").endsWith(ROLLED_BACK);
                } else {
                    run(theirs, "COMMIT;");
                    assertThat(applying.get(15, java.util.concurrent.TimeUnit.SECONDS)).isEqualTo(
                            ApplyOutcome.nothingChanged("Statement 1 of 1 would overwrite a newer value: body was \"" + was
                            + "\" when this grid loaded and is \"later\" now." + stays));
                }
                assertThat(rows(watcher, "SELECT * FROM nmox_live.plain ORDER BY id;").get(0)).as(then)
                        .containsExactly("1", then.equals("commit") ? "later" : "again");
            }

            EditSession again = armed(client, "SELECT * FROM nmox_live.plain ORDER BY id;").session();
            again.edit(0, 1, "mine 1");
            assertThat(again.applyTo(client, again.statements(DbEngine.POSTGRES))).isEqualTo(new ApplyOutcome(ApplyOutcome.State.APPLIED, ""));
            assertThat(rows(watcher, "SELECT * FROM nmox_live.plain ORDER BY id;")).containsExactly(List.of("1", "mine 1"), List.of("2", "theirs"));
        } finally {
            pool.shutdownNow();
        }
    }

    /** Every type is compared as the grid's own text, so an untouched cell never reads as changed. */
    @Test
    @DisplayName("live: a cell nobody touched is never called newer, whatever its type")
    void anUntouchedCellIsNotCalledNewer() throws SQLException {
        String[][] cells = {{"json", "'{\"b\": 1, \"a\": 2}'"}, {"jsonb", "'{\"b\": 1, \"a\": 2}'"}, {"xml", "'<a>1</a>'"},
            {"uuid", "'6ec0bd7f-11c0-43da-975e-2a8ad9ebae0b'"}, {"inet", "'10.0.0.1/8'"}, {"money", "'12.34'"},
            {"bit(4)", "B'1010'"}, {"varbit", "B'101'"}, {"int[]", "'{1,2,3}'"}, {"text[]", "'{a,NULL,\"b c\"}'"},
            {"int4range", "'[1,5)'"}, {"tsvector", "'a:1 b:2'"}, {"point", "'(1,2)'"}, {"float4", "0.1"},
            {"float8", "1.2345678901234567e-300"}, {"numeric", "1.500"}, {"timestamptz", "'2026-01-02 03:04:05.678901+05'"},
            {"timestamp", "'infinity'"}, {"timetz", "'10:30+05'"}, {"interval", "'1 mon 2 days 03:04:05'"},
            {"char(5)", "'ab'"}, {"bool", "true"}, {"macaddr", "'08:00:2b:01:02:03'"}, {"date", "'0044-03-15 BC'"}};
        try (DbClient client = client()) {
            assertThat(client.open()).isNull();
            for (String[] cell : cells) {
                run(client, "DROP TABLE IF EXISTS nmox_live.untouched; CREATE TABLE nmox_live.untouched (id int PRIMARY KEY, v "
                        + cell[0] + "); INSERT INTO nmox_live.untouched VALUES (1, " + cell[1] + ");");
                EditSession session = armed(client, "SELECT * FROM nmox_live.untouched;").session();
                session.edit(0, 1, "NULL");
                assertThat(session.applyTo(client, session.statements(DbEngine.POSTGRES))).as(cell[0])
                        .isEqualTo(new ApplyOutcome(ApplyOutcome.State.APPLIED, ""));
            }
        }
    }
}
