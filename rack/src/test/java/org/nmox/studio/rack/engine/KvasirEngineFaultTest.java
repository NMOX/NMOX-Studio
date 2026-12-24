package org.nmox.studio.rack.engine;

import java.io.IOException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * No engine lets a fault out. Each of the four engines is what a window
 * waits on: the Ask dialog shows "Thinking…" with its input off until the
 * engine hands back a result. They caught {@link IOException} only, so a
 * {@link RuntimeException} from reading the answer (measured 2026-12-23:
 * StringIndexOutOfBounds from one odd letter in a model's thinking) left
 * the window like that for good. Every entry point now ends in a sentence.
 *
 * <p>The seam that throws here is the transport, standing for any code an
 * ask runs through: the fault's own message must not be repeated, because
 * what such a message quotes can be a piece of the answer or of a header.
 */
class KvasirEngineFaultTest {

    private static final String FAULT = "KVASIR could not answer: the answer could not be read. "
            + "That is a fault in this app, not in your question; asking again may work.";

    /** What a parser bug looks like from an engine: a runtime exception out of the send. */
    private static final KvasirClient.Transport BROKEN = (url, body, key) -> {
        throw new StringIndexOutOfBoundsException("begin 7, end 3, length 48: sk-NOT-TO-BE-SHOWN");
    };

    private KvasirClient client;

    @BeforeEach
    void aHostedProviderWithAKey() {
        KvasirProvider.resetForTest();
        client = new KvasirClient(BROKEN, () -> KvasirProvider.ANTHROPIC);
    }

    @AfterEach
    void forget() {
        KvasirProvider.resetForTest();
    }

    private static char[] key() {
        return "test-key".toCharArray();
    }

    @Test
    @DisplayName("ASK: a fault while answering comes back as a FAILED result with a sentence, the conversation unchanged and ready for another ask")
    void askReturnsASentence() {
        AskKvasirEngine engine = new AskKvasirEngine(client, KvasirEngineFaultTest::key, convo -> true);
        KvasirConversation convo = new KvasirConversation(
                new KvasirClient.CodeQuestion("a.js", "text/javascript", "let x = 1", "what is x?"));

        AskKvasirEngine.Result r = engine.converse(convo, "what is x?", "");

        assertThat(r.status()).isEqualTo(AskKvasirEngine.Status.FAILED);
        assertThat(r.text()).isEqualTo(FAULT).doesNotContain("sk-NOT-TO-BE-SHOWN");
        assertThat(convo.exchanges()).as("nothing was recorded").isZero();
        assertThat(convo.canAsk()).isTrue();
    }

    @Test
    @DisplayName("ASK: a fault in the consent prompt or the key store is a sentence too, and the pin it was asked under is released")
    void aFaultBeforeTheSendIsASentenceToo() {
        KvasirConversation convo = new KvasirConversation(
                new KvasirClient.CodeQuestion("a.js", "text/javascript", "let x = 1", "?"));
        AskKvasirEngine consentBroke = new AskKvasirEngine(client, KvasirEngineFaultTest::key, c -> {
            throw new IllegalStateException("prompt");
        });
        assertThat(consentBroke.converse(convo, "?", "").text()).isEqualTo(FAULT);
        AskKvasirEngine keyBroke = new AskKvasirEngine(client, () -> {
            throw new IllegalStateException("keyring");
        }, c -> true);
        assertThat(keyBroke.converse(convo, "?", "").text()).isEqualTo(FAULT);
        assertThat(KvasirPin.held()).as("no reading of the settings is left held on this thread").isNull();
    }

    @Test
    @DisplayName("EDIT, COMPLETE and COMMIT MESSAGE: each hands back FAILED with the same sentence and proposes nothing")
    void theOtherThreeEnginesReturnASentence() {
        KvasirEditEngine.Proposal edit = new KvasirEditEngine(client, KvasirEngineFaultTest::key, r -> true)
                .propose(new KvasirEdit.EditRequest("a.js", "text/javascript", "let x = 1", "rename x"), "");
        assertThat(edit.status()).isEqualTo(KvasirEditEngine.Status.FAILED);
        assertThat(edit.message()).isEqualTo(FAULT);
        assertThat(edit.replacement()).isNull();

        KvasirCompleteEngine.Proposal complete = new KvasirCompleteEngine(client, KvasirEngineFaultTest::key, r -> true)
                .propose(new KvasirComplete.CompletionRequest("a.js", "text/javascript", "let x = ", "", false),
                        "let x = ", "");
        assertThat(complete.status()).isEqualTo(KvasirCompleteEngine.Status.FAILED);
        assertThat(complete.message()).isEqualTo(FAULT);
        assertThat(complete.insertion()).isNull();

        KvasirCommitEngine.Draft draft = new KvasirCommitEngine(client, KvasirEngineFaultTest::key, project -> true)
                .draft("app", "1 file changed", "diff --git a/x b/x\n+y", "");
        assertThat(draft.status()).isEqualTo(KvasirCommitEngine.Status.FAILED);
        assertThat(draft.message()).isEqualTo(FAULT);
    }

    @Test
    @DisplayName("a server's refusal is still the server's sentence: the fault path takes nothing from the refusals an ask is built to give")
    void anIoRefusalKeepsItsOwnWords() {
        KvasirClient refusing = new KvasirClient((url, body, key) -> {
            throw new IOException("the API said no");
        }, () -> KvasirProvider.ANTHROPIC);
        AskKvasirEngine engine = new AskKvasirEngine(refusing, KvasirEngineFaultTest::key, convo -> true);
        AskKvasirEngine.Result r = engine.converse(new KvasirConversation(
                new KvasirClient.CodeQuestion("a.js", "text/javascript", "let x = 1", "?")), "?", "");
        assertThat(r.text()).isEqualTo("KVASIR could not answer: the API said no");
    }
}
