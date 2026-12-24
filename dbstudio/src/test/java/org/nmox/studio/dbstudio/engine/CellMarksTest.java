package org.nmox.studio.dbstudio.engine;

import java.nio.file.Path;
import java.util.Arrays;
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
 * A cell that is not the value the table stores says so as a fact, made
 * where the cell is made, and nothing addresses a row by it.
 *
 * <p>The origin is the second review of ledger 146: a key shown as
 * {@code [16 bytes]}, or as a long text cut short with a marker, was
 * written into the {@code WHERE} as that text, and with a row planted
 * under the marker text as its key the edit changed that other row.
 * {@code MySqlFamilyLive.aKeyTheGridDoesNotShowIsNotAnAddress} and
 * {@code PostgresLiveTest.aKeyTheGridDoesNotShowIsNotAnAddress} plant
 * the row on real servers.
 */
class CellMarksTest {

    private static final TableInfo DOCS = new TableInfo("", "", "docs", "TABLE");
    private static final List<ColumnInfo> COLUMNS = List.of(
            new ColumnInfo("k", "TEXT", 0, false, true),
            new ColumnInfo("note", "TEXT", 0, true, false),
            new ColumnInfo("pic", "BLOB", 0, true, false));

    private static ConnectionSpec sqliteSpec(Path file) {
        return new ConnectionSpec(UUID.randomUUID().toString(), "test db",
                DbEngine.SQLITE, "", -1, "", "", file.toString());
    }

    /** Three rows: a key that is itself, a key shown in place, and a NULL key; marks as given. */
    private static QueryResult grid(CellMarks marks) {
        return new QueryResult(List.of("k", "note", "pic"),
                List.of(List.of("a", "first", "[3 bytes]"),
                        List.of("[16 bytes]", "second", "NULL"),
                        Arrays.asList("b", "long \u2026[70000 chars, truncated]", "NULL")),
                3, -1, false, 1, null, "SELECT * FROM docs;", null, marks);
    }

    private static CellMarks marks() {
        return new CellMarks.Builder()
                .mark(0, 2, CellMarks.Shown.BINARY)
                .mark(1, 0, CellMarks.Shown.BINARY)
                .mark(1, 2, CellMarks.Shown.NULL)
                .mark(2, 1, CellMarks.Shown.TRUNCATED)
                .mark(2, 2, CellMarks.Shown.NULL)
                .mark(0, 1, CellMarks.Shown.VALUE)
                .build();
    }

    @Test
    @DisplayName("marks are kept by cell, a value costs nothing, and a result made without marks says every cell is its value")
    void marksAreByCell() {
        CellMarks marks = marks();

        assertThat(marks.at(0, 2)).isEqualTo(CellMarks.Shown.BINARY);
        assertThat(marks.at(2, 1)).isEqualTo(CellMarks.Shown.TRUNCATED);
        assertThat(marks.at(1, 2)).isEqualTo(CellMarks.Shown.NULL);
        assertThat(marks.at(0, 0)).isEqualTo(CellMarks.Shown.VALUE);
        assertThat(marks.at(2, 0)).as("row 2 column 0 is not row 0 column 2").isEqualTo(CellMarks.Shown.VALUE);
        assertThat(marks.at(99, 99)).isEqualTo(CellMarks.Shown.VALUE);
        assertThat(CellMarks.Shown.VALUE.isValue()).isTrue();
        assertThat(List.of(CellMarks.Shown.NULL, CellMarks.Shown.BINARY, CellMarks.Shown.TRUNCATED))
                .noneMatch(CellMarks.Shown::isValue);
        assertThat(new CellMarks.Builder().mark(1, 1, CellMarks.Shown.VALUE).build()).isSameAs(CellMarks.NONE);
        assertThat(CellMarks.NONE.isEmpty()).isTrue();
        assertThat(marks.isEmpty()).isFalse();
        assertThat(marks).isEqualTo(marks()).hasSameHashCodeAs(marks());
        assertThat(new QueryResult(List.of("k"), List.of(List.of("a")), 1, -1, false, 1, null, "SELECT 1").marks())
                .isSameAs(CellMarks.NONE);
    }

    @Test
    @DisplayName("a row whose key cell is not the stored value takes no edit and says why; so does a cell that is a byte count or cut short; a NULL cell is still replaced whole")
    void aRowIsAddressedOnlyByAKeyThatIsItself() {
        EditSession session = new EditSession(DbEngine.SQLITE, grid(marks()), DOCS, COLUMNS, true);

        assertThat(session.editable(0, 1)).isTrue();
        assertThat(session.readOnlyReason(0, 1)).isNull();
        assertThat(session.editable(0, 2)).as("a byte count is not the bytes").isFalse();
        assertThat(session.readOnlyReason(0, 2)).isEqualTo("This cell cannot be edited here: it does not show the"
                + " value the table stores (it is binary or cut short).");
        assertThat(session.editable(1, 1)).as("the row's key is a byte count: there is no address for it").isFalse();
        assertThat(session.readOnlyReason(1, 1)).isEqualTo("This row cannot be edited here: the grid does not show"
                + " its key column k as the value the table stores (it is binary, cut short, or NULL), so the row"
                + " could not be addressed.");
        assertThat(session.editable(2, 1)).as("cut short").isFalse();
        assertThat(session.readOnlyReason(2, 1)).startsWith("This cell cannot be edited here");
        assertThat(session.editable(2, 2)).as("a NULL is nothing to lose: what is typed replaces it").isTrue();
        assertThat(session.readOnlyReason(0, 0)).as("a key column has its own tooltip").isNull();
        assertThat(session.editableColumn(1)).as("the column still takes edits in the rows that can").isTrue();

        // and nothing slips an edit past what the grid offers
        session.edit(1, 1, "to another row");
        session.edit(2, 1, "over a text nobody saw whole");
        session.edit(0, 2, "over bytes");
        assertThat(session.dirtyCount()).isZero();
        session.edit(0, 1, "ok");
        session.edit(2, 2, "x");
        assertThat(session.statements(DbEngine.SQLITE)).containsExactly(
                "UPDATE \"docs\" SET \"note\" = 'ok' WHERE \"k\" = 'a';",
                "UPDATE \"docs\" SET \"pic\" = 'x' WHERE \"k\" = 'b';");
    }

    @Test
    @DisplayName("a NULL key cell addresses nothing either, and a grid where no row's key is itself is read-only as a whole, by the gate")
    void aGridWithNoAddressableRowIsReadOnly() {
        CellMarks everyKey = new CellMarks.Builder()
                .mark(0, 0, CellMarks.Shown.TRUNCATED).mark(1, 0, CellMarks.Shown.BINARY)
                .mark(2, 0, CellMarks.Shown.NULL).build();
        EditSession none = new EditSession(DbEngine.SQLITE, grid(everyKey), DOCS, COLUMNS, true);
        assertThat(none.keyNeverShown()).isZero();
        assertThat(none.editable(2, 1)).as("NULL in a key cell").isFalse();
        assertThat(new EditSession(DbEngine.SQLITE, grid(marks()), DOCS, COLUMNS, true).keyNeverShown())
                .as("one addressable row keeps the grid armed").isEqualTo(-1);
        QueryResult empty = new QueryResult(List.of("k", "note", "pic"), List.of(), 0, -1, false, 1, null,
                "SELECT * FROM docs;", null, CellMarks.NONE);
        assertThat(new EditSession(DbEngine.SQLITE, empty, DOCS, COLUMNS, true).keyNeverShown())
                .as("an empty grid has nothing to say").isEqualTo(-1);

        QueryResult shown = grid(everyKey);
        EditGate.Decision decision = EditGate.decide(DbEngine.SQLITE, DbEngine.Kind.SQL, shown, List.of(DOCS),
                t -> COLUMNS);
        assertThat(decision.editable()).isFalse();
        assertThat(decision.reason()).isEqualTo("Read-only \u2014 the grid does not show the key column k as the"
                + " value the table stores (it is binary or cut short), so no row here could be addressed");
        assertThat(EditGate.decide(DbEngine.SQLITE, DbEngine.Kind.SQL, grid(marks()), List.of(DOCS), t -> COLUMNS)
                .editable()).isTrue();
    }

    @Test
    @DisplayName("the reader marks what it makes: a byte count, a text cut short and a NULL, on a real database; the planted row is not reached")
    void theReaderMarksWhatItMakes(@TempDir Path dir) {
        try (DbClient client = new DbClient(sqliteSpec(dir.resolve("marks.db")), null)) {
            // the key of row 2 is 70,000 characters; row 3's key is the very text the grid shows for it
            client.runScript("CREATE TABLE docs (k TEXT PRIMARY KEY, note TEXT, pic BLOB);"
                    + " INSERT INTO docs VALUES ('a', 'first', x'010203');"
                    + " INSERT INTO docs VALUES (hex(zeroblob(35000)), 'the long one', NULL);", 10);
            QueryResult before = client.runConsole("SELECT k, note, pic FROM docs ORDER BY length(k);", 10).get(0);
            String shownKey = before.rows().get(1).get(0);
            assertThat(shownKey).endsWith("\u2026[70000 chars, truncated]");
            try (java.sql.Connection plant = java.sql.DriverManager.getConnection(
                    "jdbc:sqlite:" + dir.resolve("marks.db"));
                 java.sql.PreparedStatement insert = plant.prepareStatement("INSERT INTO docs VALUES (?, ?, NULL)")) {
                insert.setString(1, shownKey);
                insert.setString(2, "the victim");
                insert.executeUpdate();
            } catch (java.sql.SQLException e) {
                throw new AssertionError(e);
            }

            QueryResult grid = client.runConsole("SELECT k, note, pic FROM docs ORDER BY length(k);", 10).get(0);

            assertThat(grid.error()).isNull();
            assertThat(grid.rows().get(0)).containsExactly("a", "first", "[3 bytes]");
            assertThat(grid.marks().at(0, 0)).isEqualTo(CellMarks.Shown.VALUE);
            assertThat(grid.marks().at(0, 2)).isEqualTo(CellMarks.Shown.BINARY);
            assertThat(grid.marks().at(1, 0)).isEqualTo(CellMarks.Shown.TRUNCATED);
            assertThat(grid.marks().at(1, 2)).isEqualTo(CellMarks.Shown.NULL);
            assertThat(grid.rows().get(1).get(2)).isEqualTo("NULL");
            assertThat(grid.rows().get(1).get(1)).as("the planted key is longer than the bound too, and sorts second")
                    .isEqualTo("the victim");
            assertThat(grid.marks().at(2, 0)).isEqualTo(CellMarks.Shown.TRUNCATED);

            EditGate.Decision decision = EditGate.decide(DbEngine.SQLITE, DbEngine.Kind.SQL, grid,
                    client.listContainers(), EditGate.Source.of(client));
            assertThat(decision.editable()).as("row 'a' can be addressed").isTrue();
            EditSession session = decision.session();
            assertThat(session.editable(0, 1)).isTrue();
            assertThat(session.editable(1, 1)).isFalse();
            assertThat(session.editable(2, 1)).isFalse();
            session.edit(2, 1, "changed"); // the long one: its shown key is the planted row's real key
            session.edit(1, 1, "changed");

            assertThat(session.statements(DbEngine.SQLITE)).as("no UPDATE is written from a key that was cut short")
                    .isEmpty();
            assertThat(client.runConsole("SELECT note FROM docs ORDER BY length(k);", 10).get(0).rows())
                    .containsExactly(List.of("first"), List.of("the victim"), List.of("the long one"));
        }
    }

    @Test
    @DisplayName("a column name is one column by the engine's own rule: exactly on PostgreSQL, without letter case elsewhere; two that differ only by case are found on any engine")
    void namesAreComparedByTheEnginesRule() {
        assertThat(Names.same(DbEngine.POSTGRES, "ID", "id")).isFalse();
        assertThat(Names.same(DbEngine.POSTGRES, "id", "id")).isTrue();
        for (DbEngine engine : List.of(DbEngine.MYSQL, DbEngine.MARIADB, DbEngine.SQLITE)) {
            assertThat(Names.same(engine, "ID", "id")).as("%s", engine).isTrue();
        }
        assertThat(Names.same(null, "ID", "id")).isTrue();
        assertThat(Names.same(DbEngine.POSTGRES, null, "id")).isFalse();
        List<ColumnInfo> twins = List.of(
                new ColumnInfo("ID", "int4", 10, false, true),
                new ColumnInfo("id", "int4", 10, false, false),
                new ColumnInfo("Note", "text", 0, true, false));
        assertThat(Names.column(DbEngine.POSTGRES, twins, "id").primaryKey()).as("the second, not the first").isFalse();
        assertThat(Names.column(DbEngine.POSTGRES, twins, "ID").primaryKey()).isTrue();
        assertThat(Names.column(DbEngine.POSTGRES, twins, "note")).isNull();
        assertThat(Names.column(DbEngine.MYSQL, twins, "note").name()).isEqualTo("Note");
        assertThat(Names.indexOf(DbEngine.POSTGRES, List.of("ID", "id"), "id")).isEqualTo(1);
        assertThat(Names.indexOf(DbEngine.MARIADB, List.of("ID", "id"), "id")).isZero();
        assertThat(Names.indexOf(DbEngine.POSTGRES, List.of("ID"), "id")).isEqualTo(-1);
        assertThat(Names.collision(twins)).containsExactly("ID", "id");
        assertThat(Names.collision(COLUMNS)).isEmpty();
        ColumnInfo code = new ColumnInfo("code", "TEXT", 0, true, false);
        assertThat(Names.collision(List.of(code, code)))
                .as("one spelling described twice is one column: a driver's doubled list is not a case to mistake")
                .isEmpty();
        assertThat(Names.collision(List.of(code, code, new ColumnInfo("Code", "TEXT", 0, true, false))))
                .containsExactly("code", "Code");
    }
}
