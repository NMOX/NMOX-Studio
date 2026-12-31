package org.nmox.studio.rack.projectstudio;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * A Go starter has a name Go can build (ledger 161). Each name here was
 * tried with go 1.27.5 on the starter's own shape: {@code go build ./...},
 * {@code go run .} and {@code go test ./...}.
 */
class GoModuleTest {

    @TempDir
    Path parent;

    /** "main" builds and runs, and its test does not; "fmt" and "log" are packages Go has already, and from "con" on Windows has them. */
    @ParameterizedTest
    @ValueSource(strings = {"go", "cmd", "c-md", "std", "all", "tool", "work", "toolchain", "main", "fmt", "log", "image", "Go",
        "builtin", "arena", "simd", "con", "aux", "nul", "prn", "com1", "lpt9"})
    @DisplayName("a name that is Go's own is refused, in words, and nothing is written")
    void taken(String name) {
        File dir = parent.resolve("taken").toFile();
        assertThatThrownBy(() -> ProjectTemplates.GO_SERVICE.generate(dir, name)).isInstanceOf(IOException.class)
                .hasMessageContaining(name).hasMessageContaining("Go").hasMessageContaining("another name");
        assertThat(dir).doesNotExist();
    }

    @ParameterizedTest
    @ValueSource(strings = {"___", "_.-", "."})
    @DisplayName("a name of signs only leaves no name for the module, and is refused")
    void signsOnly(String name) {
        File dir = parent.resolve("signs").toFile();
        assertThatThrownBy(() -> ProjectTemplates.GO_SERVICE.generate(dir, name)).isInstanceOf(IOException.class)
                .hasMessageContaining("letter");
        assertThat(dir).doesNotExist();
    }

    @ParameterizedTest
    @ValueSource(strings = {"my-app", "my.app", "2048", "v2", "test", "vendor", "internal", "http", "gopher", "go-2", "com", "com10"})
    @DisplayName("a name that builds is kept")
    void builds(String name) throws IOException {
        File dir = parent.resolve(name).toFile();
        ProjectTemplates.GO_SERVICE.generate(dir, name);
        assertThat(Files.readString(dir.toPath().resolve("go.mod")))
                .startsWith("module " + name.replaceAll("[^a-z0-9]", "") + "\n");
    }

    @Test
    @DisplayName("the other starters may have those names")
    void others() throws IOException {
        for (String name : new String[] {"go", "cmd", "main"}) {
            ProjectTemplates.PYTHON_CLI.generate(parent.resolve("python-" + name).toFile(), name);
            ProjectTemplates.VANILLA.generate(parent.resolve("vanilla-" + name).toFile(), name);
        }
    }

    @Test
    @DisplayName("the wizard says it before it locks and starts, for the starter that is selected")
    void theWizardAsksFirst() throws IOException {
        String src = Files.readString(Path.of("src/main/java/org/nmox/studio/rack/projectstudio/NewProjectDialog.java"),
                StandardCharsets.UTF_8);
        String create = src.substring(src.indexOf("private void createProject()"));
        assertThat(create.indexOf("GoModule.refusal(template, name)")).isPositive()
                .isLessThan(create.indexOf("setBusy(true)"));
    }
}
