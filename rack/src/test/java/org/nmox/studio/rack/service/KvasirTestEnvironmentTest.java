package org.nmox.studio.rack.service;

import java.util.ArrayList;
import java.util.List;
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
 * and this test holds the half that can only be seen from inside a test
 * JVM of this module: none of them is visible here. The other half, that
 * the pom's list is every credential variable the product reads, used to
 * be an equality written by hand in this class; it missed the three cloud
 * tokens, and is now derived from the sources of every module by
 * {@code TestJvmSecretsLedgerTest} (application).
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
    @DisabledIfSystemProperty(named = "nmox.kvasir.env", matches = "true",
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

}
