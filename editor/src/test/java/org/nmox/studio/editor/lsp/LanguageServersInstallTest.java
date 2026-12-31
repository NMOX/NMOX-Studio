package org.nmox.studio.editor.lsp;

import static org.assertj.core.api.Assertions.assertThat;

import java.awt.Component;
import java.awt.Container;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import javax.swing.JButton;
import javax.swing.JLabel;
import javax.swing.SwingUtilities;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.nmox.studio.editor.lsp.LanguageServerCatalog.Server;
import org.nmox.studio.editor.lsp.LanguageServerInstaller.Listener;
import org.nmox.studio.editor.lsp.LanguageServerInstaller.Result;
import org.nmox.studio.rack.engine.CommandExecutor;
import org.openide.util.NbBundle;

/**
 * Install All and the Install buttons of Tools &#9656; Language Servers&hellip;: one
 * install at a time, each counted once, and a cancelled one has no say any
 * more. Each install here is one that the test ends when it likes.
 */
class LanguageServersInstallTest {

    /** One install that was started: the test says how it ends. */
    private static final class Install implements CommandExecutor.Handle {

        final Server server;
        final Listener listener;
        boolean killed;

        Install(Server server, Listener listener) {
            this.server = server;
            this.listener = listener;
        }

        /** As the installer does it: told on a thread of the process, not the event thread. */
        void ends(Result result) throws Exception {
            listener.onFinished(server, result, result == Result.INSTALLED ? 0 : 1);
            SwingUtilities.invokeAndWait(() -> { });
        }

        @Override
        public void kill() {
            killed = true;
        }

        @Override
        public void killAndWait(long graceMillis) {
            killed = true;
        }

        @Override
        public boolean isAlive() {
            return !killed;
        }
    }

    private final List<Install> started = new ArrayList<>();
    private final Set<String> here = new HashSet<>();
    private final List<String> opened = new ArrayList<>();
    private LanguageServersPanel panel;
    private List<Server> missing;

    @BeforeEach
    void allButTwoAreHere() throws Exception {
        missing = LanguageServerCatalog.all().stream().filter(Server::autoInstallable).limit(2).toList();
        LanguageServerCatalog.all().forEach(s -> here.add(s.binary()));
        missing.forEach(s -> here.remove(s.binary()));
        SwingUtilities.invokeAndWait(() -> panel = new LanguageServersPanel(new LanguageServersPanel.Machine() {
            @Override
            public boolean has(String binary) {
                return here.contains(binary);
            }

            @Override
            public CommandExecutor.Handle install(Server server, Listener listener) {
                Install one = new Install(server, listener);
                started.add(one);
                return one;
            }

            @Override
            public void start(String arrived) {
                opened.add(arrived);
            }
        }));
    }

    private static String words(String key, Object... with) {
        return NbBundle.getMessage(LanguageServersPanel.class, "LanguageServersPanel_" + key, with);
    }

    private static <T extends Component> List<T> all(Container in, Class<T> type, List<T> out) {
        for (Component c : in.getComponents()) {
            if (type.isInstance(c)) {
                out.add(type.cast(c));
            }
            if (c instanceof Container more) {
                all(more, type, out);
            }
        }
        return out;
    }

    private JButton button(Container in, String text) {
        return all(in, JButton.class, new ArrayList<>()).stream().filter(b -> text.equals(b.getText())).findFirst()
                .orElseThrow(() -> new AssertionError("no button " + text));
    }

    private void press(String key) throws Exception {
        SwingUtilities.invokeAndWait(() -> button(panel, words(key)).doClick(0));
    }

    private boolean says(String text) {
        return all(panel, JLabel.class, new ArrayList<>()).stream().anyMatch(l -> text.equals(l.getText()));
    }

    /** The row of a server, by the program its label names. */
    private Container row(Server server) {
        for (JLabel label : all(panel, JLabel.class, new ArrayList<>())) {
            if (label.getText().contains("<code>" + server.binary() + "</code>")) {
                Container at = label.getParent();
                while (!at.getClass().getSimpleName().equals("Row")) {
                    at = at.getParent();
                }
                return at;
            }
        }
        throw new AssertionError(server.binary());
    }

    @Test
    @DisplayName("Install All starts the missing ones one after another, one that fails does not end it, and what arrived is started once at the end")
    void oneAfterAnother() throws Exception {
        press("installAll");
        press("installAll"); // pressed again while it runs
        assertThat(started).extracting(i -> i.server).containsExactly(missing.get(0));

        started.get(0).ends(Result.FAILED);
        assertThat(started).extracting(i -> i.server).containsExactlyElementsOf(missing);
        assertThat(opened).as("not in the middle of the round").isEmpty();
        here.add(missing.get(1).binary());
        started.get(1).ends(Result.INSTALLED);

        assertThat(says(words("done"))).isTrue();
        assertThat(opened).containsExactly(missing.get(1).binary());
        assertThat(button(row(missing.get(0)), words("install")).isEnabled()).as("the failed one can be tried again").isTrue();
        assertThat(button(row(missing.get(1)), words("installedButton")).isEnabled()).isFalse();
    }

    @Test
    @DisplayName("with everything here, Install All says so and starts nothing")
    void nothingMissing() throws Exception {
        missing.forEach(s -> here.add(s.binary()));
        press("installAll");
        assertThat(started).isEmpty();
        assertThat(says(words("allInstalled"))).isTrue();
    }

    @Test
    @DisplayName("Cancel ends the round, and the end of the install it stopped does not say \u201cdone\u201d over it")
    void cancelled() throws Exception {
        press("installAll");
        press("cancel");
        assertThat(started.get(0).killed).isTrue();
        started.get(0).ends(Result.FAILED); // what a killed process comes to
        assertThat(started).as("the rest of the round").hasSize(1);
        assertThat(says(words("cancelled"))).isTrue();
        assertThat(button(row(missing.get(0)), words("install")).isEnabled()).isTrue();
    }

    @Test
    @DisplayName("a server that was here before the cancel reached it is started; during a new install, with that one's")
    void arrivedAsItWasCancelled() throws Exception {
        press("installAll");
        press("cancel");
        started.get(0).ends(Result.INSTALLED);
        assertThat(opened).containsExactly(missing.get(0).binary());

        press("installAll");
        press("cancel");
        SwingUtilities.invokeAndWait(() -> button(row(missing.get(1)), words("install")).doClick(0));
        started.get(1).ends(Result.INSTALLED);
        assertThat(opened).as("not in the middle of the next one").hasSize(1);
        started.get(2).ends(Result.FAILED);
        assertThat(opened).hasSize(2);
    }

    @Test
    @DisplayName("an install begun after a cancel is the one that Cancel stops, though the first one ends only then")
    void theLateEndOfTheFirst() throws Exception {
        press("installAll");
        press("cancel");
        SwingUtilities.invokeAndWait(() -> button(row(missing.get(1)), words("install")).doClick(0));
        assertThat(started).hasSize(2);
        started.get(0).ends(Result.FAILED);

        SwingUtilities.invokeAndWait(() -> button(row(missing.get(0)), words("install")).doClick(0));
        assertThat(started).as("one at a time").hasSize(2);
        press("cancel");
        assertThat(started.get(1).killed).isTrue();
    }

    @Test
    @DisplayName("no package manager and no project are told as what they are")
    void whatIsNeededFirst() throws Exception {
        Server one = missing.get(0);
        SwingUtilities.invokeAndWait(() -> button(row(one), words("install")).doClick(0));
        started.get(0).ends(Result.NEEDS_PROJECT);
        assertThat(says(words("needsProject", one.language()))).isTrue();
        SwingUtilities.invokeAndWait(() -> button(row(one), words("install")).doClick(0));
        started.get(1).ends(Result.NEEDS_TOOLCHAIN);
        assertThat(says(words("installToolchainFirst", one.installer(), one.language()))).isTrue();
        assertThat(button(row(one), words("installerNotFound", one.installer())).isEnabled()).isFalse();
    }
}
