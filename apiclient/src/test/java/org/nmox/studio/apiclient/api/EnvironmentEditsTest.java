package org.nmox.studio.apiclient.api;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.nmox.studio.apiclient.model.ApiModel.Environment;
import org.nmox.studio.apiclient.model.ApiModel.Workspace;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * New / Rename / Delete for environments. The active environment is found
 * by name, so a name is an identity: these hold that no edit can leave two
 * environments with one name, or the workspace pointing at a name nothing
 * has.
 */
class EnvironmentEditsTest {

    private static Workspace starter() {
        return Workspace.starter("My API", "Health check", "Local");
    }

    @Test
    @DisplayName("a new environment is added, trimmed, empty, and active")
    void add() {
        Workspace w = starter();
        Environment staging = EnvironmentEdits.add(w, "  Staging ");
        assertThat(staging).isNotNull();
        assertThat(staging.name).isEqualTo("Staging");
        assertThat(staging.variables).isEmpty();
        assertThat(w.environments).extracting(e -> e.name).containsExactly("Local", "Staging");
        assertThat(w.active()).isSameAs(staging);
    }

    @Test
    @DisplayName("a blank or taken name adds nothing and changes nothing")
    void addRefuses() {
        Workspace w = starter();
        assertThat(EnvironmentEdits.add(w, "  ")).isNull();
        assertThat(EnvironmentEdits.add(w, null)).isNull();
        assertThat(EnvironmentEdits.add(w, "Local")).as("the active one is found by name").isNull();
        assertThat(EnvironmentEdits.add(w, " Local ")).isNull();
        assertThat(w.environments).hasSize(1);
        assertThat(w.activeEnvironment).isEqualTo("Local");
    }

    @Test
    @DisplayName("renaming the active environment moves the active pointer with it; renaming another leaves it")
    void rename() {
        Workspace w = starter();
        Environment local = w.active();
        Environment staging = EnvironmentEdits.add(w, "Staging");
        assertThat(EnvironmentEdits.rename(w, staging, "Stage")).isTrue();
        assertThat(w.activeEnvironment).isEqualTo("Stage");
        assertThat(w.active()).isSameAs(staging);

        assertThat(EnvironmentEdits.rename(w, local, "Laptop")).isTrue();
        assertThat(local.name).isEqualTo("Laptop");
        assertThat(w.activeEnvironment).as("not the active one: the pointer stays").isEqualTo("Stage");
        assertThat(EnvironmentEdits.rename(w, staging, "Stage")).as("its own name is not taken").isTrue();
    }

    @Test
    @DisplayName("a rename to a blank or taken name is refused and nothing moves")
    void renameRefuses() {
        Workspace w = starter();
        Environment local = w.active();
        Environment staging = EnvironmentEdits.add(w, "Staging");
        assertThat(EnvironmentEdits.rename(w, staging, "Local")).isFalse();
        assertThat(EnvironmentEdits.rename(w, staging, " ")).isFalse();
        assertThat(EnvironmentEdits.rename(w, null, "X")).isFalse();
        assertThat(staging.name).isEqualTo("Staging");
        assertThat(local.name).isEqualTo("Local");
        assertThat(w.activeEnvironment).isEqualTo("Staging");
    }

    @Test
    @DisplayName("deleting the active environment makes the first that remains active; the last one leaves none")
    void delete() {
        Workspace w = starter();
        Environment local = w.active();
        Environment staging = EnvironmentEdits.add(w, "Staging");
        Environment prod = EnvironmentEdits.add(w, "Prod");
        assertThat(EnvironmentEdits.delete(w, staging)).isTrue();
        assertThat(w.activeEnvironment).as("Prod was active and still exists").isEqualTo("Prod");
        assertThat(EnvironmentEdits.delete(w, prod)).isTrue();
        assertThat(w.active()).isSameAs(local);
        assertThat(EnvironmentEdits.delete(w, prod)).as("already gone").isFalse();
        assertThat(EnvironmentEdits.delete(w, local)).isTrue();
        assertThat(w.environments).isEmpty();
        assertThat(w.activeEnvironment).isEmpty();
        assertThat(w.active()).isNull();
    }
}
