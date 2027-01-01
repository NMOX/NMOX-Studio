package org.nmox.studio.dbstudio.ui;

import java.awt.Color;
import java.awt.Component;
import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import javax.swing.DefaultListCellRenderer;
import javax.swing.DefaultListModel;
import javax.swing.JComponent;
import javax.swing.JList;
import javax.swing.JScrollPane;
import org.nmox.studio.core.util.PersonalState;
import org.nmox.studio.core.util.SinceRead;
import org.nmox.studio.dbstudio.io.DbWorkspaceIO;
import org.nmox.studio.dbstudio.io.WorkspaceEdits;
import org.openide.util.NbBundle.Messages;

import static org.nmox.studio.dbstudio.ui.DbStudioTopComponent.MONO;
import static org.nmox.studio.dbstudio.ui.DbStudioTopComponent.SAVES;

/**
 * What this person ran in this project, newest first: the History tab, the
 * copy kept outside the shared file, and going back to an entry.
 */
@Messages({
    "DbStudioTopComponent_historyA11y=Query history",
    "DbStudioTopComponent_historyTooltip=Double-click an entry, or press Enter, to load it back into the console",
    "DbStudioTopComponent_loadedFromHistory=Loaded from history"
})
final class RunHistory {

    private final DbStudioTopComponent window;

    private final ConsoleHistory history = new ConsoleHistory();

    /** The project's persisted console history (newest first) — mirrors .nmoxdb.json. */
    List<DbWorkspaceIO.HistoryEntry> persistedHistory = new ArrayList<>();
    private final DefaultListModel<ConsoleHistory.Entry> historyModel = new DefaultListModel<>();
    private final JList<ConsoleHistory.Entry> historyList =
            org.nmox.studio.core.util.TextDirection.keepLeftToRight(new JList<>(historyModel));

    RunHistory(DbStudioTopComponent window) {
        this.window = window;
    }

    /** The runs that a reading of their project may have missed. */
    private final SinceRead<DbWorkspaceIO.HistoryEntry> since = new SinceRead<>(DbWorkspaceIO.HISTORY_CAP);

    /** EDT. When the reading began that {@link #seed} gets next ({@link SinceRead#begins}); by itself, one that missed nothing written. */
    long readingBegan = Long.MAX_VALUE - 1;

    /**
     * EDT: a console run has ended; it is in the history of the project it
     * was run in, which the window may have left by now.
     *
     * @param asked  the project it was run in
     * @param before that project's history when the run began: what the
     *               run is added to where no file of this person's has one yet
     * @param kept   run on the EDT once the project that was left has it on the disk
     */
    void ran(String text, String engine, File asked, List<DbWorkspaceIO.HistoryEntry> before, Runnable kept) {
        DbWorkspaceIO.HistoryEntry run = new DbWorkspaceIO.HistoryEntry(text, engine, System.currentTimeMillis());
        SinceRead.Late<DbWorkspaceIO.HistoryEntry> late = since.add(asked, run);
        if (asked.equals(window.boundDir())) {
            history.add(text, engine, run.at());
            // Until 3.4 every Run saved the whole committed .nmoxdb.json, SQL
            // text included, so two people sharing the project conflicted on
            // every merge; the history is theirs, and only their own state is written
            persistedHistory = WorkspaceEdits.withRun(persistedHistory, run);
            savePersonal(late::written);
            refreshHistory();
            return;
        }
        SAVES.save(() -> {
            try {
                List<DbWorkspaceIO.HistoryEntry> there = DbWorkspaceIO.personalHistory(
                        PersonalState.read(asked, DbWorkspaceIO.PERSONAL_STUDIO));
                PersonalState.write(asked, DbWorkspaceIO.PERSONAL_STUDIO, DbWorkspaceIO.personalJson(
                        WorkspaceEdits.withRun(there != null ? there : before, run)));
                late.written();
                javax.swing.SwingUtilities.invokeLater(kept);
            } catch (IOException ex) {
                java.util.logging.Logger.getLogger(RunHistory.class.getName()).log(java.util.logging.Level.WARNING,
                        "DB Studio could not keep a run in the history of " + asked, ex);
            }
        });
    }

    /** The History tab's list. */
    JComponent buildHistory() {
        historyList.getAccessibleContext().setAccessibleName(Bundle.DbStudioTopComponent_historyA11y());
        historyList.setCellRenderer(new HistoryRenderer());
        historyList.setToolTipText(Bundle.DbStudioTopComponent_historyTooltip());
        historyList.addMouseListener(new java.awt.event.MouseAdapter() {
            @Override
            public void mouseClicked(java.awt.event.MouseEvent e) {
                int index = historyList.locationToIndex(e.getPoint());
                if (e.getClickCount() == 2 && index >= 0) {
                    loadHistory(index);
                }
            }
        });
        // Enter loads the selected entry, as the double-click does (3.4)
        org.nmox.studio.core.util.KeyboardAccess.onEnter(historyList,
                () -> loadHistory(historyList.getSelectedIndex()));
        return new JScrollPane(historyList);
    }

    /** A history entry back into the console — the double-click's and Enter's one body. */
    private void loadHistory(int index) {
        if (index < 0 || index >= historyModel.size()) {
            return;
        }
        window.console.setText(historyModel.get(index).text());
        window.status(Bundle.DbStudioTopComponent_loadedFromHistory(), Color.GRAY);
    }

    /** EDT: the workspace of the bound project was read; its runs replace the ones on the list. */
    void seed(List<DbWorkspaceIO.HistoryEntry> entries) {
        persistedHistory = new ArrayList<>(entries);
        for (DbWorkspaceIO.HistoryEntry run : since.missed(window.boundDir(), readingBegan)) {
            persistedHistory = WorkspaceEdits.withRun(persistedHistory, run);
        }
        readingBegan = Long.MAX_VALUE - 1;
        // reseed the History tab from the persisted entries (stored newest
        // first; adding oldest-first rebuilds that order)
        history.clear();
        for (int i = persistedHistory.size() - 1; i >= 0; i--) {
            DbWorkspaceIO.HistoryEntry entry = persistedHistory.get(i);
            history.add(entry.text(), entry.engine(), entry.at());
        }
        refreshHistory();
    }

    private void refreshHistory() {
        historyModel.clear();
        history.entries().forEach(historyModel::addElement);
    }

    /**
     * EDT: writes this person's console history (3.4) — the snapshot taken
     * here, the write on the save lane. Written even while the shared file
     * is read-only: it is not that file.
     */
    void savePersonal() {
        savePersonal(() -> { });
    }

    /** @param written run on the save lane once it is on the disk */
    private void savePersonal(Runnable written) {
        File dir = window.boundDir();
        String json = DbWorkspaceIO.personalJson(persistedHistory);
        SAVES.save(() -> {
            try {
                org.nmox.studio.core.util.PersonalState.write(dir, DbWorkspaceIO.PERSONAL_STUDIO, json);
                written.run();
            } catch (IOException ex) {
                java.util.logging.Logger.getLogger(DbStudioTopComponent.class.getName())
                        .log(java.util.logging.Level.WARNING,
                                "DB Studio could not keep its history for " + dir, ex);
            }
        });
    }

    /**
     * History entries: time, engine badge, first line of the run text. A
     * history row is read by a person, so its clock follows their language
     * (v2.104.0) — resolved per paint, so a live switch is picked up.
     */
    private static final class HistoryRenderer extends DefaultListCellRenderer {
        @Override
        public Component getListCellRendererComponent(JList<?> list, Object value,
                int index, boolean isSelected, boolean cellHasFocus) {
            super.getListCellRendererComponent(list, value, index, isSelected, cellHasFocus);
            if (value instanceof ConsoleHistory.Entry entry) {
                String firstLine = entry.text().strip();
                int newline = firstLine.indexOf('\n');
                if (newline >= 0) {
                    firstLine = firstLine.substring(0, newline) + " …";
                }
                if (firstLine.length() > 90) {
                    firstLine = firstLine.substring(0, 87) + "…";
                }
                // LRM first: the row is SQL and reads left to right, but an
                // Arabic clock ends in a letter (`2:14 م`), and a label takes its
                // paragraph direction from its first strong character, so the
                // statement's semicolon moved to the far left (the Arabic walk)
                setText("‎" + org.nmox.studio.core.util.Clocks.display(entry.timestamp())
                        + "  [" + entry.engine() + "]  " + firstLine);
                setFont(MONO);
            }
            return this;
        }
    }
}
