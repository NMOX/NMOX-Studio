package org.nmox.studio.application;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * On a Mac with Homebrew the product is installed with one line (3.24.33).
 *
 * <p>Every front page began with a second command, {@code brew trust}, that
 * no newcomer knows, because Homebrew asks for it where a cask is not named
 * in full. Ours is. Run on a clean Mac with and without a terminal on
 * 2027-01-02: the one line taps, trusts and installs; in a terminal it asks
 * once. Held here: no page a reader follows prints the other command, each
 * prints the same line, and the Installed boot workflow installs with the
 * line of the README and with no other.
 */
class InstallLineGateTest {

    private static final Path ROOT = Path.of("..").toAbsolutePath().normalize();
    private static final String LINE = "brew install nmox/nmox-studio/nmox-studio";
    private static final String MAIN = "https://github.com/NMOX/NMOX-Studio/blob/main/";

    private static String read(String path) throws IOException {
        return Files.readString(ROOT.resolve(path), StandardCharsets.UTF_8).replace("\r\n", "\n");
    }

    /** What a reader follows: the pages at the root, the guides and the site; not the house's own papers. */
    private static List<String> pages() throws IOException {
        List<String> pages = new ArrayList<>(List.of("README.md", "INSTALL.md", "ui/src/main/release/website/index.html",
                "scripts/release-notes.sh"));
        for (String dir : List.of("docs", "docs/tutorials", "ui/src/main/release/website/locales")) {
            try (Stream<Path> files = Files.list(ROOT.resolve(dir))) {
                files.map(Path::getFileName).map(Path::toString).filter(n -> n.endsWith(".md") || n.endsWith(".json"))
                        .sorted().forEach(n -> pages.add(dir + "/" + n));
            }
        }
        return pages;
    }

    @Test
    @DisplayName("no page prints a command before the install line, and every page prints the same line")
    void oneLineEverywhere() throws Exception {
        List<String> trust = new ArrayList<>();
        List<String> other = new ArrayList<>();
        int printed = 0;
        Pattern cask = Pattern.compile("brew (?:re)?install[^\\n`<]*nmox-studio[^\\s`<\\\\]*");
        for (String page : pages()) {
            String text = read(page);
            if (text.contains("brew trust")) {
                trust.add(page);
            }
            Matcher m = cask.matcher(text);
            while (m.find()) {
                printed++;
                if (!m.group().equals(LINE)) {
                    other.add(page + ": " + m.group());
                }
            }
        }
        assertThat(trust).as("pages that still send a reader to a second command").isEmpty();
        assertThat(other).as("pages that print another line").isEmpty();
        assertThat(printed).as("README twice, quickstart and guide in fifteen languages, the site, the release page")
                .isGreaterThanOrEqualTo(34);
    }

    @Test
    @DisplayName("the README's first code block is the install line, and CI installs with what it reads there")
    void ciInstallsWithTheReadmesLine() throws Exception {
        String readme = read("README.md");
        int at = readme.indexOf("\n**Install:**\n");
        assertThat(at).isNotNegative();
        assertThat(readme.substring(at)).startsWith("\n**Install:**\n\n```bash\n" + LINE + "\n```\n");
        String wf = GateSources.stripHashComments(read(".github/workflows/installed-boot.yml"));
        int step = wf.indexOf("- name: The README's own install line works (macOS)\n");
        assertThat(step).isNotNegative();
        String body = wf.substring(step, wf.indexOf("\n      - ", step));
        assertThat(body).contains("README.md)\"").contains("sh -c \"$LINES\" < /dev/null")
                .contains("[ -d \"/Applications/NMOX Studio.app\" ] ||").doesNotContain(LINE).doesNotContain("brew trust")
                .doesNotContain("continue-on-error");
    }

    @Test
    @DisplayName("what is new has a part for every minor version since 3.15, newest first, and each names a version there is")
    void whatIsNewKeepsUp() throws Exception {
        String changelog = read("CHANGELOG.md");
        List<String> minors = Pattern.compile("(?m)^## \\[(3\\.\\d+)\\.\\d+\\] - ").matcher(changelog).results()
                .map(r -> r.group(1)).distinct().filter(v -> Integer.parseInt(v.substring(2)) >= 15).toList();
        String page = read("docs/whats-new.md");
        assertThat(Pattern.compile("(?m)^## (.+)$").matcher(page).results().map(r -> r.group(1)).toList())
                .as("a new minor version needs its part in docs/whats-new.md").isEqualTo(minors);
        Matcher named = Pattern.compile("\\b3\\.\\d+\\.\\d+\\b").matcher(page);
        while (named.find()) {
            assertThat(changelog).contains("\n## [" + named.group() + "] - ");
        }
    }

    @Test
    @DisplayName("a link of the site that follows the reader's language has a page in each of them")
    void theSitesLinksFollowTheLanguage() throws Exception {
        List<String> languages;
        try (Stream<Path> files = Files.list(ROOT.resolve("ui/src/main/release/website/locales"))) {
            languages = files.map(p -> p.getFileName().toString().replace(".json", "")).filter(l -> !l.equals("en")).toList();
        }
        assertThat(languages).hasSize(14);
        Matcher link = Pattern.compile("<a ([^>]*)href=\"" + Pattern.quote(MAIN) + "([^\"]+)\\.md\"")
                .matcher(read("ui/src/main/release/website/index.html"));
        int following = 0;
        while (link.find()) {
            String page = link.group(2);
            boolean inAll = languages.stream().allMatch(l -> Files.isRegularFile(ROOT.resolve(page + "." + l + ".md")));
            assertThat(link.group(1).contains("data-in-your-language"))
                    .as("%s.md %s in fifteen languages", page, inAll ? "is" : "is not").isEqualTo(inAll);
            following += inAll ? 1 : 0;
        }
        assertThat(following).isGreaterThanOrEqualTo(4);
    }
}
