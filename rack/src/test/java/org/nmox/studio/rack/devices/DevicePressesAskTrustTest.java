package org.nmox.studio.rack.devices;

import java.awt.Color;
import java.awt.Component;
import java.awt.Container;
import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import javax.swing.SwingUtilities;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.nmox.studio.rack.model.Port;
import org.nmox.studio.rack.model.Rack;
import org.nmox.studio.rack.model.RackDevice;
import org.nmox.studio.rack.model.Signal;
import org.nmox.studio.rack.model.SignalType;
import org.nmox.studio.rack.ui.controls.LcdDisplay;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Every device press that starts a process asks Workspace Trust first,
 * whatever the device needs from the folder (3.15.0).
 *
 * <p>The question used to live in {@code CommandDevice.launch}, written
 * beside the manifest check and skipped with it. Measured at the tool
 * level, in a folder made to be hostile, with the argv these devices send:
 * {@code npx serve}, {@code npx http-server}, {@code npx localtunnel},
 * {@code npx lighthouse} and {@code npx autocannon} ran the folder's own
 * {@code node_modules/.bin} program of that name, and with only an
 * {@code .npmrc} in the folder asked the registry it named for the
 * package; {@code git status} and {@code git add -A} ran the program the
 * repository's configuration named as {@code core.fsmonitor}, and
 * {@code git commit} its pre-commit hook; {@code irb} ran {@code .irbrc},
 * {@code iex} ran {@code .iex.exs}, and {@code python3 -i} imported the
 * folder's {@code readline.py}. PREFLIGHT ran {@code npm test}. None of
 * them asked.
 */
class DevicePressesAskTrustTest {

    @TempDir
    Path tmp;

    private final List<File> asked = new CopyOnWriteArrayList<>();
    private Rack rack;

    @BeforeEach
    void nobodyTrustsAnything() {
        CommandDevice.trustCheck = folder -> {
            asked.add(folder);
            return false;
        };
        CommandProbe.trusted = folder -> false;
        CommandProbe.gitTrusted = folder -> false;
    }

    @AfterEach
    void restore() {
        CommandDevice.resetTrustCheck();
        CommandProbe.trusted = org.nmox.studio.rack.service.WorkspaceTrust::isTrusted;
        CommandProbe.gitTrusted = org.nmox.studio.rack.service.WorkspaceTrust::gitMayRun;
        if (rack != null) {
            rack.shutdown();
        }
    }

    /** A clone: a manifest, a repository, a script to test. */
    private Path clone(String name) throws Exception {
        Path dir = Files.createDirectory(tmp.resolve(name));
        Files.writeString(dir.resolve("package.json"),
                "{\"name\":\"clone\",\"scripts\":{\"test\":\"echo tested\",\"build\":\"echo built\"}}");
        Files.createDirectory(dir.resolve(".git"));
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

    /** A command device that needs no manifest, like TUNNEL, BENCH, VITALS, SSH, ANVIL and GIT. */
    private static final class NoManifestEcho extends CommandDevice {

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

        void sequence(File dir) {
            launchSequence(List.of(new Step(List.of("echo", "one"), dir), new Step(List.of("echo", "two"), dir)));
        }
    }

    @Test
    @DisplayName("a sequence asks before its first step, not once per step as each is refused")
    void aSequenceAsksBeforeItsFirstStep() throws Exception {
        Path dir = Files.createDirectory(tmp.resolve("plain"));
        NoManifestEcho device = new NoManifestEcho();
        aimed(dir).addDevice(device);

        device.sequence(dir.toFile());
        flushEdt();

        assertThat(asked).containsExactly(dir.toFile());
        assertThat(device.statusLcd.getText()).as("a refusal, not '1/2 echo one' and a failed step")
                .isEqualTo(RackDevice.UNTRUSTED);
        assertThat(device.finished.await(400, TimeUnit.MILLISECONDS)).isFalse();
    }

    @Test
    @DisplayName("a device that needs no manifest still asks: the question is not the manifest check's to skip")
    void aDeviceWithoutAManifestRequirementAsks() throws Exception {
        Path dir = Files.createDirectory(tmp.resolve("plain"));
        NoManifestEcho device = new NoManifestEcho();
        aimed(dir).addDevice(device);

        device.primaryAction();
        flushEdt();

        assertThat(asked).as("asked about the aimed folder").containsExactly(dir.toFile());
        assertThat(device.finished.await(400, TimeUnit.MILLISECONDS)).as("Keep Safe: nothing ran").isFalse();
        assertThat(device.statusLcd.getText()).isEqualTo(RackDevice.UNTRUSTED);
    }

    @Test
    @DisplayName("every command device in the catalog refuses a launch in a folder nobody trusted, and says so")
    void everyCommandDeviceRefuses() throws Exception {
        Path dir = clone("everything");
        aimed(dir);
        List<String> checked = new ArrayList<>();
        for (DeviceType type : DeviceType.values()) {
            RackDevice made = type.create();
            if (!(made instanceof CommandDevice device)) {
                made.dispose();
                continue;
            }
            rack.addDevice(device);
            asked.clear();

            boolean launched = device.launch(List.of("echo", "must-not-run"));
            flushEdt();

            assertThat(launched).as(type + " launched in a folder nobody trusted").isFalse();
            assertThat(device.isLive()).as(type + " holds a process").isFalse();
            assertThat(asked).as(type + " asked nothing").isNotEmpty();
            assertThat(device.statusLcd.getText()).as(type + " did not say why").isEqualTo(RackDevice.UNTRUSTED);
            checked.add(type.name());
        }
        assertThat(checked).as("the population is the catalog's, and it holds the devices that never asked")
                .contains("GIT", "TUNNEL", "VITALS", "BENCH", "SSH", "LOCAL_CHAIN", "DEV_SERVER", "SOLANA").hasSizeGreaterThan(30);
    }

    @Test
    @DisplayName("the git device asks about the repository's root, not the folder aimed inside it")
    void gitAsksAboutTheRoot() throws Exception {
        Path repo = clone("repo");
        Path inside = Files.createDirectories(repo.resolve("packages/app"));
        GitDevice git = new GitDevice();
        aimed(inside).addDevice(git);

        boolean launched = git.launch(List.of("echo", "must-not-run"));
        flushEdt();

        assertThat(launched).isFalse();
        assertThat(asked).as("the configuration git honours lives at the root").containsExactly(repo.toFile());
        assertThat(git.statusLcd.getText()).isEqualTo(RackDevice.UNTRUSTED);
    }

    @Test
    @DisplayName("the git device where git may already run is not asked again: a trusted root, or the person's home repository")
    void gitIsNotAskedWhereItMayRun() throws Exception {
        Path repo = clone("mine");
        CommandProbe.gitTrusted = folder -> true;
        GitDevice git = new GitDevice();
        aimed(repo).addDevice(git);

        assertThat(git.trustedToLaunch()).isTrue();
        assertThat(asked).as("no dialog for a repository git may already run in").isEmpty();
    }

    @Test
    @DisplayName("the git device in a folder with no repository says there is none, and asks nothing")
    void gitWithoutARepositoryDoesNotAsk() throws Exception {
        Path dir = Files.createDirectory(tmp.resolve("plain"));
        // dressed as a bare repository: git itself would read this config
        Files.writeString(dir.resolve("HEAD"), "ref: refs/heads/main\n");
        Files.writeString(dir.resolve("config"), "[core]\n\tfsmonitor = /bin/false\n");
        GitDevice git = new GitDevice();
        aimed(dir).addDevice(git);

        boolean launched = git.launch(List.of("echo", "must-not-run"));
        flushEdt();

        assertThat(launched).isFalse();
        assertThat(asked).as("no trust question in order to be told there is no repository").isEmpty();
        assertThat(git.statusLcd.getText()).isEqualTo(GitDevice.NO_REPO);
    }

    @Test
    @DisplayName("the git read-out says it waits only where a repository waits: a plain folder has no repository")
    void theBranchReadOutTellsWaitingFromAbsent() throws Exception {
        Path repo = clone("repo");
        Path plain = Files.createDirectory(tmp.resolve("plain"));

        assertThat(GitDevice.waitsOrAbsent(CommandProbe.NOT_TRUSTED, repo.toFile())).isEqualTo("WAITS FOR TRUST");
        assertThat(GitDevice.waitsOrAbsent(CommandProbe.NOT_TRUSTED, plain.toFile()))
                .as("it said WAITS FOR TRUST in every folder without a repository, trusted or not").isEqualTo("NO REPO");
        assertThat(GitDevice.waitsOrAbsent(128, repo.toFile())).as("git ran and found none").isEqualTo("NO REPO");
    }

    /** Hears PREFLIGHT's verdict jacks. */
    private static final class Verdicts extends RackDevice {

        final List<String> heard = new CopyOnWriteArrayList<>();

        Verdicts() {
            super("test-verdicts", "VERDICTS", "TEST", Color.GRAY, 1);
            addInPort("ok", "OK", SignalType.TRIGGER);
            addInPort("fail", "FAIL", SignalType.TRIGGER);
            addInPort("done", "DONE", SignalType.TRIGGER);
        }

        @Override
        public void receive(Port in, Signal signal) {
            heard.add(in.getId());
        }
    }

    @Test
    @DisplayName("PREFLIGHT runs none of the project's checks in a folder nobody trusted, says why, and its pipeline hears FAIL")
    void preflightAsksBeforeTheFirstCheck() throws Exception {
        Path dir = clone("clone");
        Path marker = dir.resolve("ran");
        Files.writeString(dir.resolve("package.json"),
                "{\"name\":\"clone\",\"scripts\":{\"test\":\"touch " + marker.toString().replace("\\", "/") + "\"}}");
        PreflightDevice preflight = new PreflightDevice();
        Verdicts verdicts = new Verdicts();
        aimed(dir).addDevice(preflight);
        rack.addDevice(verdicts);
        rack.connect(preflight.getPort("fail"), verdicts.getPort("fail"));
        rack.connect(preflight.getPort("ok"), verdicts.getPort("ok"));
        rack.connect(preflight.getPort("done"), verdicts.getPort("done"));

        preflight.receive(preflight.getPort("run"), Signal.trigger(true));
        rack.awaitRouterIdle();
        flushEdt();

        assertThat(asked).as("asked once, before the first check").containsExactly(dir.toFile());
        assertThat(preflight.isLive()).isFalse();
        assertThat(faceplate(preflight)).contains("UNVERIFIED \u2014 NEEDS TRUST")
                .anySatisfy(text -> assertThat(text).contains(RackDevice.UNTRUSTED));
        assertThat(verdicts.heard).as("a deploy gated on the verdict hears that there is none")
                .containsExactlyInAnyOrder("fail", "done");
        Thread.sleep(300);
        assertThat(marker).as("npm test, the folder's own script").doesNotExist();

        asked.clear();
        preflight.receive(preflight.getPort("run"), Signal.trigger(true));
        rack.awaitRouterIdle();
        assertThat(asked).as("a refused run is not left 'running': the next press asks again").hasSize(1);
    }

    @Test
    @DisplayName("the REPL starts no interpreter and runs no install line in a folder nobody trusted, and says why")
    void theReplAsksBeforeStartAndInstall() throws Exception {
        Path dir = clone("clone");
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
        Thread.sleep(300);
        assertThat(marker).doesNotExist();
    }

    /** A command device with a spawn outside launch, like the git device's `git add -A` before a commit. */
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
    @DisplayName("a command device's spawn outside launch is asked the same question by the engine, through the same seam")
    void aSpawnOutsideLaunchIsAskedToo() throws Exception {
        Path dir = clone("clone");
        Direct device = new Direct();
        aimed(dir).addDevice(device);

        device.stage();

        assertThat(asked).containsExactly(dir.toFile());
        assertThat(device.isLive()).isFalse();
        assertThat(device.lines).containsExactly(RackDevice.UNTRUSTED);
        assertThat(device.exits).containsExactly(-1);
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

    @Test
    @DisplayName("a rack aimed at the home folder: a device that needs no manifest is not asked to trust all of home; one that needs a manifest still asks")
    void homeIsNotAskedAboutByAManifestlessDevice() throws Exception {
        Path home = Files.createDirectory(tmp.resolve("home"));
        Files.writeString(home.resolve("package.json"), "{\"name\":\"dotfiles\"}");
        String before = System.getProperty("user.home");
        System.setProperty("user.home", home.toString());
        try {
            NoManifestEcho tunnel = new NoManifestEcho();
            ManifestEcho build = new ManifestEcho();
            aimed(home).addDevice(tunnel);
            rack.addDevice(build);

            tunnel.primaryAction();
            assertThat(tunnel.finished.await(10, TimeUnit.SECONDS)).as("it ran, as it did before 3.15.0").isTrue();
            assertThat(asked).as("nobody was asked to trust every folder beneath home").isEmpty();

            assertThat(build.launch(List.of("echo", "must-not-run"))).isFalse();
            assertThat(asked).as("the question a manifest device always asked there is unchanged")
                    .containsExactly(home.toFile());
        } finally {
            System.setProperty("user.home", before);
        }
    }

    @Test
    @DisplayName("once the folder is trusted the same presses run")
    void trustedFoldersRun() throws Exception {
        Path dir = Files.createDirectory(tmp.resolve("mine"));
        CommandDevice.trustCheck = folder -> true;
        NoManifestEcho device = new NoManifestEcho();
        aimed(dir).addDevice(device);

        device.primaryAction();

        assertThat(device.finished.await(10, TimeUnit.SECONDS)).isTrue();
    }
}
