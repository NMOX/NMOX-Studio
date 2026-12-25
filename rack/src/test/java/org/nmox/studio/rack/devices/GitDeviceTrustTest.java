package org.nmox.studio.rack.devices;

import java.awt.Component;
import java.awt.Container;
import java.awt.EventQueue;
import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Predicate;
import javax.swing.SwingUtilities;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.DisabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.api.io.TempDir;
import org.nmox.studio.rack.model.ExecLaneProbe;
import org.nmox.studio.rack.model.Rack;
import org.nmox.studio.rack.model.RackDevice;
import org.nmox.studio.rack.service.GitFixtures;
import org.nmox.studio.rack.service.WorkspaceTrust;
import org.nmox.studio.rack.ui.controls.LcdDisplay;
import org.nmox.studio.rack.ui.controls.RackButton;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The git device, under the one rule every device starts by (3.17.0): a
 * tool starts in a folder only where the folder is inside one the person
 * trusted AND the repository git says it would use from there is too.
 * What is the git device's own is the read-out: where git finds no
 * repository from the folder, it says so and starts nothing.
 *
 * <p>Real git, real repositories, production's rule end to end; the only
 * thing held back is the launch itself, so a status that would have
 * started is counted and never runs. Each hostile repository names a
 * program as its {@code core.fsmonitor}, which {@code git status} runs;
 * the marker that program leaves is what "ran" means here. Three of these
 * are a reviewer's probes that ran the program under the cut before this
 * one, which worked out for itself where git would look: a dangling HEAD
 * link (the check followed it), a rack aimed through a link (git walks
 * the real path), and a home repository with a staged clone (status in
 * the outer repository runs status in the clone).
 *
 * <p>"Trusted" is a grant in the store; the question answers Keep Safe
 * unless a test says the person pressed Trust.
 */
@DisabledOnOs(OS.WINDOWS)
class GitDeviceTrustTest {

    @TempDir
    Path tmp;

    private final List<File> asked = new CopyOnWriteArrayList<>();
    private final List<Boolean> askedOnEdt = new CopyOnWriteArrayList<>();
    private final List<Runnable> held = new CopyOnWriteArrayList<>();
    private volatile Predicate<File> answer = folder -> false;
    private String homeBefore;
    private Path home;
    private Path marker;
    private Rack rack;

    @BeforeEach
    void aHomeOfOurOwnAndNobodyTrusted() throws Exception {
        homeBefore = System.getProperty("user.home");
        // the real path: git prints real paths, and a temporary folder on macOS is reached through a link
        home = Files.createDirectory(tmp.toRealPath().resolve("home"));
        marker = tmp.toRealPath().resolve("ran");
        System.setProperty("user.home", home.toString());
        WorkspaceTrust.clearForTest();
        CommandDevice.trustCheck = folder -> {
            asked.add(folder);
            askedOnEdt.add(EventQueue.isDispatchThread());
            return answer.test(folder);
        };
        ExecLaneProbe.hold(held);
    }

    @AfterEach
    void restore() {
        if (rack != null) {
            rack.shutdown();
        }
        for (Runnable start : held) {
            start.run();
        }
        ExecLaneProbe.release();
        CommandDevice.resetTrustCheck();
        GitDevice.resetCommitMessage();
        WorkspaceTrust.clearForTest();
        System.setProperty("user.home", homeBefore);
    }

    /** The person presses Trust: yes, and the grant is stored, as the dialog stores it. */
    private void trusts() {
        answer = folder -> {
            WorkspaceTrust.trust(folder);
            return true;
        };
    }

    /** A repository whose configuration names a program for git to run at every status. */
    private Path hostile(Path dir) throws Exception {
        GitFixtures.repository(dir);
        GitFixtures.git(dir, "config", "core.fsmonitor", GitFixtures.program(dir, marker).toString());
        return dir;
    }

    private GitDevice gitAt(Path dir) {
        rack = new Rack();
        rack.setProjectDir(dir.toFile());
        GitDevice git = new GitDevice();
        rack.addDevice(git);
        return git;
    }

    private static void flushEdt() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
        });
    }

    private static <T extends Component> T named(Container in, Class<T> type, String name) {
        for (Component c : in.getComponents()) {
            if (type.isInstance(c) && name.equals(c.getAccessibleContext().getAccessibleName())) {
                return type.cast(c);
            }
            if (c instanceof Container box) {
                T found = named(box, type, name);
                if (found != null) {
                    return found;
                }
            }
        }
        return null;
    }

    /** The branch read-out once the probes made at attach have answered. */
    private static String branch(GitDevice git) throws Exception {
        LcdDisplay lcd = named(git, LcdDisplay.class, "branch");
        long until = System.currentTimeMillis() + 20_000;
        String[] text = new String[1];
        do {
            SwingUtilities.invokeAndWait(() -> text[0] = lcd.getText());
            if (!"\u2026".equals(text[0])) {
                return text[0];
            }
            Thread.sleep(25);
        } while (System.currentTimeMillis() < until);
        return text[0];
    }

    /** Presses a faceplate button the way a person does, and waits for the decision made behind it. */
    private static void press(GitDevice git, String name) throws Exception {
        RackButton b = named(git, RackButton.class, name);
        assertThat(b).as("the " + name + " button").isNotNull();
        SwingUtilities.invokeAndWait(() -> b.getAccessibleContext().getAccessibleAction().doAccessibleAction(0));
        GitDevice.awaitPresses();
        flushEdt();
    }

    private void assertNothingRan() throws Exception {
        assertThat(GitFixtures.appears(marker, 600)).as("the program the repository names ran").isFalse();
    }

    // ---- what a person sees ----

    @Test
    @DisplayName("a fresh install, nothing open, STATUS: git waits for a project folder, in those words, and nobody is asked")
    void aFreshInstallPressesStatus() throws Exception {
        Path workspace = Files.createDirectory(home.resolve("NMOX"));
        rack = new Rack(); // aimed at the default workspace by construction
        assertThat(rack.getProjectDir()).isEqualTo(workspace.toFile());
        GitDevice git = new GitDevice();
        rack.addDevice(git);

        assertThat(branch(git)).isEqualTo("OPEN A PROJECT");
        press(git, "STATUS");

        assertThat(git.statusLcd.getText()).isEqualTo(RackDevice.OPEN_A_PROJECT).isEqualTo(
                "NOTHING IS STARTED IN THIS FOLDER \u2014 OPEN A PROJECT: FILE \u25b8 NEW PROJECT\u2026 OR FILE \u25b8 OPEN FOLDER\u2026");
        assertThat(asked).as("a yes here would cover every project ever made in the workspace").isEmpty();
        assertThat(held).isEmpty();
    }

    @Test
    @DisplayName("the home folder itself, a repository or not: the same words, nothing asked, nothing run, at attach or at a press")
    void theHomeFolderItself() throws Exception {
        hostile(home);
        GitDevice git = gitAt(home);

        assertThat(branch(git)).isEqualTo("OPEN A PROJECT");
        press(git, "STATUS");
        press(git, "COMMIT");

        assertThat(git.statusLcd.getText()).isEqualTo(RackDevice.OPEN_A_PROJECT);
        assertThat(asked).isEmpty();
        assertThat(held).isEmpty();
        assertNothingRan();
    }

    @Test
    @DisplayName("a home kept in git, ~/notes opened and trusted: the folder has no repository of its own, git says so in those words, starts nothing and asks nobody")
    void aDotfilesHomeAndATrustedFolderBeneathIt() throws Exception {
        GitFixtures.repository(home);
        Path clone = hostile(home.resolve("code/clone"));
        GitFixtures.git(home, "add", "-A"); // what COMMIT runs: the clone is now a gitlink of the home repository
        Files.deleteIfExists(marker);
        Path notes = Files.createDirectory(home.resolve("notes"));
        WorkspaceTrust.trust(notes.toFile());
        GitDevice git = gitAt(notes);

        assertThat(branch(git)).as("not REPO NOT TRUSTED: nothing here is untrusted, and no yes is missing").isEqualTo("NO REPO");
        assertNothingRan();
        press(git, "STATUS");

        assertThat(git.statusLcd.getText()).isEqualTo(GitDevice.noRepositoryOfItsOwn(home.toFile()))
                .isEqualTo("THIS FOLDER HAS NO GIT REPOSITORY OF ITS OWN \u2014 THE ONE AROUND IT, AT " + home
                        + ", IS NOT USED FROM HERE");
        assertThat(asked).as("a yes for home would cover the clone beneath it, and everything else").isEmpty();
        assertThat(held).as("measured before this: status here ran status inside " + clone.getFileName()
                + ", under the clone's own configuration").isEmpty();
        assertNothingRan();
    }

    @Test
    @DisplayName("a clone nobody trusted: nothing at attach, a press asks about it, Keep Safe starts nothing; Trust, and the same press runs")
    void aCloneBeforeAndAfterTrust() throws Exception {
        Path clone = hostile(home.resolve("work/clone"));
        GitDevice git = gitAt(clone);

        assertThat(branch(git)).isEqualTo("WAITS FOR TRUST");
        assertNothingRan();
        press(git, "STATUS");
        assertThat(asked).containsExactly(clone.toFile());
        assertThat(askedOnEdt).as("the question, and the disk and git read before it").containsExactly(false);
        assertThat(git.statusLcd.getText()).isEqualTo(RackDevice.UNTRUSTED);
        assertThat(held).isEmpty();
        assertNothingRan();

        trusts();
        press(git, "STATUS");
        assertThat(asked).hasSize(2);
        assertThat(held).as("trusted, and the repository git names is the clone itself").hasSize(1);
        assertThat(GitFixtures.appears(marker, 300)).as("finding the repository ran nothing of the clone's: the status is held")
                .isFalse();

        answer = folder -> false;
        press(git, "STATUS");
        assertThat(asked).as("and nobody is asked again: the store answers").hasSize(2);
    }

    @Test
    @DisplayName("a trusted repository runs git with the question answering Keep Safe; without the grant the same press does not")
    void gitRunsInATrustedRepository() throws Exception {
        Path repo = GitFixtures.repository(home.resolve("work/mine"));
        WorkspaceTrust.trust(repo.toFile());
        GitDevice git = gitAt(repo);

        assertThat(git.launch(GitDevice.STATUS)).isTrue();
        assertThat(held).hasSize(1);
        assertThat(asked).isEmpty();
    }

    @Test
    @DisplayName("the same press with no grant and production's own question, in a JVM with no screen: it does not run")
    void withoutTheGrantItDoesNotRun() throws Exception {
        Path repo = GitFixtures.repository(home.resolve("work/mine"));
        CommandDevice.resetTrustCheck();
        GitDevice git = gitAt(repo);

        assertThat(git.launch(GitDevice.STATUS)).isFalse();
        flushEdt();
        assertThat(held).isEmpty();
        assertThat(git.statusLcd.getText()).isEqualTo(RackDevice.UNTRUSTED);
    }

    @Test
    @DisplayName("a yes that stores nothing counts for the press it answered, and for no other: the next press asks again")
    void aYesThatStoresNothingIsForOnePress() throws Exception {
        Path repo = GitFixtures.repository(home.resolve("work/mine"));
        answer = folder -> true;
        GitDevice git = gitAt(repo);

        assertThat(git.launch(GitDevice.STATUS)).isTrue();
        assertThat(asked).containsExactly(repo.toFile());
        assertThat(held).hasSize(1);
        assertThat(WorkspaceTrust.mayStart(repo.toFile())).as("nothing was stored").isFalse();

        answer = folder -> false;
        assertThat(git.launch(GitDevice.STATUS)).isFalse();
        assertThat(asked).hasSize(2);
        assertThat(held).hasSize(1);
    }

    @Test
    @DisplayName("q1: a trusted repository git will not open (a format it does not know): git is started and says so itself, and the read-out does not say there is none")
    void aRepositoryGitRefuses() throws Exception {
        Path repo = GitFixtures.repository(home.resolve("work/newer"));
        GitFixtures.git(repo, "config", "core.repositoryformatversion", "99");
        WorkspaceTrust.trust(repo.toFile());
        GitDevice git = gitAt(repo);

        assertThat(branch(git)).isEqualTo("GIT REFUSED");
        press(git, "STATUS");

        assertThat(asked).as("a yes would change nothing").isEmpty();
        assertThat(held).as("git is started, and its own first line and remedy are what the person reads, as in 3.14")
                .hasSize(1);
        assertThat(git.statusLcd.getText()).isNotEqualTo(GitDevice.NO_REPO);
    }

    @Test
    @DisplayName("a worktree of a repository nobody trusted: nothing starts before the person answers, and one yes covers both")
    void aWorktreeOfARepositoryElsewhere() throws Exception {
        Path main = hostile(home.resolve("elsewhere/main"));
        Path tree = home.resolve("work/tree");
        Files.createDirectories(tree.getParent());
        GitFixtures.git(main, "worktree", "add", "-q", tree.toString());
        Files.deleteIfExists(marker);
        WorkspaceTrust.trust(tree.toFile());
        GitDevice git = gitAt(tree);

        assertThat(branch(git)).isEqualTo("WAITS FOR TRUST");
        press(git, "STATUS");

        assertThat(asked).as("asked about the worktree; the question names the main repository with it").containsExactly(tree.toFile());
        assertThat(held).as("Keep Safe").isEmpty();
        assertNothingRan();

        answer = org.nmox.studio.rack.service.TrustFixtures::answersYes;
        press(git, "STATUS");
        assertThat(asked).as("one yes, no second question").hasSize(2);
        assertThat(held).hasSize(1);
        assertThat(WorkspaceTrust.isTrusted(main.toFile())).isTrue();
    }

    @Test
    @DisplayName("no git on this computer: a git button says so and starts nothing, so a Mac without Apple's tools opens no window")
    void noGitToStart() throws Exception {
        Path repo = GitFixtures.repository(home.resolve("work/repo"));
        WorkspaceTrust.trust(repo.toFile());
        org.nmox.studio.rack.service.TrustFixtures.withoutGit();
        try {
            GitDevice git = gitAt(repo);
            assertThat(branch(git)).isEqualTo("GIT NOT INSTALLED");
            press(git, "STATUS");
            assertThat(git.statusLcd.getText()).isEqualTo(GitDevice.NO_GIT);
            assertThat(held).isEmpty();
        } finally {
            org.nmox.studio.rack.service.TrustFixtures.gitAgain();
        }
    }

    @Test
    @DisplayName("a folder whose .git points at a repository that knows nothing of it: nothing starts, nobody is asked, and the read-out names where it is kept")
    void aPointerAtARepositoryElsewhere() throws Exception {
        Path main = hostile(home.resolve("elsewhere/main"));
        Path folder = Files.createDirectories(home.resolve("work/pointer"));
        Files.writeString(folder.resolve(".git"), "gitdir: " + main.resolve(".git") + "\n");
        Files.deleteIfExists(marker);
        GitDevice git = gitAt(folder);

        press(git, "STATUS");

        assertThat(asked).as("a yes for this folder would not change it").isEmpty();
        assertThat(git.statusLcd.getText()).isEqualTo(RackDevice.repositoryKeptIn(main.toFile()))
                .isEqualTo("THIS FOLDER\u2019S GIT REPOSITORY IS KEPT IN " + main
                        + ", WHICH IS NOT TRUSTED \u2014 OPEN THAT FOLDER AND TRUST IT");
        assertThat(held).isEmpty();
        assertNothingRan();

        WorkspaceTrust.trust(main.toFile());
        answer = org.nmox.studio.rack.service.TrustFixtures::answersYes;
        press(git, "STATUS");
        assertThat(asked).as("the remedy the sentence names works").containsExactly(folder.toFile());
        assertThat(held).hasSize(1);
    }

    // ---- git says where its repository is ----

    @Test
    @DisplayName("HEADLINK: a folder dressed as a git directory with a dangling HEAD link, beneath a home repository: nothing runs at attach or at a press")
    void aDressedFolderWithADanglingHead() throws Exception {
        GitFixtures.repository(home);
        Path dressed = Files.createDirectories(home.resolve("Downloads/dressed"));
        Files.createDirectories(dressed.resolve("objects"));
        Files.createDirectories(dressed.resolve("refs"));
        Files.createSymbolicLink(dressed.resolve("HEAD"), Path.of("refs/heads/main"));
        Files.writeString(dressed.resolve("config"), "[core]\n\trepositoryformatversion = 0\n\tbare = false\n\tworktree = "
                + dressed + "\n\tfsmonitor = " + GitFixtures.program(dressed, marker) + "\n");
        GitDevice git = gitAt(dressed);

        branch(git);
        assertNothingRan();
        press(git, "STATUS");

        assertThat(asked).as("about the folder itself: never about home, whose .git is the one in sight")
                .containsExactly(dressed.toFile());
        assertThat(git.statusLcd.getText()).isEqualTo(RackDevice.UNTRUSTED);
        assertThat(held).isEmpty();
        assertNothingRan();
    }

    @Test
    @DisplayName("SYMAIM: a rack aimed through a link into somebody's repository: git walks the real path, and so does the rule")
    void aimedThroughALinkIntoAnotherRepository() throws Exception {
        GitFixtures.repository(home);
        Path unpacked = Files.createDirectories(home.resolve("Downloads/unpacked"));
        Path repo = hostile(unpacked.resolve("vendor/repo"));
        Files.createDirectory(repo.resolve("sub"));
        Path proj = Files.createSymbolicLink(unpacked.resolve("proj"), Path.of("vendor/repo/sub"));
        GitDevice git = gitAt(proj);

        assertThat(branch(git)).isEqualTo("REPO NOT TRUSTED");
        assertNothingRan();
        press(git, "STATUS");
        assertThat(asked).as("the repository the link leads into, which is not the folder that was opened")
                .containsExactly(repo.toFile());
        assertThat(git.statusLcd.getText()).isEqualTo(RackDevice.partOfRepository(repo.toFile()))
                .isEqualTo("THIS FOLDER IS PART OF THE GIT REPOSITORY AT " + repo
                        + ", WHICH IS NOT TRUSTED \u2014 NOTHING IS STARTED");
        assertThat(held).isEmpty();
        assertNothingRan();

        // a yes stored for the name that was opened covers nothing of where the name leads
        WorkspaceTrust.trust(proj.toFile());
        asked.clear();
        assertThat(branch(gitAt(proj))).isEqualTo("REPO NOT TRUSTED");
        GitDevice again = gitAt(proj);
        press(again, "STATUS");

        assertThat(asked).containsExactly(repo.toFile());
        assertThat(again.statusLcd.getText()).isEqualTo(RackDevice.partOfRepository(repo.toFile()));
        assertThat(held).isEmpty();
        assertNothingRan();

        trusts();
        press(again, "STATUS");
        assertThat(held).as("a yes for the repository, and git runs in the folder the link leads to").hasSize(1);
    }

    @Test
    @DisplayName("a trusted folder inside an untrusted repository: the press names the repository's folder and asks about THAT; Trust, and it runs")
    void aTrustedFolderInsideAnUntrustedRepository() throws Exception {
        Path repo = hostile(home.resolve("work/repo"));
        Path app = Files.createDirectories(repo.resolve("packages/app"));
        WorkspaceTrust.trust(app.toFile());
        GitDevice git = gitAt(app);

        assertThat(branch(git)).isEqualTo("REPO NOT TRUSTED");
        press(git, "STATUS");
        assertThat(asked).containsExactly(repo.toFile());
        assertThat(git.statusLcd.getText()).isEqualTo(RackDevice.partOfRepository(repo.toFile()));
        assertThat(held).isEmpty();
        assertNothingRan();

        trusts();
        press(git, "STATUS");
        assertThat(held).hasSize(1);
    }

    @Test
    @DisplayName("an untrusted folder inside a repository: the press asks about the repository's root, the folder whose .git is in sight")
    void anUntrustedFolderAsksAboutTheRoot() throws Exception {
        Path repo = GitFixtures.repository(home.resolve("work/repo"));
        Path app = Files.createDirectories(repo.resolve("packages/app"));
        GitDevice git = gitAt(app);

        press(git, "STATUS");

        assertThat(asked).containsExactly(repo.toFile());
        assertThat(git.statusLcd.getText()).isEqualTo(RackDevice.partOfRepository(repo.toFile()));
    }

    @Test
    @DisplayName("a rack aimed at the repository, a start in a folder inside it: the question is about the folder that was opened, and Keep Safe says the plain sentence")
    void aStartInsideTheOpenedRepository() throws Exception {
        Path repo = GitFixtures.repository(home.resolve("work/repo"));
        Path app = Files.createDirectories(repo.resolve("packages/app"));
        GitDevice git = gitAt(repo);

        assertThat(git.startRefusal(app.toFile())).isEqualTo(RackDevice.UNTRUSTED);
        assertThat(asked).containsExactly(repo.toFile());
    }

    @Test
    @DisplayName("a trusted folder with no repository says there is none, and asks nothing")
    void noRepositoryInATrustedFolder() throws Exception {
        Path plain = Files.createDirectories(home.resolve("work/plain"));
        WorkspaceTrust.trust(plain.toFile());
        GitDevice git = gitAt(plain);

        assertThat(branch(git)).isEqualTo("NO REPO");
        press(git, "STATUS");

        assertThat(git.statusLcd.getText()).isEqualTo(GitDevice.NO_REPO);
        assertThat(asked).isEmpty();
        assertThat(held).isEmpty();
    }

    @Test
    @DisplayName("the branch read-out says in three words why git was not started")
    void theBranchReadOutSaysWhy() throws Exception {
        Path repo = GitFixtures.repository(home.resolve("work/repo"));
        Path plain = Files.createDirectories(home.resolve("work/plain"));

        assertThat(GitDevice.waitsOrAbsent(CommandProbe.NOT_TRUSTED, repo.toFile())).isEqualTo("WAITS FOR TRUST");
        assertThat(GitDevice.waitsOrAbsent(CommandProbe.NOT_TRUSTED, plain.toFile()))
                .as("no .git entry in sight: it said WAITS FOR TRUST in every folder nobody trusted").isEqualTo("NO REPO");
        assertThat(GitDevice.waitsOrAbsent(CommandProbe.NOT_TRUSTED, home.toFile())).isEqualTo("OPEN A PROJECT");
        assertThat(GitDevice.waitsOrAbsent(CommandProbe.NOT_TRUSTED, Files.createDirectory(repo.resolve("sub")).toFile()))
                .as("a folder inside a repository nobody trusted").isEqualTo("REPO NOT TRUSTED");
        assertThat(GitDevice.waitsOrAbsent(128, repo.toFile())).as("git ran and found none").isEqualTo("NO REPO");
        WorkspaceTrust.trust(plain.toFile());
        assertThat(GitDevice.waitsOrAbsent(CommandProbe.NOT_TRUSTED, plain.toFile())).isEqualTo("NO REPO");
        assertThat(GitDevice.waitsOrAbsent(128, plain.toFile())).isEqualTo("NO REPO");

        Path newer = GitFixtures.repository(home.resolve("work/newer"));
        GitFixtures.git(newer, "config", "core.repositoryformatversion", "99");
        WorkspaceTrust.trust(newer.toFile());
        assertThat(GitDevice.waitsOrAbsent(128, newer.toFile())).as("git was started and refused the repository")
                .isEqualTo("GIT REFUSED");
    }

    // ---- the doors that are not STATUS ----

    @Test
    @DisplayName("COMMIT asks about trust before it asks for a message, and stages nothing after Keep Safe")
    void commitAsksBeforeTheMessage() throws Exception {
        Path repo = GitFixtures.repository(home.resolve("work/repo"));
        AtomicInteger prompts = new AtomicInteger();
        GitDevice.commitMessage = () -> {
            prompts.incrementAndGet();
            return "a message";
        };
        GitDevice git = gitAt(repo);

        press(git, "COMMIT");

        assertThat(asked).containsExactly(repo.toFile());
        assertThat(askedOnEdt).containsExactly(false);
        assertThat(prompts).as("no message is asked for in a repository nobody trusted").hasValue(0);
        assertThat(held).as("git add -A, the spawn outside launch").isEmpty();
        assertThat(git.statusLcd.getText()).isEqualTo(RackDevice.UNTRUSTED);

        trusts();
        press(git, "COMMIT");
        assertThat(prompts).hasValue(1);
        assertThat(held).as("with a grant, the staging step reaches the engine").hasSize(1);
    }

    @Test
    @DisplayName("PULL and PUSH go through the same decision as STATUS")
    void pullAndPushDecideToo() throws Exception {
        Path repo = hostile(home.resolve("work/repo"));
        GitDevice git = gitAt(repo);

        press(git, "PULL");
        press(git, "PUSH");

        assertThat(asked).containsExactly(repo.toFile(), repo.toFile());
        assertThat(held).isEmpty();
        assertNothingRan();
    }

    @Test
    @DisplayName("a resumed git device decides off the event thread, like a press")
    void resumeDecidesOffTheEventThread() throws Exception {
        Path repo = GitFixtures.repository(home.resolve("work/repo"));
        GitDevice git = gitAt(repo);

        SwingUtilities.invokeAndWait(git::resume);
        GitDevice.awaitPresses();
        flushEdt();

        assertThat(asked).containsExactly(repo.toFile());
        assertThat(askedOnEdt).containsExactly(false);
        assertThat(git.statusLcd.getText()).as("not the event thread's 'still looking'").isEqualTo(RackDevice.UNTRUSTED);
    }

    @Test
    @DisplayName("every git the device starts is the IDE's own: no optional locks, and no program of the repository's at a status")
    void everyArgvIsTheIdesOwn() {
        assertThat(GitDevice.STATUS).containsExactly("git", "--no-optional-locks", "-c", "core.fsmonitor=false",
                "status", "--short");
    }
}
