package org.nmox.studio.infra.api;

import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import java.util.logging.Level;
import java.util.logging.Logger;
import org.nmox.studio.core.secrets.SecretStore;
import org.openide.util.NbPreferences;

/**
 * Where cloud API tokens actually live: the OS keychain, through
 * {@link SecretStore}, under {@code "nmox.cloud." + prefKey} — the
 * DB Studio {@code Passwords} / Contract Studio {@code RpcSecrets}
 * idiom, applied to the one suite that still kept secrets in plaintext
 * preferences.
 *
 * <p><b>Legacy migration:</b> installs up to v1.35 stored tokens in
 * {@code NbPreferences} node {@code nmox/cloud}. The first read that
 * finds nothing in the keychain but a value in the old preference moves
 * it into the keychain and removes the preference — and it removes the
 * preference ONLY after the keychain save succeeded, so a degraded
 * session can never destroy the only durable copy.
 *
 * <p>When the keychain cannot be used, {@link SecretStore} holds the value
 * in memory until the application ends, never in a file, and the balloon
 * below says so once. Tests switch {@link #keyringUsable} off and so never
 * reach the keychain of the machine they run on.
 *
 * <p>All methods are thread-safe. Like the sibling stores, reads may
 * block on OS calls — {@link CloudProvider} caches the resolved value,
 * and the designer primes that cache off the EDT.
 */
@org.openide.util.NbBundle.Messages({
    "CloudTokens_keychainUnavailableTitle=Keychain unavailable",
    "CloudTokens_keychainUnavailableDetail=Cloud API tokens will not be saved this session."
})
final class CloudTokens {

    private static final Logger LOG = Logger.getLogger(CloudTokens.class.getName());
    private static final String KEY_PREFIX = "nmox.cloud.";

    /**
     * Flipped to false the first time the keyring throws, so a broken
     * backend is probed once, not on every call. Package-private as a
     * test seam: CloudTokensTest forces the fallback path with it (which
     * also keeps tests off the real OS keychain and away from a real
     * install's migration — degraded reads never remove preferences).
     */
    static volatile boolean keyringUsable = true;

    /**
     * Session cache of resolved values ("" = none), so EDT callers
     * ({@code hasToken()} gating buttons/plans) never block on an OS
     * keychain call after the designer's off-EDT priming pass.
     */
    private static final ConcurrentMap<String, String> CACHE = new ConcurrentHashMap<>();

    static {
        // Options ▸ Rack takes the same tokens and lives in a module this one
        // cannot see. A remembered value would outlive the one typed there:
        // the next deploy would go out with the old token until a restart.
        SecretStore.whenWrittenElsewhere(CloudTokens::writtenElsewhere);
    }

    private CloudTokens() {
    }

    private static void writtenElsewhere(String name) {
        String prefKey = name.startsWith(KEY_PREFIX) ? name.substring(KEY_PREFIX.length()) : null;
        if (prefKey == null) {
            return;
        }
        // Read here, on the writer's worker, and under the map's own lock:
        // it waits for a first read under way, and a store waits for it.
        // A refused read looks like an empty keychain: keep what works.
        CACHE.computeIfPresent(prefKey, (k, had) -> {
            String now = read(k, "NMOX Studio cloud API token (" + k + ")");
            return now.isBlank() ? had : now;
        });
        dropOlderCopy(prefKey, STORE.readKeychain(name));
    }

    /**
     * Test seam: forget one key's session state (cache + degraded store)
     * WITHOUT the legacy-pref removal a real delete performs — tests that
     * primed a degraded token for a real provider key must be able to
     * clean up without touching a genuine install's preferences.
     */
    static void forgetForTest(String prefKey) {
        CACHE.remove(prefKey);
        STORE.forgetMemory(KEY_PREFIX + prefKey);
    }

    /**
     * {@link #read} through the session cache: the keychain is asked
     * once per key per session; stores refresh the cache in place.
     */
    static String readCached(String prefKey, String description) {
        // a known token is answered without the map's lock, which a keychain
        // question may be holding: the event thread asks here
        String known = CACHE.get(prefKey);
        return known != null ? known : CACHE.computeIfAbsent(prefKey, k -> read(k, description));
    }

    /** The explicit prefs node v1.35-era installs kept tokens in. */
    private static java.util.prefs.Preferences legacyPrefs() {
        return NbPreferences.root().node("nmox/cloud");
    }

    /**
     * The stored token for a provider's pref key, or {@code ""} when
     * none: what the keychain refused, then the keychain, then the
     * legacy plaintext preference (migrating it into the keychain when
     * the keychain works).
     */
    static String read(String prefKey, String description) {
        String key = KEY_PREFIX + prefKey;
        char[] kept = STORE.readMemory(key); // first: the keychain has refused it, and may have the one before
        if (kept == null) {
            kept = STORE.readKeychain(key);
            dropOlderCopy(prefKey, kept);
        }
        // an empty entry is no token: look further
        if (kept != null && kept.length == 0) {
            kept = null;
        }
        if (kept != null) {
            String value = new String(kept);
            java.util.Arrays.fill(kept, '\0');
            return value;
        }

        String legacy = legacyPrefs().get(prefKey, "");
        if (legacy.isBlank()) {
            return "";
        }
        // only a token the keychain really holds earns the pref removal
        if (STORE.saveAndCheck(key, legacy.toCharArray(), description)) {
            removeLegacyPref(prefKey);
        }
        return legacy;
    }

    /**
     * Stores a token for a provider's pref key; blank (or null) is a
     * delete. A successful keychain write also clears the legacy
     * preference, so the plaintext copy never lingers beside the
     * keychain one.
     */
    static void store(String prefKey, String token, String description) {
        String key = KEY_PREFIX + prefKey;
        String trimmed = token == null ? "" : token.trim();
        CACHE.put(prefKey, trimmed);
        if (trimmed.isEmpty()) {
            STORE.delete(key);
            // a deleted token must not resurrect from the old plaintext pref
            removeLegacyPref(prefKey);
            return;
        }
        if (STORE.saveText(key, trimmed, description)) {
            removeLegacyPref(prefKey);
        }
    }

    /**
     * The plain copy goes as soon as the keychain has been seen to hold a
     * token. Left behind after a refused read-back, it would be written over
     * a newer token at the next refused read: the platform answers null to
     * both "refused" and "nothing there".
     */
    private static void dropOlderCopy(String prefKey, char[] inTheKeychain) {
        if (inTheKeychain != null && inTheKeychain.length > 0 && !legacyPrefs().get(prefKey, "").isEmpty()) {
            removeLegacyPref(prefKey);
        }
    }

    private static void removeLegacyPref(String prefKey) {
        java.util.prefs.Preferences p = legacyPrefs();
        p.remove(prefKey);
        try {
            p.flush();
        } catch (java.util.prefs.BackingStoreException ignore) {
            // best effort; the removal still holds for this session
        }
    }

    private static void degrade(Throwable t) {
        if (keyringUsable) {
            keyringUsable = false;
            LOG.log(Level.WARNING,
                    "Keyring backend unavailable; cloud API tokens held in memory for this session only", t);
        }
    }

    private static final SecretStore STORE = new SecretStore(() -> keyringUsable, CloudTokens::degrade,
            new SecretStore.Warning(Bundle::CloudTokens_keychainUnavailableTitle, Bundle::CloudTokens_keychainUnavailableDetail));
}
