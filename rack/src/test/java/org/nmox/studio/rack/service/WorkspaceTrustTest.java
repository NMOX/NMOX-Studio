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
import org.junit.jupiter.api.io.TempDir;
import org.nmox.studio.core.trust.TrustRule;
import org.nmox.studio.core.trust.TrustRuleFixtures;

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
    @DisplayName("p1: home through a link is home: never offered, no yes stored through it, and nothing asked")
    void homeByAnotherSpellingIsHome() throws Exception {
        Path link = GitFixtures.link(tempDir.resolve("homelink"), home);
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
        TrustRuleFixtures.ownFoldersAgain();
        assertThat(WorkspaceTrust.neverOffered(new File(link.toFile(), "NMOX"))).as("the default workspace through the link").isTrue();
        assertThat(WorkspaceTrust.trust(link.toFile())).isFalse();
        assertThat(WorkspaceTrust.requestTrust(link.toFile())).isFalse();
        assertThat(asked).isEmpty();
        assertThat(WorkspaceTrust.start(link.toFile(), true).answer()).isEqualTo(TrustRule.StartAnswer.NEVER);
        assertThat(WorkspaceTrust.isTrusted(clone.toFile())).isFalse();
        assertThat(WorkspaceTrust.isTrusted(new File(link.toFile(), "Downloads/clone"))).isFalse();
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

        TrustRuleFixtures.asAnOlderVersionStored(home.toFile());

        assertThat(OwnFolderNotices.oldYeses()).containsExactly(home.toFile());
        assertThat(shown).containsExactly("A folder that holds your projects is no longer trusted as a whole | "
                + "An earlier version stored a yes for " + home + ", and that yes covered every project inside."
                + " It is no longer used: the first time you start something in a project, you are asked about that"
                + " project\u2019s own folder. Nothing was removed.");

        assertThat(OwnFolderNotices.oldYeses()).as("once").isEmpty();
        assertThat(shown).hasSize(1);

        // another one turns up (an older version was run again on this profile): that one is said, alone
        Path workspace = Files.createDirectories(home.resolve("NMOX"));
        TrustRuleFixtures.asAnOlderVersionStored(workspace.toFile());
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
    @DisplayName("a project opened through a link is told why the question names a folder it was not opened by")
    void theQuestionGivesItsReasonThroughALink() throws Exception {
        Path disk = Files.createDirectories(home.resolve("disk/repo/packages/app")).getParent().getParent().getParent();
        File repo = disk.resolve("repo").toFile();
        File open = GitFixtures.link(home.resolve("code"), disk).resolve("repo/packages/app").toFile();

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
}
