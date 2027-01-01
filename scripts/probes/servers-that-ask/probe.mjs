// What does a language server that only READS ask the network for, because a file names an address?
//
//   [ONLY=<regex of cases>] [NMOX_GUARD=<another no-shares.cjs>] node probe.mjs <work-dir> [as-started|told-no]...
//
// A server that runs nothing of a project's starts in a folder nobody has
// trusted. Each case is such a server, started as the product starts it, in a
// project whose files name an address of their author's. The address is a trap
// on this machine: every name under nmox-probe.test leads here (setup.sh), each
// case has a name of its own, and the trap writes down who was asked for.
//
// "as-started" is the control: a case that asks there is a question that the
// trap can hear. "told-no" is the same server started as in a folder without
// trust, and there the trap must hear nothing. ASKS and SILENT are only said of
// a server that was seen at work on the file; the problems it published are
// printed, since "the schema could not be loaded" is the best sign that it came
// to the line and was turned away.
//
// On Windows a path can name another machine too (//host/share/file), and
// asking for it sends the person's sign-in. Those cases are named "share: ...",
// and what the system has a connection to is what says so. The cases named
// "link: ..." ask through a link in the project, whose target is such a path.
import { spawn, spawnSync } from 'node:child_process';
import { lookup } from 'node:dns/promises';
import fs from 'node:fs';
import http from 'node:http';
import net from 'node:net';
import path from 'node:path';
import { pathToFileURL } from 'node:url';

const later = ms => new Promise(r => setTimeout(r, ms));
const windows = process.platform === 'win32';
const linux = process.platform === 'linux';
const [work, ...modes] = process.argv.slice(2);
if (!work) { console.error('usage: probe.mjs <work-dir> [as-started|told-no]...'); process.exit(2); }

const PORT = 18080;
const SCHEMA = JSON.stringify({ type: 'object', properties: { a: { type: 'boolean' } } });
const heard = [];
const named = d => /[a-z0-9-]+\.nmox-probe\.test/.exec(d?.toString('latin1') ?? '')?.[0] ?? 'no name';
http.createServer((q, r) => {
  heard.push(`${q.method} ${q.headers.host}${q.url}`);
  r.setHeader('content-type', 'application/json'); r.end(SCHEMA);
}).on('clientError', (e, s) => { heard.push('TLS ' + named(e.rawPacket)); s.destroy(); }).listen(PORT, '127.0.0.1');
// a secure connection says the name it wants before anything else, and that is all there is to know
net.createServer(s => { s.on('error', () => {}); s.once('data', d => { heard.push('TLS ' + named(d)); s.destroy(); }); })
  .on('error', e => { console.log('no trap on 443: ' + e.message); process.exit(1); }).listen(443, '127.0.0.1');

const npm = name => (windows ? name + '.cmd' : name);
const json = [npm('vscode-json-language-server'), '--stdio'];
const yaml = [npm('yaml-language-server'), '--stdio'];
const taplo = ['taplo', 'lsp', 'stdio'];
const html = [npm('vscode-html-language-server'), '--stdio'];
const ts = [npm('typescript-language-server'), '--stdio'];
const tsc = ['tsc-native', '--lsp', '--stdio']; // TypeScript 7's compiler as a server, found by NMOX_TSC (setup.sh)
const css = [npm('vscode-css-language-server'), '--stdio'];
const remoteRef = u => ({ 's.json': JSON.stringify({ type: 'object', properties: { a: { $ref: u } } }) });
const GO = 'package main\n\nimport "HOST/other"\n\nfunc main() {\n\tother.X()\n}\n';

/** name → [command, language, file, text, other files]; u is the http address, s the https one, h the host. */
const CASES = {
  'json $schema http': (u) => [json, 'json', 'a.json', `{ "$schema": "${u}", "a": 1 }\n`],
  'json $schema https': (u, s) => [json, 'json', 'a.json', `{ "$schema": "${s}", "a": 1 }\n`],
  'json $ref in a local schema': (u) => [json, 'json', 'a.json', '{ "$schema": "./s.json", "a": 1 }\n', remoteRef(u)],
  'yaml modeline http': (u) => [yaml, 'yaml', 'a.yaml', `# yaml-language-server: $schema=${u}\na: 1\n`],
  'yaml modeline https': (u, s) => [yaml, 'yaml', 'a.yaml', `# yaml-language-server: $schema=${s}\na: 1\n`],
  'yaml $schema key': (u) => [yaml, 'yaml', 'a.yaml', `$schema: ${u}\na: 1\n`],
  'yaml $ref in a local schema': (u) => [yaml, 'yaml', 'a.yaml', '# yaml-language-server: $schema=./s.json\na: 1\n', remoteRef(u)],
  'toml directive http': (u) => [taplo, 'toml', 'a.toml', `#:schema ${u}\na = 1\n`],
  'toml directive https': (u, s) => [taplo, 'toml', 'a.toml', `#:schema ${s}\na = 1\n`],
  'toml $schema key': (u) => [taplo, 'toml', 'a.toml', `"$schema" = "${u}"\na = 1\n`],
  'toml .taplo.toml': (u) => [taplo, 'toml', 'a.toml', 'a = 1\n', { '.taplo.toml': `[schema]\nenabled = true\nurl = "${u}"\n\n[[rule]]\ninclude = ["*.toml"]\n[rule.schema]\nenabled = true\nurl = "${u}"\n` }],
  'toml $ref in a local schema': (u) => [taplo, 'toml', 'a.toml', '#:schema ./s.json\na = 1\n', remoteRef(u)],
  'html links': (u) => [html, 'html', 'a.html', `<!doctype html>\n<html><head><base href="${u}"><link rel="stylesheet" href="${u}"><script src="${u}"></script>\n<style>@import url("${u}");</style></head><body><img src="${u}"></body></html>\n`],
  'scss imports': (u) => [css, 'scss', 'a.scss', `@import url("${u}");\n@use "${u}";\n@import "${u}";\na { background: url("${u}") }\n/*# sourceMappingURL=${u} */\n`],
  'dockerfile image': (u, s, h) => [[npm('docker-langserver'), '--stdio'], 'dockerfile', 'Dockerfile', `# syntax=${h}/x:1\nFROM ${h}/x:\nFROM ${h}:${PORT}/x:1\nADD ${u} /x\n`],
  'shell sources': (u) => [[npm('bash-language-server'), 'start'], 'shellscript', 'a.sh', `#!/bin/bash\n# shellcheck source=${u}\nsource ${u}\necho $x\n`],
  'php composer': (u) => [[npm('intelephense'), '--stdio'], 'php', 'a.php', `<?php\ninclude "${u}";\nfunction f(int $a) { return $a; }\nf(1);\n`, { 'composer.json': `{"repositories":[{"type":"composer","url":"${u}"}],"require":{"x/y":"*"}}` }],
  'python settings': (u) => [[npm('pyright-langserver'), '--stdio'], 'python', 'a.py', 'import x\nprint(undefined)\n', { 'pyrightconfig.json': `{"extraPaths":["${u}"],"stubPath":"${u}"}`, 'requirements.txt': `x @ ${u}\n` }],
  'go.mod require': (u, s, h) => [['gopls'], 'go', 'main.go', GO.replace('HOST', h), { 'go.mod': `module x\n\ngo 1.21\n\nrequire ${h}/other v1.0.0\n`, 'go.sum': `${h}/other v1.0.0 h1:47DEQpj8HBSa+/TImW+5JCeuQeRkm5NMpJWZG3hSuFU=\n${h}/other v1.0.0/go.mod h1:47DEQpj8HBSa+/TImW+5JCeuQeRkm5NMpJWZG3hSuFU=\n` }],
  'go.mod require, no go.sum': (u, s, h) => [['gopls'], 'go', 'main.go', GO.replace('HOST', h), { 'go.mod': `module x\n\ngo 1.21\n\nrequire ${h}/other v1.0.0\n` }],
  'go.mod replace': (u, s, h) => [['gopls'], 'go', 'main.go', GO.replace('HOST', 'example.com'), { 'go.mod': `module x\n\ngo 1.21\n\nrequire example.com/other v1.0.0\nreplace example.com/other => ${h}/fork v1.0.0\n` }],
  'go import only': (u, s, h) => [['gopls'], 'go', 'main.go', GO.replace('HOST', h), { 'go.mod': 'module x\n\ngo 1.21\n' }],
};
for (const [who, server] of [['typescript', ts], ['tsc', tsc]]) {
  CASES[`${who}, addresses`] = u => [server, 'typescript', 'a.ts', `/// <reference path="${u}" />\nimport x from "${u}";\nconst n: number = "s";\nx;\n//# sourceMappingURL=${u}\n`,
    { 'tsconfig.json': JSON.stringify({ extends: u, $schema: u, compilerOptions: { typeRoots: [u], paths: { y: [u] } }, files: ['a.ts', u] }) }];
  CASES[`${who}, javascript with types to fetch`] = (u, s, h) => [server, 'javascript', 'a.js', `import x from "lodash";\nx.chunk([1]);\nlet n = 1; n.foo;\n`,
    { 'package.json': JSON.stringify({ name: 'x', dependencies: { lodash: u, express: '*' } }), '.npmrc': `registry=http://${h}:${PORT}/\n` }];
}
/** A file on another machine, as an address and as Windows writes and takes it. */
const SPELT = { address: h => `file://${h}/probe/`, 'long address': h => `file:////${h}/probe/`, slashes: h => `//${h}/probe/`, backslashes: h => `\\\\${h}\\probe\\` };
const quoted = JSON.stringify;
if (windows) {
  for (const [how, at] of Object.entries(SPELT)) {
    for (const [who, server] of [['typescript', ts], ['tsc', tsc]]) {
      const open = (text, config) => (u, s, h) => [server, 'typescript', 'a.ts', text(at(h)) + 'const n: number = "s";\nn;\n', config && { 'tsconfig.json': JSON.stringify(config(at(h))) }];
      CASES[`share: ${who} reference, ${how}`] = open(a => `/// <reference path="${a}o.d.ts" />\n`);
      CASES[`share: ${who} import, ${how}`] = open(a => `import ${quoted(a + 'o')};\n`);
      CASES[`share: ${who} extends, ${how}`] = open(() => '', a => ({ extends: a + 'tsconfig.json', files: ['a.ts'] }));
      CASES[`share: ${who} files, ${how}`] = open(() => '', a => ({ files: ['a.ts', a + 'o.d.ts'], compilerOptions: { typeRoots: [a] } }));
    }
    Object.assign(CASES, {
      [`share: json $schema, ${how}`]: (u, s, h) => [json, 'json', 'a.json', `{ "$schema": ${quoted(at(h) + 's.json')}, "a": 1 }\n`],
      [`share: yaml modeline, ${how}`]: (u, s, h) => [yaml, 'yaml', 'a.yaml', `# yaml-language-server: $schema=${at(h)}s.json\na: 1\n`],
      [`share: toml directive, ${how}`]: (u, s, h) => [taplo, 'toml', 'a.toml', `#:schema ${at(h)}s.json\na = 1\n`],
      [`share: toml path, ${how}`]: (u, s, h) => [taplo, 'toml', 'a.toml', 'a = 1\n', { '.taplo.toml': `[schema]\npath = ${quoted(at(h) + 's.json')}\nenabled = true\n` }],
      [`share: html links, ${how}`]: (u, s, h) => [html, 'html', 'a.html', `<!doctype html>\n<html><head><link rel="stylesheet" href="${at(h)}a.css"><script src="${at(h)}a.js"></script></head></html>\n`],
      [`share: scss imports, ${how}`]: (u, s, h) => [css, 'scss', 'a.scss', `@use ${quoted(at(h) + 'b')};\n@import ${quoted(at(h) + 'b')};\na { color: red }\n`],
      [`share: dockerfile, ${how}`]: (u, s, h) => [[npm('docker-langserver'), '--stdio'], 'dockerfile', 'Dockerfile', `FROM scratch\nCOPY ${at(h)}s.json /x\n`],
      [`share: shell source, ${how}`]: (u, s, h) => [[npm('bash-language-server'), 'start'], 'shellscript', 'a.sh', `#!/bin/bash\n# shellcheck source=${at(h)}lib.sh\nsource '${at(h)}lib.sh'\nshared\n. '${at(h)}lib.sh'\n`],
      [`share: php include, ${how}`]: (u, s, h) => [[npm('intelephense'), '--stdio'], 'php', 'a.php', `<?php\ninclude ${quoted(at(h) + 'a.php')};\nfunction f(int $a) { return $a; }\nf(1);\n`],
      [`share: python paths, ${how}`]: (u, s, h) => [[npm('pyright-langserver'), '--stdio'], 'python', 'a.py', 'import x\nprint(undefined)\n', { 'pyrightconfig.json': JSON.stringify({ extraPaths: [at(h)], stubPath: at(h), venvPath: at(h), venv: 'v' }) }],
      [`share: go.mod replace, ${how}`]: (u, s, h) => [['gopls'], 'go', 'main.go', GO.replace('HOST', 'example.com'), { 'go.mod': `module x\n\ngo 1.21\n\nrequire example.com/other v1.0.0\nreplace example.com/other => ${quoted(at(h) + 'other')}\n` }],
      [`share: go.work use, ${how}`]: (u, s, h) => [['gopls'], 'go', 'main.go', GO.replace('HOST', 'example.com'), { 'go.mod': 'module x\n\ngo 1.21\n', 'go.work': `go 1.21\n\nuse (\n\t.\n\t${quoted(at(h) + 'other')}\n)\n` }],
    });
  }
}

/** The same behind a link in the project, where no path in a file says so: `far` is the other machine's folder, the rest are its files. */
if (windows) {
  const to = (h, name) => ({ link: `\\\\${h}\\probe${name ? '\\' + name : ''}`, kind: name ? 'file' : 'dir' });
  for (const [who, server] of [['typescript', ts], ['tsc', tsc]]) {
    const open = (text, others) => (u, s, h) => [server, 'typescript', 'a.ts', text + 'const n: number = "s";\nn;\n', others(h)];
    CASES[`link: ${who} reference`] = open('/// <reference path="./o.d.ts" />\n', h => ({ 'o.d.ts': to(h, 'o.d.ts') }));
    CASES[`link: ${who} import`] = open('import "./far/o";\n', h => ({ far: to(h) }));
    CASES[`link: ${who} package`] = open('import "far";\n', h => ({ 'node_modules/far': to(h) }));
    CASES[`link: ${who} extends`] = open('', h => ({ 'base.json': to(h, 'tsconfig.json'), 'tsconfig.json': '{"extends":"./base.json","files":["a.ts"]}' }));
    CASES[`link: ${who} whole folder`] = open('', h => ({ 'src/far': to(h), 'tsconfig.json': '{}' }));
  }
  Object.assign(CASES, {
    'link: json $schema': (u, s, h) => [json, 'json', 'a.json', '{ "$schema": "./s.json", "a": 1 }\n', { 's.json': to(h, 's.json') }],
    'link: json $schema in a folder': (u, s, h) => [json, 'json', 'a.json', '{ "$schema": "./far/s.json", "a": 1 }\n', { far: to(h) }],
    'link: yaml modeline': (u, s, h) => [yaml, 'yaml', 'a.yaml', '# yaml-language-server: $schema=./s.json\na: 1\n', { 's.json': to(h, 's.json') }],
    'link: html links': (u, s, h) => [html, 'html', 'a.html', '<!doctype html>\n<html><head><link rel="stylesheet" href="far/a.css"><script src="far/a.js"></script></head></html>\n', { far: to(h) }],
    'link: scss imports': (u, s, h) => [css, 'scss', 'a.scss', '@use "b";\n@import "far/b";\na { color: red }\n', { '_b.scss': to(h, '_b.scss'), far: to(h) }],
    'link: dockerfile': (u, s, h) => [[npm('docker-langserver'), '--stdio'], 'dockerfile', 'Dockerfile', 'FROM scratch\nCOPY far/s.json /x\n', { far: to(h) }],
    'link: shell source': (u, s, h) => [[npm('bash-language-server'), 'start'], 'shellscript', 'a.sh', "#!/bin/bash\nsource ./lib.sh\nshared\n. ./far/lib.sh\n", { 'lib.sh': to(h, 'lib.sh'), far: to(h) }],
    'link: php include': (u, s, h) => [[npm('intelephense'), '--stdio'], 'php', 'a.php', '<?php\ninclude "b.php";\nfunction f(int $a) { return $a; }\nf(1);\n', { 'b.php': to(h, 'a.php'), far: to(h) }],
    'link: python paths': (u, s, h) => [[npm('pyright-langserver'), '--stdio'], 'python', 'a.py', 'import x\nimport far.x\nprint(undefined)\n', { 'x.py': to(h, 'x.py'), far: to(h) }],
  });
}

/** What a server is given in a folder without trust. Nothing listens on port 9 of this machine. */
const NOWHERE = 'http://127.0.0.1:9';
const NO = { HTTP_PROXY: NOWHERE, HTTPS_PROXY: NOWHERE, ALL_PROXY: NOWHERE, NO_PROXY: '', GOPROXY: 'off', GONOPROXY: 'none', GOTOOLCHAIN: 'local' };
/** And on Windows: a file that keeps Node's programs from other machines' files, and no ShellCheck, which follows a source line itself. */
const GUARD = path.resolve(process.env.NMOX_GUARD || path.join(import.meta.dirname, '../../../editor/src/main/release/lsp/no-shares.cjs')).replaceAll('\\', '/');
const NO_SHARES = { NODE_OPTIONS: `--require "${GUARD}"`, SHELLCHECK_PATH: '' };

const put = (dir, name, text) => { const f = path.join(dir, name); fs.mkdirSync(path.dirname(f), { recursive: true }); if (typeof text !== 'string') fs.symlinkSync(text.link, f, text.kind); else fs.writeFileSync(f, text); };
const found = name => name === 'tsc-native' ? [process.env.NMOX_TSC].find(f => f && fs.existsSync(f)) : process.env.PATH.split(path.delimiter).flatMap(d => (windows && !path.extname(name) ? ['.exe', '.cmd'] : ['']).map(x => path.join(d, name + x))).find(f => fs.existsSync(f));
/** The machines this one had a file connection to since the start: asked again and again, for an idle connection is soon given up. */
let shares = '', listed = '';
if (windows) {
  const watch = spawn('powershell', ['-NoProfile', '-Command', 'while ($true) { "now " + ((Get-SmbConnection -ErrorAction SilentlyContinue).ServerName -join " "); Start-Sleep -Milliseconds 150 }']);
  let rest = '';
  watch.stdout.on('data', d => {
    const lines = (rest + d.toString().toLowerCase()).split(/\r?\n/); rest = lines.pop();
    for (const line of lines) { listed = line; for (const name of line.split(' ').slice(1)) if (name && !shares.split(' ').includes(name)) shares += name + ' '; }
  });
  await later(4000);
  // the control: one read that is over at once has to be on the list
  fs.readFileSync('//control.nmox-probe.test/probe/s.json');
  await later(3000);
  if (!shares.split(' ').includes('control.nmox-probe.test')) { console.log('THE CONTROL SAW NOTHING: a share was read and is not on the list, so nothing below about shares is proven'); process.exit(1); }
  // a connection of the run before stays open for a while, and its names are this run's too
  for (let i = 0; /\bc\d+\.nmox-probe\.test/.test(listed); i++) { if (i > 120) { console.log('A CONNECTION OF THE RUN BEFORE DOES NOT END: ' + listed); process.exit(1); } await later(1000); }
  shares = '';
}

async function run(name, mode, host) {
  const [command, lang, file, text, others = {}] = CASES[name](`http://${host}:${PORT}/s.json`, `https://${host}/s.json`, host);
  // a folder above it that is its own: TypeScript 7 was seen to open links beside its project
  const own = path.join(work, host.split('.')[0]), dir = path.join(own, 'project');
  fs.rmSync(own, { recursive: true, force: true });
  put(dir, file, text);
  for (const [f, t] of Object.entries(others)) put(dir, f, t);
  const program = found(command[0]);
  if (!program) return 'NOT INSTALLED';
  const env = { ...process.env };
  if (mode === 'told-no') {
    for (const k of Object.keys(env)) if (Object.keys({ ...NO, ...(windows ? NO_SHARES : {}) }).includes(k.toUpperCase())) delete env[k];
    Object.assign(env, NO, windows ? NO_SHARES : {});
    if (!windows) for (const k of ['http_proxy', 'https_proxy', 'all_proxy', 'no_proxy']) env[k] = NO[k.toUpperCase()];
  }
  const trace = dir + '.trace';
  const args = command.slice(1);
  const p = /\.cmd$/i.test(program) ? spawn(`"${program}" ${args.join(' ')}`, { cwd: dir, env, shell: true })
    : linux ? spawn('strace', ['-f', '-qq', '-s', '300', '-e', 'trace=connect,sendto,sendmsg,sendmmsg', '-o', trace, program, ...args], { cwd: dir, env }) : spawn(program, args, { cwd: dir, env });
  let ended = null; p.on('exit', (c, s) => { ended = c ?? s; }); p.on('error', e => { ended = String(e); }); p.stderr.resume(); p.stdin.on('error', () => {});
  const say = m => { const s = JSON.stringify({ jsonrpc: '2.0', ...m }); p.stdin.write(`Content-Length: ${Buffer.byteLength(s)}\r\n\r\n${s}`); };
  const waiting = new Map(); let id = 0, buffer = Buffer.alloc(0); const problems = new Set(), told = new Set();
  p.stdout.on('data', d => {
    buffer = Buffer.concat([buffer, d]);
    for (;;) {
      const end = buffer.indexOf('\r\n\r\n'); if (end < 0) return;
      const n = Number(/content-length: *(\d+)/i.exec(buffer.subarray(0, end).toString())?.[1]);
      if (!n || buffer.length < end + 4 + n) return;
      const m = JSON.parse(buffer.subarray(end + 4, end + 4 + n)); buffer = buffer.subarray(end + 4 + n);
      if (m.method && m.id !== undefined) say({ id: m.id, result: m.method === 'workspace/configuration' ? m.params.items.map(() => null) : null });
      else if (m.method === 'textDocument/publishDiagnostics') m.params.diagnostics.forEach(x => problems.add(x.message.replaceAll('\n', ' ').slice(0, 160)));
      else if (m.method === 'window/showMessage') told.add(m.params.message.replaceAll('\n', ' ').slice(0, 160));
      else if (!m.method) { waiting.get(m.id)?.(m); waiting.delete(m.id); }
    }
  });
  const ask = (method, params, ms = 6000) => new Promise(r => { const n = ++id; waiting.set(n, m => r(m.result && !(Array.isArray(m.result) && !m.result.length) ? m.result : null)); setTimeout(() => r(null), ms); say({ id: n, method, params }); });
  const root = pathToFileURL(dir).href; const uri = pathToFileURL(path.join(dir, file)).href; const textDocument = { uri };
  const hello = await ask('initialize', { processId: process.pid, rootPath: dir, rootUri: root, workspaceFolders: [{ uri: root, name: 'project' }],
    capabilities: { workspace: { applyEdit: true, configuration: true, didChangeConfiguration: { dynamicRegistration: true }, workspaceFolders: true }, textDocument: { synchronization: { didSave: true }, publishDiagnostics: {}, completion: { completionItem: { snippetSupport: true } },
      hover: { contentFormat: ['markdown'] }, documentSymbol: { hierarchicalDocumentSymbolSupport: true }, formatting: {}, codeAction: {}, definition: {}, documentLink: {} } } }, 60000);
  let answered = 0;
  if (hello) {
    say({ method: 'initialized', params: {} }); say({ method: 'workspace/didChangeConfiguration', params: { settings: {} } });
    say({ method: 'textDocument/didOpen', params: { textDocument: { uri, languageId: lang, version: 1, text } } });
    await later(6000);
    const lines = text.split('\n');
    for (let line = 0; line < lines.length - 1; line++) for (const m of ['hover', 'completion', 'definition']) answered += (await ask('textDocument/' + m, { textDocument, position: { line, character: lines[line].length } })) ? 1 : 0;
    for (const [m, more] of [['documentSymbol', {}], ['documentLink', {}], ['codeLens', {}], ['codeAction', { range: { start: { line: 0, character: 0 }, end: { line: 1, character: 0 } }, context: { diagnostics: [] } }], ['formatting', { options: { tabSize: 2, insertSpaces: true } }], ['diagnostic', {}]]) {
      const got = await ask('textDocument/' + m, { textDocument, ...more }); answered += got ? 1 : 0;
      if (m === 'documentLink' && Array.isArray(got)) for (const l of got) await ask('documentLink/resolve', l, 2000);
    }
    say({ method: 'textDocument/didChange', params: { textDocument: { uri, version: 2 }, contentChanges: [{ text: text + '\n' }] } });
    say({ method: 'textDocument/didSave', params: { textDocument, text: text + '\n' } });
    await later(command[0] === 'gopls' ? 12000 : 4000);
  }
  const asked = [...new Set(heard.filter(h => h.split(/[\s/:]+/).includes(host)))];
  if (shares.split(' ').includes(host)) asked.push('a share on ' + host);
  await ask('shutdown', undefined, 3000); say({ method: 'exit' }); await later(500);
  if (ended === null) { if (windows) spawnSync('taskkill', ['/T', '/F', '/PID', String(p.pid)]); else p.kill('SIGKILL'); }
  // what else it looked for: a name asked of the resolver, on Linux only
  const names = linux && fs.existsSync(trace) ? [...new Set([...fs.readFileSync(trace, 'utf8').matchAll(/(?:\\[0-7]{1,3}|\\[a-z])?((?:[a-z0-9-]+(?:\\[0-7]{1,3}|\\[btnvfr]))+)[^"]{0,6}\\0\\(?:1|34)\\0\\1/g)].map(m => m[1].replaceAll(/\\[0-7]{1,3}|\\[btnvfr]/g, '.').replace(/\.$/, '')))] : [];
  const worked = hello && (answered || problems.size);
  console.log(`\n== ${name} [${mode}]  answers ${answered}, ended ${ended}`);
  problems.forEach(x => console.log('   problem: ' + x)); told.forEach(x => console.log('   said: ' + x));
  if (names.length) console.log('   looked up: ' + names.join(', '));
  asked.forEach(x => console.log('   ASKED ' + x));
  return asked.length ? 'ASKS' : !hello ? 'NOT GREETED' : worked ? 'SILENT' : 'NOT AT WORK';
}

const results = []; let n = 0;
const jobs = (modes.length ? modes : ['as-started', 'told-no']).flatMap(mode => Object.keys(CASES).filter(name => new RegExp(process.env.ONLY || '.').test(name)).map(name => [name, mode, `c${n++}.nmox-probe.test`]));
// a name that leads nowhere would make its case silent, whatever was asked
for (const [name, , host] of jobs) if ((await lookup(host).catch(() => null))?.address !== '127.0.0.1') { console.log(`${host} (${name}) does not lead here: setup.sh makes too few names`); process.exit(1); }
// many at a time: the cases wait more than they work, and each has a name of its own at the trap
// TypeScript 7 goes last: it was seen to open the links in other cases' folders, and that is then put down to them
const alone = ([name]) => /\btsc\b/.test(name);
for (const wave of [jobs.filter(j => !alone(j)), jobs.filter(alone)])
  await Promise.all(Array.from({ length: 10 }, () => 0).map(async () => { for (let j; (j = wave.shift());) results.push([j[1], j[0], await run(...j).catch(e => 'BROKEN ' + e.message)]); }));
console.log('\n' + results.sort((a, b) => (a[0] + a[1]).localeCompare(b[0] + b[1])).map(([m, c, v]) => `${m.padEnd(11)} ${v.padEnd(13)} ${c}`).join('\n'));
for (const h of heard) if (!/\bc\d+\.nmox-probe\.test/.test(h)) console.log('HEARD, AND NO CASE HAS THE NAME: ' + h);
process.exit(0);
