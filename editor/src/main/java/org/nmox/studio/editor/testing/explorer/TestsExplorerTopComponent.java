// its own subpackage on purpose: @Messages and @EditorActionRegistration
// each generate the package Bundle, and two generators clobber one
// Bundle.properties (the v1.79.0 lesson) — RunFocusedTestAction owns
// org.nmox.studio.editor.testing's bundle
package org.nmox.studio.editor.testing.explorer;

import org.nmox.studio.core.util.PlainText;
import org.nmox.studio.core.util.PlainTables;
import org.nmox.studio.core.spi.LiveRuns;
import java.awt.BorderLayout;
import java.io.File;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import javax.swing.JButton;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JToolBar;
import javax.swing.JTree;
import javax.swing.tree.DefaultMutableTreeNode;
import javax.swing.tree.DefaultTreeCellRenderer;
import javax.swing.tree.DefaultTreeModel;
import javax.swing.tree.TreePath;
import org.nmox.studio.core.spi.ProjectAim;
import org.nmox.studio.editor.testing.RunFocusedTestAction;
import org.nmox.studio.editor.testing.TestIndex;
import org.nmox.studio.editor.testing.TestIndex.DiscoveredTest;
import org.openide.awt.ActionID;
import org.openide.awt.ActionReference;
import org.openide.awt.ActionReferences;
import org.openide.awt.StatusDisplayer;
import org.openide.cookies.LineCookie;
import org.openide.filesystems.FileObject;
import org.openide.filesystems.FileUtil;
import org.openide.loaders.DataObject;
import org.openide.text.Line;
import org.openide.util.Lookup;
import org.openide.util.NbBundle.Messages;
import org.openide.util.RequestProcessor;
import org.openide.windows.TopComponent;

/**
 * The Tests window (competitive-lens R3): the aimed project's tests
 * VISIBLE before anything runs — a tree of every declaration the
 * focused runner knows how to run (one vocabulary: {@link TestIndex}
 * scans with {@link RunFocusedTestAction}'s own patterns), double-click
 * opens the declaration, Run executes exactly that test through the
 * same trust-gated machinery as the editor gesture. Zero boot cost
 * (openAtStartup false, all work behind componentShowing), index off
 * the EDT on a named RP with newest-wins, plain rendering on every
 * label (test names are file content — external text).
 */
@TopComponent.Registration(mode = "explorer", openAtStartup = false, position = 80)
@TopComponent.Description(preferredID = "TestsExplorerTopComponent",
        persistenceType = TopComponent.PERSISTENCE_ALWAYS)
@ActionID(category = "Window", id = "org.nmox.studio.editor.testing.explorer.TestsExplorerTopComponent")
@ActionReferences({
    @ActionReference(path = "Menu/Window", position = 261),
    @ActionReference(path = "Shortcuts", name = "DA-2")
})
@TopComponent.OpenActionRegistration(displayName = "#CTL_TestsExplorerAction",
        preferredID = "TestsExplorerTopComponent")
@Messages({
    "TestsExplorerTopComponent_tooltip=Every test the focused runner can run, before anything runs",
    "TestsExplorerTopComponent_treeName=Discovered tests",
    "TestsExplorerTopComponent_refresh=Refresh",
    "TestsExplorerTopComponent_refreshName=Refresh test list",
    "TestsExplorerTopComponent_run=Run",
    "TestsExplorerTopComponent_runName=Run selected test",
    "TestsExplorerTopComponent_nothingToStop=No test run to stop",
    "TestsExplorerTopComponent_stoppedRuns={1,choice,1#Stopped {0} test run|1<Stopped {0} test runs}",
    "TestsExplorerTopComponent_stopName=Stop running test",
    "TestsExplorerTopComponent_statusName=Test discovery status",
    "TestsExplorerTopComponent_stop=Stop",
    "TestsExplorerTopComponent_aimProject=Open a project to list its tests.",
    "TestsExplorerTopComponent_scanning=Scanning {0}…",
    "TestsExplorerTopComponent_summary={1,choice,1#{0} test|1<{0} tests} in {3,choice,1#{2} file|1<{2} files}",
    "TestsExplorerTopComponent_truncated= — large project, first {0} files only",
    "TestsExplorerTopComponent_line=line {0}",
    "TestsExplorerTopComponent_couldNotOpen=Could not open {0}: {1}",
    "TestsExplorerTopComponent_selectTest=Select a test to run it.",
    "TestsExplorerTopComponent_noRunner=No runner for {0} ({1})",
    "CTL_TestsExplorerAction=Tests",
    "CTL_TestsExplorerTopComponent=Tests"
})
public final class TestsExplorerTopComponent extends TopComponent {

    private static final RequestProcessor RP =
            new RequestProcessor("nmox-tests-index", 1, true);

    private final TestIndex index = new TestIndex();
    private final DefaultMutableTreeNode rootNode =
            new DefaultMutableTreeNode("Tests");
    private final DefaultTreeModel model = new DefaultTreeModel(rootNode);
    private final JTree tree = new JTree(model);
    private final JLabel status = new JLabel(" ");
    private final JButton openFolder = org.nmox.studio.core.util.OpenFolderButton.hidden();
    private final ProjectAim.Listener aimListener =
            () -> java.awt.EventQueue.invokeLater(this::aimChanged);
    private volatile long refreshSeq;

    public TestsExplorerTopComponent() {
        setName(Bundle.CTL_TestsExplorerTopComponent());
        setToolTipText(Bundle.TestsExplorerTopComponent_tooltip());
        setLayout(new BorderLayout());

        // test names are FILE CONTENT — a name spelled <html><img src>
        // must paint as characters, never render (the v1.306.0 law; the
        // one spelling since v2.70.0's JTree gate)
        tree.setCellRenderer(org.nmox.studio.core.util.PlainTables.plain(new DefaultTreeCellRenderer()));
        tree.setRootVisible(false);
        tree.setShowsRootHandles(true);
        tree.getAccessibleContext().setAccessibleName(Bundle.TestsExplorerTopComponent_treeName());

        JToolBar bar = new JToolBar();
        bar.setFloatable(false);
        JButton refresh = new JButton(Bundle.TestsExplorerTopComponent_refresh());
        refresh.addActionListener(e -> refreshAsync());
        refresh.getAccessibleContext().setAccessibleName(Bundle.TestsExplorerTopComponent_refreshName());
        JButton run = new JButton(Bundle.TestsExplorerTopComponent_run());
        run.addActionListener(e -> runSelected());
        run.getAccessibleContext().setAccessibleName(Bundle.TestsExplorerTopComponent_runName());
        // the window's own Stop (v2.73.0): enabled while a focused-test run
        // is live (the lane joined the ■ in v2.70.0; this stops ONLY test
        // runs, the toolbar ■ stops everything), following LiveRuns while
        // the window shows
        stop.addActionListener(e -> {
            int stopped = TestRunsStop.stopAll();
            StatusDisplayer.getDefault().setStatusText(org.nmox.studio.core.util.PlainStatus.text(stopped == 0
                    ? Bundle.TestsExplorerTopComponent_nothingToStop()
                    : Bundle.TestsExplorerTopComponent_stoppedRuns(String.valueOf(stopped), stopped)));
        });
        stop.getAccessibleContext().setAccessibleName(Bundle.TestsExplorerTopComponent_stopName());
        stop.setEnabled(false);
        bar.add(refresh);
        bar.add(run);
        bar.add(stop);
        add(bar, BorderLayout.NORTH);
        add(new JScrollPane(tree), BorderLayout.CENTER);
        status.getAccessibleContext().setAccessibleName(Bundle.TestsExplorerTopComponent_statusName());
        javax.swing.JPanel south = new javax.swing.JPanel(new BorderLayout());
        south.add(status, BorderLayout.CENTER);
        south.add(openFolder, BorderLayout.LINE_END);
        add(south, BorderLayout.SOUTH);

        tree.addMouseListener(new java.awt.event.MouseAdapter() {
            @Override
            public void mouseClicked(java.awt.event.MouseEvent e) {
                if (e.getClickCount() == 2) {
                    openSelected();
                }
            }
        });
        tree.registerKeyboardAction(e -> openSelected(),
                javax.swing.KeyStroke.getKeyStroke("ENTER"),
                javax.swing.JComponent.WHEN_ANCESTOR_OF_FOCUSED_COMPONENT);
    }

    @Override
    protected void componentShowing() {
        ProjectAim aim = Lookup.getDefault().lookup(ProjectAim.class);
        if (aim != null) {
            aim.addListener(aimListener);
        }
        LiveRuns.addListener(runsListener);
        followRuns();
        refreshAsync();
    }

    @Override
    protected void componentHidden() {
        ProjectAim aim = Lookup.getDefault().lookup(ProjectAim.class);
        if (aim != null) {
            aim.removeListener(aimListener);
        }
        LiveRuns.removeListener(runsListener);
    }

    private final JButton stop = new JButton(Bundle.TestsExplorerTopComponent_stop());

    /** Any-thread listener: the Stop follows the test runs on the EDT. */
    private final Runnable runsListener = () -> javax.swing.SwingUtilities.invokeLater(this::followRuns);

    private void followRuns() {
        stop.setEnabled(TestRunsStop.anyLive());
    }

    private void aimChanged() {
        if (isShowing()) {
            refreshAsync();
        }
    }

    private void refreshAsync() {
        ProjectAim aim = Lookup.getDefault().lookup(ProjectAim.class);
        File dir = aim == null ? null : aim.projectDir();
        org.nmox.studio.core.util.OpenFolderButton.show(openFolder, dir == null);
        if (dir == null) {
            rootNode.removeAllChildren();
            model.reload();
            status.setText(Bundle.TestsExplorerTopComponent_aimProject());
            return;
        }
        long seq = ++refreshSeq;
        status.setText(Bundle.TestsExplorerTopComponent_scanning(dir.getName()));
        RP.post(() -> {
            Map<Path, List<DiscoveredTest>> found = index.refresh(dir.toPath(),
                    TestsExplorerTopComponent::mimeOf, v -> seq != refreshSeq);
            boolean truncated = index.wasTruncated();
            if (seq != refreshSeq) {
                return; // a newer aim or refresh superseded this walk
            }
            java.awt.EventQueue.invokeLater(() -> apply(dir.toPath(), found, truncated));
        });
    }

    private void apply(Path root, Map<Path, List<DiscoveredTest>> found,
            boolean truncated) {
        rootNode.removeAllChildren();
        int tests = 0;
        for (Map.Entry<Path, List<DiscoveredTest>> e : found.entrySet()) {
            String rel;
            try {
                rel = root.relativize(e.getKey()).toString()
                        .replace(File.separatorChar, '/');
            } catch (IllegalArgumentException ex) {
                rel = e.getKey().getFileName().toString();
            }
            DefaultMutableTreeNode fileNode = new DefaultMutableTreeNode(rel);
            for (DiscoveredTest t : e.getValue()) {
                fileNode.add(new TestNode(t));
                tests++;
            }
            rootNode.add(fileNode);
        }
        model.reload();
        for (int i = 0; i < tree.getRowCount() && i < 40; i++) {
            tree.expandRow(i);
        }
        status.setText(PlainText.plain(Bundle.TestsExplorerTopComponent_summary(
                String.valueOf(tests), tests, String.valueOf(found.size()), found.size())
                + (truncated
                ? Bundle.TestsExplorerTopComponent_truncated(String.valueOf(TestIndex.MAX_FILES))
                : "")));
    }

    /** A leaf that shows the test's NAME, not the record's toString —
     *  the walk's first find: DiscoveredTest[name=…] painted verbatim. */
    private static final class TestNode extends DefaultMutableTreeNode {

        TestNode(DiscoveredTest t) {
            super(t);
        }

        @Override
        public String toString() {
            DiscoveredTest t = (DiscoveredTest) getUserObject();
            return t.name() + "  \u00b7 " + Bundle.TestsExplorerTopComponent_line(String.valueOf(t.line()));
        }
    }

    private DiscoveredTest selectedTest() {
        TreePath path = tree.getSelectionPath();
        Object last = path == null ? null : path.getLastPathComponent();
        Object user = last instanceof DefaultMutableTreeNode n
                ? n.getUserObject() : null;
        return user instanceof DiscoveredTest t ? t : null;
    }

    private void openSelected() {
        DiscoveredTest t = selectedTest();
        if (t == null) {
            return;
        }
        try {
            FileObject fo = FileUtil.toFileObject(
                    FileUtil.normalizeFile(t.file().toFile()));
            LineCookie lc = fo == null ? null
                    : DataObject.find(fo).getLookup().lookup(LineCookie.class);
            if (lc != null) {
                lc.getLineSet().getCurrent(Math.max(0, t.line() - 1))
                        .show(Line.ShowOpenType.OPEN, Line.ShowVisibilityType.FOCUS);
            }
        } catch (Exception ex) {
            StatusDisplayer.getDefault().setStatusText(
                    Bundle.TestsExplorerTopComponent_couldNotOpen(String.valueOf(t.file().getFileName()), ex.getMessage()));
        }
    }

    private void runSelected() {
        DiscoveredTest t = selectedTest();
        if (t == null) {
            StatusDisplayer.getDefault().setStatusText(
                    Bundle.TestsExplorerTopComponent_selectTest());
            return;
        }
        String mime = mimeOf(t.file());
        // the ONE execution path both surfaces share: command assembly,
        // the trust gate, and the spawn all live in the action
        boolean dispatched = RunFocusedTestAction.runDiscovered(
                t.file().toFile(), mime, t.name(), t.line());
        if (!dispatched) {
            StatusDisplayer.getDefault().setStatusText(
                    Bundle.TestsExplorerTopComponent_noRunner(t.name(), mime));
        }
    }

    static String mimeOf(Path file) {
        FileObject fo = FileUtil.toFileObject(
                FileUtil.normalizeFile(file.toFile()));
        return fo == null ? null : fo.getMIMEType();
    }
}
