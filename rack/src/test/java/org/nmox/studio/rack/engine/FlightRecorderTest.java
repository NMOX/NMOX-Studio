package org.nmox.studio.rack.engine;

import java.util.concurrent.atomic.AtomicLong;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.nmox.studio.rack.engine.FlightRecorder.Kind;

import static org.assertj.core.api.Assertions.assertThat;

/** The fold logic, on an injected clock - no bus, no waiting. */
class FlightRecorderTest {

    private AtomicLong now;
    private FlightRecorder rec;

    @BeforeEach
    void fresh() {
        now = new AtomicLong(1_000_000);
        rec = new FlightRecorder(now::get);
    }

    private void tick(long ms) {
        now.addAndGet(ms);
    }

    @Test
    @DisplayName("Launch + exit pair into a run with a duration")
    void pairsLaunchAndExit() {
        rec.line("FORGE", "$ npm run build", false);
        tick(1_200);
        rec.line("FORGE", "[exit 0]", false);

        var timeline = rec.timeline();
        assertThat(timeline).hasSize(2);
        assertThat(timeline.get(0).kind()).isEqualTo(Kind.LAUNCH);
        assertThat(timeline.get(1).kind()).isEqualTo(Kind.EXIT_OK);
        assertThat(timeline.get(1).durationMs()).isEqualTo(1_200);
        assertThat(rec.last().device()).isEqualTo("FORGE");
    }

    @Test
    @DisplayName("Failures and error lines land on the tape; stack traces stay a sample")
    void recordsFailuresSampled() {
        rec.line("VERITAS", "$ npm test", false);
        for (int i = 0; i < 40; i++) {
            rec.line("VERITAS", "Error: assertion " + i, true);
        }
        tick(800);
        rec.line("VERITAS", "[exit 1]", true);

        long errors = rec.timeline().stream().filter(e -> e.kind() == Kind.ERROR).count();
        assertThat(errors).as("the first five, and those of the reason that are not among them").isEqualTo(7);
        assertThat(rec.last().kind()).isEqualTo(Kind.EXIT_FAIL);
        assertThat(rec.errorsSince(0)).hasSize(8); // and the failed exit
    }

    @Test
    @DisplayName("the statistics handed out stay as they were read, whatever the pumps record next")
    void statisticsAreACopy() {
        rec.line("FORGE", "$ npm run build", false);
        tick(1_000);
        rec.line("FORGE", "[exit 0]", false);

        var read = rec.statistics().get("FORGE"); // the faceplate and the timeline read it field by field
        rec.line("FORGE", "$ npm run build", false);
        tick(3_000);
        rec.line("FORGE", "[exit 0]", false);

        assertThat(read.count()).isEqualTo(1);
        assertThat(read.lastMs()).isEqualTo(1_000);
        assertThat(read.averageMs()).isEqualTo(1_000);
        assertThat(read.lastOkAt()).isEqualTo(1_001_000);
        assertThat(rec.statistics().get("FORGE").count()).as("and the next reading has it").isEqualTo(2);
    }

    @Test
    @DisplayName("The slow creep: a run far past its average raises the flag")
    void detectsSlowCreep() {
        for (long ms : new long[]{1000, 1100, 1050}) {
            rec.line("FORGE", "$ npm run build", false);
            tick(ms);
            rec.line("FORGE", "[exit 0]", false);
        }
        assertThat(rec.slowCreep()).isNull();

        rec.line("FORGE", "$ npm run build", false);
        tick(3_400);
        rec.line("FORGE", "[exit 0]", false);

        assertThat(rec.slowCreep()).isEqualTo("FORGE");
        var stats = rec.statistics().get("FORGE");
        assertThat(stats.lastMs()).isEqualTo(3_400);
        assertThat(stats.creeping()).isTrue();
    }

    @Test
    @DisplayName("The tape is a ring: capacity bounds memory")
    void ringBufferCaps() {
        for (int i = 0; i < 3_000; i++) {
            rec.line("PING", "$ run " + i, false);
        }
        assertThat(rec.timeline()).hasSize(2_000);
    }

    @Test
    @DisplayName("Export reads like a log a human would paste into a bug report")
    void exportIsReadable() {
        rec.line("FORGE", "$ npm run build", false);
        tick(1_500);
        rec.line("FORGE", "[exit 0]", false);
        String log = rec.export();
        assertThat(log).contains("FORGE").contains("LAUNCH").contains("npm run build")
                .contains("EXIT_OK").contains("(1.5s)");
    }

    @Test
    @DisplayName("The tape survives the JVM: journal writes and reloads")
    void journalRoundTrips(@org.junit.jupiter.api.io.TempDir java.io.File dir) {
        java.io.File journal = new java.io.File(dir, "flight.jsonl");

        FlightRecorder first = new FlightRecorder(now::get);
        first.attachJournal(journal);
        first.line("FORGE", "$ npm run build", false);
        tick(1_200);
        first.line("FORGE", "[exit 0]", false);
        // the journal append rides its own lane now (off the recorder monitor);
        // drain it before reading the file back
        FlightRecorder.awaitJournalIdle();
        assertThat(journal).exists();

        FlightRecorder reborn = new FlightRecorder(now::get);
        reborn.attachJournal(journal);
        assertThat(reborn.timeline()).hasSize(2);
        assertThat(reborn.timeline().get(1).kind()).isEqualTo(Kind.EXIT_OK);
        assertThat(reborn.timeline().get(1).durationMs()).isEqualTo(1_200);
    }

    @Test
    @DisplayName("Journal disk I/O rides JOURNAL_RP, never inline under the recorder monitor")
    void journalWritesOffTheMonitor() throws Exception {
        // Source gate for the rack-engine review's MED-1: record() must hand the
        // append to JOURNAL_RP, not call appendToJournal(e) inline — otherwise a
        // slow/full disk stalls every device's output pump (all funnel through
        // the recorder monitor) and blocks EDT readers behind a pump's write.
        String src = java.nio.file.Files.readString(java.nio.file.Path.of(
                "src/main/java/org/nmox/studio/rack/engine/FlightRecorder.java"),
                java.nio.charset.StandardCharsets.UTF_8);
        int m = src.indexOf("private void record(Event e)");
        assertThat(m).as("record() exists").isPositive();
        String body = src.substring(m, src.indexOf("\n    }", m));
        assertThat(body)
                .as("the append is posted to the journal lane")
                .contains("JOURNAL_RP.post(() -> appendToJournal(e))");
        assertThat(body)
                .as("the append is NOT run inline under the caller's monitor")
                .doesNotContain("        appendToJournal(e);");
    }

    @Test
    @DisplayName("each event carries the folder its run started in, through the journal too; a line of 3.24.30 has none (3.24.31)")
    void whereItStarted(@org.junit.jupiter.api.io.TempDir java.io.File dir) {
        FlightRecorder rec = new FlightRecorder(now::get);
        rec.launched("VERITAS", "$ npm test", new java.io.File(dir, "shop"));
        rec.launched("FORGE", "$ npm run build", new java.io.File(dir, "blog"));
        rec.line("VERITAS", "boom", true);
        rec.line("FORGE", "[exit 0]", false);
        rec.line("VERITAS", "[exit 1]", true);
        rec.launched("FORGE", "$ npm run build", null);
        rec.line("FORGE", "[exit 143] stopped", false);
        String shop = new java.io.File(dir, "shop").getAbsolutePath();
        String blog = new java.io.File(dir, "blog").getAbsolutePath();
        assertThat(rec.timeline()).extracting(FlightRecorder.Event::folder).containsExactly(shop, blog, shop, blog, shop, null, null);
        for (FlightRecorder.Event e : rec.timeline()) {
            assertThat(FlightRecorder.eventFromJson(FlightRecorder.eventToJson(e))).isEqualTo(e);
        }
        assertThat(FlightRecorder.eventFromJson("{\"at\":1,\"device\":\"A\",\"kind\":\"LAUNCH\",\"text\":\"x\",\"ms\":-1}").folder()).isNull();
    }

    @Test
    @DisplayName("A corrupt journal line is skipped, not fatal")
    void corruptJournalLineSkipped(@org.junit.jupiter.api.io.TempDir java.io.File dir) throws Exception {
        java.io.File journal = new java.io.File(dir, "flight.jsonl");
        java.nio.file.Files.writeString(journal.toPath(),
                FlightRecorder.eventToJson(new FlightRecorder.Event(1, "A", Kind.LAUNCH, "x", -1))
                + "\n{garbage\n");
        FlightRecorder rec2 = new FlightRecorder(now::get);
        rec2.attachJournal(journal);
        assertThat(rec2.timeline()).hasSize(1);
    }

    @Test
    @DisplayName("The journal rotates at its cap, keeping the newer half, still loadable")
    void journalRotates(@org.junit.jupiter.api.io.TempDir java.io.File dir) {
        java.io.File journal = new java.io.File(dir, "flight.jsonl");
        FlightRecorder writer = new FlightRecorder(now::get);
        writer.attachJournal(journal);

        // ~20k events at ~90 bytes/line crosses the 1.5MB cap and rotates
        for (int i = 0; i < 20_000; i++) {
            tick(1);
            writer.line("FORGE", "$ build-" + i, false);
        }
        // appends + rotation ride JOURNAL_RP now; drain before reading the file
        FlightRecorder.awaitJournalIdle();

        assertThat(journal.length())
                .as("rotation must keep the file near its cap, not unbounded")
                .isLessThan(2_000_000);

        FlightRecorder reborn = new FlightRecorder(now::get);
        reborn.attachJournal(journal);
        assertThat(reborn.timeline()).isNotEmpty();
        var lastLoaded = reborn.timeline().get(reborn.timeline().size() - 1);
        assertThat(lastLoaded.text())
                .as("the newest event survives rotation")
                .isEqualTo("build-19999");
    }

    @Test
    @DisplayName("a deliberate stop records STOPPED — neither a failure for last() nor a run for the stats (v2.84.0)")
    void stopReadsStopped() {
        rec.line("SOLDER", "$ npm run dev", false);
        now.addAndGet(2_000);
        rec.line("SOLDER", "[exit 143] stopped", false);
        var last = rec.last();
        assertThat(last.kind()).isEqualTo(FlightRecorder.Kind.STOPPED);
        assertThat(last.text()).isEqualTo("exit 143");
        assertThat(last.durationMs()).isEqualTo(2_000);
        assertThat(rec.errorsSince(0)).as("a stop is not an error").isEmpty();
        assertThat(rec.statistics().get("SOLDER")).as("a stop is not a run for the stats").isNull();
        // a trapped clean exit after the stop still reads STOPPED — the code does not decide
        rec.line("SOLDER", "$ npm run dev", false);
        rec.line("SOLDER", "[exit 0] stopped", false);
        assertThat(rec.last().kind()).isEqualTo(FlightRecorder.Kind.STOPPED);
    }

    @Test
    @DisplayName("a stop after a failure is the latest verdict — there is no failure left to explain (v2.84.0)")
    void stopAfterFailureClearsTheFailureToExplain() {
        rec.line("FORGE", "$ npm run build", false);
        rec.line("FORGE", "boom", true);
        rec.line("FORGE", "[exit 1]", false);
        assertThat(KvasirClient.FailureContext.fromRecorder(rec, "p")).isPresent();
        rec.line("FORGE", "$ npm run build", false);
        rec.line("FORGE", "[exit 143] stopped", false);
        assertThat(rec.last().kind()).isEqualTo(FlightRecorder.Kind.STOPPED);
        assertThat(KvasirClient.FailureContext.fromRecorder(rec, "p"))
                .as("the user's own stop is not a failure to diagnose").isEmpty();
    }

    @Test
    @DisplayName("two runs of one device in two folders: no folder is named until they have ended, rather than the wrong one")
    void twoRunsInTwoFolders(@org.junit.jupiter.api.io.TempDir java.io.File dir) {
        FlightRecorder rec = new FlightRecorder(() -> 1L);
        java.io.File shop = new java.io.File(dir, "shop");
        java.io.File blog = new java.io.File(dir, "blog");
        rec.launched("RUN", "$ npm run a", shop);
        rec.launched("RUN", "$ npm run b", blog);
        rec.line("RUN", "[exit 1]", true);
        rec.launched("RUN", "$ npm run b", blog);
        rec.launched("RUN", "$ npm run b", blog);
        rec.line("RUN", "[exit 1]", true);
        String later = blog.getAbsolutePath();
        assertThat(rec.timeline()).extracting(FlightRecorder.Event::folder)
                .containsExactly(shop.getAbsolutePath(), null, null, later, later, later);
    }
}
