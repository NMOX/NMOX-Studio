package org.nmox.studio.core.process;

import java.io.File;
import java.nio.file.Files;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.LongSupplier;
import org.openide.util.BaseUtilities;

/**
 * Finds developer tools when the IDE was launched from Finder or the
 * Dock, where macOS hands GUI apps a bare PATH (/usr/bin:/bin:...)
 * that contains neither node, npm nor git. Terminal launches never hit
 * this, which is exactly why it ships broken so often.
 *
 * Two jobs:
 *  - resolve a command name to an absolute path by scanning the real
 *    PATH plus every common toolchain install location (Homebrew on
 *    both architectures, nvm, volta, fnm, asdf, MacPorts)
 *  - provide the augmented PATH so child processes (npm scripts that
 *    spawn node, npx that spawns installed tools) resolve too
 */
public final class ToolLocator {

    private static final Map<String, String> FOUND = new ConcurrentHashMap<>();
    /**
     * Names that were not found, and when (3.24.29). A miss is right to
     * remember while somebody types and wrong a moment later: a person was
     * told to install Node, did, pressed Run and got the same error until
     * the IDE was started again. So it counts for {@link #MISS_COUNTS} only.
     */
    private static final Map<String, Long> MISSED = new ConcurrentHashMap<>();
    private static volatile Path path;

    /** How long an answer counts that the next install can make wrong. */
    static final long MISS_COUNTS = 3_000_000_000L;
    /** What time it is, in {@link System#nanoTime} 's terms; a test sets its own. */
    static LongSupplier clock = System::nanoTime;

    /** The search path as it was made, and when: an installer may make a folder that was not there. */
    private record Path(String value, long made) {
    }

    /** What a tool is looked for as beside its bare name, off Windows. */
    private static final List<String> SUFFIXES = List.of(".exe", ".cmd");

    /**
     * What a tool is called on Windows, in the order looked for: a native
     * program, npm's shim, and the batch file that Gradle, Composer, Mix
     * and Flutter ship beside a Unix script.
     */
    private static final List<String> WINDOWS_SUFFIXES = List.of(".exe", ".cmd", ".bat");

    /** The endings Windows starts a file by. A file with none of them is not a program there. */
    private static final List<String> WINDOWS_PROGRAMS = List.of(".exe", ".cmd", ".bat", ".com");

    private ToolLocator() {
    }

    /**
     * Resolves a command to an absolute path if it can be found in the
     * augmented search path; otherwise returns the name unchanged and
     * lets the OS try (and report) it.
     */
    public static String resolve(String command) {
        if (command.contains(File.separator) || command.indexOf('/') >= 0) {
            // already a path, on Windows with either stroke: a project's own
            // tool was looked for beneath every folder of the PATH before it
            return command;
        }
        String known = FOUND.get(command);
        if (known != null && new File(known).isFile()) {
            return known; // and not one that was removed since, as an old Node is by its version manager
        }
        Long missed = MISSED.get(command);
        if (missed != null && clock.getAsLong() - missed < MISS_COUNTS) {
            return command;
        }
        File found = lookFor(command);
        if (found == null) {
            MISSED.put(command, clock.getAsLong());
            return command;
        }
        MISSED.remove(command);
        FOUND.put(command, found.getAbsolutePath());
        return found.getAbsolutePath();
    }

    /** Whether there is such a program now, or was within the last seconds. */
    public static boolean isThere(String command) {
        return new File(resolve(command)).isAbsolute();
    }

    private static File lookFor(String name) {
        if (name.equals("python3") && BaseUtilities.isWindows()) {
            File python = windowsPython(searchDirs(), pythonHomes(System.getenv()));
            if (python != null) {
                return python;
            }
        }
        for (String dir : searchDirs()) {
            File found = foundIn(new File(dir), name);
            if (found != null) {
                return found;
            }
        }
        return null;
    }

    /**
     * What {@code python3} means on Windows (2026-12-27). It is a Unix name:
     * python.org's installer leaves {@code python.exe} and nothing called
     * {@code python3}, and unless a box is ticked it puts neither on the
     * PATH. What Windows has under both names is an empty file that opens
     * the Store, so the first name on the PATH answered "Python was not
     * found" with Python installed (measured on a runner).
     *
     * <p>So: a {@code python3} that is a real file, wherever on the PATH;
     * then a real {@code python.exe}, but not one in a folder an old Python 2
     * calls its own; then the newest in the places the installer uses. With
     * none of these the answer is null and the empty file stays the answer:
     * the Store's own Python is started by just such a file.
     */
    static File windowsPython(List<String> path, List<File> homes) {
        for (String name : List.of("python3", "python")) {
            for (String dir : path) {
                File found = foundIn(new File(dir), name, true);
                if (found != null && found.length() > 0
                        && (name.equals("python3") || !new File(dir).getName().matches("(?i)python2\\d*"))) {
                    return found;
                }
            }
        }
        return homes.stream().filter(f -> f.getName().matches("(?i)python3\\d+(-(32|arm64))?"))
                .sorted(Comparator.comparingInt((File f) -> Integer.parseInt(f.getName().replaceAll("(?i)^python|-.*$", ""))).reversed())
                .map(f -> foundIn(f, "python", true)).filter(f -> f != null && f.length() > 0).findFirst().orElse(null);
    }

    /** The folders python.org's installer makes: for this person by default, or for everybody. */
    private static List<File> pythonHomes(Map<String, String> environment) {
        // a shell may spell Windows' variables its own way (Git Bash: PROGRAMFILES)
        Map<String, String> env = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);
        env.putAll(environment);
        List<File> homes = new ArrayList<>();
        for (File parent : new File[]{env.get("LOCALAPPDATA") == null ? null : new File(env.get("LOCALAPPDATA"), "Programs/Python"),
            env.get("ProgramFiles") == null ? null : new File(env.get("ProgramFiles"))}) {
            File[] made = parent == null ? null : parent.listFiles(File::isDirectory);
            if (made != null) {
                homes.addAll(Arrays.asList(made));
            }
        }
        return homes;
    }

    /**
     * {@code name} as it exists inside ONE search directory, or null.
     *
     * <p>The suffixes are the whole point and the reason this is a named
     * method rather than three lines inlined per caller. On Windows
     * nothing is executable under the bare name: native tools ship
     * {@code .exe} and npm ships {@code .cmd} shims, and the v1.42.0
     * Windows lane found that without the {@code .cmd} arm NO language
     * server was ever detected there. That fact had three homes — this
     * one, {@code LanguageServerCatalog.foundIn} and the rack's
     * {@code CommandDevice.toolOnPath} — and the rack's copy was missing
     * {@code .cmd}, so a console probing for an npm-shipped tool would
     * have greyed out on Windows while the editor found it. Nothing in
     * the fleet probes an npm shim today, so it was a latent trap rather
     * than a live bug; one home means it cannot become one.
     *
     * <p>Deliberately NOT cached: {@link #resolve} caches, and two
     * callers must see a tool the user just installed — the LSP health
     * panel re-checks right after its install flow, and a rack console
     * re-probes when its GO button is pressed.
     *
     * <p><b>On Windows the bare name is not a program</b> (2026-12-25). npm
     * writes every tool twice, {@code npm} (a script for a Unix shell) and
     * {@code npm.cmd}, and {@code File.canExecute()} is true there for
     * every file, so until then the script was the answer and its start
     * failed: "%1 is not a valid Win32 application" (error 193, measured
     * on a Windows runner with its own Node: npm and npx both).
     */
    public static File foundIn(File dir, String name) {
        return foundIn(dir, name, BaseUtilities.isWindows());
    }

    static File foundIn(File dir, String name, boolean windows) {
        File bare = new File(dir, name);
        if (isProgram(bare, windows)) {
            return bare;
        }
        for (String suffix : windows ? WINDOWS_SUFFIXES : SUFFIXES) {
            File shim = new File(dir, name + suffix);
            if (shim.isFile()) {
                return shim;
            }
        }
        return null;
    }

    /**
     * Whether this system can start {@code file}: a file with the execute
     * bit, and on Windows, which has no such bit, a file whose name ends as
     * a program's does. Every other question of this kind goes through
     * here: {@code canExecute()} alone says yes to every file on Windows
     * and to every folder elsewhere.
     */
    public static boolean isProgram(File file) {
        return isProgram(file, BaseUtilities.isWindows());
    }

    static boolean isProgram(File file, boolean windows) {
        if (!file.isFile()) {
            return false;
        }
        if (!windows) {
            return file.canExecute();
        }
        String name = file.getName().toLowerCase(Locale.ROOT);
        return WINDOWS_PROGRAMS.stream().anyMatch(name::endsWith);
    }

    /**
     * The first {@code name} in the search path that {@code usable} accepts,
     * or null: {@link #resolve} for a caller that must see what is there
     * NOW and may pass over one that is there and would not work. Nothing
     * is remembered.
     */
    public static File look(String name, java.util.function.Predicate<File> usable) {
        for (String dir : searchDirs()) {
            File found = foundIn(new File(dir), name);
            if (found != null && usable.test(found)) {
                return found.getAbsoluteFile();
            }
        }
        return null;
    }

    /** A command list with its executable resolved. */
    public static List<String> resolveCommand(List<String> command) {
        if (command.isEmpty()) {
            return command;
        }
        List<String> resolved = new ArrayList<>(command);
        resolved.set(0, resolve(command.get(0)));
        return resolved;
    }

    /** PATH including every toolchain dir that exists on this machine. */
    public static String augmentedPath() {
        Path made = path;
        if (made == null || clock.getAsLong() - made.made() >= MISS_COUNTS) {
            made = new Path(String.join(File.pathSeparator, searchDirs()), clock.getAsLong());
            path = made;
        }
        return made.value();
    }

    /**
     * The folders a tool is looked for in, and only those, where
     * {@code -J-Dnmox.tools.list} names a file with one in each line. It is
     * read each time, so a journey can take Node from this computer and give
     * it back while the app runs; the PATH alone would not do, because the
     * usual places are searched too. A name that is not in them is still left
     * to the system, and it may be on the PATH: what must not be started
     * asks {@link #isThere} first.
     */
    private static List<String> onlyThese() {
        String list = System.getProperty("nmox.tools.list");
        try {
            return list == null ? null : org.nmox.studio.core.util.BoundedReads.readLines(java.nio.file.Path.of(list)).stream()
                    .filter(dir -> !dir.isBlank() && new File(dir).isDirectory()).toList();
        } catch (IOException unreadable) {
            return List.of();
        }
    }

    private static List<String> searchDirs() {
        List<String> only = onlyThese();
        if (only != null) {
            return only;
        }
        Set<String> dirs = new LinkedHashSet<>();
        String envPath = System.getenv("PATH");
        if (envPath != null) {
            dirs.addAll(Arrays.asList(envPath.split(File.pathSeparator)));
        }
        String home = System.getProperty("user.home");
        // Homebrew (Apple Silicon, Intel), MacPorts, common Linux
        dirs.add("/opt/homebrew/bin");
        dirs.add("/usr/local/bin");
        dirs.add("/opt/local/bin");
        dirs.add("/usr/bin");
        dirs.add("/bin");
        // version managers: newest node first where versioned
        addNewestVersionDir(dirs, new File(home, ".nvm/versions/node"), "bin");
        dirs.add(home + "/.volta/bin");
        addNewestVersionDir(dirs, new File(home, ".fnm/node-versions"), "installation/bin");
        addNewestVersionDir(dirs, new File(home, ".asdf/installs/nodejs"), "bin");
        dirs.add(home + "/.asdf/shims");
        dirs.add(home + "/.local/bin");
        // web-capable toolchains beyond the usual suspects
        dirs.add(home + "/.dotnet");
        dirs.add("/usr/local/share/dotnet");
        dirs.add(home + "/.pub-cache/bin");
        dirs.add("/opt/homebrew/opt/dart/libexec/bin");
        dirs.add(home + "/.ghcup/bin");
        dirs.add(home + "/.opam/default/bin");
        // language-server install homes
        dirs.add(home + "/.dotnet/tools");                           // csharp-ls, fsautocomplete
        dirs.add(home + "/Library/Application Support/Coursier/bin"); // metals (macOS)
        dirs.add(home + "/.local/share/coursier/bin");               // metals (Linux)
        dirs.add(home + "/.cabal/bin");                              // haskell-language-server
        dirs.add(home + "/.mix/escripts");                           // elixir escripts
        dirs.add(home + "/.juliaup/bin");                            // julia
        // polyglot toolchains
        dirs.add(home + "/.cargo/bin");                              // rust
        dirs.add("/usr/local/go/bin");                               // go
        dirs.add(home + "/go/bin");                                  // go installs
        dirs.add(home + "/.rbenv/shims");                            // ruby
        dirs.add(home + "/.pyenv/shims");                            // python
        dirs.add(home + "/.composer/vendor/bin");                    // php
        dirs.add(home + "/.config/composer/vendor/bin");
        dirs.add(home + "/.sdkman/candidates/java/current/bin");     // java
        dirs.add(home + "/.sdkman/candidates/maven/current/bin");
        dirs.add(home + "/.sdkman/candidates/gradle/current/bin");

        if (BaseUtilities.isWindows()) {
            dirs.addAll(windowsDirs(System.getenv()));
        }

        List<String> existing = new ArrayList<>();
        for (String d : dirs) {
            if (d != null && !d.isBlank() && new File(d).isDirectory()) {
                existing.add(d);
            }
        }
        return existing;
    }

    /**
     * Where the installers of Windows put a program. They write the PATH of
     * the next program that starts; this one keeps the PATH it was started
     * with, so a tool installed beside it is looked for where it went.
     */
    static List<String> windowsDirs(Map<String, String> environment) {
        Map<String, String> env = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);
        env.putAll(environment);
        List<String> dirs = new ArrayList<>();
        for (String[] of : new String[][]{
            {"ProgramFiles", "nodejs", "Git\\cmd", "Go\\bin", "GitHub CLI", "CMake\\bin", "LLVM\\bin", "dotnet", "Docker\\Docker\\resources\\bin"},
            {"APPDATA", "npm"},
            {"LOCALAPPDATA", "Microsoft\\WinGet\\Links", "Programs\\nodejs"},
            {"USERPROFILE", "scoop\\shims", ".cargo\\bin", "go\\bin", ".bun\\bin", ".deno\\bin"},
            {"ProgramData", "chocolatey\\bin"}}) {
            String home = env.get(of[0]);
            for (int i = 1; home != null && i < of.length; i++) {
                dirs.add(home + "\\" + of[i]);
            }
        }
        return dirs;
    }

    /** Adds versionsRoot/&lt;newest&gt;/suffix if such a directory exists. */
    private static void addNewestVersionDir(Set<String> dirs, File versionsRoot, String suffix) {
        File[] versions = versionsRoot.listFiles(File::isDirectory);
        if (versions == null || versions.length == 0) {
            return;
        }
        Arrays.sort(versions, Comparator.comparing(File::getName).reversed());
        for (File version : versions) {
            File bin = new File(version, suffix);
            if (bin.isDirectory()) {
                dirs.add(bin.getAbsolutePath());
                return;
            }
        }
    }

    /**
     * Forgets every name that was looked for and not found, and the search
     * path, so the next question looks again at once: for a caller that
     * knows the answer may have changed, as after an install this product
     * ran. What was found stays remembered while it is there.
     */
    public static void forgetMisses() {
        MISSED.clear();
        path = null;
    }

    /** Test hook: forget cached lookups (the filesystem changed). */
    static void reset() {
        FOUND.clear();
        forgetMisses();
    }
}
