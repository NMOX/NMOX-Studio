package org.nmox.studio.editor.format;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.nmox.studio.rack.service.SpokenRefusal;
import org.openide.awt.StatusDisplayer;

/** Why a save was not formatted is said once per folder, so it has to be seen that once. */
class PrettierSaysWhyTest {

    @Test
    @DisplayName("the sentence is shown although an earlier refusal is still on the status line")
    void itIsNotSwallowed() {
        StatusDisplayer line = StatusDisplayer.getDefault();
        SpokenRefusal.say("Nothing was started");
        try {
            line.setStatusText("an ordinary text");
            assertThat(line.getStatusText()).as("what the walk ran into").isEqualTo("Nothing was started");

            PrettierFormatter.say.accept("Saved without formatting.");

            assertThat(line.getStatusText()).isEqualTo("Saved without formatting.");
        } finally {
            SpokenRefusal.say(" ");
        }
    }
}
