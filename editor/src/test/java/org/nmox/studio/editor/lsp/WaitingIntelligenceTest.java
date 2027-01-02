package org.nmox.studio.editor.lsp;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.function.Predicate;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.nmox.studio.editor.lsp.ServerTrust.Reach;
import org.nmox.studio.editor.lsp.ServerTrust.Verdict;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The folder's one trust notice names the code intelligence that waits
 * there, and names only what really waits.
 *
 * <p>The notice used to be titled "Git is waiting for a trusted workspace"
 * and the language servers' own notice was not shown after it, so a person
 * who opened a TypeScript repository had no hover and nothing on screen
 * naming TypeScript. What is named is decided here by reading the folder,
 * and each rule below is the launch site's own rule for the same file.
 */
class WaitingIntelligenceTest {

    @TempDir
    Path dir;

    private Predicate<File> realTrusted;
    private Predicate<File> realOwn;
    private Predicate<String> realOnPath;

    @BeforeEach
    void seams() {
        realTrusted = ServerTrust.trusted;
        realOwn = WaitingIntelligence.ownCompiler;
        realOnPath = WaitingIntelligence.onPath;
        ServerTrust.windows = () -> false;
        ServerTrust.trusted = folder -> false;
        WaitingIntelligence.ownCompiler = folder -> false;
        WaitingIntelligence.onPath = binary -> true;
    }

    @AfterEach
    void theRealOnes() {
        ServerTrust.trusted = realTrusted;
        WaitingIntelligence.ownCompiler = realOwn;
        WaitingIntelligence.onPath = realOnPath;
        ServerTrust.windows = org.openide.util.BaseUtilities::isWindows;
    }

    private File project(String name) throws Exception {
        return Files.createDirectories(dir.resolve(name)).toFile();
    }

    private static void file(File project, String relative) throws Exception {
        Path path = project.toPath().resolve(relative);
        Files.createDirectories(path.getParent());
        Files.writeString(path, "", StandardCharsets.UTF_8);
    }

    /** A TypeScript with a tsserver in the project's own node_modules: what {@code npm install} leaves for 5 and 6. */
    private static void typescript5(File project) throws Exception {
        Path ts = project.toPath().resolve("node_modules/typescript");
        Files.createDirectories(ts.resolve("lib"));
        Files.writeString(ts.resolve("package.json"), "{\"version\":\"5.9.3\"}", StandardCharsets.UTF_8);
        Files.writeString(ts.resolve("lib/tsserver.js"), "", StandardCharsets.UTF_8);
    }

    /** TypeScript 7 in the project: no tsserver, and its compiler binary for this machine beside it. */
    private static void typescript7(File project) throws Exception {
        Path modules = project.toPath().resolve("node_modules");
        Files.createDirectories(modules.resolve("typescript"));
        Files.writeString(modules.resolve("typescript/package.json"), "{\"version\":\"7.0.2\"}", StandardCharsets.UTF_8);
        Path exe = modules.resolve("@typescript/" + TsNative.platformPackage() + "/lib/"
                + (org.openide.util.BaseUtilities.isWindows() ? "tsc.exe" : "tsc"));
        Files.createDirectories(exe.getParent());
        Files.writeString(exe, "", StandardCharsets.UTF_8);
        assertThat(exe.toFile().setExecutable(true) || org.openide.util.BaseUtilities.isWindows()).isTrue();
    }

    @Test
    @DisplayName("a TypeScript project that has been installed is named: its server loads the project's own TypeScript")
    void anInstalledTypeScriptProjectWaits() throws Exception {
        File project = project("app");
        file(project, "src/main.ts");
        typescript5(project);

        assertThat(WaitingIntelligence.names(project)).containsExactly("TypeScript / JavaScript");
        assertThat(new WaitingIntelligence().waitingIn(project))
                .as("the answer the trust notice is given").containsExactly("TypeScript / JavaScript");
    }

    @Test
    @DisplayName("with no server for its TypeScript and a TypeScript 7 serving meanwhile, trust would start nothing: not named")
    void nothingToWaitFor() throws Exception {
        File project = project("served");
        file(project, "src/main.ts");
        typescript5(project);
        WaitingIntelligence.onPath = binary -> !"typescript-language-server".equals(binary);
        assertThat(WaitingIntelligence.names(project)).as("nothing serves it").containsExactly("TypeScript / JavaScript");
        WaitingIntelligence.ownCompiler = folder -> true;
        assertThat(WaitingIntelligence.names(project)).isEmpty();
        WaitingIntelligence.onPath = binary -> true;
        assertThat(WaitingIntelligence.names(project)).as("its own server is here, and waits").containsExactly("TypeScript / JavaScript");
    }

    @Test
    @DisplayName("the git chip's notice reaches this through the lookup: the registration is in the module's services")
    void theNoticeFindsItThroughTheLookup() throws Exception {
        File project = project("looked-up");
        file(project, "src/main.ts");
        typescript5(project);

        assertThat(org.openide.util.Lookup.getDefault().lookupAll(org.nmox.studio.rack.service.TrustWaiters.class))
                .hasAtLeastOneElementOfType(WaitingIntelligence.class);
        assertThat(org.nmox.studio.rack.service.TrustWaiters.all(project, project, null))
                .as("asked about two folders that are one, it names each language once")
                .containsExactly("TypeScript / JavaScript");
    }

    @Test
    @DisplayName("a clone before npm install is not named: the user's own TypeScript serves it, trusted or not")
    void aCloneBeforeInstallDoesNotWait() throws Exception {
        File project = project("clone");
        file(project, "src/main.ts");
        file(project, "tsconfig.json");

        assertThat(WaitingIntelligence.names(project)).isEmpty();
    }

    @Test
    @DisplayName("a trusted folder has nothing waiting, and neither has a folder that is not there")
    void aTrustedFolderHasNothingWaiting() throws Exception {
        File project = project("trusted");
        file(project, "src/main.ts");
        typescript5(project);
        ServerTrust.trusted = folder -> true;

        assertThat(WaitingIntelligence.names(project)).isEmpty();
        ServerTrust.trusted = folder -> false;
        assertThat(WaitingIntelligence.names(new File(project, "gone"))).isEmpty();
        assertThat(WaitingIntelligence.names(null)).isEmpty();
    }

    @Test
    @DisplayName("TypeScript 7 in the project waits only when the user has no compiler of their own to serve it")
    void typeScript7WaitsWithoutACompilerOfOnesOwn() throws Exception {
        File project = project("seven");
        file(project, "index.ts");
        typescript7(project);

        assertThat(WaitingIntelligence.names(project)).containsExactly("TypeScript / JavaScript");

        WaitingIntelligence.ownCompiler = folder -> true;
        assertThat(WaitingIntelligence.names(project))
                .as("the user's own compiler serves an untrusted project: nothing waits").isEmpty();
    }

    @Test
    @DisplayName("a linter with a configuration is named beside TypeScript, and not without one or without a script file")
    void theLinterIsNamedWhenItIsConfigured() throws Exception {
        File project = project("linted");
        file(project, "src/main.ts");
        typescript5(project);
        assertThat(WaitingIntelligence.names(project)).doesNotContain("ESLint (JS / TS)");

        file(project, "eslint.config.js");
        assertThat(WaitingIntelligence.names(project))
                .containsExactly("TypeScript / JavaScript", "ESLint (JS / TS)");

        File styles = project("styles");
        file(styles, ".eslintrc.json");
        file(styles, "site.css");
        assertThat(WaitingIntelligence.names(styles)).as("no script for the linter to lint").isEmpty();
        file(styles, ".stylelintrc.json");
        assertThat(WaitingIntelligence.names(styles)).containsExactly("Stylelint (CSS / SCSS / Less)");
    }

    @Test
    @DisplayName("in an Angular workspace the Angular service is what waits for .ts, and in a Deno one, Deno's")
    void theWorkspacesAuthorityIsNamed() throws Exception {
        File angular = project("ng");
        file(angular, "angular.json");
        file(angular, "src/app/app.component.ts");
        typescript5(angular);
        assertThat(WaitingIntelligence.binaries(angular)).containsExactly("ngserver");
        file(angular, "karma.conf.js");
        assertThat(WaitingIntelligence.binaries(angular))
                .as("JavaScript in an Angular workspace has typescript-language-server")
                .containsExactly("typescript-language-server", "ngserver");

        File deno = project("deno");
        file(deno, "deno.json");
        file(deno, "main.ts");
        typescript5(deno);
        assertThat(WaitingIntelligence.binaries(deno)).containsExactly("deno");
    }

    @Test
    @DisplayName("a language whose server only reads is never named, and Rust only when rust-analyzer is on the PATH")
    void readersDoNotWait() throws Exception {
        File project = project("mixed");
        file(project, "main.go");
        file(project, "tool.py");
        file(project, "config.yaml");
        assertThat(WaitingIntelligence.names(project)).isEmpty();
        file(project, "settings.toml");
        ServerTrust.windows = () -> true;
        assertThat(WaitingIntelligence.names(project)).as("on Windows two readers wait").containsExactly("Go", "TOML");
        ServerTrust.windows = () -> false;

        file(project, "src/main.rs");
        assertThat(WaitingIntelligence.names(project)).containsExactly("Rust");
        WaitingIntelligence.onPath = binary -> false;
        assertThat(WaitingIntelligence.names(project))
                .as("without the binary a Rust file's server is reported missing, not waiting").isEmpty();
    }

    @Test
    @DisplayName("the look is bounded: not into node_modules or a dot folder, not below its depth, not past its count")
    void theLookIsBounded() throws Exception {
        File project = project("deep");
        file(project, "node_modules/pkg/index.ts");
        file(project, ".cache/gen.rs");
        file(project, "a/b/c/d/e/too-deep.java");
        assertThat(WaitingIntelligence.kinds(project)).isEmpty();

        file(project, "a/b/c/near.java");
        assertThat(WaitingIntelligence.kinds(project)).containsExactly("java");
        File flat = project("flat");
        file(flat, "One.java");
        assertThat(WaitingIntelligence.kinds(flat)).containsExactly("java");
        assertThat(WaitingIntelligence.look(flat, 1).kinds())
                .as("a look allowed one entry reads the folder and stops at the first file").isEmpty();
        File hollow = project("hollow");
        for (int i = 0; i < 20; i++) {
            Files.createDirectories(hollow.toPath().resolve("folder" + i));
        }
        assertThat(WaitingIntelligence.look(hollow, 5).visited())
                .as("folders count too: twenty empty ones are not all listed by a look allowed five entries")
                .isEqualTo(6);
        assertThat(WaitingIntelligence.look(hollow, 4000).visited()).isEqualTo(21);
        assertThat(WaitingIntelligence.MAX_DEPTH).isLessThanOrEqualTo(4);
        assertThat(WaitingIntelligence.MAX_ENTRIES).isLessThanOrEqualTo(4000);
    }

    @Test
    @DisplayName("every always-waiting row is a server the trust ledger says RUNS, the catalog names, and a provider launches")
    void theTableIsHeldAgainstTheLedger() throws Exception {
        String launchers = Files.readString(
                Path.of("src/main/java/org/nmox/studio/editor/lsp/LanguageServers.java"), StandardCharsets.UTF_8);
        File untrusted = project("any");
        for (var row : WaitingIntelligence.ALWAYS.entrySet()) {
            String binary = row.getValue();
            assertThat(ServerTrust.reach(binary)).as(binary).isEqualTo(Reach.RUNS);
            assertThat(ServerTrust.decide(binary, untrusted)).as(binary + " is refused in an untrusted project")
                    .isEqualTo(Verdict.UNTRUSTED);
            assertThat(LanguageServerCatalog.forBinary(binary)).as(binary + " has a name to be listed by").isNotNull();
            assertThat(launchers).as(binary + " is a server some provider starts")
                    .containsAnyOf("List.of(\"" + binary + "\"", "launchNpm(lookup, \"" + binary + "\"",
                            "ServerTrust.refuses(\"" + binary + "\"", "onItsTypeScript(lookup, \"" + binary + "\"");
        }
        for (String binary : WaitingIntelligence.FOUND_FIRST) {
            assertThat(WaitingIntelligence.ALWAYS).as("a found-first server is one of the table's").containsValue(binary);
        }
    }

    @Test
    @DisplayName("the servers' own notice, when it is the project's one notice, is titled with everything waiting there")
    void theServersNoticeNamesTheRest() throws Exception {
        File project = project("both");
        file(project, "src/main.ts");
        file(project, "eslint.config.js");
        typescript5(project);

        assertThat(ServerTrust.waitingHere("ESLint (JS / TS)", project))
                .as("the server just refused first, then the others, none twice")
                .isEqualTo("ESLint (JS / TS), TypeScript / JavaScript");
        assertThat(ServerTrust.waitingHere("Perl", project("empty"))).isEqualTo("Perl");
    }
}
