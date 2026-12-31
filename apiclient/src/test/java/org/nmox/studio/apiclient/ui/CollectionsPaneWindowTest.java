package org.nmox.studio.apiclient.ui;

import java.awt.event.ActionEvent;
import java.io.File;
import java.nio.file.Path;
import javax.swing.JTree;
import javax.swing.KeyStroke;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.nmox.studio.apiclient.api.ApiSecrets;
import org.nmox.studio.apiclient.api.SavedTokens;
import org.nmox.studio.apiclient.model.ApiModel.Collection;
import org.nmox.studio.apiclient.model.ApiModel.Request;
import org.openide.NotifyDescriptor;
import org.openide.awt.StatusDisplayer;

import static org.assertj.core.api.Assertions.assertThat;

/** The tree of collections, driven by its own keys and menu in the real window. */
class CollectionsPaneWindowTest {

    @TempDir Path personal;
    @TempDir File dir;
    private SecretWindowFixture fx;
    private ApiClientTopComponent window;
    private JTree tree;

    @BeforeEach
    void open() throws Exception {
        fx = new SecretWindowFixture(personal);
        fx.workspaceOnDisk(dir, "/pets");
        window = fx.loaded(dir);
        tree = window.tree;
    }

    @AfterEach
    void close() {
        fx.close();
    }

    /** Presses the key as the tree has it bound. */
    private void key(String key) {
        Object name = tree.getInputMap().get(KeyStroke.getKeyStroke(key));
        assertThat(name).as(key + " is bound").isNotNull();
        tree.getActionMap().get(name).actionPerformed(new ActionEvent(tree, ActionEvent.ACTION_PERFORMED, ""));
    }

    private void choose(int row) throws Exception {
        fx.onEdt(window, () -> tree.setSelectionRow(row));
    }

    private Collection pets() {
        return window.workspace.collections.get(0);
    }

    @Test
    @DisplayName("Delete on a request takes it at once, and its token leaves the keychain; on a collection Enter alone keeps it")
    void delete() throws Exception {
        Request gone = pets().requests.get(0);
        Request stays = new Request();
        fx.onEdt(window, () -> {
            pets().requests.add(stays);
            window.collections.rebuildTree();
        });
        SavedTokens.store(dir, gone.id, SecretWindowFixture.MARKER, fx.host());
        SavedTokens.store(dir, stays.id, SecretWindowFixture.MARKER, fx.host());

        choose(1);
        new Person().does(() -> key("DELETE"));
        fx.settle(window);
        assertThat(pets().requests).containsExactly(stays);
        assertThat(ApiSecrets.readToken(dir, gone.id)).as("nobody can read it again, so it goes").isNullOrEmpty();
        assertThat(SecretWindowFixture.MARKER.equals(ApiSecrets.readToken(dir, stays.id))).as("the other's stays").isTrue();

        choose(0);
        new Person().then(NotifyDescriptor::getDefaultValue).does(() -> key("BACK_SPACE"));
        assertThat(window.workspace.collections).hasSize(1);
        choose(0);
        new Person().then(d -> NotifyDescriptor.YES_OPTION).does(() -> key("BACK_SPACE"));
        fx.settle(window);
        assertThat(window.workspace.collections).isEmpty();
        assertThat(ApiSecrets.readToken(dir, stays.id)).as("a collection takes its requests' tokens along").isNullOrEmpty();
    }

    @Test
    @DisplayName("with nothing chosen, Delete, Rename and Duplicate change nothing, and Duplicate says what it needs")
    void nothingChosen() throws Exception {
        fx.onEdt(window, tree::clearSelection);
        new Person().does(() -> {
            key("DELETE");
            Person.press(tree.getComponentPopupMenu(), Bundle.ApiClientTopComponent_rename());
            Person.press(tree.getComponentPopupMenu(), Bundle.ApiClientTopComponent_duplicate());
        });
        assertThat(window.statusLabel.getText()).isEqualTo(Bundle.ApiClientTopComponent_selectRequestToDuplicate());
        assertThat(pets().requests).hasSize(1);
    }

    @Test
    @DisplayName("Rename renames what is chosen, a request or its collection; a blank name renames neither")
    void rename() throws Exception {
        String rename = Bundle.ApiClientTopComponent_rename();
        choose(1);
        new Person().types(" All of them ").does(() -> Person.press(tree.getComponentPopupMenu(), rename));
        assertThat(pets().requests.get(0).name).isEqualTo("All of them");
        assertThat(pets().name).isEqualTo("Pets");
        choose(0);
        new Person().types("Animals").does(() -> Person.press(tree.getComponentPopupMenu(), rename));
        choose(0);
        new Person().types("  ").does(() -> Person.press(tree.getComponentPopupMenu(), rename));
        assertThat(pets().name).isEqualTo("Animals");
        fx.save(window);
    }

    @Test
    @DisplayName("a request added goes into the chosen collection, and into a new one when there is none")
    void add() throws Exception {
        fx.onEdt(window, window.collections::addCollection);
        choose(2);
        fx.onEdt(window, () -> press(Bundle.ApiClientTopComponent_addRequest()));
        assertThat(window.workspace.collections).extracting(c -> c.requests.size()).containsExactly(1, 1);
        assertThat(window.current).isSameAs(window.workspace.collections.get(1).requests.get(0));

        fx.onEdt(window, () -> {
            window.workspace.collections.clear();
            window.collections.rebuildTree();
            press(Bundle.ApiClientTopComponent_addRequest());
        });
        assertThat(window.workspace.collections).extracting(c -> c.requests.size()).containsExactly(1);
        fx.save(window);
    }

    /** Presses the button of the pane that carries these words. */
    private void press(String words) {
        assertThat(press(window, words)).as(words).isTrue();
    }

    private static boolean press(java.awt.Container in, String words) {
        for (java.awt.Component c : in.getComponents()) {
            if (c instanceof javax.swing.JButton button && words.equals(button.getText())) {
                button.doClick(0);
                return true;
            }
            if (c instanceof java.awt.Container more && press(more, words)) {
                return true;
            }
        }
        return false;
    }

    @Test
    @DisplayName("a run's row whose request was deleted meanwhile says so and leaves the choice alone")
    void aRowOfARequestThatIsGone() throws Exception {
        Request gone = new Request();
        gone.name = "Long gone";
        choose(1);
        fx.onEdt(window, () -> window.collections.showInTree(gone));
        assertThat(StatusDisplayer.getDefault().getStatusText()).contains("Long gone");
        assertThat(tree.getSelectionRows()).containsExactly(1);
        choose(0);
        fx.onEdt(window, () -> window.collections.showInTree(pets().requests.get(0)));
        assertThat(tree.getSelectionRows()).containsExactly(1);
    }
}
