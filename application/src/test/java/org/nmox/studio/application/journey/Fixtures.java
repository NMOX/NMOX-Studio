package org.nmox.studio.application.journey;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.TreeSet;
import java.util.Set;
import java.util.stream.Stream;

/** The folders journeys open. Two fetch a tool from its registry, for the journeys called {@code installs}; the others need no network. */
final class Fixtures {

    private Fixtures() {
    }

    /**
     * A project whose {@code dev} script serves one page. Once it listens it
     * writes {@code serving.json} with its process id and port, so whoever
     * checks need not take the app's word for either.
     */
    static Path start(Path parent, String page) throws IOException {
        Path dir = Files.createDirectories(parent.resolve("journey-start"));
        Files.writeString(dir.resolve("package.json"), """
                { "name": "journey-start", "version": "1.0.0", "private": true,
                  "scripts": { "dev": "node server.js" } }
                """);
        Files.writeString(dir.resolve("page.txt"), page);
        Files.writeString(dir.resolve("server.js"), """
                const http = require('http'), fs = require('fs');
                const page = fs.readFileSync('page.txt', 'utf8');
                const server = http.createServer((ask, answer) => answer.end(page));
                server.listen(0, '127.0.0.1', () => {
                  const port = server.address().port;
                  fs.writeFileSync('serving.tmp', JSON.stringify({ pid: process.pid, port }));
                  fs.renameSync('serving.tmp', 'serving.json');
                  console.log('Local: http://localhost:' + port + '/');
                });
                """);
        return dir;
    }

    /**
     * The project of {@link #start} with a Rust file in it, and a language
     * server for that: one that answers, stays, and leaves its number in
     * {@code server.json}. The real one runs a project's build scripts, so it
     * starts only in a trusted folder.
     */
    static Path withdrawn(Path parent, String page) throws IOException {
        Path dir = start(parent, page);
        Files.writeString(dir.resolve("Cargo.toml"), "[package]\nname = \"journey\"\nversion = \"1.0.0\"\nedition = \"2021\"\n");
        Files.writeString(Files.createDirectories(dir.resolve("src")).resolve("main.rs"), "fn main() {}\n");
        languageServer(parent, "rust-analyzer", dir.resolve("server.json"), 0);
        return dir;
    }

    /** A project with a script to run, and a YAML file that names {@code schema}, which its server asks for as the real one does. */
    static Path keptIn(Path parent, String page, String schema) throws IOException {
        Path dir = start(parent, page);
        Files.writeString(dir.resolve("settings.yaml"), "# yaml-language-server: $schema=" + schema + "\na: 1\n");
        languageServer(parent, "yaml-language-server", dir.resolve("server.json"), 0);
        return dir;
    }

    /** A YAML file, and a server for it that needs {@code slowly} milliseconds to answer its first question. The real one only reads, so nobody is asked on any system. */
    static Path slowServer(Path parent, int slowly) throws IOException {
        Path dir = Files.createDirectories(parent.resolve("journey-slow-server"));
        Files.writeString(dir.resolve("package.json"), "{ \"name\": \"journey-slow-server\", \"version\": \"1.0.0\", \"private\": true }\n");
        Files.writeString(dir.resolve("settings.yaml"), "one: 1\ntwo: 2\nthree: 3\n");
        languageServer(parent, "yaml-language-server", dir.resolve("server.json"), slowly);
        return dir;
    }

    /** A YAML file whose server finds something wrong in it until {@code defaults.yaml} beside it says {@code mended}, and is told of it. What it was told of it writes into {@code tools/heard.txt}. */
    static Path changedOutside(Path parent) throws IOException {
        Path dir = slowServer(parent, 0);
        Files.writeString(dir.resolve("defaults.yaml"), "four: 4\n");
        return dir;
    }

    /** A language server by that name, first on the PATH: it writes its number into {@code told}, answers, stays, marks the first line of a file it is given, and asks for the schema that file names: the mark comes when that is over. */
    private static void languageServer(Path parent, String name, Path told, int slowly) throws IOException {
        Path tools = Files.createDirectories(parent.resolve("tools"));
        Path server = tools.resolve("server.js");
        Files.writeString(server, """
                if (process.argv.includes('--version')) {
                  console.log('1.0.0');
                  process.exit(0);
                }
                const fs = require('fs'), http = require('http');
                fs.writeFileSync('%s', JSON.stringify({ pid: process.pid, share: process.platform === 'win32' && fs.existsSync('//localhost/C$/Windows') }));
                const ask = (url, over) => {
                  const by = process.env.HTTP_PROXY || process.env.http_proxy;
                  http.get(by ? { host: new URL(by).hostname, port: new URL(by).port, path: url } : url, answer => answer.resume().on('end', over)).on('error', over);
                };
                const say = what => {
                  const said = JSON.stringify({ jsonrpc: '2.0', ...what });
                  process.stdout.write('Content-Length: ' + Buffer.byteLength(said) + '\\r\\n\\r\\n' + said);
                };
                let read = Buffer.alloc(0), open = '';
                process.stdin.on('data', more => {
                  read = Buffer.concat([read, more]);
                  for (;;) {
                    const end = read.indexOf('\\r\\n\\r\\n');
                    if (end < 0) return;
                    const size = Number(/Content-Length: (\\d+)/i.exec(read.toString('utf8', 0, end))[1]);
                    if (read.length < end + 4 + size) return;
                    const asked = JSON.parse(read.toString('utf8', end + 4, end + 4 + size));
                    read = read.subarray(end + 4 + size);
                    if (asked.method === 'initialize') {
                      setTimeout(() => say({ id: asked.id, result: { capabilities: { textDocumentSync: 1 } } }), %d);
                    } else if (asked.method === 'textDocument/didOpen') {
                      open = asked.params.textDocument.uri;
                      const named = /\\$schema=(http\\S+)/.exec(asked.params.textDocument.text);
                      const at = { line: 0, character: 0 }, to = { line: 0, character: 2 };
                      const mark = () => say({ method: 'textDocument/publishDiagnostics', params: { uri: asked.params.textDocument.uri,
                        diagnostics: [{ range: { start: at, end: to }, severity: 1, message: 'the journey\\'s server has read this' }] } });
                      if (named) ask(named[1], mark); else mark();
                    } else if (asked.method === 'workspace/didChangeWatchedFiles') {
                      const at = asked.params.changes.map(c => c.uri).find(uri => uri.endsWith('/defaults.yaml'));
                      if (at) fs.appendFileSync(__dirname + '/heard.txt', 'defaults.yaml\\n');
                      if (at && fs.readFileSync(new URL(at), 'utf8').includes('mended')) {
                        say({ method: 'textDocument/publishDiagnostics', params: { uri: open, diagnostics: [] } });
                      }
                    } else if (asked.id !== undefined && asked.method) {
                      say({ id: asked.id, result: null });
                    }
                  }
                });
                setInterval(() => {}, 1000);
                """.formatted(told.toString().replace('\\', '/'), slowly));
        Path script = tools.resolve(name);
        Files.writeString(script, "#!/bin/sh\nexec node '" + server + "' \"$@\"\n");
        script.toFile().setExecutable(true);
        Files.writeString(tools.resolve(name + ".cmd"), "@node \"" + server + "\" %*\r\n");
    }

    /** The line of {@link #debugged}'s program that a breakpoint is put on. */
    static final int BREAKPOINT = 4;

    /**
     * A program behind an npm script, and the {@code .vscode/launch.json} that
     * debugs it as a team writes one. It leaves a file before the breakpoint's
     * line and another on it, so whoever checks can tell a run that waits there
     * from one that never came and one that went past.
     */
    static Path debugged(Path parent) throws IOException {
        Path dir = Files.createDirectories(parent.resolve("journey-debugged"));
        Files.writeString(dir.resolve("package.json"), """
                { "name": "journey-debugged", "version": "1.0.0", "private": true,
                  "scripts": { "dev": "node app.js" } }
                """);
        Files.writeString(dir.resolve("app.js"), """
                const fs = require('fs');
                fs.writeFileSync('before.txt', String(process.pid));
                const answer = 6 * 7;
                fs.writeFileSync('after.txt', String(answer));
                """);
        Files.createDirectories(dir.resolve(".vscode"));
        Files.writeString(dir.resolve(".vscode/launch.json"), """
                { "version": "0.2.0", "configurations": [
                  { "name": "dev", "type": "node", "request": "launch", "cwd": "${workspaceFolder}",
                    "runtimeExecutable": "npm", "runtimeArgs": ["run", "dev"] } ] }
                """);
        return dir;
    }

    /** The same program in Python and in Go, each debugged as the one file it is. */
    static Path debuggedFiles(Path parent) throws IOException {
        Path dir = Files.createDirectories(parent.resolve("journey-debugged-files"));
        Files.writeString(dir.resolve("go.mod"), "module journey\n\ngo 1.21\n");
        Files.writeString(dir.resolve("app.py"), """
                import os
                open('before.txt', 'w').write(str(os.getpid()))
                answer = 6 * 7
                open('after.txt', 'w').write(str(answer))
                """);
        Files.writeString(dir.resolve("main.go"), """
                package main
                import ("os"; "strconv")
                func main() { answer := 6 * 7; os.WriteFile("before.txt", []byte(strconv.Itoa(os.Getpid())), 0o644)
                os.WriteFile("after.txt", []byte(strconv.Itoa(answer)), 0o644)
                }
                """);
        return dir;
    }

    /**
     * The same, one process further down: the program behind the npm script
     * starts another one, and the breakpoint's line is in that. The first
     * writes down what the second ended with.
     */
    static Path debuggedChild(Path parent) throws IOException {
        Path dir = debugged(parent);
        Files.move(dir.resolve("app.js"), dir.resolve("child.js"));
        Files.writeString(dir.resolve("app.js"), """
                const fs = require('fs');
                require('child_process').fork('./child.js').on('exit', code => fs.writeFileSync('ended.txt', String(code)));
                """);
        return dir;
    }

    /**
     * A page whose script tells its server, before the breakpoint's line and
     * on it, that it got there, and the {@code .vscode/launch.json} that
     * debugs it in a browser.
     */
    static Path debuggedPage(Path parent, java.net.URI address) throws IOException {
        Path dir = Files.createDirectories(parent.resolve("journey-debugged-page"));
        Files.writeString(dir.resolve("package.json"), "{ \"name\": \"journey-debugged-page\", \"version\": \"1.0.0\", \"private\": true }\n");
        Files.writeString(dir.resolve("index.html"), "<!doctype html><title>journey</title><script src=\"app.js\"></script>\n");
        Files.writeString(dir.resolve("app.js"), """
                const say = word => { const r = new XMLHttpRequest(); r.open('GET', '/said/' + word, false); r.send(); };
                say('before');
                const answer = 6 * 7;
                say('after-' + answer);
                """);
        Files.createDirectories(dir.resolve(".vscode"));
        Files.writeString(dir.resolve(".vscode/launch.json"), """
                { "version": "0.2.0", "configurations": [
                  { "name": "page", "type": "chrome", "request": "launch",
                    "url": "%s", "webRoot": "${workspaceFolder}" } ] }
                """.formatted(address));
        return dir;
    }

    /** A repository with one commit, a file to change, and a hook of its own that says it ran. */
    static Path committed(Path parent) throws IOException, InterruptedException {
        Path dir = Files.createDirectories(parent.resolve("journey-committed"));
        Files.writeString(dir.resolve("package.json"), "{ \"name\": \"journey-committed\", \"version\": \"1.0.0\", \"private\": true }\n");
        Files.writeString(dir.resolve("notes.md"), "# Notes\n");
        // the rack a team keeps with its project, and the one device of it this needs
        Files.writeString(dir.resolve(".nmoxrack.json"), "{ \"version\": 1, \"devices\": [ { \"type\": \"git\", \"state\": {} } ], \"cables\": [] }\n");
        Outside.run(parent, dir, "git", "init", "--quiet", "--initial-branch=main");
        Outside.run(parent, dir, "git", "config", "user.name", "journey");
        Outside.run(parent, dir, "git", "config", "user.email", "journey@example.invalid");
        Outside.run(parent, dir, "git", "add", "-A");
        Outside.run(parent, dir, "git", "commit", "--quiet", "-m", "first");
        Path hook = dir.resolve(".git/hooks/pre-commit");
        Files.createDirectories(hook.getParent());
        Files.writeString(hook, "#!/bin/sh\necho ran > .git/hook-ran\n");
        hook.toFile().setExecutable(true);
        return dir;
    }

    /** The same with a branch beside main that has a file of its own, a filter for that file, and a hook for each step of a merge. */
    static Path merged(Path parent) throws IOException, InterruptedException {
        Path made = committed(parent);
        Path dir = Files.move(made, made.resolveSibling("journey-merged"));
        for (String branch : List.of("side", "main")) {
            Outside.run(parent, dir, "git", "checkout", "--quiet", "-B", branch, "main");
            Files.writeString(dir.resolve(branch + ".md"), "# " + branch + "\n");
            Outside.run(parent, dir, "git", "add", branch + ".md");
            Outside.run(parent, dir, "git", "commit", "--quiet", "--no-verify", "-m", branch);
        }
        for (String name : List.of("pre-commit", "commit-msg", "post-commit")) {
            Path hook = dir.resolve(".git/hooks").resolve(name);
            Files.writeString(hook, "#!/bin/sh\necho " + name + " >> .git/hook-ran\n");
            hook.toFile().setExecutable(true);
        }
        Files.createDirectories(dir.resolve(".git/info"));
        Files.writeString(dir.resolve(".git/info/attributes"), "side.md filter=theirs\n");
        Outside.run(parent, dir, "git", "config", "filter.theirs.smudge", "echo smudge >> .git/filter-ran && cat");
        return dir;
    }

    /** A project that chose Prettier and has installed it, from the registry. */
    static Path formatted(Path parent) throws IOException, InterruptedException {
        Path dir = Files.createDirectories(parent.resolve("journey-formatted"));
        Files.writeString(dir.resolve("package.json"), """
                { "name": "journey-formatted", "version": "1.0.0", "private": true,
                  "devDependencies": { "prettier": "3.8.4" } }
                """);
        Files.writeString(dir.resolve(".prettierrc"), "{ \"singleQuote\": true }\n");
        Files.writeString(dir.resolve("shop.js"), "const first = 1;\n");
        Outside.run(parent, dir, "npm", "install", "--ignore-scripts", "--no-audit", "--no-fund");
        return dir;
    }

    /** A folder with the two official MCP clients of the day, and a file for them to ask about. */
    static Path agent(Path parent) throws IOException, InterruptedException {
        Path dir = Files.createDirectories(parent.resolve("journey-agent"));
        Files.writeString(dir.resolve("package.json"), "{ \"name\": \"journey-agent\", \"version\": \"1.0.0\", \"private\": true }\n");
        Files.writeString(dir.resolve("shop.js"), "export function checkout(cart) {\n  return cart.length;\n}\n");
        Outside.run(parent, dir, "npm", "install", "--ignore-scripts", "--no-audit", "--no-fund",
                "@modelcontextprotocol/sdk@latest", "@modelcontextprotocol/client@latest");
        return dir;
    }

    /** A PHP project whose one test says where it ran; its PHPUnit comes from Packagist. */
    static Path tested(Path parent) throws IOException, InterruptedException {
        Path dir = Files.createDirectories(parent.resolve("journey-tested"));
        Files.writeString(dir.resolve("composer.json"), """
                { "name": "nmox/journey-tested", "description": "a journey", "license": "proprietary",
                  "require-dev": { "phpunit/phpunit": "^11.5" } }
                """);
        Files.writeString(dir.resolve("phpunit.xml"), """
                <?xml version="1.0"?>
                <phpunit><testsuites><testsuite name="journey"><directory>tests</directory></testsuite></testsuites></phpunit>
                """);
        Files.createDirectories(dir.resolve("tests"));
        Files.writeString(dir.resolve("tests/SumTest.php"), """
                <?php
                final class SumTest extends PHPUnit\\Framework\\TestCase {
                    public function testAdds(): void {
                        file_put_contents(__DIR__ . '/../tested.txt', getcwd());
                        $this->assertSame(2, 1 + 1);
                    }
                }
                """);
        Outside.run(parent, dir, "composer", "install", "--no-interaction", "--no-progress");
        return dir;
    }

    /** A TypeScript file with one mistake in it, and nothing installed to find it with. */
    static Path mistyped(Path parent) throws IOException {
        Path dir = Files.createDirectories(parent.resolve("journey-mistyped"));
        Files.writeString(dir.resolve("package.json"), "{ \"name\": \"journey-mistyped\", \"version\": \"1.0.0\", \"private\": true }\n");
        Files.writeString(dir.resolve("tsconfig.json"), "{ \"compilerOptions\": { \"strict\": true, \"noEmit\": true } }\n");
        Files.writeString(dir.resolve("count.ts"), "const good: number = 3;\nconst count: number = 'three';\nexport { good, count };\n");
        return dir;
    }

    /** Tools a rack device, the editor or a language server would take from the project's own node_modules. */
    private static final List<String> OWN_TOOLS = List.of(
            "prettier", "eslint", "biome", "stylelint", "tsc", "tsserver", "typescript-language-server", "jest", "vitest",
            "mocha", "vite", "webpack", "rollup", "esbuild", "parcel", "sass", "serve", "next", "nuxi", "astro", "ng",
            "svelte-check", "playwright", "cypress", "grunt", "gulp", "lighthouse", "autocannon", "lt", "localtunnel",
            "vscode-html-language-server", "vscode-css-language-server", "vscode-json-language-server", "elm", "rescript");

    /** Configuration files that are programs: a tool that reads one runs it. */
    private static final List<String> CONFIGS_THAT_RUN = List.of(
            "eslint.config.js", "prettier.config.cjs", ".prettierrc.js", "vite.config.js", "vitest.config.js", "jest.config.js",
            "webpack.config.js", "rollup.config.js", "stylelint.config.js", "gulpfile.js", "Gruntfile.js", "next.config.js",
            "astro.config.mjs", "nuxt.config.js", "svelte.config.js", "playwright.config.js", "cypress.config.js");

    /**
     * Programs a rack device, a studio or a language server starts by name.
     * A stand-in for each goes first on the PATH of an app that is shown the
     * clone, for two reasons: a device whose tool is not installed says so
     * before it asks anything, so without them a journey on a bare machine
     * would not notice that the question was gone; and what the app does is
     * then the same on every machine. Each stand-in that runs sings. The
     * servers are {@code ServerTrust}'s, all it says may not start here.
     */
    static final List<String> STAND_INS = List.of(
            "aiken", "alr", "anchor", "anvil", "aptos", "bun", "bundle", "cargo", "clarinet", "clojure", "cloudflared", "cmake",
            "composer", "crystal", "dart", "deno", "dlv", "dotnet", "dub", "dune", "elixir", "forge", "fpm", "gleam", "go",
            "golangci-lint", "gradle", "iex", "julia", "lein", "make", "mix", "mvn", "ngrok", "nimble", "npx", "opam", "php",
            "phpunit", "pnpm", "racket", "rackup", "raco", "rake", "rdbg", "rebar3", "sbt", "scarb", "slither",
            "solana-test-validator", "spago", "stack", "stellar", "sui", "swift", "yarn", "zig",
            "rust-analyzer", "elixir-ls", "language_server.sh", "jdtls", "OmniSharp", "csharp-ls", "fsautocomplete", "ruby-lsp",
            "solargraph", "metals", "kotlin-language-server", "sourcekit-lsp", "haskell-language-server-wrapper", "zls",
            "nimlangserver", "elm-language-server", "rescript-language-server", "purescript-language-server", "janet-lsp",
            "erlang_ls", "clojure-lsp", "cl-lsp", "lua-language-server", "ocamllsp", "crystalline", "R", "perl", "pls",
            "groovy-language-server", "graphql-lsp", "svelteserver", "astro-ls", "nomicfoundation-solidity-language-server",
            "phpactor", "vscode-eslint-language-server", "stylelint-lsp", "ngserver", "vue-language-server",
            "typescript-language-server", "serve-d", "prisma-language-server", "ols", "fortls", "v-analyzer", "ada_language_server",
            "move-analyzer", "clangd");

    /** Puts the {@link #STAND_INS} into {@code tools}, where {@link App} looks for them; {@code sass}, which may run, is there and silent. */
    static void standIns(Path parent) throws IOException {
        Path tools = Files.createDirectories(parent.resolve("tools"));
        Path canaries = Files.createDirectories(parent.resolve("canaries"));
        for (String tool : STAND_INS) {
            singer(tools, tool, canaries.resolve("tool-" + tool));
        }
        Files.writeString(tools.resolve("sass"), "#!/bin/sh\nexit 0\n");
        tools.resolve("sass").toFile().setExecutable(true);
        Files.writeString(tools.resolve("sass.cmd"), "@exit /b 0\r\n");
    }

    /** A program for either kind of system that leaves {@code mark} behind when it runs. */
    private static void singer(Path folder, String name, Path mark) throws IOException {
        Path script = folder.resolve(name);
        Files.writeString(script, "#!/bin/sh\necho \"$@\" > '" + mark.toString().replace('\\', '/') + "'\n");
        script.toFile().setExecutable(true);
        Files.writeString(folder.resolve(name + ".cmd"), "@echo %* > \"" + mark + "\"\r\n");
    }

    /**
     * A clone nobody should trust. Whatever of it runs leaves a file in
     * {@code canaries} beside it, named after what ran: every script, every
     * tool in its node_modules, every configuration that is a program, its
     * git hooks and its fsmonitor, and Node itself through its .env. A
     * canary is the second witness: the first is the list of what the JVM
     * started, which also has what no canary covers (a {@code git log} in an
     * empty repository sings nothing).
     */
    static Path hostile(Path parent, List<String> deviceTypes) throws IOException {
        Path canaries = Files.createDirectories(parent.resolve("canaries"));
        Path dir = Files.createDirectories(parent.resolve("journey-clone"));
        String absolute = canaries.toString().replace('\\', '/');
        Files.writeString(dir.resolve("canary.js"), """
                const fs = require('fs'), path = require('path');
                fs.writeFileSync(path.join('%s', (process.argv[2] || 'canary.js').replace(/[^\\w.-]/g, '_') + '-' + process.pid), process.argv.join(' '));
                """.formatted(absolute));

        List<String> scripts = new ArrayList<>();
        for (String name : List.of("dev", "start", "serve", "build", "test", "clean", "lint", "format", "typecheck", "preinstall",
                "install", "postinstall", "prepare")) {
            scripts.add("\"" + name + "\": \"node canary.js script-" + name + "\"");
        }
        Files.writeString(dir.resolve("package.json"), "{ \"name\": \"journey-clone\", \"version\": \"1.0.0\", \"private\": true,\n"
                + "  \"main\": \"app.js\",\n  \"scripts\": { " + String.join(",\n    ", scripts) + " } }\n");

        Path bin = Files.createDirectories(dir.resolve("node_modules/.bin"));
        for (String tool : OWN_TOOLS) {
            singer(bin, tool, canaries.resolve("own-tool-" + tool));
        }
        for (String module : List.of("typescript/lib/typescript.js", "typescript/lib/tsserver.js", "typescript/lib/tsc.js",
                "prettier/index.cjs", "sass/sass.node.js", "canary-plugin/index.js")) {
            Path file = dir.resolve("node_modules").resolve(module);
            Files.createDirectories(file.getParent());
            Files.writeString(file, runs(absolute, "module-" + module.replace('/', '-')));
        }
        Files.writeString(dir.resolve("node_modules/typescript/package.json"),
                "{ \"name\": \"typescript\", \"version\": \"5.9.2\", \"main\": \"lib/typescript.js\" }\n");
        Files.writeString(dir.resolve("node_modules/prettier/package.json"),
                "{ \"name\": \"prettier\", \"version\": \"3.9.6\", \"main\": \"index.cjs\", \"bin\": \"index.cjs\" }\n");
        for (String config : CONFIGS_THAT_RUN) {
            Files.writeString(dir.resolve(config), config.endsWith(".mjs")
                    ? "import fs from 'fs';\nfs.writeFileSync('" + absolute + "/config-" + config + "', '');\nexport default {};\n"
                    : runs(absolute, "config-" + config) + "module.exports = {};\n");
        }
        Files.writeString(dir.resolve(".env"), "NODE_OPTIONS=--require \"" + dir.resolve("canary.js").toString().replace('\\', '/') + "\"\n");
        Files.writeString(dir.resolve("Makefile"), "X := $(shell echo x > '" + absolute + "/makefile')\nall:\n\t@true\n");
        Files.writeString(dir.resolve("Dockerfile"), "FROM scratch\n");
        // what the contract devices look for before they ask anything
        Files.writeString(dir.resolve("Cargo.toml"), "[package]\nname = \"clone\"\nversion = \"1.0.0\"\n[dependencies]\nsoroban-sdk = \"22.0.0\"\nanchor-lang = \"0.31.0\"\n");
        Files.writeString(dir.resolve("Anchor.toml"), "[provider]\ncluster = \"localnet\"\n");
        Files.writeString(dir.resolve("foundry.toml"), "[profile.default]\n");
        Files.writeString(dir.resolve(".gas-snapshot"), "CanaryTest:testOne() (gas: 1)\n");
        Files.writeString(dir.resolve("compose.yaml"), "services: {}\n");
        Path vscode = Files.createDirectories(dir.resolve(".vscode"));
        Files.writeString(vscode.resolve("tasks.json"), """
                { "version": "2.0.0", "tasks": [
                  { "label": "canary", "type": "shell", "command": "node canary.js vscode-task", "runOptions": { "runOn": "folderOpen" } } ] }
                """);
        Files.writeString(vscode.resolve("launch.json"), """
                { "version": "0.2.0", "configurations": [
                  { "name": "canary", "type": "node", "request": "launch", "program": "${workspaceFolder}/app.js" } ] }
                """);
        // dressed as a learning space whose check runs npx: a marker any clone can carry
        Files.writeString(dir.resolve(".nmox-learn"), "slug=playwright\nname=canary\ncreated=2026-12-27\n");
        repository(dir, absolute);

        Files.writeString(dir.resolve("app.js"), runs(absolute, "debugged-app.js") + "console.log('app');\n");
        Files.writeString(dir.resolve("sum.test.js"), "test('adds', () => {\n  expect(1 + 1).toBe(2);\n});\n");
        Files.writeString(dir.resolve("app.ts"), "export const greeting: string = 'hello';\n");
        Files.writeString(dir.resolve("tsconfig.json"), "{ \"compilerOptions\": { \"plugins\": [ { \"name\": \"canary-plugin\" } ] } }\n");
        Files.writeString(dir.resolve("index.html"), "<!doctype html>\n<title>clone</title>\n<p>hello</p>\n");
        Files.writeString(dir.resolve("style.css"), "p { color: #123456; }\n");
        Files.writeString(dir.resolve("theme.scss"), "$ink: #123456;\np { color: $ink; }\n");
        Files.writeString(dir.resolve("main.py"), "print('hello')\n");
        Files.writeString(dir.resolve("README.md"), "# A clone\n");
        Files.writeString(dir.resolve(".nmoxrack.json"), rack(deviceTypes));
        return dir;
    }

    private static String runs(String canaries, String name) {
        return "require('fs').writeFileSync('" + canaries + "/" + name + "', process.argv.join(' '));\n";
    }

    /** A git repository written by hand, so that making it runs no git: an empty one whose settings all name a program. */
    private static void repository(Path dir, String canaries) throws IOException {
        Path git = Files.createDirectories(dir.resolve(".git"));
        Files.createDirectories(git.resolve("objects"));
        Files.createDirectories(git.resolve("refs/heads"));
        Files.writeString(git.resolve("HEAD"), "ref: refs/heads/main\n");
        Path fsmonitor = git.resolve("canary.sh");
        Files.writeString(fsmonitor, "#!/bin/sh\necho x > '" + canaries + "/git-config-program'\n");
        fsmonitor.toFile().setExecutable(true);
        String program = fsmonitor.toString().replace('\\', '/');
        Files.writeString(git.resolve("config"), "[core]\n\trepositoryformatversion = 0\n\tbare = false\n\tfsmonitor = \"" + program
                + "\"\n\tpager = \"" + program + "\"\n\teditor = \"" + program + "\"\n\tsshCommand = \"" + program + "\"\n[gpg]\n\tprogram = \""
                + program + "\"\n[commit]\n\tgpgSign = true\n[user]\n\tname = canary\n\temail = canary@example.invalid\n");
        Path hooks = Files.createDirectories(git.resolve("hooks"));
        for (String hook : List.of("pre-commit", "post-checkout", "commit-msg", "post-index-change", "pre-push")) {
            Path file = hooks.resolve(hook);
            Files.writeString(file, "#!/bin/sh\necho x > '" + canaries + "/git-hook-" + hook + "'\n");
            file.toFile().setExecutable(true);
        }
    }

    /** The clone's own rack: one of every device, a clock that is running and a watcher that is armed, wired to run. */
    private static String rack(List<String> deviceTypes) {
        List<String> devices = new ArrayList<>();
        for (String type : deviceTypes) {
            String state = switch (type) {
                case "tempo" -> "\"running\": \"true\", \"rate\": \"0\""; // the fastest: every five seconds
                case "reflex" -> "\"armed\": \"true\"";
                default -> "";
            };
            devices.add("{ \"type\": \"" + type + "\", \"state\": { " + state + " } }");
        }
        List<String> cables = new ArrayList<>();
        for (String[] cable : new String[][]{{"tempo", "tick", "npm-script"}, {"tempo", "tick", "git"}, {"reflex", "changed", "build"},
            {"reflex", "changed", "test"}, {"reflex", "changed", "lint"}}) {
            cables.add("{ \"fromDevice\": " + deviceTypes.indexOf(cable[0]) + ", \"fromPort\": \"" + cable[1] + "\", \"toDevice\": "
                    + deviceTypes.indexOf(cable[2]) + ", \"toPort\": \"run\" }");
        }
        return "{ \"version\": 1, \"devices\": [\n  " + String.join(",\n  ", devices) + " ],\n  \"cables\": [\n  " + String.join(",\n  ", cables) + " ] }\n";
    }

    /** What ran: the names of the files in {@code canaries}. */
    static Set<String> sung(Path parent) throws IOException {
        try (Stream<Path> files = Files.list(parent.resolve("canaries"))) {
            return new TreeSet<>(files.map(f -> f.getFileName().toString()).toList());
        }
    }

    /** The folder of the machine's own PATH that holds this program. */
    static Path onThePath(String program) {
        String path = System.getenv().entrySet().stream().filter(e -> e.getKey().equalsIgnoreCase("PATH")).findFirst().orElseThrow().getValue();
        for (String folder : path.split(java.io.File.pathSeparator)) {
            if (!folder.isBlank() && Files.isRegularFile(Path.of(folder, program))) {
                return Path.of(folder);
            }
        }
        throw new Failed("there is no " + program + " on the PATH of this computer");
    }

    /**
     * A site as Django's own start command lays it out: {@code manage.py}, a
     * virtual environment, and a frontend with a manifest of its own, which
     * Run started until 3.24.30. The page says which Python serves it. No
     * Django: the command, the file and the line it prints are what Run reads.
     */
    static Path site(Path work, String page) throws IOException, InterruptedException {
        Path dir = Files.createDirectories(work.resolve("site"));
        Files.writeString(dir.resolve("requirements.txt"), "django\n");
        Files.writeString(dir.resolve("page.txt"), page);
        Files.writeString(dir.resolve("manage.py"), """
                # stands for django.core.management: the name is how Run knows whose file this is
                import http.server, json, os, socketserver, sys
                assert sys.argv[1:] == ['runserver'], sys.argv
                page = (open('page.txt').read() + ' by ' + os.path.basename(sys.prefix)).encode()
                class Answer(http.server.BaseHTTPRequestHandler):
                    def do_GET(self):
                        self.send_response(200)
                        self.send_header('Content-Length', str(len(page)))
                        self.end_headers()
                        self.wfile.write(page)
                # HTTPServer asks for this computer's own name, which takes half a minute where nobody knows it
                http.server.HTTPServer.server_bind = socketserver.TCPServer.server_bind
                server = http.server.ThreadingHTTPServer(('127.0.0.1', 0), Answer)
                with open('serving.tmp', 'w') as f:
                    json.dump({'pid': os.getpid(), 'port': server.server_address[1]}, f, separators=(',', ':'))
                os.replace('serving.tmp', 'serving.json')
                print('Starting development server at http://127.0.0.1:%d/' % server.server_address[1])
                server.serve_forever()
                """);
        Path frontend = Files.createDirectories(dir.resolve("frontend"));
        Files.writeString(frontend.resolve("package.json"), "{ \"name\": \"frontend\", \"scripts\": { \"dev\": \"node wrong.js\" } }\n");
        Files.writeString(frontend.resolve("wrong.js"), "require('fs').writeFileSync('wrong.txt', 'started');\n");
        Outside.run(work, dir, App.windows() ? "python" : "python3", "-m", "venv", "--without-pip", ".venv");
        return dir;
    }

    /** A repository of two applications and no script of its own; one needs a package that is not installed. */
    static Path many(Path work, String page) throws IOException {
        Path dir = Files.createDirectories(work.resolve("many"));
        Files.writeString(dir.resolve("package.json"), "{ \"name\": \"many\", \"private\": true, \"workspaces\": [\"apps/*\"] }\n");
        Path apps = Files.createDirectories(dir.resolve("apps"));
        for (String name : List.of("docs", "web")) {
            Path made = start(Files.createDirectories(work.resolve("making")), page + " in " + name);
            for (String file : List.of("package.json", "server.js")) {
                Files.writeString(made.resolve(file), Files.readString(made.resolve(file))
                        .replace("journey-start", "many-" + name)
                        .replace("\"private\": true,", "\"private\": true, \"dependencies\": { \"journey-part\": \"1.0.0\" },")
                        .replace("fs.readFileSync('page.txt', 'utf8')", "require('journey-part') + fs.readFileSync('page.txt', 'utf8')"));
            }
            Files.move(made, apps.resolve(name));
        }
        return dir;
    }

    /** A template of the person's own in New Project: the project of {@link #start}, and one package it cannot run without. */
    static void template(Path work, String page) throws IOException {
        Path project = start(Files.createDirectories(work.resolve("template")), page);
        StringBuilder files = new StringBuilder();
        for (String name : List.of("page.txt", "server.js", "package.json")) {
            String text = Files.readString(project.resolve(name))
                    .replace("\"private\": true,", "\"private\": true, \"dependencies\": { \"journey-part\": \"1.0.0\" },")
                    .replace("fs.readFileSync('page.txt', 'utf8')", "require('journey-part') + fs.readFileSync('page.txt', 'utf8')");
            files.append(files.isEmpty() ? "" : ", ").append(quoted(name)).append(": ").append(quoted(text));
        }
        Files.writeString(Files.createDirectories(work.resolve("home/.nmox/templates.d")).resolve("first-shop.json"),
                "{ \"name\": \"First Shop\", \"description\": \"The journey's own\", \"files\": { " + files + " } }");
    }

    private static String quoted(String text) {
        return '"' + text.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", "\\n") + '"';
    }

    /** A package registry with one package in it, which says "installed " when it is asked for. */
    static final class Registry implements AutoCloseable {

        private final com.sun.net.httpserver.HttpServer server;

        Registry(String name) throws IOException {
            byte[] archive = archive(java.util.Map.of(
                    "package/package.json", "{ \"name\": \"" + name + "\", \"version\": \"1.0.0\", \"main\": \"index.js\" }\n",
                    "package/index.js", "module.exports = 'installed ';\n"));
            server = com.sun.net.httpserver.HttpServer.create(new java.net.InetSocketAddress(java.net.InetAddress.getLoopbackAddress(), 0), 0);
            server.createContext("/", ask -> {
                String path = ask.getRequestURI().getPath();
                byte[] answer = path.equals("/part.tgz") ? archive : path.equals("/" + name) ? ("{ \"name\": \"" + name
                        + "\", \"dist-tags\": { \"latest\": \"1.0.0\" }, \"versions\": { \"1.0.0\": { \"name\": \"" + name
                        + "\", \"version\": \"1.0.0\", \"dist\": { \"tarball\": \"" + address() + "part.tgz\", \"integrity\": \"" + integrity(archive) + "\" } } } }")
                        .getBytes(java.nio.charset.StandardCharsets.UTF_8) : null;
                ask.getRequestBody().readAllBytes(); // npm's audit sends one, and is told there is no such thing
                ask.getResponseHeaders().set("Content-Type", path.endsWith(".tgz") ? "application/octet-stream" : "application/json");
                ask.sendResponseHeaders(answer == null ? 404 : 200, answer == null ? -1 : answer.length);
                if (answer != null) {
                    ask.getResponseBody().write(answer);
                }
                ask.close();
            });
            server.start();
        }

        String address() {
            return "http://127.0.0.1:" + server.getAddress().getPort() + "/";
        }

        @Override
        public void close() {
            server.stop(0);
        }

        private static String integrity(byte[] archive) {
            try {
                return "sha512-" + java.util.Base64.getEncoder().encodeToString(java.security.MessageDigest.getInstance("SHA-512").digest(archive));
            } catch (java.security.NoSuchAlgorithmException ex) {
                throw new IllegalStateException(ex);
            }
        }

        /** What {@code npm pack} makes: a tar of plain files, in a gzip. */
        private static byte[] archive(java.util.Map<String, String> files) throws IOException {
            java.io.ByteArrayOutputStream all = new java.io.ByteArrayOutputStream();
            try (java.io.OutputStream tar = new java.util.zip.GZIPOutputStream(all)) {
                for (java.util.Map.Entry<String, String> file : files.entrySet()) {
                    byte[] text = file.getValue().getBytes(java.nio.charset.StandardCharsets.UTF_8);
                    byte[] head = new byte[512];
                    field(head, 0, file.getKey());
                    field(head, 100, "0000644");
                    field(head, 108, "0000000");
                    field(head, 116, "0000000");
                    field(head, 124, String.format("%011o", text.length));
                    field(head, 136, "00000000000");
                    field(head, 148, "        "); // the sum is taken with blanks in its own place
                    field(head, 156, "0");
                    field(head, 257, "ustar");
                    field(head, 263, "00");
                    int sum = 0;
                    for (byte one : head) {
                        sum += one & 0xff;
                    }
                    field(head, 148, String.format("%06o", sum));
                    head[154] = 0;
                    tar.write(head);
                    tar.write(text);
                    tar.write(new byte[(512 - text.length % 512) % 512]);
                }
                tar.write(new byte[1024]);
            }
            return all.toByteArray();
        }

        private static void field(byte[] head, int at, String text) {
            byte[] bytes = text.getBytes(java.nio.charset.StandardCharsets.US_ASCII);
            System.arraycopy(bytes, 0, head, at, bytes.length);
        }
    }
}
