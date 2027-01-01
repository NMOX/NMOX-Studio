package org.nmox.studio.apiclient.api;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import org.netbeans.spi.keyring.KeyringProvider;

/**
 * The keyring provider this module's tests run on, registered in the test
 * classpath's {@code META-INF/services} so the PLATFORM's own {@code
 * org.netbeans.api.keyring.Keyring} finds it the way it finds the macOS
 * keychain in the app. It keeps everything in this JVM's memory and writes
 * down each call, so a test can hold the real call shape ({@code
 * Keyring.save(key, chars, description)}, {@code read}, {@code delete})
 * with a secret variable's slot, which no test did while every one of them
 * forced {@code ApiSecrets.keyringUsable} off.
 *
 * <p>No test in this module can reach an OS keychain: the platform's native
 * providers are not on the test classpath, and this is the only provider
 * that is. ({@code Keyring} caches the provider it chose for the life of
 * the JVM, which is why this is a registration and not a per-test swap.)
 */
public final class RecordingKeyring implements KeyringProvider {

    /** One call as the platform made it. A value is never part of it. */
    public record Call(String kind, String key, String description) {
    }

    private static final Map<String, char[]> STORE = new ConcurrentHashMap<>();
    private static final List<Call> CALLS = new ArrayList<>();
    private static final String SETTLE = "nmox.test.settle";

    /** A keychain that takes a save and keeps nothing: a denied prompt, a locked or broken store. */
    public static volatile boolean dropSaves;
    /** Run before a read of anything but the drain key answers, with its key: a keychain that is slow, or waiting on its prompt. */
    public static volatile java.util.function.Consumer<String> beforeRead;
    /** The keys a read answers nothing for though something is stored: a prompt the person denied, a locked keychain. */
    public static volatile java.util.function.Predicate<String> denies;
    /** A keychain that takes a delete and removes nothing. */
    public static volatile boolean dropDeletes;

    /**
     * Waits until every call made so far has reached the provider. The
     * platform's {@code Keyring.save} and {@code delete} only queue their
     * work on a private lane and return; {@code read} waits on that lane,
     * so one read of a key nothing uses is the drain.
     */
    public static void settle() {
        org.netbeans.api.keyring.Keyring.read(SETTLE);
    }

    /** The calls since the last {@link #reset} or {@link #forgetCalls}, oldest first, settled. */
    public static List<Call> calls() {
        settle();
        synchronized (CALLS) {
            return new ArrayList<>(CALLS);
        }
    }

    /** The calls that have REACHED the provider at this instant: no settling first. */
    public static List<Call> callsNow() {
        synchronized (CALLS) {
            return new ArrayList<>(CALLS);
        }
    }

    /** What is stored under a key, or null, settled. */
    public static String stored(String key) {
        settle();
        char[] value = STORE.get(key);
        return value == null ? null : new String(value);
    }

    /** Forgets the calls and keeps what is stored. */
    public static void forgetCalls() {
        settle();
        synchronized (CALLS) {
            CALLS.clear();
        }
    }

    public static void reset() {
        settle();
        dropSaves = false;
        dropDeletes = false;
        beforeRead = null;
        denies = null;
        STORE.clear();
        try { // what another test removed under the same name: a save would read it back
            org.openide.util.NbPreferences.root().node("nmox/secrets/removed").clear();
        } catch (java.util.prefs.BackingStoreException ex) {
            throw new AssertionError(ex);
        }
        synchronized (CALLS) {
            CALLS.clear();
        }
    }

    private static void note(String kind, String key, String description) {
        if (SETTLE.equals(key)) {
            return;
        }
        synchronized (CALLS) {
            CALLS.add(new Call(kind, key, description));
        }
    }

    @Override
    public boolean enabled() {
        return true;
    }

    @Override
    public char[] read(String key) {
        if (key.equals("nmox.nothing")) {
            return null; // SecretStore looks once whether there is a keychain: no entry of anybody's
        }
        note("read", key, null);
        java.util.function.Consumer<String> first = beforeRead;
        if (first != null && !SETTLE.equals(key)) {
            first.accept(key);
        }
        java.util.function.Predicate<String> denied = denies;
        if (denied != null && denied.test(key)) {
            return null;
        }
        char[] value = STORE.get(key);
        return value == null ? null : value.clone();
    }

    @Override
    public void save(String key, char[] password, String description) {
        note("save", key, description);
        if (!dropSaves) {
            // a copy: the platform zero-fills the array it was handed as soon as this returns
            STORE.put(key, password.clone());
        }
    }

    @Override
    public void delete(String key) {
        note("delete", key, null);
        if (!dropDeletes) {
            STORE.remove(key);
        }
    }
}
