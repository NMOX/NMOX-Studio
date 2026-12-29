package org.nmox.studio.apiclient.ui;

import java.io.File;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import javax.swing.SwingUtilities;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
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
 * The two OAuth 2 grants against a REAL identity provider, through the
 * window's own Send (debt ledger 154: until this test every sign-in had met
 * a server written for it). Skipped unless
 * {@code -Dnmox.oidc.live=host:port} names a Keycloak with the realm in
 * {@code scripts/live/keycloak-realm.json}; the Live workflow makes one every
 * night ({@code scripts/live.sh keycloak-26}). The file
 * {@code -Dnmox.live.passwordFile} names holds the app's secret, then the
 * person's password.
 *
 * <p>The realm demands PKCE with S256 and takes an answer on this machine
 * at any port, which is what the product sends. The person is played by
 * {@link Person}: it reads Keycloak's own pages and presses their buttons.
 */
@EnabledIfSystemProperty(named = "nmox.oidc.live", matches = ".+:\\d+")
class KeycloakLiveTest {

    @TempDir
    Path personal;
    @TempDir
    File project;

    private final List<OAuth.Ask> asked = Collections.synchronizedList(new ArrayList<>());
    private final List<String> opened = Collections.synchronizedList(new ArrayList<>());
    private final List<String> answers = Collections.synchronizedList(new ArrayList<>());

    private static String realm() {
        return "http://" + System.getProperty("nmox.oidc.live") + "/realms/nmox/protocol/openid-connect";
    }

    /** Line 0 is the app's secret, line 1 the person's password. */
    private static String credential(int line) throws Exception {
        return Files.readAllLines(Path.of(System.getProperty("nmox.live.passwordFile"))).get(line).strip();
    }

    /**
     * A browser with a person in front of it, as small as Keycloak's pages
     * allow. The cookies are kept by hand: Keycloak marks them Secure, which
     * a browser takes from this machine over http and the JDK's own cookie
     * store does not give back.
     */
    private static final class Person {

        private static final Pattern FORM = Pattern.compile("<form[^>]*\\saction=\"([^\"]+)\"");
        private static final Pattern HIDDEN = Pattern.compile("<input[^>]*type=\"hidden\"[^>]*name=\"([^\"]+)\"[^>]*value=\"([^\"]*)\"");
        private final HttpClient http = HttpClient.newHttpClient();
        private final Map<String, String> cookies = new LinkedHashMap<>();

        /** Opens the page, signs in, answers a question about consent, and follows the last redirect to this machine. */
        String visits(String url, String password, boolean consents) throws Exception {
            String at = url;
            HttpResponse<String> page = go(at, null);
            for (int pages = 0; pages < 5; pages++) {
                if (page.statusCode() / 100 == 3) {
                    String to = page.headers().firstValue("Location").orElseThrow();
                    if (to.startsWith("http://127.0.0.1") && to.contains("/callback?")) {
                        HttpResponse<String> back = http.send(HttpRequest.newBuilder(URI.create(to)).build(), HttpResponse.BodyHandlers.ofString());
                        assertThat(back.statusCode()).as("the product takes the answer").isEqualTo(200);
                        return to;
                    }
                    at = URI.create(at).resolve(to).toString();
                    page = go(at, null);
                    continue;
                }
                Matcher form = FORM.matcher(page.body());
                assertThat(form.find()).as("a page with a form, not: %s", page.statusCode() + " " + page.body()).isTrue();
                Map<String, String> fields = new LinkedHashMap<>();
                Matcher hidden = HIDDEN.matcher(page.body());
                while (hidden.find()) {
                    fields.put(hidden.group(1), hidden.group(2));
                }
                if (page.body().contains("name=\"password\"")) {
                    fields.put("username", "walker");
                    fields.put("password", password);
                } else {
                    fields.put(consents ? "accept" : "cancel", consents ? "Yes" : "No");
                }
                at = URI.create(at).resolve(form.group(1).replace("&amp;", "&")).toString(); // the consent page's is a path
                page = go(at, fields);
            }
            throw new AssertionError("no answer after five pages; the last was " + page.statusCode() + " " + page.body());
        }

        private HttpResponse<String> go(String url, Map<String, String> fields) throws Exception {
            HttpRequest.Builder request = HttpRequest.newBuilder(URI.create(url));
            if (!cookies.isEmpty()) {
                StringBuilder all = new StringBuilder();
                cookies.forEach((n, v) -> all.append(all.isEmpty() ? "" : "; ").append(n).append('=').append(v));
                request.header("Cookie", all.toString());
            }
            if (fields != null) {
                StringBuilder body = new StringBuilder();
                fields.forEach((n, v) -> body.append(body.isEmpty() ? "" : "&").append(URLEncoder.encode(n, StandardCharsets.UTF_8))
                        .append('=').append(URLEncoder.encode(v, StandardCharsets.UTF_8)));
                request.header("Content-Type", "application/x-www-form-urlencoded")
                        .POST(HttpRequest.BodyPublishers.ofString(body.toString()));
            }
            HttpResponse<String> answer = http.send(request.build(), HttpResponse.BodyHandlers.ofString());
            for (String cookie : answer.headers().allValues("Set-Cookie")) {
                String[] pair = cookie.split(";", 2)[0].split("=", 2);
                cookies.put(pair[0], pair[1]);
            }
            return answer;
        }
    }

    private static Request signIn(String client, boolean browser) {
        SignIn s = new SignIn();
        s.browser = browser;
        s.address = realm() + "/auth";
        s.clientId = client;
        s.secretVariable = "client_secret";
        s.scope = "openid";
        return OAuth.request(realm() + "/token", s, "access_token");
    }

    private static Request whoAmI() {
        Request r = new Request();
        r.name = "Who";
        r.url = realm() + "/userinfo";
        r.authType = AuthType.BEARER;
        return r;
    }

    private ApiClientTopComponent open(SecretWindowFixture f, boolean consents, Request... requests) throws Exception {
        Workspace w = new Workspace();
        Collection c = new Collection();
        c.name = "Live";
        c.requests.addAll(List.of(requests));
        w.collections.add(c);
        Environment e = new Environment();
        e.name = "Local";
        e.secrets.add("client_secret");
        w.environments.add(e);
        w.activeEnvironment = e.name;
        StoredSecrets.written(project, e.id, List.of(Op.save("client_secret", credential(0))));
        WorkspaceIO.save(project, w);
        ApiClientTopComponent window = f.loaded(project);
        window.signInQuestion = ask -> {
            asked.add(ask);
            return SecretHosts.Answer.SEND;
        };
        window.systemBrowser = url -> {
            opened.add(url);
            Thread t = new Thread(() -> {
                try {
                    String came = new Person().visits(url, credential(1), consents);
                    System.out.println("[live] the browser went to " + came.replaceAll("=[^&]*", "=…"));
                    answers.add(came);
                } catch (Exception | AssertionError broken) {
                    System.out.println("[live] the browser stopped: " + broken.toString().lines().limit(60).toList());
                    answers.add(broken.toString());
                }
            });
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

    /** Sends one request of the collection and gives the status line and the answer under it. */
    private static String go(SecretWindowFixture f, ApiClientTopComponent window, int n) throws Exception {
        Request r = SecretWindowFixture.workspace(window).collections.get(0).requests.get(n);
        SwingUtilities.invokeAndWait(() -> {
            window.showInTree(r);
            if (r.authType != AuthType.NONE) {
                // a file never brings an Auth value, so it is typed here as a person would
                try {
                    ((javax.swing.JTextField) SecretWindowFixture.field(window, "authField"))
                            .setText(r.authType == AuthType.BEARER ? "{{access_token}}" : "studio:{{client_secret}}");
                } catch (Exception ex) {
                    throw new IllegalStateException(ex);
                }
            }
        });
        f.settle(window);
        f.send(window);
        String shown = SecretWindowFixture.strip(window) + "\n"
                + ((javax.swing.text.JTextComponent) SecretWindowFixture.field(window, "responseBody")).getText();
        System.out.println("[live] " + shown.lines().findFirst().orElse(""));
        return shown;
    }

    @Test
    @DisplayName("live: a person signs in at Keycloak's own page, and the next request is that person's")
    void aPersonSignsIn() throws Exception {
        try (SecretWindowFixture f = new SecretWindowFixture(personal)) {
            ApiClientTopComponent window = open(f, true, signIn("studio", true), whoAmI());
            String signedIn = go(f, window, 0);
            assertThat(signedIn).as("the browser's side: %s", answers).startsWith("200");
            assertThat(asked).hasSize(1);
            assertThat(opened.get(0)).contains("code_challenge_method=S256").doesNotContain(credential(0));
            assertThat(answers.get(0)).as("a real server sends more than a code").contains("iss=").contains("session_state=");
            assertThat(signedIn).as("the pane shows the answer, and a real one has three tokens in it")
                    .contains("access_token").contains("refresh_token").contains("id_token");
            assertThat(String.valueOf(window.disclosable().response())).as("none of the three may reach Explain")
                    .contains("refresh_token").doesNotContain("eyJ");
            assertThat(go(f, window, 1)).startsWith("200").contains("walker@example.org");
            f.save(window);
            assertThat(Files.readString(project.toPath().resolve(WorkspaceIO.FILENAME))).doesNotContain("eyJ").doesNotContain(credential(0));
            assertThat(SecretWindowFixture.everythingUnder(personal)).doesNotContain("eyJ");
        }
    }

    @Test
    @DisplayName("live: an app signs in as itself, with its secret in the form or in the Authorization header")
    void anAppSignsIn() throws Exception {
        try (SecretWindowFixture f = new SecretWindowFixture(personal)) {
            Request inTheHeader = signIn("studio", false);
            inTheHeader.authType = AuthType.BASIC;
            ApiClientTopComponent window = open(f, true, signIn("studio", false), whoAmI(), inTheHeader);
            assertThat(go(f, window, 0)).startsWith("200").contains("access_token");
            assertThat(go(f, window, 1)).startsWith("200").contains("service-account-studio");
            assertThat(go(f, window, 2)).startsWith("200").contains("access_token");
            assertThat(opened).as("no browser").isEmpty();
        }
    }

    @Test
    @DisplayName("live: a person who presses No at Keycloak sends no code, and the reason is Keycloak's")
    void aPersonSaysNo() throws Exception {
        try (SecretWindowFixture f = new SecretWindowFixture(personal)) {
            ApiClientTopComponent window = open(f, false, signIn("studio-asks", true));
            assertThat(go(f, window, 0)).as("the browser's side: %s", answers).contains("Not sent").contains("access_denied");
            assertThat(answers.get(0)).contains("error=access_denied");
        }
    }

    @Test
    @DisplayName("live: a page that has seen no code_challenge gives no code, so the answer above rests on PKCE")
    void withoutTheChallenge() throws Exception {
        HttpResponse<String> answer = HttpClient.newHttpClient().send(HttpRequest.newBuilder(URI.create(realm()
                + "/auth?response_type=code&client_id=studio&scope=openid&state=s&redirect_uri="
                + URLEncoder.encode("http://127.0.0.1:49152/callback", StandardCharsets.UTF_8))).build(), HttpResponse.BodyHandlers.ofString());
        assertThat(answer.statusCode()).isEqualTo(302);
        assertThat(answer.headers().firstValue("Location").orElse("")).startsWith("http://127.0.0.1:49152/callback?")
                .contains("error=invalid_request").contains("code_challenge");
    }
}
