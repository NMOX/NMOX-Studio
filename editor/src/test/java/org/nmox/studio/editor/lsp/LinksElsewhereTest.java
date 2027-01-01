package org.nmox.studio.editor.lsp;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.api.io.TempDir;

import static org.assertj.core.api.Assertions.assertThat;

/** TypeScript 7's server follows a link to another computer, so a folder without trust is looked through first. */
class LinksElsewhereTest {

    private static final String THERE = "\\\\evil.example\\share\\o.d.ts";

    @AfterEach
    void restore() {
        LinksElsewhere.target = link -> Files.readSymbolicLink(link).toString();
        LinksElsewhere.most = 200_000;
    }

    private static Path link(Path at) throws IOException {
        return Files.createSymbolicLink(at, Path.of("beside"));
    }

    @Test
    @DisplayName("the machine a path names, as Windows writes it in its four ways; a long path of this machine names none")
    void machines() {
        assertThat(LinksElsewhere.machine(THERE)).isEqualTo("evil.example");
        assertThat(LinksElsewhere.machine("//Evil.Example/share")).isEqualTo("evil.example");
        assertThat(LinksElsewhere.machine("\\\\?\\UNC\\evil.example\\share")).isEqualTo("evil.example");
        assertThat(LinksElsewhere.machine("\\??\\UNC\\evil.example\\share")).isEqualTo("evil.example");
        assertThat(LinksElsewhere.machine("\\\\evil.example")).isEqualTo("evil.example");
        for (String here : new String[]{"\\\\?\\C:\\a", "C:\\a", "..\\a", "a", "\\a", "/a", ""}) {
            assertThat(LinksElsewhere.machine(here)).as(here).isNull();
        }
    }

    @Test
    @DisplayName("a link deep in the project that leads to another machine is found; links that stay on this one are not")
    void found(@TempDir Path tmp) throws Exception {
        Path deep = Files.createDirectories(tmp.resolve("src/a/b"));
        Files.writeString(deep.resolve("a.ts"), "");
        assertThat(LinksElsewhere.mayLead(tmp.toFile())).as("no link").isFalse();
        link(deep.resolve("l"));
        assertThat(LinksElsewhere.mayLead(tmp.toFile())).as("a link that stays").isFalse();
        LinksElsewhere.target = l -> THERE;
        assertThat(LinksElsewhere.mayLead(tmp.toFile())).as("one that does not").isTrue();
        assertThat(LinksElsewhere.look(tmp, "evil.example")).as("the machine the project lies on").isFalse();
        assertThat(LinksElsewhere.look(tmp, "office")).as("a third one").isTrue();
        LinksElsewhere.target = l -> {
            throw new IOException("unread");
        };
        assertThat(LinksElsewhere.mayLead(tmp.toFile())).as("one nobody can read").isTrue();
    }

    @Test
    @DisplayName("the whole repository is looked through, for a file may import from beside the project; a folder in no repository only itself")
    void besideTheProject(@TempDir Path tmp) throws Exception {
        Path project = Files.createDirectories(tmp.resolve("repo/app"));
        link(Files.createDirectories(tmp.resolve("repo/shared")).resolve("l"));
        LinksElsewhere.target = l -> THERE;
        assertThat(LinksElsewhere.mayLead(project.toFile())).as("no repository").isFalse();
        Files.createDirectories(tmp.resolve("repo/.git"));
        assertThat(LinksElsewhere.mayLead(project.toFile())).as("in one").isTrue();
    }

    @Test
    @DisplayName("a folder with too many files to look through waits, and says why in the log")
    void tooMany(@TempDir Path tmp) throws Exception {
        for (int i = 0; i < 6; i++) {
            Files.writeString(tmp.resolve("f" + i), "");
        }
        LinksElsewhere.most = 7;
        assertThat(LinksElsewhere.mayLead(tmp.toFile())).as("six files and the folder").isFalse();
        LinksElsewhere.most = 6;
        assertThat(LinksElsewhere.mayLead(tmp.toFile())).isTrue();
    }

    @Test
    @EnabledOnOs(value = OS.WINDOWS, disabledReason = "LAW_DOES_NOT_APPLY: another machine's path is one only there")
    @DisplayName("on Windows, a link as the system stores it")
    void aRealOne(@TempDir Path tmp) throws Exception {
        Files.createSymbolicLink(tmp.resolve("far"), Path.of("\\\\nobody.invalid\\share\\o.d.ts"));
        assertThat(LinksElsewhere.mayLead(tmp.toFile())).isTrue();
    }
}
