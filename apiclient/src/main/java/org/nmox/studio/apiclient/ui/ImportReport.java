package org.nmox.studio.apiclient.ui;

import java.awt.BorderLayout;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.util.List;
import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTextArea;
import org.nmox.studio.core.util.PlainDialogs;
import org.openide.util.NbBundle.Messages;

/**
 * What an import could not bring across whole, kept on screen until the
 * user closes it.
 *
 * <p>Every importer's notes used to be joined into the status strip, which
 * clears itself after 2.5 seconds: "12 scripts not imported, a credential
 * is now in a committable file" was shown for the time it takes to look up
 * from the file chooser. A loss the user cannot re-read is a silent loss.
 * So the notes ride a dialog — one note to a line, a Copy button for the
 * ticket or the commit message — and the strip keeps a one-line summary
 * that says the report exists.
 *
 * <p>ONE path for every importer (Postman collection and environment,
 * Insomnia, OpenAPI, HAR, curl, .http): {@code ImportReportWiringTest}
 * holds that no importer joins its notes into the strip again.
 *
 * <p>Every note is external text — request names, header names, variable
 * names out of a file somebody else wrote — so it is shown through
 * {@link PlainDialogs}: a text area, which cannot render markup.
 */
@Messages({
    "ImportReport_title=Import report",
    "ImportReport_copy=Copy",
    "ImportReport_copyA11y=Copy the import report",
    "ImportReport_copied=Copied",
    "ImportReport_inStrip=Import report: {0,choice,0#{0,number,0} notes|1#{0,number,0} note|1<{0,number,0} notes}."
})
final class ImportReport {

    /** Rows the dialog shows before it scrolls. */
    static final int MAX_ROWS = 18;

    private ImportReport() {
    }

    /**
     * The strip's line: the summary (a finished sentence), and — when there
     * are notes — that a report holding this many exists. The notes
     * themselves never ride the strip.
     */
    static String stripLine(String summary, List<String> notes) {
        return notes.isEmpty() ? summary : summary + " " + Bundle.ImportReport_inStrip(notes.size());
    }

    /**
     * The report as text: the summary (a finished sentence), a blank line,
     * then one note per line. A note that carries a line break of its own (a request name can)
     * is folded onto one line, so a line is always exactly one note.
     */
    static String text(String summary, List<String> notes) {
        StringBuilder sb = new StringBuilder(oneLine(summary)).append('\n');
        for (String note : notes) {
            sb.append('\n').append("• ").append(oneLine(note));
        }
        return sb.toString();
    }

    private static String oneLine(String s) {
        return s == null ? "" : s.replaceAll("[ \\t]*[\\r\\n]+[ \\t]*", " ").strip();
    }

    /** The dialog's content: the text, scrolling past {@link #MAX_ROWS}, and Copy. */
    static JPanel panel(String summary, List<String> notes) {
        String text = text(summary, notes);
        JTextArea area = PlainDialogs.plain(text, Bundle.ImportReport_title());
        area.setColumns(72);
        area.setRows(Math.min(MAX_ROWS, Math.max(4, 2 + notes.size() * 2)));
        JScrollPane scroll = new JScrollPane(area);
        scroll.setBorder(BorderFactory.createEmptyBorder());
        JButton copy = new JButton(Bundle.ImportReport_copy());
        copy.setToolTipText(Bundle.ImportReport_copyA11y());
        copy.getAccessibleContext().setAccessibleName(Bundle.ImportReport_copyA11y());
        copy.addActionListener(e -> {
            try {
                java.awt.Toolkit.getDefaultToolkit().getSystemClipboard().setContents(
                        new java.awt.datatransfer.StringSelection(text), null);
                copy.setText(Bundle.ImportReport_copied());
            } catch (java.awt.HeadlessException | IllegalStateException unavailable) {
                // no clipboard, or another process holds it: the text is
                // still on screen, and the button does not claim otherwise
            }
        });
        JPanel buttons = new JPanel(new FlowLayout(FlowLayout.LEADING, 0, 0));
        buttons.add(copy);
        JPanel panel = new JPanel(new BorderLayout(0, 8));
        panel.add(scroll, BorderLayout.CENTER);
        panel.add(buttons, BorderLayout.SOUTH);
        Dimension d = panel.getPreferredSize();
        panel.setPreferredSize(new Dimension(Math.max(d.width, 480), d.height));
        return panel;
    }

    /** EDT: shows the report and returns when the user has closed it. */
    static void show(String summary, List<String> notes) {
        JPanel panel = panel(summary, notes);
        org.openide.NotifyDescriptor d = new org.openide.NotifyDescriptor.Message(panel,
                org.openide.NotifyDescriptor.INFORMATION_MESSAGE);
        d.setTitle(Bundle.ImportReport_title());
        org.openide.DialogDisplayer.getDefault().notify(d);
    }
}
