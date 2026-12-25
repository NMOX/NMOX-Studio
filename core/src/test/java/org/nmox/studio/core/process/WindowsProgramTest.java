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

/**
 * What Windows starts when a folder holds a tool twice, as npm writes every
 * one: {@code tool}, a script for a Unix shell, and {@code tool.cmd}. Real
 * starts, because the defect was that the name found was not a program.
 */
@EnabledOnOs(OS.WINDOWS)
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
            System.out.println("MEASURED resolve(nmoxprobe) = " + ToolLocator.resolve("nmoxprobe"));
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
            System.out.println("MEASURED resolve(" + tool + ") = " + resolved);
            assertThat(new File(resolved)).as("%s is on this machine", tool).isAbsolute();
            ProcessSupport.BoundedResult r = ProcessSupport.runBounded(List.of(tool, "--version"), null, LIMIT);
            assertThat(r.exitCode()).as(r.toString()).isZero();
            assertThat(r.stdout().strip()).matches("\\d+\\.\\d+\\.\\d+.*");
        }
    }
}
