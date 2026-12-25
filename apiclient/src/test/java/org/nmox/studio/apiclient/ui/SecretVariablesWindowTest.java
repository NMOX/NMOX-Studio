package org.nmox.studio.apiclient.ui;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import java.util.logging.Handler;
import java.util.logging.Level;
import java.util.logging.LogRecord;
import java.util.logging.Logger;
import javax.swing.SwingUtilities;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.nmox.studio.apiclient.api.SecretRedaction;
import org.nmox.studio.apiclient.api.SecretVariables;
import org.nmox.studio.apiclient.api.SecretVariables.Op;
import org.nmox.studio.apiclient.api.StoredSecrets;
import org.nmox.studio.apiclient.api.VariableEdits;
import org.nmox.studio.apiclient.api.WorkspaceIO;
import org.nmox.studio.apiclient.model.ApiModel.AuthType;
import org.nmox.studio.apiclient.model.ApiModel.Environment;
import org.nmox.studio.apiclient.model.ApiModel.Request;
import org.nmox.studio.apiclient.model.ApiModel.Workspace;

import static org.assertj.core.api.Assertions.assertThat;
import static org.nmox.studio.apiclient.ui.SecretWindowFixture.MARKER;
import static org.nmox.studio.apiclient.ui.SecretWindowFixture.call;
import static org.nmox.studio.apiclient.ui.SecretWindowFixture.everythingUnder;
import static org.nmox.studio.apiclient.ui.SecretWindowFixture.field;
import static org.nmox.studio.apiclient.ui.SecretWindowFixture.strip;
import static org.nmox.studio.apiclient.ui.SecretWindowFixture.workspace;

/**
 * Secret variables, driven through the REAL window against a real in-JVM
 * server: Send, the refusal, what Explain would be given, Copy as cURL,
 * the Variables dialog's OK, an environment's delete, and what a load says
 * about an older workspace.
 *
 * <p>Every test plants one unmistakable value in the in-memory keychain
 * and then reads everything the window wrote or showed for it: the project
 * folder, the personal state folder, the strip, the panes, the clipboard
 * text, the log. The order of an edit's keychain and file halves is {@link
 * SecretEditsWindowTest}'s; where a secret may be sent is {@link
 * SecretHostQuestionWindowTest}'s.
 */
class SecretVariablesWindowTest {

    @TempDir
    Path personal;

    private SecretWindowFixture fx;

    @BeforeEach
    void isolate() throws Exception {
        fx = new SecretWindowFixture(personal);
    }

    @AfterEach
    void restore() {
        fx.close();
    }

    // ---- Send ----

    @Test
    @DisplayName("Send reads the secret from the keychain, the server gets it, and nothing the window wrote or shows holds it")
    void sendResolvesAndLeavesNoTrace(@TempDir File dir) throws Exception {
        Environment e = fx.workspaceOnDisk(dir, "/pets");
        StoredSecrets.written(dir, e.id, List.of(Op.save("api_key", MARKER)));
        ApiClientTopComponent window = fx.loaded(dir);

        fx.send(window);
        fx.save(window);

        assertThat(fx.seen).as("the value arrived where {{api_key}} was typed")
                .containsExactly("/pets?key=" + MARKER + " | " + MARKER + " | null");
        assertThat(strip(window)).contains("200").doesNotContain(MARKER);

        Workspace w = workspace(window);
        assertThat(w.history).as("the send was recorded").hasSize(1);
        assertThat(w.history.get(0).url).as("as authored").contains("{{api_key}}").doesNotContain(MARKER);
        assertThat(w.history.get(0).headers.get(0).value).isEqualTo("{{api_key}}");
        assertThat(w.active().variables).doesNotContainKey("api_key");

        assertThat(everythingUnder(dir.toPath())).as("the project folder: the file, any .bak, any temp")
                .contains("\"secrets\"").doesNotContain(MARKER);
        assertThat(everythingUnder(personal)).as("this person's state: the history, and where the secret has been")
                .contains("{{api_key}}").contains(fx.host()).doesNotContain(MARKER);
        for (String pane : new String[] {"responseBody", "responseHeaders", "urlField"}) {
            assertThat(((javax.swing.text.JTextComponent) field(window, pane)).getText()).as(pane)
                    .doesNotContain(MARKER);
        }
    }

    @Test
    @DisplayName("a secret with no value on this machine: Send is refused in words, nothing reaches the server, nothing is recorded, nothing is asked")
    void aMissingSecretIsRefused(@TempDir File dir) throws Exception {
        fx.workspaceOnDisk(dir, "/pets"); // a teammate's clone: the name, and no value
        ApiClientTopComponent window = fx.loaded(dir);

        fx.send(window);

        assertThat(strip(window)).isEqualTo("Not sent — no value on this machine for {{api_key}}."
                + " A secret variable’s value is kept in each person’s own keychain, never in the shared file:"
                + " set yours in Variables…");
        assertThat(fx.seen).as("not as an empty string, not as {{api_key}}: not at all").isEmpty();
        assertThat(workspace(window).history).as("nothing was sent").isEmpty();
        assertThat(fx.asked).as("there is nothing to send, so there is nothing to ask").isEmpty();
    }

    // ---- what Explain would be given ----

    @Test
    @DisplayName("a server that echoes the key: the pane shows its answer, and what Explain would send says {{api_key}}")
    void anEchoIsRedactedForExplain(@TempDir File dir) throws Exception {
        Environment e = fx.workspaceOnDisk(dir, "/echo");
        StoredSecrets.written(dir, e.id, List.of(Op.save("api_key", MARKER)));
        ApiClientTopComponent window = fx.loaded(dir);

        fx.send(window);

        assertThat(window.armedResponse().body()).as("the server's answer is the user's to read").contains(MARKER);
        String[] disclosure = window.explainDisclosure();
        assertThat(disclosure[0]).as("the consent line: by default the response's values and body stay here")
                .startsWith("the request's method and URL as written").contains("NOT header values and NOT the body");
        assertThat(disclosure[1]).doesNotContain("you sent").doesNotContain("Body:").doesNotContain(MARKER);
        assertThat(window.explainIncluded()[1]).as("what the person would be shown to include")
                .contains("{\"you sent\":\"{{api_key}}\"}").doesNotContain(MARKER);
        assertThat(window.disclosable().response().headers().entrySet().stream()
                .filter(h -> "x-echo".equalsIgnoreCase(h.getKey())).findFirst().orElseThrow().getValue())
                .containsExactly("{{api_key}}");
        SwingUtilities.invokeAndWait(window::clearResponse);
        assertThat(window.disclosable()).as("a re-aim forgets it with the response").isNull();
        assertThat(window.explainDisclosure()).isNull();
        assertThat(window.explainIncluded()).isNull();
    }

    @Test
    @DisplayName("Explain on a response to a request that used a secret: asked every time, and by default NO header value and NO body leave")
    void explainSendsNoBodyByDefault(@TempDir File dir) throws Exception {
        Environment e = fx.workspaceOnDisk(dir, "/echo");
        StoredSecrets.written(dir, e.id, List.of(Op.save("api_key", MARKER)));
        ApiClientTopComponent window = fx.loaded(dir);
        fx.send(window);

        fx.explain(window);
        fx.explain(window);

        assertThat(fx.explainAsked).as("its own question, each time: KVASIR's consent is given once and for all")
                .hasSize(2);
        assertThat(fx.explainAsked.get(0)).isEqualTo("Explain sends the request's method and URL as written"
                + " (variables not filled in, query values masked), the response status, and which of the usual"
                + " response headers are present (their names, and a count of any others). NOT header values and NOT"
                + " the body: this request sent a secret, and a server can send a secret back in a form that cannot"
                + " be recognised. | include offered: true");
        assertThat(fx.previewed).as("the default shows no preview: there is nothing of the response in it").isEmpty();
        assertThat(fx.explained).hasSize(2);
        org.nmox.studio.core.spi.KvasirAsk.Disclosure left = fx.explained.get(0);
        assertThat(left.body()).isEqualTo("An HTTP response I need explained.\n\n"
                + "Request: GET {{base_url}}/echo?key=…\n"
                + "Status: 200\n"
                + "Response header names: Content-Length, Content-Type, Date (and 1 other header)\n"
                + "[The response header values and the body are not included: the request used a secret, and a"
                + " server can send a secret back in a form that cannot be recognised.]\n\n"
                + "What does this response mean, and what should I check first?");
        assertThat(window.armedResponse().headers().keySet()).as("the one that is counted, not named: the server's own")
                .anyMatch("x-echo"::equalsIgnoreCase);
        assertThat(left.body() + left.what() + left.title()).doesNotContain(MARKER).doesNotContain("you sent")
                .doesNotContain("127.0.0.1").doesNotContainIgnoringCase("x-echo");
        assertThat(left.what()).contains("NOT header values and NOT the body");
    }

    @Test
    @DisplayName("Include the Response…: the person is shown the exact text, redacted, and only Send This from that view sends it")
    void explainIncludesOnlyFromThePreview(@TempDir File dir) throws Exception {
        Environment e = fx.workspaceOnDisk(dir, "/echo");
        StoredSecrets.written(dir, e.id, List.of(Op.save("api_key", MARKER)));
        ApiClientTopComponent window = fx.loaded(dir);
        fx.send(window);
        fx.explainAnswer = ApiClientTopComponent.ExplainChoice.INCLUDE;

        fx.previewAnswer = false;
        fx.explain(window);
        assertThat(fx.previewed).hasSize(1);
        assertThat(fx.explained).as("Cancel in the preview: nothing left").isEmpty();

        fx.previewAnswer = true;
        fx.explain(window);

        assertThat(fx.explained).hasSize(1);
        assertThat(fx.explained.get(0).body()).as("what was shown is what was sent, to the character")
                .isEqualTo(fx.previewed.get(1))
                .contains("Body:\n{\"you sent\":\"{{api_key}}\"}").contains("x-echo: {{api_key}}")
                .doesNotContain(MARKER);
        assertThat(fx.explained.get(0).what()).contains("as shown to you before sending");

        fx.explainAnswer = ApiClientTopComponent.ExplainChoice.CANCEL;
        fx.explain(window);
        assertThat(fx.explained).as("Cancel at the first question").hasSize(1);
    }

    @Test
    @DisplayName("the preview tells the reader what was taken out and what to look for; neither it nor the consent lines claim the search is complete")
    void thePreviewSaysWhatToLookFor() {
        String lead = Bundle.ApiClientTopComponent_explainPreviewLead();
        assertThat(lead).isEqualTo("This is exactly what would be sent. Taken out of it: this request’s secrets as"
                + " written, in any letter case, and their percent-encoded, escaped, hex and base64 forms. A server"
                + " can still send a secret back changed in a way that cannot be recognised (cut short, masked,"
                + " reversed, encoded twice). Read it before sending.");
        for (String said : List.of(lead, org.nmox.studio.apiclient.api.ResponseDisclosure.whatIncluded(),
                org.nmox.studio.apiclient.api.ResponseDisclosure.what(SecretRedaction.Withheld.BY_DEFAULT))) {
            assertThat(said.toLowerCase(java.util.Locale.ROOT)).as(said)
                    .doesNotContain("all forms").doesNotContain("every form").doesNotContain("any form")
                    .doesNotContain("guarantee").doesNotContain("safe to").doesNotContain("known forms")
                    .doesNotContain("removed completely").doesNotContain("cannot leak");
        }
        assertThat(org.nmox.studio.apiclient.api.ResponseDisclosure.whatIncluded())
                .contains("with the forms of this request's secrets that can be recognised taken out");
    }

    @Test
    @DisplayName("an honest server's decoded echo (+ as a space) through the window: not in the default, redacted in the preview")
    void aDecodedEchoNeverLeavesTheWindow(@TempDir File dir) throws Exception {
        String key = "abc+def/ghi123==";
        Environment e = fx.workspaceOnDisk(dir, "/decoded");
        StoredSecrets.written(dir, e.id, List.of(Op.save("api_key", key)));
        ApiClientTopComponent window = fx.loaded(dir);
        Request r = workspace(window).collections.get(0).requests.get(0);
        fx.onEdt(window, r.headers::clear);

        fx.send(window);
        assertThat(window.armedResponse().body()).as("the echo is real: the query came back decoded")
                .isEqualTo("key=abc def/ghi123==");

        fx.explain(window);
        fx.explainAnswer = ApiClientTopComponent.ExplainChoice.INCLUDE;
        fx.explain(window);

        assertThat(fx.explained).hasSize(2);
        assertThat(fx.explained.get(0).body()).as("the default").doesNotContain("abc def").doesNotContain("Body:");
        assertThat(fx.explained.get(1).body()).as("included").contains("Body:\nkey={{api_key}}")
                .doesNotContain("abc def").doesNotContain("ghi123");
    }

    @Test
    @DisplayName("a request that used no secret is explained as before: no question of API Studio's own, and the response goes")
    void explainWithoutASecretAsksNothingMore(@TempDir File dir) throws Exception {
        Environment e = fx.workspaceOnDisk(dir, "/pets");
        StoredSecrets.written(dir, e.id, List.of(Op.save("api_key", MARKER)));
        ApiClientTopComponent window = fx.loaded(dir);
        Request r = workspace(window).collections.get(0).requests.get(0);
        fx.onEdt(window, () -> {
            r.url = "{{base_url}}/pets";
            r.headers.clear();
        });
        fx.send(window);

        fx.explain(window);

        assertThat(fx.explainAsked).isEmpty();
        assertThat(fx.explained).hasSize(1);
        assertThat(fx.explained.get(0).body()).contains("Body:\n{\"ok\":true}");
    }

    @Test
    @DisplayName("Basic auth made from a secret, a server that echoes request headers: Explain gets neither base64(user:value) nor the value")
    void basicAuthEchoedAsBase64IsNotDisclosed(@TempDir File dir) throws Exception {
        Environment e = fx.workspaceOnDisk(dir, "/headers");
        StoredSecrets.written(dir, e.id, List.of(Op.save("api_key", MARKER)));
        ApiClientTopComponent window = fx.loaded(dir);
        Request r = workspace(window).collections.get(0).requests.get(0);
        fx.onEdt(window, () -> {
            r.url = "{{base_url}}/headers";
            r.headers.clear();
            r.authType = AuthType.BASIC;
            r.authToken = "deploy:{{api_key}}";
        });

        fx.send(window);

        String wire = Base64.getEncoder().encodeToString(("deploy:" + MARKER).getBytes(StandardCharsets.UTF_8));
        assertThat(window.armedResponse().body()).as("the echo is real: the pane holds the header as sent")
                .contains("Basic " + wire);
        assertThat(window.explainDisclosure()[1]).as("the default").doesNotContain("Basic").doesNotContain("Body:");
        String[] disclosure = window.explainIncluded();
        assertThat(disclosure[1]).doesNotContain(wire).doesNotContain(wire.replace("=", ""))
                .doesNotContain(MARKER).contains("Basic deploy:{{api_key}}");
        assertThat(strip(window)).doesNotContain(MARKER).doesNotContain(wire);
    }

    @Test
    @DisplayName("a secret shorter than eight characters: Include the Response… is not offered, and the question says why")
    void aShortSecretWithholdsWhatExplainSends(@TempDir File dir) throws Exception {
        Environment e = fx.workspaceOnDisk(dir, "/echo");
        StoredSecrets.written(dir, e.id, List.of(Op.save("api_key", "ok")));
        ApiClientTopComponent window = fx.loaded(dir);

        fx.send(window);

        assertThat(window.armedResponse().body()).as("on screen, the answer is whole").contains("{\"you sent\":\"ok\"}");
        assertThat(window.disclosable().withheld()).isEqualTo(SecretRedaction.Withheld.SHORT_SECRET);
        assertThat(window.explainIncluded()).as("nothing the search stands behind could be shown").isNull();

        // even an answer of Include cannot include: the choice is not there to be taken
        fx.explainAnswer = ApiClientTopComponent.ExplainChoice.INCLUDE;
        fx.explain(window);
        assertThat(fx.explained).isEmpty();
        assertThat(fx.previewed).isEmpty();
        fx.explainAnswer = ApiClientTopComponent.ExplainChoice.WITHOUT;
        fx.explain(window);

        assertThat(fx.explainAsked.get(0)).endsWith("\n\nThe response cannot be included: this request sent a secret"
                + " shorter than 8 characters, which cannot be told from ordinary text."
                + " | include offered: false");
        assertThat(fx.explained).hasSize(1);
        assertThat(fx.explained.get(0).body()).doesNotContain("you sent").doesNotContain("Body:")
                .contains("Status: 200")
                .contains("[The response header values and the body are not included:");
    }

    // ---- the log ----

    /** Collects what the window's logger was given while a test ran. */
    private static final class Records extends Handler implements AutoCloseable {
        final List<LogRecord> seen = java.util.Collections.synchronizedList(new ArrayList<>());
        private final Logger logger = Logger.getLogger(ApiClientTopComponent.class.getName());
        private final boolean parentWas = logger.getUseParentHandlers();

        Records() {
            setLevel(Level.ALL);
            logger.addHandler(this);
            logger.setUseParentHandlers(false); // the stack trace is the test's to read, not the console's
        }

        @Override
        public void publish(LogRecord record) {
            seen.add(record);
        }

        @Override
        public void flush() {
        }

        @Override
        public void close() {
            logger.removeHandler(this);
            logger.setUseParentHandlers(parentWas);
        }

        /** Everything a record would print: its message, its parameters, its exception and that exception's causes. */
        static String text(LogRecord r) {
            StringBuilder all = new StringBuilder(String.valueOf(r.getMessage()));
            if (r.getParameters() != null) {
                all.append(java.util.Arrays.toString(r.getParameters()));
            }
            for (Throwable t = r.getThrown(); t != null; t = t.getCause()) {
                all.append('\n').append(t);
            }
            return all.toString();
        }
    }

    @Test
    @DisplayName("a send that throws with the secret in its message: the log gets a record, the record and the strip say {{api_key}}")
    void aThrowingSendLogsNoValue(@TempDir File dir) throws Exception {
        Environment e = fx.workspaceOnDisk(dir, "/pets");
        StoredSecrets.written(dir, e.id, List.of(Op.save("api_key", MARKER)));
        ApiClientTopComponent window = fx.loaded(dir);
        // the HTTP client quoting the resolved URL in an exception it throws
        window.sender = (request, resolved, jar) -> {
            throw new IllegalStateException("cannot dial http://x/?key=" + resolved.vars().get("api_key"),
                    new RuntimeException("cause: " + resolved.vars().get("api_key")));
        };

        try (Records records = new Records()) {
            fx.send(window);

            assertThat(records.seen).as("the worker's failure path logged: this test saw it").isNotEmpty();
            LogRecord failure = records.seen.stream()
                    .filter(r -> "API send worker failed".equals(r.getMessage())).findFirst().orElseThrow();
            assertThat(failure.getLevel()).isEqualTo(Level.WARNING);
            assertThat(failure.getThrown()).as("the stack is kept").isNotNull();
            assertThat(Records.text(failure)).contains("{{api_key}}");
            for (LogRecord r : records.seen) {
                assertThat(Records.text(r)).as("no record holds the value").doesNotContain(MARKER);
            }
        }
        assertThat(strip(window)).contains("cannot dial http://x/?key={{api_key}}").doesNotContain(MARKER);
    }

    // ---- Copy ----

    @Test
    @DisplayName("Copy as cURL and Copy as fetch keep {{api_key}} as written, and the strip says which secrets were left")
    void copyKeepsThePlaceholder(@TempDir File dir) throws Exception {
        Environment e = fx.workspaceOnDisk(dir, "/pets");
        StoredSecrets.written(dir, e.id, List.of(Op.save("api_key", MARKER)));
        ApiClientTopComponent window = fx.loaded(dir);
        List<String> copied = java.util.Collections.synchronizedList(new ArrayList<>());
        window.clipboard = copied::add;
        Request r = workspace(window).collections.get(0).requests.get(0);
        // a Params row is encoded onto the URL: the reference in it must stay readable
        fx.onEdt(window, () -> r.params.add(
                new org.nmox.studio.apiclient.model.ApiModel.Pair("sig", "v1 {{api_key}}")));

        int expected = 0;
        for (String gesture : new String[] {"copyAsCurl", "copyAsFetch"}) {
            SwingUtilities.invokeAndWait(() -> {
                try {
                    call(window, gesture);
                } catch (Exception ex) {
                    throw new IllegalStateException(ex);
                }
            });
            expected++;
            for (long until = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
                    copied.size() < expected && System.nanoTime() < until;) {
                Thread.sleep(10);
            }
            SwingUtilities.invokeAndWait(() -> { });
            assertThat(strip(window)).as(gesture)
                    .endsWith(" Secret variables are copied as written, not filled in: {{api_key}}.");
        }

        assertThat(copied).hasSize(2);
        assertThat(copied.get(0)).startsWith("curl ")
                .contains("http://127.0.0.1:" + fx.port + "/pets?key={{api_key}}&sig=v1+{{api_key}}")
                .contains("X-Api-Key: {{api_key}}").doesNotContain(MARKER).doesNotContain("%7B%7B");
        assertThat(copied.get(1)).contains("fetch(").contains("sig=v1+{{api_key}}")
                .doesNotContain(MARKER).doesNotContain("%7B%7B");
        assertThat(fx.asked).as("a copy sends nothing and asks nothing").isEmpty();
    }

    @Test
    @DisplayName("the copy status: 'includes the auth secret' only when a token was written; an Auth field that is a secret variable was not")
    void copyStatusTellsTheTruth() {
        Request r = new Request();
        r.url = "https://x/{{plain}}";
        assertThat(ApiClientTopComponent.copyStatus(true, r, java.util.Set.of("api_key")))
                .as("no secret named: the old line, alone").isEqualTo("curl command copied.");

        r.authType = AuthType.BEARER;
        r.authToken = "{{api_key}}";
        assertThat(ApiClientTopComponent.copyStatus(true, r, java.util.Set.of("api_key")))
                .isEqualTo("curl command copied. Secret variables are copied as written, not filled in: {{api_key}}.");
        assertThat(ApiClientTopComponent.copyStatus(false, r, java.util.Set.of("api_key")))
                .startsWith("fetch() snippet copied. Secret variables are copied as written");

        r.authToken = "typed-token";
        assertThat(ApiClientTopComponent.copyStatus(true, r, java.util.Set.of("api_key")))
                .as("a typed token IS in the text").isEqualTo("curl command copied — includes the auth secret.");
        assertThat(ApiClientTopComponent.copyVariables(null)).isEmpty();
    }

    // ---- the Variables dialog's OK ----

    @Test
    @DisplayName("marking a plain variable secret: the keychain has the value, the file loses it AT ONCE (no debounce), and the next Send works")
    void markingMovesTheValue(@TempDir File dir) throws Exception {
        Environment onDisk = fx.workspaceOnDisk(dir, "/pets");
        ApiClientTopComponent window = fx.loaded(dir);
        Environment env = workspace(window).active();
        assertThat(env.id).isEqualTo(onDisk.id);

        // "token" starts plain, in the file
        fx.onEdt(window, () -> env.variables.put("token", MARKER));
        fx.save(window);
        assertThat(everythingUnder(dir.toPath())).contains(MARKER);

        // the dialog: tick Secret on it, and give api_key a value
        List<VariableEdits.Row> rows = VariableEdits.rows(env);
        rows.stream().filter(r -> "token".equals(r.name)).findFirst().orElseThrow().secret = true;
        rows.stream().filter(r -> "api_key".equals(r.name)).findFirst().orElseThrow().value = "typed-in-dialog";
        // onEdt stops the debounce: whatever reaches the file now was written by the edit itself
        fx.onEdt(window, () -> window.applyVariableEdits(env, VariableEdits.plan(env, rows)));
        fx.settle(window);

        assertThat(env.secrets).containsExactlyInAnyOrder("api_key", "token");
        assertThat(SecretVariables.read(dir, env.id, List.of("token", "api_key")))
                .containsExactly(Map.entry("token", MARKER), Map.entry("api_key", "typed-in-dialog"));
        assertThat(Files.readString(SecretWindowFixture.file(dir)))
                .as("a secret's edit does not wait for the debounce").doesNotContain(MARKER).contains("\"token\"");

        fx.send(window);
        assertThat(fx.seen).containsExactly("/pets?key=typed-in-dialog | typed-in-dialog | null");
    }

    @Test
    @DisplayName("unticking Secret in the real dialog panel: the window's own reader fetches the value off the EDT, OK waits for it, the file gets it and the keychain slot is emptied")
    void unmarkingMovesItBack(@TempDir File dir) throws Exception {
        Environment onDisk = fx.workspaceOnDisk(dir, "/pets");
        StoredSecrets.written(dir, onDisk.id, List.of(Op.save("api_key", MARKER)));
        ApiClientTopComponent window = fx.loaded(dir);
        Workspace opened = workspace(window);
        Environment env = opened.active();

        // the dialog's panel, wired as editVariables wires it; the question answers yes
        VariablesPanel[] panel = new VariablesPanel[1];
        Thread[] answeredOn = new Thread[1];
        boolean[] okRan = {false};
        SwingUtilities.invokeAndWait(() -> {
            panel[0] = new VariablesPanel(VariableEdits.rows(env), window.secretReader(env), name -> true);
            VariablesTableModel model = panel[0].model();
            int row = -1;
            for (int i = 0; i < model.getRowCount(); i++) {
                if ("api_key".equals(model.getValueAt(i, VariablesTableModel.NAME))) {
                    row = i;
                }
            }
            model.setValueAt(false, row, VariablesTableModel.SECRET);
        });
        // OK is pressed as soon as the EDT is free again: before or after the keychain answered
        SwingUtilities.invokeAndWait(() -> {
            panel[0].commitEdit();
            panel[0].whenAnswered(() -> {
                answeredOn[0] = Thread.currentThread();
                okRan[0] = true;
                window.closeVariables(opened, env, panel[0].model().plan(env));
            });
        });
        for (long until = System.nanoTime() + TimeUnit.SECONDS.toNanos(20); System.nanoTime() < until;) {
            boolean[] done = new boolean[1];
            SwingUtilities.invokeAndWait(() -> done[0] = okRan[0]);
            if (done[0]) {
                break;
            }
            Thread.sleep(10);
        }
        fx.settle(window);

        assertThat(okRan[0]).as("OK ran once the keychain had answered").isTrue();
        assertThat(env.secrets).as("the untick was not dropped").isEmpty();
        assertThat(env.variables).containsEntry("api_key", MARKER);
        assertThat(Files.readString(SecretWindowFixture.file(dir))).contains(MARKER);
        assertThat(StoredSecrets.slot(dir, env.id, "api_key")).as("emptied once the file had the value").isEmpty();
        assertThat(fx.noticed).isEmpty();
    }

    // ---- an environment's delete ----

    @Test
    @DisplayName("deleting an environment takes its secrets out of the keychain, once the file is written without it")
    void deletingAnEnvironmentForgetsItsSecrets(@TempDir File dir) throws Exception {
        Environment onDisk = fx.workspaceOnDisk(dir, "/pets");
        StoredSecrets.written(dir, onDisk.id, List.of(Op.save("api_key", MARKER)));
        StoredSecrets.allow(dir, onDisk.id, "api_key", fx.host());
        ApiClientTopComponent window = fx.loaded(dir);
        Workspace w = workspace(window);
        Environment env = w.active();

        fx.onEdt(window, () -> window.removeEnvironment(env));
        fx.settle(window);

        assertThat(w.environments).isEmpty();
        assertThat(Files.readString(SecretWindowFixture.file(dir))).doesNotContain("\"Local\"");
        assertThat(StoredSecrets.slot(dir, onDisk.id, "api_key")).isEmpty();
        assertThat(StoredSecrets.hosts(dir, onDisk.id, "api_key")).as("its hosts are forgotten with it").isEmpty();
    }

    // ---- an older workspace ----

    private static final String OLD = "{\"version\":1,\"collections\":[{\"name\":\"C\",\"requests\":["
            + "{\"id\":\"r1\",\"name\":\"List\",\"method\":\"GET\",\"url\":\"{{base_url}}/x\",\"authType\":\"NONE\"}]}],"
            + "\"environments\":[{\"name\":\"Local\",\"variables\":{\"base_url\":\"http://localhost:3000\","
            + "\"api_key\":\"old-plain-key\",\"auth_url\":\"https://login.example.com\"}}]}";

    @Test
    @DisplayName("an older workspace's plain api_key is NOT moved by a load: it is said once, by name, and the file is untouched")
    void anOlderWorkspaceIsSaidNotMoved(@TempDir File dir) throws Exception {
        File file = new File(dir, WorkspaceIO.FILENAME);
        Files.writeString(file.toPath(), OLD, StandardCharsets.UTF_8);

        ApiClientTopComponent window = fx.loaded(dir);

        assertThat(fx.said).containsExactly(
                "Variables that look like credentials are in .nmoxapi.json as plain text"
                + " | Click to open Variables… and tick Secret to move a value to this machine’s keychain:"
                + " api_key, auth_url.");
        Environment env = workspace(window).active();
        assertThat(env.variables).as("still plain, still there").containsEntry("api_key", "old-plain-key");
        assertThat(env.secrets).isEmpty();
        assertThat(Files.readString(file.toPath())).as("a load writes nothing to the file").isEqualTo(OLD);
        assertThat(StoredSecrets.slot(dir, env.id, "api_key")).as("and nothing to a keychain").isEmpty();

        // once per name, per person: the next launch does not raise it again
        fx.said.clear();
        fx.loaded(dir);
        assertThat(fx.said).isEmpty();
    }

    @Test
    @DisplayName("a workspace bound read-only says nothing about its variables: nothing in it can be changed")
    void aReadOnlyWorkspaceIsNotNagged(@TempDir File dir) throws Exception {
        Files.writeString(new File(dir, WorkspaceIO.FILENAME).toPath(),
                OLD.replace("\"version\":1", "\"version\":" + (WorkspaceIO.FORMAT_VERSION + 1)),
                StandardCharsets.UTF_8);
        ApiClientTopComponent window = fx.loaded(dir);
        assertThat((boolean) field(window, "workspaceReadOnly")).isTrue();
        assertThat(fx.said).isEmpty();
    }

    @Test
    @DisplayName("a git merge that left version 1 beside a secrets list: the names are read as secrets and the file is written back as version 2")
    void aMergedVersionOneWithSecretsIsHealed(@TempDir File dir) throws Exception {
        Environment e = fx.workspaceOnDisk(dir, "/pets");
        Path file = SecretWindowFixture.file(dir);
        String json = Files.readString(file, StandardCharsets.UTF_8);
        String merged = json.replaceFirst("\"version\"\\s*:\\s*2", "\"version\": 1");
        assertThat(merged).isNotEqualTo(json).contains("\"secrets\"");
        Files.writeString(file, merged, StandardCharsets.UTF_8);

        ApiClientTopComponent window = fx.loaded(dir);

        Environment env = workspace(window).active();
        assertThat(env.secrets).as("read as a secret whatever the version says").containsExactly("api_key");
        assertThat(env.id).isEqualTo(e.id);
        assertThat((boolean) field(window, "workspaceReadOnly")).isFalse();
        String now = Files.readString(file, StandardCharsets.UTF_8);
        assertThat(now).as("written back at once, as the version that holds secrets")
                .containsPattern("\"version\"\\s*:\\s*2").contains("\"secrets\"");
    }

    @Test
    @DisplayName("the Variables dialog learns which secrets have no value here from this machine's record, and asks the keychain nothing")
    void whichHaveNoValue(@TempDir File dir) throws Exception {
        Environment onDisk = fx.workspaceOnDisk(dir, "/pets");
        StoredSecrets.written(dir, onDisk.id, List.of(Op.save("api_key", MARKER)));
        ApiClientTopComponent window = fx.loaded(dir);
        Environment env = workspace(window).active();
        assertThat(env.secrets).contains("api_key");
        VariablesPanel[] panel = new VariablesPanel[1];
        List<List<String>> reads = new ArrayList<>();
        SwingUtilities.invokeAndWait(() -> {
            env.secrets.add("other_key"); // what a teammate's file brings
            panel[0] = new VariablesPanel(VariableEdits.rows(env), (names, back) -> reads.add(names), name -> true);
            window.sayWhichHaveNoValue(env, panel[0]);
        });
        fx.await("the answer", () -> values(panel[0]).containsValue("Not set on this machine"));
        assertThat(values(panel[0])).containsEntry("other_key", "Not set on this machine")
                .containsEntry("api_key", VariablesTableModel.MASK);
        assertThat(reads).isEmpty();
    }

    private static java.util.Map<String, String> values(VariablesPanel panel) throws Exception {
        java.util.Map<String, String> out = new java.util.HashMap<>();
        SwingUtilities.invokeAndWait(() -> {
            VariablesTableModel m = panel.model();
            for (int i = 0; i < m.getRowCount(); i++) {
                out.put(String.valueOf(m.getValueAt(i, VariablesTableModel.NAME)),
                        String.valueOf(m.getValueAt(i, VariablesTableModel.VALUE)));
            }
        });
        return out;
    }
}
