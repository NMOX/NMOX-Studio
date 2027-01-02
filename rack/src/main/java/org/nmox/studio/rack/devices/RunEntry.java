package org.nmox.studio.rack.devices;

import java.io.File;
import java.io.IOException;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.nmox.studio.core.util.BoundedReads;
import org.nmox.studio.rack.devices.ProjectInspector.ProjectKind;

/**
 * What starts a project whose tools have no word for "run" (ledger 160):
 * Python's first file, PHP's public folder, Go's program and Bun's script. One table for the two that
 * ask, IGNITION on the rack and the toolbar's Run, so they start the same
 * thing. They differ only where nothing is there: IGNITION starts the
 * customary name and the tool's own error says it is missing, the toolbar
 * says what it looked for.
 */
public final class RunEntry {

    /** Django's own. Flask projects had a file of that name too, and it starts nothing by itself. */
    private static final String DJANGO = "manage.py";
    /** A Python project's first file, the one that wins first. */
    private static final List<String> PYTHON = List.of("main.py", "app.py", "src/main.py");
    /** The script that starts a page, the one that wins first. */
    private static final List<String> SCRIPTS = List.of("dev", "start", "serve");

    private RunEntry() {
    }

    /** Whether {@code dir} holds something for this kind's command to start; true for a kind that is not in the table. */
    public static boolean isThere(File dir, ProjectKind kind) {
        return switch (kind) {
            case PYTHON -> isDjango(dir) || PYTHON.stream().anyMatch(name -> new File(dir, name).isFile());
            case BUN -> script(dir) != null;
            case PHP -> new File(dir, "public").isDirectory() || new File(dir, "index.php").isFile();
            case GO -> goProgram(dir) != null;
            default -> true;
        };
    }

    /**
     * Django's server, or the first of the three files that is there, else {@code main.py}.
     * {@code -u}, because python keeps what it prints to a pipe until its
     * buffer is full: a server's address would come when it ends (v1.37.0).
     */
    public static List<String> python(File dir) {
        return isDjango(dir) ? List.of("python3", "-u", DJANGO, "runserver")
                : List.of("python3", "-u", PYTHON.stream().filter(name -> new File(dir, name).isFile()).findFirst().orElse("main.py"));
    }

    private static boolean isDjango(File dir) {
        return read(new File(dir, DJANGO)).toLowerCase(Locale.ROOT).contains("django");
    }

    /** Bun starts the script a project of Node's would start; where it has none, {@code start}, and bun says that it is missing. */
    public static List<String> bun(File dir) {
        String script = script(dir);
        return List.of("bun", "run", script == null ? "start" : script);
    }

    private static String script(File dir) {
        return SCRIPTS.stream().filter(name -> ProjectInspector.hasScript(dir, name)).findFirst().orElse(null);
    }

    /**
     * PHP's own server. The composer-era layout serves the public/ docroot;
     * a bare tree serves from the project root.
     *
     * @param port a free one, which the caller looked for
     */
    public static List<String> php(File dir, int port) {
        String address = "127.0.0.1:" + port;
        return new File(dir, "public").isDirectory()
                ? List.of("php", "-S", address, "-t", "public")
                : List.of("php", "-S", address);
    }

    /**
     * Go's program: the module's own folder, or the one under {@code cmd},
     * which is where a module that is a library too keeps it. Where nothing
     * is found the folder itself, and go says what is wrong with it.
     */
    public static List<String> go(File dir) {
        String program = goProgram(dir);
        return List.of("go", "run", program == null ? "." : program);
    }

    /** {@code .}, {@code ./cmd/<name>}, or null; of several under cmd the one that is named like the module or its folder. */
    private static String goProgram(File dir) {
        if (isGoProgram(dir)) {
            return ".";
        }
        File[] under = new File(dir, "cmd").listFiles(RunEntry::isGoProgram);
        if (under == null || under.length == 0) {
            return null;
        }
        List<String> names = Arrays.stream(under).map(File::getName).sorted().toList();
        String module = names.size() == 1 ? null : moduleName(dir);
        String one = names.size() == 1 ? names.get(0) : names.stream()
                .filter(name -> name.equals(module) || name.equals(dir.getName())).findFirst().orElse(null);
        return one == null ? null : "./cmd/" + one;
    }

    /**
     * Every file of a folder is of one package, so the first that is built says
     * it. One that is built only on demand speaks for nobody: a program to run
     * by hand ({@code ignore}), mage's tasks, the list of a module's tools.
     */
    private static boolean isGoProgram(File folder) {
        File[] files = folder.listFiles(f -> f.getName().endsWith(".go") && !f.getName().endsWith("_test.go") && f.isFile());
        if (files == null) {
            return false;
        }
        Arrays.sort(files);
        for (File file : files) {
            String text = read(file);
            Matcher clause = PACKAGE.matcher(text);
            if (!IGNORED.matcher(text).find() && clause.find()) {
                return clause.group(1).equals("main");
            }
        }
        return false;
    }

    private static final Pattern PACKAGE = Pattern.compile("(?m)^package[ \\t]+(\\w+)");
    private static final Pattern IGNORED = Pattern.compile("(?m)^//go:build[ \\t]+(?:ignore|mage|tools?)[ \\t\\r]*$");

    /** The last word of the module's path, without the {@code /v2} of a later version. Looked for word by word: the line is a clone's. */
    private static String moduleName(File dir) {
        for (String line : read(new File(dir, "go.mod")).split("\n")) {
            if (line.startsWith("module ") || line.startsWith("module\t")) {
                String path = line.substring("module".length()).split("//", 2)[0].strip();
                int slash = path.lastIndexOf('/');
                if (slash > 0 && VERSION.matcher(path.substring(slash + 1)).matches()) {
                    path = path.substring(0, slash);
                }
                return path.substring(path.lastIndexOf('/') + 1);
            }
        }
        return null;
    }

    private static final Pattern VERSION = Pattern.compile("v\\d+");

    private static String read(File file) {
        try {
            return BoundedReads.read(file.toPath());
        } catch (IOException unreadable) {
            return "";
        }
    }
}
