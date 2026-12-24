package org.nmox.studio.dbstudio.engine;

import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.nmox.studio.dbstudio.model.ColumnInfo;
import org.nmox.studio.dbstudio.model.DbEngine;
import org.nmox.studio.dbstudio.model.TableInfo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * The in-grid edit builder is the one class that writes SQL the user
 * never sees before it runs — every rendering rule and every refusal
 * is pinned here. A wrong WHERE clause is data loss; the refusal cases
 * matter as much as the happy paths.
 */
class UpdateBuilderTest {

    private static final TableInfo USERS = new TableInfo("", "", "users", "TABLE");

    private static List<ColumnInfo> usersColumns() {
        return List.of(
                new ColumnInfo("id", "INTEGER", 10, false, true),
                new ColumnInfo("name", "VARCHAR", 255, true, false),
                new ColumnInfo("age", "INT", 10, true, false),
                new ColumnInfo("active", "BOOLEAN", 1, true, false),
                new ColumnInfo("bio", "TEXT", 65535, true, false));
    }

    private static final List<String> GRID = List.of("id", "name", "age", "active", "bio");

    private static List<String> row(String... cells) {
        return Arrays.asList(cells);
    }

    // ---- the happy path, both quoting families -----------------------

    @Test
    @DisplayName("MySQL edit: backtick identifiers, string quoted, PK bare in WHERE")
    void mysqlSingleEdit() {
        String sql = UpdateBuilder.update(DbEngine.MYSQL, USERS, usersColumns(), GRID,
                row("7", "Ann", "30", "1", "hi"), Map.of(1, "Bob"));

        assertThat(sql).isEqualTo("UPDATE `users` SET `name` = 'Bob' WHERE `id` = 7;");
    }

    @Test
    @DisplayName("MariaDB rides the same backtick dialect as MySQL")
    void mariadbMatchesMysql() {
        String sql = UpdateBuilder.update(DbEngine.MARIADB, USERS, usersColumns(), GRID,
                row("7", "Ann", "30", "1", "hi"), Map.of(1, "Bob"));

        assertThat(sql).isEqualTo("UPDATE `users` SET `name` = 'Bob' WHERE `id` = 7;");
    }

    @Test
    @DisplayName("PostgreSQL and SQLite quote with the SQL-standard double quote")
    void doubleQuoteFamily() {
        String postgres = UpdateBuilder.update(DbEngine.POSTGRES, USERS, usersColumns(), GRID,
                row("7", "Ann", "30", "1", "hi"), Map.of(1, "Bob"));
        String sqlite = UpdateBuilder.update(DbEngine.SQLITE, USERS, usersColumns(), GRID,
                row("7", "Ann", "30", "1", "hi"), Map.of(1, "Bob"));

        assertThat(postgres)
                .isEqualTo("UPDATE \"users\" SET \"name\" = 'Bob' WHERE \"id\" = 7;");
        assertThat(sqlite).isEqualTo(postgres);
    }

    @Test
    @DisplayName("A schema-qualified table quotes both parts")
    void schemaQualifiedTable() {
        TableInfo shopUsers = new TableInfo("", "shop", "users", "TABLE");

        String sql = UpdateBuilder.update(DbEngine.POSTGRES, shopUsers, usersColumns(), GRID,
                row("7", "Ann", "30", "1", "hi"), Map.of(1, "Bob"));

        assertThat(sql).startsWith("UPDATE \"shop\".\"users\" SET ");
    }

    @Test
    @DisplayName("Composite PK: WHERE carries EVERY key column, original values, AND-joined")
    void compositePrimaryKey() {
        TableInfo items = new TableInfo("", "", "order_items", "TABLE");
        List<ColumnInfo> columns = List.of(
                new ColumnInfo("order_id", "INT", 10, false, true),
                new ColumnInfo("line_no", "INT", 10, false, true),
                new ColumnInfo("qty", "INT", 10, true, false));

        String sql = UpdateBuilder.update(DbEngine.MYSQL, items, columns,
                List.of("order_id", "line_no", "qty"), row("5", "2", "1"), Map.of(2, "3"));

        assertThat(sql).isEqualTo("UPDATE `order_items` SET `qty` = 3"
                + " WHERE `order_id` = 5 AND `line_no` = 2;");
    }

    @Test
    @DisplayName("Multiple edits render in grid order regardless of map iteration order")
    void multipleEditsInGridOrder() {
        Map<Integer, String> edits = new HashMap<>();
        edits.put(4, "new bio");
        edits.put(1, "Bob");

        String sql = UpdateBuilder.update(DbEngine.MYSQL, USERS, usersColumns(), GRID,
                row("7", "Ann", "30", "1", "hi"), edits);

        assertThat(sql).isEqualTo("UPDATE `users` SET `name` = 'Bob', `bio` = 'new bio'"
                + " WHERE `id` = 7;");
    }

    @Test
    @DisplayName("WHERE uses the ORIGINAL row values — never the edited ones")
    void whereUsesOriginalValues() {
        // the PK is not edited here, but the edited cell's original ("Ann")
        // must appear nowhere: only the new value and the original key
        String sql = UpdateBuilder.update(DbEngine.MYSQL, USERS, usersColumns(), GRID,
                row("7", "Ann", "30", "1", "hi"), Map.of(1, "Bob"));

        assertThat(sql).doesNotContain("Ann");
        assertThat(sql).contains("WHERE `id` = 7");
    }

    @Test
    @DisplayName("Grid labels match table columns without case where the engine does (MySQL labels a column as the query spelled it), and exactly on PostgreSQL, whose labels are the stored names")
    void caseInsensitiveColumnMatching() {
        String sql = UpdateBuilder.update(DbEngine.MYSQL, USERS, usersColumns(),
                List.of("ID", "NAME"), row("7", "Ann"), Map.of(1, "Bob"));

        // the statement uses the METADATA's spelling, not the grid label's
        assertThat(sql).isEqualTo("UPDATE `users` SET `name` = 'Bob' WHERE `id` = 7;");

        // PostgreSQL folds an unquoted name before it labels the column, so a
        // label that differs by case is another column ("ID" beside "id")
        assertThat(UpdateBuilder.update(DbEngine.POSTGRES, USERS, usersColumns(),
                List.of("id", "name"), row("7", "Ann"), Map.of(1, "Bob")))
                .isEqualTo("UPDATE \"users\" SET \"name\" = 'Bob' WHERE \"id\" = 7;");
        assertThatThrownBy(() -> UpdateBuilder.update(DbEngine.POSTGRES, USERS, usersColumns(),
                List.of("ID", "NAME"), row("7", "Ann"), Map.of(1, "Bob")))
                .isInstanceOf(IllegalArgumentException.class);
    }

    // ---- value rendering by type -------------------------------------

    @Test
    @DisplayName("Numeric columns render bare: integers, decimals, negatives, exponents")
    void numericRendering() {
        assertThat(UpdateBuilder.update(DbEngine.MYSQL, USERS, usersColumns(), GRID,
                row("7", "Ann", "30", "1", "hi"), Map.of(2, "42")))
                .contains("SET `age` = 42 ");
        assertThat(UpdateBuilder.update(DbEngine.MYSQL, USERS, usersColumns(), GRID,
                row("7", "Ann", "30", "1", "hi"), Map.of(2, "-2.5e3")))
                .contains("SET `age` = -2.5e3 ");
        assertThat(UpdateBuilder.update(DbEngine.MYSQL, USERS, usersColumns(), GRID,
                row("7", "Ann", "30", "1", "hi"), Map.of(2, " 3.14 ")))
                .as("surrounding whitespace trimmed").contains("SET `age` = 3.14 ");
    }

    @Test
    @DisplayName("A non-number into a numeric column refuses with the column and type named")
    void numericRefusesGarbage() {
        assertThatThrownBy(() -> UpdateBuilder.update(DbEngine.MYSQL, USERS, usersColumns(),
                GRID, row("7", "Ann", "30", "1", "hi"), Map.of(2, "abc")))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("not a number")
                .hasMessageContaining("age")
                .hasMessageContaining("INT");
        // a sneaky injection attempt is just another non-number
        assertThatThrownBy(() -> UpdateBuilder.update(DbEngine.MYSQL, USERS, usersColumns(),
                GRID, row("7", "Ann", "30", "1", "hi"), Map.of(2, "1; DROP TABLE users")))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("not a number");
    }

    @Test
    @DisplayName("Type names classify prefix-tolerantly: INT UNSIGNED, DECIMAL(10,2), int4")
    void typeNameTolerance() {
        assertThat(UpdateBuilder.baseType("INT UNSIGNED")).isEqualTo("INT");
        assertThat(UpdateBuilder.baseType("DECIMAL(10,2)")).isEqualTo("DECIMAL");
        assertThat(UpdateBuilder.baseType("int4")).isEqualTo("INT");
        assertThat(UpdateBuilder.baseType("int8")).isEqualTo("INT");
        assertThat(UpdateBuilder.baseType("float8")).isEqualTo("FLOAT");
        assertThat(UpdateBuilder.baseType("double precision")).isEqualTo("DOUBLE");
        assertThat(UpdateBuilder.baseType("TINYINT(1)")).isEqualTo("TINYINT");
        assertThat(UpdateBuilder.baseType("bool")).isEqualTo("BOOL");
        // INTERVAL must NOT classify as INT — it is textual
        assertThat(UpdateBuilder.baseType("INTERVAL")).isEqualTo("INTERVAL");
        assertThat(UpdateBuilder.baseType("varchar")).isEqualTo("VARCHAR");
        assertThat(UpdateBuilder.baseType(null)).isEmpty();
    }

    @Test
    @DisplayName("The numeric-literal scan: signs, decimals, exponents — and only those")
    void numericLiteralShapes() {
        assertThat(UpdateBuilder.isNumericLiteral("0")).isTrue();
        assertThat(UpdateBuilder.isNumericLiteral("42")).isTrue();
        assertThat(UpdateBuilder.isNumericLiteral("-7")).isTrue();
        assertThat(UpdateBuilder.isNumericLiteral("+3")).isTrue();
        assertThat(UpdateBuilder.isNumericLiteral("3.14")).isTrue();
        assertThat(UpdateBuilder.isNumericLiteral(".5")).isTrue();
        assertThat(UpdateBuilder.isNumericLiteral("1.")).isTrue();
        assertThat(UpdateBuilder.isNumericLiteral("-2.5e3")).isTrue();
        assertThat(UpdateBuilder.isNumericLiteral("1E-10")).isTrue();
        assertThat(UpdateBuilder.isNumericLiteral("6.02e+23")).isTrue();

        assertThat(UpdateBuilder.isNumericLiteral("")).isFalse();
        assertThat(UpdateBuilder.isNumericLiteral(".")).isFalse();
        assertThat(UpdateBuilder.isNumericLiteral("-")).isFalse();
        assertThat(UpdateBuilder.isNumericLiteral("1e")).isFalse();
        assertThat(UpdateBuilder.isNumericLiteral("1e+")).isFalse();
        assertThat(UpdateBuilder.isNumericLiteral("1.2.3")).isFalse();
        assertThat(UpdateBuilder.isNumericLiteral("42abc")).isFalse();
        assertThat(UpdateBuilder.isNumericLiteral("0x1F")).isFalse();
        assertThat(UpdateBuilder.isNumericLiteral("1 OR 1=1")).isFalse();
        assertThat(UpdateBuilder.isNumericLiteral("١٢٣")).as("ASCII digits only").isFalse();
    }

    @Test
    @DisplayName("A Postgres int4 column renders bare like any numeric")
    void postgresInt4RendersBare() {
        List<ColumnInfo> columns = List.of(
                new ColumnInfo("id", "int4", 10, false, true),
                new ColumnInfo("score", "float8", 17, true, false));

        String sql = UpdateBuilder.update(DbEngine.POSTGRES, USERS, columns,
                List.of("id", "score"), row("7", "1.5"), Map.of(1, "2.5"));

        assertThat(sql).isEqualTo("UPDATE \"users\" SET \"score\" = 2.5 WHERE \"id\" = 7;");
    }

    @Test
    @DisplayName("Boolean columns pass TRUE/FALSE/0/1 through as typed")
    void booleanPassthrough() {
        assertThat(UpdateBuilder.update(DbEngine.MYSQL, USERS, usersColumns(), GRID,
                row("7", "Ann", "30", "1", "hi"), Map.of(3, "TRUE")))
                .contains("SET `active` = TRUE ");
        assertThat(UpdateBuilder.update(DbEngine.MYSQL, USERS, usersColumns(), GRID,
                row("7", "Ann", "30", "1", "hi"), Map.of(3, "false")))
                .as("passthrough keeps the user's case").contains("SET `active` = false ");
        assertThat(UpdateBuilder.update(DbEngine.MYSQL, USERS, usersColumns(), GRID,
                row("7", "Ann", "30", "1", "hi"), Map.of(3, "0")))
                .contains("SET `active` = 0 ");
        assertThat(UpdateBuilder.update(DbEngine.MYSQL, USERS, usersColumns(), GRID,
                row("7", "Ann", "30", "1", "hi"), Map.of(3, "1")))
                .contains("SET `active` = 1 ");
    }

    private static String booleanLiteral(DbEngine engine, String type, String value) {
        return UpdateBuilder.render(engine, new ColumnInfo("b", type, 1, true, false), value);
    }

    @Test
    @DisplayName("What the grid shows in a boolean column is taken back: PostgreSQL's t and f, and the 2 a TINYINT(1) can hold")
    void booleansAsTheDriversShowThem() {
        assertThat(booleanLiteral(DbEngine.POSTGRES, "bool", "t")).isEqualTo("TRUE");
        assertThat(booleanLiteral(DbEngine.POSTGRES, "bool", "f")).isEqualTo("FALSE");
        assertThat(booleanLiteral(DbEngine.POSTGRES, "bool", "1")).as("PostgreSQL makes no boolean of an integer")
                .isEqualTo("TRUE");
        assertThat(booleanLiteral(DbEngine.POSTGRES, "bool", "0")).isEqualTo("FALSE");
        assertThat(booleanLiteral(DbEngine.POSTGRES, "bool", "false")).isEqualTo("false");
        for (DbEngine engine : new DbEngine[]{DbEngine.MYSQL, DbEngine.MARIADB}) {
            for (String held : new String[]{"2", "-128", "127", "TRUE"}) {
                assertThat(booleanLiteral(engine, "BOOLEAN", held)).isEqualTo(held);
            }
            for (String no : new String[]{"t", "1000", "-", "", "2.5", "1 OR 1"}) {
                assertThatThrownBy(() -> booleanLiteral(engine, "BOOLEAN", no)).as(no)
                        .isInstanceOf(IllegalArgumentException.class);
            }
        }
        for (String no : new String[]{"2", "y"}) {
            assertThatThrownBy(() -> booleanLiteral(DbEngine.POSTGRES, "bool", no)).as(no)
                    .isInstanceOf(IllegalArgumentException.class);
        }
        assertThatThrownBy(() -> booleanLiteral(DbEngine.SQLITE, "BOOLEAN", "2"))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    @DisplayName("A non-boolean into a boolean column refuses and names the accepted forms")
    void booleanRefusesGarbage() {
        assertThatThrownBy(() -> UpdateBuilder.update(DbEngine.MYSQL, USERS, usersColumns(),
                GRID, row("7", "Ann", "30", "1", "hi"), Map.of(3, "maybe")))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("not a boolean")
                .hasMessageContaining("active")
                .hasMessageContaining("TRUE, FALSE, 0 or 1");
    }

    @Test
    @DisplayName("Text values are single-quoted with '' escaping — the classic O'Brien")
    void stringEscaping() {
        String sql = UpdateBuilder.update(DbEngine.MYSQL, USERS, usersColumns(), GRID,
                row("7", "Ann", "30", "1", "hi"), Map.of(1, "O'Brien"));

        assertThat(sql).contains("SET `name` = 'O''Brien' ");
    }

    @Test
    @DisplayName("A hostile string value cannot break out of its quotes")
    void hostileStringStaysQuoted() {
        String sql = UpdateBuilder.update(DbEngine.MYSQL, USERS, usersColumns(), GRID,
                row("7", "Ann", "30", "1", "hi"), Map.of(1, "x'; DROP TABLE users; --"));

        assertThat(sql).contains("SET `name` = 'x''; DROP TABLE users; --' ");
    }

    @Test
    @DisplayName("A Java null edit (the user typed NULL) renders the NULL keyword")
    void nullRendersKeyword() {
        Map<Integer, String> edits = new HashMap<>();
        edits.put(4, null);

        String sql = UpdateBuilder.update(DbEngine.MYSQL, USERS, usersColumns(), GRID,
                row("7", "Ann", "30", "1", "hi"), edits);

        assertThat(sql).isEqualTo("UPDATE `users` SET `bio` = NULL WHERE `id` = 7;");
    }

    @Test
    @DisplayName("Every statement ends with a semicolon")
    void alwaysTerminated() {
        String sql = UpdateBuilder.update(DbEngine.POSTGRES, USERS, usersColumns(), GRID,
                row("7", "Ann", "30", "1", "hi"), Map.of(1, "Bob"));

        assertThat(sql).endsWith(";");
    }

    @Test
    @DisplayName("An identifier containing the quote character is escaped by doubling")
    void identifierQuoteEscaping() {
        List<ColumnInfo> columns = List.of(
                new ColumnInfo("id", "INT", 10, false, true),
                new ColumnInfo("we`ird", "TEXT", 10, true, false));

        String sql = UpdateBuilder.update(DbEngine.MYSQL, USERS, columns,
                List.of("id", "we`ird"), row("7", "x"), Map.of(1, "y"));

        assertThat(sql).contains("SET `we``ird` = 'y' ");
    }

    // ---- the refusal cases — each with a human message ----------------

    @Test
    @DisplayName("REFUSE: a table without a primary key")
    void refusesWithoutPrimaryKey() {
        List<ColumnInfo> noPk = List.of(
                new ColumnInfo("a", "INT", 10, true, false),
                new ColumnInfo("b", "TEXT", 10, true, false));

        assertThatThrownBy(() -> UpdateBuilder.update(DbEngine.MYSQL, USERS, noPk,
                List.of("a", "b"), row("1", "x"), Map.of(1, "y")))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("no primary key")
                .hasMessageContaining("users");
    }

    @Test
    @DisplayName("REFUSE: editing a primary-key column (v1 rule)")
    void refusesPrimaryKeyEdit() {
        assertThatThrownBy(() -> UpdateBuilder.update(DbEngine.MYSQL, USERS, usersColumns(),
                GRID, row("7", "Ann", "30", "1", "hi"), Map.of(0, "8")))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("id")
                .hasMessageContaining("primary key")
                .hasMessageContaining("not supported");
    }

    @Test
    @DisplayName("REFUSE: a PK whose original value is NULL — as Java null or as the grid's \"NULL\"")
    void refusesNullPrimaryKeyValue() {
        assertThatThrownBy(() -> UpdateBuilder.update(DbEngine.MYSQL, USERS, usersColumns(),
                GRID, row("NULL", "Ann", "30", "1", "hi"), Map.of(1, "Bob")))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("id")
                .hasMessageContaining("NULL");
        assertThatThrownBy(() -> UpdateBuilder.update(DbEngine.MYSQL, USERS, usersColumns(),
                GRID, row(null, "Ann", "30", "1", "hi"), Map.of(1, "Bob")))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("NULL");
    }

    @Test
    @DisplayName("REFUSE: a PK column missing from the result grid")
    void refusesPrimaryKeyNotInGrid() {
        assertThatThrownBy(() -> UpdateBuilder.update(DbEngine.MYSQL, USERS, usersColumns(),
                List.of("name", "age"), row("Ann", "30"), Map.of(0, "Bob")))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("id")
                .hasMessageContaining("not in the result grid");
    }

    @Test
    @DisplayName("REFUSE: an edited grid column that is not a real table column")
    void refusesNonTableColumn() {
        assertThatThrownBy(() -> UpdateBuilder.update(DbEngine.MYSQL, USERS, usersColumns(),
                List.of("id", "total_price"), row("7", "99"), Map.of(1, "100")))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("total_price")
                .hasMessageContaining("not a column");
    }

    @Test
    @DisplayName("REFUSE: document engines — there is no SQL to build")
    void refusesDocumentEngines() {
        assertThatThrownBy(() -> UpdateBuilder.update(DbEngine.MONGODB, USERS, usersColumns(),
                GRID, row("7", "Ann", "30", "1", "hi"), Map.of(1, "Bob")))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("MongoDB")
                .hasMessageContaining("document engine");
        assertThatThrownBy(() -> UpdateBuilder.update(DbEngine.COUCHDB, USERS, usersColumns(),
                GRID, row("7", "Ann", "30", "1", "hi"), Map.of(1, "Bob")))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("CouchDB");
    }

    @Test
    @DisplayName("REFUSE: an empty (or null) edit set — no UPDATE to build")
    void refusesEmptyEdits() {
        assertThatThrownBy(() -> UpdateBuilder.update(DbEngine.MYSQL, USERS, usersColumns(),
                GRID, row("7", "Ann", "30", "1", "hi"), Map.of()))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Nothing was edited");
        assertThatThrownBy(() -> UpdateBuilder.update(DbEngine.MYSQL, USERS, usersColumns(),
                GRID, row("7", "Ann", "30", "1", "hi"), null))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Nothing was edited");
    }

    @Test
    @DisplayName("REFUSE: an edit index outside the grid")
    void refusesOutOfRangeIndex() {
        assertThatThrownBy(() -> UpdateBuilder.update(DbEngine.MYSQL, USERS, usersColumns(),
                GRID, row("7", "Ann", "30", "1", "hi"), Map.of(9, "x")))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("outside the grid");
    }

    // ---- dialect-aware string escaping (the backslash break-out) -----

    @Test
    @DisplayName("MySQL: a trailing backslash is doubled so the literal can't swallow the WHERE")
    void mysqlBackslashEscaped() {
        // 'C:\' would let the server read \' as an escaped quote — the
        // literal never terminates and the WHERE is eaten. The value
        // must render as 'C:\\'.
        String sql = UpdateBuilder.update(DbEngine.MYSQL, USERS, usersColumns(), GRID,
                row("7", "Ann", "30", "1", "hi"), Map.of(4, "C:\\"));
        assertThat(sql).isEqualTo("UPDATE `users` SET `bio` = 'C:\\\\' WHERE `id` = 7;");
    }

    @Test
    @DisplayName("MariaDB doubles backslashes like MySQL")
    void mariadbBackslashEscaped() {
        String sql = UpdateBuilder.update(DbEngine.MARIADB, USERS, usersColumns(), GRID,
                row("7", "Ann", "30", "1", "hi"), Map.of(4, "a\\b"));
        assertThat(sql).contains("SET `bio` = 'a\\\\b'");
    }

    /**
     * Until 3.13.3 a PostgreSQL value kept its backslash in an ordinary
     * literal, which is right only while standard_conforming_strings is on.
     * Measured on PostgreSQL 16 with the setting off: the second value
     * below closed the literal early, the UPDATE lost its WHERE and rewrote
     * every row, and the DELETE ran. An E'' string with the backslash
     * doubled reads the same under either setting (PostgresLiveTest).
     */
    @Test
    @DisplayName("PostgreSQL: a value with a backslash is an E'' string with the backslash doubled")
    void postgresBackslashIsAnEscapeString() {
        String pg = UpdateBuilder.update(DbEngine.POSTGRES, USERS, usersColumns(), GRID,
                row("7", "Ann", "30", "1", "hi"), Map.of(4, "C:\\"));
        assertThat(pg).isEqualTo("UPDATE \"users\" SET \"bio\" = E'C:\\\\' WHERE \"id\" = 7;");

        String hostile = UpdateBuilder.update(DbEngine.POSTGRES, USERS, usersColumns(), GRID,
                row("7", "Ann", "30", "1", "hi"), Map.of(4, "x\\'; DELETE FROM users; --"));
        assertThat(hostile).isEqualTo(
                "UPDATE \"users\" SET \"bio\" = E'x\\\\''; DELETE FROM users; --' WHERE \"id\" = 7;");

        String key = UpdateBuilder.update(DbEngine.POSTGRES, new TableInfo("", "", "paths", "TABLE"),
                List.of(new ColumnInfo("path", "text", 0, false, true), new ColumnInfo("note", "text", 0, true, false)),
                List.of("path", "note"), List.of("C:\\tmp", "old"), Map.of(1, "new"));
        assertThat(key).as("the WHERE's original value is written the same way")
                .isEqualTo("UPDATE \"paths\" SET \"note\" = 'new' WHERE \"path\" = E'C:\\\\tmp';");
    }

    @Test
    @DisplayName("PostgreSQL without a backslash, and SQLite always, keep the plain literal")
    void plainLiteralsStayPlain() {
        String pg = UpdateBuilder.update(DbEngine.POSTGRES, USERS, usersColumns(), GRID,
                row("7", "Ann", "30", "1", "hi"), Map.of(4, "it's E'here'"));
        assertThat(pg).isEqualTo("UPDATE \"users\" SET \"bio\" = 'it''s E''here''' WHERE \"id\" = 7;");

        String sqlite = UpdateBuilder.update(DbEngine.SQLITE, USERS, usersColumns(), GRID,
                row("7", "Ann", "30", "1", "hi"), Map.of(4, "a\\b"));
        assertThat(sqlite).as("SQLite reads a backslash as itself; doubling it would corrupt the value")
                .contains("SET \"bio\" = 'a\\b'");
    }

    @Test
    @DisplayName("The single-quote double-escape still holds on every engine")
    void singleQuoteStillDoubled() {
        for (DbEngine e : List.of(DbEngine.MYSQL, DbEngine.POSTGRES, DbEngine.SQLITE)) {
            String sql = UpdateBuilder.update(e, USERS, usersColumns(), GRID,
                    row("7", "Ann", "30", "1", "hi"), Map.of(1, "O'Brien"));
            assertThat(sql).as(e.name()).contains("= 'O''Brien'");
        }
    }
}
