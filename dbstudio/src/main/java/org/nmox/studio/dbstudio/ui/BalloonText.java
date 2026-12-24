package org.nmox.studio.dbstudio.ui;

import java.awt.Dimension;
import java.awt.Insets;
import javax.swing.BorderFactory;
import javax.swing.JTextArea;
import javax.swing.UIManager;
import org.openide.util.NbBundle.Messages;

/**
 * What a notification has to say, on as many lines as it takes.
 *
 * <p>Given a string, the platform puts it in a label, and a label is one
 * line: the balloon grew as wide as the sentence, past the window's left
 * edge, and the beginning of what an Apply had to say was off the screen
 * (seen in the assembled app, 3.16). A text area never reads its text as
 * markup either, so a driver's message is shown as it came.
 */
@Messages("BalloonText_a11y=Notification details")
final class BalloonText extends JTextArea {

    private static final long serialVersionUID = 1L;

    /** The widest a line gets, in pixels, before it is broken. */
    static final int MAX_WIDTH = 420;

    BalloonText(String text) {
        super(text);
        setLineWrap(true);
        setWrapStyleWord(true);
        setEditable(false);
        setFocusable(false);
        setOpaque(false);
        // a label's face: this is a sentence, not a field
        setFont(UIManager.getFont("Label.font"));
        setForeground(UIManager.getColor("Label.foreground"));
        setBorder(BorderFactory.createEmptyBorder());
        getAccessibleContext().setAccessibleName(Bundle.BalloonText_a11y());
    }

    /** As wide as the longest line, up to the limit, and as high as the text is at that width. */
    @Override
    public Dimension getPreferredSize() {
        int longest = getText().lines().mapToInt(getFontMetrics(getFont())::stringWidth).max().orElse(0) + 1;
        int width = Math.min(MAX_WIDTH, longest);
        // the text's own height at this width, asked of the view that paints it
        javax.swing.text.View view = getUI().getRootView(this);
        view.setSize(width, Integer.MAX_VALUE);
        int height = (int) Math.ceil(view.getPreferredSpan(javax.swing.text.View.Y_AXIS));
        Insets insets = getInsets();
        return new Dimension(width + insets.left + insets.right, height + insets.top + insets.bottom);
    }
}
