# Security

NMOX Studio opens folders written by strangers, holds API keys and cloud
tokens, and starts tools on your machine. A defect in any of those is a
security defect, and this page says where to send one.

## Reporting a vulnerability

**Report it privately.** On this repository's **Security** tab, choose
**Report a vulnerability**. That opens a private advisory only the
maintainer can read.

If that button is not there, open a
[discussion](https://github.com/NMOX/NMOX-Studio/discussions/new?category=q-a)
that says only "I have a security report" and how to reach you. **Do not
put the details in a public issue or discussion.**

A good report says which version, which operating system, what you did,
and what happened that should not have. A folder that reproduces it is
worth more than a description.

## What counts

These are the product's own promises. Breaking one is a vulnerability.

- **A folder you have not trusted runs none of its code.** No rack device,
  version probe, debugger or task starts in an untrusted folder, and no
  language server that can run a project's code. Servers that only read, such
  as those for JSON and YAML, do start, and are kept from the network, so an
  address that a file names is not asked. The Dockerfile server still asks
  Docker Hub, and nobody else, for an image's tags. On Windows a path can name another
  computer, and opening it signs in there as you: those servers open no such
  path, whether a file names it or a link in the folder leads to it. The ones
  for Go and TOML, which cannot be kept from it, wait for trust, and so does
  TypeScript 7 in a folder where it finds such a link. Every command of the git window asks before a repository's own hooks
  run, before a program that its settings name for a remote does, and before
  any filter program does, one that your own git settings name included.
  Opening the folder runs none of these. A clone brings neither hooks nor
  settings; an archive unpacked with its `.git` folder can.
  Anything else that makes a tool run in, or read its
  configuration from, an untrusted folder is in scope. So is a file in a
  folder above a trusted project that a tool the IDE starts would run, or
  take a program's name from, without a question that lists it. Your home
  folder, `~/NMOX` and the folders above home are yours and not asked about.
  A folder whose trust you took back in Options is one you have not trusted:
  a program that starts there afterwards, or that the app started and left
  running without saying so, is in scope.
- **Secrets live in the operating system's keychain.** On Windows, and on a
  Linux without a keyring service, they are kept encrypted in the app's own
  settings instead: on Windows for your Windows account, on Linux with a
  master password you are asked for. A key, token or password written to a project file, a log, a problem
  report, a screenshot or a URL is in scope.
- **Text from outside is shown as text.** A file name, a server's answer,
  a database row or an imported collection that is rendered as markup, or
  that reaches a shell as anything but one argument, is in scope.
- **What is sent without being asked is written down.** The table in
  [Questions people ask first](docs/faq.md#what-leaves-my-machine) is the
  whole list of requests the product makes unprompted. A request that is
  not in it is in scope.
- **An update is what the release published.** Anything that lets the
  in-app update install a module that is not the release's own is in
  scope.

Not in scope: what a tool does after you trusted the folder and started
it, a language server's own defects, what a plugin you installed does, and
anything that needs an attacker who already runs code as you. A plugin is
code in the same process as the app, and no rule on this page holds it
back: install one only from somebody you trust.

## Supported versions

The newest release. A fix ships as a new release, and the changelog names
it. Older releases are not patched: update in the app (**Tools ▸ Plugins ▸
Updates**) or install the newest one over yours.

## How the product is checked

Every rule above is held by tests that fail the build, listed with the
defect they came from in [the gates](docs/engineering/gates.md). Each
sentence of this page's promises is listed in
[a ledger](application/src/test/resources/org/nmox/studio/application/promises.txt)
with the test that holds it or the open item that limits it. Every release is
built with two static analysers, and its installers are published with
SHA-256 sums signed by the key in [KEYS](KEYS);
[INSTALL.md](INSTALL.md#verifying-what-you-downloaded) shows how to check
them.
