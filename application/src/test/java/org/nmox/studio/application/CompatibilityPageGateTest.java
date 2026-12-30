package org.nmox.studio.application;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * {@code docs/engineering/compatibility.md} names what outlives one
 * version on somebody's machine. The lists it says are held are read from the
 * source, both ways: what the code keeps is on the page, and what the page
 * promises is still in the code.
 */
class CompatibilityPageGateTest {

    private static final Path ROOT = Path.of("..");

    private static String page() throws IOException {
        return Files.readString(ROOT.resolve("docs/engineering/compatibility.md")).replace("\r\n", "\n");
    }

    /** The first group of every match in the main sources, comments left out. */
    private static Set<String> inSource(String regex) throws IOException {
        Set<String> out = new TreeSet<>();
        Pattern p = Pattern.compile(regex);
        for (String module : modules()) {
            Path sources = ROOT.resolve(module).resolve("src/main/java");
            if (!Files.isDirectory(sources)) {
                continue; // branding has none
            }
            try (Stream<Path> all = Files.walk(sources)) {
                for (Path file : all.filter(f -> f.toString().endsWith(".java")).toList()) {
                    String code = Files.readString(file).replaceAll("(?s)/\\*.*?\\*/", "")
                            .replaceAll("(?m)^\\s*//.*$", "");
                    Matcher m = p.matcher(code);
                    while (m.find()) {
                        out.add(m.group(1));
                    }
                }
            }
        }
        return out;
    }

    private static Set<String> on(String page, String regex) {
        Set<String> out = new TreeSet<>();
        Matcher m = Pattern.compile(regex).matcher(page);
        while (m.find()) {
            out.add(m.group(1));
        }
        return out;
    }

    private static String section(String heading) throws IOException {
        String page = page();
        int at = page.indexOf("\n## " + heading + "\n");
        assertThat(at).as("the page has a section called %s", heading).isNotNegative();
        int end = page.indexOf("\n## ", at + 4);
        return page.substring(at, end < 0 ? page.length() : end);
    }

    /** The modules an installed copy updates by name: all the build has but the assembly and the sample. */
    private static Set<String> modules() throws IOException {
        Set<String> out = on(Files.readString(ROOT.resolve("pom.xml")), "<module>([^<]+)</module>");
        out.remove("application");
        out.remove("NMOX-Studio-sample");
        return out;
    }

    @ParameterizedTest
    @EnumSource(ProjectFile.class)
    @DisplayName("each project file is there with the version it is written with")
    void projectFiles(ProjectFile f) throws IOException {
        assertThat(section("Files in the project"))
                .containsPattern(Pattern.quote("| `" + f.fileName + "` |") + "[^|]+\\| " + f.writes + "(?:,[^|]*)? \\|");
    }

    @Test
    @DisplayName("the drop-in folders are the ones the code reads, and each has a frozen example")
    void dropIns() throws IOException {
        Set<String> read = inSource("\"\\.nmox/([a-z-]+\\.d)\"");
        assertThat(read).hasSizeGreaterThanOrEqualTo(7);
        assertThat(on(section("Files in the home folder"), "\\| `~/\\.nmox/([^`]+)` \\|")).isEqualTo(read);
        // a preset is a rack patch, so its example is the frozen .nmoxrack.json
        Set<String> examples = new TreeSet<>(Set.of("presets.d"));
        try (Stream<Path> releases = Files.list(Path.of("src/test/resources/compat"))) {
            for (Path release : releases.filter(r -> Files.isDirectory(r.resolve("drop-ins"))).toList()) {
                try (Stream<Path> all = Files.list(release.resolve("drop-ins"))) {
                    all.forEach(d -> examples.add(d.getFileName().toString()));
                }
            }
        }
        assertThat(examples).isEqualTo(read);
    }

    @Test
    @DisplayName("the marker files and the folders they are kept in are on the page")
    void markers() throws IOException {
        Set<String> markers = inSource("\"(\\.nmox-[a-z]+(?:\\.json)?)\"");
        assertThat(markers).hasSizeGreaterThanOrEqualTo(3);
        assertThat(on(section("Markers and logs"), "\\| `(\\.nmox-[^`]+)` \\|")).isEqualTo(markers);
        Set<String> homes = inSource("\"\\.nmox/([a-z]+)\"");
        assertThat(homes).isNotEmpty();
        assertThat(on(section("Markers and logs"), "`~/\\.nmox/([a-z]+)`")).containsAll(homes);
    }

    @Test
    @DisplayName("the keychain names are the ones the code uses")
    void keychain() throws IOException {
        Set<String> used = inSource("\"(nmox\\.(?:api|db|web3|cloud|irc|project\\.db|project\\.web3)\\.|nmox\\.[a-z0-9.]*(?:apikey|token))\"");
        assertThat(used).hasSizeGreaterThanOrEqualTo(13);
        Set<String> named = on(section("Names in the keychain"), "`(nmox\\.[^`]+)`");
        named.remove("nmox.api.var."); // the second half of nmox.api.
        assertThat(named).isEqualTo(used);
        assertThat(inSource("String VARIABLE = \"(var\\.)\"")).isNotEmpty();
    }

    @Test
    @DisplayName("the module names are the ones the build publishes")
    void moduleNames() throws IOException {
        assertThat(on(section("Module names"), "`([^`]+)`")).isEqualTo(modules()).hasSize(11);
    }

    @Test
    @DisplayName("the flags are the ones the IDE takes")
    void flags() throws IOException {
        assertThat(on(section("Command line"), "\\| `--([a-z-]+)"))
                .isEqualTo(inSource("NO_SHORT_NAME, \"([a-z-]+)\"")).isNotEmpty();
    }

    @Test
    @DisplayName("the Agent Port's tools are the ones it offers")
    void tools() throws IOException {
        assertThat(on(section("Agent Port tools"), "`([a-z_]+)`"))
                .isEqualTo(inSource("new Tool\\(\"([a-z_]+)\"")).isNotEmpty();
    }
}
