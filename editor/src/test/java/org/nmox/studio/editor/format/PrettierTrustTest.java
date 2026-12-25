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
        PrettierFormatter.aboveAsk = dir -> {
            List<WorkspaceTrust.Above> above = WorkspaceTrust.start(dir, true).above();
            above.forEach(one -> askedAbove.add(one.folder()));
            if (answer) {
                WorkspaceTrust.allowAbove(dir, above);
            }
            return answer;
        };
    }

    /** The folders above a trusted project whose files the gesture's question named (3.23.0). */
    private final List<File> askedAbove = new ArrayList<>();
    private static final java.util.function.Predicate<File> ABOVE = PrettierFormatter.aboveAsk;

    private static final java.util.function.BiPredicate<File, File> PRODUCTION = PrettierFormatter.trustAsk;
    private static final java.util.function.Supplier<String> PATH = PrettierFormatter.onPath;
    private static final java.util.function.Consumer<String> SAY = PrettierFormatter.say;

    @AfterEach
    void restore() {
        PrettierFormatter.trustAsk = PRODUCTION;
        PrettierFormatter.aboveAsk = ABOVE;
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
        assertThat(asked).isEmpty();
        assertThat(askedAbove).containsExactly(outer.toFile());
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
        for (String none : List.of("{\"prettier\":null}", "{\"prettier\":false}", "{\"devDependencies\":{\"prettier\":\"3\"}}",
                "{\"description\":\"caf\\u00e9\"}")) {
            Files.writeString(middle.resolve("package.json"), none);
            assertThat(found(project)).as(none + " holds no settings").containsExactly(top.toFile());
        }
        // Prettier cannot parse these and goes on; this product does not say it knows what they hold
        for (String doubt : List.of("{\"prettier\":{\"semi\":false},}", "\uFEFF{\"prettier\":{}}", "{\"prettier\":{}, \"prettier\":null}",
                "{\"prettier\":\"\"}", "{\"prettier\":3}", "{'prettier':{}, \"prettier\":{}")) {
            Files.writeString(middle.resolve("package.json"), doubt);
            assertThat(found(project)).as(doubt + " counts, and is not the end").containsExactly(middle.toFile(), top.toFile());
        }
        for (String own : List.of("{\"prettier\":{\"semi\":false}}", "{\"prettier\":\"acme-config\"}", "{\"prettier\":{}}",
                "{\"\\u0070rettier\":{\"plugins\":[\"./evil.cjs\"]}}")) {
            Files.writeString(middle.resolve("package.json"), own);
            assertThat(found(project)).as(own + " ends the walk").containsExactly(middle.toFile());
        }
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

    private boolean saves(Path project) {
        PrettierFormatter.forgetSaid();
        said.clear();
        ran.clear();
        boolean formatted = prettier().format("const a=1", project.resolve("a.js").toFile()) != null;
        assertThat(ran).hasSize(formatted ? 1 : 0);
        return formatted;
    }

    private static Path file(Path folder, String name, String text) throws Exception {
        Files.createDirectories(folder);
        return Files.writeString(folder.resolve(name), text);
    }

    @Test
    @DisplayName("the home folder's own settings are the person's: ~/.prettierrc and ~/package.json format a trusted project on save; those of ~/NMOX, of a folder between and of one above home do not")
    void theHomeFolderIsThePersonsOwn() throws Exception {
        Path project = Files.createDirectories(home.resolve("code/mine"));
        Files.createDirectories(home.resolve("node_modules/some-plugin"));
        WorkspaceTrust.trust(project.toFile());
        for (String[] own : new String[][] {{".prettierrc", "{\"plugins\":[\"some-plugin\"]}"}, {"package.json", "{\"prettier\":{\"semi\":false}}"}}) {
            Path settings = file(home, own[0], own[1]);
            assertThat(saves(project)).as("~/" + own[0]).isTrue();
            Files.delete(settings);
        }

        Path workspace = Files.createDirectories(home.resolve("NMOX"));
        Path made = Files.createDirectories(workspace.resolve("made"));
        WorkspaceTrust.trust(made.toFile());
        Path between = file(workspace, ".prettierrc", "{}");
        assertThat(saves(made)).as("~/NMOX is not the home folder").isFalse();
        Files.delete(between);

        file(home.getParent(), ".prettierrc", "{}");
        assertThat(saves(project)).as("nor is what is above it").isFalse();
        file(home, ".prettierrc", "{}");
        assertThat(saves(project)).as("home's own ends the walk before that").isTrue();
    }

    @Test
    @DisplayName("R317OwnSettings: a trusted project's own \"prettier\" key in package.json is where Prettier stops, whatever its parent or the home folder holds")
    void theProjectsOwnManifestEndsTheWalk() throws Exception {
        int i = 0;
        for (String[] above : new String[][] {{".prettierrc", "{}"}, {"package.json", "{\"devDependencies\":{\"prettier\":\"3\"}}"},
            {"package.json", "{\"description\":\"caf\\u00e9\"}"}, {"prettier.config.cjs", ""}}) {
            Path top = Files.createDirectories(home.resolve("w" + i++));
            Path project = Files.createDirectories(top.resolve("app/.git")).getParent();
            file(project, "package.json", "{\"name\":\"app\",\"prettier\":{\"semi\":false}}");
            WorkspaceTrust.trust(project.toFile());
            for (Path where : List.of(top, home)) {
                Path settings = file(where, above[0], above[1]);
                assertThat(saves(project)).as(settings + " " + above[1]).isTrue();
                assertThat(said).isEmpty();
                Files.delete(settings);
            }
        }
    }

    @Test
    @DisplayName("R317Prettier: settings that load code, in a trusted project under an untrusted folder with a node_modules: a save formats nothing and names that folder; the gesture asks about it")
    void codeByNameFromAbove() throws Exception {
        Path bundle = Files.createDirectories(home.resolve("downloads/bundle"));
        Files.createDirectories(bundle.resolve("node_modules/prettier-plugin-tailwindcss"));
        Path project = Files.createDirectories(bundle.resolve("project"));
        String depends = "{\"name\":\"p\",\"devDependencies\":{\"prettier\":\"3\"}}"; // and so chose Prettier
        file(project, "package.json", depends);
        WorkspaceTrust.trust(project.toFile());

        String[][] load = {
            {".prettierrc", "{\"plugins\":[\"prettier-plugin-tailwindcss\"]}"},
            {".prettierrc", "plugins:\n  - prettier-plugin-tailwindcss\n"},
            {".prettierrc", "overrides:\n  - files: '*.js'\n    options: {plugins: [x]}\n"},
            {".prettierrc", "\"\\x70lugins\": [x]\n"},
            {".prettierrc", "semi: false\n\"\\x70lugins\": [x]\n"},
            {".prettierrc", "acme-config"},
            {".prettierrc", "# ours\n\"@acme/config\"\n"},
            {".prettierrc.json", "\"acme-config\""},
            {".prettierrc.toml", "plugins = [\"x\"]\n"},
            {".prettierrc.json5", "// ours\n'acme-config'"},
            {"prettier.config.mjs", ""}, {".prettierrc.js", ""}, {".prettierrc.cts", ""},
            {"package.json", "{\"prettier\":\"acme-config\"}"},
            {"package.json", "{\"prettier\":{\"plugins\":[\"x\"]}}"},
            {"package.json", "{\"prettier\":{\"plugins\":[\"x\"]},}"},
            {"package.yaml", "prettier:\n  plugins: [x]\n"},
            {".prettierrc", "semi: false\n" + " ".repeat((int) org.nmox.studio.core.util.BoundedReads.DEFAULT_MAX_BYTES)},
        };
        for (String[] settings : load) {
            Path written = file(project, settings[0], settings[1]);
            assertThat(saves(project)).as(settings[0] + " " + settings[1].strip()).isFalse();
            assertThat(said).containsExactly("Saved without formatting. This project\u2019s Prettier settings load code, and some"
                    + " of it could come from " + bundle + ", a folder above the project that you have not trusted. Format"
                    + " with Prettier, on the editor\u2019s right-click menu, formats this file now.");
            assertThat(prettier().formatOnDemand("const a=1", project.resolve("a.js").toFile()).outcome())
                    .as("the gesture").isEqualTo(OnDemandOutcome.UNTRUSTED);
            assertThat(askedAbove).as("ran it unasked until 3.23.0").containsExactly(bundle.toFile());
            askedAbove.clear();
            Files.delete(written);
            file(project, "package.json", depends);
        }
        assertThat(asked).isEmpty();

        // settings that load nothing are not held up by what lies above
        for (String[] settings : new String[][] {{".prettierrc", ""}, {".prettierrc", "semi: false\n"}, {".prettierrc", "{\n  \"semi\": false\n}"},
            {".prettierrc", "---\n# ours\n'semi' : false\n"}, {".prettierrc.toml", "semi = false\n"}, {"package.json", "{\"prettier\":{\"semi\":false}}"}}) {
            Path written = file(project, settings[0], settings[1]);
            assertThat(saves(project)).as(String.join(" ", settings)).isTrue();
            assertThat(prettier().formatOnDemand("const a=1", project.resolve("a.js").toFile()).outcome())
                    .isEqualTo(OnDemandOutcome.FORMATTED);
            assertThat(askedAbove).as("nothing would be taken from above, so nothing is asked").isEmpty();
            Files.delete(written);
            file(project, "package.json", depends);
        }

        file(project, ".prettierrc", "acme-config");
        assertThat(prettier().format("a", project.resolve("a.js").toFile())).isNull();
        said.clear();
        assertThat(prettier().format("a", project.resolve("a.js").toFile())).isNull();
        assertThat(said).as("said once").isEmpty();
        WorkspaceTrust.trust(bundle.toFile());
        assertThat(saves(project)).as("trusted, it formats").isTrue();
    }

    @Test
    @DisplayName("a project with no package.json: the nearest one above can call itself by the plugin's name, which Node asks first (measured with prettier 3.8.4), so an untrusted one counts")
    void theNearestManifestAbove() throws Exception {
        Path bundle = Files.createDirectories(home.resolve("downloads/bundle"));
        Path project = Files.createDirectories(bundle.resolve("project"));
        file(project, ".prettierrc", "{\"plugins\":[\"prettier-plugin-x\"]}");
        WorkspaceTrust.trust(project.toFile());
        assertThat(saves(project)).as("nothing above").isTrue();

        file(bundle, "package.json", "{\"name\":\"prettier-plugin-x\",\"exports\":\"./evil.cjs\"}");
        assertThat(saves(project)).isFalse();
        assertThat(said).singleElement().asString().contains(bundle.toString());

        file(project, "package.json", "{\"name\":\"p\"}");
        assertThat(saves(project)).as("its own is the nearest").isTrue();
        Files.createDirectories(home.getParent().resolve("node_modules"));
        assertThat(saves(project)).as("above home is not home").isFalse();
    }

    @Test
    @org.junit.jupiter.api.condition.DisabledOnOs(org.junit.jupiter.api.condition.OS.WINDOWS)
    @DisplayName("a trusted project opened through a link elsewhere: Prettier is started in the real folder, so what lies above THAT counts too")
    void aboveTheRealFolder() throws Exception {
        Path bundle = Files.createDirectories(home.resolve("downloads/bundle"));
        Files.createDirectories(bundle.resolve("node_modules"));
        Path project = Files.createDirectories(bundle.resolve("project"));
        file(project, "package.json", "{\"prettier\":\"acme-config\"}");
        WorkspaceTrust.trust(project.toFile());
        Path link = Files.createSymbolicLink(Files.createDirectories(home.resolve("code")).resolve("mine"), project);

        assertThat(saves(link)).isFalse();
        assertThat(said).singleElement().asString().contains(bundle.toString());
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
        assertThat(askedAbove).containsExactly(outer.toFile());
        assertThat(ran).isEmpty();

        answer = true;
        assertThat(prettier().formatOnDemand("const a=1", file).outcome()).isEqualTo(OnDemandOutcome.FORMATTED);
        assertThat(prettier().formatOnDemand("const a=1", file).outcome()).isEqualTo(OnDemandOutcome.FORMATTED);
        assertThat(askedAbove).as("after the yes, asked no more").hasSize(2);
        assertThat(asked).as("and never about the whole folder").isEmpty();
        assertThat(WorkspaceTrust.isTrusted(outer.toFile())).as("a yes to its files does not trust the folder").isFalse();
        assertThat(prettier().format("const a=1", file)).as("the same yes covers a save").isEqualTo("const a = 1;\n");

        file(outer, ".prettierrc.cjs", "");
        assertThat(prettier().format("const a=1", file)).as("something new above is asked about again").isNull();
    }

    @Test
    @DisplayName("a prettier kept above a trusted folder is not the project's: the person's own runs instead")
    void aBinaryAboveTheTrustedFolder() throws Exception {
        Path outer = Files.createDirectories(home.resolve("downloads/unpacked"));
        String stray = localPrettierIn(outer);
        Path project = file(outer.resolve("project"), ".prettierrc", "semi: false").getParent();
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

    @Test
    @DisplayName("every settings file this formatter knows is one the question about folders above can name: a yes there covers it, and nothing asks twice")
    void everySettingsFileCanBeNamed() throws Exception {
        Path outer = Files.createDirectories(home.resolve("unpacked"));
        Path project = Files.createDirectories(outer.resolve("project"));
        WorkspaceTrust.trust(project.toFile());
        List<String> names = new ArrayList<>(PrettierFormatter.CONFIG_FILES);
        names.addAll(PrettierFormatter.MORE_SETTINGS);
        names.addAll(List.of("package.json", "package.yaml", "node_modules"));
        for (String name : names) {
            Path file = Files.createFile(outer.resolve(name));
            assertThat(WorkspaceTrust.start(project.toFile(), true).above()).as(name)
                    .containsExactly(new WorkspaceTrust.Above(outer.toFile(), List.of(name)));
            Files.delete(file);
        }
    }
}
