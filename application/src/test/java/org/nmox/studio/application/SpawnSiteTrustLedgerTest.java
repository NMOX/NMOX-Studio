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
            + "the process will start in, whose .env is read into its environment (mayStartIn, "
            + "final; 3.15.0). exec asks it itself, before the last run is stopped or the lane is "
            + "reached. execDecided, which holds the one CommandExecutor.run, is for a caller that "
            + "has just asked and wants its refusal to read as a refusal: its callers are "
            + "enumerated in CALLER_GATED below. Never asked about: the home folder exactly and "
            + "the default workspace exactly, for a device that needs no project. This row read "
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

    /** A call or a method reference: {@code CommandExecutor::run} handed to something is the same door. */
    private static final java.util.regex.Pattern RUN_CALL = java.util.regex.Pattern.compile(
            "CommandExecutor\\s*(?:\\.|::)\\s*run\\b");

    @Test
    @DisplayName("every CommandExecutor.run caller is classified in the trust ledger")
    void everySpawnSiteIsClassified() throws IOException {
        Map<String, Integer> found = census(RUN_CALL, modules());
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

    /** file name → how many times {@code call} occurs in its code, comments apart, over the given modules' main sources. */
    private static Map<String, Integer> census(java.util.regex.Pattern call, java.util.List<String> modules)
            throws IOException {
        Map<String, Integer> found = new java.util.TreeMap<>();
        for (String module : modules) {
            Path src = Path.of("..", module, "src", "main", "java");
            if (!Files.isDirectory(src)) {
                continue; // branding and the application module ship no Java of their own
            }
            try (Stream<Path> files = Files.walk(src)) {
                for (Path p : files.filter(f -> f.toString().endsWith(".java")).toList()) {
                    java.util.regex.Matcher m = call.matcher(code(Files.readString(p)));
                    int n = 0;
                    while (m.find()) {
                        n++;
                    }
                    if (n > 0) {
                        found.merge(p.getFileName().toString(), n, Integer::sum);
                    }
                }
            }
        }
        return found;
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
        int asks = device.indexOf("if (!mayStartIn(workingDir)) {");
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
    private record CallerGated(String door, java.util.regex.Pattern call, String itself, Map<String, Integer> callers) {
    }

    private static final java.util.List<CallerGated> CALLER_GATED = java.util.List.of(
            new CallerGated("RackDevice.execDecided: each caller asks mayStartIn about the same folder first",
                    java.util.regex.Pattern.compile("\\bexecDecided\\s*\\("), "RackDevice.java",
                    Map.of("CommandDevice.java", 2, "GitDevice.java", 1, "PreflightDevice.java", 1,
                            "ReplDevice.java", 1, "ExtensionDevice.java", 1)),
            new CallerGated("InteractiveProcess.start: the REPL device asks before START",
                    java.util.regex.Pattern.compile("InteractiveProcess\\s*(?:\\.|::)\\s*start\\b"), "InteractiveProcess.java",
                    Map.of("ReplDevice.java", 1)),
            new CallerGated("JsDebugServer: every debug door asks requestTrust before an adapter exists",
                    java.util.regex.Pattern.compile("JsDebugServer\\s*(?:\\.|::)\\s*\\w+\\s*\\(|new\\s+JsDebugServer\\b"),
                    "JsDebugServer.java", Map.of("DapDebugAction.java", 1, "BrowserDebugAction.java", 1)),
            new CallerGated("TerminalDoor.open: the Ops Hub hands it an SshTarget argv and the home folder",
                    java.util.regex.Pattern.compile("TerminalDoor\\s*(?:\\.|::)\\s*open\\b"), "TerminalDoor.java",
                    Map.of("OpsHubTopComponent.java", 2)));

    @Test
    @DisplayName("every caller of a door that leaves the question to its caller is named, with its number of calls")
    void everyCallerOfACallerGatedDoorIsNamed() throws IOException {
        for (CallerGated door : CALLER_GATED) {
            Map<String, Integer> found = census(door.call(), modules());
            found.remove(door.itself());
            assertThat(found).as(door.door() + ". A new caller, or a new call: read it, see that it asks, then name it")
                    .isEqualTo(new java.util.TreeMap<>(door.callers()));
        }
        // each execDecided caller asks in its own code
        for (String caller : java.util.List.of("devices/CommandDevice.java", "devices/GitDevice.java",
                "devices/PreflightDevice.java", "devices/ReplDevice.java", "devices/ExtensionDevice.java")) {
            String src = codeOf("../rack/src/main/java/org/nmox/studio/rack/" + caller);
            assertThat(src.indexOf("mayStartIn(")).as(caller + " asks").isPositive()
                    .as(caller + " asks BEFORE its first decided start").isLessThan(src.indexOf("execDecided("));
        }
    }

    /**
     * Who changes the question. {@code mayStartIn} is final; what a device
     * can change is the folder asked about, the seam asked through, and
     * whether the person's own two folders are asked about at all. Each
     * override is named with its reason, and a new one fails here.
     */
    private static final Map<String, String> QUESTION_OVERRIDES = Map.of(
            "RackDevice.java", "4: declares mayStartIn (final), askTrust, folderToAsk and ownFoldersUnasked",
            "CommandDevice.java", "2: askTrust through the family's trustCheck seam; ownFoldersUnasked only "
                    + "for a device that needs no manifest, so one that runs a project's manifest asks at home as before",
            "GitDevice.java", "1: folderToAsk adds the repository root git would honour, unless it is the person's own",
            "PreflightDevice.java", "2: askTrust through trustCheck; folderToAsk adds the repository root, its checklist runs git",
            "ReplDevice.java", "1: askTrust through trustCheck",
            "ExtensionDevice.java", "2: askTrust through its trustGate seam; ownFoldersUnasked false, a "
                    + "stranger's device asks wherever it is aimed");

    @Test
    @DisplayName("every device that changes which folder is asked about, or through what, is named with its reason")
    void everyChangeToTheQuestionIsNamed() throws IOException {
        Map<String, Integer> found = census(java.util.regex.Pattern.compile(
                "(?:boolean\\s+(?:mayStartIn|askTrust|ownFoldersUnasked)|File\\s+folderToAsk)\\s*\\("), modules());
        Map<String, Integer> named = new java.util.TreeMap<>();
        QUESTION_OVERRIDES.forEach((file, why) -> named.put(file, Integer.valueOf(why.substring(0, why.indexOf(':')))));
        assertThat(found).as("an override of the trust question nobody argued for").isEqualTo(named);
        assertThat(codeOf("../rack/src/main/java/org/nmox/studio/rack/model/RackDevice.java"))
                .as("whether to ask is nobody's to override").contains("protected final boolean mayStartIn(");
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
                + "requires the repository's folder to be trusted"),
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

    /** How many raw process sites each classified file holds: see {@link #RUN_SITES}. */
    private static final Map<String, Integer> RAW_SITES = Map.of(
            "LanguageServers.java", 1, "DapDebugAction.java", 2, "TerminalDoor.java", 2);

    /**
     * A process made without ProcessSupport, however it is spelled: the
     * constructor (with or without {@code java.lang.}), a method reference
     * to it or to {@code start}, {@code Runtime.exec}, and the platform's
     * native-execution classes, which are reached by name through
     * reflection.
     */
    private static final java.util.regex.Pattern RAW_CALL = java.util.regex.Pattern.compile(
            "new\\s+(?:java\\s*\\.\\s*lang\\s*\\.\\s*)?ProcessBuilder\\s*\\("
            + "|ProcessBuilder\\s*::\\s*(?:new|start)"
            + "|Runtime\\s*\\.\\s*getRuntime\\s*\\(\\s*\\)\\s*\\.\\s*exec\\s*\\("
            + "|NativeProcessBuilder|NativeExecutionService");

    @Test
    @DisplayName("every process made without ProcessSupport outside core is classified too, and its gate is in its source")
    void everyRawSpawnIsClassified() throws IOException {
        Map<String, Integer> found = census(RAW_CALL, modulesOutsideCore());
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
    @DisplayName("the census sees every spelling of a spawn: a full class name, a method reference, the platform's builder by name")
    void theCensusSeesEverySpelling() {
        for (String spelled : java.util.List.of(
                "new ProcessBuilder(cmd)", "new java.lang.ProcessBuilder(cmd)", "new java . lang . ProcessBuilder (cmd)",
                "run(ProcessBuilder::new)", "run(ProcessBuilder::start)", "Runtime.getRuntime().exec(cmd)",
                "Class.forName(\"org.netbeans.modules.nativeexecution.api.NativeProcessBuilder\")",
                "Class.forName(\"org.netbeans.modules.nativeexecution.api.execution.NativeExecutionService\")")) {
            assertThat(RAW_CALL.matcher(code(spelled)).find()).as(spelled).isTrue();
        }
        assertThat(RUN_CALL.matcher("spawn(CommandExecutor::run)").find()).isTrue();
        assertThat(RUN_CALL.matcher("CommandExecutor\n        .run(tab, dir").find()).isTrue();
        assertThat(BUILDER_CALL.matcher("lane.submit(ProcessSupport::runBounded)").find()).isTrue();
        assertThat(BUILDER_CALL.matcher("ProcessSupport::builder").find()).isTrue();
        assertThat(RAW_CALL.matcher(code("// new ProcessBuilder(cmd) would do it")).find())
                .as("a comment is not a site").isFalse();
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
                    if (!BUILDER_CALL.matcher(src).find()) {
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

    /** A builder()/runBounded() call however the formatter broke the line, or a method reference to either. */
    private static final java.util.regex.Pattern BUILDER_CALL = java.util.regex.Pattern.compile(
            "ProcessSupport\\s*(?:\\.|::)\\s*(?:builder|runBounded)\\b");

    /** How many builder()/runBounded() calls each classified file holds: see {@link #RUN_SITES}. */
    private static final Map<String, Integer> BUILDER_SITES = Map.ofEntries(
            Map.entry("JsDebugServer.java", 2), Map.entry("PrettierFormatter.java", 1),
            Map.entry("SassCompiler.java", 1), Map.entry("DockerClient.java", 1),
            Map.entry("CommandExecutor.java", 1), Map.entry("InteractiveProcess.java", 1),
            Map.entry("Web3StudioTopComponent.java", 1), Map.entry("CheckMyWorkAction.java", 1),
            Map.entry("ComplexTextShaping.java", 1), Map.entry("CommandProbe.java", 1),
            Map.entry("OpsHub.java", 1), Map.entry("ReducedMotion.java", 1),
            Map.entry("ProcessRemoteRunner.java", 1), Map.entry("EnvironmentDoctor.java", 1),
            Map.entry("GitSetupAction.java", 1), Map.entry("GitStatusLine.java", 9),
            Map.entry("DocsContract.java", 1), Map.entry("ImagePress.java", 1),
            Map.entry("NpmService.java", 2), Map.entry("PortScanner.java", 1),
            Map.entry("LineBlame.java", 1), Map.entry("TasksTopComponent.java", 1),
            Map.entry("ProjectTemplates.java", 2), Map.entry("LanguageServers.java", 2));

    @Test
    @DisplayName("every ProcessSupport.builder caller outside core is classified too")
    void everyBuilderSiteIsClassified() throws IOException {
        // whitespace-tolerant: ProjectTemplates spelled the call as
        // `ProcessSupport\n    .runBounded(` and evaded a substring scan for
        // ~45 releases (v2.85.0 review)
        Map<String, Integer> found = census(BUILDER_CALL, modulesOutsideCore());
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
