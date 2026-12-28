package org.nmox.studio.core.process;

import java.io.BufferedReader;
import java.io.File;
import java.io.InputStreamReader;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * {@link StartedInTest}'s laws where there is no {@code /bin/sh}: its
 * programs are Java's own, so this runs on Windows too, which has no polite
 * way to end one.
 */
class StartedInEverywhereTest {

    @TempDir
    Path dir;

    /** What is started: it says its number and waits; told to, it starts another like it first. */
    public static final class Program {

        public static void main(String[] args) throws Exception {
            if (args.length > 0) {
                Process child = program().redirectOutput(ProcessBuilder.Redirect.DISCARD).start();
                System.out.println(child.pid());
            }
            System.out.println(ProcessHandle.current().pid());
            Thread.sleep(60_000);
        }
    }

    private static ProcessBuilder program(String... args) {
        List<String> command = new java.util.ArrayList<>(List.of(
                new File(System.getProperty("java.home"), "bin/java").getPath(), "-cp",
                new File(java.net.URI.create(Program.class.getProtectionDomain().getCodeSource().getLocation().toString())).getPath(),
                Program.class.getName()));
        command.addAll(List.of(args));
        return new ProcessBuilder(command).redirectErrorStream(true);
    }

    @AfterEach
    void noFence() {
        StartedIn.fence(f -> null);
        StartedIn.running(f -> f.toPath().startsWith(dir)).forEach(Process::destroyForcibly);
    }

    @Test
    @DisplayName("a program is known by its folder while it runs, and ends with what it started")
    void knownAndEnded() throws Exception {
        File a = dir.resolve("a").toFile();
        Process parent = StartedIn.start(a, program("with a child"));
        BufferedReader says = new BufferedReader(new InputStreamReader(parent.getInputStream()));
        long child = Long.parseLong(says.readLine().strip());
        says.readLine();
        assertThat(StartedIn.running(a::equals)).containsExactly(parent);
        assertThat(StartedIn.running(dir.resolve("b").toFile()::equals)).isEmpty();
        assertThat(ProcessHandle.of(child).map(ProcessHandle::isAlive)).contains(true);

        assertThat(StartedIn.end(List.of(parent), Duration.ofSeconds(5))).isEmpty();
        assertThat(parent.isAlive()).isFalse();
        assertThat(ProcessHandle.of(child).map(ProcessHandle::isAlive).orElse(false)).isFalse();
        parent.onExit().get(10, TimeUnit.SECONDS);
        assertThat(StartedIn.running(a::equals)).isEmpty();
    }

    @Test
    @DisplayName("where trust was taken back nothing starts, and one forked at that moment does not run on")
    void theFence() throws Exception {
        File a = dir.toFile();
        StartedIn.fence(f -> f.equals(a) ? "taken back" : null);
        assertThat(StartedIn.refusal(a)).isEqualTo("taken back");
        assertThat(StartedIn.refusal(null)).isNull();
        assertThatThrownBy(() -> StartedIn.start(a, program())).isInstanceOf(StartedIn.TakenBack.class).hasMessage("taken back");
        assertThat(StartedIn.running(a::equals)).isEmpty();

        Process[] forked = new Process[1];
        StartedIn.fence(f -> {
            List<Process> there = StartedIn.running(a::equals);
            if (there.isEmpty()) {
                return null; // asked before the start
            }
            forked[0] = there.get(0);
            return "taken back";
        });
        assertThatThrownBy(() -> StartedIn.start(a, program())).isInstanceOf(StartedIn.TakenBack.class);
        assertThat(forked[0].waitFor(10, TimeUnit.SECONDS)).isTrue();
    }

    @Test
    @DisplayName("a bounded run is known by its folder while it runs, and can be ended by it")
    void aBoundedRunIsKnown() throws Exception {
        java.util.concurrent.CompletableFuture<Integer> run = java.util.concurrent.CompletableFuture.supplyAsync(() -> {
            try {
                return ProcessSupport.runBounded(program().command(), dir.toFile(), Duration.ofSeconds(50)).exitCode();
            } catch (java.io.IOException ex) {
                throw new java.io.UncheckedIOException(ex);
            }
        });
        org.junit.jupiter.api.Assertions.assertTimeoutPreemptively(Duration.ofSeconds(20), () -> {
            while (StartedIn.running(dir.toFile()::equals).isEmpty()) {
                Thread.onSpinWait();
            }
        });
        assertThat(StartedIn.end(StartedIn.running(dir.toFile()::equals), Duration.ofSeconds(5))).isEmpty();
        assertThat(run.get(20, TimeUnit.SECONDS)).isNotZero();
    }

    @Test
    @DisplayName("a bounded run on trust is refused in words, and one that needs none is not")
    void boundedRuns() throws Exception {
        String java = new File(System.getProperty("java.home"), "bin/java").getPath();
        StartedIn.fence(f -> f.equals(dir.toFile()) ? "taken back" : null);
        assertThatThrownBy(() -> ProcessSupport.runTrusted(List.of(java, "-version"), dir.toFile(), Duration.ofSeconds(30)))
                .isInstanceOf(StartedIn.TakenBack.class).hasMessage("taken back");
        assertThat(ProcessSupport.runBounded(List.of(java, "-version"), dir.toFile(), Duration.ofSeconds(30)).ok()).isTrue();
    }
}
