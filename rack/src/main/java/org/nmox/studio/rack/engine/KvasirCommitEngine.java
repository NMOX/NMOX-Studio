package org.nmox.studio.rack.engine;

import java.io.IOException;
import java.util.Arrays;
import java.util.List;
import java.util.function.Predicate;
import java.util.function.Supplier;
import org.nmox.studio.rack.engine.KvasirClient.Turn;

/**
 * The Draft Commit Message consult body — the KVASIR family's third
 * engine, same shape as {@link AskKvasirEngine} and
 * {@link KvasirEditEngine}: one method is the single API path behind
 * the key and consent gates, both provably sending nothing when they
 * refuse. The consent kind is {@code git.diff} — a staged diff is its
 * own disclosure class, neither the failure context nor a selection.
 */
public final class KvasirCommitEngine {

    public enum Status { DRAFTED, NO_KEY, NO_CONSENT, FAILED }

    public record Draft(Status status, String message) {
    }

    private final KvasirClient client;
    private final Supplier<char[]> keySource;
    private final Predicate<String> consentGate; // receives the project name

    public KvasirCommitEngine(KvasirClient client, Supplier<char[]> keySource,
            Predicate<String> consentGate) {
        this.client = client;
        this.keySource = keySource;
        this.consentGate = consentGate;
    }

    /** Drafts the message for an already-read staged diff. */
    public Draft draft(String projectName, String stat, String rawDiff,
            String model) {
        // one reading of the provider and the address for the key, the
        // consent and the send alike (KvasirPin)
        long sentBefore = client.sends();
        try (KvasirPin pin = KvasirPin.open()) {
            return draftPinned(projectName, stat, rawDiff, model);
        } catch (Throwable broke) {
            // every fault but the ones fault() throws on: the face is waiting
            return new Draft(Status.FAILED, KvasirClient.fault(broke, client.sends() != sentBefore));
        }
    }

    private Draft draftPinned(String projectName, String stat, String rawDiff,
            String model) {
        char[] key = keySource.get();
        try {
            java.util.Optional<String> setup = client.setupRefusal(key);
            if (setup.isPresent()) {
                return new Draft(Status.NO_KEY, setup.get());
            }
            if (!consentGate.test(projectName)) {
                return new Draft(Status.NO_CONSENT, "Kept local — nothing was sent.");
            }
            String prompt = KvasirCommitMessage.assemblePrompt(projectName, stat,
                    KvasirCommitMessage.capDiff(rawDiff),
                    KvasirCommitMessage.isTruncated(rawDiff));
            String reply = client.converse(List.of(new Turn("user", prompt)),
                    model, key);
            return new Draft(Status.DRAFTED, KvasirCommitMessage.unwrapReply(reply));
        } catch (IOException e) {
            return new Draft(Status.FAILED, "KVASIR could not answer: " + e.getMessage());
        } finally {
            if (key != null) {
                Arrays.fill(key, '\0');
            }
        }
    }
}
