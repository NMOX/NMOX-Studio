package org.nmox.studio.rack.docker;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.nmox.studio.rack.GateSources;
import org.nmox.studio.rack.model.RackDevice;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Build Image and Run Container ask Workspace Trust before docker is
 * started in the project folder (3.17.0).
 *
 * <p>Measured with docker 29.10.2: the verbs the panel polls read no file
 * of the folder they are started in, and those run in the home folder
 * anyway. {@code docker build .} is the one that is aimed at the folder: it
 * builds the {@code Dockerfile} it finds there. The ledger blessed it for a
 * fixed argv.
 */
class DockerBuildAsksTrustTest {

    private static String source() throws Exception {
        return GateSources.stripComments(Files.readString(
                Path.of("src/main/java/org/nmox/studio/rack/docker/DockerPanelTopComponent.java"),
                StandardCharsets.UTF_8).replace("\r\n", "\n"));
    }

    @Test
    @DisplayName("Keep Safe, or any other reason, starts nothing and is said as it was given; a yes starts docker; the question is about the folder docker would start in")
    void keepSafeIsSaid() throws Exception {
        File dir = new File("some-project").getAbsoluteFile();
        List<File> asked = new ArrayList<>();
        List<String> said = new ArrayList<>();
        int[] spawns = {0};

        boolean started = DockerizeGate.start(dir, folder -> {
            asked.add(folder);
            return "the reason, whatever it was";
        }, said::add, () -> spawns[0]++);

        assertThat(started).isFalse();
        assertThat(asked).containsExactly(dir);
        assertThat(spawns[0]).as("docker build, in a folder nobody trusted").isZero();
        assertThat(said).as("a button that does nothing reads as a broken button")
                .containsExactly("the reason, whatever it was");

        said.clear();
        assertThat(DockerizeGate.start(dir, folder -> null, said::add, () -> spawns[0]++)).isTrue();
        assertThat(spawns[0]).isEqualTo(1);
        assertThat(said).as("nothing to refuse").isEmpty();

        assertThat(DockerizeGate.start(null, folder -> null, said::add, () -> spawns[0]++))
                .as("no folder is no place to start docker").isFalse();
        assertThat(spawns[0]).isEqualTo(1);
    }

    @Test
    @DisplayName("aimed at the home folder or the default workspace: docker is not started, nobody is asked, and the menu that opens a project is named")
    void theOwnFoldersAreNotBuilt() {
        File home = new File(System.getProperty("user.home"));
        List<File> asked = new ArrayList<>();
        List<String> said = new ArrayList<>();
        int[] spawns = {0};

        for (File own : List.of(home, new File(home, "NMOX"))) {
            assertThat(DockerizeGate.start(own, folder -> {
                asked.add(folder);
                return null;
            }, said::add, () -> spawns[0]++)).as(own.getPath()).isFalse();
        }

        assertThat(asked).isEmpty();
        assertThat(spawns[0]).isZero();
        assertThat(said).containsExactly(RackDevice.OPEN_A_PROJECT, RackDevice.OPEN_A_PROJECT);
    }

    @Test
    @DisplayName("WIRING PIN (source text): the window's one docker spawn in the project folder is inside that gate, asked through Workspace Trust, and both buttons go through it")
    void oneDoor() throws Exception {
        String src = source();
        assertThat(src.split("CommandExecutor\\.run\\(", -1)).as("one spawn in the project folder").hasSize(2);
        int m = src.indexOf("private void dockerizeCommand(String... args) {");
        assertThat(m).isPositive();
        String body = src.substring(m, src.indexOf("\n    }\n", m));
        int gate = body.indexOf("DockerizeGate.start(dir, org.nmox.studio.rack.service.WorkspaceTrust::askToStartHere, this::status, () -> {");
        assertThat(gate).as("the gate, with the production question and the status line").isPositive();
        assertThat(body.indexOf("CommandExecutor.run(\"HARBOR\", dir,")).as("the spawn is what the gate runs, in the folder asked about")
                .isGreaterThan(gate);
        assertThat(body.substring(0, gate)).as("nothing is started before the gate").doesNotContain("CommandExecutor");
        assertThat(src).contains("dockerizeCommand(\"build\", \"-t\", imageName(), \".\")")
                .contains("dockerizeCommand(\"run\", \"-d\", \"--name\"");
    }

    @Test
    @DisplayName("the polled verbs start in the home folder, never the project's: another tool run through the client says where it is")
    void thePollStartsInTheHomeFolder() throws Exception {
        boolean windows = org.openide.util.BaseUtilities.isWindows();
        DockerClient client = new DockerClient(windows ? "cmd" : "pwd");

        DockerClient.Result where = windows ? client.run(10, "/c", "cd") : client.run(10);

        assertThat(where.ok()).as(where.stderr()).isTrue();
        assertThat(Path.of(where.stdout().trim()).toRealPath())
                .isEqualTo(org.nmox.studio.core.process.ProcessSupport.neutralDir().toPath().toRealPath())
                .isNotEqualTo(Path.of("").toRealPath());
    }
}
