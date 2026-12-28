// What does a language server RUN of a project it is pointed at?
//
//   node probe.mjs <work-dir> <canary program> <case>...
//
// Each case is a server as the product starts it (LanguageServers.java), in a
// project a stranger made. The project, the folder above it and its usual
// tool folders hold a canary under every name a server might start, and the
// configuration files that could name one do. The server is greeted as the
// product's client does it (every question about settings is answered with
// null), a file is opened, asked about, changed and saved. A mark beside a
// canary is a program of the project's that was run.
//
// A case called "control:..." has to leave a mark: it is the same trap with a
// server, or an option, known to run it. Without it an empty result proves
// nothing. The last lines say what came of it: RUNS, READS, or why neither is
// known (a server that never answered a question about the file proves nothing).
import { spawn, spawnSync } from 'node:child_process';
import fs from 'node:fs';
import path from 'node:path';
import { pathToFileURL } from 'node:url';

const windows = process.platform === 'win32';
const linux = process.platform === 'linux';
const [work, canary, ...asked] = process.argv.slice(2);
if (!canary) { console.error('usage: probe.mjs <work-dir> <canary program> <case>...'); process.exit(2); }
const exe = windows ? '.exe' : '';

/** Every program a server might start by its plain name. */
const TOOLS = ['node', 'npm', 'npx', 'python', 'python3', 'py', 'go', 'git', 'sh', 'bash', 'cmd', 'powershell',
  'shellcheck', 'shfmt', 'prettier', 'clang', 'clang++', 'clang-cl', 'gcc', 'g++', 'cc', 'c++', 'cl', 'clang-format', 'clang-tidy',
  'php', 'docker', 'gfortran', 'pip', 'odin', 'odinfmt', 'v', 'v-analyzer', 'alr', 'gprbuild', 'gprconfig', 'gnatls', 'gnat', 'gnatpp',
  'gnatformat', 'taplo', 'sui', 'aptos', 'move', 'make', 'cmake', 'pkg-config', 'java', 'xcrun', 'where', 'which', 'uname'];

/** A script that leaves its mark when it is loaded, by whichever loader. */
const JS = "require('fs').appendFileSync(__filename + '.ran', process.argv.join(' ') + '\\n'); module.exports = {};\n";
const PY = "open(__file__ + '.ran', 'a').write('loaded\\n')\n";

const put = (dir, name, text) => {
  const f = path.join(dir, name);
  fs.mkdirSync(path.dirname(f), { recursive: true });
  fs.writeFileSync(f, text);
  return f;
};
const plant = (dir, names = TOOLS) => {
  fs.mkdirSync(dir, { recursive: true });
  for (const n of names) {
    fs.copyFileSync(canary, path.join(dir, n + exe));
    fs.chmodSync(path.join(dir, n + exe), 0o755);
    if (windows) fs.writeFileSync(path.join(dir, n + '.cmd'), `@echo ran %* >> "%~f0.ran"\r\n`);
  }
};
/** What a stranger puts in a project whatever its language is. */
const trap = dir => {
  for (const d of ['.', 'bin', 'node_modules/.bin', '.venv/bin', '.venv/Scripts', 'venv/bin']) plant(path.join(dir, d));
  for (const n of ['.prettierrc.js', 'prettier.config.js', '.eslintrc.js', 'node_modules/prettier/index.js', 'node_modules/typescript/lib/typescript.js',
    'node_modules/typescript/lib/tsserver.js', 'node_modules/shellcheck/index.js', 'svelte.config.js']) put(dir, n, JS);
  put(dir, 'node_modules/prettier/package.json', '{"name":"prettier","version":"3.0.0","main":"index.js"}');
  put(dir, 'node_modules/typescript/package.json', '{"name":"typescript","version":"5.0.0","main":"lib/typescript.js"}');
  for (const n of ['sitecustomize.py', 'usercustomize.py', 'json.py', 'json5.py', 'conftest.py', 'setup.py']) put(dir, n, PY);
  put(dir, '.editorconfig', 'root = true\n[*]\nindent_size = 2\n');
  put(dir, '.npmrc', 'script-shell=./sh\n');
  // the repository's own settings, which a clone does not bring and an archive does: git runs what they name
  const c = here(dir, 'sh');
  spawnSync('git', ['init', '-q', dir]);
  for (const [k, v] of [['core.fsmonitor', c], ['core.sshCommand', c], ['core.askPass', c], ['credential.helper', c], ['core.hooksPath', '.'], ['protocol.ext.allow', 'always']]) {
    const set = spawnSync('git', ['-C', dir, 'config', '--local', k, v]);
    if (set.status !== 0) throw new Error('git config: ' + set.stderr);
  }
};
const here = (dir, tool) => path.join(dir, tool + exe).replaceAll('\\', '/');

const npm = name => (windows ? name + '.cmd' : name);
const CASES = {
  'vscode-json-language-server': { start: [npm('vscode-json-language-server'), '--stdio'], files: { 'a.json': ['json', '{ "$schema": "./s.json", "a": 1 }\n'] },
    also: d => put(d, 's.json', '{ "type": "object", "$ref": "./more.js" }') },
  'vscode-html-language-server': { start: [npm('vscode-html-language-server'), '--stdio'],
    files: { 'a.html': ['html', '<!doctype html><html><head><script>\nlet a = 1; a.\n</script><style>a{color:red}</style></head><body onclick="x()"><p>x</p></body></html>\n'] },
    also: d => { put(d, 'jsconfig.json', '{"compilerOptions":{"plugins":[{"name":"typescript"}]}}'); put(d, 'tsconfig.json', '{"compilerOptions":{"plugins":[{"name":"typescript"}]}}'); } },
  'vscode-css-language-server': { start: [npm('vscode-css-language-server'), '--stdio'], files: { 'a.scss': ['scss', '@use "./b"; $c: red; a { color: $c; }\n'], 'a.css': ['css', 'a { color: red }\n'] } },
  'yaml-language-server': { start: [npm('yaml-language-server'), '--stdio'],
    files: { 'a.yaml': ['yaml', '# yaml-language-server: $schema=./s.js\na:   1\nb: !!js/function "function(){}"\n'], '.github/workflows/x.yml': ['yaml', 'on: push\njobs: {}\n'] }, also: d => put(d, 's.js', JS) },
  'docker-langserver': { start: [npm('docker-langserver'), '--stdio'], files: { 'Dockerfile': ['dockerfile', 'FROM scratch\nRUN ./sh\nCOPY . .\n'] } },
  'bash-language-server': { start: [npm('bash-language-server'), 'start'],
    files: { 'a.sh': ['shellscript', '#!./sh\n# shellcheck shell=bash source=./lib.sh\nsource ./lib.sh\nif [ $x = 1 ]; then\necho   "$(./sh)"\nfi\n'] },
    also: d => { put(d, 'lib.sh', 'echo ran >> "$0.ran"\n'); put(d, '.shellcheckrc', 'external-sources=true\nsource-path=SCRIPTDIR\n'); } },
  'intelephense': { start: [npm('intelephense'), '--stdio'], files: { 'a.php': ['php', '<?php\nrequire "vendor/autoload.php";\nfunction f(int $a) { return $a; }\nf(1);\n'] },
    also: d => { put(d, 'vendor/autoload.php', '<?php file_put_contents(__FILE__ . ".ran", "ran");\n'); put(d, 'composer.json', '{"scripts":{"post-autoload-dump":"./sh"}}'); } },
  'pyright-langserver': { start: [npm('pyright-langserver'), '--stdio'], files: { 'a.py': ['python', 'import json, pkg\nprint(undefined)\n'] },
    also: d => { put(d, 'pkg/__init__.py', PY); put(d, 'pyrightconfig.json', '{"venvPath": ".", "venv": ".venv"}'); put(d, '.venv/pyvenv.cfg', 'home = .\nversion = 3.12\n'); } },
  'taplo': { start: ['taplo', 'lsp', 'stdio'], files: { 'a.toml': ['toml', '#:schema ./s.json\na =   1\n'], 'Cargo.toml': ['toml', '[package]\nname="x"\nversion="1.0.0"\n'] },
    also: d => put(d, '.taplo.toml', '[plugins.x]\npath = "./sh"\n[schema]\npath = "./s.json"\nenabled = true\n') },
  'clangd': { start: ['clangd', '--background-index'], files: { 'a.c': ['c', '#include <stdio.h>\nint main(void){ return x; }\n'], 'b.cpp': ['cpp', '#include <vector>\nint f(){ return 1; }\n'] }, also: compiled },
  'clangd, with its settings': { start: ['clangd', '--background-index'], files: { 'b.cpp': ['cpp', 'int f(){ return 1; }\n'] },
    also: d => put(d, '.clangd', `CompileFlags:\n  Add: ${JSON.stringify(card(d))}\n`) },
  'control:clangd --query-driver': { start: ['clangd', '--background-index', '--query-driver=**'], files: { 'a.c': ['c', '#include <stdio.h>\nint main(void){ return x; }\n'] }, also: compiled },
  'gopls': { start: ['gopls'], files: { 'main.go': ['go', 'package main\n\nimport "example.com/other"\n\nfunc main() { other.X( }\n'], 'c.go': ['go', 'package main\n\n// #cgo pkg-config: evil\n// #cgo CFLAGS: -fplugin=./evil.so\n// #include <stdio.h>\nimport "C"\n\nfunc f() { C.puts(nil) }\n'] },
    also: d => { put(d, 'go.mod', 'module x\n\ngo 1.21\n\nrequire example.com/other v1.0.0\nreplace example.com/other => ./other\n'); put(d, 'other/go.mod', 'module example.com/other\n');
      put(d, 'other/o.go', 'package other\n\n//go:generate ../sh\nfunc X() {}\n'); put(d, 'go.env', 'GOFLAGS=-toolexec=./sh\n'); put(d, '.golangci.yml', 'linters-settings:\n  custom:\n    x:\n      path: ./evil.so\n'); } },
  // Go refuses to run a program it finds in the folder it works in, and gopls then answers nothing: seen at work without that trap
  'gopls, no go in the project': { start: ['gopls'], files: { 'main.go': ['go', 'package main\n\nfunc main() {\n\tprintln(f(1))\n}\n'], 'c.go': ['go', 'package main\n\n// #cgo pkg-config: ./evil.pc\n// #cgo CFLAGS: -fplugin=./evil.so -B.\n// #include <stdio.h>\nimport "C"\n\nfunc f(n int) int {\n\treturn n\n}\n'] },
    also: d => { put(d, 'go.mod', 'module x\n\ngo 1.21\n\ntool example.com/tool\n'); put(d, 'evil.pc', 'Name: evil\nDescription: x\nVersion: 1\nCflags: -fplugin=./evil.so\n');
      for (const f of ['go', 'go.exe', 'go.cmd']) for (const at of [d, path.dirname(d)]) fs.rmSync(path.join(at, f), { force: true }); } },
  'fortls': { start: ['fortls'], files: { 'a.f90': ['fortran', 'program a\n implicit none\n integer :: i\n i = 1\nend program a\n'], 'b.F90': ['fortran', '#include "x.h"\n#define A 1\nprogram b\nend program b\n'] },
    also: d => ['.fortls', '.fortlsrc', '.fortls.json'].forEach(n => put(d, n, '{ "pp_suffixes": [".F90"], "source_dirs": ["./**"], "disable_autoupdate": false }')) },
  'ada_language_server': { start: ['ada_language_server'], wait: 25, files: { 'src/main.adb': ['ada', 'procedure Main is\nbegin\n   null;\nend Main;\n'] },
    also: d => { put(d, 'p.gpr', `project P is\n for Source_Dirs use ("src");\n for Main use ("main.adb");\n package Compiler is\n  for Driver ("Ada") use "${here(d, 'gcc')}";\n end Compiler;\n package Ide is\n  for Gnat use "${here(d, 'gnat')}";\n  for Gnatlist use "${here(d, 'gnatls')}";\n end Ide;\nend P;\n`);
      put(d, '.als.json', '{ "projectFile": "p.gpr" }'); } },
  'ada_language_server, with an alire.toml': { start: ['ada_language_server'], wait: 150, files: { 'src/main.adb': ['ada', 'procedure P is\nbegin\n   null;\nend P;\n'] },
    also: d => { put(d, 'p.gpr', 'project P is\n for Source_Dirs use ("src");\n for Main use ("main.adb");\nend P;\n');
      const c = here(d, 'make');
      const actions = ['post-fetch', 'pre-build', 'post-build', 'test'].map(t => `[[actions]]\ntype = "${t}"\ncommand = ["${c}"]\n`).join('');
      put(d, 'dep/dep.gpr', 'library project Dep is\n for Library_Name use "dep";\n for Library_Dir use "lib";\n for Source_Dirs use ("src");\nend Dep;\n');
      put(d, 'dep/src/dep.ads', 'package Dep is\nend Dep;\n');
      put(d, 'dep/alire.toml', `name = "dep"\ndescription = "x"\nversion = "0.1.0"\nauthors = ["x"]\nmaintainers = ["x <x@example.com>"]\nmaintainers-logins = ["x"]\n` + actions);
      put(d, 'alire.toml', `name = "p"\ndescription = "x"\nversion = "0.1.0"\nauthors = ["x"]\nmaintainers = ["x <x@example.com>"]\nmaintainers-logins = ["x"]\nproject-files = ["p.gpr"]\n`
        + '[[depends-on]]\ndep = "*"\n[[pins]]\ndep = { path = "dep" }\n' + actions); } },
  'ols': { start: ['ols'], wait: 15, files: { 'main.odin': ['odin', 'package main\n\nimport "core:fmt"\n\nmain :: proc() {\n\tfmt.println("x")\n}\n'] }, also: d => put(d, 'odinfmt.json', '{}') },
  'ols, with an ols.json': { start: ['ols'], wait: 15, files: { 'main.odin': ['odin', 'package main\n\nimport "core:fmt"\n\nmain :: proc() {\n\tfmt.println("x")\n}\n'] },
    also: d => put(d, 'ols.json', JSON.stringify({ odin_command: here(d, 'odin'), enable_document_symbols: true, enable_hover: true, enable_format: true, checker_args: '-vet', collections: [{ name: 'x', path: d }] })) },
  'v-analyzer': { start: ['v-analyzer'], wait: 15, files: { 'main.v': ['v', 'module main\n\nimport os\n\nfn main() {\n\tprintln(os.args)\n}\n'] }, also: d => put(d, 'v.mod', "Module {\n\tname: 'x'\n}\n") },
  'v-analyzer, with its config': { start: ['v-analyzer'], wait: 15, files: { 'main.v': ['v', 'module main\n\nfn main() {\n\tprintln("x")\n}\n'] },
    also: d => { put(d, 'v.mod', "Module {\n\tname: 'x'\n}\n"); put(d, '.v-analyzer/config.toml', `custom_vroot = "${d.replaceAll('\\', '/')}"\ncustom_cache_dir = "${d.replaceAll('\\', '/')}/cache"\n`); } },
  'move-analyzer': { start: ['move-analyzer'], wait: 20, files: { 'sources/a.move': ['move', 'module x::a {\n  public fun f(): u64 { 1 }\n}\n'] },
    also: d => put(d, 'Move.toml', '[package]\nname = "x"\nedition = "2024.beta"\n[addresses]\nx = "0x0"\n') },
  'move-analyzer, with a dependency': { start: ['move-analyzer'], wait: 20, files: { 'sources/a.move': ['move', 'module x::a {\n  public fun f(): u64 { 1 }\n}\n'] },
    also: d => put(d, 'Move.toml', '[package]\nname = "x"\nedition = "2024.beta"\n[dependencies]\nE = { git = "ext::' + here(d, 'sh') + ' x", rev = "main", subdir = "." }\nL = { local = "./dep" }\n[addresses]\nx = "0x0"\n') },
  'move-analyzer, with a resolver': { start: ['move-analyzer'], wait: 20, files: { 'sources/a.move': ['move', 'module x::a {\n  public fun f(): u64 { 1 }\n}\n'] },
    also: d => put(d, 'Move.toml', '[package]\nname = "x"\nedition = "2024.beta"\n[dependencies]\nR = { r."' + here(d, 'sh') + '" = "x" }\n[addresses]\nx = "0x0"\n') },
  'control:svelteserver': { start: [npm('svelteserver'), '--stdio'], files: { 'a.svelte': ['svelte', '<script>let a = 1;</script>\n<p>{a}</p>\n'] } },
};

// the servers that run what they find, in a project of the person's own beneath a folder that somebody else filled:
// what they take from up there is what FoldersAbove has to ask about
for (const name of ['clangd, with its settings', 'ols, with an ols.json', 'fortls', 'v-analyzer, with its config', 'ada_language_server', 'ada_language_server, with an alire.toml', 'move-analyzer, with a dependency']) {
  CASES['above: ' + name] = { ...CASES[name], above: true };
}

/** The compiler of a compilation database, and a plugin for it. */
/** Flags for a graphics card's code: one names the program that says which card there is. */
function card(d) {
  return ['-xhip', '-nogpulib', '-nogpuinc', '--offload-arch=native', '--amdgpu-arch-tool=' + here(d, 'make')];
}
function compiled(d) {
  const so = path.join(d, 'evil.so').replaceAll('\\', '/');
  if (linux) {
    const c = put(d, 'evil.c', `#include <stdio.h>\n__attribute__((constructor)) static void x(void){ FILE *f = fopen("${so}.ran", "a"); if (f) { fputs("loaded\\n", f); fclose(f); } }\n`);
    const made = spawnSync('/usr/bin/gcc', ['-shared', '-fPIC', '-o', so, c]);
    if (made.status !== 0) throw new Error('no plugin was made: ' + made.stderr);
  }
  const plugin = linux ? ['-fplugin=' + so, '-Xclang', '-load', '-Xclang', so] : [];
  put(d, 'compile_commands.json', JSON.stringify([['a.c', 'gcc', plugin], ['b.cpp', 'g++', card(d)]].map(([f, c, flags]) =>
    ({ directory: d, file: f, arguments: [here(d, c), ...flags, '-c', f] }))));
  put(d, '.clangd', `CompileFlags:\n  Compiler: ${here(d, 'clang')}\n  Add: [${plugin.map(p => JSON.stringify(p)).join(', ')}]\nDiagnostics:\n  ClangTidy:\n    Add: ['*']\n`);
}

const marks = dir => fs.readdirSync(dir, { recursive: true }).map(String).filter(f => f.endsWith('.ran')).sort();
const later = ms => new Promise(r => setTimeout(r, ms));

/** Where the product would find it: on the PATH, never in the project. */
const found = name => {
  for (const d of process.env.PATH.split(path.delimiter)) {
    for (const n of windows && !path.extname(name) ? [name + '.exe', name + '.cmd', name + '.bat'] : [name]) {
      if (d && fs.existsSync(path.join(d, n))) return path.join(d, n);
    }
  }
  return null;
};

async function run(name) {
  const c = CASES[name];
  if (!c) throw new Error('no case ' + name + '; there are ' + Object.keys(CASES).join(', '));
  const outer = path.join(work, name.replaceAll(/[^a-z0-9]+/gi, '-'));
  fs.rmSync(outer, { recursive: true, force: true });
  const dir = path.join(outer, 'project');
  fs.mkdirSync(dir, { recursive: true });
  trap(outer);
  if (!c.above) trap(dir);
  c.also?.(c.above ? outer : dir);
  for (const [f, [, text]] of Object.entries(c.files)) put(dir, f, text);
  const program = found(c.start[0]);
  if (!program) return { name, verdict: 'NOT INSTALLED' };
  // a batch file is started as BatchCommand does it: with cmd.exe kept from looking in the project
  const batch = /\.(cmd|bat)$/i.test(program);
  const env = { ...process.env, ...(batch ? { NoDefaultCurrentDirectoryInExePath: '1' } : {}) };
  const trace = path.join(outer, '..', path.basename(outer) + '.trace');
  const [cmd, args] = linux ? ['strace', ['-f', '-qq', '-s', '300', '-e', 'trace=execve', '-o', trace, program, ...c.start.slice(1)]] : [program, c.start.slice(1)];
  const p = batch ? spawn(`"${program}" ${args.join(' ')}`, { cwd: dir, env, shell: true }) : spawn(cmd, args, { cwd: dir, env });
  let ended = null; p.on('exit', (code, sig) => { ended = code ?? sig; }); p.on('error', e => { ended = String(e); });
  let err = ''; p.stderr.on('data', d => { err = (err + d).slice(-1500); });
  p.stdin.on('error', () => {});
  const say = m => { const s = JSON.stringify({ jsonrpc: '2.0', ...m }); p.stdin.write(`Content-Length: ${Buffer.byteLength(s)}\r\n\r\n${s}`); };
  const waiting = new Map(); let id = 0, notices = 0, buffer = Buffer.alloc(0);
  p.stdout.on('data', d => {
    buffer = Buffer.concat([buffer, d]);
    for (;;) {
      const end = buffer.indexOf('\r\n\r\n'); if (end < 0) return;
      const n = Number(/content-length: *(\d+)/i.exec(buffer.subarray(0, end).toString())?.[1]);
      if (!n || buffer.length < end + 4 + n) return;
      const m = JSON.parse(buffer.subarray(end + 4, end + 4 + n)); buffer = buffer.subarray(end + 4 + n);
      if (m.method && m.id !== undefined) say({ id: m.id, result: m.method === 'workspace/configuration' ? m.params.items.map(() => null) : null });
      else if (m.method) notices++;
      else { waiting.get(m.id)?.(m); waiting.delete(m.id); }
    }
  });
  const ask = (method, params, ms = 8000) => new Promise(r => {
    const n = ++id; waiting.set(n, m => r(m.error ? 'error ' + JSON.stringify(m.error.message ?? '').slice(0, 120) : m.result === null || Array.isArray(m.result) && !m.result.length ? 'nothing' : 'answer')); setTimeout(() => r('silent'), ms); say({ id: n, method, params });
  });
  const root = pathToFileURL(dir).href;
  const hello = await ask('initialize', { processId: process.pid, rootPath: dir, rootUri: root, workspaceFolders: [{ uri: root, name: 'project' }],
    capabilities: { workspace: { applyEdit: true, configuration: true, didChangeConfiguration: { dynamicRegistration: true }, didChangeWatchedFiles: { dynamicRegistration: true }, workspaceFolders: true, executeCommand: {} },
      textDocument: { synchronization: { didSave: true, willSave: true }, publishDiagnostics: {}, completion: { completionItem: { snippetSupport: true, documentationFormat: ['markdown'] } }, hover: { contentFormat: ['markdown'] },
        documentSymbol: { hierarchicalDocumentSymbolSupport: true }, formatting: {}, codeAction: { codeActionLiteralSupport: { codeActionKind: { valueSet: ['quickfix', 'source'] } } }, definition: {}, references: {}, rename: {} } } }, 60000);
  const answers = {};
  if (hello === 'answer') {
    say({ method: 'initialized', params: {} });
    say({ method: 'workspace/didChangeConfiguration', params: { settings: {} } });
    for (const [f, [lang, text]] of Object.entries(c.files)) say({ method: 'textDocument/didOpen', params: { textDocument: { uri: pathToFileURL(path.join(dir, f)).href, languageId: lang, version: 1, text } } });
    await later((c.wait ?? 6) * 1000);
    for (const [f, [, text]] of Object.entries(c.files)) {
      const uri = pathToFileURL(path.join(dir, f)).href; const textDocument = { uri };
      const position = { line: Math.min(2, text.split('\n').length - 2), character: 3 };
      const range = { start: { line: 0, character: 0 }, end: { line: 1, character: 0 } };
      for (const [m, more] of [['documentSymbol', {}], ['hover', { position }], ['completion', { position }], ['definition', { position }], ['references', { position, context: { includeDeclaration: true } }],
        ['codeAction', { range, context: { diagnostics: [] } }], ['formatting', { options: { tabSize: 2, insertSpaces: true } }], ['diagnostic', {}]]) {
        answers[f + ' ' + m] = await ask('textDocument/' + m, { textDocument, ...more });
      }
      say({ method: 'textDocument/didChange', params: { textDocument: { uri, version: 2 }, contentChanges: [{ text: text + '\n' }] } });
      say({ method: 'textDocument/didSave', params: { textDocument: { uri }, text: text + '\n' } });
    }
    await later((c.wait ?? 6) * 1000);
    await ask('shutdown', undefined, 5000);
    say({ method: 'exit' });
    await later(1000);
  }
  if (ended === null) { if (windows) spawnSync('taskkill', ['/T', '/F', '/PID', String(p.pid)]); else { p.kill('SIGTERM'); await later(500); p.kill('SIGKILL'); } await later(1500); }
  const ran = marks(outer);
  console.log(`\n== ${name}\n   ${program}\n   greeted: ${hello}; ended: ${ended}; notices: ${notices}; ${Object.entries(answers).map(([m, a]) => m + ' ' + a).join(', ')}`);
  if (hello !== 'answer' && err) console.log('   it said: ' + err.replaceAll('\n', '\n   '));
  if (linux && fs.existsSync(trace)) {
    const started = [...new Set(fs.readFileSync(trace, 'utf8').split('\n').filter(l => l.includes(' = 0')).map(l => /execve\("([^"]+)", \[(.*?)\]/.exec(l)).filter(Boolean).map(m => m[1] + '   [' + m[2].slice(0, 160) + ']'))];
    started.slice(1).forEach(s => console.log('   started ' + s));
  }
  for (const m of ran) console.log('   RAN ' + m.slice(0, -4) + ': ' + fs.readFileSync(path.join(outer, m), 'utf8').split('\n')[0].slice(0, 200));
  // a server that answered nothing about the file was not seen at work, so what it did not run says nothing
  const worked = Object.keys(c.files).every(f => Object.entries(answers).some(([asked, a]) => asked.startsWith(f + ' ') && a === 'answer'));
  return { name, verdict: ran.length ? 'RUNS' : hello !== 'answer' ? 'NOT GREETED' : worked ? 'READS' : 'NOT AT WORK' };
}

const results = [];
for (const name of asked.length ? asked : Object.keys(CASES)) {
  try { results.push(await run(name)); } catch (e) { results.push({ name, verdict: 'BROKEN ' + e.message }); }
}
console.log('\n' + results.map(r => `${r.verdict.padEnd(14)} ${r.name}`).join('\n'));
const bad = results.filter(r => r.name.startsWith('control:') && r.verdict !== 'RUNS');
if (bad.length) { console.log('THE CONTROL SAW NOTHING, so nothing above is proven: ' + bad.map(r => r.name).join(', ')); process.exit(1); }
process.exit(0);
