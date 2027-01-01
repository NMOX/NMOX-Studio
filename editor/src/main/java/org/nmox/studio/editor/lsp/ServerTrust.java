package org.nmox.studio.editor.lsp;

import java.io.File;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Predicate;
import java.util.logging.Logger;
import org.nmox.studio.editor.lsp.LanguageServerCatalog.Server;
import org.openide.awt.NotificationDisplayer;
import org.openide.awt.StatusDisplayer;
import org.openide.util.NbBundle;

/**
 * A language server that runs a project's code waits until the project is
 * trusted (3.5.6).
 *
 * <p>Most language servers do not only read. rust-analyzer builds the
 * project to analyse it, and a build runs {@code build.rs}; a Perl server
 * checks syntax with {@code perl -c}, which runs {@code BEGIN} blocks; R
 * starts in the project directory and sources its {@code .Rprofile};
 * typescript-language-server loads the TypeScript in the workspace's own
 * {@code node_modules}. The editor starts a server when a file is opened.
 * So opening a file of a stranger's repository ran that repository's code,
 * with no question asked: measured in 3.5.5 on a scratch Cargo project whose
 * {@code build.rs} wrote a marker file within a minute of {@code main.rs}
 * being opened.
 *
 * <p>The product's law is that nothing a project controls runs before the
 * project is trusted. v1.102.0 applied it to a server binary inside the
 * project and v1.216.0 to two servers whose configuration is code; this is
 * the same law for the rest, at the one place every server is launched.
 *
 * <p>Every binary {@link LanguageServers} launches is written down here as
 * one of three things, with the reason: it RUNS project code, it only
 * READS, or it is HELD, which means nobody has established that it runs
 * nothing, and it is treated as running until someone does. A binary that
 * is not written down is held too. {@code ServerTrustLedgerTest} derives
 * the list of binaries from the source, so a server added without a line
 * here fails the build.
 *
 * <p>The two mistakes are not equal: a server wrongly held back costs one
 * question, and one wrongly called a reader runs a stranger's code. Until
 * 3.24.3 most readers were known by argument, and six of the sixteen were
 * wrong when they were tried ({@code scripts/probes/servers-that-read}). So
 * a server is called a reader only once it was MEASURED, on Linux and on
 * Windows; what cannot be measured is held. A measurement says what the
 * trap held and no more: clangd passed the first one, which lacked the flag
 * that names a program.
 *
 * <p>What a server asks the network for is the other half (3.24.11). A file
 * can name an address, and on Windows a file on another machine, which makes
 * Windows sign in there as the person. {@link Asks} says of each reader what
 * was seen, measured by {@code scripts/probes/servers-that-ask}; without
 * trust every server is started with no way out ({@link NoWayOut}), and the
 * two that open another machine's files all the same wait on Windows.
 *
 * <p>A refused server says so once per project in a notification, and the
 * click is the trust question itself. A file that belongs to no project has
 * no project to trust: for it, only the servers that READ start.
 *
 * <p>When the project is trusted, through any door, the servers that were
 * refused start for the files already open (3.5.10): see {@link #granted}.
 */
final class ServerTrust {

    private static final Logger LOG = Logger.getLogger(ServerTrust.class.getName());

    private ServerTrust() {
    }

    /** What a server does with the project it is pointed at. */
    enum Reach {
        /** Runs code the project carries: a build, a macro, a plugin, a configuration that is a program. */
        RUNS,
        /** Not established to run nothing. Treated as RUNS until it is. */
        HELD,
        /** Parses. Anything it executes is the user's own tool on files it treats as data. */
        READS
    }

    /** How a line of the table is known. */
    enum Known {
        /** The server was run on a project full of programs that leave a mark, and what it ran was seen. */
        MEASURED,
        /** Its documentation or its source says so. */
        READ,
        /** Neither. Only doubt may rest on this. */
        BELIEVED
    }

    /** What a server that starts without trust was seen to ask for because a file names it ({@code scripts/probes/servers-that-ask}). */
    enum Asks {
        /** Nothing, and on Windows no other machine's file. */
        NOTHING,
        /** An address, or another machine's file, or both. In a folder without trust {@link NoWayOut} keeps it from all of it. */
        KEPT_IN,
        /** An address, from which it is kept, and on Windows another machine's file, from which nothing keeps it: there it waits. */
        WAITS_ON_WINDOWS,
        /** Nothing, and on Windows another machine's file where a link in the project leads to it: a folder with such a link waits ({@link LinksElsewhere}). */
        LINKS_ON_WINDOWS,
        /** It never starts without trust, and what it asks for is not looked into. */
        NOT_LOOKED_INTO
    }

    /** @param by where a measurement is, and on which systems it was made; empty for the rest */
    record Entry(Reach reach, Known known, String by, Asks asks, String why) {
    }

    /** Where a path can name another machine. Swapped by tests. */
    static java.util.function.BooleanSupplier windows = org.openide.util.BaseUtilities::isWindows;

    /** {@code scripts/probes/servers-that-read}, which has the servers' newest releases of 2026-12-28. */
    private static final String PROBE = "scripts/probes/servers-that-read on Linux and Windows";

    /** What the launch site is told. */
    enum Verdict {
        START,
        /** The file's project has not been trusted. */
        UNTRUSTED,
        /** The file belongs to no project, so there is nothing to trust. */
        NO_PROJECT
    }

    /** Whether a directory is trusted; the silent check, never the prompt. Swapped by tests. */
    static Predicate<File> trusted = org.nmox.studio.rack.service.WorkspaceTrust::mayStart;

    /** The person's yes to the folder, whatever lies above it. Swapped by tests. */
    static Predicate<File> saidYes = org.nmox.studio.rack.service.WorkspaceTrust::isTrusted;

    /** They open the file they are given and what it names, and look for no file of their own in the folders above. */
    private static final java.util.Set<String> LOOK_NOWHERE_ABOVE = java.util.Set.of("vscode-json-language-server", "yaml-language-server");

    /**
     * Whether a server may ask the network for what the files of {@code dir}
     * name. The others need an answer about the folders above as well: Go
     * takes a go.work from there and Python's server its settings, and those
     * can name an address too.
     */
    static boolean mayAsk(String command, File dir) {
        return trusted.test(dir) || LOOK_NOWHERE_ABOVE.contains(binaryOf(command)) && saidYes.test(dir);
    }

    static final Map<String, Entry> SERVERS = servers();

    private static Map<String, Entry> servers() {
        Map<String, Entry> m = new LinkedHashMap<>();
        // -- runs: the mechanism is the server's documented way of working
        runs(m, "rust-analyzer", "a walk on macOS, 3.5.5", "builds through cargo: build.rs and procedural macros run");
        runs(m, "elixir-ls", "compiles the project: mix.exs and macros are Elixir");
        runs(m, "language_server.sh", "elixir-ls under its script name");
        runs(m, "jdtls", "imports Gradle and Maven builds: build scripts and annotation processors run");
        runs(m, "OmniSharp", "evaluates the project with MSBuild: targets, analyzers and source generators run");
        runs(m, "csharp-ls", "evaluates the project with MSBuild: targets, analyzers and source generators run");
        runs(m, "fsautocomplete", "MSBuild evaluation, and F# type providers run at design time");
        runs(m, "ruby-lsp", "sets up a bundle: the Gemfile is Ruby");
        runs(m, "solargraph", "loads the bundle and the plugins .solargraph.yml names");
        runs(m, "dart", "runs the analyzer plugins analysis_options.yaml names");
        runs(m, "metals", "imports the build through sbt or Bloop: build.sbt is Scala");
        runs(m, "kotlin-language-server", "resolves the classpath by running Gradle or Maven");
        runs(m, "sourcekit-lsp", "SwiftPM compiles and runs Package.swift and build plugins");
        runs(m, "haskell-language-server-wrapper", "runs Cabal or Stack setup; Template Haskell runs while type-checking");
        runs(m, "zls", "runs the build runner on build.zig");
        runs(m, "nimlangserver", "evaluates NimScript configuration and compile-time macros, which may call staticExec");
        runs(m, "scarb", "builds the procedural-macro plugins the manifest names");
        runs(m, "elm-language-server", "runs elm, elm-test and elm-format from the project's node_modules when they are there");
        runs(m, "rescript-language-server", "runs the compiler binaries in the project's node_modules");
        runs(m, "purescript-language-server", "starts purs ide and the build the project configures");
        runs(m, "racket", "expands macros: the file's compile-time code runs");
        runs(m, "janet-lsp", "evaluates top-level forms and macros to check a file");
        runs(m, "erlang_ls", "compiles with the parse transforms the project defines");
        runs(m, "clojure-lsp", "finds the classpath by running the project's build tool: project.clj is Clojure");
        runs(m, "cl-lsp", "compiles and loads code in a live Lisp image");
        runs(m, "lua-language-server", "loads the plugin a .luarc.json names");
        runs(m, "ocamllsp", "runs the PPX rewriters the project's dune files build");
        runs(m, "crystalline", "runs compile-time macros, which may call run and system");
        runs(m, "julia", "loads the packages the project's environment names");
        runs(m, "R", "starts in the project directory and sources its .Rprofile");
        runs(m, "perl", "syntax checking is perl -c, which runs BEGIN blocks");
        runs(m, "pls", "syntax checking is perl -c, which runs BEGIN blocks");
        runs(m, "groovy-language-server", "compiles with AST transformations and @Grab");
        runs(m, "graphql-lsp", "loads graphql.config.js, which is JavaScript");
        runs(m, "svelteserver", PROBE, "loads svelte.config.js, which is JavaScript");
        runs(m, "astro-ls", "loads TypeScript and Astro packages from the project's node_modules");
        runs(m, "nomicfoundation-solidity-language-server", "loads hardhat.config through the project's own Hardhat");
        runs(m, "phpactor", "includes the project's Composer autoloader");
        runs(m, "deno", "runs the lint plugins deno.json names");
        runs(m, "vscode-eslint-language-server", "evaluates the project's ESLint configuration (its own gate since v1.216.0)");
        runs(m, "stylelint-lsp", "evaluates the project's stylelint configuration (its own gate since v1.232.0)");
        runs(m, "ngserver", "loads TypeScript and the Angular language service from the project (its own gate since v1.216.0)");
        runs(m, "vue-language-server", "loads TypeScript from the project (its own gate since v2.14.0)");
        runs(m, "typescript-language-server",
                "loads the TypeScript in the workspace's node_modules when there is one; see runsHere", Asks.KEPT_IN);
        runs(m, TsNative.BINARY, "scripts/probes/tsc-lsp-trust on macOS", "TypeScript 7's own server: the compiler binary is the project's when it comes from"
                + " the project's node_modules, and the user's own, or the one the app carries, reads only: it loads no plugin a tsconfig names,"
                + " where the tsserver of TypeScript 5 does; see runsHere. It opens no path that names another machine, by its own rule,"
                + " and follows a link that leads to one (scripts/probes/servers-that-ask on Windows)", Asks.LINKS_ON_WINDOWS);
        runs(m, "clangd", PROBE + " and macOS", "runs the program a compiler's flag names, and a .clangd, a compile_flags.txt and a"
                + " compile_commands.json hold flags (--amdgpu-arch-tool, --offload-arch-tool)");
        runs(m, "ols", PROBE, "runs the program called odin that lies in the project, to ask it where Odin is");
        runs(m, "fortls", "scripts/probes/servers-that-read on Linux", "starts Python helpers that import from the project's folder: a json.py there runs");
        runs(m, "v-analyzer", PROBE, "runs the V compiler to check the project, and .v-analyzer/config.toml names which one");
        runs(m, "ada_language_server", "has Alire prepare a project with an alire.toml: it was seen to fetch a compiler, and Alire's"
                + " documentation says a package's actions are commands");
        runs(m, "move-analyzer", PROBE, "has git ask for the packages Move.toml names, in the project, where git runs what the .git/config names");
        // -- held: not established either way
        held(m, "gleam", "compiles the project and fetches its dependencies; not established that nothing of the project runs");
        held(m, "serve-d", "resolves through dub, whose recipes can carry commands; not established which it runs");
        held(m, "prisma-language-server", "not established whether it loads a prisma.config.ts");
        // -- reads
        reads(m, "vscode-json-language-server", PROBE, Asks.KEPT_IN, "a parser; asks for the schema a file names, runs nothing");
        reads(m, "vscode-html-language-server", PROBE, Asks.NOTHING, "a parser for the markup; runs nothing in it");
        reads(m, "vscode-css-language-server", PROBE, Asks.NOTHING, "a parser for the stylesheet");
        reads(m, "yaml-language-server", PROBE, Asks.KEPT_IN, "a parser; asks for the schema a file names, and schemastore.org for its list; runs nothing");
        reads(m, "taplo", PROBE, Asks.WAITS_ON_WINDOWS, "a parser for TOML; asks for the schema a file names, and schemastore.org for its list");
        reads(m, "docker-langserver", PROBE, Asks.NOTHING, "a parser for the Dockerfile; builds nothing, and asks Docker Hub alone for an image's tags");
        reads(m, "bash-language-server", PROBE, Asks.KEPT_IN, "a parser; ShellCheck and shfmt, the user's own, read the script and do not run it");
        reads(m, "gopls", PROBE, Asks.WAITS_ON_WINDOWS, "drives the user's own go list, and cgo with the user's own compiler; Go has no build scripts,"
                + " and the flags a file gives cgo are held to an allowlist by the toolchain; asks for the modules a go.mod names");
        reads(m, "intelephense", PROBE, Asks.NOTHING, "a static analyser; includes nothing from the project");
        reads(m, "pyright-langserver", PROBE + "; scripts/probes/pyright-trust on macOS", Asks.KEPT_IN, "runs the user's own interpreter on a script"
                + " of its own, with the working directory taken off the import path; a configuration file names a venv to read,"
                + " not an interpreter to run, and this client never names one");
        return java.util.Collections.unmodifiableMap(m);
    }

    private static void runs(Map<String, Entry> m, String binary, String why) {
        m.put(binary, new Entry(Reach.RUNS, Known.READ, "", Asks.NOT_LOOKED_INTO, why));
    }

    private static void runs(Map<String, Entry> m, String binary, String measuredBy, String why) {
        m.put(binary, new Entry(Reach.RUNS, Known.MEASURED, measuredBy, Asks.NOT_LOOKED_INTO, why));
    }

    /** One that runs the project's code only when the project brings it, and starts without trust otherwise: so what it asks for counts. */
    private static void runs(Map<String, Entry> m, String binary, String why, Asks asks) {
        m.put(binary, new Entry(Reach.RUNS, Known.READ, "", asks, why));
    }

    private static void runs(Map<String, Entry> m, String binary, String measuredBy, String why, Asks asks) {
        m.put(binary, new Entry(Reach.RUNS, Known.MEASURED, measuredBy, asks, why));
    }

    private static void held(Map<String, Entry> m, String binary, String why) {
        m.put(binary, new Entry(Reach.HELD, Known.BELIEVED, "", Asks.NOT_LOOKED_INTO, why));
    }

    /** There is no way to say this of a server without saying where it was measured, and what it asks for. */
    private static void reads(Map<String, Entry> m, String binary, String measuredBy, Asks asks, String why) {
        m.put(binary, new Entry(Reach.READS, Known.MEASURED, measuredBy, asks, why));
    }

    /** The name a command is known by: its file name, whether it was written bare or resolved to a path. */
    static String binaryOf(String command) {
        String name = new File(command).getName();
        // npm's Windows shims, and a launcher written with its extension
        for (String suffix : new String[] {".cmd", ".exe", ".bat"}) {
            if (name.toLowerCase(java.util.Locale.ROOT).endsWith(suffix)) {
                return name.substring(0, name.length() - suffix.length());
            }
        }
        return name;
    }

    static Reach reach(String binary) {
        Entry entry = SERVERS.get(binary);
        return entry == null ? Reach.HELD : entry.reach();
    }

    /**
     * Whether this server would run this project's code. For most servers
     * that is what RUNS means. typescript-language-server is the exception
     * worth making: it runs the workspace's own TypeScript only when the
     * workspace, or a folder above it, has one, and otherwise the user's
     * ({@link TsServerPrecheck#aroundWorkspace}). A cloned repository
     * before {@code npm install} keeps its TypeScript and JavaScript
     * intelligence, and one that arrives with a {@code node_modules} waits.
     * TypeScript 7's own server is the other: it is judged by where the
     * binary lies, because the binary is all of the project's it can run.
     */
    static boolean runsHere(String command, File projectDir) {
        String binary = binaryOf(command);
        if (reach(binary) == Reach.READS) {
            return false;
        }
        if ("typescript-language-server".equals(binary)) {
            // the same folders the server looks in, which are not only the project's. A file in
            // no project is LanguageServers' to answer: it names the person's own TypeScript
            return projectDir != null && TsServerPrecheck.aroundWorkspace(projectDir) != null;
        }
        if (TsNative.BINARY.equals(binary)) {
            // the one thing of the project's that this server can run is itself
            return TsNative.inside(new File(command), projectDir);
        }
        return true;
    }

    /** Whether a file could make this server sign in to another machine as the person, with nothing to keep it from that. */
    static boolean opensOtherMachines(String binary) {
        Entry entry = SERVERS.get(binary);
        return entry != null && entry.asks() == Asks.WAITS_ON_WINDOWS && windows.getAsBoolean();
    }

    /** Whether it would start here without trust and could be led to another machine by a link: the folder is looked through first ({@link LinksElsewhere}). */
    static boolean followsLinks(String command, File projectDir) {
        Entry entry = SERVERS.get(binaryOf(command));
        return entry != null && entry.asks() == Asks.LINKS_ON_WINDOWS && projectDir != null && windows.getAsBoolean()
                && !runsHere(command, projectDir) && !trusted.test(projectDir);
    }

    /** The decision, with no side effect: whether the server for this command may start for this project. */
    static Verdict decide(String command, File projectDir) {
        String binary = binaryOf(command);
        if (!runsHere(command, projectDir) && !opensOtherMachines(binary)) {
            return Verdict.START;
        }
        if (projectDir == null) {
            return Verdict.NO_PROJECT;
        }
        return trusted.test(projectDir) ? Verdict.START : Verdict.UNTRUSTED;
    }

    /** Spoken once per project, and once per binary for files that have none. */
    private static final Set<String> SPOKEN = ConcurrentHashMap.newKeySet();

    /**
     * The decision at the launch site: true when the server must not start,
     * having said why.
     */
    static boolean refuses(String command, File projectDir) {
        Verdict verdict = decide(command, projectDir);
        if (verdict == Verdict.START) {
            return false;
        }
        REFUSED.set(Boolean.TRUE);
        if (verdict == Verdict.UNTRUSTED) {
            WAITING.putIfAbsent(projectDir, binaryOf(command));
        }
        speak(binaryOf(command), projectDir, verdict);
        return true;
    }

    /**
     * A binary the caller found THROUGH the project (its
     * {@code node_modules}) in a project that is not trusted: it waits,
     * whatever its path says. {@link #decide} judges a compiler by where
     * its path lies, and a link can lead that path out of the project;
     * the caller knows how it came by the file.
     */
    static void waits(String command, File projectDir) {
        waits(command, projectDir, false);
    }

    /** @param forALink a link in the project leads to another machine, or nobody could tell */
    static void waits(String command, File projectDir, boolean forALink) {
        REFUSED.set(Boolean.TRUE);
        WAITING.putIfAbsent(projectDir, binaryOf(command));
        speak(binaryOf(command), projectDir, Verdict.UNTRUSTED, forALink || opensOtherMachines(binaryOf(command)));
    }

    /** A file in no project, and a server that would run what lies around it: refused, and said as {@link #refuses} says it. */
    static void refusesLoneFile(String binary) {
        REFUSED.set(Boolean.TRUE);
        speak(binary, null, Verdict.NO_PROJECT);
    }

    /**
     * As {@link #waits}, with nothing said: another server gives this
     * project everything meanwhile, so there is no news in the wait, only
     * a hand-over to make once the project is trusted (3.18.0).
     */
    static void handsOver(String command, File projectDir) {
        WAITING.putIfAbsent(projectDir, binaryOf(command));
    }

    /**
     * A server that serves an untrusted project without a way to the
     * network ({@link NoWayOut}): nothing is said, and it makes way for one
     * that has it once the project is trusted. A yes that came while it was
     * being started found nothing to end, so it is looked for once more.
     */
    static void startsAgainWhenTrusted(String command, File projectDir, Process process) {
        StandIns.untilTrusted(projectDir, process);
        handsOver(command, projectDir);
        if (mayAsk(command, projectDir)) {
            granted(projectDir);
        } else if (saidYes.test(projectDir)) {
            LOG.info(binaryOf(command) + " has no way to the network in " + projectDir
                    + ": it looks in the folders above too, and nobody was asked about those");
        }
    }

    /** The folders above a trusted project that hold what a server would take and nobody was asked about. Swapped by tests. */
    static java.util.function.Function<File, List<org.nmox.studio.core.trust.TrustRule.Above>> above =
            dir -> org.nmox.studio.rack.service.WorkspaceTrust.start(dir, false).above();

    /**
     * The project is trusted, and what waits is an answer about the folders
     * above it (3.23.0). It has a notice of its own whatever was said about
     * the project before: that one asked for something the person has given.
     *
     * @return whether that is what this server waits for
     */
    private static boolean speakOfAbove(String binary, File projectDir) {
        List<org.nmox.studio.core.trust.TrustRule.Above> found = above.apply(projectDir);
        if (found.isEmpty()) {
            return false;
        }
        if (org.nmox.studio.rack.service.WorkspaceTrust.isBeingAsked(projectDir)
                || !SPOKEN.add(ABOVE + projectDir.getAbsolutePath())) {
            return true; // the question itself is on its way, or this was said
        }
        String folder = org.nmox.studio.core.util.PlainText.oneLine(
                org.nmox.studio.core.util.PlainText.visible(found.get(0).folder().getPath()), 160);
        LOG.info(binary + " was not started: it looks in the folders above the project, and nobody was asked about "
                + found.get(0).names() + " in " + folder);
        if (LanguageServerHealth.forgeRun()) {
            return true;
        }
        try {
            NotificationDisplayer.getDefault().notify(
                    NbBundle.getMessage(ServerTrust.class, "ServerTrust_title", waitingHere(languageOf(binary), projectDir)),
                    icon(),
                    NbBundle.getMessage(ServerTrust.class, "ServerTrust_detailAbove", binary, folder),
                    e -> ask(projectDir));
        } catch (RuntimeException ex) {
            LOG.log(java.util.logging.Level.INFO, "the notice about the folders above " + projectDir + " could not be shown", ex);
        }
        return true;
    }

    /** The key of {@link #SPOKEN} for {@link #speakOfAbove}, before the project's path. */
    private static final String ABOVE = "above: ";

    private static String languageOf(String binary) {
        // TypeScript 7's server is the compiler; the language it serves is the older server's
        Server server = LanguageServerCatalog.forBinary(
                TsNative.BINARY.equals(binary) ? "typescript-language-server" : binary);
        return server != null ? server.language() : binary;
    }

    private static void speak(String binary, File projectDir, Verdict verdict) {
        speak(binary, projectDir, verdict, opensOtherMachines(binary));
    }

    private static void speak(String binary, File projectDir, Verdict verdict, boolean signsIn) {
        if (verdict == Verdict.UNTRUSTED && speakOfAbove(binary, projectDir)) {
            return;
        }
        // a walk reads logs, not balloons: the refusal is in the log every time it is the first
        String key = projectDir == null ? "no project: " + binary : projectDir.getAbsolutePath();
        if (!SPOKEN.add(key)) {
            return;
        }
        String does = signsIn ? "a file can make it sign in to another computer" : "it runs code from the project it reads";
        LOG.info(binary + " was not started: " + does + (verdict == Verdict.UNTRUSTED
                ? ", and " + projectDir + " is not trusted" : ", and this file belongs to no project"));
        if (LanguageServerHealth.forgeRun()) {
            return; // a docs picture shows the product, not this machine's trust store
        }
        String language = languageOf(binary);
        if (verdict == Verdict.NO_PROJECT) {
            NotificationDisplayer.getDefault().notify(
                    NbBundle.getMessage(ServerTrust.class, "ServerTrust_title", language), icon(),
                    NbBundle.getMessage(ServerTrust.class, signsIn ? "ServerTrust_noProjectShare" : "ServerTrust_noProject", binary), null);
            return;
        }
        if (!noticeFirst.test(projectDir)) {
            // the git chip already said this folder, or one above it, is waiting, and its
            // click is the same question: one decision gets one notice (3.5.10). That
            // notice named the code intelligence waiting here too (WaitingIntelligence)
            return;
        }
        try {
            NotificationDisplayer.getDefault().notify(
                    NbBundle.getMessage(ServerTrust.class, "ServerTrust_title", waitingHere(language, projectDir)),
                    icon(),
                    NbBundle.getMessage(ServerTrust.class, signsIn ? "ServerTrust_detailShare" : "ServerTrust_detail", binary,
                            org.nmox.studio.core.util.PlainText.oneLine(
                                    org.nmox.studio.core.util.PlainText.visible(projectDir.getName()), 80)),
                    e -> ask(projectDir));
        } catch (RuntimeException ex) {
            // the refusal is in the log above; a notice that cannot be built must
            // not become an error on the thread that opened the file
            LOG.log(java.util.logging.Level.INFO, "the trust notice for " + projectDir + " could not be shown", ex);
        }
    }

    /**
     * What the project's one notice is titled with: the language of the
     * server just refused, then every other language whose intelligence
     * waits in the project ({@link WaitingIntelligence}). This notice is
     * the only one the project gets, so a project with TypeScript and a
     * linter is told about both by whichever file was opened first.
     */
    static String waitingHere(String refused, File projectDir) {
        java.util.Set<String> languages = new java.util.LinkedHashSet<>();
        languages.add(refused);
        try {
            languages.addAll(WaitingIntelligence.names(projectDir));
        } catch (RuntimeException unreadable) {
            LOG.log(java.util.logging.Level.INFO, "what else waits in " + projectDir + " could not be read", unreadable);
        }
        return org.nmox.studio.core.util.PlainText.oneLine(String.join(", ", languages), 160);
    }

    /** Whether a folder's notice is the first this session, across git and the servers. Swapped by tests. */
    static Predicate<File> noticeFirst = org.nmox.studio.rack.service.TrustNotices::firstFor;

    /** The click: the trust question itself. What follows a yes is {@link #granted}, as for any other door. */
    private static void ask(File projectDir) {
        org.nmox.studio.rack.service.WorkspaceTrust.requestTrust(projectDir);
    }

    /** The projects a server was refused for, and one of the servers, for the message if a restart cannot be done. */
    private static final Map<File, String> WAITING = new ConcurrentHashMap<>();

    /** Re-opens every open editor in its servers; false when it could not. Swapped by tests. */
    static java.util.function.BooleanSupplier restart = ServerRestart::reopenEditorsInServers;

    /** Where the restart runs: it starts processes. Swapped by tests. */
    static java.util.function.Consumer<Runnable> lane =
            new org.openide.util.RequestProcessor("Language server trust", 1)::post;

    /** What the status line is told. Swapped by tests. */
    static java.util.function.Consumer<String> status = text ->
            StatusDisplayer.getDefault().setStatusText(org.nmox.studio.core.util.PlainStatus.text(text));

    /**
     * A folder was trusted. If a server was waiting for it, or for a
     * project inside it, the servers start now for the files already open.
     *
     * <p>3.5.6 said "reopen the file": the platform's client opens a
     * document in a server once, when its editor appears, so a server
     * started later knew none of the open files. The client has its own
     * way to send them again, the one it uses when a server is connected
     * by hand, and this asks for it ({@link ServerRestart}). When that way
     * is not there, the old sentence is said instead, so nothing is
     * promised that did not happen.
     *
     * @return whether anything was waiting under the folder
     */
    static boolean granted(File trustedDir) {
        if (trustedDir == null) {
            return false;
        }
        String root = trustedDir.getAbsolutePath();
        String binary = null;
        for (java.util.Iterator<Map.Entry<File, String>> it = WAITING.entrySet().iterator(); it.hasNext();) {
            Map.Entry<File, String> waiting = it.next();
            String path = waiting.getKey().getAbsolutePath();
            if (path.equals(root) || path.startsWith(root + File.separator)) {
                binary = waiting.getValue();
                it.remove();
                // the log line for this project may be written again, should it be
                // refused again; the notice is once per session whatever happens
                // (TrustNotices never forgets), and nothing withdraws trust in one
                SPOKEN.remove(path);
                SPOKEN.remove(ABOVE + path);
            }
        }
        if (binary == null) {
            return false;
        }
        String waited = binary;
        ServerHello.forgetPauses();
        lane.accept(() -> {
            // a TypeScript 7 that served meanwhile makes way first: the client
            // starts another server only where the last one is gone
            StandIns.end(trustedDir);
            status.accept(restart.getAsBoolean()
                    ? NbBundle.getMessage(ServerTrust.class, "ServerTrust_started")
                    : NbBundle.getMessage(ServerTrust.class, "ServerTrust_reopen", waited));
        });
        return true;
    }

    /**
     * Trust was taken back, and the servers of those folders are over
     * (3.24.0). The open editors are sent to their servers again, which is
     * what makes the client notice: a server that may read an untrusted
     * project comes back, one that would run its code is refused, and the
     * refusal is said again and waits for the next yes.
     */
    static void withdrawn(java.util.Collection<File> folders) {
        for (File folder : folders) {
            String root = folder.getAbsolutePath();
            SPOKEN.removeIf(said -> {
                String path = said.startsWith(ABOVE) ? said.substring(ABOVE.length()) : said;
                return path.equals(root) || path.startsWith(root + File.separator);
            });
        }
        ServerHello.forgetPauses();
        lane.accept(restart::getAsBoolean);
    }

    static {
        org.nmox.studio.rack.service.WorkspaceTrust.addGrantListener(ServerTrust::granted);
        org.nmox.studio.rack.service.TrustWithdrawal.addListener(ServerTrust::withdrawn);
    }

    private static javax.swing.Icon icon() {
        return LanguageServerHealth.ICON;
    }

    /**
     * Whether the launch that just returned nothing on this thread was a
     * refusal here. The caller reports a server that did not start as
     * missing, with how to install it, and a server that is installed and
     * waiting for trust is not missing. Asked once: it forgets its answer.
     */
    static boolean tookRefusal() {
        boolean refused = Boolean.TRUE.equals(REFUSED.get());
        REFUSED.remove();
        return refused;
    }

    private static final ThreadLocal<Boolean> REFUSED = new ThreadLocal<>();

    static void forgetForTest() {
        SPOKEN.clear();
        WAITING.clear();
    }
}
