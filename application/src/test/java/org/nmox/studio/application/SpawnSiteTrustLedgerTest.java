package org.nmox.studio.application;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Stream;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The spawn-site trust ledger (v1.224.0): every {@code
 * CommandExecutor.run(} caller in the product's main sources must be
 * CLASSIFIED here — either it gates the spawn with Workspace Trust
 * (directly or via its one calling chain), or the argv is provably not
 * project-controlled and the blessing is written down. A NEW caller
 * fails this test until a human classifies it, because the v1.223.0
 * find proved the alternative: Run Focused Test spawned project
 * runners ungated for ~190 releases, missed by two dedicated security
 * sweeps that each fixed every site they knew about. Enumeration
 * beats recollection.
 *
 * <p>Since 3.17.0 the populations are read from the COMPILED classes
 * ({@link ClassCensus}), not from source: regular expressions over source
 * were out-spelled twice, by a static import and by a method reference.
 * Source is still read where a row claims something about a file's text.
 * A row's key is the class's full name.
 *
 * <p>What this test cannot see, so that nobody reads it as more than it is:
 * <ul>
 * <li>a class or method name put together at run time and handed to
 * reflection. A name written whole is a string constant and is counted, and
 * so is every {@code Method.invoke} whatever it invokes
 * ({@link #REFLECTION_LEDGER});</li>
 * <li>native code: what a loaded library or a downcall does. Loading one is
 * counted ({@link #loadsWhatItNames}), what it then runs is not;</li>
 * <li>a process started inside a library the product calls: the platform's
 * own windows (its Terminal, its Team menu, its Maven and Gradle support),
 * a JDBC driver, the browser engine;</li>
 * <li>whether a gate that is present is also right. That is what the tests
 * of {@code WorkspaceTrust} and of each device are for.</li>
 * </ul>
 */
class SpawnSiteTrustLedgerTest {

    /**
     * file basename → why it may spawn. GATED = calls
     * WorkspaceTrust/TrustQuestion before the spawn; GATED-BY-CALLER = the
     * only path to it gates; BLESSED = argv is not project-controlled,
     * reason stated.
     */
    private static final Map<String, String> LEDGER = Map.ofEntries(
            Map.entry("org.nmox.studio.tools.npm.WebProjectActionProvider",
                "GATED: requestTrust before Run/Build/Test/Clean (v1.103.0)"),
            Map.entry("org.nmox.studio.tools.npm.NpmService",
                "GATED: requestTrust before script runs; fixed-tool npm ls/--version excluded (v1.103.0)"),
            Map.entry("org.nmox.studio.editor.testing.RunFocusedTestAction",
                "GATED: requestTrustForFile before the runner spawn (v1.223.0; 3.17.0 asks as for one file: "
            + "a test file lying directly in the home folder or the default workspace is the person's own)"),
            Map.entry("org.nmox.studio.rack.projectstudio.ProjectConfigDialog",
                "GATED: requestTrust before npm add/remove — installs run project lifecycle scripts (v1.224.0)"),
            Map.entry("org.nmox.studio.editor.lsp.LanguageServerInstaller",
                "GATED: requestTrust on the project-local branch; global installs are our own fixed argv in $HOME (v1.224.0)"),
            Map.entry("org.nmox.studio.rack.projectstudio.NewProjectDialog",
                "GATED: requestTrust before the dependency install, for the product's own templates and "
            + "for dropped-in ones (3.17.0). The wizard makes the folder (targetState refuses one that is "
            + "there, generate one that is not empty) and stores the yes for its own templates, so for them "
            + "the folder itself is not asked about; what lies ABOVE it is not the wizard's, and a "
            + "project made inside an untrusted clone is asked about. This row read 'in a directory the "
            + "wizard itself just created, trust pre-granted', and nothing looked at the folder around it"),
            Map.entry("org.nmox.studio.ui.actions.NewExperimentAction",
                "GATED: requestTrust before the experiment's install (3.17.0). The experiments home was "
            + "trusted when Experiments.create made it, so nothing is asked there; until 3.17.0 this row "
            + "said 'in the pre-trusted experiments home' and the code took the home's word for it"),
            Map.entry("org.nmox.studio.rack.model.RackDevice",
                "GATED: every door from a device to a process asks Workspace Trust about the folder "
            + "the process will start in, whose .env is read into its environment (refusal and "
            + "mayStartIn, both final; 3.17.0). exec asks it itself, before the last run is stopped "
            + "or the lane is reached. execDecided, which holds the one CommandExecutor.run, is for "
            + "a caller that has just asked and wants its refusal to read as a refusal: its callers "
            + "are enumerated in CALLER_GATED below. In the home folder and the default workspace "
            + "nobody is asked, because a yes there would cover every clone beneath: a device on "
            + "OwnFolderStarts' measured list starts, and every other says NOTHING IS STARTED IN THIS FOLDER "
            + "(OwnFolderStartsLedgerTest derives that population from DeviceType). This row read "
            + "GATED-BY-CALLER, 'reachable only through CommandDevice.launch, whose trustCheck "
            + "gates before exec', and both halves were false: PREFLIGHT, the REPL's INSTALL and "
            + "the git device's `git add -A` reached exec without launch, and launch asked only "
            + "where a device required a manifest, so GIT, SSH, TUNNEL, VITALS, BENCH, ANVIL and "
            + "the static dev servers never asked. Measured with their argv in a hostile folder: "
            + "`npx serve` ran the folder's own node_modules/.bin/serve, `git status` its "
            + "core.fsmonitor, `git commit` its hook"),
            Map.entry("org.nmox.studio.rack.docker.DockerPanelTopComponent",
                "GATED: askToStartHere (requestTrust about the folder and its repository, with its reason; docker is handed that one folder) before Build Image and Run Container, through DockerizeGate, "
            + "which says a Keep Safe on the status line (3.17.0). This row read BLESSED for 'our "
            + "own fixed docker verbs', and `docker build .` is aimed at the folder: it builds the "
            + "Dockerfile found there, and the image is then run with a published port. The "
            + "panel's polled verbs are DockerClient's, in the other ledger"),
            Map.entry("org.nmox.studio.ui.actions.NgSchematicAction",
                "GATED: requestTrust before ng generate — the CLI and the project's "
            + "schematics execute the repo's own code (v1.239.0)"),
            Map.entry("org.nmox.studio.tools.vscode.VsCodeTaskSearchProvider",
                "GATED: requestTrust on the project before a .vscode/tasks.json task spawns — the "
            + "task's command is the repository's own text; npm-type tasks go to NpmService's "
            + "own gate (v3.1.0)")
    );

    /**
     * How many {@code CommandExecutor.run} calls each classified file holds.
     * A row argues for the spawn somebody read; a second call added to a
     * file already listed was argued for by nobody, and a ledger keyed by
     * file name alone could not see it (3.17.0 review).
     */
    private static final Map<String, Integer> RUN_SITES = Map.ofEntries(
            Map.entry("org.nmox.studio.tools.npm.WebProjectActionProvider", 1), Map.entry("org.nmox.studio.tools.npm.NpmService", 1),
            Map.entry("org.nmox.studio.editor.testing.RunFocusedTestAction", 1), Map.entry("org.nmox.studio.rack.projectstudio.ProjectConfigDialog", 1),
            Map.entry("org.nmox.studio.editor.lsp.LanguageServerInstaller", 1), Map.entry("org.nmox.studio.rack.projectstudio.NewProjectDialog", 1),
            Map.entry("org.nmox.studio.ui.actions.NewExperimentAction", 1), Map.entry("org.nmox.studio.rack.model.RackDevice", 1),
            Map.entry("org.nmox.studio.rack.docker.DockerPanelTopComponent", 1), Map.entry("org.nmox.studio.ui.actions.NgSchematicAction", 1),
            Map.entry("org.nmox.studio.tools.vscode.VsCodeTaskSearchProvider", 1));

    /** A call of, or a method reference to, the rack's {@code CommandExecutor.run}. */
    private static boolean runsACommand(ClassCensus.Site site) {
        return site.ref().owner().equals("org/nmox/studio/rack/engine/CommandExecutor") && site.ref().name().equals("run");
    }

    @Test
    @DisplayName("every CommandExecutor.run caller is classified in the trust ledger")
    void everySpawnSiteIsClassified() throws IOException {
        Map<String, Integer> found = classes().count(SpawnSiteTrustLedgerTest::runsACommand);
        // CommandExecutor.java itself hosts the primitive, not a call site
        found.remove("org.nmox.studio.rack.engine.CommandExecutor");
        assertThat(found.keySet())
                .as("a spawn site missing from the ledger is UNCLASSIFIED — decide "
                        + "whether its argv is project-controlled, gate it or bless "
                        + "it IN THE LEDGER, and only then add it here")
                .isEqualTo(new TreeSet<>(LEDGER.keySet()));
        assertThat(found)
                .as("a file's row covers the calls that were read when it was written: a new call "
                        + "in a listed file is a new site. Re-argue the row, then change the count")
                .isEqualTo(new java.util.TreeMap<>(RUN_SITES));
    }

    /** Every module's compiled classes, read once. */
    private static ClassCensus census;

    private static synchronized ClassCensus classes() throws IOException {
        if (census == null) {
            census = ClassCensus.ofModules(Path.of(".."), modules());
        }
        return census;
    }

    /**
     * The product's modules, from the root pom. The list was spelled out
     * in four scans, and a module added to the build was in none of them
     * until somebody remembered.
     */
    static java.util.List<String> modules() throws IOException {
        java.util.List<String> modules = new java.util.ArrayList<>();
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("<module>\\s*([^<\\s]+)\\s*</module>")
                .matcher(Files.readString(Path.of("..", "pom.xml")).replace("\r\n", "\n"));
        while (m.find()) {
            assertThat(Path.of("..", m.group(1))).as("a module the root pom names").isDirectory();
            modules.add(m.group(1));
        }
        assertThat(modules).as("the root pom was read")
                .contains("core", "editor", "tools", "rack", "project", "ui", "apiclient", "dbstudio", "web3", "infra");
        return modules;
    }

    /** Core's package that hosts the primitives everybody else is counted for calling. */
    private static final String PRIMITIVES = "org/nmox/studio/core/process/";

    /**
     * Everything but the primitives themselves. Until 3.24.6 this was
     * "every module but core"; since the Docker client moved there, a class
     * of core that starts something is a row like any other module's.
     */
    private static boolean outsideThePrimitives(ClassCensus.Site site) {
        return !(site.module().equals("core") && site.type().startsWith(PRIMITIVES));
    }

    private static String codeOf(String path) throws IOException {
        return code(Files.readString(Path.of(path)));
    }

    @Test
    @DisplayName("the GATED classifications are true: each gated file references the trust service")
    void gatedFilesReallyGate() throws IOException {
        Map<String, String> paths = Map.of(
                "org.nmox.studio.tools.npm.WebProjectActionProvider", "../tools/src/main/java/org/nmox/studio/tools/npm/WebProjectActionProvider.java",
                "org.nmox.studio.tools.npm.NpmService", "../tools/src/main/java/org/nmox/studio/tools/npm/NpmService.java",
                "org.nmox.studio.editor.testing.RunFocusedTestAction", "../editor/src/main/java/org/nmox/studio/editor/testing/RunFocusedTestAction.java",
                "org.nmox.studio.rack.projectstudio.ProjectConfigDialog", "../rack/src/main/java/org/nmox/studio/rack/projectstudio/ProjectConfigDialog.java",
                "org.nmox.studio.editor.lsp.LanguageServerInstaller", "../editor/src/main/java/org/nmox/studio/editor/lsp/LanguageServerInstaller.java",
                "org.nmox.studio.tools.vscode.VsCodeTaskSearchProvider", "../tools/src/main/java/org/nmox/studio/tools/vscode/VsCodeTaskSearchProvider.java",
                "org.nmox.studio.ui.actions.NgSchematicAction", "../ui/src/main/java/org/nmox/studio/ui/actions/NgSchematicAction.java",
                "org.nmox.studio.rack.projectstudio.NewProjectDialog", "../rack/src/main/java/org/nmox/studio/rack/projectstudio/NewProjectDialog.java",
                "org.nmox.studio.ui.actions.NewExperimentAction", "../ui/src/main/java/org/nmox/studio/ui/actions/NewExperimentAction.java",
                "org.nmox.studio.ui.actions.CheckMyWorkAction", "../ui/src/main/java/org/nmox/studio/ui/actions/CheckMyWorkAction.java");
        for (Map.Entry<String, String> e : paths.entrySet()) {
            assertThat(codeOf(e.getValue()))
                    .as(e.getKey() + " is classified GATED — the gate must exist in its CODE: a comment "
                            + "that names it satisfied this check until 3.17.0")
                    .contains(e.getKey().endsWith("RunFocusedTestAction")
                            ? "if (!org.nmox.studio.rack.service.WorkspaceTrust.requestTrustForFile(file, focused.dir())) {"
                            : "WorkspaceTrust.requestTrust(");
        }
        // these three once rested on where the folder is or who made it; the question comes before the spawn
        for (String asker : java.util.List.of("org.nmox.studio.rack.projectstudio.NewProjectDialog",
                "org.nmox.studio.ui.actions.NewExperimentAction", "org.nmox.studio.ui.actions.CheckMyWorkAction")) {
            String src = codeOf(paths.get(asker));
            int asks = src.indexOf("WorkspaceTrust.requestTrust(dir)) {");
            int runs = asker.endsWith("CheckMyWorkAction") ? src.indexOf("Checkpoints.run(dir, c, runner)")
                    : src.indexOf("CommandExecutor.run(");
            assertThat(asks).as(asker + " asks").isPositive();
            assertThat(runs).as(asker + " asks first").isGreaterThan(asks);
        }
        assertThat(code("// WorkspaceTrust.requestTrust(dir)\n/* WorkspaceTrust.requestTrust(dir) */ spawn();"))
                .as("the stripper this gate reads through").doesNotContain("requestTrust");
        // the Docker window's one door: the question, then the spawn it guards
        String docker = codeOf("../rack/src/main/java/org/nmox/studio/rack/docker/DockerPanelTopComponent.java");
        int dockerGate = docker.indexOf(
                "DockerizeGate.start(dir, org.nmox.studio.rack.service.WorkspaceTrust::askToStartHere, this::status, () -> {");
        assertThat(dockerGate).as("Build Image and Run Container ask").isPositive();
        assertThat(docker.indexOf("CommandExecutor.run(")).as("and the spawn is what the gate runs").isGreaterThan(dockerGate);
        assertThat(codeOf("../rack/src/main/java/org/nmox/studio/rack/docker/DockerizeGate.java"))
                .contains("String refused = dir == null ? RackDevice.UNTRUSTED : question.apply(dir);")
                .contains("if (refused != null) {");
        // the rack engine's own doors (3.17.0): exec asks before it hands over to
        // execDecided, and execDecided is the only place the process is made
        String device = codeOf("../rack/src/main/java/org/nmox/studio/rack/model/RackDevice.java");
        assertThat(device).contains("WorkspaceTrust::requestTrust")
                .contains("protected final boolean mayStartIn(File workingDir) {");
        assertThat(device).contains("protected final String refusal(File workingDir) {");
        int asks = device.indexOf("String refused = refusal(workingDir);");
        int handsOver = device.indexOf("execDecided(command, extraEnv, workingDir, onLine, onExit);");
        int decided = device.lastIndexOf("protected final void execDecided(");
        assertThat(asks).as("exec asks").isPositive();
        assertThat(handsOver).as("and only then hands over").isGreaterThan(asks);
        assertThat(decided).isGreaterThan(handsOver);
        assertThat(device.indexOf("launchSeq.incrementAndGet()")).as("nothing of a launch happens outside execDecided")
                .isGreaterThan(decided);
        assertThat(device.indexOf("CommandExecutor.run(")).isGreaterThan(decided);
        // web3's forge buttons ask through the seam: they do not know the rack
        assertThat(codeOf("../web3/src/main/java/org/nmox/studio/web3/ui/ForgeRuns.java"))
                .as("Contract Studio's forge build/test execute the repo's Foundry "
                        + "project (ffi = host commands) — asked about through TrustQuestion (v1.224.0)")
                .contains("if (!TrustQuestion.ask(dir)) {");
        // and the rack answers it, with its one question
        assertThat(codeOf("../rack/src/main/java/org/nmox/studio/rack/service/RackTrustQuestion.java"))
                .contains("@ServiceProvider(service = TrustQuestion.class)").contains("return WorkspaceTrust.requestTrust(projectDir);");
    }

    /**
     * Doors that do not ask, because whoever calls them has: each caller
     * is named with the number of its calls, so a new caller, or a second
     * call in an old one, fails here until somebody has read it (3.17.0
     * review: a GATED-BY-CALLER row was a promise about files nobody listed).
     */
    private record CallerGated(String door, java.util.function.Predicate<ClassCensus.Site> call, String itself,
            Map<String, Integer> callers) {
    }

    private static java.util.function.Predicate<ClassCensus.Site> calls(String type, String method) {
        return site -> site.ref().owner().equals(type) && site.ref().name().equals(method);
    }

    private static final java.util.List<CallerGated> CALLER_GATED = java.util.List.of(
            new CallerGated("DockerClient.run: hands docker whatever verb it is given", calls("org/nmox/studio/core/docker/DockerClient", "run"),
                    "org.nmox.studio.core.docker.DockerClient", Map.of("org.nmox.studio.rack.docker.DockerPanelTopComponent", 1)),
            new CallerGated("RackDevice.execDecided: each caller asks refusal about the same folder first",
                    // by name on any type: a device calls it on itself, and the compiled owner is the device
                    site -> site.ref().name().equals("execDecided"), "org.nmox.studio.rack.model.RackDevice",
                    Map.of("org.nmox.studio.rack.devices.CommandDevice", 2, "org.nmox.studio.rack.devices.GitDevice", 1, "org.nmox.studio.rack.devices.PreflightDevice", 1,
                            "org.nmox.studio.rack.devices.ReplDevice", 1, "org.nmox.studio.rack.devices.ExtensionDevice", 1)),
            new CallerGated("InteractiveProcess.start: the REPL device asks before START",
                    calls("org/nmox/studio/rack/engine/InteractiveProcess", "start"), "org.nmox.studio.rack.engine.InteractiveProcess",
                    Map.of("org.nmox.studio.rack.devices.ReplDevice", 1)),
            new CallerGated("JsDebugServer.start: every debug door asks requestTrust before an adapter exists",
                    calls("org/nmox/studio/editor/debug/dap/JsDebugServer", "start"),
                    "org.nmox.studio.editor.debug.dap.JsDebugServer", Map.of("org.nmox.studio.editor.debug.DapDebugAction", 1, "org.nmox.studio.editor.debug.BrowserDebugAction", 1)),
            new CallerGated("TerminalDoor.open: the Ops Hub hands it an SshTarget argv and the home folder",
                    calls("org/nmox/studio/infra/ops/ui/TerminalDoor", "open"), "org.nmox.studio.infra.ops.ui.TerminalDoor",
                    Map.of("org.nmox.studio.infra.ops.ui.OpsHubTopComponent", 2)));

    @Test
    @DisplayName("every caller of a door that leaves the question to its caller is named, with its number of calls")
    void everyCallerOfACallerGatedDoorIsNamed() throws IOException {
        for (CallerGated door : CALLER_GATED) {
            Map<String, Integer> found = classes().count(door.call());
            found.remove(door.itself());
            assertThat(found).as(door.door() + ". A new caller, or a new call: read it, see that it asks, then name it")
                    .isEqualTo(new java.util.TreeMap<>(door.callers()));
        }
        // each execDecided caller asks in its own code
        for (String caller : java.util.List.of("devices/CommandDevice.java", "devices/GitDevice.java",
                "devices/PreflightDevice.java", "devices/ReplDevice.java", "devices/ExtensionDevice.java")) {
            String src = codeOf("../rack/src/main/java/org/nmox/studio/rack/" + caller);
            java.util.regex.Matcher asks = java.util.regex.Pattern.compile("\\b(?:startRefusal|refusal)\\(").matcher(src);
            assertThat(asks.find()).as(caller + " asks").isTrue();
            assertThat(asks.start()).as(caller + " asks BEFORE its first decided start").isLessThan(src.indexOf("execDecided("));
        }
    }

    /**
     * Who reads trust, and how (3.17.0's review): the cables, the notice
     * and MAESTRO went by a folder's NAME while every tool went by where
     * the folder really is, so a project opened through a link was trusted
     * for its tools and at rest for its cables. There is one rule now,
     * {@code TrustRule.trustedRoot}, by the real path, and
     * {@code isTrusted} is that rule. A new reader is named here, whether
     * it asks the rule or the rack's class that hands it on; a second
     * rule (another reader of the stored names) fails here.
     */
    @Test
    @DisplayName("every reader of trust is named, and there is one rule beneath them all: the real path")
    void oneRuleForEveryReaderOfTrust() throws IOException {
        String trust = "org/nmox/studio/core/trust/TrustRule";
        Map<String, Integer> readers = classes().count(calls(trust, "isTrusted").or(calls(HANDS_ON, "isTrusted")));
        assertThat(readers.remove(HANDS_ON.replace('/', '.'))).as("handed on, once").isEqualTo(1);
        assertThat(readers).isEqualTo(new java.util.TreeMap<>(Map.of(
                "org.nmox.studio.editor.lsp.ServerTrust", 1, // whether JSON's and YAML's servers, which start anyway, may ask the network (3.24.11)
                "org.nmox.studio.rack.devices.MasterControlDevice", 1, // RUN SEQUENCE's question
                "org.nmox.studio.rack.model.Rack", 1, // the cables
                "org.nmox.studio.rack.service.TrustWithdrawal", 3, // where no yes is left: what may start, what is ended, what is counted (3.24.0)
                "org.nmox.studio.rack.service.RackService", 1))); // the at-rest notice; what resumes
        Map<String, Integer> rule = classes().count(calls(trust, "trustedRoot"));
        rule.remove(trust.replace('/', '.'));
        assertThat(rule).as("the rule itself, outside its own class: git's ceiling")
                .isEqualTo(Map.of("org.nmox.studio.core.trust.TrustedFolders", 1));
        Set<String> readsTheStoredNames = new TreeSet<>();
        for (ClassCensus.Site site : classes().sites()) {
            if (site.ref().owner().equals("org/nmox/studio/core/trust/TrustStore") && site.ref().name().equals("names")) {
                readsTheStoredNames.add(site.method());
            }
        }
        assertThat(readsTheStoredNames).as("the stored names are read by the one rule, by the list of those no longer counted, to wake them, and to show them to the person, none of them a second answer")
                .containsExactly("setAside", "trustedFolders", "trustedRoot", "wakeBeneath");
    }

    /** The rack's class that asks the person: it hands the rule on to the modules that know the rack. */
    private static final String HANDS_ON = "org/nmox/studio/rack/service/WorkspaceTrust";

    /**
     * Who may change what is stored (3.24.15). While the store lay in the
     * rack its exports were locked to four friends; {@code core} has no
     * friends, so any class in the product can reach {@code TrustRule.trust}
     * now. Each one that does is named here with what makes it the person's
     * own yes, and so is each that takes a yes back.
     */
    @Test
    @DisplayName("who stores a yes, and who takes one back, is named: the dialog, and what the person has just made themselves")
    void whoChangesWhatIsStored() throws IOException {
        Set<String> writers = Set.of("trust", "allowAbove", "withdraw", "forgetAboveNoFolder", "clearForTest", "whenForgotten",
                "storeAsAnOlderVersionDid");
        assertThat(callers(Set.of(RULE, HANDS_ON), writers)).as("a new writer: say here what makes it the person's own answer").isEqualTo(Map.of(
                "org.nmox.studio.rack.service.WorkspaceTrust", "allowAbove clearForTest trust whenForgotten", // the questions' yes; it hands the rest on
                "org.nmox.studio.rack.service.TrustWithdrawal", "forgetAboveNoFolder withdraw", // Options, where a yes is taken back
                "org.nmox.studio.rack.projectstudio.NewProjectDialog", "trust", // the project the person has just had made
                "org.nmox.studio.rack.projectstudio.Experiments", "trust", // the folder the IDE makes for its own experiments
                "org.nmox.studio.rack.projectstudio.LearningSpace", "trust", // and the one for the learning spaces
                "org.nmox.studio.rack.service.DocsStaging", "trust")); // the same pictures' scenes that run a project: refused unless the store is the one in memory (ForgeKeepsNoGrantGateTest)
    }

    @Test
    @DisplayName("the store is changed by the rule and by nobody else, so the refusals in the rule are the store's")
    void onlyTheRuleReachesTheStore() throws IOException {
        String core = "org/nmox/studio/core/trust/";
        assertThat(callers(Set.of(core + "TrustStore", core + "FoldersAbove"),
                Set.of("keep", "remember", "drop", "clearForTest", "allow", "keepOnlyFor"))).isEqualTo(Map.of(
                "org.nmox.studio.core.trust.TrustRule", "allow clearForTest drop keep keepOnlyFor remember",
                "org.nmox.studio.core.trust.TrustStore", "remember")); // the joined value of old, taken over
    }

    /**
     * {@code startAssuming} counts a folder as trusted because its caller
     * says so. While that was a third argument of {@code start}, any class
     * could say it and look like one that asks.
     */
    @Test
    @DisplayName("who may say 'count this folder as trusted' for one decision is named: whoever has just heard the person say it")
    void whoAssumes() throws IOException {
        assertThat(callers(Set.of(RULE, HANDS_ON), Set.of("startAssuming", "startHereAssuming"))).isEqualTo(Map.of(
                "org.nmox.studio.core.trust.TrustRule", "startAssuming", // start(), which assumes nothing
                "org.nmox.studio.rack.service.WorkspaceTrust", "startAssuming startHereAssuming", // handed on
                "org.nmox.studio.rack.model.RackDevice", "startAssuming startHereAssuming", // the yes to its own question
                "org.nmox.studio.rack.service.CommitHooks", "startHereAssuming", // the yes for this one commit
                "org.nmox.studio.rack.service.GitQuestion", "startHereAssuming")); // the yes for this one command
    }

    /** The rule and what is stored. */
    private static final String RULE = "org/nmox/studio/core/trust/TrustRule";

    /** Every class that calls one of {@code methods} of {@code owners}, by its FULL name, and which: a simple name can be anybody's. */
    private static Map<String, String> callers(Set<String> owners, Set<String> methods) throws IOException {
        Map<String, TreeSet<String>> found = new java.util.TreeMap<>();
        for (ClassCensus.Site site : classes().sites()) {
            if (owners.contains(site.ref().owner()) && methods.contains(site.ref().name())) {
                found.computeIfAbsent(site.source(), any -> new TreeSet<>()).add(site.ref().name());
            }
        }
        Map<String, String> said = new java.util.TreeMap<>();
        found.forEach((type, names) -> said.put(type, String.join(" ", names)));
        return said;
    }

    /**
     * Who changes the question. {@code refusal} and {@code mayStartIn} are
     * final; what a device can change is the folder asked about, the seam
     * asked through, and (the command devices) what is decided before a
     * start. Each declaration is named with its reason, and a new one fails
     * here. Read from the compiled classes: every method of the rack taking
     * one {@code File} under one of these names.
     */
    private static final Map<String, String> QUESTION_OVERRIDES = Map.of(
            "org.nmox.studio.rack.model.RackDevice", "4: declares refusal and mayStartIn (both final), askTrust and folderToAsk",
            "org.nmox.studio.rack.devices.CommandDevice", "2: askTrust through the family's trustCheck seam; startRefusal, which is "
                    + "refusal unless a device has more to decide",
            "org.nmox.studio.rack.devices.GitDevice", "1: startRefusal, which is the same rule as every device's and adds what git said when "
                    + "it has no repository to work in",
            "org.nmox.studio.rack.devices.PreflightDevice", "1: askTrust through trustCheck",
            "org.nmox.studio.rack.devices.ReplDevice", "1: askTrust through trustCheck",
            "org.nmox.studio.rack.devices.MasterControlDevice", "1: askTrust through trustCheck, for RUN SEQUENCE's one question",
            "org.nmox.studio.rack.devices.ExtensionDevice", "1: askTrust through its trustGate seam");

    private static final Set<String> QUESTION_METHODS = Set.of("mayStartIn", "refusal", "startRefusal", "askTrust", "folderToAsk");

    @Test
    @DisplayName("every device that changes which folder is asked about, or through what, is named with its reason")
    void everyChangeToTheQuestionIsNamed() throws IOException {
        Map<String, Integer> found = new java.util.TreeMap<>();
        for (ClassCensus.Declared method : classes().declared()) {
            if (method.module().equals("rack") && QUESTION_METHODS.contains(method.method())
                    && method.descriptor().startsWith("(Ljava/io/File;)")
                    && method.type().matches("org/nmox/studio/rack/(model|devices)/[A-Za-z]+")) {
                found.merge(method.source(), 1, Integer::sum);
            }
        }
        Map<String, Integer> named = new java.util.TreeMap<>();
        QUESTION_OVERRIDES.forEach((file, why) -> named.put(file, Integer.valueOf(why.substring(0, why.indexOf(':')))));
        assertThat(found).as("an override of the trust question nobody argued for").isEqualTo(named);
        assertThat(codeOf("../rack/src/main/java/org/nmox/studio/rack/model/RackDevice.java"))
                .as("whether to ask is nobody's to override").contains("protected final boolean mayStartIn(")
                .contains("protected final String refusal(");
    }

    /**
     * The second enumeration (v1.234.0 review): {@code
     * ProcessSupport.builder(} callers outside core. The v1.230.0 sass
     * spawn was correctly gated but INVISIBLE to the ledger above —
     * builder() is the lower door into the same room, and a future
     * edit could have ungated it without failing any build.
     */
    private static final Map<String, String> BUILDER_LEDGER = Map.ofEntries(
            Map.entry("org.nmox.studio.editor.debug.DapDebugAction",
                "GATED: Python is asked whether it has debugpy (3.24.18), inside the same gated call and in the same "
                + "folder as the adapter that follows; `import` can find a file of the project's, as the adapter's own "
                + "start can, so it runs through runTrusted"),
            Map.entry("org.nmox.studio.editor.debug.dap.JsDebugServer",
                "GATED-BY-CALLER: every debug action requestTrusts before any spawn (v1.37.0); the "
                + "`node --version` floor check ahead of the adapter is the same fixed tool, inside the same gate"),
            Map.entry("org.nmox.studio.editor.format.PrettierFormatter",
                "GATED: which code runs is named by the settings prettier reads, whichever prettier reads "
                + "them (measured with 3.9.6: a .prettierrc, a prettier.config.cjs, a package.json and a "
                + "package.yaml each ran the folder's own plugin under a global prettier). On save nothing "
                + "is started unless the project and every folder prettier could read settings from are trusted "
                + "(its own walk goes past a .git and past a package.json that only depends on it: settingsFolders); "
                + "Format with Prettier asks about each. This row read 'project-local .bin/prettier only when "
                + "isTrusted; else the global tool' until 3.17.0, and the global tool ran the clone's plugin"),
            Map.entry("org.nmox.studio.editor.sass.SassCompiler",
                "GATED: resolveBinary asks mayStart about the folder holding node_modules before the "
                + "project-local .bin/sass (v1.230.0). The person's own sass reads the .scss it is given and "
                + "what that imports, and runs none of it; in a project nobody trusted it is started in the "
                + "neutral folder with both files by full path, because a version manager's shim reads the "
                + "folder it is started in (3.17.0)"),
            Map.entry("org.nmox.studio.core.docker.DockerClient",
                "BLESSED: runs in: the neutral folder (the builder's default; the client names none). "
                + "Measured with docker 29.10.2 in a hostile folder (.env naming DOCKER_HOST, "
                + "DOCKER_CONFIG and DOCKER_CONTEXT, a .docker/config.json naming a credential "
                + "helper and plugin directories, a compose file): version, ps, images, volume ls, "
                + "network ls, system df, stats and both prunes read no file of the folder and spoke "
                + "only to the address the environment gave. `docker compose` is the verb that "
                + "reads the folder (.env, compose.yaml), and the client never sends it (3.17.0; "
                + "this row said 'fixed verbs', which answered another question)"),
            Map.entry("org.nmox.studio.core.trust.GitWhere",
                "GATED: `git rev-parse --absolute-git-dir --git-common-dir --show-toplevel`, the one "
                + "question git is asked about a folder before anything else of git's runs there "
                + "(3.17.0). Started only in a folder whose real path is inside a trusted folder "
                + "(TrustRule.start checks that first), with no GIT_ variable inherited, "
                + "bounded, never on the event thread. The repository it answers about may be one "
                + "nobody trusted, which is the case the question is for, so what rev-parse runs was "
                + "measured (git 2.54.0, GitWhereRunsNothingTest): with core.fsmonitor, core.hooksPath "
                + "and every hook, pager, editor, sshCommand, askPass, diff.external, a clean/smudge/"
                + "process filter, an alias named rev-parse, uploadpack and receivepack, a credential "
                + "helper, gpg.program and an include.path all naming a program, none was started. The "
                + "second call is `git --version` in the neutral folder, only after the first could "
                + "not be started: whether there is a git at all"),
            Map.entry("org.nmox.studio.rack.engine.CommandExecutor",
                "BLESSED-PRIMITIVE: deliberately un-gated (v1.103.0 law) — trust is the caller's job, "
                + "and the CommandExecutor.run ledger above enumerates those callers. runs in: "
                + "the folder its caller names, which is why every caller is a row"),
            Map.entry("org.nmox.studio.rack.engine.InteractiveProcess",
                "GATED-BY-CALLER: its one caller, the REPL device, asks Workspace Trust before START "
                + "(3.17.0). This row read BLESSED, 'the user's chosen tool, not a project-controlled "
                + "argv': the command is an LCD saved in the folder's own .nmoxrack.json, and the "
                + "interpreter starts in the project folder and reads it. Measured there: `irb` ran "
                + ".irbrc, `iex` ran .iex.exs, `python3 -i` imported the folder's readline.py"),
            Map.entry("org.nmox.studio.web3.ui.ForgeRuns",
                "GATED: forge build/test ask through core.spi.TrustQuestion (v1.224.0)"),
            // the runBounded callers, visible since the scan widened (v2.39.1):
            Map.entry("org.nmox.studio.ui.actions.CheckMyWorkAction",
                "GATED: requestTrust on the aimed folder before any check runs (3.17.0). The argv is the "
                + "catalog's, law-checked by the parser (a bare tool name, no shell), and the tool runs "
                + "the FOLDER's code (`go test`). This row read 'in the pre-trusted ~/.nmox/learn home', "
                + "and the code asked only whether the folder holds a file called .nmox-learn: a clone "
                + "dressed with one ran its tests unasked (measured by the 3.17.0 review)"),
            Map.entry("org.nmox.studio.ui.browser.fx.ComplexTextShaping",
                "BLESSED: the IDE's own runtime `java` running our own ShapingAttach class from the "
                + "jar it just wrote, with this process's pid — nothing project-controlled; only when "
                + "self-attach is refused, as on an install updated in-app without the conf flag (v2.171.0). "
                + "runs in: the neutral folder (runBounded with no folder); the JVM is named by its "
                + "full path and the jar by its own"),
            Map.entry("org.nmox.studio.rack.devices.CommandProbe",
                "GATED: a fixed tool-version argv is still a tool started IN the project folder, and "
                + "the tool reads the folder first: measured on an untrusted clone, `mix hex.info` "
                + "evaluated its mix.exs, `npm view` asked the registry its .npmrc named, and "
                + "`git status` ran its core.fsmonitor. Every probe now asks Workspace Trust before "
                + "the spawn (git through gitMayRun) and answers NOT_TRUSTED without one (3.14.0; "
                + "this entry read BLESSED, never project-controlled, until then)"),
            Map.entry("org.nmox.studio.infra.ops.OpsHub",
                "BLESSED: `ssh-keygen -R <host> -f <the Hub's own known_hosts>` after a host is destroyed, "
                + "so its reused address is not refused (3.11.0); fixed argv, the host validated by SshTarget, "
                + "the file under ~/.nmox/ops and never the user's own. runs in: the neutral folder "
                + "(runBounded with no folder); ssh-keygen is handed the one file it edits by -f"),
            Map.entry("org.nmox.studio.infra.ops.ui.ReducedMotion",
                "BLESSED: macOS `defaults read com.apple.universalaccess reduceMotion`, a fixed argv "
                + "read once per session off the EDT so the HUD honours the system's Reduce Motion "
                + "(3.11.0); runs nothing of a project's. runs in: the neutral folder (runBounded "
                + "with no folder); it reads the person's own preferences domain"),
            Map.entry("org.nmox.studio.infra.ops.remote.ProcessRemoteRunner",
                "BLESSED: the user's own `ssh` with a Hub-built argv (SshTarget refuses option-looking "
                + "and shell-looking names; the remote line is a fixed probe script or a DeployPlan "
                + "whose only spliced values are a validated slug, two ports and a digit stamp). "
                + "Nothing of a project runs on THIS machine: what the line carries runs on a server "
                + "the user named and confirmed (3.11.0 Ops Hub); the project is only READ, bounded "
                + "and with secrets left out, to become the bundle on stdin. runs in: the neutral "
                + "folder (the builder's default; the runner names none); ssh reads ~/.ssh and the "
                + "Hub's own known_hosts, and no file of the folder it is started in"),
            Map.entry("org.nmox.studio.rack.projectstudio.EnvironmentDoctor",
                "BLESSED: the fixed probe table's own `tool --version` argv, bounded (v1.106.0). "
                + "runs in: the neutral folder (runBounded with no folder). That is the defence, not "
                + "the argv: measured in a hostile folder, `npm --version` read the folder's .npmrc "
                + "and the file it named as globalconfig"),
            Map.entry("org.nmox.studio.ui.actions.GitSetupAction",
                "BLESSED: the user's own `git config --global` with fixed words and a value "
                + "from GitSetup's constant table (3.2.0) — reads with --get, writes only on "
                + "Apply, Close the default button; nothing a project controls is executed. "
                + "runs in: the neutral folder (runBounded with no folder), and --global names the "
                + "person's own configuration file whatever the folder"),
            Map.entry("org.nmox.studio.rack.service.GitStatusLine",
                "GATED: fixed `git` argv on the aim — porcelain (v1.40.0) and the staged diff of a "
                + "commit draft (v2.50.0). The argv "
                + "is fixed and that was never the whole question: git honours the repository's own "
                + ".git/config, which can name programs to run (core.fsmonitor for status, measured "
                + "3.5.7). Every spawn is behind GitChip.mayRunProcess, which since 3.5.7 also "
                + "requires the repository's folder to be trusted, and since 3.17.0 asks git's own "
                + "rule (TrustRule.gitMayRun): the folder's real path and the repository git "
                + "itself names from there, both inside a trusted folder, the home folder never. "
                + "Every git argv is GitFacts.own's, which switches core.fsmonitor off: a clone "
                + "recorded in the index is statused under its own configuration"),
            Map.entry("org.nmox.studio.rack.service.GitPullRequests",
                "GATED: fixed `gh` argv on the aim — gh pr list / gh api review comments (read-only, "
                + "v2.51.0/v2.62.0), and gh pr checkout behind the GitCheckoutGuard clean-tree refusal + a "
                + "safe-default confirm (v2.62.0), with GitFacts.own's git status and reset around it. The "
                + "press is behind GitChip.mayRunProcess, whose rule the GitStatusLine row above explains; what "
                + "follows from the list runs in the list's own folder, asked about again by the same rule "
                + "(3.24.13). All six go through one door, ProcessSupport.runTrusted, so a trust taken back "
                + "under a dialog refuses the start"),
            Map.entry("org.nmox.studio.web3.ui.DocsContract",
                "BLESSED: the docs forge's fixed `forge build` in a throwaway fixture project the "
                + "scene itself just wrote, only when -Dnmox.shots.staged runs the forge (v2.164.0) and "
                + "only when the folder was not there before the scene made it (3.17.0). "
                + "runs in: the project folder, which here is that fixture: forge reads the "
                + "foundry.toml and sources the scene wrote a moment before, and no clone's"),
            Map.entry("org.nmox.studio.rack.projectstudio.ImagePress",
                "BLESSED: the user's own cwebp with our fixed flags at an explicit gesture (v1.183.0). "
                + "runs in: the neutral folder since 3.17.0 (it ran in the image's own folder, for "
                + "no reason: the tool, the picture and the output are all named by full path)"),
            Map.entry("org.nmox.studio.tools.npm.NpmService",
                "BLESSED here: only the global package listing rides runBounded; script runs go "
                + "through CommandExecutor and the run-ledger above (v1.103.0). runs in: the neutral "
                + "folder, with -g. Measured with npm 10.9.4 and 11.21.3 in a hostile folder: "
                + "`npm ls -g --depth=0 --json` read none of the folder's files and honoured none of "
                + "its .npmrc, while the same command without -g read the .npmrc and asked the "
                + "registry it named with a value of the environment in the address. The neutral "
                + "folder is there so that one flag is not the whole defence (3.17.0, which also "
                + "added --no-update-notifier: npm followed the listing with a request to the "
                + "registry for its own newest version)"),
            Map.entry("org.nmox.studio.rack.engine.PortScanner",
                "BLESSED: SONAR's fixed lsof/netstat argv — nothing project-controlled. runs in: "
                + "the neutral folder (runBounded with no folder); both read the kernel's tables"),
            Map.entry("org.nmox.studio.editor.blame.LineBlame",
                "GATED: the user's own `git blame --porcelain --no-textconv -- <name>`, "
                + "fixed words with the file's name after `--` so it cannot read as an "
                + "option (3.2.0, line blame). Nothing the repository controls runs: "
                + "blame reads objects and the working file, and --no-textconv refuses the "
                + "one door a checked-in .gitattributes has to a converter program. This "
                + "entry said until 3.5.7 that the config git honours is the user's: it is "
                + "also the repository's own .git/config, so the spawn is GATED on the "
                + "repository's folder being trusted (LineBlame.lookup). "
                + "Bounded (10 s, capped capture, a truncated answer discarded), on its own "
                + "lane, never at boot, never for a file outside a repository"),
            Map.entry("org.nmox.studio.ui.tasks.TasksTopComponent",
                "GATED: the Standup's bounded fixed-argv `git log` (v2.8.0), run only in a "
                + "trusted folder since 3.5.7 (a repository's config can name a gpg.program)"),
            Map.entry("org.nmox.studio.rack.projectstudio.ProjectTemplates",
                "BLESSED: fixed `git` argv in the directory the wizard itself just wrote — "
                + "init/add/commit for the scaffold (v1.62.0) and the lockfile fold's "
                + "log/remote/status/add/amend (v2.85.0); never project-controlled. It holds because "
                + "initGitRepo does nothing in a folder that has a .git already (a promoted experiment, "
                + "3.17.0) and a dropped-in template that carries a .git is refused whole "
                + "(UserTemplates.isGitDirectory): measured, `git add -A` ran the filter such a "
                + "template's .git/config named, before anybody was asked. runs in: the "
                + "project folder, which the wizard created empty, and git reads the .git that its "
                + "own `git init` put there a moment before. Measured with git 2.54.0 for a new "
                + "folder INSIDE a hostile repository (core.fsmonitor, core.hooksPath and "
                + "init.templateDir set in the parent): init, add -A and commit ran none of them, "
                + "where `git status` in a sibling folder with no init ran the fsmonitor. Every "
                + "later verb is behind that init succeeding, or behind the folder's own .git"),
            Map.entry("org.nmox.studio.editor.lsp.LanguageServers",
                "BLESSED: the rust-analyzer `--version` liveness probe and the 3.5.5 probes that "
                + "ask an interpreter whether a server package is installed — the user's own PATH "
                + "tool via ToolLocator, fixed argv, no working dir (v1.351.0). runs in: the "
                + "neutral folder (runBounded with no folder, 3.14.0). The servers "
                + "themselves are GATED at launch(): a server that runs the project's code waits "
                + "for trust, every binary classified in ServerTrust and held by "
                + "ServerTrustLedgerTest (3.5.6); a project-local server binary was already "
                + "behind isTrusted (v1.102.0). Invisible to the substring scan until v2.85.0"));

    /**
     * The third enumeration (3.17.0): a process made without
     * {@code ProcessSupport}. Neither scan above sees one, and three files
     * do it: the language servers' launch, the Python and Go debug adapters,
     * and the Ops Hub's terminal door, which reaches the platform's own
     * {@code NativeProcessBuilder} by reflection and was in no ledger until
     * the 3.17.0 review read for the class's name and not for a constructor.
     */
    private static final Map<String, String> RAW_LEDGER = Map.ofEntries(
            Map.entry("org.nmox.studio.editor.lsp.LanguageServers",
                "GATED: launch() asks ServerTrust before the server is resolved or started (3.5.6); "
                + "the server starts in the project's folder, or the neutral one for a file in no project"),
            Map.entry("org.nmox.studio.editor.debug.DapDebugAction",
                "GATED: every debug door asks requestTrust about the trust root before an adapter "
                + "is started (v1.37.0); debugpy and dlv start in the debugged file's folder"),
            Map.entry("org.nmox.studio.rack.service.FilterPasses",
                "GATED: a filter program of git's settings, which JGit would start itself and hands over where it "
                + "alone knows the repository: a submodule, or a file changed in the IDE (3.24.21). FilterGate.mayRunIn "
                + "asks TrustRule about that repository on the same thread, right before the start, and lets the file "
                + "pass unchanged when it is not trusted. runs in: the repository's folder, through startIn, with GIT_DIR "
                + "as JGit sets it; over when the file is through, so it is not kept for the end of trust"),
            Map.entry("org.nmox.studio.infra.ops.ui.TerminalDoor",
                "BLESSED: `ssh` or `mosh` in a Terminal tab, to a host of the Ops Hub, at the "
                + "person's own Connect, Logs or Shell (3.11.0). The argv is SshTarget's, which "
                + "refuses option-looking and shell-looking names, and a container's name is "
                + "checked against docker's rule before it is put in the remote line; nothing of a "
                + "project is named or read, and what the line carries runs on the server. "
                + "runs in: the folder its caller names, and its two callers (CALLER_GATED) both "
                + "name the home folder, where ssh reads the person's own ~/.ssh and the Hub's "
                + "known_hosts. Both pass ProcessSupport.neutralDir, which is an absolute folder even in a "
                + "JVM with no usable home. It carries the same limits on git as every other child "
                + "(ProcessSupport.gitFence), except that the platform's builder cannot drop a GIT_ "
                + "variable the IDE itself was started with"));

    /**
     * How many raw process sites each classified file holds: see
     * {@link #RUN_SITES}. TerminalDoor's are the six names it hands to
     * reflection, which is the only way it reaches the platform's builder.
     */
    private static final Map<String, Integer> RAW_SITES = Map.of(
            "org.nmox.studio.editor.lsp.LanguageServers", 1, "org.nmox.studio.editor.debug.DapDebugAction", 2, "org.nmox.studio.infra.ops.ui.TerminalDoor", 6,
            "org.nmox.studio.rack.service.FilterPasses", 2);

    static final String PROCESS_BUILDER = "java/lang/ProcessBuilder";

    /**
     * One way out: a class (or, where {@code owner} ends in a slash, a
     * package) and the methods of it that count; no methods means every one.
     * {@code class} is the class named as a literal, which is how reflection
     * gets hold of it.
     */
    record Api(String owner, String... methods) {

        boolean is(ClassCensus.Site site) {
            String type = site.ref().owner();
            return (owner.endsWith("/") ? type.startsWith(owner) : type.equals(owner))
                    && (methods.length == 0 || Set.of(methods).contains(site.ref().name()));
        }
    }

    private static boolean any(java.util.List<Api> apis, ClassCensus.Site site) {
        return apis.stream().anyMatch(api -> api.is(site));
    }

    /**
     * A process made without ProcessSupport: the JDK's two makers, whatever
     * variable holds them; the platform's execution packages, old and new;
     * a terminal's pseudo-console, JNA (which can call the system's own
     * spawn), and the JDK's own interpreter, which starts a second JVM and
     * runs what it is given.
     */
    private static final java.util.List<Api> MAKERS = java.util.List.of(
            new Api(PROCESS_BUILDER, "<init>", "startPipeline", "class"),
            new Api("java/lang/Runtime", "exec", "class"),
            new Api("org/netbeans/modules/nativeexecution/"),
            new Api("org/netbeans/api/extexecution/"),
            new Api("org/netbeans/modules/extexecution/"),
            new Api("org/netbeans/spi/extexecution/"),
            new Api("org/openide/execution/"),
            new Api("com/pty4j/"),
            new Api("com/sun/jna/"),
            new Api("org/eclipse/jgit/util/FS", "runInShell", "execute", "runProcess", "runHookIfPresent", "class"),
            new Api("jdk/jshell/"));

    static boolean makesAProcess(ClassCensus.Site site) {
        return any(MAKERS, site);
    }

    /**
     * Code brought in by name: whatever a {@code META-INF/services} file on
     * the class path lists, and a native library. Neither starts a process
     * by itself; what comes in may, and no census reads it.
     */
    private static final java.util.List<Api> LOADERS = java.util.List.of(
            new Api("java/util/ServiceLoader", "load", "loadInstalled"),
            new Api("java/lang/System", "load", "loadLibrary"),
            new Api("java/lang/Runtime", "load", "loadLibrary"));

    static boolean loadsWhatItNames(ClassCensus.Site site) {
        return any(LOADERS, site);
    }

    /** A method called, or got hold of, through reflection: the call names nothing a census can read. */
    private static final java.util.List<Api> REFLECTORS = java.util.List.of(
            new Api("java/lang/reflect/Method", "invoke"),
            new Api("java/lang/invoke/MethodHandles$Lookup", "findVirtual", "findStatic", "findConstructor",
                    "findSpecial", "bind", "unreflect", "unreflectSpecial", "unreflectConstructor"));

    static boolean callsByReflection(ClassCensus.Site site) {
        return any(REFLECTORS, site);
    }

    /** What a class name written in a string contains when it names one of the {@link #MAKERS} or the desktop's doors. */
    private static final java.util.List<String> MAKER_NAMES = java.util.List.of(
            "ProcessBuilder", "java.lang.Runtime", "nativeexecution", "extexecution", "java.awt.Desktop",
            "org.openide.execution", "com.pty4j", "com.sun.jna", "jdk.jshell", "HtmlBrowser", "HostServices");

    /** A class named in a string, for {@code Class.forName}: the reflective spelling of {@link #makesAProcess}. */
    static boolean namesAProcessMaker(String constant) {
        return MAKER_NAMES.stream().anyMatch(constant::contains);
    }

    /** {@code ProcessBuilder.start}: whoever calls it holds a builder that somebody made. */
    static boolean startsABuilder(ClassCensus.Site site) {
        // by itself, or through the door that asks whether trust was taken back meanwhile (3.24.0)
        return site.ref().name().equals("start") && (site.ref().owner().equals(PROCESS_BUILDER)
                || site.ref().owner().equals("org/nmox/studio/core/process/StartedIn"));
    }

    @Test
    @DisplayName("every process made without ProcessSupport outside core is classified too, and its gate is in its source")
    void everyRawSpawnIsClassified() throws IOException {
        Map<String, Integer> found = classes().count(site -> outsideThePrimitives(site) && makesAProcess(site));
        classes().countStrings(SpawnSiteTrustLedgerTest::namesAProcessMaker).forEach((file, n) -> {
            if (!CORE_FILES.contains(file)) {
                found.merge(file, n, Integer::sum);
            }
        });
        assertThat(found.keySet())
                .as("a process started without ProcessSupport is seen by neither ledger above: "
                        + "use ProcessSupport.builder, or gate it and classify it here")
                .isEqualTo(new TreeSet<>(RAW_LEDGER.keySet()));
        assertThat(found).as("a new site in a listed file: re-argue the row, then change the count")
                .isEqualTo(new java.util.TreeMap<>(RAW_SITES));
        assertThat(codeOf("../editor/src/main/java/org/nmox/studio/editor/lsp/LanguageServers.java"))
                .contains("ServerTrust.refuses(command.get(0), dir)");
        assertThat(codeOf("../editor/src/main/java/org/nmox/studio/editor/debug/DapDebugAction.java"))
                .contains("WorkspaceTrust.requestTrustForFile(");
        assertThat(classes().count(calls("org/nmox/studio/rack/service/FilterPasses", "through")))
                .as("only the gate hands out a filter that runs").isEqualTo(Map.of("org.nmox.studio.rack.service.FilterGate", 1));
        // the limits on git every child carries, and the folder it starts in, are put by one method:
        // a builder made here goes through it too, once for each builder
        Map<String, Integer> made = classes().count(site -> outsideThePrimitives(site)
                && site.ref().owner().equals(PROCESS_BUILDER) && site.ref().name().equals("<init>"));
        Map<String, Integer> fenced = classes().count(calls("org/nmox/studio/core/process/ProcessSupport", "startIn"));
        made.forEach((file, n) -> assertThat(fenced.getOrDefault(file, 0))
                .as(file + " makes " + n + " ProcessBuilder(s): each is given to ProcessSupport.startIn")
                .isGreaterThanOrEqualTo(n));
        // and what cmd.exe would read in a batch file's arguments is quoted by one method, before the start
        Map<String, Integer> quoted = classes().count(calls("org/nmox/studio/core/process/BatchCommand", "toStart"));
        made.forEach((file, n) -> assertThat(quoted.getOrDefault(file, 0))
                .as(file + " makes " + n + " ProcessBuilder(s): each command line goes through BatchCommand.toStart")
                .isGreaterThanOrEqualTo(n));
    }

    @Test
    @DisplayName("a process is given its folder in one place, with the limits on git: nobody else calls ProcessBuilder.directory")
    void theFolderIsGivenInOnePlace() throws IOException {
        assertThat(classes().count(site -> site.ref().owner().equals(PROCESS_BUILDER)
                && site.ref().name().equals("directory")))
                .as("use ProcessSupport.startIn(builder, folder): it also stops git from looking for a "
                        + "repository above the folder the person trusted")
                .isEqualTo(Map.of("org.nmox.studio.core.process.ProcessSupport", 1));
    }

    @Test
    @DisplayName("whoever starts a ProcessBuilder is a row of one of the ledgers: a builder handed on is still started by somebody")
    void everyStarterIsClassified() throws IOException {
        Set<String> classified = new TreeSet<>(BUILDER_LEDGER.keySet());
        classified.addAll(RAW_LEDGER.keySet());
        assertThat(classes().count(site -> outsideThePrimitives(site) && startsABuilder(site)).keySet())
                .as("a file that starts a ProcessBuilder it neither made nor asked ProcessSupport for: "
                        + "find where the builder comes from, and classify this file with it")
                .isSubsetOf(classified);
    }

    /**
     * Who starts a program and does not hand it to {@code StartedIn}
     * (3.24.0): when a folder's trust is taken back, what they started is
     * not ended with it, and here is why it need not be.
     */
    private static final Map<String, String> NOT_ENDED_WITH_TRUST = Map.of(
            "org.nmox.studio.editor.format.PrettierFormatter", "one file's formatting, killed at its own time limit",
            "org.nmox.studio.editor.sass.SassCompiler", "one file's compiling, killed at its own time limit",
            "org.nmox.studio.core.docker.DockerClient", "a fixed docker verb in the neutral folder, for no project",
            "org.nmox.studio.tools.npm.NpmService", "`npm --version` and its kin: a fixed tool's own answer, over at once",
            "org.nmox.studio.infra.ops.remote.ProcessRemoteRunner", "ssh to the person's own server, for no project");

    @Test
    @DisplayName("a program that can outlive the press that started it is known by its folder, so that it ends when the folder's trust is taken back")
    void whatIsStartedIsKnownByItsFolder() throws IOException {
        Map<String, Integer> starts = classes().count(site -> outsideThePrimitives(site) && startsABuilder(site));
        Map<String, Integer> noted = new java.util.TreeMap<>(classes().count(site -> outsideThePrimitives(site)
                && calls("org/nmox/studio/core/process/StartedIn", "start").test(site)));
        Map<String, Integer> kept = classes().count(site -> outsideThePrimitives(site) && calls("org/nmox/studio/core/process/StartedIn", "keep").test(site));
        assertThat(kept).as("whoever may start something where nobody trusts the folder asks again itself; "
                + "every other start goes through StartedIn.start, which refuses once trust was taken back")
                .isEqualTo(Map.of("org.nmox.studio.editor.lsp.LanguageServers", 1));
        kept.forEach((who, times) -> noted.merge(who, times, Integer::sum));
        starts.keySet().removeAll(NOT_ENDED_WITH_TRUST.keySet());
        assertThat(noted).as("each start is given to StartedIn.start or keep with the folder it is for; "
                + "or say in NOT_ENDED_WITH_TRUST why it is over by itself").isEqualTo(starts);
        assertThat(noted.keySet()).as("and nobody is on both lists").doesNotContainAnyElementsOf(NOT_ENDED_WITH_TRUST.keySet());
    }

    /**
     * The census of CORE (3.17.0). Core was left out of the scans above
     * because it hosts the primitives the other modules are counted for
     * calling, and so nothing counted core: a second way to make a process
     * added there would have been in no ledger. Every method of core that
     * can reach a process, through any chain of calls inside core, is
     * named here with its contract, and the callers of each, in core's
     * other packages too, are the population of {@link #BUILDER_LEDGER}.
     */
    private static final Map<String, String> CORE_PRIMITIVES = Map.of(
            "ProcessSupport.builder",
            "returns a ProcessBuilder and starts nothing: the augmented PATH, stdin closed, no git or npm "
            + "prompt, and the NEUTRAL folder until its caller names another. It asks nobody: trust is the "
            + "caller's, and every caller is a row",
            "ProcessSupport.runBounded",
            "builder(), started and waited for: both streams drained, the capture capped, the child killed "
            + "at the timeout. The folder is its caller's (null is the neutral folder), and the four-argument "
            + "form hands the child's environment to its caller before the start. It asks nobody",
            "ProcessSupport.runTrusted",
            "runBounded for a command that runs because its folder is trusted (3.24.0): the caller has asked, and "
            + "StartedIn.start refuses it when that trust was taken back meanwhile");

    /** Core's own source files that make a process: the one place a {@code new ProcessBuilder} is at home. */
    private static final Set<String> CORE_FILES = Set.of("org.nmox.studio.core.process.ProcessSupport");

    private static Set<String> coreClosure() throws IOException {
        // the Docker client is a row itself, and whoever hands it a verb is a CALLER_GATED one;
        // GitWhere is a row itself too, and no other package can call it: the next test holds that
        return classes().closure("core", SpawnSiteTrustLedgerTest::makesAProcess).stream()
                .filter(method -> !method.startsWith("org/nmox/studio/core/docker/DockerClient.")
                        && !method.startsWith(GIT_WHERE + ".")).collect(java.util.stream.Collectors.toCollection(TreeSet::new));
    }

    private static final String GIT_WHERE = "org/nmox/studio/core/trust/GitWhere";

    /**
     * The class that asks git came into {@code core} with the trust rule
     * (3.24.15). It starts git in a folder its caller names and asks nobody,
     * because its caller is the rule that has just found the folder trusted.
     */
    @Test
    @DisplayName("only the trust rule's own package can have git asked where a repository is")
    void gitIsAskedByTheRuleOnly() throws IOException {
        assertThat(codeOf("../core/src/main/java/org/nmox/studio/core/trust/GitWhere.java")).contains("\nfinal class GitWhere {");
        Set<String> packages = new TreeSet<>();
        for (ClassCensus.Site site : classes().sites()) {
            if (site.ref().owner().equals(GIT_WHERE)) {
                packages.add(site.type().substring(0, site.type().lastIndexOf('/')));
            }
        }
        assertThat(packages).containsExactly("org/nmox/studio/core/trust");
    }

    @Test
    @DisplayName("every method of core that can make a process is a named primitive with its contract")
    void everyCorePrimitiveIsNamed() throws IOException {
        assertThat(classes().count(site -> site.module().equals("core") && makesAProcess(site)))
                .as("core makes a process in one place").isEqualTo(Map.of("org.nmox.studio.core.process.ProcessSupport", 1));
        assertThat(classes().countStrings(SpawnSiteTrustLedgerTest::namesAProcessMaker).keySet())
                .as("and names no process-making class for reflection").doesNotContainAnyElementsOf(CORE_FILES);
        Set<String> doors = new TreeSet<>();
        Set<String> closure = coreClosure();
        for (ClassCensus.Declared method : classes().declared()) {
            if (method.module().equals("core") && !method.hidden()
                    && closure.contains(method.type() + "." + method.method())) {
                doors.add(method.type().substring(method.type().lastIndexOf('/') + 1) + "." + method.method());
            }
        }
        assertThat(doors)
                .as("a method of core that reaches a process and is not private: it is a door every other "
                        + "module can use. Write its contract here, and its callers join BUILDER_LEDGER")
                .isEqualTo(new TreeSet<>(CORE_PRIMITIVES.keySet()));
    }

    /**
     * What is handed to the desktop (3.17.0): {@code Desktop.browse} gives
     * an address to the person's browser and {@code Desktop.open} a file to
     * whatever the system opens it with. Neither is a process of ours and
     * neither asks Workspace Trust, so each says whose address or file it
     * is. No census counted these before.
     */
    private static final Map<String, String> DESKTOP_LEDGER = Map.ofEntries(
            Map.entry("org.nmox.studio.rack.devices.BrowserDevice", "1: BROWSER's OPEN. The address is the device's URL read-out, which a rack "
                    + "file can set, or one that arrived on its URL jack; only http and https are handed on. In a "
                    + "folder nobody trusted no cable reaches OPEN (Rack.cablesCarry), so it is the person's press "
                    + "on an address they can read"),
            Map.entry("org.nmox.studio.apiclient.ui.SendPath", "1: a sign-in with OAuth 2 (3.22.0). The "
                    + "address is the request's, which a stranger may have written, so it is opened only after a "
                    + "question that shows it whole beside the address that gets the code; https only, but for this machine"),
            Map.entry("org.nmox.studio.rack.service.ServingLinks", "1: Open on GitHub and its kin: an address the IDE built for the person's "
                    + "own gesture"),
            Map.entry("org.nmox.studio.rack.projectstudio.PathActions", "2: Reveal in Finder / Explorer / Files, at the person's menu choice: the "
                    + "file manager is shown the file's folder, and where the desktop cannot do that the FOLDER is "
                    + "opened, never the file"),
            Map.entry("org.nmox.studio.ui.MainWindow", "1: the Welcome tab's own footer links, constants of the product"),
            Map.entry("org.nmox.studio.ui.irc.IrcTopComponent", "1: a link the person clicked in a chat line, when the in-app Browser "
                    + "did not take it. The address is somebody else's text"),
            Map.entry("org.nmox.studio.ui.whatsnew.WhatsNew", "1: the releases page, a constant"),
            Map.entry("org.nmox.studio.ui.browser.EmbeddedBrowserProvider", "1: the in-app Browser's fallback when no engine is present: the "
                    + "address it was asked to show"),
            Map.entry("org.nmox.studio.ui.UpdateCheck", "1: the releases page, a constant"),
            Map.entry("org.nmox.studio.rack.blockstudio.BlockStudioTopComponent", "1: Block Studio's Preview, "
                    + "through the platform's URLDisplayer: http://127.0.0.1 and the port of the preview server this "
                    + "IDE started a moment before, at the person's press. The address is the IDE's; the page is the "
                    + "component on the canvas, as in any browser. Counted by nothing until 3.17.0"),
            Map.entry("org.nmox.studio.ui.report.ReportProblemAction", "1: the issue form, built from the report the person just read"),
            Map.entry("org.nmox.studio.ui.report.AskQuestionAction", "1: the questions page, a constant"));

    private static final java.util.List<Api> DESKTOP = java.util.List.of(
            new Api("java/awt/Desktop", "open", "browse", "edit", "print", "mail", "browseFileDirectory", "class"),
            new Api("org/openide/awt/HtmlBrowser$URLDisplayer", "showURL", "showURLExternal"),
            new Api("javafx/application/HostServices", "showDocument"));

    static boolean handsToTheDesktop(ClassCensus.Site site) {
        return any(DESKTOP, site);
    }

    @Test
    @DisplayName("every address or file handed to the desktop is named, with whose it is")
    void everyDesktopDoorIsNamed() throws IOException {
        Map<String, Integer> named = new java.util.TreeMap<>();
        DESKTOP_LEDGER.forEach((file, why) -> named.put(file, Integer.valueOf(why.substring(0, why.indexOf(':')))));
        assertThat(classes().count(SpawnSiteTrustLedgerTest::handsToTheDesktop))
                .as("Desktop.open hands a file to whatever the system opens it with, and Desktop.browse an "
                        + "address to the browser: say whose it is before it is handed over")
                .isEqualTo(named);
    }

    /**
     * Every method called through reflection (3.17.0), with what it is. The
     * call itself names nothing, so each row says which class and method it
     * reaches and where those names come from: a name out of a project's
     * file would be a way to run anything.
     */
    private static final Map<String, String> REFLECTION_LEDGER = Map.ofEntries(
            Map.entry("org.nmox.studio.core.TerminalPhosphor", "5: the platform Terminal's own TermOptions: getDefault, setBackground, setForeground, "
                    + "setSelectionBackground, storeTo. Class and methods are constants; colours are written"),
            Map.entry("org.nmox.studio.dbstudio.engine.JdbcCore", "2: no-argument getters of a bundled JDBC driver's own connection (its client, socket and transaction state), by constant names: a value's text, "
                    + "and a column's schema"),
            Map.entry("org.nmox.studio.editor.lsp.ServerRestart", "1: the platform LSP client's own restart method, class and method constants. Servers it "
                    + "starts again go through LanguageServers.launch, which asks"),
            Map.entry("org.nmox.studio.editor.lsp.ServerHello", "3: the platform LSP client's own greeting, handed a server that only "
                    + "listens and no process, and lsp4j's own writer (getGson, toJson) for what it said. Constants; the server "
                    + "itself was started by LanguageServers.launch, which asks (3.24.0)"),
            Map.entry("org.nmox.studio.editor.lsp.SilentServerErrors", "2: getResponseError and getCode of an lsp4j exception: two getters"),
            Map.entry("org.nmox.studio.editor.present.OutputFont", "7: the Output window's own options object: its font is read and set, for Presentation Mode. "
                    + "Constants"),
            Map.entry("org.nmox.studio.editor.vscode.ProductHomes", "1: a no-argument method of the platform's autosave controller; the class is a constant and "
                    + "the two callers name the method"),
            Map.entry("org.nmox.studio.infra.ops.ui.TerminalDoor", "20: the platform's process builder and its Terminal window, class and method names all "
                    + "constants: RAW_LEDGER's row says what it starts"),
            Map.entry("org.nmox.studio.rack.service.CommitHooks", "5: what a commit of the git window would run, asked and not run (3.25): the platform's own "
                    + "getRepositoryForWorkingDir, and JGit's getFS, findHook, getConfig and getString. Constants"),
            Map.entry("org.nmox.studio.rack.service.GitCommand", "1: which repository a command of the git window works on: the command's own "
                    + "getRepositoryRoot. A constant"),
            Map.entry("org.nmox.studio.rack.service.GitStatusLine", "2: two doors of the platform's git module, constants: Show Annotations on an open editor "
                    + "and Search History at a repository. Both are its own windows and both read with its own "
                    + "library"),
            Map.entry("org.nmox.studio.ui.DocsWindow", "1: the window system's own handler of a tab dropped on the editor area, "
                    + "userDroppedTopComponents, for the forge's picture of two files side by side. Constants"),
            Map.entry("org.nmox.studio.ui.PopupCensus", "3: the forge's and the tests' reading of a context menu: createPopupMenu and getPopupMenu "
                    + "of an editor's own action. Constants"),
            Map.entry("org.nmox.studio.ui.browser.fx.ComplexTextShaping", "40: the JDK's attach API on this process (attach, loadAgent with the jar this class wrote, "
                    + "detach), its own agent's claim, and JavaFX's own font and text layout classes. "
                    + "Constants; nothing is taken from a page or a project"),
            Map.entry("org.nmox.studio.ui.browser.fx.ShapingAttach", "3: the same attach, loadAgent and detach from the helper JVM ComplexTextShaping starts: its "
                    + "two arguments are that JVM's, a pid and the jar"),
            Map.entry("org.nmox.studio.ui.browser.fx.WebKitTextPath", "12: the JDK's foreign-memory API by constant names: one function of the bundled WebKit "
                    + "library, found by a pinned address, is called to switch its text path. Native code, "
                    + "which this census cannot read; the library is the product's own"),
            Map.entry("org.nmox.studio.ui.keymap.KeymapProfiles", "1: the platform keymap manager's setCurrentProfile, a constant"));

    @Test
    @DisplayName("every method called through reflection is named, with what it reaches")
    void everyReflectiveCallIsNamed() throws IOException {
        Map<String, Integer> named = new java.util.TreeMap<>();
        REFLECTION_LEDGER.forEach((file, why) -> named.put(file, Integer.valueOf(why.substring(0, why.indexOf(':')))));
        assertThat(classes().count(SpawnSiteTrustLedgerTest::callsByReflection))
                .as("Method.invoke can reach a process maker no other scan here would see: read what it "
                        + "calls and where the names come from, then write the row")
                .isEqualTo(named);
    }

    @Test
    @DisplayName("nothing of the product loads a service by the class path's say or a native library")
    void nothingIsLoadedByName() throws IOException {
        assertThat(classes().count(SpawnSiteTrustLedgerTest::loadsWhatItNames))
                .as("the product finds its own services through the platform's Lookup, whose registrations "
                        + "are generated from annotations in these modules. A ServiceLoader or a native library "
                        + "brings in code this census never read: say here what it is, whose it is and why")
                .isEmpty();
    }

    private static final String SPELLINGS = SpawnSpellings.class.getName();

    /** A class invoking each of {@code calls}, for the packages this module's tests cannot be compiled against. */
    private static byte[] classCalling(String type, java.util.List<ClassCensus.Ref> calls) {
        return java.lang.classfile.ClassFile.of().build(java.lang.constant.ClassDesc.ofInternalName(type), made -> {
            for (ClassCensus.Ref call : calls) {
                made.withMethodBody(spelling(call), java.lang.constant.ConstantDescs.MTD_void,
                        java.lang.classfile.ClassFile.ACC_STATIC, body -> body
                                .invokestatic(java.lang.constant.ClassDesc.ofInternalName(call.owner()), call.name(),
                                        java.lang.constant.ConstantDescs.MTD_void)
                                .return_());
            }
        });
    }

    private static String spelling(ClassCensus.Ref call) {
        return call.simpleOwner().replace('$', '_') + "_" + call.name();
    }

    @Test
    @DisplayName("the census sees every spelling of a spawn: a variable, a static import, a method reference, reflection, the desktop")
    void theCensusSeesEverySpelling() throws IOException {
        // One spelling for each branch of each predicate, and the whole answer compared: take a method,
        // a class or a package out of a list above and its spelling is no longer counted here.
        ClassCensus all = ClassCensus.ofModules(Path.of(".."), modules())
                .read("fixture", Path.of("target", "test-classes"));
        Set<String> core = all.closure("core", SpawnSiteTrustLedgerTest::makesAProcess);
        java.util.function.Predicate<ClassCensus.Site> here = site -> site.source().equals(SPELLINGS);
        java.util.function.Function<java.util.function.Predicate<ClassCensus.Site>, Map<String, Integer>> byMethod =
                match -> {
                    Map<String, Integer> found = new java.util.TreeMap<>();
                    all.sites().stream().filter(here.and(match)).forEach(site -> found.merge(site.method(), 1, Integer::sum));
                    return found;
                };

        assertThat(byMethod.apply(SpawnSiteTrustLedgerTest::makesAProcess)).isEqualTo(Map.of(
                "aRuntimeInAVariable", 1, "aConstructorReference", 1, "aClassLiteralForReflection", 1,
                "aPlainConstructor", 1, "aPipeline", 1, "theRuntimesClassLiteral", 1, "theJdksInterpreter", 1));
        assertThat(byMethod.apply(site -> all.reaches(site.ref(), core)))
                .as("a named static import is counted once for each call that follows it")
                .isEqualTo(Map.of("aStaticImportCalledTwice", 2, "aReferenceToACorePrimitive", 1));
        assertThat(byMethod.apply(SpawnSiteTrustLedgerTest::startsABuilder))
                .isEqualTo(Map.of("aMethodReference", 1, "aPlainConstructor", 1));
        assertThat(byMethod.apply(SpawnSiteTrustLedgerTest::handsToTheDesktop))
                .isEqualTo(Map.of("aFileHandedToTheDesktop", 1, "anAddressHandedToTheDesktop", 1, "aFileToEdit", 1,
                        "aFileToPrint", 1, "aLetterToWrite", 1, "aFileShownInItsFolder", 1, "theDesktopsClassLiteral", 1));
        assertThat(byMethod.apply(SpawnSiteTrustLedgerTest::callsByReflection))
                .isEqualTo(Map.of("aMethodInvokedOnARuntime", 1, "aHandleFoundVirtual", 1, "aHandleFoundStatic", 1,
                        "aHandleFoundForAConstructor", 1, "aHandleFoundSpecial", 1, "aHandleBound", 1,
                        "aHandleFromAMethod", 1, "aHandleFromASpecialMethod", 1, "aHandleFromAConstructor", 1));
        assertThat(byMethod.apply(SpawnSiteTrustLedgerTest::loadsWhatItNames))
                .isEqualTo(Map.of("aServiceFromTheClassPath", 1, "aServiceFromThePlatform", 1, "aLibraryByPath", 1,
                        "aLibraryByName", 1, "aLibraryByPathThroughTheRuntime", 1, "aLibraryByNameThroughTheRuntime", 1));
        assertThat(all.stringsOf(SPELLINGS).stream().filter(SpawnSiteTrustLedgerTest::namesAProcessMaker))
                .as("a class name for reflection, one for each entry of MAKER_NAMES and matched by that one alone")
                .containsExactlyInAnyOrder("java.lang.ProcessBuilder", "java.lang.Runtime",
                        "org.netbeans.modules.nativeexecution.api.ExecutionEnvironment",
                        "org.netbeans.api.extexecution.ExecutionService", "java.awt.Desktop",
                        "org.openide.execution.NbProcessDescriptor", "com.pty4j.PtyProcess", "com.sun.jna.Native",
                        "jdk.jshell.JShell", "org.openide.awt.HtmlBrowser$URLDisplayer",
                        "javafx.application.HostServices");
        assertThat(byMethod.apply(site -> site.ref().name().equals("execDecided") || runsACommand(site)))
                .as("nothing here is the rack's").isEmpty();
        assertThat(byMethod.apply(site -> true)).as("the runtime's other methods are none of these")
                .containsKey("notAProcess");

        // what this module's tests are not compiled against, read from a class file made here
        java.util.List<ClassCensus.Ref> makers = java.util.List.of(
                new ClassCensus.Ref("org/netbeans/modules/nativeexecution/api/NativeProcessBuilder", "newLocalProcessBuilder"),
                new ClassCensus.Ref("org/netbeans/api/extexecution/ExecutionService", "newService"),
                new ClassCensus.Ref("org/netbeans/modules/extexecution/base/ExternalProcessBuilder", "call"),
                new ClassCensus.Ref("org/netbeans/spi/extexecution/open/OptionOpenHandler", "open"),
                new ClassCensus.Ref("org/openide/execution/NbProcessDescriptor", "exec"),
                new ClassCensus.Ref("com/pty4j/PtyProcessBuilder", "start"),
                new ClassCensus.Ref("com/sun/jna/Native", "load"));
        java.util.List<ClassCensus.Ref> doors = java.util.List.of(
                new ClassCensus.Ref("org/openide/awt/HtmlBrowser$URLDisplayer", "showURL"),
                new ClassCensus.Ref("org/openide/awt/HtmlBrowser$URLDisplayer", "showURLExternal"),
                new ClassCensus.Ref("javafx/application/HostServices", "showDocument"));
        java.util.List<ClassCensus.Ref> every = new java.util.ArrayList<>(makers);
        every.addAll(doors);
        ClassCensus made = new ClassCensus();
        made.scan("fixture", classCalling("fixture/Platform", every));
        assertThat(made.sites().stream().filter(SpawnSiteTrustLedgerTest::makesAProcess).map(ClassCensus.Site::ref))
                .containsExactlyElementsOf(makers);
        assertThat(made.sites().stream().filter(SpawnSiteTrustLedgerTest::handsToTheDesktop).map(ClassCensus.Site::ref))
                .containsExactlyElementsOf(doors);

        // a method handle kept as a constant: javac writes none today, another compiler may
        ClassCensus held = new ClassCensus();
        held.scan("fixture", java.lang.classfile.ClassFile.of().build(java.lang.constant.ClassDesc.of("fixture.Held"),
                type -> type.withMethodBody("handle", java.lang.constant.ConstantDescs.MTD_void,
                        java.lang.classfile.ClassFile.ACC_STATIC, body -> body
                                .loadConstant(java.lang.constant.MethodHandleDesc.ofMethod(
                                        java.lang.constant.DirectMethodHandleDesc.Kind.VIRTUAL,
                                        java.lang.constant.ClassDesc.of("java.lang.Runtime"), "exec",
                                        java.lang.constant.MethodTypeDesc.ofDescriptor("(Ljava/lang/String;)Ljava/lang/Process;")))
                                .pop().return_())));
        assertThat(held.count(SpawnSiteTrustLedgerTest::makesAProcess)).isEqualTo(Map.of("fixture.Held", 1));
    }

    @Test
    @DisplayName("a row's key is the class's full name: two files of one name in two packages are two rows")
    void aRowIsAFullName() {
        ClassCensus made = new ClassCensus();
        java.util.List<ClassCensus.Ref> call = java.util.List.of(new ClassCensus.Ref("java/lang/Runtime", "exec"));
        made.scan("fixture", classCalling("one/Numbers", call));
        made.scan("fixture", classCalling("two/Numbers", call));
        assertThat(made.count(SpawnSiteTrustLedgerTest::makesAProcess)).isEqualTo(Map.of("one.Numbers", 1, "two.Numbers", 1));
        assertThat(ClassCensus.sourceClass("a/b/Outer$Inner", "Outer.java")).isEqualTo("a.b.Outer");
        assertThat(ClassCensus.sourceClass("NoPackage", null)).isEqualTo("NoPackage");
    }

    /**
     * Source without its comments: a gate named in a comment is not a gate.
     * String-aware since the 3.17.0 review: two regular expressions took a
     * {@code /*} inside a string literal for a comment's start and removed
     * the code after it, up to the next real comment's end (measured in
     * ProjectTemplates, LintDevice, Workspaces and SqlSplitter: a glob such
     * as {@code "src/**"} is enough). Line ends are normalised first.
     */
    static String code(String raw) {
        String src = raw.replace("\r\n", "\n");
        StringBuilder out = new StringBuilder(src.length());
        int i = 0;
        int n = src.length();
        while (i < n) {
            char c = src.charAt(i);
            if (src.startsWith("\"\"\"", i)) {
                int j = src.indexOf("\"\"\"", i + 3);
                while (j > 0 && src.charAt(j - 1) == '\\') {
                    j = src.indexOf("\"\"\"", j + 1);
                }
                j = j < 0 ? n : j + 3;
                out.append(src, i, j);
                i = j;
            } else if (c == '"' || c == '\'') {
                int j = i + 1;
                while (j < n && src.charAt(j) != c && src.charAt(j) != '\n') {
                    j += src.charAt(j) == '\\' ? 2 : 1;
                }
                j = Math.min(n, j + 1);
                out.append(src, i, j);
                i = j;
            } else if (src.startsWith("//", i)) {
                int j = src.indexOf('\n', i);
                i = j < 0 ? n : j;
            } else if (src.startsWith("/*", i)) {
                int j = src.indexOf("*/", i + 2);
                out.append(' ');
                i = j < 0 ? n : j + 2;
            } else {
                out.append(c);
                i++;
            }
        }
        return out.toString();
    }

    @Test
    @DisplayName("the comment stripper knows a string from a comment: a glob in a literal does not swallow the code after it")
    void theStripperKnowsStrings() {
        String src = "a(\"src/**\"); spawn(); // not this\nb('\"'); /* nor\n this */ c(\"*/ kept\"); d(\"a\\\"/*\");\r\ne();\n"
                + "f(\"\"\"\n  /* text block */\n  \"\"\"); g();";
        String code = code(src);
        assertThat(code).contains("spawn();").contains("b('\"');").contains("c(\"*/ kept\");")
                .contains("d(\"a\\\"/*\");").contains("e();").contains("/* text block */").contains("g();")
                .doesNotContain("not this").doesNotContain("nor").doesNotContain("\r");
        assertThat(code("x(); /* never closed")).isEqualTo("x();  ");
        assertThat(code("x(); // last line")).isEqualTo("x(); ");
    }

    /**
     * Where a blessed spawn runs, in one of three answers. A row that
     * could not say was blessed for its argv alone.
     */
    private static final java.util.List<String> RUNS_IN = java.util.List.of(
            "runs in: the neutral folder", "runs in: the IDE's own folder",
            "runs in: the project folder", "runs in: the folder its caller names");

    @Test
    @DisplayName("every BLESSED row says where the tool runs, and what it reads there")
    void everyBlessingSaysWhereItRuns() {
        java.util.List<String> silent = new java.util.ArrayList<>();
        int blessed = 0;
        for (Map<String, String> ledger : java.util.List.of(LEDGER, BUILDER_LEDGER, RAW_LEDGER)) {
            for (Map.Entry<String, String> row : ledger.entrySet()) {
                if (!isBlessed(row.getValue())) {
                    continue;
                }
                blessed++;
                int at = RUNS_IN.stream().mapToInt(row.getValue()::indexOf).max().orElse(-1);
                // the answer, and then a reason: what the tool reads there, or why it reads nothing
                if (at < 0 || row.getValue().substring(at).length() < MIN_ANSWER) {
                    silent.add(row.getKey());
                }
            }
        }
        assertThat(silent)
                .as("a BLESSED row must say where its tool runs ('runs in: the neutral folder', "
                        + "'the IDE's own folder' or 'the project folder') and what the tool reads "
                        + "there. 3.14.0 measured why: every probe blessed for a 'fixed argv' was a "
                        + "tool started in a cloned folder, and the tool read the folder first. A "
                        + "fixed argv is not an answer to where")
                .isEmpty();
        assertThat(blessed).as("the gate reads the rows it means to").isGreaterThanOrEqualTo(11);
    }

    /** Shorter than this after 'runs in:' is a folder with no reason. */
    private static final int MIN_ANSWER = 60;

    /** BLESSED, BLESSED-PRIMITIVE, 'BLESSED here': any row that starts a tool with no question asked. */
    static boolean isBlessed(String why) {
        return why.startsWith("BLESSED");
    }

    @Test
    @DisplayName("every row is classified by its first word, so a blessing cannot hide behind another label")
    void everyRowLeadsWithItsClass() {
        for (Map<String, String> ledger : java.util.List.of(LEDGER, BUILDER_LEDGER, RAW_LEDGER)) {
            for (Map.Entry<String, String> row : ledger.entrySet()) {
                assertThat(row.getValue()).as(row.getKey())
                        .matches("(?s)(GATED|GATED-BY-CALLER|GATED-BY-VALIDATION|BLESSED|BLESSED-PRIMITIVE|BLESSED here): .*");
            }
        }
        assertThat(isBlessed("BLESSED: x")).isTrue();
        assertThat(isBlessed("BLESSED-PRIMITIVE: x")).isTrue();
        assertThat(isBlessed("BLESSED here: x")).isTrue();
        assertThat(isBlessed("GATED: it was BLESSED once")).isFalse();
    }

    @Test
    @DisplayName("the blessings that say 'the neutral folder' are true in source: those files name no folder for a process")
    void neutralMeansNeutral() throws IOException {
        // its probes run in the neutral folder and its servers in the project's:
        // the servers are RAW_LEDGER's row, gated
        Set<String> alsoStartsElsewhere = Set.of("org.nmox.studio.editor.lsp.LanguageServers");
        java.util.regex.Pattern bounded = java.util.regex.Pattern.compile(
                "runBounded\\s*\\((?s:.*?)\\)\\s*;");
        Set<String> checked = new TreeSet<>();
        for (String module : modules()) {
            Path root = Path.of("..", module, "src", "main", "java");
            if (!Files.isDirectory(root)) {
                continue;
            }
            try (Stream<Path> files = Files.walk(root)) {
                for (Path p : files.filter(f -> f.toString().endsWith(".java")).toList()) {
                    String name = root.relativize(p).toString().replace(java.io.File.separatorChar, '.')
                            .replaceFirst("\\.java$", "");
                    String row = BUILDER_LEDGER.get(name);
                    if (row == null || !row.contains("runs in: the neutral folder")
                            || alsoStartsElsewhere.contains(name)) {
                        continue;
                    }
                    String src = code(Files.readString(p));
                    assertThat(src).as(name + " names a folder for a process: its row says it names none")
                            .doesNotContain(".directory(");
                    java.util.regex.Matcher call = bounded.matcher(src);
                    while (call.find()) {
                        assertThat(call.group()).as(name + ": the folder handed to runBounded")
                                .containsPattern(",\\s*(null|globalListDir\\(\\))\\s*,");
                    }
                    checked.add(name);
                }
            }
        }
        assertThat(checked).contains("org.nmox.studio.core.docker.DockerClient", "org.nmox.studio.rack.engine.PortScanner", "org.nmox.studio.infra.ops.remote.ProcessRemoteRunner",
                "org.nmox.studio.rack.projectstudio.EnvironmentDoctor", "org.nmox.studio.tools.npm.NpmService", "org.nmox.studio.rack.projectstudio.ImagePress", "org.nmox.studio.ui.actions.GitSetupAction",
                "org.nmox.studio.infra.ops.OpsHub", "org.nmox.studio.infra.ops.ui.ReducedMotion", "org.nmox.studio.ui.browser.fx.ComplexTextShaping");
    }

    /** How many builder()/runBounded() calls each classified file holds: see {@link #RUN_SITES}. */
    private static final Map<String, Integer> BUILDER_SITES = Map.ofEntries(
            Map.entry("org.nmox.studio.editor.debug.DapDebugAction", 1),
            Map.entry("org.nmox.studio.editor.debug.dap.JsDebugServer", 2), Map.entry("org.nmox.studio.editor.format.PrettierFormatter", 1),
            Map.entry("org.nmox.studio.editor.sass.SassCompiler", 1), Map.entry("org.nmox.studio.core.docker.DockerClient", 1),
            Map.entry("org.nmox.studio.rack.engine.CommandExecutor", 1), Map.entry("org.nmox.studio.rack.engine.InteractiveProcess", 1),
            Map.entry("org.nmox.studio.web3.ui.ForgeRuns", 1), Map.entry("org.nmox.studio.ui.actions.CheckMyWorkAction", 1),
            Map.entry("org.nmox.studio.ui.browser.fx.ComplexTextShaping", 1), Map.entry("org.nmox.studio.rack.devices.CommandProbe", 1),
            Map.entry("org.nmox.studio.infra.ops.OpsHub", 1), Map.entry("org.nmox.studio.infra.ops.ui.ReducedMotion", 1), Map.entry("org.nmox.studio.core.trust.GitWhere", 2),
            Map.entry("org.nmox.studio.infra.ops.remote.ProcessRemoteRunner", 1), Map.entry("org.nmox.studio.rack.projectstudio.EnvironmentDoctor", 1),
            Map.entry("org.nmox.studio.ui.actions.GitSetupAction", 1), Map.entry("org.nmox.studio.rack.service.GitStatusLine", 3), Map.entry("org.nmox.studio.rack.service.GitPullRequests", 1),
            Map.entry("org.nmox.studio.web3.ui.DocsContract", 1), Map.entry("org.nmox.studio.rack.projectstudio.ImagePress", 1),
            Map.entry("org.nmox.studio.tools.npm.NpmService", 2), Map.entry("org.nmox.studio.rack.engine.PortScanner", 1),
            Map.entry("org.nmox.studio.editor.blame.LineBlame", 1), Map.entry("org.nmox.studio.ui.tasks.TasksTopComponent", 1),
            Map.entry("org.nmox.studio.rack.projectstudio.ProjectTemplates", 2), Map.entry("org.nmox.studio.editor.lsp.LanguageServers", 2));

    @Test
    @DisplayName("every caller of a core method that can make a process is classified too")
    void everyBuilderSiteIsClassified() throws IOException {
        // The population is whatever core's closure holds, not two names: a
        // third primitive added to core has its callers counted here at once.
        Set<String> core = coreClosure();
        ClassCensus census = classes();
        Map<String, Integer> found = census.count(site -> outsideThePrimitives(site) && census.reaches(site.ref(), core));
        assertThat(found.keySet())
                .as("a ProcessSupport.builder site missing from BUILDER_LEDGER is "
                        + "UNCLASSIFIED — gate it or bless it in writing first")
                .isEqualTo(new TreeSet<>(BUILDER_LEDGER.keySet()));
        assertThat(found).as("a new call in a listed file: re-argue the row, then change the count")
                .isEqualTo(new java.util.TreeMap<>(BUILDER_SITES));
    }

    @Test
    @DisplayName("the builder ledger's GATED rows are true in source")
    void gatedBuilderFilesReallyGate() throws IOException {
        assertThat(codeOf("../editor/src/main/java/org/nmox/studio/editor/sass/SassCompiler.java"))
                .contains("WorkspaceTrust.mayStart(");
        // what these two texts then decide is asserted by running them: PrettierTrustTest, SassCompilerTest
        assertThat(codeOf("../editor/src/main/java/org/nmox/studio/editor/format/PrettierFormatter.java"))
                .contains("WorkspaceTrust::mayStart").contains("WorkspaceTrust::requestTrustForFile");
    }
}
