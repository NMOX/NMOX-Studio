package org.nmox.studio.rack.service;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;
import org.json.JSONObject;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.nmox.studio.rack.devices.DeviceType;
import org.nmox.studio.rack.model.Rack;
import org.nmox.studio.rack.model.RackDevice;
import org.nmox.studio.rack.model.RackIO;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * A patch that loaded cleanly and THEN changed on disk — a {@code git pull}
 * with the IDE open (3.4, question 1; the hostile review of the first cut).
 *
 * <p>Measured before the fix: the conflict check ran only at LOAD, and the
 * only watcher was the one a FAILED load created. A clean load bound the rack
 * writable for the rest of the session, so a pull that left the patch
 * conflicted was never looked at again: {@code saveRefusal} stayed null and
 * Save Patch replaced both people's racks with the one on screen.
 */
class PatchPulledUnderTheIdeTest {

    private Locale before;

    @BeforeEach
    void english() {
        before = Locale.getDefault();
        Locale.setDefault(Locale.ENGLISH);
    }

    @AfterEach
    void restore() {
        Locale.setDefault(before);
    }

    private static JSONObject snapshotOf(Rack rack) throws Exception {
        JSONObject[] out = new JSONObject[1];
        java.awt.EventQueue.invokeAndWait(() -> out[0] = RackIO.toJson(rack));
        return out[0];
    }

    @Test
    @DisplayName("a conflict arriving after a clean load: Save refuses it, and the write refuses it too, leaving git's bytes")
    void conflictArrivingAfterACleanLoadIsRefused(@TempDir Path tmp) throws Exception {
        Path proj = Files.createDirectory(tmp.resolve("proj"));
        Path patch = proj.resolve(RackIO.DEFAULT_FILENAME);
        PatchNeverOverwrittenTest.JSONPatch.write(patch, "reflex");
        RackService service = new RackService();
        Rack rack = service.getRack();
        try {
            rack.setProjectDir(proj.toFile());
            service.awaitPatchIdle();
            assertThat(rack.getDevices()).hasSize(1);
            assertThat(service.saveRefusal(patch.toFile())).as("a clean load may be saved").isNull();

            // git pull in the IDE's terminal leaves the patch conflicted
            String merge = PatchNeverOverwrittenTest.conflicted();
            Files.writeString(patch, merge, StandardCharsets.UTF_8);
            service.tickPatchLock();

            assertThat(service.saveRefusal(patch.toFile()))
                    .as("Save Patch must refuse a patch git has not finished merging")
                    .isNotNull().contains("merge conflicts");
            assertThat(rack.getDevices()).as("the rack on screen is kept, not emptied").hasSize(1);
            assertThatThrownBy(() -> service.writePatch(patch.toFile(), snapshotOf(rack), service.foreignReads()))
                    .isInstanceOf(RackService.PatchWriteRefusedException.class);
            assertThat(Files.readString(patch)).as("both people's racks are still in the file").isEqualTo(merge);
        } finally {
            rack.shutdown();
        }
    }

    @Test
    @DisplayName("a rack of a newer NMOX Studio, in a shape this one cannot read, pulled or there from the start: Save says whose it is")
    void aNewerShape(@TempDir Path tmp) throws Exception {
        Path proj = Files.createDirectory(tmp.resolve("proj"));
        Path patch = proj.resolve(RackIO.DEFAULT_FILENAME);
        PatchNeverOverwrittenTest.JSONPatch.write(patch, "reflex");
        RackService service = new RackService();
        Rack rack = service.getRack();
        try {
            rack.setProjectDir(proj.toFile());
            service.awaitPatchIdle();
            String theirs = "{\"version\":" + (RackIO.FORMAT + 1) + ",\"devices\":[7]}";
            Files.writeString(patch, theirs);
            service.tickPatchLock();
            assertThat(service.saveRefusal(patch.toFile())).as("pulled").contains("newer NMOX Studio");
            assertThat(rack.getDevices()).as("the rack on screen stays").hasSize(1);

            rack.setProjectDir(tmp.toFile());
            service.awaitPatchIdle();
            rack.setProjectDir(proj.toFile());
            service.awaitPatchIdle();
            assertThat(service.saveRefusal(patch.toFile())).as("opened").contains("newer NMOX Studio");
            assertThat(Files.readString(patch)).isEqualTo(theirs);
        } finally {
            rack.shutdown();
        }
    }

    @Test
    @DisplayName("even before the watcher has looked, the write asks the disk: a pull between the click and the write refuses it")
    void theWriteAsksTheDiskItself(@TempDir Path tmp) throws Exception {
        Path proj = Files.createDirectory(tmp.resolve("proj"));
        Path patch = proj.resolve(RackIO.DEFAULT_FILENAME);
        PatchNeverOverwrittenTest.JSONPatch.write(patch, "reflex");
        RackService service = new RackService();
        Rack rack = service.getRack();
        try {
            rack.setProjectDir(proj.toFile());
            service.awaitPatchIdle();
            JSONObject pressed = snapshotOf(rack);
            long read = service.foreignReads();
            PatchNeverOverwrittenTest.JSONPatch.write(patch, "lint"); // a teammate's rack, pulled
            String theirs = Files.readString(patch);
            // whether the watcher's first look comes before this or after it
            assertThatThrownBy(() -> service.writePatch(patch.toFile(), pressed, read))
                    .isInstanceOf(RackService.PatchWriteRefusedException.class)
                    .hasMessageContaining("changed on disk");
            assertThat(Files.readString(patch)).isEqualTo(theirs);
        } finally {
            rack.shutdown();
        }
    }

    @Test
    @DisplayName("a pull that is read between the press of Save and the write is not written over")
    void aPullReadUnderThePress(@TempDir Path tmp) throws Exception {
        Path proj = Files.createDirectory(tmp.resolve("proj"));
        Path patch = proj.resolve(RackIO.DEFAULT_FILENAME);
        PatchNeverOverwrittenTest.JSONPatch.write(patch, "reflex");
        RackService service = new RackService();
        Rack rack = service.getRack();
        try {
            rack.setProjectDir(proj.toFile());
            service.awaitPatchIdle();
            JSONObject pressed = snapshotOf(rack);
            long read = service.foreignReads();
            PatchNeverOverwrittenTest.JSONPatch.write(patch, "lint");
            String theirs = Files.readString(patch);
            service.tickPatchLock(); // the watcher reads it, and the screen shows it

            assertThatThrownBy(() -> service.writePatch(patch.toFile(), pressed, read))
                    .isInstanceOf(RackService.PatchWriteRefusedException.class)
                    .hasMessageContaining("read again");
            assertThat(Files.readString(patch)).isEqualTo(theirs);
            assertThat(service.saveRefusal(patch.toFile())).as("the next Save is a save").isNull();
            service.writePatch(patch.toFile(), snapshotOf(rack), service.foreignReads());
        } finally {
            rack.shutdown();
        }
    }

    @Test
    @DisplayName("our own save is ours: the next save goes ahead, and the watcher reloads nothing")
    void ownWritesStayOurs(@TempDir Path tmp) throws Exception {
        Path proj = Files.createDirectory(tmp.resolve("proj"));
        Path patch = proj.resolve(RackIO.DEFAULT_FILENAME);
        PatchNeverOverwrittenTest.JSONPatch.write(patch, "reflex");
        RackService service = new RackService();
        Rack rack = service.getRack();
        try {
            rack.setProjectDir(proj.toFile());
            service.awaitPatchIdle();
            java.awt.EventQueue.invokeAndWait(() -> rack.addDevice(DeviceType.LINT.create()));
            service.writePatch(patch.toFile(), snapshotOf(rack), service.foreignReads());
            service.tickPatchLock();
            assertThat(service.saveRefusal(patch.toFile())).isNull();
            service.writePatch(patch.toFile(), snapshotOf(rack), service.foreignReads()); // no refusal
            assertThat(rack.getDevices()).extracting(RackDevice::getTypeId).containsExactly("reflex", "lint");
        } finally {
            rack.shutdown();
        }
    }

    @Test
    @DisplayName("a clean rack follows a pulled patch; unsaved work stays and locks Save until Load Patch")
    void foreignChangeReloadsACleanRackAndLocksADirtyOne(@TempDir Path tmp) throws Exception {
        Path proj = Files.createDirectory(tmp.resolve("proj"));
        Path patch = proj.resolve(RackIO.DEFAULT_FILENAME);
        PatchNeverOverwrittenTest.JSONPatch.write(patch, "reflex");
        RackService service = new RackService();
        Rack rack = service.getRack();
        try {
            rack.setProjectDir(proj.toFile());
            service.awaitPatchIdle();

            PatchNeverOverwrittenTest.JSONPatch.write(patch, "lint");
            service.tickPatchLock();
            assertThat(rack.getDevices()).as("nothing unsaved: the file wins")
                    .extracting(RackDevice::getTypeId).containsExactly("lint");
            assertThat(service.saveRefusal(patch.toFile())).isNull();

            java.awt.EventQueue.invokeAndWait(() -> rack.addDevice(DeviceType.TEST.create()));
            Files.writeString(patch, "{\"version\":1,\"devices\":[{\"type\":\"format\",\"state\":{}}],\"cables\":[]}");
            service.tickPatchLock();
            assertThat(rack.getDevices()).as("the unsaved rack stays on screen")
                    .extracting(RackDevice::getTypeId).containsExactly("lint", "test");
            assertThat(service.saveRefusal(patch.toFile())).contains("changed on disk");
        } finally {
            rack.shutdown();
        }
    }

    @Test
    @DisplayName("a pulled file that is no patch to this version leaves the rack on screen whole, and is not written over")
    void anotherShapeLeavesTheRackAlone(@TempDir Path tmp) throws Exception {
        Path proj = Files.createDirectory(tmp.resolve("proj"));
        Path patch = proj.resolve(RackIO.DEFAULT_FILENAME);
        PatchNeverOverwrittenTest.JSONPatch.write(patch, "reflex");
        RackService service = new RackService();
        Rack rack = service.getRack();
        java.util.List<String> said = new java.util.concurrent.CopyOnWriteArrayList<>();
        SpokenRefusal.heard = said::add;
        try {
            rack.setProjectDir(proj.toFile());
            service.awaitPatchIdle();
            for (String pulled : new String[]{"{\"version\": 2, \"devices\": [\"names\"]}",
                "{\"version\": 1, \"devices\": [{\"type\": \"lint\"}, \"names\"]}",
                "{\"version\": 1, \"devices\": [{\"type\": \"lint\", \"state\": {\"mode\": [1]}}]}"}) {
                Files.writeString(patch, pulled);
                service.tickPatchLock();
                java.awt.EventQueue.invokeAndWait(() -> { });
                assertThat(rack.getDevices()).as("not emptied, and not half of the pulled one").singleElement()
                        .satisfies(d -> assertThat(d.getTypeId()).isEqualTo("reflex"));
                assertThat(said).last().asString().contains("on screen stays")
                        .contains(pulled.contains("\"version\": 2") ? "a newer NMOX Studio saved it" : "could not be read");
                assertThat(service.saveRefusal(patch.toFile())).isNotNull();
                assertThat(Files.readString(patch)).isEqualTo(pulled);
            }
        } finally {
            SpokenRefusal.resetHeard();
            rack.shutdown();
        }
    }

    @Test
    @DisplayName("a patch from a newer NMOX Studio is shown, and never written over")
    void newerFormatIsReadOnly(@TempDir Path tmp) throws Exception {
        Path proj = Files.createDirectory(tmp.resolve("proj"));
        Path patch = proj.resolve(RackIO.DEFAULT_FILENAME);
        Files.writeString(patch, "{\"version\":" + (RackIO.FORMAT + 1)
                + ",\"devices\":[{\"type\":\"reflex\",\"state\":{},\"laterField\":1}],\"cables\":[]}");
        RackService service = new RackService();
        Rack rack = service.getRack();
        try {
            rack.setProjectDir(proj.toFile());
            service.awaitPatchIdle();
            assertThat(rack.getDevices()).extracting(RackDevice::getTypeId).containsExactly("reflex");
            assertThat(service.saveRefusal(patch.toFile())).contains("newer NMOX Studio");
        } finally {
            rack.shutdown();
        }
    }
}
