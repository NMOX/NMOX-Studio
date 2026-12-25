package org.nmox.studio.apiclient.ui;

import java.util.List;
import javax.swing.DefaultCellEditor;
import javax.swing.JComboBox;
import javax.swing.JTable;
import javax.swing.table.AbstractTableModel;
import org.nmox.studio.apiclient.model.ApiModel.Keep;
import org.openide.util.NbBundle.Messages;

/**
 * The grid behind the Keep tab: which value of the answer is kept, and
 * under which variable. A blank trailing row adds one when filled.
 */
@Messages({
    "KeepTableModel_on=On",
    "KeepTableModel_variable=Variable",
    "KeepTableModel_where=Where",
    "KeepTableModel_path=Path or Header",
    "KeepTableModel_json=JSON body",
    "KeepTableModel_header=Header"
})
final class KeepTableModel extends AbstractTableModel {

    static final int WHERE = 2;

    private final List<Keep> keeps;
    private final Runnable onChange;

    KeepTableModel(List<Keep> keeps, Runnable onChange) {
        this.keeps = keeps;
        this.onChange = onChange;
    }

    @Override
    public int getRowCount() {
        return keeps.size() + 1;
    }

    @Override
    public int getColumnCount() {
        return 4;
    }

    @Override
    public String getColumnName(int col) {
        return switch (col) {
            case 0 -> Bundle.KeepTableModel_on();
            case 1 -> Bundle.KeepTableModel_variable();
            case WHERE -> Bundle.KeepTableModel_where();
            default -> Bundle.KeepTableModel_path();
        };
    }

    @Override
    public Class<?> getColumnClass(int col) {
        return col == 0 ? Boolean.class : String.class;
    }

    @Override
    public boolean isCellEditable(int row, int col) {
        return true;
    }

    private static String where(boolean header) {
        return header ? Bundle.KeepTableModel_header() : Bundle.KeepTableModel_json();
    }

    @Override
    public Object getValueAt(int row, int col) {
        Keep k = row < keeps.size() ? keeps.get(row) : new Keep();
        return switch (col) {
            case 0 -> k.enabled;
            case 1 -> k.name;
            case WHERE -> where(k.header);
            default -> k.from;
        };
    }

    @Override
    public void setValueAt(Object value, int row, int col) {
        if (value == null || value.equals(getValueAt(row, col))) {
            return; // looking into the last row does not make one
        }
        boolean added = row >= keeps.size();
        if (added) {
            keeps.add(new Keep());
        }
        Keep k = keeps.get(row);
        switch (col) {
            case 0 -> k.enabled = Boolean.TRUE.equals(value);
            case 1 -> k.name = value.toString().trim();
            case WHERE -> k.header = value.equals(where(true));
            default -> k.from = value.toString().trim();
        }
        if (!added && col != 0 && col != WHERE && k.name.isEmpty() && k.from.isEmpty()) {
            keeps.remove(row); // emptied: how a row is deleted
            fireTableRowsDeleted(row, row);
        } else {
            fireTableRowsUpdated(row, row);
        }
        if (added) {
            fireTableRowsInserted(row + 1, row + 1);
        }
        onChange.run();
    }

    static void install(JTable table) {
        table.getColumnModel().getColumn(0).setMaxWidth(50);
        JComboBox<String> where = new JComboBox<>(new String[]{where(false), where(true)});
        where.getAccessibleContext().setAccessibleName(Bundle.KeepTableModel_where());
        table.getColumnModel().getColumn(WHERE).setCellEditor(new DefaultCellEditor(where));
        table.putClientProperty("terminateEditOnFocusLost", Boolean.TRUE);
    }
}
