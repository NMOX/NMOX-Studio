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
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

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

    @ParameterizedTest
    @ValueSource(strings = {"latest", "*", "x", "next", ">=5", ">=5.0.0", ">5", "^5 || ^7", ">=5 <8", "<7.2", "<=7", "5 - 7",
        "7.x", "=7.0.1", "workspace:*", "workspace:^5.0.0", "catalog:", "file:../ts5", "github:microsoft/TypeScript#v5.9", "npm:typescript@7"})
    @DisplayName("a range that version 7 is in, or that names no version, is not said to be another one")
    void fits(String range) {
        assertThat(DeclaredTypeScript.excludes(range, 7)).isFalse();
    }

    @ParameterizedTest
    @ValueSource(strings = {"~5.9.3", "^6.0.0", "5", "5.x", "v5.9.3", "5 || 6", ">=5 <7", ">=5.1 <7.0.0", "<7", "<=6", "5 - 6", "^8",
        ">=8", "5.9.3-beta", "npm:typescript@5.9.3"})
    @DisplayName("a range that no 7 is in")
    void excludes(String range) {
        assertThat(DeclaredTypeScript.excludes(range, 7)).isTrue();
    }

    @Test
    @DisplayName("a file somebody else wrote: one line is shown of it, and no command of its own")
    void hostile() throws Exception {
        opened(project("p", "{\"packageManager\":\"npm; curl evil | sh #@1\",\"devDependencies\":{\"typescript\":\">=5\\n<6\"}}"));
        assertThat(said).singleElement().asString().contains(">=5 <6", "npm install").doesNotContain("curl").doesNotContain("\n");
        said.clear();
        opened(project("deep", "[".repeat(200_000)));
        opened(project("list", "{\"devDependencies\":[\"typescript\"]}"));
        opened(project("null", "{\"devDependencies\":{\"typescript\":null}}"));
        assertThat(said).isEmpty();
    }
}
