package org.nmox.studio.editor.debug;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;
import java.util.stream.Stream;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.nmox.studio.core.process.ProjectPython;
import org.openide.util.BaseUtilities;

import static org.assertj.core.api.Assertions.assertThat;

/** A debugger that is not there is named with the command that installs it, and what a session leaves behind goes. */
class DebuggerMissingTest {

    private static final Path BUNDLES = Path.of("src/main/resources/org/nmox/studio/editor/debug");
    private static final String KEY = "DapDebugAction_needs=";

    @TempDir
    Path dir;

    /** A Python that says {@code words} on its error stream and ends with {@code code}; asked who manages it, it says {@code managed}. */
    private List<String> python(int code, String words, String managed) throws IOException {
        if (BaseUtilities.isWindows()) {
            Path script = Files.writeString(dir.resolve("python.cmd"), "@echo %* | findstr EXTERNALLY >nul && (echo " + managed + "& exit /b 0)\r\n"
                    // an echo with nothing to say says that echo is off
                    + (words.isEmpty() ? "" : "@echo " + words + " 1>&2\r\n") + "@exit /b " + code + "\r\n");
            return List.of(script.toString());
        }
        Path script = Files.writeString(dir.resolve("python"), "#!/bin/sh\ncase \"$2\" in *EXTERNALLY*) echo " + managed + "; exit 0;; esac\n"
                + "echo \"" + words + "\" >&2\nexit " + code + "\n");
        assertThat(script.toFile().setExecutable(true)).isTrue();
        return List.of(script.toString());
    }

    @Test
    @DisplayName("Python is asked, and a debugpy that is not there is named with this Python's own command")
    void aMissingDebugpy() throws IOException {
        File folder = dir.toFile();
        String none = "ModuleNotFoundError: No module named 'debugpy'";
        assertThat(DapDebugAction.pythonRefuses(python(0, "", "False"), folder)).isNull();
        assertThat(DapDebugAction.pythonRefuses(python(0, "debugpy warns about something", "False"), folder)).isNull();
        List<String> python = python(1, none, "False");
        assertThat(DapDebugAction.pythonRefuses(python, folder)).contains("debugpy", ProjectPython.installs("debugpy", python.get(0), false, BaseUtilities.isWindows()));
        assertThat(DapDebugAction.pythonRefuses(python(1, none, "True"), folder)).contains(" --break-system-packages debugpy");
    }

    @Test
    @DisplayName("any other no of Python's is said in its own words, and never as a debugpy that is missing")
    void anotherRefusal() throws IOException {
        assertThat(DapDebugAction.pythonRefuses(python(49, "Python was not found", "False"), dir.toFile()))
                .contains("Python was not found").doesNotContain("pip install");
        assertThat(DapDebugAction.pythonRefuses(python(1, "debugpy/__init__.py: No module named 'a_module_it_needs'", "False"), dir.toFile()))
                .contains("a_module_it_needs").doesNotContain("pip install");
        assertThat(DapDebugAction.pythonRefuses(python(3, "", "False"), dir.toFile())).contains("(3)");
    }

    @Test
    @DisplayName("the command can be pasted: a path with a space is quoted, for PowerShell as it needs it")
    void theCommandCanBePasted() {
        assertThat(ProjectPython.installs("debugpy", "/opt/homebrew/bin/python3", true, false))
                .isEqualTo("/opt/homebrew/bin/python3 -m pip install --user --break-system-packages debugpy");
        assertThat(ProjectPython.installs("debugpy", "C:\\Users\\Jo Doe\\python.exe", false, true))
                .isEqualTo("& \"C:\\Users\\Jo Doe\\python.exe\" -m pip install debugpy");
        assertThat(ProjectPython.installs("debugpy", "/Users/jo/my tools/python3", false, false))
                .isEqualTo("\"/Users/jo/my tools/python3\" -m pip install debugpy");
    }

    @Test
    @DisplayName("the sentence names the debugger and the command, in every language of this package")
    void everyLanguageNamesBoth() throws IOException {
        assertThat(DapDebugAction.needs("debugpy", "python3 -m pip install debugpy"))
                .contains("debugpy", "python3 -m pip install debugpy").doesNotContain("{");
        List<Path> bundles;
        try (Stream<Path> files = Files.list(BUNDLES)) {
            bundles = files.filter(p -> p.getFileName().toString().matches("Bundle(_[a-z]{2})?\\.properties")).toList();
        }
        assertThat(bundles).hasSize(15);
        for (Path bundle : bundles) {
            assertThat(Files.readAllLines(bundle, StandardCharsets.UTF_8).stream().filter(line -> line.startsWith(KEY)).toList())
                    .as(bundle.getFileName().toString()).singleElement().asString().contains("{0}", "{1}").doesNotContain("'");
        }
    }

    @Test
    @DisplayName("a browser's profile goes as soon as the last of its files is let go, and what stays is said to stay")
    void aHeldProfileGoesLater() throws Exception {
        Path profile = Files.createDirectories(dir.resolve("profile"));
        Path inside = Files.createDirectories(profile.resolve("Default"));
        Files.writeString(inside.resolve("Cookies"), "x");
        AtomicReference<Boolean> gone = new AtomicReference<>();
        try (Held held = hold(inside)) {
            assertThat(BrowserDebugAction.deletedOnceLetGo(profile, 0)).as("held").isFalse();
            Thread waits = new Thread(() -> gone.set(BrowserDebugAction.deletedOnceLetGo(profile, 60_000)), "deletes a profile");
            waits.start();
            held.close();
            waits.join(60_000);
        }
        assertThat(gone.get()).isTrue();
        assertThat(profile).doesNotExist();
    }

    @Test
    @DisplayName("a folder that cannot even be listed for a moment is tried again")
    @org.junit.jupiter.api.condition.DisabledOnOs(value = org.junit.jupiter.api.condition.OS.WINDOWS,
            disabledReason = "LAW_DOES_NOT_APPLY: Windows has no permission bit that forbids listing a folder")
    void aFolderThatCannotBeListed() throws Exception {
        Path profile = Files.createDirectories(dir.resolve("profile"));
        File inside = Files.createDirectories(profile.resolve("Default")).toFile();
        Files.writeString(inside.toPath().resolve("Cookies"), "x");
        assertThat(inside.setReadable(false)).isTrue();
        try {
            assertThat(BrowserDebugAction.deletedOnceLetGo(profile, 0)).as("closed").isFalse();
        } finally {
            assertThat(inside.setReadable(true)).isTrue();
        }
        assertThat(BrowserDebugAction.deletedOnceLetGo(profile, 60_000)).isTrue();
    }

    private interface Held extends AutoCloseable {
        @Override
        void close() throws IOException;
    }

    /** Keeps the one file of {@code folder} from being deleted: open on Windows, in a closed folder elsewhere. */
    private static Held hold(Path folder) throws IOException {
        if (BaseUtilities.isWindows()) {
            InputStream open = new FileInputStream(folder.resolve("Cookies").toFile());
            return open::close;
        }
        assertThat(folder.toFile().setWritable(false)).isTrue();
        return () -> folder.toFile().setWritable(true);
    }
}
