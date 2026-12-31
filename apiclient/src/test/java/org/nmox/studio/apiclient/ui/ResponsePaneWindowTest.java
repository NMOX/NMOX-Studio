package org.nmox.studio.apiclient.ui;

import java.awt.event.ActionEvent;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.nmox.studio.apiclient.api.ApiClient;
import org.nmox.studio.apiclient.api.ApiResponse;
import org.nmox.studio.apiclient.model.ApiModel.Request;
import org.openide.awt.StatusDisplayer;

import static org.assertj.core.api.Assertions.assertThat;

/** What the window makes of an answer: the strip's words, the find bar, and the body it saves. */
class ResponsePaneWindowTest {

    @TempDir Path personal;
    @TempDir File dir;
    @TempDir Path chosen;
    private SecretWindowFixture fx;
    private ApiClientTopComponent window;

    @BeforeEach
    void open() throws Exception {
        fx = new SecretWindowFixture(personal);
        fx.workspaceOnDisk(dir, "/pets");
        window = fx.loaded(dir);
    }

    @AfterEach
    void close() {
        fx.close();
    }

    private void shows(ApiResponse answer, String display) throws Exception {
        Request sent = SecretWindowFixture.first(window);
        fx.onEdt(window, () -> window.responsePane.showAnswer(answer, List.of(), display, sent, null));
    }

    private static ApiResponse body(String body, boolean truncated) {
        return new ApiResponse(200, 12, body.length(), Map.of(), body, null, truncated);
    }

    @Test
    @DisplayName("a server that never answered, one that broke off, and a cancel are three different things to say")
    void whatWentWrong() throws Exception {
        shows(ApiResponse.failure(7, "connection refused"), null);
        assertThat(window.statusLabel.getText()).isEqualTo(Bundle.ApiClientTopComponent_noRouteVerdict("connection refused", 7L));
        assertThat(window.responseBody.getText()).isEqualTo("connection refused");

        shows(ApiResponse.bodyBroken(8, 200, Map.of("Server", List.of("pets")), "closed"), null);
        assertThat(window.statusLabel.getText()).as("it did answer").contains("200").contains("closed");
        assertThat(window.responseHeaders.getText()).contains("Server: pets");

        shows(ApiResponse.failure(9, ApiClient.CANCELLED), null);
        assertThat(window.statusLabel.getText()).isEqualTo(Bundle.ApiClientTopComponent_cancelledAfter(9L));
        assertThat(window.statusLabel.getForeground()).as("the person's own cancel is no failure")
                .isNotEqualTo(ApiClientTopComponent.FAIL_RED);
        assertThat(window.responseBody.getText()).isEmpty();
    }

    private String selected() {
        return window.responseBody.getSelectionStart() + "+" + window.responseBody.getSelectedText();
    }

    private void enter() throws Exception {
        fx.onEdt(window, () -> window.responsePane.responseFind.postActionEvent());
    }

    @Test
    @DisplayName("Enter in the find bar goes from match to match and round again; every match is marked, and the marks go with the answer")
    void find() throws Exception {
        shows(body("cat dog Cat", false), null);
        fx.onEdt(window, () -> window.responsePane.responseFind.setText("cat"));
        assertThat(window.responseBody.getHighlighter().getHighlights()).hasSize(2);
        enter();
        String one = selected();
        enter();
        String two = selected();
        enter();
        assertThat(List.of(one, two)).containsExactlyInAnyOrder("0+cat", "8+Cat");
        assertThat(selected()).as("round again").isEqualTo(one);

        fx.onEdt(window, window.responsePane::clearResponse);
        assertThat(window.responseBody.getHighlighter().getHighlights()).isEmpty();
        assertThat(window.responsePane.armedResponse()).isNull();
        enter(); // nothing to go to, and no exception
    }

    @Test
    @DisplayName("Save writes the body as it arrived, not as it is shown, and says when the capture was cut or the file could not be written")
    void save() throws Exception {
        ApiResponse cut = body("{\"name\":\"Zo\u00eb\"}", true);
        shows(cut, "{\n  \"name\": \"Zo\u00eb\"\n}");
        Path file = chosen.resolve("answer.json");
        new Person().does(() -> window.responsePane.saveTo(cut, file.toFile()));
        assertThat(Files.readString(file, StandardCharsets.UTF_8)).isEqualTo("{\"name\":\"Zo\u00eb\"}");
        assertThat(StatusDisplayer.getDefault().getStatusText()).isEqualTo(Bundle.ApiClientTopComponent_savedTruncated());

        new Person().does(() -> window.responsePane.saveTo(body("all", false), file.toFile()));
        assertThat(StatusDisplayer.getDefault().getStatusText()).isEqualTo(Bundle.ApiClientTopComponent_savedFile("answer.json"));

        new Person().does(() -> window.responsePane.saveTo(cut, chosen.resolve("no/such/answer.json").toFile()));
        assertThat(StatusDisplayer.getDefault().getStatusText()).contains("answer.json")
                .isNotEqualTo(Bundle.ApiClientTopComponent_savedFile("answer.json"));
    }

    @Test
    @DisplayName("the find key in the answer leads to the find bar, and Save with no answer says that there is none")
    void withoutAnAnswer() throws Exception {
        var find = window.responseBody.getActionMap().get("nmox-find-in-body");
        assertThat(window.responseBody.getInputMap().allKeys()).anyMatch(k ->
                "nmox-find-in-body".equals(window.responseBody.getInputMap().get(k)));
        fx.onEdt(window, () -> {
            window.responsePane.responseFind.setText("cat");
            find.actionPerformed(new ActionEvent(window.responseBody, ActionEvent.ACTION_PERFORMED, ""));
        });
        assertThat(window.responsePane.responseFind.getSelectedText()).as("typing replaces the last search").isEqualTo("cat");

        shows(ApiResponse.failure(1, "refused"), null);
        // a chooser cannot open here: one that is asked for throws
        fx.onEdt(window, () -> savePressed(window));
        assertThat(StatusDisplayer.getDefault().getStatusText()).isEqualTo(Bundle.ApiClientTopComponent_noResponseToSave());
    }

    private static boolean savePressed(java.awt.Container in) {
        for (java.awt.Component c : in.getComponents()) {
            if (c instanceof javax.swing.JButton button && Bundle.ApiClientTopComponent_saveBody().equals(button.getText())) {
                button.doClick(0);
                return true;
            }
            if (c instanceof java.awt.Container more && savePressed(more)) {
                return true;
            }
        }
        return false;
    }
}
