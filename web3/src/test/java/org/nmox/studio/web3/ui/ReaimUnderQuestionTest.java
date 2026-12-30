package org.nmox.studio.web3.ui;

import java.awt.Component;
import java.io.File;
import java.lang.reflect.Field;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.function.Consumer;
import javax.swing.JCheckBox;
import javax.swing.text.JTextComponent;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.nmox.studio.web3.engine.InteractSession;
import org.nmox.studio.web3.io.RpcSecrets;
import org.nmox.studio.web3.io.Web3WorkspaceIO;
import org.nmox.studio.web3.model.DeploymentRecord;
import org.nmox.studio.web3.model.ImportedContract;
import org.nmox.studio.web3.model.Network;
import org.openide.NotifyDescriptor;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * A dialog runs the event thread, so the window can be bound to another
 * project while a question is open. The answer belongs to the project it was
 * asked for: the next one keeps its networks, its keys, its imports and its
 * address book, and the person is told that nothing was changed.
 */
class ReaimUnderQuestionTest {

    private static final String ABI =
            "[{\"type\":\"function\",\"name\":\"a\",\"inputs\":[],\"outputs\":[],\"stateMutability\":\"view\"}]";
    private static final String THEIR_ADDRESS = "http://127.0.0.1:1/THEIRS";
    private static final Network GATEWAY = new Network("Gateway", 5, true, null);

    @TempDir
    Path root;
    private File ours;
    private File theirs;
    private StudioFixture studio;

    @BeforeEach
    void open() throws Exception {
        Field usable = RpcSecrets.class.getDeclaredField("keyringUsable");
        usable.setAccessible(true);
        usable.set(null, false);
        ours = Files.createDirectories(root.resolve("ours")).toFile();
        theirs = Files.createDirectories(root.resolve("theirs")).toFile();
        RpcSecrets.save(theirs, "Gateway", THEIR_ADDRESS.toCharArray());
        studio = new StudioFixture(ours);
    }

    @AfterEach
    void close() throws Exception {
        studio.close();
        RpcSecrets.delete(theirs, "Gateway");
    }

    /** The person fills the dialog, the window is bound to the other project, and then the answer comes. */
    private void answers(Object answer, Consumer<NotifyDescriptor> filled) {
        studio.person.then(asked -> {
            filled.accept(asked);
            studio.aim.at = theirs;
            studio.applyOnEdt(theirs);
            return answer;
        });
    }

    private void nothingChanged(String theirFile) throws Exception {
        studio.settle();
        StudioFixture.flushSaves();
        studio.settle();
        assertThat(studio.person.asked).hasSize(1);
        Path file = theirs.toPath().resolve(Web3WorkspaceIO.FILENAME);
        assertThat(Files.exists(file) ? Files.readString(file) : "").as("the next project's file").isEqualTo(theirFile);
        assertThat(Arrays.equals(RpcSecrets.read(theirs, "Gateway"), THEIR_ADDRESS.toCharArray())).as("its key").isTrue();
    }

    private String theirsHolds(List<Network> networks, List<DeploymentRecord> book, List<ImportedContract> imports)
            throws Exception {
        Web3WorkspaceIO.save(theirs, new Web3WorkspaceIO.Workspace(networks, book, imports));
        return Files.readString(theirs.toPath().resolve(Web3WorkspaceIO.FILENAME));
    }

    private boolean told() throws Exception {
        return studio.status().contains("another project was opened");
    }

    @Test
    @DisplayName("Add Network: the next project takes neither the network nor its address")
    void addNetwork() throws Exception {
        String held = theirsHolds(List.of(GATEWAY), List.of(), List.of());
        boolean[] told = new boolean[1];
        answers(NotifyDescriptor.OK_OPTION, asked -> {
            Component form = (Component) asked.getMessage();
            StudioFixture.input(form, "Network name").setText("Gateway");
            StudioFixture.input(form, "RPC URL").setText("http://127.0.0.1:1/OURS");
            StudioFixture.input(form, "Chain id").setText("1");
            StudioFixture.all(form, JCheckBox.class).get(0).setSelected(true);
        });
        studio.edt(() -> {
            StudioFixture.button(studio.window, "Add Network\u2026").doClick();
            told[0] = said();
        });
        nothingChanged(held);
        assertThat(told[0]).as("it is said").isTrue();
    }

    /** EDT. The status line right after the gesture, before anything the re-aim posted answers. */
    private boolean said() {
        try {
            return told();
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    @Test
    @DisplayName("Remove Network: the next project's network of the same name stays, and so does its key")
    void removeNetwork() throws Exception {
        String held = theirsHolds(List.of(GATEWAY), List.of(), List.of());
        Web3WorkspaceIO.save(ours, new Web3WorkspaceIO.Workspace(List.of(GATEWAY), List.of(), List.of()));
        studio.bind(ours);
        studio.edt(() -> studio.selectNetwork(GATEWAY));
        studio.settle();
        answers(NotifyDescriptor.YES_OPTION, asked -> { });
        studio.press(studio.window, "Remove Network\u2026");
        nothingChanged(held);
    }

    @Test
    @DisplayName("Import ABI: the next project does not take the import")
    void importAbi() throws Exception {
        answers(NotifyDescriptor.OK_OPTION, asked -> {
            List<JTextComponent> fields = StudioFixture.all((Component) asked.getMessage(), JTextComponent.class);
            fields.get(0).setText("Token");
            fields.get(fields.size() - 1).setText(ABI);
        });
        studio.press(studio.window, "Import ABI\u2026");
        nothingChanged("");
    }

    @Test
    @DisplayName("Remove Import: the next project's import of the same name stays")
    void removeImported() throws Exception {
        String held = theirsHolds(List.of(), List.of(), List.of(new ImportedContract("Token", ABI, StudioFixture.OTHER)));
        Web3WorkspaceIO.save(ours, new Web3WorkspaceIO.Workspace(List.of(), List.of(),
                List.of(new ImportedContract("Token", ABI, ""))));
        studio.bind(ours);
        answers(NotifyDescriptor.OK_OPTION, asked -> { });
        studio.edt(studio.window.imports::removeImported);
        nothingChanged(held);
    }

    @Test
    @DisplayName("Attach to address: the contract of the project that was left is not opened in the next one")
    void attach() throws Exception {
        studio.edt(() -> studio.window.interact.openInteractFor(InteractSession.deploying(StudioFixture.VAULT, true)));
        answers(NotifyDescriptor.OK_OPTION, asked ->
                ((NotifyDescriptor.InputLine) asked).setInputText(StudioFixture.CONTRACT));
        studio.press(studio.window, "Attach to address\u2026");
        nothingChanged("");
        assertThat(studio.window.session).isNull();
    }

    @Test
    @DisplayName("Forget: a row that is in both address books leaves neither")
    void forget() throws Exception {
        DeploymentRecord row = new DeploymentRecord("Vault", StudioFixture.CONTRACT, "Local (anvil)", StudioFixture.TX, 1, 1L);
        String held = theirsHolds(List.of(), List.of(row), List.of());
        Web3WorkspaceIO.save(ours, new Web3WorkspaceIO.Workspace(List.of(), List.of(row), List.of()));
        studio.bind(ours);
        answers(NotifyDescriptor.YES_OPTION, asked -> { });
        studio.edt(() -> {
            javax.swing.JTable book = studio.table("Deployment address book");
            book.setRowSelectionInterval(0, 0);
            for (Component item : book.getComponentPopupMenu().getComponents()) {
                if (item instanceof javax.swing.JMenuItem entry && "Forget deployment".equals(entry.getText())) {
                    entry.doClick();
                }
            }
        });
        nothingChanged(held);
        assertThat(Web3WorkspaceIO.load(ours).deployments()).containsExactly(row);
    }
}
