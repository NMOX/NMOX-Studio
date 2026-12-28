package org.nmox.studio.core.util;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.nmox.studio.core.process.ProcessSupport;

/**
 * What {@link GitFacts#own} is for, measured with the git on this machine
 * (3.17.0): a repository whose index records a clone beneath it, which is
 * what {@code git add -A} in a home folder kept in git leaves behind, and
 * the clone's configuration naming a program as {@code core.fsmonitor}.
 * A status asked ANYWHERE in the outer repository starts a status inside
 * the clone, under the clone's configuration.
 */
class GitOwnCommandMeasuredTest {

    @TempDir
    Path tmp;

    private Path outer;
    private Path clone;
    private Path ran;

    @BeforeEach
    void aCloneRecordedInTheRepositoryAboveIt() throws Exception {
        outer = Files.createDirectories(tmp.resolve("outer"));
        clone = Files.createDirectories(outer.resolve("code/clone"));
        ran = tmp.resolve("RAN");
        git(outer, "init", "-q", ".");
        git(clone, "init", "-q", ".");
        git(clone, "-c", "user.email=a@b", "-c", "user.name=a", "commit", "-q", "--allow-empty", "-m", "one");
        Path program = clone.resolve("program.sh");
        Files.writeString(program, "#!/bin/sh\necho ran >> '" + slashed(ran) + "'\n");
        assertThat(program.toFile().setExecutable(true)).isTrue();
        git(clone, "config", "core.fsmonitor", slashed(program));
        git(outer, "-c", "core.fsmonitor=false", "add", "-A");
        Files.deleteIfExists(ran);
        Files.createDirectories(outer.resolve("notes"));
    }

    @Test
    @DisplayName("a plain status in the outer repository runs the clone's program; the IDE's own status does not, and says the same")
    void theClonesProgramIsNotRun() throws Exception {
        File notes = outer.resolve("notes").toFile();

        String plain = run(notes, List.of("git", "--no-optional-locks", "status", "--short"));
        assertThat(ran).as("the fixture is live: this is what the flag is for").exists();
        Files.delete(ran);

        String own = run(notes, GitFacts.own("status", "--short"));
        assertThat(ran).as("git handed core.fsmonitor=false on to the status it started in the clone").doesNotExist();
        assertThat(own).as("the same lines: nothing the person is told has changed").isEqualTo(plain);

        run(notes, GitFacts.own("add", "-A", "--dry-run"));
        run(notes, GitFacts.own("diff", "--stat"));
        assertThat(ran).as("COMMIT's staging step and a diff").doesNotExist();
    }

    @Test
    @DisplayName("--ignore-submodules was measured and left out: all hides a clone that moved, dirty one with uncommitted work")
    void whyNotIgnoreSubmodules() throws Exception {
        File notes = outer.resolve("notes").toFile();

        Files.writeString(clone.resolve("untracked.txt"), "work\n");
        String told = run(notes, GitFacts.own("status", "--short"));
        String dirty = run(notes, GitFacts.own("status", "--short", "--ignore-submodules=dirty"));
        assertThat(told).contains("code/clone");
        assertThat(dirty).as("uncommitted work in the clone is no longer told").isNotEqualTo(told);

        git(clone, "-c", "core.fsmonitor=false", "-c", "user.email=a@b", "-c", "user.name=a",
                "commit", "-q", "--allow-empty", "-m", "two");
        String moved = run(notes, GitFacts.own("status", "--short"));
        String all = run(notes, GitFacts.own("status", "--short", "--ignore-submodules=all"));
        assertThat(moved).as("the clone is at another commit than the one recorded").contains("AM");
        assertThat(all).as("and with =all nothing says so").doesNotContain("AM");
    }

    /** With {@code /}: the {@code sh} git runs it with on Windows reads a backslash as an escape. */
    private static String slashed(Path path) {
        return path.toString().replace(File.separatorChar, '/');
    }

    private static void git(Path dir, String... args) throws Exception {
        List<String> argv = new ArrayList<>(List.of("git"));
        argv.addAll(List.of(args));
        ProcessSupport.BoundedResult r = ProcessSupport.runBounded(argv, dir.toFile(), Duration.ofSeconds(30), GitOwnCommandMeasuredTest::scrub);
        assertThat(r.exitCode()).as(String.join(" ", argv) + ": " + r.stderr()).isZero();
    }

    private static String run(File dir, List<String> argv) throws Exception {
        ProcessSupport.BoundedResult r = ProcessSupport.runBounded(argv, dir, Duration.ofSeconds(30), GitOwnCommandMeasuredTest::scrub);
        assertThat(r.exitCode()).as(String.join(" ", argv) + ": " + r.stderr()).isZero();
        return r.stdout();
    }

    /** No git variable of the build's reaches the fixture. */
    private static void scrub(java.util.Map<String, String> environment) {
        environment.keySet().removeIf(name -> name.startsWith("GIT_"));
    }
}
