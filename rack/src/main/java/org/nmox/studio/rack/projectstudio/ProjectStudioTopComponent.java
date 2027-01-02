package org.nmox.studio.rack.projectstudio;

import org.nmox.studio.core.util.PlainText;
import java.awt.BorderLayout;
import java.io.File;
import java.io.IOException;
import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JFileChooser;
import javax.swing.JLabel;
import javax.swing.JMenuItem;
import javax.swing.JPopupMenu;
import javax.swing.JToolBar;
import javax.swing.SwingUtilities;
import org.netbeans.api.settings.ConvertAsProperties;
import org.nmox.studio.rack.model.Rack;
import org.nmox.studio.rack.service.RackService;
import org.openide.DialogDisplayer;
import org.openide.NotifyDescriptor;
import org.openide.awt.ActionID;
import org.openide.awt.ActionReference;
import org.openide.util.NbBundle.Messages;
import org.openide.windows.TopComponent;

/**
 * Project Studio: the project lifecycle tool. Start a project from a
 * template (sources + pre-wired rack patch), switch between recent
 * projects, CRUD the file tree, and edit package.json - all aimed at
 * the same rack the Task Rack window renders.
 */
@ConvertAsProperties(
        dtd = "-//org.nmox.studio.rack//ProjectStudio//EN",
        autostore = false
)
@TopComponent.Description(
        preferredID = "ProjectStudioTopComponent",
        persistenceType = TopComponent.PERSISTENCE_ALWAYS
)
@TopComponent.Registration(mode = "explorer", openAtStartup = true, position = 50)
@ActionID(category = "Window", id = "org.nmox.studio.rack.projectstudio.ProjectStudioTopComponent")
@ActionReference(path = "Menu/Window", position = 240)
@TopComponent.OpenActionRegistration(
        displayName = "#CTL_ProjectStudioAction",
        preferredID = "ProjectStudioTopComponent"
)
@Messages({
    "CTL_ProjectStudioAction=Project Studio",
    "CTL_ProjectStudioTopComponent=Project Studio",
    "HINT_ProjectStudioTopComponent=Start, configure and edit web projects wired to the Task Rack",
    "ProjectStudioTopComponent_newButton=New…",
    "ProjectStudioTopComponent_newTooltip=Create a project from a template, infra pre-wired in the rack",
    "ProjectStudioTopComponent_openButton=Open…",
    "ProjectStudioTopComponent_openTooltip=Open an existing project here and in the rack",
    "ProjectStudioTopComponent_openChooserTitle=Open Project Directory",
    "ProjectStudioTopComponent_recentButton=Recent ▾",
    "ProjectStudioTopComponent_noRecentProjects=(no recent projects)",
    "ProjectStudioTopComponent_configureButton=Configure…",
    "ProjectStudioTopComponent_configureTooltip=Edit package.json: identity, scripts, dependencies",
    "ProjectStudioTopComponent_configOpenFailed=Could not open the configuration: {0}",
    "ProjectStudioTopComponent_projectsTabButton=Projects Tab",
    "ProjectStudioTopComponent_projectsTabTooltip=Open this folder as a platform project: git colors, history, diff and search light up in the Projects view",
    "ProjectStudioTopComponent_noManifestStatus=No recognized project manifest in this folder",
    "ProjectStudioTopComponent_openAsProjectFailed=Open as project failed: {0}",
    "ProjectStudioTopComponent_terminalButton=Terminal",
    "ProjectStudioTopComponent_terminalTooltip=Open a terminal — in the project directory when the platform supports it",
    "# {0} - the label of the button that makes a project",
    "ProjectStudioTopComponent_aimNoManifest=(no project here yet: {0} makes one)",
    "ProjectStudioTopComponent_aimStaticSite=(static site)",
    "ProjectStudioTopComponent_aimLearningSpace=(learning space)",
    "ProjectStudioTopComponent_terminalFallbackStatus=Terminal: Window ▸ IDE Tools ▸ Terminal"
})
public final class ProjectStudioTopComponent extends TopComponent {

    private final Rack rack = RackService.getDefault().getRack();
    private final FileTreePanel treePanel = new FileTreePanel();
    /**
     * The aimed path. A PathLabel, because a plain label asked for the width
     * of the whole path and a deep one pushed the dock across two thirds of
     * the window (walked in 3.1.0).
     */
    private final org.nmox.studio.core.util.PathLabel statusLabel = new org.nmox.studio.core.util.PathLabel();
    private final Rack.Listener rackListener = new Rack.Listener() {
        @Override
        public void projectChanged() {
            SwingUtilities.invokeLater(ProjectStudioTopComponent.this::syncToRack);
            // selection follows the aim only while showing; componentShowing
            // catches up on whatever moved while hidden (ledger 29)
            if (aimNodeShowing) {
                aimPublisher.publish(rack.getProjectDir());
            }
        }
    };

    /**
     * Ledger 29 (v1.45.0, file-selection remainder v1.48.0): the tree's
     * selected file — or the aimed directory when nothing is selected —
     * becomes this window's activated nodes, so the global selection
     * (and the platform's context actions: Team menu, git Annotate on
     * a FILE) sees what the studio is showing whenever it is active.
     * The default TopComponent lookup proxies activated nodes.
     */
    private final org.nmox.studio.core.util.AimNodePublisher aimPublisher =
            new org.nmox.studio.core.util.AimNodePublisher(node ->
                    setActivatedNodes(new org.openide.nodes.Node[]{node}));

    /**
     * True between componentShowing and componentHidden/Closed: a hidden
     * default-open tab must resolve nothing at boot (the v1.38.0 law).
     * Volatile — the rack listener fires off-EDT on async switches.
     */
    private volatile boolean aimNodeShowing;

    /** Off-EDT lane for the "Open as project" manifest scan (disk IO). */
    private static final org.openide.util.RequestProcessor OPEN_AS_RP =
            new org.openide.util.RequestProcessor("nmox-open-as-project", 1);

    public ProjectStudioTopComponent() {
        setName(org.openide.util.NbBundle.getMessage(ProjectStudioTopComponent.class, "CTL_ProjectStudioTopComponent"));
        setToolTipText(org.openide.util.NbBundle.getMessage(ProjectStudioTopComponent.class, "HINT_ProjectStudioTopComponent"));
        setLayout(new BorderLayout());

        add(buildToolbar(), BorderLayout.NORTH);
        add(treePanel, BorderLayout.CENTER);
        statusLabel.setBorder(BorderFactory.createEmptyBorder(3, 8, 3, 8));
        add(statusLabel, BorderLayout.SOUTH);
        // Ledger 29 remainder (v1.48.0): tree selection drives the published
        // context. Fires on the EDT with the in-memory File only; the
        // publisher resolves the DataObject node off-EDT and equality-guards,
        // so a held arrow key is a stream of cheap compares, not disk walks.
        treePanel.setSelectionListener(this::selectionChanged);
        // the line under the tree names the folder's manifest; a package.json
        // written into an open folder appeared in the tree while the line went
        // on saying "(no manifest yet)" (3.24.16)
        treePanel.setChangeListener(() -> nameManifest(rack.getProjectDir()));
        // v1.285.0: the tree's context menu has offered Cut/Copy/Delete
        // since v1.64.0, but those are CallbackSystemActions — without
        // these bindings in the ActionMap this TopComponent's default
        // lookup exposes, every one of them was permanently disabled.
        treePanel.installExplorerActions(getActionMap());
        // No syncToRack here: this tab is open-at-startup, so componentOpened
        // always follows construction and runs its own sync — a constructor
        // sync lists the project directory and spins up a FileWatcher twice
        // per boot.
    }

    private JToolBar buildToolbar() {
        JToolBar bar = new JToolBar();
        bar.setFloatable(false);

        JButton newProject = new JButton(Bundle.ProjectStudioTopComponent_newButton());
        newProject.setToolTipText(Bundle.ProjectStudioTopComponent_newTooltip());
        newProject.addActionListener(e -> {
            NewProjectDialog dialog = new NewProjectDialog(this);
            dialog.setVisible(true);
            // rack aiming happens inside the dialog; tree follows via listener
        });
        bar.add(newProject);

        JButton open = new JButton(Bundle.ProjectStudioTopComponent_openButton());
        open.setToolTipText(Bundle.ProjectStudioTopComponent_openTooltip());
        open.addActionListener(e -> {
            JFileChooser chooser = new JFileChooser(rack.getProjectDir());
            chooser.setFileSelectionMode(JFileChooser.DIRECTORIES_ONLY);
            chooser.setDialogTitle(Bundle.ProjectStudioTopComponent_openChooserTitle());
            if (chooser.showOpenDialog(this) == JFileChooser.APPROVE_OPTION) {
                RackService.getDefault().openProject(chooser.getSelectedFile());
            }
        });
        bar.add(open);

        JButton recent = new JButton(Bundle.ProjectStudioTopComponent_recentButton());
        recent.addActionListener(e -> {
            JPopupMenu menu = new JPopupMenu();
            var projects = RackService.getDefault().getRecentProjects();
            if (projects.isEmpty()) {
                JMenuItem none = new JMenuItem(Bundle.ProjectStudioTopComponent_noRecentProjects());
                none.setEnabled(false);
                menu.add(none);
            }
            for (File dir : projects) {
                JMenuItem item = new JMenuItem(PlainText.plain(dir.getName()));
                item.setToolTipText(PlainText.plain(dir.getAbsolutePath()));
                item.addActionListener(a -> RackService.getDefault().openProject(dir));
                menu.add(item);
            }
            menu.show(recent, 0, recent.getHeight());
        });
        bar.add(recent);
        bar.addSeparator();

        JButton configure = new JButton(Bundle.ProjectStudioTopComponent_configureButton());
        configure.setToolTipText(Bundle.ProjectStudioTopComponent_configureTooltip());
        configure.addActionListener(e -> {
            try {
                new ProjectConfigDialog(this, rack.getProjectDir()).setVisible(true);
            } catch (IOException ex) {
                DialogDisplayer.getDefault().notify(new NotifyDescriptor.Message(
                        org.nmox.studio.core.util.PlainDialogs.plain(Bundle.ProjectStudioTopComponent_configOpenFailed(ex.getMessage()), "Message"),
                        NotifyDescriptor.WARNING_MESSAGE));
            }
        });
        bar.add(configure);
        bar.addSeparator();

        JButton asProject = new JButton(Bundle.ProjectStudioTopComponent_projectsTabButton());
        asProject.setToolTipText(Bundle.ProjectStudioTopComponent_projectsTabTooltip());
        asProject.addActionListener(e -> {
            java.io.File projectDir = rack.getProjectDir();
            // findProject scans the folder for a manifest (disk IO) — off the
            // EDT, the same rule RackService's bridge follows; a cold cache or
            // network mount must not freeze the UI on this click
            OPEN_AS_RP.post(() -> {
                try {
                    // toFileObject requires a normalized file; a project dir
                    // picked via dialog or persisted state may carry '..' or a symlink
                    org.openide.filesystems.FileObject dir = org.openide.filesystems.FileUtil
                            .toFileObject(org.openide.filesystems.FileUtil
                                    .normalizeFile(projectDir));
                    org.netbeans.api.project.Project project = dir == null ? null
                            : org.netbeans.api.project.ProjectManager.getDefault().findProject(dir);
                    if (project != null) {
                        org.netbeans.api.project.ui.OpenProjects.getDefault()
                                .open(new org.netbeans.api.project.Project[]{project}, false, true);
                    } else {
                        org.openide.awt.StatusDisplayer.getDefault()
                                .setStatusText(Bundle.ProjectStudioTopComponent_noManifestStatus());
                    }
                } catch (Exception ex) {
                    org.openide.awt.StatusDisplayer.getDefault()
                            .setStatusText(Bundle.ProjectStudioTopComponent_openAsProjectFailed(ex.getMessage()));
                }
            });
        });
        bar.add(asProject);

        JButton terminal = new JButton(Bundle.ProjectStudioTopComponent_terminalButton());
        terminal.setToolTipText(Bundle.ProjectStudioTopComponent_terminalTooltip());
        terminal.addActionListener(e -> openTerminal());
        bar.add(terminal);
        return bar;
    }

    private void syncToRack() {
        File dir = rack.getProjectDir();
        treePanel.setRootDirectory(dir);
        statusLabel.setPath(dir.getAbsolutePath());
        nameManifest(dir);
    }

    /**
     * The kind walk stats the root and one level of children — off the EDT
     * (v1.33.1 law), newest aim wins; the suffix lands a beat later.
     */
    private void nameManifest(File dir) {
        KIND_RP.post(() -> {
            org.nmox.studio.rack.devices.ProjectInspector.ProjectKind kind =
                    org.nmox.studio.rack.devices.ProjectInspector.detectKind(dir);
            SwingUtilities.invokeLater(() -> {
                if (dir.equals(rack.getProjectDir())) {
                    statusLabel.setPath(dir.getAbsolutePath() + aimSuffix(kind));
                }
            });
        });
    }

    private static final org.openide.util.RequestProcessor KIND_RP =
            new org.openide.util.RequestProcessor("nmox-projectstudio-kind", 1, true);

    /** For the tests: wait until the manifest's lane has run everything posted so far. */
    static void awaitKind() {
        KIND_RP.post(() -> { }).waitFinished();
    }

    /** For the tests: the line under the tree, whole. */
    String footer() {
        return statusLabel.getPath();
    }

    /**
     * What the footer says after the aimed path. It said "(no
     * package.json)" for EVERY non-Node aim since v0.x — a Cargo project,
     * a Go module, a learning space — as if the polyglot IDE still
     * measured projects by one manifest (v2.85.0). Node stays bare (the
     * common case, no noise); the detected manifest names itself; the
     * two last resorts and the learning kind speak plainly.
     */
    static String aimSuffix(org.nmox.studio.rack.devices.ProjectInspector.ProjectKind kind) {
        switch (kind) {
            case NODE:
                return "";
            case NONE:
                return "  " + Bundle.ProjectStudioTopComponent_aimNoManifest(Bundle.ProjectStudioTopComponent_newButton());
            case STATIC:
                return "  " + Bundle.ProjectStudioTopComponent_aimStaticSite();
            case LEARN:
                return "  " + Bundle.ProjectStudioTopComponent_aimLearningSpace();
            default:
                String manifest = kind.manifest();
                return "  (" + (manifest.isEmpty()
                        ? kind.name().toLowerCase(java.util.Locale.ROOT) : manifest) + ")";
        }
    }

    @Override
    public void componentOpened() {
        rack.addListener(rackListener);
        syncToRack();
    }

    /**
     * Activation focuses the FILE TREE, not the window frame: ⇧⌘E (3.1.0,
     * VS Code's "focus the Explorer") opens this studio through its open
     * action, which activates it, and the platform then asks the component
     * for focus — the NetBeans explorer windows answer the same way.
     */
    @Override
    public boolean requestFocusInWindow() {
        super.requestFocusInWindow();
        return focusTarget().requestFocusInWindow();
    }

    @Override
    public void requestFocus() {
        super.requestFocus();
        focusTarget().requestFocus();
    }

    /** The component a focus request on this studio ends at. */
    java.awt.Component focusTarget() {
        return treePanel.focusTarget();
    }

    @Override
    protected void componentActivated() {
        treePanel.activateExplorerActions(true);
    }

    @Override
    protected void componentDeactivated() {
        treePanel.activateExplorerActions(false);
    }

    @Override
    protected void componentShowing() {
        aimNodeShowing = true;
        // equality-guarded: re-shows of an unchanged selection cost one
        // compare. A selection that moved while hidden catches up here.
        selectionChanged(treePanel.selectedFile());
    }

    /**
     * EDT (tree selection events and componentShowing both are): publishes
     * the selected file, falling back to the aim directory when nothing is
     * selected — the selection refines the v1.45.0 aim node, it never
     * empties it out. Hidden tabs publish nothing (the v1.38.0 boot law);
     * componentShowing replays the current selection on first show.
     */
    void selectionChanged(File selected) {
        if (!aimNodeShowing) {
            return;
        }
        aimPublisher.publish(selected != null ? selected : rack.getProjectDir());
    }

    @Override
    protected void componentHidden() {
        aimNodeShowing = false;
    }

    @Override
    public void componentClosed() {
        rack.removeListener(rackListener);
        treePanel.dispose();
        aimNodeShowing = false;
        aimPublisher.reset(); // reopen re-resolves even for the same aim
        setActivatedNodes(new org.openide.nodes.Node[0]); // don't pin the DataObject
    }

    void writeProperties(java.util.Properties p) {
        p.setProperty("version", "1.0");
    }

    void readProperties(java.util.Properties p) {
    }

    /**
     * Opens a new terminal, in the project directory when the platform
     * lets us say where - the same code as the ⌃` chord
     * ({@link ProjectTerminal}), so the two can never disagree.
     */
    private void openTerminal() {
        ProjectTerminal.openNew(this);
    }
}
