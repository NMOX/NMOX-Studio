package org.nmox.studio.rack.service;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.nmox.studio.rack.engine.KvasirClient;
import org.nmox.studio.rack.engine.KvasirConversation;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * A note this app wrote about an answer (which server it came from) is
 * shown under that answer when a conversation is opened, and is not one of
 * the conversation's turns. It used to be appended to the model's own turn,
 * which kept it on screen and also sent it back to the model on every
 * follow-up; taken out of the turn, it has to be shown from where it now
 * lives.
 */
class AskKvasirDialogNoteTest {

    @Test
    @DisplayName("a reopened conversation shows the note under the answer it belongs to, and under no other")
    void theNoteIsShownUnderItsAnswer() {
        KvasirConversation convo = new KvasirConversation(
                new KvasirClient.CodeQuestion("a.js", "text/javascript", "let x = 1", "what is x?"));
        convo.record("what is x?", "A number.", "This answer came from the server at gateway.example.com:443.");
        convo.record("and y?", "Not defined.");

        String shown = AskKvasirDialog.historyText(convo);

        assertThat(shown).contains("A number.\n\nThis answer came from the server at gateway.example.com:443.\n\n");
        assertThat(shown).endsWith("Not defined.\n\n");
        assertThat(shown.indexOf("This answer came from")).isEqualTo(shown.lastIndexOf("This answer came from"));
        assertThat(convo.history()).hasSize(4);
        assertThat(convo.outgoing("z?")).noneMatch(turn -> turn.text().contains("This answer came from"));
    }
}
