package org.nmox.studio.editor.lsp;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.File;
import java.io.OutputStream;
import java.lang.reflect.Field;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import org.json.JSONObject;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.DisabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.api.io.TempDir;
import org.netbeans.modules.lsp.client.spi.LanguageServerProvider.LanguageServerDescription;
import org.nmox.studio.core.process.ToolLocator;
import org.nmox.studio.testsupport.StandIn;
import org.openide.util.BaseUtilities;
import org.nmox.studio.editor.lsp.ServerTrust.Verdict;
import org.openide.util.Lookup;

/**
 * typescript-language-server loads the TypeScript nearest to the folder it
 * is given, in that folder or in any above it, and runs it. The product
 * asked only about the project's own folder, and about a file in no project
 * not at all. Measured against the real server (5.x, December 2026) with a
 * planted {@code tsserver.js}: it ran for a package below an untrusted
 * repository's root, and for a lone file beside it.
 */
class TypeScriptAroundTheFileTest {

    private static final String SERVER = "typescript-language-server";

    @TempDir
    Path tmp;

    private final java.util.function.Predicate<File> realTrusted = ServerTrust.trusted;
    private final java.util.function.Supplier<File> realGuard = NoWayOut.guard;
    private String home;

    @BeforeEach
    void setUp() throws Exception {
        home = System.getProperty("user.home");
        tmp = tmp.toRealPath();
        System.setProperty("user.home", Files.createDirectories(tmp.resolve("home")).toString());
        System.setProperty("nmox.shots.dir", "the notification is not under test"); // log only
        ServerTrust.trusted = d -> false;
        NoWayOut.guard = () -> new File("src/main/release/lsp/no-shares.cjs").getAbsoluteFile(); // Windows asks for it
    }

    @AfterEach
    void tearDown() throws Exception {
        System.setProperty("user.home", home);
        System.clearProperty("nmox.shots.dir");
        ServerTrust.trusted = realTrusted;
        NoWayOut.guard = realGuard;
        ServerTrust.forgetForTest();
        ServerTrust.tookRefusal();
        LanguageServerHealth.resetForTest();
        located().remove(SERVER);
    }

    @Test
    @DisplayName("a TypeScript above the project waits for trust like the project's own, in each of the three places the server looks")
    void aTypeScriptAboveTheProjectWaits() throws Exception {
        for (String place : java.util.List.of( // the server's own list, written out
                "node_modules/typescript/lib", ".vscode/pnpify/typescript/lib", ".yarn/sdks/typescript/lib")) {
            Path repo = tmp.resolve("repo" + Math.abs(place.hashCode()));
            File app = Files.createDirectories(repo.resolve("packages/app")).toFile();
            assertThat(ServerTrust.decide(SERVER, app)).as("nothing around it").isEqualTo(Verdict.START);
            Files.createDirectories(repo.resolve(place));
            assertThat(ServerTrust.decide(SERVER, app)).as(place).isEqualTo(Verdict.UNTRUSTED);
            assertThat(ServerTrust.decide(SERVER, repo.toFile())).as("its own: " + place).isEqualTo(Verdict.UNTRUSTED);
        }
    }

    @Test
    @DisplayName("one in the person's own home folder is theirs and starts for any project below; the home folder as the project itself waits; one above the home folder waits")
    void theHomeFoldersIsTheirs() throws Exception {
        Path homeDir = tmp.resolve("home");
        File app = Files.createDirectories(homeDir.resolve("code/app")).toFile();
        Files.createDirectories(homeDir.resolve("node_modules/typescript/lib"));
        assertThat(ServerTrust.decide(SERVER, app)).isEqualTo(Verdict.START);
        assertThat(ServerTrust.decide(SERVER, homeDir.toFile())).isEqualTo(Verdict.UNTRUSTED);
        Files.createDirectories(homeDir.resolve("code/node_modules/typescript/lib"));
        assertThat(ServerTrust.decide(SERVER, app)).as("a nearer one is what the server loads").isEqualTo(Verdict.UNTRUSTED);

        File other = Files.createDirectories(tmp.resolve("elsewhere/app")).toFile();
        Files.createDirectories(tmp.resolve("node_modules/typescript/lib"));
        assertThat(ServerTrust.decide(SERVER, other)).isEqualTo(Verdict.UNTRUSTED);
    }

    @Test
    @DisplayName("the server's own TypeScript is the one beside it, or the one Node resolves from its real folder; a TypeScript with no tsserver is not one")
    void theServersOwn() throws Exception {
        Path prefix = tmp.resolve("prefix");
        File bin = prefix.resolve("bin/" + SERVER).toFile();
        assertThat(TsServerPrecheck.ownTsserver(null)).isNull();
        assertThat(TsServerPrecheck.ownTsserver(bin)).isNull();
        Path kept = prefix.resolve("Cellar/node_modules");
        Path script = kept.resolve(SERVER + "/lib/cli.mjs");
        Files.createDirectories(script.getParent());
        Files.writeString(script, "");
        typescript(kept.resolve("typescript"), false);
        assertThat(TsServerPrecheck.ownTsserver(script.toFile())).isNull();
        typescript(kept.resolve("typescript"), true);
        assertThat(TsServerPrecheck.ownTsserver(script.toFile()))
                .isEqualTo(kept.resolve("typescript/lib/tsserver.js").toFile());
        typescript(prefix.resolve("lib/node_modules/typescript"), true);
        assertThat(TsServerPrecheck.ownTsserver(bin))
                .isEqualTo(prefix.resolve("lib/node_modules/typescript/lib/tsserver.js").toFile());
    }

    @Test
    @DisplayName("a file in no project: the server is told to load its own TypeScript, and one that has none is not started")
    void aLoneFile() throws Exception {
        Path prefix = tmp.resolve("prefix");
        Path heard = tmp.resolve("heard");
        // npm's own layout: a script in bin beside lib, and on Windows a batch file with node_modules beside it
        boolean windows = BaseUtilities.isWindows();
        Path beside = prefix.resolve(windows ? "node_modules/typescript" : "lib/node_modules/typescript");
        Path server = prefix.resolve(windows ? SERVER + ".cmd" : "bin/" + SERVER);
        if (windows) {
            Path node = StandIn.at(prefix.resolve("node")).reads(heard).make();
            Files.writeString(server, "@ECHO off\r\n\"%~dp0\\" + node.getFileName() + "\" %*\r\n");
        } else {
            StandIn.at(server).reads(heard).make();
        }
        located().put(SERVER, server.toString());

        LanguageServerDescription none = LanguageServers.launchNpm(Lookup.EMPTY, SERVER, "--stdio");
        try {
            // null, or this machine's own TypeScript 7, which loads nothing of anybody's
            assertThat(none == null ? "" : ((Process) field(none, "process")).info().command().orElse(""))
                    .doesNotContain(prefix.toString()).doesNotContain("sh").doesNotContain("cmd.exe");
            assertThat(heard).as("it would load whatever lies around the file").doesNotExist();
        } finally {
            end(none);
        }

        typescript(beside, true);
        LanguageServerDescription started = LanguageServers.launchNpm(Lookup.EMPTY, SERVER, "--stdio");
        try {
            assertThat(started).isNotNull();
            byte[] body = new JSONObject().put("jsonrpc", "2.0").put("id", 1).put("method", "initialize")
                    .put("params", new JSONObject().put("rootUri", tmp.toUri().toString())).toString()
                    .getBytes(StandardCharsets.UTF_8);
            try (OutputStream out = (OutputStream) field(started, "out")) {
                out.write(("Content-Length: " + body.length + "\r\n\r\n").getBytes(StandardCharsets.US_ASCII));
                out.write(body);
            }
            assertThat(((Process) field(started, "process")).waitFor(20, TimeUnit.SECONDS)).isTrue();
            String sent = Files.readString(heard);
            assertThat(new JSONObject(sent.substring(sent.indexOf('{'))).getJSONObject("params")
                    .getJSONObject("initializationOptions").getJSONObject("tsserver").getString("path"))
                    .isEqualTo(beside.resolve("lib/tsserver.js").toString());
        } finally {
            end(started);
        }
    }

    @Test
    @DisabledOnOs(value = OS.WINDOWS, disabledReason = "LAW_DOES_NOT_APPLY: npm makes no link there, it writes a batch file")
    @DisplayName("Homebrew's shape: a link in bin to a server kept elsewhere with its TypeScript")
    void theLinkIsFollowed() throws Exception {
        Path kept = tmp.resolve("Cellar/node_modules");
        Path script = kept.resolve(SERVER + "/lib/cli.mjs");
        Files.createDirectories(script.getParent());
        Files.writeString(script, "");
        typescript(kept.resolve("typescript"), true);
        Path link = tmp.resolve("prefix/bin/" + SERVER);
        Files.createDirectories(link.getParent());
        Files.createSymbolicLink(link, script);
        assertThat(TsServerPrecheck.ownTsserver(link.toFile()))
                .isEqualTo(kept.resolve("typescript/lib/tsserver.js").toFile());
    }

    private static void typescript(Path dir, boolean tsserver) throws Exception {
        Files.createDirectories(dir.resolve("lib"));
        Files.writeString(dir.resolve("package.json"), "{\"name\":\"typescript\",\"version\":\"5.9.3\"}");
        if (tsserver) {
            Files.writeString(dir.resolve("lib/tsserver.js"), "");
        }
    }

    private static void end(LanguageServerDescription d) throws Exception {
        if (d != null) {
            ((Process) field(d, "process")).destroyForcibly();
        }
    }

    private static Object field(Object of, String name) throws Exception {
        Field f = of.getClass().getDeclaredField(name);
        f.setAccessible(true);
        return f.get(of);
    }

    /** Where the tools were found this session: the way to put a server on the PATH without one. */
    @SuppressWarnings("unchecked")
    private static Map<String, String> located() throws Exception {
        Field cache = ToolLocator.class.getDeclaredField("FOUND");
        cache.setAccessible(true);
        return (Map<String, String>) cache.get(null);
    }
}
