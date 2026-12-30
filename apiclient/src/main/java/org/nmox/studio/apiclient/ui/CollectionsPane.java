package org.nmox.studio.apiclient.ui;

import java.awt.BorderLayout;
import java.io.File;
import javax.swing.JButton;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.SwingUtilities;
import javax.swing.tree.DefaultMutableTreeNode;
import javax.swing.tree.DefaultTreeModel;
import javax.swing.tree.TreePath;
import javax.swing.tree.TreeSelectionModel;
import org.nmox.studio.apiclient.model.ApiModel.Collection;
import org.nmox.studio.apiclient.model.ApiModel.Request;
import org.nmox.studio.apiclient.ui.ApiClientTopComponent.TokenPush;
import org.openide.DialogDisplayer;
import org.openide.NotifyDescriptor;
import org.openide.util.NbBundle.Messages;

import static org.nmox.studio.apiclient.ui.ApiClientTopComponent.RP;
import static org.nmox.studio.apiclient.ui.ApiClientTopComponent.SAVES;
import static org.nmox.studio.apiclient.ui.ApiClientTopComponent.menuMask;

/**
 * The tree of collections and what is done in it: selecting, adding,
 * duplicating, renaming and deleting. A copy's token is copied and a
 * deleted request's token is forgotten off the event thread, in the folder
 * the gesture was made in.
 */
@Messages({
    "ApiClientTopComponent_runCollection=Run Collection",
    "# {0} - the request's name",
    "ApiClientTopComponent_runRequestGone=The request \"{0}\" is no longer in the workspace.",
    "ApiClientTopComponent_duplicate=Duplicate",
    "ApiClientTopComponent_rename=Rename…",
    "ApiClientTopComponent_delete=Delete",
    "ApiClientTopComponent_addCollection=+ Collection",
    "ApiClientTopComponent_addRequest=+ Request",
    "ApiClientTopComponent_importButton=Import…",
    "ApiClientTopComponent_importButtonTooltip=Import curl / .http / OpenAPI / Postman / HAR, or export a collection to .http",
    "ApiClientTopComponent_collections=Collections",
    "ApiClientTopComponent_history=History",
    "ApiClientTopComponent_session=Session",
    "ApiClientTopComponent_workspaceRoot=Workspace",
    "ApiClientTopComponent_selectRequestToDuplicate=Select a request to duplicate.",
    "ApiClientTopComponent_duplicatedAs=Duplicated as \"{0}\".",
    "ApiClientTopComponent_nameInput=Name:",
    "ApiClientTopComponent_renameTitle=Rename",
    "ApiClientTopComponent_deleteCollectionConfirm=Delete collection \"{0}\" and its {1,choice,0#{1,number,0} requests|1#{1,number,0} request|1<{1,number,0} requests}?",
    "ApiClientTopComponent_deleteCollectionTitle=Delete collection"
})
final class CollectionsPane {

    private final ApiClientTopComponent window;

    CollectionsPane(ApiClientTopComponent window) {
        this.window = window;
    }

    /** The token this folder's slot has for a request, as the window looks it up. */
    String hydrateAuthNow(Request r, File dir) {
        return window.tokenFor(r, dir);
    }

    /** EDT. The folder a gesture is made in. */
    private File boundDir() {
        return window.boundDir();
    }

    /** EDT. {@link #duplicateSelected}, for the window. */
    void duplicate() {
        duplicateSelected();
    }

    /** EDT. {@link #deleteSelected}, for the window. */
    void delete() {
        deleteSelected();
    }

    // ---- left: collections tree ----

    JPanel buildTree() {
        JPanel panel = new JPanel(new BorderLayout());
        window.tree.getSelectionModel().setSelectionMode(TreeSelectionModel.SINGLE_TREE_SELECTION);
        window.tree.setRootVisible(false);
        window.tree.addTreeSelectionListener(e -> onTreeSelect());
        // Delete also lives where the platform puts it: the context menu
        // and the Delete key — reachable regardless of panel geometry
        javax.swing.JPopupMenu treeMenu = new javax.swing.JPopupMenu();
        javax.swing.JMenuItem runItem = new javax.swing.JMenuItem(Bundle.ApiClientTopComponent_runCollection());
        runItem.addActionListener(e -> window.runSelected());
        treeMenu.add(runItem);
        treeMenu.addSeparator();
        javax.swing.JMenuItem duplicateItem = new javax.swing.JMenuItem(Bundle.ApiClientTopComponent_duplicate());
        duplicateItem.addActionListener(e -> duplicateSelected());
        treeMenu.add(duplicateItem);
        javax.swing.JMenuItem renameItem = new javax.swing.JMenuItem(Bundle.ApiClientTopComponent_rename());
        renameItem.addActionListener(e -> renameSelected());
        treeMenu.add(renameItem);
        treeMenu.addSeparator();
        javax.swing.JMenuItem deleteItem = new javax.swing.JMenuItem(Bundle.ApiClientTopComponent_delete());
        deleteItem.addActionListener(e -> deleteSelected());
        treeMenu.add(deleteItem);
        // Duplicate/Rename/Delete read the tree SELECTION; a right-click
        // must therefore select what it hit first — a request delete has
        // no confirm and wipes the keychain token, so acting on a stale
        // selection is silent data loss (v1.270.0 arc review)
        org.nmox.studio.core.util.Popups.selectOnTrigger(window.tree);
        window.tree.setComponentPopupMenu(treeMenu);
        window.tree.getInputMap().put(javax.swing.KeyStroke.getKeyStroke("DELETE"), "nmox-delete");
        window.tree.getInputMap().put(javax.swing.KeyStroke.getKeyStroke("BACK_SPACE"), "nmox-delete");
        window.tree.getActionMap().put("nmox-delete", new javax.swing.AbstractAction() {
            @Override
            public void actionPerformed(java.awt.event.ActionEvent e) {
                deleteSelected();
            }
        });
        // ⌘D / Ctrl+D duplicates — the Postman muscle memory, scoped to
        // the tree so it can't shadow an editor binding elsewhere
        window.tree.getInputMap().put(javax.swing.KeyStroke.getKeyStroke(
                java.awt.event.KeyEvent.VK_D,
                menuMask()),
                "nmox-duplicate");
        window.tree.getActionMap().put("nmox-duplicate", new javax.swing.AbstractAction() {
            @Override
            public void actionPerformed(java.awt.event.ActionEvent e) {
                duplicateSelected();
            }
        });
        panel.add(new JScrollPane(window.tree), BorderLayout.CENTER);

        // a 2x2 grid, not a JToolBar: a toolbar clips without a chevron,
        // and four buttons cannot fit one row at minimum panel width no
        // matter the margins — the v1.167.0/v1.182.0 "Dele" class, closed
        // structurally. Every button is visible at every width.
        JPanel tools = new JPanel(new java.awt.GridLayout(2, 2, 2, 2));
        // a button too: a context menu is out of reach without a mouse, and
        // the chord beside Send's (⇧⌘Enter) is the platform's Show Editor Only
        JButton runBtn = new JButton(Bundle.ApiClientTopComponent_runCollection());
        runBtn.addActionListener(e -> window.runSelected());
        JButton addCol = new JButton(Bundle.ApiClientTopComponent_addCollection());
        addCol.addActionListener(e -> addCollection());
        JButton addReq = new JButton(Bundle.ApiClientTopComponent_addRequest());
        addReq.addActionListener(e -> addRequest());
        // one Import… menu button: two separate buttons overflowed the
        // toolbar at the default panel width and silently hid Delete
        // (2026-07-26 gauntlet find — a JToolBar clips without a chevron)
        JButton importBtn = new JButton(Bundle.ApiClientTopComponent_importButton());
        importBtn.setToolTipText(Bundle.ApiClientTopComponent_importButtonTooltip());
        importBtn.addActionListener(e -> {
            // the library scan is file IO — off the EDT (v1.33.1), menu on
            // the callback, button disabled until it shows so two fast
            // clicks cannot stack two popups (the v1.296.0 review find,
            // applied here on day one instead of re-learned)
            importBtn.setEnabled(false);
            RP.post(() -> {
                java.util.List<org.nmox.studio.apiclient.api.HttpLibrary.Entry> library =
                        org.nmox.studio.apiclient.api.HttpLibrary.list();
                java.awt.EventQueue.invokeLater(() -> {
                    importBtn.setEnabled(true);
                    window.importExport.showImportMenu(importBtn, library);
                });
            });
        });
        // (menu construction lives in showImportMenu so the library scan can
        // feed it from off the EDT)
        JButton del = new JButton(Bundle.ApiClientTopComponent_delete());
        del.addActionListener(e -> deleteSelected());
        tools.add(addCol);
        tools.add(addReq);
        tools.add(importBtn);
        tools.add(del);
        JPanel south = new JPanel(new BorderLayout(2, 2));
        south.add(runBtn, BorderLayout.NORTH);
        south.add(tools, BorderLayout.CENTER);
        panel.add(south, BorderLayout.SOUTH);

        // v1.197.0: the left panel is tabbed — Collections | History.
        // History is the DB Studio parity request: every send leaves a
        // findable row (authored model only; see SendHistory's law).
        javax.swing.JTabbedPane leftTabs = new javax.swing.JTabbedPane();
        leftTabs.addTab(Bundle.ApiClientTopComponent_collections(), panel);
        leftTabs.addTab(Bundle.ApiClientTopComponent_history(), window.historyPane.buildHistoryPanel());
        leftTabs.addTab(Bundle.ApiClientTopComponent_session(), window.session);
        JPanel wrapper = new JPanel(new BorderLayout());
        wrapper.add(leftTabs, BorderLayout.CENTER);
        return wrapper;
    }

    /** EDT. Goes to a request, if the workspace still has it. */
    void showInTree(Request request) {
        DefaultMutableTreeNode node = findNode(request);
        if (node == null) {
            org.openide.awt.StatusDisplayer.getDefault().setStatusText(org.nmox.studio.core.util.PlainStatus.text(
                    Bundle.ApiClientTopComponent_runRequestGone(request.name)));
        }
        if (node != null) {
            TreePath path = new TreePath(node.getPath());
            window.tree.setSelectionPath(path);
            window.tree.scrollPathToVisible(path);
        }
    }

    // ---- tree model + selection ----

    void rebuildTree() {
        DefaultMutableTreeNode root = new DefaultMutableTreeNode(Bundle.ApiClientTopComponent_workspaceRoot());
        for (Collection c : window.workspace.collections) {
            DefaultMutableTreeNode cn = new DefaultMutableTreeNode(c);
            for (Request r : c.requests) {
                cn.add(new DefaultMutableTreeNode(r));
            }
            root.add(cn);
        }
        window.tree.setModel(new DefaultTreeModel(root));
        for (int i = 0; i < window.tree.getRowCount(); i++) {
            window.tree.expandRow(i);
        }
        window.tree.setCellRenderer(new RequestTreeRenderer());
    }

    private void onTreeSelect() {
        DefaultMutableTreeNode node = (DefaultMutableTreeNode) window.tree.getLastSelectedPathComponent();
        if (node != null && node.getUserObject() instanceof Request r) {
            window.showRequest(r);
        }
    }

    void restoreSelection() {
        if (window.current == null) {
            return;
        }
        DefaultMutableTreeNode n = findNode(window.current);
        if (n != null) {
            window.tree.setSelectionPath(new TreePath(n.getPath()));
        }
    }

    /** The tree node whose user object IS {@code userObject}, else null. */
    private DefaultMutableTreeNode findNode(Object userObject) {
        DefaultMutableTreeNode root = (DefaultMutableTreeNode) window.tree.getModel().getRoot();
        java.util.Enumeration<javax.swing.tree.TreeNode> en = root.depthFirstEnumeration();
        while (en.hasMoreElements()) {
            DefaultMutableTreeNode n = (DefaultMutableTreeNode) en.nextElement();
            if (n.getUserObject() == userObject) {
                return n;
            }
        }
        return null;
    }

    /**
     * Repaints one node's label after its model object changed — the
     * SAFE alternative to reload()+restoreSelection() when the caller
     * may be inside a Swing notification. {@code nodeChanged} fires only
     * treeNodesChanged, so no TreeSelectionListener runs and nothing
     * re-enters the editor bindings; selection and expansion survive.
     */
    void repaintTreeLabel(Object userObject) {
        DefaultMutableTreeNode n = findNode(userObject);
        if (n != null) {
            ((DefaultTreeModel) window.tree.getModel()).nodeChanged(n);
        }
    }

    // ---- CRUD ----

    Collection selectedCollection() {
        DefaultMutableTreeNode node = (DefaultMutableTreeNode) window.tree.getLastSelectedPathComponent();
        if (node == null) {
            return window.workspace.collections.isEmpty() ? null : window.workspace.collections.get(0);
        }
        if (node.getUserObject() instanceof Collection c) {
            return c;
        }
        if (node.getUserObject() instanceof Request r) {
            for (Collection c : window.workspace.collections) {
                if (c.requests.contains(r)) {
                    return c;
                }
            }
        }
        return window.workspace.collections.isEmpty() ? null : window.workspace.collections.get(0);
    }

    void addCollection() {
        Collection c = new Collection();
        c.name = "New collection";
        window.workspace.collections.add(c);
        rebuildTree();
        window.touch();
    }

    private void addRequest() {
        Collection c = selectedCollection();
        if (c == null) {
            addCollection();
            c = window.workspace.collections.get(window.workspace.collections.size() - 1);
        }
        Request r = new Request();
        c.requests.add(r);
        rebuildTree();
        window.current = r;
        restoreSelection();
        window.touch();
    }

    private void duplicateSelected() {
        DefaultMutableTreeNode node = (DefaultMutableTreeNode) window.tree.getLastSelectedPathComponent();
        if (node == null || !(node.getUserObject() instanceof Request r)) {
            window.status(Bundle.ApiClientTopComponent_selectRequestToDuplicate());
            return;
        }
        Request copy = Request.duplicate(r);
        for (Collection c : window.workspace.collections) {
            int at = c.requests.indexOf(r);
            if (at >= 0) {
                c.requests.add(at + 1, copy);
                break;
            }
        }
        // the copy's auth secret goes to the keychain under ITS fresh id
        // — deliberately: duplicate-and-tweak expects working auth, and
        // the secrets law is about the FILE, not the keychain. Off the
        // EDT, keyring calls may block on OS prompts. v1.201.0: the
        // SOURCE may not be hydrated yet — load it here, in the same
        // task, so the copy carries the real token.
        final Request source = r;
        File dir = boundDir();
        // one typed a moment ago is stored first: the copy takes over what is known of THAT one
        TokenPush push = window.workspaceReadOnly ? null : window.pushOf(source);
        if (push != null) {
            SAVES.save(() -> window.push(dir, push));
        }
        RP.post(() -> {
            hydrateAuthNow(source, dir);
            SwingUtilities.invokeLater(() -> {
                String token = source.authToken == null ? "" : source.authToken;
                if (!token.isEmpty() && SendPath.blank(copy.authToken)) {
                    copy.authToken = token;
                }
                if (token.isEmpty() || !token.equals(copy.authToken)) {
                    return; // none to copy, or another one was typed into the copy meanwhile
                }
                window.hydratedAuth.add(copy);
                window.keptTokens.put(copy, token);
                SAVES.save(() -> org.nmox.studio.apiclient.api.SavedTokens.copy(dir, source.id, copy.id, token));
                if (window.current == copy) {
                    window.withLoading(() -> window.authField.setText(token));
                    window.authTab.refreshTokenNote();
                }
            });
        });
        rebuildTree();
        window.current = copy;
        restoreSelection();
        window.touch();
        window.status(Bundle.ApiClientTopComponent_duplicatedAs(copy.name));
    }

    private void renameSelected() {
        DefaultMutableTreeNode node = (DefaultMutableTreeNode) window.tree.getLastSelectedPathComponent();
        if (node == null) {
            return;
        }
        Object obj = node.getUserObject();
        String existing = obj instanceof Collection c ? c.name
                : obj instanceof Request r ? r.name : null;
        if (existing == null) {
            return;
        }
        NotifyDescriptor.InputLine in = new NotifyDescriptor.InputLine(Bundle.ApiClientTopComponent_nameInput(), Bundle.ApiClientTopComponent_renameTitle());
        in.setInputText(existing);
        org.nmox.studio.apiclient.model.ApiModel.Workspace opened = window.workspace;
        if (DialogDisplayer.getDefault().notify(in) != NotifyDescriptor.OK_OPTION
                || in.getInputText().isBlank() || window.envs.reloadedSince(opened)) {
            return;
        }
        String name = in.getInputText().trim();
        if (obj instanceof Collection c) {
            c.name = name;
        } else {
            ((Request) obj).name = name;
        }
        rebuildTree();
        restoreSelection();
        window.touch();
    }

    private void deleteSelected() {
        DefaultMutableTreeNode node = (DefaultMutableTreeNode) window.tree.getLastSelectedPathComponent();
        if (node == null) {
            return;
        }
        Object obj = node.getUserObject();
        // a deleted request's auth token must leave the OS keychain with
        // it (v1.200.0, the DB Studio remove-connection parity) — the id
        // is gone from the file forever, so a kept entry is an orphaned
        // secret nothing can ever read again. Off the EDT: keyring calls
        // may block on OS prompts.
        //
        // The slot emptied is THIS workspace folder's own for the request.
        // Since tokens moved there this still deleted the bare-id slot an
        // older release used: it left this folder's token behind as the
        // orphan the line above forbids, and it removed a slot that is
        // nobody's provably (the id is the file's; another project that
        // shares it would have lost its token to a Delete made here).
        java.util.List<String> forget = new java.util.ArrayList<>();
        File forgetIn = boundDir();
        if (obj instanceof Request r) {
            window.workspace.collections.forEach(c -> c.requests.remove(r));
            forget.add(r.id);
        } else if (obj instanceof Collection c) {
            // there is no undo here, and Delete now rides a KEY too — a
            // non-empty collection gets the v1.98.0 safe-default confirm
            // (Enter lands on No); an empty one deletes without ceremony
            if (!c.requests.isEmpty()) {
                org.nmox.studio.apiclient.model.ApiModel.Workspace opened = window.workspace;
                Object answer = org.openide.DialogDisplayer.getDefault().notify(
                        new org.openide.NotifyDescriptor(
                                Bundle.ApiClientTopComponent_deleteCollectionConfirm(c.name, c.requests.size()),
                                Bundle.ApiClientTopComponent_deleteCollectionTitle(),
                                org.openide.NotifyDescriptor.YES_NO_OPTION,
                                org.openide.NotifyDescriptor.QUESTION_MESSAGE,
                                null, org.openide.NotifyDescriptor.NO_OPTION));
                if (answer != org.openide.NotifyDescriptor.YES_OPTION
                        || window.envs.reloadedSince(opened)) {
                    return; // still in the file it was read from, so its tokens stay too
                }
            }
            c.requests.forEach(r -> forget.add(r.id));
            window.workspace.collections.remove(c);
        } else {
            return;
        }
        if (!forget.isEmpty()) {
            // on the save lane, behind any store of the same token still on its way
            SAVES.save(() -> org.nmox.studio.apiclient.api.SavedTokens.clear(forgetIn, forget));
        }
        rebuildTree();
        window.touch();
    }
}
