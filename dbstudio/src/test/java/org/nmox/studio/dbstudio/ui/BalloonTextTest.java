package org.nmox.studio.dbstudio.ui;

import static org.assertj.core.api.Assertions.assertThat;

import java.awt.Dimension;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import javax.swing.SwingUtilities;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** A notification's sentence stays inside the window it is shown over. */
class BalloonTextTest {

    private static final String LONG = "The value that statement 1 of 2 stored was changed again before the commit,"
            + " by another statement or by a trigger: is_default read back as \"0\"."
            + " Nothing was changed: the transaction was rolled back. Your edits are kept in the grid.";

    @Test
    @DisplayName("a long sentence is broken into lines, all of them in sight; a short one takes no more than its width")
    void wraps() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            Dimension one = new BalloonText("Applied.").getPreferredSize();
            assertThat(one.width).isLessThan(BalloonText.MAX_WIDTH / 2);

            BalloonText text = new BalloonText(LONG);
            Dimension many = text.getPreferredSize();
            assertThat(many.width).as("never wider than its limit").isLessThanOrEqualTo(BalloonText.MAX_WIDTH);
            int needed = text.getFontMetrics(text.getFont()).stringWidth(LONG) / BalloonText.MAX_WIDTH + 1;
            assertThat(many.height).as("room for every line").isGreaterThanOrEqualTo(needed * one.height);
        });
    }

    @Test
    @DisplayName("text that looks like markup is shown as text")
    void markupIsText() throws Exception {
        SwingUtilities.invokeAndWait(() -> assertThat(new BalloonText("<html><b>x</b>").getText())
                .isEqualTo("<html><b>x</b>"));
    }

    @Test
    @DisplayName("DB Studio's balloon is given this, not a string, and the status line's whole text is on its tooltip")
    void theWindowUsesIt() throws Exception {
        String source = Files.readString(Path.of("src/main/java/org/nmox/studio/dbstudio/ui/DbStudioTopComponent.java"),
                StandardCharsets.UTF_8).replace("\r\n", "\n");
        int at = source.indexOf("private static void balloon(");
        String balloon = source.substring(at, source.indexOf("\n    }\n", at));
        assertThat(balloon).contains("balloonText(detail), balloonText(detail),").doesNotContain("PlainText.plain(detail)");
        assertThat(source).contains("statusLabel.setToolTipText(PlainText.plain(message));");
    }
}
