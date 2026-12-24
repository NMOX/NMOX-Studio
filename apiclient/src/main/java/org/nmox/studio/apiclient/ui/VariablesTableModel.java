package org.nmox.studio.apiclient.ui;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import javax.swing.table.AbstractTableModel;
import org.nmox.studio.apiclient.api.VariableEdits;
import org.nmox.studio.apiclient.api.VariableEdits.Row;
import org.openide.util.NbBundle.Messages;

/**
 * The Variables dialog's table: Name, Value, Secret.
 *
 * <p>A secret's value is drawn as {@link #MASK} unless the user asked to see
 * the values, and a secret whose value was never loaded has nothing BUT the
 * mask to draw: the row holds no value ({@link Row#hidden}). Typing in a
 * masked cell replaces the value; committing it empty changes nothing, so a
 * stray double-click cannot blank a credential.
 *
 * <p>Unticking Secret is the one edit that would put a value in the
 * committable file, so the model does not do it: it asks
 * {@link #unmark}, which the panel answers with a confirmation and, for a
 * hidden value, a keychain read off the EDT.
 */
@Messages({
    "VariablesTableModel_name=Name",
    "VariablesTableModel_value=Value",
    "VariablesTableModel_secret=Secret",
    "VariablesTableModel_duplicate=A variable named \"{0}\" already exists — the name was not changed."
})
final class VariablesTableModel extends AbstractTableModel {

    static final int NAME = 0;
    static final int VALUE = 1;
    static final int SECRET = 2;

    /** What a secret's value looks like on screen: the same for every secret, set or not. */
    static final String MASK = "••••••••";

    private final List<Row> rows;
    private boolean revealed;
    /** Asked when Secret is unticked on a row that was, or is being made, secret. */
    private Consumer<Row> unmark = row -> { };
    /** Told what the model refused, or null when the last edit was accepted. */
    private Consumer<String> problem = text -> { };

    VariablesTableModel(List<Row> rows) {
        this.rows = new ArrayList<>(rows);
    }

    void onUnmark(Consumer<Row> unmark) {
        this.unmark = unmark;
    }

    void onProblem(Consumer<String> problem) {
        this.problem = problem;
    }

    List<Row> rows() {
        return rows;
    }

    Row row(int index) {
        return rows.get(index);
    }

    boolean revealed() {
        return revealed;
    }

    /** True when the cell shows the mask and its editor must start empty. */
    boolean masked(int row) {
        return rows.get(row).secret && !revealed;
    }

    /** A new, empty, plain row at the end; its index. */
    int add() {
        rows.add(new Row(null, false, ""));
        fireTableRowsInserted(rows.size() - 1, rows.size() - 1);
        return rows.size() - 1;
    }

    void remove(int index) {
        if (index >= 0 && index < rows.size()) {
            rows.remove(index);
            fireTableRowsDeleted(index, index);
        }
    }

    /** The names of the secrets whose values are still only in the keychain. */
    List<String> hiddenNames() {
        List<String> names = new ArrayList<>();
        for (Row r : rows) {
            if (r.wasSecret && r.hidden()) {
                names.add(r.originalName);
            }
        }
        return names;
    }

    /**
     * Shows the secrets' values. {@code loaded} is what the keychain holds,
     * by the name each secret had when the dialog opened; a value the user
     * already typed is theirs and stays.
     */
    void reveal(Map<String, String> loaded) {
        for (Row r : rows) {
            if (r.wasSecret && r.hidden()) {
                String value = loaded.get(r.originalName);
                r.value = value == null ? "" : value;
                r.loaded = r.value;
            }
        }
        revealed = true;
        fireTableDataChanged();
    }

    /** Draws the mask again; the rows keep what they hold. */
    void mask() {
        revealed = false;
        fireTableDataChanged();
    }

    /** The row is now plain, holding {@code value}: the panel's answer to {@link #unmark}. */
    void makePlain(Row row, String value) {
        row.value = value == null ? "" : value;
        row.secret = false;
        int at = rows.indexOf(row);
        if (at >= 0) {
            fireTableRowsUpdated(at, at);
        }
    }

    @Override
    public int getRowCount() {
        return rows.size();
    }

    @Override
    public int getColumnCount() {
        return 3;
    }

    @Override
    public String getColumnName(int column) {
        return switch (column) {
            case NAME -> Bundle.VariablesTableModel_name();
            case VALUE -> Bundle.VariablesTableModel_value();
            default -> Bundle.VariablesTableModel_secret();
        };
    }

    @Override
    public Class<?> getColumnClass(int column) {
        return column == SECRET ? Boolean.class : String.class;
    }

    @Override
    public boolean isCellEditable(int row, int column) {
        return true;
    }

    @Override
    public Object getValueAt(int rowIndex, int column) {
        Row r = rows.get(rowIndex);
        return switch (column) {
            case NAME -> r.name;
            case VALUE -> masked(rowIndex) ? MASK : r.value == null ? "" : r.value;
            default -> r.secret;
        };
    }

    @Override
    public void setValueAt(Object value, int rowIndex, int column) {
        Row r = rows.get(rowIndex);
        problem.accept(null);
        switch (column) {
            case NAME -> {
                String name = value == null ? "" : value.toString().trim();
                for (Row other : rows) {
                    if (other != r && !name.isEmpty() && name.equals(other.name)) {
                        problem.accept(Bundle.VariablesTableModel_duplicate(name));
                        return;
                    }
                }
                r.name = name;
            }
            case VALUE -> {
                String text = value == null ? "" : value.toString();
                if (masked(rowIndex) && text.isEmpty()) {
                    return; // an empty commit in a masked cell is not an edit
                }
                r.value = text;
            }
            default -> {
                boolean secret = Boolean.TRUE.equals(value);
                if (secret) {
                    r.secret = true;
                } else if (r.secret) {
                    unmark.accept(r);
                    return; // the panel calls makePlain when the user agrees
                }
            }
        }
        fireTableRowsUpdated(rowIndex, rowIndex);
    }

    /** What OK means for these rows: see {@link VariableEdits#plan}. */
    VariableEdits.Plan plan(org.nmox.studio.apiclient.model.ApiModel.Environment env) {
        return VariableEdits.plan(env, rows);
    }
}
