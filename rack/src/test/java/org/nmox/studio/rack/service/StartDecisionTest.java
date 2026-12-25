package org.nmox.studio.rack.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import javax.swing.SwingUtilities;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.DisabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.api.io.TempDir;
import org.nmox.studio.rack.service.WorkspaceTrust.Git;
import org.nmox.studio.rack.service.WorkspaceTrust.Start;
import org.nmox.studio.rack.service.WorkspaceTrust.StartAnswer;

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
class StartDecisionTest {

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
        GitWhere.resetAsk();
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
    @DisplayName("a trusted repository: a tool starts, git has its repository; untrusted, the folder itself is asked about")
    void aTrustedRepositoryStarts() throws Exception {
        Path repo = GitFixtures.repository(home.resolve("code/mine"));

        assertThat(start(repo)).isEqualTo(asks(repo.toFile(), false));
        assertThat(WorkspaceTrust.mayStart(repo.toFile())).isFalse();
        assertThat(WorkspaceTrust.gitMayRun(repo.toFile())).isFalse();

        WorkspaceTrust.trust(repo.toFile());

        assertThat(start(repo)).isEqualTo(starts(Git.HERE, null));
        assertThat(WorkspaceTrust.mayStart(repo.resolve(".").toFile())).isTrue();
        assertThat(WorkspaceTrust.gitMayRun(repo.toFile())).isTrue();
        assertThat(WorkspaceTrust.gitMayRun(Files.createDirectories(repo.resolve("src/deep")).toFile())).isTrue();
    }

    @Test
    @DisplayName("a trusted folder with no repository: a tool starts, and git has nothing of its own to work in")
    void noRepository() throws Exception {
        Path plain = Files.createDirectories(home.resolve("code/plain"));
        WorkspaceTrust.trust(plain.toFile());

        assertThat(start(plain)).isEqualTo(starts(Git.NONE, null));
        assertThat(WorkspaceTrust.mayStart(plain.toFile())).isTrue();
        assertThat(WorkspaceTrust.gitMayRun(plain.toFile())).isFalse();
        assertThat(start(plain.resolve("missing"))).as("a folder that is not there yet, inside a trusted one: the store's answer")
                .isEqualTo(new Start(StartAnswer.STARTS, null, Git.NOT_ASKED, "", false));
        assertThat(start(home.resolve("code/missing")).answer()).isEqualTo(StartAnswer.ASK);
        assertThat(WorkspaceTrust.start(null, true).answer()).isEqualTo(StartAnswer.ASK);
        assertThat(WorkspaceTrust.mayStart(null)).isFalse();
        assertThat(WorkspaceTrust.gitMayRun(null)).isFalse();
    }

    @Test
    @DisplayName("the home folder itself and the default workspace itself: never, nobody asked, repository or not")
    void theOwnFoldersNeverStart() throws Exception {
        GitFixtures.repository(home);
        Path workspace = Files.createDirectories(home.resolve("NMOX"));

        assertThat(start(home)).isEqualTo(new Start(StartAnswer.NEVER, home.toFile(), Git.NOT_ASKED, "", false));
        assertThat(start(workspace)).isEqualTo(new Start(StartAnswer.NEVER, workspace.toFile(), Git.NOT_ASKED, "", false));
        assertThat(start(tmp).answer()).as("a folder above home is nobody's to say yes to").isEqualTo(StartAnswer.NEVER);
        assertThat(WorkspaceTrust.gitMayRun(home.toFile())).isFalse();
        assertThat(WorkspaceTrust.mayStart(workspace.toFile())).isFalse();
    }

    @Test
    @DisplayName("q2: a home folder kept in git, ~/notes opened: asked about notes (never about home); trusted, tools start and the home repository is not notes' own")
    void aHomeRepositoryIsNotEveryFoldersRepository() throws Exception {
        GitFixtures.repository(home);
        Path notes = Files.createDirectories(home.resolve("notes"));

        assertThat(start(notes)).as("the repository around it is home, which nobody is asked about: the folder itself")
                .isEqualTo(asks(notes.toFile(), false));

        WorkspaceTrust.trust(notes.toFile());

        assertThat(start(notes)).as("git is kept from looking above notes, so from here there is no repository;"
                + " the one around it is named for whoever wants to say so")
                .isEqualTo(starts(Git.NONE, GitFixtures.real(home)));
        assertThat(WorkspaceTrust.mayStart(notes.toFile())).isTrue();
        assertThat(WorkspaceTrust.gitMayRun(notes.toFile())).isFalse();
    }

    @Test
    @DisplayName("p3: a trusted folder inside somebody's repository: nothing starts until that repository is trusted, and it is the one asked about")
    void aTrustedFolderInsideAnUntrustedRepository() throws Exception {
        Path repo = GitFixtures.repository(home.resolve("code/theirs"));
        Path web = Files.createDirectories(repo.resolve("packages/web"));

        assertThat(start(web)).as("untrusted: one question, about the repository the folder is part of")
                .isEqualTo(asks(GitFixtures.real(repo), true));

        WorkspaceTrust.trust(web.toFile());

        assertThat(start(web)).as("a tool that finds the repository by itself would run git there: still that question")
                .isEqualTo(asks(GitFixtures.real(repo), true));
        assertThat(WorkspaceTrust.mayStart(web.toFile())).isFalse();

        WorkspaceTrust.trust(repo.toFile());

        assertThat(start(web)).isEqualTo(starts(Git.HERE, null));
    }

    @Test
    @DisplayName("a trusted repository inside somebody else's repository is its own: git and every tool find the nearer one first")
    void aTrustedRepositoryInsideAnotherIsItsOwn() throws Exception {
        Path outer = GitFixtures.repository(home.resolve("code/outer"));
        Path inner = GitFixtures.repository(outer.resolve("vendor/inner"));
        WorkspaceTrust.trust(inner.toFile());

        assertThat(start(inner)).isEqualTo(starts(Git.HERE, null));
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
    @DisabledOnOs(OS.WINDOWS) // the fixture is made by hand from a path written into a file
    @DisplayName("each of the three folders git reads from must be inside a trusted folder: the common directory alone elsewhere")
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

        assertThat(start(folder)).as("the git directory and the top level are the trusted folder's own")
                .isEqualTo(outside(GitFixtures.real(theirs)));
    }

    @Test
    @DisabledOnOs(OS.WINDOWS)
    @DisplayName("the git directory alone elsewhere, over a common directory of the folder's own")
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

        assertThat(start(folder)).isEqualTo(outside(GitFixtures.real(gitDir)));
    }

    @Test
    @DisabledOnOs(OS.WINDOWS)
    @DisplayName("the work tree alone above: the git directory is inside the trusted folder and the tree it serves begins above it")
    void aTopLevelAboveTheTrustedFolder() throws Exception {
        Path repo = GitFixtures.repository(home.resolve("code/wide"));
        Path web = Files.createDirectories(repo.resolve("web"));
        Path gitDir = Files.move(repo.resolve(".git"), web.resolve("gd"));
        Files.writeString(repo.resolve(".git"), "gitdir: " + gitDir.toRealPath() + "\n");
        WorkspaceTrust.trust(web.toFile());

        assertThat(start(web)).as("the repository whose entry is in sight above the trusted folder is asked about")
                .isEqualTo(asks(GitFixtures.real(repo), true));
    }

    @Test
    @DisabledOnOs(OS.WINDOWS) // making a link needs a privilege there
    @DisplayName("a rack aimed through a link at a trusted project starts: ordinary use")
    void aLinkIntoATrustedFolder() throws Exception {
        Path repo = GitFixtures.repository(home.resolve("code/mine"));
        Path link = Files.createSymbolicLink(home.resolve("shortcut"), repo);
        WorkspaceTrust.trust(repo.toFile());

        assertThat(start(link)).isEqualTo(starts(Git.HERE, null));
    }

    @Test
    @DisabledOnOs(OS.WINDOWS)
    @DisplayName("a yes given to a project opened through a link covers the project the link leads to")
    void aYesGivenThroughALink() throws Exception {
        Path repo = GitFixtures.repository(home.resolve("code/mine"));
        Path link = Files.createSymbolicLink(home.resolve("shortcut"), repo);
        WorkspaceTrust.trust(link.toFile());

        assertThat(start(link)).isEqualTo(starts(Git.HERE, null));
    }

    @Test
    @DisabledOnOs(OS.WINDOWS)
    @DisplayName("p4: a link INSIDE a trusted project that leads out of it is not covered: asked about where it leads")
    void aLinkOutOfATrustedFolder() throws Exception {
        Path repo = GitFixtures.repository(home.resolve("code/mine"));
        Path outside = GitFixtures.repository(tmp.resolve("elsewhere/theirs"));
        // tmp is above home in this fixture, and nobody is asked about a folder above home:
        // the place it leads to must be one that could be asked about
        Path beside = GitFixtures.repository(home.resolve("other/theirs"));
        Files.createSymbolicLink(repo.resolve("vendor"), beside);
        Files.createSymbolicLink(repo.resolve("far"), outside);
        WorkspaceTrust.trust(repo.toFile());

        assertThat(WorkspaceTrust.isTrusted(repo.resolve("vendor").toFile())).as("its name is inside, and it is not").isFalse();
        assertThat(start(repo.resolve("vendor"))).isEqualTo(asks(GitFixtures.real(beside), false));
        assertThat(WorkspaceTrust.mayStart(repo.resolve("vendor").toFile())).isFalse();
        assertThat(WorkspaceTrust.gitMayRun(repo.resolve("vendor").toFile())).isFalse();
        assertThat(start(repo.resolve("far")).answer()).isEqualTo(StartAnswer.ASK);
    }

    // ---- git could not say ----

    @Test
    @DisplayName("q1: a trusted repository git will not open (a format it does not know): tools start, and git's own line is kept to be shown")
    void aRepositoryGitWillNotOpen() throws Exception {
        Path repo = GitFixtures.repository(home.resolve("code/mine"));
        WorkspaceTrust.trust(repo.toFile());
        GitFixtures.git(repo, "config", "core.repositoryformatversion", "99");

        Start decided = start(repo);

        assertThat(decided).isEqualTo(new Start(StartAnswer.STARTS, null, Git.COULD_NOT_SAY,
                "fatal: Expected git repo version <= 1, found 99", false));
        assertThat(WorkspaceTrust.mayStart(repo.toFile())).as("the folder is trusted: a yes changes nothing, so none is asked for").isTrue();
        assertThat(WorkspaceTrust.gitMayRun(repo.toFile())).isFalse();
    }

    @Test
    @DisabledOnOs(OS.WINDOWS) // git's own test switch for "owned by somebody else"
    @DisplayName("a real safe.directory refusal: git's first line, with the path it names, reaches the decision")
    void aRepositoryOwnedBySomebodyElse() throws Exception {
        Path repo = GitFixtures.repository(home.resolve("code/shared"));
        WorkspaceTrust.trust(repo.toFile());
        GitWhere.ask = (real, ceiling) -> GitWhere.askGit(real, ceiling, environment -> {
            environment.put("GIT_TEST_ASSUME_DIFFERENT_OWNER", "1");
            environment.put("GIT_CONFIG_NOSYSTEM", "1");
            environment.put("GIT_CONFIG_GLOBAL", "/dev/null"); // this machine's safe.directory is not the test's
        });

        Start decided = start(repo);

        assertThat(decided.answer()).isEqualTo(StartAnswer.STARTS);
        assertThat(decided.git()).isEqualTo(Git.COULD_NOT_SAY);
        assertThat(decided.said()).isEqualTo("fatal: detected dubious ownership in repository at '"
                + GitFixtures.real(repo) + "'");
    }

    @Test
    @DisplayName("git that is not installed: tools start (they cannot start it either), and there is no line to show")
    void noGitAtAll() throws Exception {
        Path repo = GitFixtures.repository(home.resolve("code/mine"));
        WorkspaceTrust.trust(repo.toFile());
        GitWhere.ask = (real, ceiling) -> GitWhere.Answer.of(GitWhere.Kind.NO_GIT);

        assertThat(start(repo)).isEqualTo(new Start(StartAnswer.STARTS, null, Git.NOT_INSTALLED, "", false));
    }

    @Test
    @DisplayName("git that did not answer, or answered in a shape that cannot be read: UNSURE, nothing starts, each alone")
    void gitThatDidNotSay() throws Exception {
        Path repo = GitFixtures.repository(home.resolve("code/mine"));
        WorkspaceTrust.trust(repo.toFile());
        List<String> said = new CopyOnWriteArrayList<>();
        SpokenRefusal.heard = said::add;
        Start unsure = new Start(StartAnswer.UNSURE, GitFixtures.real(repo), Git.COULD_NOT_SAY, "", false);

        GitWhere.ask = (real, ceiling) -> GitWhere.Answer.of(GitWhere.Kind.SILENT);
        assertThat(start(repo)).isEqualTo(unsure);
        assertThat(WorkspaceTrust.mayStart(repo.toFile())).isFalse();

        GitWhere.ask = (real, ceiling) -> GitWhere.Answer.of(GitWhere.Kind.UNREADABLE);
        assertThat(start(repo)).isEqualTo(unsure);
        assertThat(WorkspaceTrust.requestTrust(repo.toFile())).isFalse();
        assertThat(said).containsExactly("Nothing is started in " + repo
                + ": git did not say where this folder\u2019s repository is. Try again.");
    }

    @Test
    @DisplayName("M35: a git that did not answer is not remembered as an answer: the next look asks again")
    void silenceIsNotRemembered() throws Exception {
        Path repo = GitFixtures.repository(home.resolve("code/mine"));
        WorkspaceTrust.trust(repo.toFile());
        AtomicInteger asked = new AtomicInteger();
        GitWhere.ask = (real, ceiling) -> asked.incrementAndGet() == 1
                ? GitWhere.Answer.of(GitWhere.Kind.SILENT) : GitWhere.askGit(real, ceiling, environment -> {
                });

        assertThat(WorkspaceTrust.start(repo.toFile(), false).answer()).isEqualTo(StartAnswer.UNSURE);
        assertThat(WorkspaceTrust.start(repo.toFile(), false)).as("not fresh, and still asked again").isEqualTo(starts(Git.HERE, null));
        assertThat(asked).hasValue(2);

        assertThat(WorkspaceTrust.start(repo.toFile(), false)).isEqualTo(starts(Git.HERE, null));
        assertThat(asked).as("an answer git gave IS remembered: a look does not start git every time").hasValue(2);
        assertThat(WorkspaceTrust.start(repo.toFile(), true)).isEqualTo(starts(Git.HERE, null));
        assertThat(asked).as("a press asks again").hasValue(3);
    }

    // ---- what is remembered, and when it is looked at again ----

    @Test
    @DisplayName("p5: a repository made after the first look (git init in a terminal) is seen by the next look, pressed or not")
    void aRepositoryMadeLaterIsSeen() throws Exception {
        Path plain = Files.createDirectories(home.resolve("code/plain"));
        WorkspaceTrust.trust(plain.toFile());
        assertThat(WorkspaceTrust.start(plain.toFile(), false)).isEqualTo(starts(Git.NONE, null));

        GitFixtures.repository(plain);

        assertThat(WorkspaceTrust.start(plain.toFile(), false)).as("not a press: what is in sight changed, so git is asked again")
                .isEqualTo(starts(Git.HERE, null));
    }

    @Test
    @DisplayName("p5: on the event thread too, once what it last saw is a few seconds old")
    void theEventThreadLooksAgain() throws Exception {
        Path plain = Files.createDirectories(home.resolve("code/plain"));
        WorkspaceTrust.trust(plain.toFile());
        Start[] seen = new Start[3];
        SwingUtilities.invokeAndWait(() -> seen[0] = WorkspaceTrust.start(plain.toFile(), false));
        GitFixtures.repository(plain);
        SwingUtilities.invokeAndWait(() -> seen[1] = WorkspaceTrust.start(plain.toFile(), false));
        Thread.sleep(3_200);
        SwingUtilities.invokeAndWait(() -> seen[2] = WorkspaceTrust.start(plain.toFile(), false));

        assertThat(seen[0]).isEqualTo(starts(Git.NONE, null));
        assertThat(seen[1]).as("within three seconds a look goes by what it saw").isEqualTo(starts(Git.NONE, null));
        assertThat(seen[2]).isEqualTo(starts(Git.HERE, null));
    }

    @Test
    @DisplayName("a press on the event thread looks now, whatever was seen a moment ago")
    void aPressOnTheEventThreadLooksNow() throws Exception {
        Path plain = Files.createDirectories(home.resolve("code/plain"));
        WorkspaceTrust.trust(plain.toFile());
        Start[] seen = new Start[2];
        SwingUtilities.invokeAndWait(() -> seen[0] = WorkspaceTrust.start(plain.toFile(), false));
        GitFixtures.repository(plain);

        SwingUtilities.invokeAndWait(() -> seen[1] = WorkspaceTrust.start(plain.toFile(), true));

        assertThat(seen[0]).isEqualTo(starts(Git.NONE, null));
        assertThat(seen[1]).isEqualTo(starts(Git.HERE, null));
    }

    @Test
    @DisplayName("the event thread never waits out a slow git: a press is told NOT YET, a look shows what was last known, and the answer arrives behind it")
    void theEventThreadDoesNotWaitForASlowGit() throws Exception {
        Path repo = GitFixtures.repository(home.resolve("code/mine"));
        WorkspaceTrust.trust(repo.toFile());
        Start[] seen = new Start[4];
        SwingUtilities.invokeAndWait(() -> seen[0] = WorkspaceTrust.start(repo.toFile(), true));
        assertThat(seen[0]).isEqualTo(starts(Git.HERE, null));

        CountDownLatch release = new CountDownLatch(1);
        GitWhere.ask = (real, ceiling) -> {
            try {
                release.await(30, TimeUnit.SECONDS);
            } catch (InterruptedException ex) {
                Thread.currentThread().interrupt();
            }
            return GitWhere.Answer.of(GitWhere.Kind.NONE);
        };
        try {
            long before = System.nanoTime();
            SwingUtilities.invokeAndWait(() -> seen[1] = WorkspaceTrust.start(repo.toFile(), true));
            long pressMs = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - before);
            assertThat(seen[1]).as("a press does not act on what was known before it")
                    .isEqualTo(new Start(StartAnswer.NOT_YET, null, Git.NOT_ASKED, "", false));
            assertThat(pressMs).isBetween((long) WorkspaceTrust.EDT_WAIT_PRESS_MS - 200, 10_000L);

            Path other = Files.createDirectories(repo.resolve("sub"));
            SwingUtilities.invokeAndWait(() -> seen[2] = WorkspaceTrust.start(other.toFile(), false));
            assertThat(seen[2].answer()).as("a look with nothing known yet").isEqualTo(StartAnswer.NOT_YET);
        } finally {
            release.countDown();
        }
        long until = System.currentTimeMillis() + 10_000;
        do {
            Thread.sleep(50);
            SwingUtilities.invokeAndWait(() -> seen[3] = WorkspaceTrust.start(repo.toFile(), true));
        } while (seen[3].answer() == StartAnswer.NOT_YET && System.currentTimeMillis() < until);
        assertThat(seen[3].answer()).isEqualTo(StartAnswer.STARTS);
    }

    @Test
    @DisplayName("a yes, and a new aim, forget what git said: the next look asks again")
    void aYesAndAnAimForgetGitsAnswers() throws Exception {
        Path folder = GitFixtures.repository(home.resolve("code/later"));
        WorkspaceTrust.trust(folder.toFile());
        AtomicInteger asked = new AtomicInteger();
        GitWhere.ask = (real, ceiling) -> {
            asked.incrementAndGet();
            return GitWhere.Answer.of(GitWhere.Kind.NONE);
        };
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
