package org.nmox.studio.rack.devices;

import static org.assertj.core.api.Assertions.assertThat;

import java.awt.Color;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicInteger;
import javax.swing.SwingUtilities;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.nmox.studio.rack.model.ExecLaneProbe;
import org.nmox.studio.rack.model.Rack;
import org.nmox.studio.rack.service.TrustFixtures;
import org.nmox.studio.rack.service.WorkspaceTrust;

/** The 3.23.0 review's count of the questions a clock brings up. These hold. */
class AboveReviewStormProbeTest {

    @TempDir
    Path tmp;
    private String homeBefore;
    private Path project;
    private final List<Runnable> held = new CopyOnWriteArrayList<>();
    private final AtomicInteger asked = new AtomicInteger();
    private volatile boolean answer;
    private Rack rack;

    private static final class Echo extends CommandDevice {
        Echo() {
            super("test-echo", "ECHO", "TEST", Color.GRAY, 2);
        }

        @Override
        protected boolean requiresProjectManifest() {
            return false;
        }

        @Override
        protected List<String> buildCommand() {
            return List.of("echo", "hello");
        }
    }

    @BeforeEach
    void setUp() throws Exception {
        homeBefore = System.getProperty("user.home");
        Path home = Files.createDirectory(tmp.toRealPath().resolve("home"));
        System.setProperty("user.home", home.toString());
        WorkspaceTrust.clearForTest();
        project = Files.createDirectories(home.resolve("unpacked/project"));
        Files.createFile(home.resolve("unpacked/package.json"));
        WorkspaceTrust.trust(project.toFile());
        TrustFixtures.whenAskedAbove(() -> {
            asked.incrementAndGet();
            return answer;
        });
        ExecLaneProbe.hold(held);
    }

    @AfterEach
    void restore() {
        rack.shutdown();
        held.clear();
        ExecLaneProbe.release();
        TrustFixtures.realQuestionsAgain();
        WorkspaceTrust.clearForTest();
        System.setProperty("user.home", homeBefore);
    }

    private void ticks(int n) throws Exception {
        rack = new Rack();
        rack.setProjectDir(project.toFile());
        TempoDevice tempo = (TempoDevice) DeviceType.TEMPO.create();
        rack.addDevice(tempo);
        for (int i = 0; i < 4; i++) {
            Echo echo = new Echo();
            rack.addDevice(echo);
            rack.connect(tempo.getPort("tick"), echo.getPort("run"));
        }
        for (int i = 0; i < n; i++) {
            SwingUtilities.invokeAndWait(tempo::tick);
            rack.awaitRouterIdle();
        }
    }

    @Test
    @DisplayName("a clock over four devices, ten ticks, Keep Safe: one question, nothing started")
    void keepSafe() throws Exception {
        ticks(10);
        assertThat(asked.get()).isEqualTo(1);
        assertThat(held).isEmpty();
    }

    @Test
    @DisplayName("the same with a yes: one question, everything started")
    void yes() throws Exception {
        answer = true;
        ticks(1);
        assertThat(asked.get()).isEqualTo(1);
        assertThat(held).hasSize(4);
    }
}
