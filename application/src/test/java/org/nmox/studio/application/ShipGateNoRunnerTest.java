package org.nmox.studio.application;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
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
 * The ship gate, run whole (3.24.0): the real scripts in a repository of
 * the test's own, with a {@code gh} that answers from a list of scenes and
 * a {@code sleep} that writes down how long it was asked to. Its one push
 * goes to a bare repository beside it: git's longest matching
 * {@code insteadOf} wins over the gate's own, and ssh is a program that
 * fails, so a mistake here cannot reach GitHub.
 */
@DisabledOnOs(value = OS.WINDOWS,
        disabledReason = "LAW_DOES_NOT_APPLY: the script is one of ours, and no Windows machine runs it")
class ShipGateNoRunnerTest {

    private static final String NO_MACHINE =
            "The job was not acquired by Runner of type hosted even after multiple attempts";
    private static final String CAPACITY =
            "Due to capacity constraints, jobs targeting macOS arm64 runners may experience longer queue times.";
    private static final List<String> WAITS = List.of("300", "600", "900");

    @TempDir
    Path dir;
    private Path repo;
    private Path origin;
    private Path state;

    @BeforeEach
    void repository() throws Exception {
        repo = Files.createDirectories(dir.resolve("some where/repo"));
        origin = dir.resolve("origin.git");
        state = Files.createDirectories(dir.resolve("state"));
        Path bin = Files.createDirectories(dir.resolve("bin"));
        Path scripts = Files.createDirectories(repo.resolve("scripts"));
        for (String name : List.of("ship-gate.sh", "no-runner.sh", "release-run-verdict.sh", "squash-subject.sh")) {
            Files.copy(Path.of("..", "scripts", name), scripts.resolve(name),
                    java.nio.file.StandardCopyOption.COPY_ATTRIBUTES);
        }
        script(bin.resolve("sleep"), "echo \"$1\" >> \"$SCENE/slept\"");
        script(bin.resolve("no-ssh"), "echo 'this test does not reach a network' >&2; exit 1");
        // a run is "red" until it has been run again as often as the scene says; each re-run is
        // seen running for one look first, as GitHub shows it
        script(bin.resolve("gh"), """
                echo "$*" >> "$SCENE/asked"
                n() { cat "$SCENE/$1" 2>/dev/null || echo 0; }
                # shown <run>: red, running or green
                shown() {
                  if [ -e "$SCENE/running-$1" ]; then rm "$SCENE/running-$1"; echo running
                  elif [ "$(n "again-$1")" -lt "$(n "red-$1")" ]; then echo red
                  else echo green; fi
                }
                case "$1 $2" in
                  "pr checks")
                    printf 'build (ubuntu)\\tpass\\t1m\\thttps://github.com/o/r/actions/runs/77/job/770\\n'
                    if [ "$(n first-job)" -gt 0 ]; then exit; fi
                    [ -e "$SCENE/service" ] && printf 'a service\\tfail\\t1m\\thttps://service.example/x\\n'
                    if [ "$(n again-77)" -gt 0 ] && [ "$(n gone)" -gt 0 ]; then echo $(( $(n gone) - 1 )) > "$SCENE/gone"; exit; fi
                    case $(shown 77) in
                      red) printf 'build (macos)\\tfail\\t15m\\thttps://github.com/o/r/actions/runs/77/job/771\\n'; exit 1;;
                      running) printf 'build (macos)\\tpending\\t0\\thttps://github.com/o/r/actions/runs/77/job/771\\n'; exit 8;;
                      *) printf 'build (macos)\\tpass\\t9m\\thttps://github.com/o/r/actions/runs/77/job/771\\n';;
                    esac;;
                  "pr view")
                    case "$*" in
                      *title*) echo "v9.9.9: a headline";;
                      *state*) echo MERGED;;
                      *mergeCommit*) git -C "$REPO" rev-parse HEAD;;
                      *headRefOid*) git -C "$REPO" rev-parse "$(cat "$SCENE/head")";;
                    esac;;
                  "pr merge") n first-job > "$SCENE/merged-at"; echo merged > "$SCENE/merged";;
                  "run view")
                    if [[ "$*" == *"json status,conclusion"* ]] && [ "$(n first-job)" -gt 0 ]; then
                      echo $(( $(n first-job) - 1 )) > "$SCENE/first-job"; echo in_progress:; exit; fi
                    [[ "$*" == *"json status,conclusion"* ]] && {
                      [ "$(n gone)" -gt 0 ] && echo in_progress: || case $(shown "$3") in
                        red) echo completed:failure;; running) echo in_progress:;; *) echo completed:success;; esac; exit; }
                    [[ "$*" == *"json status"* ]] && { [ -e "$SCENE/running-$3" ] && echo in_progress || echo completed; exit; }
                    [ -e "$SCENE/mute" ] && exit 1
                    cat "$SCENE/jobs-$3";;
                  "run rerun") [ -e "$SCENE/by-hand" ] && { rm "$SCENE/by-hand"; : > "$SCENE/running-$3"; echo $(( $(n "again-$3") + 1 )) > "$SCENE/again-$3"; echo "already running" >&2; exit 1; }
                    [ -e "$SCENE/refused" ] && exit 1
                    [ -e "$SCENE/red-later" ] && echo 'Process completed with exit code 1.' > "$SCENE/said-771"
                    echo $(( $(n "again-$3") + 1 )) > "$SCENE/again-$3"; : > "$SCENE/running-$3";;
                  "run list")
                    [[ "$*" == *"--branch main"* ]] && case $(shown 99) in
                      red) echo completed:cancelled:99; exit;;
                      running) echo in_progress::99; exit;;
                      *) echo completed:success:99; exit;;
                    esac
                    case $(shown 88) in
                      red) echo completed:failure:88;;
                      running) echo in_progress::88;;
                      *) echo completed:success:88; echo 21 > "$SCENE/assets";;
                    esac;;
                  "release view") n assets;;
                  "api repos/{owner}/{repo}/check-runs/"*) f=${2#*check-runs/}; cat "$SCENE/said-${f%%/*}";;
                  "workflow run") ;;
                  *) echo "the test's gh does not know: $*" >&2; exit 1;;
                esac
                """);
        Files.writeString(repo.resolve("CHANGELOG.md"), "## [9.9.9] - 2026-12-28\n");
        git(dir, "init", "-q", "--bare", origin.toString());
        git(repo, "init", "-q", "-b", "main");
        git(repo, "add", "-A");
        git(repo, "commit", "-q", "-m", "one");
        git(repo, "remote", "add", "origin", origin.toString());
        git(repo, "push", "-q", "origin", "main");
        Files.writeString(state.resolve("head"), "HEAD");
        red(99, 0, "991 build (macos)");
        said(991, NO_MACHINE, CAPACITY);
        red(77, 0, "771 build (macos)");
        red(88, 0, "881 macos");
        said(771, NO_MACHINE, CAPACITY);
        said(881, NO_MACHINE, CAPACITY);
    }

    @Test
    @DisplayName("no machine twice, then green: the gate runs the failed jobs again, waits longer the second time, and ships")
    void noMachineThenGreen() throws Exception {
        red(77, 2, "771 build (macos)");
        Ran ran = gate();
        assertThat(ran.out()).contains("no machine for run 77; running it again, 1 of 4, in 0 minutes",
                "no machine for run 77; running it again, 2 of 4, in 5 minutes", "tagged v9.9.9", "RELEASE-COMPLETE");
        assertThat(ran.exit()).isZero();
        assertThat(ran.reruns()).containsExactly("run rerun 77 --failed", "run rerun 77 --failed");
        assertThat(ran.longWaits()).containsExactly("300");
        assertThat(git(origin, "tag")).as("the tag is where the gate pushes to").isEqualTo("v9.9.9");
    }

    @Test
    @DisplayName("between two jobs of a run the list is one pass and nothing else: the gate waits for the run's own word")
    void betweenTwoJobs() throws Exception {
        Files.writeString(state.resolve("first-job"), "3\n");
        Ran ran = gate();
        assertThat(ran.exit()).as(ran.out()).isZero();
        assertThat(ran.out().substring(0, ran.out().indexOf("merged"))).contains("checks: pass");
        assertThat(Files.readString(state.resolve("first-job"))).as("it waited").isEqualTo("0\n");
        assertThat(lines("merged-at")).as("the builds were made and done when it merged").containsExactly("0");
    }

    @Test
    @DisplayName("a run somebody started again while the gate waited is running, and the gate goes on; a refusal of any other kind stops it")
    void startedAgainByHand() throws Exception {
        red(77, 1, "771 build (macos)");
        Files.writeString(state.resolve("by-hand"), "");
        Ran ran = gate();
        assertThat(ran.out()).contains("run 77 is running already", "tagged v9.9.9").doesNotContain("RERUN-REFUSED");
        assertThat(ran.exit()).isZero();

        git(repo, "tag", "-d", "v9.9.9");
        git(origin, "tag", "-d", "v9.9.9");
        Files.delete(state.resolve("merged"));
        Files.delete(state.resolve("again-77"));
        Files.writeString(state.resolve("refused"), "");
        ran = gate();
        assertThat(ran.out()).contains("RERUN-REFUSED: 77");
        assertThat(ran.exit()).isEqualTo(1);
        assertThat(state.resolve("merged")).doesNotExist();
    }

    @Test
    @DisplayName("no machine five times: the gate gives up by that name, after four tries, and merges nothing")
    void noMachineFiveTimes() throws Exception {
        red(77, 99, "771 build (macos)");
        Ran ran = gate();
        assertThat(ran.out()).contains("NO-RUNNER: GitHub had no machine, five times; nothing failed")
                .doesNotContain("CHECKS-FAILED");
        assertThat(ran.exit()).isEqualTo(3);
        assertThat(ran.reruns()).hasSize(4);
        assertThat(ran.longWaits()).isEqualTo(WAITS);
        assertThat(state.resolve("merged")).doesNotExist();
        assertThat(git(origin, "tag")).isEmpty();
    }

    @Test
    @DisplayName("a real failure stops the gate at once: a red test, a job a person cancelled, one of each kind, and an answer nobody could read")
    void aRealFailure() throws Exception {
        red(77, 1, "771 build (macos)");
        for (String said : List.of("Process completed with exit code 1.", "The operation was canceled.",
                "log: " + NO_MACHINE, CAPACITY, "")) {
            said(771, said);
            stopped(said);
        }
        said(771, NO_MACHINE);
        said(770, "Process completed with exit code 1.");
        red(77, 1, "771 build (macos)\n770 build (ubuntu)");
        stopped("a machine missing beside a red test");
        red(77, 1, "");
        stopped("no job says why");
        red(77, 1, "771 build (macos)");
        Files.writeString(state.resolve("mute"), "");
        stopped("GitHub does not answer");
    }

    @Test
    @DisplayName("a lane that was run again and is off the list for a while is not taken for green: the gate waits for the run's own word, and stops when it comes back red")
    void aLaneThatIsNotListed() throws Exception {
        red(77, 1, "771 build (macos)");
        Files.writeString(state.resolve("gone"), "14\n"); // longer than the ten looks for the new run
        Ran ran = gate();
        assertThat(ran.out()).contains("tagged v9.9.9");
        assertThat(Files.readString(state.resolve("gone"))).as("it waited").isEqualTo("0\n");

        git(repo, "tag", "-d", "v9.9.9");
        git(origin, "tag", "-d", "v9.9.9");
        Files.delete(state.resolve("merged"));
        Files.delete(state.resolve("again-77"));
        red(77, 2, "771 build (macos)");
        Files.writeString(state.resolve("gone"), "14\n");
        Files.writeString(state.resolve("red-later"), "");
        ran = gate();
        assertThat(ran.out()).contains("CHECKS-FAILED").doesNotContain("merged");
        assertThat(state.resolve("merged")).doesNotExist();
    }

    @Test
    @DisplayName("a red check that is no Actions run stops the gate, also beside a lane that had no machine")
    void aServiceThatIsRed() throws Exception {
        red(77, 1, "771 build (macos)");
        Files.writeString(state.resolve("service"), "");
        stopped("a service's own check");
    }

    private void stopped(String why) throws Exception {
        Ran ran = gate();
        assertThat(ran.out()).as(why).contains("CHECKS-FAILED: fail pass").doesNotContain("no machine for run");
        assertThat(ran.exit()).as(why).isEqualTo(1);
        assertThat(ran.reruns()).as(why).isEmpty();
        assertThat(state.resolve("merged")).as(why).doesNotExist();
    }

    @Test
    @DisplayName("a release run with no machine is run again until it has one, and that is not the one re-run a failure gets")
    void aReleaseWithNoMachine() throws Exception {
        red(88, 3, "881 macos");
        Ran ran = gate();
        assertThat(ran.out()).contains("no machine for release run 88; running it again, 3 of 4, in 10 minutes",
                "RELEASE-COMPLETE: 21 assets");
        assertThat(ran.exit()).isZero();
        assertThat(ran.reruns()).hasSize(3);
        assertThat(ran.longWaits()).containsExactly("300", "600");
    }

    @Test
    @DisplayName("a release run with no machine five times stops by that name; one that failed twice stops as it always did")
    void aReleaseThatStops() throws Exception {
        red(88, 99, "881 macos");
        Ran ran = gate();
        assertThat(ran.out()).contains("NO-RUNNER: GitHub had no machine for release run 88, five times");
        assertThat(ran.exit()).isEqualTo(3);
        assertThat(ran.reruns()).hasSize(4);

        git(repo, "tag", "-d", "v9.9.9");
        git(origin, "tag", "-d", "v9.9.9");
        said(881, "Error saving asset");
        Files.deleteIfExists(state.resolve("again-88"));
        ran = gate();
        assertThat(ran.out()).contains("finished failure; re-running its failed jobs once",
                "RELEASE-RUN-FAILED: 88 failed again after one re-run");
        assertThat(ran.exit()).isEqualTo(1);
        assertThat(ran.reruns()).hasSize(1);
    }

    @Test
    @DisplayName("main's own run is waited for the same way when main has moved: run again without a machine, stopped at a failure")
    void mainWithNoMachine() throws Exception {
        Files.writeString(repo.resolve("other.txt"), "somebody else's change\n");
        git(repo, "add", "-A");
        git(repo, "commit", "-q", "-m", "two");
        git(repo, "push", "-q", "origin", "main");
        Files.writeString(state.resolve("head"), "HEAD~1");
        red(99, 1, "991 build (macos)");
        said(991, "Process completed with exit code 1.");
        Ran ran = gate();
        assertThat(ran.out()).contains("MAIN-RED: completed:cancelled").doesNotContain("no machine for main");
        assertThat(ran.exit()).isEqualTo(1);
        assertThat(git(origin, "tag")).isEmpty();

        said(991, NO_MACHINE, CAPACITY);
        red(99, 2, "991 build (macos)");
        ran = gate();
        assertThat(ran.out()).contains("no machine for main's run 99; running it again, 2 of 4, in 5 minutes",
                "main-green", "tagged v9.9.9");
        assertThat(ran.exit()).isZero();
        assertThat(ran.reruns()).containsExactly("run rerun 99 --failed", "run rerun 99 --failed");

        git(repo, "tag", "-d", "v9.9.9");
        git(origin, "tag", "-d", "v9.9.9");
        red(99, 99, "991 build (macos)");
        Files.deleteIfExists(state.resolve("again-99"));
        ran = gate();
        assertThat(ran.out()).contains("NO-RUNNER: GitHub had no machine for main, five times");
        assertThat(ran.exit()).isEqualTo(3);
        assertThat(ran.longWaits()).isEqualTo(WAITS);
        assertThat(git(origin, "tag")).isEmpty();
    }

    private record Ran(int exit, String out, List<String> reruns, List<String> longWaits) {
    }

    private Ran gate() throws Exception {
        Files.deleteIfExists(state.resolve("asked"));
        Files.deleteIfExists(state.resolve("slept"));
        Path log = dir.resolve("gate.log");
        ProcessBuilder pb = new ProcessBuilder("bash", repo.resolve("scripts/ship-gate.sh").toString(), "9", "v9.9.9")
                .directory(dir.toFile()).redirectErrorStream(true).redirectOutput(log.toFile());
        environment(pb.environment());
        Process p = pb.start();
        try {
            assertThat(p.waitFor(60, TimeUnit.SECONDS)).as("the gate ends:%n%s", tail(log)).isTrue();
        } finally {
            p.destroyForcibly();
        }
        return new Ran(p.exitValue(), Files.readString(log),
                lines("asked").stream().filter(l -> l.startsWith("run rerun")).toList(),
                lines("slept").stream().filter(l -> Integer.parseInt(l) >= 300).toList());
    }

    private static String tail(Path log) throws IOException {
        String all = Files.readString(log);
        return all.substring(Math.max(0, all.length() - 600));
    }

    private void environment(Map<String, String> env) {
        String bin = dir.resolve("bin").toString();
        env.clear();
        env.putAll(Map.of("PATH", bin + ":/usr/bin:/bin", "HOME", dir.toString(), "SCENE", state.toString(),
                "REPO", repo.toString(), "GIT_SSH_COMMAND", bin + "/no-ssh", "GIT_CONFIG_NOSYSTEM", "1",
                "GIT_TERMINAL_PROMPT", "0"));
        env.putAll(Map.of("GIT_CONFIG_COUNT", "3",
                "GIT_CONFIG_KEY_0", "url." + origin + ".insteadOf", "GIT_CONFIG_VALUE_0", "ssh-bypass:NMOX/NMOX-Studio.git",
                "GIT_CONFIG_KEY_1", "user.name", "GIT_CONFIG_VALUE_1", "test",
                "GIT_CONFIG_KEY_2", "user.email", "GIT_CONFIG_VALUE_2", "test@example.invalid"));
    }

    private List<String> lines(String file) throws IOException {
        Path f = state.resolve(file);
        return Files.exists(f) ? Files.readAllLines(f) : List.of();
    }

    /** The run reads red until it was run again this often; {@code jobs} are the ones that did not succeed. */
    private void red(int run, int times, String jobs) throws IOException {
        Files.writeString(state.resolve("red-" + run), times + "\n");
        Files.writeString(state.resolve("jobs-" + run), jobs.isEmpty() ? "" : jobs + "\n");
    }

    private void said(int job, String... annotations) throws IOException {
        Files.writeString(state.resolve("said-" + job), String.join("\n", annotations) + "\n");
    }

    private static void script(Path file, String body) throws IOException {
        Files.writeString(file, "#!/bin/bash\n" + body + "\n");
        assertThat(file.toFile().setExecutable(true)).isTrue();
    }

    private String git(Path in, String... args) throws Exception {
        List<String> argv = new java.util.ArrayList<>(List.of("git"));
        argv.addAll(List.of(args));
        ProcessBuilder pb = new ProcessBuilder(argv).directory(in.toFile()).redirectErrorStream(true);
        environment(pb.environment());
        Process p = pb.start();
        String out = new String(p.getInputStream().readAllBytes(), java.nio.charset.StandardCharsets.UTF_8).trim();
        assertThat(p.waitFor()).as("git %s: %s", String.join(" ", args), out).isZero();
        return out;
    }
}
