package org.nmox.studio.web3.ui;

import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.FlowLayout;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.util.List;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTextField;
import javax.swing.SwingUtilities;
import org.nmox.studio.web3.engine.JsonRpcClient;
import org.nmox.studio.web3.engine.TxInspection;
import org.nmox.studio.web3.model.ContractArtifact;
import org.openide.DialogDisplayer;
import org.openide.NotifyDescriptor;
import org.openide.util.NbBundle.Messages;

import static org.nmox.studio.web3.ui.Web3StudioTopComponent.ACCENT;
import static org.nmox.studio.web3.ui.Web3StudioTopComponent.FAIL_RED;
import static org.nmox.studio.web3.ui.Web3StudioTopComponent.MONO;
import static org.nmox.studio.web3.ui.Web3StudioTopComponent.NOT_CONNECTED;
import static org.nmox.studio.web3.ui.Web3StudioTopComponent.RP;

/**
 * The two questions about the past: an address's events over a bounded range
 * of blocks, and one transaction by its hash. Both only read, off the event
 * thread, and each answer opens in a window of its own.
 */
@Messages({
    "Web3StudioTopComponent_contractAddressA11y=Contract address",
    "Web3StudioTopComponent_fromBlockA11y=From block",
    "Web3StudioTopComponent_toBlockA11y=To block, or latest",
    "Web3StudioTopComponent_blocksRow=Blocks:",
    "Web3StudioTopComponent_blockRangeTo= to ",
    "Web3StudioTopComponent_blockRangeHint= (blank = last 1000, cap {0})",
    "Web3StudioTopComponent_historyDialogTitle=Event history",
    "Web3StudioTopComponent_fetchingHistory=Fetching history\u2026",
    "Web3StudioTopComponent_historyFailed=History failed: {0}",
    "Web3StudioTopComponent_noEventsFor=No events for {0} in blocks {1}\u2013{2}",
    "Web3StudioTopComponent_historyAreaA11y=Event history",
    "Web3StudioTopComponent_saveCsv=Save CSV\u2026",
    "Web3StudioTopComponent_saveCsvA11y=Save history as CSV",
    "Web3StudioTopComponent_saveCsvTitle=Save event history",
    "Web3StudioTopComponent_savedEvents=Saved {0,choice,0#{0} events|1#{0} event|1<{0} events} to {1}",
    "Web3StudioTopComponent_saveFailed=Save failed: {0}",
    "Web3StudioTopComponent_historyWindowTitle=Events \u2014 {0} \u00b7 blocks {1}\u2013{2} \u00b7 {3} found",
    "Web3StudioTopComponent_txHashPrompt=Transaction hash:",
    "Web3StudioTopComponent_inspectDialogTitle=Inspect transaction",
    "Web3StudioTopComponent_notATxHash=Not a transaction hash \u2014 expected 0x + 64 hex characters",
    "Web3StudioTopComponent_txNotFound=Transaction not found on this network",
    "Web3StudioTopComponent_inspectFailed=Inspect failed: {0}",
    "Web3StudioTopComponent_inspectionA11y=Transaction inspection",
    "Web3StudioTopComponent_inspectionWindowTitle=Transaction {0}"
})
final class ChainLookups {

    private final Web3StudioTopComponent window;

    ChainLookups(Web3StudioTopComponent window) {
        this.window = window;
    }

    /** History… (v2.47.0): decoded past events over a BOUNDED range. */
    void eventHistory() {
        JsonRpcClient c = window.client;
        if (c == null || !window.connected) {
            window.status(NOT_CONNECTED, FAIL_RED);
            return;
        }
        JTextField addressField = org.nmox.studio.core.util.TextDirection.keepLeftToRight(new JTextField(44));
        if (window.session != null && window.session.address() != null) {
            addressField.setText(window.session.address());
        }
        addressField.getAccessibleContext().setAccessibleName(Bundle.Web3StudioTopComponent_contractAddressA11y());
        JTextField fromField = org.nmox.studio.core.util.TextDirection.keepLeftToRight(new JTextField(10));
        fromField.getAccessibleContext().setAccessibleName(Bundle.Web3StudioTopComponent_fromBlockA11y());
        JTextField toField = org.nmox.studio.core.util.TextDirection.keepLeftToRight(new JTextField(10));
        toField.getAccessibleContext().setAccessibleName(Bundle.Web3StudioTopComponent_toBlockA11y());
        JPanel form = new JPanel(new GridBagLayout());
        GridBagConstraints gc = new GridBagConstraints();
        gc.gridx = 0; gc.gridy = 0; gc.anchor = GridBagConstraints.LINE_START;
        gc.insets = new java.awt.Insets(2, 2, 2, 6);
        form.add(new JLabel(Bundle.Web3StudioTopComponent_addressRow()), gc);
        gc.gridx = 1;
        form.add(addressField, gc);
        gc.gridx = 0; gc.gridy = 1;
        form.add(new JLabel(Bundle.Web3StudioTopComponent_blocksRow()), gc);
        gc.gridx = 1;
        JPanel rangeRow = new JPanel(new FlowLayout(FlowLayout.LEADING, 4, 0));
        rangeRow.add(fromField);
        rangeRow.add(new JLabel(Bundle.Web3StudioTopComponent_blockRangeTo()));
        rangeRow.add(toField);
        rangeRow.add(new JLabel(Bundle.Web3StudioTopComponent_blockRangeHint(String.valueOf(
                org.nmox.studio.web3.engine.EventHistory.SPAN_CAP))));
        form.add(rangeRow, gc);
        NotifyDescriptor descriptor = new NotifyDescriptor(form, Bundle.Web3StudioTopComponent_historyDialogTitle(),
                NotifyDescriptor.OK_CANCEL_OPTION, NotifyDescriptor.PLAIN_MESSAGE,
                null, NotifyDescriptor.OK_OPTION);
        java.io.File asked = window.boundDir();
        if (DialogDisplayer.getDefault().notify(descriptor) != NotifyDescriptor.OK_OPTION || window.leftSince(asked)) {
            return;
        }
        String address = addressField.getText().trim();
        if (!address.matches("0x[0-9a-fA-F]{40}")) {
            window.status(Bundle.Web3StudioTopComponent_notAnAddress(), FAIL_RED);
            return;
        }
        String fromText = fromField.getText();
        String toText = toField.getText();
        List<ContractArtifact> known = window.allArtifacts();
        window.status(Bundle.Web3StudioTopComponent_fetchingHistory(), Color.GRAY);
        RP.post(() -> {
            try {
                long latest = c.blockNumber();
                org.nmox.studio.web3.engine.EventHistory.Range range =
                        org.nmox.studio.web3.engine.EventHistory.range(
                                fromText, toText, latest);
                List<JsonRpcClient.LogEntry> logs = c.getLogs(address,
                        String.valueOf(range.from()), String.valueOf(range.to()));
                List<org.nmox.studio.web3.engine.EventHistory.Row> rows =
                        org.nmox.studio.web3.engine.EventHistory.rows(logs, known);
                SwingUtilities.invokeLater(() -> showHistory(address, range, rows));
            } catch (IllegalArgumentException refusal) {
                SwingUtilities.invokeLater(() ->
                        window.status(refusal.getMessage(), FAIL_RED));
            } catch (Exception failure) {
                SwingUtilities.invokeLater(() ->
                        window.status(Bundle.Web3StudioTopComponent_historyFailed(failure.getMessage()), FAIL_RED));
            }
        });
    }

    private void showHistory(String address,
            org.nmox.studio.web3.engine.EventHistory.Range range,
            List<org.nmox.studio.web3.engine.EventHistory.Row> rows) {
        StringBuilder text = new StringBuilder();
        for (org.nmox.studio.web3.engine.EventHistory.Row row : rows) {
            text.append(String.format("%-10d %-14s %s%n    %s%n",
                    row.block(), row.event(), row.txHash(), row.details()));
        }
        if (rows.isEmpty()) {
            text.append(Bundle.Web3StudioTopComponent_noEventsFor(address,
                    String.valueOf(range.from()), String.valueOf(range.to())));
        }
        javax.swing.JTextArea area = org.nmox.studio.core.util.TextDirection.keepLeftToRight(new javax.swing.JTextArea(
                text.toString(), 16, 80));
        area.setEditable(false);
        area.setFont(MONO);
        area.getAccessibleContext().setAccessibleName(Bundle.Web3StudioTopComponent_historyAreaA11y());
        javax.swing.JButton save = new javax.swing.JButton(Bundle.Web3StudioTopComponent_saveCsv());
        save.getAccessibleContext().setAccessibleName(Bundle.Web3StudioTopComponent_saveCsvA11y());
        save.addActionListener(e -> {
            java.io.File file = new org.openide.filesystems.FileChooserBuilder(
                    Web3StudioTopComponent.class)
                    .setTitle(Bundle.Web3StudioTopComponent_saveCsvTitle())
                    .showSaveDialog();
            if (file == null) {
                return;
            }
            java.io.File target = file.getName().contains(".") ? file
                    : new java.io.File(file.getParentFile(), file.getName() + ".csv");
            try {
                org.nmox.studio.core.util.AtomicFiles.writeString(target.toPath(),
                        org.nmox.studio.web3.engine.EventHistory.toCsv(rows));
                // the count rides as a NUMBER: a ChoiceFormat branch refuses a String
                window.status(Bundle.Web3StudioTopComponent_savedEvents(rows.size(),
                        target.getName()), ACCENT);
            } catch (Exception failure) {
                window.status(Bundle.Web3StudioTopComponent_saveFailed(failure.getMessage()), FAIL_RED);
            }
        });
        javax.swing.JDialog dialog = new javax.swing.JDialog(
                (java.awt.Frame) null,
                Bundle.Web3StudioTopComponent_historyWindowTitle(address, String.valueOf(range.from()),
                        String.valueOf(range.to()), String.valueOf(rows.size())),
                false);
        dialog.setLayout(new BorderLayout(0, 4));
        dialog.add(new JScrollPane(area), BorderLayout.CENTER);
        JPanel south = new JPanel(new FlowLayout(FlowLayout.TRAILING, 6, 4));
        south.add(save);
        dialog.add(south, BorderLayout.SOUTH);
        dialog.pack();
        dialog.setLocationRelativeTo(window);
        dialog.setVisible(true);
    }

    void inspectTransaction() {
        NotifyDescriptor.InputLine ask = new NotifyDescriptor.InputLine(
                Bundle.Web3StudioTopComponent_txHashPrompt(), Bundle.Web3StudioTopComponent_inspectDialogTitle());
        java.io.File asked = window.boundDir();
        if (DialogDisplayer.getDefault().notify(ask) != NotifyDescriptor.OK_OPTION || window.leftSince(asked)) {
            return;
        }
        String hash = ask.getInputText().trim();
        if (!hash.matches("0x[0-9a-fA-F]{64}")) {
            window.status(Bundle.Web3StudioTopComponent_notATxHash(), FAIL_RED);
            return;
        }
        JsonRpcClient c = window.client;
        if (c == null) {
            window.status(Bundle.Web3StudioTopComponent_connectFirst(), FAIL_RED);
            return;
        }
        List<ContractArtifact> known = window.allArtifacts();
        RP.post(() -> {
            try {
                org.json.JSONObject tx = c.getTransactionRaw(hash);
                if (tx == null) {
                    javax.swing.SwingUtilities.invokeLater(() -> window.status(
                            Bundle.Web3StudioTopComponent_txNotFound(), FAIL_RED));
                    return;
                }
                org.json.JSONObject receipt = c.getTransactionReceiptRaw(hash);
                TxInspection.Report report = TxInspection.assemble(tx, receipt, known);
                javax.swing.SwingUtilities.invokeLater(() -> showInspection(hash, report));
            } catch (Exception failure) {
                javax.swing.SwingUtilities.invokeLater(() ->
                        window.status(Bundle.Web3StudioTopComponent_inspectFailed(failure.getMessage()), FAIL_RED));
            }
        });
    }

    private void showInspection(String hash, TxInspection.Report report) {
        javax.swing.JTextArea area = org.nmox.studio.core.util.TextDirection.keepLeftToRight(new javax.swing.JTextArea(
                String.join("\n", report.lines()), 14, 78));
        area.setEditable(false);
        area.setFont(MONO);
        area.getAccessibleContext().setAccessibleName(Bundle.Web3StudioTopComponent_inspectionA11y());
        javax.swing.JDialog dialog = new javax.swing.JDialog(
                (java.awt.Frame) null, Bundle.Web3StudioTopComponent_inspectionWindowTitle(hash), false);
        dialog.add(new JScrollPane(area));
        dialog.pack();
        dialog.setLocationRelativeTo(window);
        dialog.setVisible(true);
    }
}
