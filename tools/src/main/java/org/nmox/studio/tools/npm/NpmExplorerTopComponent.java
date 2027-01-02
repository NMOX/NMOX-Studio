package org.nmox.studio.tools.npm;

import org.nmox.studio.core.spi.LiveRuns;
import java.awt.BorderLayout;
import java.awt.event.ActionEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.logging.Level;
import java.util.logging.Logger;
import javax.swing.*;
import javax.swing.tree.DefaultMutableTreeNode;
import javax.swing.tree.DefaultTreeModel;
import javax.swing.tree.TreePath;
import org.json.JSONObject;
import org.netbeans.api.settings.ConvertAsProperties;
import org.openide.DialogDisplayer;
import org.openide.NotifyDescriptor;
import org.openide.awt.ActionID;
import org.openide.awt.ActionReference;
import org.openide.nodes.Node;
import org.openide.util.NbBundle.Messages;
import org.openide.windows.TopComponent;
import org.openide.util.Lookup;
import org.openide.loaders.DataObject;
import org.openide.filesystems.FileObject;
import org.openide.filesystems.FileUtil;

/**
 * NPM Explorer window showing package.json scripts and dependencies.
 * Provides quick access to run npm commands.
 */
@ConvertAsProperties(
        dtd = "-//org.nmox.studio.tools.npm//NpmExplorer//EN",
        autostore = false
)
@TopComponent.Description(
        preferredID = "NpmExplorerTopComponent",
        iconBase = "org/nmox/studio/tools/npm/npm.png",
        persistenceType = TopComponent.PERSISTENCE_ALWAYS
)
@TopComponent.Registration(mode = "explorer", openAtStartup = true, position = 70)
@ActionID(category = "Window", id = "org.nmox.studio.tools.npm.NpmExplorerTopComponent")
@ActionReference(path = "Menu/Window", position = 333)
@TopComponent.OpenActionRegistration(
        displayName = "#CTL_NpmExplorerAction",
        preferredID = "NpmExplorerTopComponent"
)
@Messages({
    "CTL_NpmExplorerAction=NPM Explorer",
    "CTL_NpmExplorerTopComponent=NPM Explorer",
    "HINT_NpmExplorerTopComponent=Shows NPM scripts and dependencies"
})
public final class NpmExplorerTopComponent extends TopComponent {

    private static final Logger LOG = Logger.getLogger(NpmExplorerTopComponent.class.getName());

    private JTree tree;
    private DefaultTreeModel treeModel;
    private DefaultMutableTreeNode rootNode;
    private JButton installButton;
    private final JButton openFolder = org.nmox.studio.core.util.OpenFolderButton.hidden();
    private NpmService npmService;
    private org.nmox.studio.core.spi.ProjectAim rackRef;
    private org.nmox.studio.core.spi.ProjectAim.Listener rackListener;
    private File currentProjectDir;
    /** A refresh is owed but the tab is hidden; served on componentShowing. */
    boolean refreshPending;

    /**
     * Trailing-edge coalescer for the VISIBLE tab's aim-change refreshes:
     * restart() per event, one refreshProjectView 300ms after the last —
     * a re-aim storm becomes one npm spawn / tree rebuild, not N. (EDT-only;
     * Swing Timer fires on the EDT, so no marshalling needed.)
     */
    final javax.swing.Timer refreshStorm = new javax.swing.Timer(300, e -> {
        if (isShowing()) {
            refreshProjectView();
        } else {
            refreshPending = true; // hidden mid-coalesce: defer to first show
        }
    }) {
        {
            setRepeats(false);
        }
    };

    /**
     * Ledger 29 remainder (v1.48.0): when a Node project is found, its
     * directory's DataObject node becomes this window's activated nodes,
     * so the global selection keeps meaning the project while this tab is
     * active (script/dependency rows are package.json fields, not files —
     * the project node is the honest file-level context for all of them).
     * With NO project we set a {@code null} opinion instead of an empty
     * array, so the registry keeps the last real selection alive — the
     * hand-read fallback in {@link #findProjectDirectory()} depends on it.
     */
    private final org.nmox.studio.core.util.AimNodePublisher aimPublisher =
            new org.nmox.studio.core.util.AimNodePublisher(node -> {
                lastPublished = node;
                setActivatedNodes(new Node[]{node});
            });

    /**
     * The node this explorer itself published, if any. The registry
     * fallback must skip it — reading our own output back would echo a
     * stale project after the aim moved somewhere without one. EDT-written
     * (the publisher delivers on the EDT), read on the EDT (refresh paths).
     */
    private Node lastPublished;

    public NpmExplorerTopComponent() {
        initComponents();
        setName(org.openide.util.NbBundle.getMessage(NpmExplorerTopComponent.class, "CTL_NpmExplorerTopComponent"));
        setToolTipText(org.openide.util.NbBundle.getMessage(NpmExplorerTopComponent.class, "HINT_NpmExplorerTopComponent"));
        
        npmService = Lookup.getDefault().lookup(NpmService.class);
        if (npmService == null) {
            npmService = new NpmService(); // Fallback
        }

        // follow the aimed project: when the rack re-aims, this explorer
        // re-reads the new project's package.json automatically (the
        // listener is subscribed in componentOpened, unsubscribed in
        // componentClosed, so close/reopen cycles never stack copies).
        // Soft dependency by lookup (ledger 30): a null provider means the
        // rack is absent (plain tests) — manual Refresh still works.
        rackRef = org.nmox.studio.core.spi.ProjectAim.find();
        if (rackRef != null) {
            rackListener = new org.nmox.studio.core.spi.ProjectAim.Listener() {
                @Override
                public void projectChanged() {
                    javax.swing.SwingUtilities.invokeLater(() -> {
                        // hidden tabs take a note instead of refreshing: the
                        // no-project branch spawns npm, and a re-aim storm
                        // must not turn into a process storm behind a tab
                        // nobody can see
                        if (isShowing()) {
                            // visible tabs coalesce too: AimNodePublisher's
                            // own doc anticipates 100 projectChanged events
                            // for one aim — a storm must collapse to ONE
                            // trailing refresh, not one spawn/tree-rebuild
                            // per event (the v1.33.2 RefreshCoalescer law,
                            // applied to the visible case)
                            refreshStorm.restart();
                        } else {
                            refreshPending = true;
                        }
                    });
                }
            };
        }
    }

    private void initComponents() {
        setLayout(new BorderLayout());
        
        // Create toolbar
        JToolBar toolbar = new JToolBar();
        toolbar.setFloatable(false);
        
        JButton refreshButton = new JButton(org.openide.util.NbBundle.getMessage(NpmExplorerTopComponent.class, "NpmExplorerTopComponent_refresh"));
        refreshButton.addActionListener(e -> refreshProjectView());
        toolbar.add(refreshButton);
        
        installButton = new JButton(org.openide.util.NbBundle.getMessage(NpmExplorerTopComponent.class, "NpmExplorerTopComponent_install"));
        installButton.addActionListener(e -> runNpmCommand("install"));
        toolbar.add(installButton);
        openFolder.setToolTipText(org.openide.util.NbBundle.getMessage(NpmExplorerTopComponent.class, "NpmExplorerTopComponent_installTooltipNoProject"));
        toolbar.add(openFolder);
        
        add(toolbar, BorderLayout.NORTH);
        
        // Create tree
        rootNode = new DefaultMutableTreeNode(org.openide.util.NbBundle.getMessage(NpmExplorerTopComponent.class, "NpmExplorerTopComponent_npmProject"));
        treeModel = new DefaultTreeModel(rootNode);
        tree = new JTree(treeModel);
        tree.getAccessibleContext().setAccessibleName(org.openide.util.NbBundle.getMessage(
                NpmExplorerTopComponent.class, "NpmExplorerTopComponent_treeA11y"));
        // Script and package names are package.json CONTENT — a cloned
        // repo's "<html><img src=…>" script must paint as characters, never
        // render and fetch (the v1.306.0 law's JTree half, v2.70.0)
        tree.setCellRenderer(org.nmox.studio.core.util.PlainTables.plain(
                new javax.swing.tree.DefaultTreeCellRenderer() {
                    @Override
                    public java.awt.Component getTreeCellRendererComponent(JTree t, Object value,
                            boolean sel, boolean expanded, boolean leaf, int row, boolean focus) {
                        super.getTreeCellRendererComponent(t, value, sel, expanded, leaf, row, focus);
                        // a running script says so on its row (v2.70.0): the
                        // explorer follows LiveRuns while open, so the marker
                        // appears on spawn and leaves on exit or Stop
                        if (value instanceof DefaultMutableTreeNode n
                                && n.getUserObject() instanceof ScriptInfo s
                                && runningScripts.contains(s.name)) {
                            String since = currentProjectDir == null ? "" : NpmService.runningSince(currentProjectDir, s.name);
                            setText(s.name + "  " + org.openide.util.NbBundle.getMessage(NpmExplorerTopComponent.class, "NpmExplorerTopComponent_runningMarker") + (since.isEmpty() ? "" : " " + org.openide.util.NbBundle.getMessage(
                                    NpmExplorerTopComponent.class, "NpmExplorerTopComponent_since", since)));
                        }
                        return this;
                    }
                }));

        // Add double-click handler
        tree.addMouseListener(new MouseAdapter() {
            @Override
            public void mouseClicked(MouseEvent e) {
                if (e.getClickCount() == 2) {
                    TreePath path = tree.getPathForLocation(e.getX(), e.getY());
                    if (path != null) {
                        DefaultMutableTreeNode node = (DefaultMutableTreeNode) path.getLastPathComponent();
                        handleNodeDoubleClick(node);
                    }
                }
            }
        });
        
        // Enter runs the selected script (v2.74.0): the double-click was the
        // only door and a keyboard user had none (the v2.69.9 lesson)
        tree.registerKeyboardAction(e -> {
            DefaultMutableTreeNode node = (DefaultMutableTreeNode) tree.getLastSelectedPathComponent();
            if (node != null) {
                handleNodeDoubleClick(node);
            }
        }, javax.swing.KeyStroke.getKeyStroke("ENTER"), javax.swing.JComponent.WHEN_ANCESTOR_OF_FOCUSED_COMPONENT);

        // Add popup menu
        JPopupMenu popup = new JPopupMenu();
        JMenuItem runItem = new JMenuItem(org.openide.util.NbBundle.getMessage(NpmExplorerTopComponent.class, "NpmExplorerTopComponent_runScript"));
        runItem.addActionListener(e -> {
            DefaultMutableTreeNode node = (DefaultMutableTreeNode) tree.getLastSelectedPathComponent();
            if (node != null) {
                handleNodeDoubleClick(node);
            }
        });
        popup.add(runItem);
        // Stop Script: the row's own ■ (v2.70.0) — enabled only while the
        // clicked script is running; the toolbar ■ stops everything at once
        JMenuItem stopItem = new JMenuItem(org.openide.util.NbBundle.getMessage(NpmExplorerTopComponent.class, "NpmExplorerTopComponent_stopScript"));
        stopItem.addActionListener(e -> {
            DefaultMutableTreeNode node = (DefaultMutableTreeNode) tree.getLastSelectedPathComponent();
            if (node != null && node.getUserObject() instanceof ScriptInfo s && currentProjectDir != null) {
                boolean stopped = NpmService.stopScript(currentProjectDir, s.name);
                org.openide.awt.StatusDisplayer.getDefault().setStatusText(
                        org.nmox.studio.core.util.PlainStatus.text(stopped ? org.openide.util.NbBundle.getMessage(NpmExplorerTopComponent.class, "NpmExplorerTopComponent_stopped", s.name) : org.openide.util.NbBundle.getMessage(NpmExplorerTopComponent.class, "NpmExplorerTopComponent_notRunning", s.name)));
            }
        });
        popup.add(stopItem);
        popup.addPopupMenuListener(new javax.swing.event.PopupMenuListener() {
            @Override
            public void popupMenuWillBecomeVisible(javax.swing.event.PopupMenuEvent e) {
                DefaultMutableTreeNode node = (DefaultMutableTreeNode) tree.getLastSelectedPathComponent();
                boolean script = node != null && node.getUserObject() instanceof ScriptInfo;
                runItem.setEnabled(script);
                stopItem.setEnabled(script && runningScripts.contains(((ScriptInfo) node.getUserObject()).name));
            }

            @Override
            public void popupMenuWillBecomeInvisible(javax.swing.event.PopupMenuEvent e) {
            }

            @Override
            public void popupMenuCanceled(javax.swing.event.PopupMenuEvent e) {
            }
        });
        
        // Run Script spawns the SELECTED node's script; select the
        // clicked node first so a right-click can't run a different
        // script than the one under the cursor (v1.270.0 arc review)
        org.nmox.studio.core.util.Popups.selectOnTrigger(tree);
        tree.setComponentPopupMenu(popup);
        
        JScrollPane scrollPane = new JScrollPane(tree);
        add(scrollPane, BorderLayout.CENTER);
    }

    private void refreshProjectView() {
        // Try to find current project directory
        FileObject projectDir = findProjectDirectory();
        org.nmox.studio.core.util.OpenFolderButton.show(openFolder, projectDir == null);
        if (projectDir == null) {
            showGlobalPackages();
            return;
        }

        File dir = FileUtil.toFile(projectDir);
        currentProjectDir = dir;

        // Load package.json
        File packageJson = new File(dir, "package.json");
        if (!packageJson.exists()) {
            showGlobalPackages();
            return;
        }
        installButton.setEnabled(true);
        installButton.setToolTipText(org.openide.util.NbBundle.getMessage(NpmExplorerTopComponent.class, "NpmExplorerTopComponent_installTooltip"));
        // publish the project as this window's selection (ledger 29). The
        // publisher resolves the DataObject node off-EDT and equality-guards,
        // so re-aim storms cost compares, not disk walks. Refresh only runs
        // while showing (listener gate + componentShowing), so the v1.38.0
        // boot law — hidden tabs resolve nothing — holds by construction.
        aimPublisher.publish(dir);

        try {
            String content = org.nmox.studio.core.util.BoundedReads.read(packageJson.toPath());
            JSONObject json = new JSONObject(content);
            
            rootNode.removeAllChildren();
            rootNode.setUserObject(json.optString("name", org.openide.util.NbBundle.getMessage(NpmExplorerTopComponent.class, "NpmExplorerTopComponent_npmProject")));
            
            // Add scripts node
            if (json.has("scripts")) {
                DefaultMutableTreeNode scriptsNode = new DefaultMutableTreeNode(org.openide.util.NbBundle.getMessage(NpmExplorerTopComponent.class, "NpmExplorerTopComponent_scripts"));
                JSONObject scripts = json.getJSONObject("scripts");
                for (String key : scripts.keySet()) {
                    DefaultMutableTreeNode scriptNode = new DefaultMutableTreeNode(key);
                    scriptNode.setUserObject(new ScriptInfo(key, scripts.getString(key)));
                    scriptsNode.add(scriptNode);
                }
                rootNode.add(scriptsNode);
            }
            
            // Add dependencies node
            if (json.has("dependencies")) {
                DefaultMutableTreeNode depsNode = new DefaultMutableTreeNode(org.openide.util.NbBundle.getMessage(NpmExplorerTopComponent.class, "NpmExplorerTopComponent_dependencies"));
                JSONObject deps = json.getJSONObject("dependencies");
                for (String key : deps.keySet()) {
                    DefaultMutableTreeNode depNode = new DefaultMutableTreeNode(key + " " + deps.getString(key));
                    depsNode.add(depNode);
                }
                rootNode.add(depsNode);
            }
            
            // Add devDependencies node
            if (json.has("devDependencies")) {
                DefaultMutableTreeNode devDepsNode = new DefaultMutableTreeNode(org.openide.util.NbBundle.getMessage(NpmExplorerTopComponent.class, "NpmExplorerTopComponent_devDependencies"));
                JSONObject devDeps = json.getJSONObject("devDependencies");
                for (String key : devDeps.keySet()) {
                    DefaultMutableTreeNode depNode = new DefaultMutableTreeNode(key + " " + devDeps.getString(key));
                    devDepsNode.add(depNode);
                }
                rootNode.add(devDepsNode);
            }
            
            treeModel.reload();
            
            // Expand all nodes
            for (int i = 0; i < tree.getRowCount(); i++) {
                tree.expandRow(i);
            }
            
        } catch (IOException | org.json.JSONException ex) {
            // a malformed package.json is usually one the user is editing in
            // this very IDE right now — say why in the tree, never pop the
            // exception dialog over their typing
            LOG.log(Level.INFO, "package.json unreadable: {0}", ex.getMessage());
            rootNode.removeAllChildren();
            rootNode.setUserObject(org.openide.util.NbBundle.getMessage(NpmExplorerTopComponent.class, "NpmExplorerTopComponent_errorReading", ex.getMessage()));
            treeModel.reload();
        }
    }

    /**
     * No project (or no package.json) is not a dead end: show what npm has
     * installed globally instead. Install is disabled — it means "npm install
     * in the project", and there is no project.
     */
    private void showGlobalPackages() {
        currentProjectDir = null;
        // no project → withdraw any published node. null on purpose, not an
        // empty array: null means "no selection opinion", so the registry
        // keeps the last real selection (an editor file, say) — which the
        // fallback in findProjectDirectory still reads. reset() so re-finding
        // the same project later re-publishes past the equality guard.
        aimPublisher.reset();
        lastPublished = null;
        setActivatedNodes(null);
        installButton.setEnabled(false);
        installButton.setToolTipText(org.openide.util.NbBundle.getMessage(NpmExplorerTopComponent.class, "NpmExplorerTopComponent_installTooltipNoProject"));
        rootNode.removeAllChildren();
        rootNode.setUserObject(org.openide.util.NbBundle.getMessage(NpmExplorerTopComponent.class, "NpmExplorerTopComponent_globalPackages"));
        rootNode.add(new DefaultMutableTreeNode(org.openide.util.NbBundle.getMessage(NpmExplorerTopComponent.class, "NpmExplorerTopComponent_loading")));
        treeModel.reload();
        npmService.listGlobalPackages().whenComplete((packages, error) ->
            SwingUtilities.invokeLater(() -> {
                // a newer refresh may have found a project meanwhile; don't
                // clobber its tree with our stale global listing
                if (currentProjectDir != null) {
                    return;
                }
                rootNode.removeAllChildren();
                if (error != null) {
                    rootNode.setUserObject(org.openide.util.NbBundle.getMessage(NpmExplorerTopComponent.class, "NpmExplorerTopComponent_globalPackages"));
                    rootNode.add(new DefaultMutableTreeNode(
                            org.openide.util.NbBundle.getMessage(NpmExplorerTopComponent.class, "NpmExplorerTopComponent_npmNotFound",
                                    org.nmox.studio.core.process.InstallHints.of("npm"))));
                } else {
                    rootNode.setUserObject(org.openide.util.NbBundle.getMessage(NpmExplorerTopComponent.class, "NpmExplorerTopComponent_globalPackagesCount", String.valueOf(packages.size())));
                    for (NpmService.GlobalPackage pkg : packages) {
                        rootNode.add(new DefaultMutableTreeNode(
                                pkg.name() + "  " + pkg.version()));
                    }
                    if (packages.isEmpty()) {
                        rootNode.add(new DefaultMutableTreeNode(org.openide.util.NbBundle.getMessage(NpmExplorerTopComponent.class, "NpmExplorerTopComponent_noneInstalled")));
                    }
                }
                treeModel.reload();
                tree.expandPath(new TreePath(rootNode.getPath()));
            }));
    }

    private FileObject findProjectDirectory() {
        // Soft aim lookup (ledger 30): no provider (plain tests) falls
        // through to context detection.
        return projectDirectory(org.nmox.studio.core.spi.ProjectAim.find(),
                TopComponent.getRegistry().getActivatedNodes(), lastPublished);
    }

    /**
     * The project this window shows: the aimed one, else the one the
     * window system's selection sits in, else none. Static and fed its
     * inputs so a test can hold what is NOT a source.
     */
    static FileObject projectDirectory(org.nmox.studio.core.spi.ProjectAim aim, Node[] nodes, Node ignore) {
        // First choice: the project the IDE is aimed at (rack/workbench),
        // using the Node manifest directory in mixed monorepos.
        if (aim != null) {
            File aimed = org.nmox.studio.rack.devices.ProjectInspector.kindDir(
                    aim.projectDir(),
                    org.nmox.studio.rack.devices.ProjectInspector.ProjectKind.NODE);
            if (aimed != null && new File(aimed, "package.json").isFile()) {
                return FileUtil.toFileObject(aimed);
            }
        }

        // Fall back to the window system's current selection. Kept even now
        // this explorer publishes a node of its own (v1.48.0): the fallback
        // exists for aims with NO Node project, and in exactly that case
        // this window publishes nothing (a null opinion), so the registry
        // still holds the last real selection — e.g. the editor file whose
        // parent chain carries a package.json. actionsGlobalContext() would
        // read THIS component's lookup the moment the user clicks Refresh
        // here, which is why the registry (not the context) is read. Our
        // own published node is skipped: consuming our own output would
        // echo a stale project after the aim moved on.
        //
        // No third fallback (3.17.0). There was one: the folder the IDE was
        // STARTED from (user.dir), adopted as the project when it held a
        // package.json. Nobody aimed at that folder. Started by `nmox .` in
        // a clone it is the clone, and the explorer listed its scripts one
        // double-click from a run and offered Install in it, with no
        // project open. With nothing aimed and nothing selected the window
        // says so: it lists the global packages, from the home folder.
        return projectFromNodes(nodes, ignore);
    }

    /**
     * The walk-up half of the selection fallback, extracted for tests:
     * the first node whose DataObject sits under a package.json-bearing
     * directory, skipping {@code ignore} — the node this explorer itself
     * published, whose consumption would feed our output back to us.
     */
    static FileObject projectFromNodes(Node[] nodes, Node ignore) {
        for (Node n : nodes) {
            if (n == ignore) {
                continue;
            }
            DataObject dobj = n.getLookup().lookup(DataObject.class);
            if (dobj == null) {
                continue;
            }
            FileObject file = dobj.getPrimaryFile();
            // Walk up to find package.json
            while (file != null) {
                if (file.getFileObject("package.json") != null) {
                    return file;
                }
                file = file.getParent();
            }
        }
        return null;
    }

    private void handleNodeDoubleClick(DefaultMutableTreeNode node) {
        Object userObject = node.getUserObject();
        if (userObject instanceof ScriptInfo) {
            ScriptInfo script = (ScriptInfo) userObject;
            if (runningScripts.contains(script.name)) {
                // a second copy of a running dev server only fights for
                // the port — refuse out loud and name the way to stop it
                org.openide.awt.StatusDisplayer.getDefault().setStatusText(
                        org.nmox.studio.core.util.PlainStatus.text(org.openide.util.NbBundle.getMessage(NpmExplorerTopComponent.class, "NpmExplorerTopComponent_alreadyRunning", script.name)));
                return;
            }
            runNpmCommand("run " + script.name);
        }
    }

    /** Scripts of the current project running right now; refreshed by the LiveRuns listener on the EDT. */
    private java.util.Set<String> runningScripts = java.util.Set.of();

    /** Any-thread listener: recompute on the EDT and repaint the rows. */
    private final Runnable liveRunsListener = () -> SwingUtilities.invokeLater(this::refreshRunning);

    private void refreshRunning() {
        runningScripts = currentProjectDir == null ? java.util.Set.of()
                : NpmService.runningScripts(currentProjectDir);
        tree.repaint();
    }

    private void runNpmCommand(String command) {
        if (currentProjectDir == null) {
            DialogDisplayer.getDefault().notify(new NotifyDescriptor.Message(
                    org.openide.util.NbBundle.getMessage(NpmExplorerTopComponent.class, "NpmExplorerTopComponent_noProjectDir"), NotifyDescriptor.INFORMATION_MESSAGE));
            return;
        }
        
        if (npmService != null) {
            // the folder of the press: a refresh that waits in the queue may show another project next
            File pressedIn = currentProjectDir;
            SwingUtilities.invokeLater(() -> npmService.runCommand(pressedIn, command));
        }
    }

    @Override
    public void componentOpened() {
        if (rackRef != null && rackListener != null) {
            rackRef.addListener(rackListener);
        }
        // symmetric with componentClosed (the listener-symmetry law)
        LiveRuns.addListener(liveRunsListener);
        refreshRunning();
        // No refresh here: open-at-startup tabs get componentOpened during
        // window-system load while hidden behind the selected tab, and the
        // no-project fallback spawns `npm ls -g` — a process this IDE has no
        // business running for a tab nobody is looking at. The refresh waits
        // for componentShowing (the DB Studio Docker-offer idiom), which the
        // window system also fires at startup for the tab that IS selected.
        refreshPending = true;
    }

    @Override
    protected void componentShowing() {
        if (refreshPending) {
            refreshPending = false;
            refreshProjectView();
        }
    }

    @Override
    public void componentClosed() {
        if (rackRef != null && rackListener != null) {
            rackRef.removeListener(rackListener);
        }
        LiveRuns.removeListener(liveRunsListener);
        // symmetric with the publish in refreshProjectView: a closed
        // explorer neither publishes nor pins the project's DataObject,
        // and a reopen re-resolves past the equality guard
        aimPublisher.reset();
        lastPublished = null;
        setActivatedNodes(null);
    }

    void writeProperties(java.util.Properties p) {
        p.setProperty("version", "1.0");
    }

    void readProperties(java.util.Properties p) {
        String version = p.getProperty("version");
    }

    /**
     * Helper class to store script information
     */
    private static class ScriptInfo {
        final String name;
        final String command;

        ScriptInfo(String name, String command) {
            this.name = name;
            this.command = command;
        }

        @Override
        public String toString() {
            return name;
        }
    }
}