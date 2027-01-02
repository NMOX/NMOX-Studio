package org.nmox.studio.application;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.DisabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.api.io.TempDir;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * A release page says which file to take and what changed (3.15.0).
 *
 * <p>"Download the latest release" is the README's answer for everyone who
 * does not use Homebrew. Until 3.15.0 that page was GitHub's generated
 * notes, one line with the pull request's title, above twenty-one assets in
 * alphabetical order: five installers scattered among eleven module files
 * named {@code 1.0-SNAPSHOT.nbm}. Nothing said which one a person wanted.
 * The product's front door had no sign on it, and no check looked, because
 * every check of a release reads its files and none reads its page.
 *
 * <p>Held here: {@code scripts/release-notes.sh} prints a row for every
 * installer the release job publishes and accounts for every other file it
 * publishes; it carries the CHANGELOG's entry for the version and nothing
 * of the next one; its links work from a release page; it refuses a version
 * with nothing to say; and the Release workflow writes the page before it
 * builds anything and hands it to the release as its body.
 */
class ReleaseNotesGateTest {

    private static final Path ROOT = Path.of("..").toAbsolutePath().normalize();
    private static final Path SCRIPT = ROOT.resolve("scripts/release-notes.sh");
    private static final Path WORKFLOW = ROOT.resolve(".github/workflows/release.yml");

    private record Run(int exit, String out, String err) { }

    private static Run notes(Path tmp, String version, Path changelog) throws IOException, InterruptedException {
        Path out = Files.createTempFile(tmp, "notes", ".md");
        Path err = Files.createTempFile(tmp, "notes", ".err");
        List<String> argv = new ArrayList<>(List.of("sh", SCRIPT.toString(), version));
        if (changelog != null) {
            argv.add(changelog.toString());
        }
        Process p = new ProcessBuilder(argv).redirectOutput(out.toFile()).redirectError(err.toFile()).start();
        assertThat(p.waitFor(30, TimeUnit.SECONDS)).as("release-notes.sh finished").isTrue();
        return new Run(p.exitValue(), Files.readString(out, StandardCharsets.UTF_8),
                Files.readString(err, StandardCharsets.UTF_8));
    }

    private static final String FIXTURE = """
            # Changelog

            ## [9.8.7] - 2031-01-02

            **A headline.** The [questions page](docs/faq.md) and the
            [install steps](INSTALL.md#windows) changed; so did
            [the site](https://example.org/a.html), [this part](#fixed) and
            [a mail address](mailto:someone@example.org).

            ### Fixed

            - The one thing.

            ### Proof

            - Forty mutants, which the page links to and does not carry.

            ## [9.8.6] - 2031-01-01

            - An older entry that belongs to another page.

            ## [9.8.5] - 2030-12-31

            [9.8.7]: https://example.org/compare/v9.8.6...v9.8.7
            """;

    private static Path fixture(Path tmp) throws IOException {
        Path changelog = tmp.resolve("CHANGELOG.md");
        Files.writeString(changelog, FIXTURE, StandardCharsets.UTF_8);
        return changelog;
    }

    @Test
    @DisabledOnOs(value = OS.WINDOWS,
            disabledReason = "LAW_DOES_NOT_APPLY: the release page is made on a Linux machine")
    @DisplayName("the page carries this version's entry, and nothing of the proof or of the version before")
    void thePageCarriesItsOwnEntry(@TempDir Path tmp) throws Exception {
        Run run = notes(tmp, "9.8.7", fixture(tmp));
        assertThat(run.exit()).as(run.err()).isZero();
        assertThat(run.out()).contains("## What changed").contains("**A headline.**").contains("- The one thing.");
        assertThat(run.out()).as("the entry's own heading is not repeated under the page's title")
                .doesNotContain("## [9.8.7]");
        assertThat(run.out()).as("the proof stays in the changelog, behind a link")
                .doesNotContain("### Proof").doesNotContain("Forty mutants")
                .contains("[changelog's entry for 9.8.7](https://github.com/NMOX/NMOX-Studio/blob/v9.8.7/CHANGELOG.md)");
        assertThat(run.out()).as("the entry stops where the next one starts")
                .doesNotContain("An older entry").doesNotContain("9.8.6");
    }

    @Test
    @DisabledOnOs(value = OS.WINDOWS,
            disabledReason = "LAW_DOES_NOT_APPLY: the release page is made on a Linux machine")
    @DisplayName("an entry with no Proof section stops at the next entry, and the last one at the link definitions")
    void theEntryEndsWhereItEnds(@TempDir Path tmp) throws Exception {
        Path changelog = fixture(tmp);
        Run middle = notes(tmp, "9.8.6", changelog);
        assertThat(middle.exit()).as(middle.err()).isZero();
        assertThat(middle.out()).contains("An older entry").doesNotContain("9.8.5").doesNotContain("The one thing");
        Run last = notes(tmp, "9.8.5", changelog);
        assertThat(last.exit()).as("the last entry holds only a link definition, which is not an entry").isEqualTo(1);
    }

    @Test
    @DisabledOnOs(value = OS.WINDOWS,
            disabledReason = "LAW_DOES_NOT_APPLY: the release page is made on a Linux machine")
    @DisplayName("a link to a file in the repository works from a release page; other links are left alone")
    void linksWorkFromAReleasePage(@TempDir Path tmp) throws Exception {
        Run run = notes(tmp, "9.8.7", fixture(tmp));
        String at = "https://github.com/NMOX/NMOX-Studio/blob/v9.8.7/";
        assertThat(run.out())
                .contains("[questions page](" + at + "docs/faq.md)")
                .contains("[install steps](" + at + "INSTALL.md#windows)")
                .contains("[the site](https://example.org/a.html)")
                .contains("[this part](#fixed)")
                .contains("[a mail address](mailto:someone@example.org)");
        Matcher m = Pattern.compile("\\]\\(([^)]*)\\)").matcher(run.out());
        while (m.find()) {
            assertThat(m.group(1)).as("a relative link is dead on /releases/tag/").matches("(https://|#|mailto:).*");
        }
    }

    @Test
    @DisabledOnOs(value = OS.WINDOWS,
            disabledReason = "LAW_DOES_NOT_APPLY: the release page is made on a Linux machine")
    @DisplayName("a version with nothing to say is refused, and so is something that is not a version")
    void nothingToSayIsRefused(@TempDir Path tmp) throws Exception {
        Path changelog = fixture(tmp);
        Run absent = notes(tmp, "1.2.3", changelog);
        assertThat(absent.exit()).isEqualTo(1);
        assertThat(absent.out()).as("a refusal prints no half page").isEmpty();
        assertThat(absent.err()).contains("no entry for 1.2.3");
        Run prefix = notes(tmp, "9.8", changelog);
        assertThat(prefix.exit()).as("9.8 is not 9.8.7").isEqualTo(2);
        assertThat(notes(tmp, "9.8.7; rm -rf x", changelog).exit()).isEqualTo(2);
        Files.writeString(changelog, "## [4.5.6] - 2031-01-02\n\n   \n\n## [4.5.5] - 2031-01-01\n\n- x\n");
        assertThat(notes(tmp, "4.5.6", changelog).exit()).as("a heading with nothing under it").isEqualTo(1);
        // a heading is a line that STARTS with it: the changelog's prose quotes headings
        Files.writeString(changelog, "## [4.5.7] - 2031-01-02\n\n- the gate greps for `## [4.5.6] - `\n- y\n");
        assertThat(notes(tmp, "4.5.6", changelog).exit()).as("a heading quoted in prose starts no entry").isEqualTo(1);
    }

    @Test
    @DisabledOnOs(value = OS.WINDOWS,
            disabledReason = "LAW_DOES_NOT_APPLY: the release page is made on a Linux machine")
    @DisplayName("the real changelog's newest entry makes a page")
    void theNewestEntryMakesAPage(@TempDir Path tmp) throws Exception {
        Matcher head = Pattern.compile("(?m)^## \\[(\\d+\\.\\d+\\.\\d+)\\] - ")
                .matcher(Files.readString(ROOT.resolve("CHANGELOG.md"), StandardCharsets.UTF_8));
        assertThat(head.find()).as("CHANGELOG.md has a newest entry").isTrue();
        String version = head.group(1);
        Run run = notes(tmp, version, null);
        assertThat(run.exit()).as(run.err()).isZero();
        // the first page many a stranger sees says what the product is before it says which file (3.24.33)
        String first = run.out().substring(0, run.out().indexOf("\n## Which file\n"));
        assertThat(first).startsWith("**NMOX Studio is a desktop IDE for web developers.**")
                .contains("/blob/v" + version + "/docs/whats-new.md)");
        Matcher picture = Pattern.compile("!\\[[^\\]]+\\]\\(https://raw\\.githubusercontent\\.com/NMOX/NMOX-Studio/v"
                + Pattern.quote(version) + "/([^)]+)\\)").matcher(first);
        assertThat(picture.find()).as("one picture, as tagged").isTrue();
        assertThat(ROOT.resolve(picture.group(1))).isRegularFile();
        assertThat(run.out()).as("what stands between a reader and a start").contains("More info, then Run anyway")
                .contains("Intel Mac").contains("\n## What changed\n")
                .contains("NMOX-Studio-" + version + "-macos.dmg");
        assertThat(run.out().length()).as("GitHub refuses a release body over 125000 characters").isLessThan(100_000);
    }

    /** The asset patterns of the release job's {@code files:} list, without the {@code artifacts/} prefix. */
    private static List<String> publishedPatterns() throws IOException {
        String wf = Files.readString(WORKFLOW, StandardCharsets.UTF_8).replace("\r\n", "\n");
        int at = wf.indexOf("          files: |\n");
        assertThat(at).as("the release job's files: list").isNotNegative();
        List<String> patterns = new ArrayList<>();
        for (String line : wf.substring(at).split("\n")) {
            String t = line.strip();
            if (t.startsWith("artifacts/")) {
                patterns.add(t.substring(t.lastIndexOf('/') + 1));
            } else if (!patterns.isEmpty()) {
                break;
            }
        }
        return patterns;
    }

    @Test
    @DisplayName("every file the release publishes is on the page: an installer as a row, the rest by name")
    void everyPublishedFileIsAccountedFor() throws IOException {
        String script = Files.readString(SCRIPT, StandardCharsets.UTF_8).replace("\r\n", "\n");
        int table = script.indexOf("| Your machine | Download |");
        int rest = script.indexOf("You do not need the other files.");
        assertThat(table).as("the table").isNotNegative();
        assertThat(rest).as("the paragraph about the other files").isGreaterThan(table);
        String rows = script.substring(table, rest);
        String others = script.substring(rest);
        List<String> patterns = publishedPatterns();
        assertThat(patterns).as("patterns read from the release job (the census must not go blind)")
                .hasSizeGreaterThanOrEqualTo(11);
        List<String> installers = new ArrayList<>();
        for (String pattern : patterns) {
            // NMOX-Studio-*-macos.dmg -> -macos.dmg ; nmox-studio_*.deb -> .deb ; *.nbm -> .nbm
            String tail = pattern.substring(pattern.lastIndexOf('*') + 1);
            boolean installer = pattern.startsWith("NMOX-Studio-*-") && !pattern.endsWith("-sbom.json")
                    || pattern.endsWith(".deb");
            if (installer) {
                installers.add(tail);
                assertThat(rows).as("the release publishes %s; the table needs a row for it", pattern)
                        .containsPattern("\\| [^|\\n]+ \\| \\\\`[^`\\n]*" + Pattern.quote(tail) + "\\\\` \\|");
            } else {
                assertThat(others).as("the release publishes %s; the page must say what it is for", pattern)
                        .contains(tail.isEmpty() ? pattern : tail);
            }
        }
        assertThat(installers).as("installers the release publishes").hasSize(5);
        long tableRows = rows.lines().filter(l -> l.startsWith("| ") && l.contains("\\`")).count();
        assertThat(tableRows).as("a row for a file the release does not publish sends a reader to nothing")
                .isEqualTo(installers.size());
    }

    @Test
    @DisplayName("the workflow writes the page before it builds anything, and the release takes it as its body")
    void theWorkflowPublishesThePage() throws IOException {
        String wf = GateSources.stripHashComments(Files.readString(WORKFLOW, StandardCharsets.UTF_8));
        int version = wf.indexOf("\n  version:\n");
        int linux = wf.indexOf("\n  linux:\n");
        int release = wf.indexOf("\n  release:\n");
        assertThat(version).isNotNegative();
        assertThat(linux).isGreaterThan(version);
        assertThat(release).isGreaterThan(linux);
        String first = wf.substring(version, linux);
        assertThat(first).as("the version job, which every other job needs, writes the page")
                .contains("sh scripts/release-notes.sh \"$VERSION\" > release-notes.md")
                .contains("name: release-notes")
                .contains("path: release-notes.md");
        assertThat(first).as("the job has the script and the changelog to read")
                .contains("actions/checkout").contains("CHANGELOG.md").contains("scripts/release-notes.sh");
        // a tag with no entry stops here; only a dry run may go on without one
        int otherwise = first.indexOf("elif [ \"$GITHUB_EVENT_NAME\" = \"workflow_dispatch\" ]; then");
        int refuse = first.indexOf("else", otherwise);
        assertThat(otherwise).as("the dry-run branch").isNotNegative();
        assertThat(refuse).as("the tag branch").isGreaterThan(otherwise);
        assertThat(first.substring(refuse, first.indexOf("fi", refuse)))
                .as("a pushed tag whose version has no entry fails the job").contains("exit 1");
        assertThat(first.substring(otherwise, refuse)).as("the dry-run branch does not fail").doesNotContain("exit");
        String last = wf.substring(release);
        assertThat(last).as("the release's body is the page the version job wrote")
                .contains("body_path: artifacts/release-notes.md")
                .contains("merge-multiple: true")
                .contains("path: artifacts");
        assertThat(last).as("the page is the release's words, not one of its files")
                .doesNotContain("artifacts/release-notes.md\n            artifacts/")
                .doesNotContain("artifacts/**/release-notes.md");
        assertThat(wf).as("the checksums cover the published files only").doesNotContain("-name 'release-notes.md'");
    }
}
