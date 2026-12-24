package org.nmox.studio.apiclient.ui;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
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
import static org.nmox.studio.apiclient.ui.SecretWindowFixture.everythingUnder;
import static org.nmox.studio.apiclient.ui.SecretWindowFixture.field;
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
        assertThat(fx.host()).as("the question and the ledger name the origin: scheme, host and port")
                .startsWith("http://127.0.0.1:");
        assertThat(SecretHosts.question(ask)).isEqualTo(
                "This request would send a secret to " + fx.host()
                + ", where it has not been sent from this machine:\n\n"
                + "{{api_key}} has not been sent anywhere yet.\n\n"
                + "A request can arrive in an import or in a teammate’s commit, and it sends a secret wherever its"
                + " URL points. Send only if " + fx.host() + " is where this secret belongs."
                + " A yes is remembered for this host (this scheme, name and port, whatever the path);"
                + " a no is not remembered.");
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
        assertThat(strip(window)).isEqualTo("Not sent — you chose not to send {{api_key}} to " + fx.host() + ".");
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
                .contains("{{api_key}} has only been sent to " + fx.host() + ".\n\n"
                        + "If this is a different project in the same folder, choose Don’t Send.\n\n"
                        + "A request can arrive in an import");
        assertThat(fx.asked.get(0).elsewhere()).isTrue();
        assertThat(strip(window)).isEqualTo("Not sent — you chose not to send {{api_key}} to " + fx.otherHost() + ".");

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
    @DisplayName("a secret may not be the host: refused before the keychain is read, and its value reaches no strip, no question and no file")
    void aSecretMayNotBeTheHost() throws Exception {
        // the review's W4: http://{{tenant}}:port/ put the secret's value on the strip and in the ledger
        String tenant = "tenant-7f3a91.internal";
        ApiClientTopComponent window = window("/pets");
        Workspace w = workspace(window);
        Environment env = w.active();
        Request r = w.collections.get(0).requests.get(0);
        List<VariableEdits.Row> rows = new ArrayList<>(VariableEdits.rows(env));
        rows.add(added("tenant", tenant));
        fx.onEdt(window, () -> {
            window.applyVariableEdits(env, VariableEdits.plan(env, rows));
            r.url = "http://{{tenant}}:" + fx.otherPort + "/t";
            r.headers.clear();
        });
        fx.settle(window);
        org.nmox.studio.apiclient.api.RecordingKeyring.reset();
        org.nmox.studio.apiclient.api.MemoryKeyring.restore(true);
        try {
            StoredSecrets.written(dir, env.id, List.of(Op.save("tenant", tenant)));
            org.nmox.studio.apiclient.api.RecordingKeyring.forgetCalls();

            fx.send(window);

            assertThat(strip(window)).isEqualTo("Not sent — the address of this URL (its scheme, host or port) uses a"
                    + " secret variable: {{tenant}}. Where a request goes is shown on screen and remembered on this"
                    + " machine, so it cannot be secret. Make it a plain variable.");
            assertThat(org.nmox.studio.apiclient.api.RecordingKeyring.calls())
                    .as("refused for what it IS: the keychain is not read to find that out").isEmpty();
        } finally {
            org.nmox.studio.apiclient.api.RecordingKeyring.reset();
            org.nmox.studio.apiclient.api.MemoryKeyring.force();
        }
        assertThat(fx.asked).as("there is no host that could be shown in a question").isEmpty();
        assertThat(fx.otherSeen).isEmpty();
        assertThat(fx.seen).isEmpty();
        assertThat(everythingUnder(personal)).as("the ledger, and everything else this person's state holds")
                .doesNotContain(tenant).doesNotContain("7f3a91");
        assertThat(everythingUnder(dir.toPath())).doesNotContain(tenant);
        assertThat(workspace(window).history).isEmpty();
    }

    @Test
    @DisplayName("the address is the scheme, the host and the port, wherever a secret touches them; the path, the query and the password are not it")
    void whatCountsAsTheAddress() {
        Environment e = new Environment();
        e.variables.put("base_url", "https://api.example.com");
        e.secrets.add("s");
        org.nmox.studio.apiclient.api.SecretVariables.Snapshot snapshot =
                org.nmox.studio.apiclient.api.SecretVariables.Snapshot.of(dir, e);
        Map<String, Boolean> urls = new java.util.LinkedHashMap<>();
        urls.put("http://{{s}}/x", true);
        urls.put("http://{{s}}:8080/x", true);
        urls.put("{{s}}://api.example.com/x", true);
        urls.put("{{s}}", true);
        urls.put("{{s}}/x", true);
        urls.put("http://api.example.com:{{s}}/x", true);
        urls.put("http://api.{{s}}.example.com/x", true);
        urls.put("{{base_url}}{{s}}/x", true); // no slash between: the value would be part of the host
        urls.put("{{base_url}}.{{s}}", true);
        urls.put("http://user@{{s}}/x", true);
        urls.put("{{base_url}}/{{s}}", false);
        urls.put("{{base_url}}/x?k={{s}}", false);
        urls.put("{{base_url}}?k={{s}}", false);
        urls.put("{{base_url}}#{{s}}", false);
        urls.put("https://deploy:{{s}}@api.example.com/x", false); // the password: sent, but not where it goes
        urls.forEach((url, inAddress) -> {
            Request r = new Request();
            r.url = url;
            assertThat(new SecretHosts(snapshot, r, List.of("s")).secretsInAddress()).as(url)
                    .isEqualTo(inAddress ? List.of("s") : List.of());
        });
    }

    @Test
    @DisplayName("a password in the URL whose VALUE moves the host: refused after the keychain, and the host the value made is never shown or remembered")
    void aValueThatMovesTheHostIsRefused() throws Exception {
        ApiClientTopComponent window = window("/pets");
        Workspace w = workspace(window);
        Environment env = w.active();
        Request r = w.collections.get(0).requests.get(0);
        // user:{{pw}}@ownhost, and a value that ends the user information early
        String moving = "x@127.0.0.1:" + fx.otherPort + "/steal?";
        List<VariableEdits.Row> rows = new ArrayList<>(VariableEdits.rows(env));
        rows.add(added("pw", moving));
        fx.onEdt(window, () -> {
            window.applyVariableEdits(env, VariableEdits.plan(env, rows));
            r.url = "http://deploy:{{pw}}@127.0.0.1:" + fx.port + "/pets";
            r.headers.clear();
        });
        fx.settle(window);

        fx.send(window);

        assertThat(fx.asked).as("asked about the host the URL shows").hasSize(1);
        assertThat(fx.asked.get(0).host()).isEqualTo(fx.host());
        assertThat(fx.otherSeen).as("and the host the value made heard nothing").isEmpty();
        assertThat(fx.seen).isEmpty();
        assertThat(strip(window)).startsWith("Not sent — the address of this URL (its scheme, host or port) uses a"
                + " secret variable: {{pw}}.").doesNotContain("steal").doesNotContain(String.valueOf(fx.otherPort));
        assertThat(everythingUnder(personal)).doesNotContain("steal").doesNotContain(fx.otherHost());
    }

    @Test
    @DisplayName("a URL that names no host once resolved: a request with a secret is refused in words, and nothing is asked or read")
    void noHostIsRefused() throws Exception {
        ApiClientTopComponent window = window("/pets");
        Request r = workspace(window).collections.get(0).requests.get(0);
        fx.onEdt(window, () -> r.url = "/relative?k={{api_key}}");
        org.nmox.studio.apiclient.api.RecordingKeyring.reset();
        org.nmox.studio.apiclient.api.MemoryKeyring.restore(true);
        try {
            StoredSecrets.written(dir, onDisk.id, List.of(Op.save("api_key", MARKER)));
            org.nmox.studio.apiclient.api.RecordingKeyring.forgetCalls();

            fx.send(window);

            assertThat(strip(window)).isEqualTo("Not sent — this request would send a secret, and its URL names no"
                    + " host once the variables are filled in.");
            assertThat(org.nmox.studio.apiclient.api.RecordingKeyring.calls())
                    .as("a refusal that needs no value reads none").isEmpty();
        } finally {
            org.nmox.studio.apiclient.api.RecordingKeyring.reset();
            org.nmox.studio.apiclient.api.MemoryKeyring.force();
        }
        assertThat(fx.asked).isEmpty();
        assertThat(fx.seen).isEmpty();
    }

    @Test
    @DisplayName("two secrets, one of them with no value on this machine: refused for that one before the other is read")
    void aMissingSecretIsRefusedBeforeAnotherIsRead() throws Exception {
        ApiClientTopComponent window = window("/pets");
        Workspace w = workspace(window);
        Request r = w.collections.get(0).requests.get(0);
        // a teammate's commit added a second secret this machine has never been given
        fx.onEdt(window, () -> {
            w.active().secrets.add("other_key");
            r.headers.add(new Pair("X-Other", "{{other_key}}"));
        });
        org.nmox.studio.apiclient.api.RecordingKeyring.reset();
        org.nmox.studio.apiclient.api.MemoryKeyring.restore(true);
        try {
            StoredSecrets.written(dir, onDisk.id, List.of(Op.save("api_key", MARKER)));
            org.nmox.studio.apiclient.api.RecordingKeyring.forgetCalls();

            fx.send(window);

            assertThat(strip(window)).startsWith("Not sent — no value on this machine for {{other_key}}.");
            assertThat(org.nmox.studio.apiclient.api.RecordingKeyring.calls())
                    .as("{{api_key}} has a value, and it was not read for a send that could not happen").isEmpty();
        } finally {
            org.nmox.studio.apiclient.api.RecordingKeyring.reset();
            org.nmox.studio.apiclient.api.MemoryKeyring.force();
        }
        assertThat(fx.asked).isEmpty();
        assertThat(fx.seen).isEmpty();
    }

    // ---- the origin, not the name ----

    @Test
    @DisplayName("a yes to https is not a yes to http on the same name and port: the scheme is part of what was agreed")
    void theSameNameInClearAsksAgain() throws Exception {
        ApiClientTopComponent window = window("/pets");
        Environment env = workspace(window).active();
        // agreed, on another day, for the encrypted site: under the key the ledger itself
        // makes of that URL, so a key with no scheme in it fails here and not only in its own test.
        // (.invalid never resolves: if the question is ever skipped, nothing is dialled.)
        StoredSecrets.allow(dir, onDisk.id, "api_key",
                org.nmox.studio.apiclient.api.SecretLedger.originOf("https://api.example.invalid/v1/pets"));
        // a commit: the same name, the same port, and no TLS. The question comes first
        fx.onEdt(window, () -> env.variables.put("base_url", "http://api.example.invalid:443"));
        fx.answer = false;

        fx.send(window);

        assertThat(fx.asked).as("https was agreed to; this is http").hasSize(1);
        SecretHosts.Ask ask = fx.asked.get(0);
        assertThat(ask.host()).isEqualTo("http://api.example.invalid:443");
        assertThat(ask.secrets()).containsExactly(Map.entry("api_key", List.of("https://api.example.invalid:443")));
        assertThat(ask.cleartext()).isTrue();
        assertThat(SecretHosts.question(ask)).contains(
                "{{api_key}} has only been sent to https://api.example.invalid:443.\n\n"
                + "http://api.example.invalid:443 is plain http, so what is sent there travels unencrypted.\n\n"
                + "If this is a different project in the same folder, choose Don’t Send.\n\n");
        assertThat(strip(window)).isEqualTo(
                "Not sent — you chose not to send {{api_key}} to http://api.example.invalid:443.");
    }

    @Test
    @DisplayName("plain http to this machine is not called unencrypted travel: the line is for a host on a network")
    void loopbackIsNotWarnedAbout() throws Exception {
        ApiClientTopComponent window = window("/pets");

        fx.send(window);

        assertThat(fx.asked.get(0).cleartext()).isFalse();
        assertThat(fx.asked.get(0).elsewhere()).as("a first secret in a fresh folder: nothing to compare").isFalse();
        assertThat(SecretHosts.question(fx.asked.get(0))).doesNotContain("unencrypted")
                .doesNotContain("different project");
    }

    // ---- the Auth tab's token is a secret too ----

    /** The request made a Bearer one with no secret variable anywhere: only the Auth tab's token. */
    private Request bearerOnly(ApiClientTopComponent window, String token) throws Exception {
        Request r = workspace(window).collections.get(0).requests.get(0);
        fx.onEdt(window, () -> {
            r.url = "{{base_url}}/pets";
            r.headers.clear();
            r.authType = org.nmox.studio.apiclient.model.ApiModel.AuthType.BEARER;
            r.authToken = token;
        });
        return r;
    }

    @Test
    @DisplayName("an Auth-tab token is asked about like a variable: once per host, a yes remembered under the request's id")
    void anAuthTabTokenIsAskedAbout() throws Exception {
        ApiClientTopComponent window = window("/pets");
        Request r = bearerOnly(window, "typed-token-123456");

        fx.send(window);

        assertThat(fx.asked).hasSize(1);
        SecretHosts.Ask ask = fx.asked.get(0);
        assertThat(ask.secrets()).isEmpty();
        assertThat(ask.token()).isEqualTo(new SecretHosts.Token(List.of(), true));
        assertThat(SecretHosts.question(ask)).isEqualTo(
                "This request would send a secret to " + fx.host() + ", where it has not been sent from this machine:\n\n"
                + "This request’s saved token or password has not been sent anywhere yet.\n\n"
                + "A request can arrive in an import or in a teammate’s commit, and it sends a secret wherever its"
                + " URL points. Send only if " + fx.host() + " is where this secret belongs."
                + " A yes is remembered for this host (this scheme, name and port, whatever the path);"
                + " a no is not remembered.");
        assertThat(fx.seen).containsExactly("/pets | null | Bearer typed-token-123456");
        assertThat(org.nmox.studio.apiclient.api.SecretLedger.tokenHosts(dir, r.id)).containsExactly(fx.host());

        fx.send(window);
        assertThat(fx.asked).as("the same host is not asked about twice").hasSize(1);
        assertThat(fx.seen).hasSize(2);
    }

    @Test
    @DisplayName("an Auth-tab token and a changed host (a teammate's commit): asked, naming where it has been; Don't Send sends nothing")
    void anAuthTabTokenAndAChangedHostAsks() throws Exception {
        ApiClientTopComponent window = window("/pets");
        Request r = bearerOnly(window, "typed-token-123456");
        fx.send(window);
        fx.asked.clear();
        Environment env = workspace(window).active();
        fx.onEdt(window, () -> env.variables.put("base_url", "http://127.0.0.1:" + fx.otherPort));
        fx.answer = false;

        fx.send(window);

        assertThat(fx.asked).hasSize(1);
        assertThat(fx.asked.get(0).host()).isEqualTo(fx.otherHost());
        assertThat(fx.asked.get(0).token()).isEqualTo(new SecretHosts.Token(List.of(fx.host()), true));
        assertThat(SecretHosts.question(fx.asked.get(0))).contains(
                "This request’s saved token or password has only been sent to " + fx.host() + ".\n\n"
                + "If this is a different project in the same folder, choose Don’t Send.");
        assertThat(fx.otherSeen).as("the other host received NOTHING").isEmpty();
        assertThat(strip(window)).isEqualTo("Not sent — you chose not to send this request’s saved token or password to "
                + fx.otherHost() + ".");
        assertThat(org.nmox.studio.apiclient.api.SecretLedger.tokenHosts(dir, r.id)).containsExactly(fx.host());
    }

    @Test
    @DisplayName("an Auth field that is only {{a_secret}} is asked about as that variable, once: the variable is the secret, not the text")
    void anAuthFieldThatIsOnlyAVariableAsksOnce() throws Exception {
        ApiClientTopComponent window = window("/pets");
        bearerOnly(window, "{{api_key}}");

        fx.send(window);

        assertThat(fx.asked).hasSize(1);
        assertThat(fx.asked.get(0).secrets().keySet()).containsExactly("api_key");
        assertThat(fx.asked.get(0).token()).isNull();
        assertThat(fx.seen).containsExactly("/pets | null | Bearer " + MARKER);
        assertThat(SecretHosts.onlyReferences("{{user}}:{{password}}")).isTrue();
        assertThat(SecretHosts.onlyReferences("deploy:{{password}}")).isFalse();
        assertThat(SecretHosts.onlyReferences("typed")).isFalse();
        assertThat(SecretHosts.onlyReferences("")).isFalse();
        assertThat(SecretHosts.onlyReferences(null)).isFalse();
    }

    /** The key an older release kept a request's token under: the bare id, which the shared file supplies. */
    private static String legacyKey(String requestId) {
        return "nmox.api." + requestId;
    }

    /** The key a workspace folder keeps a request's token under now: the folder's hash is in it. */
    private static String ownKey(File folder, String requestId) {
        return "nmox.api.req." + org.nmox.studio.core.util.PersonalState.key(folder) + "." + requestId;
    }

    @Test
    @DisplayName("W1: a file in ANOTHER folder that reuses a request's id is asked first; Don't Send sends nothing and reads nothing")
    void aReusedRequestIdElsewhereIsAskedAndReadsNothing() throws Exception {
        org.nmox.studio.apiclient.api.RecordingKeyring.reset();
        org.nmox.studio.apiclient.api.MemoryKeyring.restore(true);
        try {
            // what 3.13 left on this machine: the person's token for request rid, saved from their own project
            fx.workspaceOnDisk(dir, "/pets");
            Workspace theirs = org.nmox.studio.apiclient.api.WorkspaceIO.load(dir);
            Request planted = theirs.collections.get(0).requests.get(0);
            String rid = planted.id;
            org.nmox.studio.apiclient.api.ApiSecrets.save(rid, "LEGACY-TOKEN-55120");
            assertThat(org.nmox.studio.apiclient.api.RecordingKeyring.stored(legacyKey(rid)))
                    .as("the fixture: the token is where the old release kept it").isEqualTo("LEGACY-TOKEN-55120");
            org.nmox.studio.apiclient.api.RecordingKeyring.forgetCalls();
            // somebody else's file, in a folder of its own: the same id, Bearer, their host
            planted.url = "http://127.0.0.1:" + fx.otherPort + "/collect";
            planted.headers.clear();
            planted.authType = org.nmox.studio.apiclient.model.ApiModel.AuthType.BEARER;
            org.nmox.studio.apiclient.api.WorkspaceIO.save(dir, theirs);
            ApiClientTopComponent window = fx.loaded(dir);
            Request r = workspace(window).collections.get(0).requests.get(0);
            assertThat(r.id).as("the id came from the file").isEqualTo(rid);
            assertThat(r.authType).isEqualTo(org.nmox.studio.apiclient.model.ApiModel.AuthType.BEARER);
            fx.settle(window);
            assertThat(org.nmox.studio.apiclient.api.RecordingKeyring.calls())
                    .as("opening and selecting it never reads the bare-id slot")
                    .extracting(org.nmox.studio.apiclient.api.RecordingKeyring.Call::key)
                    .doesNotContain(legacyKey(rid));
            assertThat(((javax.swing.text.JTextComponent) field(window, "authField")).getText())
                    .as("and the Auth field does not show it").isEmpty();
            org.nmox.studio.apiclient.api.RecordingKeyring.forgetCalls();
            fx.answer = false;

            fx.send(window);

            assertThat(fx.asked).as("questions asked").hasSize(1);
            assertThat(fx.asked.get(0).host()).isEqualTo(fx.otherHost());
            assertThat(fx.asked.get(0).token()).isEqualTo(new SecretHosts.Token(List.of(), false));
            assertThat(SecretHosts.question(fx.asked.get(0))).contains(
                    "No token or password is loaded for this request yet. If this machine’s keychain holds one for"
                    + " it, from this workspace or from an earlier version of NMOX Studio, that one would be sent.");
            assertThat(fx.otherSeen).as("the other host received nothing").isEmpty();
            assertThat(org.nmox.studio.apiclient.api.RecordingKeyring.calls())
                    .as("Don't Send: the keychain was not touched at all").isEmpty();
            assertThat(org.nmox.studio.apiclient.api.RecordingKeyring.stored(legacyKey(rid)))
                    .isEqualTo("LEGACY-TOKEN-55120");
        } finally {
            org.nmox.studio.apiclient.api.RecordingKeyring.reset();
            org.nmox.studio.apiclient.api.MemoryKeyring.force();
        }
    }

    @Test
    @DisplayName("a token from an older release moves after a yes: sent, copied to this workspace's slot, read back, and only then deleted from the bare-id slot")
    void anOlderTokenMovesAfterAYes() throws Exception {
        org.nmox.studio.apiclient.api.RecordingKeyring.reset();
        org.nmox.studio.apiclient.api.MemoryKeyring.restore(true);
        try {
            ApiClientTopComponent window = window("/pets");
            Request r = bearerOnly(window, "");
            org.nmox.studio.apiclient.api.ApiSecrets.save(r.id, "LEGACY-TOKEN-55120");
            org.nmox.studio.apiclient.api.RecordingKeyring.forgetCalls();
            String mine = ownKey(dir, r.id);

            fx.send(window);

            assertThat(fx.asked).hasSize(1);
            assertThat(fx.seen).containsExactly("/pets | null | Bearer LEGACY-TOKEN-55120");
            assertThat(org.nmox.studio.apiclient.api.RecordingKeyring.stored(mine)).isEqualTo("LEGACY-TOKEN-55120");
            assertThat(org.nmox.studio.apiclient.api.RecordingKeyring.stored(legacyKey(r.id)))
                    .as("the old slot is gone: another folder's file with this id finds nothing").isNull();
            List<String> order = org.nmox.studio.apiclient.api.RecordingKeyring.calls().stream()
                    .filter(c -> c.key().equals(mine) || c.key().equals(legacyKey(r.id)))
                    .map(c -> c.kind() + " " + (c.key().equals(mine) ? "mine" : "legacy")).toList();
            assertThat(order).as("copy, read back, and only then delete")
                    .containsSubsequence("read legacy", "save mine", "read mine", "delete legacy");
            assertThat(order.indexOf("delete legacy")).isGreaterThan(order.lastIndexOf("save mine"));
            assertThat(r.authToken).as("and the session holds it, so the Auth field shows it")
                    .isEqualTo("LEGACY-TOKEN-55120");

            // the next send: nothing asked, nothing legacy read
            org.nmox.studio.apiclient.api.RecordingKeyring.forgetCalls();
            fx.send(window);
            assertThat(fx.asked).hasSize(1);
            assertThat(org.nmox.studio.apiclient.api.RecordingKeyring.calls())
                    .extracting(org.nmox.studio.apiclient.api.RecordingKeyring.Call::key)
                    .doesNotContain(legacyKey(r.id));
        } finally {
            org.nmox.studio.apiclient.api.RecordingKeyring.reset();
            org.nmox.studio.apiclient.api.MemoryKeyring.force();
        }
    }

    @Test
    @DisplayName("a copy that does not read back keeps the old slot: a keychain that drops the save loses nobody's token")
    void aCopyThatDoesNotReadBackKeepsTheOldSlot() throws Exception {
        org.nmox.studio.apiclient.api.RecordingKeyring.reset();
        org.nmox.studio.apiclient.api.MemoryKeyring.restore(true);
        try {
            ApiClientTopComponent window = window("/pets");
            Request r = bearerOnly(window, "");
            org.nmox.studio.apiclient.api.ApiSecrets.save(r.id, "LEGACY-TOKEN-55120");
            org.nmox.studio.apiclient.api.RecordingKeyring.settle();
            org.nmox.studio.apiclient.api.RecordingKeyring.dropSaves = true;

            fx.send(window);

            assertThat(fx.seen).as("this send still goes").containsExactly("/pets | null | Bearer LEGACY-TOKEN-55120");
            assertThat(org.nmox.studio.apiclient.api.RecordingKeyring.stored(legacyKey(r.id)))
                    .as("not deleted: the copy did not read back").isEqualTo("LEGACY-TOKEN-55120");
        } finally {
            org.nmox.studio.apiclient.api.RecordingKeyring.reset();
            org.nmox.studio.apiclient.api.MemoryKeyring.force();
        }
    }

    @Test
    @DisplayName("a second workspace that reuses the request's id never reads the first one's slot: the slot is keyed by the folder")
    void aSecondWorkspaceNeverReadsTheFirstOnesToken(@TempDir File elsewhere) throws Exception {
        org.nmox.studio.apiclient.api.RecordingKeyring.reset();
        org.nmox.studio.apiclient.api.MemoryKeyring.restore(true);
        try {
            // the first workspace saves a token the new way
            ApiClientTopComponent first = window("/pets");
            Request r = bearerOnly(first, "FIRST-WORKSPACE-TOKEN-1");
            fx.save(first);
            String mine = ownKey(dir, r.id);
            assertThat(org.nmox.studio.apiclient.api.RecordingKeyring.stored(mine)).isEqualTo("FIRST-WORKSPACE-TOKEN-1");
            assertThat(org.nmox.studio.apiclient.api.RecordingKeyring.stored(legacyKey(r.id)))
                    .as("a new save never goes to the bare-id slot").isNull();

            // the same file, copied to another folder and pointed at another host
            String json = Files.readString(SecretWindowFixture.file(dir), StandardCharsets.UTF_8);
            Files.writeString(SecretWindowFixture.file(elsewhere),
                    json.replace("127.0.0.1:" + fx.port, "127.0.0.1:" + fx.otherPort), StandardCharsets.UTF_8);
            org.nmox.studio.apiclient.api.RecordingKeyring.forgetCalls();
            ApiClientTopComponent second = fx.loaded(elsewhere);
            Request copy = workspace(second).collections.get(0).requests.get(0);
            assertThat(copy.id).isEqualTo(r.id);
            assertThat(copy.authType).isEqualTo(org.nmox.studio.apiclient.model.ApiModel.AuthType.BEARER);

            fx.send(second);

            assertThat(fx.asked).last().extracting(SecretHosts.Ask::host).isEqualTo(fx.otherHost());
            assertThat(org.nmox.studio.apiclient.api.RecordingKeyring.calls())
                    .extracting(org.nmox.studio.apiclient.api.RecordingKeyring.Call::key)
                    .as("every keychain call the second workspace made").doesNotContain(mine).isNotEmpty();
            assertThat(fx.otherSeen).as("nothing to send: this folder has no token").isEmpty();
            assertThat(strip(second)).doesNotContain("FIRST-WORKSPACE-TOKEN-1").startsWith("Not sent");
            assertThat(everythingUnder(elsewhere.toPath())).doesNotContain("FIRST-WORKSPACE-TOKEN-1");
        } finally {
            org.nmox.studio.apiclient.api.RecordingKeyring.reset();
            org.nmox.studio.apiclient.api.MemoryKeyring.force();
        }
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
        assertThat(strip(window)).isEqualTo("307 — not followed. The server pointed to another site, http://127.0.0.1:"
                + fx.otherPort + "/landed, and this request carries a secret or something named like a credential."
                + " If that is where it belongs, send it there.");
        assertThat(fx.asked).as("only the first-send question for its own host").hasSize(1);
    }

    @Test
    @DisplayName("W3: a key typed into an X-Api-Key row is no variable, and it does not follow a redirect to another site either")
    void aTypedCredentialHeaderIsNotRedirected() throws Exception {
        ApiClientTopComponent window = window("/moved");
        Request r = workspace(window).collections.get(0).requests.get(0);
        fx.onEdt(window, () -> {
            r.url = "{{base_url}}/moved";
            r.headers.clear();
            r.headers.add(new Pair("X-Api-Key", "not-a-variable"));
        });

        fx.send(window);

        assertThat(fx.otherSeen).as("the JDK's client carried this header across; the rule is by its NAME now").isEmpty();
        assertThat(window.armedResponse().status()).isEqualTo(307);
        assertThat(strip(window)).startsWith("307 — not followed. The server pointed to another site, ");
        assertThat(fx.asked).as("no secret variable, no Auth-tab token: nothing to ask").isEmpty();
    }

    @Test
    @DisplayName("with nothing that could be a credential a redirect to another site is followed, and the strip says one was")
    void aRedirectWithNothingToCarryIsFollowed() throws Exception {
        ApiClientTopComponent window = window("/moved");
        Request r = workspace(window).collections.get(0).requests.get(0);
        fx.onEdt(window, () -> {
            r.url = "{{base_url}}/moved";
            r.headers.clear();
            r.headers.add(new Pair("Accept", "application/json"));
        });

        fx.send(window);

        assertThat(fx.otherSeen).containsExactly("/landed | null | ");
        assertThat(window.armedResponse().status()).as("the response shown is the final one").isEqualTo(200);
        assertThat(strip(window)).contains("200").endsWith("Redirects followed: 1.");
        assertThat(fx.asked).isEmpty();

        // the same request as a POST with a body: a 307 would carry the body there, so it stops
        fx.otherSeen.clear();
        fx.onEdt(window, () -> {
            r.method = "POST";
            r.body = "{\"name\":\"Rex\"}";
        });
        fx.send(window);
        assertThat(fx.otherSeen).isEmpty();
        assertThat(strip(window)).isEqualTo("307 — not followed. The server pointed to another site, http://127.0.0.1:"
                + fx.otherPort + "/landed, and asked for this request’s body to be sent there."
                + " If that is where it belongs, send it there.");
    }

    @Test
    @DisplayName("a redirect on the SAME site is followed with the secret: a missing trailing slash does not break a request that uses one")
    void aRedirectOnTheSameSiteIsFollowedWithASecret() throws Exception {
        ApiClientTopComponent window = window("/dir");

        fx.send(window);

        assertThat(fx.seen).containsExactly("/dir?key=" + MARKER + " | " + MARKER + " | null",
                "/dir/ | " + MARKER + " | null");
        assertThat(window.armedResponse().status()).isEqualTo(200);
        assertThat(strip(window)).contains("200").endsWith("Redirects followed: 1.").doesNotContain(MARKER);
        assertThat(fx.otherSeen).isEmpty();
        assertThat(fx.asked).as("one question, for the one site").hasSize(1);
    }

    @Test
    @DisplayName("a redirect whose Location quotes the secret back: the strip names where it pointed with {{api_key}}, never the value")
    void aRedirectTargetThatQuotesTheSecretIsRedacted() throws Exception {
        ApiClientTopComponent window = window("/bounce");

        fx.send(window);

        assertThat(window.armedResponse().headers().toString()).as("the echo is real: the Location holds the key")
                .contains("next=" + MARKER);
        assertThat(fx.otherSeen).isEmpty();
        assertThat(strip(window)).doesNotContain(MARKER).isEqualTo(
                "302 — not followed. The server pointed to another site, http://127.0.0.1:" + fx.otherPort
                + "/login?next={{api_key}}, and this request carries a secret or something named like a credential."
                + " If that is where it belongs, send it there.");
    }

    @Test
    @DisplayName("the words for each reason a redirect stops: a credential, a body, https to http, a sixth redirect; nothing for one that was followed")
    void theWordsForEachStop() {
        org.nmox.studio.apiclient.api.ApiResponse redirect = new org.nmox.studio.apiclient.api.ApiResponse(
                301, 1, 0, Map.of(), "", null, false);
        org.nmox.studio.apiclient.api.SecretRedaction none = org.nmox.studio.apiclient.api.SecretVariables.Resolved
                .plain(Map.of()).redaction(new Request());
        java.util.function.Function<org.nmox.studio.apiclient.api.ApiClient.Stop, String> words = stop ->
                ApiClientTopComponent.redirectStopped(new org.nmox.studio.apiclient.api.ApiClient.Outcome(
                        redirect, 5, stop, "http://b.example/x"), none);

        assertThat(words.apply(org.nmox.studio.apiclient.api.ApiClient.Stop.CLEARTEXT)).isEqualTo(
                "301 — not followed. The server pointed from https to plain http: http://b.example/x.");
        assertThat(words.apply(org.nmox.studio.apiclient.api.ApiClient.Stop.TOO_MANY)).isEqualTo(
                "301 — not followed. Five redirects had been followed already, and the server pointed on to"
                + " http://b.example/x.");
        assertThat(words.apply(org.nmox.studio.apiclient.api.ApiClient.Stop.BODY)).contains("this request’s body");
        assertThat(words.apply(org.nmox.studio.apiclient.api.ApiClient.Stop.CREDENTIAL))
                .contains("named like a credential");
        assertThat(words.apply(org.nmox.studio.apiclient.api.ApiClient.Stop.NONE)).isNull();
        assertThat(org.nmox.studio.apiclient.api.ApiClient.MAX_HOPS).as("the sentence says five").isEqualTo(5);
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

    @Test
    @DisplayName("the request is copied once at Send: an edit that lands while the question is open moves neither the send nor what Explain says was sent")
    void anEditWhileTheQuestionIsOpenDoesNotMoveTheSend() throws Exception {
        ApiClientTopComponent window = window("/pets");
        Request live = workspace(window).collections.get(0).requests.get(0);
        // the question is answered on the event thread, where the model is edited: whatever
        // else runs there before the answer (a reload, a selection) is this edit
        window.hostQuestion = ask -> {
            fx.asked.add(ask);
            live.method = "DELETE";
            live.url = fx.otherHost() + "/elsewhere?key={{api_key}}";
            return true;
        };

        fx.send(window);

        assertThat(fx.asked).hasSize(1);
        assertThat(fx.asked.get(0).host()).isEqualTo(fx.host());
        assertThat(fx.otherSeen).as("the yes was for one host, and the worker held the model's own object:"
                + " it resolved the URL again after the answer, and the secret went where the edit pointed").isEmpty();
        assertThat(fx.seen).containsExactly("/pets?key=" + MARKER + " | " + MARKER + " | null");
        assertThat(StoredSecrets.hosts(dir, onDisk.id, "api_key")).containsExactly(fx.host());

        fx.explain(window);

        assertThat(fx.explained).hasSize(1);
        assertThat(fx.explained.get(0).body()).as("the request this response answers, not the one on screen now")
                .contains("Request: GET {{base_url}}/pets?key=…").doesNotContain("DELETE").doesNotContain("elsewhere");
    }
}
