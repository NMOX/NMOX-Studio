package org.nmox.studio.core.util;

import javax.swing.JTextArea;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class PlainDialogsTest {

    @Test
    @DisplayName("a message that looks like markup stays characters: read-only, wrapping, named, whole")
    void plainNeverInterprets() {
        String hostile = "Could not open x.js — <html><img src=\"http://evil/x\"> " + "long ".repeat(30) + "\nsecond line";
        JTextArea area = PlainDialogs.plain(hostile, "Message");
        assertThat(area.getText()).isEqualTo(hostile);
        assertThat(area.isEditable()).isFalse();
        assertThat(area.getLineWrap()).isTrue();
        assertThat(area.getWrapStyleWord()).isTrue();
        assertThat(area.isFocusable()).as("never a focus stop — the safe-default button keeps the keyboard").isFalse();
        assertThat(area.getAccessibleContext().getAccessibleName()).isEqualTo("Message");
        assertThat(area.getAccessibleContext().getAccessibleText().getCharCount()).isEqualTo(hostile.length());
    }

    @Test
    @DisplayName("columns follow the longest line within a sane band; null text is empty")
    void sizing() {
        assertThat(PlainDialogs.plain("short", "n").getColumns()).isEqualTo(24);
        assertThat(PlainDialogs.plain("x".repeat(200) + "\ny", "n").getColumns()).isEqualTo(72);
        assertThat(PlainDialogs.plain("x".repeat(40), "n").getColumns()).isEqualTo(40);
        assertThat(PlainDialogs.plain(null, "n").getText()).isEmpty();
    }

    private static void lay(java.awt.Container box) {
        box.doLayout();
        for (java.awt.Component c : box.getComponents()) {
            if (c instanceof java.awt.Container inner) {
                lay(inner);
            }
        }
    }

    @Test
    @DisplayName("a long message says the height it has when it wraps, before it has a width and while it is a few pixels wide")
    void heightOfTheWrappedText() {
        JTextArea area = PlainDialogs.plain("word ".repeat(60) + "\n\n" + "word ".repeat(20), "Message");
        java.awt.Dimension first = area.getPreferredSize();
        int line = area.getFontMetrics(area.getFont()).getHeight();
        assertThat(first.height).as("three lines, an empty one and the last").isBetween(5 * line, 7 * line);
        area.setSize(3, 3);
        assertThat(area.getPreferredSize()).isEqualTo(first);
        area.setSize(first);
        assertThat(area.getPreferredSize()).isEqualTo(first);
        area.setSize(first.width / 2, 3);
        assertThat(area.getPreferredSize().height).as("a narrower one is higher").isGreaterThan(first.height);
    }

    @Test
    @DisplayName("the text is inside its option pane also when the pane was laid out narrow once")
    void insideItsPane() {
        JTextArea area = PlainDialogs.plain("word ".repeat(60) + "\n\n" + "word ".repeat(20), "Message");
        javax.swing.JOptionPane pane = new javax.swing.JOptionPane(area);
        java.awt.Dimension wanted = pane.getPreferredSize();
        pane.setSize(40, 20);
        lay(pane);
        pane.setSize(wanted);
        lay(pane);
        java.awt.Rectangle at = javax.swing.SwingUtilities.convertRectangle(area.getParent(), area.getBounds(), pane);
        assertThat(new java.awt.Rectangle(wanted).contains(at)).as("%s in %s", at, wanted).isTrue();
        assertThat(area.getHeight()).isGreaterThanOrEqualTo(area.getPreferredSize().height);
    }
}
