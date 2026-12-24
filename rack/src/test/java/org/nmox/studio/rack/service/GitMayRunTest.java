package org.nmox.studio.rack.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import javax.swing.SwingUtilities;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.DisabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.api.io.TempDir;
import org.nmox.studio.rack.service.WorkspaceTrust.GitAnswer;
import org.nmox.studio.rack.service.WorkspaceTrust.GitVerdict;

/**
 * Git's rule (3.15.0), through production {@code WorkspaceTrust.gitVerdict}
 * and the git on this machine: git is started in a folder only when the
 * folder's real path is inside a folder the person trusted AND the
 * repository git itself would use from there is inside one too. No folder
 * is exempt: not the home folder, not a repository rooted there.
 *
 * <p>"Trusted" here is a stored grant and nothing else. The module's tests
 * run with {@code nmox.trust.headless.keepsSafe}, so no question answers
 * yes behind a test's back.
 */
class GitMayRunTest {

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
        WorkspaceTrust.clearForTest();
        System.setProperty("user.home", homeBefore);
    }

    private static GitVerdict verdict(Path folder) {
        return WorkspaceTrust.gitVerdict(folder.toFile(), true);
    }

    @Test
    @DisplayName("a trusted repository runs git; the same repository untrusted waits and may be asked about")
    void aTrustedRepositoryRuns() throws Exception {
        Path repo = GitFixtures.repository(home.resolve("code/mine"));

        assertThat(verdict(repo)).isEqualTo(new GitVerdict(GitAnswer.ASK, repo.toFile(), false));
        assertThat(WorkspaceTrust.gitMayRun(repo.toFile())).isFalse();

        WorkspaceTrust.trust(repo.toFile());

        assertThat(verdict(repo).answer()).isEqualTo(GitAnswer.RUNS);
        assertThat(WorkspaceTrust.gitMayRun(repo.resolve(".").toFile())).isTrue();
        assertThat(WorkspaceTrust.gitMayRun(Files.createDirectories(repo.resolve("src/deep")).toFile())).isTrue();
    }

    @Test
    @DisplayName("a trusted folder with no repository: git has nothing to do, and nothing waits")
    void noRepository() throws Exception {
        Path plain = Files.createDirectories(home.resolve("code/plain"));
        WorkspaceTrust.trust(plain.toFile());

        assertThat(verdict(plain).answer()).isEqualTo(GitAnswer.NO_REPOSITORY);
        assertThat(verdict(home.resolve("code/missing")).answer()).isEqualTo(GitAnswer.NO_REPOSITORY);
        assertThat(WorkspaceTrust.gitVerdict(null, true).answer()).isEqualTo(GitAnswer.NO_REPOSITORY);
    }

    @Test
    @DisplayName("the home folder itself and the default workspace itself: git waits and nobody is asked, repository or not")
    void theOwnFoldersAreNeverTrustedForGit() throws Exception {
        GitFixtures.repository(home);
        Path workspace = Files.createDirectories(home.resolve("NMOX"));

        assertThat(verdict(home)).isEqualTo(new GitVerdict(GitAnswer.NEVER, home.toFile(), false));
        assertThat(verdict(workspace)).isEqualTo(new GitVerdict(GitAnswer.NEVER, workspace.toFile(), false));
        assertThat(WorkspaceTrust.gitMayRun(home.toFile())).isFalse();
        assertThat(verdict(tmp).answer()).as("a folder above home is nobody's to grant").isEqualTo(GitAnswer.NEVER);
    }

    @Test
    @DisplayName("a dotfiles home: a trusted plain folder beneath it still waits, for the home folder, and that is never asked about")
    void aHomeRepositoryVouchesForNothing() throws Exception {
        GitFixtures.repository(home);
        Path notes = Files.createDirectories(home.resolve("notes"));

        assertThat(verdict(notes)).isEqualTo(new GitVerdict(GitAnswer.ASK, notes.toFile(), false));

        WorkspaceTrust.trust(notes.toFile());

        assertThat(verdict(notes)).as("git's repository from here is the home folder")
                .isEqualTo(new GitVerdict(GitAnswer.NEVER, GitFixtures.real(home), true));
        assertThat(WorkspaceTrust.gitMayRun(notes.toFile())).isFalse();
    }

    @Test
    @DisplayName("a trusted subfolder of an untrusted repository waits for the repository's own folder, which may be asked about")
    void aTrustedSubfolderOfAnUntrustedRepository() throws Exception {
        Path repo = GitFixtures.repository(home.resolve("code/theirs"));
        Path web = Files.createDirectories(repo.resolve("web"));
        WorkspaceTrust.trust(web.toFile());

        assertThat(verdict(web)).isEqualTo(new GitVerdict(GitAnswer.ASK, GitFixtures.real(repo), true));

        WorkspaceTrust.trust(repo.toFile());

        assertThat(verdict(web).answer()).isEqualTo(GitAnswer.RUNS);
    }

    @Test
    @DisplayName("a worktree whose repository is elsewhere waits for that folder too: the common directory is where the configuration is")
    void aWorktreeWhoseCommonDirectoryIsElsewhere() throws Exception {
        Path main = GitFixtures.repository(tmp.resolve("elsewhere/main"));
        Path worktree = home.resolve("code/worktree");
        Files.createDirectories(worktree.getParent());
        GitFixtures.git(main, "worktree", "add", "-q", worktree.toString());
        WorkspaceTrust.trust(worktree.toFile());

        assertThat(verdict(worktree)).isEqualTo(new GitVerdict(GitAnswer.ASK, GitFixtures.real(main), true));

        WorkspaceTrust.trust(main.toFile());

        assertThat(verdict(worktree).answer()).isEqualTo(GitAnswer.RUNS);
    }

    @Test
    @DisplayName("what git said is remembered for the session, and dropped when the rack is aimed again and when a grant changes")
    void gitsAnswerIsDroppedOnAnAimAndOnAGrant() throws Exception {
        Path folder = Files.createDirectories(home.resolve("code/later"));
        WorkspaceTrust.trust(folder.toFile());
        assertThat(WorkspaceTrust.gitVerdict(folder.toFile(), false).answer()).isEqualTo(GitAnswer.NO_REPOSITORY);
        GitFixtures.repository(folder);
        assertThat(WorkspaceTrust.gitVerdict(folder.toFile(), false).answer())
                .as("remembered: git is not started again for every question").isEqualTo(GitAnswer.NO_REPOSITORY);

        org.nmox.studio.rack.model.Rack rack = new org.nmox.studio.rack.model.Rack();
        try {
            rack.setProjectDir(Files.createDirectories(home.resolve("code/other")).toFile());
        } finally {
            rack.shutdown();
        }
        assertThat(WorkspaceTrust.gitVerdict(folder.toFile(), false).answer())
                .as("an aim drops what was remembered").isEqualTo(GitAnswer.RUNS);

        Path second = Files.createDirectories(home.resolve("code/second"));
        WorkspaceTrust.trust(second.toFile());
        assertThat(WorkspaceTrust.gitVerdict(second.toFile(), false).answer()).isEqualTo(GitAnswer.NO_REPOSITORY);
        GitFixtures.repository(second);
        WorkspaceTrust.trust(Files.createDirectories(home.resolve("code/third")).toFile());
        assertThat(WorkspaceTrust.gitVerdict(second.toFile(), false).answer())
                .as("a grant drops it too: what git may use has changed").isEqualTo(GitAnswer.RUNS);
    }

    @Test
    @DisabledOnOs(OS.WINDOWS) // the fixture is made by hand from a path written into a file
    @DisplayName("the git directory is inside the trusted folder and the work tree it serves begins above it: git would walk that whole tree, so it waits for its top")
    void aTopLevelAboveTheTrustedFolder() throws Exception {
        Path repo = GitFixtures.repository(home.resolve("code/wide"));
        Path web = Files.createDirectories(repo.resolve("web"));
        Path gitDir = Files.move(repo.resolve(".git"), web.resolve("gd"));
        Files.writeString(repo.resolve(".git"), "gitdir: " + gitDir.toRealPath() + "\n");
        WorkspaceTrust.trust(web.toFile());
        assertThat(GitFixtures.git(web, "rev-parse", "--show-toplevel").strip())
                .as("the fixture: git's work tree from the trusted folder is the folder above")
                .isEqualTo(repo.toRealPath().toString());

        assertThat(verdict(web)).as("the git directory and the common directory are inside the grant")
                .isEqualTo(new GitVerdict(GitAnswer.ASK, GitFixtures.real(repo), true));
    }

    @Test
    @DisabledOnOs(OS.WINDOWS) // the fixture is made by hand from a path written into a file
    @DisplayName("a git directory of the folder's own that names its common directory elsewhere: the configuration git reads is there, so git waits for that folder")
    void aCommonDirectoryNamedElsewhere() throws Exception {
        Path theirs = GitFixtures.repository(tmp.resolve("elsewhere/theirs"));
        Path folder = Files.createDirectories(home.resolve("code/borrowed"));
        Path gitDir = Files.createDirectory(folder.resolve(".git"));
        Files.copy(theirs.resolve(".git/HEAD"), gitDir.resolve("HEAD"));
        Files.writeString(gitDir.resolve("commondir"), theirs.toRealPath().resolve(".git") + "\n");
        WorkspaceTrust.trust(folder.toFile());
        assertThat(GitFixtures.git(folder, "rev-parse", "--git-common-dir").strip())
                .as("the fixture: git does use the other repository from here")
                .isEqualTo(theirs.toRealPath().resolve(".git").toString());

        assertThat(verdict(folder)).as("the git directory and the top level are the trusted folder's own")
                .isEqualTo(new GitVerdict(GitAnswer.ASK, GitFixtures.real(theirs), true));
    }

    @Test
    @DisabledOnOs(OS.WINDOWS) // the fixture is made by hand from a path written into a file
    @DisplayName("the other way round: the common directory is the folder's own and the git directory it is used through is elsewhere; git waits for that one")
    void aGitDirectoryElsewhereOverACommonDirectoryAtHome() throws Exception {
        Path folder = GitFixtures.repository(home.resolve("code/split"));
        Path common = Files.move(folder.resolve(".git"), folder.resolve("common"));
        Path gitDir = Files.createDirectories(tmp.resolve("elsewhere/gitdir"));
        Files.move(common.resolve("HEAD"), gitDir.resolve("HEAD"));
        Files.writeString(gitDir.resolve("commondir"), common.toRealPath() + "\n");
        Files.writeString(folder.resolve(".git"), "gitdir: " + gitDir.toRealPath() + "\n");
        WorkspaceTrust.trust(folder.toFile());
        assertThat(GitFixtures.git(folder, "rev-parse", "--absolute-git-dir").strip())
                .as("the fixture: git accepts it").isEqualTo(gitDir.toRealPath().toString());

        assertThat(verdict(folder)).isEqualTo(new GitVerdict(GitAnswer.ASK, GitFixtures.real(gitDir), true));
    }

    @Test
    @DisplayName("a .git file that points away: the folder is trusted, the git directory it names is not")
    void aGitFileThatPointsAway() throws Exception {
        Path elsewhere = GitFixtures.repository(tmp.resolve("elsewhere/real"));
        Path folder = Files.createDirectories(home.resolve("code/pointer"));
        Files.writeString(folder.resolve(".git"), "gitdir: " + elsewhere.resolve(".git") + "\n");
        WorkspaceTrust.trust(folder.toFile());

        GitVerdict verdict = verdict(folder);

        assertThat(verdict.answer()).isEqualTo(GitAnswer.ASK);
        assertThat(verdict.repository()).isTrue();
        assertThat(verdict.folder()).isEqualTo(GitFixtures.real(elsewhere));
    }

    @Test
    @DisabledOnOs(OS.WINDOWS) // making a link needs a privilege there
    @DisplayName("a rack aimed through a link at a trusted project runs git: ordinary use")
    void aLinkIntoATrustedFolder() throws Exception {
        Path repo = GitFixtures.repository(home.resolve("code/mine"));
        Path link = home.resolve("shortcut");
        Files.createSymbolicLink(link, repo);
        WorkspaceTrust.trust(repo.toFile());

        assertThat(verdict(link).answer()).isEqualTo(GitAnswer.RUNS);
        assertThat(verdict(link.resolve("src")).answer()).as("no such folder").isEqualTo(GitAnswer.NO_REPOSITORY);
    }

    @Test
    @DisabledOnOs(OS.WINDOWS)
    @DisplayName("a link INSIDE a trusted project that leads out of it is not covered by the grant")
    void aLinkOutOfATrustedFolder() throws Exception {
        Path repo = GitFixtures.repository(home.resolve("code/mine"));
        Path outside = GitFixtures.repository(tmp.resolve("elsewhere/theirs"));
        Files.createSymbolicLink(repo.resolve("vendor"), outside);
        WorkspaceTrust.trust(repo.toFile());

        assertThat(WorkspaceTrust.isTrusted(repo.resolve("vendor").toFile())).as("by its spelling it is").isTrue();
        assertThat(verdict(repo.resolve("vendor")).answer()).as("git's rule reads the real path").isEqualTo(GitAnswer.ASK);
    }

    @Test
    @DisplayName("the folders nobody is asked to trust: home, the default workspace, anything above home; nothing when home cannot be believed")
    void whatIsNeverOffered() throws Exception {
        String h = home.toString();
        assertThat(WorkspaceTrust.neverOffered(home.toFile(), h)).isTrue();
        assertThat(WorkspaceTrust.neverOffered(home.resolve("NMOX").toFile(), h)).isTrue();
        assertThat(WorkspaceTrust.neverOffered(tmp.toFile(), h)).as("above home").isTrue();
        assertThat(WorkspaceTrust.neverOffered(home.getRoot().toFile(), h)).as("the root").isTrue();
        assertThat(WorkspaceTrust.neverOffered(home.resolve("NMOX/project").toFile(), h)).isFalse();
        assertThat(WorkspaceTrust.neverOffered(home.resolve("code").toFile(), h)).isFalse();
        assertThat(WorkspaceTrust.neverOffered(tmp.resolve("homework").toFile(), h)).as("a sibling whose name begins the same").isFalse();
        assertThat(WorkspaceTrust.neverOffered(GitFixtures.real(home), h)).as("home by its real path").isTrue();
        for (String unusable : new String[] {null, "", "?", "relative/home"}) {
            assertThat(WorkspaceTrust.neverOffered(home.toFile(), unusable)).as("home is " + unusable).isFalse();
            assertThat(WorkspaceTrust.neverOffered(new File("/"), unusable)).isFalse();
        }
        assertThat(WorkspaceTrust.neverOffered(null, h)).isFalse();
    }

    @Test
    @DisplayName("the question is never asked about a folder nobody is offered, and a yes with no screen stores nothing")
    void theQuestionIsNeverAboutHome() throws Exception {
        java.util.List<File> asked = new java.util.concurrent.CopyOnWriteArrayList<>();
        WorkspaceTrust.question = folder -> {
            asked.add(folder);
            return true;
        };
        try {
            java.util.Locale before = java.util.Locale.getDefault();
            java.util.Locale.setDefault(java.util.Locale.ENGLISH);
            try {
                assertThat(WorkspaceTrust.requestTrust(home.toFile())).isFalse();
                assertThat(org.openide.awt.StatusDisplayer.getDefault().getStatusText())
                        .as("no dialog, so the door that would have asked is answered in words: refusals speak")
                        .isEqualTo("Nothing of a project is started in " + home + ": this folder is never trusted as a"
                                + " whole, because that would cover every project inside it. Open a project folder.");
            } finally {
                java.util.Locale.setDefault(before);
            }
            assertThat(WorkspaceTrust.requestTrust(home.resolve("NMOX").toFile())).isFalse();
            assertThat(WorkspaceTrust.requestTrust(tmp.toFile())).isFalse();
            assertThat(asked).isEmpty();

            Path project = Files.createDirectories(home.resolve("code/p"));
            assertThat(WorkspaceTrust.requestTrust(project.toFile())).isTrue();
            assertThat(asked).containsExactly(project.toFile());
        } finally {
            WorkspaceTrust.resetQuestion();
        }
        Path other = Files.createDirectories(home.resolve("code/q"));
        assertThat(WorkspaceTrust.requestTrust(other.toFile()))
                .as("this module's tests: with no screen the question keeps safe").isFalse();
        assertThat(WorkspaceTrust.isTrusted(other.toFile())).isFalse();
    }

    @Test
    @DisplayName("on the event thread no disk is read and no git is started: not yet, then the verdict worked out behind it")
    void theEventThreadIsToldNotYet() throws Exception {
        Path repo = GitFixtures.repository(home.resolve("code/mine"));
        WorkspaceTrust.trust(repo.toFile());
        GitVerdict[] first = new GitVerdict[1];

        SwingUtilities.invokeAndWait(() -> first[0] = WorkspaceTrust.gitVerdict(repo.toFile(), true));

        assertThat(first[0].answer()).isEqualTo(GitAnswer.NOT_YET);
        GitVerdict[] later = new GitVerdict[1];
        long until = System.currentTimeMillis() + 10_000;
        do {
            Thread.sleep(50);
            SwingUtilities.invokeAndWait(() -> later[0] = WorkspaceTrust.gitVerdict(repo.toFile(), false));
        } while (later[0].answer() == GitAnswer.NOT_YET && System.currentTimeMillis() < until);
        assertThat(later[0].answer()).isEqualTo(GitAnswer.RUNS);
    }

    @Test
    @DisplayName("a grant, and a new aim, forget what git said: the next look asks again")
    void aGrantForgetsGitsAnswers() throws Exception {
        Path folder = Files.createDirectories(home.resolve("code/later"));
        WorkspaceTrust.trust(folder.toFile());
        assertThat(WorkspaceTrust.gitVerdict(folder.toFile(), false).answer()).isEqualTo(GitAnswer.NO_REPOSITORY);
        GitFixtures.repository(folder);
        assertThat(WorkspaceTrust.gitVerdict(folder.toFile(), false).answer())
                .as("remembered: a probe does not start git every few seconds").isEqualTo(GitAnswer.NO_REPOSITORY);

        WorkspaceTrust.trust(Files.createDirectories(home.resolve("code/other")).toFile());

        assertThat(WorkspaceTrust.gitVerdict(folder.toFile(), false).answer()).isEqualTo(GitAnswer.RUNS);
    }
}
