package org.nmox.studio.tools.npm;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.netbeans.spi.project.ActionProvider;
import org.nmox.studio.core.trust.TrustRule;
import org.nmox.studio.rack.devices.ProjectInspector;
import org.nmox.studio.rack.devices.ProjectInspector.ProjectKind;

import static org.assertj.core.api.Assertions.assertThat;

/** A project whose manifest is one folder down, and what a run's first line says about its address. */
class RunOneFolderDownTest {

    @TempDir
    Path dir;

    private void file(String name) throws Exception {
        Path f = dir.resolve(name);
        Files.createDirectories(f.getParent());
        Files.writeString(f, "");
    }

    @Test
    @DisplayName("backend/pyproject.toml and backend/main.py: Run starts it in backend, as IGNITION does")
    void nestedPython() throws Exception {
        file("README.md");
        file("backend/pyproject.toml");
        file("backend/main.py");
        ProjectKind kind = ProjectInspector.detectKind(dir.toFile());
        assertThat(kind).isEqualTo(ProjectKind.PYTHON);
        WebProjectActionProvider.Start start = start(kind, ActionProvider.COMMAND_RUN);
        assertThat(start.at()).hasName("backend");
        assertThat(start.command()).containsExactly("python3", "-u", "main.py");
        assertThat(Files.readString(Path.of("src/main/java/org/nmox/studio/tools/npm/WebProjectActionProvider.java")))
                .as("and it is started there").contains("label, start.at(), Map.of(), start.command(),");
    }

    private WebProjectActionProvider.Start start(ProjectKind kind, String action) {
        File at = new WebProjectActionProvider.KindCache(0, d -> kind).folder(dir.toFile(), 1);
        return WebProjectActionProvider.startOf(dir.toFile(), at, kind, action);
    }

    @Test
    @DisplayName("package.json in place with a test script, a contract one folder down: Test starts npm where it did")
    void nothingToStartBesideTheManifest() throws Exception {
        file("package.json");
        Files.writeString(dir.resolve("package.json"), "{\"scripts\":{\"test\":\"vitest run\"}}");
        file("contracts/Clarinet.toml");
        assertThat(ProjectInspector.detectKind(dir.toFile())).as("what was opened decides (3.24.30)").isEqualTo(ProjectKind.NODE);
        // and a kind one folder down that has no word for it, as the contract was until then, hands it on
        for (ProjectKind kind : java.util.List.of(ProjectKind.NODE, ProjectKind.CLARITY)) {
            assertThat(start(kind, ActionProvider.COMMAND_TEST)).as(kind.name())
                    .isEqualTo(new WebProjectActionProvider.Start(dir.toFile(), java.util.List.of("npm", "test")));
            assertThat(start(kind, ActionProvider.COMMAND_CLEAN)).as("and nothing where neither has it: " + kind).isNull();
        }
    }

    /** Presses Run in a project that is trusted. Without node_modules the press ends at the offer to install. */
    private static void pressRun(Path project) {
        new WebProjectActionProvider(new WebProject(org.openide.filesystems.FileUtil.toFileObject(project.toFile()),
                new org.netbeans.spi.project.ProjectState() {
                    @Override
                    public void markModified() {
                        // nothing here is saved
                    }

                    @Override
                    public void notifyDeleted() {
                        // nor deleted
                    }
                })).invokeAction(ActionProvider.COMMAND_RUN, org.openide.util.Lookup.EMPTY);
    }

    @Test
    @DisplayName("a link in a trusted project that leads to a stranger's folder: nothing starts there unasked")
    void aLinkLeadsOut() throws Exception {
        String needsInstall = "{\"scripts\":{\"dev\":\"vite\"},\"dependencies\":{\"vite\":\"8\"}}";
        file("clone/package.json");
        Files.writeString(dir.resolve("clone/package.json"), needsInstall);
        file("mine/README.md");
        Files.createSymbolicLink(dir.resolve("mine/app"), dir.resolve("clone"));
        file("ours/README.md");
        file("ours/app/package.json");
        Files.writeString(dir.resolve("ours/app/package.json"), needsInstall);
        assertThat(TrustRule.trust(dir.resolve("mine").toFile())).isTrue();
        assertThat(TrustRule.trust(dir.resolve("ours").toFile())).isTrue();
        Balloons.clearForTest();
        pressRun(dir.resolve("mine"));
        pressRun(dir.resolve("ours"));
        long until = System.nanoTime() + 20_000_000_000L;
        while (Balloons.liveCount() == 0 && System.nanoTime() < until) {
            Thread.onSpinWait();
        }
        assertThat(Balloons.keysForTest()).as("the folder of the project itself goes on, and is the one that needs the install")
                .singleElement().asString().startsWith("install:")
                .satisfies(key -> assertThat(Path.of(key.substring("install:".length())).toRealPath())
                        .isEqualTo(dir.resolve("ours/app").toRealPath())); // Windows writes one folder in two ways
    }

    @org.junit.jupiter.params.ParameterizedTest(name = "{0}")
    @org.junit.jupiter.params.provider.CsvSource({"NODE, package.json", "RUST, Cargo.toml", "GO, go.mod", "MAVEN, pom.xml",
        "RUBY, Gemfile", "ELIXIR, mix.exs", "DOTNET, App.csproj"})
    @DisplayName("every kind runs beside its manifest, and in the project's folder when it is there")
    void everyKind(ProjectKind kind, String manifest) throws Exception {
        file("README.md");
        file("app/" + manifest);
        if (kind == ProjectKind.NODE) {
            Files.writeString(dir.resolve("app/" + manifest), "{\"scripts\":{\"test\":\"vitest run\"}}");
        }
        assertThat(ProjectInspector.detectKind(dir.toFile())).isEqualTo(kind);
        assertThat(start(kind, ActionProvider.COMMAND_TEST).at()).hasName("app");
        Files.copy(dir.resolve("app/" + manifest), dir.resolve(manifest));
        assertThat(start(kind, ActionProvider.COMMAND_TEST).at()).isEqualTo(dir.toFile());
    }

    @Test
    @DisplayName("a banner that names no address announces none")
    void phantom() {
        assertThat(WebProjectActionProvider.servingUrlFor("Starting Development Server (hot reload on)...")).isNull();
    }

    @Test
    @DisplayName("php's own banner gives its address without the bracket")
    void php() {
        assertThat(WebProjectActionProvider.servingUrlFor("[Wed Dec 30 19:00:00 2026] PHP 8.5.1 Development Server (http://127.0.0.1:8001) started"))
                .isEqualTo("http://127.0.0.1:8001/");
    }

    @Test
    @DisplayName("another tool's https banner keeps its own scheme and host")
    void https() {
        assertThat(WebProjectActionProvider.servingUrlFor("Development Server (https://localhost:3000) ready"))
                .startsWith("https://localhost:3000");
    }
}
