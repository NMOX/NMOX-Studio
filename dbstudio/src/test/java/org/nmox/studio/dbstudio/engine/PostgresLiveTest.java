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
}
