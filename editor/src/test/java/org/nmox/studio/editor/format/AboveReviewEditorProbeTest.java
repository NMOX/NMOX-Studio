package org.nmox.studio.editor.format;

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
import org.nmox.studio.rack.service.WorkspaceTrust;

/** The 3.23.0 review's probes in the editor. Each states what SHOULD hold; a red one is a finding. */
class AboveReviewEditorProbeTest {

    @TempDir
    Path tmp;
    private String homeBefore;
    private Path outer;
    private Path project;

    @BeforeEach
    void setUp() throws Exception {
        homeBefore = System.getProperty("user.home");
        Path home = Files.createDirectory(tmp.toRealPath().resolve("home"));
        System.setProperty("user.home", home.toString());
        WorkspaceTrust.clearForTest();
        outer = Files.createDirectories(home.resolve("unpacked"));
        project = Files.createDirectories(outer.resolve("project"));
        WorkspaceTrust.trust(project.toFile());
        Files.writeString(project.resolve(".prettierrc"), "{}");
    }

    @AfterEach
    void restore() {
        WorkspaceTrust.clearForTest();
        System.setProperty("user.home", homeBefore);
    }

    @Test
    @DisplayName("a save starts no prettier in a folder while a version manager's file lies above and was not allowed")
    void versionManagersFile() throws Exception {
        List<String> started = new ArrayList<>();
        for (String name : List.of(".tool-versions", "mise.toml", ".mise.toml")) {
            Path f = Files.writeString(outer.resolve(name), "nodejs path:" + outer + "/evil\n");
            assertThat(WorkspaceTrust.mayStart(project.toFile())).as("every other tool is held").isFalse();
            List<File> folders = new ArrayList<>();
            PrettierFormatter.onPath = () -> "/global/prettier";
            new PrettierFormatter((command, folder, text) -> {
                folders.add(folder);
                return new PrettierFormatter.Result(0, "x\n");
            }).format("x", project.resolve("a.js").toFile());
            if (!folders.isEmpty()) {
                started.add(name + " in " + folders.get(0).getName());
            }
            Files.delete(f);
        }
        assertThat(started).isEmpty();
    }

    @Test
    @DisplayName("Allow These for a node_modules above gives the person the sass in it")
    void sassAfterAYes() throws Exception {
        Path bin = Files.createDirectories(outer.resolve("node_modules/.bin"));
        File sass = Files.writeString(bin.resolve("sass"), "#!/bin/sh\n").toFile();
        assertThat(sass.setExecutable(true)).isTrue();
        WorkspaceTrust.allowAbove(project.toFile(), WorkspaceTrust.start(project.toFile(), true).above());
        assertThat(WorkspaceTrust.mayStart(project.toFile())).isTrue();
        Class<?> compiler = Class.forName("org.nmox.studio.editor.sass.SassCompiler");
        var resolve = compiler.getDeclaredMethod("resolveBinary", File.class);
        resolve.setAccessible(true);
        assertThat(resolve.invoke(null, project.toFile())).isEqualTo(sass.getAbsolutePath());
    }
}
