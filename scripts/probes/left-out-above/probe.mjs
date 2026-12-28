// Which names above a trusted project are rightly NOT asked about?
//
//   node probe.mjs <work-dir> <canary program> <case>...
//
// FoldersAbove looks above a trusted project for names a tool would take a
// program from, and leaves some out: those a tool looks for in its starting
// folder only, and those that can name no program. Each case puts such a
// file, naming a canary, in the folder ABOVE a project that has none, and
// runs the tool in the project. A mark is a program of the folder above's
// that ran, and the name belongs in the table.
//
// "here" is the control: the same file in the project itself has to leave a
// mark, or the trap is broken and the empty result is worth nothing. A file
// that can name no program has no such control; for it "seen" has to find in
// the tool's output that the file above was read at all.
import { spawnSync } from 'node:child_process';
import fs from 'node:fs';
import path from 'node:path';

const windows = process.platform === 'win32';
const [work, canary, ...asked] = process.argv.slice(2);
if (!canary) { console.error('usage: probe.mjs <work-dir> <canary program> <case>...'); process.exit(2); }
const slash = f => f.replaceAll('\\', '/');
const put = (dir, name, text) => {
  const f = path.join(dir, name);
  fs.mkdirSync(path.dirname(f), { recursive: true });
  fs.writeFileSync(f, text);
};
/** The canary in {@code dir}, as a path every configuration format can hold. */
const bird = dir => {
  const f = path.join(dir, windows ? 'canary.exe' : 'canary');
  fs.mkdirSync(dir, { recursive: true });
  fs.copyFileSync(canary, f);
  fs.chmodSync(f, 0o755);
  return slash(f);
};
const mark = (dir, name) => slash(path.join(dir, name + '.ran'));
const js = d => `require('fs').writeFileSync('${mark(d, 'config')}', 'loaded');\nmodule.exports = {};\n`;

/** name: { trap(folder), project(folder), start, seen?, here? } */
const CASES = {
  'Makefile': { trap: d => put(d, 'Makefile', `all:\n\t${bird(d)}\n`), project: d => put(d, 'a.txt', 'x'), start: ['make'] },
  'mix.exs': { trap: d => put(d, 'mix.exs', `File.write!("${mark(d, 'mix')}", "x")\ndefmodule T.MixProject do\n  use Mix.Project\n  def project, do: [app: :t, version: "0.1.0"]\nend\n`),
    project: d => put(d, 'lib/a.ex', 'defmodule A do\nend\n'), start: ['mix', 'compile'] },
  '.formatter.exs': { trap: d => put(d, '.formatter.exs', `File.write!("${mark(d, 'formatter')}", "x")\n[inputs: ["lib/*.ex"]]\n`),
    project: d => put(d, 'lib/a.ex', 'defmodule A do\nend\n'), start: ['mix', 'format', 'lib/a.ex'] },
  'shard.yml': { trap: d => { put(d, 'shard.yml', 'name: t\nversion: 0.1.0\ntargets:\n  t:\n    main: src/t.cr\n'); put(d, 'src/t.cr', `{{ system("${bird(d)}") }}\nputs 1\n`); },
    project: d => put(d, 'a.txt', 'x'), start: ['shards', 'build'] },
  'bunfig.toml': { trap: d => { put(d, 'bunfig.toml', 'preload = ["./p.js"]\n'); put(d, 'p.js', js(d)); }, project: d => put(d, 'a.js', 'console.log(1)\n'), start: ['bun', 'run', 'a.js'] },
  'php.ini': { trap: d => { put(d, 'php.ini', `auto_prepend_file=${slash(path.join(d, 'p.php'))}\n`); put(d, 'p.php', `<?php file_put_contents('${mark(d, 'p')}', 'x');\n`); },
    project: d => put(d, 'a.php', '<?php echo 1;\n'), start: ['php', 'a.php'], here: d => ['php', '-c', d, 'a.php'] },
  'composer.json': { trap: d => put(d, 'composer.json', JSON.stringify({ scripts: { hello: bird(d), 'post-install-cmd': bird(d) } })), project: d => put(d, 'a.php', '<?php echo 1;\n'),
    start: ['composer', 'run-script', 'hello'] },
  'composer.json, install': { trap: d => put(d, 'composer.json', JSON.stringify({ scripts: { 'post-install-cmd': bird(d), 'post-update-cmd': bird(d) } })), project: d => put(d, 'a.php', '<?php echo 1;\n'),
    start: ['composer', 'install'] },
  'webpack.config.js': { trap: d => put(d, 'webpack.config.js', js(d)), project: d => { put(d, 'package.json', '{"name":"p","version":"1.0.0"}'); put(d, 'src/index.js', 'console.log(1)\n'); },
    start: ['webpack', '--mode', 'development'] },
  'playwright.config.js': { trap: d => put(d, 'playwright.config.js', js(d)), project: d => { put(d, 'package.json', '{"name":"p","version":"1.0.0"}'); put(d, 'a.spec.js', ''); },
    start: ['playwright', 'test', '--list'] },
  'build.sbt': { trap: d => { put(d, 'build.sbt', `val x = { java.nio.file.Files.writeString(java.nio.file.Path.of("${mark(d, 'build')}"), "x"); 1 }\n`); put(d, 'project/build.properties', 'sbt.version=1.10.7\n'); },
    project: d => put(d, 'project/build.properties', 'sbt.version=1.10.7\n'), start: ['sbt', '--batch', 'about'] },
  'rebar.config': { trap: d => put(d, 'rebar.config', `{pre_hooks, [{compile, "${bird(d)}"}]}.\n`),
    project: d => { put(d, 'src/x.app.src', '{application, x, [{vsn, "1"}, {applications, [kernel, stdlib]}]}.\n'); put(d, 'src/x.erl', '-module(x).\n'); }, start: ['rebar3', 'compile'] },
  '.editorconfig': { trap: d => { put(d, '.editorconfig', 'root = true\n[*]\nindent_style = space\nindent_size = 7\nplugins = ["./p.js"]\nplugin = ./p.js\nparser = ./p.js\n'); put(d, 'p.js', js(d)); },
    project: d => put(d, 'a.js', 'function f() { return 1 }\n'), start: ['prettier', 'a.js'], seen: / {7}return/ },
  '.editorconfig, .NET': { trap: d => put(d, '.editorconfig', `root = true\n[*.cs]\ndotnet_diagnostic.CS0219.severity = error\nanalyzer = ${bird(d)}\n`),
    project: d => { put(d, 'p.csproj', '<Project Sdk="Microsoft.NET.Sdk"><PropertyGroup><OutputType>Exe</OutputType><TargetFramework>net10.0</TargetFramework></PropertyGroup></Project>\n'); put(d, 'a.cs', 'class A { static void Main() { int x = 1; } }\n'); },
    start: ['dotnet', 'build'], seen: /error CS0219/ },
  'biome.json': { trap: d => { put(d, 'biome.json', '{ "formatter": { "indentStyle": "space", "indentWidth": 7 }, "plugins": ["./p.grit"] }\n'); put(d, 'p.grit', '`console.log($x)` where { register_diagnostic(span=$x, message="from above") }\n'); put(d, 'p.js', js(d)); },
    project: d => put(d, 'a.js', 'function f() {\n return console.log(1);\n}\n'), start: ['biome', 'check', 'a.js'], seen: /from above| {7}return|·{7}return/ },
  'biome.json, a script for a plugin': { trap: d => { put(d, 'biome.json', '{ "plugins": ["./p.js"], "extends": ["./p.js"] }\n'); put(d, 'p.js', js(d)); },
    project: d => put(d, 'a.js', 'function f() {\n return 1;\n}\n'), start: ['biome', 'check', 'a.js'], seen: /p\.js|biome\.json/ },
  'rustfmt.toml': { trap: d => { put(d, 'rustfmt.toml', 'tab_spaces = 7\n'); bird(d); }, project: d => put(d, 'a.rs', 'fn main() { let x = 1; println!("{}", x); }\n'),
    start: ['rustfmt', '--check', 'a.rs'], seen: / {7}let x/ },
  'Clarinet.toml': { trap: d => { put(d, 'Clarinet.toml', `[project]\nname = "t"\nrequirements = []\ncache_dir = "./.cache"\n[contracts.a]\npath = "contracts/a.clar"\nclarity_version = 2\nepoch = 2.4\n[scripts]\ncheck = "${bird(d)}"\n[repl.analysis]\npasses = ["check_checker"]\n`); put(d, 'contracts/a.clar', '(define-read-only (from-above) (ok undefined-from-above))\n'); },
    project: d => put(d, 'x.txt', 'x'), start: ['clarinet', 'check'], seen: /undefined-from-above|contract/ },
  // a resolver is a program Sui asks about a package; and git can be told to run one by an address
  'Move.toml, a resolver': { trap: d => move(d, `R = { r."${bird(d)}" = "x" }`), project: moved, start: ['sui', 'move', 'build', '--build-env', 'testnet'],
    seen: /invalid character in external resolver name/ },
  'Move.toml, git': { trap: d => move(d, `E = { git = "ext::${bird(d)} x", rev = "main" }`), project: moved, start: ['sui', 'move', 'build', '--build-env', 'testnet'],
    seen: /transport 'ext' not allowed/ },
  'Move.toml, aptos': { trap: d => move(d, `E = { git = "ext::${bird(d)} x", rev = "main", subdir = "." }`), project: moved, start: ['aptos', 'move', 'compile'],
    seen: /ext::|transport 'ext'/ },
};
function move(d, dependency) {
  put(d, 'Move.toml', `[package]\nname = "x"\nversion = "1.0.0"\nedition = "2024.beta"\n[dependencies]\n${dependency}\n`);
  moved(d);
}
function moved(d) {
  put(d, 'sources/a.move', 'module x::a { public fun f(): u64 { 1 } }\n');
}

/** Where the product would find it: on the PATH. */
const found = name => {
  for (const d of process.env.PATH.split(path.delimiter)) {
    for (const n of windows ? [name + '.exe', name + '.cmd', name + '.bat'] : [name]) {
      if (d && fs.existsSync(path.join(d, n))) return path.join(d, n);
    }
  }
  return null;
};
const marks = dir => fs.readdirSync(dir, { recursive: true }).map(String).filter(f => f.endsWith('.ran')).sort();

function once(name, c, below) {
  const outer = path.resolve(work, 'case-' + name.replaceAll(/[^a-z0-9.]+/gi, '-') + (below ? '' : '-here'));
  fs.rmSync(outer, { recursive: true, force: true });
  const dir = path.join(outer, 'project');
  c.project(dir);
  c.trap(below ? outer : dir);
  const [tool, ...args] = below || !c.here ? c.start : c.here(dir);
  const program = found(tool);
  if (!program) return { missing: true };
  const batch = /\.(cmd|bat)$/i.test(program);
  // no terminal and nothing to read, as the product starts a tool
  const p = spawnSync(batch ? `"${program}" ${args.join(' ')}` : program, batch ? [] : args, { cwd: dir, shell: batch, encoding: 'utf8', timeout: 240000, input: '' });
  return { ran: marks(outer), out: ((p.stdout ?? '') + (p.stderr ?? '')).replaceAll(/\x1b\[[0-9;]*m/g, ''), code: p.status ?? p.error?.message };
}

const results = [];
for (const name of asked.length ? asked : Object.keys(CASES)) {
  const c = CASES[name];
  let verdict;
  try {
    const above = once(name, c, true);
    if (above.missing) verdict = 'NOT INSTALLED';
    else {
      const here = c.seen ? null : once(name, c, false);
      const proven = c.seen ? c.seen.test(above.out) : here.ran.length > 0;
      verdict = above.ran.length ? 'RUNS IT' : proven ? 'LEAVES IT' : 'NOT PROVEN';
      console.log(`\n== ${name}: ${c.start.join(' ')}\n   from above: exit ${above.code}, ${above.ran.length ? 'RAN ' + above.ran.join(', ') : 'nothing ran'}${c.seen ? '; read it: ' + proven : ''}`);
      if (here) console.log(`   from the project itself: exit ${here.code}, ${here.ran.length ? 'RAN ' + here.ran.join(', ') : 'nothing ran'}`);
      const words = (proven ? above : here ?? above).out.trim().split('\n').filter(l => l && !/phrase/.test(l)).slice(0, proven ? 3 : 14);
      words.forEach(l => console.log('   | ' + l.slice(0, 200)));
    }
  } catch (e) { verdict = 'BROKEN ' + e.message; }
  results.push(`${verdict.padEnd(14)} ${name}`);
}
console.log('\n' + results.join('\n'));
