package org.nmox.studio.rack.service;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.DisabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.api.io.TempDir;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * A tool the person started by hand for ONE file (3.17.0): Debug File,
 * Run Focused Test, Debug in Browser, Format with Prettier. Which folder
 * the question is about, and the one case where there is none.
 */
class LooseFileTrustTest {

    @TempDir
    Path tmp;

    private String homeBefore;
    private Path home;
    private Path workspace;
    private final List<File> asked = new ArrayList<>();
    private final List<String> said = new ArrayList<>();

    private static final Predicate<File> HAS_MANIFEST = dir -> new File(dir, "package.json").isFile();

    @BeforeEach
    void aHomeOfOurOwnAndNobodyTrusted() throws Exception {
        homeBefore = System.getProperty("user.home");
        home = Files.createDirectory(tmp.toRealPath().resolve("home"));
        workspace = Files.createDirectory(home.resolve("NMOX"));
        System.setProperty("user.home", home.toString());
        WorkspaceTrust.clearForTest();
        WorkspaceTrust.question = folder -> {
            asked.add(folder);
            return false;
        };
        Heard.into(said);
    }

    @AfterEach
    void restore() {
        Heard.stop();
        WorkspaceTrust.resetQuestion();
        WorkspaceTrust.clearForTest();
        System.setProperty("user.home", homeBefore);
    }

    private static File file(Path dir, String name) throws Exception {
        return Files.writeString(Files.createDirectories(dir).resolve(name), "1;").toFile();
    }

    @Test
    @DisplayName("the folder is the nearest one with a manifest; a stray manifest in the home folder or the default workspace is not the project of what lies beneath")
    void theFolder() throws Exception {
        File inProject = file(home.resolve("code/app/src"), "a.js");
        File inWorkspaceProject = file(workspace.resolve("plain"), "b.js");
        File loose = file(home, "c.js");
        Files.writeString(home.resolve("code/app/package.json"), "{}");

        assertThat(WorkspaceTrust.folderFor(inProject, HAS_MANIFEST)).isEqualTo(home.resolve("code/app").toFile());

        Files.writeString(home.resolve("package.json"), "{}");
        Files.writeString(workspace.resolve("package.json"), "{}");

        assertThat(WorkspaceTrust.folderFor(inWorkspaceProject, HAS_MANIFEST)).as("its own folder, not the workspace")
                .isEqualTo(workspace.resolve("plain").toFile());
        assertThat(WorkspaceTrust.folderFor(file(home.resolve("other"), "d.js"), HAS_MANIFEST)).as("nor home")
                .isEqualTo(home.resolve("other").toFile());
        assertThat(WorkspaceTrust.folderFor(loose, HAS_MANIFEST)).isEqualTo(home.toFile());
    }

    @Test
    @DisplayName("a file lying directly in the home folder, or directly in the default workspace, is started with nobody asked and nothing stored")
    void theTwoOwnFolders() throws Exception {
        assertThat(WorkspaceTrust.requestTrustForFile(file(home, "a.js"), home.toFile())).isTrue();
        assertThat(WorkspaceTrust.requestTrustForFile(file(workspace, "a.js"), workspace.toFile())).isTrue();

        assertThat(asked).isEmpty();
        assertThat(said).isEmpty();
        assertThat(WorkspaceTrust.isTrusted(home.toFile())).isFalse();
        assertThat(WorkspaceTrust.isTrusted(workspace.toFile())).isFalse();
    }

    @Test
    @DisplayName("each half alone is not enough: a file beneath, started in the home folder; and a file in the home folder, started in a project")
    void eachHalfAlone() throws Exception {
        File beneath = file(workspace.resolve("evil"), "a.js");

        assertThat(WorkspaceTrust.requestTrustForFile(beneath, workspace.toFile()))
                .as("the file is a clone's, whatever folder its tool would start in").isFalse();
        assertThat(asked).as("nobody is asked about the workspace").isEmpty();
        assertThat(said).hasSize(1);

        File project = workspace.resolve("evil").toFile();
        assertThat(WorkspaceTrust.requestTrustForFile(file(home, "mine.js"), project)).isFalse();
        assertThat(asked).as("the tool would start in the clone: that is the question").containsExactly(project);
    }

    @Test
    @DisplayName("no file named (a launch a configuration describes): the ordinary rule, home included; a folder above home is not one of the two")
    void theOrdinaryRule() throws Exception {
        assertThat(WorkspaceTrust.requestTrustForFile(null, home.toFile())).isFalse();
        assertThat(WorkspaceTrust.requestTrustForFile(file(home, "a.js"), null)).isFalse();
        File above = file(home.getParent(), "a.js");
        assertThat(WorkspaceTrust.requestTrustForFile(above, above.getParentFile())).isFalse();
        assertThat(asked).isEmpty();
    }

    @Test
    @DisplayName("a file in an ordinary folder: asked about the project; Keep Safe starts nothing, a stored yes starts it with nobody asked again")
    void anOrdinaryProject() throws Exception {
        File file = file(home.resolve("code/app/src"), "a.js");
        File project = home.resolve("code/app").toFile();

        assertThat(WorkspaceTrust.requestTrustForFile(file, project)).isFalse();
        assertThat(asked).containsExactly(project);

        WorkspaceTrust.trust(project);
        assertThat(WorkspaceTrust.requestTrustForFile(file, project)).isTrue();
        assertThat(asked).hasSize(1);
    }

    @Test
    @DisplayName("a file reached through a link that leads out of the trusted project: asked about where it leads, not started on the project's yes")
    @DisabledOnOs(value = OS.WINDOWS, disabledReason = "making a link needs a privilege there")
    void throughALinkThatLeadsOut() throws Exception {
        Path project = Files.createDirectories(home.resolve("code/app"));
        Path elsewhere = Files.createDirectories(home.resolve("downloads/evil"));
        file(elsewhere, "a.py");
        Files.createSymbolicLink(project.resolve("vendor"), elsewhere);
        WorkspaceTrust.trust(project.toFile());

        assertThat(WorkspaceTrust.requestTrustForFile(project.resolve("vendor/a.py").toFile(), project.toFile())).isFalse();
        assertThat(asked).containsExactly(elsewhere.toFile());
    }
}
