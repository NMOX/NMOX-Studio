package org.nmox.studio.dbstudio.engine;

import java.util.Arrays;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.nmox.studio.dbstudio.model.ColumnInfo;
import org.nmox.studio.dbstudio.model.DbEngine;
import org.nmox.studio.dbstudio.model.TableInfo;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * What 3.13.4 changed in the statement an in-grid edit writes: how a
 * MySQL or MariaDB value that holds a backslash is written when the
 * session is not known to be in the default mode, and which table the
 * statement names. {@link UpdateBuilderTest} holds everything older.
 * The same decisions are held against real servers by
 * {@code MariaDbLiveTest}, {@code MySqlLiveTest} and
 * {@code PostgresLiveTest}.
 */
class UpdateBuilderTargetTest {

    private static final TableInfo USERS = new TableInfo("", "", "users", "TABLE");
    private static final List<String> GRID = List.of("id", "name", "bio");
    private static final List<String> ROW = Arrays.asList("7", "Ann", "hi");

    private static List<ColumnInfo> columns() {
        return List.of(
                new ColumnInfo("id", "INTEGER", 10, false, true),
                new ColumnInfo("name", "VARCHAR", 255, true, false),
                new ColumnInfo("bio", "TEXT", 65535, true, false));
    }

    private static String edit(DbEngine engine, String typed, boolean backslashEscapes) {
        return UpdateBuilder.update(engine, USERS, columns(), GRID, ROW, Map.of(2, typed), backslashEscapes);
    }

    /**
     * Under NO_BACKSLASH_ESCAPES a backslash is an ordinary character, and
     * the doubled one the default mode needs was stored as two (measured on
     * MariaDB 11.8 for 3.13.3). The plain literal that mode wants is the one
     * that swallows the WHERE in the default mode, so neither is written:
     * the value is put together with no backslash inside any literal.
     */
    @Test
    @DisplayName("MySQL, MariaDB without backslash escapes: the value is written with no backslash in any literal")
    void withoutBackslashEscapes() {
        for (DbEngine engine : List.of(DbEngine.MYSQL, DbEngine.MARIADB)) {
            assertThat(edit(engine, "C:\\", false)).isEqualTo(
                    "UPDATE `users` SET `bio` = CONCAT('C:', CHAR(92 USING utf8mb4)) WHERE `id` = 7;");
            assertThat(edit(engine, "C:\\Users\\ann", false)).contains(
                    "`bio` = CONCAT('C:', CHAR(92 USING utf8mb4), 'Users', CHAR(92 USING utf8mb4), 'ann') WHERE");
            assertThat(edit(engine, "\\\\", false)).as("two backslashes and nothing else").contains(
                    "`bio` = CONCAT(CHAR(92 USING utf8mb4), CHAR(92 USING utf8mb4)) WHERE");
            assertThat(edit(engine, "\\tail", false)).as("nothing before the first one").contains(
                    "`bio` = CONCAT(CHAR(92 USING utf8mb4), 'tail') WHERE");

            String hostile = edit(engine, "x\\'; DELETE FROM users; --", false);
            assertThat(hostile).isEqualTo("UPDATE `users` SET `bio` = "
                    + "CONCAT('x', CHAR(92 USING utf8mb4), '''; DELETE FROM users; --') WHERE `id` = 7;");
            assertThat(hostile).as("no backslash reaches the server inside a literal").doesNotContain("\\");
        }
    }

    @Test
    @DisplayName("A value with no backslash is the literal it always was, in either mode")
    void aPlainValueIsUntouched() {
        for (DbEngine engine : List.of(DbEngine.MYSQL, DbEngine.MARIADB)) {
            for (boolean escapes : new boolean[]{true, false}) {
                assertThat(edit(engine, "it's plain", escapes))
                        .isEqualTo("UPDATE `users` SET `bio` = 'it''s plain' WHERE `id` = 7;");
            }
        }
    }

    @Test
    @DisplayName("The default mode still doubles the backslash, and the short form of update means the default mode")
    void theDefaultModeIsUnchanged() {
        for (DbEngine engine : List.of(DbEngine.MYSQL, DbEngine.MARIADB)) {
            assertThat(edit(engine, "C:\\", true))
                    .isEqualTo("UPDATE `users` SET `bio` = 'C:\\\\' WHERE `id` = 7;");
            assertThat(UpdateBuilder.update(engine, USERS, columns(), GRID, ROW, Map.of(2, "C:\\")))
                    .isEqualTo(edit(engine, "C:\\", true));
        }
    }

    @Test
    @DisplayName("The key in the WHERE is written the same way as the value")
    void theKeyIsWrittenTheSameWay() {
        TableInfo paths = new TableInfo("", "", "paths", "TABLE");
        List<ColumnInfo> keyed = List.of(new ColumnInfo("path", "VARCHAR", 200, false, true),
                new ColumnInfo("note", "TEXT", 0, true, false));

        assertThat(UpdateBuilder.update(DbEngine.MARIADB, paths, keyed, List.of("path", "note"),
                List.of("C:\\tmp", "old"), Map.of(1, "new"), false)).isEqualTo(
                "UPDATE `paths` SET `note` = 'new' WHERE `path` = CONCAT('C:', CHAR(92 USING utf8mb4), 'tmp');");
        assertThat(UpdateBuilder.update(DbEngine.MARIADB, paths, keyed, List.of("path", "note"),
                List.of("C:\\tmp", "old"), Map.of(1, "new"), true)).isEqualTo(
                "UPDATE `paths` SET `note` = 'new' WHERE `path` = 'C:\\\\tmp';");
    }

    @Test
    @DisplayName("The backslash mode changes nothing for PostgreSQL or SQLite")
    void theModeBelongsToMySqlAndMariaDb() {
        for (DbEngine engine : List.of(DbEngine.POSTGRES, DbEngine.SQLITE)) {
            assertThat(edit(engine, "a\\b", false)).as(engine.name()).isEqualTo(edit(engine, "a\\b", true));
        }
        assertThat(edit(DbEngine.POSTGRES, "a\\b", false)).contains("E'a\\\\b'");
        assertThat(edit(DbEngine.SQLITE, "a\\b", false)).contains("'a\\b'");
    }

    /**
     * A bare {@code `users`} is resolved in the database the session is in
     * when Apply runs, which a USE in the console can have changed since the
     * grid loaded. The edit names the database the rows came from.
     */
    @Test
    @DisplayName("MySQL, MariaDB: the UPDATE names the database; PostgreSQL and SQLite name the schema")
    void theUpdateNamesWhereTheTableIs() {
        for (DbEngine engine : List.of(DbEngine.MYSQL, DbEngine.MARIADB)) {
            assertThat(UpdateBuilder.update(engine, new TableInfo("shop", "", "users", "TABLE"), columns(),
                    GRID, ROW, Map.of(1, "Bea")))
                    .isEqualTo("UPDATE `shop`.`users` SET `name` = 'Bea' WHERE `id` = 7;");
        }
        assertThat(UpdateBuilder.update(DbEngine.POSTGRES, new TableInfo("postgres", "pg_temp_3", "users", "TABLE"),
                columns(), GRID, ROW, Map.of(1, "Bea")))
                .as("PostgreSQL's catalog is the database the connection is already in")
                .isEqualTo("UPDATE \"pg_temp_3\".\"users\" SET \"name\" = 'Bea' WHERE \"id\" = 7;");
        assertThat(UpdateBuilder.update(DbEngine.SQLITE, new TableInfo("", "other", "users", "TABLE"),
                columns(), GRID, ROW, Map.of(1, "Bea")))
                .isEqualTo("UPDATE \"other\".\"users\" SET \"name\" = 'Bea' WHERE \"id\" = 7;");
    }

    @Test
    @DisplayName("editTarget: the database on MySQL and MariaDB when one is known, the schema elsewhere")
    void editTarget() {
        assertThat(SqlDialect.editTarget(DbEngine.MYSQL,
                new TableInfo("shop", "", "orders", "TABLE"))).isEqualTo("`shop`.`orders`");
        assertThat(SqlDialect.editTarget(DbEngine.MARIADB,
                new TableInfo("sh`op", "", "orders", "LOCAL TEMPORARY"))).isEqualTo("`sh``op`.`orders`");
        assertThat(SqlDialect.editTarget(DbEngine.MARIADB,
                new TableInfo("", "", "orders", "TABLE"))).as("no database known: the bare name")
                .isEqualTo("`orders`");
        assertThat(SqlDialect.editTarget(DbEngine.MARIADB,
                new TableInfo(null, "legacy", "orders", "TABLE"))).isEqualTo("`legacy`.`orders`");
        assertThat(SqlDialect.editTarget(DbEngine.POSTGRES,
                new TableInfo("postgres", "public", "users", "TABLE"))).isEqualTo("\"public\".\"users\"");
        assertThat(SqlDialect.editTarget(DbEngine.SQLITE,
                new TableInfo("", "", "beers", "TABLE"))).isEqualTo("\"beers\"");
    }

    @Test
    @DisplayName("PostgreSQL: the UPDATE addresses the row by the key column of exactly that name, and writes the column of exactly that name; a label that matches only without case is refused")
    void postgresNamesAreExact() {
        // the second review's PgCase: "ID" is the key, "id" is an ordinary column beside it
        List<ColumnInfo> twins = List.of(
                new ColumnInfo("ID", "int4", 10, false, true),
                new ColumnInfo("id", "int4", 10, true, false),
                new ColumnInfo("Note", "text", 0, true, false),
                new ColumnInfo("note", "text", 0, true, false));
        List<String> grid = List.of("ID", "id", "Note", "note");
        List<String> row = Arrays.asList("1", "2", "upper", "lower");

        assertThat(UpdateBuilder.update(DbEngine.POSTGRES, USERS, twins, grid, row, Map.of(3, "edited"), true))
                .as("the key is the cell under \"ID\", which holds 1; never the 2 under \"id\"")
                .isEqualTo("UPDATE \"users\" SET \"note\" = 'edited' WHERE \"ID\" = 1;");
        assertThat(UpdateBuilder.update(DbEngine.POSTGRES, USERS, twins, grid, row, Map.of(2, "edited"), true))
                .isEqualTo("UPDATE \"users\" SET \"Note\" = 'edited' WHERE \"ID\" = 1;");
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> UpdateBuilder.update(DbEngine.POSTGRES, USERS,
                columns(), List.of("ID", "name", "bio"), ROW, Map.of(2, "x"), true))
                .as("the key column id is not in a grid that shows \"ID\"")
                .isInstanceOf(IllegalArgumentException.class);
        assertThat(UpdateBuilder.update(DbEngine.MARIADB, USERS, columns(), List.of("ID", "name", "bio"), ROW,
                Map.of(2, "x"), true)).as("MariaDB's column names have no case")
                .isEqualTo("UPDATE `users` SET `bio` = 'x' WHERE `id` = 7;");
    }

    @Test
    @DisplayName("An edit session carries the mode it was armed with into its statements")
    void theSessionCarriesTheMode() {
        QueryResult grid = new QueryResult(GRID, List.of(ROW), 1, -1, false, 1, null, "SELECT * FROM users");
        for (boolean escapes : new boolean[]{true, false}) {
            EditSession session = new EditSession(grid, USERS, columns(), escapes);
            session.edit(0, 2, "C:\\");

            assertThat(session.statements(DbEngine.MARIADB)).containsExactly(edit(DbEngine.MARIADB, "C:\\", escapes));
        }
        EditSession older = new EditSession(grid, USERS, columns());
        older.edit(0, 2, "C:\\");
        assertThat(older.statements(DbEngine.MARIADB)).as("the three-argument session is the default mode")
                .containsExactly(edit(DbEngine.MARIADB, "C:\\", true));
    }
}
