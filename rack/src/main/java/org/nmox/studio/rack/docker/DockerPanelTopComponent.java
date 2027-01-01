package org.nmox.studio.rack.docker;

import org.nmox.studio.core.util.PlainText;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.io.File;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTabbedPane;
import javax.swing.JTable;
import javax.swing.JTextArea;
import javax.swing.JTextField;
import javax.swing.SwingUtilities;
import javax.swing.table.DefaultTableCellRenderer;
import javax.swing.table.DefaultTableModel;
import org.nmox.studio.core.docker.DockerClient.ContainerInfo;
import org.nmox.studio.core.docker.DockerClient.DfRow;
import org.nmox.studio.core.docker.DockerClient.ImageInfo;
import org.nmox.studio.core.docker.DockerClient.NetworkInfo;
import org.nmox.studio.core.docker.DockerClient.Result;
import org.nmox.studio.core.docker.DockerClient.StatRow;
import org.nmox.studio.core.docker.DockerClient.VolumeInfo;
import org.openide.DialogDescriptor;
import org.openide.DialogDisplayer;
import org.openide.NotifyDescriptor;
import org.openide.windows.TopComponent;

/**
 * The Docker Panel: the control room HARBOR's PANEL button opens.
 * More power than the CLI hands you raw: the disk ledger knows what
 * every category would reclaim and frees it in one click, containers
 * carry live CPU/MEM with their ports clickable into the browser,
 * bulk operations work across selections, and the Dockerize tab
 * writes a production multi-stage Dockerfile from what the rack
 * already knows about your project.
 */
@TopComponent.Description(
        preferredID = "DockerPanelTopComponent",
        // ALWAYS, like every other suite tab: with PERSISTENCE_NEVER the
        // window system forgot the user's close, so openAtStartup forced
        // this tab back open on every launch — the only tab that ignored
        // being closed. Only open/closed state and position persist; the
        // content is rebuilt from the live Docker daemon on show anyway.
        persistenceType = TopComponent.PERSISTENCE_ALWAYS
)
        // v2.118.0, David's call after the coherence pass measured the
        // first launch: a project with no Dockerfile opened the Docker Panel.
        // The window is one ⌥⌘ chord, one Welcome link and one Window-menu
        // row away — discovery keeps three surfaces, and the tab strip stops
        // being one of them. Only a userdir with no saved layout is affected;
        // an existing install keeps the layout it has (ledger 96a).
@TopComponent.Registration(mode = "editor", openAtStartup = false, position = 400)
@org.openide.awt.ActionID(category = "Window",
        id = "org.nmox.studio.rack.docker.DockerPanelTopComponent")
@org.openide.awt.ActionReferences({
    @org.openide.awt.ActionReference(path = "Menu/Window", position = 255),
    @org.openide.awt.ActionReference(path = "Shortcuts", name = "D-8")
})
@TopComponent.OpenActionRegistration(
        displayName = "#CTL_DockerPanelAction",
        preferredID = "DockerPanelTopComponent"
)
@org.openide.util.NbBundle.Messages({
    "CTL_DockerPanelAction=Docker Panel",
    "DockerPanelTopComponent_engineChecking=ENGINE: checking…",
    "DockerPanelTopComponent_autoRefresh=Auto-refresh 15s",
    "DockerPanelTopComponent_colName=NAME",
    "DockerPanelTopComponent_colImage=IMAGE",
    "DockerPanelTopComponent_colStatus=STATUS",
    "DockerPanelTopComponent_colPorts=PORTS",
    "DockerPanelTopComponent_colCpu=CPU",
    "DockerPanelTopComponent_colMem=MEM",
    "DockerPanelTopComponent_colReference=REFERENCE",
    "DockerPanelTopComponent_colId=ID",
    "DockerPanelTopComponent_colSize=SIZE",
    "DockerPanelTopComponent_colCreated=CREATED",
    "DockerPanelTopComponent_colDriver=DRIVER",
    "DockerPanelTopComponent_colScope=SCOPE",
    "DockerPanelTopComponent_containersTable=Containers",
    "DockerPanelTopComponent_imagesTable=Images",
    "DockerPanelTopComponent_volumesTable=Volumes",
    "DockerPanelTopComponent_networksTable=Networks",
    "DockerPanelTopComponent_dockerfilePreview=Dockerfile preview",
    "DockerPanelTopComponent_ignorePreview=.dockerignore preview",
    "DockerPanelTopComponent_composePreview=compose file preview",
    "DockerPanelTopComponent_windowName=Docker Panel",
    "DockerPanelTopComponent_windowTooltip=Containers, images, volumes, networks, and one-click dockerize",
    "DockerPanelTopComponent_tabEngine=Engine",
    "DockerPanelTopComponent_tabContainers=Containers",
    "DockerPanelTopComponent_tabImages=Images",
    "DockerPanelTopComponent_tabVolumes=Volumes",
    "DockerPanelTopComponent_tabNetworks=Networks",
    "DockerPanelTopComponent_tabDockerize=Dockerize",
    "DockerPanelTopComponent_refreshAll=Refresh All",
    "DockerPanelTopComponent_verbRunning={0}…",
    "DockerPanelTopComponent_verbFailed=Could not {0}: {1}",
    "DockerPanelTopComponent_dockerExited=docker exited {0}",
    "DockerPanelTopComponent_engineDown=ENGINE: DOWN — start Docker Desktop / colima, then Refresh",
    "DockerPanelTopComponent_engineUp=ENGINE: UP · v{0}",
    "DockerPanelTopComponent_refreshedAt=refreshed {0}",
    "DockerPanelTopComponent_colCategory=CATEGORY",
    "DockerPanelTopComponent_colCount=COUNT",
    "DockerPanelTopComponent_colActive=ACTIVE",
    "DockerPanelTopComponent_colReclaimable=RECLAIMABLE",
    "DockerPanelTopComponent_reclaim=RECLAIM",
    "DockerPanelTopComponent_confirmPruneVolumes=Remove ALL unused volumes? Their data is gone for good.",
    "DockerPanelTopComponent_verbPrune=prune {0}",
    "DockerPanelTopComponent_deepClean=DEEP CLEAN — remove ALL unused images (not just dangling)",
    "DockerPanelTopComponent_confirmDeepClean=Remove every image not used by a container? Re-pulls may be slow.",
    "DockerPanelTopComponent_verbDeepImagePrune=deep image prune",
    "DockerPanelTopComponent_confirmTitle=Docker Panel",
    "DockerPanelTopComponent_start=Start",
    "DockerPanelTopComponent_stop=Stop",
    "DockerPanelTopComponent_restart=Restart",
    "DockerPanelTopComponent_remove=Remove",
    "DockerPanelTopComponent_logs=Logs",
    "DockerPanelTopComponent_inspect=Inspect",
    "DockerPanelTopComponent_openInBrowser=Open in Browser",
    "DockerPanelTopComponent_verbStart=start {0}",
    "DockerPanelTopComponent_verbStop=stop {0}",
    "DockerPanelTopComponent_verbRestart=restart {0}",
    "DockerPanelTopComponent_verbRemove=remove {0}",
    "DockerPanelTopComponent_confirmRemoveContainers=Force-remove selected container(s)?",
    "DockerPanelTopComponent_inspectTitle=inspect {0}",
    "DockerPanelTopComponent_logsTitle=logs {0}  (last 500 lines)",
    "DockerPanelTopComponent_browserRefused=could not open a browser for {0} (port {1})",
    "DockerPanelTopComponent_noHostPorts={0} publishes no host ports",
    "DockerPanelTopComponent_noRecognizablePort=no recognizable host port in \"{0}\" for {1}",
    "DockerPanelTopComponent_pullFieldName=Image reference to pull",
    "DockerPanelTopComponent_pullFieldTooltip=image reference, e.g. nginx:alpine",
    "DockerPanelTopComponent_pull=Pull",
    "DockerPanelTopComponent_verbPull=pull {0}",
    "DockerPanelTopComponent_runEllipsis=Run…",
    "DockerPanelTopComponent_tagEllipsis=Tag…",
    "DockerPanelTopComponent_newTagPrompt=New tag for {0}:",
    "DockerPanelTopComponent_tagImageTitle=Tag Image",
    "DockerPanelTopComponent_verbTag=tag",
    "DockerPanelTopComponent_layers=Layers",
    "DockerPanelTopComponent_layersTitle=layers {0}",
    "DockerPanelTopComponent_confirmRemoveImages=Remove selected image(s)?",
    "DockerPanelTopComponent_verbRmi=rmi {0}",
    "DockerPanelTopComponent_removeAllDangling=Remove all dangling",
    "DockerPanelTopComponent_verbPruneDangling=prune dangling images",
    "DockerPanelTopComponent_containerNameField=Container name (blank = auto)",
    "DockerPanelTopComponent_portsField=Ports host:container (space-separated)",
    "DockerPanelTopComponent_envField=Env KEY=VAL (space-separated)",
    "DockerPanelTopComponent_containerNameLabel=Name (blank = auto):",
    "DockerPanelTopComponent_portsLabel=Ports host:container (space-separated):",
    "DockerPanelTopComponent_envLabel=Env KEY=VAL (space-separated):",
    "DockerPanelTopComponent_runTitle=Run {0}",
    "DockerPanelTopComponent_runFailed=Could not run {0}: {1}",
    "DockerPanelTopComponent_danglingRef=<dangling>",
    "DockerPanelTopComponent_danglingFlag=DANGLING",
    "DockerPanelTopComponent_confirmRemoveVolumes=Remove selected volume(s)? Their data is gone for good.",
    "DockerPanelTopComponent_verbRemoveVolume=remove volume",
    "DockerPanelTopComponent_pruneUnused=Prune unused",
    "DockerPanelTopComponent_verbPruneVolumes=prune volumes",
    "DockerPanelTopComponent_verbRemoveNetwork=remove network",
    "DockerPanelTopComponent_verbPruneNetworks=prune networks",
    "DockerPanelTopComponent_recipeTooltip=Detected toolchain, or a recipe from ~/.nmox/dockerize.d",
    "DockerPanelTopComponent_regenerate=Regenerate",
    "DockerPanelTopComponent_writeFiles=Write files into project",
    "DockerPanelTopComponent_buildImage=Build image",
    "DockerPanelTopComponent_runContainer=Run container",
    "DockerPanelTopComponent_sourceRecipe=recipe: {0} · yours",
    "DockerPanelTopComponent_sourceDetected=detected toolchain: {0}",
    "DockerPanelTopComponent_sourceStaticSuffix= (static bundle → nginx)",
    "DockerPanelTopComponent_dockerizeInfo=Project: {0}   ·   {1}   ·   image: {2}   ·   port: {3}",
    "DockerPanelTopComponent_recipeSkipped=Recipe {0} skipped: {1}",
    "DockerPanelTopComponent_detectedItem=Detected ({0})",
    "DockerPanelTopComponent_confirmOverwrite=Overwrite existing {0}?",
    "DockerPanelTopComponent_wroteFiles=wrote {0} into {1}",
    "DockerPanelTopComponent_noContainer=No container was started — another project was opened",
    "DockerPanelTopComponent_otherProject=Nothing was written — another project was opened; look at its preview first",
    "DockerPanelTopComponent_writeFailed=Could not write the Docker files: {0}",
    "DockerPanelTopComponent_madeMeanwhile={0} was made in the meantime and was left alone",
    "DockerPanelTopComponent_noRights={0} (no permission to write there)",
    "DockerPanelTopComponent_dockerOk=docker {0} OK",
    "DockerPanelTopComponent_dockerFailed=docker {0} failed [{1}]"
})
public final class DockerPanelTopComponent extends TopComponent {

    static final Color BG = new Color(25, 26, 29);
    static final Color TEXT = new Color(206, 208, 212);
    private static final Color DIM = new Color(140, 142, 148);
    private static final Color UP = new Color(80, 235, 100);
    private static final Color DOWN = new Color(255, 90, 80);
    private static final Color ACCENT = new Color(36, 150, 237);
    private static final Font MONO = new Font(Font.MONOSPACED, Font.PLAIN, 12);

    /** Fallback only — used when the window system cannot supply the panel. */
    private static DockerPanelTopComponent fallbackInstance;

    private final org.nmox.studio.core.docker.DockerClient client = org.nmox.studio.core.docker.DockerClient.getDefault();
    private final JLabel engineLabel = new JLabel(Bundle.DockerPanelTopComponent_engineChecking());
    private final JLabel statusLabel = new JLabel(" ");
    private final javax.swing.Timer autoTimer = new javax.swing.Timer(15_000, e -> refreshAll());
    private final JCheckBox autoBox = new JCheckBox(Bundle.DockerPanelTopComponent_autoRefresh(), false);

    private final JPanel enginePanel = new JPanel(new GridBagLayout());
    private final DefaultTableModel containersModel = model("", Bundle.DockerPanelTopComponent_colName(), Bundle.DockerPanelTopComponent_colImage(), Bundle.DockerPanelTopComponent_colStatus(), Bundle.DockerPanelTopComponent_colPorts(), Bundle.DockerPanelTopComponent_colCpu(), Bundle.DockerPanelTopComponent_colMem());
    private final JTable containersTable = table(containersModel, Bundle.DockerPanelTopComponent_containersTable());
    private final JTabbedPane tabs = new JTabbedPane();
    private final DefaultTableModel imagesModel = model(Bundle.DockerPanelTopComponent_colReference(), Bundle.DockerPanelTopComponent_colId(), Bundle.DockerPanelTopComponent_colSize(), Bundle.DockerPanelTopComponent_colCreated(), "");
    private final JTable imagesTable = table(imagesModel, Bundle.DockerPanelTopComponent_imagesTable());
    private final DefaultTableModel volumesModel = model(Bundle.DockerPanelTopComponent_colName(), Bundle.DockerPanelTopComponent_colDriver());
    private final JTable volumesTable = table(volumesModel, Bundle.DockerPanelTopComponent_volumesTable());
    private final DefaultTableModel networksModel = model(Bundle.DockerPanelTopComponent_colName(), Bundle.DockerPanelTopComponent_colDriver(), Bundle.DockerPanelTopComponent_colScope(), Bundle.DockerPanelTopComponent_colId());
    private final JTable networksTable = table(networksModel, Bundle.DockerPanelTopComponent_networksTable());

    private List<ContainerInfo> containers = List.of();
    private List<ImageInfo> images = List.of();
    private List<VolumeInfo> volumes = List.of();
    private List<NetworkInfo> networks = List.of();

    public DockerPanelTopComponent() {
        setName(Bundle.DockerPanelTopComponent_windowName());
        setToolTipText(Bundle.DockerPanelTopComponent_windowTooltip());
        setLayout(new BorderLayout());
        setBackground(BG);

        add(buildHeader(), BorderLayout.NORTH);

        tabs.setBackground(BG);
        tabs.addTab(Bundle.DockerPanelTopComponent_tabEngine(), wrap(enginePanel));
        tabs.addTab(Bundle.DockerPanelTopComponent_tabContainers(), buildContainersTab());
        tabs.addTab(Bundle.DockerPanelTopComponent_tabImages(), buildImagesTab());
        tabs.addTab(Bundle.DockerPanelTopComponent_tabVolumes(), buildVolumesTab());
        tabs.addTab(Bundle.DockerPanelTopComponent_tabNetworks(), buildNetworksTab());
        tabs.addTab(Bundle.DockerPanelTopComponent_tabDockerize(), dockerize.build());
        add(tabs, BorderLayout.CENTER);

        statusLabel.setForeground(DIM);
        statusLabel.setBorder(BorderFactory.createEmptyBorder(3, 10, 3, 10));
        add(statusLabel, BorderLayout.SOUTH);
    }

    /**
     * HARBOR's PANEL button lands here. Routed through the window system so
     * this and the Window-menu registration yield the SAME instance — two
     * paths must never materialize two panels (and two refresh timers).
     */
    public static void openPanel() {
        SwingUtilities.invokeLater(() -> {
            DockerPanelTopComponent panel = null;
            try {
                if (org.openide.windows.WindowManager.getDefault()
                        .findTopComponent("DockerPanelTopComponent")
                        instanceof DockerPanelTopComponent registered) {
                    panel = registered;
                }
            } catch (RuntimeException ex) {
                // window system unavailable (tests, stripped platform)
            }
            if (panel == null) {
                if (fallbackInstance == null) {
                    fallbackInstance = new DockerPanelTopComponent();
                }
                panel = fallbackInstance;
            }
            panel.open();
            panel.requestActive();
            panel.refreshAll();
        });
    }

    @Override
    public void componentOpened() {
        // the checkbox survives a close; a re-open must make it honest again —
        // "Auto-refresh 15s" checked with a stopped timer is a silent lie
        if (autoBox.isSelected()) {
            autoTimer.start();
        }
    }

    @Override
    public void componentClosed() {
        autoTimer.stop();
        aimFollower.closed();
    }

    // ---- header ----

    private JPanel buildHeader() {
        JPanel header = new JPanel(new FlowLayout(FlowLayout.LEADING, 10, 6));
        header.setBackground(BG);
        engineLabel.setForeground(TEXT);
        engineLabel.setFont(engineLabel.getFont().deriveFont(Font.BOLD));
        header.add(engineLabel);
        JButton refresh = new JButton(Bundle.DockerPanelTopComponent_refreshAll());
        refresh.addActionListener(e -> refreshAll());
        header.add(refresh);
        autoBox.setBackground(BG);
        autoBox.setForeground(DIM);
        autoBox.addActionListener(e -> {
            if (autoBox.isSelected()) {
                autoTimer.start();
            } else {
                autoTimer.stop();
            }
        });
        header.add(autoBox);
        return header;
    }

    // ---- shared widgets ----

    private static DefaultTableModel model(String... cols) {
        return new DefaultTableModel(cols, 0) {
            @Override
            public boolean isCellEditable(int r, int c) {
                return false;
            }
        };
    }

    private static JTable table(DefaultTableModel m, String accessibleName) {
        JTable t = new JTable(m);
        t.getAccessibleContext().setAccessibleName(accessibleName);
        t.setBackground(BG);
        t.setForeground(TEXT);
        t.setGridColor(new Color(45, 46, 50));
        t.setRowHeight(24);
        t.setFont(MONO);
        t.getTableHeader().setBackground(new Color(35, 36, 40));
        t.getTableHeader().setForeground(DIM);
        t.setSelectionBackground(new Color(40, 70, 110));
        t.setSelectionForeground(Color.WHITE);
        // container names/images/status come from `docker` — keep markup literal
        t.setDefaultRenderer(Object.class, org.nmox.studio.core.util.PlainTables.plain(
                new DefaultTableCellRenderer() {
            @Override
            public Component getTableCellRendererComponent(JTable tb, Object v,
                    boolean sel, boolean foc, int row, int col) {
                Component c = super.getTableCellRendererComponent(tb, v, sel, foc, row, col);
                String s = String.valueOf(v);
                if (!sel) {
                    c.setForeground("●".equals(s) ? UP : "○".equals(s) ? DIM
                            : "◐".equals(s) ? new Color(255, 190, 60)
                            : Bundle.DockerPanelTopComponent_danglingFlag().equals(s) ? new Color(255, 190, 60) : TEXT);
                }
                return c;
            }
        }));
        return t;
    }

    static JTextArea preview(String accessibleName) {
        JTextArea a = org.nmox.studio.core.util.TextDirection.keepLeftToRight(new JTextArea());
        a.getAccessibleContext().setAccessibleName(accessibleName);
        a.setEditable(false);
        a.setFont(MONO);
        a.setBackground(new Color(18, 19, 21));
        a.setForeground(new Color(96, 235, 120));
        return a;
    }

    static JScrollPane wrap(Component c) {
        JScrollPane sp = new JScrollPane(c);
        sp.setBorder(BorderFactory.createEmptyBorder());
        sp.getViewport().setBackground(BG);
        return sp;
    }

    JButton btn(String label, Runnable action) {
        JButton b = new JButton(PlainText.plain(label));
        b.addActionListener(e -> action.run());
        return b;
    }

    void status(String s) {
        SwingUtilities.invokeLater(() -> statusLabel.setText(PlainText.plain(s)));
    }

    /** Test seam: what the status line says. */
    String statusText() {
        return statusLabel.getText();
    }

    /** Runs a verb, surfaces failure, refreshes the panel after. */
    private void verbThenRefresh(java.util.concurrent.CompletableFuture<Result> f, String what) {
        status(Bundle.DockerPanelTopComponent_verbRunning(what));
        f.whenComplete((r, ex) -> SwingUtilities.invokeLater(() -> {
            if (r != null && !r.ok()) {
                error(Bundle.DockerPanelTopComponent_verbFailed(what,
                        r.stderr().isBlank() ? Bundle.DockerPanelTopComponent_dockerExited(String.valueOf(r.exit())) : r.stderr().strip()));
            }
            refreshAll();
        }));
    }

    // ---- the docs forge (v2.164.0) ----

    /** The docs forge's picture: the Containers tab, freshly read. */
    void docsShowContainers() {
        tabs.setSelectedIndex(1);
        refreshAll();
    }

    /** How many containers the table lists — the forge waits for its demo one. */
    int docsContainerRows() {
        return containersModel.getRowCount();
    }

    // ---- refresh ----

    private void refreshAll() {
        client.engineVersion().thenAccept(v -> SwingUtilities.invokeLater(() -> {
            if (v == null) {
                engineLabel.setText(Bundle.DockerPanelTopComponent_engineDown());
                engineLabel.setForeground(DOWN);
            } else {
                engineLabel.setText(Bundle.DockerPanelTopComponent_engineUp(v));
                engineLabel.setForeground(UP);
            }
        }));
        refreshEngineTab();
        refreshContainers();
        refreshImages();
        refreshVolumesNetworks();
        status(Bundle.DockerPanelTopComponent_refreshedAt(java.time.LocalTime.now().withNano(0)));
    }

    private void refreshEngineTab() {
        client.systemDf().thenAccept(rows -> SwingUtilities.invokeLater(() -> {
            enginePanel.removeAll();
            enginePanel.setBackground(BG);
            GridBagConstraints g = new GridBagConstraints();
            g.insets = new java.awt.Insets(6, 12, 6, 12);
            g.anchor = GridBagConstraints.LINE_START;
            g.gridy = 0;
            for (String h : new String[]{Bundle.DockerPanelTopComponent_colCategory(), Bundle.DockerPanelTopComponent_colCount(), Bundle.DockerPanelTopComponent_colActive(), Bundle.DockerPanelTopComponent_colSize(), Bundle.DockerPanelTopComponent_colReclaimable(), ""}) {
                g.gridx = enginePanel.getComponentCount() % 6;
                JLabel l = new JLabel(PlainText.plain(h));
                l.setForeground(DIM);
                enginePanel.add(l, g);
            }
            for (DfRow row : rows) {
                g.gridy++;
                g.gridx = 0;
                enginePanel.add(label(row.type(), TEXT, Font.BOLD), g);
                g.gridx = 1;
                enginePanel.add(label(row.totalCount(), TEXT, Font.PLAIN), g);
                g.gridx = 2;
                enginePanel.add(label(row.active(), TEXT, Font.PLAIN), g);
                g.gridx = 3;
                enginePanel.add(label(row.size(), TEXT, Font.PLAIN), g);
                g.gridx = 4;
                enginePanel.add(label(row.reclaimable(), ACCENT, Font.BOLD), g);
                g.gridx = 5;
                String kind = pruneKind(row.type());
                if (kind != null) {
                    boolean volumes = "volume".equals(kind);
                    enginePanel.add(btn(Bundle.DockerPanelTopComponent_reclaim(), () -> {
                        if (!volumes || confirm(Bundle.DockerPanelTopComponent_confirmPruneVolumes())) {
                            verbThenRefresh(client.prune(kind, false), Bundle.DockerPanelTopComponent_verbPrune(kind));
                        }
                    }), g);
                }
            }
            g.gridy++;
            g.gridx = 0;
            g.gridwidth = 6;
            enginePanel.add(btn(Bundle.DockerPanelTopComponent_deepClean(), () -> {
                if (confirm(Bundle.DockerPanelTopComponent_confirmDeepClean())) {
                    verbThenRefresh(client.prune("image", true), Bundle.DockerPanelTopComponent_verbDeepImagePrune());
                }
            }), g);
            enginePanel.revalidate();
            enginePanel.repaint();
        }));
    }

    private static String pruneKind(String dfType) {
        String t = dfType.toLowerCase(java.util.Locale.ROOT);
        if (t.startsWith("image")) {
            return "image";
        }
        if (t.startsWith("container")) {
            return "container";
        }
        if (t.contains("volume")) {
            return "volume";
        }
        if (t.contains("build")) {
            return "builder";
        }
        return null;
    }

    private static JLabel label(String s, Color c, int style) {
        JLabel l = new JLabel(PlainText.plain(s == null ? "" : s));
        l.setForeground(c);
        l.setFont(l.getFont().deriveFont(style));
        return l;
    }

    /** Asked before something is deleted or replaced, so No is the default button; a {@code Confirmation}'s is Yes. */
    boolean confirm(String message) {
        NotifyDescriptor d = new NotifyDescriptor(org.nmox.studio.core.util.PlainDialogs.plain(message, "Message"), Bundle.DockerPanelTopComponent_confirmTitle(),
                NotifyDescriptor.YES_NO_OPTION, NotifyDescriptor.WARNING_MESSAGE,
                new Object[]{NotifyDescriptor.YES_OPTION, NotifyDescriptor.NO_OPTION}, NotifyDescriptor.NO_OPTION);
        return DialogDisplayer.getDefault().notify(d) == NotifyDescriptor.YES_OPTION;
    }

    void error(String message) {
        DialogDisplayer.getDefault().notify(new NotifyDescriptor.Message(
                org.nmox.studio.core.util.PlainDialogs.plain(message, "Message"), NotifyDescriptor.ERROR_MESSAGE));
    }

    // ---- containers ----

    private Component buildContainersTab() {
        JPanel p = new JPanel(new BorderLayout());
        p.setBackground(BG);
        p.add(wrap(containersTable), BorderLayout.CENTER);
        JPanel actions = new JPanel(new FlowLayout(FlowLayout.LEADING, 6, 4));
        actions.setBackground(BG);
        actions.add(btn(Bundle.DockerPanelTopComponent_start(), () -> eachSelectedContainer(c -> verbThenRefresh(client.lifecycle("start", c.id()), Bundle.DockerPanelTopComponent_verbStart(c.name())))));
        actions.add(btn(Bundle.DockerPanelTopComponent_stop(), () -> eachSelectedContainer(c -> verbThenRefresh(client.lifecycle("stop", c.id()), Bundle.DockerPanelTopComponent_verbStop(c.name())))));
        actions.add(btn(Bundle.DockerPanelTopComponent_restart(), () -> eachSelectedContainer(c -> verbThenRefresh(client.lifecycle("restart", c.id()), Bundle.DockerPanelTopComponent_verbRestart(c.name())))));
        actions.add(btn(Bundle.DockerPanelTopComponent_remove(), () -> {
            List<ContainerInfo> chosen = chosen(containersTable, containers);
            if (confirm(Bundle.DockerPanelTopComponent_confirmRemoveContainers())) {
                chosen.forEach(c -> verbThenRefresh(client.lifecycle("rm", c.id()), Bundle.DockerPanelTopComponent_verbRemove(c.name())));
            }
        }));
        actions.add(btn(Bundle.DockerPanelTopComponent_logs(), () -> eachSelectedContainer(this::showLogs)));
        actions.add(btn(Bundle.DockerPanelTopComponent_inspect(), () -> eachSelectedContainer(c ->
                client.inspect(c.id()).thenAccept(json -> textDialog(Bundle.DockerPanelTopComponent_inspectTitle(c.name()), json)))));
        actions.add(btn(Bundle.DockerPanelTopComponent_openInBrowser(), () -> eachSelectedContainer(this::openPorts)));
        p.add(actions, BorderLayout.SOUTH);
        return p;
    }

    /**
     * What is selected now. Taken before a question: the refresh that comes
     * every fifteen seconds empties the table, and the selection with it, so
     * a Yes removed nothing and said nothing (3.24.13).
     */
    private static <T> List<T> chosen(JTable table, List<T> rows) {
        List<T> out = new java.util.ArrayList<>();
        for (int row : table.getSelectedRows()) {
            if (row >= 0 && row < rows.size()) {
                out.add(rows.get(row));
            }
        }
        return out;
    }

    private void eachSelectedContainer(Consumer<ContainerInfo> action) {
        chosen(containersTable, containers).forEach(action);
    }

    private void showLogs(ContainerInfo c) {
        client.logs(c.id(), 500).thenAccept(text ->
                textDialog(Bundle.DockerPanelTopComponent_logsTitle(c.name()), text));
    }

    private void openPorts(ContainerInfo c) {
        // a published port opens in the product's own Browser, the system
        // browser as the fallback (v2.70.0, the ⇄ chip's opener)
        for (Integer port : c.hostPorts()) {
            if (org.nmox.studio.rack.service.ServingLinks.open("http://localhost:" + port)) {
                return;
            }
        }
        // three different truths, told apart: no ports at all, ports we could
        // not recognize a host mapping in, and ports the browser refused
        if (!c.hostPorts().isEmpty()) {
            status(Bundle.DockerPanelTopComponent_browserRefused(c.name(), String.valueOf(c.hostPorts().get(0))));
        } else if (c.ports() == null || c.ports().isBlank()) {
            status(Bundle.DockerPanelTopComponent_noHostPorts(c.name()));
        } else {
            status(Bundle.DockerPanelTopComponent_noRecognizablePort(c.ports(), c.name()));
        }
    }

    private void textDialog(String title, String text) {
        SwingUtilities.invokeLater(() -> {
            JTextArea area = preview(title);
            area.setText(text);
            area.setCaretPosition(0);
            JScrollPane sp = new JScrollPane(area);
            sp.setPreferredSize(new java.awt.Dimension(820, 520));
            DialogDisplayer.getDefault().notify(new DialogDescriptor(sp, title));
        });
    }

    private void refreshContainers() {
        client.containers().thenCombine(client.statsSnapshot(), (cs, stats) -> {
            Map<String, StatRow> byId = new HashMap<>();
            for (StatRow s : stats) {
                byId.put(s.id(), s);
            }
            return Map.entry(cs, byId);
        }).thenAccept(e -> SwingUtilities.invokeLater(() -> {
            containers = e.getKey();
            containersModel.setRowCount(0);
            for (ContainerInfo c : containers) {
                StatRow s = e.getValue().get(c.id().substring(0, Math.min(12, c.id().length())));
                containersModel.addRow(new Object[]{
                    c.running() ? "●" : c.state().contains("paus") ? "◐" : "○",
                    c.name(), c.image(), c.status(), c.ports(),
                    s == null ? "" : s.cpu(), s == null ? "" : s.mem()});
            }
        }));
    }

    // ---- images ----

    private Component buildImagesTab() {
        JPanel p = new JPanel(new BorderLayout());
        p.setBackground(BG);
        p.add(wrap(imagesTable), BorderLayout.CENTER);
        JPanel actions = new JPanel(new FlowLayout(FlowLayout.LEADING, 6, 4));
        actions.setBackground(BG);
        JTextField pullField = org.nmox.studio.core.util.TextDirection.keepLeftToRight(new JTextField(22));
        pullField.getAccessibleContext().setAccessibleName(Bundle.DockerPanelTopComponent_pullFieldName());
        pullField.setToolTipText(Bundle.DockerPanelTopComponent_pullFieldTooltip());
        actions.add(pullField);
        actions.add(btn(Bundle.DockerPanelTopComponent_pull(), () -> {
            String ref = pullField.getText().trim();
            if (!ref.isEmpty()) {
                verbThenRefresh(client.pull(ref), Bundle.DockerPanelTopComponent_verbPull(ref));
            }
        }));
        actions.add(btn(Bundle.DockerPanelTopComponent_runEllipsis(), () -> eachSelectedImage(this::quickRun)));
        actions.add(btn(Bundle.DockerPanelTopComponent_tagEllipsis(), () -> eachSelectedImage(img -> {
            NotifyDescriptor.InputLine line =
                    new NotifyDescriptor.InputLine(Bundle.DockerPanelTopComponent_newTagPrompt(img.ref()), Bundle.DockerPanelTopComponent_tagImageTitle());
            line.setInputText(img.ref());
            if (DialogDisplayer.getDefault().notify(line) == NotifyDescriptor.OK_OPTION
                    && !line.getInputText().isBlank()) {
                verbThenRefresh(client.tag(img.ref(), line.getInputText().trim()), Bundle.DockerPanelTopComponent_verbTag());
            }
        })));
        actions.add(btn(Bundle.DockerPanelTopComponent_layers(), () -> eachSelectedImage(img ->
                client.history(img.ref()).thenAccept(h -> textDialog(Bundle.DockerPanelTopComponent_layersTitle(img.ref()), h)))));
        actions.add(btn(Bundle.DockerPanelTopComponent_remove(), () -> {
            List<ImageInfo> chosen = chosen(imagesTable, images);
            if (confirm(Bundle.DockerPanelTopComponent_confirmRemoveImages())) {
                chosen.forEach(img -> verbThenRefresh(client.removeImage(img.ref(), true), Bundle.DockerPanelTopComponent_verbRmi(img.ref())));
            }
        }));
        actions.add(btn(Bundle.DockerPanelTopComponent_removeAllDangling(), () ->
                verbThenRefresh(client.prune("image", false), Bundle.DockerPanelTopComponent_verbPruneDangling())));
        p.add(actions, BorderLayout.SOUTH);
        return p;
    }

    private void eachSelectedImage(Consumer<ImageInfo> action) {
        chosen(imagesTable, images).forEach(action);
    }

    /** A run dialog with the three things you always need: name, ports, env. */
    private void quickRun(ImageInfo img) {
        JTextField name = org.nmox.studio.core.util.TextDirection.keepLeftToRight(new JTextField(16));
        name.getAccessibleContext().setAccessibleName(Bundle.DockerPanelTopComponent_containerNameField());
        JTextField ports = org.nmox.studio.core.util.TextDirection.keepLeftToRight(new JTextField("8080:80", 16));
        ports.getAccessibleContext().setAccessibleName(Bundle.DockerPanelTopComponent_portsField());
        JTextField env = org.nmox.studio.core.util.TextDirection.keepLeftToRight(new JTextField(16));
        env.getAccessibleContext().setAccessibleName(Bundle.DockerPanelTopComponent_envField());
        JPanel form = new JPanel(new GridBagLayout());
        GridBagConstraints g = new GridBagConstraints();
        g.insets = new java.awt.Insets(4, 4, 4, 4);
        g.anchor = GridBagConstraints.LINE_START;
        g.gridy = 0;
        g.gridx = 0;
        form.add(new JLabel(Bundle.DockerPanelTopComponent_containerNameLabel()), g);
        g.gridx = 1;
        form.add(name, g);
        g.gridy = 1;
        g.gridx = 0;
        form.add(new JLabel(Bundle.DockerPanelTopComponent_portsLabel()), g);
        g.gridx = 1;
        form.add(ports, g);
        g.gridy = 2;
        g.gridx = 0;
        form.add(new JLabel(Bundle.DockerPanelTopComponent_envLabel()), g);
        g.gridx = 1;
        form.add(env, g);
        DialogDescriptor dd = new DialogDescriptor(form, Bundle.DockerPanelTopComponent_runTitle(img.ref()));
        if (DialogDisplayer.getDefault().notify(dd) != DialogDescriptor.OK_OPTION) {
            return;
        }
        List<String> args = new ArrayList<>(List.of("run", "-d"));
        if (!name.getText().isBlank()) {
            args.addAll(List.of("--name", name.getText().trim()));
        }
        for (String pm : ports.getText().trim().split("\\s+")) {
            if (pm.contains(":")) {
                args.addAll(List.of("-p", pm));
            }
        }
        for (String ev : env.getText().trim().split("\\s+")) {
            if (ev.contains("=")) {
                args.addAll(List.of("-e", ev));
            }
        }
        args.add(img.ref());
        status("docker " + String.join(" ", args));
        java.util.concurrent.CompletableFuture
                .supplyAsync(() -> client.run(120, args.toArray(String[]::new)))
                .thenAccept(r -> {
                    if (!r.ok()) {
                        SwingUtilities.invokeLater(() -> error(
                                Bundle.DockerPanelTopComponent_runFailed(img.ref(), r.stderr().strip())));
                    }
                    refreshAll();
                });
    }

    private void refreshImages() {
        client.images().thenAccept(list -> SwingUtilities.invokeLater(() -> {
            images = list;
            imagesModel.setRowCount(0);
            for (ImageInfo i : images) {
                imagesModel.addRow(new Object[]{
                    i.dangling() ? Bundle.DockerPanelTopComponent_danglingRef() : i.ref(),
                    i.id().length() > 12 ? i.id().substring(0, 12) : i.id(),
                    i.size(), i.created(), i.dangling() ? Bundle.DockerPanelTopComponent_danglingFlag() : ""});
            }
        }));
    }

    // ---- volumes & networks ----

    private Component buildVolumesTab() {
        JPanel p = new JPanel(new BorderLayout());
        p.setBackground(BG);
        p.add(wrap(volumesTable), BorderLayout.CENTER);
        JPanel actions = new JPanel(new FlowLayout(FlowLayout.LEADING, 6, 4));
        actions.setBackground(BG);
        actions.add(btn(Bundle.DockerPanelTopComponent_remove(), () -> {
            var chosen = chosen(volumesTable, volumes);
            if (confirm(Bundle.DockerPanelTopComponent_confirmRemoveVolumes())) {
                chosen.forEach(v -> verbThenRefresh(client.removeVolume(v.name()), Bundle.DockerPanelTopComponent_verbRemoveVolume()));
            }
        }));
        actions.add(btn(Bundle.DockerPanelTopComponent_pruneUnused(), () -> {
            if (confirm(Bundle.DockerPanelTopComponent_confirmPruneVolumes())) {
                verbThenRefresh(client.prune("volume", false), Bundle.DockerPanelTopComponent_verbPruneVolumes());
            }
        }));
        p.add(actions, BorderLayout.SOUTH);
        return p;
    }

    private Component buildNetworksTab() {
        JPanel p = new JPanel(new BorderLayout());
        p.setBackground(BG);
        p.add(wrap(networksTable), BorderLayout.CENTER);
        JPanel actions = new JPanel(new FlowLayout(FlowLayout.LEADING, 6, 4));
        actions.setBackground(BG);
        actions.add(btn(Bundle.DockerPanelTopComponent_remove(), () -> {
            for (int row : networksTable.getSelectedRows()) {
                if (row < networks.size()) {
                    verbThenRefresh(client.removeNetwork(networks.get(row).id()), Bundle.DockerPanelTopComponent_verbRemoveNetwork());
                }
            }
        }));
        actions.add(btn(Bundle.DockerPanelTopComponent_pruneUnused(), () ->
                verbThenRefresh(client.prune("network", false), Bundle.DockerPanelTopComponent_verbPruneNetworks())));
        p.add(actions, BorderLayout.SOUTH);
        return p;
    }

    private void refreshVolumesNetworks() {
        client.volumes().thenAccept(list -> SwingUtilities.invokeLater(() -> {
            volumes = list;
            volumesModel.setRowCount(0);
            for (VolumeInfo v : volumes) {
                volumesModel.addRow(new Object[]{v.name(), v.driver()});
            }
        }));
        client.networks().thenAccept(list -> SwingUtilities.invokeLater(() -> {
            networks = list;
            networksModel.setRowCount(0);
            for (NetworkInfo n : networks) {
                networksModel.addRow(new Object[]{n.name(), n.driver(), n.scope(), n.id()});
            }
        }));
    }

    // ---- dockerize ----

    final DockerizeTab dockerize = new DockerizeTab(this);

    /** v1.235.0: the aim is this window's ambient selection (ledger 29). */
    private final org.nmox.studio.core.util.AimFollower aimFollower =
            new org.nmox.studio.core.util.AimFollower(n ->
                    setActivatedNodes(new org.openide.nodes.Node[]{n}));

    @Override
    protected void componentShowing() {
        aimFollower.showing();
        dockerize.showing();
        // the first SHOW serves the deferred work (the v1.38.0 law, its
        // missing half): a panel reached by its tab or the Welcome's door
        // read "ENGINE: checking…" over an empty pane until Refresh All —
        // refreshAll ran only from the open-action, the verbs and the timer
        // (the v2.85.0 Docker walk). Once: the timer and the button own the rest
        if (!refreshedOnShow) {
            refreshedOnShow = true;
            refreshAll();
        }
    }

    /** First-show refresh done — never at construction (the zero-boot-spawns law: a hidden default-open tab is not showing). */
    private boolean refreshedOnShow;

    @Override
    protected void componentHidden() {
        aimFollower.hidden();
        dockerize.hidden();
    }

    /**
     * Long docker runs stream into the HARBOR output tab like any rack tool.
     *
     * <p>Build Image and Run Container ask Workspace Trust first (3.17.0).
     * The spawn ledger blessed them for a fixed argv, and the argv was never
     * the question: {@code docker build .} is started IN the project folder
     * and builds whatever {@code Dockerfile} is there, the clone's own as
     * readily as the one Dockerize wrote, and Run Container then starts that
     * image with a port published on this machine. The steps run in the
     * builder and the container, not on the host, and that is a boundary
     * the person should choose to rely on, not one chosen for them.
     *
     * <p>The question is about the project folder whatever it is, the home
     * folder included: an image built from everything under home is not a
     * thing to start unasked. Keep Safe says so on the status line, in the
     * rack's own words for it ({@link DockerizeGate}).
     */
    void dockerizeCommand(String... args) {
        final File dir = DockerizeTab.projectDir();
        DockerizeGate.start(dir, org.nmox.studio.rack.service.WorkspaceTrust::askToStartHere, this::status, () -> {
            List<String> cmd = new ArrayList<>();
            cmd.add("docker");
            java.util.Collections.addAll(cmd, args);
            status("docker " + String.join(" ", args));
            // LIVERUNS-EXEMPT: fixed docker verbs against the daemon (v1.224.0
            // blessing); the things that run long are CONTAINERS, and the panel's
            // own Stop stops those — a wedged daemon is the v1.36.0 timeout's job
            org.nmox.studio.rack.engine.CommandExecutor.run("HARBOR", dir, Map.of(),
                    cmd, line -> {
                    }, code -> {
                        status(code == 0 ? Bundle.DockerPanelTopComponent_dockerOk(args[0]) : Bundle.DockerPanelTopComponent_dockerFailed(args[0], String.valueOf(code)));
                        refreshAll();
                    });
            org.nmox.studio.rack.engine.CommandExecutor.showOutput("HARBOR");
        });
    }
    void writeProperties(java.util.Properties p) {
        p.setProperty("version", "1.0");
    }

    void readProperties(java.util.Properties p) {
    }
}
