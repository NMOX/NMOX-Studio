package org.nmox.studio.ui.keymap;

import java.awt.event.ActionEvent;
import java.awt.event.ActionListener;
import java.io.File;
import java.util.function.Consumer;
import java.util.function.Supplier;
import javax.swing.Action;
import org.nmox.studio.core.spi.LaunchConfigurations;
import org.nmox.studio.core.spi.ProjectAim;
import org.nmox.studio.core.util.PlainStatus;
import org.openide.awt.ActionID;
import org.openide.awt.ActionRegistration;
import org.openide.awt.Actions;
import org.openide.awt.StatusDisplayer;
import org.openide.util.NbBundle.Messages;

/**
 * F5 as VS Code means it: <i>Start Debugging</i> when nothing is being
 * debugged, <i>Continue</i> when the program is paused.
 *
 * <p>The platform has the two halves as two actions on two chords (Continue
 * on F5, Debug Project on Ctrl+F5), and one key has to be both. Which half
 * applies is asked of the platform's own actions, so this module needs no
 * debugger API: <i>Continue</i> is enabled exactly while a session is
 * paused, and <i>Finish Debugger Session</i> exactly while a session exists
 * ({@code DebuggerAction} follows the current engine's {@code
 * ActionsManager}). A program that is running and not paused has nothing to
 * continue and nothing to start; VS Code's F5 does nothing there, and here
 * the status line says why.
 *
 * <p><b>What Start starts.</b> A project that carries a {@code
 * .vscode/launch.json} has said what debugging it means, so its
 * configurations are offered first, in the list Debug ▸ Start Debugging…
 * shows ({@link LaunchConfigurations}). A project without one starts the
 * way Quick Search's <i>Debug: Start Debugging</i> does, Debug Project.
 * Until the launch file was asked, F5 went straight to Debug Project,
 * which debugs the manifest's main file: a project whose program is a dev
 * server ({@code vite}, {@code nest start}) has no such file, the action
 * is disabled, and the key said "open a project first" with the project
 * open. The two refusals are two sentences now.
 *
 * <p>Bound to F5 in the default profile and in the VS Code profile ({@code
 * scripts/vscode-keymap/chords.txt}). In the default profile the platform's
 * own F5 was Continue alone, which did nothing until a session was paused;
 * it is masked in the layer and this action continues in its place. The
 * Eclipse, Emacs, IntelliJ and NetBeans 5.5 profiles keep their own F5.
 */
@ActionID(category = "Debug", id = "org.nmox.studio.ui.keymap.StartOrContinueDebuggingAction")
@ActionRegistration(displayName = "#CTL_StartOrContinueDebuggingAction", lazy = true)
@Messages({
    "CTL_StartOrContinueDebuggingAction=Start Debugging or Continue",
    "StartOrContinueDebugging_running=The program is running. It can be continued once it has paused at a breakpoint.",
    "StartOrContinueDebugging_nothing=Nothing to debug: open a project first, then start debugging.",
    "StartOrContinueDebugging_noEntry=Nothing to start: this project has no .vscode/launch.json with a configuration in it"
            + " and no main file to debug. Debug File debugs the file in the editor."
})
public final class StartOrContinueDebuggingAction implements ActionListener {

    private static final String CONTINUE = "org.netbeans.modules.debugger.ui.actions.ContinueAction";
    private static final String FINISH = "org.netbeans.modules.debugger.ui.actions.KillAction";
    private static final String DEBUG_PROJECT = "org.netbeans.modules.debugger.ui.actions.DebugMainProjectAction";

    enum Step { CONTINUE, RUNNING, START }

    /** What Start does for a project whose launch file offers nothing. */
    enum Fallback { DEBUG_PROJECT, NO_ENTRY, NO_PROJECT }

    /**
     * What one press does, from what the platform's actions say: continue a
     * paused session; else leave a running one alone; else start.
     */
    static Step decide(boolean canContinue, boolean sessionAlive) {
        if (canContinue) {
            return Step.CONTINUE;
        }
        return sessionAlive ? Step.RUNNING : Step.START;
    }

    /**
     * Start, with no launch configuration to offer: Debug Project where
     * the platform can start one; else which of the two things is missing,
     * a project or something in it to start.
     */
    static Fallback fallback(boolean canDebugProject, boolean projectOpen) {
        if (canDebugProject) {
            return Fallback.DEBUG_PROJECT;
        }
        return projectOpen ? Fallback.NO_ENTRY : Fallback.NO_PROJECT;
    }

    /**
     * Seams, so a press is a test with no debugger, no project and no
     * status line. The three platform actions are asked for by name, each
     * name written where {@code ActionIdsResolveTest} reads it: one the
     * platform renamed would answer null, which here is "disabled", and
     * the key would say there is nothing to debug.
     */
    static Supplier<Action> continueAction = () -> Actions.forID("Debug", CONTINUE);
    static Supplier<Action> finishAction = () -> Actions.forID("Debug", FINISH);
    static Supplier<Action> debugProjectAction = () -> Actions.forID("Debug", DEBUG_PROJECT);
    static Supplier<LaunchConfigurations> configurations = LaunchConfigurations::find;
    static Supplier<File> aimed = StartOrContinueDebuggingAction::aimedProject;
    static Consumer<String> status = text -> StatusDisplayer.getDefault().setStatusText(PlainStatus.text(text));

    private static File aimedProject() {
        ProjectAim aim = ProjectAim.find();
        return aim == null ? null : aim.projectDir();
    }

    @Override
    public void actionPerformed(ActionEvent e) {
        Action resume = continueAction.get();
        switch (decide(enabled(resume), enabled(finishAction.get()))) {
            case CONTINUE -> resume.actionPerformed(e);
            case RUNNING -> status.accept(Bundle.StartOrContinueDebugging_running());
            case START -> {
                LaunchConfigurations launch = configurations.get();
                if (launch == null) {
                    startProject(e);
                } else {
                    launch.offerOr(() -> startProject(e));
                }
            }
        }
    }

    /** The project has no launch configuration: Debug Project, or the sentence that says what is missing. */
    private static void startProject(ActionEvent e) {
        Action start = debugProjectAction.get();
        switch (fallback(enabled(start), aimed.get() != null)) {
            case DEBUG_PROJECT -> start.actionPerformed(e);
            case NO_ENTRY -> status.accept(Bundle.StartOrContinueDebugging_noEntry());
            case NO_PROJECT -> status.accept(Bundle.StartOrContinueDebugging_nothing());
        }
    }

    private static boolean enabled(Action action) {
        return action != null && action.isEnabled();
    }
}
