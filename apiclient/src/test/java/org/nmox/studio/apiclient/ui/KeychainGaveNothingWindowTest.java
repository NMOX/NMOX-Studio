package org.nmox.studio.apiclient.ui;

import java.awt.event.FocusEvent;
import java.awt.event.FocusListener;
import java.io.File;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;
import javax.swing.JLabel;
import javax.swing.JPasswordField;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.nmox.studio.apiclient.api.ApiSecrets;
import org.nmox.studio.apiclient.api.MemoryKeyring;
import org.nmox.studio.apiclient.api.RecordingKeyring;
import org.nmox.studio.apiclient.api.SavedTokens;
import org.nmox.studio.apiclient.api.SecretLedger;
import org.nmox.studio.apiclient.api.SecretVariables.Op;
import org.nmox.studio.apiclient.api.StoredSecrets;
import org.nmox.studio.apiclient.api.VariableEdits;
import org.nmox.studio.apiclient.api.WorkspaceIO;
import org.nmox.studio.apiclient.model.ApiModel.AuthType;
import org.nmox.studio.apiclient.model.ApiModel.Environment;
import org.nmox.studio.apiclient.model.ApiModel.Request;
import org.nmox.studio.apiclient.model.ApiModel.Workspace;

import static org.assertj.core.api.Assertions.assertThat;
import static org.nmox.studio.apiclient.ui.SecretWindowFixture.field;
import static org.nmox.studio.apiclient.ui.SecretWindowFixture.strip;
import static org.nmox.studio.apiclient.ui.SecretWindowFixture.workspace;

/**
 * An empty answer from the keychain is not a cleared field.
 *
 * <p>A review had the keychain answer nothing ONCE (it was locked, or the
 * person denied its prompt), and the next ordinary save deleted the token
 * that was there: the window took what it had not been given for what the
 * person had emptied. The same shape was in a rename of a secret variable:
 * nothing was read, nothing was written under the new name, and the old
 * slot, the only copy, was deleted. The rule these tests hold: no slot is
 * emptied or deleted unless the value it held was read back from its new
 * place, or the person emptied it.
 */
class KeychainGaveNothingWindowTest {

    private static final String SAVED = "SAVED-TOKEN-7731";
    private static final String NOTE = "This request has a saved token or password, and the keychain did not give it."
            + " Unlock the keychain, or allow the access, and press Send; or type it again.";

    @TempDir
    Path personal;
    @TempDir
    File dir;

    private SecretWindowFixture fx;
    private Environment onDisk;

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

    /** One Bearer request whose token this window's own way of saving put in the keychain. */
    private String bearerWithASavedToken() throws Exception {
        onDisk = fx.workspaceOnDisk(dir, "/pets");
        Workspace w = WorkspaceIO.load(dir);
        Request r = w.collections.get(0).requests.get(0);
        r.url = "{{base_url}}/pets";
        r.headers.clear();
        r.authType = AuthType.BEARER;
        WorkspaceIO.save(dir, w);
        assertThat(SavedTokens.store(dir, r.id, SAVED, fx.host())).isEqualTo(SavedTokens.Result.SAVED);
        return r.id;
    }

    /** The window opened while every read answers nothing, and its first look-up over. */
    private ApiClientTopComponent openedWhileDenied() throws Exception {
        RecordingKeyring.denies = key -> true;
        ApiClientTopComponent window = fx.loaded(dir);
        fx.await("the look-up", () -> ((Set<?>) field(window, "hydratedAuth")).contains(
                SecretWindowFixture.first(window)));
        fx.settle(window);
        return window;
    }

    private static JPasswordField auth(ApiClientTopComponent window) throws Exception {
        return (JPasswordField) field(window, "authField");
    }

    private static JLabel note(ApiClientTopComponent window) throws Exception {
        return (JLabel) field(window, "tokenNote");
    }

    @Test
    @DisplayName("q6: the keychain answers nothing once; an ordinary save afterwards deletes nothing")
    void aDeniedLookUpIsNotAClearedField() throws Exception {
        String id = bearerWithASavedToken();
        ApiClientTopComponent window = openedWhileDenied();
        RecordingKeyring.denies = null;
        RecordingKeyring.forgetCalls();

        fx.save(window);
        fx.save(window);

        assertThat(RecordingKeyring.calls()).extracting(RecordingKeyring.Call::kind).doesNotContain("delete", "save");
        assertThat(ApiSecrets.readToken(dir, id).equals(SAVED)).as("the token is still there").isTrue();
        assertThat(SecretLedger.tokens(dir, id).saved()).isTrue();
    }

    @Test
    @DisplayName("the same with a token the ledger never heard of (as the review stored it): still nothing is deleted")
    void aDeniedLookUpOfAnUnknownTokenDeletesNothing() throws Exception {
        String id = bearerWithASavedToken();
        RecordingKeyring.reset();
        org.nmox.studio.core.util.PersonalState.write(dir, "api-secrets", "{}");
        ApiSecrets.saveToken(dir, id, SAVED);
        ApiClientTopComponent window = openedWhileDenied();
        RecordingKeyring.denies = null;

        fx.save(window);

        assertThat(ApiSecrets.readToken(dir, id).equals(SAVED)).isTrue();
    }

    @Test
    @DisplayName("denied, then the person focuses the field and leaves it without typing: nothing is deleted")
    void focusAloneEmptiesNothing() throws Exception {
        String id = bearerWithASavedToken();
        ApiClientTopComponent window = openedWhileDenied();
        RecordingKeyring.denies = null;
        JPasswordField auth = auth(window);
        fx.onEdt(window, () -> {
            for (FocusListener l : auth.getFocusListeners()) {
                l.focusGained(new FocusEvent(auth, FocusEvent.FOCUS_GAINED));
            }
            auth.selectAll();
            for (FocusListener l : auth.getFocusListeners()) {
                l.focusLost(new FocusEvent(auth, FocusEvent.FOCUS_LOST));
            }
        });

        fx.save(window);

        assertThat(ApiSecrets.readToken(dir, id).equals(SAVED)).isTrue();
    }

    @Test
    @DisplayName("denied, then the person types a new token and saves: the new one is stored, and has the old one's history no more")
    void aTokenTypedAfterADenialIsStored() throws Exception {
        String id = bearerWithASavedToken();
        SecretLedger.allowToken(dir, id, fx.host());
        ApiClientTopComponent window = openedWhileDenied();
        RecordingKeyring.denies = null;
        JPasswordField auth = auth(window);

        fx.onEdt(window, () -> auth.setText("TYPED-ANEW-4410"));
        fx.save(window);

        assertThat(ApiSecrets.readToken(dir, id).equals("TYPED-ANEW-4410")).isTrue();
        assertThat(SecretLedger.tokenHosts(dir, id)).isEmpty();
        assertThat(note(window).isVisible()).isFalse();

        // and THIS is a person emptying it: the slot goes
        fx.onEdt(window, () -> auth.setText(""));
        fx.save(window);
        assertThat(ApiSecrets.holdsToken(dir, id)).isFalse();
    }

    @Test
    @DisplayName("denied, then something typed and erased again before any save: the token that was there stays")
    void typedAndErasedDeletesNothing() throws Exception {
        String id = bearerWithASavedToken();
        ApiClientTopComponent window = openedWhileDenied();
        RecordingKeyring.denies = null;
        JPasswordField auth = auth(window);

        fx.onEdt(window, () -> {
            auth.setText("x");
            auth.setText("");
        });
        fx.save(window);

        assertThat(ApiSecrets.readToken(dir, id).equals(SAVED)).isTrue();
    }

    @Test
    @DisplayName("the line under the field says the keychain did not give it, to the eye and to a screen reader; Send says it too, sends nothing, and works once the keychain is unlocked")
    void theFieldSaysTheKeychainDidNotGiveIt() throws Exception {
        bearerWithASavedToken();
        ApiClientTopComponent window = openedWhileDenied();
        fx.await("the line under the field", () -> note(window).isVisible());

        assertThat(note(window).getText()).isEqualTo("<html><small>" + NOTE + "</small></html>");
        assertThat(auth(window).getAccessibleContext().getAccessibleDescription()).isEqualTo(NOTE);

        fx.send(window);
        assertThat(strip(window)).isEqualTo("Not sent — this request has a saved token or password, and this machine’s"
                + " keychain did not give it. Unlock the keychain, or allow the access, and press Send again; or type"
                + " it again on the Auth tab.");
        assertThat(fx.asked).as("nothing to ask about: there is no token to send").isEmpty();
        assertThat(fx.seen).isEmpty();

        RecordingKeyring.denies = null;
        fx.send(window);
        assertThat(fx.seen).containsExactly("/pets | null | Bearer " + SAVED);
        fx.await("the line gone", () -> !note(window).isVisible());
        assertThat(auth(window).getPassword()).as("the field shows it now").hasSize(SAVED.length());
    }

    @Test
    @DisplayName("the person empties the field: no line about the keychain, and Send says no token is saved")
    void anEmptiedFieldIsNotAKeychainThatGaveNothing() throws Exception {
        bearerWithASavedToken();
        ApiClientTopComponent window = fx.loaded(dir);
        fx.await("the token", () -> auth(window).getPassword().length > 0);
        JPasswordField auth = auth(window);
        fx.onEdt(window, () -> auth.setText(""));

        fx.send(window);

        assertThat(strip(window)).startsWith("Not sent — this request uses Bearer authentication and this machine’s"
                + " keychain holds no token for it.");
        assertThat(note(window).isVisible()).isFalse();
    }

    @Test
    @DisplayName("a token in the file while the keychain is denied does not replace the one the ledger knows of")
    void aFilesTokenDoesNotReplaceOneThatWasNotGiven() throws Exception {
        String id = bearerWithASavedToken();
        Path file = SecretWindowFixture.file(dir);
        String json = java.nio.file.Files.readString(file);
        String planted = json.replaceFirst("\"authType\"\\s*:\\s*\"BEARER\"",
                "\"authType\": \"BEARER\", \"authToken\": \"PLANTED-0001\"");
        assertThat(planted).isNotEqualTo(json);
        java.nio.file.Files.writeString(file, planted);

        ApiClientTopComponent window = openedWhileDenied();
        fx.await("the notice", () -> !fx.noticed.isEmpty());
        fx.settle(window);
        RecordingKeyring.denies = null;

        assertThat(fx.noticed.get(0)).contains("It was NOT used: a token is already saved for that request");
        assertThat(ApiSecrets.readToken(dir, id).equals(SAVED)).isTrue();
    }

    // ---- secret variables ----

    private ApiClientTopComponent withAKey() throws Exception {
        onDisk = fx.workspaceOnDisk(dir, "/pets");
        StoredSecrets.written(dir, onDisk.id, List.of(Op.save("api_key", "ONLY-COPY-8842")));
        StoredSecrets.allow(dir, onDisk.id, "api_key", fx.host());
        return fx.loaded(dir);
    }

    private void edit(ApiClientTopComponent window, java.util.function.Consumer<VariableEdits.Row> change)
            throws Exception {
        Environment env = workspace(window).environments.get(0);
        List<VariableEdits.Row> rows = VariableEdits.rows(env);
        rows.stream().filter(r -> r.name.equals("api_key")).forEach(change);
        fx.onEdt(window, () -> window.applyVariableEdits(env, VariableEdits.plan(env, rows)));
        fx.settle(window);
    }

    @Test
    @DisplayName("a secret variable renamed while the keychain gives nothing: refused in words, the file keeps the old name, and the value is still there")
    void aRenameWhileDeniedLosesNothing() throws Exception {
        ApiClientTopComponent window = withAKey();
        RecordingKeyring.denies = key -> true;

        edit(window, row -> row.name = "renamed_key");

        RecordingKeyring.denies = null;
        assertThat(StoredSecrets.slot(dir, onDisk.id, "api_key").equals("ONLY-COPY-8842")).as("the only copy").isTrue();
        assertThat(StoredSecrets.slot(dir, onDisk.id, "renamed_key")).isEmpty();
        assertThat(StoredSecrets.defined(dir, onDisk.id)).containsExactly("api_key");
        assertThat(StoredSecrets.hosts(dir, onDisk.id, "api_key")).containsExactly(fx.host());
        assertThat(WorkspaceIO.load(dir).environments.get(0).secrets).containsExactly("api_key");
        assertThat(strip(window)).isEqualTo("Nothing was changed: this machine’s keychain gave no value for {{api_key}},"
                + " which this rename needs. Unlock the keychain, or allow the access, and try again.");

        // unlocked: the same edit goes through, and the history with it
        edit(window, row -> row.name = "renamed_key");
        assertThat(StoredSecrets.slot(dir, onDisk.id, "renamed_key").equals("ONLY-COPY-8842")).isTrue();
        assertThat(StoredSecrets.slot(dir, onDisk.id, "api_key")).as("read back from its new place first").isEmpty();
        assertThat(StoredSecrets.hosts(dir, onDisk.id, "renamed_key")).containsExactly(fx.host());
    }

    @Test
    @DisplayName("Show secret values, then Secret unticked, while the keychain gives nothing: the row stays secret, the dialog says why, and OK deletes nothing")
    void aValueThatWasNotGivenIsNotMadePlain() throws Exception {
        ApiClientTopComponent window = withAKey();
        Environment env = workspace(window).environments.get(0);
        List<VariableEdits.Row> rows = VariableEdits.rows(env);
        VariableEdits.Row key = rows.stream().filter(r -> r.name.equals("api_key")).findFirst().orElseThrow();
        VariablesTableModel model = new VariablesTableModel(rows);
        java.util.List<String> said = new java.util.ArrayList<>();
        model.onProblem(text -> {
            if (text != null) {
                said.add(text);
            }
        });
        int at = rows.indexOf(key);

        model.reveal(java.util.Map.of("api_key", "")); // stored here, and not given
        model.setValueAt("", at, VariablesTableModel.VALUE); // a stray double-click
        model.makePlainFromKeychain(key, "");

        assertThat(key.secret).isTrue();
        assertThat(key.hidden()).isTrue();
        assertThat(said).hasSize(2).allMatch(text -> text.equals("The keychain gave no value for api_key. Unlock it, or"
                + " allow the access, and try again."));
        assertThat(VariableEdits.plan(env, model.rows()).ops()).as("nothing for the keychain to do").isEmpty();

        // typed, then erased: not a value somebody emptied
        model.setValueAt("typed", at, VariablesTableModel.VALUE);
        model.setValueAt("", at, VariablesTableModel.VALUE);
        assertThat(VariableEdits.plan(env, model.rows()).ops()).isEmpty();
    }

    /**
     * In ONE turn of the event thread: a rename the keychain will not allow,
     * then something else that changes the workspace. The rename ends in a
     * reload, so what came second must wait to see which workspace it is for.
     */
    private Workspace afterARefusedRename(ApiClientTopComponent window, java.util.function.Consumer<Environment> then)
            throws Exception {
        RecordingKeyring.denies = key -> true;
        Environment env = workspace(window).environments.get(0);
        List<VariableEdits.Row> rows = VariableEdits.rows(env);
        rows.stream().filter(r -> r.name.equals("api_key")).forEach(r -> r.name = "renamed_key");
        fx.onEdt(window, () -> {
            window.applyVariableEdits(env, VariableEdits.plan(env, rows));
            then.accept(env);
        });
        fx.settle(window);
        RecordingKeyring.denies = null;
        Workspace written = WorkspaceIO.load(dir);
        assertThat(written.environments).extracting(e -> e.id).as("the environment is in the file").contains(onDisk.id);
        assertThat(written.environments.get(0).secrets).as("under the name its value is stored under")
                .containsExactly("api_key");
        assertThat(StoredSecrets.slot(dir, onDisk.id, "api_key").equals("ONLY-COPY-8842")).as("the only copy").isTrue();
        return written;
    }

    @Test
    @DisplayName("an edit made right after one the keychain refused is not written over the workspace that is read again")
    void anEditBehindARefusedOne() throws Exception {
        ApiClientTopComponent window = withAKey();

        afterARefusedRename(window, env -> {
            List<VariableEdits.Row> second = VariableEdits.rows(env);
            VariableEdits.Row other = new VariableEdits.Row(null, false, "OTHER-VALUE-5519");
            other.name = "other_key";
            other.secret = true;
            second.add(other);
            window.applyVariableEdits(env, VariableEdits.plan(env, second));
        });

        assertThat(StoredSecrets.slot(dir, onDisk.id, "other_key")).as("nor is its value kept").isEmpty();
        assertThat(fx.noticed).as("and it says so").anyMatch(n -> n.contains("Open Variables… again."));
    }

    @Test
    @DisplayName("an environment deleted right after an edit the keychain refused keeps its secrets: the workspace is read again first")
    void aDeleteBehindARefusedEdit() throws Exception {
        ApiClientTopComponent window = withAKey();

        afterARefusedRename(window, window.envs::removeEnvironment);

        assertThat(StoredSecrets.defined(dir, onDisk.id)).containsExactly("api_key");
    }

    @Test
    @DisplayName("an import right after an edit the keychain refused lands in the workspace that is read again, and stays there")
    void anImportBehindARefusedEdit() throws Exception {
        ApiClientTopComponent window = withAKey();
        Request r = new Request();
        r.name = "imported";
        r.url = "http://127.0.0.1:1/imported";

        afterARefusedRename(window, env -> window.importExport.applyCollectionImport(
                "Imported", List.of(r), java.util.Map.of(), List.of(), false));

        assertThat(workspace(window).collections).extracting(c -> c.name).containsExactly("Pets", "Imported");
    }

    @Test
    @DisplayName("the line about one request's token does not appear under another picked while it was looked up")
    void theLineBelongsToItsRequest() throws Exception {
        bearerWithASavedToken();
        Workspace w = WorkspaceIO.load(dir);
        Request open = new Request();
        open.name = "Open";
        open.url = "{{base_url}}/open";
        w.collections.get(0).requests.add(open);
        WorkspaceIO.save(dir, w);
        ApiClientTopComponent window = openedWhileDenied();
        // looked up now, once: a look-up of its own later would hide the line again
        fx.onEdt(window, () -> window.selectRequest("Pets", "Open"));
        SecretWindowFixture.awaitReaders();
        fx.settle(window);

        fx.onEdt(window, () -> {
            window.selectRequest("Pets", "List");
            SecretWindowFixture.awaitReaders();
            window.selectRequest("Pets", "Open");
        });
        SecretWindowFixture.awaitReaders();
        fx.settle(window);

        assertThat(((Request) field(window, "current")).name).isEqualTo("Open");
        assertThat(note(window).isVisible()).isFalse();
    }
}
