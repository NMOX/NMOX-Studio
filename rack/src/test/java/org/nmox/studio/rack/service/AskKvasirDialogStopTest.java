package org.nmox.studio.rack.service;

import java.io.IOException;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import javax.swing.SwingUtilities;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.nmox.studio.rack.engine.AskKvasirEngine;
import org.nmox.studio.rack.engine.KvasirClient;
import org.nmox.studio.rack.engine.KvasirConversation;
import org.nmox.studio.rack.engine.KvasirLocalFixture;
import org.nmox.studio.rack.engine.KvasirProvider;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Closing the Ask window takes the question back, and the window shows a
 * bounded head of a very long answer.
 *
 * <p>A model of the user's own may think for five minutes
 * ({@code KvasirLocal.TIMEOUT_SECONDS}). Until 3.15's fourth review the
 * window had no stop: closed while it said "Thinking…", its send went on
 * to the deadline with nobody left to read the answer. And an answer may
 * be as long as the client reads (8 MB), all of which a wrapped text area
 * lays out on the paint thread (measured: 4.5 to 5 seconds). Counted here,
 * never timed.
 */
class AskKvasirDialogStopTest {

    /** A send that waits until it is stopped, and counts both. */
    private static final class Waiting implements KvasirClient.Transport {

        final AtomicInteger posts = new AtomicInteger();
        final AtomicInteger stops = new AtomicInteger();
        final CountDownLatch entered = new CountDownLatch(1);
        final CountDownLatch stopped = new CountDownLatch(1);

        @Override
        public String post(String url, String jsonBody, char[] apiKey) throws IOException {
            posts.incrementAndGet();
            entered.countDown();
            try {
                if (!stopped.await(30, TimeUnit.SECONDS)) {
                    throw new IOException("the test never stopped this ask");
                }
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            throw new IOException("Stopped. The connection was closed.");
        }

        @Override
        public void stop() {
            stops.incrementAndGet();
            stopped.countDown();
        }
    }

    @BeforeEach
    @AfterEach
    void forget() {
        KvasirLocalFixture.forgetEverything();
    }

    private static KvasirConversation aQuestion() {
        return new KvasirConversation(
                new KvasirClient.CodeQuestion("a.js", "text/javascript", "let x = 1", "what is x?"));
    }

    private static AskKvasirDialog window(KvasirClient.Transport transport) throws Exception {
        AskKvasirEngine engine = new AskKvasirEngine(
                new KvasirClient(transport, () -> KvasirProvider.ANTHROPIC), "test-key"::toCharArray, convo -> true);
        AskKvasirDialog[] dialog = new AskKvasirDialog[1];
        SwingUtilities.invokeAndWait(() -> dialog[0] = new AskKvasirDialog(aQuestion(), engine, ""));
        return dialog[0];
    }

    /** Waits (bounded: ten seconds) for the window to take input again; says whether it did. */
    private static boolean inputCameBack(AskKvasirDialog dialog) throws Exception {
        boolean[] ready = new boolean[1];
        long giveUp = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
        while (!ready[0] && System.nanoTime() < giveUp) {
            Thread.sleep(20);
            SwingUtilities.invokeAndWait(() -> ready[0] = dialog.acceptsInput());
        }
        return ready[0];
    }

    private static String transcript(AskKvasirDialog dialog) throws Exception {
        String[] shown = new String[1];
        SwingUtilities.invokeAndWait(() -> shown[0] = dialog.transcriptText());
        return shown[0];
    }

    @Test
    @DisplayName("CLOSING THE WINDOW WHILE IT SAYS THINKING STOPS ITS SEND: the transport is told to stop, once, and the send comes back instead of waiting out the deadline")
    void closingWhileThinkingStopsTheSend() throws Exception {
        Waiting transport = new Waiting();
        AskKvasirDialog dialog = window(transport);

        SwingUtilities.invokeAndWait(() -> dialog.send("what is x?"));
        assertThat(transport.entered.await(10, TimeUnit.SECONDS)).as("the question went out").isTrue();
        assertThat(transport.stops.get()).isZero();

        SwingUtilities.invokeAndWait(dialog::closed);

        assertThat(transport.stops.get()).as("closing stopped the send that was out").isEqualTo(1);
        assertThat(inputCameBack(dialog)).as("the send came back").isTrue();
        assertThat(transport.posts.get()).isEqualTo(1);
        assertThat(transcript(dialog)).contains("Stopped.");
    }

    @Test
    @DisplayName("CLOSING A WINDOW THAT IS NOT WAITING STOPS NOTHING: a stop with no send out would be kept by the client for the next send, which may be another window's")
    void closingAnIdleWindowStopsNothing() throws Exception {
        Waiting transport = new Waiting();
        AskKvasirDialog dialog = window(transport);

        SwingUtilities.invokeAndWait(dialog::closed);

        assertThat(transport.stops.get()).isZero();
        assertThat(transport.posts.get()).isZero();
    }

    @Test
    @DisplayName("A WINDOW CLOSED BEFORE ITS SEND BEGAN ASKS NOTHING: the question is not sent after the window is gone, and nothing is shown as an answer")
    void aClosedWindowAsksNothing() throws Exception {
        Waiting transport = new Waiting();
        AskKvasirDialog dialog = window(transport);

        SwingUtilities.invokeAndWait(() -> {
            dialog.closed();          // nothing is out yet: no stop is kept
            dialog.send("what is x?"); // the send that had not begun when the window closed
        });

        assertThat(inputCameBack(dialog)).isTrue();
        assertThat(transport.posts.get()).as("nothing was sent").isZero();
        assertThat(transport.stops.get()).isZero();
        assertThat(transcript(dialog)).doesNotContain("KVASIR:");
    }

    @Test
    @DisplayName("A VERY LONG TURN IS SHOWN AS ITS HEAD: at most 100,000 characters of it, then a line saying how many were left out; a turn at the bound is shown whole")
    void aLongTurnIsShownAsItsHead() {
        String atTheBound = "a".repeat(AskKvasirDialog.MAX_SHOWN_CHARS);
        assertThat(AskKvasirDialog.head(atTheBound)).isSameAs(atTheBound);
        assertThat(AskKvasirDialog.head("short")).isEqualTo("short");

        String eightMegabytes = "a".repeat(8 * 1024 * 1024);
        String shown = AskKvasirDialog.head(eightMegabytes);
        String leftOut = java.text.NumberFormat.getIntegerInstance()
                .format(eightMegabytes.length() - AskKvasirDialog.MAX_SHOWN_CHARS);
        String line = "[This answer is longer than this window shows. " + leftOut + " more characters were left out.]";

        assertThat(shown.length()).as("the head, a line break and the line that says so")
                .isEqualTo(AskKvasirDialog.MAX_SHOWN_CHARS + 1 + line.length());
        assertThat(shown).startsWith("a".repeat(1000)).endsWith("\n" + line);
    }

    @Test
    @DisplayName("the head never ends in half a character: a surrogate pair across the bound is left out whole")
    void theHeadNeverSplitsACharacter() {
        String pair = new String(Character.toChars(0x1F600));
        String text = "a".repeat(AskKvasirDialog.MAX_SHOWN_CHARS - 1) + pair + "b".repeat(50);

        String shown = AskKvasirDialog.head(text);
        String headOnly = shown.substring(0, shown.indexOf('\n'));

        assertThat(headOnly.length()).isEqualTo(AskKvasirDialog.MAX_SHOWN_CHARS - 1);
        assertThat(Character.isHighSurrogate(headOnly.charAt(headOnly.length() - 1))).isFalse();
        assertThat(shown).contains(java.text.NumberFormat.getIntegerInstance().format(52));
    }

    @Test
    @DisplayName("THE WINDOW AND A REOPENED CONVERSATION BOTH SHOW THE HEAD: a 300,000-character answer puts about 100,000 characters in the transcript, counted, by either door")
    void theTranscriptHoldsTheHeadByEitherDoor() throws Exception {
        String long300k = "word ".repeat(60_000);
        AskKvasirEngine unused = new AskKvasirEngine(
                new KvasirClient((url, body, key) -> "", () -> KvasirProvider.ANTHROPIC), () -> null, convo -> true);
        AskKvasirDialog[] dialog = new AskKvasirDialog[1];
        SwingUtilities.invokeAndWait(() -> {
            dialog[0] = new AskKvasirDialog(aQuestion(), unused, "");
            dialog[0].answerTo = question -> new AskKvasirEngine.Result(AskKvasirEngine.Status.ANSWERED, long300k);
            dialog[0].send("what is x?");
        });
        assertThat(inputCameBack(dialog[0])).isTrue();

        String shown = transcript(dialog[0]);
        assertThat(shown.length()).as("the window holds the head, not the 300,000 characters")
                .isBetween(AskKvasirDialog.MAX_SHOWN_CHARS, AskKvasirDialog.MAX_SHOWN_CHARS + 500);
        assertThat(shown).contains("more characters were left out.]");

        KvasirConversation convo = aQuestion();
        convo.record("what is x?", long300k);
        String history = AskKvasirDialog.historyText(convo);
        assertThat(history.length()).isBetween(AskKvasirDialog.MAX_SHOWN_CHARS, AskKvasirDialog.MAX_SHOWN_CHARS + 500);
        assertThat(history).contains("more characters were left out.]");
        assertThat(convo.history().get(1).text()).as("the conversation itself keeps the whole answer").hasSize(300_000);
    }
}
