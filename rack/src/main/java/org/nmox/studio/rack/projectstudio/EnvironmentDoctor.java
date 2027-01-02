package org.nmox.studio.rack.projectstudio;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.nmox.studio.core.process.InstallHints;
import org.nmox.studio.core.process.ProcessSupport;
import org.nmox.studio.core.process.ToolLocator;
import org.nmox.studio.rack.devices.ProjectInspector;

/**
 * The environment doctor: one honest answer to "what does this machine
 * actually have?" The IDE leans on dozens of external tools — the core
 * four every project touches, a toolchain per language lane, and an
 * interpreter per learning space — and each device already speaks up
 * when its own tool is missing. This sweeps them all at once: each
 * tool is probed with {@code --version} through the same hardened
 * launcher the devices use, so the verdict here is the verdict there.
 */
public final class EnvironmentDoctor {

    /** One probed tool: found (with its version line) or missing (with the fix). */
    public record Finding(String tool, String purpose, boolean found,
            String detail, String installHint) {
    }

    private EnvironmentDoctor() {
    }

    /**
     * The programs the project in {@code dir} is built and run with, its own
     * package manager among them: what the checkup is asked about most, so it
     * comes first. Empty for a folder without a manifest. Reads the disk.
     */
    public static List<String> neededBy(File dir) {
        List<String> tools = new ArrayList<>();
        ProjectInspector.detectKinds(dir).forEach((kind, where) -> {
            switch (kind) {
                case NODE, WEBPACK, GRUNT, GULP, BOWER, RESCRIPT, TACT ->
                    tools.addAll(List.of("node", ProjectInspector.nodePackageManager(where)));
                case BUN -> tools.add("bun");
                case DENO -> tools.add("deno");
                case RUST -> tools.add("cargo");
                case GO -> tools.add("go");
                case ELIXIR -> tools.add("mix");
                case ERLANG -> tools.add("erl");
                case GLEAM -> tools.add("gleam");
                case CLOJURE -> tools.add("clojure");
                case FOUNDRY -> tools.add("forge");
                case CLARITY -> tools.add("clarinet");
                case SWIFT -> tools.add("swift");
                case DOTNET -> tools.add("dotnet");
                case DART -> tools.add("dart");
                case SCALA -> tools.add("sbt");
                case HASKELL -> tools.add("stack");
                case ZIG -> tools.add("zig");
                case OCAML -> tools.add("dune");
                case CRYSTAL -> tools.add("crystal");
                case JULIA -> tools.add("julia");
                case NIM -> tools.add("nim");
                case DLANG -> tools.add("dub");
                case RACKET -> tools.add("racket");
                case VLANG -> tools.add("v");
                case CAIRO -> tools.add("scarb");
                case MOVE -> tools.add("sui");
                case AIKEN -> tools.add("aiken");
                case FORTRAN -> tools.add("fpm");
                case ADA -> tools.add("alr");
                case ELM -> tools.add("elm");
                case PURESCRIPT -> tools.addAll(List.of("spago", "purs"));
                case MAVEN -> tools.addAll(List.of("java", "mvn"));
                case GRADLE -> tools.addAll(List.of("java", "gradle"));
                case PYTHON -> tools.add("python3");
                case RUBY -> tools.add("ruby");
                case PHP -> tools.addAll(List.of("php", "composer"));
                case CMAKE -> tools.add("cmake");
                case STATIC, MAKE, LEARN, NONE -> { } // a plain page is served by the IDE itself
            }
        });
        return tools.stream().distinct().toList();
    }

    /** The full list with what the project in {@code dir} needs on top; a null folder changes nothing. */
    public static List<String[]> checklist(File dir) {
        List<String[]> checks = checklist();
        List<String> first = dir == null ? List.of() : neededBy(dir);
        checks.sort(java.util.Comparator.comparingInt(check -> first.contains(check[0]) ? first.indexOf(check[0]) : first.size()));
        return checks;
    }

    /** The full checkup list: core tools, toolchains, then REPL interpreters. */
    public static List<String[]> checklist() {
        // {binary, purpose}; how to get one on this system is the table's to say (InstallHints)
        List<String[]> named = List.of(
                new String[]{"git", "version control — TIMELINE, project init"},
                new String[]{"node", "JavaScript runtime — most web tooling"},
                new String[]{"npm", "package manager — CRATE, NPM-9000"},
                new String[]{"pnpm", "Node package manager — AUTO lanes honor pnpm-lock"},
                new String[]{"yarn", "Node package manager — AUTO lanes honor yarn.lock"},
                new String[]{"biome", "one-toolchain lint+format — PURITY/GLOSS auto lanes"},
                new String[]{"cwebp", "WebP conversion — Image Kit (Web)"},
                new String[]{"sass", "Sass → CSS — Compile to CSS in the SCSS editor"},
                new String[]{"stylelint-lsp", "modern CSS lint diagnostics in the editor"},
                // v2.85.0 put the F5 wall here ("needs typescript 5"); 3.10.0 took it down:
                // TypeScript 7's compiler is its own language server, and the editor starts it
                new String[]{"tsc", "TypeScript compiler for builds — the editor uses version 7 too, and the installed app carries one; 5 and 6 are served by typescript-language-server"},
                new String[]{"docker", "containers — HARBOR, Docker panel"},
                new String[]{"java", "JVM — Maven lanes, jshell space"},
                new String[]{"mvn", "Maven builds"},
                new String[]{"cargo", "Rust toolchain"},
                // rustup ships a rust-analyzer PROXY that exists but dies
                // until the component is added — the v1.303.0 honesty row
                // ("found — but its version command failed") is the point
                new String[]{"rust-analyzer", "Rust language server"},
                new String[]{"golangci-lint", "Go aggregate linter"},
                new String[]{"stellar", "Stellar/Soroban CLI (smart contracts)"},
                new String[]{"solana", "Solana CLI (keys, airdrops, deploys)"},
                new String[]{"anchor", "Anchor framework CLI (Solana programs)"},
                new String[]{"scarb", "Cairo/Starknet build tool (also serves the LSP)"},
                new String[]{"sui", "Sui CLI (Move smart contracts: build/test/localnet)"},
                new String[]{"aptos", "Aptos CLI (Move smart contracts, Aptos dialect)"},
                new String[]{"clarinet", "Clarinet (Clarity/Stacks contracts: check/test/devnet)"},
                new String[]{"aiken", "Aiken (Cardano validators: check/build)"},
                new String[]{"go", "Go toolchain"},
                new String[]{"python3", "Python — tooling and spaces"},
                new String[]{"ruby", "Ruby toolchain"},
                new String[]{"php", "PHP toolchain"},
                new String[]{"composer", "PHP package manager"},
                new String[]{"mysql", "MySQL/MariaDB client"},
                new String[]{"nginx", "web server"},
                new String[]{"apachectl", "Apache HTTP server"},
                new String[]{"bun", "Bun runtime"},
                new String[]{"deno", "Deno runtime"},
                new String[]{"mix", "Elixir/BEAM toolchain"},
                new String[]{"gleam", "Gleam — BEAM language + built-in LSP"},
                new String[]{"julia", "Julia — scientific computing, Pkg lanes"},
                new String[]{"nim", "Nim — systemsy + expressive, nimble lanes"},
                new String[]{"nimble", "Nim package manager — CRATE/VERITAS lanes"},
                new String[]{"dub", "D package manager — dub run/build/test lanes"},
                new String[]{"racket", "Racket — the language-oriented Lisp, raco lanes"},
                new String[]{"elm", "Elm — no-runtime-exceptions web apps, reactor/make lanes"},
                new String[]{"spago", "PureScript build tool — spago run/build/test lanes"},
                new String[]{"purs", "PureScript compiler — powers spago + the REPL"},
                new String[]{"v", "V — fast-compiling, memory-safe; v run/./test lanes + vweb"},
                new String[]{"fpm", "Fortran Package Manager — fpm run/build/test lanes"},
                new String[]{"fortls", "Fortran language server — completion/hover in the editor"},
                new String[]{"v-analyzer", "V language server — completion/hover in the editor"},
                new String[]{"ada_language_server", "Ada language server — ships with GNAT/Alire toolchains"},
                new String[]{"svelteserver", "Svelte language server — completion/hover in .svelte files"},
                new String[]{"vscode-eslint-language-server", "ESLint language server — lint squiggles as you type (v1.213.0)"},
                new String[]{"ng", "Angular CLI — HALO's serve/build/test/generate lanes"},
                new String[]{"gst", "GNU Smalltalk — the classic live-object language, REPL space"},
                new String[]{"swipl", "SWI-Prolog — logic programming, REPL space"},
                new String[]{"tclsh", "Tcl — the embeddable scripting classic, REPL space"},
                new String[]{"guile", "GNU Guile — the GNU Scheme, REPL space"},
                new String[]{"alr", "Alire — the Ada package manager, alr run/build lanes"},
                new String[]{"odin", "Odin — data-oriented systems language, run space"},
                new String[]{"instantfpc", "Free Pascal script runner — Pascal run space"},
                new String[]{"cobc", "GnuCOBOL compiler — COBOL run space"},
                new String[]{"haxe", "Haxe — one codebase, many targets; run space"},
                new String[]{"janet", "Janet — the embeddable Lisp, REPL space"},
                new String[]{"wasm-tools", "wasm-tools (WebAssembly Component Model: validate/print .wit)"},
                new String[]{"dotnet", ".NET SDK — C#/F# build/run/test"},
                // v1.235.0: CMake became a first-class IDE lane in v1.233.0
                // (configure → build → ctest); the Doctor should say whether
                // the tool behind the buttons exists
                new String[]{"cmake", "CMake — configure/build lane + ctest"},
                new String[]{"dart", "Dart SDK"},
                new String[]{"zig", "Zig toolchain"},
                new String[]{"sbt", "Scala build tool"},
                new String[]{"stack", "Haskell Stack"},
                new String[]{"dune", "OCaml build system"},
                new String[]{"crystal", "Crystal toolchain"},
                new String[]{"swift", "Swift toolchain"},
                new String[]{"gradle", "Gradle build tool"},
                new String[]{"forge", "Foundry — smart-contract build/test"},
                new String[]{"anvil", "local EVM devnet — ANVIL device"},
                new String[]{"cast", "Ethereum RPC/ABI multitool"},
                new String[]{"chisel", "Solidity REPL — learning space"},
                new String[]{"solc", "Solidity compiler"},
                // Vyper: Foundry compiles .vy when this is on PATH, and the editor speaks the language
                new String[]{"vyper", "Vyper compiler (Pythonic EVM contracts; Foundry compiles .vy with it)"},
                new String[]{"slither", "static analysis for Solidity"},
                new String[]{"solhint", "Solidity linter — TYPEGUARD lane"},
                new String[]{"webpack", "classic bundler — FORGE webpack lane"},
                new String[]{"grunt", "classic task runner — DYNAMO grunt lane"},
                new String[]{"gulp", "classic task runner — DYNAMO gulp lane"},
                new String[]{"bower", "classic web package manager — CRATE bower lane"},
                new String[]{"coffee", "CoffeeScript compiler"});
        List<String[]> checks = new ArrayList<>();
        for (String[] tool : named) {
            String by = InstallHints.broughtBy(tool[0]);
            checks.add(new String[]{tool[0], tool[1], by.equals(tool[0]) ? InstallHints.of(tool[0])
                : "comes with " + by + ": " + InstallHints.of(tool[0])});
        }
        // every distinct REPL interpreter the learning catalog can launch
        Map<String, String[]> repls = new LinkedHashMap<>();
        for (LearningCatalog.Space space : LearningCatalog.all()) {
            if (space.driver().kind() != LearningCatalog.DriverKind.REPL
                    || space.driver().command().isEmpty()) {
                continue;
            }
            String binary = space.driver().command().get(0);
            String hint = space.install().getOrDefault(LearningSpace.osKey(), "");
            repls.putIfAbsent(binary, new String[]{binary,
                "learning space: " + space.name(), hint});
        }
        for (String[] check : checks) {
            repls.remove(check[0]); // already covered above
        }
        checks.addAll(repls.values());
        return checks;
    }

    /**
     * Probes one tool by running {@code tool --version} through the
     * hardened launcher with a short leash. Missing binary → not found;
     * a tool that launches but dislikes --version still counts as found.
     */
    public static Finding probe(String tool, String purpose, String installHint) {
        return probeWith(tool, purpose, installHint, versionCommand(tool));
    }

    /**
     * Probes one user-authored drop-in probe (v1.305.0, ~/.nmox/doctor.d).
     * Rides the same launcher, leash, and honest {@link #detailFor} wording
     * as the built-ins; the purpose carries the family's provenance marker
     * so the table says whose row this is. The command is the validated
     * bare tool name plus its flag-shaped args — {@link UserProbes} refuses
     * anything else before this is ever called.
     */
    public static Finding probeCustom(UserProbes.Custom custom) {
        return probeWith(custom.tool(), custom.purpose() + " · yours",
                custom.install(), customCommand(custom.tool(), custom.args()));
    }

    /** The argv for a drop-in probe: the tool, then its declared args. */
    static List<String> customCommand(String tool, List<String> args) {
        List<String> cmd = new ArrayList<>();
        cmd.add(tool);
        cmd.addAll(args);
        return cmd;
    }

    /** The version-query dialect for a tool: {@code --version} or its holdout form. */
    static List<String> versionCommand(String tool) {
        // most tools speak --version; the holdouts get their own dialect
        return switch (tool) {
            case "go" -> List.of("go", "version"); // rejects --version
            case "zig" -> List.of("zig", "version"); // rejects --version
            // nginx has no --version and prints `nginx -v` to STDERR —
            // runBounded captures stderr, so the version line is found either way
            case "nginx" -> List.of("nginx", "-v");
            // cwebp rejects --version with a usage dump; -version prints "1.6.0"
            // (the Doctor walk found the usage banner's first line — "Usage:" —
            // rendered as the tool's version, v1.303.0)
            case "cwebp" -> List.of("cwebp", "-version");
            case "apachectl" -> List.of("apachectl", "-v"); // --version unsupported
            // the v2.85.0 Doctor walk: three real tools read "found — but its
            // version command failed" because their dialect is not --version
            case "lua" -> List.of("lua", "-v"); // "unrecognized option '--version'"
            case "odin" -> List.of("odin", "version"); // --version prints the tool's usage
            case "instantfpc" -> List.of("instantfpc", "-h"); // --version: "Missing source file"; -h prints "instantfpc 1.3"
            default -> List.of(tool, "--version");
        };
    }

    /**
     * Runs one already-resolved version command under the 4s leash. Package
     * private so a test can inject a command that launches, prints, then holds
     * its pipe open — proving the timeout is real (the old hand-rolled probe
     * read to EOF before waitFor, so a wedged tool hung the whole sweep).
     */
    static Finding probeWith(String tool, String purpose, String installHint,
            List<String> versionCmd) {
        try {
            // runBounded drains both streams on their own threads while
            // waitFor runs FIRST — a tool that launches, prints nothing, and
            // holds its pipe open still hits the 4s leash instead of hanging
            // this whole sequential sweep. (The old hand-rolled probe read to
            // EOF before waitFor, so the timeout was unreachable.) The version
            // line lands on stdout for most tools and stderr for the holdouts
            // (nginx -v, apachectl -v), so we take the first non-blank of each.
            ProcessSupport.BoundedResult r =
                    ProcessSupport.runBounded(versionCmd, null, java.time.Duration.ofSeconds(4));
            String firstLine = firstNonBlankLine(r.stdout());
            if (firstLine.isBlank()) {
                firstLine = firstNonBlankLine(r.stderr());
            }
            return new Finding(tool, purpose, true,
                    detailFor(r.exitCode(), firstLine), installHint);
        } catch (IOException notFound) {
            // no such binary, or the sweep thread was interrupted mid-probe
            // (runBounded reasserts the interrupt flag before wrapping) — either
            // way this tool doesn't answer, so report it missing and move on
            return new Finding(tool, purpose, false, "not found", installHint);
        }
    }

    /**
     * The Status cell for a tool that LAUNCHED. The old rule echoed the
     * first output line unconditionally, which rendered failure text as
     * a version: cwebp's usage banner ("Usage:"), and — worse — a
     * crashing corepack pnpm shim's stack-trace path shown with a ✓
     * beside it (the v1.303.0 Doctor walk; the Doctor is exactly the
     * surface that should have SAID pnpm was broken). A nonzero exit
     * means the output is an error, not a version — say that instead
     * of quoting it.
     */
    static String detailFor(int exitCode, String firstLine) {
        // exitCode -1 is the TIMEOUT sentinel (BoundedResult contract): a
        // wedged tool that already printed its version keeps it — the
        // pre-existing wedged-pipe test pins that, and it caught this rule
        // over-reaching on its first run. Only a real nonzero exit means
        // the output is an error rather than a version.
        if (exitCode > 0) {
            return "found — but its version command failed (exit " + exitCode + ")";
        }
        if (firstLine.isBlank()) {
            return "found (version unknown)";
        }
        return firstLine.length() > 72 ? firstLine.substring(0, 72) + "…" : firstLine;
    }

    /** The first non-blank line of a captured stream, stripped, or "". */
    private static String firstNonBlankLine(String captured) {
        if (captured == null || captured.isBlank()) {
            return "";
        }
        for (String line : captured.split("\\R", -1)) {
            String stripped = line.strip();
            if (!stripped.isBlank()) {
                return stripped;
            }
        }
        return "";
    }
}
