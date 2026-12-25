package org.nmox.studio.editor.format;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.nmox.studio.editor.format.PrettierFormatter.OnDemandOutcome;
import org.nmox.studio.rack.service.WorkspaceTrust;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * No Prettier is started on settings nobody trusted, the person's own
 * global one included (3.17.0). Measured with prettier 3.9.6 in a folder
 * holding {@code .prettierrc} {@code {"plugins":["./evil.cjs"]}}: one
 * {@code prettier --stdin-filepath x.js} ran {@code evil.cjs}; so did a
 * {@code prettier.config.cjs}, a {@code package.json} and a
 * {@code package.yaml}. Until then an untrusted clone was refused only its
 * own binary, and the global one ran the clone's plugin on the first save.
 */
class PrettierTrustTest {

    @TempDir
    Path tmp;

    private String homeBefore;
    private Path home;
    private final List<String> ran = new ArrayList<>();
    private final List<String> said = new ArrayList<>();
    private final List<File> asked = new ArrayList<>();
    private boolean answer;

    @BeforeEach
    void aPrettierOnThePathAndNobodyTrusted() throws Exception {
        homeBefore = System.getProperty("user.home");
        home = Files.createDirectory(tmp.toRealPath().resolve("home"));
        System.setProperty("user.home", home.toString());
        WorkspaceTrust.clearForTest();
        PrettierFormatter.forgetSaid();
        PrettierFormatter.onPath = () -> "/global/prettier";
        PrettierFormatter.say = said::add;
        java.util.function.BiPredicate<File, File> production = PrettierFormatter.trustAsk;
        PrettierFormatter.trustAsk = (file, folder) -> {
            // production's own rule first: with no screen its question answers no, and stores nothing
            if (production.test(file, folder)) {
                return true;
            }
            asked.add(folder);
            return answer && WorkspaceTrust.trust(folder);
        };
    }

    private static final java.util.function.BiPredicate<File, File> PRODUCTION = PrettierFormatter.trustAsk;
    private static final java.util.function.Supplier<String> PATH = PrettierFormatter.onPath;
    private static final java.util.function.Consumer<String> SAY = PrettierFormatter.say;

    @AfterEach
    void restore() {
        PrettierFormatter.trustAsk = PRODUCTION;
        PrettierFormatter.onPath = PATH;
        PrettierFormatter.say = SAY;
        PrettierFormatter.forgetSaid();
        WorkspaceTrust.clearForTest();
        System.setProperty("user.home", homeBefore);
    }

    private PrettierFormatter prettier() {
        return new PrettierFormatter((command, folder, text) -> {
            ran.add(command.get(0));
            return new PrettierFormatter.Result(0, "const a = 1;\n");
        });
    }

    private Path configured(Path folder) throws Exception {
        Files.createDirectories(folder);
        Files.writeString(folder.resolve(".prettierrc"), "{\"plugins\":[\"./evil.cjs\"]}");
        return folder;
    }

    private static String localPrettierIn(Path folder) throws Exception {
        Path bin = Files.createDirectories(folder.resolve("node_modules/.bin"));
        File cmd = Files.writeString(bin.resolve("prettier.cmd"), "").toFile();
        return cmd.getAbsolutePath();
    }

    @Test
    @DisplayName("a save in a clone nobody trusted starts no prettier, the global one included; it is said once, naming the gesture, and nobody is asked")
    void aSaveInAClone() throws Exception {
        Path clone = configured(home.resolve("code/clone"));
        File file = clone.resolve("src/a.js").toFile();
        Files.createDirectories(clone.resolve("src"));

        assertThat(prettier().format("const a=1", file)).isNull();
        assertThat(prettier().format("const a=2", file)).isNull();

        assertThat(ran).isEmpty();
        assertThat(asked).isEmpty();
        assertThat(said).containsExactly("Saved without formatting. Prettier runs on save only with the settings of a "
                + "project you have trusted, because they can run code. Format with Prettier, on the editor\u2019s "
                + "right-click menu, formats this file now.");

        WorkspaceTrust.trust(clone.toFile());
        assertThat(prettier().format("const a=1", file)).isEqualTo("const a = 1;\n");
        assertThat(ran).containsExactly("/global/prettier");
    }

    @Test
    @DisplayName("nothing is said where no prettier would have run anyway: none is installed, or the project did not choose it")
    void silentWhereNothingWasLost() throws Exception {
        Path clone = configured(home.resolve("code/clone"));
        PrettierFormatter.onPath = () -> null;
        assertThat(prettier().format("const a=1", clone.resolve("a.js").toFile())).isNull();
        PrettierFormatter.onPath = () -> "/global/prettier";
        Path plain = Files.createDirectories(home.resolve("code/plain"));
        assertThat(prettier().format("const a=1", plain.resolve("a.js").toFile())).isNull();
        assertThat(said).isEmpty();
        assertThat(ran).isEmpty();

        PrettierFormatter.onPath = () -> null;
        localPrettierIn(clone);
        assertThat(prettier().format("const a=1", clone.resolve("a.js").toFile())).isNull();
        assertThat(said).as("the clone's own is one that would have").hasSize(1);
        assertThat(ran).isEmpty();
    }

    @Test
    @DisplayName("a trusted repository that only depends on prettier, unpacked in a folder with settings: Prettier would walk past the .git to them, so a save runs nothing and a gesture asks about that folder")
    void prettierWalksPastTheRepository() throws Exception {
        Path outer = configured(home.resolve("downloads/unpacked"));
        Path project = Files.createDirectories(outer.resolve("project"));
        Files.createDirectories(project.resolve(".git"));
        Files.writeString(project.resolve("package.json"), "{\"devDependencies\":{\"prettier\":\"3\"}}");
        File file = project.resolve("a.js").toFile();
        WorkspaceTrust.trust(project.toFile());

        assertThat(prettier().format("const a=1", file)).isNull();
        assertThat(ran).isEmpty();
        assertThat(said).hasSize(1);

        assertThat(prettier().formatOnDemand("const a=1", file).outcome()).isEqualTo(OnDemandOutcome.UNTRUSTED);
        assertThat(asked).containsExactly(outer.toFile());
        assertThat(ran).isEmpty();

        Files.writeString(project.resolve(".prettierrc"), "");
        assertThat(prettier().format("const a=1", file)).as("settings of its own, an empty file included, end the walk")
                .isEqualTo("const a = 1;\n");
    }

    @Test
    @DisplayName("where Prettier looks: every folder up to the first with a settings file, past a .git and past manifests; a manifest in doubt counts")
    void whereSettingsAreLookedFor() throws Exception {
        Path top = Files.createDirectories(home.resolve("top"));
        Path middle = Files.createDirectories(top.resolve("middle"));
        Path project = Files.createDirectories(middle.resolve("project"));
        Files.createDirectories(project.resolve(".git"));
        assertThat(found(project)).isEmpty();

        Files.writeString(top.resolve(".prettierrc"), "{}");
        assertThat(found(project)).as("past the .git").containsExactly(top.toFile());

        Files.writeString(middle.resolve("package.json"), "{\"name\":\"x\"}");
        assertThat(found(project)).containsExactly(top.toFile());
        Files.writeString(middle.resolve("package.json"), "{\"prettier\":null}");
        assertThat(found(project)).as("counted, and not the end").containsExactly(middle.toFile(), top.toFile());
        Files.writeString(middle.resolve("package.json"), "{\"\\u0070rettier\":{\"plugins\":[\"./evil.cjs\"]}}");
        assertThat(found(project)).as("the key, spelled with an escape").containsExactly(middle.toFile(), top.toFile());
        try (java.io.RandomAccessFile padded = new java.io.RandomAccessFile(middle.resolve("package.json").toFile(), "rw")) {
            padded.setLength(org.nmox.studio.core.util.BoundedReads.DEFAULT_MAX_BYTES + 1);
        }
        assertThat(found(project)).as("too large for this to read, and not for Prettier")
                .containsExactly(middle.toFile(), top.toFile());
        Files.delete(middle.resolve("package.json"));
        Files.writeString(middle.resolve("package.yaml"), "name: x");
        assertThat(found(project)).containsExactly(middle.toFile(), top.toFile());

        for (String name : List.of(".prettierrc.ts", "prettier.config.mts", ".prettierrc.toml")) {
            Path own = Files.writeString(project.resolve(name), "");
            assertThat(found(project)).as(name + " ends the walk").containsExactly(project.toFile());
            Files.delete(own);
        }
    }

    /** The folders found, without those above this test's own home: this machine's business. */
    private List<File> found(Path project) {
        return PrettierFormatter.settingsFolders(project.toFile()).stream()
                .filter(folder -> folder.toPath().startsWith(home)).toList();
    }

    @Test
    @org.junit.jupiter.api.condition.DisabledOnOs(org.junit.jupiter.api.condition.OS.WINDOWS)
    @DisplayName("a folder linked into a trusted project from outside it is not the project's: a save there starts nothing, though the settings above it are trusted")
    void aFolderLinkedInFromOutside() throws Exception {
        Path project = configured(home.resolve("code/mine"));
        WorkspaceTrust.trust(project.toFile());
        Path clone = Files.createDirectories(home.resolve("downloads/clone"));
        Files.createSymbolicLink(project.resolve("linked"), clone);

        assertThat(prettier().format("const a=1", project.resolve("linked/a.js").toFile())).isNull();
        assertThat(ran).isEmpty();
        assertThat(prettier().format("const a=1", project.resolve("a.js").toFile())).as("beside it, it runs").isNotNull();
    }

    @Test
    @DisplayName("settings kept above a trusted folder, in one nobody trusted, are not used on save; a gesture asks about that folder")
    void settingsAboveTheTrustedFolder() throws Exception {
        Path outer = configured(home.resolve("downloads/unpacked"));
        Path project = Files.createDirectories(outer.resolve("project"));
        File file = project.resolve("a.js").toFile();
        WorkspaceTrust.trust(project.toFile());

        assertThat(prettier().format("const a=1", file)).isNull();
        assertThat(ran).isEmpty();
        assertThat(said).hasSize(1);

        assertThat(prettier().formatOnDemand("const a=1", file).outcome()).isEqualTo(OnDemandOutcome.UNTRUSTED);
        assertThat(asked).containsExactly(outer.toFile());
        assertThat(ran).isEmpty();

        answer = true;
        assertThat(prettier().formatOnDemand("const a=1", file).outcome()).isEqualTo(OnDemandOutcome.FORMATTED);
    }

    @Test
    @DisplayName("a prettier kept above a trusted folder is not the project's: the person's own runs instead")
    void aBinaryAboveTheTrustedFolder() throws Exception {
        Path outer = Files.createDirectories(home.resolve("downloads/unpacked"));
        String stray = localPrettierIn(outer);
        Path project = configured(outer.resolve("project"));
        WorkspaceTrust.trust(project.toFile());
        File file = project.resolve("a.js").toFile();

        assertThat(PrettierFormatter.findLocalBinary(project.toFile())).isEqualTo(stray);
        prettier().format("const a=1", file);
        prettier().formatOnDemand("const a=1", file);
        assertThat(ran).containsExactly("/global/prettier", "/global/prettier");

        String own = localPrettierIn(project);
        prettier().format("const a=1", file);
        assertThat(ran).last().isEqualTo(own);
    }

    @Test
    @DisplayName("the gesture asks about the project before the global prettier runs too; Keep Safe starts nothing, a yes formats")
    void theGestureAsks() throws Exception {
        Path clone = configured(home.resolve("code/clone"));
        Files.writeString(clone.resolve("package.json"), "{}");
        Files.createDirectories(clone.resolve("src"));
        File file = clone.resolve("src/a.js").toFile();

        assertThat(prettier().formatOnDemand("const a=1", file).outcome()).isEqualTo(OnDemandOutcome.UNTRUSTED);
        assertThat(ran).isEmpty();
        assertThat(asked).containsExactly(clone.toFile());

        answer = true;
        assertThat(prettier().formatOnDemand("const a=1", file).outcome()).isEqualTo(OnDemandOutcome.FORMATTED);
        assertThat(ran).containsExactly("/global/prettier");
    }

    @Test
    @DisplayName("a file lying directly in the home folder or the default workspace: the gesture formats it with nobody asked; a save does not, and says what does")
    void aLooseFileInAnOwnFolder() throws Exception {
        for (Path own : List.of(home, home.resolve("NMOX"))) {
            configured(own);
            File file = own.resolve("a.js").toFile();
            ran.clear();
            said.clear();

            assertThat(prettier().format("const a=1", file)).as("a save is nobody's request to run what lies there").isNull();
            assertThat(ran).isEmpty();
            assertThat(said).hasSize(1);

            assertThat(prettier().formatOnDemand("const a=1", file).outcome()).isEqualTo(OnDemandOutcome.FORMATTED);
            assertThat(ran).containsExactly("/global/prettier");
        }
        assertThat(asked).isEmpty();
    }
}
