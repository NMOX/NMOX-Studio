package org.nmox.studio.rack.ui.controls;

import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The platform opens a project on a thread of its own, and the project's
 * saved rack is restored there, while the options of a dynamic knob arrive on
 * the event thread. In either order the saved choice has to win. It was lost
 * when the options landed between the knob's look through the old ones and its
 * note of the wish (a macOS runner, 2026-12-29).
 */
class KnobWishRaceTest {

    @Test
    @Timeout(60)
    @DisplayName("a saved choice restored at the moment the options arrive is kept, whichever comes first")
    void theWishAndTheOptionsMeet() throws Exception {
        Knob knob = new Knob("WORKSPACE", new String[]{"root"}, 0);
        String[] none = {"root"};
        String[] arrived = {"root", "@mono/api", "@mono/web"};
        int rounds = 20_000;
        CyclicBarrier together = new CyclicBarrier(2);
        AtomicReference<Throwable> failed = new AtomicReference<>();
        Thread options = new Thread(() -> {
            try {
                for (int i = 0; i < rounds; i++) {
                    together.await(20, TimeUnit.SECONDS);
                    knob.setOptions(arrived);
                    together.await(20, TimeUnit.SECONDS);
                }
            } catch (Exception | LinkageError ex) {
                failed.set(ex);
            }
        }, "the options arrive");
        options.setDaemon(true);
        options.start();
        int lost = 0;
        for (int i = 0; i < rounds; i++) {
            knob.setSelectedIndex(0); // forgets the last round's wish
            knob.setOptions(none);
            together.await(20, TimeUnit.SECONDS);
            knob.selectOption("@mono/web");
            together.await(20, TimeUnit.SECONDS);
            if (!"@mono/web".equals(knob.getSelectedOption())) {
                lost++;
            }
        }
        options.join(20_000);
        assertThat(failed.get()).isNull();
        assertThat(lost).as("choices lost in " + rounds + " rounds").isZero();
    }
}
