package org.nmox.studio.infra.api;

import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.openide.util.NbPreferences;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The keychain token store's fallback and legacy-migration behavior —
 * the PasswordsTest idiom: the {@code keyringUsable=false} seam makes
 * the degraded path deterministic, keeps these tests off the real OS
 * keychain, and (critically) exercises the rule that a degraded session
 * NEVER removes the legacy plaintext preference — the only durable copy
 * a pre-v1.36 install has.
 *
 * <p>Every test uses its own unique pref key, so parallel/local runs
 * never collide with each other or with a developer's real provider
 * keys ({@code doToken}/{@code hetznerToken}/{@code cloudflareToken}).
 */
class CloudTokensTest {

    private String key;

    @BeforeEach
    void forceInMemoryFallback() {
        CloudTokens.keyringUsable = false;
        key = "unit-test-" + UUID.randomUUID();
    }

    @AfterEach
    void cleanLegacyPrefs() throws Exception {
        var prefs = NbPreferences.root().node("nmox/cloud");
        prefs.remove(key);
        prefs.flush();
    }

    @Test
    @DisplayName("store/read round-trips through the in-memory fallback")
    void storeReadRoundTrip() {
        CloudTokens.store(key, "tok-12345", "test");

        assertThat("tok-12345".equals(CloudTokens.read(key, "test"))).isTrue();
        assertThat("tok-12345".equals(CloudTokens.readCached(key, "test"))).isTrue();
    }

    /**
     * Whether a read came back empty, as a boolean. No assertion in this
     * class is handed what a token accessor returned: a failing
     * {@code isEqualTo} or {@code isEmpty} prints its actual value, and
     * the day a seam here stops holding that value is a real token.
     */
    private static boolean none(String read) {
        return read != null && read.isEmpty();
    }

    @Test
    @DisplayName("a blank store is a delete")
    void blankStoreDeletes() {
        CloudTokens.store(key, "tok-toremove", "test");
        CloudTokens.store(key, "   ", "test");

        assertThat(none(CloudTokens.read(key, "test"))).isTrue();
        assertThat(none(CloudTokens.readCached(key, "test"))).isTrue();
    }

    @Test
    @DisplayName("an unknown key reads as empty, never null, never a crash")
    void unknownKeyIsEmpty() {
        assertThat(none(CloudTokens.read(key, "test"))).as("empty, and not null").isTrue();
    }

    @Test
    @DisplayName("a legacy plaintext pref is readable — and a degraded session never removes it")
    void degradedReadKeepsLegacyPref() throws Exception {
        var prefs = NbPreferences.root().node("nmox/cloud");
        prefs.put(key, "legacy-token");
        prefs.flush();

        assertThat("legacy-token".equals(CloudTokens.read(key, "test")))
                .as("the old pref still works").isTrue();
        assertThat("legacy-token".equals(prefs.get(key, "")))
                .as("degraded mode must not destroy the only durable copy")
                .isTrue();
    }

    @Test
    @DisplayName("deleting a token also clears the legacy pref so it can't resurrect")
    void deleteClearsLegacyPref() throws Exception {
        var prefs = NbPreferences.root().node("nmox/cloud");
        prefs.put(key, "legacy-token");
        prefs.flush();

        CloudTokens.store(key, "", "test");

        assertThat(none(prefs.get(key, ""))).isTrue();
        assertThat(none(CloudTokens.read(key, "test"))).isTrue();
    }

    @Test
    @DisplayName("readCached serves stores made after the first read (the cache follows writes)")
    void cacheFollowsWrites() {
        assertThat(none(CloudTokens.readCached(key, "test"))).isTrue();
        CloudTokens.store(key, "tok-after", "test");
        assertThat("tok-after".equals(CloudTokens.readCached(key, "test"))).isTrue();
    }

    @Test
    @DisplayName("a null store is a delete, same as blank")
    void nullStoreDeletes() {
        CloudTokens.store(key, "tok-to-null", "test");
        CloudTokens.store(key, null, "test");

        assertThat(none(CloudTokens.read(key, "test"))).isTrue();
        assertThat(none(CloudTokens.readCached(key, "test"))).isTrue();
    }

    @Test
    @DisplayName("degrading flips the seam exactly once and warns without throwing (headless)")
    void degradeFlipsSeamOnceAndStaysQuiet() throws Exception {
        // degrade() is the seam's own flip switch; it never touches the
        // keyring itself, so invoking it directly (reflection — it is
        // deliberately private) exercises the degradation path without
        // going anywhere near a real keychain backend
        var degrade = CloudTokens.class.getDeclaredMethod("degrade", Throwable.class);
        degrade.setAccessible(true);

        CloudTokens.keyringUsable = true; // simulate the first-ever failure
        degrade.invoke(null, new IllegalStateException("no backend (test)"));
        assertThat(CloudTokens.keyringUsable)
                .as("first failure flips the probe off").isFalse();

        degrade.invoke(null, new IllegalStateException("again"));
        assertThat(CloudTokens.keyringUsable)
                .as("later failures stay degraded, quietly").isFalse();
    }
}
