package org.nmox.studio.core.process;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class InstallHintsTest {

    @Test
    @DisplayName("every tool has a line for each system, and none names another system's package manager")
    void eachSystemItsOwn() {
        assertThat(InstallHints.tools()).hasSizeGreaterThan(90);
        for (String tool : InstallHints.tools()) {
            assertThat(InstallHints.of(tool, "mac")).as(tool + " on a Mac").isNotBlank().doesNotContain("apt ", "winget", "scoop");
            assertThat(InstallHints.of(tool, "linux")).as(tool + " on Linux").isNotBlank().doesNotContain("brew", "winget", "scoop");
            assertThat(InstallHints.of(tool, "windows")).as(tool + " on Windows").isNotBlank().doesNotContain("brew", "sudo", "apt ", "| bash");
        }
    }

    @Test
    @DisplayName("npm is not a thing one installs: its line is Node's, and an unknown tool has none")
    void whatBringsIt() {
        assertThat(InstallHints.broughtBy("npm")).isEqualTo("node");
        assertThat(InstallHints.broughtBy("go")).isEqualTo("go");
        assertThat(InstallHints.of("npx", "windows")).isEqualTo("winget install -e --id OpenJS.NodeJS.LTS");
        assertThat(InstallHints.of("no-such-tool")).isEmpty();
        assertThat(InstallHints.broughtBy("no-such-tool")).isEqualTo("no-such-tool");
    }

    @Test
    @DisplayName("the file is one line for each tool, in order, with a tab between two cells")
    void theFile() throws Exception {
        List<String> names = Files.readAllLines(Path.of("src/main/resources/org/nmox/studio/core/process/install-hints.txt")).stream()
                .filter(line -> !line.startsWith("#")).peek(line -> assertThat(line.split("\t")).as(line)
                        .matches(cells -> cells.length == 4 || cells.length == 2 && cells[1].startsWith("= ")))
                .map(line -> line.split("\t")[0]).toList();
        assertThat(names).isSorted().doesNotHaveDuplicates();
    }
}
