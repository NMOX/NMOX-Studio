package org.nmox.studio.rack.projectstudio;

import java.awt.Color;
import java.util.function.Predicate;
import javax.swing.JLabel;
import javax.swing.SwingUtilities;
import org.nmox.studio.core.process.InstallHints;
import org.nmox.studio.core.process.ToolLocator;
import org.nmox.studio.core.util.PlainText;
import org.openide.util.NbBundle;
import org.openide.util.RequestProcessor;

/**
 * "requires node (npm) — ✗ not found · brew install node": one line under a
 * choice that needs a tool, said before the person presses the button
 * (3.24.29). New Learning Space had it; New Project and New Experiment created
 * the project first and then reported a failed download.
 *
 * <p>The tool is looked for off the event thread and each time it is asked
 * about, so a tool installed while the dialog stands is seen at the next
 * choice. An answer that comes after another tool was asked about is dropped.
 */
@NbBundle.Messages({
    "ToolLine_checking=requires {0} — checking…",
    "ToolLine_found=requires {0} — ✓ found",
    "ToolLine_nothing=needs nothing else installed",
    "ToolLine_missing=requires {0} — ✗ not found",
    "ToolLine_missingHint=requires {0} — ✗ not found · {1}"
})
public final class ToolLine extends JLabel {

    private static final Color FOUND = new Color(96, 176, 96);
    private static final Color MISSING = new Color(214, 143, 60);
    private static final Color LOOKING = new Color(128, 128, 128);
    private static final RequestProcessor LOOKS = new RequestProcessor("nmox-tool-line", 1);

    /** Test seam: whether a tool is there. */
    static Predicate<String> there = ToolLocator::isThere;

    private String asked;

    public ToolLine() {
        super(" ");
    }

    /** Says whether {@code tool} is there, with the table's way to get it; that none is needed for "", and nothing for null. */
    public void ask(String tool) {
        ask(tool, tool == null ? "" : InstallHints.of(tool));
    }

    /** The same with a hint of the caller's own. */
    public void ask(String tool, String hint) {
        asked = tool;
        if (tool == null || tool.isEmpty()) {
            setForeground(FOUND);
            setText(tool == null ? " " : Bundle.ToolLine_nothing());
            return;
        }
        setForeground(LOOKING);
        setText(PlainText.plain(Bundle.ToolLine_checking(named(tool))));
        LOOKS.post(() -> {
            boolean found = there.test(tool);
            SwingUtilities.invokeLater(() -> {
                if (tool.equals(asked)) {
                    setForeground(found ? FOUND : MISSING);
                    setText(PlainText.plain(text(tool, found, hint)));
                }
            });
        });
    }

    /** The line, pure: the verdict, and how to get a tool that is missing. */
    static String text(String tool, boolean found, String hint) {
        if (found) {
            return Bundle.ToolLine_found(named(tool));
        }
        return hint == null || hint.isBlank() ? Bundle.ToolLine_missing(named(tool)) : Bundle.ToolLine_missingHint(named(tool), hint);
    }

    /** npm is not a thing one installs: the tool that brings it, and its own name after it. */
    static String named(String tool) {
        String by = InstallHints.broughtBy(tool);
        return by.equals(tool) ? tool : by + " (" + tool + ")";
    }
}
