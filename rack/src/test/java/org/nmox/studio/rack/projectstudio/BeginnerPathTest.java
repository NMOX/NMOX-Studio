package org.nmox.studio.rack.projectstudio;

import java.nio.charset.StandardCharsets;
import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.nmox.studio.rack.devices.DeviceType;
import org.nmox.studio.rack.devices.ProjectInspector;
import org.nmox.studio.rack.model.Rack;
import org.nmox.studio.rack.model.RackDevice;
import org.nmox.studio.rack.model.RackIO;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The beginner-persona grants (v1.264.0), pinned. The 2026-08-04
 * first-run walk found a brand-new user's FIRST Run dying with node's
 * raw errno dump because the Vanilla Web template pinned
 * {@code http-server -p 8080} and something else owned 8080 — while
 * http-server WITHOUT a -p scans upward from 8080 and prints the port
 * it actually bound (measured live: 8080 busy -> "Available on:
 * http://127.0.0.1:8081"). And of 88 learning spaces, not one existed
 * for someone who has never written HTML.
 */
class BeginnerPathTest {

    @TempDir
    Path dir;

    @Test
    @DisplayName("the template the wizard opens with runs on a computer without any tool: the IDE serves it")
    void theFirstTemplateNeedsNothing() throws Exception {
        ProjectTemplates first = ProjectTemplates.values()[0];
        assertThat(first.tool()).isEmpty();
        File made = dir.resolve("first").toFile();
        first.generate(made, "first");
        assertThat(ProjectInspector.detectKind(made)).isEqualTo(ProjectInspector.ProjectKind.STATIC);
        assertThat(new File(made, "package.json")).doesNotExist();
        assertThat(Files.readString(made.toPath().resolve(RackIO.DEFAULT_FILENAME)))
                .as("its rack starts nothing that has to be installed").doesNotContain("\"dev-server\"", "npm");
    }

    @Test
    @DisplayName("the catalog opens with a space for someone who has never written HTML")
    void firstWebPageSpaceExistsAndLeads() throws Exception {
        String json = Files.readString(Path.of(
                "src/main/resources/org/nmox/studio/rack/projectstudio/learn-catalog.json"),
                StandardCharsets.UTF_8);
        assertThat(json).contains("\"first-web-page\"");
        assertThat(json).contains("Your First Web Page");
        assertThat(json).as("the first space sends the learner to the ⇄ chip SOLDER lights since v2.69.15, not only to a copied address")
                .contains("Click the **⇄ serving** chip on the status line");
        // FIRST in the catalog: the picker keeps catalog order, and the
        // one reader the other 88 spaces skip should not have to scroll
        int first = json.indexOf("\"slug\"");
        assertThat(json.indexOf("first-web-page"))
                .as("the beginner space is the first entry")
                .isLessThan(json.indexOf("\"slug\"", first + 1));
    }

    @Test
    @DisplayName("no lesson asks for Node or Python only to serve a page: the IDE serves it, and the Browser opens it")
    void noLessonNeedsAToolToServeAPage() throws Exception {
        for (LearningCatalog.Space space : LearningCatalog.builtIns()) {
            assertThat(String.join(" ", space.driver().command())).as(space.slug()).doesNotContain("http-server", "http.server");
        }
        LearningCatalog.Space first = LearningCatalog.find("first-web-page");
        assertThat(first.driver().kind()).isEqualTo(LearningCatalog.DriverKind.PAGE);
        Rack rack = new Rack();
        LearningSpace.wire(rack, first);
        assertThat(rack.getDevices()).extracting(RackDevice::getTypeId).contains(DeviceType.RUN.getId(), DeviceType.BROWSER.getId()).doesNotContain(DeviceType.CMD.getId());
        RackDevice server = rack.getDevices().stream().filter(d -> d.getTypeId().equals(DeviceType.RUN.getId())).findFirst().orElseThrow();
        assertThat(server.getState()).containsEntry("target", "23");
        assertThat(LearningSpace.tutorialWithInstall(first)).contains("IGNITE").doesNotContain("## Install", "npx", "python");
    }

    @Test
    @DisplayName("a lesson names the button that is there: IGNITE where a page is served, RUN where a command runs")
    void aLessonNamesTheButtonThatIsThere() {
        for (LearningCatalog.Space space : LearningCatalog.builtIns()) {
            assertThat(space.tutorial()).as(space.slug()).doesNotContain("**GO**");
            if (space.driver().kind() == LearningCatalog.DriverKind.PAGE) {
                assertThat(space.tutorial()).as(space.slug()).contains("IGNITE").doesNotContain("RUN");
            }
        }
    }
}
