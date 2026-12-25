package org.nmox.studio.apiclient.ui;

import java.io.File;
import java.nio.file.Path;
import java.util.List;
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
import org.nmox.studio.apiclient.api.SecretLedger;
import org.nmox.studio.apiclient.api.SecretVariables.Op;
import org.nmox.studio.apiclient.api.StoredSecrets;
import org.nmox.studio.apiclient.api.WorkspaceIO;
import org.nmox.studio.apiclient.model.ApiModel.AuthType;
import org.nmox.studio.apiclient.model.ApiModel.Environment;
import org.nmox.studio.apiclient.model.ApiModel.Request;
import org.nmox.studio.apiclient.model.ApiModel.Workspace;

import static org.assertj.core.api.Assertions.assertThat;
import static org.nmox.studio.apiclient.ui.SecretWindowFixture.MARKER;
import static org.nmox.studio.apiclient.ui.SecretWindowFixture.everythingUnder;
import static org.nmox.studio.apiclient.ui.SecretWindowFixture.field;
import static org.nmox.studio.apiclient.ui.SecretWindowFixture.first;
import static org.nmox.studio.apiclient.ui.SecretWindowFixture.strip;

/**
 * The token a release through 3.14.0 kept under a request's bare id, seen
 * from the Auth tab after an upgrade.
 *
 * <p>That slot belongs to nobody provably (the id comes from a shared
 * file), so it is not read before a yes, and so the Auth field of such a
 * request is EMPTY after the upgrade. A third review measured what that
 * looks like: a token that has gone. The person pastes it again, and an
 * old token stays behind in a slot nothing explains. So: a line under the
 * field says one will be used (a yes or a no was asked, never the value);
 * a replacement goes to this workspace's own slot and the older one is
 * left exactly as it was; and a token typed long ago as {@code {{name}}}
 * still has its variable asked about before the variable is read.
 */
class OlderTokenWindowTest {

    private static final String NOTE = "A token saved by an earlier version of NMOX Studio will be used."
            + " You are asked before such a token first goes to a host.";

    @TempDir
    Path personal;
    @TempDir
    File dir;

    private SecretWindowFixture fx;
    private Environment onDisk;

    @BeforeEach
    void isolate() throws Exception {
        fx = new SecretWindowFixture(personal);
    }

    @AfterEach
    void restore() {
        fx.close();
    }

    /** The fixture's workspace with its one request made Bearer and nothing else: no token in the file. */
    private String bearerOnDisk() throws Exception {
        onDisk = fx.workspaceOnDisk(dir, "/pets");
        Workspace w = WorkspaceIO.load(dir);
        Request r = w.collections.get(0).requests.get(0);
        r.url = "{{base_url}}/pets";
        r.headers.clear();
        r.authType = AuthType.BEARER;
        WorkspaceIO.save(dir, w);
        return r.id;
    }

    private static JPasswordField authField(ApiClientTopComponent window) throws Exception {
        return (JPasswordField) field(window, "authField");
    }

    private static JLabel note(ApiClientTopComponent window) throws Exception {
        return (JLabel) field(window, "tokenNote");
    }

    private void awaitNote(ApiClientTopComponent window, boolean shown) throws Exception {
        fx.await("the line under the Auth field " + (shown ? "shown" : "hidden"),
                () -> note(window).isVisible() == shown);
    }

    @Test
    @DisplayName("W-F: after an upgrade the Auth field is empty and SAYS a token will be used, to the eye and to a screen reader; the token itself is read by nothing")
    void afterAnUpgradeTheAuthFieldSaysATokenWillBeUsed() throws Exception {
        RecordingKeyring.reset();
        MemoryKeyring.restore(true);
        try {
            String id = bearerOnDisk();
            ApiSecrets.save(id, "LEGACY-TOKEN-55120"); // where 3.14.0 kept it
            RecordingKeyring.forgetCalls();

            ApiClientTopComponent window = fx.loaded(dir);
            awaitNote(window, true);

            assertThat(new String(authField(window).getPassword())).as("not read, so not shown").isEmpty();
            assertThat(note(window).getText()).isEqualTo("<html><small>" + NOTE + "</small></html>");
            assertThat(note(window).getAccessibleContext().getAccessibleName())
                    .as("the line's own name is its words, not its markup").isEqualTo(NOTE);
            assertThat(authField(window).getAccessibleContext().getAccessibleDescription())
                    .as("a screen reader hears it with the field, without the markup").isEqualTo(NOTE);
            assertThat(RecordingKeyring.calls()).as("a yes or a no was asked of the keychain; nothing was written")
                    .extracting(RecordingKeyring.Call::kind).containsOnly("read");
            assertThat(first(window).authToken).as("the model does not hold it").isEmpty();
            assertThat(everythingUnder(personal) + everythingUnder(dir.toPath())).doesNotContain("LEGACY-TOKEN-55120");
        } finally {
            RecordingKeyring.reset();
            MemoryKeyring.force();
        }
    }

    @Test
    @DisplayName("the line is for that case only: not with auth set to None, not when this folder has its own token, not when nothing older is saved")
    void theLineIsForThatCaseOnly() throws Exception {
        String id = bearerOnDisk();
        ApiClientTopComponent nothingSaved = fx.loaded(dir);
        lookedUp(nothingSaved, id);
        assertThat(note(nothingSaved).isVisible()).as("nothing older is saved").isFalse();
        assertThat(authField(nothingSaved).getAccessibleContext().getAccessibleDescription()).isNull();

        ApiSecrets.save(id, "LEGACY-TOKEN-55120");
        ApiClientTopComponent window = fx.loaded(dir);
        awaitNote(window, true);
        Request r = first(window);
        // auth switched off: no token would be used at all
        fx.onEdt(window, () -> ((javax.swing.JComboBox<?>) uncheckedField(window, "authCombo"))
                .setSelectedItem(AuthType.NONE));
        awaitNote(window, false);
        assertThat(r.authType).isEqualTo(AuthType.NONE);
        fx.onEdt(window, () -> ((javax.swing.JComboBox<?>) uncheckedField(window, "authCombo"))
                .setSelectedItem(AuthType.BASIC));
        awaitNote(window, true);

        // this folder has a token of its own for the request: that one is used, and shown
        ApiSecrets.saveToken(dir, id, "THIS-FOLDERS-OWN-778899");
        ApiClientTopComponent own = fx.loaded(dir);
        fx.await("the folder's own token in the field",
                () -> new String(authField(own).getPassword()).equals("THIS-FOLDERS-OWN-778899"));
        assertThat(note(own).isVisible()).isFalse();
    }

    /**
     * Returns once the window has looked this request's token up and had
     * time to act on the answer: for a line that must stay HIDDEN, which no
     * condition on the line itself can wait for.
     */
    private void lookedUp(ApiClientTopComponent window, String id) throws Exception {
        fx.await("the keychain look-up for the request",
                () -> ((java.util.Set<?>) field(window, "hydratedAuth")).contains(SecretWindowFixture.first(window)));
        Thread.sleep(200);
        fx.settle(window);
    }

    private static Object uncheckedField(Object target, String name) {
        try {
            return field(target, name);
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    @Test
    @DisplayName("W-F: pasting a replacement writes this folder's slot and leaves the older one alone; the pasted token is the one sent, and cleared later it stays cleared")
    void pastingAReplacementLeavesTheOlderTokenAlone() throws Exception {
        String id = bearerOnDisk();
        ApiSecrets.save(id, "LEGACY-TOKEN-55120");
        ApiClientTopComponent window = fx.loaded(dir);
        awaitNote(window, true);

        fx.onEdt(window, () -> uncheckedAuthField(window).setText("PASTED-AGAIN-778899"));
        assertThat(note(window).isVisible()).as("a token typed here is the one that will be used").isFalse();
        assertThat(authField(window).getAccessibleContext().getAccessibleDescription()).isNull();
        fx.save(window);

        assertThat(ApiSecrets.readToken(dir, id)).as("this folder's slot").isEqualTo("PASTED-AGAIN-778899");
        assertThat(ApiSecrets.read(id)).as("the older slot is left exactly as it was").isEqualTo("LEGACY-TOKEN-55120");
        assertThat(SecretLedger.tokens(dir, id).olderSettled()).as("this request has its own token here now").isTrue();

        fx.send(window);
        assertThat(fx.asked).hasSize(1);
        assertThat(fx.asked.get(0).token()).as("asked about as the person's own token, not as an older release's")
                .isEqualTo(new SecretHosts.Token(List.of(), fx.host(), false));
        assertThat(fx.seen).containsExactly("/pets | null | Bearer PASTED-AGAIN-778899");
        assertThat(ApiSecrets.read(id)).isEqualTo("LEGACY-TOKEN-55120");

        // cleared on purpose, later: the older token does not come back in its place
        fx.onEdt(window, () -> uncheckedAuthField(window).setText(""));
        fx.save(window);
        fx.seen.clear();
        fx.send(window);
        assertThat(fx.seen).isEmpty();
        assertThat(strip(window)).startsWith("Not sent — this request uses Bearer authentication and this machine’s"
                + " keychain holds no token for it.");
        lookedUp(window, id);
        assertThat(note(window).isVisible()).as("and the line does not promise one").isFalse();
        assertThat(ApiSecrets.read(id)).as("still nobody's to delete").isEqualTo("LEGACY-TOKEN-55120");
    }

    private static JPasswordField uncheckedAuthField(ApiClientTopComponent window) {
        return (JPasswordField) uncheckedField(window, "authField");
    }

    @Test
    @DisplayName("deleting a request empties THIS folder's slot for it and leaves the older one alone: no orphan in the keychain, and no other project's token lost to a Delete made here")
    void deletingARequestEmptiesThisFoldersSlotOnly() throws Exception {
        String id = bearerOnDisk();
        ApiSecrets.save(id, "LEGACY-TOKEN-55120");
        ApiSecrets.saveToken(dir, id, "THIS-FOLDERS-OWN-778899");
        ApiClientTopComponent window = fx.loaded(dir);
        fx.await("the folder's own token in the field",
                () -> new String(authField(window).getPassword()).equals("THIS-FOLDERS-OWN-778899"));

        fx.onEdt(window, () -> {
            window.selectRequest("Pets", "List");
            try {
                SecretWindowFixture.call(window, "deleteSelected");
            } catch (Exception e) {
                throw new IllegalStateException(e);
            }
        });
        fx.await("this folder's slot emptied", () -> !ApiSecrets.holdsToken(dir, id));
        fx.save(window);

        assertThat(SecretWindowFixture.workspace(window).collections.get(0).requests).isEmpty();
        assertThat(ApiSecrets.readToken(dir, id)).as("the measured defect: this was left behind, for nothing to read")
                .isEmpty();
        assertThat(ApiSecrets.read(id)).as("and this was deleted in its place").isEqualTo("LEGACY-TOKEN-55120");
    }

    @Test
    @DisplayName("typed and cleared again before any save: the older token would be used after all, and the line comes back to say so")
    void clearedBeforeASaveTheLineComesBack() throws Exception {
        String id = bearerOnDisk();
        ApiSecrets.save(id, "LEGACY-TOKEN-55120");
        ApiClientTopComponent window = fx.loaded(dir);
        awaitNote(window, true);
        fx.onEdt(window, () -> uncheckedAuthField(window).setText("half-typed"));
        assertThat(note(window).isVisible()).isFalse();

        fx.onEdt(window, () -> uncheckedAuthField(window).setText(""));

        awaitNote(window, true);
        assertThat(authField(window).getAccessibleContext().getAccessibleDescription()).isEqualTo(NOTE);
    }

    @Test
    @DisplayName("an older token that is a {{secret}} reference: the token is asked about first, then the variable it names, and the variable is read only after ITS yes")
    void anOlderTokenThatNamesASecretAsksAboutTheSecretBeforeReadingIt() throws Exception {
        RecordingKeyring.reset();
        MemoryKeyring.restore(true);
        try {
            String id = bearerOnDisk();
            StoredSecrets.written(dir, onDisk.id, List.of(Op.save("api_key", MARKER)));
            ApiSecrets.save(id, "{{api_key}}"); // typed that way under 3.14.0: "{{vars}} still resolve at send time"
            ApiClientTopComponent window = fx.loaded(dir);
            awaitNote(window, true);
            String variableSlot = "nmox.api."
                    + org.nmox.studio.apiclient.api.SecretVariables.slot(dir, onDisk.id, "api_key");
            // yes to the first question (the older token), no to the second (the variable it turned out to name)
            fx.onEdt(window, () -> window.hostQuestion = ask -> {
                fx.asked.add(ask);
                return fx.asked.size() == 1 ? SecretHosts.Answer.SEND : SecretHosts.Answer.DONT;
            });
            RecordingKeyring.forgetCalls();

            fx.send(window);

            assertThat(fx.asked).hasSize(2);
            assertThat(fx.asked.get(0).token()).isEqualTo(new SecretHosts.Token(List.of(), null, true));
            assertThat(fx.asked.get(0).secrets()).as("its text is not known yet").isEmpty();
            assertThat(fx.asked.get(1).secrets().keySet()).as("then the variable, as a credential")
                    .containsExactly("api_key");
            assertThat(fx.asked.get(1).secrets().get("api_key").now())
                    .containsExactly(SecretLedger.Place.CREDENTIAL);
            assertThat(fx.asked.get(1).token()).as("the text is only a reference: the variable is the secret").isNull();
            assertThat(fx.seen).as("Don't Send to the second: nothing went").isEmpty();
            assertThat(strip(window)).isEqualTo("Not sent — you chose not to send {{api_key}} to " + fx.host() + ".");
            assertThat(RecordingKeyring.calls()).as("the variable's value was never read")
                    .noneMatch(c -> c.kind().equals("read") && c.key().equals(variableSlot));

            fx.onEdt(window, () -> window.hostQuestion = ask -> {
                fx.asked.add(ask);
                return SecretHosts.Answer.SEND;
            });
            fx.send(window);
            assertThat(fx.asked).as("the token is this folder's now; only the variable is still to be agreed").hasSize(3);
            assertThat(fx.seen).containsExactly("/pets | null | Bearer " + MARKER);
        } finally {
            RecordingKeyring.reset();
            MemoryKeyring.force();
        }
    }

    @Test
    @DisplayName("a token typed as {{secret}} still resolves after a restart: this folder's own slot is read BEFORE the question so the variable it names is asked about, and the variable only after a yes")
    void aTypedReferenceStillResolvesAfterARestart() throws Exception {
        RecordingKeyring.reset();
        MemoryKeyring.restore(true);
        try {
            String id = bearerOnDisk();
            StoredSecrets.written(dir, onDisk.id, List.of(Op.save("api_key", MARKER)));
            ApiClientTopComponent window = fx.loaded(dir);
            fx.onEdt(window, () -> uncheckedAuthField(window).setText("{{api_key}}"));
            fx.save(window);
            assertThat(RecordingKeyring.stored("nmox.api.req." + org.nmox.studio.core.util.PersonalState.key(dir)
                    + "." + id)).as("what the keychain holds is the reference as typed").isEqualTo("{{api_key}}");
            String variableSlot = "nmox.api."
                    + org.nmox.studio.apiclient.api.SecretVariables.slot(dir, onDisk.id, "api_key");

            ApiClientTopComponent again = fx.loaded(dir); // the restart
            fx.settle(again);
            RecordingKeyring.forgetCalls();
            fx.answer = false;
            fx.send(again);

            assertThat(fx.asked).hasSize(1);
            assertThat(fx.asked.get(0).secrets().keySet()).as("the question is about the variable the token names")
                    .containsExactly("api_key");
            assertThat(fx.asked.get(0).token()).isNull();
            assertThat(fx.seen).isEmpty();
            assertThat(RecordingKeyring.calls()).as("Don't Send: the variable's value was not read")
                    .noneMatch(c -> c.kind().equals("read") && c.key().equals(variableSlot));

            fx.answer = true;
            fx.send(again);
            assertThat(fx.seen).as("it resolves at send time, as the Auth tab says").containsExactly(
                    "/pets | null | Bearer " + MARKER);
            assertThat(everythingUnder(dir.toPath()) + everythingUnder(personal)).doesNotContain(MARKER);
        } finally {
            RecordingKeyring.reset();
            MemoryKeyring.force();
        }
    }
}
