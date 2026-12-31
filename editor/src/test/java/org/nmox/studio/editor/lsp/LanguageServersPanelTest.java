package org.nmox.studio.editor.lsp;

import static org.assertj.core.api.Assertions.assertThat;

import java.awt.Component;
import java.awt.Container;
import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;
import javax.swing.JLabel;
import javax.swing.SwingUtilities;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** The TypeScript row of Tools ▸ Language Servers… names what serves the files (ledger 139). */
class LanguageServersPanelTest {

    private static final String SERVER = LanguageServers.TYPESCRIPT_BINARY;

    @TempDir
    Path tmp;

    private final Supplier<File> realBundled = TsNative.bundled;
    private final Supplier<File> realTsc = LanguageServers.tscOnPath;

    @AfterEach
    void restore() {
        TsNative.bundled = realBundled;
        LanguageServers.tscOnPath = realTsc;
    }

    @Test
    @DisplayName("the person's own TypeScript 7 serves, in a copy that carries none: the row says so and marks nothing missing")
    void own() throws Exception {
        TsNative.bundled = () -> null;
        File tsc = typescript("own", "7.0.2");
        LanguageServers.tscOnPath = () -> tsc;
        List<String> row = row();
        assertThat(String.join("\n", row)).contains("7.0.2").doesNotContain("\u2717");
    }

    @Test
    @DisplayName("with one in the app as well, the person's own is named: it is the one that serves")
    void ownBeforeTheApps() throws Exception {
        File carried = new File(typescript("app", "7.1.2").getParentFile().getParentFile().getParentFile(),
                "@typescript/" + TsNative.platformPackage() + "/lib/" + compiler());
        TsNative.bundled = () -> carried;
        File tsc = typescript("own", "7.0.2");
        LanguageServers.tscOnPath = () -> tsc;
        assertThat(String.join("\n", row())).contains("7.0.2").doesNotContain("7.1.2").doesNotContain("built in");
        LanguageServers.tscOnPath = () -> null;
        assertThat(String.join("\n", row())).contains("built in");
    }

    @Test
    @DisplayName("with neither, the server is missing, and the row says no more than that")
    void neither() throws Exception {
        TsNative.bundled = () -> null;
        LanguageServers.tscOnPath = () -> null;
        // the dialog looks at this machine's own PATH for the server itself
        assertThat(row()).contains(LanguageServerCatalog.isInstalled(SERVER) ? "\u2713" : "\u2717").noneMatch(text -> text.contains("serves"));
    }

    private static String compiler() {
        return org.openide.util.BaseUtilities.isWindows() ? "tsc.exe" : "tsc";
    }

    /** A TypeScript 7 as npm lays it out; answers its launcher. */
    private File typescript(String at, String version) throws Exception {
        Path modules = tmp.toRealPath().resolve(at).resolve("node_modules");
        Path compilerPackage = modules.resolve("@typescript/" + TsNative.platformPackage());
        for (Path file : List.of(modules.resolve("typescript/bin/tsc"), compilerPackage.resolve("lib").resolve(compiler()))) {
            Files.createDirectories(file.getParent());
            Files.writeString(file, "");
            assertThat(file.toFile().setExecutable(true)).isTrue();
        }
        for (Path dir : List.of(modules.resolve("typescript"), compilerPackage)) {
            Files.writeString(dir.resolve("package.json"), "{\"version\":\"" + version + "\"}");
        }
        return modules.resolve("typescript/bin/tsc").toFile();
    }

    /** What the labels of the TypeScript server's row say. */
    private static List<String> row() throws Exception {
        List<String> says = new ArrayList<>();
        SwingUtilities.invokeAndWait(() -> {
            for (Container row : rows(new LanguageServersPanel(), new ArrayList<>())) {
                List<String> labels = labels(row, new ArrayList<>());
                if (labels.stream().anyMatch(text -> text.contains("<code>" + SERVER + "</code>"))) {
                    says.addAll(labels);
                }
            }
        });
        assertThat(says).as("the row is there").isNotEmpty();
        return says;
    }

    private static List<Container> rows(Container in, List<Container> out) {
        for (Component c : in.getComponents()) {
            if (c.getClass().getSimpleName().equals("Row")) {
                out.add((Container) c);
            } else if (c instanceof Container inner) {
                rows(inner, out);
            }
        }
        return out;
    }

    private static List<String> labels(Container in, List<String> out) {
        for (Component c : in.getComponents()) {
            if (c instanceof JLabel label) {
                out.add(label.getText());
            } else if (c instanceof Container inner) {
                labels(inner, out);
            }
        }
        return out;
    }
}
