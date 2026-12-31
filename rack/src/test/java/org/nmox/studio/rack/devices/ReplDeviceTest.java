package org.nmox.studio.rack.devices;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.nmox.studio.rack.projectstudio.LearningCatalog;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The REPL's missing-interpreter story: the persisted install param a
 * learning space seeds, the INSTALL button's enablement rule, the
 * launch-failure message that points at it, and the ENGINE knob — the
 * synth preset pattern that seeds command/snippets/install from the
 * learning catalog's repl drivers.
 */
class ReplDeviceTest {

    private static void flushEdt() {
        try {
            javax.swing.SwingUtilities.invokeAndWait(() -> { });
        } catch (Exception ignored) {
            // interrupted — the assertion will tell
        }
    }

    // ---------------- INSTALL: the persisted param ----------------

    @Test
    @DisplayName("The install param defaults blank and round-trips through applyState")
    void installParamRoundTrips() {
        ReplDevice repl = new ReplDevice();
        try {
            assertThat(repl.getState().get("install")).isEmpty();
            repl.applyState(Map.of("install", "brew install clisp"));
            assertThat(repl.getState()).containsEntry("install", "brew install clisp");
        } finally {
            repl.dispose();
        }
    }

    @Test
    @DisplayName("INSTALL enables only with a seeded command, no live REPL, no install in flight")
    void installEnablementRule() {
        assertThat(ReplDevice.installEnabled("brew install clisp", false, false)).isTrue();
        assertThat(ReplDevice.installEnabled("", false, false))
                .as("nothing seeded").isFalse();
        assertThat(ReplDevice.installEnabled("   ", false, false))
                .as("blank seeded").isFalse();
        assertThat(ReplDevice.installEnabled(null, false, false)).isFalse();
        assertThat(ReplDevice.installEnabled("brew install clisp", true, false))
                .as("REPL live").isFalse();
        assertThat(ReplDevice.installEnabled("brew install clisp", false, true))
                .as("install already running").isFalse();
    }

    @Test
    @DisplayName("The device's INSTALL availability follows the seeded state")
    void installAvailabilityFollowsSeededState() {
        ReplDevice repl = new ReplDevice();
        try {
            assertThat(repl.installActionAvailable()).as("fresh device, nothing seeded").isFalse();
            repl.applyState(Map.of("install", "brew install clisp"));
            assertThat(repl.installActionAvailable()).as("seeded, not live").isTrue();
        } finally {
            repl.dispose();
        }
    }

    @Test
    @DisplayName("A failed launch offers INSTALL when a command is seeded — and doesn't when not")
    void launchFailureMentionsInstallOnlyWhenSeeded() {
        // mounted in a project: outside a rack a device is aimed at the home folder, where no interpreter starts
        org.nmox.studio.rack.model.Rack rack = new org.nmox.studio.rack.model.Rack();
        rack.setProjectDir(org.nmox.studio.rack.TrustedTempFolders.root());
        ReplDevice seeded = new ReplDevice();
        rack.addDevice(seeded);
        try {
            seeded.applyState(Map.of(
                    "command", "definitely-not-a-real-interpreter-xyz",
                    "install", "brew install xyz"));
            seeded.startRepl();
            flushEdt();
            assertThat(seeded.screenText()).contains("would not start")
                    .contains("— or press INSTALL");
        } finally {
            seeded.dispose();
        }

        ReplDevice bare = new ReplDevice();
        rack.addDevice(bare);
        try {
            bare.applyState(Map.of("command", "definitely-not-a-real-interpreter-xyz"));
            bare.startRepl();
            flushEdt();
            assertThat(bare.screenText()).contains("would not start")
                    .doesNotContain("press INSTALL");
        } finally {
            bare.dispose();
            rack.shutdown();
        }
    }

    @Test
    @DisplayName("Enter on an empty line reaches a live interpreter: it is how Python is told that a def is finished")
    void anEmptyLineIsSent() throws Exception {
        org.nmox.studio.rack.model.Rack rack = new org.nmox.studio.rack.model.Rack();
        rack.setProjectDir(org.nmox.studio.rack.TrustedTempFolders.root());
        ReplDevice repl = new ReplDevice();
        rack.addDevice(repl);
        try {
            enter(repl, "");
            assertThat(repl.screenText()).as("with nothing running there is nobody to tell").isEmpty();

            repl.applyState(Map.of("command", String.join(" ", org.nmox.studio.rack.JavaChild
                    .command(org.nmox.studio.rack.JavaChild.Counts.class).stream()
                    .map(part -> '"' + part.replace('\\', '/') + '"').toList())));
            java.util.concurrent.CountDownLatch ended = new java.util.concurrent.CountDownLatch(1);
            javax.swing.event.DocumentListener watch = new javax.swing.event.DocumentListener() {
                @Override
                public void insertUpdate(javax.swing.event.DocumentEvent e) {
                    if (repl.screenText().contains("[exited")) {
                        ended.countDown();
                    }
                }

                @Override
                public void removeUpdate(javax.swing.event.DocumentEvent e) {
                    // only what is added is waited for
                }

                @Override
                public void changedUpdate(javax.swing.event.DocumentEvent e) {
                    // only what is added is waited for
                }
            };
            screen(repl).getDocument().addDocumentListener(watch);
            repl.startRepl();
            flushEdt();
            enter(repl, "def f(): return 1");
            enter(repl, "");
            enter(repl, "end");
            assertThat(ended.await(30, java.util.concurrent.TimeUnit.SECONDS)).as(repl.screenText()).isTrue();
            flushEdt();
            assertThat(repl.screenText()).contains("1 [def f(): return 1]").contains("2 []").contains("3 [end]");
        } finally {
            repl.dispose();
            rack.shutdown();
        }
    }

    /** Types a line into the device's field and presses Enter. */
    private static void enter(ReplDevice repl, String line) throws Exception {
        javax.swing.SwingUtilities.invokeAndWait(() -> {
            javax.swing.JTextField field = field(repl);
            field.setText(line);
            field.postActionEvent();
        });
    }

    private static javax.swing.JTextField field(ReplDevice repl) {
        return inside(repl, javax.swing.JTextField.class);
    }

    private static javax.swing.JTextArea screen(ReplDevice repl) {
        return inside(repl, javax.swing.JTextArea.class);
    }

    private static <T> T inside(java.awt.Container in, Class<T> type) {
        for (java.awt.Component c : in.getComponents()) {
            T found = type.isInstance(c) ? type.cast(c)
                    : c instanceof java.awt.Container cc ? inside(cc, type) : null;
            if (found != null) {
                return found;
            }
        }
        return null;
    }

    // ---------------- INSTALL: argv vs shell ----------------

    @Test
    @DisplayName("needsShell spots the operators an argv split would pass as literal arguments")
    void needsShellRule() {
        assertThat(ReplDevice.needsShell("brew install clisp")).isFalse();
        assertThat(ReplDevice.needsShell("winget install -e --id GnuWin32.Make")).isFalse();
        assertThat(ReplDevice.needsShell("curl -L https://foundry.paradigm.xyz | bash && foundryup"))
                .as("the solidity space's pipe + chain").isTrue();
        assertThat(ReplDevice.needsShell("brew install node && npm install -g ts-node")).isTrue();
        assertThat(ReplDevice.needsShell("winget install make ; choco install mingw")).isTrue();
        assertThat(ReplDevice.needsShell("echo done > flag")).isTrue();
        assertThat(ReplDevice.needsShell("psql < seed.sql")).isTrue();
        assertThat(ReplDevice.needsShell("echo `id`")).isTrue();
        assertThat(ReplDevice.needsShell("echo $(id)")).isTrue();
        assertThat(ReplDevice.needsShell("pip3 install torch    # CPU wheel, large"))
                .as("catalog trailing comments need the shell to strip them").isTrue();
        assertThat(ReplDevice.needsShell(null)).isFalse();
        assertThat(ReplDevice.needsShell("")).isFalse();
    }

    @Test
    @DisplayName("A plain install keeps the argv path — no shell layer")
    void installArgvPlainCommand() {
        assertThat(ReplDevice.installArgv("brew install clisp", false))
                .containsExactly("brew", "install", "clisp");
        assertThat(ReplDevice.installArgv("brew install \"weird name\"", false))
                .as("quotes still group on the argv path")
                .containsExactly("brew", "install", "weird name");
        assertThat(ReplDevice.installArgv("", false)).isEmpty();
        assertThat(ReplDevice.installArgv(null, false)).isEmpty();
    }

    @Test
    @DisplayName("A compound install goes through the shell with the RAW string — never re-split")
    void installArgvCompoundCommand() {
        String foundry = "curl -L https://foundry.paradigm.xyz | bash && foundryup";
        assertThat(ReplDevice.installArgv(foundry, false))
                .containsExactly("/bin/sh", "-lc", foundry);
        String quoted = "curl --proto '=https' --tlsv1.2 -sSf https://sh.rustup.rs | sh";
        assertThat(ReplDevice.installArgv(quoted, false))
                .as("quoting passes through untouched — the shell does the splitting")
                .containsExactly("/bin/sh", "-lc", quoted);
        assertThat(ReplDevice.installArgv("winget install make ; choco install mingw", true))
                .as("the catalog's windows chains wrap with cmd /c")
                .containsExactly("cmd", "/c", "winget install make ; choco install mingw");
    }

    @Test
    @DisplayName("INSTALL builds its command from the seeded param: argv plain, shell for compound")
    void installCommandFollowsSeededParam() {
        ReplDevice repl = new ReplDevice();
        try {
            repl.applyState(Map.of("install", "brew install clisp"));
            assertThat(repl.installCommand()).containsExactly("brew", "install", "clisp");

            // the solidity engine's real catalog seed — the flagged bug
            repl.applyState(Map.of("engine", "solidity"));
            String seeded = repl.getState().get("install");
            assertThat(seeded).contains("|");
            // installCommand() wraps a compound seed in the CURRENT OS's
            // shell (that's the feature), so the expected wrapper is decided
            // here by an independent os.name probe, not the product's own
            // Utilities.isWindows() — the raw seeded string must ride
            // through either shell untouched.
            boolean windows = System.getProperty("os.name", "")
                    .toLowerCase(java.util.Locale.ROOT).contains("win");
            assertThat(repl.installCommand())
                    .as("the shell gets the raw seeded string")
                    .containsExactly(windows ? "cmd" : "/bin/sh",
                            windows ? "/c" : "-lc", seeded);
        } finally {
            repl.dispose();
        }
    }

    // ---------------- ENGINE: the preset knob ----------------

    @Test
    @DisplayName("Dialing an engine seeds the full force-interactive command, snippets, and install")
    void engineSeedsKnownInterpreters() {
        ReplDevice repl = new ReplDevice();
        try {
            repl.applyState(Map.of("engine", "python"));
            assertThat(repl.getState().get("command")).isEqualTo("python3 -i -q");

            repl.applyState(Map.of("engine", "node"));
            assertThat(repl.getState().get("command")).isEqualTo("node -i");

            repl.applyState(Map.of("engine", "solidity"));
            assertThat(repl.getState().get("command"))
                    .as("the solidity space's chisel engine derives from the catalog")
                    .isEqualTo("chisel");

            repl.applyState(Map.of("engine", "lisp"));
            assertThat(repl.getState().get("command")).isEqualTo("clisp");
            assertThat(repl.getState().get("snippets"))
                    .as("HINTS works outside learning spaces").isNotBlank();
            assertThat(repl.getState().get("install"))
                    .as("INSTALL is armed for the picked engine").isNotBlank();
        } finally {
            repl.dispose();
        }
    }

    @Test
    @DisplayName("An explicit command/snippets in the same state map wins over the engine's seeding")
    void explicitStateWinsOverEngineSeeding() {
        ReplDevice repl = new ReplDevice();
        try {
            repl.applyState(Map.of(
                    "engine", "python",
                    "command", "python3 -i -q -B",
                    "snippets", "print(42)"));
            assertThat(repl.getState().get("command"))
                    .as("a saved patch's custom command survives").isEqualTo("python3 -i -q -B");
            assertThat(repl.getState().get("snippets")).isEqualTo("print(42)");
            assertThat(repl.getState().get("engine")).isEqualTo("python");
        } finally {
            repl.dispose();
        }
    }

    @Test
    @DisplayName("A hand edit of the COMMAND LCD flips the engine to CUSTOM, keeping the command")
    void manualCommandEditFlipsToCustom() {
        ReplDevice repl = new ReplDevice();
        try {
            repl.applyState(Map.of("engine", "haskell"));
            assertThat(repl.getState().get("command")).isEqualTo("ghci");

            repl.commandEdited();
            assertThat(repl.getState().get("engine")).isEqualTo(ReplDevice.CUSTOM_ENGINE);
            assertThat(repl.getState().get("command"))
                    .as("CUSTOM keeps whatever the LCD says").isEqualTo("ghci");
        } finally {
            repl.dispose();
        }
    }

    @Test
    @DisplayName("The engine persists by NAME and reseeds its command on a fresh device")
    void enginePersistsByName() {
        ReplDevice repl = new ReplDevice();
        ReplDevice clone = new ReplDevice();
        try {
            repl.applyState(Map.of("engine", "haskell"));
            Map<String, String> state = repl.getState();
            assertThat(state.get("engine")).as("name, not index").isEqualTo("haskell");

            clone.applyState(state);
            assertThat(clone.getState().get("command")).isEqualTo("ghci");
            assertThat(clone.getState()).isEqualTo(state);
        } finally {
            repl.dispose();
            clone.dispose();
        }
    }

    @Test
    @DisplayName("The engine list derives from the catalog: CUSTOM first, then lisp/python/node in catalog order")
    void engineCatalogDerivation() {
        String[] options = ReplDevice.engineOptions();
        assertThat(options[0]).isEqualTo(ReplDevice.CUSTOM_ENGINE);

        List<String> labels = ReplDevice.engineCatalog().stream()
                .map(ReplDevice.Engine::label).toList();
        assertThat(labels).contains("lisp", "python", "node");
        assertThat(labels).doesNotHaveDuplicates();
        assertThat(ReplDevice.engineCatalog()).extracting(ReplDevice.Engine::command)
                .doesNotHaveDuplicates();
        // catalog order pinned: the worked example leads, python and node follow
        assertThat(labels.indexOf("lisp")).isLessThan(labels.indexOf("python"));
        assertThat(labels.indexOf("python")).isLessThan(labels.indexOf("node"));
    }

    @Test
    @DisplayName("Engine derivation dedups by command: first catalog entry wins")
    void deriveEnginesDedupsByCommand() {
        LearningCatalog.Driver python = new LearningCatalog.Driver(
                LearningCatalog.DriverKind.REPL, List.of("python3"), ">>>",
                List.of("import numpy"));
        LearningCatalog.Space first = new LearningCatalog.Space("numpy", "NumPy",
                LearningCatalog.Category.LIBRARY, "Python data", "b", python,
                Map.of(), List.of(), "t", List.of());
        LearningCatalog.Space duplicate = new LearningCatalog.Space("pandas", "pandas",
                LearningCatalog.Category.LIBRARY, "Python data", "b", python,
                Map.of(), List.of(), "t", List.of());
        LearningCatalog.Space runKind = new LearningCatalog.Space("react", "React",
                LearningCatalog.Category.FRAMEWORK, "JS", "b",
                new LearningCatalog.Driver(LearningCatalog.DriverKind.RUN,
                        List.of("npm", "run", "dev"), "", List.of()),
                Map.of(), List.of(), "t", List.of());

        List<ReplDevice.Engine> engines =
                ReplDevice.deriveEngines(List.of(first, duplicate, runKind));
        assertThat(engines).hasSize(1);
        assertThat(engines.get(0).label()).isEqualTo("numpy");
        assertThat(engines.get(0).command()).isEqualTo("python3");
    }

    @Test
    @DisplayName("The engine label is the shortest hyphen-segment of the slug")
    void engineLabelRule() {
        assertThat(ReplDevice.engineLabel("lisp-clisp")).isEqualTo("lisp");
        assertThat(ReplDevice.engineLabel("javascript-node")).isEqualTo("node");
        assertThat(ReplDevice.engineLabel("python")).isEqualTo("python");
        assertThat(ReplDevice.engineLabel("r")).isEqualTo("r");
    }
}
