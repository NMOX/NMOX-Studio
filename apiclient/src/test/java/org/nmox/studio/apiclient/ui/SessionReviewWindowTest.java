package org.nmox.studio.apiclient.ui;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import javax.swing.SwingUtilities;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.nmox.studio.apiclient.api.KeptValues;
import org.nmox.studio.apiclient.api.SecretVariables.Op;
import org.nmox.studio.apiclient.api.StoredSecrets;
import org.nmox.studio.apiclient.api.WorkspaceIO;
import org.nmox.studio.apiclient.model.ApiModel.Collection;
import org.nmox.studio.apiclient.model.ApiModel.Environment;
import org.nmox.studio.apiclient.model.ApiModel.Keep;
import org.nmox.studio.apiclient.model.ApiModel.Pair;
import org.nmox.studio.apiclient.model.ApiModel.Request;
import org.nmox.studio.apiclient.model.ApiModel.Workspace;

import static org.assertj.core.api.Assertions.assertThat;

/** What the one review of the session probed, through the window's own send. */
class SessionReviewWindowTest {

    private static final String TOKEN = "walk-token-0123456789";
    @TempDir
    Path personal;
    @TempDir
    File project;
    @TempDir
    File another;

    private final List<KeptValues.Ask> asked = Collections.synchronizedList(new ArrayList<>());

    private static Request request(String name, String url) {
        Request r = new Request();
        r.name = name;
        r.url = url;
        return r;
    }

    private static void json(SecretWindowFixture f, String path, String body) {
        f.own.createContext(path, ex -> {
            byte[] b = body.getBytes(StandardCharsets.UTF_8);
            ex.getResponseHeaders().set("Content-Type", "application/json");
            ex.sendResponseHeaders(200, b.length);
            ex.getResponseBody().write(b);
            ex.close();
        });
    }

    private ApiClientTopComponent open(SecretWindowFixture f, Environment e, Request... rs) throws Exception {
        Workspace w = new Workspace();
        Collection c = new Collection();
        c.name = "Shop";
        c.requests.addAll(List.of(rs));
        w.collections.add(c);
        w.environments.add(e);
        w.activeEnvironment = e.name;
        WorkspaceIO.save(project, w);
        ApiClientTopComponent window = f.loaded(project);
        window.keptQuestion = ask -> {
            asked.add(ask);
            return SecretHosts.Answer.SEND;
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
        String strip = SecretWindowFixture.strip(window);
        return strip;
    }

    private static Environment env() {
        Environment e = new Environment();
        e.name = "Local";
        return e;
    }

    @Test
    @DisplayName("a request with a secret variable in a header and a kept id in its path is sent")
    void secretAndKeptInPath() throws Exception {
        try (SecretWindowFixture f = new SecretWindowFixture(personal)) {
            json(f, "/create", "{\"id\":42}");
            Request create = request("Create", f.host() + "/create");
            create.keeps.add(new Keep("item", "id", false));
            Request get = request("Get", f.host() + "/items/{{item}}");
            get.headers.add(new Pair("X-Api-Key", "{{api_key}}"));
            Environment e = env();
            e.secrets.add("api_key");
            StoredSecrets.written(project, e.id, List.of(Op.save("api_key", TOKEN)));
            ApiClientTopComponent window = open(f, e, create, get);
            go(f, window, 0);
            String strip = go(f, window, 1);
            assertThat(strip).startsWith("200");
        }
    }

    @Test
    @DisplayName("a kept value with a space in the path is not said to move the host")
    void spaceIsNotAnotherHost() throws Exception {
        try (SecretWindowFixture f = new SecretWindowFixture(personal)) {
            json(f, "/create", "{\"name\":\"John Smith\"}");
            Request create = request("Create", f.host() + "/create");
            create.keeps.add(new Keep("who", "name", false));
            ApiClientTopComponent window = open(f, env(), create, request("Get", f.host() + "/items/{{who}}"));
            go(f, window, 0);
            assertThat(go(f, window, 1)).doesNotContain("goes to another host");
        }
    }

    @Test
    @DisplayName("a request that keeps what it also uses can be sent, or is not told to send itself first")
    void keepsItsOwn() throws Exception {
        try (SecretWindowFixture f = new SecretWindowFixture(personal)) {
            json(f, "/list", "{\"next\":\"abc\"}");
            Request list = request("List", f.host() + "/list");
            list.params.add(new Pair("cursor", "{{next}}"));
            list.keeps.add(new Keep("next", "next", false));
            ApiClientTopComponent window = open(f, env(), list);
            assertThat(go(f, window, 0)).doesNotContain("comes from the answer to \"List\"");
        }
    }

    @Test
    @DisplayName("a name both the environment and an answer give: the words for a host variable do not say to use the variable that is there")
    void shadowedBase() throws Exception {
        try (SecretWindowFixture f = new SecretWindowFixture(personal)) {
            json(f, "/config", "{\"base\":\"" + f.otherHost() + "\"}");
            Environment e = env();
            e.variables.put("base_url", f.host());
            Request cfg = request("Config", f.host() + "/config");
            cfg.keeps.add(new Keep("base_url", "base", false));
            ApiClientTopComponent window = open(f, e, cfg, request("Get", "{{base_url}}/x"));
            assertThat(go(f, window, 1)).startsWith("200");
            go(f, window, 0);
            String strip = go(f, window, 1);
            assertThat(f.otherSeen).isEmpty();
            assertThat(strip).contains("delete the kept value on the Session tab");
        }
    }

    @Test
    @DisplayName("Explain on the login's own answer does not hand over the token the request just kept")
    void explainLogin() throws Exception {
        try (SecretWindowFixture f = new SecretWindowFixture(personal)) {
            json(f, "/login", "{\"data\":{\"token\":\"" + TOKEN + "\"}}");
            Request login = request("Login", f.host() + "/login");
            login.keeps.add(new Keep("token", "data.token", false));
            ApiClientTopComponent window = open(f, env(), login);
            go(f, window, 0);
            f.explain(window);
            assertThat(String.valueOf(f.explained)).doesNotContain(TOKEN);
        }
    }

    @Test
    @DisplayName("an answer that comes after the window went to another project, and after another environment was chosen")
    void lateAnswer() throws Exception {
        try (SecretWindowFixture f = new SecretWindowFixture(personal)) {
            java.util.concurrent.CountDownLatch hold = new java.util.concurrent.CountDownLatch(1);
            java.util.concurrent.CountDownLatch there = new java.util.concurrent.CountDownLatch(1);
            com.sun.net.httpserver.HttpServer slow = com.sun.net.httpserver.HttpServer.create(
                    new java.net.InetSocketAddress("127.0.0.1", 0), 0);
            slow.createContext("/slow", ex -> {
                there.countDown();
                try {
                    hold.await();
                } catch (InterruptedException stop) {
                    return;
                }
                byte[] b = ("{\"token\":\"" + TOKEN + "\"}").getBytes(StandardCharsets.UTF_8);
                ex.getResponseHeaders().add("Set-Cookie", "sid=" + TOKEN);
                ex.sendResponseHeaders(200, b.length);
                ex.getResponseBody().write(b);
                ex.close();
            });
            slow.start();
            Request login = request("Login", "http://127.0.0.1:" + slow.getAddress().getPort() + "/slow");
            login.keeps.add(new Keep("token", "token", false));
            ApiClientTopComponent window = open(f, env(), login);
            Request r = SecretWindowFixture.workspace(window).collections.get(0).requests.get(0);
            SwingUtilities.invokeAndWait(() -> {
                window.showInTree(r);
                try {
                    SecretWindowFixture.call(window, "send");
                } catch (Exception e) {
                    throw new IllegalStateException(e);
                }
            });
            there.await();
            SwingUtilities.invokeAndWait(() -> window.session.aim(another));
            hold.countDown();
            ((org.openide.util.RequestProcessor.Task) SecretWindowFixture.field(window, "inFlight")).waitFinished(20_000);
            f.settle(window);
            slow.stop(0);
            assertThat(window.session.kept().shown()).isEmpty();
            assertThat(window.session.jar().shown()).isEmpty();
            assertThat(window.session.list.getModel().getSize()).isZero();
        }
    }

    @Test
    @DisplayName("a kept value and redirects: 302 and 307 to another host carry nothing on")
    void redirects() throws Exception {
        try (SecretWindowFixture f = new SecretWindowFixture(personal)) {
            json(f, "/login", "{\"v\":\"" + TOKEN + "\"}");
            Request login = request("Login", f.host() + "/login");
            login.keeps.add(new Keep("v", "v", false));
            Request in = request("InPath", f.host() + "/moved/{{v}}");
            Request body = request("InBody", f.host() + "/moved");
            body.method = "POST";
            body.body = "{\"a\":\"{{v}}\"}";
            Request param = request("InParam", f.host() + "/bounce");
            param.params.add(new Pair("{{v}}", "1"));
            ApiClientTopComponent window = open(f, env(), login, in, body, param);
            for (int i = 0; i < 4; i++) {
                go(f, window, i);
            }
            assertThat(f.otherSeen).isEmpty();
            assertThat(asked).isEmpty();
        }
    }

    @Test
    @DisplayName("Copy curl says what Send would send of a name an answer gave")
    void copyCurl() throws Exception {
        try (SecretWindowFixture f = new SecretWindowFixture(personal)) {
            json(f, "/create", "{\"id\":42}");
            Environment e = env();
            e.variables.put("item", "7");
            Request create = request("Create", f.host() + "/create");
            create.keeps.add(new Keep("item", "id", false));
            ApiClientTopComponent window = open(f, e, create, request("Get", f.host() + "/items/{{item}}"));
            List<String> copied = new ArrayList<>();
            window.clipboard = copied::add;
            go(f, window, 0);
            go(f, window, 1);
            SwingUtilities.invokeAndWait(() -> {
                try {
                    SecretWindowFixture.call(window, "copyAsCurl");
                } catch (Exception ex) {
                    throw new IllegalStateException(ex);
                }
            });
            f.await("copied", () -> !copied.isEmpty());
            assertThat(copied.get(0)).doesNotContain("/items/7");
        }
    }

    @Test
    @DisplayName("the question about a session cookie kept under a harmless name says that is what it is")
    void questionSaysWhat() throws Exception {
        try (SecretWindowFixture f = new SecretWindowFixture(personal)) {
            f.own.createContext("/login", ex -> {
                ex.getResponseHeaders().add("Set-Cookie", "sid=" + TOKEN + "; HttpOnly; Secure");
                ex.sendResponseHeaders(204, -1);
                ex.close();
            });
            Request login = request("Login", f.host() + "/login");
            login.keeps.add(new Keep("locale", "Set-Cookie", true));
            Request out = request("Translations", f.otherHost() + "/t");
            out.params.add(new Pair("l", "{{locale}}"));
            ApiClientTopComponent window = open(f, env(), login, out);
            go(f, window, 0);
            go(f, window, 1);
            assertThat(asked).isEmpty();
            assertThat(f.otherSeen).isEmpty();
        }
    }

    @Test
    @DisplayName("a yes to one value of an answer is not a yes to another kept later under the same name")
    void yesToAnotherValue() throws Exception {
        try (SecretWindowFixture f = new SecretWindowFixture(personal)) {
            json(f, "/me", "{\"locale\":\"en-GB\",\"token\":\"" + TOKEN + "\"}");
            Request a = request("Settings", f.host() + "/me");
            a.keeps.add(new Keep("locale", "locale", false));
            Request b = request("Again", f.host() + "/me");
            b.keeps.add(new Keep("locale", "token", false));
            Request out = request("Translations", f.otherHost() + "/t");
            out.params.add(new Pair("l", "{{locale}}"));
            ApiClientTopComponent window = open(f, env(), a, b, out);
            go(f, window, 0);
            go(f, window, 2);
            go(f, window, 1);
            go(f, window, 2);
            assertThat(asked).hasSize(2);
        }
    }

    @Test
    @DisplayName("a secret variable and a kept id in the body, a Params row or the URL's query go together")
    void secretAndKeptElsewhere() throws Exception {
        try (SecretWindowFixture f = new SecretWindowFixture(personal)) {
            json(f, "/create", "{\"id\":42}");
            Request create = request("Create", f.host() + "/create");
            create.keeps.add(new Keep("item", "id", false));
            Request row = request("Row", f.host() + "/a");
            row.params.add(new Pair("i", "{{item}}"));
            Request query = request("Query", f.host() + "/b?i={{item}}");
            Request body = request("Body", f.host() + "/c");
            body.method = "POST";
            body.body = "{{item}}";
            for (Request r : List.of(row, query, body)) {
                r.headers.add(new Pair("X-Api-Key", "{{api_key}}"));
            }
            Environment e = env();
            e.secrets.add("api_key");
            StoredSecrets.written(project, e.id, List.of(Op.save("api_key", TOKEN)));
            ApiClientTopComponent window = open(f, e, create, row, query, body);
            go(f, window, 0);
            List<String> strips = new ArrayList<>();
            for (int i = 1; i < 4; i++) {
                strips.add(go(f, window, i));
            }
            assertThat(strips).allMatch(x -> x.startsWith("200"));
        }
    }

    @Test
    @DisplayName("Run Collection: log in, use the token, and the token's own words when a row fails")
    void run() throws Exception {
        try (SecretWindowFixture f = new SecretWindowFixture(personal)) {
            json(f, "/login", "{\"token\":\"" + TOKEN + "\"}");
            Request login = request("Login", f.host() + "/login");
            login.keeps.add(new Keep("token", "token", false));
            Request me = request("Me", f.host() + "/me");
            me.headers.add(new Pair("X-Api-Key", "{{token}}"));
            Request off = request("Off", f.otherHost() + "/me");
            off.headers.add(new Pair("X-Api-Key", "{{token}}"));
            ApiClientTopComponent window = open(f, env(), login, me, off);
            window.keptQuestion = ask -> {
                asked.add(ask);
                return SecretHosts.Answer.NOBODY;
            };
            Request r = SecretWindowFixture.workspace(window).collections.get(0).requests.get(0);
            SwingUtilities.invokeAndWait(() -> {
                window.showInTree(r);
                try {
                    window.runCollection(SecretWindowFixture.workspace(window).collections.get(0));
                } catch (Exception ex) {
                    throw new IllegalStateException(ex);
                }
            });
            f.await("the run ends", () -> asked.size() == 1);
            f.settle(window);
            assertThat(f.seen).anyMatch(x -> x.contains(TOKEN));
            assertThat(f.otherSeen).isEmpty();
        }
    }
}
