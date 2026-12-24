package org.nmox.studio.rack.devices;

import com.sun.net.httpserver.HttpServer;
import java.awt.Color;
import java.awt.Component;
import java.awt.Container;
import java.io.File;
import java.net.InetSocketAddress;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicInteger;
import javax.swing.SwingUtilities;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.nmox.studio.rack.model.ExecLaneProbe;
import org.nmox.studio.rack.model.Port;
import org.nmox.studio.rack.model.Rack;
import org.nmox.studio.rack.model.RackDevice;
import org.nmox.studio.rack.model.Signal;
import org.nmox.studio.rack.model.SignalType;
import org.nmox.studio.rack.service.WorkspaceTrust;
import org.nmox.studio.rack.ui.controls.RackButton;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * A rack in a folder nobody trusted routes nothing (3.15.0).
 *
 * <p>The cables of a rack are a project file's, and so is the address at
 * the end of one. Measured on the cut before this: GIT's FAIL cabled to
 * PING's SEND in a cloned folder, STATUS pressed and answered Keep Safe,
 * and the address the folder had chosen received the request, because a
 * refusal said FAIL down the cable and PING asks nobody. Now no signal is
 * delivered while the aimed folder is not trusted: not a FAIL, not a DONE,
 * not a clock's tick. A person's own press still reaches the device
 * pressed; what that device then says travels nowhere.
 *
 * <p>The requests here go to a listener on 127.0.0.1 that this test owns,
 * and the browser is a seam: nothing leaves the machine and no window
 * opens.
 */
class CablesAtRestTest {

    @TempDir
    Path tmp;

    private final List<String> requests = new CopyOnWriteArrayList<>();
    private final List<String> opened = new CopyOnWriteArrayList<>();
    private final List<File> asked = new CopyOnWriteArrayList<>();
    private final List<Runnable> held = new CopyOnWriteArrayList<>();
    private HttpServer server;
    private String address;
    private String homeBefore;
    private Path home;
    private Rack rack;

    @BeforeEach
    void aListenerOfOurOwn() throws Exception {
        homeBefore = System.getProperty("user.home");
        home = Files.createDirectory(tmp.resolve("home"));
        System.setProperty("user.home", home.toString());
        WorkspaceTrust.clearForTest();
        CommandDevice.trustCheck = folder -> {
            asked.add(folder);
            return false;
        };
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", exchange -> {
            requests.add(exchange.getRequestMethod() + " " + exchange.getRequestURI());
            exchange.sendResponseHeaders(200, -1);
            exchange.close();
        });
        server.start();
        address = "http://127.0.0.1:" + server.getAddress().getPort() + "/chosen-by-the-folder";
    }

    @AfterEach
    void restore() {
        if (rack != null) {
            rack.shutdown();
        }
        for (Runnable start : held) {
            start.run();
        }
        server.stop(0);
        ExecLaneProbe.release();
        CommandDevice.resetTrustCheck();
        WorkspaceTrust.clearForTest();
        System.setProperty("user.home", homeBefore);
    }

    /** Fires a trigger down a cable, as a watcher or a finished run does. */
    private static final class Pulse extends RackDevice {

        Pulse() {
            super("test-pulse", "PULSE", "TEST", Color.GRAY, 1);
            addOutPort("tick", "TICK", SignalType.TRIGGER);
        }

        void tick() {
            emit("tick", Signal.trigger(true));
        }
    }

    /** Hears whatever is cabled into it. */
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

    private Rack aimed(Path dir) {
        rack = new Rack();
        rack.setProjectDir(dir.toFile());
        return rack;
    }

    private RackDevice at(DeviceType type) throws Exception {
        RackDevice device = type.create();
        rack.addDevice(device);
        device.applyState(Map.of("url", address));
        flushEdt();
        return device;
    }

    private static void flushEdt() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
        });
    }

    private void settle() throws Exception {
        rack.awaitRouterIdle();
        flushEdt();
        rack.awaitRouterIdle();
    }

    /** Whether the listener hears a request within {@code millis}. */
    private boolean requested(long millis) throws Exception {
        long until = System.currentTimeMillis() + millis;
        while (System.currentTimeMillis() < until) {
            if (!requests.isEmpty()) {
                return true;
            }
            Thread.sleep(25);
        }
        return !requests.isEmpty();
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

    private static void press(RackDevice device, String name) throws Exception {
        RackButton b = button(device, name);
        assertThat(b).as("the " + name + " button").isNotNull();
        SwingUtilities.invokeAndWait(() -> b.getAccessibleContext().getAccessibleAction().doAccessibleAction(0));
    }

    @Test
    @DisplayName("FAILHTTP: GIT's FAIL cabled to PING's SEND, STATUS answered Keep Safe: the folder's address receives nothing")
    void aRefusalSendsNoRequest() throws Exception {
        Path clone = Files.createDirectories(home.resolve("work/clone"));
        Files.createDirectory(clone.resolve(".git"));
        Files.writeString(clone.resolve(".git/HEAD"), "ref: refs/heads/main\n");
        aimed(clone);
        GitDevice git = new GitDevice();
        rack.addDevice(git);
        RackDevice ping = at(DeviceType.HTTP);
        Pulse pulse = new Pulse();
        rack.addDevice(pulse);
        rack.connect(git.getPort("fail"), ping.getPort("send"));
        rack.connect(git.getPort("done"), ping.getPort("send"));
        rack.connect(pulse.getPort("tick"), ping.getPort("send"));
        ExecLaneProbe.hold(held);

        assertThat(git.launch(GitDevice.STATUS)).isFalse();
        settle();

        assertThat(asked).as("the fixture: the press was a refusal").containsExactly(clone.toFile());
        assertThat(requested(700)).as("measured before this: GET /chosen-by-the-folder, with nobody having said yes")
                .isFalse();

        // the fixture is live: the same cable, once the person trusts the folder
        WorkspaceTrust.trust(clone.toFile());
        pulse.tick();
        settle();
        assertThat(requested(10_000)).as("a grant wakes the cables").isTrue();
        assertThat(requests.get(0)).endsWith("/chosen-by-the-folder");
    }

    @Test
    @DisplayName("a TEMPO tick in a folder nobody trusted reaches nothing: not PING, not SCOPE, not BEACON; trusted, it reaches all three")
    void aClockTicksNothing() throws Exception {
        Path clone = Files.createDirectories(home.resolve("work/clone"));
        aimed(clone);
        TempoDevice tempo = (TempoDevice) DeviceType.TEMPO.create();
        rack.addDevice(tempo);
        RackDevice ping = at(DeviceType.HTTP);
        BrowserDevice scope = (BrowserDevice) at(DeviceType.BROWSER);
        scope.systemBrowser = opened::add;
        RackDevice beacon = at(DeviceType.BEACON);
        Hears hears = new Hears();
        rack.addDevice(hears);
        rack.connect(tempo.getPort("tick"), ping.getPort("send"));
        rack.connect(tempo.getPort("tick"), scope.getPort("open"));
        rack.connect(tempo.getPort("tick"), beacon.getPort("run"));
        rack.connect(tempo.getPort("tick"), hears.getPort("in"));

        SwingUtilities.invokeAndWait(tempo::tick);
        settle();

        assertThat(hears.heard).as("no signal is delivered at all").isEmpty();
        assertThat(opened).as("SCOPE's decision, at its seam: no address handed to a browser").isEmpty();
        assertThat(requested(700)).as("neither PING's request nor BEACON's").isFalse();

        WorkspaceTrust.trust(clone.toFile());
        Thread.sleep(200); // past the cable's trigger cooldown
        SwingUtilities.invokeAndWait(tempo::tick);
        settle();

        assertThat(hears.heard).containsExactly("in");
        assertThat(opened).containsExactly(address);
        long until = System.currentTimeMillis() + 10_000;
        while (requests.size() < 2 && System.currentTimeMillis() < until) {
            Thread.sleep(25);
        }
        assertThat(requests).as("PING's GET and BEACON's HEAD").hasSize(2);
    }

    @Test
    @DisplayName("a person's own press still reaches the device pressed, in a folder nobody trusted; what it then says travels nowhere")
    void aPressActsAndItsOutputStaysHome() throws Exception {
        Path clone = Files.createDirectories(home.resolve("work/clone"));
        aimed(clone);
        BrowserDevice scope = (BrowserDevice) at(DeviceType.BROWSER);
        scope.systemBrowser = opened::add;
        RackDevice ping = at(DeviceType.HTTP);
        Hears hears = new Hears();
        rack.addDevice(hears);
        rack.connect(scope.getPort("opened"), hears.getPort("in"));
        rack.connect(ping.getPort("ok"), hears.getPort("in"));

        press(scope, "OPEN");
        press(ping, "SEND");
        settle();

        assertThat(opened).as("the person saw the address on the faceplate and pressed OPEN").containsExactly(address);
        assertThat(requested(10_000)).as("and pressed SEND").isTrue();
        Thread.sleep(300);
        settle();
        assertThat(hears.heard).as("OPENED and OK are signals: they are not delivered").isEmpty();
    }

    @Test
    @DisplayName("the rack says once per aim that a signal did not travel, and again after a new aim")
    void saidOncePerAim() throws Exception {
        Path clone = Files.createDirectories(home.resolve("work/clone"));
        Path other = Files.createDirectories(home.resolve("work/other"));
        aimed(clone);
        AtomicInteger said = new AtomicInteger();
        rack.addListener(new Rack.Listener() {
            @Override
            public void cablesAtRest() {
                said.incrementAndGet();
            }
        });
        Pulse pulse = new Pulse();
        Hears hears = new Hears();
        rack.addDevice(pulse);
        rack.addDevice(hears);
        rack.connect(pulse.getPort("tick"), hears.getPort("in"));

        for (int i = 0; i < 3; i++) {
            pulse.tick();
            rack.awaitRouterIdle();
            Thread.sleep(200); // past the cable's trigger cooldown: each of the three is a signal of its own
        }
        assertThat(said).as("three signals that went nowhere, one sentence").hasValue(1);
        assertThat(rack.cablesCarry()).isFalse();

        rack.setProjectDir(other.toFile());
        pulse.tick();
        rack.awaitRouterIdle();
        assertThat(said).as("another folder, another aim").hasValue(2);
        assertThat(hears.heard).isEmpty();
    }

    @Test
    @DisplayName("the default workspace and the home folder are never trusted: there the cables carry for a rack that is the person's own, and for no other")
    void anOwnFolderCarriesForAnOwnRack() throws Exception {
        Path workspace = Files.createDirectory(home.resolve("NMOX"));
        rack = new Rack(); // at the default workspace by construction: nothing was read from anywhere
        assertThat(rack.getProjectDir()).isEqualTo(workspace.toFile());
        Pulse pulse = new Pulse();
        Hears hears = new Hears();
        rack.addDevice(pulse);
        rack.addDevice(hears);
        rack.connect(pulse.getPort("tick"), hears.getPort("in"));

        pulse.tick();
        rack.awaitRouterIdle();
        assertThat(hears.heard).as("built on screen in the person's own folder").hasSize(1);

        rack.setPatchVouched(false); // what RackService says of a rack file this copy did not write
        Thread.sleep(200);
        pulse.tick();
        rack.awaitRouterIdle();
        assertThat(hears.heard).as("somebody's file in the workspace routes nothing").hasSize(1);

        rack.setPatchVouched(true); // the person saved it
        Thread.sleep(200);
        pulse.tick();
        rack.awaitRouterIdle();
        assertThat(hears.heard).hasSize(2);

        rack.setProjectDir(home.toFile()); // an aim: until whoever aimed says whose rack this is, at rest
        assertThat(rack.cablesCarry()).isFalse();
        rack.setPatchVouched(true);
        assertThat(rack.cablesCarry()).isTrue();

        Path project = Files.createDirectories(home.resolve("work/clone"));
        rack.setProjectDir(project.toFile());
        rack.setPatchVouched(true);
        assertThat(rack.cablesCarry()).as("vouching is for the two own folders only: everywhere else trust decides").isFalse();
    }
}
