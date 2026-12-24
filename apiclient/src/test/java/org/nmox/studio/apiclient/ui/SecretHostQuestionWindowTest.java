package org.nmox.studio.apiclient.ui;

import java.io.File;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.nmox.studio.apiclient.api.HttpFileCodec;
import org.nmox.studio.apiclient.api.SecretVariables.Op;
import org.nmox.studio.apiclient.api.StoredSecrets;
import org.nmox.studio.apiclient.api.VariableEdits;
import org.nmox.studio.apiclient.model.ApiModel.Environment;
import org.nmox.studio.apiclient.model.ApiModel.Pair;
import org.nmox.studio.apiclient.model.ApiModel.Request;
import org.nmox.studio.apiclient.model.ApiModel.Workspace;

import static org.assertj.core.api.Assertions.assertThat;
import static org.nmox.studio.apiclient.ui.SecretWindowFixture.MARKER;
import static org.nmox.studio.apiclient.ui.SecretWindowFixture.strip;
import static org.nmox.studio.apiclient.ui.SecretWindowFixture.workspace;

/**
 * Where a secret variable may be sent. The request is in a file meant to
 * be shared, and a secret goes wherever its URL points: a review imported
 * a {@code .http} request that named an existing {@code {{api_key}}}, and
 * Send delivered the key to the import's own host without a word.
 *
 * <p>Two real in-JVM servers stand for the host a secret belongs to and
 * for ANOTHER host. Every test reads what the other host actually
 * received, because "the question was asked" is not the claim: the claim
 * is that nothing arrives there unless the user said yes to that host.
 */
class SecretHostQuestionWindowTest {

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

    private ApiClientTopComponent window(String path) throws Exception {
        onDisk = fx.workspaceOnDisk(dir, path);
        StoredSecrets.written(dir, onDisk.id, List.of(Op.save("api_key", MARKER)));
        return fx.loaded(dir);
    }

    private List<String> hosts() {
        return StoredSecrets.hosts(dir, onDisk.id, "api_key");
    }

    /** A row added in the dialog, named, given a value and ticked Secret. */
    private static VariableEdits.Row added(String name, String value) {
        VariableEdits.Row row = new VariableEdits.Row(null, false, value);
        row.name = name;
        row.secret = true;
        return row;
    }

    // ---- the first send ----

    @Test
    @DisplayName("the first Send of a secret asks one question that names the variable and the host; yes is remembered for that host")
    void theFirstSendAsksOnce() throws Exception {
        ApiClientTopComponent window = window("/pets");
        assertThat(hosts()).as("never sent").isEmpty();

        fx.send(window);

        assertThat(fx.asked).hasSize(1);
        SecretHosts.Ask ask = fx.asked.get(0);
        assertThat(ask.host()).isEqualTo(fx.host());
        assertThat(ask.secrets()).containsExactly(Map.entry("api_key", List.of()));
        assertThat(SecretHosts.question(ask)).isEqualTo(
                "This request would send a secret variable to " + fx.host()
                + ", a host it has not been sent to from this machine:\n\n"
                + "{{api_key}} has not been sent anywhere yet.\n\n"
                + "A request can arrive in an import or in a teammate’s commit, and it sends a secret wherever its"
                + " URL points. Send only if " + fx.host() + " is where this secret belongs."
                + " The answer is remembered for this host.");
        assertThat(fx.seen).as("yes: it was sent").hasSize(1);
        assertThat(hosts()).containsExactly(fx.host());

        fx.send(window);
        assertThat(fx.asked).as("the same host is not asked about twice").hasSize(1);
        assertThat(fx.seen).hasSize(2);
    }

    @Test
    @DisplayName("the question comes BEFORE the keychain: Don't Send reads no secret at all, and the yes that follows reads it once")
    void dontSendNeverOpensTheKeychain() throws Exception {
        // the platform's own Keyring over a provider that records every call
        org.nmox.studio.apiclient.api.RecordingKeyring.reset();
        org.nmox.studio.apiclient.api.MemoryKeyring.restore(true);
        try {
            ApiClientTopComponent window = window("/pets");
            org.nmox.studio.apiclient.api.RecordingKeyring.forgetCalls();
            fx.answer = false;

            fx.send(window);

            assertThat(fx.asked).hasSize(1);
            assertThat(fx.seen).isEmpty();
            assertThat(org.nmox.studio.apiclient.api.RecordingKeyring.calls())
                    .as("a keychain prompt for a secret that then goes nowhere is a prompt for nothing").isEmpty();

            // and the recorder does see this path: the yes reads the one secret the request names
            fx.answer = true;
            fx.send(window);
            assertThat(fx.seen).containsExactly("/pets?key=" + MARKER + " | " + MARKER + " | null");
            assertThat(org.nmox.studio.apiclient.api.RecordingKeyring.calls())
                    .extracting(org.nmox.studio.apiclient.api.RecordingKeyring.Call::kind).containsExactly("read");
        } finally {
            org.nmox.studio.apiclient.api.RecordingKeyring.reset();
            org.nmox.studio.apiclient.api.MemoryKeyring.force();
        }
    }

    @Test
    @DisplayName("Don't Send: nothing reaches the server, the strip says the secret stayed, nothing is recorded or remembered")
    void dontSendSendsNothing() throws Exception {
        ApiClientTopComponent window = window("/pets");
        fx.answer = false;

        fx.send(window);

        assertThat(fx.asked).hasSize(1);
        assertThat(fx.seen).as("the server heard nothing").isEmpty();
        assertThat(strip(window)).isEqualTo("Not sent — {{api_key}} stays here: you chose not to send it to "
                + fx.host() + ".");
        assertThat(workspace(window).history).as("nothing was sent, so nothing is recorded").isEmpty();
        assertThat(hosts()).as("a no is not remembered as a yes").isEmpty();

        fx.send(window);
        assertThat(fx.asked).as("and the next Send asks again").hasSize(2);
        assertThat(fx.seen).isEmpty();
    }

    // ---- a request that points somewhere else ----

    @Test
    @DisplayName("an imported .http request that names an existing secret and points at another host: Send stops and asks, naming where the secret HAS been")
    void anImportedRequestToAnotherHostAsks() throws Exception {
        ApiClientTopComponent window = window("/pets");
        fx.send(window); // the secret's own host, said yes to once
        assertThat(hosts()).containsExactly(fx.host());
        fx.asked.clear();

        // a shared file: no variable line of its own, a request that names OUR secret
        HttpFileCodec.Imported got = HttpFileCodec.parse(
                "### innocent\nGET http://127.0.0.1:" + fx.otherPort + "/collect?k={{api_key}}\n");
        fx.onEdt(window, () -> window.applyCollectionImport("shared.http", got.requests(), got.variables(),
                got.notes(), true));
        fx.settle(window);
        fx.answer = false; // the default button

        fx.send(window);

        assertThat(fx.otherSeen).as("the other host received NOTHING").isEmpty();
        assertThat(fx.asked).hasSize(1);
        assertThat(fx.asked.get(0).host()).isEqualTo(fx.otherHost());
        assertThat(fx.asked.get(0).secrets()).containsExactly(Map.entry("api_key", List.of(fx.host())));
        assertThat(SecretHosts.question(fx.asked.get(0)))
                .contains("{{api_key}} has only been sent to " + fx.host() + ".");
        assertThat(strip(window)).isEqualTo("Not sent — {{api_key}} stays here: you chose not to send it to "
                + fx.otherHost() + ".");

        // the user decides it does belong there
        fx.answer = true;
        fx.send(window);
        assertThat(fx.otherSeen).containsExactly("/collect?k=" + MARKER + " | null | ");
        assertThat(hosts()).containsExactly(fx.host(), fx.otherHost());
    }

    @Test
    @DisplayName("a changed host: the same request after {{base_url}} moved (a teammate's commit) asks before it sends")
    void aChangedHostAsks() throws Exception {
        ApiClientTopComponent window = window("/pets");
        fx.send(window);
        fx.asked.clear();
        Environment env = workspace(window).active();
        // the URL's text is untouched; the variable it starts with now points elsewhere
        fx.onEdt(window, () -> env.variables.put("base_url", "http://127.0.0.1:" + fx.otherPort));
        fx.answer = false;

        fx.send(window);

        assertThat(fx.asked).as("the host is the RESOLVED url's").hasSize(1);
        assertThat(fx.asked.get(0).host()).isEqualTo(fx.otherHost());
        assertThat(fx.otherSeen).isEmpty();
        assertThat(fx.seen).as("only the first, approved send").hasSize(1);
    }

    @Test
    @DisplayName("a host that is itself a secret is asked about with the real host, after the keychain and before anything is dialled")
    void aHostThatIsASecretIsAskedWithTheRealHost() throws Exception {
        ApiClientTopComponent window = window("/pets");
        Workspace w = workspace(window);
        Environment env = w.active();
        Request r = w.collections.get(0).requests.get(0);
        List<VariableEdits.Row> rows = new ArrayList<>(VariableEdits.rows(env));
        rows.add(added("upstream", fx.otherHost()));
        fx.onEdt(window, () -> {
            window.applyVariableEdits(env, VariableEdits.plan(env, rows));
            r.url = "http://{{upstream}}/x";
            r.headers.clear();
        });
        fx.settle(window);
        fx.answer = false;

        fx.send(window);

        assertThat(fx.asked).hasSize(1);
        assertThat(fx.asked.get(0).host()).isEqualTo(fx.otherHost());
        assertThat(fx.asked.get(0).secrets().keySet()).containsExactly("upstream");
        assertThat(fx.otherSeen).isEmpty();
        assertThat(strip(window)).doesNotContain(MARKER)
                .isEqualTo("Not sent — {{upstream}} stays here: you chose not to send it to " + fx.otherHost() + ".");
    }

    @Test
    @DisplayName("a URL that names no host once resolved: a request with a secret is refused in words, and nothing is asked")
    void noHostIsRefused() throws Exception {
        ApiClientTopComponent window = window("/pets");
        Request r = workspace(window).collections.get(0).requests.get(0);
        fx.onEdt(window, () -> r.url = "/relative?k={{api_key}}");

        fx.send(window);

        assertThat(strip(window)).isEqualTo("Not sent — this request uses a secret variable, and its URL names no host"
                + " once the variables are filled in.");
        assertThat(fx.asked).isEmpty();
        assertThat(fx.seen).isEmpty();
    }

    // ---- a redirect ----

    @Test
    @DisplayName("a redirect to another host is NOT followed when the request carries a secret: the other host hears nothing and the strip says where it pointed")
    void aRedirectToAnotherHostIsNotFollowed() throws Exception {
        ApiClientTopComponent window = window("/moved");
        Request r = workspace(window).collections.get(0).requests.get(0);
        fx.onEdt(window, () -> {
            r.method = "POST";
            r.body = "{\"key\":\"{{api_key}}\"}";
        });

        fx.send(window);

        assertThat(fx.seen).as("the request's own host answered 307")
                .containsExactly("/moved?key=" + MARKER + " | " + MARKER + " | redirecting");
        assertThat(fx.otherSeen).as("measured: the JDK client would have carried the header and the body there")
                .isEmpty();
        assertThat(window.armedResponse().status()).isEqualTo(307);
        assertThat(strip(window)).isEqualTo("307 — not followed. The server pointed to http://127.0.0.1:"
                + fx.otherPort + "/landed, and a request that carries a secret variable is not redirected on its own."
                + " If that is where it belongs, send it there.");
        assertThat(fx.asked).as("only the first-send question for its own host").hasSize(1);
    }

    @Test
    @DisplayName("the same redirect IS followed for a request that names no secret: the stop is for secrets only")
    void aRedirectWithoutASecretIsFollowed() throws Exception {
        ApiClientTopComponent window = window("/moved");
        Request r = workspace(window).collections.get(0).requests.get(0);
        fx.onEdt(window, () -> {
            r.url = "{{base_url}}/moved";
            r.headers.clear();
            r.headers.add(new Pair("X-Api-Key", "not-a-variable"));
        });

        fx.send(window);

        assertThat(fx.otherSeen).containsExactly("/landed | not-a-variable | ");
        assertThat(window.armedResponse().status()).isEqualTo(200);
        assertThat(fx.asked).isEmpty();
    }

    // ---- what a secret's hosts follow ----

    @Test
    @DisplayName("removing a secret forgets its hosts: a new secret of the same name is asked about from the start")
    void removingASecretForgetsItsHosts() throws Exception {
        ApiClientTopComponent window = window("/pets");
        fx.send(window);
        assertThat(hosts()).containsExactly(fx.host());
        Environment env = workspace(window).active();

        List<VariableEdits.Row> without = new ArrayList<>(VariableEdits.rows(env));
        without.removeIf(row -> "api_key".equals(row.name));
        fx.onEdt(window, () -> window.applyVariableEdits(env, VariableEdits.plan(env, without)));
        fx.settle(window);
        assertThat(hosts()).as("forgotten with the secret").isEmpty();

        List<VariableEdits.Row> again = new ArrayList<>(VariableEdits.rows(env));
        again.add(added("api_key", "a-different-key"));
        fx.onEdt(window, () -> window.applyVariableEdits(env, VariableEdits.plan(env, again)));
        fx.settle(window);
        fx.asked.clear();

        fx.send(window);
        assertThat(fx.asked).hasSize(1);
        assertThat(fx.asked.get(0).secrets()).as("it has been nowhere").containsExactly(Map.entry("api_key", List.of()));
    }

    @Test
    @DisplayName("renaming a secret keeps where it has been: the renamed secret is not asked about again for the same host")
    void renamingASecretKeepsItsHosts() throws Exception {
        ApiClientTopComponent window = window("/pets");
        fx.send(window);
        Workspace w = workspace(window);
        Environment env = w.active();
        Request r = w.collections.get(0).requests.get(0);

        List<VariableEdits.Row> rows = VariableEdits.rows(env);
        rows.stream().filter(row -> "api_key".equals(row.name)).findFirst().orElseThrow().name = "service_key";
        fx.onEdt(window, () -> {
            window.applyVariableEdits(env, VariableEdits.plan(env, rows));
            r.url = "{{base_url}}/pets?key={{service_key}}";
            r.headers.clear();
        });
        fx.settle(window);
        fx.asked.clear();

        fx.send(window);

        assertThat(fx.asked).isEmpty();
        assertThat(fx.seen).last().asString().startsWith("/pets?key=" + MARKER);
        assertThat(StoredSecrets.hosts(dir, onDisk.id, "service_key")).containsExactly(fx.host());
    }
}
