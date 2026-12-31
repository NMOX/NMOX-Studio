package org.nmox.studio.rack.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.nmox.studio.core.trust.TrustRule.Git;
import org.nmox.studio.core.trust.TrustRule.Start;
import org.nmox.studio.core.trust.TrustRule.StartAnswer;
import org.nmox.studio.core.trust.TrustRuleFixtures;

/**
 * THE question before a tool is started in a folder (3.17.0), through
 * production {@code WorkspaceTrust.start} and the git on this machine: the
 * folder's real path is inside a folder the person trusted, the repository
 * git would use from there is inside one too, and no repository nobody was
 * asked about sits above it. No folder is exempt: not the home folder, not
 * a repository kept there.
 *
 * <p>"Trusted" here is a stored yes and nothing else: with no screen the
 * question answers no.
 */
class StartQuestionTest {

    @TempDir
    Path tmp;

    private String homeBefore;
    private Path home;

    @BeforeEach
    void aHomeOfOurOwnAndNobodyTrusted() throws Exception {
        homeBefore = System.getProperty("user.home");
        home = Files.createDirectory(tmp.resolve("home"));
        System.setProperty("user.home", home.toString());
        WorkspaceTrust.clearForTest();
    }

    @AfterEach
    void restore() {
        TrustRuleFixtures.gitAgain();
        SpokenRefusal.resetHeard();
        WorkspaceTrust.resetQuestion();
        WorkspaceTrust.clearForTest();
        System.setProperty("user.home", homeBefore);
    }

    private static Start start(Path folder) {
        return WorkspaceTrust.start(folder.toFile(), true);
    }

    private static Start starts(Git git, File around) {
        return new Start(StartAnswer.STARTS, around, git, "", false);
    }

    private static Start asks(File folder, boolean repository) {
        return new Start(StartAnswer.ASK, folder, Git.NOT_ASKED, "", repository);
    }

    private static Start outside(File kept) {
        return new Start(StartAnswer.OUTSIDE, kept, Git.HERE, "", true);
    }

    @Test
    @DisplayName("(iii) a worktree whose repository nobody trusted, itself trusted by an earlier version: nothing starts, and one question names both and covers both")
    void aWorktreeWhoseRepositoryIsElsewhere() throws Exception {
        Path main = GitFixtures.repository(tmp.resolve("elsewhere/main"));
        Path worktree = home.resolve("code/worktree");
        Files.createDirectories(worktree.getParent());
        GitFixtures.git(main, "worktree", "add", "-q", worktree.toString());
        WorkspaceTrust.trust(worktree.toFile());

        assertThat(start(worktree).answer()).isEqualTo(StartAnswer.ASK);
        assertThat(WorkspaceTrust.mayStart(worktree.toFile())).isFalse();

        List<File> asked = new CopyOnWriteArrayList<>();
        WorkspaceTrust.question = folder -> {
            asked.add(folder);
            return WorkspaceTrust.answeredYes(folder);
        };
        assertThat(WorkspaceTrust.requestTrust(worktree.toFile())).isTrue();
        assertThat(asked).hasSize(1);
        assertThat(start(worktree)).isEqualTo(starts(Git.HERE, null));
    }

    @Test
    @DisplayName("(iv) a .git file that points away: OUTSIDE, naming the folder the repository is kept in")
    void aGitFileThatPointsAway() throws Exception {
        Path elsewhere = GitFixtures.repository(tmp.resolve("elsewhere/real"));
        Path folder = Files.createDirectories(home.resolve("code/pointer"));
        Files.writeString(folder.resolve(".git"), "gitdir: " + elsewhere.resolve(".git") + "\n");
        WorkspaceTrust.trust(folder.toFile());

        assertThat(start(folder)).isEqualTo(outside(GitFixtures.real(elsewhere)));
        List<String> said = new CopyOnWriteArrayList<>();
        SpokenRefusal.heard = said::add;
        assertThat(WorkspaceTrust.requestTrust(folder.toFile())).as("nothing is asked: the answer is in words").isFalse();
        assertThat(said).containsExactly("Nothing is started in " + folder + ": its git repository is kept in "
                + GitFixtures.real(elsewhere) + ", which you have not trusted. Open " + GitFixtures.real(elsewhere)
                + " and trust it, or open a folder that has a repository of its own.");
    }

    @Test
    @DisplayName("git that did not answer, or answered in a shape that cannot be read: UNSURE, nothing starts, each alone")
    void gitThatDidNotSay() throws Exception {
        Path repo = GitFixtures.repository(home.resolve("code/mine"));
        WorkspaceTrust.trust(repo.toFile());
        List<String> said = new CopyOnWriteArrayList<>();
        SpokenRefusal.heard = said::add;
        Start unsure = new Start(StartAnswer.UNSURE, GitFixtures.real(repo), Git.COULD_NOT_SAY, "", false);

        TrustRuleFixtures.gitSays("SILENT");
        assertThat(start(repo)).isEqualTo(unsure);
        assertThat(WorkspaceTrust.mayStart(repo.toFile())).isFalse();

        TrustRuleFixtures.gitSays("UNREADABLE");
        assertThat(start(repo)).isEqualTo(unsure);
        assertThat(WorkspaceTrust.requestTrust(repo.toFile())).isFalse();
        assertThat(said).containsExactly("Nothing is started in " + repo
                + ": git did not say where this folder\u2019s repository is. Try again.");
    }

    @Test
    @DisplayName("a yes, and a new aim, forget what git said: the next look asks again")
    void aYesAndAnAimForgetGitsAnswers() throws Exception {
        Path folder = GitFixtures.repository(home.resolve("code/later"));
        WorkspaceTrust.trust(folder.toFile());
        AtomicInteger asked = new AtomicInteger();
        TrustRuleFixtures.gitSays(() -> {
            asked.incrementAndGet();
            return "NONE";
        });
        WorkspaceTrust.start(folder.toFile(), false);
        WorkspaceTrust.start(folder.toFile(), false);
        assertThat(asked).hasValue(1);

        WorkspaceTrust.trust(Files.createDirectories(home.resolve("code/other")).toFile());
        WorkspaceTrust.start(folder.toFile(), false);
        assertThat(asked).as("a yes: what git may use has changed").hasValue(2);

        org.nmox.studio.rack.model.Rack rack = new org.nmox.studio.rack.model.Rack();
        try {
            rack.setProjectDir(Files.createDirectories(home.resolve("code/third")).toFile());
        } finally {
            rack.shutdown();
        }
        WorkspaceTrust.start(folder.toFile(), false);
        assertThat(asked).as("an aim").hasValue(3);
    }

    @Test
    @DisplayName("the question follows the decision: the folder, then the repository around it, and three looks at most")
    void requestTrustAsksAboutWhatTheDecisionTurnsOn() throws Exception {
        Path repo = GitFixtures.repository(home.resolve("code/theirs"));
        Path web = Files.createDirectories(repo.resolve("web"));
        WorkspaceTrust.trust(web.toFile());
        List<File> asked = new CopyOnWriteArrayList<>();
        WorkspaceTrust.question = folder -> {
            asked.add(folder);
            WorkspaceTrust.trust(folder); // what the dialog does on a yes
            return true;
        };

        assertThat(WorkspaceTrust.requestTrust(web.toFile())).isTrue();

        assertThat(asked).containsExactly(GitFixtures.real(repo));
        assertThat(WorkspaceTrust.mayStart(web.toFile())).isTrue();
    }

    @Test
    @DisplayName("Keep Safe to the repository around the folder: nothing starts")
    void keepSafeToTheRepositoryAround() throws Exception {
        Path repo = GitFixtures.repository(home.resolve("code/theirs"));
        Path web = Files.createDirectories(repo.resolve("web"));
        WorkspaceTrust.trust(web.toFile());
        WorkspaceTrust.question = folder -> false;

        assertThat(WorkspaceTrust.requestTrust(web.toFile())).isFalse();
        assertThat(WorkspaceTrust.sentence(web.toFile(), start(web)))
                .isEqualTo("Nothing is started in " + web + ": it is part of the git repository at "
                        + GitFixtures.real(repo) + ", which you have not trusted.");
    }
}
