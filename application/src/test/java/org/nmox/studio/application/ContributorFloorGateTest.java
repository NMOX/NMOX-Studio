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

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The build JDK is stated once and agreed on everywhere a contributor or a
 * CI runner meets it (v3.1.0).
 *
 * <p>Before this, nothing enforced JDK 25. A clone built on JDK 21 failed in
 * the ui module as hundreds of {@code cannot find symbol: variable Bundle}
 * lines, because OpenJFX 26's jars are class-file 68 and javac abandons
 * annotation processing after reporting that once. {@code build.sh} checked
 * for Java 17, {@code setup-and-run.sh} looked for 23 or 17, and the CI step
 * that installs JDK 25 was named "Set up JDK 21". Four places, four answers.
 *
 * <p>The root pom's {@code maven-enforcer-plugin} rule is the one home. This
 * gate holds the rest to it: every CI {@code setup-java} installs at least that
 * JDK, no step's name claims a different one, and {@code build.sh} refuses
 * below the same floor. Measured when the rule landed: on Temurin 21.0.4,
 * {@code mvn -o validate} fails at the root project naming the JVM and where
 * to get JDK 25.
 */
class ContributorFloorGateTest {

    private static final Path REPO = Path.of("..");

    private static final Pattern RANGE = Pattern.compile(
            "<requireJavaVersion>\\s*<version>\\[(\\d+),\\)</version>");

    @Test
    @DisplayName("the root pom enforces the build JDK at validate, and says why in its message")
    void thePomEnforcesTheFloor() throws IOException {
        String pom = read(REPO.resolve("pom.xml"));
        int floor = floor(pom);
        assertThat(floor).as("the build JDK floor (OpenJFX 26 jars are class-file 68 = JDK 24+)")
                .isGreaterThanOrEqualTo(24);
        int build = pom.indexOf("<id>enforce-build-jdk</id>");
        int pm = pom.indexOf("</pluginManagement>");
        assertThat(build).as("the enforce execution is bound in <build><plugins>, not only managed")
                .isGreaterThan(pm);
        String execution = pom.substring(build, pom.indexOf("</execution>", build));
        assertThat(execution).contains("<phase>validate</phase>").contains("<goal>enforce</goal>")
                .contains("cannot find symbol").contains("JAVA_HOME")
                .contains("<requireMavenVersion>");
    }

    /**
     * The inner loop builds without {@code clean}. The resources plugin took
     * the sentences of {@code @Messages} out of a bundle on the second build,
     * and javac had nothing to compile that would put them back: most of
     * the Infra Designer's were gone from the app that came of it.
     */
    @Test
    @DisplayName("a second build without clean keeps what the first one wrote into a bundle")
    void aSecondBuildKeepsTheSentences() throws IOException {
        String pom = read(REPO.resolve("pom.xml"));
        int managed = pom.indexOf("<artifactId>maven-resources-plugin</artifactId>");
        assertThat(pom.substring(managed, pom.indexOf("</plugin>", managed))).as("the first mention, in pluginManagement, which every module follows")
                .contains("<changeDetection>timestamp</changeDetection>");
        try (Stream<Path> modules = Files.list(REPO)) {
            for (Path own : modules.map(m -> m.resolve("pom.xml")).filter(Files::isRegularFile).toList()) {
                assertThat(read(own)).as(own.toString()).doesNotContain("<changeDetection>content").doesNotContain("<changeDetection>always").doesNotContain("<overwrite>true");
            }
        }
    }

    /**
     * Each plugin's own descriptor says which Maven it needs. We said 3.6.3
     * while surefire needed 3.9.0, so a contributor on Ubuntu 24.04, whose
     * package is 3.8.7, passed our check and failed later in its words.
     */
    @Test
    @DisplayName("the Maven the pom asks for is enough for every plugin of the build")
    void theMavenFloorIsTrue() throws Exception {
        String pom = read(REPO.resolve("pom.xml"));
        Matcher rule = Pattern.compile("<requireMavenVersion>\\s*<version>\\[([\\d.]+),\\)</version>").matcher(pom);
        assertThat(rule.find()).isTrue();
        Runtime.Version floor = Runtime.Version.parse(rule.group(1).replaceAll("(\\.0)+$", ""));
        // the repository this very build reads, whatever its place
        Path junit = Path.of(Test.class.getProtectionDomain().getCodeSource().getLocation().toURI());
        Path repository = junit;
        while (!Files.isDirectory(repository.resolve("org/apache/maven/plugins"))) {
            repository = repository.getParent();
            assertThat(repository).as("the local repository above %s", junit).isNotNull();
        }
        List<String> read = new ArrayList<>();
        List<String> problems = new ArrayList<>();
        Matcher plugin = Pattern.compile("<plugin>\\s*(?:<groupId>([\\w.]+)</groupId>\\s*)?<artifactId>([\\w.-]+)</artifactId>"
                + "\\s*(?:<!--.*?-->\\s*)?<version>([^<]+)</version>", Pattern.DOTALL).matcher(pom);
        while (plugin.find()) {
            assertThat(plugin.group(3)).as("the version of %s, as a number that this test can look up", plugin.group(2)).matches("[\\w.-]+");
            String group = plugin.group(1) == null ? "org.apache.maven.plugins" : plugin.group(1);
            Path jar = repository.resolve(group.replace('.', '/')).resolve(plugin.group(2)).resolve(plugin.group(3))
                    .resolve(plugin.group(2) + "-" + plugin.group(3) + ".jar");
            if (!Files.isRegularFile(jar)) {
                continue; // of a phase that this build does not reach; the ones that ran are asked for below
            }
            try (java.util.zip.ZipFile zip = new java.util.zip.ZipFile(jar.toFile())) {
                java.util.zip.ZipEntry entry = zip.getEntry("META-INF/maven/plugin.xml");
                if (entry == null) {
                    continue; // a plugin of SpotBugs, not of Maven
                }
                String descriptor = new String(zip.getInputStream(entry).readAllBytes(), StandardCharsets.UTF_8);
                read.add(plugin.group(2));
                Matcher needs = Pattern.compile("<requiredMavenVersion>\\[?([\\d.]+)").matcher(descriptor);
                if (needs.find() && Runtime.Version.parse(needs.group(1).replaceAll("(\\.0)+$", "")).compareTo(floor) > 0) {
                    problems.add(plugin.group(2) + " " + plugin.group(3) + " needs Maven " + needs.group(1));
                }
            }
        }
        assertThat(read).as("plugins whose descriptor was read: these ran before this test did")
                .contains("maven-enforcer-plugin", "maven-compiler-plugin", "maven-surefire-plugin", "nbm-maven-plugin");
        assertThat(problems).as("the pom says Maven %s is enough", rule.group(1)).isEmpty();
        String said = "Maven " + rule.group(1).replaceAll("(\\.0)+$", "") + "+";
        for (String page : List.of("build.sh", "README.md", "CONTRIBUTING.md", "CLAUDE.md", "docs/README.md")) {
            assertThat(Pattern.compile("Maven \\d[\\d.]*\\+").matcher(read(REPO.resolve(page))).results().map(m -> m.group()).distinct())
                    .as("what %s asks a contributor for", page).containsExactly(said);
        }
    }

    @Test
    @DisplayName("every CI setup-java installs at least the enforced JDK, and no step name says otherwise")
    void ciAgrees() throws IOException {
        int floor = floor(read(REPO.resolve("pom.xml")));
        List<String> problems = new ArrayList<>();
        int installs = 0;
        try (Stream<Path> flows = Files.list(REPO.resolve(".github").resolve("workflows"))) {
            for (Path flow : flows.filter(p -> p.toString().endsWith(".yml")).sorted().toList()) {
                String name = flow.getFileName().toString();
                List<String> lines = List.of(read(flow).split("\n"));
                for (int i = 0; i < lines.size(); i++) {
                    Matcher v = Pattern.compile("java-version:\\s*['\"]?(\\d+)").matcher(lines.get(i));
                    if (v.find()) {
                        installs++;
                        if (Integer.parseInt(v.group(1)) < floor) {
                            problems.add(name + ":" + (i + 1) + " installs JDK " + v.group(1));
                        }
                    }
                    Matcher step = Pattern.compile("name:.*\\bJDK (\\d+)").matcher(lines.get(i));
                    if (step.find()) {
                        String says = step.group(1);
                        // the version the step's own with: block installs, a few lines on
                        for (int j = i + 1; j < Math.min(lines.size(), i + 8); j++) {
                            Matcher installed = Pattern.compile("java-version:\\s*['\"]?(\\d+)").matcher(lines.get(j));
                            if (installed.find()) {
                                if (!installed.group(1).equals(says)) {
                                    problems.add(name + ":" + (i + 1) + " is named JDK " + says
                                            + " and installs JDK " + installed.group(1));
                                }
                                break;
                            }
                        }
                    }
                }
            }
        }
        assertThat(installs).as("setup-java steps found (a scan that finds none proves nothing)")
                .isGreaterThan(3);
        assertThat(problems).as("CI must build on the JDK the pom enforces").isEmpty();
    }

    @Test
    @DisplayName("build.sh refuses below the same floor, asking Maven which JVM it will use")
    void buildScriptAgrees() throws IOException {
        int floor = floor(read(REPO.resolve("pom.xml")));
        String script = read(REPO.resolve("build.sh"));
        assertThat(script).contains("mvn -v")
                .contains("-lt " + floor + " ]")
                .contains("mvn clean install -DskipTests");
    }

    private static int floor(String pom) {
        Matcher m = RANGE.matcher(pom);
        assertThat(m.find()).as("the root pom carries a requireJavaVersion [N,) range").isTrue();
        return Integer.parseInt(m.group(1));
    }

    private static String read(Path p) throws IOException {
        return Files.readString(p, StandardCharsets.UTF_8).replace("\r\n", "\n");
    }
}
