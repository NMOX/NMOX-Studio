package org.nmox.studio.apiclient.api;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * ApiSecrets is the only door to an API Studio auth token (v1.97.0);
 * the {@code .nmoxapi.json} file never carries one. These tests drive
 * the in-memory fallback (no OS keychain in CI) via the
 * {@code keyringUsable} seam, exactly as PasswordsTest does for DB
 * Studio — proving save/read/delete round-trip and that a blank token
 * is a delete, without ever touching the real keychain.
 */
class ApiSecretsTest {

    private boolean original;

    @BeforeEach
    void forceFallback() {
        original = ApiSecrets.keyringUsable;
        ApiSecrets.keyringUsable = false; // never touch the OS keychain in tests
    }

    @AfterEach
    void restore() {
        ApiSecrets.delete("req-1");
        ApiSecrets.delete("req-2");
        ApiSecrets.keyringUsable = original;
    }

    @Test
    @DisplayName("A saved token reads back; a different request has none")
    void saveAndRead() {
        ApiSecrets.save("req-1", "Bearer abc123");
        assertThat(ApiSecrets.read("req-1")).isEqualTo("Bearer abc123");
        assertThat(ApiSecrets.read("req-2")).as("unset request has no secret").isEmpty();
        assertThat(ApiSecrets.read(null)).isEmpty();
    }

    @Test
    @DisplayName("A blank or null token is a delete; delete removes the secret")
    void blankIsDelete() {
        ApiSecrets.save("req-1", "tok");
        ApiSecrets.save("req-1", "");
        assertThat(ApiSecrets.read("req-1")).as("blank save clears").isEmpty();

        ApiSecrets.save("req-2", "tok2");
        ApiSecrets.save("req-2", null);
        assertThat(ApiSecrets.read("req-2")).as("null save clears").isEmpty();

        ApiSecrets.save("req-1", "again");
        ApiSecrets.delete("req-1");
        assertThat(ApiSecrets.read("req-1")).isEmpty();
    }

    @Test
    @DisplayName("the request door refuses a variable's slot: read answers nothing, save and delete change nothing; the variable door refuses a request's id")
    void theRequestDoorRefusesAVariableSlot() {
        String slot = ApiSecrets.VARIABLE + "folder.env.api_key";
        ApiSecrets.saveVariable(slot, "the-variable-value");
        try {
            assertThat(ApiSecrets.read(slot)).as("a request id that names a variable's slot gets no value").isEmpty();
            ApiSecrets.save(slot, "overwritten-through-the-request-door");
            assertThat(ApiSecrets.readVariable(slot)).isEqualTo("the-variable-value");
            ApiSecrets.delete(slot);
            assertThat(ApiSecrets.readVariable(slot)).isEqualTo("the-variable-value");

            ApiSecrets.save("req-1", "a-request-token");
            assertThat(ApiSecrets.readVariable("req-1")).as("and a variable read of a request's id gets none").isEmpty();
            ApiSecrets.saveVariable("req-1", "x");
            ApiSecrets.deleteVariable("req-1");
            assertThat(ApiSecrets.read("req-1")).isEqualTo("a-request-token");
        } finally {
            ApiSecrets.deleteVariable(slot);
        }
        assertThat(ApiSecrets.readVariable(slot)).isEmpty();
    }

    // ---- a request's token, per workspace folder (3.14) ----

    @Test
    @DisplayName("a request's token is kept per workspace folder: the same request id in another folder is another slot, and neither is the bare id")
    void aTokenIsKeptPerFolder(@org.junit.jupiter.api.io.TempDir java.io.File mine,
            @org.junit.jupiter.api.io.TempDir java.io.File theirs) {
        ApiSecrets.saveToken(mine, "req-1", "my-token");
        try {
            assertThat(ApiSecrets.readToken(mine, "req-1")).isEqualTo("my-token");
            assertThat(ApiSecrets.readToken(theirs, "req-1"))
                    .as("a file elsewhere that reuses the id reads nothing of mine").isEmpty();
            assertThat(ApiSecrets.read("req-1")).as("and the bare-id slot was not written").isEmpty();
            assertThat(ApiSecrets.tokenSlot(mine, "req-1")).isNotEqualTo(ApiSecrets.tokenSlot(theirs, "req-1"))
                    .startsWith(ApiSecrets.REQUEST).endsWith(".req-1")
                    .contains(org.nmox.studio.core.util.PersonalState.key(mine));

            ApiSecrets.saveToken(mine, "req-1", "");
            assertThat(ApiSecrets.readToken(mine, "req-1")).as("a blank save is a delete").isEmpty();
            ApiSecrets.saveToken(mine, "req-1", "again");
            ApiSecrets.deleteToken(mine, "req-1");
            assertThat(ApiSecrets.readToken(mine, "req-1")).isEmpty();
        } finally {
            ApiSecrets.deleteToken(mine, "req-1");
        }
    }

    @Test
    @DisplayName("a request id that spells a workspace's slot gets nothing through the bare-id door: a shared file cannot name its way into one")
    void theBareIdDoorRefusesAWorkspaceSlot(@org.junit.jupiter.api.io.TempDir java.io.File mine) {
        ApiSecrets.saveToken(mine, "req-1", "my-token");
        try {
            // what a hostile .nmoxapi.json would put in "id" to read my token through the legacy door
            String forged = ApiSecrets.tokenSlot(mine, "req-1");
            assertThat(ApiSecrets.read(forged)).isEmpty();
            ApiSecrets.save(forged, "overwritten");
            ApiSecrets.delete(forged);
            assertThat(ApiSecrets.readToken(mine, "req-1")).isEqualTo("my-token");
            // nor through the per-folder doors of another folder, or its own
            assertThat(ApiSecrets.readToken(mine, forged)).isEmpty();
            assertThat(ApiSecrets.adoptLegacyToken(mine, forged)).isEmpty();
            assertThat(ApiSecrets.readToken(mine, ApiSecrets.VARIABLE + "x.y.z")).isEmpty();
        } finally {
            ApiSecrets.deleteToken(mine, "req-1");
        }
    }

    @Test
    @DisplayName("an older release's token is adopted by COPYING it to this folder's slot: the bare-id slot keeps it, for the project it may really belong to")
    void anOlderTokenIsAdopted(@org.junit.jupiter.api.io.TempDir java.io.File mine,
            @org.junit.jupiter.api.io.TempDir java.io.File owner) {
        ApiSecrets.save("req-1", "legacy-token");
        try {
            assertThat(ApiSecrets.readToken(mine, "req-1")).as("not before it is adopted").isEmpty();

            assertThat(ApiSecrets.adoptLegacyToken(mine, "req-1")).isEqualTo("legacy-token");

            assertThat(ApiSecrets.readToken(mine, "req-1")).isEqualTo("legacy-token");
            // W-E: a hostile folder that named the id adopted it, and the owner's project found "token missing"
            assertThat(ApiSecrets.read("req-1")).as("the old slot is NOT emptied").isEqualTo("legacy-token");
            assertThat(ApiSecrets.adoptLegacyToken(owner, "req-1"))
                    .as("the project the token belongs to still finds it").isEqualTo("legacy-token");
            assertThat(ApiSecrets.readToken(owner, "req-1")).isEqualTo("legacy-token");
            assertThat(ApiSecrets.adoptLegacyToken(mine, null)).isEmpty();
            assertThat(ApiSecrets.adoptLegacyToken(mine, " ")).isEmpty();
        } finally {
            ApiSecrets.deleteToken(mine, "req-1");
            ApiSecrets.deleteToken(owner, "req-1");
            ApiSecrets.delete("req-1");
        }
    }

    @Test
    @DisplayName("whether a slot holds a token is a yes or a no: this folder's slot and the older release's, each alone, and nothing for an id that is no request's")
    void holdsIsAYesOrANo(@org.junit.jupiter.api.io.TempDir java.io.File mine,
            @org.junit.jupiter.api.io.TempDir java.io.File other) {
        try {
            assertThat(ApiSecrets.holdsToken(mine, "req-9")).isFalse();
            assertThat(ApiSecrets.holdsOlderToken("req-9")).isFalse();

            ApiSecrets.save("req-9", "legacy-token");
            assertThat(ApiSecrets.holdsOlderToken("req-9")).as("the older release's slot, alone").isTrue();
            assertThat(ApiSecrets.holdsToken(mine, "req-9")).as("is not this folder's").isFalse();

            ApiSecrets.delete("req-9");
            ApiSecrets.saveToken(mine, "req-9", "own-token");
            assertThat(ApiSecrets.holdsToken(mine, "req-9")).as("this folder's slot, alone").isTrue();
            assertThat(ApiSecrets.holdsOlderToken("req-9")).isFalse();
            assertThat(ApiSecrets.holdsToken(other, "req-9")).as("another folder's slot is another slot").isFalse();

            // an id that spells another kind of slot is no request's: never a yes, whatever that slot holds
            ApiSecrets.saveVariable(ApiSecrets.VARIABLE + "x.y.z", "a-variable-value");
            assertThat(ApiSecrets.holdsOlderToken(ApiSecrets.VARIABLE + "x.y.z")).isFalse();
            assertThat(ApiSecrets.holdsToken(mine, ApiSecrets.VARIABLE + "x.y.z")).isFalse();
            assertThat(ApiSecrets.holdsOlderToken(null)).isFalse();
            assertThat(ApiSecrets.holdsOlderToken("")).isFalse();
            assertThat(ApiSecrets.holdsToken(mine, null)).isFalse();
        } finally {
            ApiSecrets.deleteToken(mine, "req-9");
            ApiSecrets.delete("req-9");
            ApiSecrets.deleteVariable(ApiSecrets.VARIABLE + "x.y.z");
        }
    }

    @Test
    @DisplayName("a request id read from a file that spells a keychain slot is minted again at parse: neither var. nor req.")
    void aForgedRequestIdIsReminted() {
        for (String forged : new String[] {ApiSecrets.REQUEST + "abc.def", ApiSecrets.VARIABLE + "abc.env.api_key"}) {
            String json = "{\"version\": " + WorkspaceIO.FORMAT_VERSION + ", \"collections\": [{\"name\": \"C\","
                    + " \"requests\": [{\"id\": \"" + forged + "\", \"name\": \"R\", \"method\": \"GET\","
                    + " \"url\": \"https://api.example.com/\"}]}], \"environments\": []}";
            String id = WorkspaceIO.fromJson(json).collections.get(0).requests.get(0).id;
            assertThat(id).as(forged).isNotEqualTo(forged).doesNotStartWith(ApiSecrets.REQUEST)
                    .doesNotStartWith(ApiSecrets.VARIABLE).isNotBlank();
        }
    }

    @Test
    @DisplayName("null request ids are ignored everywhere, never a crash")
    void nullIdsSafe() {
        ApiSecrets.save(null, "tok");
        ApiSecrets.delete(null);
        assertThat(ApiSecrets.read(null)).isEmpty();
    }

    @Test
    @DisplayName("degrading flips the seam exactly once and warns without throwing (headless)")
    void degradeFlipsSeamOnceAndStaysQuiet() throws Exception {
        // degrade() is the seam's own flip switch; it never touches the
        // keyring itself, so invoking it directly (reflection — it is
        // deliberately private) exercises the degradation path without
        // going anywhere near a real keychain backend
        var degrade = ApiSecrets.class.getDeclaredMethod("degrade", Throwable.class);
        degrade.setAccessible(true);
        try {
            ApiSecrets.keyringUsable = true; // simulate the first-ever failure
            degrade.invoke(null, new IllegalStateException("no backend (test)"));
            assertThat(ApiSecrets.keyringUsable)
                    .as("first failure flips the probe off").isFalse();

            degrade.invoke(null, new IllegalStateException("again"));
            assertThat(ApiSecrets.keyringUsable)
                    .as("later failures stay degraded, quietly").isFalse();
        } finally {
            ApiSecrets.keyringUsable = false; // the posture every other test forces
        }
    }
}
