package org.nmox.studio.application;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * "Can this file be started?" is asked in one place,
 * {@code ToolLocator.isProgram}. {@code File.canExecute()} is true for every
 * file on Windows, so every lookup that asked it itself took the Unix
 * script npm writes beside its shim, and npm, npx, Prettier, Sass and the
 * Angular CLI could not be started there at all (measured 2026-12-25:
 * "CreateProcess error=193"). A new use is a decision, written down here.
 */
class ProgramLookupLedgerTest {

    /** Who may ask the file system itself, how often, and why the answer is right on Windows. */
    private static final Map<String, Integer> ASKS = Map.of(
            // the one place: off Windows only
            "org.nmox.studio.core.process.ToolLocator", 1,
            // the file is named tsc.exe on Windows by the caller
            "org.nmox.studio.editor.lsp.TsNative", 2,
            // chrome.exe and msedge.exe, named in full
            "org.nmox.studio.editor.debug.BrowserLocator", 1,
            // what ToolLocator.resolve answered, asked once more
            "org.nmox.studio.ui.actions.ImageKitAction", 1,
            // Apple's developer folder: macOS only
            "org.nmox.studio.rack.service.GitProgram", 1);

    @Test
    @DisplayName("whether a file can be started is asked of ToolLocator.isProgram, or the asker is listed with its reason")
    void everyAskerIsListed() throws IOException {
        List<String> modules = new ArrayList<>();
        Matcher m = Pattern.compile("<module>\\s*([^<\\s]+)\\s*</module>").matcher(Files.readString(Path.of("..", "pom.xml")));
        while (m.find()) {
            modules.add(m.group(1));
        }
        assertThat(modules).contains("core", "editor", "rack", "tools", "ui", "web3");
        Map<String, Integer> found = ClassCensus.ofModules(Path.of(".."), modules).count(site ->
                site.ref().owner().equals("java/io/File") && site.ref().name().equals("canExecute")
                || site.ref().owner().equals("java/nio/file/Files") && site.ref().name().equals("isExecutable"));
        assertThat(found)
                .as("use ToolLocator.foundIn or ToolLocator.isProgram: canExecute() says yes to every file on Windows")
                .isEqualTo(new TreeMap<>(ASKS));
    }
}
