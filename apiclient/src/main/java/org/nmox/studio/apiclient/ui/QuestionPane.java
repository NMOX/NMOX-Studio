package org.nmox.studio.apiclient.ui;

import org.openide.DialogDisplayer;
import org.openide.NotifyDescriptor;
import org.openide.util.NbBundle.Messages;

/**
 * The dialog a question of API Studio's is put in: its text, which scrolls,
 * and two buttons of which "Don't Send" is the default. What is asked, and
 * when, is decided by who calls.
 */
@Messages({
    "ApiClientTopComponent_secretHostSend=Send",
    "ApiClientTopComponent_secretHostDont=Don’t Send"
})
final class QuestionPane {

    private QuestionPane() {
    }

    /** How tall a question's text may get before it scrolls: it fits a laptop's screen with its buttons. */
    static final int QUESTION_HEIGHT = 380;

    /**
     * A question's text, which scrolls when it is long, so the buttons are
     * always on the screen (a review measured one 765 pixels tall). Neither
     * the text nor the scroll pane is a focus stop: the keyboard stays on
     * the buttons, with Don't Send first, and the arrow and page keys scroll
     * from there.
     */
    static javax.swing.JScrollPane questionPane(String text, String title) {
        javax.swing.JTextArea area = org.nmox.studio.core.util.PlainDialogs.plain(text, title);
        area.setCaretPosition(0); // the top is what is shown first
        int width = area.getPreferredSize().width;
        area.setSize(width, Short.MAX_VALUE);
        int height = area.getPreferredSize().height;
        javax.swing.JScrollPane scroll = new javax.swing.JScrollPane(area,
                javax.swing.ScrollPaneConstants.VERTICAL_SCROLLBAR_AS_NEEDED,
                javax.swing.ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER);
        scroll.setBorder(null);
        scroll.setOpaque(false);
        scroll.getViewport().setOpaque(false);
        scroll.setFocusable(false);
        scroll.getVerticalScrollBar().setFocusable(false);
        scroll.getVerticalScrollBar().setUnitIncrement(area.getFontMetrics(area.getFont()).getHeight());
        scroll.getAccessibleContext().setAccessibleName(title);
        scroll.setPreferredSize(new java.awt.Dimension(
                width + scroll.getVerticalScrollBar().getPreferredSize().width + 4, Math.min(height, QUESTION_HEIGHT)));
        javax.swing.InputMap keys = scroll.getInputMap(javax.swing.JComponent.WHEN_IN_FOCUSED_WINDOW);
        String[][] bound = {{"UP", "unitScrollUp"}, {"DOWN", "unitScrollDown"}, {"PAGE_UP", "scrollUp"},
            {"PAGE_DOWN", "scrollDown"}, {"HOME", "scrollHome"}, {"END", "scrollEnd"}};
        for (String[] key : bound) {
            keys.put(javax.swing.KeyStroke.getKeyStroke(key[0]), key[1]);
        }
        return scroll;
    }

    static SecretHosts.Answer showQuestion(String title, String text) {
        return showQuestion(title, text, Bundle.ApiClientTopComponent_secretHostSend());
    }

    static SecretHosts.Answer showQuestion(String title, String text, String send) {
        if (java.awt.GraphicsEnvironment.isHeadless()) {
            return SecretHosts.Answer.NOBODY;
        }
        String dont = Bundle.ApiClientTopComponent_secretHostDont();
        javax.swing.JScrollPane question = questionPane(text, title); // PlainDialogs text in it
        NotifyDescriptor d = new NotifyDescriptor(
                question, title,
                NotifyDescriptor.DEFAULT_OPTION, NotifyDescriptor.WARNING_MESSAGE,
                new Object[]{send, dont}, dont);
        return send.equals(DialogDisplayer.getDefault().notify(d))
                ? SecretHosts.Answer.SEND : SecretHosts.Answer.DONT;
    }
}
