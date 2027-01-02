// Does a language server notice that a file it does not have open was changed on the disk?
//
//   node probe.mjs <work-dir> <tools-dir> [<case>...]
//
// Each case is a server as the product starts it, and a project in which an open
// file uses something that another file does not have. When the error has been
// reported, the other file is written again with what was missing, as a
// git checkout, a generator or an agent does, and the probe counts the seconds
// until the error is gone. Each time with a server of its own: nothing is
// said (ALONE), the protocol's word for a changed file is sent (TOLD:
// workspace/didChangeWatchedFiles), the open file is called saved (SAVED), or the
// person types a space in it after the word (TYPED): what helps when nothing else does.
//
// The client here announces no dynamic registration for watched files, as the
// platform's client does not: a server that is told of it may stop looking itself.
// A control must stay wrong: the same case, where the file is written again with
// nothing mended. An error that goes then would prove nothing of the others.
import { spawn } from 'node:child_process';
import fs from 'node:fs';
import path from 'node:path';
import { pathToFileURL } from 'node:url';

const [work, tools, ...asked] = process.argv.slice(2);
if (!tools) { console.error('usage: probe.mjs <work-dir> <tools-dir> [<case>...]'); process.exit(2); }
const SECONDS = 12;
const WAYS = ['alone', 'told', 'saved', 'typed', 'control'];
const ts = { 'tsconfig.json': '{"compilerOptions":{"strict":true,"module":"commonjs","noEmit":true}}\n', 'package.json': '{"name":"x"}\n' };
const lib = path.join(tools, 'ts6', 'node_modules', 'typescript', 'lib');

/** start, open: [file, languageId], files, mended: [file, text], word: what the error says. */
const CASES = {
  'typescript-language-server': { start: ['typescript-language-server', '--stdio'], options: { tsserver: { path: path.join(lib, 'tsserver.js') } },
    open: ['a.ts', 'typescript'], files: { ...ts, 'b.ts': 'export const other = 1;\n', 'a.ts': 'import { needed } from "./b";\nconsole.log(needed);\n' }, mended: ['b.ts', 'export const needed = 1;\n'] },
  'tsc --lsp (TypeScript 7)': { start: [path.join(tools, 'ts7', 'node_modules', '.bin', 'tsc'), '--lsp', '--stdio'], pull: true,
    open: ['a.ts', 'typescript'], files: { ...ts, 'b.ts': 'export const other = 1;\n', 'a.ts': 'import { needed } from "./b";\nconsole.log(needed);\n' }, mended: ['b.ts', 'export const needed = 1;\n'] },
  'vue-language-server': { start: ['vue-language-server', '--stdio'], options: { typescript: { tsdk: lib }, vue: { hybridMode: false } }, pull: 'both',
    open: ['A.vue', 'vue'], files: { ...ts, 'b.ts': 'export const other = 1;\n', 'A.vue': '<script setup lang="ts">\nimport { needed } from "./b";\nconsole.log(needed);\n</script>\n<template><p>x</p></template>\n' }, mended: ['b.ts', 'export const needed = 1;\n'] },
  'astro-ls': { start: ['astro-ls', '--stdio'], options: { typescript: { tsdk: lib } }, pull: 'both',
    open: ['A.astro', 'astro'], files: { ...ts, 'b.ts': 'export const other = 1;\n', 'A.astro': '---\nimport { needed } from "./b";\nconsole.log(needed);\n---\n<p>x</p>\n' }, mended: ['b.ts', 'export const needed = 1;\n'] },
  'svelteserver': { start: ['svelteserver', '--stdio'],
    open: ['A.svelte', 'svelte'], files: { ...ts, 'b.ts': 'export const other = 1;\n', 'A.svelte': '<script lang="ts">\nimport { needed } from "./b";\nconsole.log(needed);\n</script>\n<p>x</p>\n' }, mended: ['b.ts', 'export const needed = 1;\n'] },
  'deno': { start: ['deno', 'lsp'], options: { enable: true }, settings: { enable: true },
    open: ['a.ts', 'typescript'], files: { 'deno.json': '{}\n', 'b.ts': 'export const other = 1;\n', 'a.ts': 'import { needed } from "./b.ts";\nconsole.log(needed);\n' }, mended: ['b.ts', 'export const needed = 1;\n'] },
  'pyright-langserver': { start: ['pyright-langserver', '--stdio'],
    open: ['a.py', 'python'], files: { 'b.py': 'other = 1\n', 'a.py': 'from b import needed\nprint(needed)\n' }, mended: ['b.py', 'needed = 1\n'] },
  'intelephense': { start: ['intelephense', '--stdio'],
    open: ['a.php', 'php'], files: { 'b.php': '<?php\nfunction other() {}\n', 'a.php': '<?php\nneeded();\n' }, mended: ['b.php', '<?php\nfunction needed() {}\n'] },
  'gopls': { start: ['gopls'],
    open: ['a.go', 'go'], files: { 'go.mod': 'module x\n\ngo 1.21\n', 'b.go': 'package main\n\nvar other = 1\n', 'a.go': 'package main\n\nfunc main() { println(needed) }\n' }, mended: ['b.go', 'package main\n\nvar needed = 1\n'] },
  'rust-analyzer': { start: ['rust-analyzer'],
    open: ['src/main.rs', 'rust'], files: { 'Cargo.toml': '[package]\nname = "x"\nversion = "0.1.0"\nedition = "2021"\n', 'src/b.rs': 'pub fn other() {}\n', 'src/main.rs': 'mod b;\nfn main() { b::needed(); }\n' }, mended: ['src/b.rs', 'pub fn needed() {}\n'] },
  'clangd': { start: ['clangd', '--background-index'],
    open: ['a.cpp', 'cpp'], files: { 'b.h': 'int other();\n', 'a.cpp': '#include "b.h"\nint main() { return needed(); }\n' }, mended: ['b.h', 'int needed();\n'] },
  'lua-language-server': { start: ['lua-language-server'],
    open: ['a.lua', 'lua'], files: { 'b.lua': 'other = 1\n', 'a.lua': 'print(needed)\n' }, mended: ['b.lua', 'needed = 1\n'] },
  'jdtls': { start: ['jdtls'], first: 120,
    open: ['src/A.java', 'java'], files: { 'src/B.java': 'class B { static int other; }\n', 'src/A.java': 'class A { int a = B.needed; }\n' }, mended: ['src/B.java', 'class B { static int needed; }\n'] },
  'ruby-lsp': { start: ['ruby-lsp'], pull: 'both', open: ['a.rb', 'ruby'], files: { 'b.rb': 'def other; end\n', 'a.rb': 'needed()\n' }, mended: ['b.rb', 'def needed; end\n'] },
  'solargraph': { start: ['solargraph', 'stdio'], open: ['a.rb', 'ruby'], files: { '.solargraph.yml': 'include:\n- "**/*.rb"\nreporters:\n- typecheck:strict\n', 'b.rb': 'class B; end\n', 'a.rb': 'B.new.needed\n' }, mended: ['b.rb', 'class B; def needed; end; end\n'] },
};

const later = ms => new Promise(r => setTimeout(r, ms));

async function once(name, how) {
  const c = CASES[name];
  const dir = path.join(fs.realpathSync(work), (name + '-' + how).replaceAll(/[^a-z0-9]+/gi, '-'));
  fs.rmSync(dir, { recursive: true, force: true });
  const put = (f, text) => { const at = path.join(dir, f); fs.mkdirSync(path.dirname(at), { recursive: true }); fs.writeFileSync(at, text); };
  for (const [f, text] of Object.entries(c.files)) put(f, text);
  const p = spawn(c.start[0], c.start.slice(1), { cwd: dir, detached: true });
  let ended = null, err = '';
  p.on('exit', (code, sig) => { ended = code ?? sig; }); p.on('error', e => { ended = String(e.message); }); p.stderr.on('data', d => { err = (err + d).slice(-400); }); p.stdin.on('error', () => {});
  const say = m => { const s = JSON.stringify({ jsonrpc: '2.0', ...m }); p.stdin.write(`Content-Length: ${Buffer.byteLength(s)}\r\n\r\n${s}`); };
  const uri = pathToFileURL(path.join(dir, c.open[0])).href;
  let pushed = [], buffer = Buffer.alloc(0), id = 0;
  const waiting = new Map();
  p.stdout.on('data', d => {
    buffer = Buffer.concat([buffer, d]);
    for (;;) {
      const end = buffer.indexOf('\r\n\r\n'); if (end < 0) return;
      const n = Number(/content-length: *(\d+)/i.exec(buffer.subarray(0, end).toString())?.[1]);
      if (!n || buffer.length < end + 4 + n) return;
      const m = JSON.parse(buffer.subarray(end + 4, end + 4 + n)); buffer = buffer.subarray(end + 4 + n);
      if (m.method && m.id !== undefined) say({ id: m.id, result: m.method === 'workspace/configuration' ? m.params.items.map(() => c.settings ?? null) : null });
      else if (m.method === 'textDocument/publishDiagnostics') { if (decodeURIComponent(m.params.uri) === decodeURIComponent(uri)) pushed = m.params.diagnostics; }
      else if (!m.method) { waiting.get(m.id)?.(m); waiting.delete(m.id); }
    }
  });
  const ask = (method, params, ms) => new Promise(r => { const n = ++id; waiting.set(n, r); setTimeout(() => r({}), ms); say({ id: n, method, params }); });
  const root = pathToFileURL(dir).href;
  const hello = await ask('initialize', { processId: process.pid, rootPath: dir, rootUri: root, workspaceFolders: [{ uri: root, name: 'project' }], initializationOptions: c.options ?? {},
    capabilities: { workspace: { configuration: true, workspaceFolders: true, didChangeConfiguration: {} }, textDocument: { synchronization: { didSave: true }, publishDiagnostics: {}, ...(c.pull ? { diagnostic: {} } : {}) } } }, 60000);
  const stop = () => { try { process.kill(-p.pid, 'SIGKILL'); } catch { /* gone */ } };
  if (!hello.result) { stop(); return 'NOT GREETED ' + ended + ' ' + err.replaceAll('\n', ' ').slice(-200); }
  say({ method: 'initialized', params: {} });
  const text = c.files[c.open[0]];
  say({ method: 'textDocument/didOpen', params: { textDocument: { uri, languageId: c.open[1], version: 1, text } } });
  const wrong = async () => {
    let all = pushed;
    if (c.pull) { const r = await ask('textDocument/diagnostic', { textDocument: { uri } }, 8000); all = all.concat(r.result?.items ?? []); }
    return all.some(d => /needed/i.test(JSON.stringify(d.message)));
  };
  const until = async (want, seconds) => { const from = Date.now(); while (Date.now() - from < seconds * 1000) { if (await wrong() === want) return (Date.now() - from) / 1000; await later(150); } return null; };
  if (await until(true, c.first ?? 60) === null) { stop(); return 'NO ERROR FIRST (ended: ' + ended + ') ' + JSON.stringify(pushed).slice(0, 200); }
  await later(2000);
  const [file, mended] = c.mended;
  put(file, how === 'control' ? c.files[file] + '\n' : mended);
  if (how !== 'alone' && how !== 'saved') say({ method: 'workspace/didChangeWatchedFiles', params: { changes: [{ uri: pathToFileURL(path.join(dir, file)).href, type: 2 }] } });
  if (how === 'saved' || how === 'control') say({ method: 'textDocument/didSave', params: { textDocument: { uri }, text } });
  if (how === 'typed') say({ method: 'textDocument/didChange', params: { textDocument: { uri, version: 2 }, contentChanges: [{ text: text + '\n' }] } });
  const s = await until(false, SECONDS);
  stop();
  return s === null ? 'stays' : `${s.toFixed(1)} s`;
}

let bad = 0;
const rows = await Promise.all([0, 1, 2].map(async lane => {
  const out = [];
  for (const name of (asked.length ? asked : Object.keys(CASES)).filter((_, i) => i % 3 === lane)) {
    const r = {};
    for (const how of WAYS) r[how] = await once(name, how).catch(e => 'BROKEN ' + e.message);
    if (/ s$/.test(r.control)) bad++;
    console.log(`${name}: ${JSON.stringify(r)}`);
    out.push([name, r]);
  }
  return out;
}));
console.log('\n' + 'server'.padEnd(30) + WAYS.map(h => h.padEnd(12)).join(''));
for (const [name, r] of rows.flat()) console.log(name.padEnd(30) + WAYS.map(h => r[h].slice(0, 11).padEnd(12)).join(''));
if (bad) { console.log('A CONTROL GOT WELL WITH NOTHING MENDED, so its row proves nothing'); process.exit(1); }
process.exit(0);
