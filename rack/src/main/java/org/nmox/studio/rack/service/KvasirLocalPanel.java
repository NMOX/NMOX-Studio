package org.nmox.studio.rack.service;

import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;
import java.util.Arrays;
import java.util.Optional;
import java.util.function.Supplier;
import javax.swing.JButton;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JTextArea;
import javax.swing.JTextField;
import javax.swing.SwingUtilities;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import org.nmox.studio.core.util.PlainDialogs;
import org.nmox.studio.core.util.TextDirection;
import org.nmox.studio.rack.engine.KvasirClient;
import org.nmox.studio.rack.engine.KvasirEndpoint;
import org.nmox.studio.rack.engine.KvasirLocal;
import org.nmox.studio.rack.engine.KvasirProvider.Depth;
import org.openide.util.NbBundle.Messages;
import org.openide.util.RequestProcessor;

/**
 * The three fields of KVASIR's own-model provider (the address of an
 * OpenAI-compatible server, the model name for FAST and for DEEP) with the
 * line under them that says, as the user types, either where requests will
 * be posted or what is wrong with the address. One panel, shown by both
 * doors: the KVASIR device's KEY… dialog and Options ▸ Rack &amp; Cloud.
 *
 * <p><b>Nothing here touches disk or network on the paint thread.</b> The
 * line under the fields is {@link KvasirLocal#refusal} and
 * {@link KvasirEndpoint}, both pure; {@link #save()} writes three
 * preferences. The one network call is Test Connection, and it happens only
 * on a click: one short fixed question, off the paint thread on its own
 * lane, bounded by {@link KvasirLocal#TEST_TIMEOUT_SECONDS}, newest wins (a
 * second click or an edit cancels the first, and a late answer for an
 * address no longer shown is dropped), and whatever happens comes back as
 * a sentence in the same line.
 *
 * <p>The key is not this panel's: the KEY… dialog has the password field
 * and hands what was typed in through {@link #setTypedKey}; with none
 * typed, the test uses the stored key, and only when it was saved for the
 * very {@code host:port} being tested.
 */
@Messages({
    "KvasirLocalPanel_urlLabel=Model server address:",
    "KvasirLocalPanel_fastLabel=Model for Fast:",
    "KvasirLocalPanel_deepLabel=Model for Deep (blank uses the Fast model):",
    "KvasirLocalPanel_note=<html>For any server that speaks the OpenAI chat API: Ollama, LM Studio, llama.cpp, vLLM or a gateway of your own. Plain http is accepted only for this machine.</html>",
    "KvasirLocalPanel_test=Test Connection",
    "KvasirLocalPanel_testTip=Sends one short fixed question to the address above. None of your code is sent.",
    "# {0} - host:port",
    "KvasirLocalPanel_testing=Asking the server at {0}…",
    "# {0} - the URL requests will be posted to",
    "KvasirLocalPanel_postsTo=KVASIR will post to {0}",
    "KvasirLocalPanel_statusName=Model server check"
})
public final class KvasirLocalPanel extends JPanel {

    private static final long serialVersionUID = 1L;

    /** The test's own lane: one at a time, and interruptible so a newer click cancels an older send. */
    private static final RequestProcessor TEST_LANE =
            new RequestProcessor("nmox-kvasir-local-test", 1, true);

    private final JTextField url;
    private final JTextField fast;
    private final JTextField deep;
    private final JTextArea status;
    private final JButton test;
    private boolean active = true;
    /** What {@link #load()} last put in the three fields, to tell an edit from a showing. */
    private String loadedUrl = "";
    private String loadedFast = "";
    private String loadedDeep = "";
    private boolean loading;
    private Supplier<char[]> typedKey = () -> new char[0];
    private Runnable onChange = () -> { };
    /** Paint-thread only: which test's answer may still be shown. */
    private int generation;
    private RequestProcessor.Task running;
    /** The probe. Swappable so a test drives the button without a socket. */
    Prober prober = KvasirClient::testLocal;

    /** One Test Connection question. */
    interface Prober {

        KvasirClient.LocalProbe probe(String typedUrl, String typedModel, char[] apiKey);
    }

    /** Builds the panel showing what is stored now. Reads preferences only. */
    public KvasirLocalPanel() {
        super(new GridBagLayout());
        url = TextDirection.keepLeftToRight(new JTextField(32));
        fast = TextDirection.keepLeftToRight(new JTextField(32));
        deep = TextDirection.keepLeftToRight(new JTextField(32));
        status = PlainDialogs.plain("", Bundle.KvasirLocalPanel_statusName());
        status.setColumns(48);
        status.setRows(3);
        test = new JButton(Bundle.KvasirLocalPanel_test());
        test.setToolTipText(Bundle.KvasirLocalPanel_testTip());
        test.addActionListener(e -> runTest());

        GridBagConstraints c = new GridBagConstraints();
        c.insets = new Insets(3, 0, 3, 8);
        c.anchor = GridBagConstraints.LINE_START;
        c.gridy = 0;
        // each label is built and bound here, in the open, where the gates
        // that read this file can see whose words it holds and which field
        // it names
        JLabel urlLabel = new JLabel(Bundle.KvasirLocalPanel_urlLabel());
        urlLabel.setLabelFor(url);
        row(c, urlLabel, url);
        JLabel fastLabel = new JLabel(Bundle.KvasirLocalPanel_fastLabel());
        fastLabel.setLabelFor(fast);
        row(c, fastLabel, fast);
        JLabel deepLabel = new JLabel(Bundle.KvasirLocalPanel_deepLabel());
        deepLabel.setLabelFor(deep);
        row(c, deepLabel, deep);

        c.gridx = 0;
        c.gridwidth = 1;
        c.fill = GridBagConstraints.NONE;
        c.weightx = 0;
        c.anchor = GridBagConstraints.FIRST_LINE_START;
        add(test, c);
        c.gridx = 1;
        c.fill = GridBagConstraints.HORIZONTAL;
        c.weightx = 1;
        add(status, c);

        c.gridx = 0;
        c.gridy++;
        c.gridwidth = 2;
        add(new JLabel(Bundle.KvasirLocalPanel_note()), c);

        DocumentListener edits = new DocumentListener() {
            @Override
            public void insertUpdate(DocumentEvent e) {
                edited();
            }

            @Override
            public void removeUpdate(DocumentEvent e) {
                edited();
            }

            @Override
            public void changedUpdate(DocumentEvent e) {
                edited();
            }
        };
        load();
        url.getDocument().addDocumentListener(edits);
        fast.getDocument().addDocumentListener(edits);
        deep.getDocument().addDocumentListener(edits);
        describe();
    }

    /**
     * Shows what is STORED NOW, dropping whatever was typed and not saved.
     * A host that keeps this panel between showings (the Options dialog
     * builds its panels once) calls it each time it shows, and to discard a
     * cancelled edit. It must: a panel that kept the text it was built with
     * wrote that text back on the next OK, over an address changed
     * elsewhere in the meantime, and the consent and key given for the OLD
     * server then covered every later ask without a word. Preferences only.
     */
    public final void load() {
        loading = true;
        try {
            String storedUrl = KvasirLocal.url();
            // an empty address field teaches nothing; the commonest local
            // server's address is a starting point the user can see and
            // change, and it is saved only if they choose this provider
            // and press OK
            loadedUrl = storedUrl.isEmpty() ? KvasirEndpoint.EXAMPLE : storedUrl;
            loadedFast = KvasirLocal.storedModel(Depth.FAST);
            loadedDeep = KvasirLocal.storedModel(Depth.DEEP);
            url.setText(loadedUrl);
            fast.setText(loadedFast);
            deep.setText(loadedDeep);
        } finally {
            loading = false;
        }
        cancelRunning();
        describe();
    }

    /**
     * True when a field differs from what {@link #load()} last showed: the
     * person changed something here. False right after a load, whatever is
     * stored, so a host can tell "edited" from "merely open".
     */
    public boolean isEdited() {
        return !url.getText().strip().equals(loadedUrl)
                || !fast.getText().strip().equals(loadedFast)
                || !deep.getText().strip().equals(loadedDeep);
    }

    private void row(GridBagConstraints c, JLabel label, JTextField field) {
        c.gridx = 0;
        c.gridwidth = 1;
        c.fill = GridBagConstraints.NONE;
        c.weightx = 0;
        add(label, c);
        c.gridx = 1;
        c.fill = GridBagConstraints.HORIZONTAL;
        c.weightx = 1;
        add(field, c);
        c.gridy++;
    }

    /** What is wrong with what is typed, as a sentence; empty when it may be saved. */
    public Optional<String> refusal() {
        return KvasirLocal.refusal(url.getText(), fast.getText(), deep.getText());
    }

    /**
     * Saves the fields the person CHANGED HERE since {@link #load()}, each
     * compared with what the load showed, and no other. A field merely
     * shown is not written back: the address may have been changed
     * elsewhere since (the device's KEY… dialog saves the same settings
     * while Options is open), and writing the shown address over it would
     * put the old server back in force, with the consent and the key given
     * for it (measured 2026-12-23: Options showed A, KEY… stored B, only
     * the Deep model was typed in Options, and OK stored A again).
     *
     * <p>One exception, which is not a write-back: when NO address is
     * stored, the field shows a starting address the person can see, and
     * pressing OK on it stores it.
     *
     * <p>False (and nothing written) when the law refuses what would be
     * stored. Preferences only.
     */
    public boolean save() {
        boolean nothingStored = KvasirLocal.url().isEmpty();
        String typedUrl = !url.getText().strip().equals(loadedUrl) || nothingStored ? url.getText() : null;
        String typedFast = !fast.getText().strip().equals(loadedFast) ? fast.getText() : null;
        String typedDeep = !deep.getText().strip().equals(loadedDeep) ? deep.getText() : null;
        boolean saved = KvasirLocal.saveChanged(typedUrl, typedFast, typedDeep).isEmpty();
        if (saved) {
            // what is stored is now what is shown (normalised): nothing is edited
            load();
        }
        return saved;
    }

    /**
     * Scheme, host and port of the address as typed: the server a key
     * typed beside it is saved for and read for. Empty while the law
     * refuses the address.
     */
    public String typedScope() {
        KvasirEndpoint.Verdict v = KvasirEndpoint.parse(url.getText());
        return v.ok() ? v.endpoint().scope() : "";
    }

    /** {@code host:port} of the address as typed, as the sentences name it; empty while the law refuses it. */
    public String typedAuthority() {
        KvasirEndpoint.Verdict v = KvasirEndpoint.parse(url.getText());
        return v.ok() ? v.endpoint().authority() : "";
    }

    /**
     * Whether these fields are the ones in force: true while the own-model
     * provider is the one selected beside them. Inactive, they are greyed
     * and say nothing, so another provider's dialog is not told its
     * address is wrong.
     */
    public void setActive(boolean on) {
        active = on;
        url.setEnabled(on);
        fast.setEnabled(on);
        deep.setEnabled(on);
        cancelRunning();
        describe();
    }

    /** Where the key the user is typing right now comes from; the copy handed back is wiped here. */
    public void setTypedKey(Supplier<char[]> source) {
        typedKey = source == null ? () -> new char[0] : source;
    }

    /** What the three fields say, for a host that has to know whether they are still as they were. */
    public java.util.List<String> typed() {
        return java.util.List.of(url.getText(), fast.getText(), deep.getText());
    }

    /**
     * Shows what was typed on another of these panels and not saved there.
     * What is stored stays what it was, so that a save of this panel
     * writes it.
     */
    void continueFrom(KvasirLocalPanel other) {
        loading = true;
        try {
            url.setText(other.url.getText());
            fast.setText(other.fast.getText());
            deep.setText(other.deep.getText());
        } finally {
            loading = false;
        }
        describe();
    }

    /** Called on the paint thread whenever a field changes, so the host can re-ask {@link #refusal()}. */
    public void setOnChange(Runnable listener) {
        onChange = listener == null ? () -> { } : listener;
    }

    private void edited() {
        if (loading) {
            return; // load() is putting the stored values back; nobody edited anything
        }
        // an answer about the old text must not land under the new text
        cancelRunning();
        describe();
        onChange.run();
    }

    /** The line under the fields: the refusal, or where requests will go. */
    private void describe() {
        if (!active) {
            status.setText("");
            test.setEnabled(false);
            return;
        }
        Optional<String> why = refusal();
        test.setEnabled(why.isEmpty());
        status.setText(why.orElseGet(() -> Bundle.KvasirLocalPanel_postsTo(
                KvasirEndpoint.parse(url.getText()).endpoint().chatCompletionsUrl())));
    }

    /** What the line under the fields says now. */
    String statusText() {
        return status.getText();
    }

    /** Test seam: the fields, as a user would fill them. */
    void type(String typedUrl, String typedFast, String typedDeep) {
        url.setText(typedUrl);
        fast.setText(typedFast);
        deep.setText(typedDeep);
    }

    /** Test seam: the button. */
    JButton testButton() {
        return test;
    }

    private void cancelRunning() {
        generation++;
        if (running != null) {
            running.cancel();
            running = null;
        }
    }

    /** One click, one question, off the paint thread; the newest click owns the line. */
    private void runTest() {
        if (refusal().isPresent()) {
            describe();
            return;
        }
        cancelRunning();
        int mine = generation;
        String typedUrl = url.getText();
        String typedModel = fast.getText();
        String server = typedAuthority();
        String keyedFor = typedScope();
        char[] typed = typedKey.get();
        Prober probe = prober;
        status.setText(Bundle.KvasirLocalPanel_testing(server));
        running = TEST_LANE.post(() -> {
            char[] key = typed != null && typed.length > 0 ? typed : KvasirKeys.readLocalFor(keyedFor);
            KvasirClient.LocalProbe answer;
            try {
                answer = probe.probe(typedUrl, typedModel, key);
            } finally {
                if (key != null) {
                    Arrays.fill(key, '\0');
                }
                if (typed != null) {
                    Arrays.fill(typed, '\0');
                }
            }
            SwingUtilities.invokeLater(() -> {
                if (mine == generation && active) {
                    status.setText(answer.sentence());
                }
            });
        });
    }

    @Override
    public void removeNotify() {
        // the dialog closed: nobody is left to read the answer
        cancelRunning();
        super.removeNotify();
    }
}
