package org.nmox.studio.application;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.DisabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.api.io.TempDir;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The in-repo pipeline scripts parse, and the ship half refuses to run
 * without its four arguments — the scratchpad era's silent failures
 * (a masked rebase exit, a title spliced into a script, no PR and no
 * error) are exactly what a script with usage checks refuses to repeat.
 */
@DisabledOnOs(value = OS.WINDOWS,
        disabledReason = "LAW_DOES_NOT_APPLY: the script is one of ours, and no Windows machine runs it")
class ShipScriptsGateTest {

    private static final Path SCRIPTS = Path.of("..", "scripts");

    @Test
    @DisplayName("every shell script in scripts/ parses (bash -n)")
    void everyScriptParses() throws Exception {
        try (Stream<Path> walk = Files.list(SCRIPTS)) {
            List<Path> scripts = walk.filter(p -> p.toString().endsWith(".sh")).sorted().toList();
            assertThat(scripts).isNotEmpty();
            for (Path s : scripts) {
                assertThat(run("bash", "-n", s.toString())).as("%s must parse", s.getFileName()).isZero();
            }
        }
    }

    @Test
    @DisplayName("Both pipeline scripts set pipefail — a `cmd | tail` must fail when cmd fails (v2.69.1 review)")
    void pipelineScriptsFailOnPipes() throws Exception {
        for (String name : List.of("ship-branch.sh", "post-ship.sh", "update-gauntlet.sh")) {
            assertThat(Files.readString(SCRIPTS.resolve(name)))
                    .as("%s must set pipefail: its pushes and reinstalls run through `| tail`", name)
                    .contains("set -o pipefail");
        }
    }

    @Test
    @DisplayName("update-gauntlet.sh keeps the laws its rehearsals paid for (v2.69.3): no --refresh on the fresh userdir, TERM after the tracking wait, the last=\"true\" poll, the installed-version proof")
    void gauntletKeepsItsLaws() throws Exception {
        String s = Files.readString(SCRIPTS.resolve("update-gauntlet.sh"));
        assertThat(s.lines().filter(l -> l.contains("--update-all")).filter(l -> !l.stripLeading().startsWith("#")))
                .as("the headless --update-all CLI loops either way; --refresh multiplied it to 386 iterations — the fresh userdir fetches its own catalog")
                .isNotEmpty().allSatisfy(l -> assertThat(l).doesNotContain("--refresh"));
        assertThat(s).as("the update JVM never exits on its own — it is TERMed after update_tracking moves").contains("kill -TERM \"$UPD\"");
        assertThat(s).as("update_tracking keeps a history: only the last=\"true\" entry says what is installed").contains("last=\"true\"");
        assertThat(s).as("the version proven is the one that installed, read from the cluster after the update").contains("-> installed $LATEST");
        // v2.113.0: the tracking line used to NARRATE ("1 expected; more =
        // the updater looped") and its own numbers contradicted the PASS
        // beside it — a history file never holds one entry, and the loop is
        // documented behaviour six lines up. It checks something now: the
        // entry the platform actually reads must agree with the jars.
        assertThat(s)
                .as("last=\"true\" is what the platform reads; it must agree with the installed jars, "
                        + "and a harness line that only narrates cannot fail when they disagree")
                .contains("GAUNTLET-FAIL: last=");
        // v2.175.0: the TERM can land mid-write, leaving a module backed up and not
        // written back — the boot proof then reports 10 of 11 and blames the release
        // for the harness's timing. An interrupted pass is finished, not judged.
        assertThat(s)
                .as("a half-written cluster is completed before the boot proof reads it")
                .contains("letting the pass finish");
        assertThat(s)
                .as("and if it still is not whole, the harness says THAT, not that the boot failed")
                .contains("GAUNTLET-FAIL: the updater left");
        assertThat(s.lines().filter(l -> l.contains("1 expected")))
                .as("the retired label: a history file leaves TWO entries for a clean single update, "
                        + "so calling one expected made every healthy run read as suspicious")
                .isEmpty();
    }

    @Test
    @DisplayName("CI runs the gauntlet after every Release under xvfb (v2.69.5) — the script, not a copy of it")
    void ciRunsTheGauntlet() throws Exception {
        String wf = Files.readString(SCRIPTS.resolve("../.github/workflows/update-gauntlet.yml"));
        assertThat(wf).as("triggered by the Release workflow's completion, when the assets and catalog are live")
                .contains("workflow_run").contains("workflows: [\"Release\"]");
        assertThat(wf).as("the What's New hook needs a display: xvfb-run in front of the ONE script")
                .contains("xvfb-run -a scripts/update-gauntlet.sh");
        // package B3b: the window and its restart, on each system, and the oldest release that can still update
        assertThat(wf).as("the older release is installed by its own installer and updates itself from its window, everywhere")
                .contains("os: [windows-latest, ubuntu-latest, macos-latest]").contains("scripts/install-release.sh \"$FROM\"");
        assertThat(wf.split("from: \\$\\{\\{ fromJSON\\(needs\\.from\\.outputs\\.tags\\) }}", -1)).as("both jobs start from every tag").hasSize(3);
        assertThat(wf).as("v2.35.0 moved the platform: it is the oldest an update can start from, and the user guide says so")
                .contains("TAGS=\"[\\\"$FROM\\\",\\\"v2.35.0\\\"]\"");
        assertThat(Files.readString(SCRIPTS.resolve("../docs/user-guide.md")).replaceAll("\\s+", " "))
                .contains("An install older than 2.35.0 cannot update in-app at all");
    }

    @Test
    @DisplayName("install-release.sh installs on a runner only: anywhere else it says so and touches nothing")
    void onlyARunnerIsInstalledOn(@TempDir Path tmp) throws Exception {
        // tried: beside a gh that fetches nothing, says that it was called, and stops the script there
        Path tools = Files.createDirectory(tmp.resolve("tools"));
        Path called = tmp.resolve("called");
        Path gh = Files.writeString(tools.resolve("gh"), "#!/bin/sh\necho x > '" + called.toString().replace('\\', '/') + "'\nexit 1\n");
        gh.toFile().setExecutable(true);
        Path work = tmp.resolve("work");
        ProcessBuilder pb = new ProcessBuilder("bash", SCRIPTS.resolve("install-release.sh").toString(), "v3.24.1", work.toString());
        pb.environment().remove("GITHUB_ACTIONS");
        pb.environment().put("PATH", tools + java.io.File.pathSeparator + System.getenv("PATH"));
        Process p = pb.redirectErrorStream(true).start();
        String said = new String(p.getInputStream().readAllBytes(), java.nio.charset.StandardCharsets.UTF_8);
        assertThat(p.waitFor()).as(said).isEqualTo(2);
        assertThat(said).contains("it is for a runner");
        assertThat(called).as("nothing was fetched").doesNotExist();
        assertThat(work).doesNotExist();
    }

    @Test
    @DisplayName("update-gauntlet.sh refuses to run without a from-tag")
    void gauntletDemandsItsTag() throws Exception {
        assertThat(run("bash", SCRIPTS.resolve("update-gauntlet.sh").toString()))
                .as("no from-tag → non-zero, never a silent run").isNotZero();
    }

    @Test
    @DisplayName("post-ship.sh detaches the worktree that still holds the merged branch before deleting it (v2.71.0)")
    void postShipDetachesTheHoldingWorktree() throws Exception {
        String src = java.nio.file.Files.readString(SCRIPTS.resolve("post-ship.sh"));
        int holder = src.indexOf("git worktree list --porcelain");
        int detach = src.indexOf("checkout -q --detach");
        int delete = src.indexOf("git branch -D \"$BRANCH\"");
        assertThat(holder).as("the holder is found from the worktree list").isPositive();
        assertThat(detach).as("… detached").isGreaterThan(holder);
        assertThat(delete).as("… before the branch is deleted").isGreaterThan(detach);
    }

    // v2.174.0: the gate used to read only the asset COUNT while it waited,
    // which cannot tell a slow upload from a dead one — so when GitHub's own
    // release step failed (v2.173.0, four times), the gate sat out its whole
    // 90-minute timer on a run that had already finished, leaving a 16-asset
    // draft and the homebrew job skipped behind it. The decision moved into
    // its own pure script so it can be RUN rather than read; the two proofs
    // are the v1.321.0 pair — the seam decides correctly, and the gate calls it.
    @Test
    @DisplayName("release-run-verdict.sh: a finished-red release run is re-run once, then fails by name — and a stale read never aborts a healthy one")
    void releaseRunVerdictDecides() throws Exception {
        assertThat(verdict("21", "completed:failure:1", "0", "0"))
                .as("the files do not outrank the run: what failed after them is the cask (ledger 162)")
                .isEqualTo("rerun");
        assertThat(verdict("21", "completed:success:1", "0", "0")).isEqualTo("complete");
        assertThat(verdict("21", "in_progress::1", "0", "0")).as("the files are there, the cask is not").isEqualTo("wait");
        assertThat(verdict("21", "in_progress::1", "1", "1")).as("the re-run of a red cask").isEqualTo("wait");
        assertThat(verdict("21", "", "0", "0")).as("GitHub did not say").isEqualTo("wait");
        assertThat(verdict("21", "completed:failure:1", "1", "1")).isEqualTo("fail");
        assertThat(verdict("16", "completed:failure:1", "0", "0"))
                .as("finished red, not yet re-run → re-run its failed jobs").isEqualTo("rerun");
        assertThat(verdict("16", "completed:failure:1", "1", "1"))
                .as("red AGAIN after its one re-run, and that re-run was seen running → stop by name")
                .isEqualTo("fail");
        assertThat(verdict("16", "completed:failure:1", "1", "0"))
                .as("re-run issued but not yet seen running: `completed` here is the stale pre-re-run read, "
                        + "and aborting on it would kill a healthy release")
                .isEqualTo("wait");
        assertThat(verdict("16", "in_progress::1", "0", "0")).as("still running → wait").isEqualTo("wait");
        assertThat(verdict("16", "completed:success:1", "0", "0"))
                .as("green but short of 21: the uploads are still landing → wait").isEqualTo("wait");
        assertThat(verdict("0", "", "0", "0")).as("no run registered yet → wait").isEqualTo("wait");
        // 3.24.0: a run GitHub had no machine for has its own four re-runs, beside the one a failure gets
        assertThat(verdict("16", "completed:failure:1", "0", "0", "no-runner", "0")).isEqualTo("again");
        assertThat(verdict("16", "completed:failure:1", "1", "1", "no-runner", "3")).isEqualTo("again");
        assertThat(verdict("16", "completed:failure:1", "0", "0", "no-runner", "1"))
                .as("run again and not yet seen running: the stale read, here too").isEqualTo("wait");
        assertThat(verdict("16", "completed:failure:1", "0", "0", "failed", "1"))
                .as("whatever the stale read says it was").isEqualTo("wait");
        assertThat(verdict("16", "completed:failure:1", "0", "1", "no-runner", "4")).isEqualTo("no-runner");
        assertThat(verdict("16", "completed:failure:1", "0", "1", "failed", "2"))
                .as("a failure after two waits for a machine still has its one re-run").isEqualTo("rerun");
        assertThat(verdict("16", "completed:failure:1", "1", "1", "unread", "0")).isEqualTo("fail");
        assertThat(verdict("21", "completed:failure:1", "0", "1", "no-runner", "4")).isEqualTo("no-runner");
        assertThat(run("bash", SCRIPTS.resolve("release-run-verdict.sh").toString()))
                .as("no arguments → non-zero, never a silent verdict").isNotZero();
    }

    @Test
    @DisplayName("ship-gate.sh acts on that verdict — it calls the script and carries out all three of its non-wait words")
    void shipGateActsOnTheVerdict() throws Exception {
        String s = Files.readString(SCRIPTS.resolve("ship-gate.sh"));
        assertThat(s).as("the gate asks the seam rather than re-deciding inline")
                .contains("\"$HERE/release-run-verdict.sh\"");
        assertThat(s).as("complete → the existing happy exit").contains("RELEASE-COMPLETE: 21 assets");
        assertThat(s).as("rerun → GitHub's own re-run-failed-jobs, which also revives the skipped homebrew job")
                .contains("gh run rerun").contains("--failed");
        assertThat(s).as("fail → a named refusal, not a silent 90-minute wait").contains("RELEASE-RUN-FAILED");
    }

    @Test
    @DisplayName("a release's squash commit is named by its pull request: the title and the number, never a working note (v3.5.9)")
    void squashSubjectIsThePullRequestsTitle() throws Exception {
        assertThat(subject("v3.5.9: a headline; with `marks` and $HOME", "843"))
                .as("the title verbatim, nothing expanded, and the number GitHub's own default appends")
                .isEqualTo("v3.5.9: a headline; with `marks` and $HOME (#843)");
        String script = SCRIPTS.resolve("squash-subject.sh").toString();
        assertThat(run("bash", script, "wip: maven-clean-plugin 3.5.0", "842"))
                .as("the subject v3.5.8 reached main with is refused before a merge").isEqualTo(3);
        assertThat(run("bash", script, "WIP docs", "842")).isEqualTo(3);
        assertThat(run("bash", script, "", "842")).as("an unreadable title is not a subject").isEqualTo(2);
        assertThat(run("bash", script, "v3.5.9: a headline", "84x")).as("a number that is not one").isEqualTo(2);
        assertThat(run("bash", script, "v3.5.9: a headline")).isEqualTo(2);
        assertThat(run("bash", script, "wipe the cache on aim", "9"))
                .as("a word that only begins with those letters is a title like any other").isZero();
        // 3.5.13, a review's find: the note in its other spellings walked through
        assertThat(run("bash", script, "wip", "9")).as("the bare word").isEqualTo(3);
        assertThat(run("bash", script, "Wip: half of it", "9")).as("any case").isEqualTo(3);
        assertThat(run("bash", script, "[wip] half of it", "9")).as("the bracketed form").isEqualTo(3);
        assertThat(run("bash", script, "[WIP] half of it", "9")).isEqualTo(3);
    }

    @Test
    @DisplayName("ship-gate.sh merges only after its checks loop ENDED on a pass, and reads the merge back (3.5.13)")
    void shipGateNeverFallsThroughToTheMerge() throws Exception {
        List<String> code = Files.readString(SCRIPTS.resolve("ship-gate.sh")).lines()
                .filter(l -> !l.stripLeading().startsWith("#")).toList();
        int merge = indexOfLine(code, "gh pr merge");
        int raised = indexOfLine(code, "GREEN=1; break;");
        int refused = indexOfLine(code, "[ \"$GREEN\" = 1 ] || {");
        assertThat(raised).as("the flag is raised where the checks read as passed").isPositive();
        assertThat(code.get(raised)).contains("*pass*").contains("!= *pending*");
        assertThat(code.stream().filter(l -> l.contains("GREEN=1")).count())
                .as("and nowhere else").isEqualTo(1);
        assertThat(refused).as("a loop that ran out is refused by name").isGreaterThan(raised);
        assertThat(code.get(refused)).contains("CHECKS-TIMEOUT").contains("exit 1");
        assertThat(refused).as("before the merge").isLessThan(merge);
        int readBack = indexOfLine(code, "[ \"$MERGED\" = MERGED ] || {");
        assertThat(readBack).as("the merge is read back, not assumed from a pipe's exit").isGreaterThan(merge);
        assertThat(code.get(readBack)).contains("MERGE-FAILED").contains("exit 1");
        assertThat(readBack).as("before anything is fetched or tagged")
                .isLessThan(indexOfLine(code, "mergeCommit.oid"));
    }

    /**
     * 3.13.2: {@code gh pr create} printed the new pull request's URL and
     * then hint lines, {@code | tail -1} took a hint for the answer, and
     * ship-branch.sh said NO-PR about a pull request that existed. The
     * script's own extraction line is run here against gh's answers.
     */
    @Test
    @DisplayName("ship-branch.sh finds the pull request's URL anywhere in gh's answer, and none where gh gave none")
    void shipBranchReadsGhsWholeAnswer() throws Exception {
        List<String> code = Files.readString(SCRIPTS.resolve("ship-branch.sh")).lines()
                .filter(l -> !l.stripLeading().startsWith("#")).toList();
        int create = indexOfLine(code, "gh pr create");
        assertThat(create).isPositive();
        assertThat(code.get(create)).as("gh's whole answer is kept").startsWith("OUT=$(").doesNotContain("| tail");
        String extract = code.get(indexOfLine(code, "URL=$("));
        assertThat(extract).contains("\"$OUT\"");

        String withHints = "https://github.com/NMOX/NMOX-Studio/pull/867\n"
                + "hint: if you need to wait for this pull request, use this instead of polling:\n"
                + "  - See `gh event listen --help` for other event types.";
        assertThat(extracted(extract, withHints)).isEqualTo("https://github.com/NMOX/NMOX-Studio/pull/867");
        assertThat(extracted(extract, "Warning: 3 uncommitted changes\n"
                + "https://github.com/NMOX/NMOX-Studio/pull/12\n")).isEqualTo("https://github.com/NMOX/NMOX-Studio/pull/12");
        assertThat(extracted(extract, "pull request create failed: GraphQL: No commits between main and x"))
                .as("no URL, no pull request").isEmpty();
        assertThat(code.get(indexOfLine(code, "echo NO-PR"))).as("the refusal carries gh's own words")
                .contains("\"$OUT\"").contains("exit 1");
    }

    /** Runs the script's URL line with {@code OUT} set, and answers what it put in {@code URL}. */
    private static String extracted(String urlLine, String ghAnswer) throws Exception {
        ProcessBuilder pb = new ProcessBuilder("bash", "-c", urlLine + "\nprintf '%s' \"$URL\"");
        pb.environment().put("OUT", ghAnswer);
        pb.redirectErrorStream(true);
        Process p = pb.start();
        String out = new String(p.getInputStream().readAllBytes(), java.nio.charset.StandardCharsets.UTF_8);
        assertThat(p.waitFor(20, TimeUnit.SECONDS)).isTrue();
        return out;
    }

    private static int indexOfLine(List<String> code, String fragment) {
        for (int i = 0; i < code.size(); i++) {
            if (code.get(i).contains(fragment)) {
                return i;
            }
        }
        return -1;
    }

    @Test
    @DisplayName("ship-gate.sh states the squash subject itself — GitHub's default names a one-commit request after its commit")
    void shipGateNamesTheSquashItself() throws Exception {
        List<String> code = Files.readString(SCRIPTS.resolve("ship-gate.sh")).lines()
                .filter(l -> !l.stripLeading().startsWith("#")).toList();
        List<String> merges = code.stream().filter(l -> l.contains("gh pr merge")).toList();
        assertThat(merges).as("one merge, and it is the one that carries the subject").hasSize(1);
        assertThat(merges.get(0)).contains("--squash").contains("--subject \"$SUBJECT\"");
        List<String> decided = code.stream().filter(l -> l.stripLeading().startsWith("SUBJECT=")).toList();
        assertThat(decided).as("the subject is decided in one place").hasSize(1);
        assertThat(decided.get(0)).as("by the script that can be run, beside this copy of the gate")
                .contains("\"$HERE/squash-subject.sh\" \"$PRTITLE\" \"$PR\"")
                .as("and a refusal stops the gate before the merge").contains("|| {").contains("exit 1");
        assertThat(code.indexOf(decided.get(0))).isLessThan(code.indexOf(merges.get(0)));
        assertThat(code).as("the gate's own directory is read before it changes directory")
                .anySatisfy(l -> assertThat(l).startsWith("HERE=$(cd \"$(dirname \"$0\")\" && pwd)"));
        assertThat(code.indexOf("HERE=$(cd \"$(dirname \"$0\")\" && pwd)"))
                .isLessThan(indexOfLine(code, "ROOT=$(git -C \"$HERE\" rev-parse --show-toplevel) && cd \"$ROOT\" || {"));
    }

    @Test
    @DisplayName("no script holds one person's path: each finds the repository it is in (3.24.0)")
    void noScriptHoldsOnePersonsPath() throws Exception {
        try (Stream<Path> walk = Files.list(SCRIPTS)) {
            for (Path script : walk.filter(p -> p.toString().endsWith(".sh")).toList()) {
                assertThat(Files.readString(script).lines().filter(l -> l.matches(".*(/Users/|/home/)[a-z]+/.*")))
                        .as("%s", script.getFileName()).isEmpty();
            }
        }
    }

    @Test
    @DisplayName("post-ship.sh refuses to run without a tag")
    void postShipDemandsItsTag() throws Exception {
        assertThat(run("bash", SCRIPTS.resolve("post-ship.sh").toString()))
                .as("no tag → non-zero, never a silent run").isNotZero();
    }

    @Test
    @DisplayName("ship-branch.sh refuses to run without its four arguments and says the usage")
    void shipBranchDemandsItsArguments() throws Exception {
        assertThat(run("bash", SCRIPTS.resolve("ship-branch.sh").toString()))
                .as("no arguments → a non-zero exit, never a silent run").isNotZero();
        assertThat(run("bash", SCRIPTS.resolve("ship-branch.sh").toString(), "b", "sha", "title", "/nonexistent/body.md"))
                .as("a missing body file is refused before any git command").isEqualTo(2);
    }

    /** The verdict script's one word, for the arguments given. */
    private static String verdict(String... args) throws IOException, InterruptedException {
        Path out = Path.of(System.getProperty("java.io.tmpdir"), "release-run-verdict.out");
        String[] argv = new String[args.length + 2];
        argv[0] = "bash";
        argv[1] = SCRIPTS.resolve("release-run-verdict.sh").toString();
        System.arraycopy(args, 0, argv, 2, args.length);
        Process p = new ProcessBuilder(argv).redirectErrorStream(true).redirectOutput(out.toFile()).start();
        assertThat(p.waitFor(30, TimeUnit.SECONDS)).as("the verdict is a pure function — it exits at once").isTrue();
        return Files.readString(out).trim();
    }

    /** The squash subject the script prints for a title and a number. */
    private static String subject(String title, String pr) throws IOException, InterruptedException {
        Path out = Path.of(System.getProperty("java.io.tmpdir"), "squash-subject.out");
        Process p = new ProcessBuilder("bash", SCRIPTS.resolve("squash-subject.sh").toString(), title, pr)
                .redirectErrorStream(true).redirectOutput(out.toFile()).start();
        assertThat(p.waitFor(30, TimeUnit.SECONDS)).as("a pure function — it exits at once").isTrue();
        assertThat(p.exitValue()).isZero();
        return Files.readString(out).trim();
    }

    private static int run(String... argv) throws IOException, InterruptedException {
        Process p = new ProcessBuilder(argv).redirectErrorStream(true).redirectOutput(new File(System.getProperty("java.io.tmpdir"), "ship-scripts-gate.out")).start();
        assertThat(p.waitFor(30, TimeUnit.SECONDS)).as("script exits promptly").isTrue();
        return p.exitValue();
    }
}
