package org.nmox.studio.application;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Which module may name which sibling.
 *
 * <p>DB Studio depended on the whole rack for one class, the Docker client,
 * and nothing said that this was unusual. Here every edge between two of our
 * modules is written down. A new one fails the build until it is a line in
 * this table, where a reader can ask whether the class should not be in
 * {@code core} instead. A module can only compile against what its pom names,
 * so the poms are the whole truth.
 */
class ModuleTableGateTest {

    private static final Path REPO = Path.of("..").toAbsolutePath().normalize();

    /** Module, and the siblings its pom names in any scope. */
    private static final Map<String, Set<String>> MAY_NAME = new TreeMap<>(Map.ofEntries(
            Map.entry("core", Set.of()),
            Map.entry("branding", Set.of()),
            Map.entry("rack", Set.of("core")),
            // the studios reach the rack through core.spi, and work without it
            Map.entry("apiclient", Set.of("core")),
            Map.entry("dbstudio", Set.of("core")),
            Map.entry("infra", Set.of("core")),
            Map.entry("web3", Set.of("core")),
            // these four use the rack's question about trust, its aim and its runners directly
            Map.entry("editor", Set.of("core", "rack")),
            Map.entry("project", Set.of("core", "rack")),
            Map.entry("tools", Set.of("core", "rack")),
            Map.entry("ui", Set.of("core", "rack"))));

    private static final Pattern DEPENDENCY = Pattern.compile("(?s)<dependency>.*?</dependency>");
    private static final Pattern SIBLING = Pattern.compile("<artifactId>NMOX-Studio-([a-z0-9]+)</artifactId>");

    private static String pom(String module) throws IOException {
        return Files.readString(REPO.resolve(module).resolve("pom.xml"), StandardCharsets.UTF_8)
                .replaceAll("(?s)<!--.*?-->", "");
    }

    static Set<String> siblings(String pom) {
        return DEPENDENCY.matcher(pom).results()
                .flatMap(d -> SIBLING.matcher(d.group()).results())
                .map(m -> m.group(1)).collect(Collectors.toCollection(TreeSet::new));
    }

    @Test
    @DisplayName("every edge between two modules is a line in the table, and every line is an edge")
    void theTable() throws IOException {
        Map<String, Set<String>> named = new TreeMap<>();
        for (String module : modules()) {
            named.put(module, siblings(pom(module)));
        }
        assertThat(named).isEqualTo(MAY_NAME);
    }

    @Test
    @DisplayName("the rack's friends are the modules that name it, and no others")
    void theRacksFriends() throws IOException {
        List<String> friends = Pattern.compile("<OpenIDE-Module-Friends>(.*?)</OpenIDE-Module-Friends>").matcher(pom("rack")).results()
                .flatMap(m -> java.util.Arrays.stream(m.group(1).split(",")))
                .map(name -> name.strip().replace("org.nmox.NMOX.Studio.", "")).toList();
        assertThat(friends).containsExactlyInAnyOrderElementsOf(
                MAY_NAME.entrySet().stream().filter(e -> e.getValue().contains("rack")).map(Map.Entry::getKey).toList());
    }

    @Test
    @DisplayName("the reader sees a dependency in any scope and is not taken in by the module's own name or its parent's")
    void theReader() {
        assertThat(siblings("<parent><artifactId>NMOX-Studio-parent</artifactId></parent><artifactId>NMOX-Studio-web3</artifactId>"
                + "<dependency><artifactId>NMOX-Studio-core</artifactId></dependency>"
                + "<dependency><artifactId>NMOX-Studio-rack</artifactId><scope>test</scope></dependency>")).containsExactly("core", "rack");
    }

    /** The modules of the root pom, without the assembly, which takes them all, and the sample. */
    private static List<String> modules() throws IOException {
        return Pattern.compile("<module>([^<]+)</module>").matcher(Files.readString(REPO.resolve("pom.xml"))).results()
                .map(m -> m.group(1)).filter(m -> !m.equals("application") && !m.equals("NMOX-Studio-sample") && Files.exists(REPO.resolve(m).resolve("pom.xml")))
                .distinct().toList();
    }
}
