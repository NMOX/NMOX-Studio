package org.nmox.studio.rack.projectstudio;

import java.util.List;
import java.util.Map;
import org.json.JSONObject;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.nmox.studio.rack.devices.CommandLineDevice;
import org.nmox.studio.rack.devices.ReplDevice;
import org.nmox.studio.rack.model.Rack;
import org.nmox.studio.rack.model.RackDevice;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The learning-space generator's load-bearing logic: a REPL space wires
 * a REPL device seeded with the interpreter and snippets; a run space
 * wires SOLDER into a MONITOR; and the tutorial always carries the
 * right-OS install hint.
 */
class LearningSpaceTest {

    private static LearningCatalog.Space repl() {
        return new LearningCatalog.Space("lisp-clisp", "Common Lisp",
                LearningCatalog.Category.LANGUAGE, "Lisp", "blurb",
                new LearningCatalog.Driver(LearningCatalog.DriverKind.REPL,
                        List.of("clisp"), "[1]>", List.of("(+ 1 2)", "(* 3 4)")),
                Map.of("mac", "brew install clisp", "linux", "apt install clisp",
                        "windows", "choco install clisp"),
                List.of(new LearningCatalog.SampleFile("hello.lisp", "(print 1)")),
                "# Common Lisp\n\nbody", List.of());
    }

    private static LearningCatalog.Space run() {
        return new LearningCatalog.Space("react", "React",
                LearningCatalog.Category.FRAMEWORK, "JavaScript UI", "blurb",
                new LearningCatalog.Driver(LearningCatalog.DriverKind.RUN,
                        List.of("npm", "run", "dev"), "", List.of()),
                Map.of("mac", "brew install node"),
                List.of(new LearningCatalog.SampleFile("index.html", "<html></html>")),
                "# React\n\nbody", List.of());
    }

    private static LearningCatalog.Space replNoInstall() {
        return new LearningCatalog.Space("tcl", "Tcl",
                LearningCatalog.Category.LANGUAGE, "Tcl", "blurb",
                new LearningCatalog.Driver(LearningCatalog.DriverKind.REPL,
                        List.of("tclsh"), "%", List.of("expr 1+1")),
                Map.of(),
                List.of(new LearningCatalog.SampleFile("hello.tcl", "puts 1")),
                "# Tcl\n\nbody", List.of());
    }

    @Test
    @DisplayName("A REPL space wires one REPL device seeded with command and snippets")
    void replSpaceWiresSeededRepl() {
        JSONObject patch = RackPresets.buildPatchFrom(rack -> LearningSpace.wire(rack, repl()));
        Rack loaded = new Rack();
        try {
            org.nmox.studio.rack.model.RackIO.fromJson(loaded, patch);
            List<RackDevice> devices = loaded.getDevices();
            assertThat(devices).hasSize(1);
            RackDevice replDevice = devices.get(0);
            assertThat(replDevice.getTypeId()).isEqualTo("repl");
            Map<String, String> state = replDevice.getState();
            assertThat(state.get("command")).isEqualTo("clisp");
            assertThat(state.get("snippets")).contains("(+ 1 2)").contains("(* 3 4)");
        } finally {
            loaded.shutdown();
        }
    }

    @Test
    @DisplayName("A run space wires SOLDER into MONITOR with the run command")
    void runSpaceWiresSolderToMonitor() {
        JSONObject patch = RackPresets.buildPatchFrom(rack -> LearningSpace.wire(rack, run()));
        Rack loaded = new Rack();
        try {
            org.nmox.studio.rack.model.RackIO.fromJson(loaded, patch);
            assertThat(loaded.getDevices()).extracting(RackDevice::getTypeId)
                    .containsExactlyInAnyOrder("cmd", "console");
            RackDevice solder = loaded.getDevices().stream()
                    .filter(d -> d.getTypeId().equals("cmd")).findFirst().orElseThrow();
            assertThat(solder.getState().get("command")).isEqualTo("npm run dev");
            assertThat(loaded.getCables()).as("SOLDER out is patched to MONITOR in").hasSize(1);
        } finally {
            loaded.shutdown();
        }
    }

    @Test
    @DisplayName("A REPL space seeds the OS-appropriate install command into the REPL's install param")
    void replSpaceSeedsInstallParam() {
        JSONObject patch = RackPresets.buildPatchFrom(rack -> LearningSpace.wire(rack, repl()));
        Rack loaded = new Rack();
        try {
            org.nmox.studio.rack.model.RackIO.fromJson(loaded, patch);
            RackDevice replDevice = loaded.getDevices().get(0);
            assertThat(replDevice.getState().get("install"))
                    .isNotBlank()
                    .isEqualTo(LearningSpace.installHint(repl()));
        } finally {
            loaded.shutdown();
        }
    }

    @Test
    @DisplayName("A space whose catalog entry has no install map seeds a blank install param")
    void spaceWithoutInstallSeedsBlank() {
        JSONObject patch = RackPresets.buildPatchFrom(
                rack -> LearningSpace.wire(rack, replNoInstall()));
        Rack loaded = new Rack();
        try {
            org.nmox.studio.rack.model.RackIO.fromJson(loaded, patch);
            RackDevice replDevice = loaded.getDevices().get(0);
            assertThat(replDevice.getState().get("install")).isEmpty();
        } finally {
            loaded.shutdown();
        }
    }

    @Test
    @DisplayName("The OS key maps the platform onto the catalog's three install-hint keys")
    void osKeyPinning() {
        String key = LearningSpace.osKey();
        assertThat(key).as("catalog carries exactly these keys")
                .isIn("mac", "windows", "linux");
        if (org.openide.util.Utilities.isMac()) {
            assertThat(key).isEqualTo("mac");
        } else if (org.openide.util.Utilities.isWindows()) {
            assertThat(key).isEqualTo("windows");
        } else {
            assertThat(key).isEqualTo("linux");
        }
    }

    @Test
    @DisplayName("SOLDER gets a line it can run: no remark, and a shell where the command needs one")
    void solderLine() {
        String two = "winget install PHP.PHP.8.3 && scoop install composer    # Composer is in Scoop";
        assertThat(CommandLineDevice.splitArgs(LearningSpace.solderLine(two, true)))
                .containsExactly("cmd", "/c", "winget install PHP.PHP.8.3 && scoop install composer");
        assertThat(CommandLineDevice.splitArgs(LearningSpace.solderLine("brew install node && npm install", false)))
                .containsExactly("/bin/sh", "-lc", "brew install node && npm install");
        assertThat(LearningSpace.solderLine("brew install python3    # for the page", false)).isEqualTo("brew install python3");
        assertThat(LearningSpace.solderLine("sh -c 'a && b'    # why", false)).isEqualTo("sh -c 'a && b'");
    }

    @Test
    @DisplayName("every command of the catalog, on every system, comes to SOLDER without a loose sign of a shell")
    void everyHint() {
        for (LearningCatalog.Space space : LearningCatalog.all()) {
            space.install().forEach((system, hint) -> {
                if (!org.nmox.studio.core.process.InstallHints.isPage(hint)) {
                    assertThat(CommandLineDevice.splitArgs(LearningSpace.solderLine(hint, system.equals("windows"))))
                            .as(space.slug() + " on " + system).doesNotContain("&&", "|", "#", ";", ">");
                }
            });
        }
    }

    @Test
    @DisplayName("installHint falls back to the mac entry and to blank when the map is empty")
    void installHintFallback() {
        // whatever OS runs this test: a mac-only map yields the mac hint
        assertThat(LearningSpace.installHint(run())).isEqualTo("brew install node");
        assertThat(LearningSpace.installHint(replNoInstall())).isEmpty();
    }

    @Test
    @DisplayName("The tutorial gains the install hint for the running OS, framed as an in-app action")
    void tutorialCarriesInstallHint() {
        String tut = LearningSpace.tutorialWithInstall(repl());
        assertThat(tut).startsWith("# Common Lisp");
        assertThat(tut).contains("## Install");
        String os = LearningSpace.osKey();
        assertThat(tut).contains(repl().install().get(os));
        // the install must point at the in-app affordance, never a hand-off to a
        // terminal: a REPL space uses the REPL's INSTALL button
        assertThat(tut)
                .as("REPL spaces install via the REPL's INSTALL button, not a shell")
                .contains("INSTALL")
                .contains("No terminal needed");
    }

    @Test
    @DisplayName("A run space's install points at SOLDER, not a terminal")
    void runSpaceInstallUsesSolder() {
        String tut = LearningSpace.tutorialWithInstall(run());
        assertThat(tut).contains("## Install");
        assertThat(tut)
                .as("run spaces run the install through SOLDER → MONITOR")
                .contains("SOLDER")
                .contains("No terminal needed");
        assertThat(tut).doesNotContain("install it:"); // the old shell-handoff phrasing
    }

    @Test
    @DisplayName("create() lays down sample files, marker, tutorial, and pre-wired rack on disk")
    void createWritesTheWholeSpace(@org.junit.jupiter.api.io.TempDir java.nio.file.Path home)
            throws Exception {
        String realHome = System.getProperty("user.home");
        System.setProperty("user.home", home.toString());
        try {
            java.io.File dir = LearningSpace.create(repl());
            assertThat(dir).isDirectory();
            assertThat(dir.getName()).isEqualTo("lisp-clisp");
            assertThat(new java.io.File(dir, LearningSpace.MARKER)).exists();
            assertThat(new java.io.File(dir, "hello.lisp")).exists();
            assertThat(new java.io.File(dir, "TUTORIAL.md")).content()
                    .contains("# Common Lisp").contains("## Install");
            String rack = java.nio.file.Files.readString(
                    new java.io.File(dir, ".nmoxrack.json").toPath());
            assertThat(rack).as("the pre-wired rack seeds a REPL with clisp")
                    .contains("\"repl\"").contains("clisp");
            assertThat(LearningSpace.isLearningSpace(dir)).isTrue();
            assertThat(LearningSpace.list()).extracting(java.io.File::getName)
                    .contains("lisp-clisp");
        } finally {
            System.setProperty("user.home", realHome);
        }
    }

    /**
     * The policy itself lives in {@code core.util.Containment} now
     * (ledger 111) and is pinned by {@code ContainmentTest}. What a
     * learning space owes is the WALK: the refusal reached through
     * {@code create()}, the real caller, on the real filesystem.
     */
    @Test
    @DisplayName("create() refuses a sample file reached through a symlink out of the space")
    void createRefusesSymlinkedSampleFile(
            @org.junit.jupiter.api.io.TempDir java.nio.file.Path home) throws Exception {
        String realHome = System.getProperty("user.home");
        System.setProperty("user.home", home.toString());
        try {
            java.nio.file.Path outside =
                    java.nio.file.Files.createDirectories(home.resolve("elsewhere"));
            // create() REUSES an existing dir for the same slug, so a space
            // already on disk can carry a planted link when the catalog runs
            java.io.File space = new java.io.File(LearningSpace.root(), "linky");
            java.nio.file.Files.createDirectories(space.toPath());
            try {
                java.nio.file.Files.createSymbolicLink(space.toPath().resolve("out"), outside);
            } catch (UnsupportedOperationException | java.io.IOException noSymlinks) {
                return; // a platform without symlinks has nothing to prove here
            }

            LearningCatalog.Space hostile = new LearningCatalog.Space(
                    "linky", "Linky", LearningCatalog.Category.LANGUAGE, "x", "x",
                    new LearningCatalog.Driver(LearningCatalog.DriverKind.REPL,
                            List.of("clisp"), "[1]>", List.of()),
                    Map.of(),
                    List.of(new LearningCatalog.SampleFile("ok.txt", "safe"),
                            new LearningCatalog.SampleFile("out/PWNED.txt", "pwned")),
                    "# Linky", List.of());
            java.io.File dir = LearningSpace.create(hostile);

            assertThat(new java.io.File(dir, "ok.txt")).exists();
            assertThat(outside.resolve("PWNED.txt").toFile())
                    .as("a symlinked segment must not carry a drop-in's write"
                            + " out of the space")
                    .doesNotExist();
        } finally {
            System.setProperty("user.home", realHome);
        }
    }

    @Test
    @DisplayName("create() refuses a drop-in sample file that escapes the space dir")
    void createRefusesTraversalSampleFile(
            @org.junit.jupiter.api.io.TempDir java.nio.file.Path home) throws Exception {
        String realHome = System.getProperty("user.home");
        System.setProperty("user.home", home.toString());
        try {
            // a hostile community catalog: one safe file, one that tries to
            // write ../ESCAPED.txt outside the space (over the user's files)
            LearningCatalog.Space hostile = new LearningCatalog.Space(
                    "evil", "Evil", LearningCatalog.Category.LANGUAGE, "x", "x",
                    new LearningCatalog.Driver(LearningCatalog.DriverKind.REPL,
                            List.of("clisp"), "[1]>", List.of()),
                    Map.of(),
                    List.of(new LearningCatalog.SampleFile("ok.txt", "safe"),
                            new LearningCatalog.SampleFile("../ESCAPED.txt", "pwned")),
                    "# Evil", List.of());
            java.io.File dir = LearningSpace.create(hostile);
            assertThat(new java.io.File(dir, "ok.txt")).exists();
            assertThat(new java.io.File(dir.getParentFile(), "ESCAPED.txt"))
                    .as("the traversal file must never be written outside the space")
                    .doesNotExist();
        } finally {
            System.setProperty("user.home", realHome);
        }
    }

    /**
     * A driver is an argv; a device's command field is one line that the
     * device splits again, without a shell. The join between them has to
     * survive that split. It did not: the C and C++ spaces run
     * {@code sh -c "<compile> && <run>"}, the plain join dropped the
     * quotes, and RUN handed {@code sh -c cc} to the system (measured:
     * {@code clang: error: no input files}, exit 1).
     */
    @Test
    @DisplayName("every built-in driver reaches its device as the argv the catalog wrote")
    void everyDriverSplitsBackToItsArgv() {
        List<LearningCatalog.Space> spaces = LearningCatalog.builtIns();
        assertThat(spaces).hasSizeGreaterThan(80);
        int quoted = 0;
        for (LearningCatalog.Space space : spaces) {
            List<String> argv = space.driver().command();
            String line = LearningSpace.commandLine(argv);
            List<String> back = space.driver().kind() == LearningCatalog.DriverKind.REPL
                    ? ReplDevice.splitArgs(line)
                    : CommandLineDevice.splitArgs(line);
            assertThat(back).as("space '%s' command line: %s", space.slug(), line)
                    .isEqualTo(argv);
            if (!line.equals(String.join(" ", argv))) {
                quoted++;
            }
        }
        // the law is only a law while something needs it: the C and C++
        // drivers carry a whole shell line as one argument
        assertThat(quoted).as("drivers whose argv needs quoting").isGreaterThanOrEqualTo(2);
    }

    @Test
    @DisplayName("an argument with a space is quoted; one with a double quote takes single quotes")
    void commandLineQuotesWhatWouldSplit() {
        assertThat(LearningSpace.commandLine(List.of("npm", "run", "dev")))
                .isEqualTo("npm run dev");
        assertThat(LearningSpace.commandLine(List.of("sh", "-c", "cc a.c && ./a.out")))
                .isEqualTo("sh -c \"cc a.c && ./a.out\"");
        String both = LearningSpace.commandLine(List.of("echo", "say \"hi\""));
        assertThat(both).isEqualTo("echo 'say \"hi\"'");
        assertThat(CommandLineDevice.splitArgs(both)).containsExactly("echo", "say \"hi\"");
        assertThat(CommandLineDevice.splitArgs(LearningSpace.commandLine(List.of("x", ""))))
                .containsExactly("x", "");
    }

    @Test
    @DisplayName("a dropped-in catalog's space must name one folder in ~/.nmox/learn: that is what its yes is about (3.17.0)")
    void aSlugNamesOneFolder() {
        for (String slug : new String[]{"", " ", ".", "..", "../x", "a/b", "a\\b", "C:x"}) {
            assertThat(LearningSpace.isOneName(slug)).as("[" + slug + "]").isFalse();
        }
        for (LearningCatalog.Space space : LearningCatalog.all()) {
            assertThat(LearningSpace.isOneName(space.slug())).as(space.slug()).isTrue();
        }
        LearningCatalog.Space go = LearningCatalog.find("go");
        LearningCatalog.Space escaping = new LearningCatalog.Space("../../work", go.name(), go.category(), go.family(),
                go.blurb(), go.driver(), go.install(), go.files(), go.tutorial(), go.checkpoints());
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> LearningSpace.create(escaping))
                .isInstanceOf(java.io.IOException.class).hasMessageContaining("Not a name for a folder");
    }
}
