package org.nmox.studio.editor.lsp;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.DisabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.api.io.TempDir;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Homebrew's typescript-language-server keeps a TypeScript 5 beside it, and
 * npm's global TypeScript is 7. For a project with no TypeScript the launch
 * starts that server, so the row of Tools, Language Servers must not say
 * that the 7 serves.
 */
@DisabledOnOs(value = OS.WINDOWS, disabledReason = "LAW_DOES_NOT_APPLY: the layout is Homebrew's, which is not there")
class ServersRowTellsTheLaunchTest {

    @TempDir
    Path tmp;

    private File program(String at) throws Exception {
        Path p = tmp.toRealPath().resolve(at);
        Files.createDirectories(p.getParent());
        Files.writeString(p, "");
        p.toFile().setExecutable(true);
        return p.toFile();
    }

    @Test
    @DisplayName("a server with a TypeScript 5 of its own beside it serves, and the row does not name the 7 instead")
    void theRowSaysWhatALaunchWouldDo() throws Exception {
        File server = program("brew/libexec/lib/node_modules/typescript-language-server/lib/cli.mjs");
        program("brew/libexec/lib/node_modules/typescript/lib/tsserver.js");
        Files.writeString(tmp.resolve("brew/libexec/lib/node_modules/typescript/package.json"), "{\"version\":\"5.9.3\"}");
        File tsc = program("npm/lib/node_modules/typescript/bin/tsc");
        Files.writeString(tmp.resolve("npm/lib/node_modules/typescript/package.json"), "{\"version\":\"7.0.2\"}");
        program("npm/lib/node_modules/@typescript/" + TsNative.platformPackage() + "/lib/tsc");
        File project = Files.createDirectories(tmp.resolve("project")).toFile();

        TsServerPrecheck.Verdict launch = TsServerPrecheck.check(project, server);
        assertThat(launch.kind()).isEqualTo(TsServerPrecheck.Kind.SERVEABLE);
        assertThat(launch.version()).isEqualTo("5.9.3");
        assertThat(TsNative.standsIn(true, launch.workspace(), false, true)).as("a TypeScript 7 stands in").isFalse();
        assertThat(LanguageServersPanel.serves(server.getPath(), tsc)).as("so the row must not say that this one serves").isNull();
    }
}
