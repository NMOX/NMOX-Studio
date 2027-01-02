package org.nmox.studio.ui.browser.fx;

import java.awt.BorderLayout;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.event.ComponentAdapter;
import java.awt.event.ComponentEvent;
import javax.swing.JComponent;
import javax.swing.JPanel;
import org.nmox.studio.core.util.WrapLayout;

/**
 * The Browser's row of controls. In a window that stands beside the code there
 * is no room for all of them and an address too, so what is on the far side of
 * the address goes to a row of its own there, and in a window narrower than
 * that row, to as many as it needs.
 */
final class BrowserBar extends JPanel {

    /** What an address needs to be read: {@code http://localhost:4173/cart}. */
    static final int ADDRESS = 180;

    private final JComponent near;
    private final JComponent far;
    private final FlowLayout row = new FlowLayout(FlowLayout.LEADING, 2, 2);
    private boolean below;

    BrowserBar(JComponent near, JComponent address, JComponent far) {
        super(new BorderLayout(4, 0));
        this.near = near;
        this.far = far;
        far.setLayout(row);
        add(near, BorderLayout.LINE_START);
        add(address, BorderLayout.CENTER);
        add(far, BorderLayout.LINE_END);
        addComponentListener(new ComponentAdapter() {
            @Override
            public void componentResized(ComponentEvent e) {
                fit();
                revalidate(); // how high the lower row is depends on the width it was just given
            }
        });
    }

    private void fit() {
        boolean narrow = getWidth() < near.getPreferredSize().width + ADDRESS + row.preferredLayoutSize(far).width;
        if (narrow != below) {
            below = narrow;
            far.setLayout(narrow ? new WrapLayout(FlowLayout.LEADING, 2, 2) : row);
            add(far, narrow ? BorderLayout.PAGE_END : BorderLayout.LINE_END);
        }
    }

    /** In two rows, for a divider asks this before it moves. */
    @Override
    public Dimension getMinimumSize() {
        Dimension one = near.getPreferredSize();
        Dimension two = row.preferredLayoutSize(far);
        return new Dimension(Math.max(one.width + ADDRESS, two.width), one.height);
    }

    /**
     * The address with the progress of a load as a line under it. The line has
     * its place while nothing loads, so that no control moves when a load begins.
     */
    static JPanel underlined(JComponent address, JComponent progress) {
        JPanel line = new JPanel(new BorderLayout());
        line.setPreferredSize(new Dimension(0, 3));
        progress.setPreferredSize(new Dimension(0, 3));
        line.add(progress);
        JPanel both = new JPanel(new BorderLayout());
        both.add(address);
        both.add(line, BorderLayout.PAGE_END);
        return both;
    }

    /** A row of controls that takes a second line where the window is narrow; it stands at the top or the foot of a BorderLayout. */
    static JPanel wrapping() {
        return new JPanel(new WrapLayout(FlowLayout.LEADING, 4, 2));
    }

    /**
     * Lets a divider make this narrower. The page has no layout and answers the
     * size it has as its smallest, and DevTools counts while it is hidden too:
     * a Browser beside the code took 743 pixels and gave none back (3.24.33).
     */
    static <C extends JComponent> C narrows(C below) {
        below.setMinimumSize(new Dimension(0, 0));
        return below;
    }
}
