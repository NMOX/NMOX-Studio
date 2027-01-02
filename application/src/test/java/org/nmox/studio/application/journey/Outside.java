package org.nmox.studio.application.journey;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;

/**
 * Programs the runner starts itself, beside the app and never through it:
 * what a journey needs made before it begins, and what it asks afterwards.
 */
final class Outside {

    /** What runs now, for {@link #stop}. */
    private static volatile Process running;

    private Outside() {
    }

    /** Ends what is running with all it started; a runner that is stopped calls this before it deletes the folder. */
    static void stop() {
        Process now = running;
        if (now != null) {
            now.descendants().forEach(ProcessHandle::destroyForcibly);
            now.destroyForcibly();
        }
    }

    /**
     * Runs a program to its end, in the environment the app is given, and
     * answers what it printed; anything but a zero fails the journey.
     */
    static String run(Path work, Path folder, String... command) throws IOException, InterruptedException {
        return run(java.util.Map.of(), work, folder, command);
    }

    /** The same with some variables more, for what does not belong on a command line. */
    static String run(java.util.Map<String, String> more, Path work, Path folder, String... command) throws IOException, InterruptedException {
        List<String> line = new ArrayList<>();
        if (App.windows()) {
            // npm and composer are batch files there, which only cmd.exe starts
            line.addAll(List.of("cmd.exe", "/d", "/c"));
        }
        line.addAll(List.of(command));
        ProcessBuilder pb = new ProcessBuilder(line).directory(folder.toFile()).redirectErrorStream(true);
        pb.environment().clear();
        pb.environment().putAll(App.environment(System.getenv(), Files.createDirectories(work.resolve("home")), work.resolve("tools")));
        pb.environment().putAll(more);
        Path said = Files.createTempFile(work, "outside-", ".txt");
        Process process = pb.redirectOutput(said.toFile()).start();
        running = process;
        process.getOutputStream().close();
        boolean ended = process.waitFor(5, TimeUnit.MINUTES);
        if (!ended) {
            stop();
            process.waitFor();
        }
        running = null;
        String output = Files.readString(said, StandardCharsets.UTF_8).strip();
        Files.delete(said);
        if (!ended || process.exitValue() != 0) {
            throw new Failed("before the app: " + String.join(" ", command) + (ended ? " ended with " + process.exitValue() : " did not end")
                    + ": " + output);
        }
        return output;
    }
}
