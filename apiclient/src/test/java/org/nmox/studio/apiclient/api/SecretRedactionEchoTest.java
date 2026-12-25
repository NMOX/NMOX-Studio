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
        // ---- what an HONEST server does with a request (the second review's probes) ----
        // the query, decoded the way every framework hands it to a handler: + is a space, %2F a slash
        echo("/decoded", "text/plain", ex -> java.net.URLDecoder.decode(
                ex.getRequestURI().getRawQuery(), StandardCharsets.UTF_8));
        // a form body, decoded the same way
        echo("/form", "text/plain", ex -> java.net.URLDecoder.decode(body(ex), StandardCharsets.UTF_8));
        // System.Text.Json and Gson: + and = leave as \u002B and \u003d
        echo("/json-unicode", "application/json", ex -> "{\"key\":\""
                + key(ex).replace("+", "\\u002B").replace("=", "\\u003d") + "\"}");
        // an ASCII-only JSON writer: Jackson's hex is upper case, Python's lower
        echo("/json-ascii-upper", "application/json", ex -> "{\"key\":\"" + asciiJson(body(ex), true) + "\"}");
        echo("/json-ascii-lower", "application/json", ex -> "{\"key\":\"" + asciiJson(body(ex), false) + "\"}");
        // a template that writes numeric entities, decimal and hex (in both hex cases)
        echo("/html-decimal", "text/html", ex -> "<p>" + key(ex).replace("+", "&#43;").replace("/", "&#47;")
                .replace("=", "&#61;") + "</p>");
        echo("/html-hex", "text/html", ex -> "<p>" + key(ex).replace("+", "&#x2B;").replace("/", "&#x2f;")
                .replaceFirst("=", "&#x3D;").replace("=", "&#x3d;") + "</p>");
        // a value with spaces, written back the form way
        echo("/plus", "text/plain", ex -> "key=" + key(ex).replace(' ', '+'));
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

    /** Every character above 0x7e as a JSON unicode escape, hex in the asked case. */
    private static String asciiJson(String text, boolean upper) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            sb.append(c <= 0x7e ? String.valueOf(c) : String.format(upper ? "\\u%04X" : "\\u%04x", (int) c));
        }
        return sb.toString();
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
        assertThat(sent.disclosed().withheld()).as("it may be included, once read").isEqualTo(Withheld.BY_DEFAULT);
        assertThat(sent.prompt()).as("and by default none of it goes at all")
                .doesNotContain("Basic").doesNotContain("deploy").doesNotContain("Body:");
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
                .contains("Status: 200\n")
                .contains("[The response header values and the body are not included: the request used a secret,"
                        + " and a server can send a secret back in a form that cannot be recognised.]")
                .endsWith("What does this response mean, and what should I check first?");
        assertThat(sent.disclosed().withheld().mayInclude()).as("and there is nothing the person could be shown").isFalse();
        assertThat(ResponseDisclosure.included(r.method, r.url, sent.disclosed())).isNull();
        assertThat(ResponseDisclosure.what(sent.disclosed().withheld())).isEqualTo(SECRET_USED);
    }

    /** The consent line for every response to a request that sent a secret. */
    private static final String SECRET_USED = "the request's method and URL as written (variables not filled in,"
            + " query values masked), the response status, and which of the usual response headers are present"
            + " (their names, and a count of any others). NOT header values and NOT the body: this request sent a"
            + " secret, and a server can send a secret back in a form that cannot be recognised";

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
                    .contains("[The response header values and the body are not included:");
            assertThat(sent.disclosed().response().body()).as(path).isEmpty();
            assertThat(ResponseDisclosure.included(r.method, r.url, sent.disclosed())).as(path).isNull();
        }
        assertThat(ResponseDisclosure.what(Withheld.NOT_TEXT)).isEqualTo(SECRET_USED);
    }

    // ---- what goes by default, whatever the search would have found ----

    @Test
    @DisplayName("by default a response to a request that used a secret goes as its status and header NAMES: no value, no body")
    void byDefaultNoHeaderValueAndNoBodyLeave() {
        Environment e = env("api_key", VALUE);
        Request r = request("POST", "/body");
        r.headers.add(new Pair("X-Api-Key", "{{api_key}}"));
        r.body = "{\"note\": \"nothing secret in here at all\"}";

        Sent sent = send(e, r);

        assertThat(sent.disclosed().withheld()).isEqualTo(Withheld.BY_DEFAULT);
        assertThat(sent.prompt()).isEqualTo("An HTTP response I need explained.\n\n"
                + "Request: POST {{base_url}}/body\n"
                + "Status: 200\n"
                + "Response header names: Content-Length, Content-Type, Date (and 1 other header)\n"
                + "[The response header values and the body are not included: the request used a secret, and a"
                + " server can send a secret back in a form that cannot be recognised.]\n\n"
                + "What does this response mean, and what should I check first?");
        assertThat(sorted(sent.raw().headers().keySet())).as("the one that is counted and not named: the server's own")
                .containsExactly("content-length", "content-type", "date", "x-echo-key");
        assertThat(sent.disclosed().headerNames()).containsExactlyInAnyOrder("Content-Length", "Content-Type", "Date");
        assertThat(sent.disclosed().otherHeaders()).isEqualTo(1);
        assertThat(sent.prompt()).as("not even the part of the body that held no secret")
                .doesNotContain("nothing secret").doesNotContain("application/json").doesNotContain("127.0.0.1")
                .doesNotContainIgnoringCase("x-echo-key");
        assertThat(ResponseDisclosure.what(Withheld.BY_DEFAULT)).isEqualTo(SECRET_USED);
        // the other choice: the redacted response, for the person to read first
        assertThat(ResponseDisclosure.included(r.method, r.url, sent.disclosed()))
                .contains("Body:\n{\"received\":{\"note\": \"nothing secret in here at all\"}}")
                .doesNotContain("s3cr3t");
        assertThat(ResponseDisclosure.whatIncluded()).isEqualTo(
                "the request's method and URL as written (query values masked), the response status, its headers"
                + " with credentials removed, and up to 4000 characters of the response body, as shown to you"
                + " before sending, with the forms of this request's secrets that can be recognised taken out");
    }

    // ---- W-G: a header's NAME is the server's to choose ----

    @Test
    @DisplayName("W-G: header names a server chooses (x-hex-<the secret in hex>, x-seen-<the secret lower-cased>, any other) are counted, never passed on")
    void aHeaderNameTheServerChoosesIsNeverPassedOn() {
        String key = "MARKER-51c7e0aa-Names";
        Environment e = env("api_key", key);
        String hex = java.util.HexFormat.of().formatHex(key.getBytes(StandardCharsets.UTF_8));
        String reversed = new StringBuilder(key).reverse().toString();
        server.createContext("/names", ex -> {
            // the review's two, and one no search recognises at all: the key backwards
            ex.getResponseHeaders().set("X-Hex-" + hex, "1");
            ex.getResponseHeaders().set("X-Seen-" + key.toLowerCase(java.util.Locale.ROOT), "1");
            ex.getResponseHeaders().set("X-R-" + reversed, "1");
            ex.getResponseHeaders().set("X-Request-Id", "abc");
            ex.getResponseHeaders().set("Content-Type", "application/json");
            ex.getResponseHeaders().set("ETag", "\"v1\"");
            byte[] body = "{}".getBytes(StandardCharsets.UTF_8);
            ex.sendResponseHeaders(200, body.length);
            ex.getResponseBody().write(body);
            ex.close();
        });
        try {
            Request r = request("GET", "/names");
            r.headers.add(new Pair("X-Api-Key", "{{api_key}}"));

            Sent sent = send(e, r);

            assertThat(sent.raw().headers().keySet().toString()).as("the echo is real: the names hold the key")
                    .containsIgnoringCase("x-hex-" + hex).containsIgnoringCase("x-seen-" + key)
                    .containsIgnoringCase("x-r-" + reversed);
            assertThat(sent.disclosed().withheld()).isEqualTo(Withheld.BY_DEFAULT);
            assertThat(sent.prompt()).as("what goes by default").contains(
                    "Response header names: Content-Length, Content-Type, Date, ETag, X-Request-Id"
                    + " (and 3 other headers)\n")
                    .doesNotContainIgnoringCase(hex).doesNotContainIgnoringCase(key)
                    .doesNotContainIgnoringCase(reversed).doesNotContainIgnoringCase("x-hex")
                    .doesNotContainIgnoringCase("x-seen").doesNotContainIgnoringCase("x-r-");
            assertThat(sent.disclosed().headerNames()).as("each in THIS build's spelling, not the server's")
                    .containsExactlyInAnyOrder("Content-Length", "Content-Type", "Date", "ETag", "X-Request-Id");
            assertThat(sent.disclosed().otherHeaders()).isEqualTo(3);
        } finally {
            server.removeContext("/names");
        }
    }

    @Test
    @DisplayName("the usual response headers are a fixed list: a name is passed on only when it IS one, whatever its case, and one other header is counted in the singular")
    void onlyNamesOnTheListArePassedOn() {
        assertThat(SecretRedaction.usualName("content-type")).isEqualTo("Content-Type");
        assertThat(SecretRedaction.usualName("ETAG")).isEqualTo("ETag");
        assertThat(SecretRedaction.usualName(" www-authenticate ")).isEqualTo("WWW-Authenticate");
        assertThat(SecretRedaction.usualName("x-ratelimit-remaining")).isEqualTo("X-RateLimit-Remaining");
        assertThat(SecretRedaction.usualName("Content-Type-" + VALUE)).as("a name that only STARTS like one").isNull();
        assertThat(SecretRedaction.usualName("X-Custom")).isNull();
        assertThat(SecretRedaction.usualName("")).isNull();
        assertThat(SecretRedaction.STANDARD_RESPONSE_HEADERS).as("no entry could carry a value of the server's")
                .allMatch(name -> name.matches("[A-Za-z][A-Za-z-]*")).doesNotHaveDuplicates();

        Resolved resolved = new Resolved(Map.of(), List.of(), Map.of("k", "a-secret-long-enough"));
        Request r = request("GET", "/x");
        java.util.Map<String, List<String>> headers = new java.util.LinkedHashMap<>();
        headers.put("content-type", List.of("text/plain"));
        headers.put("Content-Type", List.of("text/plain"));
        headers.put("x-one-more", List.of("1"));
        ApiResponse response = new ApiResponse(200, 1, 2, headers, "ok", null, false);
        Disclosable d = resolved.redaction(r).disclosable(response);
        assertThat(d.headerNames()).as("one name, however many spellings arrived").containsExactly("Content-Type");
        assertThat(d.otherHeaders()).isEqualTo(1);
        assertThat(ResponseDisclosure.body("GET", "/x", d))
                .contains("Response header names: Content-Type (and 1 other header)\n");

        headers.remove("content-type");
        headers.remove("Content-Type");
        Disclosable none = resolved.redaction(r).disclosable(new ApiResponse(200, 1, 2, headers, "ok", null, false));
        assertThat(ResponseDisclosure.body("GET", "/x", none))
                .contains("Response header names: none of the usual ones (and 1 other header)\n");
    }

    // ---- the Auth tab's own token is a secret too ----

    @Test
    @DisplayName("a request that carried ONLY an Auth-tab token gets the same default: status and usual header names, no values, no body; included, the token reads as a placeholder (X21)")
    void anAuthTabTokenAloneMakesTheDefaultNamesOnly() {
        Request r = request("GET", "/headers");
        r.authType = AuthType.BEARER;
        r.authToken = "typed-Token-123456";
        Resolved resolved = Resolved.plain(Map.of("base_url", "http://127.0.0.1:" + port));

        ApiResponse raw = new ApiClient().send(r, resolved);
        Disclosable disclosed = resolved.redaction(r).disclosable(raw);
        String prompt = ResponseDisclosure.body(r.method, r.url, disclosed);

        assertThat(raw.body()).as("the echo is real").contains("Bearer typed-Token-123456");
        assertThat(disclosed.withheld()).as("no secret VARIABLE, and still not sent whole").isEqualTo(Withheld.BY_DEFAULT);
        assertThat(prompt).doesNotContain("typed-Token").doesNotContain("Body:")
                .contains("[The response header values and the body are not included:");
        assertThat(ResponseDisclosure.what(disclosed.withheld())).isEqualTo(SECRET_USED);
        String included = ResponseDisclosure.included(r.method, r.url, disclosed);
        assertThat(included).as("what the person is shown before choosing to include it")
                .contains("Bearer [this request's token or password]").doesNotContainIgnoringCase("typed-token-123456");
        assertThat(resolved.redaction(r).text("401 for typed-Token-123456, and for TYPED-TOKEN-123456"))
                .as("a strip or a failure message: the token as typed and in another case")
                .isEqualTo("401 for [this request's token or password], and for [this request's token or password]");

        // each alone: no token typed, or an auth type that sends none, is the plain case
        r.authToken = "";
        assertThat(resolved.redaction(r).disclosable(raw).withheld()).isEqualTo(Withheld.NOTHING);
        r.authToken = "typed-Token-123456";
        r.authType = AuthType.NONE;
        assertThat(resolved.redaction(r).disclosable(raw).withheld()).as("None: the field's text is not sent")
                .isEqualTo(Withheld.NOTHING);

        // a token too short to search for: nothing of the response can be included
        r.authType = AuthType.BEARER;
        r.authToken = "dev";
        Disclosable shortOne = resolved.redaction(r).disclosable(new ApiClient().send(r, resolved));
        assertThat(shortOne.withheld()).isEqualTo(Withheld.SHORT_SECRET);
        assertThat(shortOne.response().body()).isEmpty();
        assertThat(resolved.redaction(r).text("the developer's guide"))
                .as("but a failure message is not blanked for holding three ordinary letters")
                .isEqualTo("the developer's guide");

        // Basic: the pair is the credential
        r.authType = AuthType.BASIC;
        r.authToken = "deploy:hunter2-Hunter2";
        ApiResponse basic = new ApiClient().send(r, resolved);
        Disclosable b = resolved.redaction(r).disclosable(basic);
        assertThat(b.withheld()).isEqualTo(Withheld.BY_DEFAULT);
        assertThat(ResponseDisclosure.included(r.method, r.url, b))
                .doesNotContain(base64("deploy:hunter2-Hunter2")).doesNotContain("hunter2-Hunter2");
    }

    private static List<String> sorted(java.util.Collection<String> names) {
        List<String> out = new java.util.ArrayList<>(names);
        out.sort(String.CASE_INSENSITIVE_ORDER);
        return out;
    }

    // ---- the forms an honest server makes (the second review's probes) ----

    /** {@code +}, {@code /} and {@code =}: what a base64 key is made of, and what every decoder and escaper touches. */
    private static final String BASE64_KEY = "abc+def/ghi123==";

    @Test
    @DisplayName("P1: ?key={{api_key}} inline, form-decoded by the server (+ becomes a space): not in the default, and redacted when included")
    void aQueryTheServerFormDecodes() {
        Environment e = env("api_key", BASE64_KEY);
        Request r = request("GET", "/decoded?key={{api_key}}");

        Sent sent = send(e, r);

        assertThat(sent.raw().body()).as("the echo is real: the server holds the decoded value")
                .contains("key=abc def/ghi123==");
        assertNeverLeaves(sent, r, "abc def/ghi123", "abc+def/ghi123");
        assertThat(sent.disclosed().response().body()).contains("key={{api_key}}");
    }

    @Test
    @DisplayName("P1: a form body field the server decodes, and a percent-encoded secret it hands back decoded")
    void aFormBodyTheServerDecodes() {
        Environment e = env("api_key", BASE64_KEY);
        Request r = request("POST", "/form");
        r.headers.add(new Pair("Content-Type", "application/x-www-form-urlencoded"));
        r.body = "f={{api_key}}&other=1";

        Sent sent = send(e, r);

        assertThat(sent.raw().body()).as("the echo is real").contains("f=abc def/ghi123==");
        assertNeverLeaves(sent, r, "abc def/ghi123", "abc+def/ghi123");

        Environment encoded = env("pw", "p%40ss%2Fword-123");
        Request q = request("GET", "/decoded?key={{pw}}");
        Sent second = send(encoded, q);
        assertThat(second.raw().body()).as("the echo is real").contains("key=p@ss/word-123");
        assertNeverLeaves(second, q, "p@ss/word-123", "p%40ss%2Fword-123");
    }

    @Test
    @DisplayName("P4: \\u002B and \\u003d, the way .NET and Gson write + and = in JSON")
    void jsonUnicodeEscapesOfPunctuation() {
        Environment e = env("api_key", "PLANTED+SECRET/123456==");
        Request r = request("GET", "/json-unicode");
        r.headers.add(new Pair("X-Api-Key", "{{api_key}}"));

        Sent sent = send(e, r);

        assertThat(sent.raw().body()).as("the echo is real")
                .contains("PLANTED\\u002BSECRET/123456\\u003d\\u003d");
        assertNeverLeaves(sent, r, "PLANTED", "123456");
        assertThat(sent.disclosed().response().body()).isEqualTo("{\"key\":\"{{api_key}}\"}");
    }

    @Test
    @DisplayName("P4: \\u00C9 in upper-case hex (Jackson) and \\u00e9 in lower (Python): a non-ASCII letter either way")
    void jsonUnicodeEscapesInBothHexCases() {
        Environment e = env("api_key", "PLANT\u00C9D-SECRET-123456");
        for (String path : new String[] {"/json-ascii-upper", "/json-ascii-lower"}) {
            Request r = request("GET", path);
            // a header cannot carry the letter; the body can
            r.method = "POST";
            r.body = "{{api_key}}";

            Sent sent = send(e, r);

            assertThat(sent.raw().body()).as("the echo is real: %s", path)
                    .containsIgnoringCase("PLANT\\u00c9D-SECRET-123456").doesNotContain("\u00C9");
            assertNeverLeaves(sent, r, "PLANT", "SECRET-123456");
            assertThat(sent.disclosed().response().body()).as(path).isEqualTo("{\"key\":\"{{api_key}}\"}");
        }
    }

    @Test
    @DisplayName("P4: &#43; and &#x2B;, an HTML page's numeric entities, decimal and hex")
    void htmlNumericEntities() {
        Environment e = env("api_key", "PLANTED+SECRET/123456==");
        for (String path : new String[] {"/html-decimal", "/html-hex"}) {
            Request r = request("GET", path);
            r.headers.add(new Pair("X-Api-Key", "{{api_key}}"));

            Sent sent = send(e, r);

            assertThat(sent.raw().body()).as("the echo is real: %s", path)
                    .contains(path.equals("/html-decimal") ? "PLANTED&#43;SECRET&#47;123456&#61;&#61;"
                            : "PLANTED&#x2B;SECRET&#x2f;123456&#x3D;&#x3d;");
            assertNeverLeaves(sent, r, "PLANTED", "123456");
            assertThat(sent.disclosed().response().body()).as(path).isEqualTo("<p>{{api_key}}</p>");
        }
    }

    @Test
    @DisplayName("P4: + for a space in an echo of a value that has spaces, and the escapes mixed in one string")
    void plusForASpaceAndMixedEscapes() {
        Environment e = env("api_key", "my long pass phrase 42");
        Request r = request("GET", "/plus");
        r.headers.add(new Pair("X-Api-Key", "{{api_key}}"));

        Sent sent = send(e, r);

        assertThat(sent.raw().body()).as("the echo is real").contains("my+long+pass+phrase+42");
        assertNeverLeaves(sent, r, "long+pass", "pass phrase");

        // one string, four spellings: a matcher reads each character on its own
        SecretRedaction mixed = new Resolved(Map.of(), List.of(), Map.of("k", "a+b/c=d&e f<g>"))
                .redaction(request("GET", "/x"));
        assertThat(mixed.text("x a\\u002bb\\/c%3Dd&amp;e+f&lt;g&#62; y")).isEqualTo("x {{k}} y");
        assertThat(mixed.text("x a%2Bb%2fc\\u003Dd&#38;e%20f&#x3c;g\\u003e y")).isEqualTo("x {{k}} y");
    }

    /**
     * The two halves of the rule, for one echo: nothing of the response is
     * in what goes by default, and none of {@code fragments} is in what the
     * person would be shown to include.
     */
    private static void assertNeverLeaves(Sent sent, Request r, String... fragments) {
        assertThat(sent.disclosed().withheld()).isEqualTo(Withheld.BY_DEFAULT);
        assertThat(sent.prompt()).as("the default: status and header names only")
                .doesNotContain("Body:").doesNotContain("Response headers:")
                .contains("[The response header values and the body are not included:");
        String included = ResponseDisclosure.included(r.method, r.url, sent.disclosed());
        for (String fragment : fragments) {
            assertThat(sent.prompt()).as("by default").doesNotContain(fragment);
            assertThat(included).as("when included").doesNotContain(fragment);
            assertThat(sent.leaving()).doesNotContain(fragment);
        }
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
