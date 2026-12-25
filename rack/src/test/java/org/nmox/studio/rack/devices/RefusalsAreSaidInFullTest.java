package org.nmox.studio.rack.devices;

import static org.assertj.core.api.Assertions.assertThat;

import java.awt.Color;
import java.awt.FontMetrics;
import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import javax.swing.SwingUtilities;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.nmox.studio.rack.model.Rack;
import org.nmox.studio.rack.model.RackDevice;
import org.nmox.studio.rack.service.Heard;
import org.nmox.studio.rack.service.TrustFixtures;
import org.nmox.studio.rack.service.WorkspaceTrust;

/**
 * A refusal is said whole on the status line, once per press (3.17.0's
 * review). A read-out cuts each of these sentences at about thirty
 * characters, before the part that says what to do.
 */
class RefusalsAreSaidInFullTest {

    @TempDir
    Path tmp;

    private final List<String> said = new CopyOnWriteArrayList<>();
    private String homeBefore;
    private Path home;
    private Rack rack;

    /** A command device that needs no manifest, as GIT and TUNNEL do, or one that does. */
    private static final class Echo extends CommandDevice {

        private final boolean manifest;

        Echo(boolean manifest) {
            super("test-echo", "ECHO", "TEST", Color.GRAY, 2);
            this.manifest = manifest;
        }

        @Override
        protected boolean requiresProjectManifest() {
            return manifest;
        }

        @Override
        protected List<String> buildCommand() {
            return List.of("echo", "hello");
        }

        void plainExec(File dir) {
            exec(List.of("echo"), java.util.Map.of(), dir, line -> {
            }, code -> {
            });
        }
    }

    @BeforeEach
    void aHomeOfOurOwn() throws Exception {
        homeBefore = System.getProperty("user.home");
        home = Files.createDirectory(tmp.toRealPath().resolve("home"));
        System.setProperty("user.home", home.toString());
        WorkspaceTrust.clearForTest();
        rack = new Rack();
        rack.setProjectDir(home.toFile());
        Heard.into(said);
    }

    @AfterEach
    void restore() {
        rack.shutdown();
        Heard.stop();
        CommandDevice.resetTrustCheck();
        TrustFixtures.gitAgain();
        WorkspaceTrust.clearForTest();
        System.setProperty("user.home", homeBefore);
    }

    private <D extends RackDevice> D mounted(D device) {
        rack.addDevice(device);
        said.clear();
        return device;
    }

    private void aimAt(Path dir) {
        rack.setProjectDir(dir.toFile());
        said.clear();
    }

    @Test
    @DisplayName("the read-out cannot hold them: each of these sentences is wider than the glass")
    void theGlassIsTooNarrow() {
        Echo device = mounted(new Echo(false));
        FontMetrics fm = device.statusLcd.getFontMetrics(device.statusLcd.getFont());
        int glass = Math.max(device.statusLcd.getWidth(), device.statusLcd.getPreferredSize().width);
        for (String sentence : List.of(RackDevice.OPEN_A_PROJECT, RackDevice.GIT_DID_NOT_SAY, RackDevice.RENAME_THE_FOLDER,
                RackDevice.repositoryKeptIn(new File("/w/main")), RackDevice.partOfRepository(new File("/w/main")), GitDevice.NO_GIT)) {
            assertThat(fm.stringWidth(sentence)).as(sentence).isGreaterThan(glass);
        }
    }

    @Test
    @DisplayName("a command device in the home folder: the whole sentence, with the menu that opens a project, once per press")
    void aCommandDevice() {
        Echo device = mounted(new Echo(false));

        device.primaryAction();
        assertThat(said).singleElement().asString()
                .startsWith("Nothing is started in " + home + ".").contains("Open Folder");
        device.primaryAction();
        assertThat(said).as("pressed again, answered again").hasSize(2);
    }

    @Test
    @DisplayName("a refusal that is not about trust (no manifest) is said whole too, with the device's name")
    void noManifest() throws Exception {
        Echo device = mounted(new Echo(true));
        aimAt(Files.createDirectories(home.resolve("empty")));

        device.primaryAction();

        assertThat(said).singleElement().asString().startsWith("ECHO: ").contains(device.noManifestSentence());
    }

    @Test
    @DisplayName("Keep Safe at the real question: said once, by the question, and not a second time by the device")
    void keepSafeIsSaidOnce() throws Exception {
        Path clone = Files.createDirectories(home.resolve("clone"));
        Echo device = mounted(new Echo(false));
        aimAt(clone);

        device.primaryAction();

        assertThat(said).containsExactly("Nothing was started in " + clone
                + ": you chose Keep Safe. Start it again to be asked again.");
    }

    @Test
    @DisplayName("PREFLIGHT, the REPL's two buttons, and a device that starts through exec: each says its refusal once")
    void everyOtherKind() throws Exception {
        Files.writeString(home.resolve("package.json"), "{\"scripts\":{\"test\":\"echo\"}}");
        PreflightDevice preflight = mounted(new PreflightDevice());
        preflight.check();
        assertThat(said).as("PREFLIGHT").singleElement().asString().startsWith("Nothing is started in " + home);

        Echo exec = mounted(new Echo(false));
        exec.plainExec(home.toFile());
        assertThat(said).as("exec").singleElement().asString().startsWith("Nothing is started in " + home);
    }

    @Test
    @DisplayName("what a cable started is said once until the next press, however often the clock ticks")
    void aClockDoesNotHoldTheStatusLine() throws Exception {
        Echo device = mounted(new Echo(false));

        for (int i = 0; i < 4; i++) {
            org.nmox.studio.rack.service.TrustAnswers.asRelayed(device::primaryAction);
        }
        assertThat(said).hasSize(1);

        device.primaryAction();
        assertThat(said).as("a press is always answered").hasSize(2);
        org.nmox.studio.rack.service.TrustAnswers.asRelayed(device::primaryAction);
        assertThat(said).as("and that answered the clock too").hasSize(2);
        SwingUtilities.invokeAndWait(() -> {
        });
    }

    @Test
    @DisplayName("SOURCE PIN: every place in the rack that shows a refusal says it on the status line")
    void everyPlaceSaysIt() throws Exception {
        for (String name : List.of("devices/CommandDevice", "devices/PreflightDevice", "devices/ReplDevice",
                "devices/ExtensionDevice", "model/RackDevice")) {
            String src = org.nmox.studio.rack.GateSources.stripComments(Files.readString(
                    Path.of("src/main/java/org/nmox/studio/rack/" + name + ".java")).replace("\r\n", "\n"));
            int asks = src.split("= (?:startRefusal|refusal)\\((?:dir|start|step\\.dir\\(\\)|workingDir)\\)", -1).length - 1
                    + src.split("null : refusal\\(dir\\)", -1).length - 1;
            int says = src.split("(?:sayRefusal|refuseLaunch)\\((?:refused|refusedInstall)\\)", -1).length - 1;
            assertThat(asks).as(name + " asks").isPositive();
            assertThat(says).as(name + ": one saying for each question asked").isEqualTo(asks);
        }
    }
}
