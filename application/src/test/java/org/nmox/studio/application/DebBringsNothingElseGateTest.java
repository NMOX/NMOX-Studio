package org.nmox.studio.application;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Installing the Debian package installs the Debian package (3.15.0).
 *
 * <p>Every page says the installers need nothing else. The package's control
 * file said {@code Recommends: nodejs, npm, git}, apt installs what a package
 * recommends unless it is told not to, and Ubuntu's {@code npm} is four
 * hundred packages and a compiler. On a clean Ubuntu runner {@code apt
 * install ./nmox-studio_3.14.0_amd64.deb} reported "402 newly installed" and
 * 893 MB (Installed boot run 51485237276). The line had been in that lane's
 * log on every run since the lane existed, and the lane was green: it
 * checked that the app boots, not what arrived with it.
 *
 * <p>Held here: the control file requires only what the launcher runs on and
 * recommends nothing; the Installed boot lane asks apt what the package
 * would add BEFORE installing it and fails at the end of the lane unless the
 * answer is one package.
 */
class DebBringsNothingElseGateTest {

    private static final Path ROOT = Path.of("..").toAbsolutePath().normalize();

    /** The control file's fields, as the packaging script writes them. */
    private static List<String> control() throws IOException {
        String script = Files.readString(ROOT.resolve("packaging/linux/build-packages.sh"), StandardCharsets.UTF_8)
                .replace("\r\n", "\n");
        int from = script.indexOf("/DEBIAN/control\" <<CONTROL\n");
        assertThat(from).as("the heredoc that writes DEBIAN/control").isNotNegative();
        int to = script.indexOf("\nCONTROL\n", from);
        assertThat(to).as("its end").isGreaterThan(from);
        return script.substring(script.indexOf('\n', from) + 1, to).lines().toList();
    }

    @Test
    @DisplayName("the package requires bash and recommends nothing")
    void thePackageRecommendsNothing() throws IOException {
        List<String> fields = control();
        assertThat(fields).as("what the launcher script runs on, and nothing a machine may lack")
                .contains("Depends: bash");
        assertThat(fields).as("apt installs Recommends by default: 402 packages for this one, measured")
                .noneMatch(f -> f.startsWith("Recommends:"))
                .noneMatch(f -> f.startsWith("Pre-Depends:"));
        assertThat(fields).as("named for the reader of `apt show`, installed for nobody")
                .anyMatch(f -> f.startsWith("Suggests: ") && f.contains("nodejs") && f.contains("git"));
    }

    private static String lane() throws IOException {
        return GateSources.stripHashComments(Files.readString(
                ROOT.resolve(".github/workflows/installed-boot.yml"), StandardCharsets.UTF_8));
    }

    @Test
    @DisplayName("the runner asks apt what the package would add, before installing it")
    void theRunnerCountsWhatArrives() throws IOException {
        String wf = lane();
        int plan = wf.indexOf("LC_ALL=C apt-get install -s ./dl/nmox-studio_*_amd64.deb > apt-plan.txt");
        int install = wf.indexOf("sudo apt-get install -y ./dl/nmox-studio_*_amd64.deb");
        assertThat(plan).as("the simulated install").isNotNegative();
        assertThat(install).as("asked before the real one: afterwards apt would answer 0").isGreaterThan(plan);
        assertThat(wf.substring(plan, install)).as("the count is read from apt's own summary line")
                .contains("newly installed").contains("> apt-new.txt");
    }

    @Test
    @DisplayName("more than one package fails the lane, after the boot it must not hide")
    void anythingElseFailsTheLane() throws IOException {
        String wf = lane();
        int at = wf.indexOf("      - name: The package brings nothing else with it (Linux)\n");
        assertThat(at).as("the step that judges the count").isNotNegative();
        int end = wf.indexOf("\n      - name: ", at + 1);
        String step = wf.substring(at, end < 0 ? wf.length() : end);
        assertThat(step).contains("if: runner.os == 'Linux'")
                .contains("NEW=$(cat apt-new.txt)")
                .contains("if [ \"$NEW\" != \"1\" ]; then")
                .contains("exit 1");
        assertThat(at).as("an old release with the old answer is still booted first")
                .isGreaterThan(wf.indexOf("      - name: Boot what was installed (Linux)\n"));
    }

    @Test
    @DisplayName("the dry run's pointer file is read with either line ending")
    void theProofFileSurvivesAWindowsCheckout() throws IOException {
        String wf = lane();
        int read = wf.indexOf("read -r RUN VERSION < .github/installed-boot.from-run");
        int check = wf.indexOf("printf '%s' \"$VERSION\" | grep -Eq", read);
        assertThat(read).isNotNegative();
        assertThat(check).isGreaterThan(read);
        assertThat(wf.substring(read, check)).as("a carriage return made 3.14.0 \"not a version\" on the Windows lane")
                .contains("VERSION=${VERSION%$'\\r'}");
    }
}
