package org.nmox.studio.dbstudio.engine;

import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.nmox.studio.dbstudio.model.ColumnInfo;
import org.nmox.studio.dbstudio.model.ConnectionSpec;
import org.nmox.studio.dbstudio.model.DbEngine;
import org.nmox.studio.dbstudio.model.TableInfo;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * A key whose text can be another key's: the grid is read-only and names
 * the column. The types come from the drivers' own metadata, read on
 * 2026-12-24; the live suites arm a grid on each.
 */
class KeyTextTest {

    private static KeyText of(DbEngine engine, String type) {
        return KeyText.of(engine, new ColumnInfo("k", type, 0, false, true));
    }

    @Test
    @DisplayName("which types' text is the key, engine by engine, by the names the drivers give them")
    void typesByEngine() {
        for (DbEngine engine : List.of(DbEngine.MYSQL, DbEngine.MARIADB)) {
            for (String type : List.of("FLOAT", "FLOAT UNSIGNED", "DOUBLE", "DOUBLE UNSIGNED", "float", "REAL")) {
                assertThat(of(engine, type)).as("%s %s", engine, type).isEqualTo(KeyText.APPROXIMATE);
            }
            assertThat(of(engine, "TIMESTAMP")).isEqualTo(KeyText.TIME_ZONE);
            assertThat(of(engine, "BIT")).isEqualTo(KeyText.BITS);
            for (String type : List.of("DATETIME", "DATE", "INT", "BIGINT UNSIGNED", "DECIMAL", "VARCHAR", "CHAR",
                    "BOOLEAN", "YEAR", "ENUM")) {
                assertThat(of(engine, type)).as("%s %s", engine, type).isEqualTo(KeyText.EXACT);
            }
        }
        for (String type : List.of("float4", "float8", "_float4", "_float8")) {
            assertThat(of(DbEngine.POSTGRES, type)).as(type).isEqualTo(KeyText.APPROXIMATE);
        }
        for (String type : List.of("int4", "numeric", "text", "uuid", "timestamp", "timestamptz", "bit", "bool", "money")) {
            assertThat(of(DbEngine.POSTGRES, type)).as(type).isEqualTo(KeyText.EXACT);
        }
        for (String type : List.of("", "BOOLEAN", "bool")) {
            assertThat(of(DbEngine.SQLITE, type)).as("'%s'", type).isEqualTo(KeyText.ANY_KIND);
        }
        for (String type : List.of("REAL", "DOUBLE PRECISION", "FLOAT")) {
            assertThat(of(DbEngine.SQLITE, type)).as(type).isEqualTo(KeyText.APPROXIMATE);
        }
        for (String type : List.of("INTEGER", "TEXT", "VARCHAR(20)", "TIMESTAMP", "BIT", "NUMERIC(10,2)")) {
            assertThat(of(DbEngine.SQLITE, type)).as(type).isEqualTo(KeyText.EXACT);
        }
    }

    private static EditGate.Decision gate(DbEngine engine, List<ColumnInfo> columns, List<Integer> approximate,
            String charset, long readOn, long nowOn) {
        TableInfo t = new TableInfo("db", engine == DbEngine.POSTGRES ? "public" : "", "t", "TABLE");
        QueryResult result = new QueryResult(columns.stream().map(ColumnInfo::name).toList(),
                List.of(columns.stream().map(c -> "1").toList()), 1, -1, false, 1, null, "SELECT * FROM t",
                new TableOrigin("db", t.schema(), "t", List.of(), approximate)).onSession(readOn);
        return EditGate.decide(engine, DbEngine.Kind.SQL, result, List.of(t), new EditGate.Source() {
            @Override
            public List<ColumnInfo> columns(TableInfo table) {
                return columns;
            }

            @Override
            public boolean backslashEscapes() {
                return true;
            }

            @Override
            public String charsetReason() {
                return charset;
            }

            @Override
            public boolean stillOn(long asked) {
                return asked == nowOn;
            }
        });
    }

    private static ColumnInfo key(String name, String type) {
        return new ColumnInfo(name, type, 0, false, true);
    }

    private static final ColumnInfo VALUE = new ColumnInfo("v", "VARCHAR", 20, true, false);

    @Test
    @DisplayName("one such column makes the grid read-only, in a composite key too, and the sentence names the column and why")
    void theGateNamesTheColumn() {
        assertThat(gate(DbEngine.MYSQL, List.of(key("id", "INT"), VALUE), List.of(), null, 5, 5).editable()).isTrue();
        assertThat(gate(DbEngine.MYSQL, List.of(key("id", "INT"), key("f", "FLOAT"), VALUE), List.of(), null, 5, 5)
                .reason()).isEqualTo("Read-only \u2014 the key column f is an approximate number (FLOAT), so two"
                + " different keys can read the same here and an edit could change the wrong row");
        assertThat(gate(DbEngine.MARIADB, List.of(key("ts", "TIMESTAMP"), VALUE), List.of(), null, 5, 5).reason())
                .isEqualTo("Read-only \u2014 the key column ts is a TIMESTAMP, shown in this session's time zone, so"
                + " two different keys can read the same here and an edit could change the wrong row");
        assertThat(gate(DbEngine.MARIADB, List.of(key("b", "BIT"), VALUE), List.of(), null, 5, 5).reason())
                .isEqualTo("Read-only \u2014 the key column b is a BIT, which the grid shows in a form that does not"
                + " find the row again");
        assertThat(gate(DbEngine.MYSQL, List.of(key("id", "INT"), new ColumnInfo("f", "FLOAT", 0, true, false)),
                List.of(1), null, 5, 5).editable()).as("a column that is no key is no matter").isTrue();
    }

    @Test
    @DisplayName("on PostgreSQL a domain over float8 is known by the result, not by its name")
    void aDomainIsKnownByTheResult() {
        List<ColumnInfo> columns = List.of(key("d", "price"), VALUE);
        assertThat(gate(DbEngine.POSTGRES, columns, List.of(), null, 5, 5).editable()).isTrue();
        assertThat(gate(DbEngine.POSTGRES, columns, List.of(0), null, 5, 5).reason())
                .startsWith("Read-only \u2014 the key column d is an approximate number (price)");
        assertThat(gate(DbEngine.POSTGRES, columns, List.of(1), null, 5, 5).editable()).isTrue();
    }

    @Test
    @DisplayName("the session's character sets are asked of MySQL and MariaDB, and a grid of another session is not armed")
    void theSessionIsAskedLast() {
        List<ColumnInfo> columns = List.of(key("id", "INT"), VALUE);
        for (DbEngine engine : List.of(DbEngine.MYSQL, DbEngine.MARIADB)) {
            assertThat(gate(engine, columns, List.of(), "the charset sentence", 5, 5).reason())
                    .isEqualTo("the charset sentence");
        }
        assertThat(gate(DbEngine.POSTGRES, columns, List.of(), "never asked", 5, 5).editable()).isTrue();
        assertThat(gate(DbEngine.MYSQL, columns, List.of(), null, 5, 6).reason())
                .isEqualTo("Read-only \u2014 this grid was read on a connection that has since been closed or changed;"
                + " run the query again to edit it");
    }

    @Test
    @DisplayName("on SQLite the stored values are asked: a key of more than one kind, or of no declared type, is read-only")
    void sqliteKeysAreAskedWhatTheyHold(@TempDir Path dir) throws Exception {
        Path file = dir.resolve("kinds.db");
        try (Connection c = DriverManager.getConnection("jdbc:sqlite:" + file); Statement st = c.createStatement()) {
            st.execute("CREATE TABLE plain (k INTEGER PRIMARY KEY, v TEXT)");
            st.execute("INSERT INTO plain VALUES (1, 'a'), (2, 'b')");
            st.execute("CREATE TABLE empty (k TEXT PRIMARY KEY, v TEXT)");
            st.execute("CREATE TABLE mixed (k INTEGER, v TEXT, n INTEGER NOT NULL, PRIMARY KEY (n, k))");
            st.execute("INSERT INTO mixed VALUES (1, 'a', 1), ('one', 'b', 1), (2, 'c', 1)");
            st.execute("CREATE TABLE numbers (k NUMERIC PRIMARY KEY, v TEXT)");
            st.execute("INSERT INTO numbers VALUES (1, 'a'), (1.5, 'b')");
            st.execute("CREATE TABLE typeless (k PRIMARY KEY, v TEXT)");
            st.execute("INSERT INTO typeless VALUES (1, 'the integer'), ('1', 'the text')");
            st.execute("CREATE TABLE flags (k BOOLEAN PRIMARY KEY, v TEXT)");
            st.execute("INSERT INTO flags VALUES (1, 'a'), ('true', 'b')");
        }
        try (DbClient client = new DbClient(new ConnectionSpec("k", "k", DbEngine.SQLITE, "", 0, "", "",
                file.toString()), null)) {
            List<String> reasons = new ArrayList<>();
            for (String table : List.of("plain", "empty", "numbers", "mixed", "typeless", "flags")) {
                QueryResult result = client.runScript("SELECT * FROM " + table, 100).get(0);
                EditGate.Decision decision = EditGate.decide(DbEngine.SQLITE, DbEngine.Kind.SQL, result,
                        client.listContainers(), EditGate.Source.of(client));
                reasons.add(table + ": " + decision.reason());
            }
            String anyKind = "Read-only \u2014 the key column k can hold different values that read the same here (it is"
                    + " declared with no type or as BOOLEAN, or holds values of more than one kind), so an edit could"
                    + " change the wrong row";
            assertThat(reasons).containsExactly("plain: null", "empty: null", "numbers: null", "mixed: " + anyKind,
                    "typeless: " + anyKind, "flags: " + anyKind);
            assertThat(client.storedKinds(new TableInfo("", "", "mixed", "TABLE"), "k")).isEqualTo("integer, text");
            assertThat(client.storedKinds(new TableInfo("", "", "no_such", "TABLE"), "k"))
                    .as("a question that failed is not 'one kind'").isNull();
        }
    }

    @Test
    @DisplayName("with exact table names, the table the rows came from is not its namesake in other letters")
    void tableNamesAreComparedAsTheServerDoes() {
        TableInfo upper = new TableInfo("db", "", "ACCT", "TABLE");
        TableInfo lower = new TableInfo("db", "", "acct", "TABLE");
        TableInfo otherDatabase = new TableInfo("DB", "", "acct", "TABLE");
        TableOrigin origin = new TableOrigin("db", "", "acct");
        assertThat(EditGate.target(DbEngine.MYSQL, "acct", origin, List.of(upper, otherDatabase, lower), true))
                .isEqualTo(lower);
        assertThat(EditGate.target(DbEngine.MYSQL, "acct", origin, List.of(upper), false))
                .as("where the server folds case, one name is one table").isEqualTo(upper);
        assertThat(Names.sameTable(true, "a", null)).isFalse();
        assertThat(Names.sameTable(false, null, "a")).isFalse();
    }
}
