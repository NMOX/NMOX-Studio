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
import org.junit.jupiter.api.io.TempDir;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * A Keep Safe is remembered for the session by everything that is not a
 * person's press (3.17.0): a TEMPO tick raised the modal question once per
 * tick, with the switch that stops the clock behind the dialog.
 */
class TrustAnswersTest {

    @TempDir
    Path tmp;

    private final List<File> asked = new ArrayList<>();
    private boolean answer;
    private final Predicate<File> question = folder -> {
        asked.add(folder);
        return answer;
    };

    @BeforeEach
    @AfterEach
    void aNewSession() {
        WorkspaceTrust.clearForTest();
    }

    @Test
    @DisplayName("a relayed start asks once; after Keep Safe it is refused without the question, and a press asks again")
    void keepSafeIsRememberedForRelayedStarts() throws Exception {
        File folder = Files.createDirectory(tmp.resolve("clone")).toFile();
        boolean[] relayed = new boolean[3];

        TrustAnswers.asRelayed(() -> relayed[0] = TrustAnswers.ask(folder, question));
        TrustAnswers.asRelayed(() -> relayed[1] = TrustAnswers.ask(folder, question));
        TrustAnswers.asRelayed(() -> relayed[2] = TrustAnswers.ask(folder, question));

        assertThat(relayed).containsOnly(false);
        assertThat(asked).as("one dialog for three ticks").containsExactly(folder);
        assertThat(TrustAnswers.keptSafe(folder)).isTrue();

        assertThat(TrustAnswers.ask(folder, question)).isFalse();
        assertThat(asked).as("a press is the person, there to answer").hasSize(2);
    }

    @Test
    @DisplayName("the memory is per folder: a refusal for one says nothing about another")
    void perFolder() throws Exception {
        File one = Files.createDirectory(tmp.resolve("one")).toFile();
        File two = Files.createDirectory(tmp.resolve("two")).toFile();
        TrustAnswers.asRelayed(() -> TrustAnswers.ask(one, question));

        TrustAnswers.asRelayed(() -> TrustAnswers.ask(two, question));

        assertThat(asked).containsExactly(one, two);
    }

    @Test
    @DisplayName("a yes at a press ends the remembered refusal")
    void aYesForgets() throws Exception {
        File folder = Files.createDirectory(tmp.resolve("clone")).toFile();
        TrustAnswers.ask(folder, question);
        assertThat(TrustAnswers.keptSafe(folder)).isTrue();

        answer = true;
        assertThat(TrustAnswers.ask(folder, question)).isTrue();

        assertThat(TrustAnswers.keptSafe(folder)).isFalse();
        boolean[] relayed = new boolean[1];
        TrustAnswers.asRelayed(() -> relayed[0] = TrustAnswers.ask(folder, question));
        assertThat(relayed[0]).as("the relayed start is asked again, and answered").isTrue();
        assertThat(asked).hasSize(3);
    }

    @Test
    @DisplayName("a grant through any other door ends it too")
    void aGrantForgets() throws Exception {
        File folder = Files.createDirectory(tmp.resolve("clone")).toFile();
        TrustAnswers.ask(folder, question);
        assertThat(TrustAnswers.keptSafe(folder)).isTrue();

        WorkspaceTrust.trust(folder);

        assertThat(TrustAnswers.keptSafe(folder)).isFalse();
    }

    @Test
    @DisplayName("only a delivery is relayed, and only while it runs; nothing is asked about no folder")
    void relayedIsScoped() {
        assertThat(TrustAnswers.isRelayed()).isFalse();
        boolean[] inside = new boolean[2];
        TrustAnswers.asRelayed(() -> {
            inside[0] = TrustAnswers.isRelayed();
            TrustAnswers.asRelayed(() -> { });
            inside[1] = TrustAnswers.isRelayed();
        });
        assertThat(inside).as("a nested delivery does not end the outer one").containsOnly(true);
        assertThat(TrustAnswers.isRelayed()).isFalse();

        assertThat(TrustAnswers.ask(null, question)).isFalse();
        assertThat(asked).isEmpty();
    }
}
