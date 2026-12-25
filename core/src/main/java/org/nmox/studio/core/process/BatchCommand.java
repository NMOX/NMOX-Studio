package org.nmox.studio.core.process;

import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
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
 * <p><b>Two things no quoting can do.</b> A line break ends the line:
 * cmd.exe drops it and everything after it, and runs none of it (measured).
 * And a {@code %name%} in the PROGRAM's own path is expanded.
 */
public final class BatchCommand {

    /** What cmd.exe reads as syntax. The brackets: a shim that uses its arguments inside a block ends it at one. */
    private static final String SYNTAX = "&|<>()^%\"";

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
        out.add(hasSyntax(program) ? '"' + program + '"' : program);
        for (String arg : command.subList(1, command.size())) {
            out.add(hasSyntax(arg) ? quoted(arg) : arg);
        }
        return out;
    }

    private static boolean isBatch(String program) {
        String name = new File(program).getName().toLowerCase(Locale.ROOT);
        return name.endsWith(".cmd") || name.endsWith(".bat");
    }

    private static boolean hasSyntax(String word) {
        return word.chars().anyMatch(c -> SYNTAX.indexOf(c) >= 0);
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
