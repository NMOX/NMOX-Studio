package org.nmox.studio.web3.ui;

import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import javax.swing.JLabel;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.nmox.studio.web3.engine.AbiCodec;
import org.nmox.studio.web3.engine.EventHistory;
import org.nmox.studio.web3.engine.InteractSession;
import org.nmox.studio.web3.model.AbiEntry;
import org.nmox.studio.web3.model.AbiParam;
import org.nmox.studio.web3.model.ContractArtifact;
import org.openide.NotifyDescriptor;

import static org.assertj.core.api.Assertions.assertThat;
import static org.nmox.studio.web3.ui.StudioFixture.ACCOUNT;
import static org.nmox.studio.web3.ui.StudioFixture.CONTRACT;
import static org.nmox.studio.web3.ui.StudioFixture.LOCAL;
import static org.nmox.studio.web3.ui.StudioFixture.OTHER;
import static org.nmox.studio.web3.ui.StudioFixture.TX;
import static org.nmox.studio.web3.ui.StudioFixture.button;
import static org.nmox.studio.web3.ui.StudioFixture.text;
import static org.nmox.studio.web3.ui.StudioFixture.word;

/** What the window reads from a chain when a person asks: the token line, past events, one transaction. */
class LookupsWindowTest {

    private static final AbiParam WHO = AbiParam.of("who", "address");
    private static final AbiParam N = AbiParam.of("n", "uint256");

    /** The six functions that make an ERC-20, and the optional readers. */
    private static final ContractArtifact COIN = token("Coin", true,
            write("transfer", WHO, N), write("transferFrom", WHO, WHO, N), write("approve", WHO, N),
            read("allowance", "uint256", WHO, WHO), read("balanceOf", "uint256", WHO), read("totalSupply", "uint256"));

    private static final ContractArtifact ART = token("Art", false,
            read("balanceOf", "uint256", WHO), read("ownerOf", "address", N), write("safeTransferFrom", WHO, WHO, N),
            write("transferFrom", WHO, WHO, N), write("approve", WHO, N), read("getApproved", "address", N),
            write("setApprovalForAll", WHO, AbiParam.of("ok", "bool")), read("isApprovedForAll", "bool", WHO, WHO),
            read("tokenURI", "string", N));

    @TempDir
    File dir;
    private StudioFixture studio;

    @BeforeEach
    void open() throws Exception {
        studio = new StudioFixture(dir);
    }

    @AfterEach
    void close() throws Exception {
        studio.close();
    }

    private static AbiEntry read(String name, String returns, AbiParam... inputs) {
        return AbiEntry.function(name, List.of(inputs), List.of(AbiParam.of("", returns)), "view");
    }

    private static AbiEntry write(String name, AbiParam... inputs) {
        return AbiEntry.function(name, List.of(inputs), List.of(), "nonpayable");
    }

    private static ContractArtifact token(String name, boolean decimals, AbiEntry... abi) {
        List<AbiEntry> all = new ArrayList<>(List.of(abi));
        all.add(read("name", "string"));
        all.add(read("symbol", "string"));
        if (decimals) {
            all.add(read("decimals", "uint8"));
        }
        return new ContractArtifact(name, "src/" + name + ".sol", all, "0x", "0x");
    }

    /** The node answers a read by the function's own four bytes. */
    private void answers(ContractArtifact of, Map<String, Object> byFunction) {
        Map<String, Object> bySelector = new java.util.HashMap<>();
        byFunction.forEach((name, answer) -> of.functions().stream().filter(f -> f.name().equals(name)).forEach(f ->
                bySelector.put(AbiCodec.encodeCall(f, java.util.Collections.nCopies(f.inputs().size(), "0")
                        .stream().map(z -> f.inputs().get(0).type().equals("address") ? CONTRACT : z).toList())
                        .substring(0, 10), answer)));
        studio.chain.on("eth_call", params -> bySelector.getOrDefault(
                params.getJSONObject(0).getString("data").substring(0, 10),
                new StudioFixture.Refusal(3, "execution reverted", null)));
    }

    private void attach(ContractArtifact artifact) throws Exception {
        studio.edt(() -> studio.window.interact.openInteractFor(
                InteractSession.attached(artifact, CONTRACT, studio.window.hasAccounts())));
        studio.settle();
    }

    private String strip() {
        return StudioFixture.all(studio.window, JLabel.class).stream().map(JLabel::getText)
                .filter(t -> t != null && t.startsWith("\u2b21")).findFirst().orElseThrow();
    }

    // ---- the token line --------------------------------------------------------------------

    @Test
    @DisplayName("an ERC-20's name, symbol, decimals and supply are read, and an amount typed in a send is in its decimals")
    void coin() throws Exception {
        studio.connect(LOCAL, ACCOUNT);
        answers(COIN, Map.of("name", text("Coin"), "symbol", text("CN"), "decimals", word(6), "totalSupply", word(1_500_000)));
        attach(COIN);
        assertThat(strip()).contains("Coin").contains("(CN)").contains("6 decimals").contains("supply 1.5 CN");
        assertThat(studio.window.tokenStrip.tokenDecimals).isEqualTo(6);

        answers(COIN, Map.of("name", text("Coin")));
        attach(COIN);
        assertThat(strip()).contains("Coin").doesNotContain("decimals").doesNotContain("supply");
        assertThat(studio.window.tokenStrip.tokenDecimals).as("the token before it had six").isNull();

        answers(COIN, Map.of("totalSupply", word(7)));
        attach(COIN);
        assertThat(strip()).contains("name/symbol not in ABI").contains("supply 7 (raw");
    }

    @Test
    @DisplayName("a decimal amount goes in the token's smallest units, whole digits go as typed, and one that is too fine is refused unsent")
    void amounts() throws Exception {
        studio.connect(LOCAL, ACCOUNT);
        studio.chain.mines("0x1", null);
        answers(COIN, Map.of("name", text("Coin"), "decimals", word(6)));
        attach(COIN);
        transfer("1.5");
        transfer("7");
        List<JSONObject> sent = studio.chain.sent("eth_sendTransaction");
        assertThat(sent).hasSize(2);
        assertThat(sentAmount(sent.get(0))).isEqualTo(1_500_000);
        assertThat(sentAmount(sent.get(1))).isEqualTo(7);

        transfer("0.0000001");
        assertThat(studio.status()).contains("6 decimals");
        answers(COIN, Map.of("name", text("Coin")));
        attach(COIN);
        transfer("1.5");
        assertThat(studio.status()).contains("decimals()");
        assertThat(studio.chain.sent("eth_sendTransaction")).as("neither was sent").hasSize(2);
    }

    private void transfer(String amount) throws Exception {
        typeTransfer(amount);
        studio.settle();
    }

    private void typeTransfer(String amount) throws Exception {
        java.awt.Container row = StudioFixture.all(studio.window, JLabel.class).stream()
                .filter(l -> l.getText().endsWith(" transfer")).findFirst().orElseThrow().getParent();
        studio.edt(() -> {
            StudioFixture.input(row, "who (address):").setText(OTHER);
            StudioFixture.input(row, "n (uint256):").setText(amount);
            button(row, "SEND").doClick();
        });
    }

    private static long sentAmount(JSONObject request) {
        String data = request.getJSONArray("params").getJSONObject(0).getString("data");
        return Long.parseLong(data.substring(data.length() - 15), 16);
    }

    @Test
    @DisplayName("what a token answered belongs to the session that asked: the next token's line and decimals are its own")
    void aLateTokenAnswer() throws Exception {
        studio.connect(LOCAL, ACCOUNT);
        answers(COIN, Map.of("name", text("Coin"), "decimals", word(6)));
        studio.chain.hold("eth_call");
        studio.edt(() -> studio.window.interact.openInteractFor(InteractSession.attached(COIN, CONTRACT, true)));
        studio.chain.awaitHeld();
        studio.edt(() -> studio.window.interact.openInteractFor(InteractSession.attached(StudioFixture.VAULT, OTHER, true)));
        studio.chain.release();
        studio.settle();
        assertThat(studio.window.tokenStrip.tokenDecimals).isNull();
    }

    @Test
    @DisplayName("until the open token has told its decimals an amount with a point is refused, though the token before it told its own")
    void anAmountBeforeTheDecimals() throws Exception {
        studio.connect(LOCAL, ACCOUNT);
        studio.chain.mines("0x1", null);
        answers(COIN, Map.of("name", text("Coin"), "decimals", word(6)));
        attach(COIN);
        studio.chain.hold("eth_call");
        studio.edt(() -> studio.window.interact.openInteractFor(InteractSession.attached(COIN, OTHER, true)));
        studio.chain.awaitHeld();
        typeTransfer("1.5");
        assertThat(studio.status()).contains("decimals()");
        assertThat(studio.chain.sent("eth_sendTransaction")).isEmpty();
    }

    @Test
    @DisplayName("behind the same address another network may have another token: its amounts wait for its own decimals")
    void decimalsOfTheNetworkThatWasLeft() throws Exception {
        studio.connect(LOCAL, ACCOUNT);
        answers(COIN, Map.of("name", text("Coin"), "decimals", word(6)));
        attach(COIN);
        assertThat(studio.window.tokenStrip.tokenDecimals).isEqualTo(6);
        Integer[] atOnce = {-1};
        studio.edt(() -> {
            studio.call("refreshSessionAccounts", new Class<?>[0]); // what a new connection does
            atOnce[0] = studio.window.tokenStrip.tokenDecimals;
        });
        assertThat(atOnce[0]).as("before the next network has answered").isNull();
    }

    /** Another project is opened under the question; its own node is connected, and its answers are other ones. */
    private void leaves(java.nio.file.Path theirs, NotifyDescriptor question, String typed) {
        if (question instanceof NotifyDescriptor.InputLine line) {
            line.setInputText(typed);
        }
        studio.aim.at = theirs.toFile();
        studio.applyOnEdt(theirs.toFile());
        studio.window.client = new org.nmox.studio.web3.engine.JsonRpcClient(LOCAL, studio.chain);
        studio.window.connected = true;
    }

    @Test
    @DisplayName("another project is opened under a question about the chain: its network is not asked, and it is said")
    void askedForTheProjectThatWasLeft(@TempDir java.nio.file.Path theirs) throws Exception {
        answers(COIN, Map.of("balanceOf", word(1)));
        answers(ART, Map.of("ownerOf", "0x" + "0".repeat(24) + OTHER.substring(2)));
        List<Runnable> gestures = List.of(
                () -> button(studio.window, "Balance of\u2026").doClick(),
                () -> button(studio.window, "Owner of\u2026").doClick(),
                studio.window.lookups::inspectTransaction,
                studio.window.lookups::eventHistory);
        List<String> typed = List.of(OTHER, "7", TX, "");
        for (int i = 0; i < gestures.size(); i++) {
            studio.aim.at = dir;
            studio.bind(dir);
            studio.connect(LOCAL);
            attach(i == 1 ? ART : COIN);
            String answer = typed.get(i);
            studio.person.then(question -> {
                leaves(theirs, question, answer);
                studio.chain.requests.clear();
                return NotifyDescriptor.OK_OPTION;
            });
            Runnable gesture = gestures.get(i);
            String[] said = new String[1];
            studio.edt(() -> {
                gesture.run();
                try {
                    said[0] = studio.status();
                } catch (Exception e) {
                    throw new IllegalStateException(e);
                }
            });
            studio.settle();

            assertThat(said[0]).as("gesture " + i).isEqualTo(Bundle.Web3StudioTopComponent_askedElsewhere());
            assertThat(studio.chain.requests.toString()).as("gesture " + i).doesNotContain("eth_getLogs")
                    .doesNotContain("eth_getTransactionByHash").doesNotContain("eth_call").doesNotContain("eth_blockNumber");
        }
    }

    @Test
    @DisplayName("a balance is asked for by address and shown in the token's decimals, or raw when it tells none")
    void balance() throws Exception {
        studio.connect(LOCAL);
        answers(COIN, Map.of("balanceOf", word(2_500_000), "decimals", word(6)));
        attach(COIN);
        studio.person.then(NotifyDescriptor.CANCEL_OPTION);
        studio.press(studio.window, "Balance of\u2026");
        int calls = studio.chain.requests.size();
        studio.person.types("0x12");
        studio.press(studio.window, "Balance of\u2026");
        assertThat(studio.status()).contains("address");
        assertThat(studio.chain.requests).as("neither asked the chain").hasSize(calls);

        studio.person.types(OTHER);
        studio.press(studio.window, "Balance of\u2026");
        studio.settle();
        assertThat(studio.status()).isEqualTo("Balance of " + OTHER + ": 2.5");

        answers(COIN, Map.of("balanceOf", word(9)));
        studio.person.types(OTHER);
        studio.press(studio.window, "Balance of\u2026");
        studio.settle();
        assertThat(studio.status()).endsWith("9 (raw)");

        answers(COIN, Map.of());
        studio.person.types(OTHER);
        studio.press(studio.window, "Balance of\u2026");
        studio.settle();
        assertThat(studio.status()).startsWith("Balance lookup failed").contains("execution reverted");

        studio.edt(() -> studio.window.client = null);
        studio.person.types(OTHER);
        studio.press(studio.window, "Balance of\u2026");
        assertThat(studio.status()).containsIgnoringCase("connect");
        attach(COIN);
        assertThat(strip()).contains("connect to a network");
    }

    @Test
    @DisplayName("an ERC-721's owner is asked for by number, with where its picture is when it says so")
    void owner() throws Exception {
        studio.connect(LOCAL);
        String owner = "0x" + "0".repeat(24) + OTHER.substring(2);
        answers(ART, Map.of("name", text("Art"), "symbol", text("A"), "ownerOf", owner, "tokenURI", text("ipfs://x")));
        attach(ART);
        assertThat(strip()).contains("ERC-721").contains("Art").contains("(A)");
        studio.person.then(NotifyDescriptor.CANCEL_OPTION).types("one").types("7");
        for (int i = 0; i < 2; i++) {
            studio.press(studio.window, "Owner of\u2026");
        }
        assertThat(studio.status()).contains("Not a token id");
        studio.press(studio.window, "Owner of\u2026");
        studio.settle();
        assertThat(studio.status()).containsIgnoringCase("Owner of #7: " + OTHER).contains("tokenURI: ipfs://x");

        answers(ART, Map.of("ownerOf", owner));
        attach(ART);
        assertThat(strip()).contains("name/symbol not in ABI");
        studio.person.types("7");
        studio.press(studio.window, "Owner of\u2026");
        studio.settle();
        assertThat(studio.status()).containsIgnoringCase(OTHER).doesNotContain("tokenURI");

        answers(ART, Map.of());
        studio.person.types("7");
        studio.press(studio.window, "Owner of\u2026");
        studio.settle();
        assertThat(studio.status()).startsWith("Owner lookup failed");

        studio.edt(() -> studio.window.client = null);
        studio.person.types("7");
        studio.press(studio.window, "Owner of\u2026");
        assertThat(studio.status()).containsIgnoringCase("connect");
        attach(ART);
        assertThat(strip()).contains("connect to a network");
    }

    // ---- past events ----------------------------------------------------------------------------

    private void history(String address, String from, String to) throws Exception {
        studio.person.fills(Map.of("Contract address", address, "From block", from, "To block, or latest", to));
        studio.press(studio.window, "History\u2026");
        studio.settle();
    }

    @Test
    @DisplayName("past events are refused in words: not connected, no address, a range that is too long, a node that will not")
    void historyRefusals() throws Exception {
        studio.press(studio.window, "History\u2026");
        assertThat(studio.status()).contains("not connected");
        assertThat(studio.person.asked).isEmpty();

        studio.connect(LOCAL);
        studio.chain.on("eth_blockNumber", "0xffffff");
        studio.person.then(NotifyDescriptor.CANCEL_OPTION);
        studio.press(studio.window, "History\u2026");
        studio.settle();
        assertThat(studio.chain.sent("eth_blockNumber")).isEmpty();
        history("0x12", "", "");
        assertThat(studio.status()).contains("address");
        history(CONTRACT, "0", String.valueOf(EventHistory.SPAN_CAP + 1));
        assertThat(studio.status()).contains("past the cap");
        assertThat(studio.chain.sent("eth_getLogs")).as("no part of a range that is refused is asked for").isEmpty();
        history(CONTRACT, "1", "2");
        assertThat(studio.status()).startsWith("History failed").contains("eth_getLogs");
        JSONObject filter = studio.chain.sent("eth_getLogs").get(0).getJSONArray("params").getJSONObject(0);
        assertThat(filter.getString("address")).isEqualTo(CONTRACT);
    }

    @Test
    @DisplayName("the address of the open contract is there before anything is typed")
    void historyStartsWithTheOpenContract() throws Exception {
        studio.connect(LOCAL);
        attach(StudioFixture.VAULT);
        studio.person.then(NotifyDescriptor.CANCEL_OPTION);
        studio.press(studio.window, "History\u2026");
        assertThat(studio.person.question(0)).contains(CONTRACT);
    }

    // ---- one transaction --------------------------------------------------------------------------

    @Test
    @DisplayName("a transaction is refused in words: no hash, not connected, unknown to the network, a node that will not")
    void inspectRefusals() throws Exception {
        studio.person.then(NotifyDescriptor.CANCEL_OPTION).types("0x12").types(TX);
        studio.press(studio.window, "Inspect tx\u2026");
        studio.press(studio.window, "Inspect tx\u2026");
        assertThat(studio.status()).contains("Not a transaction hash");
        studio.edt(() -> studio.window.client = null);
        studio.press(studio.window, "Inspect tx\u2026");
        assertThat(studio.status()).containsIgnoringCase("connect");

        studio.connect(LOCAL);
        studio.chain.on("eth_getTransactionByHash", JSONObject.NULL);
        studio.person.types(TX);
        studio.press(studio.window, "Inspect tx\u2026");
        studio.settle();
        assertThat(studio.status()).contains("not found on this network");
        assertThat(studio.chain.sent("eth_getTransactionByHash").get(0).getJSONArray("params")
                .similar(new JSONArray().put(TX))).isTrue();

        studio.chain.on("eth_getTransactionByHash", new StudioFixture.Refusal(-32000, "no index", null));
        studio.person.types(TX);
        studio.press(studio.window, "Inspect tx\u2026");
        studio.settle();
        assertThat(studio.status()).startsWith("Inspect failed").contains("no index");
    }
}
