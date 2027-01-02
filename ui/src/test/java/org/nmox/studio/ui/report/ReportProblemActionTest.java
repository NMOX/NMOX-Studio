package org.nmox.studio.ui.report;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.nmox.studio.rack.engine.FlightRecorder;

import static org.assertj.core.api.Assertions.assertThat;

/** What the report gathers by itself: the end of the log, and the last run that failed. Both go to a public page. */
class ReportProblemActionTest {

    /** As long as the JVM lives: something of the platform's may look there when the test is over, and ends the JVM where it finds nothing. */
    private static Path userdir;
    private String userdirBefore;

    @BeforeAll
    static void oneFolder() throws Exception {
        userdir = Files.createTempDirectory(Files.createDirectories(Path.of("target")).toAbsolutePath(), "report-userdir");
    }

    @BeforeEach
    void ownUserdir() throws Exception {
        for (String log : List.of("messages.log", "messages.log.1", "messages.log.2")) {
            Files.deleteIfExists(userdir.resolve("var").resolve("log").resolve(log));
        }
        Files.deleteIfExists(userdir.resolve("var").resolve("nmox-session"));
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
    @DisplayName("after a crash the end of the log before is in the report, after a good end only its last error, and neither with a key")
    void theSessionBefore() throws Exception {
        log("a new day\n");
        Path before = userdir.resolve("var").resolve("log").resolve("messages.log.1");
        Files.writeString(before, "INFO [x]: a good day\nSEVERE [x]: token=ghp_0123456789abcdefghij0123456789abcdef\njava.lang.Error: " + System.getProperty("user.home")
                + "\n\tat org.nmox.X.y(X.java:1)\nINFO [x]: and on\n");
        Files.writeString(userdir.resolve("var").resolve("nmox-session"), "4711\n12\n" + userdir + "\n");
        Files.writeString(userdir.resolve("hs_err_pid4711.log"), "# A fatal error\n# Core dump: " + System.getProperty("user.home") + "/core, token=ghp_0123456789abcdefghij0123456789abcdef\n\nHOME=x\n");
        LastSession.begin(userdir, Files::writeString, end -> { }, () -> { });
        Files.writeString(before, "what this session moved there since\n");

        ProblemReport.Before crashed = ReportProblemAction.before(true);
        assertThat(crashed.broken()).isTrue();
        assertThat(crashed.log()).startsWith("INFO [x]: a good day").endsWith("INFO [x]: and on").contains("java.lang.Error: ~").doesNotContain("ghp_0123");
        assertThat(crashed.crash()).startsWith("# A fatal error\n# Core dump: ~/core").doesNotContain("ghp_0123").doesNotContain("HOME");

        ProblemReport.Before ended = ReportProblemAction.before(false);
        assertThat(ended.log().lines()).hasSize(3);
        assertThat(ended.log()).startsWith("SEVERE [x]: ").contains("java.lang.Error: ~").doesNotContain("good day").doesNotContain("and on").doesNotContain("ghp_0123");
        assertThat(ended.crash()).isEmpty();
    }

    @Test
    @DisplayName("the error that was clicked on is told with its trace and without the key in its words")
    void theErrorClickedOn() {
        assertThat(ReportProblemAction.errorText(null)).isEmpty();
        assertThat(ReportProblemAction.errorText(new IllegalStateException("password=hunter2xyz")))
                .startsWith("java.lang.IllegalStateException").contains("theErrorClickedOn").doesNotContain("hunter2");
    }

    @Test
    @DisplayName("the title is the version and what the person wrote, and no longer than a title")
    void theTitle() {
        assertThat(ReportProblemAction.titled("NMOX Studio 1: ", "  the rack is empty ")).isEqualTo("NMOX Studio 1: the rack is empty");
        assertThat(ReportProblemAction.titled("N: ", "x".repeat(500))).hasSize(3 + 120 + 1);
        assertThat(ReportProblemAction.titled("N: ", "login with ghp_0123456789abcdefghij0123456789abcdef fails")).doesNotContain("ghp_");
    }

    @Test
    @DisplayName("Enter in the title is the field's own: the window's button for it is Cancel, and the report would be gone")
    void enterKeepsTheReport() {
        javax.swing.JTextField subject = ReportProblemAction.subjectField(new javax.swing.JTextArea());
        // a field that somebody listens to keeps the key; one that nobody does hands it to the window
        assertThat(subject.getActionListeners()).hasSize(1);
        subject.postActionEvent();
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
