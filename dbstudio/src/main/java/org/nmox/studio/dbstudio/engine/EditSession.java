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
import org.openide.util.NbBundle.Messages;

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
 *
 * <p><b>A cell that is not its value.</b> Some cells show something in
 * a value's place: SQL NULL, a byte count for binary, a long text cut
 * short ({@link CellMarks}). A row is addressed by the text of its key
 * cells, so a row any of whose key cells is one of those takes no edit
 * at all ({@link #editable}): the statement would look for a row whose
 * key IS the shown text, and can find another one (measured, 3.14
 * second review). A binary or cut-short cell takes no edit either:
 * what the person would be editing is not what the table holds. Each
 * says so in the cell's tooltip ({@link #readOnlyReason}).
 *
 * <p><b>One connection.</b> A grid is applied on the connection that
 * read it ({@link #readOn}, {@link SessionIds}). When that one is gone,
 * whoever ended it, the session is {@link #stale()} and says so.
 */
@Messages({
    // 3.14: the two per-cell reasons, shown as the cell's tooltip
    "EditSession_keyNotShown=This row cannot be edited here: the grid does not show its key column {0} as the value the table stores (it is binary, cut short, or NULL), so the row could not be addressed.",
    "EditSession_cellNotShown=This cell cannot be edited here: it does not show the value the table stores (it is binary or cut short).",
    // third review: a grid is applied on the connection that read it, or not at all
    "EditSession_sessionGone=This grid was read on a connection that has since been closed or changed, so nothing was run. Re-run the query to edit.",
    // fourth review: a console statement ran on the same connection after the grid was read
    "EditSession_laterStatement=A later statement on this connection may have changed which table a name means or how a value reads, so nothing was run. Re-run the query to edit."
})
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
    private volatile boolean tableUnknown;
    /** True once the connection this grid was read on is known to be gone. */
    private volatile boolean connectionGone;
    /** True once a statement has run that may have changed what this grid's names mean ({@link LaterStatements}). */
    private volatile boolean laterStatement;
    /** Which session of the backend read the grid ({@link QueryResult#session}). */
    private final long readOn;
    /** What a rollback can undo on this table; see {@link #undo()}. */
    private volatile Undo undo = Undo.WHOLE;
    private final Map<Cell, String> edits = new HashMap<>();
    /** The question that goes with each statement built here, by its text; see {@link #readBacksOf}. */
    private final Map<String, ReadBack> readBacks = new java.util.concurrent.ConcurrentHashMap<>();
    /** Whose rule says when two column names are the same; null compares without case. */
    private final DbEngine engine;
    /** Which cells are not the value the table stores. */
    private final CellMarks marks;
    /** The grid columns that are primary-key columns of the table. */
    private final List<Integer> keyColumns;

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
        this(null, result, table, columns, backslashEscapes);
    }

    /**
     * @param engine the engine whose rule decides when a grid label and a
     *               table column are the same name ({@link Names}); null
     *               compares without letter case
     */
    public EditSession(DbEngine engine, QueryResult result, TableInfo table, List<ColumnInfo> columns,
            boolean backslashEscapes) {
        Objects.requireNonNull(result, "result");
        this.engine = engine;
        this.backslashEscapes = backslashEscapes;
        this.table = Objects.requireNonNull(table, "table");
        this.columns = List.copyOf(columns);
        this.columnNames = result.columnNames(); // already immutable
        this.originalRows = result.rows();
        this.marks = result.marks();
        this.readOn = result.session();
        List<Integer> keys = new java.util.ArrayList<>();
        for (int i = 0; i < columnNames.size(); i++) {
            ColumnInfo info = columnNamed(columnNames.get(i));
            if (info != null && info.primaryKey()) {
                keys.add(i);
            }
        }
        this.keyColumns = List.copyOf(keys);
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
        if (stale() || column < 0 || column >= columnNames.size()) {
            return false; // a grid that no longer shows the table takes no more edits
        }
        ColumnInfo info = columnNamed(columnNames.get(column));
        return info != null && !info.primaryKey();
    }

    /**
     * Whether this one cell accepts an edit: its column does
     * ({@link #editableColumn}), every key cell of its row is the value
     * the table stores, and so is the cell itself, unless it is SQL NULL
     * (a NULL is replaced whole by whatever is typed). The table model
     * asks this for {@code isCellEditable}.
     */
    public boolean editable(int row, int column) {
        return editableColumn(column) && row >= 0 && row < originalRows.size()
                && unshownKey(row) < 0 && !shownInPlace(row, column);
    }

    /**
     * Why a cell whose column takes edits does not: the sentence for its
     * tooltip, or null when the cell is editable or its column is not
     * one that could be (the grid's own tooltip covers those).
     */
    public String readOnlyReason(int row, int column) {
        if (!editableColumn(column) || row < 0 || row >= originalRows.size()) {
            return null;
        }
        int key = unshownKey(row);
        if (key >= 0) {
            return Bundle.EditSession_keyNotShown(columnNames.get(key));
        }
        return shownInPlace(row, column) ? Bundle.EditSession_cellNotShown() : null;
    }

    /**
     * The first key column whose cell in every row is not the stored
     * value, or -1: when there is one, no row of this grid can be
     * addressed, and the gate says so for the whole grid.
     */
    int keyNeverShown() {
        if (originalRows.isEmpty()) {
            return -1;
        }
        int first = -1;
        for (int row = 0; row < originalRows.size(); row++) {
            int key = unshownKey(row);
            if (key < 0) {
                return -1;
            }
            if (first < 0) {
                first = key;
            }
        }
        return first;
    }

    /** The first key column whose cell in this row is not the stored value, or -1. */
    private int unshownKey(int row) {
        for (int key : keyColumns) {
            if (!marks.at(row, key).isValue()) {
                return key;
            }
        }
        return -1;
    }

    /** True when the cell shows a byte count or a cut-short text in its value's place. */
    private boolean shownInPlace(int row, int column) {
        CellMarks.Shown shown = marks.at(row, column);
        return shown == CellMarks.Shown.BINARY || shown == CellMarks.Shown.TRUNCATED;
    }

    /**
     * Records that the user set the cell to {@code newValue}
     * ({@code null} is normalized to the grid's {@code "NULL"} text).
     * Setting a cell back to its original text clears its dirty state.
     * A cell that takes no edit ({@link #editable}) keeps none: the grid
     * never offers one, and nothing else may slip one in.
     */
    public void edit(int row, int column, String newValue) {
        Objects.checkIndex(row, originalRows.size());
        Objects.checkIndex(column, columnNames.size());
        if (unshownKey(row) >= 0 || shownInPlace(row, column)) {
            return;
        }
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
        List<UpdateBuilder.Built> built = byRow.entrySet().stream()
                .map(rowEdits -> UpdateBuilder.build(engine, table, columns, columnNames,
                        originalRows.get(rowEdits.getKey()), rowEdits.getValue(), backslashEscapes,
                        column -> new CellMarks.Cell(originalText(rowEdits.getKey(), column),
                                marks.at(rowEdits.getKey(), column))))
                .toList();
        built.forEach(one -> readBacks.put(one.sql(), one.readBack()));
        return built.stream().map(UpdateBuilder.Built::sql).toList();
    }

    /**
     * For each statement shown, the question whether its row then holds
     * what was typed; null for a text this session did not build. Found by
     * the statement's own text, which says the row, the columns and the
     * values: what the user edited between the preview and its Apply cannot
     * put another question beside it.
     */
    List<ReadBack> readBacksOf(List<String> shown) {
        return shown.stream().map(readBacks::get).toList();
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
     * addresses and compares against them. It is stale as well when the
     * session it was read on is gone, before the Apply or because of it
     * ({@link ApplyOutcome#sessionEnded}). Off the EDT, like every
     * backend call.
     *
     * @param backend the backend that read the grid; null when there is
     *                none any more, which is a session that is gone
     */
    public ApplyOutcome applyTo(DbBackend backend, List<String> shown) {
        return applyTo(backend, shown, new ApplyTicket(""));
    }

    /**
     * The same Apply for a window that can cancel it: {@code ticket} is
     * this Apply's alone, and a Cancel asked of it at any moment since it
     * was made stops the statements not yet sent
     * ({@link ApplyTicket}). The ticket is told the backend, and told
     * when there is an outcome.
     */
    public ApplyOutcome applyTo(DbBackend backend, List<String> shown, ApplyTicket ticket) {
        if (backend != null) {
            ticket.runningOn(backend);
        }
        try {
            return applyNow(backend, shown, ticket);
        } finally {
            ticket.reported();
        }
    }

    private ApplyOutcome applyNow(DbBackend backend, List<String> shown, ApplyTicket ticket) {
        if (tableUnknown) {
            // nothing is run; what the earlier Apply left is still not known
            return new ApplyOutcome(ApplyOutcome.State.CANNOT_TELL, Bundle.JdbcApply_cannotTell());
        }
        if (backend == null) {
            connectionGone = true;
        }
        if (connectionGone) {
            return ApplyOutcome.sessionGone(Bundle.EditSession_sessionGone());
        }
        if (laterStatement) {
            return new ApplyOutcome(ApplyOutcome.State.LATER_STATEMENT, Bundle.EditSession_laterStatement());
        }
        ApplyOutcome outcome = backend.applyEdits(table, shown, readBacksOf(shown), backslashEscapes,
                ticket::cancelled, readOn);
        if (outcome.state() == ApplyOutcome.State.REWRITE_NEEDED) {
            backslashEscapes = false;
        }
        if (outcome.tableMayHaveChanged()) {
            tableUnknown = true;
        }
        if (outcome.sessionEnded()) {
            connectionGone = true;
        }
        if (outcome.state() == ApplyOutcome.State.LATER_STATEMENT) {
            laterStatement = true;
        }
        return outcome;
    }

    /**
     * True once this grid is done with: an Apply left the table in a
     * state it does not show (rows were kept that the refusal could not
     * undo, or DB Studio cannot tell what was changed), or the connection
     * it was read on is gone, or a later statement may have changed what
     * its names mean. A stale session takes no edits
     * ({@link #editableColumn}) and is not applied again; the query has
     * to be re-run.
     */
    public boolean stale() {
        return tableUnknown || connectionGone || laterStatement;
    }

    /**
     * The window's word after a console run, or a refresh, on the
     * connection this grid was read on: stale when that run moved the
     * session's number on ({@link DbBackend#movedOnFrom}).
     */
    public void ranSince(DbBackend backend) {
        if (backend.movedOnFrom(readOn)) {
            laterStatement = true;
        }
    }

    /** True when a later statement is why this grid is {@link #stale()}, and nothing worse is. */
    public boolean laterStatement() {
        return laterStatement && !tableUnknown && !connectionGone;
    }

    /** True once an Apply left the table in a state this grid does not show: the first of the three ways to be {@link #stale()}. */
    public boolean tableUnknown() {
        return tableUnknown;
    }

    /** The session of the backend that read this grid; {@link SessionIds#NONE} when it was not said. */
    public long readOn() {
        return readOn;
    }

    /**
     * The window's word that the connection this grid was read on is
     * gone: it was disconnected, its settings were edited, it was
     * removed, or the project changed. Stale from then on, whatever
     * connection comes next under the same name.
     */
    public void connectionGone() {
        connectionGone = true;
    }

    /**
     * What a rollback can undo on this table, as the backend said when
     * the grid was armed ({@link DbBackend#undo}). The preview reads it,
     * so that what Apply cannot promise is said before Apply is pressed.
     */
    public Undo undo() {
        return undo;
    }

    /** Records what the backend said of the table's engine. */
    public void undo(Undo said) {
        this.undo = Objects.requireNonNull(said, "undo");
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
        return Names.column(engine, columns, name);
    }
}
