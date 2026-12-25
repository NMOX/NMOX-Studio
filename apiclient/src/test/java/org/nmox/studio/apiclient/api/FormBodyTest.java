package org.nmox.studio.apiclient.api;

import com.sun.net.httpserver.HttpServer;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.nmox.studio.apiclient.model.ApiModel;
import org.nmox.studio.apiclient.model.ApiModel.Pair;
import org.nmox.studio.apiclient.model.ApiModel.Part;
import org.nmox.studio.apiclient.model.ApiModel.Request;

import static org.assertj.core.api.Assertions.assertThat;

/** A form on a real wire: the bytes a server gets, and what never gets there. */
class FormBodyTest {

    private record Arrived(String method, String uri, String type, byte[] body) {

        String text() {
            return new String(body, StandardCharsets.ISO_8859_1);
        }
    }

    private HttpServer server;
    private HttpServer other;
    private final List<Arrived> seen = Collections.synchronizedList(new ArrayList<>());
    private final List<Arrived> otherSeen = Collections.synchronizedList(new ArrayList<>());

    @BeforeEach
    void serve() throws Exception {
        server = serve(seen);
        other = serve(otherSeen);
    }

    private HttpServer serve(List<Arrived> into) throws Exception {
        HttpServer s = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        s.createContext("/", ex -> {
            List<String> types = ex.getRequestHeaders().get("Content-Type");
            byte[] body = ex.getRequestBody().readAllBytes();
            String path = ex.getRequestURI().getPath();
            into.add(new Arrived(ex.getRequestMethod(), path, types == null ? null : String.join(" AND ", types), body));
            if (path.startsWith("/to")) {
                ex.getResponseHeaders().add("Location", path.startsWith("/to-other")
                        ? "http://127.0.0.1:" + other.getAddress().getPort() + "/landed" : "/landed");
                ex.sendResponseHeaders(path.endsWith("302") ? 302 : 307, -1);
            } else {
                ex.sendResponseHeaders(204, -1);
            }
            ex.close();
        });
        s.start();
        return s;
    }

    @AfterEach
    void stop() {
        server.stop(0);
        other.stop(0);
    }

    private Request form(String path, Part... parts) {
        Request r = new Request();
        r.name = "Upload";
        r.method = "POST";
        r.url = "http://127.0.0.1:" + server.getAddress().getPort() + path;
        r.sendsForm = true;
        r.form.addAll(List.of(parts));
        return r;
    }

    private static Part file(String name, String value, Path onDisk) {
        Part p = new Part(name, value, true);
        p.onDisk = onDisk;
        p.bytes = onDisk.toFile().length();
        return p;
    }

    @Test
    @DisplayName("texts and files arrive in their order, a file byte for byte, under a boundary the header names")
    void theWholeForm(@TempDir Path dir) throws Exception {
        byte[] bytes = new byte[300_000];
        new java.util.Random(7).nextBytes(bytes);
        Path photo = Files.write(dir.resolve("photo.png"), bytes);
        Part json = new Part("meta", "{\"a\":1}", false);
        json.type = "application/json";
        Part off = new Part("off", "no", false);
        off.enabled = false;
        Request r = form("/up", new Part("title", "{{who}} é", false), off, file("photo", "pics/photo.png", photo), json);
        r.headers.add(new Pair("content-type", "application/json")); // left from before it was a form
        r.body = "not sent";

        assertThat(new ApiClient().send(r, Map.of("who", "Ada")).status()).isEqualTo(204);

        Arrived got = seen.get(0);
        assertThat(got.type()).matches("multipart/form-data; boundary=nmox-[0-9a-f-]{36}");
        String b = got.type().substring(got.type().indexOf('=') + 1);
        String utf8 = new String("Ada é".getBytes(StandardCharsets.UTF_8), StandardCharsets.ISO_8859_1);
        assertThat(got.text()).isEqualTo("--" + b + "\r\nContent-Disposition: form-data; name=\"title\"\r\n\r\n" + utf8
                + "\r\n--" + b + "\r\nContent-Disposition: form-data; name=\"photo\"; filename=\"photo.png\"\r\n"
                + "Content-Type: image/png\r\n\r\n" + new String(bytes, StandardCharsets.ISO_8859_1)
                + "\r\n--" + b + "\r\nContent-Disposition: form-data; name=\"meta\"\r\nContent-Type: application/json"
                + "\r\n\r\n{\"a\":1}\r\n--" + b + "--\r\n");
    }

    @Test
    @DisplayName("a name with a quote or a line break cannot write a header of its own")
    void noHeaderFromAName() {
        Part p = new Part("a\"\r\nX-Evil: 1", "v", false);
        p.type = "text/plain\r\nX-Evil: 2";
        new ApiClient().send(form("/up", p), Map.of());
        assertThat(seen.get(0).text()).contains("name=\"a%22%0D%0AX-Evil: 1\"").doesNotContain("\r\nX-Evil");
    }

    @Test
    @DisplayName("a file nobody agreed to is not sent, and neither is the rest of the form")
    void aFileNotAttached(@TempDir Path dir) throws Exception {
        Path key = Files.writeString(dir.resolve("id_ed25519"), "PRIVATE");
        ApiResponse got = new ApiClient().send(form("/up", new Part("t", "v", false),
                new Part("photo", key.toString(), true)), Map.of());
        assertThat(got.reached()).isFalse();
        assertThat(seen).isEmpty();
    }

    @Test
    @DisplayName("a copy of a request does not carry the file it was agreed for")
    void aCopyHasNoFile(@TempDir Path dir) throws Exception {
        Request r = form("/up", file("f", "a", Files.writeString(dir.resolve("a"), "x")));
        assertThat(Request.snapshot(r).form.get(0).onDisk).isNull();
        assertThat(Request.snapshot(r).form.get(0).value).isEqualTo("a");
    }

    @Test
    @DisplayName("a GET sends no form; a form with no row to send is no body")
    void nothingToSend() {
        Request get = form("/up", new Part("t", "v", false));
        get.method = "GET";
        new ApiClient().send(get, Map.of());
        new ApiClient().send(form("/up", new Part("", "v", false)), Map.of());
        assertThat(seen).hasSize(2).allMatch(a -> a.body().length == 0 && a.type() == null);
    }

    @Test
    @DisplayName("a redirect: 307 on the same site gets the form again, 302 does not, and another site gets nothing")
    void redirects(@TempDir Path dir) throws Exception {
        Path f = Files.writeString(dir.resolve("a.txt"), "CONTENT");
        assertThat(new ApiClient().send(form("/to307", file("f", "a.txt", f)), Map.of()).status()).isEqualTo(204);
        assertThat(seen).hasSize(2).allMatch(a -> a.text().contains("CONTENT"));
        seen.clear();
        new ApiClient().send(form("/to302", file("f", "a.txt", f)), Map.of());
        assertThat(seen.get(1).method()).isEqualTo("GET");
        assertThat(seen.get(1).body()).isEmpty();
        assertThat(new ApiClient().send(form("/to-other307", file("f", "a.txt", f)), Map.of()).status()).isEqualTo(307);
        assertThat(otherSeen).isEmpty();
    }

    @Test
    @DisplayName("a request with a file in it has ten minutes, any other its thirty seconds")
    void time(@TempDir Path dir) throws Exception {
        Path f = Files.writeString(dir.resolve("a.txt"), "x");
        assertThat(ApiClient.build(form("/up", file("f", "a.txt", f)), Map.of()).timeout()).contains(ApiClient.UPLOAD);
        assertThat(ApiClient.build(form("/up", new Part("t", "v", false)), Map.of()).timeout())
                .contains(java.time.Duration.ofSeconds(30));
    }

    // ---- the file a team shares, and the other tools' files ----

    private static ApiModel.Workspace workspace(Request r) {
        ApiModel.Workspace w = new ApiModel.Workspace();
        ApiModel.Collection c = new ApiModel.Collection();
        c.name = "C";
        c.requests.add(r);
        w.collections.add(c);
        return w;
    }

    private static void same(Request r, Part... expected) {
        assertThat(r.sendsForm).isTrue();
        assertThat(r.form).usingRecursiveFieldByFieldElementComparator().containsExactly(expected);
    }

    private static Part typed(Part p, String type) {
        p.type = type;
        return p;
    }

    @Test
    @DisplayName("a workspace with a form is version 3 and comes back whole; one without a form is what it was")
    void theWorkspaceFile() {
        Part off = typed(new Part("o", "x", false), "text/plain");
        off.enabled = false;
        Request r = form("/up", new Part("t", "v", false), new Part("f", "a.png", true), off);
        r.body = "kept";
        String json = WorkspaceIO.toJson(workspace(r));
        assertThat(new org.json.JSONObject(json).getInt("version")).isEqualTo(3);
        Request back = WorkspaceIO.fromJson(json).collections.get(0).requests.get(0);
        same(back, new Part("t", "v", false), new Part("f", "a.png", true), off);
        assertThat(back.body).isEqualTo("kept");
        r.form.clear();
        r.sendsForm = false;
        assertThat(WorkspaceIO.toJson(workspace(r))).doesNotContain("form").doesNotContain("sendsForm");
        ApiModel.Workspace merged = WorkspaceIO.fromJson(json.replaceFirst("\"version\"\\s*:\\s*3", "\"version\": 1"));
        assertThat(merged.rewriteSecrets).as("a merge left the older number: it is written back").isTrue();
        assertThat(WorkspaceIO.fromJson("{\"version\":3,\"collections\":[{\"name\":\"C\",\"requests\":[{\"name\":\"R\","
                + "\"sendsForm\":true,\"form\":[1,null,\"x\",{\"name\":\"a\"}]}]}]}").collections.get(0).requests.get(0).form)
                .as("a hand or a merge can leave anything there").hasSize(1);
    }

    @Test
    @DisplayName("a curl form is read as curl reads it")
    void curl() {
        Request r = CurlCodec.parse("curl https://h/up -H 'Content-Type: multipart/form-data' -F 'a= 1 ' "
                + "-F 'photos=@x.png,\"b,c.png\";type=image/png' -F 'j=\"{\\\"k\\\":\\\"@;type=\\\"}\";type=application/json' "
                + "--form-string 'l=@not;type=a'").request();
        assertThat(r.method).isEqualTo("POST");
        assertThat(r.headers).isEmpty();
        same(r, new Part("a", "1", false), new Part("photos", "x.png", true),
                typed(new Part("photos", "b,c.png", true), "image/png"),
                typed(new Part("j", "{\"k\":\"@;type=\"}", false), "application/json"), new Part("l", "@not;type=a", false));
        assertThat(CurlCodec.parse("curl https://h -F 'f=@a.png;filename=b.png'").notes())
                .containsExactly("Ignored in the form: filename=b.png.");
    }

    @Test
    @DisplayName("curl's own grammar: each file with its type, a type with its parameters, a text up to its semicolon")
    void curlOptions() {
        CurlCodec.Imported in = CurlCodec.parse("curl https://h -F 'f=@a.jpg;type=image/png,b.jpg' "
                + "-F 'g=@a.jpg;type=image/png , b.jpg;type=image/gif' -F 't=one;two' -F 'u=x;type=text/plain; charset=utf-8;filename=z' "
                + "-F 'v=\"open' -F 'w=\"q\"dropped;type=a/b'");
        same(in.request(), typed(new Part("f", "a.jpg", true), "image/png"), new Part("f", "b.jpg", true),
                typed(new Part("g", "a.jpg", true), "image/png"), typed(new Part("g", "b.jpg", true), "image/gif"),
                new Part("t", "one", false), typed(new Part("u", "x", false), "text/plain; charset=utf-8"),
                new Part("v", "\"open", false), typed(new Part("w", "q", false), "a/b"));
        assertThat(in.notes()).containsExactly("Ignored in the form: two.", "Ignored in the form: filename=z.");
    }

    @Test
    @DisplayName("Copy curl leaves out a row curl would read as another one, and names it")
    void curlCannotHold() {
        Request r = form("/up", new Part("a=b", "x.png", true), new Part("c=d", "text", false), new Part("ok", "1", false),
                typed(new Part("e", "x.png", true), "image/png;filename=evil.sh"), typed(new Part("two", "x.png", true), "image/png,b"),
                typed(new Part("cs", "t", false), "text/plain; charset=utf-8"));
        assertThat(CurlCodec.leftOut(r, Map.of())).isEqualTo("a=b, c=d, e, two");
        same(CurlCodec.parse(CurlCodec.render(r, Map.of())).request(), new Part("ok", "1", false),
                typed(new Part("cs", "t", false), "text/plain; charset=utf-8"));
        assertThat(CurlCodec.leftOut(form("/up", new Part("{{n}}", "1", false)), Map.of("n", "a=b"))).isEqualTo("{{n}}");
        r.method = "GET";
        assertThat(CurlCodec.leftOut(r, Map.of())).isEmpty();
    }

    @Test
    @DisplayName("a .http form with something a row cannot hold stays the text it was")
    void httpFileKeepsWhatARowCannotHold() {
        String head = "POST http://h/u\nContent-Type: multipart/form-data; boundary=b\n\n--b\nContent-Disposition: form-data; name=\"f\"";
        for (String cannot : List.of("; filename=\"shown.jpg\"\n\n< ./raw.jpg", "\n\n< ./raw.jpg", "; filename=\"a.json\"\n\n<@ ./a.json",
                "\n\n<@latin1 ./a.json", "\nContent-Transfer-Encoding: base64\n\naGk=", "\nX-Part: keep\n\nv",
                "; filename=\"raw.jpg\"; filename*=UTF-8''other.jpg\n\n< ./raw.jpg")) {
            Request kept = HttpFileCodec.parse(head + cannot + "\n--b--\n").requests().get(0);
            assertThat(kept.sendsForm).as(cannot).isFalse();
            assertThat(kept.body).as(cannot).contains(cannot.strip().lines().reduce((x, y) -> y).orElseThrow());
        }
        assertThat(HttpFileCodec.parse(head + "\nContent-Transfer-Encoding: binary\nContent-Length: 1\n\nv\n--b--\n")
                .requests().get(0).sendsForm).isTrue();
    }

    @Test
    @org.junit.jupiter.api.condition.DisabledOnOs(org.junit.jupiter.api.condition.OS.WINDOWS)
    @DisplayName("what is read is the file agreed to: a link put in its place is not followed, and what is added to it since is not sent")
    void theFileItself(@TempDir Path dir) throws Exception {
        Path a = Files.writeString(dir.resolve("a.txt"), "agreed");
        Path key = Files.writeString(dir.resolve("key"), "SECRET-KEY");
        Request r = form("/up", new Part("f", a.toString(), true));
        assertThat(FormFiles.attach(r, null, FormFiles.find(r, null).files())).isNull();
        Files.writeString(a, "agreed and more");
        new ApiClient().send(r, Map.of());
        assertThat(new String(seen.get(0).body(), java.nio.charset.StandardCharsets.UTF_8)).contains("\r\n\r\nagreed\r\n");
        seen.clear();
        Files.delete(a);
        Files.createSymbolicLink(a, key);
        assertThat(new ApiClient().send(r, Map.of()).reached()).isFalse();
        assertThat(seen).allSatisfy(got -> assertThat(new String(got.body(), java.nio.charset.StandardCharsets.UTF_8))
                .doesNotContain("SECRET-KEY"));
    }

    @Test
    @DisplayName("Copy curl, read back, is the same form")
    void curlThereAndBack() {
        Part[] parts = {new Part("t", "it's \"q\"; @x\nline", false), typed(new Part("j", "a;b\"c\\", false), "text/x"),
            typed(new Part("f", "/tmp/a,b\"; c.png", true), "image/png"), new Part("g", "/tmp/x", true)};
        Request r = form("/up", parts);
        r.headers.add(new Pair("Content-Type", "x/y"));
        String curl = CurlCodec.render(r, Map.of());
        assertThat(curl).doesNotContain("x/y");
        same(CurlCodec.parse(curl).request(), parts);
        assertThat(FormFiles.absolute(form("/up", new Part("f", "a/b.png", true)), new java.io.File("/w")).form.get(0).value
                .replace('\\', '/')).endsWith("/w/a/b.png");
    }

    @Test
    @DisplayName("Copy fetch builds the form and leaves the type to the browser")
    void fetch() {
        Request r = form("/up", new Part("t", "v", false), new Part("f", "a/b.png", true), typed(new Part("j", "{}", false), "application/json"));
        r.headers.add(new Pair("Content-Type", "x/y"));
        assertThat(FetchCodec.render(r, Map.of())).startsWith("""
                const form = new FormData();
                form.append("t", "v");
                form.append("f", fileInput.files[0]); // b.png
                form.append("j", new Blob(["{}"], { type: "application/json" }));

                const response = await fetch(""").contains("  body: form,\n").doesNotContain("x/y").doesNotContain("headers");
    }

    @Test
    @DisplayName("a .http file: out and in again is the same form, and one it cannot hold is said, not bent")
    void httpFile() {
        Part[] parts = {new Part("t\"x", "two\nlines", false), new Part("e", "", false),
            typed(new Part("f", "./pics/a b.png", true), "image/png")};
        ApiModel.Collection c = new ApiModel.Collection();
        c.name = "C";
        Request r = form("/up", parts);
        c.requests.add(r);
        String http = HttpFileCodec.render(c);
        assertThat(http).contains("Content-Type: multipart/form-data; boundary=").contains("< ./pics/a b.png\n");
        Request back = HttpFileCodec.parse(http).requests().get(0);
        same(back, parts);
        assertThat(back.headers).isEmpty();
        assertThat(HttpFileCodec.parse(http.replace("\n", "\r\n")).requests().get(0).form).hasSize(3);
        for (String cannot : List.of("### x", "a\n### x", "< /etc/passwd", "a\n--NmoxFormBoundary\nb", "a\r\nb")) {
            r.form.clear();
            r.form.add(new Part("t", cannot, false));
            String said = HttpFileCodec.render(c);
            assertThat(said).as(cannot).contains("# Body not exported").doesNotContain("form-data");
        }
        // a part with its file's content written out has no row that could hold it: the text stays as it is
        Request literal = HttpFileCodec.parse("POST http://h/u\nContent-Type: multipart/form-data; boundary=b\n\n--b\n"
                + "Content-Disposition: form-data; name=\"f\"; filename=\"a.txt\"\n\nhello\n--b--\n").requests().get(0);
        assertThat(literal.sendsForm).isFalse();
        assertThat(literal.body).contains("hello");
        assertThat(literal.headers).hasSize(1);
    }

    @Test
    @DisplayName("a browser recording: from its rows or from its text, a file is its name, and that is said")
    void har() {
        String entry = "{\"log\":{\"entries\":[{\"request\":{\"method\":\"POST\",\"url\":\"https://x/u\",\"headers\":[],"
                + "\"postData\":{\"mimeType\":\"multipart/form-data; boundary=b\",%s}},\"response\":{}}]}}";
        var rows = HarCodec.parse(entry.formatted("\"params\":[{\"name\":\"t\",\"value\":\"< v\"},"
                + "{\"name\":\"f\",\"value\":\"(binary)\",\"fileName\":\"a.png\",\"contentType\":\"image/png\"}]"));
        same(rows.requests().get(0), new Part("t", "< v", false), typed(new Part("f", "a.png", true), "image/png"));
        assertThat(rows.notes()).containsExactly("POST https://x/u: a recording has a file's name and not where it is."
                + " Choose the file on the Body tab.");
        var text = HarCodec.parse(entry.formatted("\"text\":\"--b\\r\\nContent-Disposition: form-data; name=\\\"t\\\"\\r\\n\\r\\n< v"
                + "\\r\\n--b\\r\\nContent-Disposition: form-data; name=\\\"f\\\"; filename=\\\"a.png\\\"\\r\\n"
                + "Content-Type: image/png\\r\\n\\r\\n\\r\\n--b--\\r\\n\""));
        same(text.requests().get(0), new Part("t", "< v", false), typed(new Part("f", "a.png", true), "image/png"));
    }

    @Test
    @DisplayName("Postman's and Insomnia's forms: several files under one key, a row switched off, a file not chosen")
    void postmanAndInsomnia() {
        Request p = PostmanCodec.parse("{\"info\":{\"name\":\"C\",\"schema\":\"https://schema.getpostman.com/json/collection/v2.1.0/"
                + "collection.json\"},\"item\":[{\"name\":\"R\",\"request\":{\"method\":\"POST\",\"url\":\"https://x/u\","
                + "\"body\":{\"mode\":\"formdata\",\"formdata\":[{\"key\":\"t\",\"value\":\"{{v}}\",\"type\":\"text\",\"disabled\":true},"
                + "{\"key\":\"f\",\"type\":\"file\",\"src\":[\"/a\",\"/b\"]},{\"key\":\"g\",\"type\":\"file\",\"src\":null},"
                + "{\"key\":\"h\",\"type\":\"file\",\"src\":[]},{\"key\":\"j\",\"value\":\"{}\",\"contentType\":\"application/json\"}]}}}]}")
                .requests().get(0);
        Part off = new Part("t", "{{v}}", false);
        off.enabled = false;
        same(p, off, new Part("f", "/a", true), new Part("f", "/b", true), new Part("g", "", true), new Part("h", "", true),
                typed(new Part("j", "{}", false), "application/json"));
        Request i = InsomniaCodec.parse("{\"_type\":\"export\",\"__export_format\":4,\"resources\":[{\"_type\":\"request\",\"_id\":\"r\","
                + "\"name\":\"R\",\"method\":\"POST\",\"url\":\"https://x/u\",\"headers\":[{\"name\":\"Content-Type\",\"value\":"
                + "\"multipart/form-data\"}],\"body\":{\"mimeType\":\"multipart/form-data\",\"params\":[{\"name\":\"t\",\"value\":"
                + "\"{{ _.v }}\",\"disabled\":true},{\"name\":\"f\",\"type\":\"file\",\"fileName\":\"/a\"}]}}]}").requests().get(0);
        same(i, off, new Part("f", "/a", true));
        assertThat(i.headers).isEmpty();
    }
}
