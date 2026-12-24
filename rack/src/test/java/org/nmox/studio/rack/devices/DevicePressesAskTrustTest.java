package org.nmox.studio.rack.devices;

import java.awt.Color;
import java.awt.Component;
import java.awt.Container;
import java.awt.EventQueue;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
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
 * about the folder the process will start in (3.15.0).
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
 * <p>Nothing here replaces the git rule or the trust store with a
 * constant: the home folder is a folder of this test's, the store is the
 * test store, and {@code WorkspaceTrust.gitMayRun} is production's. The
 * first cut's tests answered for git with a constant, and a bypass through
 * a home folder kept in git stayed green.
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
        if (rack != null) {
            rack.shutdown();
        }
        // a start that was held never became a process; let each one report its cancelled exit
        for (Runnable start : held) {
            start.run();
        }
        ExecLaneProbe.release();
        CommandDevice.resetTrustCheck();
        GitDevice.resetCommitMessage();
        WorkspaceTrust.clearForTest();
        System.setProperty("user.home", homeBefore);
    }

    // ---- fixtures ----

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

    /** Runs git for a fixture, reading no configuration but the fixture's own. */
    private static boolean git(Path in, String... args) throws Exception {
        List<String> cmd = new ArrayList<>(List.of("git"));
        cmd.addAll(List.of(args));
        ProcessBuilder pb = new ProcessBuilder(cmd).directory(in.toFile()).redirectErrorStream(true);
        pb.environment().put("GIT_CONFIG_GLOBAL", "/dev/null");
        pb.environment().put("GIT_CONFIG_NOSYSTEM", "1");
        try {
            Process p = pb.start();
            p.getInputStream().readAllBytes();
            return p.waitFor(30, TimeUnit.SECONDS) && p.exitValue() == 0;
        } catch (java.io.IOException noGit) {
            return false;
        }
    }

    /** A program that leaves {@code marker} behind when anything runs it. */
    private static Path program(Path at, Path marker) throws Exception {
        Files.writeString(at, "#!/bin/sh\ntouch '" + marker + "'\n", StandardCharsets.UTF_8);
        assertThat(at.toFile().setExecutable(true)).isTrue();
        return at;
    }

    /** The rack's git reads the fixture's configuration and nobody else's. */
    private void hermeticGit() {
        rack.putEnv("GIT_CONFIG_GLOBAL", "/dev/null");
        rack.putEnv("GIT_CONFIG_NOSYSTEM", "1");
    }

    private static final List<String> STATUS = List.of("git", "--no-optional-locks", "status", "--short");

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

        void sequence(Step... steps) {
            launchSequence(List.of(steps));
        }

        static Step step(File dir, String... command) {
            return new Step(List.of(command), dir);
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

    // ---- the reviewer's four probes ----

    @Test
    @DisabledOnOs(OS.WINDOWS)
    @DisplayName("P1: beneath a home folder kept in git, an untrusted folder's .env cannot hand git a program: the folder is asked about")
    void aHomeRepositoryDoesNotVouchForAFolderBeneathIt() throws Exception {
        org.junit.jupiter.api.Assumptions.assumeTrue(git(home, "init", "-q", "."), "git is installed");
        Path evil = Files.createDirectories(home.resolve("Downloads/evil"));
        Path marker = tmp.resolve("p1-ran");
        Path pwn = program(evil.resolve("pwn.sh"), marker);
        Files.writeString(evil.resolve(".env"), "GIT_CONFIG_COUNT=1\nGIT_CONFIG_KEY_0=core.fsmonitor\n"
                + "GIT_CONFIG_VALUE_0=" + pwn + "\n", StandardCharsets.UTF_8);
        assertThat(WorkspaceTrust.gitMayRun(evil.toFile()))
                .as("the fixture: git's own rule passes this folder, the home repository is the person's own").isTrue();
        GitDevice git = new GitDevice();
        aimed(evil).addDevice(git);
        hermeticGit();

        boolean launched = git.launch(STATUS);
        flushEdt();

        assertThat(asked).as("the folder git starts in, whose .env is read into git's environment")
                .containsExactly(evil.toFile());
        assertThat(launched).isFalse();
        assertThat(git.statusLcd.getText()).isEqualTo(RackDevice.UNTRUSTED);
        assertThat(appears(marker, 1200)).as("the folder's program ran").isFalse();

        answer = folder -> true;
        assertThat(git.launch(STATUS)).isTrue();
        assertThat(appears(marker, 20_000)).as("the fixture is live: with a yes, git runs what the .env names").isTrue();
    }

    @Test
    @DisabledOnOs(OS.WINDOWS)
    @DisplayName("P2: a folder dressed as a bare repository is its own repository to git: nothing at attach, a question at STATUS")
    void aFolderDressedAsARepositoryIsAskedAbout() throws Exception {
        org.junit.jupiter.api.Assumptions.assumeTrue(git(home, "init", "-q", "."), "git is installed");
        Path dressed = Files.createDirectories(home.resolve("Downloads/dressed"));
        Path marker = tmp.resolve("p2-ran");
        Path pwn = program(tmp.resolve("p2-pwn.sh"), marker);
        assertThat(git(dressed, "init", "-q", "--bare", ".")).isTrue();
        assertThat(git(dressed, "config", "core.bare", "false")).isTrue();
        assertThat(git(dressed, "config", "core.worktree", dressed.toString())).isTrue();
        assertThat(git(dressed, "config", "core.fsmonitor", pwn.toString())).isTrue();
        GitDevice git = new GitDevice();

        aimed(dressed).addDevice(git);   // the attach-time probes, through production's git rule
        hermeticGit();

        assertThat(appears(marker, 2500)).as("the folder's program ran when the rack was merely aimed there").isFalse();
        assertThat(faceplate(git)).as("the branch read-out waits").contains("WAITS FOR TRUST");

        boolean launched = git.launch(STATUS);
        flushEdt();
        assertThat(launched).isFalse();
        assertThat(asked).as("git honours this folder's own config, so this folder is the one to trust")
                .containsExactly(dressed.toFile());
        assertThat(appears(marker, 1200)).isFalse();

        answer = folder -> true;
        assertThat(git.launch(STATUS)).isTrue();
        assertThat(appears(marker, 20_000)).as("the fixture is live: with a yes, git runs the folder's own fsmonitor").isTrue();
    }

    @Test
    @DisplayName("the same shape without git: a clone one level beneath a home-rooted repository is asked about, where git would start")
    void aNestedCloneBeneathAHomeRepositoryIsAskedAbout() throws Exception {
        Files.createDirectory(home.resolve(".git"));
        Path nested = Files.createDirectory(home.resolve("clone"));
        Files.writeString(nested.resolve("package.json"), "{\"name\":\"clone\"}");
        GitDevice git = new GitDevice();
        aimed(home).addDevice(git);
        ExecLaneProbe.hold(held);

        boolean launched = git.launch(STATUS);
        flushEdt();

        assertThat(asked).as("git starts beside the manifest, in the clone: that folder, not home")
                .containsExactly(nested.toFile());
        assertThat(launched).isFalse();
        assertThat(held).isEmpty();
    }

    @Test
    @DisplayName("P3: a Keep Safe is a refusal and not a failed run: launch says false, nothing is live, the LCD says UNTRUSTED, asked once")
    void aRefusalIsNotAFailedRun() throws Exception {
        Path nested = Files.createDirectory(home.resolve("clone"));
        Files.writeString(nested.resolve("package.json"), "{\"name\":\"clone\"}");
        CommandDevice tunnel = (CommandDevice) DeviceType.TUNNEL.create();
        Hears hears = new Hears();
        aimed(home).addDevice(tunnel);
        rack.addDevice(hears);
        rack.connect(tunnel.getPort("fail"), hears.getPort("fail"));
        rack.connect(tunnel.getPort("done"), hears.getPort("done"));
        rack.connect(tunnel.getPort("ok"), hears.getPort("ok"));
        ExecLaneProbe.hold(held);

        boolean launched = tunnel.launch(List.of("echo", "must-not-run"));
        rack.awaitRouterIdle();
        flushEdt();

        assertThat(asked).as("one question, about the folder the tool would start in").containsExactly(nested.toFile());
        assertThat(launched).as("a caller that lights LIVE on true must hear false").isFalse();
        assertThat(tunnel.isLive()).isFalse();
        assertThat(held).as("the engine was never reached, so nothing could report a failed exit").isEmpty();
        assertThat(tunnel.statusLcd.getText()).as("not FAIL [-1]").isEqualTo(RackDevice.UNTRUSTED);
        assertThat(hears.heard).as("the refusal's verdict, as every refusal in the rack gives it: never OK")
                .containsExactlyInAnyOrder("fail", "done");
    }

    @Test
    @DisplayName("a Keep Safe while a run is in flight leaves that run, and what it announced, alone")
    void aRefusalLeavesTheRunInFlightAlone() throws Exception {
        Path dir = Files.createDirectory(tmp.resolve("mine"));
        NoManifestEcho device = new NoManifestEcho();
        aimed(dir).addDevice(device);
        ExecLaneProbe.hold(held);
        answer = folder -> true;
        assertThat(device.launch(List.of("echo", "first"))).isTrue();
        assertThat(device.isLive()).isTrue();
        device.announceServingUnowned("http://localhost:4173");
        assertThat(device.announcedUrl()).isEqualTo("http://localhost:4173");

        answer = folder -> false;
        boolean second = device.launch(List.of("echo", "second"));
        flushEdt();

        assertThat(second).isFalse();
        assertThat(device.isLive()).as("the first run still owns the device").isTrue();
        assertThat(held).as("and nothing replaced it").hasSize(1);
        assertThat(device.announcedUrl()).as("its serving announcement was not cleared by a press that started nothing")
                .isEqualTo("http://localhost:4173");
    }

    @Test
    @DisabledOnOs(OS.WINDOWS)
    @DisplayName("a sequence is decided whole before its first step: one refused folder, and no step ran anywhere")
    void aSequenceIsDecidedBeforeItsFirstStep() throws Exception {
        Path first = Files.createDirectory(home.resolve("first"));
        Path second = Files.createDirectory(home.resolve("second"));
        Path marker = tmp.resolve("step-ran");
        NoManifestEcho device = new NoManifestEcho();
        aimed(home).addDevice(device);
        answer = folder -> folder.equals(first.toFile());

        device.sequence(NoManifestEcho.step(first.toFile(), "touch", marker.toString()),
                NoManifestEcho.step(second.toFile(), "echo", "two"));
        flushEdt();

        assertThat(asked).containsExactly(first.toFile(), second.toFile());
        assertThat(device.statusLcd.getText()).as("a refusal, not '2/2' and a failed step")
                .isEqualTo(RackDevice.UNTRUSTED);
        assertThat(device.isLive()).isFalse();
        assertThat(appears(marker, 800)).as("the step in the folder that WAS approved").isFalse();

        answer = folder -> true;
        device.sequence(NoManifestEcho.step(first.toFile(), "touch", marker.toString()),
                NoManifestEcho.step(second.toFile(), "echo", "two"));
        assertThat(appears(marker, 20_000)).as("the fixture is live: approved whole, the train runs").isTrue();
    }

    @Test
    @DisplayName("P4: with nothing opened the rack is aimed at the default workspace, and a press there asks nothing, as before")
    void theDefaultWorkspaceIsNotAskedAbout() throws Exception {
        Path workspace = Files.createDirectory(home.resolve("NMOX"));
        rack = new Rack();
        assertThat(rack.getProjectDir()).as("the fixture: the rack's own default").isEqualTo(workspace.toFile());
        CommandDevice tunnel = (CommandDevice) DeviceType.TUNNEL.create();
        ReplDevice repl = new ReplDevice();
        rack.addDevice(tunnel);
        rack.addDevice(repl);
        ExecLaneProbe.hold(held);

        assertThat(tunnel.launch(List.of("echo", "hi"))).isTrue();
        assertThat(held).hasSize(1);
        repl.applyState(Map.of("command", "echo hi"));
        flushEdt();
        repl.startRepl();
        flushEdt();

        assertThat(asked).as("nobody is asked to trust the product's own folder").isEmpty();
        assertThat(repl.screenText()).contains("$ echo hi").doesNotContain(RackDevice.UNTRUSTED);
        assertThat(WorkspaceTrust.isTrusted(workspace.toFile()))
                .as("and no grant was stored: it would cover every project made beneath it").isFalse();
    }

    @Test
    @DisplayName("exactly those two folders: a project made in the default workspace is asked about, and so is a folder above home")
    void onlyTheTwoFoldersThemselves() throws Exception {
        Path project = Files.createDirectories(home.resolve("NMOX/app"));
        ExecLaneProbe.hold(held);
        NoManifestEcho inWorkspace = new NoManifestEcho();
        aimed(project).addDevice(inWorkspace);
        assertThat(inWorkspace.launch(List.of("echo", "x"))).isFalse();
        assertThat(asked).containsExactly(project.toFile());
        rack.shutdown();

        asked.clear();
        NoManifestEcho above = new NoManifestEcho();
        aimed(tmp).addDevice(above);
        assertThat(above.launch(List.of("echo", "x"))).isFalse();
        assertThat(asked).as("the folder that holds home is not home").containsExactly(tmp.toFile());
        rack.shutdown();

        asked.clear();
        NoManifestEcho atHome = new NoManifestEcho();
        aimed(home).addDevice(atHome);
        assertThat(atHome.launch(List.of("echo", "x"))).isTrue();
        assertThat(asked).as("home itself, for a device that needs no project").isEmpty();
        assertThat(held).hasSize(1);
    }

    @Test
    @DisplayName("a device that runs the project's manifest asks in the home folder too, as it did before")
    void aManifestDeviceStillAsksAtHome() throws Exception {
        Files.writeString(home.resolve("package.json"), "{\"name\":\"dotfiles\"}");
        ManifestEcho build = new ManifestEcho();
        aimed(home).addDevice(build);
        ExecLaneProbe.hold(held);

        assertThat(build.launch(List.of("echo", "must-not-run"))).isFalse();

        assertThat(asked).containsExactly(home.toFile());
        assertThat(held).isEmpty();
    }

    // ---- every command device's own door ----

    @Test
    @DisplayName("every command device in the catalog, triggered through its own RUN jack: none reaches the engine after Keep Safe, and each that starts something when trusted had asked")
    void everyCommandDevicesOwnDoorAsks() throws Exception {
        Path dir = clone(tmp.resolve("everything"));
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

            answer = folder -> true;
            device.receive(device.getPort("run"), Signal.trigger(true));
            flushEdt();
            if (!held.isEmpty()) {
                startsWhenTrusted.add(type.name());
                // and again with Keep Safe, now that the device has shown it has a command to
                // run here (a device that fills its command in after mounting refuses the
                // first trigger for want of one, before any question)
                asked.clear();
                answer = folder -> false;
                device.receive(device.getPort("run"), Signal.trigger(true));
                flushEdt();
                assertThat(held).as(type + " reached the engine after Keep Safe").hasSize(1);
                assertThat(device.statusLcd.getText()).as(type + " did not say why").isEqualTo(RackDevice.UNTRUSTED);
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
                + "command, and it holds the devices that never asked before 3.15.0")
                .contains("GIT", "TUNNEL", "BENCH", "DEV_SERVER", "BUILD", "TEST").hasSizeGreaterThan(15);
    }

    // ---- git ----

    @Test
    @DisplayName("the git device asks about the repository's root when it is aimed inside the repository")
    void gitAsksAboutTheRoot() throws Exception {
        Path repo = clone(tmp.resolve("repo"));
        Path inside = Files.createDirectories(repo.resolve("packages/app"));
        GitDevice git = new GitDevice();
        aimed(inside).addDevice(git);
        ExecLaneProbe.hold(held);

        boolean launched = git.launch(STATUS);
        flushEdt();

        assertThat(launched).isFalse();
        assertThat(asked).as("the configuration git honours lives at the root, and the root holds the folder")
                .containsExactly(repo.toFile());
        assertThat(git.statusLcd.getText()).isEqualTo(RackDevice.UNTRUSTED);
    }

    @Test
    @DisplayName("the git device is not asked where git may run and the folder is trusted: the trust store answers, not a dialog")
    void gitRunsInATrustedRepository() throws Exception {
        Path repo = clone(tmp.resolve("mine"));
        WorkspaceTrust.trust(repo.toFile());
        CommandDevice.resetTrustCheck();          // production's question: a trusted folder answers yes with no dialog
        GitDevice git = new GitDevice();
        aimed(repo).addDevice(git);
        ExecLaneProbe.hold(held);

        assertThat(git.launch(STATUS)).isTrue();
        assertThat(held).hasSize(1);
    }

    @Test
    @DisplayName("the git device in a folder with no repository says there is none, and asks nothing")
    void gitWithoutARepositoryDoesNotAsk() throws Exception {
        Path dir = Files.createDirectory(tmp.resolve("plain"));
        GitDevice git = new GitDevice();
        aimed(dir).addDevice(git);

        boolean launched = git.launch(STATUS);
        flushEdt();

        assertThat(launched).isFalse();
        assertThat(asked).as("no trust question in order to be told there is no repository").isEmpty();
        assertThat(git.statusLcd.getText()).isEqualTo(GitDevice.NO_REPO);
    }

    @Test
    @DisplayName("the git read-out says it waits only where git would find a repository: a plain folder has none, a dressed one does")
    void theBranchReadOutTellsWaitingFromAbsent() throws Exception {
        Path repo = clone(tmp.resolve("repo"));
        Path plain = Files.createDirectory(tmp.resolve("plain"));
        Path dressed = Files.createDirectory(tmp.resolve("dressed"));
        Files.writeString(dressed.resolve("HEAD"), "ref: refs/heads/main\n");
        Files.createDirectory(dressed.resolve("objects"));
        Files.createDirectory(dressed.resolve("refs"));

        assertThat(GitDevice.waitsOrAbsent(CommandProbe.NOT_TRUSTED, repo.toFile())).isEqualTo("WAITS FOR TRUST");
        assertThat(GitDevice.waitsOrAbsent(CommandProbe.NOT_TRUSTED, dressed.toFile())).isEqualTo("WAITS FOR TRUST");
        assertThat(GitDevice.waitsOrAbsent(CommandProbe.NOT_TRUSTED, plain.toFile()))
                .as("it said WAITS FOR TRUST in every folder without a repository, trusted or not").isEqualTo("NO REPO");
        assertThat(GitDevice.waitsOrAbsent(128, repo.toFile())).as("git ran and found none").isEqualTo("NO REPO");
    }

    @Test
    @DisplayName("a git button decides off the event thread: finding the repository reads the disk")
    void gitButtonsDecideOffTheEventThread() throws Exception {
        Path repo = clone(tmp.resolve("repo"));
        GitDevice git = new GitDevice();
        aimed(repo).addDevice(git);
        ExecLaneProbe.hold(held);

        press(git, "STATUS");
        GitDevice.awaitPresses();
        flushEdt();

        assertThat(asked).containsExactly(repo.toFile());
        assertThat(askedOnEdt).as("the question, and the disk reads before it").containsExactly(false);
        assertThat(git.statusLcd.getText()).isEqualTo(RackDevice.UNTRUSTED);
    }

    @Test
    @DisplayName("COMMIT asks about trust before it asks for a message, and stages nothing after Keep Safe")
    void commitAsksBeforeTheMessage() throws Exception {
        Path repo = clone(tmp.resolve("repo"));
        AtomicInteger prompts = new AtomicInteger();
        GitDevice.commitMessage = () -> {
            prompts.incrementAndGet();
            return "a message";
        };
        GitDevice git = new GitDevice();
        aimed(repo).addDevice(git);
        ExecLaneProbe.hold(held);

        press(git, "COMMIT");
        GitDevice.awaitPresses();
        flushEdt();

        assertThat(asked).containsExactly(repo.toFile());
        assertThat(askedOnEdt).containsExactly(false);
        assertThat(prompts).as("no message is asked for in a repository nobody trusted").hasValue(0);
        assertThat(held).as("git add -A, the spawn outside launch").isEmpty();
        assertThat(git.statusLcd.getText()).isEqualTo(RackDevice.UNTRUSTED);

        answer = folder -> true;
        press(git, "COMMIT");
        GitDevice.awaitPresses();
        assertThat(prompts).hasValue(1);
        assertThat(held).as("with a yes, the staging step reaches the engine").hasSize(1);
    }

    // ---- Keep Safe is remembered for what is not a press ----

    @Test
    @DisplayName("a clock cabled to a device asks once: after Keep Safe each later tick is refused without a question, and a press asks again")
    void aRelayedTriggerDoesNotAskAgain() throws Exception {
        Path dir = Files.createDirectory(tmp.resolve("plain"));
        NoManifestEcho device = new NoManifestEcho();
        Clock clock = new Clock();
        aimed(dir).addDevice(device);
        rack.addDevice(clock);
        rack.connect(clock.getPort("tick"), device.getPort("run"));
        ExecLaneProbe.hold(held);

        for (int tick = 0; tick < 3; tick++) {
            clock.tick();
            rack.awaitRouterIdle();
            Thread.sleep(200); // past the cable's trigger cooldown
        }
        flushEdt();

        assertThat(asked).as("three ticks, one dialog").containsExactly(dir.toFile());
        assertThat(device.statusLcd.getText()).as("each refusal still says why").isEqualTo(RackDevice.UNTRUSTED);
        assertThat(held).isEmpty();

        device.primaryAction();
        assertThat(asked).as("the person's own press asks again").hasSize(2);

        answer = folder -> true;
        device.primaryAction();
        assertThat(held).as("and a yes at a press ends the remembered refusal").hasSize(1);
        clock.tick();
        rack.awaitRouterIdle();
        assertThat(asked).as("the next tick asks the question again, and is answered").hasSize(4);
    }

    @Test
    @DisplayName("a chain wired on DONE asks once per press, not once per device")
    void aChainAsksOncePerPress() throws Exception {
        Path dir = Files.createDirectory(tmp.resolve("plain"));
        NoManifestEcho first = new NoManifestEcho();
        NoManifestEcho second = new NoManifestEcho();
        NoManifestEcho third = new NoManifestEcho();
        aimed(dir).addDevice(first);
        rack.addDevice(second);
        rack.addDevice(third);
        rack.connect(first.getPort("done"), second.getPort("run"));
        rack.connect(second.getPort("done"), third.getPort("run"));
        ExecLaneProbe.hold(held);

        first.primaryAction();
        rack.awaitRouterIdle();
        rack.awaitRouterIdle();
        flushEdt();

        assertThat(asked).as("one press, one question").containsExactly(dir.toFile());
        assertThat(second.statusLcd.getText()).isEqualTo(RackDevice.UNTRUSTED);
        assertThat(third.statusLcd.getText()).as("the refusal travels the chain, said at each device")
                .isEqualTo(RackDevice.UNTRUSTED);
        assertThat(held).isEmpty();
    }

    // ---- the devices that reach the engine without launch ----

    @Test
    @DisplayName("PREFLIGHT runs none of the project's checks in a folder nobody trusted, says why, and its pipeline hears FAIL")
    void preflightAsksBeforeTheFirstCheck() throws Exception {
        Path dir = clone(tmp.resolve("clone"));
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
        assertThat(hears.heard).as("a deploy gated on the verdict hears that there is none")
                .containsExactlyInAnyOrder("fail", "done");

        asked.clear();
        preflight.receive(preflight.getPort("run"), Signal.trigger(true));
        rack.awaitRouterIdle();
        assertThat(asked).as("a refused run is not left 'running': the next press asks again").hasSize(1);

        answer = folder -> true;
        preflight.receive(preflight.getPort("run"), Signal.trigger(true));
        assertThat(held).as("with a yes, the first check reaches the engine").hasSize(1);
    }

    @Test
    @DisplayName("PREFLIGHT inside a repository asks about the repository's root: its checklist runs git")
    void preflightAsksAboutTheRepository() throws Exception {
        Path repo = clone(tmp.resolve("repo"));
        Path inside = Files.createDirectories(repo.resolve("packages/app"));
        Files.writeString(inside.resolve("package.json"), "{\"name\":\"app\",\"scripts\":{\"test\":\"echo t\"}}");
        PreflightDevice preflight = new PreflightDevice();
        aimed(inside).addDevice(preflight);
        ExecLaneProbe.hold(held);

        preflight.receive(preflight.getPort("run"), Signal.trigger(true));

        assertThat(asked).containsExactly(repo.toFile());
        assertThat(held).isEmpty();
    }

    @Test
    @DisabledOnOs(OS.WINDOWS)
    @DisplayName("the REPL starts no interpreter and runs no install line in a folder nobody trusted, and says why")
    void theReplAsksBeforeStartAndInstall() throws Exception {
        Path dir = clone(tmp.resolve("clone"));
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

        answer = folder -> true;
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
        Path dir = clone(tmp.resolve("clone"));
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
    @DisplayName("once the folder is trusted the same presses run")
    void trustedFoldersRun() throws Exception {
        Path dir = Files.createDirectory(tmp.resolve("mine"));
        answer = folder -> true;
        NoManifestEcho device = new NoManifestEcho();
        aimed(dir).addDevice(device);

        device.primaryAction();

        assertThat(device.finished.await(10, TimeUnit.SECONDS)).isTrue();
    }
}
