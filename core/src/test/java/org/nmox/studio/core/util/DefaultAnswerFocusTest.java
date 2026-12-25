package org.nmox.studio.core.util;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;
import javax.swing.JButton;
import javax.swing.JPanel;
import javax.swing.JTextField;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** Law: the space bar answers a question no differently from Enter, until the person moves. */
class DefaultAnswerFocusTest {

    private final JButton send = new JButton("Send");
    private final JButton dont = new JButton("Don't Send");
    private final JPanel answers = new JPanel();

    DefaultAnswerFocusTest() {
        send.putClientProperty(DefaultAnswerFocus.MARK, false);
        dont.putClientProperty(DefaultAnswerFocus.MARK, true);
        answers.add(send);
        answers.add(dont);
    }

    @Test
    @DisplayName("focus on another answer moves to the default one")
    void movesBetweenAnswers() {
        assertThat(DefaultAnswerFocus.instead(send, dont)).isSameAs(dont);
    }

    @Test
    @DisplayName("the platform's Cancel as the default beside a Delete of our own: the focus goes to Cancel")
    void ontoThePlatformsCancel() {
        dont.putClientProperty(DefaultAnswerFocus.MARK, false);
        assertThat(DefaultAnswerFocus.instead(send, dont)).isSameAs(dont);
    }

    @Test
    @DisplayName("never onto the platform's own OK or Yes: on a Mac the focus is on Cancel, and a stray space is a no")
    void neverOntoThePlatformsYes() {
        JButton ok = new JButton("OK");
        answers.add(ok);
        assertThat(DefaultAnswerFocus.instead(dont, ok)).isNull();
    }

    @Test
    @DisplayName("once per dialog: after that the focus is the person's")
    void onlyTheFirstTime() {
        JPanel root = new JPanel();
        assertThat(DefaultAnswerFocus.first(root)).isTrue();
        assertThat(DefaultAnswerFocus.first(root)).isFalse();
        assertThat(DefaultAnswerFocus.first(new JPanel())).isTrue();
    }

    @Test
    @DisplayName("focus already on the default answer, or on nothing, stays")
    void staysOnTheDefault() {
        assertThat(DefaultAnswerFocus.instead(dont, dont)).isNull();
        assertThat(DefaultAnswerFocus.instead(null, dont)).isNull();
        assertThat(DefaultAnswerFocus.instead(send, null)).isNull();
    }

    @Test
    @DisplayName("a form keeps the focus in its field, and a button of its own panel keeps it too")
    void leavesFormsAlone() {
        assertThat(DefaultAnswerFocus.instead(new JTextField(), dont)).isNull();
        JButton browse = new JButton("Browse");
        browse.putClientProperty(DefaultAnswerFocus.MARK, false);
        new JPanel().add(browse);
        assertThat(DefaultAnswerFocus.instead(browse, dont)).isNull();
    }

    @Test
    @DisplayName("a default answer that cannot take the focus is not given it")
    void skipsADisabledDefault() {
        dont.setEnabled(false);
        assertThat(DefaultAnswerFocus.instead(send, dont)).isNull();
        dont.setEnabled(true);
        dont.setFocusable(false);
        assertThat(DefaultAnswerFocus.instead(send, dont)).isNull();
    }

    @Test
    @DisplayName("the platform is told to run it when the window shows")
    void isRegistered() throws Exception {
        String all = "";
        var found = getClass().getClassLoader().getResources("META-INF/namedservices/Modules/UIReady/java.lang.Runnable");
        while (found.hasMoreElements()) {
            try (var in = found.nextElement().openStream()) {
                all += new String(in.readAllBytes(), StandardCharsets.UTF_8);
            }
        }
        assertThat(all).contains(DefaultAnswerFocus.class.getName());
    }
}
