package org.nmox.studio.rack.mcp;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;
import org.json.JSONObject;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * LAW: every agent the window offers has a row in the tutorial, in every
 * language, with the file, the page its form was read on and the day; and
 * the entry the window shows carries the address and the token whole.
 */
class AgentClientsGateTest {

    private static final String URL = "http://127.0.0.1:50123/mcp";
    private static final String TOKEN = "a1b2c3d4e5f60718293a4b5c6d7e8f90";

    @Test
    @DisplayName("each entry holds the address and the token, in a form that can be read")
    void entries() {
        for (AgentClient client : AgentClient.ALL) {
            String entry = client.entry(URL, TOKEN);
            assertThat(entry).as(String.valueOf(client.name())).contains("nmox-studio", "\"" + URL + "\"", "\"Bearer " + TOKEN + "\"").doesNotContain("%");
            if (client.file().endsWith(".toml")) {
                assertThat(entry.lines()).containsExactly("[mcp_servers.nmox-studio]", "url = \"" + URL + "\"",
                        "http_headers = { \"Authorization\" = \"Bearer " + TOKEN + "\" }");
            } else {
                JSONObject at = new JSONObject(entry);
                while (!at.has("nmox-studio")) {
                    assertThat(at.length()).as(entry).isEqualTo(1);
                    at = at.getJSONObject(at.keys().next());
                }
                JSONObject server = at.getJSONObject("nmox-studio");
                assertThat(server.has("httpUrl") ? server.getString("httpUrl") : server.getString("url")).isEqualTo(URL);
                assertThat(server.getJSONObject("headers").getString("Authorization")).isEqualTo("Bearer " + TOKEN);
            }
        }
        assertThat(AgentClient.ALL.get(0).name()).as("the form most agents read stands there first").isNull();
    }

    @Test
    @DisplayName("the tutorial names each of them in every language, with its file, a page and a date")
    void documented() throws Exception {
        List<Path> pages;
        try (Stream<Path> all = Files.list(Path.of("../docs/tutorials"))) {
            pages = all.filter(p -> p.getFileName().toString().matches("agent-port(\\.\\w+)?\\.md")).toList();
        }
        assertThat(pages).hasSize(15);
        for (Path page : pages) {
            String text = Files.readString(page);
            for (String version : McpProtocol.VERSIONS) {
                assertThat(text).as(page + " names the versions the port speaks").contains(version);
            }
            for (AgentClient client : AgentClient.ALL.subList(1, AgentClient.ALL.size())) {
                assertThat(text.lines().filter(line -> line.startsWith("| " + client.name() + " |"))).as(page + ", " + client.name()).singleElement().asString()
                        .contains("`" + client.file() + "`").containsPattern("<https://[^>]+> \\| 20\\d\\d-\\d\\d-\\d\\d \\|");
            }
        }
    }
}
