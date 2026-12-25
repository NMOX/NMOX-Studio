package org.nmox.studio.apiclient.api;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.nmox.studio.apiclient.api.SecretVariables.Resolved;
import org.nmox.studio.apiclient.model.ApiModel.Pair;
import org.nmox.studio.apiclient.model.ApiModel.Request;

import static org.assertj.core.api.Assertions.assertThat;

/** Which cookie goes where: RFC 6265, and the places this jar is stricter than it. */
class CookieJarTest {

    private long now = 1_800_000_000_000L;
    private final CookieJar jar = new CookieJar(() -> now);

    private void set(String url, String... lines) {
        jar.take(url, List.of(lines));
    }

    private String at(String url) {
        return CookieJar.header(jar.forUrl(url));
    }

    @Test
    @DisplayName("a cookie goes back to the host that set it, on any port, and to no other")
    void host() {
        set("http://localhost:3000/login", "sid=abc; HttpOnly");
        assertThat(at("http://localhost:3000/")).isEqualTo("sid=abc");
        assertThat(at("http://LOCALHOST:8080/x")).isEqualTo("sid=abc");
        assertThat(at("http://127.0.0.1:3000/")).isEmpty();
        assertThat(at("http://api.localhost:3000/")).as("no Domain: not the subdomains").isEmpty();
    }

    @Test
    @DisplayName("a Domain covers its subdomains, is taken only from a host inside it, and never from one label or a numeric address")
    void domain() {
        set("https://api.example.com/", "a=1; Domain=.example.com");
        assertThat(at("https://www.example.com/")).isEqualTo("a=1");
        assertThat(at("https://example.com/")).isEqualTo("a=1");
        assertThat(at("https://notexample.com/")).isEmpty();
        set("https://evil.test/", "b=1; Domain=example.com", "c=1; Domain=test", "d=1; Domain=api.evil.test");
        set("https://10.0.0.1/", "e=1; Domain=0.0.1");
        assertThat(jar.shown()).extracting(CookieJar.Shown::name).containsExactly("a");
        set("https://localhost/", "f=1; Domain=localhost");
        assertThat(at("https://localhost/")).isEqualTo("f=1");
        assertThat(at("https://sub.localhost/")).isEmpty();
    }

    @Test
    @DisplayName("a path covers what is under it and not a longer name; without one it is the folder of the request")
    void path() {
        set("http://h.test/shop/login", "deep=1", "root=2; Path=/", "own=3; Path=/shop/cart", "odd=4; Path=shop");
        assertThat(at("http://h.test/shop/cart/1")).isEqualTo("own=3; deep=1; odd=4; root=2");
        assertThat(at("http://h.test/shop")).isEqualTo("deep=1; odd=4; root=2");
        assertThat(at("http://h.test/shopping")).isEqualTo("root=2");
        assertThat(at("http://h.test")).isEqualTo("root=2");
    }

    @Test
    @DisplayName("what came over https is not sent in clear, except to this machine; Secure over http is taken from this machine only")
    void secure() {
        set("https://h.test/", "plain=1");
        assertThat(at("http://h.test/")).isEmpty();
        assertThat(at("https://h.test/")).isEqualTo("plain=1");
        set("http://h.test/", "plain=taken", "s=1; Secure");
        assertThat(at("https://h.test/")).as("an answer in clear does not replace it").isEqualTo("plain=1");
        set("http://localhost:3000/", "dev=1; Secure");
        assertThat(at("http://localhost:3000/")).isEqualTo("dev=1");
        set("http://127.0.0.1/", "dev=2; Secure");
        assertThat(at("http://127.0.0.1/")).isEqualTo("dev=2");
        set("http://127.0.0.1.evil.test/", "dev=3; Secure");
        assertThat(at("http://127.0.0.1.evil.test/")).isEmpty();
    }

    @Test
    @DisplayName("a __Host- or __Secure- name is kept only with the attributes it promises")
    void prefixes() {
        set("https://a.h.test/x/y", "__Secure-a=1", "__Host-b=1; Secure", "__Host-c=1; Secure; Path=/; Domain=h.test",
                "__Host-d=1; Secure; Path=/", "__Secure-e=1; Secure");
        assertThat(jar.shown()).extracting(CookieJar.Shown::name).containsExactly("__Host-d", "__Secure-e");
    }

    @Test
    @DisplayName("a cookie ends when it says, Max-Age before Expires; an end in the past signs out")
    void ends() {
        set("http://h.test/", "a=1; Max-Age=60; Expires=Thu, 01 Jan 1970 00:00:00 GMT", "b=1",
                "c=1; Max-Age=999999999999999999", "d=1; Expires=whenever", "e=1; Max-Age=soon");
        assertThat(at("http://h.test/")).isEqualTo("a=1; b=1; c=1; d=1; e=1");
        now += 60_000;
        assertThat(at("http://h.test/")).isEqualTo("b=1; c=1; d=1; e=1");
        now += 400L * 86_400_000;
        assertThat(at("http://h.test/")).as("none outlives 400 days").isEqualTo("b=1; d=1; e=1");
        set("http://h.test/", "b=; Expires=Thu, 01 Jan 1970 00:00:00 GMT", "d=x; Max-Age=0", "e=x; Max-Age=-1");
        assertThat(jar.shown()).isEmpty();
    }

    @Test
    @DisplayName("a date is read however a server writes it")
    void dates() {
        long want = java.time.Instant.parse("2027-10-21T07:28:00Z").toEpochMilli();
        for (String text : List.of("Thu, 21 Oct 2027 07:28:00 GMT", "Thursday, 21-Oct-27 07:28:00 GMT",
                "Thu Oct 21 07:28:00 2027", "Thu, 21-October-2027 7:28:0 GMT")) {
            assertThat(CookieJar.date(text)).as(text).isEqualTo(want);
        }
        assertThat(CookieJar.date("Sun, 06 Nov 94 08:49:37 GMT")).isEqualTo(784111777000L);
        for (String text : List.of("", "tomorrow", "21 Oct 2027", "31 Feb 2027 00:00:00", "21 Oct 2027 25:00:00")) {
            assertThat(CookieJar.date(text)).as(text).isNull();
        }
    }

    @Test
    @DisplayName("the newest value stands in the old one's place; one host keeps fifty, and a line that would break a header is not kept")
    void bounds() {
        set("http://h.test/", "a=1", "b=1", "a=2");
        assertThat(at("http://h.test/")).isEqualTo("a=2; b=1");
        set("http://h.test/", "", "novalue", "=x", "n\u0001m=1", "v=a\r\nX-Evil: 1", "big=" + "x".repeat(4096));
        assertThat(jar.shown()).hasSize(2);
        for (int i = 0; i < 60; i++) {
            set("http://h.test/", "k" + i + "=1");
        }
        set("http://other.test/", "o=1");
        assertThat(jar.shown()).hasSize(CookieJar.MAX_PER_HOST + 1);
        assertThat(at("http://h.test/")).startsWith("k10=1").endsWith("k59=1");
        for (int i = 0; i < 1100; i++) {
            set("http://h" + i + ".test/", "k=1");
        }
        assertThat(jar.shown()).hasSize(CookieJar.MAX_ALL);
    }

    @Test
    @DisplayName("neither the list nor what a send carried has a value in its text")
    void noValueInText() {
        set("http://h.test/", "sid=MARKER-value");
        assertThat(jar.shown().toString()).contains("sid").doesNotContain("MARKER");
        assertThat(new CookieJar.Sent(List.of("MARKER-value")).toString()).doesNotContain("MARKER");
        jar.remove(jar.shown().get(0));
        assertThat(jar.shown()).isEmpty();
    }

    // ---- over real sockets ----

    private static void answer(HttpExchange ex, int status, String body) throws IOException {
        byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
        ex.sendResponseHeaders(status, bytes.length == 0 ? -1 : bytes.length);
        ex.getResponseBody().write(bytes);
        ex.close();
    }

    private static Request request(String method, String url) {
        Request r = new Request();
        r.method = method;
        r.url = url;
        return r;
    }

    @Test
    @DisplayName("a login that answers with a redirect arrives logged in; another host gets its own cookies and never these")
    void login() throws Exception {
        List<String> heard = Collections.synchronizedList(new ArrayList<>());
        HttpServer s = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        int port = s.getAddress().getPort();
        s.createContext("/", ex -> {
            heard.add(ex.getRequestURI() + " " + ex.getRequestHeaders().get("Cookie"));
            switch (ex.getRequestURI().getPath()) {
                case "/login" -> {
                    ex.getResponseHeaders().add("Set-Cookie", "sid=SESSION-4711; Path=/; HttpOnly");
                    ex.getResponseHeaders().add("Set-Cookie", "theme=1; Path=/");
                    ex.getResponseHeaders().add("Location", "/home");
                    answer(ex, 302, "");
                }
                case "/away" -> {
                    ex.getResponseHeaders().add("Location", "http://localhost:" + port + "/landed");
                    answer(ex, 302, "");
                }
                default -> answer(ex, 200, "you are " + ex.getRequestHeaders().getFirst("Cookie"));
            }
        });
        s.start();
        try {
            String base = "http://127.0.0.1:" + port;
            CookieJar real = new CookieJar();
            Resolved none = Resolved.plain(Map.of());
            ApiClient.Outcome in = new ApiClient().exchange(request("POST", base + "/login"), none, real);
            assertThat(heard).containsExactly("/login null", "/home [sid=SESSION-4711; theme=1]");
            assertThat(in.response().body()).as("on screen it is the server's own answer").contains("SESSION-4711");
            assertThat(in.cookies().values()).containsExactly("SESSION-4711", "1");

            // what may leave the machine: nothing by default, and the preview has no session in it
            SecretRedaction.Disclosable out = none.redaction(request("GET", base), in.cookies()).disclosable(in.response());
            assertThat(out.withheld()).isEqualTo(SecretRedaction.Withheld.BY_DEFAULT);
            assertThat(out.response().body()).isEqualTo("you are sid=[a cookie]; theme=1");
            assertThat(none.redaction(request("GET", base)).disclosable(in.response()).withheld())
                    .as("without a cookie, as ever").isEqualTo(SecretRedaction.Withheld.NOTHING);

            heard.clear();
            ApiClient.Outcome away = new ApiClient().exchange(request("GET", base + "/away"), none, real);
            assertThat(away.hops()).isEqualTo(1);
            assertThat(heard).containsExactly("/away [sid=SESSION-4711; theme=1]", "/landed null");

            heard.clear();
            Request own = request("GET", base + "/me");
            own.headers.add(new Pair("cookie", "mine=1"));
            assertThat(new ApiClient().exchange(own, none, real).cookies().values()).isEmpty();
            own.headers.get(0).enabled = false;
            new ApiClient().exchange(own, none, real);
            new ApiClient().exchange(own, none, null);
            assertThat(heard).containsExactly("/me [mine=1]", "/me [sid=SESSION-4711; theme=1]", "/me null");
        } finally {
            s.stop(0);
        }
    }
}
