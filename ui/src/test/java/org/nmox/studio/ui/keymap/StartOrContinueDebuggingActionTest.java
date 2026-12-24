package org.nmox.studio.ui.keymap;

import java.awt.event.ActionEvent;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import java.util.function.Supplier;
import javax.swing.AbstractAction;
import javax.swing.Action;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.nmox.studio.core.spi.LaunchConfigurations;
import org.nmox.studio.ui.keymap.StartOrContinueDebuggingAction.Fallback;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * One press of F5, with the debugger, the launch file, the project and the
 * status line as seams: what is started, in which order of preference, and
 * what is said when nothing can be.
 */
class StartOrContinueDebuggingActionTest {

    /** A platform action that records its presses. */
    private final class Fake extends AbstractAction {
        private final String name;

        Fake(String name, boolean enabled) {
            this.name = name;
            setEnabled(enabled);
        }

        @Override
        public void actionPerformed(ActionEvent e) {
            did.add(name);
        }
    }

    private final List<String> did = new ArrayList<>();
    private final List<String> said = new ArrayList<>();
    private final Map<String, Action> platform = new HashMap<>();
    /** What the launch file offers: true shows the list, false runs the caller's own meaning. */
    private boolean launchFileOffers;
    private boolean readerPresent = true;
    private File project = new File("storefront").getAbsoluteFile();

    private Supplier<Action> realContinue;
    private Supplier<Action> realFinish;
    private Supplier<Action> realDebugProject;
    private Supplier<LaunchConfigurations> realConfigurations;
    private Supplier<File> realAimed;
    private Consumer<String> realStatus;

    @BeforeEach
    void seams() {
        realContinue = StartOrContinueDebuggingAction.continueAction;
        realFinish = StartOrContinueDebuggingAction.finishAction;
        realDebugProject = StartOrContinueDebuggingAction.debugProjectAction;
        realConfigurations = StartOrContinueDebuggingAction.configurations;
        realAimed = StartOrContinueDebuggingAction.aimed;
        realStatus = StartOrContinueDebuggingAction.status;
        StartOrContinueDebuggingAction.continueAction = () -> platform.get("Continue");
        StartOrContinueDebuggingAction.finishAction = () -> platform.get("Finish");
        StartOrContinueDebuggingAction.debugProjectAction = () -> platform.get("Debug Project");
        StartOrContinueDebuggingAction.configurations = () -> readerPresent ? otherwise -> {
            if (launchFileOffers) {
                did.add("the list of configurations");
            } else {
                otherwise.run();
            }
        } : null;
        StartOrContinueDebuggingAction.aimed = () -> project;
        StartOrContinueDebuggingAction.status = said::add;
        debugger(false, false, true);
    }

    @AfterEach
    void theRealOnes() {
        StartOrContinueDebuggingAction.continueAction = realContinue;
        StartOrContinueDebuggingAction.finishAction = realFinish;
        StartOrContinueDebuggingAction.debugProjectAction = realDebugProject;
        StartOrContinueDebuggingAction.configurations = realConfigurations;
        StartOrContinueDebuggingAction.aimed = realAimed;
        StartOrContinueDebuggingAction.status = realStatus;
    }

    private void debugger(boolean paused, boolean alive, boolean canDebugProject) {
        platform.put("Continue", new Fake("Continue", paused));
        platform.put("Finish", new Fake("Finish", alive));
        platform.put("Debug Project", new Fake("Debug Project", canDebugProject));
    }

    private void press() {
        new StartOrContinueDebuggingAction().actionPerformed(new ActionEvent(this, ActionEvent.ACTION_PERFORMED, "F5"));
    }

    @Test
    @DisplayName("a paused session continues through the platform's own Continue, whatever the project's launch file offers")
    void pausedContinues() {
        debugger(true, true, true);
        launchFileOffers = true;
        press();
        assertThat(did).containsExactly("Continue");
        assertThat(said).isEmpty();
    }

    @Test
    @DisplayName("a running session is left alone and the status line says why; nothing is started beside it")
    void runningIsLeftAlone() {
        debugger(false, true, true);
        launchFileOffers = true;
        press();
        assertThat(did).isEmpty();
        assertThat(said).containsExactly(Bundle.StartOrContinueDebugging_running());
    }

    @Test
    @DisplayName("with no session, a project whose launch.json has configurations is offered those, not Debug Project")
    void theLaunchFileComesFirst() {
        launchFileOffers = true;
        press();
        assertThat(did).containsExactly("the list of configurations");
        assertThat(said).isEmpty();
    }

    @Test
    @DisplayName("with no launch configuration, Debug Project starts; and it starts when the launch-file reader is absent")
    void debugProjectIsTheFallback() {
        press();
        assertThat(did).containsExactly("Debug Project");
        did.clear();
        readerPresent = false;
        press();
        assertThat(did).containsExactly("Debug Project");
        assertThat(said).isEmpty();
    }

    @Test
    @DisplayName("a project with nothing to start is told what is missing, and is NOT told to open a project")
    void anOpenProjectIsNotToldToOpenOne() {
        debugger(false, false, false);
        press();
        assertThat(did).isEmpty();
        assertThat(said).containsExactly(Bundle.StartOrContinueDebugging_noEntry());
        assertThat(said.get(0)).contains(".vscode/launch.json").contains("Debug File").doesNotContain("open a project");

        said.clear();
        project = null;
        press();
        assertThat(said).as("with no project open, that is what is said").containsExactly(
                Bundle.StartOrContinueDebugging_nothing());
    }

    @Test
    @DisplayName("the fallback: Debug Project where it can start, else which of the two is missing")
    void fallback() {
        assertThat(StartOrContinueDebuggingAction.fallback(true, true)).isEqualTo(Fallback.DEBUG_PROJECT);
        assertThat(StartOrContinueDebuggingAction.fallback(true, false)).isEqualTo(Fallback.DEBUG_PROJECT);
        assertThat(StartOrContinueDebuggingAction.fallback(false, true)).isEqualTo(Fallback.NO_ENTRY);
        assertThat(StartOrContinueDebuggingAction.fallback(false, false)).isEqualTo(Fallback.NO_PROJECT);
    }

    @Test
    @DisplayName("a platform action that is not there is a disabled one: the press says so instead of failing")
    void aMissingPlatformActionIsNotACrash() {
        platform.clear();
        press();
        assertThat(did).isEmpty();
        assertThat(said).containsExactly(Bundle.StartOrContinueDebugging_noEntry());
    }

    @Test
    @DisplayName("the layer: F5 is this action in Shortcuts, and the default profile's own F5 is masked so it is heard")
    void theLayerBindsF5() throws Exception {
        String layer = Files.readString(Path.of("src/main/resources/org/nmox/studio/ui/layer.xml"), StandardCharsets.UTF_8)
                .replace("\r\n", "\n");
        String shortcuts = layer.substring(layer.indexOf("<folder name=\"Shortcuts\">"),
                layer.indexOf("<folder name=\"Keymaps\">"));
        assertThat(shortcuts).contains("<file name=\"F5.shadow\">\n            <attr name=\"originalFile\" stringvalue=\""
                + "Actions/Debug/org-nmox-studio-ui-keymap-StartOrContinueDebuggingAction.instance\"/>");
        int netbeans = layer.indexOf("<folder name=\"NetBeans\">", layer.indexOf("<folder name=\"Keymaps\">"));
        String profile = layer.substring(netbeans, layer.indexOf("vscode-keymap:global BEGIN", netbeans));
        assertThat(profile).contains("<file name=\"F5.shadow_hidden\"/>");
    }
}
