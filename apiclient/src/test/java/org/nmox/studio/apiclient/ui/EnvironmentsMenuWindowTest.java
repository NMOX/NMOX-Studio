package org.nmox.studio.apiclient.ui;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.nmox.studio.apiclient.model.ApiModel.Environment;
import org.openide.NotifyDescriptor;

import static org.assertj.core.api.Assertions.assertThat;

/** New, Rename and Delete beside the environment selector, pressed in the real window. */
class EnvironmentsMenuWindowTest {

    @TempDir Path personal;
    @TempDir File dir;
    private SecretWindowFixture fx;
    private ApiClientTopComponent window;

    private static final String NEW = Bundle.ApiClientTopComponent_newEnvironmentItem();
    private static final String RENAME = Bundle.ApiClientTopComponent_renameEnvironmentItem();
    private static final String DELETE = Bundle.ApiClientTopComponent_deleteEnvironmentItem();

    @BeforeEach
    void open() throws Exception {
        fx = new SecretWindowFixture(personal);
        fx.workspaceOnDisk(dir, "/pets");
        window = fx.loaded(dir);
    }

    @AfterEach
    void close() {
        fx.close();
    }

    private Person chooses(String item, Person person) throws Exception {
        person.does(() -> Person.press(window.envs.environmentsMenu(), item));
        return person;
    }

    private List<String> names() {
        return window.workspace.environments.stream().map(e -> e.name).toList();
    }

    @Test
    @DisplayName("a new environment is the chosen one in the selector and in the model")
    void aNewOne() throws Exception {
        chooses(NEW, new Person().types("  Staging  "));
        assertThat(names()).containsExactly("Local", "Staging");
        assertThat(window.envCombo.getSelectedItem()).isEqualTo("Staging");
        assertThat(window.workspace.active().name).isEqualTo("Staging");
        fx.save(window);
        assertThat(Files.readString(SecretWindowFixture.file(dir), StandardCharsets.UTF_8)).contains("Staging");
    }

    @Test
    @DisplayName("a blank name and one that is taken are refused in words: two of one name would hide one of them")
    void refusedNames() throws Exception {
        chooses(NEW, new Person().types("   "));
        assertThat(window.statusLabel.getText()).isEqualTo(Bundle.ApiClientTopComponent_environmentNameBlank());

        Person person = chooses(NEW, new Person().types("Local").reads());
        assertThat(person.read.get(1)).contains("Local");
        chooses(NEW, new Person().then(d -> NotifyDescriptor.CANCEL_OPTION));
        assertThat(names()).containsExactly("Local");
    }

    @Test
    @DisplayName("a renamed environment is still the chosen one, and its own name is not \u201ctaken\u201d")
    void renamed() throws Exception {
        Environment local = window.workspace.active();
        chooses(RENAME, new Person().types("Local"));
        chooses(RENAME, new Person().types("On this machine"));
        assertThat(window.workspace.active()).isSameAs(local);
        assertThat(window.envCombo.getSelectedItem()).isEqualTo("On this machine");
        fx.save(window);
    }

    @Test
    @DisplayName("Delete asks, counts the secrets too, and Enter alone deletes nothing")
    void deleted() throws Exception {
        chooses(DELETE, new Person().then(d -> {
            assertThat(d.getDefaultValue()).isEqualTo(NotifyDescriptor.NO_OPTION);
            assertThat(String.valueOf(d.getMessage())).as("base_url and the secret api_key").contains("Local").contains("2");
            return d.getDefaultValue();
        }));
        assertThat(names()).containsExactly("Local");

        chooses(DELETE, new Person().then(d -> NotifyDescriptor.YES_OPTION));
        fx.settle(window);
        assertThat(names()).isEmpty();
        assertThat(window.envCombo.getItemCount()).isZero();
        var menu = window.envs.environmentsMenu();
        assertThat(Person.item(menu, NEW).isEnabled()).isTrue();
        assertThat(Person.item(menu, RENAME).isEnabled()).as("there is none to rename").isFalse();
        assertThat(Person.item(menu, DELETE).isEnabled()).as("there is none to delete").isFalse();
    }

    @Test
    @DisplayName("Variables\u2026 with no environment makes one first, and then opens its variables")
    void variablesWithoutAnEnvironment() throws Exception {
        fx.onEdt(window, () -> {
            window.workspace.environments.clear();
            window.envs.rebuildEnvironments();
        });
        Person person = new Person().types("Mine").then(d -> NotifyDescriptor.CANCEL_OPTION);
        person.does(() -> window.envs.editEnvironment());
        assertThat(person.read).containsExactly(Bundle.ApiClientTopComponent_newEnvironmentTitle(),
                Bundle.ApiClientTopComponent_variablesTitle("Mine"));
        fx.save(window);
    }

    @Test
    @DisplayName("the notice about a plain credential opens the environment that has one, not the one the selector shows")
    void theOneWithTheCredential() throws Exception {
        fx.onEdt(window, () -> {
            Environment other = new Environment();
            other.name = "Shared";
            other.variables.put("api_key", "plain-as-day");
            window.workspace.environments.add(other);
        });
        Person person = new Person().then(d -> NotifyDescriptor.CANCEL_OPTION);
        person.does(() -> window.envs.editPlainCredentials());
        assertThat(person.read).containsExactly(Bundle.ApiClientTopComponent_variablesTitle("Shared"));

        fx.onEdt(window, () -> window.workspace.environments.get(1).variables.clear());
        Person later = new Person().then(d -> NotifyDescriptor.CANCEL_OPTION);
        later.does(() -> window.envs.editPlainCredentials());
        assertThat(later.read).as("dealt with meanwhile: the door still opens")
                .containsExactly(Bundle.ApiClientTopComponent_variablesTitle("Local"));
    }
}
