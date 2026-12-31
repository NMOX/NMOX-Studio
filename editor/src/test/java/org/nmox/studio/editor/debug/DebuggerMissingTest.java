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
import org.openide.util.BaseUtilities;

import static org.assertj.core.api.Assertions.assertThat;

/** A debugger that is not there is named with the command that installs it, and what a session leaves behind goes. */
class DebuggerMissingTest {

    private static final Path BUNDLES = Path.of("src/main/resources/org/nmox/studio/editor/debug");
    private static final String KEY = "DapDebugAction_needs=";

    @TempDir
    Path dir;

    /** A Python that says {@code words} on its error stream and ends with {@code code}. */
    private List<String> python(int code, String words) throws IOException {
        if (BaseUtilities.isWindows()) {
            Path script = Files.writeString(dir.resolve("python.cmd"), "@echo " + words + " 1>&2\r\n@exit /b " + code + "\r\n");
            return List.of(script.toString());
        }
        Path script = Files.writeString(dir.resolve("python"), "#!/bin/sh\necho \"" + words + "\" >&2\nexit " + code + "\n");
        assertThat(script.toFile().setExecutable(true)).isTrue();
        return List.of(script.toString());
    }

    @Test
    @DisplayName("Python is asked, and only its own word that debugpy is not there counts as a no")
    void onlyPythonsOwnWord() throws IOException {
        File folder = dir.toFile();
        assertThat(DapDebugAction.lacksDebugpy(python(1, "ModuleNotFoundError: No module named debugpy"), folder)).isTrue();
        assertThat(DapDebugAction.lacksDebugpy(python(0, ""), folder)).isFalse();
        assertThat(DapDebugAction.lacksDebugpy(python(0, "debugpy warns about something"), folder)).isFalse();
        assertThat(DapDebugAction.lacksDebugpy(python(1, "something else is wrong"), folder)).isFalse();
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
