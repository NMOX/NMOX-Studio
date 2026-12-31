package org.nmox.studio.web3.ui;

import org.nmox.studio.core.util.PlainText;
import org.nmox.studio.core.util.PlainTables;

import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.FlowLayout;
import java.awt.Font;
import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import javax.swing.BorderFactory;
import javax.swing.DefaultListCellRenderer;
import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JPanel;
import javax.swing.JPopupMenu;
import javax.swing.JScrollPane;
import javax.swing.JSplitPane;
import javax.swing.JTabbedPane;
import javax.swing.JTable;
import javax.swing.JTextArea;
import javax.swing.JToolBar;
import javax.swing.JTree;
import javax.swing.SwingUtilities;
import javax.swing.table.AbstractTableModel;
import javax.swing.tree.DefaultMutableTreeNode;
import javax.swing.tree.DefaultTreeCellRenderer;
import javax.swing.tree.DefaultTreeModel;
import javax.swing.tree.TreePath;
import javax.swing.tree.TreeSelectionModel;
import org.nmox.studio.web3.engine.ArtifactScanner;
import org.nmox.studio.web3.engine.ContractSizeCheck;
import org.nmox.studio.web3.engine.DisplayValues;
import org.nmox.studio.web3.engine.EventMatcher;
import org.nmox.studio.web3.engine.InteractSession;
import org.nmox.studio.web3.engine.JsonRpcClient;
import org.nmox.studio.web3.io.RpcSecrets;
import org.nmox.studio.web3.io.UnsavedDeployments;
import org.nmox.studio.web3.io.Web3WorkspaceIO;
import org.nmox.studio.web3.model.AbiEntry;
import org.nmox.studio.web3.model.ContractArtifact;
import org.nmox.studio.web3.model.DeploymentRecord;
import org.nmox.studio.web3.model.Network;
import org.nmox.studio.web3.search.Web3SearchProvider;
import org.openide.DialogDisplayer;
import org.openide.NotifyDescriptor;
import org.openide.awt.ActionID;
import org.openide.awt.ActionReference;
import org.openide.util.NbBundle.Messages;
import org.openide.util.RequestProcessor;
import org.openide.windows.TopComponent;

/**
 * Contract Studio: the EVM smart-contract tab. Networks, scanned
 * artifacts (Foundry {@code out/}, Hardhat {@code artifacts/}), and the
 * deployment address book on the left; Interact / Watch / Oversight on
 * the right; a compile log strip below.
 *
 * <p><b>The security boundary, enforced here:</b> the IDE never
 * touches a private key. Deploys and state-changing sends go through
 * {@code eth_sendTransaction} with the node's OWN unlocked accounts —
 * exactly what anvil and hardhat devnets provide. When
 * {@code eth_accounts} comes back empty (a remote RPC), every write
 * control is disabled with {@link InteractSession#READ_ONLY_REASON the
 * honest reason} shown, not hidden. Secret RPC URLs live in the OS
 * keyring via {@link RpcSecrets}; {@code .nmoxweb3.json} never carries
 * one, and no full endpoint URL is ever logged or displayed.
 *
 * <p>Threading (the DB Studio contract): every RPC and process call
 * happens on the module's {@link RequestProcessor} or the Watch pane's
 * daemon scheduler; results are marshalled back with
 * {@code SwingUtilities.invokeLater}. Sends and deploys are serialized
 * by the {@code running} gate so receipts never interleave.
 *
 * <p>The work is in the window's parts (3.24): {@link InteractPane} (deploy,
 * call, send, and the question before a broadcast), {@link TokenStrip},
 * {@link WatchPane}, {@link ChainLookups}, {@link OversightPane},
 * {@link ForgeRuns} (the only place here that starts a process) and
 * {@link ImportedAbis}. This class keeps the workspace file with its one
 * write, the networks and the connection, the tree, the address book and
 * the lifecycle.
 */
@TopComponent.Description(preferredID = "Web3StudioTopComponent",
        persistenceType = TopComponent.PERSISTENCE_ALWAYS)
        // v2.118.0, David's call after the coherence pass measured the
        // first launch: a bakery API opened Contract Studio and it announced "0 contract artifacts".
        // The window is one ⌥⌘ chord, one Welcome link and one Window-menu
        // row away — discovery keeps three surfaces, and the tab strip stops
        // being one of them. Only a userdir with no saved layout is affected;
        // an existing install keeps the layout it has (ledger 96a).
@TopComponent.Registration(mode = "editor", openAtStartup = false, position = 275)
@ActionID(category = "Window", id = "org.nmox.studio.web3.ui.Web3StudioTopComponent")
@org.openide.awt.ActionReferences({
    @ActionReference(path = "Menu/Window", position = 259),
    // Cmd+Alt (DA-) — the studio row lives in the one digit family no
    // shipped module claims. The old chord opened a platform window
    // instead of this one: ⇧⌘6 was the platform's Tasks window. Keymaps-profile
    // registrations beat Shortcuts-folder ones, so a layer-only audit
    // misses these; WindowShortcutsTest pins the reserved list.
    @ActionReference(path = "Shortcuts", name = "DA-6")
})
@TopComponent.OpenActionRegistration(displayName = "#CTL_Web3StudioAction",
        preferredID = "Web3StudioTopComponent")
@Messages({
    "CTL_Web3StudioAction=Contract Studio",
    "CTL_Web3StudioTopComponent=Contract Studio",
    "HINT_Web3StudioTopComponent=Smart contracts: compile, deploy, interact, watch, oversee (EVM)",
    "Web3StudioTopComponent_notConnected=not connected \u2014 start a local chain (ANVIL in the rack)",
    "Web3StudioTopComponent_forgeHint=forge not found \u2014 install Foundry: curl -L https://foundry.paradigm.xyz | bash",
    "Web3StudioTopComponent_noProjectHint=No project aimed \u2014 aim the rack at a Foundry or Hardhat project first",
    "Web3StudioTopComponent_compile=Compile",
    "Web3StudioTopComponent_rescan=Rescan",
    "Web3StudioTopComponent_treeA11y=Contract artifacts and networks",
    "Web3StudioTopComponent_networkA11y=Network",
    "Web3StudioTopComponent_fromAccountA11y=From account",
    "Web3StudioTopComponent_watchFilterA11y=Watch filter",
    "Web3StudioTopComponent_eventLogA11y=Event log",
    "Web3StudioTopComponent_tabInteract=Interact",
    "Web3StudioTopComponent_tabWatch=Watch",
    "Web3StudioTopComponent_tabOversight=Oversight",
    "Web3StudioTopComponent_logTitle=Log",
    "Web3StudioTopComponent_networkComboTip=The network every call, send, and watch targets",
    "Web3StudioTopComponent_addNetwork=Add Network\u2026",
    "Web3StudioTopComponent_addNetworkTip=Add an RPC endpoint \u2014 secret URLs go to the OS keychain",
    "Web3StudioTopComponent_removeNetwork=Remove Network\u2026",
    "Web3StudioTopComponent_removeNetworkTip=Removes the selected network \u2014 a secret RPC URL's keychain entry is deleted too",
    "Web3StudioTopComponent_importAbi=Import ABI\u2026",
    "Web3StudioTopComponent_importAbiTip=Interact with any deployed contract \u2014 paste "
        + "its ABI; attach by address; no build needed",
    "Web3StudioTopComponent_importAbiA11y=Import an ABI",
    "Web3StudioTopComponent_removeImported=Remove Imported\u2026",
    "Web3StudioTopComponent_removeImportedTip=Forget an imported ABI \u2014 the chain is untouched",
    "Web3StudioTopComponent_removeImportedA11y=Remove an imported ABI",
    "Web3StudioTopComponent_rescanTip=Re-scan out/ and artifacts/ for compiled contracts",
    // SHORT ENOUGH FOR A TREE ROW (v2.123.0): the walk of a fresh project
    // photographed this hint cut at "Compile (forge b", because it is a
    // node in a narrow pane and was 60 characters in English and 106 in
    // Russian. What it lost is not lost: "forge build" moved to the
    // Compile button's own tooltip, which is where the v1.38.1 law says a
    // command belongs — the button that runs it.
    "Web3StudioTopComponent_noArtifacts=No artifacts found \u2014 Compile, Rescan or Import ABI\u2026",
    "Web3StudioTopComponent_compileTip=Runs forge build, then rescans for artifacts",
    "Web3StudioTopComponent_noDeployments=No deployments yet \u2014 deploy a contract from Interact",
    "Web3StudioTopComponent_chipChainBlock=chain {0} \u00b7 block {1}",
    "Web3StudioTopComponent_chipChainExpectedBlock=chain {0} (expected {1}) \u00b7 block {2}",
    "Web3StudioTopComponent_chipGas={0} \u00b7 gas {1}",
    "Web3StudioTopComponent_chipConnecting=connecting\u2026",
    "Web3StudioTopComponent_chipNoRpcUrl=no RPC URL stored for {0} \u2014 remove and re-add the network",
    "Web3StudioTopComponent_deploymentsTableA11y=Deployment address book",
    "Web3StudioTopComponent_copyAddress=Copy address",
    "Web3StudioTopComponent_copiedStatus=Copied {0}",
    "Web3StudioTopComponent_forgetDeployment=Forget deployment",
    "Web3StudioTopComponent_forgetQuestion=Forget {0} at {1}? Only this address-book row is removed"
        + " \u2014 the contract on chain is untouched.",
    "Web3StudioTopComponent_forgetTitle=Forget Deployment",
    "Web3StudioTopComponent_forgotStatus=Forgot {0}",
    "Web3StudioTopComponent_deploymentsTableTip=Double-click to open in Interact; right-click to copy the address or forget the row",
    "Web3StudioTopComponent_deploymentsTitle=Deployments (address book)",
    "Web3StudioTopComponent_scanningArtifacts=Scanning artifacts\u2026",
    "Web3StudioTopComponent_artifactsFoundOne={0} contract artifact",
    "Web3StudioTopComponent_artifactsFoundMany={0} contract artifacts",
    "Web3StudioTopComponent_scanProgress=Scanning contract artifacts\u2026",
    "Web3StudioTopComponent_fromComboTip=The node's unlocked accounts (eth_accounts) \u2014 it signs, the IDE never can",
    "Web3StudioTopComponent_addedNetwork=Added network {0}",
    "Web3StudioTopComponent_anvilBuiltIn=The local Anvil network is built in \u2014 select an added network to remove",
    "Web3StudioTopComponent_removeNetworkQuestion=Remove network \"{0}\"?",
    "Web3StudioTopComponent_removeNetworkKeychain= Its keychain RPC URL is deleted too.",
    "Web3StudioTopComponent_removeNetworkTitle=Remove Network",
    "Web3StudioTopComponent_removedNetwork=Removed network {0}",
    "Web3StudioTopComponent_workspaceUnreadable=Couldn''t read {0} \u2014 starting empty",
    "Web3StudioTopComponent_workspaceReadOnly={0} could not be read \u2014 the workspace is read-only so nothing overwrites it",
    // 3.4: a teammate's merge left git's markers in the file; nothing is written until it is resolved
    "Web3StudioTopComponent_workspaceConflicted={0} has unresolved merge conflicts \u2014 resolve them in git; NMOX Studio won\u2019t write it until then",
    // {0} lists the renames, each "old \u2192 new"
    "Web3StudioTopComponent_importedRenamed=Imported contracts that shared a name after a merge were renamed so both are kept: {0}",
    "Web3StudioTopComponent_workspaceNewer={0} was written by a newer NMOX Studio \u2014 it is read-only here so nothing it holds is lost",
    "Web3StudioTopComponent_notWrittenReloaded={0} changed on disk, so your last change was not written over it \u2014 the file was reloaded as it is now; make the change again",
    "# {0} contract name, {1} its address, {2} the workspace file name",
    "Web3StudioTopComponent_deploymentUnsaved=Deployed {0} at {1}, but {2} cannot be written now \u2014 the address book keeps it, and it is saved as soon as the file can be",
    "Web3StudioTopComponent_workspaceBackupKept=The unreadable original was kept at {0}.",
    "Web3StudioTopComponent_addressRow=Address:",
    "Web3StudioTopComponent_notAnAddress=Not an address \u2014 expected 0x + 40 hex characters",
    "Web3StudioTopComponent_askedElsewhere=Nothing was changed \u2014 another project was opened while the question was open",
    "Web3StudioTopComponent_saveFailedTitle=Contract Studio can't save its workspace",
    "Web3StudioTopComponent_saveFailedDetail=Changes are not being persisted: {0}",
    "Web3StudioTopComponent_reloadedTitle=Reloaded {0}",
    "Web3StudioTopComponent_reloadedDetail=Picked up changes made outside the studio",
    "Web3StudioTopComponent_connectFirst=Connect to a network first",
    "Web3StudioTopComponent_branchNetworks=Networks",
    "Web3StudioTopComponent_branchContracts=Contracts",
    "Web3StudioTopComponent_branchDeployments=Deployments",
    "Web3StudioTopComponent_keyringBadge=\u00b7 keyring",
    "Web3StudioTopComponent_chainBadge=chain {0}",
    "Web3StudioTopComponent_columnContract=Contract",
    "Web3StudioTopComponent_columnAddress=Address",
    "Web3StudioTopComponent_columnNetwork=Network",
    "Web3StudioTopComponent_columnBlock=Block",
    "Web3StudioTopComponent_columnAge=Age"
})
public final class Web3StudioTopComponent extends TopComponent {

    /** The module's worker pool — every RPC/process call runs here, never on the EDT. */
    static final RequestProcessor RP = new RequestProcessor("Contract Studio", 3);

    /**
     * Workspace writes ride their own single-throughput lane, NOT
     * {@link #RP} — RP's throughput 3 could interleave two writes, and
     * a close flush must never queue behind a slow RPC (debt #16; the
     * careful parts are documented on the lane class).
     */
    private static final org.nmox.studio.core.util.SaveLane SAVES =
            new org.nmox.studio.core.util.SaveLane("Contract Studio workspace saves");

    /** Always first in the combo, never persisted — the devnet ANVIL provides. */
    static final Network LOCAL_ANVIL =
            new Network("Local (anvil)", 31337, false, "http://127.0.0.1:8545");

    static final String NOT_CONNECTED = Bundle.Web3StudioTopComponent_notConnected();
    static final String FORGE_HINT = Bundle.Web3StudioTopComponent_forgeHint();
    static final String NO_PROJECT_HINT = Bundle.Web3StudioTopComponent_noProjectHint();

    static final Color OK_GREEN = new Color(0x4E, 0xC9, 0x8B);
    static final Color FAIL_RED = new Color(0xE2, 0x4B, 0x4A);
    static final Color AMBER = new Color(0xC9, 0x93, 0x2B);
    static final Color ACCENT = new Color(0x1D, 0x9E, 0x75);
    static final Font MONO = new Font(Font.MONOSPACED, Font.PLAIN, 12);

    // ---- state ------------------------------------------------------------

    /** User-added networks (persisted); LOCAL_ANVIL rides in front of them. */
    private final List<Network> networks = new ArrayList<>();
    /** The address book, newest first — mirrors .nmoxweb3.json. */
    final List<DeploymentRecord> deployments = new ArrayList<>();

    /**
     * EDT-confined (3.4): deployments that have happened on a chain but are
     * not yet in {@code .nmoxweb3.json}, because the save was refused — the
     * file is read-only, or a teammate's version landed first. A deployment
     * is a fact about the world (a contract that exists, gas that was
     * spent), so a refused save must not lose its address: these are shown,
     * re-applied over every reload of the directory they belong to, and
     * dropped only once a write that carried them has landed.
     */
    private final List<DeploymentRecord> pendingDeployments = new ArrayList<>();

    /** The directory {@link #pendingDeployments} belong to. */
    private File pendingDir;

    /**
     * The directory the loaded workspace came from — where its saves go
     * (3.4: saves targeted the LIVE aim, so a save racing a re-aim wrote one
     * project's address book into the other's file). Null until a load.
     */
    private File boundDir;

    File boundDir() {
        return boundDir != null ? boundDir : workspaceDir();
    }

    /** EDT. True, and said, when the window reads another project than the one a question was asked for. */
    boolean leftSince(File asked) {
        if (asked.equals(boundDir())) {
            return false;
        }
        status(Bundle.Web3StudioTopComponent_askedElsewhere(), AMBER);
        return true;
    }

    List<ContractArtifact> artifacts = List.of();
    /** Read by the Watch poller thread. */
    volatile EventMatcher eventMatcher = EventMatcher.empty();
    /** Read by the Watch poller thread. */
    volatile JsonRpcClient client;
    private List<String> accounts = List.of();
    boolean connected;
    /** Read by the Watch poller thread for the live chip text. */
    volatile long liveChainId;
    /** Bumps on every network switch so stale connect results get dropped. */
    private int connectSeq;
    InteractSession session;
    /** The Interact tab: deploy, call and send. */
    final InteractPane interact = new InteractPane(this);
    /** The size and gas tables of Oversight. */
    final OversightPane oversight = new OversightPane(this);
    /** The Watch tab. */
    final WatchPane watch = new WatchPane(this);
    /** The line over an attached token. */
    final TokenStrip tokenStrip = new TokenStrip(this);
    /** Past events, and one transaction by its hash. */
    final ChainLookups lookups = new ChainLookups(this);
    /** Contracts imported by their ABI. */
    final ImportedAbis imports = new ImportedAbis(this);
    /** Compile and the gas report. */
    final ForgeRuns forge = new ForgeRuns(this);

    // ---- UI ------------------------------------------------------------------

    private final JComboBox<Network> networkCombo = new JComboBox<>();
    private boolean networkComboRefreshing;
    private final JLabel chipLabel = new JLabel(PlainText.plain(NOT_CONNECTED));
    final JButton compileButton = new JButton(Bundle.Web3StudioTopComponent_compile());
    {
        // the button says what it runs (v1.38.1, the rack's GO tooltip law):
        // it was the only control in this toolbar without one
        compileButton.setToolTipText(Bundle.Web3StudioTopComponent_compileTip());
    }
    private final JButton rescanButton = new JButton(Bundle.Web3StudioTopComponent_rescan());
    private final JLabel statusLabel = new JLabel(" ");

    private final JTree tree = new JTree();
    {
        tree.getAccessibleContext().setAccessibleName(Bundle.Web3StudioTopComponent_treeA11y());
    }
    private final DefaultMutableTreeNode rootNode = new DefaultMutableTreeNode("");
    private final DefaultMutableTreeNode networksNode =
            new DefaultMutableTreeNode(Branch.NETWORKS);
    private final DefaultMutableTreeNode contractsNode =
            new DefaultMutableTreeNode(Branch.CONTRACTS);
    private final DefaultMutableTreeNode deploymentsNode =
            new DefaultMutableTreeNode(Branch.DEPLOYMENTS);

    final JTabbedPane tabs = new JTabbedPane();
    final JComboBox<String> fromCombo = new JComboBox<>();
    private final DeploymentsModel deploymentsModel = new DeploymentsModel();

    private final JTextArea logArea = org.nmox.studio.core.util.TextDirection.keepLeftToRight(new JTextArea(5, 40));

    private final org.nmox.studio.core.spi.ProjectAim.Listener rackListener;
    private boolean rackListenerAttached;
    /** An artifact walk is owed but the tab is hidden; served on componentShowing. */
    boolean rescanPending;
    /** Save-lane-thread confined — only {@link #writeSnapshot} touches it. */
    private boolean saveFailureNotified;

    /** Auto-connects the chip when the rack serves a matching chain; null when rack absent. */
    private org.nmox.studio.web3.engine.ChainAutoConnect chainAutoConnect;
    /** Polls artifacts + workspace file while the tab is open; null when closed/no project. */
    private org.nmox.studio.web3.engine.ArtifactPulse pulse;
    /** Distinguishes our own .nmoxweb3.json writes from foreign edits. */
    private final org.nmox.studio.core.util.SelfWriteTracker selfWrites =
            new org.nmox.studio.core.util.SelfWriteTracker();

    public Web3StudioTopComponent() {
        networkCombo.getAccessibleContext().setAccessibleName(Bundle.Web3StudioTopComponent_networkA11y());
        fromCombo.getAccessibleContext().setAccessibleName(Bundle.Web3StudioTopComponent_fromAccountA11y());
        // a list renderer paints <html>-led item text as markup; a plain
        // default renderer html-disables it (accounts are hex today, but the
        // guard costs nothing and holds if the model ever carries a name)
        fromCombo.setRenderer(PlainTables.plain(new javax.swing.DefaultListCellRenderer()));
        logArea.getAccessibleContext().setAccessibleName(Bundle.Web3StudioTopComponent_eventLogA11y());
        setName(Bundle.CTL_Web3StudioTopComponent());
        setToolTipText(Bundle.HINT_Web3StudioTopComponent());
        setLayout(new BorderLayout());

        add(buildToolbar(), BorderLayout.NORTH);

        tabs.addTab(Bundle.Web3StudioTopComponent_tabInteract(), interact.buildInteractTab());
        tabs.addTab(Bundle.Web3StudioTopComponent_tabWatch(), watch.buildWatchTab());
        tabs.addTab(Bundle.Web3StudioTopComponent_tabOversight(), buildOversightTab());

        logArea.setEditable(false);
        logArea.setFont(MONO);
        logArea.setLineWrap(false);
        JScrollPane logScroll = new JScrollPane(logArea);
        logScroll.setBorder(BorderFactory.createTitledBorder(Bundle.Web3StudioTopComponent_logTitle()));
        JSplitPane rightSplit = new JSplitPane(JSplitPane.VERTICAL_SPLIT, tabs, logScroll);
        rightSplit.setResizeWeight(1.0);
        rightSplit.setDividerLocation(430);

        JSplitPane center = org.nmox.studio.core.util.TextDirection.sidesFollowReader(new JSplitPane(JSplitPane.HORIZONTAL_SPLIT,
                buildTreePanel(), rightSplit));
        center.setDividerLocation(260);
        add(center, BorderLayout.CENTER);

        rackListener = new org.nmox.studio.core.spi.ProjectAim.Listener() {
            @Override
            public void projectChanged() {
                SwingUtilities.invokeLater(Web3StudioTopComponent.this::reloadWorkspace);
            }
        };
        attachRackListener();
        // no workspace read here: the constructor runs during window-system
        // deserialization; componentOpened owns the initial load
    }

    // ---- toolbar -----------------------------------------------------------

    private JToolBar buildToolbar() {
        JToolBar bar = new JToolBar();
        bar.setFloatable(false);
        // One row fitted a Mac's font at the default window size and nothing
        // else: on Linux the same row ran past the window, Rescan was cut in
        // half and the artifact count was not painted at all (the 3.5 walk).
        // WrapLayout reports the WRAPPED height, so a narrower window gives
        // the bar a second row and every control stays reachable — ledger
        // 75's answer for DB Studio's console bar, here for the same reason.
        bar.setLayout(new org.nmox.studio.core.util.WrapLayout(FlowLayout.LEADING, 4, 2));
        networkCombo.setRenderer(new NetworkRenderer());
        networkCombo.setToolTipText(Bundle.Web3StudioTopComponent_networkComboTip());
        networkCombo.setMaximumSize(new java.awt.Dimension(240, 60));
        networkCombo.addActionListener(e -> {
            if (!networkComboRefreshing) {
                networkSelected();
            }
        });
        bar.add(networkCombo);
        JButton addNetworkButton = new JButton(Bundle.Web3StudioTopComponent_addNetwork());
        addNetworkButton.setToolTipText(Bundle.Web3StudioTopComponent_addNetworkTip());
        addNetworkButton.addActionListener(e -> addNetwork());
        bar.add(addNetworkButton);
        JButton removeNetworkButton = new JButton(Bundle.Web3StudioTopComponent_removeNetwork());
        removeNetworkButton.setToolTipText(Bundle.Web3StudioTopComponent_removeNetworkTip());
        removeNetworkButton.addActionListener(e -> removeSelectedNetwork());
        bar.add(removeNetworkButton);
        bar.addSeparator();
        JButton importAbiButton = new JButton(Bundle.Web3StudioTopComponent_importAbi());
        importAbiButton.setToolTipText(Bundle.Web3StudioTopComponent_importAbiTip());
        importAbiButton.getAccessibleContext().setAccessibleName(Bundle.Web3StudioTopComponent_importAbiA11y());
        importAbiButton.addActionListener(e -> imports.importAbi());
        bar.add(importAbiButton);
        JButton removeImportedButton = new JButton(Bundle.Web3StudioTopComponent_removeImported());
        removeImportedButton.setToolTipText(Bundle.Web3StudioTopComponent_removeImportedTip());
        removeImportedButton.getAccessibleContext().setAccessibleName(
                Bundle.Web3StudioTopComponent_removeImportedA11y());
        removeImportedButton.addActionListener(e -> imports.removeImported());
        bar.add(removeImportedButton);
        bar.addSeparator();
        chipLabel.setBorder(BorderFactory.createEmptyBorder(0, 8, 0, 8));
        chipLabel.setForeground(Color.GRAY);
        bar.add(chipLabel);
        bar.addSeparator();
        compileButton.setForeground(ACCENT);
        compileButton.addActionListener(e -> forge.compile());
        bar.add(compileButton);
        rescanButton.setToolTipText(Bundle.Web3StudioTopComponent_rescanTip());
        rescanButton.addActionListener(e -> rescan());
        bar.add(rescanButton);
        bar.addSeparator();
        statusLabel.setFont(statusLabel.getFont().deriveFont(Font.BOLD));
        statusLabel.setBorder(BorderFactory.createEmptyBorder(0, 8, 0, 8));
        bar.add(statusLabel);
        return bar;
    }

    // ---- left: the tree -------------------------------------------------------

    private JComponent buildTreePanel() {
        rootNode.add(networksNode);
        rootNode.add(contractsNode);
        rootNode.add(deploymentsNode);
        tree.setModel(new DefaultTreeModel(rootNode));
        tree.setRootVisible(false);
        tree.setShowsRootHandles(true);
        tree.getSelectionModel().setSelectionMode(TreeSelectionModel.SINGLE_TREE_SELECTION);
        tree.setCellRenderer(new Web3TreeRenderer());
        tree.addTreeSelectionListener(e -> onTreeSelect());
        return new JScrollPane(tree);
    }

    private void rebuildNetworksBranch() {
        networksNode.removeAllChildren();
        networksNode.add(new DefaultMutableTreeNode(LOCAL_ANVIL));
        for (Network network : networks) {
            networksNode.add(new DefaultMutableTreeNode(network));
        }
        ((DefaultTreeModel) tree.getModel()).nodeStructureChanged(networksNode);
    }

    void rebuildContractsBranch() {
        contractsNode.removeAllChildren();
        if (projectDirOrNull() == null) {
            contractsNode.add(new DefaultMutableTreeNode(NO_PROJECT_HINT));
        } else if (allArtifacts().isEmpty()) {
            contractsNode.add(new DefaultMutableTreeNode(Bundle.Web3StudioTopComponent_noArtifacts()));
        } else {
            for (ContractArtifact artifact : allArtifacts()) {
                DefaultMutableTreeNode node = new DefaultMutableTreeNode(artifact);
                artifact.constructor().ifPresent(c -> node.add(new DefaultMutableTreeNode(c)));
                for (AbiEntry function : artifact.functions()) {
                    node.add(new DefaultMutableTreeNode(function));
                }
                for (AbiEntry event : artifact.events()) {
                    node.add(new DefaultMutableTreeNode(event));
                }
                contractsNode.add(node);
            }
        }
        ((DefaultTreeModel) tree.getModel()).nodeStructureChanged(contractsNode);
        tree.expandPath(new TreePath(contractsNode.getPath()));
    }

    private void rebuildDeploymentsBranch() {
        deploymentsNode.removeAllChildren();
        if (deployments.isEmpty()) {
            deploymentsNode.add(new DefaultMutableTreeNode(Bundle.Web3StudioTopComponent_noDeployments()));
        } else {
            for (DeploymentRecord record : deployments) {
                deploymentsNode.add(new DefaultMutableTreeNode(record));
            }
        }
        ((DefaultTreeModel) tree.getModel()).nodeStructureChanged(deploymentsNode);
    }

    private void onTreeSelect() {
        TreePath path = tree.getSelectionPath();
        if (path == null) {
            return;
        }
        DefaultMutableTreeNode node = (DefaultMutableTreeNode) path.getLastPathComponent();
        Object userObject = node.getUserObject();
        if (userObject instanceof AbiEntry
                && node.getParent() instanceof DefaultMutableTreeNode parent
                && parent.getUserObject() instanceof ContractArtifact artifact) {
            userObject = artifact; // a function/event row means its contract
        }
        if (userObject instanceof Network network) {
            networkCombo.setSelectedItem(network);
        } else if (userObject instanceof ContractArtifact artifact) {
            // an import that carries its deployed address opens ATTACHED —
            // the whole point of importing by address is skipping the
            // attach dance (v2.46.0, the walk note)
            String importedAddress = imports.importedAddressFor(artifact.name());
            interact.openInteractFor(importedAddress != null
                    ? InteractSession.attached(artifact, importedAddress, hasAccounts())
                    : InteractSession.deploying(artifact, hasAccounts()));
        } else if (userObject instanceof DeploymentRecord record) {
            interact.attachDeployment(record);
        }
    }

    ContractArtifact artifactByName(String name) {
        for (ContractArtifact artifact : allArtifacts()) {
            if (artifact.name().equals(name)) {
                return artifact;
            }
        }
        return null;
    }

    /**
     * What the build made last of the contract that is open for deployment. Two source files may
     * each hold a contract of one name, so the name alone could answer with the other one.
     */
    private ContractArtifact builtAgain(ContractArtifact open) {
        for (ContractArtifact artifact : allArtifacts()) {
            if (artifact.name().equals(open.name()) && artifact.sourcePath().equals(open.sourcePath())) {
                return artifact;
            }
        }
        return null;
    }

    /** Built artifacts + imported ABIs — every consumer sees both. */
    List<ContractArtifact> allArtifacts() {
        if (imports.importedArtifacts.isEmpty()) {
            return artifacts;
        }
        List<ContractArtifact> all = new ArrayList<>(artifacts);
        all.addAll(imports.importedArtifacts);
        return all;
    }

    // ---- Oversight ---------------------------------------------------------------

    private JComponent buildOversightTab() {
        JPanel panel = new JPanel(new java.awt.GridLayout(3, 1));

        panel.add(oversight.sizePanel());
        panel.add(oversight.gasPanel());

        JTable deployTable = org.nmox.studio.core.util.PlainTables.disableHtml(new JTable(deploymentsModel));
        deployTable.getAccessibleContext().setAccessibleName(Bundle.Web3StudioTopComponent_deploymentsTableA11y());
        deployTable.setFont(MONO);
        deployTable.addMouseListener(new java.awt.event.MouseAdapter() {
            @Override
            public void mousePressed(java.awt.event.MouseEvent e) {
                if (e.getClickCount() == 2) {
                    int row = deployTable.rowAtPoint(e.getPoint());
                    if (row >= 0 && row < deployments.size()) {
                        interact.attachDeployment(deployments.get(row));
                    }
                }
            }
        });
        JPopupMenu popup = new JPopupMenu();
        javax.swing.JMenuItem copy = new javax.swing.JMenuItem(Bundle.Web3StudioTopComponent_copyAddress());
        copy.addActionListener(e -> {
            int row = deployTable.getSelectedRow();
            if (row >= 0 && row < deployments.size()) {
                String address = deployments.get(row).address();
                java.awt.Toolkit.getDefaultToolkit().getSystemClipboard().setContents(
                        new java.awt.datatransfer.StringSelection(address), null);
                status(Bundle.Web3StudioTopComponent_copiedStatus(address), OK_GREEN);
            }
        });
        popup.add(copy);
        javax.swing.JMenuItem forget = new javax.swing.JMenuItem(Bundle.Web3StudioTopComponent_forgetDeployment());
        forget.addActionListener(e -> {
            int row = deployTable.getSelectedRow();
            if (row < 0 || row >= deployments.size()) {
                return;
            }
            DeploymentRecord record = deployments.get(row);
            // the address book is BOOKKEEPING — forgetting a row touches
            // nothing on any chain, and the message says so; safe default
            // per the v1.98.0 law (v1.269.0 — the organize sweep's fourth
            // surface: deployments accumulated forever with no gesture)
            NotifyDescriptor confirm = new NotifyDescriptor(
                    org.nmox.studio.core.util.PlainDialogs.plain(
                            Bundle.Web3StudioTopComponent_forgetQuestion(record.contractName(),
                                    record.address()), "Message"),
                    Bundle.Web3StudioTopComponent_forgetTitle(),
                    NotifyDescriptor.YES_NO_OPTION,
                    NotifyDescriptor.QUESTION_MESSAGE,
                    null,
                    NotifyDescriptor.NO_OPTION);
            File asked = boundDir();
            if (DialogDisplayer.getDefault().notify(confirm)
                    != NotifyDescriptor.YES_OPTION) {
                return;
            }
            if (leftSince(asked)) {
                return;
            }
            if (!deployments.remove(record)) {
                return; // the book was read again under the question, and this one is not in it
            }
            pendingDeployments.remove(record);
            SAVES.save(() -> UnsavedDeployments.settled(asked, List.of(record)));
            saveWorkspace();
            deploymentsModel.fireTableDataChanged();
            rebuildDeploymentsBranch();
            status(Bundle.Web3StudioTopComponent_forgotStatus(record.contractName()), Color.GRAY);
        });
        popup.add(forget);
        // the menu's verbs read getSelectedRow(); make the CLICKED row
        // the selected row before the menu opens (v1.270.0 arc review)
        org.nmox.studio.core.util.Popups.selectOnTrigger(deployTable);
        deployTable.setComponentPopupMenu(popup);
        deployTable.setToolTipText(Bundle.Web3StudioTopComponent_deploymentsTableTip());
        JScrollPane deployScroll = new JScrollPane(deployTable);
        deployScroll.setBorder(BorderFactory.createTitledBorder(Bundle.Web3StudioTopComponent_deploymentsTitle()));
        panel.add(deployScroll);

        return panel;
    }

    // ---- Rescan -----------------------------------------------------------------

    private void rescan() {
        File dir = projectDirOrNull();
        if (dir == null) {
            artifacts = List.of();
            eventMatcher = EventMatcher.empty();
            rebuildContractsBranch();
            oversight.sizeModel.refresh();
            publishSearch();
            status(NO_PROJECT_HINT, Color.GRAY);
            return;
        }
        // Hidden tabs take a note instead of walking: open-at-startup means
        // this runs during boot behind the selected tab, and the scan is a
        // Files.walk over out/ + artifacts/ nobody is looking at. The walk
        // waits for componentShowing (the DB Studio Docker-offer idiom) —
        // the window system fires it at startup for the tab that IS selected.
        if (!isShowing()) {
            rescanPending = true;
            return;
        }
        status(Bundle.Web3StudioTopComponent_scanningArtifacts(), Color.GRAY);
        RP.post(() -> {
            List<ContractArtifact> found = scanWithProgress(dir);
            EventMatcher matcher = EventMatcher.build(found);
            SwingUtilities.invokeLater(() -> {
                if (!dir.equals(boundDir())) {
                    return; // another project's window now, which reads its own
                }
                applyArtifacts(found, matcher);
                status(found.size() == 1
                        ? Bundle.Web3StudioTopComponent_artifactsFoundOne(String.valueOf(found.size()))
                        : Bundle.Web3StudioTopComponent_artifactsFoundMany(String.valueOf(found.size())),
                        Color.GRAY);
            });
        });
    }

    /** EDT. {@link #rescan} for the window's parts: a build that ended is read again. */
    void scanAgain() {
        rescan();
    }

    /**
     * A build finished somewhere (rack lane, terminal, CI) — the pulse
     * saw artifact JSON move. Rescan quietly: the tree updating IS the
     * feedback, so no balloon and no status churn; identical scan
     * results apply nothing (the storm-law equality guard).
     */
    private void autoRescan() {
        File dir = projectDirOrNull();
        if (dir == null) {
            return;
        }
        if (!isShowing()) {
            // same visibility economy as rescan(): a build storm behind a
            // hidden tab becomes one deferred walk on next show, not N walks
            rescanPending = true;
            return;
        }
        RP.post(() -> {
            List<ContractArtifact> found = scanWithProgress(dir);
            EventMatcher matcher = EventMatcher.build(found);
            SwingUtilities.invokeLater(() -> {
                if (!dir.equals(boundDir()) || found.equals(artifacts)) {
                    return; // nothing actually changed — fire no UI updates
                }
                applyArtifacts(found, matcher);
            });
        });
    }

    /**
     * Off-EDT: the artifact walk under a finally-guarded ProgressHandle —
     * the last sliver of ledger 34, closed v1.48.0. Indeterminate and with
     * no Cancellable: {@code ArtifactScanner.scan} is one uninterruptible
     * {@code Files.walk} with no seam to abort mid-walk, so a cancel
     * button would be a lie (the v1.44.0 DB-connect / cloud-sync idiom).
     * The walk is usually fast; the handle exists so a huge out/ tree
     * still shows honest activity in the status line instead of silence.
     */
    private static List<ContractArtifact> scanWithProgress(File dir) {
        org.netbeans.api.progress.ProgressHandle progress =
                org.netbeans.api.progress.ProgressHandle.createHandle(
                        Bundle.Web3StudioTopComponent_scanProgress());
        progress.start();
        try {
            return ArtifactScanner.scan(dir.toPath());
        } finally {
            progress.finish();
        }
    }

    /** EDT: installs a scan result into the tree, models, and search index. */
    private void applyArtifacts(List<ContractArtifact> found, EventMatcher matcher) {
        artifacts = found;
        eventMatcher = matcher;
        rebuildContractsBranch();
        oversight.sizeModel.refresh();
        publishSearch();
        if (session != null) {
            ContractArtifact built = session.attached()
                    ? artifactByName(session.artifact().name()) : builtAgain(session.artifact());
            if (built == null) {
                session = null; // the artifact left the build output
                interact.rebuildInteract();
            } else if (!session.attached() && !built.equals(session.artifact())) {
                session = InteractSession.deploying(built, hasAccounts()); // Deploy sends what was built last
                interact.rebuildInteract();
            }
        }
    }

    // ---- networks + connection chip ------------------------------------------

    Network selectedNetwork() {
        return (Network) networkCombo.getSelectedItem();
    }

    boolean hasAccounts() {
        return !accounts.isEmpty();
    }

    private void refreshNetworkCombo(Network select) {
        networkComboRefreshing = true;
        try {
            networkCombo.removeAllItems();
            networkCombo.addItem(LOCAL_ANVIL);
            for (Network network : networks) {
                networkCombo.addItem(network);
            }
            networkCombo.setSelectedItem(select == null ? LOCAL_ANVIL : select);
        } finally {
            networkComboRefreshing = false;
        }
        networkSelected();
    }

    /**
     * The docs forge (v2.164.0): the local chain selected and probed, and
     * the aimed project's artifacts walked — what a user sees after ANVIL
     * starts and the project builds. Called with the window showing.
     */
    void docsConnectAndScan() {
        networkCombo.setSelectedItem(LOCAL_ANVIL);
        networkSelected();
        rescan();
    }

    /** True once the chain answered and the artifact tree holds contracts. */
    boolean docsReady() {
        return connected && !artifacts.isEmpty();
    }

    /**
     * The docs forge (3.15.0): the named contract open in Interact, its
     * functions and events listed under it in the tree. Until then the
     * picture was taken with nothing selected and showed a hint where the
     * studio's work goes. Selecting is Quick Search's own door, so the
     * picture is of a state a person reaches. True once the tree's
     * selection is that contract; false when the build holds no such name.
     */
    boolean docsShow(String contractName) {
        return showContract(tree, contractsNode, contractName);
    }

    /**
     * Selects and unfolds the named contract under {@code contracts}, and
     * says whether the tree's selection is now that contract. A name the
     * branch does not hold changes nothing.
     */
    static boolean showContract(JTree tree, DefaultMutableTreeNode contracts, String contractName) {
        if (!contractName.equals(selectedContractName(tree))) {
            for (int i = 0; i < contracts.getChildCount(); i++) {
                DefaultMutableTreeNode child = (DefaultMutableTreeNode) contracts.getChildAt(i);
                if (child.getUserObject() instanceof ContractArtifact artifact
                        && artifact.name().equals(contractName)) {
                    TreePath path = new TreePath(child.getPath());
                    tree.setSelectionPath(path);
                    tree.expandPath(path);
                    tree.scrollPathToVisible(path);
                    break;
                }
            }
        }
        return contractName.equals(selectedContractName(tree));
    }

    /** The contract the tree's selection is, or null. */
    static String selectedContractName(JTree tree) {
        TreePath path = tree.getSelectionPath();
        return path != null
                && path.getLastPathComponent() instanceof DefaultMutableTreeNode node
                && node.getUserObject() instanceof ContractArtifact artifact
                ? artifact.name() : null;
    }

    /**
     * The combo changed: drop the old client, stop the watch, and probe
     * the new endpoint (chainId + blockNumber + accounts) off-EDT. The
     * chip answers honestly; the FROM combo and every write gate follow
     * eth_accounts.
     */
    private void networkSelected() {
        Network network = selectedNetwork();
        if (network == null) {
            return;
        }
        watch.stopWatch();
        int seq = ++connectSeq;
        client = null;
        connected = false;
        accounts = List.of();
        watch.updateWatchAddresses();
        chip(Bundle.Web3StudioTopComponent_chipConnecting(), Color.GRAY);
        File project = boundDir();
        RP.post(() -> {
            if (network.secretUrl()) {
                OlderAddress.settle(project, network.name());
            }
            String url = urlFor(project, network);
            if (url == null) {
                SwingUtilities.invokeLater(() -> {
                    if (seq == connectSeq) {
                        chip(Bundle.Web3StudioTopComponent_chipNoRpcUrl(network.name()), FAIL_RED);
                    }
                });
                return;
            }
            JsonRpcClient probe = new JsonRpcClient(url);
            try {
                long chainId = probe.chainId();
                long block = probe.blockNumber();
                List<String> unlocked;
                try {
                    unlocked = probe.accounts();
                } catch (IOException | RuntimeException noAccounts) {
                    unlocked = List.of(); // some gateways refuse eth_accounts: read-only
                }
                List<String> unlockedFinal = unlocked;
                SwingUtilities.invokeLater(() ->
                        connectionUp(seq, network, probe, chainId, block, unlockedFinal));
            } catch (IOException | RuntimeException down) {
                SwingUtilities.invokeLater(() -> {
                    if (seq == connectSeq) {
                        client = probe; // kept so manual actions get honest errors
                        connected = false;
                        chip(NOT_CONNECTED, Color.GRAY);
                        refreshFromCombo();
                        refreshSessionAccounts();
                    }
                });
            }
        });
    }

    private void connectionUp(int seq, Network network, JsonRpcClient probe,
            long chainId, long block, List<String> unlocked) {
        if (seq != connectSeq) {
            return; // the user has already switched again
        }
        client = probe;
        connected = true;
        liveChainId = chainId;
        accounts = unlocked;
        if (network.chainId() > 0 && chainId != network.chainId()) {
            chip(Bundle.Web3StudioTopComponent_chipChainExpectedBlock(String.valueOf(chainId),
                    String.valueOf(network.chainId()), String.valueOf(block)), AMBER);
        } else {
            chip(Bundle.Web3StudioTopComponent_chipChainBlock(String.valueOf(chainId),
                    String.valueOf(block)), OK_GREEN);
        }
        refreshFromCombo();
        refreshSessionAccounts();
        watch.updateWatchAddresses();
        // the fee strip (v2.47.0): one extra read, appended when it
        // lands — a node without eth_gasPrice just keeps the plain chip
        RP.post(() -> {
            try {
                java.math.BigInteger price = probe.gasPrice();
                SwingUtilities.invokeLater(() -> {
                    if (seq == connectSeq && connected) {
                        chip(Bundle.Web3StudioTopComponent_chipGas(chipLabel.getText(),
                                org.nmox.studio.web3.engine.Units.formatWei(price)),
                                chipLabel.getForeground());
                    }
                });
            } catch (Exception unsupported) {
                // honest absence — the chip already tells the truth
            }
        });
    }

    private void refreshFromCombo() {
        fromCombo.removeAllItems();
        for (String account : accounts) {
            fromCombo.addItem(account);
        }
        fromCombo.setEnabled(!accounts.isEmpty());
        fromCombo.setToolTipText(PlainText.plain(accounts.isEmpty()
                ? InteractSession.READ_ONLY_REASON
                : Bundle.Web3StudioTopComponent_fromComboTip()));
    }

    /** Re-arms or disables the write surface after an accounts refresh. */
    private void refreshSessionAccounts() {
        if (session != null) {
            // a network switch may put a DIFFERENT token behind the same
            // address — drop the cached decimals so a decimal-form amount
            // REFUSES until the new chain answers, instead of converting
            // with the old chain's scale (v2.47.1 review; the money law's
            // correct failure mode is a refusal, never a mis-scale)
            tokenStrip.tokenDecimals = null;
            session = session.withAccounts(hasAccounts());
            interact.rebuildInteract();
        }
    }

    void chip(String text, Color color) {
        chipLabel.setForeground(color);
        chipLabel.setText(PlainText.plain(text));
    }

    /**
     * Off-EDT (the keyring may block): the endpoint URL for a project's network —
     * plain from the record, or from the OS keyring for secret ones.
     * Null when a secret network has nothing stored.
     */
    static String urlFor(File project, Network network) {
        if (!network.secretUrl()) {
            return network.plainUrl();
        }
        char[] stored = RpcSecrets.read(project, network.name());
        if (stored == null) {
            return null;
        }
        try {
            return new String(stored);
        } finally {
            Arrays.fill(stored, '\0');
        }
    }

    private void addNetwork() {
        Set<String> taken = new HashSet<>();
        taken.add(LOCAL_ANVIL.name().toLowerCase(Locale.ROOT));
        for (Network network : networks) {
            taken.add(network.name().toLowerCase(Locale.ROOT));
        }
        File asked = boundDir();
        NetworkDialog.Result result = NetworkDialog.show(taken);
        if (result == null) {
            return;
        }
        if (leftSince(asked)) {
            if (result.secretUrl() != null) {
                Arrays.fill(result.secretUrl(), '\0');
            }
            return;
        }
        networks.add(result.network());
        saveWorkspace();
        rebuildNetworksBranch();
        status(Bundle.Web3StudioTopComponent_addedNetwork(result.network().name()), OK_GREEN);
        if (result.network().secretUrl() && result.secretUrl() != null) {
            char[] url = result.secretUrl();
            String name = result.network().name();
            RP.post(() -> {
                try {
                    RpcSecrets.save(asked, name, url);
                } finally {
                    Arrays.fill(url, '\0');
                }
                // selected, and so probed, only once its address is there to be read: the
                // lane has three places, and the probe could read the name's old address
                SwingUtilities.invokeLater(() -> {
                    if (networks.contains(result.network())) {
                        refreshNetworkCombo(result.network());
                    }
                });
            });
            return;
        }
        refreshNetworkCombo(result.network());
    }

    /**
     * Removes the combo's selected network (v1.269.0 — the organize
     * sweep's fourth surface: Add Network\u2026 existed since v1.205-era
     * with no inverse, so a typo'd RPC URL lived in the combo forever
     * and a SECRET network's keychain entry outlived any way to drop
     * it). LOCAL_ANVIL is built in and refuses; the confirm carries the
     * safe default and names the keychain consequence, the DB Studio
     * remove-connection wording. Selection falls back to LOCAL_ANVIL.
     */
    private void removeSelectedNetwork() {
        Object selected = networkCombo.getSelectedItem();
        if (!(selected instanceof Network network) || LOCAL_ANVIL.equals(network)) {
            status(Bundle.Web3StudioTopComponent_anvilBuiltIn(), Color.GRAY);
            return;
        }
        NotifyDescriptor confirm = new NotifyDescriptor(
                org.nmox.studio.core.util.PlainDialogs.plain(
                        Bundle.Web3StudioTopComponent_removeNetworkQuestion(network.name())
                        + (network.secretUrl()
                                ? Bundle.Web3StudioTopComponent_removeNetworkKeychain()
                                : ""), "Message"),
                Bundle.Web3StudioTopComponent_removeNetworkTitle(),
                NotifyDescriptor.YES_NO_OPTION,
                NotifyDescriptor.QUESTION_MESSAGE,
                null,
                NotifyDescriptor.NO_OPTION);
        File asked = boundDir();
        if (DialogDisplayer.getDefault().notify(confirm) != NotifyDescriptor.YES_OPTION) {
            return;
        }
        if (leftSince(asked)) {
            return;
        }
        networks.remove(network);
        if (network.secretUrl()) {
            String name = network.name();
            RP.post(() -> OlderAddress.saidThatItStays(this, RpcSecrets.delete(asked, name)));
        }
        saveWorkspace();
        rebuildNetworksBranch();
        refreshNetworkCombo(LOCAL_ANVIL);
        status(Bundle.Web3StudioTopComponent_removedNetwork(network.name()), Color.GRAY);
    }

    // ---- persistence (.nmoxweb3.json, the RackService idiom) ---------------------

    File projectDirOrNull() {
        // soft dependency by lookup (ledger 30): a null provider means the
        // rack is absent (plain tests, stripped platform) — no aim to read
        org.nmox.studio.core.spi.ProjectAim aim =
                org.nmox.studio.core.spi.ProjectAim.find();
        if (aim != null) {
            File dir = aim.projectDir();
            if (dir != null && dir.isDirectory()) {
                return dir;
            }
        }
        return null;
    }

    private File workspaceDir() {
        File dir = projectDirOrNull();
        return dir != null ? dir : new File(System.getProperty("user.home"));
    }

    private void reloadWorkspace() {
        // the read below must see every queued write — an A→B→A re-aim
        // bounce could otherwise read A's file before A's last save lands
        // (bounded ms drain; see SaveLane.flush)
        SAVES.flush(5, java.util.concurrent.TimeUnit.SECONDS);
        // the FILE READ rides RP, not the EDT (the apiclient
        // onProjectReaimed idiom): a slow or networked filesystem must
        // stall a worker, never the paint thread. State teardown waits
        // for the loaded workspace so the tab never shows an empty
        // in-between; the sequence makes the newest reload win an
        // overlapping re-aim/pulse burst.
        final File dir = workspaceDir();
        asked = dir;
        final long seq = ++reloadSeq;
        RP.post(() -> {
            // before the read: a pull that lands during it stays somebody else's
            org.nmox.studio.core.util.SelfWriteTracker.Stamp seen =
                    org.nmox.studio.core.util.SelfWriteTracker.Stamp.of(new File(dir, Web3WorkspaceIO.FILENAME));
            Web3WorkspaceIO.LoadOutcome outcome = Web3WorkspaceIO.loadGuarded(dir);
            boolean trusted = ChosenNetwork.isTrusted(dir);
            List<DeploymentRecord> unsaved = UnsavedDeployments.read(dir);
            SwingUtilities.invokeLater(() -> {
                if (seq != reloadSeq) {
                    return; // a newer reload superseded this read
                }
                takeUp(dir, unsaved);
                applyReloadedWorkspace(dir, outcome, seen, trusted);
            });
        });
    }

    /** EDT-confined: the reload seam; only {@link #reloadWorkspace} bumps it. */
    private long reloadSeq;

    /** EDT-confined: the directory the newest reload reads, which is bound when its answer comes. */
    private File asked;

    /**
     * EDT-confined: true while the bound {@code .nmoxweb3.json} exists and
     * could not be read, so the networks and the deployment address book
     * on screen are a stand-in rather than this project's workspace. Every
     * save refuses while it is set — the never-clobber law reaching the
     * case where there is nothing to compare against, because we hold none
     * of the file's bytes.
     */
    private boolean workspaceReadOnly;

    /** EDT: swaps the studio onto a freshly read workspace. */
    private void applyReloadedWorkspace(File dir, Web3WorkspaceIO.LoadOutcome outcome,
            org.nmox.studio.core.util.SelfWriteTracker.Stamp seen, boolean trusted) {
        if (!dir.equals(boundDir)) {
            oversight.gasModel.set(List.of()); // the last project's report
            artifacts = List.of(); // and its contracts: this one's own are listed when they are scanned
            eventMatcher = EventMatcher.empty();
            oversight.sizeModel.refresh();
        }
        boundDir = dir;
        Network previous = selectedNetwork();
        watch.stopWatch();
        session = null;
        networks.clear();
        deployments.clear();
        Web3WorkspaceIO.Workspace workspace = outcome.workspace();
        if (outcome.backup() != null) {
            // corrupt file: the IO layer copied it aside BEFORE handing us the
            // empty fallback — the address book survives in the .bak
            try {
                org.openide.awt.NotificationDisplayer.getDefault().notify(
                        Bundle.Web3StudioTopComponent_workspaceUnreadable(Web3WorkspaceIO.FILENAME),
                        javax.swing.UIManager.getIcon("OptionPane.warningIcon"),
                        Bundle.Web3StudioTopComponent_workspaceBackupKept(outcome.backup().getName()),
                        null);
            } catch (RuntimeException | LinkageError ignored) {
                // notifications unavailable (tests, stripped platform)
            }
        }
        networks.addAll(workspace.networks());
        deployments.addAll(workspace.deployments());
        // deployments a refused save could not write come back over the
        // file's own (3.4), newest first, unless the file already has them
        List<DeploymentRecord> unwritten = dir.equals(pendingDir)
                ? unwrittenOver(workspace.deployments()) : List.of();
        deployments.addAll(0, unwritten);
        imports.applyImported(workspace.imported());
        // A file we never read is never ours. Stamping it here unconditionally
        // was half of the loss; the other half is that saveWorkspace() writes
        // without consulting the stamp at all, so the studio needs an explicit
        // read-only bind rather than a comparison it cannot make — we hold
        // none of the file's bytes to compare.
        workspaceReadOnly = outcome.readOnly();
        // 3.4: git's unresolved merge conflict is its own reason, and says
        // so; so is a file a newer NMOX Studio wrote
        readOnlyText = outcome.conflicted()
                ? Bundle.Web3StudioTopComponent_workspaceConflicted(Web3WorkspaceIO.FILENAME)
                : outcome.newerFormat()
                ? Bundle.Web3StudioTopComponent_workspaceNewer(Web3WorkspaceIO.FILENAME)
                : Bundle.Web3StudioTopComponent_workspaceReadOnly(Web3WorkspaceIO.FILENAME);
        if (outcome.conflicted() || outcome.newerFormat()) {
            balloon(readOnlyText, null, false);
        }
        if (!outcome.renamedImported().isEmpty()) {
            // a keep-both merge left two imports with one name: both are
            // kept, and the rename is said, never only logged (3.4)
            balloon(Bundle.Web3StudioTopComponent_importedRenamed(
                    String.join(", ", outcome.renamedImported())), null, false);
        }
        if (!workspaceReadOnly) {
            selfWrites.noteSync(seen);
        }
        rebuildNetworksBranch();
        rebuildDeploymentsBranch();
        deploymentsModel.refresh();
        watch.refreshWatchFilter();
        interact.rebuildInteract();
        publishSearch();
        // keep the user's network if the reloaded list still has it —
        // an external edit that adds a deployment must not yank the combo
        refreshNetworkCombo(ChosenNetwork.after(previous, networks, trusted));
        rescan();
        restartPulseIfOpen();
        if (workspaceReadOnly) {
            // said last so the rescan's own status does not bury it
            status(readOnlyText, FAIL_RED);
            if (!unwritten.isEmpty()) {
                sayDeploymentUnsaved(unwritten.get(0));
            }
        } else if (!unwritten.isEmpty()) {
            // the file changed under a deployment that could not be written:
            // it is written now, onto the version that is there
            saveWorkspace();
        }
    }

    /**
     * EDT: a contract now exists on a chain — put it in the address book and
     * save. The record is held in {@link #pendingDeployments} until a write
     * carries it (3.4): a refused save (a read-only file, a teammate's
     * version first) must not lose a live contract's address, and while the
     * file cannot be written the address is said, not only listed.
     */
    void recordDeployment(DeploymentRecord record) {
        deployments.add(0, record);
        if (!java.util.Objects.equals(pendingDir, boundDir())) {
            pendingDeployments.clear();
        }
        pendingDir = boundDir();
        pendingDeployments.add(0, record);
        File dir = pendingDir;
        SAVES.save(() -> UnsavedDeployments.keep(dir, record));
        saveWorkspace();
        rebuildDeploymentsBranch();
        deploymentsModel.refresh();
        watch.refreshWatchFilter();
        watch.updateWatchAddresses();
        publishSearch();
        if (workspaceReadOnly) {
            sayDeploymentUnsaved(record);
        }
    }

    /**
     * EDT: {@link #recordDeployment} for a contract deployed from {@code of},
     * the project this window read when Deploy was pressed. It may read
     * another by the time the receipt comes; the address belongs in the book
     * of the project that deployed it. The balloon that says it was deployed
     * names the address in any case.
     */
    void recordDeployment(DeploymentRecord record, File of) {
        if (of.equals(boundDir())) {
            recordDeployment(record);
            return;
        }
        SAVES.save(() -> {
            UnsavedDeployments.keep(of, record);
            try {
                if (Web3WorkspaceIO.addDeployment(of, record)) {
                    UnsavedDeployments.settled(of, List.of(record));
                    // that project may be on its way back into the window, read before this write
                    SwingUtilities.invokeLater(() -> {
                        if (of.equals(asked)) {
                            reloadWorkspace();
                        }
                    });
                    return;
                }
            } catch (IOException failed) {
                java.util.logging.Logger.getLogger(Web3StudioTopComponent.class.getName())
                        .log(java.util.logging.Level.WARNING, "Contract Studio could not write the book of " + of, failed);
            }
            // kept, and written when that project is read again
            SwingUtilities.invokeLater(() -> balloon(Bundle.Web3StudioTopComponent_deploymentUnsaved(
                    record.contractName(), record.address(), new File(of, Web3WorkspaceIO.FILENAME).getPath()),
                    record.address(), false));
        });
    }

    /**
     * EDT, before the workspace of {@code dir} is applied: the deployments an
     * earlier window could not write, or this one for a project it had left,
     * are pending again.
     */
    private void takeUp(File dir, List<DeploymentRecord> kept) {
        if (kept.isEmpty()) {
            return;
        }
        if (!dir.equals(pendingDir)) {
            pendingDeployments.clear();
            pendingDir = dir;
        }
        kept.stream().filter(r -> !pendingDeployments.contains(r)).forEach(pendingDeployments::add);
    }

    /** The {@link #pendingDeployments} the file {@code onDisk} does not already hold. */
    private List<DeploymentRecord> unwrittenOver(List<DeploymentRecord> onDisk) {
        List<DeploymentRecord> missing = new ArrayList<>();
        for (DeploymentRecord pending : pendingDeployments) {
            boolean there = false;
            for (DeploymentRecord record : onDisk) {
                there |= record.address().equalsIgnoreCase(pending.address())
                        && record.networkName().equals(pending.networkName());
            }
            if (!there) {
                missing.add(pending);
            }
        }
        return missing;
    }

    /** Says the one thing a refused save must not lose: where the contract lives. */
    private void sayDeploymentUnsaved(DeploymentRecord record) {
        String said = Bundle.Web3StudioTopComponent_deploymentUnsaved(record.contractName(),
                record.address(), Web3WorkspaceIO.FILENAME);
        status(said, FAIL_RED);
        balloon(said, record.address(), false);
    }

    /** What the status line says while {@link #workspaceReadOnly} holds (3.4: which reason). */
    private String readOnlyText = "";

    /**
     * Writes networks AND deployments together — adding one never
     * clobbers the other. EDT: both lists are EDT-confined, so the JSON
     * snapshot is taken here (secret URLs already stripped by toJson)
     * and only the disk write rides the save lane (debt #16).
     */
    private void saveWorkspace() {
        if (workspaceReadOnly) {
            // the bound .nmoxweb3.json exists and could not be read, so the
            // lists above are a stand-in: writing them would replace every
            // network and the whole deployment address book with nothing.
            // The refusal speaks rather than failing silently. (3.4: so does
            // a file holding git's merge conflict, in its own words.)
            status(readOnlyText, FAIL_RED);
            return;
        }
        File file = new File(boundDir(), Web3WorkspaceIO.FILENAME);
        String json = Web3WorkspaceIO.toJson(
                new Web3WorkspaceIO.Workspace(networks, deployments, imports.importedContracts));
        List<DeploymentRecord> carried = List.copyOf(pendingDeployments);
        SAVES.save(() -> {
            if (writeSnapshot(file, json) && !carried.isEmpty()) {
                UnsavedDeployments.settled(file.getParentFile(), carried);
                SwingUtilities.invokeLater(() -> pendingDeployments.removeAll(carried));
            }
        });
    }

    /** EDT. {@link #saveWorkspace} for the window's parts, with every refusal it makes. */
    void saveChanges() {
        saveWorkspace();
    }

    /**
     * Save lane only: the write and its self-stamp are ONE task, so a
     * lane-ordered pulse verdict can never see the write without the
     * stamp.
     */
    private boolean writeSnapshot(File file, String json) {
        // 3.4: asked here, on the lane, immediately before the write — the
        // load was the only check, so a conflict landing after it was
        // replaced by this window's pre-merge address book
        org.nmox.studio.core.util.SelfWriteTracker.OnDisk onDisk = selfWrites.beforeWrite(
                file, org.nmox.studio.core.util.BoundedReads.DEFAULT_MAX_BYTES);
        if (onDisk != org.nmox.studio.core.util.SelfWriteTracker.OnDisk.OURS) {
            SwingUtilities.invokeLater(() -> writeRefused(onDisk));
            return false;
        }
        try {
            org.nmox.studio.core.util.AtomicFiles.writeString(file.toPath(), json);
            selfWrites.noteSync(file);
            saveFailureNotified = false;
            return true;
        } catch (Exception ex) {
            java.util.logging.Logger.getLogger(Web3StudioTopComponent.class.getName())
                    .log(java.util.logging.Level.WARNING, "Web3 workspace save failed", ex);
            if (!saveFailureNotified) {
                saveFailureNotified = true;
                org.openide.awt.NotificationDisplayer.getDefault().notify(
                        Bundle.Web3StudioTopComponent_saveFailedTitle(),
                        javax.swing.UIManager.getIcon("OptionPane.warningIcon"),
                        Bundle.Web3StudioTopComponent_saveFailedDetail(ex.getMessage()),
                        null);
            }
            return false;
        }
    }

    /**
     * EDT: a save found somebody else's bytes on disk and wrote nothing (the
     * Task Board's rule). The file is read again as it is: a conflicted one
     * binds read-only and says so; a merely changed one names the change
     * that could not be written. A deployment that could not be written is
     * the exception — it is carried over the reload and written onto the
     * version that is there (or kept on screen, with its address said,
     * while the file cannot be written).
     */
    private void writeRefused(org.nmox.studio.core.util.SelfWriteTracker.OnDisk onDisk) {
        reloadWorkspace();
        if (onDisk == org.nmox.studio.core.util.SelfWriteTracker.OnDisk.CHANGED) {
            String said = Bundle.Web3StudioTopComponent_notWrittenReloaded(Web3WorkspaceIO.FILENAME);
            status(said, FAIL_RED);
            balloon(said, null, false);
        }
    }

    // ---- Quick Search entry points -------------------------------------------------

    void publishSearch() {
        Web3SearchProvider.publish(List.copyOf(artifacts), List.copyOf(deployments));
    }

    /** Selects the artifact under Contracts, opening Interact on it. Quick Search's door. */
    public void selectContract(String contractName) {
        for (int i = 0; i < contractsNode.getChildCount(); i++) {
            DefaultMutableTreeNode child =
                    (DefaultMutableTreeNode) contractsNode.getChildAt(i);
            if (child.getUserObject() instanceof ContractArtifact artifact
                    && artifact.name().equals(contractName)) {
                TreePath path = new TreePath(child.getPath());
                tree.setSelectionPath(path);
                tree.scrollPathToVisible(path);
                return;
            }
        }
    }

    /** Selects the deployment in the tree (attaching Interact to it). Quick Search's door. */
    public void selectDeployment(DeploymentRecord record) {
        for (int i = 0; i < deploymentsNode.getChildCount(); i++) {
            DefaultMutableTreeNode child =
                    (DefaultMutableTreeNode) deploymentsNode.getChildAt(i);
            if (child.getUserObject() instanceof DeploymentRecord candidate
                    && candidate.address().equals(record.address())
                    && candidate.networkName().equals(record.networkName())) {
                TreePath path = new TreePath(child.getPath());
                tree.setSelectionPath(path);
                tree.scrollPathToVisible(path);
                return;
            }
        }
        interact.attachDeployment(record); // not in the tree (stale index): attach directly
    }

    // ---- lifecycle -----------------------------------------------------------------

    private void attachRackListener() {
        org.nmox.studio.core.spi.ProjectAim aim =
                org.nmox.studio.core.spi.ProjectAim.find();
        if (aim == null) {
            return; // rack absent (plain tests): no project switches to follow
        }
        aim.addListener(rackListener);
        rackListenerAttached = true;
    }

    /**
     * The ambient aim selection (tech-debt ledger 72, closed v2.186.0).
     * Until this window published one, pressing ^F6 or opening the Team
     * menu while Contract Studio was focused greyed for every project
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
        if (rescanPending) {
            rescanPending = false;
            rescan();
        }
    }

    @Override
    protected void componentHidden() {
        aimFollower.hidden();
    }

    /** The initial load happened; re-aims arrive via the rack listener. */
    private boolean loadedOnce;

    @Override
    public void componentOpened() {
        if (!rackListenerAttached) {
            attachRackListener();
        }
        if (!loadedOnce) {
            // first open after construction: exactly one initial load, and it
            // must precede the chain auto-connect (which reads the networks).
            // rescan() inside stays showing-gated — hidden tabs still defer.
            loadedOnce = true;
            reloadWorkspace();
        }
        if (chainAutoConnect == null) {
            org.nmox.studio.core.spi.LiveServings servings =
                    org.nmox.studio.core.spi.LiveServings.find();
            if (servings != null) {
                chainAutoConnect = new org.nmox.studio.web3.engine.ChainAutoConnect(
                        servings, new ChainSeam());
            }
            // null: rack absent (plain tests, stripped platform) — the
            // manual network combo still works
        }
        if (chainAutoConnect != null) {
            chainAutoConnect.attach();
            // a chain that started while the tab was closed still connects;
            // the snapshot read belongs off the EDT
            org.nmox.studio.web3.engine.ChainAutoConnect poker = chainAutoConnect;
            RP.post(poker::refresh);
        }
        restartPulseIfOpen();
    }

    @Override
    public void componentClosed() {
        // detaches too, and resets the equality guard so a reopen
        // re-publishes even the same aim
        aimFollower.closed();
        // a write may sit queued on the save lane (every edit saves the
        // moment it is made) — drain it before the studio is torn down
        // (bounded; see SaveLane.flush)
        SAVES.flush(5, java.util.concurrent.TimeUnit.SECONDS);
        watch.stopWatch();
        stopPulse();
        if (chainAutoConnect != null) {
            chainAutoConnect.detach();
        }
        if (rackListenerAttached) {
            org.nmox.studio.core.spi.ProjectAim aim =
                    org.nmox.studio.core.spi.ProjectAim.find();
            if (aim != null) {
                aim.removeListener(rackListener);
            }
            rackListenerAttached = false;
        }
    }

    /**
     * (Re)aims the pulse at the current project — from componentOpened
     * and from every workspace reload (the project may have switched).
     * No project or a closed tab means no pulse at all.
     */
    private void restartPulseIfOpen() {
        stopPulse();
        if (!isOpened()) {
            return;
        }
        File dir = projectDirOrNull();
        if (dir == null) {
            return;
        }
        pulse = new org.nmox.studio.web3.engine.ArtifactPulse(dir,
                new File(dir, Web3WorkspaceIO.FILENAME), new PulseSink());
        pulse.start(org.nmox.studio.web3.engine.ArtifactPulse.DEFAULT_INTERVAL_MS);
    }

    private void stopPulse() {
        if (pulse != null) {
            pulse.stop();
            pulse = null;
        }
    }

    /** What the auto-connector drives — the exact paths the combo uses. */
    private final class ChainSeam implements org.nmox.studio.web3.engine.ChainAutoConnect.Chain {

        @Override
        public String selectedUrl() {
            Network network = selectedNetwork();
            return network == null || network.secretUrl() ? null : network.plainUrl();
        }

        @Override
        public boolean connected() {
            return connected;
        }

        @Override
        public void connect() {
            networkSelected(); // the same connect/re-poll the combo re-select did
        }

        @Override
        public void disconnect() {
            // the existing not-connected state, no dialogs: chip greys,
            // write gates follow; a running Watch fails-and-greys on its own
            connected = false;
            accounts = List.of();
            chip(NOT_CONNECTED, Color.GRAY);
            refreshFromCombo();
            refreshSessionAccounts();
            watch.updateWatchAddresses();
        }
    }

    /** Pulse-thread callbacks marshalled onto the EDT. */
    private final class PulseSink implements org.nmox.studio.web3.engine.ArtifactPulse.Sink {

        @Override
        public void artifactsChanged() {
            SwingUtilities.invokeLater(Web3StudioTopComponent.this::autoRescan);
        }

        @Override
        public void workspaceChanged(long mtime, long size) {
            if (!selfWrites.isForeign(mtime, size)) {
                return; // our own save — the tracker already knows this stamp
            }
            // the authoritative re-check rides the save lane: it queues
            // behind any write+stamp pair the tick may have raced, so our
            // own save mid-landing never counts as foreign (debt #16)
            SAVES.classify(() -> {
                if (!selfWrites.isForeign(mtime, size)) {
                    return; // our own save, caught mid-landing by the tick
                }
                SwingUtilities.invokeLater(() -> {
                    if (!selfWrites.isForeign(mtime, size)) {
                        return; // our save landed between verdict and dispatch
                    }
                    // networks and deployments persist the moment they change —
                    // there is no dirty in-memory state to clobber, so reload silently
                    reloadWorkspace();
                    balloon(Bundle.Web3StudioTopComponent_reloadedTitle(Web3WorkspaceIO.FILENAME),
                            Bundle.Web3StudioTopComponent_reloadedDetail(), true);
                });
            });
        }
    }

    void status(String message, Color color) {
        statusLabel.setForeground(color);
        statusLabel.setText(PlainText.plain(message));
        org.openide.awt.StatusDisplayer.getDefault().setStatusText(org.nmox.studio.core.util.PlainStatus.text(message));
    }

    /** Async outcomes land as balloons too — the DB Studio feedback idiom. */
    static void balloon(String title, String detail, boolean ok) {
        javax.swing.Icon icon = javax.swing.UIManager.getIcon(
                ok ? "OptionPane.informationIcon" : "OptionPane.errorIcon");
        org.openide.awt.NotificationDisplayer.getDefault().notify(
                title, icon, detail == null ? "" : detail, null,
                ok ? org.openide.awt.NotificationDisplayer.Priority.LOW
                        : org.openide.awt.NotificationDisplayer.Priority.NORMAL);
    }

    /** Appends to the log strip, keeping roughly the last 100k characters. */
    void appendLog(String text) {
        logArea.append(text);
        int over = logArea.getDocument().getLength() - 100_000;
        if (over > 0) {
            logArea.replaceRange("", 0, over);
        }
        logArea.setCaretPosition(logArea.getDocument().getLength());
    }

    static String esc(String s) {
        return PlainText.escape(s);
    }

    /** The three fixed branches of the tree. */
    private enum Branch {
        NETWORKS(Bundle.Web3StudioTopComponent_branchNetworks()),
        CONTRACTS(Bundle.Web3StudioTopComponent_branchContracts()),
        DEPLOYMENTS(Bundle.Web3StudioTopComponent_branchDeployments());

        final String label;

        Branch(String label) {
            this.label = label;
        }
    }

    // ---- renderers ----------------------------------------------------------------

    /** Networks bold-branch tree: contracts carry their size verdict color. */
    private final class Web3TreeRenderer extends DefaultTreeCellRenderer {

        @Override
        public Component getTreeCellRendererComponent(JTree t, Object value, boolean sel,
                boolean expanded, boolean leaf, int row, boolean focus) {
            super.getTreeCellRendererComponent(t, value, sel, expanded, leaf, row, focus);
            Object userObject = value instanceof DefaultMutableTreeNode node
                    ? node.getUserObject() : null;
            if (userObject instanceof Branch branch) {
                setText("<html><b>" + branch.label + "</b></html>");
            } else if (userObject instanceof Network network) {
                boolean active = network.equals(selectedNetwork());
                // one left-to-right embedding (LRE…PDF) around name and badge:
                // in a right-to-left tree the badge's closing parenthesis and
                // chain id otherwise swapped places, `(anvil) (31337السلسلة )`
                setText("<html>‪" + (active ? "<b>" : "") + esc(network.name())
                        + (active ? "</b>" : "")
                        + " <font color='#8a8a8a'>("
                        + Bundle.Web3StudioTopComponent_chainBadge(String.valueOf(network.chainId()))
                        + (network.secretUrl()
                                ? " " + Bundle.Web3StudioTopComponent_keyringBadge() : "")
                        + ")</font>‬</html>");
            } else if (userObject instanceof ContractArtifact artifact) {
                ContractSizeCheck.Verdict verdict = ContractSizeCheck.check(artifact);
                String dot = verdict.over() ? "#E24B4A"
                        : verdict.pct() >= 80.0 ? "#C9932B" : "#4EC98B";
                setText(String.format(Locale.ROOT,
                        "<html><font color='%s'>●</font> %s <font color='#8a8a8a'>(%.1f%%)</font></html>",
                        dot, esc(artifact.name()), verdict.pct()));
            } else if (userObject instanceof AbiEntry entry) {
                switch (entry.kind()) {
                    case FUNCTION -> setText((entry.readOnly() ? "ƒ " : "✎ ")
                            + entry.signature());
                    case EVENT -> setText("event " + entry.signature());
                    case CONSTRUCTOR -> setText("constructor" + entry.signature());
                    default -> setText("error " + entry.signature());
                }
            } else if (userObject instanceof DeploymentRecord record) {
                setText("<html>" + esc(record.contractName()) + " @ "
                        + esc(DisplayValues.shortAddress(record.address()))
                        + " <font color='#8a8a8a'>(" + esc(record.networkName())
                        + ")</font></html>");
            } else if (userObject instanceof String placeholder) {
                setText("<html><i><font color='#8a8a8a'>" + esc(placeholder)
                        + "</font></i></html>");
            }
            return this;
        }
    }

    /** Network combo entries: name plus a gray chain badge. */
    static final class NetworkRenderer extends DefaultListCellRenderer {

        @Override
        public Component getListCellRendererComponent(JList<?> list, Object value,
                int index, boolean isSelected, boolean cellHasFocus) {
            super.getListCellRendererComponent(list, value, index, isSelected, cellHasFocus);
            if (value instanceof Network network && index < 0) {
                // v2.164.0: the CLOSED combo names the network only. Its width
                // is capped, and an HTML label narrower than its text wraps —
                // the chain badge fell onto a second, clipped line once the
                // toolbar grew; the connection chip beside it already reads
                // "chain N · block M", so the badge said nothing new there
                setText("\u202A" + network.name() + "\u202C");
            } else if (value instanceof Network network) {
                // left-to-right embedding, as in the tree renderer above
                setText("<html>‪" + esc(network.name())
                        + " <font color='#8a8a8a'>("
                        + Bundle.Web3StudioTopComponent_chainBadge(String.valueOf(network.chainId()))
                        + ")</font>‬</html>");
            }
            return this;
        }
    }

    /** The address book table; ages via {@link DisplayValues#age}. */
    private final class DeploymentsModel extends AbstractTableModel {

        private final String[] columns = {Bundle.Web3StudioTopComponent_columnContract(),
            Bundle.Web3StudioTopComponent_columnAddress(), Bundle.Web3StudioTopComponent_columnNetwork(), Bundle.Web3StudioTopComponent_columnBlock(),
            Bundle.Web3StudioTopComponent_columnAge()};

        void refresh() {
            fireTableDataChanged();
        }

        @Override
        public int getRowCount() {
            return deployments.size();
        }

        @Override
        public int getColumnCount() {
            return columns.length;
        }

        @Override
        public String getColumnName(int column) {
            return columns[column];
        }

        @Override
        public Object getValueAt(int rowIndex, int columnIndex) {
            DeploymentRecord record = deployments.get(rowIndex);
            return switch (columnIndex) {
                case 0 -> record.contractName();
                case 1 -> record.address();
                case 2 -> record.networkName();
                case 3 -> String.valueOf(record.blockNumber());
                default -> DisplayValues.age(record.timestampMillis(),
                        System.currentTimeMillis());
            };
        }
    }
}
