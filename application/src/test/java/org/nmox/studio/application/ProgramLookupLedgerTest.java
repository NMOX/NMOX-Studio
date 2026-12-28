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
import java.util.stream.Stream;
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

    /**
     * The other way to pick the Unix script: to name a project's folder of
     * tools and ask {@code isFile()}, as Run Focused Test did for Angular's
     * {@code ng}. {@code canExecute} is never called there, so the lines
     * that name such a folder are counted.
     */
    private static final Map<String, Integer> NAMES_A_TOOL_FOLDER = new TreeMap<>(Map.ofEntries(
            // through ToolLocator.foundIn on Windows
            Map.entry("PrettierFormatter.java", 1), Map.entry("SassCompiler.java", 1),
            Map.entry("LanguageServers.java", 3), Map.entry("RunFocusedTestAction.java", 2),
            // whether a server is there, by any of its three names; starts nothing
            Map.entry("CataloguedServers.java", 1),
            // a sentence in Options
            Map.entry("FormatOnSaveOptionsController.java", 1),
            // Composer's global folders, two places the one lookup looks in
            Map.entry("ToolLocator.java", 2),
            // PHP's tools by a path from the project: BatchCommand.ofFolder, through foundIn, when it starts
            Map.entry("PreflightPlan.java", 3), Map.entry("TestDevice.java", 2), Map.entry("WebProjectCommands.java", 2),
            Map.entry("FormatDevice.java", 2), Map.entry("TypecheckDevice.java", 1)));

    @Test
    @DisplayName("who names a project's folder of tools is listed, with how the program in it is chosen")
    void everyToolFolderIsListed() throws IOException {
        Map<String, Integer> found = new TreeMap<>();
        Pattern folder = Pattern.compile("\"[^\"]*(node_modules/|\")?\\.bin[/\"]|\"[^\"]*vendor/bin[/\"]");
        try (Stream<Path> files = Files.walk(Path.of(".."), 14)) {
            for (Path p : (Iterable<Path>) files.filter(f -> f.toString().replace('\\', '/').matches("\\.\\./[a-z0-9]+/src/main/java/.*\\.java"))::iterator) {
                int lines = (int) Files.readString(p).lines().filter(l -> folder.matcher(l).find()).count();
                if (lines > 0) {
                    found.merge(p.getFileName().toString(), lines, Integer::sum);
                }
            }
        }
        assertThat(found).as("on Windows such a folder holds each tool twice: choose with ToolLocator.foundIn")
                .isEqualTo(NAMES_A_TOOL_FOLDER);
    }

    @Test
    @DisplayName("the PATH of a program is set in one place, which replaces the one Windows calls Path")
    void thePathIsSetInOnePlace() throws IOException {
        Pattern set = Pattern.compile("(?i)\\.put(?:IfAbsent)?\\(\\s*\"path\"\\s*,\\s*ToolLocator|environment\\(\\)\\s*\\.\\s*put(?:All|IfAbsent)?\\(\\s*(?:\"path\"|env\\b)");
        assertThat(set.matcher("pb.environment().put(\"PATH\", x)").find()).isTrue();
        assertThat(set.matcher("pb.environment().putAll(env)").find()).isTrue();
        List<String> found = new ArrayList<>();
        try (Stream<Path> files = Files.walk(Path.of(".."), 14)) {
            for (Path p : (Iterable<Path>) files.filter(f -> f.toString().replace('\\', '/').matches("\\.\\./[a-z0-9]+/src/main/java/.*\\.java"))::iterator) {
                Matcher m = set.matcher(Files.readString(p));
                if (m.find()) {
                    found.add(p.getFileName() + ": " + m.group());
                }
            }
        }
        assertThat(found).as("use ProcessSupport.setVariable: put() leaves Windows' own Path beside the new one").isEmpty();
    }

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
