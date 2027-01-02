package org.nmox.studio.rack.devices;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import javax.swing.SwingUtilities;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.nmox.studio.rack.model.ExecLaneProbe;
import org.nmox.studio.rack.model.Rack;
import org.nmox.studio.rack.model.RackDevice;
import org.nmox.studio.rack.model.RackIO;
import org.nmox.studio.rack.service.Heard;
import org.nmox.studio.rack.service.RackService;
import org.nmox.studio.rack.service.WorkspaceTrust;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * What a device says and does for the project it was asked in, when another
 * one is open by then (3.24.13): BLACKBOX's timeline and VERITAS's failures
 * stay open beside the rack, and a command can fail after the project was
 * changed. Over the product's rack, where the old devices are gone, and over
 * a bare one, where they carry on.
 */
class WindowsBesideTheRackTest {

    @TempDir Path tmp;
    private final List<String> said = new CopyOnWriteArrayList<>();
    private final List<Runnable> held = new CopyOnWriteArrayList<>();
    private Path shop;
    private Path blog;
    private Rack rack;

    @BeforeEach
    void twoTrustedProjects() throws Exception {
        WorkspaceTrust.clearForTest();
        shop = project("shop");
        blog = project("blog");
        Heard.into(said);
        ExecLaneProbe.hold(held);
    }

    @AfterEach
    void close() {
        Heard.stop();
        if (rack != null) {
            rack.shutdown();
        }
        held.forEach(Runnable::run);
        ExecLaneProbe.release();
    }

    private Path project(String name) throws Exception {
        Path dir = Files.createDirectory(tmp.resolve(name));
        Files.writeString(dir.resolve("Cargo.toml"), "[package]\nname = \"" + name + "\"\n");
        Files.writeString(dir.resolve(RackIO.DEFAULT_FILENAME), "{\"version\":1,\"devices\":["
                + "{\"type\":\"blackbox\",\"state\":{}},{\"type\":\"test\",\"state\":{}}],\"cables\":[]}");
        WorkspaceTrust.trust(dir.toFile());
        return dir;
    }

    /** The device of the shop's rack, in the rack the product mounts or in a bare one. */
    private <T extends RackDevice> T inTheShop(boolean product, Class<T> type) throws Exception {
        rack = product ? new RackService().getRack() : new Rack();
        SwingUtilities.invokeAndWait(() -> rack.setProjectDir(shop.toFile()));
        if (!product) {
            SwingUtilities.invokeAndWait(() -> {
                rack.addDevice(new BlackboxDevice());
                rack.addDevice(new TestDevice());
            });
        }
        return rack.getDevices().stream().filter(type::isInstance).map(type::cast).findFirst().orElseThrow();
    }

    private void toTheBlog() throws Exception {
        SwingUtilities.invokeAndWait(() -> rack.setProjectDir(blog.toFile()));
    }

    @ParameterizedTest(name = "in the product''s rack: {0}")
    @ValueSource(booleans = {true, false})
    @DisplayName("BLACKBOX: Export to project, pressed after another project was opened, writes into neither and says so")
    void exportAfterAChange(boolean product) throws Exception {
        BlackboxDevice blackbox = inTheShop(product, BlackboxDevice.class);
        toTheBlog();

        assertThat(blackbox.exportFrom(shop.toFile(), log -> { }, ex -> { })).isNull();

        assertThat(blog.resolve(".nmox")).doesNotExist();
        assertThat(shop.resolve(".nmox")).doesNotExist();
        assertThat(said).hasSize(1).allMatch(s -> s.contains("nothing was exported") && s.contains("shop"));
    }

    @ParameterizedTest(name = "in the product''s rack: {0}")
    @ValueSource(booleans = {true, false})
    @DisplayName("VERITAS: Re-run failed, pressed after another project was opened, starts nothing and says so")
    void rerunAfterAChange(boolean product) throws Exception {
        TestDevice veritas = inTheShop(product, TestDevice.class);
        toTheBlog();

        boolean[] started = {true};
        SwingUtilities.invokeAndWait(() -> started[0] = veritas.rerunFailed(shop.toFile(), List.of("adds_up")));

        assertThat(started[0]).isFalse();
        assertThat(held).isEmpty();
        assertThat(said).hasSize(1).allMatch(s -> s.contains("nothing was run again") && s.contains("shop"));
    }

    @Test
    @DisplayName("VERITAS: the device was taken out of the rack under its window: nothing is started, and that is said")
    void rerunOfARemovedDevice() throws Exception {
        TestDevice veritas = inTheShop(false, TestDevice.class);
        SwingUtilities.invokeAndWait(() -> rack.removeDevice(veritas));

        SwingUtilities.invokeAndWait(() -> veritas.rerunFailed(shop.toFile(), List.of("adds_up")));

        assertThat(held).isEmpty();
        assertThat(said).hasSize(1);
    }

    @Test
    @DisplayName("the control: in their own project both do what was asked")
    void inTheirOwnProject() throws Exception {
        BlackboxDevice blackbox = inTheShop(false, BlackboxDevice.class);
        TestDevice veritas = (TestDevice) rack.getDevices().get(1);

        java.util.concurrent.CountDownLatch thinks = new java.util.concurrent.CountDownLatch(1);
        BlackboxDevice.DISK.post(() -> {
            try {
                thinks.await(20, java.util.concurrent.TimeUnit.SECONDS);
            } catch (InterruptedException ex) {
                Thread.currentThread().interrupt();
            }
        });
        List<Object> heard = new java.util.concurrent.CopyOnWriteArrayList<>();
        var writing = blackbox.exportFrom(shop.toFile(), heard::add, heard::add);
        assertThat(shop.resolve(".nmox/flight-log.txt")).as("the press came back before the disk").doesNotExist();
        thinks.countDown();
        writing.waitFinished();
        SwingUtilities.invokeAndWait(() -> { });
        assertThat(heard).containsExactly(shop.resolve(".nmox/flight-log.txt").toFile());
        assertThat(shop.resolve(".nmox/flight-log.txt")).isNotEmptyFile();
        boolean[] started = {false};
        SwingUtilities.invokeAndWait(() -> started[0] = veritas.rerunFailed(shop.toFile(), List.of("adds_up")));

        assertThat(started[0]).isTrue();
        assertThat(held).as("cargo test adds_up, at the engine's door").hasSize(1);
        held.clear();
        assertThat(said).isEmpty();
    }

    /** Fails at once, on every system. Not an unknown verb: git looks through the whole PATH for one like it, 20 s on a runner (3.24.28). */
    private static final class Fails extends CommandDevice {

        Fails() {
            super("test-fails", "FAILS", "TEST", java.awt.Color.GRAY, 2);
        }

        @Override
        protected boolean requiresProjectManifest() {
            return false;
        }

        @Override
        protected List<String> buildCommand() {
            return List.of("git", "--no-such-option");
        }

        void press() {
            launch(buildCommand());
        }
    }

    @Test
    @DisplayName("a command that fails after another project was opened is told of under the name of the project it ran in")
    void theFailureNamesItsProject() throws Exception {
        rack = new Rack();
        List<String> balloons = new CopyOnWriteArrayList<>();
        Fails device = new Fails();
        SwingUtilities.invokeAndWait(() -> {
            rack.setProjectDir(shop.toFile());
            rack.addDevice(device);
            device.press();
        });
        toTheBlog();
        assertThat(held).hasSize(1);
        BalloonsHeard events = new BalloonsHeard(balloons);
        java.awt.Toolkit.getDefaultToolkit().getSystemEventQueue().push(events);
        try {
            held.remove(0).run();
            long until = System.nanoTime() + java.util.concurrent.TimeUnit.SECONDS.toNanos(20);
            while (balloons.isEmpty() && System.nanoTime() < until) {
                SwingUtilities.invokeAndWait(() -> { });
            }
        } finally {
            SwingUtilities.invokeAndWait(events::leave);
        }

        assertThat(balloons).hasSize(1);
        assertThat(balloons.get(0)).startsWith("Project: shop");
    }

    /** The text of every balloon raised on the event thread. */
    private static final class BalloonsHeard extends java.awt.EventQueue {

        private final org.openide.awt.NotificationDisplayer displayer;

        BalloonsHeard(List<String> into) {
            displayer = new org.openide.awt.NotificationDisplayer() {
                @Override
                public org.openide.awt.Notification notify(String title, javax.swing.Icon icon, String detail,
                        java.awt.event.ActionListener click, Priority priority) {
                    into.add(detail);
                    return new org.openide.awt.Notification() {
                        @Override
                        public void clear() {
                        }
                    };
                }

                @Override
                public org.openide.awt.Notification notify(String title, javax.swing.Icon icon,
                        javax.swing.JComponent balloon, javax.swing.JComponent popup, Priority priority) {
                    throw new UnsupportedOperationException();
                }
            };
        }

        @Override
        protected void dispatchEvent(java.awt.AWTEvent event) {
            org.openide.util.lookup.Lookups.executeWith(new org.openide.util.lookup.ProxyLookup(
                    org.openide.util.lookup.Lookups.fixed(displayer), org.openide.util.Lookup.getDefault()),
                    () -> super.dispatchEvent(event));
        }

        void leave() {
            pop();
        }
    }

    @Test
    @DisplayName("the flight log is written into the project's .nmox")
    void written() throws Exception {
        File log = BlackboxDevice.exportTape(shop.toFile());

        assertThat(log.toPath()).isEqualTo(shop.resolve(".nmox/flight-log.txt")).isRegularFile();
    }

    @Test
    @DisplayName("a clone whose .nmox, or whose flight log, is a link to somewhere else: nothing is written there")
    void neverThroughALink() throws Exception {
        Path elsewhere = Files.createDirectory(tmp.resolve("elsewhere"));
        Path theirs = Files.writeString(elsewhere.resolve("flight-log.txt"), "mine");
        Path linkedFolder = Files.createDirectory(tmp.resolve("one"));
        Path linkedFile = Files.createDirectories(tmp.resolve("two/.nmox")).getParent();
        try {
            Files.createSymbolicLink(linkedFolder.resolve(".nmox"), elsewhere);
            Files.createSymbolicLink(linkedFile.resolve(".nmox/flight-log.txt"), theirs);
        } catch (IOException | UnsupportedOperationException noLinks) {
            Assumptions.abort("this account may not make links: " + noLinks);
        }

        for (Path clone : new Path[] {linkedFolder, linkedFile}) {
            assertThatThrownBy(() -> BlackboxDevice.exportTape(clone.toFile())).isInstanceOf(IOException.class)
                    .hasMessageContaining("is a link");
        }
        assertThat(theirs).hasContent("mine");
    }
}
