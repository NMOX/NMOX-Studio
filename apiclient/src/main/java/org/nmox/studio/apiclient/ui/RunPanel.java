package org.nmox.studio.apiclient.ui;

import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.event.ActionEvent;
import java.awt.event.KeyEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.util.List;
import java.util.function.Consumer;
import javax.swing.AbstractAction;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTable;
import javax.swing.KeyStroke;
import javax.swing.ListSelectionModel;
import javax.swing.table.AbstractTableModel;
import javax.swing.table.DefaultTableCellRenderer;
import org.nmox.studio.apiclient.api.CollectionRun.Row;
import org.nmox.studio.apiclient.api.CollectionRun.Verdict;
import org.nmox.studio.apiclient.model.ApiModel.Request;
import org.nmox.studio.core.util.PlainTables;
import org.nmox.studio.core.util.PlainText;
import org.openide.util.NbBundle.Messages;

/**
 * What each request of a collection run came to, one row each, in the
 * order they were sent. Enter or a double-click on a row goes to its
 * request. The verdict is a word as well as a colour.
 */
@Messages({
    "RunPanel_a11y=Results of the collection run",
    "RunPanel_request=Request",
    "RunPanel_result=Result",
    "RunPanel_status=Status",
    "RunPanel_time=Time",
    "# {0} - milliseconds",
    "RunPanel_millis={0,number,0} ms",
    "RunPanel_detail=Details",
    "RunPanel_passed=Passed",
    "RunPanel_failed=Failed",
    "RunPanel_notSent=Not sent",
    "RunPanel_noAnswer=No answer",
    "RunPanel_brokeOff=Broke off"
})
final class RunPanel extends JPanel {

    private static final int RESULT = 1;

    private List<Row> rows = List.of();
    private final AbstractTableModel model = new AbstractTableModel() {
        @Override
        public int getRowCount() {
            return rows.size();
        }

        @Override
        public int getColumnCount() {
            return 5;
        }

        @Override
        public String getColumnName(int column) {
            return switch (column) {
                case 0 -> Bundle.RunPanel_request();
                case RESULT -> Bundle.RunPanel_result();
                case 2 -> Bundle.RunPanel_status();
                case 3 -> Bundle.RunPanel_time();
                default -> Bundle.RunPanel_detail();
            };
        }

        @Override
        public Object getValueAt(int row, int column) {
            Row r = rows.get(row);
            boolean sent = r.verdict() != Verdict.NOT_SENT;
            return switch (column) {
                case 0 -> r.name();
                case RESULT -> word(r.verdict());
                case 2 -> r.status() > 0 ? String.valueOf(r.status()) : "";
                case 3 -> sent ? Bundle.RunPanel_millis(r.millis()) : "";
                default -> r.detail();
            };
        }
    };
    final JTable table = PlainTables.disableHtml(new JTable(model));

    /** @param show goes to a row's request */
    RunPanel(Color passed, Color failed, Consumer<Request> show) {
        super(new BorderLayout());
        table.getAccessibleContext().setAccessibleName(Bundle.RunPanel_a11y());
        table.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        table.setDefaultRenderer(Object.class, PlainTables.plain(new DefaultTableCellRenderer() {
            @Override
            public Component getTableCellRendererComponent(JTable t, Object value, boolean selected,
                    boolean focus, int row, int column) {
                super.getTableCellRendererComponent(t, value, selected, focus, row, column);
                String text = String.valueOf(value);
                // a cell is one line and a refusal is a sentence: the rest of it is in the tip
                setToolTipText(PlainText.plain(text.isEmpty() ? null : text));
                if (!selected) {
                    boolean good = rows.get(t.convertRowIndexToModel(row)).verdict() == Verdict.PASSED;
                    setForeground(t.convertColumnIndexToModel(column) != RESULT ? t.getForeground()
                            : good ? passed : failed);
                }
                return this;
            }
        }));
        int[] widths = {180, 80, 60, 70, 320};
        for (int i = 0; i < widths.length; i++) {
            table.getColumnModel().getColumn(i).setPreferredWidth(widths[i]);
        }
        AbstractAction go = new AbstractAction() {
            @Override
            public void actionPerformed(ActionEvent e) {
                int row = table.getSelectedRow();
                if (row >= 0) {
                    show.accept(rows.get(table.convertRowIndexToModel(row)).request());
                }
            }
        };
        table.getInputMap(WHEN_ANCESTOR_OF_FOCUSED_COMPONENT)
                .put(KeyStroke.getKeyStroke(KeyEvent.VK_ENTER, 0), "nmox-run-go");
        table.getActionMap().put("nmox-run-go", go);
        table.addMouseListener(new MouseAdapter() {
            @Override
            public void mouseClicked(MouseEvent e) {
                if (e.getClickCount() == 2 && table.rowAtPoint(e.getPoint()) >= 0) {
                    go.actionPerformed(null);
                }
            }
        });
        add(new JScrollPane(table), BorderLayout.CENTER);
    }

    /** EDT. Shows these rows, with the newest in sight. The selected row stays selected. */
    void show(List<Row> now) {
        int selected = table.getSelectedRow();
        boolean grown = now.size() >= rows.size();
        rows = List.copyOf(now);
        model.fireTableDataChanged();
        if (grown && selected >= 0 && selected < rows.size()) {
            table.setRowSelectionInterval(selected, selected);
        } else if (!rows.isEmpty()) {
            table.scrollRectToVisible(table.getCellRect(rows.size() - 1, 0, true));
        }
    }

    /** What is on screen. */
    List<Row> shown() {
        return rows;
    }

    private static String word(Verdict verdict) {
        return switch (verdict) {
            case PASSED -> Bundle.RunPanel_passed();
            case FAILED -> Bundle.RunPanel_failed();
            case NOT_SENT -> Bundle.RunPanel_notSent();
            case NO_ANSWER -> Bundle.RunPanel_noAnswer();
            case BROKE_OFF -> Bundle.RunPanel_brokeOff();
        };
    }
}
