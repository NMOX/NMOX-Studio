package org.nmox.studio.rack.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import java.awt.GraphicsEnvironment;
import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.DisabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.api.io.TempDir;

/**
 * The trust store's own answers: what a stored yes covers by name, what is
 * never stored, and what an older version's yes for the home folder is
 * worth now (nothing, and the person is told).
 *
 * <p>Every test JVM has a preference store of its own (3.17.0,
 * {@code TestPreferencesGateTest}), so nothing here can reach the
 * developer's. The test that used to plant a sentinel in the real store to
 * prove the store was left alone is gone with its reason.
 */
class WorkspaceTrustTest {

    @TempDir
    Path tempDir;

    private String homeBefore;
    private Path home;

    @BeforeEach
    void aHomeOfOurOwnAndNobodyTrusted() throws Exception {
        homeBefore = System.getProperty("user.home");
        home = Files.createDirectory(tempDir.resolve("home"));
        System.setProperty("user.home", home.toString());
        WorkspaceTrust.clearForTest();
        OwnFolderNotices.forgetForTest();
    }

    @AfterEach
    void restore() {
        WorkspaceTrust.resetQuestion();
        SpokenRefusal.resetHeard();
        OwnFolderNotices.resetOut();
        OwnFolderNotices.forgetForTest();
        WorkspaceTrust.clearForTest();
        System.setProperty("user.home", homeBefore);
    }

    @Test
    @DisplayName("a stored yes covers the folder and what is inside it, and is told to whoever was waiting")
    void aYesCoversTheFolderAndWhatIsInside() throws Exception {
        File workspace = Files.createDirectories(home.resolve("code/app")).toFile();
        File inside = new File(workspace, "subproject");
        List<File> told = new CopyOnWriteArrayList<>();
        java.util.function.Consumer<File> listener = told::add;
        WorkspaceTrust.addGrantListener(listener);
        try {
            assertThat(WorkspaceTrust.isTrusted(workspace)).isFalse();
            assertThat(WorkspaceTrust.isTrusted(inside)).isFalse();

            assertThat(WorkspaceTrust.trust(workspace)).isTrue();

            assertThat(WorkspaceTrust.isTrusted(workspace)).isTrue();
            assertThat(WorkspaceTrust.isTrusted(inside)).isTrue();
            assertThat(WorkspaceTrust.isTrusted(new File(workspace.getPath() + File.separator)))
                    .as("a trailing separator is the same name").isTrue();
            assertThat(told).containsExactly(workspace);
            assertThat(WorkspaceTrust.isTrusted(null)).isFalse();
            assertThat(WorkspaceTrust.trust(null)).isFalse();
        } finally {
            WorkspaceTrust.removeGrantListener(listener);
        }
    }

    @Test
    @DisplayName("a sibling whose name begins the same is not covered")
    void trustHonoursPathBoundary() throws Exception {
        File foo = Files.createDirectories(home.resolve("code/foo")).toFile();
        File foobar = new File(foo.getParentFile(), "foobar");
        WorkspaceTrust.trust(foo);

        assertThat(WorkspaceTrust.isTrusted(foo)).isTrue();
        assertThat(WorkspaceTrust.isTrusted(new File(foo, "sub"))).isTrue();
        assertThat(WorkspaceTrust.isTrusted(foobar)).isFalse();
    }

    @Test
    @DisplayName("p2: App/../other begins with the trusted name and is not inside it; neither the store nor a start is fooled")
    void dotDotLeadsOutOfATrustedName() throws Exception {
        File app = Files.createDirectories(home.resolve("Code/App")).toFile();
        File other = Files.createDirectories(home.resolve("Code/other")).toFile();
        WorkspaceTrust.trust(app);
        File dotdot = new File(app, "../other");

        assertThat(WorkspaceTrust.isTrusted(dotdot)).isFalse();
        assertThat(WorkspaceTrust.isTrusted(other)).isFalse();
        assertThat(WorkspaceTrust.mayStart(dotdot)).isFalse();
        assertThat(WorkspaceTrust.start(dotdot, true).answer()).isEqualTo(WorkspaceTrust.StartAnswer.ASK);
        assertThat(WorkspaceTrust.isTrusted(new File(app, "src/../lib"))).as("and one that stays inside is inside").isTrue();
    }

    @Test
    @DisplayName("a link beside a trusted folder that leads to it is that folder; one that leads elsewhere is not trusted")
    @DisabledOnOs(OS.WINDOWS) // making a link needs a privilege there
    void aLinkIsTrustedByWhereItLeads() throws Exception {
        Path real = Files.createDirectories(home.resolve("code/real"));
        Path link = Files.createSymbolicLink(home.resolve("code/link"), real);

        WorkspaceTrust.trust(real.toFile());

        assertThat(WorkspaceTrust.isTrusted(real.toFile())).isTrue();
        assertThat(WorkspaceTrust.isTrusted(link.toFile()))
                .as("the same folder by another name").isTrue();
        Path other = Files.createSymbolicLink(home.resolve("code/other"), Files.createDirectories(home.resolve("code/else")));
        assertThat(WorkspaceTrust.isTrusted(other.toFile())).isFalse();
    }

    @Test
    @DisplayName("no yes is stored for the home folder, the default workspace or a folder above home, whoever asks and however it is spelled")
    void trustRefusesTheFoldersNobodyIsAskedAbout() throws Exception {
        Path workspace = Files.createDirectories(home.resolve("NMOX"));
        Path clone = Files.createDirectories(home.resolve("Downloads/clone"));
        List<File> told = new CopyOnWriteArrayList<>();
        java.util.function.Consumer<File> listener = told::add;
        WorkspaceTrust.addGrantListener(listener);
        try {
            assertThat(WorkspaceTrust.trust(home.toFile())).isFalse();
            assertThat(WorkspaceTrust.trust(workspace.toFile())).isFalse();
            assertThat(WorkspaceTrust.trust(tempDir.toFile())).as("above home").isFalse();
            assertThat(WorkspaceTrust.trust(new File(home.toFile(), "Downloads/.."))).as("home, the long way").isFalse();

            assertThat(told).isEmpty();
            assertThat(WorkspaceTrust.isTrusted(clone.toFile())).isFalse();
            assertThat(WorkspaceTrust.isTrusted(home.toFile())).isFalse();
        } finally {
            WorkspaceTrust.removeGrantListener(listener);
        }
    }

    @Test
    @DisplayName("the default workspace is known by its name before it exists: the disk has nothing to compare yet")
    void theWorkspaceBeforeItExists() {
        File theLongWay = new File(home.toFile(), "code/../NMOX");

        assertThat(theLongWay).doesNotExist();
        assertThat(WorkspaceTrust.neverOffered(theLongWay)).isTrue();
        assertThat(WorkspaceTrust.trust(theLongWay)).isFalse();
    }

    @Test
    @DisabledOnOs(OS.WINDOWS)
    @DisplayName("p1: home through a link is home: never offered, no yes stored through it, and nothing asked")
    void homeByAnotherSpellingIsHome() throws Exception {
        Path link = Files.createSymbolicLink(tempDir.resolve("homelink"), home);
        Path clone = Files.createDirectories(home.resolve("Downloads/clone"));
        List<File> asked = new CopyOnWriteArrayList<>();
        WorkspaceTrust.question = folder -> {
            asked.add(folder);
            return true;
        };

        assertThat(WorkspaceTrust.neverOffered(link.toFile())).isTrue();
        assertThat(WorkspaceTrust.isOwnFolder(link.toFile())).isTrue();
        assertThat(WorkspaceTrust.neverOffered(new File(link.toFile(), "NMOX"))).as("no such folder yet").isFalse();
        Files.createDirectory(home.resolve("NMOX"));
        OwnFolders.forgetForTest();
        assertThat(WorkspaceTrust.neverOffered(new File(link.toFile(), "NMOX"))).as("the default workspace through the link").isTrue();
        assertThat(WorkspaceTrust.trust(link.toFile())).isFalse();
        assertThat(WorkspaceTrust.requestTrust(link.toFile())).isFalse();
        assertThat(asked).isEmpty();
        assertThat(WorkspaceTrust.start(link.toFile(), true).answer()).isEqualTo(WorkspaceTrust.StartAnswer.NEVER);
        assertThat(WorkspaceTrust.isTrusted(clone.toFile())).isFalse();
        assertThat(WorkspaceTrust.isTrusted(new File(link.toFile(), "Downloads/clone"))).isFalse();
    }

    @Test
    @DisplayName("p1: home in another letter case is home, where the disk says the two names are one folder")
    void homeInAnotherLetterCase() {
        File other = new File(home.getParent().toFile(), "HOME");
        assumeTrue(other.isDirectory(), "this file system tells letter cases apart");

        assertThat(WorkspaceTrust.neverOffered(other)).isTrue();
        assertThat(WorkspaceTrust.trust(other)).isFalse();
    }

    @Test
    @DisplayName("the folders nobody is asked to trust: home, the default workspace, anything above home; nothing when home cannot be believed")
    void whatIsNeverOffered() throws Exception {
        String h = home.toString();
        Files.createDirectories(home.resolve("NMOX/project"));
        Files.createDirectories(home.resolve("code"));
        Files.createDirectories(tempDir.resolve("homework"));
        assertThat(WorkspaceTrust.neverOffered(home.toFile(), h)).isTrue();
        assertThat(WorkspaceTrust.neverOffered(home.resolve("NMOX").toFile(), h)).isTrue();
        assertThat(WorkspaceTrust.neverOffered(tempDir.toFile(), h)).as("above home").isTrue();
        assertThat(WorkspaceTrust.neverOffered(home.getRoot().toFile(), h)).as("the root").isTrue();
        assertThat(WorkspaceTrust.neverOffered(home.resolve("NMOX/project").toFile(), h)).isFalse();
        assertThat(WorkspaceTrust.neverOffered(home.resolve("code").toFile(), h)).isFalse();
        assertThat(WorkspaceTrust.neverOffered(tempDir.resolve("homework").toFile(), h))
                .as("a sibling whose name begins the same").isFalse();
        assertThat(WorkspaceTrust.neverOffered(home.toRealPath().toFile(), h)).as("home by its real path").isTrue();
        assertThat(WorkspaceTrust.neverOffered(new File(h + File.separator), h)).as("a trailing separator").isTrue();
        assertThat(WorkspaceTrust.neverOffered(new File(home.toFile(), "code/.."), h)).as("the long way round").isTrue();
        assertThat(WorkspaceTrust.neverOffered(home.resolve("missing").toFile(), h)).as("a folder that is not there is none of them").isFalse();
        for (String unusable : new String[] {null, "", "?", "relative/home"}) {
            assertThat(WorkspaceTrust.neverOffered(home.toFile(), unusable)).as("home is " + unusable).isFalse();
            assertThat(WorkspaceTrust.neverOffered(new File("/"), unusable)).isFalse();
            assertThat(WorkspaceTrust.isOwnFolder(home.toFile(), unusable)).isFalse();
        }
        assertThat(WorkspaceTrust.neverOffered(null, h)).isFalse();
        assertThat(WorkspaceTrust.isOwnFolder(null, h)).isFalse();
        // the person's own two, exactly: not what is above, not what is beneath
        assertThat(WorkspaceTrust.isOwnFolder(home.toFile(), h)).isTrue();
        assertThat(WorkspaceTrust.isOwnFolder(home.resolve("NMOX").toFile(), h)).isTrue();
        assertThat(WorkspaceTrust.isOwnFolder(tempDir.toFile(), h)).isFalse();
        assertThat(WorkspaceTrust.isOwnFolder(home.resolve("NMOX/project").toFile(), h)).isFalse();
    }

    @Test
    @DisplayName("on the event thread the same answers come back, through the short wait and then from what was seen")
    @DisabledOnOs(OS.WINDOWS)
    void neverOfferedOnTheEventThread() throws Exception {
        Path link = Files.createSymbolicLink(tempDir.resolve("homelink"), home);
        Path plain = Files.createDirectories(home.resolve("code"));
        boolean[] seen = new boolean[4];

        javax.swing.SwingUtilities.invokeAndWait(() -> {
            seen[0] = WorkspaceTrust.neverOffered(link.toFile());
            seen[1] = WorkspaceTrust.neverOffered(link.toFile());
            seen[2] = WorkspaceTrust.neverOffered(plain.toFile());
            seen[3] = WorkspaceTrust.neverOffered(home.toFile());
        });

        assertThat(seen).containsExactly(true, true, false, true);
    }

    // ---- an older version's yes for the home folder ----

    @Test
    @DisplayName("p6: a yes an older version stored for the default workspace or home covers nothing now, and stays in the store")
    void anOldYesOnTheWorkspaceCoversNothing() throws Exception {
        Path workspace = Files.createDirectories(home.resolve("NMOX"));
        Path clone = GitFixtures.repository(workspace.resolve("someone-elses-clone"));

        WorkspaceTrust.storeAsAnOlderVersionDid(workspace.toFile());

        assertThat(WorkspaceTrust.isTrusted(clone.toFile())).isFalse();
        assertThat(WorkspaceTrust.isTrusted(workspace.toFile())).isFalse();
        assertThat(WorkspaceTrust.mayStart(clone.toFile())).isFalse();
        assertThat(WorkspaceTrust.gitMayRun(clone.toFile())).isFalse();
        assertThat(WorkspaceTrust.trustedRoot(clone.toRealPath().toFile())).isNull();
        assertThat(WorkspaceTrust.start(clone.toFile(), true))
                .isEqualTo(new WorkspaceTrust.Start(WorkspaceTrust.StartAnswer.ASK, clone.toFile(),
                        WorkspaceTrust.Git.NOT_ASKED, "", false));
        assertThat(WorkspaceTrust.setAside()).containsExactly(workspace.toFile());

        WorkspaceTrust.storeAsAnOlderVersionDid(home.toFile());

        assertThat(WorkspaceTrust.isTrusted(clone.toFile())).isFalse();
        assertThat(WorkspaceTrust.mayStart(clone.toFile())).isFalse();
        assertThat(WorkspaceTrust.setAside()).containsExactlyInAnyOrder(workspace.toFile(), home.toFile());

        // and a yes for the clone itself, given now, counts as any other
        assertThat(WorkspaceTrust.trust(clone.toFile())).isTrue();
        assertThat(WorkspaceTrust.mayStart(clone.toFile())).isTrue();
        assertThat(WorkspaceTrust.setAside()).as("an ordinary yes is not set aside")
                .containsExactlyInAnyOrder(workspace.toFile(), home.toFile());
    }

    @Test
    @DisplayName("the person is told once per profile which stored yes is no longer used, by a notice that names the folder")
    void theOldYesIsSaidOnce() throws Exception {
        List<String> shown = new CopyOnWriteArrayList<>();
        OwnFolderNotices.out = (title, detail) -> shown.add(title + " | " + detail);
        OwnFolderNotices.awaitStart(); // nothing a service's start posted is still on its way
        Path project = Files.createDirectories(home.resolve("code/p"));
        WorkspaceTrust.trust(project.toFile());

        assertThat(OwnFolderNotices.oldYeses()).as("no old yes: no notice").isEmpty();
        assertThat(shown).isEmpty();

        WorkspaceTrust.storeAsAnOlderVersionDid(home.toFile());

        assertThat(OwnFolderNotices.oldYeses()).containsExactly(home.toFile());
        assertThat(shown).containsExactly("A folder that holds your projects is no longer trusted as a whole | "
                + "An earlier version stored a yes for " + home + ", and that yes covered every project inside."
                + " It is no longer used: the first time you start something in a project, you are asked about that"
                + " project\u2019s own folder. Nothing was removed.");

        assertThat(OwnFolderNotices.oldYeses()).as("once").isEmpty();
        assertThat(shown).hasSize(1);

        // another one turns up (an older version was run again on this profile): that one is said, alone
        Path workspace = Files.createDirectories(home.resolve("NMOX"));
        WorkspaceTrust.storeAsAnOlderVersionDid(workspace.toFile());
        assertThat(OwnFolderNotices.oldYeses()).containsExactly(workspace.toFile());
        assertThat(shown).hasSize(2);
        assertThat(shown.get(1)).contains(workspace.toString()).doesNotContain(home + ",");
    }

    // ---- the question ----

    @Test
    @DisplayName("with no screen there is nobody to ask: the answer is no, nothing is stored, and a stored yes still answers yes")
    void headlessAnswersNo() throws Exception {
        assumeTrue(GraphicsEnvironment.isHeadless(), "only meaningful with no screen");
        File never = Files.createDirectories(home.resolve("code/never")).toFile();

        assertThat(WorkspaceTrust.requestTrust(never)).isFalse();
        assertThat(WorkspaceTrust.isTrusted(never)).isFalse();

        WorkspaceTrust.trust(never);
        assertThat(WorkspaceTrust.requestTrust(never)).isTrue();
    }

    @Test
    @DisplayName("the question is never about a folder nobody is offered: the door is answered in words that name the menu")
    void theQuestionIsNeverAboutHome() throws Exception {
        List<File> asked = new CopyOnWriteArrayList<>();
        List<String> said = new CopyOnWriteArrayList<>();
        WorkspaceTrust.question = folder -> {
            asked.add(folder);
            return true;
        };
        SpokenRefusal.heard = said::add;
        Files.createDirectories(home.resolve("NMOX"));

        assertThat(WorkspaceTrust.requestTrust(home.toFile())).isFalse();
        assertThat(WorkspaceTrust.requestTrust(home.resolve("NMOX").toFile())).isFalse();
        assertThat(WorkspaceTrust.requestTrust(tempDir.toFile())).isFalse();
        assertThat(WorkspaceTrust.requestTrust(null)).isFalse();

        assertThat(asked).isEmpty();
        assertThat(said).containsExactly(
                "Nothing is started in " + home + ". That folder holds your other projects, so it is never trusted"
                        + " as a whole. Open one project instead: File \u25b8 New Project\u2026 or File \u25b8 Open Folder\u2026",
                "Nothing is started in " + home.resolve("NMOX") + ". That folder holds your other projects, so it is"
                        + " never trusted as a whole. Open one project instead: File \u25b8 New Project\u2026 or File"
                        + " \u25b8 Open Folder\u2026",
                "Nothing is started in " + tempDir + ". That folder holds your other projects, so it is never trusted"
                        + " as a whole. Open one project instead: File \u25b8 New Project\u2026 or File \u25b8 Open Folder\u2026");
    }

    @Test
    @DisplayName("a yes through a door that stores nothing counts for that one decision and for no other")
    void aYesThatStoresNothingCountsOnce() throws Exception {
        File project = Files.createDirectories(home.resolve("code/p")).toFile();
        List<File> asked = new CopyOnWriteArrayList<>();
        WorkspaceTrust.question = folder -> {
            asked.add(folder);
            return true;
        };

        assertThat(WorkspaceTrust.requestTrust(project)).isTrue();
        assertThat(asked).containsExactly(project);
        assertThat(WorkspaceTrust.isTrusted(project)).as("the seam stored nothing").isFalse();
        assertThat(WorkspaceTrust.mayStart(project)).isFalse();

        WorkspaceTrust.question = folder -> false;
        assertThat(WorkspaceTrust.requestTrust(project)).as("Keep Safe").isFalse();
    }

    @Test
    @DisplayName("the question's words: the folder itself, or, when it is the repository around the open folder, why that one")
    void theQuestionsWords() throws Exception {
        File repo = Files.createDirectories(home.resolve("code/repo")).toFile();
        File part = Files.createDirectories(repo.toPath().resolve("packages/app")).toFile();

        assertThat(words(repo, repo)).isEqualTo(Bundle.WorkspaceTrust_message(repo.getAbsolutePath()));
        assertThat(words(repo, null)).isEqualTo(Bundle.WorkspaceTrust_message(repo.getAbsolutePath()));
        assertThat(words(part, repo)).as("the open folder is ABOVE the one asked about: the plain question")
                .isEqualTo(Bundle.WorkspaceTrust_message(part.getAbsolutePath()));
        assertThat(words(repo, part))
                .isEqualTo(Bundle.WorkspaceTrust_messageAround(repo.getAbsolutePath(), part.getAbsolutePath()))
                .contains("is part of the git").contains(part.getAbsolutePath());
        File named = new File(home.toFile(), "code/<img src=x>");
        assertThat(words(named, null)).as("a folder's name is not markup")
                .contains("&lt;img src=x&gt;").doesNotContain("<img");
    }

    @Test
    @org.junit.jupiter.api.condition.DisabledOnOs(org.junit.jupiter.api.condition.OS.WINDOWS)
    @DisplayName("a project opened through a link is told why the question names a folder it was not opened by")
    void theQuestionGivesItsReasonThroughALink() throws Exception {
        Path disk = Files.createDirectories(home.resolve("disk/repo/packages/app")).getParent().getParent().getParent();
        File repo = disk.resolve("repo").toFile();
        File open = Files.createSymbolicLink(home.resolve("code"), disk).resolve("repo/packages/app").toFile();

        assertThat(words(repo, open))
                .isEqualTo(Bundle.WorkspaceTrust_messageAround(repo.getAbsolutePath(), open.getAbsolutePath()));
        assertThat(words(repo, home.resolve("code/repo").toFile()))
                .as("the same folder by another name is not a part of it")
                .isEqualTo(Bundle.WorkspaceTrust_message(repo.getAbsolutePath()));
    }

    /** The question without the marks and line breaks that a path is drawn with. */
    private static String words(File asked, File open) {
        String text = WorkspaceTrust.questionText(asked, open, null);
        assertThat(text).as("each path is held left to right").contains("<code>\u200E");
        return text.replace("<br>\u200E", "").replace("\u200E", "");
    }

    /** On Windows a question mark is enough, which is what a JVM that finds no home calls it. */
    @Test
    @DisplayName("a name no folder can have is compared and never thrown out of: equal to itself only, trusted by nothing, and no harm to what is stored beside it")
    void aNameNoFolderCanHave(@TempDir Path dir) {
        java.io.File never = new java.io.File(dir.toFile(), "a\0b");
        java.io.File other = new java.io.File(dir.toFile(), "a\0c");
        assertThat(OwnFolders.written(never)).isEqualTo(OwnFolders.written(never)).isNotEqualTo(OwnFolders.written(other));
        assertThat(OwnFolders.written(never).startsWith(OwnFolders.written(dir.toFile()))).isFalse();
        assertThat(OwnFolders.isOneOf(never, java.util.List.of(dir.toFile(), other), "test")).isFalse();
        assertThat(OwnFolders.isOneOf(dir.toFile(), java.util.List.of(never, dir.toFile()), "test")).isTrue();
        assertThat(WorkspaceTrust.place(never)).isNull();
        assertThat(WorkspaceTrust.isTrusted(never)).isFalse();
    }
}
