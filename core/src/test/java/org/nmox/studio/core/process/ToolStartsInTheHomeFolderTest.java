package org.nmox.studio.core.process;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * A tool whose caller names no folder starts in the person's home, never
 * in the folder the IDE was started from (3.14.0).
 *
 * <p>The IDE's own folder is the terminal's when it is started with the
 * {@code nmox} command, and a tool reads the folder it is started in
 * before it answers even a version question. Measured at the tools
 * themselves: {@code yarn --version} ran the program a folder's
 * {@code .yarnrc.yml} named as {@code yarnPath}; {@code python3 -c
 * "import pylsp"} imported the folder's own {@code pylsp.py}. The
 * Environment Doctor and the language-server probes ask exactly those
 * questions with no folder.
 *
 * <p>This JVM's own folder is the module's, which is never the home
 * folder, so "inherited" and "home" are told apart by where a program
 * started here says it is.
 */
class ToolStartsInTheHomeFolderTest {

    /** What is started: it says which folder it is in. Java's own, because Windows has no {@code pwd}. */
    public static final class WhereAmI {

        public static void main(String[] args) {
            System.out.println(System.getProperty("user.dir"));
        }
    }

    private static List<String> whereAmI() {
        return List.of(new File(System.getProperty("java.home"), "bin/java").getPath(), "-cp",
                new File(java.net.URI.create(WhereAmI.class.getProtectionDomain().getCodeSource().getLocation().toString())).getPath(),
                WhereAmI.class.getName());
    }

    private static String real(File dir) throws Exception {
        return dir.toPath().toRealPath().toString();
    }

    @Test
    @DisplayName("the fixture: this JVM was not started in the home folder")
    void theFixtureToldThemApart() throws Exception {
        assertThat(real(new File(System.getProperty("user.dir"))))
                .isNotEqualTo(real(new File(System.getProperty("user.home"))));
    }

    @Test
    @DisplayName("the neutral folder is the home folder")
    void neutralIsHome() throws Exception {
        assertThat(real(ProcessSupport.neutralDir())).isEqualTo(real(new File(System.getProperty("user.home"))));
    }

    @Test
    @DisplayName("a home that is no absolute path is no home: ? resolved against the launch folder is the folder this exists to avoid")
    void anUnusableHomeIsNotNeutral(@org.junit.jupiter.api.io.TempDir java.nio.file.Path tmp) throws Exception {
        String fallback = tmp.toString();
        // a folder really named ? or home in the launch folder must not be taken for the home folder
        java.io.File here = new java.io.File("").getAbsoluteFile();
        java.io.File relative = new java.io.File(here, "target");
        org.junit.jupiter.api.Assumptions.assumeTrue(relative.isDirectory(), "the module's own target folder exists");

        assertThat(ProcessSupport.neutralDir("target", fallback)).as("a relative home that exists here")
                .isEqualTo(new java.io.File(fallback));
        assertThat(ProcessSupport.neutralDir("?", fallback)).isEqualTo(new java.io.File(fallback));
        assertThat(ProcessSupport.neutralDir(" ", fallback)).isEqualTo(new java.io.File(fallback));
        assertThat(ProcessSupport.neutralDir(null, fallback)).isEqualTo(new java.io.File(fallback));
        assertThat(ProcessSupport.neutralDir(tmp.toString(), "elsewhere")).as("a real absolute home").isEqualTo(tmp.toFile());
    }

    @Test
    @DisplayName("a bounded run with no folder answers from the home folder, not from where the IDE was started")
    void aBoundedRunWithNoFolder() throws Exception {
        ProcessSupport.BoundedResult r = ProcessSupport.runBounded(whereAmI(), null, Duration.ofSeconds(60));

        assertThat(r.ok()).isTrue();
        assertThat(real(new File(r.stdout().trim())))
                .as("a version probe must not read the folder the IDE was launched from")
                .isEqualTo(real(new File(System.getProperty("user.home"))))
                .isNotEqualTo(real(new File(System.getProperty("user.dir"))));
    }

    @Test
    @DisplayName("a bounded run with a folder runs there")
    void aBoundedRunWithAFolder(@TempDir Path tmp) throws Exception {
        ProcessSupport.BoundedResult r = ProcessSupport.runBounded(whereAmI(), tmp.toFile(), Duration.ofSeconds(60));

        assertThat(r.ok()).isTrue();
        assertThat(real(new File(r.stdout().trim()))).isEqualTo(real(tmp.toFile()));
    }

    @Test
    @DisplayName("every builder starts in the home folder until its caller names another")
    void theBuilderStartsAtHome(@TempDir Path tmp) throws Exception {
        ProcessBuilder pb = ProcessSupport.builder(whereAmI());
        assertThat(pb.directory()).as("never null: null is the launch folder").isNotNull();
        assertThat(real(pb.directory())).isEqualTo(real(new File(System.getProperty("user.home"))));

        pb.directory(tmp.toFile());
        assertThat(real(pb.directory())).as("the caller's folder wins").isEqualTo(real(tmp.toFile()));
    }

    @Test
    @DisplayName("a home that is not a folder falls back to the temporary folder, never to the launch folder")
    void aHomeThatIsNoFolder(@TempDir Path tmp) throws Exception {
        String home = System.getProperty("user.home");
        Path notAFolder = Files.writeString(tmp.resolve("home-is-a-file"), "");
        try {
            System.setProperty("user.home", notAFolder.toString());
            assertThat(real(ProcessSupport.neutralDir()))
                    .isEqualTo(real(new File(System.getProperty("java.io.tmpdir"))));
            System.setProperty("user.home", " ");
            assertThat(real(ProcessSupport.neutralDir()))
                    .isEqualTo(real(new File(System.getProperty("java.io.tmpdir"))));
        } finally {
            System.setProperty("user.home", home);
        }
    }
}
