package org.nmox.studio.dbstudio.engine;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.nmox.studio.dbstudio.model.ColumnInfo;
import org.nmox.studio.dbstudio.model.ConnectionSpec;
import org.nmox.studio.dbstudio.model.DbEngine;
import org.nmox.studio.dbstudio.model.TableInfo;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The same two questions {@link PostgresLiveTest} asks, of a REAL
 * MariaDB. Skipped unless {@code -Dnmox.maria.live=host:port} names a
 * server. Run it against a throwaway container:
 * {@code docker run --rm -p 127.0.0.1:53306:3306 -e MARIADB_ROOT_PASSWORD=…
 * -e MARIADB_DATABASE=nmox_live mariadb:11}, then
 * {@code -Dnmox.maria.live=127.0.0.1:53306 -Dnmox.maria.live.password=…}.
 * It signs in as {@code root} and works in the database {@code nmox_live}.
 *
 * <p>First run: 3.13.3, against MariaDB 11.8.
 */
@EnabledIfSystemProperty(named = "nmox.maria.live", matches = ".+:\\d+")
class MariaDbLiveTest {

    private static DbClient client() {
        String[] hostPort = System.getProperty("nmox.maria.live").split(":");
        return new DbClient(new ConnectionSpec("live", "live", DbEngine.MARIADB,
                hostPort[0], Integer.parseInt(hostPort[1]), "nmox_live", "root", "", false),
                System.getProperty("nmox.maria.live.password", "").toCharArray());
    }

    private static void seed(DbClient client) {
        for (String sql : List.of(
                "DROP VIEW IF EXISTS plain_view", "DROP TABLE IF EXISTS plain", "DROP TABLE IF EXISTS history",
                "CREATE TABLE plain (id int primary key, body text)",
                "INSERT INTO plain VALUES (1, 'one'), (2, 'two')",
                "CREATE VIEW plain_view AS SELECT * FROM plain",
                "CREATE TABLE history (id int primary key, body text) WITH SYSTEM VERSIONING",
                "CREATE TEMPORARY TABLE scratch (id int primary key, note text)")) {
            assertThat(client.runConsole(sql + ";", 10).get(0).error()).as(sql).isNull();
        }
    }

    /**
     * The law a new kind must pass before the tree shows it: what is
     * listed opens. MariaDB's driver offers {@code LOCAL TEMPORARY} and
     * lists a temporary table under it, with no columns (measured for
     * 3.13.3), so that kind is not asked for and the table is not listed.
     */
    @Test
    @DisplayName("live: every table the tree lists opens its columns, and a temporary table is not listed")
    void whatTheTreeListsOpens() {
        try (DbClient client = client()) {
            assertThat(client.open()).as("the server answers").isNull();
            seed(client);

            List<TableInfo> listed = client.listTables();
            listed.forEach(t -> System.out.println("[live] " + t.name() + " = " + t.type()));

            assertThat(listed).extracting(TableInfo::name, TableInfo::type).containsExactly(
                    org.assertj.core.groups.Tuple.tuple("history", "TABLE"),
                    org.assertj.core.groups.Tuple.tuple("plain", "TABLE"),
                    org.assertj.core.groups.Tuple.tuple("plain_view", "VIEW"));
            for (TableInfo t : listed) {
                assertThat(client.columns(t)).as("%s opens: its columns are read", t.name()).isNotEmpty();
            }
            assertThat(client.columns(new TableInfo("nmox_live", "", "scratch", "LOCAL TEMPORARY")))
                    .as("the reason LOCAL TEMPORARY stays out; if this starts failing, the kind can come in")
                    .isEmpty();
        }
    }

    /**
     * Holds what is true in both modes: one row, no second statement.
     * It does NOT hold the stored value under NO_BACKSLASH_ESCAPES, where
     * the doubled backslash is kept as two (debt ledger 145).
     */
    @Test
    @DisplayName("live: a typed value with a backslash edits one row and runs nothing else, in either backslash mode")
    void aBackslashValueNeverBreaksOut() {
        for (String mode : List.of("", "NO_BACKSLASH_ESCAPES")) {
            try (DbClient client = client()) {
                assertThat(client.open()).isNull();
                seed(client);
                TableInfo plain = new TableInfo("nmox_live", "", "plain", "TABLE");
                List<ColumnInfo> columns = client.columns(plain);
                assertThat(client.runConsole("SET SESSION sql_mode = '" + mode + "';", 10).get(0).error()).isNull();
                for (String typed : List.of("C:\\", "x\\'; DELETE FROM plain WHERE id = 2; --")) {
                    String sql = UpdateBuilder.update(DbEngine.MARIADB, plain, columns, List.of("id", "body"),
                            List.of("1", "one"), Map.of(1, typed));

                    List<QueryResult> ran = client.runConsole(sql, 10);

                    assertThat(ran).as("[%s] one statement reached the server", mode).hasSize(1);
                    assertThat(ran.get(0).error()).as(mode).isNull();
                    assertThat(ran.get(0).updateCount()).as("[%s] one row, the WHERE held", mode).isEqualTo(1);
                    List<List<String>> rows = client.runConsole("SELECT id, body FROM plain ORDER BY id;", 10)
                            .get(0).rows();
                    System.out.println("[live] mode=" + mode + " typed=" + typed + " stored=" + rows.get(0).get(1));
                    assertThat(rows).as("[%s] row 2 is untouched", mode).hasSize(2).contains(List.of("2", "two"));
                    if (mode.isEmpty()) {
                        assertThat(rows.get(0)).as("the default mode stores the value as typed")
                                .containsExactly("1", typed);
                    }
                }
            }
        }
    }
}
