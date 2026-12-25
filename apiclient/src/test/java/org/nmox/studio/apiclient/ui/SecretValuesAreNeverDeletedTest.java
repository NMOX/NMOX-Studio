package org.nmox.studio.apiclient.ui;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.nmox.studio.apiclient.api.MemoryKeyring;
import org.nmox.studio.apiclient.api.RecordingKeyring;
import org.nmox.studio.apiclient.api.SecretVariables.Op;
import org.nmox.studio.apiclient.api.StoredSecrets;
import org.nmox.studio.apiclient.api.WorkspaceIO;
import org.nmox.studio.apiclient.model.ApiModel.Environment;
import org.nmox.studio.apiclient.model.ApiModel.Workspace;

import static org.assertj.core.api.Assertions.assertThat;
import static org.nmox.studio.apiclient.ui.SecretWindowFixture.MARKER;
import static org.nmox.studio.apiclient.ui.SecretWindowFixture.file;

/**
 * The IDE deletes no secret value by itself.
 *
 * <p>A first cut emptied the keychain slot of a name the workspace file had
 * not listed for thirty days. A fourth review lost the only copy of a value
 * three ways, none of which anybody had asked for: the file was missing at
 * two loads thirty-one days apart, the file was malformed at two such
 * loads, and the machine's clock was wrong at the first of them. The
 * cleanup is gone, so there is no clock left to move: what is held here is
 * that no load, whatever it finds, sends the keychain a delete.
 */
class SecretValuesAreNeverDeletedTest {

    @TempDir
    Path personal;
    @TempDir
    File dir;

    private SecretWindowFixture fx;

    private interface Away {
        void run(Path file) throws Exception;
    }

    @BeforeEach
    void isolate() throws Exception {
        fx = new SecretWindowFixture(personal);
        RecordingKeyring.reset();
        MemoryKeyring.restore(true);
    }

    @AfterEach
    void restore() {
        RecordingKeyring.reset();
        MemoryKeyring.force();
        fx.close();
    }

    private void theValueOutlives(Away away) throws Exception {
        Environment onDisk = fx.workspaceOnDisk(dir, "/pets");
        StoredSecrets.written(dir, onDisk.id, List.of(Op.save("api_key", MARKER)));
        Path file = file(dir);
        byte[] keep = Files.readAllBytes(file);
        RecordingKeyring.forgetCalls();

        for (int load = 0; load < 3; load++) {
            away.run(file);
            fx.save(fx.loaded(dir));
        }

        assertThat(RecordingKeyring.calls()).extracting(RecordingKeyring.Call::kind).doesNotContain("delete");
        assertThat(StoredSecrets.slot(dir, onDisk.id, "api_key")).as("the only copy").isEqualTo(MARKER);

        Files.write(file, keep); // the branch, the merge or the typo is put right
        ApiClientTopComponent back = fx.loaded(dir);
        fx.send(back);
        assertThat(fx.seen).as("and it still works").containsExactly("/pets?key=" + MARKER + " | " + MARKER + " | null");
    }

    @Test
    @DisplayName("q3 missing: the file is not there at three loads; the value is, and is used when the file is back")
    void theFileIsMissing() throws Exception {
        theValueOutlives(Files::deleteIfExists);
    }

    @Test
    @DisplayName("q3 malformed: the file cannot be read at three loads; the value is still there")
    void theFileIsMalformed() throws Exception {
        theValueOutlives(file -> Files.writeString(file, "{ not json"));
    }

    @Test
    @DisplayName("q3 clock: the file is read and does not list the name at three loads, however long apart; the value is still there")
    void theFileStopsListingTheName() throws Exception {
        theValueOutlives(file -> {
            Workspace theirs = WorkspaceIO.load(dir);
            theirs.environments.get(0).secrets.clear();
            theirs.environments.get(0).secrets.add("another"); // so the environment keeps its id in the file
            WorkspaceIO.save(dir, theirs);
        });
    }

    @Test
    @DisplayName("the only deletes are the person's: removing the variable in Variables… empties its slot")
    void thePersonRemovesIt() throws Exception {
        Environment onDisk = fx.workspaceOnDisk(dir, "/pets");
        StoredSecrets.written(dir, onDisk.id, List.of(Op.save("api_key", MARKER)));
        ApiClientTopComponent window = fx.loaded(dir);
        Environment env = SecretWindowFixture.workspace(window).environments.get(0);
        var rows = org.nmox.studio.apiclient.api.VariableEdits.rows(env);
        rows.removeIf(r -> "api_key".equals(r.name));

        fx.onEdt(window, () -> window.applyVariableEdits(env,
                org.nmox.studio.apiclient.api.VariableEdits.plan(env, rows)));
        fx.settle(window);

        assertThat(StoredSecrets.slot(dir, onDisk.id, "api_key")).isEmpty();
    }
}
