package org.nmox.studio.rack.engine;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.nmox.studio.rack.engine.KvasirClient.CodeQuestion;
import org.nmox.studio.rack.engine.KvasirClient.FailureContext;
import org.nmox.studio.rack.engine.KvasirClient.LocalProbe;
import org.nmox.studio.rack.engine.KvasirClient.Turn;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * KVASIR's own-model provider against a REAL model server (ledger 148),
 * where {@link KvasirLocalWireTest} has a stand-in of ours: Ollama, and
 * llama.cpp's own server with a key. A small model answers, so what it
 * says is worth nothing and is not judged; that the product's request is
 * one these servers take, and their answer one the product reads, is.
 *
 * <p>Skipped unless {@code -Dnmox.model.live=host:port} names a server;
 * {@code scripts/live.sh ollama} and {@code scripts/live.sh llama-server}
 * start one. The model's name comes from the file
 * {@code -Dnmox.live.modelFile=…} names, or from {@code -Dnmox.live.model=…},
 * and the key, where the server wants one, from the file
 * {@code -Dnmox.live.passwordFile=…} names.
 */
@EnabledIfSystemProperty(named = "nmox.model.live", matches = ".+:\\d+")
class KvasirLocalLiveTest {

    private static final String BASE = "http://" + System.getProperty("nmox.model.live") + "/v1";

    private final KvasirClient client = new KvasirClient(KvasirClient.httpTransport(), () -> KvasirProvider.LOCAL);

    private static String inFile(String property, String otherwise) {
        String file = System.getProperty(property, "");
        try {
            return file.isEmpty() ? otherwise : Files.readString(Path.of(file), StandardCharsets.UTF_8).strip();
        } catch (IOException e) {
            throw new AssertionError("the file that " + property + " names could not be read", e);
        }
    }

    private static String model() {
        return inFile("nmox.live.modelFile", System.getProperty("nmox.live.model", ""));
    }

    private static char[] key() {
        return inFile("nmox.live.passwordFile", "").toCharArray();
    }

    @BeforeEach
    void asAPersonSetsItUp() {
        KvasirProvider.resetForTest();
        assertThat(KvasirLocal.save(BASE, model(), "")).isEmpty();
    }

    @AfterEach
    void forget() {
        KvasirProvider.resetForTest();
    }

    @Test
    @DisplayName("live: Test Connection says which model answered")
    void testConnection() {
        LocalProbe probe = KvasirClient.testLocal(BASE, model(), key());
        System.out.println("[live] Test Connection: " + probe.sentence());
        assertThat(probe.ok()).as(probe.sentence()).isTrue();
        assertThat(probe.sentence()).contains(System.getProperty("nmox.model.live"));
    }

    @Test
    @DisplayName("live: a failure is explained, a question about code is answered, and a conversation goes on")
    void everyWayToAsk() throws IOException {
        FailureContext failure = new FailureContext("IGNITION", "node server.js", 1,
                List.of("Error: listen EADDRINUSE: address already in use :::3000"), "shop", 412);
        List<String> answers = new ArrayList<>();
        answers.add(client.explain(failure, KvasirClient.MODEL_HAIKU, key()));
        answers.add(client.ask(new CodeQuestion("add.js", "JavaScript", "const add = (a, b) => a + b;", "What does this do?"),
                KvasirClient.MODEL_HAIKU, key()));
        List<Turn> turns = List.of(new Turn("user", "Name a colour."), new Turn("assistant", "Blue."),
                new Turn("user", "Name another \u2014 \u00fcber \u4f60\u597d."));
        answers.add(client.converse(turns, KvasirClient.MODEL_HAIKU, key()));
        for (String answer : answers) {
            System.out.println("[live] answered " + answer.length() + " characters");
            assertThat(answer).isNotBlank();
        }
        assertThat(client.answeredElsewhere()).as("the server that was asked is the one that is set").isEmpty();
    }

    @Test
    @DisplayName("live: a model the server does not have is refused with the server's words, or the answer names the one that did answer")
    void aModelItDoesNotHave() {
        LocalProbe probe = KvasirClient.testLocal(BASE, "nmox-no-such-model", key());
        System.out.println("[live] a model it does not have: " + probe.ok() + ": " + probe.sentence());
        if (System.getProperty("nmox.live.modelFile") != null) {
            assertThat(probe.ok()).as(probe.sentence()).isFalse();
            assertThat(probe.sentence()).contains("404", "nmox-no-such-model", "The server said:");
        } else {
            assertThat(probe.ok()).as("this server holds one model and answers with it: " + probe.sentence()).isTrue();
        }
    }
}
