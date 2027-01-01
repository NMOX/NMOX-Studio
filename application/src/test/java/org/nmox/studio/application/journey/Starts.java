package org.nmox.studio.application.journey;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/**
 * Who starts processes, seen from the running app.
 *
 * <p>{@code SpawnSiteTrustLedgerTest} counts the places in the product's
 * compiled classes that make a process, and cannot see one made inside a
 * library, by native code or by a name put together at run time. The JDK
 * itself reports each start with its stack, whoever asked. So after a
 * journey, whatever it was about, each start has to be made by a class of
 * that ledger, or be one of the platform's that is named here. The class
 * that makes it counts, not one further down: a library that one of ours
 * called is a stranger still.
 */
final class Starts {

    private Starts() {
    }

    /** The classes the trust ledger has a row for: {@code JourneyGateTest} holds this to the ledger. */
    static final Set<String> LEDGERED = Set.of(
            "org.nmox.studio.editor.blame.LineBlame",
            "org.nmox.studio.editor.debug.DapDebugAction",
            "org.nmox.studio.editor.debug.dap.JsDebugServer",
            "org.nmox.studio.editor.format.PrettierFormatter",
            "org.nmox.studio.editor.lsp.LanguageServerInstaller",
            "org.nmox.studio.editor.lsp.LanguageServers",
            "org.nmox.studio.editor.sass.SassCompiler",
            "org.nmox.studio.editor.testing.RunFocusedTestAction",
            "org.nmox.studio.infra.ops.OpsHub",
            "org.nmox.studio.infra.ops.remote.ProcessRemoteRunner",
            "org.nmox.studio.infra.ops.ui.ReducedMotion",
            "org.nmox.studio.infra.ops.ui.TerminalDoor",
            "org.nmox.studio.rack.devices.CommandProbe",
            "org.nmox.studio.core.docker.DockerClient",
            "org.nmox.studio.core.trust.GitWhere",
            "org.nmox.studio.rack.docker.DockerPanelTopComponent",
            "org.nmox.studio.rack.engine.CommandExecutor",
            "org.nmox.studio.rack.engine.InteractiveProcess",
            "org.nmox.studio.rack.engine.PortScanner",
            "org.nmox.studio.rack.model.RackDevice",
            "org.nmox.studio.rack.projectstudio.EnvironmentDoctor",
            "org.nmox.studio.rack.projectstudio.ImagePress",
            "org.nmox.studio.rack.projectstudio.NewProjectDialog",
            "org.nmox.studio.rack.projectstudio.ProjectConfigDialog",
            "org.nmox.studio.rack.projectstudio.ProjectTemplates",
            "org.nmox.studio.rack.service.FilterPasses",
            "org.nmox.studio.rack.service.GitPullRequests",
            "org.nmox.studio.rack.service.GitStatusLine",
            "org.nmox.studio.tools.npm.NpmService",
            "org.nmox.studio.tools.npm.WebProjectActionProvider",
            "org.nmox.studio.tools.vscode.VsCodeTaskSearchProvider",
            "org.nmox.studio.ui.actions.CheckMyWorkAction",
            "org.nmox.studio.ui.actions.GitSetupAction",
            "org.nmox.studio.ui.actions.NewExperimentAction",
            "org.nmox.studio.ui.actions.NgSchematicAction",
            "org.nmox.studio.ui.browser.fx.ComplexTextShaping",
            "org.nmox.studio.ui.tasks.TasksTopComponent",
            "org.nmox.studio.web3.ui.DocsContract",
            "org.nmox.studio.web3.ui.ForgeRuns");

    /**
     * What the platform and its libraries start for themselves: the class,
     * and the whole command. The class alone is not enough: JGit starts a
     * repository's own hooks by the same one.
     */
    static final Map<String, Pattern> PLATFORM = Map.of(
            // the git window's library asks which git is installed, and where that git keeps the machine's own settings
            "org.eclipse.jgit.util.FS", Pattern.compile("(?:.*[/\\\\])?(?:git(?:\\.exe)?\"? (?:--version|config --system --show-origin --list -z)"
                    + "|bash(?:\\.exe)?\"? --login -c which git|xcode-select -p)"),
            // JNA, on Linux, asks where the system keeps its libraries
            "org.netbeans.core.nativeaccess.NativeWindowSystemImpl", Pattern.compile("(?:.*/)?ldconfig -p"));

    /** What our own classes start through; who came to them is who counts. */
    private static final Set<String> DOORS = Set.of("org.nmox.studio.core.process.ProcessSupport", "org.nmox.studio.core.process.StartedIn");

    /** Fails where a start is nobody's. That somebody listened is the agent's to prove: it must hear a start of its own. */
    static void check(List<List<String>> starts) {
        List<String> unknown = unknown(starts);
        Journal.check(unknown.isEmpty(), "no trust ledger knows who started " + String.join("; ", unknown));
    }

    /** What stands for the census of an app that could not give one, and is nobody's start. */
    static List<List<String>> deaf(String why) {
        return List.of(List.of("", "", "nothing that can be told (" + why + ")", ""));
    }

    /** @param starts as {@link App#starts} says them: {pid, folder, command, the classes that asked for it} */
    static List<String> unknown(List<List<String>> starts) {
        List<String> unknown = new ArrayList<>();
        for (List<String> start : starts) {
            String maker = Stream.of(start.get(3).split(" ")).filter(c -> !DOORS.contains(c)).findFirst().orElse("");
            Pattern platform = PLATFORM.get(maker);
            if (!LEDGERED.contains(maker) && (platform == null || !platform.matcher(start.get(2)).matches())) {
                unknown.add(start.get(2) + ", asked for by " + (start.get(3).isEmpty() ? "nobody the JDK could name" : start.get(3)));
            }
        }
        return unknown;
    }
}
