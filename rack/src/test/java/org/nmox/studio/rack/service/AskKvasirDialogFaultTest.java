package org.nmox.studio.rack.service;

import java.util.concurrent.TimeUnit;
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
 * The Ask window always comes back. It switches its input off when a
 * question goes out, and only the answer switches it on again: measured
 * 2026-12-23, a runtime exception while the answer was read left it on
 * "Thinking…" for good. Two promises, each tested alone: the engine hands
 * a fault back as a sentence, and the window survives an engine that
 * throws anyway.
 */
class AskKvasirDialogFaultTest {

    private static final String FAULT = "KVASIR could not answer: the answer could not be read. "
            + "That is a fault in this app, not in your question; asking again may work.";
    private static final String UNSENT = "KVASIR did not ask: something failed in this app before anything "
            + "was sent. That is a fault in this app, not in your question; asking again may work.";

    @BeforeEach
    @AfterEach
    void forget() {
        KvasirLocalFixture.forgetEverything();
    }

    private static KvasirConversation aQuestion() {
        return new KvasirConversation(
                new KvasirClient.CodeQuestion("a.js", "text/javascript", "let x = 1", "what is x?"));
    }

    /** Sends one question from the paint thread and waits (bounded) for the window to take input again. */
    private static String askAndWait(AskKvasirDialog dialog) throws Exception {
        SwingUtilities.invokeAndWait(() -> dialog.send("what is x?"));
        boolean[] ready = new boolean[1];
        String[] shown = new String[1];
        long giveUp = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
        while (!ready[0] && System.nanoTime() < giveUp) {
            Thread.sleep(20);
            SwingUtilities.invokeAndWait(() -> {
                ready[0] = dialog.acceptsInput();
                shown[0] = dialog.transcriptText();
            });
        }
        assertThat(ready[0]).as("the input is on again; the window showed: %s", shown[0]).isTrue();
        return shown[0];
    }

    @Test
    @DisplayName("A FAULT WHILE THE ANSWER IS READ: the window shows a sentence and takes the next question")
    void aFaultIsShownAndTheInputComesBack() throws Exception {
        KvasirClient broken = new KvasirClient((url, body, key) -> {
            throw new StringIndexOutOfBoundsException("begin 7, end 3, length 48");
        }, () -> KvasirProvider.ANTHROPIC);
        AskKvasirEngine engine = new AskKvasirEngine(broken, "test-key"::toCharArray, convo -> true);
        AskKvasirDialog[] dialog = new AskKvasirDialog[1];
        SwingUtilities.invokeAndWait(() -> dialog[0] = new AskKvasirDialog(aQuestion(), engine, ""));

        assertThat(askAndWait(dialog[0])).contains(FAULT).doesNotContain("begin 7");
    }

    @Test
    @DisplayName("AN ENGINE THAT THROWS ANYWAY: the window's own promise holds without the engine's")
    void theWindowSurvivesAnEngineThatThrows() throws Exception {
        AskKvasirEngine unused = new AskKvasirEngine(
                new KvasirClient((url, body, key) -> "", () -> KvasirProvider.ANTHROPIC), () -> null, convo -> true);
        AskKvasirDialog[] dialog = new AskKvasirDialog[1];
        SwingUtilities.invokeAndWait(() -> {
            dialog[0] = new AskKvasirDialog(aQuestion(), unused, "");
            dialog[0].answerTo = question -> {
                throw new IllegalStateException("an engine fault");
            };
        });

        assertThat(askAndWait(dialog[0])).as("this engine sent nothing, and the window says so")
                .contains(UNSENT).doesNotContain(FAULT).doesNotContain("an engine fault");
    }

    @Test
    @DisplayName("AN ERROR IS NOT THE END OF THE WINDOW: a StackOverflowError out of the engine is shown as a sentence and the input comes back")
    void aStackOverflowIsShownAndTheInputComesBack() throws Exception {
        AskKvasirEngine unused = new AskKvasirEngine(
                new KvasirClient((url, body, key) -> "", () -> KvasirProvider.ANTHROPIC), () -> null, convo -> true);
        AskKvasirDialog[] dialog = new AskKvasirDialog[1];
        SwingUtilities.invokeAndWait(() -> {
            dialog[0] = new AskKvasirDialog(aQuestion(), unused, "");
            dialog[0].answerTo = question -> {
                throw new StackOverflowError();
            };
        });

        assertThat(askAndWait(dialog[0])).contains(UNSENT);
    }

    @Test
    @DisplayName("EVEN AN ERROR THAT IS THROWN ON GIVES THE INPUT BACK: an InternalError is not swallowed and not shown as an answer, and the person can still type")
    void anErrorThatIsThrownOnStillGivesTheInputBack() throws Exception {
        AskKvasirEngine unused = new AskKvasirEngine(
                new KvasirClient((url, body, key) -> "", () -> KvasirProvider.ANTHROPIC), () -> null, convo -> true);
        AskKvasirDialog[] dialog = new AskKvasirDialog[1];
        SwingUtilities.invokeAndWait(() -> {
            dialog[0] = new AskKvasirDialog(aQuestion(), unused, "");
            dialog[0].answerTo = question -> {
                throw new InternalError("a virtual machine error, thrown by a test");
            };
        });

        String shown = askAndWait(dialog[0]);

        assertThat(shown).as("the question is there, and no answer was made up for it")
                .contains("what is x?").doesNotContain("KVASIR:");
    }
}
