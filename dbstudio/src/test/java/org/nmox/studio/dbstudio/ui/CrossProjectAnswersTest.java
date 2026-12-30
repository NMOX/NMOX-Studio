package org.nmox.studio.dbstudio.ui;

import java.awt.Component;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import javax.swing.JTabbedPane;
import javax.swing.JTable;
import javax.swing.JTextField;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.nmox.studio.core.util.PersonalState;
import org.nmox.studio.dbstudio.engine.DbBackend;
import org.nmox.studio.dbstudio.engine.Passwords;
import org.nmox.studio.dbstudio.io.DbWorkspaceIO;
import org.nmox.studio.dbstudio.model.ConnectionSpec;
import org.nmox.studio.dbstudio.model.DbEngine;
import org.openide.NotifyDescriptor;

import static org.assertj.core.api.Assertions.assertThat;

/** What a run, an edit or a removal of one project may leave in the next: nothing (the review of D6). */
class CrossProjectAnswersTest {

    private static final ConnectionSpec SHOP = new ConnectionSpec("shared", "shop", DbEngine.POSTGRES,
            "db.example", 5432, "shop", "analyst", "", false);

    @TempDir Path project;
    @TempDir Path theirs;
    @TempDir Path personal;
    private DbWindowFixture f;

    @BeforeEach
    void setUp() throws Exception {
        f = new DbWindowFixture(project, personal);
    }

    @AfterEach
    void restore() throws Exception {
        Passwords.delete(project.toFile(), SHOP.id());
        f.close();
    }

    private void bind(Path dir) {
        try {
            f.apply(dir.toFile());
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    private Object bindOnEdt(Path dir) throws Exception {
        return f.onEdt(() -> {
            bind(dir);
            return null;
        });
    }

    private static void write(Path dir, ConnectionSpec... specs) throws Exception {
        Files.writeString(dir.resolve(DbWorkspaceIO.FILENAME), DbWorkspaceIO.toJson(
                new DbWorkspaceIO.Workspace(List.of(specs), List.of(), List.of())));
    }

    private static String text(Path dir) throws Exception {
        Path file = dir.resolve(DbWorkspaceIO.FILENAME);
        return Files.exists(file) ? Files.readString(file) : "";
    }

    private void lateRun(String sql) throws Exception {
        ConnectionSpec shop = f.sqlite("shop");
        DbBackend real = (DbBackend) f.press("backendFor", f.window.boundDir(), shop);
        f.window.backends.put(shop.id(), (DbBackend) java.lang.reflect.Proxy.newProxyInstance(
                getClass().getClassLoader(), new Class<?>[]{DbBackend.class}, (proxy, method, args) -> {
                    Object answer = method.invoke(real, args);
                    if (method.getName().equals("runConsole")) {
                        bindOnEdt(theirs); // the project changes while the statement runs
                    }
                    return answer;
                }));
        f.onEdt(() -> {
            f.window.console.setText(sql);
            f.window.runs.run();
            return null;
        });
        f.untilIdle();
        f.saved();
        f.until("the connection of the project that was left is closed", () -> !real.isOpen());
    }

    @Test
    void aRunThatEndsLateIsNotInTheNextProjectsHistory() throws Exception {
        lateRun("SELECT v FROM t WHERE v = 'ours';");
        assertThat(DbWorkspaceIO.personalHistory(PersonalState.read(theirs.toFile(), DbWorkspaceIO.PERSONAL_STUDIO)))
                .as("the next project's own history file").isNullOrEmpty();
        assertThat(f.status()).contains("What you ran in " + project.getFileName() + " has ended");
    }

    @Test
    void aRunThatEndsLateShowsNoRowsInTheNextProject() throws Exception {
        lateRun("SELECT v FROM t;");
        JTabbedPane tabs = f.field("resultsTabs");
        assertThat(tabs.getTabCount()).as("only History").isEqualTo(1);
    }

    @Test
    void anEditOfAConnectionTheFileDroppedMeanwhileIsNotLost() throws Exception {
        write(project, SHOP);
        bindOnEdt(project);
        f.press("selectConnection", SHOP.id());
        f.answers.add(d -> {
            DbWindowFixture.find((Component) d.getMessage(), JTextField.class, t -> "Connection name".equals(
                    t.getAccessibleContext().getAccessibleName())).setText("edited");
            try {
                write(project); // a pull took it out, and the file was read again under the dialog
            } catch (Exception e) {
                throw new IllegalStateException(e);
            }
            bind(project);
            return NotifyDescriptor.OK_OPTION;
        });
        f.press("editSelected");
        String said = f.status();
        f.saved();
        assertThat(text(project)).as("said: %s", said).contains("\"edited\"");
    }

    @Test
    void aRemovalInTheNextProjectDropsNoConnectionHeldForTheOneThatWasLeft() throws Exception {
        write(project, SHOP);
        write(theirs, SHOP); // a second worktree of one repository
        // an older release's history is in the file: only its own window moves that, so the edit is held
        Files.writeString(project.resolve(DbWorkspaceIO.FILENAME), text(project).replaceFirst("\\{",
                "{\"history\":[{\"text\":\"SELECT 1;\",\"engine\":\"PostgreSQL\",\"at\":1}],"));
        bindOnEdt(project);
        f.press("selectConnection", SHOP.id());
        f.answers.add(d -> {
            DbWindowFixture.find((Component) d.getMessage(), JTextField.class, t -> "Connection name".equals(
                    t.getAccessibleContext().getAccessibleName())).setText("edited");
            bind(theirs);
            return NotifyDescriptor.OK_OPTION;
        });
        f.press("editSelected");
        f.saved();
        assertThat(f.status()).contains("it is kept here");
        assertThat(text(project)).doesNotContain("edited").contains("SELECT 1;");
        f.press("selectConnection", SHOP.id());
        f.answers.add(d -> NotifyDescriptor.OK_OPTION);
        f.press("removeSelected");
        f.saved();
        bindOnEdt(project);
        f.saved();
        assertThat(text(project)).contains("\"edited\"");
    }

    @Test
    void whatWasConfirmedForTheProjectThatWasLeftIsWrittenThere() throws Exception {
        write(project, SHOP);
        bindOnEdt(project);
        f.press("selectConnection", SHOP.id());
        f.answers.add(d -> {
            DbWindowFixture.find((Component) d.getMessage(), JTextField.class, t -> "Connection name".equals(
                    t.getAccessibleContext().getAccessibleName())).setText("edited");
            bind(theirs);
            return NotifyDescriptor.OK_OPTION;
        });
        f.press("editSelected");
        f.saved();
        assertThat(f.status()).contains("edited").contains("was saved in " + project.getFileName());
        assertThat(f.window.pending.heldConnections).isEmpty();
        assertThat(text(theirs)).doesNotContain("edited");
        // the IDE is closed here: nothing but the window's memory has it
        assertThat(text(project)).contains("\"edited\"");
    }

    /** Also when the same connection is there and open again. */
    @Test
    void anApplyAnsweredInTheNextProjectWritesNothing() throws Exception {
        ConnectionSpec shop = f.sqlite("shop");
        write(theirs, shop);
        f.onEdt(() -> {
            f.window.console.setText("SELECT * FROM t;");
            f.window.runs.run();
            return null;
        });
        f.untilIdle();
        JTabbedPane tabs = f.field("resultsTabs");
        Component panel = tabs.getComponentAt(0);
        f.onEdt(() -> {
            DbWindowFixture.find(panel, JTable.class).getModel().setValueAt("changed", 0, 1);
            return null;
        });
        f.answers.add(q -> {
            bind(theirs);
            try {
                java.lang.reflect.Method m = DbStudioTopComponent.class.getDeclaredMethod("backendFor", java.io.File.class, ConnectionSpec.class);
                m.setAccessible(true);
                ((DbBackend) m.invoke(f.window, f.window.boundDir(), shop)).open();
            } catch (Exception e) {
                throw new IllegalStateException(e);
            }
            return q.getOptions()[0];
        });
        f.click(DbWindowFixture.button(panel, "Apply"));
        f.untilIdle();
        assertThat(f.stored("shop")).isEqualTo("shop");
    }
}
