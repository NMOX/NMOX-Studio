package org.nmox.studio.rack.devices;

import java.awt.BorderLayout;
import java.awt.Color;
import java.util.Arrays;
import java.util.Locale;
import java.util.Optional;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;
import javax.swing.JDialog;
import javax.swing.JScrollPane;
import javax.swing.JTextArea;
import javax.swing.SwingUtilities;
import org.nmox.studio.rack.engine.FlightRecorder;
import org.nmox.studio.rack.engine.KvasirClient;
import org.nmox.studio.rack.engine.KvasirClient.FailureContext;
import org.nmox.studio.rack.engine.KvasirProvider;
import org.nmox.studio.core.util.PlainText;
import org.nmox.studio.rack.model.RackDevice;
import org.nmox.studio.rack.service.KvasirConsent;
import org.nmox.studio.rack.service.KvasirKeys;
import org.nmox.studio.rack.ui.controls.Knob;
import org.nmox.studio.rack.ui.controls.LcdDisplay;
import org.nmox.studio.rack.ui.controls.Led;
import org.nmox.studio.rack.ui.controls.RackButton;
import org.nmox.studio.rack.ui.controls.RackStyle;

/**
 * KVASIR: AI assistance through the rack's metaphor. It taps the flight
 * recorder for the error currently on the MONITOR bus and, on an explicit
 * EXPLAIN press, asks the configured AI — Claude (Anthropic), ChatGPT
 * (OpenAI) or Gemini (Google), see {@link KvasirProvider} — what went
 * wrong and how to fix it — visible, wired, unpluggable.
 *
 * <p><b>The laws it lives inside:</b> zero boot cost (attach only
 * registers a recorder change-listener; no keyring read, no network);
 * <b>no network without a button press</b> (only {@link #consult} ever
 * calls the API, and only EXPLAIN calls consult); its own <b>one-time
 * consent</b> for the outward data flow (WorkspaceTrust does not cover
 * sending output off the machine); the <b>API key in the OS keychain
 * only</b>; and <b>honest degradation</b> for every failure state — no
 * key, no consent, nothing to explain, offline, refusal — each an honest
 * LCD line, never a throw.
 *
 * <p>EXPLAIN is {@code QUERY}-blue: it reads a failed run and asks a
 * question, mutating nothing in the project (the color law). This is the
 * BLACKBOX shape — a recorder consumer with a QUERY button and a modeless
 * popup viewer — not a command device.
 */
public class KvasirDevice extends RackDevice {

    // Honest LCD lines for each terminal state (dossier §4).
    private static final String IDLE_READY = "READY — LAST RUN FAILED, PRESS EXPLAIN";
    private static final String IDLE_NOTHING = "NOTHING TO EXPLAIN — NO FAILED RUN";
    private static final String NO_KEY = "NO API KEY — PRESS KEY… TO SET ONE";
    /** The own-model provider is chosen and has no address, or no model name. */
    static final String NO_SERVER = "NO MODEL SERVER SET — PRESS KEY… TO NAME ONE";
    static final String SERVER_SET = "YOUR MODEL SERVER IS SET — PRESS EXPLAIN";
    private static final String NO_CONSENT = "EXPLAIN NEEDS YOUR OK — PRESS AGAIN";
    private static final String THINKING = "CONSULTING KVASIR…";
    private static final String OFFLINE = "OFFLINE — COULD NOT REACH KVASIR";
    static final String COOLING = "AUTO-EXPLAIN COOLING DOWN — 30s BETWEEN CONSULTS";
    static final String AUTO_NO_CONSENT = "AUTO-EXPLAIN NEEDS CONSENT — PRESS EXPLAIN ONCE";

    /** Cable-triggered consults are rate-limited: a REFLEX save loop or a
     *  flapping suite must never hammer a paid API. */
    static final long AUTO_COOLDOWN_MS = 30_000;

    private final RackButton explain;
    private final RackButton view;
    private final Led thinkLed;
    private final LcdDisplay verdict;
    private final Knob modelKnob;
    private final Runnable recorderListener = this::onRecorderChange;

    /**
     * KVASIR's own lane (3.4). Its work is a network call to a model API
     * and a keychain read that can wait on an unlock prompt; on the shared
     * single-threaded device background lane a slow or stalled API queued
     * every other device's background work behind it (DYNAMO, NPM-9000,
     * ROSETTA and four more measured waiting while CONSULTING stayed lit).
     * One thread, so KVASIR's own consults stay in order.
     */
    private static final org.openide.util.RequestProcessor CONSULT_LANE =
            new org.openide.util.RequestProcessor("nmox-kvasir-consult", 1, true);

    /** Runs {@code r} off the EDT on KVASIR's own lane, never the shared device lane. */
    static org.openide.util.RequestProcessor.Task onConsultLane(Runnable r) {
        return CONSULT_LANE.post(r);
    }

    // ---- seams: production wiring, overridable by tests ----
    /** The model call. Package-private so a test can inject a canned transport. */
    KvasirClient client = new KvasirClient();
    /** The failure to explain. Defaults to the live recorder; tests inject. */
    Supplier<Optional<FailureContext>> failureSource = this::readFailureFromRecorder;
    /** The API key source. Defaults to the keychain; tests inject. */
    Supplier<char[]> keySource = KvasirKeys::read;
    /** Whether consent is already granted (no prompt). Tests inject. */
    BooleanSupplier consentCheck = KvasirConsent::isGranted;
    /** Clock for the auto-explain cooldown. Tests inject. */
    java.util.function.LongSupplier clock = System::currentTimeMillis;
    /** Recorder-vs-signal race grace on the cable path (ms). Tests set 0. */
    long autoRetryDelayMs = 400;

    /** The last explanation, shown in full by the VIEW popup. */
    private volatile String lastExplanation;
    /** The follow-up conversation seeded by the last successful EXPLAIN. */
    private volatile org.nmox.studio.rack.engine.KvasirConversation lastConversation;
    private volatile KvasirClient.FailureContext lastFailure;
    /** EDT-confined: the open conversation window, so VIEW fronts not twins. */
    private javax.swing.JDialog openConversationDialog;
    private org.nmox.studio.rack.engine.KvasirConversation openDialogConvo;
    private volatile boolean consulting;
    private volatile long lastAutoConsultAt = Long.MIN_VALUE / 2;

    public KvasirDevice() {
        super("kvasir", "KVASIR", "ERROR EXPLAINER", new Color(120, 90, 220), 2);

        explain = place(new RackButton("EXPLAIN", RackStyle.QUERY), RackStyle.TRANSPORT_X, 46);
        explain.setToolTipText("Ask KVASIR to explain the last failed run (sends it to your chosen AI — Claude, ChatGPT, Gemini or your own model server)");
        explain.addActionListener(e -> onExplain());

        view = place(new RackButton("VIEW", RackStyle.QUERY), 110, 46);
        view.setToolTipText("Open the full explanation in a scrollable window");
        view.addActionListener(e -> showFullText());

        thinkLed = place(new Led("THINK", RackStyle.QUERY), 176, 52);

        verdict = place(new LcdDisplay(430, 3), 230, 30);
        verdict.getAccessibleContext().setAccessibleName("explanation verdict");
        verdict.setToolTipText("A short verdict; VIEW shows the full explanation");
        verdict.appendLine(IDLE_NOTHING);

        RackButton key = place(new RackButton("KEY…", RackStyle.MUTATE), 676, 46);
        key.setToolTipText("Pick the AI (Claude, ChatGPT, Gemini or your own model server) and set its API key — stored in the OS keychain, never on disk");
        key.addActionListener(e -> promptForKey());

        // FAST is the cheap default (index 0); DEEP upgrades the model. The
        // positions persist by INDEX (append-only law), so the v1.52.0 patch
        // values HAIKU/SONNET read as FAST/DEEP; the provider names the ids.
        modelKnob = place(new Knob("MODEL", new String[]{"FAST", "DEEP"}, 0), 760, 26);
        modelKnob.setToolTipText("Which model answers: FAST (" + depthNames(KvasirProvider.Depth.FAST)
                + ") or DEEP (" + depthNames(KvasirProvider.Depth.DEEP) + ")");
        param("model", modelKnob);

        // v1.91.0: auto-explain by cable — patch VERITAS FAIL → EXPLAIN and
        // the verdict arrives hands-free; OUT carries the full text onward
        addInPort("explain", "EXPLAIN", org.nmox.studio.rack.model.SignalType.TRIGGER);
        addOutPort("out", "OUT", org.nmox.studio.rack.model.SignalType.DATA);
    }

    @Override
    public void receive(org.nmox.studio.rack.model.Port in,
            org.nmox.studio.rack.model.Signal signal) {
        // Only an EXPLICIT OK verdict is not a failure to explain: FAIL carries
        // false, DONE carries the run's success bit, and a refused launch's
        // FAIL/DONE both carry false. Without this guard, VERITAS done →
        // EXPLAIN consulted the model on every GREEN run (the 2026-09-17 rack
        // audit). The guard asks okVerdict() and NOT !high(): a verdict-less
        // pulse (MASTER trig, REFLEX changed, TEMPO tick) rides high too, and
        // a first cut on the bare bit silently killed "explain now" on a
        // button and "explain on save" — DeviceSecondReachTest.kvasirCablePath
        // caught it. A pulse means "explain the last failure", so it consults.
        if ("explain".equals(in.getId())
                && signal.type() == org.nmox.studio.rack.model.SignalType.TRIGGER
                && !signal.okVerdict()) {
            onAutoExplain();
        }
    }

    /** Test seam: what the verdict LCD shows (multi-line), read after the EDT has painted. */
    String verdictText() {
        return verdict.getShownText();
    }

    /**
     * The cable path (signal-router thread). A cable must NEVER prompt —
     * no consent dialog storm from automation — so it refuses honestly on
     * the LCD when consent hasn't been granted by a button press yet, and
     * it rate-limits consults ({@link #AUTO_COOLDOWN_MS}) so a flapping
     * suite can't hammer a paid API. The threading rides the same off-EDT
     * lane as the button; the checks here are the synchronous core the
     * tests drive via {@link #autoConsultNow}.
     */
    private void onAutoExplain() {
        if (!autoPreflight()) {
            return;
        }
        thinking(true);
        onConsultLane(() -> {
            try {
                autoConsultBody();
            } finally {
                onEdt(() -> thinking(false));
            }
        });
    }

    /** Cooldown + in-flight + consent checks; true = go consult. */
    private boolean autoPreflight() {
        if (consulting) {
            return false; // a consult is already in flight
        }
        if (clock.getAsLong() - lastAutoConsultAt < AUTO_COOLDOWN_MS) {
            setVerdict(COOLING, RackStyle.LCD_AMBER);
            return false;
        }
        if (!consentCheck.getAsBoolean()) {
            // consent is granted by a human on the button path only
            setVerdict(AUTO_NO_CONSENT, RackStyle.LCD_AMBER);
            return false;
        }
        lastAutoConsultAt = clock.getAsLong();
        return true;
    }

    /**
     * The consult body for the cable path: the FAIL trigger and the
     * FlightRecorder tap both ride the same exit event through different
     * listeners, so the tape may be a beat behind the cable — one bounded
     * grace wait before giving up on "nothing to explain".
     */
    private void autoConsultBody() {
        if (failureSource.get().isEmpty() && autoRetryDelayMs > 0) {
            try {
                Thread.sleep(autoRetryDelayMs);
            } catch (InterruptedException ie) {
                Thread.currentThread().interrupt();
            }
        }
        consult(true);
    }

    /** Test seam: the cable path's synchronous core (no threads). */
    String autoConsultNow() {
        if (!autoPreflight()) {
            return null;
        }
        autoConsultBody();
        return lastExplanation;
    }

    @Override
    protected void onAttached() {
        // Zero boot cost: only a change-listener, no keyring read, no network.
        FlightRecorder.getDefault().addChangeListener(recorderListener);
        refreshIdle();
    }

    @Override
    public void dispose() {
        FlightRecorder.getDefault().removeChangeListener(recorderListener);
        super.dispose();
    }

    private void onRecorderChange() {
        // A new run landed on the tape; if we're idle, keep the hint honest.
        onEdt(this::refreshIdle);
    }

    /** The live-recorder failure source (production). */
    private Optional<FailureContext> readFailureFromRecorder() {
        return FailureContext.fromRecorder(FlightRecorder.getDefault(), projectDir().getName());
    }

    /** Sets the idle hint from whether there is a failed run to explain. */
    private void refreshIdle() {
        if (thinkLed.isOn()) {
            return; // a consult is in flight; don't stomp its status
        }
        boolean explainable = failureSource.get().isPresent();
        setVerdict(explainable ? IDLE_READY : IDLE_NOTHING,
                explainable ? RackStyle.LCD_AMBER : RackStyle.LCD_TEXT);
    }

    // ---- the EXPLAIN flow --------------------------------------------------

    /**
     * The button handler: quick honest feedback, the one-time consent
     * prompt, then the network call off the EDT. The authoritative gates
     * that keep the API un-called live in {@link #consult}; this method
     * adds the interactive prompt, the thinking LED, and the threading.
     */
    private void onExplain() {
        // The failure lookup is an in-memory FlightRecorder read — cheap and
        // safe on the EDT, and lets the button refuse instantly with nothing
        // to explain. Everything past it (the keychain peek, the consent
        // prompt, the network call) runs off the EDT: reading the OS keychain
        // can block on an unlock prompt (v1.56 review F4).
        Optional<FailureContext> maybe = failureSource.get();
        if (maybe.isEmpty()) {
            setVerdict(IDLE_NOTHING, RackStyle.LCD_TEXT);
            return;
        }
        thinking(true);
        onConsultLane(() -> {
            try {
                // Peek whether a key exists so we refuse before prompting for
                // consent or hitting the network — wipe the peek immediately.
                char[] peek = keySource.get();
                boolean haveKey = peek != null && peek.length > 0;
                if (peek != null) {
                    Arrays.fill(peek, '\0');
                }
                // the own-model provider needs no key; it needs an address
                // and a model name instead, and is refused here for the
                // same reason: before the consent prompt names a recipient
                KvasirProvider asked = client.provider();
                if (!haveKey && asked.needsKey()) {
                    setVerdict(NO_KEY, RackStyle.LCD_AMBER);
                    return;
                }
                if (asked.notReady().isPresent()) {
                    setVerdict(NO_SERVER, RackStyle.LCD_AMBER);
                    return;
                }
                boolean consent = consentCheck.getAsBoolean();
                if (!consent) {
                    consent = KvasirConsent.requestConsent(maybe.get());
                    if (!consent) {
                        setVerdict(NO_CONSENT, RackStyle.LCD_AMBER);
                        return;
                    }
                }
                consult(consent);
            } finally {
                onEdt(() -> thinking(false));
            }
        });
    }

    /**
     * The single source of truth for the model call: it never touches the
     * API unless there is a failure, a key, and consent. Synchronous and
     * Swing-safe (it marshals its own UI), so tests drive it directly with
     * injected seams. Returns the status line it set, for assertions.
     *
     * <p><b>The two gates, mutation-proven:</b> remove the key gate and a
     * spy transport sees a post with an empty key; remove the consent gate
     * and it sees a post without consent. Either way a test catches it.
     */
    String consult(boolean consentGranted) {
        Optional<FailureContext> maybe = failureSource.get();
        if (maybe.isEmpty()) {
            return setVerdict(IDLE_NOTHING, RackStyle.LCD_TEXT);
        }
        char[] key = keySource.get();
        KvasirProvider asked = client.provider();
        try {
            // ---- KEY GATE ---- (a provider that needs no key passes it)
            if ((key == null || key.length == 0) && asked.needsKey()) {
                return setVerdict(NO_KEY, RackStyle.LCD_AMBER);
            }
            if (asked.notReady().isPresent()) {             // ---- SETUP GATE ----
                return setVerdict(NO_SERVER, RackStyle.LCD_AMBER);
            }
            if (!consentGranted) {                          // ---- CONSENT GATE ----
                return setVerdict(NO_CONSENT, RackStyle.LCD_AMBER);
            }
            String text = client.explain(maybe.get(), currentModel(), key);
            lastExplanation = text;
            // seed the follow-up conversation from the exchange that just
            // happened — no extra API call: forFailure's opening turn is
            // assemblePrompt(ctx) verbatim, the same bytes explain() sent
            org.nmox.studio.rack.engine.KvasirConversation convo =
                    org.nmox.studio.rack.engine.KvasirConversation.forFailure(maybe.get());
            convo.record("", text);
            lastConversation = convo;
            lastFailure = maybe.get();
            // composability (v1.91.0): the full text rides the OUT jack —
            // patch into MONITOR/PHOSPHOR to read explanations in the rack
            emit("out", org.nmox.studio.rack.model.Signal.data(text));
            return setVerdict(firstLines(text), RackStyle.LCD_TEXT);
        } catch (java.io.IOException e) {
            // honest, never a throw: the message is already key-free.
            // A model server of the user's own fails in ways they can fix
            // from the sentence (nothing listening, a model name it does
            // not have), so its own sentence is shown, not the one line
            // that fits every hosted failure.
            String said = e.getMessage();
            return setVerdict(asked == KvasirProvider.LOCAL && said != null && !said.isBlank()
                    ? wrapForLcd(said) : OFFLINE, new Color(255, 90, 80));
        } finally {
            if (key != null) {
                Arrays.fill(key, '\0');
            }
        }
    }

    /** Test seam: the conversation seeded by the last successful consult. */
    org.nmox.studio.rack.engine.KvasirConversation lastConversationForTest() {
        return lastConversation;
    }

    /** The knob's depth as the CONFIGURED provider's model id — read per press. */
    private String currentModel() {
        return KvasirProvider.configured().model(modelKnob.getSelectedIndex() == 1
                ? KvasirProvider.Depth.DEEP : KvasirProvider.Depth.FAST);
    }

    private void thinking(boolean on) {
        consulting = on;
        // the cable path reaches here on the signal-router thread; the
        // LED is Swing — marshal (setVerdict marshals itself already)
        onEdt(() -> {
            thinkLed.setOn(on);
            thinkLed.setBlinking(on);
        });
        if (on) {
            setVerdict(THINKING, RackStyle.QUERY);
        }
    }

    /** Sets the verdict LCD (marshaled to the EDT) and returns the text set. */
    private String setVerdict(String text, Color color) {
        onEdt(() -> {
            verdict.clear();
            verdict.setTextColor(color);
            for (String line : text.split("\n")) {
                verdict.appendLine(line, color);
            }
        });
        return text;
    }

    /** About what one line of the verdict LCD holds in its monospaced face. */
    static final int LCD_COLUMNS = 56;

    /**
     * A sentence broken at spaces into LCD-width lines. The LCD draws one
     * line per {@code \n} and clips what does not fit, so a sentence handed
     * to it whole would show its first third.
     */
    static String wrapForLcd(String sentence) {
        StringBuilder out = new StringBuilder();
        int lineLength = 0;
        for (String word : sentence.strip().split("\\s+")) {
            if (lineLength > 0 && lineLength + 1 + word.length() > LCD_COLUMNS) {
                out.append('\n');
                lineLength = 0;
            } else if (lineLength > 0) {
                out.append(' ');
                lineLength++;
            }
            out.append(word);
            lineLength += word.length();
        }
        return out.toString();
    }

    /** The first few lines of the explanation — the glanceable verdict. */
    private static String firstLines(String text) {
        String[] lines = text.split("\n", -1);
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < Math.min(3, lines.length); i++) {
            if (i > 0) {
                sb.append('\n');
            }
            sb.append(lines[i]);
        }
        return sb.toString();
    }

    // ---- the key dialog (password field, never InputLine) ------------------

    /**
     * The provider-and-key dialog: which AI answers (Claude, ChatGPT,
     * Gemini or the user's own model server — remembered for every KVASIR
     * face) and that provider's key
     * in a password field — never the LcdDisplay double-click editor,
     * whose {@code InputLine} echoes plaintext. On OK the key goes straight
     * to the keychain off the EDT. A blank key keeps the one already
     * stored (switching providers must not demand retyping); the checkbox
     * is the explicit way to forget one. The own-model provider adds its
     * address and model names ({@code KvasirLocalPanel}); OK is disabled
     * while that provider is picked and its address is refused.
     */
    private void promptForKey() {
        KvasirProvider[] providers = KvasirProvider.values();
        String[] labels = new String[providers.length];
        for (int i = 0; i < providers.length; i++) {
            labels[i] = providers[i].label();
        }
        javax.swing.JComboBox<String> provider = new javax.swing.JComboBox<>(labels);
        provider.setSelectedIndex(KvasirProvider.configured().ordinal());
        provider.getAccessibleContext().setAccessibleName("AI provider");
        javax.swing.JPasswordField field = org.nmox.studio.core.util.TextDirection.keepLeftToRight(new javax.swing.JPasswordField(28));
        field.getAccessibleContext().setAccessibleName("API key");
        javax.swing.JCheckBox forget = new javax.swing.JCheckBox(
                "Forget the stored key for this provider");
        javax.swing.JLabel keyLabel = new javax.swing.JLabel(
                PlainText.plain(keyPrompt(providers[provider.getSelectedIndex()])));
        // the own-model provider's address and model names: one panel, the
        // same one Options shows, in force only while that provider is the
        // one picked above it
        org.nmox.studio.rack.service.KvasirLocalPanel local =
                new org.nmox.studio.rack.service.KvasirLocalPanel();
        local.setTypedKey(field::getPassword);

        javax.swing.JPanel keys = new javax.swing.JPanel(new java.awt.GridLayout(0, 1, 0, 6));
        keys.add(new javax.swing.JLabel("Which AI answers KVASIR (every face follows this choice):"));
        keys.add(provider);
        keys.add(keyLabel);
        keys.add(field);
        keys.add(forget);
        keys.add(new javax.swing.JLabel(
                "Leave the key blank to keep the one already stored. Keys live in the OS keychain, never on disk."));
        javax.swing.JPanel panel = new javax.swing.JPanel(new BorderLayout(0, 12));
        panel.add(keys, BorderLayout.PAGE_START);
        panel.add(local, BorderLayout.CENTER);
        org.openide.NotifyDescriptor nd = new org.openide.NotifyDescriptor(
                panel, "KVASIR — provider and API key",
                org.openide.NotifyDescriptor.OK_CANCEL_OPTION,
                org.openide.NotifyDescriptor.PLAIN_MESSAGE, null, null);
        // OK is offered only for something that can be saved: while the
        // own-model provider is picked and its address or model name is
        // refused, the panel says why and the button waits
        Runnable settle = () -> {
            boolean own = providers[provider.getSelectedIndex()] == KvasirProvider.LOCAL;
            nd.setValid(!own || local.refusal().isEmpty());
        };
        local.setOnChange(settle);
        provider.addActionListener(e -> {
            KvasirProvider picked = providers[provider.getSelectedIndex()];
            keyLabel.setText(PlainText.plain(keyPrompt(picked)));
            local.setActive(picked == KvasirProvider.LOCAL);
            settle.run();
        });
        local.setActive(providers[provider.getSelectedIndex()] == KvasirProvider.LOCAL);
        settle.run();
        if (org.openide.DialogDisplayer.getDefault().notify(nd)
                != org.openide.NotifyDescriptor.OK_OPTION) {
            return;
        }
        KvasirProvider chosen = providers[provider.getSelectedIndex()];
        char[] entered = field.getPassword();
        boolean drop = forget.isSelected();
        // the address is saved BEFORE the provider is remembered and before
        // the key is: a key is bound to the server it is saved for, and a
        // provider nothing can reach must not become the one in force
        if (chosen == KvasirProvider.LOCAL && !local.save()) {
            Arrays.fill(entered, '\0');
            setVerdict(NO_SERVER, RackStyle.LCD_AMBER);
            return;
        }
        KvasirProvider.remember(chosen);
        onConsultLane(() -> {
            try {
                if (drop) {
                    KvasirKeys.delete(chosen);
                } else if (entered.length > 0) {
                    KvasirKeys.save(chosen, entered);
                }
            } finally {
                Arrays.fill(entered, '\0');
            }
            if (chosen == KvasirProvider.LOCAL) {
                // a key is optional there; what makes it ready is the address
                onEdt(() -> setVerdict(chosen.notReady().isEmpty() ? SERVER_SET : NO_SERVER,
                        RackStyle.LCD_TEXT));
                return;
            }
            boolean has = KvasirKeys.hasKey(chosen);
            onEdt(() -> setVerdict(has
                    ? chosen.product().toUpperCase(Locale.ROOT) + " KEY SET — PRESS EXPLAIN"
                    : NO_KEY, RackStyle.LCD_TEXT));
        });
    }

    /** The key field's caption; its two sinks above guard it with PlainText.plain (the markup-render law). */
    static String keyPrompt(KvasirProvider p) {
        if (p == KvasirProvider.LOCAL) {
            return "API key for your own model server, only if it asks for one (stored in the OS keychain):";
        }
        return p.vendor() + " API key for " + p.product() + " (stored in the OS keychain):";
    }

    // ---- the full-text popup (BLACKBOX dialog shape) -----------------------

    private void showFullText() {
        // a completed EXPLAIN opens as a conversation: read the diagnosis,
        // keep asking. Follow-ups ride the SAME failure disclosure — the
        // consent already given for it — plus the device's own key seam.
        org.nmox.studio.rack.engine.KvasirConversation convo = lastConversation;
        KvasirClient.FailureContext ctx = lastFailure;
        if (convo != null && ctx != null) {
            // a second VIEW fronts the open window — never a twin on the
            // same conversation (the transcripts would talk past each other)
            javax.swing.JDialog open = openConversationDialog;
            if (open != null && open.isShowing() && openDialogConvo == convo) {
                open.toFront();
                return;
            }
            org.nmox.studio.rack.engine.AskKvasirEngine engine =
                    new org.nmox.studio.rack.engine.AskKvasirEngine(
                            client, keySource,
                            c -> org.nmox.studio.rack.service.KvasirConsent.requestConsent(ctx));
            openConversationDialog = new org.nmox.studio.rack.service.AskKvasirDialog(
                    convo, engine, currentModel()).open("");
            openDialogConvo = convo;
            return;
        }
        String text = lastExplanation;
        JDialog dialog = new JDialog(
                (java.awt.Frame) SwingUtilities.getWindowAncestor(this),
                "KVASIR — explanation", false);
        dialog.setLayout(new BorderLayout());
        JTextArea area = org.nmox.studio.core.util.TextDirection.followsReader(new JTextArea(
                text == null || text.isBlank()
                        ? "No explanation yet — press EXPLAIN on a failed run." : text));
        area.setEditable(false);
        area.setLineWrap(true);
        area.setWrapStyleWord(true);
        area.setFont(new java.awt.Font(java.awt.Font.MONOSPACED, java.awt.Font.PLAIN, 13));
        area.setMargin(new java.awt.Insets(10, 12, 10, 12));
        area.getAccessibleContext().setAccessibleName("KVASIR explanation");
        dialog.add(new JScrollPane(area), BorderLayout.CENTER);
        dialog.setSize(680, 460);
        dialog.setLocationRelativeTo(this);
        dialog.setVisible(true);
    }

    /**
     * Every provider's name for a depth, for the knob's tooltip. Built from
     * the provider table: a sentence that spelled the names out went stale
     * the day a vendor renamed its models.
     */
    static String depthNames(KvasirProvider.Depth depth) {
        StringBuilder names = new StringBuilder();
        for (KvasirProvider p : KvasirProvider.values()) {
            if (names.length() > 0) {
                names.append(" / ");
            }
            if (p == KvasirProvider.LOCAL) {
                // its names are the user's, read from preferences; a tooltip
                // built when the device mounts says so rather than reading them
                names.append("your own");
                continue;
            }
            String label = p.depthLabel(depth);
            names.append(label.startsWith("GPT") ? label : p == KvasirProvider.GOOGLE ? "Gemini " + label : label);
        }
        return names.toString();
    }
}
