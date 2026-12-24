package org.nmox.studio.dbstudio.engine;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.SortedMap;
import java.util.TreeMap;
import org.nmox.studio.dbstudio.model.ColumnInfo;
import org.nmox.studio.dbstudio.model.DbEngine;
import org.nmox.studio.dbstudio.model.TableInfo;

/**
 * The dirty state of one editable result grid: which cells the user
 * changed and what {@code UPDATE} statements those changes translate
 * to. Pure model — no Swing, fully unit-testable; the grid's table
 * model delegates here and the (coverage-excluded) TopComponent only
 * wires buttons to {@link #statements}, {@link #revert} and
 * {@link #dirtyCount}.
 *
 * <p><b>The NULL convention</b>, inherited from the grid itself: the
 * engine stringifies SQL {@code NULL} as the text {@code "NULL"}
 * ({@link QueryResult#rows}), so this session speaks the same dialect
 * in both directions — {@link #valueAt} renders an absent cell as
 * {@code "NULL"}, and a user who types {@code NULL} into a cell means
 * SQL {@code NULL} ({@link #statements} passes it to
 * {@link UpdateBuilder} as a Java {@code null}, which renders the
 * {@code NULL} keyword). The four-letter string {@code 'NULL'} is
 * therefore not enterable through the grid — the same deliberate
 * ambiguity-refusal as UpdateBuilder's primary-key rule.
 *
 * <p>Editing a cell back to its original text un-dirties it — the
 * session tracks differences, not gestures. {@link #statements} emits
 * one primary-key-scoped UPDATE per dirty row, rows in ascending grid
 * order (deterministic), and propagates {@link UpdateBuilder}'s
 * {@link IllegalArgumentException} refusals verbatim — those messages
 * were written for the status bar.
 */
public final class EditSession {

    /** One grid cell, identified by model row and column. */
    private record Cell(int row, int column) {
    }

    private final TableInfo table;
    private final List<ColumnInfo> columns;
    private final List<String> columnNames;
    private final List<List<String>> originalRows;
    /** How the statements' literals are written; Apply changes it when the session's mode has crossed. */
    private volatile boolean backslashEscapes;
    /** True once an Apply may have changed the table and left this grid showing something else. */
    private volatile boolean stale;
    /** The table's storage engine when it has no transactions (MySQL, MariaDB), else null. */
    private volatile String engineWithoutTransactions;
    private final Map<Cell, String> edits = new HashMap<>();

    /**
     * @param result  the grid being edited; its rows are the "original"
     *                values every edit is compared against
     * @param table   the one table the query selected from
     * @param columns the table's column metadata (types + PK flags)
     */
    public EditSession(QueryResult result, TableInfo table, List<ColumnInfo> columns) {
        this(result, table, columns, true);
    }

    /**
     * @param backslashEscapes how the session read a backslash in a string
     *                         literal when the edit was armed; it matters
     *                         on MySQL and MariaDB only (see
     *                         {@link UpdateBuilder#update(DbEngine, TableInfo,
     *                         List, List, List, Map, boolean)})
     */
    public EditSession(QueryResult result, TableInfo table, List<ColumnInfo> columns,
            boolean backslashEscapes) {
        Objects.requireNonNull(result, "result");
        this.backslashEscapes = backslashEscapes;
        this.table = Objects.requireNonNull(table, "table");
        this.columns = List.copyOf(columns);
        this.columnNames = result.columnNames(); // already immutable
        this.originalRows = result.rows();
    }

    /** The table the UPDATEs will target. */
    public TableInfo table() {
        return table;
    }

    /** The grid's column labels, in grid order. */
    public List<String> columnNames() {
        return columnNames;
    }

    /** How many rows the grid holds. */
    public int rowCount() {
        return originalRows.size();
    }

    /**
     * Whether the given grid column accepts edits at all: it must be a
     * real column of the table (not an alias or expression) and not
     * part of the primary key (the key addresses the row being
     * updated). The table model uses this for
     * {@code isCellEditable}, so UpdateBuilder's corresponding
     * refusals are unreachable from the UI — but still enforced.
     */
    public boolean editableColumn(int column) {
        if (stale || column < 0 || column >= columnNames.size()) {
            return false; // a grid that no longer shows the table takes no more edits
        }
        ColumnInfo info = columnNamed(columnNames.get(column));
        return info != null && !info.primaryKey();
    }

    /**
     * Records that the user set the cell to {@code newValue}
     * ({@code null} is normalized to the grid's {@code "NULL"} text).
     * Setting a cell back to its original text clears its dirty state.
     */
    public void edit(int row, int column, String newValue) {
        Objects.checkIndex(row, originalRows.size());
        Objects.checkIndex(column, columnNames.size());
        String normalized = newValue == null ? "NULL" : newValue;
        Cell cell = new Cell(row, column);
        if (normalized.equals(originalText(row, column))) {
            edits.remove(cell);
        } else {
            edits.put(cell, normalized);
        }
    }

    /** The text the grid should show for a cell: the edit if dirty, else the original. */
    public String valueAt(int row, int column) {
        String edited = edits.get(new Cell(row, column));
        return edited != null ? edited : originalText(row, column);
    }

    /** True when the cell currently differs from its original value. */
    public boolean isDirty(int row, int column) {
        return edits.containsKey(new Cell(row, column));
    }

    /** How many cells currently differ from their original values. */
    public int dirtyCount() {
        return edits.size();
    }

    /** How many distinct rows have at least one dirty cell. */
    public int dirtyRowCount() {
        return (int) edits.keySet().stream().mapToInt(Cell::row).distinct().count();
    }

    /** Forgets every edit; the grid shows original values again. */
    public void revert() {
        edits.clear();
    }

    /**
     * One primary-key-scoped {@code UPDATE} per dirty row, rows in
     * ascending grid order — same edits, same statements, always.
     * A cell edited to the text {@code NULL} becomes SQL {@code NULL}
     * (see the class javadoc's NULL convention).
     *
     * @throws IllegalArgumentException whenever {@link UpdateBuilder}
     *         refuses — the message is status-bar-ready; show it
     *         verbatim
     */
    public List<String> statements(DbEngine engine) {
        SortedMap<Integer, SortedMap<Integer, String>> byRow = new TreeMap<>();
        for (Map.Entry<Cell, String> edit : edits.entrySet()) {
            byRow.computeIfAbsent(edit.getKey().row(), r -> new TreeMap<>())
                    .put(edit.getKey().column(),
                            "NULL".equals(edit.getValue()) ? null : edit.getValue());
        }
        return byRow.entrySet().stream()
                .map(rowEdits -> UpdateBuilder.update(engine, table, columns, columnNames,
                        originalRows.get(rowEdits.getKey()), rowEdits.getValue(), backslashEscapes))
                .toList();
    }

    /**
     * Apply: runs the statements the user was shown, under the backend's
     * rule that each changes exactly one row or nothing is changed
     * ({@link DbBackend#applyEdits}).
     *
     * <p>{@code shown} is what {@link #statements} returned for the
     * preview; this never builds statements of its own, so what was shown
     * is what runs. When the backend answers
     * {@link ApplyOutcome.State#REWRITE_NEEDED} (a MySQL or MariaDB session
     * that stopped reading a backslash as an escape after the grid was
     * armed), nothing ran, the edits stay, and this session from now on
     * writes its literals with no backslash in them: the next call to
     * {@link #statements}, which is the next preview, shows the statements
     * as they will run. A mode that could not be READ is not that answer:
     * nothing is rewritten for a session that may not have changed.
     *
     * <p>When the backend answers that the table may have been changed
     * without the edits being applied as shown
     * ({@link ApplyOutcome#tableMayHaveChanged}), this session is
     * {@link #stale()} from then on: its original values are no longer
     * known to be the table's, and every statement it could build
     * addresses and compares against them. Off the EDT, like every
     * backend call.
     */
    public ApplyOutcome applyTo(DbBackend backend, List<String> shown) {
        if (stale) {
            // nothing is run; what the earlier Apply left is still not known
            return new ApplyOutcome(ApplyOutcome.State.CANNOT_TELL, Bundle.JdbcApply_cannotTell());
        }
        ApplyOutcome outcome = backend.applyEdits(table, shown, backslashEscapes);
        if (outcome.state() == ApplyOutcome.State.REWRITE_NEEDED) {
            backslashEscapes = false;
        }
        if (outcome.tableMayHaveChanged()) {
            stale = true;
        }
        return outcome;
    }

    /**
     * True once an Apply left the table in a state this grid does not
     * show: rows were kept that the refusal could not undo, or DB Studio
     * cannot tell what was changed. A stale session takes no edits
     * ({@link #editableColumn}) and is not applied again; the query has
     * to be re-run.
     */
    public boolean stale() {
        return stale;
    }

    /**
     * The table's storage engine when it has no transactions, as the
     * backend said when the grid was armed
     * ({@link DbBackend#engineWithoutTransactions}); null otherwise. The
     * preview reads it, so that what Apply cannot promise is said before
     * Apply is pressed.
     */
    public String engineWithoutTransactions() {
        return engineWithoutTransactions;
    }

    /** Records what the backend said of the table's engine; null for "it has transactions, or would not say". */
    public void engineWithoutTransactions(String engine) {
        this.engineWithoutTransactions = engine;
    }

    private String originalText(int row, int column) {
        List<String> cells = originalRows.get(row);
        if (column >= cells.size()) {
            return "NULL"; // ragged row, same convention as the read-only grid
        }
        String value = cells.get(column);
        return value == null ? "NULL" : value;
    }

    private ColumnInfo columnNamed(String name) {
        for (ColumnInfo column : columns) {
            if (column.name().equalsIgnoreCase(name)) {
                return column;
            }
        }
        return null;
    }
}
