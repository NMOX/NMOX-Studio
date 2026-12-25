package org.nmox.studio.apiclient.api;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.nmox.studio.apiclient.model.ApiModel.Environment;
import org.nmox.studio.apiclient.model.ApiModel.Workspace;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * An import's credential-named variables: stored as secrets, and the
 * never-overwrite rule applied to a secret, whose value cannot even be
 * compared. {@link ImportMergeTest} holds the plain rules; these are the
 * same rules where one side of the comparison is in a keychain.
 */
class ImportMergeSecretsTest {

    private static Workspace starter() {
        return Workspace.starter("My API", "Health check", "Local");
    }

    private static Map<String, String> vars(String... kv) {
        Map<String, String> m = new LinkedHashMap<>();
        for (int i = 0; i < kv.length; i += 2) {
            m.put(kv[i], kv[i + 1]);
        }
        return m;
    }

    @Test
    @DisplayName("a flagged name is imported AS a secret: its value goes to the caller for the keychain, never into the model")
    void flaggedNamesBecomeSecrets() {
        Workspace w = starter();
        ImportMerge.Outcome got = ImportMerge.variables(w, "Pet API",
                vars("version", "v2", "api_key", "k-123", "client_secret", "c-456"));

        Environment local = w.active();
        assertThat(local.name).as("nothing disputed: they join the active environment").isEqualTo("Local");
        assertThat(local.variables).containsEntry("version", "v2")
                .doesNotContainKey("api_key").doesNotContainKey("client_secret");
        assertThat(local.variables.values()).doesNotContain("k-123", "c-456");
        assertThat(local.secrets).containsExactly("api_key", "client_secret");
        assertThat(got.secretValues()).containsExactly(
                Map.entry("api_key", "k-123"), Map.entry("client_secret", "c-456"));
        assertThat(got.added()).as("a secret is a variable the import added").isEqualTo(3);
        assertThat(got.notes()).containsExactly("Stored as secret variables: api_key, client_secret."
                + " Their values are in this machine's keychain, not in .nmoxapi.json."
                + " The file records the names only: each teammate sets their own in Variables…");
    }

    @Test
    @DisplayName("a name the source marks secret is one whatever it is called; an ordinary name is not")
    void sourceMarkedNamesBecomeSecrets() {
        Workspace w = new Workspace();
        ImportMerge.Outcome got = ImportMerge.environment(w, "Prod",
                vars("region", "eu-1", "host", "https://api.example.com"), Set.of("region"));
        assertThat(got.target().secrets).containsExactly("region");
        assertThat(got.target().variables).containsOnlyKeys("host");
        assertThat(ImportMerge.secret("host", Set.of("region"))).isFalse();
        assertThat(ImportMerge.secret("region", Set.of("region"))).isTrue();
        assertThat(ImportMerge.secret("api_key", null)).isTrue();
    }

    @Test
    @DisplayName("an existing secret is NOT overwritten by a re-import, and the report says the imported value was not used")
    void anExistingSecretIsNeverOverwritten() {
        Workspace w = new Workspace();
        ImportMerge.environment(w, "Staging", vars("host", "https://staging.example.com", "api_key", "first"));

        ImportMerge.Outcome again = ImportMerge.environment(w, "Staging",
                vars("host", "https://staging.example.com", "api_key", "second", "region", "eu"));

        assertThat(again.secretValues()).as("nothing is handed to the keychain for a name that had a secret")
                .isEmpty();
        assertThat(again.target().secrets).containsExactly("api_key");
        assertThat(again.added()).isEqualTo(1);
        assertThat(again.notes()).containsExactly("Environment \"Staging\" already had these secret variables,"
                + " and they were not overwritten: api_key. The imported values for those names were NOT used.");
    }

    @Test
    @DisplayName("a collection whose api_key the ACTIVE environment already keeps as a secret gets its own environment")
    void aSecretOfTheSameNameIsADispute() {
        // the old key must not be sent to the new collection's host, and
        // a secret's value cannot be compared to see whether it is the same
        Workspace w = starter();
        w.active().secrets.add("api_key");

        ImportMerge.Outcome got = ImportMerge.variables(w, "Pet API",
                vars("api_key", "pets-key", "version", "v2"));

        assertThat(w.environments).extracting(e -> e.name).containsExactly("Local", "Pet API");
        assertThat(w.activeEnvironment).isEqualTo("Pet API");
        assertThat(w.environments.get(0).secrets).as("Local was not changed").containsExactly("api_key");
        assertThat(w.environments.get(0).variables).doesNotContainKey("version");
        assertThat(got.target().name).isEqualTo("Pet API");
        assertThat(got.target().secrets).containsExactly("api_key");
        assertThat(got.secretValues()).containsExactly(Map.entry("api_key", "pets-key"));
        assertThat(got.environmentsChanged()).isTrue();
        assertThat(got.notes().get(0)).isEqualTo("\"Local\" already has secret variables of these names,"
                + " and a secret's value cannot be compared: api_key. So the imported variables went into"
                + " their own environment, \"Pet API\", now selected; \"Local\" was not changed.");
        assertThat(got.notes().get(1)).startsWith("Stored as secret variables: api_key.");
    }

    @Test
    @DisplayName("an existing PLAIN variable of a flagged name stays plain and keeps its value: an import moves nothing")
    void anExistingPlainCredentialStaysPlain() {
        Workspace w = new Workspace();
        Environment e = new Environment();
        e.name = "Pet API";
        e.variables.put("api_key", "typed-by-hand");
        w.environments.add(e);
        w.activeEnvironment = "Pet API";

        ImportMerge.Outcome got = ImportMerge.variables(w, "Pet API", vars("api_key", "imported"));

        assertThat(e.variables).containsEntry("api_key", "typed-by-hand");
        assertThat(e.secrets).isEmpty();
        assertThat(got.secretValues()).isEmpty();
        assertThat(got.notes()).containsExactly("Environment \"Pet API\" kept the values it already had for:"
                + " api_key. The imported values for those names were NOT used.");
    }

    @Test
    @DisplayName("a flagged name that arrives with no value is a secret with nothing to store, and the report says to set it")
    void aSecretWithNoValueIsSaid() {
        Workspace w = new Workspace();
        ImportMerge.Outcome got = ImportMerge.environment(w, "Prod", vars("api_key", "", "token", "t"));
        assertThat(got.target().secrets).containsExactly("api_key", "token");
        assertThat(got.secretValues()).containsOnlyKeys("token");
        assertThat(got.valueless()).containsExactly("api_key");
        assertThat(got.notes()).containsExactly(
                "Stored as secret variables: token. Their values are in this machine's keychain, not in"
                + " .nmoxapi.json. The file records the names only: each teammate sets their own in Variables…",
                "Secret variables the import had no value for: api_key. They start empty here: nothing this"
                + " machine's keychain already held under those names is used. Before sending, set them in"
                + " Variables…");
        assertThat(got.ops()).as("the keychain's half: store the one; the other's name has no value here")
                .containsExactly(SecretVariables.Op.save("token", "t"), SecretVariables.Op.clear("api_key"));
    }

    @Test
    @DisplayName("a valueless imported secret does not adopt what an older variable left in its keychain slot: resolve says missing, as the report said")
    void aValuelessImportedSecretAdoptsNothing(@org.junit.jupiter.api.io.TempDir java.io.File dir,
            @org.junit.jupiter.api.io.TempDir java.nio.file.Path personal) {
        boolean was = MemoryKeyring.force();
        org.nmox.studio.core.util.PersonalState.setBaseForTest(personal);
        try {
            Workspace w = new Workspace();
            ImportMerge.Outcome got = ImportMerge.environment(w, "Prod", vars("token", ""));
            Environment target = got.target();
            // what a deleted variable of the same name, or anything else, left behind under this slot
            StoredSecrets.orphan(dir, target.id, "token", "OLD-ORPHAN");
            org.nmox.studio.apiclient.model.ApiModel.Request r = new org.nmox.studio.apiclient.model.ApiModel.Request();
            r.method = "GET";
            r.url = "https://api.example.com/?t={{token}}";

            // even before the window has run the import's keychain half, the orphan is not read
            assertThat(SecretVariables.resolve(SecretVariables.Snapshot.of(dir, target), r).missing())
                    .containsExactly("token");
            // and that half leaves the slot alone: an import is not the person removing a value, and
            // what is in a slot under a name with no value here is used by nothing
            StoredSecrets.written(dir, target.id, got.ops());
            assertThat(StoredSecrets.slot(dir, target.id, "token")).isEqualTo("OLD-ORPHAN");
            SecretVariables.Resolved resolved = SecretVariables.resolve(SecretVariables.Snapshot.of(dir, target), r);
            assertThat(resolved.missing()).containsExactly("token");
            assertThat(resolved.vars()).doesNotContainValue("OLD-ORPHAN");
            assertThat(new ApiClient().send(r, resolved).error()).startsWith("not sent: secret variable with no value");
        } finally {
            org.nmox.studio.core.util.PersonalState.setBaseForTest(null);
            MemoryKeyring.restore(was);
        }
    }
}
