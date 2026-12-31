package org.nmox.studio.editor.sass;

import java.awt.event.ActionEvent;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import javax.swing.SwingUtilities;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.openide.filesystems.FileObject;
import org.openide.filesystems.FileUtil;
import org.openide.loaders.DataObject;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Compile to CSS: once asked for, a file is compiled again at each save, once
 * per save however often it was asked for, and no longer when it is gone.
 */
class SassCompileActionTest {

    @TempDir
    Path tmp;

    /** What was compiled, in order. */
    private final List<String> compiled = Collections.synchronizedList(new ArrayList<>());
    private volatile SassCompiler.Exec answer = new SassCompiler.Exec(0, "");
    private final SassCompiler compiler = new SassCompiler((argv, where) -> {
        compiled.add(Path.of(argv.get(2)).getFileName().toString());
        return answer;
    }, startDir -> "/opt/sass/bin/sass");
    private FileObject folder;
    /** What the status line was last given. */
    private static volatile String last;
    private final java.util.function.Consumer<String> line = SassCompileAction.says;

    @BeforeEach
    void listen() {
        last = "";
        SassCompileAction.says = message -> last = message;
    }

    @AfterEach
    void restore() {
        SassCompileAction.says = line;
    }

    @BeforeEach
    void folder() throws Exception {
        folder = FileUtil.toFileObject(tmp.toRealPath().toFile());
    }

    private FileObject file(String name) throws Exception {
        Files.writeString(tmp.resolve(name), "a { b: c }");
        folder.refresh();
        return folder.getFileObject(name);
    }

    /** Returns when what was asked for has been done and said. */
    private static String said() throws Exception {
        SassCompileAction.RP.post(() -> { }).waitFinished();
        SwingUtilities.invokeAndWait(() -> { });
        return last;
    }

    private String choose(FileObject file) throws Exception {
        SassCompileAction action = new SassCompileAction(DataObject.find(file), compiler);
        SwingUtilities.invokeAndWait(() -> action.actionPerformed(new ActionEvent(this, 0, "")));
        return said();
    }

    private static String save(FileObject file) throws Exception {
        try (OutputStream out = file.getOutputStream()) {
            out.write("a { b: d }".getBytes(StandardCharsets.UTF_8));
        }
        return said();
    }

    @Test
    @DisplayName("asked for twice, a save still compiles once; a save after a mistake says the mistake, and the next one compiles again")
    void onEachSaveOnce() throws Exception {
        FileObject file = file("style.scss");
        assertThat(choose(file)).isEqualTo(Bundle.SassCompileAction_compiledArmed("style.css"));
        assertThat(choose(file)).as("already so").isEqualTo(Bundle.SassCompileAction_compiled("style.css"));
        compiled.clear();

        assertThat(save(file)).isEqualTo(Bundle.SassCompileAction_compiled("style.css"));
        assertThat(compiled).containsExactly("style.scss");
        answer = new SassCompiler.Exec(65, "Error: expected \"}\".");
        assertThat(save(file)).isEqualTo(Bundle.SassCompileAction_failed("Error: expected \"}\"."));
        answer = new SassCompiler.Exec(0, "");
        assertThat(save(file)).isEqualTo(Bundle.SassCompileAction_compiled("style.css"));
        file.delete();
    }

    @Test
    @DisplayName("a file that is deleted and made again under its name is asked for anew")
    void deleted() throws Exception {
        FileObject file = file("gone.scss");
        choose(file);
        file.delete();
        compiled.clear();
        FileObject again = file("gone.scss");
        save(again);
        assertThat(compiled).as("nobody asked for this one").isEmpty();
        assertThat(choose(again)).isEqualTo(Bundle.SassCompileAction_compiledArmed("gone.css"));
        again.delete();
    }

    @Test
    @DisplayName("a partial is told by the name it is imported under, and is not compiled at its saves either")
    void partial() throws Exception {
        FileObject file = file("_colors.scss");
        assertThat(choose(file)).isEqualTo(Bundle.SassCompileAction_partial("colors.scss"));
        save(file);
        assertThat(compiled).isEmpty();
    }

    @Test
    @DisplayName("with no sass anywhere, that is said, and the file is not promised to be compiled on save")
    void noSass() throws Exception {
        FileObject file = file("alone.scss");
        SassCompileAction action = new SassCompileAction(DataObject.find(file), new SassCompiler((argv, where) -> answer,
                startDir -> null));
        SwingUtilities.invokeAndWait(() -> action.actionPerformed(new ActionEvent(this, 0, "")));
        assertThat(said()).isEqualTo(Bundle.SassCompileAction_noSass());
        assertThat(choose(file)).as("the first that compiled").isEqualTo(Bundle.SassCompileAction_compiledArmed("alone.css"));
        file.delete();
    }
}
