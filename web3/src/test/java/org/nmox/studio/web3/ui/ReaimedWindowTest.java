package org.nmox.studio.web3.ui;

import java.io.File;
import java.lang.reflect.Method;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.nmox.studio.web3.engine.InteractSession;
import org.nmox.studio.web3.io.Web3WorkspaceIO;
import org.nmox.studio.web3.model.ContractArtifact;
import org.nmox.studio.web3.model.DeploymentRecord;

import static org.assertj.core.api.Assertions.assertThat;

/** What one project was asked for is not shown, or written, as another's: the window was aimed elsewhere before the answer came. */
class ReaimedWindowTest {

    @TempDir
    Path root;
    private File ours;
    private File theirs;
    private StudioFixture studio;

    @BeforeEach
    void open() throws Exception {
        ours = project("ours", "Ours");
        theirs = project("theirs", "Theirs");
        studio = new StudioFixture(ours);
    }

    @AfterEach
    void close() throws Exception {
        studio.showing(false);
        studio.close();
    }

    /** A Foundry project whose build holds one contract. */
    private File project(String folder, String contract) throws Exception {
        Path dir = root.resolve(folder);
        Path out = dir.resolve("out").resolve(contract + ".sol");
        Files.createDirectories(out);
        Files.writeString(dir.resolve("foundry.toml"), "[profile.default]\n");
        Files.writeString(out.resolve(contract + ".json"),
                "{\"abi\":[],\"bytecode\":{\"object\":\"0x6001\"},\"deployedBytecode\":{\"object\":\"0x6001\"}}");
        return dir.toFile();
    }

    private List<String> contracts() {
        return studio.window.artifacts.stream().map(ContractArtifact::name).toList();
    }

    @Test
    @DisplayName("a scan of the project that was left is not shown as the next one's, whether a person or a build asked for it")
    void aLateScan() throws Exception {
        for (String asked : List.of("rescan", "autoRescan")) {
            studio.aim.at = ours;
            studio.bind(ours);
            studio.edt(() -> studio.window.artifacts = List.of());
            studio.showing(true);
            Runnable go = studio.holdLane();
            Method scan = Web3StudioTopComponent.class.getDeclaredMethod(asked);
            scan.setAccessible(true);
            studio.edt(() -> {
                try {
                    scan.invoke(studio.window);
                } catch (ReflectiveOperationException e) {
                    throw new IllegalStateException(e);
                }
            });
            // hidden while it is aimed elsewhere, so the next project's own scan waits until it is shown
            studio.showing(false);
            studio.aim.at = theirs;
            studio.bindNow(theirs);
            go.run();
            studio.settle();
            assertThat(contracts()).as(asked).isEmpty();

            studio.showing(true);
            studio.edt(studio.window::componentShowing);
            studio.settle();
            assertThat(contracts()).as("its own, when it is shown").containsExactly("Theirs");
            studio.showing(false);
        }
    }

    private void deployThenLeave() throws Exception {
        studio.aim.at = ours;
        studio.bind(ours);
        studio.connect(StudioFixture.LOCAL, StudioFixture.ACCOUNT);
        studio.chain.mines("0x1", StudioFixture.OTHER);
        ContractArtifact plain = new ContractArtifact("Ours", "src/Ours.sol", List.of(), "0x6001", "0x6001");
        studio.edt(() -> studio.window.interact.openInteractFor(InteractSession.deploying(plain, true)));
        studio.chain.hold("eth_getTransactionReceipt");
        studio.press(studio.window, "Deploy");
        studio.chain.awaitHeld();
        studio.aim.at = theirs;
        studio.bindNow(theirs);
    }

    private static List<String> book(File project) {
        return Web3WorkspaceIO.load(project).deployments().stream().map(DeploymentRecord::address).toList();
    }

    @Test
    @DisplayName("a contract deployed from the project that was left is in that project's address book, and not in the next one's")
    void aLateReceipt() throws Exception {
        DeploymentRecord before = new DeploymentRecord("Ours", StudioFixture.CONTRACT, "Local (anvil)", StudioFixture.TX, 1, 1L);
        Web3WorkspaceIO.save(ours, new Web3WorkspaceIO.Workspace(List.of(), List.of(before), List.of()));
        deployThenLeave();
        studio.chain.release();
        studio.settle();
        StudioFixture.flushSaves();

        assertThat(book(ours)).containsExactly(StudioFixture.OTHER, StudioFixture.CONTRACT);
        assertThat(book(theirs)).isEmpty();
        assertThat(studio.window.deployments).isEmpty();
        assertThat(studio.window.session).as("nothing of the first project's is open in the second").isNull();
        assertThat(studio.status()).as("it is said wherever the person is").contains("Ours");

        studio.aim.at = ours;
        studio.bind(ours);
        assertThat(studio.window.deployments).extracting(DeploymentRecord::address)
                .containsExactly(StudioFixture.OTHER, StudioFixture.CONTRACT);
    }

    @Test
    @DisplayName("an address book in a merge conflict is not written over by a receipt that comes late")
    void aLateReceiptAndAConflict() throws Exception {
        deployThenLeave();
        String conflict = "<<<<<<< HEAD\n{}\n=======\n{}\n>>>>>>> theirs\n";
        Path file = ours.toPath().resolve(Web3WorkspaceIO.FILENAME);
        Files.writeString(file, conflict);
        studio.chain.release();
        studio.settle();
        StudioFixture.flushSaves();
        assertThat(Files.readString(file)).isEqualTo(conflict);
        assertThat(book(theirs)).isEmpty();
    }
}
