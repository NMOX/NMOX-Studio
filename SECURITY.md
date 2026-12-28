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

- **A folder you have not trusted runs none of its code.** No language
  server, git hook, rack device, version probe, debugger or task from an
  untrusted folder starts. Anything that makes a tool run in, or read its
  configuration from, an untrusted folder is in scope. So is a file in a
  folder above a trusted project that a tool the IDE starts would run, or
  take a program's name from, without a question that lists it. Your home
  folder, `~/NMOX` and the folders above home are yours and not asked about.
  A folder whose trust you took back in Options is one you have not trusted:
  a program that starts there afterwards, or that the app started and left
  running without saying so, is in scope.
- **Secrets live in the operating system's keychain and nowhere else.** A
  key, token or password written to a project file, a log, a problem
  report, a screenshot or a URL is in scope.
- **Text from outside is shown as text.** A file name, a server's answer,
  a database row or an imported collection that is rendered as markup, or
  that reaches a shell as anything but one argument, is in scope.
- **Nothing is sent without being asked.** The table in
  [Questions people ask first](docs/faq.md#what-leaves-my-machine) is the
  whole list of requests the product makes unprompted. A request that is
  not in it is in scope.
- **An update is what the release published.** Anything that lets the
  in-app update install a module that is not the release's own is in
  scope.

Not in scope: what a tool does after you trusted the folder and started
it, a language server's own defects, and anything that needs an attacker
who already runs code as you.

## Supported versions

The newest release. A fix ships as a new release, and the changelog names
it. Older releases are not patched: update in the app (**Tools ▸ Plugins ▸
Updates**) or install the newest one over yours.

## How the product is checked

Every rule above is a test that fails the build, listed with the defect it
came from in [the gates](docs/engineering/gates.md). Every release is
built with two static analysers, and its installers are published with
SHA-256 sums signed by the key in [KEYS](KEYS);
[INSTALL.md](INSTALL.md#verifying-what-you-downloaded) shows how to check
them.
