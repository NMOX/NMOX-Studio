package org.nmox.studio.apiclient.ui;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.nmox.studio.apiclient.api.SecretVariables.Op;
import org.nmox.studio.apiclient.api.StoredSecrets;
import org.nmox.studio.apiclient.api.VariableEdits;
import org.nmox.studio.apiclient.model.ApiModel.Environment;
import org.nmox.studio.apiclient.model.ApiModel.Request;
import org.nmox.studio.apiclient.model.ApiModel.Workspace;
import org.nmox.studio.core.util.AtomicFiles;

import static org.assertj.core.api.Assertions.assertThat;
import static org.nmox.studio.apiclient.ui.SecretWindowFixture.MARKER;
import static org.nmox.studio.apiclient.ui.SecretWindowFixture.call;
import static org.nmox.studio.apiclient.ui.SecretWindowFixture.field;
import static org.nmox.studio.apiclient.ui.SecretWindowFixture.file;
import static org.nmox.studio.apiclient.ui.SecretWindowFixture.strip;
import static org.nmox.studio.apiclient.ui.SecretWindowFixture.workspace;

/**
 * An edit to a secret variable has two halves, the keychain's and the
 * file's, and a review measured what the first cut's order cost: the
 * keychain changed at once, the file 800 ms later, and a write that was
 * refused (the file had changed on disk) or failed left a secret with no
 * value anywhere. These tests drive the REAL window through each such edit
 * with the write refused, failed, or impossible (a read-only workspace),
 * and then look for the value.
 *
 * <p>The order they hold: values are SAVED to the keychain first, then the
 * file is written, and only a write that succeeded lets anything be
 * DELETED from the keychain.
 */
class SecretEditsWindowTest {

    @TempDir
    Path personal;
    @TempDir
    File dir;

    private SecretWindowFixture fx;

    @BeforeEach
    void isolate() throws Exception {
        fx = new SecretWindowFixture(personal);
    }

    @AfterEach
    void restore() {
        fx.close();
    }

    // ---- the fixture ----

    /** A workspace whose secret has a value here and has been sent to its own host before. */
    private ApiClientTopComponent windowWithSecret() throws Exception {
        Environment e = fx.workspaceOnDisk(dir, "/pets");
        StoredSecrets.written(dir, e.id, List.of(Op.save("api_key", MARKER)));
        StoredSecrets.allow(dir, e.id, "api_key", fx.host());
        return fx.loaded(dir);
    }

    /** A teammate's change lands in the file while the window is open: the next write over it is refused. */
    private void changeOnDisk() throws Exception {
        String json = Files.readString(file(dir), StandardCharsets.UTF_8);
        String theirs = json.replace("\"Pets\"", "\"Pets (renamed by a teammate)\"");
        assertThat(theirs).isNotEqualTo(json);
        Files.writeString(file(dir), theirs, StandardCharsets.UTF_8);
    }

    private static VariableEdits.Row row(List<VariableEdits.Row> rows, String name) {
        return rows.stream().filter(r -> name.equals(r.name)).findFirst().orElseThrow();
    }

    private static final String REFUSED = ".nmoxapi.json had changed on disk, so the change to the secret variables"
            + " was not written. The file was read again as it is now.";
    private static final String STILL_THERE = " Nothing was removed from this machine’s keychain."
            + " These secret variables still have their values there: api_key.";

    /** After a refused write: the file as the teammate left it, the secret back in the model, its value where it was. */
    private void assertNothingWasLost(ApiClientTopComponent window, String saidAfterRefusal) throws Exception {
        String onDisk = Files.readString(file(dir), StandardCharsets.UTF_8);
        assertThat(onDisk).as("the teammate's file was not written over")
                .contains("Pets (renamed by a teammate)").contains("\"secrets\"").doesNotContain(MARKER);
        Environment now = workspace(window).active();
        assertThat(now.name).isEqualTo("Local");
        assertThat(now.secrets).as("the reload brought the secret back").containsExactly("api_key");
        assertThat(StoredSecrets.slot(dir, now.id, "api_key")).as("and its value is still in the keychain")
                .isEqualTo(MARKER);
        assertThat(fx.noticed).as("said in words, and where the value is")
                .containsExactly("API Studio can't save its workspace | " + saidAfterRefusal);
        assertThat(strip(window)).isEqualTo(saidAfterRefusal);

        fx.send(window);
        assertThat(fx.seen).as("the secret still sends").containsExactly("/pets?key=" + MARKER + " | " + MARKER + " | null");
    }

    // ---- a refused write, for each edit that removes something ----

    @Test
    @DisplayName("refused write, Secret unticked: the keychain delete does not run, and the reloaded secret still has its value")
    void untickWithARefusedWriteLosesNothing() throws Exception {
        ApiClientTopComponent window = windowWithSecret();
        Environment env = workspace(window).active();
        changeOnDisk();
        List<VariableEdits.Row> rows = VariableEdits.rows(env);
        row(rows, "api_key").secret = false; // the panel, after the confirmation
        row(rows, "api_key").value = MARKER; // ... and after fetching it

        fx.onEdt(window, () -> window.applyVariableEdits(env, VariableEdits.plan(env, rows)));
        fx.settle(window);

        assertNothingWasLost(window, REFUSED + STILL_THERE);
    }

    @Test
    @DisplayName("refused write, secret renamed: the old name keeps its value, and the words say where the copy is")
    void renameWithARefusedWriteLosesNothing() throws Exception {
        ApiClientTopComponent window = windowWithSecret();
        Environment env = workspace(window).active();
        changeOnDisk();
        List<VariableEdits.Row> rows = VariableEdits.rows(env);
        row(rows, "api_key").name = "service_key";

        fx.onEdt(window, () -> window.applyVariableEdits(env, VariableEdits.plan(env, rows)));
        fx.settle(window);

        assertNothingWasLost(window, REFUSED + STILL_THERE
                + " The values set in this edit are in this machine’s keychain: service_key.");
    }

    @Test
    @DisplayName("refused write, a name renamed away and reused in the same edit: the name the file still lists gets its old value back")
    void aReusedNameGetsItsValueBackOnARefusedWrite() throws Exception {
        ApiClientTopComponent window = windowWithSecret();
        Environment env = workspace(window).active();
        changeOnDisk();
        List<VariableEdits.Row> rows = new ArrayList<>(VariableEdits.rows(env));
        row(rows, "api_key").name = "service_key";
        VariableEdits.Row reused = new VariableEdits.Row(null, false, "another-value-9");
        reused.name = "api_key";
        reused.secret = true;
        rows.add(reused);

        fx.onEdt(window, () -> window.applyVariableEdits(env, VariableEdits.plan(env, rows)));
        fx.settle(window);

        // the edit wrote the new value over api_key's slot before the file
        // was tried; the file was refused and still means the OLD api_key
        assertNothingWasLost(window, REFUSED
                + " The values set in this edit are in this machine’s keychain: service_key.");
    }

    @Test
    @DisplayName("refused write, secret's row removed: the keychain delete does not run")
    void removedRowWithARefusedWriteLosesNothing() throws Exception {
        ApiClientTopComponent window = windowWithSecret();
        Environment env = workspace(window).active();
        changeOnDisk();
        List<VariableEdits.Row> rows = new ArrayList<>(VariableEdits.rows(env));
        rows.remove(row(rows, "api_key"));

        fx.onEdt(window, () -> window.applyVariableEdits(env, VariableEdits.plan(env, rows)));
        fx.settle(window);

        assertNothingWasLost(window, REFUSED + STILL_THERE);
    }

    @Test
    @DisplayName("refused write, environment deleted: its secrets keep their values, and the reload brings the environment back")
    void removedEnvironmentWithARefusedWriteLosesNothing() throws Exception {
        ApiClientTopComponent window = windowWithSecret();
        Environment env = workspace(window).active();
        changeOnDisk();

        fx.onEdt(window, () -> window.removeEnvironment(env));
        fx.settle(window);

        assertNothingWasLost(window, REFUSED + STILL_THERE);
    }

    // ---- a failed write ----

    @Test
    @DisplayName("failed write, Secret unticked: nothing is deleted, and the words say the value is still in the keychain")
    void untickWithAFailedWriteLosesNothing() throws Exception {
        ApiClientTopComponent window = windowWithSecret();
        Environment env = workspace(window).active();
        String before = Files.readString(file(dir), StandardCharsets.UTF_8);
        window.fileWriter = (target, content) -> {
            throw new java.io.IOException("No space left on device");
        };
        List<VariableEdits.Row> rows = VariableEdits.rows(env);
        row(rows, "api_key").secret = false;
        row(rows, "api_key").value = MARKER;

        fx.onEdt(window, () -> window.applyVariableEdits(env, VariableEdits.plan(env, rows)));
        fx.settle(window);

        assertThat(Files.readString(file(dir), StandardCharsets.UTF_8)).as("the file is as it was").isEqualTo(before);
        assertThat(StoredSecrets.slot(dir, env.id, "api_key")).as("the only durable copy is still there")
                .isEqualTo(MARKER);
        String words = ".nmoxapi.json could not be written, so the change to the secret variables is on screen only."
                + STILL_THERE;
        assertThat(fx.noticed).containsExactly("API Studio can't save its workspace | " + words);
        assertThat(strip(window)).isEqualTo(words);
    }

    @Test
    @DisplayName("failed write, new value typed for a secret: the words say the value reached the keychain")
    void aNewValueWithAFailedWriteIsSaidToBeStored() throws Exception {
        ApiClientTopComponent window = windowWithSecret();
        Environment env = workspace(window).active();
        window.fileWriter = (target, content) -> {
            throw new java.io.IOException("Read-only file system");
        };
        List<VariableEdits.Row> rows = VariableEdits.rows(env);
        row(rows, "api_key").value = "rotated-key-2";

        fx.onEdt(window, () -> window.applyVariableEdits(env, VariableEdits.plan(env, rows)));
        fx.settle(window);

        assertThat(StoredSecrets.slot(dir, env.id, "api_key")).isEqualTo("rotated-key-2");
        assertThat(strip(window)).isEqualTo(
                ".nmoxapi.json could not be written, so the change to the secret variables is on screen only."
                + " The values set in this edit are in this machine’s keychain: api_key.");
    }

    @Test
    @DisplayName("a keychain that did not keep the value: the file is NOT written without it, the variable is plain again, and the words say so")
    void aKeychainThatKeptNothingLeavesTheFileAlone() throws Exception {
        ApiClientTopComponent window = windowWithSecret();
        Environment env = workspace(window).active();
        fx.onEdt(window, () -> env.variables.put("token", "plain-token-value"));
        fx.save(window);
        assertThat(Files.readString(file(dir), StandardCharsets.UTF_8)).contains("plain-token-value");
        // from here the platform's own Keyring, over a provider that takes a save and keeps nothing
        org.nmox.studio.apiclient.api.RecordingKeyring.reset();
        org.nmox.studio.apiclient.api.MemoryKeyring.restore(true);
        org.nmox.studio.apiclient.api.RecordingKeyring.dropSaves = true;
        try {
            List<VariableEdits.Row> rows = VariableEdits.rows(env);
            row(rows, "token").secret = true;

            fx.onEdt(window, () -> {
                window.applyVariableEdits(env, VariableEdits.plan(env, rows));
                // and the debounce fires while the keychain is still being asked (a
                // prompt can outlast its 800 ms): that save is held, and must be DROPPED
                try {
                    SecretWindowFixture.call(window, "save");
                } catch (Exception ex) {
                    throw new IllegalStateException(ex);
                }
            });
            fx.settle(window);

            assertThat(Files.readString(file(dir), StandardCharsets.UTF_8))
                    .as("the only copy of the value is still in the file").contains("plain-token-value");
            Environment now = workspace(window).active();
            assertThat(now.variables).containsEntry("token", "plain-token-value");
            assertThat(now.secrets).as("not a secret with no value anywhere").doesNotContain("token");
            assertThat(strip(window)).isEqualTo("The change to the secret variables could not be stored on this"
                    + " machine, so it was not applied and the file was not written.");
        } finally {
            org.nmox.studio.apiclient.api.RecordingKeyring.reset();
            org.nmox.studio.apiclient.api.MemoryKeyring.force();
        }
    }

    // ---- the order, seen from inside the write ----

    @Test
    @DisplayName("the order: a value is in the keychain BEFORE the file drops it, and leaves the keychain only AFTER the file has it")
    void savesBeforeTheWriteDeletesAfter() throws Exception {
        ApiClientTopComponent window = windowWithSecret();
        Environment env = workspace(window).active();
        fx.onEdt(window, () -> env.variables.put("token", "plain-token-value"));
        fx.save(window);
        // what the keychain held at the moment each write of the file began
        List<String> atWrite = java.util.Collections.synchronizedList(new ArrayList<>());
        window.fileWriter = (target, content) -> {
            atWrite.add("token=" + StoredSecrets.slot(dir, env.id, "token")
                    + " api_key=" + StoredSecrets.slot(dir, env.id, "api_key")
                    + " file-holds-token-value=" + content.contains("plain-token-value")
                    + " file-holds-api-key-value=" + content.contains(MARKER));
            AtomicFiles.writeString(target, content);
        };

        // one edit, both directions: token becomes a secret, api_key becomes plain
        List<VariableEdits.Row> rows = VariableEdits.rows(env);
        row(rows, "token").secret = true;
        row(rows, "api_key").secret = false;
        row(rows, "api_key").value = MARKER;
        fx.onEdt(window, () -> window.applyVariableEdits(env, VariableEdits.plan(env, rows)));
        fx.settle(window);

        assertThat(atWrite).as("one write, made by the edit itself").containsExactly(
                "token=plain-token-value api_key=" + MARKER
                + " file-holds-token-value=false file-holds-api-key-value=true");
        assertThat(StoredSecrets.slot(dir, env.id, "api_key")).as("deleted once the file had it").isEmpty();
        assertThat(StoredSecrets.slot(dir, env.id, "token")).isEqualTo("plain-token-value");
        assertThat(fx.noticed).as("and the one thing the edit cannot do is said: git remembers").containsExactly(history("token"));
    }

    /** What ticking Secret says about a value the file held as plain text until now. */
    private static String history(String names) {
        return "A value that was in .nmoxapi.json is now a secret | From now on the file records only the name: "
                + names + ". The old value stays in the file’s history if it was ever committed; if it was,"
                + " replace the credential at its provider.";
    }

    @Test
    @DisplayName("ticking Secret on a value the file held says what the tick cannot undo; a secret that was never plain says nothing")
    void tickingSecretOnAFiledValueNamesTheHistory() throws Exception {
        ApiClientTopComponent window = windowWithSecret();
        Environment env = workspace(window).active();
        fx.onEdt(window, () -> {
            env.variables.put("db_password", "hunter2-in-the-file");
            env.variables.put("region", "eu-west-1");
        });
        fx.save(window);
        assertThat(Files.readString(file(dir), StandardCharsets.UTF_8)).as("the fixture: it is in the file")
                .contains("hunter2-in-the-file");

        // a brand-new secret, a new value for an old one, a plain edit: none was ever plain text in the file
        List<VariableEdits.Row> fresh = VariableEdits.rows(env);
        VariableEdits.Row added = new VariableEdits.Row(null, false, "never-in-the-file");
        added.name = "new_key";
        added.secret = true;
        fresh.add(added);
        row(fresh, "api_key").value = "rotated-key-2";
        row(fresh, "region").value = "eu-central-1";
        fx.onEdt(window, () -> window.applyVariableEdits(env, VariableEdits.plan(env, fresh)));
        fx.settle(window);
        assertThat(fx.noticed).isEmpty();

        List<VariableEdits.Row> ticked = VariableEdits.rows(env);
        row(ticked, "db_password").secret = true;
        fx.onEdt(window, () -> window.applyVariableEdits(env, VariableEdits.plan(env, ticked)));
        fx.settle(window);

        assertThat(fx.noticed).containsExactly(history("db_password"));
        assertThat(Files.readString(file(dir), StandardCharsets.UTF_8)).doesNotContain("hunter2-in-the-file");
    }

    // ---- the first secret of an environment ----

    /** A workspace whose environment has no secret yet: the file keeps no id for it, so each load mints one. */
    private ApiClientTopComponent windowWithNoSecretYet() throws Exception {
        fx.workspaceOnDisk(dir, "/pets");
        Workspace w = org.nmox.studio.apiclient.api.WorkspaceIO.load(dir);
        w.environments.get(0).secrets.clear();
        Request r = w.collections.get(0).requests.get(0);
        r.url = "{{base_url}}/pets";
        r.headers.clear();
        org.nmox.studio.apiclient.api.WorkspaceIO.save(dir, w);
        assertThat(Files.readString(file(dir), StandardCharsets.UTF_8)).as("the fixture: no secret, so no id")
                .doesNotContain("\"secrets\"");
        return fx.loaded(dir);
    }

    private static List<VariableEdits.Row> withFirstSecret(Environment env) {
        List<VariableEdits.Row> rows = new ArrayList<>(VariableEdits.rows(env));
        VariableEdits.Row added = new VariableEdits.Row(null, false, MARKER);
        added.name = "api_key";
        added.secret = true;
        rows.add(added);
        return rows;
    }

    @Test
    @DisplayName("W5: an environment's FIRST secret and a refused write: the value is taken back out of the keychain, and the notice says it was not kept")
    void theFirstSecretWithARefusedWriteIsNotKept() throws Exception {
        ApiClientTopComponent window = windowWithNoSecretYet();
        Environment env = workspace(window).active();
        String editId = env.id;
        assertThat(org.nmox.studio.apiclient.api.WorkspaceIO.holdsEnvironment(dir, editId))
                .as("the file has never heard of this id").isFalse();
        // what the keychain held when the write was tried: the store did happen first
        List<String> atWrite = java.util.Collections.synchronizedList(new ArrayList<>());
        window.fileWriter = (target, content) -> {
            atWrite.add(StoredSecrets.slot(dir, editId, "api_key"));
            AtomicFiles.writeString(target, content);
        };
        changeOnDisk();

        fx.onEdt(window, () -> window.applyVariableEdits(env, VariableEdits.plan(env, withFirstSecret(env))));
        fx.settle(window);

        Environment now = workspace(window).active();
        assertThat(now.id).as("the reload minted another id: nothing would ever have read the old slot")
                .isNotEqualTo(editId);
        assertThat(now.secrets).isEmpty();
        assertThat(StoredSecrets.slot(dir, editId, "api_key")).as("so the value was taken back out").isEmpty();
        assertThat(org.nmox.studio.apiclient.api.StoredSecrets.defined(dir, editId)).isEmpty();
        String words = REFUSED + " The values set in this edit were not kept: api_key. Set them again.";
        assertThat(fx.noticed).containsExactly("API Studio can't save its workspace | " + words);
        assertThat(strip(window)).isEqualTo(words).doesNotContain("are in this machine’s keychain");
        assertThat(SecretWindowFixture.everythingUnder(personal)).doesNotContain(MARKER);
        assertThat(atWrite).as("a refused write never reached the writer").isEmpty();
    }

    @Test
    @DisplayName("an environment's first secret and a FAILED write: not kept either, and said; with the id in the file the value stays and is said to")
    void theFirstSecretWithAFailedWriteIsNotKept() throws Exception {
        ApiClientTopComponent window = windowWithNoSecretYet();
        Environment env = workspace(window).active();
        List<String> atWrite = java.util.Collections.synchronizedList(new ArrayList<>());
        window.fileWriter = (target, content) -> {
            atWrite.add(StoredSecrets.slot(dir, env.id, "api_key"));
            throw new java.io.IOException("No space left on device");
        };

        fx.onEdt(window, () -> window.applyVariableEdits(env, VariableEdits.plan(env, withFirstSecret(env))));
        fx.settle(window);

        assertThat(atWrite).as("the value was in the keychain before the file was tried").containsExactly(MARKER);
        assertThat(StoredSecrets.slot(dir, env.id, "api_key")).as("and is not there now").isEmpty();
        assertThat(strip(window)).isEqualTo(
                ".nmoxapi.json could not be written, so the change to the secret variables is on screen only."
                + " The values set in this edit were not kept: api_key. Set them again.");
    }

    @Test
    @DisplayName("a refused write where the file DOES hold the environment's id: a new secret's value stays in the keychain, as the notice says")
    void aLaterSecretWithARefusedWriteIsKept() throws Exception {
        ApiClientTopComponent window = windowWithSecret();
        Environment env = workspace(window).active();
        assertThat(org.nmox.studio.apiclient.api.WorkspaceIO.holdsEnvironment(dir, env.id)).isTrue();
        changeOnDisk();
        List<VariableEdits.Row> rows = new ArrayList<>(VariableEdits.rows(env));
        VariableEdits.Row added = new VariableEdits.Row(null, false, "second-secret-value");
        added.name = "second_key";
        added.secret = true;
        rows.add(added);

        fx.onEdt(window, () -> window.applyVariableEdits(env, VariableEdits.plan(env, rows)));
        fx.settle(window);

        assertThat(workspace(window).active().id).as("the id came back from the file").isEqualTo(env.id);
        assertThat(strip(window)).doesNotContain("were not kept");
        assertThat(StoredSecrets.slot(dir, env.id, "api_key")).isEqualTo(MARKER);
    }

    // ---- a read-only workspace ----

    private static final String READ_ONLY = "Nothing was changed. A secret variable cannot be stored, renamed,"
            + " removed or made plain while .nmoxapi.json is read-only here: that file keeps its name.";

    /** A file one version ahead of this build: bound read-only. */
    private ApiClientTopComponent readOnlyWindow(String value) throws Exception {
        Environment e = fx.workspaceOnDisk(dir, "/pets", org.nmox.studio.apiclient.api.WorkspaceIO.FORMAT_VERSION + 1);
        if (value != null) {
            StoredSecrets.written(dir, e.id, List.of(Op.save("api_key", value)));
            StoredSecrets.allow(dir, e.id, "api_key", fx.host());
        }
        ApiClientTopComponent window = fx.loaded(dir);
        assertThat((boolean) field(window, "workspaceReadOnly")).as("the fixture is read-only").isTrue();
        return window;
    }

    @Test
    @DisplayName("read-only: an import that brings a secret is refused BEFORE anything changes, and no report claims a store")
    void aReadOnlyImportIsRefusedAndClaimsNothing() throws Exception {
        ApiClientTopComponent window = readOnlyWindow(null);
        Workspace w = workspace(window);
        Request r = new Request();
        r.name = "x";
        r.url = "http://127.0.0.1:" + fx.port + "/x?t={{stripe_token}}";
        Map<String, String> vars = new LinkedHashMap<>();
        vars.put("stripe_token", MARKER);

        fx.onEdt(window, () -> window.importExport.applyCollectionImport("Stripe", new ArrayList<>(List.of(r)), vars,
                List.of(), false));
        fx.settle(window);

        String words = "Not imported. This import brings secret variables (stripe_token), and they cannot be stored"
                + " while .nmoxapi.json is read-only here: that file keeps their names.";
        assertThat(strip(window)).isEqualTo(words);
        assertThat(fx.noticed).hasSize(1).first().asString().endsWith(" | " + words);
        assertThat(fx.reported).as("no report: above all not one that says 'Stored as secret variables'").isEmpty();
        assertThat(w.collections).as("nothing was imported").hasSize(1);
        for (Environment env : w.environments) {
            assertThat(env.secrets).doesNotContain("stripe_token");
            assertThat(env.variables).doesNotContainKey("stripe_token");
            assertThat(StoredSecrets.slot(dir, env.id, "stripe_token")).isEmpty();
        }
        assertThat(SecretWindowFixture.everythingUnder(personal)).doesNotContain(MARKER);
    }

    @Test
    @DisplayName("read-only: a new value typed for a secret is refused in words; the keychain keeps the old one and says so")
    void aReadOnlyValueEditIsRefused() throws Exception {
        ApiClientTopComponent window = readOnlyWindow("OLD-REVOKED-KEY");
        Environment env = workspace(window).active();
        List<VariableEdits.Row> rows = VariableEdits.rows(env);
        row(rows, "api_key").value = "NEW-KEY-typed";

        fx.onEdt(window, () -> window.applyVariableEdits(env, VariableEdits.plan(env, rows)));
        fx.settle(window);

        assertThat(strip(window)).as("refused, not silently skipped").isEqualTo(READ_ONLY);
        assertThat(fx.noticed).hasSize(1).first().asString().endsWith(" | " + READ_ONLY);
        assertThat(StoredSecrets.slot(dir, env.id, "api_key")).isEqualTo("OLD-REVOKED-KEY");
    }

    @Test
    @DisplayName("read-only: ticking Secret does not drop the value from memory; unticking, renaming and removing are refused too")
    void aReadOnlyTickKeepsTheValueInMemory() throws Exception {
        ApiClientTopComponent window = readOnlyWindow("kept-in-keychain");
        Environment env = workspace(window).active();
        assertThat(env.variables).containsKey("base_url");
        String baseUrl = env.variables.get("base_url");

        // tick Secret on a plain variable
        List<VariableEdits.Row> tick = VariableEdits.rows(env);
        row(tick, "base_url").secret = true;
        fx.onEdt(window, () -> window.applyVariableEdits(env, VariableEdits.plan(env, tick)));
        fx.settle(window);
        assertThat(env.variables).as("still in the model: nowhere else holds it").containsEntry("base_url", baseUrl);
        assertThat(env.secrets).containsExactly("api_key");
        assertThat(StoredSecrets.slot(dir, env.id, "base_url")).isEmpty();

        // untick, rename, remove the row
        List<VariableEdits.Row> untick = VariableEdits.rows(env);
        row(untick, "api_key").secret = false;
        row(untick, "api_key").value = "kept-in-keychain";
        List<VariableEdits.Row> rename = VariableEdits.rows(env);
        row(rename, "api_key").name = "other";
        List<VariableEdits.Row> remove = new ArrayList<>(VariableEdits.rows(env));
        remove.remove(row(remove, "api_key"));
        for (List<VariableEdits.Row> rows : List.of(untick, rename, remove)) {
            fx.onEdt(window, () -> window.applyVariableEdits(env, VariableEdits.plan(env, rows)));
            fx.settle(window);
            assertThat(env.secrets).containsExactly("api_key");
            assertThat(env.variables).doesNotContainKey("api_key").doesNotContainValue("kept-in-keychain");
            assertThat(StoredSecrets.slot(dir, env.id, "api_key")).isEqualTo("kept-in-keychain");
        }
        // and the environment itself
        fx.onEdt(window, () -> window.removeEnvironment(env));
        fx.settle(window);
        assertThat(workspace(window).environments).contains(env);
        assertThat(StoredSecrets.slot(dir, env.id, "api_key")).isEqualTo("kept-in-keychain");

        assertThat(fx.noticed).as("each refusal was said").hasSize(5)
                .allSatisfy(notice -> assertThat(notice).endsWith(" | " + READ_ONLY));
    }

    @Test
    @DisplayName("read-only: an edit that touches no secret is not refused as one")
    void aReadOnlyPlainEditIsNotASecretRefusal() throws Exception {
        ApiClientTopComponent window = readOnlyWindow("kept");
        Environment env = workspace(window).active();
        List<VariableEdits.Row> rows = VariableEdits.rows(env);
        row(rows, "base_url").value = "http://localhost:9";

        fx.onEdt(window, () -> window.applyVariableEdits(env, VariableEdits.plan(env, rows)));
        fx.settle(window);

        assertThat(fx.noticed).isEmpty();
        assertThat(strip(window)).isNotEqualTo(READ_ONLY);
    }

    // ---- a reload while the dialog is open, or while an edit is under way ----

    @Test
    @DisplayName("the Variables dialog was open while the workspace was reloaded: OK is refused in words and nothing is stored")
    void aStaleDialogIsRefused() throws Exception {
        ApiClientTopComponent window = windowWithSecret();
        Workspace opened = workspace(window);
        Environment env = opened.active();
        List<VariableEdits.Row> rows = VariableEdits.rows(env);
        row(rows, "api_key").value = "typed-into-a-stale-dialog";

        // the file pulse, or a re-aim, replaces the workspace under the open dialog
        fx.onEdt(window, () -> {
            try {
                call(window, "loadWorkspace");
            } catch (Exception ex) {
                throw new IllegalStateException(ex);
            }
        });
        fx.settle(window);
        assertThat(workspace(window)).isNotSameAs(opened);
        fx.onEdt(window, () -> window.closeVariables(opened, env, VariableEdits.plan(env, rows)));
        fx.settle(window);

        String words = "These edits were not applied: the workspace was reloaded while the dialog was open."
                + " Open Variables… again.";
        assertThat(strip(window)).isEqualTo(words);
        assertThat(fx.noticed).containsExactly("Variables for \"Local\" | " + words);
        assertThat(StoredSecrets.slot(dir, env.id, "api_key")).as("the keychain was not touched").isEqualTo(MARKER);
    }

    @Test
    @DisplayName("a reload that lands while a secret edit is on its way to the keychain waits for it: the edit is written, then read back")
    void aReloadDuringASecretEditWaitsForIt() throws Exception {
        ApiClientTopComponent window = windowWithSecret();
        Workspace edited = workspace(window);
        Environment env = edited.active();
        fx.onEdt(window, () -> env.variables.put("token", "soon-secret-value"));
        fx.save(window);
        List<VariableEdits.Row> rows = VariableEdits.rows(env);
        row(rows, "token").secret = true;

        // in ONE turn of the event thread: the edit, then a reload before the keychain lane has run
        int[] holdDuring = new int[1];
        fx.onEdt(window, () -> {
            window.applyVariableEdits(env, VariableEdits.plan(env, rows));
            try {
                holdDuring[0] = (int) field(window, "secretHold");
                call(window, "loadWorkspace");
            } catch (Exception ex) {
                throw new IllegalStateException(ex);
            }
            assertThat(workspace0(window)).as("the reload did not run ahead of the edit").isSameAs(edited);
        });
        fx.settle(window);

        assertThat(holdDuring[0]).isEqualTo(1);
        assertThat((int) field(window, "secretHold")).isZero();
        Workspace now = workspace(window);
        assertThat(now).as("then the reload ran").isNotSameAs(edited);
        assertThat(now.active().secrets).as("and read the edit back").containsExactlyInAnyOrder("api_key", "token");
        assertThat(Files.readString(file(dir), StandardCharsets.UTF_8)).doesNotContain("soon-secret-value");
        assertThat(StoredSecrets.slot(dir, env.id, "token")).isEqualTo("soon-secret-value");
        assertThat(fx.noticed).containsExactly(history("token"));
    }

    private static Workspace workspace0(ApiClientTopComponent window) {
        try {
            return workspace(window);
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    @Test
    @DisplayName("two secret edits back to back are applied in order: the second waits for the first one's file write")
    void twoEditsInARowKeepTheirOrder() throws Exception {
        ApiClientTopComponent window = windowWithSecret();
        Environment env = workspace(window).active();
        List<VariableEdits.Row> first = VariableEdits.rows(env);
        row(first, "api_key").name = "service_key";

        fx.onEdt(window, () -> {
            window.applyVariableEdits(env, VariableEdits.plan(env, first));
            // the second edit is made against the model the first one left
            List<VariableEdits.Row> second = VariableEdits.rows(env);
            row(second, "service_key").name = "final_key";
            window.applyVariableEdits(env, VariableEdits.plan(env, second));
        });
        fx.settle(window);

        assertThat(env.secrets).containsExactly("final_key");
        assertThat(StoredSecrets.slot(dir, env.id, "final_key")).isEqualTo(MARKER);
        assertThat(StoredSecrets.slot(dir, env.id, "service_key")).isEmpty();
        assertThat(StoredSecrets.slot(dir, env.id, "api_key")).isEmpty();
        assertThat(StoredSecrets.hosts(dir, env.id, "final_key")).as("where it has been went with it, twice")
                .containsExactly(fx.host());
        assertThat(Files.readString(file(dir), StandardCharsets.UTF_8)).contains("final_key").doesNotContain(MARKER);
        assertThat(fx.noticed).isEmpty();
    }

    @Test
    @DisplayName("a project read before a secret edit and landing during it waits: the edit is written to the project it was made in")
    void aReaimThatLandsDuringASecretEditWaitsForIt(@TempDir File another) throws Exception {
        ApiClientTopComponent window = windowWithSecret();
        Workspace theirs = new Workspace();
        Environment other = new Environment();
        other.name = "Theirs";
        theirs.environments.add(other);
        org.nmox.studio.apiclient.api.WorkspaceIO.save(another, theirs);
        Environment env = workspace(window).active();
        List<VariableEdits.Row> rows = VariableEdits.rows(env);
        row(rows, "api_key").name = "service_key";
        String home = System.getProperty("user.home");
        System.setProperty("user.home", another.getAbsolutePath());
        try {
            // in ONE turn of the event thread: the aim moves, the read ends, and only then the edit begins
            fx.onEdt(window, () -> {
                try {
                    call(window, "onProjectReaimed");
                } catch (Exception ex) {
                    throw new IllegalStateException(ex);
                }
                SecretWindowFixture.awaitReaders();
                window.applyVariableEdits(env, VariableEdits.plan(env, rows));
            });
            fx.settle(window);
        } finally {
            System.setProperty("user.home", home);
        }

        assertThat(workspace(window).environments).extracting(e -> e.name).as("then the other project is shown")
                .containsExactly("Theirs");
        assertThat(Files.readString(file(dir), StandardCharsets.UTF_8)).contains("\"service_key\"");
        assertThat(StoredSecrets.slot(dir, env.id, "service_key")).isEqualTo(MARKER);
        assertThat(StoredSecrets.slot(dir, env.id, "api_key")).isEmpty();
        assertThat(fx.noticed).isEmpty();
    }
}
