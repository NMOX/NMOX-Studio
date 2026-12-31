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
import org.nmox.studio.core.trust.TrustRule;
import org.nmox.studio.core.trust.TrustRuleFixtures;
import org.nmox.studio.rack.model.Port;
import org.nmox.studio.rack.model.Rack;
import org.nmox.studio.rack.model.RackDevice;
import org.nmox.studio.rack.model.RackIO;
import org.nmox.studio.rack.model.Signal;
import org.nmox.studio.rack.model.SignalType;
import org.openide.util.NbPreferences;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * A rack kept in the home folder or the default workspace, where nobody
 * is ever asked about trust (3.17.0): in the form the person last saved
 * it with Save Patch it opens as they saved it, switches included; in any
 * other form it opens switched off, and they are told what happened and
 * the one thing to do, in a notice that stays, once per file.
 *
 * <p>The first cut of 3.17.0 opened every rack in those two folders
 * switched off at every launch, the person's own included, and said the
 * file "was not saved by this copy of NMOX Studio": false, and blaming,
 * for a rack they had made in 3.14. Also here: what the status line says
 * where cables carry nothing in a folder nobody trusted.
 *
 * <p>Every sentence is heard as it is said, not read back off the status
 * line, which is one line for the whole JVM.
 */
class OwnRackOpensAsSavedTest {

    private static final String CABLED =
            "{\"version\":1,\"devices\":["
            + "{\"type\":\"tempo\",\"state\":{\"rate\":\"0\",\"running\":\"false\"}},"
            + "{\"type\":\"http\",\"state\":{\"method\":\"0\",\"url\":\"http://127.0.0.1:9/never\"}}],"
            + "\"cables\":[{\"fromDevice\":0,\"fromPort\":\"tick\",\"toDevice\":1,\"toPort\":\"send\"}]}";

    private static final String CABLED_AND_RUNNING = CABLED.replace("\"running\":\"false\"", "\"running\":\"true\"");

    private static final String OPENED_OFF = "This rack opened with everything switched off, and its cables carry"
            + " nothing yet. Switch on what you want, then press Save Patch.";

    private static final String CABLES_OFF = "The cables in this rack carry nothing yet. Press Save Patch and they will.";

    @TempDir
    Path tmp;

    private final List<Rack> racks = new ArrayList<>();
    private final List<String> said = new CopyOnWriteArrayList<>();
    private final List<String[]> notices = new CopyOnWriteArrayList<>();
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
        // The suite trusts the temp folder before each test, and every rack an earlier test
        // left behind answers that yes on the patch lane: "This folder is trusted now" was
        // said into the list below once in twenty runs. Let them finish first.
        new RackService().awaitPatchIdle();
        WorkspaceTrust.clearForTest();
        TrustNotices.forgetForTest();
        RackTrustNotice.forgetForTest();
        OwnFolderNotices.forgetForTest();
        OwnFolderNotices.out = (title, detail) -> notices.add(new String[] {title, detail});
        SpokenRefusal.heard = said::add;
    }

    @AfterEach
    void restore() {
        for (Rack rack : racks) {
            rack.shutdown();
        }
        // what this test recorded about its own throwaway home is not this machine's to keep
        NbPreferences.forModule(RackService.class).remove(RackService.ownPatchKey(patch));
        OwnFolderNotices.resetOut();
        OwnFolderNotices.forgetForTest();
        SpokenRefusal.resetHeard();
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
        flushEdt();
        return rack;
    }

    private static void flushEdt() throws Exception {
        java.awt.EventQueue.invokeAndWait(() -> {
        });
    }

    private static JSONObject snapshot(Rack rack) throws Exception {
        JSONObject[] out = new JSONObject[1];
        java.awt.EventQueue.invokeAndWait(() -> out[0] = RackIO.toJson(rack));
        return out[0];
    }

    /** Whether the rack's TEMPO, its first device, is switched on. */
    private static boolean tempoRuns(Rack rack) throws Exception {
        return "true".equals(snapshot(rack).getJSONArray(RackIO.DEVICES).getJSONObject(0)
                .getJSONObject(RackIO.STATE).optString("running"));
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

    // ---- as saved ----

    @Test
    @DisplayName("the rack the person saved in their home folder opens as they saved it at the next launch: its TEMPO running, its cables carrying, and nothing said")
    void theSavedRackOpensAsSaved() throws Exception {
        RackService first = new RackService();
        aimedAt(first, home);
        first.writePatch(patch, new JSONObject(CABLED_AND_RUNNING), first.foreignReads());
        said.clear();

        Rack next = aimedAt(new RackService(), home);

        assertThat(tempoRuns(next)).as("their own switch, as they left it: 3.14 did this, and the first cut of 3.15 did not")
                .isTrue();
        assertThat(next.cablesCarry()).isTrue();
        assertThat(said).as("nothing was held back, so nothing is said").isEmpty();
        assertThat(notices).isEmpty();
    }

    @Test
    @DisplayName("the same in the default workspace, ~/NMOX, saved on a new install where the rack has been there since launch and no file was ever read")
    void theDefaultWorkspaceToo() throws Exception {
        Path workspace = Files.createDirectory(home.resolve(TrustRule.DEFAULT_WORKSPACE));
        Path elsewhere = Files.createDirectory(tmp.resolve("elsewhere"));
        File there = workspace.resolve(RackIO.DEFAULT_FILENAME).toFile();
        try {
            // a launch that ends at the default workspace: the rack is there by construction, and nothing is watched
            RackService first = new RackService();
            Rack fresh = first.getRack();
            racks.add(fresh);
            assertThat(fresh.getProjectDir()).as("the fixture").isEqualTo(workspace.toFile());
            first.writePatch(there, new JSONObject(CABLED_AND_RUNNING), first.foreignReads());
            assertThat(fresh.cablesCarry()).isTrue();

            // Load Patch on that same launch: their own file, as they saved it
            loadPatch(first, fresh, there);
            assertThat(fresh.cablesCarry()).as("the first cut called this a file from somewhere else").isTrue();
            assertThat(said).isEmpty();

            // and a later session that comes back to the workspace from another folder
            RackService later = new RackService();
            aimedAt(later, elsewhere);
            Rack next = aimedAt(later, workspace);
            assertThat(tempoRuns(next)).isTrue();
            assertThat(next.cablesCarry()).isTrue();
            assertThat(notices).isEmpty();
        } finally {
            NbPreferences.forModule(RackService.class).remove(RackService.ownPatchKey(there));
        }
    }

    @Test
    @DisplayName("Save Patch makes it so at once: the cables of the rack on screen carry from that moment")
    void saveMakesItSoAtOnce() throws Exception {
        Files.writeString(patch.toPath(), CABLED, StandardCharsets.UTF_8);
        RackService service = new RackService();
        Rack rack = aimedAt(service, home);
        assertThat(rack.cablesCarry()).isFalse();

        service.writePatch(patch, snapshot(rack), service.foreignReads());

        assertThat(rack.cablesCarry()).isTrue();
    }

    // ---- switched off, and said ----

    @Test
    @DisplayName("a rack file there that was not saved here (kept from 3.14, or brought by an archive): everything off, one sentence on the status line, and a notice that names Save Patch")
    void aRackNotSavedHereOpensOff() throws Exception {
        Files.writeString(patch.toPath(), CABLED_AND_RUNNING, StandardCharsets.UTF_8);

        Rack rack = aimedAt(new RackService(), home);

        assertThat(rack.getCables()).as("the fixture: the file's cable mounted").hasSize(1);
        assertThat(tempoRuns(rack)).isFalse();
        assertThat(rack.cablesCarry()).isFalse();
        assertThat(said).containsExactly(OPENED_OFF);
        assertThat(notices).hasSize(1);
        assertThat(notices.get(0)[0]).isEqualTo("This rack opened with everything switched off");
        assertThat(notices.get(0)[1]).isEqualTo("The rack in " + home + " opened with nothing started, and its cables carry"
                + " nothing yet. A rack kept in your home folder or in your NMOX folder starts by itself only when its file"
                + " is as you last saved it here with Save Patch. This file was changed since then, or was saved by an earlier"
                + " version of NMOX Studio, which kept no note of it. Switch on what you want, then press Save Patch on the rack\u2019s toolbar."
                + " Switches that were on in the file: 1.");
        assertThat(String.join(" ", notices.get(0)) + said).as("for a stranger")
                .doesNotContainIgnoringCase("vouch").doesNotContainIgnoringCase("at rest")
                .doesNotContainIgnoringCase("grant").doesNotContain("this copy");
    }

    @Test
    @DisplayName("the first rack of a run looks for an old yes on the home folder, and it is said once")
    void anOldYesIsLookedForAtStart() throws Exception {
        TrustRuleFixtures.asAnOlderVersionStored(home.toFile());

        aimedAt(new RackService(), home);
        OwnFolderNotices.awaitStart();
        assertThat(notices).hasSize(1);
        assertThat(notices.get(0)[0]).isEqualTo("A folder that holds your projects is no longer trusted as a whole");

        aimedAt(new RackService(), home);
        OwnFolderNotices.awaitStart();
        assertThat(notices).as("once per run").hasSize(1);
    }

    @Test
    @DisplayName("M13: a file with no record is not the person's, whatever it holds: an empty rack file there with cables added by hand still carries nothing until saved")
    void noRecordIsNotSaved() throws Exception {
        Files.writeString(patch.toPath(), CABLED, StandardCharsets.UTF_8);
        assertThat(NbPreferences.forModule(RackService.class).get(RackService.ownPatchKey(patch), null))
                .as("the fixture: nothing was ever recorded for this file").isNull();

        Rack rack = aimedAt(new RackService(), home);

        assertThat(rack.cablesCarry()).isFalse();
        assertThat(said).as("no switch was on: the sentence is still said, for the cables").containsExactly(OPENED_OFF);
        assertThat(notices).hasSize(1);
        assertThat(notices.get(0)[1]).doesNotContain("Switches that were on");
    }

    @Test
    @DisplayName("the notice is shown once per file in a session; the status line says the short sentence at every open")
    void theNoticeIsOncePerFile() throws Exception {
        Files.writeString(patch.toPath(), CABLED_AND_RUNNING, StandardCharsets.UTF_8);
        Path workspace = Files.createDirectory(home.resolve(TrustRule.DEFAULT_WORKSPACE));
        Files.writeString(workspace.resolve(RackIO.DEFAULT_FILENAME), CABLED_AND_RUNNING, StandardCharsets.UTF_8);

        aimedAt(new RackService(), home);
        aimedAt(new RackService(), home);
        assertThat(notices).as("the same file, opened twice").hasSize(1);
        assertThat(said).containsExactly(OPENED_OFF, OPENED_OFF);
        said.clear();

        RackService other = new RackService();
        aimedAt(other, home); // a rack is at the default workspace by construction: aim away, and back
        assertThat(notices).hasSize(1);
        aimedAt(other, workspace);
        assertThat(notices).as("another file").hasSize(2);
        assertThat(notices.get(1)[1]).contains(workspace.toString());
    }

    @Test
    @DisplayName("M18: the saved rack, changed on disk by something else while it is open: it is read again switched off, its cables carry nothing, and it is said")
    void changedOnDiskWhileOpen() throws Exception {
        RackService first = new RackService();
        aimedAt(first, home);
        first.writePatch(patch, new JSONObject(CABLED_AND_RUNNING), first.foreignReads());
        RackService service = new RackService();
        Rack rack = aimedAt(service, home);
        assertThat(tempoRuns(rack)).as("the fixture: the person's own rack, running").isTrue();
        assertThat(rack.cablesCarry()).isTrue();
        said.clear();

        // somebody else's hand: another address at the end of the cable
        Files.writeString(patch.toPath(), CABLED_AND_RUNNING.replace("127.0.0.1:9", "127.0.0.1:10"), StandardCharsets.UTF_8);
        assertThat(patch.setLastModified(System.currentTimeMillis() + 5_000)).isTrue();
        service.tickPatchLock();
        service.awaitPatchIdle();
        flushEdt();

        assertThat(snapshot(rack).toString()).as("the fixture: the file was read again").contains("127.0.0.1:10");
        assertThat(tempoRuns(rack)).as("what was running was stopped with the rack it belonged to").isFalse();
        assertThat(rack.cablesCarry()).as("not what the person saved").isFalse();
        assertThat(said).contains(OPENED_OFF);
        assertThat(notices).hasSize(1);

        service.writePatch(patch, snapshot(rack), service.foreignReads());
        assertThat(rack.cablesCarry()).as("saved: theirs again").isTrue();
    }

    @Test
    @DisplayName("a rack file changed between two sessions is not the one that was saved: the next launch opens it switched off")
    void changedBetweenSessions() throws Exception {
        RackService first = new RackService();
        aimedAt(first, home);
        first.writePatch(patch, new JSONObject(CABLED_AND_RUNNING), first.foreignReads());
        Files.writeString(patch.toPath(), Files.readString(patch.toPath()).replace("127.0.0.1:9", "127.0.0.1:10"),
                StandardCharsets.UTF_8);

        Rack later = aimedAt(new RackService(), home);

        assertThat(tempoRuns(later)).isFalse();
        assertThat(later.cablesCarry()).isFalse();
    }

    @Test
    @DisplayName("the same rack written another way (keys in another order, 1.0 for 1) is the same rack; one value changed is not")
    void theFingerprintIsOfTheRack() {
        String one = RackService.fingerprint(new JSONObject("{\"a\":1,\"b\":[true,null,\"x\"],\"c\":{\"d\":2.50}}"));

        assertThat(RackService.fingerprint(new JSONObject("{\"c\":{\"d\":2.5},\"b\":[true,null,\"x\"],\"a\":1.0}")))
                .isEqualTo(one);
        assertThat(RackService.fingerprint(new JSONObject("{\"a\":1,\"b\":[true,null,\"y\"],\"c\":{\"d\":2.5}}")))
                .isNotEqualTo(one);
        assertThat(RackService.fingerprint(new JSONObject("{\"a\":\"1\",\"b\":[true,null,\"x\"],\"c\":{\"d\":2.5}}")))
                .as("the text 1 is not the number 1").isNotEqualTo(one);
        assertThat(RackService.fingerprint(new JSONObject("{\"a\":1,\"b\":[null,true,\"x\"],\"c\":{\"d\":2.5}}")))
                .as("a list's order is the rack's").isNotEqualTo(one);
        assertThat(RackService.fingerprint(new JSONObject("{\"a\":1,\"b\":[true,null,\"x\"],\"c\":{\"e\":2.5}}")))
                .isNotEqualTo(one);
    }

    // ---- Load Patch ----

    @Test
    @DisplayName("Load Patch reads and does not make a file the person's: the unsaved file still carries nothing after it, the saved one carries, and a rack file from elsewhere carries nothing until it is saved here")
    void loadPatchReadsOnly() throws Exception {
        Files.writeString(patch.toPath(), CABLED, StandardCharsets.UTF_8);
        RackService service = new RackService();
        Rack rack = aimedAt(service, home);
        said.clear();

        loadPatch(service, rack, patch);
        assertThat(rack.cablesCarry()).as("read again by the person's own gesture: still a file nobody saved here").isFalse();
        assertThat(said).containsExactly(CABLES_OFF);

        service.writePatch(patch, snapshot(rack), service.foreignReads());
        loadPatch(service, rack, patch);
        assertThat(rack.cablesCarry()).as("the file as saved here").isTrue();

        File elsewhere = tmp.resolve("downloaded.nmoxrack.json").toFile();
        Files.writeString(elsewhere.toPath(), CABLED.replace("127.0.0.1:9", "127.0.0.1:10"), StandardCharsets.UTF_8);
        said.clear();
        loadPatch(service, rack, elsewhere);
        assertThat(rack.cablesCarry()).as("another file's rack is on screen, in a folder nobody is asked about").isFalse();
        assertThat(said).containsExactly(CABLES_OFF);

        service.writePatch(patch, snapshot(rack), service.foreignReads());
        assertThat(rack.cablesCarry()).as("saved here: the person's").isTrue();
    }

    @Test
    @DisplayName("a rack kept in ~/NMOX from 3.16: the launch ends there and reads nothing, Load Patch shows it, and the Save Patch its sentence asks for works and wakes its cables")
    void aRackFromAnEarlierVersionInTheDefaultWorkspace() throws Exception {
        Path workspace = Files.createDirectory(home.resolve(TrustRule.DEFAULT_WORKSPACE));
        File there = workspace.resolve(RackIO.DEFAULT_FILENAME).toFile();
        Files.writeString(there.toPath(), CABLED, StandardCharsets.UTF_8);
        try {
            RackService service = new RackService();
            Rack rack = service.getRack();
            racks.add(rack);
            assertThat(rack.getProjectDir()).as("the fixture: the launch ended at the default workspace").isEqualTo(workspace.toFile());
            assertThat(rack.getCables()).as("the fixture: and read nothing").isEmpty();

            loadPatch(service, rack, there);
            assertThat(rack.getCables()).hasSize(1);
            assertThat(rack.cablesCarry()).isFalse();
            assertThat(said).as("the one thing to press, by name").containsExactly(CABLES_OFF);
            assertThat(CABLES_OFF).contains("Save Patch");

            assertThat(service.saveRefusal(there)).isNull();
            service.writePatch(there, snapshot(rack), service.foreignReads());
            assertThat(rack.cablesCarry()).as("the press they were told about is the only one").isTrue();

            // adopted means watched: somebody else's change afterwards reaches the rack
            Files.writeString(there.toPath(), CABLED.replace("127.0.0.1:9", "127.0.0.1:10"), StandardCharsets.UTF_8);
            assertThat(there.setLastModified(System.currentTimeMillis() + 5_000)).isTrue();
            service.tickPatchLock();
            service.awaitPatchIdle();
            flushEdt();
            assertThat(snapshot(rack).toString()).contains("127.0.0.1:10");
            assertThat(rack.cablesCarry()).isFalse();
        } finally {
            NbPreferences.forModule(RackService.class).remove(RackService.ownPatchKey(there));
        }
    }

    @Test
    @DisplayName("Load Patch of another folder's file adopts nothing: the aimed folder's own unread file is still not written over")
    void anotherFileIsNotAdopted() throws Exception {
        Path workspace = Files.createDirectory(home.resolve(TrustRule.DEFAULT_WORKSPACE));
        File there = workspace.resolve(RackIO.DEFAULT_FILENAME).toFile();
        Files.writeString(there.toPath(), CABLED, StandardCharsets.UTF_8);
        RackService service = new RackService();
        Rack rack = service.getRack();
        racks.add(rack);
        File elsewhere = tmp.resolve("downloaded.nmoxrack.json").toFile();
        Files.writeString(elsewhere.toPath(), CABLED_AND_RUNNING, StandardCharsets.UTF_8);

        loadPatch(service, rack, elsewhere);

        assertThat(rack.cablesCarry()).isFalse();
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> service.writePatch(there, snapshot(rack), service.foreignReads()))
                .isInstanceOf(RackService.PatchWriteRefusedException.class);
        assertThat(Files.readString(there.toPath())).isEqualTo(CABLED);
        assertThat(Files.readString(elsewhere.toPath())).isEqualTo(CABLED_AND_RUNNING);
    }

    /** Load Patch as the rack window does it: read, mount on the event thread, tell the service. */
    private static void loadPatch(RackService service, Rack rack, File file) throws Exception {
        long[] stamp = RackService.stampBeforeRead(file);
        JSONObject doc = RackIO.readDocument(file);
        java.awt.EventQueue.invokeAndWait(() -> service.patchLoaded(file, doc, RackIO.fromJson(rack, doc), stamp));
        service.awaitPatchIdle();
        flushEdt();
    }

    // ---- the starter rack, and a folder nobody trusted ----

    @Test
    @DisplayName("the home folder with no rack file gets the IDE's own starter rack, whose cables carry, and nothing is said")
    void theStarterRackIsTheIdesOwn() throws Exception {
        Rack rack = aimedAt(new RackService(), home);

        assertThat(rack.cablesCarry()).isTrue();
        assertThat(said).isEmpty();
        assertThat(notices).isEmpty();
    }

    @Test
    @DisplayName("a folder nobody trusted, a rack with cables and no switch on: the status line says the cables carry nothing until the folder is trusted")
    void anUntrustedFoldersCablesAreSaid() throws Exception {
        Path clone = Files.createDirectories(home.resolve("work/clone"));
        Files.writeString(clone.resolve(RackIO.DEFAULT_FILENAME), CABLED, StandardCharsets.UTF_8);

        Rack rack = aimedAt(new RackService(), clone);

        assertThat(rack.cablesCarry()).isFalse();
        assertThat(said).containsExactly("clone: this folder is not trusted yet, so the cables in its rack carry"
                + " nothing until it is.");
        assertThat(notices).as("the notice about Save Patch is for the two folders nobody is asked about").isEmpty();
    }

    @Test
    @DisplayName("with a switch left off the one sentence covers both, in a folder nobody trusted")
    void anUntrustedFoldersSwitchesAndCables() throws Exception {
        Path clone = Files.createDirectories(home.resolve("work/clone"));
        Files.writeString(clone.resolve(RackIO.DEFAULT_FILENAME), CABLED_AND_RUNNING, StandardCharsets.UTF_8);

        aimedAt(new RackService(), clone);

        assertThat(said).containsExactly(".nmoxrack.json: this folder is not trusted yet. Nothing in its rack was"
                + " started, and its cables carry nothing until the folder is trusted. Switches left off: 1.");
    }

    @Test
    @DisplayName("a cable patched by hand in a folder nobody trusted: the first signal that does not travel is said, and a yes makes the cable carry")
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
        flushEdt();

        assertThat(hears.heard).isEmpty();
        assertThat(said).containsExactly("plain: this folder is not trusted yet, so the cables in its rack carry"
                + " nothing until it is.");

        WorkspaceTrust.trust(plain.toFile());
        Thread.sleep(200);
        pulse.tick();
        rack.awaitRouterIdle();
        assertThat(hears.heard).as("trusted: the same cable carries").hasSize(1);
    }
}
