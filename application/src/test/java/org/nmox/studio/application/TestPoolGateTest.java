package org.nmox.studio.application;

import java.util.concurrent.ForkJoinPool;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Every test JVM has the shared pool of the smallest machine we build on.
 *
 * <p>{@code CompletableFuture.supplyAsync} without an executor runs on that
 * pool, which has one thread less than the machine has cores. GitHub's Mac has
 * three cores. A test of 3.24.16 let two of its three tasks wait there and
 * waited for the third, which had no thread: it was green on eight cores and
 * on four, in twenty repeat builds, and red in the pull request, the first
 * place where a Mac runs the tests. With the root pom's {@code argLine} it is
 * red everywhere.
 *
 * <p>That no module replaces the {@code argLine} is held by
 * {@link TestPreferencesGateTest}. A test that needs more threads brings its
 * own executor.
 */
class TestPoolGateTest {

    @Test
    @DisplayName("the shared pool of this JVM has two threads, however many cores there are")
    void twoThreads() {
        assertThat(ForkJoinPool.commonPool().getParallelism()).isEqualTo(2);
    }
}
