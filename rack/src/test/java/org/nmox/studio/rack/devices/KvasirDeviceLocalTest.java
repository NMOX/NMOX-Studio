package org.nmox.studio.rack.devices;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.nmox.studio.rack.engine.KvasirClient;
import org.nmox.studio.rack.engine.KvasirClient.FailureContext;
import org.nmox.studio.rack.engine.KvasirLocal;
import org.nmox.studio.rack.engine.KvasirLocalFixture;
import org.nmox.studio.rack.engine.KvasirProvider;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The KVASIR device with the user's own model server picked: EXPLAIN
 * passes the key gate with no key (the one provider that needs none),
 * stops at a setup gate while no server is named, still stops at consent,
 * and shows a failed send as the sentence the user can act on. Nothing
 * here opens a socket.
 */
class KvasirDeviceLocalTest {

    /** Records what was posted and replays a chat-completions answer (or throws). */
    private static final class Spy implements KvasirClient.Transport {

        final List<String> urls = new ArrayList<>();
        final List<String> bodies = new ArrayList<>();
        final List<String> keys = new ArrayList<>();
        IOException toThrow;

        @Override
        public String post(String url, String jsonBody, char[] apiKey) throws IOException {
            urls.add(url);
            bodies.add(jsonBody);
            keys.add(apiKey == null ? null : new String(apiKey));
            if (toThrow != null) {
                throw toThrow;
            }
            return new JSONObject().put("choices", new JSONArray().put(new JSONObject().put("message",
                    new JSONObject().put("role", "assistant").put("content", "The port is taken. Stop the other server.")))).toString();
        }
    }

    @BeforeEach
    @AfterEach
    void reset() {
        KvasirLocalFixture.forgetEverything();
    }

    private static KvasirDevice wired(Spy spy, char[] key) {
        KvasirProvider.remember(KvasirProvider.LOCAL);
        KvasirDevice device = new KvasirDevice();
        device.client = new KvasirClient(spy, () -> KvasirProvider.LOCAL);
        device.failureSource = () -> Optional.of(
                new FailureContext("VERITAS", "npm test", 1, List.of("FAIL"), "app", 100));
        device.keySource = () -> key == null ? null : key.clone();
        return device;
    }

    @Test
    @DisplayName("NO KEY IS NOT A REFUSAL: with a server named and no key, EXPLAIN posts to it, keyless, and shows the answer")
    void aKeylessConsultGoesThrough() {
        assertThat(KvasirLocal.save("http://localhost:11434/v1", "qwen2.5-coder:7b", "")).isEmpty();
        Spy spy = new Spy();
        String status = wired(spy, null).consult(true);

        assertThat(status).contains("The port is taken.");
        assertThat(spy.urls).containsExactly("http://localhost:11434/v1/chat/completions");
        assertThat(spy.keys).as("no key was handed to the transport").containsExactly((String) null);
        assertThat(new JSONObject(spy.bodies.get(0)).getString("model")).isEqualTo("qwen2.5-coder:7b");
        assertThat(wired(new Spy(), new char[0]).consult(true)).contains("The port is taken.");
    }

    @Test
    @DisplayName("SETUP GATE: no server named means no post, and the LCD says to press KEY… to name one")
    void noServerNoPost() {
        Spy spy = new Spy();
        String status = wired(spy, null).consult(true);
        assertThat(status).isEqualTo(KvasirDevice.NO_SERVER).contains("NO MODEL SERVER SET");
        assertThat(spy.urls).isEmpty();

        assertThat(wired(spy, "sk-has-a-key".toCharArray()).consult(true))
                .as("a key does not make up for a missing address").isEqualTo(KvasirDevice.NO_SERVER);
        assertThat(spy.urls).isEmpty();
    }

    @Test
    @DisplayName("SETUP GATE: a stored address edited into plain http to another machine posts nothing")
    void aLeakingStoredAddressPostsNothing() {
        assertThat(KvasirLocal.save("http://localhost:11434/v1", "llama3.2", "")).isEmpty();
        KvasirLocalFixture.storeRawAddress("http://models.example.com/v1");
        Spy spy = new Spy();
        assertThat(wired(spy, "sk-SECRET".toCharArray()).consult(true)).isEqualTo(KvasirDevice.NO_SERVER);
        assertThat(spy.urls).isEmpty();
    }

    @Test
    @DisplayName("CONSENT GATE: a server on this machine is still asked about; no consent, no post")
    void consentStillGates() {
        assertThat(KvasirLocal.save("http://localhost:11434/v1", "llama3.2", "")).isEmpty();
        Spy spy = new Spy();
        assertThat(wired(spy, null).consult(false)).contains("NEEDS YOUR OK");
        assertThat(spy.urls).isEmpty();
    }

    @Test
    @DisplayName("a stored key rides to the transport as the key, and only there")
    void aStoredKeyIsHandedOver() {
        assertThat(KvasirLocal.save("https://gateway.example.com/v1", "m", "")).isEmpty();
        Spy spy = new Spy();
        wired(spy, "sk-gw".toCharArray()).consult(true);
        assertThat(spy.keys).containsExactly("sk-gw");
        assertThat(spy.urls.get(0)).doesNotContain("sk-gw");
        assertThat(spy.bodies.get(0)).doesNotContain("sk-gw");
    }

    @Test
    @DisplayName("a failed send shows ITS sentence on the LCD, wrapped to the LCD's width, not the one-line OFFLINE")
    void aFailureShowsItsSentence() {
        assertThat(KvasirLocal.save("http://localhost:11434/v1", "llama3.2", "")).isEmpty();
        Spy spy = new Spy();
        spy.toThrow = new IOException("Nothing is listening at localhost:11434. Is your model server running?");
        String status = wired(spy, null).consult(true);

        assertThat(status).doesNotContain("OFFLINE");
        assertThat(status.replace('\n', ' '))
                .isEqualTo("Nothing is listening at localhost:11434. Is your model server running?");
        assertThat(status.split("\n")).allSatisfy(line ->
                assertThat(line.length()).isLessThanOrEqualTo(KvasirDevice.LCD_COLUMNS));
        assertThat(status.split("\n").length).isGreaterThan(1);
    }

    @Test
    @DisplayName("wrapForLcd breaks at spaces only, keeps every word, and leaves a word longer than the line whole")
    void wrapForLcd() {
        assertThat(KvasirDevice.wrapForLcd("short")).isEqualTo("short");
        assertThat(KvasirDevice.wrapForLcd("  two   words  ")).isEqualTo("two words");
        String longWord = "x".repeat(KvasirDevice.LCD_COLUMNS + 10);
        assertThat(KvasirDevice.wrapForLcd("a " + longWord + " b")).isEqualTo("a\n" + longWord + "\nb");
        String exact = "a".repeat(27) + " " + "b".repeat(28);
        assertThat(exact.length()).isEqualTo(KvasirDevice.LCD_COLUMNS);
        assertThat(KvasirDevice.wrapForLcd(exact)).as("a line of exactly the width is one line").isEqualTo(exact);
        assertThat(KvasirDevice.wrapForLcd(exact + "c")).isEqualTo("a".repeat(27) + "\n" + "b".repeat(28) + "c");
    }

    @Test
    @DisplayName("the KEY… dialog asks for the own-model key as optional, and the hosted prompts are unchanged")
    void keyPrompt() {
        assertThat(KvasirDevice.keyPrompt(KvasirProvider.LOCAL)).isEqualTo(
                "API key for your own model server, only if it asks for one (stored in the OS keychain):");
        assertThat(KvasirDevice.keyPrompt(KvasirProvider.ANTHROPIC)).contains("Claude").contains("keychain");
        assertThat(KvasirDevice.depthNames(KvasirProvider.Depth.FAST)).endsWith("your own");
    }
}
