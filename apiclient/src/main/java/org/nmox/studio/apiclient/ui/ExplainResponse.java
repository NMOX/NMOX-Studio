package org.nmox.studio.apiclient.ui;

import java.awt.BorderLayout;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import org.openide.DialogDisplayer;
import org.openide.NotifyDescriptor;
import org.openide.util.NbBundle.Messages;

import static org.nmox.studio.apiclient.ui.ApiClientTopComponent.MONO;

/**
 * Explain: what of the answer on the screen may be sent to the AI provider,
 * the question and the preview that come first, and the hand-over. Nothing
 * is sent that the preview did not show.
 */
@Messages({
    "ApiClientTopComponent_nothingToExplain=Nothing to explain yet — send a request first.",
    "ApiClientTopComponent_noRoute=no route",
    "ApiClientTopComponent_kvasirDidNotRun=KVASIR did not run — needs an API key and your consent.",
    "ApiClientTopComponent_explainSecretTitle=Explain a response to a request that used a secret",
    // {0} is the sentence that lists what is sent
    "ApiClientTopComponent_explainSecretLead=Explain sends {0}.",
    "ApiClientTopComponent_explainNoIncludeShort=The response cannot be included: this request sent a secret shorter than {0,number,0} characters, which cannot be told from ordinary text.",
    "ApiClientTopComponent_explainNoIncludeNotText=The response cannot be included: it is not text, so a secret could not be searched for in it.",
    "ApiClientTopComponent_explainWithout=Explain Without the Response",
    "ApiClientTopComponent_explainInclude=Include the Response…",
    "ApiClientTopComponent_explainPreviewTitle=What Explain would send",
    "ApiClientTopComponent_explainPreviewLead=This is exactly what would be sent. Taken out of it: this request’s secrets as written, in any letter case, and their percent-encoded, escaped, hex and base64 forms. A server can still send a secret back changed in a way that cannot be recognised (cut short, masked, reversed, encoded twice). Read it before sending.",
    "ApiClientTopComponent_explainPreviewSend=Send This",
    "ApiClientTopComponent_explainPreviewA11y=The text Explain would send"
})
final class ExplainResponse {

    private final ApiClientTopComponent window;

    ExplainResponse(ApiClientTopComponent window) {
        this.window = window;
    }

    /**
     * The shown response as Explain may disclose it: with every form of a
     * secret variable's value the server echoed put back to
     * {@code {{name}}}, or with no headers and no body at all when that
     * could not be trusted ({@code SecretRedaction.disclosable}, computed
     * by the send that knew the values; nothing here keeps them). Null
     * when no response is shown.
     */
    org.nmox.studio.apiclient.api.SecretRedaction.Disclosable disclosable() {
        if (window.responsePane.lastDisclosable != null) {
            return window.responsePane.lastDisclosable;
        }
        return window.responsePane.lastResponse == null ? null : new org.nmox.studio.apiclient.api.SecretRedaction.Disclosable(
                window.responsePane.lastResponse, org.nmox.studio.apiclient.api.SecretRedaction.Withheld.NOTHING);
    }

    /**
     * What Explain would say it sends, and what it would send BY DEFAULT:
     * the consent line and the opening turn. For a request that used a
     * secret variable that is the status and the response's header names,
     * and nothing else of the response.
     */
    String[] explainDisclosure() {
        org.nmox.studio.apiclient.api.SecretRedaction.Disclosable d = disclosable();
        return d == null ? null : new String[]{
            org.nmox.studio.apiclient.api.ResponseDisclosure.what(d.withheld()),
            org.nmox.studio.apiclient.api.ResponseDisclosure.body(window.responsePane.lastMethod, window.responsePane.lastUrl, d)};
    }

    /**
     * The same with the redacted response in it: what the person is shown
     * and may then send. Null when the response may not be included (no
     * secret was used, so the default already has it; or a short secret, or
     * a response that is not text).
     */
    String[] explainIncluded() {
        org.nmox.studio.apiclient.api.SecretRedaction.Disclosable d = disclosable();
        String text = d == null ? null
                : org.nmox.studio.apiclient.api.ResponseDisclosure.included(window.responsePane.lastMethod, window.responsePane.lastUrl, d);
        return text == null ? null : new String[]{
            org.nmox.studio.apiclient.api.ResponseDisclosure.whatIncluded(), text};
    }

    /** What the person chose when Explain was pressed on a response to a request that used a secret. */
    enum ExplainChoice {
        WITHOUT, INCLUDE, CANCEL
    }

    /**
     * Hands KVASIR a summary of the response on screen. The disclosure is
     * assembled here, in the studio that owns the data — the seam carries
     * text only, so the rack can never widen it — and the flow earns its
     * own consent (a response body can carry customer data that no other
     * KVASIR grant ever described).
     *
     * <p>A response to a request that used a secret variable is asked
     * about HERE, every time, before KVASIR's own consent: by default the
     * status and the header names go and nothing else of the response. Two
     * reviews each found a form of a secret the redaction did not know
     * ({@code SecretRedaction}), so the body no longer leaves on the
     * strength of a search. It leaves only from the preview, where the
     * person has been shown the exact text.
     */
    void explainResponse() {
        org.nmox.studio.core.spi.KvasirAsk kvasir = window.explainer.get();
        if (kvasir == null || window.responsePane.lastResponse == null) {
            window.status(Bundle.ApiClientTopComponent_nothingToExplain());
            return;
        }
        String title = (window.responsePane.lastMethod == null ? "GET" : window.responsePane.lastMethod) + " · "
                + (window.responsePane.lastResponse.reached() ? String.valueOf(window.responsePane.lastResponse.status()) : Bundle.ApiClientTopComponent_noRoute());
        // not lastResponse: a server that echoed a secret variable back has
        // it in the body, and this text leaves the machine
        String[] disclosure = explainDisclosure();
        org.nmox.studio.apiclient.api.SecretRedaction.Withheld withheld = disclosable().withheld();
        if (withheld != org.nmox.studio.apiclient.api.SecretRedaction.Withheld.NOTHING) {
            StringBuilder lead = new StringBuilder(Bundle.ApiClientTopComponent_explainSecretLead(disclosure[0]));
            if (withheld == org.nmox.studio.apiclient.api.SecretRedaction.Withheld.SHORT_SECRET) {
                lead.append("\n\n").append(Bundle.ApiClientTopComponent_explainNoIncludeShort(
                        org.nmox.studio.apiclient.api.SecretRedaction.MIN_LENGTH));
            } else if (withheld == org.nmox.studio.apiclient.api.SecretRedaction.Withheld.NOT_TEXT) {
                lead.append("\n\n").append(Bundle.ApiClientTopComponent_explainNoIncludeNotText());
            }
            String[] included = explainIncluded();
            ExplainChoice choice = window.explainQuestion.apply(lead.toString(), included != null);
            if (choice == ExplainChoice.INCLUDE && included != null) {
                if (!window.explainPreview.test(included[1])) {
                    return;
                }
                disclosure = included;
            } else if (choice != ExplainChoice.WITHOUT) {
                return;
            }
        }
        boolean started = kvasir.explain(new org.nmox.studio.core.spi.KvasirAsk.Disclosure(
                "api.response", title, disclosure[0], disclosure[1],
                "What does this response mean, and what should I check first?"));
        if (!started) {
            window.status(Bundle.ApiClientTopComponent_kvasirDidNotRun());
        }
    }

    /** EDT. "Explain Without the Response" is the default button. */
    static ExplainChoice showExplainQuestion(String text, Boolean mayInclude) {
        String title = Bundle.ApiClientTopComponent_explainSecretTitle();
        String without = Bundle.ApiClientTopComponent_explainWithout();
        String include = Bundle.ApiClientTopComponent_explainInclude();
        Object[] options = Boolean.TRUE.equals(mayInclude)
                ? new Object[]{without, include, NotifyDescriptor.CANCEL_OPTION}
                : new Object[]{without, NotifyDescriptor.CANCEL_OPTION};
        NotifyDescriptor d = new NotifyDescriptor(
                org.nmox.studio.core.util.PlainDialogs.plain(text, title), title,
                NotifyDescriptor.DEFAULT_OPTION, NotifyDescriptor.QUESTION_MESSAGE, options, without);
        Object answer = DialogDisplayer.getDefault().notify(d);
        return without.equals(answer) ? ExplainChoice.WITHOUT
                : include.equals(answer) ? ExplainChoice.INCLUDE : ExplainChoice.CANCEL;
    }

    /** EDT. The exact text, read-only, and Cancel as the default: nothing goes on Enter. */
    static boolean showExplainPreview(String text) {
        String title = Bundle.ApiClientTopComponent_explainPreviewTitle();
        String send = Bundle.ApiClientTopComponent_explainPreviewSend();
        // a request line, headers and a body: machine text, like the response body beside it
        javax.swing.JTextArea area = org.nmox.studio.core.util.TextDirection.keepLeftToRight(
                new javax.swing.JTextArea(text, 24, 80));
        area.setEditable(false);
        area.setFont(MONO);
        area.setCaretPosition(0);
        area.getAccessibleContext().setAccessibleName(Bundle.ApiClientTopComponent_explainPreviewA11y());
        JPanel panel = new JPanel(new BorderLayout(0, 8));
        panel.add(org.nmox.studio.core.util.PlainDialogs.plain(
                Bundle.ApiClientTopComponent_explainPreviewLead(), title), BorderLayout.NORTH);
        panel.add(new JScrollPane(area), BorderLayout.CENTER);
        NotifyDescriptor d = new NotifyDescriptor(panel, title,
                NotifyDescriptor.DEFAULT_OPTION, NotifyDescriptor.PLAIN_MESSAGE,
                new Object[]{send, NotifyDescriptor.CANCEL_OPTION}, NotifyDescriptor.CANCEL_OPTION);
        return send.equals(DialogDisplayer.getDefault().notify(d));
    }
}
