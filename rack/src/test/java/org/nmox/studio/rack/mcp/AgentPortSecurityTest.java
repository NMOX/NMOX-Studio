package org.nmox.studio.rack.mcp;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.List;
import org.json.JSONObject;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.nmox.studio.rack.mcp.McpTools.Tool;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The transport's security laws, proven against a REAL running port:
 * loopback bind witnessed, the bearer token demanded (401 without,
 * with wrong), any Origin header refused (403 — the DNS-rebinding
 * defense), a non-SSE GET refused (405); the Streamable HTTP event stream is the one GET that is served, over-cap bodies refused (413), and the
 * happy path answering real JSON only with the right token.
 */
class AgentPortSecurityTest {

    private AgentPort port;
    private final HttpClient http = HttpClient.newHttpClient();

    @BeforeEach
    void start() throws Exception {
        McpTools tools = new McpTools(List.of(
                new Tool("project_state", "Project state", "the aimed project",
                        McpTools.objectSchema(new org.json.JSONObject()),
                        McpTools.objectSchema(new org.json.JSONObject()),
                        args -> new McpTools.ToolResult("Project: demo", null))));
        port = AgentPort.start(tools, "9.9.9");
    }

    @AfterEach
    void stop() {
        if (port != null) {
            port.stop();
        }
    }

    private HttpRequest.Builder req() {
        // a leash on every request: a mutant that serves the SSE stream to a
        // refused caller would otherwise hand a discarding handler a body
        // that never ends (the v2.84.0 proof run hung an hour on exactly that)
        return HttpRequest.newBuilder(URI.create(port.url())).timeout(java.time.Duration.ofSeconds(5));
    }

    private static final String PING =
            "{\"jsonrpc\":\"2.0\",\"id\":1,\"method\":\"ping\"}";

    @Test
    @DisplayName("The bind is loopback and the URL is 127.0.0.1")
    void loopbackBind() {
        assertThat(port.url()).startsWith("http://127.0.0.1:");
    }

    @Test
    @DisplayName("No token is 401; a wrong token is 401")
    void tokenDemanded() throws Exception {
        var noAuth = http.send(req().POST(HttpRequest.BodyPublishers.ofString(PING)).build(),
                HttpResponse.BodyHandlers.discarding());
        assertThat(noAuth.statusCode()).isEqualTo(401);
        var wrong = http.send(req().header("Authorization", "Bearer wrong")
                .POST(HttpRequest.BodyPublishers.ofString(PING)).build(),
                HttpResponse.BodyHandlers.discarding());
        assertThat(wrong.statusCode()).isEqualTo(401);
    }

    @Test
    @DisplayName("a refusal says in one line which it is and where to look, and never a word of the token (3.24.31)")
    void refusalsSpeak() throws Exception {
        String stale = "Bearer " + AgentPort.newToken();
        var old = http.send(req().header("Authorization", stale).POST(HttpRequest.BodyPublishers.ofString(PING)).build(),
                HttpResponse.BodyHandlers.ofString());
        assertThat(old.body()).contains("does not know this token").contains("Keep this address and token").contains("Agent Port (MCP)")
                .doesNotContain(port.token()).doesNotContain(stale.substring(7));
        assertThat(old.headers().firstValue("Content-Type").orElse("")).startsWith("text/plain");
        var page = http.send(req().header("Authorization", "Bearer " + port.token()).header("Origin", "http://evil.example")
                .POST(HttpRequest.BodyPublishers.ofString(PING)).build(), HttpResponse.BodyHandlers.ofString());
        assertThat(page.body()).contains("Origin").doesNotContain(port.token());
        var get = http.send(req().header("Authorization", "Bearer " + port.token()).GET().build(), HttpResponse.BodyHandlers.ofString());
        assertThat(get.body()).contains("POST");
        var head = http.send(req().method("HEAD", HttpRequest.BodyPublishers.noBody()).build(), HttpResponse.BodyHandlers.ofString());
        assertThat(head.statusCode()).isEqualTo(401);
        assertThat(head.body()).isEmpty();
    }

    @Test
    @DisplayName("a version nobody here speaks is 400 in plain words, and a client that began with a newer one may begin again (3.24.31)")
    void versionHeader() throws Exception {
        for (String version : List.of("2025-03-26", "2025-06-18", "2025-11-25")) {
            assertThat(with(version, PING).statusCode()).as(version).isEqualTo(200);
        }
        for (String version : List.of("2026-07-28", "2024-11-05", "nonsense")) {
            var no = with(version, PING);
            assertThat(no.statusCode()).as(version).isEqualTo(400);
            assertThat(no.body()).as("a JSON-RPC error would be read as a newer server's").startsWith("This Agent Port").contains("initialize", "2025-11-25");
            assertThat(with(version, "{\"jsonrpc\":\"2.0\",\"id\":1,\"method\":\"initialize\"}").statusCode()).isEqualTo(200);
            assertThat(with(version, "{\"id\":1,\"method\":\"tools/list\",\"params\":{\"method\":\"initialize\"}}").statusCode()).isEqualTo(400);
        }
        assertThat(with("2025-03-26", "[" + PING + "]").body()).startsWith("[");
        assertThat(with("2025-11-25", "[" + PING + "]").body()).contains("-32600");
    }

    private HttpResponse<String> with(String version, String body) throws Exception {
        return http.send(req().header("Authorization", "Bearer " + port.token()).header("MCP-Protocol-Version", version)
                .POST(HttpRequest.BodyPublishers.ofString(body)).build(), HttpResponse.BodyHandlers.ofString());
    }

    @Test
    @DisplayName("An Origin header is refused outright — the rebinding defense")
    void originRefused() throws Exception {
        var r = http.send(req()
                .header("Authorization", "Bearer " + port.token())
                .header("Origin", "http://evil.example")
                .POST(HttpRequest.BodyPublishers.ofString(PING)).build(),
                HttpResponse.BodyHandlers.discarding());
        assertThat(r.statusCode()).isEqualTo(403);
    }

    @Test
    @DisplayName("a plain GET is 405 (not a page); the SSE GET is the subscription stream (v2.84.0)")
    void getRefused() throws Exception {
        var r = http.send(req().header("Authorization", "Bearer " + port.token())
                .GET().build(), HttpResponse.BodyHandlers.discarding());
        assertThat(r.statusCode()).isEqualTo(405);
        var noToken = http.send(req().header("Accept", "text/event-stream").GET().build(),
                HttpResponse.BodyHandlers.discarding());
        assertThat(noToken.statusCode()).as("the stream needs the token too").isEqualTo(401);
        var origin = http.send(req().header("Accept", "text/event-stream").header("Origin", "http://evil")
                .header("Authorization", "Bearer " + port.token()).GET().build(),
                HttpResponse.BodyHandlers.discarding());
        assertThat(origin.statusCode()).as("the stream refuses a browser Origin too").isEqualTo(403);
    }

    @Test
    @DisplayName("The right token answers real JSON-RPC")
    void happyPath() throws Exception {
        var r = http.send(req().header("Authorization", "Bearer " + port.token())
                .POST(HttpRequest.BodyPublishers.ofString(PING)).build(),
                HttpResponse.BodyHandlers.ofString());
        assertThat(r.statusCode()).isEqualTo(200);
        assertThat(new JSONObject(r.body()).getJSONObject("result")).isNotNull();
        assertThat(new JSONObject(r.body()).get("id")).isEqualTo(1);
    }

    @Test
    @DisplayName("An over-cap body is refused, never clipped")
    void overCapRefused() throws Exception {
        String huge = "{\"jsonrpc\":\"2.0\",\"id\":1,\"method\":\"ping\",\"pad\":\""
                + "x".repeat(AgentPort.MAX_REQUEST_BYTES + 16) + "\"}";
        var r = http.send(req().header("Authorization", "Bearer " + port.token())
                .POST(HttpRequest.BodyPublishers.ofString(huge)).build(),
                HttpResponse.BodyHandlers.discarding());
        assertThat(r.statusCode()).isEqualTo(413);
    }

    @Test
    @DisplayName("the last-request clock counts AUTHORIZED requests only — a refused caller never reads as a live agent (v2.85.0)")
    void lastRequestClockCountsAuthorizedOnly() throws Exception {
        assertThat(port.sinceLastRequestMillis()).as("nothing yet").isEqualTo(-1);
        http.send(req().POST(HttpRequest.BodyPublishers.ofString(PING)).build(),
                java.net.http.HttpResponse.BodyHandlers.ofString());
        http.send(req().header("Authorization", "Bearer wrong")
                .POST(HttpRequest.BodyPublishers.ofString(PING)).build(),
                java.net.http.HttpResponse.BodyHandlers.ofString());
        assertThat(port.sinceLastRequestMillis()).as("a 401 is not a request the chip should count").isEqualTo(-1);
        http.send(req().header("Authorization", "Bearer " + port.token())
                .POST(HttpRequest.BodyPublishers.ofString(PING)).build(),
                java.net.http.HttpResponse.BodyHandlers.ofString());
        assertThat(port.sinceLastRequestMillis()).isBetween(0L, 5_000L);
    }
}
