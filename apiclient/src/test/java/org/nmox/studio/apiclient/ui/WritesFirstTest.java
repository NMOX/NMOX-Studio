package org.nmox.studio.apiclient.ui;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import javax.swing.SwingUtilities;
import javax.swing.Timer;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.nmox.studio.core.util.SaveLane;

import static org.assertj.core.api.Assertions.assertThat;

/** What is still written before another project is bound, when an edit arrives while the bind waits behind the lane. */
@Timeout(60)
class WritesFirstTest {

    private final List<String> order = new CopyOnWriteArrayList<>();
    private final SaveLane lane = new SaveLane("a test's lane");
    private final Timer debounce = new Timer(3_600_000, e -> { });
    private final CountDownLatch bound = new CountDownLatch(1);
    private final WritesFirst first = new WritesFirst(lane, debounce, this::save, Runnable::run);

    private void save() {
        first.queued();
        lane.save(() -> order.add("write"));
    }

    /** The lane is held, the bind waits behind it, {@code meanwhile} happens, the lane goes on. */
    private void bindWhile(Runnable meanwhile) throws Exception {
        CountDownLatch goOn = new CountDownLatch(1);
        lane.save(() -> {
            try {
                goOn.await(20, TimeUnit.SECONDS);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        });
        SwingUtilities.invokeAndWait(() -> {
            first.then(() -> {
                order.add("bind");
                bound.countDown();
            });
            meanwhile.run();
        });
        goOn.countDown();
        assertThat(bound.await(20, TimeUnit.SECONDS)).isTrue();
        debounce.stop();
    }

    @Test
    @DisplayName("a write queued while the bind waited is in its file before the bind")
    void aWriteMeanwhile() throws Exception {
        bindWhile(() -> {
            first.queued();
            lane.save(() -> {
                try {
                    // a bind that did not look again comes during this write, and ends the wait
                    bound.await(500, TimeUnit.MILLISECONDS);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
                order.add("write");
            });
        });
        assertThat(order).containsExactly("write", "bind");
    }

    @Test
    @DisplayName("an edit typed while the bind waited is saved before the bind")
    void anEditMeanwhile() throws Exception {
        bindWhile(debounce::start);
        assertThat(order).containsExactly("write", "bind");
    }
}
