package org.nmox.studio.application;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;
import java.util.stream.Stream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.nmox.studio.core.process.ProcessSupport;
import org.nmox.studio.testsupport.StandIn;
import org.openide.util.BaseUtilities;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * {@code git commit} with {@code core.editor "nmox -w"}, by a real git and
 * the real command, on every system (3.24.15, ledger 163).
 *
 * <p>Origin: on Windows such a commit was given up a second after its
 * message had opened. {@code nmox.cmd} asked {@code tasklist | find} whether
 * the IDE is still there, git starts an editor with its own programs first
 * on PATH, and the {@code find} there is another program. Every test of the
 * command had started it from a console, where {@code find} is Windows' own.
 * And in the folder the installer proposes, whose name has a space, no
 * commit in a folder with a space came as far as that.
 *
 * <p>The IDE is this test: it answers the request with its own process
 * number, which is that of a program that is there.
 */
class CommitWaitsInNmoxTest {

    @TempDir
    Path tmp;

    private Path requests;
    private Path repository;
    private Path command;
    private Process commit;

    @BeforeEach
    void theCommandAsItIsInstalled() throws Exception {
        requests = Files.createDirectories(tmp.resolve("temp"));
        boolean windows = BaseUtilities.isWindows();
        command = Files.createDirectories(tmp.resolve(windows ? "NMOX Studio/cli" : "NMOX Studio/bin"));
        for (String file : windows ? List.of("windows/nmox", "windows/nmox.cmd") : List.of("linux/nmox")) {
            Path copy = command.resolve(Path.of(file).getFileName());
            Files.copy(Path.of("..", "packaging").resolve(file), copy);
            assertThat(copy.toFile().setExecutable(true)).isTrue();
        }
        StandIn.at(tmp.resolve(windows ? "NMOX Studio/bin/nmoxstudio64" : "NMOX Studio/bin/nmoxstudio")).writes(tmp.resolve("started"), "yes").make();
        repository = Files.createDirectories(tmp.resolve("my shop"));
        git("init", "--quiet");
        Files.writeString(repository.resolve("app.js"), "1\n");
        git("add", "app.js");
    }

    @AfterEach
    void nothingStays() throws Exception {
        if (commit != null && commit.isAlive()) {
            answer("done"); // the command ends by itself, and git with it
            if (!commit.waitFor(20, TimeUnit.SECONDS)) {
                ProcessSupport.killTreeAndWait(commit, java.time.Duration.ofSeconds(10));
            }
        }
    }

    @Test
    @DisplayName("the commit waits as long as the IDE is there, and takes the message when its tab is closed")
    void theCommitWaits() throws Exception {
        commit = start("commit");
        until("the IDE is asked", () -> request() != null);
        Path message = repository.resolve(".git/COMMIT_EDITMSG");
        assertThat(Files.readAllLines(request().resolve("request"))).startsWith("nmox-request 1", "wait", "open")
                .anySatisfy(line -> assertThat(Path.of(line)).hasFileName("COMMIT_EDITMSG"));

        Instant accepted = Instant.now();
        answer("accepted");
        looksTwice(accepted);
        assertThat(commit.isAlive()).as("it still waits; it said: " + said()).isTrue();

        Files.writeString(message, "the message that was typed\n");
        answer("done");
        assertThat(commit.waitFor(30, TimeUnit.SECONDS)).as("the commit ends once the tab is closed").isTrue();
        assertThat(commit.exitValue()).as(said()).isZero();
        assertThat(git("log", "--format=%s")).isEqualTo("the message that was typed");
        assertThat(requests).as("the request folder is taken away").isEmptyDirectory();
    }

    @Test
    @DisplayName("a program in the repository that is named like one of the system's is not started for it")
    void nothingOfTheRepositoryRuns() throws Exception {
        Path ran = tmp.resolve("ran");
        for (String name : List.of("tasklist", "find", "ping", "chcp", "sleep", "kill", "cat")) {
            Files.writeString(repository.resolve(name + ".cmd"), "@echo " + name + ">>\"" + ran + "\"\r\n");
        }
        commit = start("commit");
        until("the IDE is asked", () -> request() != null);
        Instant accepted = Instant.now();
        answer("accepted");
        looksTwice(accepted);
        assertThat(ran).as("programs of the repository that ran").doesNotExist();
    }

    /** The command has a pause between two looks at the IDE; two pauses begun since then have one whole look between them. */
    private void looksTwice(Instant since) throws Exception {
        Set<Long> pauses = new HashSet<>();
        String pause = BaseUtilities.isWindows() ? "ping.exe" : "sleep";
        until("the command looks twice whether the IDE is there", () -> {
            try (Stream<ProcessHandle> all = ProcessHandle.allProcesses()) {
                all.filter(p -> p.info().command().filter(c -> Path.of(c).getFileName().toString().equalsIgnoreCase(pause)).isPresent())
                        .filter(p -> p.info().startInstant().filter(since::isBefore).isPresent())
                        .forEach(p -> pauses.add(p.pid()));
            }
            return pauses.size() > 1 || !commit.isAlive();
        });
    }

    private void until(String what, BooleanSupplier there) throws Exception {
        long until = System.nanoTime() + TimeUnit.SECONDS.toNanos(60);
        while (!there.getAsBoolean()) {
            assertThat(System.nanoTime()).as("not within a minute: " + what + "; the commit said: " + said()).isLessThan(until);
            commit.waitFor(20, TimeUnit.MILLISECONDS);
        }
    }

    /** The folder the command asks with, once the whole request is in it. */
    private Path request() {
        try (Stream<Path> asked = Files.list(requests)) {
            return asked.filter(d -> d.getFileName().toString().startsWith("nmox-request")).filter(d -> {
                try {
                    return Files.readString(d.resolve("request")).contains("COMMIT_EDITMSG");
                } catch (IOException notYet) {
                    return false;
                }
            }).findFirst().orElse(null);
        } catch (IOException gone) {
            return null;
        }
    }

    private void answer(String word) throws IOException {
        Path asked = request();
        if (asked != null) {
            Path part = Files.writeString(asked.resolve(word + ".part"), ProcessHandle.current().pid() + "\n");
            Files.move(part, asked.resolve(word));
        }
    }

    private String said() {
        try {
            return Files.readString(tmp.resolve("said"), StandardCharsets.ISO_8859_1);
        } catch (IOException nothing) {
            return "nothing";
        }
    }

    private String git(String... arguments) throws Exception {
        Process git = start(arguments);
        assertThat(git.waitFor(60, TimeUnit.SECONDS)).isTrue();
        assertThat(git.exitValue()).as(String.join(" ", arguments) + ": " + said()).isZero();
        return said().strip();
    }

    /** As a person types it in Git's own shell. */
    private Process start(String... arguments) throws IOException {
        Path line = Files.writeString(tmp.resolve("line.sh"), "exec git \"$@\"\n"); // a file: Java hands Windows no quotes in an argument
        ProcessBuilder pb = new ProcessBuilder(GitShell.named("sh"), line.toString());
        pb.command().addAll(List.of("-c", "core.editor=nmox -w", "-c", "user.name=A Person", "-c", "user.email=person@example.invalid",
                "-c", "commit.gpgsign=false", "-c", "core.hooksPath=none"));
        pb.command().addAll(List.of(arguments));
        GitShell.clean(pb.environment());
        ProcessSupport.setVariable(pb.environment(), "PATH", command + java.io.File.pathSeparator + pb.environment().get("PATH"));
        for (String temp : List.of("TMPDIR", "TEMP", "TMP")) {
            pb.environment().put(temp, requests.toString());
        }
        pb.environment().put("HOME", tmp.toString());
        pb.environment().put("GIT_CONFIG_NOSYSTEM", "1");
        return pb.directory(repository.toFile()).redirectErrorStream(true).redirectOutput(tmp.resolve("said").toFile()).start();
    }
}
