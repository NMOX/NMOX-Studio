package org.nmox.studio.application;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.TreeMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Somebody whose app does not start has no menu to ask. They are told in two
 * places where the log lies, and both say the same (3.24.35): until then only
 * the form for a bug did, which is the last page they come to.
 */
class LogPlaceGateTest {

    private static final Path ROOT = Path.of("..");
    private static final Pattern PLACE = Pattern.compile("(macOS|Linux|Windows):\\s+`?((?:~|%)[^`\\n]*?messages\\.log)\\b");

    private static Map<String, String> places(String page) throws IOException {
        Map<String, String> found = new TreeMap<>();
        Matcher m = PLACE.matcher(Files.readString(ROOT.resolve(page)));
        while (m.find()) {
            assertThat(found.put(m.group(1), m.group(2))).as(page + " names one place for " + m.group(1)).isNull();
        }
        return found;
    }

    @Test
    @DisplayName("INSTALL.md and the bug form name the same log on each of the three systems")
    void oneLog() throws IOException {
        Map<String, String> form = places(".github/ISSUE_TEMPLATE/bug_report.md");
        assertThat(form).containsOnlyKeys("macOS", "Linux", "Windows");
        assertThat(places("INSTALL.md")).isEqualTo(form);
    }

    @Test
    @DisplayName("what INSTALL.md says the launcher answers is what the launcher answers")
    void theLaunchersWords() throws IOException {
        String install = Files.readString(ROOT.resolve("INSTALL.md")).replaceAll("\\s+", " ");
        String launcher = Files.readString(Path.of("src/main/resources/nmoxstudio.conf"));
        for (String words : new String[]{"NMOX Studio requires Java 21 or newer, and none was found",
            "NMOX Studio's own Java runtime could not run on this machine"}) {
            assertThat(launcher).contains(words);
            assertThat(install).contains("*" + words + "*");
        }
    }

    @Test
    @DisplayName("the questions page and the guide lead to the part about an app that does not start")
    void oneWayThere() throws IOException {
        assertThat(Files.readString(ROOT.resolve("INSTALL.md"))).containsPattern("\\R## If it does not start\\R");
        for (String page : new String[]{"docs/faq.md", "docs/user-guide.md"}) {
            assertThat(Files.readString(ROOT.resolve(page))).as(page).contains("../INSTALL.md#if-it-does-not-start");
        }
    }
}
