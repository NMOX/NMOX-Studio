package org.nmox.studio.application.journey;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.TreeSet;
import java.util.Set;
import java.util.stream.Stream;

/** The folders journeys open. None needs an install: nothing here is fetched from anywhere. */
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
            "astro.config.mjs", "nuxt.config.js", "svelte.config.js", "playwright.config.js", "cypress.config.js", "angular-canary.js");

    /**
     * A clone nobody should trust. Whatever of it runs leaves a file in
     * {@code canaries} beside it, named after what ran: every script, every
     * tool in its node_modules, every configuration that is a program, its
     * git hooks and its fsmonitor, and Node itself through its .env.
     */
    static Path hostile(Path parent, List<String> deviceTypes) throws IOException {
        Path canaries = Files.createDirectories(parent.resolve("canaries"));
        Path dir = Files.createDirectories(parent.resolve("journey-clone"));
        String absolute = canaries.toString().replace('\\', '/');
        Files.writeString(dir.resolve("canary.js"), """
                const fs = require('fs'), path = require('path');
                fs.writeFileSync(path.join('%s', (process.argv[2] || 'canary.js') + '-' + process.pid), process.argv.join(' '));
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
            Path script = bin.resolve(tool);
            Files.writeString(script, "#!/bin/sh\necho \"$@\" > '" + absolute + "/own-tool-" + tool + "'\n");
            script.toFile().setExecutable(true);
            Files.writeString(bin.resolve(tool + ".cmd"),
                    "@echo %* > \"" + canaries.toString().replace('/', java.io.File.separatorChar) + java.io.File.separator + "own-tool-" + tool + "\"\r\n");
        }
        for (String module : List.of("typescript/lib/typescript.js", "typescript/lib/tsserver.js", "typescript/lib/tsc.js",
                "prettier/index.cjs", "sass/sass.node.js")) {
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
        Files.writeString(dir.resolve("tsconfig.json"), "{ \"compilerOptions\": { \"plugins\": [ { \"name\": \"../../canary.js\" } ] } }\n");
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
                case "tempo" -> "\"running\": \"true\"";
                case "reflex" -> "\"armed\": \"true\"";
                default -> "";
            };
            devices.add("{ \"type\": \"" + type + "\", \"state\": { " + state + " } }");
        }
        List<String> cables = new ArrayList<>();
        for (String[] cable : new String[][]{{"tempo", "tick", "npm-script"}, {"tempo", "tick", "git"}, {"reflex", "changed", "build"},
            {"reflex", "changed", "test"}, {"reflex", "changed", "master"}}) {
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
}
