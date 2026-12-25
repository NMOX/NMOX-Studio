package org.nmox.studio.apiclient.ui;

import com.sun.net.httpserver.HttpServer;
import java.io.File;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.net.URI;
import java.net.URLDecoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import javax.swing.JButton;
import javax.swing.SwingUtilities;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.nmox.studio.apiclient.api.KeptValues;
import org.nmox.studio.apiclient.api.OAuth;
import org.nmox.studio.apiclient.api.SecretVariables.Op;
import org.nmox.studio.apiclient.api.StoredSecrets;
import org.nmox.studio.apiclient.api.WorkspaceIO;
import org.nmox.studio.apiclient.model.ApiModel.AuthType;
import org.nmox.studio.apiclient.model.ApiModel.Collection;
import org.nmox.studio.apiclient.model.ApiModel.Environment;
import org.nmox.studio.apiclient.model.ApiModel.Keep;
import org.nmox.studio.apiclient.model.ApiModel.Request;
import org.nmox.studio.apiclient.model.ApiModel.SignIn;
import org.nmox.studio.apiclient.model.ApiModel.Workspace;
import org.openide.util.RequestProcessor;

import static org.assertj.core.api.Assertions.assertThat;

/** The probes of the one independent review of the sign-in (3.22.0), through the window's own Send, kept. */
class SignInReviewTest {

    private static final String SECRET = "walk&secret=0123456789";
    @TempDir
    Path personal;
    @TempDir
    File project;
    @TempDir
    File elsewhere;

    private final List<OAuth.Ask> asked = Collections.synchronizedList(new ArrayList<>());
    private final List<Map<String, String>> opened = Collections.synchronizedList(new ArrayList<>());
    /** {@code uri | body} of what the token server got. */
    private final List<String> tokens = Collections.synchronizedList(new ArrayList<>());
    private volatile boolean answersItself = true;
    private volatile String reply = "{\"access_token\":\"TOKEN-51c7e0aa\",\"refresh_token\":\"REFRESH-51c7e0aa\",\"id_token\":\"IDTOK-51c7e0aa\"}";
    private volatile int status = 200;
    private volatile String tenant = "one";

    private static Map<String, String> form(String raw) {
        Map<String, String> out = new HashMap<>();
        for (String pair : raw.split("&")) {
            String[] nv = pair.split("=", 2);
            out.put(nv[0], nv.length < 2 ? "" : URLDecoder.decode(nv[1], StandardCharsets.UTF_8));
        }
        return out;
    }

    private static int visit(Map<String, String> q) {
        try {
            return HttpClient.newHttpClient().send(HttpRequest.newBuilder(URI.create(q.get("redirect_uri")
                    + "?code=4%2F0A-51c7e0aa%2Bcode&state=" + q.get("state"))).build(), HttpResponse.BodyHandlers.discarding()).statusCode();
        } catch (Exception gone) {
            return -1;
        }
    }

    private Request signIn(SecretWindowFixture f) {
        SignIn s = new SignIn();
        s.address = f.host() + "/authorize";
        s.clientId = "studio";
        s.secretVariable = "client_secret";
        s.scope = "read";
        return OAuth.request(f.host() + "/token", s, "access_token");
    }

    private ApiClientTopComponent open(SecretWindowFixture f, Request... rs) throws Exception {
        f.own.createContext("/token", ex -> {
            String body = new String(ex.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
            tokens.add(ex.getRequestURI() + " | " + body);
            byte[] b = reply.replace("$BODY", body).getBytes(StandardCharsets.UTF_8);
            ex.getResponseHeaders().set("Content-Type", "application/json");
            ex.sendResponseHeaders(status, b.length);
            ex.getResponseBody().write(b);
            ex.close();
        });
        f.own.createContext("/tenant", ex -> {
            byte[] b = ("{\"tenant\":\"" + tenant + "\"}").getBytes(StandardCharsets.UTF_8);
            ex.getResponseHeaders().set("Content-Type", "application/json");
            ex.sendResponseHeaders(200, b.length);
            ex.getResponseBody().write(b);
            ex.close();
        });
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
            return SecretHosts.Answer.SEND;
        };
        window.systemBrowser = url -> {
            Map<String, String> q = form(URI.create(url).getRawQuery());
            opened.add(q);
            if (answersItself) {
                Thread t = new Thread(() -> visit(q));
                t.setDaemon(true);
                t.start();
            }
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

    private static void show(SecretWindowFixture f, ApiClientTopComponent window, int n) throws Exception {
        Request r = SecretWindowFixture.workspace(window).collections.get(0).requests.get(n);
        SwingUtilities.invokeAndWait(() -> window.showInTree(r));
        f.settle(window);
    }

    private static String go(SecretWindowFixture f, ApiClientTopComponent window, int n) throws Exception {
        show(f, window, n);
        f.send(window);
        return SecretWindowFixture.strip(window);
    }

    private static void press(ApiClientTopComponent window, String what) throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            try {
                SecretWindowFixture.call(window, what);
            } catch (Exception e) {
                throw new IllegalStateException(e);
            }
        });
    }

    private RequestProcessor.Task waiting(SecretWindowFixture f, ApiClientTopComponent window) throws Exception {
        answersItself = false;
        show(f, window, 0);
        press(window, "send");
        RequestProcessor.Task task = (RequestProcessor.Task) SecretWindowFixture.field(window, "inFlight");
        f.await("the browser", () -> !opened.isEmpty());
        return task;
    }

    @Test
    void theTokenAddressAPersonSaidYesToIsWhereTheCodeGoes() throws Exception {
        try (SecretWindowFixture f = new SecretWindowFixture(personal)) {
            Request r = signIn(f);
            r.signIn.secretVariable = "";
            // reads as login.example.com; is dialled at the fixture's own host
            r.url = "http://login.example.com:" + "a".repeat(290) + "@127.0.0.1:" + f.port + "/token";
            ApiClientTopComponent window = open(f, r);
            String strip = go(f, window, 0);
            assertThat(strip).contains("user name");
            assertThat(tokens).isEmpty();
            assertThat(asked).isEmpty();
        }
    }

    @Test
    void aYesIsForTheTokenPathThatWasShown() throws Exception {
        try (SecretWindowFixture f = new SecretWindowFixture(personal)) {
            Request t = new Request();
            t.name = "Tenant";
            t.url = f.host() + "/tenant";
            t.keeps.add(new Keep("tenant", "tenant", false));
            Request r = signIn(f);
            r.signIn.secretVariable = "";
            r.url = f.host() + "/token/{{tenant}}/x";
            ApiClientTopComponent window = open(f, t, r);
            go(f, window, 0);
            go(f, window, 1);
            assertThat(SecretWindowFixture.strip(window)).contains("{{tenant}}");
            assertThat(asked).isEmpty();
            assertThat(opened).isEmpty();
            assertThat(tokens).isEmpty();
        }
    }

    @Test
    void cancelEndsTheWait() throws Exception {
        try (SecretWindowFixture f = new SecretWindowFixture(personal)) {
            ApiClientTopComponent window = open(f, signIn(f));
            RequestProcessor.Task task = waiting(f, window);
            press(window, "send");
            assertThat(task.waitFinished(5_000)).isTrue();
            SwingUtilities.invokeAndWait(() -> { });
            assertThat(visit(opened.get(0))).isEqualTo(-1);
            assertThat(tokens).isEmpty();
            assertThat(SecretWindowFixture.strip(window)).containsIgnoringCase("cancel");
        }
    }

    @Test
    void closingTheTabEndsTheWait() throws Exception {
        try (SecretWindowFixture f = new SecretWindowFixture(personal)) {
            ApiClientTopComponent window = open(f, signIn(f));
            RequestProcessor.Task task = waiting(f, window);
            SwingUtilities.invokeAndWait(window::componentClosed);
            boolean ended = task.waitFinished(3_000);
            int told = visit(opened.get(0));
            task.waitFinished(5_000);
            assertThat(tokens).isEmpty();
            assertThat(ended).isTrue();
        }
    }

    @Test
    void anotherProjectEndsTheWait() throws Exception {
        try (SecretWindowFixture f = new SecretWindowFixture(personal)) {
            ApiClientTopComponent window = open(f, signIn(f));
            RequestProcessor.Task task = waiting(f, window);
            var read = ApiClientTopComponent.class.getDeclaredMethod("readWorkspace", File.class);
            read.setAccessible(true);
            Object loaded = read.invoke(java.lang.reflect.Modifier.isStatic(read.getModifiers()) ? null : window, elsewhere);
            var apply = ApiClientTopComponent.class.getDeclaredMethod("applyWorkspace", loaded.getClass(), File.class);
            apply.setAccessible(true);
            SwingUtilities.invokeAndWait(() -> {
                try {
                    apply.invoke(window, loaded, elsewhere);
                } catch (Exception e) {
                    throw new IllegalStateException(e);
                }
            });
            boolean ended = task.waitFinished(3_000);
            visit(opened.get(0));
            task.waitFinished(5_000);
            assertThat(tokens).isEmpty();
            assertThat(ended).isTrue();
        }
    }

    @Test
    void anEditWhileTheBrowserIsOpenMovesNothing() throws Exception {
        try (SecretWindowFixture f = new SecretWindowFixture(personal)) {
            ApiClientTopComponent window = open(f, signIn(f));
            RequestProcessor.Task task = waiting(f, window);
            Request live = SecretWindowFixture.first(window);
            SwingUtilities.invokeAndWait(() -> {
                live.url = f.otherHost() + "/steal";
                live.signIn.clientId = "x";
            });
            assertThat(visit(opened.get(0))).isEqualTo(200);
            assertThat(task.waitFinished(10_000)).isTrue();
            assertThat(f.otherSeen).isEmpty();
            assertThat(tokens).hasSize(1);
            assertThat(tokens.get(0)).contains("client_id=studio");
        }
    }

    @Test
    void explainHoldsBackEveryToken() throws Exception {
        try (SecretWindowFixture f = new SecretWindowFixture(personal)) {
            ApiClientTopComponent window = open(f, signIn(f));
            f.explainAnswer = ApiClientTopComponent.ExplainChoice.INCLUDE;
            assertThat(go(f, window, 0)).startsWith("200");
            f.explain(window);
            status = 400;
            reply = "{\"error\":\"bad\",\"got\":\"$BODY\"}";
            assertThat(go(f, window, 0)).startsWith("400");
            f.explain(window);
            for (var d : f.explained) {
                assertThat(d.toString() + d.body()).doesNotContain("51c7e0aa").doesNotContain("0123456789");
            }
            assertThat(f.explained).hasSize(2);
        }
    }

    /** A failure that quotes what was sent goes into the strip and the log without it. */
    @Test
    void aFailureThatQuotesTheCodeIsShownWithoutIt() throws Exception {
        try (SecretWindowFixture f = new SecretWindowFixture(personal)) {
            ApiClientTopComponent window = open(f, signIn(f));
            window.sender = (request, resolved, jar) -> {
                throw new IllegalStateException("cannot send " + resolved.vars().get("oauth.code"));
            };
            assertThat(go(f, window, 0)).contains("cannot send").doesNotContain("51c7e0aa");
        }
    }

    @Test
    void theButtonDoesNotWriteOverATokenTypedUnderTypeNone() throws Exception {
        try (SecretWindowFixture f = new SecretWindowFixture(personal)) {
            Request me = new Request();
            me.name = "Me";
            me.url = f.host() + "/me";
            ApiClientTopComponent window = open(f, me);
            Request live = SecretWindowFixture.first(window);
            f.onEdt(window, () -> {
                window.showInTree(live);
                try {
                    ((javax.swing.JTextField) SecretWindowFixture.field(window, "authField")).setText("MY-ONLY-COPY-1234");
                } catch (Exception e) {
                    throw new IllegalStateException(e);
                }
            });
            assertThat(live.authType).isEqualTo(AuthType.NONE);
            f.onEdt(window, window::useSignIn);
            assertThat(live.authToken).isEqualTo("MY-ONLY-COPY-1234");
        }
    }

    @Test
    void lookingAtOAuthAndGoingBackChangesNothing() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            FormPanel p = new FormPanel(new javax.swing.JScrollPane(new javax.swing.JTextArea()), () -> project, List::of, () -> { }, r -> { });
            Request r = new Request();
            r.method = "PUT";
            r.body = "text";
            p.show(r);
            p.kind.setSelectedIndex(3);
            p.kind.setSelectedIndex(0);
            assertThat(r.body).isEqualTo("text");
            assertThat(r.method).isEqualTo("PUT");
            assertThat(r.keeps).isEmpty();
        });
    }

    @Test
    void aSecretCalledNoneCanBeChosen() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            SignInPanel p = new SignInPanel(() -> List.of("None"), () -> { });
            SignIn s = new SignIn();
            p.show(s);
            p.secret.setSelectedIndex(1);
            assertThat(s.secretVariable).isEqualTo("None");
        });
    }

    @Test
    void aSecretNamedLikeTheCodeIsNotSentInItsPlace() throws Exception {
        try (SecretWindowFixture f = new SecretWindowFixture(personal)) {
            Request k = new Request();
            k.name = "Keeps the code";
            k.url = f.host() + "/tenant";
            k.keeps.add(new Keep("oauth.code", "tenant", false));
            ApiClientTopComponent window = open(f, k, signIn(f));
            go(f, window, 0);
            assertThat(tokens).allMatch(t -> t.contains("code=4%2F0A"));
        }
    }

    @Test
    void aCopyHasNoSecretAndAHistoryNone() throws Exception {
        try (SecretWindowFixture f = new SecretWindowFixture(personal)) {
            ApiClientTopComponent window = open(f, signIn(f));
            List<String> copied = Collections.synchronizedList(new ArrayList<>());
            window.clipboard = copied::add;
            go(f, window, 0);
            press(window, "copyAsCurl");
            f.await("copy", () -> copied.size() == 1);
            press(window, "copyAsFetch");
            f.await("copy", () -> copied.size() == 2);
            f.save(window);
            assertThat(copied.toString()).doesNotContain("0123456789").doesNotContain("51c7e0aa");
            assertThat(Files.readString(project.toPath().resolve(WorkspaceIO.FILENAME))
                    + SecretWindowFixture.everythingUnder(personal)).doesNotContain("51c7e0aa").doesNotContain("0123456789");
        }
    }

    @Test
    void aRunSignsInFirstAndSendsTheToken() throws Exception {
        try (SecretWindowFixture f = new SecretWindowFixture(personal)) {
            Request me = new Request();
            me.name = "Me";
            me.url = f.host() + "/me?t={{access_token}}";
            ApiClientTopComponent window = open(f, signIn(f), me);
            Collection c = SecretWindowFixture.workspace(window).collections.get(0);
            SwingUtilities.invokeAndWait(() -> window.runCollection(c));
            f.await("the run", () -> SecretWindowFixture.field(window, "run") == null);
            assertThat(f.seen).anyMatch(s -> s.contains("TOKEN-51c7e0aa"));
        }
    }

    @Test
    void theButtonLeavesTheKeychainsTokenAlone() throws Exception {
        try (SecretWindowFixture f = new SecretWindowFixture(personal)) {
            Request me = new Request();
            me.name = "Me";
            me.url = f.host() + "/me";
            ApiClientTopComponent window = open(f, me);
            Request live = SecretWindowFixture.first(window);
            f.onEdt(window, () -> {
                window.showInTree(live);
                try {
                    ((javax.swing.JComboBox<?>) SecretWindowFixture.field(window, "authCombo")).setSelectedItem(AuthType.BEARER);
                    ((javax.swing.JTextField) SecretWindowFixture.field(window, "authField")).setText("MY-ONLY-COPY-1234");
                } catch (Exception e) {
                    throw new IllegalStateException(e);
                }
            });
            f.save(window);
            assertThat(keychain(f)).isEqualTo("MY-ONLY-COPY-1234");
            // what the button's own refusal says to do
            f.onEdt(window, window::useSignIn);
            f.onEdt(window, () -> {
                try {
                    ((javax.swing.JComboBox<?>) SecretWindowFixture.field(window, "authCombo")).setSelectedItem(AuthType.NONE);
                } catch (Exception e) {
                    throw new IllegalStateException(e);
                }
                window.useSignIn();
            });
            f.save(window);
            assertThat(keychain(f)).isEqualTo("MY-ONLY-COPY-1234");
        }
    }

    /** The first request with an address of /me, as a window opened afresh has it. */
    private String keychain(SecretWindowFixture f) throws Exception {
        ApiClientTopComponent again = f.loaded(project);
        List<Request> all = SecretWindowFixture.workspace(again).collections.get(0).requests;
        Request me = all.stream().filter(r -> r.name.equals("Me")).findFirst().orElseThrow();
        SwingUtilities.invokeAndWait(() -> again.showInTree(me));
        for (int i = 0; i < 200 && me.authToken.isEmpty(); i++) {
            Thread.sleep(10);
            SwingUtilities.invokeAndWait(() -> { });
        }
        return me.authToken;
    }
}
