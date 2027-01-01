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
    /** The own-model provider is chosen and no address was ever saved. */
    static final String NO_SERVER = "NO MODEL SERVER SET — PRESS KEY… TO NAME ONE";
    /**
     * An address is stored and the URL law refuses it. It used to read "NO
     * MODEL SERVER SET", which was not true: one was set, and it was the
     * problem. VIEW shows the sentence saying what is wrong with it.
     */
    static final String ADDRESS_REFUSED = "MODEL SERVER ADDRESS REFUSED — VIEW SAYS WHY";
    /** The address is fine and no model is named. */
    static final String NO_MODEL = "NO MODEL NAMED — PRESS KEY… TO NAME ONE";
    static final String SERVER_SET = "YOUR MODEL SERVER IS SET — PRESS EXPLAIN";
    /** A stored key no HTTP header can carry; VIEW shows the sentence. */
    static final String KEY_UNSENDABLE = "THE STORED KEY CANNOT BE SENT — PRESS KEY… TO RETYPE IT";
    private static final String NO_CONSENT = "EXPLAIN NEEDS YOUR OK — PRESS AGAIN";
    static final String THINKING = "CONSULTING KVASIR…\nEXPLAIN AGAIN TO STOP";
    static final String STOPPING = "STOPPING…";
    static final String STOPPED = "STOPPED — NOTHING MORE IS READ";
    private static final String OFFLINE = "OFFLINE — COULD NOT REACH KVASIR";
    /** Something broke in this app before the request was handed to the transport. */
    static final String FAULT_UNSENT = "A FAULT IN THIS APP — NOTHING WAS SENT\nPRESS EXPLAIN TO ASK AGAIN";
    /** Something broke in this app after it: in the transport, or reading the answer. */
    static final String FAULT_SENT = "A FAULT IN THIS APP — THE ANSWER COULD NOT BE READ\nPRESS EXPLAIN TO ASK AGAIN";
    private static final Color FAULT_RED = new Color(255, 90, 80);
    static final String COOLING = "AUTO-EXPLAIN COOLING DOWN — 30s BETWEEN CONSULTS";
    static final String AUTO_NO_CONSENT = "AUTO-EXPLAIN NEEDS CONSENT — PRESS EXPLAIN ONCE";
    /** The provider or the address was changed between the consent check and the send. */
    static final String AUTO_SETTINGS_MOVED = "KVASIR'S SETTINGS JUST CHANGED — AUTO-EXPLAIN SKIPPED\nPRESS EXPLAIN TO ASK";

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

    /**
     * The key save's own lane. It used to share the consult lane, so a key
     * typed while a model was answering was not stored until the answer
     * came (up to the whole deadline later), and was then bound to
     * whatever address was stored by then. A keychain write can wait on an
     * unlock prompt, so it is still off the paint thread; one thread, so
     * two saves land in the order they were pressed.
     */
    private static final org.openide.util.RequestProcessor KEY_LANE =
            new org.openide.util.RequestProcessor("nmox-kvasir-keys", 1);

    /** The newest key save, so an ask pressed right after OK waits for the key it is about to need. */
    private volatile org.openide.util.RequestProcessor.Task keySave;

    /** How long an ask waits for a key save in flight (a keychain unlock prompt) before going without. */
    static final long KEY_SAVE_WAIT_MS = 15_000;

    private void awaitKeySave() {
        org.openide.util.RequestProcessor.Task saving = keySave;
        if (saving == null || saving.isFinished()) {
            return;
        }
        try {
            saving.waitFinished(KEY_SAVE_WAIT_MS);
        } catch (InterruptedException ie) {
            Thread.currentThread().interrupt();
        }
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
    /** Set by the second EXPLAIN press; read when the stopped ask comes back. */
    private volatile boolean stopAsked;
    /**
     * The last refusal or failure as a whole sentence, for VIEW. The LCD
     * holds three short lines; the sentence that says what to do about a
     * refused address or a model the server does not have is longer than
     * that. Cleared by the next answer.
     */
    private volatile String lastRefusal;
    private volatile long lastAutoConsultAt = Long.MIN_VALUE / 2;

    public KvasirDevice() {
        super("kvasir", "KVASIR", "ERROR EXPLAINER", new Color(120, 90, 220), 2);

        explain = place(new RackButton("EXPLAIN", RackStyle.QUERY), RackStyle.TRANSPORT_X, 46);
        explain.setToolTipText("Ask KVASIR to explain the last failed run (sends it to your chosen AI — Claude, ChatGPT, Gemini or your own model server). Press again while it is consulting to stop.");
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
        key.setToolTipText("Pick the AI (Claude, ChatGPT, Gemini or your own model server) and set its API key — stored in the OS keychain, never in plain text");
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
        org.nmox.studio.rack.engine.KvasirPin checked = autoPreflight();
        if (checked == null) {
            return;
        }
        thinking(true);
        onConsultLane(() -> {
            long sentBefore = client.sends();
            try {
                autoConsultBody(checked);
            } catch (Throwable broke) {
                fault(broke, client.sends() != sentBefore);
            } finally {
                endOfAsk(sentBefore);
            }
        });
    }

    /**
     * A key saved a moment ago (KEY… then EXPLAIN) is the key this ask
     * needs, and the address saved with it is the one it is for: the save
     * has its own lane, so it is waited for, and only then are the
     * settings read. One call, so that a fault in either is caught by the
     * try that owns the reading.
     */
    private org.nmox.studio.rack.engine.KvasirPin readingAfterKeySave() {
        awaitKeySave();
        return org.nmox.studio.rack.engine.KvasirPin.open();
    }

    /**
     * The end of every ask on the consult lane, however it ended. The LED
     * goes off, a stop the ask did not use is forgotten, and if the LCD
     * still says an ask is running, it is told otherwise: the LED used to
     * go off under "CONSULTING KVASIR… / EXPLAIN AGAIN TO STOP" and leave
     * that line there for good (measured 2026-12-23, a key store that threw).
     */
    private void endOfAsk(long sentBefore) {
        client.forgetStop(); // the ask is over: a stop it did not use ends nothing later
        if (THINKING.equals(shownVerdict)) {
            // the ask ended and said nothing (only an error that is thrown
            // on gets here: every other end sets a verdict)
            boolean sent = client.sends() != sentBefore;
            lastRefusal = sent ? KvasirClient.FAULT_AFTER_SEND : KvasirClient.FAULT_BEFORE_SEND;
            setVerdict(sent ? FAULT_SENT : FAULT_UNSENT, FAULT_RED);
        }
        onEdt(() -> {
            thinking(false);
            // on the paint thread, after which no press can be a stop of
            // this ask: a press that landed as the answer arrived painted
            // STOPPING… over the verdict, and the verdict is put back
            if (stoppingShown) {
                stoppingShown = false;
                paintVerdict(shownVerdict, shownColor);
            }
        });
    }

    /**
     * A fault inside this app during an ask, in the device's own words: it
     * used to read "OFFLINE — COULD NOT REACH KVASIR" after the server had
     * answered. The LCD says which side of the send it was on, and VIEW
     * has the sentence. Throws on only what no ask may swallow
     * ({@link KvasirClient#fault}).
     */
    private String fault(Throwable broke, boolean sent) {
        lastRefusal = KvasirClient.fault(broke, sent);
        return setVerdict(sent ? FAULT_SENT : FAULT_UNSENT, FAULT_RED);
    }

    /**
     * Cooldown + in-flight + consent checks. Null = do not consult;
     * otherwise the ONE reading of the provider and the address that the
     * consent was checked against, which the send then uses.
     *
     * <p>The reading is taken BEFORE the consent check and handed to the
     * consult lane. It used to be taken after the grace wait, on the other
     * thread: the consent was checked against whatever was stored on this
     * one, and an address or a provider changed in between was posted to
     * with no consent ever checked for it (measured 2026-12-23: posted to
     * a gateway, and to another vendor with that vendor's key, consent
     * false for both).
     */
    private org.nmox.studio.rack.engine.KvasirPin autoPreflight() {
        if (consulting) {
            return null; // a consult is already in flight
        }
        if (clock.getAsLong() - lastAutoConsultAt < AUTO_COOLDOWN_MS) {
            setVerdict(COOLING, RackStyle.LCD_AMBER);
            return null;
        }
        org.nmox.studio.rack.engine.KvasirPin checked;
        boolean consent;
        try {
            checked = org.nmox.studio.rack.engine.KvasirPin.take();
            try (org.nmox.studio.rack.engine.KvasirPin held = checked.hold()) {
                consent = consentCheck.getAsBoolean();
            }
        } catch (Throwable broke) {
            // this runs on the signal router's thread: a fault in the
            // consent store is said on the LCD, never thrown at the cable
            fault(broke, false);
            return null;
        }
        if (!consent) {
            // consent is granted by a human on the button path only
            setVerdict(AUTO_NO_CONSENT, RackStyle.LCD_AMBER);
            return null;
        }
        lastAutoConsultAt = clock.getAsLong();
        stopAsked = false; // a stop belongs to the ask it stopped, not to this one
        client.forgetStop();
        return checked;
    }

    /**
     * The consult body for the cable path: the FAIL trigger and the
     * FlightRecorder tap both ride the same exit event through different
     * listeners, so the tape may be a beat behind the cable — one bounded
     * grace wait before giving up on "nothing to explain".
     *
     * <p>It sends under the reading its consent was checked against, and
     * only if that is still what is stored: an automatic ask never follows
     * a setting it was not checked against, and never goes to a server the
     * person has just moved away from either. It says so and stops; the
     * button asks with what is in force.
     */
    private void autoConsultBody(org.nmox.studio.rack.engine.KvasirPin checked) {
        if (failureSource.get().isEmpty() && autoRetryDelayMs > 0) {
            try {
                Thread.sleep(autoRetryDelayMs);
            } catch (InterruptedException ie) {
                Thread.currentThread().interrupt();
            }
        }
        try (org.nmox.studio.rack.engine.KvasirPin held = checked.hold()) {
            if (!checked.stillInForce()) {
                lastRefusal = null;
                setVerdict(AUTO_SETTINGS_MOVED, RackStyle.LCD_AMBER);
                return;
            }
            consult(true);
        }
    }

    /** Test seam: the cable path's synchronous core (no threads). */
    String autoConsultNow() {
        org.nmox.studio.rack.engine.KvasirPin checked = autoPreflight();
        if (checked == null) {
            return null;
        }
        autoConsultBody(checked);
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

    /** A run's end, and what there is to explain about it. */
    private record Known(FlightRecorder.Event end, String project, Optional<FailureContext> failure) {
    }

    private volatile Known known;

    /**
     * The live-recorder failure source (production). Made once for each end
     * of a run: the lamp asks again on the event thread for every line that
     * any device prints.
     */
    private Optional<FailureContext> readFailureFromRecorder() {
        FlightRecorder.Event end = FlightRecorder.getDefault().last();
        String project = projectDir().getName();
        Known now = known;
        if (now == null || !java.util.Objects.equals(now.end(), end) || !now.project().equals(project)) {
            now = new Known(end, project, FailureContext.fromRecorder(FlightRecorder.getDefault(), project));
            known = now;
        }
        return now.failure();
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
        // A second press while an ask is running stops it: the connection is
        // closed and the lane is free again. A model on a laptop may take
        // minutes, and until this there was no way to take the question back.
        if (consulting) {
            stopNow();
            return;
        }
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
        stopAsked = false;
        // from here a second press is a stop of THIS ask, and the client
        // keeps one that lands before the request is in flight
        client.forgetStop();
        thinking(true);
        onConsultLane(() -> {
            long sentBefore = client.sends();
            // ONE reading of the provider, the address and the model names
            // for everything below: the key that is fetched, the recipient
            // the consent prompt names, the grant that is checked and the
            // request that is sent all belong to the same server. It is
            // taken AFTER a key save that is still running has finished
            try (org.nmox.studio.rack.engine.KvasirPin pin = readingAfterKeySave()) {
                // Peek whether a key exists so we refuse before prompting for
                // consent or hitting the network — wipe the peek immediately.
                char[] peek = keySource.get();
                boolean haveKey = !KvasirClient.noKey(peek);
                java.util.Optional<String> setup = client.setupRefusal(peek);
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
                if (setup.isPresent()) {
                    refuseSetup(setup.get());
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
                // the failure that was shown, not the newest one by now: another
                // command may fail while the question is up, and the yes was
                // for "only the following" (3.24.13)
                consultPinned(consent, () -> maybe);
            } catch (Throwable broke) {
                // the key store or the consent prompt broke (consult turns
                // its own faults into a verdict): said, never left running
                fault(broke, client.sends() != sentBefore);
            } finally {
                endOfAsk(sentBefore);
            }
        });
    }

    /**
     * The stop gesture: the second press of EXPLAIN. It ends the request
     * in flight (the client closes the connection; the waiting consult
     * comes back with a sentence saying so) and says STOPPING at once, so
     * the press is seen to have been heard.
     */
    void stopNow() {
        stopAsked = true;
        // painted, not set: the ask's own verdict stays the verdict, so a
        // press that lands as the answer arrives cannot leave STOPPING… on
        // the glass over it (endOfAsk paints the verdict again)
        stoppingShown = true;
        paintVerdict(STOPPING, RackStyle.LCD_AMBER);
        client.stop();
    }

    /**
     * A setup refusal on the LCD as the TRUE short reason, with the whole
     * sentence kept for VIEW. Every one of these used to read "NO MODEL
     * SERVER SET", including when a server was set and its address was the
     * problem, or when only the model name was missing.
     */
    private String refuseSetup(String sentence) {
        lastRefusal = sentence.isBlank() ? null : sentence;
        String line;
        if (sentence.equals(org.nmox.studio.rack.engine.KvasirLocal.keyUnsendable())) {
            line = KEY_UNSENDABLE;
        } else {
            line = switch (org.nmox.studio.rack.engine.KvasirLocal.setup()) {
                case ADDRESS_REFUSED -> ADDRESS_REFUSED;
                case NO_MODEL -> NO_MODEL;
                case NOT_SET, READY -> NO_SERVER;
            };
        }
        return setVerdict(line, RackStyle.LCD_AMBER);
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
        // one reading of the provider and the address for the gates and the
        // send (the button path opened it already; this joins that one)
        try (org.nmox.studio.rack.engine.KvasirPin pin = org.nmox.studio.rack.engine.KvasirPin.open()) {
            return consultPinned(consentGranted, failureSource);
        }
    }

    private String consultPinned(boolean consentGranted,
            java.util.function.Supplier<Optional<FailureContext>> failure) {
        lastRefusal = null; // what the last ask was refused for is not what this one says
        long sentBefore = client.sends();
        char[] key = null;
        KvasirProvider asked = null;
        try {
            // everything an ask reads is read INSIDE the try: the key
            // source sat above it, and a keychain that threw came out of
            // the cable path as an exception on the signal router's thread
            Optional<FailureContext> maybe = failure.get();
            if (maybe.isEmpty()) {
                return setVerdict(IDLE_NOTHING, RackStyle.LCD_TEXT);
            }
            key = keySource.get();
            asked = client.provider();
            // ---- KEY GATE ---- (a provider that needs no key passes it)
            if (KvasirClient.noKey(key) && asked.needsKey()) { // a key of spaces is no key
                return setVerdict(NO_KEY, RackStyle.LCD_AMBER);
            }
            // ---- SETUP GATE ---- no address, a refused one, no model
            // name, or a key no header can carry: each its own line
            Optional<String> setup = client.setupRefusal(key);
            if (setup.isPresent()) {
                return refuseSetup(setup.get());
            }
            if (!consentGranted) {                          // ---- CONSENT GATE ----
                return setVerdict(NO_CONSENT, RackStyle.LCD_AMBER);
            }
            if (stopAsked) {
                // pressed between the gates and the send: nothing is sent
                return setVerdict(STOPPED, RackStyle.LCD_AMBER);
            }
            String answer = client.explain(maybe.get(), currentModel(), key);
            // an answer from a server that is no longer the one stored is
            // still the answer to what was sent; the person is told which
            // server it came from, first, where it cannot be missed
            Optional<String> elsewhere = client.answeredElsewhere();
            String text = elsewhere.map(note -> answer + "\n\n" + note).orElse(answer);
            lastExplanation = text;
            lastRefusal = null;
            // seed the follow-up conversation from the exchange that just
            // happened — no extra API call: forFailure's opening turn is
            // assemblePrompt(ctx) verbatim, the same bytes explain() sent
            org.nmox.studio.rack.engine.KvasirConversation convo =
                    org.nmox.studio.rack.engine.KvasirConversation.forFailure(maybe.get());
            // the model's turn is the model's words; the note about which
            // server answered rides beside it for the reader and is not
            // sent back as something the model said
            convo.record("", answer, elsewhere.orElse(""));
            lastConversation = convo;
            lastFailure = maybe.get();
            // composability (v1.91.0): the full text rides the OUT jack —
            // patch into MONITOR/PHOSPHOR to read explanations in the rack
            emit("out", org.nmox.studio.rack.model.Signal.data(text));
            return elsewhere.isPresent()
                    ? setVerdict(wrapForLcd(elsewhere.get()), RackStyle.LCD_AMBER)
                    : setVerdict(KvasirLcdText.glance(text), RackStyle.LCD_TEXT);
        } catch (java.io.IOException e) {
            // honest, never a throw: the message is already key-free.
            // A model server of the user's own fails in ways they can fix
            // from the sentence (nothing listening, a model name it does
            // not have), so its own sentence is shown, not the one line
            // that fits every hosted failure; VIEW has the whole of it
            // when the LCD's three lines do not.
            String said = e.getMessage();
            boolean ownSentence = asked == KvasirProvider.LOCAL && said != null && !said.isBlank();
            lastRefusal = ownSentence ? said : null;
            if (stopAsked) {
                // not a failure: it did what the second press asked
                return setVerdict(ownSentence ? wrapForLcd(said) : STOPPED, RackStyle.LCD_AMBER);
            }
            return setVerdict(ownSentence ? wrapForLcd(said) : OFFLINE, FAULT_RED);
        } catch (Throwable broke) {
            // nothing a key store, a transport or a header can throw reaches
            // the uncaught handler from here: its message may quote what it
            // was given, and what it was given includes the key. Not only a
            // RuntimeException: a StackOverflowError left the LCD on
            // CONSULTING for good. And not "OFFLINE": the server may have
            // answered, and the fault is this app's.
            return fault(broke, client.sends() != sentBefore);
        } finally {
            if (key != null) {
                Arrays.fill(key, '\0');
            }
        }
    }

    /** Test seam: the EXPLAIN button, as a press. */
    void pressExplain() {
        onExplain();
    }

    /** Test seam: an ask is running, so a press of EXPLAIN is a stop. */
    boolean askRunningForTest() {
        return consulting;
    }

    /** Test seam: the sentence VIEW would show for the last refusal or failure. */
    String lastRefusalForTest() {
        return lastRefusal;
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

    /**
     * The verdict last set, on whichever thread set it, and its colour:
     * what the end of an ask reads. STOPPING… is painted over it without
     * replacing it ({@link #stopNow}).
     */
    private volatile String shownVerdict = "";
    private volatile Color shownColor = RackStyle.LCD_TEXT;
    /** STOPPING… is on the glass over the verdict above. */
    private volatile boolean stoppingShown;

    /** Sets the verdict LCD (marshaled to the EDT) and returns the text set. */
    private String setVerdict(String text, Color color) {
        shownVerdict = text;
        shownColor = color;
        return paintVerdict(text, color);
    }

    private String paintVerdict(String text, Color color) {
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
        KeyForm form = new KeyForm();
        org.openide.NotifyDescriptor nd = new org.openide.NotifyDescriptor(
                form.panel, "KVASIR — provider and API key",
                org.openide.NotifyDescriptor.OK_CANCEL_OPTION,
                org.openide.NotifyDescriptor.PLAIN_MESSAGE, null, null);
        // OK is offered only for something that can be saved: while the
        // own-model provider is picked and its address or model name is
        // refused, or the key typed is one no header can carry, the form
        // says why and the button waits
        form.onValidity = () -> nd.setValid(form.valid());
        nd.setValid(form.valid());
        if (org.openide.DialogDisplayer.getDefault().notify(nd)
                != org.openide.NotifyDescriptor.OK_OPTION) {
            form.field.setText("");
            return;
        }
        KvasirProvider chosen = form.chosen();
        char[] entered = form.field.getPassword();
        form.field.setText("");
        boolean drop = form.forget.isSelected();
        // the server the key was typed for is the one on screen at this
        // press. It is captured here, because the save runs later on its
        // own lane and the stored address may have been changed by then
        String keyServer = chosen == KvasirProvider.LOCAL ? form.local.typedScope() : "";
        // the address is saved BEFORE the provider is remembered and before
        // the key is: a key is bound to the server it is saved for, and a
        // provider nothing can reach must not become the one in force
        if (chosen == KvasirProvider.LOCAL && !form.local.save()) {
            Arrays.fill(entered, '\0');
            refuseSetup(chosen.notReady().orElse(""));
            return;
        }
        KvasirProvider.remember(chosen);
        storeKey(chosen, entered, drop, keyServer);
    }

    /**
     * The KEY… dialog's controls, built apart from the showing of them so a
     * test can type, pick and read what a person would.
     */
    static final class KeyForm {

        final KvasirProvider[] providers = KvasirProvider.values();
        final javax.swing.JComboBox<String> provider;
        final javax.swing.JPasswordField field;
        final javax.swing.JCheckBox forget;
        final org.nmox.studio.rack.service.KvasirLocalPanel local;
        /** Says why a typed key cannot be used, as it is typed; never the key. */
        final JTextArea keyCheck;
        final javax.swing.JPanel panel;
        /** Told whenever {@link #valid()} may have changed. */
        Runnable onValidity = () -> { };

        KeyForm() {
            String[] labels = new String[providers.length];
            for (int i = 0; i < providers.length; i++) {
                labels[i] = providers[i].label();
            }
            provider = new javax.swing.JComboBox<>(labels);
            provider.setSelectedIndex(KvasirProvider.configured().ordinal());
            provider.getAccessibleContext().setAccessibleName("AI provider");
            field = org.nmox.studio.core.util.TextDirection.keepLeftToRight(new javax.swing.JPasswordField(28));
            field.getAccessibleContext().setAccessibleName("API key");
            forget = new javax.swing.JCheckBox("Forget the stored key for this provider");
            javax.swing.JLabel keyLabel = new javax.swing.JLabel(PlainText.plain(keyPrompt(chosen())));
            // the own-model provider's address and model names: one panel,
            // the same one Options shows, in force only while that provider
            // is the one picked above it
            local = new org.nmox.studio.rack.service.KvasirLocalPanel();
            local.setTypedKey(field::getPassword);
            keyCheck = org.nmox.studio.core.util.PlainDialogs.plain("", "API key check");

            javax.swing.JPanel keys = new javax.swing.JPanel(new java.awt.GridLayout(0, 1, 0, 6));
            keys.add(new javax.swing.JLabel("Which AI answers KVASIR (every face follows this choice):"));
            keys.add(provider);
            keys.add(keyLabel);
            keys.add(field);
            keys.add(keyCheck);
            keys.add(forget);
            keys.add(new javax.swing.JLabel(
                    "Leave the key blank to keep the one already stored. Keys live in the OS keychain, never in plain text."));
            panel = new javax.swing.JPanel(new BorderLayout(0, 12));
            panel.add(keys, BorderLayout.PAGE_START);
            panel.add(local, BorderLayout.CENTER);

            local.setOnChange(this::settle);
            field.getDocument().addDocumentListener(new javax.swing.event.DocumentListener() {
                @Override
                public void insertUpdate(javax.swing.event.DocumentEvent e) {
                    settle();
                }

                @Override
                public void removeUpdate(javax.swing.event.DocumentEvent e) {
                    settle();
                }

                @Override
                public void changedUpdate(javax.swing.event.DocumentEvent e) {
                    settle();
                }
            });
            provider.addActionListener(e -> {
                keyLabel.setText(PlainText.plain(keyPrompt(chosen())));
                // one field serves four providers. Whatever was typed in it
                // was typed for the provider shown at the time, and so was
                // the "forget" tick: neither follows the choice to another
                // provider (a Claude key typed, then ChatGPT picked, then
                // OK, used to store the Claude key as the ChatGPT key)
                field.setText("");
                forget.setSelected(false);
                local.setActive(chosen() == KvasirProvider.LOCAL);
                settle();
            });
            local.setActive(chosen() == KvasirProvider.LOCAL);
            settle();
        }

        KvasirProvider chosen() {
            return providers[provider.getSelectedIndex()];
        }

        /** Whether OK may be pressed: the own-model fields are lawful if in force, and the key can be sent. */
        boolean valid() {
            char[] typed = field.getPassword();
            try {
                return (chosen() != KvasirProvider.LOCAL || local.refusal().isEmpty())
                        && org.nmox.studio.rack.engine.KvasirLocal.keyRefusal(typed).isEmpty();
            } finally {
                Arrays.fill(typed, '\0');
            }
        }

        private void settle() {
            char[] typed = field.getPassword();
            keyCheck.setText(org.nmox.studio.rack.engine.KvasirLocal.keyRefusal(typed).orElse(""));
            Arrays.fill(typed, '\0');
            onValidity.run();
        }
    }

    /**
     * Stores (or forgets) a key off the paint thread, on the key lane, and
     * then says on the LCD what state that leaves the provider in. The
     * array is wiped here. {@code keyServer} is the own-model server the
     * key was typed for, captured when OK was pressed.
     */
    org.openide.util.RequestProcessor.Task storeKey(KvasirProvider chosen, char[] entered,
            boolean drop, String keyServer) {
        org.openide.util.RequestProcessor.Task task = KEY_LANE.post(() -> {
            try {
                if (drop) {
                    KvasirKeys.delete(chosen);
                } else if (entered.length > 0 && chosen == KvasirProvider.LOCAL) {
                    KvasirKeys.saveLocalFor(keyServer, entered);
                } else if (entered.length > 0) {
                    KvasirKeys.save(chosen, entered);
                }
            } finally {
                Arrays.fill(entered, '\0');
            }
            if (chosen == KvasirProvider.LOCAL) {
                // a key is optional there; what makes it ready is the address
                Optional<String> notReady = chosen.notReady();
                onEdt(() -> {
                    if (notReady.isPresent()) {
                        refuseSetup(notReady.get());
                    } else {
                        lastRefusal = null;
                        setVerdict(SERVER_SET, RackStyle.LCD_TEXT);
                    }
                });
                return;
            }
            boolean has = KvasirKeys.hasKey(chosen);
            onEdt(() -> setVerdict(has
                    ? chosen.product().toUpperCase(Locale.ROOT) + " KEY SET — PRESS EXPLAIN"
                    : NO_KEY, RackStyle.LCD_TEXT));
        });
        keySave = task;
        return task;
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
        // the newest thing KVASIR said wins: a refusal or a failure after
        // the last answer is what the LCD is showing a piece of, and VIEW
        // shows the rest of THAT, not the answer before it
        String refusal = lastRefusal;
        if (refusal == null && convo != null && ctx != null) {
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
        String whole = refusal != null ? refusal : lastExplanation;
        // the same bound the conversation window keeps: a wrapped text area
        // lays out everything it is given on the paint thread
        String text = whole == null ? null : org.nmox.studio.rack.service.AskKvasirDialog.head(whole);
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
