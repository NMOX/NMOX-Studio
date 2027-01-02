package org.nmox.studio.rack.projectstudio;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.assertj.core.api.Assertions.assertThat;

/** The templates a person is told to copy, and the one on the page, are read and written by the product's own code. */
class ExampleTemplatesGateTest {

    @Test
    @DisplayName("every example template is read and makes a project, with its name in place of {{name}}")
    void everyExampleMakesAProject(@TempDir Path into) throws Exception {
        UserTemplates.Loaded loaded = UserTemplates.load(new File("..", "examples/community/templates.d"));
        assertThat(loaded.skipped()).isEmpty();
        assertThat(loaded.templates()).hasSizeGreaterThanOrEqualTo(2);
        for (UserTemplates.Custom template : loaded.templates()) {
            File made = into.resolve(template.name()).toFile();
            UserTemplates.generate(template, made, "harbour");
            for (String file : template.files().keySet()) {
                assertThat(made.toPath().resolve(file)).content().doesNotContain("{{name}}");
            }
            assertThat(Files.readString(made.toPath().resolve("README.md"))).startsWith("# harbour");
        }
    }

    @Test
    @DisplayName("the template on the page is read as it stands")
    void thePageIsRight() throws Exception {
        String page = Files.readString(Path.of("..", "docs", "project-templates.md")).replace("\r\n", "\n");
        int from = page.indexOf("```json\n") + 8;
        UserTemplates.Custom template = UserTemplates.parse(page.substring(from, page.indexOf("\n```", from)), new File("page.json"));
        assertThat(List.copyOf(template.files().keySet())).contains("package.json", "src/server.js");
    }
}
