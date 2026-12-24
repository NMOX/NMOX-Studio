package org.nmox.studio.rack.model;

import java.awt.Color;
import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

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

    @BeforeEach
    void seams() {
        RackDevice.execLane = lane::add;
    }

    @AfterEach
    void restore() {
        RackDevice.resetExecLane();
        RackDevice.resetTrustQuestion();
        if (rack != null) {
            rack.shutdown();
        }
    }

    private static final class Bare extends RackDevice {

        Bare() {
            super("test.bare", "BARE", "", Color.GRAY, 1);
        }

        void run(File dir, List<String> lines, int[] exit) {
            exec(List.of("echo", "must-not-run"), Map.of(), dir, lines::add, code -> exit[0] = code);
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

    @Test
    @DisplayName("a refused exec spawns nothing, reads nothing, says why down its own line, and still reports an exit")
    void aRefusedExecNeverReachesTheLane() throws Exception {
        Path project = Files.createDirectory(tmp.resolve("clone"));
        Bare device = mounted(project);
        RackDevice.trustQuestion = folder -> {
            asked.add(folder);
            return false;
        };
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
        RackDevice.trustQuestion = folder -> {
            asked.add(folder);
            return false;
        };

        device.run(inside.toFile(), new ArrayList<>(), new int[1]);
        device.run(sibling.toFile(), new ArrayList<>(), new int[1]);

        assertThat(asked).as("a subfolder asks about the project the person was shown; a sibling whose name "
                + "merely starts the same is another folder").containsExactly(project.toFile(), sibling.toFile());
    }

    @Test
    @DisplayName("the person's own home folder is not asked about: a yes there would trust every clone beneath it")
    void homeIsNotAskedAbout() throws Exception {
        Path home = Files.createDirectory(tmp.resolve("home"));
        Path clone = Files.createDirectory(home.resolve("clone"));
        String before = System.getProperty("user.home");
        System.setProperty("user.home", home.toString());
        try {
            RackDevice.trustQuestion = folder -> {
                asked.add(folder);
                return false;
            };
            Bare atHome = mounted(home);
            atHome.run(home.toFile(), new ArrayList<>(), new int[1]);
            assertThat(asked).as("no 'trust your whole home folder?'").isEmpty();
            assertThat(lane).as("and the REPL with no project open still starts").hasSize(1);

            atHome.run(clone.toFile(), new ArrayList<>(), new int[1]);
            assertThat(asked).as("a rack aimed at home that starts something in a folder beneath it asks "
                    + "about that folder, never about home").containsExactly(clone.toFile());
            assertThat(lane).hasSize(1);
        } finally {
            System.setProperty("user.home", before);
        }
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
    @DisplayName("production asks Workspace Trust itself")
    void theDefaultIsWorkspaceTrust() throws Exception {
        String src = org.nmox.studio.rack.GateSources.stripComments(Files.readString(
                Path.of("src/main/java/org/nmox/studio/rack/model/RackDevice.java")).replace("\r\n", "\n"));
        assertThat(src).contains("static java.util.function.Predicate<File> trustQuestion =\n"
                + "            org.nmox.studio.rack.service.WorkspaceTrust::requestTrust;");
        int reset = src.indexOf("static void resetTrustQuestion() {");
        assertThat(src.substring(reset, src.indexOf("\n    }\n", reset)))
                .contains("trustQuestion = org.nmox.studio.rack.service.WorkspaceTrust::requestTrust;");
    }
}
