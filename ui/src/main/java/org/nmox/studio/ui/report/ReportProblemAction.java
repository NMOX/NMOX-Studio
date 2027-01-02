package org.nmox.studio.ui.report;

import java.awt.datatransfer.StringSelection;
import java.awt.event.ActionEvent;
import java.awt.event.ActionListener;
import java.io.File;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.util.Locale;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTextArea;
import javax.swing.JTextField;
import javax.swing.SwingUtilities;
import org.nmox.studio.core.util.Versions;
import org.openide.DialogDisplayer;
import org.openide.NotifyDescriptor;
import org.openide.awt.ActionID;
import org.openide.awt.ActionReference;
import org.openide.awt.ActionRegistration;
import org.openide.awt.StatusDisplayer;
import org.openide.modules.Places;
import org.openide.util.NbBundle.Messages;
import org.openide.util.RequestProcessor;

/**
 * Help ▸ Report a Problem… — a bug report with the right diagnostics and
 * nothing secret. The log tail is read OFF the EDT and bounded (the last
 * 64 KB of messages.log, then the last {@link ProblemReport#MAX_LOG_LINES}
 * lines), and so is that of the session before, which holds the crash a
 * person writes about after they have started again ({@link LastSession}). It is redacted (home path, login, credential shapes), and shown in an
 * EDITABLE dialog that says exactly what leaves: nothing, until the user
 * opens the pre-filled GitHub issue page and presses Submit there, or
 * copies the text. NMOX Studio sends no bytes anywhere.
 */
@ActionID(category = "Help", id = "org.nmox.studio.ui.report.ReportProblemAction")
@ActionRegistration(displayName = "#CTL_ReportProblemAction", lazy = true)
@ActionReference(path = "Menu/Help", position = 227)
@Messages({
    "CTL_ReportProblemAction=Report a Problem…",
    "ReportProblemAction_gathering=Gathering diagnostics…",
    "ReportProblemAction_areaName=Problem report, editable",
    "ReportProblemAction_subject=What went wrong, in a few words:",
    "ReportProblemAction_noteWhole=This is the whole report. NMOX Studio sends nothing.",
    "ReportProblemAction_noteOpen=Open on GitHub pre-fills a new issue that you submit yourself; Copy puts the text on the clipboard.",
    "ReportProblemAction_open=Open on GitHub",
    "ReportProblemAction_copy=Copy",
    "ReportProblemAction_cancel=Cancel",
    "ReportProblemAction_title=Report a Problem",
    "ReportProblemAction_copied=Report copied to the clipboard.",
    "ReportProblemAction_clipped=The log tail was clipped to fit the issue URL — the full report is on your clipboard.",
    "ReportProblemAction_noBrowser=No browser could be opened — the report is on your clipboard; paste it at {0}"
})
public final class ReportProblemAction implements ActionListener {

    private static final RequestProcessor RP = new RequestProcessor("Report a Problem", 1, true);
    /** A title longer than this is cut: it goes into the address as well. */
    private static final int MAX_SUBJECT = 120;

    @Override
    public void actionPerformed(ActionEvent e) {
        open(null);
    }

    /** The report, about one error when {@code about} is one. Any thread. */
    static void open(Throwable about) {
        StatusDisplayer.getDefault().setStatusText(Bundle.ReportProblemAction_gathering());
        RP.post(() -> {
            LoggedErrors.writeOut(); // or the log ends some seconds before what the person has just seen
            String version = runningVersion();
            String os = System.getProperty("os.name") + " " + System.getProperty("os.version")
                    + " (" + System.getProperty("os.arch") + ")";
            String java = System.getProperty("java.version") + " (" + System.getProperty("java.vendor") + ")";
            String body = ProblemReport.compose(version, os, java, environment(System.getProperty("netbeans.home"),
                    Locale.getDefault(), System.getenv("XDG_SESSION_TYPE"), System.getenv("XDG_CURRENT_DESKTOP")),
                    errorText(about), logPart(readLogTail()), before(LastSession.broken()), lastFailure());
            String title = "NMOX Studio " + (version == null ? "dev" : version) + ": ";
            SwingUtilities.invokeLater(() -> dialog(title, body));
        });
    }

    private static String logPart(String log) {
        return ProblemReport.logPart(log, System.getProperty("user.home"), System.getProperty("user.name"));
    }

    /** One error with its trace, as a log would hold it. */
    static String errorText(Throwable about) {
        if (about == null) {
            return "";
        }
        StringWriter trace = new StringWriter();
        about.printStackTrace(new PrintWriter(trace, true));
        return logPart(trace.toString());
    }

    /**
     * What the session before left. After one that ended well only its last
     * error is told: the rest of a good day is nobody's business.
     */
    static ProblemReport.Before before(boolean broken) {
        String log = LastSession.log();
        String home = System.getProperty("user.home");
        String user = System.getProperty("user.name");
        return new ProblemReport.Before(broken, broken ? logPart(log)
                : ProblemReport.shortLines(ProblemReport.lastError(ProblemReport.redact(log, home, user))),
                broken ? ProblemReport.shortLines(ProblemReport.redact(LastSession.crash(), home, user)) : "");
    }

    private static File logFolder() {
        File userdir = Places.getUserDirectory();
        return userdir == null ? null : new File(new File(userdir, "var"), "log");
    }

    /**
     * The rack's last failed run this session, through the same bounded
     * FailureContext KVASIR explains (command, exit code, at most five
     * error lines, duration) — redacted like the log tail, since a
     * command line can carry a path or a token. Null when nothing failed.
     */
    static ProblemReport.LastFailure lastFailure() {
        try {
            org.nmox.studio.rack.service.RackService rs = org.nmox.studio.rack.service.RackService.getDefault();
            File dir = rs == null ? null : rs.getRack().getProjectDir();
            String project = dir == null ? "" : dir.getName();
            return org.nmox.studio.rack.engine.KvasirClient.FailureContext
                    .fromRecorder(org.nmox.studio.rack.engine.FlightRecorder.getDefault(), project)
                    .map(f -> new ProblemReport.LastFailure(f.device(),
                            ProblemReport.redact(f.command(), System.getProperty("user.home"),
                                    System.getProperty("user.name")),
                            f.exitCode(),
                            ProblemReport.errorPart(f.errorLines(), System.getProperty("user.home"),
                                    System.getProperty("user.name")),
                            f.durationMs()))
                    .orElse(null);
        } catch (RuntimeException | LinkageError unavailable) {
            return null; // no rack in this session: the report simply has no failed run
        }
    }

    /** What decides how a window behaves and had to be asked for: the installer, the language, the Linux desktop. */
    static java.util.List<String> environment(String where, Locale language, String session, String desktop) {
        java.util.List<String> lines = new java.util.ArrayList<>();
        String installed = ProblemReport.howInstalled(where);
        if (!installed.isEmpty()) {
            lines.add("Installed as: " + installed);
        }
        lines.add("Language: " + language.toLanguageTag());
        String linux = java.util.stream.Stream.of(desktop, session).filter(s -> s != null && !s.isBlank())
                .collect(java.util.stream.Collectors.joining(", "));
        if (!linux.isEmpty()) {
            lines.add("Desktop: " + linux);
        }
        return lines;
    }

    static String runningVersion() {
        String v = org.nmox.studio.core.util.ProductVersion.number();
        return org.nmox.studio.core.util.Versions.isStamped(v) ? v : null;
    }

    /** The last 64 KB of the userdir's messages.log; empty when absent. */
    static String readLogTail() {
        File folder = logFolder();
        return folder == null ? "" : LastSession.end(new File(folder, "messages.log"));
    }

    /** Where the person says what went wrong. Enter goes on to the report: the button it would press is Cancel. */
    static JTextField subjectField(JTextArea report) {
        JTextField subject = org.nmox.studio.core.util.TextDirection.followsReader(new JTextField());
        subject.addActionListener(enter -> report.requestFocusInWindow());
        return subject;
    }

    /** The title of the issue: the version, and what the person says went wrong. */
    static String titled(String title, String subject) {
        String said = ProblemReport.redact(subject.strip(), System.getProperty("user.home"), System.getProperty("user.name"));
        return title + (said.length() <= MAX_SUBJECT ? said
                : said.substring(0, said.offsetByCodePoints(0, said.codePointCount(0, MAX_SUBJECT))) + "\u2026");
    }

    private static void dialog(String title, String body) {
        StatusDisplayer.getDefault().setStatusText("");
        JTextArea area = org.nmox.studio.core.util.TextDirection.keepLeftToRight(new JTextArea(body, 26, 88));
        area.setLineWrap(true);
        area.setWrapStyleWord(true);
        area.setCaretPosition(0);
        area.getAccessibleContext().setAccessibleName(Bundle.ReportProblemAction_areaName());
        JPanel panel = new JPanel(new java.awt.BorderLayout(0, 6));
        // two short labels, not one long line: a single-line label widens the
        // dialog past a laptop screen (the v2.69.6 walk), and the body is clamped
        JPanel note = new JPanel(new java.awt.GridLayout(2, 1));
        note.add(new JLabel(Bundle.ReportProblemAction_noteWhole()));
        note.add(new JLabel(Bundle.ReportProblemAction_noteOpen()));
        JTextField subject = subjectField(area);
        JLabel asked = new JLabel(Bundle.ReportProblemAction_subject());
        asked.setLabelFor(subject);
        JPanel named = new JPanel(new java.awt.BorderLayout(6, 0));
        named.add(asked, java.awt.BorderLayout.LINE_START);
        named.add(subject, java.awt.BorderLayout.CENTER);
        JPanel top = new JPanel(new java.awt.BorderLayout(0, 6));
        top.add(note, java.awt.BorderLayout.NORTH);
        top.add(named, java.awt.BorderLayout.SOUTH);
        panel.add(top, java.awt.BorderLayout.NORTH);
        panel.add(org.nmox.studio.ui.util.DialogFit.toScreen(new JScrollPane(area)), java.awt.BorderLayout.CENTER);
        Object open = Bundle.ReportProblemAction_open();
        Object copy = Bundle.ReportProblemAction_copy();
        Object cancel = Bundle.ReportProblemAction_cancel();
        NotifyDescriptor nd = new NotifyDescriptor(panel, Bundle.ReportProblemAction_title(), NotifyDescriptor.DEFAULT_OPTION,
                NotifyDescriptor.PLAIN_MESSAGE, new Object[]{open, copy, cancel}, cancel);
        Object answer = DialogDisplayer.getDefault().notify(nd);
        String text = area.getText();
        if (copy.equals(answer)) {
            copy(text);
            StatusDisplayer.getDefault().setStatusText(Bundle.ReportProblemAction_copied());
        } else if (open.equals(answer)) {
            String url = ProblemReport.issueUrl(titled(title, subject.getText()), text);
            if (ProblemReport.clipped(url)) {
                copy(text);
                StatusDisplayer.getDefault().setStatusText(Bundle.ReportProblemAction_clipped());
            }
            try {
                java.awt.Desktop.getDesktop().browse(java.net.URI.create(url));
            } catch (Exception ex) {
                copy(text);
                StatusDisplayer.getDefault().setStatusText(Bundle.ReportProblemAction_noBrowser(ProblemReport.NEW_ISSUE));
            }
        }
    }

    private static void copy(String text) {
        java.awt.Toolkit.getDefaultToolkit().getSystemClipboard()
                .setContents(new StringSelection(text), null);
    }
}
