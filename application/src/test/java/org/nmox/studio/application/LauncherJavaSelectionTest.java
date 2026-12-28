package org.nmox.studio.application;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.DisabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.api.io.TempDir;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The Java-selection block in nmoxstudio.conf is what stands between a
 * fresh checkout and the platform launcher picking sdkman's Java 8 and
 * spawning a JVM that refuses to run and never exits. These tests
 * source the real conf file in a controlled /bin/sh with fixture JDKs
 * (stub {@code bin/java} scripts that print a version banner) and
 * assert which {@code jdkhome} comes out — the same way the real
 * launcher consumes it.
 */
@DisabledOnOs(value = OS.WINDOWS,
        disabledReason = "LAW_DOES_NOT_APPLY: the launcher there is an .exe and reads no shell in its settings")
class LauncherJavaSelectionTest {

    private static Path conf;
    private static final Path APPENDER = Path.of("..", "packaging", "tools", "conf-bundled-jre.sh")
            .toAbsolutePath().normalize();

    @TempDir
    Path tmp;

    @BeforeAll
    static void locateConf() {
        conf = Path.of("src/main/resources/nmoxstudio.conf").toAbsolutePath();
        assertThat(conf).exists();
    }

    /** Creates a fake JDK home whose bin/java -version reports {@code banner}. */
    private Path fakeJdk(String name, String banner) throws IOException {
        Path home = tmp.resolve(name);
        Files.createDirectories(home.resolve("bin"));
        Path java = home.resolve("bin/java");
        Files.writeString(java, "#!/bin/sh\necho 'openjdk version \"" + banner
                + "\"' >&2\n");
        assertThat(java.toFile().setExecutable(true)).isTrue();
        return home;
    }

    /**
     * Sources the conf with the given env and launcher args; prints the
     * resulting jdkhome. Returns [exitCode, stdout].
     */
    private Object[] sourceConf(Map<String, String> env, String... launcherArgs)
            throws IOException, InterruptedException {
        return source(conf, tmp.resolve("no-runtime-here"), env, launcherArgs);
    }

    /**
     * Sources {@code confFile} the way {@code bin/nmoxstudio} does: with
     * {@code basedir} already set to the app's own directory.
     */
    private Object[] source(Path confFile, Path basedir, Map<String, String> env, String... launcherArgs)
            throws IOException, InterruptedException {
        List<String> cmd = new ArrayList<>(List.of("/bin/sh", "-c",
                "basedir='" + basedir + "'; . '" + confFile + "'; printf '%s' \"$jdkhome\"", "sh"));
        cmd.addAll(List.of(launcherArgs));
        ProcessBuilder pb = new ProcessBuilder(cmd);
        pb.environment().remove("JAVA_HOME");
        pb.environment().remove("jdkhome");
        // default the probes to nowhere so the host machine's JDKs can't leak in
        pb.environment().put("nmox_java_home_cmd", "/nonexistent-java-home-cmd");
        pb.environment().put("nmox_jvm_dirs", "/nonexistent-jvm-dir/*");
        pb.environment().put("PATH", "/usr/bin:/bin");
        pb.environment().putAll(env);
        pb.redirectErrorStream(true);
        Process p = pb.start();
        String out = new String(p.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        assertThat(p.waitFor(20, TimeUnit.SECONDS)).isTrue();
        return new Object[]{p.exitValue(), out};
    }

    @Test
    @DisplayName("JAVA_HOME pointing at a 21+ JDK is honored")
    void javaHomeHonored() throws Exception {
        Path jdk = fakeJdk("jdk21", "21.0.3");
        Object[] r = sourceConf(Map.of("JAVA_HOME", jdk.toString()));
        assertThat(r[0]).isEqualTo(0);
        assertThat(r[1].toString()).endsWith(jdk.toString());
    }

    @Test
    @DisplayName("An old JAVA_HOME (1.8) is passed over for the newest scanned 21+ JDK")
    void oldJavaHomeSkippedForScan() throws Exception {
        Path jdk8 = fakeJdk("jdk8", "1.8.0_402");
        Path jdk21 = fakeJdk("jvm/a-21/Contents/Home", "21.0.3");
        Path jdk23 = fakeJdk("jvm/b-23/Contents/Home", "23.0.1");
        Object[] r = sourceConf(Map.of(
                "JAVA_HOME", jdk8.toString(),
                "nmox_jvm_dirs", tmp.resolve("jvm") + "/*/Contents/Home"));
        assertThat(r[0]).isEqualTo(0);
        assertThat(r[1].toString())
                .as("newest of the scanned JDKs wins")
                .endsWith(jdk23.toString())
                .doesNotContain("a-21");
    }

    @Test
    @DisplayName("The java_home query is preferred over the directory scan")
    void javaHomeCmdPreferred() throws Exception {
        Path queried = fakeJdk("queried-jdk", "22.0.1");
        Path cmd = tmp.resolve("java_home");
        Files.writeString(cmd, "#!/bin/sh\nprintf '%s' '" + queried + "'\n");
        assertThat(cmd.toFile().setExecutable(true)).isTrue();
        Object[] r = sourceConf(Map.of("nmox_java_home_cmd", cmd.toString()));
        assertThat(r[0]).isEqualTo(0);
        assertThat(r[1].toString()).endsWith(queried.toString());
    }

    @Test
    @DisplayName("No suitable Java anywhere: clean exit 3 with an actionable message")
    void nothingSuitableFailsFast() throws Exception {
        // the fake 8 sits FIRST on PATH so the host's real java (which
        // /usr/bin/java would otherwise resolve) can't leak in — this also
        // exercises the last-resort rejecting an old PATH java
        Path jdk8 = fakeJdk("only-jdk8", "1.8.0_402");
        Object[] r = sourceConf(Map.of(
                "JAVA_HOME", jdk8.toString(),
                "PATH", jdk8.resolve("bin") + File.pathSeparator + "/usr/bin:/bin"));
        assertThat(r[0]).isEqualTo(3);
        assertThat(r[1].toString())
                .contains("Java 21 or newer")
                .contains("--jdkhome");
    }

    @Test
    @DisplayName("--jdkhome on the launcher command line disables the block, including fail-fast")
    void cliJdkhomeStepsAside() throws Exception {
        // no suitable java anywhere, but the user said --jdkhome: the
        // conf must not exit 3 — the platform launcher parses the flag
        Object[] r = sourceConf(Map.of(), "--jdkhome", "/some/jdk", "--nosplash");
        assertThat(r[0]).isEqualTo(0);
        assertThat(r[1].toString()).isEmpty();
    }

    // ------------------------------------------------- an installed copy
    //
    // Until 3.14.0 the bundled runtime was tested by setting jdkhome BEFORE
    // sourcing the conf. An installer does the opposite: it appends the line
    // to the END, so the selection block has already run, and already given
    // up, by the time the line is read. These start from the file an
    // installer leaves: the real conf with the real appender run over it.

    /** An app directory as an installer leaves it; {@code runtime} is its jre/bin/java, or null for none. */
    private Path installed(String name, String runtime) throws IOException, InterruptedException {
        Path app = tmp.resolve(name);
        Path etc = Files.createDirectories(app.resolve("etc"));
        Path installedConf = etc.resolve("nmoxstudio.conf");
        Files.copy(conf, installedConf);
        Process appender = new ProcessBuilder("/bin/sh", APPENDER.toString(), installedConf.toString())
                .redirectErrorStream(true).start();
        appender.getInputStream().readAllBytes();
        assertThat(appender.waitFor(20, TimeUnit.SECONDS)).isTrue();
        assertThat(appender.exitValue()).as("the appender").isZero();
        if (runtime != null) {
            Path java = Files.createDirectories(app.resolve("jre/bin")).resolve("java");
            Files.writeString(java, runtime);
            assertThat(java.toFile().setExecutable(true)).isTrue();
        }
        return app;
    }

    private static final String RUNS = "#!/bin/sh\necho 'openjdk version \"25.0.1\" 2026-10-20 LTS' >&2\n";
    /** What executing a binary of another architecture comes to: no version, a failure. */
    private static final String CANNOT_RUN = "#!/bin/sh\necho 'cannot execute binary file: Exec format error' >&2\nexit 126\n";

    /**
     * A machine with no usable Java: an ancient one sits FIRST on PATH, so the
     * host's real java (which /usr/bin/java resolves on a developer's Mac)
     * cannot leak in and make "no Java" pass for the wrong reason.
     */
    private Map<String, String> noJavaOnTheHost() throws IOException {
        Path jdk8 = fakeJdk("hosts-only-java-is-8", "1.8.0_402");
        return Map.of("PATH", jdk8.resolve("bin") + File.pathSeparator + "/usr/bin:/bin");
    }

    private Object[] sourceInstalled(Path app, Map<String, String> env, String... launcherArgs)
            throws IOException, InterruptedException {
        return source(app.resolve("etc/nmoxstudio.conf"), app, env, launcherArgs);
    }

    @Test
    @DisplayName("An installed copy starts on its own runtime on a machine with no Java at all")
    void bundledRuntimeNeedsNoHostJava() throws Exception {
        Path app = installed("app", RUNS);
        Object[] r = sourceInstalled(app, noJavaOnTheHost());
        assertThat(r[0]).as("exit 3 here is the app that never started: %s", r[1]).isEqualTo(0);
        assertThat(r[1].toString()).as("the literal the platform launcher resolves against the app directory")
                .isEqualTo("jre");
    }

    @Test
    @DisplayName("The bundled runtime wins over a perfectly good JAVA_HOME, and nothing on the host is asked")
    void bundledRuntimeWinsOverTheHost() throws Exception {
        Path app = installed("app", RUNS);
        // a host Java that writes down that it was run
        Path asked = tmp.resolve("asked");
        Path host = fakeJdk("host-jdk", "21.0.3");
        Files.writeString(host.resolve("bin/java"),
                "#!/bin/sh\necho asked >> '" + asked + "'\necho 'openjdk version \"21.0.3\"' >&2\n");
        Path javaHome = tmp.resolve("java_home");
        Files.writeString(javaHome, "#!/bin/sh\necho asked >> '" + asked + "'\nprintf '%s' '" + host + "'\n");
        assertThat(javaHome.toFile().setExecutable(true)).isTrue();
        Object[] r = sourceInstalled(app, Map.of("JAVA_HOME", host.toString(),
                "nmox_java_home_cmd", javaHome.toString(),
                "PATH", host.resolve("bin") + File.pathSeparator + "/usr/bin:/bin"));
        assertThat(r[0]).isEqualTo(0);
        assertThat(r[1].toString()).isEqualTo("jre");
        assertThat(asked).as("a runtime of its own makes the host's Java nobody's business").doesNotExist();
    }

    @Test
    @DisplayName("A bundled runtime that cannot run here gives way to the host's Java, and the appended line does not take it back")
    void aRuntimeOfAnotherArchitectureGivesWay() throws Exception {
        Path app = installed("app", CANNOT_RUN);
        Path host = fakeJdk("host-jdk", "21.0.3");
        Object[] r = sourceInstalled(app, Map.of("JAVA_HOME", host.toString()));
        assertThat(r[0]).isEqualTo(0);
        assertThat(r[1].toString()).as("`jre` here would hand the launcher a java it cannot execute")
                .isEqualTo(host.toString());
    }

    @Test
    @DisplayName("A bundled runtime that cannot run here, and a 21+ java on PATH: jdkhome is left empty for the launcher")
    void aRuntimeOfAnotherArchitectureAndPathJava() throws Exception {
        Path app = installed("app", CANNOT_RUN);
        Path host = fakeJdk("path-jdk", "21.0.2");
        Object[] r = sourceInstalled(app, Map.of("PATH", host.resolve("bin") + File.pathSeparator + "/usr/bin:/bin"));
        assertThat(r[0]).isEqualTo(0);
        assertThat(r[1].toString()).isEmpty();
    }

    @Test
    @DisplayName("A bundled runtime that cannot run here and no Java on the host: exit 3, and the message says which of the two it was")
    void aRuntimeOfAnotherArchitectureAndNothingElse() throws Exception {
        Path app = installed("app", CANNOT_RUN);
        Object[] r = sourceInstalled(app, noJavaOnTheHost());
        assertThat(r[0]).isEqualTo(3);
        assertThat(r[1].toString()).contains("own Java runtime could not run on this machine")
                .contains("--jdkhome")
                .as("`none was found` alone would send a person to look for a Java the package said it brought")
                .doesNotContain("requires Java 21 or newer, and none was found");
    }

    @Test
    @DisplayName("An installed copy with --jdkhome on the command line: the block steps aside and the launcher's own parse decides")
    void installedCopyWithCliJdkhome() throws Exception {
        Path app = installed("app", CANNOT_RUN);
        Object[] r = sourceInstalled(app, noJavaOnTheHost(), "--jdkhome", "/some/jdk");
        assertThat(r[0]).as("no fail-fast: the person named a Java").isEqualTo(0);
        assertThat(r[1].toString()).as("the literal stands; bin/nmoxstudio overrides it from the command line")
                .isEqualTo("jre");
    }

    @Test
    @DisplayName("A runtime placed by hand, with no appended line, is used and not walked past")
    void aRuntimeWithNoAppendedLine() throws Exception {
        Path app = tmp.resolve("by-hand");
        Path java = Files.createDirectories(app.resolve("jre/bin")).resolve("java");
        Files.writeString(java, RUNS);
        assertThat(java.toFile().setExecutable(true)).isTrue();
        Object[] r = source(conf, app, noJavaOnTheHost());
        assertThat(r[0]).isEqualTo(0);
        assertThat(r[1].toString()).isEqualTo(app.resolve("jre").toString());
    }

    @Test
    @DisplayName("The appender leaves exactly one line the Windows .exe can read, and runs twice to the same file")
    void theAppenderWritesOneLiteral() throws Exception {
        Path app = installed("app", null);
        Path installedConf = app.resolve("etc/nmoxstudio.conf");
        String once = Files.readString(installedConf, StandardCharsets.UTF_8);
        Process again = new ProcessBuilder("/bin/sh", APPENDER.toString(), installedConf.toString())
                .redirectErrorStream(true).start();
        again.getInputStream().readAllBytes();
        assertThat(again.waitFor(20, TimeUnit.SECONDS)).isTrue();
        assertThat(again.exitValue()).isZero();
        assertThat(Files.readString(installedConf, StandardCharsets.UTF_8)).as("a second run changes nothing").isEqualTo(once);
        List<String> literal = once.lines().filter(l -> l.stripLeading().startsWith("jdkhome=")).toList();
        assertThat(literal).as("nmoxstudio64.exe takes the rest of such a line as a path").containsExactly("jdkhome=\"jre\"");
        assertThat(once.lines().toList().indexOf("jdkhome=\"jre\"")).as("after the selection block, or the block would step aside for it")
                .isGreaterThan(once.lines().toList().indexOf("        eval 'jdkhome=\"$nmox_bundled\"'"));
    }

    @Test
    @DisplayName("A conf in which a person named their own jdkhome is not appended to")
    void aPersonsOwnJdkhomeIsLeft() throws Exception {
        Path etc = Files.createDirectories(tmp.resolve("own/etc"));
        Path own = etc.resolve("nmoxstudio.conf");
        String before = Files.readString(conf, StandardCharsets.UTF_8) + "\njdkhome=\"/opt/my/jdk\"\n";
        Files.writeString(own, before);
        Process p = new ProcessBuilder("/bin/sh", APPENDER.toString(), own.toString()).redirectErrorStream(true).start();
        p.getInputStream().readAllBytes();
        assertThat(p.waitFor(20, TimeUnit.SECONDS)).isTrue();
        assertThat(p.exitValue()).isZero();
        assertThat(Files.readString(own, StandardCharsets.UTF_8)).isEqualTo(before);
    }

    @Test
    @DisplayName("Both installers that bundle a runtime write the line through the one appender, never by a copy of their own")
    void theInstallersUseTheAppender() throws IOException {
        Path tools = APPENDER.getParent();
        String bundler = GateSources.stripHashComments(Files.readString(tools.resolve("bundle-jre.sh"), StandardCharsets.UTF_8));
        assertThat(bundler).contains("conf-bundled-jre.sh\" \"$CONF\"");
        assertThat(bundler).as("a second copy of the line is how the two halves drifted apart")
                .doesNotContain("jdkhome=\\\"jre\\\"").doesNotContain("'jdkhome=\"jre\"'");
        for (String installer : List.of("macos/build-dmg.sh", "linux/build-packages.sh")) {
            assertThat(Files.readString(tools.getParent().resolve(installer), StandardCharsets.UTF_8))
                    .as(installer).contains("packaging/tools/bundle-jre.sh");
        }
    }

    @Test
    @DisplayName("No line starts with jdkhome= — the Windows .exe greps the conf literally")
    void windowsExeParserSeesNoShellJdkhome() throws IOException {
        // nmoxstudio64.exe scans this same file for lines beginning
        // `jdkhome=` and would take a shell expression as the literal
        // path; the selection block must assign through eval instead
        for (String line : Files.readAllLines(conf, StandardCharsets.UTF_8)) {
            assertThat(line.stripLeading())
                    .as("line would be misread by the Windows launcher: %s", line)
                    .doesNotStartWith("jdkhome=");
        }
    }

    @Test
    @DisplayName("PATH java at 21+ is accepted as the silent last resort (jdkhome stays empty)")
    void pathJavaLastResort() throws Exception {
        Path jdk = fakeJdk("path-jdk", "21.0.2");
        Object[] r = sourceConf(Map.of(
                "PATH", jdk.resolve("bin") + File.pathSeparator + "/usr/bin:/bin"));
        assertThat(r[0]).isEqualTo(0);
        assertThat(r[1].toString())
                .as("left empty so the platform launcher resolves the PATH java itself")
                .isEmpty();
    }
}
