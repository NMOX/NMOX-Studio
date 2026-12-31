package org.nmox.studio.core.trust;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.nmox.studio.core.process.FolderTrust;
import org.nmox.studio.core.process.ProcessSupport;
import org.nmox.studio.core.spi.TrustQuestion;

/**
 * How {@code core.process} reaches the rule, which it may not name. Were
 * the answer not found, nothing would fail: git's ceiling would be the
 * start folder itself, and a project in a part of its own repository would
 * have no git. So the way there is walked here.
 */
class TrustedFoldersTest {

    @TempDir
    Path tmp;

    private String homeBefore;
    private Path project;
    private Path part;

    @BeforeEach
    void aTrustedProject() throws Exception {
        homeBefore = System.getProperty("user.home");
        Path root = tmp.toRealPath();
        System.setProperty("user.home", Files.createDirectory(root.resolve("home")).toString());
        TrustRule.clearForTest();
        project = Files.createDirectories(root.resolve("code/project"));
        part = Files.createDirectories(project.resolve("packages/app"));
    }

    @AfterEach
    void restore() {
        TrustRule.clearForTest();
        System.setProperty("user.home", homeBefore);
    }

    @Test
    @DisplayName("git's ceiling is the trusted folder's parent, asked through the seam; the folder itself where nobody said yes")
    void gitsCeiling() {
        assertThat(ProcessSupport.gitFence(part.toFile())).containsEntry("GIT_CEILING_DIRECTORIES", part.toString());
        TrustRule.trust(project.toFile());
        assertThat(ProcessSupport.gitFence(part.toFile())).containsEntry("GIT_CEILING_DIRECTORIES", project.getParent().toString());
    }

    @Test
    @DisplayName("the seam says what the rule says, for a folder that may start, one that may not, and none")
    void whatTheRuleSays() {
        FolderTrust seam = FolderTrust.find();
        assertThat(seam.mayStart(project.toFile())).isFalse();
        assertThat(seam.trustedRoot(project.toFile())).isNull();
        TrustRule.trust(project.toFile());
        assertThat(seam.mayStart(project.toFile())).isTrue();
        assertThat(seam.trustedRoot(part.toFile())).isEqualTo(project.toFile());
        assertThat(seam.trustedRoot(null)).isNull();
    }

    @Test
    @DisplayName("without the rack there is nobody to ask, and the answer is no, a trusted folder too: a missing question never starts a project's code")
    void nobodyToAsk() {
        TrustRule.trust(project.toFile());
        assertThat(TrustQuestion.ask(project.toFile())).isFalse();
        assertThat(TrustQuestion.ask(new File("untrusted"))).isFalse();
    }
}
