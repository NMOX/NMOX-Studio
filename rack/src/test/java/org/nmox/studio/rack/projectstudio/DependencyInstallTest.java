package org.nmox.studio.rack.projectstudio;

import java.io.File;
import java.nio.file.Path;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.nmox.studio.core.process.InstallHints;
import org.nmox.studio.rack.projectstudio.DependencyInstall.End;

import static org.assertj.core.api.Assertions.assertThat;

/** The first install of a new project: how its end is told apart, and what is said then. */
class DependencyInstallTest {

    @ParameterizedTest
    @ValueSource(strings = {
        "npm error code ENOTFOUND",
        "npm error errno ETIMEDOUT",
        "npm error code ECONNREFUSED",
        "npm error code EAI_AGAIN",
        "npm error FetchError: request to https://registry.npmjs.org/vite failed, reason: connect EHOSTUNREACH 1.2.3.4:443",
        "npm error code SELF_SIGNED_CERT_IN_CHAIN",
        " ERR_PNPM_META_FETCH_FAIL  GET https://registry.npmjs.org/vite: request failed",
        "error: ConnectionRefused downloading package manifest vite"})
    @DisplayName("what the package managers print when nobody answers is told from any other failure")
    void noNetwork(String line) {
        String said = DependencyInstall.nobodyAnswers(line);
        assertThat(said).isNotNull();
        assertThat(DependencyInstall.end(1, false, said)).isEqualTo(End.NO_NETWORK);
    }

    @ParameterizedTest
    @ValueSource(strings = {
        "npm error code ERESOLVE",
        "npm error code E404",
        "npm error code EACCES",
        "npm error 404 Not Found - GET https://registry.npmjs.org/enotfound-helper",
        "added 12 packages in 2s"})
    @DisplayName("a registry that did answer is not called unreachable")
    void otherFailures(String line) {
        assertThat(DependencyInstall.nobodyAnswers(line)).isNull();
        assertThat(DependencyInstall.end(1, false, null)).isEqualTo(End.FAILED);
    }

    @Test
    @DisplayName("an install that came through after a retry is done, and a stopped one is no failure")
    void doneAndStopped() {
        assertThat(DependencyInstall.end(0, false, "ETIMEDOUT")).isEqualTo(End.DONE);
        assertThat(DependencyInstall.end(143, true, "ETIMEDOUT")).isEqualTo(End.STOPPED);
    }

    @Test
    @DisplayName("each ending says its own next step")
    void words() {
        assertThat(DependencyInstall.words(End.NO_TOOL, "npm", -1, null, "Project Setup"))
                .contains("node (npm)", InstallHints.of("node"), "Try Again", "no need to start NMOX Studio again")
                .doesNotContain("registry", "exit code");
        assertThat(DependencyInstall.words(End.NO_NETWORK, "pnpm", 1, "ENOTFOUND", "Project Setup"))
                .contains("pnpm could not reach its package registry (ENOTFOUND)", "proxy's address");
        assertThat(DependencyInstall.words(End.FAILED, "npm", 7, null, "Experiment Setup"))
                .contains("exit code 7", "Rack: Experiment Setup", "Tools ▸ Environment Doctor");
    }

    @ParameterizedTest
    @EnumSource(ProjectTemplates.class)
    @DisplayName("a template says npm exactly where it writes a package.json, so the install box shows only there")
    void toolMatchesWhatIsWritten(ProjectTemplates template, @TempDir Path dir) throws Exception {
        File made = dir.resolve("made").toFile();
        template.generate(made, "made");
        assertThat(new File(made, "package.json").isFile()).isEqualTo("npm".equals(template.tool()));
        assertThat(template.tool().isEmpty() || InstallHints.tools().contains(template.tool())).as(template.tool()).isTrue();
    }

    @Test
    @DisplayName("a drop-in template needs npm where its files hold a package.json, and otherwise says nothing")
    void dropIns() {
        assertThat(NewProjectDialog.toolOf(new UserTemplates.Custom("a", "", Map.of("package.json", "{}"), null))).isEqualTo("npm");
        assertThat(NewProjectDialog.toolOf(new UserTemplates.Custom("p", "", Map.of("package.json", "{\"packageManager\":\"pnpm@11.2.0\"}"), null))).isEqualTo("pnpm");
        assertThat(NewProjectDialog.toolOf(new UserTemplates.Custom("y", "", Map.of("package.json", "{{all}}", "yarn.lock", ""), null))).isEqualTo("yarn");
        assertThat(NewProjectDialog.toolOf(new UserTemplates.Custom("b", "", Map.of("main.c", ""), null))).isNull();
        assertThat(NewProjectDialog.toolOf(ProjectTemplates.GO_SERVICE)).isEqualTo("go");
        assertThat(NewProjectDialog.toolOf(null)).isNull();
    }
}
