package org.nmox.studio.dbstudio.ui;

import org.nmox.studio.core.util.PlainText;
import java.awt.BorderLayout;
import java.awt.Font;
import java.util.List;
import javax.swing.BorderFactory;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTextArea;
import org.nmox.studio.dbstudio.engine.Undo;
import org.openide.DialogDescriptor;
import org.openide.DialogDisplayer;
import org.openide.NotifyDescriptor;
import org.openide.util.NbBundle.Messages;

/**
 * The modal "here is exactly what Apply will run" preview: the UPDATE
 * statements verbatim in a read-only monospaced area, a one-line
 * summary, and Apply/Cancel. Nothing executes unless the user chooses
 * Apply — the SQL shown is the SQL run, no rewriting in between. When a
 * session's backslash mode has moved since the grid was armed, Apply
 * runs nothing and the NEXT preview shows the statements rewritten
 * ({@code EditSession.applyTo}); they are never rewritten behind this
 * dialog.
 *
 * <p>Thin by design (JaCoCo-excluded as a *Dialog): the statements
 * were built and validated by the tested {@code EditSession}/
 * {@code UpdateBuilder} pair before this dialog ever opens.
 */
@Messages({
    // chrome (shift-2970): every user-visible English string of this dialog.
    // Counts are formatted {n,number,0} so MessageFormat never groups the
    // digits where the old concatenation printed them bare.
    "ApplyPreviewDialog_summary={0,choice,0#{0,number,0} UPDATE statements|1#{0,number,0} UPDATE statement|1<{0,number,0} UPDATE statements} \u00b7 {1,choice,0#{1,number,0} rows|1#{1,number,0} row|1<{1,number,0} rows} of {2}",
    "ApplyPreviewDialog_sqlA11y=SQL to apply",
    // 3.14: what Apply promises, said before it runs (JdbcApply holds it)
    // The count is of rows of THIS table that the statement itself changed:
    // what a trigger or a rule does elsewhere is not in it (measured on
    // PostgreSQL 16, a DO ALSO rule), so the note does not promise it.
    "ApplyPreviewDialog_note=<html><small>The statements run as one transaction. Each must change exactly one row of this table: if one fails or does not, none of them is kept and your edits stay in the grid. Rows that a trigger or a rule changes elsewhere are not counted.</small></html>",
    // a MySQL or MariaDB table whose engine has no transactions: {0} is the engine
    "ApplyPreviewDialog_noteNoTransactions=<html><small>This table is stored by the {0} engine, which has no transactions: each statement is kept as soon as it runs. Apply stops at the first one that fails or does not change exactly one row, and what ran before it stays changed.</small></html>",
    // the engine could not be read, or is not one known to have transactions: {0} is the table
    "ApplyPreviewDialog_noteUndoUnknown=<html><small>DB Studio could not confirm that {0} is stored by an engine that has transactions, so a failed Apply may not be undone. Apply stops at the first statement that fails or does not change exactly one row, and what ran before it may stay changed.</small></html>",
    "ApplyPreviewDialog_apply=Apply",
    "ApplyPreviewDialog_title=Apply Edits"
})
final class ApplyPreviewDialog {

    private ApplyPreviewDialog() {
    }

    /**
     * What the preview promises, for a table whose engine has
     * transactions, for one whose engine has none, and for one nobody
     * could read it of: on the last two "none of them is kept" would be
     * false or a guess, and the user is told before pressing Apply, not
     * after. Both names come from the server and are escaped: the note is
     * markup.
     */
    static String note(Undo undo, String tableName) {
        return switch (undo.promise()) {
            case WHOLE -> Bundle.ApplyPreviewDialog_note();
            case NONE -> Bundle.ApplyPreviewDialog_noteNoTransactions(PlainText.escape(undo.engine()));
            case UNKNOWN -> Bundle.ApplyPreviewDialog_noteUndoUnknown(PlainText.escape(tableName));
        };
    }

    /**
     * Shows the preview. Returns true only when the user chose Apply.
     *
     * @param undo what a rollback can undo on this table
     */
    static boolean confirm(List<String> statements, int rowCount, String tableName, Undo undo) {
        JPanel panel = new JPanel(new BorderLayout(0, 6));
        panel.setBorder(BorderFactory.createEmptyBorder(10, 12, 8, 12));

        JLabel summary = new JLabel(PlainText.plain(
                Bundle.ApplyPreviewDialog_summary(statements.size(), rowCount, tableName)));
        summary.setFont(summary.getFont().deriveFont(Font.BOLD));
        panel.add(summary, BorderLayout.NORTH);

        JTextArea sql = org.nmox.studio.core.util.TextDirection.keepLeftToRight(
                new JTextArea(String.join("\n", statements)));
        sql.getAccessibleContext().setAccessibleName(Bundle.ApplyPreviewDialog_sqlA11y());
        sql.setEditable(false);
        sql.setFont(new Font(Font.MONOSPACED, Font.PLAIN, 12));
        sql.setLineWrap(false);
        JScrollPane scroll = new JScrollPane(sql);
        scroll.setPreferredSize(new java.awt.Dimension(560, Math.min(300, 60 + statements.size() * 18)));
        panel.add(scroll, BorderLayout.CENTER);

        // PLAIN-LABEL-EXEMPT: the note means its markup (small text that wraps). The one
        // value spliced into it, the engine's or the table's name as the server gave it, is
        // escaped in note() before it gets here, and ApplyReportTest holds that.
        panel.add(new JLabel(note(undo, tableName)), BorderLayout.SOUTH);

        Object applyOption = Bundle.ApplyPreviewDialog_apply();
        // Cancel is the initialValue (the focused/default button), so a
        // reflexive Enter does NOT run the UPDATEs against the live DB —
        // the v1.98.0 dialog-safety law applied to the one destructive
        // dialog in the module.
        DialogDescriptor descriptor = new DialogDescriptor(panel, Bundle.ApplyPreviewDialog_title(), true,
                new Object[]{applyOption, NotifyDescriptor.CANCEL_OPTION},
                NotifyDescriptor.CANCEL_OPTION, DialogDescriptor.DEFAULT_ALIGN, null, null);
        return applyOption.equals(DialogDisplayer.getDefault().notify(descriptor));
    }
}
