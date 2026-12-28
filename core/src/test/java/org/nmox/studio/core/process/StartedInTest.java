package org.nmox.studio.core.process;

import java.io.BufferedReader;
import java.io.File;
import java.io.InputStreamReader;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.DisabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.api.io.TempDir;

import static org.assertj.core.api.Assertions.assertThat;

/** The programs running for a folder, and their end (3.24.0). */
@DisabledOnOs(value = OS.WINDOWS,
        disabledReason = "COVERED_BY(StartedInEverywhereTest): the programs here are /bin/sh scripts")
class StartedInTest {

    @TempDir
    Path dir;

    private static Process sh(String script) throws Exception {
        return new ProcessBuilder("/bin/sh", "-c", script).redirectErrorStream(true).start();
    }

    @Test
    @DisplayName("a program is known by the folder it was started for until it is over, and one for no folder is not kept")
    void knownUntilItIsOver() throws Exception {
        File a = dir.resolve("a").toFile();
        Process in = StartedIn.keep(a, sh("sleep 30"));
        Process nowhere = StartedIn.keep(null, sh("sleep 30"));
        try {
            assertThat(StartedIn.running(a::equals)).containsExactly(in);
            assertThat(StartedIn.running(f -> f.equals(dir.toFile()))).isEmpty();
            assertThat(StartedIn.running(f -> true)).contains(in).doesNotContain(nowhere);
        } finally {
            nowhere.destroyForcibly();
        }
        assertThat(StartedIn.end(List.of(in), Duration.ofSeconds(5))).isEmpty();
        assertThat(in.isAlive()).isFalse();
        assertThat(StartedIn.running(a::equals)).isEmpty();
    }

    @Test
    @DisplayName("what a program started ends with it, and one that will not end when asked is made to")
    void theWholeTreeEnds() throws Exception {
        Process stubborn = StartedIn.keep(dir.toFile(), sh("trap '' TERM; sleep 40 & echo $!; while :; do sleep 0.1; done"));
        long child;
        BufferedReader out = new BufferedReader(new InputStreamReader(stubborn.getInputStream()));
        child = Long.parseLong(out.readLine().trim());
        assertThat(ProcessHandle.of(child)).isPresent();
        long before = System.nanoTime();
        assertThat(StartedIn.end(List.of(stubborn), Duration.ofMillis(300))).isEmpty();
        assertThat(System.nanoTime() - before).as("the time it was given, and little more")
                .isBetween(TimeUnit.MILLISECONDS.toNanos(300), TimeUnit.SECONDS.toNanos(5));
        assertThat(ProcessHandle.of(child).map(ProcessHandle::isAlive).orElse(false)).isFalse();
    }

    @Test
    @DisplayName("a program that ends when asked is given the time to")
    void aCleanEnd() throws Exception {
        Path left = dir.resolve("left");
        Process clean = StartedIn.keep(dir.toFile(),
                sh("trap 'echo bye > \"" + left + "\"; exit 0' TERM; echo up; while :; do sleep 0.05; done"));
        new BufferedReader(new InputStreamReader(clean.getInputStream())).readLine();
        assertThat(StartedIn.end(List.of(clean), Duration.ofSeconds(5))).isEmpty();
        assertThat(left).hasContent("bye");
        assertThat(clean.exitValue()).isZero();
    }

    @Test
    @DisplayName("what a program starts again while it is being ended does not outlive it")
    void whatIsStartedAgain() throws Exception {
        Path child = dir.resolve("child");
        Process keeper = StartedIn.keep(dir.toFile(), sh("trap : TERM; while :; do sh -c 'echo $$ > \"" + child
                + "\"; exec sleep 60' & wait $!; wait $!; done"));
        long until = System.nanoTime() + 10_000_000_000L;
        while ((!java.nio.file.Files.exists(child) || java.nio.file.Files.size(child) == 0) && System.nanoTime() < until) {
            Thread.sleep(20);
        }
        String first = java.nio.file.Files.readString(child).strip();
        assertThat(StartedIn.end(List.of(keeper), Duration.ofMillis(800))).isEmpty();
        String now = java.nio.file.Files.readString(child).strip();
        assertThat(now).as("it did start another").isNotEqualTo(first);
        assertThat(ProcessHandle.of(Long.parseLong(now)).map(ProcessHandle::isAlive).orElse(false)).isFalse();
    }

    @Test
    @DisplayName("a bounded run is known while it runs, and one that runs on trust is refused where trust was taken back")
    void boundedRuns() throws Exception {
        java.util.concurrent.CompletableFuture<Integer> run = java.util.concurrent.CompletableFuture.supplyAsync(() -> {
            try {
                return ProcessSupport.runBounded(List.of("/bin/sh", "-c", "sleep 30"), dir.toFile(), Duration.ofSeconds(60)).exitCode();
            } catch (java.io.IOException ex) {
                throw new java.io.UncheckedIOException(ex);
            }
        });
        long until = System.nanoTime() + 10_000_000_000L;
        while (StartedIn.running(dir.toFile()::equals).isEmpty() && System.nanoTime() < until) {
            Thread.sleep(20);
        }
        assertThat(StartedIn.end(StartedIn.running(dir.toFile()::equals), Duration.ofSeconds(5))).isEmpty();
        assertThat(run.get(10, TimeUnit.SECONDS)).isNotZero();

        StartedIn.fence(f -> f.equals(dir.toFile()) ? "taken back" : null);
        try {
            assertThat(org.assertj.core.api.Assertions.catchThrowable(
                    () -> ProcessSupport.runTrusted(List.of("/bin/sh", "-c", ":"), dir.toFile(), Duration.ofSeconds(5))))
                    .isInstanceOf(StartedIn.TakenBack.class).hasMessage("taken back");
            assertThat(ProcessSupport.runBounded(List.of("/bin/sh", "-c", ":"), dir.toFile(), Duration.ofSeconds(5)).ok())
                    .as("one that needs no trust").isTrue();
        } finally {
            StartedIn.fence(f -> null);
        }
    }
}
