package org.nmox.studio.dbstudio.ui;

import java.awt.BorderLayout;
import java.util.function.IntUnaryOperator;
import javax.swing.JButton;
import javax.swing.JPanel;
import javax.swing.SwingUtilities;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The strip that says why a grid is read-only. As a label it was one
 * line, and a narrow window cut off the end of the sentence, which is
 * where the longest one had its remedy.
 */
class ReasonTextTest {

    private static final String SHARED = "Read-only \u2014 to edit, add this database as a connection in DB Studio:"
            + " this one is shared with the Services window and the SQL editor, so a change made here could not be"
            + " promised whole";

    @Test
    @DisplayName("the reason is one line where it fits, two where it does not, and never more; it has a name for a screen reader and takes no typing")
    void itWrapsToTwoLinesAndNoFurther() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            ReasonText text = new ReasonText(SHARED);
            int line = text.getFontMetrics(text.getFont()).getHeight();
            int whole = text.getFontMetrics(text.getFont()).stringWidth(SHARED);
            int border = text.getInsets().top + text.getInsets().bottom;
            IntUnaryOperator linesAt = width -> {
                text.setSize(width, 10);
                return (text.getPreferredSize().height - border) / line;
            };
            assertThat(linesAt.applyAsInt(whole + 60)).isEqualTo(1);
            assertThat(linesAt.applyAsInt(whole * 2 / 3)).isEqualTo(2);
            assertThat(linesAt.applyAsInt(whole / 6)).as("a very narrow window").isEqualTo(ReasonText.MAX_LINES);

            assertThat(text.getAccessibleContext().getAccessibleName()).isEqualTo("Why this grid is read-only");
            assertThat(text.isEditable()).isFalse();
            assertThat(text.getMinimumSize().width).as("it never holds the window open").isZero();
        });
    }

    @Test
    @DisplayName("beside the export buttons in a window narrower than the sentence, the strip gives it its second line")
    void theStripGrowsWithIt() throws Exception {
        JPanel strip = new JPanel(new BorderLayout());
        ReasonText text = new ReasonText(SHARED);
        SwingUtilities.invokeAndWait(() -> {
            strip.add(text, BorderLayout.CENTER);
            strip.add(new JButton("CSV"), BorderLayout.LINE_END);
            int whole = text.getFontMetrics(text.getFont()).stringWidth(SHARED);
            strip.setSize(whole * 3 / 4, 100);
            strip.doLayout();
        });
        SwingUtilities.invokeAndWait(() -> { }); // the resize event
        SwingUtilities.invokeAndWait(() -> assertThat(strip.getPreferredSize().height).isGreaterThanOrEqualTo(
                2 * text.getFontMetrics(text.getFont()).getHeight()));
    }
}
