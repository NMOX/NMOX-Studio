package org.nmox.studio.core.util;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The single-file stat poller behind the .nmoxapi.json reload. tick()
 * is synchronous, so these tests drive it directly; one thread smoke
 * test proves the loop loops.
 */
class FilePulseTest {

    @TempDir
    Path dir;

    @Test
    @DisplayName("first tick primes; a stamp change fires once with the new stamp")
    void primeThenFireOnce() throws Exception {
        Path file = dir.resolve(".nmoxapi.json");
        Files.writeString(file, "{}");
        List<long[]> events = new ArrayList<>();
        FilePulse pulse = new FilePulse(file.toFile(),
                (m, s) -> events.add(new long[]{m, s}));

        pulse.tick(); // prime
        assertThat(events).isEmpty();

        Files.writeString(file, "{\"collections\": []}");
        Files.setLastModifiedTime(file,
                FileTime.fromMillis(System.currentTimeMillis() + 5_000));
        pulse.tick();
        assertThat(events).hasSize(1);
        assertThat(events.get(0)[0]).isEqualTo(file.toFile().lastModified());
        assertThat(events.get(0)[1]).isEqualTo(file.toFile().length());

        pulse.tick(); // settled — silence
        pulse.tick();
        assertThat(events).hasSize(1);
    }

    @Test
    @DisplayName("the file vanishing reports -1/-1; reappearing reports the stamp")
    void vanishAndReappear() throws Exception {
        Path file = dir.resolve(".nmoxapi.json");
        Files.writeString(file, "{}");
        List<long[]> events = new ArrayList<>();
        FilePulse pulse = new FilePulse(file.toFile(),
                (m, s) -> events.add(new long[]{m, s}));
        pulse.tick(); // prime

        Files.delete(file);
        pulse.tick();
        assertThat(events).hasSize(1);
        assertThat(events.get(0)).containsExactly(-1L, -1L);

        Files.writeString(file, "{}");
        pulse.tick();
        assertThat(events).hasSize(2);
        assertThat(events.get(1)[1]).isEqualTo(2L); // "{}"
    }

    @Test
    @DisplayName("a missing file that stays missing never fires")
    void missingStaysQuiet() {
        List<long[]> events = new ArrayList<>();
        FilePulse pulse = new FilePulse(
                new File(dir.toFile(), "never.json"),
                (m, s) -> events.add(new long[]{m, s}));
        pulse.tick();
        pulse.tick();
        pulse.tick();
        assertThat(events).isEmpty();
    }

    @Test
    @DisplayName("started pulse notices a change on its own; stop() stops it")
    void threadLoopWorks() throws Exception {
        Path file = dir.resolve(".nmoxapi.json");
        Files.writeString(file, "{}");
        CountDownLatch seen = new CountDownLatch(1);
        FilePulse pulse = new FilePulse(file.toFile(),
                (m, s) -> seen.countDown());
        pulse.tick(); // prime before the thread races the write below
        pulse.start(50);
        try {
            Files.writeString(file, "{\"environments\": []}");
            Files.setLastModifiedTime(file,
                    FileTime.fromMillis(System.currentTimeMillis() + 5_000));
            assertThat(seen.await(10, TimeUnit.SECONDS))
                    .as("the pulse thread should see the edit")
                    .isTrue();
        } finally {
            pulse.stop();
        }
    }

    @Test
    @DisplayName("one who asks while another is about to tell waits for it: nothing new is only said after the news")
    void nobodyIsToldNothingBeforeTheNews() throws Exception {
        Path file = dir.resolve(".nmoxapi.json");
        Files.writeString(file, "{}");
        List<String> order = java.util.Collections.synchronizedList(new ArrayList<>());
        CountDownLatch noticed = new CountDownLatch(1);
        CountDownLatch tell = new CountDownLatch(1);
        FilePulse pulse = new FilePulse(file.toFile(), (m, s) -> {
            noticed.countDown();
            try {
                tell.await();
            } catch (InterruptedException stopped) {
                Thread.currentThread().interrupt();
            }
            order.add("told");
        });
        pulse.tick(); // prime
        Files.writeString(file, "{\"collections\": []}");
        Thread loop = new Thread(pulse::tick, "the pulse's own");
        Thread other = new Thread(() -> {
            pulse.tick();
            order.add("answered");
        }, "another");
        loop.start();
        assertThat(noticed.await(30, TimeUnit.SECONDS)).isTrue();
        other.start();
        while (other.getState() != Thread.State.BLOCKED && other.getState() != Thread.State.TERMINATED) {
            Thread.onSpinWait();
        }
        tell.countDown();
        loop.join(30_000);
        other.join(30_000);
        assertThat(order).containsExactly("told", "answered");
    }
}
