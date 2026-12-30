package org.nmox.studio.dbstudio.ui;

import java.awt.Component;
import java.nio.file.Path;
import java.util.List;
import java.util.function.Function;
import javax.swing.AbstractButton;
import javax.swing.JTabbedPane;
import javax.swing.JTable;
import javax.swing.JTextArea;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.nmox.studio.dbstudio.engine.DbBackend;
import org.nmox.studio.dbstudio.model.ConnectionSpec;
import org.openide.DialogDescriptor;
import org.openide.NotifyDescriptor;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Run, EXPLAIN and Apply through the window's own buttons, on SQLite files:
 * what the question before an Apply names, what an answer other than Apply
 * leaves alone, and which connection the statements reach.
 */
class StatementRunsTest {

    @TempDir
    Path project;
    @TempDir
    Path personal;
    private DbWindowFixture f;
    private JTabbedPane tabs;

    @BeforeEach
    void setUp() throws Exception {
        f = new DbWindowFixture(project, personal);
        tabs = f.field("resultsTabs");
    }

    @AfterEach
    void restore() throws Exception {
        f.close();
    }

    private void run(String text) throws Exception {
        f.onEdt(() -> {
            f.window.console.setText(text);
            f.window.runs.run();
            return null;
        });
        f.untilIdle();
    }

    private EditableResultsModel grid() throws Exception {
        return f.onEdt(() -> (EditableResultsModel) DbWindowFixture.find(tabs.getComponentAt(0), JTable.class).getModel());
    }

    /** The first tab's row, with a new value typed into it. */
    private EditableResultsModel typed(String value) throws Exception {
        run("SELECT * FROM t;");
        EditableResultsModel model = grid();
        f.onEdt(() -> {
            model.setValueAt(value, 0, 1);
            return null;
        });
        return model;
    }

    private AbstractButton apply() {
        return DbWindowFixture.button(tabs.getComponentAt(0), "Apply");
    }

    private static Object pressApply(NotifyDescriptor question) {
        return question.getOptions()[0];
    }

    private static String sql(NotifyDescriptor question) {
        return DbWindowFixture.find((Component) question.getMessage(), JTextArea.class).getText();
    }

    @Test
    @DisplayName("Run shows its rows, keeps itself in the history, and is over when it says so")
    void runs() throws Exception {
        f.sqlite("shop");
        run("SELECT * FROM t;");
        assertThat(tabs.getTabCount()).isGreaterThan(1);
        assertThat(grid().getValueAt(0, 1)).isEqualTo("shop");
        assertThat(f.window.applyTicket).as("Cancel speaks to nothing any more").isNull();
        javax.swing.DefaultListModel<ConsoleHistory.Entry> history = f.field("historyModel");
        assertThat(history.get(0).text()).isEqualTo("SELECT * FROM t;");
        f.press("loadHistory", 0);
        assertThat(f.window.console.getText()).isEqualTo("SELECT * FROM t;");
    }

    @Test
    @DisplayName("Run without a statement or without a connection runs nothing and says why")
    void nothingToRun() throws Exception {
        run("   ");
        String empty = f.status();
        assertThat(empty).isNotBlank();
        run("SELECT 1;");
        assertThat(f.status()).isNotBlank().isNotEqualTo(empty);
        assertThat(f.window.backends).isEmpty();
    }

    @Test
    @DisplayName("a connection that left the Services window gets no backend, and the tab says so")
    void goneFromTheServicesWindow() throws Exception {
        ConnectionSpec gone = new ConnectionSpec("nb:gone", "gone", null, "", 0, "", "", "");
        f.onEdt(() -> {
            f.window.serviceSpecs.add(gone);
            f.window.activeSpecId = gone.id();
            return null;
        });
        run("SELECT 1;");
        assertThat(f.window.backends).isEmpty();
        assertThat(DbWindowFixture.find(tabs.getComponentAt(0), JTextArea.class).getText())
                .isEqualTo(Bundle.DbStudioTopComponent_connectionGone());
    }

    @Test
    @DisplayName("EXPLAIN runs the plan and changes no row")
    void explains() throws Exception {
        f.sqlite("shop");
        f.onEdt(() -> {
            f.window.console.setText("DELETE FROM t;");
            f.window.runs.explain();
            return null;
        });
        assertThat(f.window.running).as("only a SELECT is explained").isFalse();
        f.onEdt(() -> {
            f.window.console.setText("SELECT * FROM t;");
            f.window.runs.explain();
            return null;
        });
        f.untilIdle();
        javax.swing.DefaultListModel<ConsoleHistory.Entry> history = f.field("historyModel");
        assertThat(history.size()).isEqualTo(1);
        assertThat(history.get(0).text()).startsWith("EXPLAIN");
        assertThat(f.stored("shop")).isEqualTo("shop");
    }

    @Test
    @DisplayName("the question names the table and the very statement that is run, and rests on Cancel")
    void theQuestionNamesWhatIsWritten() throws Exception {
        f.sqlite("shop");
        typed("changed");
        f.answers.add(q -> {
            assertThat(sql(q)).contains("UPDATE").contains("'changed'").contains("\"t\"");
            assertThat(((DialogDescriptor) q).getValue()).as("the button Enter presses")
                    .isEqualTo(NotifyDescriptor.CANCEL_OPTION);
            try {
                assertThat(f.stored("shop")).as("not before the answer").isEqualTo("shop");
            } catch (Exception e) {
                throw new AssertionError(e);
            }
            return pressApply(q);
        });
        f.click(apply());
        f.untilIdle();
        assertThat(f.asked).hasSize(1);
        assertThat(f.stored("shop")).isEqualTo("changed");
        assertThat(grid().getValueAt(0, 1)).as("read again").isEqualTo("changed");
        assertThat(apply().isEnabled()).isFalse();
        assertThat(f.window.applyTicket).isNull();
    }

    @Test
    @DisplayName("Cancel, Escape and a closed question write nothing, and the edit stays in the grid")
    void anythingElseIsNo() throws Exception {
        f.sqlite("shop");
        EditableResultsModel model = typed("changed");
        List<Function<NotifyDescriptor, Object>> no = List.of(
                q -> NotifyDescriptor.CANCEL_OPTION, q -> NotifyDescriptor.CLOSED_OPTION, q -> null);
        for (Function<NotifyDescriptor, Object> answer : no) {
            f.answers.add(answer);
            f.click(apply());
            assertThat(f.window.running).isFalse();
        }
        assertThat(f.stored("shop")).isEqualTo("shop");
        assertThat(model.session().dirtyCount()).isEqualTo(1);
        assertThat(model.getValueAt(0, 1)).isEqualTo("changed");
    }

    @Test
    @DisplayName("an Apply while something runs asks nothing and writes nothing")
    void notWhileSomethingRuns() throws Exception {
        f.sqlite("shop");
        typed("changed");
        f.onEdt(() -> f.window.running = true);
        try {
            f.click(apply());
        } finally {
            f.onEdt(() -> f.window.running = false);
        }
        assertThat(f.asked).isEmpty();
        assertThat(f.status()).isEqualTo(Bundle.DbStudioTopComponent_runInFlightRetry());
        assertThat(f.stored("shop")).isEqualTo("shop");
    }

    @Test
    @DisplayName("a row somebody else changed is not written over: the Apply says so and is over")
    void aRowThatMoved() throws Exception {
        f.sqlite("shop");
        EditableResultsModel model = typed("changed");
        f.execute("shop", "UPDATE t SET v = 'theirs' WHERE id = 1");
        f.answers.add(StatementRunsTest::pressApply);
        f.click(apply());
        f.untilIdle();
        assertThat(f.stored("shop")).isEqualTo("theirs");
        assertThat(f.window.applyTicket).isNull();
        assertThat(f.status()).startsWith("Apply stopped").contains("theirs");
        assertThat(grid()).as("the grid was not read again behind the person's back").isSameAs(model);
        assertThat(model.getValueAt(0, 1)).as("what was typed is still there").isEqualTo("changed");
    }

    @Test
    @DisplayName("an Apply reaches the connection its grid was read on, whichever is selected by then")
    void theGridsOwnConnection() throws Exception {
        f.sqlite("shop");
        typed("changed");
        f.sqlite("other");
        assertThat(((ConnectionSpec) f.press("activeSpec")).id()).isEqualTo("other");
        f.answers.add(StatementRunsTest::pressApply);
        f.click(apply());
        f.untilIdle();
        assertThat(f.stored("shop")).isEqualTo("changed");
        assertThat(f.stored("other")).isEqualTo("other");
    }

    @Test
    @DisplayName("an Apply opens no connection: one that was disconnected under the question gets nothing")
    void disconnectedUnderTheQuestion() throws Exception {
        ConnectionSpec shop = f.sqlite("shop");
        EditableResultsModel model = typed("changed");
        f.answers.add(q -> {
            DbBackend held = f.window.backends.remove(shop.id());
            held.close();
            return pressApply(q);
        });
        f.click(apply());
        f.untilIdle();
        assertThat(f.stored("shop")).isEqualTo("shop");
        assertThat(f.window.backends).as("none was made for it").isEmpty();
        assertThat(model.session().stale()).isTrue();
        assertThat(model.isCellEditable(0, 1)).isFalse();
    }

    @Test
    @DisplayName("applied, and the connection edited meanwhile: the grid is out of date and is not read again elsewhere")
    void editedWhileItWasApplied() throws Exception {
        ConnectionSpec shop = f.sqlite("shop");
        f.sqlite("prod");
        f.press("selectConnection", shop.id());
        EditableResultsModel model = typed("changed");
        ConnectionSpec now = shop.withFilePath(project.resolve("prod.sqlite").toString());
        DbBackend real = f.window.backends.get(shop.id());
        f.window.backends.put(shop.id(), (DbBackend) java.lang.reflect.Proxy.newProxyInstance(
                getClass().getClassLoader(), new Class<?>[]{DbBackend.class}, (proxy, method, args) -> {
                    Object answer = method.invoke(real, args);
                    if (method.getName().equals("applyEdits")) { // committed, and then the edit
                        f.press("editConfirmed", shop, now);
                    }
                    return answer;
                }));
        f.answers.add(StatementRunsTest::pressApply);
        f.click(apply());
        f.untilIdle();
        assertThat(f.stored("shop")).isEqualTo("changed");
        assertThat(f.stored("prod")).isEqualTo("prod");
        assertThat(model.session().stale()).isTrue();
        assertThat(f.window.backends).as("nothing was dialled for the refresh").isEmpty();
        assertThat(f.status()).as("it says that it was applied").startsWith("Applied");
    }

    @Test
    @DisplayName("Remove rests on Cancel, and a closed question removes neither the connection nor its password")
    void removeAsksFirst() throws Exception {
        f.sqlite("shop");
        for (Object no : new Object[]{NotifyDescriptor.CANCEL_OPTION, NotifyDescriptor.CLOSED_OPTION}) {
            f.answers.add(q -> no);
            f.press("removeSelected");
            assertThat(f.window.specs).hasSize(1);
        }
        assertThat(f.asked.get(0).getValue()).isEqualTo(NotifyDescriptor.CANCEL_OPTION);
        List<?> removals = f.field("removalsPending");
        assertThat(removals).isEmpty();
        f.answers.add(q -> NotifyDescriptor.OK_OPTION);
        f.press("removeSelected");
        assertThat(f.window.specs).isEmpty();
    }

    @Test
    @DisplayName("a grid of the project that was left is gone when another project's connections arrive")
    void aReaimTakesTheGridsAlong() throws Exception {
        f.sqlite("shop");
        typed("changed");
        Path other = java.nio.file.Files.createDirectory(project.resolve("other"));
        org.nmox.studio.dbstudio.io.DbWorkspaceIO.LoadOutcome outcome =
                org.nmox.studio.dbstudio.io.DbWorkspaceIO.loadWorkspaceGuarded(other.toFile());
        f.press("applyReloadedWorkspace", other.toFile(), outcome,
                org.nmox.studio.dbstudio.io.ExternalEdits.Stamp.of(other.resolve(".nmoxdb.json").toFile()), null);
        assertThat(tabs.getTabCount()).as("only the history's tab").isEqualTo(1);
        assertThat(f.window.specs).isEmpty();
        assertThat(f.window.backends).isEmpty();
    }
}
