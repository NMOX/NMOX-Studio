package org.nmox.studio.application;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.json.JSONObject;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Nobody on Windows or Linux is told to run Homebrew (3.24.29).
 *
 * <p>Environment Doctor, the named next step of three failures, answered a
 * missing Node with "brew install node" on every system, and ten other places
 * did the same. {@code InstallHints} is the one table now and its test reads
 * every cell; this one holds that no sentence beside it names the command.
 */
class HomebrewOnAMacOnlyGateTest {

    private static final Pattern COMMAND = Pattern.compile("\\bbrew (install|tap|upgrade)\\b");
    private static final Pattern COMMENT = Pattern.compile("^\\s*(//|/?\\*).*");

    @Test
    @DisplayName("no class and no bundle says 'brew install': the table does, by system")
    void noSentenceOfOurs() throws IOException {
        List<String> said = new ArrayList<>();
        try (Stream<Path> modules = Files.list(Path.of(".."))) {
            for (Path module : modules.filter(at -> Files.isDirectory(at.resolve("src/main"))).toList()) {
                try (Stream<Path> files = Files.walk(module.resolve("src/main"))) {
                    for (Path file : files.filter(at -> at.toString().matches(".*\\.(java|properties)")).toList()) {
                        for (String line : Files.readAllLines(file)) {
                            if (COMMAND.matcher(line).find() && !COMMENT.matcher(line).matches()) {
                                said.add(file + ": " + line.strip());
                            }
                        }
                    }
                }
            }
        }
        assertThat(said).isEmpty();
    }

    @Test
    @DisplayName("a learning space's line for Windows or Linux names no Homebrew")
    void learningSpaces() throws IOException {
        JSONObject catalog = new JSONObject(Files.readString(Path.of("../rack/src/main/resources/org/nmox/studio/rack/projectstudio/learn-catalog.json")));
        List<String> lines = new ArrayList<>();
        for (Object space : catalog.getJSONArray("spaces")) {
            JSONObject install = ((JSONObject) space).getJSONObject("install");
            for (String system : List.of("linux", "windows")) {
                lines.add(((JSONObject) space).getString("slug") + " on " + system + ": " + install.optString(system));
            }
        }
        assertThat(lines).hasSizeGreaterThan(100).noneMatch(line -> line.contains("brew "));
    }

    @Test
    @DisplayName("the pattern sees the command and leaves the word alone")
    void thePattern() {
        assertThat(COMMAND.matcher("say(\"install it (brew install gh)\")").find()).isTrue();
        assertThat(COMMAND.matcher("Hebrew installs from the right").find()).isFalse();
    }
}
