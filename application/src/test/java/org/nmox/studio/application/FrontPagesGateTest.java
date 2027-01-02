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
 * What the pages a newcomer reads first say about the same thing (3.24.28).
 *
 * <p>Every one of them said that there is nothing else to install, because
 * the installers carry a Java runtime. The first project most people open is
 * a JavaScript one, and that needs Node and npm; one page of six said so.
 */
class FrontPagesGateTest {

    private static final Path REPO = Path.of("..");
    /** The runtime the installers carry, in the words of any of the fifteen languages. */
    private static final Pattern CARRIES_JAVA = Pattern.compile(
            "own Java runtime|sariling Java runtime|Java-Laufzeit|ejecución de Java|environnement Java|סביבת ריצה של Java|بيئة تشغيل Java"
            + "|Java रनटाइम|lingkungan Java-nya|uruchomieniowe Javy|execução do Java|выполнения Java|виконання Java"
            + "|môi trường chạy Java|Java 运行时");

    private static String read(Path page) throws IOException {
        return Files.readString(page, StandardCharsets.UTF_8).replace("\r\n", "\n");
    }

    @Test
    @DisplayName("a page that says the installers bring their own Java says in the same place that a JavaScript project needs Node and npm")
    void nodeIsNamedWhereJavaIs() throws IOException {
        List<Path> pages = new ArrayList<>(List.of(REPO.resolve("README.md"), REPO.resolve("docs/user-guide.md"),
                REPO.resolve("scripts/release-notes.sh")));
        try (Stream<Path> docs = Files.list(REPO.resolve("docs"))) {
            docs.filter(p -> p.getFileName().toString().matches("quickstart(\\.[a-z]{2})?\\.md")).forEach(pages::add);
        }
        assertThat(pages).as("fifteen quickstarts, the README, the guide and the release page").hasSize(18);
        List<String> silent = new ArrayList<>();
        for (Path page : pages) {
            boolean carried = false;
            boolean named = false;
            for (String section : read(page).split("\n#+ ")) {
                if (CARRIES_JAVA.matcher(section.replaceAll("\\s+", " ")).find()) {
                    carried = true;
                    named |= section.contains("Node") && section.contains("npm");
                }
            }
            if (!carried || !named) {
                silent.add(page.getFileName() + (carried ? "" : " (does not speak of its own Java any more)"));
            }
        }
        assertThat(silent).isEmpty();
    }

    @Test
    @DisplayName("the number of file types the outline serves is the number that is registered, in the tour and in every language of the guide")
    void theOutlinesTypesAreCounted() throws IOException {
        String source = read(REPO.resolve("editor/src/main/java/org/nmox/studio/editor/outline/StructureNavigatorPanel.java"));
        long registered = Pattern.compile("mimeType = \"").matcher(source).results().count();
        assertThat(registered).isGreaterThan(50);
        List<String> wrong = new ArrayList<>();
        int asked = 0;
        List<Path> guides;
        try (Stream<Path> docs = Files.list(REPO.resolve("docs"))) {
            guides = docs.filter(p -> p.getFileName().toString().matches("user-guide(\\.[a-z]{2})?\\.md")).toList();
        }
        for (Path guide : guides) {
            for (String line : read(guide).split("\n")) {
                if (line.startsWith("- **") && line.contains("⌘7")) {
                    asked++;
                    Matcher number = Pattern.compile("(?<!\\d)\\d{2,3}(?!\\d)").matcher(line);
                    if (!number.find() || Integer.parseInt(number.group()) != registered) {
                        wrong.add(guide.getFileName() + ": " + line);
                    }
                }
            }
        }
        assertThat(asked).isEqualTo(15);
        for (String page : List.of("docs/tour.md", "docs/user-guide.md")) {
            Matcher said = Pattern.compile("(\\d+)\\s+file\\s+types").matcher(read(REPO.resolve(page)));
            while (said.find()) {
                if (Integer.parseInt(said.group(1)) != registered) {
                    wrong.add(page + ": " + said.group());
                }
            }
        }
        assertThat(wrong).as("registered: " + registered).isEmpty();
    }
}
