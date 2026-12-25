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
 * a process without the question (3.17.0).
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

        /** Any command, as a device a person dropped in would start it; returns its lines once it has exited. */
        List<String> start(File dir, String... command) throws InterruptedException {
            List<String> lines = new CopyOnWriteArrayList<>();
            CountDownLatch done = new CountDownLatch(1);
            exec(List.of(command), Map.of(), dir, lines::add, code -> {
                lines.add("exit=" + code);
                done.countDown();
            });
            assertThat(done.await(30, TimeUnit.SECONDS)).as("the process exited").isTrue();
            return lines;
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

    /** The person presses Trust: the answer is yes and the grant is stored, as the dialog stores it. */
    private void trusts() {
        RackDevice.trustQuestion = folder -> {
            asked.add(folder);
            WorkspaceTrust.trust(folder);
            return true;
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
    @DisplayName("the home folder itself is never asked about, and a device nobody measured starts nothing there")
    void homeIsNotAskedAbout() throws Exception {
        Path clone = Files.createDirectory(home.resolve("clone"));
        keepSafe();
        Bare atHome = mounted(home);
        List<String> lines = new ArrayList<>();

        atHome.run(home.toFile(), lines, new int[1]);
        assertThat(asked).as("no 'trust your whole home folder?'").isEmpty();
        assertThat(lane).as("and nothing starts: only a device on the measured list may").isEmpty();
        assertThat(lines).containsExactly(RackDevice.OPEN_A_PROJECT);

        atHome.run(clone.toFile(), new ArrayList<>(), new int[1]);
        assertThat(asked).as("a rack aimed at home that starts something in a folder beneath it asks "
                + "about that folder, never about home").containsExactly(clone.toFile());
        assertThat(lane).isEmpty();
    }

    @Test
    @DisplayName("the default workspace and a folder above home are never asked about either; with no usable home every folder is asked about")
    void exactlyTheTwoOwnFolders() throws Exception {
        Path workspace = Files.createDirectory(home.resolve("NMOX"));
        keepSafe();
        Bare device = mounted(workspace);
        List<String> lines = new ArrayList<>();

        device.run(workspace.toFile(), lines, new int[1]);
        device.run(tmp.toFile(), lines, new int[1]);
        assertThat(asked).as("a yes about the folder that HOLDS home would cover home").isEmpty();
        assertThat(lines).containsExactly(RackDevice.OPEN_A_PROJECT, RackDevice.OPEN_A_PROJECT);
        assertThat(lane).isEmpty();

        System.setProperty("user.home", "?");
        device.run(home.toFile(), new ArrayList<>(), new int[1]);
        if (System.getProperty("os.name").startsWith("Windows")) {
            assertThat(asked).as("and no folder can have that name there").containsExactly(home.toFile());
            return;
        }
        device.run(new File("?").getAbsoluteFile(), new ArrayList<>(), new int[1]);
        assertThat(asked).as("a JVM that found no home has no folder to set apart, least of all one named ? "
                + "in the launch folder").containsExactly(home.toFile(), new File("?").getAbsoluteFile());
        assertThat(lane).isEmpty();
    }

    @Test
    @DisplayName("p6: a yes an older version stored for the home folder is no longer used: nothing starts at home, a clone beneath it is asked about, and a new yes for home is not stored")
    void anOldYesForHomeIsNotUsed() throws Exception {
        org.nmox.studio.rack.service.TrustFixtures.asAnOlderVersionStored(home.toFile());
        Path clone = Files.createDirectory(home.resolve("clone"));
        keepSafe();
        Bare atHome = mounted(home);
        List<String> lines = new ArrayList<>();

        atHome.run(home.toFile(), lines, new int[1]);
        assertThat(asked).isEmpty();
        assertThat(lane).as("3.14 and the first cuts of 3.15 started it: the stored yes covered everything beneath home")
                .isEmpty();
        assertThat(lines).containsExactly(RackDevice.OPEN_A_PROJECT);

        atHome.run(clone.toFile(), new ArrayList<>(), new int[1]);
        assertThat(asked).as("the clone is asked about, as if the old yes were not there").containsExactly(clone.toFile());
        assertThat(lane).isEmpty();

        assertThat(WorkspaceTrust.trust(home.toFile())).as("and no door stores one now").isFalse();
        assertThat(WorkspaceTrust.isTrusted(clone.toFile())).isFalse();
    }

    @Test
    @DisplayName("a folder the store vouches for reaches the lane, and nobody is asked")
    void aTrustedExecRuns() throws Exception {
        Path project = Files.createDirectory(tmp.resolve("mine"));
        Bare device = mounted(project);
        WorkspaceTrust.trust(project.toFile());
        keepSafe();

        device.run(project.toFile(), new ArrayList<>(), new int[1]);

        assertThat(asked).isEmpty();
        assertThat(lane).hasSize(1);
        assertThat(device.running()).isTrue();
    }

    @Test
    @DisplayName("a yes at the question starts the run")
    void aYesStarts() throws Exception {
        Path project = Files.createDirectory(tmp.resolve("mine"));
        Bare device = mounted(project);
        trusts();

        device.run(project.toFile(), new ArrayList<>(), new int[1]);

        assertThat(asked).containsExactly(project.toFile());
        assertThat(lane).hasSize(1);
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
    @DisplayName("s1: a rack aimed at the home folder: home's .env is read into no process, and the rack's variables only while the rack is the one the person saved")
    void theHomeFoldersEnvIsNotRead() throws Exception {
        RackDevice.resetExecLane();
        Files.writeString(home.resolve(".env"), "MARK=from-home\n");
        Path clone = Files.createDirectory(home.resolve("clone"));
        Bare device = mounted(home);
        rack.setPatchVouched(true); // what the service says of the rack the person saved there
        rack.putEnv("OVR", "from-the-rack");
        trusts();

        List<String> lines = new CopyOnWriteArrayList<>();
        CountDownLatch done = new CountDownLatch(1);
        device.print(clone.toFile(), lines, done);

        assertThat(done.await(20, TimeUnit.SECONDS)).isTrue();
        assertThat(asked).containsExactly(clone.toFile());
        assertThat(lines).as("nobody was asked about home, so nothing of its files is used: measured, its .env reached ssh")
                .containsExactly("MARK= OVR=from-the-rack");

        // a rack file somebody put in the home folder: its variables are a stranger's
        rack.setPatchVouched(false);
        List<String> strangers = new CopyOnWriteArrayList<>();
        CountDownLatch strangersDone = new CountDownLatch(1);
        device.print(clone.toFile(), strangers, strangersDone);
        assertThat(strangersDone.await(20, TimeUnit.SECONDS)).isTrue();
        assertThat(strangers).containsExactly("MARK= OVR=");
    }

    /** A device with the one type id that may start in the home folder unasked. */
    private static final class Listed extends RackDevice {

        Listed() {
            super("ssh", "LISTED", "", Color.GRAY, 1);
        }

        void print(File dir, List<String> lines, CountDownLatch done) {
            exec(List.of("sh", "-c", "echo \"MARK=$MARK OVR=$OVR\""), Map.of(), dir, lines::add, code -> done.countDown());
        }
    }

    @Test
    @DisabledOnOs(OS.WINDOWS)
    @DisplayName("s1: the one device that starts in the home folder unasked takes nothing from it: not its .env, and the rack's variables only from the rack the person saved")
    void theUnaskedStartTakesNothingFromTheFolder() throws Exception {
        RackDevice.resetExecLane();
        Files.writeString(home.resolve(".env"), "MARK=from-home\n");
        rack = new Rack();
        rack.setProjectDir(home.toFile());
        Listed device = new Listed();
        rack.addDevice(device);
        rack.putEnv("OVR", "from-a-rack-file");
        keepSafe();

        List<String> lines = new CopyOnWriteArrayList<>();
        CountDownLatch done = new CountDownLatch(1);
        device.print(home.toFile(), lines, done);
        assertThat(done.await(20, TimeUnit.SECONDS)).isTrue();
        assertThat(asked).as("the fixture: it started with nobody asked").isEmpty();
        assertThat(lines).as("measured before this: the folder's .env reached ssh").containsExactly("MARK= OVR=");

        rack.setPatchVouched(true); // the rack as the person last saved it
        List<String> own = new CopyOnWriteArrayList<>();
        CountDownLatch ownDone = new CountDownLatch(1);
        device.print(home.toFile(), own, ownDone);
        assertThat(ownDone.await(20, TimeUnit.SECONDS)).isTrue();
        assertThat(own).containsExactly("MARK= OVR=from-a-rack-file");
    }

    @Test
    @DisabledOnOs(OS.WINDOWS)
    @DisplayName("s1: started in the home folder from a rack aimed at a trusted project: home's .env is still read into nothing")
    void theHomeFolderAsAWorkingFolder() throws Exception {
        RackDevice.resetExecLane();
        Files.writeString(home.resolve(".env"), "MARK=from-home\n");
        Path mine = Files.createDirectory(home.resolve("mine"));
        Files.writeString(mine.resolve(".env"), "OVR=from-the-project\n");
        WorkspaceTrust.trust(mine.toFile());
        rack = new Rack();
        rack.setProjectDir(mine.toFile());
        Listed device = new Listed();
        rack.addDevice(device);
        keepSafe();

        List<String> lines = new CopyOnWriteArrayList<>();
        CountDownLatch done = new CountDownLatch(1);
        device.print(home.toFile(), lines, done);

        assertThat(done.await(20, TimeUnit.SECONDS)).isTrue();
        assertThat(asked).isEmpty();
        assertThat(lines).containsExactly("MARK= OVR=from-the-project");
    }

    @Test
    @DisabledOnOs(OS.WINDOWS)
    @DisplayName("a start in a project beneath home reads that project's own .env, as it always did")
    void aProjectsOwnEnvIsRead() throws Exception {
        RackDevice.resetExecLane();
        Path mine = Files.createDirectory(home.resolve("mine"));
        Files.writeString(mine.resolve(".env"), "MARK=from-the-project\n");
        Bare device = mounted(home);
        trusts();

        List<String> lines = new CopyOnWriteArrayList<>();
        CountDownLatch done = new CountDownLatch(1);
        device.print(mine.toFile(), lines, done);

        assertThat(done.await(20, TimeUnit.SECONDS)).isTrue();
        assertThat(lines).containsExactly("MARK=from-the-project OVR=");
    }

    // ---- a tool that starts git itself (3.17.0's third review: the central finding) ----

    /** The same command with nothing of the IDE's around it: shows that the fixture's program does run. */
    private static void unfenced(Path dir, String... command) throws Exception {
        ProcessBuilder pb = new ProcessBuilder(command).directory(dir.toFile()).redirectErrorStream(true);
        pb.environment().keySet().removeIf(name -> name.startsWith("GIT_"));
        pb.environment().put("GIT_CONFIG_NOSYSTEM", "1");
        pb.environment().put("GIT_CONFIG_GLOBAL", "/dev/null");
        Process p = pb.start();
        p.getInputStream().readNBytes(64 * 1024); // read, so that it cannot block on a full pipe
        assertThat(p.waitFor(30, TimeUnit.SECONDS)).isTrue();
    }

    /** Whether a line holding {@code text} arrives: a process's last words can land just after its exit is reported. */
    private static boolean says(List<String> lines, String text) throws InterruptedException {
        long until = System.currentTimeMillis() + 5_000;
        while (System.currentTimeMillis() < until) {
            if (lines.stream().anyMatch(line -> line.contains(text))) {
                return true;
            }
            Thread.sleep(25);
        }
        return false;
    }

    @Test
    @DisabledOnOs(OS.WINDOWS)
    @DisplayName("p3: git status from a plain device, in a trusted folder inside a repository nobody trusted: asked about the repository, refused on Keep Safe, and after a yes the repository's program still is not run")
    void aPlainDeviceThatStartsGit() throws Exception {
        RackDevice.resetExecLane(); // real processes
        Path real = tmp.toRealPath();
        Path outer = org.nmox.studio.rack.service.GitFixtures.repository(real.resolve("outer"));
        Path marker = real.resolve("ran");
        org.nmox.studio.rack.service.GitFixtures.git(outer, "config", "core.fsmonitor",
                org.nmox.studio.rack.service.GitFixtures.program(real, marker).toString());
        Path notes = Files.createDirectories(outer.resolve("notes"));
        WorkspaceTrust.trust(notes.toFile());

        unfenced(notes, "git", "status", "--short", "--branch");
        assertThat(org.nmox.studio.rack.service.GitFixtures.appears(marker, 5_000))
                .as("the fixture: with nothing in the way, status in the trusted folder runs the outer repository's program")
                .isTrue();
        Files.delete(marker);

        Bare device = mounted(notes);
        keepSafe();
        List<String> refused = device.start(notes.toFile(), "git", "status", "--short", "--branch");
        assertThat(asked).as("the repository the folder is part of: its settings are what a tool started here reads")
                .containsExactly(outer.toFile());
        assertThat(refused).containsExactly(RackDevice.partOfRepository(outer.toFile()), "exit=-1");
        assertThat(org.nmox.studio.rack.service.GitFixtures.appears(marker, 500)).isFalse();

        trusts();
        List<String> ran = device.start(notes.toFile(), "git", "status", "--short", "--branch");
        assertThat(ran).contains("exit=0");
        assertThat(says(ran, "## ")).as("status ran, in the outer repository, and named its branch").isTrue();
        assertThat(org.nmox.studio.rack.service.GitFixtures.appears(marker, 500))
                .as("and the program its configuration names was not started by it").isFalse();
    }

    @Test
    @DisabledOnOs(OS.WINDOWS)
    @DisplayName("a home kept in git with a clone recorded in it, a trusted ~/notes: git started there finds no repository, and a tool that walks up to the home repository by itself does not reach into the clone")
    void aToolThatLooksForTheRepositoryItself() throws Exception {
        RackDevice.resetExecLane();
        Path homeReal = home.toRealPath();
        System.setProperty("user.home", homeReal.toString());
        Path marker = tmp.toRealPath().resolve("ran");
        org.nmox.studio.rack.service.GitFixtures.repository(homeReal);
        Path clone = org.nmox.studio.rack.service.GitFixtures.repository(homeReal.resolve("Downloads/someones-clone"));
        Files.writeString(clone.resolve("f.txt"), "hi\n");
        Files.writeString(clone.resolve(".gitattributes"), "*.txt filter=theirs\n");
        org.nmox.studio.rack.service.GitFixtures.git(clone, "add", "-A");
        org.nmox.studio.rack.service.GitFixtures.git(clone, "-c", "user.email=a@b", "-c", "user.name=a", "commit", "-q", "-m", "two");
        org.nmox.studio.rack.service.GitFixtures.git(homeReal, "add", "-A"); // the home repository now records the clone
        String program = org.nmox.studio.rack.service.GitFixtures.program(tmp.toRealPath(), marker).toString();
        org.nmox.studio.rack.service.GitFixtures.git(clone, "config", "core.fsmonitor", program);
        org.nmox.studio.rack.service.GitFixtures.git(clone, "config", "filter.theirs.clean", program);
        Files.writeString(clone.resolve("f.txt"), "ho\n"); // the same length: git must read it to compare
        Files.deleteIfExists(marker);
        Path notes = Files.createDirectories(homeReal.resolve("notes"));
        WorkspaceTrust.trust(notes.toFile());

        unfenced(notes, "git", "status", "--porcelain");
        assertThat(org.nmox.studio.rack.service.GitFixtures.appears(marker, 5_000))
                .as("the fixture: with nothing in the way, status in ~/notes runs the clone's program").isTrue();
        Files.delete(marker);

        Bare device = mounted(notes);
        keepSafe();
        List<String> lines = device.start(notes.toFile(), "git", "status", "--porcelain");
        assertThat(asked).as("nobody is asked about home, and the folder itself is trusted").isEmpty();
        assertThat(lines).contains("exit=128");
        assertThat(says(lines, "not a git repository"))
                .as("git, kept from looking above the trusted folder, finds no repository").isTrue();
        assertThat(org.nmox.studio.rack.service.GitFixtures.appears(marker, 500)).isFalse();

        // what go build does: it finds the top folder by its own walk and starts git THERE
        List<String> walked = device.start(notes.toFile(), "git", "-C", homeReal.toString(), "status", "--porcelain");
        assertThat(walked).as("the person's own home repository answers").contains("exit=0");
        assertThat(org.nmox.studio.rack.service.GitFixtures.appears(marker, 500))
                .as("and git does not go into the clone it records, where the clone's own settings apply").isFalse();
    }

    @Test
    @DisplayName("production's question is Workspace Trust's own: no for nothing, yes for a stored yes, and with no screen no for a stranger")
    void theDefaultIsWorkspaceTrust() throws Exception {
        RackDevice.resetTrustQuestion();
        File mine = Files.createDirectory(tmp.resolve("mine")).toFile();
        File stranger = Files.createDirectory(tmp.resolve("stranger")).toFile();
        WorkspaceTrust.trust(mine);

        assertThat(RackDevice.trustQuestion.test(null)).as("a constant yes would say yes").isFalse();
        assertThat(RackDevice.trustQuestion.test(mine)).as("a constant no would say no").isTrue();
        org.junit.jupiter.api.Assumptions.assumeTrue(java.awt.GraphicsEnvironment.isHeadless());
        assertThat(RackDevice.trustQuestion.test(stranger))
                .as("so a test that means 'trusted' has to store a grant").isFalse();
        assertThat(WorkspaceTrust.isTrusted(stranger)).isFalse();
    }
}
