package org.nmox.studio.rack.engine;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.condition.DisabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.api.io.TempDir;
import org.nmox.studio.rack.JavaChild;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The interactive-process capability, proven end to end against
 * a program that gives back what it reads ({@link JavaChild.Repeats}) — so the REPL's
 * type-in / read-out round trip is verified without any language
 * interpreter installed. This is the opposite guarantee to
 * CommandExecutor's: here stdin STAYS OPEN.
 *
 * <p>The shutdown half asserts {@link InteractiveProcess#rungsTaken()} —
 * the ladder as an OUTCOME — rather than the wall clock it used to time.
 * Every remaining duration here is a one-sided leash on an event that must
 * happen (a latch await, a hang guard), never a measurement of how fast the
 * machine is.
 */
class InteractiveProcessTest {

    @Test
    @DisplayName("A line sent to stdin comes back on stdout — the REPL round trip")
    void echoRoundTrip() throws Exception {
        List<String> out = new CopyOnWriteArrayList<>();
        CountDownLatch gotLine = new CountDownLatch(1);
        AtomicInteger exit = new AtomicInteger(Integer.MIN_VALUE);
        CountDownLatch exited = new CountDownLatch(1);

        InteractiveProcess repl = InteractiveProcess.start(
                JavaChild.command(JavaChild.Repeats.class), null,
                line -> { out.add(line); gotLine.countDown(); },
                err -> { },
                code -> { exit.set(code); exited.countDown(); });

        assertThat(repl.isAlive()).isTrue();
        repl.send("hello repl");
        assertThat(gotLine.await(30, TimeUnit.SECONDS))
                .as("the line came back").isTrue();
        assertThat(out).contains("hello repl");

        repl.gracesForTest(TimeUnit.SECONDS.toMillis(30), 50);
        repl.stop(); // closes stdin: it sees the end of its input and exits 0
        assertThat(exited.await(30, TimeUnit.SECONDS)).isTrue();
        assertThat(exit.get()).isZero();
        assertThat(repl.isAlive()).isFalse();
    }

    /**
     * What a person's STOP rests on. The device types on the event thread
     * and a cable feeds it from the router; a program that reads nothing
     * leaves the pipe to fill, and the line that no longer fits kept its
     * writer, whoever that was, and then everybody who wanted the same
     * stream: the next line typed, and the end of input STOP begins with.
     */
    @Test
    @DisplayName("a program that does not read holds neither the hand that types nor the STOP")
    void typingAndStoppingNeverWaitForTheReader() throws Exception {
        CountDownLatch up = new CountDownLatch(1);
        CountDownLatch exited = new CountDownLatch(1);
        InteractiveProcess repl = InteractiveProcess.start(JavaChild.command(JavaChild.Waits.class, "up"), null,
                line -> up.countDown(), err -> { }, code -> exited.countDown());
        assertThat(up.await(30, TimeUnit.SECONDS)).isTrue();
        repl.gracesForTest(50, TimeUnit.SECONDS.toMillis(30));

        // more than any system's pipe takes
        CompletableFuture<Void> typed = CompletableFuture.runAsync(() -> repl.send("x".repeat(500_000)));
        CompletableFuture<Boolean> stopped = CompletableFuture.supplyAsync(() -> {
            typed.copy().orTimeout(5, TimeUnit.SECONDS).exceptionally(stuck -> null).join();
            boolean free = typed.isDone();
            repl.stop();
            return free;
        });
        // (held, both would come back when the program leaves by itself, after a minute)
        assertThat(typed).as("the line was taken").succeedsWithin(30, TimeUnit.SECONDS);
        assertThat(stopped).as("STOP came back, and the hand that typed was free before it").succeedsWithin(30, TimeUnit.SECONDS)
                .isEqualTo(true);
        assertThat(repl.rungsTaken()).containsExactly(InteractiveProcess.Rung.EOF, InteractiveProcess.Rung.TERM);
        assertThat(exited.await(30, TimeUnit.SECONDS)).isTrue();
    }

    @Test
    @DisplayName("lines arrive whole and in the order they were typed, and the end of input after the last of them")
    void everyLineBeforeTheEnd() throws Exception {
        List<String> out = new CopyOnWriteArrayList<>();
        CountDownLatch exited = new CountDownLatch(1);
        CountDownLatch all = new CountDownLatch(200);
        InteractiveProcess repl = InteractiveProcess.start(JavaChild.command(JavaChild.Repeats.class), null,
                line -> { out.add(line); all.countDown(); }, err -> { }, code -> exited.countDown());
        repl.gracesForTest(TimeUnit.SECONDS.toMillis(30), 50);
        List<String> typed = new java.util.ArrayList<>();
        for (int i = 0; i < 200; i++) {
            typed.add("line " + i);
            assertThat(repl.send("line " + i)).isTrue();
        }
        repl.stop(); // at once: what was typed before it is still delivered

        assertThat(all.await(30, TimeUnit.SECONDS)).isTrue();
        assertThat(out).containsExactlyElementsOf(typed);
        assertThat(exited.await(30, TimeUnit.SECONDS)).isTrue();
        assertThat(repl.rungsTaken()).containsExactly(InteractiveProcess.Rung.EOF);
        assertThat(repl.send("too late")).as("an ended program takes nothing").isFalse();
    }

    @Test
    @DisplayName("what waits for a program that does not read is bounded, and the line over the bound is refused")
    void whatWaitsIsBounded() throws Exception {
        CountDownLatch up = new CountDownLatch(1);
        InteractiveProcess repl = InteractiveProcess.start(JavaChild.command(JavaChild.Waits.class, "up"), null,
                line -> up.countDown(), err -> { }, code -> { });
        try {
            assertThat(up.await(30, TimeUnit.SECONDS)).isTrue();
            String line = "x".repeat(InteractiveProcess.MAX_WAITING_CHARS / 2);
            assertThat(repl.send(line)).isTrue();
            assertThat(repl.send(line)).as("over the bound with what waits before it").isFalse();
            assertThat(repl.isAlive()).isTrue();
        } finally {
            repl.gracesForTest(50, TimeUnit.SECONDS.toMillis(30));
            repl.stop();
        }
    }

    @Test
    @DisplayName("what was written makes room: a program that reads takes more in all than may wait at once")
    void whatWasWrittenMakesRoom() throws Exception {
        java.util.concurrent.Semaphore back = new java.util.concurrent.Semaphore(0);
        InteractiveProcess repl = InteractiveProcess.start(JavaChild.command(JavaChild.Repeats.class), null,
                line -> back.release(), err -> { }, code -> { });
        try {
            String line = "x".repeat(InteractiveProcess.MAX_WAITING_CHARS * 3 / 10);
            for (int i = 0; i < 6; i++) {
                assertThat(repl.send(line)).as("line " + i).isTrue();
                assertThat(back.tryAcquire(30, TimeUnit.SECONDS)).as("line " + i + " was read").isTrue();
            }
        } finally {
            repl.stop();
        }
    }

    @Test
    @DisplayName("a refused line takes no room, and after STOP nothing is taken although the program still lives")
    void whatWasRefusedTakesNoRoom() throws Exception {
        JavaChild.MayRead may = new JavaChild.MayRead();
        CountDownLatch up = new CountDownLatch(1);
        CountDownLatch exited = new CountDownLatch(1);
        InteractiveProcess repl = InteractiveProcess.start(JavaChild.command(JavaChild.ReadsWhenItMay.class, may.port(), "1"), null,
                line -> up.countDown(), err -> { }, code -> exited.countDown());
        repl.gracesForTest(TimeUnit.SECONDS.toMillis(60), 50);
        assertThat(up.await(30, TimeUnit.SECONDS)).isTrue();
        String line = "x".repeat(InteractiveProcess.MAX_WAITING_CHARS * 6 / 10);
        assertThat(repl.send(line)).isTrue();
        for (int i = 0; i < 3; i++) {
            assertThat(repl.send(line)).as("over the bound").isFalse();
        }
        may.blocks(1);
        until(repl::hasCaughtUp);
        assertThat(repl.send(line)).as("the first one is read, and the refused ones are not waiting").isTrue();

        CompletableFuture<Void> stopped = CompletableFuture.runAsync(repl::stop);
        until(() -> !repl.takesInput());
        assertThat(repl.isAlive()).isTrue();
        assertThat(repl.send("too late")).isFalse();
        may.close();
        assertThat(stopped).succeedsWithin(60, TimeUnit.SECONDS);
        assertThat(exited.await(30, TimeUnit.SECONDS)).isTrue();
        assertThat(repl.rungsTaken()).containsExactly(InteractiveProcess.Rung.EOF);
    }

    @Test
    @DisplayName("a program that closed its input takes nothing more, although it lives")
    void aClosedInput() throws Exception {
        CountDownLatch closed = new CountDownLatch(1);
        InteractiveProcess repl = InteractiveProcess.start(JavaChild.command(JavaChild.ClosesItsInput.class), null,
                line -> closed.countDown(), err -> { }, code -> { });
        try {
            assertThat(closed.await(30, TimeUnit.SECONDS)).isTrue();
            until(() -> !repl.send("is anybody there"));
            assertThat(repl.takesInput()).isFalse();
            assertThat(repl.isAlive()).isTrue();
        } finally {
            repl.gracesForTest(50, TimeUnit.SECONDS.toMillis(30));
            repl.stop();
        }
    }

    @Test
    @DisplayName("the thread that writes ends with the program")
    void noThreadIsLeft() throws Exception {
        java.util.Set<Thread> before = writers();
        CountDownLatch exited = new CountDownLatch(1);
        InteractiveProcess.start(JavaChild.command(JavaChild.Says.class, "bye"), null,
                line -> { }, err -> { }, code -> exited.countDown());
        java.util.Set<Thread> its = writers();
        its.removeAll(before);
        assertThat(exited.await(30, TimeUnit.SECONDS)).isTrue();
        for (Thread writer : its) {
            assertThat(writer.join(java.time.Duration.ofSeconds(30))).as("the writer ended").isTrue();
        }
        assertThat(its.size()).as("one, unless the program was quicker than this test").isLessThanOrEqualTo(1);
    }

    private static java.util.Set<Thread> writers() {
        java.util.Set<Thread> found = new java.util.HashSet<>(Thread.getAllStackTraces().keySet());
        found.removeIf(t -> !t.getName().equals("nmox-repl-in"));
        return found;
    }

    private static void until(java.util.function.BooleanSupplier there) {
        long end = System.nanoTime() + TimeUnit.SECONDS.toNanos(60);
        while (!there.getAsBoolean()) {
            assertThat(System.nanoTime()).as("it came to that").isLessThan(end);
            Thread.onSpinWait();
        }
    }

    @Test
    @DisplayName("Starting a missing binary throws so the device can speak human")
    void missingBinaryThrows() {
        org.junit.jupiter.api.Assertions.assertThrows(java.io.IOException.class, () ->
                InteractiveProcess.start(
                        List.of("nmox-definitely-not-a-real-binary-xyz"), null,
                        l -> { }, e -> { }, c -> { }));
    }

    @Test
    @DisplayName("A throwing line consumer does not kill the pump — later lines still arrive")
    void throwingConsumerDoesNotKillThePump() throws Exception {
        List<String> out = new CopyOnWriteArrayList<>();
        CountDownLatch gotSecond = new CountDownLatch(1);

        InteractiveProcess repl = InteractiveProcess.start(
                JavaChild.command(JavaChild.Repeats.class), null,
                line -> {
                    out.add(line);
                    if (line.contains("boom")) {
                        // the old pump died here: the pipe then filled, the
                        // interpreter blocked on write, and the REPL hung
                        throw new IllegalStateException("consumer bug");
                    }
                    if (line.contains("after")) {
                        gotSecond.countDown();
                    }
                },
                err -> { },
                code -> { });
        try {
            repl.send("boom");
            repl.send("after");
            assertThat(gotSecond.await(30, TimeUnit.SECONDS))
                    .as("the pump survives a consumer exception").isTrue();
            assertThat(out).contains("boom", "after");
        } finally {
            repl.stop();
        }
    }

    /**
     * A child that ignores EOF (it never reads stdin) and TERM (trapped), so
     * only the KILL rung can end it — exactly the orphan shape the shutdown
     * reaper must never leave behind.
     */
    private static InteractiveProcess termTrapper(CountDownLatch exited) throws Exception {
        return InteractiveProcess.start(
                List.of("bash", "-c", "trap '' TERM; while true; do sleep 0.2; done"),
                null, l -> { }, e -> { }, code -> exited.countDown());
    }

    @Test
    @DisplayName("a program that does not read its input is ended all the same, on every system")
    void stopEndsOneThatDoesNotListen() throws Exception {
        CountDownLatch up = new CountDownLatch(1);
        CountDownLatch exited = new CountDownLatch(1);
        InteractiveProcess repl = InteractiveProcess.start(JavaChild.command(JavaChild.Waits.class, "up"), null,
                line -> up.countDown(), err -> { }, code -> exited.countDown());
        assertThat(up.await(30, TimeUnit.SECONDS)).isTrue();

        repl.gracesForTest(50, TimeUnit.SECONDS.toMillis(30));
        repl.stop();

        assertThat(repl.rungsTaken()).containsExactly(InteractiveProcess.Rung.EOF, InteractiveProcess.Rung.TERM);
        assertThat(exited.await(10, TimeUnit.SECONDS)).isTrue();
        assertThat(repl.isAlive()).isFalse();
    }

    @Test
    @DisabledOnOs(value = OS.WINDOWS, disabledReason = "LAW_DOES_NOT_APPLY: Windows has no way to ask a program to end, so none can refuse or take its time")
    @DisplayName("stop() escalates TERM to KILL, so a TERM-trapping REPL cannot orphan")
    void stopEscalatesToKillForTermTrappers() throws Exception {
        CountDownLatch exited = new CountDownLatch(1);
        InteractiveProcess repl = termTrapper(exited);
        assertThat(repl.isAlive()).isTrue();

        // graces shortened so the rung the trapper cannot survive arrives at
        // once: the child never exits, so a short wait can only EXPIRE — the
        // ladder below is the same whatever the scheduler is doing. The old
        // shape asserted the elapsed WALL CLOCK of the shipped graces, which
        // measured this machine (7,449 ms under load against a 5,000 ms
        // bound; 3,188 ms alone) rather than the escalation.
        repl.gracesForTest(50, 50);
        repl.stop();

        assertThat(repl.rungsTaken())
                .as("EOF offered, ignored; TERM sent, trapped; KILL — in that order")
                .containsExactly(InteractiveProcess.Rung.EOF,
                        InteractiveProcess.Rung.TERM,
                        InteractiveProcess.Rung.KILL);
        assertThat(exited.await(10, TimeUnit.SECONDS))
                .as("the TERM-trapping child was force-killed").isTrue();
        assertThat(repl.isAlive()).isFalse();
    }

    @Test
    @DisplayName("A child that quits on EOF is never signalled — the ladder stops at its first rung")
    void stopStopsAtEofForAWellBehavedChild() throws Exception {
        CountDownLatch exited = new CountDownLatch(1);
        InteractiveProcess repl = InteractiveProcess.start(
                JavaChild.command(JavaChild.Repeats.class), null, l -> { }, e -> { }, code -> exited.countDown());
        assertThat(repl.isAlive()).isTrue();

        // a generous EOF grace so "it took the EOF" cannot lose a race: an
        // unconditional escalation still shows its TERM here, whatever the
        // machine is doing
        repl.gracesForTest(TimeUnit.SECONDS.toMillis(30), 50);
        repl.stop();

        assertThat(repl.rungsTaken())
                .as("it quits on end-of-input, so no signal is ever sent")
                .containsExactly(InteractiveProcess.Rung.EOF);
        assertThat(exited.await(10, TimeUnit.SECONDS)).isTrue();
        assertThat(repl.isAlive()).isFalse();
    }

    @Test
    @DisabledOnOs(value = OS.WINDOWS, disabledReason = "LAW_DOES_NOT_APPLY: Windows has no way to ask a program to end, so none can refuse or take its time")
    @Timeout(60) // a leash against a HANG, not a measurement of speed
    @DisplayName("stop() with the SHIPPED graces still returns, and still kills the trapper")
    void shippedGracesEscalateAndStayBounded() throws Exception {
        // the end-to-end POSIX proof at the graces a user actually gets: no
        // seam, no stopwatch. Boundedness is proven by RETURNING at all —
        // an untimed waitFor on a child that never exits never comes back,
        // which is a hang, not a slow pass, so the leash above is one-sided.
        CountDownLatch exited = new CountDownLatch(1);
        InteractiveProcess repl = termTrapper(exited);
        assertThat(repl.isAlive()).isTrue();

        repl.stop();

        assertThat(repl.rungsTaken())
                .as("the shipped graces walk the whole ladder for a trapper")
                .containsExactly(InteractiveProcess.Rung.EOF,
                        InteractiveProcess.Rung.TERM,
                        InteractiveProcess.Rung.KILL);
        // the exit callback fires from waitFor() returning, so this latch is
        // the OS itself saying the child was reaped — the orphan guarantee,
        // asserted rather than timed
        assertThat(exited.await(10, TimeUnit.SECONDS))
                .as("nothing of the trapper survives stop()").isTrue();
        assertThat(repl.isAlive()).isFalse();
    }

    /** An app that starts a session, types a line into it and quits; nobody stops the session. */
    public static final class Quits {

        public static void main(String[] args) throws Exception {
            CountDownLatch up = new CountDownLatch(1);
            InteractiveProcess session = InteractiveProcess.start(
                    args.length == 0 ? JavaChild.command(JavaChild.Waits.class, "up") : JavaChild.command(JavaChild.Remembers.class, args[0]),
                    null, line -> up.countDown(), line -> {
                    }, code -> {
                    });
            if (args.length > 0) {
                session.gracesForTest(60_000, 60_000); // on a slow machine too, only the end of its input may end it
            }
            up.await();
            session.send("typed and not written yet");
            ProcessHandle.current().children().forEach(child -> System.out.println(child.pid()));
            System.exit(0);
        }
    }

    /** What the app said before it was gone. */
    private static String quit(Path dir, String... args) throws Exception {
        List<String> command = new java.util.ArrayList<>(List.of(ProcessHandle.current().info().command().orElseThrow(), "-Djava.awt.headless=true",
                "-cp", System.getProperty("surefire.test.class.path", System.getProperty("java.class.path")), Quits.class.getName()));
        command.addAll(List.of(args));
        Path said = dir.resolve("said.txt");
        Process app = new ProcessBuilder(command).redirectErrorStream(true).redirectOutput(said.toFile()).start();
        assertThat(app.waitFor(60, TimeUnit.SECONDS)).isTrue();
        return Files.readString(said);
    }

    private static long session(String said) {
        return said.lines().filter(line -> line.matches("\\d+")).mapToLong(Long::parseLong).findFirst().orElseThrow(() -> new AssertionError(said));
    }

    private static boolean gone(long pid, int seconds) throws Exception {
        try {
            ProcessHandle.of(pid).map(ProcessHandle::onExit).orElse(CompletableFuture.completedFuture(null)).get(seconds, TimeUnit.SECONDS);
            return true;
        } catch (java.util.concurrent.TimeoutException running) {
            return false;
        }
    }

    @Test
    @DisplayName("quitting the app lets a session finish: what its program had not written yet is written")
    void quittingLetsItFinish(@TempDir Path dir) throws Exception {
        Path kept = dir.resolve("kept.txt");
        String said = quit(dir, kept.toString());
        assertThat(gone(session(said), 30)).isTrue();
        assertThat(kept).as(said).hasContent("typed and not written yet");
    }

    @Test
    @DisplayName("quitting the app ends a session whose program does not go by itself")
    void quittingEndsIt(@TempDir Path dir) throws Exception {
        assertThat(gone(session(quit(dir)), 10)).as("it would have lived for a minute").isTrue();
    }

    @Test
    @DisplayName("the commands' reaper leaves a session alone, and its own asks before it ends one")
    void endsWithTheApp() throws Exception {
        InteractiveProcess session = InteractiveProcess.start(
                org.nmox.studio.rack.JavaChild.command(org.nmox.studio.rack.JavaChild.Repeats.class),
                org.nmox.studio.rack.TrustedTempFolders.root(), line -> {
                }, line -> {
                }, code -> {
                });
        session.gracesForTest(60_000, 60_000); // however slow the machine, it is the end of input that ends it
        try {
            CommandExecutor.reapLiveNow();
            assertThat(session.isAlive()).as("the commands' reaper begins with the TERM").isTrue();
            InteractiveProcess.stopAllNow();
            session.stop();
            assertThat(session.isAlive()).isFalse();
            assertThat(session.rungsTaken()).as("it was asked, and went by itself").containsOnly(InteractiveProcess.Rung.EOF);
        } finally {
            session.gracesForTest(1, 1);
            session.stop();
        }
    }
}
