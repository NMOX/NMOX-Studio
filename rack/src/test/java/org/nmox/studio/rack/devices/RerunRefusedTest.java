package org.nmox.studio.rack.devices;

import java.lang.reflect.Field;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import javax.swing.SwingUtilities;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.nmox.studio.rack.model.ExecLaneProbe;
import org.nmox.studio.rack.model.Rack;
import org.nmox.studio.rack.service.Heard;
import org.nmox.studio.rack.service.WorkspaceTrust;

import static org.assertj.core.api.Assertions.assertThat;

/** A re-run that the folder's trust refuses started nothing: the answer is false, and the failures stay to be run again. */
class RerunRefusedTest {

    @TempDir Path tmp;
    private final List<Runnable> held = new CopyOnWriteArrayList<>();
    private final List<String> said = new CopyOnWriteArrayList<>();

    @AfterEach
    void close() {
        Heard.stop();
        ExecLaneProbe.release();
    }

    @Test
    @DisplayName("Re-run failed in a folder that is not trusted: nothing starts, the answer is false and the list stays")
    void refused() throws Exception {
        WorkspaceTrust.clearForTest();
        Heard.into(said);
        ExecLaneProbe.hold(held);
        Files.writeString(tmp.resolve("Cargo.toml"), "[package]\nname = \"shop\"\n");
        Rack rack = new Rack();
        TestDevice veritas = new TestDevice();
        boolean[] started = new boolean[1];
        Field f = TestDevice.class.getDeclaredField("failures");
        f.setAccessible(true);
        @SuppressWarnings("unchecked")
        java.util.Collection<String> failures = (java.util.Collection<String>) f.get(veritas);
        SwingUtilities.invokeAndWait(() -> {
            rack.setProjectDir(tmp.toFile());
            rack.addDevice(veritas);
            failures.add("adds_up");
            started[0] = veritas.rerunFailed(tmp.toFile(), List.of("adds_up"));
        });
        assertThat(held).as("nothing was started").isEmpty();
        assertThat(failures).as("the failures are still there to run again").contains("adds_up");
        assertThat(started[0]).isFalse();
    }
}
