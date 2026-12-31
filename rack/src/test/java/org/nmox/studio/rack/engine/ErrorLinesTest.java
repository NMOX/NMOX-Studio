package org.nmox.studio.rack.engine;

import java.util.List;
import java.util.concurrent.atomic.AtomicLong;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.nmox.studio.rack.engine.KvasirClient.FailureContext;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * What KVASIR is told of a failed run. The outputs are those of the real
 * tools, taken 2026-12-31 from one wrong discount (30 where 36 was
 * expected), with the paths shortened.
 */
class ErrorLinesTest {

    private static final List<String> NODE = """
            \u2714 nothing off a small order (0.384417ms)
            \u2716 ten percent off forty (0.573ms)
            \u2139 tests 2
            \u2139 suites 0
            \u2139 pass 1
            \u2139 fail 1
            \u2139 duration_ms 60.3385

            \u2716 failing tests:

            test at cart.test.js:4:1
            \u2716 ten percent off forty (0.573ms)
              AssertionError [ERR_ASSERTION]: Expected values to be strictly equal:

              30 !== 36

                  at TestContext.<anonymous> (/shop/cart.test.js:4:44)
                  at Test.runInAsyncScope (node:internal/test_runner/test:882:14)
                generatedMessage: true,
                code: 'ERR_ASSERTION',
                actual: 30,
                expected: 36,
                operator: 'strictEqual',
              }
            """.lines().toList();
    private static final List<String> GO = """
            --- FAIL: TestTenPercent (0.00s)
                cart_test.go:9: total(40) = 30, want 36
            FAIL
            FAIL	cart	0.114s
            FAIL
            """.lines().toList();
    private static final List<String> CARGO = """

            running 1 test
            test ten_percent ... FAILED

            failures:

            ---- ten_percent stdout ----

            thread 'ten_percent' (9611176) panicked at src/lib.rs:3:20:
            assertion `left == right` failed
              left: 30
             right: 36
            note: run with `RUST_BACKTRACE=1` environment variable to display a backtrace

            failures:
                ten_percent

            test result: FAILED. 0 passed; 1 failed; 0 ignored; 0 measured; 0 filtered out; finished in 0.00s
            """.lines().toList();
    private static final List<String> CARGO_ERR = """
               Compiling cart v0.1.0 (/shop)
                Finished `test` profile [unoptimized + debuginfo] target(s) in 3.19s
                 Running unittests src/lib.rs (target/debug/deps/cart-abb54072cb138fb6)
            error: test failed, to rerun pass `--lib`
            """.lines().toList();
    private static final List<String> UNITTEST_ERR = """
            F
            ======================================================================
            FAIL: test_ten (test_unit.T.test_ten)
            ----------------------------------------------------------------------
            Traceback (most recent call last):
              File "/shop/test_unit.py", line 5, in test_ten
                self.assertEqual(total(40), 36)
                ~~~~~~~~~~~~~~~~^^^^^^^^^^^^^^^
            AssertionError: 30 != 36

            ----------------------------------------------------------------------
            Ran 1 test in 0.000s
            """.lines().toList();

    private final AtomicLong clock = new AtomicLong(1_000);
    private final FlightRecorder recorder = new FlightRecorder(clock::getAndIncrement);

    private FailureContext failed(List<String> err, List<String> out) {
        recorder.line("VERITAS", "$ npm test", false);
        err.forEach(line -> recorder.line("VERITAS", line, true));
        out.forEach(line -> recorder.line("VERITAS", line, false));
        recorder.line("VERITAS", "[exit 1]", false);
        return FailureContext.fromRecorder(recorder, "shop").orElseThrow();
    }

    @Test
    @DisplayName("each tool's five lines say what failed and what was expected, whichever stream they came on")
    void theReasonIsAmongTheFive() {
        assertThat(failed(List.of(), NODE).errorLines()).hasSize(ErrorLines.MOST)
                .contains("\u2716 ten percent off forty (0.573ms)", "  AssertionError [ERR_ASSERTION]: Expected values to be strictly equal:", "  30 !== 36");
        assertThat(failed(List.of(), GO).errorLines())
                .contains("--- FAIL: TestTenPercent (0.00s)", "    cart_test.go:9: total(40) = 30, want 36");
        assertThat(failed(CARGO_ERR, CARGO).errorLines()).hasSize(ErrorLines.MOST)
                .contains("test ten_percent ... FAILED", "  left: 30", " right: 36").noneMatch(l -> l.contains("Compiling"));
        assertThat(failed(UNITTEST_ERR, List.of()).errorLines()).hasSize(ErrorLines.MOST)
                .contains("FAIL: test_ten (test_unit.T.test_ten)", "AssertionError: 30 != 36").noneMatch(l -> l.contains("===="));
    }

    @Test
    @DisplayName("a tool that says why on stderr is heard as before, and a line of stdout that names nothing is not sent")
    void whatNamesNothing() {
        assertThat(failed(List.of("something odd happened", "and one line more"), List.of("listening on 3000", "bye")).errorLines())
                .containsExactly("something odd happened", "and one line more");
        assertThat(failed(List.of(), List.of("listening on 3000", "bye")).errorLines()).isEmpty();
    }

    @Test
    @DisplayName("the lines are those of the failed run alone, and a run that ended well puts none on the tape")
    void ofThisRun() {
        failed(List.of(), GO);
        assertThat(failed(List.of(), List.of("src/a.ts(3,5): error TS2322: Type 'string' is not assignable to type 'number'.")).errorLines())
                .containsExactly("src/a.ts(3,5): error TS2322: Type 'string' is not assignable to type 'number'.");
        int before = recorder.timeline().size();
        recorder.line("VERITAS", "$ npm test", false);
        recorder.line("VERITAS", "0 errors, 1 failed attempt was tried again", false);
        recorder.line("VERITAS", "[exit 0]", false);
        assertThat(recorder.timeline()).as("the start and the end").hasSize(before + 2);
    }

    @Test
    @DisplayName("no secret goes with them, in the lines or in the command, and a line is never a whole bundle")
    void whatIsNotTold() {
        String key = "sk-ant-api03-" + "a1B2".repeat(12);
        FailureContext told = failed(List.of(), List.of("Error: 401 for Authorization: Bearer " + key, "Error: " + "x".repeat(5_000)));
        assertThat(String.join("\n", told.errorLines())).contains("Error: 401").doesNotContain(key.substring(13));
        assertThat(told.errorLines()).allSatisfy(l -> assertThat(l.length()).isLessThanOrEqualTo(ErrorLines.LONGEST + 1));
        assertThat(new FailureContext("SOLDER", "curl -H 'Authorization: Bearer " + key + "' https://example.com", 1, List.of(), "shop", 1).command())
                .as("a header goes with all that follows it").isEqualTo("curl -H '[redacted]");
    }

    @Test
    @DisplayName("a secret is taken out before a long line is cut, wherever in the line it stands")
    void neverHalfASecret() {
        String key = "ghp_" + "a1B2".repeat(9);
        for (int before = 0; before < 2_200; before += 7) {
            String line = "Error: " + "word ".repeat(before / 5) + "x".repeat(before % 5) + " " + key + " and more " + "z".repeat(900);
            assertThat(ErrorLines.told(line)).as("%d before it", before).doesNotContain("ghp_");
            assertThat(failed(List.of(), List.of("\u001b[31m".repeat(before / 20) + line)).errorLines())
                    .as("%d before it, read from a run", before).noneMatch(l -> l.contains("ghp_"));
        }
        // colours are taken out too, so what stood where the reading stopped may be near the front
        for (int colours = 300; colours <= 320; colours++) {
            String line = "\u001b[31m".repeat(colours) + "Error: " + key + " and more " + "z".repeat(900);
            assertThat(failed(List.of(), List.of(line)).errorLines()).as("%d colours", colours).noneMatch(l -> l.contains("ghp_"));
        }
        // many of them make the text shorter, and what was far behind comes into view
        String many = "Error: " + ("Bearer " + "q9".repeat(40) + " ").repeat(30);
        for (int more = 0; more < 90; more++) {
            assertThat(ErrorLines.told("Error: " + "y".repeat(more) + many)).as("%d more", more).doesNotContain("q9");
        }
    }

    @Test
    @DisplayName("a test that passed is no reason, whatever its name says")
    void passedIsNoReason() {
        List<String> out = new java.util.ArrayList<>();
        for (int i = 0; i < 60; i++) {
            out.add("  \u2713 throws a TypeError when value " + i + " is undefined (1 ms)");
            out.add("ok " + i + " - expected and actual are equal");
            out.add("test rejects::an_error: " + i + " ... ok");
            out.add("--- PASS: TestNotFound" + i + " (0.00s)");
            out.add("tests/test_cart.py::test_error_" + i + " PASSED                [ 5%]");
        }
        out.addAll(GO);
        assertThat(failed(List.of(), out).errorLines())
                .containsExactly("--- FAIL: TestTenPercent (0.00s)", "    cart_test.go:9: total(40) = 30, want 36", "FAIL\tcart\t0.114s");
    }

    @Test
    @DisplayName("a run of an earlier session is still explained, from the tape")
    void ofYesterday(@org.junit.jupiter.api.io.TempDir java.nio.file.Path dir) {
        java.io.File journal = dir.resolve("tape.jsonl").toFile();
        recorder.attachJournal(journal);
        List<String> today = failed(List.of(), NODE).errorLines();
        FlightRecorder.awaitJournalIdle();
        FlightRecorder tomorrow = new FlightRecorder(clock::getAndIncrement);
        tomorrow.attachJournal(journal);
        assertThat(FailureContext.fromRecorder(tomorrow, "shop").orElseThrow().errorLines()).isEqualTo(today);
    }

    @Test
    @DisplayName("a long and hostile log is read in time")
    void inTime() {
        String hostile = "a".repeat(200_000) + ":";
        long began = System.nanoTime();
        failed(List.of(), java.util.Collections.nCopies(2_000, hostile));
        assertThat(java.time.Duration.ofNanos(System.nanoTime() - began)).isLessThan(java.time.Duration.ofSeconds(10));
    }
}
