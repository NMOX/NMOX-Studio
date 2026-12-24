package org.nmox.studio.ui.actions;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.Function;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * After File ▸ Open Folder… the window in front is the one with the
 * folder's files in it. It was the Workbench, which has no file tree.
 * Which tab is painted in front is the window system's; what is asked of
 * it is held here, with the windows as a seam.
 */
class OpenFolderFrontsTheTreeTest {

    private final List<String> did = new ArrayList<>();
    private final Set<String> present = new HashSet<>(Set.of(OpenFolderAction.FILE_TREE, OpenFolderAction.WORKBENCH));
    private final File folder = new File("storefront").getAbsoluteFile();

    private Function<String, OpenFolderAction.Window> realWindows;
    private Consumer<File> realAimer;

    @BeforeEach
    void seams() {
        realWindows = OpenFolderAction.windows;
        realAimer = OpenFolderAction.aimer;
        OpenFolderAction.aimer = dir -> did.add("aim " + dir.getName());
        OpenFolderAction.windows = id -> !present.contains(id) ? null : new OpenFolderAction.Window() {
            @Override
            public void open() {
                did.add("open " + id);
            }

            @Override
            public void front() {
                did.add("front " + id);
            }
        };
    }

    @AfterEach
    void theRealOnes() {
        OpenFolderAction.windows = realWindows;
        OpenFolderAction.aimer = realAimer;
    }

    @Test
    @DisplayName("the folder is aimed first, then the file tree is what comes forward; the Workbench is opened and stays behind it")
    void theTreeComesForward() {
        OpenFolderAction.openFolder(folder);
        assertThat(did).containsExactly("aim storefront",
                "open ProjectExplorerTopComponent",
                "open ProjectStudioTopComponent", "front ProjectStudioTopComponent");
        assertThat(did).as("the last window asked forward is the one left in front")
                .last().isEqualTo("front " + OpenFolderAction.FILE_TREE);
        assertThat(did).doesNotContain("front " + OpenFolderAction.WORKBENCH);
    }

    @Test
    @DisplayName("without a Project Studio the Workbench comes forward, as it did; with neither window the folder is still aimed")
    void whereThereIsNoTree() {
        present.remove(OpenFolderAction.FILE_TREE);
        OpenFolderAction.openFolder(folder);
        assertThat(did).containsExactly("aim storefront",
                "open ProjectExplorerTopComponent", "front ProjectExplorerTopComponent");

        did.clear();
        present.clear();
        OpenFolderAction.openFolder(folder);
        assertThat(did).containsExactly("aim storefront");
    }

    @Test
    @DisplayName("the ids are the two windows' own: Project Studio holds the file tree, and both dock in the same strip")
    void theIdsAreTheWindowsOwn() throws Exception {
        String studio = Files.readString(Path.of("..", "rack", "src", "main", "java", "org", "nmox", "studio", "rack",
                "projectstudio", "ProjectStudioTopComponent.java"), StandardCharsets.UTF_8);
        String workbench = Files.readString(Path.of("..", "project", "src", "main", "java", "org", "nmox", "studio",
                "project", "ProjectExplorerTopComponent.java"), StandardCharsets.UTF_8);
        assertThat(studio).contains("preferredID = \"" + OpenFolderAction.FILE_TREE + "\"")
                .contains("@TopComponent.Registration(mode = \"explorer\"")
                .contains("FileTreePanel");
        assertThat(workbench).contains("preferredID = \"" + OpenFolderAction.WORKBENCH + "\"")
                .contains("@TopComponent.Registration(mode = \"explorer\"")
                .as("the Workbench has no file tree: that is why it is not what comes forward")
                .doesNotContain("FileTreePanel");
    }
}
