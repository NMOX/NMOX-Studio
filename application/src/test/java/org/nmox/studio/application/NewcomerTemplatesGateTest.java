package org.nmox.studio.application;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.io.StringReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Properties;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * A page that lists what <b>New Project…</b> offers names templates that
 * exist. The quickstart, the user guide and the Project Studio tutorial
 * offered a Phoenix template in fifteen languages (3.1.0 to 3.24.8) and there
 * is none: the Elixir template is a plain Mix project.
 *
 * <p>A list is a passage that names the menu row, in the page's language, and
 * Angular. Every technology of the learning catalogue it names has to be in
 * the name or the one-line description of an entry of {@code ProjectTemplates}.
 */
class NewcomerTemplatesGateTest {

    private static final Path REPO = Path.of("..");
    private static final Path RACK = REPO.resolve("rack/src/main");
    private static final List<String> PAGES = List.of("quickstart", "user-guide", "tutorials/project-studio");

    /** The words of each template's name and description. */
    private static Set<String> offered() throws IOException {
        String source = Files.readString(RACK.resolve("java/org/nmox/studio/rack/projectstudio/ProjectTemplates.java"), StandardCharsets.UTF_8);
        Matcher entry = Pattern.compile("(?m)^    [A-Z_]+\\(\"([^\"]+)\",\\s*\"([^\"]+)\"\\) \\{").matcher(source);
        Set<String> words = new TreeSet<>();
        int entries = 0;
        while (entry.find()) {
            entries++;
            words.addAll(List.of((entry.group(1) + " " + entry.group(2)).split("[^\\p{L}\\d.+#]+")));
        }
        assertThat(entries).as("the templates were read").isGreaterThanOrEqualTo(15);
        if (words.contains("JS")) {
            words.add("JavaScript");
        }
        return words;
    }

    /** What a list could name: the learning catalogue's technologies, without a remark in brackets. */
    private static Set<String> technologies() throws IOException {
        String json = Files.readString(RACK.resolve("resources/org/nmox/studio/rack/projectstudio/learn-catalog.json"), StandardCharsets.UTF_8);
        Matcher name = Pattern.compile("\"name\"\\s*:\\s*\"([^\"(]+?)\\s*(?:\\([^\"]*)?\"").matcher(json);
        Set<String> out = new TreeSet<>();
        while (name.find()) {
            // "Your First Web Page" is a lesson, and C, R and V are letters
            if (name.group(1).length() > 2 && !name.group(1).startsWith("Your ")) {
                out.add(name.group(1));
            }
        }
        assertThat(out).as("the catalogue was read").contains("Angular", "Phoenix", "Laravel").hasSizeGreaterThan(60);
        return out;
    }

    private static String newProject(String lang) throws IOException {
        if (lang.isEmpty()) {
            return "New Project…";
        }
        Properties bundle = new Properties();
        bundle.load(new StringReader(Files.readString(REPO.resolve(
                "ui/src/main/resources/org/nmox/studio/ui/actions/Bundle_" + lang + ".properties"), StandardCharsets.UTF_8)));
        return bundle.getProperty("CTL_NewProjectAction");
    }

    @Test
    @DisplayName("each technology in a list of what New Project… offers is in a template's name or description, in every language")
    void everyTemplateNamedExists() throws IOException {
        Set<String> offered = offered();
        Set<String> technologies = technologies();
        List<String> languages = new ArrayList<>(List.of(""));
        languages.addAll(TranslatedNewcomerDocsTest.languages());
        List<String> problems = new ArrayList<>();
        for (String page : PAGES) {
            for (String lang : languages) {
                String file = page + (lang.isEmpty() ? "" : "." + lang) + ".md";
                String text = Files.readString(REPO.resolve("docs").resolve(file), StandardCharsets.UTF_8)
                        .replaceAll("[\\u200e\\u200f\\u202a-\\u202e\\u2066-\\u2069]", "");
                String row = newProject(lang).toLowerCase(Locale.ROOT);
                int lists = 0;
                for (String passage : NewcomerChordsGateTest.passages(text)) {
                    if (!passage.toLowerCase(Locale.ROOT).contains(row) || !passage.contains("Angular")) {
                        continue;
                    }
                    lists++;
                    for (String technology : technologies) {
                        if (Pattern.compile("(?<![A-Za-z])" + Pattern.quote(technology) + "(?![A-Za-z])").matcher(passage).find()
                                && !offered.contains(technology)) {
                            problems.add(file + " offers a template for " + technology);
                        }
                    }
                }
                if (lists == 0) {
                    problems.add(file + " has no list of templates beside the menu row \"" + newProject(lang) + "\"");
                }
            }
        }
        assertThat(problems).isEmpty();
    }
}
