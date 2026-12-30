package org.nmox.studio.dbstudio.engine;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The in-memory fallback path of {@link Passwords} — the mode this
 * headless test run would land in anyway when no keyring backend
 * exists. The seam ({@code keyringUsable=false}) makes that
 * deterministic instead of environment-dependent, so these tests never
 * touch (or need) the OS keychain.
 */
class PasswordsTest {

    private static final java.io.File HERE = new java.io.File("a-project");

    @BeforeEach
    void forceInMemoryFallback() {
        Passwords.keyringUsable = false;
    }

    @Test
    @DisplayName("save/read round-trips a password through the in-memory fallback")
    void saveReadRoundTrip() {
        Passwords.save(HERE, "spec-rt", "s3cret!".toCharArray());

        assertThat(reads(Passwords.read(HERE, "spec-rt"), "s3cret!")).isTrue();
        Passwords.delete(HERE, "spec-rt");
    }

    /**
     * Whether the password read is the one expected, as a boolean. No
     * assertion in this class is handed what {@code read} returned: a
     * failing {@code isEqualTo} or {@code isNull} prints its actual value,
     * and the day the seam above stops holding that is a real password.
     */
    private static boolean reads(char[] read, String expected) {
        return read != null && java.util.Arrays.equals(read, expected.toCharArray());
    }

    @Test
    @DisplayName("read returns null for a spec that never saved a password")
    void readUnknownIsNull() {
        assertThat(Passwords.read(HERE, "spec-never-saved") == null).isTrue();
    }

    @Test
    @DisplayName("delete removes the stored password; a second delete is harmless")
    void deleteRemoves() {
        Passwords.save(HERE, "spec-del", "gone".toCharArray());
        Passwords.delete(HERE, "spec-del");

        assertThat(Passwords.read(HERE, "spec-del") == null).isTrue();
        Passwords.delete(HERE, "spec-del"); // no-op, no throw
    }

    @Test
    @DisplayName("saving again overwrites the previous password")
    void saveOverwrites() {
        Passwords.save(HERE, "spec-ow", "old".toCharArray());
        Passwords.save(HERE, "spec-ow", "new".toCharArray());

        assertThat(reads(Passwords.read(HERE, "spec-ow"), "new")).isTrue();
        Passwords.delete(HERE, "spec-ow");
    }

    @Test
    @DisplayName("saving null is a delete")
    void saveNullDeletes() {
        Passwords.save(HERE, "spec-null", "was-here".toCharArray());
        Passwords.save(HERE, "spec-null", null);

        assertThat(Passwords.read(HERE, "spec-null") == null).isTrue();
    }

    @Test
    @DisplayName("the store keeps its own copy: mutating caller arrays changes nothing")
    void defensiveCopies() {
        char[] mine = "keepsafe".toCharArray();
        Passwords.save(HERE, "spec-copy", mine);
        java.util.Arrays.fill(mine, 'x'); // caller wipes its array, as it should

        char[] out = Passwords.read(HERE, "spec-copy");
        assertThat(reads(out, "keepsafe")).isTrue();

        java.util.Arrays.fill(out, 'y'); // and mutating the returned copy...
        assertThat(reads(Passwords.read(HERE, "spec-copy"), "keepsafe"))
                .as("...does not corrupt the stored value")
                .isTrue();
        Passwords.delete(HERE, "spec-copy");
    }

    @Test
    @DisplayName("null spec ids are ignored, never a crash")
    void nullSpecIdSafe() {
        Passwords.save(HERE, null, "x".toCharArray());
        Passwords.delete(HERE, null);
        assertThat(Passwords.read(HERE, null) == null).isTrue();
    }

    @Test
    @DisplayName("degrading flips the seam exactly once and warns without throwing (headless)")
    void degradeFlipsSeamOnceAndStaysQuiet() throws Exception {
        // degrade() is the seam's own flip switch; it never touches the
        // keyring itself, so invoking it directly (reflection — it is
        // deliberately private) exercises the degradation path without
        // going anywhere near a real keychain backend
        var degrade = Passwords.class.getDeclaredMethod("degrade", Throwable.class);
        degrade.setAccessible(true);
        try {
            Passwords.keyringUsable = true; // simulate the first-ever failure
            degrade.invoke(null, new IllegalStateException("no backend (test)"));
            assertThat(Passwords.keyringUsable)
                    .as("first failure flips the probe off").isFalse();

            degrade.invoke(null, new IllegalStateException("again"));
            assertThat(Passwords.keyringUsable)
                    .as("later failures stay degraded, quietly").isFalse();
        } finally {
            Passwords.keyringUsable = false; // the posture every other test forces
        }
    }
}
