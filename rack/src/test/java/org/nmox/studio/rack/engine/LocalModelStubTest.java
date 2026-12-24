package org.nmox.studio.rack.engine;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.PrintStream;
import java.net.InetAddress;
import java.nio.charset.StandardCharsets;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.nmox.studio.rack.engine.KvasirClient.Turn;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * The walk aid is itself held to what it is for: KVASIR's production
 * transport gets an answer from it, the answer says how much it was sent,
 * and its log never holds a key.
 */
class LocalModelStubTest {

    private final ByteArrayOutputStream printed = new ByteArrayOutputStream();

    @BeforeEach
    @AfterEach
    void reset() {
        KvasirProvider.resetForTest();
    }

    private LocalModelStub stub(int delaySeconds, String requiredKey) throws IOException {
        return new LocalModelStub(InetAddress.getByName("127.0.0.1"), 0, delaySeconds, requiredKey,
                new PrintStream(printed, true, StandardCharsets.UTF_8));
    }

    private String log() {
        return printed.toString(StandardCharsets.UTF_8);
    }

    @Test
    @DisplayName("the production transport is answered: two sentences, with the number of characters that were sent")
    void answersLikeAChatServer() throws IOException {
        try (LocalModelStub stub = stub(0, "")) {
            String base = "http://127.0.0.1:" + stub.port() + "/v1";
            assertThat(KvasirLocal.save(base, "any-name", "")).isEmpty();
            KvasirClient client = new KvasirClient(KvasirClient.httpTransport(), () -> KvasirProvider.LOCAL);
            String text = client.converse(List.of(new Turn("user", "why did npm test fail?")), "any-name", null);

            java.util.regex.Matcher said = java.util.regex.Pattern
                    .compile("your request was (\\d+) characters long").matcher(text);
            assertThat(said.find()).as(text).isTrue();
            int characters = Integer.parseInt(said.group(1));
            assertThat(characters).as("the envelope and the question").isGreaterThan("why did npm test fail?".length());
            assertThat(text).isEqualTo(LocalModelStub.explanation(characters));
            assertThat(text.split("\\. ")).as("two sentences").hasSize(2);
            assertThat(KvasirClient.testLocal(base, "any-name", null).ok()).isTrue();
            assertThat(log()).contains("POST /v1/chat/completions | " + characters + " characters | "
                    + "no Authorization header");
        }
    }

    @Test
    @DisplayName("THE LOG NEVER HOLDS A KEY: it says whether one came and whether it was the expected one, and nothing of its value")
    void theLogNeverHoldsAKey() throws IOException {
        try (LocalModelStub open = stub(0, ""); LocalModelStub locked = stub(0, "sk-EXPECTED")) {
            assertThat(KvasirClient.testLocal("http://127.0.0.1:" + open.port(), "m", "sk-SENT-ANYWAY".toCharArray())
                    .ok()).isTrue();
            String lockedBase = "http://127.0.0.1:" + locked.port();
            assertThat(KvasirClient.testLocal(lockedBase, "m", "sk-EXPECTED".toCharArray()).ok()).isTrue();
            assertThat(KvasirClient.testLocal(lockedBase, "m", "sk-WRONG".toCharArray()).ok())
                    .as("a wrong key is a 401").isFalse();
            assertThat(KvasirClient.testLocal(lockedBase, "m", null).ok()).as("no key is a 401").isFalse();
        }
        assertThat(log()).doesNotContain("sk-").doesNotContain("Bearer")
                .contains("an Authorization header (value not shown)")
                .contains("the expected key")
                .contains("an Authorization header that is NOT the expected key")
                .contains("no Authorization header");
    }

    @Test
    @DisplayName("it listens on this machine only: an address that is not loopback is refused before any socket is bound")
    void loopbackOnly() {
        assertThatThrownBy(() -> new LocalModelStub(InetAddress.getByAddress(new byte[]{10, 0, 0, 1}), 0, 0, "",
                new PrintStream(printed, true, StandardCharsets.UTF_8)))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new LocalModelStub(InetAddress.getByAddress(new byte[4]), 0, 0, "",
                new PrintStream(printed, true, StandardCharsets.UTF_8)))
                .as("0.0.0.0 would listen on every interface").isInstanceOf(IllegalArgumentException.class);
    }
}
