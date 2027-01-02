package org.nmox.studio.application;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * What a stranger reads before a first change is true when it is followed
 * word for word (3.24.34). The page on racks gave a command that failed in
 * {@code core} before it came to the rack; the codebase guide named a class
 * that had been renamed a hundred releases ago; and the first page to read
 * was the maintainers' plan.
 */
class ContributorPathGateTest {

    private static final Path ROOT = Path.of("..");
    /** The pages somebody meets on the way to a first change. */
    private static final List<String> PAGES = List.of("README.md", "CONTRIBUTING.md", ".github/pull_request_template.md",
            ".github/ISSUE_TEMPLATE/wrong_translation.md", "docs/README.md", "docs/user-guide.md", "docs/i18n/README.md",
            "docs/i18n/conventions.md", "docs/rack-files.md", "docs/racks.md", "docs/device-files.md", "docs/devices.md",
            "docs/device-spi.md", "docs/project-templates.md", "docs/engineering/codebase-guide.md",
            "docs/engineering/starter-issues.md", "examples/community/README.md");
    private static final Pattern TESTS = Pattern.compile("-Dtest='?([A-Za-z,]+)'?");
    private static final Pattern CODE_NAME = Pattern.compile("`([A-Z][A-Za-z0-9]+)(?:\\.[a-z][A-Za-z0-9]*(?:\\([^`]*\\))?)?`");
    private static final Pattern MODULES = Pattern.compile("-pl ([a-z0-9,]+) ");

    @Test
    @DisplayName("a test command on a contributor's page names tests that exist, and says what Maven needs to get to them")
    void commandsWork() throws IOException {
        String packaged = Files.readString(Path.of("pom.xml")); // the gates that read the assembled app are listed there
        List<String> wrong = new ArrayList<>();
        int commands = 0;
        for (String page : PAGES) {
            for (String command : commands(Files.readString(ROOT.resolve(page)))) {
                Matcher m = TESTS.matcher(command);
                if (!m.find()) {
                    continue;
                }
                commands++;
                Matcher named = MODULES.matcher(command);
                List<Path> in = named.find() ? Stream.of(named.group(1).split(",")).map(ROOT::resolve).toList() : modules();
                in.stream().filter(module -> !Files.isDirectory(module.resolve("src"))).forEach(module -> wrong.add(page + ": there is no module " + module));
                Set<String> classes = classNames(in);
                for (String test : m.group(1).split(",")) {
                    if (!classes.contains(test)) {
                        wrong.add(page + ": there is no " + test + " where the command looks: " + command);
                    }
                    if (packaged.contains("/" + test + ".java</include>") && !command.contains(" verify")) {
                        wrong.add(page + ": " + test + " reads the assembled app and runs in verify only: " + command);
                    }
                }
                if (!command.contains("-Dsurefire.failIfNoSpecifiedTests=false") && !command.startsWith("mvn test")) {
                    wrong.add(page + ": without -Dsurefire.failIfNoSpecifiedTests=false it fails in the first module that has no such test: " + command);
                }
                if (command.contains("-pl ") && !command.contains("-am ") && !(page.equals("CONTRIBUTING.md") && command.startsWith("mvn -o "))) {
                    // the inner loop begins with an install, and has -o
                    wrong.add(page + ": without -am a fresh clone has nothing to build it on: " + command);
                }
            }
        }
        assertThat(commands).as("the pages were read").isGreaterThanOrEqualTo(9);
        assertThat(wrong).isEmpty();
    }

    @Test
    @DisplayName("every class the codebase guide names is in the code")
    void theGuidesClassesExist() throws IOException {
        Set<String> classes = classNames(modules());
        Set<String> gone = new TreeSet<>();
        Matcher m = CODE_NAME.matcher(Files.readString(ROOT.resolve("docs/engineering/codebase-guide.md")));
        int seen = 0;
        while (m.find()) {
            String name = m.group(1);
            if (name.chars().anyMatch(Character::isLowerCase)) {
                seen++;
                if (!classes.contains(name) && !NOT_OURS.contains(name)) {
                    gone.add(name);
                }
            }
        }
        assertThat(seen).as("the guide was read").isGreaterThan(30);
        assertThat(gone).as("a class the guide names that no file has; correct the guide, or add a name of Java's or the platform's to NOT_OURS")
                .isEmpty();
    }

    @Test
    @DisplayName("no page for a contributor sends them to the maintainers' working notes")
    void noMaintainersNotes() throws IOException {
        List<String> sends = new ArrayList<>();
        for (String page : PAGES) {
            String text = Files.readString(ROOT.resolve(page));
            for (String notes : List.of("CLAUDE.md", "engineering/plan.md", "](plan.md", "](journal.md", "engineering/journal.md")) {
                if (text.contains(notes)) {
                    sends.add(page + " names " + notes);
                }
            }
        }
        assertThat(sends).isEmpty();
    }

    /** Each {@code mvn} command, from a fenced block or from between two backticks, on one line. */
    static List<String> commands(String read) {
        String page = read.replace("\r", ""); // a clone on Windows has its line ends
        List<String> found = new ArrayList<>();
        Matcher fenced = Pattern.compile("(?ms)^\\s*```[a-z]*\\n(.*?)^\\s*```").matcher(page);
        while (fenced.find()) {
            for (String line : fenced.group(1).replaceAll("\\\\\\n\\s*", "").split("\\n")) {
                if (line.strip().startsWith("mvn ")) {
                    found.add(line.strip());
                }
            }
        }
        Matcher inline = Pattern.compile("`(mvn [^`]+)`").matcher(page);
        while (inline.find()) {
            found.add(inline.group(1).replaceAll("\\s+", " "));
        }
        return found;
    }

    private static List<Path> modules() throws IOException {
        try (Stream<Path> modules = Files.list(ROOT)) {
            return modules.filter(m -> Files.isDirectory(m.resolve("src"))).toList();
        }
    }

    private static Set<String> classNames(List<Path> modules) throws IOException {
        Set<String> names = new TreeSet<>();
        for (Path module : modules) {
            if (!Files.isDirectory(module.resolve("src"))) {
                continue;
            }
            try (Stream<Path> files = Files.walk(module.resolve("src"))) {
                names.addAll(files.map(f -> f.getFileName().toString()).filter(f -> f.endsWith(".java"))
                        .map(f -> f.substring(0, f.length() - ".java".length())).collect(Collectors.toSet()));
            }
        }
        return names;
    }

    /** What the guide names of Java's and the platform's. */
    private static final Set<String> NOT_OURS = Set.of("BasicHTML", "JToolTip", "Lookup", "OutputOptions", "OutputTab",
            "Controller", "RequestProcessor", "SwingUtilities", "TextmateLexer", "TopComponent");
}
