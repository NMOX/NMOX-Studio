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
 * A password that a release through 3.24.7 kept is under the connection's id
 * alone, and the id is in a file people copy. A copied project that names
 * another server is not sent it unless the person says so. Port 1 answers
 * nobody, so nothing here reaches a server.
 */
class OlderPasswordTest {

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
        return Arrays.equals(Passwords.read(dir.toFile(), "c1"), OLD);
    }

    private void connect() throws Exception {
        f.onEdt(() -> {
            f.window.connect(COPIED, null, false);
            return null;
        });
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
        assertThat(question(0)).contains("“shop”").contains("app@127.0.0.1:1");
        assertThat(f.asked.get(0).getDefaultValue()).isEqualTo(NotifyDescriptor.NO_OPTION);
        assertThat(Passwords.read(project.toFile(), "c1") == null).as("nothing is kept here").isTrue();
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
        assertThat(Passwords.read(theirs.toFile(), "c1") == null).isTrue();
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
        assertThat(Passwords.read(project.toFile(), "c1") == null).isTrue();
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
        assertThat(Passwords.read(theirs.toFile(), "c1") == null).as("not asked about").isTrue();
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

    @Test
    @DisplayName("the server is named with its engine's own port, and without a user when there is none")
    void server() {
        assertThat(OlderPassword.server(new ConnectionSpec("x", "x", DbEngine.POSTGRES, "db.example", -1, "", "", "")))
                .isEqualTo("db.example:5432");
    }
}
