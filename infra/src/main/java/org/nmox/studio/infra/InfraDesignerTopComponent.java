package org.nmox.studio.infra;

import org.nmox.studio.core.util.PlainText;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Font;
import java.awt.Point;
import java.io.File;
import java.util.List;
import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JLabel;
import javax.swing.JMenuItem;
import org.openide.DialogDescriptor;
import org.openide.DialogDisplayer;
import org.openide.NotifyDescriptor;
import javax.swing.JPasswordField;
import javax.swing.JPopupMenu;
import javax.swing.JScrollPane;
import javax.swing.JTextArea;
import javax.swing.JToolBar;
import javax.swing.SwingUtilities;
import javax.swing.Timer;
import org.netbeans.api.settings.ConvertAsProperties;
import org.nmox.studio.infra.api.DeployPlanner;
import org.nmox.studio.infra.api.DigitalOceanClient;
import org.nmox.studio.infra.api.DoRequest;
import org.nmox.studio.infra.model.GraphIO;
import org.nmox.studio.infra.model.InfraGraph;
import org.nmox.studio.infra.model.InfraGraph.InfraNode;
import org.nmox.studio.infra.ui.FlowCanvas;
import org.nmox.studio.infra.ui.InfraPalette;
import org.nmox.studio.infra.ui.PropertyPanel;
import org.openide.awt.ActionID;
import org.openide.awt.ActionReference;
import org.openide.util.NbBundle.Messages;
import org.openide.windows.TopComponent;

/**
 * The Infra Designer: DigitalOcean's catalog as a Node-RED-style flow.
 * Drag offerings from the palette, wire relationships, watch the cost
 * meter, then hit DEPLOY - dry-run plan without a token, real API
 * calls with one. The design persists with the project, exactly like
 * the rack patch.
 */
@ConvertAsProperties(dtd = "-//org.nmox.studio.infra//InfraDesigner//EN", autostore = false)
@TopComponent.Description(preferredID = "InfraDesignerTopComponent",
        persistenceType = TopComponent.PERSISTENCE_ALWAYS)
        // v2.118.0, David's call after the coherence pass measured the
        // first launch: a project that deploys nowhere opened the Infra Designer.
        // The window is one ⌥⌘ chord, one Welcome link and one Window-menu
        // row away — discovery keeps three surfaces, and the tab strip stops
        // being one of them. Only a userdir with no saved layout is affected;
        // an existing install keeps the layout it has (ledger 96a).
@TopComponent.Registration(mode = "editor", openAtStartup = false, position = 300)
@ActionID(category = "Window", id = "org.nmox.studio.infra.InfraDesignerTopComponent")
@org.openide.awt.ActionReferences({
    @ActionReference(path = "Menu/Window", position = 260),
    // Cmd+Alt (DA-) — the studio row lives in the one digit family no
    // shipped module claims. The old chord opened a platform window
    // instead of this one: ⇧⌘9 worked, but the studio row must be one family. Keymaps-profile
    // registrations beat Shortcuts-folder ones, so a layer-only audit
    // misses these; WindowShortcutsTest pins the reserved list.
    @ActionReference(path = "Shortcuts", name = "DA-9")
})
@TopComponent.OpenActionRegistration(displayName = "#CTL_InfraAction",
        preferredID = "InfraDesignerTopComponent")
@Messages({
    "CTL_InfraAction=Infra Designer",
    "CTL_InfraTopComponent=Infra Designer",
    "HINT_InfraTopComponent=Drag-and-drop DigitalOcean infrastructure designer",
    // toolbar
    "InfraDesigner_syncButton=Sync from cloud",
    "InfraDesigner_refreshButton=Refresh",
    "InfraDesigner_destroyStackButton=Destroy stack…",
    "InfraDesigner_deployButton=DEPLOY",
    "InfraDesigner_tokensButton=Tokens…",
    "InfraDesigner_tokensTooltip=Set API tokens: DigitalOcean / Hetzner Cloud / Cloudflare "
        + "(or export DIGITALOCEAN_TOKEN / HCLOUD_TOKEN / CLOUDFLARE_API_TOKEN)",
    "InfraDesigner_refreshTooltip=Ask the cloud whether every deployed node still exists — deletions show as drifted",
    "InfraDesigner_destroyStackTooltip=Tear down every deployed resource in reverse dependency order",
    "InfraDesigner_zoomOutTooltip=Zoom out",
    "InfraDesigner_fitButton=Fit",
    "InfraDesigner_fitTooltip=Fit the whole design in view",
    "InfraDesigner_zoomInTooltip=Zoom in",
    "InfraDesigner_deployTooltip=Create everything in this design via each node's cloud API",
    "InfraDesigner_tokenLabelTooltip=DigitalOcean / Hetzner / Cloudflare",
    "InfraDesigner_syncTooltip=Import existing cloud resources as live nodes — {0}",
    "InfraDesigner_syncTooltipNoTokens=no tokens set (use Tokens…)",
    "InfraDesigner_syncTooltipList=syncs: {0}",
    "InfraDesigner_cloudsConnected={0}/3 clouds",
    "InfraDesigner_noTokens=no tokens (dry-run)",
    "InfraDesigner_costLabel=≈ ${0}/mo",
    // the token dialog
    "InfraDesigner_tokenFieldName={0} API token",
    "InfraDesigner_tokenRowSet={0}  (token set)",
    "InfraDesigner_tokenRowAbsent={0}  (no token)",
    "InfraDesigner_tokensDialogTitle=Cloud API tokens (stored in the OS keychain; blank = keep current)",
    // wiring
    "InfraDesigner_wireAlreadyWired=already wired",
    "InfraDesigner_wireRuleRefused={0} doesn''t wire into {1} — a wire reads \"serves\"",
    "InfraDesigner_wireRefused=Wire refused: {0}",
    // deploy
    "InfraDesigner_nothingToDeploy=Nothing to deploy - the design is empty or all live.",
    "InfraDesigner_planSkip=SKIP",
    "InfraDesigner_estimatedMonthlyCost=Estimated monthly cost: ${0}",
    "InfraDesigner_missingTokens=MISSING API TOKENS: {0} — set them via the Tokens button to go live.",
    "InfraDesigner_deployLogName=Deploy log",
    "InfraDesigner_deployTitle=Deploy?",
    "InfraDesigner_dryRunTitle=Dry run (missing tokens: {0})",
    "InfraDesigner_deployOption=Deploy",
    "InfraDesigner_cancelOption=Cancel",
    "InfraDesigner_closeOption=Close",
    "InfraDesigner_deployComplete=Deploy complete - nodes are live. Log: .nmox/deploy-log",
    "InfraDesigner_deployStopped=Deploy stopped on a failure; see node status and .nmox/deploy-log.",
    // sync
    "InfraDesigner_noTokenYet=Set a cloud API token first (DigitalOcean, Hetzner, or Cloudflare).",
    "InfraDesigner_syncProgress=Syncing {0}…",
    "InfraDesigner_syncFromProvider=Syncing from {0}…",
    "InfraDesigner_syncFailed=failed ({0})",
    "InfraDesigner_syncNodeSingular=node",
    "InfraDesigner_syncNodePlural=nodes",
    "InfraDesigner_syncFinished=Cloud sync finished",
    "InfraDesigner_syncWithFailures=Sync finished with failures — {0}",
    "InfraDesigner_syncImported=Imported live resources — {0}",
    "InfraDesigner_refreshFailed=Refresh failed: {0}",
    // destroy
    "InfraDesigner_nothingToDestroy=Nothing deployed to destroy.",
    "InfraDesigner_destroyRow=• {0}  {1}",
    "InfraDesigner_destroyStackQuestionOne=Destroy 1 cloud resource, saving ~${0}/month?",
    "InfraDesigner_destroyStackQuestion=Destroy {0} cloud resources, saving ~${1}/month?",
    "InfraDesigner_destroyStackNote=Reverse dependency order. The design stays on the canvas.",
    "InfraDesigner_destroyStackTitle=Destroy stack",
    "InfraDesigner_destroyFailures={0} resource(s) could not be destroyed — check their status lines.",
    "InfraDesigner_messageName=Message",
    // the node popup
    "InfraDesigner_destroyInCloud=Destroy in cloud ({0})",
    "InfraDesigner_destroyNodeQuestion=Really destroy {0} {1} on {2}?",
    "InfraDesigner_destroyNodeTitle=Destroy resource",
    "InfraDesigner_statusDestroyed=destroyed",
    "InfraDesigner_statusDestroyFailed=destroy failed: {0}",
    "InfraDesigner_copySsh=Copy SSH command  (root@{0})",
    "InfraDesigner_copiedSsh=Copied: ssh root@{0}",
    "InfraDesigner_removeFromDesign=Remove from design",
    // the design file
    "InfraDesigner_readFailedTitle=Couldn''t read {0} — starting empty",
    "InfraDesigner_readFailedDetail=The unreadable original was kept at {0}.",
    "InfraDesigner_designReadOnly={0} could not be read — the design is read-only so nothing overwrites it",
    // 3.4: a teammate's merge left git's markers in the file; nothing is written until it is resolved
    "InfraDesigner_designConflicted={0} has unresolved merge conflicts — resolve them in git; NMOX Studio won’t write it until then",
    "InfraDesigner_designNewer={0} was written by a newer NMOX Studio — the design is read-only here so nothing it holds, and none of its links to the cloud, is lost",
    // Refresh (3.4): a 404 means "not in the account these tokens reach", not "gone"
    "InfraDesigner_notFoundTitle=Resources the cloud did not find",
    // {0} the count, {1} the node labels; the choice keeps "1 resource" singular
    "InfraDesigner_notFoundConfirm={0,choice,1#One deployed resource was|1<{0,number,0} deployed resources were} not found by the cloud account your tokens reach: {1}.",
    "InfraDesigner_notFoundAdvice=If they were deleted, forget them. If a teammate’s account holds them, keep the links — forgetting them here forgets them in the shared design. Forget them?",
    "InfraDesigner_notFoundKept=Kept the links — the design still points at resources your cloud account does not see.",
    "InfraDesigner_reloadedTitle=Reloaded {0}",
    "InfraDesigner_reloadedDetail=The file changed outside the designer — the canvas follows it.",
    "InfraDesigner_conflictTitle={0} changed on disk — Reload?",
    "InfraDesigner_conflictDetail=Click to reload; unsaved canvas edits are discarded. "
        + "They cannot be written over a version someone else wrote — the next save reloads it instead.",
    "InfraDesigner_notWrittenReloaded={0} changed on disk, so your last canvas change was not written over it — the design was reloaded as it is now; make the change again",
    "InfraDesigner_cloudLinkUnsaved={0} {1} ({2} id {3}) is not in the saved {4} and still exists in the cloud — find it there to keep or destroy it",
    "InfraDesigner_cloudLinksUnsavedTitle={0,choice,1#A cloud resource is|1<{0,number,0} cloud resources are} not saved in {1}",
    "InfraDesigner_saveFailedTitle=Couldn''t save {0}",
    "InfraDesigner_saveFailedDetail=Changes are not being persisted: {0}"
})
public final class InfraDesignerTopComponent extends TopComponent {

    private final InfraGraph graph = new InfraGraph();
    private final DigitalOceanClient client = new DigitalOceanClient();
    private final FlowCanvas canvas;
    private final PropertyPanel properties;
    private final JLabel tokenLabel = new JLabel();
    private final JLabel costLabel = new JLabel();
    private final JButton syncButton = new JButton(Bundle.InfraDesigner_syncButton());
    private final JButton refreshButton = new JButton(Bundle.InfraDesigner_refreshButton());
    private final JButton destroyStackButton = new JButton(Bundle.InfraDesigner_destroyStackButton());
    private final JButton deployButton = new JButton(Bundle.InfraDesigner_deployButton());
    private final Timer saveDebounce;
    private final InfraGraph.Listener graphListener;
    private final org.nmox.studio.core.spi.ProjectAim.Listener rackListener;
    private boolean loading;
    /** Once-per-open attach/detach of our graph + rack listeners (tested core). */
    private final ListenerLifecycle listenerLifecycle =
            new ListenerLifecycle(this::attachListeners, this::detachListeners);
    /**
     * Warn-once guard for autosave failures — reset by the next
     * success. Save-lane-thread confined: only writeSnapshot touches it.
     */
    private boolean saveFailureNotified;

    /** Off-EDT file stats for the external-edit check. */
    private static final org.openide.util.RequestProcessor RP =
            new org.openide.util.RequestProcessor("Infra Designer", 1);
    /**
     * Design writes ride their own single-throughput lane, NOT
     * {@link #RP} — RP carries multi-second cloud syncs, and a close
     * flush must never queue behind one (debt #16; the careful parts
     * are documented on the lane class).
     */
    private static final org.nmox.studio.core.util.SaveLane SAVES =
            new org.nmox.studio.core.util.SaveLane("Infra Designer saves");
    /** Discriminates our own .nmoxinfra.json writes from foreign edits. */
    private final org.nmox.studio.infra.model.DesignSync designSync =
            new org.nmox.studio.infra.model.DesignSync();
    /**
     * node id → doId as the bound design file is known to hold them: set by
     * every read and by every write that lands. The canvas's links that are
     * not in it are the ones a reload would lose (3.4). EDT-confined.
     */
    private java.util.Map<String, String> savedLinks = java.util.Map.of();
    /** Counts reads, so a write's late news never overrules a read that came after it. */
    private int loadSeq;
    /** Links to live resources a refused save could not write — held, re-applied, said. */
    private final org.nmox.studio.infra.model.PendingCloudLinks pendingLinks =
            new org.nmox.studio.infra.model.PendingCloudLinks();
    /** Deploy-log appends for links said from the EDT; never queued behind a cloud op on {@link #RP}. */
    private static final org.openide.util.RequestProcessor LOG_RP =
            new org.openide.util.RequestProcessor("Infra Designer deploy log", 1);
    /**
     * The bound {@code .nmoxinfra.json} exists and could not be read, so
     * the canvas is a stand-in and every save would replace a design
     * nobody has seen. Unlike a foreign edit there is nothing to reload
     * TO, so writes are refused out loud until the file can be read.
     */
    private boolean designReadOnly;
    /**
     * Why {@link #designReadOnly} holds (3.4): null while the file could
     * not be read (the original sentence and its title), else the one
     * sentence that says it — git's merge conflict, or a newer version.
     */
    private String readOnlyText;
    /** One refusal balloon per read-only bind, not one per debounce tick. */
    private boolean readOnlyNotified;
    /** Polls the design file's stamp while the tab is open; never runs closed. */
    private final Timer externalCheck;
    /** True while a stat is on its way to the EDT — checks never overlap. */
    private boolean externalStatInFlight;

    public InfraDesignerTopComponent() {
        setName(org.openide.util.NbBundle.getMessage(InfraDesignerTopComponent.class, "CTL_InfraTopComponent"));
        setToolTipText(org.openide.util.NbBundle.getMessage(InfraDesignerTopComponent.class, "HINT_InfraTopComponent"));
        setLayout(new BorderLayout());

        properties = new PropertyPanel(graph);
        canvas = new FlowCanvas(graph, new FlowCanvas.Callbacks() {
            @Override
            public void nodeDoubleClicked(InfraNode node) {
                properties.show(node);
            }

            @Override
            public void nodeContextMenu(InfraNode node, Point screenPoint) {
                showNodeMenu(node, screenPoint);
            }

            @Override
            public void selectionChanged(InfraNode node) {
                properties.show(node);
            }

            @Override
            public void wireRefused(InfraNode from, InfraNode to, boolean duplicate) {
                // the ghost wire vanishing silently read exactly like a
                // misdrop — say WHY it refused (v1.271.0)
                String why = duplicate
                        ? Bundle.InfraDesigner_wireAlreadyWired()
                        : Bundle.InfraDesigner_wireRuleRefused(
                                from.kind.getDisplayName(), to.kind.getDisplayName());
                org.openide.awt.StatusDisplayer.getDefault()
                        .setStatusText(Bundle.InfraDesigner_wireRefused(why));
            }
        });

        add(new InfraPalette(graph, canvas::refusedWhileLocked), BorderLayout.LINE_START);
        add(canvas, BorderLayout.CENTER);
        add(properties, BorderLayout.LINE_END);
        add(buildToolbar(), BorderLayout.NORTH);

        saveDebounce = new Timer(1000, e -> save());
        saveDebounce.setRepeats(false);
        externalCheck = new Timer(2000, e -> checkExternalEdit());
        externalCheck.setRepeats(true);
        graphListener = new InfraGraph.Listener() {
            @Override
            public void graphChanged() {
                // Capture `loading` HERE, synchronously with the change, not in
                // the deferred runnable: load() fires graphChanged while loading
                // is true but resets it in its finally BEFORE this invokeLater
                // runs, so a deferred check would miss the guard and schedule a
                // spurious save that writes .nmoxinfra.json on a plain load.
                boolean fromLoad = loading;
                SwingUtilities.invokeLater(() -> {
                    refreshCost();
                    if (!fromLoad) {
                        saveDebounce.restart();
                    }
                });
            }
        };
        rackListener = new org.nmox.studio.core.spi.ProjectAim.Listener() {
            @Override
            public void projectChanged() {
                SwingUtilities.invokeLater(InfraDesignerTopComponent.this::onProjectReaimed);
            }
        };
        // listeners attach in componentOpened (and load() runs there), so a
        // close→reopen cycle re-arms autosave/dirty-tracking and re-syncs to
        // the currently-aimed project — the ApiClientTopComponent idiom.
        // Until v1.36 they attached here and were removed for good on the
        // first close: reopened designers silently stopped saving.
        refreshToken();
        refreshCost();
    }

    /** The attach action {@link #listenerLifecycle} runs once per open. */
    private void attachListeners() {
        graph.addListener(graphListener);
        // soft dependency by lookup (ledger 30): a null provider means the
        // rack is absent (plain tests) — no project switches to follow
        org.nmox.studio.core.spi.ProjectAim aim =
                org.nmox.studio.core.spi.ProjectAim.find();
        if (aim != null) {
            aim.addListener(rackListener);
        }
    }

    /** The detach action {@link #listenerLifecycle} runs once per close. */
    private void detachListeners() {
        graph.removeListener(graphListener);
        org.nmox.studio.core.spi.ProjectAim aim =
                org.nmox.studio.core.spi.ProjectAim.find();
        if (aim != null) {
            aim.removeListener(rackListener);
        }
    }

    private JToolBar buildToolbar() {
        JToolBar bar = new JToolBar();
        bar.setFloatable(false);

        JButton token = new JButton(Bundle.InfraDesigner_tokensButton());
        token.setToolTipText(Bundle.InfraDesigner_tokensTooltip());
        token.addActionListener(e -> {
            var providers = org.nmox.studio.infra.api.CloudProvider.values();
            JPasswordField[] fields = new JPasswordField[providers.length];
            javax.swing.JPanel panel = new javax.swing.JPanel(
                    new java.awt.GridLayout(providers.length * 2, 1, 0, 2));
            for (int i = 0; i < providers.length; i++) {
                fields[i] = org.nmox.studio.core.util.TextDirection.keepLeftToRight(new JPasswordField(32));
                fields[i].getAccessibleContext().setAccessibleName(
                        Bundle.InfraDesigner_tokenFieldName(providers[i].displayName()));
                String row = providers[i].hasToken()
                        ? Bundle.InfraDesigner_tokenRowSet(providers[i].displayName())
                        : Bundle.InfraDesigner_tokenRowAbsent(providers[i].displayName());
                panel.add(new JLabel(PlainText.plain(row)));
                panel.add(fields[i]);
            }
            DialogDescriptor dd = new DialogDescriptor(panel,
                    Bundle.InfraDesigner_tokensDialogTitle());
            if (DialogDisplayer.getDefault().notify(dd) == DialogDescriptor.OK_OPTION) {
                java.util.Map<org.nmox.studio.infra.api.CloudProvider, String> entered =
                        new java.util.LinkedHashMap<>();
                for (int i = 0; i < providers.length; i++) {
                    String value = new String(fields[i].getPassword()).trim();
                    if (!value.isEmpty()) {
                        entered.put(providers[i], value);
                    }
                }
                // keychain writes may block on OS calls — off the EDT, like
                // every other keyring user in the suite
                RP.post(() -> {
                    entered.forEach(org.nmox.studio.infra.api.CloudProvider::storeToken);
                    refreshToken();
                });
            }
        });
        bar.add(token);
        tokenLabel.setBorder(new org.nmox.studio.core.util.LeadingBorder(0, 8, 0, 12));
        bar.add(tokenLabel);

        // tooltip is kept current by refreshToken(): it names the providers with tokens
        syncButton.addActionListener(e -> syncFromCloud());
        bar.add(syncButton);

        refreshButton.setToolTipText(Bundle.InfraDesigner_refreshTooltip());
        refreshButton.addActionListener(e -> refreshDrift());
        bar.add(refreshButton);

        destroyStackButton.setForeground(new Color(0xC6, 0x2B, 0x2B));
        destroyStackButton.setToolTipText(Bundle.InfraDesigner_destroyStackTooltip());
        destroyStackButton.addActionListener(e -> destroyStack());
        bar.add(destroyStackButton);

        JButton zoomOut = new JButton("−");
        zoomOut.setToolTipText(Bundle.InfraDesigner_zoomOutTooltip());
        zoomOut.addActionListener(e -> canvas.zoomOut());
        bar.add(zoomOut);

        JButton fit = new JButton(Bundle.InfraDesigner_fitButton());
        fit.setToolTipText(Bundle.InfraDesigner_fitTooltip());
        fit.addActionListener(e -> canvas.fit());
        bar.add(fit);

        JButton zoomIn = new JButton("+");
        zoomIn.setToolTipText(Bundle.InfraDesigner_zoomInTooltip());
        zoomIn.addActionListener(e -> canvas.zoomIn());
        bar.add(zoomIn);

        bar.add(javax.swing.Box.createHorizontalGlue());

        costLabel.setFont(new Font(Font.MONOSPACED, Font.BOLD, 12));
        costLabel.setForeground(new Color(0x4E, 0xC9, 0x8B));
        costLabel.setBorder(new org.nmox.studio.core.util.LeadingBorder(0, 8, 0, 12));
        bar.add(costLabel);

        // THE button, Node-RED red
        deployButton.setBackground(new Color(0xC6, 0x2B, 0x2B));
        deployButton.setForeground(Color.WHITE);
        deployButton.setOpaque(true);
        deployButton.setBorderPainted(false);
        deployButton.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 12));
        deployButton.setToolTipText(Bundle.InfraDesigner_deployTooltip());
        deployButton.addActionListener(e -> deploy());
        bar.add(deployButton);
        return bar;
    }

    /**
     * Runs a cloud worker on {@link #RP} (throughput 1 — deploys, syncs
     * and destroys are mutually exclusive by construction, so repeated
     * clicks can't interleave graph mutations and save() writes), with
     * the triggering button disabled until it finishes.
     */
    /**
     * EDT-confined: true while a cloud operation runs. While set, the
     * canvas is structurally locked (ledger 53b — a node deleted mid-plan
     * would orphan a created-and-billed resource with no id recorded), every
     * cloud-op button is disabled, and a rack re-aim DEFERS instead of
     * loading a different project's graph mid-operation.
     */
    /** A DEPTH, not a flag: the node-popup "Destroy in cloud" item has no
     *  button to grey, so it can queue a second op behind a running one —
     *  a boolean's first finally would lift the lock and re-enable every
     *  op button while that second op still runs (the day-review finding).
     *  EDT-confined like the rest of the lock state. */
    private int opsInFlight;
    private boolean pendingReaim;

    private void runExclusive(JButton trigger, Runnable work) {
        if (trigger != null) {
            trigger.setEnabled(false);
        }
        // the full lock (ledger 53b): canvas structural edits refused with a
        // painted banner, all op buttons off, re-aims deferred until done
        opsInFlight++;
        canvas.setLocked(true);
        deployButton.setEnabled(false);
        syncButton.setEnabled(false);
        destroyStackButton.setEnabled(false);
        RP.post(() -> {
            try {
                work.run();
            } finally {
                SwingUtilities.invokeLater(() -> {
                    opsInFlight--;
                    if (trigger != null) {
                        trigger.setEnabled(true);
                    }
                    if (opsInFlight == 0) {
                        canvas.setLocked(false);
                        deployButton.setEnabled(true);
                        syncButton.setEnabled(true);
                        destroyStackButton.setEnabled(true);
                        if (pendingReaim) {
                            // the aim moved while ops ran; follow it now that
                            // following can no longer tear an operation apart
                            pendingReaim = false;
                            onProjectReaimed();
                        }
                    }
                });
            }
        });
    }

    /** The live design shown in this window - read by Quick Search. */
    public InfraGraph getGraph() {
        return graph;
    }

    /**
     * Brings this window forward and jumps the canvas to the given node,
     * selecting it. The entry point Quick Search invokes after the user
     * picks a node from the search results.
     */
    public void focusNode(InfraNode node) {
        open();
        requestActive();
        canvas.selectNode(node);
        properties.show(node);
    }

    // ---- deploy ----

    private void deploy() {
        List<DoRequest> plan = DeployPlanner.plan(graph);
        if (plan.isEmpty()) {
            info(Bundle.InfraDesigner_nothingToDeploy());
            return;
        }
        StringBuilder text = new StringBuilder();
        int step = 1;
        for (DoRequest request : plan) {
            text.append(String.format("%2d. %s %s%n      %s%n", step++,
                    request.skipped() ? Bundle.InfraDesigner_planSkip() : request.method(),
                    request.skipped() ? "" : request.path(),
                    request.description()));
        }
        text.append(String.format("%n")).append(Bundle.InfraDesigner_estimatedMonthlyCost(
                org.nmox.studio.core.util.Numbers.display(graph.totalMonthlyUsd(), 2)));

        // every provider this plan touches must have a token BEFORE the
        // worker starts - failing on node 7 of 12 leaves half a deployment
        java.util.Set<org.nmox.studio.infra.api.CloudProvider> used =
                DeployPlanner.providersUsed(plan, graph);
        StringBuilder names = new StringBuilder();
        for (var provider : used) {
            if (!provider.hasToken()) {
                names.append(names.length() > 0 ? ", " : "").append(provider.displayName());
            }
        }
        if (names.length() > 0) {
            text.insert(0, Bundle.InfraDesigner_missingTokens(names) + "\n\n");
        }

        JTextArea area = org.nmox.studio.core.util.TextDirection.keepLeftToRight(new JTextArea(text.toString(), 18, 64));
        area.getAccessibleContext().setAccessibleName(Bundle.InfraDesigner_deployLogName());
        area.setEditable(false);
        area.setFont(new Font(Font.MONOSPACED, Font.PLAIN, 12));

        // live when every cloud the plan actually calls has its token - a
        // pure-Hetzner or pure-Cloudflare stack needs no DigitalOcean key
        boolean live = DeployPlanner.liveEligible(used,
                org.nmox.studio.infra.api.CloudProvider::hasToken);
        String title = live ? Bundle.InfraDesigner_deployTitle()
                : Bundle.InfraDesigner_dryRunTitle(names);
        if (live) {
            Object deploy = Bundle.InfraDesigner_deployOption();
            Object cancel = Bundle.InfraDesigner_cancelOption();
            // Cancel is the DEFAULT button (Enter/Space), so a reflexive
            // keypress on the plan-review dialog never fires a live
            // multi-resource deploy. setValue() writes only `value`, not
            // the default button — the constructor's initialValue is the
            // only seam that moves it (v1.98.0, ledger 53).
            DialogDescriptor dd = new DialogDescriptor(new JScrollPane(area), title, true,
                    new Object[]{deploy, cancel}, cancel,
                    DialogDescriptor.DEFAULT_ALIGN, null, null);
            // v2.97.0 (the l10n arc): the option is a Bundle value, not an
            // interned literal, so identity is no longer a safe comparison
            if (!deploy.equals(DialogDisplayer.getDefault().notify(dd))) {
                return;
            }
        } else {
            DialogDescriptor dd = new DialogDescriptor(new JScrollPane(area), title);
            dd.setOptions(new Object[]{Bundle.InfraDesigner_closeOption()});
            DialogDisplayer.getDefault().notify(dd);
            return;
        }
        runExclusive(deployButton, () -> {
            StringBuilder log = new StringBuilder("NMOX deploy " + java.time.LocalDateTime.now() + "\n");
            boolean ok = client.execute(plan, graph, (node, message) -> {
                if (node != null) {
                    // status updates land on the EDT, same as drift/destroy
                    SwingUtilities.invokeLater(() -> graph.setStatus(node, message));
                    log.append("  ").append(node.kind.getDisplayName())
                            .append(" ").append(node.label).append(": ").append(message).append('\n');
                }
            });
            writeDeployLog(log.toString());
            SwingUtilities.invokeLater(() -> {
                save();
                if (ok) {
                    info(Bundle.InfraDesigner_deployComplete());
                } else {
                    error(Bundle.InfraDesigner_deployStopped());
                }
            });
        });
    }

    /**
     * Provider-aware sync: every cloud with a token, sequentially, off
     * the EDT. One provider's failure never aborts the others; the
     * completion dialog reports per-provider counts honestly.
     */
    private void syncFromCloud() {
        java.util.Set<org.nmox.studio.infra.api.CloudProvider> syncing =
                org.nmox.studio.infra.api.DigitalOceanClient.providersToSync(
                        org.nmox.studio.infra.api.CloudProvider::hasToken);
        if (syncing.isEmpty()) {
            info(Bundle.InfraDesigner_noTokenYet());
            return;
        }
        runExclusive(syncButton, () -> {
            // a three-provider sync can run many seconds: a real
            // ProgressHandle in the status line, ticking per provider
            // (debt #34). No Cancellable — syncAll has no interrupt seam.
            org.netbeans.api.progress.ProgressHandle progress =
                    org.netbeans.api.progress.ProgressHandle.createHandle(
                            Bundle.InfraDesigner_syncProgress(syncing.stream()
                                    .map(org.nmox.studio.infra.api.CloudProvider::displayName)
                                    .collect(java.util.stream.Collectors.joining("/"))));
            progress.start();
            java.util.Map<org.nmox.studio.infra.api.CloudProvider,
                    org.nmox.studio.infra.api.DigitalOceanClient.SyncOutcome> outcomes;
            try {
                outcomes = client.syncAll(syncing, graph, provider -> {
                    progress.progress(Bundle.InfraDesigner_syncFromProvider(provider.displayName()));
                    SwingUtilities.invokeLater(() -> org.openide.awt.StatusDisplayer.getDefault()
                            .setStatusText(Bundle.InfraDesigner_syncFromProvider(provider.displayName())));
                });
            } finally {
                progress.finish();
            }
            SwingUtilities.invokeLater(() -> {
                canvas.fit();
                save();
                StringBuilder summary = new StringBuilder();
                boolean anyFailed = false;
                boolean firstCount = true;
                for (var entry : outcomes.entrySet()) {
                    if (summary.length() > 0) {
                        summary.append("  ·  ");
                    }
                    summary.append(entry.getKey().displayName()).append(": ");
                    var outcome = entry.getValue();
                    if (outcome.failed()) {
                        anyFailed = true;
                        summary.append(Bundle.InfraDesigner_syncFailed(outcome.error()));
                    } else {
                        summary.append(outcome.imported());
                        if (firstCount) {
                            summary.append(' ').append(outcome.imported() == 1
                                    ? Bundle.InfraDesigner_syncNodeSingular()
                                    : Bundle.InfraDesigner_syncNodePlural());
                            firstCount = false;
                        }
                    }
                }
                org.openide.awt.StatusDisplayer.getDefault()
                        .setStatusText(Bundle.InfraDesigner_syncFinished());
                if (anyFailed) {
                    error(Bundle.InfraDesigner_syncWithFailures(summary));
                } else {
                    info(Bundle.InfraDesigner_syncImported(summary));
                }
            });
        });
    }

    /** The drift check: designed vs actual, node by node. */
    private void refreshDrift() {
        runExclusive(refreshButton, () -> {
            try {
                java.util.List<InfraNode> notFound = client.refreshDrift(graph, (node, status) ->
                        SwingUtilities.invokeLater(() -> graph.setStatus(node, status)));
                SwingUtilities.invokeLater(() -> {
                    // 3.4: a 404 is "not in the account these tokens reach";
                    // the links are forgotten only when the user says so
                    if (!notFound.isEmpty() && confirm(notFoundQuestion(notFound),
                            Bundle.InfraDesigner_notFoundTitle())) {
                        forgetCloudLinks(notFound);
                    } else if (!notFound.isEmpty()) {
                        org.openide.awt.StatusDisplayer.getDefault().setStatusText(
                                org.nmox.studio.core.util.PlainStatus.text(
                                        Bundle.InfraDesigner_notFoundKept()));
                    }
                    save();
                });
            } catch (Exception ex) {
                SwingUtilities.invokeLater(() -> error(Bundle.InfraDesigner_refreshFailed(ex.getMessage())));
            }
        });
    }

    /** The Refresh question (3.4): how many, which, and what forgetting means. Pure. */
    static String notFoundQuestion(java.util.List<InfraNode> notFound) {
        java.util.List<String> labels = new java.util.ArrayList<>();
        for (InfraNode node : notFound) {
            labels.add(node.label);
        }
        return Bundle.InfraDesigner_notFoundConfirm(notFound.size(), String.join(", ", labels))
                + "\n\n" + Bundle.InfraDesigner_notFoundAdvice();
    }

    /**
     * EDT, after the user said yes: the only place a Refresh severs a link
     * to a live resource. Before 3.4 the drift check nulled every 404'd
     * {@code doId} itself, and the designer saved it.
     */
    static void forgetCloudLinks(java.util.List<InfraNode> notFound) {
        for (InfraNode node : notFound) {
            node.doId = null;
        }
    }

    /**
     * One decision, whole stack: name every deployed resource and the
     * monthly bill it carries, then tear down in reverse dependency
     * order. The design stays on the canvas, ready to deploy again.
     */
    private void destroyStack() {
        java.util.List<InfraNode> order = DeployPlanner.teardownOrder(graph);
        if (order.isEmpty()) {
            info(Bundle.InfraDesigner_nothingToDestroy());
            return;
        }
        double monthly = 0;
        StringBuilder names = new StringBuilder();
        for (InfraNode node : order) {
            monthly += node.monthlyUsd();
            names.append("  ").append(Bundle.InfraDesigner_destroyRow(
                    node.kind.getDisplayName(), node.label)).append('\n');
        }
        String money = org.nmox.studio.core.util.Numbers.display(monthly, 2);
        String question = order.size() == 1
                ? Bundle.InfraDesigner_destroyStackQuestionOne(money)
                : Bundle.InfraDesigner_destroyStackQuestion(
                        String.valueOf(order.size()), money);
        boolean go = confirm(question + "\n\n" + names + "\n"
                + Bundle.InfraDesigner_destroyStackNote(),
                Bundle.InfraDesigner_destroyStackTitle());
        if (!go) {
            return;
        }
        runExclusive(destroyStackButton, () -> {
            int failures = client.destroyAll(order, (node, status) ->
                    SwingUtilities.invokeLater(() -> graph.setStatus(node, status)));
            SwingUtilities.invokeLater(() -> {
                save();
                if (failures > 0) {
                    error(Bundle.InfraDesigner_destroyFailures(String.valueOf(failures)));
                }
            });
        });
    }

    // ---- platform dialogs (parented, keyboard-correct, consistent chrome) ----

    private void info(String message) {
        DialogDisplayer.getDefault().notify(new NotifyDescriptor.Message(
                org.nmox.studio.core.util.PlainDialogs.plain(message,
                        Bundle.InfraDesigner_messageName()), NotifyDescriptor.INFORMATION_MESSAGE));
    }

    private void error(String message) {
        DialogDisplayer.getDefault().notify(new NotifyDescriptor.Message(
                org.nmox.studio.core.util.PlainDialogs.plain(message,
                        Bundle.InfraDesigner_messageName()), NotifyDescriptor.ERROR_MESSAGE));
    }

    /**
     * A destructive confirmation whose DEFAULT button is the safe one
     * (No), so a reflexive Enter or Space never destroys a paid cloud
     * resource. {@code NotifyDescriptor.Confirmation} hard-codes
     * {@code initialValue = OK_OPTION}, and {@code setValue} writes only
     * {@code value}, not {@code defaultValue} — the only seam that moves
     * the default button is the full {@code NotifyDescriptor}
     * constructor's {@code initialValue} argument (v1.98.0, ledger 53).
     */
    private boolean confirm(String message, String title) {
        NotifyDescriptor d = new NotifyDescriptor(org.nmox.studio.core.util.PlainDialogs.plain(
                message, Bundle.InfraDesigner_messageName()), title,
                NotifyDescriptor.YES_NO_OPTION, NotifyDescriptor.WARNING_MESSAGE,
                new Object[]{NotifyDescriptor.YES_OPTION, NotifyDescriptor.NO_OPTION},
                NotifyDescriptor.NO_OPTION);
        return DialogDisplayer.getDefault().notify(d) == NotifyDescriptor.YES_OPTION;
    }

    /** Appends a deploy run to .nmox/deploy-log beside the aimed project. */
    private void writeDeployLog(String entry) {
        writeDeployLog(aimedDir(), entry);
    }

    /** Appends to {@code root}/.nmox/deploy-log; off the EDT, a courtesy that never throws. */
    private static void writeDeployLog(java.io.File root, String entry) {
        try {
            if (root == null) {
                return;
            }
            java.io.File dir = new java.io.File(root, ".nmox");
            java.nio.file.Files.createDirectories(dir.toPath());
            java.nio.file.Files.writeString(new java.io.File(dir, "deploy-log").toPath(),
                    entry + "\n", java.nio.charset.StandardCharsets.UTF_8,
                    java.nio.file.StandardOpenOption.CREATE,
                    java.nio.file.StandardOpenOption.APPEND);
        } catch (Exception ex) {
            // a log is a courtesy, never a blocker
        }
    }

    private void showNodeMenu(InfraNode node, Point screenPoint) {
        JPopupMenu menu = new JPopupMenu();
        if (node.doId != null) {
            JMenuItem destroy = new JMenuItem(Bundle.InfraDesigner_destroyInCloud(node.doId));
            destroy.addActionListener(e -> {
                if (confirm(Bundle.InfraDesigner_destroyNodeQuestion(
                        node.kind.getDisplayName(), node.label,
                        node.kind.provider().displayName()),
                        Bundle.InfraDesigner_destroyNodeTitle())) {
                    // the menu item dies with the menu, so there is no button to
                    // grey — RP's throughput 1 still serializes repeated clicks
                    runExclusive(null, () -> {
                        try {
                            client.destroy(node);
                            SwingUtilities.invokeLater(() -> {
                                graph.setStatus(node, Bundle.InfraDesigner_statusDestroyed());
                                save();
                            });
                        } catch (Exception ex) {
                            SwingUtilities.invokeLater(() ->
                                    graph.setStatus(node, Bundle.InfraDesigner_statusDestroyFailed(
                                            ex.getMessage())));
                        }
                    });
                }
            });
            menu.add(destroy);
            menu.addSeparator();
        }
        if (node.ip != null && !node.ip.isBlank()) {
            JMenuItem ssh = new JMenuItem(Bundle.InfraDesigner_copySsh(node.ip));
            ssh.addActionListener(e -> {
                java.awt.datatransfer.StringSelection sel =
                        new java.awt.datatransfer.StringSelection("ssh root@" + node.ip);
                java.awt.Toolkit.getDefaultToolkit().getSystemClipboard().setContents(sel, null);
                org.openide.awt.StatusDisplayer.getDefault()
                        .setStatusText(Bundle.InfraDesigner_copiedSsh(node.ip));
            });
            menu.add(ssh);
            menu.addSeparator();
        }
        // the drag's wire, as a choice from the legal targets (3.4) — the
        // keyboard's W reaches the same, and so does this row
        JMenuItem wire = new JMenuItem(org.nmox.studio.core.util.PlainText.plain(FlowCanvas.wireToLabel()));
        wire.addActionListener(e -> canvas.wireFrom(node));
        menu.add(wire);
        JMenuItem remove = new JMenuItem(Bundle.InfraDesigner_removeFromDesign());
        remove.addActionListener(e -> canvas.removeNode(node)); // refused while a cloud op runs (53b)
        menu.add(remove);
        Point local = new Point(screenPoint);
        SwingUtilities.convertPointFromScreen(local, canvas);
        menu.show(canvas, local.x, local.y);
    }

    // ---- persistence & labels ----

    private File designFile() {
        File root = aimedDir();
        return new File(root != null ? root : new File(System.getProperty("user.home")),
                GraphIO.DEFAULT_FILENAME);
    }

    /**
     * The aimed project via core's {@link org.nmox.studio.core.spi.ProjectAim}
     * lookup (ledger 30); null when the rack is absent (plain tests,
     * stripped platform).
     */
    private static File aimedDir() {
        org.nmox.studio.core.spi.ProjectAim aim =
                org.nmox.studio.core.spi.ProjectAim.find();
        return aim != null ? aim.projectDir() : null;
    }

    /**
     * The file this designer's edits belong to — bound at load, NOT read
     * live at save time (ledger 53c): a debounced save that fires after a
     * re-aim must write the OLD project's graph to the OLD project's file,
     * never clobber the new one. The apiclient v1.35.1 boundDir idiom.
     */
    private File boundDesignFile;

    /**
     * EDT, on every rack re-aim: force-save the pending debounce window to
     * the OLD project's bound file BEFORE loading the new one (ledger 53c —
     * the last second of edits used to silently vanish; worse, a live-file
     * save here would have written the old graph into the NEW project).
     */
    private void onProjectReaimed() {
        if (opsInFlight > 0) {
            // a cloud op is mutating THIS graph; loading another project's
            // design mid-operation would tear it apart (ledger 53b). The
            // re-aim is honored the moment the op finishes.
            pendingReaim = true;
            return;
        }
        if (saveDebounce.isRunning()) {
            saveDebounce.stop();
            save(); // boundDesignFile still points at the old project's file
        }
        load(); // drains the save lane first, so the queued save always lands
    }

    private void load() {
        // the read below must see every queued write — an A→B→A re-aim
        // bounce could otherwise read A's file before A's last save lands
        // (bounded ms drain; see SaveLane.flush)
        SAVES.flush(5, java.util.concurrent.TimeUnit.SECONDS);
        // 3.4: the canvas about to be replaced may hold links to live cloud
        // resources its file does not — a deploy's or a sync's doIds whose
        // save was refused. They are held, never dropped with the canvas.
        if (boundDesignFile != null) {
            pendingLinks.add(org.nmox.studio.infra.model.PendingCloudLinks.unsaved(
                    graph, savedLinks, boundDesignFile));
        }
        boolean carried = false;
        // before the read: a pull that lands during it stays somebody else's
        org.nmox.studio.infra.model.DesignSync.Stamp seen =
                org.nmox.studio.infra.model.DesignSync.Stamp.of(designFile());
        loadSeq++;
        loading = true;
        try {
            File file = designFile();
            // a new file is a new episode; re-reading the SAME unreadable one
            // must not repeat a balloon the user has already seen
            if (!file.equals(boundDesignFile)) {
                readOnlyNotified = false;
            }
            boundDesignFile = file; // edits from here on belong to THIS file
            designReadOnly = false;
            if (file.isFile()) {
                // corrupt file: GraphIO copies it to .bak BEFORE handing back
                // the empty fallback, so the next autosave can't destroy the
                // user's only copy
                GraphIO.LoadOutcome outcome = GraphIO.loadGuarded(graph, file);
                designReadOnly = outcome.readOnly();
                readOnlyText = outcome.conflicted()
                        ? Bundle.InfraDesigner_designConflicted(GraphIO.DEFAULT_FILENAME)
                        : outcome.newerFormat()
                        ? Bundle.InfraDesigner_designNewer(GraphIO.DEFAULT_FILENAME)
                        : null;
                if (outcome.backup() != null) {
                    balloon(Bundle.InfraDesigner_readFailedTitle(GraphIO.DEFAULT_FILENAME),
                            Bundle.InfraDesigner_readFailedDetail(outcome.backup().getName()),
                            null);
                } else if (designReadOnly) {
                    // a different failure and a different promise: nothing was
                    // read, so nothing is copied aside and nothing is written
                    sayReadOnly();
                } else {
                    readOnlyNotified = false; // the episode is over
                }
            } else {
                graph.clear();
                readOnlyNotified = false;
            }
            savedLinks = org.nmox.studio.infra.model.PendingCloudLinks.linksOf(graph);
            carried = reapplyCloudLinks(file);
            canvas.fit();
        } catch (RuntimeException unexpected) {
            // GraphIO.loadGuarded no longer throws, so this is the net for
            // something else entirely — start clean rather than block the
            // window, but never write over a file whose fate we do not know.
            // A design that is simply ABSENT has nothing to lose, so a new
            // project is not frozen by an unrelated failure.
            java.util.logging.Logger.getLogger(InfraDesignerTopComponent.class.getName())
                    .log(java.util.logging.Level.WARNING, "Infra design load failed", unexpected);
            graph.clear();
            designReadOnly = designFile().isFile();
            savedLinks = java.util.Map.of();
            carried = reapplyCloudLinks(designFile());
        } finally {
            loading = false;
            refreshCost();
            // A file we never read is never ours. This stamp used to sit in
            // the finally with no guard at all, so the catch path — the one
            // taken by an unreadable design — recorded the user's bytes as
            // OURS and disarmed the never-clobber guard that would have
            // saved them. It belongs to a read that HAPPENED.
            if (!designReadOnly) {
                designSync.recordOwn(seen);
            }
        }
        if (carried) {
            // the links went back onto their nodes: a write carries them, and
            // they stay pending until it lands
            save();
        }
    }

    /**
     * EDT, inside {@link #load}: every pending link of {@code file} goes back
     * onto its node where it can, and every link that cannot is said — once,
     * on the status line, in a notification and in the deploy log — with the
     * resource's name and provider id and that it still exists in the cloud,
     * so the user can find it there and keep it or destroy it. True when a
     * link went back onto the canvas and so needs a write.
     */
    private boolean reapplyCloudLinks(File file) {
        org.nmox.studio.infra.model.PendingCloudLinks.Reapplied result =
                pendingLinks.reapply(graph, file, !designReadOnly);
        if (!result.toSay().isEmpty()) {
            sayUnsavedLinks(result.toSay());
        }
        return !result.applied().isEmpty();
    }

    private void sayUnsavedLinks(java.util.List<org.nmox.studio.infra.model.PendingCloudLinks.Link> links) {
        java.util.List<String> sentences = new java.util.ArrayList<>();
        for (var link : links) {
            sentences.add(unsavedLinkSentence(link));
        }
        String all = String.join("\n", sentences);
        org.openide.awt.StatusDisplayer.getDefault().setStatusText(
                org.nmox.studio.core.util.PlainStatus.text(String.join(" · ", sentences)));
        balloon(Bundle.InfraDesigner_cloudLinksUnsavedTitle(links.size(), GraphIO.DEFAULT_FILENAME),
                all, null);
        // each link's own design directory: a link captured before a re-aim
        // belongs to the project it was deployed from, not the one shown now
        for (var link : links) {
            File root = link.file().getAbsoluteFile().getParentFile();
            String entry = "NMOX design " + java.time.LocalDateTime.now() + "\n  "
                    + unsavedLinkSentence(link) + "\n";
            LOG_RP.post(() -> writeDeployLog(root, entry));
        }
    }

    /** One link, said: which resource, its provider id, and that it still exists. */
    static String unsavedLinkSentence(org.nmox.studio.infra.model.PendingCloudLinks.Link link) {
        return Bundle.InfraDesigner_cloudLinkUnsaved(link.kind(), link.label(), link.provider(),
                link.doId(), link.file().getName());
    }

    /** Test seam: the deploy-log lane has written everything posted to it. */
    static void awaitDeployLog() {
        LOG_RP.post(() -> { }).waitFinished();
    }

    /**
     * Says the design is read-only — once per episode, not once per
     * debounce tick. The episode ends when the file is read again (or a
     * different project is bound), and only then may it speak again.
     */
    private void sayReadOnly() {
        if (readOnlyNotified) {
            return;
        }
        readOnlyNotified = true;
        if (readOnlyText != null) {
            // git's merge conflict or a newer version (3.4): nothing was
            // "started empty", so the unreadable title would be untrue
            balloon(readOnlyText, null, null);
            return;
        }
        balloon(Bundle.InfraDesigner_readFailedTitle(GraphIO.DEFAULT_FILENAME),
                Bundle.InfraDesigner_designReadOnly(GraphIO.DEFAULT_FILENAME), null);
    }

    /**
     * EDT: the graph is EDT-confined, so the JSON snapshot is taken here
     * and only the disk write rides the save lane (debt #16). The design
     * file binds NOW — a project re-aim between the debounce fire and
     * the write must not retarget the edits.
     */
    private void save() {
        if (designReadOnly) {
            // the bound .nmoxinfra.json exists and could not be read, so the
            // canvas is a stand-in: writing it would replace every node,
            // every wire and every doId linking a live billed resource with
            // an empty design. Measured through this exact path on an
            // over-cap file: 9,437,184 bytes became 48. The refusal speaks
            // once per bind rather than failing silently — the load balloon
            // said it first, and a per-debounce balloon would be a drumbeat.
            java.util.logging.Logger.getLogger(InfraDesignerTopComponent.class.getName())
                    .log(java.util.logging.Level.WARNING,
                            "Refusing to save over an unreadable {0}",
                            GraphIO.DEFAULT_FILENAME);
            sayReadOnly();
            return;
        }
        // the bound file, not the live aim: after a re-aim the debounce may
        // still hold the OLD project's edits (ledger 53c)
        File file = boundDesignFile != null ? boundDesignFile : designFile();
        String json = GraphIO.toJson(graph).toString(2);
        java.util.Map<String, String> links =
                org.nmox.studio.infra.model.PendingCloudLinks.linksOf(graph);
        int seq = loadSeq;
        SAVES.save(() -> {
            if (writeSnapshot(file, json)) {
                SwingUtilities.invokeLater(() -> linksLanded(file, links, seq));
            }
        });
    }

    /**
     * EDT, after a write of {@code file} carrying {@code links} landed: that
     * is what the file holds now, and every pending link it carried is saved.
     * A write for a file no longer bound still settles that file's links.
     */
    private void linksLanded(File file, java.util.Map<String, String> links, int seq) {
        if (seq == loadSeq && file.equals(boundDesignFile)) {
            savedLinks = links;
        }
        pendingLinks.landed(file, links.values());
    }

    /**
     * Save lane only: the write and its self-stamp are ONE task (the
     * same atomic-rename write GraphIO.save performs), so a lane-ordered
     * external-edit stat can never see the write without the stamp.
     */
    private boolean writeSnapshot(File file, String json) {
        // 3.4: asked here, on the lane, immediately before the write. The
        // load was the only check before, so a conflict landing after it —
        // or a teammate's version the 2-second check had not seen yet — was
        // replaced by this canvas, doId links to live resources included.
        org.nmox.studio.core.util.SelfWriteTracker.OnDisk onDisk = designSync.beforeWrite(
                file, org.nmox.studio.core.util.BoundedReads.DEFAULT_MAX_BYTES);
        if (onDisk != org.nmox.studio.core.util.SelfWriteTracker.OnDisk.OURS) {
            SwingUtilities.invokeLater(() -> writeRefused(onDisk));
            return false;
        }
        try {
            org.nmox.studio.core.util.AtomicFiles.writeString(file.toPath(), json);
            designSync.recordOwn(org.nmox.studio.infra.model.DesignSync.Stamp.of(file));
            saveFailureNotified = false;
            return true;
        } catch (Exception ex) {
            // a failed autosave never interrupts editing — but a chronically
            // failing one must not lose work silently: warn once per streak
            // (the ApiClientTopComponent shape; every other suite already had it)
            java.util.logging.Logger.getLogger(InfraDesignerTopComponent.class.getName())
                    .log(java.util.logging.Level.WARNING, "Infra design autosave failed", ex);
            if (!saveFailureNotified) {
                saveFailureNotified = true;
                try {
                    org.openide.awt.NotificationDisplayer.getDefault().notify(
                            Bundle.InfraDesigner_saveFailedTitle(GraphIO.DEFAULT_FILENAME),
                            javax.swing.UIManager.getIcon("OptionPane.warningIcon"),
                            Bundle.InfraDesigner_saveFailedDetail(ex.getMessage()), null);
                } catch (RuntimeException | LinkageError ignored) {
                    // notifications unavailable (tests, stripped platform)
                }
            }
            return false;
        }
    }

    /**
     * EDT: a save found somebody else's bytes on disk and wrote nothing (the
     * Task Board's rule). The design is read again as it is — a conflicted
     * one binds read-only and says so — and a merely changed one names the
     * canvas change that could not be written, so it does not look saved.
     */
    private void writeRefused(org.nmox.studio.core.util.SelfWriteTracker.OnDisk onDisk) {
        // said BEFORE the reload: the reload may have something heavier to
        // say — a live resource's link it could not keep on the canvas — and
        // that sentence must be the one left on the status line
        if (onDisk == org.nmox.studio.core.util.SelfWriteTracker.OnDisk.CHANGED) {
            balloon(Bundle.InfraDesigner_notWrittenReloaded(GraphIO.DEFAULT_FILENAME), null, null);
        }
        if (opsInFlight > 0) {
            // a cloud op is mutating this graph; the reload waits for it,
            // exactly as a re-aim does (ledger 53b) — the refusal still speaks,
            // and the reload captures every link the op wrote before it runs
            pendingReaim = true;
        } else {
            saveDebounce.stop();
            load(); // holds the canvas's unsaved cloud links first (3.4)
        }
    }

    // ---- .nmoxinfra.json edited outside the designer ----

    /**
     * The 2-second foreign-change check, EDT-side but I/O-free: the
     * stat rides the SAVE lane (not {@link #RP}), so it queues behind
     * any write+stamp pair it may have raced — our own save mid-landing
     * can never stat as a foreign version (debt #16). The verdict lands
     * back on the EDT. Checks never overlap; a closed tab never checks
     * (the timer only runs between componentOpened and componentClosed).
     */
    private void checkExternalEdit() {
        if (externalStatInFlight) {
            return;
        }
        externalStatInFlight = true;
        File file = designFile();
        SAVES.classify(() -> {
            org.nmox.studio.infra.model.DesignSync.Stamp stamp =
                    org.nmox.studio.infra.model.DesignSync.Stamp.of(file);
            SwingUtilities.invokeLater(() -> {
                externalStatInFlight = false;
                handleExternalStamp(stamp);
            });
        });
    }

    /**
     * EDT: reacts to a design-file stamp per the tested
     * {@link org.nmox.studio.infra.model.DesignSync} conflict matrix.
     * A pending {@code saveDebounce} IS the dirty state — every canvas
     * edit restarts it and its save() ends it, so "running" exactly
     * means "unsaved local edits".
     */
    private void handleExternalStamp(org.nmox.studio.infra.model.DesignSync.Stamp onDisk) {
        if (!isOpened()) {
            return; // a closed tab reacts to nothing
        }
        if (designReadOnly) {
            // a read-only bind may save nothing, so canvas edits pending in
            // the debounce are not the user's to lose (3.4): the file changed
            // — a merge conflict resolved in git, a newer file replaced, a
            // permission fixed — so follow it rather than ask to keep them
            saveDebounce.stop();
        }
        switch (designSync.check(onDisk, saveDebounce.isRunning())) {
            case RELOAD -> {
                if (opsInFlight > 0) {
                    // a cloud op is writing doIds onto THIS canvas — they are
                    // set field by field, so the canvas reads clean while it
                    // runs. Reloading now would hand the op nodes that are no
                    // longer shown; the reload follows the op (ledger 53b).
                    pendingReaim = true;
                    return;
                }
                // clean canvas: follow the disk. load() raises `loading`, so
                // the graphChanged it fires never schedules a spurious save
                // (the v1.33.2 guard stays intact).
                load();
                if (!designReadOnly) {
                    balloon(Bundle.InfraDesigner_reloadedTitle(GraphIO.DEFAULT_FILENAME),
                            Bundle.InfraDesigner_reloadedDetail(),
                            null);
                }
                // A read-only bind records no stamp, so the FIRST check after
                // one always reads as a foreign version and lands here with
                // nothing having changed. Re-reading is right — it is how an
                // unreadable design comes back by itself once the permissions
                // are fixed or the file is trimmed — but claiming "reloaded,
                // the file changed outside the designer" when it did not, and
                // could not be read anyway, would be the window telling the
                // user something untrue. load() has already spoken.
            }
            case CONFLICT -> {
                // Foreign edit vs unsaved canvas edits: NEVER clobber silently.
                // Hold the pending debounced save so it can't overwrite the
                // foreign version while the user decides. Clicking the balloon
                // reloads (discarding the local edits). Ignoring it used to mean
                // the NEXT canvas change's save won — over git's merge markers
                // too, and over a teammate's doId links. Since 3.4 that save is
                // refused by writeSnapshot's check and the design reloads.
                saveDebounce.stop();
                balloon(Bundle.InfraDesigner_conflictTitle(GraphIO.DEFAULT_FILENAME),
                        Bundle.InfraDesigner_conflictDetail(),
                        e -> reloadWhenIdle());
            }
            case NONE -> {
            }
        }
    }

    /** EDT: reads the design again now, or — while a cloud op runs — the moment it ends. */
    private void reloadWhenIdle() {
        if (opsInFlight > 0) {
            pendingReaim = true;
            return;
        }
        load();
    }

    /** Quiet corner notification — never a modal, never steals focus. */
    private static void balloon(String title, String detail,
            java.awt.event.ActionListener action) {
        try {
            org.openide.awt.NotificationDisplayer.getDefault().notify(
                    title,
                    javax.swing.UIManager.getIcon("OptionPane.informationIcon"),
                    detail == null ? "" : detail, action,
                    org.openide.awt.NotificationDisplayer.Priority.LOW);
        } catch (RuntimeException | LinkageError ignored) {
            // notifications unavailable (tests, stripped platform)
        }
    }

    /**
     * Recomputes the token indicator. The first token read per provider
     * may block on an OS keychain call, so the reads run on {@link #RP}
     * (priming CloudProvider's session cache for the EDT callers in
     * deploy()/syncFromCloud()) and only the label updates land on the
     * EDT. Callable from any thread.
     */
    private void refreshToken() {
        RP.post(() -> {
            StringBuilder sb = new StringBuilder();
            int connected = 0;
            for (var provider : org.nmox.studio.infra.api.CloudProvider.values()) {
                boolean has = provider.hasToken();
                connected += has ? 1 : 0;
                sb.append(has ? "●" : "○");
            }
            boolean any = connected > 0;
            String label = sb + " " + (any
                    ? Bundle.InfraDesigner_cloudsConnected(String.valueOf(connected))
                    : Bundle.InfraDesigner_noTokens());
            String tokened = org.nmox.studio.infra.api.DigitalOceanClient.providersToSync(
                            org.nmox.studio.infra.api.CloudProvider::hasToken).stream()
                    .map(org.nmox.studio.infra.api.CloudProvider::displayName)
                    .collect(java.util.stream.Collectors.joining(", "));
            SwingUtilities.invokeLater(() -> {
                tokenLabel.setText(PlainText.plain(label));
                tokenLabel.setToolTipText(Bundle.InfraDesigner_tokenLabelTooltip());
                tokenLabel.setForeground(any ? new Color(0x4E, 0xC9, 0x8B) : new Color(0xE8, 0xC4, 0x4A));
                syncButton.setToolTipText(Bundle.InfraDesigner_syncTooltip(tokened.isEmpty()
                        ? Bundle.InfraDesigner_syncTooltipNoTokens()
                        : Bundle.InfraDesigner_syncTooltipList(tokened)));
            });
        });
    }

    private void refreshCost() {
        costLabel.setText(PlainText.plain(Bundle.InfraDesigner_costLabel(
                org.nmox.studio.core.util.Numbers.display(graph.totalMonthlyUsd(), 2))));
    }

    void writeProperties(java.util.Properties p) {
        p.setProperty("version", "1.0");
    }

    void readProperties(java.util.Properties p) {
    }

    /**
     * The ambient aim selection (tech-debt ledger 72, closed v2.186.0).
     * Until this window published one, pressing ^F6 or opening the Team
     * menu while the Infra Designer was focused greyed for every project
     * kind: those actions read the global selection and this tab offered
     * none. {@code core.util.AimFollower} owns the whole v1.45.0
     * discipline — publish only while SHOWING (so a hidden default-open
     * tab resolves nothing at boot), attach and detach with the hooks,
     * equality-guarded off-EDT resolution — and finds the rack through
     * {@code core.spi.ProjectAim}, so this module gains no rack
     * dependency (v1.46.0's law, pinned by RackSoftDependencyTest).
     */
    private org.nmox.studio.core.util.AimFollower aimFollower =
            newAimFollower(org.nmox.studio.core.spi.ProjectAim::find);

    /** One home for the sink, so the test seam cannot drift from production. */
    private org.nmox.studio.core.util.AimFollower newAimFollower(
            java.util.function.Supplier<org.nmox.studio.core.spi.ProjectAim> aim) {
        return new org.nmox.studio.core.util.AimFollower(
                n -> setActivatedNodes(new org.openide.nodes.Node[]{n}), aim);
    }

    /**
     * Test seam: follow a stand-in provider. This module keeps no rack on
     * its classpath by design, so its tests cannot register a real one —
     * and registering a fake one in the default Lookup would contradict
     * RackSoftDependencyTest, which pins that absence.
     */
    void followAimForTest(
            java.util.function.Supplier<org.nmox.studio.core.spi.ProjectAim> aim) {
        aimFollower = newAimFollower(aim);
    }

    @Override
    protected void componentShowing() {
        aimFollower.showing();
    }

    @Override
    protected void componentHidden() {
        aimFollower.hidden();
    }

    @Override
    protected void componentOpened() {
        // attach BEFORE load(): listeners must not stack (CopyOnWriteArrayList
        // double-attach = double-fire), and load() itself is idempotent — it
        // re-reads the currently-aimed project's design, so an aim that moved
        // while the tab was closed is picked up here.
        listenerLifecycle.open();
        load();
        refreshToken();
        externalCheck.start(); // foreign-change checks run only while open
    }

    @Override
    protected void componentClosed() {
        // stop the timers, flush any edits still sitting in the debounce (the
        // last ~1s of canvas work must not die with the tab), and drop our
        // listeners so a close/reopen cycle doesn't accumulate zombies
        // (the aim follower detaches here too, and resets its equality
        // guard so a reopen re-publishes even the same aim)
        aimFollower.closed();
        externalCheck.stop();
        if (saveDebounce.isRunning()) {
            saveDebounce.stop();
            save();
        }
        // a write may sit queued on the lane even when the timer isn't
        // running (a debounce that fired moments ago) — drain it before
        // the designer is torn down (bounded; see SaveLane.flush)
        SAVES.flush(5, java.util.concurrent.TimeUnit.SECONDS);
        listenerLifecycle.close();
    }
}
