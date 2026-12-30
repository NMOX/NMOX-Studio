package org.nmox.studio.dbstudio.ui;

import java.awt.Component;
import java.lang.reflect.Field;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import javax.swing.text.JTextComponent;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.nmox.studio.core.secrets.SecretStore;
import org.nmox.studio.dbstudio.engine.Passwords;
import org.nmox.studio.dbstudio.io.DbWorkspaceIO;
import org.nmox.studio.dbstudio.model.ConnectionSpec;
import org.nmox.studio.dbstudio.model.DbEngine;
import org.openide.NotifyDescriptor;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * A saved password goes, unasked, only where it was typed: in its project
 * folder, for its server. One that a release through 3.24.7 kept is under the connection's id
 * alone, and the id is in a file people copy. A copied project that names
 * another server is not sent it unless the person says so. Port 1 answers
 * nobody, so nothing here reaches a server.
 */
class PasswordQuestionTest {

    private static final char[] OLD = "made-up-old".toCharArray();
    private static final ConnectionSpec COPIED = new ConnectionSpec("c1", "shop", DbEngine.POSTGRES,
            "127.0.0.1", 1, "shop", "app", "");

    @TempDir Path project;
    @TempDir Path theirs;
    @TempDir Path personal;
    private DbWindowFixture f;

    @BeforeEach
    void setUp() throws Exception {
        f = new DbWindowFixture(project, personal);
        store().save("nmox.db.c1", OLD.clone(), "a test");
    }

    @AfterEach
    void restore() throws Exception {
        store().delete("nmox.db.c1");
        Passwords.delete(project.toFile(), "c1");
        Passwords.delete(theirs.toFile(), "c1");
        f.close();
    }

    private static SecretStore store() throws Exception {
        Field field = Passwords.class.getDeclaredField("STORE");
        field.setAccessible(true);
        return (SecretStore) field.get(null);
    }

    private static boolean keeps(Path dir) {
        return Arrays.equals(Passwords.read(dir.toFile(), COPIED), OLD);
    }

    /** Until its worker is done: a project change under the question ends the attempt for the window, and the worker goes on. */
    private void connect() throws Exception {
        org.openide.util.RequestProcessor lane = f.window.lane(COPIED);
        f.onEdt(() -> {
            f.window.connect(COPIED, null, false);
            return null;
        });
        lane.post(() -> { }).waitFinished();
        f.until("the attempt has ended", () -> f.<java.util.Map<?, ?>>field("connecting").isEmpty());
    }

    private String question(int i) {
        return DbWindowFixture.find((Component) f.asked.get(i).getMessage(), JTextComponent.class).getText();
    }

    @Test
    @DisplayName("before it is used the person is asked, with the server it would go to; Enter is a no, and a no is not asked again")
    void no() throws Exception {
        f.add(COPIED);
        f.answers.add(d -> NotifyDescriptor.NO_OPTION);
        connect();
        assertThat(f.asked).hasSize(1);
        assertThat(question(0)).contains("“shop”").contains("127.0.0.1:1");
        assertThat(f.asked.get(0).getDefaultValue()).isEqualTo(NotifyDescriptor.NO_OPTION);
        assertThat(Passwords.read(project.toFile(), COPIED) == null).as("nothing is kept here").isTrue();
        assertThat(f.status()).as("the server was asked without one").contains("No password for this connection is stored");
        f.press("runText", "SELECT 1");
        f.untilIdle();
        assertThat(f.asked).as("once is enough").hasSize(1);
    }

    @Test
    @DisplayName("a yes keeps a copy for this project only")
    void yes() throws Exception {
        f.add(COPIED);
        f.answers.add(d -> NotifyDescriptor.YES_OPTION);
        f.press("runText", "SELECT 1");
        f.untilIdle();
        assertThat(keeps(project)).isTrue();
        assertThat(Passwords.read(theirs.toFile(), COPIED) == null).isTrue();
        connect();
        assertThat(f.asked).hasSize(1);
        assertThat(f.status()).contains("failed").doesNotContain("No password for this connection is stored");
    }

    @Test
    @DisplayName("Test Connection asks as well")
    void test() throws Exception {
        f.add(COPIED);
        f.answers.add(d -> NotifyDescriptor.NO_OPTION);
        f.press("testSelected");
        javax.swing.JLabel status = f.field("statusLabel");
        f.until("the test has reported", () -> !status.getText().contains("Testing"));
        assertThat(f.asked).hasSize(1);
        assertThat(Passwords.read(project.toFile(), COPIED) == null).isTrue();
    }

    @Test
    @DisplayName("a yes given while another project was opened is for the one that was asked about, and the next one's connection of the same id is asked for itself")
    void anotherProjectMeanwhile() throws Exception {
        Files.writeString(theirs.resolve(DbWorkspaceIO.FILENAME), DbWorkspaceIO.toJson(List.of(COPIED)));
        f.add(COPIED);
        f.answers.add(d -> {
            try {
                f.apply(theirs.toFile());
            } catch (Exception e) {
                throw new IllegalStateException(e);
            }
            return NotifyDescriptor.YES_OPTION;
        });
        connect();
        assertThat(keeps(project)).isTrue();
        assertThat(Passwords.read(theirs.toFile(), COPIED) == null).as("not asked about").isTrue();
        assertThat(f.window.backends).as("nothing dialled for the next project with it").isEmpty();

        f.answers.add(d -> NotifyDescriptor.NO_OPTION);
        connect();
        assertThat(f.asked).hasSize(2);
    }

    @Test
    @DisplayName("a file has no password, so nobody is asked")
    void aFile() throws Exception {
        store().save("nmox.db.local", OLD.clone(), "a test");
        try {
            f.sqlite("local");
            f.press("runText", "SELECT 1");
            f.untilIdle();
            assertThat(f.asked).isEmpty();
        } finally {
            store().delete("nmox.db.local");
        }
    }

    /** A pull has changed the server; the password was typed for the one before. */
    private ConnectionSpec pulled() throws Exception {
        store().delete("nmox.db.c1");
        Passwords.save(project.toFile(), COPIED, OLD);
        return f.add(new ConnectionSpec("c1", "shop", DbEngine.POSTGRES, "localhost", 1, "shop", "app", ""));
    }

    @Test
    @DisplayName("a password typed for one server is not sent to another that the file names since, unless the person says so")
    void anotherServer() throws Exception {
        ConnectionSpec pulled = pulled();
        f.answers.add(d -> NotifyDescriptor.NO_OPTION);
        f.press("runText", "SELECT 1");
        f.untilIdle();
        assertThat(question(0)).contains("“shop”").contains("127.0.0.1:1").contains("localhost:1");
        assertThat(f.asked.get(0).getDefaultValue()).isEqualTo(NotifyDescriptor.NO_OPTION);
        assertThat(Passwords.read(project.toFile(), pulled) == null).as("not for that server").isTrue();
        assertThat(keeps(project)).as("nothing is lost").isTrue();
    }

    @Test
    @DisplayName("after a yes the password is the new server's")
    void anotherServerYes() throws Exception {
        ConnectionSpec pulled = pulled();
        f.answers.add(d -> NotifyDescriptor.YES_OPTION);
        f.press("runText", "SELECT 1");
        f.untilIdle();
        assertThat(Arrays.equals(Passwords.read(project.toFile(), pulled), OLD)).isTrue();
        assertThat(f.asked).hasSize(1);
    }

    private void tested(Component dialog) throws Exception {
        DbWindowFixture.button(dialog, "Test").doClick(0);
    }

    @Test
    @DisplayName("Test in the connection dialog asks before a server the file named is sent the password, and not for one the person typed there")
    void testInTheDialog() throws Exception {
        ConnectionSpec pulled = pulled();
        ConnectionDialog[] dialog = new ConnectionDialog[1];
        f.onEdt(() -> {
            ConnectionDialog.currentProject = project.toFile();
            dialog[0] = new ConnectionDialog(pulled);
            JTextComponent host = DbWindowFixture.find(dialog[0], JTextComponent.class, c -> c.getText().equals("localhost"));
            host.setText("127.0.0.1");
            tested(dialog[0]);
            return null;
        });
        DbWindowFixture.laneIdle();
        assertThat(f.asked).as("typed here, and what the password is for").isEmpty();

        f.answers.add(d -> NotifyDescriptor.NO_OPTION);
        f.onEdt(() -> {
            tested(new ConnectionDialog(pulled));
            return null;
        });
        DbWindowFixture.laneIdle();
        assertThat(f.asked).hasSize(1);
        assertThat(question(0)).contains("localhost:1");
    }

    @Test
    @DisplayName("a server the person changes in the dialog takes the password along, with no question")
    void editedByHand() throws Exception {
        store().delete("nmox.db.c1");
        Passwords.save(project.toFile(), COPIED, OLD);
        f.add(COPIED);
        f.answers.add(d -> {
            DbWindowFixture.find((Component) d.getMessage(), JTextComponent.class, c -> c.getText().equals("127.0.0.1"))
                    .setText("localhost");
            return NotifyDescriptor.OK_OPTION;
        });
        f.press("editSelected");
        DbWindowFixture.laneIdle();
        assertThat(f.window.specs.get(0).host()).isEqualTo("localhost");
        assertThat(Arrays.equals(Passwords.read(project.toFile(), f.window.specs.get(0)), OLD)).isTrue();
        assertThat(f.asked).as("the dialog and nothing else").hasSize(1);
    }

    @Test
    @DisplayName("Test asks about the server it goes to, not the one the file names; after Cancel the file's server is asked about for itself")
    void testNamesItsOwnServer() throws Exception {
        f.add(COPIED);
        f.answers.add(d -> NotifyDescriptor.YES_OPTION);
        f.onEdt(() -> {
            ConnectionDialog.currentProject = project.toFile();
            ConnectionDialog dialog = new ConnectionDialog(COPIED);
            DbWindowFixture.find(dialog, JTextComponent.class, c -> c.getText().equals("127.0.0.1")).setText("localhost");
            tested(dialog);
            return null;
        });
        DbWindowFixture.laneIdle();
        assertThat(question(0)).contains("localhost:1").doesNotContain("127.0.0.1");
        f.answers.add(d -> NotifyDescriptor.NO_OPTION);
        connect();
        assertThat(f.asked).hasSize(2);
        assertThat(question(1)).contains("127.0.0.1:1");
        assertThat(Passwords.read(project.toFile(), COPIED) == null).isTrue();
    }

    @Test
    @DisplayName("a name from the file is shown as a name: short, in one line, without the quotation mark that would end it")
    void aNameSaysNothing() throws Exception {
        ConnectionSpec hostile = f.add(new ConnectionSpec("c1", "shop” in this project? It is then sent to db.corp.example:5432.\u202e"
                + "\n".repeat(60), DbEngine.POSTGRES, "127.0.0.1", 1, "shop", "app\n\n", ""));
        f.answers.add(d -> NotifyDescriptor.NO_OPTION);
        f.press("runText", "SELECT 1");
        f.untilIdle();
        assertThat(question(0)).contains("127.0.0.1:1").doesNotContain("db.corp").doesNotContain("shop”").doesNotContain("\u202e");
        assertThat(question(0).lines().count()).as("two paragraphs").isEqualTo(3);
        assertThat(f.asked.get(0).getTitle()).as("the folder it is about").endsWith(" — " + project.getFileName());
        assertThat(hostile.name()).contains("db.corp");
    }

    @Test
    @DisplayName("a Connect that waited while the project or the connection changed asks nobody")
    void waited() throws Exception {
        f.add(COPIED);
        assertThat(f.press("backendFor", theirs.toFile(), COPIED)).isNull();
        assertThat(f.asked).as("another project").isEmpty();
        f.onEdt(() -> {
            f.window.specs.clear();
            return null;
        });
        assertThat(f.press("backendFor", project.toFile(), COPIED)).isNull();
        assertThat(f.asked).isEmpty();
    }

    @Test
    @DisplayName("a removal says that the copy of an earlier version stays, and where")
    void removalSaysWhatStays() throws Exception {
        f.add(COPIED);
        f.press("removeConfirmed", COPIED);
        javax.swing.JLabel status = f.field("statusLabel");
        f.until("it is said", () -> status.getText().contains("nmox.db.c1"));
        assertThat(store().read("nmox.db.c1") != null).isTrue();
    }
}
