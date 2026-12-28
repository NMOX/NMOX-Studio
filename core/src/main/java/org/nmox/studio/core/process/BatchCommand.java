package org.nmox.studio.core.process;

import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import org.nmox.studio.core.spi.TrustGate;
import org.openide.util.BaseUtilities;

/**
 * A command line whose program is a Windows batch file, written so that
 * every argument arrives as it was given.
 *
 * <p>Windows starts a {@code .cmd} or {@code .bat} through {@code cmd.exe},
 * which reads the whole line again as its own language. The JDK quotes an
 * argument only for a space in it. Measured on a Windows runner, through
 * the shim npm writes: {@code x|y} started a program called {@code y},
 * {@code ^name$} arrived as {@code name$}, {@code %OS%} as
 * {@code Windows_NT}, and a program under a folder called {@code R&D} was
 * not found. The names of a project's files and tests are such arguments,
 * and whoever wrote the project chose them.
 *
 * <p>So what cmd.exe would read is put in quotes here, and the JDK passes a
 * word that is already quoted through as it is. Inside quotes only two
 * things still mean something: a quote, which is doubled (cmd.exe and the
 * program's own reading of its line both take that as one), and {@code %},
 * which is written {@code %%cd:~,%}, an empty expansion that leaves one.
 *
 * <p><b>What no quoting can do.</b> A line break ends the line: cmd.exe
 * drops it and everything after it, and runs none of it (measured). A
 * {@code %name%} in the PROGRAM's own path is expanded. And a batch file
 * that hands its arguments on with {@code CALL} has them read once more.
 *
 * <p><b>Where a batch file looks for a program</b> is the other half
 * ({@link #looksInFolder}). cmd.exe looks for a plain name in the folder it
 * was started in before the PATH, and npm's shims start {@code node} by its
 * plain name. A language server that only reads is started in a clone
 * nobody was asked about, so the clone's own {@code node.cmd} would have
 * run.
 */
public final class BatchCommand {

    /** What cmd.exe reads as syntax. The brackets: a shim that uses its arguments inside a block ends it at one. */
    private static final String SYNTAX = "&|<>()^%\"";

    /** What ends the program's name for cmd.exe, beside a space, which the JDK quotes for. */
    private static final String ENDS_A_NAME = ",;=";

    /** Set to anything, it keeps cmd.exe, and node's own search, from looking in the current folder for a plain name. */
    static final String NOT_IN_FOLDER = "NoDefaultCurrentDirectoryInExePath";

    private BatchCommand() {
    }

    /**
     * {@code command} as it must be handed to {@code ProcessBuilder}: itself,
     * unless this is Windows and its program, already resolved, is a batch
     * file. For the start only, never for showing.
     */
    public static List<String> toStart(List<String> command) {
        return toStart(command, BaseUtilities.isWindows());
    }

    static List<String> toStart(List<String> command, boolean windows) {
        if (!windows || command.isEmpty() || !isBatch(command.get(0))) {
            return command;
        }
        List<String> out = new ArrayList<>(command.size());
        String program = command.get(0);
        out.add(named(program));
        for (String arg : command.subList(1, command.size())) {
            out.add(has(arg, SYNTAX) ? quoted(arg) : arg);
        }
        return out;
    }

    /**
     * {@code command} with a program that is named by a path from the folder
     * it starts in, {@code ./vendor/bin/phpunit}, as the file Windows can
     * start (3.23.4). Elsewhere the name is read in the child's folder and
     * this changes nothing. Windows reads it in the folder of the IDE, and
     * would not start it where it lies either: Composer writes a Unix script
     * under that name and a {@code phpunit.bat} beside it. So Test, Format and
     * Type Check in a PHP project said the tool was not found while it lay
     * there (measured on a Windows runner, in the assembled app).
     */
    static List<String> ofFolder(List<String> command, File folder, boolean windows) {
        if (!windows || command.isEmpty()) {
            return command;
        }
        String program = command.get(0).replace("\"", ""); // in quotes, if it has been through toStart
        if (new File(program).isAbsolute() || program.startsWith("/") || program.startsWith("\\")
                || program.indexOf('/') < 0 && program.indexOf('\\') < 0) {
            return command;
        }
        File found = ToolLocator.foundIn(folder, program, true);
        if (found == null) {
            return command;
        }
        List<String> out = new ArrayList<>(command);
        String file = found.toPath().toAbsolutePath().normalize().toString();
        if (isBatch(program)) {
            // its arguments have been quoted once already; the folder it lies in is new here
            out.set(0, named(file));
            return out;
        }
        out.set(0, file);
        return toStart(out, true);
    }

    /** A batch file's path as cmd.exe reads all of it. */
    private static String named(String program) {
        return has(program, SYNTAX) || has(program, ENDS_A_NAME) ? '"' + program + '"' : program;
    }

    /**
     * Whether a batch file started in {@code folder} may take a program
     * from it: only where the person was asked about that folder and said
     * yes. There it stays as Windows has it, because a script that starts
     * the {@code gradlew} beside it by its plain name is ordinary.
     *
     * @param program the program as it is started, in quotes or not
     */
    static boolean looksInFolder(String program, File folder, boolean windows, TrustGate gate) {
        if (!windows || !isBatch(program)) {
            return true;
        }
        // git is not asked about: the answer is found by starting git
        return !nameOf(program).startsWith("git.") && gate != null && gate.mayStart(folder);
    }

    /** Puts {@link #looksInFolder}'s answer in the environment {@code pb} starts with; a later folder's answer replaces it. */
    static void limitSearch(ProcessBuilder pb, File folder) {
        if (pb.command().isEmpty()) {
            return;
        }
        String inherited = System.getenv(NOT_IN_FOLDER);
        if (!looksInFolder(pb.command().get(0), folder, BaseUtilities.isWindows(), TrustGate.find())) {
            ProcessSupport.setVariable(pb.environment(), NOT_IN_FOLDER, "1");
        } else if (inherited == null) {
            pb.environment().remove(NOT_IN_FOLDER);
        } else {
            ProcessSupport.setVariable(pb.environment(), NOT_IN_FOLDER, inherited);
        }
    }

    private static boolean isBatch(String program) {
        String name = nameOf(program);
        return name.endsWith(".cmd") || name.endsWith(".bat");
    }

    /** The file's name as Windows compares it: no quotes, any letter case, and without the dots and spaces it drops from the end. */
    private static String nameOf(String program) {
        String path = program.replace("\"", "");
        int end = path.length();
        while (end > 0 && (path.charAt(end - 1) == '.' || path.charAt(end - 1) == ' ')) {
            end--;
        }
        path = path.substring(0, end);
        return path.substring(Math.max(path.lastIndexOf('/'), path.lastIndexOf('\\')) + 1).toLowerCase(Locale.ROOT);
    }

    private static boolean has(String word, String any) {
        return word.chars().anyMatch(c -> any.indexOf(c) >= 0);
    }

    private static String quoted(String arg) {
        StringBuilder out = new StringBuilder(arg.length() + 8).append('"');
        int backslashes = 0;
        for (int i = 0; i < arg.length(); i++) {
            char c = arg.charAt(i);
            if (c == '\\') {
                backslashes++;
                out.append(c);
                continue;
            }
            switch (c) {
                // backslashes before a quote are read as escapes: each is doubled
                case '"' -> out.append("\\".repeat(backslashes)).append("\"\"");
                case '%' -> out.append("%%cd:~,%");
                default -> out.append(c);
            }
            backslashes = 0;
        }
        return out.append("\\".repeat(backslashes)).append('"').toString();
    }
}
