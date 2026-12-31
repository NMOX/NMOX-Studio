package org.nmox.studio.tools.npm;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.netbeans.spi.project.ActionProvider;
import org.netbeans.spi.project.ProjectState;
import org.nmox.studio.rack.devices.ProjectInspector.ProjectKind;
import org.openide.filesystems.FileUtil;
import org.openide.util.Lookup;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Run in a Python and in a PHP project (ledger 160). It was grey in a
 * project the wizard had just made, and nothing said why, while IGNITION on
 * the rack ran both. Run starts what IGNITION starts, by the rack's own
 * table, and where there is nothing to start it says so when pressed.
 */
class RunAsTheRackDoesTest {

    private static final ProjectState NO_OP_STATE = new ProjectState() {
        @Override public void markModified() { }
        @Override public void notifyDeleted() { }
    };

    @TempDir
    Path dir;

    private WebProjectActionProvider provider() {
        return new WebProjectActionProvider(new WebProject(FileUtil.toFileObject(dir.toFile()), NO_OP_STATE));
    }

    private boolean runCanBePressed() {
        return provider().isActionEnabled(ActionProvider.COMMAND_RUN, Lookup.EMPTY);
    }

    private List<String> run(ProjectKind kind) {
        return WebProjectCommands.commandFor(dir.toFile(), kind, ActionProvider.COMMAND_RUN);
    }

    private void file(String name) throws Exception {
        Path f = dir.resolve(name);
        Files.createDirectories(f.getParent());
        Files.writeString(f, "");
    }

    /** What pressing Run says instead of starting anything. */
    private List<String> pressed() {
        List<String> said = new ArrayList<>();
        java.util.function.Consumer<String> prior = WebProjectActionProvider.noRunScriptStatus;
        WebProjectActionProvider.noRunScriptStatus = said::add;
        try {
            provider().invokeAction(ActionProvider.COMMAND_RUN, Lookup.EMPTY);
        } finally {
            WebProjectActionProvider.noRunScriptStatus = prior;
        }
        return said;
    }

    @Test
    @DisplayName("the Python starter's Run is main.py, and app.py or src/main.py where there is no main.py")
    void python() throws Exception {
        file("pyproject.toml");
        file("src/main.py");
        assertThat(runCanBePressed()).isTrue();
        assertThat(run(ProjectKind.PYTHON)).containsExactly("python3", "-u", "src/main.py");
        file("app.py");
        assertThat(run(ProjectKind.PYTHON)).containsExactly("python3", "-u", "app.py");
        file("main.py");
        assertThat(run(ProjectKind.PYTHON)).containsExactly("python3", "-u", "main.py");
    }

    @Test
    @DisplayName("the PHP starter's Run serves public/, and a folder with an index.php serves itself")
    void php() throws Exception {
        file("composer.json");
        file("index.php");
        assertThat(runCanBePressed()).isTrue();
        assertThat(run(ProjectKind.PHP)).hasSize(3).startsWith("php", "-S").last().asString().matches("127\\.0\\.0\\.1:\\d+");
        file("public/index.php");
        assertThat(run(ProjectKind.PHP)).hasSize(5).startsWith("php", "-S").endsWith("-t", "public");
    }

    @Test
    @DisplayName("a Python project with none of the three files keeps Run, and the press names them")
    void pythonWithNothingToRun() throws Exception {
        file("pyproject.toml");
        file("tool/cli.py");
        assertThat(runCanBePressed()).isTrue();
        assertThat(pressed()).singleElement().asString().contains("main.py", "app.py", "src/main.py");
    }

    @Test
    @DisplayName("a PHP library, with no page to serve, keeps Run, and the press says what Run looks for")
    void phpWithNothingToServe() throws Exception {
        file("composer.json");
        file("src/Library.php");
        assertThat(runCanBePressed()).isTrue();
        assertThat(pressed()).singleElement().asString().contains("public", "index.php");
    }

    @Test
    @DisplayName("PHP's own banner lights the serving chip with the address it names, and nothing after it")
    void phpAnnounces() {
        assertThat(WebProjectActionProvider.servingUrlFor(
                "[Wed Dec 30 18:00:00 2026] PHP 8.4.1 Development Server (http://127.0.0.1:8002) started"))
                .isEqualTo("http://127.0.0.1:8002/");
    }
}
