package org.nmox.studio.application;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.prefs.Preferences;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * No test JVM writes the developer's own preference store (3.17.0).
 *
 * <p>{@code java.util.prefs} in a test is, unless something says otherwise,
 * the store of the person running the build: a property list on macOS, the
 * registry on Windows, files under the home folder on Linux. The suites
 * wrote it for months. The real {@code trusted} node of the developer who
 * built 3.14 held 3,415 Workspace Trust grants, every one a temp folder a
 * test had trusted; a test that planted a sentinel there to prove it was
 * NOT touched failed twice when two suites ran at once, and left the
 * sentinel behind. A grant in the real store is a real grant: the
 * developer's own app honours it.
 *
 * <p>So every test JVM of every module is started with a preference store
 * of its own: the root pom's surefire {@code argLine} names nbjunit's
 * in-memory factory, and the root pom gives every module nbjunit at test
 * scope. This class holds both halves. The JDK's file-backed factory was
 * measured first (JDK 25, macOS): the class is there and its native half is
 * not, so the first call throws {@code UnsatisfiedLinkError}; Windows has
 * no such class at all.
 *
 * <p>What this cannot see: a test that starts ANOTHER JVM without the
 * property, and a module whose tests run through a plugin other than
 * surefire.
 */
class TestPreferencesGateTest {

    private static final Path REPO = Path.of("..");

    /** The one line that does it. */
    static final String PROPERTY =
            "-Djava.util.prefs.PreferencesFactory=org.netbeans.junit.internal.MemoryPreferencesFactory";

    @Test
    @DisplayName("this JVM's preference store is the in-memory one, not the platform's")
    void thisJvmHasItsOwnStore() {
        String user = Preferences.userRoot().getClass().getName();
        String system = Preferences.systemRoot().getClass().getName();

        assertThat(isPlatformStore(user)).as("userRoot is " + user).isFalse();
        assertThat(isPlatformStore(system)).as("systemRoot is " + system).isFalse();
        assertThat(user).startsWith("org.netbeans.junit.internal.MemoryPreferencesFactory");
    }

    @Test
    @DisplayName("the three platform stores are each recognised as the platform's")
    void thePlatformStoresAreKnown() {
        assertThat(isPlatformStore("java.util.prefs.MacOSXPreferences")).isTrue();
        assertThat(isPlatformStore("java.util.prefs.WindowsPreferences")).isTrue();
        assertThat(isPlatformStore("java.util.prefs.FileSystemPreferences")).isTrue();
        assertThat(isPlatformStore("org.netbeans.junit.internal.MemoryPreferencesFactory$NbPreferences")).isFalse();
    }

    /** Every store the JDK itself ships lives in {@code java.util.prefs}. */
    static boolean isPlatformStore(String className) {
        return className.startsWith("java.util.prefs.");
    }

    @Test
    @DisplayName("the root pom's surefire argLine names the in-memory factory")
    void theRootArgLineNamesTheFactory() throws IOException {
        List<String> argLines = argLines(read(REPO.resolve("pom.xml")));

        assertThat(argLines).as("surefire argLines in the root pom").isNotEmpty();
        assertThat(argLines).allSatisfy(line -> assertThat(line).contains(PROPERTY));
    }

    @Test
    @DisplayName("no module replaces the argLine, and every module inherits nbjunit at test scope")
    void noModuleOptsOut() throws IOException {
        String root = read(REPO.resolve("pom.xml"));
        List<String> modules = modules(root);
        assertThat(modules).as("the reactor's modules").hasSizeGreaterThan(10);

        List<String> replaced = new ArrayList<>();
        for (String module : modules) {
            String pom = read(REPO.resolve(module).resolve("pom.xml"));
            for (String line : argLines(pom)) {
                if (!line.contains(PROPERTY)) {
                    replaced.add(module + "/pom.xml: " + line.strip());
                }
            }
        }
        assertThat(replaced).as("an argLine of a module's own replaces the root's, and the store with it").isEmpty();

        // the root's own <dependencies>, outside dependencyManagement: what every module inherits
        String inherited = root.replaceAll("(?s)<dependencyManagement>.*?</dependencyManagement>", "")
                .replaceAll("(?s)<build>.*?</build>", "");
        Matcher nbjunit = Pattern.compile(
                "(?s)<dependency>\\s*<groupId>org\\.netbeans\\.api</groupId>\\s*"
                + "<artifactId>org-netbeans-modules-nbjunit</artifactId>.*?<scope>test</scope>\\s*</dependency>")
                .matcher(inherited);
        assertThat(nbjunit.find()).as("the root pom hands nbjunit to every module, test scope").isTrue();
    }

    private static List<String> argLines(String pom) {
        List<String> out = new ArrayList<>();
        Matcher m = Pattern.compile("<argLine>([^<]+)</argLine>").matcher(withoutComments(pom));
        while (m.find()) {
            out.add(m.group(1));
        }
        return out;
    }

    private static List<String> modules(String pom) {
        List<String> out = new ArrayList<>();
        Matcher m = Pattern.compile("<module>([^<]+)</module>").matcher(withoutComments(pom));
        while (m.find()) {
            out.add(m.group(1).strip());
        }
        return out;
    }

    private static String withoutComments(String xml) {
        return xml.replaceAll("(?s)<!--.*?-->", "");
    }

    private static String read(Path file) throws IOException {
        return Files.readString(file, StandardCharsets.UTF_8).replace("\r\n", "\n");
    }
}
