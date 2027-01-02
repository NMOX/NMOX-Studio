package org.nmox.studio.rack.mcp;

import java.util.List;
import java.util.concurrent.atomic.AtomicReference;
import org.json.JSONObject;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.nmox.studio.rack.mcp.McpTools.Tool;
import org.nmox.studio.rack.mcp.McpTools.ToolResult;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The Agent Port's protocol laws: initialize advertises the read-only
 * tool capability; tools/list mirrors the roster WITH input/output
 * schemas and the readOnlyHint annotation; tools/call passes arguments,
 * runs the handler, and returns both a text block AND structuredContent;
 * a handler throw is an isError RESULT; unknown methods/params get their
 * codes; a notification answers null.
 */
class McpProtocolTest {

    private static McpTools tools(AtomicReference<JSONObject> sawArgs) {
        JSONObject schema = McpTools.objectSchema(new JSONObject()
                .put("file", new JSONObject().put("type", "string")));
        return new McpTools(List.of(
                new Tool("echo", "Echo", "echoes args back", schema, schema,
                        args -> {
                            sawArgs.set(args);
                            return new ToolResult("ok",
                                    new JSONObject().put("got", args.optString("file", "")));
                        }),
                new Tool("boom", "Boom", "always fails",
                        McpTools.objectSchema(new JSONObject()),
                        McpTools.objectSchema(new JSONObject()),
                        args -> { throw new IllegalStateException("kaboom"); })));
    }

    private static JSONObject handle(String req, McpTools tools) {
        return new JSONObject(McpProtocol.handle(req, tools, "9.9.9"));
    }

    @Test
    @DisplayName("initialize advertises the tools capability and product version")
    void initialize() {
        JSONObject r = handle("{\"jsonrpc\":\"2.0\",\"id\":1,\"method\":\"initialize\"}",
                tools(new AtomicReference<>()));
        JSONObject result = r.getJSONObject("result");
        assertThat(result.getString("protocolVersion"))
                .as("a client that names no version gets the newest").isEqualTo("2025-11-25");
        assertThat(result.getJSONObject("capabilities").has("tools")).isTrue();
        assertThat(result.getJSONObject("serverInfo").getString("version"))
                .isEqualTo("9.9.9");
    }

    @Test
    @DisplayName("the version the client asks for where we speak it, and our newest for any other (3.24.31)")
    void versions() {
        for (String[] row : new String[][]{{"2025-11-25", "2025-11-25"}, {"2025-06-18", "2025-06-18"}, {"2025-03-26", "2025-03-26"},
                {"2024-11-05", "2025-11-25"}, {"2026-07-28", "2025-11-25"}, {"2099-01-01", "2025-11-25"}}) {
            JSONObject r = handle("{\"jsonrpc\":\"2.0\",\"id\":1,\"method\":\"initialize\",\"params\":{\"protocolVersion\":\"" + row[0] + "\"}}",
                    tools(new AtomicReference<>()));
            assertThat(r.getJSONObject("result").getString("protocolVersion")).as(row[0]).isEqualTo(row[1]);
        }
    }

    private static String body(String body, String version) {
        return McpProtocol.handleBody(body, version, tools(new AtomicReference<>()), "9.9.9", null, McpCompletions.production());
    }

    @Test
    @DisplayName("an array that takes too long is not done to its end: what is left is answered as not done, and a notification is not")
    void slowArray() {
        java.time.Duration before = McpProtocol.ARRAY_TIME;
        try {
            McpProtocol.ARRAY_TIME = java.time.Duration.ofNanos(-1);
            org.json.JSONArray answers = new org.json.JSONArray(body("[{\"jsonrpc\":\"2.0\",\"id\":\"a\",\"method\":\"ping\"},"
                    + "{\"jsonrpc\":\"2.0\",\"method\":\"notifications/initialized\"},{\"jsonrpc\":\"2.0\",\"id\":2,\"method\":\"ping\"}]", null));
            assertThat(answers.length()).isEqualTo(2);
            assertThat(answers.getJSONObject(0).getString("id")).isEqualTo("a");
            assertThat(answers.getJSONObject(1).getInt("id")).isEqualTo(2);
            for (int i = 0; i < 2; i++) {
                assertThat(answers.getJSONObject(i).has("result")).isFalse();
                assertThat(answers.getJSONObject(i).getJSONObject("error").getInt("code")).isEqualTo(-32000);
                assertThat(answers.getJSONObject(i).getJSONObject("error").getString("message")).startsWith("Not done");
            }
        } finally {
            McpProtocol.ARRAY_TIME = before;
        }
    }

    @Test
    @DisplayName("an array of messages is taken in the version that has them, and refused with its name in the others")
    void arrays() {
        String ping = "{\"jsonrpc\":\"2.0\",\"id\":%d,\"method\":\"ping\"}";
        String told = "{\"jsonrpc\":\"2.0\",\"method\":\"notifications/initialized\"}";
        String two = " [" + ping.formatted(7) + "," + told + ",5," + ping.formatted(8) + "]";
        for (String version : new String[]{null, "2025-03-26"}) {
            org.json.JSONArray answers = new org.json.JSONArray(body(two, version));
            assertThat(answers.length()).as("a notification has no answer").isEqualTo(3);
            assertThat(answers.getJSONObject(0).getInt("id")).isEqualTo(7);
            assertThat(answers.getJSONObject(1).getJSONObject("error").getInt("code")).isEqualTo(-32600);
            assertThat(answers.getJSONObject(2).getInt("id")).isEqualTo(8);
        }
        for (String version : new String[]{"2025-06-18", "2025-11-25"}) {
            assertThat(new JSONObject(body(two, version)).getJSONObject("error").getString("message")).contains(version);
        }
        assertThat(body("[" + told + "]", null)).as("nothing to say back").isNull();
        assertThat(new JSONObject(body("[]", null)).getJSONObject("error").getInt("code")).isEqualTo(-32600);
        String most = String.join(",", java.util.Collections.nCopies(McpProtocol.MOST_IN_ARRAY, ping.formatted(1)));
        assertThat(new org.json.JSONArray(body("[" + most + "]", null)).length()).isEqualTo(McpProtocol.MOST_IN_ARRAY);
        assertThat(new JSONObject(body("[" + most + "," + told + "]", null)).getJSONObject("error").getInt("code")).isEqualTo(-32600);
        assertThat(new JSONObject(body("[", null)).getJSONObject("error").getInt("code")).isEqualTo(-32700);
    }

    @Test
    @DisplayName("tools/list carries schemas and the readOnlyHint annotation")
    void toolsListAnnotated() {
        JSONObject r = handle("{\"jsonrpc\":\"2.0\",\"id\":2,\"method\":\"tools/list\"}",
                tools(new AtomicReference<>()));
        JSONObject echo = r.getJSONObject("result").getJSONArray("tools").getJSONObject(0);
        assertThat(echo.getString("name")).isEqualTo("echo");
        assertThat(echo.getJSONObject("inputSchema").getString("type")).isEqualTo("object");
        assertThat(echo.has("outputSchema")).isTrue();
        // the read-only guarantee lives IN the protocol
        JSONObject ann = echo.getJSONObject("annotations");
        assertThat(ann.getBoolean("readOnlyHint")).isTrue();
        assertThat(ann.getBoolean("destructiveHint")).isFalse();
    }

    @Test
    @DisplayName("tools/call passes arguments and returns text AND structuredContent")
    void toolsCallStructured() {
        AtomicReference<JSONObject> sawArgs = new AtomicReference<>();
        JSONObject r = handle("{\"jsonrpc\":\"2.0\",\"id\":3,\"method\":\"tools/call\","
                + "\"params\":{\"name\":\"echo\",\"arguments\":{\"file\":\"cart.js\"}}}",
                tools(sawArgs));
        // the handler received the arguments
        assertThat(sawArgs.get().getString("file")).isEqualTo("cart.js");
        JSONObject result = r.getJSONObject("result");
        assertThat(result.getBoolean("isError")).isFalse();
        assertThat(result.getJSONArray("content").getJSONObject(0).getString("text"))
                .isEqualTo("ok");
        // the programmatic face: structuredContent, typed
        assertThat(result.getJSONObject("structuredContent").getString("got"))
                .isEqualTo("cart.js");
    }

    @Test
    @DisplayName("Missing arguments default to an empty object, never null")
    void missingArgumentsAreEmpty() {
        AtomicReference<JSONObject> sawArgs = new AtomicReference<>();
        handle("{\"jsonrpc\":\"2.0\",\"id\":4,\"method\":\"tools/call\","
                + "\"params\":{\"name\":\"echo\"}}", tools(sawArgs));
        assertThat(sawArgs.get()).isNotNull();
        assertThat(sawArgs.get().optString("file", "")).isEmpty();
    }

    @Test
    @DisplayName("A handler throw is an isError RESULT, not a protocol error")
    void handlerThrowIsResult() {
        JSONObject r = handle("{\"jsonrpc\":\"2.0\",\"id\":5,\"method\":\"tools/call\","
                + "\"params\":{\"name\":\"boom\"}}", tools(new AtomicReference<>()));
        assertThat(r.has("error")).isFalse();
        assertThat(r.getJSONObject("result").getBoolean("isError")).isTrue();
        assertThat(r.getJSONObject("result").getJSONArray("content")
                .getJSONObject(0).getString("text")).contains("kaboom");
    }

    @Test
    @DisplayName("An unknown tool is -32602, an unknown method -32601, bad JSON -32700")
    void refusals() {
        JSONObject badTool = handle("{\"jsonrpc\":\"2.0\",\"id\":6,\"method\":\"tools/call\","
                + "\"params\":{\"name\":\"ghost\"}}", tools(new AtomicReference<>()));
        assertThat(badTool.getJSONObject("error").getInt("code")).isEqualTo(-32602);
        JSONObject badMethod = handle("{\"jsonrpc\":\"2.0\",\"id\":7,\"method\":\"do/it\"}",
                tools(new AtomicReference<>()));
        assertThat(badMethod.getJSONObject("error").getInt("code")).isEqualTo(-32601);
        JSONObject parse = handle("{not json", tools(new AtomicReference<>()));
        assertThat(parse.getJSONObject("error").getInt("code")).isEqualTo(-32700);
    }

    @Test
    @DisplayName("A notification (no id) answers null — nothing sent back")
    void notificationIsSilent() {
        assertThat(McpProtocol.handle(
                "{\"jsonrpc\":\"2.0\",\"method\":\"notifications/initialized\"}",
                tools(new AtomicReference<>()), "9.9.9")).isNull();
        assertThat(McpProtocol.handle(
                "{\"jsonrpc\":\"2.0\",\"method\":\"whatever\"}",
                tools(new AtomicReference<>()), "9.9.9")).isNull();
    }
}
