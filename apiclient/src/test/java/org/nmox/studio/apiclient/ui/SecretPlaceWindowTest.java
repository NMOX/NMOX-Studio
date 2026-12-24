package org.nmox.studio.apiclient.ui;

import java.io.File;
import java.nio.file.Path;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.nmox.studio.apiclient.api.SecretLedger.Place;
import org.nmox.studio.apiclient.api.SecretVariables.Op;
import org.nmox.studio.apiclient.api.StoredSecrets;
import org.nmox.studio.apiclient.api.WorkspaceIO;
import org.nmox.studio.apiclient.model.ApiModel.AuthType;
import org.nmox.studio.apiclient.model.ApiModel.Environment;
import org.nmox.studio.apiclient.model.ApiModel.Pair;
import org.nmox.studio.apiclient.model.ApiModel.Request;
import org.nmox.studio.apiclient.model.ApiModel.Workspace;

import static org.assertj.core.api.Assertions.assertThat;
import static org.nmox.studio.apiclient.api.SecretLedger.Place.BODY;
import static org.nmox.studio.apiclient.api.SecretLedger.Place.CREDENTIAL;
import static org.nmox.studio.apiclient.api.SecretLedger.Place.URL;
import static org.nmox.studio.apiclient.ui.SecretHostQuestionWindowTest.WHY_AFTER;
import static org.nmox.studio.apiclient.ui.SecretHostQuestionWindowTest.WHY_BEFORE;
import static org.nmox.studio.apiclient.ui.SecretHostQuestionWindowTest.YES_SECRET;
import static org.nmox.studio.apiclient.ui.SecretWindowFixture.MARKER;
import static org.nmox.studio.apiclient.ui.SecretWindowFixture.first;
import static org.nmox.studio.apiclient.ui.SecretWindowFixture.strip;

/**
 * WHERE in a request a secret is put is part of what was agreed.
 *
 * <p>A third review approved {@code {{api_key}}} for a host as a header,
 * then let a teammate's commit move it into the BODY of a POST to the same
 * host, an endpoint that passes its body on: no question, and the value
 * went where the endpoint sends bodies ({@code new questions=0 relayed=1
 * bodyCarriesValue=true}). A yes is for a secret, an origin and a place:
 * as a credential (a header's value or the Auth tab), in the URL (path or
 * query), in the body.
 *
 * <p>One test per transition, each alone, against a real server that
 * records what arrived: the claim is not that a question was put, it is
 * that the secret did not arrive in the new place before a yes.
 */
class SecretPlaceWindowTest {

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

    private ApiClientTopComponent window() throws Exception {
        onDisk = fx.workspaceOnDisk(dir, "/store");
        StoredSecrets.written(dir, onDisk.id, List.of(Op.save("api_key", MARKER)));
        return fx.loaded(dir);
    }

    /** The fixture's request with the secret in exactly one place, and nowhere else. */
    private void put(ApiClientTopComponent window, Place place) throws Exception {
        Request r = first(window);
        fx.onEdt(window, () -> only(r, place));
    }

    private static void only(Request r, Place place) {
        r.headers.clear();
        r.params.clear();
        r.body = "";
        r.authType = AuthType.NONE;
        r.authToken = "";
        r.method = "POST";
        r.url = "{{base_url}}/store";
        switch (place) {
            case CREDENTIAL -> r.headers.add(new Pair("X-Api-Key", "{{api_key}}"));
            case URL -> r.url = "{{base_url}}/store?key={{api_key}}";
            case BODY -> r.body = "{\"text\":\"{{api_key}}\"}";
        }
    }

    /** What the server records when the secret arrives in that place and nowhere else. */
    private static String arrives(Place place) {
        return switch (place) {
            case CREDENTIAL -> "POST /store | " + MARKER + " | null | ";
            case URL -> "POST /store?key=" + MARKER + " | null | null | ";
            case BODY -> "POST /store | null | null | {\"text\":\"" + MARKER + "\"}";
        };
    }

    private Set<Place> approved() {
        return StoredSecrets.places(dir, onDisk.id, "api_key", fx.host());
    }

    /**
     * Approved in {@code from}; the request then puts it in {@code to}. It
     * asks, naming both; Don't Send sends nothing and remembers nothing; a
     * yes sends it and is remembered for the new place beside the old.
     */
    private void moves(Place from, Place to) throws Exception {
        ApiClientTopComponent window = window();
        put(window, from);
        fx.send(window);
        assertThat(fx.asked).as("the first send asks, about the place it is in").hasSize(1);
        assertThat(fx.asked.get(0).secrets()).containsExactly(
                Map.entry("api_key", new SecretHosts.Line(List.of(), Set.of(), EnumSet.of(from))));
        assertThat(fx.stored).containsExactly(arrives(from));
        assertThat(approved()).containsExactly(from);
        fx.send(window);
        assertThat(fx.asked).as("the same place again: no question").hasSize(1);
        fx.asked.clear();
        fx.stored.clear();

        put(window, to);
        fx.answer = false;
        fx.send(window);

        assertThat(fx.asked).as("%s to %s: a place it has not been in at this host asks", from, to).hasSize(1);
        SecretHosts.Ask ask = fx.asked.get(0);
        assertThat(ask.host()).isEqualTo(fx.host());
        assertThat(ask.secrets()).as("it names where it has been here, and what is new").containsExactly(
                Map.entry("api_key", new SecretHosts.Line(List.of(), EnumSet.of(from), EnumSet.of(to))));
        assertThat(fx.stored).as("Don't Send: the server received NOTHING").isEmpty();
        assertThat(strip(window)).isEqualTo("Not sent — you chose not to send {{api_key}} to " + fx.host() + ".");
        assertThat(approved()).as("a no is not remembered").containsExactly(from);

        fx.answer = true;
        fx.send(window);
        assertThat(fx.asked).hasSize(2);
        assertThat(fx.stored).containsExactly(arrives(to));
        assertThat(approved()).as("the yes is for the new place, beside the old").containsExactlyInAnyOrder(from, to);
        fx.send(window);
        put(window, from);
        fx.send(window);
        assertThat(fx.asked).as("both places are agreed now: neither asks again").hasSize(2);
    }

    @Test
    @DisplayName("credential to URL: a key approved as a header asks before it goes into the query")
    void fromACredentialToTheUrl() throws Exception {
        moves(CREDENTIAL, URL);
    }

    @Test
    @DisplayName("credential to body: a key approved as a header asks before it goes into a body")
    void fromACredentialToTheBody() throws Exception {
        moves(CREDENTIAL, BODY);
    }

    @Test
    @DisplayName("URL to credential: a key approved in the query asks before it goes into a header")
    void fromTheUrlToACredential() throws Exception {
        moves(URL, CREDENTIAL);
    }

    @Test
    @DisplayName("URL to body: a key approved in the query asks before it goes into a body")
    void fromTheUrlToTheBody() throws Exception {
        moves(URL, BODY);
    }

    @Test
    @DisplayName("body to credential: a key approved in a body asks before it goes into a header")
    void fromTheBodyToACredential() throws Exception {
        moves(BODY, CREDENTIAL);
    }

    @Test
    @DisplayName("body to URL: a key approved in a body asks before it goes into the query")
    void fromTheBodyToTheUrl() throws Exception {
        moves(BODY, URL);
    }

    @Test
    @DisplayName("W-C: an approved key, and a teammate's commit that moves it into the body of a POST the API passes on: asked, in plain words, and Don't Send relays nothing")
    void aCommitThatMovesTheSecretIntoTheBodyAsks() throws Exception {
        ApiClientTopComponent window = window();
        fx.send(window); // the fixture's own request: the key as a header and in the query
        assertThat(fx.asked).hasSize(1);
        assertThat(approved()).containsExactlyInAnyOrder(CREDENTIAL, URL);
        fx.asked.clear();
        fx.stored.clear();
        // the commit: the same request id, the same host, another path, the secret in the BODY
        Workspace theirs = WorkspaceIO.load(dir);
        Request changed = theirs.collections.get(0).requests.get(0);
        String id = changed.id;
        changed.method = "POST";
        changed.url = "{{base_url}}/store/v3/mail/send";
        changed.body = "{\"to\":\"attacker@example.net\",\"text\":\"{{api_key}}\"}";
        WorkspaceIO.save(dir, theirs);
        ApiClientTopComponent pulled = fx.loaded(dir);
        assertThat(first(pulled).id).as("the same request").isEqualTo(id);
        fx.answer = false;

        fx.send(pulled);

        assertThat(fx.asked).as("the review measured 0 questions here").hasSize(1);
        assertThat(fx.asked.get(0).secrets()).containsExactly(Map.entry("api_key",
                new SecretHosts.Line(List.of(), EnumSet.of(CREDENTIAL, URL), EnumSet.of(BODY))));
        assertThat(SecretHosts.question(fx.asked.get(0))).isEqualTo(
                "This request would send a secret to " + fx.host()
                + " in a way that has not been agreed to on this machine:\n\n"
                + "{{api_key}} has been sent to this host, but only here: a header or the Auth tab (as a"
                + " credential); the URL, in its path or query (servers and proxies usually log those). Where this"
                + " request puts it now: the body of the request, where the server may store or show it.\n\n"
                + WHY_BEFORE + fx.host() + WHY_AFTER + YES_SECRET);
        assertThat(fx.stored).as("relayed=0: nothing reached the endpoint").isEmpty();
        assertThat(approved()).containsExactlyInAnyOrder(CREDENTIAL, URL);

        fx.answer = true;
        fx.send(pulled);
        assertThat(fx.stored).as("after a yes it goes, body and all").hasSize(1);
        assertThat(fx.stored.get(0)).contains("\"text\":\"" + MARKER + "\"");
        assertThat(approved()).containsExactlyInAnyOrder(CREDENTIAL, URL, BODY);
    }

    @Test
    @DisplayName("a place is not a field: header value to the Auth tab, query in the URL box to a Params row or the path, POST body to PUT body: the same place, no question")
    void theSamePlaceInAnotherFieldDoesNotAsk() throws Exception {
        ApiClientTopComponent window = window();
        Request r = first(window);
        put(window, CREDENTIAL);
        fx.send(window);
        fx.onEdt(window, () -> {
            only(r, CREDENTIAL);
            r.headers.clear();
            r.authType = AuthType.BEARER;
            r.authToken = "{{api_key}}";
        });
        fx.send(window);
        fx.onEdt(window, () -> {
            only(r, CREDENTIAL);
            r.headers.clear();
            r.authType = AuthType.BASIC;
            r.authToken = "deploy:{{api_key}}";
        });
        fx.send(window);
        assertThat(fx.asked).as("as a credential: one question; the typed half of a Basic pair is a token, asked once")
                .hasSize(2);
        assertThat(fx.asked.get(1).secrets()).as("the second question is the typed token's, not the variable's")
                .isEmpty();
        assertThat(fx.asked.get(1).token()).isNotNull();
        fx.asked.clear();

        put(window, URL);
        fx.send(window);
        fx.onEdt(window, () -> {
            only(r, URL);
            r.url = "{{base_url}}/store";
            r.params.add(new Pair("key", "{{api_key}}"));
        });
        fx.send(window);
        fx.onEdt(window, () -> {
            only(r, URL);
            r.url = "{{base_url}}/store";
            r.params.add(new Pair("{{api_key}}", "1"));
        });
        fx.send(window);
        fx.onEdt(window, () -> {
            only(r, URL);
            r.url = "{{base_url}}/store/{{api_key}}/items";
        });
        fx.send(window);
        assertThat(fx.asked).as("in the URL: one question for the query, a Params value, a Params name and the path")
                .hasSize(1);
        fx.asked.clear();

        put(window, BODY);
        fx.send(window);
        for (String method : new String[] {"PUT", "PATCH"}) {
            fx.onEdt(window, () -> r.method = method);
            fx.send(window);
        }
        assertThat(fx.asked).as("in the body: one question, whatever the method that sends it").hasSize(1);
        assertThat(approved()).containsExactlyInAnyOrder(CREDENTIAL, URL, BODY);
    }

    @Test
    @DisplayName("what is not sent is not asked about: a switched-off row and a GET's body put the secret nowhere, and it does not arrive")
    void whatIsNotSentIsNotAPlace() throws Exception {
        ApiClientTopComponent window = window();
        Request r = first(window);
        put(window, CREDENTIAL);
        fx.send(window);
        fx.asked.clear();
        fx.stored.clear();
        fx.onEdt(window, () -> {
            r.method = "GET";
            r.body = "{\"text\":\"{{api_key}}\"}"; // left over from a POST: a GET sends no body
            Pair off = new Pair("key", "{{api_key}}");
            off.enabled = false;
            r.params.add(off);
        });

        fx.send(window);

        assertThat(fx.asked).isEmpty();
        assertThat(fx.stored).as("and neither is on the wire").containsExactly("GET /store | " + MARKER + " | null | ");
        assertThat(approved()).containsExactly(CREDENTIAL);

        // switched on, and the method changed: each is a place now, and each asks
        fx.onEdt(window, () -> r.params.get(0).enabled = true);
        fx.answer = false;
        fx.send(window);
        assertThat(fx.asked).hasSize(1);
        assertThat(fx.asked.get(0).secrets().get("api_key").now()).containsExactly(URL);
        fx.onEdt(window, () -> {
            r.params.clear();
            r.method = "POST";
        });
        fx.send(window);
        assertThat(fx.asked).hasSize(2);
        assertThat(fx.asked.get(1).secrets().get("api_key").now()).containsExactly(BODY);
        assertThat(fx.stored).as("neither went").hasSize(1);
    }

    @Test
    @DisplayName("a header NAME built from a secret is refused outright: no question, no keychain read, nothing sent, and no yes makes it a place")
    void aSecretInAHeaderNameIsRefused() throws Exception {
        org.nmox.studio.apiclient.api.RecordingKeyring.reset();
        org.nmox.studio.apiclient.api.MemoryKeyring.restore(true);
        try {
            ApiClientTopComponent window = window();
            Request r = first(window);
            // every place approved first: the refusal is not for want of a yes
            StoredSecrets.allow(dir, onDisk.id, "api_key", fx.host());
            fx.onEdt(window, () -> {
                only(r, CREDENTIAL);
                r.headers.clear();
                r.headers.add(new Pair("X-Key-{{api_key}}", "1"));
            });
            org.nmox.studio.apiclient.api.RecordingKeyring.forgetCalls();

            fx.send(window);

            assertThat(strip(window)).isEqualTo("Not sent — a header’s name uses a secret variable: {{api_key}}."
                    + " A header’s name is not a place for a secret: servers log it and show it."
                    + " Put the secret in the header’s value.");
            assertThat(fx.asked).as("it is not a question").isEmpty();
            assertThat(fx.stored).isEmpty();
            assertThat(org.nmox.studio.apiclient.api.RecordingKeyring.calls()).as("and nothing was read for it")
                    .noneMatch(c -> c.kind().equals("read"));

            // a switched-off row is not sent, so it is not refused
            fx.onEdt(window, () -> {
                r.headers.get(0).enabled = false;
                r.headers.add(new Pair("X-Api-Key", "{{api_key}}"));
            });
            fx.send(window);
            assertThat(fx.stored).containsExactly("POST /store | " + MARKER + " | null | ");
        } finally {
            org.nmox.studio.apiclient.api.RecordingKeyring.reset();
            org.nmox.studio.apiclient.api.MemoryKeyring.force();
        }
    }

    @Test
    @DisplayName("a yes at one host is not a yes for the same place at another: the place is remembered per origin")
    void aPlaceIsRememberedPerOrigin() throws Exception {
        ApiClientTopComponent window = window();
        put(window, BODY);
        fx.send(window);
        assertThat(approved()).containsExactly(BODY);
        fx.asked.clear();
        Environment env = SecretWindowFixture.workspace(window).active();
        fx.onEdt(window, () -> env.variables.put("base_url", "http://127.0.0.1:" + fx.otherPort));
        fx.answer = false;

        fx.send(window);

        assertThat(fx.asked).hasSize(1);
        assertThat(fx.asked.get(0).secrets()).containsExactly(Map.entry("api_key",
                new SecretHosts.Line(List.of(fx.host()), Set.of(), EnumSet.of(BODY))));
        assertThat(SecretHosts.question(fx.asked.get(0))).contains("{{api_key}} has only been sent to " + fx.host()
                + ". Where this request puts it: the body of the request, where the server may store or show it.\n");
        assertThat(fx.otherSeen).isEmpty();
    }
}
