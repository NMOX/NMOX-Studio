package org.nmox.studio.application;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.DisabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.api.io.TempDir;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The Mac launcher on a Mac whose processor the bundled runtime was not
 * built for (3.14.0).
 *
 * <p>The released app carries one runtime, built for Apple silicon. On an
 * Intel Mac it cannot start, and until 3.14.0 the launcher then looked for
 * the quarantine attribute, which every download carries, and told the
 * person that Gatekeeper had blocked the app and to right-click it. The
 * advice could never work. The processor is asked first now.
 *
 * <p>The launcher is the heredoc {@code build-dmg.sh} writes, run as it is
 * with stand-ins on the PATH for {@code uname}, {@code file}, {@code xattr}
 * and {@code osascript} (which records the dialog it was asked to show).
 */
@DisabledOnOs(value = OS.WINDOWS, disabledReason = "LAW_DOES_NOT_APPLY: the launcher is the Mac's")
class MacLauncherProcessorTest {

    private static final Path BUILD_DMG = Path.of("..", "packaging", "macos", "build-dmg.sh");
    private static final String OPEN = "cat > \"$BUNDLE/Contents/MacOS/nmox-studio\" <<'LAUNCHER'\n";

    @TempDir
    Path tmp;

    private static String launcher() throws IOException {
        String dmg = Files.readString(BUILD_DMG, StandardCharsets.UTF_8).replace("\r\n", "\n");
        int from = dmg.indexOf(OPEN);
        assertThat(from).as("build-dmg.sh writes the bundle launcher as a heredoc").isNotEqualTo(-1);
        return dmg.substring(from + OPEN.length(), dmg.indexOf("\nLAUNCHER\n", from) + 1);
    }

    private static Path script(Path at, String body) throws IOException {
        Files.createDirectories(at.getParent());
        Files.writeString(at, "#!/bin/sh\n" + body);
        Files.setPosixFilePermissions(at, PosixFilePermissions.fromString("rwxr-xr-x"));
        return at;
    }

    private record Outcome(int exit, String dialog, String ideArgs, String stderr) {
    }

    /**
     * Runs the launcher in a stand-in bundle whose runtime fails to start.
     *
     * @param machine what {@code uname -m} answers
     * @param builtFor what {@code file} says the runtime was built for
     * @param quarantined whether the bundle carries the quarantine attribute
     * @param hostJdk a Java 21+ on the machine, or null for none
     */
    private Outcome run(String machine, String builtFor, boolean quarantined, String hostJdk) throws Exception {
        Path contents = tmp.resolve("Apps/NMOX Studio.app/Contents");
        Path res = contents.resolve("Resources/nmoxstudio");
        Path launcher = script(contents.resolve("MacOS/nmox-studio"), "");
        Files.writeString(launcher, launcher());
        script(res.resolve("jre/bin/java"), "exit 126\n"); // the runtime that cannot run here
        Path ideArgs = tmp.resolve("ide-args.txt");
        // not executable: the launcher hands it to /bin/sh
        Files.createDirectories(res.resolve("bin"));
        Files.writeString(res.resolve("bin/nmoxstudio"),
                "#!/bin/sh\nfor a in \"$@\"; do printf '%s\\n' \"$a\" >> '" + ideArgs + "'; done\nexit 0\n");
        Path dialog = tmp.resolve("dialog.txt");
        Path bin = tmp.resolve("stand-ins");
        script(bin.resolve("uname"), "echo " + machine + "\n");
        script(bin.resolve("file"), "echo \"$1: Mach-O 64-bit executable " + builtFor + "\"\n");
        script(bin.resolve("xattr"), "exit " + (quarantined ? 0 : 1) + "\n");
        script(bin.resolve("osascript"), "printf '%s\\n' \"$@\" >> '" + dialog + "'\nexit 0\n");
        Path javaHome = script(bin.resolve("java_home"), hostJdk == null ? "exit 1\n" : "echo '" + hostJdk + "'\n");

        ProcessBuilder pb = new ProcessBuilder(launcher.toString()).directory(tmp.toFile())
                .redirectOutput(tmp.resolve("out.txt").toFile()).redirectError(tmp.resolve("err.txt").toFile());
        pb.environment().put("PATH", bin + ":/usr/bin:/bin");
        pb.environment().put("HOME", tmp.toString());
        pb.environment().put("nmox_java_home_cmd", javaHome.toString());
        Process p = pb.start();
        assertThat(p.waitFor(40, TimeUnit.SECONDS)).as("the launcher returns").isTrue();
        return new Outcome(p.exitValue(),
                Files.exists(dialog) ? Files.readString(dialog) : "",
                Files.exists(ideArgs) ? Files.readString(ideArgs) : "",
                Files.readString(tmp.resolve("err.txt")));
    }

    @Test
    @DisplayName("an Intel Mac, a fresh download, no Java: the dialog names the processor and never blames Gatekeeper")
    void anIntelMacIsToldTheTruth() throws Exception {
        Outcome o = run("x86_64", "arm64", true, null);

        assertThat(o.dialog()).as("what the person is shown")
                .contains("built for Apple silicon").contains("x86_64").contains("Java 21");
        assertThat(o.dialog()).as("the advice that could never work")
                .doesNotContain("Gatekeeper").doesNotContain("quarantine").doesNotContain("right-click");
        assertThat(o.exit()).isEqualTo(1);
        assertThat(o.ideArgs()).as("nothing was started").isEmpty();
    }

    @Test
    @DisplayName("an Intel Mac with a Java 21 of its own: the app starts on it, quarantine attribute or not")
    void anIntelMacWithItsOwnJavaStarts() throws Exception {
        Outcome o = run("x86_64", "arm64", true, "/Library/Java/JavaVirtualMachines/temurin-21.jdk/Contents/Home");

        assertThat(o.dialog()).as("no dialog: there is nothing to refuse").isEmpty();
        assertThat(o.ideArgs()).contains("--jdkhome\n/Library/Java/JavaVirtualMachines/temurin-21.jdk/Contents/Home\n");
        assertThat(o.exit()).isZero();
    }

    @Test
    @DisplayName("the right processor, a runtime that will not start, a quarantined bundle: Gatekeeper is still named")
    void aQuarantinedBundleOnTheRightProcessor() throws Exception {
        Outcome o = run("arm64", "arm64", true, "/some/jdk");

        assertThat(o.dialog()).contains("Gatekeeper").doesNotContain("Apple silicon");
        assertThat(o.exit()).isEqualTo(1);
        assertThat(o.ideArgs()).as("a quarantined bundle is not started on another Java").isEmpty();
    }

    @Test
    @DisplayName("the right processor, no quarantine, no Java: the plain sentence, not the processor one")
    void theRightProcessorAndNoJava() throws Exception {
        Outcome o = run("arm64", "arm64", false, null);

        assertThat(o.dialog()).contains("could not start its bundled Java runtime")
                .doesNotContain("Apple silicon").doesNotContain("Gatekeeper");
        assertThat(o.exit()).isEqualTo(1);
    }

    @Test
    @DisplayName("a runtime built for both processors is no mismatch on either")
    void aUniversalRuntime() throws Exception {
        Outcome o = run("x86_64", "universal binary with 2 architectures: [x86_64] [arm64]", true, null);

        assertThat(o.dialog()).as("the runtime names this processor, so the processor is not the reason")
                .contains("Gatekeeper").doesNotContain("Apple silicon");
    }
}
