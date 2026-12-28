package org.nmox.studio.rack.devices;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Predicate;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * A status probe waits for Workspace Trust (3.14.0).
 *
 * <p>Measured in the assembled 3.13.4 app, on folders nobody had trusted
 * whose own saved rack mounted the devices: {@code mix hex.info phoenix}
 * evaluated the folder's {@code mix.exs} (it wrote the marker file it was
 * told to), {@code npm view vite version} asked the address the folder's
 * {@code .npmrc} named, with this machine's user name spliced into it, and
 * {@code git status} ran the program the folder's {@code .git/config}
 * named as {@code core.fsmonitor}. The argv was fixed in every case; the
 * folder the tool was started in was not.
 *
 * <p>The tool here is a stand-in that leaves a marker when it is started,
 * so "nothing was spawned" is read off the disk and not off an exit code.
 */
class CommandProbeTrustTest {

    @TempDir
    Path tmp;

    private Predicate<File> trustedBefore;
    private Predicate<File> gitTrustedBefore;

    @BeforeEach
    void keep() {
        trustedBefore = CommandProbe.trusted;
        gitTrustedBefore = CommandProbe.gitTrusted;
    }

    @AfterEach
    void restore() {
        CommandProbe.trusted = trustedBefore;
        CommandProbe.gitTrusted = gitTrustedBefore;
    }

    /** A tool that writes {@code ran} beside itself when started, then answers a version. */
    private Path standIn(String name) throws Exception {
        Path bin = Files.createDirectories(tmp.resolve("bin-" + name));
        if (org.openide.util.BaseUtilities.isWindows()) {
            // the shape npm has there; git's own is git.exe, and this one is never to be started
            Path tool = bin.resolve(name + (name.equals("git") ? ".exe" : ".cmd"));
            return Files.writeString(tool, "@echo started> \"%~dp0ran\"\r\n@echo 7.1.0\r\n");
        }
        Path tool = bin.resolve(name);
        Files.writeString(tool, "#!/bin/sh\necho started > \"" + bin.resolve("ran") + "\"\necho 7.1.0\n");
        assertThat(tool.toFile().setExecutable(true)).isTrue();
        return tool;
    }

    private static boolean ran(Path tool) {
        return Files.exists(tool.resolveSibling("ran"));
    }

    /** Runs the probe to its exit and answers the code it reported. */
    private static int probe(File dir, Path tool, StringBuilder out) throws Exception {
        return probe(dir, List.of(tool.toString(), "view", "vite", "version"), out);
    }

    private static int probe(File dir, List<String> command, StringBuilder out) throws Exception {
        AtomicInteger exit = new AtomicInteger(Integer.MIN_VALUE);
        AtomicInteger exits = new AtomicInteger();
        CountDownLatch done = new CountDownLatch(1);
        CommandProbe.run(dir, command, out::append, code -> {
            exit.set(code);
            exits.incrementAndGet();
            done.countDown();
        });
        assertThat(done.await(20, TimeUnit.SECONDS)).as("the probe reports, whether or not it ran").isTrue();
        assertThat(exits.get()).as("onExit fires exactly once").isEqualTo(1);
        return exit.get();
    }

    @Test
    @DisplayName("a folder nobody trusted: the tool is not started, and the probe says why")
    void anUntrustedFolderSpawnsNothing() throws Exception {
        Path clone = Files.createDirectory(tmp.resolve("clone"));
        Path npm = standIn("npm");
        CommandProbe.trusted = dir -> false;
        StringBuilder out = new StringBuilder();

        int code = probe(clone.toFile(), npm, out);

        assertThat(ran(npm)).as("npm was started in a folder nobody trusted").isFalse();
        assertThat(code).isEqualTo(CommandProbe.NOT_TRUSTED);
        assertThat(out).as("nothing ran, so nothing was said").isEmpty();
    }

    @Test
    @DisplayName("a trusted folder: the probe runs and its answer is delivered")
    void aTrustedFolderIsProbed() throws Exception {
        Path mine = Files.createDirectory(tmp.resolve("mine"));
        Path npm = standIn("npm");
        CommandProbe.trusted = dir -> dir.equals(mine.toFile());
        StringBuilder out = new StringBuilder();

        int code = probe(mine.toFile(), npm, out);

        assertThat(ran(npm)).isTrue();
        assertThat(code).isZero();
        assertThat(out.toString()).isEqualTo("7.1.0");
    }

    @Test
    @DisplayName("git is asked git's own question, not the folder's: a trusted sub-folder of an untrusted repository waits")
    void gitIsAskedItsOwnQuestion() throws Exception {
        Path sub = Files.createDirectory(tmp.resolve("sub"));
        Path git = standIn("git");
        CommandProbe.trusted = dir -> true;      // the folder itself: trusted
        CommandProbe.gitTrusted = dir -> false;  // its repository's root: not

        int code = probe(sub.toFile(), git, new StringBuilder());

        assertThat(ran(git)).as("git was started under a configuration nobody trusted").isFalse();
        assertThat(code).isEqualTo(CommandProbe.NOT_TRUSTED);
    }

    @Test
    @DisplayName("and the other way: where git may run, a git probe does, whatever the folder's own answer")
    void gitRunsWhereGitMayRun() throws Exception {
        Path home = Files.createDirectory(tmp.resolve("home"));
        CommandProbe.trusted = dir -> false;    // never granted: a person's own home repository
        CommandProbe.gitTrusted = dir -> true;
        StringBuilder out = new StringBuilder();

        int code = probe(home.toFile(), List.of("git", "--version"), out); // this machine's own

        assertThat(out).startsWith("git version");
        assertThat(code).isZero();
    }

    @Test
    @DisplayName("a tool that is not git is never let through by git's answer")
    void anotherToolIsNotGit() throws Exception {
        Path clone = Files.createDirectory(tmp.resolve("clone"));
        Path mix = standIn("mix");
        CommandProbe.trusted = dir -> false;
        CommandProbe.gitTrusted = dir -> true;

        int code = probe(clone.toFile(), mix, new StringBuilder());

        assertThat(ran(mix)).as("mix evaluates the folder's mix.exs before it answers anything").isFalse();
        assertThat(code).isEqualTo(CommandProbe.NOT_TRUSTED);
    }

    @Test
    @DisplayName("git is known by its tool's name, in whatever folder it was found")
    void gitByName() {
        assertThat(CommandProbe.isGit(List.of("git", "status"))).isTrue();
        assertThat(CommandProbe.isGit(List.of("/opt/homebrew/bin/git", "status"))).isTrue();
        assertThat(CommandProbe.isGit(List.of("GIT.EXE", "status"))).isTrue();
        assertThat(CommandProbe.isGit(List.of("/usr/bin/gitk"))).isFalse();
        assertThat(CommandProbe.isGit(List.of("npm", "view", "git", "version"))).as("git as an argument").isFalse();
        assertThat(CommandProbe.isGit(List.of())).isFalse();
    }

    @Test
    @DisplayName("no folder at all is not a trusted folder")
    void noFolderIsNotTrusted() throws Exception {
        Path npm = standIn("npm");
        CommandProbe.trusted = dir -> true;

        int code = probe(null, npm, new StringBuilder());

        assertThat(ran(npm)).as("a probe with no folder would run wherever the IDE was started").isFalse();
        assertThat(code).isEqualTo(CommandProbe.NOT_TRUSTED);
    }

    @Test
    @DisplayName("the faceplate says which it is: an answer on its way, or one that waits for trust")
    void theReadOutSaysWhich() {
        File clone = tmp.resolve("clone").toFile();
        CommandProbe.trusted = dir -> false;
        assertThat(CommandProbe.pending(clone)).isEqualTo("needs trust");
        CommandProbe.trusted = dir -> true;
        assertThat(CommandProbe.pending(clone)).isEqualTo("checking\u2026");
        assertThat(CommandProbe.pending(null)).as("no folder: nothing is on its way").isEqualTo("needs trust");
    }

    @Test
    @DisplayName("the default question is Workspace Trust's own: a fresh folder is not trusted, so nothing starts")
    void theDefaultIsWorkspaceTrust() throws Exception {
        org.nmox.studio.rack.service.WorkspaceTrust.clearForTest(); // nobody trusted anything
        Path clone = Files.createDirectory(tmp.resolve("clone"));
        Path npm = standIn("npm");
        Path git = standIn("git");
        // no seam: whatever CommandProbe asks by default is asked here

        assertThat(probe(clone.toFile(), npm, new StringBuilder())).isEqualTo(CommandProbe.NOT_TRUSTED);
        assertThat(probe(clone.toFile(), git, new StringBuilder())).isEqualTo(CommandProbe.NOT_TRUSTED);
        assertThat(ran(npm)).isFalse();
        assertThat(ran(git)).isFalse();
    }
}
