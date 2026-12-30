package org.nmox.studio.web3.ui;

import java.io.File;
import java.io.IOException;
import java.util.List;
import javax.swing.JButton;
import javax.swing.JLabel;
import org.json.JSONObject;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.nmox.studio.web3.engine.InteractSession;
import org.nmox.studio.web3.io.Web3WorkspaceIO;
import org.nmox.studio.web3.model.AbiEntry;
import org.nmox.studio.web3.model.AbiParam;
import org.nmox.studio.web3.model.ContractArtifact;
import org.nmox.studio.web3.model.DeploymentRecord;
import org.openide.NotifyDescriptor;

import static org.assertj.core.api.Assertions.assertThat;
import static org.nmox.studio.web3.ui.StudioFixture.ACCOUNT;
import static org.nmox.studio.web3.ui.StudioFixture.CONTRACT;
import static org.nmox.studio.web3.ui.StudioFixture.LOCAL;
import static org.nmox.studio.web3.ui.StudioFixture.OTHER;
import static org.nmox.studio.web3.ui.StudioFixture.REMOTE;
import static org.nmox.studio.web3.ui.StudioFixture.VAULT;
import static org.nmox.studio.web3.ui.StudioFixture.button;
import static org.nmox.studio.web3.ui.StudioFixture.input;

/**
 * What changes a chain, in the window itself: a deploy and a send go only
 * after every refusal and, off this machine, after a yes; and what goes is
 * what was asked about. The source gates hold that the question is there
 * ({@code StudioSafetyGateTest}); these hold what it decides.
 */
class BroadcastWindowTest {

    @TempDir
    File dir;
    private StudioFixture studio;

    @BeforeEach
    void open() throws Exception {
        studio = new StudioFixture(dir);
        studio.edt(() -> studio.window.artifacts = List.of(VAULT));
    }

    @AfterEach
    void close() throws Exception {
        studio.close();
    }

    private void attached() throws Exception {
        studio.edt(() -> studio.window.interact.openInteractFor(
                InteractSession.attached(VAULT, CONTRACT, studio.window.hasAccounts())));
    }

    private void undeployed() throws Exception {
        studio.edt(() -> studio.window.interact.openInteractFor(
                InteractSession.deploying(VAULT, studio.window.hasAccounts())));
    }

    /** The row of one function: its button, its fields and its answer. */
    private java.awt.Container row(String function) {
        List<JLabel> names = StudioFixture.all(studio.window, JLabel.class).stream()
                .filter(l -> l.getText().endsWith(" " + function) && l.getParent().getComponentCount() > 1).toList();
        assertThat(names).as("the row of " + function).hasSize(1);
        return names.get(0).getParent();
    }

    private void send(String function) throws Exception {
        studio.edt(() -> button(row(function), "SEND").doClick());
        studio.settle();
    }

    private void type(java.awt.Component where, String field, String value) throws Exception {
        studio.edt(() -> input(where, field).setText(value));
    }

    // ---- the question -------------------------------------------------------------------

    @Test
    @DisplayName("a send off this machine is asked about once, by name and network, with No as the default; a no sends nothing")
    void aNoSendsNothing() throws Exception {
        studio.connect(REMOTE, ACCOUNT);
        attached();
        type(row("close"), "id (uint256):", "3");

        for (Object no : new Object[]{NotifyDescriptor.NO_OPTION, NotifyDescriptor.CLOSED_OPTION, NotifyDescriptor.CANCEL_OPTION}) {
            studio.person.then(no);
            send("close");
            assertThat(studio.status()).isEqualTo("Send cancelled");
        }

        assertThat(studio.person.asked).hasSize(3);
        NotifyDescriptor asked = studio.person.asked.get(0);
        assertThat(studio.person.question(0)).contains("SEND close()").contains("\"Local (anvil)\"")
                .contains("REAL transaction").doesNotContain("A-KEY-IN-THE-ADDRESS");
        assertThat(asked.getDefaultValue()).as("Enter is a no").isEqualTo(NotifyDescriptor.NO_OPTION);
        assertThat(studio.chain.sent("eth_sendTransaction")).isEmpty();
        // and the next one is not taken for a second transaction in flight
        studio.chain.mines("0x1", null);
        studio.person.then(NotifyDescriptor.YES_OPTION);
        send("close");
        assertThat(studio.chain.sent("eth_sendTransaction")).hasSize(1);
    }

    @Test
    @DisplayName("what was asked about is what is sent, though the window connected to another chain while the question was open")
    void whatWasAskedIsSent() throws Exception {
        StudioFixture.Chain other = new StudioFixture.Chain().mines("0x1", null);
        studio.connect(REMOTE, ACCOUNT);
        studio.chain.mines("0x1", null);
        attached();
        type(row("close"), "id (uint256):", "3");
        studio.person.then(asked -> {
            studio.window.client = new org.nmox.studio.web3.engine.JsonRpcClient("https://elsewhere.example.test", other);
            studio.window.fromCombo.addItem(OTHER);
            studio.window.fromCombo.setSelectedItem(OTHER);
            return NotifyDescriptor.YES_OPTION;
        });

        send("close");

        assertThat(other.requests).isEmpty();
        List<JSONObject> sent = studio.chain.sent("eth_sendTransaction");
        assertThat(sent).hasSize(1);
        JSONObject tx = sent.get(0).getJSONArray("params").getJSONObject(0);
        assertThat(tx.getString("from")).isEqualTo(ACCOUNT);
        assertThat(tx.getString("to")).isEqualTo(CONTRACT);
        assertThat(tx.getString("data")).endsWith("3").hasSize(2 + 8 + 64);
        assertThat(studio.status()).contains("close()").contains("Mined in block 7");
    }

    @Test
    @DisplayName("a chain on this machine is not asked about, and the value goes in wei")
    void loopbackIsNotAsked() throws Exception {
        studio.connect(LOCAL, ACCOUNT);
        studio.chain.mines("0x1", null);
        attached();
        type(row("fund"), "Value in ETH", "0.5");

        send("fund");

        assertThat(studio.person.asked).isEmpty();
        assertThat(studio.chain.sent("eth_sendTransaction").get(0).getJSONArray("params").getJSONObject(0).getString("value"))
                .isEqualTo("0x6f05b59d3b20000");
    }

    @Test
    @DisplayName("a value that cannot be encoded is refused before anybody is asked")
    void refusedBeforeTheQuestion() throws Exception {
        studio.connect(REMOTE, ACCOUNT);
        attached();
        type(row("close"), "id (uint256):", "not a number");
        send("close");
        assertThat(studio.person.asked).isEmpty();
        assertThat(studio.chain.sent("eth_sendTransaction")).isEmpty();
        assertThat(studio.status()).isNotEmpty().doesNotContain("cancelled");

        undeployed();
        type(studio.window, "cap (uint256):", "not a number");
        studio.press(studio.window, "Deploy");
        studio.settle();
        assertThat(studio.person.asked).isEmpty();
        assertThat(studio.chain.requests).noneMatch(r -> r.getString("method").equals("eth_sendTransaction"));
    }

    @Test
    @DisplayName("an answer of the network that was left connects nothing")
    void aLateConnection() throws Exception {
        studio.connect(LOCAL, ACCOUNT);
        var now = studio.window.client;
        studio.connectLate(REMOTE, OTHER);
        assertThat(studio.window.client).isSameAs(now);
        assertThat(studio.window.fromCombo.getSelectedItem()).isEqualTo(ACCOUNT);
    }

    // ---- one at a time -------------------------------------------------------------------

    @Test
    @DisplayName("while one transaction waits for its receipt, neither a second send nor a deploy goes")
    void oneAtATime() throws Exception {
        studio.connect(LOCAL, ACCOUNT);
        studio.chain.mines("0x1", null);
        attached();
        studio.chain.hold("eth_getTransactionReceipt");
        studio.edt(() -> button(row("fund"), "SEND").doClick());
        studio.chain.awaitHeld();

        studio.edt(() -> button(row("fund"), "SEND").doClick());
        assertThat(studio.status()).contains("A transaction is in flight");
        undeployed();
        type(studio.window, "cap (uint256):", "9");
        studio.press(studio.window, "Deploy");
        assertThat(studio.status()).contains("A transaction is in flight");
        assertThat(studio.chain.sent("eth_sendTransaction")).hasSize(1);

        studio.chain.release();
        studio.settle();
        studio.press(studio.window, "Deploy");
        studio.settle();
        assertThat(studio.chain.sent("eth_sendTransaction")).as("the receipt ends the wait").hasSize(2);
    }

    @Test
    @DisplayName("a send or a deploy that fails, in any of the ways it can, says why and frees the next one")
    void aFailureFreesTheNext() throws Exception {
        studio.connect(LOCAL, ACCOUNT);
        for (Object failure : new Object[]{new StudioFixture.Refusal(3, "execution reverted", null),
            new StudioFixture.Refusal(-32000, "insufficient funds", null), new IOException("the node went away")}) {
            studio.chain.on("eth_sendTransaction", failure);
            String said = failure instanceof IOException e ? e.getMessage() : ((StudioFixture.Refusal) failure).message();
            attached();
            send("fund");
            assertThat(studio.status()).contains(said);
            undeployed();
            type(studio.window, "cap (uint256):", "9");
            studio.press(studio.window, "Deploy");
            studio.settle();
            assertThat(studio.status()).contains(said);
        }
        studio.chain.mines("0x0", null);
        attached();
        send("fund");
        assertThat(studio.status()).as("mined, and reverted").contains("Reverted in block 7");
        assertThat((List<?>) studio.window.deployments).as("a deploy that failed is in no address book").isEmpty();
    }

    // ---- deploy ----------------------------------------------------------------------------

    @Test
    @DisplayName("a deploy off this machine is asked about; a yes puts the contract in the address book and opens it, a no does neither")
    void deployIsAskedAndRecorded() throws Exception {
        Web3WorkspaceIO.save(dir, Web3WorkspaceIO.Workspace.empty());
        studio.bind(dir);
        studio.connect(REMOTE, ACCOUNT);
        studio.chain.mines("0x1", OTHER);
        undeployed();
        type(studio.window, "cap (uint256):", "9");
        type(studio.window, "Value in ETH", "1");

        studio.person.then(NotifyDescriptor.NO_OPTION);
        studio.press(studio.window, "Deploy");
        studio.settle();
        assertThat(studio.person.question(0)).contains("Deploying Vault").contains("REAL transaction");
        assertThat(studio.status()).isEqualTo("Deploy cancelled");
        assertThat(studio.chain.sent("eth_sendTransaction")).isEmpty();

        studio.person.then(NotifyDescriptor.YES_OPTION);
        studio.press(studio.window, "Deploy");
        studio.settle();
        StudioFixture.flushSaves();

        JSONObject tx = studio.chain.sent("eth_sendTransaction").get(0).getJSONArray("params").getJSONObject(0);
        assertThat(tx.has("to")).as("a deploy has no receiver").isFalse();
        assertThat(tx.getString("data")).startsWith("0x6001").endsWith("9");
        assertThat(tx.getString("value")).isEqualTo("0xde0b6b3a7640000");
        assertThat(Web3WorkspaceIO.load(dir).deployments()).extracting(DeploymentRecord::address).containsExactly(OTHER);
        assertThat(studio.window.session.address()).isEqualTo(OTHER);

        studio.chain.mines("0x0", null);
        for (int deploys = 2; deploys < 4; deploys++) {
            undeployed();
            type(studio.window, "cap (uint256):", "9");
            studio.person.then(NotifyDescriptor.YES_OPTION);
            studio.press(studio.window, "Deploy");
            studio.settle();
            assertThat(studio.status()).contains("Reverted in block 7");
            assertThat(studio.chain.sent("eth_sendTransaction")).as("the one before it has ended").hasSize(deploys);
        }
        assertThat(studio.window.deployments).as("a deploy that reverted is in no address book").hasSize(1);
    }

    private static ContractArtifact code(String source, String bytecode) {
        return new ContractArtifact("Vault", source, VAULT.abi(), bytecode, bytecode);
    }

    @Test
    @DisplayName("a form that was open during a build deploys what was built last, and never another file's contract of the same name")
    void whatWasBuiltLast() throws Exception {
        studio.connect(LOCAL, ACCOUNT);
        studio.chain.mines("0x1", OTHER);
        ContractArtifact twin = code("src/Twin.sol", "0x7777");
        ContractArtifact before = code("src/Vault.sol", "0x6001");
        studio.edt(() -> {
            studio.built(twin, before);
            studio.window.interact.openInteractFor(InteractSession.deploying(before, true));
            studio.built(twin, code("src/Vault.sol", "0x6002"));
        });
        type(studio.window, "cap (uint256):", "9");
        studio.press(studio.window, "Deploy");
        studio.settle();
        assertThat(studio.chain.sent("eth_sendTransaction")).hasSize(1);
        assertThat(studio.chain.sent("eth_sendTransaction").get(0).getJSONArray("params").getJSONObject(0)
                .getString("data")).startsWith("0x6002");

        studio.edt(() -> {
            studio.window.interact.openInteractFor(InteractSession.deploying(before, true));
            studio.built(twin);
        });
        assertThat(studio.window.session).as("its source is gone, and the other file's is not opened for it").isNull();
    }

    @Test
    @DisplayName("a build that made the same code again leaves the form, and what is typed in it, alone")
    void theSameCodeAgain() throws Exception {
        studio.edt(() -> {
            studio.built(code("src/Vault.sol", "0x6001"));
            studio.window.interact.openInteractFor(InteractSession.deploying(code("src/Vault.sol", "0x6001"), true));
        });
        type(studio.window, "cap (uint256):", "9");
        studio.edt(() -> studio.built(code("src/Other.sol", "0x1"), code("src/Vault.sol", "0x6001")));
        assertThat(input(studio.window, "cap (uint256):").getText()).isEqualTo("9");
    }

    @Test
    @DisplayName("a deploy that was asked about goes to the chain it was asked about, and a contract opened under another network says so")
    void whatWasAskedIsDeployed() throws Exception {
        StudioFixture.Chain other = new StudioFixture.Chain().mines("0x1", null);
        studio.connect(REMOTE, ACCOUNT);
        studio.chain.mines("0x1", OTHER);
        undeployed();
        type(studio.window, "cap (uint256):", "9");
        studio.person.then(asked -> {
            studio.window.client = new org.nmox.studio.web3.engine.JsonRpcClient("https://elsewhere.example.test", other);
            org.nmox.studio.web3.model.Network sepolia =
                    new org.nmox.studio.web3.model.Network("sepolia", 1, false, "http://127.0.0.1:1");
            studio.window.networks.add(sepolia);
            studio.addToCombo(sepolia);
            studio.selectNetwork(sepolia);
            return NotifyDescriptor.YES_OPTION;
        });
        studio.press(studio.window, "Deploy");
        studio.settle();
        assertThat(other.requests).isEmpty();
        assertThat(studio.chain.sent("eth_sendTransaction")).hasSize(1);
        assertThat(studio.window.deployments).extracting(DeploymentRecord::networkName).containsExactly("Local (anvil)");
        assertThat(studio.status()).contains("Local (anvil)").contains("sepolia");
    }

    // ---- reading -----------------------------------------------------------------------------

    @Test
    @DisplayName("a call is free: no account, no question, no transaction, and its answer beside its button")
    void aCallIsFree() throws Exception {
        studio.connect(REMOTE);
        studio.chain.on("eth_call", StudioFixture.word(42));
        attached();
        assertThat(button(row("close"), "SEND").isEnabled()).as("no account of the node's, no send").isFalse();

        studio.edt(() -> button(row("total"), "CALL").doClick());
        studio.settle();
        assertThat(StudioFixture.said(row("total"))).contains("\u2192 42");

        studio.chain.on("eth_call", new StudioFixture.Refusal(3, "execution reverted", null));
        studio.edt(() -> button(row("total"), "CALL").doClick());
        studio.settle();
        assertThat(StudioFixture.said(row("total"))).contains("execution reverted");

        studio.chain.on("eth_call", new IOException("the node went away"));
        studio.edt(() -> button(row("total"), "CALL").doClick());
        studio.settle();
        assertThat(StudioFixture.said(row("total"))).contains("the node went away");
        assertThat(studio.chain.sent("eth_sendTransaction")).isEmpty();
        assertThat(studio.person.asked).isEmpty();
    }

    @Test
    @DisplayName("without a connection nothing is sent or called, and each says so")
    void notConnected() throws Exception {
        studio.connect(LOCAL, ACCOUNT);
        attached();
        List<JButton> buttons = List.of(button(row("fund"), "SEND"), button(row("total"), "CALL"));
        studio.edt(() -> {
            studio.window.connected = false;
            buttons.forEach(JButton::doClick);
        });
        studio.settle();
        assertThat(StudioFixture.said(row("fund"))).contains("not connected");
        assertThat(StudioFixture.said(row("total"))).contains("not connected");

        studio.edt(() -> studio.window.connected = true);
        undeployed();
        studio.edt(() -> {
            JButton deploy = button(studio.window, "Deploy");
            studio.window.connected = false;
            deploy.doClick();
        });
        assertThat(studio.status()).contains("not connected");
        assertThat(studio.chain.sent("eth_sendTransaction")).isEmpty();

        studio.edt(() -> {
            studio.window.connected = true;
            studio.window.fromCombo.removeAllItems();
            button(studio.window, "Deploy").doClick();
        });
        assertThat(studio.status()).as("no account to send from").isEqualTo(InteractSession.READ_ONLY_REASON);
        attached();
        studio.edt(() -> button(row("fund"), "SEND").doClick());
        assertThat(StudioFixture.said(row("fund"))).contains(InteractSession.READ_ONLY_REASON);
        assertThat(studio.chain.sent("eth_sendTransaction")).isEmpty();
    }

    @Test
    @DisplayName("a call whose value cannot be encoded says so, and a refusal of the contract is told in the contract's words")
    void aRefusalIsRead() throws Exception {
        ContractArtifact asks = new ContractArtifact("Asks", "src/Asks.sol", List.of(AbiEntry.function("of",
                List.of(AbiParam.of("id", "uint256")), List.of(AbiParam.of("", "uint256")), "view")), "0x", "0x");
        studio.connect(LOCAL);
        studio.edt(() -> studio.window.interact.openInteractFor(InteractSession.attached(asks, CONTRACT, false)));
        type(row("of"), "id (uint256):", "x");
        studio.edt(() -> button(row("of"), "CALL").doClick());
        assertThat(studio.chain.sent("eth_call")).isEmpty();
        assertThat(studio.status()).isNotEmpty();

        studio.chain.on("eth_call", new StudioFixture.Refusal(3, "execution reverted",
                "0x08c379a0" + StudioFixture.text("no such vault").substring(2)));
        type(row("of"), "id (uint256):", "1");
        studio.edt(() -> button(row("of"), "CALL").doClick());
        studio.settle();
        assertThat(StudioFixture.said(row("of"))).contains("no such vault");
    }

    @Test
    @DisplayName("a contract that cannot be deployed here says why in place of the button's silence")
    void whyNotDeploy() throws Exception {
        studio.connect(REMOTE);
        undeployed();
        assertThat(button(studio.window, "Deploy").isEnabled()).isFalse();
        assertThat(StudioFixture.said(studio.window)).contains("no unlocked accounts");

        studio.connect(LOCAL, ACCOUNT);
        ContractArtifact face = new ContractArtifact("IVault", "src/IVault.sol", List.of(), "0x", "0x");
        studio.edt(() -> studio.window.interact.openInteractFor(InteractSession.deploying(face, true)));
        assertThat(button(studio.window, "Deploy").isEnabled()).isFalse();
        assertThat(StudioFixture.said(studio.window)).contains("IVault has no creation bytecode")
                .contains(InteractSession.NO_CONSTRUCTOR_PARAMS);
        studio.edt(() -> studio.window.interact.openInteractFor(InteractSession.attached(face, CONTRACT, true)));
        assertThat(StudioFixture.all(studio.window, JButton.class)).noneMatch(b -> "SEND".equals(b.getText()));
    }

    // ---- attaching ------------------------------------------------------------------------------

    @Test
    @DisplayName("Attach asks again until it is an address, and Cancel attaches nothing")
    void attachToAnAddress() throws Exception {
        studio.connect(LOCAL, ACCOUNT);
        undeployed();
        for (Object no : List.of(NotifyDescriptor.CANCEL_OPTION, NotifyDescriptor.CLOSED_OPTION)) {
            studio.person.then(asked -> {
                ((NotifyDescriptor.InputLine) asked).setInputText(OTHER);
                return no;
            });
            studio.press(studio.window, "Attach to address\u2026");
            assertThat(studio.window.session.attached()).as(String.valueOf(no)).isFalse();
        }

        studio.person.types("0x12").then(NotifyDescriptor.OK_OPTION).types(OTHER);
        studio.press(studio.window, "Attach to address\u2026");
        assertThat(studio.person.question(3)).contains("That isn't an address");
        assertThat(studio.window.session.address()).isEqualTo(OTHER);
    }

    @Test
    @DisplayName("a deployment of another network is opened and said to be of that network; one without its contract says what to do")
    void deploymentOfAnotherNetwork() throws Exception {
        studio.connect(LOCAL, ACCOUNT);
        studio.edt(() -> studio.window.selectDeployment(new DeploymentRecord("Vault", OTHER, "sepolia", StudioFixture.TX, 7, 1L)));
        assertThat(studio.window.session.address()).isEqualTo(OTHER);
        assertThat(studio.status()).contains("sepolia").contains("Local (anvil)");

        studio.edt(() -> studio.window.selectDeployment(new DeploymentRecord("Gone", CONTRACT, "sepolia", StudioFixture.TX, 7, 1L)));
        assertThat(StudioFixture.said(studio.window)).contains("No artifact named Gone");
    }
}
