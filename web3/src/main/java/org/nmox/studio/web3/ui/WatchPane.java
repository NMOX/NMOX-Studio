package org.nmox.studio.web3.ui;

import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import javax.swing.DefaultListCellRenderer;
import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTable;
import javax.swing.JToolBar;
import javax.swing.SwingUtilities;
import javax.swing.table.AbstractTableModel;
import org.nmox.studio.core.util.PlainText;
import org.nmox.studio.web3.engine.DisplayValues;
import org.nmox.studio.web3.engine.EventMatcher;
import org.nmox.studio.web3.engine.JsonRpcClient;
import org.nmox.studio.web3.engine.WatchEndpoint;
import org.nmox.studio.web3.engine.WatchFeed;
import org.nmox.studio.web3.engine.WatchReconciler;
import org.nmox.studio.web3.engine.WatchRows;
import org.nmox.studio.web3.engine.WatchRunner;
import org.nmox.studio.web3.model.DeploymentRecord;
import org.nmox.studio.web3.model.Network;
import org.openide.util.NbBundle.Messages;

import static org.nmox.studio.web3.ui.Web3StudioTopComponent.ACCENT;
import static org.nmox.studio.web3.ui.Web3StudioTopComponent.FAIL_RED;
import static org.nmox.studio.web3.ui.Web3StudioTopComponent.MONO;
import static org.nmox.studio.web3.ui.Web3StudioTopComponent.NOT_CONNECTED;
import static org.nmox.studio.web3.ui.Web3StudioTopComponent.OK_GREEN;
import static org.nmox.studio.web3.ui.Web3StudioTopComponent.urlFor;

/**
 * The Watch tab: START and STOP, whose events to fetch, and the table. What
 * is subscribed or polled, and which session a result belongs to, is
 * {@link WatchRunner}'s; this side asks the session again after every hop to
 * the event thread, so nothing lands after a STOP or a change of network.
 */
@Messages({
    "Web3StudioTopComponent_watchStart=START",
    "Web3StudioTopComponent_watchStop=STOP",
    "Web3StudioTopComponent_watchTip=Watch the chain: new blocks plus decoded events of your "
        + "deployed contracts, over a live subscription where the network offers one and "
        + "otherwise by polling every 2 s",
    "Web3StudioTopComponent_watchContractLabel= Contract: ",
    "Web3StudioTopComponent_watchFilterTip=Whose events to fetch \u2014 blocks always show",
    "Web3StudioTopComponent_inspectTx=Inspect tx\u2026",
    "Web3StudioTopComponent_inspectTxTip=Decode a transaction by hash against your "
        + "artifacts' ABIs \u2014 read-only",
    "Web3StudioTopComponent_inspectTxA11y=Inspect a transaction by hash",
    "Web3StudioTopComponent_history=History\u2026",
    "Web3StudioTopComponent_historyTip=Fetch and decode past events for an address "
        + "over a bounded block range \u2014 exportable as CSV",
    "Web3StudioTopComponent_historyA11y=Query event history",
    "Web3StudioTopComponent_watchTableA11y=Watched blocks and events",
    "Web3StudioTopComponent_watchStopped=Watch stopped",
    "Web3StudioTopComponent_watchingStatus=Watching {0} \u2014 polling every 2 s",
    "Web3StudioTopComponent_watchStreamingStatus=Watching {0} \u2014 live subscription (WebSocket)",
    "Web3StudioTopComponent_watchFallbackStatus=Watching {0} \u2014 live subscription unavailable, "
        + "polling every 2 s",
    "Web3StudioTopComponent_watchDroppedStatus=Live subscription dropped \u2014 polling every 2 s "
        + "after block {0}",
    "Web3StudioTopComponent_theChain=the chain",
    "Web3StudioTopComponent_allDeployedContracts=All deployed contracts"
})
final class WatchPane {

    private final Web3StudioTopComponent window;

    WatchPane(Web3StudioTopComponent window) {
        this.window = window;
        watchFilterCombo.getAccessibleContext().setAccessibleName(Bundle.Web3StudioTopComponent_watchFilterA11y());
    }

    /** Read by the Watch poller thread; recomputed on the EDT. */
    private volatile List<String> watchAddresses = List.of();

    private final WatchFeed feed = new WatchFeed();
    private final WatchModel watchModel = new WatchModel();
    private final JButton watchButton = new JButton(Bundle.Web3StudioTopComponent_watchStart());
    private final JComboBox<Object> watchFilterCombo = new JComboBox<>();
    private boolean watchFilterRefreshing;

    /**
     * The Watch orchestration (ledger 113): subscribe-or-poll, the gap
     * backfill, both lanes' dedup and the generation guard live in
     * {@link WatchRunner}, off this paint thread. This pane keeps only
     * what a pane owns — the button, the filter, the table and the
     * status line.
     */
    private final WatchRunner watchRunner =
            new WatchRunner(new WatchSource(), feed, new WatchUi());

    /**
     * The network the running Watch session was started for. Volatile:
     * the pane writes it on the EDT at START, the watch lane reads it
     * once to resolve the WebSocket endpoint.
     */
    private volatile Network watchNetwork;
    /** Whose network that is: its secret address is kept for this project. */
    private volatile java.io.File watchProject;

    /** That network's display name, for the session's own status lines. */
    private volatile String watchNetworkName = "";

    // ---- Watch ------------------------------------------------------------------

    JComponent buildWatchTab() {
        JPanel panel = new JPanel(new BorderLayout());
        JToolBar bar = new JToolBar();
        bar.setFloatable(false);
        watchButton.setForeground(ACCENT);
        watchButton.setToolTipText(Bundle.Web3StudioTopComponent_watchTip());
        watchButton.addActionListener(e -> toggleWatch());
        bar.add(watchButton);
        bar.addSeparator();
        bar.add(new JLabel(Bundle.Web3StudioTopComponent_watchContractLabel()));
        watchFilterCombo.setRenderer(new WatchFilterRenderer());
        watchFilterCombo.setToolTipText(Bundle.Web3StudioTopComponent_watchFilterTip());
        watchFilterCombo.addActionListener(e -> {
            if (!watchFilterRefreshing) {
                updateWatchAddresses();
            }
        });
        bar.add(watchFilterCombo);
        bar.addSeparator();
        JButton inspectButton = new JButton(Bundle.Web3StudioTopComponent_inspectTx());
        inspectButton.setToolTipText(Bundle.Web3StudioTopComponent_inspectTxTip());
        inspectButton.getAccessibleContext().setAccessibleName(
                Bundle.Web3StudioTopComponent_inspectTxA11y());
        inspectButton.addActionListener(e -> window.lookups.inspectTransaction());
        bar.add(inspectButton);
        JButton historyButton = new JButton(Bundle.Web3StudioTopComponent_history());
        historyButton.setToolTipText(Bundle.Web3StudioTopComponent_historyTip());
        historyButton.getAccessibleContext().setAccessibleName(
                Bundle.Web3StudioTopComponent_historyA11y());
        historyButton.addActionListener(e -> window.lookups.eventHistory());
        bar.add(historyButton);
        panel.add(bar, BorderLayout.NORTH);

        JTable table = org.nmox.studio.core.util.PlainTables.disableHtml(new JTable(watchModel));
        table.setFont(MONO);
        table.getAccessibleContext().setAccessibleName(Bundle.Web3StudioTopComponent_watchTableA11y());
        table.setAutoResizeMode(JTable.AUTO_RESIZE_LAST_COLUMN);
        table.getColumnModel().getColumn(0).setPreferredWidth(70);
        table.getColumnModel().getColumn(1).setPreferredWidth(120);
        table.getColumnModel().getColumn(2).setPreferredWidth(520);
        panel.add(new JScrollPane(table), BorderLayout.CENTER);
        refreshWatchFilter();
        return panel;
    }

    private void toggleWatch() {
        if (watchRunner.running()) {
            watchRunner.stop();
            watchButton.setText(Bundle.Web3StudioTopComponent_watchStart());
            window.status(Bundle.Web3StudioTopComponent_watchStopped(), Color.GRAY);
            return;
        }
        if (window.client == null || !window.connected) {
            window.status(NOT_CONNECTED, FAIL_RED);
            return;
        }
        Network network = window.selectedNetwork();
        watchNetwork = network;
        watchProject = window.boundDir();
        watchNetworkName = network == null
                ? Bundle.Web3StudioTopComponent_theChain() : network.name();
        updateWatchAddresses();
        watchRunner.start(); // clears the feed under its own monitor
        watchModel.refresh();
        watchButton.setText(Bundle.Web3StudioTopComponent_watchStop());
    }

    void stopWatch() {
        watchRunner.stop();
        watchButton.setText(Bundle.Web3StudioTopComponent_watchStart());
    }

    /**
     * The live state one Watch session reads off the EDT: the connected
     * client, its WebSocket endpoint (resolving it reads the keyring, so
     * it happens on the watch lane), and the filter the pane recomputes
     * on the EDT into volatile fields.
     */
    private final class WatchSource implements WatchRunner.Source {

        @Override
        public JsonRpcClient client() {
            return window.client;
        }

        @Override
        public String wsUrl() {
            Network network = watchNetwork;
            return network == null ? null
                    : WatchEndpoint.wsUrl(network.wsUrl(), urlFor(watchProject, network));
        }

        @Override
        public List<String> addresses() {
            return watchAddresses;
        }

        @Override
        public EventMatcher matcher() {
            return window.eventMatcher;
        }
    }

    /**
     * The pane's side of a Watch session. Every callback arrives off the
     * EDT and hops here; the session it carries is re-asked AFTER the hop,
     * because that is exactly where a STOP or a network switch can make
     * the result belong to nobody.
     *
     * <p>{@link Web3StudioTopComponent#rowsChanged} coalesces: a burst of streamed logs queues
     * one repaint, not one per log. The flag is cleared on the EDT before
     * the refresh, so a log landing during the repaint queues the next one.
     */
    private final class WatchUi implements WatchRunner.Ui {

        private final java.util.concurrent.atomic.AtomicBoolean refreshQueued =
                new java.util.concurrent.atomic.AtomicBoolean();

        @Override
        public void status(WatchReconciler session, WatchRunner.Phase phase, long lastBlock) {
            String name = watchNetworkName;
            SwingUtilities.invokeLater(() -> {
                if (session.current()) {
                    window.status(text(phase, name, lastBlock), Color.GRAY);
                }
            });
        }

        @Override
        public void rowsChanged(WatchReconciler session) {
            if (refreshQueued.compareAndSet(false, true)) {
                SwingUtilities.invokeLater(() -> {
                    refreshQueued.set(false);
                    if (session.current()) {
                        watchModel.refresh();
                    }
                });
            }
        }

        @Override
        public void advanced(WatchReconciler session, long block) {
            SwingUtilities.invokeLater(() -> {
                if (!session.current()) {
                    return; // a result belongs to the session that produced it
                }
                watchModel.refresh();
                window.chip(Bundle.Web3StudioTopComponent_chipChainBlock(String.valueOf(window.liveChainId),
                        String.valueOf(block)), OK_GREEN);
            });
        }

        @Override
        public void failed(WatchReconciler session) {
            SwingUtilities.invokeLater(() -> {
                if (session.current()) {
                    window.chip(NOT_CONNECTED, Color.GRAY);
                }
            });
        }

        private String text(WatchRunner.Phase phase, String name, long lastBlock) {
            return switch (phase) {
                case POLLING -> Bundle.Web3StudioTopComponent_watchingStatus(name);
                case STREAMING -> Bundle.Web3StudioTopComponent_watchStreamingStatus(name);
                case FALLBACK -> Bundle.Web3StudioTopComponent_watchFallbackStatus(name);
                case DROPPED -> Bundle.Web3StudioTopComponent_watchDroppedStatus(
                        String.valueOf(lastBlock));
            };
        }
    }

    /** Recomputes (on the EDT) which addresses the poller fetches logs for. */
    void updateWatchAddresses() {
        Network network = window.selectedNetwork();
        String networkName = network == null ? "" : network.name();
        Object filter = watchFilterCombo.getSelectedItem();
        Set<String> addresses = new LinkedHashSet<>();
        for (DeploymentRecord record : window.deployments) {
            if (!record.networkName().equals(networkName)) {
                continue;
            }
            if (filter instanceof DeploymentRecord wanted
                    && !wanted.address().equals(record.address())) {
                continue;
            }
            addresses.add(record.address());
        }
        List<String> fresh = List.copyOf(addresses);
        boolean changed = !fresh.equals(watchAddresses);
        watchAddresses = fresh;
        if (changed) {
            watchRunner.addressesChanged(fresh); // a live logs subscription follows the filter
        }
    }

    void refreshWatchFilter() {
        watchFilterRefreshing = true;
        try {
            Object selected = watchFilterCombo.getSelectedItem();
            watchFilterCombo.removeAllItems();
            watchFilterCombo.addItem(Bundle.Web3StudioTopComponent_allDeployedContracts());
            for (DeploymentRecord record : window.deployments) {
                watchFilterCombo.addItem(record);
            }
            watchFilterCombo.setSelectedItem(
                    selected instanceof DeploymentRecord ? selected
                            : Bundle.Web3StudioTopComponent_allDeployedContracts());
            watchFilterCombo.setMaximumSize(watchFilterCombo.getPreferredSize());
        } finally {
            watchFilterRefreshing = false;
        }
        updateWatchAddresses();
    }

    /** Watch filter entries: "All deployed contracts" or one deployment. */
    private static final class WatchFilterRenderer extends DefaultListCellRenderer {

        @Override
        public Component getListCellRendererComponent(JList<?> list, Object value,
                int index, boolean isSelected, boolean cellHasFocus) {
            super.getListCellRendererComponent(list, value, index, isSelected, cellHasFocus);
            if (value instanceof DeploymentRecord record) {
                // the contract name is external (a cloned workspace's ABI); a
                // list renderer paints <html>-led text as markup, so guard it
                setText(PlainText.plain(record.contractName() + " @ "
                        + DisplayValues.shortAddress(record.address())));
            }
            return this;
        }
    }

    // ---- table models (dumb holders; the wording lives in tested pure classes) ----

    /** The Watch table: a snapshot of the feed, refreshed on the EDT. */
    private final class WatchModel extends AbstractTableModel {

        private List<WatchRows.Cells> cells = List.of();

        void refresh() {
            List<WatchRows.Cells> fresh = new ArrayList<>();
            for (WatchFeed.Row row : feed.rows()) {
                fresh.add(WatchRows.cells(row));
            }
            cells = fresh;
            fireTableDataChanged();
        }

        @Override
        public int getRowCount() {
            return cells.size();
        }

        @Override
        public int getColumnCount() {
            return WatchRows.columns().size();
        }

        @Override
        public String getColumnName(int column) {
            return WatchRows.columns().get(column);
        }

        @Override
        public Object getValueAt(int rowIndex, int columnIndex) {
            WatchRows.Cells row = cells.get(rowIndex);
            return switch (columnIndex) {
                case 0 -> row.block();
                case 1 -> row.what();
                default -> row.details();
            };
        }
    }
}
