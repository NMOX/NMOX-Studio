// Loaded before a language server that Node runs, in a folder nobody has
// trusted (NoWayOut.java), on Windows.
//
// There a path can name another machine: //host/share/file. Reading it makes
// Windows sign in to that machine as the person, and a schema, an include or a
// search path in a project's file can hold such a path. So the functions of
// `fs` that take a path are not given one; it fails as a file does that is not
// there. A project that lies on a share itself keeps that machine and no other.
//
// A link in the project can lead there as well, under a name that says nothing
// of it: an archive can hold one, and git makes one for a person who may make
// links. So each part of a path is looked at, and a link's target is read and
// not opened, before the path goes on.
// Not covered: import() of such a path, and the "main" of a package in it. A
// server that took one of those would run what is there, and none that starts
// through here does.
'use strict';
const fs = require('fs');
const path = require('path');
const { lstatSync, readlinkSync } = fs; // the real ones
const two = p => /^[\\/]{2}/.test(p);
const machine = p => (/^[\\/]{2}(?:[?.][\\/]+UNC[\\/]+)?([^\\/]*)/i.exec(p)?.[1] ?? '').toLowerCase();
const home = process.env.NMOX_PROJECT_FOLDER || process.cwd();
const own = two(home) ? machine(home) : null;

/** What the path says, and no more. */
function spelt(p) {
  if (!two(p)) return false;
  if (/^[\\/]{2}\?[\\/](?:[a-z]:|Volume\{)/i.test(p)) return false; // a long path of this machine
  return own === null || machine(p) !== own;
}

const folders = new Map(); // where the link at a folder's place leads, or null; for two seconds
function leads(at, last) {
  const now = Date.now(), known = last ? null : folders.get(at);
  if (known && now - known.seen < 2000) return known.to;
  let to = null;
  try { if (lstatSync(at).isSymbolicLink()) to = readlinkSync(at); } catch { /* there is nothing */ }
  if (!last) {
    if (folders.size > 5000) folders.clear();
    folders.set(at, { to, seen: now });
  }
  return to;
}
function throughALink(p) {
  let whole = path.resolve(p);
  next: for (let links = 0; links < 40; links++) {
    const { root } = path.parse(whole);
    const parts = whole.slice(root.length).split(/[\\/]/).filter(Boolean);
    let at = root;
    for (let i = 0; i < parts.length; i++) {
      at = path.join(at, parts[i]);
      const to = leads(at, i === parts.length - 1);
      if (to === null) continue;
      if (spelt(to)) return true;
      whole = path.resolve(path.dirname(at), to, ...parts.slice(i + 1));
      continue next;
    }
    return false;
  }
  return true; // in a circle: no file either
}

function abroad(asked) {
  let p = asked;
  if (Array.isArray(p)) return p.some(abroad); // glob takes a list
  if (p instanceof URL || p && typeof p === 'object' && typeof p.href === 'string') {
    try { p = require('url').fileURLToPath(p); } catch { return false; } // fs refuses it too
  }
  if (p instanceof Uint8Array) p = Buffer.from(p).toString();
  if (typeof p !== 'string') return false;
  p = p.replace(/^\\\?\?\\/, '\\\\?\\'); // as the system itself writes it
  return spelt(p) || throughALink(p);
}
function missing(path, call) {
  return Object.assign(new Error(`ENOENT: no such file or directory, ${call} '${path}'`), { errno: -4058, code: 'ENOENT', syscall: call, path: String(path) });
}

// a function that takes a path takes it first, those that take two are for writing, and glob may be told where to begin
function refused(name, args) {
  return abroad(args[0]) || typeof args[1] === 'string' && /^(rename|copyFile|cp|link|symlink)/.test(name) && abroad(args[1])
    || name.startsWith('glob') && args[1]?.cwd !== undefined && abroad(args[1].cwd);
}
for (const name of Object.keys(fs)) {
  const real = fs[name];
  if (typeof real !== 'function' || /^[A-Z_]/.test(name) || name === 'createReadStream' || name === 'createWriteStream') continue;
  const wrapped = function (...args) {
    if (!refused(name, args)) return real.apply(this, args);
    if (name === 'existsSync') return false;
    const error = missing(args[0], name);
    if (args.at(-1)?.throwIfNoEntry === false) return undefined;
    const done = args.at(-1);
    if (name.endsWith('Sync') || typeof done !== 'function') throw error;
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
const NOT_THERE = path.join(path.parse(process.execPath).root, 'nmox-studio', 'another machine');
function kept(options) {
  const { env, cwd } = options;
  const bare = env && typeof env === 'object' && !Object.keys(env).some(k => k.toUpperCase() === 'NODE_OPTIONS');
  const away = cwd && abroad(cwd);
  return !bare && !away ? options : { ...options, ...(bare && { env: { ...env, NODE_OPTIONS: process.env.NODE_OPTIONS } }), ...(away && { cwd: NOT_THERE }) };
}
function withThisFile(args) {
  return args.map(a => a && typeof a === 'object' && !Array.isArray(a) && !(a instanceof URL) ? kept(a) : a);
}
const promised = require('util').promisify.custom;
for (const name of ['spawn', 'spawnSync', 'exec', 'execSync', 'execFile', 'execFileSync', 'fork']) {
  const real = children[name];
  children[name] = function (...args) { return real.apply(this, withThisFile(args)); };
  if (real[promised]) Object.defineProperty(children[name], promised, { value: (...args) => real[promised](...withThisFile(args)) });
}
const workers = require('worker_threads');
workers.Worker = class Worker extends workers.Worker {
  constructor(file, options) { super(file, options && kept(options)); }
};

// require() looks for a file without `fs`
const Module = require('module');
const find = Module._findPath;
Module._findPath = function (request, paths, ...more) {
  if (path.isAbsolute(request) ? abroad(request) : paths?.length && !(paths = paths.filter(p => !abroad(p + '/' + request))).length) return false;
  return find.call(this, request, paths, ...more);
};
Module.syncBuiltinESMExports(); // for those that import { readFile } from 'fs'
