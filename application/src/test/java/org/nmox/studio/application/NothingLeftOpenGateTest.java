package org.nmox.studio.application;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.nmox.studio.testsupport.NothingLeftOpen;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * No module has an answer of its own to a temporary folder that cannot be
 * deleted (3.24.10, work order P1).
 *
 * <p>{@code NothingLeftOpen} waits a little for what is only just ending and
 * then fails the test by the name of the file. The root pom compiles it into
 * every module's tests and names it to JUnit. JUnit takes a name it cannot
 * load for a warning in the log and goes back to its own answer, so both
 * halves are held here. Before, {@code rack} was told by a file of its own to
 * ignore every such failure, and hid what it left behind.
 *
 * <p>What this cannot see: a test that makes its folder with
 * {@code Files.createTempDirectory}, or under {@code target}, and never asks
 * for it to be deleted.
 */
class NothingLeftOpenGateTest {

    private static final Path REPO = Path.of("..");
    private static final String KEY = "junit.jupiter.tempdir.deletion.strategy.default";
    private static final String SOURCE = "config/test-support";

    @Test
    @DisplayName("the root pom compiles the class into every module's tests and names it to JUnit")
    void theRootPomDoesBoth() throws IOException {
        String pom = withoutComments(REPO.resolve("pom.xml"));

        assertThat(pom).contains("<" + KEY + ">" + NothingLeftOpen.class.getName() + "</" + KEY + ">");
        Matcher compile = Pattern.compile("(?s)<id>default-testCompile</id>\\s*<configuration>(.*?)</configuration>").matcher(pom);
        assertThat(compile.find()).as("the root pom says what a module's tests are compiled from").isTrue();
        assertThat(compile.group(1)).contains("<compileSourceRoot>${project.build.testSourceDirectory}</compileSourceRoot>",
                "<compileSourceRoot>${maven.multiModuleProjectDirectory}/" + SOURCE + "</compileSourceRoot>");
        assertThat(REPO.resolve(SOURCE).resolve(NothingLeftOpen.class.getName().replace('.', '/') + ".java")).exists();
    }

    @Test
    @DisplayName("no module's pom, JUnit file or test has another answer")
    void noModuleAnswersForItself() throws IOException {
        List<String> others = new ArrayList<>();
        for (Path file : ownFiles()) {
            String name = REPO.relativize(file).toString().replace('\\', '/');
            String text = file.toString().endsWith("pom.xml") ? withoutComments(file) : read(file);
            for (String answer : answersIn(text)) {
                others.add(name + ": " + answer);
            }
        }

        assertThat(others).as("A test that cannot give its folder back is mended in the test or its fixture. "
                + "What is only just ending is waited for already.").isEmpty();
    }

    @Test
    @DisplayName("each spelling of another answer is seen, and a plain @TempDir is not one")
    void theSpellingsAreSeen() {
        assertThat(answersIn("junit.jupiter.tempdir.deletion.strategy.default=org.junit.X$IgnoreFailures")).isNotEmpty();
        assertThat(answersIn("junit.jupiter.tempdir.cleanup.mode.default=NEVER")).isNotEmpty();
        assertThat(answersIn("@TempDir(cleanup = CleanupMode.NEVER) Path dir;")).isNotEmpty();
        assertThat(answersIn("@TempDir(deletionStrategy = TempDirDeletionStrategy.IgnoreFailures.class) Path dir;")).isNotEmpty();
        assertThat(answersIn("<compileSourceRoots><compileSourceRoot>x</compileSourceRoot></compileSourceRoots>")).isNotEmpty();
        assertThat(answersIn("@TempDir\n    Path dir;")).isEmpty();
    }

    private static List<String> answersIn(String text) {
        return Pattern.compile("junit\\.jupiter\\.tempdir\\.(?:deletion|cleanup)[\\w.]*"
                + "|@TempDir\\s*\\([^)]*(?:cleanup|deletionStrategy)[^)]*\\)|<compileSourceRoots>")
                .matcher(text).results().map(m -> m.group()).toList();
    }

    /** Every module's pom, its tests and what lies beside them; not this gate, and not the class's own test. */
    private static List<Path> ownFiles() throws IOException {
        List<Path> out = new ArrayList<>();
        try (Stream<Path> modules = Files.list(REPO)) {
            for (Path module : modules.filter(m -> Files.isRegularFile(m.resolve("pom.xml"))).toList()) {
                out.add(module.resolve("pom.xml"));
                if (Files.isDirectory(module.resolve("src/test"))) {
                    try (Stream<Path> files = Files.walk(module.resolve("src/test"))) {
                        files.filter(f -> f.toString().endsWith(".java") || f.toString().endsWith(".properties"))
                                .filter(f -> !f.getFileName().toString().startsWith("NothingLeftOpen")).forEach(out::add);
                    }
                }
            }
        }
        assertThat(out).as("the poms and the tests are found").hasSizeGreaterThan(500);
        return out;
    }

    private static String withoutComments(Path file) throws IOException {
        return read(file).replaceAll("(?s)<!--.*?-->", "");
    }

    private static String read(Path file) throws IOException {
        return Files.readString(file, StandardCharsets.UTF_8).replace("\r\n", "\n");
    }
}
