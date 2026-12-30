package org.nmox.studio.dbstudio.ui;

import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.util.ArrayList;
import java.util.List;
import javax.swing.DefaultListCellRenderer;
import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JList;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.SwingUtilities;
import org.nmox.studio.core.util.PlainText;
import org.nmox.studio.dbstudio.io.DbWorkspaceIO;
import org.nmox.studio.dbstudio.io.WorkspaceEdits;
import org.nmox.studio.dbstudio.model.ConnectionSpec;
import org.openide.DialogDescriptor;
import org.openide.DialogDisplayer;
import org.openide.NotifyDescriptor;
import org.openide.util.NbBundle.Messages;

import static org.nmox.studio.dbstudio.ui.DbStudioTopComponent.FAIL_RED;
import static org.nmox.studio.dbstudio.ui.DbStudioTopComponent.OK_GREEN;
import static org.nmox.studio.dbstudio.ui.DbStudioTopComponent.engineLabel;
import static org.nmox.studio.dbstudio.ui.DbStudioTopComponent.esc;

/**
 * The project's named queries: the list over the console, saving the console
 * under a name, and the dialog that renames and deletes them.
 */
@Messages({
    "DbStudioTopComponent_savedComboA11y=Saved queries",
    "DbStudioTopComponent_manageSaved=Manage…",
    "DbStudioTopComponent_savedComboTooltip=Saved queries — selecting one loads it into the console",
    "DbStudioTopComponent_nothingToSave=Nothing to save — the console is empty",
    "DbStudioTopComponent_nameInput=Name:",
    "DbStudioTopComponent_saveQueryTitle=Save Query",
    "DbStudioTopComponent_savedQueryNeedsName=A saved query needs a name",
    "DbStudioTopComponent_saved=Saved \"{0}\"",
    "DbStudioTopComponent_loaded=Loaded \"{0}\"",
    "DbStudioTopComponent_rename=Rename…",
    "DbStudioTopComponent_delete=Delete…",
    "DbStudioTopComponent_newNameInput=New name:",
    "DbStudioTopComponent_renameSavedQueryTitle=Rename Saved Query",
    "DbStudioTopComponent_savedQueryExists=A saved query named \"{0}\" already exists",
    "DbStudioTopComponent_renamedTo=Renamed to \"{0}\"",
    "DbStudioTopComponent_deleteSavedQueryConfirm=Delete saved query \"{0}\"?",
    "DbStudioTopComponent_deleteSavedQueryTitle=Delete Saved Query",
    "DbStudioTopComponent_deleted=Deleted \"{0}\"",
    "DbStudioTopComponent_manageSavedQueriesTitle=Manage Saved Queries",
    "DbStudioTopComponent_noSavedQueries=No saved queries",
    "DbStudioTopComponent_savedQueriesPrompt=Saved queries…"
})
final class SavedQueries {

    private final DbStudioTopComponent window;

    private final JComboBox<Object> savedCombo = new JComboBox<>();
    /** The combo's trailing action row: opens the Manage dialog (v1.266.0). */
    private static final String MANAGE_SAVED = Bundle.DbStudioTopComponent_manageSaved();
    /** Guards the saved-combo's action listener during programmatic refills. */
    private boolean savedComboRefreshing;
    /** The project's saved queries — mirrors .nmoxdb.json. */
    List<DbWorkspaceIO.SavedQuery> savedQueries = new ArrayList<>();

    SavedQueries(DbStudioTopComponent window) {
        this.window = window;
    }

    /** The list of saved queries over the console. */
    JComboBox<Object> buildSavedCombo() {
        savedCombo.getAccessibleContext().setAccessibleName(Bundle.DbStudioTopComponent_savedComboA11y());
        savedCombo.setRenderer(new SavedQueryRenderer());
        savedCombo.setToolTipText(Bundle.DbStudioTopComponent_savedComboTooltip());
        savedCombo.addActionListener(e -> savedQueryPicked());
        return savedCombo;
    }

    /** "Save query…": name prompt (default = the text's first 30 chars), replace-by-name. */
    void saveCurrentQuery() {
        String text = window.console.getText();
        if (ConsoleMimes.isPlaceholderOrBlank(text)) {
            window.status(Bundle.DbStudioTopComponent_nothingToSave(), FAIL_RED);
            return;
        }
        NotifyDescriptor.InputLine input =
                new NotifyDescriptor.InputLine(Bundle.DbStudioTopComponent_nameInput(), Bundle.DbStudioTopComponent_saveQueryTitle());
        input.setInputText(WorkspaceEdits.defaultName(text));
        java.io.File asked = window.boundDir();
        if (DialogDisplayer.getDefault().notify(input) != NotifyDescriptor.OK_OPTION
                || window.pending.leftSince(asked)) {
            return;
        }
        String name = input.getInputText().strip();
        if (name.isEmpty()) {
            window.status(Bundle.DbStudioTopComponent_savedQueryNeedsName(), FAIL_RED);
            return;
        }
        ConnectionSpec spec = window.activeSpec();
        savedQueries = WorkspaceEdits.withSaved(savedQueries,
                new DbWorkspaceIO.SavedQuery(name, text, spec == null ? "" : engineLabel(spec)));
        window.save();
        refreshSavedCombo();
        window.status(Bundle.DbStudioTopComponent_saved(name), OK_GREEN);
    }

    /** Selecting a saved query loads it into the console; the combo snaps back to its label. */
    private void savedQueryPicked() {
        if (savedComboRefreshing) {
            return;
        }
        Object picked = savedCombo.getSelectedItem();
        if (picked instanceof DbWorkspaceIO.SavedQuery query) {
            window.console.setText(query.text());
            window.status(Bundle.DbStudioTopComponent_loaded(query.name()), Color.GRAY);
        } else if (MANAGE_SAVED.equals(picked)) {
            SwingUtilities.invokeLater(this::manageSavedQueries);
        }
        if (picked instanceof DbWorkspaceIO.SavedQuery || MANAGE_SAVED.equals(picked)) {
            SwingUtilities.invokeLater(() -> {
                savedComboRefreshing = true;
                try {
                    savedCombo.setSelectedIndex(0);
                } finally {
                    savedComboRefreshing = false;
                }
            });
        }
    }

    /**
     * The Manage Saved Queries dialog: a list plus Rename/Delete. All
     * list edits go through {@link WorkspaceEdits} (pure, test-pinned);
     * Delete defaults to the SAFE button per the v1.98.0 idiom, and a
     * rename that would collide with another saved query is refused
     * with a status line rather than silently destroying it.
     */
    private void manageSavedQueries() {
        java.io.File asked = window.boundDir(); // the list below is that project's
        javax.swing.DefaultListModel<DbWorkspaceIO.SavedQuery> model =
                new javax.swing.DefaultListModel<>();
        savedQueries.forEach(model::addElement);
        javax.swing.JList<DbWorkspaceIO.SavedQuery> list = new javax.swing.JList<>(model);
        list.setCellRenderer(new SavedQueryRenderer());
        list.setVisibleRowCount(8);
        if (!model.isEmpty()) {
            list.setSelectedIndex(0);
        }
        JButton rename = new JButton(Bundle.DbStudioTopComponent_rename());
        JButton delete = new JButton(Bundle.DbStudioTopComponent_delete());
        Runnable syncButtons = () -> {
            boolean has = list.getSelectedValue() != null;
            rename.setEnabled(has);
            delete.setEnabled(has);
        };
        list.addListSelectionListener(e -> syncButtons.run());
        syncButtons.run();
        rename.addActionListener(e -> {
            DbWorkspaceIO.SavedQuery q = list.getSelectedValue();
            if (q == null) {
                return;
            }
            NotifyDescriptor.InputLine input =
                    new NotifyDescriptor.InputLine(Bundle.DbStudioTopComponent_newNameInput(), Bundle.DbStudioTopComponent_renameSavedQueryTitle());
            input.setInputText(q.name());
            if (DialogDisplayer.getDefault().notify(input) != NotifyDescriptor.OK_OPTION
                    || window.pending.leftSince(asked)) {
                return;
            }
            String newName = input.getInputText().strip();
            if (newName.isEmpty() || newName.equals(q.name())) {
                return;
            }
            java.util.List<DbWorkspaceIO.SavedQuery> renamed =
                    WorkspaceEdits.withRenamed(savedQueries, q.name(), newName);
            if (renamed.equals(savedQueries)) {
                window.status(Bundle.DbStudioTopComponent_savedQueryExists(newName), FAIL_RED);
                return;
            }
            savedQueries = renamed;
            window.save();
            refreshSavedCombo();
            int index = list.getSelectedIndex();
            model.clear();
            savedQueries.forEach(model::addElement);
            list.setSelectedIndex(Math.min(index, model.size() - 1));
            window.status(Bundle.DbStudioTopComponent_renamedTo(newName), OK_GREEN);
        });
        delete.addActionListener(e -> {
            DbWorkspaceIO.SavedQuery q = list.getSelectedValue();
            if (q == null) {
                return;
            }
            // full ctor so Enter lands on the SAFE option (v1.98.0 law)
            NotifyDescriptor confirm = new NotifyDescriptor(
                    org.nmox.studio.core.util.PlainDialogs.plain(Bundle.DbStudioTopComponent_deleteSavedQueryConfirm(q.name()), Bundle.DbStudioTopComponent_messageA11y()),
                    Bundle.DbStudioTopComponent_deleteSavedQueryTitle(),
                    NotifyDescriptor.YES_NO_OPTION,
                    NotifyDescriptor.QUESTION_MESSAGE,
                    null,
                    NotifyDescriptor.NO_OPTION);
            if (DialogDisplayer.getDefault().notify(confirm) != NotifyDescriptor.YES_OPTION
                    || window.pending.leftSince(asked)) {
                return;
            }
            savedQueries = WorkspaceEdits.withoutSaved(savedQueries, q.name());
            window.save();
            refreshSavedCombo();
            int index = list.getSelectedIndex();
            model.removeElement(q);
            if (!model.isEmpty()) {
                list.setSelectedIndex(Math.min(index, model.size() - 1));
            }
            syncButtons.run();
            window.status(Bundle.DbStudioTopComponent_deleted(q.name()), Color.GRAY);
        });
        JPanel south = new JPanel(new java.awt.FlowLayout(java.awt.FlowLayout.LEADING));
        south.add(rename);
        south.add(delete);
        JPanel panel = new JPanel(new BorderLayout(0, 6));
        panel.add(new JScrollPane(list), BorderLayout.CENTER);
        panel.add(south, BorderLayout.SOUTH);
        DialogDescriptor dd = new DialogDescriptor(panel, Bundle.DbStudioTopComponent_manageSavedQueriesTitle(),
                true, new Object[]{DialogDescriptor.CLOSED_OPTION}, DialogDescriptor.CLOSED_OPTION,
                DialogDescriptor.DEFAULT_ALIGN, null, null);
        DialogDisplayer.getDefault().notify(dd);
    }

    void refreshSavedCombo() {
        savedComboRefreshing = true;
        try {
            savedCombo.removeAllItems();
            savedCombo.addItem(savedQueries.isEmpty()
                    ? Bundle.DbStudioTopComponent_noSavedQueries() : Bundle.DbStudioTopComponent_savedQueriesPrompt());
            for (DbWorkspaceIO.SavedQuery query : savedQueries) {
                savedCombo.addItem(query);
            }
            if (!savedQueries.isEmpty()) {
                // renaming/deleting lives behind one row instead of a
                // context menu a combo popup cannot host (v1.266.0 — the
                // DBA persona walk found saved queries could only ever be
                // recalled; a typo'd name lived forever unless the user
                // hand-edited .nmoxdb.json)
                savedCombo.addItem(MANAGE_SAVED);
            }
            savedCombo.setSelectedIndex(0);
            savedCombo.setEnabled(!savedQueries.isEmpty());
            savedCombo.setMaximumSize(savedCombo.getPreferredSize());
        } finally {
            savedComboRefreshing = false;
        }
    }

    /** Saved-query combo entries: the name, plus a grey engine badge. */
    private static final class SavedQueryRenderer extends DefaultListCellRenderer {
        @Override
        public Component getListCellRendererComponent(JList<?> list, Object value,
                int index, boolean isSelected, boolean cellHasFocus) {
            super.getListCellRendererComponent(list, value, index, isSelected, cellHasFocus);
            if (value instanceof DbWorkspaceIO.SavedQuery query) {
                setText("<html>" + esc(query.name())
                        + (query.engine().isEmpty() ? ""
                                : " <font color='#8a8a8a'>[" + esc(query.engine()) + "]</font>")
                        + "</html>");
                setToolTipText(PlainText.plain(query.text()));
            }
            return this;
        }
    }
}
