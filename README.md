# NMOX Studio

**A desktop IDE for web developers.** Editor, debugger, browser, database
client, API client and a task runner you wire together like studio hardware,
all in one window. Free and open source (Apache-2.0), on macOS, Windows and
Linux.

[![Build and Test](https://github.com/NMOX/NMOX-Studio/actions/workflows/build-and-test.yml/badge.svg)](https://github.com/NMOX/NMOX-Studio/actions/workflows/build-and-test.yml)
[![License](https://img.shields.io/badge/License-Apache_2.0-blue.svg)](LICENSE)
[![Latest release](https://img.shields.io/github/v/release/NMOX/NMOX-Studio)](https://github.com/NMOX/NMOX-Studio/releases/latest)
[![NetBeans Platform](https://img.shields.io/badge/NetBeans%20Platform-31-green.svg)](https://netbeans.apache.org/)

![The Task Rack on an Angular project: MAESTRO, REFLEX, CRATE, SURGE and SCOPE as hardware-styled devices with knobs, LEDs and LCDs](ui/src/main/release/website/shots/rack.png)

*The Task Rack. Install, build, test, serve and deploy are devices you can
see. Cable one device's FAIL jack to another's trigger and the pipeline
runs itself; the patch is a file beside your project.*

**Install:**

```bash
brew trust --cask nmox/nmox-studio/nmox-studio
brew install nmox/nmox-studio/nmox-studio
```

Not using Homebrew? [Download the latest release](https://github.com/NMOX/NMOX-Studio/releases/latest)
for macOS (Apple silicon), Windows (x64) or Linux (x86-64). Every installer
includes its own Java runtime, so there's nothing else to install
([details](#download)).

| The facts | |
|---|---|
| Account, sign-in, telemetry | None. Nothing reports usage, and a gate holds that |
| Download | 216 to 308 MB by platform; 631 MB installed on macOS |
| Memory, idle | 420 to 620 MB by platform |
| Network without being asked | Two GitHub requests for updates, each with an off switch. What else can go out, and when, is [one table](docs/faq.md#what-leaves-my-machine) |
| AI | Off until you add your own key for Claude, ChatGPT or Gemini, or name a model server of your own |
| A folder you cloned | None of its code runs until you trust it |
| Licence | Apache-2.0, no paid tier |

Downloads are release 3.24.8's; size and memory were measured on 3.24.5 to
3.24.8. How, and everything else people ask first, is in
**[the questions page](docs/faq.md)**.

**Then:** [the five-minute quickstart](docs/quickstart.md) ·
[coming from VS Code](docs/coming-from-vscode.md) ·
[the second week](docs/tutorials/the-second-week.md) ·
[the user guide](docs/user-guide.md) · [glossary](docs/glossary.md)

`53 RACK DEVICES` · `90 LANGUAGE GRAMMARS` · `93 LEARNING SPACES` · `5 STUDIOS` · `11 CONTRACT CHAINS`

## What it is

| | |
|---|---|
| ![The editor on a small jQuery file: coloured keywords and strings, a minimap at the top right, the project's files on the left and the file's outline below them](ui/src/main/release/website/shots/editor.png) | ![A served page in the built-in Browser with DevTools open underneath: Pick element has outlined the page's heading, the DOM tree has the same h1 selected, and its computed styles are listed beside it](docs/images/story-06-devtools-pick.png) |
| ***An editor to work in.** 90 language grammars, language servers, a minimap, colour swatches that resolve through `var()` tokens, breakpoints in Node and Chrome, and Angular as the framework it is deliberately best at.* | ***Run it and look at it.** Press Run and the page opens in the built-in Browser. Its DevTools are part of the IDE: Pick element ties what you point at to the DOM tree and its computed styles, and Open Source takes you to the line that made it.* |

## Why this and not another IDE

**Your tooling is hardware.** Every task is a device on the **Task
Rack**, with knobs, LEDs, LCDs and patch cables. One keypress runs
install, build and test with the output on a phosphor monitor. A rack
starts wired for the kind of project it is aimed at, persists per
project, exports to GitHub Actions, and comes back after a `kill -9`. A
JSON file in `~/.nmox/devices.d/` is a new device on the shelf, with no
Java and no restart.

**The laws are tests, not intentions.** Private keys never touch the
IDE. A cloned repo's code never runs without your yes; the one known gap,
commit hooks in an unpacked archive, is in [SECURITY.md](SECURITY.md). Every
read is bounded. Secrets go to the system's keychain, or encrypted into the
app's settings on Windows and on a Linux without one, and never into a
project file. Quitting ends every process the app started, except a
background child that had already left its script. Each law was paid for by
a shipped bug and is held by a gate that fails the build, and every refusal
says why.

**Five studios, one window.** Project Studio, Block Studio, API Studio
(Postman-shaped, and it imports your Postman collections), DB Studio
(six engines, drivers included) and Contract Studio (eleven chains, no
key fields anywhere). Beside them: an Infra Designer, the Ops Hub, a
Task Board, the source-aware Browser and a Tests window.

**AI you switch on, with your own key.** KVASIR explains a failed run,
answers questions about a selection, proposes an edit as a before and
after you approve, and drafts a commit message from your staged diff.
It is off until you add a key for Claude, ChatGPT or Gemini, or name a
model server of your own (Ollama, LM Studio, any OpenAI-compatible one).
Each kind of content asks its own consent and names what leaves the
machine.

**Your VS Code habits come along.** ⇧⌘P, ⇧⌘E, ⇧⌘X, ⌃\` and ⌘D do what
your hands expect, F5 starts or continues, and the **VS Code** keymap
brings the rest. Your repository's `.vscode/tasks.json`, `launch.json`,
`settings.json`, `extensions.json` and snippets are read as they are,
and whatever cannot run as written is refused by name. `nmox .` works
from a terminal. VS Code extensions do not run here
([coming from VS Code](docs/coming-from-vscode.md)).

**A place to learn.** 93 learning spaces each generate a real project, a
walked tutorial and a rack with a live REPL; **Check My Work** runs the
exercises for real.

The one list of everything is [Features](#features), below.

## See more

![The Ops Hub — this machine on the left, a real host and two simulated servers fanned out to the right, a deploy just read back as a service, the inspector naming every link's evidence](docs/images/ops-hub.png)

*The Ops Hub (⌥⌘U, or Window ▸ Ops Hub) — create a server on DigitalOcean or Hetzner, watch it come up, connect over mosh or ssh in the IDE's Terminal, deploy, follow a container's logs, roll back, watch; every link marked observed, inferred or declared, and the simulation labeled as such.*

| | |
|---|---|
| ![Ask KVASIR](docs/images/kvasir-explain.png) | ![Contract Studio](docs/images/contract-studio.png) |
| ***Ask KVASIR*** *— right-click any selection, or press EXPLAIN on a failed run, and keep asking follow-ups* | ***Contract Studio + Kit*** *(⌥⌘6) — eleven chains, ABI-driven Interact, live watch, no keys ever* |
| ![Block Studio](docs/images/tabs/block-studio.png) | ![DB Studio](docs/images/db-grid.png) |
| ***Block Studio*** *(⌥⌘5) — compose real Web Components from typed blocks; generate(parse(code)) is byte-exact* | ***DB Studio*** *(⌥⌘7) — six engines, bundled drivers, in-grid editing with previewed UPDATEs* |
| ![Rack rear — patch cables](docs/images/rack-rear.png) | ![A collection of six requests run in one go: the Keep tab takes a token out of the login, five requests passed, and the sixth failed because its status was 404](docs/images/api-run.png) |
| *Flip the rack (Tab) and patch task pipelines by cable* | ***API Studio*** *(⌥⌘8) — a whole collection run behind its login, with the token kept from the first answer* |

Every screenshot is the real product. The whole thing on one page is
**[the visual tour](docs/tour.md)**; the same tour with the product's
own phosphor styling is the website, <https://nmox.github.io/NMOX-Studio/>.

## Download

Grab **[the latest release](https://github.com/NMOX/NMOX-Studio/releases/latest)** —
DMG (macOS, Apple silicon), installer (Windows, x64), tar.gz/deb (Linux,
x86-64), or portable zip. The DMG, installer, tar.gz and deb ship with
their own Java runtime — nothing to install. The portable zip alone
expects a Java 21+ on the machine, and it is the one to use on an Intel
Mac or an arm64 Linux machine (not tested on every release; the built-in
Browser needs JavaFX in that Java).

> **Windows note:** the installer is not yet signed, so SmartScreen will
> say *Windows protected your PC* the first time: click **More info**, then
> **Run anyway**. Verify the download against the GPG-signed
> [`SHA256SUMS`](#signed-checksums) first if you want more than Microsoft's
> word that it is unrecognised. Signing is on the list; what is published
> today is honest about where it stands.

> **macOS note:** the app is signed with an Apple Developer ID and
> notarized by Apple — Gatekeeper accepts it as *Notarized Developer ID*
> — with the ticket stapled to both the app and the DMG, so the first
> launch works offline and needs no right-click and no `xattr`. The
> in-app updater then keeps you current: it installs into your user
> directory rather than the app bundle, so an update never breaks the
> signature it shipped with.

### Homebrew (macOS)

```bash
brew trust --cask nmox/nmox-studio/nmox-studio
brew install nmox/nmox-studio/nmox-studio
```

The `brew trust` step is a one-time acknowledgment Homebrew requires for
any third-party tap; you won't be asked again for future updates. The
cask wraps the release DMG (bundled Java runtime, no separate install),
downloaded over HTTPS from this repo's releases and pinned by sha256.
Nothing is done to the app after it is copied: the DMG is notarized, so
Gatekeeper accepts it as it stands and the cask no longer needs to touch
the quarantine attribute. Update later with
`brew update && brew upgrade --cask nmox-studio`; remove cleanly with
`brew uninstall --cask --zap nmox-studio`.

### Staying current

The IDE updates itself in-app: **Tools ▸ Plugins ▸ Updates** offers the
product modules of any newer release, fed from the latest GitHub
release's update catalog — it has done so across every release since
v1.51.0. The bundled Java runtime and the platform underneath change only
when a newer release is installed over the old one (or `brew upgrade`). Once a day the studio quietly checks GitHub for a newer release
and mentions it exactly once; dev builds never check, offline never
nags, one preference turns it off. **Help ▸ What's New…** shows the
release notes bundled in the build — and, once, on the first boot after
an update, exactly the releases you have not seen.

### Signed checksums

Every release carries a GPG-signed `SHA256SUMS`: verify any download
against it with the key in [KEYS](KEYS). The macOS app and DMG are also
signed with an Apple Developer ID and notarized; the Windows installer is
not yet Authenticode-signed.

## The docs

- **[The quickstart](docs/quickstart.md)** — five minutes from download to
  your own project running.
- **[Coming from VS Code](docs/coming-from-vscode.md)** — the chords your
  hands already know (⇧⌘P, ⇧⌘E, ⇧⌘X, ⌃\`), where each VS Code idea lives
  here, and how your repository's `.vscode` tasks, launch configurations
  and settings are read.
- **[The glossary](docs/glossary.md)** — rack, patch, jack, lane, aim,
  KVASIR and the rest of the product's own words.
- **[The User Guide](docs/user-guide.md)** — the complete manual: the rack,
  the studios, the wizards, and the safety nets.
- **[The docs index](docs/README.md)** — every document, and
  **[the tutorials](docs/tutorials/README.md)** — one-sitting walkthroughs,
  one per system.
- **[The visual tour](docs/tour.md)** — every feature, one page, real
  screenshots (renders right here on GitHub).
- **[The five-minute demo script](docs/demo-script.md)** — beats, clicks,
  and what to say when you show it to a room.
- **[The Kitchen Sink](docs/kitchen-sink.md)** — the hands-on version:
  every surface exercised in one sitting, each claim matched to a proof.
- **[A Day at Meridian](docs/a-day-at-meridian.md)** — one story through
  every corner: a real site built from first experiment to standup, every
  screenshot captured live.
- **[The device reference](docs/devices.md)** — all 53 devices, generated
  from the catalog itself; CI fails if it drifts.
- **[CHANGELOG](CHANGELOG.md)** — the full release history.

The product carries its own docs, too: **Help ▸ NMOX Studio Website
(local)** serves the bundled website to you on localhost from inside the
app — the ⇄ serving chip lights on the product's own story — and the
same bytes are deployed publicly at <https://nmox.github.io/NMOX-Studio/>.

## Features

Every surface, with the proof behind each claim, is
**[the feature catalogue](docs/features.md)**. The short version:

- **The Task Rack** — 53 devices (package managers, bundlers, test runners,
  dev servers, databases, linters, git, deploy, HTTP, ssh, the KVASIR AI
  explainer, framework consoles for Angular, Vite, Next.js, Astro,
  SvelteKit, Nuxt, Phoenix and Laravel); patches persist per project, ship
  as presets, travel as files, export to GitHub Actions, and a JSON file in
  `~/.nmox/devices.d/` is a new device with no restart.
- **Quality as a shipping gate** — Lighthouse floors, coverage floors,
  bundle budgets, cert and uptime sentinels, and PREFLIGHT, the ship gate.
- **An editor to live in** — 90 grammars, LSP with ordered fallbacks,
  Go to Symbol, minimap, sticky scroll, Emmet, design-token and
  `class="…"` intelligence across stylesheets and markup, project-wide
  Rename Class, your translation catalogs checked, breakpoints in Node and
  Chrome with one session per child process and worker.
- **Angular, Vue and Svelte, first-class** — template intelligence through
  each framework's own language service, DevTools panes that read the live
  component tree.
- **The source-aware Browser** — pick an element, open its source line,
  edit a style and watch it land in the stylesheet; viewport presets;
  save-to-reload.
- **Git and GitHub, all day** — a branch chip that reads `⎇ main ±2 ↑2 ↓1`,
  line blame, conflicts resolved by Quick Fix, pull requests through your
  own `gh`; NMOX Studio as git's editor, difftool and mergetool.
- **The studios** — API Studio (Postman-shaped, security-header grades,
  a whole collection run behind its login, imports from curl, `.http`,
  OpenAPI, Postman, Insomnia and HAR), DB
  Studio (six engines, bundled drivers, TLS to MySQL/MariaDB and CouchDB,
  in-grid editing with previewed UPDATEs), Contract Studio (eleven chains,
  no key fields anywhere), Block Studio (real Web Components from typed
  pieces), the Infra Designer (DigitalOcean, Hetzner, Cloudflare), and the
  Task Board with sprints and a standup button.
- **Learning Spaces** — 93 built-in tutorials, each a real project with a
  pre-wired rack and an in-rack REPL, and Check My Work.
- **Made to be shown** — Presentation Mode, Show Keystrokes, Copy as
  Markdown, screenshots the product takes of itself.
- **Honest about your machine** — the Environment Doctor probes every tool
  the product can drive; the Standards, PWA, A11y, I18n, Image, Classic and
  Contract kits add to a project without clobbering a byte.
- **Fifteen languages**, two of them right to left, in the chrome, the
  catalogue and the docs.

## The Agent Port (MCP)

Tools ▸ **Agent Port (MCP)…** starts a Model Context Protocol server any
agent can connect to — loopback only, a bearer token, **read-only by
construction** (a build-failing ledger bans every spawn, write and stop
primitive from the package): twelve typed tools, `nmox://` resources,
prompts that fold live state in, and an event stream. The status line wears
a `⌁ agent port :N` chip while it runs. The full account is in
[the feature catalogue](docs/features.md#the-agent-port-mcp) and
[the tutorial](docs/tutorials/agent-port.md).

## Build from source

### Prerequisites

- **JDK 25** to build. The build refuses an older JDK by name at its
  first step; on macOS, `brew install openjdk@25` and point `JAVA_HOME`
  at it (the full line is in [CONTRIBUTING.md](CONTRIBUTING.md#build-and-run)).
  The bytecode still targets Java 21 and the installers bundle their own
  runtime, so JDK 25 is needed only to build. The portable zip runs on
  any Java 21 or newer.
- **Maven 3.6.3+**
- **Git**

### Build and run

```bash
git clone https://github.com/NMOX/NMOX-Studio.git
cd NMOX-Studio

./build.sh             # mvn clean install -DskipTests, after checking the JDK
./run.sh               # boots the assembled app with its own userdir/
./build.sh --verify    # the whole gate: tests, SpotBugs, find-sec-bugs, JaCoCo floors
```

The assembled app is `application/target/nmoxstudio/`. The installers
(DMG, `.deb`, `.tar.gz`, Windows setup, portable zip) are built from it
by the release workflow, `.github/workflows/release.yml`, with the
scripts in `packaging/`.

### Working on it

Rebuilding one module, running a single test the reliable way, booting
with a throwaway userdir, and what to do when a gate fails are all in
[CONTRIBUTING.md's inner loop](CONTRIBUTING.md#the-inner-loop); the
module map and the architecture are in
[CONTRIBUTING.md's "The modules"](CONTRIBUTING.md#the-modules). Every
change rides `mvn clean verify` (tests plus the SpotBugs, find-sec-bugs
and JaCoCo gates) before it becomes a pull request.

## Contributing

We welcome contributions! Please see [CONTRIBUTING.md](CONTRIBUTING.md) for details on:
- Code of conduct
- Development workflow
- Pull request process
- Coding standards

## License

This project is licensed under the Apache License, Version 2.0 - see the [LICENSE](LICENSE) file for details.
It builds on the Apache NetBeans Platform and shares its license.
(Vendored third-party components keep their own licenses, listed in the NOTICE files beside them.)

## Support

- **Issues**: [GitHub Issues](https://github.com/NMOX/NMOX-Studio/issues)
- **Discussions**: [GitHub Discussions](https://github.com/NMOX/NMOX-Studio/discussions)
- **Documentation**: [the docs index](docs/README.md) — start with [the quickstart](docs/quickstart.md)
- **Bugs**: **Help ▸ Report a Problem…** in the app prepares a report with the log tail and your environment, for you to read before you send it

---

**NMOX Studio** - wire your web tooling like a synth.
