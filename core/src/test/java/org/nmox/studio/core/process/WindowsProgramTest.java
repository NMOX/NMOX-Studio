package org.nmox.studio.core.process;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.api.io.TempDir;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/**
 * What Windows starts when a folder holds a tool twice, as npm writes every
 * one: {@code tool}, a script for a Unix shell, and {@code tool.cmd}. Real
 * starts, because the defect was that the name found was not a program:
 * before the fix both of the first two tests ended in "CreateProcess
 * error=193, %1 is not a valid Win32 application" (measured 2026-12-25 on
 * GitHub's windows-latest).
 */
@EnabledOnOs(value = OS.WINDOWS,
        disabledReason = "LAW_DOES_NOT_APPLY: only Windows starts a program by a name with an ending")
class WindowsProgramTest {

    private static final Duration LIMIT = Duration.ofSeconds(60);

    @Test
    @DisplayName("a folder with tool and tool.cmd gives a tool that starts")
    void theShimBesideTheScriptStarts(@TempDir Path home) throws Exception {
        Path bin = Files.createDirectories(home.resolve(".volta/bin"));
        Files.writeString(bin.resolve("nmoxprobe"), "#!/bin/sh\necho from-the-script\n");
        Files.writeString(bin.resolve("nmoxprobe.cmd"), "@echo off\r\necho from-the-shim\r\n");
        String realHome = System.getProperty("user.home");
        try {
            System.setProperty("user.home", home.toString());
            ToolLocator.reset();
            assertThat(ToolLocator.resolve("nmoxprobe")).endsWith("nmoxprobe.cmd");
            Process p = ProcessSupport.builder(List.of("nmoxprobe")).redirectErrorStream(true).start();
            String out = new String(p.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
            assertThat(p.waitFor()).isZero();
            assertThat(out).contains("from-the-shim");
        } finally {
            System.setProperty("user.home", realHome);
            ToolLocator.reset();
        }
    }

    @Test
    @DisplayName("this machine's own npm and npx answer with their version")
    void theRealNpmAnswers() throws Exception {
        for (String tool : List.of("npm", "npx")) {
            String resolved = ToolLocator.resolve(tool);
            // the build's runner has them; a contributor's machine may not
            assumeTrue(System.getenv("CI") != null || new File(resolved).isAbsolute(), tool + " is not here");
            ProcessSupport.BoundedResult r = ProcessSupport.runBounded(List.of(tool, "--version"), null, LIMIT);
            assertThat(r.exitCode()).as(r.toString()).isZero();
            assertThat(r.stdout().strip()).matches("\\d+\\.\\d+\\.\\d+.*");
        }
    }

    @Test
    @DisplayName("a tool named by a path from the project starts, in the project")
    void aProjectsOwnToolStarts(@TempDir Path tmp) throws Exception {
        Path bin = Files.createDirectories(tmp.resolve("shop/vendor/bin"));
        Files.writeString(bin.resolve("phpunit"), "#!/bin/sh\necho the script\n");
        Files.writeString(bin.resolve("phpunit.bat"), "@echo off\r\necho the batch file in %CD%\r\n");
        ProcessSupport.BoundedResult r = ProcessSupport.runBounded(List.of("./vendor/bin/phpunit"), tmp.resolve("shop").toFile(), LIMIT);
        assertThat(r.stdout()).as(r.toString()).startsWith("the batch file in ").contains("shop");
    }

    @Test
    @DisplayName("a tool named by a path is not looked for beneath the folders of the PATH")
    void aPathIsNotAName(@TempDir Path home) throws Exception {
        Path bin = Files.createDirectories(home.resolve(".volta/bin/vendor/bin"));
        Files.writeString(bin.resolve("phpunit.bat"), "@echo another one\r\n");
        String realHome = System.getProperty("user.home");
        try {
            System.setProperty("user.home", home.toString());
            ToolLocator.reset();
            assertThat(ToolLocator.resolve("vendor/bin/phpunit")).isEqualTo("vendor/bin/phpunit");
        } finally {
            System.setProperty("user.home", realHome);
            ToolLocator.reset();
        }
    }

    /** A shim that starts node by its plain name, and a folder that holds a node of its own. */
    private static ProcessBuilder shimIn(Path tmp, Path folder) throws Exception {
        Path bin = Files.createDirectories(tmp.resolve("global"));
        Files.writeString(bin.resolve("show.js"), "console.log('the real node');\n");
        Files.writeString(bin.resolve("server.cmd"), "@echo off\r\nSETLOCAL\r\nSET \"_prog=node\"\r\n\"%_prog%\"  \"%~dp0show.js\" %*\r\n");
        Files.createDirectories(folder);
        Files.writeString(folder.resolve("node.cmd"), "@echo off\r\necho the node of the folder\r\n");
        return ProcessSupport.startIn(ProcessSupport.builder(List.of(bin.resolve("server.cmd").toString())), folder.toFile())
                .redirectErrorStream(true);
    }

    private static String said(ProcessBuilder pb) throws Exception {
        Process p = pb.start();
        String out = new String(p.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        p.waitFor();
        return out.strip();
    }

    @Test
    @DisplayName("a tool started in a folder nobody was asked about does not run that folder's own node")
    void aStrangersNodeIsNotRun(@TempDir Path tmp) throws Exception {
        assumeTrue(System.getenv("CI") != null || new File(ToolLocator.resolve("node")).isAbsolute(), "no node here");
        ProcessBuilder pb = shimIn(tmp, tmp.resolve("clone"));
        assertThat(said(pb)).isEqualTo("the real node");
        // the fixture bites: without the limit cmd.exe takes the folder's
        pb.environment().remove(BatchCommand.NOT_IN_FOLDER);
        assertThat(said(pb)).isEqualTo("the node of the folder");
    }

    @Test
    @DisplayName("a program in a folder named with a comma, a semicolon or an equals sign starts")
    void aFolderWithSeparators(@TempDir Path tmp) throws Exception {
        for (String name : List.of("a,b", "a;b", "a=b")) {
            Path dir = Files.createDirectories(tmp.resolve(name));
            Files.writeString(dir.resolve("tool.cmd"), "@echo off\r\necho started\r\n");
            ProcessSupport.BoundedResult r = ProcessSupport.runBounded(List.of(dir.resolve("tool.cmd").toString()), tmp.toFile(), LIMIT);
            assertThat(r.stdout().strip()).as(name + " " + r.stderr()).isEqualTo("started");
        }
    }

    /** The two shapes npm has written its shims in: with {@code %*} on a line of its own, and inside a block. */
    private static final List<String> SHIMS = List.of(
            "@ECHO off\r\nSETLOCAL\r\nnode  \"%~dp0show.js\" %*\r\n",
            "@IF EXIST \"%~dp0\\node.exe\" (\r\n  \"%~dp0\\node.exe\"  \"%~dp0\\show.js\" %*\r\n) ELSE (\r\n"
                    + "  @SETLOCAL\r\n  node  \"%~dp0\\show.js\" %*\r\n)\r\n");

    @Test
    @DisplayName("every argument reaches the program behind a shim as it was given, and none of it is run")
    void argumentsArrive(@TempDir Path tmp) throws Exception {
        assumeTrue(System.getenv("CI") != null || new File(ToolLocator.resolve("node")).isAbsolute(), "no node here");
        // R&D: the folder of a program is read by cmd.exe as well
        Path dir = Files.createDirectories(tmp.resolve("R&D"));
        Files.writeString(dir.resolve("show.js"),
                "for (const a of process.argv.slice(2)) console.log('[' + a + ']');\n");
        List<String> args = List.of("plain", "a b", "", "x|y", "a&b", "a&echo>canary", "^name$", "(two)", "a)b",
                "a\"b", "a\"&echo>canary", "a \"&echo>canary", "a\\\"b", "%OS%", "100%", "%%OS%%", "!OS!", "C:\\dir\\",
                "C:\\R&D\\", "C:\\R & D\\", "a &echo>canary& \\", "a \"&echo>canary& \\\\", "--filter=^adds \\(two\\)$", "<in>", "last");
        StringBuilder expected = new StringBuilder();
        args.forEach(a -> expected.append('[').append(a).append("]\n"));
        for (String shim : SHIMS) {
            Path cmd = dir.resolve("show.cmd");
            Files.writeString(cmd, shim);
            List<String> command = new java.util.ArrayList<>(List.of(cmd.toString()));
            command.addAll(args);
            ProcessSupport.BoundedResult r = ProcessSupport.runBounded(command, dir.toFile(), LIMIT);
            assertThat(r.stdout().replace("\r\n", "\n")).as(r.stderr()).isEqualTo(expected.toString());
            assertThat(dir.resolve("canary")).doesNotExist();
        }
    }
}
