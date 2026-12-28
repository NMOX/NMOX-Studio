package org.nmox.studio.rack.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import org.nmox.studio.core.process.ProcessSupport;

/** Real git for the tests of git's rule: the git on this machine, with none of the build's own git variables. */
public final class GitFixtures {

    private GitFixtures() {
    }

    /** Runs git in {@code dir} and expects it to succeed. */
    public static String git(Path dir, String... args) throws Exception {
        List<String> argv = new ArrayList<>(List.of("git"));
        argv.addAll(List.of(args));
        ProcessSupport.BoundedResult r = ProcessSupport.runBounded(argv, dir.toFile(), Duration.ofSeconds(30),
                environment -> {
                    environment.keySet().removeIf(name -> name.startsWith("GIT_"));
                    // the fixture is made the same on every machine: not with this one's signing key or default branch
                    environment.put("GIT_CONFIG_NOSYSTEM", "1");
                    environment.put("GIT_CONFIG_GLOBAL", ProcessSupport.nullDevice().getPath());
                });
        assertThat(r.exitCode()).as(String.join(" ", argv) + " in " + dir + ": " + r.stderr()).isZero();
        return r.stdout();
    }

    /** {@code git init} and one empty commit, so there is a HEAD to name. */
    public static Path repository(Path dir) throws Exception {
        Files.createDirectories(dir);
        git(dir, "init", "-q", ".");
        git(dir, "-c", "user.email=a@b", "-c", "user.name=a", "commit", "-q", "--allow-empty", "-m", "one");
        return dir;
    }

    /**
     * {@code path} for git's configuration, its {@code .git} files and the
     * {@code sh} it starts programs with. On Windows all of them take
     * {@code C:/a/b} and read a backslash as an escape.
     */
    public static String slashed(Path path) {
        return path.toString().replace(File.separatorChar, '/');
    }

    /**
     * A program that leaves {@code marker} behind when git runs it, written
     * into {@code where}. The answer is its path as git's configuration
     * takes it; git for Windows runs it too, with a {@code sh} of its own.
     */
    public static String program(Path where, Path marker) throws Exception {
        Path program = where.resolve("program.sh");
        Files.writeString(program, "#!/bin/sh\necho ran >> '" + slashed(marker) + "'\n");
        assertThat(program.toFile().setExecutable(true)).isTrue();
        return slashed(program);
    }

    /** A link at {@code link} that leads to {@code target}; where this machine makes none, the test is left out and says so. */
    public static Path link(Path link, Path target) {
        try {
            return Files.createSymbolicLink(link, target);
        } catch (UnsupportedOperationException | java.io.IOException noLinks) {
            return org.junit.jupiter.api.Assumptions.abort("no symbolic links here: " + noLinks);
        }
    }

    /**
     * Ends what a test left running in {@code dir}: a probe a device made
     * for its read-out may still be there when the test is over, and
     * Windows does not delete a folder a program is running in.
     */
    public static void over(Path dir) throws java.io.IOException {
        Path real = dir.toRealPath();
        org.nmox.studio.core.process.StartedIn.end(org.nmox.studio.core.process.StartedIn.running(
                folder -> folder.toPath().startsWith(dir) || folder.toPath().startsWith(real)), Duration.ofSeconds(10));
    }

    /** The folder's real path: what git prints, and on macOS not what a temporary folder is called. */
    public static File real(Path dir) throws Exception {
        return dir.toRealPath().toFile();
    }

    /** Whether {@code marker} appears within {@code millis}. */
    public static boolean appears(Path marker, long millis) throws Exception {
        long until = System.currentTimeMillis() + millis;
        while (System.currentTimeMillis() < until) {
            if (Files.exists(marker)) {
                return true;
            }
            Thread.sleep(50);
        }
        return Files.exists(marker);
    }
}
