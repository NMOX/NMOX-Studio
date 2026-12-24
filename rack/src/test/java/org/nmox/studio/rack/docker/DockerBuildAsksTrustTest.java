package org.nmox.studio.rack.docker;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.nmox.studio.rack.GateSources;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Build Image and Run Container ask Workspace Trust before docker is
 * started in the project folder (3.15.0).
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
    @DisplayName("the trust question comes before the spawn, about the project folder, and a no starts nothing")
    void trustBeforeTheSpawn() throws Exception {
        String src = source();
        int m = src.indexOf("private void dockerizeCommand(String... args) {");
        assertThat(m).isPositive();
        String body = src.substring(m, src.indexOf("\n    }\n", m));
        int gate = body.indexOf("if (!org.nmox.studio.rack.service.WorkspaceTrust.requestTrust(projectDir())) {\n            return;");
        int spawn = body.indexOf("CommandExecutor.run(");
        assertThat(gate).as("the question, and a no returns").isPositive();
        assertThat(spawn).as("the spawn").isPositive();
        assertThat(gate).as("asked BEFORE docker is started").isLessThan(spawn);
    }

    @Test
    @DisplayName("the panel has one door to a docker process in the project folder, and both buttons go through it")
    void oneDoor() throws Exception {
        String src = source();
        assertThat(src.split("CommandExecutor\\.run\\(", -1)).as("one spawn in the project folder").hasSize(2);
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
