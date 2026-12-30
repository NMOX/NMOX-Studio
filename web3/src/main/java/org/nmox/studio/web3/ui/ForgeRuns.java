package org.nmox.studio.web3.ui;

import java.awt.Color;
import java.io.BufferedReader;
import java.io.File;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.List;
import javax.swing.SwingUtilities;
import org.nmox.studio.core.process.ProcessSupport;
import org.nmox.studio.core.process.StartedIn;
import org.nmox.studio.core.process.ToolLocator;
import org.nmox.studio.web3.engine.GasReportParser;
import org.openide.util.NbBundle.Messages;

import static org.nmox.studio.web3.ui.Web3StudioTopComponent.AMBER;
import static org.nmox.studio.web3.ui.Web3StudioTopComponent.FAIL_RED;
import static org.nmox.studio.web3.ui.Web3StudioTopComponent.FORGE_HINT;
import static org.nmox.studio.web3.ui.Web3StudioTopComponent.NO_PROJECT_HINT;
import static org.nmox.studio.web3.ui.Web3StudioTopComponent.OK_GREEN;
import static org.nmox.studio.web3.ui.Web3StudioTopComponent.RP;
import static org.nmox.studio.web3.ui.Web3StudioTopComponent.balloon;

/**
 * Runs forge in the aimed project: Compile ({@code forge build}) and the gas
 * report ({@code forge test --gas-report}). Both run the project's own code,
 * so both ask Workspace Trust on the event thread before anything else, and
 * the process is made by {@code StartedIn.start}, which refuses where trust
 * was taken back since.
 */
@Messages({
    "Web3StudioTopComponent_gasReportRunning=Running forge test --gas-report\u2026",
    "Web3StudioTopComponent_noGasTable=No gas table in the output \u2014 does the project have tests?",
    "Web3StudioTopComponent_forgeTestFailed=forge test failed (exit {0}) \u2014 see the log",
    "Web3StudioTopComponent_gasRowsOne={0} function row",
    "Web3StudioTopComponent_gasRowsMany={0} function rows",
    "Web3StudioTopComponent_gasRowsExit={0} \u00b7 forge exit {1}",
    "Web3StudioTopComponent_forgeNotFound=forge not found",
    "Web3StudioTopComponent_gasReportInterrupted=Gas report interrupted",
    "Web3StudioTopComponent_forgeBuilding=forge build\u2026",
    "Web3StudioTopComponent_forgeBuildOk=forge build OK",
    "Web3StudioTopComponent_forgeBuildFailed=forge build failed (exit {0}) \u2014 see the log",
    "Web3StudioTopComponent_compileInterrupted=Compile interrupted",
    "Web3StudioTopComponent_notTrusted=Not run \u2014 workspace not trusted"
})
final class ForgeRuns {

    private final Web3StudioTopComponent window;

    ForgeRuns(Web3StudioTopComponent window) {
        this.window = window;
    }

    private boolean compiling;
    private boolean gasRunning;

    void runGasReport() {
        File dir = window.projectDirOrNull();
        if (dir == null) {
            window.status(NO_PROJECT_HINT, FAIL_RED);
            return;
        }
        if (!trustedToRunProjectCode(dir)) {
            return;
        }
        if (gasRunning) {
            return;
        }
        gasRunning = true;
        window.oversight.gasButton.setEnabled(false);
        window.appendLog("$ forge test --gas-report\n");
        window.status(Bundle.Web3StudioTopComponent_gasReportRunning(), Color.GRAY);
        File reading = window.boundDir();
        RP.post(() -> {
            try {
                StringBuilder output = new StringBuilder();
                int exit = streamProcess(
                        List.of(forgeCommand(), "test", "--gas-report"), dir, output);
                List<GasReportParser.FunctionGas> rows =
                        GasReportParser.parseGasReport(output.toString());
                SwingUtilities.invokeLater(() -> {
                    gasRunning = false;
                    window.oversight.gasButton.setEnabled(true);
                    if (!reading.equals(window.boundDir())) {
                        return; // the window reads another project now; the log has the report
                    }
                    window.oversight.gasModel.set(rows);
                    if (rows.isEmpty()) {
                        window.status(exit == 0
                                ? Bundle.Web3StudioTopComponent_noGasTable()
                                : Bundle.Web3StudioTopComponent_forgeTestFailed(String.valueOf(exit)),
                                FAIL_RED);
                    } else {
                        String rowText = rows.size() == 1
                                ? Bundle.Web3StudioTopComponent_gasRowsOne(String.valueOf(rows.size()))
                                : Bundle.Web3StudioTopComponent_gasRowsMany(String.valueOf(rows.size()));
                        window.status(exit == 0 ? rowText
                                : Bundle.Web3StudioTopComponent_gasRowsExit(rowText, String.valueOf(exit)),
                                exit == 0 ? OK_GREEN : AMBER);
                    }
                });
            } catch (IOException notStarted) {
                SwingUtilities.invokeLater(() -> {
                    gasRunning = false;
                    window.oversight.gasButton.setEnabled(true);
                    sayNotStarted(notStarted);
                });
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
                SwingUtilities.invokeLater(() -> {
                    gasRunning = false;
                    window.oversight.gasButton.setEnabled(true);
                    window.status(Bundle.Web3StudioTopComponent_gasReportInterrupted(), FAIL_RED);
                });
            }
        });
    }

    void compile() {
        File dir = window.projectDirOrNull();
        if (dir == null) {
            window.status(NO_PROJECT_HINT, FAIL_RED);
            return;
        }
        if (!trustedToRunProjectCode(dir)) {
            return;
        }
        if (compiling) {
            return;
        }
        compiling = true;
        window.compileButton.setEnabled(false);
        window.appendLog("$ forge build\n");
        window.status(Bundle.Web3StudioTopComponent_forgeBuilding(), Color.GRAY);
        RP.post(() -> {
            try {
                StringBuilder ignored = new StringBuilder(0);
                int exit = streamProcess(List.of(forgeCommand(), "build"), dir, ignored);
                SwingUtilities.invokeLater(() -> {
                    compiling = false;
                    window.compileButton.setEnabled(true);
                    if (exit == 0) {
                        window.status(Bundle.Web3StudioTopComponent_forgeBuildOk(), OK_GREEN);
                        window.scanAgain();
                    } else {
                        window.status(Bundle.Web3StudioTopComponent_forgeBuildFailed(String.valueOf(exit)),
                                FAIL_RED);
                    }
                });
            } catch (IOException notStarted) {
                SwingUtilities.invokeLater(() -> {
                    compiling = false;
                    window.compileButton.setEnabled(true);
                    if (!(notStarted instanceof StartedIn.TakenBack)) {
                        window.appendLog(FORGE_HINT + "\n");
                    }
                    sayNotStarted(notStarted);
                });
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
                SwingUtilities.invokeLater(() -> {
                    compiling = false;
                    window.compileButton.setEnabled(true);
                    window.status(Bundle.Web3StudioTopComponent_compileInterrupted(), FAIL_RED);
                });
            }
        });
    }

    /** EDT. Trust taken back is said in its own sentence; anything else is a forge that is not there. */
    private void sayNotStarted(IOException why) {
        if (why instanceof StartedIn.TakenBack) {
            window.status(why.getMessage(), FAIL_RED);
            return;
        }
        window.status(FORGE_HINT, FAIL_RED);
        balloon(Bundle.Web3StudioTopComponent_forgeNotFound(), FORGE_HINT, false);
    }

    /**
     * Workspace Trust for the forge buttons (v1.224.0 spawn-site
     * sweep): {@code forge build} honors the repo's own foundry.toml
     * and {@code forge test} executes the repo's test contracts —
     * with Foundry's {@code ffi} cheatcode enabled those tests can run
     * ARBITRARY HOST COMMANDS, so this is the same inward-execution
     * flow every other project-code spawn gates. web3 carries no rack
     * dependency (v1.46.0), so the gate rides the {@link
     * org.nmox.studio.core.spi.TrustGate} facade; a null lookup means
     * the rack module is absent (no trust service exists to consult —
     * a degenerate install this product never ships).
     */
    private boolean trustedToRunProjectCode(File dir) {
        org.nmox.studio.core.spi.TrustGate gate =
                org.nmox.studio.core.spi.TrustGate.find();
        if (gate != null && !gate.requestTrust(dir)) {
            window.status(Bundle.Web3StudioTopComponent_notTrusted(), FAIL_RED);
            return false;
        }
        return true;
    }

    /**
     * Off-EDT: runs the command in {@code dir}, streaming each output
     * line to the log strip (and into {@code collector}); returns the
     * exit code. UTF-8, stderr merged — a compiler's diagnostics belong
     * in the same stream.
     */
    private int streamProcess(List<String> command, File dir, StringBuilder collector)
            throws IOException, InterruptedException {
        ProcessBuilder builder = ProcessSupport.startIn(ProcessSupport.builder(command), dir)
                .redirectErrorStream(true);
        Process process = StartedIn.start(dir, builder);
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(
                process.getInputStream(), StandardCharsets.UTF_8))) {
            String line;
            while ((line = reader.readLine()) != null) {
                collector.append(line).append('\n');
                String shown = line;
                SwingUtilities.invokeLater(() -> window.appendLog(shown + "\n"));
            }
        }
        return process.waitFor();
    }

    /**
     * Foundry's installer puts forge in ~/.foundry/bin, which the IDE's
     * augmented PATH doesn't cover — fall back to it explicitly before
     * letting the OS report "not found".
     */
    private static String forgeCommand() {
        if (!"forge".equals(ToolLocator.resolve("forge"))) {
            return "forge"; // resolvable on the augmented PATH
        }
        File foundry = ToolLocator.foundIn(new File(System.getProperty("user.home"), ".foundry/bin"), "forge");
        return foundry != null ? foundry.getAbsolutePath() : "forge";
    }
}
