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
 * mask to draw: the row holds no value ({@link Row#hidden}). One this
 * machine has stored no value for says so instead ({@link #noValue}): it is
 * what a teammate's file brings, and Send refuses it. Typing in a
 * masked cell replaces the value; committing it empty changes nothing, so a
 * stray double-click cannot blank a credential.
 *
 * <p>Unticking Secret is the one edit that would put a value in the
 * committable file, so the model does not do it: it asks
 * {@link #unmark}, which the panel answers with a confirmation and, for a
 * hidden value, a keychain read off the EDT.
 */
@Messages({
    "VariablesTableModel_secret=Secret",
    "VariablesTableModel_noValue=Not set on this machine",
    "VariablesTableModel_duplicate=A variable named \"{0}\" already exists — the name was not changed.",
    // {0} is a list of variable names
    "VariablesTableModel_notGiven=The keychain gave no value for {0}. Unlock it, or allow the access, and try again."
})
final class VariablesTableModel extends AbstractTableModel {

    static final int NAME = 0;
    static final int VALUE = 1;
    static final int SECRET = 2;

    /** What a secret's value looks like on screen: the same for every value, short or long. */
    static final String MASK = "••••••••";

    private final List<Row> rows;
    private boolean revealed;
    /** Secrets, by the name each had when the dialog opened, with no value stored here. */
    private java.util.Set<String> noValue = java.util.Set.of();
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

    /** Which secrets this machine has no value for; known a moment after the dialog opens. */
    void noValue(java.util.Set<String> names) {
        noValue = names;
        if (!rows.isEmpty()) {
            fireTableRowsUpdated(0, rows.size() - 1); // not "everything changed": a cell being edited stays open
        }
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
        List<String> notGiven = new ArrayList<>();
        for (Row r : rows) {
            if (r.wasSecret && r.hidden()) {
                String value = loaded.get(r.originalName);
                if (value != null && !value.isEmpty()) {
                    r.value = value;
                    r.loaded = value;
                } else if (value != null) {
                    // one is stored here and the keychain did not give it: the
                    // row stays "not known". As an empty text it was one more
                    // edit away from being taken for a value somebody emptied
                    notGiven.add(r.originalName);
                }
            }
        }
        revealed = true;
        if (!notGiven.isEmpty()) {
            problem.accept(Bundle.VariablesTableModel_notGiven(String.join(", ", notGiven)));
        }
        fireTableDataChanged();
    }

    /** Draws the mask again; the rows keep what they hold. */
    void mask() {
        revealed = false;
        fireTableDataChanged();
    }

    /**
     * The panel's answer to {@link #unmark}, with what the keychain said:
     * the row is now plain and holds that value; null, none on this machine,
     * is an empty one. An empty answer is neither: a value is stored and the
     * keychain did not give it, so the row stays secret and the line under
     * the table says why.
     */
    void makePlainFromKeychain(Row row, String value) {
        if (value != null && value.isEmpty()) {
            problem.accept(Bundle.VariablesTableModel_notGiven(row.originalName));
            return;
        }
        row.loaded = value;
        makePlain(row, value);
    }

    /** The row is now plain, holding {@code value}. */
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
            // the Params and Headers grids' own words (PairTableModel)
            case NAME -> Bundle.PairTableModel_name();
            case VALUE -> Bundle.PairTableModel_value();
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
            case VALUE -> masked(rowIndex) ? r.hidden() && noValue.contains(String.valueOf(r.originalName))
                    ? Bundle.VariablesTableModel_noValue() : MASK : r.value == null ? "" : r.value;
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
                if (text.isEmpty() && masked(rowIndex)) {
                    return; // an empty commit in a masked cell is not an edit
                }
                if (text.isEmpty() && r.wasSecret && r.secret && r.loaded == null) {
                    // the value was never shown (the keychain gave none): emptying the cell is not
                    // emptying it, and what was typed here before is taken back
                    r.value = null;
                    fireTableRowsUpdated(rowIndex, rowIndex);
                    return;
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
