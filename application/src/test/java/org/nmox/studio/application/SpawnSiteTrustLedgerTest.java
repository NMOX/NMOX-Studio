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
                "GATED-BY-CALLER: reachable only through CommandDevice.launch/launchWithEnv, "
            + "whose trustCheck gates before exec (v1.93.0)"),
            Map.entry("DockerPanelTopComponent.java",
                "BLESSED: argv is our own fixed docker verbs; a project Dockerfile builds "
            + "inside a container, not on the host"),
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
                "VsCodeTaskSearchProvider.java", "../tools/src/main/java/org/nmox/studio/tools/vscode/VsCodeTaskSearchProvider.java");
        for (Map.Entry<String, String> e : paths.entrySet()) {
            assertThat(Files.readString(Path.of(e.getValue())))
                    .as(e.getKey() + " is classified GATED — the gate must exist in its source")
                    .contains("WorkspaceTrust.requestTrust");
        }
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
                "BLESSED: our own fixed docker verbs; project Dockerfiles build in a container, not the host"),
            Map.entry("CommandExecutor.java",
                "BLESSED-PRIMITIVE: deliberately un-gated (v1.103.0 law) — trust is the caller's job, "
                + "and the CommandExecutor.run ledger above enumerates those callers"),
            Map.entry("InteractiveProcess.java",
                "BLESSED: REPL interpreters from the learning catalog / ENGINE knob — the user's "
                + "chosen tool, not a project-controlled argv"),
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
                + "self-attach is refused, as on an install updated in-app without the conf flag (v2.171.0)"),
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
                + "the file under ~/.nmox/ops and never the user's own"),
            Map.entry("ReducedMotion.java",
                "BLESSED: macOS `defaults read com.apple.universalaccess reduceMotion`, a fixed argv "
                + "read once per session off the EDT so the HUD honours the system's Reduce Motion "
                + "(3.11.0); runs nothing of a project's"),
            Map.entry("ProcessRemoteRunner.java",
                "BLESSED: the user's own `ssh` with a Hub-built argv (SshTarget refuses option-looking "
                + "and shell-looking names; the remote line is a fixed probe script or a DeployPlan "
                + "whose only spliced values are a validated slug, two ports and a digit stamp). "
                + "Nothing of a project runs on THIS machine: what the line carries runs on a server "
                + "the user named and confirmed (3.11.0 Ops Hub); the project is only READ, bounded "
                + "and with secrets left out, to become the bundle on stdin"),
            Map.entry("EnvironmentDoctor.java",
                "BLESSED: the fixed probe table's own `tool --version` argv, bounded (v1.106.0)"),
            Map.entry("GitSetupAction.java",
                "BLESSED: the user's own `git config --global` with fixed words and a value "
                + "from GitSetup's constant table (3.2.0) — reads with --get, writes only on "
                + "Apply, Close the default button; nothing a project controls is executed"),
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
                + "scene itself just wrote, only when -Dnmox.shots.staged runs the forge (v2.164.0)"),
            Map.entry("ImagePress.java",
                "BLESSED: the user's own cwebp with our fixed flags at an explicit gesture (v1.183.0)"),
            Map.entry("NpmService.java",
                "BLESSED here: only the fixed-tool npm ls/--version probes ride runBounded; "
                + "script runs go through CommandExecutor and the run-ledger above (v1.103.0)"),
            Map.entry("PortScanner.java",
                "BLESSED: SONAR's fixed lsof/netstat argv — nothing project-controlled"),
            Map.entry("LineBlame.java",
                "BLESSED: the user's own `git blame --porcelain --no-textconv -- <name>`, "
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
                + "log/remote/status/add/amend (v2.85.0); never project-controlled"),
            Map.entry("LanguageServers.java",
                "BLESSED: the rust-analyzer `--version` liveness probe and the 3.5.5 probes that "
                + "ask an interpreter whether a server package is installed — the user's own PATH "
                + "tool via ToolLocator, fixed argv, no working dir (v1.351.0). The servers "
                + "themselves are GATED at launch(): a server that runs the project's code waits "
                + "for trust, every binary classified in ServerTrust and held by "
                + "ServerTrustLedgerTest (3.5.6); a project-local server binary was already "
                + "behind isTrusted (v1.102.0). Invisible to the substring scan until v2.85.0"));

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
