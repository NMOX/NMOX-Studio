package org.nmox.studio.rack.service;

import java.io.File;
import java.lang.management.ManagementFactory;
import java.lang.management.ThreadInfo;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import javax.swing.JPanel;
import javax.swing.SwingUtilities;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The first rack is built by whoever asks for it first, and that can be the
 * platform's "Opening projects" thread while the window's own parts are
 * being added. Building it makes Swing components, which take AWT's tree
 * lock; the parts are added under that lock, and the status line asks for
 * the rack as it arrives. Each waited for the other for good, until 3.24.15.
 *
 * <p>In a program of its own: two threads that wait for each other never end,
 * and the event thread is one of them.
 */
class FirstRackTest {

    /** The status line arrives while another thread, which came first, is building the rack. */
    static final class TheStatusLineArrives {

        public static void main(String[] args) throws Exception {
            File project = new File(args[0]);
            CountDownLatch opened = new CountDownLatch(1);
            CountDownLatch arrived = new CountDownLatch(1);
            Thread opening = new Thread(() -> {
                RackService.getDefault().openProject(project);
                opened.countDown();
            }, "Opening projects");
            opening.setDaemon(true);
            JPanel line = new JPanel();
            line.add(new JPanel() {
                @Override
                public void addNotify() {
                    super.addNotify();
                    opening.start();
                    // until it is inside, and asks for the lock this thread holds
                    while (!waitsForTheTreeLock(opening) && opening.isAlive()) {
                        Thread.onSpinWait();
                    }
                }
            });
            line.add(new GitStatusLine().getStatusLineElement());
            SwingUtilities.invokeLater(() -> {
                line.addNotify();
                arrived.countDown();
            });
            for (int i = 0; i < 600 && !(arrived.await(100, TimeUnit.MILLISECONDS) && opened.await(100, TimeUnit.MILLISECONDS)); i++) {
                long[] dead = ManagementFactory.getThreadMXBean().findDeadlockedThreads();
                if (dead != null) {
                    for (ThreadInfo t : ManagementFactory.getThreadMXBean().getThreadInfo(dead)) {
                        System.out.println(t.getThreadName() + " waits for " + t.getLockName() + " of " + t.getLockOwnerName());
                    }
                    Runtime.getRuntime().halt(2);
                }
            }
            System.out.println(arrived.getCount() + opened.getCount() == 0
                    ? "both came through, " + RackService.getDefault().getRack().getDevices().size() + " device" : "late");
            Runtime.getRuntime().halt(0);
        }
    }

    private static boolean waitsForTheTreeLock(Thread thread) {
        ThreadInfo t = ManagementFactory.getThreadMXBean().getThreadInfo(thread.threadId());
        return t != null && t.getLockInfo() != null
                && t.getLockInfo().getIdentityHashCode() == System.identityHashCode(BuiltOnce.TREE_LOCK);
    }

    @Test
    @DisplayName("the status line that arrives while another thread builds the first rack does not wait for it")
    void neitherWaitsForTheOther(@TempDir Path home) throws Exception {
        Path project = Files.createDirectories(home.resolve("shop"));
        Path said = home.resolve("said.txt");
        Process child = new ProcessBuilder(List.of(ProcessHandle.current().info().command().orElseThrow(),
                "-Djava.awt.headless=true", "-Duser.home=" + home,
                "-Djava.util.prefs.PreferencesFactory=org.netbeans.junit.internal.MemoryPreferencesFactory",
                "-cp", System.getProperty("java.class.path"), TheStatusLineArrives.class.getName(), project.toString()))
                .redirectErrorStream(true).redirectOutput(said.toFile()).start();
        try {
            assertThat(child.waitFor(120, TimeUnit.SECONDS)).as("the program ended").isTrue();
        } finally {
            child.destroyForcibly().waitFor();
        }
        assertThat(Files.readString(said, StandardCharsets.UTF_8)).contains("both came through, 1 device");
    }
}
