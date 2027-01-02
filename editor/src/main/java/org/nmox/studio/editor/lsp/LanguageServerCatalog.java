package org.nmox.studio.editor.lsp;

import java.io.File;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.nmox.studio.core.process.InstallHints;
import org.nmox.studio.core.process.ToolLocator;

/**
 * What each language's intelligence needs and how to get it. The
 * platform's LSP client delivers hover, go-to-definition, rename and
 * live errors for free once a server launches — but every server is an
 * external binary the developer installs, each in its ecosystem's own
 * idiom (npm, brew, go install, cargo, gem, dotnet tool, coursier,
 * opam). This catalog names the binary, the human install hint, and —
 * where there's a single clean command — the exact argv to run it.
 */
public final class LanguageServerCatalog {

    /**
     * A language's server: the binary that must be on PATH, the human
     * install hint, and the runnable install command ({@code command} is
     * empty when there's no single command — those stay manual).
     */
    public record Server(String language, String binary, String install,
            List<String> command, boolean projectLocal) {

        /** True when this server can be installed by running one command. */
        public boolean autoInstallable() {
            return command != null && !command.isEmpty();
        }

        /** The package manager / toolchain the install command drives (npm, brew, go, …). */
        public String installer() {
            return autoInstallable() ? command.get(0) : "";
        }
    }

    private static final Map<String, Server> BY_BINARY = new LinkedHashMap<>();

    /**
     * A server that Homebrew brings on a Mac, where a click runs it. On
     * Windows and Linux the table says how to get it, and it is the person's
     * to do (3.24.29): "brew install" was the answer there too.
     */
    private static void addBrewed(String language, String binary, String formula) {
        add(language, binary, InstallHints.of(binary), "mac".equals(InstallHints.system()) ? List.of("brew", "install", formula) : List.of());
    }

    private static void add(String language, String binary, String hint, List<String> command) {
        BY_BINARY.put(binary, new Server(language, binary, hint, command, false));
    }

    /** A server that the user's own npm installs for the machine. */
    private static void addNpm(String language, String binary, String npmPackage) {
        add(language, binary, "npm install -g " + npmPackage, List.of("npm", "install", "-g", npmPackage));
    }

    /**
     * A server whose install command must run INSIDE the project
     * (npm install --save-dev): the packages have to match the versions
     * the workspace builds with, so a global install would be wrong and
     * a home-directory install would be pollution (v1.216.0 — the
     * Angular entry's install ran in $HOME and created ~/package.json).
     */
    private static void addProjectLocal(String language, String binary, String hint,
            List<String> command) {
        BY_BINARY.put(binary, new Server(language, binary, hint, command, true));
    }

    static {
        add("TypeScript / JavaScript", "typescript-language-server",
                // The server alone (3.10.0). It serves a TypeScript that has a
                // tsserver: 5 or 6, the project's own. v2.85.0 added
                // "typescript@5" here because a bare "typescript" had become 7,
                // which this server cannot use; but a named version REPLACES the
                // one installed, so the click took a machine's own TypeScript 7
                // down to 5 — and 7 no longer needs this server at all: its
                // compiler is its language server (TsNative), started when 7 is
                // what a project or the machine has.
                "npm install -g typescript-language-server",
                List.of("npm", "install", "-g", "typescript-language-server"));
        // in Deno workspaces (deno.json/deno.jsonc) the runtime's own
        // server replaces tsserver — see LanguageServers.DenoServer
        add("TypeScript / JavaScript (Deno workspaces)", "deno",
                InstallHints.of("deno"),
                List.of());
        // eslint rides ALONGSIDE tsserver on the same mimes (v1.213.0) —
        // types from one, lint rules from the other. The binary lives in
        // vscode-langservers-extracted, which is why the install hint
        // names a package that doesn't match the binary.
        // The Angular Language Service is installed INTO THE PROJECT, not
        // globally: it must match the Angular and TypeScript versions the
        // workspace builds with, and it probes the project's own
        // node_modules (v1.214.0). The install names no TypeScript
        // (3.10.0): an Angular workspace carries the one its Angular
        // needs, and a named version REPLACES it. Until 3.10.0 this said
        // typescript@5, right while Angular wanted 5; Angular 22 wants
        // ">=6.0 <6.1", and the click rewrote a project's "~6.0.3" to
        // "^5.9.3" (measured), after which it no longer builds.
        addProjectLocal("Angular (templates)", "ngserver",
                "npm i -D @angular/language-server @angular/language-service",
                List.of("npm", "install", "--save-dev", "@angular/language-server",
                        "@angular/language-service"));
        // Vue pins the 2.x line (v2.14.0): 3.x answers every didOpen
        // with a tsserver/request bridge request only VS Code can
        // satisfy — a generic LSP client gets zero diagnostics from it,
        // proven against the real 3.3.10. 2.x with hybridMode:false
        // does its own TypeScript against the project's tsdk, so the
        // install is project-local like Angular's.
        // The server alone (3.10.0). It used to say "typescript" beside
        // it, which npm reads as "the latest": TypeScript 7 since 2026,
        // which has no lib/typescript.js for this server to load, so on
        // a project with no TypeScript the click installed one the
        // server cannot use and the notice came back (measured). A
        // project that has a TypeScript keeps it; one that has none is
        // offered TypeScript 5 by name: see withTypeScript5.
        addProjectLocal("Vue (single-file components)", "vue-language-server",
                "npm i -D @vue/language-server@2",
                List.of("npm", "install", "--save-dev", "@vue/language-server@2"));
        add("Svelte", "svelteserver",
                "npm install -g svelte-language-server",
                List.of("npm", "install", "-g", "svelte-language-server"));
        add("ESLint (JS / TS)", "vscode-eslint-language-server",
                "npm install -g vscode-langservers-extracted",
                List.of("npm", "install", "-g", "vscode-langservers-extracted"));
        // stylelint rides ALONGSIDE the css servers on the same mimes
        // (v1.232.0, the eslint arrangement for stylesheets)
        add("Stylelint (CSS / SCSS / Less)", "stylelint-lsp",
                "npm install -g stylelint-lsp stylelint",
                List.of("npm", "install", "-g", "stylelint-lsp", "stylelint"));
        // One package brings these three and ESLint's above. Until 3.24.36
        // these and the files of every web project below had a launcher and no
        // row: the notice said "install vscode-html-language-server and put it
        // on your PATH", which is a name npm does not know.
        addNpm("HTML", "vscode-html-language-server", "vscode-langservers-extracted");
        addNpm("JSON", "vscode-json-language-server", "vscode-langservers-extracted");
        addNpm("CSS / SCSS / Less", "vscode-css-language-server", "vscode-langservers-extracted");
        addNpm("YAML", "yaml-language-server", "yaml-language-server");
        addBrewed("TOML", "taplo", "taplo");
        addNpm("Dockerfile", "docker-langserver", "dockerfile-language-server-nodejs");
        addNpm("Shell", "bash-language-server", "bash-language-server");
        addNpm("Astro", "astro-ls", "@astrojs/language-server");
        addNpm("GraphQL", "graphql-lsp", "graphql-language-service-cli");
        addNpm("Prisma", "prisma-language-server", "@prisma/language-server");
        add("Python", "pyright-langserver", "npm install -g pyright",
                List.of("npm", "install", "-g", "pyright"));
        add("Go", "gopls", "go install golang.org/x/tools/gopls@latest",
                List.of("go", "install", "golang.org/x/tools/gopls@latest"));
        add("Rust", "rust-analyzer", "rustup component add rust-analyzer",
                List.of("rustup", "component", "add", "rust-analyzer"));
        add("PHP", "intelephense", "npm install -g intelephense",
                List.of("npm", "install", "-g", "intelephense"));
        add("Ruby", "ruby-lsp", "gem install ruby-lsp",
                List.of("gem", "install", "ruby-lsp"));
        addBrewed("C / C++", "clangd", "llvm");
        addBrewed("Java", "jdtls", "jdtls");
        add("C#", "csharp-ls", "dotnet tool install -g csharp-ls",
                List.of("dotnet", "tool", "install", "-g", "csharp-ls"));
        add("F#", "fsautocomplete", "dotnet tool install -g fsautocomplete",
                List.of("dotnet", "tool", "install", "-g", "fsautocomplete"));
        addBrewed("Elixir", "elixir-ls", "elixir-ls");
        add("Scala", "metals", "coursier install metals",
                List.of("coursier", "install", "metals"));
        addBrewed("Kotlin", "kotlin-language-server", "kotlin-language-server");
        add("Swift", "sourcekit-lsp", "ships with the Swift toolchain / Xcode", List.of());
        add("Haskell", "haskell-language-server-wrapper", "ghcup install hls",
                List.of("ghcup", "install", "hls"));
        add("Zig", "zls", "install zls from github.com/zigtools/zls", List.of());
        addBrewed("Gleam", "gleam", "gleam");
        add("Nim", "nimlangserver", "nimble install nimlangserver", List.of("nimble", "install", "nimlangserver"));
        add("D", "serve-d", "dub fetch serve-d", List.of("dub", "fetch", "serve-d"));
        add("Racket", "racket", "raco pkg install racket-langserver", List.of("raco", "pkg", "install", "racket-langserver"));
        add("Elm", "elm-language-server", "npm i -g @elm-tooling/elm-language-server", List.of("npm", "i", "-g", "@elm-tooling/elm-language-server"));
        add("ReScript", "rescript-language-server", "npm i -g @rescript/language-server", List.of("npm", "i", "-g", "@rescript/language-server"));
        add("PureScript", "purescript-language-server", "npm i -g purescript-language-server", List.of("npm", "i", "-g", "purescript-language-server"));
        add("V", "v-analyzer", "v install v-analyzer (or see github.com/vlang/v-analyzer)", List.of());
        add("Cairo", "scarb", InstallHints.of("scarb") + " (serves LSP via scarb cairo-language-server)", List.of());
        add("Move", "move-analyzer", "cargo install --git https://github.com/MystenLabs/sui.git move-analyzer", List.of());
        add("Fortran", "fortls", "pipx install fortls", List.of("pipx", "install", "fortls"));
        add("Ada", "ada_language_server", "ships with GNAT / alr install (Alire)", List.of());
        add("Odin", "ols", "build from github.com/DanielGavin/ols", List.of());
        add("Janet", "janet-lsp", "jpm install janet-lsp", List.of("jpm", "install", "janet-lsp"));
        add("Erlang", "erlang_ls", "install erlang_ls from github.com/erlang-ls/erlang_ls", List.of());
        addBrewed("Clojure", "clojure-lsp", "clojure-lsp/brew/clojure-lsp-native");
        add("Dart", "dart", "install the Dart SDK", List.of());
        addBrewed("Lua", "lua-language-server", "lua-language-server");
        add("OCaml", "ocamllsp", "opam install ocaml-lsp-server",
                List.of("opam", "install", "ocaml-lsp-server"));
        add("Julia", "julia", "install Julia, then the LanguageServer.jl package", List.of());
        addBrewed("Crystal", "crystalline", "crystalline");
        add("Perl", "pls", "cpanm PLS", List.of("cpanm", "PLS"));
        add("R", "R", "install R, then its package: install.packages(\"languageserver\")", List.of());
        add("Groovy", "groovy-language-server", "build from github.com/GroovyLanguageServer/groovy-language-server", List.of());
        add("Common Lisp", "cl-lsp", "see github.com/cxxxr/cl-lsp", List.of());
        add("Solidity", "nomicfoundation-solidity-language-server",
                "npm install -g @nomicfoundation/solidity-language-server",
                List.of("npm", "install", "-g", "@nomicfoundation/solidity-language-server"));
    }

    private LanguageServerCatalog() {
    }

    /** How much of a package.json is read to learn whether it names TypeScript. */
    static final long MANIFEST_READ_CAP = 1024 * 1024;

    /**
     * Whether a project says which TypeScript it wants: {@code typescript}
     * among its package.json dependencies of any kind. A project that
     * does is never handed another by an install here, because npm
     * replaces the range a manifest declares with the one a command
     * names. A manifest that cannot be read, or is too large to, counts
     * as declaring one: a version is named only into a project known to
     * have none. Disk work: asked off the event thread.
     */
    static boolean declaresTypeScript(File projectDir) {
        File manifest = new File(projectDir, "package.json");
        if (!manifest.isFile()) {
            return false;
        }
        try {
            org.json.JSONObject json = new org.json.JSONObject(
                    org.nmox.studio.core.util.BoundedReads.read(manifest, MANIFEST_READ_CAP));
            for (String group : new String[] {"dependencies", "devDependencies", "peerDependencies", "optionalDependencies"}) {
                org.json.JSONObject deps = json.optJSONObject(group);
                if (deps != null && deps.has("typescript")) {
                    return true;
                }
            }
            return false;
        } catch (java.io.IOException | RuntimeException unreadable) {
            return true;
        }
    }

    /**
     * The same install with TypeScript 5 beside it, for a project that
     * has no TypeScript and a server that loads the project's (Vue's:
     * it needs {@code lib/typescript.js}, which TypeScript 7 does not
     * have). Named as 5, because a bare {@code typescript} is 7.
     */
    static Server withTypeScript5(Server server) {
        List<String> command = new java.util.ArrayList<>(server.command());
        command.add("typescript@5");
        return new Server(server.language(), server.binary(), server.install() + " typescript@5",
                List.copyOf(command), server.projectLocal());
    }

    /** The catalog entry for a launch binary, or null when uncatalogued. */
    public static Server forBinary(String binary) {
        return BY_BINARY.get(binary);
    }

    /** Every known server, in declaration order (web stack first). */
    public static java.util.Collection<Server> all() {
        return BY_BINARY.values();
    }

    /**
     * True if the binary resolves on the IDE's augmented PATH. Deliberately
     * NOT delegated to ToolLocator.resolve(): that caches misses for the JVM
     * lifetime, and this probe must see a server the user just installed
     * (the LSP health panel's install flow re-checks right after).
     */
    public static boolean isInstalled(String binary) {
        for (String dir : ToolLocator.augmentedPath().split(File.pathSeparator)) {
            if (foundIn(new File(dir), binary)) {
                return true;
            }
        }
        return false;
    }

    /**
     * One PATH entry's verdict — {@link ToolLocator#foundIn}, which owns
     * the suffix rule this file used to spell for itself. On Windows
     * nothing is executable under the bare name (native servers ship
     * {@code .exe}, npm shims ship {@code .cmd}), and without those arms
     * no language server was EVER detected there (the v1.42.0 Windows
     * lane). The PREDICATE is shared, not {@code ToolLocator.resolve} —
     * that caches misses for the JVM lifetime, and this probe must see a
     * server the user just installed.
     */
    static boolean foundIn(File dir, String binary) {
        return ToolLocator.foundIn(dir, binary) != null;
    }
}
