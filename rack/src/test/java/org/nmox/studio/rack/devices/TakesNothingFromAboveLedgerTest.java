package org.nmox.studio.rack.devices;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.TreeSet;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicInteger;
import javax.swing.SwingUtilities;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.nmox.studio.rack.model.ExecLaneProbe;
import org.nmox.studio.rack.model.Rack;
import org.nmox.studio.rack.model.RackDevice;
import org.nmox.studio.rack.model.Signal;
import org.nmox.studio.rack.service.TrustFixtures;
import org.nmox.studio.rack.service.WorkspaceTrust;

/**
 * Which devices start their tool in a trusted folder without asking what
 * lies above it: the ones on a list, each with a reason, and no other
 * (3.23.0). The population is {@link DeviceType}, so a device added
 * tomorrow asks until somebody writes down why it need not.
 */
class TakesNothingFromAboveLedgerTest {

    @TempDir
    Path tmp;

    private final List<Runnable> held = new CopyOnWriteArrayList<>();
    private final AtomicInteger asked = new AtomicInteger();
    private volatile boolean answer;
    private String homeBefore;
    private Path outer;
    private Path project;
    private Rack rack;

    @BeforeEach
    void aTrustedProjectUnderAStraysPackageJson() throws Exception {
        homeBefore = System.getProperty("user.home");
        Path home = Files.createDirectory(tmp.toRealPath().resolve("home"));
        System.setProperty("user.home", home.toString());
        WorkspaceTrust.clearForTest();
        outer = Files.createDirectories(home.resolve("unpacked"));
        project = Files.createDirectories(outer.resolve("project"));
        Files.createFile(outer.resolve("package.json"));
        for (String manifest : List.of("Cargo.toml", "go.mod", "foundry.toml", "Makefile", "composer.json",
                "Gemfile", "pyproject.toml", "pom.xml", "docker-compose.yml", "Anchor.toml", "hardhat.config.js")) {
            Files.writeString(project.resolve(manifest), "");
        }
        Files.writeString(project.resolve("package.json"),
                "{\"name\":\"p\",\"scripts\":{\"test\":\"echo t\",\"build\":\"echo b\",\"dev\":\"echo d\"}}");
        WorkspaceTrust.trust(project.toFile());
        TrustFixtures.whenAskedAbove(() -> {
            asked.incrementAndGet();
            return answer;
        });
        ExecLaneProbe.hold(held);
    }

    @AfterEach
    void restore() {
        if (rack != null) {
            rack.shutdown();
        }
        held.forEach(Runnable::run);
        ExecLaneProbe.release();
        TrustFixtures.realQuestionsAgain();
        WorkspaceTrust.clearForTest();
        System.setProperty("user.home", homeBefore);
    }

    private static void settle() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
        });
    }

    @Test
    @DisplayName("the list is git and ssh, each with its reason; a drop-in is on no list")
    void theList() {
        assertThat(TakesNothingFromAbove.reasons().keySet()).containsExactlyInAnyOrder(DeviceType.GIT, DeviceType.SSH);
        assertThat(TakesNothingFromAbove.reasons().values()).allSatisfy(reason -> assertThat(reason).hasSizeGreaterThan(60));
        for (DeviceType type : DeviceType.values()) {
            RackDevice device = type.create();
            try {
                assertThat(TakesNothingFromAbove.allows(device)).as(type.name())
                        .isEqualTo(TakesNothingFromAbove.reasons().containsKey(type));
            } finally {
                device.dispose();
            }
        }
    }

    @Test
    @DisplayName("every device in the catalog, triggered in a trusted project with a stranger's package.json above it: after a Keep Safe only a listed one reaches the engine; after a yes the others do")
    void onlyListedDevicesStart() throws Exception {
        TreeSet<String> afterNo = startedBy();
        assertThat(afterNo).isSubsetOf(TakesNothingFromAbove.reasons().keySet().stream().map(Enum::name).toList());
        assertThat(asked.get()).as("the question was put").isPositive();

        answer = true;
        assertThat(startedBy()).as("the same devices, the files allowed").contains("TEST", "BUILD", "RUN", "DEV_SERVER");
        int before = asked.get();
        startedBy();
        assertThat(asked.get()).as("one yes, and no device asks again").isEqualTo(before);
        assertThat(WorkspaceTrust.isTrusted(outer.toFile())).isFalse();
    }

    @Test
    @DisplayName("ssh and git start there with nobody asked")
    void theListedOnesStart() throws Exception {
        org.nmox.studio.rack.service.GitFixtures.repository(project);
        rack = new Rack();
        rack.setProjectDir(project.toFile());
        CommandDevice ssh = (CommandDevice) DeviceType.SSH.create();
        CommandDevice git = (CommandDevice) DeviceType.GIT.create();
        rack.addDevice(ssh);
        rack.addDevice(git);
        assertThat(ssh.launch(List.of("ssh", "-o", "BatchMode=yes", "host.invalid", "true"))).isTrue();
        assertThat(git.launch(List.of("git", "status"))).isTrue();
        assertThat(asked).hasValue(0);
    }

    @Test
    @DisplayName("what a cable or a clock starts asks once; after a Keep Safe it is refused with no further question that session, and a press asks again")
    void relayedStartsAskOnce() throws Exception {
        rack = new Rack();
        rack.setProjectDir(project.toFile());
        CommandDevice tunnel = (CommandDevice) DeviceType.TUNNEL.create();
        CommandDevice test = (CommandDevice) DeviceType.TEST.create();
        rack.addDevice(tunnel);
        rack.addDevice(test);
        for (int tick = 0; tick < 3; tick++) {
            org.nmox.studio.rack.service.TrustAnswers.asRelayed(() -> {
                assertThat(tunnel.launch(List.of("npx", "localtunnel"))).isFalse();
                assertThat(test.launch(List.of("npm", "test"))).isFalse();
            });
        }
        assertThat(asked).hasValue(1);
        assertThat(tunnel.launch(List.of("npx", "localtunnel"))).isFalse();
        assertThat(asked).hasValue(2);

        Files.createFile(outer.resolve("pom.xml"));
        org.nmox.studio.rack.service.TrustAnswers.asRelayed(() ->
                assertThat(tunnel.launch(List.of("npx", "localtunnel"))).isFalse());
        assertThat(asked).as("something new above is another question").hasValue(3);
    }

    private TreeSet<String> startedBy() throws Exception {
        rack = new Rack();
        rack.setProjectDir(project.toFile());
        TreeSet<String> started = new TreeSet<>();
        for (DeviceType type : DeviceType.values()) {
            RackDevice device = type.create();
            if (device.getPort("run") == null) {
                device.dispose();
                continue;
            }
            rack.addDevice(device);
            settle();
            device.receive(device.getPort("run"), Signal.trigger(true));
            if (device instanceof PreflightDevice) {
                PreflightDevice.awaitPresses();
            }
            settle();
            if (!held.isEmpty()) {
                started.add(type.name());
            }
            rack.removeDevice(device);
            held.forEach(Runnable::run);
            held.clear();
        }
        rack.shutdown();
        rack = null;
        return started;
    }

    @Test
    @DisplayName("a device that may not start says why on its own face")
    void theFaceplateSaysWhy() throws Exception {
        rack = new Rack();
        rack.setProjectDir(project.toFile());
        CommandDevice tunnel = (CommandDevice) DeviceType.TUNNEL.create();
        rack.addDevice(tunnel);

        assertThat(tunnel.launch(List.of("npx", "localtunnel"))).isFalse();
        settle();

        assertThat(held).isEmpty();
        assertThat(tunnel.statusLcd.getText()).isEqualTo(RackDevice.FILES_ABOVE).isEqualTo(
                "TOOLS HERE ALSO READ A FOLDER ABOVE THIS ONE, AND YOU HAVE NOT ALLOWED THAT \u2014 NOTHING IS STARTED");
    }
}
