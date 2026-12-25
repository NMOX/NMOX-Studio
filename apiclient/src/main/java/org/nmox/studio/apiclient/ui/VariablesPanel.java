package org.nmox.studio.apiclient.ui;

import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.util.List;
import java.util.Map;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.function.Predicate;
import javax.swing.DefaultCellEditor;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JPasswordField;
import javax.swing.JScrollPane;
import javax.swing.JTable;
import javax.swing.table.TableCellEditor;
import javax.swing.table.TableCellRenderer;
import org.nmox.studio.apiclient.api.VariableEdits.Row;
import org.nmox.studio.core.util.PlainDialogs;
import org.nmox.studio.core.util.PlainText;
import org.openide.util.NbBundle.Messages;

/**
 * The Variables dialog: one row per variable, a Secret checkbox on each, and
 * one line saying where a secret is kept.
 *
 * <p>It was a text area of {@code KEY=value} lines, which has no way to say
 * "this one is a secret" and would have had to print every secret to show
 * the rest. The panel never reads the keychain itself: showing the values
 * and making a secret plain both go through {@link #reader}, which the
 * window answers off the EDT. Nothing is read just because the dialog
 * opened.
 */
@Messages({
    "VariablesPanel_note=The value of a secret variable is kept in this machine’s keychain, never in .nmoxapi.json: the file records its name only, and each teammate sets their own.",
    "VariablesPanel_tableA11y=Environment variables",
    "VariablesPanel_secretA11y=Secret: {0}",
    "VariablesPanel_add=Add Variable",
    "VariablesPanel_remove=Remove Variable",
    "VariablesPanel_reveal=Show secret values",
    "VariablesPanel_unmarkConfirm=Make \"{0}\" a plain variable? Its value will be written to .nmoxapi.json, a file that may be committed.",
    "VariablesPanel_unmarkTitle=Stop keeping a secret"
})
final class VariablesPanel extends JPanel {

    private final VariablesTableModel model;
    private final JTable table;
    private final JCheckBox reveal = new JCheckBox(Bundle.VariablesPanel_reveal());
    private final JLabel problem = new JLabel(" ");

    /**
     * Reads secrets' values: the names (as they were when the dialog
     * opened), and where to hand the answer back, ON the EDT. The window's
     * reads the keychain off the EDT; a test's answers at once.
     */
    private final BiConsumer<List<String>, Consumer<Map<String, String>>> reader;
    /** "Make it plain, and write its value to a committable file?" for the named variable. */
    private final Predicate<String> confirmPlain;

    VariablesPanel(List<Row> rows, BiConsumer<List<String>, Consumer<Map<String, String>>> reader,
            Predicate<String> confirmPlain) {
        super(new BorderLayout(0, 8));
        this.reader = reader;
        this.confirmPlain = confirmPlain;
        this.model = new VariablesTableModel(rows);
        this.table = org.nmox.studio.core.util.PlainTables.disableHtml(new JTable(model) {
            @Override
            public TableCellEditor getCellEditor(int row, int column) {
                if (column == VariablesTableModel.VALUE && model.masked(row)) {
                    return maskedEditor();
                }
                return super.getCellEditor(row, column);
            }
        });
        table.getAccessibleContext().setAccessibleName(Bundle.VariablesPanel_tableA11y());
        // every control carries a name: a bare checkbox in a grid reads as
        // "checkbox, ticked" and nothing else. The name is set by the
        // RENDERER, because that is what an accessible table cell asks (it
        // never goes through prepareRenderer), and on the editor's checkbox.
        TableCellRenderer booleans = table.getDefaultRenderer(Boolean.class);
        table.getColumnModel().getColumn(VariablesTableModel.SECRET).setCellRenderer(
                (t, value, selected, focus, row, column) -> {
                    Component c = booleans.getTableCellRendererComponent(t, value, selected, focus, row, column);
                    c.getAccessibleContext().setAccessibleName(
                            Bundle.VariablesPanel_secretA11y(model.row(t.convertRowIndexToModel(row)).name));
                    return c;
                });
        if (table.getDefaultEditor(Boolean.class) instanceof DefaultCellEditor ticks) {
            ticks.getComponent().getAccessibleContext().setAccessibleName(Bundle.VariablesTableModel_secret());
        }
        table.putClientProperty("terminateEditOnFocusLost", Boolean.TRUE);
        table.setFillsViewportHeight(true);
        table.getColumnModel().getColumn(VariablesTableModel.SECRET).setMaxWidth(90);
        // deferred a dispatch: the question is a modal dialog, and the untick
        // arrives from inside the table's own edit commit (the v1.263.0
        // class: a dialog opened inside a Swing notification)
        model.onUnmark(row -> java.awt.EventQueue.invokeLater(() -> unmark(row)));
        // a single space keeps the line's height when there is nothing to say
        model.onProblem(text -> problem.setText(PlainText.plain(text == null ? " " : text)));

        add(PlainDialogs.plain(Bundle.VariablesPanel_note(), Bundle.VariablesPanel_note()), BorderLayout.NORTH);
        JScrollPane scroll = new JScrollPane(table);
        scroll.setPreferredSize(new Dimension(560, 260));
        add(scroll, BorderLayout.CENTER);

        JButton add = new JButton(Bundle.VariablesPanel_add());
        add.getAccessibleContext().setAccessibleName(Bundle.VariablesPanel_add());
        add.addActionListener(e -> addRow());
        JButton remove = new JButton(Bundle.VariablesPanel_remove());
        remove.getAccessibleContext().setAccessibleName(Bundle.VariablesPanel_remove());
        remove.addActionListener(e -> removeSelected());
        reveal.getAccessibleContext().setAccessibleName(Bundle.VariablesPanel_reveal());
        reveal.addActionListener(e -> setRevealed(reveal.isSelected()));
        JPanel buttons = new JPanel(new FlowLayout(FlowLayout.LEADING, 6, 0));
        buttons.add(add);
        buttons.add(remove);
        buttons.add(reveal);
        JPanel south = new JPanel(new BorderLayout(0, 4));
        south.add(buttons, BorderLayout.NORTH);
        south.add(problem, BorderLayout.SOUTH);
        add(south, BorderLayout.SOUTH);
    }

    /**
     * EDT: asks before a secret's value is written to the committable file.
     * No is the default button, so Enter keeps the secret (the v1.98.0
     * safe-default confirm).
     */
    static boolean askPlain(String name) {
        org.openide.NotifyDescriptor d = new org.openide.NotifyDescriptor(
                PlainDialogs.plain(Bundle.VariablesPanel_unmarkConfirm(name), Bundle.VariablesPanel_unmarkTitle()),
                Bundle.VariablesPanel_unmarkTitle(),
                org.openide.NotifyDescriptor.YES_NO_OPTION, org.openide.NotifyDescriptor.WARNING_MESSAGE,
                null, org.openide.NotifyDescriptor.NO_OPTION);
        return org.openide.DialogDisplayer.getDefault().notify(d) == org.openide.NotifyDescriptor.YES_OPTION;
    }

    VariablesTableModel model() {
        return model;
    }

    JTable table() {
        return table;
    }

    JCheckBox revealBox() {
        return reveal;
    }

    /** Ends an edit in progress, so OK takes what is on screen and not what was there before it. */
    void commitEdit() {
        if (table.isEditing()) {
            table.getCellEditor().stopCellEditing();
        }
    }

    private void addRow() {
        commitEdit();
        int at = model.add();
        table.getSelectionModel().setSelectionInterval(at, at);
        table.editCellAt(at, VariablesTableModel.NAME);
    }

    private void removeSelected() {
        commitEdit();
        int at = table.getSelectedRow();
        if (at >= 0) {
            model.remove(table.convertRowIndexToModel(at));
        }
    }

    /** The reveal control: explicit, and the only thing that reads every secret of the environment. */
    void setRevealed(boolean show) {
        commitEdit();
        if (!show) {
            model.mask();
            return;
        }
        List<String> hidden = model.hiddenNames();
        if (hidden.isEmpty()) {
            model.reveal(Map.of());
            return;
        }
        read(hidden, model::reveal);
    }

    /** EDT-confined: keychain reads asked for and not yet answered. */
    private int waiting;
    /** EDT-confined: what OK meant, held until they are. */
    private Runnable afterAnswers;

    private void read(List<String> names, Consumer<Map<String, String>> then) {
        waiting++;
        reader.accept(names, values -> {
            try {
                then.accept(values);
            } finally {
                if (--waiting == 0 && afterAnswers != null) {
                    Runnable held = afterAnswers;
                    afterAnswers = null;
                    held.run();
                }
            }
        });
    }

    /**
     * EDT. Runs {@code ok} now, or as soon as every value the dialog asked
     * the keychain for has come back. Making a secret plain asks for its
     * value and unticks the row only when the answer arrives; an OK pressed
     * before that read the rows with the tick still on and dropped the
     * untick without a word.
     */
    void whenAnswered(Runnable ok) {
        if (waiting == 0) {
            ok.run();
        } else {
            afterAnswers = ok;
        }
    }

    /**
     * Secret was unticked. A value that was in the file when the dialog
     * opened goes back without a question; anything else is about to enter
     * a committable file for the first time, so the user is asked, and a
     * value still only in the keychain is fetched after the yes.
     */
    void unmark(Row row) {
        boolean wasInTheFile = row.originalName != null && !row.wasSecret;
        if (!wasInTheFile && !confirmPlain.test(row.name)) {
            return;
        }
        if (row.hidden() && row.wasSecret) {
            read(List.of(row.originalName),
                    loaded -> model.makePlainFromKeychain(row, loaded.get(row.originalName)));
        } else {
            model.makePlain(row, row.value);
        }
    }

    /** A masked cell's editor: a password field that starts EMPTY, never holding the mask or the value. */
    private TableCellEditor maskedEditor() {
        JPasswordField field = org.nmox.studio.core.util.TextDirection.keepLeftToRight(new JPasswordField());
        field.getAccessibleContext().setAccessibleName(Bundle.PairTableModel_value());
        return new DefaultCellEditor(field) {
            @Override
            public Component getTableCellEditorComponent(JTable t, Object value, boolean selected,
                    int row, int column) {
                field.setText("");
                return field;
            }

            @Override
            public Object getCellEditorValue() {
                return new String(field.getPassword());
            }
        };
    }
}
