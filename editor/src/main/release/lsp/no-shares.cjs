// Loaded before a language server that Node runs, in a folder nobody has
// trusted (NoWayOut.java), on Windows.
//
// There a path can name another machine: //host/share/file. Reading it makes
// Windows sign in to that machine as the person, and a schema, an include or a
// search path in a project's file can hold such a path. So the functions of
// `fs` that take a path are not given one; it fails as a file does that is not
// there. A project that lies on a share keeps that machine, and so does one
// under the person's own link to a share, and the server's own program.
//
// A link in the project can lead there as well, under a name that says nothing
// of it: an archive can hold one, and git makes one for a person who may make
// links. So each part of a path is looked at, and a link's target is read and
// not opened, before the path goes on.
// Not covered: import() of such a path, the "main" of a package in it, and a
// command line given to a shell. A server that took one of those would run what
// is there, and none that starts through here does.
'use strict';
const fs = require('fs');
const path = require('path');
const { lstatSync, readlinkSync, readdirSync } = fs; // the real ones
const two = p => /^[\\/]{2}/.test(p);
const machine = p => (/^[\\/]{2}(?:[?.][\\/]+UNC[\\/]+)?([^\\/]*)/i.exec(p)?.[1] ?? '').toLowerCase();
const own = new Set();

/** What the path says, and no more. */
function spelt(p) {
  p = p.replace(/^[\\/]\?\?[\\/]/, '\\\\?\\'); // as the system itself writes it
  if (/^[\\/]device[\\/]/i.test(p)) return true; // a name of the system's own, which a link can hold
  if (!two(p)) return false;
  if (/^[\\/]{2}[?.][\\/]/.test(p) && /[\\/]\.\.(?:[\\/]|$)/.test(p)) return true; // newer versions of Node fold this, older ones leave it to the system
  if (/^[\\/]{2}\?[\\/](?:[a-z]:|Volume\{)/i.test(p)) return false; // a long path of this machine
  return !own.has(machine(p));
}

const folders = new Map(); // where the link at a folder's place leads, or null; for two seconds
function leads(at, last) {
  const now = Date.now(), known = last ? null : folders.get(at);
  if (known && now - known.seen < 2000) return known.to;
  let to = null, link = false;
  try { link = lstatSync(at).isSymbolicLink(); } catch { /* there is nothing */ }
  if (link) try { to = readlinkSync(at); } catch { to = '//unread'; } // no machine has this name for its own
  if (!last) {
    if (folders.size > 5000) folders.clear();
    folders.set(at, { to, seen: now });
  }
  return to;
}
/** Where a path leads that names another machine or meets a link to one; null when it stays. */
function out(p) {
  if (spelt(p)) return p;
  let whole = path.resolve(p);
  next: for (let links = 0; links < 40; links++) {
    if (spelt(whole)) return whole;
    const { root } = path.parse(whole);
    const parts = whole.slice(root.length).split(/[\\/]/).filter(Boolean);
    let at = root;
    for (let i = 0; i < parts.length; i++) {
      at = path.join(at, parts[i]);
      const to = leads(at, i === parts.length - 1);
      if (to === null) continue;
      if (spelt(to)) return to;
      whole = path.resolve(path.dirname(at), to, ...parts.slice(i + 1));
      continue next;
    }
    return null;
  }
  return '//round'; // in a circle: no file either
}
// what the person opened and what they installed may lie there; after -e there is no program, and the first word is anything
const program = process.execArgv.some(a => /^(-[ep]|--eval|--print)/.test(a)) ? null : process.argv[1];
for (const place of [process.env.NMOX_PROJECT_FOLDER || process.cwd(), program]) {
  const there = place && out(place), name = there ? machine(there) : '';
  if (/^[^?.]/.test(name) && !/^(round|unread)$/.test(name)) { own.add(name); folders.clear(); }
}

function abroad(asked) {
  let p = asked;
  if (Array.isArray(p)) return p.some(abroad); // glob takes a list
  if (p instanceof URL || p && typeof p === 'object' && typeof p.href === 'string') {
    try { p = require('url').fileURLToPath(p); } catch { return false; } // fs refuses it too
  }
  if (p instanceof Uint8Array) p = Buffer.from(p).toString();
  if (typeof p !== 'string') return false;
  return out(p) !== null;
}
const NOT_THERE = path.join(path.parse(process.execPath).root, 'nmox-studio', 'another machine');
function missing(path, call) {
  return Object.assign(new Error(`ENOENT: no such file or directory, ${call} '${path}'`), { errno: -4058, code: 'ENOENT', syscall: call, path: String(path) });
}

/** Whether a folder that is read to its bottom holds such a link: these functions go through it. */
function holdsOne(top, depth = 0) {
  let names;
  try { names = readdirSync(top, { withFileTypes: true }); } catch { return false; }
  return names.some(n => n.isSymbolicLink() ? abroad(path.join(top, n.name)) : n.isDirectory() && depth < 100 && holdsOne(path.join(top, n.name), depth + 1));
}
const whole = (name, options) => /^(readdir|opendir)/.test(name) && options?.recursive || /^cp/.test(name) && options?.dereference;

// a function that takes a path takes it first, those that take two are for writing, and glob may be told where to begin
function refused(name, args) {
  return abroad(args[0]) || typeof args[1] === 'string' && /^(rename|copyFile|cp|link|symlink)/.test(name) && abroad(args[1])
    || name.startsWith('glob') && args[1]?.cwd !== undefined && abroad(args[1].cwd)
    || args.slice(1).some(a => a && typeof a === 'object' && whole(name, a)) && typeof args[0] === 'string' && holdsOne(path.resolve(args[0]));
}
for (const name of Object.keys(fs)) {
  const real = fs[name];
  if (typeof real !== 'function' || /^[A-Z_]/.test(name) || name === 'createReadStream' || name === 'createWriteStream') continue;
  const wrapped = function (...args) {
    if (!refused(name, args)) return real.apply(this, args);
    if (name === 'existsSync') return false;
    if (/atchFile$/.test(name)) return real.call(this, NOT_THERE, ...args.slice(1)); // one may wait for a file that is not there
    const error = missing(args[0], name);
    if (args.at(-1)?.throwIfNoEntry === false) return undefined;
    const done = args.at(-1);
    if (name.endsWith('Sync') || name === 'watch' || typeof done !== 'function') throw error;
    process.nextTick(() => (name === 'exists' ? done(false) : done(error)));
  };
  // realpath.native is a function of its own, and exists carries its promise
  for (const key of Reflect.ownKeys(real)) if (!(key in wrapped)) Object.defineProperty(wrapped, key, Object.getOwnPropertyDescriptor(real, key));
  if (typeof real.native === 'function') {
    wrapped.native = function (...args) {
      if (!abroad(args[0])) return real.native.apply(this, args);
      const done = args.at(-1);
      if (typeof done !== 'function') throw missing(args[0], name);
      process.nextTick(() => done(missing(args[0], name)));
    };
  }
  fs[name] = wrapped;
}
for (const name of Object.keys(fs.promises)) {
  const real = fs.promises[name];
  if (typeof real !== 'function') continue;
  fs.promises[name] = function (...args) {
    if (!refused(name, args)) return real.apply(this, args);
    const error = missing(args[0], name);
    // the two that answer with something to walk through
    if (name === 'watch' || name === 'glob') return (async function* () { throw error; })();
    return Promise.reject(error);
  };
}

// This file comes with NODE_OPTIONS. A program that is started with an
// environment made for it would be without: TypeScript's server starts one so,
// to try whether a folder can be watched. The folder a program is started in
// is opened by the system, and one that is not there fails as it always does.
const children = require('child_process');
/** To start a program the system drops the dots and spaces a name ends in; `fs` does not. */
const startsAbroad = p => abroad(p) || typeof p === 'string' && abroad(path.resolve(p).replace(/[. ]+(?=[\\/]|$)/g, ''));
function kept(options) {
  const { env, cwd } = options;
  const mine = process.env.NODE_OPTIONS, set = env && typeof env === 'object' ? Object.keys(env).filter(k => k.toUpperCase() === 'NODE_OPTIONS') : [];
  const bare = env && typeof env === 'object' && !set.some(k => String(env[k]).includes('no-shares.cjs'));
  const away = cwd && startsAbroad(cwd);
  if (!bare && !away) return options;
  const given = bare && { ...env };
  for (const k of set) if (bare) delete given[k];
  if (bare) {
    given.NODE_OPTIONS = [mine, ...set.map(k => env[k])].filter(Boolean).join(' ');
    if (process.env.NMOX_PROJECT_FOLDER) given.NMOX_PROJECT_FOLDER = process.env.NMOX_PROJECT_FOLDER;
  }
  return { ...options, ...(bare && { env: given }), ...(away && { cwd: NOT_THERE }) };
}
function withThisFile(args) {
  return args.map(a => a && typeof a === 'object' && !Array.isArray(a) ? kept(a) : a);
}
const promised = require('util').promisify.custom;
for (const name of ['spawn', 'spawnSync', 'exec', 'execSync', 'execFile', 'execFileSync', 'fork']) {
  const real = children[name];
  const given = args => {
    const [program, ...more] = withThisFile(args);
    return [/^(spawn|execFile|fork)/.test(name) && /[\\/]/.test(program) && startsAbroad(program) ? NOT_THERE : program, ...more];
  };
  children[name] = function (...args) { return real.apply(this, given(args)); };
  if (real[promised]) Object.defineProperty(children[name], promised, { value: (...args) => real[promised](...given(args)) });
}
const workers = require('worker_threads');
workers.Worker = class Worker extends workers.Worker {
  constructor(file, options) { super(file, options && kept(options)); }
};

// require() looks for a file without `fs`, and tries more names than the one it is given
const Module = require('module');
const find = Module._findPath;
function tried(p) {
  const ends = ['', ...Object.keys(Module._extensions)];
  return [...ends.map(e => p + e), p + '/package.json', ...ends.slice(1).map(e => p + '/index' + e)].some(abroad);
}
Module._findPath = function (request, paths, ...more) {
  if (path.isAbsolute(request) ? tried(request) : paths?.length && !(paths = paths.filter(p => !tried(p + '/' + request))).length) return false;
  return find.call(this, request, paths, ...more);
};
Module.syncBuiltinESMExports(); // for those that import { readFile } from 'fs'
