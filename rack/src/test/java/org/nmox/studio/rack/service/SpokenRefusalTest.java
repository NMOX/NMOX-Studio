package org.nmox.studio.rack.service;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.openide.awt.StatusDisplayer;

/**
 * A refusal said on the status line is seen while another sentence lingers
 * there (3.17.0). Found by a test that passed alone and failed within
 * fifteen seconds of another: MAESTRO's refusal was a plain status text,
 * and the sentence a folder's rack arrives with outranked it.
 */
class SpokenRefusalTest {

    @Test
    @DisplayName("a refusal replaces a sentence that lingers at the arrival sentence's importance; a plain status text does not, which is why")
    void aRefusalIsNotHiddenByALingeringSentence() {
        StatusDisplayer.Message lingering = StatusDisplayer.getDefault()
                .setStatusText("this folder is not trusted yet", SpokenRefusal.IMPORTANCE);
        try {
            StatusDisplayer.getDefault().setStatusText("a plain text");
            assertThat(StatusDisplayer.getDefault().getStatusText())
                    .as("the defect: a plain text is outranked while the sentence lingers")
                    .isEqualTo("this folder is not trusted yet");

            SpokenRefusal.say("MAESTRO: REFUSED");

            assertThat(StatusDisplayer.getDefault().getStatusText()).isEqualTo("MAESTRO: REFUSED");
        } finally {
            lingering.clear(0);
        }
    }

    @Test
    @DisplayName("the newest sentence is the one seen, from either of the two places that say one, with a more important message in front of both when they were said")
    void theNewerSentenceIsTheOneSeen() throws Exception {
        java.lang.reflect.Method lingers = RackService.class.getDeclaredMethod("statusThatLingers", String.class);
        lingers.setAccessible(true);
        StatusDisplayer.Message found = StatusDisplayer.getDefault().setStatusText("found 3 times", 700);
        SpokenRefusal.say("you chose Keep Safe");
        lingers.invoke(null, "this folder is trusted now");
        found.clear(0);
        seen("this folder is trusted now");

        found = StatusDisplayer.getDefault().setStatusText("found 4 times", 700);
        SpokenRefusal.say("you chose Keep Safe again");
        found.clear(0);
        seen("you chose Keep Safe again");
    }

    /** The platform takes a message away on a thread of its own. */
    private static void seen(String text) throws InterruptedException {
        long deadline = System.nanoTime() + java.util.concurrent.TimeUnit.SECONDS.toNanos(5);
        while (!text.equals(StatusDisplayer.getDefault().getStatusText()) && System.nanoTime() < deadline) {
            Thread.sleep(20);
        }
        assertThat(StatusDisplayer.getDefault().getStatusText()).isEqualTo(text);
    }

    @Test
    @DisplayName("it is said as plain characters, and it is bounded")
    void plainAndBounded() {
        SpokenRefusal.say("<html><b>X</b>");

        assertThat(StatusDisplayer.getDefault().getStatusText()).doesNotStartWith("<html>");
        assertThat(SpokenRefusal.LINGER_MS).isBetween(5_000, 30_000);
        assertThat(SpokenRefusal.IMPORTANCE).isBetween(1, 999);
    }
}
