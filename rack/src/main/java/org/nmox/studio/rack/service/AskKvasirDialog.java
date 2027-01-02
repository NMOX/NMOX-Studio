package org.nmox.studio.rack.service;

import org.nmox.studio.core.util.PlainText;
import java.awt.BorderLayout;
import java.awt.Font;
import javax.swing.JButton;
import javax.swing.JDialog;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTextArea;
import javax.swing.JTextField;
import javax.swing.SwingUtilities;
import org.nmox.studio.rack.engine.AskKvasirEngine;
import org.nmox.studio.rack.engine.KvasirClient;
import org.nmox.studio.rack.engine.KvasirConversation;
import org.openide.DialogDescriptor;
import org.openide.DialogDisplayer;
import org.openide.util.RequestProcessor;

/**
 * The Ask KVASIR conversation window: one modeless dialog per selection,
 * a transcript above, a follow-up field below. The subject selection is
 * fixed for the conversation's whole life — follow-ups never widen what
 * was disclosed — and the exchange cap surfaces honestly in the
 * transcript when it is reached. Every send rides the engine's gates;
 * the input disables while a send is in flight so one conversation can
 * never interleave its own turns.
 */
@org.openide.util.NbBundle.Messages({
    "AskKvasirDialog_ask=Ask",
    "AskKvasirDialog_transcriptName=KVASIR conversation",
    "AskKvasirDialog_inputName=Follow-up question",
    "AskKvasirDialog_title=KVASIR — {0}",
    "AskKvasirDialog_youPrefix=You: ",
    "AskKvasirDialog_kvasirPrefix=KVASIR: ",
    "AskKvasirDialog_defaultQuestion=Explain what this code does.",
    "AskKvasirDialog_capReached=[conversation cap reached — start a new Ask from a selection]",
    "AskKvasirDialog_thinking=Thinking…",
    "# {0} - how many characters were left out, as a number already formatted for the reader",
    "AskKvasirDialog_cut=[This answer is longer than this window shows. {0} more characters were left out.]"
})
public final class AskKvasirDialog {

    private static final RequestProcessor RP =
            new RequestProcessor("nmox-ask-kvasir", 3, true); // windows never block each other; per-conversation order is the engine lock

    private final KvasirConversation convo;
    private final AskKvasirEngine engine;
    private final JTextArea transcript = org.nmox.studio.core.util.TextDirection.followsReader(new JTextArea(22, 76));
    private final JTextField input = org.nmox.studio.core.util.TextDirection.followsReader(new JTextField());
    private final JButton ask = new JButton(Bundle.AskKvasirDialog_ask());

    private final String model;

    public AskKvasirDialog(KvasirConversation convo, AskKvasirEngine engine) {
        this(convo, engine, KvasirClient.MODEL_HAIKU);
    }

    public AskKvasirDialog(KvasirConversation convo, AskKvasirEngine engine, String model) {
        this.convo = convo;
        this.engine = engine;
        this.model = model;
        transcript.setEditable(false);
        transcript.setLineWrap(true);
        transcript.setWrapStyleWord(true);
        transcript.setFont(new Font(Font.MONOSPACED, Font.PLAIN, 12));
        transcript.getAccessibleContext().setAccessibleName(Bundle.AskKvasirDialog_transcriptName());
        input.getAccessibleContext().setAccessibleName(Bundle.AskKvasirDialog_inputName());
    }

    /**
     * Opens the window. An empty conversation fires the first ask; a
     * SEEDED one (the device's completed EXPLAIN) renders its history
     * and waits — no auto-send, the exchange already happened.
     * Call on the EDT. Returns the window so the caller can front it
     * instead of opening a twin on the same conversation.
     */
    public JDialog open(String firstQuestion) {
        JPanel south = new JPanel(new BorderLayout(6, 0));
        south.add(input, BorderLayout.CENTER);
        south.add(ask, BorderLayout.LINE_END);

        JPanel panel = new JPanel(new BorderLayout(0, 6));
        panel.setBorder(javax.swing.BorderFactory.createEmptyBorder(8, 8, 8, 8));
        panel.add(new JScrollPane(transcript), BorderLayout.CENTER);
        panel.add(south, BorderLayout.SOUTH);

        DialogDescriptor dd = new DialogDescriptor(panel,
                Bundle.AskKvasirDialog_title(convo.title()), false,
                new Object[]{DialogDescriptor.CLOSED_OPTION},
                DialogDescriptor.CLOSED_OPTION, DialogDescriptor.DEFAULT_ALIGN, null, null);
        JDialog dialog = (JDialog) DialogDisplayer.getDefault().createDialog(dd);

        Runnable submit = () -> {
            String text = input.getText().trim();
            if (!text.isEmpty() || convo.exchanges() == 0) {
                send(text.isEmpty() ? firstQuestion : text);
                input.setText("");
            }
        };
        ask.addActionListener(e -> submit.run());
        input.addActionListener(e -> submit.run());

        append(historyText(convo));
        // closing the window takes the question back: a model on a laptop
        // can think for minutes, and until this the send went on to its
        // five-minute deadline with nobody left to read the answer
        dialog.addWindowListener(new java.awt.event.WindowAdapter() {
            @Override
            public void windowClosed(java.awt.event.WindowEvent e) {
                closed();
            }

            @Override
            public void windowClosing(java.awt.event.WindowEvent e) {
                closed();
            }
        });
        dialog.setVisible(true);
        if (convo.exchanges() == 0) {
            send(firstQuestion);
        }
        return dialog;
    }

    /**
     * The window was closed (paint thread). A send that is out is stopped;
     * with none out, nothing is: a stop is kept by the client for the next
     * send, and the next send on this client may be another window's.
     */
    void closed() {
        closed = true;
        if (waiting) {
            engine.stop();
        }
    }

    /** Set on the paint thread when the window closes; read by the send that has not started yet. */
    private volatile boolean closed;
    /** Paint thread only: a question is out and its answer has not been shown. */
    private boolean waiting;

    /** One exchange: append the question, disable input, answer off-EDT. */
    void send(String question) {
        String shown = question == null || question.isBlank()
                ? Bundle.AskKvasirDialog_defaultQuestion() : question;
        append(Bundle.AskKvasirDialog_youPrefix() + shown + "\n");
        busy(true);
        RP.post(() -> {
            AskKvasirEngine.Result answered = null;
            try {
                if (!closed) { // closed before this began: nothing is asked
                    answered = neverSilent(question);
                }
            } finally {
                // the input comes back whatever happened above, an error
                // that is thrown on included: only this switches it on again
                AskKvasirEngine.Result r = answered;
                SwingUtilities.invokeLater(() -> {
                    boolean unset = r != null && r.status() == AskKvasirEngine.Status.NO_KEY && !closed;
                    if (r != null) {
                        append(Bundle.AskKvasirDialog_kvasirPrefix() + head(r.text()) + "\n\n");
                    }
                    busy(false);
                    if (!convo.canAsk()) {
                        append(Bundle.AskKvasirDialog_capReached() + "\n");
                        input.setEnabled(false);
                        ask.setEnabled(false);
                    }
                    if (unset) {
                        // what was typed was not asked: it goes back where it was typed, and waits for the key
                        input.setText(question == null ? "" : question);
                        offerSetup.accept(r.text());
                    }
                });
            }
        });
    }

    /**
     * The one exchange, off the paint thread. Whatever happens in it, it
     * hands back something to show: this window has switched its input off
     * and only the answer switches it on again. The engine already turns
     * every fault into a sentence; this is the same promise kept one level
     * up, for a fault in the engine itself. Package-private for the test
     * that stands a throwing engine in.
     */
    java.util.function.Function<String, AskKvasirEngine.Result> answerTo = this::converse;

    private AskKvasirEngine.Result converse(String question) {
        return engine.converse(convo, question, model);
    }

    /**
     * The exchange with the promise above kept around it, for everything
     * that can be thrown and may be swallowed: a {@code StackOverflowError}
     * left the input off for good exactly as a runtime exception did
     * ({@link KvasirClient#fault} throws on what may not be).
     */
    private AskKvasirEngine.Result neverSilent(String question) {
        long sentBefore = engine.sends();
        try {
            return answerTo.apply(question);
        } catch (Throwable broke) {
            return new AskKvasirEngine.Result(AskKvasirEngine.Status.FAILED,
                    KvasirClient.fault(broke, engine.sends() != sentBefore));
        }
    }

    /** Package-private for the test that has no dialogs. */
    java.util.function.Consumer<String> offerSetup = why -> KvasirKeySetup.offer(why, input::requestFocusInWindow);

    /** How much of ONE turn the window shows: its first 100,000 characters. */
    static final int MAX_SHOWN_CHARS = 100_000;

    /**
     * A turn as the window shows it: whole, or its head and a line saying
     * how much was left out. An answer may be as long as the client reads
     * (8 MB), and a wrapped text area lays all of it out on the paint
     * thread: measured 2026-12-23, 8 MB held it for 4.5 to 5 seconds, and
     * 100 kB for 0.12.
     */
    public static String head(String text) {
        if (text.length() <= MAX_SHOWN_CHARS) {
            return text;
        }
        int cut = MAX_SHOWN_CHARS;
        if (Character.isHighSurrogate(text.charAt(cut - 1))) {
            cut--; // never half of a character
        }
        return text.substring(0, cut) + "\n"
                + Bundle.AskKvasirDialog_cut(java.text.NumberFormat.getIntegerInstance().format(text.length() - cut));
    }

    /**
     * The conversation so far as the window shows it: each turn under its
     * prefix, and under an answer the note this app wrote about it, if any
     * (the note is shown, never sent: {@link KvasirConversation#noteUnder}).
     */
    static String historyText(KvasirConversation convo) {
        StringBuilder shown = new StringBuilder();
        java.util.List<org.nmox.studio.rack.engine.KvasirClient.Turn> history = convo.history();
        for (int i = 0; i < history.size(); i++) {
            org.nmox.studio.rack.engine.KvasirClient.Turn t = history.get(i);
            shown.append("user".equals(t.role())
                    ? Bundle.AskKvasirDialog_youPrefix() : Bundle.AskKvasirDialog_kvasirPrefix())
                    .append(head(t.text()));
            String note = convo.noteUnder(i);
            if (!note.isEmpty()) {
                shown.append("\n\n").append(note);
            }
            shown.append("\n\n");
        }
        return shown.toString();
    }

    /** Test reader: whether the person can type the next question. */
    boolean acceptsInput() {
        return input.isEnabled() && ask.isEnabled();
    }

    /** Test reader: what stands in the question field. */
    String typed() {
        return input.getText();
    }

    /** Test reader: everything the window has shown. */
    String transcriptText() {
        return transcript.getText();
    }

    private void append(String text) {
        transcript.append(text);
        transcript.setCaretPosition(transcript.getDocument().getLength());
    }

    private void busy(boolean b) {
        waiting = b;
        input.setEnabled(!b);
        ask.setEnabled(!b);
        ask.setText(PlainText.plain(b ? Bundle.AskKvasirDialog_thinking() : Bundle.AskKvasirDialog_ask()));
    }
}
