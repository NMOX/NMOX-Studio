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

    /** Keys are kept in memory from here on; the OS keychain is never asked. */
    public static void inMemoryOnly() {
        KvasirKeys.keyringUsable = false;
    }
}
