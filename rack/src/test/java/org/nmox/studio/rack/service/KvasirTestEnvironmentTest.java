package org.nmox.studio.rack.service;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.DisabledIfSystemProperty;
import org.nmox.studio.rack.engine.KvasirProvider;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The test JVM cannot see a model provider's API key.
 *
 * <p>{@link KvasirKeys#read()} falls back to the process environment, and
 * a developer's shell usually holds real keys. A test that reaches the
 * fallback hands a real key to a spy transport, and a failing assertion on
 * that spy prints what it was given. So surefire is told to drop those
 * variables (root {@code pom.xml}, {@code excludedEnvironmentVariables}),
 * and this test holds both halves: none of them is visible here, and the
 * pom's list is the providers' list.
 *
 * <p>It NEVER puts a variable's value into an assertion: only whether one
 * is present, and its name.
 */
class KvasirTestEnvironmentTest {

    private static List<String> providerVariables() {
        List<String> names = new ArrayList<>();
        for (KvasirProvider p : KvasirProvider.values()) {
            names.addAll(List.of(p.envVars()));
        }
        return names;
    }

    @Test
    @DisabledIfSystemProperty(named = "nmox.kvasir.env", matches = ".+",
            disabledReason = "a by-hand live run asked for the developer's environment")
    @DisplayName("NO PROVIDER KEY IS VISIBLE TO A TEST: every variable KVASIR's key store would fall back to is absent from this JVM's environment")
    void noProviderKeyIsVisibleToATest() {
        assertThat(providerVariables()).as("the hosted providers name their variables").hasSizeGreaterThanOrEqualTo(6);
        List<String> visible = new ArrayList<>();
        for (String name : providerVariables()) {
            if (System.getenv(name) != null) { // presence only: the value is never read into a message
                visible.add(name);
            }
        }
        assertThat(visible)
                .as("these variables reach the test JVM (names only); the root pom's surefire "
                        + "excludedEnvironmentVariables must drop them")
                .isEmpty();
    }

    @Test
    @DisplayName("the pom drops exactly the variables the providers read: a provider that learns a new variable fails here until the pom drops it too")
    void thePomDropsWhatTheProvidersRead() throws Exception {
        Path pom = Path.of("..", "pom.xml");
        assertThat(pom).as("the root pom, from the rack module's directory").exists();
        String xml = Files.readString(pom, StandardCharsets.UTF_8).replace("\r\n", "\n");
        // the surefire block in pluginManagement: the first list in the file
        int from = xml.indexOf("<excludedEnvironmentVariables>");
        int to = xml.indexOf("</excludedEnvironmentVariables>", from);
        assertThat(from).as("the root pom configures excludedEnvironmentVariables").isPositive();
        assertThat(to).isGreaterThan(from);
        List<String> dropped = new ArrayList<>();
        Matcher m = Pattern.compile("<excludedEnvironmentVariable>([^<]+)</excludedEnvironmentVariable>")
                .matcher(xml.substring(from, to));
        while (m.find()) {
            dropped.add(m.group(1).strip());
        }
        assertThat(dropped).containsExactlyInAnyOrderElementsOf(providerVariables());
    }
}
