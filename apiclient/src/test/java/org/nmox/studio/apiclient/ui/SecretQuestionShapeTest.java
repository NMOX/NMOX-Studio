package org.nmox.studio.apiclient.ui;

import java.io.File;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import javax.swing.JComponent;
import javax.swing.JScrollPane;
import javax.swing.JTextArea;
import javax.swing.KeyStroke;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.nmox.studio.apiclient.api.ApiClient;
import org.nmox.studio.apiclient.api.ApiResponse;
import org.nmox.studio.apiclient.api.MemoryKeyring;
import org.nmox.studio.apiclient.api.RecordingKeyring;
import org.nmox.studio.apiclient.api.SecretLedger.Place;
import org.nmox.studio.apiclient.api.SecretVariables;
import org.nmox.studio.apiclient.api.SecretVariables.Op;
import org.nmox.studio.apiclient.api.StoredSecrets;
import org.nmox.studio.apiclient.model.ApiModel.AuthType;
import org.nmox.studio.apiclient.model.ApiModel.Environment;
import org.nmox.studio.apiclient.model.ApiModel.Pair;
import org.nmox.studio.apiclient.model.ApiModel.Request;

import static org.assertj.core.api.Assertions.assertThat;
import static org.nmox.studio.apiclient.ui.SecretWindowFixture.strip;

/**
 * The question stays readable however much it has to say, and the small
 * refusals around it are sentences: a value with a line break, a redirect
 * to something that is no address, and a row that is switched off, which
 * asks nothing at all.
 */
class SecretQuestionShapeTest {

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

    private static List<String> hosts(int count) {
        List<String> been = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            been.add("https://h" + i + ".example.com:443");
        }
        return been;
    }

    private static String question(List<String> variable, List<String> token) {
        Map<String, SecretHosts.Line> lines = new LinkedHashMap<>();
        if (variable != null) {
            lines.put("api_key", new SecretHosts.Line(variable, Set.of(), EnumSet.of(Place.CREDENTIAL)));
        }
        return SecretHosts.question(new SecretHosts.Ask("https://new.example.com:443", lines,
                token == null ? null : new SecretHosts.Token(token, null, false), true, true));
    }

    @Test
    @DisplayName("s2: at most five past places are listed, the newest, and then a count: for a variable, for a token, and for what a yes covers")
    void fivePlacesAndACount() {
        String five = "https://h27.example.com:443, https://h28.example.com:443, https://h29.example.com:443,"
                + " https://h30.example.com:443, https://h31.example.com:443 and 27 more";

        String variable = question(hosts(32), null);
        assertThat(variable).contains(five).doesNotContain("h26.");
        String token = question(null, hosts(32));
        assertThat(token.split(java.util.regex.Pattern.quote(five), -1)).as("where it has been, and what a yes covers")
                .hasSize(3);
        assertThat(token).doesNotContain("h26.");
        assertThat(question(null, hosts(5))).contains("https://h0.example.com:443, ").doesNotContain(" more");
        assertThat(question(null, hosts(6))).contains(" and 1 more").doesNotContain("h0.");
    }

    @Test
    @DisplayName("s2: the button says Send and nothing else; the host is in the text")
    void theButtonIsShort() {
        assertThat(Bundle.ApiClientTopComponent_secretHostSend()).isEqualTo("Send");
        assertThat(question(null, List.of())).contains("https://new.example.com:443");
    }

    @Test
    @DisplayName("s2: a long question scrolls and starts at its top; nothing in it takes the keyboard from the buttons, and the arrow and page keys scroll it from there")
    void aLongQuestionScrolls() {
        String longest = question(hosts(32), hosts(32)) + "\n" + "one more line\n".repeat(60);
        JScrollPane pane = ApiClientTopComponent.questionPane(longest, "Send it?");
        JTextArea area = (JTextArea) pane.getViewport().getView();

        assertThat(pane.getPreferredSize().height).isEqualTo(ApiClientTopComponent.QUESTION_HEIGHT);
        assertThat(area.getPreferredSize().height).isGreaterThan(ApiClientTopComponent.QUESTION_HEIGHT);
        assertThat(area.getText()).isEqualTo(longest);
        assertThat(area.getCaretPosition()).isZero();
        assertThat(area.isFocusable()).isFalse();
        assertThat(pane.isFocusable()).isFalse();
        assertThat(pane.getVerticalScrollBar().isFocusable()).isFalse();
        assertThat(area.getAccessibleContext().getAccessibleName()).isEqualTo("Send it?");
        assertThat(pane.getAccessibleContext().getAccessibleName()).isEqualTo("Send it?");
        for (String key : List.of("UP", "DOWN", "PAGE_UP", "PAGE_DOWN", "HOME", "END")) {
            Object action = pane.getInputMap(JComponent.WHEN_IN_FOCUSED_WINDOW).get(KeyStroke.getKeyStroke(key));
            assertThat(pane.getActionMap().get(action)).as(key).isNotNull();
        }

        JScrollPane small = ApiClientTopComponent.questionPane("One line.", "Send it?");
        assertThat(small.getPreferredSize().height).isLessThan(60);
    }

    // ---- a value with a line break ----

    private ApiClientTopComponent withKey(String value, java.util.function.Consumer<Request> shape) throws Exception {
        Environment env = fx.workspaceOnDisk(dir, "/pets");
        StoredSecrets.written(dir, env.id, List.of(Op.save("api_key", value)));
        ApiClientTopComponent window = fx.loaded(dir);
        Request r = SecretWindowFixture.first(window);
        fx.onEdt(window, () -> {
            r.url = fx.host() + "/pets";
            r.headers.clear();
            shape.accept(r);
        });
        fx.settle(window);
        return window;
    }

    @Test
    @DisplayName("s3: a secret with a line break in a header: the strip names the variable and the trouble, and nothing is sent")
    void aLineBreakInAHeaderIsSaid() throws Exception {
        ApiClientTopComponent window = withKey("FAKE-KEY-0001\n",
                r -> r.headers.add(new Pair("X-Api-Key", "{{api_key}}")));

        fx.send(window);

        assertThat(strip(window)).isEqualTo("Not sent — the value of {{api_key}} has a line break in it, and a request"
                + " header cannot carry one. Set it again in Variables…, without the line break.");
        assertThat(fx.seen).isEmpty();
    }

    @Test
    @DisplayName("in a Bearer token the ends are trimmed and the middle is refused; Basic carries it; a switched-off row does not matter")
    void aLineBreakWhereItDoesAndDoesNotMatter() throws Exception {
        ApiClientTopComponent window = withKey("FAKE-KEY-0001\r\n", r -> {
            r.authType = AuthType.BEARER;
            r.authToken = "{{api_key}}";
        });
        Request r = SecretWindowFixture.first(window);
        fx.send(window);
        assertThat(fx.seen).containsExactly("/pets | null | Bearer FAKE-KEY-0001");

        fx.onEdt(window, () -> r.authToken = "{{api_key}}-tail");
        fx.send(window);
        assertThat(strip(window)).startsWith("Not sent — the value of {{api_key}} has a line break in it");
        assertThat(fx.seen).hasSize(1);

        fx.onEdt(window, () -> {
            r.authType = AuthType.BASIC;
            r.authToken = "deploy:{{api_key}}";
            Pair off = new Pair("X-Off", "{{api_key}}");
            off.enabled = false;
            r.headers.add(off);
        });
        fx.send(window);
        assertThat(fx.seen).hasSize(2);
    }

    @Test
    @DisplayName("a saved token with a line break inside it is said to have one, and is not quoted")
    void aTokenWithALineBreakIsSaid() throws Exception {
        ApiClientTopComponent window = withKey("unused", r -> {
            r.authType = AuthType.BEARER;
            r.authToken = "FAKE-TOKEN\nSECOND";
        });

        fx.send(window);

        assertThat(strip(window)).isEqualTo("Not sent — this request’s saved token or password has a line break in it,"
                + " and a request header cannot carry one. Type it again on the Auth tab, without the line break.");
        assertThat(fx.seen).isEmpty();
    }

    // ---- a row that is switched off ----

    @Test
    @DisplayName("a secret in a switched-off row and in a GET's body is not read from the keychain, not asked about, and not missed when it has no value")
    void aSwitchedOffRowReadsNothing() throws Exception {
        RecordingKeyring.reset();
        MemoryKeyring.restore(true);
        try {
            ApiClientTopComponent window = withKey("FAKE-KEY-0001", r -> {
                Pair off = new Pair("X-Off", "{{api_key}}");
                off.enabled = false;
                r.headers.add(off);
                r.body = "{{api_key}}";
            });
            RecordingKeyring.forgetCalls();
            Environment env = SecretWindowFixture.workspace(window).environments.get(0);
            String slot = "nmox.api." + SecretVariables.slot(dir, env.id, "api_key");

            fx.send(window);

            assertThat(fx.seen).hasSize(1);
            assertThat(fx.asked).isEmpty();
            assertThat(RecordingKeyring.calls()).extracting(RecordingKeyring.Call::key).doesNotContain(slot);

            StoredSecrets.written(dir, env.id, List.of(Op.delete("api_key")));
            fx.send(window);
            assertThat(fx.seen).as("no value on this machine, and none needed").hasSize(2);
        } finally {
            RecordingKeyring.reset();
            MemoryKeyring.force();
        }
    }

    // ---- a redirect to something that is no address ----

    @Test
    @DisplayName("s4: a Location that cannot be read gets a sentence; what the server wrote is redacted, on one line, and cut")
    void anUnreadableLocationIsASentence() throws Exception {
        fx.own.createContext("/unreadable", ex -> {
            ex.getResponseHeaders().set("Location", "http://[" + ex.getRequestHeaders().getFirst("X-Api-Key") + "/x");
            ex.sendResponseHeaders(302, -1);
            ex.close();
        });
        ApiClientTopComponent window = withKey("FAKE-KEY-0001-LONG", r -> {
            r.url = fx.host() + "/unreadable";
            r.headers.add(new Pair("X-Api-Key", "{{api_key}}"));
        });

        fx.send(window);

        assertThat(strip(window)).startsWith("302 — not followed. The server pointed to http://[")
                .endsWith(", which cannot be read as an address.").doesNotContain("FAKE-KEY");

        String shown = ApiClientTopComponent.redirectStopped(new ApiClient.Outcome(
                new ApiResponse(301, 1, 0, Map.of(), "", null, false), 0, ApiClient.Stop.UNREADABLE,
                "http://a\tb" + "L".repeat(200_000), null),
                SecretVariables.Resolved.plain(Map.of()).redaction(new Request()));
        assertThat(shown).startsWith("301 — not followed. The server pointed to http://a bLLL").contains("L…, which")
                .hasSizeLessThan(420);
    }
}
