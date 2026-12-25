package org.nmox.studio.apiclient.ui;

import com.sun.net.httpserver.HttpServer;
import java.io.File;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.URLDecoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import javax.swing.SwingUtilities;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.nmox.studio.apiclient.api.OAuth;
import org.nmox.studio.apiclient.api.SecretVariables.Op;
import org.nmox.studio.apiclient.api.StoredSecrets;
import org.nmox.studio.apiclient.api.WorkspaceIO;
import org.nmox.studio.apiclient.model.ApiModel.AuthType;
import org.nmox.studio.apiclient.model.ApiModel.Collection;
import org.nmox.studio.apiclient.model.ApiModel.Environment;
import org.nmox.studio.apiclient.model.ApiModel.Request;
import org.nmox.studio.apiclient.model.ApiModel.SignIn;
import org.nmox.studio.apiclient.model.ApiModel.Workspace;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * A sign-in through the window's own Send, against a server that does its
 * half: it gives a code for a challenge, and a token only to whoever has the
 * verifier.
 */
class SignInWindowTest {

    private static final String SECRET = "walk&secret=0123456789";
    private static final String TOKEN = "TOKEN-51c7e0aa-given";
    private static final String CODE = "CODE-51c7e0aa/+given";
    @TempDir
    Path personal;
    @TempDir
    File project;

    private final List<OAuth.Ask> asked = Collections.synchronizedList(new ArrayList<>());
    private final List<String> opened = Collections.synchronizedList(new ArrayList<>());
    private final List<Map<String, String>> tokenRequests = Collections.synchronizedList(new ArrayList<>());
    private final Map<String, String> challenges = Collections.synchronizedMap(new HashMap<>());
    private volatile SecretHosts.Answer answer = SecretHosts.Answer.SEND;
    /** What the person does in the browser with the address it is given. */
    private volatile Consumer<Map<String, String>> person;

    private static Map<String, String> form(String raw) {
        Map<String, String> out = new HashMap<>();
        for (String pair : raw.split("&")) {
            String[] nv = pair.split("=", 2);
            out.put(nv[0], nv.length < 2 ? "" : URLDecoder.decode(nv[1], StandardCharsets.UTF_8));
        }
        return out;
    }

    private static void visit(String url) {
        try {
            HttpClient.newHttpClient().send(HttpRequest.newBuilder(URI.create(url)).build(),
                    HttpResponse.BodyHandlers.discarding());
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    /** The authorization server, on the fixture's own host. */
    private void server(HttpServer own) {
        own.createContext("/token", ex -> {
            Map<String, String> f = form(new String(ex.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            tokenRequests.add(f);
            String verifier = f.getOrDefault("code_verifier", "");
            boolean ok;
            try {
                ok = SECRET.equals(f.get("client_secret")) && ("client_credentials".equals(f.get("grant_type"))
                        || CODE.equals(f.get("code")) && Base64.getUrlEncoder().withoutPadding().encodeToString(
                                java.security.MessageDigest.getInstance("SHA-256").digest(
                                        verifier.getBytes(StandardCharsets.US_ASCII))).equals(challenges.get(f.get("redirect_uri"))));
            } catch (java.security.NoSuchAlgorithmException e) {
                throw new IllegalStateException(e);
            }
            // a server that says back what it was sent, as many do when they refuse
            byte[] b = (ok ? "{\"access_token\":\"" + TOKEN + "\",\"token_type\":\"Bearer\"}"
                    : "{\"error\":\"invalid_grant\",\"code\":\"" + f.get("code") + "\",\"v\":\"" + verifier + "\"}")
                    .getBytes(StandardCharsets.UTF_8);
            ex.getResponseHeaders().set("Content-Type", "application/json");
            ex.sendResponseHeaders(ok ? 200 : 400, b.length);
            ex.getResponseBody().write(b);
            ex.close();
        });
        person = q -> {
            challenges.put(q.get("redirect_uri"), q.get("code_challenge"));
            visit(q.get("redirect_uri") + "?code=CODE-51c7e0aa%2F%2Bgiven&state=" + q.get("state"));
        };
    }

    private Request signIn(SecretWindowFixture f, boolean browser) {
        SignIn s = new SignIn();
        s.browser = browser;
        s.address = f.host() + "/authorize";
        s.clientId = "studio";
        s.secretVariable = "client_secret";
        s.scope = "read";
        return OAuth.request(f.host() + "/token", s, "access_token");
    }

    private ApiClientTopComponent open(SecretWindowFixture f, Request... rs) throws Exception {
        server(f.own);
        Workspace w = new Workspace();
        Collection c = new Collection();
        c.name = "Shop";
        c.requests.addAll(List.of(rs));
        w.collections.add(c);
        Environment e = new Environment();
        e.name = "Local";
        e.secrets.add("client_secret");
        w.environments.add(e);
        w.activeEnvironment = e.name;
        StoredSecrets.written(project, e.id, List.of(Op.save("client_secret", SECRET)));
        WorkspaceIO.save(project, w);
        ApiClientTopComponent window = f.loaded(project);
        window.signInQuestion = ask -> {
            asked.add(ask);
            return answer;
        };
        window.systemBrowser = url -> {
            opened.add(url);
            Thread t = new Thread(() -> person.accept(form(URI.create(url).getRawQuery())));
            t.setDaemon(true);
            t.start();
            return true;
        };
        SwingUtilities.invokeAndWait(() -> {
            try {
                ((javax.swing.JComboBox<?>) SecretWindowFixture.field(window, "envCombo")).setSelectedItem(e.name);
            } catch (Exception ex) {
                throw new IllegalStateException(ex);
            }
        });
        return window;
    }

    private static String go(SecretWindowFixture f, ApiClientTopComponent window, int n) throws Exception {
        Request r = SecretWindowFixture.workspace(window).collections.get(0).requests.get(n);
        SwingUtilities.invokeAndWait(() -> window.showInTree(r));
        f.settle(window);
        f.send(window);
        return SecretWindowFixture.strip(window);
    }

    private static Request me(SecretWindowFixture f) {
        Request r = new Request();
        r.name = "Me";
        r.url = f.host() + "/me";
        r.authType = AuthType.BEARER;
        r.authToken = "{{access_token}}";
        return r;
    }

    @Test
    @DisplayName("a person signs in, and the next request sends the token; the second time nobody is asked")
    void signsIn() throws Exception {
        try (SecretWindowFixture f = new SecretWindowFixture(personal)) {
            ApiClientTopComponent window = open(f, signIn(f, true), me(f));
            assertThat(go(f, window, 0)).startsWith("200");
            assertThat(asked).hasSize(1);
            assertThat(asked.get(0).tokens()).isEqualTo(f.host() + "/token");
            assertThat(tokenRequests.get(0)).containsEntry("client_secret", SECRET).containsEntry("code", CODE)
                    .containsEntry("grant_type", "authorization_code");
            assertThat(opened.get(0)).doesNotContain("client_secret").doesNotContain("0123456789");
            // a file never brings an Auth value, so it is typed here as a person would
            Request me = SecretWindowFixture.workspace(window).collections.get(0).requests.get(1);
            SwingUtilities.invokeAndWait(() -> {
                window.showInTree(me);
                try {
                    ((javax.swing.JTextField) SecretWindowFixture.field(window, "authField")).setText("{{access_token}}");
                } catch (Exception ex) {
                    throw new IllegalStateException(ex);
                }
            });
            assertThat(go(f, window, 1)).startsWith("200");
            assertThat(f.seen).anyMatch(s -> s.startsWith("/me") && s.endsWith("Bearer " + TOKEN));
            assertThat(go(f, window, 0)).startsWith("200");
            assertThat(asked).hasSize(1);
            assertThat(opened).hasSize(2);
            f.save(window);
            assertThat(Files.readString(project.toPath().resolve(WorkspaceIO.FILENAME)))
                    .contains("\"signsIn\"").doesNotContain(TOKEN).doesNotContain("CODE-51c7").doesNotContain("0123456789");
            assertThat(SecretWindowFixture.everythingUnder(personal)).doesNotContain(TOKEN).doesNotContain("CODE-51c7");
        }
    }

    @Test
    @DisplayName("an app's own sign-in opens no browser and asks nobody about one")
    void clientCredentials() throws Exception {
        try (SecretWindowFixture f = new SecretWindowFixture(personal)) {
            ApiClientTopComponent window = open(f, signIn(f, false));
            assertThat(go(f, window, 0)).startsWith("200");
            assertThat(tokenRequests.get(0)).containsEntry("grant_type", "client_credentials")
                    .containsEntry("client_secret", SECRET);
            assertThat(asked).isEmpty();
            assertThat(opened).isEmpty();
        }
    }

    @Test
    @DisplayName("a no opens nothing and sends nothing, and is asked again")
    void no() throws Exception {
        try (SecretWindowFixture f = new SecretWindowFixture(personal)) {
            ApiClientTopComponent window = open(f, signIn(f, true));
            answer = SecretHosts.Answer.DONT;
            assertThat(go(f, window, 0)).contains("you chose not to sign in");
            answer = SecretHosts.Answer.NOBODY;
            assertThat(go(f, window, 0)).contains("nobody to ask");
            assertThat(asked).hasSize(2);
            assertThat(opened).isEmpty();
            assertThat(tokenRequests).isEmpty();
        }
    }

    @Test
    @DisplayName("another token address, page, client or scope is another question")
    void anotherQuestion() throws Exception {
        try (SecretWindowFixture f = new SecretWindowFixture(personal)) {
            ApiClientTopComponent window = open(f, signIn(f, true));
            go(f, window, 0);
            Request r = SecretWindowFixture.first(window);
            List<Runnable> changes = List.of(() -> r.url += "?x=1", () -> r.signIn.address += "/2",
                    () -> r.signIn.clientId = "other", () -> r.signIn.scope = "read write");
            for (Runnable change : changes) {
                SwingUtilities.invokeAndWait(change);
                go(f, window, 0);
            }
            assertThat(asked).hasSize(1 + changes.size());
        }
    }

    @Test
    @DisplayName("a code and a verifier the server says back are not shown")
    void redacted() throws Exception {
        try (SecretWindowFixture f = new SecretWindowFixture(personal)) {
            Request noSecret = signIn(f, true);
            noSecret.signIn.secretVariable = "";
            ApiClientTopComponent window = open(f, noSecret);
            person = q -> visit(q.get("redirect_uri") + "?code=CODE-51c7e0aa%2F%2Bgiven&state=" + q.get("state"));
            assertThat(go(f, window, 0)).startsWith("400"); // the challenge was never given
            String verifier = tokenRequests.get(0).get("code_verifier");
            f.explainAnswer = ApiClientTopComponent.ExplainChoice.INCLUDE;
            f.explain(window);
            assertThat(f.explainAsked).as("a secret went out, so the response is not sent on unasked").hasSize(1);
            assertThat(f.explained).hasSize(1);
            assertThat(f.explained.get(0).body()).contains("invalid_grant").contains("{{oauth.code_verifier}}")
                    .doesNotContain(verifier).doesNotContain("CODE-51c7");
        }
    }

    @Test
    @DisplayName("a page that says no, and a token address that redirects elsewhere, give nobody the code")
    void deniedAndMoved() throws Exception {
        try (SecretWindowFixture f = new SecretWindowFixture(personal)) {
            Request moved = signIn(f, true);
            moved.url = f.host() + "/moved";
            ApiClientTopComponent window = open(f, signIn(f, true), moved);
            Consumer<Map<String, String>> yes = person;
            person = q -> visit(q.get("redirect_uri") + "?error=access_denied&state=" + q.get("state"));
            assertThat(go(f, window, 0)).contains("access_denied");
            assertThat(tokenRequests).isEmpty();
            person = yes;
            go(f, window, 1);
            assertThat(f.otherSeen).isEmpty();
        }
    }

    @Test
    @DisplayName("Use an OAuth 2 Sign-In adds the request that signs in once, and never writes over a credential")
    void theButton() throws Exception {
        try (SecretWindowFixture f = new SecretWindowFixture(personal)) {
            Request one = me(f);
            one.authType = AuthType.NONE;
            one.authToken = "";
            Request two = new Request();
            two.name = "Two";
            Request three = new Request();
            three.name = "Three";
            three.authType = AuthType.BASIC;
            ApiClientTopComponent window = open(f, one, two, three);
            List<Request> all = SecretWindowFixture.workspace(window).collections.get(0).requests;
            Request first = all.get(0);
            Request second = all.get(1);
            Request third = all.get(2);
            for (Request r : List.of(first, second, third)) {
                f.onEdt(window, () -> {
                    window.showInTree(r);
                    window.useSignIn();
                });
            }
            assertThat(all).hasSize(4);
            Request added = all.get(0);
            assertThat(added.sendsSignIn()).isTrue();
            assertThat(OAuth.keeps(added)).isEqualTo("access_token");
            for (Request r : List.of(first, second)) {
                assertThat(r.authType).isEqualTo(AuthType.BEARER);
                assertThat(r.authToken).isEqualTo("{{access_token}}");
            }
            assertThat(third.authType).isEqualTo(AuthType.BASIC);
            f.onEdt(window, () -> {
                window.showInTree(added);
                window.useSignIn();
            });
            assertThat(added.authType).isEqualTo(AuthType.NONE);
        }
    }

    @Test
    @DisplayName("the Body tab's fields write the sign-in, offer the environment's secrets, and showing one is no edit")
    void thePanel() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            int[] changes = {0};
            SignInPanel p = new SignInPanel(() -> List.of("a", "client_secret"), () -> changes[0]++);
            SignIn s = new SignIn();
            s.secretVariable = "elsewhere";
            s.address = "https://a.example/";
            p.show(s);
            assertThat(changes[0]).isZero();
            assertThat(p.secret.getSelectedItem()).isEqualTo("elsewhere");
            assertThat(p.address.isVisible()).isTrue();
            p.secret.setSelectedItem("client_secret");
            p.clientId.setText("me");
            p.scope.setText("read");
            p.redirect.setText("http://localhost:1/");
            p.address.setText("https://b.example/");
            p.who.setSelectedIndex(1);
            assertThat(s.browser).isFalse();
            assertThat(List.of(s.secretVariable, s.clientId, s.scope, s.redirect, s.address))
                    .containsExactly("client_secret", "me", "read", "http://localhost:1/", "https://b.example/");
            assertThat(p.address.isVisible()).isFalse();
            assertThat(p.redirect.isVisible()).isFalse();
            p.secret.setSelectedIndex(0);
            assertThat(s.secretVariable).isEmpty();
        });
    }
}
