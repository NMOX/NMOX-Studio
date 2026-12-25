package org.nmox.studio.apiclient.api;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.nmox.studio.apiclient.model.ApiModel.Environment;
import org.nmox.studio.apiclient.model.ApiModel.Keep;
import org.nmox.studio.apiclient.model.ApiModel.Request;
import org.nmox.studio.apiclient.model.ApiModel.Workspace;

import static org.assertj.core.api.Assertions.assertThat;

/** What the one review of the session probed: cookies and kept values, below the window. */
class SessionReviewTest {

    private static List<String> names(CookieJar jar, String url) {
        return jar.forUrl(url).stream().map(e -> e.getKey() + "=" + e.getValue()).toList();
    }

    private static ApiResponse json(String body) {
        return new ApiResponse(200, 1, body.length(), Map.of(), body, null, false);
    }

    @Test
    @DisplayName("a cookie goes to nobody else, however the address is written")
    void wrongPlaces() {
        CookieJar jar = new CookieJar();
        jar.take("https://shop.test/a/login", List.of("host=1", "dom=1; Domain=shop.test; Path=/", "p=1; Path=/a"));
        for (String url : List.of("https://evilshop.test/", "https://shop.test.evil.test/a/", "https://test/",
                "https://shop.test@evil.test/a/", "https://evil.test/shop.test/a", "http://shop.test/a/x",
                "https://evil.test#@shop.test/a", "https://evil.test?@shop.test/a", "ftp://shop.test/a/")) {
            assertThat(names(jar, url)).as(url).isEmpty();
        }
        assertThat(names(jar, "https://SHOP.test.:8443/a/x")).containsExactly("host=1", "p=1", "dom=1");
        assertThat(names(jar, "https://x.shop.test/a/x")).containsExactly("dom=1");
        assertThat(names(jar, "https://shop.test/ab")).containsExactly("dom=1");
        CookieJar local = new CookieJar();
        local.take("http://localhost:3000/", List.of("l=1"));
        local.take("http://[::1]:3000/", List.of("six=1; Domain=[::1]"));
        local.take("http://127.0.0.1/", List.of("four=1; Domain=0.0.1", "ok=1; Domain=127.0.0.1"));
        assertThat(names(local, "http://127.0.0.1:3000/")).containsExactly("ok=1");
        assertThat(names(local, "http://[::1]/")).containsExactly("six=1");
        assertThat(names(local, "http://x.localhost/")).isEmpty();
        CookieJar wide = new CookieJar();
        wide.take("https://a.com./", List.of("x=1; Domain=com.", "y=1; Domain=.com", "z=1; Domain=..com", "w=1; Domain=com"));
        assertThat(names(wide, "https://b.com/")).isEmpty();
    }

    @Test
    @DisplayName("nothing a server writes ends the header line, or makes the JDK refuse the send")
    void injection() {
        CookieJar jar = new CookieJar();
        jar.take("http://h.test/", List.of("a=1\r\nX: y", "b=\u0000", "c=\u4e2d", "d=\u00e9 q", "e=\u0085", "f=x\ty", "g h=1", "i=\"q\""));
        String header = CookieJar.header(jar.forUrl("http://h.test/"));
        assertThat(header).doesNotContain("X: y").doesNotContain("\n").doesNotContain("\r");
        java.net.http.HttpRequest.newBuilder(java.net.URI.create("http://h.test/")).header("Cookie", header).build();
    }

    @Test
    @DisplayName("whoever answers in clear does not put a cookie in front of the encrypted one")
    void shadow() {
        CookieJar jar = new CookieJar();
        jar.take("https://h.test/", List.of("sid=good; Path=/"));
        jar.take("http://h.test/api/x", List.of("sid=evil; Path=/api"));
        assertThat(names(jar, "https://h.test/api/x")).containsExactly("sid=good");
    }

    @Test
    @DisplayName("the common Postman collection: a blank token variable, a login that sets it")
    void postmanLogin() {
        PostmanCodec.Imported got = PostmanCodec.parse("""
            {"info":{"name":"Shop","schema":"https://schema.getpostman.com/json/collection/v2.1.0/collection.json"},
             "variable":[{"key":"token","value":""}],
             "item":[{"name":"Login","request":{"method":"POST","url":"http://h.test/login"},
               "event":[{"listen":"test","script":{"exec":["pm.collectionVariables.set(\\"token\\", pm.response.json().token);"]}}]},
              {"name":"Me","request":{"method":"GET","url":"http://h.test/me",
               "header":[{"key":"X-Token","value":"{{token}}"}]}}]}""");
        Workspace w = new Workspace();
        org.nmox.studio.apiclient.model.ApiModel.Collection c = new org.nmox.studio.apiclient.model.ApiModel.Collection();
        c.requests.addAll(got.requests()); // what the window does first
        w.collections.add(c);
        ImportMerge.Outcome out = ImportMerge.variables(w, got.name(), got.variables(), got.secrets());
        Environment env = out.target();
        Request login = got.requests().get(0);
        KeptValues kept = new KeptValues();
        List<TestRunner.Result> said = kept.take(login, json("{\"token\":\"abcdefgh12\"}"), "http://h.test:80", "e",
                env == null ? Set.of() : new java.util.HashSet<>(env.secrets));
        assertThat(kept.of("e")).containsKey("token");
    }

    @Test
    @DisplayName("scripts that do not mean a plain path")
    void notTheSame() {
        Map<String, String> bad = new LinkedHashMap<>();
        for (String s : List.of(
                "pm.environment.set('n', pm.response.json().items.length);",
                "pm.test('ok', function () { pm.response.to.have.status(201); pm.environment.set('id', pm.response.json().id); });",
                "pm.environment.set('id', pm.response.json().id)\n[1].forEach(x => x)",
                "pm.environment.set('id', pm.response.json().id)\n(function(){})()",
                "pm.environment.set('id', pm.response.json().id, 'x');",
                "const j = pm.response.json(); pm.environment.set('id', j);",
                "const j = pm.response.json(); const j2 = j.data; pm.environment.set('id', j2.id);",
                "if (pm.response.code === 200) { pm.environment.set('id', pm.response.json().id); }",
                "pm.environment.set('id', pm.response.json().id)\ninstanceof Object")) {
            PostmanChecks.Result r = PostmanChecks.translate(s);
            if (!r.keeps().isEmpty()) {
                bad.put(s, r.keeps().get(0).name + " <- " + r.keeps().get(0).from);
            }
        }
        assertThat(bad).isEmpty();
    }

    @Test
    @DisplayName("values as JavaScript would write them; a $ key that is not there is not another key")
    void values() {
        KeptValues kept = new KeptValues();
        Request r = new Request();
        r.keeps.add(new Keep("one", "one", false));
        r.keeps.add(new Keep("big", "big", false));
        r.keeps.add(new Keep("sci", "sci", false));
        r.keeps.add(new Keep("dollar", "$id", false));
        r.keeps.add(new Keep("long", "long", false));
        kept.take(r, json("{\"one\":1.0,\"big\":12345678901234567890,\"sci\":1e21,\"id\":5,\"long\":9007199254740993}"),
                "http://h.test:80", "e", Set.of());
        assertThat(kept.of("e")).doesNotContainKey("dollar");
    }

    @Test
    @DisplayName("a large answer and many rows: Cancel ends it, and an answer that was cut says so")
    void large() throws Exception {
        StringBuilder b = new StringBuilder("{\"items\":[");
        while (b.length() < 8_000_000) {
            b.append("{\"id\":1,\"name\":\"abcdefgh\",\"n\":[1,2,3]},");
        }
        ApiResponse whole = json(b.append("{}]}").toString());
        Request r = new Request();
        for (int i = 0; i < 20; i++) {
            r.keeps.add(new Keep("v" + i, "missing." + i, false));
        }
        assertThat(new KeptValues().take(r, whole, "http://h.test:80", "e", Set.of())).hasSize(20);
        Thread.currentThread().interrupt();
        try {
            assertThat(new KeptValues().take(r, whole, "http://h.test:80", "e", Set.of())).as("cancelled").isEmpty();
        } finally {
            Thread.interrupted();
        }
        ApiResponse cut = new ApiResponse(200, 1, 8 << 20, Map.of(), "{\"token\":\"abcdefgh\",\"items\":[1,2", null, true);
        Request one = new Request();
        one.keeps.add(new Keep("token", "token", false));
        List<TestRunner.Result> said = new KeptValues().take(one, cut, "http://h.test:80", "e", Set.of());
        assertThat(String.valueOf(said)).contains("too long to keep whole");
    }

    @Test
    @DisplayName("a value in braces is text, not another variable")
    void onePass() {
        KeptValues kept = new KeptValues();
        Request r = new Request();
        r.keeps.add(new Keep("x", "x", false));
        kept.take(r, json("{\"x\":\"{{api_key}}\"}"), "http://h.test:80", "e", Set.of());
        Request next = new Request();
        next.method = "POST";
        next.url = "http://h.test/";
        next.body = "{{x}}";
        next.params.add(new org.nmox.studio.apiclient.model.ApiModel.Pair("q", "{{x}}"));
        Map<String, String> vars = new java.util.HashMap<>(Map.of("api_key", "SECRET", "x", kept.of("e").get("x").value()));
        assertThat(ApiClient.build(next, vars).uri().toString()).doesNotContain("SECRET");
    }

    @Test
    @DisplayName("a name cannot turn the question's line around")
    void bidiName() {
        KeptValues kept = new KeptValues();
        Request r = new Request();
        r.keeps.add(new Keep("id\u202emoc.live", "x", false));
        kept.take(r, json("{\"x\":\"abcdefgh\"}"), "https://bank.test:443", "e", Set.of());
        assertThat(kept.shown()).isEmpty();
    }

    @Test
    @DisplayName("a login over http that upgrades, and a chain: the origin is the last one's, each hop has its own cookies")
    void chain() throws Exception {
        com.sun.net.httpserver.HttpServer a = com.sun.net.httpserver.HttpServer.create(new java.net.InetSocketAddress("127.0.0.1", 0), 0);
        com.sun.net.httpserver.HttpServer b = com.sun.net.httpserver.HttpServer.create(new java.net.InetSocketAddress("127.0.0.1", 0), 0);
        List<String> seen = java.util.Collections.synchronizedList(new java.util.ArrayList<>());
        String there = "http://localhost:" + b.getAddress().getPort();
        a.createContext("/", ex -> {
            seen.add("a " + ex.getRequestURI() + " " + ex.getRequestHeaders().get("Cookie"));
            ex.getResponseHeaders().add("Set-Cookie", "a=1");
            ex.getResponseHeaders().add("Set-Cookie", "foreign=1; Domain=localhost");
            ex.getResponseHeaders().add("Location", ex.getRequestURI().getPath().equals("/1") ? "/2" : there + "/3");
            ex.sendResponseHeaders(302, -1);
            ex.close();
        });
        b.createContext("/", ex -> {
            seen.add("b " + ex.getRequestURI() + " " + ex.getRequestHeaders().get("Cookie"));
            ex.sendResponseHeaders(204, -1);
            ex.close();
        });
        a.start();
        b.start();
        try {
            Request r = new Request();
            r.url = "http://127.0.0.1:" + a.getAddress().getPort() + "/1";
            CookieJar jar = new CookieJar();
            ApiClient.Outcome out = new ApiClient().exchange(r, SecretVariables.Resolved.plain(Map.of()), jar);
            assertThat(out.origin()).isEqualTo(there);
            assertThat(seen.get(1)).contains("a=1").doesNotContain("foreign");
            assertThat(seen.get(2)).contains("null");
            out = new ApiClient().exchange(r, SecretVariables.Resolved.plain(Map.of()), jar);
            assertThat(seen.subList(3, 5)).allMatch(x -> x.contains("a=1"));
            assertThat(out.cookies().values()).as("one cookie, on two hops").hasSize(1);
        } finally {
            a.stop(0);
            b.stop(0);
        }
    }
}
