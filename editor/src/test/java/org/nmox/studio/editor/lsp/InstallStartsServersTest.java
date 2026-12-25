package org.nmox.studio.editor.lsp;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.nmox.studio.editor.lsp.LanguageServerCatalog.Server;
import org.nmox.studio.editor.lsp.LanguageServerInstaller.Result;
import org.openide.util.NbBundle;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * A language server installed from its notice starts for the files already
 * open, and a project missing both its TypeScript server and its ESLint
 * server is offered both in one notice.
 *
 * <p>The notice used to end at "reopen the file to start it", and a
 * TypeScript project with a linter got two notices and two installs. No
 * install runs here: the installer, the restart, the notice and the status
 * line are seams, and what is asserted is what each would have been given.
 */
class InstallStartsServersTest {

    private record Shown(String title, String detail, Runnable click) {
    }

    private final List<Shown> notices = new ArrayList<>();
    private final List<Server> installs = new ArrayList<>();
    private final List<LanguageServerInstaller.Listener> listeners = new ArrayList<>();
    private final List<String> said = new ArrayList<>();
    private int restarts;
    private boolean restartWorks = true;

    private LanguageServerHealth.Notice realNotice;
    private Predicate<String> realToolchain;
    private java.util.function.BiConsumer<Server, LanguageServerInstaller.Listener> realInstaller;
    private java.util.function.BooleanSupplier realRestart;
    private java.util.function.Consumer<Runnable> realLane;
    private java.util.function.Consumer<String> realStatus;
    private Predicate<File> realTrusted;
    private Predicate<File> realOwn;

    private static final Server TYPESCRIPT = LanguageServerCatalog.forBinary("typescript-language-server");
    private static final Server ESLINT = LanguageServerCatalog.forBinary("vscode-eslint-language-server");

    @BeforeEach
    void seams() {
        realNotice = LanguageServerHealth.notice;
        realToolchain = LanguageServerHealth.toolchain;
        realInstaller = LanguageServerHealth.installer;
        realRestart = LanguageServerHealth.restart;
        realLane = LanguageServerHealth.lane;
        realStatus = LanguageServerHealth.status;
        realTrusted = ServerTrust.trusted;
        realOwn = WaitingIntelligence.ownCompiler;
        LanguageServerHealth.resetForTest();
        LanguageServerHealth.notice = (title, detail, click) -> notices.add(new Shown(title, detail, click));
        LanguageServerHealth.toolchain = "npm"::equals;
        LanguageServerHealth.installer = (server, listener) -> {
            installs.add(server);
            listeners.add(listener);
        };
        LanguageServerHealth.restart = () -> {
            restarts++;
            return restartWorks;
        };
        LanguageServerHealth.lane = Runnable::run;
        LanguageServerHealth.status = said::add;
        ServerTrust.trusted = dir -> true;
        WaitingIntelligence.ownCompiler = dir -> false;
        CataloguedServers.onPath = binary -> false;
    }

    @AfterEach
    void theRealOnes() {
        LanguageServerHealth.notice = realNotice;
        LanguageServerHealth.toolchain = realToolchain;
        LanguageServerHealth.installer = realInstaller;
        LanguageServerHealth.restart = realRestart;
        LanguageServerHealth.lane = realLane;
        LanguageServerHealth.status = realStatus;
        ServerTrust.trusted = realTrusted;
        WaitingIntelligence.ownCompiler = realOwn;
        CataloguedServers.resetOnPath();
        LanguageServerHealth.resetForTest();
    }

    private static String message(String key, Object... args) {
        return NbBundle.getMessage(LanguageServerHealth.class, key, args);
    }

    @Test
    @DisplayName("an install that succeeds starts the servers for the open files, once, and says so; nothing starts before it has")
    void aSuccessfulInstallStartsTheServers() {
        LanguageServerHealth.reportMissing("typescript-language-server", TYPESCRIPT);
        assertThat(notices).hasSize(1);
        assertThat(installs).as("nothing is installed until the notice is clicked").isEmpty();

        notices.get(0).click().run();
        assertThat(installs).containsExactly(TYPESCRIPT);
        assertThat(restarts).as("the install is still running").isZero();

        listeners.get(0).onFinished(TYPESCRIPT, Result.INSTALLED, 0);
        assertThat(restarts).isEqualTo(1);
        assertThat(said).containsExactly(
                message("LanguageServerHealth_installedStarted", "typescript-language-server"));
        assertThat(said.get(0)).doesNotContain("reopen");
    }

    @Test
    @DisplayName("an install that failed starts nothing, and one whose restart cannot be done says to reopen the file")
    void aFailedInstallStartsNothing() {
        LanguageServerHealth.runInstall(TYPESCRIPT, List.of("typescript-language-server"));
        listeners.get(0).onFinished(TYPESCRIPT, Result.FAILED, 1);
        assertThat(restarts).isZero();
        assertThat(said).containsExactly(
                message("LanguageServerHealth_installFailed", "typescript-language-server", "1"));

        said.clear();
        restartWorks = false;
        listeners.get(0).onFinished(TYPESCRIPT, Result.INSTALLED, 0);
        assertThat(said).as("nothing is promised that did not happen").containsExactly(
                message("LanguageServerHealth_installed", "typescript-language-server"));
    }

    @Test
    @DisplayName("a server that still cannot start after its install is reported again: the install forgot the report")
    void theReportIsForgottenByTheInstall() {
        LanguageServerHealth.reportMissing("typescript-language-server", TYPESCRIPT);
        LanguageServerHealth.reportMissing("typescript-language-server", TYPESCRIPT);
        assertThat(notices).as("once per session").hasSize(1);

        notices.get(0).click().run();
        listeners.get(0).onFinished(TYPESCRIPT, Result.INSTALLED, 0);
        LanguageServerHealth.reportMissing("typescript-language-server", TYPESCRIPT);
        assertThat(notices).hasSize(2);
    }

    @Test
    @DisplayName("TypeScript and ESLint missing together are one notice, and its click is one install of both")
    void twoMissingServersAreOneNotice() {
        LanguageServerHealth.reportMissing("typescript-language-server", TYPESCRIPT, ESLINT);
        // the second provider asks a moment later, for the same file
        LanguageServerHealth.reportMissing("vscode-eslint-language-server", ESLINT, TYPESCRIPT);

        assertThat(notices).hasSize(1);
        assertThat(notices.get(0).title()).contains("TypeScript / JavaScript").contains("ESLint (JS / TS)");
        assertThat(notices.get(0).detail())
                .contains("npm install -g typescript-language-server vscode-langservers-extracted");

        notices.get(0).click().run();
        assertThat(installs).hasSize(1);
        assertThat(installs.get(0).command()).containsExactly(
                "npm", "install", "-g", "typescript-language-server", "vscode-langservers-extracted");

        listeners.get(0).onFinished(installs.get(0), Result.INSTALLED, 0);
        assertThat(restarts).isEqualTo(1);
        LanguageServerHealth.reportMissing("vscode-eslint-language-server", ESLINT);
        assertThat(notices).as("both reports were forgotten by the one install").hasSize(2);
    }

    @Test
    @DisplayName("the pair is asked for in either order, and a server already reported alone is not offered twice")
    void eitherOrderAndNeverTwice() {
        LanguageServerHealth.reportMissing("vscode-eslint-language-server", ESLINT, LanguageServerHealth.OWN_TYPESCRIPT);
        assertThat(notices).hasSize(1);
        assertThat(notices.get(0).detail()).contains("npm install -g vscode-langservers-extracted typescript");
        LanguageServerHealth.reportMissing("typescript", LanguageServerHealth.OWN_TYPESCRIPT, ESLINT);
        assertThat(notices).as("the user's own TypeScript was in the first notice").hasSize(1);

        LanguageServerHealth.resetForTest();
        notices.clear();
        LanguageServerHealth.reportMissing("vscode-eslint-language-server", ESLINT);
        LanguageServerHealth.reportMissing("typescript-language-server", TYPESCRIPT, ESLINT);
        assertThat(notices).hasSize(2);
        assertThat(notices.get(1).detail()).as("ESLint has its own notice already: this one installs TypeScript's alone")
                .contains("npm install -g typescript-language-server").doesNotContain("vscode-langservers-extracted");
    }

    @Test
    @DisplayName("only two machine-wide npm installs are joined: not one into the project, not another toolchain's, not without npm")
    void onlyLikeInstallsAreJoined() {
        Server joined = LanguageServerHealth.together(TYPESCRIPT, ESLINT);
        assertThat(joined.install()).isEqualTo("npm install -g typescript-language-server vscode-langservers-extracted");
        assertThat(joined.projectLocal()).isFalse();
        assertThat(LanguageServerHealth.together(TYPESCRIPT, LanguageServerCatalog.forBinary("ngserver")))
                .as("an install into the project asks for trust and runs the project's scripts").isNull();
        // the catalog's project installs are not "-g" today; the rule does not lean on that
        Server intoProject = new Server("In a project", "in-project", "npm install -g in-project",
                List.of("npm", "install", "-g", "in-project"), true);
        assertThat(LanguageServerHealth.together(TYPESCRIPT, intoProject)).isNull();
        assertThat(LanguageServerHealth.together(intoProject, ESLINT)).isNull();
        assertThat(LanguageServerHealth.together(LanguageServerCatalog.forBinary("gopls"), ESLINT)).isNull();
        assertThat(LanguageServerHealth.together(TYPESCRIPT, LanguageServerCatalog.forBinary("deno")))
                .as("another toolchain's, or none").isNull();
        assertThat(LanguageServerHealth.together(TYPESCRIPT, null)).isNull();
        assertThat(LanguageServerHealth.together(null, ESLINT)).isNull();

        LanguageServerHealth.toolchain = tool -> false;
        LanguageServerHealth.reportMissing("typescript-language-server", TYPESCRIPT, ESLINT);
        LanguageServerHealth.reportMissing("vscode-eslint-language-server", ESLINT, TYPESCRIPT);
        assertThat(notices).as("without npm nothing can be run: each server keeps its own copy-the-command notice")
                .hasSize(2);
        assertThat(notices.get(0).detail()).isEqualTo(message("LanguageServerHealth_clickCopy",
                "typescript-language-server", "npm install -g typescript-language-server"));
    }

    @Test
    @DisplayName("the launch site names the other server only when the project uses it and it is not there")
    void theLaunchSiteKnowsTheOtherServer(@TempDir Path project) throws Exception {
        File dir = project.toFile();
        assertThat(LanguageServers.eslintToInstall(dir)).as("no ESLint configuration: no ESLint server is started").isNull();
        Files.writeString(project.resolve("eslint.config.js"), "", StandardCharsets.UTF_8);
        assertThat(LanguageServers.eslintToInstall(dir)).isSameAs(ESLINT);
        assertThat(LanguageServers.eslintToInstall(null)).isNull();

        assertThat(LanguageServers.typeScriptToInstall(dir))
                .as("no TypeScript anywhere: the user's own, which brings its server")
                .isSameAs(LanguageServerHealth.OWN_TYPESCRIPT);
        WaitingIntelligence.ownCompiler = folder -> true;
        assertThat(LanguageServers.typeScriptToInstall(dir)).as("the user's own TypeScript 7 serves it").isNull();
        WaitingIntelligence.ownCompiler = folder -> false;

        Path ts = project.resolve("node_modules/typescript");
        Files.createDirectories(ts.resolve("lib"));
        Files.writeString(ts.resolve("package.json"), "{\"version\":\"5.9.3\"}", StandardCharsets.UTF_8);
        Files.writeString(ts.resolve("lib/tsserver.js"), "", StandardCharsets.UTF_8);
        assertThat(LanguageServers.typeScriptToInstall(dir)).as("the project's TypeScript 5 needs the server").isSameAs(TYPESCRIPT);
        Files.delete(ts.resolve("lib/tsserver.js"));
        assertThat(LanguageServers.typeScriptToInstall(dir))
                .as("TypeScript 7 in the project has its own server and its own notice").isNull();

        CataloguedServers.onPath = binary -> true;
        Files.writeString(ts.resolve("lib/tsserver.js"), "", StandardCharsets.UTF_8);
        assertThat(LanguageServers.typeScriptToInstall(dir)).as("installed: nothing to offer").isNull();
        assertThat(LanguageServers.eslintToInstall(dir)).isNull();
    }

    @Test
    @DisplayName("errors not shown: one notice names both versions, its click installs the project's server, ESLint's with it")
    void errorsNotShown() {
        LanguageServerCatalog.Server eslint = LanguageServerCatalog.forBinary(LanguageServers.ESLINT_BINARY);
        LanguageServerHealth.reportErrorsNotShown("5.9.3", "7.1.2", null);
        LanguageServerHealth.reportErrorsNotShown("5.9.3", "7.1.2", null);
        assertThat(notices).as("once").hasSize(1);
        assertThat(notices.get(0).title()).isEqualTo(message("LanguageServerHealth_tsQuietTitle"));
        assertThat(notices.get(0).detail()).contains("5.9.3").contains("7.1.2").contains("npm install -g typescript-language-server");
        notices.get(0).click().run();
        assertThat(installs).containsExactly(TYPESCRIPT);

        LanguageServerHealth.resetForTest();
        installs.clear();
        LanguageServerHealth.reportErrorsNotShown("5.9.3", "7.1.2", eslint);
        notices.get(1).click().run();
        assertThat(installs).singleElement().satisfies(s -> assertThat(s.command())
                .containsSubsequence("npm", "install", "-g", "typescript-language-server", "vscode-langservers-extracted"));
        LanguageServerHealth.reportMissing(LanguageServers.ESLINT_BINARY, eslint);
        assertThat(notices).as("ESLint was in that notice").hasSize(2);
    }

    @Test
    @DisplayName("wiring: both report sites of launchNpm name the other server, and a finished install looks for its binary afresh")
    void wiring() throws Exception {
        String launch = Files.readString(Path.of("src/main/java/org/nmox/studio/editor/lsp/LanguageServers.java"),
                StandardCharsets.UTF_8).replace("\r\n", "\n");
        int npm = launch.indexOf("static LanguageServerProvider.LanguageServerDescription launchNpm(");
        String body = launch.substring(npm, launch.indexOf("\n    }\n", npm));
        assertThat(body).contains("LanguageServerHealth.OWN_TYPESCRIPT,\n                            eslintToInstall(dir));");
        assertThat(body).contains("\"typescript-language-server\".equals(bin) ? eslintToInstall(dir)")
                .contains("ESLINT_BINARY.equals(bin) ? typeScriptToInstall(dir) : null;")
                .contains("LanguageServerHealth.reportMissing(bin, LanguageServerCatalog.forBinary(bin), also);");
        assertThat(body.indexOf("if (server == null && !ServerTrust.tookRefusal()) {"))
                .as("a server waiting for trust is not reported missing").isPositive()
                .isLessThan(body.indexOf("LanguageServerHealth.reportMissing(bin,"));

        String installer = Files.readString(
                Path.of("src/main/java/org/nmox/studio/editor/lsp/LanguageServerInstaller.java"), StandardCharsets.UTF_8)
                .replace("\r\n", "\n");
        int forget = installer.indexOf("org.nmox.studio.core.process.ToolLocator.forgetMisses();");
        assertThat(forget).as("the remembered miss is dropped").isPositive()
                .isLessThan(installer.indexOf("listener.onFinished(server, r, exit);"));
        assertThat(installer.substring(installer.lastIndexOf("if (exit == 0) {", forget), forget))
                .as("only after a success").doesNotContain("}");
    }
}
