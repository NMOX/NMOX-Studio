package org.nmox.studio.rack.devices;

import java.awt.Container;
import java.io.File;
import java.lang.management.ManagementFactory;
import java.lang.management.MonitorInfo;
import java.lang.management.ThreadInfo;
import java.lang.management.ThreadMXBean;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import javax.swing.JPanel;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.nmox.studio.rack.TrustedTempFolders;
import org.nmox.studio.rack.model.Rack;
import org.nmox.studio.rack.model.RackDevice;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * No lock of ours is held where Swing asks for AWT's tree lock. The event
 * thread holds the tree lock while it adds, lays out and paints, and asks us
 * for the rack's devices, its cables and the shelf from there: a worker that
 * held one of our locks and then made a component would wait for it, and it
 * for the worker. The first rack is the one thing built under a lock, and has
 * its own rule ({@code BuiltOnce}).
 *
 * <p>Measured, not read: this thread holds the tree lock, a worker does the
 * work, and where it stops for the tree lock the JVM says what it holds.
 */
class TreeLockTest {

    private static final Object TREE_LOCK = new Container().getTreeLock();

    @AfterEach
    void reset() {
        UserDevices.dirOverride = null;
        UserDevices.invalidate();
    }

    /** What the worker held when it first asked for the tree lock; empty when it held nothing, or never asked. */
    private static List<String> heldAtTheTreeLock(Callable<?> work) throws Exception {
        FutureTask<Object> task = new FutureTask<>(work::call);
        Thread worker = new Thread(task, "a worker");
        worker.setDaemon(true);
        ThreadMXBean threads = ManagementFactory.getThreadMXBean();
        List<String> held = new ArrayList<>();
        long end = System.nanoTime() + TimeUnit.SECONDS.toNanos(60);
        synchronized (TREE_LOCK) {
            worker.start();
            while (!task.isDone()) {
                ThreadInfo t = threads.getThreadInfo(new long[] {worker.threadId()}, true, false)[0];
                if (t != null && t.getThreadState() == Thread.State.BLOCKED && t.getLockInfo() != null
                        && t.getLockInfo().getIdentityHashCode() == System.identityHashCode(TREE_LOCK)) {
                    for (MonitorInfo m : t.getLockedMonitors()) {
                        held.add(m.getClassName() + ", taken in " + m.getLockedStackFrame());
                    }
                    break;
                }
                assertThat(System.nanoTime()).as("the worker waits for something else").isLessThan(end);
                Thread.onSpinWait();
            }
        }
        task.get(60, TimeUnit.SECONDS);
        return held;
    }

    @Test
    @DisplayName("a lock held around a new component is seen")
    void theMeasureSees() throws Exception {
        Object ours = new Object();
        assertThat(heldAtTheTreeLock(() -> {
            synchronized (ours) {
                return new JPanel();
            }
        })).singleElement().asString().contains("theMeasureSees");
        assertThat(heldAtTheTreeLock(JPanel::new)).isEmpty();
    }

    @Test
    @DisplayName("every device is added, removed and brought back without the rack's lock around a component")
    void theRack() throws Exception {
        List<String> held = new ArrayList<>();
        for (DeviceCatalog.Entry type : DeviceCatalog.all()) {
            Rack rack = new Rack();
            rack.setProjectDir(TrustedTempFolders.root());
            rack.enableUndoCapture();
            RackDevice device = type.create();
            try {
                heldAtTheTreeLock(() -> { rack.addDevice(device); return null; }).forEach(h -> held.add(type.id() + " added: " + h));
                heldAtTheTreeLock(() -> { rack.removeDevice(device); return null; }).forEach(h -> held.add(type.id() + " removed: " + h));
                heldAtTheTreeLock(() -> { rack.undo(); return null; }).forEach(h -> held.add(type.id() + " brought back: " + h));
            } finally {
                rack.shutdown();
            }
        }
        assertThat(held).isEmpty();
    }

    @Test
    @DisplayName("a person's own device file is tried for size without the shelf's lock")
    void theShelf(@TempDir File dir) throws Exception {
        Files.writeString(dir.toPath().resolve("hello.json"), "{\"id\":\"com.example.hello\",\"title\":\"HELLO\",\"tagline\":\"t\","
                + "\"category\":\"AUTOMATE\",\"usage\":\"GO runs the command and lights FAIL when the exit code is not zero.\\n"
                + "Patch DONE onward to chain another device after this one.\","
                + "\"buttons\":[{\"label\":\"GO\",\"role\":\"GO\",\"command\":[\"npm\"]}]}");
        UserDevices.dirOverride = dir;
        UserDevices.invalidate();

        assertThat(heldAtTheTreeLock(UserDevices::all)).isEmpty();
        assertThat(UserDevices.all()).hasSize(1);
    }
}
