package org.nmox.studio.tools.npm;

import java.io.File;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import javax.swing.SwingUtilities;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.assertj.core.api.Assertions.assertThat;

/** A script starts in the project whose row was pressed, whatever the window shows one event later (3.24.13). */
class NpmExplorerRunsWherePressedTest {

    @TempDir Path tmp;

    private static void set(Object target, String name, Object value) {
        try {
            Field f = NpmExplorerTopComponent.class.getDeclaredField(name);
            f.setAccessible(true);
            f.set(target, value);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }

    @Test
    @DisplayName("the window turns to another project in the event after the press: the script still starts in the first")
    void theFolderOfThePress() throws Exception {
        File shop = tmp.resolve("shop").toFile();
        File blog = tmp.resolve("blog").toFile();
        List<File> started = new CopyOnWriteArrayList<>();
        SwingUtilities.invokeAndWait(() -> {
            NpmExplorerTopComponent window = new NpmExplorerTopComponent();
            set(window, "npmService", new NpmService() {
                @Override
                public void runCommand(File folder, String command) {
                    started.add(folder);
                }
            });
            set(window, "currentProjectDir", shop);
            try {
                Method run = NpmExplorerTopComponent.class.getDeclaredMethod("runNpmCommand", String.class);
                run.setAccessible(true);
                run.invoke(window, "run dev");
            } catch (ReflectiveOperationException e) {
                throw new IllegalStateException(e);
            }
            set(window, "currentProjectDir", blog);
        });
        SwingUtilities.invokeAndWait(() -> { });

        assertThat(started).extracting(File::getName).containsExactly("shop");
    }
}
