package org.nmox.studio.core.process;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import org.nmox.studio.core.util.BoundedReads;
import org.openide.util.BaseUtilities;

/**
 * The Python of a project. A project with a virtual environment has its
 * packages there, and the system's {@code python3} answers "No module named
 * django" to the very command that works in the person's terminal, where the
 * environment is active (F4 of {@code dx-plan-3.25.md}).
 *
 * <p>So a command that names Python, pip or pytest plainly is given the
 * program of that name from the project's {@code .venv} or {@code venv}. Every
 * other command stays what it is: an active environment would put all of its
 * programs in front, and a project may not choose what {@code git} is.
 *
 * <p>The folder one up is looked at too, for {@code backend/} beside a shared
 * {@code .venv}, and each only where the person trusts it: what lies in it is
 * a program somebody else may have put there.
 */
public final class ProjectPython {

    private static final Set<String> PROGRAMS = Set.of("python", "python3", "pip", "pip3", "pytest");
    private static final List<String> FOLDERS = List.of(".venv", "venv");

    private ProjectPython() {
    }

    /** That command as the project means it, started in {@code dir}. Reads the disk: never on the event thread. */
    public static List<String> inPlaceOf(List<String> command, File dir) {
        if (command.isEmpty() || dir == null || !PROGRAMS.contains(command.get(0))) {
            return command;
        }
        String program = command.get(0);
        File own = find(program, dir);
        List<String> named = new ArrayList<>(command);
        if (own != null) {
            named.set(0, own.getPath());
            return named;
        }
        // uv makes an environment without pip, and the system's would install beside it: Python itself says what is missing
        File python = program.startsWith("python") ? null : find("python3", dir);
        if (python == null) {
            return command;
        }
        named.set(0, program.startsWith("pip") ? "pip" : program);
        named.addAll(0, List.of(python.getPath(), "-m"));
        return named;
    }

    /** The project's own {@code python}, {@code pip} or {@code pytest}, or null. */
    public static File find(String program, File dir) {
        return find(program, dir, BaseUtilities.isWindows());
    }

    static File find(String program, File dir, boolean windows) {
        File here = dir.getAbsoluteFile();
        for (File folder : here.getParentFile() == null ? List.of(here) : List.of(here, here.getParentFile())) {
            for (String name : FOLDERS) {
                File home = new File(folder, name);
                // pyvenv.cfg is what makes a folder an environment to Python itself
                if (new File(home, "pyvenv.cfg").isFile()) {
                    File found = in(home, program, windows);
                    if (found != null && FolderTrust.find().mayStart(folder)) {
                        return found;
                    }
                }
            }
        }
        return null;
    }

    /**
     * The command for a terminal that gives this Python a package. It names
     * the very Python that was asked: a terminal's {@code python3} can be
     * another one, and on Windows the one we found need not be on its path at
     * all. An environment that uv made has no pip, so uv is asked (3.24.36);
     * one that somebody else made without it is given it first.
     */
    public static String installs(String packageName, String python, boolean managed, boolean windows) {
        boolean spaced = python.indexOf(' ') >= 0;
        String program = spaced ? '"' + python + '"' : python;
        File programs = new File(python).getParentFile();
        String start = (spaced && windows ? "& " : "") + program + " -m ";
        File settings = programs == null ? null : new File(programs.getParentFile(), "pyvenv.cfg");
        if (settings != null && settings.isFile() && in(programs.getParentFile(), "pip3", windows) == null) {
            return madeByUv(settings) ? "uv pip install --python " + program + " " + packageName
                    // the PowerShell that Windows brings knows no &&
                    : start + "ensurepip " + (windows ? ";" : "&&") + " " + start + "pip install " + packageName;
        }
        return start + "pip install "
                + (managed ? "--user --break-system-packages " : "") + packageName;
    }

    private static boolean madeByUv(File settings) {
        try {
            return BoundedReads.readLines(settings.toPath()).stream().anyMatch(line -> line.replace(" ", "").startsWith("uv="));
        } catch (IOException unreadable) {
            return false;
        }
    }

    /**
     * Whether a package manager owns this Python, as Homebrew and Ubuntu do:
     * pip refuses to install into one unless told to. Said by a file beside its
     * library, which an environment does not have.
     */
    public static boolean isManaged(String python) {
        try {
            Path program = Path.of(python).toRealPath();
            Path home = program.getParent().getParent();
            return !new File(new File(python).getParentFile().getParentFile(), "pyvenv.cfg").isFile()
                    && Files.isRegularFile(home.resolve("lib").resolve(program.getFileName()).resolve("EXTERNALLY-MANAGED"));
        } catch (IOException | RuntimeException nowhere) {
            return false;
        }
    }

    /** Windows has {@code Scripts} and no {@code python3}. */
    private static File in(File home, String program, boolean windows) {
        File programs = new File(home, windows ? "Scripts" : "bin");
        String plain = program.replace("3", "");
        for (String name : windows ? List.of(program + ".exe", plain + ".exe") : List.of(program, plain)) {
            File found = new File(programs, name);
            if (found.isFile()) {
                return found;
            }
        }
        return null;
    }
}
