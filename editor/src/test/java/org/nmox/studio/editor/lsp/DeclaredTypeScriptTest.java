package org.nmox.studio.editor.lsp;

import static org.assertj.core.api.Assertions.assertThat;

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

/**
 * A clone opened before its npm install is told which TypeScript checks it
 * (ledger 151). That the launch asks is held by TypeScriptMakesWayTest.
 */
class DeclaredTypeScriptTest {

    @TempDir
    Path tmp;

    private final LanguageServerHealth.Notice real = LanguageServerHealth.notice;
    private final List<String> said = new ArrayList<>();
    private File reader;

    @BeforeEach
    void listen() throws Exception {
        LanguageServerHealth.resetForTest();
        LanguageServerHealth.notice = (title, detail, click) -> said.add(title + " | " + detail);
        Path lib = Files.createDirectories(tmp.resolve("app/typescript/lib"));
        Files.writeString(lib.resolveSibling("package.json"), "{\"version\":\"7.1.2\"}");
        reader = lib.resolve("tsc").toFile();
    }

    @AfterEach
    void restore() {
        LanguageServerHealth.notice = real;
        LanguageServerHealth.resetForTest();
    }

    private Path project(String name, String manifest) throws Exception {
        Path dir = Files.createDirectories(tmp.resolve(name));
        Files.writeString(dir.resolve("package.json"), manifest);
        return dir;
    }

    private void opened(Path project) {
        assertThat(DeclaredTypeScript.explained(project.toFile(), reader, "server")).isEqualTo("server");
    }

    @Test
    @DisplayName("both versions and the install are named, once for each project, in its own package manager's words")
    void said() throws Exception {
        Path clone = project("clone", "{\"devDependencies\":{\"typescript\":\"~5.9.3\"}}");
        opened(clone);
        opened(clone);
        assertThat(said).as("once for the project").singleElement().asString()
                .contains("~5.9.3").contains("7.1.2").contains("npm install");

        said.clear();
        Path second = project("second", "{\"dependencies\":{\"typescript\":\"6.0.1\"}}");
        Files.writeString(second.resolve("pnpm-lock.yaml"), "");
        opened(second);
        assertThat(said).as("each project has its own").singleElement().asString().contains("6.0.1").contains("pnpm install");
    }

    @Test
    @DisplayName("nothing is said where no other TypeScript is named, where nothing serves, or for a lone file")
    void quiet() throws Exception {
        opened(project("plain", "{\"name\":\"plain\"}"));
        opened(project("same", "{\"devDependencies\":{\"typescript\":\"^7.0.2\"}}"));
        opened(project("broken", "["));
        opened(project("empty", ""));
        opened(Files.createDirectories(tmp.resolve("none")));
        Path clone = project("clone", "{\"devDependencies\":{\"typescript\":\"~5.9.3\"}}");
        assertThat(DeclaredTypeScript.<String>explained(clone.toFile(), reader, null)).isNull();
        assertThat(DeclaredTypeScript.explained(null, reader, "server")).isEqualTo("server");
        assertThat(said).isEmpty();
    }

    @Test
    @DisplayName("an address in place of a version is cut, not shown whole")
    void cut() throws Exception {
        String address = "git+https://example.test/" + "a".repeat(200);
        assertThat(DeclaredTypeScript.in(project("git", "{\"devDependencies\":{\"typescript\":\"" + address + "\"}}").toFile()))
                .hasSize(41).endsWith("\u2026");
    }
}
