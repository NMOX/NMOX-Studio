package org.nmox.studio.rack.model;

import org.nmox.studio.core.util.PlainText;
import org.nmox.studio.core.spi.LiveRuns;
import java.awt.Color;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Point;
import java.awt.RadialGradientPaint;
import java.awt.geom.Ellipse2D;
import java.io.File;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import java.util.function.IntConsumer;
import java.util.function.Supplier;
import javax.swing.JPanel;
import javax.swing.SwingUtilities;
import org.nmox.studio.rack.engine.CommandExecutor;
import org.nmox.studio.rack.ui.controls.Knob;
import org.nmox.studio.rack.ui.controls.LcdDisplay;
import org.nmox.studio.rack.ui.controls.RackStyle;
import org.nmox.studio.rack.ui.controls.ToggleSwitch;

/**
 * Base class for every rack device. A device is simultaneously its own
 * Swing component: it paints a hardware faceplate on the front and a
 * jack field on the back, and hosts its control-surface children
 * (knobs, buttons, switches...) when the rack faces forward.
 *
 * <p>To assistive technology a device is a named group (3.4): its name is
 * the bus title a listener hears everywhere else ("SOLDER", "SOLDER ·2"),
 * its description is the tagline followed by its cables in words, so a
 * STOP button is heard as SOLDER's STOP and a patch is audible without
 * flipping the rack.
 */
@org.openide.util.NbBundle.Messages({
    "# {0} - the device's tagline, {1} - its cables in words",
    "RackDevice_a11yCabled={0}. Cables: {1}",
    "# {0} - this device's output jack, {1} - the device at the other end, {2} - its input jack",
    "RackDevice_a11yCableOut={0} → {1} {2}",
    "# {0} - this device's input jack, {1} - the device at the other end, {2} - its output jack",
    "RackDevice_a11yCableIn={0} ← {1} {2}",
    "# between two cables in the list",
    "RackDevice_a11yCableJoin=; "
})
public abstract class RackDevice extends JPanel {

    private final String typeId;
    private final String title;
    private final String tagline;
    private final Color accent;
    private final int units;
    private final List<Port> ports = new java.util.concurrent.CopyOnWriteArrayList<>(); // a missing device gets its jacks in the rack
    private final Map<String, Supplier<String>> paramGetters = new LinkedHashMap<>();
    private final Map<String, Consumer<String>> paramSetters = new LinkedHashMap<>();
    /** Every key persisted through the ToggleSwitch overloads, in registration order. */
    private final java.util.Set<String> toggleKeys = new java.util.LinkedHashSet<>();
    /** The subset whose restore STARTS something; see {@link #paramSelfStarting}. */
    private final java.util.Set<String> selfStartingKeys = new java.util.LinkedHashSet<>();

    private Rack rack;
    private boolean front = true;
    /** Recent signal per port, for the front patch-bay strip. */
    private final java.util.Map<Port, Long> portActivity = new java.util.concurrent.ConcurrentHashMap<>();
    private final Rack.Listener bayListener = new Rack.Listener() {
        @Override
        public void signalTravelled(org.nmox.studio.rack.model.Cable cable) {
            boolean mine = false;
            if (cable.getFrom().getDevice() == RackDevice.this) {
                portActivity.put(cable.getFrom(), System.currentTimeMillis());
                mine = true;
            }
            if (cable.getTo().getDevice() == RackDevice.this) {
                portActivity.put(cable.getTo(), System.currentTimeMillis());
                mine = true;
            }
            if (mine) {
                onEdt(() -> {
                    repaint();
                    javax.swing.Timer fade = new javax.swing.Timer(450, e -> repaint());
                    fade.setRepeats(false);
                    fade.start();
                });
            }
        }

        @Override
        public void cablesChanged() {
            onEdt(() -> {
                repaint();
                announceCables();
            });
        }
    };
    private int inPortCount;
    private int outPortCount;
    private volatile CommandExecutor.Handle running;
    /**
     * True after {@link #dispose()}, cleared by {@link #attach} — undo of a
     * remove re-attaches the SAME instance, so a permanent flag would leave
     * undo-restored devices dead. While set, queued signals and exec launches
     * are refused: a trigger delivered after removal must never start a
     * process inside a deleted device.
     */
    private volatile boolean disposed;

    protected RackDevice(String typeId, String title, String tagline, Color accent, int units) {
        this.typeId = typeId;
        this.title = title;
        this.tagline = tagline;
        this.accent = accent;
        this.units = units;
        setLayout(null);
        setOpaque(true);
        int h = units * RackStyle.UNIT;
        Dimension size = new Dimension(RackStyle.RACK_WIDTH, h);
        setPreferredSize(size);
        setMinimumSize(size);
        setMaximumSize(size);
        setSize(size);
        javax.swing.ToolTipManager.sharedInstance().registerComponent(this);
    }

    // ---- identity ----

    /**
     * This device's identity in a saved patch (3.4): minted once, written
     * beside its type, and read back by {@link RackIO#fromJson} so a cable
     * can name the DEVICE it was patched to rather than a slot or a type. Two
     * PURITYs share a type and a title — only this tells them apart after a
     * teammate's edit moves the slots under a cable.
     */
    private String uid = java.util.UUID.randomUUID().toString();

    /** The identity {@link RackIO} saves for this device; never null. */
    public String getUid() {
        return uid;
    }

    /** Restores a saved identity; package-private because only a patch load may. */
    void setUid(String uid) {
        this.uid = uid;
    }

    public String getTypeId() {
        return typeId;
    }

    public String getTitle() {
        return title;
    }

    public Color getAccent() {
        return accent;
    }

    public int getUnits() {
        return units;
    }

    // ---- lifecycle ----

    void attach(Rack rack) {
        // re-attach (undo of a remove) brings the same instance back to life
        disposed = false;
        this.rack = rack;
        if (busName == null) {
            busName = uniqueBusName();
        }
        rack.addListener(bayListener);
        onAttached();
    }

    /**
     * The name this device's output travels under — the Output tab, the
     * monitor bus, and the flight recorder all key on it. The bare title
     * collided: two SOLDERs merged their timelines and duration stats
     * into one phantom device. The first instance keeps the plain title
     * (existing journals stay continuous); later same-title instances
     * get " ·2", " ·3"… Assigned once at first attach and kept for the
     * instance's life, so undo re-attach never renames a running lane.
     */
    protected final String busName() {
        return busName != null ? busName : title;
    }

    private String busName;

    /**
     * The name this device is known by on the bus, in the flight recorder
     * and to assistive technology: the title, or "TITLE ·2" for a later
     * instance of the same device.
     */
    public final String getBusName() {
        return busName();
    }

    private String uniqueBusName() {
        java.util.Set<String> taken = new java.util.HashSet<>();
        for (RackDevice d : rack.getDevices()) {
            if (d != this && d.busName != null) {
                taken.add(d.busName);
            }
        }
        String candidate = title;
        for (int n = 2; taken.contains(candidate); n++) {
            candidate = title + " ·" + n;
        }
        return candidate;
    }

    /** Called once the device is in a rack; project dir is available now. */
    protected void onAttached() {
    }

    /** Called when the rack's project directory changes. */
    public void projectChanged(File dir) {
    }

    /**
     * Called on the rack router thread when project manifests changed on
     * disk (coalesced; see {@code ManifestPulse}). Overriders check the
     * batch for THEIR files, do file work via {@link #offEdt}, marshal UI
     * via {@link #onEdt}, and stay idempotent: a reload that finds
     * nothing new must not fire knob/option events.
     */
    public void manifestChanged(java.util.List<java.nio.file.Path> changed) {
    }

    /**
     * The manifest file this device is configured from, when it exists —
     * the "Open package.json" faceplate context action reads this.
     * Devices not backed by a manifest return empty.
     */
    public java.util.Optional<File> primaryManifest() {
        return java.util.Optional.empty();
    }

    /** Kill any running process and release resources. */
    public void dispose() {
        disposed = true;
        if (rack != null) {
            rack.removeListener(bayListener);
        }
        stopProcess();
    }

    /** True after dispose() until a re-attach (undo of remove) revives it. */
    public final boolean isDisposed() {
        return disposed;
    }

    public Rack getRack() {
        return rack;
    }

    protected File projectDir() {
        return rack != null ? rack.getProjectDir() : new File(System.getProperty("user.home"));
    }

    // ---- ports ----

    protected Port addInPort(String id, String label, SignalType type) {
        Port p = new Port(this, id, label, Port.Direction.IN, type);
        inPortCount++;
        ports.add(p);
        relayoutJacks();
        return p;
    }

    protected Port addOutPort(String id, String label, SignalType type) {
        Port p = new Port(this, id, label, Port.Direction.OUT, type);
        outPortCount++;
        ports.add(p);
        relayoutJacks();
        return p;
    }

    /**
     * The rear jack pitch: 82px until a jack-heavy device (a console's
     * base ports + serve family) would collide the INPUTS and OUTPUTS
     * groups in the middle — then the pitch compresses uniformly so
     * both groups and every label keep clear air (the v1.90.0 live
     * drive's "ENABSERVING" crowding, fixed in v1.93.1).
     */
    int jackPitch() {
        int usable = RackStyle.RACK_WIDTH - 2 * RackStyle.EAR_WIDTH - 104 - 24;
        int total = Math.max(1, inPortCount + outPortCount);
        return Math.min(82, usable / total);
    }

    /** Ports place incrementally, but the pitch depends on the final
     *  count — every add re-lays the whole row. */
    private void relayoutJacks() {
        int h = getPreferredSize().height;
        int pitch = jackPitch();
        int in = 0, out = 0;
        for (Port q : ports) {
            if (q.getDirection() == Port.Direction.IN) {
                q.setLocation(RackStyle.EAR_WIDTH + 52 + in++ * pitch, h - 44);
            } else {
                q.setLocation(RackStyle.RACK_WIDTH - RackStyle.EAR_WIDTH - 52 - out++ * pitch, h - 44);
            }
        }
    }

    public List<Port> getPorts() {
        return new ArrayList<>(ports);
    }

    public Port getPort(String id) {
        for (Port p : ports) {
            if (p.getId().equals(id)) {
                return p;
            }
        }
        return null;
    }

    /** Hit-test a back-view point against the jack field. */
    public Port portAt(Point pt) {
        for (Port p : ports) {
            int dx = pt.x - p.getX(), dy = pt.y - p.getY();
            if (dx * dx + dy * dy <= 16 * 16) {
                return p;
            }
        }
        return null;
    }

    @Override
    public String getToolTipText(java.awt.event.MouseEvent e) {
        if (front && e.getY() > getHeight() - 20
                && e.getX() > getWidth() - RackStyle.EAR_WIDTH - 20 - getPorts().size() * 12) {
            long cabled = rack == null ? 0
                    : getPorts().stream().filter(p -> !rack.cablesAt(p).isEmpty()).count();
            return "<html><b>Patch bay</b> — " + cabled + " of " + getPorts().size()
                    + " ports cabled<br>Press Tab to flip the rack and patch</html>";
        }
        if (!front) {
            Port p = portAt(e.getPoint());
            if (p != null) {
                boolean in = p.getDirection() == Port.Direction.IN;
                return "<html><b>" + PlainText.escape(p.getLabel()) + "</b> &mdash; " + p.getType()
                        + (in ? " input" : " output")
                        + "<br>Drag a cable to a matching " + (in ? "output" : "input")
                        + " jack; right-click to unplug</html>";
            }
            return null;
        }
        return super.getToolTipText(e);
    }

    /**
     * Rack tips wear the phosphor face — see
     * {@link org.nmox.studio.rack.ui.controls.RackStyle#phosphorTip}.
     */
    @Override
    public javax.swing.JToolTip createToolTip() {
        return org.nmox.studio.rack.ui.controls.RackStyle.phosphorTip(super.createToolTip());
    }

    // ---- signals ----

    /** Emits a signal from one of this device's output ports. */
    protected void emit(String portId, Signal signal) {
        if (rack != null) {
            Port p = getPort(portId);
            if (p != null) {
                rack.emit(p, signal);
            }
        }
    }

    /**
     * Receives a signal on an input port. Runs on the rack router thread;
     * use SwingUtilities.invokeLater for UI mutations.
     */
    public void receive(Port in, Signal signal) {
    }

    // ---- command execution ----

    /**
     * Runs a tool command in the project directory with rack env applied.
     * Only one process per device at a time; a second call stops the first.
     */
    protected void exec(List<String> command, Consumer<String> onLine, IntConsumer onExit) {
        exec(command, Map.of(), onLine, onExit);
    }

    /** Like {@link #exec} with additional environment for this launch only. */
    protected void exec(List<String> command, Map<String, String> extraEnv,
            Consumer<String> onLine, IntConsumer onExit) {
        exec(command, extraEnv, projectDir(), onLine, onExit);
    }

    /**
     * Off-EDT lane pool for dotenv loads and the fork itself (ledger 41,
     * closed v1.57.0): every device's RUN button used to read .env files
     * and call ProcessBuilder.start() on the EDT — a wedged or
     * network-mounted project dir froze the UI on the exact gesture the
     * rack exists for. Wide enough that one stuck mount can't starve the
     * other devices' launches; interruptible daemons so it never pins
     * shutdown.
     */
    private static final org.openide.util.RequestProcessor EXEC_RP =
            new org.openide.util.RequestProcessor("nmox-device-exec", 8, true);

    /**
     * Test seam for the exec lane. Production posts to {@link #EXEC_RP};
     * tests swap in a capturing executor to prove the spawn never runs on
     * the caller's thread and to step the pending lifecycle
     * deterministically.
     */
    static java.util.function.Consumer<Runnable> execLane = EXEC_RP::post;

    /**
     * Puts the exec lane back to production. Tests must restore through here
     * rather than writing a lane of their own.
     *
     * <p>Not tidiness — the reason is a measured defect. {@code AsyncExecTest}
     * used to restore by <i>inventing</i> a lane, posting to
     * {@code RequestProcessor.getDefault()} rather than to {@link #EXEC_RP},
     * with a comment saying "back to a real async lane". It is a real async
     * lane; it is not <i>this</i> one. Surefire reuses a fork per module, so
     * every rack test that ran afterwards spawned devices on the platform's
     * shared processor instead of the dedicated eight-wide
     * {@code nmox-device-exec} — quietly, and for as long as nobody read that
     * line. A production default that a test can spell is a production default
     * that will drift; there is one home for it now, and it is here.
     */
    static void resetExecLane() {
        execLane = EXEC_RP::post;
    }

    private static final java.util.concurrent.atomic.AtomicLong RUN_SEQ =
            new java.util.concurrent.atomic.AtomicLong();

    /**
     * This device's launch counter — the number a run takes when it begins.
     * A run is <i>superseded</i> once this has moved past it, which is the
     * rack's spelling of the law Contract Studio's Watch has kept since
     * v1.100.0: <b>a result belongs to the run that produced it.</b>
     *
     * <p>Ledger 18, and it needed no exotic timing to bite. {@link #exec}
     * ends the previous run with {@link CommandExecutor.Handle#kill()},
     * which is asynchronous — it TERMs a tree and returns — so the replaced
     * run's exit callback lands some time later, by which point the
     * replacement has already raised its own gates on the caller's thread.
     * Nothing downstream could tell the two apart: a stale exit reset the
     * faceplate to OK, withdrew the serving, dropped the SERVING gate and
     * fired {@code ok}/{@code done} at a pipeline whose server was still
     * up. On a serve device the damage was permanent, because the gate is
     * raised once at launch and nothing re-raises it.
     */
    private final java.util.concurrent.atomic.AtomicLong launchSeq =
            new java.util.concurrent.atomic.AtomicLong();

    /**
     * A run's completion, told whether it still owns the device.
     *
     * <p>The plain {@link IntConsumer} form of {@link #exec} keeps the
     * v1.57.0 contract exactly — <i>every</i> run reports, in every phase,
     * so a chain awaiting a step and the frozen Device SPI both hear what
     * they always heard. A caller that writes to state SHARED BETWEEN RUNS
     * (the faceplate, the serving registry, the gate and verdict jacks)
     * takes this form instead and says nothing when {@code superseded}.
     */
    @FunctionalInterface
    protected interface RunExit {

        /**
         * @param code the exit code, or -1 when no process ever existed
         * @param superseded true when a later launch on this device has
         *        already replaced the run this callback belongs to
         */
        void finished(int code, boolean superseded);
    }

    /**
     * A stop that arrives from OUTSIDE the faceplate — the toolbar ■, the
     * Workbench's RUNNING row, ⌘I (v2.74.0). The engine's default is the
     * internal cancel; CommandDevice overrides it with its user-stop so
     * the verdict reads STOPPED.
     */
    protected void stopFromOutside() {
        stopProcess();
    }

    /**
     * The flag half of a user's stop, alone (v2.75.0): the rack's Stop All
     * kills through the bounded {@link #panic()} and must not kill twice,
     * so it marks the verdict here and panics after. Devices that keep a
     * verdict override it; the engine's default is nothing.
     */
    protected void markStoppedByUser() {
    }

    /** What a launch that was refused for want of trust says, on the faceplate and down the line. */
    public static final String UNTRUSTED = "UNTRUSTED WORKSPACE \u2014 EXECUTION REFUSED";

    /**
     * The Workspace Trust question every device process waits behind.
     * Production asks the person ({@code WorkspaceTrust.requestTrustHere}:
     * a folder already trusted answers without a dialog). What lies above
     * the folder is the next look's question ({@link #decide}). Tests
     * replace it.
     */
    static java.util.function.Predicate<File> trustQuestion =
            org.nmox.studio.rack.service.WorkspaceTrust::requestTrustHere;

    /** Puts the trust question back to production. */
    static void resetTrustQuestion() {
        trustQuestion = org.nmox.studio.rack.service.WorkspaceTrust::requestTrustHere;
        org.nmox.studio.rack.service.TrustAnswers.forgetForTest(); // an answer given through a test's seam is not this session's
    }

    /**
     * What a device says when it is asked to start in the person's home
     * folder itself or the default workspace itself and is not one of the
     * few that may ({@code devices.OwnFolderStarts}). Nothing is asked
     * there: see {@link #refusal}.
     */
    public static final String OPEN_A_PROJECT = "NOTHING IS STARTED IN THIS FOLDER \u2014 OPEN A PROJECT:"
            + " FILE \u25b8 NEW PROJECT\u2026 OR FILE \u25b8 OPEN FOLDER\u2026";

    /** What a device says when a folder's name has a character in it that git cannot be told apart from its own. */
    public static final String RENAME_THE_FOLDER =
            "A FOLDER NAME HERE HAS A COLON OR A LINE BREAK IN IT \u2014 RENAME IT, THEN PRESS AGAIN";

    /** What a device says when its folder is a link that leads nowhere, or cannot be read. */
    public static final String CANNOT_BE_READ = "THIS FOLDER CANNOT BE READ \u2014 NOTHING IS STARTED";

    /** What a press on the event thread says when the answer was not ready in the short wait allowed there. */
    public static final String STILL_CHECKING = "STILL CHECKING THIS FOLDER \u2014 PRESS AGAIN";

    /** What a device says when git was silent, or answered in a shape that cannot be read. */
    public static final String GIT_DID_NOT_SAY =
            "GIT DID NOT SAY WHERE THIS FOLDER\u2019S REPOSITORY IS \u2014 NOTHING IS STARTED, PRESS AGAIN";

    /** What a device says in a trusted folder when its tool would take files from a folder above that nobody was asked about. */
    public static final String FILES_ABOVE =
            "TOOLS HERE ALSO READ A FOLDER ABOVE THIS ONE, AND YOU HAVE NOT ALLOWED THAT \u2014 NOTHING IS STARTED";

    /** What a device says in a trusted folder whose repository (a worktree's, a pointer's) is kept somewhere that is not. */
    public static String repositoryKeptIn(File elsewhere) {
        return "THIS FOLDER\u2019S GIT REPOSITORY IS KEPT IN " + oneLine(elsewhere)
                + (org.nmox.studio.rack.service.WorkspaceTrust.neverOffered(elsewhere)
                        ? ", WHICH IS NEVER TRUSTED AS A WHOLE \u2014 NOTHING IS STARTED"
                        : ", WHICH IS NOT TRUSTED \u2014 OPEN THAT FOLDER AND TRUST IT");
    }

    /** What a device says after Keep Safe for the repository its folder is part of. */
    public static String partOfRepository(File top) {
        return "THIS FOLDER IS PART OF THE GIT REPOSITORY AT " + oneLine(top)
                + ", WHICH IS NOT TRUSTED \u2014 NOTHING IS STARTED";
    }

    /** A path as one line of a read-out: a folder's name is a stranger's text. */
    private static String oneLine(File folder) {
        return folder.getPath().replaceAll("\\p{Cntrl}", " ");
    }

    /** What {@link #refusal} last decided on, for a device that says more about it (the git device). */
    protected final org.nmox.studio.core.trust.TrustRule.Start lastDecision() {
        return lastDecision;
    }

    private volatile org.nmox.studio.core.trust.TrustRule.Start lastDecision;

    /** Whether a process may be started in {@code workingDir} now: {@link #refusal} with nothing to say. */
    protected final boolean mayStartIn(File workingDir) {
        return refusal(workingDir) == null;
    }

    /**
     * Why a process may NOT be started in {@code workingDir} now, in the
     * words the device shows, or null when it may: THE decision, one per
     * press, made by whoever is about to start something and before
     * anything of the last run is touched (3.17.0).
     *
     * <p>Until 3.17.0 the question lived in {@code CommandDevice.launch},
     * beside the manifest check and skipped with it, and the spawn ledger
     * said {@link #exec} was reachable only through it. It was not.
     * PREFLIGHT ran {@code npm test} from here directly, the REPL's INSTALL
     * ran the command its saved patch carried, the git device staged with
     * {@code git add -A}, and a command device that needs no manifest (GIT,
     * TUNNEL, VITALS, BENCH, a static DEVSERVER, SSH, ANVIL) never asked.
     * Measured at the tool level in a hostile folder: {@code npx serve} ran
     * the folder's own {@code node_modules/.bin/serve}, {@code git status}
     * ran its {@code core.fsmonitor}, and {@code git commit} its hook.
     *
     * <p>The decision itself is {@code WorkspaceTrust.start}, the same for
     * every device, the ones a person dropped in included, and for every
     * door outside the rack. In its order. The folder's real path must be
     * inside a folder the person trusted. The home folder itself and the
     * default workspace itself are never asked about, because a yes there
     * would cover every clone beneath: a device on the measured list
     * starts, and every other says {@link #OPEN_A_PROJECT}. Anywhere else
     * the person is asked about {@link #folderToAsk}, the folder the
     * process starts in and whose {@code .env} is read into its
     * environment; or about the top folder of the git repository that
     * folder is part of, where that is wider, because a tool started in
     * part of a repository reads the whole repository's settings. Then
     * the repository git would use from the folder must be inside a
     * trusted folder too: a worktree of, or a pointer at, a repository
     * kept elsewhere says {@link #repositoryKeptIn} and nothing is asked,
     * since a yes to this folder would not change it. Last, the folders
     * above the trusted one: where a tool started here would take programs
     * or settings from one that nobody was asked about, the person is
     * asked about those files (3.23.0; the devices in {@code
     * devices.TakesNothingFromAbove} are not).
     *
     * <p>It is final: a device changes WHICH folder is asked about or
     * THROUGH WHICH seam, never whether.
     *
     * <p>A Keep Safe answer is remembered for the session
     * ({@code TrustAnswers}): a start that arrived down a cable is then
     * refused without the dialog, and a press asks again.
     */
    protected final String refusal(File workingDir) {
        Refused refused = decide(workingDir);
        lastRefused = refused;
        return refused == null ? null : refused.reason();
    }

    /**
     * Why nothing may start.
     *
     * @param reason what the faceplate shows
     * @param sentence the same for the status line, or null: the device's name and the reason
     * @param said whether the status line has it already: the question's own answer is said where it is given
     */
    private record Refused(String reason, String sentence, boolean said) {
    }

    private volatile Refused lastRefused;

    /**
     * Says a refusal in full on the status line, once per press (3.17.0). A
     * read-out holds about thirty characters: "NOTHING IS STARTED IN THIS
     * FOLD…" is where every one of these sentences was cut, and what to do
     * about it came after the cut. Every place a device shows a refusal
     * calls this.
     */
    protected final void sayRefusal(String reason) {
        Refused last = lastRefused;
        boolean decided = last != null && last.reason().equals(reason);
        if (decided && last.said()) {
            return;
        }
        org.nmox.studio.rack.service.SpokenRefusal.refused(
                decided && last.sentence() != null ? last.sentence() : getTitle() + ": " + reason,
                org.nmox.studio.rack.service.TrustAnswers.isRelayed());
    }

    private Refused decide(File workingDir) {
        File start = workingDir != null ? workingDir : projectDir();
        if (start == null) {
            return new Refused(UNTRUSTED, null, false);
        }
        return org.nmox.studio.rack.service.WorkspaceTrust.whileAsking(start, () -> decideIn(start));
    }

    private Refused decideIn(File start) {
        File assumed = null;
        boolean fresh = !org.nmox.studio.rack.service.TrustAnswers.isRelayed();
        boolean here = org.nmox.studio.rack.devices.TakesNothingFromAbove.allows(this);
        // each yes is followed by another look: the folder, the repository it is part of, what lies above
        for (int look = 0; look < 5; look++) {
            org.nmox.studio.core.trust.TrustRule.Start decided = here
                    ? org.nmox.studio.rack.service.WorkspaceTrust.startHereAssuming(start, fresh, assumed)
                    : org.nmox.studio.rack.service.WorkspaceTrust.startAssuming(start, fresh, assumed);
            lastDecision = decided;
            switch (decided.answer()) {
                case STARTS -> {
                    return null;
                }
                case NEVER -> {
                    return org.nmox.studio.rack.service.WorkspaceTrust.isOwnFolder(start)
                            && org.nmox.studio.rack.devices.OwnFolderStarts.allows(this)
                            ? null : refused(OPEN_A_PROJECT, start, decided);
                }
                case OUTSIDE -> {
                    return refused(repositoryKeptIn(decided.folder()), start, decided);
                }
                case UNSURE -> {
                    return refused(GIT_DID_NOT_SAY, start, decided);
                }
                case RENAME -> {
                    return refused(RENAME_THE_FOLDER, start, decided);
                }
                case GONE -> {
                    return refused(CANNOT_BE_READ, start, decided);
                }
                case NOT_YET -> {
                    return refused(STILL_CHECKING, start, decided);
                }
                case ABOVE -> {
                    if (!org.nmox.studio.rack.service.TrustAnswers.askAbove(decided.above(),
                            () -> org.nmox.studio.rack.service.WorkspaceTrust.requestTrust(start))) {
                        return new Refused(FILES_ABOVE, null, true); // said by the question, as below
                    }
                }
                default -> {
                    File ask = decided.folder();
                    boolean repository = decided.repository();
                    File own = folderToAsk(start);
                    boolean ownMayBeAsked = own != null
                            && !org.nmox.studio.rack.service.WorkspaceTrust.neverOffered(own);
                    if (ownMayBeAsked && (repository ? within(ask, own) : ask.equals(start))) {
                        // the folder the person was shown, where it already holds what the answer turns on
                        ask = own;
                        repository = false;
                    }
                    if (!org.nmox.studio.rack.service.TrustAnswers.ask(ask, this::askTrust)) {
                        // said by the question itself, now or when Keep Safe was pressed
                        return new Refused(repository ? partOfRepository(ask) : UNTRUSTED, null, true);
                    }
                    assumed = ask;
                }
            }
        }
        return refused(UNTRUSTED, start, lastDecision);
    }

    private static Refused refused(String reason, File start, org.nmox.studio.core.trust.TrustRule.Start decided) {
        return new Refused(reason, org.nmox.studio.rack.service.WorkspaceTrust.sentence(start, decided), false);
    }

    /** Asks the person about {@code folder}. A device family with a test seam of its own asks through it. */
    protected boolean askTrust(File folder) {
        return trustQuestion.test(folder);
    }

    /**
     * The folder a start in {@code workingDir} asks about. It is the aimed
     * project when the process starts inside it: that is the folder the
     * person was shown, its {@code .env} is read too, and a grant covers
     * its subfolders. A rack aimed at the home folder or the default
     * workspace is the exception, because everything is inside home: a
     * start in a folder beneath it asks about THAT folder, the one whose
     * files will run, so that nothing is ever asked or granted about home
     * itself. Outside the aimed project it is the working folder itself.
     *
     * <p>Never called for a start in one of the two own folders
     * themselves; {@link #refusal} has answered those.
     */
    protected File folderToAsk(File workingDir) {
        File aimed = projectDir();
        if (aimed == null || org.nmox.studio.rack.service.WorkspaceTrust.neverOffered(aimed)) {
            return workingDir;
        }
        return within(workingDir, aimed) ? aimed : workingDir;
    }

    /** Whether {@code folder} is {@code outer} or lies beneath it, on a path boundary. */
    protected static boolean within(File folder, File outer) {
        String f = folder.getAbsolutePath();
        String o = outer.getAbsolutePath();
        return f.equals(o) || f.startsWith(o.endsWith(File.separator) ? o : o + File.separator);
    }

    /** Full control: extra env and an explicit working directory. */
    protected void exec(List<String> command, Map<String, String> extraEnv, File workingDir,
            Consumer<String> onLine, IntConsumer onExit) {
        exec(command, extraEnv, workingDir, onLine,
                (code, superseded) -> onExit.accept(code));
    }

    /**
     * Full control, and the run is told whether it still owns the device
     * when it finishes — see {@link RunExit}.
     *
     * <p>This door asks ({@link #mayStartIn}), so a device that forgets the
     * question still cannot start a process without it. A refusal HERE can
     * only be said as a line and an exit of -1, which a caller cannot tell
     * from a failed run; a device that wants its refusal to read as a
     * refusal decides first and comes in through {@link #execDecided}.
     */
    protected void exec(List<String> command, Map<String, String> extraEnv, File workingDir,
            Consumer<String> onLine, RunExit onExit) {
        if (disposed) {
            // a queued trigger must not launch into a deleted device — and
            // a caller awaiting completion must still hear about it. No
            // launch was opened, so nothing can have superseded it.
            onExit.finished(-1, false);
            return;
        }
        String refused = refusal(workingDir);
        if (refused != null) {
            // Refused BEFORE a launch is opened: the run in flight, if any,
            // keeps the device, and nothing is read from the folder. The
            // refusal is said where this run's lines go, and the caller
            // still hears an exit.
            sayRefusal(refused);
            if (onLine != null) {
                try {
                    onLine.accept(refused);
                } catch (RuntimeException ignored) {
                    // a consumer that throws must not swallow the exit
                }
            }
            onExit.finished(-1, false);
            return;
        }
        execDecided(command, extraEnv, workingDir, onLine, onExit);
    }

    /**
     * Starts a process WITHOUT the trust question, for a caller that has
     * just asked it: {@code if (!mayStartIn(dir)) { say so; return; }} and
     * then this, with the same folder. One decision per press, about one
     * folder, made before the last run is stopped or its announcements are
     * cleared; asked again in here it could only be reported as a run that
     * failed (measured on the first cut of 3.17.0: FAIL [-1], a failure
     * toast and a LIVE lamp over no process).
     *
     * <p>Every caller is a row in {@code SpawnSiteTrustLedgerTest}, which
     * fails the build on a new one.
     */
    protected final void execDecided(List<String> command, Map<String, String> extraEnv, File workingDir,
            Consumer<String> onLine, IntConsumer onExit) {
        execDecided(command, extraEnv, workingDir, onLine, (code, superseded) -> onExit.accept(code));
    }

    /** {@link #execDecided(List, Map, File, Consumer, IntConsumer)}, and the run is told whether it still owns the device. */
    protected final void execDecided(List<String> command, Map<String, String> extraEnv, File workingDir,
            Consumer<String> onLine, RunExit onExit) {
        if (disposed) {
            onExit.finished(-1, false);
            return;
        }
        // Opened BEFORE the kill on the next line, not after: stopProcess()
        // ends the previous run asynchronously, so by the time that run's
        // exit lands it must already read as replaced. Numbering after the
        // kill would leave exactly the window this counter exists to close.
        final long mine = launchSeq.incrementAndGet();
        stopProcess();
        // Everything observable happens NOW, synchronously: the pending
        // handle is this run's identity, so isProcessRunning()/isLive()
        // answer true immediately (enableGate cannot double-launch),
        // stopProcess()/panic() on it work before, during, and after the
        // spawn, and a second exec cancels this one exactly like it used
        // to kill the live process. Only the expensive part — dotenv file
        // reads and the fork — rides the lane.
        PendingHandle pending = new PendingHandle();
        // the run joins the toolbar ■'s registry (v2.74.0 — the ■ is TOTAL
        // now: "stop every running command" includes the rack's; the
        // faceplate STOP stays). The outside stop routes through
        // stopFromOutside(), which CommandDevice answers with its own
        // user-stop so STOP reads STOPPED (v2.69.15), never OK/FAIL.
        String runId = "device:" + busName() + "#" + RUN_SEQ.incrementAndGet();
        String runLabel = getTitle() + " — " + (command.isEmpty() ? "?" : command.get(0));
        IntConsumer exitOnce = code -> {
            LiveRuns.remove(runId);
            if (running == pending) {
                running = null;
            }
            // the run always reports; only a run that still owns the device
            // may act on what it reports
            onExit.finished(code, launchSeq.get() != mine);
        };
        running = pending;
        LiveRuns.add(new LiveRuns.Run(runId, runLabel, this::stopFromOutside));
        // capture rack state on the calling thread; only file IO + spawn defer
        File root = rack != null ? rack.getProjectDir() : null;
        Map<String, String> overrides = rack != null ? rack.getEnvOverrides() : Map.of();
        boolean ownRackIsThePersons = rack != null && rack.isPatchVouched();
        execLane.accept(() -> {
            // dotenv first (project root, then the lane's own dir in a
            // monorepo), rack-wide overrides above it, per-launch extras
            // on top - the same file the dev's own tooling reads
            Map<String, String> env = new LinkedHashMap<>();
            // The aimed folder's .env and its rack's own variables reach the
            // process only where the decision covered the aimed folder. A
            // start somewhere else was decided about THAT folder, and an
            // untrusted folder's .env is never read into an environment:
            // GIT_CONFIG_COUNT in one is a program for git to run (measured).
            //
            // The home folder and the default workspace were decided about
            // by nobody: a device on the short list starts there unasked
            // because it takes nothing from the folder, and that has to
            // include this. Their .env is never read (3.17.0's review:
            // it reached ssh), and the rack's variables only where this
            // copy saved the rack, which makes them the person's own.
            boolean ownRoot = root != null && org.nmox.studio.rack.service.WorkspaceTrust.isOwnFolder(root);
            boolean rootDecided = root != null && !ownRoot && decisionCovers(workingDir, root);
            if (rootDecided) {
                env.putAll(org.nmox.studio.rack.engine.EnvFiles.load(root));
            }
            if (workingDir != null && !workingDir.equals(root)
                    && !org.nmox.studio.rack.service.WorkspaceTrust.isOwnFolder(workingDir)) {
                env.putAll(org.nmox.studio.rack.engine.EnvFiles.load(workingDir));
            }
            if (rootDecided || (ownRoot && ownRackIsThePersons)) {
                env.putAll(overrides);
            }
            env.putAll(extraEnv);
            if (pending.isCancelled()) {
                // stopped (or replaced, or disposed) before the spawn: no
                // process ever exists, but the exit contract still holds
                pending.markSkipped();
                exitOnce.accept(-1);
                return;
            }
            CommandExecutor.Handle real = CommandExecutor.run(busName(), workingDir, env,
                    command, onLine, exitOnce);
            if (!pending.resolve(real)) {
                // cancelled during the spawn window: the kill fires the
                // pump's exitOnce, exactly like killing a live run
                real.kill();
            }
        });
    }

    /**
     * Whether the decision made for a start in {@code workingDir} also
     * covered {@code root}, the aimed folder: it is one of the person's own
     * two folders, or the folder that was asked about holds it (the working
     * folder itself included), or a tool may be started in it as things
     * stand ({@code WorkspaceTrust.mayStartHere}: by its real path, so a link
     * that leads out of a trusted folder is not covered by its name).
     */
    private boolean decisionCovers(File workingDir, File root) {
        if (org.nmox.studio.rack.service.WorkspaceTrust.isOwnFolder(root)) {
            return true;
        }
        File asked = folderToAsk(workingDir != null ? workingDir : root);
        return within(root, asked)
                || org.nmox.studio.rack.service.WorkspaceTrust.mayStartHere(root);
    }

    /**
     * A run that has been requested but whose process may not exist yet.
     * Alive until cancelled or its real process dies; kill/killAndWait
     * work in every phase (before, during, after the spawn) so the
     * one-process-per-device and orphan guarantees hold unchanged.
     */
    private static final class PendingHandle implements CommandExecutor.Handle {

        private final Object lock = new Object();
        private CommandExecutor.Handle real;
        private boolean cancelled;
        private boolean skipped;

        boolean isCancelled() {
            synchronized (lock) {
                return cancelled;
            }
        }

        /** The spawn is being abandoned; unblocks bounded waiters. */
        void markSkipped() {
            synchronized (lock) {
                skipped = true;
                lock.notifyAll();
            }
        }

        /** Attaches the live process; false when cancelled meanwhile. */
        boolean resolve(CommandExecutor.Handle h) {
            synchronized (lock) {
                if (cancelled) {
                    return false;
                }
                real = h;
                lock.notifyAll();
                return true;
            }
        }

        @Override
        public void kill() {
            CommandExecutor.Handle h;
            synchronized (lock) {
                cancelled = true;
                h = real;
                lock.notifyAll();
            }
            if (h != null) {
                h.kill();
            }
        }

        @Override
        public void killAndWait(long graceMillis) {
            CommandExecutor.Handle h;
            long deadline = System.currentTimeMillis() + graceMillis;
            synchronized (lock) {
                cancelled = true;
                lock.notifyAll();
                // wait (bounded) for the lane to settle the spawn either
                // way; a fork stuck on a wedged mount can't be unblocked,
                // so shutdown gets the same bounded promise it had when
                // the fork ran on the caller
                while (real == null && !skipped) {
                    long left = deadline - System.currentTimeMillis();
                    if (left <= 0) {
                        break;
                    }
                    try {
                        lock.wait(left);
                    } catch (InterruptedException ex) {
                        Thread.currentThread().interrupt();
                        break;
                    }
                }
                h = real;
            }
            if (h != null) {
                h.killAndWait(graceMillis);
            }
        }

        @Override
        public boolean isAlive() {
            synchronized (lock) {
                if (cancelled || skipped) {
                    return false;
                }
                return real == null || real.isAlive();
            }
        }
    }

    protected boolean isProcessRunning() {
        CommandExecutor.Handle h = running;
        return h != null && h.isAlive();
    }

    protected void stopProcess() {
        CommandExecutor.Handle h = running;
        if (h != null) {
            running = null;
            h.kill();
        }
    }

    /**
     * Readiness-gated long-running: serve while the gate is high, stop
     * when it drops. Patch an upstream RUNNING/SERVING gate (HARBOR's
     * engine, a dev server) into a long-runner's ENABLE input and it
     * starts only once its dependency is up - DB → API → web ordering
     * by cable. A high edge while already running is ignored so the
     * gate never double-launches. Mirrors TEMPO's enable semantics.
     */
    protected void enableGate(boolean high, Runnable start, Runnable stop) {
        if (high) {
            if (!isProcessRunning()) {
                start.run();
            }
        } else {
            stop.run();
        }
    }

    /** True while this device has a tool process running. */
    public boolean isLive() {
        CommandExecutor.Handle h = running;
        return h != null && h.isAlive();
    }

    /**
     * Whether session resurrection should bring this device back after a
     * crash. Process devices tie it to {@link #isLive()}; timer devices
     * (TAIL following a log, TEMPO clocking) that carry no process
     * override this to report their armed switch, so a kill -9 mid-follow
     * comes back following.
     */
    public boolean isResumable() {
        return isLive();
    }

    /**
     * Re-fires this device's primary action - session resurrection
     * calls this to bring back what was running before the IDE died.
     * Devices without a primary action ignore it.
     */
    public void resume() {
    }

    /**
     * Emergency stop, callable from outside (STOP ALL, and the JVM
     * shutdown reaper). Kills synchronously with forced escalation:
     * shutdown hooks get no second chance, so neither do dev servers.
     */
    public void panic() {
        CommandExecutor.Handle h = running;
        if (h != null) {
            running = null;
            h.killAndWait(1_500);
        }
    }

    // ---- control placement & persistence ----

    /** Adds a control at fixed faceplate coordinates. */
    protected <T extends Component> T place(T comp, int x, int y) {
        comp.setLocation(x, y);
        comp.setSize(comp.getPreferredSize());
        add(comp);
        return comp;
    }

    protected void param(String key, Knob knob) {
        if (knob.getSelectedOption() != null) {
            paramGetters.put(key, () -> String.valueOf(knob.getSelectedIndex()));
            paramSetters.put(key, v -> knob.setSelectedIndex(Integer.parseInt(v)));
        } else {
            paramGetters.put(key, () -> String.valueOf(knob.getValue()));
            paramSetters.put(key, v -> knob.setValue(Double.parseDouble(v)));
        }
    }

    /**
     * Persists a switch that is a SETTING: restoring it on changes what the
     * NEXT press does (a flag on a command, an env var) and starts nothing.
     * A switch whose restore starts a timer, a watcher, a poll or a process
     * belongs to {@link #paramSelfStarting} instead — {@code SelfStartingLedgerTest}
     * classifies every (device, key) pair and fails on one nobody decided about.
     */
    protected void param(String key, ToggleSwitch toggle) {
        toggleKeys.add(key);
        paramGetters.put(key, () -> String.valueOf(toggle.isOn()));
        paramSetters.put(key, v -> toggle.setOn(Boolean.parseBoolean(v)));
    }

    /**
     * Persists a switch whose restore STARTS something by itself — REFLEX's
     * watcher, TEMPO's clock, TAIL's poll of a saved path. Same persistence
     * as {@link #param(String, ToggleSwitch)}; the difference is that the key
     * is declared, so a rack that arrives from another machine
     * ({@link RackShare#imported}) can set it off and count it, and the
     * receiver starts it by pressing it. The declaration lives HERE, beside
     * the switch, because a hand-kept list of key names elsewhere was one
     * device away from wrong (v2.176.0 shipped {@code armed}/{@code running}
     * and missed TAIL's {@code follow}).
     */
    protected void paramSelfStarting(String key, ToggleSwitch toggle) {
        param(key, toggle);
        selfStartingKeys.add(key);
    }

    /** Every state key backed by a switch, self-starting or not. */
    public java.util.Set<String> toggleKeys() {
        return java.util.Collections.unmodifiableSet(new java.util.LinkedHashSet<>(toggleKeys));
    }

    /** The switch keys whose restore starts something; a shared rack arrives with these off. */
    public java.util.Set<String> selfStartingKeys() {
        return java.util.Collections.unmodifiableSet(new java.util.LinkedHashSet<>(selfStartingKeys));
    }

    /**
     * Persists a stepped knob by option NAME rather than index - for
     * knobs whose option list is dynamic (npm scripts), where an index
     * is meaningless across projects. Reads legacy numeric values too.
     */
    protected void paramByName(String key, Knob knob) {
        paramGetters.put(key, () -> String.valueOf(knob.getSelectedOption()));
        paramSetters.put(key, knob::selectOption);
    }

    protected void param(String key, LcdDisplay lcd) {
        paramGetters.put(key, lcd::getText);
        paramSetters.put(key, lcd::setText);
        // the persistence key names the panel's purpose ("url", "glob") —
        // reuse it as the accessible name where the device set none, so
        // screen readers never meet an anonymous display
        if (lcd.getAccessibleContext().getAccessibleName() == null) {
            lcd.getAccessibleContext().setAccessibleName(key);
        }
    }

    public Map<String, String> getState() {
        Map<String, String> state = new LinkedHashMap<>();
        paramGetters.forEach((k, g) -> state.put(k, g.get()));
        return state;
    }

    /**
     * True on the thread on which {@link #applyState} is restoring saved
     * settings onto this device's controls, while it does. The platform
     * opens a project on a thread of its own, with the device already on
     * screen: what a person turns meanwhile, on the event thread, is a
     * gesture and is told as one. A control fires its change listeners when its value
     * moves, and during a restore those moves are not gestures — see
     * {@code ExtensionDevice}, which uses this to keep a plugin's callbacks
     * out of a patch load.
     *
     * <p>Built-ins deliberately do NOT consult it: a REFLEX saved armed is
     * meant to start watching when you load your own patch (v1.50.0), and a
     * shared rack has those switches turned off before it ever gets here
     * ({@code RackShare.imported}, by what each device declares).
     */
    protected final boolean isRestoringState() {
        return restoring == Thread.currentThread();
    }

    /** The thread that restores, or null. Each thread only looks for itself here, and sees its own writes. */
    private Thread restoring;

    /**
     * Called once at the end of a {@link #applyState} that actually set
     * something. The device is racked and its controls now show the saved
     * values — the moment {@link #onAttached} cannot serve, because a device
     * is racked before its state is applied.
     */
    protected void onStateRestored() {
    }

    public void applyState(Map<String, String> state) {
        boolean restored = false;
        restoring = Thread.currentThread();
        try {
            for (Map.Entry<String, String> e : state.entrySet()) {
                Consumer<String> setter = paramSetters.get(e.getKey());
                if (setter == null) {
                    continue;
                }
                try {
                    setter.accept(e.getValue());
                    restored = true;
                } catch (RuntimeException ignored) {
                    // stale or malformed patch value; keep the default
                }
            }
        } finally {
            // a throwing setter must not leave the device restoring forever,
            // which would swallow every later gesture's callbacks
            restoring = null;
        }
        if (restored) {
            onStateRestored();
        }
    }

    // ---- view flipping ----

    public boolean isFront() {
        return front;
    }

    public void setFront(boolean front) {
        if (this.front != front) {
            this.front = front;
            for (Component c : getComponents()) {
                c.setVisible(front);
            }
            repaint();
        }
    }

    /** The draggable grip on the faceplate (used for rack reordering). */
    public boolean isGrip(Point p) {
        return front && p.y < 24 && p.x > RackStyle.EAR_WIDTH && p.x < getWidth() - RackStyle.EAR_WIDTH;
    }

    // ---- painting ----

    @Override
    protected void paintComponent(Graphics gr) {
        Graphics2D g = (Graphics2D) gr.create();
        RackStyle.antialias(g);
        int w = getWidth(), h = getHeight();

        if (front) {
            RackStyle.paintFaceplate(g, w, h, accent);
            paintEars(g, h);
            // title block
            g.setFont(RackStyle.TITLE_FONT);
            g.setColor(RackStyle.SILKSCREEN);
            g.drawString(title, RackStyle.EAR_WIDTH + 14, 22);
            g.setFont(RackStyle.TINY_FONT);
            g.setColor(RackStyle.SILKSCREEN_DIM);
            g.drawString(tagline, RackStyle.EAR_WIDTH + 14, 34);
            // brand
            g.setFont(RackStyle.BRAND_FONT);
            g.setColor(accent.brighter());
            String brand = "NMOX";
            int bw = g.getFontMetrics().stringWidth(brand);
            g.drawString(brand, w - RackStyle.EAR_WIDTH - bw - 12, 20);
            paintFront(g, w, h);
            paintPatchBay(g, w, h);
        } else {
            RackStyle.paintBackPanel(g, w, h);
            paintEars(g, h);
            g.setFont(RackStyle.LABEL_FONT);
            g.setColor(RackStyle.SILKSCREEN_DIM);
            g.drawString(title + "  —  REAR", RackStyle.EAR_WIDTH + 14, 18);
            paintRearHardware(g, w, h);
            paintJackGroups(g, h);
            for (Port p : ports) {
                paintJack(g, p);
            }
            paintBack(g, w, h);
        }
        g.dispose();
    }

    private void paintEars(Graphics2D g, int h) {
        g.setColor(new Color(33, 33, 36));
        g.fillRect(0, 0, RackStyle.EAR_WIDTH, h);
        g.fillRect(getWidth() - RackStyle.EAR_WIDTH, 0, RackStyle.EAR_WIDTH, h);
        g.setColor(RackStyle.PANEL_EDGE);
        g.drawLine(RackStyle.EAR_WIDTH, 0, RackStyle.EAR_WIDTH, h);
        g.drawLine(getWidth() - RackStyle.EAR_WIDTH, 0, getWidth() - RackStyle.EAR_WIDTH, h);
        RackStyle.paintScrew(g, RackStyle.EAR_WIDTH / 2, 12);
        RackStyle.paintScrew(g, RackStyle.EAR_WIDTH / 2, h - 12);
        RackStyle.paintScrew(g, getWidth() - RackStyle.EAR_WIDTH / 2, 12);
        RackStyle.paintScrew(g, getWidth() - RackStyle.EAR_WIDTH / 2, h - 12);
    }

    /**
     * The hardware every real unit carries on its back: an IEC power
     * inlet with its fuse drawer, voltage silkscreen, and a serial
     * sticker. Pure decoration - but it is what makes the rear of the
     * rack read as GEAR rather than a diagram. 2U and up only; a 1U
     * back is all jacks.
     */
    private void paintRearHardware(Graphics2D g, int w, int h) {
        if (h < 2 * RackStyle.UNIT) {
            return;
        }
        int x = w - RackStyle.EAR_WIDTH - 96;
        int y = 10;
        // IEC C14 inlet: recessed black trapezoid with three pin slots
        g.setColor(new Color(16, 16, 18));
        g.fillRoundRect(x, y, 44, 30, 4, 4);
        g.setColor(new Color(70, 71, 75));
        g.drawRoundRect(x, y, 44, 30, 4, 4);
        g.setColor(new Color(8, 8, 9));
        g.fillRoundRect(x + 5, y + 5, 34, 20, 6, 6);
        g.setColor(new Color(170, 172, 176));
        g.fillRect(x + 11, y + 12, 4, 8);   // L
        g.fillRect(x + 20, y + 9, 4, 8);    // E
        g.fillRect(x + 29, y + 12, 4, 8);   // N
        // fuse drawer beneath the inlet
        g.setColor(new Color(30, 30, 33));
        g.fillRoundRect(x + 50, y + 6, 26, 12, 3, 3);
        g.setColor(new Color(8, 8, 9));
        g.drawRoundRect(x + 50, y + 6, 26, 12, 3, 3);
        g.setFont(RackStyle.TINY_FONT);
        g.setColor(RackStyle.SILKSCREEN_DIM);
        g.drawString("FUSE T1A", x + 50, y + 30);
        g.drawString("100-240V~ 50/60Hz", x - 110, y + 12);
        // serial sticker: pale label, barcode, number from the type id
        int sx = x - 110, sy = y + 18;
        g.setColor(new Color(214, 211, 196));
        g.fillRect(sx, sy, 96, 20);
        g.setColor(new Color(20, 20, 22));
        int bar = sx + 4;
        int seed = typeId.hashCode();
        while (bar < sx + 64) {
            int bw = 1 + Math.floorMod(seed >> (bar % 13), 3);
            g.fillRect(bar, sy + 2, bw, 7); // clear of the number under it
            bar += bw + 2;
        }
        g.setFont(RackStyle.TINY_FONT);
        g.drawString("S/N " + String.format("%07d", Math.floorMod(seed, 10_000_000)),
                sx + 4, sy + 18);
    }

    private void paintJackGroups(Graphics2D g, int h) {
        if (inPortCount > 0) {
            int wBox = inPortCount * jackPitch() + 20;
            RackStyle.paintGroup(g, RackStyle.EAR_WIDTH + 10, h - 84, wBox, 74, "INPUTS");
        }
        if (outPortCount > 0) {
            int wBox = outPortCount * jackPitch() + 20;
            RackStyle.paintGroup(g, RackStyle.RACK_WIDTH - RackStyle.EAR_WIDTH - 10 - wBox, h - 84, wBox, 74, "OUTPUTS");
        }
    }

    private void paintJack(Graphics2D g, Port p) {
        int x = p.getX(), y = p.getY();
        // hex flange
        var hex = new java.awt.Polygon();
        for (int i = 0; i < 6; i++) {
            double a = Math.PI / 6 + i * Math.PI / 3;
            hex.addPoint((int) (x + Math.cos(a) * 13), (int) (y + Math.sin(a) * 13));
        }
        g.setColor(new Color(58, 59, 63));
        g.fill(hex);
        g.setColor(new Color(10, 10, 12));
        g.draw(hex);
        // socket
        g.setPaint(new RadialGradientPaint(x, y, 9f,
                new float[]{0f, 0.7f, 1f},
                new Color[]{new Color(5, 5, 6), new Color(25, 25, 28), new Color(70, 71, 75)}));
        g.fill(new Ellipse2D.Float(x - 9, y - 9, 18, 18));
        // colored type ring so patchable jacks are visually matched
        g.setColor(p.getType().cableColor(0));
        g.draw(new Ellipse2D.Float(x - 9, y - 9, 18, 18));

        g.setFont(RackStyle.TINY_FONT);
        g.setColor(p.getDirection() == Port.Direction.IN ? RackStyle.SILKSCREEN : RackStyle.LCD_AMBER);
        int lw = g.getFontMetrics().stringWidth(p.getLabel());
        g.drawString(p.getLabel(), x - lw / 2, y + 26);
    }

    /**
     * The patch bay: one mini-LED per port along the bottom-right of the
     * faceplate. Dim = nothing cabled, steady = cabled, bright flash = a
     * signal just passed. The rack's wiring stays visible - and visibly
     * ALIVE - without ever flipping it around.
     */
    private void paintPatchBay(Graphics2D g, int w, int h) {
        if (ports.isEmpty() || rack == null) {
            return;
        }
        long now = System.currentTimeMillis();
        int cell = 12;
        int x0 = w - RackStyle.EAR_WIDTH - 14 - ports.size() * cell;
        int y = h - 13;
        g.setFont(RackStyle.TINY_FONT);
        g.setColor(RackStyle.SILKSCREEN_DIM);
        String label = "PATCH";
        g.drawString(label, x0 - g.getFontMetrics().stringWidth(label) - 8, y + 8);
        for (int i = 0; i < ports.size(); i++) {
            Port p = ports.get(i);
            Color c = p.getType().cableColor(0);
            boolean cabled = !rack.cablesAt(p).isEmpty();
            Long flash = portActivity.get(p);
            boolean hot = flash != null && now - flash < 450;
            int alpha = hot ? 255 : cabled ? 165 : 38;
            int x = x0 + i * cell;
            if (hot) {
                g.setColor(new Color(c.getRed(), c.getGreen(), c.getBlue(), 80));
                g.fillRoundRect(x - 2, y - 2, 12, 12, 6, 6);
            }
            g.setColor(new Color(c.getRed(), c.getGreen(), c.getBlue(), alpha));
            g.fillRoundRect(x, y, 8, 8, 3, 3);
            g.setColor(new Color(0, 0, 0, 120));
            g.drawRoundRect(x, y, 8, 8, 3, 3);
            // direction tick: inputs notch on the left, outputs on the right
            g.setColor(new Color(255, 255, 255, cabled || hot ? 150 : 50));
            if (p.getDirection() == Port.Direction.IN) {
                g.drawLine(x - 2, y + 4, x, y + 4);
            } else {
                g.drawLine(x + 8, y + 4, x + 10, y + 4);
            }
        }
    }

    /** Subclasses may paint extra front-panel decoration (group boxes etc). */
    protected void paintFront(Graphics2D g, int w, int h) {
    }

    /** Subclasses may paint extra back-panel decoration. */
    protected void paintBack(Graphics2D g, int w, int h) {
    }

    // ---- accessibility ----

    /**
     * This device's cables in words, from its own side: an output reads
     * {@code OUT → MONITOR IN}, an input {@code IN ← SOLDER OUT}. Empty
     * when nothing is patched. These are the words a screen reader hears
     * for the rear of the rack, which otherwise shows its wiring only as
     * paint.
     */
    public String cablesInWords() {
        Rack r = rack;
        if (r == null) {
            return "";
        }
        List<String> parts = new ArrayList<>();
        for (Cable c : r.getCables()) {
            String words = cableInWords(c);
            if (words != null) {
                parts.add(words);
            }
        }
        return String.join(Bundle.RackDevice_a11yCableJoin(), parts);
    }

    /**
     * One cable in words from this device's side — {@code OUT → MONITOR IN}
     * for an output, {@code IN ← SOLDER OUT} for an input — or null when the
     * cable does not touch this device. The Unplug dialog lists cables in
     * exactly these words, so what a listener hears is what they choose from.
     */
    public String cableInWords(Cable c) {
        if (c.getFrom().getDevice() == this) {
            return Bundle.RackDevice_a11yCableOut(c.getFrom().getLabel(),
                    c.getTo().getDevice().getBusName(), c.getTo().getLabel());
        }
        if (c.getTo().getDevice() == this) {
            return Bundle.RackDevice_a11yCableIn(c.getTo().getLabel(),
                    c.getFrom().getDevice().getBusName(), c.getFrom().getLabel());
        }
        return null;
    }

    /** What the device is for, then what it is wired to. */
    private String accessibleSummary() {
        String role = tagline == null || tagline.isBlank() ? typeId : tagline;
        String cables = cablesInWords();
        return cables.isEmpty() ? role : Bundle.RackDevice_a11yCabled(role, cables);
    }

    /** Tells a listening screen reader that the wiring changed (EDT). */
    private void announceCables() {
        if (accessibleContext != null) {
            accessibleContext.firePropertyChange(
                    javax.accessibility.AccessibleContext.ACCESSIBLE_DESCRIPTION_PROPERTY,
                    null, accessibleContext.getAccessibleDescription());
        }
    }

    @Override
    public javax.accessibility.AccessibleContext getAccessibleContext() {
        if (accessibleContext == null) {
            accessibleContext = new AccessibleRackDevice();
        }
        return accessibleContext;
    }

    /**
     * A device is a named group. Before 3.4 every faceplate reported
     * {@code role=panel name=null}, so a listener on a STOP button could
     * not tell whose STOP it was. A name set explicitly by a caller still
     * wins, as it does everywhere in Swing.
     */
    private final class AccessibleRackDevice extends AccessibleJPanel {

        @Override
        public String getAccessibleName() {
            String explicit = accessibleName;
            return explicit != null ? explicit : busName();
        }

        @Override
        public String getAccessibleDescription() {
            String explicit = accessibleDescription;
            return explicit != null ? explicit : accessibleSummary();
        }
    }

    // ---- EDT helper ----

    protected static void onEdt(Runnable r) {
        if (SwingUtilities.isEventDispatchThread()) {
            r.run();
        } else {
            SwingUtilities.invokeLater(r);
        }
    }

    /**
     * Shared background executor for device work that must never run on the
     * EDT — chiefly directory-walking project detection triggered by
     * {@link #projectChanged} or {@link #onAttached}, which can fire on the EDT
     * during window-system restore and, on a $HOME aim, stack macOS TCC
     * permission prompts. A single daemon thread keeps ordering per device
     * predictable and cheap.
     */
    private static final org.openide.util.RequestProcessor DEVICE_BG =
            new org.openide.util.RequestProcessor("nmox-device-bg", 1, true);

    /** Runs {@code r} off the EDT on the shared device background thread. */
    protected static void offEdt(Runnable r) {
        DEVICE_BG.post(r);
    }

    /**
     * Block until every {@link #offEdt} task queued before this call has
     * run. {@code DEVICE_BG} is single-threaded and FIFO, so a barrier
     * posted now runs only after all prior device background work
     * finishes. Test/diagnostic support — the counterpart to
     * {@link Rack#awaitRouterIdle} for the device background lane, so a
     * test's settle can drain an async reload (e.g. a knob-change
     * listener firing {@code offEdt}) before it asserts. Not part of the
     * normal flow.
     */
    public static void awaitDeviceBgIdle() {
        try {
            DEVICE_BG.post(() -> { }).waitFinished(10_000);
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
        }
    }
}
