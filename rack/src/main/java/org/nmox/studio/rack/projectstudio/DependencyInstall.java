package org.nmox.studio.rack.projectstudio;

import java.awt.Toolkit;
import java.awt.datatransfer.StringSelection;
import java.io.File;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.netbeans.api.progress.ProgressHandle;
import org.nmox.studio.core.process.InstallHints;
import org.nmox.studio.core.process.ToolLocator;
import org.nmox.studio.core.spi.LiveRuns;
import org.nmox.studio.core.util.PlainDialogs;
import org.nmox.studio.core.util.PlainStatus;
import org.nmox.studio.rack.devices.ProjectInspector;
import org.nmox.studio.rack.engine.CommandExecutor;
import org.nmox.studio.rack.service.WorkspaceTrust;
import org.openide.DialogDisplayer;
import org.openide.NotifyDescriptor;
import org.openide.awt.StatusDisplayer;
import org.openide.util.NbBundle;
import org.openide.util.RequestProcessor;

/**
 * The first install of a project that was just made, for New Project and New
 * Experiment (3.24.29; each had its own before). It ends in one of three ways a
 * newcomer has to tell apart: the tool is not there, the registry was not
 * reached, or something else. Until then a machine without Node was told that
 * "only the dependency download failed".
 *
 * <p>The folder is the one that was made, whatever project is open when it
 * ends, so Try Again can only mean that one.
 */
@NbBundle.Messages({
    "DependencyInstall_running=Installing dependencies with {0}…",
    "DependencyInstall_runLabel={0} install — {1}",
    "DependencyInstall_stopped=Install stopped — run {0} install when you are ready",
    "DependencyInstall_failedStatus={0} install failed (exit {1})",
    "DependencyInstall_noToolStatus={0} was not found, so nothing was installed",
    "DependencyInstall_noNetworkStatus={0} could not reach its registry",
    "DependencyInstall_title=Installing Dependencies",
    "DependencyInstall_noTool=Your project files were created. To install its packages and run it, this computer needs {0}, and it was not found.\n\nTo get it: {1}\n\nThen press Try Again. There is no need to start NMOX Studio again.",
    "DependencyInstall_noNetwork=Your project files were created, but {0} could not reach its package registry ({1}).\n\nCheck your connection. Behind a company proxy, {0} needs the proxy''s address in its own settings. Then press Try Again.",
    "DependencyInstall_failed=Your project files were created, but {0} install ended with exit code {1}.\n\nThe Output window, under Rack: {2}, shows what it said. Tools ▸ Environment Doctor shows which tools were found.",
    "DependencyInstall_tryAgain=Try Again",
    "DependencyInstall_copy=Copy Command",
    "DependencyInstall_close=Close"
})
public final class DependencyInstall {

    /** How an install ended. */
    enum End { DONE, STOPPED, NO_TOOL, NO_NETWORK, FAILED }

    /** What npm, pnpm, yarn and bun print when nobody answers, the proxy included. */
    private static final Pattern NOBODY_ANSWERS = Pattern.compile(
            "\\b(ENOTFOUND|ETIMEDOUT|EAI_AGAIN|ECONNREFUSED|ECONNRESET|ENETUNREACH|EHOSTUNREACH|ERR_SOCKET_TIMEOUT"
            + "|ERR_PNPM_META_FETCH_FAIL|SELF_SIGNED_CERT_IN_CHAIN|UNABLE_TO_GET_ISSUER_CERT_LOCALLY|ConnectionRefused|FailedToOpenSocket)\\b");

    private DependencyInstall() {
    }

    /**
     * Installs in {@code dir}, off the event thread, and says how it went.
     *
     * @param tab the name of its output
     * @param done what happens after it succeeded, on the thread that read its output
     */
    public static void start(File dir, String tab, Runnable done) {
        String pm = ProjectInspector.nodePackageManager(dir);
        // it joins the toolbar's stop (v2.71.0): a registry that does not answer is the
        // newcomer's most common wall, and it had no way out on the screen
        String label = Bundle.DependencyInstall_runLabel(pm, dir.getName());
        String id = "project-setup:" + dir.getAbsolutePath() + "#" + System.nanoTime();
        ProgressHandle progress = ProgressHandle.createHandle(label, () -> {
            LiveRuns.stop(id);
            return true;
        });
        RequestProcessor.getDefault().post(() -> {
            // Asked for a template of ours too (3.17.0). Its yes was stored when it was made, so
            // there is no question about the folder itself. What the wizard did not write is what
            // lies ABOVE it: a project made inside somebody's clone is part of that repository,
            // and its tools read the repository's settings.
            if (!WorkspaceTrust.requestTrust(dir)) {
                return; // the question says why; the project itself is there
            }
            if (!ToolLocator.isThere(pm)) {
                say(dir, tab, done, pm, End.NO_TOOL, -1, null);
                return;
            }
            status(Bundle.DependencyInstall_running(pm));
            progress.start();
            AtomicReference<String> silence = new AtomicReference<>();
            CommandExecutor.Handle run = CommandExecutor.run(tab, dir, Map.of(), List.of(pm, "install"), line -> {
                String said = nobodyAnswers(line);
                if (said != null) {
                    silence.compareAndSet(null, said);
                }
            }, code -> {
                progress.finish();
                LiveRuns.remove(id);
                End end = end(code, LiveRuns.wasStoppedByUser(id), silence.get());
                if (end == End.DONE) {
                    done.run();
                }
                say(dir, tab, done, pm, end, code, silence.get());
            });
            LiveRuns.add(new LiveRuns.Run(id, label, run::kill));
        });
    }

    /** The word by which a line says that nobody answered, or null. */
    static String nobodyAnswers(String line) {
        Matcher said = NOBODY_ANSWERS.matcher(line);
        return said.find() ? said.group(1) : null;
    }

    static End end(int code, boolean stopped, String nobodyAnswered) {
        if (stopped) {
            return End.STOPPED; // the person ended it, so nothing went wrong
        }
        return code == 0 ? End.DONE : nobodyAnswered != null ? End.NO_NETWORK : End.FAILED;
    }

    private static void say(File dir, String tab, Runnable done, String pm, End end, int code, String silence) {
        switch (end) {
            case STOPPED -> status(Bundle.DependencyInstall_stopped(pm));
            case NO_TOOL -> status(Bundle.DependencyInstall_noToolStatus(ToolLine.named(pm)));
            case NO_NETWORK -> status(Bundle.DependencyInstall_noNetworkStatus(pm));
            case FAILED -> status(Bundle.DependencyInstall_failedStatus(pm, String.valueOf(code)));
            case DONE -> { } // the caller says what comes next
        }
        if (end == End.DONE || end == End.STOPPED) {
            return;
        }
        String hint = InstallHints.of(pm);
        NotifyDescriptor said = new NotifyDescriptor(PlainDialogs.plain(words(end, pm, code, silence, tab), Bundle.DependencyInstall_title()),
                Bundle.DependencyInstall_title(), NotifyDescriptor.DEFAULT_OPTION, NotifyDescriptor.WARNING_MESSAGE, null, null);
        String again = Bundle.DependencyInstall_tryAgain();
        String copy = Bundle.DependencyInstall_copy();
        String close = Bundle.DependencyInstall_close();
        boolean command = end == End.NO_TOOL && !hint.startsWith("see ");
        said.setOptions(command ? new Object[]{again, copy, close} : new Object[]{again, close});
        said.setValue(again);
        RequestProcessor.getDefault().post(() -> {
            // notify() waits off the event thread and shows on it; nothing of the folder is asked again
            Object answer = DialogDisplayer.getDefault().notify(said);
            if (copy.equals(answer)) {
                Toolkit.getDefaultToolkit().getSystemClipboard().setContents(new StringSelection(hint), null);
                say(dir, tab, done, pm, end, code, silence); // the person goes and runs it, and then presses Try Again
            } else if (again.equals(answer)) {
                ToolLocator.forgetMisses();
                start(dir, tab, done);
            }
        });
    }

    /** What the dialog says: three endings, three sentences. */
    static String words(End end, String pm, int code, String silence, String tab) {
        return switch (end) {
            case NO_TOOL -> Bundle.DependencyInstall_noTool(ToolLine.named(pm), InstallHints.of(pm));
            case NO_NETWORK -> Bundle.DependencyInstall_noNetwork(pm, silence);
            default -> Bundle.DependencyInstall_failed(pm, String.valueOf(code), tab);
        };
    }

    private static void status(String text) {
        StatusDisplayer.getDefault().setStatusText(PlainStatus.text(text));
    }
}
