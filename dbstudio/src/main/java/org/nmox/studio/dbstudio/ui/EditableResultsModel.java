package org.nmox.studio.dbstudio.ui;

import java.util.Objects;
import javax.swing.table.AbstractTableModel;
import org.nmox.studio.dbstudio.engine.EditSession;

/**
 * The editable sibling of {@link ResultsTableModel}: one gated result
 * grid backed by an {@link EditSession}. Cells are editable exactly
 * when the session says the column is a real, non-primary-key table
 * column; every committed edit lands in the session (which un-dirties
 * a cell edited back to its original text) and pings
 * {@code dirtyChanged} so the toolbar chip and Apply/Revert buttons
 * can follow.
 *
 * <p>Pure model logic, headless-testable; the JTable, tint renderer
 * and buttons live in the (coverage-excluded) TopComponent.
 */
final class EditableResultsModel extends AbstractTableModel {

    private final transient EditSession session;
    private final transient Runnable dirtyChanged;

    EditableResultsModel(EditSession session, Runnable dirtyChanged) {
        this.session = Objects.requireNonNull(session, "session");
        this.dirtyChanged = Objects.requireNonNull(dirtyChanged, "dirtyChanged");
    }

    /** The session tracking this grid's edits. */
    EditSession session() {
        return session;
    }

    @Override
    public int getRowCount() {
        return session.rowCount();
    }

    @Override
    public int getColumnCount() {
        return session.columnNames().size();
    }

    @Override
    public String getColumnName(int column) {
        return session.columnNames().get(column);
    }

    @Override
    public Class<?> getColumnClass(int columnIndex) {
        return String.class;
    }

    /**
     * Real, non-primary-key table columns only, and only in a row whose
     * key the grid shows as the value the table stores — the session
     * decides, cell by cell.
     */
    @Override
    public boolean isCellEditable(int rowIndex, int columnIndex) {
        return session.editable(rowIndex, columnIndex);
    }

    /**
     * Why this cell takes no edit although its column does (a key shown
     * as a byte count, a text cut short): the sentence for the cell's
     * tooltip, or null when there is nothing to add to the grid's own.
     */
    String readOnlyReason(int rowIndex, int columnIndex) {
        return session.readOnlyReason(rowIndex, columnIndex);
    }

    @Override
    public Object getValueAt(int rowIndex, int columnIndex) {
        return session.valueAt(rowIndex, columnIndex);
    }

    @Override
    public void setValueAt(Object aValue, int rowIndex, int columnIndex) {
        session.edit(rowIndex, columnIndex, aValue == null ? null : aValue.toString());
        fireTableCellUpdated(rowIndex, columnIndex);
        dirtyChanged.run();
    }

    /** True when the cell holds an uncommitted edit — feeds the tint renderer. */
    boolean isDirty(int rowIndex, int columnIndex) {
        return session.isDirty(rowIndex, columnIndex);
    }

    /** Forgets every pending edit and repaints the grid. */
    void revertAll() {
        session.revert();
        fireTableDataChanged();
        dirtyChanged.run();
    }

    /**
     * Called on the EDT after an Apply left the session stale: any cell
     * editor still open is over a cell that no longer takes edits, so the
     * grid is repainted, and the strip is told so the chip and the
     * buttons say it.
     */
    void staleChanged() {
        fireTableDataChanged();
        dirtyChanged.run();
    }
}
