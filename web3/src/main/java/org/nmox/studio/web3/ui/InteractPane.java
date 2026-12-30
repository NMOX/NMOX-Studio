package org.nmox.studio.web3.ui;

import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;
import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTextField;
import javax.swing.SwingUtilities;
import org.nmox.studio.core.util.PlainText;
import org.nmox.studio.web3.engine.AbiCodec;
import org.nmox.studio.web3.engine.DisplayValues;
import org.nmox.studio.web3.engine.ErcStandards;
import org.nmox.studio.web3.engine.InteractSession;
import org.nmox.studio.web3.engine.JsonRpcClient;
import org.nmox.studio.web3.engine.ReceiptWaiter;
import org.nmox.studio.web3.model.AbiEntry;
import org.nmox.studio.web3.model.AbiParam;
import org.nmox.studio.web3.model.ContractArtifact;
import org.nmox.studio.web3.model.DeploymentRecord;
import org.nmox.studio.web3.model.Network;
import org.openide.DialogDisplayer;
import org.openide.NotifyDescriptor;
import org.openide.util.NbBundle.Messages;

import static org.nmox.studio.web3.ui.Web3StudioTopComponent.ACCENT;
import static org.nmox.studio.web3.ui.Web3StudioTopComponent.AMBER;
import static org.nmox.studio.web3.ui.Web3StudioTopComponent.FAIL_RED;
import static org.nmox.studio.web3.ui.Web3StudioTopComponent.MONO;
import static org.nmox.studio.web3.ui.Web3StudioTopComponent.NOT_CONNECTED;
import static org.nmox.studio.web3.ui.Web3StudioTopComponent.OK_GREEN;
import static org.nmox.studio.web3.ui.Web3StudioTopComponent.RP;
import static org.nmox.studio.web3.ui.Web3StudioTopComponent.balloon;
import static org.nmox.studio.web3.ui.Web3StudioTopComponent.esc;

/**
 * The Interact tab: the form that deploys a contract, the functions of a
 * deployed one, and the three things they do: a free call, a send and a
 * deploy. A send and a deploy change a chain, so both go one way: refused
 * while another waits for its receipt, refused without a connection or an
 * account of the node's, encoded first, and asked about last, in the words of
 * what is about to go, unless the endpoint is on this machine. What was asked
 * about is what is sent: the client, the account and the data are read before
 * the question and used after it.
 *
 * <p>The open session is the window's, because a build, a reload and a
 * change of network all end or change it.
 */
@Messages({
    "Web3StudioTopComponent_selectSomething=Select a contract or a deployment in the tree.",
    "Web3StudioTopComponent_deployTitle=Deploy {0}",
    "Web3StudioTopComponent_valueEthA11y=Value in ETH",
    "Web3StudioTopComponent_valueEthTip=ETH to send with the deployment, like 0.5",
    "Web3StudioTopComponent_valueEthRow=Value (ETH):",
    "Web3StudioTopComponent_fromRow=From:",
    "Web3StudioTopComponent_deploy=Deploy",
    "Web3StudioTopComponent_sendTip=eth_sendTransaction with the node's unlocked account",
    "Web3StudioTopComponent_attachToAddress=Attach to address\u2026",
    "Web3StudioTopComponent_attachTip=Interact with an already-deployed instance",
    "Web3StudioTopComponent_noFunctions=This ABI declares no functions.",
    "Web3StudioTopComponent_eventsHeader=Events (decoded live in the Watch tab):",
    "Web3StudioTopComponent_valueEthInline=value (ETH):",
    "Web3StudioTopComponent_call=CALL",
    "Web3StudioTopComponent_send=SEND",
    "Web3StudioTopComponent_callTip=eth_call \u2014 free, read-only",
    "Web3StudioTopComponent_argFallbackName=arg",
    "Web3StudioTopComponent_paramLabel={0} ({1}):",
    "Web3StudioTopComponent_remoteEndpoint=a remote endpoint",
    "Web3StudioTopComponent_broadcastQuestion={0} will broadcast a REAL transaction to {1}"
        + " \u2014 a non-local endpoint. There is no undo.",
    "Web3StudioTopComponent_broadcastTitle=Broadcast transaction?",
    "Web3StudioTopComponent_txInFlight=A transaction is in flight \u2014 wait for its receipt",
    "Web3StudioTopComponent_deployingVerb=Deploying {0}",
    "Web3StudioTopComponent_deployCancelled=Deploy cancelled",
    "Web3StudioTopComponent_deploying=Deploying\u2026",
    "Web3StudioTopComponent_deployingStatus=Deploying {0}\u2026",
    "Web3StudioTopComponent_deployedHeadline={0} deployed at {1} (block {2})",
    "Web3StudioTopComponent_calling=calling\u2026",
    "Web3StudioTopComponent_callNoReturn=OK (no return value)",
    "Web3StudioTopComponent_callResult=\u2192 {0}",
    "Web3StudioTopComponent_sendVerb=SEND {0}()",
    "Web3StudioTopComponent_sendCancelled=Send cancelled",
    "Web3StudioTopComponent_sending=sending\u2026",
    "Web3StudioTopComponent_sendingStatus=Sending {0}()\u2026",
    "Web3StudioTopComponent_sendResult={0}(): {1}",
    "Web3StudioTopComponent_attachPrompt=Contract address (0x\u2026):",
    "Web3StudioTopComponent_attachDialogTitle=Attach {0} to Address",
    "Web3StudioTopComponent_attachedStatus=Attached {0} to {1}",
    "Web3StudioTopComponent_notAnAddressLong=That isn't an address \u2014 expected 0x followed by 40 hex digits.",
    "Web3StudioTopComponent_noArtifactNamed=No artifact named {0} in this project \u2014 Compile or "
        + "Rescan first, then select the deployment again.",
    "Web3StudioTopComponent_deploymentOnOtherNetwork=Note: this deployment was recorded on {0}"
        + " \u2014 calls go to {1}"
})
final class InteractPane {

    private final Web3StudioTopComponent window;

    InteractPane(Web3StudioTopComponent window) {
        this.window = window;
    }

    /** True while a send/deploy waits for its receipt; serializes writes. */
    private boolean running;
    private final JPanel interactPanel = new JPanel(new BorderLayout());

    JComponent buildInteractTab() {
        showInteractHint(Bundle.Web3StudioTopComponent_selectSomething());
        return interactPanel;
    }

    private void showInteractHint(String text) {
        interactPanel.removeAll();
        JLabel hint = new JLabel(PlainText.plain(text));
        hint.setForeground(Color.GRAY);
        hint.setBorder(BorderFactory.createEmptyBorder(16, 16, 16, 16));
        interactPanel.add(hint, BorderLayout.NORTH);
        interactPanel.revalidate();
        interactPanel.repaint();
    }

    void openInteractFor(InteractSession newSession) {
        window.session = newSession;
        window.tokenStrip.tokenDecimals = null; // the next strip read re-learns it (v1.172.0)
        rebuildInteract();
        window.tabs.setSelectedIndex(0);
    }

    void rebuildInteract() {
        InteractSession s = window.session;
        if (s == null) {
            showInteractHint(Bundle.Web3StudioTopComponent_selectSomething());
            return;
        }
        interactPanel.removeAll();
        interactPanel.add(s.attached() ? buildFunctionList(s) : buildDeployForm(s),
                BorderLayout.CENTER);
        if (s.attached()) {
            JComponent strip = window.tokenStrip.buildTokenStrip(s);
            if (strip != null) {
                interactPanel.add(strip, BorderLayout.NORTH);
            }
        }
        interactPanel.revalidate();
        interactPanel.repaint();
    }

    /** The constructor/deploy form for an un-attached artifact. */
    private JComponent buildDeployForm(InteractSession s) {
        JPanel form = new JPanel(new GridBagLayout());
        form.setBorder(BorderFactory.createEmptyBorder(12, 12, 12, 12));
        int row = 0;

        JLabel title = new JLabel(Bundle.Web3StudioTopComponent_deployTitle(s.artifact().name()));
        title.setFont(title.getFont().deriveFont(Font.BOLD, 14f));
        addFormRow(form, row++, title);
        if (!s.artifact().sourcePath().isEmpty()) {
            JLabel source = new JLabel(PlainText.plain(s.artifact().sourcePath()));
            source.setForeground(Color.GRAY);
            addFormRow(form, row++, source);
        }

        String reason = s.deployDisabledReason();
        if (reason != null) {
            JLabel why = new JLabel("<html>" + esc(reason) + "</html>");
            why.setForeground(FAIL_RED);
            addFormRow(form, row++, why);
        }

        List<JTextField> argFields = new ArrayList<>();
        for (AbiParam param : s.constructorParams()) {
            JTextField field = org.nmox.studio.core.util.TextDirection.keepLeftToRight(new JTextField(24));
            field.setFont(MONO);
            field.getAccessibleContext().setAccessibleName(paramLabel(param));
            field.setToolTipText(PlainText.plain(AbiCodec.inputShape(param)));
            argFields.add(field);
            addLabeledRow(form, row++, paramLabel(param), field);
        }
        if (s.constructorHint() != null) {
            JLabel hint = new JLabel(PlainText.plain(s.constructorHint()));
            hint.setForeground(Color.GRAY);
            addFormRow(form, row++, hint);
        }

        JTextField valueField = null;
        if (s.constructorPayable()) {
            valueField = org.nmox.studio.core.util.TextDirection.keepLeftToRight(new JTextField(10));
            valueField.setFont(MONO);
            valueField.getAccessibleContext().setAccessibleName(Bundle.Web3StudioTopComponent_valueEthA11y());
            valueField.setToolTipText(Bundle.Web3StudioTopComponent_valueEthTip());
            addLabeledRow(form, row++, Bundle.Web3StudioTopComponent_valueEthRow(), valueField);
        }

        addLabeledRow(form, row++, Bundle.Web3StudioTopComponent_fromRow(), window.fromCombo);

        JButton deployButton = new JButton(Bundle.Web3StudioTopComponent_deploy());
        deployButton.setForeground(ACCENT);
        deployButton.setEnabled(reason == null && window.connected);
        deployButton.setToolTipText(PlainText.plain(reason != null ? reason
                : window.connected ? Bundle.Web3StudioTopComponent_sendTip()
                        : NOT_CONNECTED));
        JButton attachButton = new JButton(Bundle.Web3StudioTopComponent_attachToAddress());
        attachButton.setToolTipText(Bundle.Web3StudioTopComponent_attachTip());
        JLabel result = new JLabel(" ");
        JPanel buttons = new JPanel(new FlowLayout(FlowLayout.LEADING, 6, 0));
        buttons.add(deployButton);
        buttons.add(attachButton);
        addFormRow(form, row++, buttons);
        addFormRow(form, row, result);

        JTextField valueRef = valueField;
        deployButton.addActionListener(e -> deploy(s, argFields, valueRef, result));
        attachButton.addActionListener(e -> attachToAddress(s));

        JPanel wrapper = new JPanel(new BorderLayout());
        wrapper.add(form, BorderLayout.NORTH);
        return new JScrollPane(wrapper);
    }

    /** The function list for an attached instance. */
    private JComponent buildFunctionList(InteractSession s) {
        JPanel list = new JPanel();
        list.setLayout(new BoxLayout(list, BoxLayout.PAGE_AXIS));
        list.setBorder(BorderFactory.createEmptyBorder(12, 12, 12, 12));

        JLabel title = new JLabel(PlainText.plain(s.artifact().name() + " @ "
                + DisplayValues.shortAddress(s.address())));
        title.setFont(title.getFont().deriveFont(Font.BOLD, 14f));
        list.add(leftAligned(title));

        String sendReason = s.sendDisabledReason();
        if (sendReason != null) {
            JLabel why = new JLabel("<html>" + esc(sendReason) + "</html>");
            why.setForeground(AMBER);
            list.add(leftAligned(why));
        } else if (!s.writeFunctions().isEmpty()) {
            JPanel fromRow = new JPanel(new FlowLayout(FlowLayout.LEADING, 6, 0));
            fromRow.add(new JLabel(Bundle.Web3StudioTopComponent_fromRow()));
            fromRow.add(window.fromCombo); // single-parented: only one form shows at a time
            list.add(leftAligned(fromRow));
        }
        list.add(Box.createVerticalStrut(8));

        for (AbiEntry function : s.readFunctions()) {
            list.add(leftAligned(functionRow(s, function, null)));
        }
        for (AbiEntry function : s.writeFunctions()) {
            list.add(leftAligned(functionRow(s, function, sendReason)));
        }
        if (s.artifact().functions().isEmpty()) {
            JLabel none = new JLabel(Bundle.Web3StudioTopComponent_noFunctions());
            none.setForeground(Color.GRAY);
            list.add(leftAligned(none));
        }

        if (!s.artifact().events().isEmpty()) {
            list.add(Box.createVerticalStrut(8));
            JLabel eventsHeader = new JLabel(Bundle.Web3StudioTopComponent_eventsHeader());
            eventsHeader.setForeground(Color.GRAY);
            list.add(leftAligned(eventsHeader));
            for (AbiEntry event : s.artifact().events()) {
                JLabel eventLabel = new JLabel("  " + event.signature());
                eventLabel.setForeground(Color.GRAY);
                eventLabel.setFont(MONO);
                list.add(leftAligned(eventLabel));
            }
        }

        JPanel wrapper = new JPanel(new BorderLayout());
        wrapper.add(list, BorderLayout.NORTH);
        return new JScrollPane(wrapper);
    }

    /** One function's row: marker + name, arg fields, CALL/SEND, result label. */
    private JPanel functionRow(InteractSession s, AbiEntry function, String sendReason) {
        boolean read = function.readOnly();
        JPanel rowPanel = new JPanel(new FlowLayout(FlowLayout.LEADING, 6, 2));
        JLabel name = new JLabel(PlainText.plain((read ? "ƒ " : "✎ ") + function.name()));
        name.setFont(MONO.deriveFont(Font.BOLD));
        name.setToolTipText(PlainText.plain(function.signature() + " · " + function.stateMutability()));
        rowPanel.add(name);

        List<JTextField> argFields = new ArrayList<>();
        for (AbiParam param : function.inputs()) {
            JLabel label = new JLabel(PlainText.plain(paramLabel(param)));
            label.setForeground(Color.GRAY);
            rowPanel.add(label);
            JTextField field = org.nmox.studio.core.util.TextDirection.keepLeftToRight(new JTextField(10));
            field.setFont(MONO);
            field.getAccessibleContext().setAccessibleName(label.getText());
            field.setToolTipText(PlainText.plain(AbiCodec.inputShape(param)));
            argFields.add(field);
            rowPanel.add(field);
        }

        JTextField valueField = null;
        if (!read && "payable".equals(function.stateMutability())) {
            JLabel valueLabel = new JLabel(Bundle.Web3StudioTopComponent_valueEthInline());
            valueLabel.setForeground(Color.GRAY);
            rowPanel.add(valueLabel);
            valueField = org.nmox.studio.core.util.TextDirection.keepLeftToRight(new JTextField(6));
            valueField.setFont(MONO);
            valueField.getAccessibleContext().setAccessibleName(Bundle.Web3StudioTopComponent_valueEthA11y());
            rowPanel.add(valueField);
        }

        JButton action = new JButton(PlainText.plain(read ? Bundle.Web3StudioTopComponent_call() : Bundle.Web3StudioTopComponent_send()));
        JLabel result = new JLabel(" ");
        if (read) {
            action.setToolTipText(Bundle.Web3StudioTopComponent_callTip());
            action.addActionListener(e -> call(s, function, argFields, result));
        } else {
            action.setEnabled(sendReason == null && window.connected);
            action.setToolTipText(PlainText.plain(sendReason != null ? sendReason
                    : window.connected ? Bundle.Web3StudioTopComponent_sendTip()
                            : NOT_CONNECTED));
            JTextField valueRef = valueField;
            action.addActionListener(e -> send(s, function, argFields, valueRef, result));
        }
        rowPanel.add(action);
        rowPanel.add(result);
        return rowPanel;
    }

    /**
     * "name (type):" — and for a struct the type is the literal shape the
     * field takes, {@code order ([to: address, amount: uint256]):}, so the
     * component names and order are on screen where the value is typed.
     */
    private static String paramLabel(AbiParam param) {
        String name = param.name() == null || param.name().isBlank()
                ? Bundle.Web3StudioTopComponent_argFallbackName() : param.name();
        return Bundle.Web3StudioTopComponent_paramLabel(name, AbiCodec.inputShape(param));
    }

    // ---- deploy / call / send -----------------------------------------------

    /**
     * EDT, before any non-local broadcast. A devnet on loopback stays
     * frictionless (the tutorial's ANVIL loop is untouched), but a
     * remote endpoint with unlocked accounts — a self-hosted geth
     * {@code --dev}, a mainnet fork holding value-equivalent state —
     * accepts a real, irreversible transaction on one stray click.
     * The v1.98.0 dialog-safety idiom: the full NotifyDescriptor
     * constructor with NO as the initialValue, so Enter/Space land on
     * the safe button ({@code Confirmation} hard-codes OK as default).
     */
    private boolean confirmRemoteBroadcast(String verb) {
        JsonRpcClient c = window.client;
        if (c == null || c.isLoopbackEndpoint()) {
            return true;
        }
        Network network = window.selectedNetwork();
        String where = network == null ? Bundle.Web3StudioTopComponent_remoteEndpoint()
                : "\"" + network.name() + "\"";
        NotifyDescriptor d = new NotifyDescriptor(
                org.nmox.studio.core.util.PlainDialogs.plain(
                        Bundle.Web3StudioTopComponent_broadcastQuestion(verb, where), "Message"),
                Bundle.Web3StudioTopComponent_broadcastTitle(),
                NotifyDescriptor.YES_NO_OPTION, NotifyDescriptor.WARNING_MESSAGE,
                new Object[]{NotifyDescriptor.YES_OPTION, NotifyDescriptor.NO_OPTION},
                NotifyDescriptor.NO_OPTION);
        return DialogDisplayer.getDefault().notify(d) == NotifyDescriptor.YES_OPTION;
    }

    private void deploy(InteractSession s, List<JTextField> argFields,
            JTextField valueField, JLabel result) {
        if (running) {
            window.status(Bundle.Web3StudioTopComponent_txInFlight(), FAIL_RED);
            return;
        }
        JsonRpcClient c = window.client;
        Network network = window.selectedNetwork();
        if (c == null || !window.connected || network == null) {
            window.status(NOT_CONNECTED, FAIL_RED);
            return;
        }
        String from = (String) window.fromCombo.getSelectedItem();
        if (from == null || from.isBlank()) {
            window.status(InteractSession.READ_ONLY_REASON, FAIL_RED);
            return;
        }
        String data;
        String valueHex;
        try {
            data = s.deployData(fieldTexts(argFields));
            valueHex = InteractSession.valueWeiHex(
                    valueField == null ? null : valueField.getText());
        } catch (IllegalArgumentException | IllegalStateException refusal) {
            setResult(result, refusal.getMessage(), FAIL_RED);
            window.status(refusal.getMessage(), FAIL_RED);
            return;
        }
        File project = window.boundDir();
        if (!confirmRemoteBroadcast(Bundle.Web3StudioTopComponent_deployingVerb(s.artifact().name()))) {
            window.status(Bundle.Web3StudioTopComponent_deployCancelled(), Color.GRAY);
            return;
        }
        running = true;
        setResult(result, Bundle.Web3StudioTopComponent_deploying(), Color.GRAY);
        window.status(Bundle.Web3StudioTopComponent_deployingStatus(s.artifact().name()), Color.GRAY);
        RP.post(() -> {
            try {
                String txHash = c.sendTransaction(from, null, data, valueHex);
                ReceiptOutcome outcome = awaitReceipt(c, txHash);
                SwingUtilities.invokeLater(() ->
                        deployFinished(s, network, project, txHash, outcome, result));
            } catch (JsonRpcClient.RpcException rpc) {
                String reason = revertReason(rpc, s);
                SwingUtilities.invokeLater(() -> {
                    running = false;
                    setResult(result, reason, FAIL_RED);
                    window.status(reason, FAIL_RED);
                });
            } catch (IOException | RuntimeException failed) {
                failTransaction(result, failed);
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
                failTransaction(result, interrupted);
            }
        });
    }

    private void deployFinished(InteractSession s, Network network, File project, String txHash,
            ReceiptOutcome outcome, JLabel result) {
        running = false;
        JsonRpcClient.Receipt receipt = outcome.receipt();
        if (outcome.decision().state() == ReceiptWaiter.State.SUCCESS
                && receipt != null && !receipt.contractAddress().isBlank()) {
            String address = receipt.contractAddress();
            DeploymentRecord record = new DeploymentRecord(s.artifact().name(),
                    address, network.name(), txHash, receipt.blockNumber(),
                    System.currentTimeMillis());
            String headline = Bundle.Web3StudioTopComponent_deployedHeadline(s.artifact().name(),
                    DisplayValues.shortAddress(address),
                    String.valueOf(receipt.blockNumber()));
            window.status(headline, OK_GREEN);
            balloon(headline, address, true);
            window.recordDeployment(record, project);
            if (project.equals(window.boundDir())) {
                openInteractFor(s.attachedTo(address));
                sayIfElsewhere(network.name());
            }
        } else {
            setResult(result, outcome.decision().message(), FAIL_RED);
            window.status(outcome.decision().message(), FAIL_RED);
        }
    }

    private void call(InteractSession s, AbiEntry function,
            List<JTextField> argFields, JLabel result) {
        JsonRpcClient c = window.client;
        if (c == null || !window.connected) {
            setResult(result, NOT_CONNECTED, FAIL_RED);
            return;
        }
        String data;
        try {
            data = s.callData(function, fieldTexts(argFields));
        } catch (IllegalArgumentException refusal) {
            setResult(result, refusal.getMessage(), FAIL_RED);
            window.status(refusal.getMessage(), FAIL_RED);
            return;
        }
        String to = s.address();
        setResult(result, Bundle.Web3StudioTopComponent_calling(), Color.GRAY);
        RP.post(() -> {
            try {
                String returned = c.ethCall(to, data);
                List<String> decoded = AbiCodec.decodeReturn(function, returned);
                String text = decoded.isEmpty()
                        ? Bundle.Web3StudioTopComponent_callNoReturn() : String.join(", ", decoded);
                SwingUtilities.invokeLater(() ->
                        setResult(result, Bundle.Web3StudioTopComponent_callResult(text), OK_GREEN));
            } catch (JsonRpcClient.RpcException rpc) {
                String reason = revertReason(rpc, s);
                SwingUtilities.invokeLater(() -> setResult(result, reason, FAIL_RED));
            } catch (IOException | RuntimeException failed) {
                String message = messageOf(failed);
                SwingUtilities.invokeLater(() -> setResult(result, message, FAIL_RED));
            }
        });
    }

    /**
     * Amount fields speak human (v2.46.0): on an ERC-20's canonical
     * write functions, the trailing uint256 accepts "1.5" and converts
     * through the strip's decimals() — raw integers pass through
     * untouched, and a decimal form with unknown decimals is refused
     * with the reason (TokenAmounts.interpretAmount, the money law).
     * Every other function's arguments are handed on verbatim.
     */
    private List<String> tokenAwareArgs(InteractSession s, AbiEntry function,
            List<String> args) {
        if (ErcStandards.detect(s.artifact().abi()) != ErcStandards.Standard.ERC20) {
            return args;
        }
        String signature = function.signature();
        if (!signature.equals("transfer(address,uint256)")
                && !signature.equals("approve(address,uint256)")
                && !signature.equals("transferFrom(address,address,uint256)")) {
            return args;
        }
        List<String> out = new ArrayList<>(args);
        int last = out.size() - 1;
        out.set(last, org.nmox.studio.web3.engine.TokenAmounts.interpretAmount(
                out.get(last), window.tokenStrip.tokenDecimals));
        return out;
    }

    private void send(InteractSession s, AbiEntry function, List<JTextField> argFields,
            JTextField valueField, JLabel result) {
        if (running) {
            window.status(Bundle.Web3StudioTopComponent_txInFlight(), FAIL_RED);
            return;
        }
        JsonRpcClient c = window.client;
        if (c == null || !window.connected) {
            setResult(result, NOT_CONNECTED, FAIL_RED);
            return;
        }
        String from = (String) window.fromCombo.getSelectedItem();
        if (from == null || from.isBlank()) {
            setResult(result, InteractSession.READ_ONLY_REASON, FAIL_RED);
            return;
        }
        String data;
        String valueHex;
        try {
            data = s.callData(function, tokenAwareArgs(s, function, fieldTexts(argFields)));
            valueHex = InteractSession.valueWeiHex(
                    valueField == null ? null : valueField.getText());
        } catch (IllegalArgumentException refusal) {
            setResult(result, refusal.getMessage(), FAIL_RED);
            window.status(refusal.getMessage(), FAIL_RED);
            return;
        }
        if (!confirmRemoteBroadcast(Bundle.Web3StudioTopComponent_sendVerb(function.name()))) {
            window.status(Bundle.Web3StudioTopComponent_sendCancelled(), Color.GRAY);
            return;
        }
        running = true;
        setResult(result, Bundle.Web3StudioTopComponent_sending(), Color.GRAY);
        window.status(Bundle.Web3StudioTopComponent_sendingStatus(function.name()), Color.GRAY);
        RP.post(() -> {
            try {
                String txHash = c.sendTransaction(from, s.address(), data, valueHex);
                ReceiptOutcome outcome = awaitReceipt(c, txHash);
                boolean ok = outcome.decision().state() == ReceiptWaiter.State.SUCCESS;
                SwingUtilities.invokeLater(() -> {
                    running = false;
                    setResult(result, outcome.decision().message(),
                            ok ? OK_GREEN : FAIL_RED);
                    window.status(Bundle.Web3StudioTopComponent_sendResult(function.name(),
                            outcome.decision().message()), ok ? OK_GREEN : FAIL_RED);
                });
            } catch (JsonRpcClient.RpcException rpc) {
                String reason = revertReason(rpc, s);
                SwingUtilities.invokeLater(() -> {
                    running = false;
                    setResult(result, reason, FAIL_RED);
                    window.status(reason, FAIL_RED);
                });
            } catch (IOException | RuntimeException failed) {
                failTransaction(result, failed);
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
                failTransaction(result, interrupted);
            }
        });
    }

    /** Off-EDT: marshals a non-revert transaction failure back to the labels. */
    private void failTransaction(JLabel result, Exception failed) {
        String message = messageOf(failed);
        SwingUtilities.invokeLater(() -> {
            running = false;
            setResult(result, message, FAIL_RED);
            window.status(message, FAIL_RED);
        });
    }

    /** The revert reason, using the artifact's custom-error entries when data is present. */
    private static String revertReason(JsonRpcClient.RpcException rpc, InteractSession s) {
        if (!rpc.data().isEmpty()) {
            return AbiCodec.decodeRevert(rpc.data(), s.artifact().errors());
        }
        return messageOf(rpc);
    }

    /** The UI loop over the pure {@link ReceiptWaiter} decision model. */
    private static ReceiptOutcome awaitReceipt(JsonRpcClient c, String txHash)
            throws IOException, InterruptedException {
        ReceiptWaiter waiter = new ReceiptWaiter();
        while (true) {
            JsonRpcClient.Receipt receipt = c.getTransactionReceipt(txHash);
            ReceiptWaiter.Decision decision = waiter.onReceipt(receipt);
            if (decision.terminal()) {
                return new ReceiptOutcome(decision, receipt);
            }
            Thread.sleep(decision.delayMillis());
        }
    }

    private record ReceiptOutcome(ReceiptWaiter.Decision decision,
            JsonRpcClient.Receipt receipt) {
    }

    private void attachToAddress(InteractSession s) {
        NotifyDescriptor.InputLine input = new NotifyDescriptor.InputLine(
                Bundle.Web3StudioTopComponent_attachPrompt(),
                Bundle.Web3StudioTopComponent_attachDialogTitle(s.artifact().name()));
        File asked = window.boundDir();
        while (true) {
            if (DialogDisplayer.getDefault().notify(input) != NotifyDescriptor.OK_OPTION || window.leftSince(asked)) {
                return;
            }
            String text = input.getInputText().trim();
            if (DisplayValues.isAddress(text)) {
                openInteractFor(s.attachedTo(text));
                window.status(Bundle.Web3StudioTopComponent_attachedStatus(s.artifact().name(),
                        DisplayValues.shortAddress(text)), OK_GREEN);
                return;
            }
            DialogDisplayer.getDefault().notify(new NotifyDescriptor.Message(
                    Bundle.Web3StudioTopComponent_notAnAddressLong(),
                    NotifyDescriptor.WARNING_MESSAGE));
        }
    }

    void attachDeployment(DeploymentRecord record) {
        ContractArtifact artifact = window.artifactByName(record.contractName());
        if (artifact == null) {
            showInteractHint(Bundle.Web3StudioTopComponent_noArtifactNamed(record.contractName()));
            window.tabs.setSelectedIndex(0);
            return;
        }
        openInteractFor(InteractSession.attached(artifact, record.address(), window.hasAccounts()));
        sayIfElsewhere(record.networkName());
    }

    /** The contract just opened lives on {@code networkName}; says so when the window is connected to another. */
    private void sayIfElsewhere(String networkName) {
        Network current = window.selectedNetwork();
        if (current != null && !current.name().equals(networkName)) {
            window.status(Bundle.Web3StudioTopComponent_deploymentOnOtherNetwork(networkName,
                    current.name()), AMBER);
        }
    }

    // ---- small helpers ------------------------------------------------------------

    private static List<String> fieldTexts(List<JTextField> fields) {
        List<String> texts = new ArrayList<>(fields.size());
        for (JTextField field : fields) {
            texts.add(field.getText());
        }
        return texts;
    }

    private static void setResult(JLabel label, String text, Color color) {
        label.setForeground(color);
        label.setText(PlainText.plain(text));
        label.setToolTipText(PlainText.plain(text));
    }

    private static String messageOf(Exception e) {
        return e.getMessage() == null || e.getMessage().isBlank()
                ? e.getClass().getSimpleName() : e.getMessage();
    }

    private static JComponent leftAligned(JComponent component) {
        component.setAlignmentX(Component.LEFT_ALIGNMENT);
        return component;
    }

    private static void addFormRow(JPanel form, int row, JComponent component) {
        GridBagConstraints c = new GridBagConstraints();
        c.gridx = 0;
        c.gridy = row;
        c.gridwidth = 2;
        c.anchor = GridBagConstraints.LINE_START;
        c.insets = new Insets(3, 0, 3, 0);
        form.add(component, c);
    }

    private static void addLabeledRow(JPanel form, int row, String label,
            JComponent field) {
        GridBagConstraints l = new GridBagConstraints();
        l.gridx = 0;
        l.gridy = row;
        l.anchor = GridBagConstraints.LINE_END;
        l.insets = new Insets(3, 0, 3, 8);
        form.add(new JLabel(PlainText.plain(label)), l);
        GridBagConstraints f = new GridBagConstraints();
        f.gridx = 1;
        f.gridy = row;
        f.anchor = GridBagConstraints.LINE_START;
        f.insets = new Insets(3, 0, 3, 0);
        form.add(field, f);
    }
}
