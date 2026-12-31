package org.nmox.studio.web3.ui;

import java.awt.Color;
import java.awt.Component;
import java.io.File;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import javax.swing.JComboBox;
import javax.swing.JLabel;
import javax.swing.JProgressBar;
import javax.swing.JTable;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.nmox.studio.web3.io.UnsavedDeployments;
import org.nmox.studio.web3.io.Web3WorkspaceIO;
import org.nmox.studio.web3.model.ContractArtifact;
import org.nmox.studio.web3.model.DeploymentRecord;
import org.nmox.studio.web3.model.ImportedContract;
import org.openide.NotifyDescriptor;

import static org.assertj.core.api.Assertions.assertThat;
import static org.nmox.studio.web3.ui.StudioFixture.CONTRACT;
import static org.nmox.studio.web3.ui.StudioFixture.LOCAL;
import static org.nmox.studio.web3.ui.StudioFixture.OTHER;
import static org.nmox.studio.web3.ui.StudioFixture.TX;
import static org.nmox.studio.web3.ui.StudioFixture.VAULT;
import static org.nmox.studio.web3.ui.StudioFixture.named;

/** The Watch tab, the contracts imported by their ABI and the size table, in the window itself. */
class WatchAndImportsWindowTest {

    private static final String ABI = """
            [{"type":"function","name":"total","inputs":[],"outputs":[{"name":"","type":"uint256"}],"stateMutability":"view"},
             {"type":"event","name":"Paid","inputs":[]}]""";

    @TempDir
    File dir;
    private StudioFixture studio;

    @BeforeEach
    void open() throws Exception {
        Web3WorkspaceIO.save(dir, Web3WorkspaceIO.Workspace.empty());
        studio = new StudioFixture(dir);
    }

    @AfterEach
    void close() throws Exception {
        studio.close();
    }

    // ---- Watch -------------------------------------------------------------------------------

    private void deployed(DeploymentRecord... records) throws Exception {
        studio.edt(() -> {
            studio.window.deployments.clear();
            studio.window.deployments.addAll(List.of(records));
            studio.window.watch.refreshWatchFilter();
        });
    }

    private static DeploymentRecord record(String name, String address, String network) {
        return new DeploymentRecord(name, address, network, TX, 1, 1L);
    }

    /** A chain that stands at one block; its first question about events is kept. */
    private CountDownLatch oneBlock() {
        CountDownLatch asked = new CountDownLatch(1);
        studio.chain.on("eth_blockNumber", "0x5")
                .on("eth_getBlockByNumber", new JSONObject().put("number", "0x5").put("hash", "0xh5").put("timestamp", "0x1")
                        .put("gasUsed", "0x5").put("gasLimit", "0xa").put("transactions", new JSONArray().put(TX)))
                .on("eth_getLogs", params -> {
                    asked.countDown();
                    return new JSONArray();
                });
        return asked;
    }

    @Test
    @DisplayName("START without a connection says so; with one it shows the block, asks for the events of this network's contracts only, and STOP ends it")
    void watching() throws Exception {
        studio.press(studio.window, "START");
        assertThat(studio.status()).contains("not connected");

        String local = studio.window.selectedNetwork().name();
        deployed(record("Elsewhere", OTHER, "another network"), record("Vault", CONTRACT, local));
        CountDownLatch asked = oneBlock();
        studio.connect(LOCAL);
        studio.press(studio.window, "START");
        assertThat(asked.await(20, TimeUnit.SECONDS)).as("the chain was asked for events").isTrue();
        assertThat(String.valueOf(studio.chain.sent("eth_getLogs").get(0).getJSONArray("params").getJSONObject(0).get("address")))
                .contains(CONTRACT).doesNotContain(OTHER);
        JTable table = studio.table("Watched blocks and events");
        CountDownLatch shown = new CountDownLatch(1);
        studio.edt(() -> {
            table.getModel().addTableModelListener(e -> shown.countDown());
            if (table.getRowCount() > 0) {
                shown.countDown();
            }
        });
        assertThat(shown.await(20, TimeUnit.SECONDS)).as("the block is in the table").isTrue();
        studio.edt(() -> {
            assertThat(table.getValueAt(0, 0)).isEqualTo("#5");
            assertThat(table.getValueAt(0, 1)).isEqualTo("block");
            assertThat(String.valueOf(table.getValueAt(0, 2))).contains("gas 50%");
        });
        assertThat(studio.status()).contains("Watching " + local);

        studio.press(studio.window, "STOP");
        assertThat(studio.status()).isEqualTo("Watch stopped");
        StudioFixture.button(studio.window, "START");
        assertThat(studio.chain.sent("eth_getLogs")).noneMatch(r -> r.toString().contains(OTHER));
    }

    @Test
    @DisplayName("choosing a network, and reading another project, end the watch of the chain before")
    void theWatchEndsWithItsNetwork() throws Exception {
        oneBlock();
        studio.connect(LOCAL);
        studio.press(studio.window, "START");
        JComboBox<?> networks = StudioFixture.all(studio.window, JComboBox.class).stream()
                .filter(c -> c.getSelectedItem() == Web3StudioTopComponent.LOCAL_ANVIL).findFirst().orElseThrow();
        studio.edt(() -> networks.setSelectedIndex(0));
        StudioFixture.button(studio.window, "START");

        studio.connect(LOCAL);
        studio.press(studio.window, "START");
        studio.bind(dir);
        StudioFixture.button(studio.window, "START");
    }

    @Test
    @DisplayName("a chain that stops answering while it is watched is no longer said to be connected")
    void theChainGoesAway() throws Exception {
        CountDownLatch asked = new CountDownLatch(1);
        studio.connect(LOCAL);
        String up = ((JLabel) studio.field("chipLabel")).getText();
        CountDownLatch changed = new CountDownLatch(1);
        studio.edt(() -> {
            try {
                ((JLabel) studio.field("chipLabel")).addPropertyChangeListener("text", e -> changed.countDown());
            } catch (ReflectiveOperationException e) {
                throw new IllegalStateException(e);
            }
        });
        studio.chain.on("eth_blockNumber", params -> {
            asked.countDown();
            return new java.io.IOException("the node went away");
        });
        studio.press(studio.window, "START");
        assertThat(asked.await(20, TimeUnit.SECONDS)).isTrue();
        assertThat(changed.await(20, TimeUnit.SECONDS)).as("the chip changed").isTrue();
        assertThat(up).contains("31337");
        assertThat(((JLabel) studio.field("chipLabel")).getText()).isEqualTo(Web3StudioTopComponent.NOT_CONNECTED);
    }

    @Test
    @DisplayName("the filter names each contract with the start of its address, as text and never as markup, and keeps the choice")
    @SuppressWarnings("unchecked")
    void filter() throws Exception {
        String local = studio.window.selectedNetwork().name();
        DeploymentRecord marked = record("<html><b>Vault", OTHER, local);
        deployed(record("Vault", CONTRACT, local), marked);
        JComboBox<Object> combo = named(studio.window, JComboBox.class, "Watch filter");
        studio.edt(() -> {
            assertThat(combo.getItemCount()).isEqualTo(3);
            JLabel painted = (JLabel) combo.getRenderer().getListCellRendererComponent(
                    new javax.swing.JList<>(), marked, 1, false, false);
            assertThat(javax.swing.plaf.basic.BasicHTML.isHTMLString(painted.getText())).isFalse();
            assertThat(painted.getText()).contains("Vault").contains("@ 0x0000");
            combo.setSelectedItem(marked);
            studio.window.watch.refreshWatchFilter();
            assertThat(combo.getSelectedItem()).isEqualTo(marked);
        });
        CountDownLatch asked = oneBlock();
        studio.connect(LOCAL);
        studio.press(studio.window, "START");
        assertThat(asked.await(20, TimeUnit.SECONDS)).isTrue();
        assertThat(String.valueOf(studio.chain.sent("eth_getLogs").get(0).getJSONArray("params").getJSONObject(0).get("address")))
                .contains(OTHER).doesNotContain(CONTRACT);
    }

    // ---- imported ABIs --------------------------------------------------------------------------

    private void importing(String name, String address, String abi) throws Exception {
        studio.person.fills(Map.of("Contract name", name, "Deployed address, optional", address, "ABI JSON array", abi));
        studio.edt(studio.window.imports::importAbi);
    }

    private List<ImportedContract> saved() throws Exception {
        StudioFixture.flushSaves();
        return Web3WorkspaceIO.load(dir).imported();
    }

    @Test
    @DisplayName("an imported contract is saved and opened at its address, and removing it takes it out of both")
    void importAndRemove() throws Exception {
        studio.person.then(asked -> {
            StudioFixture.input((java.awt.Component) asked.getMessage(), "Contract name").setText("Paper");
            StudioFixture.input((java.awt.Component) asked.getMessage(), "ABI JSON array").setText(ABI);
            return NotifyDescriptor.CLOSED_OPTION;
        });
        studio.edt(studio.window.imports::importAbi);
        assertThat(saved()).as("a closed dialog is a no").isEmpty();

        importing("Paper", OTHER, ABI);
        assertThat(saved()).containsExactly(new ImportedContract("Paper", ABI, OTHER));
        assertThat(studio.window.session.address()).isEqualTo(OTHER);
        assertThat(studio.window.imports.importedAddressFor("Paper")).isEqualTo(OTHER);
        assertThat(studio.window.imports.importedAddressFor("Vault")).isNull();
        assertThat(studio.status()).contains("1 function,").contains("1 event");

        for (Object no : List.of(NotifyDescriptor.CANCEL_OPTION, NotifyDescriptor.CLOSED_OPTION)) {
            studio.person.then(no);
            studio.edt(studio.window.imports::removeImported);
            assertThat(saved()).hasSize(1);
        }
        studio.person.then(NotifyDescriptor.OK_OPTION);
        studio.edt(studio.window.imports::removeImported);
        assertThat(saved()).isEmpty();
        assertThat(studio.window.session).isNull();
        assertThat(studio.person.asked.get(4).getDefaultValue()).as("Enter removes nothing").isEqualTo(NotifyDescriptor.CANCEL_OPTION);

        studio.edt(studio.window.imports::removeImported);
        assertThat(studio.status()).isEqualTo("No imported ABIs to remove");
    }

    @Test
    @DisplayName("an import is refused in words and changes nothing: no name, a name in use, no address, no ABI, an empty one, one too many")
    void importRefusals() throws Exception {
        studio.edt(() -> studio.window.artifacts = List.of(VAULT));
        studio.person.then(NotifyDescriptor.CANCEL_OPTION);
        studio.edt(studio.window.imports::importAbi);

        importing("", "", ABI);
        assertThat(studio.status()).containsIgnoringCase("name");
        importing("Vault", "", ABI);
        assertThat(studio.status()).contains("Vault");
        importing("Paper", "0x12", ABI);
        assertThat(studio.status()).contains("address");
        importing("Paper", "", "{not json");
        assertThat(studio.status()).startsWith("ABI didn't parse");
        importing("Paper", "", "[]");
        assertThat(studio.status()).contains("no functions or events");
        assertThat(saved()).isEmpty();

        ImportedContract[] full = new ImportedContract[Web3WorkspaceIO.IMPORTED_CAP];
        for (int i = 0; i < full.length; i++) {
            full[i] = new ImportedContract("C" + i, ABI, "");
        }
        studio.edt(() -> studio.window.imports.applyImported(List.of(full)));
        importing("Paper", "", ABI);
        assertThat(studio.status()).contains("Import cap reached");
        assertThat(studio.window.imports.importedContracts).hasSize(full.length);
    }

    @Test
    @DisplayName("an imported ABI that no longer parses is left out of the tree and stays in the workspace")
    void anUnreadableImportStays() throws Exception {
        studio.edt(() -> {
            studio.window.imports.applyImported(List.of(new ImportedContract("Broken", "{not json", ""),
                    new ImportedContract("Paper", ABI, "")));
            studio.window.saveChanges();
        });
        assertThat(studio.window.imports.importedArtifacts).extracting(ContractArtifact::name).containsExactly("Paper");
        assertThat(saved()).extracting(ImportedContract::name).containsExactly("Broken", "Paper");
    }

    // ---- the address book ----------------------------------------------------------------------

    private void forget(int row) throws Exception {
        JTable table = studio.table("Deployment address book");
        studio.edt(() -> {
            table.setRowSelectionInterval(row, row);
            StudioFixture.all(table.getComponentPopupMenu(), javax.swing.JMenuItem.class).stream()
                    .filter(i -> i.getText().equals("Forget deployment")).findFirst().orElseThrow().doClick();
        });
    }

    @Test
    @DisplayName("Forget takes out the deployment the question named, though the book changed under the question; a no takes out none")
    void forgetTheOneThatWasNamed() throws Exception {
        String local = studio.window.selectedNetwork().name();
        DeploymentRecord named = record("Vault", CONTRACT, local);
        DeploymentRecord arrived = record("Newer", OTHER, local);
        deployed(named);
        studio.person.then(NotifyDescriptor.NO_OPTION);
        forget(0);
        assertThat(studio.window.deployments).containsExactly(named);

        studio.person.then(asked -> {
            studio.window.deployments.add(0, arrived); // a teammate's record, read while the question is open
            return NotifyDescriptor.YES_OPTION;
        });
        forget(0);
        assertThat(studio.person.question(1)).contains("Vault").contains(CONTRACT);
        assertThat(studio.window.deployments).containsExactly(arrived);
        StudioFixture.flushSaves();
        assertThat(Web3WorkspaceIO.load(dir).deployments()).containsExactly(arrived);

        studio.person.then(asked -> {
            studio.window.deployments.clear(); // another project's book, which has none
            return NotifyDescriptor.YES_OPTION;
        });
        studio.edt(() -> studio.window.status("", Color.GRAY));
        forget(0);
        assertThat(studio.status()).as("nothing was forgotten, so nothing says so").isEmpty();
        StudioFixture.flushSaves();
        assertThat(Web3WorkspaceIO.load(dir).deployments()).containsExactly(arrived);
    }

    @Test
    @DisplayName("Forget also lets go of a deployment that the file could not take")
    void forgetOneThatIsOnlyKept() throws Exception {
        DeploymentRecord vault = record("Vault", CONTRACT, studio.window.selectedNetwork().name());
        java.nio.file.Files.writeString(new File(dir, Web3WorkspaceIO.FILENAME).toPath(), TeamWeb3WindowTest.conflicted());
        studio.bind(dir);
        studio.edt(() -> studio.window.recordDeployment(vault));
        StudioFixture.flushSaves();
        assertThat(UnsavedDeployments.read(dir)).containsExactly(vault);

        studio.person.then(NotifyDescriptor.YES_OPTION);
        forget(0);
        StudioFixture.flushSaves();
        assertThat(UnsavedDeployments.read(dir)).isEmpty();
        studio.bind(dir);
        assertThat(studio.window.deployments).isEmpty();
    }

    // ---- sizes -------------------------------------------------------------------------------------

    @Test
    @DisplayName("a contract over the limit is red with a full bar, one near it amber, a small one green")
    void sizes() throws Exception {
        studio.edt(() -> {
            studio.window.artifacts = List.of(sized("Big", 24_577), sized("Near", 24_000), sized("Small", 100));
            studio.window.oversight.sizeModel.refresh();
            JTable table = studio.table("Contract sizes");
            assertThat(table.getRowCount()).isEqualTo(3);
            for (int row = 0; row < 3; row++) {
                String name = (String) table.getValueAt(row, 0);
                Component cell = table.prepareRenderer(table.getCellRenderer(row, 1), row, 1);
                JProgressBar bar = (JProgressBar) table.prepareRenderer(table.getCellRenderer(row, 2), row, 2);
                Color expected = switch (name) {
                    case "Big" -> Web3StudioTopComponent.FAIL_RED;
                    case "Near" -> Web3StudioTopComponent.AMBER;
                    default -> Web3StudioTopComponent.OK_GREEN;
                };
                assertThat(bar.getForeground()).as(name).isEqualTo(expected);
                assertThat(cell.getForeground().equals(Web3StudioTopComponent.FAIL_RED)).as(name).isEqualTo("Big".equals(name));
                assertThat(String.valueOf(table.getValueAt(row, 3))).isNotBlank();
            }
        });
    }

    private static ContractArtifact sized(String name, int bytes) {
        return new ContractArtifact(name, "src/" + name + ".sol", List.of(), "0x", "0x" + "60".repeat(bytes));
    }
}
