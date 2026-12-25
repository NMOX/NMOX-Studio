package org.nmox.studio.rack.devices;

import java.awt.Color;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;
import org.nmox.studio.rack.devices.PreflightPlan.Check;
import org.nmox.studio.rack.engine.CommandExecutor;
import org.nmox.studio.rack.model.Port;
import org.nmox.studio.rack.model.RackDevice;
import org.nmox.studio.rack.model.Signal;
import org.nmox.studio.rack.model.SignalType;
import org.nmox.studio.rack.ui.controls.LcdDisplay;
import org.nmox.studio.rack.ui.controls.Led;
import org.nmox.studio.rack.ui.controls.RackButton;
import org.nmox.studio.rack.ui.controls.RackStyle;

/**
 * PREFLIGHT Ship Check: "done" as a machine state instead of a
 * feeling. CHECK runs the whole readiness list - git clean, tests,
 * build, lint, audit - one LED per item, and the verdict LCD says
 * READY TO SHIP or names the blocker. Patch OK into LAUNCHPAD and
 * "you cannot deploy what isn't verified" stops being a policy
 * document and becomes a cable.
 */
public class PreflightDevice extends RackDevice {

    private static final Color OK = RackStyle.GO;
    private static final Color FAIL = RackStyle.STOP;
    private static final Color SOFT = RackStyle.MUTATE;

    private final LcdDisplay checklistLcd;
    private final LcdDisplay verdictLcd;
    private final Led runningLed;
    private final AtomicBoolean running = new AtomicBoolean();
    private volatile boolean stopRequested;

    /**
     * The USER's stop — the faceplate STOP, and (v2.74.0) the toolbar ■ /
     * RUNNING row / ⌘I through {@link #stopFromOutside}. PREFLIGHT runs
     * its own checklist loop and keeps its own verdict (RackDevice-based),
     * so the flag must be set on every user door or the verdict reads
     * FAILED after a stop.
     */
    private void stopByUser() {
        markStoppedByUser();
        stopProcess();
    }

    @Override
    protected void markStoppedByUser() {
        stopRequested = true;
    }

    @Override
    protected void stopFromOutside() {
        stopByUser();
    }

    public PreflightDevice() {
        super("preflight", "PREFLIGHT", "SHIP CHECK", new Color(126, 217, 87), 3);

        RackButton check = place(new RackButton("CHECK", RackStyle.GO), RackStyle.TRANSPORT_X, 52);
        check.setToolTipText("Run the readiness list: git clean, tests, build, lint, audit");
        RackButton stop = place(new RackButton("STOP", RackStyle.STOP), RackStyle.TRANSPORT_STOP_X, 52);
        runningLed = place(new Led("RUN", RackStyle.MUTATE), 180, 58);

        checklistLcd = place(new LcdDisplay(380, 6), 232, 34);
        checklistLcd.getAccessibleContext().setAccessibleName("checklist");
        verdictLcd = place(new LcdDisplay(240, 1), 630, 34);
        verdictLcd.getAccessibleContext().setAccessibleName("verdict");
        checklistLcd.appendLine("CHECK TO VERIFY READINESS");
        verdictLcd.setText("UNVERIFIED");
        verdictLcd.setToolTipText("the machine's opinion of whether you can ship");

        check.addActionListener(e -> primaryAction());
        stop.addActionListener(e -> stopByUser());

        addInPort("run", "RUN", SignalType.TRIGGER);
        addOutPort("ok", "OK", SignalType.TRIGGER);
        addOutPort("fail", "FAIL", SignalType.TRIGGER);
        addOutPort("done", "DONE", SignalType.TRIGGER);
        addOutPort("out", "OUT", SignalType.DATA);
    }

    @Override
    public void receive(Port in, Signal signal) {
        if ("run".equals(in.getId())) {
            check(); // the router's own thread: already off the event thread, and still marked as nobody's press
        }
    }

    @Override
    public void resume() {
        // a verdict is a measurement, not a service: nothing to resurrect
    }

    /** What the checklist says of a git check where git may not be started. */
    static final String NOT_CHECKED = " \u2014 NOT CHECKED, GIT CANNOT READ THIS REPOSITORY";

    /** The built-in devices share one trust seam, so one test switch covers every one of them. */
    @Override
    protected boolean askTrust(java.io.File folder) {
        return CommandDevice.trustCheck.test(folder);
    }

    /** The folder this run was decided for; every check of the run starts there, whatever is aimed by then. */
    private volatile java.io.File runDir;

    /** The lane CHECK decides on: planning the checklist reads the disk, and the decision may ask git. */
    private static final org.openide.util.RequestProcessor PRESS =
            new org.openide.util.RequestProcessor("rack-preflight-press", 1);

    /** Test hook: returns when every CHECK pressed so far has been decided. */
    static void awaitPresses() {
        PRESS.post(() -> {
        }).waitFinished();
    }

    /** CHECK, from the button: off the event thread (3.17.0; it planned and decided on it until then). */
    private void primaryAction() {
        PRESS.post(this::check);
    }

    /**
     * The folder the checklist is planned for and runs in: the aimed
     * project. With the rack at the home folder or the default workspace it
     * is the folder one level down that holds the manifest, when there is
     * one, and the question is about THAT folder: its files are what would
     * run. Until 3.17.0 the plan was made from a manifest found one level
     * down and then run in the folder above, unasked; measured, a
     * {@code bunfig.toml} in a folder beneath the default workspace planned
     * {@code bun test} for the workspace, and that folder's test file ran.
     */
    static java.io.File checkDir(java.io.File aimed) {
        if (!org.nmox.studio.rack.service.WorkspaceTrust.neverOffered(aimed)) {
            return aimed;
        }
        return ProjectInspector.kindDir(aimed, ProjectInspector.detectKind(aimed));
    }

    void check() {
        if (!running.compareAndSet(false, true)) {
            return; // one preflight at a time
        }
        stopRequested = false;
        final java.io.File dir = checkDir(projectDir());
        runDir = dir;
        List<Check> checks = PreflightPlan.forProject(dir);
        // The checklist IS the project's own code: `npm test`, `cargo test`,
        // `forge test`. Until 3.17.0 it ran with nobody asked, because this
        // device reaches the engine's exec without CommandDevice.launch,
        // where the question used to live. Decided once, before the first
        // check, so a refusal reads as a refusal and not as six failed checks.
        String refused = checks.isEmpty() ? null : refusal(dir);
        if (refused != null) {
            running.set(false);
            sayRefusal(refused);
            onEdt(() -> {
                checklistLcd.clear();
                checklistLcd.appendLine(refused, SOFT);
                verdictLcd.setTextColor(RackStyle.LCD_AMBER);
                verdictLcd.setText(UNTRUSTED.equals(refused) ? "UNVERIFIED \u2014 NEEDS TRUST" : "UNVERIFIED");
            });
            // a pipeline waiting on this verdict hears that there is none: a
            // refusal is a verdict on the patch bay, as CommandDevice.refuseLaunch
            // has it (a QUORUM wired on DONE waited forever on a silent one).
            // In a folder nobody trusted it travels nowhere (Rack.cablesCarry).
            emit("fail", Signal.trigger(false));
            emit("done", Signal.trigger(false));
            return;
        }
        onEdt(() -> {
            runningLed.setBlinking(true);
            checklistLcd.clear();
            verdictLcd.setTextColor(RackStyle.LCD_AMBER);
            verdictLcd.setText("CHECKING…");
            if (checks.isEmpty()) {
                checklistLcd.appendLine("NOTHING TO CHECK — NO TOOLCHAIN, NO REPO", SOFT);
            }
        });
        if (checks.isEmpty()) {
            finish(true, 0, 0);
            return;
        }
        runCheck(checks, 0, 0, 0);
    }

    private void runCheck(List<Check> checks, int index, int failures, int warnings) {
        if (stopRequested || index >= checks.size()) {
            finish(!stopRequested && failures == 0, failures, warnings);
            return;
        }
        Check check = checks.get(index);
        if (CommandProbe.isGit(check.command())
                && !org.nmox.studio.rack.service.WorkspaceTrust.gitMayRun(runDir)) {
            // the checklist saw a .git folder and git has no repository to work
            // in here: it is damaged, of a format or an owner git does not
            // accept, or git is not installed. (A repository nobody trusted was
            // refused above, with the whole run.) Not checked is said, and
            // counted as an advisory: it is not a pass.
            onEdt(() -> checklistLcd.appendLine("! " + check.name() + NOT_CHECKED, SOFT));
            emit("out", Signal.data("preflight " + check.name() + ": not checked"));
            runCheck(checks, index + 1, failures, warnings + 1);
            return;
        }
        onEdt(() -> checklistLcd.appendLine("· " + check.name() + " …"));
        StringBuilder output = new StringBuilder();
        // decided once, in primaryAction, for the whole checklist
        execDecided(check.command(), Map.of(), runDir, line -> {
            if (output.length() < 20_000) {
                output.append(line).append('\n');
            }
        }, code -> {
            boolean passed = PreflightPlan.passed(check, code, output.toString());
            boolean soft = check.soft();
            onEdt(() -> {
                // rewrite the pending line with the verdict
                replaceLastLine(check.name(), passed, soft, output.toString());
            });
            emit("out", Signal.data("preflight " + check.name() + ": "
                    + (passed ? "ok" : soft ? "warn" : "FAIL")));
            runCheck(checks, index + 1,
                    failures + (!passed && !soft ? 1 : 0),
                    warnings + (!passed && soft ? 1 : 0));
        });
    }

    private void replaceLastLine(String name, boolean passed, boolean soft, String output) {
        // LcdDisplay has no line replace; append the verdict line instead -
        // the scroll reads like a checklist completing
        if (passed) {
            checklistLcd.appendLine("✓ " + name, OK);
        } else if (soft) {
            checklistLcd.appendLine("! " + name + " — ADVISORY", SOFT);
        } else {
            String hint = firstUsefulLine(output);
            checklistLcd.appendLine("✗ " + name + (hint.isEmpty() ? "" : " — " + hint), FAIL);
        }
    }

    static String firstUsefulLine(String output) {
        for (String line : output.split("\n")) {
            String t = line.strip();
            if (!t.isEmpty() && !t.startsWith(">") && !t.startsWith("$")) {
                return t.length() > 40 ? t.substring(0, 40) + "…" : t;
            }
        }
        return "";
    }

    private void finish(boolean ready, int failures, int warnings) {
        running.set(false);
        onEdt(() -> {
            runningLed.setBlinking(false);
            runningLed.setOn(false);
            if (stopRequested) {
                verdictLcd.setTextColor(RackStyle.LCD_AMBER);
                verdictLcd.setText("STOPPED");
                return;
            }
            if (ready) {
                verdictLcd.setTextColor(RackStyle.LCD_TEXT);
                verdictLcd.setText(warnings == 0 ? "READY TO SHIP"
                        : "READY (" + warnings + " ADVISORY)");
            } else {
                verdictLcd.setTextColor(new Color(255, 90, 80));
                verdictLcd.setText("NOT READY — " + failures + " BLOCKER"
                        + (failures == 1 ? "" : "S"));
            }
        });
        if (stopRequested) {
            return;
        }
        emit(ready ? "ok" : "fail", Signal.trigger(ready));
        emit("done", Signal.trigger(ready));
    }
}
