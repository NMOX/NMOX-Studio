package org.nmox.studio.dbstudio.ui;

import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.List;
import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JFileChooser;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTabbedPane;
import javax.swing.JTable;
import javax.swing.JTextArea;
import javax.swing.JToolBar;
import javax.swing.SwingUtilities;
import org.nmox.studio.core.util.PlainText;
import org.nmox.studio.dbstudio.engine.DbBackend;
import org.nmox.studio.dbstudio.engine.EditGate;
import org.nmox.studio.dbstudio.engine.EditSession;
import org.nmox.studio.dbstudio.engine.QueryResult;
import org.nmox.studio.dbstudio.engine.ResultExports;
import org.nmox.studio.dbstudio.model.ConnectionSpec;
import org.nmox.studio.dbstudio.ui.StatementRuns.TabContent;
import org.openide.util.NbBundle.Messages;

import static org.nmox.studio.dbstudio.ui.DbStudioTopComponent.ACCENT;
import static org.nmox.studio.dbstudio.ui.DbStudioTopComponent.FAIL_RED;
import static org.nmox.studio.dbstudio.ui.DbStudioTopComponent.MONO;
import static org.nmox.studio.dbstudio.ui.DbStudioTopComponent.OK_GREEN;
import static org.nmox.studio.dbstudio.ui.DbStudioTopComponent.RP;

/**
 * What came back, one tab for each statement, before the History tab: a grid
 * that can be edited, a grid that says why it cannot, or a message. A grid
 * knows which connection read it, and takes no more edits once that
 * connection is gone or something has run on it since.
 */
@Messages({
    "DbStudioTopComponent_statementResultA11y=Statement result",
    "DbStudioTopComponent_resultRowsA11y=Result rows",
    "DbStudioTopComponent_history=History",
    "DbStudioTopComponent_statements={0,choice,0#{0,number,0} statements|1#{0,number,0} statement|1<{0,number,0} statements}",
    "DbStudioTopComponent_failedCount= · {0,number,0} failed",
    "DbStudioTopComponent_totalMs= · {0,number,0} ms",
    "DbStudioTopComponent_rowsCapped={0,number,0}+ rows",
    "DbStudioTopComponent_rows={0,choice,0#{0,number,0} rows|1#{0,number,0} row|1<{0,number,0} rows}",
    "DbStudioTopComponent_updated={0,number,0} updated",
    "DbStudioTopComponent_readOnly=Read-only",
    "DbStudioTopComponent_rowsAffected={0,number,0} row(s) affected",
    "DbStudioTopComponent_noPendingEdits=No pending edits",
    "DbStudioTopComponent_editsPending={0,choice,0#{0,number,0} edits pending|1#{0,number,0} edit pending|1<{0,number,0} edits pending}",
    "DbStudioTopComponent_apply=Apply…",
    "DbStudioTopComponent_applyTooltip=Preview and run the UPDATE statements for the pending edits",
    "DbStudioTopComponent_revert=Revert",
    "DbStudioTopComponent_revertTooltip=Forget every pending edit",
    "DbStudioTopComponent_editableGridTooltip=Double-click a cell to edit; Apply… previews the UPDATEs first",
    "DbStudioTopComponent_csv=CSV",
    "DbStudioTopComponent_csvTooltip=Export this grid as CSV (UTF-8)",
    "DbStudioTopComponent_json=JSON",
    "DbStudioTopComponent_jsonTooltip=Export this grid as JSON (UTF-8)",
    "DbStudioTopComponent_noRowsToExport=No rows to export",
    "DbStudioTopComponent_exportCsvTitle=Export as CSV",
    "DbStudioTopComponent_exportJsonTitle=Export as JSON",
    "DbStudioTopComponent_exportedTo=Exported {0,number,0} row(s) → {1}",
    "DbStudioTopComponent_exportedRows=Exported {0,number,0} row(s)",
    "DbStudioTopComponent_exportFailedWith=Export failed: {0}",
    "DbStudioTopComponent_exportFailed=Export failed",
    "DbStudioTopComponent_headerMs=   ·   {0,number,0} ms",
    "DbStudioTopComponent_headerFirstRows=   ·   first {0,number,0} rows only",
    "DbStudioTopComponent_explain=Explain…",
    "DbStudioTopComponent_explainErrorTooltip=Ask KVASIR what this database error means (sends the statement and the error — you confirm first)",
    "DbStudioTopComponent_kvasirDidNotRun=KVASIR did not run — needs an API key and your consent.",
    // the KVASIR conversation's own title; the disclosure body and question
    // beneath it are prompt text sent to the model, not chrome.
    "DbStudioTopComponent_kvasirTitle={0} error"
})
final class ResultsPane {

    private final DbStudioTopComponent window;

    final JTabbedPane resultsTabs = new JTabbedPane();

    ResultsPane(DbStudioTopComponent window) {
        this.window = window;
    }

    JComponent buildResultsPanel() {
        // History stays the LAST tab; result tabs are inserted before it per run
        resultsTabs.addTab(Bundle.DbStudioTopComponent_history(), window.runHistory.buildHistory());
        return resultsTabs;
    }

    /** The client property of a results tab that holds an editable grid: which connection read it, and its model. */
    private static final String ARMED_GRID = "nmox.db.armedGrid";

    /** What {@link #ARMED_GRID} holds. */
    private record ArmedGrid(String specId, EditableResultsModel model) {
    }

    /**
     * EDT: the connection behind these grids is gone, so they take no
     * more edits and say why. Without this a grid read before a
     * connection's settings were edited stayed armed, and its Apply ran
     * on whatever the settings named now: measured in the third review, a
     * grid read on one server applied to another.
     *
     * @param specId the connection's, or null for every grid
     */
    void connectionGone(String specId) {
        for (Component tab : resultsTabs.getComponents()) {
            if (tab instanceof JComponent panel && panel.getClientProperty(ARMED_GRID) instanceof ArmedGrid grid
                    && (specId == null || specId.equals(grid.specId()))) {
                grid.model().session().connectionGone();
                grid.model().staleChanged();
            }
        }
    }

    /**
     * EDT: statements have run on this connection. A grid read before one
     * that may have changed what its table's name means takes no more
     * edits and says why ({@link EditSession#ranSince}). A console run
     * replaces the tabs, so what is left to find here is a refresh after
     * an Apply; the backend refuses such a grid's Apply whether or not
     * the window has asked.
     */
    void ranOn(ConnectionSpec spec, DbBackend backend) {
        for (Component tab : resultsTabs.getComponents()) {
            if (tab instanceof JComponent panel && panel.getClientProperty(ARMED_GRID) instanceof ArmedGrid grid
                    && spec.id().equals(grid.specId())) {
                grid.model().session().ranSince(backend);
                grid.model().staleChanged();
            }
        }
    }

    /**
     * Drops every result tab, keeping the trailing History tab. Shared
     * by a fresh run and by a workspace re-aim — a result (and anything
     * Explain could disclose from it) belongs to the workspace that
     * produced it.
     */
    void clearResultTabs() {
        while (resultsTabs.getTabCount() > 1) {
            resultsTabs.removeTabAt(0); // everything but the trailing History tab
        }
    }

    void showResults(ConnectionSpec spec, List<TabContent> tabs, long totalMs) {
        clearResultTabs();
        int failed = 0;
        for (int i = 0; i < tabs.size(); i++) {
            TabContent content = tabs.get(i);
            if (content.result().isError()) {
                failed++;
            }
            resultsTabs.insertTab(tabTitle(i, content.result()), null,
                    resultTab(spec, content), content.result().statement(),
                    resultsTabs.getTabCount() - 1);
        }
        if (!tabs.isEmpty()) {
            resultsTabs.setSelectedIndex(0);
        }
        String summary = Bundle.DbStudioTopComponent_statements(tabs.size())
                + (failed > 0 ? Bundle.DbStudioTopComponent_failedCount(failed) : "")
                + Bundle.DbStudioTopComponent_totalMs(totalMs);
        window.status(summary, failed > 0 ? FAIL_RED : OK_GREEN);
    }

    private static String tabTitle(int index, QueryResult result) {
        String base = "#" + (index + 1);
        if (result.isError()) {
            return base + " ✗";
        }
        if (result.isResultSet()) {
            return base + " · " + (result.truncated() ? Bundle.DbStudioTopComponent_rowsCapped(result.rowCount()) : Bundle.DbStudioTopComponent_rows(result.rowCount()));
        }
        return base + " · " + Bundle.DbStudioTopComponent_updated(result.updateCount());
    }

    private JComponent resultTab(ConnectionSpec spec, TabContent content) {
        JPanel panel = new JPanel(new BorderLayout());
        fillResultPanel(panel, spec, content);
        return panel;
    }

    /**
     * (Re)builds one results tab in place — Apply refreshes the grid by
     * re-running the query and refilling the same panel with the fresh
     * truth.
     */
    void fillResultPanel(JPanel panel, ConnectionSpec spec, TabContent content) {
        panel.removeAll();
        panel.putClientProperty(ARMED_GRID, null);
        QueryResult result = content.result();
        JLabel header = new JLabel(PlainText.plain(headerText(result)));
        header.setBorder(BorderFactory.createEmptyBorder(4, 8, 4, 8));
        if (result.isError()) {
            header.setForeground(FAIL_RED);
        }
        panel.add(header, BorderLayout.NORTH);
        if (result.isResultSet()) {
            EditGate.Decision decision = content.decision();
            if (decision != null && decision.editable()) {
                panel.add(editableGrid(panel, spec, content), BorderLayout.CENTER);
            } else {
                JTable table = org.nmox.studio.core.util.PlainTables
                        .disableHtml(new JTable(new ResultsTableModel(result)));
                // its own name, not the editable grid's: two locals called
                // `table` in one file rode one name until the census derived
                // the population from the CONSTRUCTION instead of the line
                table.getAccessibleContext().setAccessibleName(
                        Bundle.DbStudioTopComponent_resultRowsA11y());
                table.setFont(MONO);
                table.setAutoResizeMode(JTable.AUTO_RESIZE_OFF); // wide results scroll, not squash
                org.nmox.studio.core.util.TableColumns.fitToContent(table); // no "Noor H..." (v2.163.0)
                String reason = decision == null ? Bundle.DbStudioTopComponent_readOnly() : decision.reason();
                table.setToolTipText(PlainText.plain(reason));
                panel.add(new JScrollPane(table), BorderLayout.CENTER);
                panel.add(readOnlyStrip(result, reason), BorderLayout.SOUTH);
            }
        } else {
            JTextArea message = org.nmox.studio.core.util.TextDirection.followsReader(new JTextArea(result.isError()
                    ? result.error()
                    : Bundle.DbStudioTopComponent_rowsAffected(result.updateCount())));
            if (result.isError()) {
                // the driver's message is its own English, not our prose
                org.nmox.studio.core.util.TextDirection.keepLeftToRight(message);
            }
            message.getAccessibleContext().setAccessibleName(Bundle.DbStudioTopComponent_statementResultA11y());
            message.setEditable(false);
            message.setFont(MONO);
            message.setLineWrap(true);
            message.setWrapStyleWord(true);
            if (result.isError()) {
                message.setForeground(FAIL_RED);
            }
            panel.add(new JScrollPane(message), BorderLayout.CENTER);
            // KVASIR is a SOFT dependency (ledger 30): no rack in the
            // platform means the lookup misses and no button appears
            if (result.isError() && org.nmox.studio.core.spi.KvasirAsk.find() != null) {
                panel.add(explainStrip(spec, result), BorderLayout.SOUTH);
            }
        }
        panel.revalidate();
        panel.repaint();
    }

    /** The grid plus the edit strip: dirty-cell tint, pending chip, Apply…/Revert, exports. */
    private JComponent editableGrid(JPanel tabPanel, ConnectionSpec spec, TabContent content) {
        EditSession session = content.decision().session();
        JLabel chip = new JLabel(Bundle.DbStudioTopComponent_noPendingEdits());
        chip.setBorder(BorderFactory.createEmptyBorder(0, 8, 0, 8));
        JButton applyButton = new JButton(Bundle.DbStudioTopComponent_apply());
        applyButton.setEnabled(false);
        applyButton.setToolTipText(Bundle.DbStudioTopComponent_applyTooltip());
        JButton revertButton = new JButton(Bundle.DbStudioTopComponent_revert());
        revertButton.setEnabled(false);
        revertButton.setToolTipText(Bundle.DbStudioTopComponent_revertTooltip());
        EditableResultsModel model = new EditableResultsModel(session, () -> {
            if (session.stale()) {
                // an Apply may have changed the table under this grid, or its
                // connection is gone: it is shown for reading, and says what
                // to do about it
                chip.setText(PlainText.plain(ApplyReport.chip(session)));
                chip.setForeground(FAIL_RED);
                applyButton.setEnabled(false);
                revertButton.setEnabled(false);
                return;
            }
            int dirty = session.dirtyCount();
            chip.setText(PlainText.plain(dirty == 0 ? Bundle.DbStudioTopComponent_noPendingEdits()
                    : Bundle.DbStudioTopComponent_editsPending(dirty)));
            chip.setForeground(dirty == 0 ? Color.GRAY : ACCENT);
            applyButton.setEnabled(dirty > 0);
            revertButton.setEnabled(dirty > 0);
        });
        tabPanel.putClientProperty(ARMED_GRID, new ArmedGrid(spec.id(), model));
        JTable table = new JTable(model);
        table.setFont(MONO);
        table.getAccessibleContext().setAccessibleName(Bundle.DbStudioTopComponent_resultRowsA11y());
        table.setAutoResizeMode(JTable.AUTO_RESIZE_OFF);
        table.putClientProperty("terminateEditOnFocusLost", Boolean.TRUE);
        // editable grid shows external DB cell values — keep markup literal
        table.setDefaultRenderer(String.class,
                org.nmox.studio.core.util.PlainTables.plain(new DirtyCellRenderer(model)));
        table.setToolTipText(Bundle.DbStudioTopComponent_editableGridTooltip());
        org.nmox.studio.core.util.TableColumns.fitToContent(table);
        applyButton.addActionListener(e -> window.runs.apply(tabPanel, spec, content, model));
        revertButton.addActionListener(e -> model.revertAll());

        JToolBar strip = new JToolBar();
        strip.setFloatable(false);
        chip.setForeground(Color.GRAY);
        strip.add(chip);
        strip.add(javax.swing.Box.createHorizontalGlue());
        strip.add(applyButton);
        strip.add(revertButton);
        strip.addSeparator();
        addExportButtons(strip, content.result());

        JPanel wrapper = new JPanel(new BorderLayout());
        wrapper.add(new JScrollPane(table), BorderLayout.CENTER);
        wrapper.add(strip, BorderLayout.SOUTH);
        return wrapper;
    }

    /** The read-only grid's strip: the honest reason on the left, exports on the right. */
    private JComponent readOnlyStrip(QueryResult result, String reason) {
        JToolBar strip = new JToolBar();
        strip.setFloatable(false);
        addExportButtons(strip, result);
        ReasonText why = org.nmox.studio.core.util.TextDirection.followsReader(new ReasonText(reason));
        // two lines at most: the whole of a longer one is on the tooltip
        why.setToolTipText(PlainText.plain(reason));
        JPanel row = new JPanel(new BorderLayout());
        row.add(why, BorderLayout.CENTER);
        row.add(strip, BorderLayout.LINE_END);
        return row;
    }

    private void addExportButtons(JToolBar strip, QueryResult result) {
        boolean hasRows = result.rowCount() > 0;
        JButton csvButton = new JButton(Bundle.DbStudioTopComponent_csv());
        csvButton.setEnabled(hasRows);
        csvButton.setToolTipText(PlainText.plain(hasRows ? Bundle.DbStudioTopComponent_csvTooltip()
                : Bundle.DbStudioTopComponent_noRowsToExport()));
        csvButton.addActionListener(e -> exportResult(result, true));
        JButton jsonButton = new JButton(Bundle.DbStudioTopComponent_json());
        jsonButton.setEnabled(hasRows);
        jsonButton.setToolTipText(PlainText.plain(hasRows ? Bundle.DbStudioTopComponent_jsonTooltip()
                : Bundle.DbStudioTopComponent_noRowsToExport()));
        jsonButton.addActionListener(e -> exportResult(result, false));
        strip.add(csvButton);
        strip.add(jsonButton);
    }

    /** Save-dialog then off-EDT write; the balloon carries the full path. */
    private void exportResult(QueryResult result, boolean csv) {
        String extension = csv ? ".csv" : ".json";
        JFileChooser chooser = new JFileChooser();
        chooser.setDialogTitle(csv ? Bundle.DbStudioTopComponent_exportCsvTitle() : Bundle.DbStudioTopComponent_exportJsonTitle());
        chooser.setSelectedFile(new File(window.projectDir(),
                ResultExports.suggestedBaseName(result.statement()) + extension));
        if (chooser.showSaveDialog(window) != JFileChooser.APPROVE_OPTION) {
            return;
        }
        File target = chooser.getSelectedFile();
        RP.post(() -> {
            try {
                String text = csv ? ResultExports.toCsv(result) : ResultExports.toJson(result);
                Files.writeString(target.toPath(), text, StandardCharsets.UTF_8);
                SwingUtilities.invokeLater(() -> {
                    window.status(Bundle.DbStudioTopComponent_exportedTo(result.rowCount(), target.getName()), OK_GREEN);
                    window.notice(Bundle.DbStudioTopComponent_exportedRows(result.rowCount()),
                            target.getAbsolutePath(), true);
                });
            } catch (IOException | RuntimeException ex) {
                SwingUtilities.invokeLater(() -> {
                    window.status(Bundle.DbStudioTopComponent_exportFailedWith(ex.getMessage()), FAIL_RED);
                    window.notice(Bundle.DbStudioTopComponent_exportFailed(), ex.getMessage(), false);
                });
            }
        });
    }

    private static String headerText(QueryResult result) {
        String statement = result.statement() == null ? ""
                : result.statement().replaceAll("\\s+", " ").trim();
        if (statement.length() > 80) {
            statement = statement.substring(0, 77) + "…";
        }
        StringBuilder sb = new StringBuilder(statement);
        sb.append(Bundle.DbStudioTopComponent_headerMs(result.elapsedMs()));
        if (result.isResultSet() && result.truncated()) {
            sb.append(Bundle.DbStudioTopComponent_headerFirstRows(result.rowCount()));
        }
        return sb.toString();
    }

    /**
     * The failed-statement strip: one button that hands KVASIR a
     * REDACTED account of the failure. The disclosure is assembled here,
     * in the studio that owns the data, and carries only the SQL, the
     * driver's message and the engine kind — a failed statement produced
     * no rows, so there is nothing else to withhold. The connection and
     * its keychain password never appear.
     */
    private JComponent explainStrip(ConnectionSpec spec, QueryResult result) {
        JPanel strip = new JPanel(new java.awt.FlowLayout(java.awt.FlowLayout.TRAILING, 8, 4));
        JButton explain = new JButton(Bundle.DbStudioTopComponent_explain());
        explain.setToolTipText(Bundle.DbStudioTopComponent_explainErrorTooltip());
        explain.addActionListener(e -> {
            org.nmox.studio.core.spi.KvasirAsk kvasir = org.nmox.studio.core.spi.KvasirAsk.find();
            if (kvasir == null) {
                return;
            }
            // the engine slug also rides the wire body — a raw literal,
            // never a translated one
            String engine = spec == null || spec.engine() == null
                    ? "unknown" : spec.engine().name().toLowerCase(java.util.Locale.ROOT);
            boolean started = kvasir.explain(new org.nmox.studio.core.spi.KvasirAsk.Disclosure(
                    "db.error", Bundle.DbStudioTopComponent_kvasirTitle(engine),
                    org.nmox.studio.dbstudio.engine.SqlErrorDisclosure.what(engine),
                    org.nmox.studio.dbstudio.engine.SqlErrorDisclosure.body(
                            engine, result.statement(), result.error()),
                    "What does this error mean, and how do I fix the statement?"));
            if (!started) {
                window.status(Bundle.DbStudioTopComponent_kvasirDidNotRun(), Color.GRAY);
            }
        });
        strip.add(explain);
        return strip;
    }

    /**
     * Tints cells holding uncommitted edits — the dirty color is the
     * table background blended toward amber so it reads on both dark
     * and light themes.
     */
    private static final class DirtyCellRenderer
            extends javax.swing.table.DefaultTableCellRenderer {

        private static final Color AMBER = new Color(0xC9, 0x93, 0x2B);

        private final EditableResultsModel model;

        DirtyCellRenderer(EditableResultsModel model) {
            this.model = model;
        }

        @Override
        public Component getTableCellRendererComponent(JTable table, Object value,
                boolean isSelected, boolean hasFocus, int row, int column) {
            super.getTableCellRendererComponent(table, value, isSelected, hasFocus,
                    row, column);
            int modelRow = table.convertRowIndexToModel(row);
            int modelColumn = table.convertColumnIndexToModel(column);
            if (!isSelected) {
                boolean dirty = model.isDirty(modelRow, modelColumn);
                setBackground(dirty ? blend(table.getBackground(), AMBER)
                        : table.getBackground());
            }
            // a cell that takes no edit where its neighbours do says why,
            // where the pointer is; null leaves the grid's own tooltip
            // (PlainText.plain passes a null through)
            setToolTipText(PlainText.plain(model.readOnlyReason(modelRow, modelColumn)));
            return this;
        }

        private static Color blend(Color base, Color tint) {
            return new Color(
                    (base.getRed() * 65 + tint.getRed() * 35) / 100,
                    (base.getGreen() * 65 + tint.getGreen() * 35) / 100,
                    (base.getBlue() * 65 + tint.getBlue() * 35) / 100);
        }
    }
}
