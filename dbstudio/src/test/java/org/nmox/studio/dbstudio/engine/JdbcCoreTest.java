package org.nmox.studio.dbstudio.engine;

import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.nmox.studio.dbstudio.model.ColumnInfo;
import org.nmox.studio.dbstudio.model.TableInfo;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Pins the extraction seam directly: JdbcCore working on a plain
 * {@code java.sql.Connection} it did not open — exactly the shape
 * {@link ServicesBackend} hands it (a connection owned by someone
 * else). The full behavioral surface stays pinned by
 * {@link DbClientSqliteTest}, which now exercises the same code through
 * DbClient.
 */
class JdbcCoreTest {

    @Test
    @DisplayName("Script, tables and columns all work on a borrowed Connection")
    void coreWorksOnABorrowedConnection(@TempDir Path dir) throws SQLException {
        try (Connection borrowed = DriverManager.getConnection(
                "jdbc:sqlite:" + dir.resolve("core.db"))) {
            JdbcCore.CancelHook hook = new JdbcCore.CancelHook();
            hook.cancel(); // idle cancel is a harmless no-op

            List<QueryResult> results = JdbcCore.runStatements(borrowed,
                    SqlSplitter.split("""
                            CREATE TABLE books (id INTEGER PRIMARY KEY, title TEXT NOT NULL);
                            INSERT INTO books (title) VALUES ('dune');
                            INSERT INTO no_such_table VALUES (1);
                            SELECT id, title FROM books;
                            """), 10, hook);

            assertThat(results).hasSize(4);
            assertThat(results.get(0).error()).isNull();
            assertThat(results.get(1).updateCount()).isEqualTo(1);
            assertThat(results.get(2).isError()).as("error-and-continue").isTrue();
            QueryResult select = results.get(3);
            assertThat(select.columnNames()).containsExactly("id", "title");
            assertThat(select.rows()).containsExactly(List.of("1", "dune"));

            List<TableInfo> tables = JdbcCore.listTables(borrowed, null, null, "borrowed");
            assertThat(tables).extracting(TableInfo::name).contains("books");

            TableInfo books = tables.stream()
                    .filter(t -> t.name().equals("books")).findFirst().orElseThrow();
            List<ColumnInfo> columns = JdbcCore.columns(borrowed, books);
            assertThat(columns).extracting(ColumnInfo::name).containsExactly("id", "title");
            assertThat(columns.get(0).primaryKey()).isTrue();
            assertThat(columns.get(1).nullable()).isFalse();

            // JdbcCore never closed the connection it was lent
            assertThat(borrowed.isClosed()).isFalse();
        }
    }

    @Test
    @DisplayName("the table's storage engine is read from the line that closes the column list, not from a comment or a partition")
    void theDdlNamesTheTablesEngine() {
        // as MariaDB 11.8 and MySQL 8.4 print SHOW CREATE TABLE
        assertThat(JdbcCore.ddlEngine("CREATE TABLE `m` (\n  `id` int(11) DEFAULT NULL,\n  `v` varchar(10) DEFAULT NULL\n"
                + ") ENGINE=MyISAM DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci")).isEqualTo("MyISAM");
        assertThat(JdbcCore.ddlEngine("CREATE TEMPORARY TABLE `scratch` (\n  `id` int NOT NULL,\n  PRIMARY KEY (`id`)\n"
                + ") ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci")).isEqualTo("InnoDB");
        assertThat(JdbcCore.ddlEngine("CREATE TABLE `c` (\n"
                + "  `note` text DEFAULT NULL COMMENT ') ENGINE=MyISAM'\n"
                + ") ENGINE=Aria AUTO_INCREMENT=7 DEFAULT CHARSET=latin1 COMMENT='ENGINE=InnoDB'"))
                .as("a comment that quotes an engine is not the table's").isEqualTo("Aria");
        assertThat(JdbcCore.ddlEngine("CREATE TABLE `p` (\n  `id` int(11) NOT NULL\n"
                + ") ENGINE=MEMORY DEFAULT CHARSET=latin1\n"
                + " PARTITION BY RANGE (`id`)\n(PARTITION `p0` VALUES LESS THAN (10) ENGINE = InnoDB,\n"
                + " PARTITION `p1` VALUES LESS THAN MAXVALUE ENGINE = InnoDB)"))
                .as("the table's own line, not a partition's").isEqualTo("MEMORY");
        assertThat(JdbcCore.ddlEngine("CREATE VIEW `v` AS select 1 AS `one`")).isNull();
        assertThat(JdbcCore.ddlEngine(null)).isNull();
    }

    @Test
    @DisplayName("on a database that is not MySQL, the questions only MySQL answers come back as \"would not say\", never as a throw")
    void theMySqlQuestionsAreQuietElsewhere(@TempDir Path dir) throws SQLException {
        try (Connection c = DriverManager.getConnection("jdbc:sqlite:" + dir.resolve("quiet.db"))) {
            assertThat(JdbcCore.engineWithoutTransactions(c, new TableInfo("", "", "t", "TABLE"))).isNull();
            assertThat(JdbcCore.incompleteRollback(c)).isNull();
            assertThat(c.getAutoCommit()).isTrue();
        }
    }

    @Test
    @DisplayName("A huge cell is truncated with an honest marker — never fully materialized (ledger 54 M4)")
    void oversizedCellIsCapped(@TempDir Path dir) throws SQLException {
        try (Connection c = DriverManager.getConnection(
                "jdbc:sqlite:" + dir.resolve("big.db"))) {
            JdbcCore.CancelHook hook = new JdbcCore.CancelHook();
            int huge = JdbcCore.MAX_CELL_CHARS * 3;
            JdbcCore.runStatements(c,
                    SqlSplitter.split("CREATE TABLE big (id INTEGER, blobtext TEXT);"),
                    10, hook);
            // one row whose text cell is 3x the ceiling
            try (var st = c.prepareStatement("INSERT INTO big VALUES (1, ?)")) {
                st.setString(1, "z".repeat(huge));
                st.executeUpdate();
            }
            QueryResult r = JdbcCore.runStatements(c,
                    SqlSplitter.split("SELECT blobtext FROM big;"), 10, hook).get(0);
            String cell = r.rows().get(0).get(0);
            assertThat(cell)
                    .hasSizeLessThan(huge)
                    .startsWith("zzz")
                    .contains("truncated");
            assertThat(cell).hasSizeLessThanOrEqualTo(
                    JdbcCore.MAX_CELL_CHARS + 40); // prefix + short marker
        }
    }
}
