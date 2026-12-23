package org.nmox.studio.apiclient.api;

import java.util.LinkedHashMap;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.nmox.studio.apiclient.model.ApiModel.Environment;
import org.nmox.studio.apiclient.model.ApiModel.Workspace;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Where an import's variables go. Three silences this replaces: no active
 * environment dropped them all; an existing name kept its old value (a
 * collection's {@code base_url} lost to the starter's localhost); and
 * nothing said which had happened.
 */
class ImportMergeTest {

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
    @DisplayName("(g) with no active environment one is made, named after the import, and selected")
    void noActiveEnvironmentMakesOne() {
        Workspace w = new Workspace();
        ImportMerge.Outcome got = ImportMerge.variables(w, "Pet API", vars("baseUrl", "https://api.example.com", "v", "2"));
        assertThat(w.environments).extracting(e -> e.name).containsExactly("Pet API");
        assertThat(w.activeEnvironment).isEqualTo("Pet API");
        assertThat(w.active().variables).containsEntry("baseUrl", "https://api.example.com").containsEntry("v", "2");
        assertThat(got.added()).isEqualTo(2);
        assertThat(got.created()).isTrue();
        assertThat(got.environmentsChanged()).isTrue();
        assertThat(got.notes()).containsExactly(
                "No environment was active, so the imported variables went into a new one, \"Pet API\", now selected.");
    }

    @Test
    @DisplayName("variables that dispute nothing join the active environment, without a note")
    void undisputedVariablesJoinTheActiveEnvironment() {
        Workspace w = starter();
        ImportMerge.Outcome got = ImportMerge.variables(w, "Pet API",
                vars("baseUrl", "https://api.example.com", "base_url", "http://localhost:3000"));
        assertThat(w.environments).hasSize(1);
        assertThat(w.activeEnvironment).isEqualTo("Local");
        assertThat(w.active().variables).containsEntry("baseUrl", "https://api.example.com");
        assertThat(got.added()).as("the equal value was already there").isEqualTo(1);
        assertThat(got.environmentsChanged()).isFalse();
        assertThat(got.notes()).isEmpty();
    }

    @Test
    @DisplayName("(h) a disputed base_url is not lost to localhost: the import gets its own environment, selected, and the old one is untouched")
    void aDisputedNameGetsTheImportItsOwnEnvironment() {
        Workspace w = starter();
        ImportMerge.Outcome got = ImportMerge.variables(w, "Pet API",
                vars("base_url", "https://api.example.com", "version", "v2"));
        assertThat(w.environments).extracting(e -> e.name).containsExactly("Local", "Pet API");
        assertThat(w.activeEnvironment).isEqualTo("Pet API");
        assertThat(w.active().variables).containsExactly(
                Map.entry("base_url", "https://api.example.com"), Map.entry("version", "v2"));
        Environment local = w.environments.get(0);
        assertThat(local.variables).as("never clobbered, never added to")
                .containsExactly(Map.entry("base_url", "http://localhost:3000"));
        assertThat(got.target()).isSameAs(w.active());
        assertThat(got.added()).isEqualTo(2);
        assertThat(got.environmentsChanged()).isTrue();
        assertThat(got.notes()).containsExactly("\"Local\" already gives a different value to: base_url."
                + " So the imported variables went into their own environment, \"Pet API\", now selected;"
                + " \"Local\" was not changed.");
    }

    @Test
    @DisplayName("a second import of the same collection merges into its environment, and names every value it did not use")
    void reimportNeverClobbersAndSaysSo() {
        Workspace w = starter();
        ImportMerge.variables(w, "Pet API", vars("base_url", "https://api.example.com", "version", "v2"));
        ImportMerge.Outcome again = ImportMerge.variables(w, "Pet API",
                vars("base_url", "https://api.example.com", "version", "v3", "region", "eu"));
        assertThat(w.environments).hasSize(2);
        assertThat(w.active().variables).containsEntry("version", "v2").containsEntry("region", "eu");
        assertThat(again.added()).isEqualTo(1);
        assertThat(again.created()).isFalse();
        assertThat(again.environmentsChanged()).isFalse();
        assertThat(again.notes()).containsExactly("Environment \"Pet API\" kept the values it already had for:"
                + " version. The imported values for those names were NOT used.");
    }

    @Test
    @DisplayName("a dispute lands in the import's own environment even when that one already exists but is not active")
    void anExistingOwnEnvironmentIsReused() {
        Workspace w = starter();
        Environment pet = new Environment();
        pet.name = "Pet API";
        pet.variables.put("base_url", "https://old.example.com");
        w.environments.add(pet);
        ImportMerge.Outcome got = ImportMerge.variables(w, "Pet API", vars("base_url", "https://api.example.com"));
        assertThat(w.environments).hasSize(2);
        assertThat(w.activeEnvironment).isEqualTo("Pet API");
        assertThat(pet.variables).containsEntry("base_url", "https://old.example.com");
        assertThat(got.created()).isFalse();
        assertThat(got.environmentsChanged()).isTrue();
        assertThat(got.notes()).hasSize(2);
        assertThat(got.notes().get(1)).startsWith("Environment \"Pet API\" kept the values it already had for: base_url.");
    }

    @Test
    @DisplayName("no variables: nothing is made, nothing is said")
    void nothingToPlace() {
        Workspace w = new Workspace();
        ImportMerge.Outcome got = ImportMerge.variables(w, "Empty", Map.of());
        assertThat(w.environments).isEmpty();
        assertThat(w.activeEnvironment).isEmpty();
        assertThat(got.target()).isNull();
        assertThat(got.notes()).isEmpty();
        assertThat(got.environmentsChanged()).isFalse();
    }

    @Test
    @DisplayName("an imported environment keeps its name, becomes the active one, and a re-import never clobbers")
    void importedEnvironment() {
        Workspace w = starter();
        ImportMerge.Outcome first = ImportMerge.environment(w, "Staging", vars("host", "https://staging.example.com"));
        assertThat(w.environments).extracting(e -> e.name).containsExactly("Local", "Staging");
        assertThat(w.activeEnvironment).isEqualTo("Staging");
        assertThat(first.created()).isTrue();
        assertThat(first.added()).isEqualTo(1);
        assertThat(first.notes()).isEmpty();

        w.activeEnvironment = "Local";
        ImportMerge.Outcome second = ImportMerge.environment(w, "Staging",
                vars("host", "https://other.example.com", "region", "eu"));
        assertThat(w.environments).hasSize(2);
        assertThat(w.activeEnvironment).as("selected again").isEqualTo("Staging");
        assertThat(w.active().variables).containsEntry("host", "https://staging.example.com").containsEntry("region", "eu");
        assertThat(second.created()).isFalse();
        assertThat(second.added()).isEqualTo(1);
        assertThat(second.notes()).containsExactly("Environment \"Staging\" kept the values it already had for:"
                + " host. The imported values for those names were NOT used.");
    }
}
