package org.nmox.studio.apiclient.ui;

import java.awt.BorderLayout;
import java.awt.CardLayout;
import java.awt.FlowLayout;
import java.io.File;
import java.util.List;
import java.util.function.Supplier;
import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTable;
import javax.swing.table.AbstractTableModel;
import org.nmox.studio.apiclient.api.FormFiles;
import org.nmox.studio.apiclient.model.ApiModel.Part;
import org.nmox.studio.apiclient.model.ApiModel.Request;
import org.nmox.studio.core.util.PlainTables;
import org.openide.util.NbBundle.Messages;

/**
 * The Body tab: the text editor, or the rows of a form. The choice is the
 * request's own, and changing it loses neither.
 *
 * <p>Choosing a file writes its PATH into the row, from the project's
 * folder when the file is inside it, so the row means the same file on a
 * teammate's machine. Nothing is read here.
 */
@Messages({
    "FormPanel_text=Text",
    "FormPanel_form=Form",
    "FormPanel_kindA11y=What the body is",
    "FormPanel_a11y=Form fields",
    "FormPanel_choose=Choose File…",
    "FormPanel_chooseTitle=Choose a File to Send",
    "FormPanel_file=File"
})
final class FormPanel extends JPanel {

    private static final String TEXT = "text";
    private static final String FORM = "form";

    final JComboBox<String> kind =
            new JComboBox<>(new String[]{Bundle.FormPanel_text(), Bundle.FormPanel_form()});
    final JTable table = PlainTables.disableHtml(new JTable());
    final JButton choose = new JButton(Bundle.FormPanel_choose());
    /** EDT. Asks for a file; null is a Cancel. A field so that a test can answer. */
    Supplier<File> chooser;

    private final CardLayout cards = new CardLayout();
    private final JPanel body = new JPanel(cards);
    private final Supplier<File> dir;
    private final Runnable onChange;
    private Request request;

    /**
     * @param text the text body's editor
     * @param dir the workspace's folder
     * @param onChange after every edit of the request
     */
    FormPanel(JScrollPane text, Supplier<File> dir, Runnable onChange) {
        super(new BorderLayout());
        this.dir = dir;
        this.onChange = onChange;
        this.chooser = () -> new org.openide.filesystems.FileChooserBuilder(FormPanel.class)
                .setTitle(Bundle.FormPanel_chooseTitle())
                .setFilesOnly(true)
                .setDefaultWorkingDirectory(dir.get())
                .showOpenDialog();
        kind.getAccessibleContext().setAccessibleName(Bundle.FormPanel_kindA11y());
        table.getAccessibleContext().setAccessibleName(Bundle.FormPanel_a11y());
        table.putClientProperty("terminateEditOnFocusLost", true);
        JPanel top = new JPanel(new FlowLayout(FlowLayout.LEADING, 4, 2));
        top.add(kind);
        top.add(choose);
        add(top, BorderLayout.NORTH);
        body.add(text, TEXT);
        body.add(new JScrollPane(table), FORM);
        add(body, BorderLayout.CENTER);
        kind.addActionListener(e -> {
            boolean form = kind.getSelectedIndex() == 1;
            if (request != null && request.sendsForm != form) {
                request.sendsForm = form;
                onChange.run();
            }
            shown(form);
        });
        choose.addActionListener(e -> chooseFile());
        shown(false);
    }

    /** EDT. The rows of this request, and which of the two it sends. */
    void show(Request r) {
        request = null; // what the combo says next is the request's word, not an edit
        table.setModel(new Rows(r.form, onChange));
        table.getColumnModel().getColumn(0).setMaxWidth(60);
        table.getColumnModel().getColumn(Rows.FILE).setMaxWidth(80);
        kind.setSelectedIndex(r.sendsForm ? 1 : 0);
        shown(r.sendsForm);
        request = r;
    }

    private void shown(boolean form) {
        cards.show(body, form ? FORM : TEXT);
        choose.setVisible(form);
    }

    /**
     * EDT. The chosen file's path, in the row being filled in or in a new
     * one. A row that holds a text is not that row: the text is somebody's
     * work, and it is not written over.
     */
    private void chooseFile() {
        Request r = request;
        if (r == null) {
            return;
        }
        int row = table.isEditing() ? table.getEditingRow() : table.getSelectedRow();
        if (table.isEditing()) {
            table.getCellEditor().stopCellEditing(); // a name just typed is kept
        }
        Part part = row >= 0 && row < r.form.size() ? r.form.get(row) : null;
        File chosen = chooser.get();
        if (chosen == null || request != r) {
            return;
        }
        if (part == null || !r.form.contains(part) || !part.file && !Rows.blank(part.value)) {
            part = new Part();
            r.form.add(part);
        }
        if (part.name == null || part.name.isBlank()) {
            part.name = "file"; // a row with no name is not sent
        }
        part.file = true;
        part.type = ""; // the type said what the file before this one was
        part.value = FormFiles.written(chosen, dir.get());
        ((AbstractTableModel) table.getModel()).fireTableDataChanged();
        int at = r.form.indexOf(part);
        table.setRowSelectionInterval(at, at);
        onChange.run();
    }

    /** On, name, whether the value is a file's path, value; the blank last row becomes a new one. */
    static final class Rows extends AbstractTableModel {

        static final int FILE = 2;
        private final List<Part> parts;
        private final Runnable onChange;

        Rows(List<Part> parts, Runnable onChange) {
            this.parts = parts;
            this.onChange = onChange;
        }

        @Override
        public int getRowCount() {
            return parts.size() + 1;
        }

        @Override
        public int getColumnCount() {
            return 4;
        }

        @Override
        public String getColumnName(int col) {
            return switch (col) {
                case 0 -> Bundle.PairTableModel_on();
                case 1 -> Bundle.PairTableModel_name();
                case FILE -> Bundle.FormPanel_file();
                default -> Bundle.PairTableModel_value();
            };
        }

        @Override
        public Class<?> getColumnClass(int col) {
            return col == 0 || col == FILE ? Boolean.class : String.class;
        }

        @Override
        public boolean isCellEditable(int row, int col) {
            return true;
        }

        @Override
        public Object getValueAt(int row, int col) {
            Part p = row < parts.size() ? parts.get(row) : new Part();
            return switch (col) {
                case 0 -> p.enabled;
                case 1 -> p.name == null ? "" : p.name;
                case FILE -> p.file;
                default -> p.value == null ? "" : p.value;
            };
        }

        @Override
        public void setValueAt(Object value, int row, int col) {
            int before = parts.size();
            Part p;
            if (row < parts.size()) {
                p = parts.get(row);
            } else if (col == 0 || value == null || value.toString().isEmpty() || Boolean.FALSE.equals(value)) {
                return; // no row out of an edit that says nothing
            } else {
                p = new Part();
                parts.add(p);
            }
            switch (col) {
                case 0 -> p.enabled = Boolean.TRUE.equals(value);
                case 1 -> p.name = String.valueOf(value);
                case FILE -> {
                    p.type = p.file == Boolean.TRUE.equals(value) ? p.type : "";
                    p.file = Boolean.TRUE.equals(value);
                }
                default -> {
                    p.type = p.file && !String.valueOf(value).equals(p.value) ? "" : p.type;
                    p.value = String.valueOf(value);
                }
            }
            // each change is told as what it is: "everything changed" would lose the selected row
            if (blank(p.name) && blank(p.value) && (col == 1 || col == 3 || col == FILE && !p.file)) {
                parts.remove(row); // emptied by hand. Not a row just ticked as a file, which has nothing in it yet
                fireTableRowsDeleted(row, row);
            } else {
                fireTableRowsUpdated(row, row);
                if (parts.size() > before) {
                    fireTableRowsInserted(parts.size(), parts.size());
                }
            }
            onChange.run();
        }

        private static boolean blank(String s) {
            return s == null || s.isEmpty();
        }
    }
}
