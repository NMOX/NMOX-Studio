package org.nmox.studio.rack.mcp;

import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.util.List;
import java.util.prefs.Preferences;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/** A refused save of the token that replaces a possibly leaked one. */
class GivenUpTokenTest {

    @Test
    @DisplayName("a token given up because its port was taken does not unlock the new port after the next start")
    void theGivenUpTokenStaysGivenUp() throws Exception {
        AgentPortKeepTest.MapSecrets keychain = new AgentPortKeepTest.MapSecrets() {
            @Override
            public void save(String key, char[] value, String description) {
                // refused: the keychain keeps what it had; the product's own store holds the new one in memory
            }
        };
        keychain.durable = false;
        Preferences prefs = new AgentPortKeepTest.MemoryPreferences();
        String old = AgentPort.newToken();
        keychain.map.put(AgentPortKeep.TOKEN_KEY, old.toCharArray());
        AgentPort first = null;
        AgentPort second = null;
        try (ServerSocket squatter = new ServerSocket()) {
            squatter.bind(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0));
            prefs.putInt(AgentPortKeep.PORT, squatter.getLocalPort());
            prefs.putBoolean(AgentPortKeep.KEEP, true);
            AgentPortKeep.Started s = new AgentPortKeep(prefs, keychain).start(new McpTools(List.of()), "t");
            first = s.port();
            assertThat(old.equals(first.token())).as("control: this session has a new one").isFalse();
            first.stop();
            assertThat(s.kept()).as("and the person is told that it does not last").isFalse();
            // the next start of the app: memory is gone, keychain and preferences stay
            keychain.durable = true;
            AgentPortKeep.Started next = new AgentPortKeep(prefs, keychain).start(new McpTools(List.of()), "t");
            second = next.port();
            assertThat(old.equals(second.token())).as("the token that was given up unlocks the new port").isFalse();
        } finally {
            if (first != null) {
                first.stop();
            }
            if (second != null) {
                second.stop();
            }
        }
    }
}
