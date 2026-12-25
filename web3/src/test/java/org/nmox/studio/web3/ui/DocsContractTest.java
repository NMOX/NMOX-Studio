package org.nmox.studio.web3.ui;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import javax.swing.JTree;
import javax.swing.SwingUtilities;
import javax.swing.tree.DefaultMutableTreeNode;
import javax.swing.tree.DefaultTreeModel;
import javax.swing.tree.TreePath;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import org.nmox.studio.web3.model.ContractArtifact;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The Foundry project Contract Studio's picture shows. It must stand on its
 * own — no library imports, so {@code forge build} compiles offline — and a
 * restage over an already-built project must not build again.
 */
class DocsContractTest {

    @Test
    @DisplayName("the escrow project is a self-contained Foundry project beside the demo shop")
    void stagesASelfContainedProject(@TempDir Path home) throws Exception {
        // an existing out/ means built: the stage must not spawn forge again
        Files.createDirectories(home.resolve(DocsContract.PROJECT).resolve("out"));
        File dir = new DocsContract().stage(home.toFile(), "{}", "de");
        assertThat(dir.toPath()).isEqualTo(home.resolve(DocsContract.PROJECT));
        assertThat(Files.readString(dir.toPath().resolve("foundry.toml"))).contains("offline = true");
        String escrow = Files.readString(dir.toPath().resolve("src/StorefrontEscrow.sol"));
        assertThat(escrow).contains("contract StorefrontEscrow");
        for (String source : new String[]{escrow, Files.readString(dir.toPath().resolve("src/IRefundPolicy.sol"))}) {
            assertThat(source.lines().filter(l -> l.startsWith("import")))
                    .allMatch(l -> l.contains("\"./"), "imports only its own sources, never a library");
        }
        assertThat(Files.list(dir.toPath().resolve("out"))).isEmpty();
    }

    @Test
    @DisplayName("forge runs only in a folder the scene made: one that was there may hold somebody's own settings (3.17.0)")
    void forgeRunsOnlyInAFolderItMade() throws Exception {
        String src = Files.readString(Path.of("src/main/java/org/nmox/studio/web3/ui/DocsContract.java"))
                .replace("\r\n", "\n");
        assertThat(src).contains("boolean made = !Files.exists(dir, java.nio.file.LinkOption.NOFOLLOW_LINKS);\n"
                + "        Files.createDirectories(").contains("        if (made) {\n            try {\n"
                + "                ProcessSupport.BoundedResult built = ProcessSupport.runBounded(");
    }

    @Test
    @DisplayName("with no Contract Studio window the scene is quiet and never ready")
    void quietWithoutAWindow() {
        DocsContract scene = new DocsContract();
        scene.arrange();
        assertThat(scene.ready()).isFalse();
        assertThat(scene.id()).isEqualTo("contract-studio");
    }

    @Test
    @DisplayName("the picture has the escrow open, not an empty pane: the scene selects the contract it stages (3.15.0)")
    void thePictureHasAContractOpen() throws Exception {
        assertThat(DocsContract.ESCROW).as("the contract the scene opens is the one it stages")
                .contains("contract " + DocsContract.SHOWN + " ");
        ContractArtifact escrow = new ContractArtifact(DocsContract.SHOWN, "src/StorefrontEscrow.sol", List.of(), "0x00", "0x00");
        ContractArtifact other = new ContractArtifact("FourteenDayPolicy", "src/IRefundPolicy.sol", List.of(), "0x00", "0x00");
        String[] selected = new String[3];
        boolean[] shown = new boolean[3];
        boolean[] unfolded = new boolean[1];
        SwingUtilities.invokeAndWait(() -> {
            DefaultMutableTreeNode root = new DefaultMutableTreeNode("root");
            DefaultMutableTreeNode contracts = new DefaultMutableTreeNode("Contracts");
            root.add(contracts);
            JTree tree = new JTree(new DefaultTreeModel(root));
            selected[0] = Web3StudioTopComponent.selectedContractName(tree);
            shown[0] = Web3StudioTopComponent.showContract(tree, contracts, DocsContract.SHOWN);   // nothing built yet
            DefaultMutableTreeNode escrowNode = new DefaultMutableTreeNode(escrow);
            escrowNode.add(new DefaultMutableTreeNode("fund(uint256)"));
            contracts.add(new DefaultMutableTreeNode(other));
            contracts.add(escrowNode);
            ((DefaultTreeModel) tree.getModel()).nodeStructureChanged(contracts);
            shown[1] = Web3StudioTopComponent.showContract(tree, contracts, DocsContract.SHOWN);
            selected[1] = Web3StudioTopComponent.selectedContractName(tree);
            unfolded[0] = tree.isExpanded(new TreePath(escrowNode.getPath()));
            shown[2] = Web3StudioTopComponent.showContract(tree, contracts, "NoSuchContract");
            selected[2] = Web3StudioTopComponent.selectedContractName(tree);
        });
        assertThat(selected[0]).as("a fresh tree has nothing selected").isNull();
        assertThat(shown[0]).as("a build without the contract is not a picture").isFalse();
        assertThat(shown[1]).as("the staged contract is opened").isTrue();
        assertThat(selected[1]).isEqualTo(DocsContract.SHOWN);
        assertThat(unfolded[0]).as("its functions and events are listed under it").isTrue();
        assertThat(shown[2]).as("a name the build does not hold is never reported as shown").isFalse();
        assertThat(selected[2]).as("and asking for it disturbs nothing").isEqualTo(DocsContract.SHOWN);
        String scene = Files.readString(Path.of("src/main/java/org/nmox/studio/web3/ui/DocsContract.java"));
        assertThat(scene).as("ready() is what the forge waits on before it paints")
                .contains("studio.docsReady() && studio.docsShow(SHOWN)");
    }
}
