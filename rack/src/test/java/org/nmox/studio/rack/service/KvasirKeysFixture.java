package org.nmox.studio.rack.service;

/**
 * A hand on KVASIR's key store for the tests of OTHER packages (the
 * device): the seam that keeps a test off the operating system's keychain
 * is package-private on purpose, and this is the one door a test outside
 * the service package uses for it.
 */
public final class KvasirKeysFixture {

    private KvasirKeysFixture() {
    }

    /**
     * Whether a key that was read is the one a test saved, as a BOOLEAN.
     * A test never hands what a key accessor returned to
     * {@code assertThat(...).isEqualTo(...)}: a failing comparison prints
     * the actual value, and an accessor that falls back to the keychain or
     * the environment can return a real key (measured 2026-12-23, twice).
     */
    public static boolean holds(char[] read, String expected) {
        return read != null && java.util.Arrays.equals(read, expected.toCharArray());
    }

    /** Keys are kept in memory from here on; the OS keychain is never asked. */
    public static void inMemoryOnly() {
        KvasirKeys.keyringUsable = false;
    }
}
