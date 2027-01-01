package org.nmox.studio.tools.npm;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.netbeans.spi.project.ActionProvider;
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
        File at = WebProjectActionProvider.folder(dir.toFile(), kind);
        assertThat(at).isEqualTo(ProjectInspector.kindDir(dir.toFile(), kind)).hasName("backend");
        assertThat(WebProjectCommands.commandFor(at, kind, ActionProvider.COMMAND_RUN)).containsExactly("python3", "-u", "main.py");
        assertThat(WebProjectActionProvider.folder(dir.toFile(), ProjectKind.NODE)).as("no manifest of this kind").isEqualTo(dir.toFile());
        assertThat(Files.readString(Path.of("src/main/java/org/nmox/studio/tools/npm/WebProjectActionProvider.java")))
                .as("and it is started there").contains("label, folder(dir, ");
    }

    @org.junit.jupiter.params.ParameterizedTest(name = "{0}")
    @org.junit.jupiter.params.provider.CsvSource({"NODE, package.json", "RUST, Cargo.toml", "GO, go.mod", "MAVEN, pom.xml",
        "RUBY, Gemfile", "ELIXIR, mix.exs", "DOTNET, App.csproj"})
    @DisplayName("every kind runs beside its manifest, and in the project's folder when it is there")
    void everyKind(ProjectKind kind, String manifest) throws Exception {
        file("README.md");
        file("app/" + manifest);
        assertThat(ProjectInspector.detectKind(dir.toFile())).isEqualTo(kind);
        assertThat(WebProjectActionProvider.folder(dir.toFile(), kind)).hasName("app");
        file(manifest);
        assertThat(WebProjectActionProvider.folder(dir.toFile(), kind)).isEqualTo(dir.toFile());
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
