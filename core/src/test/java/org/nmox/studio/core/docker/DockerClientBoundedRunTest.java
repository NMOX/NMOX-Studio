package org.nmox.studio.core.docker;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The timeout guarantee on {@link DockerClient#run}, proven against a
 * deliberately silent long-running command (the shape of a docker CLI
 * stuck on a wedged daemon: no output, pipe open, never exits within
 * the budget). The old implementation read stdout to EOF BEFORE
 * starting the timeout clock, so this exact shape pinned a pool thread
 * for the child's whole lifetime — with only four fixed pool threads,
 * four wedged calls froze every docker feature until IDE restart.
 */
class DockerClientBoundedRunTest {

    /** Another Java, running one of the two programs below: the same on every system, and no shell. */
    private static java.util.List<String> child(Class<?> main, String... args) throws Exception {
        java.util.List<String> command = new java.util.ArrayList<>(java.util.List.of(
                ProcessHandle.current().info().command().orElseThrow(), "-cp",
                new java.io.File(main.getProtectionDomain().getCodeSource().getLocation().toURI()).getPath(), main.getName()));
        command.addAll(java.util.List.of(args));
        return command;
    }

    /** Says nothing for a minute. */
    public static final class Waits {
        public static void main(String[] args) throws Exception {
            new java.util.concurrent.CountDownLatch(1).await(1, java.util.concurrent.TimeUnit.MINUTES);
        }
    }

    /** Says its argument and ends. */
    public static final class Says {
        public static void main(String[] args) {
            System.out.println(args[0]);
        }
    }

    @Test
    @DisplayName("A silent, never-finishing CLI is killed at the timeout, not at EOF")
    void silentHangIsBoundedByTheTimeout() throws Exception {
        java.util.List<String> silent = child(Waits.class);
        DockerClient client = new DockerClient(silent.get(0));

        long start = System.nanoTime();
        DockerClient.Result r = client.run(1, silent.subList(1, silent.size()).toArray(String[]::new)); // a minute, budget 1s
        long elapsedMs = (System.nanoTime() - start) / 1_000_000;

        assertThat(elapsedMs)
                .as("run() returns at the timeout — the old code blocked on "
                        + "stdout EOF for the full minute of the child's life")
                .isLessThan(20_000);
        assertThat(r.ok()).isFalse();
        assertThat(r.exit()).isEqualTo(-1);
        assertThat(r.stderr()).contains("timed out after 1s");
    }

    @Test
    @DisplayName("A normal fast command keeps the success contract: exit 0 and full stdout")
    void fastCommandContractUnchanged() throws Exception {
        java.util.List<String> says = child(Says.class, "hello world");
        DockerClient client = new DockerClient(says.get(0));

        DockerClient.Result r = client.run(30, says.subList(1, says.size()).toArray(String[]::new));

        assertThat(r.ok()).isTrue();
        assertThat(r.exit()).isZero();
        assertThat(r.stdout().trim()).isEqualTo("hello world");
        assertThat(r.stderr()).isEmpty();
    }

    @Test
    @DisplayName("A missing binary keeps the not-found contract")
    void missingBinaryContractUnchanged() {
        DockerClient client = new DockerClient("nmox-definitely-not-a-real-binary-xyz");

        DockerClient.Result r = client.run(5, "anything");

        assertThat(r.ok()).isFalse();
        assertThat(r.exit()).isEqualTo(-1);
        assertThat(r.stderr()).contains("not found");
    }

    @Test
    @DisplayName("the polled verbs start in the home folder, never the project's: another tool run through the client says where it is")
    void thePollStartsInTheHomeFolder() throws Exception {
        boolean windows = org.openide.util.BaseUtilities.isWindows();
        DockerClient client = new DockerClient(windows ? "cmd" : "pwd");

        DockerClient.Result where = windows ? client.run(10, "/c", "cd") : client.run(10);

        assertThat(where.ok()).as(where.stderr()).isTrue();
        assertThat(java.nio.file.Path.of(where.stdout().trim()).toRealPath())
                .isEqualTo(org.nmox.studio.core.process.ProcessSupport.neutralDir().toPath().toRealPath())
                .isNotEqualTo(java.nio.file.Path.of("").toRealPath());
    }
}
