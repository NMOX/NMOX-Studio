package org.nmox.studio.rack.model;

import java.awt.Color;
import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.DisabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.api.io.TempDir;
import org.nmox.studio.rack.service.WorkspaceTrust;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The engine's own spawn door asks Workspace Trust, so no device can reach
 * a process without the question (3.15.0).
 *
 * <p>The spawn ledger called {@code RackDevice.exec} GATED-BY-CALLER:
 * "reachable only through CommandDevice.launch, whose trustCheck gates
 * before exec". PREFLIGHT, the REPL's INSTALL and the git device's
 * {@code git add -A} reached it without launch, and nothing asked. A gate
 * that depends on every caller remembering it is a list somebody keeps.
 */
class ExecAsksTrustTest {

    @TempDir
    Path tmp;

    private final List<Runnable> lane = new CopyOnWriteArrayList<>();
    private final List<File> asked = new ArrayList<>();
    private Rack rack;

    private String homeBefore;
    private Path home;

    @BeforeEach
    void seams() throws Exception {
        homeBefore = System.getProperty("user.home");
        home = Files.createDirectory(tmp.resolve("home"));
        System.setProperty("user.home", home.toString());
        WorkspaceTrust.clearForTest();
        RackDevice.execLane = lane::add;
    }

    @AfterEach
    void restore() {
        if (rack != null) {
            rack.shutdown();
        }
        for (Runnable start : lane) {
            start.run(); // cancelled by the shutdown: each reports its exit and starts nothing
        }
        RackDevice.resetExecLane();
        RackDevice.resetTrustQuestion();
        WorkspaceTrust.clearForTest();
        System.setProperty("user.home", homeBefore);
    }

    private static final class Bare extends RackDevice {

        Bare() {
            super("test.bare", "BARE", "", Color.GRAY, 1);
        }

        void run(File dir, List<String> lines, int[] exit) {
            exec(List.of("echo", "must-not-run"), Map.of(), dir, lines::add, code -> exit[0] = code);
        }

        void print(File dir, List<String> lines, CountDownLatch done) {
            exec(List.of("sh", "-c", "echo \"MARK=$MARK OVR=$OVR\""), Map.of(), dir, lines::add, code -> done.countDown());
        }

        boolean running() {
            return isProcessRunning();
        }
    }

    private Bare mounted(Path project) {
        rack = new Rack();
        rack.setProjectDir(project.toFile());
        Bare device = new Bare();
        rack.addDevice(device);
        return device;
    }

    private void keepSafe() {
        RackDevice.trustQuestion = folder -> {
            asked.add(folder);
            return false;
        };
    }

    @Test
    @DisplayName("a refused exec spawns nothing, reads nothing, says why down its own line, and still reports an exit")
    void aRefusedExecNeverReachesTheLane() throws Exception {
        Path project = Files.createDirectory(tmp.resolve("clone"));
        Bare device = mounted(project);
        keepSafe();
        List<String> lines = new ArrayList<>();
        int[] exit = {Integer.MIN_VALUE};

        device.run(project.toFile(), lines, exit);

        assertThat(asked).containsExactly(project.toFile());
        assertThat(lane).as("the lane loads the folder's .env and forks: neither happened").isEmpty();
        assertThat(device.running()).isFalse();
        assertThat(lines).containsExactly(RackDevice.UNTRUSTED);
        assertThat(exit[0]).as("a caller awaiting completion still hears").isEqualTo(-1);
    }

    @Test
    @DisplayName("a refused exec leaves the run already in flight alone")
    void aRefusalDoesNotStopWhatRuns() throws Exception {
        Path project = Files.createDirectory(tmp.resolve("mine"));
        Bare device = mounted(project);
        RackDevice.trustQuestion = folder -> true;
        device.run(project.toFile(), new ArrayList<>(), new int[1]);
        assertThat(device.running()).isTrue();

        RackDevice.trustQuestion = folder -> false;
        device.run(project.toFile(), new ArrayList<>(), new int[1]);

        assertThat(device.running()).as("the first run still owns the device").isTrue();
        assertThat(lane).hasSize(1);
    }

    @Test
    @DisplayName("the folder asked about is the aimed project for a launch inside it, and the working folder itself outside it")
    void theQuestionNamesTheRightFolder() throws Exception {
        Path project = Files.createDirectory(tmp.resolve("clone"));
        Path inside = Files.createDirectories(project.resolve("packages/app"));
        Path sibling = Files.createDirectory(tmp.resolve("clone-other"));
        Bare device = mounted(project);
        keepSafe();

        device.run(inside.toFile(), new ArrayList<>(), new int[1]);
        device.run(sibling.toFile(), new ArrayList<>(), new int[1]);

        assertThat(asked).as("a subfolder asks about the project the person was shown; a sibling whose name "
                + "merely starts the same is another folder").containsExactly(project.toFile(), sibling.toFile());
    }

    @Test
    @DisplayName("the home folder itself is not asked about, and its pass reaches no folder beneath it")
    void homeIsNotAskedAbout() throws Exception {
        Path clone = Files.createDirectory(home.resolve("clone"));
        keepSafe();
        Bare atHome = mounted(home);

        atHome.run(home.toFile(), new ArrayList<>(), new int[1]);
        assertThat(asked).as("no 'trust your whole home folder?'").isEmpty();
        assertThat(lane).as("and the REPL with no project open still starts").hasSize(1);

        atHome.run(clone.toFile(), new ArrayList<>(), new int[1]);
        assertThat(asked).as("a rack aimed at home that starts something in a folder beneath it asks "
                + "about that folder, never about home").containsExactly(clone.toFile());
        assertThat(lane).hasSize(1);
    }

    @Test
    @DisplayName("the default workspace itself is not asked about either; a folder above home is, and so is everything when there is no usable home")
    void exactlyTheTwoOwnFolders() throws Exception {
        Path workspace = Files.createDirectory(home.resolve("NMOX"));
        keepSafe();
        Bare device = mounted(workspace);

        device.run(workspace.toFile(), new ArrayList<>(), new int[1]);
        assertThat(asked).isEmpty();
        assertThat(lane).hasSize(1);

        device.run(tmp.toFile(), new ArrayList<>(), new int[1]);
        assertThat(asked).as("the folder that HOLDS home is somebody else's to fill").containsExactly(tmp.toFile());

        asked.clear();
        System.setProperty("user.home", "?");
        device.run(home.toFile(), new ArrayList<>(), new int[1]);
        device.run(new File("?").getAbsoluteFile(), new ArrayList<>(), new int[1]);
        assertThat(asked).as("a JVM that found no home has no folder to exempt, least of all one named ? "
                + "in the launch folder").containsExactly(home.toFile(), new File("?").getAbsoluteFile());
        assertThat(lane).hasSize(1);
    }

    @Test
    @DisplayName("a trusted folder's exec reaches the lane as before")
    void aTrustedExecRuns() throws Exception {
        Path project = Files.createDirectory(tmp.resolve("mine"));
        Bare device = mounted(project);
        RackDevice.trustQuestion = folder -> true;

        device.run(project.toFile(), new ArrayList<>(), new int[1]);

        assertThat(lane).hasSize(1);
        assertThat(device.running()).isTrue();
    }

    @Test
    @DisabledOnOs(OS.WINDOWS)
    @DisplayName("an untrusted aimed folder's .env and its rack's variables never reach a process decided about another folder")
    void anUntrustedFoldersEnvIsNeverLoaded() throws Exception {
        RackDevice.resetExecLane(); // real processes: the environment is what is being read
        Path evil = Files.createDirectory(tmp.resolve("evil"));
        Files.writeString(evil.resolve(".env"), "MARK=from-evil\n");
        Path other = Files.createDirectory(tmp.resolve("other"));
        Bare device = mounted(evil);
        rack.putEnv("OVR", "from-the-rack");
        RackDevice.trustQuestion = folder -> {
            asked.add(folder);
            return folder.equals(other.toFile());
        };

        List<String> lines = new CopyOnWriteArrayList<>();
        CountDownLatch done = new CountDownLatch(1);
        device.print(other.toFile(), lines, done);
        assertThat(done.await(20, TimeUnit.SECONDS)).isTrue();
        assertThat(asked).as("the question was about the folder the process starts in").containsExactly(other.toFile());
        assertThat(lines).as("the aimed folder was never decided: its .env and its saved rack's variables stay out")
                .containsExactly("MARK= OVR=");

        // the control: decided about the aimed folder itself, both arrive
        RackDevice.trustQuestion = folder -> true;
        List<String> own = new CopyOnWriteArrayList<>();
        CountDownLatch ownDone = new CountDownLatch(1);
        device.print(evil.toFile(), own, ownDone);
        assertThat(ownDone.await(20, TimeUnit.SECONDS)).isTrue();
        assertThat(own).containsExactly("MARK=from-evil OVR=from-the-rack");

        // and trusted in the store, the aimed folder's environment reaches a start elsewhere, as it always did
        WorkspaceTrust.trust(evil.toFile());
        List<String> trusted = new CopyOnWriteArrayList<>();
        CountDownLatch trustedDone = new CountDownLatch(1);
        device.print(other.toFile(), trusted, trustedDone);
        assertThat(trustedDone.await(20, TimeUnit.SECONDS)).isTrue();
        assertThat(trusted).containsExactly("MARK=from-evil OVR=from-the-rack");
    }

    @Test
    @DisabledOnOs(OS.WINDOWS)
    @DisplayName("a rack aimed at the home folder: home's own .env reaches a start in a folder beneath it that was approved")
    void theHomeFoldersEnvIsThePersonsOwn() throws Exception {
        RackDevice.resetExecLane();
        Files.writeString(home.resolve(".env"), "MARK=from-home\n");
        Path clone = Files.createDirectory(home.resolve("clone"));
        Bare device = mounted(home);
        RackDevice.trustQuestion = folder -> {
            asked.add(folder);
            return true;
        };

        List<String> lines = new CopyOnWriteArrayList<>();
        CountDownLatch done = new CountDownLatch(1);
        device.print(clone.toFile(), lines, done);

        assertThat(done.await(20, TimeUnit.SECONDS)).isTrue();
        assertThat(asked).containsExactly(clone.toFile());
        assertThat(lines).containsExactly("MARK=from-home OVR=");
    }

    @Test
    @DisplayName("production's question is Workspace Trust's own: no for nothing, yes for a trusted folder, and the headless yes that grants nothing")
    void theDefaultIsWorkspaceTrust() throws Exception {
        RackDevice.resetTrustQuestion();
        File mine = Files.createDirectory(tmp.resolve("mine")).toFile();
        File stranger = Files.createDirectory(tmp.resolve("stranger")).toFile();
        WorkspaceTrust.trust(mine);

        assertThat(RackDevice.trustQuestion.test(null)).as("a constant yes would say yes").isFalse();
        assertThat(RackDevice.trustQuestion.test(mine)).as("a constant no would say no").isTrue();
        org.junit.jupiter.api.Assumptions.assumeTrue(java.awt.GraphicsEnvironment.isHeadless());
        assertThat(RackDevice.trustQuestion.test(stranger))
                .as("the QUESTION, not the store's answer: with nobody to ask it lets the run through").isTrue();
        assertThat(WorkspaceTrust.isTrusted(stranger)).as("and grants nothing").isFalse();
    }
}
