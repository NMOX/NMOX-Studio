package org.nmox.studio.application;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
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
 * What a release waits for, and what may not hide behind a wait (3.24.14):
 * the real scripts, run against an {@code xcrun} and a {@code gh} that answer
 * from files. A lost connection to Apple is no refusal, main asks for no Mac
 * where the pull request's was green over the same tree, and a Mac that
 * failed is told from one that never came.
 */
@DisabledOnOs(value = OS.WINDOWS,
        disabledReason = "LAW_DOES_NOT_APPLY: the scripts are ours, and only a Mac or a Linux machine runs them")
class ReleaseWaitsTest {

    @TempDir
    Path dir;
    private Path state;

    @BeforeEach
    void standIns() throws Exception {
        state = Files.createDirectories(dir.resolve("state"));
        Path bin = Files.createDirectories(dir.resolve("bin"));
        script(bin.resolve("sleep"), "echo \"$1\" >> \"$SCENE/slept\"");
        // each call takes the next line of the scene named after it; the last line stays
        script(bin.resolve("xcrun"), """
                echo "$*" >> "$SCENE/asked"
                next() { L=$(head -1 "$SCENE/$1"); [ "$(wc -l < "$SCENE/$1")" -gt 1 ] && { tail -n +2 "$SCENE/$1" > "$SCENE/t"; mv "$SCENE/t" "$SCENE/$1"; }; echo "$L"; }
                case "$2" in
                  submit) case "$(next submit)" in
                      ok) printf 'Submission ID received\n  id: aaa-1\nSuccessfully uploaded file\n  id: aaa-1\n  path: x\n';;
                      half) printf 'Submission ID received\n  id: bbb-2\nError: the network connection was lost\n'; exit 1;;
                      *) echo 'Error: no connection'; exit 1;;
                    esac;;
                  wait) [ "$(next wait)" = ok ] || { echo 'Error: the network connection was lost'; exit 1; };;
                  info) S=$(next info); [ "$S" = lost ] && { echo 'Error: no connection'; exit 1; }
                    printf 'Successfully received submission info\n  createdDate: now\n  id: %s\n  name: x\n  status: %s\n' "$3" "$S";;
                  log) echo 'the log names a file: libbad.dylib';;
                esac
                """);
        script(bin.resolve("gh"), """
                echo "$*" >> "$SCENE/asked"
                case "$*" in
                  *"/pulls "*) f=pulls;;
                  *"/git/commits/"*) f=tree-${2##*/};;
                  *"/check-runs?"*) f=checks;;
                  *"/annotations "*) f=${2%/annotations}; f=said-${f##*/};;
                  "run view "*) f=jobs;;
                esac
                [ -e "$SCENE/$f" ] || { echo 'HTTP 404' >&2; exit 1; }
                while [ $# -gt 0 ]; do [ "$1" = --jq ] && expr=$2; shift; done
                jq -r "$expr" "$SCENE/$f"
                """);
    }

    // ------------------------------------------------------------ Apple

    @Test
    @DisplayName("a connection lost while waiting asks about the same submission; the file is handed in once")
    void aLostConnectionIsNoRefusal() throws Exception {
        scene("submit", "ok");
        scene("wait", "lost", "lost", "ok");
        scene("info", "lost", "In Progress", "Accepted");
        Ran ran = notarize();
        assertThat(ran.exit()).as(ran.out()).isZero();
        assertThat(ran.out()).contains("asking about the same submission", "Accepted by Apple");
        assertThat(asked("submit")).hasSize(1);
        assertThat(asked("wait")).hasSize(3).allMatch(call -> call.contains("wait aaa-1 --key k"));
    }

    @Test
    @DisplayName("a file that never arrived whole is handed in again, three times at most, and is not called refused")
    void aFileThatNeverArrived() throws Exception {
        scene("submit", "half", "ok");
        scene("wait", "ok");
        scene("info", "Accepted");
        Ran ran = notarize();
        assertThat(ran.exit()).as(ran.out()).isZero();
        assertThat(asked("info")).as("the id of the half one is not asked about").allMatch(call -> call.contains("aaa-1"));

        scene("submit", "none");
        Files.delete(state.resolve("asked"));
        ran = notarize();
        assertThat(ran.exit()).isEqualTo(1);
        assertThat(asked("submit")).hasSize(3);
        assertThat(ran.out()).contains("it was not judged").doesNotContain("refused");
    }

    @Test
    @DisplayName("Apple's no ends it at once, with the log that names the file")
    void aRefusal() throws Exception {
        scene("submit", "ok");
        scene("wait", "ok"); // exit 0 over a refusal: v2.188.1
        scene("info", "Invalid");
        Ran ran = notarize();
        assertThat(ran.exit()).isEqualTo(1);
        assertThat(ran.out()).contains("notarization was refused", "libbad.dylib");
        assertThat(asked("info")).hasSize(1);
    }

    @Test
    @DisplayName("no verdict in time is a failure of that name, never a file that goes out")
    void noVerdictInTime() throws Exception {
        scene("submit", "ok");
        Ran ran = run("0", script("packaging/macos/notarize.sh"), "x.dmg", "--key", "k");
        assertThat(ran.exit()).isEqualTo(1);
        assertThat(ran.out()).contains("no verdict from Apple").doesNotContain("refused");
    }

    @Test
    @DisplayName("the image that was looked into is let go of, and something still reading it does not fail the release")
    void aBusyImageIsNoFailure() throws Exception {
        String dmg = Files.readString(Path.of("..", "packaging", "macos", "build-dmg.sh"));
        String line = dmg.lines().filter(l -> l.contains("hdiutil detach \"$INSIDE\"")).findFirst().orElseThrow();
        script(dir.resolve("bin/hdiutil"), "echo \"$*\" >> \"$SCENE/detached\"; echo 'Resource busy' >&2; exit 16");
        script(dir.resolve("last-lines"), "set -euo pipefail\nINSIDE=/x\n" + line + "\necho 'the release goes on'");
        Ran ran = run("1", dir.resolve("last-lines").toString());
        assertThat(ran.exit()).isZero();
        assertThat(ran.out()).contains("the release goes on");
        assertThat(Files.readAllLines(state.resolve("detached"))).containsExactly("detach /x", "detach -force /x");
    }

    // ------------------------------------------------------------ a Mac for main

    @Test
    @DisplayName("the same tree, green on a Mac in its pull request: yes; anything else, and every doubt: no")
    void builtAlready() throws Exception {
        String pull = "[{\"merge_commit_sha\": \"%s\", \"base\": {\"ref\": \"%s\"}, \"head\": {\"sha\": \"head1\"}}]";
        String check = "{\"check_runs\": [{\"app\": {\"slug\": \"%s\"}, \"conclusion\": \"%s\"}]}";
        scene("pulls", pull.formatted("main1", "main"));
        scene("tree-main1", "{\"tree\": {\"sha\": \"t1\"}}");
        scene("tree-head1", "{\"tree\": {\"sha\": \"t1\"}}");
        scene("checks", check.formatted("github-actions", "success"));
        assertThat(built()).isEqualTo("yes");

        scene("checks", check.formatted("github-actions", "failure"));
        assertThat(built()).as("red there").isEqualTo("no");
        scene("checks", check.formatted("somebody-else", "success"));
        assertThat(built()).as("another app's check of the same name").isEqualTo("no");
        scene("checks", "{\"check_runs\": []}");
        assertThat(built()).as("no such check").isEqualTo("no");
        Files.delete(state.resolve("checks"));
        assertThat(built()).as("no answer").isEqualTo("no");
        scene("checks", check.formatted("github-actions", "success"));
        scene("tree-main1", "{\"tree\": {\"sha\": \"t2\"}}");
        assertThat(built()).as("main had moved").isEqualTo("no");
        scene("tree-main1", "{\"tree\": {\"sha\": \"t1\"}}");
        scene("pulls", pull.formatted("another", "main"));
        assertThat(built()).as("a pull request this commit is in, and is not the squash of").isEqualTo("no");
        scene("pulls", "[]");
        assertThat(built()).as("pushed without one").isEqualTo("no");
    }

    @Test
    @DisplayName("a pull request is always built on all three systems: only a push asks")
    void onlyAPushAsks() throws Exception {
        String wf = GateSources.stripHashComments(Files.readString(Path.of("..", ".github/workflows/build-and-test.yml")));
        assertThat(wf).contains("if [ \"$GITHUB_EVENT_NAME\" = push ] && [ \"$(scripts/already-built-on-a-mac.sh \"$GITHUB_REPOSITORY\" \"$GITHUB_SHA\")\" = yes ]; then")
                .contains("ALL='[\"ubuntu-latest\",\"windows-latest\"]'");
        assertThat(wf).as("the name the script asks for is the one the matrix gives").contains("\n  build:\n");
    }

    // ------------------------------------------------------------ a red Mac

    @Test
    @DisplayName("a Mac that failed makes the run red, one that never came is a warning, and the job that asks does not count itself")
    void aRedMacIsRed() throws Exception {
        String jobs = "{\"jobs\": [{\"databaseId\": 1, \"name\": \"journeys (ubuntu-latest)\", \"status\": \"completed\", \"conclusion\": \"success\"},"
                + "{\"databaseId\": 2, \"name\": \"journeys (macos-latest)\", \"status\": \"completed\", \"conclusion\": \"%s\"},"
                + "{\"databaseId\": 3, \"name\": \"a red Mac is red\", \"status\": \"in_progress\", \"conclusion\": \"\"}]}";
        scene("jobs", jobs.formatted("success"));
        Ran ran = redMacs();
        assertThat(ran.exit()).as(ran.out()).isZero();
        assertThat(ran.out()).contains("Every job that ran is green");

        scene("jobs", jobs.formatted("failure"));
        scene("said-2", "[{\"message\": \"Process completed with exit code 1.\"}]");
        ran = redMacs();
        assertThat(ran.exit()).isEqualTo(1);
        assertThat(ran.out()).contains("- failure: journeys (macos-latest)", "::error::");

        scene("jobs", jobs.formatted("cancelled"));
        scene("said-2", "[{\"message\": \"The job was not acquired by Runner of type hosted even after multiple attempts\"}]");
        ran = redMacs();
        assertThat(ran.exit()).as(ran.out()).isZero();
        assertThat(ran.out()).contains("::warning::GitHub had no machine for: cancelled: journeys (macos-latest)");

        Files.delete(state.resolve("jobs"));
        assertThat(redMacs().exit()).as("no answer is not green").isEqualTo(1);
    }

    @Test
    @DisplayName("every workflow that lets a Mac be missing ends with the job that looks")
    void everyWorkflowThatForgivesLooks() throws Exception {
        List<String> forgiving = new ArrayList<>();
        try (var files = Files.list(Path.of("..", ".github", "workflows"))) {
            for (Path file : files.sorted().toList()) {
                String wf = GateSources.stripHashComments(Files.readString(file));
                if (wf.contains("continue-on-error: ${{ matrix.os == 'macos-latest' }}")) {
                    forgiving.add(file.getFileName().toString());
                    assertThat(wf).as(file.getFileName().toString()).contains("\n  macs:\n");
                    assertThat(wf.substring(wf.indexOf("\n  macs:\n"))).as("the last job of %s", file.getFileName())
                            .contains("run: scripts/red-macs.sh \"$GITHUB_RUN_ID\"").contains("\n    if: always()");
                }
            }
        }
        assertThat(forgiving).contains("journey.yml", "update-gauntlet.yml");
    }

    // ------------------------------------------------------------

    private record Ran(int exit, String out) {
    }

    private Ran notarize() throws Exception {
        return run("3600", script("packaging/macos/notarize.sh"), "x.dmg", "--key", "k");
    }

    private String built() throws Exception {
        Ran ran = run("1", script("scripts/already-built-on-a-mac.sh"), "o/r", "main1");
        assertThat(ran.exit()).as("a doubt is an answer, never a broken build: %s", ran.out()).isZero();
        return ran.out().lines().reduce((a, b) -> b).orElse("");
    }

    private Ran redMacs() throws Exception {
        return run("1", script("scripts/red-macs.sh"), "5");
    }

    private static String script(String path) {
        return Path.of("..").toAbsolutePath().normalize().resolve(path).toString();
    }

    private Ran run(String limit, String... command) throws Exception {
        List<String> all = new ArrayList<>(List.of("bash"));
        all.addAll(List.of(command));
        Path log = dir.resolve("out.txt");
        ProcessBuilder pb = new ProcessBuilder(all).directory(dir.toFile()).redirectErrorStream(true).redirectOutput(log.toFile());
        Map<String, String> env = pb.environment();
        env.put("PATH", dir.resolve("bin") + java.io.File.pathSeparator + env.get("PATH"));
        env.put("SCENE", state.toString());
        env.put("NOTARIZE_LIMIT_SECONDS", limit);
        env.remove("GITHUB_STEP_SUMMARY");
        Process p = pb.start();
        try {
            assertThat(p.waitFor(60, TimeUnit.SECONDS)).as("the script ends").isTrue();
        } finally {
            p.destroyForcibly();
        }
        return new Ran(p.exitValue(), Files.readString(log));
    }

    private List<String> asked(String what) throws IOException {
        return Files.readAllLines(state.resolve("asked")).stream().filter(l -> l.startsWith("notarytool " + what)).toList();
    }

    private void scene(String name, String... lines) throws IOException {
        Files.writeString(state.resolve(name), String.join("\n", lines) + "\n");
    }

    private static void script(Path file, String body) throws IOException {
        Files.writeString(file, "#!/bin/bash\n" + body + "\n");
        assertThat(file.toFile().setExecutable(true)).isTrue();
    }
}
