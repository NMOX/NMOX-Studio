package org.nmox.studio.core.util;

import java.awt.AWTEvent;
import java.awt.Component;
import java.awt.Toolkit;
import java.awt.event.FocusEvent;
import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JDialog;
import javax.swing.SwingUtilities;
import org.openide.windows.OnShowing;

/**
 * A question opens with the keyboard on its default answer.
 *
 * <p>The platform gives a question's DEFAULT button to Enter and the
 * keyboard FOCUS to its first button, and those are two buttons in every
 * question of ours whose safe answer comes last: Send, <b>Don't Send</b>;
 * Trust, <b>Keep Safe</b>. The space bar presses the focused button. A walk
 * of the assembled app opened such a question and pressed it: the answer
 * was Trust. So a space typed as the question came up, by somebody who was
 * typing something else, was a yes nobody gave.
 *
 * <p>So when the focus first arrives in a dialog, and lands on an ANSWER
 * that is not the default one, it goes on to the default one. Only then:
 * <ul>
 * <li>only between buttons that stand side by side. A form keeps the focus
 *     in its first field, and a button of the form's own panel keeps it;</li>
 * <li>never onto the platform's own OK or Yes ({@link #MARK}). A plain OK
 *     and Cancel has OK as its default and, on a Mac, the focus on Cancel:
 *     moving that one would turn a harmless space into a yes;</li>
 * <li>only once per dialog: after that the focus is the person's.</li>
 * </ul>
 *
 * <p>The first cut looked when the dialog said it had OPENED. The focus is
 * still on its way then, every unit test passed, and in the app nothing
 * changed. Keys typed while it goes on are held by AWT until it arrives.
 *
 * <p>One listener for every dialog, because a rule that each of ninety call
 * sites has to remember is a rule one of them forgets.
 */
@OnShowing
public final class DefaultAnswerFocus implements Runnable {

    /**
     * What {@code NbPresenter} puts on every answer but its own OK and Yes:
     * TRUE or FALSE on one the question worded itself, FALSE on its No,
     * Cancel and Close (read from its bytecode, platform 31, and walked).
     */
    static final String MARK = "defaultButton";
    private static final String ARRIVED = "nmox.focusArrived";

    @Override
    public void run() {
        Toolkit.getDefaultToolkit().addAWTEventListener(DefaultAnswerFocus::arrived, AWTEvent.FOCUS_EVENT_MASK);
    }

    static void arrived(AWTEvent event) {
        if (event.getID() != FocusEvent.FOCUS_GAINED || !(event.getSource() instanceof JComponent focused)
                || !(SwingUtilities.getWindowAncestor(focused) instanceof JDialog dialog)) {
            return;
        }
        JButton answer = first(dialog.getRootPane()) ? instead(focused, dialog.getRootPane().getDefaultButton()) : null;
        if (answer != null) {
            answer.requestFocusInWindow();
        }
    }

    /** True once for each dialog. */
    static boolean first(JComponent root) {
        if (root.getClientProperty(ARRIVED) != null) {
            return false;
        }
        root.putClientProperty(ARRIVED, Boolean.TRUE);
        return true;
    }

    /** The button the focus belongs on, or null to leave it where it is. */
    static JButton instead(Component focused, JButton byDefault) {
        return focused instanceof JButton other && byDefault != null && other != byDefault
                && byDefault.isEnabled() && byDefault.isFocusable()
                && other.getParent() != null && other.getParent() == byDefault.getParent()
                && byDefault.getClientProperty(MARK) != null ? byDefault : null;
    }
}
