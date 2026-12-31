package org.nmox.studio.application;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import org.nmox.studio.core.process.ProcessSupport;
import org.nmox.studio.core.process.ToolLocator;
import org.openide.util.BaseUtilities;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The shell a script of ours runs in: the system's own, and on Windows the
 * one Git brings, which is the one git starts an editor with and the one a
 * build machine's {@code shell: bash} is. By its whole path: Windows looks in
 * its own folder before PATH, and a {@code bash.exe} there is another system's.
 */
final class GitShell {

    private GitShell() {
    }

    /** The whole path of {@code sh} or {@code bash}. */
    static String named(String shell) {
        if (!BaseUtilities.isWindows()) {
            return "/bin/" + shell;
        }
        File git = ToolLocator.look("git", found -> true);
        assertThat(git).as("git, which every build has").isNotNull();
        for (Path up = git.toPath().getParent(); up != null; up = up.getParent()) {
            if (Files.isRegularFile(up.resolve("usr/bin/sh.exe")) && Files.isRegularFile(up.resolve("bin/" + shell + ".exe"))) {
                return up.resolve("bin/" + shell + ".exe").toString(); // it puts Git's own programs on PATH, as git does
            }
        }
        throw new AssertionError("no " + shell + " beside " + git);
    }

    /** An environment of its own: nothing of the person's, and what a program cannot start without. */
    static void clean(Map<String, String> environment) {
        String system = System.getenv("SystemRoot");
        environment.clear();
        if (system == null) {
            environment.put("PATH", "/usr/bin:/bin");
        } else {
            environment.put("SystemRoot", system);
            environment.put("ComSpec", system + "\\System32\\cmd.exe");
            environment.put("PATHEXT", ".COM;.EXE;.BAT;.CMD");
            ProcessSupport.setVariable(environment, "PATH", system + "\\System32");
        }
    }
}
