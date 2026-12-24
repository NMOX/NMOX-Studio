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
                    environment.put("GIT_CONFIG_GLOBAL",
                            System.getProperty("os.name", "").startsWith("Windows") ? "NUL" : "/dev/null");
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

    /** A program that leaves {@code marker} behind when it is run, written into {@code where}. */
    public static Path program(Path where, Path marker) throws Exception {
        Path program = where.resolve("program.sh");
        Files.writeString(program, "#!/bin/sh\necho ran >> '" + marker + "'\n");
        assertThat(program.toFile().setExecutable(true)).isTrue();
        return program;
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
