package org.nmox.studio.rack.engine;

import java.io.IOException;
import java.util.Arrays;
import java.util.function.Predicate;
import java.util.function.Supplier;
import org.nmox.studio.rack.engine.KvasirClient.CodeQuestion;

/**
 * The Ask KVASIR consult body — the editor twin of KvasirDevice's
 * {@code consult}. One method is the single API path, and it never
 * touches the network unless there is a non-blank selection, a key, and
 * the CODE consent — the same two mutation-proven gates the rack's
 * EXPLAIN has, plus the selection refusal in front of them. Pure logic
 * with injected seams so plain tests reach everything; the Swing action
 * around it owns threading and dialogs.
 */
public final class AskKvasirEngine {

    /** The verdict shapes the action turns into honest dialogs. */
    public enum Status { ANSWERED, NO_SELECTION, NO_KEY, NO_CONSENT, FAILED }

    public record Result(Status status, String text) {
    }

    private final KvasirClient client;
    private final Supplier<char[]> keySource;
    private final Predicate<KvasirConversation> consentGate;

    /** Production wiring is supplied by the caller; tests inject spies. */
    public AskKvasirEngine(KvasirClient client, Supplier<char[]> keySource,
            Predicate<KvasirConversation> consentGate) {
        this.client = client;
        this.keySource = keySource;
        this.consentGate = consentGate;
    }

    /**
     * Continues a conversation (or starts one — the first ask is just an
     * empty history). Every send passes the SAME gates as a fresh ask:
     * the subject selection, the key, the consent, plus the conversation
     * cap. On success the exchange is committed to the conversation.
     */
    public Result converse(KvasirConversation convo, String userText, String model) {
        // one in-flight send per conversation: two windows on the same
        // subject (a double VIEW) must serialize, or record() would race
        synchronized (convo) {
            // one reading of the provider and the address for the key, the
            // consent and the send alike (KvasirPin)
            long sentBefore = client.sends();
            try (KvasirPin pin = KvasirPin.open()) {
                return converseLocked(convo, userText, model);
            } catch (Throwable broke) {
                // never out of here: the window that asked is waiting to be
                // told something, and to let the person type again. Not
                // only a RuntimeException: a StackOverflowError left the
                // input off for good just the same (fault() throws on what
                // must not be swallowed)
                return new Result(Status.FAILED, KvasirClient.fault(broke, client.sends() != sentBefore));
            } finally {
                client.forgetStop(); // the ask is over: a stop it did not use ends nothing later
            }
        }
    }

    /**
     * Ends the send this engine has out, if any: the connection is closed
     * and the waiting {@link #converse} comes back with a sentence saying
     * so. For the window that asked, when it is closed before the answer:
     * a model on a laptop may take minutes, and nobody is waiting for it.
     */
    public void stop() {
        client.stop();
    }

    /** {@link KvasirClient#sends()} of this engine's client. */
    public long sends() {
        return client.sends();
    }

    private Result converseLocked(KvasirConversation convo, String userText, String model) {
        if (!convo.hasSubject()) {
            return new Result(Status.NO_SELECTION,
                    "Nothing to talk about yet — select code, or run something first.");
        }
        if (!convo.canAsk()) {
            return new Result(Status.FAILED,
                    "Conversation cap reached (" + KvasirConversation.MAX_EXCHANGES
                    + " exchanges) — start a new Ask from a selection.");
        }
        char[] key = keySource.get();
        try {
            // the setup gate: a hosted provider with no key, or the user's
            // own model server with no address or model, sends nothing
            java.util.Optional<String> setup = client.setupRefusal(key);
            if (setup.isPresent()) {
                return new Result(Status.NO_KEY, setup.get());
            }
            if (!consentGate.test(convo)) {
                return new Result(Status.NO_CONSENT, "Kept local — nothing was sent.");
            }
            String answer = client.converse(convo.outgoing(userText), model, key);
            // the conversation keeps the model's words as the model's turn;
            // the person is also told when they came from a server that is
            // no longer the one set, in a note that is shown and never sent
            java.util.Optional<String> elsewhere = client.answeredElsewhere();
            convo.record(userText, answer, elsewhere.orElse(""));
            return new Result(Status.ANSWERED, elsewhere.map(note -> answer + "\n\n" + note).orElse(answer));
        } catch (IOException e) {
            return new Result(Status.FAILED, "KVASIR could not answer: " + e.getMessage());
        } finally {
            if (key != null) {
                Arrays.fill(key, '\0');
            }
        }
    }

    /**
     * Answers a one-shot question — sugar over {@link #converse} with a
     * fresh conversation, so there is exactly ONE gated API path.
     */
    public Result answer(CodeQuestion q, String model) {
        if (q == null) {
            return new Result(Status.NO_SELECTION,
                    "Select some code first — Ask KVASIR sends only the selection.");
        }
        return converse(new KvasirConversation(q), q.question(), model);
    }

}
