package org.nmox.studio.rack.service;

import java.awt.Color;
import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.nmox.studio.rack.devices.CommandDevice;
import org.nmox.studio.rack.model.ExecLaneProbe;
import org.nmox.studio.rack.model.Rack;
import org.nmox.studio.rack.model.RackDevice;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * One click on "Resume last session?" is one question (3.17.0). Every
 * device it brings back used to ask for itself: a session of five asked
 * five times, and a Keep Safe to the first did not stop the next four.
 * Every question of this class goes through the one production seam, so a
 * device that asks for itself is counted with the click's own.
 */
class SessionResumeAsksOnceTest {

    @TempDir
    Path tmp;

    private final List<File> asked = new CopyOnWriteArrayList<>();
    private final List<Runnable> held = new CopyOnWriteArrayList<>();
    private final List<String> said = new CopyOnWriteArrayList<>();
    private String homeBefore;
    private Path clone;
    private boolean answer;
    private Rack rack;

    @BeforeEach
    void aCloneNobodyTrusted() throws Exception {
        homeBefore = System.getProperty("user.home");
        Path home = Files.createDirectory(tmp.toRealPath().resolve("home"));
        System.setProperty("user.home", home.toString());
        clone = Files.createDirectories(home.resolve("code/clone"));
        WorkspaceTrust.clearForTest();
        TrustAnswers.forgetForTest();
        WorkspaceTrust.question = folder -> {
            asked.add(folder);
            return answer && WorkspaceTrust.trust(folder);
        };
        Heard.into(said);
        ExecLaneProbe.hold(held);
        rack = new Rack();
        rack.setProjectDir(clone.toFile());
    }

    @AfterEach
    void restore() {
        rack.shutdown();
        for (Runnable start : held) {
            start.run();
        }
        ExecLaneProbe.release();
        Heard.stop();
        WorkspaceTrust.resetQuestion();
        TrustAnswers.forgetForTest();
        WorkspaceTrust.clearForTest();
        System.setProperty("user.home", homeBefore);
    }

    private File startsIn;

    /** A device that starts a process and needs no manifest. */
    private final class Echo extends CommandDevice {

        Echo() {
            super("test-echo", "ECHO", "TEST", Color.GRAY, 2);
        }

        @Override
        protected boolean requiresProjectManifest() {
            return false;
        }

        @Override
        protected File commandDir() {
            return startsIn != null ? startsIn : super.commandDir();
        }

        @Override
        protected List<String> buildCommand() {
            return List.of("echo", "hello");
        }
    }

    private List<RackDevice> threeThatRan() {
        List<RackDevice> devices = List.of(new Echo(), new Echo(), new Echo());
        devices.forEach(rack::addDevice);
        return devices;
    }

    @Test
    @DisplayName("Keep Safe: asked once for the whole session, no device starts, none is re-created, and it is said")
    void keepSafe() {
        List<RackDevice> ran = threeThatRan();

        RackService.resumeSession(rack, ran, List.of(new SessionState.Entry(0, "console", "MONITOR")));

        assertThat(asked).containsExactly(clone.toFile());
        assertThat(held).isEmpty();
        assertThat(rack.getDevices()).as("the lost device is not put back either").hasSize(3);
        assertThat(said).containsExactly("Nothing was started in " + clone + ": you chose Keep Safe. Start it again to be asked again.");
    }

    @Test
    @DisplayName("a yes: asked once, and every device of the session starts")
    void aYes() {
        answer = true;
        RackService.resumeSession(rack, threeThatRan(), List.of());

        assertThat(asked).containsExactly(clone.toFile());
        assertThat(held).hasSize(3);
        assertThat(said).isEmpty();
    }

    @Test
    @DisplayName("a folder trusted before the click: nobody is asked")
    void alreadyTrusted() {
        WorkspaceTrust.trust(clone.toFile());
        RackService.resumeSession(rack, threeThatRan(), List.of());

        assertThat(asked).isEmpty();
        assertThat(held).hasSize(3);
    }

    @Test
    @DisplayName("devices that start in another folder nobody trusted: one of them asks, and its Keep Safe answers for the rest of the same click")
    void anotherFolderIsAskedAboutOnce() throws Exception {
        WorkspaceTrust.trust(clone.toFile());
        startsIn = Files.createDirectories(clone.resolveSibling("other")).toFile();

        RackService.resumeSession(rack, threeThatRan(), List.of());

        assertThat(asked).containsExactly(startsIn);
        assertThat(held).isEmpty();
    }
}
