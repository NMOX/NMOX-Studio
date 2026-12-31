package org.nmox.studio.ui.report;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.nmox.studio.rack.engine.FlightRecorder;

import static org.assertj.core.api.Assertions.assertThat;

/** What the report gathers by itself: the end of the log, and the last run that failed. Both go to a public page. */
class ReportProblemActionTest {

    @TempDir
    Path userdir;
    private String userdirBefore;

    @BeforeEach
    void ownUserdir() {
        userdirBefore = System.getProperty("netbeans.user");
        System.setProperty("netbeans.user", userdir.toString());
    }

    @AfterEach
    void restore() {
        if (userdirBefore == null) {
            System.clearProperty("netbeans.user");
        } else {
            System.setProperty("netbeans.user", userdirBefore);
        }
        // the recorder is the whole JVM's: its last run is a good one again
        FlightRecorder.getDefault().line("REPORT-TEST", "[exit 0]", false);
    }

    private void log(String text) throws Exception {
        Path log = userdir.resolve("var").resolve("log").resolve("messages.log");
        Files.createDirectories(log.getParent());
        Files.writeString(log, text, StandardCharsets.UTF_8);
    }

    @Test
    @DisplayName("no log is no part of the report; a short one is there from its first line")
    void shortLogs() throws Exception {
        assertThat(ReportProblemAction.readLogTail()).isEmpty();
        log("first\nsecond\n");
        assertThat(ReportProblemAction.readLogTail()).isEqualTo("first\nsecond\n");
    }

    @Test
    @DisplayName("of a long log the end is read, beginning with a whole line: the half of one could hide a key's first letters")
    void aLongLog() throws Exception {
        String lines = IntStream.range(0, 9000).mapToObj(i -> "line " + i + " of the log").collect(Collectors.joining("\n"));
        log(lines);
        String tail = ReportProblemAction.readLogTail();
        assertThat(tail).hasSizeLessThanOrEqualTo(64 * 1024).hasSizeGreaterThan(64 * 1024 - 100)
                .endsWith("\nline 8999 of the log");
        assertThat(lines).contains("\n" + tail);
    }

    @Test
    @DisplayName("the last failed run is told without the key and the home folder its words carried; after a good run there is none")
    void theLastFailure() {
        FlightRecorder recorder = FlightRecorder.getDefault();
        String home = System.getProperty("user.home");
        recorder.line("REPORT-TEST", "$ deploy --token=ghp_0123456789abcdefghij0123456789abcdef " + home + "/app", false);
        recorder.line("REPORT-TEST", "refused: password=hunter2xyz in " + home + "/app/config", true);
        recorder.line("REPORT-TEST", "[exit 3]", false);

        ProblemReport.LastFailure told = ReportProblemAction.lastFailure();
        assertThat(told.device()).isEqualTo("REPORT-TEST");
        assertThat(told.exitCode()).isEqualTo(3);
        assertThat(told.command()).startsWith("deploy").doesNotContain("ghp_0123").doesNotContain(home);
        assertThat(told.errorLines()).hasSize(1);
        assertThat(told.errorLines().get(0)).startsWith("refused").doesNotContain("hunter2").doesNotContain(home);

        recorder.line("REPORT-TEST", "$ deploy", false);
        recorder.line("REPORT-TEST", "[exit 0]", false);
        assertThat(ReportProblemAction.lastFailure()).isNull();
    }
}
