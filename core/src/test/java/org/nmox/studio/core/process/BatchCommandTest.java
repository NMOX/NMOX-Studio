package org.nmox.studio.core.process;

import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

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
        assertThat(arg("R&D\\")).isEqualTo("\"R&D\\\\\"");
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
        assertThat(BatchCommand.toStart(List.of("C:\\R&D\\gradle.bat"), true)).containsExactly("\"C:\\R&D\\gradle.bat\"");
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
