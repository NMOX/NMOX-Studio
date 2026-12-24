package org.nmox.studio.rack.engine;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;
import org.nmox.studio.rack.engine.KvasirClient.CodeQuestion;
import org.nmox.studio.rack.engine.KvasirClient.FailureContext;
import org.nmox.studio.rack.engine.KvasirClient.Turn;

/**
 * One KVASIR conversation about one fixed subject — a code selection
 * (the editor's Ask) or a failed run (the device's EXPLAIN). The subject
 * is fixed at the first ask; follow-ups ride the same disclosed context,
 * so the consent given for that subject covers the whole conversation
 * and nothing new ever silently joins the payload.
 *
 * <p>Bounded by law, like every send in the product: at most
 * {@link #MAX_EXCHANGES} question/answer pairs, each follow-up capped at
 * {@link #MAX_FOLLOW_UP_CHARS}. Past the cap {@link #canAsk} goes false
 * and the UI says so honestly — no silent trimming, because a trimmed
 * history would misrepresent what the model was actually told.
 */
public final class KvasirConversation {

    public static final int MAX_EXCHANGES = 10;
    public static final int MAX_FOLLOW_UP_CHARS = 2_000;

    private final CodeQuestion subject;
    private final String title;
    /** Builds the FIRST user turn from the first question's text. */
    private final Function<String, String> openingTurn;
    private final List<Turn> turns = new ArrayList<>();
    /** Notes for the reader, by the index of the turn each stands under; never sent. */
    private final java.util.Map<Integer, String> notes = new java.util.HashMap<>();

    /** A conversation about a code selection (the editor's Ask). */
    public KvasirConversation(CodeQuestion subject) {
        this.subject = subject;
        this.title = subject.fileName();
        this.openingTurn = userText -> KvasirClient.assembleCodePrompt(
                new CodeQuestion(subject.fileName(), subject.language(),
                        subject.code(), userText));
    }

    private KvasirConversation(String title, Function<String, String> openingTurn) {
        this.subject = null;
        this.title = title;
        this.openingTurn = openingTurn;
    }

    /**
     * A conversation about a failed run (the device's EXPLAIN). The
     * opening turn is EXACTLY {@link KvasirClient#assemblePrompt} — the
     * same bytes {@code explain()} sends — so a conversation seeded from
     * a completed EXPLAIN, via {@link #record}, replays to the model
     * precisely what it was actually told. Parity is test-pinned.
     */
    public static KvasirConversation forFailure(FailureContext ctx) {
        return new KvasirConversation(ctx == null ? "(no failure)" : ctx.device(),
                userText -> ctx == null ? "" : KvasirClient.assemblePrompt(ctx));
    }

    /**
     * A conversation about text a STUDIO assembled and already redacted
     * (the {@code core.spi.KvasirAsk} flows — API Studio's response
     * Explain, and whatever follows it). The opening turn is the caller's
     * body plus its question, because only the caller knows what its own
     * disclosure may contain: this class must never widen it.
     */
    public static KvasirConversation forDisclosure(String title, String body) {
        String text = body == null ? "" : body;
        return new KvasirConversation(title == null || title.isBlank() ? "KVASIR" : title,
                userText -> text.isBlank() ? "" : (userText == null || userText.isBlank()
                        ? text : text + "\n\nQuestion: " + userText) + KvasirClient.answerLanguage());
    }

    /** True when there is anything to talk about — the engine's refusal gate. */
    public boolean hasSubject() {
        return subject != null ? !subject.code().isBlank() : !openingTurn.apply("").isBlank();
    }

    /** The window title's identity: file name or device name. */
    public String title() {
        return title;
    }

    public CodeQuestion subject() {
        return subject;
    }

    /** Completed question/answer pairs so far. */
    public int exchanges() {
        return turns.size() / 2;
    }

    /** The recorded turns, oldest first — the dialog renders these. */
    public List<Turn> history() {
        return List.copyOf(turns);
    }

    /** False once the exchange cap is reached — the UI disables input. */
    public boolean canAsk() {
        return exchanges() < MAX_EXCHANGES;
    }

    /**
     * The turn list to send for the next ask: the recorded history plus
     * the new user turn. The FIRST user turn is the full disclosed code
     * prompt; follow-ups are plain text (capped). Pure — nothing is
     * recorded until {@link #record} confirms an answer arrived.
     */
    public List<Turn> outgoing(String userText) {
        List<Turn> out = new ArrayList<>(turns);
        if (out.isEmpty()) {
            out.add(new Turn("user", openingTurn.apply(userText)));
        } else {
            String text = userText == null ? "" : userText;
            if (text.length() > MAX_FOLLOW_UP_CHARS) {
                text = KvasirClient.CodeQuestion.truncate(text, MAX_FOLLOW_UP_CHARS);
            }
            out.add(new Turn("user", text));
        }
        return out;
    }

    /** Commits an exchange after the API answered. */
    public void record(String userText, String answer) {
        record(userText, answer, "");
    }

    /**
     * Commits an exchange together with a note FOR THE READER about it
     * (which server the answer came from, when that is no longer the one
     * set). The note is this app's sentence, not the model's: it is shown
     * under the answer wherever the conversation is shown, and it is never
     * part of {@link #outgoing}. It used to be appended to the answer
     * itself, and so went back to the model on every follow-up as words
     * the model had supposedly said.
     */
    public void record(String userText, String answer, String noteForReader) {
        List<Turn> sent = outgoing(userText);
        turns.clear();
        turns.addAll(sent);
        turns.add(new Turn("assistant", answer));
        if (noteForReader != null && !noteForReader.isBlank()) {
            notes.put(turns.size() - 1, noteForReader);
        }
    }

    /** The reader's note under the turn at {@code index} of {@link #history()}; empty when it has none. */
    public String noteUnder(int index) {
        return notes.getOrDefault(index, "");
    }
}
