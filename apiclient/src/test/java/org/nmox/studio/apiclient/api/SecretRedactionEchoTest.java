package org.nmox.studio.apiclient.api;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.File;
import java.net.InetSocketAddress;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.Base64;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Function;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.nmox.studio.apiclient.api.SecretRedaction.Disclosable;
import org.nmox.studio.apiclient.api.SecretRedaction.Withheld;
import org.nmox.studio.apiclient.api.SecretVariables.Op;
import org.nmox.studio.apiclient.api.SecretVariables.Resolved;
import org.nmox.studio.apiclient.api.SecretVariables.Snapshot;
import org.nmox.studio.apiclient.model.ApiModel.AuthType;
import org.nmox.studio.apiclient.model.ApiModel.Environment;
import org.nmox.studio.apiclient.model.ApiModel.Pair;
import org.nmox.studio.apiclient.model.ApiModel.Request;
import org.nmox.studio.core.util.PersonalState;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * What Explain would send, after a REAL send to a server that sends the
 * request back. A review found the first version of this redaction took
 * out the value as typed and as {@code URLEncoder} writes it, and nothing
 * else: a Basic credential came back as base64 and went to the AI service
 * whole. Each test here is one way a server can hand a secret back, and
 * each first proves the echo is real (the raw response holds the form)
 * before it asserts that the disclosed text does not.
 */
class SecretRedactionEchoTest {

    /** Long enough to search for; a slash, a space and an ampersand so every encoding differs. */
    private static final String VALUE = "s3cr3t/with space&more";

    private static HttpServer server;
    private static int port;

    @TempDir
    Path personal;
    @TempDir
    File dir;

    private boolean was;

    @BeforeAll
    static void serve() throws Exception {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        // every request header and the request line, as they arrived
        echo("/headers", "text/plain", ex -> {
            StringBuilder all = new StringBuilder(ex.getRequestMethod()).append(' ')
                    .append(ex.getRequestURI().getRawPath()).append('?')
                    .append(ex.getRequestURI().getRawQuery()).append('\n');
            ex.getRequestHeaders().forEach((name, values) -> all.append(name).append(": ")
                    .append(String.join(", ", values)).append('\n'));
            return all.toString();
        });
        // the body it was sent, in a JSON envelope
        echo("/body", "application/json", ex -> "{\"received\":" + body(ex) + "}");
        // the key header as a JSON string that escapes its slashes, the way PHP's json_encode does
        echo("/json-slash", "application/json", ex -> "{\"key\":\""
                + key(ex).replace("\\", "\\\\").replace("\"", "\\\"").replace("/", "\\/") + "\"}");
        // the query string with its percent escapes in lower case
        echo("/lower", "text/plain", ex -> "query=" + lowerEscapes(ex.getRequestURI().getRawQuery()));
        // the key re-encoded the RFC 3986 way: %20 for a space
        echo("/pct20", "text/plain", ex -> "key=" + URLEncoder.encode(key(ex), StandardCharsets.UTF_8)
                .replace("+", "%20"));
        echo("/b64", "text/plain", ex -> "key64=" + Base64.getEncoder()
                .encodeToString(key(ex).getBytes(StandardCharsets.UTF_8)));
        echo("/b64url", "text/plain", ex -> "key64=" + Base64.getUrlEncoder().withoutPadding()
                .encodeToString(key(ex).getBytes(StandardCharsets.UTF_8)));
        echo("/html", "text/html", ex -> "<p>You sent " + key(ex).replace("&", "&amp;")
                .replace("<", "&lt;").replace(">", "&gt;") + "</p>");
        echo("/binary", "application/octet-stream", SecretRedactionEchoTest::key);
        echo("/image", "image/png", SecretRedactionEchoTest::key);
        server.start();
        port = server.getAddress().getPort();
    }

    private static void echo(String path, String type, Function<HttpExchange, String> answer) {
        server.createContext(path, ex -> {
            byte[] body = answer.apply(ex).getBytes(StandardCharsets.UTF_8);
            ex.getResponseHeaders().set("Content-Type", type);
            ex.getResponseHeaders().set("X-Echo-Key", String.valueOf(ex.getRequestHeaders().getFirst("X-Api-Key")));
            ex.sendResponseHeaders(200, body.length);
            ex.getResponseBody().write(body);
            ex.close();
        });
    }

    private static String key(HttpExchange ex) {
        return String.valueOf(ex.getRequestHeaders().getFirst("X-Api-Key"));
    }

    private static String body(HttpExchange ex) {
        try {
            return new String(ex.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
        } catch (java.io.IOException e) {
            throw new java.io.UncheckedIOException(e);
        }
    }

    private static String lowerEscapes(String raw) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < raw.length(); i++) {
            char c = raw.charAt(i);
            if (c == '%' && i + 2 < raw.length()) {
                sb.append('%').append(raw.substring(i + 1, i + 3).toLowerCase(Locale.ROOT));
                i += 2;
            } else {
                sb.append(c);
            }
        }
        return sb.toString();
    }

    @AfterAll
    static void stop() {
        server.stop(0);
    }

    @BeforeEach
    void isolate() {
        was = MemoryKeyring.force();
        PersonalState.setBaseForTest(personal);
    }

    @AfterEach
    void restore() {
        PersonalState.setBaseForTest(null);
        MemoryKeyring.restore(was);
    }

    // ---- the fixture ----

    private Environment env(String name, String value) {
        Environment e = new Environment();
        e.name = "Local";
        e.variables.put("base_url", "http://127.0.0.1:" + port);
        e.secrets.add(name);
        StoredSecrets.written(dir, e.id, List.of(Op.save(name, value)));
        return e;
    }

    private static Request request(String method, String path) {
        Request r = new Request();
        r.method = method;
        r.url = "{{base_url}}" + path;
        return r;
    }

    /** What the server answered, and what Explain would be given of it. */
    private record Sent(ApiResponse raw, Disclosable disclosed, String prompt) {

        /** Everything that would leave the machine: the opening turn, which holds the headers and the body. */
        String leaving() {
            return prompt + "\n" + disclosed.response().headers() + "\n" + disclosed.response().body();
        }
    }

    private Sent send(Environment e, Request r) {
        Resolved resolved = SecretVariables.resolve(Snapshot.of(dir, e), r);
        assertThat(resolved.missing()).as("the fixture's secret has a value").isEmpty();
        ApiResponse raw = new ApiClient().send(r, resolved);
        assertThat(raw.status()).as("the send reached the echo: %s", raw.error()).isEqualTo(200);
        Disclosable disclosed = resolved.redaction(r).disclosable(raw);
        return new Sent(raw, disclosed, ResponseDisclosure.body(r.method, r.url, disclosed));
    }

    private static String base64(String text) {
        return Base64.getEncoder().encodeToString(text.getBytes(StandardCharsets.UTF_8));
    }

    // ---- one test per form ----

    @Test
    @DisplayName("Basic auth: the server echoes the Authorization header and Explain gets neither the base64 nor the value")
    void basicCredentialsEchoedAsBase64() {
        Environment e = env("api_key", "hunter2-hunter2");
        Request r = request("GET", "/headers");
        r.authType = AuthType.BASIC;
        r.authToken = "deploy:{{api_key}}";

        Sent sent = send(e, r);

        String wire = base64("deploy:hunter2-hunter2");
        assertThat(sent.raw().body()).as("the echo is real").contains("Basic " + wire);
        assertThat(sent.leaving()).doesNotContain(wire).doesNotContain("hunter2-hunter2")
                .doesNotContain(wire.substring(0, wire.length() - 2));
        assertThat(wire).as("this credential's base64 is padded: the padded token is one of the forms").endsWith("==");
        assertThat(sent.disclosed().response().body()).as("what was typed is put back, whole: no padding left behind")
                .contains("Basic deploy:{{api_key}}").doesNotContain("{{api_key}}=");
        assertThat(sent.disclosed().withheld()).isEqualTo(Withheld.NOTHING);
    }

    @Test
    @DisplayName("Basic auth whose base64 has one pad, and none: the same, for each length a credential can have")
    void basicCredentialsOfEveryPadding() {
        for (String value : new String[] {"hunter2-hunter2a", "hunter2-hunter2ab"}) {
            Environment e = env("api_key", value);
            Request r = request("GET", "/headers");
            r.authType = AuthType.BASIC;
            r.authToken = "deploy:{{api_key}}";

            Sent sent = send(e, r);

            String wire = base64("deploy:" + value);
            assertThat(sent.raw().body()).as("the echo is real").contains("Basic " + wire);
            assertThat(sent.leaving()).as(value).doesNotContain(wire).doesNotContain(value)
                    .doesNotContain(wire.replace("=", ""));
            assertThat(sent.disclosed().response().body()).as(value)
                    .contains("Basic deploy:{{api_key}}").doesNotContain("{{api_key}}=");
        }
    }

    @Test
    @DisplayName("a Bearer token with a trailing space goes out trimmed, and the trimmed echo is still taken out")
    void bearerTokenAsTrimmed() {
        // the keychain keeps what was typed; ApiClient trims the token onto the wire
        Environment e = env("token", "tok-abcdef-123456");
        Request r = request("GET", "/headers");
        r.authType = AuthType.BEARER;
        r.authToken = "{{token}}";
        Resolved resolved = new Resolved(Map.of("base_url", "http://127.0.0.1:" + port, "token", "tok-abcdef-123456 "),
                List.of(), Map.of("token", "tok-abcdef-123456 "));

        ApiResponse raw = new ApiClient().send(r, resolved);
        Disclosable disclosed = resolved.redaction(r).disclosable(raw);

        assertThat(raw.body()).as("the echo is real, and has no trailing space to match on")
                .contains("Bearer tok-abcdef-123456\n");
        assertThat(disclosed.response().body()).doesNotContain("tok-abcdef-123456").contains("Bearer {{token}}");
        assertThat(e.secrets).containsExactly("token");
    }

    @Test
    @DisplayName("JSON that escapes the slash (\\/): the value is still taken out")
    void jsonEscapedSlash() {
        Environment e = env("api_key", VALUE);
        Request r = request("GET", "/json-slash");
        r.headers.add(new Pair("X-Api-Key", "{{api_key}}"));

        Sent sent = send(e, r);

        assertThat(sent.raw().body()).as("the echo is real").contains("s3cr3t\\/with space&more");
        assertThat(sent.leaving()).doesNotContain("s3cr3t").contains("{\"key\":\"{{api_key}}\"}");
    }

    @Test
    @DisplayName("a query echoed with lower-case percent escapes (%2f): the value is still taken out")
    void lowerCasePercentEncoding() {
        Environment e = env("api_key", VALUE);
        Request r = request("GET", "/lower");
        r.params.add(new Pair("k", "{{api_key}}"));

        Sent sent = send(e, r);

        assertThat(sent.raw().body()).as("the echo is real").contains("k=s3cr3t%2fwith+space%26more");
        assertThat(sent.leaving()).doesNotContain("s3cr3t").contains("query=k={{api_key}}");
    }

    @Test
    @DisplayName("a space echoed as %20 rather than +: the value is still taken out")
    void percentTwentyForASpace() {
        Environment e = env("api_key", VALUE);
        Request r = request("GET", "/pct20");
        r.headers.add(new Pair("X-Api-Key", "{{api_key}}"));

        Sent sent = send(e, r);

        assertThat(sent.raw().body()).as("the echo is real").contains("s3cr3t%2Fwith%20space%26more");
        assertThat(sent.leaving()).doesNotContain("s3cr3t").contains("key={{api_key}}");
    }

    @Test
    @DisplayName("the value alone as base64 and as base64url: both are taken out")
    void base64OfTheValueAlone() {
        Environment e = env("api_key", VALUE);
        for (String path : new String[] {"/b64", "/b64url"}) {
            Request r = request("GET", path);
            r.headers.add(new Pair("X-Api-Key", "{{api_key}}"));

            Sent sent = send(e, r);

            String padded = base64(VALUE);
            String bare = padded.replace("=", "");
            assertThat(sent.raw().body()).as("the echo is real: %s", path).contains("key64=" + bare);
            assertThat(sent.leaving()).as(path).doesNotContain(bare).contains("key64={{api_key}}");
        }
    }

    @Test
    @DisplayName("an HTML page that prints the value with &amp;: the value is still taken out")
    void htmlEscaped() {
        Environment e = env("api_key", VALUE);
        Request r = request("GET", "/html");
        r.headers.add(new Pair("X-Api-Key", "{{api_key}}"));

        Sent sent = send(e, r);

        assertThat(sent.raw().body()).as("the echo is real").contains("s3cr3t/with space&amp;more");
        assertThat(sent.leaving()).doesNotContain("s3cr3t").contains("<p>You sent {{api_key}}</p>");
    }

    @Test
    @DisplayName("a response header that carries the value back is redacted too, and a body that held the secret reads as typed")
    void headersAndTheBodySent() {
        Environment e = env("api_key", VALUE);
        Request r = request("POST", "/body");
        r.headers.add(new Pair("X-Api-Key", "{{api_key}}"));
        r.body = "{\"password\": \"{{api_key}}\", \"user\": \"deploy\"}";

        Sent sent = send(e, r);

        assertThat(sent.raw().body()).as("the echo is real").contains("\"password\": \"" + VALUE + "\"");
        assertThat(sent.raw().headers().toString()).contains(VALUE);
        assertThat(sent.leaving()).doesNotContain("s3cr3t");
        assertThat(sent.disclosed().response().body()).contains("\"password\": \"{{api_key}}\"");
    }

    // ---- where redaction cannot be trusted ----

    @Test
    @DisplayName("a secret shorter than eight characters: Explain gets NO headers and NO body, and the dialog and the prompt say why")
    void aShortSecretWithholdsTheBody() {
        Environment e = env("pin", "a");
        Request r = request("GET", "/headers");
        r.headers.add(new Pair("X-Api-Key", "{{pin}}"));

        Sent sent = send(e, r);

        assertThat(sent.raw().body()).as("the echo is real").contains("X-api-key: a");
        assertThat(sent.disclosed().withheld()).isEqualTo(Withheld.SHORT_SECRET);
        assertThat(sent.disclosed().response().body()).as("not mangled: withheld").isEmpty();
        assertThat(sent.disclosed().response().headers()).isEmpty();
        assertThat(sent.disclosed().response().status()).as("the status is not a secret").isEqualTo(200);
        assertThat(sent.prompt()).doesNotContain("X-api-key").doesNotContain("Body:")
                .contains("[The response headers and body are withheld: the request used a secret variable"
                        + " shorter than 8 characters, which cannot be told from ordinary text and so cannot be"
                        + " removed from them.]")
                .endsWith("What does this response mean, and what should I check first?");
        assertThat(ResponseDisclosure.what(sent.disclosed().withheld())).isEqualTo(
                "the request's method and URL (query values masked) and the response status. NOT the headers"
                + " and NOT the body: this request used a secret variable shorter than 8 characters, which cannot"
                + " be told from ordinary text, so it could not be taken out of them");
    }

    @Test
    @DisplayName("seven characters is short and eight is not: the floor is where it says")
    void theFloorIsEight() {
        Request r = request("GET", "/headers");
        Resolved seven = new Resolved(Map.of(), List.of(), Map.of("k", "1234567"));
        Resolved eight = new Resolved(Map.of(), List.of(), Map.of("k", "12345678"));
        Resolved padded = new Resolved(Map.of(), List.of(), Map.of("k", "  1234567  "));
        assertThat(seven.redaction(r).hasShortSecret()).isTrue();
        assertThat(eight.redaction(r).hasShortSecret()).isFalse();
        assertThat(padded.redaction(r).hasShortSecret()).as("spaces do not make a secret long").isTrue();
        assertThat(SecretRedaction.MIN_LENGTH).isEqualTo(8);
    }

    @Test
    @DisplayName("a response that is not text: Explain gets NO headers and NO body, and the dialog and the prompt say why")
    void aResponseThatIsNotTextWithholdsTheBody() {
        Environment e = env("api_key", VALUE);
        for (String path : new String[] {"/binary", "/image"}) {
            Request r = request("GET", path);
            r.headers.add(new Pair("X-Api-Key", "{{api_key}}"));

            Sent sent = send(e, r);

            assertThat(sent.raw().body()).as("the echo is real: %s", path).contains(VALUE);
            assertThat(sent.disclosed().withheld()).as(path).isEqualTo(Withheld.NOT_TEXT);
            assertThat(sent.leaving()).as(path).doesNotContain("s3cr3t")
                    .contains("[The response headers and body are withheld: the request used a secret variable"
                            + " and the response is not text, so the secret cannot be searched for in it.]");
        }
        assertThat(ResponseDisclosure.what(Withheld.NOT_TEXT)).isEqualTo(
                "the request's method and URL (query values masked) and the response status. NOT the headers"
                + " and NOT the body: this request used a secret variable and the response is not text, so the"
                + " secret could not be searched for in it");
    }

    @Test
    @DisplayName("text or not: by the Content-Type, by a Content-Encoding, and by what a failed decode leaves behind")
    void whatCountsAsText() {
        assertThat(SecretRedaction.isText(response("application/json; charset=utf-8", null, "{}"))).isTrue();
        assertThat(SecretRedaction.isText(response("application/problem+json", null, "{}"))).isTrue();
        assertThat(SecretRedaction.isText(response("text/html", null, "<p>"))).isTrue();
        assertThat(SecretRedaction.isText(response(null, null, "plain words"))).isTrue();
        assertThat(SecretRedaction.isText(response("application/pdf", null, "%PDF-1.7"))).isFalse();
        assertThat(SecretRedaction.isText(response("text/plain", "gzip", "looks like text"))).isFalse();
        assertThat(SecretRedaction.isText(response("text/plain", "identity", "text"))).isTrue();
        assertThat(SecretRedaction.isText(response(null, null, "bad \uFFFD decode"))).isFalse();
        assertThat(SecretRedaction.isText(response(null, null, "nul \u0000 byte"))).isFalse();
        assertThat(SecretRedaction.isText(response("image/png", null, ""))).as("nothing to search").isTrue();
    }

    private static ApiResponse response(String type, String encoding, String body) {
        Map<String, List<String>> headers = new java.util.LinkedHashMap<>();
        if (type != null) {
            headers.put("content-type", List.of(type));
        }
        if (encoding != null) {
            headers.put("Content-Encoding", List.of(encoding));
        }
        return new ApiResponse(200, 1, body.length(), headers, body, null, false);
    }

    // ---- with no secret in play ----

    @Test
    @DisplayName("a send that used no secret discloses the response as it was: the same instance, nothing withheld")
    void noSecretNoChange() {
        Request r = request("GET", "/headers");
        Resolved plain = Resolved.plain(Map.of("base_url", "http://127.0.0.1:" + port));
        ApiResponse raw = new ApiClient().send(r, plain);

        Disclosable disclosed = plain.redaction(r).disclosable(raw);

        assertThat(disclosed.response()).isSameAs(raw);
        assertThat(disclosed.withheld()).isEqualTo(Withheld.NOTHING);
        assertThat(ResponseDisclosure.what(Withheld.NOTHING)).isEqualTo(ResponseDisclosure.what(null))
                .startsWith("the request's method and URL (query values masked), the response status, its headers");
    }

    // ---- the failure text and the log ----

    @Test
    @DisplayName("a failure text and a logged exception get {{name}} back for the value, in the forms a URL carries")
    void failureTextAndThrowable() {
        Request r = request("GET", "/x?k={{api_key}}");
        Resolved resolved = new Resolved(Map.of(), List.of(), Map.of("api_key", "p@ss word-9", "t", "abcdefgh"));
        SecretRedaction redaction = resolved.redaction(r);

        assertThat(redaction.text("Illegal character in query at index 31: https://x/?k=p@ss word-9&t=abcdefgh"))
                .isEqualTo("Illegal character in query at index 31: https://x/?k={{api_key}}&t={{t}}");
        assertThat(redaction.text("https://x/?k=p%40ss+word-9")).isEqualTo("https://x/?k={{api_key}}");
        assertThat(redaction.text(null)).isNull();
        assertThat(Resolved.plain(Map.of("a", "b")).redaction(r).text("a b")).isEqualTo("a b");

        ApiResponse failed = ApiResponse.failure(12, "bad URL https://x/p@ss word-9");
        assertThat(redaction.failure(failed).error()).isEqualTo("bad URL https://x/{{api_key}}");
        assertThat(redaction.failure(failed).millis()).isEqualTo(12);

        IllegalArgumentException thrown = new IllegalArgumentException("no: p@ss word-9",
                new RuntimeException("cause quoting p@ss word-9"));
        Throwable safe = redaction.throwable(thrown);
        assertThat(safe.getMessage()).contains("{{api_key}}").doesNotContain("p@ss");
        assertThat(safe.getCause()).as("a cause may quote the same text").isNull();
        assertThat(safe.getStackTrace()).isEqualTo(thrown.getStackTrace());
        assertThat(Resolved.plain(Map.of()).redaction(r).throwable(thrown)).isSameAs(thrown);
    }

    @Test
    @DisplayName("the longer value is taken out first, so one secret inside another leaves no tail")
    void longestFirst() {
        Resolved resolved = new Resolved(Map.of(), List.of(),
                Map.of("short", "abcdefgh", "long", "abcdefgh-and-more"));
        assertThat(resolved.redaction(null).text("x abcdefgh-and-more y")).isEqualTo("x {{long}} y");
    }

    @Test
    @DisplayName("a failure text that holds a short secret is withheld whole, not searched")
    void aShortSecretInAFailureText() {
        Resolved resolved = new Resolved(Map.of(), List.of(), Map.of("pin", "9"));
        SecretRedaction redaction = resolved.redaction(null);
        assertThat(redaction.text("connect timed out")).as("it does not hold the value").isEqualTo("connect timed out");
        assertThat(redaction.text("Illegal character at index 9")).doesNotContain("9").isNotBlank();
    }
}
