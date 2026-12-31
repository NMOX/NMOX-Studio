package org.nmox.studio.application;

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
import org.nmox.studio.application.journey.MemoryPreferences;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The screenshot forge never trusts a folder in the developer's own store.
 *
 * <p>Three scenes run their project (a test suite, a server, a Python
 * REPL), and a run needs Workspace Trust, which lives in
 * {@code java.util.prefs}: the store of whoever runs the script, whatever
 * {@code user.home} says. So the forge starts the app on the journeys' store
 * in memory or does not start it, and the staging asks which store it is on
 * before it trusts anything. The two know each other by a class name, which
 * is what this holds.
 */
class ForgeKeepsNoGrantGateTest {

    /** What stores a yes: the rule and its question, and the two that make a folder of their own and trust it. */
    private static final Pattern GRANTS = Pattern.compile(
            "\\b(?:WorkspaceTrust|TrustRule|FolderTrust)\\b(?!;)|\\b(?:LearningSpace|Experiments)\\s*(?:\\.|::)\\s*create\\b");

    private static List<Path> scenes() throws Exception {
        try (Stream<Path> modules = Files.list(Path.of(".."))) {
            List<Path> found = new ArrayList<>();
            for (Path sources : modules.map(m -> m.resolve("src/main/java")).filter(Files::isDirectory).toList()) {
                try (Stream<Path> files = Files.walk(sources)) {
                    for (Path file : files.filter(f -> f.toString().endsWith(".java")).toList()) {
                        if (Files.readString(file, StandardCharsets.UTF_8).contains("implements DocsScene")) {
                            found.add(file);
                        }
                    }
                }
            }
            return found;
        }
    }

    private static String read(String path) throws Exception {
        return Files.readString(Path.of("..").resolve(path), StandardCharsets.UTF_8).replace("\r\n", "\n");
    }

    @Test
    @DisplayName("the forge starts the app only after it has a preference store in memory, and gives up without one")
    void noStoreNoForge() throws Exception {
        String forge = read("scripts/docs-shots.sh");
        int made = forge.indexOf("if ! MEMORY_OPTS=\"$(\"$SCRIPTS/memory-preferences.sh\" \"$WORK\")\"; then");
        int gaveUp = forge.indexOf("  exit 1\nfi\n", made);
        int handed = forge.indexOf("do set -- \"$@\" \"$opt\"; done <<MEMORY", gaveUp);
        int started = forge.indexOf("\n  \"$APP\" ");
        assertThat(made).as("the store is made").isPositive();
        assertThat(gaveUp).as("no store: the script ends").isBetween(made, made + 300);
        assertThat(handed).as("its launcher arguments are taken").isGreaterThan(gaveUp);
        assertThat(started).as("the app is started after that").isGreaterThan(handed);
        assertThat(forge.indexOf("\n  \"$APP\" ", started + 1)).as("and in one place only").isNegative();
        assertThat(forge.substring(started, forge.indexOf('\n', started + 1))).contains("\"$@\"");
    }

    @Test
    @DisplayName("the store the script names is the journeys', and the staging knows it by its class")
    void oneStoreOneName() throws Exception {
        assertThat(read("scripts/memory-preferences.sh"))
                .contains("PreferencesFactory=" + MemoryPreferences.class.getName() + "\"");
        String store = new MemoryPreferences().userRoot().getClass().getName();
        String staging = read("rack/src/main/java/org/nmox/studio/rack/service/DocsStaging.java");
        assertThat(staging).contains("getClass().getName().contains(\".journey.MemoryPreferences\")");
        assertThat(store).contains(".journey.MemoryPreferences");
        assertThat(java.util.prefs.Preferences.userRoot().getClass().getName())
                .as("another store is not taken for it").doesNotContain(".journey.MemoryPreferences");
    }

    @Test
    @DisplayName("a scene trusts its project through DocsStaging.trust, which asks about the store first")
    void oneWayToTrust() throws Exception {
        String staging = read("rack/src/main/java/org/nmox/studio/rack/service/DocsStaging.java");
        assertThat(staging.split("WorkspaceTrust\\.trust\\(", -1)).as("one call in the staging").hasSize(2);
        assertThat(staging).contains("return trustIsForgotten() && WorkspaceTrust.trust(dir) ? dir : null;");
        List<Path> scenes = scenes();
        assertThat(scenes).as("every scene of every module").hasSizeGreaterThanOrEqualTo(12);
        for (Path scene : scenes) {
            String code = Files.readString(scene, StandardCharsets.UTF_8).replaceAll("(?s)/\\*.*?\\*/|//[^\\n]*", "");
            int asked = code.indexOf("if (!DocsStaging.trustIsForgotten()) {");
            Matcher grant = GRANTS.matcher(code);
            while (grant.find()) {
                assertThat(asked).as(scene + " asks about the store before " + grant.group()).isBetween(0, grant.start());
            }
        }
        assertThat(read("ui/src/main/java/org/nmox/studio/ui/DocsShots.java")).doesNotContain("WorkspaceTrust.trust(");
    }
}
