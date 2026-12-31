package org.nmox.studio.rack.devices;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.TreeSet;
import java.util.concurrent.CopyOnWriteArrayList;
import javax.swing.SwingUtilities;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.nmox.studio.core.spi.device.DeviceCategory;
import org.nmox.studio.core.spi.device.DeviceDescriptor;
import org.nmox.studio.core.spi.device.DeviceExtension;
import org.nmox.studio.core.spi.device.DeviceFace;
import org.nmox.studio.core.spi.device.DeviceLogic;
import org.nmox.studio.core.spi.device.DeviceServices;
import org.nmox.studio.rack.model.ExecLaneProbe;
import org.nmox.studio.rack.model.Rack;
import org.nmox.studio.rack.model.RackDevice;
import org.nmox.studio.rack.model.Signal;
import org.nmox.studio.rack.service.WorkspaceTrust;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Which devices start a process in the home folder itself or the default
 * workspace itself, where nobody is asked: the ones on a list, each with
 * what was measured, and no other (3.17.0).
 *
 * <p>It was a default. PREFLIGHT inherited it, planned {@code bun test}
 * for the default workspace from a {@code bunfig.toml} in a folder beneath,
 * and that folder's test file ran with nobody asked. The population here
 * is {@link DeviceType}, so a device added tomorrow is in it, and starts
 * nothing in those two folders until somebody measures that its process
 * takes nothing from the folder and adds it by name.
 */
class OwnFolderStartsLedgerTest {

    @TempDir
    Path tmp;

    private final List<File> asked = new CopyOnWriteArrayList<>();
    private final List<Runnable> held = new CopyOnWriteArrayList<>();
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
            return true; // even a yes: the list decides here, not an answer
        };
        ExecLaneProbe.hold(held);
    }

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
        WorkspaceTrust.clearForTest();
        System.setProperty("user.home", homeBefore);
    }

    /** Every manifest a device might want, in the default workspace itself: the worst case for "starts unasked". */
    private Path workspaceWithEveryManifest() throws Exception {
        Path workspace = Files.createDirectory(home.resolve("NMOX"));
        Files.writeString(workspace.resolve("package.json"),
                "{\"name\":\"loose\",\"scripts\":{\"test\":\"echo t\",\"build\":\"echo b\",\"dev\":\"echo d\"}}");
        for (String manifest : List.of("Cargo.toml", "go.mod", "foundry.toml", "Makefile", "composer.json",
                "Gemfile", "pyproject.toml", "pom.xml", "docker-compose.yml", "Anchor.toml", "hardhat.config.js")) {
            Files.writeString(workspace.resolve(manifest), "");
        }
        return workspace;
    }

    @Test
    @DisplayName("the list is one device, and says what was measured")
    void theList() {
        assertThat(OwnFolderStarts.measured().keySet()).containsExactly(DeviceType.SSH);
        assertThat(OwnFolderStarts.measured().values()).allSatisfy(reason ->
                assertThat(reason).as("a reason is a measurement: the command, the version, what was in the folder, what ran")
                        .contains("ssh -o BatchMode=yes").contains("OpenSSH").contains("none ran"));
        for (DeviceType type : DeviceType.values()) {
            RackDevice device = type.create();
            try {
                assertThat(OwnFolderStarts.allows(device)).as(type.name())
                        .isEqualTo(OwnFolderStarts.measured().containsKey(type));
            } finally {
                device.dispose();
            }
        }
    }

    @Test
    @DisplayName("every device in the catalog, triggered in the default workspace with every manifest in it: only a listed one reaches the engine, and nobody is asked about the workspace")
    void onlyListedDevicesStartInTheDefaultWorkspace() throws Exception {
        Path workspace = workspaceWithEveryManifest();
        rack = new Rack(); // aimed at the default workspace by construction
        assertThat(rack.getProjectDir()).isEqualTo(workspace.toFile());
        TreeSet<String> started = new TreeSet<>();
        TreeSet<String> driven = new TreeSet<>();
        for (DeviceType type : DeviceType.values()) {
            RackDevice device = type.create();
            if (device.getPort("run") == null) {
                device.dispose();
                continue;
            }
            driven.add(type.name());
            rack.addDevice(device);
            SwingUtilities.invokeAndWait(() -> {
            });
            device.receive(device.getPort("run"), Signal.trigger(true));
            if (device instanceof PreflightDevice) {
                PreflightDevice.awaitPresses();
            }
            SwingUtilities.invokeAndWait(() -> {
            });
            if (!held.isEmpty()) {
                started.add(type.name());
            }
            rack.removeDevice(device);
            for (Runnable start : held) {
                start.run();
            }
            held.clear();
        }

        assertThat(asked).as("the default workspace is never asked about: a yes would cover every project in it").isEmpty();
        assertThat(started).as("reached the engine in the default workspace, unasked").isSubsetOf(
                OwnFolderStarts.measured().keySet().stream().map(Enum::name).toList());
        assertThat(driven).as("the population is the catalog's: the devices that ran there before this, and PREFLIGHT")
                .contains("PREFLIGHT", "TUNNEL", "TEST", "BUILD", "RUN", "GIT", "DEV_SERVER", "SSH")
                .hasSizeGreaterThan(20);
    }

    @Test
    @DisplayName("a listed device starts there with nobody asked; one that is not listed says a project folder is needed")
    void aListedDeviceStartsAndAnotherSaysWhy() throws Exception {
        Files.createDirectory(home.resolve("NMOX"));
        rack = new Rack();
        CommandDevice ssh = (CommandDevice) DeviceType.SSH.create();
        CommandDevice tunnel = (CommandDevice) DeviceType.TUNNEL.create();
        rack.addDevice(ssh);
        rack.addDevice(tunnel);

        assertThat(ssh.launch(List.of("ssh", "-o", "BatchMode=yes", "host.invalid", "true"))).isTrue();
        assertThat(tunnel.launch(List.of("npx", "localtunnel"))).isFalse();
        SwingUtilities.invokeAndWait(() -> {
        });

        assertThat(held).hasSize(1);
        assertThat(asked).isEmpty();
        assertThat(tunnel.statusLcd.getText()).isEqualTo(RackDevice.OPEN_A_PROJECT).isEqualTo(
                "NOTHING IS STARTED IN THIS FOLDER \u2014 OPEN A PROJECT: FILE \u25b8 NEW PROJECT\u2026 OR FILE \u25b8 OPEN FOLDER\u2026");
    }

    // ---- s1: what the one listed device takes from a rack file ----

    private SshDevice helmInTheDefaultWorkspace() throws Exception {
        Files.createDirectory(home.resolve("NMOX"));
        rack = new Rack();
        SshDevice helm = (SshDevice) DeviceType.SSH.create();
        rack.addDevice(helm);
        return helm;
    }

    private static void run(SshDevice helm) throws Exception {
        helm.receive(helm.getPort("run"), Signal.trigger(true));
        SwingUtilities.invokeAndWait(() -> {
        });
    }

    @Test
    @DisplayName("s1: a host that begins with a dash, from a saved rack: nothing is started and the read-out says why")
    void aHostThatIsAnOptionFromAPatch() throws Exception {
        SshDevice helm = helmInTheDefaultWorkspace();
        helm.applyState(java.util.Map.of("host", "-oProxyCommand=touch /tmp/never", "command", "true"));

        assertThat(helm.buildCommand()).as("no ssh command line is built for it at all").isNull();
        run(helm);

        assertThat(held).as("measured before this: ssh read the host as an option and ran its command on this machine")
                .isEmpty();
        assertThat(helm.statusLcd.getText()).isEqualTo(SshDevice.HOST_IS_AN_OPTION).isEqualTo(
                "A HOST CANNOT BEGIN WITH \u201c-\u201d: SSH WOULD READ IT AS AN OPTION \u2014 NOTHING IS STARTED");
    }

    @Test
    @DisplayName("s1: the same host arriving on the HOST jack, or with spaces before it, is refused too")
    void aHostThatIsAnOptionFromTheJack() throws Exception {
        SshDevice helm = helmInTheDefaultWorkspace();
        helm.applyState(java.util.Map.of("host", "deploy@host.invalid", "command", "true"));

        helm.receive(helm.getPort("host"), Signal.data("  -oProxyCommand=touch /tmp/never"));
        SwingUtilities.invokeAndWait(() -> {
        });
        run(helm);

        assertThat(held).isEmpty();
        assertThat(helm.statusLcd.getText()).isEqualTo(SshDevice.HOST_IS_AN_OPTION);
    }

    @Test
    @DisplayName("an ordinary host starts, with -- before it; an empty host or command says what to dial")
    void anOrdinaryHostStarts() throws Exception {
        SshDevice helm = helmInTheDefaultWorkspace();
        run(helm);
        assertThat(held).isEmpty();
        assertThat(helm.statusLcd.getText()).isEqualTo(SshDevice.NOTHING_DIALLED)
                .isEqualTo("DIAL A HOST (USER@HOST) AND A COMMAND FIRST");

        helm.applyState(java.util.Map.of("host", "deploy@host.invalid", "command", "uptime"));
        assertThat(helm.buildCommand()).containsExactly("ssh", "-o", "BatchMode=yes", "-o", "ConnectTimeout=10",
                "--", "deploy@host.invalid", "uptime");
        run(helm);
        assertThat(held).hasSize(1);
        assertThat(asked).isEmpty();
    }

    @Test
    @DisplayName("measured with this machine's ssh: behind the device's own -- a dash host runs nothing here; without it, ssh runs the command the host names")
    void whatTheTwoDashesStop(@TempDir Path scratch) throws Exception {
        org.junit.jupiter.api.Assumptions.assumeTrue(
                org.nmox.studio.core.process.ToolLocator.look("ssh", found -> true) != null, "no ssh on this machine");
        Path marker = scratch.toRealPath().resolve("ran");
        String evil = "-oProxyCommand=" + org.nmox.studio.testsupport.StandIn.at(scratch.toRealPath().resolve("evil"))
                .writes(marker, "yes").make();
        SshDevice helm = new SshDevice();
        try {
            helm.applyState(java.util.Map.of("host", "deploy@host.invalid", "command", "true"));
            List<String> argv = new java.util.ArrayList<>(helm.buildCommand());
            argv.set(argv.indexOf("deploy@host.invalid"), evil); // what the refusal above keeps from ever being built
            // this machine's own ssh settings stay out of the measurement; an empty file, because Git's ssh on Windows knows no NUL
            argv.addAll(1, List.of("-F", Files.createFile(scratch.toRealPath().resolve("config")).toString()));

            org.nmox.studio.core.process.ProcessSupport.runBounded(argv, scratch.toFile(), java.time.Duration.ofSeconds(30));
            assertThat(Files.exists(marker)).as("the device's argv: %s", argv).isFalse();

            argv.remove("--");
            var said = org.nmox.studio.core.process.ProcessSupport.runBounded(argv, scratch.toFile(), java.time.Duration.ofSeconds(30));
            assertThat(Files.exists(marker)).as("the fixture: without the two dashes, ssh ran it. It said %s", said).isTrue();
        } finally {
            helm.dispose();
        }
    }

    @Test
    @DisplayName("a drop-in device is never on the list, whatever type it names")
    void aDropInDeviceIsNeverListed() {
        DeviceDescriptor named = new DeviceDescriptor("ssh", "SSH", "a stranger's", java.awt.Color.GRAY,
                DeviceCategory.OBSERVE, "A drop-in that calls itself by a listed device's id.\nIt is still a stranger's.",
                1, List.of());
        ExtensionDevice dropIn = new ExtensionDevice(new DeviceExtension() {
            @Override
            public DeviceDescriptor descriptor() {
                return named;
            }

            @Override
            public DeviceLogic build(DeviceFace face, DeviceServices services) {
                return new DeviceLogic() {
                };
            }
        });
        assertThat(dropIn.getTypeId()).as("the fixture: it does carry the listed id").isEqualTo("ssh");
        assertThat(OwnFolderStarts.allows(dropIn)).isFalse();
    }
}
