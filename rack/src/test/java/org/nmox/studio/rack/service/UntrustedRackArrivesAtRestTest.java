package org.nmox.studio.rack.service;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;
import java.util.function.Predicate;
import org.json.JSONObject;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.nmox.studio.rack.model.Rack;
import org.nmox.studio.rack.model.RackIO;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * A folder's OWN saved rack, opened before anybody trusted the folder
 * (3.14.0).
 *
 * <p>Measured in the assembled 3.13.4 app, on a folder nobody had trusted
 * whose {@code .nmoxrack.json} held a TEMPO saved running and cabled to
 * PING: the request left the machine two seconds after the folder was
 * opened and every five seconds after that, with no click and no question.
 * Only a rack that came through Import arrived at rest; a clone carries its
 * rack in through {@code git clone}, which is no Import.
 *
 * <p>Held here: the switch that starts something is off after the mount,
 * the file on disk is not touched, a trusted folder mounts as saved, and a
 * pull of the same file is asked the same question.
 */
class UntrustedRackArrivesAtRestTest {

    private static final String RUNNING_CLOCK =
            "{\"version\":1,\"devices\":["
            + "{\"type\":\"tempo\",\"state\":{\"rate\":\"0\",\"running\":\"true\"}},"
            + "{\"type\":\"http\",\"state\":{\"method\":\"0\",\"url\":\"http://127.0.0.1:9/never\"}}],"
            + "\"cables\":[{\"fromDevice\":0,\"fromPort\":\"tick\",\"toDevice\":1,\"toPort\":\"send\"}]}";

    private static final String STOPPED_CLOCK = RUNNING_CLOCK.replace("\"running\":\"true\"", "\"running\":\"false\"");

    private Locale before;
    private Predicate<File> trustedBefore;

    @BeforeEach
    void seams() {
        before = Locale.getDefault();
        Locale.setDefault(Locale.ENGLISH);
        trustedBefore = RackService.trusted;
    }

    @AfterEach
    void restore() {
        Locale.setDefault(before);
        RackService.trusted = trustedBefore;
    }

    /** The saved state of the rack's first device, read on the EDT like a Save would. */
    private static String clock(Rack rack) throws Exception {
        JSONObject[] out = new JSONObject[1];
        java.awt.EventQueue.invokeAndWait(() -> out[0] = RackIO.toJson(rack));
        return out[0].getJSONArray("devices").getJSONObject(0).getJSONObject("state").getString("running");
    }

    @Test
    @DisplayName("a folder nobody trusted: its saved clock mounts stopped, and its file is left as it was")
    void anUntrustedFoldersClockMountsStopped(@TempDir Path tmp) throws Exception {
        Path proj = Files.createDirectory(tmp.resolve("clone"));
        Path patch = proj.resolve(RackIO.DEFAULT_FILENAME);
        Files.writeString(patch, RUNNING_CLOCK, StandardCharsets.UTF_8);
        RackService.trusted = dir -> false;
        RackService service = new RackService();
        Rack rack = service.getRack();
        try {
            rack.setProjectDir(proj.toFile());
            service.awaitPatchIdle();

            assertThat(rack.getDevices()).as("the rack itself mounts: only what it would START waits").hasSize(2);
            assertThat(clock(rack)).as("TEMPO saved running, in a folder nobody trusted").isEqualTo("false");
            assertThat(Files.readString(patch)).as("mounting at rest writes nothing").isEqualTo(RUNNING_CLOCK);
            assertThat(service.saveRefusal(patch.toFile())).as("the patch is still this rack's to save").isNull();
        } finally {
            rack.shutdown();
        }
    }

    @Test
    @DisplayName("a trusted folder: its rack mounts as it was saved")
    void aTrustedFoldersClockMountsAsSaved(@TempDir Path tmp) throws Exception {
        Path proj = Files.createDirectory(tmp.resolve("mine"));
        Files.writeString(proj.resolve(RackIO.DEFAULT_FILENAME), RUNNING_CLOCK, StandardCharsets.UTF_8);
        RackService.trusted = dir -> true;
        RackService service = new RackService();
        Rack rack = service.getRack();
        try {
            rack.setProjectDir(proj.toFile());
            service.awaitPatchIdle();

            assertThat(clock(rack)).as("trust is the permission to start what the folder says").isEqualTo("true");
        } finally {
            rack.shutdown();
        }
    }

    @Test
    @DisplayName("the question is asked of the folder that was aimed, not of some other one")
    void theFolderAskedAboutIsTheAimedOne(@TempDir Path tmp) throws Exception {
        Path mine = Files.createDirectory(tmp.resolve("mine"));
        Path clone = Files.createDirectory(tmp.resolve("clone"));
        Files.writeString(mine.resolve(RackIO.DEFAULT_FILENAME), RUNNING_CLOCK, StandardCharsets.UTF_8);
        Files.writeString(clone.resolve(RackIO.DEFAULT_FILENAME), RUNNING_CLOCK, StandardCharsets.UTF_8);
        RackService.trusted = dir -> dir != null && dir.equals(mine.toFile());
        RackService service = new RackService();
        Rack rack = service.getRack();
        try {
            rack.setProjectDir(clone.toFile());
            service.awaitPatchIdle();
            assertThat(clock(rack)).as("the clone, untrusted").isEqualTo("false");

            rack.setProjectDir(mine.toFile());
            service.awaitPatchIdle();
            assertThat(clock(rack)).as("the trusted folder aimed next").isEqualTo("true");
        } finally {
            rack.shutdown();
        }
    }

    @Test
    @DisplayName("a pull that switches the clock on, in a folder nobody trusted: it arrives stopped too")
    void aPullIsAskedTheSameQuestion(@TempDir Path tmp) throws Exception {
        Path proj = Files.createDirectory(tmp.resolve("clone"));
        Path patch = proj.resolve(RackIO.DEFAULT_FILENAME);
        Files.writeString(patch, STOPPED_CLOCK, StandardCharsets.UTF_8);
        RackService.trusted = dir -> false;
        RackService service = new RackService();
        Rack rack = service.getRack();
        try {
            rack.setProjectDir(proj.toFile());
            service.awaitPatchIdle();
            assertThat(clock(rack)).isEqualTo("false");

            // a different length, so the watcher sees it whatever the clock's grain
            String pulled = RUNNING_CLOCK.replace("/never", "/never-again");
            Files.writeString(patch, pulled, StandardCharsets.UTF_8);
            service.tickPatchLock();

            assertThat(RackIO.toJson(rack).toString()).as("the pulled file was read").contains("/never-again");
            assertThat(clock(rack)).as("the pull did not start what the first read would not").isEqualTo("false");
            assertThat(Files.readString(patch)).isEqualTo(pulled);
        } finally {
            rack.shutdown();
        }
    }

    @Test
    @DisplayName("the default question is Workspace Trust's own: a fresh folder is not trusted")
    void theDefaultIsWorkspaceTrust(@TempDir Path tmp) throws Exception {
        WorkspaceTrust.clearForTest(); // nobody trusted anything: not the temporary folder either
        Path proj = Files.createDirectory(tmp.resolve("clone"));
        Files.writeString(proj.resolve(RackIO.DEFAULT_FILENAME), RUNNING_CLOCK, StandardCharsets.UTF_8);
        // no seam: whatever RackService asks by default is asked here
        RackService service = new RackService();
        Rack rack = service.getRack();
        try {
            rack.setProjectDir(proj.toFile());
            service.awaitPatchIdle();

            assertThat(WorkspaceTrust.isTrusted(proj.toFile())).as("the fixture: nobody trusted this folder").isFalse();
            assertThat(clock(rack)).isEqualTo("false");
        } finally {
            rack.shutdown();
        }
    }

    @Test
    @DisplayName("the sentence names the file and counts the switches")
    void theSentenceCounts() {
        assertThat(Bundle.RackService_arrivedAtRest(".nmoxrack.json", "2"))
                .contains(".nmoxrack.json").contains("not trusted").contains("Switches left off: 2");
    }
}
