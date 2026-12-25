package org.nmox.studio.core.util;

import java.awt.AWTEvent;
import java.awt.Component;
import java.awt.Toolkit;
import java.awt.event.WindowEvent;
import javax.swing.JButton;
import javax.swing.JDialog;
import org.openide.windows.OnShowing;

/**
 * A question opens with the keyboard on its default answer.
 *
 * <p>The platform gives a question's DEFAULT button to Enter and the
 * keyboard FOCUS to its first button, and those are two buttons in every
 * question of ours whose safe answer comes last: Send, <b>Don't Send</b>;
 * Trust, <b>Keep Safe</b>. A walk of the assembled app read the focus owner
 * of "Send a secret to …?": it was Send. The space bar presses the focused
 * button, so a space typed as the question came up, by somebody who was
 * typing something else, was a yes nobody gave.
 *
 * <p>So when a dialog opens and the focus is on an ANSWER that is not the
 * default one, it moves to the default one. Only between answers, which is
 * between buttons that stand side by side: a form keeps the focus in its
 * first field, and a button inside a form's own panel keeps it too. One
 * listener for every dialog, the platform's own included, because a rule
 * each of ninety call sites has to remember is a rule one of them forgets.
 */
@OnShowing
public final class DefaultAnswerFocus implements Runnable {

    @Override
    public void run() {
        Toolkit.getDefaultToolkit().addAWTEventListener(DefaultAnswerFocus::opened, AWTEvent.WINDOW_EVENT_MASK);
    }

    static void opened(AWTEvent event) {
        if (event.getID() == WindowEvent.WINDOW_OPENED && event.getSource() instanceof JDialog dialog) {
            JButton answer = instead(dialog.getMostRecentFocusOwner(), dialog.getRootPane().getDefaultButton());
            if (answer != null) {
                answer.requestFocusInWindow();
            }
        }
    }

    /** The button the focus belongs on, or null to leave it where it is. */
    static JButton instead(Component focused, JButton byDefault) {
        return focused instanceof JButton other && byDefault != null && other != byDefault
                && byDefault.isEnabled() && byDefault.isFocusable()
                && other.getParent() != null && other.getParent() == byDefault.getParent() ? byDefault : null;
    }
}
