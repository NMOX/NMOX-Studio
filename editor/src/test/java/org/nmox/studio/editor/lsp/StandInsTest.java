package org.nmox.studio.editor.lsp;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;
import java.util.function.Supplier;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * A TypeScript 7 that serves a project in place of its own TypeScript
 * makes way for it (3.18.0). The platform's client starts another server
 * only where the last one's process is gone, so a stand-in left running
 * would serve the project until the IDE was closed.
 */
class StandInsTest {

    @TempDir
    Path root;

    private final List<Process> started = new ArrayList<>();
    private Supplier<File> realBundled;
    private Predicate<File> realTrusted;

    @BeforeEach
    void seams() {
        realBundled = TsNative.bundled;
        realTrusted = ServerTrust.trusted;
    }

    @AfterEach
    void theRealOnes() throws Exception {
        TsNative.bundled = realBundled;
        ServerTrust.trusted = realTrusted;
        ServerTrust.forgetForTest();
        ServerTrust.tookRefusal();
        LanguageServerHealth.resetForTest();
        for (Process process : started) {
            process.destroyForcibly().waitFor();
        }
    }

    /** A program that waits for its input to end, as a language server does. */
    private Process waits() throws Exception {
        Path source = root.resolve("Waits.java");
        if (!Files.exists(source)) {
            Files.writeString(source, "class Waits { public static void main(String[] a) throws Exception { System.in.read(); } }",
                    StandardCharsets.UTF_8);
        }
        Process process = new ProcessBuilder(Path.of(System.getProperty("java.home"), "bin", "java").toString(), source.toString()).start();
        started.add(process);
        return process;
    }

    private File project(String name) throws Exception {
        return Files.createDirectories(root.resolve(name)).toFile();
    }

    @Test
    @DisplayName("ending a folder's stand-ins ends those of the projects inside it, waits until they are gone, and leaves the others")
    void endsWhatIsInside() throws Exception {
        Process inside = waits();
        Process beside = waits();
        StandIns.add(project("work/shop/app"), inside);
        StandIns.add(project("work/shop-two"), beside);

        assertThat(StandIns.end(project("work/shop"))).isTrue();
        assertThat(inside.isAlive()).as("gone when the call returns").isFalse();
        assertThat(beside.isAlive()).isTrue();
        assertThat(StandIns.end(project("work/shop"))).as("none left there").isFalse();

        assertThat(StandIns.end(null)).as("an install ends all of them").isTrue();
        assertThat(beside.isAlive()).isFalse();
        assertThat(StandIns.end(null)).isFalse();
    }

    @Test
    @DisplayName("a grant ends the stand-in BEFORE the editors are sent to their servers again")
    void aGrantEndsItFirst() throws Exception {
        java.util.function.BooleanSupplier realRestart = ServerTrust.restart;
        java.util.function.Consumer<Runnable> realLane = ServerTrust.lane;
        java.util.function.Consumer<String> realStatus = ServerTrust.status;
        File project = project("granted");
        Process standIn = waits();
        StandIns.add(project, standIn);
        List<Boolean> aliveAtRestart = new ArrayList<>();
        try {
            ServerTrust.trusted = dir -> false;
            ServerTrust.lane = Runnable::run;
            ServerTrust.status = text -> { };
            ServerTrust.restart = () -> aliveAtRestart.add(standIn.isAlive());
            assertThat(ServerTrust.refuses("rust-analyzer", project)).isTrue();
            assertThat(ServerTrust.granted(project)).isTrue();
            assertThat(aliveAtRestart).containsExactly(false);
        } finally {
            ServerTrust.restart = realRestart;
            ServerTrust.lane = realLane;
            ServerTrust.status = realStatus;
        }
    }

    @Test
    @DisplayName("an install that succeeded ends them too, before the restart")
    void anInstallEndsThem() throws Exception {
        String src = Files.readString(Path.of("src/main/java/org/nmox/studio/editor/lsp/LanguageServerHealth.java"));
        int installed = src.indexOf("case INSTALLED -> {");
        assertThat(src.indexOf("StandIns.end(null);", installed)).isPositive()
                .isLessThan(src.indexOf("restart.getAsBoolean()", installed));
    }

    @Test
    @DisplayName("wiring: the launch remembers a stand-in, and only the project on an older TypeScript has one")
    void wiring() throws Exception {
        String src = Files.readString(Path.of("src/main/java/org/nmox/studio/editor/lsp/LanguageServers.java")).replace("\r\n", "\n");
        assertThat(src).contains("if (asking != null && asking.standIn() && dir != null) {\n                StandIns.add(dir, process);");
        int method = src.indexOf("private static LanguageServerProvider.LanguageServerDescription standIn(");
        String body = src.substring(method, src.indexOf("\n    }\n", method));
        assertThat(body).contains("TsNative.standsIn(haveServer, runsProject, trusted, reader != null)")
                .contains("PullDiagnostics.Shown shown = TsNative.shownFor(v.version());")
                .contains("new Asking(shown, shown == PullDiagnostics.Shown.WHILE_SETTINGS_FIT ? say : null, true, TsNative.offline(reader, trusted))");
        assertThat(body.indexOf("ServerTrust.waits(TYPESCRIPT_BINARY, dir);"))
                .as("the trust question is still asked, so a yes brings the project's own").isPositive();
        assertThat(src).containsOnlyOnce("new Asking(shown,");
    }
}
