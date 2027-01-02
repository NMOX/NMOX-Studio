package org.nmox.studio.application;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.DisabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.api.io.TempDir;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/**
 * What the app takes from a machine is measured in one place.
 *
 * <p>The FAQ said the first window takes about 6 seconds and CLAUDE.md said
 * 1.4 to 2.7. Both had been true, of different releases, on different
 * machines, with different clocks. Now {@code scripts/measure-footprint.sh}
 * runs on every installed release, {@code scripts/footprint.sh} keeps its
 * line on the {@code metrics} branch, and both documents quote one line of
 * that file and say which.
 */
class FootprintGateTest {

    private static final Path REPO = Path.of("..").toAbsolutePath().normalize();
    private static final String LINE = "{\"version\":\"9.9.0\",\"day\":\"2026-12-30\",\"system\":\"macOS\",\"processor\":\"arm64\","
            + "\"window_s\":[8.1,7.8,7.9],\"window_ms\":[5355,5417,5400],\"rest_mb\":[571,500,510],\"size_mb\":655,\"jars\":519}";
    /** The row, as both documents write it: version, system, slowest and fastest window, memory, size, jars. */
    private static final Pattern FAQ = Pattern.compile("(?s)Installed size, macOS \\| (\\d+) MB \\|.*?"
            + "Memory, idle on the Welcome tab \\| (\\d+) to (\\d+) MB.*?Time to the first window \\| ([\\d.]+) to ([\\d.]+) seconds.*?"
            + "release ([\\d.]+)'s, measured on (\\S+)");
    private static final Pattern CLAUDE = Pattern.compile("window in ([\\d.]+) to ([\\d.]+) s, (\\d+) to (\\d+) MB at rest, (\\d+) MB on disk, (\\d+) jars"
            + " \\(([\\d.]+) on macOS, (\\S+), `scripts/footprint.sh report`");

    private record Ran(int exit, String out) {
    }

    private static Ran run(Path dir, java.util.Map<String, String> env, String... argv) throws Exception {
        Path log = Files.createTempFile(dir, "ran", ".log");
        ProcessBuilder pb = new ProcessBuilder(argv).directory(dir.toFile()).redirectErrorStream(true).redirectOutput(log.toFile());
        pb.environment().put("TMPDIR", dir.toString());
        pb.environment().remove("JAVA_HOME");
        pb.environment().putAll(env);
        Process p = pb.start();
        try {
            assertThat(p.waitFor(60, TimeUnit.SECONDS)).as("it ends").isTrue();
        } finally {
            p.descendants().forEach(ProcessHandle::destroyForcibly);
            p.destroyForcibly();
        }
        return new Ran(p.exitValue(), Files.readString(log));
    }

    private static Ran footprint(Path dir, String... args) throws Exception {
        List<String> argv = new java.util.ArrayList<>(List.of("bash", REPO.resolve("scripts/footprint.sh").toString()));
        argv.addAll(List.of(args));
        return run(dir, java.util.Map.of(), argv.toArray(String[]::new));
    }

    private static boolean hasJq() {
        try {
            return new ProcessBuilder("jq", "--version").redirectErrorStream(true).start().waitFor() == 0;
        } catch (IOException | InterruptedException absent) {
            return false;
        }
    }

    @Test
    @DisabledOnOs(value = OS.WINDOWS, disabledReason = "LAW_DOES_NOT_APPLY: the job that keeps the lines runs on a Linux machine")
    @DisplayName("one line for a release on a system: measured again, the new line takes the old one's place")
    void oneLineEach(@TempDir Path dir) throws Exception {
        assumeTrue(hasJq());
        Files.writeString(dir.resolve("mac"), LINE + "\n");
        Files.writeString(dir.resolve("linux"), LINE.replace("macOS", "Linux") + "\n");
        Files.writeString(dir.resolve("again"), LINE.replace("655", "700") + "\n");
        assertThat(footprint(dir, "keep", "kept.jsonl", "mac", "linux").exit()).isZero();
        assertThat(footprint(dir, "keep", "kept.jsonl", "again").exit()).isZero();

        assertThat(Files.readAllLines(dir.resolve("kept.jsonl"))).hasSize(2)
                .anySatisfy(l -> assertThat(l).contains("Linux", "655")).anySatisfy(l -> assertThat(l).contains("macOS", "700"));
        assertThat(footprint(dir, "report", "kept.jsonl").out()).contains("9.9.0", "8.1 7.8 7.9", "571 500 510", "700", "519");
    }

    @Test
    @DisabledOnOs(value = OS.WINDOWS, disabledReason = "LAW_DOES_NOT_APPLY: the job that keeps the lines runs on a Linux machine")
    @DisplayName("a line that lacks a number, or holds a zero, is refused and what was kept stays as it was")
    void aLineIsWhole(@TempDir Path dir) throws Exception {
        assumeTrue(hasJq());
        Files.writeString(dir.resolve("kept.jsonl"), LINE + "\n");
        for (String broken : List.of("", "not json", "{\"version\":\"9.9.1\"}", LINE.replace("[571,500,510]", "[]"),
                LINE.replace("571", "0"), LINE.replace(",\"jars\":519", ""))) {
            Files.writeString(dir.resolve("line"), broken + "\n");
            Ran ran = footprint(dir, "keep", "kept.jsonl", "line");
            assertThat(ran.exit()).as(broken).isNotZero();
            assertThat(ran.out()).contains("nothing was changed");
            assertThat(dir.resolve("kept.jsonl")).hasContent(LINE);
        }
        Files.writeString(dir.resolve("kept.jsonl"), "somebody's notes\n");
        Files.writeString(dir.resolve("line"), LINE + "\n");
        assertThat(footprint(dir, "keep", "kept.jsonl", "line").exit()).isNotZero();
        assertThat(dir.resolve("kept.jsonl")).hasContent("somebody's notes");
    }

    /**
     * An app that is not one: a launcher that writes what {@code body} says and
     * stays for a while. It stays by {@code stay}, not by {@code sleep}: a shell
     * that is ended leaves its sleep behind, standing in the test's folder for
     * the rest of its time (the first Soak run found it, on every Linux build).
     */
    private static Ran measure(Path dir, String limit, String body) throws Exception {
        return measure(dir, limit, "1", body);
    }

    private static Ran measure(Path dir, String limit, String starts, String body) throws Exception {
        Path bin = Files.createDirectories(dir.resolve("app/bin"));
        Files.createFile(Files.createDirectories(dir.resolve("app/platform")).resolve("one.jar"));
        Path launcher = bin.resolve("nmoxstudio");
        Files.writeString(launcher, "#!/bin/bash\nstay() { sleep \"$1\" & trap \"kill $!\" TERM; wait; }\nlog=$2/var/log/messages.log; mkdir -p \"${log%/*}\"\n" + body + "\n");
        assertThat(launcher.toFile().setExecutable(true)).isTrue();
        return run(dir, java.util.Map.of("FOOTPRINT_LIMIT", limit, "FOOTPRINT_REST", "0.2", "FOOTPRINT_STARTS", starts),
                "bash", REPO.resolve("scripts/measure-footprint.sh").toString(), "app", "9.9.0");
    }

    @Test
    @DisabledOnOs(value = OS.WINDOWS, disabledReason = "LAW_DOES_NOT_APPLY: the stand-in launcher is a shell script; the script runs on Windows after every release")
    @DisplayName("a start it could not measure gives no line: no window, an app that was gone, a process that is not the app")
    void noLineForNothing(@TempDir Path dir) throws Exception {
        Ran none = measure(Files.createDirectory(dir.resolve("a")), "1", "echo booting; stay 5");
        assertThat(none.exit()).isNotZero();
        assertThat(none.out()).contains("no window after 1 s").doesNotContain("\"version\"");

        String window = "echo '@2587 - Window system shown dT=195'";
        Ran gone = measure(Files.createDirectory(dir.resolve("b")), "30", window);
        assertThat(gone.exit()).isNotZero();
        assertThat(gone.out()).contains("the app was gone").doesNotContain("\"version\"");

        Ran small = measure(Files.createDirectory(dir.resolve("c")), "30", window + "; stay 5; true");
        Ran late = measure(Files.createDirectory(dir.resolve("d")), "2",
                "echo '@2587 - Window system shown dT=195' > \"$log\"; stay 5; true");
        assertThat(small.exit()).isNotZero();
        assertThat(small.out()).contains("is not the app's memory").doesNotContain("\"version\"");

        assertThat(late.exit()).as("the log file is written up to 5 seconds late, so it is not what is timed").isNotZero();
        assertThat(late.out()).contains("no window after 2 s", "Window system shown");
    }

    @Test
    @DisabledOnOs(value = OS.WINDOWS, disabledReason = "LAW_DOES_NOT_APPLY: the stand-in launcher is a shell script; the script runs on Windows after every release")
    @DisplayName("each start is timed by its own window, not by the one before it")
    void eachStartByItself(@TempDir Path dir) throws Exception {
        // it holds 80 MB, as the script wants of an app, and needs a second to its window
        Ran ran = measure(dir, "30", "3", "x=$(head -c 80000000 /dev/zero | tr '\\0' x); sleep 1; echo '@2587 - Window system shown dT=195'; stay 20; true");
        assertThat(ran.exit()).as(ran.out()).isZero();
        Matcher seconds = Pattern.compile("window after ([\\d.]+) s \\(2587 ms").matcher(ran.out());
        assertThat(seconds.results().map(m -> Double.valueOf(m.group(1))).toList()).hasSize(3).allSatisfy(s -> assertThat(s).isGreaterThanOrEqualTo(1.0));
        assertThat(ran.out()).contains("\"window_ms\":[2587,2587,2587]", "\"jars\":1}");
    }

    @Test
    @DisplayName("the installed release is measured on all three systems, and only a release's lines are kept, on the metrics branch")
    void theWorkflow() throws IOException {
        String wf = Files.readString(REPO.resolve(".github/workflows/installed-boot.yml"), StandardCharsets.UTF_8).replace("\r", "");
        assertThat(wf).contains("os: [windows-latest, ubuntu-latest, macos-latest]", "scripts/measure-footprint.sh \"$APP\" \"${TAG#v}\" \"$WHOLE\"");
        String keep = wf.substring(wf.indexOf("\n  footprint:\n"));
        assertThat(keep).contains("github.event_name != 'push' && !startsWith(github.ref, 'refs/heads/installed/')", "needs: boot", "contents: write", "HEAD:refs/heads/metrics");
        assertThat(wf.substring(0, wf.indexOf("\n  footprint:\n"))).as("nothing else in this workflow may write").doesNotContain("contents: write");
        assertThat(Pattern.compile("git (?:-C \\S+ )?push .*").matcher(keep).results().map(m -> m.group()).toList())
                .as("one push, to one branch").hasSize(1);
    }

    @Test
    @DisplayName("the FAQ and CLAUDE.md quote the same line of the same file")
    void oneRowInBothDocuments() throws IOException {
        Matcher faq = FAQ.matcher(Files.readString(REPO.resolve("docs/faq.md")).replaceAll("\\s+", " "));
        Matcher claude = CLAUDE.matcher(Files.readString(REPO.resolve("CLAUDE.md")).replaceAll("\\s+", " "));
        assertThat(faq.find()).as("the FAQ's row").isTrue();
        assertThat(claude.find()).as("CLAUDE.md's row").isTrue();
        assertThat(List.of(faq.group(4), faq.group(5), faq.group(2), faq.group(3), faq.group(1), faq.group(6), faq.group(7)))
                .as("window, memory, size, release, day")
                .isEqualTo(List.of(claude.group(1), claude.group(2), claude.group(3), claude.group(4), claude.group(5), claude.group(7), claude.group(8)));
        assertThat(Files.readString(REPO.resolve("README.md"))).as("and the front page the same size, to the nearest ten")
                .contains("; about " + toTen(Integer.parseInt(faq.group(1))) + " MB installed on macOS");
    }

    @Test
    @DisplayName("the README, INSTALL.md and the FAQ name the same downloads: their release and each size in two of them, and the README's range to the nearest ten")
    void oneSetOfDownloads() throws IOException {
        String faq = Files.readString(REPO.resolve("docs/faq.md"), StandardCharsets.UTF_8);
        String install = Files.readString(REPO.resolve("INSTALL.md"), StandardCharsets.UTF_8);
        String readme = Files.readString(REPO.resolve("README.md"), StandardCharsets.UTF_8);
        List<Integer> sizes = Pattern.compile("\\| Download, [^|]+ \\| (\\d+) MB \\|").matcher(faq).results()
                .map(m -> Integer.valueOf(m.group(1))).toList();
        assertThat(sizes).as("the FAQ's downloads, the portable zip last").hasSize(5);
        assertThat(Pattern.compile("(?m)^\\| .* \\| (\\d+) MB \\|$").matcher(install).results().map(m -> Integer.valueOf(m.group(1))).toList())
                .as("INSTALL.md's").isEqualTo(sizes);
        List<Integer> installers = sizes.subList(0, 4).stream().sorted().toList();
        assertThat(readme).contains("| Download | about " + toTen(installers.get(0)) + " to " + toTen(installers.get(3)) + " MB by platform;");
        String release = "release ([\\d.]+\\d)'s";
        assertThat(first("All of it is\\s+" + release, faq)).as("the release they are taken from: FAQ and INSTALL.md")
                .isEqualTo(first("Sizes are " + release, install));
    }

    /** The front page rounds: a number that moves with each release says less there than one that stays. */
    private static int toTen(int megabytes) {
        return (int) Math.round(megabytes / 10.0) * 10;
    }

    private static String first(String regex, String text) {
        Matcher m = Pattern.compile(regex).matcher(text);
        assertThat(m.find()).as(regex).isTrue();
        return m.group(1);
    }
}
