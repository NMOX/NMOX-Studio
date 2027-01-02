package org.nmox.studio.core.trust;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import javax.swing.SwingUtilities;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.DisabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.api.io.TempDir;
import org.nmox.studio.core.trust.GitWhere.Answer;
import org.nmox.studio.core.trust.GitWhere.Kind;
import org.nmox.studio.core.trust.TrustRule.Git;
import org.nmox.studio.core.trust.TrustRule.Start;
import org.nmox.studio.core.trust.TrustRule.StartAnswer;

/**
 * A git that is slow, and one that is not there (3.17.0's review). Where
 * git took longer than a press waits, every press threw the last answer
 * away and asked again: "press again" without end, on one lane that a
 * silent disk held for every other folder. And git was started on every
 * press of every button, a repository in sight or not.
 */
class SlowAndAbsentGitTest {

    @TempDir
    Path tmp;

    private String homeBefore;
    private Path home;
    private final AtomicInteger asked = new AtomicInteger();
    private final List<CountDownLatch> latches = new java.util.concurrent.CopyOnWriteArrayList<>();

    @BeforeEach
    void aHomeOfOurOwn() throws Exception {
        homeBefore = System.getProperty("user.home");
        home = Files.createDirectory(tmp.toRealPath().resolve("home"));
        System.setProperty("user.home", home.toString());
        TrustRule.clearForTest();
    }

    @AfterEach
    void restore() {
        latches.forEach(CountDownLatch::countDown);
        GitWhere.resetAsk();
        TrustRule.clearForTest();
        System.setProperty("user.home", homeBefore);
    }

    /** A trusted folder with a {@code .git} in sight. */
    private File trusted(String name) throws Exception {
        Path folder = Files.createDirectories(home.resolve(name));
        Files.createDirectories(folder.resolve(".git"));
        TrustRule.trust(folder.toFile());
        return folder.toFile();
    }

    /** A git that answers {@code kind} once the latch this hands back is released, and at once after that. */
    private CountDownLatch slow(Kind kind) {
        CountDownLatch release = new CountDownLatch(1);
        latches.add(release);
        GitWhere.ask = (real, ceiling) -> {
            count(real);
            try {
                release.await(30, TimeUnit.SECONDS);
            } catch (InterruptedException ex) {
                Thread.currentThread().interrupt();
            }
            return Answer.of(kind);
        };
        return release;
    }

    /** Counts a question about this test's own home. One the test before it asked may arrive only now. */
    private void count(File folder) {
        if (folder.toPath().startsWith(home)) {
            asked.incrementAndGet();
        }
    }

    private static Start press(File folder) throws Exception {
        AtomicReference<Start> answer = new AtomicReference<>();
        SwingUtilities.invokeAndWait(() -> answer.set(TrustRule.start(folder, true)));
        return answer.get();
    }

    /** Waits until the answer the last press was owed has arrived. */
    private static void arrived() throws Exception {
        Thread.sleep(300);
    }

    @Test
    @DisplayName("the press after NOT YET uses the answer that arrived behind it: git is asked once, however slow it is")
    void theNextPressUsesTheAnswerThatArrived() throws Exception {
        File folder = trusted("x");
        CountDownLatch release = slow(Kind.NONE);

        assertThat(press(folder).answer()).isEqualTo(StartAnswer.NOT_YET);
        release.countDown();
        arrived();
        slow(Kind.NONE); // from here on a git that is asked again does not answer in time

        assertThat(press(folder).answer()).isEqualTo(StartAnswer.STARTS);
        assertThat(asked).hasValue(1);
        assertThat(press(folder).answer()).as("that answer was owed once: the press after it asks afresh").isEqualTo(StartAnswer.NOT_YET);
        assertThat(asked).hasValue(2);
    }

    @Test
    @DisplayName("pressing again while git is still being asked waits for that answer and starts no second git")
    void pressedAgainAtOnce() throws Exception {
        File folder = trusted("x");
        CountDownLatch release = slow(Kind.NONE);

        assertThat(press(folder).answer()).isEqualTo(StartAnswer.NOT_YET);
        assertThat(press(folder).answer()).isEqualTo(StartAnswer.NOT_YET);
        new Thread(() -> {
            try {
                Thread.sleep(300);
            } catch (InterruptedException ex) {
                Thread.currentThread().interrupt();
            }
            release.countDown();
        }).start();

        assertThat(press(folder).answer()).isEqualTo(StartAnswer.STARTS);
        assertThat(asked).hasValue(1);
    }

    @Test
    @DisplayName("an answer that arrived is not used once the folder's .git is another one: git is asked again")
    void notWhenTheRepositoryChanged() throws Exception {
        File folder = trusted("x");
        CountDownLatch release = slow(Kind.NONE);
        assertThat(press(folder).answer()).isEqualTo(StartAnswer.NOT_YET);
        release.countDown();
        arrived();

        Files.delete(folder.toPath().resolve(".git"));
        Files.writeString(folder.toPath().resolve(".git"), "gitdir: " + home.resolve("elsewhere") + "\n");
        GitWhere.ask = (real, ceiling) -> {
            count(real);
            return Answer.of(Kind.SILENT);
        };

        assertThat(press(folder).answer()).isEqualTo(StartAnswer.UNSURE);
        assertThat(asked).hasValue(2);
    }

    @Test
    @DisplayName("a repository pointed elsewhere while git was being asked: git is asked again before anything starts")
    void notWhenItChangedWhileGitWasAsked() throws Exception {
        File folder = trusted("x");
        GitWhere.ask = (real, ceiling) -> {
            if (asked.incrementAndGet() == 1) {
                try {
                    Files.delete(real.toPath().resolve(".git"));
                    Files.writeString(real.toPath().resolve(".git"), "gitdir: /nowhere\n");
                } catch (java.io.IOException ex) {
                    throw new java.io.UncheckedIOException(ex);
                }
                return Answer.of(Kind.NONE);
            }
            return Answer.of(Kind.SILENT);
        };

        assertThat(TrustRule.start(folder, true).answer()).isEqualTo(StartAnswer.UNSURE);
    }

    @Test
    @DisplayName("an answer asked for before everything was forgotten (a yes was stored, the rack aimed again) is used once and not kept")
    void notKeptWhenForgottenWhileGitWasAsked() throws Exception {
        File folder = trusted("x").toPath().toRealPath().toFile();
        GitWhere.ask = (real, ceiling) -> {
            if (asked.incrementAndGet() == 1) {
                GitWhere.forget();
            }
            return Answer.of(Kind.NONE);
        };
        GitWhere.of(folder, folder.getParentFile(), null);
        GitWhere.of(folder, folder.getParentFile(), null);
        assertThat(asked).as("asked again").hasValue(2);
        GitWhere.of(folder, folder.getParentFile(), null);
        assertThat(asked).as("and that one is kept").hasValue(2);
    }

    @Test
    @DisplayName("a .git that is a link: what it leads to can change behind it, and then the answer is not gone by")
    void aLinkedRepositoryThatChanged() throws Exception {
        Path folder = Files.createDirectories(home.resolve("x"));
        Path repository = Files.createDirectories(home.resolve("kept"));
        GitFixtures.link(folder.resolve(".git"), repository);
        String before = GitWhere.inSight(folder.toFile(), home.toFile());

        assertThat(repository.toFile().setLastModified(1_000_000_000_000L)).isTrue();

        assertThat(GitWhere.inSight(folder.toFile(), home.toFile())).isNotEqualTo(before);
    }

    @Test
    @DisplayName("a git that never answers: the press after its time is up is told so, and is not told to press again for ever")
    void aSilentGitIsSaid() throws Exception {
        File folder = trusted("x");
        CountDownLatch release = slow(Kind.SILENT);
        assertThat(press(folder).answer()).isEqualTo(StartAnswer.NOT_YET);
        release.countDown();
        arrived();
        slow(Kind.SILENT);

        assertThat(press(folder).answer()).isEqualTo(StartAnswer.UNSURE);
    }

    @Test
    @DisplayName("one folder's silent git does not hold up another folder, and the lanes are bounded")
    void moreThanOneLane() throws Exception {
        File stuck = trusted("x");
        File healthy = trusted("y");
        CountDownLatch release = new CountDownLatch(1);
        latches.add(release);
        GitWhere.ask = (real, ceiling) -> {
            if (real.getName().equals("x")) {
                try {
                    release.await(30, TimeUnit.SECONDS);
                } catch (InterruptedException ex) {
                    Thread.currentThread().interrupt();
                }
            }
            return Answer.of(Kind.NONE);
        };

        assertThat(press(stuck).answer()).isEqualTo(StartAnswer.NOT_YET);
        assertThat(press(healthy).answer()).isEqualTo(StartAnswer.STARTS);
        assertThat(GitWhere.LANES).isBetween(2, 8);
    }

    @Test
    @DisplayName("looks at one folder share the look that is under way: a slow git does not collect waiting lanes")
    void looksShareOneLane() throws Exception {
        File folder = trusted("x");
        slow(Kind.NONE);
        for (int i = 0; i < 6; i++) {
            SwingUtilities.invokeAndWait(() -> TrustRule.start(folder, false));
        }
        assertThat(asked).hasValue(1);
    }

    @Test
    @DisplayName("a yes stored while an answer was on its way: what was asked before it is not kept as an answer after it")
    void anAnswerFromBeforeAYesIsNotKept() throws Exception {
        File folder = trusted("x");
        CountDownLatch release = slow(Kind.NONE);
        assertThat(press(folder).answer()).isEqualTo(StartAnswer.NOT_YET);

        TrustRule.trust(Files.createDirectories(home.resolve("other")).toFile());
        release.countDown();
        arrived();
        press(folder);

        assertThat(asked).as("asked again after the yes").hasValue(2);
    }

    // ---- no process where there is nothing to find ----

    @Test
    @DisplayName("no .git and no HEAD in the folder or above it: git is never started, pressed or not, and the tool starts")
    void nothingInSight() throws Exception {
        Path plain = Files.createDirectories(home.resolve("code/app"));
        TrustRule.trust(plain.toFile());
        slow(Kind.SILENT);

        for (int i = 0; i < 3; i++) {
            assertThat(TrustRule.start(plain.toFile(), true).starts()).isTrue();
        }

        assertThat(TrustRule.start(plain.toFile(), true)).isEqualTo(new Start(StartAnswer.STARTS, null, Git.NONE, "", false));
        assertThat(asked).hasValue(0);
    }

    @Test
    @DisplayName("each thing git could find is enough to ask: a .git folder, a .git file, a link called .git that leads nowhere, a HEAD, a HEAD that leads nowhere, and any of them one folder up")
    void eachThingInSightIsEnough() throws Exception {
        Path ceiling = home.toRealPath();
        String[] kinds = {"folder", "file", "link", "head", "headlink"};
        for (String kind : kinds) {
            for (boolean above : new boolean[] {false, true}) {
                Path top = Files.createDirectories(ceiling.resolve(kind + above + "/top"));
                Path folder = Files.createDirectories(top.resolve("app"));
                assertThat(GitWhere.anythingInSight(folder.toFile(), ceiling.toFile())).isFalse();
                Path where = above ? top : folder;
                switch (kind) {
                    case "folder" -> Files.createDirectory(where.resolve(".git"));
                    case "file" -> Files.writeString(where.resolve(".git"), "gitdir: x\n");
                    case "link" -> GitFixtures.link(where.resolve(".git"), Path.of("nowhere"));
                    case "head" -> Files.writeString(where.resolve("HEAD"), "ref: refs/heads/main\n");
                    default -> GitFixtures.link(where.resolve("HEAD"), Path.of("refs/heads/main"));
                }
                assertThat(GitWhere.anythingInSight(folder.toFile(), ceiling.toFile())).as(kind + ", above: " + above).isTrue();
            }
        }
    }

    // ---- no git ----

    @Test
    @DisabledOnOs(value = OS.WINDOWS, disabledReason = "LAW_DOES_NOT_APPLY: only a Mac has a placeholder in git's place")
    @DisplayName("Apple's placeholder has a git behind it only where the folder it would look in has one: the variable's, else the chosen one, else either place of installation")
    void applesPlaceholder() throws Exception {
        Path with = Files.createDirectories(tmp.resolve("with"));
        Files.createDirectories(with.resolve("usr/bin"));
        assertThat(Files.createFile(with.resolve("usr/bin/git")).toFile().setExecutable(true)).isTrue();
        Path without = Files.createDirectories(tmp.resolve("without"));
        Path none = tmp.resolve("none");
        Path chosen = Files.createSymbolicLink(tmp.resolve("chosen"), with);
        Path dead = Files.createSymbolicLink(tmp.resolve("dead"), tmp.resolve("removed"));

        assertThat(GitProgram.developerToolsHaveGit(null, none, List.of(without, none))).isFalse();
        assertThat(GitProgram.developerToolsHaveGit(null, none, List.of(without, with))).isTrue();
        assertThat(GitProgram.developerToolsHaveGit(null, chosen, List.of())).isTrue();
        assertThat(GitProgram.developerToolsHaveGit(null, dead, List.of(with))).as("chosen, and removed since").isFalse();
        assertThat(GitProgram.developerToolsHaveGit(with.toString(), dead, List.of())).isTrue();
        assertThat(GitProgram.developerToolsHaveGit(without.toString(), chosen, List.of(with))).isFalse();
        assertThat(GitProgram.developerToolsHaveGit(" ", chosen, List.of())).isTrue();

        File apples = new File("/usr/bin/git");
        assertThat(GitProgram.answers(true, null, none, List.of()).test(apples)).as("a Mac without the tools").isFalse();
        assertThat(GitProgram.answers(true, null, chosen, List.of()).test(apples)).isTrue();
        assertThat(GitProgram.answers(true, null, none, List.of()).test(new File("/opt/homebrew/bin/git"))).isTrue();
        assertThat(GitProgram.answers(false, null, none, List.of()).test(apples)).as("elsewhere it is git").isTrue();
        assertThat(Files.readString(Path.of("src/main/java/org/nmox/studio/core/trust/GitProgram.java")))
                .as("SOURCE PIN: and that is what git is looked for with")
                .contains("ToolLocator.look(\"git\", answers(");
    }

    @Test
    @DisplayName("no git, and the trusted folder is part of a repository nobody was asked about: that is asked about all the same, since a tool can bring its own")
    void noGitInAPartOfARepository() throws Exception {
        Path mono = Files.createDirectories(home.resolve("mono"));
        Files.createDirectory(mono.resolve(".git"));
        Path app = Files.createDirectories(mono.resolve("app"));
        Files.createDirectory(app.resolve(".git")); // something to ask about, and nobody to ask
        TrustRule.trust(app.toFile());
        GitWhere.ask = (real, ceiling) -> Answer.of(Kind.NO_GIT);

        TrustRule.Start start = TrustRule.start(app.toFile(), true);

        assertThat(start.answer()).isEqualTo(StartAnswer.ASK);
        assertThat(start.folder()).isEqualTo(mono.toRealPath().toFile());
    }

    @Test
    @DisplayName("a folder that is gone, or an interrupted question, is not a missing git: nothing starts on the strength of it")
    void aFailedQuestionIsNotAMissingGit() throws Exception {
        File gone = home.resolve("gone").toFile();
        assertThat(GitWhere.askGit(gone, home.toFile(), environment -> {
        }).kind()).isEqualTo(Kind.SILENT);

        Path repo = GitFixtures.repository(home.resolve("repo"));
        Thread.currentThread().interrupt();
        Kind kind;
        try {
            kind = GitWhere.askGit(repo.toFile(), home.toFile(), environment -> {
            }).kind();
        } finally {
            assertThat(Thread.interrupted()).as("the interrupt is kept for whoever asked").isTrue();
        }
        // a git that had answered before anybody waited for it is believed, in full or not at all
        assertThat(kind).isIn(Kind.SILENT, Kind.LOCATED, Kind.UNREADABLE);
    }
}
