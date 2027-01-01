package org.nmox.studio.apiclient.ui;

import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Font;
import java.util.List;
import javax.swing.BorderFactory;
import javax.swing.BoxLayout;
import javax.swing.JButton;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTabbedPane;
import javax.swing.JTextField;
import org.nmox.studio.apiclient.api.ApiClient;
import org.nmox.studio.apiclient.api.ApiResponse;
import org.nmox.studio.apiclient.api.TestRunner;
import org.nmox.studio.apiclient.model.ApiModel.Request;
import org.nmox.studio.apiclient.ui.ApiClientTopComponent.SimpleDoc;
import org.nmox.studio.core.util.PlainText;
import org.openide.util.NbBundle.Messages;

import static org.nmox.studio.apiclient.ui.ApiClientTopComponent.FAIL_RED;
import static org.nmox.studio.apiclient.ui.ApiClientTopComponent.MONO;
import static org.nmox.studio.apiclient.ui.ApiClientTopComponent.OK_GREEN;
import static org.nmox.studio.apiclient.ui.ApiClientTopComponent.RP;
import static org.nmox.studio.apiclient.ui.ApiClientTopComponent.menuMask;

/**
 * The answer on the screen: its body with the search in it, its headers, the
 * tests' results, and what the strip says of it. What is shown belongs to
 * the workspace it was sent from, so {@link #clearResponse} takes all of it
 * away at once when the window shows another.
 */
@Messages({
    "ApiClientTopComponent_explain=Explain…",
    "ApiClientTopComponent_standards=Standards",
    "ApiClientTopComponent_explainTooltip=Ask KVASIR what this response means (sends a redacted summary — you confirm first)",
    "ApiClientTopComponent_findLabel=Find:",
    "ApiClientTopComponent_saveBody=Save…",
    "ApiClientTopComponent_saveBodyTooltip=Save the RAW response body to a file (not the pretty-printed view)",
    // numeric-only arguments on a PlainText.plain-guarded label: no <html> can lead
    "ApiClientTopComponent_matchCount={0,choice,0#{0,number,0} matches|1#{0,number,0} match|1<{0,number,0} matches}",
    "ApiClientTopComponent_matchesCapped={0,number,0}+ matches",
    "ApiClientTopComponent_noResponseToSave=No response to save — send a request first.",
    "ApiClientTopComponent_saveBodyTitle=Save response body (raw)",
    "ApiClientTopComponent_savedTruncated=Saved (response was truncated at the capture cap).",
    "ApiClientTopComponent_savedFile=Saved {0}.",
    "ApiClientTopComponent_couldNotSave=Could not save: {0}",
    "ApiClientTopComponent_cancelledAfter=Cancelled  ·  {0,number,0}ms",
    "ApiClientTopComponent_noRouteVerdict=No route — {0}  ·  {1,number,0}ms",
    "ApiClientTopComponent_bodyBrokeVerdict=HTTP {0,number,0} arrived, then {1}  ·  {2,number,0}ms",
    // the verdict strip is PlainText.plain-guarded; {0} is the numeric HTTP status
    "ApiClientTopComponent_verdict={0,number,0}  ·  {1,number,0}ms  ·  {2}",
    "ApiClientTopComponent_truncatedAt=  ·  body truncated at {0}",
    "ApiClientTopComponent_noTests=  No tests on this request.",
    "ApiClientTopComponent_gradeLine=  Security headers grade: {0}",
    "ApiClientTopComponent_nothingToGrade=  No response — nothing to grade."
})
final class ResponsePane {

    private final ApiClientTopComponent window;

    ResponsePane(ApiClientTopComponent window) {
        this.window = window;
    }

    /** EDT. Shows one answer; see {@link #showResponse}. */
    void showAnswer(ApiResponse r, List<TestRunner.Result> results, String display, Request sent, String followed) {
        showResponse(r, results, display, sent, followed);
    }

    private final javax.swing.JButton explainButton = new javax.swing.JButton(Bundle.ApiClientTopComponent_explain());
    /** The last delivered response — what Explain would disclose. */
    ApiResponse lastResponse;
    /** {@link #lastResponse} as it may leave the machine; what Explain is given. Null: no secret was sent. */
    org.nmox.studio.apiclient.api.SecretRedaction.Disclosable lastDisclosable;
    String lastMethod;
    String lastUrl;
    // response pack (v1.198.0)
    final JTextField responseFind = org.nmox.studio.core.util.TextDirection.keepLeftToRight(new JTextField());
    private final JLabel findCount = new JLabel(" ");
    private final JPanel testResults = new JPanel();
    private final JPanel standardsPanel = new JPanel();

    /**
     * Forgets the shown response and everything Explain could disclose
     * from it. Package-visible so the re-aim law is testable without a
     * live tab (v1.172.0).
     */
    void clearResponse() {
        window.runner.dropRun();
        lastResponse = null;
        lastDisclosable = null;
        lastMethod = null;
        lastUrl = null;
        explainButton.setEnabled(false);
        window.responseBody.setText("");
        window.responseHeaders.setText("");
        window.show(window.strip.clear());
        testResults.removeAll();
        standardsPanel.removeAll();
        // the find bar counts matches in the body just wiped — leaving
        // the old count up would claim matches in a response that no
        // longer exists (v1.200.0; the v1.198.0 refind sites covered the
        // send paths, this is the clearing path)
        refindInBody();
    }

    /** Test seam: what Explain would send right now, or null when disarmed. */
    ApiResponse armedResponse() {
        return explainButton.isEnabled() ? lastResponse : null;
    }

    JPanel buildResponsePanel() {
        JPanel panel = new JPanel(new BorderLayout());
        window.statusLabel.setFont(window.statusLabel.getFont().deriveFont(Font.BOLD));
        window.statusLabel.setBorder(BorderFactory.createEmptyBorder(4, 8, 4, 8));
        JPanel north = new JPanel(new BorderLayout());
        north.add(window.statusLabel, BorderLayout.CENTER);
        // KVASIR is a SOFT dependency (ledger 30): with no rack in the
        // platform the lookup misses and the button simply never appears
        if (org.nmox.studio.core.spi.KvasirAsk.find() != null) {
            explainButton.setToolTipText(Bundle.ApiClientTopComponent_explainTooltip());
            explainButton.setEnabled(false);
            explainButton.addActionListener(e -> window.explainResponse());
            north.add(explainButton, BorderLayout.LINE_END);
        }
        panel.add(north, BorderLayout.NORTH);
        JTabbedPane tabs = window.responseTabs;
        window.responseBody.setEditable(false);
        window.responseBody.setFont(MONO);
        tabs.addTab(Bundle.ApiClientTopComponent_body(), buildBodyTab());
        window.responseHeaders.setEditable(false);
        window.responseHeaders.setFont(MONO);
        tabs.addTab(Bundle.ApiClientTopComponent_headers(), new JScrollPane(window.responseHeaders));
        testResults.setLayout(new BoxLayout(testResults, BoxLayout.PAGE_AXIS));
        tabs.addTab(Bundle.ApiClientTopComponent_tests(), new JScrollPane(testResults));
        standardsPanel.setLayout(new BoxLayout(standardsPanel, BoxLayout.PAGE_AXIS));
        tabs.addTab(Bundle.ApiClientTopComponent_standards(), new JScrollPane(standardsPanel));
        panel.add(tabs, BorderLayout.CENTER);
        return panel;
    }

    // ---- response pack: find-in-body + save (v1.198.0) ----

    /** Body tab: the response text over a find bar with an honest count. */
    private JPanel buildBodyTab() {
        JPanel body = new JPanel(new BorderLayout());
        body.add(new JScrollPane(window.responseBody), BorderLayout.CENTER);

        JPanel bar = new JPanel(new BorderLayout(6, 0));
        bar.setBorder(BorderFactory.createEmptyBorder(2, 6, 2, 6));
        bar.add(new JLabel(Bundle.ApiClientTopComponent_findLabel()), BorderLayout.LINE_START);
        responseFind.getAccessibleContext().setAccessibleName(Bundle.ApiClientTopComponent_findA11y());
        bar.add(responseFind, BorderLayout.CENTER);
        JPanel east = new JPanel(new java.awt.FlowLayout(java.awt.FlowLayout.TRAILING, 6, 0));
        east.add(findCount);
        JButton saveBody = new JButton(Bundle.ApiClientTopComponent_saveBody());
        saveBody.setToolTipText(Bundle.ApiClientTopComponent_saveBodyTooltip());
        saveBody.addActionListener(e -> saveResponseBody());
        east.add(saveBody);
        bar.add(east, BorderLayout.LINE_END);
        body.add(bar, BorderLayout.SOUTH);

        responseFind.getDocument().addDocumentListener(new SimpleDoc(this::refindInBody));
        // Enter jumps to the next match (wrapping); Escape hands focus back
        responseFind.addActionListener(e -> jumpToNextMatch());
        responseFind.getInputMap().put(javax.swing.KeyStroke.getKeyStroke("ESCAPE"), "nmox-find-done");
        responseFind.getActionMap().put("nmox-find-done", new javax.swing.AbstractAction() {
            @Override
            public void actionPerformed(java.awt.event.ActionEvent e) {
                window.responseBody.requestFocusInWindow();
            }
        });
        // ⌘F / Ctrl+F in the body focuses the find field — the muscle memory
        window.responseBody.getInputMap().put(javax.swing.KeyStroke.getKeyStroke(
                java.awt.event.KeyEvent.VK_F,
                menuMask()),
                "nmox-find-in-body");
        window.responseBody.getActionMap().put("nmox-find-in-body", new javax.swing.AbstractAction() {
            @Override
            public void actionPerformed(java.awt.event.ActionEvent e) {
                responseFind.requestFocusInWindow();
                responseFind.selectAll();
            }
        });
        return body;
    }

    /** EDT. Re-highlights all matches and updates the count label. */
    private void refindInBody() {
        window.responseBody.getHighlighter().removeAllHighlights();
        String query = responseFind.getText();
        java.util.List<Integer> matches =
                ResponseSearch.matches(window.responseBody.getText(), query);
        for (int at : matches) {
            try {
                window.responseBody.getHighlighter().addHighlight(at, at + query.length(),
                        new javax.swing.text.DefaultHighlighter.DefaultHighlightPainter(
                                new Color(255, 200, 0, 120)));
            } catch (javax.swing.text.BadLocationException ex) {
                break; // text changed under us; the next refind heals it
            }
        }
        findCount.setText(PlainText.plain(query.isEmpty() ? " "
                : matches.size() >= ResponseSearch.MAX_MATCHES
                        ? Bundle.ApiClientTopComponent_matchesCapped(matches.size())
                        : Bundle.ApiClientTopComponent_matchCount(matches.size())));
    }

    private void jumpToNextMatch() {
        java.util.List<Integer> matches =
                ResponseSearch.matches(window.responseBody.getText(), responseFind.getText());
        int at = ResponseSearch.next(matches, window.responseBody.getCaretPosition());
        if (at >= 0) {
            window.responseBody.setCaretPosition(at);
            window.responseBody.moveCaretPosition(at + responseFind.getText().length());
            window.responseBody.requestFocusInWindow();
        }
    }

    /**
     * Saves the RAW body of the response on screen — lastResponse.body(),
     * never the pretty-printed display text — off the EDT. A truncated
     * capture (the 8 MB response cap) is said out loud, not hidden.
     */
    private void saveResponseBody() {
        ApiResponse toSave = lastResponse;
        if (toSave == null || !toSave.reached()) {
            org.openide.awt.StatusDisplayer.getDefault().setStatusText(
                    Bundle.ApiClientTopComponent_noResponseToSave());
            return;
        }
        java.io.File file = new org.openide.filesystems.FileChooserBuilder("api-response-save")
                .setTitle(Bundle.ApiClientTopComponent_saveBodyTitle())
                .setFilesOnly(true)
                .showSaveDialog();
        if (file != null) {
            saveTo(toSave, file);
        }
    }

    /** EDT. Writes the body as it arrived, on a worker, and says how that went. */
    void saveTo(ApiResponse toSave, java.io.File file) {
        RP.post(() -> {
            try {
                java.nio.file.Files.write(file.toPath(),
                        toSave.body().getBytes(java.nio.charset.StandardCharsets.UTF_8));
                String note = toSave.truncated()
                        ? Bundle.ApiClientTopComponent_savedTruncated()
                        : Bundle.ApiClientTopComponent_savedFile(file.getName());
                java.awt.EventQueue.invokeLater(() ->
                        org.openide.awt.StatusDisplayer.getDefault().setStatusText(org.nmox.studio.core.util.PlainStatus.text(note)));
            } catch (java.io.IOException ex) {
                java.awt.EventQueue.invokeLater(() ->
                        org.openide.awt.StatusDisplayer.getDefault().setStatusText(
                                org.nmox.studio.core.util.PlainStatus.text(Bundle.ApiClientTopComponent_couldNotSave(ex.getMessage()))));
            }
        });
    }

    // ---- sending ---- : what came back

    /**
     * @param sent the request this response answers, as it was when Send
     *        was pressed
     * @param followed the strip's words for redirects that were followed, or null
     */
    private void showResponse(ApiResponse r, List<TestRunner.Result> results, String display,
            Request sent, String followed) {
        window.sendButton.setText(Bundle.ApiClientTopComponent_send());
        window.sendButton.setEnabled(true);
        // remember what Explain would send: the response actually shown
        lastResponse = r;
        lastDisclosable = null; // the send sets it, right after this, when a secret went out
        // ...and the request it ANSWERS. These read the selection until
        // 3.14: pick another request while a send was out, and Explain put
        // that one's method and URL over this response.
        lastMethod = sent.method;
        lastUrl = sent.url;
        explainButton.setEnabled(true);
        if (r.bodyBroke()) {
            // the server answered and the body broke off: say both halves
            window.verdict(Bundle.ApiClientTopComponent_bodyBrokeVerdict(r.headStatus(), r.error(), r.millis()),
                    FAIL_RED);
            window.responseBody.setText(r.error());
            refindInBody();
        } else if (!r.reached()) {
            boolean cancelled = ApiClient.CANCELLED.equals(r.error());
            window.verdict(cancelled ? Bundle.ApiClientTopComponent_cancelledAfter(r.millis())
                    : Bundle.ApiClientTopComponent_noRouteVerdict(r.error(), r.millis()), cancelled ? Color.GRAY : FAIL_RED);
            window.responseBody.setText(cancelled ? "" : r.error());
            refindInBody();
        } else {
            window.verdict(Bundle.ApiClientTopComponent_verdict(r.status(), r.millis(), humanBytes(r.bytes()))
                    + (r.truncated() ? Bundle.ApiClientTopComponent_truncatedAt(humanBytes(r.bytes())) : "")
                    + (followed == null ? "" : "  ·  " + followed), r.ok() ? OK_GREEN : FAIL_RED);
            window.responseBody.setText(display == null ? r.body() : display);
            refindInBody();
            window.responseBody.setCaretPosition(0);
        }
        StringBuilder h = new StringBuilder();
        r.headers().forEach((k, v) -> h.append(k).append(": ").append(String.join(", ", v)).append('\n'));
        window.responseHeaders.setText(h.toString());
        window.responseHeaders.setCaretPosition(0);

        testResults.removeAll();
        if (results.isEmpty()) {
            testResults.add(new JLabel(Bundle.ApiClientTopComponent_noTests()));
        }
        for (TestRunner.Result res : results) {
            JLabel line = new JLabel(PlainText.plain((res.passed() ? "  ✓  " : "  ✗  ")
                    + res.description() + "   (" + res.detail() + ")"));
            line.setForeground(res.passed() ? OK_GREEN : FAIL_RED);
            testResults.add(line);
        }
        testResults.revalidate();
        testResults.repaint();

        // the security-header standards, graded on every send
        standardsPanel.removeAll();
        if (r.reached()) {
            org.nmox.studio.apiclient.api.HeaderGrader.Report report =
                    org.nmox.studio.apiclient.api.HeaderGrader.grade(r.headers());
            JLabel gradeLine = new JLabel(Bundle.ApiClientTopComponent_gradeLine(report.grade()));
            gradeLine.setFont(gradeLine.getFont().deriveFont(Font.BOLD));
            gradeLine.setForeground("A".equals(report.grade()) || "B".equals(report.grade())
                    ? OK_GREEN : FAIL_RED);
            standardsPanel.add(gradeLine);
            for (var check : report.checks()) {
                String mark = switch (check.verdict()) {
                    case PASS -> "  ✓  ";
                    case WARN -> "  !  ";
                    case MISS -> "  ✗  ";
                };
                JLabel line = new JLabel(PlainText.plain(mark + check.standard() + "   — " + check.detail()));
                line.setForeground(switch (check.verdict()) {
                    case PASS -> OK_GREEN;
                    case WARN -> new Color(0xE8, 0xC4, 0x4A);
                    case MISS -> FAIL_RED;
                });
                standardsPanel.add(line);
            }
        } else {
            standardsPanel.add(new JLabel(Bundle.ApiClientTopComponent_nothingToGrade()));
        }
        standardsPanel.revalidate();
        standardsPanel.repaint();
    }

    private static String humanBytes(long b) {
        return b >= 1_000_000 ? org.nmox.studio.core.util.Numbers.display(b / 1_000_000.0, 1) + " MB"
                : b >= 1_000 ? (b / 1_000) + " KB" : b + " B";
    }
}
