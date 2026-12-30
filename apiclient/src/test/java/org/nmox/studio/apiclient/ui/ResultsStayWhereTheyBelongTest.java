package org.nmox.studio.apiclient.ui;

import java.io.File;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import javax.swing.JList;
import javax.swing.JPasswordField;
import javax.swing.text.JTextComponent;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.nmox.studio.apiclient.api.ApiSecrets;
import org.nmox.studio.apiclient.api.SavedTokens;
import org.nmox.studio.apiclient.api.WorkspaceIO;
import org.nmox.studio.apiclient.model.ApiModel.AuthType;
import org.nmox.studio.apiclient.model.ApiModel.Request;
import org.nmox.studio.apiclient.model.ApiModel.Workspace;

import static org.assertj.core.api.Assertions.assertThat;
import static org.nmox.studio.apiclient.ui.SecretWindowFixture.call;
import static org.nmox.studio.apiclient.ui.SecretWindowFixture.field;

/**
 * A token is looked up away from the event thread, and by the time it is
 * there another request can be on the screen. It is shown under its own
 * request or not at all. The same for an answer: it leaves the screen with
 * the project it came from.
 */
class ResultsStayWhereTheyBelongTest {

    private static final String TOKEN = "FAKE-TOKEN-3391";

    @TempDir
    Path personal;
    @TempDir
    File dir;

    private SecretWindowFixture fx;
    private ApiClientTopComponent window;
    private String id;

    /** Two requests: "List" has a Bearer token in the keychain, "Open" has none. */
    @BeforeEach
    void twoRequests() throws Exception {
        fx = new SecretWindowFixture(personal);
        fx.workspaceOnDisk(dir, "/pets");
        Workspace w = WorkspaceIO.load(dir);
        Request list = w.collections.get(0).requests.get(0);
        list.url = "{{base_url}}/pets";
        list.headers.clear();
        list.authType = AuthType.BEARER;
        id = list.id;
        Request open = new Request();
        open.name = "Open";
        open.url = "{{base_url}}/open";
        w.collections.get(0).requests.add(open);
        WorkspaceIO.save(dir, w);
        SavedTokens.store(dir, id, TOKEN, fx.host());
        window = fx.loaded(dir);
        window.clipboard = text -> { }; // never the machine's own
        // "Open" is looked up now, once: a look-up of its own later would set
        // its field right again and hide what was put there
        pick("Open");
        pick("List");
    }

    private void pick(String name) throws Exception {
        fx.onEdt(window, () -> window.selectRequest("Pets", name));
        SecretWindowFixture.awaitReaders();
        fx.settle(window);
    }

    @AfterEach
    void close() {
        fx.close();
    }

    /** {@code gesture} on "List", its look-up over, and "Open" picked before what it found is handed back. */
    private void thenPickAnother(String gesture) throws Exception {
        fx.onEdt(window, () -> {
            try {
                call(window, gesture);
            } catch (Exception e) {
                throw new IllegalStateException(e);
            }
            SecretWindowFixture.awaitReaders();
            window.selectRequest("Pets", "Open");
        });
        SecretWindowFixture.awaitReaders();
        fx.settle(window);
    }

    /** The Auth field's length only: a failure must not print a token. */
    private int inTheAuthField() throws Exception {
        assertThat(((Request) field(window, "current")).name).isEqualTo("Open");
        return ((JPasswordField) field(window, "authField")).getPassword().length;
    }

    @Test
    @DisplayName("a duplicate's token is not put under a request picked meanwhile")
    void aDuplicatesToken() throws Exception {
        thenPickAnother("duplicateSelected");

        assertThat(inTheAuthField()).isZero();
        assertThat(SecretWindowFixture.workspace(window).collections.get(0).requests).extracting(r -> r.name)
                .containsExactly("List", "List (copy)", "Open");
    }

    @Test
    @DisplayName("Copy as curl, and as fetch, put no token under a request picked meanwhile")
    void aCopiedRequestsToken() throws Exception {
        for (String gesture : new String[]{"copyAsCurl", "copyAsFetch"}) {
            pick("List");
            thenPickAnother(gesture);
            assertThat(inTheAuthField()).as(gesture).isZero();
        }
    }

    @Test
    @DisplayName("a token typed and then duplicated is saved for the request it was typed for, not only for the copy")
    void aTokenTypedBeforeADuplicate() throws Exception {
        String typed = "FAKE-TYPED-8820";
        fx.onEdt(window, () -> {
            try {
                ((JPasswordField) field(window, "authField")).setText(typed);
                call(window, "duplicateSelected");
            } catch (Exception e) {
                throw new IllegalStateException(e);
            }
        });
        SecretWindowFixture.awaitReaders();
        fx.settle(window);

        assertThat(ApiSecrets.readToken(dir, id).equals(typed)).as("the original's slot").isTrue();
        Request copy = SecretWindowFixture.workspace(window).collections.get(0).requests.get(1);
        assertThat(ApiSecrets.readToken(dir, copy.id).equals(typed)).as("the copy's own").isTrue();
    }

    @Test
    @DisplayName("a send is in the History list at once; leaving the project takes its answer off the screen")
    void anAnswerLeavesWithItsProject() throws Exception {
        fx.send(window);
        List<String> shown = new ArrayList<>();
        fx.onEdt(window, () -> {
            try {
                JList<?> history = window.historyPane.historyList;
                shown.add("rows " + history.getModel().getSize());
                shown.add("answered " + !((JTextComponent) field(window, "responseBody")).getText().isEmpty());
                window.clearResponse();
                shown.add(((JTextComponent) field(window, "responseBody")).getText());
                shown.add(((JTextComponent) field(window, "responseHeaders")).getText());
            } catch (Exception e) {
                throw new IllegalStateException(e);
            }
        });
        assertThat(shown).containsExactly("rows 1", "answered true", "", "");
        assertThat(window.armedResponse()).isNull();
    }
}
