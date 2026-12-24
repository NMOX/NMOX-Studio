package org.nmox.studio.rack.service;

import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.nmox.studio.rack.engine.KvasirProvider;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The in-memory + env fallback paths of {@link KvasirKeys} — the mode a
 * headless run lands in anyway when no keyring backend exists. The
 * {@code keyringUsable=false} seam makes that deterministic; the {@code env}
 * seam makes the environment path hermetic, so these tests never touch the
 * OS keychain or the real process environment.
 *
 * <p>No assertion here is handed what {@code read} returned: only a
 * boolean ({@link #reads}, {@link #none}). A failing
 * {@code assertThat(read()).isEqualTo(...)} or {@code .isNull()} prints the
 * actual value, and this accessor is the one with a fallback to the
 * environment: if a seam above ever stopped holding, the value printed
 * would be a real key.
 */
class KvasirKeysTest {

    /** Whether the key read is the one expected, as a boolean. */
    private static boolean reads(char[] read, String expected) {
        return KvasirKeysFixture.holds(read, expected);
    }

    /** Whether nothing was read, as a boolean. */
    private static boolean none(char[] read) {
        return read == null;
    }

    @BeforeEach
    void forceFallbacks() {
        KvasirKeys.keyringUsable = false;
        KvasirProvider.remember(KvasirProvider.ANTHROPIC);
        KvasirKeys.deleteAllForTest();
        KvasirKeys.env = name -> null; // no env keys unless a test adds them
    }

    @AfterEach
    void restore() {
        KvasirKeys.deleteAllForTest();
        KvasirProvider.remember(KvasirProvider.ANTHROPIC);
        KvasirKeys.env = System::getenv;
    }

    // ---- v2.96.0: one key per provider ----

    @Test
    @DisplayName("v2.96.0: keys never cross providers — an OpenAI key is never Google's or Claude's")
    void keysNeverCrossProviders() {
        KvasirKeys.save(KvasirProvider.OPENAI, "sk-openai".toCharArray());
        KvasirKeys.save(KvasirProvider.GOOGLE, "AIza-google".toCharArray());
        assertThat(none(KvasirKeys.read(KvasirProvider.ANTHROPIC))).isTrue();
        assertThat(reads(KvasirKeys.read(KvasirProvider.OPENAI), "sk-openai")).isTrue();
        assertThat(reads(KvasirKeys.read(KvasirProvider.GOOGLE), "AIza-google")).isTrue();
        KvasirKeys.delete(KvasirProvider.OPENAI);
        assertThat(none(KvasirKeys.read(KvasirProvider.OPENAI))).isTrue();
        assertThat(reads(KvasirKeys.read(KvasirProvider.GOOGLE), "AIza-google")).as("a delete is per provider")
                .isTrue();
    }

    @Test
    @DisplayName("v2.96.0: each provider reads only its own environment variables")
    void envPerProvider() {
        KvasirKeys.env = Map.of("GEMINI_API_KEY", "AIza-env", "OPENAI_API_KEY", "sk-env")::get;
        assertThat(reads(KvasirKeys.read(KvasirProvider.GOOGLE), "AIza-env")).isTrue();
        assertThat(reads(KvasirKeys.read(KvasirProvider.OPENAI), "sk-env")).isTrue();
        assertThat(none(KvasirKeys.read(KvasirProvider.ANTHROPIC))).as("no Anthropic var set").isTrue();
        KvasirKeys.env = Map.of("GOOGLE_API_KEY", "AIza-google-var")::get;
        assertThat(reads(KvasirKeys.read(KvasirProvider.GOOGLE), "AIza-google-var")).as("the second Google name").isTrue();
        KvasirKeys.env = Map.of("CHATGPT_API_KEY", "sk-chatgpt-var")::get;
        assertThat(reads(KvasirKeys.read(KvasirProvider.OPENAI), "sk-chatgpt-var")).as("v2.96.1: the ChatGPT name").isTrue();
        KvasirKeys.env = Map.of("OPENAI_API_KEY", "sk-first", "CHATGPT_API_KEY", "sk-second")::get;
        assertThat(reads(KvasirKeys.read(KvasirProvider.OPENAI), "sk-first")).as("the SDK name wins").isTrue();
    }

    @Test
    @DisplayName("v2.96.0: the no-argument read follows the configured provider")
    void readFollowsConfiguredProvider() {
        KvasirKeys.save(KvasirProvider.ANTHROPIC, "sk-ant".toCharArray());
        KvasirKeys.save(KvasirProvider.GOOGLE, "AIza".toCharArray());
        assertThat(reads(KvasirKeys.read(), "sk-ant")).isTrue();
        KvasirProvider.remember(KvasirProvider.GOOGLE);
        assertThat(reads(KvasirKeys.read(), "AIza")).isTrue();
        assertThat(KvasirKeys.hasKey()).isTrue();
        KvasirProvider.remember(KvasirProvider.OPENAI);
        assertThat(none(KvasirKeys.read())).as("no OpenAI key stored").isTrue();
        assertThat(KvasirKeys.hasKey()).isFalse();
    }

    @Test
    @DisplayName("v2.95.0: a key stored under the pre-rename name is read and moved under the new one")
    void legacyKeyMigrates() {
        KvasirKeys.seedLegacyForTest("sk-legacy-1234".toCharArray());
        assertThat(reads(KvasirKeys.read(), "sk-legacy-1234")).as("the old entry answers").isTrue();
        assertThat(KvasirKeys.legacyPresentForTest()).as("moved, not copied").isFalse();
        assertThat(reads(KvasirKeys.read(), "sk-legacy-1234")).as("the new entry answers from now on").isTrue();
        KvasirKeys.delete();
        assertThat(none(KvasirKeys.read())).isTrue();
    }

    @Test
    @DisplayName("save/read round-trips through the in-memory fallback")
    void saveReadRoundTrip() {
        KvasirKeys.save("sk-abc".toCharArray());
        assertThat(reads(KvasirKeys.read(), "sk-abc")).isTrue();
        assertThat(KvasirKeys.hasKey()).isTrue();
    }

    @Test
    @DisplayName("read is null with no stored key and no env key")
    void nullWhenNothing() {
        assertThat(none(KvasirKeys.read())).isTrue();
        assertThat(KvasirKeys.hasKey()).isFalse();
    }

    @Test
    @DisplayName("saving null or empty is a delete")
    void saveEmptyDeletes() {
        KvasirKeys.save("was-here".toCharArray());
        KvasirKeys.save(new char[0]);
        assertThat(none(KvasirKeys.read())).isTrue();
    }

    @Test
    @DisplayName("the store keeps its own copy: wiping the caller array changes nothing")
    void defensiveCopy() {
        char[] mine = "keepsafe".toCharArray();
        KvasirKeys.save(mine);
        java.util.Arrays.fill(mine, 'x');
        assertThat(reads(KvasirKeys.read(), "keepsafe")).isTrue();
    }

    // ---- the env fallback chain (the live-E2E path) ------------------------

    @Test
    @DisplayName("ANTHROPIC_API_KEY is honored when no key is stored")
    void anthropicEnvFallback() {
        KvasirKeys.env = Map.of("ANTHROPIC_API_KEY", "sk-anthropic")::get;
        assertThat(reads(KvasirKeys.read(), "sk-anthropic")).isTrue();
    }

    @Test
    @DisplayName("CLAUDE_API_KEY is honored when ANTHROPIC_API_KEY is absent")
    void claudeEnvFallback() {
        KvasirKeys.env = Map.of("CLAUDE_API_KEY", "sk-claude")::get;
        assertThat(reads(KvasirKeys.read(), "sk-claude")).isTrue();
    }

    @Test
    @DisplayName("ANTHROPIC_API_KEY wins over CLAUDE_API_KEY (resolution order)")
    void envOrder() {
        KvasirKeys.env = Map.of(
                "ANTHROPIC_API_KEY", "sk-anthropic",
                "CLAUDE_API_KEY", "sk-claude")::get;
        assertThat(reads(KvasirKeys.read(), "sk-anthropic")).isTrue();
    }

    @Test
    @DisplayName("a stored key wins over both env vars")
    void storedWinsOverEnv() {
        KvasirKeys.env = Map.of("ANTHROPIC_API_KEY", "sk-env")::get;
        KvasirKeys.save("sk-stored".toCharArray());
        assertThat(reads(KvasirKeys.read(), "sk-stored")).isTrue();
    }

    @Test
    @DisplayName("a blank env value is ignored, not returned as an empty key")
    void blankEnvIgnored() {
        KvasirKeys.env = name -> "ANTHROPIC_API_KEY".equals(name) ? "   " : null;
        assertThat(none(KvasirKeys.read())).isTrue();
    }
}
