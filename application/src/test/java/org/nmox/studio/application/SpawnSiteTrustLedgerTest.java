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
                "GATED: exec itself asks Workspace Trust about the folder it is about to start in "
            + "(mayStartIn), before it stops the last run, loads the folder's .env or reaches the "
            + "lane (3.15.0). This row read GATED-BY-CALLER, 'reachable only through "
            + "CommandDevice.launch, whose trustCheck gates before exec', and both halves were "
            + "false: PREFLIGHT, the REPL's INSTALL and the git device's `git add -A` reached exec "
            + "without launch, and launch asked only where a device required a manifest, so GIT, "
            + "SSH, TUNNEL, VITALS, BENCH, ANVIL and the static dev servers never asked. Measured "
            + "with their argv in a hostile folder: `npx serve` ran the folder's own "
            + "node_modules/.bin/serve, `git status` its core.fsmonitor, `git commit` its hook"),
            Map.entry("DockerPanelTopComponent.java",
                "GATED: requestTrust before Build Image and Run Container (3.15.0). This row read "
            + "BLESSED for 'our own fixed docker verbs', and `docker build .` is aimed at the "
            + "folder: it builds the Dockerfile found there, and the image is then run with a "
            + "published port. The panel's polled verbs are DockerClient's, in the other ledger"),
            Map.entry("NgSchematicAction.java",
                "GATED: requestTrust before ng generate — the CLI and the project's "
            + "schematics execute the repo's own code (v1.239.0)"),
            Map.entry("VsCodeTaskSearchProvider.java",
                "GATED: requestTrust on the project before a .vscode/tasks.json task spawns — the "
            + "task's command is the repository's own text; npm-type tasks go to NpmService's "
            + "own gate (v3.1.0)")
    );;

    @Test
    @DisplayName("every CommandExecutor.run caller is classified in the trust ledger")
    void everySpawnSiteIsClassified() throws IOException {
        Set<String> found = new TreeSet<>();
        for (String module : new String[]{"core", "editor", "tools", "rack", "project",
            "ui", "apiclient", "dbstudio", "web3", "infra"}) {
            Path src = Path.of("..", module, "src", "main", "java");
            if (!Files.isDirectory(src)) {
                continue;
            }
            try (Stream<Path> files = Files.walk(src)) {
                files.filter(p -> p.toString().endsWith(".java"))
                        .filter(p -> {
                            try {
                                return Files.readString(p).contains("CommandExecutor.run(");
                            } catch (IOException e) {
                                return false;
                            }
                        })
                        .forEach(p -> found.add(p.getFileName().toString()));
            }
        }
        // CommandExecutor.java itself hosts the primitive, not a call site
        found.remove("CommandExecutor.java");
        assertThat(found)
                .as("a spawn site missing from the ledger is UNCLASSIFIED — decide "
                        + "whether its argv is project-controlled, gate it or bless "
                        + "it IN THE LEDGER, and only then add it here")
                .isEqualTo(new TreeSet<>(LEDGER.keySet()));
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
                "DockerPanelTopComponent.java", "../rack/src/main/java/org/nmox/studio/rack/docker/DockerPanelTopComponent.java");
        for (Map.Entry<String, String> e : paths.entrySet()) {
            assertThat(Files.readString(Path.of(e.getValue())))
                    .as(e.getKey() + " is classified GATED — the gate must exist in its source")
                    .contains("WorkspaceTrust.requestTrust");
        }
        // the rack engine's own door: asked in exec, before the last run is
        // stopped or the lane is reached (3.15.0)
        String device = code(Files.readString(Path.of(
                "../rack/src/main/java/org/nmox/studio/rack/model/RackDevice.java")));
        assertThat(device).contains("WorkspaceTrust::requestTrust");
        int asks = device.indexOf("if (!mayStartIn(workingDir)) {");
        assertThat(asks).as("exec asks").isPositive();
        assertThat(asks).as("before anything of the launch happens")
                .isLessThan(device.indexOf("launchSeq.incrementAndGet()"))
                .isLessThan(device.indexOf("CommandExecutor.run("));
        // web3's forge buttons gate through the soft-dependency facade
        assertThat(Files.readString(Path.of(
                "../web3/src/main/java/org/nmox/studio/web3/ui/Web3StudioTopComponent.java")))
                .as("Contract Studio's forge build/test execute the repo's Foundry "
                        + "project (ffi = host commands) — gated via TrustGate (v1.224.0)")
                .contains("TrustGate.find()");
        // and the rack publishes the facade's one implementation
        assertThat(Files.readString(Path.of(
                "../rack/src/main/java/org/nmox/studio/rack/service/RackTrustGate.java")))
                .contains("@ServiceProvider(service = TrustGate.class)");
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
                + "registry it named with a value of the environment in the address. The home "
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
     * The third enumeration (3.15.0): a bare {@code new ProcessBuilder(}
     * outside core. Neither scan above sees one, and two exist: the
     * language servers' launch and the Python and Go debug adapters. Both
     * were gated; nothing would have failed had either stopped being.
     */
    private static final Map<String, String> RAW_LEDGER = Map.ofEntries(
            Map.entry("LanguageServers.java",
                "GATED: launch() asks ServerTrust before the server is resolved or started (3.5.6); "
                + "the server starts in the project's folder, or the neutral one for a file in no project"),
            Map.entry("DapDebugAction.java",
                "GATED: every debug door asks requestTrust about the trust root before an adapter "
                + "is started (v1.37.0); debugpy and dlv start in the debugged file's folder"));

    private static final java.util.regex.Pattern RAW_CALL = java.util.regex.Pattern.compile(
            "new\\s+ProcessBuilder\\s*\\(|Runtime\\s*\\.\\s*getRuntime\\s*\\(\\s*\\)\\s*\\.\\s*exec\\s*\\(");

    @Test
    @DisplayName("every bare ProcessBuilder outside core is classified too, and its gate is in its source")
    void everyRawSpawnIsClassified() throws IOException {
        Map<String, Path> found = new java.util.TreeMap<>();
        for (String module : MODULES_OUTSIDE_CORE) {
            Path src = Path.of("..", module, "src", "main", "java");
            if (!Files.isDirectory(src)) {
                continue;
            }
            try (Stream<Path> files = Files.walk(src)) {
                for (Path p : files.filter(f -> f.toString().endsWith(".java")).toList()) {
                    if (RAW_CALL.matcher(code(Files.readString(p))).find()) {
                        found.put(p.getFileName().toString(), p);
                    }
                }
            }
        }
        assertThat(found.keySet())
                .as("a process started without ProcessSupport is seen by neither ledger above: "
                        + "use ProcessSupport.builder, or gate it and classify it here")
                .isEqualTo(new TreeSet<>(RAW_LEDGER.keySet()));
        assertThat(code(Files.readString(found.get("LanguageServers.java"))))
                .contains("ServerTrust.refuses(command.get(0), dir)");
        assertThat(code(Files.readString(found.get("DapDebugAction.java"))))
                .contains("WorkspaceTrust.requestTrust(");
    }

    private static final String[] MODULES_OUTSIDE_CORE = {"editor", "tools", "rack", "project",
        "ui", "apiclient", "dbstudio", "web3", "infra"};

    /** Source without its comments: a gate named in a comment is not a gate. */
    private static String code(String src) {
        return src.replaceAll("(?s)/\\*.*?\\*/", "").replaceAll("(?m)^\\s*//.*$", "");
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
        for (String module : MODULES_OUTSIDE_CORE) {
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

    /** A builder()/runBounded() call however the formatter broke the line. */
    private static final java.util.regex.Pattern BUILDER_CALL = java.util.regex.Pattern.compile(
            "ProcessSupport\\s*\\.\\s*(builder|runBounded)\\s*\\(");

    @Test
    @DisplayName("every ProcessSupport.builder caller outside core is classified too")
    void everyBuilderSiteIsClassified() throws IOException {
        Set<String> found = new TreeSet<>();
        for (String module : new String[]{"editor", "tools", "rack", "project",
            "ui", "apiclient", "dbstudio", "web3", "infra"}) {
            Path src = Path.of("..", module, "src", "main", "java");
            if (!Files.isDirectory(src)) {
                continue;
            }
            try (Stream<Path> files = Files.walk(src)) {
                files.filter(p -> p.toString().endsWith(".java"))
                        .filter(p -> {
                            try {
                                String body = Files.readString(p);
                                // whitespace-tolerant: ProjectTemplates spelled the call
                                // as `ProcessSupport\n    .runBounded(` and evaded a
                                // substring scan for ~45 releases (v2.85.0 review)
                                return BUILDER_CALL.matcher(body).find();
                            } catch (IOException e) {
                                return false;
                            }
                        })
                        .forEach(p -> found.add(p.getFileName().toString()));
            }
        }
        assertThat(found)
                .as("a ProcessSupport.builder site missing from BUILDER_LEDGER is "
                        + "UNCLASSIFIED — gate it or bless it in writing first")
                .isEqualTo(new TreeSet<>(BUILDER_LEDGER.keySet()));
    }

    @Test
    @DisplayName("the builder ledger's GATED rows are true in source")
    void gatedBuilderFilesReallyGate() throws IOException {
        assertThat(Files.readString(Path.of(
                "../editor/src/main/java/org/nmox/studio/editor/sass/SassCompiler.java")))
                .contains("WorkspaceTrust.isTrusted");
        assertThat(Files.readString(Path.of(
                "../editor/src/main/java/org/nmox/studio/editor/format/PrettierFormatter.java")))
                .contains("WorkspaceTrust.isTrusted");
    }
}
