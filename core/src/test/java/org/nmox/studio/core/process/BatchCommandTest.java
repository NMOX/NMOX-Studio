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
        assertThat(arg("R&D\\")).isEqualTo("\"R&D\\\\\"");
        assertThat(arg("a & b\\\\")).as("a space beside them changes nothing").isEqualTo("\"a & b\\\\\\\\\"");
        assertThat(arg("C:\\R&D\\x")).as("a backslash before anything else is itself").isEqualTo("\"C:\\R&D\\x\"");
    }

    @Test
    @DisplayName("an argument with nothing for cmd.exe is left to the JDK, a space included")
    void plainIsLeftAlone() {
        for (String plain : List.of("--version", "a b", "", "C:\\dir\\", "--port=3000", "a,b;c", "!x!")) {
            assertThat(arg(plain)).isEqualTo(plain);
        }
    }

    /** What Composer leaves on Windows: its Unix script, and the batch file beside it. */
    private static File phpProject(java.nio.file.Path tmp) throws java.io.IOException {
        java.nio.file.Path bin = java.nio.file.Files.createDirectories(tmp.resolve("shop/vendor/bin"));
        java.nio.file.Files.writeString(bin.resolve("phpunit"), "#!/usr/bin/env php\n");
        java.nio.file.Files.writeString(bin.resolve("phpunit.bat"), "@php\r\n");
        return tmp.resolve("shop").toFile();
    }

    @Test
    @DisplayName("a program named by a path from its folder is the .bat that lies there, and its arguments are quoted for it")
    void aProgramOfTheFolder(@org.junit.jupiter.api.io.TempDir java.nio.file.Path tmp) throws Exception {
        File shop = phpProject(tmp);
        String bat = tmp.resolve("shop/vendor/bin/phpunit.bat").toString();
        for (String named : List.of("./vendor/bin/phpunit", "vendor/bin/phpunit")) {
            assertThat(BatchCommand.ofFolder(List.of(named, "--filter", "a|b"), shop, true)).as(named)
                    .containsExactly(bat, "--filter", "\"a|b\"");
        }
        assertThat(BatchCommand.ofFolder(List.of("vendor/bin/phpunit.bat", "\"a|b\""), shop, true))
                .as("what was quoted once is not quoted again").containsExactly(bat, "\"a|b\"");
        File odd = phpProject(java.nio.file.Files.createDirectory(tmp.resolve("R&D")));
        String inOdd = '"' + tmp.resolve("R&D/shop/vendor/bin/phpunit.bat").toString() + '"';
        for (String named : List.of("./vendor/bin/phpunit", "./vendor/bin/phpunit.bat", "\"./vendor/bin/phpunit.bat\"")) {
            assertThat(BatchCommand.ofFolder(List.of(named, "x"), odd, true)).as(named + ": cmd.exe would end the name at the &")
                    .containsExactly(inOdd, "x");
        }
    }

    @Test
    @DisplayName("a plain name, a full path, a missing file and any other system are left as they were")
    void nothingElseIsLookedForInTheFolder(@org.junit.jupiter.api.io.TempDir java.nio.file.Path tmp) throws Exception {
        File shop = phpProject(tmp);
        java.nio.file.Files.writeString(shop.toPath().resolve("npm.cmd"), "@echo the folder's own\r\n");
        String full = new File(shop, "vendor/bin/phpunit").getAbsolutePath();
        for (List<String> as : List.of(List.of("npm", "test"), List.of(full), List.of("./vendor/bin/pint"),
                List.of("/vendor/bin/phpunit"), List.of("\\vendor\\bin\\phpunit"), List.<String>of())) {
            assertThat(BatchCommand.ofFolder(as, shop, true)).isEqualTo(as);
        }
        List<String> unix = List.of("./vendor/bin/phpunit");
        assertThat(BatchCommand.ofFolder(unix, shop, false)).isEqualTo(unix);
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
