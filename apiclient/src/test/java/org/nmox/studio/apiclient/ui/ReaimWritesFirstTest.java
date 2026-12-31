package org.nmox.studio.apiclient.ui;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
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

    /** Keeps the save lane busy, as a token's write behind a keychain prompt does, until the test lets it go. */
    private static CountDownLatch laneHeld() throws Exception {
        CountDownLatch goOn = new CountDownLatch(1);
        ((SaveLane) field(null, "SAVES")).save(() -> {
            try {
                goOn.await(30, TimeUnit.SECONDS);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        });
        return goOn;
    }

    /** The longest the event thread took to answer, in milliseconds, over several turns. */
    private static long slowestTurn() throws Exception {
        long worst = 0;
        for (int i = 0; i < 20; i++) {
            long t = System.nanoTime();
            SwingUtilities.invokeAndWait(() -> { });
            worst = Math.max(worst, (System.nanoTime() - t) / 1_000_000);
        }
        return worst;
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

    /** Types, and leaves the edit as the "changed on disk" balloon does: on screen, with no save waiting for it. */
    private void heldEdit(String typed) throws Exception {
        ((JTextField) field(window, "urlField")).setText(typed);
        ((javax.swing.Timer) field(window, "saveDebounce")).stop();
        java.lang.reflect.Field held = ApiClientTopComponent.class.getDeclaredField("editsHeld");
        held.setAccessible(true);
        held.setBoolean(window, true);
    }

    @org.junit.jupiter.params.ParameterizedTest(name = "{0}")
    @org.junit.jupiter.params.provider.ValueSource(strings = {"onProjectReaimed", "componentClosed"})
    @DisplayName("edits that the balloon said are unsaved go through the save when the window leaves them")
    void heldEditsAreNotDropped(String leaving) throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            try {
                heldEdit("http://127.0.0.1:1/held-by-the-balloon");
                call(window, leaving);
            } catch (Exception ex) {
                throw new IllegalStateException(ex);
            }
        });
        SecretWindowFixture.awaitReaders();
        fx.settle(window);
        assertThat(Files.readString(file(dir))).contains("held-by-the-balloon");
    }

    @Test
    @DisplayName("a held save lane (a keychain prompt behind a token) does not hold the event thread at a re-aim with nothing to save")
    void cleanReaimDoesNotFreeze() throws Exception {
        CountDownLatch goOn = laneHeld();
        SwingUtilities.invokeAndWait(() -> {
            try {
                call(window, "onProjectReaimed");
            } catch (Exception ex) {
                throw new IllegalStateException(ex);
            }
        });
        SecretWindowFixture.awaitReaders();
        long worst = slowestTurn();
        goOn.countDown();
        waitUntilTheirs();
        assertThat(worst).isLessThan(1000);
    }

    @Test
    @DisplayName("the save lane held for longer than any wait: the secret edit's write is still not refused by the re-aim")
    void slowLaneSecretEdit() throws Exception {
        Environment env = workspace(window).active();
        List<VariableEdits.Row> rows = VariableEdits.rows(env);
        rows.stream().filter(r -> "api_key".equals(r.name)).findFirst().orElseThrow().name = "service_key";
        CountDownLatch[] goOn = new CountDownLatch[1];
        SwingUtilities.invokeAndWait(() -> {
            try {
                call(window, "onProjectReaimed");
                SecretWindowFixture.awaitReaders();
                goOn[0] = laneHeld();
            } catch (Exception ex) {
                throw new IllegalStateException(ex);
            }
            window.applyVariableEdits(env, VariableEdits.plan(env, rows));
        });
        fx.await("the edit's write is on the lane and the bind may go on", () -> window.secretHold == 0);
        slowestTurn(); // whoever only waits for a while has given up by now, and bound
        goOn[0].countDown();
        fx.settle(window);
        waitUntilTheirs();
        assertThat(Files.readString(file(dir))).contains("\"service_key\"");
        assertThat(fx.noticed).isEmpty();
    }
}
