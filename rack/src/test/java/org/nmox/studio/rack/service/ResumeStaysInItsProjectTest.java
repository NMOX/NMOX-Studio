package org.nmox.studio.rack.service;

import java.awt.event.ActionListener;
import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import javax.swing.Icon;
import javax.swing.JComponent;
import javax.swing.SwingUtilities;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.nmox.studio.rack.model.Rack;
import org.nmox.studio.rack.model.RackDevice;
import org.nmox.studio.rack.model.RackIO;
import org.openide.awt.Notification;
import org.openide.awt.NotificationDisplayer;
import org.openide.util.Lookup;
import org.openide.util.lookup.Lookups;
import org.openide.util.lookup.ProxyLookup;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * "Resume last session?" stays up after a crash (3.24.13). Clicked when
 * another project was open, it put the first one's devices into the other's
 * rack and started them there.
 */
class ResumeStaysInItsProjectTest {

    @TempDir Path tmp;
    private final List<String> said = new CopyOnWriteArrayList<>();
    private final List<ActionListener> clicks = new ArrayList<>();
    private String homeBefore;
    private String userdirBefore;
    private Path shop;
    private Path blog;
    private RackService service;
    private Rack rack;

    @BeforeEach
    void aCrashInTheShop() throws Exception {
        homeBefore = System.getProperty("user.home");
        userdirBefore = System.getProperty("netbeans.user");
        Path home = Files.createDirectory(tmp.toRealPath().resolve("home"));
        System.setProperty("user.home", home.toString());
        System.setProperty("netbeans.user", Files.createDirectory(home.resolve("userdir")).toString());
        WorkspaceTrust.clearForTest();
        shop = project(home, "shop", "tempo");
        blog = project(home, "blog", "http");
        service = new RackService();
        rack = service.getRack();
        // the shop's rack ran two devices; one was never saved
        Path sessions = Files.createDirectories(home.resolve("userdir/var/nmox/sessions"));
        Files.writeString(sessions.resolve(Integer.toHexString(shop.toFile().getAbsolutePath().hashCode()) + ".json"),
                new SessionState(shop.toFile().getAbsolutePath(), System.currentTimeMillis(), List.of(
                        new SessionState.Entry(0, "tempo", "TEMPO"),
                        new SessionState.Entry(1, "console", "MONITOR"))).toJson());
        aim(shop);
        assertThat(clicks).as("the fixture: it is offered").hasSize(1);
        Heard.into(said);
    }

    @AfterEach
    void restore() throws Exception {
        Heard.stop();
        rack.shutdown();
        service.awaitPatchIdle();
        SwingUtilities.invokeAndWait(() -> { });
        RackService.resetResumeQuestion();
        WorkspaceTrust.clearForTest();
        System.setProperty("user.home", homeBefore);
        if (userdirBefore == null) {
            System.clearProperty("netbeans.user");
        } else {
            System.setProperty("netbeans.user", userdirBefore);
        }
    }

    private static Path project(Path home, String name, String type) throws Exception {
        Path dir = Files.createDirectory(home.resolve(name));
        Files.writeString(dir.resolve(RackIO.DEFAULT_FILENAME),
                "{\"version\":1,\"devices\":[{\"type\":\"" + type + "\",\"state\":{}}],\"cables\":[]}");
        WorkspaceTrust.trust(dir.toFile());
        return dir;
    }

    /** Opens a project, and keeps the click of any balloon raised for it. */
    private void aim(Path dir) throws Exception {
        NotificationDisplayer balloons = new NotificationDisplayer() {
            @Override
            public Notification notify(String title, Icon icon, String detail, ActionListener click, Priority priority) {
                if (title.equals(Bundle.RackService_resumeTitle())) {
                    clicks.add(click);
                }
                return new Notification() {
                    @Override
                    public void clear() {
                    }
                };
            }

            @Override
            public Notification notify(String title, Icon icon, JComponent balloon, JComponent popup, Priority priority) {
                throw new UnsupportedOperationException();
            }
        };
        java.awt.EventQueue events = new java.awt.EventQueue() {
            @Override
            protected void dispatchEvent(java.awt.AWTEvent event) {
                Lookups.executeWith(new ProxyLookup(Lookups.fixed(balloons), Lookup.getDefault()),
                        () -> super.dispatchEvent(event));
            }

            @Override
            public void pop() {
                super.pop();
            }
        };
        java.awt.Toolkit.getDefaultToolkit().getSystemEventQueue().push(events);
        try {
            SwingUtilities.invokeAndWait(() -> rack.setProjectDir(dir.toFile()));
            service.awaitPatchIdle();
            SwingUtilities.invokeAndWait(() -> { });
        } finally {
            SwingUtilities.invokeAndWait(() -> pop(events));
        }
    }

    private static void pop(java.awt.EventQueue events) {
        try {
            events.getClass().getMethod("pop").invoke(events);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }

    private void click() throws Exception {
        SwingUtilities.invokeAndWait(() -> clicks.get(0).actionPerformed(null));
    }

    private List<String> types() throws Exception {
        List<String> out = new ArrayList<>();
        SwingUtilities.invokeAndWait(() -> rack.getDevices().stream().map(RackDevice::getTypeId).forEach(out::add));
        return out;
    }

    @Test
    @DisplayName("clicked after another project was opened, it brings nothing into that one's rack, and says so")
    void clickedInAnotherProject() throws Exception {
        aim(blog);

        click();

        assertThat(types()).containsExactly("http");
        assertThat(said).containsExactly(Bundle.RackService_resumeLeft("shop"));
    }

    @Test
    @DisplayName("another project is opened under the trust question of the click: nothing is brought into its rack")
    void anotherProjectUnderTheQuestion() throws Exception {
        WorkspaceTrust.clearForTest();
        RackService.resumeQuestion = folder -> {
            rack.setProjectDir(blog.toFile());
            return true;
        };

        click();

        assertThat(types()).containsExactly("http");
        assertThat(said).containsExactly(Bundle.RackService_resumeLeft("shop"));
    }

    @Test
    @DisplayName("away and back before the click: the devices brought back are the ones in the rack now, not the ones that were thrown away")
    void awayAndBack() throws Exception {
        List<RackDevice> then = List.copyOf(rack.getDevices());
        aim(blog);
        aim(shop);

        click();

        assertThat(types()).containsExactly("tempo", "console");
        assertThat(then).allMatch(RackDevice::isDisposed);
        assertThat(rack.getDevices()).noneMatch(RackDevice::isDisposed);
        assertThat(rack.getDevices().get(0).isResumable()).as("TEMPO runs again").isTrue();
        assertThat(said).isEmpty();
    }

    @Test
    @DisplayName("the control: clicked in its own project it brings back what ran")
    void clickedInItsOwnProject() throws Exception {
        click();

        assertThat(types()).containsExactly("tempo", "console");
        assertThat(rack.getDevices().get(0).isResumable()).isTrue();
        assertThat(said).isEmpty();
    }
}
