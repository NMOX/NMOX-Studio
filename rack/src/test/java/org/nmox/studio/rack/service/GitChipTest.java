package org.nmox.studio.rack.service;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The git chip's decision half, headless: visibility, label wording,
 * the aim equality guard, and — the part the v1.38.0 law leans on —
 * the boot-guard state machine that keeps `git status` from ever
 * spawning before an aim lands on a real repository. Fixtures are
 * hand-built .git directories (GitFacts reads files, not processes),
 * so no git binary is needed anywhere here.
 */
class GitChipTest {

    @TempDir
    Path dir;

    @org.junit.jupiter.api.AfterEach
    void theRealQuestionAgain() {
        GitChip.resetTrusted();
        GitChip.resetVerdictOf();
    }

    private Path repo(String name, String headContent) throws Exception {
        Path gitDir = dir.resolve(name).resolve(".git");
        Files.createDirectories(gitDir);
        Files.writeString(gitDir.resolve("HEAD"), headContent, StandardCharsets.UTF_8);
        return dir.resolve(name);
    }

    @Test
    @DisplayName("hidden outside a repo: no label, and no process may run")
    void hiddenForNonRepo() throws Exception {
        Path plain = dir.resolve("plain");
        Files.createDirectories(plain);
        GitChip chip = new GitChip();
        assertThat(chip.aim(plain.toFile())).isTrue();
        assertThat(chip.visible()).isFalse();
        assertThat(chip.label()).isNull();
        assertThat(chip.mayRunProcess()).isFalse();
    }

    @Test
    @DisplayName("a repo aim shows the branch — and ONLY the branch until a count is known")
    void branchLabelForRepo() throws Exception {
        Path repo = repo("proj", "ref: refs/heads/feature/chip\n");
        GitChip chip = new GitChip();
        chip.aim(repo.toFile());
        assertThat(chip.visible()).isTrue();
        assertThat(chip.label()).isEqualTo("⎇ feature/chip"); // no fake ±0
    }

    @Test
    @DisplayName("a conflicted merge names the merge and its conflicts, not ±2 (3.4)")
    void mergeInProgressIsNamed() throws Exception {
        Path repo = repo("proj", "ref: refs/heads/main\n");
        Files.writeString(repo.resolve(".git/MERGE_HEAD"), "0123456789abcdef0123456789abcdef01234567\n");
        GitChip chip = new GitChip();
        chip.aim(repo.toFile());
        chip.porcelain("# branch.head main\n"
                + "u UU N... 100644 100644 100644 100644 a b c x.js\n"
                + "u AA N... 100644 100644 100644 100644 a b c y.js\n");
        assertThat(chip.label()).isEqualTo("⎇ main · merging · 2 conflicts");
        assertThat(chip.spokenName()).as("a screen reader hears the merge and its conflicts too (the fold's gap)")
                .isEqualTo("Git: branch main, merging, 2 conflicts");
        chip.porcelain("# branch.head main\n1 M. N... 100644 100644 100644 a b z.js\n");
        assertThat(chip.label()).as("resolved and staged, the merge still waits for its commit")
                .isEqualTo("⎇ main ±1 · merging");
    }

    @Test
    @DisplayName("a rebase names the branch being rebased, not the detached commit (3.4)")
    void rebaseInProgressIsNamed() throws Exception {
        Path repo = repo("proj", "0123456789abcdef0123456789abcdef01234567\n");
        Path state = repo.resolve(".git/rebase-merge");
        Files.createDirectories(state);
        Files.writeString(state.resolve("head-name"), "refs/heads/feature\n");
        GitChip chip = new GitChip();
        chip.aim(repo.toFile());
        chip.porcelain("u UU N... 100644 100644 100644 100644 a b c x.js\n");
        assertThat(chip.label()).isEqualTo("⎇ rebasing feature · 1 conflict");
        assertThat(chip.spokenName()).contains("rebasing feature").endsWith(", 1 conflict");
        assertThat(chip.inProgress().operation())
                .isEqualTo(org.nmox.studio.core.util.GitFacts.Operation.REBASE);
    }

    @Test
    @DisplayName("an operation started in a terminal shows on the next refresh")
    void operationAppearsOnRefresh() throws Exception {
        Path repo = repo("proj", "ref: refs/heads/main\n");
        GitChip chip = new GitChip();
        chip.aim(repo.toFile());
        Files.writeString(repo.resolve(".git/CHERRY_PICK_HEAD"), "abc\n");
        chip.refreshBranch();
        assertThat(chip.label()).isEqualTo("⎇ main · cherry-picking");
    }

    @Test
    @DisplayName("porcelain output appends ±N; a clean tree earns an honest ±0")
    void countFormatting() throws Exception {
        GitChip chip = new GitChip();
        chip.aim(repo("proj", "ref: refs/heads/main\n").toFile());
        chip.porcelain(" M pom.xml\n?? scratch.txt\n");
        assertThat(chip.label()).isEqualTo("⎇ main ±2");
        chip.porcelain("");
        assertThat(chip.label()).isEqualTo("⎇ main ±0");
    }

    @Test
    @DisplayName("v2 with --branch: headers are not changes, and ↑/↓ show commits to push and pull only when not zero")
    void aheadBehind() throws Exception {
        GitChip chip = new GitChip();
        chip.aim(repo("proj", "ref: refs/heads/main\n").toFile());
        chip.porcelain("# branch.oid 0123456789abcdef0123456789abcdef01234567\n# branch.head main\n"
                + "# branch.upstream origin/main\n# branch.ab +2 -1\n1 .M N... 100644 100644 100644 a b src/x.js\n"
                + "? notes.txt\n");
        assertThat(chip.label()).isEqualTo("⎇ main ±2 ↑2 ↓1");
        chip.porcelain("# branch.head main\n# branch.upstream origin/main\n# branch.ab +0 -0\n");
        assertThat(chip.label()).as("up to date reads as before").isEqualTo("⎇ main ±0");
        chip.porcelain("# branch.head main\n# branch.ab +0 -3\n");
        assertThat(chip.label()).isEqualTo("⎇ main ±0 ↓3");
        chip.porcelain("# branch.head main\n");
        assertThat(chip.label()).as("no upstream: no arrows, never a false 0").isEqualTo("⎇ main ±0");
        chip.porcelain("# branch.ab +x -1\n");
        assertThat(chip.label()).as("a malformed header says nothing").isEqualTo("⎇ main ±0");
    }

    @Test
    @DisplayName("re-aiming the same directory is a no-op — listener storms cost a compare")
    void aimEqualityGuard() throws Exception {
        Path repo = repo("proj", "ref: refs/heads/main\n");
        GitChip chip = new GitChip();
        assertThat(chip.aim(repo.toFile())).isTrue();
        chip.porcelain(" M a\n");
        assertThat(chip.aim(repo.toFile())).isFalse();
        assertThat(chip.label()).as("no-op aim keeps the known count").isEqualTo("⎇ main ±1");
    }

    @Test
    @DisplayName("a real re-aim forgets the old repo's count — never another project's ±N")
    void reAimResetsCount() throws Exception {
        GitChip chip = new GitChip();
        chip.aim(repo("a", "ref: refs/heads/main\n").toFile());
        chip.porcelain(" M x\n M y\n");
        chip.aim(repo("b", "ref: refs/heads/dev\n").toFile());
        assertThat(chip.label()).isEqualTo("⎇ dev");
    }

    @Test
    @DisplayName("boot-guard state machine: fresh → false, non-repo aim → false, repo aim → true")
    void bootGuardStateMachine() throws Exception {
        GitChip chip = new GitChip();
        assertThat(chip.mayRunProcess()).as("fresh chip, nothing aimed").isFalse();

        Path workspace = dir.resolve("NMOX"); // the fresh-launch default aim
        Files.createDirectories(workspace);
        chip.aim(workspace.toFile());
        assertThat(chip.mayRunProcess()).as("~/NMOX is not a repo — boot stays processless")
                .isFalse();

        GitChip.trusted = folder -> true;
        chip.aim(repo("real", "ref: refs/heads/main\n").toFile());
        assertThat(chip.mayRunProcess()).as("only a repo aim arms the process path").isTrue();
    }

    @Test
    @DisplayName("an untrusted repository shows its branch and runs nothing; trusted, it may count (3.5.7)")
    void aRepositoryWaitsForTrust() throws Exception {
        Path stranger = repo("downloaded", "ref: refs/heads/main\n");
        GitChip.trusted = folder -> false;
        GitChip chip = new GitChip();
        chip.aim(stranger.toFile());

        assertThat(chip.visible()).as("the branch is a file read: HEAD, no git").isTrue();
        assertThat(chip.label()).isEqualTo("⎇ main");
        assertThat(chip.mayRunProcess())
                .as("git status runs the programs a repository's own config names").isFalse();
        assertThat(chip.waitsForTrust()).isTrue();

        java.util.List<java.io.File> asked = new java.util.ArrayList<>();
        GitChip.trusted = folder -> {
            asked.add(folder);
            return true;
        };
        assertThat(chip.mayRunProcess()).isTrue();
        assertThat(chip.waitsForTrust()).isFalse();
        assertThat(asked).as("the folder asked about is the repository's root, where its config is")
                .isNotEmpty().allMatch(folder -> folder.equals(chip.repoRoot()));
    }

    @Test
    @DisplayName("a folder that is no repository waits for nothing")
    void noRepositoryNoQuestion() throws Exception {
        Path plain = dir.resolve("plain");
        Files.createDirectories(plain);
        GitChip.trusted = folder -> false;
        GitChip chip = new GitChip();
        chip.aim(plain.toFile());
        assertThat(chip.waitsForTrust()).isFalse();
        assertThat(chip.mayRunProcess()).isFalse();
    }

    @Test
    @DisplayName("the chip says it is waiting, offers the question first, and counts after a yes")
    void theChipOffersTheQuestion() throws Exception {
        String strip = Files.readString(Path.of("src/main/java/org/nmox/studio/rack/service/GitStatusLine.java"),
                StandardCharsets.UTF_8).replace("\r\n", "\n");
        int menu = strip.indexOf("private void showChipMenu()");
        String menuBody = strip.substring(menu, strip.indexOf("\n        }\n", menu));
        int offered = menuBody.indexOf("String why = whyNot(chip);");
        assertThat(offered).as("the menu knows why git was not started here").isPositive();
        assertThat(menuBody.indexOf("askTrust()")).as("and its first row is the question")
                .isBetween(offered, menuBody.indexOf("Bundle.GitStatusLine_switchBranch()"));
        assertThat(menuBody).as("a row that asks nothing cannot be pressed: where no yes would change anything it is the reason, in words")
                .contains("boolean asks = chip.folderToAsk() != null;").contains("trust.setEnabled(asks);");

        int ask = strip.indexOf("private void askTrust()");
        String askBody = strip.substring(ask, strip.indexOf("\n        }\n", ask));
        assertThat(askBody).as("about the folder that may be asked about: never the home folder")
                .contains("File folder = chip.folderToAsk();").contains("WorkspaceTrust.requestTrustHere(folder)");
        int grant = strip.indexOf("onGrant = dir -> RP.post(() -> {");
        assertThat(strip.substring(grant, strip.indexOf("});", grant)))
                .as("the count after a yes is the grant listener's, for this door as for every other (3.5.13)")
                .contains("refreshCount();");
        assertThat(strip).as("the tooltip says why there is no count")
                .contains("waiting ? Bundle.GitStatusLine_chipTooltipWaiting(");
        String pulls = Files.readString(Path.of("src/main/java/org/nmox/studio/rack/service/GitPullRequests.java"),
                StandardCharsets.UTF_8);
        assertThat((strip + pulls).split("saysWhyNot(\\.run)?\\(\\);|if \\(refusedIn\\(dir\\)\\)", -1).length - 1)
                .as("each verb that needs git says why it did nothing").isGreaterThanOrEqualTo(4);
    }

    @Test
    @DisplayName("refreshBranch follows a checkout made behind the IDE's back")
    void refreshBranchRereads() throws Exception {
        Path repo = repo("proj", "ref: refs/heads/main\n");
        GitChip chip = new GitChip();
        chip.aim(repo.toFile());
        Files.writeString(repo.resolve(".git/HEAD"),
                "ref: refs/heads/other\n", StandardCharsets.UTF_8);
        chip.refreshBranch();
        assertThat(chip.label()).isEqualTo("⎇ other");
    }

    // ---- the v1.38.0 source gate (the BootGateTest idiom) ----

    private static String method(String source, String signature) {
        int start = source.indexOf(signature);
        assertThat(start).as(signature + " exists").isGreaterThan(0);
        int end = source.indexOf("\n        }", start);
        return source.substring(start, end);
    }

    @Test
    @DisplayName("source gate: the one runBounded site sits behind mayRunProcess, and nothing else forks")
    void processPathCannotFireBeforeAnAim() throws Exception {
        String source = Files.readString(Path.of(
                "src/main/java/org/nmox/studio/rack/service/GitStatusLine.java"),
                StandardCharsets.UTF_8);
        String pulls = Files.readString(Path.of(
                "src/main/java/org/nmox/studio/rack/service/GitPullRequests.java"),
                StandardCharsets.UTF_8);

        // exactly the LAWFUL spawn sites: the status refresh (1), the
        // commit-message draft's stat+diff pair (2, v2.50.0); and in the
        // pull requests' own class gh pr list (1, v2.51.0), and v2.62.0's review threads (gh api, 1) + checkout
        // (git status + gh pr checkout + the failed-attempt porcelain re-read,
        // diff-index and reset --merge, 5; the helpers are reached only
        // from the guarded checkoutPull) — a new site fails here until it
        // takes the guard below
        assertThat(source.split("runBounded", -1).length - 1)
                .as("only the enumerated process launch sites")
                .isEqualTo(3);
        assertThat(pulls.split("runs\\.run\\(", -1).length - 1).isEqualTo(7);
        assertThat(pulls).as("and one way to start them, which refuses once trust was taken back")
                .containsOnlyOnce("ProcessSupport::runTrusted").doesNotContain("runBounded");

        // and every spawning method opens with the boot guard, before
        // any process code
        for (String sig : new String[] {"private void refreshCount()",
                "private void draftCommitMessage()",
                "void show()",
                "private void showReviewThreads(",
                "private void checkoutPull("}) {
            boolean ofTheChip = source.contains(sig);
            String body = ofTheChip ? method(source, sig)
                    : pulls.substring(pulls.indexOf(sig), pulls.indexOf("\n    }", pulls.indexOf(sig)));
            // what follows from a list asks about the list's folder, not the chip's (3.24.13)
            String guard = ofTheChip || sig.equals("void show()") ? "if (!chip.mayRunProcess())" : "if (refusedIn(dir))";
            assertThat(body).as(sig).contains(guard);
            assertThat(body.indexOf(guard))
                    .as("guard precedes the spawn in " + sig)
                    .isLessThan(body.indexOf(ofTheChip ? "runBounded" : "runs.run("));
        }

        // the timer only pokes refreshCount (through RP) — no second path
        assertThat(method(source, "private void tick()"))
                .contains("refreshCount")
                .doesNotContain("runBounded");

        // wiring is symmetric and never spawns directly: addNotify only
        // subscribes + aims (the aim path funnels into the guarded method)
        assertThat(method(source, "public void addNotify()"))
                .contains("addListener(rackListener)")
                .doesNotContain("runBounded")
                .doesNotContain("poll.start()");
        assertThat(method(source, "public void removeNotify()"))
                .contains("removeListener(rackListener)")
                .contains("poll.stop()");
    }
}
