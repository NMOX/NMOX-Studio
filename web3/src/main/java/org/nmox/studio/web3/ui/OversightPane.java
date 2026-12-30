package org.nmox.studio.web3.ui;

import java.awt.BorderLayout;
import java.awt.Component;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JPanel;
import javax.swing.JProgressBar;
import javax.swing.JScrollPane;
import javax.swing.JTable;
import javax.swing.JToolBar;
import javax.swing.table.AbstractTableModel;
import javax.swing.table.DefaultTableCellRenderer;
import javax.swing.table.TableCellRenderer;
import org.nmox.studio.web3.engine.ContractSizeCheck;
import org.nmox.studio.web3.engine.GasReportParser;
import org.nmox.studio.web3.model.ContractArtifact;
import org.openide.util.NbBundle.Messages;

import static org.nmox.studio.web3.ui.Web3StudioTopComponent.AMBER;
import static org.nmox.studio.web3.ui.Web3StudioTopComponent.FAIL_RED;
import static org.nmox.studio.web3.ui.Web3StudioTopComponent.MONO;
import static org.nmox.studio.web3.ui.Web3StudioTopComponent.OK_GREEN;

/**
 * The first two tables of the Oversight tab: how large each contract of the
 * build is against the EIP-170 limit, and what the last gas report said. The
 * third, the address book, stays with the window, which owns the deployments
 * and is the one that saves them.
 */
@Messages({
    "Web3StudioTopComponent_runGasReport=Run gas report",
    "Web3StudioTopComponent_sizeTableA11y=Contract sizes",
    "Web3StudioTopComponent_sizeTableTitle=Contract sizes \u2014 EIP-170 caps deployed bytecode at 24,576 bytes",
    "Web3StudioTopComponent_gasButtonTip=forge test --gas-report, parsed into the table",
    "Web3StudioTopComponent_gasTableA11y=Gas report",
    "Web3StudioTopComponent_gasPanelTitle=Gas report",
    "Web3StudioTopComponent_columnBytes=Bytes",
    "Web3StudioTopComponent_columnOfLimit=Of limit",
    "Web3StudioTopComponent_columnVerdict=Verdict",
    "Web3StudioTopComponent_columnFunction=Function",
    "Web3StudioTopComponent_columnMin=Min",
    "Web3StudioTopComponent_columnAvg=Avg",
    "Web3StudioTopComponent_columnMedian=Median",
    "Web3StudioTopComponent_columnMax=Max",
    "Web3StudioTopComponent_columnCalls=Calls"
})
final class OversightPane {

    private final Web3StudioTopComponent window;

    OversightPane(Web3StudioTopComponent window) {
        this.window = window;
    }

    final SizeModel sizeModel = new SizeModel();
    final GasModel gasModel = new GasModel();
    final JButton gasButton = new JButton(Bundle.Web3StudioTopComponent_runGasReport());

    /** Contract sizes against the EIP-170 limit. */
    JComponent sizePanel() {
        JTable sizeTable = new JTable(sizeModel);
        sizeTable.getAccessibleContext().setAccessibleName(Bundle.Web3StudioTopComponent_sizeTableA11y());
        sizeTable.setFont(MONO);
        sizeTable.setDefaultRenderer(Object.class,
                org.nmox.studio.core.util.PlainTables.plain(new SizeCellRenderer()));
        sizeTable.getColumnModel().getColumn(2).setCellRenderer(new HeadroomBarRenderer());
        JScrollPane sizeScroll = new JScrollPane(sizeTable);
        sizeScroll.setBorder(BorderFactory.createTitledBorder(
                Bundle.Web3StudioTopComponent_sizeTableTitle()));
        return sizeScroll;
    }

    /** The gas report: its button and its rows. */
    JComponent gasPanel() {
        JPanel gasPanel = new JPanel(new BorderLayout());
        JToolBar gasBar = new JToolBar();
        gasBar.setFloatable(false);
        gasButton.setToolTipText(Bundle.Web3StudioTopComponent_gasButtonTip());
        gasButton.addActionListener(e -> window.forge.runGasReport());
        gasBar.add(gasButton);
        gasPanel.add(gasBar, BorderLayout.NORTH);
        JTable gasTable = org.nmox.studio.core.util.PlainTables.disableHtml(new JTable(gasModel));
        gasTable.getAccessibleContext().setAccessibleName(Bundle.Web3StudioTopComponent_gasTableA11y());
        gasTable.setFont(MONO);
        gasPanel.add(new JScrollPane(gasTable), BorderLayout.CENTER);
        gasPanel.setBorder(BorderFactory.createTitledBorder(Bundle.Web3StudioTopComponent_gasPanelTitle()));
        return gasPanel;
    }

    /** The Oversight size table over {@link ContractSizeCheck} verdicts. */
    final class SizeModel extends AbstractTableModel {

        private final String[] columns = {Bundle.Web3StudioTopComponent_columnContract(),
            Bundle.Web3StudioTopComponent_columnBytes(), Bundle.Web3StudioTopComponent_columnOfLimit(), Bundle.Web3StudioTopComponent_columnVerdict()};

        private List<ContractSizeCheck.Verdict> verdicts = List.of();

        void refresh() {
            List<ContractSizeCheck.Verdict> fresh = new ArrayList<>();
            for (ContractArtifact artifact : window.artifacts) {
                fresh.add(ContractSizeCheck.check(artifact));
            }
            verdicts = fresh;
            fireTableDataChanged();
        }

        ContractSizeCheck.Verdict verdictAt(int row) {
            return verdicts.get(row);
        }

        @Override
        public int getRowCount() {
            return verdicts.size();
        }

        @Override
        public int getColumnCount() {
            return columns.length;
        }

        @Override
        public String getColumnName(int column) {
            return columns[column];
        }

        @Override
        public Object getValueAt(int rowIndex, int columnIndex) {
            ContractSizeCheck.Verdict verdict = verdicts.get(rowIndex);
            return switch (columnIndex) {
                case 0 -> verdict.contractName();
                case 1 -> String.format(Locale.ROOT, "%,d", verdict.sizeBytes());
                case 2 -> verdict; // the headroom bar renders this
                default -> verdict.message();
            };
        }
    }

    /** The gas-report table over {@link GasReportParser} rows. */
    static final class GasModel extends AbstractTableModel {

        private final String[] columns = {Bundle.Web3StudioTopComponent_columnContract(),
            Bundle.Web3StudioTopComponent_columnFunction(), Bundle.Web3StudioTopComponent_columnMin(), Bundle.Web3StudioTopComponent_columnAvg(),
            Bundle.Web3StudioTopComponent_columnMedian(), Bundle.Web3StudioTopComponent_columnMax(), Bundle.Web3StudioTopComponent_columnCalls()};

        private List<GasReportParser.FunctionGas> rows = List.of();

        void set(List<GasReportParser.FunctionGas> fresh) {
            rows = List.copyOf(fresh);
            fireTableDataChanged();
        }

        @Override
        public int getRowCount() {
            return rows.size();
        }

        @Override
        public int getColumnCount() {
            return columns.length;
        }

        @Override
        public String getColumnName(int column) {
            return columns[column];
        }

        @Override
        public Object getValueAt(int rowIndex, int columnIndex) {
            GasReportParser.FunctionGas row = rows.get(rowIndex);
            return switch (columnIndex) {
                case 0 -> row.contract();
                case 1 -> row.function();
                case 2 -> String.format(Locale.ROOT, "%,d", row.min());
                case 3 -> String.format(Locale.ROOT, "%,d", row.avg());
                case 4 -> String.format(Locale.ROOT, "%,d", row.median());
                case 5 -> String.format(Locale.ROOT, "%,d", row.max());
                default -> String.valueOf(row.calls());
            };
        }
    }

    /** Size rows over the EIP-170 limit read red across all their text cells. */
    private final class SizeCellRenderer extends DefaultTableCellRenderer {

        @Override
        public Component getTableCellRendererComponent(JTable table, Object value,
                boolean isSelected, boolean hasFocus, int row, int column) {
            super.getTableCellRendererComponent(table, value, isSelected, hasFocus,
                    row, column);
            int modelRow = table.convertRowIndexToModel(row);
            boolean over = modelRow < sizeModel.getRowCount()
                    && sizeModel.verdictAt(modelRow).over();
            if (!isSelected) {
                setForeground(over ? FAIL_RED : table.getForeground());
            }
            return this;
        }
    }

    /** The headroom bar: percent of the EIP-170 limit, red when over. */
    private static final class HeadroomBarRenderer implements TableCellRenderer {

        private final JProgressBar bar = new JProgressBar(0, 100);

        HeadroomBarRenderer() {
            bar.setStringPainted(true);
        }

        @Override
        public Component getTableCellRendererComponent(JTable table, Object value,
                boolean isSelected, boolean hasFocus, int row, int column) {
            if (value instanceof ContractSizeCheck.Verdict verdict) {
                bar.setValue((int) Math.min(100, Math.round(verdict.pct())));
                bar.setString(String.format(Locale.ROOT, "%.1f%%", verdict.pct()));
                bar.setForeground(verdict.over() ? FAIL_RED
                        : verdict.pct() >= 80.0 ? AMBER : OK_GREEN);
            }
            return bar;
        }
    }
}
