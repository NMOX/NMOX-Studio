package org.nmox.studio.rack.devices;

import org.nmox.studio.core.process.InstallHints;
import org.nmox.studio.core.process.ProjectPython;
import org.nmox.studio.core.util.PlainText;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.Font;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import javax.swing.BorderFactory;
import javax.swing.JPopupMenu;
import javax.swing.JMenuItem;
import javax.swing.JScrollPane;
import javax.swing.JTextArea;
import javax.swing.JTextField;
import org.nmox.studio.rack.engine.InteractiveProcess;
import org.nmox.studio.rack.model.Port;
import org.nmox.studio.rack.model.RackDevice;
import org.nmox.studio.rack.model.Signal;
import org.nmox.studio.rack.model.SignalType;
import org.nmox.studio.rack.projectstudio.LearningCatalog;
import org.nmox.studio.rack.projectstudio.LearningSpace;
import org.nmox.studio.rack.ui.controls.Knob;
import org.nmox.studio.rack.ui.controls.LcdDisplay;
import org.nmox.studio.rack.ui.controls.Led;
import org.nmox.studio.rack.ui.controls.RackButton;
import org.nmox.studio.rack.ui.controls.RackStyle;

/**
 * REPL: a real read-eval-print loop in the rack. Dial ENGINE to a
 * well-known interpreter (derived from the learning catalog, so new
 * spaces appear automatically) or leave it on CUSTOM and type your own
 * COMMAND; START launches it (clisp, python3, node, ghci, iex -
 * anything interactive), keeping its stdin open; you type an
 * expression, press Enter, and read the answer in the scrollback. HINTS
 * lists starter expressions a learning space (or the engine) seeds so
 * you always know what to try, and INSTALL runs the catalog's seeded
 * install command when the interpreter is missing. Unlike the command
 * devices - which run with a closed stdin so a prompt can never hang
 * them - this device IS the prompt.
 */
public class ReplDevice extends RackDevice {

    private static final int MAX_LINES = 5_000;
    private static final Color SCREEN_BG = new Color(7, 14, 7);
    private static final Color INPUT_ECHO = new Color(120, 200, 255);
    private static final Color ERR_TEXT = new Color(255, 110, 95);

    /** The knob position that means "the COMMAND LCD is hand-set". */
    static final String CUSTOM_ENGINE = "CUSTOM";

    private final Knob engineKnob;
    private final LcdDisplay commandLcd;
    private final LcdDisplay snippetsLcd; // persisted, not placed
    private final LcdDisplay installLcd;  // persisted, not placed; the OS-appropriate install command
    private final RackButton installBtn;
    private final JTextArea screen;
    private final JTextField input;
    private final Led runLed;
    private int lineCount;
    private boolean seedingFromEngine;
    private volatile boolean installing;

    private volatile InteractiveProcess session;
    /** Whether the cable was told that its lines are not taken, and has not been taken up again since. Event thread only. */
    private boolean cableRefused;
    /** Where STOP waits for the interpreter to end: up to two seconds, which the window does not wait too. */
    static volatile java.util.concurrent.Executor stopLane = new org.openide.util.RequestProcessor("rack-repl-stop", 4);

    public ReplDevice() {
        super("repl", "REPL", "READ-EVAL-PRINT LOOP", new Color(120, 230, 160), 5);

        int left = RackStyle.EAR_WIDTH + 14;
        int right = RackStyle.RACK_WIDTH - RackStyle.EAR_WIDTH;
        int fullW = right - left;

        engineKnob = place(new Knob("ENGINE", engineOptions(), 0), left, 40);
        engineKnob.setToolTipText("Dial a well-known interpreter — CUSTOM keeps whatever COMMAND says");

        snippetsLcd = new LcdDisplay(10, 1); // persisted only; carries seeded snippets
        installLcd = new LcdDisplay(10, 1);  // persisted only; carries the seeded install command

        commandLcd = place(new LcdDisplay(240, 1), left + 72, 40);
        commandLcd.setText("python3");
        commandLcd.setEditable("Interpreter command (e.g. clisp, python3, node, ghci)");
        commandLcd.setToolTipText("The interactive interpreter START launches — edit to taste.");
        commandLcd.addEditListener(this::commandEdited);

        RackButton start = place(new RackButton("START", RackStyle.GO), left + 320, 40);
        RackButton stop = place(new RackButton("STOP", RackStyle.STOP), left + 400, 40);
        RackButton hints = place(new RackButton("HINTS", RackStyle.QUERY), left + 480, 40);
        installBtn = place(new RackButton("INSTALL", RackStyle.MUTATE), left + 560, 40);
        installBtn.setToolTipText("Install the interpreter with the catalog's seeded command");
        installBtn.setCommandPreview(() -> installLcd.getText().isBlank() ? null
                : "<html><code>$ " + PlainText.escape(installLcd.getText()) + "</code></html>");
        runLed = place(new Led("LIVE", RackStyle.GO), left + 648, 46);

        screen = org.nmox.studio.core.util.TextDirection.keepLeftToRight(new JTextArea());
        // a faceplate stays English by the v2.97.0 decision — this package
        // ships no translated bundles, which is the decision written down
        screen.getAccessibleContext().setAccessibleName("REPL session");
        screen.setEditable(false);
        screen.setLineWrap(true);
        screen.setBackground(SCREEN_BG);
        screen.setForeground(RackStyle.LCD_TEXT);
        screen.setCaretColor(RackStyle.LCD_TEXT);
        screen.setSelectionColor(new Color(40, 90, 40));
        screen.setSelectedTextColor(Color.WHITE);
        screen.setFont(new Font(Font.MONOSPACED, Font.PLAIN, 12));
        screen.setBorder(BorderFactory.createEmptyBorder(4, 6, 4, 6));
        JScrollPane scroll = new JScrollPane(screen);
        scroll.getAccessibleContext().setAccessibleName("REPL output");
        scroll.setBorder(BorderFactory.createLineBorder(new Color(8, 8, 9), 2));
        scroll.getViewport().setBackground(SCREEN_BG);
        scroll.setPreferredSize(new Dimension(fullW, 5 * RackStyle.UNIT - 178));
        place(scroll, left, 122);

        input = org.nmox.studio.core.util.TextDirection.keepLeftToRight(new JTextField());
        input.getAccessibleContext().setAccessibleName("REPL input");
        input.setBackground(new Color(12, 22, 12));
        input.setForeground(RackStyle.LCD_TEXT);
        input.setCaretColor(RackStyle.LCD_TEXT);
        input.setFont(new Font(Font.MONOSPACED, Font.PLAIN, 13));
        input.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(new Color(40, 90, 40), 1),
                BorderFactory.createEmptyBorder(3, 6, 3, 6)));
        input.setPreferredSize(new Dimension(fullW - 90, 26));
        input.setToolTipText("Type an expression and press Enter to evaluate");
        place(input, left, 5 * RackStyle.UNIT - 44);
        RackButton send = place(new RackButton("SEND", RackStyle.GO), right - 76, 5 * RackStyle.UNIT - 48);

        engineKnob.addChangeListener(this::engineTurned);
        start.addActionListener(e -> startRepl());
        stop.addActionListener(e -> {
            InteractiveProcess pressedFor = session; // not whatever runs once the lane gets to it
            if (pressedFor != null) {
                stopLane.execute(pressedFor::stop);
            }
        });
        hints.addActionListener(e -> showHints(hints));
        installBtn.addActionListener(e -> runInstall());
        send.addActionListener(e -> submit());
        input.addActionListener(e -> submit());

        addInPort("eval", "EVAL", SignalType.DATA);
        addOutPort("out", "OUT", SignalType.DATA);

        paramByName("engine", engineKnob);
        param("command", commandLcd);
        param("snippets", snippetsLcd);
        param("install", installLcd);

        refreshInstall();
    }

    /**
     * What START and INSTALL say in a folder nobody trusted (3.17.0). Both
     * ran there unasked until then, and both are the folder's to steer: the
     * COMMAND and the install line are saved in the folder's own
     * {@code .nmoxrack.json}, and an interpreter reads the folder it starts
     * in before it prints a prompt. Measured: {@code irb} ran the folder's
     * {@code .irbrc}, {@code iex} its {@code .iex.exs}, and {@code python3
     * -i} imported its {@code readline.py}.
     */
    static final String NEEDS_TRUST = UNTRUSTED + ". This folder is not trusted, so nothing was started in it:"
            + " the command above is saved with the folder, and an interpreter reads the folder it starts in.";

    /** The built-in devices share one trust seam, so one test switch covers every one of them. */
    @Override
    protected boolean askTrust(java.io.File folder) {
        return CommandDevice.trustCheck.test(folder);
    }

    void startRepl() {
        InteractiveProcess before = session;
        if (before != null && before.isAlive()) {
            if (!before.takesInput()) {
                append(STILL_ENDING, ERR_TEXT);
            }
            return;
        }
        List<String> command = splitArgs(commandLcd.getText());
        if (command.isEmpty()) {
            append("Set an interpreter command first (e.g. python3).", ERR_TEXT);
            return;
        }
        // one folder: the one asked about is the one the interpreter starts in
        final java.io.File dir = projectDir();
        final String refused = refusal(dir);
        if (refused != null) {
            append(UNTRUSTED.equals(refused) ? NEEDS_TRUST : refused, ERR_TEXT);
            sayRefusal(refused);
            return;
        }
        append("$ " + String.join(" ", command), INPUT_ECHO);
        try {
            session = InteractiveProcess.start(ProjectPython.inPlaceOf(command, dir), dir, // trusted, a few lines above
                    line -> onEdt(() -> emitLine(line, false)),
                    line -> onEdt(() -> emitLine(line, true)),
                    code -> onEdt(() -> {
                        append("[exited " + code + "]", code == 0 ? null : ERR_TEXT);
                        InteractiveProcess now = session;
                        if (now == null || !now.isAlive()) { // or START was quicker than this, and it is the next one's
                            runLed.setOn(false);
                            session = null;
                        }
                        refreshInstall();
                    }));
            onEdt(() -> {
                cableRefused = false;
                runLed.setOn(true);
                input.requestFocusInWindow();
            });
            refreshInstall();
        } catch (IOException ex) {
            session = null;
            String install = installLcd.getText().isBlank() ? "" : " — or press INSTALL";
            append(command.get(0).toUpperCase(Locale.ROOT) + " would not start — install it, "
                    + "or check the tutorial's install command" + install
                    + ". (" + ex.getMessage() + ")", ERR_TEXT);
        }
    }

    private void stopRepl() {
        InteractiveProcess s = session;
        if (s != null) {
            s.stop();
        }
    }

    /**
     * Turning ENGINE to a named interpreter is the synth preset pattern:
     * it seeds the COMMAND LCD with that driver's full command
     * (force-interactive flags included), the HINTS snippets, and the
     * OS-appropriate install command for INSTALL. CUSTOM seeds nothing —
     * it means "keep whatever COMMAND says".
     */
    private void engineTurned() {
        if (seedingFromEngine) {
            return;
        }
        Engine engine = engineFor(engineKnob.getSelectedOption());
        if (engine == null) {
            return; // CUSTOM: the LCD is the truth
        }
        seedingFromEngine = true;
        try {
            commandLcd.setText(engine.command());
            snippetsLcd.setText(engine.snippets());
            installLcd.setText(engine.install());
        } finally {
            seedingFromEngine = false;
        }
        refreshInstall();
    }

    /** A hand edit of the COMMAND LCD means the engine is now custom. */
    void commandEdited() {
        if (!seedingFromEngine) {
            engineKnob.selectOption(CUSTOM_ENGINE);
        }
    }

    /**
     * Engine first, explicit values last: a patch that names an engine
     * gets its seeding, but a saved custom command (or snippets, or
     * install) in the same state map must win over what the knob seeds —
     * a resurrected patch keeps exactly what it saved.
     */
    @Override
    public void applyState(Map<String, String> state) {
        String engine = state.get("engine");
        if (engine != null) {
            super.applyState(Map.of("engine", engine));
            Map<String, String> rest = new LinkedHashMap<>(state);
            rest.remove("engine");
            super.applyState(rest);
        } else {
            super.applyState(state);
        }
        refreshInstall();
    }

    /**
     * INSTALL: runs the seeded install command through the same
     * CommandExecutor path every one-shot device uses, streaming its
     * output onto the REPL screen. Plain commands run as argv; the
     * catalog's compound commands ("curl … | bash && foundryup") go
     * through the shell so their operators keep their meaning
     * ({@link #installArgv}). Never auto-starts the REPL afterwards: the
     * user presses START.
     *
     * <p><b>Provenance:</b> the command comes from the learning catalog —
     * the bundled built-ins are curated, but since v1.53 it may also come
     * from a user-installed drop-in under {@code ~/.nmox/learn-catalog.d/}.
     * That is the same trust posture as installing any local plugin: the
     * file is one the user placed, the exact command is echoed to the
     * screen before it runs ({@code append("$ " + …)}), and INSTALL is an
     * explicit press — not silent, not remote-sourced. See
     * {@code docs/learning-spaces.md}.
     */
    void runInstall() {
        if (!installActionAvailable()) {
            return;
        }
        List<String> command = installArgv(installLcd.getText());
        if (command.isEmpty()) {
            return;
        }
        final java.io.File dir = projectDir();
        final String refusedInstall = refusal(dir);
        if (refusedInstall != null) {
            append(UNTRUSTED.equals(refusedInstall) ? NEEDS_TRUST : refusedInstall, ERR_TEXT);
            sayRefusal(refusedInstall);
            return;
        }
        installing = true;
        refreshInstall();
        onEdt(() -> installBtn.setLit(true));
        append("$ " + String.join(" ", command), INPUT_ECHO);
        append("installing…", null);
        // decided just above, for this folder
        execDecided(command, java.util.Map.of(), dir, line -> append(line, null), code -> {
            installing = false;
            onEdt(() -> installBtn.setLit(false));
            refreshInstall();
            if (code == 0) {
                append("installed — press START", null);
            } else {
                append("install failed [exit " + code + "] — see the lines above.", ERR_TEXT);
            }
        });
    }

    /** The INSTALL rule, pinned pure: a seeded command and no page to read, REPL not live, no install in flight. */
    static boolean installEnabled(String installCommand, boolean live, boolean installing) {
        return installCommand != null && !installCommand.isBlank() && !InstallHints.isPage(installCommand) && !live && !installing;
    }

    /**
     * The shell operators an argv split would pass as LITERAL arguments
     * to the first token — the catalog's compound installs ("curl … |
     * bash && foundryup") silently misfire without a shell. {@code |}
     * also covers {@code ||}; {@code #} is here because several catalog
     * entries carry a trailing comment the shell must strip. Substring
     * checks suffice: the command is user-visible catalog data (built-in
     * or user-installed drop-in), echoed before it runs, on an explicit
     * press — not adversarial remote input.
     */
    private static final String[] SHELL_OPERATORS =
            {"&&", "|", ";", ">", "<", "`", "$(", "#"};

    /** True when an argv split would mangle the command's shell operators. */
    public static boolean needsShell(String command) {
        if (command == null) {
            return false;
        }
        for (String operator : SHELL_OPERATORS) {
            if (command.contains(operator)) {
                return true;
            }
        }
        return false;
    }

    /** {@link #installArgv(String, boolean)} for the OS this JVM runs on. */
    static List<String> installArgv(String command) {
        return installArgv(command, org.openide.util.Utilities.isWindows());
    }

    /**
     * The command INSTALL executes: a plain single-binary command
     * argv-splits exactly as before (no shell layer — SOLDER's rule for
     * typed commands, kept here where it works); a compound catalog
     * command runs through the shell with the RAW string as one
     * argument — never re-split — so pipes and chains keep their
     * meaning. {@code sh -l} because installers like foundryup land in
     * profile-managed PATH dirs; {@code cmd /c} is the Windows
     * equivalent for the catalog's winget/choco chains.
     */
    public static List<String> installArgv(String command, boolean windows) {
        String alone = windows && command != null ? InstallHints.withoutRemark(command) : command;
        if (!needsShell(alone)) {
            return splitArgs(alone);
        }
        return windows
                ? List.of("cmd", "/c", alone)
                : List.of("/bin/sh", "-lc", command);
    }

    /** What INSTALL will run right now, from the seeded param. Test seam. */
    List<String> installCommand() {
        return installArgv(installLcd.getText());
    }

    boolean installActionAvailable() {
        return installEnabled(installLcd.getText(), isLive(), installing);
    }

    private void refreshInstall() {
        onEdt(() -> installBtn.setEnabledLook(installActionAvailable()));
    }

    /** What a line that was not taken says: too much waits for an interpreter that is busy. */
    static final String NOT_READING = "Not sent: the interpreter has not read what it was given before. Wait for it, or press STOP.";

    /** What it says when nobody is left to read it. */
    static final String NOT_LISTENING = "Not sent: the interpreter no longer takes input. Press STOP, and START when it has ended.";

    /** What START says while the last interpreter has not ended yet. */
    static final String STILL_ENDING = "The last interpreter has not ended yet. Press START again when it has.";

    private static String whyNotSent(InteractiveProcess s) {
        return s.takesInput() ? NOT_READING : NOT_LISTENING;
    }

    private void submit() {
        String line = input.getText();
        InteractiveProcess s = session;
        boolean live = s != null && s.isAlive();
        if (line.isBlank() && !live) {
            return;
        }
        // an empty line means something to a live interpreter: it is how
        // Python is told that a def is finished. Until 3.24.16 it was dropped
        // here, and the Python space's own hints, typed in their order, ended
        // in a SyntaxError
        if (!live) {
            append("Nothing running — press START first.", ERR_TEXT);
            return;
        }
        if (!s.send(line)) {
            append(whyNotSent(s), ERR_TEXT); // and the line stays in the field
            return;
        }
        append("› " + line, INPUT_ECHO);
        input.setText("");
    }

    private void showHints(java.awt.Component anchor) {
        List<String> snippets = seededSnippets();
        JPopupMenu menu = new JPopupMenu();
        if (snippets.isEmpty()) {
            JMenuItem none = new JMenuItem("No starter snippets for this space");
            none.setEnabled(false);
            menu.add(none);
        } else {
            for (String snippet : snippets) {
                JMenuItem item = new JMenuItem(PlainText.plain(snippet));
                item.addActionListener(e -> {
                    input.setText(snippet);
                    input.requestFocusInWindow();
                });
                menu.add(item);
            }
        }
        menu.show(anchor, 0, anchor.getHeight());
    }

    /** Snippets a learning space seeded, newline-separated. */
    private List<String> seededSnippets() {
        List<String> out = new ArrayList<>();
        for (String s : snippetsLcd.getText().split("\n")) {
            if (!s.isBlank()) {
                out.add(s.strip());
            }
        }
        return out;
    }

    private void emitLine(String line, boolean err) {
        append(line, err ? ERR_TEXT : null);
        emit("out", Signal.line(line, err));
    }

    private void append(String line, Color color) {
        onEdt(() -> {
            if (color != null) {
                screen.setForeground(color != ERR_TEXT ? RackStyle.LCD_TEXT : screen.getForeground());
            }
            screen.append(line);
            screen.append("\n");
            lineCount++;
            if (lineCount > MAX_LINES) {
                int cut = screen.getText().indexOf('\n', 0);
                for (int i = 1; i < MAX_LINES / 10 && cut >= 0; i++) {
                    cut = screen.getText().indexOf('\n', cut + 1);
                }
                if (cut > 0) {
                    screen.replaceRange("", 0, cut + 1);
                    lineCount -= MAX_LINES / 10;
                }
            }
            screen.setCaretPosition(screen.getDocument().getLength());
        });
    }

    // ---- the engine catalog: well-known interpreters, derived from the learning catalog ----

    /** A well-known interpreter the ENGINE knob can dial in. */
    record Engine(String label, String command, String snippets, String install) {
    }

    private static volatile List<Engine> engineCache;

    /** CUSTOM plus every distinct repl-kind driver in the learning catalog. */
    static String[] engineOptions() {
        List<Engine> engines = engineCatalog();
        String[] options = new String[engines.size() + 1];
        options[0] = CUSTOM_ENGINE;
        for (int i = 0; i < engines.size(); i++) {
            options[i + 1] = engines.get(i).label();
        }
        return options;
    }

    static List<Engine> engineCatalog() {
        List<Engine> local = engineCache;
        if (local == null) {
            local = deriveEngines(LearningCatalog.all());
            engineCache = local;
        }
        return local;
    }

    /**
     * The knob's engine list: every repl-kind catalog driver in catalog
     * order, deduplicated by full command (numpy/pandas/pytorch all ride
     * bare python3 — the first wins) and by label. New catalog spaces
     * appear on the knob automatically; the commands carry their
     * force-interactive flags because the catalog does.
     */
    static List<Engine> deriveEngines(List<LearningCatalog.Space> spaces) {
        List<Engine> engines = new ArrayList<>();
        Set<String> commands = new HashSet<>();
        Set<String> labels = new HashSet<>();
        for (LearningCatalog.Space space : spaces) {
            LearningCatalog.Driver driver = space.driver();
            if (driver.kind() != LearningCatalog.DriverKind.REPL || driver.command().isEmpty()) {
                continue;
            }
            String command = String.join(" ", driver.command());
            String label = engineLabel(space.slug());
            if (!commands.add(command) || !labels.add(label)) {
                continue;
            }
            engines.add(new Engine(label, command,
                    String.join("\n", driver.snippets()),
                    LearningSpace.installHint(space)));
        }
        return engines;
    }

    /**
     * The knob label for a space: the shortest hyphen-segment of its
     * slug ("lisp-clisp" → lisp, "javascript-node" → node, "python" →
     * python) — short enough for a knob readout, earlier segment on ties.
     */
    static String engineLabel(String slug) {
        String best = slug;
        for (String segment : slug.split("-")) {
            if (!segment.isBlank() && segment.length() < best.length()) {
                best = segment;
            }
        }
        return best;
    }

    private static Engine engineFor(String label) {
        for (Engine engine : engineCatalog()) {
            if (engine.label().equals(label)) {
                return engine;
            }
        }
        return null;
    }

    /** The scrollback text, for tests. */
    String screenText() {
        return screen.getText();
    }

    /**
     * argv tokenizer: whitespace split, honoring simple double-quotes.
     * Public for the same law as {@link CommandLineDevice#splitArgs}.
     */
    public static List<String> splitArgs(String command) {
        List<String> args = new ArrayList<>();
        if (command == null) {
            return args;
        }
        java.util.regex.Matcher m = java.util.regex.Pattern
                .compile("\"([^\"]*)\"|(\\S+)").matcher(command);
        while (m.find()) {
            args.add(m.group(1) != null ? m.group(1) : m.group(2));
        }
        return args;
    }

    @Override
    public void receive(Port in, Signal signal) {
        if (signal.type() == SignalType.DATA && signal.payload() != null) {
            InteractiveProcess s = session;
            if (s != null && s.isAlive()) {
                onEdt(() -> { // where the answer is shown too, so it stands under its line
                    if (!s.isAlive()) {
                        return; // it has ended meanwhile, and that is said
                    }
                    if (s.send(signal.payload())) {
                        append("› " + signal.payload(), INPUT_ECHO);
                        // a slow one makes room line by line: it has to catch up before it is said again
                        if (s.hasCaughtUp()) {
                            cableRefused = false;
                        }
                    } else if (!cableRefused) {
                        cableRefused = true;
                        append(whyNotSent(s), ERR_TEXT); // once, not for every line of a log that is wired in
                    }
                });
            }
        }
    }

    @Override
    public boolean isLive() {
        InteractiveProcess s = session;
        return s != null && s.isAlive();
    }

    @Override
    public void panic() {
        super.panic(); // kills an in-flight INSTALL run
        stopRepl();
    }

    @Override
    public void dispose() {
        InteractiveProcess left = session;
        if (left != null) {
            stopLane.execute(left::stop); // the window does not wait for it, and quitting ends it too (InteractiveProcess)
        }
        super.dispose();
    }
}
