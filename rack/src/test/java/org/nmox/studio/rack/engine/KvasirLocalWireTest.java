package org.nmox.studio.rack.engine;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.nmox.studio.rack.engine.KvasirClient.Turn;
import org.nmox.studio.rack.engine.KvasirProvider.Depth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * KVASIR's own-model provider against a real socket: an in-process HTTP
 * server on 127.0.0.1 standing in for Ollama, LM Studio or a gateway, and
 * the PRODUCTION transport posting to it. What a compatible server
 * actually receives (the path, the headers, the body) and what the user
 * is told for each way it can answer. No model server is asked, and
 * nothing leaves the loopback interface.
 */
class KvasirLocalWireTest {

    private static final KvasirProvider LOCAL = KvasirProvider.LOCAL;

    /** One request as the fake server saw it. */
    private record Seen(String method, String path, Map<String, List<String>> headers, String body) {

        String header(String name) {
            List<String> values = headers.get(name.toLowerCase(java.util.Locale.ROOT));
            return values == null || values.isEmpty() ? null : values.get(0);
        }
    }

    private HttpServer server;
    private final List<Seen> seen = new ArrayList<>();
    private volatile int status = 200;
    private volatile String answer = chat("It failed because the port is taken.");
    private volatile String location;
    private KvasirClient client;

    private static String chat(String content) {
        return new JSONObject().put("model", "served-name").put("choices", new JSONArray().put(new JSONObject()
                .put("message", new JSONObject().put("role", "assistant").put("content", content))
                .put("finish_reason", "stop"))).toString();
    }

    @BeforeEach
    void start() throws IOException {
        KvasirProvider.resetForTest();
        server = HttpServer.create(new InetSocketAddress(InetAddress.getByName("127.0.0.1"), 0), 0);
        server.createContext("/", this::handle);
        server.start();
        client = new KvasirClient(KvasirClient.httpTransport(), () -> LOCAL);
    }

    @AfterEach
    void stop() {
        server.stop(0);
        KvasirProvider.resetForTest();
    }

    private void handle(HttpExchange exchange) throws IOException {
        Map<String, List<String>> headers = new TreeMap<>();
        exchange.getRequestHeaders().forEach((k, v) -> headers.put(k.toLowerCase(java.util.Locale.ROOT), List.copyOf(v)));
        String body = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
        synchronized (seen) {
            seen.add(new Seen(exchange.getRequestMethod(), exchange.getRequestURI().toString(), headers, body));
        }
        if (location != null) {
            exchange.getResponseHeaders().add("Location", location);
        }
        byte[] out = answer.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().add("Content-Type", "application/json");
        exchange.sendResponseHeaders(status, out.length == 0 ? -1 : out.length);
        if (out.length > 0) {
            exchange.getResponseBody().write(out);
        }
        exchange.close();
    }

    private String base() {
        return "http://127.0.0.1:" + server.getAddress().getPort() + "/v1";
    }

    private String where() {
        return "127.0.0.1:" + server.getAddress().getPort();
    }

    private void configure(String fast) {
        assertThat(KvasirLocal.save(base(), fast, "")).isEmpty();
    }

    private Seen only() {
        synchronized (seen) {
            assertThat(seen).hasSize(1);
            return seen.get(0);
        }
    }

    private static List<Turn> question() {
        return List.of(new Turn("user", "why did npm test fail?"));
    }

    // ---- what the server receives ------------------------------------------

    @Test
    @DisplayName("REQUEST SHAPE: one POST to /v1/chat/completions with model, messages, stream:false and max_tokens")
    void requestShape() throws IOException {
        configure("qwen2.5-coder:7b");
        String text = client.converse(question(), LOCAL.model(Depth.FAST), null);

        assertThat(text).isEqualTo("It failed because the port is taken.");
        Seen s = only();
        assertThat(s.method()).isEqualTo("POST");
        assertThat(s.path()).isEqualTo("/v1/chat/completions");
        assertThat(s.header("content-type")).isEqualTo("application/json");
        JSONObject body = new JSONObject(s.body());
        assertThat(body.keySet()).containsExactlyInAnyOrder("model", "messages", "stream", "max_tokens");
        assertThat(body.getString("model")).isEqualTo("qwen2.5-coder:7b");
        assertThat(body.getBoolean("stream")).isFalse();
        assertThat(body.getJSONArray("messages").getJSONObject(0).getString("content"))
                .isEqualTo("why did npm test fail?");
        assertThat(s.header("upgrade")).as("plain http is pinned to HTTP/1.1: no h2c upgrade is offered").isNull();
    }

    @Test
    @DisplayName("NO KEY, NO HEADER: with no key stored the request carries no Authorization header at all")
    void noAuthorizationHeaderWithoutAKey() throws IOException {
        configure("llama3.2");
        client.converse(question(), "llama3.2", null);
        client.converse(question(), "llama3.2", new char[0]);
        client.converse(question(), "llama3.2", "   ".toCharArray());
        synchronized (seen) {
            assertThat(seen).hasSize(3);
            for (Seen s : seen) {
                assertThat(s.headers()).as("no auth header of any name").doesNotContainKey("authorization")
                        .doesNotContainKey("x-api-key").doesNotContainKey("x-goog-api-key")
                        .doesNotContainKey("proxy-authorization");
            }
        }
        assertThat(LOCAL.authHeaders(null)).isEmpty();
        assertThat(LOCAL.authHeaders("")).isEmpty();
    }

    @Test
    @DisplayName("THE KEY RIDES ONLY IN THE HEADER: Authorization: Bearer, and nowhere in the URL or the body")
    void theKeyRidesOnlyInTheHeader() throws IOException {
        configure("llama3.2");
        client.converse(question(), "llama3.2", "sk-local-SECRET-123".toCharArray());
        Seen s = only();
        assertThat(s.header("authorization")).isEqualTo("Bearer sk-local-SECRET-123");
        assertThat(s.path()).doesNotContain("SECRET");
        assertThat(s.body()).doesNotContain("SECRET");
        long carrying = s.headers().values().stream().flatMap(List::stream)
                .filter(v -> v.contains("sk-local-SECRET-123")).count();
        assertThat(carrying).as("exactly one header value carries the key").isEqualTo(1);
        assertThat(LOCAL.endpoint("llama3.2")).doesNotContain("SECRET");
    }

    @Test
    @DisplayName("A MODEL NAME THAT IS NOT URL-SAFE IS STILL SAFE: quotes and slashes arrive as one JSON string, and the path is unchanged")
    void aModelNameWithQuotesIsEscaped() throws IOException {
        String name = "acme/\"big\" model\\v2:Q4?x=1#f";
        configure(name);
        client.converse(question(), LOCAL.model(Depth.FAST), null);
        Seen s = only();
        assertThat(s.path()).as("the name never reaches the URL").isEqualTo("/v1/chat/completions");
        JSONObject body = new JSONObject(s.body());
        assertThat(body.getString("model")).isEqualTo(name);
        assertThat(body.keySet()).containsExactlyInAnyOrder("model", "messages", "stream", "max_tokens");
        assertThat(s.body()).contains("\\\"big\\\"");
    }

    @Test
    @DisplayName("a bare origin posts to /v1/chat/completions; an address that already ends there is not doubled")
    void pathsAreNotDoubled() throws IOException {
        String origin = "http://127.0.0.1:" + server.getAddress().getPort();
        for (String typed : List.of(origin, origin + "/", origin + "/v1/", origin + "/v1/chat/completions")) {
            assertThat(KvasirLocal.save(typed, "m", "")).isEmpty();
            client.converse(question(), "m", null);
        }
        synchronized (seen) {
            assertThat(seen).extracting(Seen::path).containsOnly("/v1/chat/completions").hasSize(4);
        }
    }

    // ---- what the user is told ---------------------------------------------

    @Test
    @DisplayName("NOTHING LISTENING: the sentence names host:port and asks whether the model server is running")
    void connectionRefused() throws IOException {
        int closed;
        try (ServerSocket probe = new ServerSocket(0, 1, InetAddress.getByName("127.0.0.1"))) {
            closed = probe.getLocalPort();
        }
        assertThat(KvasirLocal.save("http://127.0.0.1:" + closed + "/v1", "llama3.2", "")).isEmpty();
        assertThatThrownBy(() -> client.converse(question(), "llama3.2", "sk-SECRET".toCharArray()))
                .isInstanceOf(IOException.class)
                .hasMessage("Nothing is listening at 127.0.0.1:" + closed + ". Is your model server running?")
                .hasNoCause();
    }

    @Test
    @DisplayName("404 ON THE MODEL: the sentence says which model name was asked for, and quotes the server")
    void modelNotFound() {
        configure("llama9:70b");
        status = 404;
        answer = "{\"error\":{\"message\":\"model \\\"llama9:70b\\\" not found, try pulling it first\","
                + "\"type\":\"api_error\"}}";
        assertThatThrownBy(() -> client.converse(question(), "llama9:70b", null))
                .isInstanceOf(IOException.class)
                .hasMessage("The server at " + where() + " answered 404 (not found) when asked for the model "
                        + "llama9:70b. Check the model name, and that the address ends where the API of the "
                        + "server begins, usually /v1. The server said: model \"llama9:70b\" not found, try "
                        + "pulling it first");
    }

    @Test
    @DisplayName("a 404 page that is not JSON (a wrong path) still names the model, and quotes no page")
    void wrongPath() {
        configure("llama3.2");
        status = 404;
        answer = "404 page not found";
        assertThatThrownBy(() -> client.converse(question(), "llama3.2", null))
                .isInstanceOf(IOException.class)
                .hasMessageContaining("answered 404 (not found) when asked for the model llama3.2")
                .hasMessageEndingWith("usually /v1.");
    }

    @Test
    @DisplayName("AN EMPTY ANSWER IS AN ERROR: 200 with blank content, with no choices, or with nothing but thinking")
    void emptyAnswerIsAnError() {
        configure("llama3.2");
        for (String empty : List.of(chat(""), chat("  \n "),
                new JSONObject().put("choices", new JSONArray()).toString())) {
            answer = empty;
            assertThatThrownBy(() -> client.converse(question(), "llama3.2", null)).as(empty)
                    .isInstanceOf(IOException.class).hasMessage("KVASIR returned no explanation.");
        }
        answer = chat("<think>hmm</think>");
        assertThatThrownBy(() -> client.converse(question(), "llama3.2", null))
                .as("nothing but thinking says so").isInstanceOf(IOException.class)
                .hasMessageStartingWith("The model spent its whole answer thinking and never answered.");
        answer = "";
        assertThatThrownBy(() -> client.converse(question(), "llama3.2", null))
                .as("no body at all").isInstanceOf(IOException.class).hasMessageContaining("JSON");
    }

    @Test
    @DisplayName("AN ERROR IN A 200 IS STILL THE SERVER'S REFUSAL: one path for its words, capped, on one line, the key taken out")
    void anErrorInA200IsCappedAndKeyFree() throws IOException {
        configure("llama3.2");
        String echoed = "invalid credentials: Bearer sk-SECRET-KEY\\n" + "x".repeat(1200);
        for (int code : new int[]{200, 201, 401, 500}) {
            for (String body : List.of("{\"error\":\"" + echoed + "\"}", "{\"error\":{\"message\":\"" + echoed + "\"}}")) {
                status = code;
                answer = body;
                assertThatThrownBy(() -> client.converse(question(), "llama3.2", "sk-SECRET-KEY".toCharArray()))
                        .as("HTTP %d %s", code, body.substring(0, 20)).isInstanceOf(IOException.class)
                        .satisfies(e -> {
                            assertThat(e.getMessage()).doesNotContain("sk-SECRET-KEY").doesNotContain("\n");
                            assertThat(e.getMessage().length()).as(e.getMessage()).isLessThan(700);
                        });
            }
        }
        status = 200;
        answer = "{\"error\":\"model is loading\"}";
        assertThatThrownBy(() -> client.converse(question(), "llama3.2", null))
                .isInstanceOf(IOException.class)
                .hasMessage("The server at " + where() + " answered HTTP 200. The server said: model is loading");
        answer = "{\"error\":null,\"choices\":[{\"message\":{\"role\":\"assistant\",\"content\":\"ok\"}}]}";
        assertThat(client.converse(question(), "llama3.2", null))
                .as("a null error beside an answer is an answer").isEqualTo("ok");
    }

    @Test
    @DisplayName("401: with a key sent the server refused it; with none it asks for one. The key is never in the sentence")
    void unauthorized() {
        configure("llama3.2");
        status = 401;
        answer = "{\"error\":{\"message\":\"invalid api key sk-SECRET-9\"}}";
        assertThatThrownBy(() -> client.converse(question(), "llama3.2", "sk-SECRET-9".toCharArray()))
                .isInstanceOf(IOException.class)
                .hasMessage("The server at " + where() + " refused the key (HTTP 401). "
                        + "The server said: invalid api key \u2026");
        answer = "{\"error\":\"unauthorized\"}";
        assertThatThrownBy(() -> client.converse(question(), "llama3.2", null))
                .isInstanceOf(IOException.class)
                .hasMessageStartingWith("The server at " + where() + " asked for a key (HTTP 401) and none is "
                        + "stored for it.");
    }

    @Test
    @DisplayName("A REDIRECT IS NOT FOLLOWED: a 307 to another server is reported, and that server is never contacted")
    void redirectIsNotFollowed() throws IOException {
        List<String> elsewhereSaw = new ArrayList<>();
        HttpServer elsewhere = HttpServer.create(new InetSocketAddress(InetAddress.getByName("127.0.0.1"), 0), 0);
        elsewhere.createContext("/", exchange -> {
            synchronized (elsewhereSaw) {
                elsewhereSaw.add(exchange.getRequestURI() + " "
                        + new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            }
            byte[] out = chat("answered from somewhere nobody agreed to").getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(200, out.length);
            exchange.getResponseBody().write(out);
            exchange.close();
        });
        elsewhere.start();
        try {
            configure("llama3.2");
            for (int code : new int[]{307, 308, 302, 301}) {
                status = code;
                answer = "";
                location = "http://127.0.0.1:" + elsewhere.getAddress().getPort() + "/v1/chat/completions";
                assertThatThrownBy(() -> client.converse(question(), "llama3.2", "sk-SECRET".toCharArray()))
                        .as("HTTP %d", code).isInstanceOf(IOException.class)
                        .hasMessage("The server at " + where() + " answered with a redirect, and KVASIR does "
                                + "not follow one to another address. Type the address the model server "
                                + "itself answers at.");
            }
            synchronized (elsewhereSaw) {
                assertThat(elsewhereSaw).as("the redirect's target never heard from us").isEmpty();
            }
        } finally {
            elsewhere.stop(0);
        }
    }

    @Test
    @DisplayName("a 500 names the status and quotes the server's own message")
    void serverError() {
        configure("llama3.2");
        status = 500;
        answer = "{\"error\":{\"message\":\"llama runner process has terminated\"}}";
        assertThatThrownBy(() -> client.converse(question(), "llama3.2", null))
                .isInstanceOf(IOException.class)
                .hasMessage("The server at " + where() + " answered HTTP 500. The server said: llama runner "
                        + "process has terminated");
    }

    @Test
    @DisplayName("THE LAW HOLDS AT THE SEND: a stored address edited into plain http elsewhere is refused before any socket")
    void theLawHoldsAtTheSend() {
        configure("llama3.2");
        KvasirLocal.storeRawForTest(KvasirLocal.URL_PREF, "http://models.example.com/v1");
        assertThatThrownBy(() -> client.converse(question(), "llama3.2", "sk-SECRET".toCharArray()))
                .isInstanceOf(IOException.class).hasMessageContaining("models.example.com")
                .hasMessageContaining("https://");
        synchronized (seen) {
            assertThat(seen).isEmpty();
        }
    }

    @Test
    @DisplayName("the transport itself re-reads the URL law: handed a plain-http URL to another machine, it posts nothing")
    void theTransportRefusesALeak() {
        assertThatThrownBy(() -> KvasirClient.httpTransport().post(LOCAL,
                "http://models.example.com/v1/chat/completions", "{\"model\":\"m\"}", "sk-SECRET".toCharArray()))
                .isInstanceOf(IOException.class).hasMessageContaining("models.example.com");
        assertThatThrownBy(() -> KvasirClient.httpTransport().post(LOCAL,
                "http://user:pw@127.0.0.1:" + server.getAddress().getPort() + "/v1", "{}", null))
                .isInstanceOf(IOException.class);
        synchronized (seen) {
            assertThat(seen).isEmpty();
        }
    }

    @Test
    @DisplayName("HTTPS TYPED AGAINST A PLAIN-HTTP SERVER says the server did not answer in HTTPS, and says nothing about a certificate (there was none)")
    void httpsAgainstAPlainHttpServerSaysSo() {
        // the real thing: this test's server speaks plain http, and the
        // address says https. Measured 2026-12-23, it read "Its certificate
        // is not one this app trusts."
        assertThatThrownBy(() -> KvasirClient.localPost("https://" + where() + "/v1/chat/completions",
                "{\"model\":\"m\"}", "sk-local-123".toCharArray(), 20, new KvasirClient.Exchange()))
                .isInstanceOf(IOException.class)
                .hasMessage("The server at " + where() + " did not answer in HTTPS. If it speaks plain http, "
                        + "write http:// (allowed only on this machine).")
                .hasNoCause();
        synchronized (seen) {
            assertThat(seen).as("no request, and so no key, reached the server in the clear").isEmpty();
        }
    }

    // ---- every engine, keyless ------------------------------------------------

    @Test
    @DisplayName("Ask KVASIR with no key at all reaches the user's server: the key gate does not stop a provider that needs none")
    void askGoesThroughWithoutAKey() {
        configure("llama3.2");
        AskKvasirEngine engine = new AskKvasirEngine(client, () -> null, convo -> true);
        AskKvasirEngine.Result r = engine.answer(
                new KvasirClient.CodeQuestion("a.js", "text/javascript", "let x = 1", "what is x?"), "llama3.2");
        assertThat(r.status()).isEqualTo(AskKvasirEngine.Status.ANSWERED);
        assertThat(r.text()).isEqualTo("It failed because the port is taken.");
        assertThat(only().headers()).doesNotContainKey("authorization");
    }

    @Test
    @DisplayName("an engine asked while LOCAL is unset refuses BEFORE the consent prompt, and nothing is sent")
    void enginesRefuseBeforeConsentWhenUnset() {
        boolean[] consentAsked = {false};
        AskKvasirEngine ask = new AskKvasirEngine(client, () -> null, convo -> {
            consentAsked[0] = true;
            return true;
        });
        AskKvasirEngine.Result r = ask.answer(
                new KvasirClient.CodeQuestion("a.js", "text/javascript", "let x = 1", "?"), "");
        assertThat(r.status()).isEqualTo(AskKvasirEngine.Status.NO_KEY);
        assertThat(r.text()).startsWith("No model server is set.");

        KvasirCommitEngine.Draft d = new KvasirCommitEngine(client, () -> null, project -> {
            consentAsked[0] = true;
            return true;
        }).draft("app", "1 file changed", "diff --git a/x b/x", "");
        assertThat(d.status()).isEqualTo(KvasirCommitEngine.Status.NO_KEY);
        assertThat(d.message()).startsWith("No model server is set.");

        assertThat(consentAsked[0]).as("no recipient exists to ask consent about").isFalse();
        synchronized (seen) {
            assertThat(seen).isEmpty();
        }
    }

    // ---- Test Connection ---------------------------------------------------

    @Test
    @DisplayName("Test Connection asks ONE short fixed question of the address as typed, and says who answered")
    void testConnection() {
        KvasirClient.LocalProbe probe = KvasirClient.testLocal(base(), "llama3.2", null);
        assertThat(probe.ok()).isTrue();
        assertThat(probe.sentence()).isEqualTo("The server at " + where() + " answered as the model served-name.");
        Seen s = only();
        JSONObject body = new JSONObject(s.body());
        assertThat(body.getString("model")).isEqualTo("llama3.2");
        assertThat(body.getInt("max_tokens")).isEqualTo(KvasirClient.TEST_OUTPUT_TOKENS);
        assertThat(body.getJSONArray("messages").length()).isEqualTo(1);
        assertThat(body.getJSONArray("messages").getJSONObject(0).getString("content")).isEqualTo("Say OK.");
        assertThat(s.headers()).doesNotContainKey("authorization");
        assertThat(KvasirLocal.url()).as("a test saves nothing").isEmpty();
    }

    @Test
    @DisplayName("Test Connection counts a well-formed answer, not its text: a model that spent its tokens thinking still answered")
    void testConnectionCountsTheShape() {
        answer = chat("");
        assertThat(KvasirClient.testLocal(base(), "llama3.2", "k".toCharArray()).ok()).isTrue();
        assertThat(seen.get(0).header("authorization")).isEqualTo("Bearer k");
    }

    @Test
    @DisplayName("Test Connection speaks every failure as a sentence: a refused address, a 404, not a chat endpoint, nothing listening")
    void testConnectionFailures() throws IOException {
        assertThat(KvasirClient.testLocal("http://models.example.com/v1", "m", null).sentence())
                .contains("models.example.com");
        assertThat(KvasirClient.testLocal(base(), "  ", null).sentence())
                .isEqualTo("Name the model your server should use, exactly as the server lists it.");
        synchronized (seen) {
            assertThat(seen).as("neither refusal opened a socket").isEmpty();
        }

        status = 404;
        answer = "{\"error\":\"model not found\"}";
        KvasirClient.LocalProbe missing = KvasirClient.testLocal(base(), "nope", null);
        assertThat(missing.ok()).isFalse();
        assertThat(missing.sentence()).contains("when asked for the model nope").endsWith("The server said: model not found");

        status = 200;
        answer = "{\"hello\":\"world\"}";
        assertThat(KvasirClient.testLocal(base(), "m", null).sentence())
                .isEqualTo("The server at " + where() + " answered, but not the way an OpenAI-compatible chat "
                        + "endpoint does. Check the path of the address.");
        answer = "<html>It works!</html>";
        assertThat(KvasirClient.testLocal(base(), "m", null).ok()).isFalse();

        int closed;
        try (ServerSocket probe = new ServerSocket(0, 1, InetAddress.getByName("127.0.0.1"))) {
            closed = probe.getLocalPort();
        }
        assertThat(KvasirClient.testLocal("http://127.0.0.1:" + closed, "m", null).sentence())
                .isEqualTo("Nothing is listening at 127.0.0.1:" + closed + ". Is your model server running?");
    }

    // ---- the answer cap ------------------------------------------------------

    private static final String TOO_LONG =
            "The answer was longer than 8 MB, the most this app reads, so none of it is shown.";

    @Test
    @DisplayName("KVASIR'S OWN ANSWER CAP IS 8 MB, TO THE BYTE: an answer of exactly that is read whole; one byte more, or 9 MB, is reported as TOO LONG, not as 'did not answer with JSON'")
    void anAnswerPastTheCapIsTooLong() throws IOException {
        configure("llama3.2");
        assertThat(KvasirClient.ANSWER_CAP_BYTES).isEqualTo(8 * 1024 * 1024);
        int envelope = chat("").getBytes(StandardCharsets.UTF_8).length;

        // measured by the third review: 8,388,608 characters of a 9 MB answer
        // were kept, did not parse, and the person was told the server had
        // not answered with JSON
        answer = chat("a".repeat(9 * 1024 * 1024));
        assertThatThrownBy(() -> client.converse(question(), "llama3.2", null))
                .isInstanceOf(IOException.class).hasMessage(TOO_LONG);

        answer = chat("a".repeat(KvasirClient.ANSWER_CAP_BYTES - envelope + 1));
        assertThat(answer.getBytes(StandardCharsets.UTF_8).length).isEqualTo(KvasirClient.ANSWER_CAP_BYTES + 1);
        assertThatThrownBy(() -> client.converse(question(), "llama3.2", null))
                .as("one byte past the bound").isInstanceOf(IOException.class).hasMessage(TOO_LONG);

        answer = chat("a".repeat(KvasirClient.ANSWER_CAP_BYTES - envelope));
        assertThat(answer.getBytes(StandardCharsets.UTF_8).length).isEqualTo(KvasirClient.ANSWER_CAP_BYTES);
        assertThat(client.converse(question(), "llama3.2", null).length())
                .as("an answer of exactly the bound is the whole answer")
                .isEqualTo(KvasirClient.ANSWER_CAP_BYTES - envelope);
    }

    @Test
    @DisplayName("the hosted post has the same cap and the same sentence (aimed at this test's own server, never a vendor's)")
    void theHostedPostHasTheSameCap() {
        answer = chat("a".repeat(9 * 1024 * 1024));
        assertThatThrownBy(() -> KvasirClient.httpTransport().post(KvasirProvider.OPENAI,
                base() + "/chat/completions", "{}", "test-key".toCharArray()))
                .isInstanceOf(IOException.class).hasMessage(TOO_LONG);
    }

    // ---- stopped before anything -------------------------------------------

    @Test
    @DisplayName("STOPPED BEFORE THE SEND MEANS NO CONNECTION AT ALL: not the request, and not the probe that finds which loopback address listens for 'localhost'")
    void aStopBeforeTheSendOpensNoConnection() throws Exception {
        try (ServerSocket listening = new ServerSocket(0, 5, InetAddress.getByName("127.0.0.1"))) {
            KvasirClient.Exchange stopped = new KvasirClient.Exchange();
            stopped.end(KvasirClient.Ended.Why.STOPPED);

            // http://localhost is the one form whose wire URL is found by
            // connecting (LoopbackUrls.literal): the form that would probe
            assertThatThrownBy(() -> KvasirClient.localPost(
                    "http://localhost:" + listening.getLocalPort() + "/v1/chat/completions", "{\"model\":\"m\"}",
                    null, 5, stopped))
                    .isInstanceOf(IOException.class).hasMessage("Stopped. Nothing was sent.");

            // a connection made before localPost returned is in the backlog
            // already: accept() hands it over at once, or times out on none
            listening.setSoTimeout(300);
            int connections = 0;
            try {
                while (true) {
                    listening.accept().close();
                    connections++;
                }
            } catch (java.net.SocketTimeoutException none) {
                // nobody connected
            }
            assertThat(connections).as("connections made for an ask that was already stopped").isZero();
        }
    }
}
