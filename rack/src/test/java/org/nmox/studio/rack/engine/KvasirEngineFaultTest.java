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

    /** The request had been handed to the transport: there may have been an answer, and it could not be read. */
    private static final String FAULT = "KVASIR could not answer: the answer could not be read. "
            + "That is a fault in this app, not in your question; asking again may work.";
    /** Nothing had been handed to the transport: saying "the answer" would be untrue. */
    private static final String UNSENT = "KVASIR did not ask: something failed in this app before anything "
            + "was sent. That is a fault in this app, not in your question; asking again may work.";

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
    @DisplayName("ASK: a fault in the consent prompt or the key store is a sentence too, ITS OWN: it says nothing was sent, never that an answer could not be read; and the pin it was asked under is released")
    void aFaultBeforeTheSendIsASentenceToo() {
        KvasirConversation convo = new KvasirConversation(
                new KvasirClient.CodeQuestion("a.js", "text/javascript", "let x = 1", "?"));
        AskKvasirEngine consentBroke = new AskKvasirEngine(client, KvasirEngineFaultTest::key, c -> {
            throw new IllegalStateException("prompt");
        });
        assertThat(consentBroke.converse(convo, "?", "").text()).isEqualTo(UNSENT);
        AskKvasirEngine keyBroke = new AskKvasirEngine(client, () -> {
            throw new IllegalStateException("keyring");
        }, c -> true);
        assertThat(keyBroke.converse(convo, "?", "").text()).isEqualTo(UNSENT);
        assertThat(client.sends()).as("the client handed nothing to its transport").isZero();
        assertThat(KvasirPin.held()).as("no reading of the settings is left held on this thread").isNull();
    }

    @Test
    @DisplayName("WHICH SENTENCE FOR WHICH CASE: the same engine says 'nothing was sent' for a fault before the send and 'the answer could not be read' for one after it, and the two constants are those sentences")
    void theSentenceFollowsTheSend() {
        assertThat(KvasirClient.FAULT_AFTER_SEND).isEqualTo(FAULT);
        assertThat(KvasirClient.FAULT_BEFORE_SEND).isEqualTo(UNSENT).contains("before anything was sent");
        KvasirConversation convo = new KvasirConversation(
                new KvasirClient.CodeQuestion("a.js", "text/javascript", "let x = 1", "?"));
        boolean[] consentBreaks = {true};
        AskKvasirEngine engine = new AskKvasirEngine(client, KvasirEngineFaultTest::key, c -> {
            if (consentBreaks[0]) {
                throw new IllegalStateException("prompt");
            }
            return true;
        });

        assertThat(engine.converse(convo, "?", "").text()).isEqualTo(UNSENT);
        assertThat(client.sends()).isZero();
        consentBreaks[0] = false;
        assertThat(engine.converse(convo, "?", "").text()).as("the transport was called, and threw").isEqualTo(FAULT);
        assertThat(client.sends()).isEqualTo(1);
        consentBreaks[0] = true;
        assertThat(engine.converse(convo, "?", "").text())
                .as("a send by an EARLIER ask does not make this one 'sent'").isEqualTo(UNSENT);
    }

    /** A client whose send overflows the stack: an Error, and not one of the fatal ones. */
    private static KvasirClient overflowing() {
        return new KvasirClient((url, body, key) -> {
            throw new StackOverflowError();
        }, () -> KvasirProvider.ANTHROPIC);
    }

    // One test per engine: each has its own catch, and a test that walked
    // all four would stop at the first one broken and say nothing of the rest.

    @Test
    @DisplayName("A STACK OVERFLOW IS A SENTENCE TOO, in Ask: an Error that is not fatal comes back as FAILED, not out of the engine")
    void aStackOverflowIsASentenceInAsk() {
        AskKvasirEngine.Result ask = new AskKvasirEngine(overflowing(), KvasirEngineFaultTest::key, convo -> true)
                .converse(new KvasirConversation(
                        new KvasirClient.CodeQuestion("a.js", "text/javascript", "let x = 1", "?")), "?", "");
        assertThat(ask.status()).isEqualTo(AskKvasirEngine.Status.FAILED);
        assertThat(ask.text()).isEqualTo(FAULT);
    }

    @Test
    @DisplayName("A STACK OVERFLOW IS A SENTENCE TOO, in Edit")
    void aStackOverflowIsASentenceInEdit() {
        KvasirEditEngine.Proposal edit = new KvasirEditEngine(overflowing(), KvasirEngineFaultTest::key, r -> true)
                .propose(new KvasirEdit.EditRequest("a.js", "text/javascript", "let x = 1", "rename x"), "");
        assertThat(edit.status()).isEqualTo(KvasirEditEngine.Status.FAILED);
        assertThat(edit.message()).isEqualTo(FAULT);
    }

    @Test
    @DisplayName("A STACK OVERFLOW IS A SENTENCE TOO, in Complete")
    void aStackOverflowIsASentenceInComplete() {
        KvasirCompleteEngine.Proposal complete = new KvasirCompleteEngine(overflowing(), KvasirEngineFaultTest::key,
                r -> true).propose(new KvasirComplete.CompletionRequest("a.js", "text/javascript", "let x = ", "",
                        false), "let x = ", "");
        assertThat(complete.status()).isEqualTo(KvasirCompleteEngine.Status.FAILED);
        assertThat(complete.message()).isEqualTo(FAULT);
    }

    @Test
    @DisplayName("A STACK OVERFLOW IS A SENTENCE TOO, in the commit draft")
    void aStackOverflowIsASentenceInTheCommitDraft() {
        KvasirCommitEngine.Draft draft = new KvasirCommitEngine(overflowing(), KvasirEngineFaultTest::key,
                project -> true).draft("app", "1 file changed", "diff --git a/x b/x\n+y", "");
        assertThat(draft.status()).isEqualTo(KvasirCommitEngine.Status.FAILED);
        assertThat(draft.message()).isEqualTo(FAULT);
    }

    @Test
    @DisplayName("WHAT NO ASK MAY SWALLOW IS THROWN ON: out of memory and an internal error leave the engine as they are, and the pin is still released")
    void aFatalErrorIsNotSwallowed() {
        for (VirtualMachineError fatal : new VirtualMachineError[] {
            new OutOfMemoryError("thrown by a test"), new InternalError("thrown by a test")}) {
            KvasirClient dying = new KvasirClient((url, body, key) -> {
                throw fatal;
            }, () -> KvasirProvider.ANTHROPIC);
            AskKvasirEngine engine = new AskKvasirEngine(dying, KvasirEngineFaultTest::key, convo -> true);
            KvasirConversation convo = new KvasirConversation(
                    new KvasirClient.CodeQuestion("a.js", "text/javascript", "let x = 1", "?"));

            org.assertj.core.api.Assertions.assertThatThrownBy(() -> engine.converse(convo, "?", ""))
                    .isSameAs(fatal);
            assertThat(KvasirPin.held()).isNull();
        }
    }

    @Test
    @DisplayName("THE LOG NAMES THE TYPE AND THE PLACE, NEVER THE MESSAGE: a fault whose message quotes a key is logged without it")
    void theLogNeverCarriesTheMessage() {
        java.util.List<String> said = new java.util.concurrent.CopyOnWriteArrayList<>();
        java.util.logging.Handler heard = new java.util.logging.Handler() {
            @Override
            public void publish(java.util.logging.LogRecord record) {
                // as a formatter would print it, and each piece on its own
                said.add(new java.util.logging.SimpleFormatter().formatMessage(record));
                said.add(String.valueOf(record.getMessage()));
                if (record.getParameters() != null) {
                    for (Object parameter : record.getParameters()) {
                        said.add(String.valueOf(parameter));
                    }
                }
                for (Throwable t = record.getThrown(); t != null; t = t.getCause()) {
                    said.add(String.valueOf(t));
                }
            }

            @Override
            public void flush() {
            }

            @Override
            public void close() {
            }
        };
        java.util.logging.Logger root = java.util.logging.Logger.getLogger("");
        root.addHandler(heard);
        try {
            AskKvasirEngine engine = new AskKvasirEngine(client, KvasirEngineFaultTest::key, convo -> true);
            engine.converse(new KvasirConversation(
                    new KvasirClient.CodeQuestion("a.js", "text/javascript", "let x = 1", "?")), "?", "");
            KvasirClient.fault(new IllegalStateException("header: sk-NOT-TO-BE-SHOWN"), false);
        } finally {
            root.removeHandler(heard);
        }
        assertThat(said).as("the fault is logged: its type, and where").anyMatch(
                line -> line.contains("StringIndexOutOfBoundsException") && line.contains("sent=true"));
        assertThat(said).anyMatch(line -> line.contains("IllegalStateException") && line.contains("sent=false"));
        assertThat(said).as("the planted secret is in no log record: message, parameters or thrown")
                .noneMatch(line -> line.contains("sk-NOT-TO-BE-SHOWN"));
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
