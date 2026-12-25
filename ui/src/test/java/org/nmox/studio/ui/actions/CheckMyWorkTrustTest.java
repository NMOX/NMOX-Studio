package org.nmox.studio.ui.actions;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import javax.swing.SwingUtilities;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.nmox.studio.rack.projectstudio.Checkpoints;
import org.nmox.studio.rack.projectstudio.LearningSpace;
import org.nmox.studio.rack.service.RackService;
import org.nmox.studio.rack.service.WorkspaceTrust;
import org.openide.awt.StatusDisplayer;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Check My Work runs the aimed folder's own code, so it asks first
 * (3.17.0). What makes a folder a learning space is a file inside it: the
 * review dressed a clone with one and its tests ran with nobody asked.
 * A test JVM has no screen, so the question is answered no.
 */
class CheckMyWorkTrustTest {

    @TempDir
    Path tmp;

    private String homeBefore;
    private File aimBefore;
    private final List<String> ran = new CopyOnWriteArrayList<>();
    private final List<String> said = new CopyOnWriteArrayList<>();
    private final javax.swing.event.ChangeListener hears = e -> said.add(StatusDisplayer.getDefault().getStatusText());

    @BeforeEach
    void aHomeOfItsOwn() throws Exception {
        homeBefore = System.getProperty("user.home");
        aimBefore = RackService.getDefault().getRack().getProjectDir();
        System.setProperty("user.home", Files.createDirectory(tmp.toRealPath().resolve("home")).toString());
        WorkspaceTrust.clearForTest();
        CheckMyWorkAction.runner = (dir, argv) -> {
            ran.add(dir.getName() + ": " + String.join(" ", argv));
            return new Checkpoints.Runner.Run(0, "ok");
        };
        StatusDisplayer.getDefault().addChangeListener(hears);
    }

    @AfterEach
    void restore() throws Exception {
        StatusDisplayer.getDefault().removeChangeListener(hears);
        // the refusal stays fifteen seconds and hides ordinary status text, a later test's too:
        // a message of the same importance takes its place, and goes at once
        StatusDisplayer.getDefault().setStatusText("test over", 100).clear(0);
        for (int i = 0; i < 250 && "test over".equals(StatusDisplayer.getDefault().getStatusText()); i++) {
            Thread.sleep(20);
        }
        CheckMyWorkAction.resetRunner();
        RackService.getDefault().getRack().setProjectDir(aimBefore);
        System.setProperty("user.home", homeBefore);
        WorkspaceTrust.clearForTest();
    }

    /** A folder that calls itself the Go learning space, whose checkpoint is {@code go test}. */
    private static File dressed(Path dir) throws Exception {
        Files.createDirectories(dir);
        Files.writeString(dir.resolve(LearningSpace.MARKER), "slug=go\nname=Go\ncreated=2026-01-01\n");
        return dir.toFile();
    }

    private void press(File dir) throws Exception {
        RackService.getDefault().getRack().setProjectDir(dir);
        SwingUtilities.invokeAndWait(() -> new CheckMyWorkAction().actionPerformed(null));
        ManageLearningSpacesAction.SPACES_RP.post(() -> { }).waitFinished();
        SwingUtilities.invokeAndWait(() -> { });
    }

    @Test
    @DisplayName("a clone dressed as a learning space runs nothing until it is trusted, and the refusal speaks")
    void aCloneDressedAsALearningSpace() throws Exception {
        File clone = dressed(Path.of(System.getProperty("user.home")).resolve("Downloads/lesson"));
        press(clone);
        assertThat(ran).as("nothing of the clone's was started").isEmpty();
        assertThat(new ArrayList<>(said)).as("and the status line says so")
                .anyMatch(line -> line != null && line.contains("Nothing was started in") && line.contains("lesson"));

        WorkspaceTrust.trust(clone);
        press(clone);
        assertThat(ran).as("after a yes its checks run").isNotEmpty().allMatch(line -> line.startsWith("lesson: go "));
    }

    @Test
    @DisplayName("a space in ~/.nmox/learn is checked with nobody asked: the studio trusted that folder when it made it")
    void aSpaceTheStudioMade() throws Exception {
        File space = dressed(LearningSpace.root().toPath().resolve("go"));
        press(space);
        assertThat(ran).as("lying there is not enough by itself: the yes is what counts").isEmpty();
        WorkspaceTrust.trust(LearningSpace.root());
        press(space);
        assertThat(ran).isNotEmpty();
    }
}
