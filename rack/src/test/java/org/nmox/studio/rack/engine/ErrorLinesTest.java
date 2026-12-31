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
            assertThat(ErrorLines.told(List.of(line))).as("%d before it", before).noneMatch(l -> l.contains("ghp_"));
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
            assertThat(ErrorLines.told(List.of("Error: " + "y".repeat(more) + many))).as("%d more", more).noneMatch(l -> l.contains("q9"));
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
    @DisplayName("a key over several lines goes whole, in the lines as they are chosen and in lines that somebody hands over")
    void aKeyOverSeveralLines() {
        List<String> key = List.of("-----BEGIN PRIVATE KEY-----", "MIIEvFAKEFAKE0123456789abcdefFAKE1", "Zm9vYmFyFAKEFAKE0123456789abcdefFAKE2", "Zm9v==",
                "-----END PRIVATE KEY-----");
        List<String> run = new java.util.ArrayList<>(List.of("Error: this key was refused:"));
        run.addAll(key);
        run.addAll(key);
        run.add("could not sign in, password:");
        run.add("  hunter2-FAKE");
        run.add("Error: and that was all");
        List<String> told = failed(run, List.of()).errorLines();
        assertThat(told).contains("Error: this key was refused:", "Error: and that was all")
                .noneMatch(l -> l.contains("FAKE") || l.contains("Zm9v") || l.contains("hunter2"));
        assertThat(new FailureContext("SOLDER", "x", 1, run, "shop", 1).errorLines())
                .contains("Error: and that was all").noneMatch(l -> l.contains("FAKE") || l.contains("Zm9v") || l.contains("hunter2"));

        // a line of the other stream in the middle of it
        recorder.line("VERITAS", "$ npm test", false);
        for (String line : key) {
            recorder.line("VERITAS", line, true);
            recorder.line("VERITAS", "Error: on the other stream, after " + line.length(), false);
        }
        recorder.line("VERITAS", "[exit 1]", false);
        assertThat(FailureContext.fromRecorder(recorder, "shop").orElseThrow().errorLines())
                .as("and the other stream is still told").hasSize(key.size())
                .noneMatch(l -> l.contains("FAKE") || l.contains("Zm9v"));
    }

    @Test
    @DisplayName("Deno, go test -v and Maven: what passed, what begins and what is a heading take no place")
    void headingsTakeNoPlace() {
        assertThat(failed(List.of(), """
                running 7 tests from ./cart_test.ts
                parse throws a TypeError on null ... ok (153µs)
                parse throws a TypeError on undefined ... ok (14µs)
                parse throws a TypeError on a string ... ok (26µs)
                parse throws a TypeError on a date ... ok (12µs)
                ten percent off forty ... FAILED (643µs)

                 ERRORS

                ten percent off forty => ./cart_test.ts:5:6
                error: Error: total(40) is 30, should be 36
                    at file:///shop/cart_test.ts:5:72

                 FAILURES

                FAILED | 6 passed | 1 failed (3ms)
                """.lines().toList()).errorLines())
                .contains("ten percent off forty ... FAILED (643µs)", "error: Error: total(40) is 30, should be 36").noneMatch(l -> l.contains("... ok"));
        assertThat(failed(List.of(), """
                === RUN   TestParseError
                --- PASS: TestParseError (0.00s)
                === RUN   TestReadError
                --- PASS: TestReadError (0.00s)
                === RUN   TestTen
                    cart_test.go:8: total(40) = 30; should be 36
                --- FAIL: TestTen (0.00s)
                FAIL
                FAIL	cart	0.114s
                """.lines().toList()).errorLines())
                .containsExactly("    cart_test.go:8: total(40) = 30; should be 36", "--- FAIL: TestTen (0.00s)", "FAIL	cart	0.114s");
        String reason = "[ERROR] /shop/src/main/java/Cart.java:[1,48] incompatible types: java.lang.String cannot be converted to int";
        assertThat(failed(List.of(), List.of("[INFO] Compiling 1 source file", "[ERROR] COMPILATION ERROR : ", reason, "[INFO] 1 error", "[ERROR] BUILD FAILURE",
                "[ERROR] Failed to execute goal org.apache.maven.plugins:maven-compiler-plugin:3.16.0:compile: Compilation failure", reason, "[ERROR] -> [Help 1]",
                "[ERROR] To see the full stack trace of the errors, re-run Maven with the -e switch.",
                "[ERROR] [Help 1] http://cwiki.apache.org/confluence/display/MAVEN/MojoFailureException")).errorLines())
                .containsExactly(reason,
                        "[ERROR] Failed to execute goal org.apache.maven.plugins:maven-compiler-plugin:3.16.0:compile: Compilation failure");
        assertThat(failed(List.of(), List.of("[ERROR] The goal you specified needs a project, and there is no POM in this directory")).errorLines()).hasSize(1);
        assertThat(failed(List.of(), List.of("(pass) throws an Error [0.12ms]", "  Passed Cart.ReadThrowsIOException [1 ms]", "Test Case 'CartTests.testError' passed (0.001 seconds)")).errorLines()).isEmpty();
    }

    @Test
    @DisplayName("why a program stopped is told, however much it had to say before; and so is a compiler's first error")
    void bothEnds() {
        List<String> log = new java.util.ArrayList<>();
        for (int i = 0; i < 20_000; i++) {
            log.add("GET /thing/" + i + " 404 not found");
        }
        List<String> crash = List.of("node:events:497", "      throw er; // Unhandled error event", "Error: listen EADDRINUSE: address already in use :::3001",
                "    at Server.setupListenHandle (node:net:1817:16)");
        assertThat(failed(crash, log).errorLines()).contains("Error: listen EADDRINUSE: address already in use :::3001");
        List<String> onOneStream = new java.util.ArrayList<>(log);
        onOneStream.addAll(crash);
        assertThat(failed(onOneStream, List.of()).errorLines()).contains("Error: listen EADDRINUSE: address already in use :::3001");
        // lines that are all different, so that only the place in the run can tell
        List<String> different = new java.util.ArrayList<>();
        for (int i = 0; i < 500; i++) {
            different.add("Error: " + Integer.toString(i, 26).chars().mapToObj(c -> String.valueOf((char) (c < 'a' ? c - '0' + 'q' : c)))
                    .collect(java.util.stream.Collectors.joining()) + " went wrong");
        }
        assertThat(failed(different, List.of()).errorLines()).contains(different.get(0), different.get(499));
        // and why it stopped may be followed by what still came in
        List<String> inTheMiddle = new java.util.ArrayList<>(log.subList(0, 30));
        inTheMiddle.add("Error: the database went away");
        inTheMiddle.addAll(log.subList(30, 60));
        assertThat(failed(inTheMiddle, List.of()).errorLines()).hasSize(ErrorLines.MOST).contains("Error: the database went away");
        List<String> compiler = new java.util.ArrayList<>(List.of("src/a.ts(3,5): error TS2322: the first of them"));
        for (int i = 0; i < 20_000; i++) {
            compiler.add("src/b" + i + ".ts(1,1): error TS2304: Cannot find name 'x" + i + "'.");
        }
        assertThat(failed(List.of(), compiler).errorLines()).hasSize(ErrorLines.MOST).contains("src/a.ts(3,5): error TS2322: the first of them");
    }

    @Test
    @DisplayName("npm's own words about a failed script leave the place to the script's")
    void npmsOwnWords() {
        List<String> npm = List.of("npm error Lifecycle script `test` failed with error:", "npm error code 1", "npm error path /shop", "npm error workspace shop@1.0.0",
                "npm error location /shop", "npm error command failed", "npm error command sh -c node --test");
        assertThat(failed(npm, NODE).errorLines()).contains("  30 !== 36");
        assertThat(failed(List.of("npm error code E404", "npm error 404 Not Found - GET https://registry.npmjs.org/nothing"), List.of()).errorLines())
                .contains("npm error 404 Not Found - GET https://registry.npmjs.org/nothing");
    }

    @Test
    @DisplayName("a reason after the first five lines of stderr is on the tape too")
    void lateOnStderr(@org.junit.jupiter.api.io.TempDir java.nio.file.Path dir) {
        java.io.File journal = dir.resolve("tape.jsonl").toFile();
        recorder.attachJournal(journal);
        List<String> err = new java.util.ArrayList<>();
        for (String crate : List.of("a", "b", "c", "d", "e", "cart")) {
            err.add("   Compiling " + crate + " v0.1.0");
        }
        err.addAll(List.of("error[E0308]: mismatched types", "  |     ^^^ expected `i32`, found `&str`"));
        assertThat(failed(err, List.of()).errorLines()).contains("error[E0308]: mismatched types");
        FlightRecorder.awaitJournalIdle();
        FlightRecorder tomorrow = new FlightRecorder(clock::getAndIncrement);
        tomorrow.attachJournal(journal);
        // the same device runs again and has not ended: its lines are not those of the failure
        tomorrow.line("VERITAS", "$ cargo build", false);
        tomorrow.line("VERITAS", "error: of today", true);
        FailureContext told = FailureContext.fromRecorder(tomorrow, "shop").orElseThrow();
        assertThat(told.command()).isEqualTo("npm test");
        assertThat(told.errorLines()).contains("error[E0308]: mismatched types", "  |     ^^^ expected `i32`, found `&str`").noneMatch(l -> l.contains("today"));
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
        failed(List.of("=".repeat(1_500) + "ab", " ".repeat(1_500) + "ab"), java.util.Collections.nCopies(20_000, "a line of a log like any other, with an error: 12"));
        assertThat(java.time.Duration.ofNanos(System.nanoTime() - began)).isLessThan(java.time.Duration.ofSeconds(10));
    }
}
