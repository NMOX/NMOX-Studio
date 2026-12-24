package org.nmox.studio.application;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The installed-boot check runs where there is no Java (3.14.0).
 *
 * <p>Every installer promises "nothing else to install". The Installed boot
 * workflow was the check of that promise, and it ran on runners that carry
 * JDKs in every place a launcher looks, with only {@code JAVA_HOME} unset.
 * The launcher found one, the bundled line overrode the choice, the log
 * named the bundled runtime, and the check stayed green through every
 * release in which a macOS or Linux install could not start on a machine
 * with no Java (the conf exited before reaching its own runtime; measured on
 * 3.13.4). A check passes for the wrong reason when its machine has what the
 * user's lacks.
 *
 * <p>Held here: on Linux and on macOS the workflow takes every Java off the
 * runner and proves none answers BEFORE it boots what was installed, and
 * the workflow never sets one up.
 */
class InstalledBootHasNoJavaGateTest {

    private static final Path WORKFLOW = Path.of("..", ".github", "workflows", "installed-boot.yml")
            .toAbsolutePath().normalize();

    private static String workflow() throws IOException {
        return GateSources.stripHashComments(Files.readString(WORKFLOW, StandardCharsets.UTF_8));
    }

    private static String step(String wf, String name) {
        int at = wf.indexOf("- name: " + name + "\n");
        assertThat(at).as("the step named \"%s\"", name).isNotNegative();
        int next = wf.indexOf("\n      - ", at + 1);
        return wf.substring(at, next < 0 ? wf.length() : next);
    }

    @Test
    @DisplayName("Linux: the JDKs are moved away and nothing answers, before the installed app is booted")
    void linuxBootsWithNoJava() throws Exception {
        String wf = workflow();
        String away = step(wf, "Take every Java off this machine (Linux)");
        assertThat(away).contains("if: runner.os == 'Linux'")
                .contains("sudo mv /usr/lib/jvm /usr/lib/jvm.away")
                .as("moving a directory proves nothing; a java that still answers fails the lane")
                .contains("java -version >/dev/null 2>&1; then").contains("exit 1");
        assertThat(wf.indexOf("- name: Take every Java off this machine (Linux)"))
                .isLessThan(wf.indexOf("- name: Boot what was installed (Linux)"));
    }

    @Test
    @DisplayName("macOS: the JDKs are moved away and neither java_home nor the java stub answers, before the installed app is booted")
    void macBootsWithNoJava() throws Exception {
        String wf = workflow();
        String away = step(wf, "Take every Java off this machine (macOS)");
        assertThat(away).contains("if: runner.os == 'macOS'")
                .contains("/Library/Java/JavaVirtualMachines")
                .contains("sudo mv \"$d\" \"$d.away\"")
                .contains("/usr/libexec/java_home >/dev/null 2>&1 || java -version >/dev/null 2>&1; then")
                .contains("exit 1");
        assertThat(wf.indexOf("- name: Take every Java off this machine (macOS)"))
                .isLessThan(wf.indexOf("- name: Boot what was installed (macOS)"));
    }

    @Test
    @DisplayName("the boots still demand the bundled runtime by name, and the workflow never sets a Java up")
    void theBootsNameTheBundledRuntime() throws Exception {
        String wf = workflow();
        assertThat(step(wf, "Boot what was installed (Linux)"))
                .contains("BOOT_SMOKE_EXPECT_RUNTIME=/opt/nmox-studio/jre");
        assertThat(step(wf, "Boot what was installed (macOS)"))
                .contains("BOOT_SMOKE_EXPECT_RUNTIME=\"$APP/jre\"");
        assertThat(wf).as("a Java set up for the workflow is a Java in the launcher's reach")
                .doesNotContain("setup-java");
    }

    @Test
    @DisplayName("a dry run's installers can be proven before the tag, and the file that asks for it never ships")
    void aDryRunCanBeInstalledBeforeTheTag() throws Exception {
        String wf = workflow();
        String pick = step(wf, "Pick the release");
        assertThat(pick).as("the branch names the dry run and the version it was stamped with")
                .contains("if [ -z \"$TAG\" ] && [ -f .github/installed-boot.from-run ]; then")
                .contains("read -r RUN VERSION < .github/installed-boot.from-run")
                .contains("echo \"run=$RUN\" >> \"$GITHUB_OUTPUT\"");
        assertThat(pick.indexOf("TAG=\"${{ github.event.inputs.tag }}\""))
                .as("a tag somebody asked for by name wins over the file")
                .isLessThan(pick.indexOf("installed-boot.from-run"));
        assertThat(step(wf, "Download the package (Linux)"))
                .contains("gh run download \"$RUN\"").contains("-n linux-artifacts")
                .contains("gh release download");
        assertThat(step(wf, "Download the disk image (macOS)"))
                .contains("gh run download \"$RUN\"").contains("-n macos-artifacts")
                .contains("gh release download");
        assertThat(wf).as("reading another run's artifacts needs the permission").contains("actions: read");
        assertThat(Files.exists(Path.of("..", ".github", "installed-boot.from-run")))
                .as("on main this file would make every release's installed boot install an old dry run instead: "
                        + "it lives on an installed/** proof branch and nowhere else")
                .isFalse();
    }
}
