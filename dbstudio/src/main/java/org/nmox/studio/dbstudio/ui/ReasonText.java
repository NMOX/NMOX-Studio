package org.nmox.studio.dbstudio.ui;

import java.awt.Dimension;
import java.awt.Insets;
import java.awt.event.ComponentAdapter;
import java.awt.event.ComponentEvent;
import javax.swing.BorderFactory;
import javax.swing.JTextArea;
import javax.swing.UIManager;
import org.openide.util.NbBundle.Messages;

/**
 * Why a grid is read-only, beside its export buttons: one line where it
 * fits, two where it does not, never more.
 *
 * <p>It was a label. A label is one line, and a window narrower than the
 * sentence cut the end off, which is where a sentence puts what to do
 * about it (third review of 3.14). A reason that needs more than two
 * lines is still cut, so the one that names a remedy names it first, and
 * the tooltip always has the whole.
 */
@Messages("ReasonText_a11y=Why this grid is read-only")
final class ReasonText extends JTextArea {

    private static final long serialVersionUID = 1L;

    static final int MAX_LINES = 2;

    ReasonText(String reason) {
        super(reason);
        setLineWrap(true);
        setWrapStyleWord(true);
        setEditable(false);
        setOpaque(false);
        // a label's face: this is a sentence, not a field
        setFont(UIManager.getFont("Label.font"));
        setForeground(java.awt.Color.GRAY);
        setBorder(BorderFactory.createEmptyBorder(3, 8, 3, 8));
        getAccessibleContext().setAccessibleName(Bundle.ReasonText_a11y());
        org.nmox.studio.core.util.TextDirection.followsReader(this);
        addComponentListener(new ComponentAdapter() {
            private int shown;

            @Override
            public void componentResized(ComponentEvent e) {
                int wanted = getPreferredSize().height;
                if (wanted != shown) { // the width decides the height, and it is known only now
                    shown = wanted;
                    revalidate();
                }
            }
        });
    }

    @Override
    public Dimension getPreferredSize() {
        Insets insets = getInsets();
        int line = getRowHeight();
        int width = getWidth() - insets.left - insets.right;
        int lines = 1;
        if (width > 0) {
            // the text's own height at this width, asked of the view that paints it
            javax.swing.text.View view = getUI().getRootView(this);
            view.setSize(width, Integer.MAX_VALUE);
            lines = Math.round(view.getPreferredSpan(javax.swing.text.View.Y_AXIS) / line);
        }
        return new Dimension(getFontMetrics(getFont()).stringWidth(getText()) + insets.left + insets.right,
                Math.max(1, Math.min(MAX_LINES, lines)) * line + insets.top + insets.bottom);
    }

    @Override
    public Dimension getMinimumSize() {
        return new Dimension(0, getPreferredSize().height);
    }
}
