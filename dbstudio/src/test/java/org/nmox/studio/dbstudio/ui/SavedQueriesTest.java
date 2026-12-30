package org.nmox.studio.dbstudio.ui;

import java.awt.Component;
import java.nio.file.Path;
import java.util.List;
import javax.swing.JComboBox;
import javax.swing.JList;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.nmox.studio.dbstudio.io.DbWorkspaceIO;
import org.openide.NotifyDescriptor;

import static org.assertj.core.api.Assertions.assertThat;

/** A project's named queries: saved, loaded, renamed and deleted in the real window. */
class SavedQueriesTest {

    @TempDir
    Path project;
    @TempDir
    Path personal;
    private DbWindowFixture f;

    @BeforeEach
    void setUp() throws Exception {
        f = new DbWindowFixture(project, personal);
    }

    @AfterEach
    void restore() throws Exception {
        f.close();
    }

    private List<DbWorkspaceIO.SavedQuery> queries() throws Exception {
        return f.field("savedQueries");
    }

    private List<String> names() throws Exception {
        return queries().stream().map(DbWorkspaceIO.SavedQuery::name).toList();
    }

    private void holds(String... names) throws Exception {
        List<DbWorkspaceIO.SavedQuery> all = new java.util.ArrayList<>();
        for (String name : names) {
            all.add(new DbWorkspaceIO.SavedQuery(name, "SELECT '" + name + "';", "SQLite"));
        }
        f.set("savedQueries", all);
        f.press("refreshSavedCombo");
    }

    private static Object typed(NotifyDescriptor question, String text) {
        ((NotifyDescriptor.InputLine) question).setInputText(text);
        return NotifyDescriptor.OK_OPTION;
    }

    /** In the open Manage dialog: selects the query and presses the button. */
    private static Object manage(NotifyDescriptor dialog, String query, String button) {
        Component panel = (Component) dialog.getMessage();
        JList<?> list = DbWindowFixture.find(panel, JList.class);
        for (int i = 0; i < list.getModel().getSize(); i++) {
            if (((DbWorkspaceIO.SavedQuery) list.getModel().getElementAt(i)).name().equals(query)) {
                list.setSelectedIndex(i);
            }
        }
        DbWindowFixture.button(panel, button).doClick(0);
        return NotifyDescriptor.CLOSED_OPTION;
    }

    @Test
    @DisplayName("Save asks for a name and writes the query to the project's file; the same name replaces")
    void saved() throws Exception {
        f.sqlite("shop");
        f.onEdt(() -> {
            f.window.console.setText("SELECT 1;");
            return null;
        });
        f.answers.add(q -> typed(q, " first "));
        f.press("saveCurrentQuery");
        assertThat(queries()).containsExactly(new DbWorkspaceIO.SavedQuery("first", "SELECT 1;", "SQLite"));
        assertThat(f.saved()).contains("SELECT 1;");

        f.onEdt(() -> {
            f.window.console.setText("SELECT 2;");
            return null;
        });
        f.answers.add(q -> typed(q, "first"));
        f.press("saveCurrentQuery");
        assertThat(queries()).extracting(DbWorkspaceIO.SavedQuery::text).containsExactly("SELECT 2;");
    }

    @Test
    @DisplayName("nothing is saved from an empty console, from a closed question or under no name")
    void notSaved() throws Exception {
        f.onEdt(() -> {
            f.window.console.setText("");
            return null;
        });
        f.press("saveCurrentQuery");
        assertThat(f.asked).as("an empty console asks nothing").isEmpty();

        f.onEdt(() -> {
            f.window.console.setText("SELECT 1;");
            return null;
        });
        f.answers.add(q -> NotifyDescriptor.CLOSED_OPTION);
        f.press("saveCurrentQuery");
        f.answers.add(q -> typed(q, "  "));
        f.press("saveCurrentQuery");
        assertThat(queries()).isEmpty();
        assertThat(f.saved()).isEmpty();
    }

    @Test
    @DisplayName("picking a saved query puts it into the console, and the list goes back to its first row")
    void picked() throws Exception {
        holds("a", "b");
        JComboBox<Object> combo = f.field("savedCombo");
        f.onEdt(() -> {
            combo.setSelectedIndex(2);
            return null;
        });
        assertThat(f.window.console.getText()).isEqualTo("SELECT 'b';");
        f.until("the list is back on its first row", () -> combo.getSelectedIndex() == 0);
        assertThat(f.window.console.getText()).as("going back loads nothing").isEqualTo("SELECT 'b';");
    }

    @Test
    @DisplayName("a rename keeps the text, and one onto another query's name is refused")
    void renamed() throws Exception {
        holds("a", "b");
        f.answers.add(d -> manage(d, "a", "Rename"));
        f.answers.add(q -> typed(q, "b"));
        f.press("manageSavedQueries");
        assertThat(names()).as("b was not written over").containsExactly("a", "b");

        f.answers.add(d -> manage(d, "a", "Rename"));
        f.answers.add(q -> typed(q, "c"));
        f.press("manageSavedQueries");
        assertThat(names()).containsExactlyInAnyOrder("c", "b");
        assertThat(queries()).contains(new DbWorkspaceIO.SavedQuery("c", "SELECT 'a';", "SQLite"));
        assertThat(f.saved()).contains("\"c\"");
    }

    @Test
    @DisplayName("Delete rests on No, a closed question deletes nothing, and Yes deletes the one that was named")
    void deleted() throws Exception {
        holds("a", "b");
        for (Object no : new Object[]{NotifyDescriptor.NO_OPTION, NotifyDescriptor.CLOSED_OPTION}) {
            f.answers.add(d -> manage(d, "b", "Delete"));
            f.answers.add(q -> no);
            f.press("manageSavedQueries");
            assertThat(names()).containsExactly("a", "b");
        }
        assertThat(f.asked.get(1).getValue()).as("the button Enter presses").isEqualTo(NotifyDescriptor.NO_OPTION);

        f.answers.add(d -> manage(d, "b", "Delete"));
        f.answers.add(q -> NotifyDescriptor.YES_OPTION);
        f.press("manageSavedQueries");
        assertThat(names()).containsExactly("a");
        assertThat(f.saved()).contains("SELECT 'a';").doesNotContain("SELECT 'b';");
    }
}
