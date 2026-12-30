package org.nmox.studio.core.util;

import java.awt.Dimension;
import java.awt.Insets;
import javax.swing.JTextArea;
import javax.swing.UIManager;
import javax.swing.text.View;

/**
 * Dialog messages that show external text as TEXT (v2.86.0, the
 * v2.85.0 review's find made a law): a {@code String} handed to a
 * NotifyDescriptor is laid out by Swing's option pane as one
 * label per line and per wrapped fragment, and a {@code JLabel} whose
 * text starts with {@code <html>} RENDERS it — the v1.208.0 class. Any
 * message carrying an exception's words, a file name, a tool's output
 * or a catalog's prose is one line break away from painting markup, so
 * every such message rides a read-only wrapping text area instead: it
 * never interprets, it reads whole to a screen reader, and it looks
 * like the label it replaces. Pure Swing (core carries no dialogs
 * dependency): a site writes
 * {@code new NotifyDescriptor.Message(PlainDialogs.plain(text, "Message"), type)}
 * and PlainMessageGateTest refuses any other non-literal String. The
 * one place the shape is spelled — the html-render law's dialog half,
 * {@link PlainTables} its table half.
 */
public final class PlainDialogs {

    private PlainDialogs() {
    }

    /** As wide as a message has to be before its own width counts. */
    private static final int LEAST_COLUMNS = 24;

    /**
     * Says how high it is at the width it will have. A wrapping text area
     * answers for the width it has at the moment: with none, as if it did
     * not wrap; and the platform's dialog lays its parts out once while
     * they are a few pixels wide, one letter to a line. The box around the
     * message kept that height, thousands of pixels, and put the text in the
     * middle of it: a message of three lines or more was an icon and two
     * buttons, with the words far below the dialog's edge (3.24.8).
     */
    private static final class Message extends JTextArea {

        private static final long serialVersionUID = 1L;

        Message(String text) {
            super(text);
        }

        @Override
        public Dimension getPreferredSize() {
            Dimension size = super.getPreferredSize();
            if (!getLineWrap() || getColumns() == 0) {
                return size;
            }
            Insets in = getInsets();
            int least = LEAST_COLUMNS * getColumnWidth();
            int width = getWidth() - in.left - in.right;
            View text = getUI().getRootView(this);
            text.setSize(width >= least ? width : getColumns() * getColumnWidth(), Short.MAX_VALUE);
            size.height = (int) Math.ceil(text.getPreferredSpan(View.Y_AXIS)) + in.top + in.bottom;
            return size;
        }
    }

    /** A read-only, wrapping, named text area sized like a message label. */
    public static JTextArea plain(String text, String accessibleName) {
        JTextArea area = org.nmox.studio.core.util.TextDirection.followsReader(new Message(text == null ? "" : text));
        area.setEditable(false);
        // never a focus stop: a confirmation's keyboard flow belongs to its
        // safe-default button (the v1.98.0 law — Enter answers No), and a
        // focusable area between the question and the buttons would take
        // it; assistive technology still reads the text as it reads a label
        area.setFocusable(false);
        area.setLineWrap(true);
        area.setWrapStyleWord(true);
        area.setOpaque(false);
        area.setColumns(Math.min(72, Math.max(LEAST_COLUMNS, longestLine(area.getText()))));
        area.setFont(UIManager.getFont("Label.font"));
        area.setBorder(null);
        area.getAccessibleContext().setAccessibleName(accessibleName);
        return area;
    }


    static int longestLine(String text) {
        int longest = 0;
        for (String line : text.split("\n", -1)) {
            longest = Math.max(longest, line.length());
        }
        return longest;
    }
}
