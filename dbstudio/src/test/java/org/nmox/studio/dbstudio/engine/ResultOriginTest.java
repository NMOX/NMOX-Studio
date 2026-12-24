package org.nmox.studio.dbstudio.engine;

import java.lang.reflect.Proxy;
import java.nio.file.Path;
import java.sql.ResultSetMetaData;
import java.sql.SQLException;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.nmox.studio.dbstudio.model.ColumnInfo;
import org.nmox.studio.dbstudio.model.ConnectionSpec;
import org.nmox.studio.dbstudio.model.DbEngine;
import org.nmox.studio.dbstudio.model.TableInfo;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Where a result's rows came from, and the metadata of exactly that
 * table (3.13.4). The shapes below are the bundled drivers' own answers,
 * copied from runs against PostgreSQL 16, MariaDB 11.8 and MySQL 8.4 on
 * 2026-12-20; SQLite is the real driver. The live tests hold the same
 * against the servers.
 */
class ResultOriginTest {

    /** What pgJDBC adds to the standard interface, and where it keeps the schema. */
    public interface PgLike extends ResultSetMetaData {
        String getBaseSchemaName(int column) throws SQLException;
    }

    /** One column as a driver describes it: catalog, standard schema, base schema, table, type name. */
    private record Col(String catalog, String schema, String baseSchema, String table, String type) {
        Col(String catalog, String schema, String baseSchema, String table) {
            this(catalog, schema, baseSchema, table, "int4");
        }
    }

    @Test
    @DisplayName("the columns the driver calls approximate numbers are kept by position, which is how a domain over float8 is known")
    void approximateColumnsAreKept() throws SQLException {
        assertThat(JdbcCore.origin(metadata(PgLike.class, new Col("", "", "public", "t", "numeric"),
                new Col("", "", "public", "t", "float8"), new Col("", "", "", "", "float8"),
                new Col("", "", "public", "t", null))))
                .isEqualTo(new TableOrigin("", "public", "t", List.of(2), List.of(1, 2)));
    }

    private static ResultSetMetaData metadata(Class<? extends ResultSetMetaData> face, Col... columns) {
        return (ResultSetMetaData) Proxy.newProxyInstance(ResultOriginTest.class.getClassLoader(),
                new Class<?>[]{face}, (proxy, method, args) -> switch (method.getName()) {
                    case "getColumnCount" -> columns.length;
                    case "getCatalogName" -> columns[(Integer) args[0] - 1].catalog();
                    case "getSchemaName" -> columns[(Integer) args[0] - 1].schema();
                    case "getBaseSchemaName" -> columns[(Integer) args[0] - 1].baseSchema();
                    case "getTableName" -> columns[(Integer) args[0] - 1].table();
                    case "getColumnTypeName" -> columns[(Integer) args[0] - 1].type();
                    default -> throw new UnsupportedOperationException(method.getName());
                });
    }

    @Test
    @DisplayName("pgJDBC: the standard schema is empty, and the real one is read from getBaseSchemaName")
    void postgresSchemaComesFromTheDriversOwnMethod() throws SQLException {
        ResultSetMetaData tenant = metadata(PgLike.class,
                new Col("", "", "aaa_tenant", "acct"), new Col("", "", "aaa_tenant", "acct"));
        assertThat(JdbcCore.origin(tenant)).isEqualTo(new TableOrigin("", "aaa_tenant", "acct"));

        ResultSetMetaData temporary = metadata(PgLike.class, new Col("", "", "pg_temp_3", "acct"));
        assertThat(JdbcCore.origin(temporary)).isEqualTo(new TableOrigin("", "pg_temp_3", "acct"));
    }

    @Test
    @DisplayName("MariaDB Connector/J: the database is the catalog, against MariaDB and MySQL alike")
    void mySqlFamilyGivesTheDatabase() throws SQLException {
        ResultSetMetaData other = metadata(ResultSetMetaData.class,
                new Col("nmox_other", "", null, "acct"), new Col("nmox_other", "", null, "acct"));
        assertThat(JdbcCore.origin(other)).isEqualTo(new TableOrigin("nmox_other", "", "acct"));
    }

    @Test
    @DisplayName("A column that is an expression has no table and is passed over")
    void expressionsArePassedOver() throws SQLException {
        ResultSetMetaData mixed = metadata(PgLike.class, new Col("", "", "", ""),
                new Col("", "", "public", "acct"), new Col(null, null, null, null), new Col("", "", "public", "acct"));
        assertThat(JdbcCore.origin(mixed)).as("and their places in the grid are kept, counted from 0")
                .isEqualTo(new TableOrigin("", "public", "acct", List.of(0, 2)));
        assertThat(new TableOrigin("", "public", "acct", null).computed()).isEmpty();

        assertThat(JdbcCore.origin(metadata(PgLike.class, new Col("", "", "", ""), new Col("", "", "", " "))))
                .as("nothing but expressions").isNull();
        assertThat(JdbcCore.origin(metadata(ResultSetMetaData.class))).as("no columns").isNull();
    }

    @Test
    @DisplayName("Columns from two tables, two schemas or two databases name no single table")
    void twoSourcesAreNoOrigin() throws SQLException {
        assertThat(JdbcCore.origin(metadata(PgLike.class,
                new Col("", "", "public", "acct"), new Col("", "", "public", "orders")))).isNull();
        assertThat(JdbcCore.origin(metadata(PgLike.class,
                new Col("", "", "public", "acct"), new Col("", "", "aaa_tenant", "acct")))).isNull();
        assertThat(JdbcCore.origin(metadata(ResultSetMetaData.class,
                new Col("nmox_live", "", null, "acct"), new Col("nmox_other", "", null, "acct")))).isNull();
    }

    @Test
    @DisplayName("A driver that fills the standard schema is believed, and one with neither gives an empty schema")
    void theStandardSchemaIsUsedWhenGiven() throws SQLException {
        assertThat(JdbcCore.origin(metadata(PgLike.class, new Col("db", "app", "ignored", "t"))))
                .isEqualTo(new TableOrigin("db", "app", "t"));
        assertThat(JdbcCore.origin(metadata(ResultSetMetaData.class, new Col("", "", null, "t"))))
                .as("sqlite-jdbc's shape: a table name and nothing else")
                .isEqualTo(new TableOrigin("", "", "t"));
    }

    // ---- the real SQLite driver ---------------------------------------

    private static DbClient sqlite(Path file) {
        return new DbClient(new ConnectionSpec(UUID.randomUUID().toString(), "test db",
                DbEngine.SQLITE, "", -1, "", "", file.toString()), null);
    }

    @Test
    @DisplayName("SQLite: a result carries the table it came from; a join and a bare expression carry none")
    void sqliteResultsCarryTheirTable(@TempDir Path dir) {
        try (DbClient client = sqlite(dir.resolve("origin.db"))) {
            client.runScript("""
                    CREATE TABLE acct (id INTEGER PRIMARY KEY, body TEXT);
                    CREATE TABLE orders (id INTEGER PRIMARY KEY, acct_id INTEGER);
                    INSERT INTO acct VALUES (1, 'one');
                    """, 10);

            assertThat(client.runScript("SELECT id, upper(body) AS shout FROM acct a;", 10).get(0).origin())
                    .as("the second column is computed").isEqualTo(new TableOrigin("", "", "acct", List.of(1)));
            assertThat(client.runScript("SELECT id, body FROM acct;", 10).get(0).origin())
                    .isEqualTo(new TableOrigin("", "", "acct"));
            assertThat(client.runScript("SELECT * FROM acct JOIN orders ON orders.acct_id = acct.id;", 10)
                    .get(0).origin()).isNull();
            assertThat(client.runScript("SELECT 1 AS one;", 10).get(0).origin()).isNull();
            assertThat(client.runScript("UPDATE acct SET body = 'x';", 10).get(0).origin()).isNull();
        }
    }

    /**
     * Measured before 3.13.4: sqlite-jdbc ignores the schema, so the gate
     * read {@code main.acct}'s key ({@code id}) for {@code other.acct},
     * which has none and holds two rows with the same {@code id}. One cell
     * edited, both rows rewritten.
     */
    @Test
    @DisplayName("SQLite: a table in an attached database is described by its own columns and key")
    void anAttachedTableIsDescribedAsItself(@TempDir Path dir) {
        try (DbClient client = sqlite(dir.resolve("main.db"))) {
            client.runScript("CREATE TABLE acct (id INTEGER PRIMARY KEY, body TEXT);"
                    + " INSERT INTO acct VALUES (1, 'main row');"
                    + " ATTACH '" + dir.resolve("other.db") + "' AS other;"
                    + " CREATE TABLE other.acct (code TEXT, id INTEGER, body TEXT NOT NULL);"
                    + " INSERT INTO other.acct VALUES ('a', 1, 'other row a'), ('b', 1, 'other row b');"
                    + " CREATE TABLE other.keyed (code TEXT PRIMARY KEY, id INTEGER, body TEXT);"
                    + " INSERT INTO other.keyed VALUES ('a', 1, 'keyed a'), ('b', 1, 'keyed b');", 10);
            List<TableInfo> listed = client.listTables();

            assertThat(client.columns(new TableInfo("", "other", "acct", "TABLE")))
                    .as("three columns, none of them a key: not main.acct's two")
                    .extracting(ColumnInfo::name, ColumnInfo::typeName, ColumnInfo::nullable, ColumnInfo::primaryKey)
                    .containsExactly(
                            org.assertj.core.groups.Tuple.tuple("code", "TEXT", true, false),
                            org.assertj.core.groups.Tuple.tuple("id", "INTEGER", true, false),
                            org.assertj.core.groups.Tuple.tuple("body", "TEXT", false, false));
            assertThat(client.columns(new TableInfo("", "main", "acct", "TABLE")))
                    .extracting(ColumnInfo::name, ColumnInfo::primaryKey).containsExactly(
                            org.assertj.core.groups.Tuple.tuple("id", true),
                            org.assertj.core.groups.Tuple.tuple("body", false));
            assertThat(client.columns(new TableInfo("", "nowhere", "acct", "TABLE")))
                    .as("a schema that is not attached has no such table").isEmpty();

            QueryResult grid = client.runScript("SELECT * FROM other.acct;", 10).get(0);
            EditGate.Decision keyless = EditGate.decide(DbEngine.SQLITE, DbEngine.Kind.SQL, grid, listed,
                    client::columns, client::backslashEscapes);
            assertThat(keyless.reason()).as("the table the rows came from has no key")
                    .isEqualTo("Read-only — no primary key on acct");

            QueryResult keyedGrid = client.runScript("SELECT * FROM other.keyed ORDER BY code;", 10).get(0);
            EditGate.Decision keyed = EditGate.decide(DbEngine.SQLITE, DbEngine.Kind.SQL, keyedGrid, listed,
                    client::columns, client::backslashEscapes);
            assertThat(keyed.editable()).isTrue();
            keyed.session().edit(0, 2, "EDITED");
            List<String> statements = keyed.session().statements(DbEngine.SQLITE);
            assertThat(statements).containsExactly(
                    "UPDATE \"other\".\"keyed\" SET \"body\" = 'EDITED' WHERE \"code\" = 'a';");
            assertThat(client.runScript(statements.get(0), 10).get(0).updateCount())
                    .as("one cell edited, one row written").isEqualTo(1);
            assertThat(client.runScript("SELECT code, body FROM other.keyed ORDER BY code;", 10).get(0).rows())
                    .containsExactly(List.of("a", "EDITED"), List.of("b", "keyed b"));
        }
    }

    @Test
    @DisplayName("SQLite: a temporary table that hides a real one is the table a bare name describes")
    void aTemporaryTableHidesTheRealOne(@TempDir Path dir) {
        try (DbClient client = sqlite(dir.resolve("shadow.db"))) {
            client.runScript("""
                    CREATE TABLE acct (id INTEGER PRIMARY KEY, body TEXT);
                    INSERT INTO acct VALUES (1, 'main row');
                    """, 10);
            List<TableInfo> listed = client.listTables();
            client.runScript("""
                    CREATE TEMP TABLE acct (code TEXT, id INTEGER, body TEXT);
                    INSERT INTO acct VALUES ('a', 1, 'temp row a'), ('b', 1, 'temp row b');
                    """, 10);

            QueryResult grid = client.runScript("SELECT * FROM acct;", 10).get(0);
            assertThat(grid.rows()).as("a query on the bare name reads the temporary table").hasSize(2);
            assertThat(EditGate.decide(DbEngine.SQLITE, DbEngine.Kind.SQL, grid, listed,
                    client::columns, client::backslashEscapes).reason())
                    .as("and the gate describes that table, which has no key")
                    .isEqualTo("Read-only — no primary key on acct");

            QueryResult real = client.runScript("SELECT * FROM main.acct;", 10).get(0);
            EditGate.Decision decision = EditGate.decide(DbEngine.SQLITE, DbEngine.Kind.SQL, real, listed,
                    client::columns, client::backslashEscapes);
            assertThat(decision.editable()).as("named with its schema, the real table is itself again").isTrue();
            decision.session().edit(0, 1, "EDITED");
            assertThat(decision.session().statements(DbEngine.SQLITE)).containsExactly(
                    "UPDATE \"main\".\"acct\" SET \"body\" = 'EDITED' WHERE \"id\" = 1;");
        }
    }

    @Test
    @DisplayName("SQLite: a table with an underscore in its name is described by its own columns only")
    void anUnderscoreIsNotAWildcard(@TempDir Path dir) {
        try (DbClient client = sqlite(dir.resolve("underscore.db"))) {
            client.runScript("""
                    CREATE TABLE a_b (id INTEGER PRIMARY KEY, body TEXT);
                    CREATE TABLE a1b (id TEXT, other INTEGER);
                    CREATE TABLE "a%b" (pct INTEGER PRIMARY KEY);
                    """, 10);

            assertThat(client.columns(new TableInfo("", "", "a_b", "TABLE")))
                    .extracting(ColumnInfo::name, ColumnInfo::primaryKey).containsExactly(
                            org.assertj.core.groups.Tuple.tuple("id", true),
                            org.assertj.core.groups.Tuple.tuple("body", false));
            assertThat(client.columns(new TableInfo("", "", "a%b", "TABLE")))
                    .extracting(ColumnInfo::name).containsExactly("pct");
            assertThat(client.columns(new TableInfo("", "", "a1b", "TABLE")))
                    .extracting(ColumnInfo::name).containsExactly("id", "other");
        }
    }

    @Test
    @DisplayName("A name becomes a pattern that matches only itself, with the driver's own escape")
    void literalPatterns() {
        assertThat(JdbcCore.literalPattern("\\", "a_b")).isEqualTo("a\\_b");
        assertThat(JdbcCore.literalPattern("\\", "100%_done")).isEqualTo("100\\%\\_done");
        assertThat(JdbcCore.literalPattern("\\", "back\\slash")).as("the escape itself is escaped")
                .isEqualTo("back\\\\slash");
        assertThat(JdbcCore.literalPattern("\\", "plain")).isEqualTo("plain");
        assertThat(JdbcCore.literalPattern("!!", "a_b!!c")).as("an escape of two characters")
                .isEqualTo("a!!_b!!!!c");
        assertThat(JdbcCore.literalPattern("\\", null)).as("no schema stays no schema").isNull();
        assertThat(JdbcCore.literalPattern("", "a_b")).as("a driver with no escape is given the name").isEqualTo("a_b");
        assertThat(JdbcCore.literalPattern((String) null, "a_b")).isEqualTo("a_b");
    }

    // ---- the pure pieces of the MySQL and MariaDB route ----------------

    @Test
    @DisplayName("SHOW COLUMNS rows become columns typed the way the driver types them")
    void shownColumns() {
        assertThat(JdbcCore.shownColumn("id", "int(11)", "NO", "PRI"))
                .isEqualTo(new ColumnInfo("id", "INT", 11, false, true));
        assertThat(JdbcCore.shownColumn("id", "int", "NO", "PRI")).as("MySQL 8 prints no width")
                .isEqualTo(new ColumnInfo("id", "INT", 0, false, true));
        assertThat(JdbcCore.shownColumn("n", "decimal(10,2)", "NO", ""))
                .isEqualTo(new ColumnInfo("n", "DECIMAL", 10, false, false));
        assertThat(JdbcCore.shownColumn("qty", "int(10) unsigned", "YES", "MUL"))
                .isEqualTo(new ColumnInfo("qty", "INT UNSIGNED", 10, true, false));
        assertThat(JdbcCore.shownColumn("kind", "enum('a(b','c)d')", "YES", "UNI"))
                .as("the list of an enum can hold brackets").isEqualTo(new ColumnInfo("kind", "ENUM", 0, true, false));
        assertThat(JdbcCore.shownColumn("note", "text", "YES", null))
                .isEqualTo(new ColumnInfo("note", "TEXT", 0, true, false));
        assertThat(JdbcCore.shownColumn(null, null, null, null)).isEqualTo(new ColumnInfo("", "", 0, true, false));
        assertThat(JdbcCore.shownColumn("big", "varchar(99999999999999999999)", "YES", ""))
                .as("an absurd width does not overflow").extracting(ColumnInfo::typeName).isEqualTo("VARCHAR");
        for (ColumnInfo column : List.of(JdbcCore.shownColumn("id", "int(11)", "NO", "PRI"),
                JdbcCore.shownColumn("n", "decimal(10,2)", "NO", ""))) {
            assertThat(UpdateBuilder.render(DbEngine.MARIADB, column, "42"))
                    .as("%s is written bare, as a number", column.typeName()).isEqualTo("42");
        }
    }

    @Test
    @DisplayName("The server's DDL says when a name is a temporary table")
    void temporaryDdl() {
        assertThat(JdbcCore.isTemporaryDdl("CREATE TEMPORARY TABLE `acct` (\n  `id` int(11) DEFAULT NULL\n)")).isTrue();
        assertThat(JdbcCore.isTemporaryDdl("  create temporary table `acct` (`id` int)")).isTrue();
        assertThat(JdbcCore.isTemporaryDdl("CREATE TABLE `acct` (`id` int)")).isFalse();
        assertThat(JdbcCore.isTemporaryDdl("CREATE ALGORITHM=UNDEFINED VIEW `v` AS select 1")).isFalse();
        assertThat(JdbcCore.isTemporaryDdl(null)).isFalse();
    }

    @Test
    @DisplayName("sql_mode: NO_BACKSLASH_ESCAPES among the modes means no; a mode that was not read means no")
    void backslashModeFromText() {
        assertThat(JdbcCore.backslashEscapes("")).as("no modes at all is the default").isTrue();
        assertThat(JdbcCore.backslashEscapes("IGNORE_SPACE,STRICT_TRANS_TABLES,NO_ENGINE_SUBSTITUTION")).isTrue();
        assertThat(JdbcCore.backslashEscapes("NO_BACKSLASH_ESCAPES")).isFalse();
        assertThat(JdbcCore.backslashEscapes("STRICT_TRANS_TABLES, no_backslash_escapes ,ANSI")).isFalse();
        assertThat(JdbcCore.backslashEscapes((String) null)).isFalse();
        assertThat(JdbcCore.backslashEscapes("XNO_BACKSLASH_ESCAPES_Y")).as("a whole word, not a part").isTrue();
    }

    @Test
    @DisplayName("SQLite has no such mode to read: the answer is no, and nothing throws")
    void aServerThatWillNotSay(@TempDir Path dir) {
        try (DbClient client = sqlite(dir.resolve("mode.db"))) {
            assertThat(client.backslashEscapes()).isFalse();
        }
    }
}
