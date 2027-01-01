package org.nmox.studio.rack.devices;

import java.awt.Component;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import javax.swing.SwingUtilities;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.nmox.studio.rack.engine.FlightRecorder;
import org.nmox.studio.rack.model.Rack;
import org.nmox.studio.rack.ui.controls.LcdDisplay;

import static org.assertj.core.api.Assertions.assertThat;

/** What changed since green is read by a worker: the window goes on while the disk thinks. */
class BlackboxReadsElsewhereTest {

    @TempDir
    Path dir;
    private Rack rack;
    private BlackboxDevice blackbox;

    @BeforeEach
    void aRack() {
        rack = new Rack();
        rack.setProjectDir(dir.toFile());
        blackbox = new BlackboxDevice();
        rack.addDevice(blackbox);
    }

    @AfterEach
    void gone() {
        rack.shutdown();
    }

    private static void run(String device, int code) {
        FlightRecorder.getDefault().line(device, "$ npm test", false);
        FlightRecorder.getDefault().line(device, "[exit " + code + "]", false);
    }

    private String health() throws Exception {
        String[] text = new String[1];
        SwingUtilities.invokeAndWait(() -> {
            for (Component c : blackbox.getComponents()) {
                if (c instanceof LcdDisplay lcd && "health".equals(lcd.getAccessibleContext().getAccessibleName())) {
                    text[0] = lcd.getText();
                }
            }
        });
        return text[0];
    }

    /** The window has asked, the disk has answered, the window has heard it. */
    private static void disk() throws Exception {
        SwingUtilities.invokeAndWait(() -> { });
        BlackboxDevice.DISK.post(() -> { }).waitFinished();
        SwingUtilities.invokeAndWait(() -> { });
    }

    private void change(String file) throws Exception {
        Files.setLastModifiedTime(Files.writeString(dir.resolve(file), "x"), FileTime.fromMillis(System.currentTimeMillis() + 60_000));
    }

    @Test
    @DisplayName("a failure is on the plate at once, and the count of changed files when the disk has answered, newest question first")
    void theWindowGoesOn() throws Exception {
        String device = "ELSEWHERE-" + System.nanoTime();
        run(device, 0);
        change("one.js");
        CountDownLatch thinks = new CountDownLatch(1);
        BlackboxDevice.DISK.post(() -> {
            try {
                assertThat(thinks.await(30, TimeUnit.SECONDS)).isTrue();
            } catch (InterruptedException ex) {
                throw new AssertionError(ex);
            }
        });
        run(device, 1);
        assertThat(health()).as("the window was not held").doesNotContain("CHANGED SINCE");
        change("two.js");
        thinks.countDown();
        disk();
        assertThat(health()).startsWith("2 FILES CHANGED SINCE LAST GREEN");

        change("three.js");
        run(device, 1);
        disk();
        assertThat(health()).startsWith("3 FILES CHANGED SINCE LAST GREEN");

        run(device, 0);
        disk();
        assertThat(health()).doesNotContain("CHANGED SINCE");
    }
}
