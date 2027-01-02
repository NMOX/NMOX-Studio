# Questions people ask first

Short answers, each one measured or read from the source. A number says
which release it was taken from. Where something was not measured, it says
so.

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
- **A cloned folder runs nothing until you say so.** Task devices, version
  checks, debuggers and every language server that can run a project's code
  wait for Workspace Trust. Each of those rules is a test that fails the
  build.

If you come from VS Code, [Coming from VS Code](coming-from-vscode.md)
maps your habits one by one, including the ones that do not carry over.

## How heavy is it?

Heavier than a text editor, lighter than a browser with forty tabs.

| | |
|---|---|
| Download, macOS disk image | 307 MB |
| Download, Windows installer | 216 MB |
| Download, Linux `.deb` | 235 MB |
| Download, Linux `.tar.gz` | 290 MB |
| Download, portable zip (no Java inside) | 162 MB |
| Installed size, macOS | 632 MB |
| Memory, idle on the Welcome tab | 511 to 525 MB resident |
| Time to the first window | 4.0 to 4.5 seconds |

All of it is release 3.24.29's, measured on 2027-01-02 on one of
GitHub's small Macs (three cores), on three launches, each in a fresh
profile. The time depends on the machine more than on the release: 3.24.27
took 6.8 to 9.1 seconds on another of those Macs the same day, and nothing
between the two makes the start faster. The same release on GitHub's Linux
machine took 6.2 to 6.4 seconds and 531 to 558 MB, and on its Windows machine
8.9 to 9.2 seconds and 449 to 461 MB. Every release is measured this way once it is
installed, and `scripts/footprint.sh report` prints the record. The
installers also carry their own Java runtime, which is most of the size. It is
not Electron: the window is Swing on the NetBeans Platform.

## What leaves my machine?

There is no account, no sign-in, no telemetry, no analytics and no crash
reporting. Nothing in the source sends usage data anywhere, and the
NetBeans usage-statistics module is not loaded: a fresh start's module
list does not contain it, and the build fails if it ever does.

These are all the network requests the product makes without being asked
each time. The first two need nothing from you; each of the others follows
from something you opened, trusted or connected. Read from the source; no
traffic capture was taken.

| Request | When | What is sent | Off switch |
|---|---|---|---|
| The newest release's tag, from `api.github.com` | 15 seconds after start, at most once a day, release builds only | An ordinary HTTPS request. No version, no identifier | **Options ▸ General ▸ Check for updates on startup** (on macOS, NMOX Studio ▸ Settings…) |
| The plugin catalog, `updates.xml` from this repository's latest release on `github.com` | First start, then weekly | An ordinary HTTPS request | **Tools ▸ Plugins ▸ Settings ▸ Check Interval ▸ Never** |
| The newest version of a framework, from its own registry (`npm view`, `cargo search`, `composer show`, `mix hex.info`) | When a rack device that shows "installed → latest" mounts, **in a folder you have trusted**. The rack of an Angular project has one from the start, so opening such a project once it is trusted is enough | The package's public name, by the tool itself | Remove the device, or do not trust the folder |
| Whatever a language server you installed chooses to fetch (YAML and TOML servers read schemas from schemastore.org, and TypeScript fetches type packages for JavaScript projects) | When a file of its language opens, **in a folder you have trusted**. Anywhere else a server that can run a project's code does not start, and one that only reads is started with no way to the network: an address that a file names is not asked. One exception is known: the Dockerfile server asks Docker Hub for an image's tags when you complete one | Decided by that server | Do not trust the folder, or uninstall the server |
| The state of your servers, from DigitalOcean or Hetzner with the token you gave, and from each server over SSH | While the Ops Hub's window is showing: the provider once a minute, each server every 15 seconds | The token to its provider; a fixed set of status commands to your own servers | Close the window |
| The chain's number, newest block and accounts, from the network selected in Contract Studio: `127.0.0.1:8545` until you choose another. In a folder you trust, the project's `.nmoxweb3.json` can change the address of the one you chose | When Contract Studio shows a project or the network changes. A watch you start stays connected over a WebSocket, or asks again and again, until you stop it | Ordinary JSON-RPC requests, to that address | Close the window |
| The IRC network you connected to | When the connection drops: it is dialled again, after longer and longer waits | Your nickname, and the password you saved for that network | **Disconnect** |
| The address set on a BEACON or HTTP device | When a cable or a clock on the rack sets the device off, in a folder you have trusted | A request to that address; BEACON also reads its certificate | Switch the clock off, or unplug the cable |

The TypeScript that comes with the app fetches nothing: its own habit of
downloading type packages is switched off, and it is started with no way
to find `npm`.

Everything else happens because you pressed the thing that does it. API
Studio sends the request you press Send on. DB Studio connects to a
database when you open its connection. The Infra Designer talks to
DigitalOcean, Hetzner or Cloudflare when you press Sync or Deploy. IRC
connects when you press Connect. The built-in Browser loads the page you
open. Debugging with an attach configuration connects to the address your
`launch.json` gives. KVASIR, the AI helper, sends what its consent dialog
lists to one of four recipients, the one you picked: Anthropic, OpenAI,
Google, or a model server at an address you typed. The fourth may be this
machine, in which case the request does not leave it.

Pressing ▶ in a folder with a plain `index.html` starts a small web server
of the IDE's own. It listens on `127.0.0.1`, so only this computer can ask
it, and it gives out files of that folder only, none whose name begins with
a dot. ■ ends it.

A saved rack can hold a clock wired to an HTTP request. From 3.14.0 a
folder you have not trusted mounts its rack with every such switch off and
says how many it left off. From 3.17.0 the cables in that rack carry
nothing either, so no press on one device can set off another.

## Does the AI see my code?

Not unless you set it up and say yes. KVASIR does nothing until you add
your own key for Claude, ChatGPT or Gemini, or give it the address of a
model server of your own. A key is stored in the operating system's
keychain ([on Windows, encrypted in the settings](#how-do-i-update-and-how-do-i-remove-it)).
Each kind of request asks for consent once and names exactly what will be
sent and who receives it. After that consent, a KVASIR
device you cabled to a failing task explains the failure without another
click, because the cable is the instruction. With nothing set up, every
AI surface says so and nothing is sent.

## Can the AI run on my own machine?

Yes, if you already run a model server. There is no bundled model, and
NMOX Studio does not install or start one. KVASIR's fourth provider,
**Your own model (OpenAI-compatible)**, posts to an address you type:
Ollama, LM Studio, llama.cpp, vLLM, or a gateway your company runs.
Press **KEY…** on the KVASIR device, or **API Key…** in the settings under
Rack & Cloud, pick it, and give the address (for
Ollama, `http://localhost:11434/v1`) and the model's name as the server
lists it. A key is optional; with none stored, no `Authorization` header
is sent at all. [A page of its own](tutorials/local-model.md) goes from
installing a server to the first answer.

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

Every night the product's tests ask a real Ollama and a real llama.cpp
server for an answer, and then again with something wrong, which has to be
said. On 2 January 2027 they were Ollama 0.40.26 and llama.cpp's build 13880.
LM Studio describes the same interface in its documentation, and KVASIR has
not been run against it.

## Do my VS Code extensions work?

No. Extensions for VS Code do not run here. What carries over is listed in
[Coming from VS Code](coming-from-vscode.md): the VS Code keymap profile,
a one-time import of your `settings.json`, and your repository's
`.vscode/tasks.json`, `launch.json`, `extensions.json` and snippets, read
as they are. What extends the product instead: a JSON file in
`~/.nmox/devices.d/` is a new rack device, a JSON file in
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

The macOS app is notarized by Apple. The Windows installer is not signed
yet, so SmartScreen shows *Windows protected your PC* the first time: click
**More info**, then **Run anyway**.
[INSTALL.md](../INSTALL.md#verifying-what-you-downloaded) shows how to check
the download first.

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
- Secrets you saved, in the operating system's keychain. On Windows, and on
  a Linux without a keyring service, they are in the settings folder
  instead, encrypted.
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

On Windows, a version before 3.24.15 did not start again after you chose a
language in Options. Install the newest version with the setup, which mends
it. With the portable zip, delete
`%APPDATA%\nmoxstudio\dev\etc\nmoxstudio.conf` first, and do the same for
another account on the same computer: the setup mends it only for the person
who runs it.

If it does not start at all, [INSTALL.md](../INSTALL.md#if-it-does-not-start)
says where its log is on each system, and the three causes met so far.

**Help ▸ Report a Problem…** opens a GitHub issue with your version,
operating system, how it was installed and the last errors from the log
already filled in, with tokens, passwords, mail addresses and home paths
taken out where they can be recognised. After a crash the next start offers
that report with the end of the crashed session's log in it. It sends nothing
by itself: you read it and press Submit, for which you need a GitHub account. **Help ▸ Ask a Question…** opens the question form in
[Discussions](https://github.com/NMOX/NMOX-Studio/discussions), where an
answer stays findable. A security defect is reported privately:
[SECURITY.md](../SECURITY.md) says how and what counts.
