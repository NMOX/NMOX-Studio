package org.nmox.studio.rack.service;

import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.nmox.studio.rack.engine.KvasirClient.FailureContext;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The KVASIR consent gate. The grant is a preference; a fresh install has
 * not granted. In a headless run (this test JVM) {@code requestConsent}
 * auto-allows — like {@link WorkspaceTrust#requestTrust}, there is no human
 * to prompt and nothing here reaches the network on its own — but it must
 * NOT persist a grant the user never made.
 */
class KvasirConsentTest {

    private static FailureContext ctx() {
        return new FailureContext("VERITAS", "npm test", 1,
                List.of("FAIL"), "app", 100);
    }

    @BeforeEach
    @AfterEach
    void reset() {
        KvasirConsent.revokeForTest();
    }

    @Test
    @DisplayName("a fresh install has not granted consent")
    void defaultsToNotGranted() {
        assertThat(KvasirConsent.isGranted()).isFalse();
    }

    @Test
    @DisplayName("grant() records the consent, revoke forgets it")
    void grantAndRevoke() {
        KvasirConsent.grant();
        assertThat(KvasirConsent.isGranted()).isTrue();
        KvasirConsent.revokeForTest();
        assertThat(KvasirConsent.isGranted()).isFalse();
    }

    @Test
    @DisplayName("already-granted consent needs no prompt")
    void grantedShortCircuits() {
        KvasirConsent.grant();
        assertThat(KvasirConsent.requestConsent(ctx())).isTrue();
    }

    @Test
    @DisplayName("a yes to error lines is not a yes to normal output: the question comes again and says why, once")
    void theOlderYesDoesNotCount() {
        assertThat(KvasirConsent.failureMessage(ctx())).contains("lines of what the command printed").doesNotContain("asks again", "{6}");

        KvasirConsent.grantErrorLinesForTest();
        assertThat(KvasirConsent.isGranted()).isFalse();
        assertThat(KvasirConsent.wasEverGranted()).as("the first step is still done").isTrue();
        assertThat(KvasirConsent.failureMessage(ctx())).contains("asks again", "error lines only");

        KvasirConsent.grant();
        assertThat(KvasirConsent.isGranted()).isTrue();
        assertThat(KvasirConsent.grantedErrorLines()).as("nothing left to explain").isFalse();
    }

    @Test
    @DisplayName("the consent sentence is whole in every language, with and without the older yes")
    void inEveryLanguage() {
        java.util.Locale before = java.util.Locale.getDefault();
        try {
            for (String language : java.util.List.of("en", "ar", "de", "es", "fr", "he", "hi", "id", "pl", "pt", "ru", "tl", "uk", "vi", "zh")) {
                java.util.Locale.setDefault(java.util.Locale.forLanguageTag(language));
                KvasirConsent.revokeForTest();
                String first = KvasirConsent.failureMessage(ctx());
                KvasirConsent.grantErrorLinesForTest();
                String again = KvasirConsent.failureMessage(ctx());
                assertThat(first).as(language).startsWith("<html>").endsWith("</html>").contains("npm test", "VERITAS", "app").doesNotContain("{");
                assertThat(again).as(language).startsWith(first.replaceFirst("\\u2069?</html>$", "")).endsWith("</html>"); // where the sentence is isolated, its mark closes behind it
                assertThat(again.length()).as(language).isGreaterThan(first.length() + 20);
            }
        } finally {
            java.util.Locale.setDefault(before);
        }
    }

    @Test
    @DisplayName("headless requestConsent auto-allows but persists nothing")
    void headlessAutoAllowsWithoutPersisting() {
        // surefire runs headless, so this exercises the no-human branch
        assertThat(KvasirConsent.requestConsent(ctx())).isTrue();
        assertThat(KvasirConsent.isGranted())
                .as("a grant the user never made must not be persisted")
                .isFalse();
    }
}
