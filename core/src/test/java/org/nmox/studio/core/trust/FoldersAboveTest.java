package org.nmox.studio.core.trust;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Consumer;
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

/**
 * What a tool started in a trusted folder would take from the folders
 * above it is asked about first, and a yes is for those files and not for
 * the folders (3.23.0). Measured before it was written: {@code npx},
 * {@code cargo} and {@code mvn} in a trusted project ran what lay in the
 * folder around it.
 */
class FoldersAboveTest {

    @TempDir
    Path tmp;

    private String homeBefore;
    private Path home;
    private Path outer;
    private Path project;

    @BeforeEach
    void aTrustedProjectInAFolderSomebodyElseMade() throws Exception {
        homeBefore = System.getProperty("user.home");
        home = Files.createDirectory(tmp.toRealPath().resolve("home"));
        System.setProperty("user.home", home.toString());
        TrustRule.clearForTest();
        outer = Files.createDirectories(home.resolve("downloads/unpacked"));
        project = Files.createDirectories(outer.resolve("project"));
        TrustRule.trust(project.toFile());
    }

    @AfterEach
    void restore() {
        TrustRule.clearForTest();
        System.setProperty("user.home", homeBefore);
    }

    private static Path put(Path folder, String name) throws Exception {
        Path file = folder.resolve(name);
        Files.createDirectories(file.getParent());
        return Files.createFile(file);
    }

    private static Start look(Path folder) {
        return TrustRule.start(folder.toFile(), true);
    }

    /** The person's yes to everything that is found now, as the question stores it. */
    private static void yes(Path folder) {
        TrustRule.allowAbove(folder.toFile(), look(folder).above());
        assertThat(look(folder).starts()).isTrue();
    }

    private static Above above(Path folder, String... names) {
        return new Above(folder.toFile(), List.of(names));
    }

    @Test
    @DisplayName("each name in the table, alone in the folder above a trusted project, holds every tool back; git and what looks above for itself are not held")
    void eachNameHoldsToolsBack() throws Exception {
        assertThat(look(project).starts()).as("nothing above: it starts").isTrue();
        assertThat(FoldersAbove.NAMES).hasSizeGreaterThan(150);
        for (var entry : FoldersAbove.NAMES.entrySet()) {
            Path file = put(outer, entry.getKey());
            Start start = look(project);
            assertThat(start.answer()).as(entry.getKey()).isEqualTo(StartAnswer.ABOVE);
            assertThat(start.above()).containsExactly(above(outer, entry.getKey()));
            assertThat(start.folder()).isEqualTo(outer.toFile());
            assertThat(TrustRule.startHere(project.toFile(), true).starts()).isTrue();
            assertThat(entry.getValue()).as("a reason says how it is known").matches("(MEASURED|READ|BELIEVED)\\b.*: .+");
            Files.delete(file);
        }
        assertThat(look(project).starts()).isTrue();
    }

    /**
     * Names that were considered and are not asked about. The two mistakes
     * are not equal: a name too many costs one question, one wrongly left
     * out runs a stranger's program. So each was tried with the tool itself
     * by {@code scripts/probes/left-out-above}, on Linux and most of them on
     * macOS (3.24.3), and a new one arrives with a case there.
     */
    static final Map<String, String> LEFT_OUT = Map.ofEntries(
            Map.entry("Makefile", "make looks in its starting folder only"),
            Map.entry("mix.exs", "so does mix"),
            Map.entry(".formatter.exs", "so does mix format"),
            Map.entry("shard.yml", "so does shards"),
            Map.entry("bunfig.toml", "so does bun"),
            Map.entry("php.ini", "php on the command line reads none but its own, or the one it is told"),
            Map.entry("composer.json", "composer finds the one above, and takes it only when a person at a terminal says yes"),
            Map.entry("webpack.config.js", "webpack looks in its starting folder only"),
            Map.entry("playwright.config.js", "so does playwright"),
            Map.entry("build.sbt", "so does sbt"),
            Map.entry("rebar.config", "so does rebar3"),
            Map.entry(".editorconfig", "found above, and can name no program"),
            Map.entry("biome.json", "found above; its plugins are search patterns, and a script in their place is refused"),
            Map.entry("rustfmt.toml", "found above, and can name no program"),
            Map.entry("Clarinet.toml", "found above, and can name no program"),
            Map.entry("Move.toml", "found above; a resolver in it is a bare name, looked for on the person's own path, and git refuses"
                    + " an address that is a program unless a repository's settings allow it: the next test"));

    @Test
    @DisplayName("a name that is not asked about was tried with its tool, by a probe that is here, and is in one list only")
    void whatIsLeftOutWasMeasured() throws Exception {
        String probe = Files.readString(Path.of("../scripts/probes/left-out-above/probe.mjs"));
        assertThat(LEFT_OUT).allSatisfy((name, why) -> {
            assertThat(probe).as(name + ": measure it, or ask about it").containsPattern("\\n  '" + java.util.regex.Pattern.quote(name) + "[',]");
            assertThat(FoldersAbove.NAMES).as(name).doesNotContainKey(name);
        });
        java.util.regex.Matcher cases = java.util.regex.Pattern.compile("\\n  '([^',]+)(?:, [^']*)?': \\{ trap").matcher(probe);
        java.util.Set<String> tried = new java.util.TreeSet<>();
        while (cases.find()) {
            tried.add(cases.group(1));
        }
        assertThat(tried).as("and what the probe tries is in the list").isEqualTo(new java.util.TreeSet<>(LEFT_OUT.keySet()));
    }

    /**
     * A bare repository has no {@code .git}, so a folder above that is one
     * looked like any other, and the trusted project beneath it started its
     * tools. {@code sui} drops the ceiling the IDE sets for git, and git
     * then ran the program that folder's settings named (3.24.3 review).
     */
    @Test
    @DisplayName("a folder above that is a repository itself, with no .git in it, is asked about like any repository around a trusted project")
    void aBareRepositoryAboveIsARepository() throws Exception {
        Files.writeString(outer.resolve("HEAD"), "ref: refs/heads/main\n");
        assertThat(look(project).starts()).as("a file of that name is no repository").isTrue();
        Files.createDirectory(outer.resolve("objects"));
        assertThat(look(project).starts()).isTrue();
        Files.createDirectory(outer.resolve("refs"));
        assertThat(look(project).answer()).isEqualTo(StartAnswer.ASK);
        assertThat(look(project).folder()).isEqualTo(outer.toFile());
        Files.delete(outer.resolve("objects"));
        Files.writeString(outer.resolve("commondir"), "../elsewhere\n");
        assertThat(look(project).answer()).as("its objects may be kept somewhere else").isEqualTo(StartAnswer.ASK);
        TrustRule.trust(outer.toFile());
        assertThat(look(project).starts()).as("and a yes to it is enough").isTrue();
    }

    @Test
    @DisplayName("the silent door says no, git's own door says yes")
    void theSilentDoors() throws Exception {
        Path repo = GitFixtures.repository(outer.resolve("clone"));
        TrustRule.trust(repo.toFile());
        put(outer, "package.json");

        assertThat(TrustRule.mayStart(repo.toFile())).isFalse();
        assertThat(TrustRule.mayStartHere(repo.toFile())).isTrue();
        assertThat(TrustRule.gitMayRun(repo.toFile())).isTrue();
    }

    @Test
    @DisplayName("on the event thread the two answers are remembered apart: git's yes is not taken for every tool's")
    void theTwoAnswersAreRememberedApart() throws Exception {
        put(outer, "package.json");
        File dir = project.toFile();
        List<StartAnswer> heard = new CopyOnWriteArrayList<>();
        for (int look = 0; look < 40 && !heard.contains(StartAnswer.ABOVE); look++) {
            javax.swing.SwingUtilities.invokeAndWait(() -> {
                TrustRule.startHere(dir, false);
                heard.add(TrustRule.start(dir, false).answer());
            });
        }
        assertThat(heard).contains(StartAnswer.ABOVE).doesNotContain(StartAnswer.STARTS);
    }

    @Test
    @DisplayName("what lies in the trusted project itself is the project's, however deep the tool is started")
    void insideTheProjectIsTheProjects() throws Exception {
        put(project, "package.json");
        put(project, ".cargo/config.toml");
        assertThat(look(Files.createDirectories(project.resolve("packages/app"))).starts()).isTrue();
    }

    @Test
    @DisplayName("the home folder, the default workspace and what is above home are never asked about: a project in ~/NMOX gains no question")
    void thePersonsOwnFolders() throws Exception {
        Path workspace = Files.createDirectory(home.resolve("NMOX"));
        for (Path own : List.of(workspace, home, tmp.toRealPath())) {
            put(own, "package.json");
            put(own, "node_modules");
        }
        Path fresh = Files.createDirectory(workspace.resolve("fresh"));
        TrustRule.trust(fresh.toFile());
        assertThat(look(fresh).starts()).isTrue();

        // gone past, and not the end of the look: a folder between home and the workspace's child still counts
        Path group = Files.createDirectories(workspace.resolve("group/app"));
        TrustRule.trust(group.toFile());
        put(group.getParent(), "pom.xml");
        assertThat(look(group).above()).containsExactly(above(group.getParent(), "pom.xml"));
    }

    @Test
    @DisplayName("~/NMOX kept on another disk through a link: the workspace is gone past, and what lies above its real place still counts")
    void theWorkspaceOnAnotherDisk() throws Exception {
        Path disk = Files.createDirectories(tmp.toRealPath().resolve("disk"));
        Path real = Files.createDirectories(disk.resolve("ws"));
        GitFixtures.link(home.resolve("NMOX"), real);
        put(real, "package.json");
        Path app = Files.createDirectories(real.resolve("app"));
        TrustRule.trust(app.toFile());
        assertThat(look(app).starts()).isTrue();
        put(disk, "pom.xml");
        assertThat(look(app).above()).containsExactly(above(disk, "pom.xml"));
    }

    @Test
    @DisplayName("a project outside the home folder: looked at up to the root of the disk")
    void outsideHome() throws Exception {
        Path elsewhere = Files.createDirectories(tmp.toRealPath().resolve("volume/a/b/project"));
        TrustRule.trust(elsewhere.toFile());
        put(tmp.toRealPath().resolve("volume"), "go.work");
        assertThat(look(elsewhere).above()).containsExactly(above(tmp.toRealPath().resolve("volume"), "go.work"));
    }

    @Test
    @DisplayName("one question names every folder and everything found; a yes covers those files, trusts no folder, and lets the next project there start")
    void aYesIsForWhatWasShown() throws Exception {
        put(outer, "package.json");
        put(outer, "node_modules");
        put(outer.getParent(), "pom.xml");
        Path sibling = Files.createDirectories(outer.resolve("sibling"));

        assertThat(look(project).above()).containsExactly(above(outer, "node_modules", "package.json"),
                above(outer.getParent(), "pom.xml"));
        yes(project);
        assertThat(TrustRule.mayStart(project.toFile())).isTrue();
        assertThat(TrustRule.allowedAbove(outer.toFile())).isTrue();

        for (Path folder : List.of(outer, outer.getParent(), sibling)) {
            assertThat(TrustRule.isTrusted(folder.toFile())).as(folder + " is not trusted").isFalse();
            assertThat(TrustRule.mayStart(folder.toFile())).isFalse();
        }
        TrustRule.trust(sibling.toFile());
        assertThat(look(sibling).starts()).as("the same files, and the person has answered").isTrue();
    }

    @Test
    @DisplayName("something new in a folder that was answered for, or another folder, is asked about; a file gone is not")
    void somethingNewIsAsked() throws Exception {
        Path manifest = put(outer, "package.json");
        yes(project);

        put(outer, ".npmrc");
        assertThat(look(project).above()).containsExactly(above(outer, "package.json", ".npmrc"));
        assertThat(TrustRule.allowedAbove(outer.toFile())).isFalse();
        yes(project);

        Files.delete(manifest);
        assertThat(look(project).starts()).isTrue();
        put(outer, "package.json");
        assertThat(look(project).starts()).as("the first yes still stands beside the second").isTrue();

        put(outer.getParent(), ".cargo/config.toml");
        assertThat(look(project).above()).containsExactly(above(outer.getParent(), ".cargo/config.toml"));
    }

    @Test
    @DisplayName("a yes to a file in one folder is not a yes to the same file in a folder beneath it, or above it")
    void aYesIsForOneFolder() throws Exception {
        put(outer, "package.json");
        yes(project);

        Path clone = Files.createDirectories(outer.resolve("other/clone"));
        TrustRule.trust(clone.toFile());
        put(outer.resolve("other"), "package.json");
        put(outer.getParent(), "package.json");
        assertThat(look(clone).above()).containsExactly(above(outer.resolve("other"), "package.json"),
                above(outer.getParent(), "package.json"));
    }

    @Test
    @DisplayName("an ordinary yes to a folder above covers what lies in it: nothing is asked twice")
    void anOrdinaryYesAbove() throws Exception {
        put(outer, "package.json");
        TrustRule.trust(outer.toFile());
        assertThat(look(project).starts()).isTrue();
    }

    @Test
    @DisplayName("the answer is there after a restart, and is still no trust in the folder; a store entry nobody can read is asked about again")
    void afterARestart() throws Exception {
        put(outer, "package.json");
        yes(project);

        FoldersAbove.reloadForTest();
        assertThat(look(project).starts()).isTrue();
        assertThat(TrustRule.isTrusted(outer.toFile())).isFalse();

        FoldersAbove.clearForTest();
        FoldersAbove.reloadForTest();
        assertThat(look(project).answer()).isEqualTo(StartAnswer.ABOVE);
    }

    @Test
    @DisplayName("a yes wakes the project it was asked for and the other trusted ones beneath, each by its own name; a listener is never handed the folder above, which it would take for trusted")
    void whoIsTold() throws Exception {
        put(outer, "package.json");
        Path sibling = Files.createDirectories(outer.resolve("sibling"));
        Path elsewhere = Files.createDirectories(home.resolve("elsewhere"));
        TrustRule.trust(sibling.toFile());
        TrustRule.trust(elsewhere.toFile());
        List<File> told = new CopyOnWriteArrayList<>();
        Consumer<File> listener = told::add;
        TrustRule.addGrantListener(listener);
        try {
            yes(project);
            TrustRule.awaitWakeForTest();
        } finally {
            TrustRule.removeGrantListener(listener);
        }
        assertThat(told).containsExactly(project.toFile(), sibling.toFile());
    }

    @Test
    @DisplayName("a yes to the default workspace that an older version stored is no longer counted, and wakes nobody")
    void anOldYesWakesNobody() throws Exception {
        Path disk = Files.createDirectories(tmp.toRealPath().resolve("disk"));
        Path workspace = Files.createDirectories(disk.resolve("ws"));
        GitFixtures.link(home.resolve("NMOX"), workspace);
        Path app = Files.createDirectories(workspace.resolve("app"));
        TrustRule.trust(app.toFile());
        TrustRule.storeAsAnOlderVersionDid(workspace.toFile());
        put(disk, "pom.xml");
        List<File> told = new CopyOnWriteArrayList<>();
        Consumer<File> listener = told::add;
        TrustRule.addGrantListener(listener);
        try {
            yes(app);
            TrustRule.awaitWakeForTest();
        } finally {
            TrustRule.removeGrantListener(listener);
        }
        assertThat(told).containsExactly(app.toFile());
    }

    @Test
    @DisplayName("a link that leads nowhere counts by its name")
    void aLinkThatLeadsNowhereCounts() throws Exception {
        GitFixtures.link(outer.resolve("node_modules"), outer.resolve("gone"));
        assertThat(look(project).above()).containsExactly(above(outer, "node_modules"));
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
        } finally {
            Files.setPosixFilePermissions(cargo, PosixFilePermissions.fromString("rwx------"));
        }
    }

    @Test
    @DisplayName("a project opened through a link: what lies above its real place counts, which is where the tool is started")
    void throughALink() throws Exception {
        put(outer, "package.json");
        Path link = GitFixtures.link(home.resolve("shortcut"), project);
        assertThat(look(link).above()).containsExactly(above(outer, "package.json"));
    }
}
