package org.nmox.studio.dbstudio.engine;

import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.nmox.studio.dbstudio.model.ColumnInfo;
import org.nmox.studio.dbstudio.model.DbEngine;
import org.nmox.studio.dbstudio.model.TableInfo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * The dirty-cell session behind in-grid editing: difference tracking
 * (edit-back-to-original un-dirties), the grid's NULL text convention
 * in both directions, deterministic UPDATE ordering, and verbatim
 * propagation of {@link UpdateBuilder}'s refusals.
 */
class EditSessionTest {

    private static final TableInfo USERS = new TableInfo("", "", "users", "TABLE");
    private static final List<ColumnInfo> COLUMNS = List.of(
            new ColumnInfo("id", "INTEGER", 10, false, true),
            new ColumnInfo("name", "TEXT", 0, true, false),
            new ColumnInfo("age", "INT", 10, true, false));

    private static QueryResult grid() {
        return new QueryResult(List.of("id", "name", "age"),
                List.of(List.of("1", "ada", "36"),
                        List.of("2", "grace", "45"),
                        Arrays.asList("3", null, "NULL")),
                3, -1, false, 1, null, "SELECT * FROM users;");
    }

    private static EditSession session() {
        return new EditSession(grid(), USERS, COLUMNS);
    }

    @Test
    @DisplayName("An edit dirties exactly its cell and shows through valueAt")
    void editDirtiesCell() {
        EditSession session = session();
        session.edit(0, 1, "lovelace");

        assertThat(session.dirtyCount()).isEqualTo(1);
        assertThat(session.isDirty(0, 1)).isTrue();
        assertThat(session.isDirty(0, 2)).isFalse();
        assertThat(session.isDirty(1, 1)).isFalse();
        assertThat(session.valueAt(0, 1)).isEqualTo("lovelace");
        assertThat(session.valueAt(1, 1)).isEqualTo("grace");
    }

    @Test
    @DisplayName("Editing a cell back to its original text clears its dirty state")
    void editBackToOriginalCleans() {
        EditSession session = session();
        session.edit(0, 1, "lovelace");
        session.edit(0, 1, "ada");

        assertThat(session.dirtyCount()).isZero();
        assertThat(session.isDirty(0, 1)).isFalse();
        assertThat(session.valueAt(0, 1)).isEqualTo("ada");
    }

    @Test
    @DisplayName("Re-editing a dirty cell keeps one entry — the last value wins")
    void reEditKeepsLastValue() {
        EditSession session = session();
        session.edit(0, 1, "first");
        session.edit(0, 1, "second");

        assertThat(session.dirtyCount()).isEqualTo(1);
        assertThat(session.valueAt(0, 1)).isEqualTo("second");
    }

    @Test
    @DisplayName("revert forgets every edit; originals show again")
    void revertForgetsEverything() {
        EditSession session = session();
        session.edit(0, 1, "x");
        session.edit(1, 2, "50");
        session.revert();

        assertThat(session.dirtyCount()).isZero();
        assertThat(session.valueAt(0, 1)).isEqualTo("ada");
        assertThat(session.valueAt(1, 2)).isEqualTo("45");
    }

    @Test
    @DisplayName("Multi-row edits build one UPDATE per row, rows in ascending grid order")
    void multiRowStatementsDeterministic() {
        EditSession session = session();
        session.edit(1, 1, "hopper"); // second row edited FIRST
        session.edit(0, 2, "37");

        List<String> statements = session.statements(DbEngine.SQLITE);

        assertThat(statements).containsExactly(
                "UPDATE \"users\" SET \"age\" = 37 WHERE \"id\" = 1;",
                "UPDATE \"users\" SET \"name\" = 'hopper' WHERE \"id\" = 2;");
    }

    @Test
    @DisplayName("Two edits in the same row fold into one UPDATE, SETs in grid order")
    void sameRowFoldsIntoOneStatement() {
        EditSession session = session();
        session.edit(0, 2, "40"); // later grid column edited first
        session.edit(0, 1, "countess");

        assertThat(session.statements(DbEngine.SQLITE)).containsExactly(
                "UPDATE \"users\" SET \"name\" = 'countess', \"age\" = 40 WHERE \"id\" = 1;");
        assertThat(session.dirtyRowCount()).isEqualTo(1);
        assertThat(session.dirtyCount()).isEqualTo(2);
    }

    @Test
    @DisplayName("Typing NULL into a cell means SQL NULL in the statement")
    void typedNullBecomesSqlNull() {
        EditSession session = session();
        session.edit(0, 1, "NULL");

        assertThat(session.statements(DbEngine.SQLITE)).containsExactly(
                "UPDATE \"users\" SET \"name\" = NULL WHERE \"id\" = 1;");
    }

    @Test
    @DisplayName("A NULL original renders as the text NULL, and typing NULL there is not an edit")
    void nullOriginalsSpeakTheGridConvention() {
        EditSession session = session();

        assertThat(session.valueAt(2, 1)).isEqualTo("NULL"); // raw null cell
        assertThat(session.valueAt(2, 2)).isEqualTo("NULL"); // engine-stringified NULL

        session.edit(2, 1, "NULL");
        assertThat(session.dirtyCount()).isZero();
    }

    @Test
    @DisplayName("A Java null edit is normalized to the NULL text, same as typing it")
    void nullEditNormalized() {
        EditSession session = session();
        session.edit(0, 1, null);

        assertThat(session.valueAt(0, 1)).isEqualTo("NULL");
        assertThat(session.statements(DbEngine.SQLITE)).containsExactly(
                "UPDATE \"users\" SET \"name\" = NULL WHERE \"id\" = 1;");
    }

    @Test
    @DisplayName("MySQL statements ride the backtick dialect")
    void mysqlDialect() {
        EditSession session = session();
        session.edit(0, 1, "x");

        assertThat(session.statements(DbEngine.MYSQL)).containsExactly(
                "UPDATE `users` SET `name` = 'x' WHERE `id` = 1;");
    }

    @Test
    @DisplayName("No edits, no statements")
    void cleanSessionBuildsNothing() {
        assertThat(session().statements(DbEngine.SQLITE)).isEmpty();
        assertThat(session().dirtyRowCount()).isZero();
    }

    @Test
    @DisplayName("UpdateBuilder's primary-key refusal propagates verbatim")
    void pkEditRefusalPropagates() {
        EditSession session = session();
        session.edit(0, 0, "9"); // the UI never allows this; the model still refuses

        assertThatThrownBy(() -> session.statements(DbEngine.SQLITE))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("part of the primary key");
    }

    @Test
    @DisplayName("An edited alias/expression column refuses through UpdateBuilder's message")
    void aliasColumnRefusalPropagates() {
        QueryResult aliased = new QueryResult(List.of("id", "shout"),
                List.of(List.of("1", "ADA")), 1, -1, false, 1, null,
                "SELECT id, upper(name) shout FROM users;");
        EditSession session = new EditSession(aliased, USERS, COLUMNS);
        session.edit(0, 1, "GRACE");

        assertThatThrownBy(() -> session.statements(DbEngine.SQLITE))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("not a column of table");
    }

    @Test
    @DisplayName("A document engine refuses through UpdateBuilder's message")
    void documentEngineRefusalPropagates() {
        EditSession session = session();
        session.edit(0, 1, "x");

        assertThatThrownBy(() -> session.statements(DbEngine.MONGODB))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("document engine");
    }

    @Test
    @DisplayName("editableColumn: real non-key columns yes; primary key and unknowns no")
    void editableColumns() {
        EditSession session = session();

        assertThat(session.editableColumn(0)).isFalse(); // primary key
        assertThat(session.editableColumn(1)).isTrue();
        assertThat(session.editableColumn(2)).isTrue();
        assertThat(session.editableColumn(-1)).isFalse();
        assertThat(session.editableColumn(3)).isFalse(); // outside the grid

        QueryResult aliased = new QueryResult(List.of("id", "shout"),
                List.of(List.of("1", "ADA")), 1, -1, false, 1, null, "x");
        assertThat(new EditSession(aliased, USERS, COLUMNS).editableColumn(1))
                .isFalse(); // not a real table column
    }

    /** A backend that records what Apply handed it and answers as told. */
    private static final class Recording implements DbBackend {
        final java.util.List<String> log = new java.util.ArrayList<>();
        ApplyOutcome answer;

        @Override
        public ApplyOutcome applyEdits(TableInfo table, List<String> statements, List<ReadBack> readBacks,
                boolean writtenForBackslashEscapes, java.util.function.BooleanSupplier cancelled, long readOn) {
            appliedOn = readOn;
            log.add(table.name() + " | " + writtenForBackslashEscapes + " | " + String.join(" ", statements));
            cancelledWhenAsked = cancelled.getAsBoolean();
            return answer;
        }

        boolean cancelledWhenAsked;
        long appliedOn;

        @Override
        public long session() {
            return 1;
        }

        @Override
        public org.nmox.studio.dbstudio.model.ConnectionSpec spec() {
            return null;
        }

        @Override
        public String test() {
            return null;
        }

        @Override
        public String open() {
            return null;
        }

        @Override
        public boolean isOpen() {
            return true;
        }

        @Override
        public void close() {
        }

        @Override
        public List<TableInfo> listContainers() {
            return List.of();
        }

        @Override
        public List<ColumnInfo> columns(TableInfo container) {
            return List.of();
        }

        @Override
        public List<QueryResult> runConsole(String text, int rowLimit) {
            throw new AssertionError("Apply never goes through the console path");
        }

        @Override
        public void cancel() {
        }
    }

    @Test
    @DisplayName("Apply hands the backend exactly the statements that were shown, with the table and the mode they were written for")
    void applyRunsWhatWasShown() {
        EditSession session = session();
        session.edit(0, 1, "C:\\ada");
        List<String> shown = session.statements(DbEngine.MARIADB);
        Recording backend = new Recording();
        backend.answer = new ApplyOutcome(ApplyOutcome.State.APPLIED, "");

        assertThat(session.applyTo(backend, shown).applied()).isTrue();

        assertThat(backend.log).containsExactly(
                "users | true | UPDATE `users` SET `name` = 'C:\\\\ada' WHERE `id` = 1;");
        assertThat(session.statements(DbEngine.MARIADB)).as("an Apply that went through rewrites nothing")
                .isEqualTo(shown);
    }

    @Test
    @DisplayName("after a backslash mode that crossed, the edits are kept and the next preview shows the statement rewritten with no backslash in a literal")
    void aModeCrossingRewritesTheNextPreview() {
        EditSession session = session();
        session.edit(0, 1, "C:\\ada");
        List<String> shown = session.statements(DbEngine.MARIADB);
        assertThat(shown).containsExactly("UPDATE `users` SET `name` = 'C:\\\\ada' WHERE `id` = 1;");
        Recording backend = new Recording();
        backend.answer = new ApplyOutcome(ApplyOutcome.State.REWRITE_NEEDED, "the mode changed");

        ApplyOutcome refused = session.applyTo(backend, shown);

        assertThat(refused.applied()).isFalse();
        assertThat(session.dirtyCount()).as("the edit is kept").isEqualTo(1);
        List<String> rewritten = session.statements(DbEngine.MARIADB);
        assertThat(rewritten).as("what the next preview shows, and what the next Apply runs").containsExactly(
                "UPDATE `users` SET `name` = CONCAT('C:', CHAR(92 USING utf8mb4), 'ada') WHERE `id` = 1;");

        backend.answer = new ApplyOutcome(ApplyOutcome.State.APPLIED, "");
        session.applyTo(backend, rewritten);
        assertThat(backend.log.get(1)).as("and it is handed over as written for no escapes")
                .isEqualTo("users | false | " + rewritten.get(0));
    }

    @Test
    @DisplayName("a refusal that is not about the mode leaves the statements as they were")
    void anOrdinaryRefusalRewritesNothing() {
        EditSession session = session();
        session.edit(0, 1, "C:\\ada");
        List<String> shown = session.statements(DbEngine.MARIADB);
        Recording backend = new Recording();
        backend.answer = ApplyOutcome.nothingChanged("Statement 1 of 1 would have changed 2 rows.");

        session.applyTo(backend, shown);

        assertThat(session.statements(DbEngine.MARIADB)).isEqualTo(shown);
        assertThat(session.dirtyCount()).isEqualTo(1);
        assertThat(session.stale()).as("nothing was changed: the grid still shows the table").isFalse();
        assertThat(session.editableColumn(1)).isTrue();
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.EnumSource(value = ApplyOutcome.State.class,
            names = {"NOT_UNDONE", "CANNOT_TELL"})
    @DisplayName("after an Apply that may have changed the table without applying the edits, the grid is stale: no more edits, and no second Apply")
    void anApplyThatMayHaveChangedTheTableLeavesTheGridStale(ApplyOutcome.State state) {
        EditSession session = session();
        session.edit(0, 1, "ada lovelace");
        session.edit(1, 1, "grace hopper");
        List<String> shown = session.statements(DbEngine.MARIADB);
        Recording backend = new Recording();
        backend.answer = new ApplyOutcome(state, "statement 1 was kept, statement 2 was refused");
        assertThat(session.stale()).isFalse();

        assertThat(session.applyTo(backend, shown).state()).isEqualTo(state);

        // measured on MyISAM (3.14 review): row 1 was changed, and "fix and retry" would have
        // re-run its UPDATE against original values that are no longer the table's
        assertThat(session.stale()).isTrue();
        assertThat(session.editableColumn(1)).as("a grid that no longer shows the table takes no more edits")
                .isFalse();
        assertThat(session.dirtyCount()).as("what was typed is still shown").isEqualTo(2);

        backend.answer = new ApplyOutcome(ApplyOutcome.State.APPLIED, "");
        ApplyOutcome again = session.applyTo(backend, shown);
        assertThat(again.state()).as("a second Apply from the stale grid runs nothing")
                .isEqualTo(ApplyOutcome.State.CANNOT_TELL);
        assertThat(again.message()).isEqualTo("DB Studio cannot tell whether anything was changed."
                + " Re-run the query to see the table as it is.");
        assertThat(backend.log).as("the backend was asked once, the first time").hasSize(1);
    }

    @Test
    @DisplayName("a grid is applied on the session that read it, and once that one is gone it takes no edits and runs nothing")
    void aGridBelongsToTheSessionThatReadIt() {
        QueryResult read = new QueryResult(List.of("id", "name"), List.of(List.of("1", "ada")), 1, -1, false, 1, null,
                "x").onSession(42);
        String gone = "This grid was read on a connection that has since been closed or changed, so nothing was run."
                + " Re-run the query to edit.";
        Recording backend = new Recording();

        EditSession session = new EditSession(read, USERS, COLUMNS);
        session.edit(0, 1, "grace");
        List<String> shown = session.statements(DbEngine.SQLITE);
        backend.answer = ApplyOutcome.nothingChanged("refused");
        session.applyTo(backend, shown);
        assertThat(backend.appliedOn).as("the backend is told which session").isEqualTo(42);
        assertThat(session.stale()).isFalse();

        backend.answer = ApplyOutcome.nothingChanged("refused.").andSessionEnded("Closed.");
        assertThat(session.applyTo(backend, shown).message()).isEqualTo("refused. Closed.");
        assertThat(session.stale()).as("the backend closed the connection afterwards").isTrue();
        assertThat(session.tableUnknown()).as("which says nothing about the table").isFalse();
        assertThat(session.editableColumn(1)).isFalse();
        int asked = backend.log.size();
        assertThat(session.applyTo(backend, shown)).isEqualTo(ApplyOutcome.sessionGone(gone));
        assertThat(backend.log).as("and nothing more is sent anywhere").hasSize(asked);

        EditSession told = new EditSession(read, USERS, COLUMNS);
        told.connectionGone(); // the window's word
        assertThat(told.applyTo(backend, shown)).isEqualTo(ApplyOutcome.sessionGone(gone));
        assertThat(backend.log).hasSize(asked);

        EditSession orphan = new EditSession(read, USERS, COLUMNS);
        assertThat(orphan.applyTo(null, shown)).as("no backend is a session that is gone")
                .isEqualTo(ApplyOutcome.sessionGone(gone));
        assertThat(orphan.stale()).isTrue();

        EditSession refused = new EditSession(read, USERS, COLUMNS);
        backend.answer = ApplyOutcome.sessionGone(gone);
        refused.applyTo(backend, shown);
        assertThat(refused.stale()).as("the backend found another session in its place").isTrue();
    }

    @Test
    @DisplayName("the session carries what the backend said of the table's engine to the preview, and says nothing until told")
    void theEngineWithoutTransactionsReachesThePreview() {
        EditSession session = session();
        assertThat(session.undo()).isEqualTo(Undo.WHOLE);

        session.undo(new Undo(Undo.Promise.NONE, "MyISAM"));

        assertThat(session.undo()).isEqualTo(new Undo(Undo.Promise.NONE, "MyISAM"));
        assertThat(Undo.of(new JdbcCore.TableEngine("InnoDB", Answer.YES))).isEqualTo(Undo.WHOLE);
        assertThat(Undo.of(new JdbcCore.TableEngine("MEMORY", Answer.NO)))
                .isEqualTo(new Undo(Undo.Promise.NONE, "MEMORY"));
        assertThat(Undo.of(JdbcCore.TableEngine.UNREAD).promise()).isEqualTo(Undo.Promise.UNKNOWN);
        assertThat(new ApplyOutcome(ApplyOutcome.State.NOTHING_CHANGED, "").tableMayHaveChanged()).isFalse();
        assertThat(new ApplyOutcome(ApplyOutcome.State.REWRITE_NEEDED, "").tableMayHaveChanged()).isFalse();
        assertThat(new ApplyOutcome(ApplyOutcome.State.APPLIED, "").tableMayHaveChanged()).isFalse();
    }

    @Test
    @DisplayName("Grid accessors mirror the result")
    void accessors() {
        EditSession session = session();

        assertThat(session.rowCount()).isEqualTo(3);
        assertThat(session.columnNames()).containsExactly("id", "name", "age");
        assertThat(session.table()).isEqualTo(USERS);
    }
}
