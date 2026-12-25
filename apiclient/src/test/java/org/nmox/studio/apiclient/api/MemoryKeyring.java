package org.nmox.studio.apiclient.api;

/**
 * The one way a test outside this package keeps {@link ApiSecrets} off the
 * OS keychain: it forces the in-memory fallback through the package-private
 * {@code keyringUsable} seam, exactly as {@code ApiSecretsTest} does for
 * itself. A test that stores a secret variable calls {@link #force} first
 * and {@link #restore} last; nothing it writes outlives the JVM.
 */
public final class MemoryKeyring {

    private MemoryKeyring() {
    }

    /** Forces the in-memory store; returns what the seam was, for {@link #restore}. */
    public static boolean force() {
        boolean was = ApiSecrets.keyringUsable;
        ApiSecrets.keyringUsable = false;
        return was;
    }

    public static void restore(boolean was) {
        ApiSecrets.keyringUsable = was;
    }
}
