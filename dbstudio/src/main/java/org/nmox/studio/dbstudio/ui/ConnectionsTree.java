package org.nmox.studio.dbstudio.ui;

import java.awt.Color;
import java.awt.Component;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import javax.swing.JComponent;
import javax.swing.JScrollPane;
import javax.swing.JTree;
import javax.swing.SwingUtilities;
import javax.swing.event.TreeExpansionEvent;
import javax.swing.event.TreeWillExpandListener;
import javax.swing.tree.DefaultMutableTreeNode;
import javax.swing.tree.DefaultTreeCellRenderer;
import javax.swing.tree.DefaultTreeModel;
import javax.swing.tree.TreePath;
import javax.swing.tree.TreeSelectionModel;
import org.netbeans.api.db.explorer.ConnectionManager;
import org.netbeans.api.db.explorer.DatabaseConnection;
import org.nmox.studio.dbstudio.engine.ApplyTicket;
import org.nmox.studio.dbstudio.engine.DbBackend;
import org.nmox.studio.dbstudio.engine.JdbcUrlDialects;
import org.nmox.studio.dbstudio.engine.ServicesBackend;
import org.nmox.studio.dbstudio.model.ColumnInfo;
import org.nmox.studio.dbstudio.model.ConnectionSpec;
import org.nmox.studio.dbstudio.model.TableInfo;
import org.openide.util.NbBundle.Messages;

import static org.nmox.studio.dbstudio.ui.DbStudioTopComponent.FAIL_RED;
import static org.nmox.studio.dbstudio.ui.DbStudioTopComponent.RP;
import static org.nmox.studio.dbstudio.ui.DbStudioTopComponent.esc;
import static org.nmox.studio.dbstudio.ui.DbStudioTopComponent.isServicesSpec;

/**
 * The tree on the left: the project's connections, the Services window's
 * below them, and under each what it holds, read when it is opened. A
 * double-click or Enter on a table shows its first rows.
 */
@Messages({
    "DbStudioTopComponent_treeA11y=Connections and schema",
    "DbStudioTopComponent_peekOtherDatabase=Console queries \"{0}\" — Edit the connection''s database to \"{1}\" to query it",
    "DbStudioTopComponent_connectionsRoot=Connections",
    "DbStudioTopComponent_noConnectionsYet=No connections yet — use Add below",
    "DbStudioTopComponent_firstRunHint=Add a connection, then double-click a table to peek at its data",
    "DbStudioTopComponent_noServicesConnections=No connections in the Services window",
    "DbStudioTopComponent_empty=(empty)",
    "DbStudioTopComponent_noColumns=(no columns)",
    "DbStudioTopComponent_services=Services",
    "DbStudioTopComponent_servicesBadge=Services · {0}",
    "DbStudioTopComponent_servicesBranch=<html><b>Services</b> <font color='#8a8a8a'>(NetBeans Database Explorer)</font></html>"
})
final class ConnectionsTree {

    private final DbStudioTopComponent window;

    private final Set<Object> loadingNodes = ConcurrentHashMap.newKeySet();

    // PLAIN-TABLE-EXEMPT: DbTreeRenderer writes its own markup (bold while connected, a
    // grey badge), and every name in it goes through esc(); ConnectionsTreeTest holds that
    final JTree tree = new JTree();
    /** The tree node heading the Services branch; recreated by every rebuildTree. */
    private DefaultMutableTreeNode servicesBranchNode;

    ConnectionsTree(DbStudioTopComponent window) {
        this.window = window;
    }

    /** The tree, and what a click, a double-click, Enter and opening a node do in it. */
    JComponent buildTree() {
        tree.getAccessibleContext().setAccessibleName(Bundle.DbStudioTopComponent_treeA11y());
        tree.getSelectionModel().setSelectionMode(TreeSelectionModel.SINGLE_TREE_SELECTION);
        tree.setRootVisible(false);
        tree.setShowsRootHandles(true);
        tree.setCellRenderer(new DbTreeRenderer());
        javax.swing.ToolTipManager.sharedInstance().registerComponent(tree); // a tree asks its rows for a tooltip only then
        tree.addTreeSelectionListener(e -> onTreeSelect());
        tree.addTreeWillExpandListener(new TreeWillExpandListener() {
            @Override
            public void treeWillExpand(TreeExpansionEvent event) {
                DefaultMutableTreeNode node =
                        (DefaultMutableTreeNode) event.getPath().getLastPathComponent();
                Object userObject = node.getUserObject();
                if (userObject instanceof ConnectionSpec spec && hasPlaceholder(node)) {
                    window.connect(spec, node, false);
                } else if (userObject instanceof TableInfo info && hasPlaceholder(node)) {
                    ConnectionSpec spec = specOf(node);
                    if (spec != null) {
                        loadColumns(spec, info, node);
                    }
                }
            }

            @Override
            public void treeWillCollapse(TreeExpansionEvent event) {
            }
        });
        // double-click a table/collection/database → peek at its data: fill
        // the console with an engine-appropriate query and run it. The same
        // gesture every serious DB tool honors; without it the tree feels dead.
        tree.addMouseListener(new java.awt.event.MouseAdapter() {
            @Override
            public void mousePressed(java.awt.event.MouseEvent e) {
                if (e.getClickCount() != 2) {
                    return;
                }
                TreePath path = tree.getPathForLocation(e.getX(), e.getY());
                if (path == null) {
                    return;
                }
                DefaultMutableTreeNode node =
                        (DefaultMutableTreeNode) path.getLastPathComponent();
                if (node.getUserObject() instanceof TableInfo info) {
                    tree.setSelectionPath(path);
                    peek(info);
                }
            }
        });
        // Enter does what the double-click does (3.4): peek a table, and on
        // any other node open or close it, the tree's own gesture
        org.nmox.studio.core.util.KeyboardAccess.onEnter(tree, this::enterOnTree);
        return new JScrollPane(tree);
    }

    /** Enter on the connection tree: a table peeks (the double-click), anything else opens or closes. */
    private void enterOnTree() {
        TreePath path = tree.getSelectionPath();
        if (path == null) {
            return;
        }
        if (((DefaultMutableTreeNode) path.getLastPathComponent()).getUserObject() instanceof TableInfo info) {
            peek(info);
        } else if (tree.isExpanded(path)) {
            tree.collapsePath(path);
        } else {
            tree.expandPath(path);
        }
    }

    /**
     * Double-click peek: put an engine-appropriate preview query for the
     * container into the console and run it. For a CouchDB database node
     * that the spec isn't aimed at, fill the console but explain instead of
     * silently querying the wrong database.
     */
    private void peek(TableInfo info) {
        ConnectionSpec spec = selectedConnection();
        if (spec == null || window.running) {
            return;
        }
        window.activeSpecId = spec.id();
        window.applyConsoleMimeFor(spec);
        int limit = (Integer) window.limitSpinner.getValue();
        window.console.setText(peekTextFor(spec, info, limit));
        if (PeekQueries.runnableAgainst(spec, info)) {
            window.runs.run();
        } else {
            window.status(Bundle.DbStudioTopComponent_peekOtherDatabase(spec.database(), info.name()), FAIL_RED);
        }
    }

    /**
     * The peek text for a container: the engine dialect when DB Studio
     * knows it; otherwise (a Services connection to Derby, Oracle, …)
     * the SQL-standard shape with the URL-inferred identifier quote.
     */
    private String peekTextFor(ConnectionSpec spec, TableInfo info, int limit) {
        if (spec.engine() != null) {
            return PeekQueries.consoleTextFor(spec.engine(), info, limit);
        }
        DatabaseConnection connection = window.serviceConnections.get(spec.id());
        String quote = JdbcUrlDialects.identifierQuote(
                connection == null ? null : connection.getDatabaseURL());
        return PeekQueries.consoleTextFor(quote, info, limit);
    }

    void rebuildTree() {
        DefaultMutableTreeNode root = new DefaultMutableTreeNode(Bundle.DbStudioTopComponent_connectionsRoot());
        for (ConnectionSpec spec : window.specs) {
            DefaultMutableTreeNode node = new DefaultMutableTreeNode(spec);
            node.add(new DefaultMutableTreeNode(Bundle.DbStudioTopComponent_loading()));
            root.add(node);
        }
        if (window.specs.isEmpty()) {
            // first-run guidance: an empty tree with greyed buttons reads as
            // broken; say what to do instead
            root.add(new DefaultMutableTreeNode(Bundle.DbStudioTopComponent_noConnectionsYet()));
            window.status(Bundle.DbStudioTopComponent_firstRunHint(), Color.GRAY);
        }
        // the Services branch always trails the workspace connections
        servicesBranchNode = new DefaultMutableTreeNode(ServicesBranch.INSTANCE);
        servicesBranchNode.add(new DefaultMutableTreeNode(Bundle.DbStudioTopComponent_loading()));
        root.add(servicesBranchNode);
        tree.setModel(new DefaultTreeModel(root));
        window.refreshActions();
        refreshServicesBranch();
    }

    /**
     * Fills the Services branch from the NetBeans Database Explorer:
     * the connection list is read off-EDT (first touch loads the
     * explorer's registry), specs are synthesized per connection, and
     * the branch refills on the EDT. Runs at every tree rebuild and on
     * every ConnectionManager connectionsChanged event; backends and
     * cached containers of connections that left the explorer are
     * dropped (dropping a {@link ServicesBackend} never closes the
     * underlying connection — NetBeans owns it).
     */
    void refreshServicesBranch() {
        RP.post(() -> {
            List<ConnectionSpec> synthesized = new ArrayList<>();
            Map<String, DatabaseConnection> byId = new HashMap<>();
            for (DatabaseConnection connection : servicesConnections()) {
                ConnectionSpec spec = ServicesBackend.specFor(connection);
                synthesized.add(spec);
                byId.put(spec.id(), connection);
            }
            SwingUtilities.invokeLater(() -> {
                window.serviceSpecs.clear();
                window.serviceSpecs.addAll(synthesized);
                window.serviceConnections.clear();
                window.serviceConnections.putAll(byId);
                window.backends.keySet().removeIf(id ->
                        id.startsWith(ServicesBackend.ID_PREFIX) && !byId.containsKey(id));
                window.containerCache.keySet().removeIf(id ->
                        id.startsWith(ServicesBackend.ID_PREFIX) && !byId.containsKey(id));
                DefaultMutableTreeNode branch = servicesBranchNode;
                if (branch == null) {
                    return;
                }
                branch.removeAllChildren();
                if (synthesized.isEmpty()) {
                    branch.add(new DefaultMutableTreeNode(Bundle.DbStudioTopComponent_noServicesConnections()));
                } else {
                    for (ConnectionSpec spec : synthesized) {
                        DefaultMutableTreeNode node = new DefaultMutableTreeNode(spec);
                        node.add(new DefaultMutableTreeNode(Bundle.DbStudioTopComponent_loading()));
                        branch.add(node);
                    }
                }
                ((DefaultTreeModel) tree.getModel()).nodeStructureChanged(branch);
                window.refreshActions();
            });
        });
    }

    /** The explorer's registered connections; empty when it is unavailable (tests, stripped platform). */
    private static List<DatabaseConnection> servicesConnections() {
        try {
            return Arrays.asList(ConnectionManager.getDefault().getConnections());
        } catch (RuntimeException | LinkageError unavailable) {
            return List.of();
        }
    }

    private static boolean hasPlaceholder(DefaultMutableTreeNode node) {
        return node.getChildCount() == 1
                && ((DefaultMutableTreeNode) node.getChildAt(0)).getUserObject() instanceof String;
    }

    void setPlaceholder(DefaultMutableTreeNode node, String text) {
        node.removeAllChildren();
        node.add(new DefaultMutableTreeNode(text));
        ((DefaultTreeModel) tree.getModel()).nodeStructureChanged(node);
    }

    void fillContainers(DefaultMutableTreeNode node, List<TableInfo> containers) {
        node.removeAllChildren();
        if (containers.isEmpty()) {
            node.add(new DefaultMutableTreeNode(Bundle.DbStudioTopComponent_empty()));
        }
        for (TableInfo container : containers) {
            DefaultMutableTreeNode child = new DefaultMutableTreeNode(container);
            child.add(new DefaultMutableTreeNode(Bundle.DbStudioTopComponent_loading()));
            node.add(child);
        }
        ((DefaultTreeModel) tree.getModel()).nodeStructureChanged(node);
    }

    private void loadColumns(ConnectionSpec spec, TableInfo info, DefaultMutableTreeNode node) {
        if (!loadingNodes.add(node)) {
            return;
        }
        ApplyTicket ticket = window.beginReading(spec);
        window.lane(spec).post(() -> {
            DbBackend backend = window.backends.get(spec.id());
            List<ColumnInfo> columns = List.of();
            String error = null;
            String gaveUp = null;
            if (backend != null) {
                try (DbBackend.Work whole = backend.working()) {
                    ticket.runningOn(backend);
                    if (!ticket.cancelled() && !backend.isOpen()) {
                        // closed when an earlier listing was given up, or by the server:
                        // "(no columns)" was said of the table then (seventh review)
                        error = backend.open();
                    }
                    if (error == null && !ticket.cancelled()) {
                        columns = backend.columns(info);
                    }
                }
                gaveUp = backend.gaveUp();
            }
            ticket.reported();
            List<ColumnInfo> read = columns;
            String failure = error;
            String gone = gaveUp;
            SwingUtilities.invokeLater(() -> {
                loadingNodes.remove(node);
                window.endReading(ticket);
                if (ticket.cancelled() || gone != null) {
                    if (backend != null && window.backends.get(spec.id()) == backend) { // else the tree shows another by now
                        window.notRead(node, info.name(), gone, spec);
                    }
                    return;
                }
                if (failure != null) {
                    window.status(Bundle.DbStudioTopComponent_connectFailed(failure), FAIL_RED);
                    tree.collapsePath(new TreePath(node.getPath())); // opening it again asks again
                    return;
                }
                node.removeAllChildren();
                if (read.isEmpty()) {
                    node.add(new DefaultMutableTreeNode(Bundle.DbStudioTopComponent_noColumns()));
                } else {
                    read.forEach(column -> node.add(new DefaultMutableTreeNode(column)));
                }
                ((DefaultTreeModel) tree.getModel()).nodeStructureChanged(node);
            });
        });
    }

    DefaultMutableTreeNode findConnectionNode(String specId) {
        if (!(tree.getModel().getRoot() instanceof DefaultMutableTreeNode root)) {
            return null;
        }
        DefaultMutableTreeNode workspaceHit = findConnectionChild(root, specId);
        if (workspaceHit != null) {
            return workspaceHit;
        }
        DefaultMutableTreeNode branch = servicesBranchNode;
        return branch == null ? null : findConnectionChild(branch, specId);
    }

    private static DefaultMutableTreeNode findConnectionChild(
            DefaultMutableTreeNode parent, String specId) {
        for (int i = 0; i < parent.getChildCount(); i++) {
            DefaultMutableTreeNode child = (DefaultMutableTreeNode) parent.getChildAt(i);
            if (child.getUserObject() instanceof ConnectionSpec spec
                    && spec.id().equals(specId)) {
                return child;
            }
        }
        return null;
    }

    /** The connection owning the current selection, walking up from any depth. */
    ConnectionSpec selectedConnection() {
        TreePath path = tree.getSelectionPath();
        if (path == null) {
            return null;
        }
        return specOf((DefaultMutableTreeNode) path.getLastPathComponent());
    }

    private static ConnectionSpec specOf(DefaultMutableTreeNode node) {
        for (DefaultMutableTreeNode n = node; n != null;
                n = (DefaultMutableTreeNode) n.getParent()) {
            if (n.getUserObject() instanceof ConnectionSpec spec) {
                return spec;
            }
        }
        return null;
    }

    private void onTreeSelect() {
        ConnectionSpec spec = selectedConnection();
        if (spec != null && !spec.id().equals(window.activeSpecId)) {
            window.activeSpecId = spec.id();
            window.applyConsoleMimeFor(spec);
        }
        window.refreshActions();
    }

    /** The connection tree's node for {@code spec}, or null. */
    DefaultMutableTreeNode nodeFor(ConnectionSpec spec) {
        if (!(tree.getModel().getRoot() instanceof DefaultMutableTreeNode root)) {
            return null;
        }
        java.util.Enumeration<javax.swing.tree.TreeNode> en = root.depthFirstEnumeration();
        while (en.hasMoreElements()) {
            DefaultMutableTreeNode node = (DefaultMutableTreeNode) en.nextElement();
            if (node.getUserObject() instanceof ConnectionSpec s && s.id().equals(spec.id())) {
                return node;
            }
        }
        return null;
    }

    /**
     * Selects the connection with the given spec id, scrolling it into
     * view. Best-effort no-op when it isn't in the tree (e.g. the
     * workspace changed since the hit was indexed).
     */
    void selectConnection(String specId) {
        DefaultMutableTreeNode node = findConnectionNode(specId);
        if (node == null) {
            return;
        }
        TreePath path = new TreePath(node.getPath());
        tree.setSelectionPath(path);
        tree.scrollPathToVisible(path);
    }

    /**
     * Selects {@code tableName} under the given connection when its
     * containers are already loaded in the tree; otherwise falls back to
     * selecting the connection itself. Used by Quick Search.
     */
    void selectTable(String specId, String tableName) {
        DefaultMutableTreeNode connectionNode = findConnectionNode(specId);
        if (connectionNode == null || tableName == null) {
            return;
        }
        for (int i = 0; i < connectionNode.getChildCount(); i++) {
            DefaultMutableTreeNode child = (DefaultMutableTreeNode) connectionNode.getChildAt(i);
            if (child.getUserObject() instanceof TableInfo info
                    && tableName.equals(info.name())) {
                TreePath path = new TreePath(child.getPath());
                tree.expandPath(new TreePath(connectionNode.getPath()));
                tree.setSelectionPath(path);
                tree.scrollPathToVisible(path);
                return;
            }
        }
        selectConnection(specId);
    }

    /** Connection: name + grey badge, the engine and what it does about TLS (bold while connected); container: name + kind; column: name : type [PK]. */
    private final class DbTreeRenderer extends DefaultTreeCellRenderer {
        @Override
        public Component getTreeCellRendererComponent(JTree t, Object value, boolean sel,
                boolean expanded, boolean leaf, int row, boolean focus) {
            super.getTreeCellRendererComponent(t, value, sel, expanded, leaf, row, focus);
            setToolTipText(null); // one renderer for every row
            Object userObject = value instanceof DefaultMutableTreeNode node
                    ? node.getUserObject() : null;
            if (userObject instanceof ConnectionSpec spec) {
                DbBackend backend = window.backends.get(spec.id());
                boolean connected = backend != null && backend.isOpen();
                String badge = isServicesSpec(spec)
                        ? Bundle.TlsWords_badge(spec.engine() != null
                                ? Bundle.DbStudioTopComponent_servicesBadge(spec.engine().displayName()) : Bundle.DbStudioTopComponent_services(),
                                Bundle.TlsWords_badgeServices())
                        : TlsWords.badge(spec);
                setText("<html>" + (connected ? "<b>" : "") + esc(spec.name())
                        + (connected ? "</b>" : "")
                        + " <font color='#8a8a8a'>(" + esc(badge)
                        + ")</font></html>");
                String sentence = isServicesSpec(spec) ? Bundle.TlsWords_services() : TlsWords.sentence(spec);
                if (sentence != null) {
                    setToolTipText("<html>" + sentence + "</html>");
                }
            } else if (userObject instanceof ServicesBranch) {
                setText(Bundle.DbStudioTopComponent_servicesBranch());
            } else if (userObject instanceof TableInfo info) {
                String kind = info.kindLabel().isEmpty()
                        ? "" : " <font color='#8a8a8a'>(" + esc(info.kindLabel()) + ")</font>";
                setText("<html>" + esc(info.name()) + kind + "</html>");
            } else if (userObject instanceof ColumnInfo column) {
                setText("<html>" + esc(column.name())
                        + " <font color='#8a8a8a'>: " + esc(column.typeName()) + "</font>"
                        + (column.primaryKey() ? "  <b>[PK]</b>" : "") + "</html>");
            } else if (userObject instanceof String placeholder) {
                setText("<html><i><font color='#8a8a8a'>" + esc(placeholder)
                        + "</font></i></html>");
            }
            return this;
        }
    }

    /**
     * User object heading the Services branch — a marker type, because
     * a plain String would render as a grey placeholder and read as
     * loading state.
     */
    private static final class ServicesBranch {

        static final ServicesBranch INSTANCE = new ServicesBranch();

        private ServicesBranch() {
        }
    }
}
