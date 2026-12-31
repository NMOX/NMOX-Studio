// Loaded before a language server that Node runs, in a folder nobody has
// trusted (NoWayOut.java), on Windows.
//
// There a path can name another machine: //host/share/file. Reading it makes
// Windows sign in to that machine as the person, and a schema, an include or a
// search path in a project's file can hold such a path. So the functions of
// `fs` that take a path are not given one; it fails as a file does that is not
// there. A project that lies on a share itself keeps that machine and no other.
// Not covered: require(), a list of patterns to glob, the folder a child is
// started in, a worker with an environment of its own, and a link inside the
// project. No server that starts through here was seen to use one of them.
'use strict';
const fs = require('fs');
const two = p => /^[\\/]{2}/.test(p);
const machine = p => (/^[\\/]{2}(?:[?.][\\/]+UNC[\\/]+)?([^\\/]*)/i.exec(p)?.[1] ?? '').toLowerCase();
const home = process.env.NMOX_PROJECT_FOLDER || process.cwd();
const own = two(home) ? machine(home) : null;

function abroad(path) {
  let p = path;
  if (p instanceof URL || p && typeof p === 'object' && typeof p.href === 'string') {
    try { p = require('url').fileURLToPath(p); } catch { return false; } // fs refuses it too
  }
  if (p instanceof Uint8Array) p = Buffer.from(p).toString();
  if (typeof p !== 'string' || !two(p)) return false;
  if (/^[\\/]{2}\?[\\/][a-z]:/i.test(p)) return false; // a long path of this machine
  return own === null || machine(p) !== own;
}
function missing(path, call) {
  return Object.assign(new Error(`ENOENT: no such file or directory, ${call} '${path}'`), { errno: -4058, code: 'ENOENT', syscall: call, path: String(path) });
}

// a function that takes a path takes it first, and those that take two are for writing
for (const name of Object.keys(fs)) {
  const real = fs[name];
  if (typeof real !== 'function' || /^[A-Z_]/.test(name) || name === 'createReadStream' || name === 'createWriteStream') continue;
  const wrapped = function (...args) {
    if (!abroad(args[0]) && !(typeof args[1] === 'string' && /^(rename|copyFile|cp|link|symlink)/.test(name) && abroad(args[1]))) return real.apply(this, args);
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
    if (!abroad(args[0]) && !(typeof args[1] === 'string' && /^(rename|copyFile|cp|link|symlink)/.test(name) && abroad(args[1]))) return real.apply(this, args);
    const error = missing(args[0], name);
    // the two that answer with something to walk through
    if (name === 'watch' || name === 'glob') return (async function* () { throw error; })();
    return Promise.reject(error);
  };
}

// This file comes with NODE_OPTIONS. A program that is started with an
// environment made for it would be without: TypeScript's server starts one so,
// to try whether a folder can be watched.
const children = require('child_process');
function withThisFile(args) {
  const at = args.findIndex(a => a && typeof a === 'object' && !Array.isArray(a));
  const env = args[at]?.env;
  if (!env || Object.keys(env).some(k => k.toUpperCase() === 'NODE_OPTIONS')) return args;
  const own = [...args];
  own[at] = { ...args[at], env: { ...env, NODE_OPTIONS: process.env.NODE_OPTIONS } };
  return own;
}
const promised = require('util').promisify.custom;
for (const name of ['spawn', 'spawnSync', 'exec', 'execSync', 'execFile', 'execFileSync', 'fork']) {
  const real = children[name];
  children[name] = function (...args) { return real.apply(this, withThisFile(args)); };
  if (real[promised]) Object.defineProperty(children[name], promised, { value: (...args) => real[promised](...withThisFile(args)) });
}
require('module').syncBuiltinESMExports(); // for those that import { readFile } from 'fs'
