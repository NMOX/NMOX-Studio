package org.nmox.studio.rack.blockstudio;

import org.nmox.studio.core.util.AskedIn;
import org.nmox.studio.core.util.PlainText;
import org.nmox.studio.core.util.PlainTables;
import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.datatransfer.StringSelection;
import java.awt.event.ActionEvent;
import java.awt.event.KeyEvent;
import java.io.File;
import java.io.IOException;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.List;
import javax.swing.AbstractAction;
import javax.swing.BorderFactory;
import javax.swing.DefaultListCellRenderer;
import javax.swing.JButton;
import javax.swing.JEditorPane;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JSplitPane;
import javax.swing.JTextField;
import javax.swing.KeyStroke;
import javax.swing.SwingUtilities;
import javax.swing.Timer;
import javax.swing.TransferHandler;
import org.json.JSONObject;
import org.netbeans.api.settings.ConvertAsProperties;
import org.nmox.studio.rack.model.Rack;
import org.nmox.studio.rack.service.RackService;
import org.openide.DialogDescriptor;
import org.openide.DialogDisplayer;
import org.openide.NotifyDescriptor;
import org.openide.awt.ActionID;
import org.openide.awt.ActionReference;
import org.openide.text.CloneableEditorSupport;
import org.openide.util.NbBundle;
import org.openide.util.RequestProcessor;
import org.openide.windows.TopComponent;

/**
 * Block Studio: compose a web component from interlocking pieces, watch
 * the real code appear beside them, and click either side to see the
 * mapping — the canvas is the controller, the code pane the truthful
 * projection ({@link BlockCodegen} keeps a per-block character range).
 *
 * <p>House laws held: nothing happens at boot (all work rides
 * componentShowing), file IO on a named RequestProcessor, atomic writes
 * ({@link BlockIO}), listener add/remove symmetric across open/close,
 * the generated-file write is never-clobber, and every control carries
 * an accessible name. ⌘Z undoes structural edits via JSON snapshots.
 */
@ConvertAsProperties(dtd = "-//org.nmox.studio.rack.blockstudio//BlockStudio//EN", autostore = false)
@TopComponent.Description(
        preferredID = "BlockStudioTopComponent",
        persistenceType = TopComponent.PERSISTENCE_ALWAYS)
@TopComponent.Registration(mode = "editor", openAtStartup = false, position = 76)
@ActionID(category = "Window", id = "org.nmox.studio.rack.blockstudio.BlockStudioTopComponent")
@org.openide.awt.ActionReferences({
    @ActionReference(path = "Menu/Window", position = 257),
    // The chord rides Shortcuts/ for the binding; the Window-menu
    // accelerator comes from the Keymaps shadow in ui/layer.xml (rack
    // windows host their shadows there — the v1.38.1/debt-28 split).
    // WindowShortcutsTest pins chord, label and shadow together.
    @ActionReference(path = "Shortcuts", name = "DA-5")
})
@TopComponent.OpenActionRegistration(
        displayName = "#CTL_BlockStudioAction",
        preferredID = "BlockStudioTopComponent")
@NbBundle.Messages({
    "CTL_BlockStudioAction=Block Studio",
    "CTL_BlockStudioTopComponent=Block Studio",
    "HINT_BlockStudioTopComponent=Compose web components from interlocking pieces",
    "BlockStudioTopComponent_paletteName=Block palette",
    "BlockStudioTopComponent_codePaneName=Generated component code",
    "BlockStudioTopComponent_undo=Undo",
    "BlockStudioTopComponent_undoName=Undo block edit",
    "BlockStudioTopComponent_openComponent=Open Component…",
    "BlockStudioTopComponent_openComponentName=Open Component",
    "BlockStudioTopComponent_saveComponent=Save Component",
    "BlockStudioTopComponent_saveComponentName=Save component to project",
    "BlockStudioTopComponent_saveComponentTooltip=Writes src/components/<tag>.js into the open project — refuses files Block Studio did not generate",
    "BlockStudioTopComponent_saveAll=Save All",
    "BlockStudioTopComponent_saveAllName=Save all components",
    "BlockStudioTopComponent_saveAllTooltip=Writes every valid component in this workspace to src/components/ — invalid components sit out, foreign files are refused",
    "BlockStudioTopComponent_preview=Preview",
    "BlockStudioTopComponent_previewName=Toggle live preview",
    "BlockStudioTopComponent_previewTooltip=Serves the component on localhost (in-memory, refresh after edits) and opens the browser; Stop deregisters the serving",
    "BlockStudioTopComponent_comboName=Component switcher",
    "BlockStudioTopComponent_comboTooltip=The workspace's components — switching saves first and starts a fresh undo history",
    "BlockStudioTopComponent_addComponentName=New component",
    "BlockStudioTopComponent_addComponentTooltip=Adds a fresh component to this workspace",
    "BlockStudioTopComponent_removeComponentName=Delete component",
    "BlockStudioTopComponent_removeComponentTooltip=Removes the current component from the workspace (asks first; a saved src/components file is untouched)",
    "BlockStudioTopComponent_statusName=Block Studio status",
    "BlockStudioTopComponent_piecesBorder=Pieces",
    "BlockStudioTopComponent_canvasBorder=Canvas",
    "BlockStudioTopComponent_codeBorder=Generated code — click a piece to locate it",
    "BlockStudioTopComponent_aimToCompose=Open a project to start composing",
    "# {0} - the name the unreadable bytes were copied to",
    "BlockStudioTopComponent_keptCopyAs= (kept a copy as {0})",
    "# {0} - the workspace file's name",
    "BlockStudioTopComponent_conflicted={0} has unresolved merge conflicts — resolve them in git; Block Studio won’t write it until then",
    "# {0} - the workspace file's name; {1} - the piece kind this version does not know, as the file spells it",
    "BlockStudioTopComponent_newerFormat={0} was written by a newer NMOX Studio (it uses a {1} piece this version does not have) — Block Studio leaves it untouched and won’t write it",
    "# {0} - the workspace file's name",
    "BlockStudioTopComponent_unreadable={0} could not be read — Block Studio won’t write over it",
    "# {0} - the workspace file's name",
    "BlockStudioTopComponent_unrescued={0} is not a workspace this version can read and no copy of it could be kept — Block Studio won’t write over it",
    "BlockStudioTopComponent_readFailed=Could not read {0}: {1}{2}",
    "BlockStudioTopComponent_saveFailed=Save failed: {0}",
    "# {0} - project name",
    "# {1} - why",
    "BlockStudioTopComponent_editNotSaved=Your last edit in Block Studio for {0} was not saved: {1}",
    "# {0} - project name",
    "# {1} - file name",
    "BlockStudioTopComponent_editNotSavedChanged=Your last edit in Block Studio for {0} was not saved, because {1} changed on disk",
    "# {0} - the workspace file's name",
    "BlockStudioTopComponent_externalEditWins={0} changed on disk (a pull, a checkout or another tool), so Block Studio read it again \u2014 your latest edit was not written over it",
    "# {0} - the workspace file's name; {1} - the file's format number; {2} - the format this build writes",
    "BlockStudioTopComponent_newerVersion={0} was saved by a newer NMOX Studio (format {1}; this one writes {2}) \u2014 Block Studio leaves it untouched and won\u2019t write it",
    "BlockStudioTopComponent_reloaded=Reloaded — {0} changed on disk",
    "BlockStudioTopComponent_nothingToPreview=Fix the blocks first — nothing valid to preview",
    "BlockStudioTopComponent_stopPreview=Stop Preview",
    "BlockStudioTopComponent_previewing=Previewing at {0} — refresh the browser after edits",
    "BlockStudioTopComponent_previewFailed=Preview failed to start: {0}",
    "BlockStudioTopComponent_previewStopped=Preview stopped",
    "# {0} - the workspace file's name",
    "BlockStudioTopComponent_stillReading=Block Studio is still reading {0} — nothing was done. Do it again in a moment.",
    "BlockStudioTopComponent_left=The project or its components changed in the meantime — nothing was changed. Do it again.",
    "BlockStudioTopComponent_aimFirst=Open a project first",
    "BlockStudioTopComponent_removeConfirm=Remove component <{0}> from this workspace? A saved src/components/{0}.js file is not touched.",
    "BlockStudioTopComponent_removeTitle=Delete Component",
    "BlockStudioTopComponent_jumpedTo=Jumped to <{0}>",
    "BlockStudioTopComponent_nothingToUndo=Nothing to undo",
    "BlockStudioTopComponent_componentSuffix= · component {0}/{1}",
    "BlockStudioTopComponent_generatedStatus={0} → {1}.js{2}",
    "BlockStudioTopComponent_paramFieldName={0} {1}",
    "BlockStudioTopComponent_invalidTag=\"{0}\" is not a valid custom-element tag — lowercase with a dash, e.g. my-widget",
    "BlockStudioTopComponent_tagTaken=Another component is already <{0}>",
    "BlockStudioTopComponent_renamedTo=Renamed to <{0}>{1}",
    "BlockStudioTopComponent_refsFollow= — {0} reference(s) in sibling components follow",
    "# {0} - component tag",
    "# {1} - the folder the link leads to",
    "BlockStudioTopComponent_savedThroughLink=Saved src/components/{0}.js — the folder is a link to {1}",
    "BlockStudioTopComponent_savedComponent=Saved src/components/{0}.js",
    "BlockStudioTopComponent_refusedComponent=Refused: src/components/{0}.js was not generated by Block Studio",
    "BlockStudioTopComponent_foreignFile=src/components/{0}.js exists but was not generated by Block Studio — it will not be overwritten. Rename your component or move the file.",
    "# {0} - the folder the link leads to",
    "BlockStudioTopComponent_linkedSuffix= · the folder is a link to {0}",
    "BlockStudioTopComponent_savedCountOne=Saved {0} component",
    "BlockStudioTopComponent_savedCountMany=Saved {0} components",
    "BlockStudioTopComponent_refusedSuffix= · refused {0} (foreign: {1})",
    "BlockStudioTopComponent_skippedSuffix= · {0} invalid skipped",
    "BlockStudioTopComponent_writeFailedSuffix= · write failed: {0}",
    "BlockStudioTopComponent_openTitle=Open Component",
    "BlockStudioTopComponent_openFilter=Block Studio components (*.js)",
    "BlockStudioTopComponent_notAComponent=Not a Block Studio component: {0}",
    "BlockStudioTopComponent_notInDialect={0} is not in the Block Studio dialect — {1}. Only files generated by Block Studio (or edited within its shapes) can be opened as blocks.",
    "BlockStudioTopComponent_openFailed=Open failed: {0}",
    "BlockStudioTopComponent_opened=Opened {0} — {1}{2}",
    "BlockStudioTopComponent_replacedSuffix= (replaced <{0}>)",
    "BlockStudioTopComponent_newComponentSuffix= (new component)",
    "BlockStudioTopComponent_pieceOne={0} piece",
    "BlockStudioTopComponent_pieceMany={0} pieces"
})
public final class BlockStudioTopComponent extends TopComponent {

    private static final RequestProcessor RP = new RequestProcessor("Block Studio", 1);

    /** Test seam: block until every queued IO-lane task has run. */
    static void drainIoLane() {
        RP.post(() -> { }).waitFinished();
    }

    /** Test seam: the canvas's current doc (EDT-confined in production). */
    BlockDoc currentDoc() {
        return canvasDoc();
    }

    /** Test seam: the loaded workspace (EDT-confined in production). */
    BlockWorkspace currentWorkspace() {
        return workspace;
    }

    /** Test seam: the undo stack's depth (the patch-boundary law). */
    int undoDepth() {
        return undo.size();
    }
    private static final int DEBOUNCE_MS = 150;
    private static final int UNDO_CAP = 100;

    private final BlockCanvas canvas;

    private BlockDoc canvasDoc() {
        return canvas.doc();
    }
    private final JEditorPane codePane = org.nmox.studio.core.util.TextDirection.keepLeftToRight(new JEditorPane());
    private final JLabel status = new JLabel(" ");
    private final Deque<String> undo = new ArrayDeque<>();
    private final Timer regen = new Timer(DEBOUNCE_MS, e -> regenerate());
    private final Timer saver = new Timer(800, e -> persist());
    private final Rack.Listener rackListener = new Rack.Listener() {
        @Override
        public void projectChanged() {
            SwingUtilities.invokeLater(BlockStudioTopComponent.this::loadForAim);
        }
    };

    private final org.nmox.studio.core.util.SelfWriteTracker selfWrites =
            new org.nmox.studio.core.util.SelfWriteTracker();
    private BlockFilePulse pulse;
    private final BlockPreviewServer preview;
    private javax.swing.JButton previewBtn;
    /** Test seam: headless tests keep the platform browser shut. */
    boolean openBrowser = true;

    private File projectDir;
    private volatile BlockCodegen.Result lastResult;
    /** EDT-built snapshot of every valid component's code, tag → code;
     *  the preview's HTTP thread reads this, never the live docs. */
    private volatile java.util.Map<String, String> libraryCache = java.util.Map.of();
    private boolean loading;
    /** Newest wins: a load that was overtaken lands nowhere. EDT-confined. */
    private int loadSeq;
    /** An edit was made while the file was being read again; the read replaces it, and that is said. */
    private boolean editDuringLoad;
    private boolean shownOnce;
    /** Test seam: the file chosen, where there is no screen to choose it on. */
    java.util.function.Supplier<File> chosenForTest;

    // ---- multi-component workspace (v4) ----
    private BlockWorkspace workspace;
    private final javax.swing.JComboBox<String> componentCombo = new javax.swing.JComboBox<>();
    /** True while code (not the user) is rebuilding the combo's items. */
    private boolean comboRebuilding;

    public BlockStudioTopComponent() {
        setName(Bundle.CTL_BlockStudioTopComponent());
        setToolTipText(Bundle.HINT_BlockStudioTopComponent());
        setLayout(new BorderLayout());
        regen.setRepeats(false);
        saver.setRepeats(false);

        canvas = new BlockCanvas(new BlockCanvas.Host() {
            @Override
            public void aboutToChange() {
                pushUndo();
            }

            @Override
            public void changed() {
                canvas.refresh();
                regen.restart();
                saver.restart();
            }

            @Override
            public void selected(Block block) {
                highlight(block);
            }

            @Override
            public void editParams(Block block) {
                editParamsDialog(block);
            }

            @Override
            public void left() {
                refuse(Bundle.BlockStudioTopComponent_left());
            }

            @Override
            public boolean openComponentWithTag(String tag) {
                return jumpToComponent(tag);
            }
        });

        // palette: every kind but the root, draggable by name
        JList<BlockKind> palette = new JList<>(java.util.Arrays.stream(BlockKind.values())
                .filter(k -> k != BlockKind.COMPONENT).toArray(BlockKind[]::new));
        palette.getAccessibleContext().setAccessibleName(Bundle.BlockStudioTopComponent_paletteName());
        if (!java.awt.GraphicsEnvironment.isHeadless()) {
            // setDragEnabled needs a real toolkit; headless tests
            // instantiate the studio without one (the house idiom)
            palette.setDragEnabled(true);
        }
        palette.setTransferHandler(new TransferHandler() {
            @Override
            public int getSourceActions(javax.swing.JComponent c) {
                return COPY;
            }

            @Override
            protected java.awt.datatransfer.Transferable createTransferable(javax.swing.JComponent c) {
                BlockKind kind = palette.getSelectedValue();
                return kind == null ? null : new StringSelection(kind.name());
            }
        });
        palette.setCellRenderer(new DefaultListCellRenderer() {
            @Override
            public Component getListCellRendererComponent(JList<?> list, Object value,
                    int index, boolean selected, boolean focus) {
                JLabel l = PlainTables.plain((JLabel) super.getListCellRendererComponent(
                        list, value, index, selected, focus));
                BlockKind k = (BlockKind) value;
                l.setText(PlainText.plain(BlockText.of(k)));
                l.setIcon(new javax.swing.Icon() {
                    @Override
                    public void paintIcon(Component c, java.awt.Graphics g, int x, int y) {
                        g.setColor(BlockCanvas.fill(k.category()));
                        g.fillRoundRect(x, y, 12, 12, 4, 4);
                    }

                    @Override
                    public int getIconWidth() {
                        return 14;
                    }

                    @Override
                    public int getIconHeight() {
                        return 12;
                    }
                });
                return l;
            }
        });

        codePane.setEditable(false);
        BlockRangeLight.prepare(codePane);
        codePane.setEditorKit(CloneableEditorSupport.getEditorKit("text/javascript"));
        codePane.getAccessibleContext().setAccessibleName(Bundle.BlockStudioTopComponent_codePaneName());

        JButton undoBtn = new JButton(new AbstractAction(Bundle.BlockStudioTopComponent_undo()) {
            @Override
            public void actionPerformed(ActionEvent e) {
                popUndo();
            }
        });
        undoBtn.getAccessibleContext().setAccessibleName(Bundle.BlockStudioTopComponent_undoName());
        JButton openBtn = new JButton(new AbstractAction(Bundle.BlockStudioTopComponent_openComponent()) {
            @Override
            public void actionPerformed(java.awt.event.ActionEvent e) {
                openComponent();
            }
        });
        openBtn.getAccessibleContext().setAccessibleName(Bundle.BlockStudioTopComponent_openComponentName());
        JButton saveBtn = new JButton(new AbstractAction(Bundle.BlockStudioTopComponent_saveComponent()) {
            @Override
            public void actionPerformed(ActionEvent e) {
                saveComponent();
            }
        });
        saveBtn.getAccessibleContext().setAccessibleName(Bundle.BlockStudioTopComponent_saveComponentName());
        saveBtn.setToolTipText(Bundle.BlockStudioTopComponent_saveComponentTooltip());
        JButton saveAllBtn = new JButton(new AbstractAction(Bundle.BlockStudioTopComponent_saveAll()) {
            @Override
            public void actionPerformed(ActionEvent e) {
                saveAllComponents();
            }
        });
        saveAllBtn.getAccessibleContext().setAccessibleName(Bundle.BlockStudioTopComponent_saveAllName());
        saveAllBtn.setToolTipText(Bundle.BlockStudioTopComponent_saveAllTooltip());

        preview = new BlockPreviewServer(
                () -> {
                    // live tag, but never an unvalidated one: mid-edit an
                    // illegal tag would land raw inside the harness's JS
                    // string literal — degrade to the last generated tag
                    BlockDoc d = canvas.doc();
                    String live = d == null ? "" : d.root().param("tag");
                    if (BlockCodegen.validTag(live)) {
                        return live;
                    }
                    BlockCodegen.Result r = lastResult;
                    return r != null ? BlockParser.tagOf(r.code()) : "my-widget";
                },
                () -> {
                    BlockCodegen.Result r = lastResult;
                    return r == null ? "// fix the blocks first" : r.code();
                },
                // the composition loop (v5): the request thread must NOT
                // walk the live EDT-mutable docs (CME / torn generation —
                // the v1.89.0 review's find); it reads the volatile
                // snapshot regenerate() rebuilds on the EDT after every
                // debounced edit, same staleness contract as lastResult
                () -> libraryCache);
        previewBtn = new JButton(new AbstractAction(Bundle.BlockStudioTopComponent_preview()) {
            @Override
            public void actionPerformed(ActionEvent e) {
                togglePreview();
            }
        });
        previewBtn.getAccessibleContext().setAccessibleName(Bundle.BlockStudioTopComponent_previewName());
        previewBtn.setToolTipText(Bundle.BlockStudioTopComponent_previewTooltip());

        componentCombo.getAccessibleContext().setAccessibleName(Bundle.BlockStudioTopComponent_comboName());
        componentCombo.setToolTipText(Bundle.BlockStudioTopComponent_comboTooltip());
        componentCombo.addActionListener(e -> {
            if (!comboRebuilding && workspace != null) {
                int picked = componentCombo.getSelectedIndex();
                if (picked >= 0 && picked != workspace.active()) {
                    switchToComponent(picked);
                }
            }
        });
        JButton addComponentBtn = new JButton(new AbstractAction("+") {
            @Override
            public void actionPerformed(ActionEvent e) {
                addComponent();
            }
        });
        addComponentBtn.getAccessibleContext().setAccessibleName(Bundle.BlockStudioTopComponent_addComponentName());
        addComponentBtn.setToolTipText(Bundle.BlockStudioTopComponent_addComponentTooltip());
        JButton removeComponentBtn = new JButton(new AbstractAction("−") {
            @Override
            public void actionPerformed(ActionEvent e) {
                removeComponent();
            }
        });
        removeComponentBtn.getAccessibleContext().setAccessibleName(Bundle.BlockStudioTopComponent_removeComponentName());
        removeComponentBtn.setToolTipText(Bundle.BlockStudioTopComponent_removeComponentTooltip());

        JPanel toolbar = new JPanel(new FlowLayout(FlowLayout.LEADING, 8, 4));
        toolbar.add(componentCombo);
        toolbar.add(addComponentBtn);
        toolbar.add(removeComponentBtn);
        toolbar.add(undoBtn);
        toolbar.add(openBtn);
        toolbar.add(saveBtn);
        toolbar.add(saveAllBtn);
        toolbar.add(previewBtn);
        toolbar.add(status);
        status.getAccessibleContext().setAccessibleName(Bundle.BlockStudioTopComponent_statusName());

        JScrollPane paletteScroll = new JScrollPane(palette);
        paletteScroll.setBorder(BorderFactory.createTitledBorder(Bundle.BlockStudioTopComponent_piecesBorder()));
        paletteScroll.setPreferredSize(new Dimension(Math.max(150, paletteScroll.getPreferredSize().width), 100));
        JScrollPane canvasScroll = new JScrollPane(canvas);
        canvasScroll.setBorder(BorderFactory.createTitledBorder(Bundle.BlockStudioTopComponent_canvasBorder()));
        JScrollPane codeScroll = new JScrollPane(codePane);
        codeScroll.setBorder(BorderFactory.createTitledBorder(Bundle.BlockStudioTopComponent_codeBorder()));

        JSplitPane right = org.nmox.studio.core.util.TextDirection.sidesFollowReader(new JSplitPane(JSplitPane.HORIZONTAL_SPLIT, canvasScroll, codeScroll));
        right.setResizeWeight(0.45);
        JSplitPane main = org.nmox.studio.core.util.TextDirection.sidesFollowReader(new JSplitPane(JSplitPane.HORIZONTAL_SPLIT, paletteScroll, right));
        main.setResizeWeight(0);
        add(toolbar, BorderLayout.NORTH);
        add(main, BorderLayout.CENTER);

        // menu-shortcut mask needs a real toolkit; headless tests skip
        // the binding (the button and popUndo() still cover the path)
        int shortcutMask = java.awt.GraphicsEnvironment.isHeadless()
                ? KeyEvent.CTRL_DOWN_MASK
                : java.awt.Toolkit.getDefaultToolkit().getMenuShortcutKeyMaskEx();
        getInputMap(WHEN_ANCESTOR_OF_FOCUSED_COMPONENT).put(
                KeyStroke.getKeyStroke(KeyEvent.VK_Z, shortcutMask), "block-undo");
        getActionMap().put("block-undo", new AbstractAction() {
            @Override
            public void actionPerformed(ActionEvent e) {
                popUndo();
            }
        });
    }

    // ---- lifecycle (symmetry: add in opened, remove in closed) ----

    @Override
    public void componentOpened() {
        RackService.getDefault().getRack().addListener(rackListener);
    }

    /** v1.235.0: the aim is this window's ambient selection (ledger 29). */
    private final org.nmox.studio.core.util.AimFollower aimFollower =
            new org.nmox.studio.core.util.AimFollower(n ->
                    setActivatedNodes(new org.openide.nodes.Node[]{n}));

    @Override
    protected void componentHidden() {
        aimFollower.hidden();
    }

    @Override
    public void componentClosed() {
        aimFollower.closed();
        closed = true;
        // an edit is saved 0.8 s after it was made: what still waits is
        // written before the window is gone, as in the other studios
        // (bounded; the lane writes one small file)
        if (saver.isRunning() || unsaved) {
            saver.stop();
            persist();
            try {
                RP.post(() -> { }).waitFinished(5_000);
            } catch (InterruptedException ex) {
                Thread.currentThread().interrupt();
            }
        }
        RackService.getDefault().getRack().removeListener(rackListener);
        stopPulse();
        stopPreview();
        // reopen must reload: while closed the rack listener is gone, so
        // any re-aim was missed and the pulse is stopped — the inverted-
        // lifecycle class the v1.36 review fixed in Infra Designer
        shownOnce = false;
    }

    @Override
    protected void componentShowing() {
        aimFollower.showing();
        closed = false;
        if (!shownOnce) {
            shownOnce = true;
            loadForAim();
        }
    }

    // ---- load/save (IO on RP, apply on EDT) ----

    private void loadForAim() {
        loadForAim(null);
    }

    /**
     * Loads the aimed workspace; {@code note}, when given, is what the status
     * line says once the load has landed — said after the regenerate that
     * would otherwise paint over it (a sentence set before the load was gone
     * the moment the reloaded component drew its own status).
     */
    private void loadForAim(String note) {
        if (closed) {
            return; // the next opening reads; a question from before the close must not start a watcher
        }
        // the OLD aim's debounced save must land before the doc is swapped
        // (the v1.35.1 API Studio law: force-save old, then load new)
        File dir = RackService.getDefault().getRack().getProjectDir();
        if (saver.isRunning() || unsaved) {
            saver.stop();
            persist();
            if (unsaved && dir != null && dir.equals(projectDir)) {
                // the disk refused an edit that is on the canvas and nowhere
                // else: reading the file took it away without a word
                // (3.24.23). It was tried again just now
                restartPulse(dir);
                return;
            }
        }
        int seq = ++loadSeq;
        if (dir == null || !dir.equals(projectDir)) {
            // the folder is the new one from here on: the old project's
            // components leave with it, or Save writes them into this one
            if (editDuringLoad) {
                // made while the old project's file was being read again; that read lands nowhere now
                sayNotSavedOver(projectDir);
            }
            workspace = null;
            unsaved = false;
            editDuringLoad = false;
            undo.clear();
            canvas.setDoc(null);
            refreshComponentCombo();
        }
        projectDir = dir;
        restartPulse(dir);
        stopPreview(); // a re-aim serves the OLD component — never lie
        // never let Preview or ⌘I serve the previous aim's snapshot while
        // (or after) the new doc loads
        lastResult = null;
        org.nmox.studio.rack.blockstudio.search.BlockSearchProvider.clear();
        if (dir == null) {
            lockedReason = null;
            loading = false;
            codePane.setText("");
            setStatus(Bundle.BlockStudioTopComponent_aimToCompose());
            return;
        }
        loading = true;
        RP.post(() -> {
            // the stamp BEFORE the read: the bytes this session has now seen,
            // and the only ones a save may go over (3.4); a change landing
            // during the read stays foreign and the pulse reloads again
            File wsFile = BlockIO.workspaceFile(dir);
            long seenMtime = wsFile.isFile() ? wsFile.lastModified() : -1;
            long seenSize = wsFile.isFile() ? wsFile.length() : -1;
            BlockIO.Loaded result = BlockIO.loadForStudio(dir);
            selfWrites.noteSync(seenMtime, seenSize);
            BlockWorkspace ws = result.workspace();
            if (ws != null) {
                // the open component is this person's, not the file's (3.4)
                BlockActiveMemory.apply(dir, ws);
            }
            SwingUtilities.invokeLater(() -> {
                if (seq != loadSeq) {
                    return; // a newer load is on the lane behind this one
                }
                if (unsaved) {
                    // the save in front of this read was refused: what it
                    // would have written stays on the canvas
                    editDuringLoad = false;
                    loading = false;
                    String refusal = statusText();
                    regenerate(); // the code for Preview and the search went when the read began
                    setStatus(refusal);
                    return;
                }
                boolean editLost = editDuringLoad || saver.isRunning();
                editDuringLoad = false;
                if (editLost && closed) {
                    sayNotSavedOver(dir); // nobody reads the status line of a window that is gone
                }
                saver.stop();
                lockedReason = result.lockedReason();
                if (ws != null && workspace != null && result.note() == null
                        && workspace.toJson().similar(ws.toJson())) {
                    // the file was touched and says what is here: the pieces
                    // stay, and with them the undo and a question that is open
                    loading = false;
                    regenerate();
                    if (note != null) {
                        setStatus(note);
                    }
                    return;
                }
                undo.clear();
                workspace = ws;
                canvas.setDoc(ws == null ? null : ws.activeDoc());
                refreshComponentCombo();
                loading = false;
                if (ws == null) {
                    // read-only: nothing is on the canvas to edit, and the
                    // status line says why and what the way out is
                    codePane.setText("");
                    setStatus(lockedReason);
                    return;
                }
                regenerate();
                String say = result.note() != null ? result.note()
                        : editLost ? Bundle.BlockStudioTopComponent_externalEditWins(BlockIO.WORKSPACE_FILE) : note;
                if (say != null) {
                    setStatus(say);
                }
            });
        });
    }

    /**
     * Why this project's workspace may not be written, or null (3.4). Set
     * when the file holds git's unresolved merge conflict, pieces from a
     * newer NMOX Studio, bytes that could not be read, or a broken file no
     * copy of could be kept; every save path refuses while it is set, and
     * the file pulse reloads the studio the moment the file changes on disk.
     * EDT-confined.
     */
    private String lockedReason;

    /** Test seam: why the workspace is read-only, or null. */
    String lockedReason() {
        return lockedReason;
    }

    /** What a gesture with no workspace says: that it is being read, the lock's reason, else aim first. */
    private String noWorkspaceReason() {
        if (loading) {
            return Bundle.BlockStudioTopComponent_stillReading(BlockIO.WORKSPACE_FILE);
        }
        return lockedReason != null ? lockedReason : Bundle.BlockStudioTopComponent_aimFirst();
    }

    /** Says why a gesture did nothing, here and where the end of a load does not paint over it. */
    private void refuse(String why) {
        setStatus(why);
        org.nmox.studio.rack.service.SpokenRefusal.say(why);
    }

    /** True when the components are not the ones {@code asked} was taken over; that is said. */
    private boolean left(AskedIn<BlockWorkspace> asked) {
        return asked.left(workspace, () -> refuse(Bundle.BlockStudioTopComponent_left()));
    }

    void persist() {
        File dir = projectDir;
        BlockWorkspace ws = workspace;
        if (lockedReason != null && dir != null) {
            setStatus(lockedReason);
            return;
        }
        if (loading) {
            editDuringLoad = ws != null;
            return;
        }
        if (dir == null || ws == null) {
            return;
        }
        JSONObject json = ws.toJson();
        String openTag = ws.activeDoc().root().param("tag");
        RP.post(() -> {
            File target = BlockIO.workspaceFile(dir);
            // asked on the lane immediately before the write (3.4): the lock
            // is decided at LOAD, and a pull with the studio open changes the
            // file after that — a save over it would replace the teammate's
            // components (or git's conflict) with this session's
            if (selfWrites.beforeWrite(target, org.nmox.studio.core.util.BoundedReads.DEFAULT_MAX_BYTES)
                    != org.nmox.studio.core.util.SelfWriteTracker.OnDisk.OURS) {
                SwingUtilities.invokeLater(() -> readAgainOverPendingEdits(dir));
                return;
            }
            try {
                org.nmox.studio.core.util.AtomicFiles.writeString(
                        target.toPath(), json.toString(2) + "\n");
                // stamp our own write so the pulse can tell it from a
                // foreign edit (the v1.35 self-write-discrimination law)
                selfWrites.noteSync(BlockIO.workspaceFile(dir));
                BlockActiveMemory.remember(dir, openTag);
                SwingUtilities.invokeLater(() -> saveEnded(ws, false));
            } catch (IOException ex) {
                String why = ex.getMessage() == null ? ex.getClass().getSimpleName() : ex.getMessage();
                SwingUtilities.invokeLater(() -> {
                    saveEnded(ws, true);
                    if (dir.equals(projectDir)) {
                        setStatus(Bundle.BlockStudioTopComponent_saveFailed(why));
                    }
                    // the window may show another project by now, and its load paints over the label
                    org.nmox.studio.rack.service.SpokenRefusal.say(
                            Bundle.BlockStudioTopComponent_editNotSaved(dir.getName(), why));
                });
            }
        });
    }

    /** The last save of the components on the canvas was refused by the disk, so the file does not hold them. EDT. */
    private volatile boolean unsaved;

    /** The window was closed and not shown again. EDT. */
    private volatile boolean closed;

    /** Notes how a save ended, unless the components it was of have left the canvas. EDT. */
    private void saveEnded(BlockWorkspace of, boolean refusedByTheDisk) {
        if (of == workspace) {
            unsaved = refusedByTheDisk;
        }
    }

    // ---- external-edit pulse (the studio law v1 deferred) ----

    private void restartPulse(File dir) {
        stopPulse();
        if (dir == null) {
            return;
        }
        pulse = new BlockFilePulse(BlockIO.workspaceFile(dir), this::onWorkspaceFileChanged);
        pulse.start(BlockFilePulse.DEFAULT_INTERVAL_MS);
    }

    private void stopPulse() {
        if (pulse != null) {
            pulse.stop();
            pulse = null;
        }
    }

    /**
     * Pulse-thread callback for a {@code .nmoxblocks.json} stamp change.
     * Our own atomic saves are stamped and ignored; a foreign edit
     * reloads the canvas — unless a debounced in-studio save is still
     * pending, in which case the studio's newer intent wins and the
     * override is said out loud instead of silently clobbering either
     * side. Package-private: tests drive it deterministically.
     */
    void onWorkspaceFileChanged(long mtime, long size) {
        if (!selfWrites.isForeign(mtime, size)) {
            return;
        }
        // lane-ordered re-check: our write+stamp pair rides RP, so a pulse
        // tick that lands BETWEEN the atomic move and the stamp classifies
        // our own save as foreign — by the time this posted task runs, any
        // in-flight save has stamped, and a re-stat tells the truth
        RP.post(() -> {
            File dir = projectDir;
            if (dir != null) {
                File f = BlockIO.workspaceFile(dir);
                if (f.isFile() && !selfWrites.isForeign(f.lastModified(), f.length())) {
                    return;
                }
            }
            onForeignEdit();
        });
    }

    private void onForeignEdit() {
        SwingUtilities.invokeLater(() -> {
            if (loading) {
                // a save met the same change first, and the read it asked
                // for is behind this question on the lane, so it sees what
                // changed. Reading once more said "Reloaded" over the
                // sentence that an edit was not written
                return;
            }
            // two guards on purpose: this branch cancels the pending save
            // outright, and persist()'s beforeWrite refuses one that got
            // here anyway (loadForAim force-saves). Either alone keeps the
            // file — measured: removing this branch alone left every test
            // green; removing it AND persist's check failed
            // foreignEditCancelsThePendingSave by name (3.4)
            if (saver.isRunning()) {
                readAgainOverPendingEdits(projectDir);
                return;
            }
            loadForAim(Bundle.BlockStudioTopComponent_reloaded(BlockIO.WORKSPACE_FILE));
        });
    }

    /**
     * The file on disk is not the one this session read, and an edit here
     * was waiting to be saved over it (3.4). Until the review the pending
     * save WON — "overridden by newer studio edits" — and replaced a pull's
     * components, or git's conflict, with one person's. The file wins now:
     * the pending save is cancelled, the workspace is read again (a conflict
     * binds read-only there), and the loss of the unsaved edit is said. EDT.
     */
    void readAgainOverPendingEdits(File dir) {
        if (dir == null) {
            return;
        }
        if (!dir.equals(projectDir)) {
            sayNotSavedOver(dir); // the aim moved: the new aim's load already owns the canvas
            return;
        }
        saver.stop(); // nothing of this session's is written over the file
        unsaved = false;
        if (closed) {
            // the last save of a window that is gone: nobody reads its
            // status line, and the next opening reads the file (3.24.23)
            sayNotSavedOver(dir);
            return;
        }
        loadForAim(Bundle.BlockStudioTopComponent_externalEditWins(BlockIO.WORKSPACE_FILE));
    }

    /** Says that an edit of a project that is no longer shown was given up for what is on disk. */
    private static void sayNotSavedOver(File dir) {
        org.nmox.studio.rack.service.SpokenRefusal.say(
                Bundle.BlockStudioTopComponent_editNotSavedChanged(dir.getName(), BlockIO.WORKSPACE_FILE));
    }

    // ---- live preview (v1.80.0): in-memory serve + registry truth ----

    private void togglePreview() {
        if (preview.running()) {
            stopPreview();
            return;
        }
        if (lastResult == null) {
            setStatus(Bundle.BlockStudioTopComponent_nothingToPreview());
            return;
        }
        try {
            String url = preview.start();
            org.nmox.studio.rack.service.ServingRegistry.getDefault().register(
                    new org.nmox.studio.rack.service.ServingRegistry.Serving(
                            "block-preview", "BLOCK PREVIEW", url,
                            org.nmox.studio.rack.service.ServingRegistry.Kind.WEB, projectDir));
            previewBtn.setText(Bundle.BlockStudioTopComponent_stopPreview());
            setStatus(Bundle.BlockStudioTopComponent_previewing(url));
            if (openBrowser) {
                try {
                    org.openide.awt.HtmlBrowser.URLDisplayer.getDefault()
                            .showURL(java.net.URI.create(url).toURL());
                } catch (RuntimeException | java.net.MalformedURLException browserless) {
                    // headless / no browser configured: the URL is on the status line
                }
            }
        } catch (IOException ex) {
            setStatus(Bundle.BlockStudioTopComponent_previewFailed(ex.getMessage()));
        }
    }

    void stopPreview() {
        if (preview.running()) {
            preview.stop();
            org.nmox.studio.rack.service.ServingRegistry.getDefault().deregister("block-preview");
            if (previewBtn != null) {
                previewBtn.setText(Bundle.BlockStudioTopComponent_preview());
            }
            setStatus(Bundle.BlockStudioTopComponent_previewStopped());
        }
    }

    // ---- multi-component workspace (v4) ----

    /**
     * Switches the canvas to another component. A switch is a patch
     * boundary (the v1.50 law): pending edits force-save first and the
     * undo history starts fresh — ⌘Z must never peel a different
     * component's edits onto this one.
     */
    void switchToComponent(int index) {
        if (workspace == null || !workspace.setActive(index)) {
            return;
        }
        // pending edits in the component being left are saved — a switch is a
        // patch boundary — but a switch alone writes nothing: which component
        // is open is this person's, not the file's (3.4), and rewriting the
        // committed file on every switch is what made two people conflict
        if (saver.isRunning()) {
            saver.stop();
            persist();
        }
        File dir = projectDir;
        String openTag = workspace.activeDoc().root().param("tag");
        RP.post(() -> BlockActiveMemory.remember(dir, openTag));
        undo.clear();
        canvas.setDoc(workspace.activeDoc());
        refreshComponentCombo();
        regenerate();
    }

    void addComponent() {
        if (workspace == null || loading) {
            refuse(noWorkspaceReason());
            return;
        }
        BlockDoc fresh = workspace.add();
        undo.clear();
        canvas.setDoc(fresh);
        refreshComponentCombo();
        regenerate();
        saver.restart();
    }

    private void removeComponent() {
        if (workspace == null || loading) {
            refuse(noWorkspaceReason());
            return;
        }
        AskedIn<BlockWorkspace> asked = AskedIn.reading(workspace);
        BlockDoc shown = workspace.activeDoc();
        String tag = shown.root().param("tag");
        NotifyDescriptor.Confirmation confirm = new NotifyDescriptor.Confirmation(
                org.nmox.studio.core.util.PlainDialogs.plain(Bundle.BlockStudioTopComponent_removeConfirm(tag), "Message"),
                Bundle.BlockStudioTopComponent_removeTitle(), NotifyDescriptor.OK_CANCEL_OPTION);
        if (DialogDisplayer.getDefault().notify(confirm) != NotifyDescriptor.OK_OPTION || left(asked)) {
            return;
        }
        workspace.remove(workspace.components().indexOf(shown));
        undo.clear();
        canvas.setDoc(workspace.activeDoc());
        refreshComponentCombo();
        regenerate();
        saver.restart();
    }

    /**
     * Navigation (v1.94.0): jump to the sibling component whose root tag
     * matches. A jump rides {@link #switchToComponent} so it is a patch
     * boundary like any switch. The ACTIVE component's own tag is not a
     * jump (double-click keeps meaning edit-params there), and an
     * unknown tag reports false so the gesture falls through.
     * Package-private: tests drive it directly.
     */
    boolean jumpToComponent(String tag) {
        if (workspace == null || tag == null) {
            return false;
        }
        int at = workspace.indexOfTag(tag);
        if (at < 0 || at == workspace.active()) {
            return false;
        }
        switchToComponent(at);
        setStatus(Bundle.BlockStudioTopComponent_jumpedTo(tag));
        return true;
    }

    /** Rebuilds the switcher's items from the workspace's tags. */
    private void refreshComponentCombo() {
        comboRebuilding = true;
        try {
            componentCombo.removeAllItems();
            if (workspace != null) {
                for (String tag : workspace.tags()) {
                    componentCombo.addItem("<" + tag + ">");
                }
                componentCombo.setSelectedIndex(workspace.active());
            }
            componentCombo.setEnabled(workspace != null);
        } finally {
            comboRebuilding = false;
        }
    }

    // ---- undo (JSON snapshots) ----

    private void pushUndo() {
        BlockDoc doc = canvas.doc();
        if (doc != null) {
            if (undo.size() >= UNDO_CAP) {
                undo.removeLast();
            }
            undo.push(doc.toJson().toString());
        }
    }

    private void popUndo() {
        if (undo.isEmpty()) {
            setStatus(Bundle.BlockStudioTopComponent_nothingToUndo());
            return;
        }
        BlockDoc restored = BlockDoc.fromJson(new JSONObject(undo.pop()));
        if (workspace != null) {
            // the workspace holds the doc the canvas edits — an undo
            // restore must swap the active slot too, or the next persist
            // would write the un-undone doc back to disk
            workspace.replaceActive(restored);
        }
        canvas.setDoc(restored);
        regen.restart();
        saver.restart();
    }

    // ---- code pane: the projection + the mapping ----

    private void regenerate() {
        BlockDoc doc = canvas.doc();
        if (doc == null) {
            return;
        }
        rebuildLibraryCache();
        List<String> problems = BlockCodegen.validate(doc);
        if (!problems.isEmpty()) {
            lastResult = null;
            // an invalid ACTIVE component must not keep advertising the
            // previous component's tag in ⌘I (the v1.89.0 review's find)
            org.nmox.studio.rack.blockstudio.search.BlockSearchProvider.clear();
            StringBuilder sb = new StringBuilder("// Fix these to generate:\n");
            problems.forEach(p -> sb.append("//  - ").append(p).append('\n'));
            codePane.setText(sb.toString());
            setStatus(problems.get(0));
            return;
        }
        lastResult = BlockCodegen.generate(doc);
        codePane.setText(lastResult.code());
        codePane.setCaretPosition(0);
        String suffix = workspace != null && workspace.components().size() > 1
                ? Bundle.BlockStudioTopComponent_componentSuffix(String.valueOf(workspace.active() + 1), String.valueOf(workspace.components().size()))
                : "";
        setStatus(Bundle.BlockStudioTopComponent_generatedStatus(pieces(doc.preorder().size()), doc.root().param("tag"), suffix));
        // a tag rename (F2 on the root) must rename the switcher row too
        if (workspace != null) {
            String label = "<" + doc.root().param("tag") + ">";
            int at = workspace.active();
            if (at < componentCombo.getItemCount()
                    && !label.equals(componentCombo.getItemAt(at))) {
                refreshComponentCombo();
            }
        }
        org.nmox.studio.rack.blockstudio.search.BlockSearchProvider
                .publish(doc.root().param("tag"), doc.preorder().size());
        highlight(canvas.selectedId() == null ? null : doc.find(canvas.selectedId()));
    }

    /**
     * Rebuilds the preview's library snapshot from every valid
     * component — EDT only, so the HTTP thread never touches live docs.
     * Package-private: tests pin the snapshot identity contract.
     */
    void rebuildLibraryCache() {
        java.util.Map<String, String> lib = new java.util.LinkedHashMap<>();
        BlockWorkspace ws = workspace;
        if (ws != null) {
            for (BlockDoc d : ws.components()) {
                if (BlockCodegen.validate(d).isEmpty()) {
                    lib.put(d.root().param("tag"), BlockCodegen.generate(d).code());
                }
            }
        }
        libraryCache = java.util.Collections.unmodifiableMap(lib);
    }

    /** Test seam: what the preview's HTTP thread reads. */
    java.util.Map<String, String> libraryCacheSnapshot() {
        return libraryCache;
    }

    /** For the tests. */
    JEditorPane codePane() {
        return codePane;
    }

    private void highlight(Block block) {
        BlockRangeLight.light(codePane, 0, 0);
        if (block == null || lastResult == null) {
            return;
        }
        int[] range = lastResult.ranges().get(block.id());
        // SET_ATTR/STYLE render inside their parent's open tag and record
        // no range of their own — walk up to the nearest ranged ancestor
        // so clicking them still lights the right lines
        Block cursor = block;
        while (range == null && cursor != null) {
            BlockDoc doc = canvas.doc();
            cursor = doc == null ? null : doc.parentOf(cursor.id());
            if (cursor != null) {
                range = lastResult.ranges().get(cursor.id());
            }
        }
        if (range == null) {
            return;
        }
        int end = Math.min(range[1], codePane.getDocument().getLength());
        if (range[0] <= end) { // a stale range during a rebuild tick: the next regenerate lights again
            BlockRangeLight.light(codePane, range[0], end);
            codePane.setCaretPosition(range[0]);
        }
    }

    // ---- params ----

    private void editParamsDialog(Block block) {
        AskedIn<BlockWorkspace> asked = AskedIn.reading(workspace);
        JPanel form = new JPanel(new java.awt.GridLayout(0, 2, 8, 4));
        java.util.Map<String, JTextField> fields = new java.util.LinkedHashMap<>();
        for (BlockKind.Param p : block.kind().params()) {
            form.add(new JLabel(PlainText.plain(p.key())));
            JTextField field = org.nmox.studio.core.util.TextDirection.followsReader(new JTextField(block.param(p.key()), 18));
            field.getAccessibleContext().setAccessibleName(Bundle.BlockStudioTopComponent_paramFieldName(BlockText.of(block.kind()), p.key()));
            fields.put(p.key(), field);
            form.add(field);
        }
        DialogDescriptor dd = new DialogDescriptor(form, BlockText.of(block.kind()));
        if (DialogDisplayer.getDefault().notify(dd) == NotifyDescriptor.OK_OPTION && !left(asked)) {
            // The ROOT's tag is the component's IDENTITY, not an ordinary
            // param: sibling components reference it by name (the v1.85
            // composition), so its edit routes through the workspace's
            // rename seam, which follows every reference and refuses
            // invalid or colliding tags outright (v1.268.0 — the bare
            // setParam path silently orphaned composed usages and let two
            // components collide on one tag, which throws in the preview
            // harness's double customElements.define).
            if (workspace != null && block == canvas.doc().root()
                    && fields.containsKey("tag")
                    && !fields.get("tag").getText().trim()
                            .equals(block.param("tag"))) {
                BlockWorkspace.Rename r =
                        workspace.renameActive(fields.get("tag").getText());
                switch (r.outcome()) {
                    case INVALID -> {
                        setStatus(Bundle.BlockStudioTopComponent_invalidTag(fields.get("tag").getText().trim()));
                        return;
                    }
                    case TAKEN -> {
                        setStatus(Bundle.BlockStudioTopComponent_tagTaken(fields.get("tag").getText().trim()));
                        return;
                    }
                    case RENAMED -> {
                        // a cross-component edit is a patch boundary, the
                        // v1.84 switch law: the per-doc undo cannot restore
                        // sibling references, so it must not pretend to
                        undo.clear();
                        refreshComponentCombo();
                        setStatus(Bundle.BlockStudioTopComponent_renamedTo(block.param("tag"),
                                r.refsUpdated() > 0
                                        ? Bundle.BlockStudioTopComponent_refsFollow(String.valueOf(r.refsUpdated()))
                                        : ""));
                    }
                    case NO_CHANGE -> {
                        // fall through to the generic apply (a no-op here)
                    }
                }
                canvas.refresh();
                regen.restart();
                saver.restart();
                return;
            }
            pushUndo();
            fields.forEach((k, f) -> block.setParam(k, f.getText().trim()));
            canvas.refresh();
            regen.restart();
            saver.restart();
        }
    }

    // ---- save to project ----

    private void saveComponent() {
        BlockDoc doc = canvas.doc();
        File dir = projectDir;
        if (doc == null || dir == null || loading) {
            refuse(noWorkspaceReason());
            return;
        }
        List<String> problems = BlockCodegen.validate(doc);
        if (!problems.isEmpty()) {
            setStatus(problems.get(0));
            return;
        }
        String tag = doc.root().param("tag");
        String code = BlockCodegen.generate(doc).code();
        RP.post(() -> {
            String message;
            try {
                boolean ok = BlockIO.writeComponent(dir, tag, code);
                java.nio.file.Path linked = ok ? BlockIO.behindALink(dir, tag) : null;
                message = linked != null ? Bundle.BlockStudioTopComponent_savedThroughLink(tag, linked) : ok
                        ? Bundle.BlockStudioTopComponent_savedComponent(tag)
                        : Bundle.BlockStudioTopComponent_refusedComponent(tag);
                if (!ok) {
                    DialogDisplayer.getDefault().notifyLater(new NotifyDescriptor.Message(
                            org.nmox.studio.core.util.PlainDialogs.plain(Bundle.BlockStudioTopComponent_foreignFile(tag), "Message"), NotifyDescriptor.WARNING_MESSAGE));
                }
            } catch (IOException ex) {
                message = Bundle.BlockStudioTopComponent_saveFailed(ex.getMessage());
            }
            String finalMessage = message;
            SwingUtilities.invokeLater(() -> setStatus(finalMessage));
        });
    }

    /**
     * Save All (v1.88.0): every valid component in the workspace goes to
     * src/components/ through the same never-clobber write as Save
     * Component; invalid components sit the pass out and foreign files
     * refuse — the status line counts each outcome honestly.
     * Package-private: tests drive it without the button.
     */
    void saveAllComponents() {
        BlockWorkspace ws = workspace;
        File dir = projectDir;
        if (ws == null || dir == null || loading) {
            refuse(noWorkspaceReason());
            return;
        }
        java.util.List<String[]> jobs = new java.util.ArrayList<>();
        int invalid = 0;
        for (BlockDoc d : ws.components()) {
            if (BlockCodegen.validate(d).isEmpty()) {
                jobs.add(new String[]{d.root().param("tag"), BlockCodegen.generate(d).code()});
            } else {
                invalid++;
            }
        }
        int skipped = invalid;
        RP.post(() -> {
            int saved = 0;
            java.util.List<String> refused = new java.util.ArrayList<>();
            String failure = null;
            java.nio.file.Path linked = null;
            for (String[] job : jobs) {
                try {
                    if (BlockIO.writeComponent(dir, job[0], job[1])) {
                        saved++;
                        linked = BlockIO.behindALink(dir, job[0]);
                    } else {
                        refused.add(job[0]);
                    }
                } catch (IOException ex) {
                    failure = ex.getMessage();
                }
            }
            StringBuilder msg = new StringBuilder(saved == 1
                    ? Bundle.BlockStudioTopComponent_savedCountOne(String.valueOf(saved))
                    : Bundle.BlockStudioTopComponent_savedCountMany(String.valueOf(saved)));
            if (linked != null) {
                msg.append(Bundle.BlockStudioTopComponent_linkedSuffix(linked));
            }
            if (!refused.isEmpty()) {
                msg.append(Bundle.BlockStudioTopComponent_refusedSuffix(String.valueOf(refused.size()), String.join(", ", refused)));
            }
            if (skipped > 0) {
                msg.append(Bundle.BlockStudioTopComponent_skippedSuffix(String.valueOf(skipped)));
            }
            if (failure != null) {
                msg.append(Bundle.BlockStudioTopComponent_writeFailedSuffix(failure));
            }
            String finalMsg = msg.toString();
            SwingUtilities.invokeLater(() -> setStatus(finalMsg));
        });
    }

    /**
     * The reverse trip (v1.81.0): pick a Block-Studio-generated file and
     * load it back onto the canvas. Chooser on the EDT, read + parse on
     * the IO lane, doc swap back on the EDT with an undo snapshot. An
     * off-dialect file refuses with the parser's line-numbered message —
     * never a half-import.
     */
    private void openComponent() {
        File dir = projectDir;
        if (dir == null || workspace == null || loading) {
            refuse(noWorkspaceReason());
            return;
        }
        AskedIn<BlockWorkspace> asked = AskedIn.reading(workspace);
        File components = new File(dir, "src/components");
        File picked = chosenForTest != null ? chosenForTest.get()
                : new org.openide.filesystems.FileChooserBuilder(BlockStudioTopComponent.class)
                .setTitle(Bundle.BlockStudioTopComponent_openTitle())
                .setDefaultWorkingDirectory(components.isDirectory() ? components : dir)
                .setFileFilter(new javax.swing.filechooser.FileNameExtensionFilter(
                        Bundle.BlockStudioTopComponent_openFilter(), "js"))
                .setFilesOnly(true)
                .showOpenDialog();
        if (picked == null || left(asked)) {
            return;
        }
        RP.post(() -> {
            try {
                String code = org.nmox.studio.core.util.BoundedReads.read(picked.toPath());
                BlockDoc parsed = BlockParser.parse(code);
                // a parseable file can still fail generation (hand-edited
                // exprs); refuse BEFORE touching the canvas, not after
                List<String> problems = BlockCodegen.validate(parsed);
                if (!problems.isEmpty()) {
                    throw new BlockParser.ParseException(problems.get(0));
                }
                SwingUtilities.invokeLater(() -> {
                    if (!left(asked)) { // and again: the file was read in between
                        importParsed(parsed, picked.getName());
                    }
                });
            } catch (BlockParser.ParseException ex) {
                SwingUtilities.invokeLater(() -> {
                    setStatus(Bundle.BlockStudioTopComponent_notAComponent(ex.getMessage()));
                    DialogDisplayer.getDefault().notifyLater(new NotifyDescriptor.Message(
                            org.nmox.studio.core.util.PlainDialogs.plain(Bundle.BlockStudioTopComponent_notInDialect(picked.getName(), ex.getMessage()), "Message"),
                            NotifyDescriptor.WARNING_MESSAGE));
                });
            } catch (IOException | RuntimeException ex) {
                SwingUtilities.invokeLater(() ->
                        setStatus(Bundle.BlockStudioTopComponent_openFailed(ex.getMessage())));
            }
        });
    }

    /**
     * Lands a parsed component in the workspace (v4): a component whose
     * tag already exists is replaced in place (its undo snapshot taken
     * first); a new tag joins as a new component. Either way the import
     * becomes the active component. Package-private: tests drive it
     * without the file chooser.
     */
    void importParsed(BlockDoc parsed, String sourceName) {
        if (workspace == null || loading) {
            refuse(noWorkspaceReason());
            return;
        }
        String tag = parsed.root().param("tag");
        int existing = workspace.indexOfTag(tag);
        if (existing >= 0) {
            workspace.setActive(existing);
            undo.clear();
            pushUndoOf(workspace.activeDoc());
            workspace.replaceActive(parsed);
        } else {
            workspace.add();
            workspace.replaceActive(parsed);
            undo.clear();
        }
        canvas.setDoc(parsed);
        refreshComponentCombo();
        regenerate();
        persist();
        setStatus(Bundle.BlockStudioTopComponent_opened(sourceName, pieces(parsed.preorder().size()),
                existing >= 0 ? Bundle.BlockStudioTopComponent_replacedSuffix(tag) : Bundle.BlockStudioTopComponent_newComponentSuffix()));
    }

    private void pushUndoOf(BlockDoc doc) {
        if (doc != null) {
            if (undo.size() >= UNDO_CAP) {
                undo.removeLast();
            }
            undo.push(doc.toJson().toString());
        }
    }

    /** "1 piece", "2 pieces" — the first-show sweep read "1 pieces" on a fresh canvas (v2.85.0). */
    static String pieces(int n) {
        return n == 1 ? Bundle.BlockStudioTopComponent_pieceOne(String.valueOf(n)) : Bundle.BlockStudioTopComponent_pieceMany(String.valueOf(n));
    }

    private void setStatus(String s) {
        status.setText(PlainText.plain(s));
    }

    /** Test seam: what the status line says (EDT). */
    String statusText() {
        return status.getText().strip();
    }

    // ---- @ConvertAsProperties plumbing ----

    void writeProperties(java.util.Properties p) {
        p.setProperty("version", "1.0");
    }

    void readProperties(java.util.Properties p) {
    }
}
