package org.nmox.studio.web3.io;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The in-memory fallback path of {@link RpcSecrets} — the mode this
 * headless test run would land in anyway when no keyring backend
 * exists. The seam ({@code keyringUsable=false}) makes that
 * deterministic instead of environment-dependent, so these tests never
 * touch (or need) the OS keychain. The Passwords idiom, verbatim.
 */
class RpcSecretsTest {

    private static final java.io.File HERE = new java.io.File("a-project");

    @BeforeEach
    void forceInMemoryFallback() {
        RpcSecrets.keyringUsable = false;
    }

    @Test
    @DisplayName("save/read round-trips a secret URL through the in-memory fallback")
    void saveReadRoundTrip() {
        RpcSecrets.save(HERE, "net-rt", "https://x.io/v3/KEY".toCharArray());

        assertThat(reads(RpcSecrets.read(HERE, "net-rt"), "https://x.io/v3/KEY")).isTrue();
        RpcSecrets.delete(HERE, "net-rt");
    }

    /**
     * Whether the secret read is the one expected, as a boolean. No
     * assertion in this class is handed what {@code read} returned: a
     * failing {@code isEqualTo} or {@code isNull} prints its actual value,
     * and the day the seam above stops holding that is a real RPC key.
     */
    private static boolean reads(char[] read, String expected) {
        return read != null && java.util.Arrays.equals(read, expected.toCharArray());
    }

    @Test
    @DisplayName("read returns null for a network that never saved a URL")
    void readUnknownIsNull() {
        assertThat(RpcSecrets.read(HERE, "net-never-saved") == null).isTrue();
    }

    @Test
    @DisplayName("delete removes the stored URL; a second delete is harmless")
    void deleteRemoves() {
        RpcSecrets.save(HERE, "net-del", "gone".toCharArray());
        RpcSecrets.delete(HERE, "net-del");

        assertThat(RpcSecrets.read(HERE, "net-del") == null).isTrue();
        RpcSecrets.delete(HERE, "net-del"); // no-op, no throw
    }

    @Test
    @DisplayName("saving again overwrites the previous URL")
    void saveOverwrites() {
        RpcSecrets.save(HERE, "net-ow", "old".toCharArray());
        RpcSecrets.save(HERE, "net-ow", "new".toCharArray());

        assertThat(reads(RpcSecrets.read(HERE, "net-ow"), "new")).isTrue();
        RpcSecrets.delete(HERE, "net-ow");
    }

    @Test
    @DisplayName("saving null is a delete")
    void saveNullDeletes() {
        RpcSecrets.save(HERE, "net-null", "was-here".toCharArray());
        RpcSecrets.save(HERE, "net-null", null);

        assertThat(RpcSecrets.read(HERE, "net-null") == null).isTrue();
    }

    @Test
    @DisplayName("the store keeps its own copy: mutating caller arrays changes nothing")
    void defensiveCopies() {
        char[] mine = "keepsafe".toCharArray();
        RpcSecrets.save(HERE, "net-copy", mine);
        java.util.Arrays.fill(mine, 'x'); // caller wipes its array, as it should

        char[] out = RpcSecrets.read(HERE, "net-copy");
        assertThat(reads(out, "keepsafe")).isTrue();

        java.util.Arrays.fill(out, 'y'); // and mutating the returned copy...
        assertThat(reads(RpcSecrets.read(HERE, "net-copy"), "keepsafe"))
                .as("...does not corrupt the stored value")
                .isTrue();
        RpcSecrets.delete(HERE, "net-copy");
    }

    @Test
    @DisplayName("null network ids are ignored, never a crash")
    void nullIdSafe() {
        RpcSecrets.save(HERE, null, "x".toCharArray());
        RpcSecrets.delete(HERE, null);
        assertThat(RpcSecrets.read(HERE, null) == null).isTrue();
    }

    @Test
    @DisplayName("degrading flips the seam exactly once and warns without throwing (headless)")
    void degradeFlipsSeamOnceAndStaysQuiet() throws Exception {
        // degrade() is the seam's own flip switch; it never touches the
        // keyring itself, so invoking it directly (reflection — it is
        // deliberately private) exercises the degradation path without
        // going anywhere near a real keychain backend
        var degrade = RpcSecrets.class.getDeclaredMethod("degrade", Throwable.class);
        degrade.setAccessible(true);
        try {
            RpcSecrets.keyringUsable = true; // simulate the first-ever failure
            degrade.invoke(null, new IllegalStateException("no backend (test)"));
            assertThat(RpcSecrets.keyringUsable)
                    .as("first failure flips the probe off").isFalse();

            degrade.invoke(null, new IllegalStateException("again"));
            assertThat(RpcSecrets.keyringUsable)
                    .as("later failures stay degraded, quietly").isFalse();
        } finally {
            RpcSecrets.keyringUsable = false; // the posture every other test forces
        }
    }
}
