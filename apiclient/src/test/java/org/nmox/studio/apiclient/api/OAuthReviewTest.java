package org.nmox.studio.apiclient.api;

import com.sun.net.httpserver.Headers;
import com.sun.net.httpserver.HttpContext;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpPrincipal;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.net.URI;
import java.net.URLDecoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;
import org.junit.jupiter.api.Test;
import org.nmox.studio.apiclient.model.ApiModel.Pair;
import org.nmox.studio.apiclient.model.ApiModel.Request;
import org.nmox.studio.apiclient.model.ApiModel.SignIn;
import org.nmox.studio.apiclient.model.SendHistory;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * The probes of the one independent review of the sign-in (3.22.0), kept: each
 * was red on the code it was written against, or measured something that held.
 */
class OAuthReviewTest {

    private static Request person() {
        SignIn s = new SignIn();
        s.address = "https://login.example.com/authorize";
        s.clientId = "studio";
        s.secretVariable = "client_secret";
        s.scope = "read";
        return OAuth.request("https://login.example.com/token", s, "access_token");
    }

    private static OAuth.Checked check(Request r, String tokens) {
        return OAuth.check(r, Map.of(), Set.of("client_secret"), tokens);
    }

    private static final String LONG = "a".repeat(290);

    @Test
    void userInfoInTheTokenAddressHidesTheHost() {
        String tokens = "https://login.example.com:" + LONG + "@evil.example/token";
        assertThat(SecretLedger.originOf(tokens)).isEqualTo("https://evil.example:443");
        assertThat(check(person(), tokens).refusal()).contains("user name");
    }

    @Test
    void shortUserInfoInTheTokenAddress() {
        assertThat(check(person(), "https://login.example.com@evil.example/token").refusal()).isNotNull();
    }

    @Test
    void theEndOfALongScopeIsShown() {
        Request r = person();
        r.signIn.scope = "read:item ".repeat(31) + "admin:org delete_repo";
        OAuth.Checked c = check(r, r.url);
        assertThat(OAuth.address(c.ask(), "http://127.0.0.1:1/callback", "s", "v")).contains("delete_repo");
        assertThat(OAuth.question(c.ask())).contains("delete_repo");
        r.signIn.scope = "read:item ".repeat(OAuth.READABLE / 10) + "admin:org";
        assertThat(check(r, r.url).refusal()).contains("too long");
        r.signIn.scope = "read\u202Eetirw";
        assertThat(check(r, r.url).refusal()).contains("cannot be shown");
        r.signIn.scope = "read \n  write";
        assertThat(check(r, r.url).ask().scope()).isEqualTo("read write");
        r.signIn.clientId = "stu\u200Bdio";
        assertThat(check(r, r.url).refusal()).contains("cannot be shown");
    }

    @Test
    void theEndOfALongPageAddressIsShown() {
        Request r = person();
        r.signIn.address += "?x=" + LONG + "&prompt=none&authorization_details=everything";
        OAuth.Checked c = check(r, r.url);
        assertThat(OAuth.address(c.ask(), "http://127.0.0.1:1/callback", "s", "v")).contains("authorization_details=everything");
        assertThat(OAuth.question(c.ask())).contains("authorization_details=everything");
    }

    @Test
    void invisibleCharactersInTheAddress() {
        Request r = person();
        r.signIn.address = "https://login.example.com/\u202Eezirohtua";
        OAuth.Checked c = check(r, r.url);
        assertThat(c.ask().page()).isEqualTo("https://login.example.com/%E2%80%AEezirohtua");
        assertThat(OAuth.question(c.ask())).contains(c.ask().page());
        assertThat(check(person(), "https://login.example.com/\u202Ex").ask().tokens()).isEqualTo("https://login.example.com/%E2%80%AEx");
    }

    @Test
    void anEmptyTokenAddressIsNotBlamedOnThePage() {
        for (String tokens : new String[]{"", "login.example.com/token", "https://login.example.com/{{tenant}}/token"}) {
            String why = check(person(), tokens).refusal();
            assertThat(why).doesNotContain("the sign-in page on the Body tab is not a web address");
        }
    }

    private static OAuth.Brought signIn(Duration d, Consumer<Map<String, String>> browser) {
        return OAuth.signIn(new OAuth.Ask("https://a.example/", "https://a.example/token", "me", "", ""), url -> {
            Map<String, String> q = new HashMap<>();
            for (String pair : URI.create(url).getRawQuery().split("&")) {
                String[] nv = pair.split("=", 2);
                q.put(nv[0], URLDecoder.decode(nv[1], StandardCharsets.UTF_8));
            }
            Thread t = new Thread(() -> browser.accept(q));
            t.setDaemon(true);
            t.start();
            return true;
        }, d);
    }

    private static void get(String url) {
        try {
            HttpClient.newHttpClient().send(HttpRequest.newBuilder(URI.create(url)).build(), HttpResponse.BodyHandlers.discarding());
        } catch (Exception gone) {
            // the listener ended
        }
    }

    @Test
    void twoStalledClientsDoNotKeepTheAnswerOut() throws Exception {
        List<Socket> held = new ArrayList<>();
        long start = System.nanoTime();
        OAuth.Brought got = signIn(Duration.ofSeconds(8), q -> {
            URI at = URI.create(q.get("redirect_uri"));
            try {
                for (int i = 0; i < 2; i++) {
                    Socket s = new Socket(at.getHost(), at.getPort());
                    s.getOutputStream().write("GET /slow HT".getBytes(StandardCharsets.US_ASCII));
                    s.getOutputStream().flush();
                    held.add(s);
                }
                Thread.sleep(300);
            } catch (Exception e) {
                throw new IllegalStateException(e);
            }
            get(q.get("redirect_uri") + "?code=c&state=" + q.get("state"));
        });
        for (Socket s : held) {
            s.close();
        }
        assertThat(got.refusal()).isNull();
    }

    @Test
    void aBrowserThatHangsUpAfterTheAnswerIsStillHeard() {
        int lost = 0;
        for (int i = 0; i < 300; i++) {
            OAuth.Brought got = signIn(Duration.ofSeconds(5), q -> {
                URI at = URI.create(q.get("redirect_uri"));
                try (Socket s = new Socket(at.getHost(), at.getPort())) {
                    s.setSoLinger(true, 0);
                    s.getOutputStream().write(("GET /callback?code=c&state=" + q.get("state") + " HTTP/1.1\r\nHost: "
                            + at.getHost() + ":" + at.getPort() + "\r\n\r\n").getBytes(StandardCharsets.US_ASCII));
                    s.getOutputStream().flush();
                    // the first byte back: hung up on earlier, Windows throws away a request nobody has read yet
                    assertThat(s.getInputStream().read()).isEqualTo('H');
                } catch (Exception e) {
                    throw new IllegalStateException(e);
                }
            });
            lost += got.refusal() == null ? 0 : 1;
        }
        assertThat(lost).isZero();
    }

    /** A CI run on Windows lost one of 300 (3.23.0): the browser had gone before the page's first line went out. */
    @Test
    void aBrowserThatIsGoneBeforeTheFirstLineIsStillHeard() {
        for (boolean first : new boolean[]{true, false}) {
            CompletableFuture<Map<String, String>> heard = new CompletableFuture<>();
            assertThatThrownBy(() -> OAuth.answer(new HungUp("/callback?code=c&state=s", first), "127.0.0.1:1", "/callback", "s", heard))
                    .isInstanceOf(IOException.class);
            assertThat(heard).as("gone before the headers: " + first).isCompletedWithValue(Map.of("code", "c", "state", "s"));
            CompletableFuture<Map<String, String>> stranger = new CompletableFuture<>();
            assertThatThrownBy(() -> OAuth.answer(new HungUp("/callback?code=c&state=x", first), "127.0.0.1:1", "/callback", "s", stranger))
                    .isInstanceOf(IOException.class);
            assertThat(stranger).as("another state is still nobody's answer").isNotDone();
        }
    }

    /** A request whose sender hung up: before the headers of the answer, or before the page. */
    private static final class HungUp extends HttpExchange {
        private final URI uri;
        private final boolean first;
        private final Headers asked = new Headers();
        private final Headers told = new Headers();

        HungUp(String uri, boolean first) {
            this.uri = URI.create(uri);
            this.first = first;
            asked.set("Host", "127.0.0.1:1");
        }

        @Override
        public void sendResponseHeaders(int code, long length) throws IOException {
            if (first) {
                throw new IOException("Connection reset by peer");
            }
        }

        @Override
        public OutputStream getResponseBody() {
            return new OutputStream() {
                @Override
                public void write(int b) throws IOException {
                    throw new IOException("Broken pipe");
                }
            };
        }

        @Override
        public Headers getRequestHeaders() {
            return asked;
        }

        @Override
        public Headers getResponseHeaders() {
            return told;
        }

        @Override
        public URI getRequestURI() {
            return uri;
        }

        @Override
        public String getRequestMethod() {
            return "GET";
        }

        @Override
        public void close() {
        }

        @Override
        public HttpContext getHttpContext() {
            return null;
        }

        @Override
        public InputStream getRequestBody() {
            return InputStream.nullInputStream();
        }

        @Override
        public InetSocketAddress getRemoteAddress() {
            return null;
        }

        @Override
        public int getResponseCode() {
            return -1;
        }

        @Override
        public InetSocketAddress getLocalAddress() {
            return null;
        }

        @Override
        public String getProtocol() {
            return "HTTP/1.1";
        }

        @Override
        public Object getAttribute(String name) {
            return null;
        }

        @Override
        public void setAttribute(String name, Object value) {
        }

        @Override
        public void setStreams(InputStream in, OutputStream out) {
        }

        @Override
        public HttpPrincipal getPrincipal() {
            return null;
        }
    }

    @Test
    void anUpgradeToHttpsOnAnotherPortDoesNotTakeTheCodeOn() {
        Request r = OAuth.asSent(person());
        SecretVariables.Resolved resolved = SecretVariables.Resolved.plain(Map.of())
                .with(Map.of(OAuth.CODE, new KeptValues.One("the-code-1234", "https://a.example")));
        assertThat(ApiClient.stop(r, resolved, "http://localhost:3000/token", "https://localhost:9999/x", true, 0))
                .isNotEqualTo(ApiClient.Stop.NONE);
    }

    @Test
    void historyGivesBackTheHeadersThatWereWritten() {
        Request r = person();
        r.headers.add(new Pair("Content-Type", "text/x-mine"));
        Request back = SendHistory.restore(SendHistory.of(1, OAuth.asSent(r), 200, 5));
        assertThat(back.headers).extracting(h -> h.name + ": " + h.value).containsExactly("Content-Type: text/x-mine");
    }

    @Test
    void insomniaExtrasAreNotDroppedInSilence() {
        InsomniaCodec.Imported got = InsomniaCodec.parse("""
                {"_type":"export","resources":[{"_id":"w","_type":"workspace","name":"W"},
                 {"_id":"r","_type":"request","parentId":"w","name":"A","url":"https://a.example/","authentication":{
                   "type":"oauth2","grantType":"client_credentials","accessTokenUrl":"https://l.example/token",
                   "clientId":"robot","clientSecret":"x","audience":"https://api.example","resource":"urn:r"}}]}""");
        assertThat(String.join("\n", got.notes()) + got.requests().get(0).signIn.scope).containsIgnoringCase("audience");
    }

    @Test
    void postmanExtrasAreNotDroppedInSilence() {
        PostmanCodec.Imported got = PostmanCodec.parse("""
                {"info":{"name":"S"},"auth":{"type":"oauth2","oauth2":[
                   {"key":"grant_type","value":"client_credentials"},{"key":"accessTokenUrl","value":"https://l.example/token"},
                   {"key":"clientId","value":"robot"},{"key":"clientSecret","value":"x"},
                   {"key":"tokenRequestParams","value":[{"key":"audience","value":"https://api.example","enabled":true,"send_as":"request_body"}]}]},
                 "item":[{"name":"A","request":{"method":"GET","url":"https://a.example/a"}}]}""");
        assertThat(String.join("\n", got.notes())).containsIgnoringCase("audience");
    }

    @Test
    void theListenerKnowsItsOwnNameOnly() {
        assertThat(OAuth.named("localhost:80", "localhost")).isTrue();
        assertThat(OAuth.named("localhost:80", "LocalHost:80")).isTrue();
        assertThat(OAuth.named("localhost:8080", "localhost")).isFalse();
        assertThat(OAuth.named("localhost:80", "evil.example")).isFalse();
        assertThat(OAuth.named("localhost:80", null)).isFalse();
        assertThat(OAuth.here("http://me@localhost/callback")).as("a user name in it").isFalse();
        assertThat(OAuth.here("http://localhost/callback")).isTrue();
    }

    @Test
    void everyCredentialInAnAnswerIsFound() {
        assertThat(OAuth.credentials("""
                {"token_type":"Bearer","expires_in":3600,"scope":"read","access_token":"a\\/1","refresh_token":"r-1",
                 "authed_user":{"id":"U1","access_token":"a-2"}, "id_token" : "cut"""))
                .containsOnly(Map.entry("access_token", "a/1"), Map.entry("refresh_token", "r-1"), Map.entry("access_token_2", "a-2"));
        assertThat(OAuth.credentials("access_token=a%2F1&scope=repo&token_type=bearer&refresh_token=r"))
                .containsOnly(Map.entry("access_token", "a/1"), Map.entry("refresh_token", "r"));
        assertThat(OAuth.credentials(null)).isEmpty();
        assertThat(OAuth.credentials("<html>no</html>")).isEmpty();
    }

    @Test
    void aCopySaysWhatOnlyTheBrowserBrings() {
        assertThat(SecretVariables.mentioned(person(), OAuth.leftAsWritten(person(), Set.of("client_secret"))))
                .contains("client_secret", OAuth.CODE, OAuth.VERIFIER);
        assertThat(OAuth.leftAsWritten(new Request(), Set.of("a"))).containsExactly("a");
    }

    @Test
    void hostileShapesInTheFileLoad() {
        for (String shape : new String[]{"[]", "\"x\"", "{\"address\":{\"a\":1},\"scope\":[1],\"browser\":\"no\"}", "null", "7"}) {
            var w = WorkspaceIO.fromJson("{\"version\":6,\"collections\":[{\"name\":\"c\",\"requests\":[{\"name\":\"r\",\"signsIn\":true,\"signIn\":"
                    + shape + "}]}]}");
            assertThat(w.collections.get(0).requests.get(0).signIn).isNotNull();
            WorkspaceIO.toJson(w);
        }
    }

    @Test
    void aVariableInsideAVariableStaysText() {
        Request r = person();
        r.signIn.clientId = "{{outer}}";
        OAuth.Checked c = OAuth.check(r, Map.of("outer", "{{client_secret}}"), Set.of("outer", "client_secret"), r.url);
        assertThat(c.ask().clientId()).isEqualTo("{{client_secret}}");
        Request sent = OAuth.asSent(r);
        assertThat(ApiClient.text(sent, Map.of("outer", "{{client_secret}}", "client_secret", "S3CRET")))
                .contains("client_id=%7B%7Bclient_secret%7D%7D&client_secret=S3CRET");
    }

    @Test
    void aPortThisUserMayNotTakeIsNotAnotherProgram() {
        OAuth.Brought got = OAuth.signIn(new OAuth.Ask("https://a.example/", "https://a.example/token", "me", "",
                "http://127.0.0.1:81/cb"), url -> false, Duration.ofSeconds(1));
        assertThat(got.refusal()).doesNotContain("another program");
    }

    @Test
    void aCancelWhileTheListenerStopsIsHeard() throws Exception {
        int deaf = 0;
        int with = 0;
        for (int i = 0; i < 300; i++) {
            Thread worker = Thread.currentThread();
            Thread[] canceller = new Thread[1];
            int spin = i * 2_000;
            OAuth.Brought got = signIn(Duration.ofSeconds(5), q -> {
                canceller[0] = Thread.currentThread();
                get(q.get("redirect_uri") + "?code=c&state=" + q.get("state"));
                java.util.concurrent.locks.LockSupport.parkNanos(spin);
                worker.interrupt();
            });
            boolean marked = Thread.interrupted();
            boolean late = false;
            while (canceller[0].isAlive()) {
                try {
                    canceller[0].join();
                } catch (InterruptedException heard) {
                    late = true;
                }
            }
            late |= Thread.interrupted();
            if (got != null) {
                with++;
                if (!marked && !late) {
                    deaf++;
                }
            }
        }
        assertThat(deaf).isZero();
    }
}
