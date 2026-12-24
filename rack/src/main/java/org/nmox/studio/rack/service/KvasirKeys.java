package org.nmox.studio.rack.service;

import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.logging.Level;
import java.util.logging.Logger;
import org.netbeans.api.keyring.Keyring;
import org.nmox.studio.rack.engine.KvasirLocal;
import org.nmox.studio.rack.engine.KvasirProvider;

/**
 * Where the KVASIR API keys actually live: the OS keychain, via the
 * platform {@link Keyring}, one entry per provider ({@code
 * "nmox.kvasir.apikey"} for Anthropic — the original name —
 * {@code "nmox.kvasir.openai.apikey"}, {@code "nmox.kvasir.google.apikey"}).
 * No preference and no workspace file ever carries a key — this class
 * and each provider's environment variables ({@code ANTHROPIC_API_KEY} /
 * {@code CLAUDE_API_KEY}, {@code OPENAI_API_KEY} / {@code CHATGPT_API_KEY}, {@code GEMINI_API_KEY} /
 * {@code GOOGLE_API_KEY}) are the only doors (the
 * {@code RpcSecrets}/{@code Passwords} idiom, verbatim).
 *
 * <p>The user's own model server ({@link KvasirProvider#LOCAL},
 * {@code "nmox.kvasir.local.apikey"}) has an OPTIONAL key and no
 * environment variable. Its key is bound to the scheme, host and port it was
 * saved for ({@link KvasirLocal#keyHost()}): {@link #read} answers null for
 * any other address, so a key typed for one server never follows a changed
 * address to another.
 *
 * <p>The no-argument methods act on the {@link KvasirProvider#configured()
 * configured provider}, which is what every engine's {@code keySource}
 * seam wants: the key for whoever is answering right now. Keys never
 * cross providers — an OpenAI key is never offered to Google's API.
 *
 * <p><b>Honest fallback:</b> when no keyring backend is reachable
 * (headless test runs, a platform without a provider, a broken keychain),
 * every {@code Keyring} call is caught — any {@code Throwable}, because a
 * missing backend can surface as errors as well as exceptions — and the
 * key is held in an in-memory, process-lifetime slot instead. It is never
 * silently written to disk. Tests force the fallback directly so they
 * never need the OS keychain.
 *
 * <p>All methods are thread-safe and callable from any thread except the
 * EDT (the keyring may block on OS calls).
 */
@org.openide.util.NbBundle.Messages({
    "KvasirKeys_keychainUnavailable=Keychain unavailable",
    "KvasirKeys_keyNotSaved=The KVASIR API key will not be saved this session."
})
public final class KvasirKeys {

    private static final Logger LOG = Logger.getLogger(KvasirKeys.class.getName());
    /** The Anthropic entry — the name every key had before v2.96.0's providers. */
    private static final String KEY = "nmox.kvasir.apikey";
    /**
     * The key's name before the v2.95.0 rename (ORACLE → KVASIR). Read as
     * a fallback and moved under {@link #KEY} on first use, so a key a
     * user stored under the old name is never silently lost. Anthropic
     * only: the other providers never had an ORACLE-era entry.
     */
    static final String LEGACY_KEY = "nmox.oracle.apikey";

    /**
     * The environment reader. Package-private and swappable so key-gating
     * tests exercise the env path hermetically, without touching (or
     * needing) the process environment — the {@code keyringUsable} seam
     * idiom, applied to {@code getenv}.
     */
    static java.util.function.Function<String, String> env = System::getenv;

    /** Process-lifetime fallback, used only when the keyring fails. */
    private static final ConcurrentMap<String, char[]> MEMORY = new ConcurrentHashMap<>();

    /**
     * Flipped to false the first time the keyring throws, so a broken
     * backend is probed once, not on every call. Package-private as a test
     * seam: KvasirKeysTest forces the fallback path with it.
     */
    static volatile boolean keyringUsable = true;

    private KvasirKeys() {
    }

    // ---- the configured provider (what every engine's keySource wants) ----

    /** Stores the configured provider's key. A null or empty value is a {@link #delete()}. */
    public static void save(char[] apiKey) {
        save(KvasirProvider.configured(), apiKey);
    }

    /**
     * The configured provider's key: its keychain entry (or in-memory
     * fallback) if one was stored, else its environment variables in
     * order, else null. The returned array is the caller's copy — wipe it
     * after use.
     */
    public static char[] read() {
        return read(KvasirProvider.configured());
    }

    /** True when the configured provider has a key from any source. */
    public static boolean hasKey() {
        return hasKey(KvasirProvider.configured());
    }

    /** Removes the configured provider's stored key, if any. Env fallbacks are untouched. */
    public static void delete() {
        delete(KvasirProvider.configured());
    }

    // ---- per provider ------------------------------------------------------

    /** Stores one provider's key. A null or empty value deletes it. */
    public static void save(KvasirProvider provider, char[] apiKey) {
        if (provider == KvasirProvider.LOCAL) {
            saveLocalFor(KvasirLocal.scope(), apiKey);
            return;
        }
        synchronized (LOCK) {
            if (apiKey == null || apiKey.length == 0) {
                delete(provider);
                return;
            }
            char[] sendable = sendable(apiKey);
            if (sendable == null) {
                return;
            }
            store(provider, sendable);
        }
    }

    /**
     * Stores the user's own model server's key FOR ONE server (scheme,
     * host and port, {@link org.nmox.studio.rack.engine.KvasirEndpoint#scope()}),
     * the one the person was looking at when they pressed OK: the caller
     * captures it then and hands it over, because this runs later, off the
     * paint thread, and the stored address may have moved on by then.
     *
     * <p>In this order, under the one lock every read takes: the old
     * binding is REMOVED, the key is written, and only then is it bound to
     * the new server. A write that fails half-way leaves a key bound to
     * nobody (it is sent nowhere), never the old server's key bound to the
     * new server. With no server to bind it to, nothing is kept: a key that
     * belongs to nowhere could only ever be sent somewhere it was not typed
     * for.
     */
    public static void saveLocalFor(String scope, char[] apiKey) {
        synchronized (LOCK) {
            if (apiKey == null || apiKey.length == 0) {
                delete(KvasirProvider.LOCAL);
                return;
            }
            char[] sendable = sendable(apiKey);
            // a server is named WITH its scheme: a bare host:port binds
            // nothing, or the key would go to either scheme of it
            if (scope == null || !scope.contains("://") || sendable == null) {
                return;
            }
            KvasirLocal.bindKeyTo("");
            store(KvasirProvider.LOCAL, sendable);
            KvasirLocal.bindKeyTo(scope);
        }
    }

    /**
     * The key as it is kept: trimmed. Null for one no HTTP header can carry
     * ({@link KvasirLocal#keyRefusal}); the KEY… dialog says so before OK,
     * and such a key is not stored, because it could never be sent.
     */
    private static char[] sendable(char[] apiKey) {
        String trimmed = KvasirLocal.sendableKey(apiKey);
        return trimmed == null || trimmed.isEmpty() ? null : trimmed.toCharArray();
    }

    private static void store(KvasirProvider provider, char[] key) {
        String name = provider.keyringName();
        if (keyringUsable) {
            try {
                Keyring.save(name, key.clone(), description(provider));
                MEMORY.remove(name);
                return;
            } catch (Throwable t) {
                degrade(t);
            }
        }
        MEMORY.put(name, key.clone());
    }

    /**
     * One lock for every save, read and delete. The own-model key is two
     * things kept in two places (the key in the keychain, the server it
     * belongs to in a preference), and a read between a save's two writes
     * would pair one server's key with the other server's name.
     */
    private static final Object LOCK = new Object();

    /**
     * One provider's key: the keychain (or in-memory fallback) if one was
     * stored, else that provider's environment variables in order, else
     * null. Never another provider's key. The returned array is the
     * caller's copy — wipe it after use.
     */
    public static char[] read(KvasirProvider provider) {
        if (provider == KvasirProvider.LOCAL) {
            return readLocalFor(KvasirLocal.scope());
        }
        synchronized (LOCK) {
            return readStored(provider);
        }
    }

    /**
     * The user's own model server's key, but only for the server it was
     * saved for, named as scheme, host and port
     * ({@code https://localhost:8443}): null for any other, the same host
     * and port under the other scheme included, WITHOUT asking the keychain
     * (so a changed address neither sends the old server's key to the new
     * one nor raises an unlock prompt for a key that will not be used).
     * Test Connection asks with the address as typed; a send asks with the
     * address as stored.
     */
    public static char[] readLocalFor(String scope) {
        synchronized (LOCK) {
            if (!KvasirLocal.keyIsFor(scope)) {
                return null;
            }
            return readStored(KvasirProvider.LOCAL);
        }
    }

    private static char[] readStored(KvasirProvider provider) {
        String name = provider.keyringName();
        boolean legacyEligible = provider == KvasirProvider.ANTHROPIC;
        if (keyringUsable) {
            try {
                char[] fromKeyring = Keyring.read(name);
                if (fromKeyring != null && fromKeyring.length > 0) {
                    return fromKeyring;
                }
                if (legacyEligible) {
                    char[] legacy = Keyring.read(LEGACY_KEY);
                    if (legacy != null && legacy.length > 0) {
                        // migrate once: the new name owns it from now on
                        Keyring.save(KEY, legacy.clone(), description(provider));
                        Keyring.delete(LEGACY_KEY);
                        return legacy;
                    }
                }
            } catch (Throwable t) {
                degrade(t);
            }
        }
        char[] fromMemory = MEMORY.get(name);
        if (fromMemory != null && fromMemory.length > 0) {
            return fromMemory.clone();
        }
        if (legacyEligible) {
            char[] legacyMemory = MEMORY.remove(LEGACY_KEY);
            if (legacyMemory != null && legacyMemory.length > 0) {
                MEMORY.put(KEY, legacyMemory);
                return legacyMemory.clone();
            }
        }
        // Env fallbacks, first non-blank wins. The value is never logged or
        // echoed — the redaction rule covers env-sourced keys too.
        for (String var : provider.envVars()) {
            String value = env.apply(var);
            if (value != null && !value.isBlank()) {
                return value.toCharArray();
            }
        }
        return null;
    }

    /** True when a key is available for the provider from any source. */
    public static boolean hasKey(KvasirProvider provider) {
        char[] k = read(provider);
        if (k == null) {
            return false;
        }
        java.util.Arrays.fill(k, '\0');
        return true;
    }

    /** Removes one provider's stored key, if any. Its env fallbacks are untouched. */
    public static void delete(KvasirProvider provider) {
        synchronized (LOCK) {
            deleteLocked(provider);
        }
    }

    private static void deleteLocked(KvasirProvider provider) {
        if (provider == KvasirProvider.LOCAL) {
            KvasirLocal.bindKeyTo("");
        }
        String name = provider.keyringName();
        boolean legacyEligible = provider == KvasirProvider.ANTHROPIC;
        if (keyringUsable) {
            try {
                Keyring.delete(name);
                if (legacyEligible) {
                    Keyring.delete(LEGACY_KEY);
                }
            } catch (Throwable t) {
                degrade(t);
            }
        }
        char[] stale = MEMORY.remove(name);
        if (stale != null) {
            java.util.Arrays.fill(stale, '\0');
        }
        if (legacyEligible) {
            char[] staleLegacy = MEMORY.remove(LEGACY_KEY);
            if (staleLegacy != null) {
                java.util.Arrays.fill(staleLegacy, '\0');
            }
        }
    }

    private static String description(KvasirProvider provider) {
        // the keychain's own list is not translated with the app: one fixed
        // name per entry, so the entry reads the same after a language switch
        return "NMOX Studio KVASIR — " + (provider == KvasirProvider.LOCAL
                ? "own model server" : provider.vendor()) + " API key";
    }

    /** Test seam: a key stored under the pre-rename name, in the in-memory fallback. */
    static void seedLegacyForTest(char[] apiKey) {
        MEMORY.put(LEGACY_KEY, apiKey.clone());
    }

    /** Test seam: whether the in-memory fallback still holds the pre-rename entry. */
    static boolean legacyPresentForTest() {
        return MEMORY.containsKey(LEGACY_KEY);
    }

    /** Test seam: every provider's stored key forgotten. */
    static void deleteAllForTest() {
        for (KvasirProvider p : KvasirProvider.values()) {
            delete(p);
        }
    }

    private static void degrade(Throwable t) {
        if (keyringUsable) {
            keyringUsable = false;
            LOG.log(Level.WARNING,
                    "Keyring backend unavailable; KVASIR API key held in memory for this session only", t);
        }
        warnOnce();
    }

    /** One session-scoped balloon: silent degradation loses the key silently. */
    private static final AtomicBoolean WARNED = new AtomicBoolean();

    private static void warnOnce() {
        if (!WARNED.compareAndSet(false, true)) {
            return;
        }
        try {
            org.openide.awt.NotificationDisplayer.getDefault().notify(
                    Bundle.KvasirKeys_keychainUnavailable(),
                    javax.swing.UIManager.getIcon("OptionPane.warningIcon"),
                    Bundle.KvasirKeys_keyNotSaved(), null);
        } catch (RuntimeException | LinkageError ignored) {
            // notifications unavailable (tests, stripped platform)
        }
    }
}
