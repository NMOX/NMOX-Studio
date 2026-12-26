package org.nmox.studio.rack.devices;

import java.awt.Color;
import java.awt.Component;
import java.awt.Container;
import java.awt.EventQueue;
import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Predicate;
import javax.swing.SwingUtilities;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.nmox.studio.rack.model.ExecLaneProbe;
import org.nmox.studio.rack.model.Rack;
import org.nmox.studio.rack.model.RackDevice;
import org.nmox.studio.rack.service.WorkspaceTrust;
import org.nmox.studio.rack.ui.controls.RackButton;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * MAESTRO's RUN SEQUENCE is the person's own press on everything it
 * starts (3.17.0): one question about the folder before a trigger leaves,
 * and a Keep Safe refuses the whole run in one sentence.
 *
 * <p>Until then the triggers left unasked and each device they reached
 * asked for itself, as something a cable had started: one dialog per
 * device, and after one Keep Safe none again that session, so the next
 * RUN SEQUENCE did nothing and said nothing.
 */
class MasterRunAsksOnceTest {

    @TempDir
    Path tmp;

    private final List<File> asked = new CopyOnWriteArrayList<>();
    private final List<Boolean> askedOnEdt = new CopyOnWriteArrayList<>();
    private final List<Runnable> held = new CopyOnWriteArrayList<>();
    private volatile Predicate<File> answer = folder -> false;
    private String homeBefore;
    private Path home;
    private Rack rack;
    private MasterControlDevice master;

    @BeforeEach
    void aHomeOfOurOwnAndNobodyTrusted() throws Exception {
        homeBefore = System.getProperty("user.home");
        home = Files.createDirectory(tmp.resolve("home"));
        System.setProperty("user.home", home.toString());
        WorkspaceTrust.clearForTest();
        CommandDevice.trustCheck = folder -> {
            asked.add(folder);
            askedOnEdt.add(EventQueue.isDispatchThread());
            return answer.test(folder);
        };
        ExecLaneProbe.hold(held);
        org.nmox.studio.rack.service.Heard.into(said);
    }

    private final List<String> said = new CopyOnWriteArrayList<>();

    @AfterEach
    void restore() {
        if (rack != null) {
            rack.shutdown();
        }
        for (Runnable start : held) {
            start.run();
        }
        ExecLaneProbe.release();
        CommandDevice.resetTrustCheck();
        org.nmox.studio.rack.service.Heard.stop();
        WorkspaceTrust.clearForTest();
        System.setProperty("user.home", homeBefore);
    }

    /** A device that starts a process and needs no manifest: what a TRIG reaches. */
    private static final class Echo extends CommandDevice {

        Echo() {
            super("test-echo", "ECHO", "TEST", Color.GRAY, 2);
        }

        @Override
        protected boolean requiresProjectManifest() {
            return false;
        }

        @Override
        protected List<String> buildCommand() {
            return List.of("echo", "hello");
        }
    }

    /** MAESTRO with three devices on its first three TRIG outs. */
    private List<Echo> wired(Path dir) {
        rack = new Rack();
        rack.setProjectDir(dir.toFile());
        master = (MasterControlDevice) DeviceType.MASTER.create();
        rack.addDevice(master);
        List<Echo> devices = List.of(new Echo(), new Echo(), new Echo());
        for (int i = 0; i < devices.size(); i++) {
            rack.addDevice(devices.get(i));
            rack.connect(master.getPort("trig" + (i + 1)), devices.get(i).getPort("run"));
        }
        return devices;
    }

    private static RackButton button(Container in, String name) {
        for (Component c : in.getComponents()) {
            if (c instanceof RackButton b && name.equals(b.getAccessibleContext().getAccessibleName())) {
                return b;
            }
            if (c instanceof Container box) {
                RackButton found = button(box, name);
                if (found != null) {
                    return found;
                }
            }
        }
        return null;
    }

    /** RUN SEQUENCE, pressed on the event thread like a person's, and everything it set going. */
    private void runSequence() throws Exception {
        RackButton run = button(master, "RUN SEQUENCE");
        assertThat(run).isNotNull();
        SwingUtilities.invokeAndWait(() -> run.getAccessibleContext().getAccessibleAction().doAccessibleAction(0));
        MasterControlDevice.awaitPresses();
        rack.awaitRouterIdle();
        SwingUtilities.invokeAndWait(() -> {
        });
        rack.awaitRouterIdle();
    }

    @Test
    @DisplayName("RUN SEQUENCE in a folder nobody trusted asks once, off the event thread; Keep Safe refuses the whole run in one sentence and no device is reached")
    void keepSafeRefusesTheWholeRun() throws Exception {
        Path clone = Files.createDirectories(home.resolve("work/clone"));
        List<Echo> devices = wired(clone);
        SwingUtilities.invokeAndWait(() -> {
        });
        String untouched = devices.get(0).statusLcd.getText();
        List<String> router = new CopyOnWriteArrayList<>();
        rack.addListener(new Rack.Listener() {
            @Override
            public void cablesAtRest() {
                router.add("a signal was sent and did not travel");
            }

            @Override
            public void signalTravelled(org.nmox.studio.rack.model.Cable cable) {
                router.add("a signal travelled");
            }
        });

        runSequence();

        assertThat(router).as("refused whole: no trigger was sent at all, so the router has nothing to drop").isEmpty();

        assertThat(asked).as("one press, one question, about the folder: not one per device").containsExactly(clone.toFile());
        assertThat(askedOnEdt).containsExactly(false);
        assertThat(held).isEmpty();
        assertThat(devices).as("no trigger left: no device says anything")
                .allSatisfy(device -> assertThat(device.statusLcd.getText()).isEqualTo(untouched));
        // heard through the seam, not read back off the status line: that is one
        // line for the whole JVM, and under load it held another test's sentence
        assertThat(said).as("the question says it, and this test's stand-in for it says nothing").isEmpty();
    }

    @Test
    @DisplayName("Keep Safe at the real question: one sentence on the status line, naming the folder")
    void keepSafeIsSaidOnce() throws Exception {
        Path clone = Files.createDirectories(home.resolve("work/clone"));
        CommandDevice.resetTrustCheck(); // the real one; with no screen the answer is no
        wired(clone);

        runSequence();
        runSequence();

        String sentence = "Nothing was started in " + clone + ": you chose Keep Safe. Start it again to be asked again.";
        assertThat(said).as("once for each press").containsExactly(sentence, sentence);
    }

    @Test
    @DisplayName("after Keep Safe the next RUN SEQUENCE asks again; it never did that session")
    void theNextPressAsksAgain() throws Exception {
        Path clone = Files.createDirectories(home.resolve("work/clone"));
        wired(clone);

        runSequence();
        runSequence();

        assertThat(asked).containsExactly(clone.toFile(), clone.toFile());
        assertThat(held).isEmpty();
    }

    @Test
    @DisplayName("Trust at that one question, and every device it is wired to starts with no further question")
    void aYesStartsEveryDevice() throws Exception {
        Path clone = Files.createDirectories(home.resolve("work/clone"));
        wired(clone);
        answer = folder -> {
            WorkspaceTrust.trust(folder);
            return true;
        };

        runSequence();

        assertThat(asked).containsExactly(clone.toFile());
        assertThat(held).as("three TRIG outs, three starts").hasSize(3);
    }

    @Test
    @DisplayName("in a trusted folder nothing is asked and the run goes out")
    void aTrustedFolderIsNotAsked() throws Exception {
        Path mine = Files.createDirectories(home.resolve("work/mine"));
        WorkspaceTrust.trust(mine.toFile());
        wired(mine);

        runSequence();

        assertThat(asked).isEmpty();
        assertThat(held).hasSize(3);
    }

    @Test
    @DisplayName("in the default workspace nothing is asked: a yes there would be a grant on every project in it, and each device says for itself that it starts nothing")
    void theDefaultWorkspaceIsNotAskedAbout() throws Exception {
        Files.createDirectory(home.resolve("NMOX"));
        rack = new Rack(); // at the default workspace, a rack built on screen: its cables carry
        master = (MasterControlDevice) DeviceType.MASTER.create();
        rack.addDevice(master);
        Echo device = new Echo();
        rack.addDevice(device);
        rack.connect(master.getPort("trig1"), device.getPort("run"));

        runSequence();

        assertThat(asked).isEmpty();
        assertThat(held).isEmpty();
        assertThat(device.statusLcd.getText()).isEqualTo(RackDevice.OPEN_A_PROJECT);
        assertThat(said).singleElement().asString().startsWith("Nothing is started in " + home.resolve("NMOX"))
                .contains("Open Folder");
    }

    @Test
    @DisplayName("in a trusted folder under a stranger's package.json RUN SEQUENCE asks once about that file; Keep Safe sends nothing out, a yes starts every device with no further question")
    void whatLiesAboveIsAskedOnce() throws Exception {
        Path mine = Files.createDirectories(home.resolve("unpacked/mine"));
        Files.createFile(home.resolve("unpacked/package.json"));
        WorkspaceTrust.trust(mine.toFile());
        java.util.concurrent.atomic.AtomicInteger above = new java.util.concurrent.atomic.AtomicInteger();
        java.util.concurrent.atomic.AtomicBoolean yes = new java.util.concurrent.atomic.AtomicBoolean();
        org.nmox.studio.rack.service.TrustFixtures.whenAskedAbove(() -> {
            above.incrementAndGet();
            return yes.get();
        });
        try {
            List<Echo> devices = wired(mine);
            SwingUtilities.invokeAndWait(() -> {
            });
            String untouched = devices.get(0).statusLcd.getText();

            runSequence();
            assertThat(devices).as("no trigger left: no device was reached to say anything")
                    .allSatisfy(device -> assertThat(device.statusLcd.getText()).isEqualTo(untouched));
            assertThat(above).hasValue(1);
            assertThat(held).isEmpty();
            assertThat(said).singleElement().asString().contains("you chose Keep Safe");

            yes.set(true);
            runSequence();
            assertThat(above).as("the next press asks again, once").hasValue(2);
            assertThat(held).hasSize(3);
            assertThat(asked).as("the folder itself is trusted").isEmpty();
        } finally {
            org.nmox.studio.rack.service.TrustFixtures.realQuestionsAgain();
        }
    }
}
