package org.nmox.studio.web3.ui;

import java.io.File;
import java.lang.reflect.Field;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import javax.swing.JButton;
import javax.tools.ToolProvider;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.nmox.studio.core.process.StartedIn;
import org.nmox.studio.core.process.ToolLocator;
import org.nmox.studio.core.spi.TrustQuestion;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Compile and Run gas report start a program that runs the project's own
 * code. Here they start a stand-in: the JDK's {@code java}, which runs the
 * class {@code build} or {@code test} of the folder it is started in, as
 * {@code forge build} and {@code forge test} would be. It leaves a file
 * behind, so "nothing was started" is read from the disk.
 */
class ForgeWindowTest {

    /** The home folder of the test; the project is a folder in it, so that a start in the home folder is seen. */
    @TempDir
    File home;
    private File dir;
    private StudioFixture studio;
    private final Trust trust = new Trust();
    private String before;

    /** Workspace Trust's answer, and what it was asked. */
    private static final class Trust implements TrustQuestion {
        final List<File> asked = new ArrayList<>();
        boolean yes;

        @Override
        public boolean requestTrust(File projectDir) {
            asked.add(projectDir);
            return yes;
        }
    }

    @BeforeEach
    void open() throws Exception {
        dir = new File(home, "project");
        assertThat(dir.mkdir()).isTrue();
        Files.writeString(dir.toPath().resolve("foundry.toml"), "[profile.default]\n");
        standIn("build", "System.out.println(\"Compiling 1 files\"); System.err.println(\"a warning\");");
        standIn("test", "System.out.println(\"| src/Vault.sol:Vault contract | | | | | |\\n"
                + "| Function Name | min | avg | median | max | # calls |\\n"
                + "| close | 100 | 2000 | 2000 | 3000 | 4 |\");");
        before = tools().put("forge", new File(System.getProperty("java.home"),
                File.separatorChar == '\\' ? "bin\\java.exe" : "bin/java").getPath());
        studio = new StudioFixture(home);
        studio.aim.at = dir;
        studio.bind(dir);
        studio.provide(trust);
    }

    @AfterEach
    void close() throws Exception {
        StartedIn.fence(folder -> null);
        if (before == null) {
            tools().remove("forge");
        } else {
            tools().put("forge", before);
        }
        studio.close();
    }

    @SuppressWarnings("unchecked")
    private static Map<String, String> tools() throws ReflectiveOperationException {
        Field cache = ToolLocator.class.getDeclaredField("FOUND");
        cache.setAccessible(true);
        return (Map<String, String>) cache.get(null);
    }

    /** A program of the project's: it writes its arguments to {@code <name>.ran} and ends with what {@code exit} says. */
    private void standIn(String name, String body) throws Exception {
        Path source = dir.toPath().resolve("src-" + name).resolve(name + ".java");
        Files.createDirectories(source.getParent());
        Files.writeString(source, "import java.nio.file.*; public class " + name
                + " { public static void main(String[] a) throws Exception { " + body
                + " Files.writeString(Path.of(\"" + name + ".ran\"), String.join(\" \", a));"
                + " Path e = Path.of(\"exit\"); System.exit(Files.exists(e) ? Integer.parseInt(Files.readString(e)) : 0); } }");
        assertThat(ToolProvider.getSystemJavaCompiler().run(null, null, null, "-d", dir.getPath(), source.toString())).isZero();
    }

    private boolean ran(String name) {
        return new File(dir, name + ".ran").exists();
    }

    private String log() throws Exception {
        StudioFixture.flushSaves();
        return ((javax.swing.text.JTextComponent) studio.field("logArea")).getText();
    }

    private void compile() throws Exception {
        studio.edt(() -> studio.window.compileButton.doClick());
        studio.settle();
    }

    private void gasReport() throws Exception {
        studio.edt(() -> studio.window.oversight.gasButton.doClick());
        studio.settle();
    }

    @Test
    @DisplayName("neither button starts anything in a folder that is not trusted; each says so, and asks about that folder")
    void untrustedStartsNothing() throws Exception {
        compile();
        assertThat(studio.status()).isEqualTo("Not run \u2014 workspace not trusted");
        gasReport();
        assertThat(studio.status()).isEqualTo("Not run \u2014 workspace not trusted");

        assertThat(trust.asked).containsExactly(dir, dir);
        assertThat(ran("build")).isFalse();
        assertThat(ran("test")).isFalse();
        assertThat(log()).doesNotContain("$ forge");

        trust.yes = true;
        compile();
        gasReport();
        assertThat(ran("build")).as("a yes starts it, so the no above was what stopped it").isTrue();
        assertThat(ran("test")).isTrue();
    }

    @Test
    @DisplayName("with no project aimed nobody is asked and nothing starts: the folder the window falls back to is no project")
    void noProject() throws Exception {
        trust.yes = true;
        studio.aim.at = null;
        compile();
        gasReport();
        assertThat(studio.status()).isEqualTo(Web3StudioTopComponent.NO_PROJECT_HINT);
        assertThat(trust.asked).isEmpty();
        assertThat(ran("build")).isFalse();
        assertThat(ran("test")).isFalse();
    }

    @Test
    @DisplayName("trust taken back between the answer and the start stops the start")
    void trustTakenBack() throws Exception {
        trust.yes = true;
        List<File> fenced = new ArrayList<>();
        StartedIn.fence(folder -> {
            fenced.add(folder);
            return "Trust in this folder was taken back.";
        });
        compile();
        assertThat(studio.status()).as("not that forge is missing").isEqualTo("Trust in this folder was taken back.");
        studio.edt(() -> studio.window.status("", java.awt.Color.GRAY));
        gasReport();
        assertThat(studio.status()).isEqualTo("Trust in this folder was taken back.");
        assertThat(log()).doesNotContain(Web3StudioTopComponent.FORGE_HINT);
        assertThat(fenced).containsOnly(dir).hasSize(2);
        assertThat(ran("build")).isFalse();
        assertThat(ran("test")).isFalse();
        assertThat(studio.window.compileButton.isEnabled()).isTrue();
        assertThat(studio.window.oversight.gasButton.isEnabled()).isTrue();
    }

    @Test
    @DisplayName("Compile runs in the project, writes both streams to the log, says how it ended, and can be pressed again")
    void compileSpeaks() throws Exception {
        trust.yes = true;
        compile();
        assertThat(log()).contains("$ forge build").contains("Compiling 1 files").contains("a warning");

        Files.writeString(dir.toPath().resolve("exit"), "3");
        compile();
        assertThat(studio.status()).contains("forge build failed (exit 3)");
        assertThat(studio.window.compileButton.isEnabled()).isTrue();
    }

    @Test
    @DisplayName("the gas report's rows are in its table, and a run whose tests failed is said to have failed")
    void gasReportSpeaks() throws Exception {
        trust.yes = true;
        gasReport();
        assertThat(Files.readString(dir.toPath().resolve("test.ran"))).isEqualTo("--gas-report");
        var table = studio.table("Gas report");
        assertThat(table.getRowCount()).isEqualTo(1);
        assertThat(List.of(table.getValueAt(0, 0), table.getValueAt(0, 1), table.getValueAt(0, 2),
                table.getValueAt(0, 3), table.getValueAt(0, 4), table.getValueAt(0, 5), table.getValueAt(0, 6)))
                .containsExactly("Vault", "close", "100", "2,000", "2,000", "3,000", "4");

        Files.writeString(dir.toPath().resolve("exit"), "1");
        gasReport();
        assertThat(studio.status()).contains("exit 1");

        standIn("test", "System.out.println(\"no table\");");
        gasReport();
        assertThat(studio.status()).contains("forge test failed").contains("1");
        assertThat(table.getRowCount()).as("the last run's rows, which are none").isZero();
        Files.delete(dir.toPath().resolve("exit"));
        gasReport();
        assertThat(studio.status()).containsIgnoringCase("gas");
    }

    @Test
    @DisplayName("a gas report is the project's that was asked for: aimed elsewhere, the table is empty, whether the report was there or still to come")
    void gasReportOfTheProjectThatWasLeft() throws Exception {
        trust.yes = true;
        File other = new File(dir, "other");
        assertThat(other.mkdir()).isTrue();
        var table = studio.table("Gas report");
        gasReport();
        studio.bind(dir);
        assertThat(table.getRowCount()).as("the same project read again keeps it").isEqualTo(1);
        studio.bind(other);
        assertThat(table.getRowCount()).isZero();

        studio.bind(dir);
        Runnable go = studio.holdLane();
        studio.edt(() -> studio.window.oversight.gasButton.doClick());
        studio.bindNow(other);
        go.run();
        studio.settle();
        assertThat(ran("test")).isTrue();
        assertThat(table.getRowCount()).isZero();
        assertThat(studio.window.oversight.gasButton.isEnabled()).isTrue();
    }

    @Test
    @DisplayName("a forge that is not there is named, with how to get it, and the buttons come back")
    void noForge() throws Exception {
        trust.yes = true;
        // a file that no system starts. A name that is not found is left to the system's own PATH, and there the
        // forge of whoever runs the tests was started (2027-01-01)
        tools().put("forge", Files.createFile(dir.toPath().resolve("no-program")).toString());
        for (JButton button : List.of(studio.window.compileButton, studio.window.oversight.gasButton)) {
            studio.edt(() -> studio.window.status("", java.awt.Color.GRAY));
            studio.edt(button::doClick);
            studio.settle();
            assertThat(studio.status()).isEqualTo(Web3StudioTopComponent.FORGE_HINT);
            assertThat(button.isEnabled()).isTrue();
        }
        assertThat(log()).contains(Web3StudioTopComponent.FORGE_HINT);
        assertThat(Web3StudioTopComponent.FORGE_HINT).as("the one table's answer for this system")
                .contains(org.nmox.studio.core.process.InstallHints.of("forge"));
    }
}
