# Quickstart: five minutes to your project running

<!-- languages -->
**English** · [Español](quickstart.es.md) · [Français](quickstart.fr.md) · [Deutsch](quickstart.de.md) · [Русский](quickstart.ru.md) · [Українська](quickstart.uk.md) · [Polski](quickstart.pl.md) · [Português (Brasil)](quickstart.pt.md) · [Bahasa Indonesia](quickstart.id.md) · [Filipino](quickstart.tl.md) · [Tiếng Việt](quickstart.vi.md) · [简体中文](quickstart.zh.md) · [हिन्दी](quickstart.hi.md) · [עברית](quickstart.he.md) · [العربية](quickstart.ar.md)
<!-- /languages -->

This page gets one of your own projects running inside NMOX Studio. It
covers only what you need for that. [The user guide](user-guide.md) is the
full manual. If you use VS Code, read
[coming from VS Code](coming-from-vscode.md) next.

## 1. Install (one minute)

**macOS, with Homebrew:**

```bash
brew install nmox/nmox-studio/nmox-studio
```

Homebrew asks once whether you trust this cask: answer `y`. It won't ask
again when you update.

**macOS, Windows, Linux, without Homebrew:** download the latest release
for your OS from
[the releases page](https://github.com/NMOX/NMOX-Studio/releases/latest):

| OS | File | Then |
|---|---|---|
| macOS | `NMOX-Studio-<version>-macos.dmg` | Drag the app to Applications. |
| Windows | `NMOX-Studio-<version>-windows-setup.exe` | Run the installer. |
| Debian, Ubuntu | `nmox-studio_<version>_amd64.deb` | `sudo apt install ./nmox-studio_<version>_amd64.deb` |
| Other Linux | `NMOX-Studio-<version>-linux.tar.gz` | Unpack it and run `bin/nmoxstudio`. |

Every one of these files includes its own Java runtime, so you have
nothing else to install for the app itself. Only the portable zip needs
Java 21 or newer already on the machine. Your projects still need their
own tools: a JavaScript project needs Node and npm. A plain page of HTML,
CSS and JavaScript needs none of them.

The macOS file is built for Apple silicon, the Windows file for x64 and
the Linux files for x86-64. On any other processor, take the portable zip
and a Java 21 or newer of your own. Sizes, memory and what the app sends
over the network are in [Questions people ask first](faq.md).

On macOS the app is notarized by Apple. The first time you open it, macOS
asks whether to open an app downloaded from the internet: click **Open**.

On Windows the installer is not signed yet, so SmartScreen says *Windows
protected your PC* the first time. Click **More info**, then **Run
anyway**.

## 2. Open your project (one minute)

Launch **NMOX Studio**. It opens three tabs: **Welcome**, **Task Rack** and
**Browser**.

To open your project, choose **File ▸ Open Folder…** (⌥⌘O on macOS,
Ctrl+Alt+O on Windows and Linux) and pick its folder. You can also do this
from a terminal, the way you would with `code .`:

```bash
cd ~/code/my-app
nmox .
```

The command returns at once. If NMOX Studio is already running, it gets the
folder; if not, it starts. Homebrew, the Windows installer and the Linux
packages put `nmox` on your PATH. For a DMG install, see
[getting `nmox` onto your PATH](user-guide.md#2-first-launch).

A folder counts as a project if it has a `package.json`, `Cargo.toml`,
`go.mod`, `pom.xml`, `composer.json`, `pyproject.toml` or one of 57 other
project files. A folder of plain HTML files counts too.

Three things happen when you open a project:

- **Project Studio**, on the left, shows your files.
- The status line, at the bottom, shows your git branch. The number of
  changed files joins it once the folder is trusted, because counting
  them runs git.
- The **Task Rack** is set up for the kind of project it is. A Vite
  project gets a Vite console, a Cargo project gets run, debug and test
  lanes, and so on. A folder that is not a project yet but holds one
  script — a `hello.py`, an `app.js`, a `main.go` — gets a **SOLDER**
  device dialled to run that file: open the **Task Rack** tab and press
  **GO**.

If the folder is a git repository you haven't trusted yet, a notice says
what is waiting until you do: the changed-file count, and hover, completion
and go-to-definition for the languages whose servers run the project's
code. Click the notice to decide.

Hover, completion and go-to-definition come from language servers. The one
for TypeScript and JavaScript comes with the installers for macOS, Windows
and Linux, so a `.ts` or `.js` file has them the first time you open it,
with nothing else on the machine. A project that has TypeScript 7 installed
uses its own compiler once you trust it.

A project with TypeScript 5 or 6 installed gets hover and completion from the
one that comes with the app, and a notice names `typescript-language-server`
for the rest: the errors of the version your project uses. A click installs
it with npm, together with ESLint's server when the project has an ESLint
configuration. (Without npm on your PATH the click copies the command
instead.) The files you have open get their intelligence when the install
finishes; you don't reopen them. The portable zip carries no TypeScript:
there a notice offers to install what is missing.

## 3. Run it (one minute)

Press **▶** on the toolbar, or F6. It runs your project the way its tools
run it: the `dev`, `start` or `serve` script from `package.json`, `cargo
run`, `go run`. It uses your project's own package manager: npm, pnpm or yarn,
or bun for a Bun project.

NMOX Studio asks whether you trust a folder when you click that notice, or
the first time you run anything in it. A project you haven't trusted runs
none of its own code: no scripts, builds or tests, and no git or language
server either, since both run what the project names. Click **Trust
Workspace** for your own code.

If your project is a dev server, its address appears on the status line
beside a **⇄** symbol, and the page opens in the **Browser** tab. Edit a
file and save, and the page reloads.

To stop everything that's running, press **■** beside ▶, or ⌥⌘. (Option,
Command and period).

If nothing happens, check the **Output** tab at the bottom. It explains why
the run couldn't start, for example that a tool isn't installed or that
dependencies aren't installed yet, and offers to fix it. **Tools ▸
Environment Doctor…** lists every tool NMOX Studio can use and shows which
are installed.

## 4. Find anything (thirty seconds)

Press **⌘I** (Ctrl+I on Windows and Linux) and type. Quick Search finds
files, menu actions, symbols, rack devices, running servers and commands,
and your `package.json` scripts. Press Enter to open or run the result.

Press **⌘P** to open a file by name.

## 5. Test it (thirty seconds)

Press **⌃F6** (Alt+F6 on Windows and Linux) to run your project's tests. To
see every test in the project before you run any, open the **Tests** window
with ⌥⌘2.

## 6. Plug a cable (one minute)

A cable lets one tool start another. Here your tests start your server.

1. Open the **Task Rack** tab. You need two devices: **VERITAS** runs the
   tests and **SURGE** runs the server. If one is missing, double-click it
   on the shelf at the left.
2. Press **Tab**. The rack turns round, and you see the jacks. Click
   **OK** on VERITAS, then **RUN** on SURGE: there is your cable.
3. Press **Tab** again, then **TEST** on VERITAS. When the tests pass, the
   server starts. When one fails, it doesn't.

No project with tests? Clone NMOX Studio's repository and open
[`examples/demo-shop`](../examples/demo-shop/README.md): its rack is wired
already, and one of its tests fails on purpose.

## If you have no project handy

- **File ▸ New Project…** creates a real project from a template (Angular,
  Vue, Svelte, React with Vite, plain JavaScript, PHP, Elixir with Mix and
  more). It creates the files, sets up git and installs dependencies.
- **File ▸ New Learning Space…** opens a guided tutorial. *Your First Web
  Page* comes first in the list.

## Where to go next

- **[The Task Rack](user-guide.md#4-the-task-rack)**. Every tool you run is
  a device on the rack, and cables between devices chain them: for
  example, run the tests whenever the build passes.
- **[The editor](user-guide.md#5-the-editor)**. Includes Emmet, colour
  swatches, breakpoint debugging for Node and Chrome, and Angular
  templates.
- **[The studios](user-guide.md#6-the-studios)**. The API, DB, Contract
  and Block studios, and the Task Board.
- **[The glossary](glossary.md)** explains the product's own words: rack,
  patch, jack, lane, aim, KVASIR.
