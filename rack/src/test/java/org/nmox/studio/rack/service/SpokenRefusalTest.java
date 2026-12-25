package org.nmox.studio.rack.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.openide.awt.StatusDisplayer;

/**
 * A refusal said on the status line is seen while another sentence lingers
 * there (3.17.0). Found by a test that passed alone and failed within
 * fifteen seconds of another: MAESTRO's refusal was a plain status text,
 * and the sentence a folder's rack arrives with outranked it.
 *
 * <p>On a status line of the platform's own kind that only this test
 * writes to: the shared one showed another test's "Stopping 1 tool…" on
 * one CI machine in three.
 */
class SpokenRefusalTest {

    private StatusDisplayer line;

    @BeforeEach
    void aLineOfOurOwn() throws Exception {
        line = StatusDisplayer.getDefault().getClass().getDeclaredConstructor().newInstance();
        SpokenRefusal.line = () -> line;
    }

    @AfterEach
    void theRealLine() {
        SpokenRefusal.line = StatusDisplayer::getDefault;
    }

    @Test
    @DisplayName("a refusal replaces a sentence that lingers at the arrival sentence's importance; a plain status text does not, which is why")
    void aRefusalIsNotHiddenByALingeringSentence() {
        StatusDisplayer.Message lingering = line.setStatusText("this folder is not trusted yet", SpokenRefusal.IMPORTANCE);
        line.setStatusText("a plain text");
        assertThat(line.getStatusText()).as("the defect: a plain text is outranked while the sentence lingers")
                .isEqualTo("this folder is not trusted yet");

        SpokenRefusal.say("MAESTRO: REFUSED");

        assertThat(line.getStatusText()).isEqualTo("MAESTRO: REFUSED");
        lingering.clear(0);
    }

    /** What was asked of a sentence that is no longer the newest. */
    private static final class Before implements StatusDisplayer.Message {

        private final List<Integer> cleared = new ArrayList<>();

        @Override
        public void clear(int timeInMillis) {
            cleared.add(timeInMillis);
        }
    }

    @Test
    @DisplayName("the newer sentence takes the older one off the line, whichever of the two places says it: with anything more important in front, the platform puts the newer one behind")
    void theNewerSentenceIsTheOneSeen() throws Exception {
        StatusDisplayer.Message found = line.setStatusText("found 3 times", 700);
        StatusDisplayer.Message first = line.setStatusText("first", SpokenRefusal.IMPORTANCE);
        StatusDisplayer.Message second = line.setStatusText("second", SpokenRefusal.IMPORTANCE);
        ((Runnable) found).run(); // what clear() does, on this thread
        assertThat(line.getStatusText()).as("the platform's own doing, and the reason").isEqualTo("first");
        ((Runnable) first).run();
        assertThat(line.getStatusText()).isEqualTo("second");
        assertThat(second).isNotNull();

        Before before = new Before();
        SpokenRefusal.hold(before);
        SpokenRefusal.say("you chose Keep Safe");
        assertThat(before.cleared).containsExactly(0);

        Before again = new Before();
        SpokenRefusal.hold(again);
        java.lang.reflect.Method lingers = RackService.class.getDeclaredMethod("statusThatLingers", String.class);
        lingers.setAccessible(true);
        lingers.invoke(null, "this folder is trusted now");
        assertThat(again.cleared).containsExactly(0);
        assertThat(before.cleared).as("and it is let go of after that").hasSize(1);
    }

    @Test
    @DisplayName("it is said as plain characters, and it is bounded")
    void plainAndBounded() {
        SpokenRefusal.say("<html><b>X</b>");

        assertThat(line.getStatusText()).isNotEmpty().doesNotStartWith("<html>");
        assertThat(SpokenRefusal.LINGER_MS).isBetween(5_000, 30_000);
        assertThat(SpokenRefusal.IMPORTANCE).isBetween(1, 999);
    }
}
