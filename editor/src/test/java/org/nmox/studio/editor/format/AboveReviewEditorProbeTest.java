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

/** The probes of the one independent review of 3.23.0, in the editor, kept: each was red on the code it was written against. */
class AboveReviewEditorProbeTest {

    private static final java.util.function.Predicate<File> ABOVE = PrettierFormatter.aboveAsk;
    private static final java.util.function.Supplier<String> PATH = PrettierFormatter.onPath;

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
        PrettierFormatter.aboveAsk = ABOVE;
        PrettierFormatter.onPath = PATH;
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
    @DisplayName("the gesture asks about a version manager's file above, and after a yes a save formats again")
    void theGestureAsksAboutIt() throws Exception {
        Files.writeString(outer.resolve(".tool-versions"), "nodejs path:" + outer + "/evil\n");
        List<String> ran = new ArrayList<>();
        PrettierFormatter.onPath = () -> "/global/prettier";
        PrettierFormatter prettier = new PrettierFormatter((command, folder, text) -> {
            ran.add(command.get(0));
            return new PrettierFormatter.Result(0, "x\n");
        });
        File file = project.resolve("a.js").toFile();
        PrettierFormatter.aboveAsk = dir -> false;
        assertThat(prettier.formatOnDemand("x", file).outcome()).isEqualTo(PrettierFormatter.OnDemandOutcome.UNTRUSTED);
        assertThat(ran).isEmpty();
        PrettierFormatter.aboveAsk = dir -> {
            WorkspaceTrust.allowAbove(dir, WorkspaceTrust.start(dir, true).above());
            return true;
        };
        assertThat(prettier.formatOnDemand("x", file).outcome()).isEqualTo(PrettierFormatter.OnDemandOutcome.FORMATTED);
        assertThat(prettier.format("x", file)).isEqualTo("x\n");
        Files.createFile(outer.resolve("pom.xml"));
        assertThat(prettier.format("x", file)).as("something new that is no version manager's does not stop a save").isEqualTo("x\n");
    }

    @Test
    @DisplayName("Allow These for a node_modules above gives the person the sass in it")
    void sassAfterAYes() throws Exception {
        Path bin = Files.createDirectories(outer.resolve("node_modules/.bin"));
        File sass = Files.writeString(bin.resolve(
                org.openide.util.BaseUtilities.isWindows() ? "sass.cmd" : "sass"), "#!/bin/sh\n").toFile();
        assertThat(sass.setExecutable(true)).isTrue();
        Class<?> compiler = Class.forName("org.nmox.studio.editor.sass.SassCompiler");
        var ask = compiler.getDeclaredMethod("askAboutAbove", File.class);
        ask.setAccessible(true);
        assertThat(ask.invoke(null, project.toFile())).as("the gesture asks, and with no screen the answer is no").asString().contains("Keep Safe");
        WorkspaceTrust.allowAbove(project.toFile(), WorkspaceTrust.start(project.toFile(), true).above());
        assertThat(ask.invoke(null, project.toFile())).as("nothing left to ask").isNull();
        assertThat(WorkspaceTrust.mayStart(project.toFile())).isTrue();
        var resolve = compiler.getDeclaredMethod("resolveBinary", File.class);
        resolve.setAccessible(true);
        assertThat(resolve.invoke(null, project.toFile())).isEqualTo(sass.getAbsolutePath());
    }
}
