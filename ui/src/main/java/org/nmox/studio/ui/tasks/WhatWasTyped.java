package org.nmox.studio.ui.tasks;

import java.awt.BorderLayout;
import java.awt.Toolkit;
import java.awt.datatransfer.StringSelection;
import java.util.StringJoiner;
import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTextArea;
import javax.swing.text.JTextComponent;
import org.nmox.studio.core.util.TextDirection;
import org.openide.DialogDescriptor;
import org.openide.DialogDisplayer;
import org.openide.NotifyDescriptor;

/**
 * Gives back what a person typed in a dialog of the Task Board whose answer
 * could not be taken, because another board came on screen under it or
 * its file changed on disk
 * (3.24.23, ledger 181). It goes nowhere by itself: the board it was meant
 * for may be another project's, and the clipboard is the person's.
 */
final class WhatWasTyped {

    private WhatWasTyped() {
    }

    /** What stands in {@code fields}, one below the other. */
    static String in(JTextComponent... fields) {
        StringJoiner lines = new StringJoiner("\n");
        for (JTextComponent field : fields) {
            if (!field.getText().isBlank()) {
                lines.add(field.getText());
            }
        }
        return lines.toString();
    }

    /** What is typed beyond what the dialog opened with; empty when nothing is. */
    static String since(String before, String after) {
        return after.equals(before) ? "" : after.strip();
    }

    /** Shows it under the sentence that says why; nothing where nothing was typed. EDT. */
    static void show(String why, String typed) {
        if (typed.isEmpty()) {
            return;
        }
        JTextArea text = TextDirection.followsReader(new JTextArea(typed, 8, 44));
        text.setEditable(false);
        text.setLineWrap(true);
        text.setWrapStyleWord(true);
        text.setCaretPosition(0);
        text.getAccessibleContext().setAccessibleName(Bundle.TasksTopComponent_whatWasTyped());
        JPanel panel = new JPanel(new BorderLayout(0, 6));
        panel.setBorder(BorderFactory.createEmptyBorder(8, 8, 8, 8));
        panel.add(new javax.swing.JLabel(why), BorderLayout.NORTH);
        panel.add(new JScrollPane(text), BorderLayout.CENTER);
        JButton copy = new JButton(Bundle.TasksTopComponent_copyToClipboard());
        copy.addActionListener(e -> Toolkit.getDefaultToolkit().getSystemClipboard()
                .setContents(new StringSelection(typed), null));
        DialogDescriptor d = new DialogDescriptor(panel, Bundle.TasksTopComponent_whatWasTyped());
        d.setOptions(new Object[]{copy, NotifyDescriptor.CANCEL_OPTION});
        d.setClosingOptions(new Object[]{NotifyDescriptor.CANCEL_OPTION});
        DialogDisplayer.getDefault().notify(d);
    }
}
