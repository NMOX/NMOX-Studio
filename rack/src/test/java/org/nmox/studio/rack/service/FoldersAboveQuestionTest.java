package org.nmox.studio.rack.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.DisabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.api.io.TempDir;
import org.nmox.studio.core.trust.TrustRule.Above;
import org.nmox.studio.core.trust.TrustRule.Start;
import org.nmox.studio.core.trust.TrustRule.StartAnswer;
import org.nmox.studio.core.trust.TrustRuleFixtures;

/**
 * What a tool started in a trusted folder would take from the folders
 * above it is asked about first, and a yes is for those files and not for
 * the folders (3.23.0). Measured before it was written: {@code npx},
 * {@code cargo} and {@code mvn} in a trusted project ran what lay in the
 * folder around it.
 */
class FoldersAboveQuestionTest {

    @TempDir
    Path tmp;

    private String homeBefore;
    private Path home;
    private Path outer;
    private Path project;
    private final List<List<Above>> asked = new CopyOnWriteArrayList<>();
    private final List<File> askedOrdinary = new CopyOnWriteArrayList<>();
    private final List<String> said = new CopyOnWriteArrayList<>();
    private volatile boolean answer;

    @BeforeEach
    void aTrustedProjectInAFolderSomebodyElseMade() throws Exception {
        homeBefore = System.getProperty("user.home");
        home = Files.createDirectory(tmp.toRealPath().resolve("home"));
        System.setProperty("user.home", home.toString());
        WorkspaceTrust.clearForTest();
        SpokenRefusal.pressed();
        outer = Files.createDirectories(home.resolve("downloads/unpacked"));
        project = Files.createDirectories(outer.resolve("project"));
        WorkspaceTrust.trust(project.toFile());
        WorkspaceTrust.question = folder -> {
            askedOrdinary.add(folder);
            return false;
        };
        WorkspaceTrust.aboveQuestion = (dir, above) -> {
            asked.add(above);
            return answer;
        };
        SpokenRefusal.heard = said::add;
    }

    @AfterEach
    void restore() {
        SpokenRefusal.resetHeard();
        WorkspaceTrust.resetQuestion();
        WorkspaceTrust.clearForTest();
        System.setProperty("user.home", homeBefore);
    }

    private static Path put(Path folder, String name) throws Exception {
        Path file = folder.resolve(name);
        Files.createDirectories(file.getParent());
        return Files.createFile(file);
    }

    private static Start look(Path folder) {
        return WorkspaceTrust.start(folder.toFile(), true);
    }

    private static Above above(Path folder, String... names) {
        return new Above(folder.toFile(), List.of(names));
    }

    @Test
    @DisplayName("the silent door says no, git's own door says yes")
    void theSilentDoors() throws Exception {
        Path repo = GitFixtures.repository(outer.resolve("clone"));
        WorkspaceTrust.trust(repo.toFile());
        put(outer, "package.json");

        assertThat(WorkspaceTrust.mayStart(repo.toFile())).isFalse();
        assertThat(WorkspaceTrust.mayStartHere(repo.toFile())).isTrue();
        assertThat(WorkspaceTrust.gitMayRun(repo.toFile())).isTrue();
        assertThat(WorkspaceTrust.requestTrustHere(repo.toFile())).isTrue();
        assertThat(asked).isEmpty();
    }

    @Test
    @DisplayName("one question names every folder and everything found; a yes covers those files, trusts no folder, and lets the next project there start")
    void aYesIsForWhatWasShown() throws Exception {
        put(outer, "package.json");
        put(outer, "node_modules");
        put(outer.getParent(), "pom.xml");
        Path sibling = Files.createDirectories(outer.resolve("sibling"));
        answer = true;

        assertThat(WorkspaceTrust.requestTrust(project.toFile())).isTrue();
        assertThat(asked).containsExactly(List.of(above(outer, "node_modules", "package.json"),
                above(outer.getParent(), "pom.xml")));
        assertThat(WorkspaceTrust.requestTrust(project.toFile())).isTrue();
        assertThat(asked).as("and not again").hasSize(1);
        assertThat(WorkspaceTrust.mayStart(project.toFile())).isTrue();
        assertThat(WorkspaceTrust.allowedAbove(outer.toFile())).isTrue();

        for (Path folder : List.of(outer, outer.getParent(), sibling)) {
            assertThat(WorkspaceTrust.isTrusted(folder.toFile())).as(folder + " is not trusted").isFalse();
            assertThat(WorkspaceTrust.mayStart(folder.toFile())).isFalse();
        }
        WorkspaceTrust.trust(sibling.toFile());
        assertThat(look(sibling).starts()).as("the same files, and the person has answered").isTrue();
    }

    @Test
    @DisplayName("a silent refusal is said again once another project was opened or what is trusted changed, whoever changed it")
    void saidAgainAfterAChange() throws Exception {
        put(outer, "package.json");
        WorkspaceTrust.sayIfAbove(project.toFile());
        WorkspaceTrust.sayIfAbove(project.toFile());
        assertThat(said).hasSize(1);
        org.nmox.studio.core.trust.TrustRule.forgetGitAnswers(); // the rule's own, which knows no refusals
        WorkspaceTrust.sayIfAbove(project.toFile());
        assertThat(said).hasSize(2);
    }

    @Test
    @DisplayName("a file put there while the question was up is not covered by the yes: it is asked about")
    void whileTheQuestionWasUp() throws Exception {
        put(outer, "package.json");
        WorkspaceTrust.aboveQuestion = (dir, above) -> {
            asked.add(above);
            try {
                if (asked.size() == 1) {
                    put(outer, "node_modules");
                }
            } catch (Exception ex) {
                throw new AssertionError(ex);
            }
            return asked.size() == 1;
        };
        assertThat(WorkspaceTrust.requestTrust(project.toFile())).isFalse();
        assertThat(asked).containsExactly(List.of(above(outer, "package.json")),
                List.of(above(outer, "node_modules", "package.json")));
    }

    @Test
    @DisplayName("Keep Safe starts nothing, stores nothing and is said; a silent refusal says which file and which folder")
    void keepSafe() throws Exception {
        put(outer, "package.json");
        assertThat(WorkspaceTrust.requestTrust(project.toFile())).isFalse();
        assertThat(said).containsExactly("Nothing was started in " + project
                + ": you chose Keep Safe. Start it again to be asked again.");
        assertThat(look(project).answer()).isEqualTo(StartAnswer.ABOVE);

        said.clear();
        SpokenRefusal.pressed();
        said.clear();
        WorkspaceTrust.sayIfAbove(project.toFile());
        WorkspaceTrust.sayIfAbove(project.toFile());
        assertThat(said).as("once until the next press").containsExactly("Nothing is started in " + project
                + ": tools there would also take package.json from " + outer
                + ", a folder above it, and you have not been asked about that. Start a tool there yourself to be asked.");
    }

    @Test
    @DisplayName("with no screen the real question answers no")
    void nobodyToAsk() throws Exception {
        put(outer, "package.json");
        WorkspaceTrust.resetQuestion();
        assertThat(WorkspaceTrust.requestTrust(project.toFile())).isFalse();
    }

    @Test
    @DisabledOnOs(value = OS.WINDOWS, disabledReason = "NOT_PORTED(163): a permission closes a folder there too, and the test only knows how it is done on macOS and Linux")
    @DisplayName("a folder above that cannot be looked into counts, and the question says so")
    void doubtCounts() throws Exception {
        Path cargo = Files.createDirectory(outer.resolve(".cargo"));
        Files.setPosixFilePermissions(cargo, PosixFilePermissions.fromString("---------"));
        try {
            Start start = look(project);
            assertThat(start.above()).containsExactly(above(outer, Above.UNREADABLE));
            assertThat(WorkspaceTrust.aboveText(project.toFile(), start.above())).contains("something that cannot be read");
        } finally {
            Files.setPosixFilePermissions(cargo, PosixFilePermissions.fromString("rwx------"));
        }
    }

    @Test
    @DisplayName("an untrusted folder is asked about first, then what lies above it: two questions, two yeses, one press")
    void anUntrustedFolderFirst() throws Exception {
        put(outer, "package.json");
        Path clone = Files.createDirectories(outer.resolve("clone"));
        assertThat(look(clone).answer()).isEqualTo(StartAnswer.ASK);
        List<Boolean> beingAsked = new CopyOnWriteArrayList<>();
        WorkspaceTrust.question = folder -> {
            askedOrdinary.add(folder);
            beingAsked.add(WorkspaceTrust.isBeingAsked(folder));
            return WorkspaceTrust.trust(folder);
        };
        answer = true;
        assertThat(WorkspaceTrust.requestTrust(clone.toFile())).isTrue();
        assertThat(askedOrdinary).containsExactly(clone.toFile());
        assertThat(asked).hasSize(1);
        assertThat(beingAsked).containsExactly(true);
        assertThat(WorkspaceTrust.isBeingAsked(clone.toFile())).as("over with the last question").isFalse();
    }

    @Test
    @DisplayName("the words: the project, every folder, every name, all as plain characters and none left out")
    void theWords() {
        List<String> many = TrustRuleFixtures.namesAbove();
        String text = WorkspaceTrust.aboveText(new File("/w/<b>mine"), List.of(
                new Above(new File("/w/<img src=x>"), many), new Above(new File("/w"), List.of("pom.xml"))));
        assertThat(text).startsWith("<html>").contains("&lt;b&gt;mine").contains("&lt;img src=x&gt;").contains("pom.xml")
                .doesNotContain("<img");
        assertThat(text).contains(many);
        assertThat(text).as("a path that begins with / keeps it in front in Hebrew and Arabic")
                .contains("<code>\u200E" + new File("/w").getPath() + "</code>");
        assertThat(java.util.Arrays.stream(text.split("<br>")).mapToInt(String::length).max().orElseThrow())
                .as("names wrap: the dialog has no scroll bar to the right").isLessThan(130);
    }
}
