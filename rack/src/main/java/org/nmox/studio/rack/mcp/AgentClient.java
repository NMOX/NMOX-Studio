package org.nmox.studio.rack.mcp;

import java.util.List;

/**
 * A program that can be given the Agent Port: where it keeps its list of
 * servers, and how an entry is written there. Each form was read in that
 * program's own documentation; the tutorial names the page and the day
 * beside it, and a program whose form could not be confirmed there is left
 * out. {@code AgentClientsGateTest} holds the tutorial's blocks and these to
 * the same words.
 *
 * @param name what the program calls itself; null is every other one
 * @param file where the text goes, as a person looks for it
 */
record AgentClient(String name, String file, String form) {

    /** The form most programs read comes first. */
    static final List<AgentClient> ALL = List.of(
            new AgentClient(null, ".mcp.json", """
                    {
                      "mcpServers": {
                        "nmox-studio": {
                          "type": "http",
                          "url": "%s",
                          "headers": { "Authorization": "Bearer %s" }
                        }
                      }
                    }"""),
            new AgentClient("VS Code", "~/.copilot/mcp-config.json", """
                    {
                      "mcpServers": {
                        "nmox-studio": {
                          "type": "http",
                          "url": "%s",
                          "headers": { "Authorization": "Bearer %s" },
                          "tools": ["*"]
                        }
                      }
                    }"""),
            new AgentClient("Codex", "~/.codex/config.toml", """
                    [mcp_servers.nmox-studio]
                    url = "%s"
                    http_headers = { "Authorization" = "Bearer %s" }"""),
            new AgentClient("Gemini CLI", "~/.gemini/settings.json", """
                    {
                      "mcpServers": {
                        "nmox-studio": {
                          "httpUrl": "%s",
                          "headers": { "Authorization": "Bearer %s" }
                        }
                      }
                    }"""),
            new AgentClient("Zed", "settings.json", """
                    {
                      "context_servers": {
                        "nmox-studio": {
                          "url": "%s",
                          "headers": { "Authorization": "Bearer %s" }
                        }
                      }
                    }"""),
            new AgentClient("opencode", "opencode.jsonc", """
                    {
                      "mcp": {
                        "servers": {
                          "nmox-studio": {
                            "type": "remote",
                            "url": "%s",
                            "oauth": false,
                            "headers": { "Authorization": "Bearer %s" }
                          }
                        }
                      }
                    }"""));

    /** The entry as it is pasted. */
    String entry(String url, String token) {
        return form.formatted(url, token);
    }
}
