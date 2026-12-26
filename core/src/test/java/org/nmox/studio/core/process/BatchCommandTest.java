package org.nmox.studio.core.process;

import java.io.File;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.nmox.studio.core.spi.TrustGate;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The words handed to cmd.exe, on any system. That they arrive as they were
 * given is measured by real starts on Windows, in {@link WindowsProgramTest}.
 */
class BatchCommandTest {

    private static final String NPX = "C:\\node\\npx.cmd";

    private static String arg(String given) {
        List<String> out = BatchCommand.toStart(List.of(NPX, given), true);
        assertThat(out).hasSize(2).first().isEqualTo(NPX);
        return out.get(1);
    }

    @Test
    @DisplayName("each character cmd.exe reads puts its argument in quotes")
    void syntaxIsQuoted() {
        for (String c : List.of("&", "|", "<", ">", "(", ")", "^")) {
            assertThat(arg("a" + c + "b")).as(c).isEqualTo("\"a" + c + "b\"");
        }
        assertThat(arg("%OS%")).as("a percent sign would name a variable even in quotes")
                .isEqualTo("\"%%cd:~,%OS%%cd:~,%\"");
    }

    @Test
    @DisplayName("a quote is doubled, and the backslashes before it and at the end are doubled")
    void quotesAndBackslashes() {
        assertThat(arg("a\"b")).isEqualTo("\"a\"\"b\"");
        assertThat(arg("a\\\"b")).isEqualTo("\"a\\\\\"\"b\"");
        assertThat(arg("R&D\\")).as("never ending in \\\", which the JDK takes as not quoted").isEqualTo("\"R&D\"\\\\\"\"");
        assertThat(arg("a & b\\\\")).isEqualTo("\"a & b\"\\\\\\\\\"\"");
        assertThat(arg("C:\\R&D\\x")).as("a backslash before anything else is itself").isEqualTo("\"C:\\R&D\\x\"");
    }

    @Test
    @DisplayName("an argument with nothing for cmd.exe is left to the JDK, a space included")
    void plainIsLeftAlone() {
        for (String plain : List.of("--version", "a b", "", "C:\\dir\\", "--port=3000", "a,b;c", "!x!")) {
            assertThat(arg(plain)).isEqualTo(plain);
        }
    }

    @Test
    @DisplayName("a program whose folder cmd.exe would read is quoted too")
    void theProgramIsQuoted() {
        assertThat(BatchCommand.toStart(List.of("C:\\R&D\\npm.CMD", "x"), true))
                .containsExactly("\"C:\\R&D\\npm.CMD\"", "x");
        for (String c : List.of(",", ";", "=")) {
            assertThat(BatchCommand.toStart(List.of("C:\\a" + c + "b\\npm.cmd"), true)).as(c)
                    .containsExactly("\"C:\\a" + c + "b\\npm.cmd\"");
        }
        assertThat(BatchCommand.toStart(List.of("C:\\R&D\\gradle.bat"), true)).containsExactly("\"C:\\R&D\\gradle.bat\"");
    }

    @Test
    @DisplayName("the dots and spaces Windows drops from the end of a name hide no batch file")
    void aNameWindowsShortens() {
        for (String npm : List.of("C:\\n\\npm.cmd.", "C:\\n\\npm.cmd ", "C:\\n\\npm.BAT. .")) {
            assertThat(BatchCommand.toStart(List.of(npm, "a&b"), true)).as(npm).containsExactly(npm, "\"a&b\"");
        }
    }

    /** The person's answers: yes for one folder, and what was asked. */
    private static final class Answers implements TrustGate {
        final File yes;
        final List<File> asked = new ArrayList<>();

        Answers(String yes) {
            this.yes = new File(yes);
        }

        @Override
        public boolean requestTrust(File dir) {
            throw new AssertionError("a start asks nobody");
        }

        @Override
        public boolean mayStart(File folder) {
            asked.add(folder);
            return yes.equals(folder);
        }
    }

    @Test
    @DisplayName("a batch file takes programs from its folder only where the person said yes to it")
    void whereABatchFileLooks() {
        Answers gate = new Answers("trusted");
        File trusted = new File("trusted");
        File clone = new File("clone");
        assertThat(BatchCommand.looksInFolder(NPX, trusted, true, gate)).isTrue();
        assertThat(BatchCommand.looksInFolder(NPX, clone, true, gate)).isFalse();
        assertThat(BatchCommand.looksInFolder("\"C:\\R&D\\npx.cmd\"", clone, true, gate)).as("in quotes").isFalse();
        assertThat(BatchCommand.looksInFolder(NPX, trusted, true, null)).as("nobody to ask").isFalse();
        assertThat(BatchCommand.looksInFolder("C:\\node\\node.exe", clone, true, gate)).as("no batch file").isTrue();
        assertThat(BatchCommand.looksInFolder(NPX, clone, false, gate)).as("not on Windows").isTrue();
    }

    @Test
    @DisplayName("a git that is a batch file does not wait for an answer git gives")
    void gitIsNotAskedAbout() {
        Answers gate = new Answers("trusted");
        assertThat(BatchCommand.looksInFolder("C:\\Git\\cmd\\git.cmd", new File("trusted"), true, gate)).isFalse();
        assertThat(gate.asked).isEmpty();
    }

    @Test
    @DisplayName("nothing changes for a program that is no batch file, off Windows, or for no command at all")
    void onlyForBatchFiles() {
        List<String> exe = List.of("C:\\R&D\\node.exe", "a|b");
        assertThat(BatchCommand.toStart(exe, true)).isEqualTo(exe);
        List<String> named = List.of("/x/tool.cmd", "a|b");
        assertThat(BatchCommand.toStart(named, false)).isEqualTo(named);
        assertThat(BatchCommand.toStart(List.of(), true)).isEmpty();
    }
}
