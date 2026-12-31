package org.nmox.studio.rack.service;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.nmox.studio.core.spi.TrustQuestion;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The question as a module without the rack asks it (web3's forge
 * buttons). If the rack's answer were not found, {@link TrustQuestion#ask}
 * would say no to everybody and the buttons would never start anything.
 */
class RackTrustQuestionTest {

    @BeforeEach
    void nobodyTrusted() {
        WorkspaceTrust.clearForTest();
    }

    @AfterEach
    void theRealQuestion() {
        WorkspaceTrust.resetQuestion();
        WorkspaceTrust.clearForTest();
    }

    @Test
    @DisplayName("the question reaches the rack's dialog, once: a yes is stored and answers the next time, a no starts nothing")
    void itIsTheRacksQuestion(@TempDir Path tmp) throws Exception {
        File dir = Files.createDirectory(tmp.toRealPath().resolve("project")).toFile();
        List<File> asked = new ArrayList<>();
        WorkspaceTrust.question = folder -> !asked.add(folder);
        assertThat(TrustQuestion.ask(dir)).isFalse();
        assertThat(asked).containsExactly(dir);

        WorkspaceTrust.question = folder -> asked.add(folder) && WorkspaceTrust.trust(folder);
        assertThat(TrustQuestion.ask(dir)).isTrue();
        assertThat(TrustQuestion.ask(dir)).isTrue();
        assertThat(asked).containsExactly(dir, dir);
    }
}
