package org.nmox.studio.rack.service;

import java.awt.Color;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.CopyOnWriteArrayList;
import org.json.JSONObject;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.nmox.studio.rack.model.Port;
import org.nmox.studio.rack.model.Rack;
import org.nmox.studio.rack.model.RackDevice;
import org.nmox.studio.rack.model.RackIO;
import org.nmox.studio.rack.model.Signal;
import org.nmox.studio.rack.model.SignalType;
import org.openide.awt.StatusDisplayer;
import org.openide.util.NbPreferences;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Whose rack it is, where trust cannot say: the home folder and the
 * default workspace are never trusted, so there the cables carry for a
 * rack file this copy of the IDE wrote, and for no other (3.15.0).
 *
 * <p>Also what the status line says, once per aim, where cables are at
 * rest: in a folder nobody trusted, and in an own folder holding a rack
 * file somebody else put there.
 */
class OwnRackIsVouchedTest {

    private static final String CABLED =
            "{\"version\":1,\"devices\":["
            + "{\"type\":\"tempo\",\"state\":{\"rate\":\"0\",\"running\":\"false\"}},"
            + "{\"type\":\"http\",\"state\":{\"method\":\"0\",\"url\":\"http://127.0.0.1:9/never\"}}],"
            + "\"cables\":[{\"fromDevice\":0,\"fromPort\":\"tick\",\"toDevice\":1,\"toPort\":\"send\"}]}";

    private static final String CABLED_AND_RUNNING = CABLED.replace("\"running\":\"false\"", "\"running\":\"true\"");

    @TempDir
    Path tmp;

    private final List<Rack> racks = new ArrayList<>();
    private Locale localeBefore;
    private String homeBefore;
    private Path home;
    private File patch;

    @BeforeEach
    void aHomeOfOurOwn() throws Exception {
        localeBefore = Locale.getDefault();
        Locale.setDefault(Locale.ENGLISH);
        homeBefore = System.getProperty("user.home");
        home = Files.createDirectory(tmp.resolve("home"));
        System.setProperty("user.home", home.toString());
        patch = home.resolve(RackIO.DEFAULT_FILENAME).toFile();
        WorkspaceTrust.clearForTest();
        TrustNotices.forgetForTest();
        RackTrustNotice.forgetForTest();
    }

    @AfterEach
    void restore() {
        for (Rack rack : racks) {
            rack.shutdown();
        }
        // what this test recorded about its own throwaway home is not this machine's to keep
        NbPreferences.forModule(RackService.class).remove(RackService.ownPatchKey(patch));
        Locale.setDefault(localeBefore);
        System.setProperty("user.home", homeBefore);
        WorkspaceTrust.clearForTest();
        TrustNotices.forgetForTest();
        RackTrustNotice.forgetForTest();
    }

    /** A session of the IDE, aimed at {@code folder}. */
    private Rack aimedAt(RackService service, Path folder) throws Exception {
        Rack rack = service.getRack();
        racks.add(rack);
        rack.setProjectDir(folder.toFile());
        service.awaitPatchIdle();
        java.awt.EventQueue.invokeAndWait(() -> {
        });
        return rack;
    }

    private static String statusLine() {
        return StatusDisplayer.getDefault().getStatusText();
    }

    private static JSONObject snapshot(Rack rack) throws Exception {
        JSONObject[] out = new JSONObject[1];
        java.awt.EventQueue.invokeAndWait(() -> out[0] = RackIO.toJson(rack));
        return out[0];
    }

    private static final class Pulse extends RackDevice {

        Pulse() {
            super("test-pulse", "PULSE", "TEST", Color.GRAY, 1);
            addOutPort("tick", "TICK", SignalType.TRIGGER);
        }

        void tick() {
            emit("tick", Signal.trigger(true));
        }
    }

    private static final class Hears extends RackDevice {

        final List<String> heard = new CopyOnWriteArrayList<>();

        Hears() {
            super("test-hears", "HEARS", "TEST", Color.GRAY, 1);
            addInPort("in", "IN", SignalType.TRIGGER);
        }

        @Override
        public void receive(Port in, Signal signal) {
            heard.add(in.getId());
        }
    }

    @Test
    @DisplayName("a rack file in the home folder that this copy did not write: its cables are at rest, and the status line says so and says what wakes them")
    void aRackFileNobodySavedIsAtRest() throws Exception {
        Files.writeString(patch.toPath(), CABLED, StandardCharsets.UTF_8);

        Rack rack = aimedAt(new RackService(), home);

        assertThat(rack.getCables()).as("the fixture: the file's cable mounted").hasSize(1);
        assertThat(rack.cablesCarry()).isFalse();
        assertThat(statusLine()).isEqualTo(".nmoxrack.json was not saved by this copy of NMOX Studio, so the cables in its"
                + " rack carry nothing. Save the rack to wake them.");
    }

    @Test
    @DisplayName("Load Patch reads and does not vouch: the file nobody saved is still at rest after it, the saved one still carries, and a rack file from elsewhere rests until it is saved here")
    void loadPatchDoesNotVouch() throws Exception {
        Files.writeString(patch.toPath(), CABLED, StandardCharsets.UTF_8);
        RackService service = new RackService();
        Rack rack = aimedAt(service, home);

        SpokenRefusal.say("something said since the rack arrived"); // the arrival's own sentence would pass for this one
        loadPatch(service, rack, patch);
        assertThat(rack.cablesCarry()).as("read again by the person's own gesture: still a file somebody put there").isFalse();
        assertThat(statusLine()).isEqualTo(".nmoxrack.json was not saved by this copy of NMOX Studio, so the cables in its"
                + " rack carry nothing. Save the rack to wake them.");

        service.writePatch(patch, snapshot(rack));
        loadPatch(service, rack, patch);
        assertThat(rack.cablesCarry()).as("the file this copy wrote").isTrue();

        File elsewhere = tmp.resolve("downloaded.nmoxrack.json").toFile();
        Files.writeString(elsewhere.toPath(), CABLED.replace("127.0.0.1:9", "127.0.0.1:10"), StandardCharsets.UTF_8);
        SpokenRefusal.say("something said since");
        loadPatch(service, rack, elsewhere);
        assertThat(rack.cablesCarry()).as("another file's rack is on screen, in a folder nobody is asked about").isFalse();
        assertThat(statusLine()).isEqualTo(".nmoxrack.json was not saved by this copy of NMOX Studio, so the cables in its"
                + " rack carry nothing. Save the rack to wake them.");

        service.writePatch(patch, snapshot(rack));
        assertThat(rack.cablesCarry()).as("saved here: the person's").isTrue();
    }

    /** Load Patch as the rack window does it: read, mount on the event thread, tell the service. */
    private static void loadPatch(RackService service, Rack rack, File file) throws Exception {
        long[] stamp = RackService.stampBeforeRead(file);
        JSONObject doc = RackIO.readDocument(file);
        java.awt.EventQueue.invokeAndWait(() -> service.patchLoaded(file, RackIO.fromJson(rack, doc), stamp));
        service.awaitPatchIdle();
        java.awt.EventQueue.invokeAndWait(() -> {
        });
    }

    @Test
    @DisplayName("Save makes it the person's: the cables carry at once, and in the next session; a file changed by somebody else since is at rest again")
    void saveMakesItThePersons() throws Exception {
        Files.writeString(patch.toPath(), CABLED, StandardCharsets.UTF_8);
        RackService first = new RackService();
        Rack rack = aimedAt(first, home);
        assertThat(rack.cablesCarry()).isFalse();

        first.writePatch(patch, snapshot(rack));
        assertThat(rack.cablesCarry()).as("the person saved the rack on screen").isTrue();

        Rack next = aimedAt(new RackService(), home);
        assertThat(next.cablesCarry()).as("the file is the one this copy wrote").isTrue();

        Files.writeString(patch.toPath(), Files.readString(patch.toPath()).replace("127.0.0.1:9", "127.0.0.1:10"),
                StandardCharsets.UTF_8);
        Rack later = aimedAt(new RackService(), home);
        assertThat(later.cablesCarry()).as("another address at the end of the cable: not what the person saved").isFalse();
    }

    @Test
    @DisplayName("with switches left off as well, one status line says both: the second sentence does not replace the first")
    void bothAreSaidInOneLine() throws Exception {
        Files.writeString(patch.toPath(), CABLED_AND_RUNNING, StandardCharsets.UTF_8);

        aimedAt(new RackService(), home);

        assertThat(statusLine()).isEqualTo(".nmoxrack.json: nothing in this rack was started. Switches left off: 1."
                + " Press one to start it. .nmoxrack.json was not saved by this copy of NMOX Studio, so the cables in"
                + " its rack carry nothing. Save the rack to wake them.");
    }

    @Test
    @DisplayName("the person's own saved rack in the home folder still arrives with its switches off, and says to press one: nothing promises a question there")
    void anOwnRackArrivesAtRestAndSaysToPress() throws Exception {
        Files.writeString(patch.toPath(), CABLED, StandardCharsets.UTF_8);
        RackService first = new RackService();
        Rack rack = aimedAt(first, home);
        first.writePatch(patch, new JSONObject(CABLED_AND_RUNNING));

        Rack next = aimedAt(new RackService(), home);

        assertThat(next.cablesCarry()).isTrue();
        assertThat(statusLine()).isEqualTo(".nmoxrack.json: nothing in this rack was started. Switches left off: 1."
                + " Press one to start it.");
        assertThat(rack.cablesCarry()).isTrue();
    }

    @Test
    @DisplayName("the home folder with no rack file gets the IDE's own starter rack, whose cables carry")
    void theStarterRackIsTheIdesOwn() throws Exception {
        Rack rack = aimedAt(new RackService(), home);

        assertThat(rack.cablesCarry()).isTrue();
    }

    @Test
    @DisplayName("a folder nobody trusted, a rack with cables and no switch on: the status line says the cables are at rest until the folder is trusted")
    void anUntrustedFoldersCablesAreSaid() throws Exception {
        Path clone = Files.createDirectories(home.resolve("work/clone"));
        Files.writeString(clone.resolve(RackIO.DEFAULT_FILENAME), CABLED, StandardCharsets.UTF_8);

        Rack rack = aimedAt(new RackService(), clone);

        assertThat(rack.cablesCarry()).isFalse();
        assertThat(statusLine()).isEqualTo("clone: this folder is not trusted yet, so the cables in its rack carry"
                + " nothing until it is.");
    }

    @Test
    @DisplayName("with a switch left off the one sentence covers both, in a folder nobody trusted")
    void anUntrustedFoldersSwitchesAndCables() throws Exception {
        Path clone = Files.createDirectories(home.resolve("work/clone"));
        Files.writeString(clone.resolve(RackIO.DEFAULT_FILENAME), CABLED_AND_RUNNING, StandardCharsets.UTF_8);

        aimedAt(new RackService(), clone);

        assertThat(statusLine()).isEqualTo(".nmoxrack.json: this folder is not trusted yet. Nothing in its rack was"
                + " started, and its cables carry nothing until the folder is trusted. Switches left off: 1.");
    }

    @Test
    @DisplayName("a cable patched by hand in a folder nobody trusted: the first signal that does not travel is said, and a grant wakes the cable")
    void theFirstSignalThatDoesNotTravelIsSaid() throws Exception {
        Path plain = Files.createDirectories(home.resolve("work/plain"));
        Rack rack = aimedAt(new RackService(), plain);
        Pulse pulse = new Pulse();
        Hears hears = new Hears();
        rack.addDevice(pulse);
        rack.addDevice(hears);
        rack.connect(pulse.getPort("tick"), hears.getPort("in"));

        pulse.tick();
        rack.awaitRouterIdle();

        assertThat(hears.heard).isEmpty();
        assertThat(statusLine()).isEqualTo("plain: this folder is not trusted yet, so the cables in its rack carry"
                + " nothing until it is.");

        WorkspaceTrust.trust(plain.toFile());
        Thread.sleep(200);
        pulse.tick();
        rack.awaitRouterIdle();
        assertThat(hears.heard).as("trusted: the same cable carries").hasSize(1);
    }
}
