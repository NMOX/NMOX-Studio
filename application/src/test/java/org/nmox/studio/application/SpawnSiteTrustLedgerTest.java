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
 * <p>Since 3.15.0 the populations are read from the COMPILED classes
 * ({@link ClassCensus}), not from source: regular expressions over source
 * were out-spelled twice, by a static import and by a method reference.
 * Source is still read where a row claims something about a file's text.
 */
class SpawnSiteTrustLedgerTest {

    /**
     * file basename → why it may spawn. GATED = calls
     * WorkspaceTrust/TrustGate before the spawn; GATED-BY-CALLER = the
     * only path to it gates; BLESSED = argv is not project-controlled,
     * reason stated.
     */
    private static final Map<String, String> LEDGER = Map.ofEntries(
            Map.entry("WebProjectActionProvider.java",
                "GATED: requestTrust before Run/Build/Test/Clean (v1.103.0)"),
            Map.entry("NpmService.java",
                "GATED: requestTrust before script runs; fixed-tool npm ls/--version excluded (v1.103.0)"),
            Map.entry("RunFocusedTestAction.java",
                "GATED: requestTrust before the runner spawn (v1.223.0)"),
            Map.entry("ProjectConfigDialog.java",
                "GATED: requestTrust before npm add/remove — installs run project lifecycle scripts (v1.224.0)"),
            Map.entry("LanguageServerInstaller.java",
                "GATED: requestTrust on the project-local branch; global installs are our own fixed argv in $HOME (v1.224.0)"),
            Map.entry("NewProjectDialog.java",
                "GATED: template scaffold + install in a directory the wizard itself just created — "
            + "trust pre-granted in place (v1.62.0 blessing)"),
            Map.entry("NewExperimentAction.java",
                "GATED: the experiment install — the product's own template in the pre-trusted "
            + "experiments home, at the user's explicit request; package.json guard; "
            + "the NewProjectDialog blessing verbatim (v2.36.0)"),
            Map.entry("RackDevice.java",
                "GATED: every door from a device to a process asks Workspace Trust about the folder "
            + "the process will start in, whose .env is read into its environment (refusal and "
            + "mayStartIn, both final; 3.15.0). exec asks it itself, before the last run is stopped "
            + "or the lane is reached. execDecided, which holds the one CommandExecutor.run, is for "
            + "a caller that has just asked and wants its refusal to read as a refusal: its callers "
            + "are enumerated in CALLER_GATED below. In the home folder and the default workspace "
            + "nobody is asked, because a yes there would cover every clone beneath: a device on "
            + "OwnFolderStarts' measured list starts, and every other says OPEN A PROJECT FOLDER "
            + "(OwnFolderStartsLedgerTest derives that population from DeviceType). This row read "
            + "GATED-BY-CALLER, 'reachable only through CommandDevice.launch, whose trustCheck "
            + "gates before exec', and both halves were false: PREFLIGHT, the REPL's INSTALL and "
            + "the git device's `git add -A` reached exec without launch, and launch asked only "
            + "where a device required a manifest, so GIT, SSH, TUNNEL, VITALS, BENCH, ANVIL and "
            + "the static dev servers never asked. Measured with their argv in a hostile folder: "
            + "`npx serve` ran the folder's own node_modules/.bin/serve, `git status` its "
            + "core.fsmonitor, `git commit` its hook"),
            Map.entry("DockerPanelTopComponent.java",
                "GATED: requestTrust before Build Image and Run Container, through DockerizeGate, "
            + "which says a Keep Safe on the status line (3.15.0). This row read BLESSED for 'our "
            + "own fixed docker verbs', and `docker build .` is aimed at the folder: it builds the "
            + "Dockerfile found there, and the image is then run with a published port. The "
            + "panel's polled verbs are DockerClient's, in the other ledger"),
            Map.entry("NgSchematicAction.java",
                "GATED: requestTrust before ng generate — the CLI and the project's "
            + "schematics execute the repo's own code (v1.239.0)"),
            Map.entry("VsCodeTaskSearchProvider.java",
                "GATED: requestTrust on the project before a .vscode/tasks.json task spawns — the "
            + "task's command is the repository's own text; npm-type tasks go to NpmService's "
            + "own gate (v3.1.0)")
    );

    /**
     * How many {@code CommandExecutor.run} calls each classified file holds.
     * A row argues for the spawn somebody read; a second call added to a
     * file already listed was argued for by nobody, and a ledger keyed by
     * file name alone could not see it (3.15.0 review).
     */
    private static final Map<String, Integer> RUN_SITES = Map.ofEntries(
            Map.entry("WebProjectActionProvider.java", 1), Map.entry("NpmService.java", 1),
            Map.entry("RunFocusedTestAction.java", 1), Map.entry("ProjectConfigDialog.java", 1),
            Map.entry("LanguageServerInstaller.java", 1), Map.entry("NewProjectDialog.java", 1),
            Map.entry("NewExperimentAction.java", 1), Map.entry("RackDevice.java", 1),
            Map.entry("DockerPanelTopComponent.java", 1), Map.entry("NgSchematicAction.java", 1),
            Map.entry("VsCodeTaskSearchProvider.java", 1));

    /** A call of, or a method reference to, the rack's {@code CommandExecutor.run}. */
    private static boolean runsACommand(ClassCensus.Site site) {
        return site.ref().owner().equals("org/nmox/studio/rack/engine/CommandExecutor") && site.ref().name().equals("run");
    }

    @Test
    @DisplayName("every CommandExecutor.run caller is classified in the trust ledger")
    void everySpawnSiteIsClassified() throws IOException {
        Map<String, Integer> found = classes().count(SpawnSiteTrustLedgerTest::runsACommand);
        // CommandExecutor.java itself hosts the primitive, not a call site
        found.remove("CommandExecutor.java");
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
    private static java.util.List<String> modules() throws IOException {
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

    /** {@link #modules()} without core, which hosts the primitives the other modules are counted for calling. */
    private static java.util.List<String> modulesOutsideCore() throws IOException {
        java.util.List<String> modules = modules();
        modules.remove("core");
        return modules;
    }

    private static boolean outsideCore(ClassCensus.Site site) {
        return !site.module().equals("core");
    }

    private static String codeOf(String path) throws IOException {
        return code(Files.readString(Path.of(path)));
    }

    @Test
    @DisplayName("the GATED classifications are true: each gated file references the trust service")
    void gatedFilesReallyGate() throws IOException {
        Map<String, String> paths = Map.of(
                "WebProjectActionProvider.java", "../tools/src/main/java/org/nmox/studio/tools/npm/WebProjectActionProvider.java",
                "NpmService.java", "../tools/src/main/java/org/nmox/studio/tools/npm/NpmService.java",
                "RunFocusedTestAction.java", "../editor/src/main/java/org/nmox/studio/editor/testing/RunFocusedTestAction.java",
                "ProjectConfigDialog.java", "../rack/src/main/java/org/nmox/studio/rack/projectstudio/ProjectConfigDialog.java",
                "LanguageServerInstaller.java", "../editor/src/main/java/org/nmox/studio/editor/lsp/LanguageServerInstaller.java",
                "VsCodeTaskSearchProvider.java", "../tools/src/main/java/org/nmox/studio/tools/vscode/VsCodeTaskSearchProvider.java",
                "NgSchematicAction.java", "../ui/src/main/java/org/nmox/studio/ui/actions/NgSchematicAction.java");
        for (Map.Entry<String, String> e : paths.entrySet()) {
            assertThat(codeOf(e.getValue()))
                    .as(e.getKey() + " is classified GATED — the gate must exist in its CODE: a comment "
                            + "that names it satisfied this check until 3.15.0")
                    .contains("WorkspaceTrust.requestTrust(");
        }
        assertThat(code("// WorkspaceTrust.requestTrust(dir)\n/* WorkspaceTrust.requestTrust(dir) */ spawn();"))
                .as("the stripper this gate reads through").doesNotContain("requestTrust");
        // the Docker window's one door: the question, then the spawn it guards
        String docker = codeOf("../rack/src/main/java/org/nmox/studio/rack/docker/DockerPanelTopComponent.java");
        int dockerGate = docker.indexOf(
                "DockerizeGate.start(dir, org.nmox.studio.rack.service.WorkspaceTrust::requestTrust, this::status, () -> {");
        assertThat(dockerGate).as("Build Image and Run Container ask").isPositive();
        assertThat(docker.indexOf("CommandExecutor.run(")).as("and the spawn is what the gate runs").isGreaterThan(dockerGate);
        assertThat(codeOf("../rack/src/main/java/org/nmox/studio/rack/docker/DockerizeGate.java"))
                .contains("if (dir == null || !question.test(dir)) {");
        // the rack engine's own doors (3.15.0): exec asks before it hands over to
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
        // web3's forge buttons gate through the soft-dependency facade
        assertThat(codeOf("../web3/src/main/java/org/nmox/studio/web3/ui/Web3StudioTopComponent.java"))
                .as("Contract Studio's forge build/test execute the repo's Foundry "
                        + "project (ffi = host commands) — gated via TrustGate (v1.224.0)")
                .contains("TrustGate.find()");
        // and the rack publishes the facade's one implementation
        assertThat(codeOf("../rack/src/main/java/org/nmox/studio/rack/service/RackTrustGate.java"))
                .contains("@ServiceProvider(service = TrustGate.class)");
    }

    /**
     * Doors that do not ask, because whoever calls them has: each caller
     * is named with the number of its calls, so a new caller, or a second
     * call in an old one, fails here until somebody has read it (3.15.0
     * review: a GATED-BY-CALLER row was a promise about files nobody listed).
     */
    private record CallerGated(String door, java.util.function.Predicate<ClassCensus.Site> call, String itself,
            Map<String, Integer> callers) {
    }

    private static java.util.function.Predicate<ClassCensus.Site> calls(String type, String method) {
        return site -> site.ref().owner().equals(type) && site.ref().name().equals(method);
    }

    private static final java.util.List<CallerGated> CALLER_GATED = java.util.List.of(
            new CallerGated("RackDevice.execDecided: each caller asks refusal about the same folder first",
                    // by name on any type: a device calls it on itself, and the compiled owner is the device
                    site -> site.ref().name().equals("execDecided"), "RackDevice.java",
                    Map.of("CommandDevice.java", 2, "GitDevice.java", 1, "PreflightDevice.java", 1,
                            "ReplDevice.java", 1, "ExtensionDevice.java", 1)),
            new CallerGated("InteractiveProcess.start: the REPL device asks before START",
                    calls("org/nmox/studio/rack/engine/InteractiveProcess", "start"), "InteractiveProcess.java",
                    Map.of("ReplDevice.java", 1)),
            new CallerGated("JsDebugServer.start: every debug door asks requestTrust before an adapter exists",
                    calls("org/nmox/studio/editor/debug/dap/JsDebugServer", "start"),
                    "JsDebugServer.java", Map.of("DapDebugAction.java", 1, "BrowserDebugAction.java", 1)),
            new CallerGated("TerminalDoor.open: the Ops Hub hands it an SshTarget argv and the home folder",
                    calls("org/nmox/studio/infra/ops/ui/TerminalDoor", "open"), "TerminalDoor.java",
                    Map.of("OpsHubTopComponent.java", 2)));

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
     * Who changes the question. {@code refusal} and {@code mayStartIn} are
     * final; what a device can change is the folder asked about, the seam
     * asked through, and (the command devices) what is decided before a
     * start. Each declaration is named with its reason, and a new one fails
     * here. Read from the compiled classes: every method of the rack taking
     * one {@code File} under one of these names.
     */
    private static final Map<String, String> QUESTION_OVERRIDES = Map.of(
            "RackDevice.java", "4: declares refusal and mayStartIn (both final), askTrust and folderToAsk",
            "CommandDevice.java", "2: askTrust through the family's trustCheck seam; startRefusal, which is "
                    + "refusal unless a device has more to decide",
            "GitDevice.java", "2: startRefusal is git's own rule (WorkspaceTrust.gitVerdict: the folder and the "
                    + "repository git names, both inside a trusted folder, and never the home folder); "
                    + "folderToAsk widens the question to the repository's root",
            "PreflightDevice.java", "1: askTrust through trustCheck",
            "ReplDevice.java", "1: askTrust through trustCheck",
            "MasterControlDevice.java", "1: askTrust through trustCheck, for RUN SEQUENCE's one question",
            "ExtensionDevice.java", "1: askTrust through its trustGate seam");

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
            Map.entry("JsDebugServer.java",
                "GATED-BY-CALLER: every debug action requestTrusts before any spawn (v1.37.0); the "
                + "`node --version` floor check ahead of the adapter is the same fixed tool, inside the same gate"),
            Map.entry("PrettierFormatter.java",
                "GATED: project-local .bin/prettier only when isTrusted; else the global tool (v1.102.0)"),
            Map.entry("SassCompiler.java",
                "GATED: resolveBinary checks isTrusted before the project-local .bin/sass (v1.230.0)"),
            Map.entry("DockerClient.java",
                "BLESSED: runs in: the neutral folder (the builder's default; the client names none). "
                + "Measured with docker 29.10.2 in a hostile folder (.env naming DOCKER_HOST, "
                + "DOCKER_CONFIG and DOCKER_CONTEXT, a .docker/config.json naming a credential "
                + "helper and plugin directories, a compose file): version, ps, images, volume ls, "
                + "network ls, system df, stats and both prunes read no file of the folder and spoke "
                + "only to the address the environment gave. `docker compose` is the verb that "
                + "reads the folder (.env, compose.yaml), and the client never sends it (3.15.0; "
                + "this row said 'fixed verbs', which answered another question)"),
            Map.entry("GitWhere.java",
                "GATED: `git rev-parse --absolute-git-dir --git-common-dir --show-toplevel`, the one "
                + "question git is asked about a folder before anything else of git's runs there "
                + "(3.15.0). Started only in a folder whose real path is inside a trusted folder "
                + "(WorkspaceTrust.gitVerdict checks that first), with no GIT_ variable inherited, "
                + "bounded, never on the event thread. The repository it answers about may be one "
                + "nobody trusted, which is the case the question is for, so what rev-parse runs was "
                + "measured (git 2.54.0, GitWhereRunsNothingTest): with core.fsmonitor, core.hooksPath "
                + "and every hook, pager, editor, sshCommand, askPass, diff.external, a clean/smudge/"
                + "process filter, an alias named rev-parse, uploadpack and receivepack, a credential "
                + "helper, gpg.program and an include.path all naming a program, none was started"),
            Map.entry("CommandExecutor.java",
                "BLESSED-PRIMITIVE: deliberately un-gated (v1.103.0 law) — trust is the caller's job, "
                + "and the CommandExecutor.run ledger above enumerates those callers. runs in: "
                + "the folder its caller names, which is why every caller is a row"),
            Map.entry("InteractiveProcess.java",
                "GATED-BY-CALLER: its one caller, the REPL device, asks Workspace Trust before START "
                + "(3.15.0). This row read BLESSED, 'the user's chosen tool, not a project-controlled "
                + "argv': the command is an LCD saved in the folder's own .nmoxrack.json, and the "
                + "interpreter starts in the project folder and reads it. Measured there: `irb` ran "
                + ".irbrc, `iex` ran .iex.exs, `python3 -i` imported the folder's readline.py"),
            Map.entry("Web3StudioTopComponent.java",
                "GATED: forge build/test behind the TrustGate facade (v1.224.0)"),
            // the runBounded callers, visible since the scan widened (v2.39.1):
            Map.entry("CheckMyWorkAction.java",
                "GATED-BY-VALIDATION: catalog checkpoints execute argv the parser law-checked "
                + "(bare tool name, no shell — the device-file law) in the pre-trusted "
                + "~/.nmox/learn home, at the learner's button press, under the leash (v2.39.1)"),
            Map.entry("ComplexTextShaping.java",
                "BLESSED: the IDE's own runtime `java` running our own ShapingAttach class from the "
                + "jar it just wrote, with this process's pid — nothing project-controlled; only when "
                + "self-attach is refused, as on an install updated in-app without the conf flag (v2.171.0). "
                + "runs in: the neutral folder (runBounded with no folder); the JVM is named by its "
                + "full path and the jar by its own"),
            Map.entry("CommandProbe.java",
                "GATED: a fixed tool-version argv is still a tool started IN the project folder, and "
                + "the tool reads the folder first: measured on an untrusted clone, `mix hex.info` "
                + "evaluated its mix.exs, `npm view` asked the registry its .npmrc named, and "
                + "`git status` ran its core.fsmonitor. Every probe now asks Workspace Trust before "
                + "the spawn (git through gitMayRun) and answers NOT_TRUSTED without one (3.14.0; "
                + "this entry read BLESSED, never project-controlled, until then)"),
            Map.entry("OpsHub.java",
                "BLESSED: `ssh-keygen -R <host> -f <the Hub's own known_hosts>` after a host is destroyed, "
                + "so its reused address is not refused (3.11.0); fixed argv, the host validated by SshTarget, "
                + "the file under ~/.nmox/ops and never the user's own. runs in: the neutral folder "
                + "(runBounded with no folder); ssh-keygen is handed the one file it edits by -f"),
            Map.entry("ReducedMotion.java",
                "BLESSED: macOS `defaults read com.apple.universalaccess reduceMotion`, a fixed argv "
                + "read once per session off the EDT so the HUD honours the system's Reduce Motion "
                + "(3.11.0); runs nothing of a project's. runs in: the neutral folder (runBounded "
                + "with no folder); it reads the person's own preferences domain"),
            Map.entry("ProcessRemoteRunner.java",
                "BLESSED: the user's own `ssh` with a Hub-built argv (SshTarget refuses option-looking "
                + "and shell-looking names; the remote line is a fixed probe script or a DeployPlan "
                + "whose only spliced values are a validated slug, two ports and a digit stamp). "
                + "Nothing of a project runs on THIS machine: what the line carries runs on a server "
                + "the user named and confirmed (3.11.0 Ops Hub); the project is only READ, bounded "
                + "and with secrets left out, to become the bundle on stdin. runs in: the neutral "
                + "folder (the builder's default; the runner names none); ssh reads ~/.ssh and the "
                + "Hub's own known_hosts, and no file of the folder it is started in"),
            Map.entry("EnvironmentDoctor.java",
                "BLESSED: the fixed probe table's own `tool --version` argv, bounded (v1.106.0). "
                + "runs in: the neutral folder (runBounded with no folder). That is the defence, not "
                + "the argv: measured in a hostile folder, `npm --version` read the folder's .npmrc "
                + "and the file it named as globalconfig"),
            Map.entry("GitSetupAction.java",
                "BLESSED: the user's own `git config --global` with fixed words and a value "
                + "from GitSetup's constant table (3.2.0) — reads with --get, writes only on "
                + "Apply, Close the default button; nothing a project controls is executed. "
                + "runs in: the neutral folder (runBounded with no folder), and --global names the "
                + "person's own configuration file whatever the folder"),
            Map.entry("GitStatusLine.java",
                "GATED: fixed `git`/`gh` argv on the aim — porcelain (v1.40.0), gh pr list / gh api "
                + "review comments (read-only, v2.51.0/v2.62.0), and gh pr checkout behind the "
                + "GitCheckoutGuard clean-tree refusal + a safe-default confirm (v2.62.0). The argv "
                + "is fixed and that was never the whole question: git honours the repository's own "
                + ".git/config, which can name programs to run (core.fsmonitor for status, measured "
                + "3.5.7). Every spawn is behind GitChip.mayRunProcess, which since 3.5.7 also "
                + "requires the repository's folder to be trusted, and since 3.15.0 asks git's own "
                + "rule (WorkspaceTrust.gitMayRun): the folder's real path and the repository git "
                + "itself names from there, both inside a trusted folder, the home folder never. "
                + "Every git argv is GitFacts.own's, which switches core.fsmonitor off: a clone "
                + "recorded in the index is statused under its own configuration"),
            Map.entry("DocsContract.java",
                "BLESSED: the docs forge's fixed `forge build` in a throwaway fixture project the "
                + "scene itself just wrote, only when -Dnmox.shots.staged runs the forge (v2.164.0). "
                + "runs in: the project folder, which here is that fixture: forge reads the "
                + "foundry.toml and sources the scene wrote a moment before, and no clone's"),
            Map.entry("ImagePress.java",
                "BLESSED: the user's own cwebp with our fixed flags at an explicit gesture (v1.183.0). "
                + "runs in: the neutral folder since 3.15.0 (it ran in the image's own folder, for "
                + "no reason: the tool, the picture and the output are all named by full path)"),
            Map.entry("NpmService.java",
                "BLESSED here: only the global package listing rides runBounded; script runs go "
                + "through CommandExecutor and the run-ledger above (v1.103.0). runs in: the neutral "
                + "folder, with -g. Measured with npm 10.9.4 and 11.21.3 in a hostile folder: "
                + "`npm ls -g --depth=0 --json` read none of the folder's files and honoured none of "
                + "its .npmrc, while the same command without -g read the .npmrc and asked the "
                + "registry it named with a value of the environment in the address. The neutral "
                + "folder is there so that one flag is not the whole defence (3.15.0, which also "
                + "added --no-update-notifier: npm followed the listing with a request to the "
                + "registry for its own newest version)"),
            Map.entry("PortScanner.java",
                "BLESSED: SONAR's fixed lsof/netstat argv — nothing project-controlled. runs in: "
                + "the neutral folder (runBounded with no folder); both read the kernel's tables"),
            Map.entry("LineBlame.java",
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
            Map.entry("TasksTopComponent.java",
                "GATED: the Standup's bounded fixed-argv `git log` (v2.8.0), run only in a "
                + "trusted folder since 3.5.7 (a repository's config can name a gpg.program)"),
            Map.entry("ProjectTemplates.java",
                "BLESSED: fixed `git` argv in the directory the wizard itself just wrote — "
                + "init/add/commit for the scaffold (v1.62.0) and the lockfile fold's "
                + "log/remote/status/add/amend (v2.85.0); never project-controlled. runs in: the "
                + "project folder, which the wizard created empty, and git reads the .git that its "
                + "own `git init` put there a moment before. Measured with git 2.54.0 for a new "
                + "folder INSIDE a hostile repository (core.fsmonitor, core.hooksPath and "
                + "init.templateDir set in the parent): init, add -A and commit ran none of them, "
                + "where `git status` in a sibling folder with no init ran the fsmonitor. Every "
                + "later verb is behind that init succeeding, or behind the folder's own .git"),
            Map.entry("LanguageServers.java",
                "BLESSED: the rust-analyzer `--version` liveness probe and the 3.5.5 probes that "
                + "ask an interpreter whether a server package is installed — the user's own PATH "
                + "tool via ToolLocator, fixed argv, no working dir (v1.351.0). runs in: the "
                + "neutral folder (runBounded with no folder, 3.14.0). The servers "
                + "themselves are GATED at launch(): a server that runs the project's code waits "
                + "for trust, every binary classified in ServerTrust and held by "
                + "ServerTrustLedgerTest (3.5.6); a project-local server binary was already "
                + "behind isTrusted (v1.102.0). Invisible to the substring scan until v2.85.0"));

    /**
     * The third enumeration (3.15.0): a process made without
     * {@code ProcessSupport}. Neither scan above sees one, and three files
     * do it: the language servers' launch, the Python and Go debug adapters,
     * and the Ops Hub's terminal door, which reaches the platform's own
     * {@code NativeProcessBuilder} by reflection and was in no ledger until
     * the 3.15.0 review read for the class's name and not for a constructor.
     */
    private static final Map<String, String> RAW_LEDGER = Map.ofEntries(
            Map.entry("LanguageServers.java",
                "GATED: launch() asks ServerTrust before the server is resolved or started (3.5.6); "
                + "the server starts in the project's folder, or the neutral one for a file in no project"),
            Map.entry("DapDebugAction.java",
                "GATED: every debug door asks requestTrust about the trust root before an adapter "
                + "is started (v1.37.0); debugpy and dlv start in the debugged file's folder"),
            Map.entry("TerminalDoor.java",
                "BLESSED: `ssh` or `mosh` in a Terminal tab, to a host of the Ops Hub, at the "
                + "person's own Connect, Logs or Shell (3.11.0). The argv is SshTarget's, which "
                + "refuses option-looking and shell-looking names, and a container's name is "
                + "checked against docker's rule before it is put in the remote line; nothing of a "
                + "project is named or read, and what the line carries runs on the server. "
                + "runs in: the folder its caller names, and its two callers (CALLER_GATED) both "
                + "name the home folder, where ssh reads the person's own ~/.ssh and the Hub's "
                + "known_hosts. Both pass user.home as it is: a JVM with no usable home would name "
                + "a relative folder here (not fixed in 3.15.0; ProcessSupport.neutralDir is the answer)"));

    /**
     * How many raw process sites each classified file holds: see
     * {@link #RUN_SITES}. TerminalDoor's are the six names it hands to
     * reflection, which is the only way it reaches the platform's builder.
     */
    private static final Map<String, Integer> RAW_SITES = Map.of(
            "LanguageServers.java", 1, "DapDebugAction.java", 2, "TerminalDoor.java", 6);

    private static final String PROCESS_BUILDER = "java/lang/ProcessBuilder";

    /**
     * A process made without ProcessSupport: the constructor of
     * {@code ProcessBuilder} called or referenced, {@code startPipeline},
     * {@code Runtime.exec} on whatever the runtime was assigned to, any
     * method of the platform's execution packages, and a class literal of
     * {@code ProcessBuilder} or {@code Runtime}, which is how reflection
     * gets hold of either.
     */
    static boolean makesAProcess(ClassCensus.Site site) {
        String owner = site.ref().owner();
        String name = site.ref().name();
        return owner.equals(PROCESS_BUILDER) && Set.of("<init>", "startPipeline", "class").contains(name)
                || owner.equals("java/lang/Runtime") && Set.of("exec", "class").contains(name)
                || PLATFORM_EXECUTION.stream().anyMatch(owner::startsWith);
    }

    private static final java.util.List<String> PLATFORM_EXECUTION = java.util.List.of(
            "org/netbeans/modules/nativeexecution/", "org/netbeans/api/extexecution/",
            "org/netbeans/modules/extexecution/", "org/netbeans/spi/extexecution/");

    /** A class named in a string, for {@code Class.forName}: the reflective spelling of {@link #makesAProcess}. */
    static boolean namesAProcessMaker(String constant) {
        return constant.contains("ProcessBuilder") || constant.contains("java.lang.Runtime")
                || constant.contains("nativeexecution") || constant.contains("extexecution")
                || constant.contains("java.awt.Desktop");
    }

    /** {@code ProcessBuilder.start}: whoever calls it holds a builder that somebody made. */
    static boolean startsABuilder(ClassCensus.Site site) {
        return site.ref().owner().equals(PROCESS_BUILDER) && site.ref().name().equals("start");
    }

    @Test
    @DisplayName("every process made without ProcessSupport outside core is classified too, and its gate is in its source")
    void everyRawSpawnIsClassified() throws IOException {
        Map<String, Integer> found = classes().count(site -> outsideCore(site) && makesAProcess(site));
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
                .contains("WorkspaceTrust.requestTrust(");
    }

    @Test
    @DisplayName("whoever starts a ProcessBuilder is a row of one of the ledgers: a builder handed on is still started by somebody")
    void everyStarterIsClassified() throws IOException {
        Set<String> classified = new TreeSet<>(BUILDER_LEDGER.keySet());
        classified.addAll(RAW_LEDGER.keySet());
        assertThat(classes().count(site -> outsideCore(site) && startsABuilder(site)).keySet())
                .as("a file that starts a ProcessBuilder it neither made nor asked ProcessSupport for: "
                        + "find where the builder comes from, and classify this file with it")
                .isSubsetOf(classified);
    }

    /**
     * The census of CORE (3.15.0). Core was left out of the scans above
     * because it hosts the primitives the other modules are counted for
     * calling, and so nothing counted core: a second way to make a process
     * added there would have been in no ledger. Every method of core that
     * can reach a process, through any chain of calls inside core, is
     * named here with its contract, and the callers of each are the
     * population of {@link #BUILDER_LEDGER}.
     */
    private static final Map<String, String> CORE_PRIMITIVES = Map.of(
            "ProcessSupport.builder",
            "returns a ProcessBuilder and starts nothing: the augmented PATH, stdin closed, no git or npm "
            + "prompt, and the NEUTRAL folder until its caller names another. It asks nobody: trust is the "
            + "caller's, and every caller is a row",
            "ProcessSupport.runBounded",
            "builder(), started and waited for: both streams drained, the capture capped, the child killed "
            + "at the timeout. The folder is its caller's (null is the neutral folder), and the four-argument "
            + "form hands the child's environment to its caller before the start. It asks nobody");

    /** Core's own source files that make a process: the one place a {@code new ProcessBuilder} is at home. */
    private static final Set<String> CORE_FILES = Set.of("ProcessSupport.java");

    private static Set<String> coreClosure() throws IOException {
        return classes().closure("core", SpawnSiteTrustLedgerTest::makesAProcess);
    }

    @Test
    @DisplayName("every method of core that can make a process is a named primitive with its contract")
    void everyCorePrimitiveIsNamed() throws IOException {
        assertThat(classes().count(site -> !outsideCore(site) && makesAProcess(site)))
                .as("core makes a process in one place").isEqualTo(Map.of("ProcessSupport.java", 1));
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
     * What is handed to the desktop (3.15.0): {@code Desktop.browse} gives
     * an address to the person's browser and {@code Desktop.open} a file to
     * whatever the system opens it with. Neither is a process of ours and
     * neither asks Workspace Trust, so each says whose address or file it
     * is. No census counted these before.
     */
    private static final Map<String, String> DESKTOP_LEDGER = Map.ofEntries(
            Map.entry("BrowserDevice.java", "1: BROWSER's OPEN. The address is the device's URL read-out, which a rack "
                    + "file can set, or one that arrived on its URL jack; only http and https are handed on. In a "
                    + "folder nobody trusted no cable reaches OPEN (Rack.cablesCarry), so it is the person's press "
                    + "on an address they can read"),
            Map.entry("ServingLinks.java", "1: Open on GitHub and its kin: an address the IDE built for the person's "
                    + "own gesture"),
            Map.entry("PathActions.java", "2: Reveal in Finder / Explorer / Files, at the person's menu choice: the "
                    + "file manager is shown the file's folder, and where the desktop cannot do that the FOLDER is "
                    + "opened, never the file"),
            Map.entry("MainWindow.java", "1: the Welcome tab's own footer links, constants of the product"),
            Map.entry("IrcTopComponent.java", "1: a link the person clicked in a chat line, when the in-app Browser "
                    + "did not take it. The address is somebody else's text"),
            Map.entry("WhatsNew.java", "1: the releases page, a constant"),
            Map.entry("EmbeddedBrowserProvider.java", "1: the in-app Browser's fallback when no engine is present: the "
                    + "address it was asked to show"),
            Map.entry("UpdateCheck.java", "1: the releases page, a constant"),
            Map.entry("ReportProblemAction.java", "1: the issue form, built from the report the person just read"),
            Map.entry("AskQuestionAction.java", "1: the questions page, a constant"));

    static boolean handsToTheDesktop(ClassCensus.Site site) {
        return site.ref().owner().equals("java/awt/Desktop")
                && Set.of("open", "browse", "edit", "print", "mail", "browseFileDirectory", "class").contains(site.ref().name());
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

    @Test
    @DisplayName("the census sees every spelling of a spawn: a variable, a static import, a method reference, reflection, the desktop")
    void theCensusSeesEverySpelling() throws IOException {
        ClassCensus all = ClassCensus.ofModules(Path.of(".."), modules())
                .read("fixture", Path.of("target", "test-classes"));
        Set<String> core = all.closure("core", SpawnSiteTrustLedgerTest::makesAProcess);
        java.util.function.Predicate<ClassCensus.Site> here = site -> site.source().equals("SpawnSpellings.java");
        java.util.function.Function<java.util.function.Predicate<ClassCensus.Site>, Map<String, Integer>> byMethod =
                match -> {
                    Map<String, Integer> found = new java.util.TreeMap<>();
                    all.sites().stream().filter(here.and(match)).forEach(site -> found.merge(site.method(), 1, Integer::sum));
                    return found;
                };

        assertThat(byMethod.apply(SpawnSiteTrustLedgerTest::makesAProcess)).isEqualTo(Map.of(
                "aRuntimeInAVariable", 1, "aConstructorReference", 1, "aClassLiteralForReflection", 1,
                "aPlainConstructor", 1));
        assertThat(byMethod.apply(site -> all.reaches(site.ref(), core)))
                .as("a named static import is counted once for each call that follows it")
                .isEqualTo(Map.of("aStaticImportCalledTwice", 2, "aReferenceToACorePrimitive", 1));
        assertThat(byMethod.apply(SpawnSiteTrustLedgerTest::startsABuilder))
                .isEqualTo(Map.of("aMethodReference", 1, "aPlainConstructor", 1));
        assertThat(byMethod.apply(SpawnSiteTrustLedgerTest::handsToTheDesktop))
                .isEqualTo(Map.of("aFileHandedToTheDesktop", 1, "anAddressHandedToTheDesktop", 1));
        assertThat(all.countStrings(SpawnSiteTrustLedgerTest::namesAProcessMaker).get("SpawnSpellings.java"))
                .as("Class.forName of ProcessBuilder, and of the platform's builder").isEqualTo(2);
        assertThat(byMethod.apply(site -> site.ref().name().equals("execDecided") || runsACommand(site)))
                .as("nothing here is the rack's").isEmpty();
        for (String platform : java.util.List.of("org/netbeans/modules/nativeexecution/api/NativeProcessBuilder",
                "org/netbeans/api/extexecution/base/ProcessBuilder", "org/netbeans/api/extexecution/ExecutionService")) {
            assertThat(makesAProcess(new ClassCensus.Site("m", "F.java", "T", "m", false,
                    new ClassCensus.Ref(platform, "call"), "invoke"))).as(platform).isTrue();
        }
        assertThat(makesAProcess(new ClassCensus.Site("m", "F.java", "T", "m", false,
                new ClassCensus.Ref("java/lang/Runtime", "addShutdownHook"), "invoke")))
                .as("the runtime's other methods are not a process").isFalse();
    }

    /**
     * Source without its comments: a gate named in a comment is not a gate.
     * String-aware since the 3.15.0 review: two regular expressions took a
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
        Set<String> alsoStartsElsewhere = Set.of("LanguageServers.java");
        java.util.regex.Pattern bounded = java.util.regex.Pattern.compile(
                "runBounded\\s*\\((?s:.*?)\\)\\s*;");
        Set<String> checked = new TreeSet<>();
        for (String module : modulesOutsideCore()) {
            Path root = Path.of("..", module, "src", "main", "java");
            if (!Files.isDirectory(root)) {
                continue;
            }
            try (Stream<Path> files = Files.walk(root)) {
                for (Path p : files.filter(f -> f.toString().endsWith(".java")).toList()) {
                    String name = p.getFileName().toString();
                    String row = BUILDER_LEDGER.get(name);
                    if (row == null || !row.contains("runs in: the neutral folder")
                            || alsoStartsElsewhere.contains(name)) {
                        continue;
                    }
                    String src = code(Files.readString(p));
                    if (!src.contains("ProcessSupport")) {
                        continue; // another class of the same name
                    }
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
        assertThat(checked).contains("DockerClient.java", "PortScanner.java", "ProcessRemoteRunner.java",
                "EnvironmentDoctor.java", "NpmService.java", "ImagePress.java", "GitSetupAction.java",
                "OpsHub.java", "ReducedMotion.java", "ComplexTextShaping.java");
    }

    /** How many builder()/runBounded() calls each classified file holds: see {@link #RUN_SITES}. */
    private static final Map<String, Integer> BUILDER_SITES = Map.ofEntries(
            Map.entry("JsDebugServer.java", 2), Map.entry("PrettierFormatter.java", 1),
            Map.entry("SassCompiler.java", 1), Map.entry("DockerClient.java", 1),
            Map.entry("CommandExecutor.java", 1), Map.entry("InteractiveProcess.java", 1),
            Map.entry("Web3StudioTopComponent.java", 1), Map.entry("CheckMyWorkAction.java", 1),
            Map.entry("ComplexTextShaping.java", 1), Map.entry("CommandProbe.java", 1),
            Map.entry("OpsHub.java", 1), Map.entry("ReducedMotion.java", 1), Map.entry("GitWhere.java", 1),
            Map.entry("ProcessRemoteRunner.java", 1), Map.entry("EnvironmentDoctor.java", 1),
            Map.entry("GitSetupAction.java", 1), Map.entry("GitStatusLine.java", 9),
            Map.entry("DocsContract.java", 1), Map.entry("ImagePress.java", 1),
            Map.entry("NpmService.java", 2), Map.entry("PortScanner.java", 1),
            Map.entry("LineBlame.java", 1), Map.entry("TasksTopComponent.java", 1),
            Map.entry("ProjectTemplates.java", 2), Map.entry("LanguageServers.java", 2));

    @Test
    @DisplayName("every caller outside core of a core method that can make a process is classified too")
    void everyBuilderSiteIsClassified() throws IOException {
        // The population is whatever core's closure holds, not two names: a
        // third primitive added to core has its callers counted here at once.
        Set<String> core = coreClosure();
        ClassCensus census = classes();
        Map<String, Integer> found = census.count(site -> outsideCore(site) && census.reaches(site.ref(), core));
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
                .contains("WorkspaceTrust.isTrusted(");
        assertThat(codeOf("../editor/src/main/java/org/nmox/studio/editor/format/PrettierFormatter.java"))
                .contains("WorkspaceTrust.isTrusted(");
    }
}
