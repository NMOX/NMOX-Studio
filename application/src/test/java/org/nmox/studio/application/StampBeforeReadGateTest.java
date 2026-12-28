package org.nmox.studio.application;

import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Every window that keeps a project file notes which version of it was read,
 * and notes it BEFORE the read. Noted after, a {@code git pull} that landed
 * during the load counted as read: the watcher saw nothing new, and the next
 * save wrote the old workspace over the pulled one. Five of the seven
 * windows noted it after until 3.24.1.
 *
 * <p>What the note is used for is tested through three of the windows
 * ({@code pulledDuringTheLoad} in their own modules). The order of the two
 * lines runs on another thread, so it is read here.
 */
class StampBeforeReadGateTest {

    @ParameterizedTest(name = "{0}")
    @CsvSource({
        "apiclient/src/main/java/org/nmox/studio/apiclient/ui/ApiClientTopComponent.java, Stamp.of(, WorkspaceIO.loadGuarded(",
        "dbstudio/src/main/java/org/nmox/studio/dbstudio/ui/DbStudioTopComponent.java, Stamp.of(, DbWorkspaceIO.loadWorkspaceGuarded(",
        "web3/src/main/java/org/nmox/studio/web3/ui/Web3StudioTopComponent.java, Stamp.of(, Web3WorkspaceIO.loadGuarded(",
        "infra/src/main/java/org/nmox/studio/infra/InfraDesignerTopComponent.java, Stamp.of(, GraphIO.loadGuarded(",
        "ui/src/main/java/org/nmox/studio/ui/tasks/TasksTopComponent.java, Stamp.of(, TasksIO.load(",
        "rack/src/main/java/org/nmox/studio/rack/blockstudio/BlockStudioTopComponent.java, wsFile.lastModified(), BlockIO.loadForStudio(",
        "rack/src/main/java/org/nmox/studio/rack/RackTopComponent.java, stampBeforeRead(, RackIO.readDocument(file)"
    })
    @DisplayName("the version is noted before the file is read, in the method that reads it")
    void before(String window, String note, String read) throws Exception {
        String code = GateSources.stripComments(Files.readString(Path.of("..").resolve(window)));
        int at = code.indexOf(read);
        assertThat(at).as("%s still loads with %s", window, read).isPositive();
        assertThat(code.indexOf(read, at + 1)).as("%s loads in one place", window).isNegative();
        int method = Math.max(code.lastIndexOf("\n    private ", at), code.lastIndexOf("\n    void ", at));
        assertThat(code.lastIndexOf(note, at))
                .as("%s: take the file's stamp before %s and hand it over, or a pull during the load is written over",
                        window, read)
                .isGreaterThan(method);
        int end = code.indexOf("\n    }", at);
        assertThat(code.substring(at, end)).as("%s: and not again after the read", window)
                .doesNotContain("Stamp.of(").doesNotContain("noteSync(new File");
    }
}
