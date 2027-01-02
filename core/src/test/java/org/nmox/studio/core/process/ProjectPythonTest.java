package org.nmox.studio.core.process;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.nmox.studio.core.trust.TrustRule;

import static org.assertj.core.api.Assertions.assertThat;

/** A Python project runs on its own environment, where its packages are. */
class ProjectPythonTest {

    @TempDir
    Path work;
    private Path project;

    @BeforeEach
    void trusted() throws Exception {
        project = Files.createDirectories(work.resolve("shop"));
        assertThat(TrustRule.trust(project.toFile())).isTrue();
    }

    private static Path environment(Path folder, String name, String... programs) throws IOException {
        Path home = Files.createDirectories(folder.resolve(name));
        Files.writeString(home.resolve("pyvenv.cfg"), "home = /usr/bin\n");
        for (String program : programs) {
            Path file = home.resolve(program);
            Files.createDirectories(file.getParent());
            Files.writeString(file, "");
        }
        return home;
    }

    private String found(String program, Path dir, boolean windows) {
        File own = ProjectPython.find(program, dir.toFile(), windows);
        return own == null ? null : work.relativize(own.toPath()).toString().replace('\\', '/');
    }

    @Test
    @DisplayName(".venv before venv, and only a folder Python itself calls an environment")
    void which() throws Exception {
        assertThat(found("python3", project, false)).isNull();
        Files.createDirectories(project.resolve("venv/bin"));
        Files.writeString(project.resolve("venv/bin/python3"), "");
        assertThat(found("python3", project, false)).as("no pyvenv.cfg").isNull();
        environment(project, "venv", "bin/python3");
        assertThat(found("python3", project, false)).isEqualTo("shop/venv/bin/python3");
        environment(project, ".venv", "bin/python", "bin/pip");
        assertThat(found("python3", project, false)).as("an environment may have the plain name only").isEqualTo("shop/.venv/bin/python");
        assertThat(found("pip3", project, false)).isEqualTo("shop/.venv/bin/pip");
        assertThat(found("pytest", project, false)).as("not installed there").isNull();
    }

    @Test
    @DisplayName("a package is installed into this very Python: by its own pip, and by uv where uv left pip out")
    void installs() throws Exception {
        String with = environment(project, ".venv", "bin/python3", "bin/pip").resolve("bin/python3").toString();
        assertThat(ProjectPython.installs("debugpy", with, false, false)).isEqualTo(with + " -m pip install debugpy");
        Path bare = environment(project, "venv", "bin/python3");
        String without = bare.resolve("bin/python3").toString();
        assertThat(ProjectPython.installs("debugpy", without, false, false)).as("made with --without-pip")
                .isEqualTo(without + " -m ensurepip && " + without + " -m pip install debugpy");
        Files.writeString(bare.resolve("pyvenv.cfg"), "home = /usr/bin\nuv = 0.9.1\n");
        assertThat(ProjectPython.installs("debugpy", without, false, false)).isEqualTo("uv pip install --python " + without + " debugpy");
        assertThat(ProjectPython.installs("debugpy", "/usr/bin/python3", true, false))
                .as("no environment").isEqualTo("/usr/bin/python3 -m pip install --user --break-system-packages debugpy");
        Path other = environment(Files.createDirectories(work.resolve("my shop")), "venv", "Scripts/python.exe");
        String spaced = other.resolve("Scripts/python.exe").toString();
        assertThat(ProjectPython.installs("debugpy", spaced, false, true))
                .isEqualTo("& \"" + spaced + "\" -m ensurepip ; & \"" + spaced + "\" -m pip install debugpy");
        Files.writeString(other.resolve("pyvenv.cfg"), "uv = 0.9.1\n");
        assertThat(ProjectPython.installs("debugpy", spaced, false, true)).isEqualTo("uv pip install --python \"" + spaced + "\" debugpy");
    }

    @Test
    @DisplayName("a Python that a package manager owns is known by the file beside its library, through a link too")
    void managed() throws Exception {
        Path bin = Files.createDirectories(work.resolve("usr/bin"));
        Path python = Files.writeString(bin.resolve("python3.13"), "");
        assertThat(ProjectPython.isManaged(python.toString())).isFalse();
        Files.writeString(Files.createDirectories(work.resolve("usr/lib/python3.13")).resolve("EXTERNALLY-MANAGED"), "[externally-managed]\n");
        assertThat(ProjectPython.isManaged(python.toString())).isTrue();
        assertThat(ProjectPython.isManaged("python3")).as("no folder to look beside").isFalse();
        if (!org.openide.util.BaseUtilities.isWindows()) {
            Path link = Files.createSymbolicLink(Files.createDirectories(work.resolve("opt/bin")).resolve("python3"), python);
            assertThat(ProjectPython.isManaged(link.toString())).isTrue();
            Path own = environment(project, ".venv", "bin/pip");
            Files.createSymbolicLink(own.resolve("bin/python3"), python);
            assertThat(ProjectPython.isManaged(own.resolve("bin/python3").toString())).as("an environment is the person's").isFalse();
        }
    }

    @Test
    @DisplayName("Windows keeps the programs in Scripts")
    void windows() throws Exception {
        environment(project, ".venv", "Scripts/python.exe", "Scripts/pytest.exe");
        assertThat(found("python3", project, true)).isEqualTo("shop/.venv/Scripts/python.exe");
        assertThat(found("pytest", project, true)).isEqualTo("shop/.venv/Scripts/pytest.exe");
        assertThat(found("python3", project, false)).isNull();
    }

    @Test
    @DisplayName("one folder up where the project is trusted, and never where nobody said yes")
    void above() throws Exception {
        Path backend = Files.createDirectories(project.resolve("backend"));
        environment(project, ".venv", "bin/python3");
        assertThat(found("python3", backend, false)).isEqualTo("shop/.venv/bin/python3");
        environment(work, ".venv", "bin/python3", "bin/pip");
        assertThat(found("pip", project, false)).as("the folder above the project was not asked about").isNull();
        Path clone = Files.createDirectories(work.resolve("clone"));
        environment(clone, ".venv", "bin/python3");
        assertThat(found("python3", clone, false)).as("a stranger's").isNull();
    }

    @Test
    @DisplayName("only Python's own programs are replaced, and only where they are named plainly")
    void whichCommands() throws Exception {
        environment(project, ".venv", "bin/python3", "bin/git", "Scripts/python.exe", "Scripts/git.exe");
        List<String> run = ProjectPython.inPlaceOf(List.of("python3", "-u", "manage.py"), project.toFile());
        assertThat(run.get(0)).contains(".venv");
        assertThat(run.subList(1, 3)).containsExactly("-u", "manage.py");
        for (List<String> as : List.of(List.of("git", "status"), List.of("/usr/bin/python3", "a.py"), List.of("npm", "test"), List.<String>of())) {
            assertThat(ProjectPython.inPlaceOf(as, project.toFile())).isSameAs(as);
        }
        assertThat(ProjectPython.inPlaceOf(List.of("python3"), null)).containsExactly("python3");
        List<String> pip = ProjectPython.inPlaceOf(List.of("pip3", "install", "-e", "."), project.toFile());
        assertThat(pip.get(0)).as("an environment without pip is not filled by the system's").contains(".venv");
        assertThat(pip.subList(1, pip.size())).containsExactly("-m", "pip", "install", "-e", ".");
        assertThat(ProjectPython.inPlaceOf(List.of("pytest"), project.toFile()).subList(1, 3)).containsExactly("-m", "pytest");
    }
}
