package org.nmox.studio.rack.service;

import java.io.File;
import java.nio.file.Path;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Whatever waits for Workspace Trust hears of a grant, through any door
 * (3.5.10): the git chip's count and the language servers used to learn of
 * it only from the door they had opened themselves.
 */
class TrustGrantListenersTest {

    @BeforeEach
    void scratchStore() {
        WorkspaceTrust.clearForTest(); // never the developer's own grants (ledger 69)
        TrustNotices.forgetForTest();
    }

    @Test
    @DisplayName("one notice per folder: not again for the folder, not for a folder inside it; a sibling and a parent are their own")
    void oneNoticePerFolder(@TempDir Path dir) {
        File repo = dir.resolve("repo").toFile();
        assertThat(TrustNotices.firstFor(repo)).isTrue();
        assertThat(TrustNotices.firstFor(repo)).as("the same folder").isFalse();
        assertThat(TrustNotices.firstFor(new File(repo, "packages/app")))
                .as("a project inside an announced repository: the first click covers it").isFalse();
        assertThat(TrustNotices.firstFor(dir.resolve("repository").toFile()))
                .as("a sibling that shares the name's beginning is another folder").isTrue();
        assertThat(TrustNotices.firstFor(dir.toFile()))
                .as("a parent is not covered by a grant on its child").isTrue();
        assertThat(TrustNotices.firstFor(null)).isFalse();
    }
}
