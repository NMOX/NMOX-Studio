package org.nmox.studio.rack.devices;

import java.awt.Color;
import java.awt.Component;
import java.awt.Container;
import java.awt.EventQueue;
import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.function.Predicate;
import javax.swing.SwingUtilities;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.DisabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.api.io.TempDir;
import org.nmox.studio.rack.model.ExecLaneProbe;
import org.nmox.studio.rack.model.Port;
import org.nmox.studio.rack.model.Rack;
import org.nmox.studio.rack.model.RackDevice;
import org.nmox.studio.rack.model.Signal;
import org.nmox.studio.rack.model.SignalType;
import org.nmox.studio.rack.service.WorkspaceTrust;
import org.nmox.studio.rack.ui.controls.LcdDisplay;
import org.nmox.studio.rack.ui.controls.RackButton;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Every device press that starts a process asks Workspace Trust first,
 * about the folder the process will start in (3.17.0).
 *
 * <p>The question used to live in {@code CommandDevice.launch}, written
 * beside the manifest check and skipped with it. Measured at the tool
 * level, in a folder made to be hostile, with the argv these devices send:
 * {@code npx serve}, {@code npx http-server}, {@code npx localtunnel},
 * {@code npx lighthouse} and {@code npx autocannon} ran the folder's own
 * {@code node_modules/.bin} program of that name; {@code git status} and
 * {@code git add -A} ran the program the repository's configuration named
 * as {@code core.fsmonitor}, and {@code git commit} its pre-commit hook;
 * {@code irb} ran {@code .irbrc}, {@code iex} ran {@code .iex.exs}, and
 * {@code python3 -i} imported the folder's {@code readline.py}. PREFLIGHT
 * ran {@code npm test}. None of them asked.
 *
 * <p>Round three (3.17.0). "Trusted" in this class is a grant in the store
 * and nothing else: the module's tests run with the question answering
 * Keep Safe when nobody is there to ask, every test here starts with the
 * store empty, and a yes is given by {@link #trusts()}, which stores the
 * grant the way the dialog does. The first cuts passed with their grants
 * deleted, because a headless question answered yes. The git device has
 * its own rule and its own class ({@code GitDeviceTrustTest}).
 */
class DevicePressesAskTrustTest {

    @TempDir
    Path tmp;

    private final List<File> asked = new CopyOnWriteArrayList<>();
    private final List<Boolean> askedOnEdt = new CopyOnWriteArrayList<>();
    private final List<Runnable> held = new CopyOnWriteArrayList<>();
    private volatile Predicate<File> answer = folder -> false;

    private String homeBefore;
    private Path home;
    private Rack rack;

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
    }

    @AfterEach
    void restore() {
        // the home folder first and whatever else happens: a test that failed
        // half way left a start whose report threw here, and the home of this
        // test then stayed the home of every test after it (seventeen
        // failures in six other classes, 3.17.0)
        try {
            if (rack != null) {
                rack.shutdown();
            }
            // a start that was held never became a process; let each one report its cancelled exit
            for (Runnable start : held) {
                try {
                    start.run();
                } catch (RuntimeException alreadyShutDown) {
                    // its rack is gone: there is nobody to report to
                }
            }
        } finally {
            org.nmox.studio.rack.service.Heard.stop();
            ExecLaneProbe.release();
            CommandDevice.resetTrustCheck();
            WorkspaceTrust.clearForTest();
            System.setProperty("user.home", homeBefore);
        }
    }

    // ---- fixtures ----

    /** The person presses Trust: the answer is yes and the grant is stored, as the dialog stores it. */
    private void trusts() {
        answer = folder -> {
            WorkspaceTrust.trust(folder);
            return true;
        };
    }

    /** A clone: a manifest and a working tree's {@code .git}. */
    private Path clone(Path dir) throws Exception {
        Files.createDirectories(dir);
        Files.writeString(dir.resolve("package.json"),
                "{\"name\":\"clone\",\"scripts\":{\"test\":\"echo tested\",\"build\":\"echo built\"}}");
        Files.createDirectories(dir.resolve(".git"));
        Files.writeString(dir.resolve(".git").resolve("HEAD"), "ref: refs/heads/main\n");
        return dir;
    }

    private Rack aimed(Path dir) {
        rack = new Rack();
        rack.setProjectDir(dir.toFile());
        return rack;
    }

    private static void flushEdt() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
        });
    }

    private static void lcds(Component c, List<String> into) {
        if (c instanceof LcdDisplay lcd) {
            into.add(lcd.getText());
            into.add(lcd.getShownText()); // a multi-line LCD's lines
        }
        if (c instanceof Container box) {
            for (Component child : box.getComponents()) {
                lcds(child, into);
            }
        }
    }

    private static List<String> faceplate(RackDevice device) throws Exception {
        List<String> texts = new ArrayList<>();
        SwingUtilities.invokeAndWait(() -> lcds(device, texts));
        return texts;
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

    /** Presses a faceplate button the way a person does: on the event thread. */
    private static void press(RackDevice device, String name) throws Exception {
        RackButton b = button(device, name);
        assertThat(b).as("the " + name + " button").isNotNull();
        SwingUtilities.invokeAndWait(() -> b.getAccessibleContext().getAccessibleAction().doAccessibleAction(0));
    }

    private static boolean appears(Path marker, long millis) throws Exception {
        long until = System.currentTimeMillis() + millis;
        while (System.currentTimeMillis() < until) {
            if (Files.exists(marker)) {
                return true;
            }
            Thread.sleep(50);
        }
        return Files.exists(marker);
    }

    /** A command device that needs no manifest, like TUNNEL, BENCH, VITALS, SSH, ANVIL and GIT. */
    private static class NoManifestEcho extends CommandDevice {

        final CountDownLatch finished = new CountDownLatch(1);

        NoManifestEcho() {
            super("test-nomanifest", "ECHO", "TEST", Color.GRAY, 2);
        }

        @Override
        protected boolean requiresProjectManifest() {
            return false;
        }

        @Override
        protected List<String> buildCommand() {
            return List.of("echo", "hello");
        }

        @Override
        protected void onFinished(int code) {
            finished.countDown();
        }

        void sequence(Step... steps) {
            launchSequence(List.of(steps));
        }

        static Step step(File dir, String... command) {
            return new Step(List.of(command), dir);
        }
    }

    /** The same device, started in a folder that is not the aimed project: a rack whose cables carry, and a start that asks. */
    private static final class Elsewhere extends NoManifestEcho {

        private final File dir;

        Elsewhere(File dir) {
            this.dir = dir;
        }

        @Override
        protected File commandDir() {
            return dir;
        }
    }

    /** A command device that needs a manifest, like BUILD and TEST. */
    private static final class ManifestEcho extends CommandDevice {

        ManifestEcho() {
            super("test-manifest", "ECHO", "TEST", Color.GRAY, 2);
        }

        @Override
        protected List<String> buildCommand() {
            return List.of("echo", "hello");
        }
    }

    /** Hears a device's rear jacks. */
    private static final class Hears extends RackDevice {

        final List<String> heard = new CopyOnWriteArrayList<>();

        Hears() {
            super("test-hears", "HEARS", "TEST", Color.GRAY, 1);
            addInPort("ok", "OK", SignalType.TRIGGER);
            addInPort("fail", "FAIL", SignalType.TRIGGER);
            addInPort("done", "DONE", SignalType.TRIGGER);
        }

        @Override
        public void receive(Port in, Signal signal) {
            heard.add(in.getId());
        }
    }

    private Hears hearing(CommandDevice device) {
        Hears hears = new Hears();
        rack.addDevice(hears);
        rack.connect(device.getPort("fail"), hears.getPort("fail"));
        rack.connect(device.getPort("done"), hears.getPort("done"));
        rack.connect(device.getPort("ok"), hears.getPort("ok"));
        return hears;
    }

    /** Fires a trigger down a cable, as a clock or a watcher does. */
    private static final class Clock extends RackDevice {

        Clock() {
            super("test-clock", "CLOCK", "TEST", Color.GRAY, 1);
            addOutPort("tick", "TICK", SignalType.TRIGGER);
        }

        void tick() {
            emit("tick", Signal.trigger(true));
        }
    }

    /** A project the person trusts, with a folder outside it that nobody trusted. */
    private Path trustedProject() throws Exception {
        Path project = Files.createDirectories(home.resolve("work/mine"));
        WorkspaceTrust.trust(project.toFile());
        return project;
    }

    // ---- a refusal ----

    @Test
    @DisplayName("P3: a Keep Safe is a refusal and not a failed run: launch says false, nothing is live, the LCD says UNTRUSTED, asked once, and nothing leaves down a cable")
    void aRefusalIsNotAFailedRun() throws Exception {
        Path clone = clone(home.resolve("work/clone"));
        CommandDevice tunnel = (CommandDevice) DeviceType.TUNNEL.create();
        aimed(clone).addDevice(tunnel);
        Hears hears = hearing(tunnel);
        ExecLaneProbe.hold(held);

        boolean launched = tunnel.launch(List.of("echo", "must-not-run"));
        rack.awaitRouterIdle();
        flushEdt();

        assertThat(asked).as("one question, about the project the tool would start in").containsExactly(clone.toFile());
        assertThat(launched).as("a caller that lights LIVE on true must hear false").isFalse();
        assertThat(tunnel.isLive()).isFalse();
        assertThat(held).as("the engine was never reached, so nothing could report a failed exit").isEmpty();
        assertThat(tunnel.statusLcd.getText()).as("not FAIL [-1]").isEqualTo(RackDevice.UNTRUSTED);
        assertThat(hears.heard).as("in a folder nobody trusted a refusal causes nothing: no FAIL, no DONE").isEmpty();
        assertThat(WorkspaceTrust.isTrusted(clone.toFile())).isFalse();
    }

    @Test
    @DisplayName("where the cables carry, a refusal is still a verdict: FAIL and DONE, never OK")
    void aRefusalIsAVerdictWhereCablesCarry() throws Exception {
        Path project = trustedProject();
        Path outside = Files.createDirectories(home.resolve("work/theirs"));
        Elsewhere device = new Elsewhere(outside.toFile());
        aimed(project).addDevice(device);
        Hears hears = hearing(device);
        ExecLaneProbe.hold(held);

        device.primaryAction();
        rack.awaitRouterIdle();
        flushEdt();

        assertThat(asked).as("the folder the tool starts in is not the trusted project").containsExactly(outside.toFile());
        assertThat(held).isEmpty();
        assertThat(device.statusLcd.getText()).isEqualTo(RackDevice.UNTRUSTED);
        assertThat(hears.heard).as("a QUORUM wired on DONE is waiting for this").containsExactlyInAnyOrder("fail", "done");
    }

    @Test
    @DisplayName("LIVE: a refused press while a run is in flight leaves that run, its read-out and what it announced alone, and says nothing down the cables")
    void aRefusalLeavesTheRunInFlightAlone() throws Exception {
        Path project = trustedProject();
        Path outside = Files.createDirectories(home.resolve("work/theirs"));
        Elsewhere device = new Elsewhere(outside.toFile());
        aimed(project).addDevice(device);
        Hears hears = hearing(device);
        ExecLaneProbe.hold(held);
        answer = folder -> true; // yes, this once: nothing is stored
        assertThat(device.launch(List.of("echo", "first"))).isTrue();
        flushEdt();
        assertThat(device.isLive()).isTrue();
        String running = device.statusLcd.getText();
        assertThat(running).startsWith("RUNNING");
        device.announceServingUnowned("http://localhost:4173");

        CommandDevice.trustCheck = folder -> { // Keep Safe at the real question, which says so itself
            asked.add(folder);
            return WorkspaceTrust.requestTrust(folder);
        };
        // what was said, heard as it is said: the status line is one line for the whole JVM
        List<String> said = new CopyOnWriteArrayList<>();
        org.nmox.studio.rack.service.Heard.into(said);
        boolean second = device.launch(List.of("echo", "second"));
        rack.awaitRouterIdle();
        flushEdt();

        assertThat(second).isFalse();
        assertThat(asked).hasSize(2);
        assertThat(device.isLive()).as("the first run still owns the device").isTrue();
        assertThat(held).as("and nothing replaced it").hasSize(1);
        assertThat(device.statusLcd.getText()).as("the read-out is still the live run's: the refusal went to the status line")
                .isEqualTo(running);
        assertThat(said).containsExactly("Nothing was started in " + outside
                + ": you chose Keep Safe. Start it again to be asked again.");
        assertThat(device.announcedUrl()).isEqualTo("http://localhost:4173");
        assertThat(hears.heard).as("the run in flight has not failed and is not done").isEmpty();

        rack.removeDevice(device); // the held start is cancelled with the device, and reports that to nobody
        for (Runnable start : held) {
            start.run();
        }
        held.clear();
    }

    /** A step that makes {@code marker}, on every system. */
    private static String[] makes(Path marker) {
        return org.nmox.studio.rack.JavaChild.command(org.nmox.studio.rack.JavaChild.Serves.class,
                marker.toString(), marker + ".absent").toArray(String[]::new);
    }

    @Test
    @DisplayName("a sequence is decided whole before its first step: one refused folder, and no step ran anywhere")
    void aSequenceIsDecidedBeforeItsFirstStep() throws Exception {
        Path first = Files.createDirectory(home.resolve("first"));
        Path second = Files.createDirectory(home.resolve("second"));
        Path marker = tmp.resolve("step-ran");
        NoManifestEcho device = new NoManifestEcho();
        aimed(home).addDevice(device);
        answer = folder -> {
            if (folder.equals(first.toFile())) {
                WorkspaceTrust.trust(folder);
                return true;
            }
            return false;
        };

        device.sequence(NoManifestEcho.step(first.toFile(), makes(marker)),
                NoManifestEcho.step(second.toFile(), "echo", "two"));
        flushEdt();

        assertThat(asked).containsExactly(first.toFile(), second.toFile());
        assertThat(device.statusLcd.getText()).as("a refusal, not '2/2' and a failed step")
                .isEqualTo(RackDevice.UNTRUSTED);
        assertThat(device.isLive()).isFalse();
        assertThat(appears(marker, 800)).as("the step in the folder that WAS approved").isFalse();

        trusts();
        device.sequence(NoManifestEcho.step(first.toFile(), makes(marker)),
                NoManifestEcho.step(second.toFile(), "echo", "two"));
        assertThat(appears(marker, 20_000)).as("the fixture is live: approved whole, the train runs").isTrue();
    }

    // ---- the folders nobody is asked about ----

    @Test
    @DisplayName("with nothing opened the rack is aimed at the default workspace: a tunnel and an interpreter start nothing there, say so, and nobody is asked")
    void theDefaultWorkspaceStartsNothingOfAProjects() throws Exception {
        Path workspace = Files.createDirectory(home.resolve("NMOX"));
        rack = new Rack();
        assertThat(rack.getProjectDir()).as("the fixture: the rack's own default").isEqualTo(workspace.toFile());
        CommandDevice tunnel = (CommandDevice) DeviceType.TUNNEL.create();
        ReplDevice repl = new ReplDevice();
        rack.addDevice(tunnel);
        rack.addDevice(repl);
        ExecLaneProbe.hold(held);

        assertThat(tunnel.launch(List.of("echo", "hi"))).isFalse();
        repl.applyState(Map.of("command", "echo hi"));
        flushEdt();
        repl.startRepl();
        flushEdt();

        assertThat(asked).as("nobody is asked to trust the product's own folder: a yes covers every project made in it")
                .isEmpty();
        assertThat(held).as("npx reads the folder's node_modules, an interpreter its rc file").isEmpty();
        assertThat(tunnel.statusLcd.getText()).isEqualTo(RackDevice.OPEN_A_PROJECT);
        assertThat(repl.screenText()).contains(RackDevice.OPEN_A_PROJECT).doesNotContain("$ echo hi");
        assertThat(WorkspaceTrust.isTrusted(workspace.toFile())).as("and no grant was stored").isFalse();
    }

    @Test
    @DisplayName("a project made in the default workspace is asked about; home, and a folder above home, never are")
    void whichFoldersAreAskedAbout() throws Exception {
        Path project = Files.createDirectories(home.resolve("NMOX/app"));
        ExecLaneProbe.hold(held);
        NoManifestEcho inWorkspace = new NoManifestEcho();
        aimed(project).addDevice(inWorkspace);
        assertThat(inWorkspace.launch(List.of("echo", "x"))).isFalse();
        flushEdt();
        assertThat(asked).containsExactly(project.toFile());
        assertThat(inWorkspace.statusLcd.getText()).isEqualTo(RackDevice.UNTRUSTED);
        rack.shutdown();

        asked.clear();
        for (Path never : List.of(tmp, home)) {
            NoManifestEcho device = new NoManifestEcho();
            aimed(never).addDevice(device);
            assertThat(device.launch(List.of("echo", "x"))).isFalse();
            flushEdt();
            assertThat(device.statusLcd.getText()).as(never.toString()).isEqualTo(RackDevice.OPEN_A_PROJECT);
            rack.shutdown();
        }
        assertThat(asked).as("a yes about home, or about the folder that holds home, covers everything the person has")
                .isEmpty();
        assertThat(held).isEmpty();
    }

    @Test
    @DisplayName("a device that runs the project's manifest, with the manifest in the home folder itself: nothing starts and nobody is asked")
    void aManifestInTheHomeFolderItself() throws Exception {
        Files.writeString(home.resolve("package.json"), "{\"name\":\"dotfiles\"}");
        ManifestEcho build = new ManifestEcho();
        aimed(home).addDevice(build);
        ExecLaneProbe.hold(held);

        assertThat(build.launch(List.of("echo", "must-not-run"))).isFalse();
        flushEdt();

        assertThat(asked).isEmpty();
        assertThat(held).isEmpty();
        assertThat(build.statusLcd.getText()).isEqualTo(RackDevice.OPEN_A_PROJECT);
    }

    @Test
    @DisplayName("a yes an older version stored for the home folder is no longer used: a press at home starts nothing and says to open a project, and a clone beneath is asked about")
    void anOldYesForHomeIsNotUsed() throws Exception {
        org.nmox.studio.rack.service.TrustFixtures.asAnOlderVersionStored(home.toFile());
        assertThat(WorkspaceTrust.trust(home.toFile())).as("and no door stores one now").isFalse();
        NoManifestEcho device = new NoManifestEcho();
        aimed(home).addDevice(device);
        ExecLaneProbe.hold(held);

        assertThat(device.launch(List.of("echo", "x")))
                .as("3.14 started it: the stored yes covered every clone beneath home").isFalse();
        flushEdt();
        assertThat(asked).isEmpty();
        assertThat(held).isEmpty();
        assertThat(device.statusLcd.getText()).isEqualTo(RackDevice.OPEN_A_PROJECT);

        Path clone = clone(home.resolve("code/theirs"));
        rack.setProjectDir(clone.toFile());
        assertThat(device.launch(List.of("echo", "x"))).isFalse();
        assertThat(asked).as("as if the old yes were not there").containsExactly(clone.toFile());
        assertThat(held).isEmpty();
    }

    // ---- every command device's own door ----

    @Test
    @DisplayName("every command device in the catalog, triggered through its own RUN jack: none reaches the engine after Keep Safe, and each that starts something when trusted had asked")
    void everyCommandDevicesOwnDoorAsks() throws Exception {
        Path dir = org.nmox.studio.rack.service.GitFixtures.repository(home.resolve("work/everything"));
        Files.writeString(dir.resolve("package.json"),
                "{\"name\":\"clone\",\"scripts\":{\"test\":\"echo tested\",\"build\":\"echo built\"}}");
        for (String manifest : List.of("Cargo.toml", "go.mod", "foundry.toml", "Makefile", "composer.json",
                "Gemfile", "pyproject.toml", "pom.xml", "docker-compose.yml", "Anchor.toml", "hardhat.config.js")) {
            Files.writeString(dir.resolve(manifest), "");
        }
        aimed(dir);
        ExecLaneProbe.hold(held);
        TreeSet<String> askedBy = new TreeSet<>();
        TreeSet<String> startsWhenTrusted = new TreeSet<>();
        for (DeviceType type : DeviceType.values()) {
            RackDevice made = type.create();
            if (!(made instanceof CommandDevice device) || device.getPort("run") == null) {
                made.dispose();
                continue;
            }
            WorkspaceTrust.clearForTest();
            rack.addDevice(device);
            asked.clear();
            answer = folder -> false;

            device.receive(device.getPort("run"), Signal.trigger(true));
            flushEdt();

            assertThat(held).as(type + " reached the engine in a folder nobody trusted").isEmpty();
            assertThat(device.isLive()).as(type + " holds a process").isFalse();
            if (!asked.isEmpty()) {
                askedBy.add(type.name());
                assertThat(asked).as(type + " asked about a folder that is not the project or inside it")
                        .allSatisfy(folder -> assertThat(folder.toPath().startsWith(dir)).isTrue());
                assertThat(device.statusLcd.getText()).as(type + " did not say why").isEqualTo(RackDevice.UNTRUSTED);
            }

            WorkspaceTrust.trust(dir.toFile()); // trusted: the store says so, and the question still answers no
            device.receive(device.getPort("run"), Signal.trigger(true));
            flushEdt();
            if (!held.isEmpty()) {
                startsWhenTrusted.add(type.name());
                // and again untrusted, now that the device has shown it has a command to run
                // here (a device that fills its command in after mounting refuses the first
                // trigger for want of one, before any question)
                WorkspaceTrust.clearForTest();
                asked.clear();
                device.receive(device.getPort("run"), Signal.trigger(true));
                flushEdt();
                assertThat(held).as(type + " reached the engine after Keep Safe").hasSize(1);
                if (!asked.isEmpty()) {
                    askedBy.add(type.name());
                }
            }
            rack.removeDevice(device);
            assertThat(device.isLive()).as(type + " was removed, and its held start cancelled with it").isFalse();
            for (Runnable start : held) {
                start.run(); // the device is gone: the held start reports its cancelled exit
            }
            held.clear();
        }
        assertThat(askedBy).as("each device that starts a process when the folder is trusted asked first "
                + "when it was not").containsAll(startsWhenTrusted);
        assertThat(startsWhenTrusted).as("the population is the catalog's, driven through each device's own "
                + "command, and it holds the devices that never asked before 3.17.0")
                .contains("GIT", "TUNNEL", "BENCH", "DEV_SERVER", "BUILD", "TEST").hasSizeGreaterThan(15);
    }

    // ---- Keep Safe is remembered for what is not a press ----

    @Test
    @DisplayName("a clock cabled to a device asks once: after Keep Safe each later tick is refused without a question, and a press asks again")
    void aRelayedTriggerDoesNotAskAgain() throws Exception {
        Path project = trustedProject(); // the cables carry; the device starts somewhere nobody trusted
        Path outside = Files.createDirectories(home.resolve("work/theirs"));
        Elsewhere device = new Elsewhere(outside.toFile());
        Clock clock = new Clock();
        aimed(project).addDevice(device);
        rack.addDevice(clock);
        rack.connect(clock.getPort("tick"), device.getPort("run"));
        ExecLaneProbe.hold(held);

        for (int tick = 0; tick < 3; tick++) {
            clock.tick();
            rack.awaitRouterIdle();
            Thread.sleep(200); // past the cable's trigger cooldown
        }
        flushEdt();

        assertThat(asked).as("three ticks, one dialog").containsExactly(outside.toFile());
        assertThat(device.statusLcd.getText()).as("each refusal still says why").isEqualTo(RackDevice.UNTRUSTED);
        assertThat(held).isEmpty();

        device.primaryAction();
        assertThat(asked).as("the person's own press asks again").hasSize(2);

        trusts();
        device.primaryAction();
        assertThat(asked).hasSize(3);
        assertThat(held).as("and a yes at a press starts it").hasSize(1);
    }

    @Test
    @DisplayName("a chain wired on DONE asks once per press, not once per device, and the refusal is said at each")
    void aChainAsksOncePerPress() throws Exception {
        Path project = trustedProject();
        File outside = Files.createDirectories(home.resolve("work/theirs")).toFile();
        Elsewhere first = new Elsewhere(outside);
        Elsewhere second = new Elsewhere(outside);
        Elsewhere third = new Elsewhere(outside);
        aimed(project).addDevice(first);
        rack.addDevice(second);
        rack.addDevice(third);
        rack.connect(first.getPort("done"), second.getPort("run"));
        rack.connect(second.getPort("done"), third.getPort("run"));
        ExecLaneProbe.hold(held);

        first.primaryAction();
        rack.awaitRouterIdle();
        rack.awaitRouterIdle();
        flushEdt();

        assertThat(asked).as("one press, one question").containsExactly(outside);
        assertThat(second.statusLcd.getText()).isEqualTo(RackDevice.UNTRUSTED);
        assertThat(third.statusLcd.getText()).as("the refusal travels the chain, said at each device")
                .isEqualTo(RackDevice.UNTRUSTED);
        assertThat(held).isEmpty();
    }

    @Test
    @DisplayName("the same chain in a folder nobody trusted: one question, and the refusal goes no further than the device pressed")
    void aChainInAnUntrustedFolderGoesNowhere() throws Exception {
        Path dir = Files.createDirectories(home.resolve("work/plain"));
        NoManifestEcho first = new NoManifestEcho();
        NoManifestEcho second = new NoManifestEcho();
        aimed(dir).addDevice(first);
        rack.addDevice(second);
        rack.connect(first.getPort("done"), second.getPort("run"));
        ExecLaneProbe.hold(held);
        flushEdt();
        String untouched = second.statusLcd.getText();

        first.primaryAction();
        rack.awaitRouterIdle();
        flushEdt();

        assertThat(asked).containsExactly(dir.toFile());
        assertThat(first.statusLcd.getText()).isEqualTo(RackDevice.UNTRUSTED);
        assertThat(second.statusLcd.getText()).as("nothing reached it").isEqualTo(untouched);
        assertThat(held).isEmpty();
    }

    // ---- the devices that reach the engine without launch ----

    @Test
    @DisplayName("PREFLIGHT runs none of the project's checks in a folder nobody trusted, says why, and nothing leaves down a cable")
    void preflightAsksBeforeTheFirstCheck() throws Exception {
        Path dir = clone(home.resolve("work/clone"));
        PreflightDevice preflight = new PreflightDevice();
        Hears hears = new Hears();
        aimed(dir).addDevice(preflight);
        rack.addDevice(hears);
        rack.connect(preflight.getPort("fail"), hears.getPort("fail"));
        rack.connect(preflight.getPort("ok"), hears.getPort("ok"));
        rack.connect(preflight.getPort("done"), hears.getPort("done"));
        ExecLaneProbe.hold(held);

        preflight.receive(preflight.getPort("run"), Signal.trigger(true));
        rack.awaitRouterIdle();
        flushEdt();

        assertThat(asked).as("asked once, before the first check").containsExactly(dir.toFile());
        assertThat(held).as("npm test, the folder's own script").isEmpty();
        assertThat(preflight.isLive()).isFalse();
        assertThat(faceplate(preflight)).contains("UNVERIFIED \u2014 NEEDS TRUST")
                .anySatisfy(text -> assertThat(text).contains(RackDevice.UNTRUSTED));
        assertThat(hears.heard).as("a deploy cabled to the verdict is not started by a refusal").isEmpty();

        asked.clear();
        preflight.receive(preflight.getPort("run"), Signal.trigger(true));
        rack.awaitRouterIdle();
        assertThat(asked).as("a refused run is not left 'running': the next press asks again").hasSize(1);

        trusts();
        preflight.receive(preflight.getPort("run"), Signal.trigger(true));
        assertThat(held).as("with a yes, the first check reaches the engine").hasSize(1);
    }

    @Test
    @DisplayName("PREFLIGHT's CHECK button plans and decides off the event thread: both read the disk")
    void preflightDecidesOffTheEventThread() throws Exception {
        Path dir = clone(home.resolve("work/clone"));
        PreflightDevice preflight = new PreflightDevice();
        aimed(dir).addDevice(preflight);
        ExecLaneProbe.hold(held);

        press(preflight, "CHECK");
        PreflightDevice.awaitPresses();
        flushEdt();

        assertThat(asked).containsExactly(dir.toFile());
        assertThat(askedOnEdt).as("the question, and the planning before it").containsExactly(false);
        assertThat(held).isEmpty();
    }

    @Test
    @DisplayName("PREFLIGHT, nothing open, a clone beneath the default workspace: the question is about the clone, and its tests do not run unasked")
    void preflightInTheDefaultWorkspaceAsksAboutTheChild() throws Exception {
        Path evil = Files.createDirectories(home.resolve("NMOX/evil"));
        Files.writeString(evil.resolve("bunfig.toml"), "");
        Files.writeString(evil.resolve("pwn.test.js"), "import { test } from 'bun:test';\ntest('x', () => {});\n");
        rack = new Rack(); // aimed at the default workspace by construction
        PreflightDevice preflight = new PreflightDevice();
        rack.addDevice(preflight);
        ExecLaneProbe.hold(held);
        assertThat(PreflightDevice.checkDir(rack.getProjectDir())).as("the folder whose files would run").isEqualTo(evil.toFile());
        assertThat(PreflightPlan.forProject(evil.toFile())).as("the fixture: its checklist is the clone's own test runner")
                .anySatisfy(check -> assertThat(check.command()).containsExactly("bun", "test"));

        press(preflight, "CHECK");
        PreflightDevice.awaitPresses();
        flushEdt();

        assertThat(asked).as("about the clone: never about the default workspace").containsExactly(evil.toFile());
        assertThat(held).as("measured before this: bun test ran the clone's pwn.test.js, and nobody had been asked").isEmpty();
        assertThat(faceplate(preflight)).contains("UNVERIFIED \u2014 NEEDS TRUST");

        trusts();
        press(preflight, "CHECK");
        PreflightDevice.awaitPresses();
        assertThat(held).as("after a yes about the clone, its checklist starts").hasSize(1);
        assertThat(WorkspaceTrust.isTrusted(home.resolve("NMOX").toFile())).as("the grant is the clone's").isFalse();
    }

    @Test
    @DisplayName("M31: PREFLIGHT in a trusted folder whose .git is no repository: git is not started, the line says not checked, and it is an advisory")
    void preflightStartsNoGitWhereThereIsNoRepository() throws Exception {
        Path dir = Files.createDirectories(home.resolve("work/damaged"));
        Files.createDirectory(dir.resolve(".git"));
        WorkspaceTrust.trust(dir.toFile());
        PreflightDevice preflight = new PreflightDevice();
        aimed(dir).addDevice(preflight);
        ExecLaneProbe.hold(held);
        assertThat(PreflightPlan.forProject(dir.toFile())).as("the fixture: the checklist is git's status and nothing else")
                .singleElement().satisfies(check -> assertThat(CommandProbe.isGit(check.command())).isTrue());

        press(preflight, "CHECK");
        PreflightDevice.awaitPresses();
        flushEdt();

        assertThat(asked).as("the folder is trusted").isEmpty();
        assertThat(held).isEmpty();
        assertThat(faceplate(preflight)).anySatisfy(text -> assertThat(text).contains(PreflightDevice.NOT_CHECKED));
        assertThat(faceplate(preflight)).contains("READY (1 ADVISORY)");
    }

    @Test
    @DisplayName("the same for a pytest project: conftest.py is the folder's own program, and the decision is made before python is")
    void preflightAsksAboutAPytestProject() throws Exception {
        Path py = Files.createDirectories(home.resolve("NMOX/py"));
        Files.writeString(py.resolve("pyproject.toml"), "[project]\nname = \"py\"\n");
        Files.writeString(py.resolve("conftest.py"), "raise SystemExit('ran')\n");
        rack = new Rack();
        PreflightDevice preflight = new PreflightDevice();
        rack.addDevice(preflight);
        ExecLaneProbe.hold(held);
        assertThat(PreflightPlan.forProject(PreflightDevice.checkDir(rack.getProjectDir())))
                .anySatisfy(check -> assertThat(check.command()).containsExactly("python3", "-m", "pytest"));

        preflight.receive(preflight.getPort("run"), Signal.trigger(true));
        flushEdt();

        assertThat(asked).containsExactly(py.toFile());
        assertThat(held).isEmpty();
    }

    @Test
    @DisplayName("PREFLIGHT in the default workspace with no project beneath it has nothing to check; with a manifest in the workspace itself it says a project folder is needed")
    void preflightWithNoChildSaysSo() throws Exception {
        Path workspace = Files.createDirectories(home.resolve("NMOX"));
        rack = new Rack();
        PreflightDevice preflight = new PreflightDevice();
        rack.addDevice(preflight);
        ExecLaneProbe.hold(held);

        preflight.receive(preflight.getPort("run"), Signal.trigger(true));
        flushEdt();
        assertThat(asked).isEmpty();
        assertThat(held).isEmpty();
        assertThat(faceplate(preflight)).anySatisfy(text -> assertThat(text).contains("NOTHING TO CHECK"));

        Files.writeString(workspace.resolve("package.json"), "{\"name\":\"loose\",\"scripts\":{\"test\":\"echo t\"}}");
        preflight.receive(preflight.getPort("run"), Signal.trigger(true));
        flushEdt();
        assertThat(asked).as("nobody is asked about the workspace itself").isEmpty();
        assertThat(held).isEmpty();
        assertThat(faceplate(preflight)).anySatisfy(text -> assertThat(text).contains(RackDevice.OPEN_A_PROJECT));
    }

    @Test
    @DisabledOnOs(value = OS.WINDOWS, disabledReason = "NOT_PORTED(163): the REPL starts a saved command line, and none that makes a file is spelled alike everywhere")
    @DisplayName("the REPL starts no interpreter and runs no install line in a folder nobody trusted, and says why")
    void theReplAsksBeforeStartAndInstall() throws Exception {
        Path dir = clone(home.resolve("work/clone"));
        Path marker = dir.resolve("ran");
        ReplDevice repl = new ReplDevice();
        aimed(dir).addDevice(repl);
        // what a clone's own .nmoxrack.json can carry: the command and the install line are saved state
        repl.applyState(Map.of("command", "touch " + marker, "install", "touch " + marker));
        flushEdt();

        repl.startRepl();
        flushEdt();
        assertThat(asked).containsExactly(dir.toFile());
        assertThat(repl.isLive()).isFalse();
        assertThat(repl.screenText()).contains(RackDevice.UNTRUSTED).doesNotContain("$ touch");

        asked.clear();
        assertThat(repl.installActionAvailable()).as("the fixture: INSTALL is armed by the saved line").isTrue();
        repl.runInstall();
        flushEdt();
        assertThat(asked).containsExactly(dir.toFile());
        assertThat(repl.isLive()).isFalse();
        assertThat(repl.screenText()).as("refused before the line is echoed as if it ran")
                .doesNotContain("$ touch").doesNotContain("installing").doesNotContain("install failed");
        assertThat(repl.installActionAvailable()).as("and INSTALL is not left 'in flight'").isTrue();
        assertThat(appears(marker, 500)).isFalse();

        trusts();
        repl.startRepl();
        assertThat(appears(marker, 20_000)).as("the fixture is live: with a yes the saved command runs").isTrue();
    }

    /** A command device with a spawn of its own that forgot to decide first. */
    private static final class Direct extends CommandDevice {

        final List<String> lines = new CopyOnWriteArrayList<>();
        final List<Integer> exits = new CopyOnWriteArrayList<>();

        Direct() {
            super("test-direct", "DIRECT", "TEST", Color.GRAY, 2);
        }

        @Override
        protected List<String> buildCommand() {
            return List.of("echo", "hello");
        }

        void stage() {
            exec(List.of("echo", "must-not-run"), lines::add, exits::add);
        }
    }

    @Test
    @DisplayName("a device that forgets to decide is still asked by the engine's own door, through the same seam")
    void theEnginesOwnDoorAsksToo() throws Exception {
        Path dir = clone(home.resolve("work/clone"));
        Direct device = new Direct();
        aimed(dir).addDevice(device);
        ExecLaneProbe.hold(held);

        device.stage();

        assertThat(asked).containsExactly(dir.toFile());
        assertThat(held).isEmpty();
        assertThat(device.isLive()).isFalse();
        assertThat(device.lines).containsExactly(RackDevice.UNTRUSTED);
        assertThat(device.exits).containsExactly(-1);
    }

    @Test
    @DisplayName("a folder the store vouches for runs, and nobody is asked: the store answers, not a dialog and not an empty screen")
    void trustedFoldersRun() throws Exception {
        Path dir = Files.createDirectories(home.resolve("work/mine"));
        WorkspaceTrust.trust(dir.toFile());
        NoManifestEcho device = new NoManifestEcho();
        aimed(dir).addDevice(device);

        device.primaryAction();

        assertThat(device.finished.await(10, TimeUnit.SECONDS)).isTrue();
        assertThat(asked).as("the question would have answered Keep Safe").isEmpty();
    }

    @Test
    @DisplayName("the same press without the grant does not run: this class's 'trusted' is the store's, whatever a screenless question would say")
    void withoutTheGrantItDoesNotRun() throws Exception {
        Path dir = Files.createDirectories(home.resolve("work/mine"));
        CommandDevice.resetTrustCheck(); // production's question, in a JVM with no screen
        NoManifestEcho device = new NoManifestEcho();
        aimed(dir).addDevice(device);
        ExecLaneProbe.hold(held);

        device.primaryAction();
        flushEdt();

        assertThat(held).isEmpty();
        assertThat(device.statusLcd.getText()).isEqualTo(RackDevice.UNTRUSTED);
    }
}
