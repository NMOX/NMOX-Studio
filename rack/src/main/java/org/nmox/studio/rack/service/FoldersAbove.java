package org.nmox.studio.rack.service;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.concurrent.ConcurrentHashMap;
import java.util.prefs.BackingStoreException;
import java.util.prefs.Preferences;
import org.nmox.studio.rack.service.WorkspaceTrust.Above;

/**
 * What lies ABOVE a trusted project that a tool started in it would take a
 * program from, or settings that name one, and what the person has allowed
 * of it (3.23.0).
 *
 * <p>Most build tools do not stop at the folder they are started in. They
 * walk up from it until they find what they look for, or up to the root of
 * the disk. Until 3.23.0 a yes to a project therefore let in whatever a
 * stranger had left in a folder around it: measured with the tools
 * themselves, {@code npx prettier} ran the {@code node_modules/.bin} of the
 * folder above, {@code cargo build} its {@code .cargo/config.toml}'s
 * compiler wrapper and {@code mvn validate} its {@code .mvn/jvm.config}.
 *
 * <p>So before a tool starts in a trusted folder, each folder above the
 * trusted one is looked at for the names in {@link #NAMES}. The home folder,
 * the default workspace and everything above home are gone past
 * ({@link WorkspaceTrust#neverOffered}): the first two are the person's own,
 * and nothing above home is ever asked about.
 *
 * <p><b>A yes here is not trust.</b> It is stored for one folder and for the
 * names that were shown, and covers nothing beneath: a stray
 * {@code ~/code/package.json} must not lead to a yes for every clone in
 * {@code ~/code}. A name that turns up later is asked about again. It is
 * about the name and not the contents, as a yes to a project is.
 *
 * <p>Reads the disk: never on the event thread ({@code WorkspaceTrust.start}
 * sees to that).
 */
final class FoldersAbove {

    private FoldersAbove() {
    }

    /** The endings a settings file that is a program can have. Before {@link #NAMES}, which is made from it. */
    private static final String[] SCRIPTS = {".js", ".cjs", ".mjs", ".ts", ".cts", ".mts"};

    /**
     * What a version manager looks upward for. Its shim can stand in front
     * of ANY tool, one whose own search is known exactly included. Before
     * {@link #NAMES}, which is made from it.
     */
    static final List<String> CHOOSES_A_VERSION = List.of(".tool-versions", "mise.toml", ".mise.toml", "mise.local.toml",
            ".mise.local.toml", ".mise/config.toml", "mise/config.toml", ".config/mise.toml", ".config/mise/config.toml",
            ".prototools",
            ".perl-version", ".ruby-version", ".python-version", ".node-version", ".java-version", ".go-version", ".php-version");

    /**
     * The names, each with what takes something from it and how that is
     * known. MEASURED: the tool ran, or read, the folder above's on a Mac
     * with nothing of the kind in the project. READ: the tool's
     * documentation or source says it looks upward. BELIEVED: known of the
     * tool, and neither run nor looked up here; a name too many costs one
     * question.
     *
     * <p>The population is what the IDE starts itself: the devices, Run,
     * Build and Test, the focused test, the language servers that run what
     * they read. What was considered and is NOT here, because its tool looks
     * in the starting folder only or because it can name no program, is
     * {@code FoldersAboveTest.LEFT_OUT}: a name wrongly left out runs a
     * stranger's program, so each of those was measured (3.24.3).
     */
    static final Map<String, String> NAMES = names();

    private static Map<String, String> names() {
        Map<String, String> m = new LinkedHashMap<>();
        // Node, and every tool that runs on it
        put(m, "MEASURED: npx runs a program from its .bin, and require() loads from it", "node_modules");
        put(m, "MEASURED: npm run, yarn run and bun run take the scripts of the nearest one;"
                + " a workspace's root holds settings for its parts", "package.json");
        put(m, "READ: pnpm and Prettier read it as a package.json", "package.yaml");
        put(m, "MEASURED: npm takes script-shell from the one beside a workspace's root package.json", ".npmrc");
        put(m, "MEASURED: names the yarn program that is run", ".yarnrc", ".yarnrc.yml");
        put(m, "READ: the loader Yarn puts before every program it starts", ".pnp.cjs");
        put(m, "MEASURED: makes the folder pnpm's root, whose .pnpmfile.cjs is run", "pnpm-workspace.yaml",
                ".pnpmfile.cjs");
        put(m, "READ: the same, in newer versions", ".pnpmfile.mjs");
        put(m, "READ: Bower runs the hooks its scripts key names, and reads every one up to the root", ".bowerrc");
        put(m, "READ: ng looks upward for the workspace, which names the builders", "angular.json", ".angular.json");
        put(m, "READ: gulp and grunt look upward for it and run it",
                "gulpfile.js", "gulpfile.cjs", "gulpfile.mjs", "gulpfile.ts", "gulpfile.babel.js",
                "Gruntfile.js", "Gruntfile.cjs", "Gruntfile.coffee");
        put(m, "READ: ESLint looks upward, and it is a program", family("eslint.config", SCRIPTS));
        put(m, "READ: ESLint 8 looks in every folder up to the root; it can be a program or name plugins",
                ".eslintrc", ".eslintrc.js", ".eslintrc.cjs", ".eslintrc.yaml", ".eslintrc.yml", ".eslintrc.json");
        put(m, "MEASURED with stylelint.config.cjs: Stylelint looks upward; it can be a program or name plugins",
                family("stylelint.config", SCRIPTS));
        put(m, "MEASURED with stylelint.config.cjs: the same search", rc(".stylelintrc"));
        put(m, "MEASURED in 3.17.0 with prettier.config.cjs: Prettier looks upward; it can be a program or name plugins",
                family("prettier.config", SCRIPTS));
        put(m, "MEASURED in 3.17.0 with .prettierrc: the same search", rc(".prettierrc"));
        put(m, "READ: the same search", ".prettierrc.json5", ".prettierrc.toml");
        put(m, "READ: PostCSS looks upward from the project; it can be a program and names plugins",
                family("postcss.config", SCRIPTS));
        put(m, "READ: the same search", "postcss.config.json");
        put(m, "READ: the same search", rc(".postcssrc"));
        put(m, "READ: Babel takes it for a file beneath, and names plugins with it",
                ".babelrc", ".babelrc.json", ".babelrc.js", ".babelrc.cjs", ".babelrc.mjs", ".babelrc.cts",
                "babel.config.json", "babel.config.js", "babel.config.cjs", "babel.config.mjs", "babel.config.cts");
        put(m, "READ: Jest looks upward for its settings, which are a program or name one",
                family("jest.config", SCRIPTS));
        put(m, "READ: the same search", "jest.config.json");
        put(m, "READ: Mocha looks upward, and its require key names programs", ".mocharc.js", ".mocharc.cjs",
                ".mocharc.mjs", ".mocharc.yaml", ".mocharc.yml", ".mocharc.json", ".mocharc.jsonc");
        put(m, "READ: Hardhat and its language server look upward for it and run it", family("hardhat.config", SCRIPTS));
        put(m, "MEASURED: bun runs the file its paths name in place of a package, ts-node the program its require names",
                "tsconfig.json", "jsconfig.json");
        put(m, "BELIEVED: next looks upward for it and runs it", family("next.config", SCRIPTS));
        put(m, "BELIEVED: Vitest looks upward for either and runs it", family("vitest.config", SCRIPTS));
        put(m, "BELIEVED: the same search", family("vite.config", SCRIPTS));
        put(m, "BELIEVED: Svelte's language server looks upward for it and runs it", "svelte.config.js", "svelte.config.cjs",
                "svelte.config.mjs");
        put(m, "BELIEVED: GraphQL's language server looks upward; it can be a program or name a loader",
                family("graphql.config", SCRIPTS));
        put(m, "BELIEVED: the same search", family("graphql.config", ".json", ".yaml", ".yml", ".toml"));
        put(m, "BELIEVED: the same search", rc(".graphqlrc"));
        put(m, "BELIEVED: the same search", ".graphqlrc.toml");
        put(m, "BELIEVED: Nuxt takes the one of the workspace around it, and it can name modules", ".nuxtrc");
        put(m, "BELIEVED: Parcel looks upward, and it names plugins", ".parcelrc");
        put(m, "BELIEVED: Solhint looks upward; it can be a program and names plugins", rc(".solhintrc"));
        put(m, "BELIEVED: the same search", ".solhint.json", "solhint.config.js");
        put(m, "BELIEVED: netlify looks upward for the site, whose build command it runs", "netlify.toml");
        put(m, "BELIEVED: ReScript looks upward for the workspace, and it can name a program to pass the code through",
                "rescript.json", "bsconfig.json");
        put(m, "MEASURED with deno.json: deno task runs the tasks of the nearest one; it names lint plugins", "deno.json", "deno.jsonc");
        // Rust
        put(m, "MEASURED with config.toml: names a program to run in place of the compiler", ".cargo/config.toml", ".cargo/config");
        put(m, "MEASURED: a workspace's crates are built, and their build scripts run", "Cargo.toml");
        put(m, "MEASURED with the first: names the folder the compiler itself is run from", "rust-toolchain.toml", "rust-toolchain");
        // Go
        put(m, "MEASURED: puts a module in place of a dependency", "go.work");
        put(m, "MEASURED: a folder with none of its own is built as part of it", "go.mod");
        put(m, "READ: golangci-lint looks upward, and a custom linter in it is a program", ".golangci.yml",
                ".golangci.yaml", ".golangci.toml", ".golangci.json");
        // the JVM
        put(m, "MEASURED: its jvm.config and extensions.xml are taken into Maven itself", ".mvn");
        put(m, "MEASURED: a pom.xml's parent is the one above unless it says otherwise, and brings plugins", "pom.xml");
        put(m, "READ: Gradle looks upward for it and runs it", "settings.gradle", "settings.gradle.kts");
        // .NET
        put(m, "MEASURED with the last two: imported into every build beneath, and can run a command", "Directory.Build.props",
                "Directory.Build.targets", "Directory.Packages.props");
        put(m, "MEASURED: options added to every build beneath, which can name a logger to load", "Directory.Build.rsp");
        put(m, "READ: imported into a solution's build", "Directory.Solution.props", "Directory.Solution.targets");
        put(m, "MEASURED: chooses the SDK that is run", "global.json");
        put(m, "MEASURED: names where packages come from, and packages bring build steps", "nuget.config");
        put(m, "MEASURED: names the tools dotnet runs", ".config/dotnet-tools.json", "dotnet-tools.json");
        // Python
        put(m, "MEASURED: makes the folder pytest's root, whose conftest.py is run, and names plugins",
                "pyproject.toml", "pytest.ini");
        put(m, "READ: the same search", ".pytest.ini", "pytest.toml", ".pytest.toml", "tox.ini", "setup.cfg", "setup.py");
        put(m, "MEASURED: run by pytest beneath such a root", "conftest.py");
        // Ruby
        put(m, "MEASURED: Bundler looks upward, and it is Ruby", "Gemfile");
        put(m, "READ: the same search", "gems.rb");
        put(m, "MEASURED with the first: rake looks upward, and it is Ruby", "Rakefile", "Rakefile.rb");
        // Dart, Swift
        put(m, "MEASURED: dart run runs the nearest package's program", "pubspec.yaml");
        put(m, "MEASURED: says where imported packages are loaded from", ".dart_tool/package_config.json");
        put(m, "READ: the analyzer looks upward, and runs the plugins it names", "analysis_options.yaml");
        put(m, "MEASURED: swift looks upward for it, compiles it and runs it", "Package.swift");
        // the rest, by the tool that looks
        put(m, "READ: zig build looks upward for it and runs it", "build.zig");
        put(m, "READ: dune takes the outermost one as its root and runs the rules beneath", "dune-workspace", "dune-project");
        put(m, "BELIEVED: a folder with one is an opam switch, and the programs in it are run", "_opam");
        put(m, "BELIEVED: Haskell's language server looks upward for it, and it names a program to run", "hie.yaml");
        put(m, "BELIEVED: fpm looks upward for the package it builds and runs", "fpm.toml");
        put(m, "READ: Stack and Cabal look upward for it; it names packages, whose Setup.hs is run", "stack.yaml", "cabal.project");
        put(m, "MEASURED: gleam builds the nearest one", "gleam.toml");
        put(m, "MEASURED: read by nim in every folder up to the root; config.nims is a program, nim.cfg names the C compiler",
                "config.nims", "nim.cfg");
        put(m, "READ: alr looks upward for it, and its actions are commands", "alire.toml");
        put(m, "READ: spago looks upward for the workspace, which names its packages", "spago.yaml");
        // C and C++, whose language server is the tool
        put(m, "MEASURED: clangd takes a compiler's flags from the nearest one, and a flag can name a program to run",
                ".clangd", "compile_flags.txt", "compile_commands.json");
        put(m, "READ: clangd looks in the build folder of each folder above as well", "build/compile_commands.json");
        // contracts
        put(m, "MEASURED: names the solc program that is run", "foundry.toml");
        put(m, "MEASURED: scarb builds the nearest one, with the macro plugins it names", "Scarb.toml");
        put(m, "READ: anchor looks upward for it, and its scripts are commands", "Anchor.toml");
        // version managers stand in front of any of the tools above
        put(m, "READ: asdf and mise look upward for the version to run, and it can be a path or a command",
                CHOOSES_A_VERSION.subList(0, 9).toArray(String[]::new));
        put(m, "BELIEVED: proto looks upward, and it names plugins", CHOOSES_A_VERSION.get(9));
        put(m, "MEASURED with .perl-version: plenv ran the perl of a folder it names by a path out of plenv's own;"
                + " BELIEVED of the same program under other names (rbenv, pyenv, nodenv, jenv, goenv, phpenv)",
                CHOOSES_A_VERSION.subList(10, CHOOSES_A_VERSION.size()).toArray(String[]::new));
        return Collections.unmodifiableMap(m);
    }

    private static String[] family(String stem, String... endings) {
        String[] out = new String[endings.length];
        for (int i = 0; i < out.length; i++) {
            out[i] = stem + endings[i];
        }
        return out;
    }

    /** The family cosmiconfig and its like look for: bare, JSON, YAML, and as a script. */
    private static String[] rc(String stem) {
        return family(stem, "", ".json", ".yaml", ".yml", ".js", ".cjs", ".mjs", ".ts", ".cts", ".mts");
    }

    private static void put(Map<String, String> m, String why, String... names) {
        for (String name : names) {
            if (m.put(name, why) != null) {
                throw new IllegalStateException(name + " is listed twice");
            }
        }
    }

    /** Stands for "something here could not be looked at": doubt is asked about, like a name. */
    static final String UNREADABLE = "?";

    /** The most entries of one folder that are read; a folder with more is one that could not be looked at. */
    static final int ENTRIES = 50_000;

    /**
     * What of {@link #NAMES} lies directly in {@code folder}, in the table's
     * order. In any letter case: a disk can tell {@code Rakefile} from
     * {@code rakefile}, and rake, Grunt and NuGet each take more than one
     * spelling (measured on such a disk).
     */
    static List<String> present(File folder) {
        return present(folder, ENTRIES);
    }

    /** The same, reading no more than {@code most} entries. */
    static List<String> present(File folder, int most) {
        List<String> found = new ArrayList<>();
        boolean doubt = false;
        Path at = folder.toPath();
        Set<String> entries = new java.util.HashSet<>();
        boolean all = false; // every entry was read, so a name that is not among them is not there
        try (java.nio.file.DirectoryStream<Path> list = Files.newDirectoryStream(at)) {
            int read = 0;
            for (Path entry : list) {
                if (++read > most) {
                    doubt = true;
                    break;
                }
                entries.add(entry.getFileName().toString().toLowerCase(Locale.ROOT));
            }
            all = !doubt;
        } catch (java.io.IOException | java.nio.file.DirectoryIteratorException | SecurityException notListed) {
            // each name is looked for by itself below, which says what could not be looked at
        }
        for (String name : NAMES.keySet()) {
            if (entries.contains(name.toLowerCase(Locale.ROOT))) {
                found.add(name);
                continue;
            }
            if (all && name.indexOf('/') < 0) {
                continue;
            }
            Path file = at.resolve(name);
            // the entry itself: a link that leads nowhere today leads somewhere tomorrow
            if (Files.exists(file, LinkOption.NOFOLLOW_LINKS)) {
                found.add(name);
            } else {
                doubt |= !Files.notExists(file, LinkOption.NOFOLLOW_LINKS);
            }
        }
        if (doubt) {
            found.add(UNREADABLE);
        }
        return List.copyOf(found);
    }

    /**
     * The folders above {@code root}, a trusted folder's real path, that
     * hold something a tool would take and that nobody was asked about,
     * nearest first; each with everything of the kind that lies in it.
     * Nothing is remembered here: every start looks at the disk again.
     *
     * <p>Then the same for the folders above {@code opened}, the name the
     * project was opened by, where a link in it leads elsewhere. A tool that
     * is told that name walks up from it (measured: Stylelint's language
     * server, handed the link as its root, ran the settings beside the
     * link).
     */
    static List<Above> of(File root, File opened) {
        Set<File> dirs = new java.util.LinkedHashSet<>();
        // by path and not by File: above \\server\share a File still has \\server, which is
        // no folder, and asking about it threw. A yes to a project on a network
        // folder then did nothing and said nothing (measured on Windows, 3.23.4)
        for (Path at = root.toPath().getParent(); at != null; at = at.getParent()) {
            dirs.add(at.toFile());
        }
        for (Path at = OwnFolders.written(opened).getParent(); at != null; at = at.getParent()) {
            File real = GitWhere.real(at.toFile());
            if (real != null && !real.toPath().startsWith(root.toPath())) {
                dirs.add(real);
            }
        }
        List<Above> out = new ArrayList<>();
        for (File dir : dirs) {
            if (WorkspaceTrust.neverOffered(dir)) {
                continue;
            }
            List<String> names = present(dir);
            if (!names.isEmpty() && !allows(dir, names)) {
                out.add(new Above(dir, names));
            }
        }
        return List.copyOf(out);
    }

    // ---- what the person allowed ----

    private static final Preferences PREFS = Preferences.userNodeForPackage(WorkspaceTrust.class);

    /** One entry a folder, as {@code WorkspaceTrust} keeps its own: a hash of the path, and names, then {@code ||}, then the path. */
    private static final Preferences NODE = PREFS.node("above");
    /** Where a test's go: the developer's own are never touched (ledger 69). */
    private static final Preferences TEST_NODE = PREFS.node("above-test");
    private static volatile boolean testMode;

    /** By real path, the names allowed there, in lower case: two spellings of a name are one file on most disks. */
    private static final Map<String, Set<String>> ALLOWED = new ConcurrentHashMap<>();

    static {
        load();
    }

    private static Preferences store() {
        return testMode ? TEST_NODE : NODE;
    }

    private static void load() {
        try {
            Preferences node = store();
            for (String key : node.keys()) {
                String entry = node.get(key, "");
                int path = entry.indexOf("||");
                if (path > 0 && entry.length() > path + 2) {
                    ALLOWED.put(entry.substring(path + 2), new TreeSet<>(List.of(entry.substring(0, path).split("\\|"))));
                }
            }
        } catch (BackingStoreException ignore) {
            // best effort: what is not read is asked about again
        }
    }

    /** Whether the person allowed every one of {@code names} in {@code real}, a real path. */
    static boolean allows(File real, Collection<String> names) {
        Set<String> allowed = ALLOWED.get(real.getPath());
        return allowed != null && names.stream().allMatch(name -> allowed.contains(name.toLowerCase(Locale.ROOT)));
    }

    /** Whether a version manager's file, or something that could not be looked at, is among what was not allowed. */
    static boolean choosesAVersion(List<Above> notAllowed) {
        for (Above above : notAllowed) {
            for (String name : above.names()) {
                if ((name.equals(UNREADABLE) || CHOOSES_A_VERSION.contains(name)) && !allows(above.folder(), List.of(name))) {
                    return true;
                }
            }
        }
        return false;
    }

    /**
     * Whether everything a tool would take from {@code folder} itself was
     * allowed. False where there is nothing of the kind: then nobody was
     * asked, and there is nothing to have said yes to.
     */
    static boolean allowed(File folder) {
        File real = GitWhere.real(folder);
        return real != null && ALLOWED.containsKey(real.getPath()) && allows(real, present(real));
    }

    /** Stores a yes for what was shown: these names in these folders, beside what was allowed there before. */
    static synchronized void allow(List<Above> shown) {
        for (Above above : shown) {
            if (WorkspaceTrust.neverOffered(above.folder())) {
                continue; // never shown, so never stored
            }
            String path = above.folder().getPath();
            Set<String> names = new TreeSet<>(ALLOWED.getOrDefault(path, Set.of()));
            above.names().forEach(name -> names.add(name.toLowerCase(Locale.ROOT)));
            ALLOWED.put(path, names);
            String entry = String.join("|", names) + "||" + path;
            if (entry.length() <= Preferences.MAX_VALUE_LENGTH) {
                store().put(WorkspaceTrust.keyFor(path), entry);
            } // a path that long is allowed for this session, and asked about in the next
        }
        WorkspaceTrust.flush(store());
    }

    /**
     * Forgets what was allowed in every folder that none of {@code trusted}
     * lies in or holds (3.24.0): it was allowed for a folder's sake whose
     * trust has been taken back.
     */
    static synchronized void keepOnlyFor(List<Path> trusted) {
        for (String allowed : List.copyOf(ALLOWED.keySet())) {
            Path folder = Path.of(allowed);
            if (trusted.stream().noneMatch(t -> t.startsWith(folder) || folder.startsWith(t))) {
                ALLOWED.remove(allowed);
                store().remove(WorkspaceTrust.keyFor(allowed));
            }
        }
        WorkspaceTrust.flush(store());
    }

    /** Test hook: nobody was asked about anything; from here on the test's own store. */
    static synchronized void clearForTest() {
        testMode = true;
        ALLOWED.clear();
        try {
            TEST_NODE.clear();
            WorkspaceTrust.flush(TEST_NODE);
        } catch (BackingStoreException ignore) {
            // best effort
        }
    }

    /** Test hook: the next start of the app, which has only what was stored. */
    static synchronized void reloadForTest() {
        ALLOWED.clear();
        load();
    }
}
