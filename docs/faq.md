# Questions people ask first

Short answers, each one measured or read from the source. Where a number
appears, it was taken from release 3.13.4 on an Apple silicon Mac unless it
says otherwise. Where something was not measured, it says so.

## What is it?

A desktop IDE for web developers. One window holds an editor, a debugger,
a browser with DevTools, a database client, an API client and a task
runner you wire together like studio hardware. It is free and open source
under Apache-2.0.

## Why this and not the editor I already use?

Three things are different, and if none of them matters to you, stay where
you are.

- **The tools are in the window, not in extensions.** The database client,
  the API client, the browser and the task runner ship with the product
  and are tested together. There is nothing to choose, install or keep
  compatible.
- **Your tasks are a rack you can see.** Install, build, test, serve and
  deploy are devices with switches and lights, wired by cables, saved as
  one file beside the project.
- **A cloned folder runs nothing until you say so.** Language servers,
  git hooks, task devices and version checks all wait for Workspace Trust.
  Each of those rules is a test that fails the build.

If you come from VS Code, [Coming from VS Code](coming-from-vscode.md)
maps your habits one by one, including the ones that do not carry over.

## How heavy is it?

Heavier than a text editor, lighter than a browser with forty tabs.

| | |
|---|---|
| Download, macOS disk image | 311 MB |
| Download, Windows installer | 216 MB |
| Download, Linux `.deb` | 235 MB |
| Download, Linux `.tar.gz` | 289 MB |
| Download, portable zip (no Java inside) | 161 MB |
| Installed size, macOS | 631 MB |
| Memory, idle on the Welcome tab | 514 to 539 MB resident |
| Time to the first window | 5.3 to 5.4 seconds |

The last three are release 3.24.6's, measured on 2026-12-30 on one of
GitHub's small Macs (three cores), on three launches, each in a fresh
profile. The downloads are release 3.18.0's, the first to carry TypeScript's
compiler. The time depends on the machine more than on the release: 3.24.5
took 9.4 to 10.9 seconds on another of those Macs the same day, and nothing
between the two makes the start faster. The same release on GitHub's Linux
machine took 6 to 7 seconds and 560 to 603 MB, and on its Windows machine 11
seconds and 439 to 443 MB. Every release is measured this way once it is
installed, and `scripts/footprint.sh report` prints the record. The
installers also carry their own Java runtime, which is most of the size. It is
not Electron: the window is Swing on the NetBeans Platform.

## What leaves my machine?

There is no account, no sign-in, no telemetry, no analytics and no crash
reporting. Nothing in the source sends usage data anywhere, and the
NetBeans usage-statistics module is not loaded: a fresh start's module
list does not contain it, and the build fails if it ever does.

These are all the network requests the product makes without being asked
each time. Read from the source; no traffic capture was taken.

| Request | When | What is sent | Off switch |
|---|---|---|---|
| The newest release's tag, from `api.github.com` | 15 seconds after start, at most once a day, release builds only | An ordinary HTTPS request. No version, no identifier | **Options ▸ General ▸ Check for updates on startup** (on macOS, NMOX Studio ▸ Settings…) |
| The plugin catalog, `updates.xml` from this repository's latest release on `github.com` | First start, then weekly | An ordinary HTTPS request | **Tools ▸ Plugins ▸ Settings ▸ Check Interval ▸ Never** |
| The newest version of a framework, from its own registry (`npm view`, `cargo search`, `composer show`, `mix hex.info`) | When a rack device that shows "installed → latest" mounts, **in a folder you have trusted** | The package's public name, by the tool itself | Remove the device, or do not trust the folder |
| Whatever a language server you installed chooses to fetch (YAML and TOML servers read schemas from schemastore.org, and TypeScript fetches type packages for JavaScript projects) | When a file of its language opens, in a trusted folder | Decided by that server | Uninstall the server |

The TypeScript that comes with the app fetches nothing: its own habit of
downloading type packages is switched off, and it is started with no way
to find `npm`.

Everything else happens because you opened the thing that does it. The Ops
Hub talks to DigitalOcean or Hetzner with the token you gave it while it
is open. Contract Studio asks the network you selected, `127.0.0.1:8545`
by default. API Studio sends the request you press Send on. IRC connects
when you press Connect. KVASIR, the AI helper, sends what its consent
dialog lists to one of four recipients, the one you picked: Anthropic,
OpenAI, Google, or a model server at an address you typed. The fourth
may be this machine, in which case the request does not leave it.

A saved rack can hold a clock wired to an HTTP request. From 3.14.0 a
folder you have not trusted mounts its rack with every such switch off and
says how many it left off. From 3.17.0 the cables in that rack carry
nothing either, so no press on one device can set off another.

## Does the AI see my code?

Not unless you set it up and say yes. KVASIR does nothing until you add
your own key for Claude, ChatGPT or Gemini, or give it the address of a
model server of your own. A key is stored in the operating system's
keychain. Each kind of request asks for consent once and names exactly
what will be sent and who receives it. After that consent, a KVASIR
device you cabled to a failing task explains the failure without another
click, because the cable is the instruction. With nothing set up, every
AI surface says so and nothing is sent.

## Can the AI run on my own machine?

Yes, if you already run a model server. There is no bundled model, and
NMOX Studio does not install or start one. KVASIR's fourth provider,
**Your own model (OpenAI-compatible)**, posts to an address you type:
Ollama, LM Studio, llama.cpp, vLLM, or a gateway your company runs.
Press **KEY…** on the KVASIR device, pick it, and give the address (for
Ollama, `http://localhost:11434/v1`) and the model's name as the server
lists it. A key is optional; with none stored, no `Authorization` header
is sent at all.

Plain `http://` is accepted only for this machine, written as
`localhost`, `127.0.0.1` or `[::1]`. Any other host must be `https://`,
because your code would otherwise cross the network unencrypted. The
consent dialog names the host and port and says where that is: this
machine when the address is one of those three forms, and otherwise a
server "which this app cannot tell is this machine" (an `https://` name
is not looked up to find out, and it may well be yours). The yes, and a
key if you saved one, are for that scheme, host and port together:
change the address to another server, or the same server from `https://`
to `http://`, and you are asked again and the key is not sent until you
enter it again. A model on this machine sends nothing off it; a server
on another machine receives what the dialog lists, the same as a hosted
provider would. A request to this machine is made directly, never
through a proxy.

An answer may take up to five minutes in all (a model can take a while
to load), against thirty seconds for a hosted provider. Three of the
five doors can be stopped sooner, and the connection is closed when you
do: press **EXPLAIN** again on the device while it is consulting; close
the Ask KVASIR window while it says Thinking…; press **Complete with
KVASIR** again, which stops the completion still out and asks for the
new one. **Edit with KVASIR…** and the commit-message draft cannot be
stopped: they show one line in the status bar while they wait and have
no window to close, so they end with the answer or at the deadline.

An answer is read up to 8 MB. A longer one is refused whole, with a
sentence saying so, and a turn longer than 100,000 characters is shown
as its first 100,000 with a line saying how many were left out.

Not measured: the provider is tested against a stand-in server that
speaks the same protocol, and the request fields are the ones Ollama's
and LM Studio's own documentation list. It has not yet been run against
either of them.

## Do my VS Code extensions work?

No. Extensions for VS Code do not run here. What carries over is listed in
[Coming from VS Code](coming-from-vscode.md): the VS Code keymap profile,
a one-time import of your `settings.json`, and your repository's
`.vscode/tasks.json`, `launch.json`, `extensions.json` and snippets, read
as they are. What extends the product instead: a JSON file in
`~/.nmox/devices.d/` is a new rack device, a folder in
`~/.nmox/templates.d/` is a new project template, and language support
comes from the language servers you already have. The one for JavaScript
and TypeScript comes with the installers.

## Which machines does it run on?

| | Installer | Processor |
|---|---|---|
| macOS 11 or newer | `.dmg`, or the Homebrew cask | Apple silicon |
| Windows 10 or newer | `-setup.exe` | x64 |
| Linux | `.deb`, `.tar.gz` | x86-64 |

Each installer carries a Java runtime built for that processor. On an
Intel Mac or an arm64 Linux machine, use the portable zip with a Java 21
or newer of your own. That path is not tested on every release, and the
built-in Browser needs JavaFX, which a plain JDK does not carry.

Releases 3.13.4 and earlier had a defect here: on macOS and Linux the
installed app looked for a Java 21 on the machine before it reached its
own, and refused to start without one. 3.14.0 fixes it, and every release
is now installed and started on a machine with no Java at all before it
is called good.

## How do I update, and how do I remove it?

**Tools ▸ Plugins ▸ Updates** installs the product's own modules from the
newest release, into your profile. The bundled Java runtime and the
NetBeans Platform underneath change only when you install a newer release
over the old one, or run `brew upgrade --cask nmox-studio`.

To remove it: `brew uninstall --cask --zap nmox-studio`, or delete the
app (macOS), use Add or Remove Programs (Windows), `sudo apt remove
nmox-studio` (Debian and Ubuntu), or delete the extracted folder. These
are left behind on purpose, because they are yours:

- `~/.nmox/`: your devices, templates, learning spaces and Ops Hub notes.
- The settings folder: `~/Library/Application Support/nmoxstudio`
  (macOS), `%APPDATA%\nmoxstudio` (Windows), `~/.nmoxstudio` (Linux).
  The Homebrew `--zap` removes the macOS one.
- Secrets you saved, in the operating system's keychain.
- The folders you trusted, and the files above them you allowed, in Java's per-user preferences under
  `org/nmox/studio`. Options ▸ NMOX Studio ▸ Trusted Folders takes them back while the app is still there.
- The files the studios write beside your projects, such as
  `.nmoxrack.json` and `.nmoxapi.json`.

## Who makes it, and what is the licence?

One maintainer, in the open, since 2024. The licence is Apache-2.0 for
every release after 1.206.0; earlier releases were MIT. The whole release
pipeline is in the repository, so a fork can build, sign and publish its
own. Nothing is sold, and there is no paid tier.

Most of the code is written with an AI coding assistant, and most commits
say so in their co-author line. What keeps that honest is the same thing
that would keep a team honest: every change passes the tests, two static
analysers, per-module coverage floors and CI on three operating systems,
and each standing rule is a test that fails the build when it is broken.
[The gates](engineering/gates.md) lists them with the bug each one came
from.

## Why NetBeans, and why Java?

The NetBeans Platform is a window system, an editor, a debugger, a
language-server client and a self-updating module system that have been
in use for twenty years. Building on it bought those on day one. The
price is the size above and a Swing look. The platform is a library here,
not a brand: nothing asks you to know NetBeans.

## Something is broken, or I have a question

**Help ▸ Report a Problem…** opens a GitHub issue with your version,
operating system and the last errors from the log already filled in, with
tokens and home paths removed. It sends nothing by itself: you read it
and press Submit. **Help ▸ Ask a Question…** opens the question form in
[Discussions](https://github.com/NMOX/NMOX-Studio/discussions), where an
answer stays findable. A security defect is reported privately:
[SECURITY.md](../SECURITY.md) says how and what counts.
