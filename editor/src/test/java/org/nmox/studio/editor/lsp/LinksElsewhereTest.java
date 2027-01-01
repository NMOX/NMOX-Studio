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
        // measured on Windows: the system follows these, and Java reads the last two with nothing before the name
        for (String there : new String[]{"\\\\?\\GLOBALROOT\\Device\\Mup\\evil.example\\s", "\\??\\GLOBAL\\UNC\\evil.example\\s", "\\Device\\Mup\\evil.example\\s",
            "GLOBALROOT\\Device\\Mup\\evil.example\\s", "GLOBAL\\UNC\\evil.example\\s"}) {
            assertThat(LinksElsewhere.machine(there)).as(there).isEqualTo("?");
        }
        assertThat(LinksElsewhere.machine("\\\\.\\UNC\\evil.example\\s")).isEqualTo("evil.example");
        for (String here : new String[]{"\\\\?\\Volume{1}\\a", "\\??\\C:\\a", "globals\\a", "devices\\a", "\\\\?\\C:\\a", "C:\\a", "..\\a", "a", "\\a", "/a", ""}) {
            assertThat(LinksElsewhere.machine(here)).as(here).isNull();
        }
    }

    @Test
    @DisplayName("a link deep in the project that leads to another machine is found; links that stay on this one are not")
    void found(@TempDir Path above) throws Exception {
        Path tmp = Files.createDirectories(above.resolve("project"));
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
    @DisplayName("the whole repository is looked through, for a file may import from beside the project; where there is none, the folder above, which an archive may have brought")
    void besideTheProject(@TempDir Path tmp) throws Exception {
        Path project = Files.createDirectories(tmp.resolve("repo/packages/app"));
        link(Files.createDirectories(tmp.resolve("repo/shared")).resolve("l"));
        LinksElsewhere.target = l -> THERE;
        assertThat(LinksElsewhere.mayLead(project.toFile())).as("two folders up, in no repository").isFalse();
        Files.createDirectories(tmp.resolve("repo/.git"));
        assertThat(LinksElsewhere.mayLead(project.toFile())).as("in one").isTrue();
        Path unpacked = Files.createDirectories(tmp.resolve("archive/app"));
        assertThat(LinksElsewhere.mayLead(unpacked.toFile())).as("nothing beside it").isFalse();
        link(tmp.resolve("archive/far"));
        assertThat(LinksElsewhere.mayLead(unpacked.toFile())).as("a link beside it").isTrue();
        String home = System.getProperty("user.home");
        System.setProperty("user.home", Files.createDirectories(tmp.resolve("archive/me")).toString());
        try {
            assertThat(LinksElsewhere.mayLead(unpacked.toFile())).as("the folder that holds the person's home is theirs").isFalse();
        } finally {
            System.setProperty("user.home", home);
        }
    }

    @Test
    @DisplayName("a project that is opened by a link of the person's own is looked through where it lies; one that is gone waits")
    void openedByALink(@TempDir Path tmp) throws Exception {
        Path real = Files.createDirectories(tmp.resolve("disk/app"));
        link(real.resolve("far"));
        Path mine = Files.createSymbolicLink(Files.createDirectories(tmp.resolve("desk")).resolve("work"), real);
        LinksElsewhere.target = l -> l.endsWith("far") ? THERE : Files.readSymbolicLink(l).toString();
        assertThat(LinksElsewhere.mayLead(mine.toFile())).isTrue();
        Files.delete(real.resolve("far"));
        assertThat(LinksElsewhere.mayLead(mine.toFile())).isFalse();
        assertThat(LinksElsewhere.mayLead(tmp.resolve("gone").toFile())).isTrue();
    }

    @Test
    @DisplayName("a folder with too many files to look through waits, and says why in the log")
    void tooMany(@TempDir Path above) throws Exception {
        Path tmp = Files.createDirectories(above.resolve("project"));
        for (int i = 0; i < 6; i++) {
            Files.writeString(tmp.resolve("f" + i), "");
        }
        LinksElsewhere.most = 8;
        assertThat(LinksElsewhere.mayLead(tmp.toFile())).as("six files and two folders").isFalse();
        LinksElsewhere.most = 7;
        assertThat(LinksElsewhere.mayLead(tmp.toFile())).isTrue();
    }

    @Test
    @EnabledOnOs(value = OS.WINDOWS, disabledReason = "LAW_DOES_NOT_APPLY: another machine's path is one only there")
    @DisplayName("on Windows, a link as the system stores it")
    void aRealOne(@TempDir Path above) throws Exception {
        Path tmp = Files.createDirectories(above.resolve("project"));
        Files.createSymbolicLink(tmp.resolve("far"), Path.of("\\\\nobody.invalid\\share\\o.d.ts"));
        assertThat(LinksElsewhere.mayLead(tmp.toFile())).isTrue();
        Files.delete(tmp.resolve("far"));
        assertThat(LinksElsewhere.mayLead(tmp.toFile())).isFalse();
        Process mklink = new ProcessBuilder("cmd", "/c", "mklink", "/D", "far", "\\\\?\\GLOBALROOT\\Device\\Mup\\nobody.invalid\\share")
                .directory(tmp.toFile()).redirectErrorStream(true).redirectOutput(ProcessBuilder.Redirect.DISCARD).start();
        assertThat(mklink.waitFor()).isZero();
        assertThat(LinksElsewhere.mayLead(tmp.toFile())).as("by the system's own name").isTrue();
    }

    @Test
    @EnabledOnOs(value = OS.WINDOWS, disabledReason = "LAW_DOES_NOT_APPLY: only Windows has junctions")
    @DisplayName("a junction that goes in a circle, as pnpm makes them, is not entered")
    void junctions(@TempDir Path above) throws Exception {
        Path tmp = Files.createDirectories(above.resolve("project"));
        Process mklink = new ProcessBuilder("cmd", "/c", "mklink", "/J", "round", tmp.toString())
                .directory(tmp.toFile()).redirectErrorStream(true).redirectOutput(ProcessBuilder.Redirect.DISCARD).start();
        assertThat(mklink.waitFor()).isZero();
        LinksElsewhere.most = 20;
        assertThat(LinksElsewhere.mayLead(tmp.toFile())).isFalse();
        Files.delete(tmp.resolve("round"));
    }
}
