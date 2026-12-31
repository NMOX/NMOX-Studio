package org.nmox.studio.rack.service;

import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Who builds, who waits, and the one who must not. */
class BuiltOnceTest {

    private final BuiltOnce once = new BuiltOnce();
    private final AtomicInteger built = new AtomicInteger();
    /** A thread for each: the shared pool of a machine with three cores has two, and two of these wait. */
    private final Executor eachItsOwn = task -> Thread.ofPlatform().daemon().start(task);

    @Test
    @DisplayName("one that comes while it is built waits until it is whole; one that holds the tree lock goes on")
    void whoWaits() throws Exception {
        CountDownLatch begun = new CountDownLatch(1);
        CountDownLatch go = new CountDownLatch(1);
        AtomicBoolean whole = new AtomicBoolean();
        CompletableFuture<Void> first = CompletableFuture.runAsync(() -> once.ensure(() -> {
            begun.countDown();
            await(go);
            whole.set(true);
            built.incrementAndGet();
        }), eachItsOwn);
        await(begun);
        CompletableFuture<Boolean> second = CompletableFuture.supplyAsync(() -> {
            once.ensure(built::incrementAndGet);
            return whole.get();
        }, eachItsOwn);
        CompletableFuture<Boolean> underTheTreeLock = CompletableFuture.supplyAsync(() -> {
            synchronized (BuiltOnce.TREE_LOCK) {
                once.ensure(built::incrementAndGet);
                return whole.get();
            }
        }, eachItsOwn);
        try {
            assertThat(underTheTreeLock).as("it did not wait").succeedsWithin(30, TimeUnit.SECONDS).isEqualTo(false);
        } finally {
            go.countDown();
        }
        assertThat(second).as("it waited").succeedsWithin(30, TimeUnit.SECONDS).isEqualTo(true);
        assertThat(first).succeedsWithin(30, TimeUnit.SECONDS);
        assertThat(built).hasValue(1);
    }

    @Test
    @DisplayName("what is built may ask for it, and one that failed is not begun again")
    void askedFromInside() {
        assertThatThrownBy(() -> once.ensure(() -> {
            built.incrementAndGet();
            once.ensure(built::incrementAndGet);
            throw new IllegalStateException("half of it");
        })).hasMessage("half of it");
        once.ensure(built::incrementAndGet);
        assertThat(built).hasValue(1);
    }

    private static void await(CountDownLatch latch) {
        try {
            assertThat(latch.await(60, TimeUnit.SECONDS)).isTrue();
        } catch (InterruptedException e) {
            throw new IllegalStateException(e);
        }
    }
}
