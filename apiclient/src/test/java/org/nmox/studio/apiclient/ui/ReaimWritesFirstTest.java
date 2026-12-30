package org.nmox.studio.apiclient.ui;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import javax.swing.JTextField;
import javax.swing.SwingUtilities;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.nmox.studio.apiclient.api.SecretVariables.Op;
import org.nmox.studio.apiclient.api.StoredSecrets;
import org.nmox.studio.apiclient.api.VariableEdits;
import org.nmox.studio.apiclient.api.WorkspaceIO;
import org.nmox.studio.apiclient.model.ApiModel.Environment;
import org.nmox.studio.apiclient.model.ApiModel.Workspace;
import org.nmox.studio.core.util.SaveLane;

import static org.assertj.core.api.Assertions.assertThat;
import static org.nmox.studio.apiclient.ui.SecretWindowFixture.call;
import static org.nmox.studio.apiclient.ui.SecretWindowFixture.field;
import static org.nmox.studio.apiclient.ui.SecretWindowFixture.file;
import static org.nmox.studio.apiclient.ui.SecretWindowFixture.workspace;

/**
 * An edit made while another project is on its way in belongs to the project
 * it was made in, and is written there; and the event thread does not wait
 * for a slow lane. The review of 3.24.7 wrote these.
 */
class ReaimWritesFirstTest {
    @TempDir Path personal;
    @TempDir File dir;
    @TempDir File another;
    private SecretWindowFixture fx;
    private ApiClientTopComponent window;
    private String home;

    @BeforeEach
    void open() throws Exception {
        fx = new SecretWindowFixture(personal);
        Environment e = fx.workspaceOnDisk(dir, "/pets");
        StoredSecrets.written(dir, e.id, List.of(Op.save("api_key", SecretWindowFixture.MARKER)));
        window = fx.loaded(dir);
        Workspace theirs = new Workspace();
        Environment other = new Environment();
        other.name = "Theirs";
        theirs.environments.add(other);
        WorkspaceIO.save(another, theirs);
        home = System.getProperty("user.home");
        System.setProperty("user.home", another.getAbsolutePath());
    }

    @AfterEach
    void close() {
        System.setProperty("user.home", home);
        fx.close();
    }

    private void waitUntilTheirs() throws Exception {
        fx.await("the other project is shown", () -> workspace(window).environments.stream().anyMatch(e -> e.name.equals("Theirs")));
        fx.settle(window);
    }

    @Test
    @DisplayName("a plain edit typed while the other project is being read is written to its own project")
    void plainEditDuringTheRead() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            try {
                call(window, "onProjectReaimed");
                SecretWindowFixture.awaitReaders();
                ((JTextField) field(window, "urlField")).setText("http://127.0.0.1:1/typed-during-the-read");
            } catch (Exception ex) {
                throw new IllegalStateException(ex);
            }
        });
        waitUntilTheirs();
        assertThat(((javax.swing.Timer) field(window, "saveDebounce")).isRunning()).as("nothing is left to be saved into the other project").isFalse();
        fx.settle(window);
        assertThat(Files.readString(another.toPath().resolve(WorkspaceIO.FILENAME))).as("not in the other project")
                .doesNotContain("typed-during-the-read");
        assertThat(Files.readString(file(dir))).as("in its own").contains("typed-during-the-read");
    }

    @Test
    @DisplayName("the save lane held for 2 s (a keychain prompt behind a token) does not hold the event thread at a re-aim with nothing to save")
    void cleanReaimDoesNotFreeze() throws Exception {
        ((SaveLane) field(null, "SAVES")).save(() -> sleep(2000));
        long[] worst = new long[1];
        SwingUtilities.invokeAndWait(() -> {
            try {
                call(window, "onProjectReaimed");
            } catch (Exception ex) {
                throw new IllegalStateException(ex);
            }
        });
        SecretWindowFixture.awaitReaders();
        for (int i = 0; i < 20; i++) {
            long t = System.nanoTime();
            SwingUtilities.invokeAndWait(() -> { });
            worst[0] = Math.max(worst[0], (System.nanoTime() - t) / 1_000_000);
        }
        waitUntilTheirs();
        assertThat(worst[0]).isLessThan(1000);
    }

    @Test
    @DisplayName("the save lane held for longer than any wait: the secret edit's write is still not refused by the re-aim")
    void slowLaneSecretEdit() throws Exception {
        Environment env = workspace(window).active();
        List<VariableEdits.Row> rows = VariableEdits.rows(env);
        rows.stream().filter(r -> "api_key".equals(r.name)).findFirst().orElseThrow().name = "service_key";
        SwingUtilities.invokeAndWait(() -> {
            try {
                call(window, "onProjectReaimed");
                SecretWindowFixture.awaitReaders();
                ((SaveLane) field(null, "SAVES")).save(() -> sleep(6000));
            } catch (Exception ex) {
                throw new IllegalStateException(ex);
            }
            window.applyVariableEdits(env, VariableEdits.plan(env, rows));
        });
        fx.settle(window);
        waitUntilTheirs();
        assertThat(Files.readString(file(dir))).contains("\"service_key\"");
        assertThat(fx.noticed).isEmpty();
    }

    private static void sleep(long ms) {
        try {
            Thread.sleep(ms);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
