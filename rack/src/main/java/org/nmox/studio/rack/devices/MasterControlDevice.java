package org.nmox.studio.rack.devices;

import java.awt.Color;
import java.awt.Dimension;
import org.nmox.studio.rack.model.RackDevice;
import org.nmox.studio.rack.model.Signal;
import org.nmox.studio.rack.model.SignalType;
import org.nmox.studio.rack.ui.controls.Led;
import org.nmox.studio.rack.ui.controls.RackButton;
import org.nmox.studio.rack.ui.controls.RackStyle;

/**
 * MAESTRO Master Control: the transport section. One big RUN button
 * fans a trigger out of four jacks at once - patch them into any
 * combination of devices to fire a whole pipeline; STOP ALL halts
 * every command-backed device in the rack - the ones that launched a
 * process (servers, builds, tunnels) - by killing it.
 */
public class MasterControlDevice extends RackDevice {

    private final Led pulseLed;

    public MasterControlDevice() {
        super("master", "MAESTRO", "MASTER CONTROL", new Color(240, 196, 25), 2);

        RackButton run = new RackButton("RUN SEQUENCE", RackStyle.GO);
        run.setPreferredSize(new Dimension(130, 48));
        place(run, 44, 48);

        RackButton stopAll = new RackButton("STOP ALL", RackStyle.STOP);
        stopAll.setPreferredSize(new Dimension(100, 48));
        place(stopAll, 188, 48);

        pulseLed = place(new Led("PULSE", new Color(240, 196, 25)), 304, 56);

        run.addActionListener(e -> PRESS.post(this::runSequence));
        stopAll.addActionListener(e -> {
            if (getRack() != null) {
                // async: this button lives on the EDT and panic() can block
                // ~2.5s per stubborn device (ledger item 15); the shared
                // in-flight guard also keeps MAESTRO and the toolbar's Stop
                // All from stacking redundant kill passes on each other
                getRack().stopAllAsync(null);
            }
        });

        addOutPort("trig1", "TRIG 1", SignalType.TRIGGER);
        addOutPort("trig2", "TRIG 2", SignalType.TRIGGER);
        addOutPort("trig3", "TRIG 3", SignalType.TRIGGER);
        addOutPort("trig4", "TRIG 4", SignalType.TRIGGER);
    }

    /** The lane RUN SEQUENCE decides on: the decision reads the disk and may show the question. */
    private static final org.openide.util.RequestProcessor PRESS =
            new org.openide.util.RequestProcessor("rack-master-press", 1);

    /** Test hook: returns when every RUN SEQUENCE pressed so far has been decided. */
    static void awaitPresses() {
        PRESS.post(() -> {
        }).waitFinished();
    }

    /** The built-in devices share one trust seam, so one test switch covers every one of them. */
    @Override
    protected boolean askTrust(java.io.File folder) {
        return CommandDevice.trustCheck.test(folder);
    }

    /**
     * RUN SEQUENCE is the person's own press on everything it starts
     * (3.17.0): the folder is asked about ONCE, here, before a trigger
     * leaves, and a Keep Safe refuses the whole run in one sentence. Until
     * then the triggers went out unasked and each device they reached
     * asked for itself, as something a cable had started: once per device,
     * and after one Keep Safe never again that session, so the next RUN
     * SEQUENCE did nothing and said nothing.
     *
     * <p>Nothing is asked in a folder already trusted, and nothing in the
     * home folder or the default workspace, which are never asked about:
     * there each device it reaches says for itself whether it starts.
     */
    void runSequence() {
        org.nmox.studio.rack.service.SpokenRefusal.pressed(); // what its devices refuse is this press's answer
        java.io.File aimed = projectDir();
        if (aimed != null && !org.nmox.studio.rack.service.WorkspaceTrust.neverOffered(aimed)
                && !org.nmox.studio.rack.service.WorkspaceTrust.whileAsking(aimed, () -> answered(aimed))) {
            return; // the question says on the status line that nothing was started, and where
        }
        fireAll();
    }

    /** The run's two questions: the folder, and then what lies above it that its tools would take (3.23.0). */
    private boolean answered(java.io.File aimed) {
        if (!org.nmox.studio.rack.service.WorkspaceTrust.isTrusted(aimed)
                && !org.nmox.studio.rack.service.TrustAnswers.ask(aimed, this::askTrust)) {
            return false;
        }
        org.nmox.studio.rack.service.WorkspaceTrust.Start decided =
                org.nmox.studio.rack.service.WorkspaceTrust.start(aimed, true);
        return decided.answer() != org.nmox.studio.rack.service.WorkspaceTrust.StartAnswer.ABOVE
                || org.nmox.studio.rack.service.TrustAnswers.askAbove(decided.above(),
                        () -> org.nmox.studio.rack.service.WorkspaceTrust.requestTrust(aimed));
    }

    private void fireAll() {
        onEdt(() -> {
            pulseLed.setOn(true);
            javax.swing.Timer t = new javax.swing.Timer(350, e -> pulseLed.setOn(false));
            t.setRepeats(false);
            t.start();
        });
        emit("trig1", Signal.trigger());
        emit("trig2", Signal.trigger());
        emit("trig3", Signal.trigger());
        emit("trig4", Signal.trigger());
    }
}
