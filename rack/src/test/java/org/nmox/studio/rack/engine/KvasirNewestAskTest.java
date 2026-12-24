package org.nmox.studio.rack.engine;

import java.io.IOException;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * A second press of Complete with KVASIR stops the first.
 *
 * <p>Complete has no window to close: it is a keystroke and a line in the
 * status bar, and its sends ride one worker thread. With a model of the
 * user's own allowed five minutes, a second press used to wait behind the
 * first for all of it. {@link KvasirNewestAsk} is the rule the action
 * follows: beginning an ask stops the one still out, and only the newest
 * may show its result. The action itself is a platform action over the
 * focused editor; this is its rule, driven through the real engine.
 */
class KvasirNewestAskTest {

    /** A send that waits until it is stopped, and counts both. */
    private static final class Waiting implements KvasirClient.Transport {

        final AtomicInteger posts = new AtomicInteger();
        final AtomicInteger stops = new AtomicInteger();
        final CountDownLatch entered = new CountDownLatch(1);
        final CountDownLatch stopped = new CountDownLatch(1);

        @Override
        public String post(String url, String jsonBody, char[] apiKey) throws IOException {
            posts.incrementAndGet();
            entered.countDown();
            try {
                if (!stopped.await(30, TimeUnit.SECONDS)) {
                    throw new IOException("the test never stopped this ask");
                }
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            throw new IOException("Stopped. The connection was closed.");
        }

        @Override
        public void stop() {
            stops.incrementAndGet();
            stopped.countDown();
        }
    }

    @BeforeEach
    @AfterEach
    void forget() {
        KvasirProvider.resetForTest();
    }

    private static KvasirClient over(KvasirClient.Transport transport) {
        return new KvasirClient(transport, () -> KvasirProvider.ANTHROPIC);
    }

    private static KvasirCompleteEngine.Proposal complete(KvasirClient client) {
        return new KvasirCompleteEngine(client, "test-key"::toCharArray, r -> true)
                .propose(new KvasirComplete.CompletionRequest("a.js", "text/javascript", "let x = ", "", false),
                        "let x = ", "");
    }

    @Test
    @DisplayName("A SECOND PRESS STOPS THE FIRST: the completion still out is told to stop, once, at the press; it comes back at once instead of holding the worker, and is no longer the one to show")
    void aSecondPressStopsTheFirst() throws Exception {
        KvasirNewestAsk newest = new KvasirNewestAsk();
        Waiting slow = new Waiting();
        KvasirClient first = newest.begin(over(slow));
        KvasirCompleteEngine.Proposal[] firstResult = new KvasirCompleteEngine.Proposal[1];
        Thread worker = new Thread(() -> firstResult[0] = complete(first), "the one completion worker");
        worker.start();
        assertThat(slow.entered.await(10, TimeUnit.SECONDS)).as("the first completion is out").isTrue();
        assertThat(newest.isNewest(first)).isTrue();
        assertThat(slow.stops.get()).isZero();

        AtomicInteger secondPosts = new AtomicInteger();
        KvasirClient second = newest.begin(over((url, body, key) -> {
            secondPosts.incrementAndGet();
            throw new IOException("the second one's own answer");
        }));

        assertThat(slow.stops.get()).as("the press itself stopped the first").isEqualTo(1);
        worker.join(10_000);
        assertThat(worker.isAlive()).as("the worker is free again: the first send came back").isFalse();
        assertThat(firstResult[0].status()).isEqualTo(KvasirCompleteEngine.Status.FAILED);
        assertThat(newest.isNewest(first)).as("a completion a later press replaced is not shown").isFalse();
        assertThat(newest.isNewest(second)).isTrue();

        complete(second);
        assertThat(secondPosts.get()).as("the second press asked its own question").isEqualTo(1);
        assertThat(slow.posts.get()).isEqualTo(1);
    }

    @Test
    @DisplayName("AN ASK THAT IS OVER IS NOT STOPPED LATER: after end(), the next press finds nothing of it to stop, and ending an ask that was replaced does not end its replacement")
    void anEndedAskIsLeftAlone() {
        KvasirNewestAsk newest = new KvasirNewestAsk();
        Waiting done = new Waiting();
        KvasirClient first = newest.begin(over(done));
        newest.end(first);
        assertThat(newest.isNewest(first)).isFalse();

        Waiting other = new Waiting();
        KvasirClient second = newest.begin(over(other));
        assertThat(done.stops.get()).as("the finished one was not stopped").isZero();

        newest.end(first); // the first's result arriving late: it must not end the second
        assertThat(newest.isNewest(second)).isTrue();
        KvasirClient third = newest.begin(over(new Waiting()));
        assertThat(other.stops.get()).as("the second was still out, and the third press stopped it").isEqualTo(1);
        assertThat(newest.isNewest(third)).isTrue();
    }
}
