package org.nmox.studio.apiclient.ui;

import java.awt.BorderLayout;
import java.io.File;
import java.io.IOException;
import java.util.Objects;
import java.util.logging.Level;
import java.util.logging.Logger;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import org.nmox.studio.apiclient.api.WorkspaceIO;
import org.nmox.studio.apiclient.model.ApiModel.AuthType;
import org.nmox.studio.apiclient.model.ApiModel.Collection;
import org.nmox.studio.apiclient.model.ApiModel.Request;
import org.nmox.studio.apiclient.model.ApiModel.Workspace;
import org.nmox.studio.apiclient.model.SendHistory;
import org.nmox.studio.core.util.PersonalState;
import org.nmox.studio.core.util.SinceRead;
import org.openide.util.NbBundle.Messages;

/**
 * This person's sends in this project, newest first: the list, going back to
 * one of them, and clearing them. They are kept outside the shared file.
 */
@Messages({
    "ApiClientTopComponent_historyFailed=failed",
    "ApiClientTopComponent_historyMillis=({0,number,0} ms)",
    "ApiClientTopComponent_historyTooltip=Double-click restores a send as a new request (auth token not carried — re-enter it)",
    "ApiClientTopComponent_restoreAsRequest=Restore as request",
    "ApiClientTopComponent_clearHistory=Clear history",
    "ApiClientTopComponent_restored=Restored from history.",
    "ApiClientTopComponent_restoredReenterAuth=Restored from history — re-enter the auth token (secrets never ride history).",
    "ApiClientTopComponent_clearHistoryConfirm=Clear all {0,number,0} history entries?"
})
final class HistoryPane {

    private final ApiClientTopComponent window;

    HistoryPane(ApiClientTopComponent window) {
        this.window = window;
    }

    // send history (v1.197.0)
    private final javax.swing.DefaultListModel<org.nmox.studio.apiclient.model.SendHistory.Entry>
            historyModel = new javax.swing.DefaultListModel<>();
    final javax.swing.JList<org.nmox.studio.apiclient.model.SendHistory.Entry>
            historyList = new javax.swing.JList<>(historyModel);

    // ---- left panel: send history (v1.197.0) ----

    JPanel buildHistoryPanel() {
        // the row shows the sent METHOD and URL, and a request imported from
        // Postman/HAR/OpenAPI carries an external URL — keep markup literal
        // so a crafted one can't make the IDE fetch it at paint time
        // (the v1.208.0 class; v1.311.0 extends the sweep to cell renderers)
        historyList.setCellRenderer(org.nmox.studio.core.util.PlainTables.plain(
                new javax.swing.DefaultListCellRenderer() {
            @Override
            public java.awt.Component getListCellRendererComponent(javax.swing.JList<?> list,
                    Object value, int index, boolean selected, boolean focus) {
                super.getListCellRendererComponent(list, value, index, selected, focus);
                if (value instanceof org.nmox.studio.apiclient.model.SendHistory.Entry e) {
                    String when = org.nmox.studio.core.util.Clocks.display(e.timestamp);
                    String outcome = e.status == 0 ? Bundle.ApiClientTopComponent_historyFailed() : String.valueOf(e.status);
                    // LRM first: a method and URL read left to right, and an
                    // Arabic clock (`2:14 م`) would otherwise set the row's
                    // paragraph direction, as it did in DB Studio's history
                    setText("‎" + when + "  " + e.method + " " + e.url
                            + "  → " + outcome
                            + (e.durationMs > 0 ? " " + Bundle.ApiClientTopComponent_historyMillis(e.durationMs) : ""));
                }
                return this;
            }
        }));
        historyList.setToolTipText(Bundle.ApiClientTopComponent_historyTooltip());
        historyList.addMouseListener(new java.awt.event.MouseAdapter() {
            @Override
            public void mouseClicked(java.awt.event.MouseEvent e) {
                if (e.getClickCount() == 2) {
                    restoreFromHistory(historyList.getSelectedValue());
                }
            }
        });
        javax.swing.JPopupMenu menu = new javax.swing.JPopupMenu();
        javax.swing.JMenuItem restore = new javax.swing.JMenuItem(Bundle.ApiClientTopComponent_restoreAsRequest());
        restore.addActionListener(e -> restoreFromHistory(historyList.getSelectedValue()));
        menu.add(restore);
        javax.swing.JMenuItem clear = new javax.swing.JMenuItem(Bundle.ApiClientTopComponent_clearHistory());
        clear.addActionListener(e -> clearHistory());
        menu.add(clear);
        org.nmox.studio.core.util.Popups.selectOnTrigger(historyList);
        historyList.setComponentPopupMenu(menu);

        JPanel panel = new JPanel(new BorderLayout());
        panel.add(new JScrollPane(historyList), BorderLayout.CENTER);
        return panel;
    }

    /** EDT. Repopulates the list from the workspace, newest first. */
    void refreshHistory() {
        historyModel.clear();
        for (org.nmox.studio.apiclient.model.SendHistory.Entry e : window.workspace.history) {
            historyModel.addElement(e);
        }
    }

    /** The sends that a reading of their project may have missed. */
    private final SinceRead<SendHistory.Entry> since = new SinceRead<>(SendHistory.CAP);

    /**
     * EDT. Records the SENT request (not whatever is selected now) in the
     * project it was sent from, which the window may have left by now.
     *
     * @param from  the project it was sent from
     * @param asked the workspace it was sent from
     * @param kept  run on the EDT once the project that was left has it on the disk
     */
    void recordHistory(Request sent, int status, long durationMs, File from, Workspace asked, Runnable kept) {
        SendHistory.Entry entry = SendHistory.of(System.currentTimeMillis(), sent, status, durationMs);
        SinceRead.Late<SendHistory.Entry> late = since.add(from, entry);
        if (Objects.equals(from, window.boundDir())) {
            SendHistory.record(window.workspace.history, entry);
            refreshHistory();
            // a Send used to rewrite the committed .nmoxapi.json (3.4): the
            // history is this person's, so it goes to their own state only
            window.savePersonal(late::written);
            return;
        }
        String held = WorkspaceIO.personalJson(asked);
        ApiClientTopComponent.SAVES.save(() -> {
            try {
                PersonalState.write(from, WorkspaceIO.PERSONAL_STUDIO, WorkspaceIO.withSend(
                        PersonalState.read(from, WorkspaceIO.PERSONAL_STUDIO), held, entry));
                late.written();
                javax.swing.SwingUtilities.invokeLater(kept);
            } catch (IOException ex) {
                Logger.getLogger(HistoryPane.class.getName()).log(Level.WARNING,
                        "API Studio could not keep a send in the history of " + from, ex);
            }
        });
    }

    /** EDT. {@code read} was just read from {@code dir}: it gets the sends that were not on the disk yet when that began. */
    void addLanded(File dir, Workspace read, long began) {
        for (SendHistory.Entry entry : since.missed(dir, began)) {
            if (read.history.stream().noneMatch(e -> e.timestamp == entry.timestamp && e.url.equals(entry.url)
                    && e.method.equals(entry.method))) {
                SendHistory.record(read.history, entry);
            }
        }
    }


    private void restoreFromHistory(org.nmox.studio.apiclient.model.SendHistory.Entry entry) {
        if (entry == null) {
            return;
        }
        if (window.workspace.collections.isEmpty()) {
            window.workspace.collections.add(new Collection());
        }
        Collection target = window.collections.selectedCollection() != null
                ? window.collections.selectedCollection() : window.workspace.collections.get(0);
        Request restored = org.nmox.studio.apiclient.model.SendHistory.restore(entry);
        target.requests.add(restored);
        window.collections.rebuildTree();
        window.selectRequest(target.name, restored.name);
        window.touch();
        org.openide.awt.StatusDisplayer.getDefault().setStatusText(
                org.nmox.studio.core.util.PlainStatus.text(entry.authType == AuthType.NONE
                ? Bundle.ApiClientTopComponent_restored()
                : Bundle.ApiClientTopComponent_restoredReenterAuth()));
    }

    private void clearHistory() {
        if (window.workspace.history.isEmpty()) {
            return;
        }
        org.nmox.studio.apiclient.model.ApiModel.Workspace opened = window.workspace;
        // the v1.98.0 safe-default idiom: Enter must not destroy
        Object answer = org.openide.DialogDisplayer.getDefault().notify(
                new org.openide.NotifyDescriptor(
                        Bundle.ApiClientTopComponent_clearHistoryConfirm(window.workspace.history.size()),
                        Bundle.ApiClientTopComponent_clearHistory(),
                        org.openide.NotifyDescriptor.YES_NO_OPTION,
                        org.openide.NotifyDescriptor.QUESTION_MESSAGE,
                        null, org.openide.NotifyDescriptor.NO_OPTION));
        if (answer != org.openide.NotifyDescriptor.YES_OPTION || window.envs.reloadedSince(opened)) {
            return;
        }
        window.workspace.history.clear();
        since.forget(window.boundDir()); // a reading under way must not bring them back
        refreshHistory();
        window.savePersonal();
    }
}
