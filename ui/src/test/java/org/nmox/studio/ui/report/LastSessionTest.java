package org.nmox.studio.ui.report;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.assertj.core.api.Assertions.assertThat;

/** What the session before left: its mark, its log, and the file a crashing JVM wrote. */
class LastSessionTest {

    private static final String SECRET = "AWS_SECRET_ACCESS_KEY=wJalrXUtnFEMIK7MDENGbPxRfiCYEXAMPLEKEY";

    @TempDir
    Path folder;

    private Path file(String name, String text, long modified) throws Exception {
        Path file = Files.writeString(folder.resolve(name), text);
        Files.setLastModifiedTime(file, FileTime.fromMillis(modified));
        return file;
    }

    @Test
    @DisplayName("a mark that is still there was left by a session that did not end in order, unless that one still runs")
    void marks() throws Exception {
        Path mark = folder.resolve("nmox-session");
        assertThat(LastSession.leftBy(mark)).isEmpty();

        LastSession.Mark here = LastSession.Mark.ofThisProcess();
        Files.writeString(mark, here.text());
        assertThat(LastSession.leftBy(mark)).as("this very process runs").isEmpty();

        LastSession.Mark before = new LastSession.Mark(here.pid(), here.began() - 60_000, "/home/someone");
        Files.writeString(mark, before.text());
        assertThat(LastSession.leftBy(mark)).as("the number was given out again").contains(before);

        Files.writeString(mark, "not a mark");
        assertThat(LastSession.leftBy(mark)).isEmpty();
    }

    private static final String HEAD = "-----\n>Log Session: Saturday\n";

    @Test
    @DisplayName("the log before is the one moved aside at the start, whatever a clock says; the rest of one that grew too long has its beginning in the one before")
    void logs() throws Exception {
        assertThat(LastSession.logBefore(folder)).isEmpty();
        long tomorrow = System.currentTimeMillis() + 86_400_000;
        file("messages.log.2", HEAD + "two sessions ago\n", 0);
        file("messages.log.1", HEAD + "the session before\n", tomorrow);
        assertThat(LastSession.logBefore(folder)).isEqualTo(HEAD + "the session before\n");

        file("messages.log.1", "the last line of a long day\n", tomorrow);
        file("messages.log.2", HEAD + "its error\n", 0);
        assertThat(LastSession.logBefore(folder)).isEqualTo(HEAD + "its error\nthe last line of a long day\n");
        file("messages.log.2", "x".repeat(99) + "\n" + (lines("early", 9_000)) + "\n", 0);
        assertThat(LastSession.logBefore(folder)).hasSizeLessThanOrEqualTo(LastSession.READ_BYTES).startsWith("INFO [x]: early ")
                .endsWith("early 8999\nthe last line of a long day\n");
    }

    @Test
    @DisplayName("a crash is told of once, a good end never, and what takes the mark away is there before the mark")
    void aCrashIsToldOfOnce() throws Exception {
        Path mark = folder.resolve("var").resolve("nmox-session");
        List<String> said = new ArrayList<>();
        List<Thread> ends = new ArrayList<>();
        Runnable start = () -> LastSession.begin(folder, Files::writeString, end -> {
            assertThat(mark).as("an app that is closed while it starts leaves no mark").satisfiesAnyOf(
                    m -> assertThat(m).doesNotExist(), m -> assertThat(m).content().startsWith("4711\n"));
            ends.add(end);
        }, () -> said.add("broken"));
        start.run();
        assertThat(said).isEmpty();
        assertThat(mark).content().isEqualTo(LastSession.Mark.ofThisProcess().text());
        ends.get(0).run();
        assertThat(mark).as("a good end").doesNotExist();

        Files.writeString(mark, "4711\n12\n/home/someone\n");
        start.run();
        assertThat(said).hasSize(1);
        assertThat(LastSession.broken()).isTrue();
        ends.get(1).run();
        start.run();
        assertThat(said).hasSize(1);
        assertThat(LastSession.broken()).isFalse();
    }

    @Test
    @DisplayName("a mark that cannot be replaced would be told of at every start, so it is not told of")
    void notAtEveryStart() throws Exception {
        Path mark = Files.createDirectories(folder.resolve("var")).resolve("nmox-session");
        Files.writeString(mark, "4711\n12\n/home/someone\n");
        List<String> said = new ArrayList<>();
        LastSession.begin(folder, (file, text) -> {
            throw new java.io.IOException("the disk is full");
        }, end -> { }, () -> said.add("broken"));
        LastSession.begin(folder, Files::writeString, end -> {
            throw new IllegalStateException("Shutdown in progress");
        }, () -> said.add("broken"));
        assertThat(said).isEmpty();
        assertThat(LastSession.broken()).isFalse();
        assertThat(mark).as("the next start that can write tells of it").content().startsWith("4711");
    }

    @Test
    @DisplayName("of the JVM's crash file only the head is told: the environment stands below it")
    void crashFile() throws Exception {
        long began = System.currentTimeMillis() - 1000;
        LastSession.Mark left = new LastSession.Mark(4711, began, folder.toString());
        List<String> places = List.of(folder.resolve("not-there").toString(), folder.toString());
        assertThat(LastSession.crash(left, places)).isEmpty();
        String head = "#\n# A fatal error has been detected by the Java Runtime Environment:\n#\n#  SIGSEGV (0xb) at pc=0x1, pid=4711, tid=259\n";
        file("hs_err_pid4711.log", head + "\n---------------  S U M M A R Y ------------\n\nEnvironment Variables:\n" + SECRET + "\n# not the head\n", began + 500);
        assertThat(LastSession.crash(left, places).lines()).containsExactly(
                "# A fatal error has been detected by the Java Runtime Environment:", "#  SIGSEGV (0xb) at pc=0x1, pid=4711, tid=259");
        file("hs_err_pid4711.log", head, began - 86_400_000);
        assertThat(LastSession.crash(left, places)).as("another process had the number before").isEmpty();
    }

    private static String lines(String what, int count) {
        return IntStream.range(0, count).mapToObj(i -> "INFO [x]: " + what + " " + i).collect(Collectors.joining("\n"));
    }

    private static final String TRACE = "SEVERE [org.openide.util.Exceptions]\njava.lang.IllegalStateException: the rack has no floor\n"
            + "\tat org.nmox.studio.rack.Floor.stand(Floor.java:7)\n\tat java.desktop/java.awt.EventQueue.dispatch(EventQueue.java:1)";

    @Test
    @DisplayName("an error that forty lines of chatter stand after is still in the report")
    void theErrorIsKept() {
        String tail = ProblemReport.tail(lines("before", 50) + "\n" + TRACE + "\n" + lines("after", 90), 40);
        assertThat(tail.lines()).hasSizeLessThanOrEqualTo(40).startsWith("SEVERE [org.openide.util.Exceptions]",
                "java.lang.IllegalStateException: the rack has no floor").contains("[55 lines left out]").endsWith("INFO [x]: after 89");
        assertThat(ProblemReport.tail(lines("before", 50) + "\n" + TRACE + "\n" + lines("after", 36), 40).lines())
                .as("one that only half fits is whole").hasSizeLessThanOrEqualTo(40).startsWith("SEVERE [org.openide.util.Exceptions]");
        assertThat(ProblemReport.lastError(lines("before", 5) + "\n" + TRACE + "\nINFO [x]: after").lines()).containsExactlyElementsOf(TRACE.lines().toList());
        assertThat(ProblemReport.lastError(lines("nothing wrong", 5))).isEmpty();
        String harmless = "INFO [org.nmox.studio.core.trust.TrustRule]: a listener failed\njava.lang.IllegalStateException: harmless\n\tat org.nmox.A.b(A.java:1)";
        assertThat(ProblemReport.lastError(TRACE + "\n" + harmless + "\n" + harmless).lines()).as("an error before what is less").containsExactlyElementsOf(TRACE.lines().toList());
        assertThat(ProblemReport.lastError(harmless)).as("which is better than nothing").isEqualTo(harmless);
    }

    @Test
    @DisplayName("the list of modules that each start writes takes three lines and their number")
    void theModuleList() {
        String list = IntStream.range(0, 309).mapToObj(i -> "\torg.module" + i + " [1.0 1.0]").collect(Collectors.joining("\n"));
        assertThat(ProblemReport.tail("INFO [x]: first\nINFO [x]: Turning on modules:\n" + list + "\nINFO [x]: last", 40).lines())
                .containsExactly("INFO [x]: first", "INFO [x]: Turning on modules:", "\torg.module0 [1.0 1.0]", "\torg.module1 [1.0 1.0]",
                        "\torg.module2 [1.0 1.0]", "\t[306 more lines]", "INFO [x]: last");
        String bundles = IntStream.range(0, 25).mapToObj(i -> "INFO [org.netbeans.core.netigso.Netigso]: bundle b" + i + "@1 resolved").collect(Collectors.joining("\n"));
        assertThat(ProblemReport.tail(bundles + "\nWARNING [x]: last", 40).lines()).hasSize(5).endsWith("\t[22 more lines]", "WARNING [x]: last");
    }

    @Test
    @DisplayName("what does not fit the address goes from the log that matters less")
    void whatIsCutFirst() {
        ProblemReport.Before crashed = new ProblemReport.Before(true, lines("yesterday", 40) + "\n" + TRACE, "# SIGSEGV");
        String body = ProblemReport.compose("v", "o", "j", List.of(), "", lines("today", 300), crashed, null);
        assertThat(body).contains("**The Java runtime crashed**", "**The session before, which did not close properly**");
        String url = decoded(ProblemReport.issueUrl("t", body));
        assertThat(url).contains("the rack has no floor", "yesterday 0\n").doesNotContain("today 0\n");

        ProblemReport.Before fine = new ProblemReport.Before(false, TRACE, "");
        url = decoded(ProblemReport.issueUrl("t", ProblemReport.compose("v", "o", "j", List.of(), "", lines("today", 300), fine, null)));
        assertThat(url).contains("today 299", "the rack has no floor").doesNotContain("today 0\n");

        String long_lines = lines("before " + "x".repeat(200), 3) + "\n" + TRACE + "\n" + lines("after " + "x".repeat(200), 34);
        url = decoded(ProblemReport.issueUrl("t", ProblemReport.compose("v", "o", "j", List.of(), "", long_lines, ProblemReport.Before.NOTHING, null)));
        assertThat(url).as("its last lines go before the error does").contains("the rack has no floor", "after " + "x".repeat(200) + " 33");
    }

    @Test
    @DisplayName("each part is there once, and a line of the log cannot end the block it stands in")
    void oneBlockEach() {
        for (boolean broken : new boolean[]{true, false}) {
            String body = ProblemReport.compose("v", "o", "j", List.of(), "```\n@somebody", "today", new ProblemReport.Before(broken, "yesterday", ""), null);
            assertThat(body.split("yesterday", -1)).as("told once").hasSize(2);
            assertThat(body.split("```", -1)).as("three blocks, each opened and closed").hasSize(7);
            body = ProblemReport.compose("v", "o", "j", List.of(), "", "", ProblemReport.Before.NOTHING,
                    new ProblemReport.LastFailure("VERITAS", "npm test", 1, List.of("```", "@somebody ![x](https://example.com/p.png)"), 5));
            assertThat(body.split("```", -1)).as("what a project's own run printed").hasSize(3);
        }
    }

    private static String decoded(String url) {
        assertThat(url.length()).isLessThanOrEqualTo(ProblemReport.MAX_URL_CHARS);
        assertThat(ProblemReport.clipped(url)).isTrue();
        return java.net.URLDecoder.decode(url, java.nio.charset.StandardCharsets.UTF_8);
    }
}
