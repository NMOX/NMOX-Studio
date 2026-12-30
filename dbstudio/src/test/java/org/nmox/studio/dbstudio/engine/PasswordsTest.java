package org.nmox.studio.dbstudio.engine;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.nmox.studio.dbstudio.model.ConnectionSpec;
import org.nmox.studio.dbstudio.model.DbEngine;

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

    private static ConnectionSpec spec(String id) {
        return at(id, "db.example", -1, false);
    }

    private static ConnectionSpec at(String id, String host, int port, boolean tls) {
        return new ConnectionSpec(id, "shop", DbEngine.MYSQL, host, port, "", "app", "", tls);
    }

    @BeforeEach
    void forceInMemoryFallback() {
        Passwords.keyringUsable = false;
    }

    @Test
    @DisplayName("save/read round-trips a password through the in-memory fallback")
    void saveReadRoundTrip() {
        Passwords.save(HERE, spec("spec-rt"), "s3cret!".toCharArray());

        assertThat(reads(Passwords.read(HERE, spec("spec-rt")), "s3cret!")).isTrue();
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
        assertThat(Passwords.read(HERE, spec("spec-never-saved")) == null).isTrue();
    }

    @Test
    @DisplayName("delete removes the stored password; a second delete is harmless")
    void deleteRemoves() {
        Passwords.save(HERE, spec("spec-del"), "gone".toCharArray());
        Passwords.delete(HERE, "spec-del");

        assertThat(Passwords.read(HERE, spec("spec-del")) == null).isTrue();
        Passwords.delete(HERE, "spec-del"); // no-op, no throw
    }

    @Test
    @DisplayName("saving again overwrites the previous password")
    void saveOverwrites() {
        Passwords.save(HERE, spec("spec-ow"), "old".toCharArray());
        Passwords.save(HERE, spec("spec-ow"), "new".toCharArray());

        assertThat(reads(Passwords.read(HERE, spec("spec-ow")), "new")).isTrue();
        Passwords.delete(HERE, "spec-ow");
    }

    @Test
    @DisplayName("saving null is a delete")
    void saveNullDeletes() {
        Passwords.save(HERE, spec("spec-null"), "was-here".toCharArray());
        Passwords.save(HERE, spec("spec-null"), null);

        assertThat(Passwords.read(HERE, spec("spec-null")) == null).isTrue();
    }

    @Test
    @DisplayName("the store keeps its own copy: mutating caller arrays changes nothing")
    void defensiveCopies() {
        char[] mine = "keepsafe".toCharArray();
        Passwords.save(HERE, spec("spec-copy"), mine);
        java.util.Arrays.fill(mine, 'x'); // caller wipes its array, as it should

        char[] out = Passwords.read(HERE, spec("spec-copy"));
        assertThat(reads(out, "keepsafe")).isTrue();

        java.util.Arrays.fill(out, 'y'); // and mutating the returned copy...
        assertThat(reads(Passwords.read(HERE, spec("spec-copy")), "keepsafe"))
                .as("...does not corrupt the stored value")
                .isTrue();
        Passwords.delete(HERE, "spec-copy");
    }

    @Test
    @DisplayName("null spec ids are ignored, never a crash")
    void nullSpecIdSafe() {
        Passwords.save(HERE, spec(null), "x".toCharArray());
        Passwords.delete(HERE, null);
        assertThat(Passwords.read(HERE, spec(null)) == null).isTrue();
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

    @Test
    @DisplayName("a password is read for the server it was typed for: not for another host or port, nor without the encryption it had")
    void oneServer() {
        Passwords.save(HERE, at("spec-at", "DB.example", 3306, true), "made-up".toCharArray());
        try {
            assertThat(reads(Passwords.read(HERE, at("spec-at", "db.example", -1, true)), "made-up")).as("the same server").isTrue();
            assertThat(Passwords.read(HERE, at("spec-at", "db.example", 3306, false)) == null).as("in clear text").isTrue();
            assertThat(Passwords.read(HERE, at("spec-at", "db.example", 3307, true)) == null).isTrue();
            assertThat(Passwords.read(HERE, at("spec-at", "evil.example", 3306, true)) == null).isTrue();
            Passwords.edited(HERE, at("spec-at", "db.example", 3306, true), at("spec-at", "new.example", 1, false));
            assertThat(reads(Passwords.read(HERE, at("spec-at", "new.example", 1, false)), "made-up")).as("moved by hand").isTrue();
            assertThat(reads(Passwords.read(HERE, at("spec-at", "new.example", 1, true)), "made-up")).as("encrypted now").isTrue();
        } finally {
            Passwords.delete(HERE, "spec-at");
        }
    }

    @Test
    @DisplayName("a server is named in one line, with its engine's own port and TLS only where the engine keeps it")
    void serverNames() {
        assertThat(Passwords.server(at("x", " Db.example\n", 0, true))).isEqualTo("db.example:3306 (TLS)");
        assertThat(Passwords.server(new ConnectionSpec("x", "x", DbEngine.POSTGRES, null, -1, "", "", "", true))).isEqualTo(":5432");
        assertThat(Passwords.server(at("x", "müller.example", 1, false))).as("a real name in its own form").isEqualTo("xn--mller-kva.example:1");
        assertThat(Passwords.server(at("x", "db.ex\u0430mple", 1, false))).as("a Cyrillic letter is seen").startsWith("db.xn--");
        assertThat(Passwords.server(at("x", "d\u00adb.example", 1, false))).as("and one that is not").isEqualTo("d\\u00adb.example:1");
    }
}
