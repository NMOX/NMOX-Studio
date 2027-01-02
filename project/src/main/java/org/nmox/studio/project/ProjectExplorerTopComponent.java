package org.nmox.studio.project;

import org.nmox.studio.core.util.FitLabel;
import org.nmox.studio.core.util.PlainText;
import org.nmox.studio.core.spi.LiveRuns;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.beans.PropertyChangeEvent;
import java.beans.PropertyChangeListener;
import java.io.File;
import java.util.ArrayList;
import java.util.List;
import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JButton;
import javax.swing.JFileChooser;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.SwingUtilities;
import org.netbeans.api.settings.ConvertAsProperties;
import org.nmox.studio.rack.devices.ProjectInspector;
import org.openide.awt.ActionID;
import org.openide.awt.ActionReference;
import org.openide.filesystems.FileUtil;
import org.openide.loaders.DataObject;
import org.openide.util.NbBundle;
import org.openide.util.NbBundle.Messages;
import org.openide.windows.TopComponent;
import org.openide.windows.WindowManager;

/**
 * The Workbench: a developer's home base in the left dock. Answers the
 * three questions every arrival asks - what am I working on (current
 * project + its toolchains), where was I (open and recent files,
 * recent projects), and what can this thing do (the tooling shelf).
 * One click aims the whole IDE: rack, studio, and trail follow.
 */
@ConvertAsProperties(
        dtd = "-//org.nmox.studio.project//ProjectExplorer//EN",
        autostore = false
)
@TopComponent.Description(
        preferredID = "ProjectExplorerTopComponent",
        persistenceType = TopComponent.PERSISTENCE_ALWAYS
)
@TopComponent.Registration(mode = "explorer", openAtStartup = true, position = 60)
@ActionID(category = "Window", id = "org.nmox.studio.project.ProjectExplorerTopComponent")
@org.openide.awt.ActionReferences({
    @ActionReference(path = "Menu/Window", position = 205),
    // Cmd+Alt (DA-) — the studio row lives in the one digit family no
    // shipped module claims. The old chord opened a platform window
    // instead of this one: ⌘0 was the platform's Editor window. Keymaps-profile
    // registrations beat Shortcuts-folder ones, so a layer-only audit
    // misses these; WindowShortcutsTest pins the reserved list.
    @ActionReference(path = "Shortcuts", name = "DA-0")
})
@TopComponent.OpenActionRegistration(
        displayName = "#CTL_ProjectExplorerAction",
        preferredID = "ProjectExplorerTopComponent"
)
@Messages({
    "CTL_ProjectExplorerAction=Workbench",
    "CTL_ProjectExplorerTopComponent=Workbench",
    "HINT_ProjectExplorerTopComponent=Your home base: current project, open and recent files, projects and tooling",
    "ProjectExplorerTopComponent_detecting=detecting…",
    "ProjectExplorerTopComponent_newProject=New Project…",
    "ProjectExplorerTopComponent_open=Open…",
    "ProjectExplorerTopComponent_openTooltip=Open a project folder for the whole IDE — rack, studio, workbench",
    "ProjectExplorerTopComponent_noToolchain=no toolchain yet",
    "ProjectExplorerTopComponent_running=RUNNING",
    "ProjectExplorerTopComponent_clickToOpen=— click to open in the Browser",
    "ProjectExplorerTopComponent_runningStopEnds=running — Stop ends it",
    "ProjectExplorerTopComponent_openButton=Open",
    "ProjectExplorerTopComponent_openIn=Open {0} in the Browser",
    "ProjectExplorerTopComponent_stopButton=Stop",
    "ProjectExplorerTopComponent_stopRun=Stop {0}",
    "ProjectExplorerTopComponent_stoppedStatus=Stopped: {0}",
    "ProjectExplorerTopComponent_openFiles=OPEN FILES",
    "ProjectExplorerTopComponent_nothingOpen=nothing open — pick up where you left off below",
    "ProjectExplorerTopComponent_recentFiles=RECENT FILES",
    "ProjectExplorerTopComponent_forgetFile=Forget — the file stays on disk",
    "ProjectExplorerTopComponent_filesGather=files you open will gather here",
    "ProjectExplorerTopComponent_projects=PROJECTS",
    "ProjectExplorerTopComponent_aimed=(open)",
    "ProjectExplorerTopComponent_clickToAim=— click to open it",
    "ProjectExplorerTopComponent_forgetProject=Forget — the project stays on disk",
    "ProjectExplorerTopComponent_tooling=TOOLING",
    "ProjectExplorerTopComponent_taskRack=Task Rack",
    "ProjectExplorerTopComponent_taskRackSub=devices, cables, pipelines — Tab flips it",
    "ProjectExplorerTopComponent_taskRackTip=The Reason-style rack of task devices",
    "ProjectExplorerTopComponent_projectStudio=Project Studio",
    "ProjectExplorerTopComponent_projectStudioSub=templates, file CRUD, package.json",
    "ProjectExplorerTopComponent_projectStudioTip=Create and configure projects",
    "ProjectExplorerTopComponent_infraDesigner=Infra Designer",
    "ProjectExplorerTopComponent_infraDesignerSub=DigitalOcean · Hetzner · Cloudflare flows",
    "ProjectExplorerTopComponent_infraDesignerTip=Design and deploy infrastructure Node-RED style",
    "ProjectExplorerTopComponent_dockerPanel=Docker Panel",
    "ProjectExplorerTopComponent_dockerPanelSub=containers, images, disk reclaim, dockerize",
    "ProjectExplorerTopComponent_dockerPanelTip=The Docker Panel — HARBOR's control room",
    "ProjectExplorerTopComponent_terminal=Terminal",
    "ProjectExplorerTopComponent_terminalSub=phosphor shell in the project directory",
    "ProjectExplorerTopComponent_terminalTip=Black glass, lime text",
    "ProjectExplorerTopComponent_openProjectDir=Open Project Directory"
})
public final class ProjectExplorerTopComponent extends TopComponent {

    // the workbench palette: the rack's dark-hardware language, lighter weight
    private static final Color BG = new Color(25, 26, 29);
    private static final Color SECTION = new Color(140, 142, 148);
    private static final Color TEXT = new Color(206, 208, 212);
    private static final Color TEXT_DIM = new Color(140, 142, 148);
    private static final Color HOVER = new Color(42, 43, 48);
    private static final Color ACCENT = new Color(80, 235, 100);
    private static final Color MODIFIED = new Color(255, 190, 60);
    private static final Color CHIP_BG = new Color(46, 47, 52);
    private static final Font NAME_FONT = new Font(Font.SANS_SERIF, Font.BOLD, 14);
    private static final Font ROW_FONT = new Font(Font.SANS_SERIF, Font.PLAIN, 12);
    private static final Font ROW_BOLD = new Font(Font.SANS_SERIF, Font.BOLD, 12);
    private static final Font TINY = new Font(Font.SANS_SERIF, Font.PLAIN, 10);
    private static final Font CHIP_FONT = new Font(Font.MONOSPACED, Font.PLAIN, 10);

    private final JPanel content = new Page();
    private final JPanel header = new JPanel();
    /**
     * Toolchain detection (File.list-heavy) runs here, never on the EDT.
     * Four lanes, not one (ledger 61): one project directory on a hung
     * network mount blocks its walk in uninterruptible kernel I/O, and on a
     * single-thread lane that starves every other row's detection for the
     * session. Four lanes bound the damage — it takes four simultaneously
     * wedged mounts to stall detection, versus one. Concurrent completion is
     * safe: each result targets its own chip/row and is applied only if that
     * component is still in the tree (see fillChipsAsync / addProjects).
     */
    private final org.openide.util.RequestProcessor detector =
            new org.openide.util.RequestProcessor("nmox-workbench-detect", 4, true);

    /**
     * Collapses a burst of registry events into a single deferred refresh.
     * At startup the window system opens and activates ~10 TopComponents in a
     * tight run, each firing PROP_OPENED and PROP_ACTIVATED; reacting to every
     * one with a full {@link #refresh()} (which rebuilds the whole panel and
     * spawns a background detection task per row) is what let the burst
     * compound into an EDT-starving post storm. Coalescing drops any event that
     * arrives while a refresh is already queued, so N events cost one refresh.
     */
    private final RefreshCoalescer refreshCoalescer = new RefreshCoalescer(this::refresh);

    private final PropertyChangeListener registryListener = (PropertyChangeEvent evt) -> {
        String p = evt.getPropertyName();
        if (TopComponent.Registry.PROP_OPENED.equals(p)
                || TopComponent.Registry.PROP_ACTIVATED.equals(p)) {
            refreshCoalescer.request();
        }
    };

    /**
     * Rack aim changes fold into the same coalesced refresh. Added and
     * removed in componentOpened/componentClosed beside registryListener —
     * a listener that lives forever keeps rebuilding the CLOSED workbench
     * offscreen (per-project detectAsync walks included) on every switch.
     * Created lazily inside the rack-availability guard, kept for reuse so
     * add and remove always see the same instance.
     */
    private org.nmox.studio.core.spi.ProjectAim.Listener rackListener;

    /**
     * The RUNNING section follows the ■'s registry and the ⇄ chip's
     * (v2.73.0); both fold into the coalesced refresh, added in
     * componentOpened and removed in componentClosed beside rackListener —
     * the same symmetry, for the same reason (a closed workbench must not
     * rebuild offscreen on every run).
     */
    private final Runnable runsListener = refreshCoalescer::request;
    private final org.nmox.studio.core.spi.LiveServings.Listener servingsListener = refreshCoalescer::request;

    /**
     * Guards double-attach: the rack's listener list is a
     * CopyOnWriteArrayList, so adding the same listener twice would
     * double-fire every event.
     */
    private boolean rackListenerAttached;

    /**
     * Ledger 29 (v1.45.0): the aimed directory's DataFolder node becomes
     * this window's activated nodes, so the global selection (and the
     * platform's context actions — Team menu, git verbs) sees the aim
     * whenever the workbench is active. Created lazily beside rackListener,
     * inside the rack-availability guard: the publisher is a rack class,
     * and this module treats rack as optional.
     */
    private org.nmox.studio.core.util.AimNodePublisher aimPublisher;

    /**
     * True between componentShowing and componentHidden/Closed: a hidden
     * default-open tab must resolve nothing at boot (the v1.38.0 law).
     * Volatile — the rack listener fires off-EDT on async switches.
     */
    private volatile boolean aimNodeShowing;

    /** Publishes the current aim's node — only while showing, never at hidden boot. */
    private void publishAimNode() {
        if (aimPublisher == null || !aimNodeShowing) {
            return;
        }
        org.nmox.studio.core.spi.ProjectAim aim =
                org.nmox.studio.core.spi.ProjectAim.find();
        if (aim != null) {
            aimPublisher.publish(aim.projectDir());
        }
        // null: rack absent — no aim to publish
    }

    public ProjectExplorerTopComponent() {
        setName(NbBundle.getMessage(ProjectExplorerTopComponent.class, "CTL_ProjectExplorerTopComponent"));
        setToolTipText(NbBundle.getMessage(ProjectExplorerTopComponent.class, "HINT_ProjectExplorerTopComponent"));
        setLayout(new BorderLayout());
        setBackground(BG);

        header.setLayout(new BoxLayout(header, BoxLayout.PAGE_AXIS));
        header.setBackground(BG);
        header.setBorder(BorderFactory.createEmptyBorder(10, 12, 8, 12));
        add(header, BorderLayout.NORTH);

        content.setLayout(new BoxLayout(content, BoxLayout.PAGE_AXIS));
        content.setBackground(BG);
        JScrollPane scroll = new JScrollPane(content);
        scroll.setBorder(BorderFactory.createEmptyBorder());
        scroll.getViewport().setBackground(BG);
        scroll.getVerticalScrollBar().setUnitIncrement(16);
        add(scroll, BorderLayout.CENTER);
        // No refresh here: this tab is open-at-startup, so componentOpened
        // always follows construction and runs its own re-sync refresh — a
        // constructor refresh just runs the toolchain-detect walk twice per
        // boot. An instance that is deserialized but never opened stays
        // blank, which is also right: nothing is looking at it.
    }

    @Override
    public void componentOpened() {
        TopComponent.getRegistry().addPropertyChangeListener(registryListener);
        LiveRuns.addListener(runsListener);
        org.nmox.studio.core.spi.LiveServings liveServings = org.nmox.studio.core.spi.LiveServings.find();
        if (liveServings != null) {
            liveServings.addListener(servingsListener);
        }
        if (!rackListenerAttached) {
            // soft aim lookup (ledger 30): a null provider (plain tests,
            // stripped platform) leaves a static workbench, same as before
            org.nmox.studio.core.spi.ProjectAim aim =
                    org.nmox.studio.core.spi.ProjectAim.find();
            if (aim != null) {
                if (rackListener == null) {
                    rackListener = new org.nmox.studio.core.spi.ProjectAim.Listener() {
                        @Override
                        public void projectChanged() {
                            // through the coalescer: an aim that lands amid the
                            // startup registry burst folds into one queued refresh
                            refreshCoalescer.request();
                            // selection follows the aim only while showing;
                            // componentShowing catches up after re-show (ledger 29)
                            publishAimNode();
                        }
                    };
                }
                if (aimPublisher == null) {
                    aimPublisher = new org.nmox.studio.core.util.AimNodePublisher(node ->
                            setActivatedNodes(new org.openide.nodes.Node[]{node}));
                }
                aim.addListener(rackListener);
                rackListenerAttached = true;
            }
        }
        // one explicit re-sync: aims that happened while closed (listener
        // detached) must show the moment the workbench reopens
        refresh();
    }

    @Override
    protected void componentShowing() {
        aimNodeShowing = true;
        // equality-guarded: re-shows of an unchanged aim cost one compare
        publishAimNode();
    }

    @Override
    protected void componentHidden() {
        aimNodeShowing = false;
    }

    @Override
    public void componentClosed() {
        TopComponent.getRegistry().removePropertyChangeListener(registryListener);
        LiveRuns.removeListener(runsListener);
        org.nmox.studio.core.spi.LiveServings liveServings = org.nmox.studio.core.spi.LiveServings.find();
        if (liveServings != null) {
            liveServings.removeListener(servingsListener);
        }
        if (rackListenerAttached) {
            org.nmox.studio.core.spi.ProjectAim aim =
                    org.nmox.studio.core.spi.ProjectAim.find();
            if (aim != null) {
                aim.removeListener(rackListener);
            }
            rackListenerAttached = false;
        }
        aimNodeShowing = false;
        if (aimPublisher != null) {
            aimPublisher.reset(); // reopen re-resolves even for the same aim
        }
        setActivatedNodes(new org.openide.nodes.Node[0]); // don't pin the DataObject
    }

    // ---- assembly ----

    private void refresh() {
        rebuildHeader();
        content.removeAll();
        addRunning();
        addOpenFiles();
        addRecentFiles();
        addProjects();
        addTooling();
        content.add(Box.createVerticalGlue());
        content.revalidate();
        content.repaint();
    }

    private File projectDir() {
        // soft aim lookup (ledger 30): no provider (plain tests) → home
        org.nmox.studio.core.spi.ProjectAim aim =
                org.nmox.studio.core.spi.ProjectAim.find();
        return aim != null ? aim.projectDir()
                : new File(System.getProperty("user.home"));
    }

    /** Current project: name, toolchain chips, path, New/Open actions. */
    private void rebuildHeader() {
        header.removeAll();
        File dir = projectDir();

        JLabel name = new JLabel(PlainText.plain(dir.getName()));
        name.setFont(NAME_FONT);
        name.setForeground(TEXT);
        name.setAlignmentX(LEFT_ALIGNMENT);
        header.add(name);

        JPanel chips = new JPanel(new FlowLayout(FlowLayout.LEADING, 4, 2));
        chips.setBackground(BG);
        chips.setAlignmentX(LEFT_ALIGNMENT);
        chips.add(chip(Bundle.ProjectExplorerTopComponent_detecting(), TEXT_DIM));
        header.add(chips);
        // Toolchain detection walks the project directory (File.list on every
        // manifest lane), which on a fresh $HOME aim would touch the
        // TCC-protected folders on the EDT. Run it on a background thread and
        // fill the chips when it returns.
        fillChipsAsync(chips, dir);

        header.add(headerPath(dir));
        header.add(Box.createVerticalStrut(8));

        JPanel actions = new JPanel(new FlowLayout(FlowLayout.LEADING, 6, 0));
        actions.setBackground(BG);
        actions.setAlignmentX(LEFT_ALIGNMENT);
        JButton fresh = new JButton(Bundle.ProjectExplorerTopComponent_newProject());
        fresh.addActionListener(e -> newProject());
        JButton open = new JButton(Bundle.ProjectExplorerTopComponent_open());
        open.setToolTipText(Bundle.ProjectExplorerTopComponent_openTooltip());
        open.addActionListener(e -> openProjectDialog());
        actions.add(fresh);
        actions.add(open);
        header.add(actions);
        header.revalidate();
        header.repaint();
    }

    private List<String> detectKindNames(File dir) {
        List<String> names = new ArrayList<>();
        try {
            var kinds = ProjectInspector.detectKinds(dir).keySet();
            int shown = 0;
            for (var kind : kinds) {
                if (++shown > 4) {
                    names.add("+" + (kinds.size() - 4));
                    break;
                }
                names.add(kind.name().toLowerCase(java.util.Locale.ROOT));
            }
            // classic web libraries ride the same background walk: one
            // chip per detected library, version and honest EOL note
            // included ("jquery 1.12.4 — EOL"). Subtle by design — no
            // dialogs, no alarm colors, just the truth on a chip.
            for (var library : org.nmox.studio.rack.devices.LegacyWeb.scan(dir)) {
                names.add(library.label());
            }
        } catch (RuntimeException | LinkageError ex) {
            // KEPT (ledger 30): guards rack's scan classes on stripped test
            // platforms — detection is decoration; the workbench works
            // without it
        }
        return names;
    }

    /**
     * Detects {@code dir}'s toolchains on the background detector and replaces
     * the placeholder chip with the real chips on the EDT. The chips panel is
     * only touched if it is still showing (the header wasn't rebuilt under us).
     */
    private void fillChipsAsync(JPanel chips, File dir) {
        WorkbenchDetect.detectAsync(detector, dir, this::detectKindNames, kinds -> {
            if (chips.getParent() == null) {
                return; // header rebuilt since; a newer request owns the chips
            }
            chips.removeAll();
            if (kinds.isEmpty()) {
                chips.add(chip(Bundle.ProjectExplorerTopComponent_noToolchain(), TEXT_DIM));
            } else {
                for (String kind : kinds) {
                    chips.add(chip(kind, ACCENT));
                }
            }
            chips.revalidate();
            chips.repaint();
        });
    }

    // ---- sections ----

    /**
     * RUNNING (v2.73.0): what the product runs for you right now, from the
     * ■'s registry and the ⇄ chip's — a row per run with its address when
     * it announced one, a row per rack server nobody's run owns. Present
     * only while something runs (the FIRST STEPS idiom: a section with
     * nothing to say says nothing). Click opens the address in the in-app
     * Browser; the row's own Stop button stops that one run — a real
     * button, so it is reachable by keyboard and assistive technology,
     * unlike a context menu.
     */
    private void addRunning() {
        org.nmox.studio.core.spi.LiveServings servings = org.nmox.studio.core.spi.LiveServings.find();
        List<WorkbenchRunning.Row> rows = WorkbenchRunning.rows(LiveRuns.live(),
                servings != null ? servings.snapshot() : List.of());
        if (rows.isEmpty()) {
            return;
        }
        section(Bundle.ProjectExplorerTopComponent_running());
        for (WorkbenchRunning.Row r : rows) {
            Runnable open = r.openable()
                    ? () -> org.nmox.studio.rack.service.ServingLinks.open(r.url())
                    : () -> { };
            FitLabel sub = row(r.title(), WorkbenchRunning.subtitle(r), Sub.PROSE, false, ACCENT,
                    r.openable() ? r.url() + "  " + Bundle.ProjectExplorerTopComponent_clickToOpen() : Bundle.ProjectExplorerTopComponent_runningStopEnds(),
                    open);
            if (sub != null && sub.getParent() instanceof JPanel rowPanel) {
                // the row itself is named for assistive technology; its
                // gestures are REAL buttons (v2.73.0): the row click is a
                // mouse-only door, Open and Stop are the keyboard's
                rowPanel.getAccessibleContext().setAccessibleName(
                        r.title() + " — " + WorkbenchRunning.subtitle(r));
                if (r.openable()) {
                    javax.swing.JButton openButton = flatButton(Bundle.ProjectExplorerTopComponent_openButton(), Bundle.ProjectExplorerTopComponent_openIn(r.url()));
                    openButton.addActionListener(e -> open.run());
                    rowPanel.add(openButton);
                }
            }
            if (r.stoppable() && sub != null && sub.getParent() instanceof JPanel rowPanel) {
                javax.swing.JButton stop = flatButton(Bundle.ProjectExplorerTopComponent_stopButton(), Bundle.ProjectExplorerTopComponent_stopRun(r.title()));
                // a run already asked to stop stays until it exits (3.4); a second Stop has nothing to do
                stop.setEnabled(!LiveRuns.isStopping(r.runId()));
                stop.addActionListener(e -> {
                    LiveRuns.stop(r.runId());
                    org.openide.awt.StatusDisplayer.getDefault().setStatusText(Bundle.ProjectExplorerTopComponent_stoppedStatus(r.title()));
                });
                rowPanel.add(stop);
            }
        }
    }

    /** A small focusable button for a row's gesture, named for assistive technology. */
    private static javax.swing.JButton flatButton(String text, String accessibleName) {
        javax.swing.JButton b = new javax.swing.JButton(PlainText.plain(text));
        b.setFont(TINY);
        b.setFocusable(true);
        b.setMargin(new java.awt.Insets(0, 6, 0, 6));
        b.setToolTipText(PlainText.plain(accessibleName));
        b.getAccessibleContext().setAccessibleName(accessibleName);
        return b;
    }

    /** Editor tabs open right now; the active one leads in bold. */
    private void addOpenFiles() {
        section(Bundle.ProjectExplorerTopComponent_openFiles());
        TopComponent active = TopComponent.getRegistry().getActivated();
        int count = 0;
        java.util.Set<String> listed = new java.util.HashSet<>();
        for (TopComponent tc : TopComponent.getRegistry().getOpened()) {
            if (!WindowManager.getDefault().isOpenedEditorTopComponent(tc)) {
                continue;
            }
            DataObject dob = tc.getLookup().lookup(DataObject.class);
            if (dob == null) {
                continue;
            }
            // the file the tab holds, not its DataObject's primary (one
            // DataObject can own several files; see EditedFile, 3.2);
            // a group whose editor is not built yet is rowed by its tab's
            // own name rather than by a file it may not be
            org.openide.filesystems.FileObject edited =
                    org.nmox.studio.rack.service.EditorTabs.fileOf(tc);
            File file = edited == null ? null : FileUtil.toFile(edited);
            String title = edited != null ? edited.getNameExt()
                    : tc.getName() != null ? tc.getName() : dob.getName();
            // an OPEN FILES list lists FILES (v1.279.0, the Task Rack walk):
            // opening a folder as a project leaves a folder-backed editor
            // TopComponent in the registry, so the project directory itself
            // was listed here — and once PER open, because nothing deduped
            // by path either. The neighbouring RECENT FILES section already
            // knew paths repeat (it builds its own open-path Set); this one
            // rowed every TopComponent verbatim.
            if (!listable(dob.getPrimaryFile().isFolder(), file, title, listed)) {
                continue;
            }
            boolean isActive = tc == active;
            boolean modified = dob.isModified();
            row(title, file != null ? file.getParent() : null, Sub.PATH,
                    isActive, modified ? MODIFIED : null,
                    file != null ? file.getAbsolutePath() : title,
                    tc::requestActive);
            count++;
        }
        if (count == 0) {
            emptyRow(Bundle.ProjectExplorerTopComponent_nothingOpen());
        }
    }

    /**
     * Whether an open editor becomes an OPEN FILES row: folders never
     * (this list is about files), and one row per path — two editors on
     * one file, or the same folder opened twice, must not double the
     * list. Adds the accepted path to {@code listed}; package-private
     * so the rule is tested without a window system.
     */
    static boolean listable(boolean isFolder, File file, String title,
            java.util.Set<String> listed) {
        if (isFolder) {
            return false;
        }
        return listed.add(file != null ? file.getAbsolutePath() : title);
    }

    /** The trail: recently touched files not currently open. */
    private void addRecentFiles() {
        section(Bundle.ProjectExplorerTopComponent_recentFiles());
        java.util.Set<String> openPaths = new java.util.HashSet<>();
        for (TopComponent tc : TopComponent.getRegistry().getOpened()) {
            org.openide.filesystems.FileObject edited =
                    org.nmox.studio.rack.service.EditorTabs.fileOf(tc);
            if (edited != null) {
                File f = FileUtil.toFile(edited);
                if (f != null) {
                    openPaths.add(f.getAbsolutePath());
                }
            }
        }
        int count = 0;
        // listRaw is a pure pref parse — no filesystem stats on the EDT (a
        // hung network mount in the trail must never freeze a refresh). A
        // vanished file may render for one beat; pruneAsync sweeps it off
        // the EDT and re-requests this refresh only when something dropped,
        // so the loop converges instead of storming.
        for (File file : RecentFiles.listRaw()) {
            if (openPaths.contains(file.getAbsolutePath()) || ++count > 10) {
                continue;
            }
            row(file.getName(), file.getParent(), Sub.PATH, false, null,
                    file.getAbsolutePath(), () -> openFile(file),
                    Bundle.ProjectExplorerTopComponent_forgetFile(),
                    () -> RecentFiles.forget(file, refreshCoalescer::request));
        }
        if (count == 0) {
            emptyRow(Bundle.ProjectExplorerTopComponent_filesGather());
        }
        RecentFiles.pruneAsync(refreshCoalescer::request);
    }

    /** Recent projects; the aimed one carries the green dot. */
    private void addProjects() {
        section(Bundle.ProjectExplorerTopComponent_projects());
        File current = projectDir();
        org.nmox.studio.core.spi.ProjectAim aim =
                org.nmox.studio.core.spi.ProjectAim.find();
        List<File> recents = aim != null ? aim.recentProjects() : List.of();
        if (!recents.contains(current)) {
            recents = new ArrayList<>(recents);
            recents.add(0, current);
        }
        for (File dir : recents) {
            boolean aimed = dir.equals(current);
            // subtitle starts as the parent path; toolchain detection (which
            // walks the directory) resolves off the EDT and refines it
            FitLabel sub = row(dir.getName(), dir.getParent(), Sub.PATH,
                    aimed, aimed ? ACCENT : null,
                    dir.getAbsolutePath() + "  " + (aimed ? Bundle.ProjectExplorerTopComponent_aimed() : Bundle.ProjectExplorerTopComponent_clickToAim()),
                    () -> aimAt(dir),
                    // the aimed project re-adds itself to the list head, so
                    // forgetting it would be a lie — no menu on that row
                    aimed ? null : Bundle.ProjectExplorerTopComponent_forgetProject(),
                    aimed ? null : () -> org.openide.util.RequestProcessor.getDefault().post(() -> {
                        // prefs flush is file I/O; keep it off the EDT
                        org.nmox.studio.core.spi.ProjectAim a =
                                org.nmox.studio.core.spi.ProjectAim.find();
                        if (a != null) {
                            a.forgetRecentProject(dir);
                        }
                        SwingUtilities.invokeLater(refreshCoalescer::request);
                    }));
            if (sub != null) {
                WorkbenchDetect.detectAsync(detector, dir, this::detectKindNames, names -> showKinds(sub, names));
            }
        }
    }

    /**
     * Replaces a project row's subtitle, the folder's path, with what the
     * folder holds. Idempotent: the same value again changes nothing, and so
     * triggers no layout. A list keeps its beginning and loses whole names,
     * never half of one, where the path it replaces kept its ends.
     */
    static void showKinds(FitLabel sub, List<String> names) {
        String kinds = shortenList(names, 38);
        if (!kinds.isEmpty() && sub.getParent() != null && !kinds.equals(sub.getFull())) {
            sub.setFull(kinds, FitLabel.Cut.END);
        }
    }

    /** The shelf: every workshop in the building, one click each. */
    private void addTooling() {
        section(Bundle.ProjectExplorerTopComponent_tooling());
        row(Bundle.ProjectExplorerTopComponent_taskRack(), Bundle.ProjectExplorerTopComponent_taskRackSub(), Sub.PROSE,
                false, null, Bundle.ProjectExplorerTopComponent_taskRackTip(),
                () -> openWindow("RackTopComponent"));
        row(Bundle.ProjectExplorerTopComponent_projectStudio(), Bundle.ProjectExplorerTopComponent_projectStudioSub(), Sub.PROSE,
                false, null, Bundle.ProjectExplorerTopComponent_projectStudioTip(),
                () -> openWindow("ProjectStudioTopComponent"));
        row(Bundle.ProjectExplorerTopComponent_infraDesigner(), Bundle.ProjectExplorerTopComponent_infraDesignerSub(), Sub.PROSE,
                false, null, Bundle.ProjectExplorerTopComponent_infraDesignerTip(),
                () -> openWindow("InfraDesignerTopComponent"));
        row(Bundle.ProjectExplorerTopComponent_dockerPanel(), Bundle.ProjectExplorerTopComponent_dockerPanelSub(), Sub.PROSE,
                false, null, Bundle.ProjectExplorerTopComponent_dockerPanelTip(),
                () -> {
                    try {
                        org.nmox.studio.rack.docker.DockerPanelTopComponent.openPanel();
                    } catch (RuntimeException | LinkageError ex) {
                        // KEPT (ledger 30): guards a rack window class whose
                        // init needs the window system; nothing to open
                    }
                });
        row(Bundle.ProjectExplorerTopComponent_terminal(), Bundle.ProjectExplorerTopComponent_terminalSub(), Sub.PROSE,
                false, null, Bundle.ProjectExplorerTopComponent_terminalTip(), this::openTerminal);
    }

    // ---- actions ----

    private void newProject() {
        try {
            org.nmox.studio.rack.projectstudio.NewProjectDialog dialog =
                    new org.nmox.studio.rack.projectstudio.NewProjectDialog(this);
            dialog.setVisible(true);
            if (dialog.getCreatedProject() != null && !dialog.isOpenInEditor()) {
                // a template of the person's own: nobody knows its first file, so the studio is step two
                openWindow("ProjectStudioTopComponent");
            }
        } catch (RuntimeException | LinkageError ex) {
            // KEPT (ledger 30): guards a rack dialog class whose init needs
            // the window system; the studio's own New button still works
            openWindow("ProjectStudioTopComponent");
        }
    }

    private void openProjectDialog() {
        JFileChooser chooser = new JFileChooser(projectDir());
        chooser.setFileSelectionMode(JFileChooser.DIRECTORIES_ONLY);
        chooser.setDialogTitle(Bundle.ProjectExplorerTopComponent_openProjectDir());
        if (chooser.showOpenDialog(this) == JFileChooser.APPROVE_OPTION) {
            aimAt(chooser.getSelectedFile());
        }
    }

    private void aimAt(File dir) {
        org.nmox.studio.core.spi.ProjectAim aim =
                org.nmox.studio.core.spi.ProjectAim.find();
        if (aim != null) {
            aim.aim(dir);
        }
        // null: nothing to aim without the rack
        refresh();
    }

    private void openFile(File file) {
        try {
            org.nmox.studio.rack.engine.FileLink.open(
                    new org.nmox.studio.rack.engine.FileLink.Location(file, 1));
        } catch (RuntimeException | LinkageError ex) {
            // KEPT (ledger 30): guards rack's editor-jump surface on
            // stripped test platforms; file may have vanished anyway —
            // next refresh prunes it
        }
    }

    private void openWindow(String preferredId) {
        TopComponent tc = WindowManager.getDefault().findTopComponent(preferredId);
        if (tc != null) {
            tc.open();
            tc.requestActive();
        }
    }

    /**
     * A new shell in the aimed project, as the row promises — what Project
     * Studio's Terminal button does (3.2 fourth review: this row opened the
     * platform's plain terminal in the home folder; fifth review: ⌃`'s
     * action, tried next, only brings forward a terminal already open,
     * wherever it started).
     */
    private void openTerminal() {
        org.nmox.studio.rack.projectstudio.ProjectTerminal.openNew(this);
    }

    // ---- widgets ----

    private void section(String title) {
        JLabel label = new JLabel(PlainText.plain(title));
        label.setFont(TINY);
        label.setForeground(SECTION);
        label.setBorder(BorderFactory.createEmptyBorder(10, 12, 3, 12));
        label.setAlignmentX(LEFT_ALIGNMENT);
        content.add(label);
    }

    private JLabel chip(String text, Color color) {
        JLabel label = new JLabel(PlainText.plain(text));
        label.setFont(CHIP_FONT);
        label.setForeground(color);
        label.setBackground(CHIP_BG);
        label.setOpaque(true);
        label.setBorder(BorderFactory.createEmptyBorder(1, 6, 1, 6));
        return label;
    }

    private void emptyRow(String hint) {
        // asks for its whole width, as it always has, and when the dock is
        // narrower it ends on a word with the rest on its tooltip
        FitLabel label = new FitLabel(FitLabel.Cut.END, Integer.MAX_VALUE, false);
        label.setFull(hint);
        label.setFont(ROW_FONT);
        label.setForeground(TEXT_DIM);
        label.setBorder(new org.nmox.studio.core.util.LeadingBorder(2, 18, 2, 12));
        label.setAlignmentX(LEFT_ALIGNMENT);
        content.add(label);
    }

    /**
     * One clickable row: title, dim subtitle, optional status dot. Returns the
     * subtitle label (or null when there is none) so a caller can refine it
     * later — e.g. after off-EDT toolchain detection.
     */
    private FitLabel row(String title, String subtitle, Sub kind, boolean bold, Color dot,
            String tooltip, Runnable onClick) {
        return row(title, subtitle, kind, bold, dot, tooltip, onClick, null, null);
    }

    /**
     * A row with a forget gesture (v1.288.0, the Workbench walk): the
     * organize sweep gave every studio's named-artifact list a removal
     * verb (API v1.263, DB v1.266, Block v1.268, Contract v1.269) — the
     * home base's own RECENT FILES and PROJECTS rows were the holdout,
     * so a learning space sat in the daily list for the life of the
     * install. The menu item says what it does NOT do: nothing on disk
     * changes, and reopening re-records the entry. Each row owns its
     * own menu, so the clicked-row-is-the-target property holds by
     * construction (no shared selection, the v1.270.0 hazard shape
     * cannot arise).
     */
    private FitLabel row(String title, String subtitle, Sub kind, boolean bold, Color dot,
            String tooltip, Runnable onClick, String forgetLabel, Runnable onForget) {
        JPanel rowPanel = new JPanel();
        rowPanel.setLayout(new BoxLayout(rowPanel, BoxLayout.LINE_AXIS));
        rowPanel.setBackground(BG);
        rowPanel.setBorder(new org.nmox.studio.core.util.LeadingBorder(3, 14, 3, 12));
        rowPanel.setAlignmentX(LEFT_ALIGNMENT);
        rowPanel.setMaximumSize(new Dimension(Integer.MAX_VALUE, 36));
        rowPanel.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        rowPanel.setToolTipText(PlainText.plain(tooltip));

        if (dot != null) {
            JLabel dotLabel = new JLabel("●");
            dotLabel.setFont(TINY);
            dotLabel.setForeground(dot);
            rowPanel.add(dotLabel);
            // the gaps in a row are struts, not margins on one named side:
            // a row's order reverses for a right-to-left reader and a strut
            // goes with it, where a margin stays on the screen's left
            rowPanel.add(Box.createHorizontalStrut(5));
        }
        // the title is a real BUTTON (v2.74.0 — the v2.69.9 lesson one window
        // over: a painted row with a mouse listener is a door only a mouse
        // can open; Tab reaches this, Enter/Space open it, a screen reader
        // reads it by name). The panel's own click stays for the mouse.
        javax.swing.JButton titleButton = new javax.swing.JButton(PlainText.plain(title));
        titleButton.setFont(bold ? ROW_BOLD : ROW_FONT);
        titleButton.setForeground(TEXT);
        titleButton.setContentAreaFilled(false);
        titleButton.setBorder(BorderFactory.createEmptyBorder());
        titleButton.setFocusPainted(true);
        // focus painting alone draws nothing under FlatLaf with no content
        // area and an empty border (3.4): a ring shows where Tab landed
        org.nmox.studio.core.util.KeyboardAccess.focusRing(titleButton);
        titleButton.setHorizontalAlignment(javax.swing.SwingConstants.LEADING);
        titleButton.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        titleButton.getAccessibleContext().setAccessibleName(
                subtitle != null && !subtitle.isBlank() ? title + " — " + subtitle : title);
        titleButton.addActionListener(e -> onClick.run());
        rowPanel.add(titleButton);
        FitLabel sub = null;
        if (subtitle != null && !subtitle.isBlank()) {
            // as much of the subtitle as the row has room for (3.5.2). It
            // asks for no more than the old 38-character budget did, so a
            // fresh layout is no wider than before, and it takes whatever
            // the row has left over: the 3.5 walks photographed "Tab flip…"
            // and "Cloudflare f…" beside empty space on all three systems.
            // A path keeps its ends and a sentence its beginning (v2.119.0);
            // what is cut is on the tooltip, and the label says it was cut
            // (FitLabel.isCut) so that nobody has to infer it from a
            // trailing ellipsis: "detecting…" ends in one and is whole.
            sub = subtitleLabel(subtitle, kind);
            rowPanel.add(Box.createHorizontalStrut(7));
            rowPanel.add(sub);
        } else {
            rowPanel.add(Box.createHorizontalGlue());
        }

        if (onForget != null) {
            // POPUP-PER-ROW: this menu belongs to ONE row panel and its verb
            // captures that row's own file/dir in the closure — there is no
            // selection model a stale click could read, so the clicked-item-
            // wins property the v1.270.0 gate enforces holds by construction
            // and Popups.selectOnTrigger has nothing to select.
            javax.swing.JPopupMenu menu = new javax.swing.JPopupMenu();
            javax.swing.JMenuItem item = new javax.swing.JMenuItem(PlainText.plain(forgetLabel));
            item.addActionListener(e -> onForget.run());
            menu.add(item);
            rowPanel.setComponentPopupMenu(menu);
            // right-clicking the title or subtitle must open the same
            // menu — children don't inherit the panel's popup by default
            for (java.awt.Component child : rowPanel.getComponents()) {
                if (child instanceof javax.swing.JComponent jc) {
                    jc.setInheritsPopupMenu(true);
                }
            }
        }

        java.awt.event.MouseAdapter hover = new java.awt.event.MouseAdapter() {
            @Override
            public void mouseEntered(java.awt.event.MouseEvent e) {
                rowPanel.setBackground(HOVER);
            }

            @Override
            public void mouseExited(java.awt.event.MouseEvent e) {
                rowPanel.setBackground(BG);
            }
        };
        java.awt.event.MouseAdapter click = new java.awt.event.MouseAdapter() {
            @Override
            public void mouseClicked(java.awt.event.MouseEvent e) {
                if (SwingUtilities.isLeftMouseButton(e)) {
                    onClick.run();
                }
            }
        };
        rowPanel.addMouseListener(hover);
        rowPanel.addMouseListener(click);
        // the row is one target wherever the pointer is on it. A mouse event
        // goes to the deepest component that listens for any, and stops
        // there: the title button listens, and so does a subtitle the moment
        // it has a tooltip, which is whenever it is cut. So the row lost its
        // highlight over both, and a click on a cut subtitle opened nothing.
        titleButton.addMouseListener(hover);
        if (sub != null) {
            sub.addMouseListener(hover);
            sub.addMouseListener(click);
        }
        content.add(rowPanel);
        return sub;
    }

    /**
     * The page under the header: as wide as the dock, down to what cannot
     * shrink, and scrolling sideways only below that (3.5.2).
     *
     * <p>A plain panel in a scroll pane keeps its preferred width, so a dock
     * narrower than its longest row grew a horizontal scrollbar and the rows'
     * ends, a RUNNING row's Stop among them, sat out of sight to the right.
     * The subtitles and the hints can shorten themselves now; this is what
     * lets them. The titles and the buttons cannot, and when the dock is
     * narrower than they are the scrollbar is still the way to reach them.
     */
    static final class Page extends JPanel implements javax.swing.Scrollable {

        @Override
        public Dimension getPreferredScrollableViewportSize() {
            return getPreferredSize();
        }

        @Override
        public int getScrollableUnitIncrement(java.awt.Rectangle visible, int orientation, int direction) {
            return 16;
        }

        @Override
        public int getScrollableBlockIncrement(java.awt.Rectangle visible, int orientation, int direction) {
            return orientation == javax.swing.SwingConstants.VERTICAL ? visible.height : visible.width;
        }

        /**
         * The page's minimum is its widest row's: a dot, a title and its
         * buttons. Subtitles and hints ask for nothing at their narrowest,
         * which is why they are fitted labels and not plain ones.
         */
        @Override
        public boolean getScrollableTracksViewportWidth() {
            return getParent() instanceof javax.swing.JViewport v && v.getWidth() >= getMinimumSize().width;
        }

        @Override
        public boolean getScrollableTracksViewportHeight() {
            return getParent() instanceof javax.swing.JViewport v && v.getHeight() > getPreferredSize().height;
        }
    }

    /** A row's subtitle: fitted to the row, cut as its kind is cut. */
    static FitLabel subtitleLabel(String subtitle, Sub kind) {
        FitLabel sub = new FitLabel(kind == Sub.PATH ? FitLabel.Cut.MIDDLE : FitLabel.Cut.END,
                new JLabel().getFontMetrics(TINY).stringWidth("n".repeat(SUBTITLE_ASKS_FOR)), true);
        sub.setFont(TINY);
        sub.setForeground(TEXT_DIM);
        sub.setFull(subtitle);
        return sub;
    }

    /**
     * How many characters' width a subtitle asks the dock for. It is given
     * more whenever the row has it, and shows less when squeezed.
     */
    static final int SUBTITLE_ASKS_FOR = 38;

    /**
     * What KIND of text a row's subtitle is (v2.119.0). One eliding helper
     * served three readers and the right answer differs for each: the walk
     * of a fresh install photographed "devices, cables, p…nes — Tab flips
     * it", because a middle ellipsis written for deep paths was cutting
     * sentences. Measured at the same time: 36 of the 53 subtitle values
     * across English and the twelve translations were over the budget, so
     * this was most rows in most languages, not an edge.
     */
    enum Sub {
        /** An absolute path: the ENDS tell you where it is. */
        PATH,
        /** A sentence: the BEGINNING tells you what it is. */
        PROSE
    }

    /**
     * The header's path line: a {@link org.nmox.studio.core.util.PathLabel},
     * which shows as much of the path as fits with its ends kept and never
     * asks the dock for more than its cap. A plain label asked for the width
     * of the whole path, and on a fresh layout the left dock grows to its
     * content's preferred width: aiming a folder under a long temp path
     * pushed the Workbench to half the window (measured in the walk of
     * {@code --aim}).
     */
    static JLabel headerPath(File dir) {
        org.nmox.studio.core.util.PathLabel path = new org.nmox.studio.core.util.PathLabel();
        path.setFont(TINY);
        path.setForeground(TEXT_DIM);
        path.setAlignmentX(LEFT_ALIGNMENT);
        path.setPath(dir.getAbsolutePath());
        return path;
    }

    /**
     * A list drops WHOLE items and counts what it dropped: eliding a joined
     * list as if it were prose leaves a half-written name ("clar…"), which
     * reads as a toolchain nobody has.
     */
    static String shortenList(java.util.List<String> items, int max) {
        String all = String.join(" · ", items);
        if (all.length() <= max) {
            return all;
        }
        java.util.List<String> kept = new java.util.ArrayList<>();
        int used = 0;
        for (String item : items) {
            int cost = (kept.isEmpty() ? 0 : 3) + item.length();
            // leave room for the " · +N" that names what was dropped
            if (used + cost > max - 5) {
                break;
            }
            kept.add(item);
            used += cost;
        }
        int dropped = items.size() - kept.size();
        if (kept.isEmpty()) {
            return "+" + items.size();
        }
        return String.join(" · ", kept) + (dropped > 0 ? " · +" + dropped : "");
    }

    // ---- persistence ----

    void writeProperties(java.util.Properties p) {
        p.setProperty("version", "2.0");
    }

    void readProperties(java.util.Properties p) {
        // nothing to restore: the workbench reflects live state
    }
}
