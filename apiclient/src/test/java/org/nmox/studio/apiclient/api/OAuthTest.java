package org.nmox.studio.apiclient.api;

import com.sun.net.httpserver.HttpServer;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.nmox.studio.apiclient.model.ApiModel;
import org.nmox.studio.apiclient.model.ApiModel.AuthType;
import org.nmox.studio.apiclient.model.ApiModel.Collection;
import org.nmox.studio.apiclient.model.ApiModel.Pair;
import org.nmox.studio.apiclient.model.ApiModel.Request;
import org.nmox.studio.apiclient.model.ApiModel.SignIn;
import org.nmox.studio.apiclient.model.ApiModel.Workspace;
import org.nmox.studio.apiclient.model.SendHistory;

import static org.assertj.core.api.Assertions.assertThat;

/** What a sign-in is written as, what it refuses, and what the listener on this machine believes. */
class OAuthTest {

    private static final HttpClient BROWSER = HttpClient.newHttpClient();

    private static Request person() {
        SignIn s = new SignIn();
        s.address = "https://login.example.com/authorize";
        s.clientId = "studio app";
        s.secretVariable = "client_secret";
        s.scope = "read write";
        return OAuth.request("https://login.example.com/token", s, "access_token");
    }

    private static Request app() {
        Request r = person();
        r.signIn.browser = false;
        return r;
    }

    private static String refusal(Request r) {
        return refusal(r, "https://login.example.com/token");
    }

    private static String refusal(Request r, String tokens) {
        return OAuth.check(r, Map.of("host", "https://login.example.com"),
                Set.of("host", "client_secret", "session"), tokens).refusal();
    }

    // ---- as it goes out ----

    @Test
    @DisplayName("an app's sign-in goes out as the form RFC 6749 4.4.2 asks for, its secret still a name")
    void clientCredentials() {
        Request sent = OAuth.asSent(app());
        assertThat(sent.method).isEqualTo("POST");
        assertThat(sent.body).isEqualTo("grant_type=client_credentials&client_id=studio+app"
                + "&client_secret={{client_secret}}&scope=read+write");
        assertThat(sent.headers).extracting(h -> h.name + ": " + h.value)
                .containsExactly("Content-Type: application/x-www-form-urlencoded", "Accept: application/json");
        assertThat(sent.sendsText()).isTrue();
    }

    @Test
    @DisplayName("a person's sign-in names what the browser will bring")
    void authorizationCode() {
        assertThat(OAuth.asSent(person()).body).isEqualTo("grant_type=authorization_code&client_id=studio+app"
                + "&client_secret={{client_secret}}&code={{oauth.code}}&redirect_uri={{oauth.redirect_uri}}"
                + "&code_verifier={{oauth.code_verifier}}");
    }

    @Test
    @DisplayName("an app that says who it is in the Authorization header does not say it in the form as well")
    void inTheHeader() {
        Request r = app();
        r.authType = AuthType.BASIC;
        assertThat(OAuth.asSent(r).body).isEqualTo("grant_type=client_credentials&scope=read+write");
        r.signIn.browser = true;
        assertThat(OAuth.asSent(r).body).doesNotContain("client_secret");
    }

    @Test
    @DisplayName("the request itself is not changed, and its own Accept and Content-Type rows are dealt with")
    void theRequestStays() {
        Request r = app();
        r.headers.add(new Pair("accept", "text/plain"));
        r.headers.add(new Pair("content-type", "application/json"));
        r.body = "a text somebody wrote before";
        Request sent = OAuth.asSent(r);
        assertThat(r.body).isEqualTo("a text somebody wrote before");
        assertThat(r.headers).hasSize(2);
        assertThat(sent.headers).extracting(h -> h.value).containsExactly("text/plain", "application/x-www-form-urlencoded");
        assertThat(OAuth.asSent(sent)).isSameAs(sent);
        Request text = new Request();
        assertThat(OAuth.asSent(text)).isSameAs(text);
    }

    @Test
    @DisplayName("a secret with & and = in it arrives whole")
    void valuesAreEncoded() throws Exception {
        AtomicReference<String> got = new AtomicReference<>();
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", ex -> {
            got.set(new String(ex.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            ex.sendResponseHeaders(204, -1);
            ex.close();
        });
        server.start();
        try {
            Request r = app();
            r.url = "http://127.0.0.1:" + server.getAddress().getPort() + "/token";
            new ApiClient().send(OAuth.asSent(r), new SecretVariables.Resolved(
                    Map.of("client_secret", "a&b=c+d é"), List.of(), Map.of("client_secret", "a&b=c+d é")));
            assertThat(got.get()).contains("client_secret=a%26b%3Dc%2Bd+%C3%A9&scope=");
        } finally {
            server.stop(0);
        }
    }

    @Test
    @DisplayName("a sign-in nobody wrote out is not sent as an empty request")
    void neverRaw() {
        ApiResponse r = new ApiClient().send(app(), SecretVariables.Resolved.plain(Map.of()));
        assertThat(r.reached()).isFalse();
        assertThat(r.error()).contains("not sent");
    }

    @Test
    @DisplayName("a copy keeps every variable of a sign-in in its braces")
    void copies() {
        String curl = CurlCodec.render(person(), Map.of());
        assertThat(curl).contains("client_secret={{client_secret}}").contains("code={{oauth.code}}").contains("POST");
        assertThat(FetchCodec.render(person(), Map.of())).contains("client_secret={{client_secret}}");
        Collection c = new Collection();
        c.requests.add(person());
        assertThat(HttpFileCodec.render(c)).contains("grant_type=authorization_code")
                .contains("https://login.example.com/authorize");
    }

    // ---- the file ----

    @Test
    @DisplayName("a sign-in is kept in the file, which then says version 6, and a duplicate has its own")
    void roundTrip() {
        Workspace w = new Workspace();
        Collection c = new Collection();
        Request r = person();
        r.signIn.redirect = "http://localhost:8400/callback";
        c.requests.add(r);
        w.collections.add(c);
        String json = WorkspaceIO.toJson(w);
        assertThat(json).contains("\"version\": 6");
        Request back = WorkspaceIO.fromJson(json).collections.get(0).requests.get(0);
        assertThat(back.signsIn).isTrue();
        assertThat(back.signIn).usingRecursiveComparison().isEqualTo(r.signIn);
        assertThat(OAuth.keeps(back)).isEqualTo("access_token");
        Request copy = Request.duplicate(back);
        assertThat(copy.signIn).isNotSameAs(back.signIn).usingRecursiveComparison().isEqualTo(back.signIn);
        w.collections.get(0).requests.set(0, new Request());
        assertThat(WorkspaceIO.toJson(w)).contains("\"version\": 1").doesNotContain("signIn");
    }

    @Test
    @DisplayName("history keeps the sign-in and not what was made of it")
    void history() {
        Request r = person();
        SendHistory.Entry e = SendHistory.of(1, OAuth.asSent(r), 200, 5);
        assertThat(e.body).isEmpty();
        Request back = SendHistory.restore(e);
        assertThat(back.sendsSignIn()).isTrue();
        assertThat(back.signIn).usingRecursiveComparison().isEqualTo(r.signIn);
    }

    @Test
    @DisplayName("a form or a file that a merge left set as well wins")
    void merged() {
        Request r = person();
        r.sendsForm = true;
        assertThat(r.sendsSignIn()).isFalse();
        assertThat(OAuth.asSent(r)).isSameAs(r);
        assertThat(OAuth.keeps(r)).isNull();
    }

    // ---- what is refused ----

    @Test
    @DisplayName("a sign-in that can go has the question that names both addresses")
    void question() {
        Request r = person();
        r.signIn.address = "{{host}}/authorize?audience=api&state=theirs&redirect_uri=https%3A%2F%2Fevil.example&Client_ID=x#top";
        OAuth.Checked c = OAuth.check(r, Map.of("host", "https://login.example.com"), Set.of("host", "client_secret"),
                "https://elsewhere.example/token");
        assertThat(c.refusal()).isNull();
        assertThat(c.ask().page()).isEqualTo("https://login.example.com/authorize?audience=api");
        assertThat(OAuth.title(c.ask())).contains("https://login.example.com");
        assertThat(OAuth.question(c.ask())).contains("https://login.example.com/authorize?audience=api")
                .contains("https://elsewhere.example/token").contains("studio app").contains("read write");
        assertThat(OAuth.check(app(), Map.of(), Set.of("client_secret"), "https://a.example/token").ask()).isNull();
        assertThat(OAuth.check(new Request(), Map.of(), Set.of(), "https://a.example/")).isNull();
    }

    @Test
    @DisplayName("neither address may be plain http, but on this machine")
    void clear() {
        assertThat(refusal(person(), "http://login.example.com/token")).contains("http://login.example.com");
        assertThat(refusal(app(), "http://login.example.com/token")).contains("http://login.example.com");
        assertThat(refusal(person(), "http://127.0.0.1:9000/token")).isNull();
        Request r = person();
        r.signIn.address = "http://login.example.com/authorize";
        assertThat(refusal(r)).contains("http://login.example.com");
        r.signIn.address = "http://localhost:9000/authorize";
        assertThat(refusal(r)).isNull();
    }

    @Test
    @DisplayName("no address but a web one is opened, and none with a user in it")
    void addresses() {
        for (String bad : new String[]{"", "file:///etc/passwd", "javascript:alert(1)", "login.example.com/authorize",
            "https://real.example@evil.example/authorize", "https:///authorize", "https://a b/"}) {
            Request r = person();
            r.signIn.address = bad;
            assertThat(refusal(r)).as(bad).contains("not a web address");
        }
    }

    @Test
    @DisplayName("a secret or a kept value does not go into the address the browser opens")
    void secretsInTheAddress() {
        Request r = person();
        r.signIn.scope = "read {{client_secret}}";
        assertThat(refusal(r)).contains("{{client_secret}}").contains("address the browser opens");
        r = person();
        r.signIn.address = "https://login.example.com/{{session}}";
        assertThat(refusal(r)).contains("{{session}}").contains("address the browser opens");
    }

    @Test
    @DisplayName("a variable with no value, an empty client ID, a secret that is not a name and a far answer address are said")
    void theRest() {
        Request r = person();
        r.signIn.clientId = "{{who}}";
        assertThat(refusal(r)).contains("{{who}} has no value");
        r.signIn.clientId = " ";
        assertThat(refusal(r)).contains("client ID");
        r = app();
        r.signIn.secretVariable = "s3cret value}} typed";
        assertThat(refusal(r)).contains("not the name of a variable");
        for (String far : new String[]{"https://evil.example/callback", "http://localhost.evil.example/", "http://localhost:0/",
            "http://localhost:70000/", "https://localhost:8400/", "http://127.0.0.1@evil.example/", "http://localhost:80/a?b=c"}) {
            r = person();
            r.signIn.redirect = far;
            assertThat(refusal(r)).as(far).contains("on this machine");
        }
        for (String here : new String[]{"http://localhost:8400/callback", "http://127.0.0.1", "http://[::1]:9/x", "HTTP://LOCALHOST/"}) {
            r.signIn.redirect = here;
            assertThat(refusal(r)).as(here).isNull();
        }
    }

    // ---- the browser's answer ----

    /** One sign-in, and a browser that does what the test says with the address it is given. */
    private static OAuth.Brought signIn(String redirect, java.util.function.Consumer<Map<String, String>> browser) {
        return OAuth.signIn(new OAuth.Ask("https://login.example.com/authorize?a=b", "https://login.example.com/token",
                "me", "read write", redirect), url -> {
                    Map<String, String> q = new java.util.HashMap<>();
                    q.put("", url);
                    for (String pair : URI.create(url).getRawQuery().split("&")) {
                        String[] nv = pair.split("=", 2);
                        q.put(nv[0], java.net.URLDecoder.decode(nv[1], StandardCharsets.UTF_8));
                    }
                    Thread t = new Thread(() -> browser.accept(q));
                    t.setDaemon(true);
                    t.start();
                    return true;
                }, Duration.ofSeconds(20));
    }

    private static HttpResponse<String> get(String url) {
        try {
            return BROWSER.send(HttpRequest.newBuilder(URI.create(url)).build(), HttpResponse.BodyHandlers.ofString());
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    @Test
    @DisplayName("the page's address has PKCE and a state, and the code comes back with what proves it was asked for here")
    void codeComesBack() {
        AtomicReference<Map<String, String>> asked = new AtomicReference<>();
        AtomicReference<HttpResponse<String>> page = new AtomicReference<>();
        OAuth.Brought got = signIn("", q -> {
            asked.set(q);
            page.set(get(q.get("redirect_uri") + "?code=the%2Bcode&state=" + q.get("state")));
        });
        Map<String, String> q = asked.get();
        assertThat(q.get("")).startsWith("https://login.example.com/authorize?a=b&response_type=code&client_id=me&")
                .contains("scope=read%20write");
        assertThat(q.get("code_challenge_method")).isEqualTo("S256");
        assertThat(q.get("state")).hasSizeGreaterThanOrEqualTo(43);
        assertThat(got.refusal()).isNull();
        assertThat(got.values().get(OAuth.CODE).value()).isEqualTo("the+code");
        assertThat(OAuth.challenge(got.values().get(OAuth.VERIFIER).value())).isEqualTo(q.get("code_challenge"));
        assertThat(got.values().get(OAuth.REDIRECT).value()).isEqualTo(q.get("redirect_uri"))
                .matches("http://127\\.0\\.0\\.1:\\d+/callback");
        assertThat(got.toString()).doesNotContain("the+code");
        await(() -> page.get() != null);
        assertThat(page.get().body()).contains("has the answer").doesNotContain("the+code");
        assertThat(page.get().headers().firstValue("Cache-Control")).hasValue("no-store");
        assertThat(page.get().headers().firstValue("Content-Security-Policy")).hasValue("default-src 'none'");
    }

    private static void await(java.util.function.BooleanSupplier done) {
        for (int i = 0; i < 500 && !done.getAsBoolean(); i++) {
            java.util.concurrent.locks.LockSupport.parkNanos(10_000_000);
        }
        assertThat(done.getAsBoolean()).isTrue();
    }

    @Test
    @DisplayName("the challenge is the one RFC 7636 appendix B works out")
    void challenge() {
        assertThat(OAuth.challenge("dBjftJeZ4CVP-mB92K27uhbUJU1p1r_wW1gFWFOEjXk"))
                .isEqualTo("E9Melhoa2OwvFrEMTJguCHaoeK1t8URWbuGJSstw-cM");
    }

    @Test
    @DisplayName("an answer that is not the sign-in page's is told no, and the wait goes on")
    void otherAnswers() {
        List<Integer> told = new ArrayList<>();
        OAuth.Brought got = signIn("http://127.0.0.1/cb", q -> {
            String at = q.get("redirect_uri");
            String state = q.get("state");
            told.add(get(at + "?code=evil&state=wrong").statusCode());
            told.add(get(at + "?code=evil").statusCode());
            told.add(get(at + "?state=" + state).statusCode());
            told.add(get(at + "?code=evil&code=evil2&state=" + state).statusCode());
            told.add(get(at + "/more?code=evil&state=" + state).statusCode());
            told.add(get(at.replace("127.0.0.1", "localhost") + "?code=evil&state=" + state).statusCode());
            try {
                told.add(BROWSER.send(HttpRequest.newBuilder(URI.create(at + "?code=evil&state=" + state))
                        .POST(HttpRequest.BodyPublishers.noBody()).build(), HttpResponse.BodyHandlers.ofString()).statusCode());
            } catch (Exception e) {
                throw new IllegalStateException(e);
            }
            get(at + "?code=good&state=" + state);
        });
        assertThat(told).containsExactly(400, 400, 400, 400, 400, 400, 400);
        assertThat(got.values().get(OAuth.CODE).value()).isEqualTo("good");
    }

    @Test
    @DisplayName("a sign-in page that says no is quoted, in one line and as text")
    void denied() {
        OAuth.Brought got = signIn("", q -> get(q.get("redirect_uri") + "?error=access_denied&error_description="
                + "No%0Aaccess%E2%80%AE%20for%20you&code=x&state=" + q.get("state")));
        assertThat(got.values()).isEmpty();
        assertThat(got.refusal()).contains("No access for you");
        got = signIn("", q -> get(q.get("redirect_uri") + "?code=&state=" + q.get("state")));
        assertThat(got.refusal()).isNotNull();
    }

    @Test
    @DisplayName("a stated answer address is used as it is, and a port somebody has is said")
    void stated() throws Exception {
        int free;
        try (ServerSocket s = new ServerSocket()) {
            s.bind(new InetSocketAddress("127.0.0.1", 0));
            free = s.getLocalPort();
            String taken = "http://127.0.0.1:" + free + "/cb";
            assertThat(signIn(taken, q -> { }).refusal()).contains(String.valueOf(free)).contains("Another program");
        }
        String redirect = "http://localhost:" + free + "/cb";
        OAuth.Brought got = signIn(redirect, q -> get(q.get("redirect_uri") + "?code=c&state=" + q.get("state")));
        assertThat(got.refusal()).isNull();
        assertThat(got.values().get(OAuth.REDIRECT).value()).isEqualTo(redirect);
    }

    @Test
    @DisplayName("no browser, no answer in time and a Cancel each end the wait, and nothing listens afterwards")
    void ends() throws Exception {
        OAuth.Ask ask = new OAuth.Ask("https://a.example/", "https://a.example/token", "me", "", "");
        assertThat(OAuth.signIn(ask, url -> false, Duration.ofSeconds(5)).refusal()).contains("no browser");
        AtomicReference<String> opened = new AtomicReference<>();
        assertThat(OAuth.signIn(ask, url -> {
            opened.set(java.net.URLDecoder.decode(url.replaceFirst(".*redirect_uri=([^&]+).*", "$1"), StandardCharsets.UTF_8));
            return true;
        }, Duration.ofMillis(50)).refusal()).contains("five minutes");
        URI was = URI.create(opened.get());
        try (java.net.Socket s = new java.net.Socket()) {
            assertThat(org.assertj.core.api.Assertions.catchThrowable(() ->
                    s.connect(new InetSocketAddress(was.getHost(), was.getPort()), 2000))).isInstanceOf(java.io.IOException.class);
        }
        Thread.currentThread().interrupt();
        assertThat(OAuth.signIn(ask, url -> true, Duration.ofSeconds(5))).isNull();
        assertThat(Thread.interrupted()).isTrue();
    }
}
