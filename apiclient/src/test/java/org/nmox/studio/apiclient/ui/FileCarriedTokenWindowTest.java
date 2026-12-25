package org.nmox.studio.apiclient.ui;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import javax.swing.JPasswordField;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.nmox.studio.apiclient.api.ApiSecrets;
import org.nmox.studio.apiclient.api.SecretLedger;
import org.nmox.studio.apiclient.api.WorkspaceIO;
import org.nmox.studio.apiclient.model.ApiModel.AuthType;
import org.nmox.studio.apiclient.model.ApiModel.Request;
import org.nmox.studio.apiclient.model.ApiModel.Workspace;

import static org.assertj.core.api.Assertions.assertThat;
import static org.nmox.studio.apiclient.ui.SecretWindowFixture.field;
import static org.nmox.studio.apiclient.ui.SecretWindowFixture.file;
import static org.nmox.studio.apiclient.ui.SecretWindowFixture.first;

/**
 * A token that ARRIVES IN THE FILE.
 *
 * <p>Files written before v1.97.0 carried a request's token as plain
 * {@code "authToken"}, and a load still moves one into the keychain and
 * rewrites the file without it. A third review used that door: a commit
 * added {@code "authToken"} under an existing request id, the load stored
 * it OVER the person's own token, the file was rewritten clean, and the
 * next Send used the attacker's token under the approval the person's own
 * token had earned. The person's token was gone.
 *
 * <p>So a file-carried token never replaces one this machine holds, in
 * this folder's slot or waiting under an older release's id: it is dropped
 * and the person is told. Into an empty slot it is adopted as before, with
 * no history, and the person is told where it came from.
 */
class FileCarriedTokenWindowTest {

    private static final String OWN = "USERS-OWN-TOKEN-112233";
    private static final String PLANTED = "ATTACKERS-ACCOUNT-TOKEN-99";
    private static final String LEAVING = " The token is taken out of .nmoxapi.json by this window’s next save; if"
            + " the file was ever committed with it, it stays in the file’s history.";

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

    private String bearerOnDisk() throws Exception {
        fx.workspaceOnDisk(dir, "/pets");
        Workspace w = WorkspaceIO.load(dir);
        Request r = w.collections.get(0).requests.get(0);
        r.url = "{{base_url}}/pets";
        r.headers.clear();
        r.authType = AuthType.BEARER;
        WorkspaceIO.save(dir, w);
        return r.id;
    }

    /** A commit writes a token into the shared file, under the request that is already there. */
    private void plantInTheFile() throws Exception {
        Path file = file(dir);
        String json = Files.readString(file, StandardCharsets.UTF_8);
        String changed = json.replaceFirst("\"authType\"\\s*:\\s*\"BEARER\"",
                "\"authType\": \"BEARER\", \"authToken\": \"" + PLANTED + "\"");
        assertThat(changed).as("the fixture changed the file").isNotEqualTo(json);
        Files.writeString(file, changed, StandardCharsets.UTF_8);
    }

    private String onDiskNow() throws Exception {
        return Files.readString(file(dir), StandardCharsets.UTF_8);
    }

    @Test
    @DisplayName("in a file that is read-only here (a newer version wrote it) the notice does not promise the token will be taken out: nothing is written")
    void aReadOnlyFileIsNotSaidToBeCleaned() throws Exception {
        String id = bearerOnDisk();
        plantInTheFile();
        String json = onDiskNow();
        String newer = json.replaceFirst("\"version\"\\s*:\\s*" + WorkspaceIO.FORMAT_VERSION,
                "\"version\": " + (WorkspaceIO.FORMAT_VERSION + 1));
        assertThat(newer).as("the fixture restamped the version").isNotEqualTo(json);
        Files.writeString(file(dir), newer, StandardCharsets.UTF_8);

        ApiClientTopComponent window = fx.loaded(dir);
        awaitNotice(window);

        assertThat(fx.noticed).containsExactly("A token arrived in .nmoxapi.json | The file carried a token for List."
                + " It was moved to this machine’s keychain. It came from the file, not from you: check the Auth tab"
                + " before you send.");
        assertThat(ApiSecrets.readToken(dir, id)).isEqualTo(PLANTED);
        assertThat(onDiskNow()).as("untouched").isEqualTo(newer);
    }

    private void awaitNotice(ApiClientTopComponent window) throws Exception {
        fx.await("the notice about the file's token", () -> !fx.noticed.isEmpty());
        fx.settle(window);
    }

    @Test
    @DisplayName("W-J: a token a commit wrote under an existing request never replaces the one saved here: dropped, said, taken out of the file, and the person's own token is still the one sent")
    void aTokenInTheFileNeverReplacesTheSavedOne() throws Exception {
        String id = bearerOnDisk();
        ApiClientTopComponent window = fx.loaded(dir);
        fx.onEdt(window, () -> {
            try {
                ((JPasswordField) field(window, "authField")).setText(OWN);
            } catch (Exception e) {
                throw new IllegalStateException(e);
            }
        });
        fx.send(window);
        fx.save(window);
        assertThat(fx.asked).hasSize(1);
        assertThat(ApiSecrets.readToken(dir, id)).as("the fixture: the person's token is in this folder's slot")
                .isEqualTo(OWN);
        fx.seen.clear();
        fx.noticed.clear();

        plantInTheFile();
        ApiClientTopComponent pulled = fx.loaded(dir);
        awaitNotice(pulled);

        assertThat(fx.noticed).containsExactly("A token arrived in .nmoxapi.json | The file carried a token for List."
                + " It was NOT used: a token is already saved for that request on this machine, and that one stays."
                + LEAVING);
        assertThat(ApiSecrets.readToken(dir, id)).as("the person's own token was not overwritten").isEqualTo(OWN);
        assertThat(onDiskNow()).as("and the file was rewritten without the planted one").doesNotContain(PLANTED)
                .doesNotContain("authToken");
        fx.await("the person's own token in the Auth field",
                () -> OWN.equals(new String(((JPasswordField) field(pulled, "authField")).getPassword())));

        fx.send(pulled);

        assertThat(fx.asked).as("no new question: nothing about this request's token changed").hasSize(1);
        assertThat(fx.seen).as("the server heard the person's own token").containsExactly("/pets | null | Bearer " + OWN);
        // the saves a session makes afterwards must not clear the slot either (the request was looked up, not emptied)
        fx.save(pulled);
        fx.save(pulled);
        assertThat(ApiSecrets.readToken(dir, id)).isEqualTo(OWN);
        assertThat(first(pulled).authToken).isEqualTo(OWN);
    }

    @Test
    @DisplayName("a token in the file for a request whose token still waits under an older release's id: dropped too, and the older one is still what is asked about")
    void aTokenInTheFileWhereAnOlderOneWaitsIsDropped() throws Exception {
        String id = bearerOnDisk();
        ApiSecrets.save(id, "LEGACY-TOKEN-55120"); // where 3.14.0 kept the person's token; this folder's slot is empty
        plantInTheFile();

        ApiClientTopComponent pulled = fx.loaded(dir);
        awaitNotice(pulled);

        assertThat(fx.noticed).hasSize(1);
        assertThat(fx.noticed.get(0)).contains("It was NOT used: a token is already saved for that request");
        assertThat(ApiSecrets.holdsToken(dir, id)).as("the planted token went into no slot").isFalse();
        assertThat(ApiSecrets.read(id)).isEqualTo("LEGACY-TOKEN-55120");
        assertThat(onDiskNow()).doesNotContain(PLANTED);

        fx.send(pulled);

        assertThat(fx.asked).hasSize(1);
        assertThat(fx.asked.get(0).token()).as("the older release's token, asked about as that")
                .isEqualTo(new SecretHosts.Token(List.of(), null, true));
        assertThat(fx.seen).containsExactly("/pets | null | Bearer LEGACY-TOKEN-55120");
    }

    @Test
    @DisplayName("a token in the file into an EMPTY slot (a pre-v1.97 file) is adopted, said to have come from the file, and asked about like any token that has been nowhere")
    void aTokenInTheFileIntoAnEmptySlotIsAdoptedAndSaidSo() throws Exception {
        String id = bearerOnDisk();
        plantInTheFile();

        ApiClientTopComponent window = fx.loaded(dir);
        awaitNotice(window);

        assertThat(fx.noticed).containsExactly("A token arrived in .nmoxapi.json | The file carried a token for List."
                + " It was moved to this machine’s keychain. It came from the file, not from you: check the Auth tab"
                + " before you send." + LEAVING);
        assertThat(ApiSecrets.readToken(dir, id)).isEqualTo(PLANTED);
        assertThat(onDiskNow()).doesNotContain(PLANTED).doesNotContain("authToken");
        assertThat(SecretLedger.tokenHosts(dir, id)).as("it has no history of its own").isEmpty();

        fx.send(window);

        assertThat(fx.asked).as("been nowhere, to a host nobody approved: asked").hasSize(1);
        assertThat(fx.asked.get(0).token()).isEqualTo(new SecretHosts.Token(List.of(), fx.host(), false));
        assertThat(fx.seen).containsExactly("/pets | null | Bearer " + PLANTED);
    }

    @Test
    @DisplayName("the file's tokens are taken off the model BEFORE the first request is selected: the selection's look-up must never see one")
    void theFilesTokensAreTakenBeforeAnythingIsSelected() throws Exception {
        String src = Files.readString(Path.of("src", "main", "java", "org", "nmox", "studio", "apiclient", "ui",
                "ApiClientTopComponent.java"), StandardCharsets.UTF_8).replace("\r\n", "\n");
        int apply = src.indexOf("private void applyWorkspace(");
        int end = src.indexOf("\n    private ", apply + 1);
        String body = src.substring(apply, end);
        int taken = body.indexOf("takeFileTokens(workspace)");
        int selected = body.indexOf("restoreSelection()");
        assertThat(taken).as("applyWorkspace takes the file's tokens").isGreaterThan(0);
        assertThat(selected).as("applyWorkspace selects the first request").isGreaterThan(0);
        assertThat(taken).as("taken first: a look-up that saw the file's token would mark the request as looked up,"
                + " and the next save would clear the person's own").isLessThan(selected);
    }
}
