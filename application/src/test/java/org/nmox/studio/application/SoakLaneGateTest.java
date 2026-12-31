package org.nmox.studio.application;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.DisabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.api.io.TempDir;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Many runs of the same tests say what one run cannot, and say it honestly
 * (work order 3.25, P1).
 *
 * <p>{@code scripts/soak.sh} runs the test classes a branch changed twenty
 * times before a push; the Soak workflow builds one commit ten times on Linux
 * and on Windows, and {@code scripts/soak-report.sh} says which test failed in
 * any of them. Both are run here, the first in a repository of this test's
 * own with a stand-in for Maven that writes what Maven writes, the second over
 * reports as surefire writes them. A run that ran nothing, a build that
 * never came to its tests and a job that left no word are each red here,
 * because each has been taken for green in this project before.
 */
class SoakLaneGateTest {

    private static final Path REPO = Path.of("..");
    private static final String WHERE = "LAW_DOES_NOT_APPLY: soak.sh is for a person's Mac or Linux machine";
    private static final String REPORT = "NEEDS_TOOL_ABSENT_ON_RUNNER: a bash that a program finds on its own; the Soak "
            + "workflow runs soak-report.sh there, in Git's";

    @TempDir
    Path dir;
    private Path repo;

    @BeforeEach
    void repository() throws Exception {
        repo = Files.createDirectories(dir.resolve("some where/repo"));
    }

    // ---- before a push ----

    @Test
    @DisabledOnOs(value = OS.WINDOWS, disabledReason = WHERE)
    @DisplayName("the changed test classes are run, committed or not, as often as asked, every second time in reverse, and the last line says so")
    void changedClassesAreRun() throws Exception {
        branch();
        write("dbstudio/src/test/java/a/GridTest.java", "class GridTest { int changed; }");
        git("commit", "-qam", "a change");
        write("rack/src/test/java/b/NewTest.java", "class NewTest {}"); // nobody has added it yet
        write("rack/src/main/java/b/Rack.java", "class Rack { int changed; }");

        Ran ran = soak("4");

        assertThat(ran.exit()).as(ran.out()).isZero();
        assertThat(ran.last()).isEqualTo("SOAK: runs=4 of 4 classes=2 tests=6 green");
        assertThat(ran.maven()).hasSize(4).allSatisfy(call -> assertThat(call).contains("test -pl dbstudio,rack -am",
                "-Dtest=GridTest,NewTest ", "-Dnmox.test.openfiles=true").doesNotContain("-q", "install"));
        assertThat(ran.maven().stream().map(call -> call.replaceAll(".*runOrder=(\\w+).*", "$1")))
                .containsExactly("alphabetical", "reversealphabetical", "alphabetical", "reversealphabetical");
    }

    @Test
    @DisabledOnOs(value = OS.WINDOWS, disabledReason = WHERE)
    @DisplayName("without a number it is twenty runs, and what is not a number is refused")
    void howOften() throws Exception {
        branch();
        write("rack/src/test/java/b/NewTest.java", "class NewTest {}");
        assertThat(soak().last()).isEqualTo("SOAK: runs=20 of 20 classes=1 tests=3 green");
        for (String no : List.of("0", "-3", "often", "3x")) {
            Ran ran = soak(no);
            assertThat(ran.exit()).as(no).isEqualTo(2);
            assertThat(ran.maven()).as(no).isEmpty();
        }
    }

    @Test
    @DisabledOnOs(value = OS.WINDOWS, disabledReason = WHERE)
    @DisplayName("a changed fixture counts for the test classes beside it that name it, and for no other")
    void aFixtureStandsForItsTests() throws Exception {
        branch();
        write("dbstudio/src/test/java/a/WindowFixture.java", "class WindowFixture { int changed; }");

        Ran ran = soak("1");

        assertThat(ran.maven()).singleElement().asString().contains("-Dtest=GridTest ");
    }

    @Test
    @DisabledOnOs(value = OS.WINDOWS, disabledReason = WHERE)
    @DisplayName("with no test class changed it says so, starts nothing and ends with 0; a deleted one and a gate over the assembled app are not run")
    void nothingChanged() throws Exception {
        branch();
        write("rack/src/main/java/b/Rack.java", "class Rack { int changed; }");
        git("rm", "-q", "rack/src/test/java/b/OldTest.java");
        write("application/src/test/java/c/PackagedGateTest.java", "class PackagedGateTest {}");

        Ran ran = soak();

        assertThat(ran.exit()).as(ran.out()).isZero();
        assertThat(ran.last()).startsWith("SOAK: no test class changed since ").endsWith(", so nothing was run");
        assertThat(ran.out()).contains("left out: PackagedGateTest reads the assembled app");
        assertThat(ran.maven()).isEmpty();
    }

    @Test
    @DisabledOnOs(value = OS.WINDOWS, disabledReason = WHERE)
    @DisplayName("it stops at the first red run with an exit code of 1 and the run's number: a failure, and a green Maven that ran nothing, or not all")
    void redIsRed() throws Exception {
        branch();
        write("rack/src/test/java/b/NewTest.java", "class NewTest {}");
        write("dbstudio/src/test/java/a/GridTest.java", "class GridTest { int changed; }");
        for (Map.Entry<String, String> scene : Map.of(
                "fails", "red: Maven ended with 1",
                "silent", "red: GridTest ran no test",
                "no-verdict", "red: there is no verdict line",
                "one-is-missing", "red: NewTest ran no test",
                "none-ran", "red: GridTest ran no test").entrySet()) {
            Files.writeString(dir.resolve("scene"), scene.getKey() + " 3\n");

            Ran ran = soak("20");

            assertThat(ran.exit()).as("%s: %s", scene.getKey(), ran.out()).isEqualTo(1);
            assertThat(ran.last()).startsWith("SOAK: runs=3 of 20 classes=2 order=alphabetical ").endsWith(scene.getValue());
            assertThat(ran.maven()).as("nothing is run after it").hasSize(3);
        }
        assertThat(soak("20").out()).as("the test that failed is in what it prints, or the way to it is").contains("the whole run: ");
    }

    @Test
    @DisabledOnOs(value = OS.WINDOWS, disabledReason = WHERE)
    @DisplayName("a repository without origin/main is told so, and that is not a pass")
    void nothingToCompareWith() throws Exception {
        branch();
        git("update-ref", "-d", "refs/remotes/origin/main");
        Ran ran = soak();
        assertThat(ran.exit()).isEqualTo(2);
        assertThat(ran.last()).contains("no origin/main");
    }

    // ---- ten builds of one commit ----

    @Test
    @DisabledOnOs(value = OS.WINDOWS, disabledReason = REPORT)
    @DisplayName("a build's verdict is one line, green only when Maven ended well, every module's tests ran and none failed")
    void theVerdictOfOneBuild() throws Exception {
        built("dbstudio", "GridTest", 3, "");
        built("rack", "PatchTest", 5, "");
        Ran good = report("verdict", "ubuntu-latest", "3", "filesystem", "0", "build.log");
        assertThat(good.out()).isEqualTo("SOAK system=ubuntu-latest run=3 order=filesystem build=0 tests=8 failed=0 skipped=0 waited=0 green\n");
        assertThat(good.exit()).isZero();

        Files.writeString(repo.resolve("build.log"), "[INFO] x\n[left open] for 120 ms after PatchTest.cable: a.txt (git, pid 7, stands there)\n");
        assertThat(report("verdict", "ubuntu-latest", "3", "filesystem", "0", "build.log").out())
                .contains(" waited=1 green\nWAITED ubuntu-latest 3 [left open] for 120 ms after PatchTest.cable: a.txt");

        assertThat(report("verdict", "ubuntu-latest", "3", "filesystem", "1", "build.log").exit()).as("Maven said no").isEqualTo(1);
        assertThat(report("verdict", "ubuntu-latest", "3", "unknown", "none", "build.log").exit()).as("Maven never ended").isEqualTo(1);

        write("web3/src/test/java/c/ChainTest.java", "class ChainTest {}");
        write("web3/pom.xml", "<project/>");
        Ran silent = report("verdict", "ubuntu-latest", "3", "filesystem", "0", "build.log");
        assertThat(silent.exit()).isEqualTo(1);
        assertThat(silent.out()).contains(" red\n", "SILENT ubuntu-latest 3 web3 ran no test\n");
    }

    @Test
    @DisabledOnOs(value = OS.WINDOWS, disabledReason = REPORT)
    @DisplayName("each test that failed or broke is named with its module, a class that failed as a whole too, and what a program printed is not taken for a failure")
    void theFailedAreNamed() throws Exception {
        built("dbstudio", "GridTest", 3, """
                  <testcase name="passes" classname="a.GridTest" time="0.1">
                    <system-out><![CDATA[<testcase name="printed" classname="a.GridTest">
                <failure message="printed">]]></system-out>
                  </testcase>
                  <testcase name="everyWayOut" classname="a.GridTest" time="0.1">
                    <error message="Failed to delete" type="java.io.IOException"><![CDATA[x]]></error>
                  </testcase>
                """);
        built("rack", "PatchTest", 5, """
                  <testcase name="" classname="b.PatchTest" time="0">
                    <failure message="a &lt;b&gt;" type="x"><![CDATA[x]]></failure>
                  </testcase>
                """);

        Ran ran = report("verdict", "windows-latest", "7", "reversealphabetical", "0", "build.log");

        assertThat(ran.exit()).isEqualTo(1);
        assertThat(ran.out()).isEqualTo("""
                SOAK system=windows-latest run=7 order=reversealphabetical build=0 tests=8 failed=2 skipped=0 waited=0 red
                FAILED windows-latest 7 dbstudio GridTest.everyWayOut
                FAILED windows-latest 7 rack PatchTest
                """);
    }

    @Test
    @DisabledOnOs(value = OS.WINDOWS, disabledReason = REPORT)
    @DisplayName("the summary names every test that failed in any run and how often, and a run that left no word is not green")
    void theSummary() throws Exception {
        for (int run = 1; run <= 3; run++) {
            said("ubuntu-latest", run, "SOAK system=ubuntu-latest run=" + run + " order=x build=0 tests=9 failed=0 skipped=1 waited=0 green");
            said("windows-latest", run, "SOAK system=windows-latest run=" + run + " order=x build=0 tests=9 failed=0 skipped=1 waited=1 green",
                    "WAITED windows-latest " + run + " [left open] for " + run + "00 ms after GitTest.asks: work (git.exe)");
        }
        Ran good = report("summary", "said", "3", "ubuntu-latest", "windows-latest");
        assertThat(good.exit()).as(good.out()).isZero();
        assertThat(good.last()).isEqualTo("SOAK summary: green");
        assertThat(good.out()).contains("No test failed in any run.", "- 3 times: GitTest.asks (windows-latest), at most 300 ms");

        said("windows-latest", 2, "SOAK system=windows-latest run=2 order=x build=0 tests=9 failed=1 skipped=1 waited=0 red",
                "FAILED windows-latest 2 dbstudio GridTest.everyWayOut");
        said("windows-latest", 3, "SOAK system=windows-latest run=3 order=x build=0 tests=8 failed=2 skipped=1 waited=0 red",
                "FAILED windows-latest 3 dbstudio GridTest.everyWayOut", "FAILED windows-latest 3 rack PatchTest.cable");
        Ran red = report("summary", "said", "3", "ubuntu-latest", "windows-latest");
        assertThat(red.exit()).isEqualTo(1);
        assertThat(red.last()).isEqualTo("SOAK summary: red");
        assertThat(red.out()).contains("| ubuntu-latest | 3 | 0 | none | 9 (3 runs) |", "| windows-latest | 1 | 2 | none | 8 (1 runs), 9 (2 runs) |",
                "- 2 of the runs: GridTest.everyWayOut (dbstudio, windows-latest), run 2 3", "- 1 of the runs: PatchTest.cable (rack, windows-latest), run 3");

        Files.delete(repo.resolve("said/said-windows-latest-1/windows-latest-1.txt"));
        Files.delete(repo.resolve("said/said-ubuntu-latest-2/ubuntu-latest-2.txt"));
        Ran gone = report("summary", "said", "3", "ubuntu-latest", "windows-latest");
        assertThat(gone.out()).contains("| ubuntu-latest | 2 | 0 | 2 | 9 (2 runs) |", "- ubuntu-latest: run 2 left no verdict");
        assertThat(gone.exit()).isEqualTo(1);
        assertThat(report("summary", "nothing-here", "3", "ubuntu-latest").exit()).as("no word from anybody").isEqualTo(1);
    }

    @Test
    @DisabledOnOs(value = OS.WINDOWS, disabledReason = REPORT)
    @DisplayName("the summary lists a test's runs in their order, however the folder lists the files")
    void theRunsAreInOrder() throws Exception {
        for (int run : new int[] {10, 9, 2}) { // by name 10 comes first; Linux lists them in no order at all
            said("ubuntu-latest", run, "SOAK system=ubuntu-latest run=" + run + " order=x build=0 tests=9 failed=1 skipped=1 waited=0 red",
                    "FAILED ubuntu-latest " + run + " rack PatchTest.cable");
        }
        assertThat(report("summary", "said", "10", "ubuntu-latest").out())
                .contains("- 3 of the runs: PatchTest.cable (rack, ubuntu-latest), run 2 9 10");
    }

    @Test
    @DisplayName("the workflow builds ten times on Linux and Windows and never on a Mac, half in reverse, weekly and on soak/**, and nothing waits for it")
    void theWorkflow() throws Exception {
        String wf = GateSources.stripHashComments(Files.readString(REPO.resolve(".github/workflows/soak.yml"), StandardCharsets.UTF_8));
        String on = wf.substring(wf.indexOf("\non:\n"), wf.indexOf("\npermissions:"));
        assertThat(on).contains("workflow_dispatch:", "branches: ['soak/**']").containsPattern("cron: '\\d+ \\d+ \\* \\* \\d'")
                .doesNotContain("pull_request", "workflow_run", "workflow_call");
        assertThat(wf).contains("\npermissions:\n  contents: read\n", "os: [ubuntu-latest, windows-latest]\n",
                "run: [1, 2, 3, 4, 5, 6, 7, 8, 9, 10]\n", "max-parallel: 10\n", "fail-fast: false\n",
                "if ([int]$env:RUN % 2 -eq 0) { 'reversealphabetical' } else { 'filesystem' }\n", "\"-Dsurefire.runOrder=$order\"",
                "exit \"$CODE\"\n", "scripts/soak-report.sh summary said 10 ubuntu-latest windows-latest")
                .doesNotContain("macos", "secrets.", "GITHUB_TOKEN", "github.token", "write");
        assertThat(wf.lines().map(String::strip).filter(l -> l.startsWith("permissions:"))).as("one grant, at the top").hasSize(1);
        assertThat(wf.split("continue-on-error", -1)).as("only the fetching of verdicts may fail quietly").hasSize(2);
        assertThat(wf.substring(wf.indexOf("actions/download-artifact")).lines().skip(1).findFirst().orElseThrow().strip())
                .isEqualTo("continue-on-error: true");
        for (String other : List.of("release.yml", "build-and-test.yml", "installed-boot.yml", "update-gauntlet.yml")) {
            assertThat(Files.readString(REPO.resolve(".github/workflows").resolve(other))).as(other).doesNotContainIgnoringCase("soak");
        }
        assertThat(Files.readString(REPO.resolve("scripts/ship-gate.sh"))).doesNotContainIgnoringCase("soak");
    }

    // ---- helpers ----

    private record Ran(int exit, String out, List<String> maven) {

        String last() {
            return out.lines().reduce((a, b) -> b).orElse("");
        }
    }

    /** A repository whose {@code origin/main} is its first commit. */
    private void branch() throws Exception {
        Files.createDirectories(repo.resolve("scripts"));
        Files.copy(REPO.resolve("scripts/soak.sh"), repo.resolve("scripts/soak.sh"), StandardCopyOption.COPY_ATTRIBUTES);
        write("application/pom.xml", "<excludes>\n  <exclude>**/PackagedGateTest.java</exclude>\n</excludes>\n");
        write("dbstudio/src/test/java/a/WindowFixture.java", "class WindowFixture {}");
        write("dbstudio/src/test/java/a/GridTest.java", "class GridTest { WindowFixture f; }");
        write("dbstudio/src/test/java/a/OtherTest.java", "class OtherTest { String s = \"MyWindowFixtures\"; }");
        write("rack/src/test/java/b/OldTest.java", "class OldTest {}");
        write("rack/src/main/java/b/Rack.java", "class Rack {}");
        git("init", "-q", "-b", "main");
        git("add", "-A");
        git("commit", "-qm", "one");
        git("update-ref", "refs/remotes/origin/main", "HEAD");
        git("checkout", "-qb", "unit");

        // what Maven prints for three tests a class; the scene is "<what> <in which run>"
        Path mvn = Files.createDirectories(dir.resolve("bin")).resolve("mvn");
        Files.writeString(mvn, """
                #!/bin/bash
                echo "$*" >> "$FAKE/maven"
                read -r WHAT WHEN < "$FAKE/scene" 2>/dev/null || WHAT=
                [ "$(grep -c . "$FAKE/maven")" -eq "${WHEN:-0}" ] || WHAT=
                [ "$WHAT" = silent ] && { echo "[INFO] BUILD SUCCESS"; exit 0; }
                N=0
                for a in "$@"; do case "$a" in -Dtest=*) CLASSES=${a#-Dtest=} ;; esac; done
                for c in ${CLASSES//,/ }; do
                  [ "$WHAT $c" = "one-is-missing NewTest" ] && continue
                  t=3; [ "$WHAT" = none-ran ] && t=0
                  echo "[INFO] Tests run: $t, Failures: 0, Errors: 0, Skipped: 0, Time elapsed: 0.1 s -- in what the class calls itself"
                  for source in */src/test/java/*/$c.java; do
                    type=${source#*/src/test/java/}; type=$(printf %s "${type%.java}" | tr / .); reports=${source%%/*}/target/surefire-reports
                    mkdir -p "$reports"
                    printf '<testsuite name="%s" tests="%s" errors="0">' "$type" "$t" > "$reports/TEST-$type.xml"
                  done
                  N=$((N + t))
                done
                [ "$WHAT" = fails ] && { echo "[ERROR]   GridTest.x:7 expected"; echo "[ERROR] Tests run: $N, Failures: 1, Errors: 0, Skipped: 0"; exit 1; }
                [ "$WHAT" = no-verdict ] || echo "[INFO] Tests run: $N, Failures: 0, Errors: 0, Skipped: 0"
                echo "[INFO] BUILD SUCCESS"
                """);
        Files.setPosixFilePermissions(mvn, PosixFilePermissions.fromString("rwxr-xr-x"));
    }

    private void write(String file, String text) throws IOException {
        Path at = repo.resolve(file);
        Files.createDirectories(at.getParent());
        Files.writeString(at, text);
    }

    /** A module with one report as surefire leaves it: {@code tests} tests, and the given elements. */
    private void built(String module, String type, int tests, String elements) throws IOException {
        write(module + "/pom.xml", "<project/>");
        write(module + "/src/test/java/a/" + type + ".java", "class " + type + " {}");
        int bad = elements.isEmpty() ? 0 : 1;
        write(module + "/target/surefire-reports/TEST-a." + type + ".xml", """
                <?xml version="1.0" encoding="UTF-8"?>
                <testsuite xmlns:xsi="http://www.w3.org/2001/XMLSchema-instance" version="3.0.2" name="a.%s" time="0.004" tests="%d" errors="%d" skipped="0" failures="0" flakes="0">
                  <properties><property name="x" value="y"/></properties>
                %s</testsuite>
                """.formatted(type, tests, bad, elements));
    }

    /** One run's words, in a folder of their own as the artifacts come. */
    private void said(String system, int run, String... lines) throws IOException {
        write("said/said-" + system + "-" + run + "/" + system + "-" + run + ".txt", String.join("\n", lines) + "\n");
    }

    private Ran soak(String... args) throws Exception {
        return run(repo.resolve("scripts/soak.sh"), args);
    }

    private Ran report(String... args) throws Exception {
        return run(REPO.resolve("scripts/soak-report.sh").toRealPath(), args);
    }

    private Ran run(Path script, String... args) throws Exception {
        Files.deleteIfExists(dir.resolve("maven"));
        List<String> argv = new java.util.ArrayList<>(List.of("bash", script.toString()));
        argv.addAll(List.of(args));
        Path out = dir.resolve("out.txt");
        Process p = start(argv, out);
        List<String> maven = Files.exists(dir.resolve("maven")) ? Files.readAllLines(dir.resolve("maven")) : List.of();
        return new Ran(p.exitValue(), Files.readString(out), maven);
    }

    private void git(String... args) throws Exception {
        List<String> argv = new java.util.ArrayList<>(List.of("git"));
        argv.addAll(List.of(args));
        Process p = start(argv, dir.resolve("git.txt"));
        assertThat(p.exitValue()).as("git %s: %s", String.join(" ", args), Files.readString(dir.resolve("git.txt"))).isZero();
    }

    private Process start(List<String> argv, Path out) throws Exception {
        ProcessBuilder pb = new ProcessBuilder(argv).directory(repo.toFile()).redirectErrorStream(true).redirectOutput(out.toFile());
        Map<String, String> env = pb.environment();
        String path = env.get("PATH");
        env.keySet().removeIf(name -> name.startsWith("GIT_"));
        env.putAll(Map.of("PATH", dir.resolve("bin") + java.io.File.pathSeparator + path, "FAKE", dir.toString(), "HOME", dir.toString(),
                "GIT_CONFIG_NOSYSTEM", "1", "GIT_AUTHOR_NAME", "t", "GIT_AUTHOR_EMAIL", "t@example.test",
                "GIT_COMMITTER_NAME", "t", "GIT_COMMITTER_EMAIL", "t@example.test",
                "TMPDIR", Files.createDirectories(dir.resolve("t")).toString()));
        Process p = pb.start();
        try {
            assertThat(p.waitFor(120, TimeUnit.SECONDS)).as("it comes back").isTrue();
        } finally {
            p.destroyForcibly();
        }
        return p;
    }
}
