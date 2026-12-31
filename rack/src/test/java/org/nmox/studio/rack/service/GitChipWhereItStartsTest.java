package org.nmox.studio.rack.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.Locale;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.nmox.studio.core.process.ProcessSupport;
import org.nmox.studio.core.util.GitFacts;

/**
 * The status line's git chip, by production's own decision and real git
 * (3.17.0): it asks about the folder git is STARTED in, it says what is
 * true where git will not open a repository, and it shows nothing for a
 * repository that is not this folder's.
 *
 * <p>Three of these are a reviewer's probes that failed against the cut
 * before this one: q1 (a trusted repository git refuses read "waiting
 * for trust" and offered a question whose yes changed nothing), q2 (a
 * trusted folder beneath a home kept in git showed the home repository's
 * branch and waited for a trust nobody could give), p4 (the guard was
 * asked about the repository's root while the menu's commands ran in the
 * aimed folder, a link to somewhere else).
 */
class GitChipWhereItStartsTest {

    @TempDir
    Path tmp;

    private String homeBefore;
    private Locale localeBefore;
    private Path home;

    @BeforeEach
    void aHomeOfOurOwn() throws Exception {
        localeBefore = Locale.getDefault();
        Locale.setDefault(Locale.ENGLISH);
        homeBefore = System.getProperty("user.home");
        home = Files.createDirectory(tmp.toRealPath().resolve("home"));
        System.setProperty("user.home", home.toString());
        WorkspaceTrust.clearForTest();
    }

    @AfterEach
    void restore() throws Exception {
        GitFixtures.over(home);
        WorkspaceTrust.clearForTest();
        System.setProperty("user.home", homeBefore);
        Locale.setDefault(localeBefore);
    }

    @Test
    @DisplayName("q1: a trusted repository git will not open: the chip does not wait for trust and offers no question; it says what git said")
    void aTrustedRepositoryGitRefuses() throws Exception {
        Path repo = GitFixtures.repository(home.resolve("code/mine"));
        WorkspaceTrust.trust(repo.toFile());
        GitChip healthy = new GitChip();
        healthy.aim(repo.toFile());
        assertThat(healthy.mayRunProcess()).as("the fixture: a trusted repository").isTrue();
        assertThat(GitStatusLine.whyNot(healthy)).isNull();

        // a format this git does not know: the same exit 128 as a repository whose owner git does not accept
        GitFixtures.git(repo, "config", "core.repositoryformatversion", "99");
        WorkspaceTrust.forgetGitAnswers();
        GitChip chip = new GitChip();
        chip.aim(repo.toFile());

        assertThat(chip.visible()).isTrue();
        assertThat(chip.mayRunProcess()).as("nothing for the count to be taken from").isFalse();
        assertThat(chip.waitsForTrust()).as("it is trusted: saying it waits would promise a question that changes nothing")
                .isFalse();
        assertThat(chip.folderToAsk()).isNull();
        assertThat(chip.gitSaid()).isEqualTo("fatal: Expected git repo version <= 1, found 99");
        assertThat(GitStatusLine.whyNot(chip))
                .isEqualTo("Git will not open this repository, and says: fatal: Expected git repo version <= 1, found 99");
    }

    @Test
    @DisplayName("q2: a home kept in git, a trusted ~/notes with no repository of its own: no chip at all, and nothing waits")
    void aFolderBeneathAHomeRepository() throws Exception {
        GitFixtures.repository(home);
        Path notes = Files.createDirectories(home.resolve("notes"));
        GitChip before = new GitChip();
        before.aim(notes.toFile());
        assertThat(before.visible()).as("not trusted yet: the repository in sight is shown, and the folder waits").isTrue();
        assertThat(before.waitsForTrust()).isTrue();
        assertThat(before.folderToAsk()).as("the question is about the folder, never about home").isEqualTo(notes.toFile());

        WorkspaceTrust.trust(notes.toFile());
        GitChip chip = new GitChip();
        chip.aim(notes.toFile());

        assertThat(chip.visible()).as("git is kept from the home repository here, so its branch is not this folder's").isFalse();
        assertThat(chip.label()).isNull();
        assertThat(chip.waitsForTrust()).isFalse();
        assertThat(chip.mayRunProcess()).isFalse();
        assertThat(chip.folderToAsk()).isNull();
        assertThat(chip.neverAsked()).isNull();
        assertThat(GitStatusLine.whyNot(chip)).isNull();

        before.look();
        assertThat(before.visible()).as("a chip already showing looks again when a yes is stored").isFalse();
    }

    @Test
    @DisplayName("q2, the other way: a repository of the folder's own beneath a home kept in git is that folder's, and its chip counts")
    void aRepositoryOfItsOwnBeneathAHomeRepository() throws Exception {
        GitFixtures.repository(home);
        Path mine = GitFixtures.repository(home.resolve("code/mine"));
        WorkspaceTrust.trust(mine.toFile());
        GitChip chip = new GitChip();
        chip.aim(mine.toFile());

        assertThat(chip.visible()).isTrue();
        assertThat(chip.repoRoot()).isEqualTo(mine.toFile());
        assertThat(chip.mayRunProcess()).isTrue();
    }

    @Test
    @DisplayName("p4: a link inside a trusted project that leads to a repository elsewhere: the guard answers for the folder the command runs in, and says no")
    void theGuardIsForTheFolderTheCommandRunsIn() throws Exception {
        Path proj = GitFixtures.repository(home.resolve("proj"));
        WorkspaceTrust.trust(proj.toFile());
        // a folder elsewhere dressed as a repository with no .git entry: HEAD, objects, refs, config
        Path source = GitFixtures.repository(tmp.toRealPath().resolve("elsewhere/source"));
        Path dressed = tmp.toRealPath().resolve("elsewhere/dressed");
        Files.move(source.resolve(".git"), dressed);
        Path marker = tmp.toRealPath().resolve("ran");
        String program = GitFixtures.program(tmp.toRealPath(), marker);
        GitFixtures.git(dressed, "config", "core.bare", "false");
        GitFixtures.git(dressed, "config", "core.worktree", GitFixtures.slashed(dressed));
        GitFixtures.git(dressed, "config", "diff.external", program);
        Files.writeString(dressed.resolve("staged.txt"), "x\n");
        GitFixtures.git(dressed, "add", "staged.txt");
        Files.deleteIfExists(marker);
        File aimed = GitFixtures.link(proj.resolve("vendor"), dressed).toFile();
        assertThat(GitFacts.repoRoot(aimed)).as("the fixture: by its name the link is inside the trusted project's repository")
                .isEqualTo(proj.toFile());
        assertThat(WorkspaceTrust.isTrusted(aimed)).as("and it is not trusted: it leads elsewhere").isFalse();

        GitChip chip = new GitChip();
        chip.aim(aimed);

        assertThat(chip.mayRunProcess()).as("until 3.17.0 this was asked about the root, the trusted project, and said yes")
                .isFalse();
        assertThat(chip.waitsForTrust()).isTrue();
        assertThat(chip.folderToAsk()).as("the question is about where the link leads").isEqualTo(dressed.toFile());
        // what Draft Commit Message runs, behind that guard
        if (chip.mayRunProcess()) {
            ProcessSupport.runBounded(GitFacts.own("diff", "--staged"), chip.aimedDir(), Duration.ofSeconds(10));
        }
        assertThat(GitFixtures.appears(marker, 500)).isFalse();

        // the fixture is live: the same command in the same folder, with no guard before it
        ProcessSupport.runBounded(GitFacts.own("diff", "--staged"), chip.aimedDir(), Duration.ofSeconds(10));
        assertThat(GitFixtures.appears(marker, 5_000)).as("the program the folder names ran").isTrue();

        GitChip own = new GitChip();
        own.aim(proj.toFile());
        assertThat(own.mayRunProcess()).as("and the project itself is unaffected").isTrue();
    }

    @Test
    @DisplayName("every command behind the guard runs in the folder the guard answered for: the chip's aimed folder, not the rack's of that later moment")
    void theVerbsRunWhereTheGuardLooked() throws Exception {
        String chipSource = Files.readString(Path.of("src/main/java/org/nmox/studio/rack/service/GitStatusLine.java"),
                StandardCharsets.UTF_8).replace("\r\n", "\n");
        String pulls = Files.readString(Path.of("src/main/java/org/nmox/studio/rack/service/GitPullRequests.java"),
                StandardCharsets.UTF_8).replace("\r\n", "\n");
        for (String signature : new String[] {"private void refreshCount()", "private void draftCommitMessage()",
            "void show()", "private void showReviewThreads(", "private void checkoutPull("}) {
            boolean ofTheChip = chipSource.contains(signature);
            String source = ofTheChip ? chipSource : pulls;
            int start = source.indexOf(signature);
            assertThat(start).as(signature).isPositive();
            String body = source.substring(start, source.indexOf(ofTheChip ? "\n        }\n" : "\n    }\n", start));
            if (signature.endsWith("(")) {
                // what follows from a list goes by the list's folder, whatever the chip is aimed at by then (3.24.13)
                assertThat(body).as(signature).contains("if (refusedIn(dir))").doesNotContain("chip.");
            } else {
                assertThat(body).as(signature).contains("if (!chip.mayRunProcess())").contains("chip.aimedDir()");
            }
            assertThat(body).as(signature).doesNotContain("getRack().getProjectDir()");
        }
    }
}
