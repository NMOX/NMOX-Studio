# NMOX Studio — User Guide

<!-- languages -->
**English** · [Español](user-guide.es.md) · [Français](user-guide.fr.md) · [Deutsch](user-guide.de.md) · [Русский](user-guide.ru.md) · [Українська](user-guide.uk.md) · [Polski](user-guide.pl.md) · [Português (Brasil)](user-guide.pt.md) · [Bahasa Indonesia](user-guide.id.md) · [Filipino](user-guide.tl.md) · [Tiếng Việt](user-guide.vi.md) · [简体中文](user-guide.zh.md) · [हिन्दी](user-guide.hi.md) · [עברית](user-guide.he.md) · [العربية](user-guide.ar.md)
<!-- /languages -->

> Prefer pictures? **[The visual tour](tour.md)** shows every major feature on one page, with real screenshots (the same story in the product's own styling is the website, <https://nmox.github.io/NMOX-Studio/>). Prefer doing? **[The Kitchen Sink](kitchen-sink.md)** exercises every surface in one hands-on sitting. Prefer a story? **[A Day at Meridian](a-day-at-meridian.md)** builds one real thing through every area, screenshots from a live session.

How to actually use the thing. This guide walks the features in the order
you'll meet them: install, first launch, projects, the rack, the studios,
the wizards, and the safety nets. For every device's knobs and jacks, see
**[the device reference](devices.md)** (generated from the code — always
current). To build it or to change it, see
[CONTRIBUTING.md](../CONTRIBUTING.md).

---

<!-- contents -->
**Contents**

- [1. Install](#1-install)
- [2. First launch](#2-first-launch)
- [3. Projects](#3-projects)
- [4. The Task Rack](#4-the-task-rack)
- [5. The editor](#5-the-editor)
- [6. The studios](#6-the-studios)
- [7. Docker](#7-docker)
- [8. Wizards and kits](#8-wizards-and-kits)
- [9. Quick Search, status line, and staying oriented](#9-quick-search-status-line-and-staying-oriented)
- [10. The safety nets (things you don't have to do anything for)](#10-the-safety-nets-things-you-dont-have-to-do-anything-for)
- [11. Learning Spaces](#11-learning-spaces)
- [12. When something's wrong](#12-when-somethings-wrong)
- [Appendix: the files NMOX Studio writes (and what to commit)](#appendix-the-files-nmox-studio-writes-and-what-to-commit)
<!-- /contents -->

---

## 1. Install

**macOS (recommended):**
```bash
brew install nmox/nmox-studio/nmox-studio
```

Homebrew asks once whether you trust this cask: answer `y`. It won't ask
again when you update. The app is signed with an Apple Developer ID and
notarized by Apple, so Gatekeeper accepts it as it stands — the cask
copies it and does nothing else to it. Installing from the DMG by hand
works the same way.

**Everything else:** grab an asset from the
[latest release](https://github.com/NMOX/NMOX-Studio/releases/latest) —
macOS `.dmg`, Windows `-setup.exe`, Debian/Ubuntu `.deb`, generic Linux
`.tar.gz`. All four bundle their own Java runtime, so the app needs
nothing else. A plain HTML page runs as it is; a JavaScript project also
needs Node and npm. The
`-portable.zip` is the one bring-your-own-Java artifact (needs Java 21+ on
PATH, or launch with `--jdkhome <path-to-jdk>`).

> **macOS, first launch:** double-click it. macOS asks once whether to
> open an app downloaded from the internet, and says Apple checked it:
> click **Open**. The app is signed with an Apple Developer ID and
> notarized, and the ticket is stapled to both the app and the DMG, so
> the check works offline — no right-click, no `xattr`. The in-app
> updater installs into your user directory rather than the app bundle,
> so updating never breaks that signature.
>
> If an install of 3.0.0, 3.0.1 or 3.0.2 answered *"NMOX Studio.app" Not
> Opened*, that was a defect in how the app started its launcher script,
> fixed in 3.1.0: install 3.1.0 or later (`brew upgrade --cask
> nmox-studio`, or a new download).

### Verifying your download

Optional, twenty seconds, and two checks because they answer different
questions.

**Are these the bytes we published?** Works on every platform and covers every
asset — `SHA256SUMS` and `SHA256SUMS.asc` are release files:

```bash
curl -sL https://raw.githubusercontent.com/NMOX/NMOX-Studio/main/KEYS | gpg --import
gpg --verify SHA256SUMS.asc SHA256SUMS
sha256sum -c SHA256SUMS --ignore-missing
```

**Will macOS vouch for it?** A different question, answered by Apple:

```bash
spctl --assess --type execute -vv "/Applications/NMOX Studio.app"
```

You want `source=Notarized Developer ID`. Windows installers are not signed
yet, so the check above is the way to verify a Windows download.

### Updating

**Tools ▸ Plugins ▸ Updates** (or **Help ▸ Check for Updates**) offers
the product modules of any newer release, from the "NMOX Studio Updates"
center, which points at the latest GitHub release. Install, restart when
prompted, done. The platform also checks on its own, weekly by default
(change it under **Tools ▸ Plugins ▸ Settings**), and separately the IDE
mentions a newer release once a day; turn that off in Options ▸ General
(NMOX Studio ▸ Settings… on macOS, Tools ▸ Options elsewhere).

Every module is signed, and the certificate ships inside the product.
Since 3.24.2 the updater installs nothing that certificate did not sign,
nor an older module offered as a new one. If you ever see **An update was
refused**, nothing of that module was installed: the file was not the one
the release published. The installer then speaks of a networking problem,
which it is not. Please [report it](../SECURITY.md), and install the
release from its page instead. An update center you add yourself under
**Settings** is not checked this way: add only one you trust.

The updater replaces modules, not the application around them. The
bundled Java runtime, the launcher and the NetBeans Platform itself
change only when you install a release (`brew upgrade --cask
nmox-studio`, or a new download), and a release that changes one of them
says so in its notes — 3.1.0's `nmox` command and macOS launcher fixes
are examples. An install older than 2.35.0 cannot update in-app at all,
because 2.35.0 moved the platform: install a current release instead.

## 2. First launch

From a terminal, `nmox .` opens the folder you are standing in, the way
`code .` does: `cd myproject && nmox .`. A folder is aimed exactly as the
Welcome page's Open Folder… aims it, manifest or not; a file opens in the
editor (`nmox src/app.js`), at a line if you name one the way `code -g`
does (`nmox src/app.js:42` — a column is accepted and the editor opens at
the start of the line). A name that is not there is refused on the
terminal (`nmox: typo.js: no such file or folder`) instead of starting
anything. VS Code's `-r` is accepted and `-n` opens in NMOX Studio's
single window, since there is no second one; `-a` and `-v` are refused
by name.
`nmox -w file` opens the file and waits until you close its tab, and
`nmox -d left right` compares two files in the diff view, which makes NMOX
Studio git's editor and difftool: `git config --global core.editor
"nmox -w"`, and `nmox --help` prints the lines that make it the difftool
and the mergetool. Save the message, close the tab, and git carries on.
With the mergetool set (`mergetool.nmox.cmd 'nmox -w "$MERGED"'`),
`git mergetool` opens each conflicted file in the editor. In that file,
and in any file carrying git's conflict markers, the current side of each
conflict is tinted one color and the incoming side another, and the
`<<<<<<<` line carries a warning whose Quick Fix (⌘. on a Mac, Alt+Enter
elsewhere, or the bulb in the gutter) offers VS Code's three choices:
Accept Current Change, Accept Incoming Change and Accept Both Changes. Each
is one edit, undone by one ⌘Z; if the block changed after the warning
appeared, nothing is replaced and the status line says so. A block that
is not git's exact shape (a second separator, a block inside a block) gets
no offer, rather than a guess. The tints are the Merge Conflict colorings
in Options ▸ Fonts & Colors ▸ Highlighting.
**Team ▸ Use NMOX Studio with Git…** shows those settings beside the values
they have now, and sets them for you.
A commit message opens as git's own file: the `#` lines are comments,
only what you write is spellchecked, and a summary line past the 72
characters git's tools cut at gets a warning. A `git rebase -i` list
highlights each command and commit, and Toggle Comment drops a line
without deleting it.
Otherwise the command returns at once — the first `nmox` starts the IDE in the
background, and each later one hands its
folder to the IDE already running. Bare `nmox` just starts the IDE.
Getting `nmox` onto your PATH:

- **macOS, Homebrew:** the cask links it for you.
- **macOS, from the DMG:** link (not copy) the app's launcher —
  `sudo mkdir -p /usr/local/bin && sudo ln -s "/Applications/NMOX Studio.app/Contents/MacOS/nmox-studio" /usr/local/bin/nmox`.
  Started through a link it knows it came from a terminal; started from
  Finder or the Dock it behaves as it always has.
- **Windows:** the installer's *Add "nmox" to PATH* box, ticked by default.
  Open a new terminal afterwards; one already open keeps its old PATH.
- **Linux:** the `.deb` installs `/usr/bin/nmox`. From the tarball, link
  it yourself: `ln -s "$PWD/nmox-studio-<version>/bin/nmox" ~/.local/bin/nmox`.

On Linux and Windows you can hand NMOX Studio a folder without a
terminal too, and it is aimed the same way:

- **Linux (the `.deb`):** your file manager lists NMOX Studio under *Open
  With* for a folder. It does not become your default for folders; the file
  manager stays that.
- **Windows:** tick the installer's *Add "Open with NMOX Studio" to the
  right-click menu of folders in Explorer* box (it starts unticked, as VS
  Code's does).
  Explorer then offers **Open with NMOX Studio** on a folder and on the empty
  space inside one; on Windows 11 it sits under *Show more options*.
  Uninstalling removes it.

On macOS, use `nmox .` or **File ▸ Open Folder…**. Finder's *Open With*
and the Dock icon cannot hand NMOX Studio a folder yet, so the app does
not offer itself there.

The IDE opens with three tabs along the editor area: **Welcome → Task
Rack → Browser** — the launchpad, the rack, and where a run's page
lands. Every other window is one ⌥⌘ chord away and listed in the
Welcome's TOOLING column. On the left dock: **Project Studio** (file tree + templates),
the **Workbench** home base, and the **NPM Explorer**. A `~/NMOX` folder
is created as your default workspace; the rack aims there until you open
a project.

![First launch — the Welcome launchpad, three tabs, and the TOOLING column that lists every other window](images/tabs/workbench.png)

Shortcuts, worth learning on day one (they're also all listed right on
the Welcome tab):

This guide writes shortcuts the way a Mac keyboard prints them. On
Windows and Linux the product shows each one in your own keys, on the
Welcome tab, in its hints and in the tutorials it writes: ⌘ is Ctrl, ⌥ is
Alt and ⇧ is Shift, so ⌥⌘7 reads Ctrl+Alt+7 and ⇧⌘N reads Ctrl+Shift+N. ⌃
on its own is Ctrl everywhere; ⌃ together with ⌘ is Alt, so ⌃⇧⌘J reads
Ctrl+Alt+Shift+J. **Help ▸ Keyboard Shortcuts…** lists every chord as
your keyboard has it.

| Shortcut | Opens |
|---|---|
| **⌘I** | Quick Search — reaches everything (see §9) |
| **⇧⌘P** | Quick Search too — the chord VS Code calls the Command Palette |
| **⌘9** | Task Rack |
| **⌥⌘0** | Workbench |
| **⌥⌘1** | Task Board |
| **⌥⌘2** | Tests |
| **⌥⌘3** | IRC chat client |
| **⌥⌘4** | Browser (in-app WebKit, with DevTools) |
| **⌥⌘5** | Block Studio |
| **⌥⌘6** | Contract Studio (Web3) |
| **⌥⌘7** | DB Studio |
| **⌥⌘8** | API Studio |
| **⌥⌘9** | Infra Designer |
| **⌥⌘U** | Ops Hub |
| **⌘8** | Docker Panel |
| **⌘7** | Navigator outline for the current file |
| **⇧⌘N / ⌥⌘O** | New Project… / Open Folder… |
| **⌥⌘K / ⇧⌘L** | New Experiment… / New Learning Space… |
| **⇧⌘E** | Project Studio, with focus on the file tree |
| **⇧⌘X** | Tools ▸ Plugins |
| **⌃\`** | A terminal in the project folder, or the one already open (Ctrl+\` on Windows and Linux) |
| **⌥⌘P / ⌥⇧⌘K** | Switch Project… / Experiments… |

Arriving from VS Code? [Coming from VS Code](coming-from-vscode.md) maps
the chords and the ideas, with the Windows and Linux spellings beside
the macOS ones.

**Locations in the Terminal open on ⌘-click** (Ctrl-click on Windows and
Linux). Click a place a tool printed and the file opens at that line:
`src/app.ts:42:7` from tsc, `(/abs/app.js:10:5)` in a Node or Jest stack
frame, `tests/test_x.py:12:` from pytest, `--> src/main.rs:3:5` from
rustc, `File "x.py", line 12` from a Python traceback. An absolute path
opens as printed. A relative one is read from the aimed project's folder,
where ⌃\` starts its shell; after a `cd` into a subfolder the path may
name a file that is not there, and the status line says which path it
looked for instead of guessing. A URL or a `host:port` is never a link.

## 3. Projects

**Opening:** any folder carrying one of 64 recognized manifests opens as a
real project — `package.json`, `Cargo.toml`, `go.mod`, `pom.xml`,
`composer.json`, `foundry.toml`, `bower.json`, `Gruntfile.js`,
`gulpfile.js`, `webpack.config.js`, and friends — including the contract
chains' own manifests: a cloned Aiken repo (`aiken.toml`) or Clarinet
repo (`Clarinet.toml`) opens with its real lanes (`aiken check`,
`clarinet check`) wired, and a Tact repo rides its npm scripts. A plain folder of HTML
with script tags and **no** manifest opens too, as a STATIC project — the
classic web is first-class, not an error.

**Creating:** *New Project…* offers real scaffolds — Angular, Vue, Svelte
(Vite + Svelte 5, runes syntax), Vanilla JS, Elixir,
PHP Web (LEMP, with compose file and front controller), and Classic Web
(jQuery). Each template arrives with lint/format/test configs wired and
a git repo initialized — one scaffold commit that, when the wizard runs
the install for you, also holds the lockfile, so your first `git status`
is clean. The dialog says what the chosen template needs, whether it was
found, and the command that installs it on your system. *Vanilla Web* and
the Classic Web templates need nothing. When the project is made, the file
to change is open in the editor and a line says what to press.

**The file tree** is Project Studio (⇧⌘E). Right-click a file or folder
for New, Cut, Copy, Paste, Delete and Rename, and — as in VS Code's
Explorer — **Copy Path**, **Copy Relative Path** (relative to the
project) and **Reveal in Finder** (**Reveal in File Explorer** on
Windows, **Open Containing Folder** on Linux). For the file you are
editing, **Edit ▸ Copy Path** (⌥⌘C, Ctrl+Alt+C on Windows and Linux) and
**Edit ▸ Copy Relative Path** do the same — from the Terminal or the tree
too, for the editor you were last typing in.

**Switching is safe:** if devices are running (a dev server, a watcher),
the IDE asks before switching projects and shuts them down cleanly.
Quitting stops everything the IDE started (§10). A force-quit cannot: a
program that is killed has no time to stop others, so a dev server may run
on. The IDE offers to restart that session the next time it starts.

**Experiments** are the fastest way to try a stack — the first tool to
reach for when something is new. **File ▸ New Experiment…** (⌥⌘K, and
the first entry on the Welcome tab) picks a template and generates a
throwaway project under `~/.nmox/experiments`: no git, no recents,
already trusted, dependencies installed so the **first Run just
works** — and it opens on its own `EXPERIMENT.md` walkthrough telling
you what to press, which file to change, and where this stack's IDE
intelligence lives (an Express experiment points at Test in API
Studio and `process.env.` completion; a Vue one at the SFC style-block
powers). Keep what turns into something — **File ▸ Experiments…** ▸
**Promote** moves it out and git-inits it, **Duplicate** forks a full
copy beside the original to try a second approach, and **Discard** the rest
(a folder of yours that one only links to, as `npm install ../mylib` does,
stays as it is);
the shelf shows each one's age and its measured disk cost, an empty
shelf offers to start one, and re-opening an experiment brings its
walkthrough back. Want the guided path instead? The dialog fronts the
93 Learning Spaces.

Both shelves are one ⌘I away — type an experiment's or space's name
and Enter aims the studio there (experiments quietly, keeping the
shelf's no-recents promise; spaces loudly like any project) — and
both graduate the same way: **Promote…** moves a keeper out of its
shelf home, drops the marker, and git-inits it into an ordinary
project, with anything still running there stopped first so nothing
keeps writing into the old path. The Learning Spaces manager
(File ▸ Learning Spaces…) carries the same teaching header as the
experiments shelf — count, disk cost, each space's age — and an
empty shelf offers the 93-space catalog instead of a dead end.

![The Learning Spaces shelf — count, disk cost, age, the full lifecycle](images/spaces-shelf.png)

![A fresh Express experiment: the walkthrough open, dependencies installed, the API already serving](images/experiment-walkthrough.png)

**Run, Build, Test — and Stop:** the toolbar's ▶ (F6) runs the aimed
project the way its toolchain runs: the `dev`, `start` or `serve`
script from package.json (the first it has), `cargo run`, `go run`,
`dotnet run`, a Python project's `manage.py` (with `runserver`), `main.py`,
`app.py` or `src/main.py` (the first it has), PHP's own server for a PHP project's `public` folder, or for
the project itself when `index.php` is there, and for a plain folder of
HTML a small web server of the IDE's own, which needs no other tool. Both servers take the first free port from
8000. A Node project with none of those three
scripts says so when you press ▶ and shows its scripts in the NPM
Explorer, where a double-click runs one; a Python, PHP or Go project with
nothing to run says what ▶ looks for. Build,
Test and Clean sit beside it and in the Run menu. A dev server that
announces its address lights the ⇄ chip on the status line and opens
the page in the in-app Browser. Everything runs behind the Workspace
Trust prompt the first time. A run that could not start (the tool is
not on your PATH) says so on the status line and raises a balloon whose
click opens the Environment Doctor; the reason itself is in the Output
tab (one balloon per wall — pressing Run again replaces it, never stacks
another). A Node project that declares dependencies but has no
`node_modules` yet — a fresh clone, a wizard project whose install was
skipped — is refused out loud before it can die in "Cannot find
module", and pointed at **NPM Explorer ▸ Install** — the balloon that
comes with it runs the install on click, through the same trust gate.
Every command the
product runs for you also shows in the status bar's progress area with
a Cancel that stops exactly that command. To stop: the ■ right of Debug on the
toolbar (⌥⌘.) stops every running command at once (and says what it stopped
on the status line), and **Run ▸ Stop Build/Run** — the platform's own
item — stops one and offers **Repeat** afterwards. The ■ sees every
command the product starts for you: the ▶'s runs, a script
double-clicked in the **NPM Explorer** or run from a package.json line
(Run Script), a Focused Test or a Tests-window run, and every rack
device's run too (a device stopped this way reads STOPPED on its
faceplate, as if you had pressed its own STOP, and so does the rack's own
**Stop All** — and the record agrees: the Output tab's last line reads `[exit N] stopped`,
the flight recorder files a STOPPED, `run_history` says `stopped`,
and neither BLACKBOX nor KVASIR mistakes your own stop for a
failure); the Workbench's
RUNNING section and ⌘I list them all. A script the
NPM Explorer started prints a local address the same way the ▶ does
(the ⇄ chip lights, Live Servers sees it), shows **● running since
HH:mm** on its row, offers **Stop Script** on right-click, and refuses to start a
second copy while the first runs; Enter on a selected script runs it
too. It also arms the Browser the way the
▶ does: the script's first printed address opens in the in-app Browser.
And while a new project's or experiment's dependency install is still
running, both the ▶ and the Explorer refuse to run the project — the
status line says so and names the ■ — because a run against a
half-written `node_modules` only ends in a wall of missing modules. The ■ also sees the installs the
product starts for you (a new project's or experiment's `npm install`,
Project Configuration's add/remove, a language-server install) and an
`ng generate` — hover it and the tooltip names exactly what a press
would stop, and since when each has run. Each NPM Explorer run gets its own Output tab named like
the ■'s entry.

**In a repository as it is:** ▶ reads what is there. The language whose
project file lies in the folder itself runs, and not a frontend one folder
down; where only the frontend has something to run, that is what runs.
Python, pip and pytest come from the project's own `.venv` or `venv` once you
trust the folder, for ▶, the rack and the debugger. A Go program may lie
under `cmd/`. In a repository with many packages and no script of its own ▶
starts the only package that can run, or asks which, and the install it
offers is for all of them. Yarn's Plug'n'Play needs no `node_modules`.

**.env everywhere:** if your project has a `.env`, devices launched from
the rack get those variables. Edit it and the status line notes that
restarts will pick it up — running processes honestly keep their old
environment.

## 4. The Task Rack

![The Task Rack](images/tabs/the-task-rack.png)

The rack is extensible: third-party plugins can add devices (install their NBM via Tools ▸ Plugins). To write one, see [device-spi.md](device-spi.md).

The rack is the heart of the product. Every tool in your workflow — npm,
bundler, test runner, dev server, linter, git, deploy — is a hardware
device in a rack: knobs choose the task, GO runs it, LEDs show state, and
an LCD tells you what happened in words.

![The rack aimed at a small shop while it runs — VERITAS has passed the tests, SURGE serves the site, MONITOR prints its log, TEMPO keeps time and PING asks for the page on every tick](images/task-rack.png)

**The basics:**
- **Add devices** by dragging them from the palette (it has categories and
  a search filter). Every device has a *How to use* card in the palette.
- **Run something** by pressing a device's GO button. Hover any GO first —
  the tooltip shows the exact command line it will run. No magic.
- **Wire a pipeline:** press **Tab** to flip the rack to its rear. Drag a
  patch cable from one device's **OK** jack to the next device's **GO**
  jack. Now `install → build → test` is one keypress: the chain runs
  itself, stopping at the first failure. Output scrolls on the MONITOR
  device's phosphor screen (stderr in its own color; the TAP knob picks
  which device you're watching).
- **Undo anything structural** with **⌘Z** — device adds, removes,
  rewires. Removing a running device stops its process first.
- **Presets** give you a full wired rack in one click — Ship Gate, Dev
  Intelligence, Monorepo Lanes, E2E Loop, LAMP Bench, Web3 Bench,
  Uptime Watch. **Save Patch** writes the rack beside the project as
  `.nmoxrack.json`; aiming that project again loads it. Nothing is saved
  until you press it. If that file cannot be loaded — it is not valid
  JSON, or it is over the 8 MiB limit — the rack comes up empty and the
  status line says which, naming the file. A file that is not valid JSON
  is kept as `.nmoxrack.json.bak`, so nothing you wrote is lost. A preset,
  a patch or a shared rack goes only into the project you asked for it in: if
  another one was opened under the question, nothing is replaced and it is
  said.
- **A project starts wired for what it is.** Open a
  checkout that has no saved patch and the rack mounts the same starter
  the New Project wizard would have written beside it: a Rust or Go or
  Python project gets IGNITION, INSPECTOR and VERITAS on a REFLEX save
  loop; an Angular workspace gets HALO serving into SCOPE; a Vite site
  gets SURGE, MASTER and the install→build→test chain; an Express-style
  service gets its dev server pinging its own health route; any other
  Node package gets CRATE and NPM-9000 with its scripts. A folder with no
  project file but one obvious script at its root — a `hello.py`, an
  `app.js`, a `main.go` beside a README — gets **SOLDER** dialled to run
  that file, its output on MONITOR: press **GO**. (Two scripts that could
  each be the entry, or none this product can run, and the rack stays
  bare rather than guess.) It is a starter, not a save — nothing is
  written until you press **Save Patch** — and a directory with nothing
  to run keeps the one MONITOR a first launch shows.
- **The Rack Gallery.** **Tools ▸ Rack Gallery…** — or
  **Rack Gallery…** at the top of the rack's **Presets ▾** menu — puts every
  rack this install can mount on one shelf: the community racks that ship
  with the product, the built-in presets, the starters, and your own. Racks
  that fit the aimed project come first. Select one and the page beside the
  list says what it is for, which tools it needs **and which of them this
  machine lacks**, the devices it mounts and how they are wired, one line per
  cable, before anything mounts. Type in **Find** to search by job, tool,
  device or project kind. The racks are listed in [racks.md](racks.md).
- **Share a rack.** **Share…**
  asks what the rack is called and what it does, and shows **what leaves with
  it** before it goes: every command, path and address in its settings. If
  something looks like a credential it is flagged at the top, masked; so is
  any path that still names somebody's home directory. Your own home
  directory is rewritten to `~` wherever it appears — inside a command too —
  because a home path is a username. *Shared by* stays empty unless you type a
  name. Then choose where it goes: **Save to File…**, **Copy to Clipboard** (a
  rack is small enough to paste into a chat or an issue), or **Keep in My
  Racks**, which puts it in `~/.nmox/presets.d` so it joins the Presets menu
  and the gallery on every project. A kept rack of the same name is never
  overwritten — you are told which file is in the way. **Remove from My
  Racks…** in the gallery is the way back out.
- **Import a rack.** **Import…** opens a rack someone sent
  you — from a file, or **Import Rack from Clipboard** in the Presets menu and
  the gallery for one pasted into a chat (a Markdown code fence around it is
  fine) — and shows a page *before* anything mounts: what the rack says it is
  and who shared it, every device (naming any this install lacks — they mount
  as placeholders that keep their cables), every setting that reads like a
  command, path or address, and **what this install cannot give it**: the
  rack is mounted into a throwaway rack first, and any cable into a jack you
  do not have, or setting your devices do not understand, is named. A rack
  made with a newer NMOX Studio says so; one in a newer file *format* is
  refused outright. Mount is not the default button. A shared rack arrives at
  rest — a REFLEX saved armed, a TEMPO saved running, a TAIL saved following
  come in switched off, and so does every switch of a plugin device — and
  nothing runs until you press GO, behind Workspace Trust like anything else.
  A rack you kept in My Racks, and a plain saved `.nmoxrack.json`, open
  through the same door. The format is documented in
  [rack-files.md](rack-files.md).

![Tab flips the rack — the patch cables of the same run: VERITAS starts SURGE, both write to MONITOR, SURGE switches TEMPO on and gives PING its address, and each tick of TEMPO fires PING](images/rack-rear.png)

**Coordination, when your pipeline grows:**

- **QUORUM** joins lanes: it fires only when *all* of its wired inputs
  have succeeded — the classic "wait for lint AND test AND typecheck".
- **ENABLE gates** on long-runners: a dev server's ENABLE input means
  "don't start until this fires".
- **REFLEX** watches files and routes by glob — `src/**/*.css` to one
  chain, `**/*.ts` to another, per lane in a monorepo.
- **ROSETTA** picks the toolchain lane in mixed repos (the rack detects
  Node/Rust/Go/PHP/… per directory and aims each device accordingly).

**Toolchain-native lanes.** The lint and format devices (PURITY,
GLOSS) on AUTO speak your project's own toolchain rather than reaching
for Node tooling everywhere: a Deno workspace lints and formats with
`deno lint` / `deno fmt`, a Cargo project with `cargo clippy` /
`cargo fmt`, a Go module with `go vet` (or `golangci-lint` when the
project carries a `.golangci` config) and `gofmt` — whose
list-only-exits-zero quirk the CHECK verdict compensates for by
reading the output. A `biome.json` flips the Node lanes to Biome, and
the explicit knob positions always win over AUTO. A ROSETTA override
outranks a stray manifest, so a Go module that keeps a `deno.json`
around for scripts still vets as Go.

**Your own devices (new in 2.0.0).** The shelf is extensible with a
text editor: any `*.json` in `~/.nmox/devices.d/` becomes a real device
— knobs, buttons, LEDs, ports, patch cables, saved into the patch and
reachable from ⌘I. Declare a command as an argv array, name a knob, and
`{{knob}}` substitutes into it when the button is pressed.

The laws stay with the host, not your file: **workspace trust gates the
first spawn in a project exactly as it does for a built-in**, the button
role picks its colour, and ports are checked against the same lexicon.
The format refuses what it cannot read honestly — a shell line, a tool
named by path, an unknown variable — and skips that file whole. The
shelf names it with the reason, and a double click opens it, so a device on
your shelf always does what its label says. To begin, press **New Device…**
under the shelf: it writes one that works and opens it for you to change. See [device-files.md](device-files.md) for the reference and
[Write your own device](tutorials/your-own-device.md) for a walkthrough;
for devices that need real state (polling, long-lived
connections) the Java [Device SPI](device-spi.md) is still there.

**Quality gates** turn "looks done" into "is done":
- **VITALS** runs Lighthouse against your served app and *gates* on a
  floor — performance, accessibility, best-practices, SEO, or all.
- **VERITAS** enforces a coverage floor and re-runs exactly the tests
  that failed, by name.
- **GAUNTLET** load-benches an endpoint and gates on throughput.
- **PRISM** gates on bundle size. **BEACON** watches a URL's cert and
  uptime. **PREFLIGHT** is the ship checklist — wire its OK to your
  deploy device and deploys physically can't run until every check is
  green.
- **GOVERNOR** gates Solidity work on gas regressions (`.gas-snapshot`).
- **PURITY** runs **slither** on a Foundry project: its findings land as
  squiggles and in Action Items, High and Medium as errors. Without slither on
  your PATH the lane says how to install it (`pip3 install slither-analyzer`)
  and runs nothing. slither analyzes Solidity only: a Foundry project that also
  holds Vyper (`.vy`) files stops it, and the lane says so.

**Anything else:** **SOLDER** wraps any shell command as a first-class
device — and the whole rack **exports to GitHub Actions** (your local
pipeline and your CI are the same wiring). If the workflow file is there
already and says something else, the export asks before it replaces it. **HELM** runs commands on a
remote server over ssh. **TAIL** follows any log file. **WORMHOLE**
tunnels. **PHOSPHOR** is a terminal in the rack. If the command prints a local address (npx http-server, python -m http.server, npm run dev through NPM-9000, gulp serve through DYNAMO), the ⇄ chip lights like any serve device — ⌘I Live Servers, VITALS and BEACON see it — and goes dark when the run ends; HELM never announces (a remote host's localhost is not yours). STOP reads STOPPED whatever the process's exit code. Picking a serving from the chip or from ⌘I Live Servers opens it in the in-app Browser (the system browser only when none is wired up); the Docker panel's published port and SONAR's Browse open the same way. A serving the ▶ or an NPM script started also carries a **Stop** in the chip's menu, right under its Open; a rack device's server keeps its faceplate STOP.

**The rack stays in sync by itself.** Edit `package.json` and NPM-9000's
script knob updates in place. Edit a `Gruntfile` and DYNAMO re-parses its
tasks. Add a dependency and CRATE's display refreshes. No re-aiming, no
refresh buttons.

### KVASIR — explain the last failure

![KVASIR explaining a real failed run: the consent-gated diagnosis and the fix on the faceplate](images/kvasir-explain.png)

**KVASIR** is AI assistance the rack way: a device that explains the error
currently on the MONITOR bus, not a chat sidebar. When a run fails, press
**EXPLAIN** and KVASIR asks your AI what went wrong and the concrete next
step to fix it. A short verdict lands on the display; **VIEW** opens the
full answer. **MODEL** dials **FAST** (cheap, quick — the default) or
**DEEP** (stronger). EXPLAIN is blue: it reads and asks, it never touches
your project.

KVASIR answers in the language NMOX Studio is set to.

**Pick your AI, set your key.** KVASIR works with **Claude (Anthropic)**,
**ChatGPT (OpenAI)**, **Gemini (Google)**, or a model server of your own
(below) — your key, your pick. Press
**KEY…** to choose the provider and paste its key; the choice is remembered
for every KVASIR face (EXPLAIN, Ask, Edit, Complete, Draft Commit Message,
the studio explainers) and also sits in Options ▸ Rack & Cloud, where
**API Key…** opens the same form. Ask from the editor before there is a
key, and KVASIR offers that form before you type your question. FAST and
DEEP map onto each vendor's own pair: Haiku / Sonnet, GPT-6.1 Terra / GPT-6.1 Sol,
Gemini Flash / Pro. The key is stored in your OS keychain ([where that
is](#where-your-secrets-are-kept)), one entry
per provider, and never in any project file. Alternatively, KVASIR reads the
provider's environment variable — **`ANTHROPIC_API_KEY`** (or
**`CLAUDE_API_KEY`**), **`OPENAI_API_KEY`** (or **`CHATGPT_API_KEY`**),
**`GEMINI_API_KEY`** (or **`GOOGLE_API_KEY`**) — a stored key winning over
the environment. Keys
never cross providers, and a vendor that retires a model id can be
answered without waiting for a release: the preference
`kvasir.model.<anthropic|openai|google>.<fast|deep>` pins another. No key,
no call — KVASIR just says so.

**Or your own model server.** The fourth provider in the same list is
**Your own model (OpenAI-compatible)**: any server that speaks the OpenAI
chat API at an address you type. That covers Ollama, LM Studio, llama.cpp
and vLLM on your own machine, and a gateway your company runs. NMOX Studio
neither bundles nor starts a model; it posts to the one you already run.
[A page of its own](tutorials/local-model.md) goes from installing a server
to the first answer. Press **KEY…**, pick it, and fill in three fields:

- **Model server address**: where the API begins, for example
  `http://localhost:11434/v1` (Ollama) or `http://localhost:1234/v1`
  (LM Studio). KVASIR adds `/chat/completions`; an address with no path
  gets `/v1/chat/completions`, and the line under the fields shows the
  exact URL it will post to.
- **Model for Fast**: the model's name exactly as the server lists it
  (`qwen2.5-coder:7b`, say). There is no default, because KVASIR cannot
  know what you have pulled.
- **Model for Deep**: a second name for the DEEP position. Left blank,
  DEEP uses the Fast model.

The key field is optional here. Type one only if your server asks for
one; it goes to the OS keychain like the others, there is no environment
variable for it, and with none stored no `Authorization` header is sent
at all. A key is kept for the scheme, host and port it was saved for:
point the address at another server, or at the same server over
`http://` where it was `https://`, and the key is not sent there until
you enter it again. A key that an HTTP header cannot carry (a space in the middle,
or a character that is not plain ASCII, which a copy from a web page can
leave invisibly) is refused as you type it, with the reason and without
the key; that holds for the three hosted providers too.

The address has a law. `https://` is accepted to any host. Plain
`http://` is accepted **only for this machine**, written literally as
`localhost`, `127.x.x.x` or `[::1]`; a name or a shorthand that merely
resolves to this machine (`my.localhost`, `0.0.0.0`) is not looked up, so
over plain http it is refused, and the refusal says to write one of those
three forms. An address
with a user name and password, a query string or a fragment is refused,
and each refusal says what to change. OK stays disabled, and Options will
not apply, while the address is refused.

A request to an address on this machine is made directly. It is never
handed to a proxy, whatever proxy the IDE or the system is set to use,
and `http://localhost` is connected to as `127.0.0.1` or `[::1]`
(whichever your server is listening on) without asking the system what
the name means. An `https://` address on another machine uses your proxy
settings like any other request.

**Test Connection** sends one short fixed question (none of your code) to
the address as typed and reports the outcome as a sentence. It asks only
when you click it.

Three things differ from the hosted providers. A request gets five
minutes in all, from sending the question to the last word of the
answer, rather than thirty seconds, since a model on your own machine
can spend a while loading before its first answer; Test Connection gets
thirty seconds in all. KVASIR does not follow a redirect from your
server to another address; it tells you and stops. And a failure is
shown as its own sentence on the display: for instance, that nothing is
listening at `localhost:11434`, or that the server answered 404 for the
model name you gave. A failed `https://` connection says which failure
it was: the server did not answer in HTTPS at all (it speaks plain http),
its certificate is not trusted, or its certificate is for another name.
When the sentence is longer than the display, **VIEW** shows all of it.

**Stopping an ask.** Press **EXPLAIN** again while the device is
consulting and the request is stopped: the connection is closed and the
device is free for the next press. The display says how while it waits.
Closing an Ask KVASIR window (the editor's, or the one **VIEW** opens)
while it says Thinking… stops its request the same way, and pressing
**Complete with KVASIR** again stops the completion still out and asks
for the new one. **Edit with KVASIR…** and **Draft Commit Message with
KVASIR…** cannot be stopped: while they wait they are one line in the
status bar with no window to close, and they end with the answer or at
the deadline (thirty seconds for a hosted provider, five minutes for
your own model server). All of this holds for every provider.

If a model spends its whole answer thinking (a block of `<think>` that
never ends, or reasoning with no answer after it), KVASIR says so rather
than showing an empty answer. The sentence names the limit in force,
which is this app's own: every request asks for at most 4,096 tokens,
thinking included, so the remedy is a model that answers directly, or
turning its thinking off on the server. An answer longer than 8 MB is
refused whole, with a sentence saying so. If you change the address while a model is still answering, the
answer is shown with a line saying which server it came from; that line
is KVASIR's, and is not sent back to the model with your follow-ups.

An automatic EXPLAIN (a cable into KVASIR's trigger jack) goes only to
the provider and address your consent was checked for when the failure
arrived. Change either in the moment before it is sent and that one is
skipped; the display says so, and pressing **EXPLAIN** asks with what is
now set.

The display is a glance, for every provider: it shows the answer as plain
text, without the model's markdown marks (the `**` around a label, a
heading's `#`, the ticks around code), and when the answer is written as
labelled parts it shows the first sentence of each, so that `Diagnosis:`
and `Fix:` are both on the glass. **VIEW**, and the conversation window
it opens, keep the answer as the model wrote it; a turn longer than
100,000 characters is shown as its first 100,000, with a line saying how
many were left out. A row too long for
the display ends in an ellipsis, and hovering shows the whole row as
plain text: an answer written as HTML is shown as the characters it is,
never rendered, and nothing in it is fetched.

**What KVASIR sends, and the whole of it.** The first time you press
EXPLAIN, KVASIR asks for a one-time consent, because sending your build
output to an external service is a choice only you can make. The dialog
names the vendor that will receive it, and the consent is **per
provider** — a yes given for Anthropic is not a yes for Google or OpenAI;
switching providers asks once more. For your own model server the dialog
names its host and port and says where that is: this machine for
`localhost`, `127.x.x.x` or `[::1]`, and for any other address a server
"which this app cannot tell is this machine" (the name is not looked up
to find out). The yes is for that scheme, host and port: change the
address to another server, or the same one between `https://` and
`http://`, and KVASIR asks again. It sends **only**:

- the failing command (e.g. `npm test`);
- its exit code;
- up to five lines of what the command printed, on either stream, the
  ones that say what went wrong;
- the device (task lane) that ran it (e.g. `VERITAS`);
- the project's name.

It does **not** send your source files, your environment variables or your
`.env`. A line of output can quote a line of your code, as a failed
assertion does. What looks like a key or a password is taken out of the
command and the lines first; a password in the middle of a sentence has no
shape to be known by, so a tool that prints one can still give it away.
Until 3.24.16 only error lines were sent. Many test tools print a failure
as normal output, so since then both are read, and a yes from before does
not count: KVASIR asks once more and says why. Your API key authenticates the request and is never
part of the message (a model server with no key stored is sent none, and
the dialog says so). The consent is remembered; everything is off until you
press the button.

If the network is down, the key is wrong, or the model declines, KVASIR
says so plainly on its display — it never fails silently and never crashes.
A fault inside NMOX Studio itself is said as one too, and says which
side of the send it fell on: `A FAULT IN THIS APP — NOTHING WAS SENT`,
or `A FAULT IN THIS APP — THE ANSWER COULD NOT BE READ`. It is not
reported as being offline.

**Keep asking.** After a successful EXPLAIN, the **VIEW** button opens
the diagnosis as a conversation: ask follow-ups about the same failure
("which file first?", "what does that flag do?") and each turn carries
the full history, so the answers stay anchored to your actual error.
Same bounds and gates as the editor's Ask KVASIR; the transcript shows
exactly what the model was told, starting with the disclosed failure
context itself.

**Ask KVASIR about your code.** The same assistant reaches the editor:
select any code, in any language, right-click, and choose **Ask KVASIR
About Selection…**. Type a question (or leave it empty for a plain
explanation), pick a depth — Fast (Haiku, the default) or Deep
(Sonnet), remembered for next time — and a conversation window opens — keep asking follow-ups
about the same selection, up to ten exchanges (the cap surfaces in the
transcript, never silently). This flow has its **own**
one-time consent, separate from the failure flow — the failure consent
promises your source never leaves the machine, so sending a selection
must earn its own yes. It sends only the code you selected (capped),
the file's name and language, and your question — never the rest of the
file, other files, or your environment. Same key, same honesty: no key
or no consent and it says so; nothing is ever sent without your click.

**Let KVASIR edit your code.** Right-click a selection and choose
**Edit with KVASIR…**: say what to change ("use const", "add error
handling", "convert to async/await") and the proposed replacement
arrives as a BEFORE/AFTER preview — nothing touches your file until
you press **Apply**, which replaces exactly the selection as one undo
unit (⌘Z brings it straight back). The refusals are features: a
selection over the 8,000-character cap is refused outright rather than
truncated (a rewrite of a shortened selection would silently delete
the tail), a reply that isn't exactly one code block is refused rather
than guessed at (the model's prose "I can't do that from the selection
alone" is shown as itself), and if the file changed while KVASIR was
thinking, Apply refuses and asks you to re-select — your buffer is
never patched blind. Same consent, same key, same disclosure as Ask
KVASIR: only the selection, the file's name, its language, and your
instruction ever leave the machine.

**Let KVASIR complete at the caret.** Press **⌥⌘G** (or right-click ▸
**Complete with KVASIR**) and the code around the caret is sent once
— 6,000 characters before it, 1,500 after, clipped from the far ends
— after the same consent Ask and Edit use. The reply appears as gray
ghost text at the caret: **Tab** inserts it (one undo unit); typing,
Backspace, moving the caret, or clicking dismisses it (Escape is
swallowed by the window system inside a docked editor, so it is not
the dismiss key). A
multi-line completion shows its first line with "… +N lines"; Tab
inserts all of it. Nothing touches your file until Tab. There is no
always-on stream: no keystroke ever leaves the machine on its own, and
each press is one bounded send you asked for.

**Let KVASIR draft your commit message.** Click the git branch chip on
the status line and choose **Draft Commit Message with KVASIR…**: the
STAGED diff (and only the staged diff — up to 12,000 characters, with
truncation confessed) goes up behind its own one-time consent, and the
drafted subject-and-body lands in an editable dialog with a **Copy**
button. Nothing in this flow ever runs `git commit` — you stay the
committer. Nothing staged? It says so and sends nothing.

**Pull requests, from the same chip.** **Pull Requests…** lists the
repo's open PRs using your own `gh` CLI — your login, your config; the
IDE never stores a forge token. Select one and **Open in Browser**
shows it in the in-app Browser; **Review Threads…** shows its review
comments as plain text (path:line, author, date, body — read-only,
nothing is ever posted); **Checkout…** runs `gh pr checkout` in the
repo the list is of, whichever project is open by then, after two guards: a tree with modified or staged files is
refused out loud (untracked files alone are fine — git leaves them in
place), then a confirm names the PR, the branch and the project, with No as the default.
The files are looked at again after your Yes, so what you changed while
the question was open also stops the checkout.
If `gh` itself fails after staging files (it does on a shallow clone),
exactly those files are taken back, and the status line says so beside
gh's own reason. Your own changes are never touched: where they and the
attempt's cannot be told apart, everything stays and you are told.
No `gh`, not signed in, or not a GitHub repo? The refusal tells you
exactly which.

**The web that's coming is already typed here.** JavaScript completion
knows `Temporal`, `navigator.gpu` (WebGPU), `document.startViewTransition`,
and the built-in AI task APIs (`LanguageModel`, `Summarizer`,
`Translator`) — with snippets to match (`viewtransition`, `temporal`,
`gpu`, `llm`, `importjson`). And `.wit` files — the WebAssembly
Component Model's interface language — open as first-class citizens:
highlighting, comment toggling, completion, and an outline of every
interface, world, and record. The bets behind these live in
docs/engineering/futures-2031.md.

**Your import map is navigable.** In a project whose entry page
carries a `<script type="importmap">`, ⌘-click a bare specifier like
`'lit'` in any import statement to jump to its mapping, and press
⌃Space inside the import quotes to list every mapped specifier with
its target. Relative paths stay out of it — they never needed the map.

**The newest CSS completes too.** Anchor positioning (`anchor-name`,
`position-area`, `position-try-fallbacks`…), view transitions,
scroll-driven animations (`animation-timeline`, `animation-range`…),
`field-sizing`, `interpolate-size`, and `@starting-style` all complete
at a property position with a one-line meaning beside each — and after
the colon, that property's keyword values. The platform's own
checker may still underline them as unknown; the popup is right.

**Point an agent at your IDE.** Tools ▸ Agent Port (MCP)… starts a
local server that an AI agent (anything that speaks MCP) can connect
to and READ your project's live state: what's aimed (and which
toolchain and package manager it uses), what ran lately (the flight
recorder's launches and exits with their codes and durations — a run
you stopped yourself reads `stopped`, never `failed`), what's serving,
what's running (every command the toolbar ■ would stop, with when it
started), what you have open in the editor (the active file, unsaved
tabs flagged), where a name is declared (`find_symbol` answers from
the same Go to Symbol index as ⌥⇧⌘O), one file's structure
(`outline`, the Navigator's own items), which lines contain a literal
(`search_text`, bounded and every cap reported), what failed last,
what the linters found, what's on the rack. Start with the
`ide_context` tool for a one-call overview; every answer is typed and
structured, not just text, and every tool is annotated read-only so a
well-behaved agent knows it can call them freely.

**What gates it.** The port is off until you start it, listens on
loopback only, and hands you a token the agent must present: copy the
line for Claude Code from the dialog, which keeps the token in your own
settings, or paste the block into another agent's `.mcp.json`. That block
holds the token, so do not commit it. The address and the token work until
NMOX Studio quits. Tick **Keep this address and token** and **Start when
NMOX Studio starts**, and an agent that is set up once connects again
tomorrow. While the port listens the status
line shows **⌁ agent port :N** (click it for the dialog, or to stop);
it also dies when the IDE quits. It is strictly read-only — nothing an
agent asks can run a command or change a file, and the build fails if
that ever changes — and files that hold secrets by design are never
searched, never listed, never outlined. What your runs print, and the
commands they were started with, reach an agent with keys, tokens and
passwords taken out, by the same rule that guards KVASIR. That rule knows
the shapes of secrets; a secret that looks like an ordinary word is not
recognized. Any other file is searched as it is, so a key written into your
source code is shown to an agent that looks for its line.

**Files an agent never reads.** By name, in any case, a star standing
for any characters: `.env`, `.env.*`, `*.env`, `.envrc`, `.envrc.*`,
`.dev.vars`, `.dev.vars.*`, `.mcp.json`, `.mcp.json.*`, `mcp.json`,
`mcp_config.json`, `.claude.json`, `claude_desktop_config.json`,
`.npmrc`, `.yarnrc`, `.yarnrc.yml`, `.pypirc`, `auth.json`, `.netrc`,
`_netrc`, `.git-credentials`, `.htpasswd`, `.pgpass`, `pgpass.conf`,
`.my.cnf`, `.dockercfg`, `kubeconfig`, `.vault-token`, `secrets.json`,
`secrets.yaml`, `secrets.yml`, `secrets.toml`, `credentials`,
`credentials.json`, `credentials.yaml`, `credentials.yml`,
`credentials.toml`, `application_default_credentials.json`,
`client_secret*.json`, `local.settings.json`, `service-account*.json`,
`service_account*.json`, `serviceaccount*.json`,
`*firebase-adminsdk*.json`, `*.tfvars`, `*.tfvars.json`, `*.tfstate`,
`*.tfstate.*`, `.terraformrc`, `id_rsa`, `id_dsa`, `id_ecdsa`,
`id_ecdsa_sk`, `id_ed25519`, `id_ed25519_sk`, `*.pem`, `*.key`, `*.p8`,
`*.p12`, `*.pfx`, `*.jks`, `*.keystore`, `*.ppk`.

**A complete MCP server.** Besides tools it exposes **resources**
(browsable URIs like `nmox://context`, `nmox://runs`, `nmox://editor`
and `nmox://diagnostics` an agent attaches as context, plus templates
`nmox://outline/{file}` and `nmox://search/{query}` for the two tools
that take an argument, with **argument completion** for the file slot
from the project's own files), **prompts** (ready-made templates like
*Diagnose the last failure* that fold your IDE's live state into the
question; *Where is a symbol declared* takes a name and folds the
symbol hits in), and an **event stream**: an agent can **subscribe**
so a run starting, a server going live, or an attached outline's file
changing is pushed instead of polled for, and the same stream carries
every run's start and end as **log messages** — its whole output once
the agent asks for the `debug` level. It drops into any MCP client the
idiomatic way. The [Agent Port tutorial](tutorials/agent-port.md)
walks it by hand, and `scripts/agent-port-walk.mjs` walks it with the
official client.

## 5. The editor

![A small shop in TypeScript: its structure in the Navigator, and its own page beside the code](images/editor.png)

70+ languages highlight properly — the modern stack, the classic stack
(CoffeeScript included), and the whole config layer down to `.env`,
`.editorconfig`, nginx and Apache configs, Dockerfiles, and lockfiles.

- **Completion** is context-aware, and *classic-library-aware*: if your
  project carries jQuery, MooTools, Prototype, Backbone/Underscore, or
  Knockout (via npm deps *or* plain script tags), their APIs appear in
  completion. jQuery 1.x/2.x projects get an honest end-of-life chip, not
  a nag.
- **Navigator outline (⌘7)** shows file structure for 64 file types;
  click to jump.
- **Minimap** — a silhouette of the whole file beside every editor's
  scrollbar (one bar per line, indent to length, the visible band drawn
  over it); click or drag it to scroll. The whole document always fits
  the strip: rows shrink as the file grows, and past 40,000 lines the
  strip shows an ellipsis rather than reading on. View ▸ Minimap turns
  it off and on for every open editor at once.
- **Sticky scroll** — the declarations enclosing the top of the view
  (the class, then the method you scrolled into) stay pinned above the
  text, up to three rows of the source's own lines; click a row to jump
  to it. The rows are the Navigator outline's items, so they exist for
  the same 64 file types; the bar disappears when nothing encloses the
  top line. View ▸ Sticky Scroll toggles it for every open editor.
- **Go to Symbol (⌥⇧⌘O**, or Navigate ▸ Go to Symbol…**)** jumps to any
  function, class, rule, or heading in the whole aimed project by
  typing its name — every name the outline can see, in every file, with
  prefix/camel-case/wildcard matching. The same symbols answer in Quick
  Search (⌘I). The index is bounded and honest: `node_modules` and its
  heavy siblings are skipped, and on a very large project the dialog
  says it indexed the first 2,000 files rather than pretending it read
  everything.
- **Symbols in This File** — Navigate ▸ Go to Symbol in This File…
  puts `@` in Quick Search and lists the file's own functions, classes
  and rules with their lines; type after the `@` to narrow, Enter to
  jump. It is the outline the Navigator shows, searched.
- **Format** (Source ▸ Format; ⇧⌥F, VS Code's chord, on macOS) formats
  HTML, CSS, JSON and YAML with the editor's own formatters, and a
  JavaScript, TypeScript, Vue, Svelte, Astro or GraphQL file with the
  project's own Prettier when the project configures one. A project
  that does not is told so on the status line, with the door that
  formats with Prettier's defaults (right-click ▸ Format with Prettier)
  named; text you type while Prettier runs is never overwritten. In a
  project you have not trusted, Format asks the trust question first.
- **Toggle Block Comment** (⇧⌥A; Shift+Alt+A, and Ctrl+Shift+A on
  Linux) wraps the selection, or the caret's line, in the language's
  block delimiters and takes them off again. A range that already holds
  a delimiter is refused rather than broken, and a language with no
  block comment says so. **View ▸ Word Wrap** (⌥Z / Alt+Z) wraps long
  lines for every editor of the file's language, and remembers it.
- **Your team's snippets** — the `.vscode/*.code-snippets` files a
  repository carries are offered in completion: type a prefix, press
  ⌃Space, and the row reads *prefix — Name (description)* with the
  snippet file beside it. Accepting it inserts the body with its tab
  stops (Tab moves between them), mirrors, variables and transforms. A
  snippet is offered only in the languages its `scope` names.
- **The Tests window (⌥⌘2**, or Window ▸ Tests**)** shows every test in
  the aimed project *before anything runs* — discovered with the same
  patterns Run Focused Test uses, so the window never lists a test it
  cannot run. Double-click opens the declaration; **Run** executes
  exactly that test through the same trust gate as the editor gesture,
  and **Stop** ends the test runs (only those — never the dev server)
  while one is live.
  On a very large project the footer says the listing is partial rather
  than pretending it read everything.
- **LSP**: open a file whose language server is installed (gopls,
  rust-analyzer, pyright, …) and you get diagnostics, hover, and
  go-to-definition. JavaScript and TypeScript need no install: the app
  brings a server for them (chapter 12 says where it does not). The server's errors and warnings are also rows in
  **Action Items** (⌘6), named after the server (`[lsp:gopls]`), for every
  file the server has reported on. Some servers report only on the files
  you have open; gopls reports on the whole package.
  Missing a server? The IDE offers the install command instead of failing
  silently.

  ![Action Items listing two gopls errors, one in a file that was never opened, with the ✕ 2 ⚠ 0 count on the status line](images/lsp-action-items.png)

- **Run Focused Test**: with your caret in a test method, one action runs
  exactly that test — JS/TS, Go, Rust, Python, PHPUnit, and more.
- **`.editorconfig` is honored** — while you type and when you save.
  `indent_style`, `indent_size` and `tab_width` decide what Tab,
  Enter and re-indent write, so a tabs project gets tabs and a
  four-space project gets four spaces, per file and per glob section;
  each save applies `trim_trailing_whitespace` and
  `insert_final_newline`. An edit to `.editorconfig` reaches open
  editors within a couple of seconds. A literal tab character already
  in the file is still drawn at the tab width set in Options.
  `end_of_line` (`lf`, `crlf`) is the line ending every file is saved
  with, a file that arrived with the other one included; `charset` is
  not applied. Your formatter devices (GLOSS et al.) handle the rest.
- **A repository's `.vscode/settings.json` is honored the same way**:
  `editor.tabSize`, `editor.insertSpaces` and `editor.indentSize` decide
  the indentation, `files.trimTrailingWhitespace` and
  `files.insertFinalNewline` (when `true`) apply on save, `files.eol`
  (`"\n"` or `"\r\n"`) is the line ending files are saved with, and a
  language block such as `"[typescript]": {…}` overrides them for its
  language. A project that says `"editor.formatOnSave": false` is not
  reformatted by Prettier when you save, whatever Prettier configuration
  it carries (Format, ⇧⌥F, still formats on request). A project you have
  not trusted is not reformatted on save either (see the safety nets).
  Where the project also has an `.editorconfig`, the `.editorconfig`
  wins wherever both say something. VS Code's
  `editor.detectIndentation`, which lets a file's own indentation win,
  has no counterpart here. The first of its `editor.rulers` is where the
  editor draws its right-margin line, `editor.wordWrap` `"on"` or
  `"off"` wraps that project's files or keeps them unwrapped,
  `files.exclude` hides what it names from the project trees (a hidden
  file still opens by name and is still committed), and **Find in
  Projects** skips what `files.exclude` and `search.exclude` name.
- **Your own VS Code settings** come across once, when you ask:
  **Tools ▸ Import VS Code Settings…** reads your personal VS Code
  `settings.json` (VS Code, Insiders or VSCodium) and lists each setting
  it recognises with what it becomes here — indentation, word wrap,
  rulers, whitespace display, trimming on save, Format on Save, the
  minimap, Sticky Scroll and autosave. Settings that mean exactly the
  same here start checked, the near ones say how they differ, and Apply
  writes only the checked ones; anything else in the file is counted,
  never shown or copied.
- **The extensions a repository recommends** — VS Code extensions do
  not install here, so **Tools ▸ Recommended VS Code Extensions…**
  answers the question a `.vscode/extensions.json` raises: for each
  recommended extension, what does that job in NMOX Studio (a built-in
  feature, a window, a rack device, a language server and whether it is
  installed) or that nothing does. An extension it does not know is
  said to be unknown, never guessed at.
- **Color literals show their color** in CSS, SCSS, and Less: every
  `#hex`, `rgb()`, `hsl()`, `hwb()`, `oklch()`, `oklab()`, `lab()`,
  `lch()`, and named color is painted as the color it names, right
  where it's written — and `color-mix()` paints the actual computed
  mix, with its component colors layered inside. Comments stay prose, and
  identifiers that merely contain a color name (`$red-dark`) never
  light up. ⌘-click a literal to open a **color picker** seeded with
  that color — picking replaces the literal in its authored form (hex
  stays hex, `rgb()` stays `rgb()`, `hsl()` stays `hsl()`) as a
  single undoable edit. In the Browser DevTools, selecting an element shows a
  **WCAG contrast verdict** (ratio plus AA/AAA for normal and large
  text) computed from its own colors.
- **Compile to CSS**: right-click an .scss stylesheet and compile it
  to its sibling .css — the gesture also arms recompile-on-save, so
  every later ⌘S keeps the .css fresh (and, with a local page open in
  the Browser, repaints it — scss to pixels with no terminal).
  Partials (`_name.scss`) are refused honestly; sass errors land on
  the status bar in sass's own words. If the project's own `sass` waits
  for an answer about the folders above the project, the gesture asks.
- **stylelint findings arrive on their own**: give a project any
  stylelint config and diagnostics land in your stylesheets on
  file-open, rule names included — the modern linter that understands
  nesting, `@container`, and the new color functions, reporting beside
  the editor's built-in checks. Install once: `npm i -g stylelint-lsp
  stylelint`.
- **The Browser is a design surface too**: a toolbar dropdown
  constrains the page to a device viewport (iPhone/Android/Tablet/
  Laptop, real CSS pixels, media queries fire for real), and saving
  any web file auto-reloads a local page — the save → see loop with
  no manual refresh. Remote pages never auto-reload.

### Expand Abbreviation (⌥⌘E)

Emmet-style expansion in HTML **and Angular templates**: type
`ul>li.item$*3` and press **⌥⌘E** — the abbreviation becomes real,
indented markup with the caret parked at the first useful empty spot.
The grammar covers elements (dashed custom elements included), `.class`
and `#id` (a leading `.` or `#` implies a `div`), attributes
`[href=/ target=_blank]`, text `{hi}`, child `>`, sibling `+`,
multiplication `*3` with `$` numbering (`$$` zero-pads), grouping
`(...)`, void elements, and sensible default attributes for
`a`/`img`/`input`/`link`/`iframe`/`label`. It is auto-pair aware — the
caret sitting before an auto-closed `}` still expands — and it refuses
honestly: a bare word only expands when it *is* an HTML element, and
anything unparseable leaves your text untouched with a status-line
hint. `lorem` and `lorem5` emit deterministic placeholder text — the
canonical passage, capitalized and period-closed, the same every press
so diffs stay honest; `ul>li*3>lorem4` fills a whole mock list. And
climb-up `^` returns one level per caret — `header>h1^main` puts main
beside header, `div>ul>li^^footer` climbs two — with two honest
refusals where real Emmet silently clamps: climbing past the root, and
climbing out of a `(...)` group (put the sibling after the group). The
grammar's deliberately-out list is now empty.

The same chord speaks **CSS** in stylesheets: in any CSS/SCSS/Less pane,
`m10-20` → `margin: 10px 20px;`, `df` → `display: flex;`, `c#f00` →
`color: #f00;`, `w100p!` → `width: 100% !important;`. The grammar is an
exact-match subset — a keyword table of the declarations designers type
all day plus a numeric family (`px` default; `p`/`e`/`r` suffixes for
`%`/`em`/`rem`; margin and padding take up to four `-`-separated
values) — because a fuzzy match that guesses wrong mutates your
stylesheet. Chain declarations with `+`: `df+aic+jcc` expands to three
lines at your indent, and one bad part refuses the whole chain — never
a partial expansion. Anything it can't expand exactly is refused with the same
status-line hint, and a token after a `:` never expands — that's a
value being typed, not an abbreviation.

### Design tokens (custom properties)

![Color swatches on literals, through var() tokens, hsl, and oklch — with the Navigator outline](images/css-swatches.png)

Your design system's `--tokens` are first-class in every stylesheet
dialect. Type `var(` and complete from the **whole project's** custom
properties — each row shows the token's value, behind a color swatch
when the value is a color, so the popup doubles as a legend of the
design system (invoke with ⌃Space; document tokens list first).
**⌘-click** a `var(--token)` usage to jump to its declaration, same
file or across the project. And `var()` usages whose token declares a
color **paint as that color** right in the editor — the swatch resolves
through the indirection (document-local by design; cross-file
resolution rides the completion and the jump, which run off the paint
path).

In a monorepo, "the project" is the file's own package **and the
workspace packages it depends on**: when `packages/web/package.json`
lists `"@acme/tokens": "workspace:*"`, the tokens declared in
`packages/tokens` complete and ⌘-click from `packages/web`, and a
sibling package it does not depend on stays out. The same goes for
the classes below. Its own package's declarations come first.

### The class attribute knows your stylesheets

![class="btn-" completion offering the project stylesheet classes with their declaring file](images/class-completion.png)

In HTML, Vue, Svelte, and Angular templates, `class="…"` completes
from the classes your project's stylesheets **actually declare** —
CSS, SCSS, Less, indented Sass, and the markup family's own `<style>`
blocks — each row naming its declaring file (⌃Space; this file's
classes list first). **⌘-click** a class in the attribute to land on
its rule, or ⌘-click a `.selector` in a stylesheet to land on its
first `class="…"` usage in your markup — the status line reports the
count when there are more. **Rename Class…** rewrites only the
package you are in, and refuses a new name that a package it depends
on already declares. Classes only, deliberately: `#id` selectors
are textually indistinguishable from hex colors without a full value
parser, so the id attribute waits rather than guessing.

**Rename Class…** (right-click any class token, in markup or a
stylesheet) rewrites every whole-token span across the project — attr
usages, `<style>` selectors, stylesheet rules — and reports the count
per file. It refuses out loud rather than guessing: renaming onto an
existing class (the rules would merge), a project larger than the
bounded file census (a partial rename is corruption), or unsaved
changes in any affected file. Open, unmodified editors reload the
renamed text themselves.

![The Rename Class dialog](images/rename-class.png)

### Run Script, from the caret

Right-click any line inside package.json's `"scripts"` object and
**Run Script** runs it — through the same Workspace Trust gate and
package-manager detection (corepack pin, then lockfile) as every other
runner. A dependency named like a script never runs, and a `scripts`
key nested in some other object never qualifies; the refusals say so
on the status line.

### Env keys, first-class

Type `process.env.` (or Vite's `import.meta.env.`) in any JS/TS file
and completion offers the keys your project's real `.env` family
declares — `.env`, `.env.local`, and the mode variants — each row
naming its declaring file, with values truncated in the popup so a
secret is reminded, never disclosed. **⌘-click** a key to land on its
declaring line. `fetch('/api/…')` gets the same treatment one gesture
over: ⌘-click the path string and land on the Express route that
registers it — in a monorepo, in whichever workspace package declares
a server framework (`express`, `fastify`, `koa`, `hono`), since a
`web` package rarely depends on the `api` package it calls. A path no
route registers says so on the status line, and says when it could
not read every package.

![process.env completion from the project's own .env](images/env-completion.png)

### Translations in your project

A web project's own translation catalogs are data the editor reads,
the way it reads your stylesheets and your `.env`. **Tools ▸ Check
Translations…** finds the catalogs (i18next's `public/locales/<lng>/`,
vue-i18n and svelte-i18n's `src/locales/`, Angular's
`src/locale/messages.xlf` with its `messages.<lng>.xlf` siblings in
XLIFF 1.2 or 2.0, Lingui's `.po` files, Paraglide's `messages/`,
react-intl's `src/lang/`, or the I18n Kit's own `locales/` beside its
`i18n.js`), picks the source locale (`en` when there is one, else the
locale your config names, else the largest catalog) and reports three
things, off the paint thread, as squiggles on the catalog files and
rows in Action Items:

- **Missing** — a source key a locale does not have. Plural and
  context forms are compared on their base key, so a Polish
  `items_few` beside an English `items_one` is a translation, not a
  gap; an Angular unit still in state `new` or a Lingui `msgstr ""`
  counts as missing on its own line.
- **Identical to the source** — a value copied rather than
  translated. Values with no letters, ICU plurals and selects,
  vue-i18n `a | b` forms and the source locale itself are never
  counted; at most fifty are listed per locale and the status line
  says how many more.
- **Placeholder mismatch** — the one that is a bug: a translation
  whose `{{name}}`, `{name}`, `{0}`, `%s` or ICU argument set differs
  from the source's. This one is an error.

A fourth, **unused**, names source keys no source file references —
`t('k')`, `$t`, `i18n.t`, `<Trans i18nKey>`, `data-i18n` and its
attribute forms (`data-i18n-alt`), `<FormattedMessage id>`, `formatMessage({id})`, `keypath`, `$_`,
`m.key(` — and it is honest about its limits: it runs only when the
source walk read every file (the walk is bounded), and the moment
any dynamic lookup exists (`` t(`errors.${code}`) ``, `t(prefix +
k)`) every unused key becomes *possibly unused* with the dynamic
prefixes named. Angular judges unused as ids a translation carries
that `messages.xlf` no longer has; Lingui keys are source text and
the check is skipped, and the sentence says so.

The status line ends the run in one sentence (`Translations: 3
catalogs, de missing 4, fr identical 2, 1 key possibly unused`). A
catalog that will not parse publishes nothing — the previous run's
findings stay true and the file is named on the status line. YAML
catalogs are not read yet: a vue-i18n project keeping its catalogs
in `.yaml` gets one finding on its package.json line saying so, and
nothing is guessed.

The same catalogs feed the editor. Inside a lookup — `t('`, `$t('`,
`i18n.t('`, `data-i18n="`, `data-i18n-alt="`, `i18nKey="`, `<FormattedMessage id="`,
`formatMessage({id:'`, `keypath="`, `$_('`, or Paraglide's `m.` — ⌃Space
offers the source catalog's keys, each row naming its file and the
source value (truncated, the way an env value is shown); a namespaced
prefix (`common:`) narrows to that file. **⌘-click** a key to land on
its line in the source catalog; a key declared nowhere says so on the
status line, naming the catalog folder. Both work in JS/TS, HTML, Vue,
Svelte and Angular templates, and neither fires inside `fetch('…')` or
a template literal with `${…}` in it.

### Links in your documentation

A README is read on GitHub, and a link in it that goes nowhere is found by
the next reader, not by you. **Tools ▸ Check Markdown Links…** reads every
Markdown file in the aimed project and checks each relative link and image
the way GitHub will render it: the file or folder it names must exist, and
a `#heading` must be a heading of that file under GitHub's anchor rule
(lower-cased, punctuation dropped, spaces as hyphens, a repeated heading
numbered `-1`, `-2`). A link that goes nowhere is an error; a missing
heading, and a link that climbs out of the project, are warnings. They
arrive as squiggles on the link and as rows in Action Items, and the status
line sums the run up (`Markdown links: 12 files, 148 links, 1 goes
nowhere`).

Links with a scheme (`https:`, `mailto:`) are not checked: nothing leaves
your machine. Neither is anything inside a code fence or an inline code
span, since a link in an example is an example, nor the fragment of a link
into a source file (`app.js#L10` is GitHub's line anchor). A link starting
`/` is read from the project's root, as GitHub reads it.

### Angular templates, first-class

`.component.html` files are their own language in NMOX Studio, lit by
the Angular team's own grammars — `@if`/`@for` blocks, structural
directives, and interpolations all highlight, and `@`-block /
`*`-directive completion appears in any project with an
`angular.json`.

- **Template type-checking**: install the Angular Language Service
  when the IDE offers it (the install runs *inside your project* —
  the service must match your workspace's Angular and TypeScript
  versions, and the install leaves your project's TypeScript as it is;
  the service needs TypeScript 5 or 6, not 7). After that, binding to a
  property that doesn't exist on the component class draws the Angular
  compiler's own "Did you mean…?" error as you type.
- **⌘B in a template** jumps to the definition — `{{ title }}` lands
  on the `title` field in the component class.
- **Right-click ▸ Open Angular Template** in a component class opens
  the template its decorator points at (`templateUrl` wins; the
  same-basename sibling is the fallback). **Right-click ▸ Open
  Component Class** in a template goes the other way. Misses are
  reported on the status line — an inline-template component has no
  file to open, and the action says so.

### Vue and Svelte components, first-class

`.vue` and `.svelte` files get the whole keyboard (they carry real
editor kits, so ⌘/ toggles comments and **⌥⌘E expands
Emmet abbreviations** right in your component markup, in every keymap
profile). Auto-pairs type and delete symmetrically, and **⌃Space
completion speaks the framework**: Vue directives with their
shorthands (`v-if`, `v-model`, `@click`, `:class`), the Composition
API and `<script setup>` macros, and the built-in components; Svelte
5 runes including the dotted forms (`$state.raw`, `$effect.pre`),
template blocks and directives.

**Vue diagnostics that actually arrive:** when a `.vue` file opens in
a trusted workspace with no language server yet, the IDE offers a
one-click project-local install of `@vue/language-server@2` with
TypeScript (it must be the 2.x line — the 3.x server only serves
VS Code's tsserver-bridge arrangement and publishes nothing to any
other editor). With it installed, the server runs against your
project's own TypeScript and a typo'd property in a template gets the
real compiler squiggle. Svelte's `svelteserver` works with its
defaults — install it globally or let the project pin it.

### Debugging with real breakpoints

Click the gutter (or **⌘F8**) to set a breakpoint, then press **F5**.
With nothing being debugged, F5 starts: it offers the project's
`.vscode/launch.json` configurations when there are any, and otherwise
debugs the project's own entry (Debug Main Project, below). While a
program is paused, the same key continues it. A project with neither a
configuration nor an entry says so on the status line and points at
Debug File. To debug just the file in the editor, press **⇧⌘F5** — or
**Debug ▸ Debug File**, or right-click → **Debug File (breakpoints)** —
and the program stops there — with the call stack, the variables in
scope, stepping, and watch expressions you can evaluate against the
paused program. The menu row and its chord are the platform's own; they enable for one JavaScript, TypeScript, Python or Go
file inside the open project, and run the same launch as the
right-click, Workspace Trust prompt included. **Debug ▸ Debug Main
Project** and the toolbar's bug button debug the project's
own entry instead of the selection: for a Node project the file its
`start` script runs under `node`, else its `main`, else `index.js`; for
a Go project `main.go`. A project whose scripts start a dev server
rather than a program keeps the button disabled — use Debug File on
the file you mean. A repository that carries `.vscode/launch.json` has
a third door: type a configuration's name into Quick Search and Enter
starts that configuration's Node or Python `program` in its `cwd`, with
its `args`, its `env` and `envFile` and the runtime it names
(`runtimeExecutable` and `runtimeArgs`, so an `npm run dev` or a `tsx`
configuration starts as written), attaches to a `node --inspect`
process on this machine, or opens a Chrome configuration's `url` with
its `webRoot`. `"program": "${file}"` is the file the editor shows, and
a `preLaunchTask` naming a task of `.vscode/tasks.json` runs first: the
debugger starts when the task has succeeded. A configuration that sets
anything the debugger cannot pass on is refused by name on the status
line instead of started without it.

![A JavaScript breakpoint hit: the program is paused on line 18, and the Variables window lists the scopes to open](images/debug-javascript.png)

Debugging a **server** works the same way: run *Debug File*, hit the
endpoint from anywhere (curl, a browser, API Studio), and the breakpoint
stops the request mid-flight. The debuggee's console — the `listening on
3100` line and everything after it — appears in the **Output** window,
which opens with the session.

> **The Breakpoints window lists the project you have open.**
> Window ▸ Debugging ▸ Breakpoints shows every breakpoint in the aimed
> project, with a checkbox to disable one. By default it shows only breakpoints from opened
> projects, so a breakpoint in a file you opened on its own still stops the
> program and still marks the gutter, but the window leaves it out. To list
> those too, turn off **From Opened Projects Only** under the window's
> *Breakpoint Groups* button.

- **JavaScript and TypeScript** debug through
  [js-debug](https://github.com/microsoft/vscode-js-debug) — the same
  engine VS Code uses — **bundled in the box**. Nothing to install: if
  `node` runs your file, you can debug it. (TypeScript works where node
  runs it directly, or via source maps on compiled output.) The debugger
  itself also runs under your `node`, and it needs **Node.js 20 or
  newer**. It cannot start under Node 18 or older: the IDE refuses that
  launch on the status line, naming the Node it found, before anything
  is started. The same floor holds for *Debug in Chrome*, whose debugger
  is the same one.
- **Python** uses debugpy, **Go** uses delve. Install those yourself;
  the IDE tells you the command if they're missing.
- The program runs with your project root as its working directory, so
  `require`, imports, and `node_modules` resolve exactly as they would
  from a terminal.
- Debugging runs your project's code, so the first time in a folder the
  IDE asks whether you trust it — the same gate the rack uses before it
  fires a device. **Keep Safe** stops the launch before anything runs.
  A file lying directly in your home folder or in `~/NMOX` starts without
  the question.

![The Workspace Trust gate stopping a debug launch in an untrusted folder](images/debug-workspace-trust.png)

The **INSPECTOR** rack device is a different tool for a different job: it
starts your program with a debug port open (`node --inspect`, `dlv`,
`debugpy`) and prints the endpoint, so you can attach an external client
like chrome://inspect. A Python project runs in its own environment; where
that one has no `debugpy`, the output names the command that puts it there.
Use the editor action for breakpoints in NMOX
Studio; use INSPECTOR when something else does the debugging.

A debug session follows your program's children too. A
`child_process.fork`, a `worker_threads` Worker, or a worker's own
children each appear in the Debugging window as a session of their own,
named for the file they run, and stop at the breakpoints you set in
their files — set a breakpoint in `child.js`, debug `parent.js`, and the
child pauses in its own session the moment it reaches the line. Each
session closes with the run. The program's output, its children's and
workers' included, arrives in the first session's console in the Output
window, so a script that prints and exits at once still shows what it
printed. The **Sessions** window opens by itself the moment a run
has a second session, so a child that stops is never a
secret; for a single-session run it stays out of the way, as the
platform intends.

![Two debug sessions in the Sessions window — the parent and a worker it started, the editor stopped on the worker's line](images/debug-sessions.png)

### Debugging in the browser

Browser-side JavaScript debugs the same way: right-click an `.html`,
`.js`, or `.ts` file → **Debug in Chrome (breakpoints)** and the IDE
launches Chrome (or Edge/Chromium — whichever is installed) at your
page. Breakpoints set in the editor stop the code running *in the
browser*, with the same stack, variables, and stepping.

Where the browser goes, most-live source first: if a rack serve device
(IGNITION, NPM dev server, …) is already announcing a URL for the
project, that page is what opens — breakpoints bind inside the site you
are actually running, dev-server transforms and all. With no live
server, an `.html` file opens directly from disk; a bare script with no
server has no page to load it, and the status line says so instead of
guessing. The browser runs with a fresh throwaway profile — your real
Chrome stays untouched — and stopping the session closes it completely.

A page's **Web Workers** debug too: each `new Worker(…)` the
page starts becomes a session of its own in the Debugging window, and a
breakpoint set in the worker's file stops the worker there. A worker
runs, and pauses only where you asked.

### Presenting and sharing

Three gestures for the person who shows NMOX Studio to a room, a
reader, or a feed — the developer-evangelist grant:

- **View ▸ Presentation Mode.** One toggle makes every open editor
  legible from the back of a room: the editor font grows by ten points,
  live, in every editor that is open now or opened while the mode is on.
  It rides the platform editor's own text zoom (the same ⌥-wheel zoom you
  can still use to fine-tune on top), so nothing is written to your
  settings — toggle it off, or restart, and the font is exactly what it
  was. The in-app Browser follows: the page zooms to 150% of your own
  zoom while presenting and comes back exactly when you stop, so a demo
  of the running app reads from the back row too — and so do the
  Output window and every open Terminal, so the run you just started and
  the shell you type into can be read along with the code. The menu item shows a
  check while the mode is on and the status line says so.
- **View ▸ Show Keystrokes.** The chord you just pressed appears large at
  the bottom of the window for a moment — ⌘S, ⌥⌘G, ⇧⌘O, or `⌘Z ×3` when
  you repeat one — so the room can follow your hands. Only chords with
  ⌘, ⌃ or ⌥ and the function keys are shown; what you type never is, so a
  password or a token can't end up on the projector. Toggle it off, or
  restart, and it's gone.
- **Edit ▸ Copy as Markdown** (or right-click). The selection — or, with nothing
  selected, the whole file — lands on the clipboard as a fenced code
  block tagged with the file's language (` ```jsx `, ` ```typescript `,
  ` ```bash `…), ready to paste into a README, a GitHub issue, a blog
  post or a chat. Two things a hand-typed fence gets wrong are handled
  for you: the block always ends the code in one clean newline, and a
  snippet that itself contains three backticks gets a longer fence so it
  renders whole instead of ending early. The status line says how many
  lines were copied and which tag they carry.
- **Edit ▸ Copy as Markdown with Link** (or right-click). The same block,
  followed by a link to those exact lines on GitHub —
  `[src/App.jsx#L3-L14](https://github.com/you/repo/blob/main/src/App.jsx#L3-L14)`
  — for an issue, a review comment or a post that should say where the
  code lives. It links the branch you have checked out (a detached HEAD
  links by commit), so what you paste is what a reader can open. It only
  vouches for what it can read: a file outside a git repository, a
  repository without an `origin`, or an origin that is not GitHub is a
  spoken refusal on the status line, and nothing is copied.
- **Edit ▸ Open on GitHub** and **Edit ▸ Copy GitHub Link** (or
  right-click, in the editor and on Project Studio's tree). The same
  link without the block: the caret's line or the selection's lines, a
  file, or a folder (its `tree` page; the project's root folder is the
  repository's front page). Open goes to your own browser, where you are
  signed in, so blame and review comments work. The same refusals apply,
  and an editor with unsaved changes is refused, since the link would
  show lines that differ from what you see.
- **Team ▸ New Pull Request on GitHub** (also on the git chip's menu).
  GitHub's own New Pull Request page for the branch you have checked out,
  in your browser: the step after a push, without finding the repository
  and the branch by hand. A detached HEAD is refused, since it has no
  branch to propose.
- **Tools ▸ Save Screenshot…** The whole IDE window, painted by Swing at
  2x, saved as a PNG where you choose (Pictures by default, named by
  the moment: `nmox-studio-2026-09-06-081530.png`). Because it is the
  IDE painting itself rather than the OS capturing the screen, there is
  no screen-recording permission to grant, no desktop in the frame and
  nothing to crop, and the text is crisp on a retina slide. The status
  line names the file and its pixel size.
![The editor tab alone, saved by Save Editor Screenshot… at 2x](images/editor-screenshot-2x.png)

- **Tools ▸ Save Editor Screenshot…** The same shot of just the editor
  area's selected tab — toolbar, gutter, code, sidebars, no IDE chrome —
  for a slide that wants the code alone, named after the document
  (`App.jsx-2026-09-06-081530.png`). It takes the tab you are looking at
  even when the focus is in the Navigator or a tool window; with nothing
  open in the editor area the status line says so instead of saving a
  blank.
- **Tools ▸ Copy Editor Screenshot.** The same editor shot straight onto
  the clipboard, ready to paste into Slack, an issue or a slide — no
  chooser, no file.
- **Copy as Markdown in Help ▸ What's New….** The release notes
  on screen, as Markdown under their changelog headings — a release post
  starts here.
- **Tools ▸ Copy Project Tree as Markdown.** The aimed
  project's layout as the box-drawing tree a README shows, fenced and
  ready to paste — directories first, `node_modules/ …` named but not
  expanded, deep or huge trees capped with the remainder counted.

## 6. The studios

### Keyboard and screen-reader access

The rack is fully operable without a mouse: **Tab** moves between a
device's controls (a focus ring shows where you are), **arrow keys**
turn the focused knob (Home/End jump to the rails), and **Space/Enter**
press buttons and flip toggles. Every knob, button, LED, LCD and meter
on all 53 devices reports its name, role, value and state to assistive
technology, so screen readers announce the rack the way they announce
native controls. (With a control focused, Tab traverses; use the
toolbar's Rear toggle to flip the rack.) The same name law covers every
window the product opens — the Workbench, the studios, the explorers,
the Welcome, IRC, the Tests window: every button they paint carries an
accessible name, and a window added without one fails the build. The
law reaches the rest of the input family too — every text
area, text field, combo, spinner, table, list and tree in the product
speaks its own name (taken from the label beside it), three build gates
holding it.

The whole IDE works the same way. A screen reader can navigate into
every window: each window is a tab it can select, holding that window's
content. Before this, the window system's tab containers exposed nothing,
so the main window read as its toolbar and status line. Every toolbar
button is a **Tab** stop. Every list, tree and table row is read as the
words it paints; a Task Board card was an empty field until a build gate
started checking renderers. A double-click always has a key: **Enter** peeks a table in DB
Studio, joins a channel from the IRC list, reloads a history entry, adds
the selected resource from the Infra palette. Menus open from the
keyboard (**Shift+F10** or the menu key) wherever the mouse opens them,
including the git chip's Pull Requests and Draft Commit Message (also
under the **Team** menu). On the rack, Enter on a shelf card mounts it,
Delete unracks the focused device, and the device menu carries **Patch
Cable…**, **Unplug Cable…**, **Move Up** and **Move Down**, each doing
exactly what the drag does. An editable LCD opens with Enter. On the
Infra Designer canvas the arrow keys select resources, Enter opens their
properties, **W** wires the selection to a resource it can serve, and
Shift with the arrows moves a node. A screen reader hears the selected
resource and what it is wired to.

![Keyboard focus on the rack: a focus ring on DYNAMO's GO button after tabbing from the RUNNER knob](images/a11y-knob-focus.png)

### Git, on the status line

Aim at any project inside a git repository and the status line grows a
**⎇ branch chip** — `⎇ main ±3` means you're on `main` with three changed
files. The branch is read from `.git/HEAD` directly, with no git process;
the count comes from `git status`, on aim, on click, and every 30 seconds
while visible. Git runs the programs a repository's own configuration
names, so in a repository whose folder you have not trusted the chip
shows the branch alone, its tooltip says why, and the first row of its
menu is **Trust Workspace…** (greyed, with the reason, where there is
nothing to ask about: see the safety nets). Line blame waits
the same way. Opening such
a repository says so once in a notification, and clicking the
notification asks the trust question; say yes there, at the Run button
or in the chip's menu, and the count appears without another click.
`↑2 ↓1` after it are the commits your branch has that its upstream has
not (to push) and the other way round (to pull), shown only when not
zero and only for a branch with an upstream.
Its menu starts with **Switch Branch…**, **Commit…**, **Pull…** and
**Push…**, the git module's own dialogs.

A commit made there runs the repository's own git hooks: `pre-commit`,
`commit-msg` and `post-commit`. In a folder you have not trusted, the
commit window therefore opens with the Workspace Trust question in front of
it, which names the hook files, or the folder the git setting
`core.hooksPath` names. **Keep Safe** closes both and commits nothing.
**Trust Workspace** leaves the commit window open to go on with, and is the
same yes the rack asks for. A repository without hooks, or one you trust, is
not asked about. The question comes from every way to that window: the
chip, the **Team** menu, a file's context menu, and **Commit** in the Show
Changes and Diff windows.
Your home folder and `~/NMOX` are never trusted as a whole. In a repository
kept there, and wherever it cannot be found out in time whether the folder is
trusted, the question is about this one commit instead. **Allow Once** leaves
the commit window open and remembers nothing, so the next commit asks again.
A merge, a revert, a cherry-pick, a rebase, a pull and a push run hooks too.
They ask when the first hook is about to run, once for each command, and name
the hooks. After **Keep Safe** a merge or a revert waits with its changes
staged, and a commit finishes it; a push sends nothing. A cherry-pick and a
rebase have made their commit by then: it stands, and its `post-commit` hook
does not run. A rebase that you continue after a conflict stays open instead,
and continuing it again finishes it.

A repository's settings can also name a program for a remote (`uploadpack`,
`receivepack`). Where the remote is a path on this computer, a fetch, a pull,
a push and the list of its branches start that program. They ask first in the
same way, and after **Keep Safe** the command stops before it reaches the
remote.

Git can also send files through filter programs that git's settings name,
the repository's or your own. Git LFS is one. Commands that write or compare
files run those: a checkout, a merge, a pull, a rebase, a cherry-pick, a
reset, a stash, a diff and the annotations. In a repository you have not
trusted they ask first as well, once for each command, and the question names
the programs, with the hooks where the command runs both. Your own filters are
asked about too, because a program like Git LFS starts what the repository's
settings name. **Trust Folder** ends the questions for that folder.

After **Keep Safe** the command goes on without the filters: files are read and
written as they are stored, and git may then take some of them for changed. The
status line says so. A stash is the exception. It would keep your files in the
wrong form, so nothing is stashed and they stay as they are. Opening the folder
runs no filter, and neither does deleting, renaming or making a file there.

![The platform's Show History window opened from the git chip, with the branch and dirty count in the status line](images/git-history.png)

Click the chip and the git verbs are right there: **Show Changes** and
**Diff Project** against the aimed project, blame (**Annotate**) on the
file open in the editor — or the file selected in Project Studio's tree —
**History** (the full search-and-diff history browser: message/author/date
filters, per-commit diffs), and **Refresh**. The **Team** menu carries the
same suite plus branch operations and shelving, fully enabled the moment a
project is aimed — aiming opens the project for the whole platform (it
shows up in the Projects and Files windows too), so every project-sensitive
verb has real context without selecting anything first. In-editor change
stripes appear in the gutter as you edit a tracked file.

Beside the chip, a quieter note answers the question you ask most often:
who wrote the line the caret is on. `Ada Lovelace, 3 days ago · Fix the
parser` follows the caret as you move it, in your own language, and its
tooltip names the commit and the date. Click it for **Show Annotations**
(the whole file's, the same **Annotate** the chip offers), **Open Commit on
GitHub** (the commit's own page, when origin is a GitHub remote) or **Copy
Commit ID**; on a line not committed yet the click goes straight to the
annotations. It asks git once per
saved version of the file, never at startup and never for a file outside a
repository, and it says nothing for a file git does not track. A line you
changed but have not committed reads **Not committed yet**. While the file
has unsaved changes the note reads **Line blame: unsaved changes** instead
of a name, because git reads the file as saved and line 40 on screen need
not be line 40 on disk; save and the name comes back. **View ▸ Line Blame**
turns the note off and on.

### Task Board (⌥⌘1)

![The Task Board: three columns, a clocked card, and the live ticker in the header](images/task-board.png)

A per-project kanban. Columns of cards, dragged **or keyed** between
them — with a card selected, **⌘←/⌘→** moves it a column over and
**⌘↑/⌘↓** reorders it, and the moved card keeps focus so the gesture
repeats without the mouse. **Enter** edits a card, **Delete** removes it
(after asking, with No as the default), **N** starts a new one in that
column. Each column's header menu renames it, sets an **advisory WIP
limit** (the header turns red past the limit — it never blocks a move),
shuffles it left/right, or deletes it with its cards after a confirm.
Card titles match in ⌘I, with the column riding along.

The board persists to `.nmoxtasks.json` beside the project — commit it
and the team shares one board; ignore it and it stays personal. Edits
made outside the IDE (a pull, a teammate's push, a text editor) win over
a stale gesture: the board reloads instead of overwriting them, and the
status line says so. The same holds for a dialog that is open while the
board changes or another project is opened: its answer changes nothing, and
the status line says why. Because a checked-in board arrives with clones,
card text always renders as plain characters — an `<html>`-shaped title
is just its letters, never markup.

**The Overview toggle** swaps the column strip for a dashboard read of
the same board: cards on the board, **WIP now** (the middle columns —
never To Do, never Done), done today and done this week, a per-column
WIP register with red-when-over verdicts, a 14-day **flow strip** of
cards finished per day, and the oldest unfinished cards with their
ages. Finishing a card — moving it into the board's last column —
stamps the moment; dragging it back out un-finishes it and the history
forgets it. Old boards just start with an empty flow strip until the
first card lands in Done.

Cards can carry more than a title: **Set Label…** tags a card with an
epic (the overview derives a color-dot legend from the labels in use),
and **Mark Blocked…** records who owns the blocker and what unblocks
it — the card wears ⛔ on the board, and the overview's **blocker
register** lists every stuck card with its owner, days stuck, and
unblock action. Finishing a blocked card clears it from the register.
The overview also keeps board-level **retro notes** (Edit Retro…),
saved with the board so a checked-in retro is the team's.

**The time clock:** right-click a card → **Clock In** to start
tracking (⏱ appears on the card and the header shows the running
elapsed); **Clock Out** stops it. Only one clock runs at a time —
clocking in elsewhere closes the running session. The overview's
**TIME** section is the report: clocked today and last-7-days totals,
then per-card rows, most-today first. Sessions live in
`.nmoxtasks.json`, so a running clock survives a restart. Because that
file is often checked in, a merge can leave session lists no gesture
could have made — stray open sessions are healed on load: each closes
at its own start (no invented time), and if a merge left two cards
"running", the one clocked in latest keeps the clock.

The board also follows the file both ways: edit `.nmoxtasks.json` by
hand, pull a teammate's changes, or check out another branch, and the
visible board updates within about a second and a half. And ⌘I reaches
the board's new dimensions — search an epic label to list its cards,
or type `blocked` to surface everything in the blocker register.

**The Standup button** turns all of that into words: yesterday and
today from your done stamps and tracked time, blockers from the
register, and the last day's git commits — assembled as markdown with
one Copy to Clipboard button. Empty sections are omitted, so the
report only says what actually happened.

![One click turns the board into the daily report](images/standup.png)

**Sprints** give the ceremonies a home: **Sprint… ▸ Start
Sprint…** names a window (start/end dates — backwards windows and
non-dates are refused out loud), the Board Overview grows a burndown
reconstructed from your cards' own done stamps (the dim line is the
ideal; the phosphor line is what actually happened — the future stays
unplotted), and **Sprint Report…** turns the sprint into markdown:
done, open-at-close, still-blocked, clocked time, retro notes, and a
velocity line once sprints have been archived. **Close Sprint…**
archives the window, done count, and retro for velocity — cards stay
exactly where they are, and a mangled sprint window in a merged
`.nmoxtasks.json` heals to "no sprint" rather than poisoning the
ceremonies.

![A sprint on the Board Overview — the burndown over the ideal line](images/sprint-overview.png)

### Block Studio (⌥⌘5)

A Scratch-like composer for real Web Components. Drag pieces from the
palette — elements, text, state, props, slots, timers, event handlers,
actions — and they snap together only where the interlock rules allow;
the real, runnable custom-element code appears beside the canvas as you
build, and clicking any piece highlights exactly the lines it produced.
The whole canvas works without a mouse too: arrows traverse and re-order
pieces, **Enter** offers exactly the legal pieces for the selection,
**F2** edits parameters, and every piece announces itself to screen
readers.

A workspace holds **any number of components** — the toolbar switcher
jumps between them, **+** adds one, **−** removes one (your saved file
under `src/components/` is never touched). While a project's workspace is
still being read, nothing is saved, and the status line says so. **Save Component** writes
`src/components/<tag>.js` — and refuses to overwrite any file Block
Studio didn't generate. **Open Component…** goes the other way: a
generated file (even one you hand-edited within its shapes) parses back
into blocks, replacing the same-tag component or joining the workspace
as a new one. **Preview** serves the current component live on
localhost (it shows up in ⌘I and the ⇄ serving chip like any dev
server) — and it serves the *whole workspace*: every other valid
component's module rides along, so a component that nests a sibling's
tag (an Element piece whose tag is, say, `my-badge`) renders it live
instead of an inert unknown element. ⌘Z undoes any structural edit. The block trees persist in
`.nmoxblocks.json` beside your project — commit it and a teammate gets
your canvas.

### API Studio (⌥⌘8)

![API Studio](images/tabs/api-studio.png)
![A live 200, and the Standards tab grading the response's security headers: B](images/api-studio.png)

**Copy TS types** sits beside Copy curl and Copy fetch on the request
bar: the JSON response on screen becomes TypeScript interfaces on the
clipboard — nested objects as interfaces (dependency-first), array
elements merged with optional keys, a null beside a non-null sibling
kept honest as `| null`, and empty arrays as `unknown[]` rather than a
guess. A non-JSON response refuses on the status line.

A Postman-style client that lives with your project. Build requests
(params, headers, body, auth), organize them in collections, and define
`{{variables}}` per environment. Every response is graded on its security
headers — an A–F chip tells you at a glance whether your API sends HSTS,
CSP, and friends. Write assertions per request: they run each time you
send it. Everything persists to `.nmoxapi.json` in your project —
commit it, and your teammate has your workspace. When a dev server starts
in the rack, API Studio offers to set `{{baseUrl}}` for you.

**Run Collection** sends every request of a collection, one after the
other, in the order you see. Select the collection, or one of its
requests, and press the button under the tree or choose it from the
context menu. The **Run** tab beside the response gets a row for each,
with the status, the time and the checks that did not hold; Enter or a
double-click on a row goes to its request. A request passes when all of
its assertions hold. If it has none, it passes on a 2xx or a 3xx, except
for a redirect that was not followed. The environment is taken as it is
when you start, and editing it changes nothing about a run under way.
Each request is sent the way **Send** sends it, with the same questions
about secrets: if you answer **Don't Send**, the run stops there. The
Send button reads **Cancel** meanwhile and ends the whole run, and so
does closing the tab or going to another project. A run sends requests
that change things too, a DELETE included. Each request leaves a line in
**History**, which keeps the last fifty.

**Log in once.** What a server gives one request, the next can send back,
in two ways. Both are held in memory only, for the project the window
shows, and end when you open another project or quit. The **Session** tab
beside **History** lists them by name and host, without their values;
**Delete** takes one away, and the context menu clears them all.

- **Cookies** work as in a browser: each goes back to the host, path and
  subdomains it was set for, and the status line says how many were sent.
  A login that answers with a redirect arrives logged in. A cookie that
  came over `https` is not sent over plain `http`, except to this machine.
  A request with a `Cookie` header of its own sends that instead, and
  **Keep and send cookies** switches all of it off.
- **The Keep tab** of a request takes a value out of its answer, for later
  requests to use as `{{name}}`: a path into a JSON body, such as
  `data.token` or `items.0.id`, or the name of a header. Put
  `{{token}}` in the Auth tab of the others, and Run Collection logs in
  first and uses what it got. Each row reports on the **Tests** tab, and
  one that finds nothing fails there. An answer of 400 or more keeps
  nothing. Values belong to the environment they were kept in, and stand
  before a plain variable of the same name; a secret variable is never
  replaced. A request that needs one nobody has kept yet is not sent, and
  the status line names the request that gives it.

![A collection of six requests run in one go: the Keep tab takes a token out of the login, five requests passed, and the sixth failed because its status was 404](images/api-run.png)

A kept value is something a server wrote, so where it may go has limits.
It goes back to the scheme, host and port that gave it without a
question. Anywhere else API Studio asks first and names both, the request
that was answered and where in its answer the value was, with **Don't
Send** as the default. A yes is for exactly that, until the project
closes. It cannot stand in the host of a URL or in
the name of a header, and a request that carries one does not follow a
redirect to another site. A `.nmoxapi.json` with a Keep row in it opens
read-only in releases before 3.20.0.

**Signing in with OAuth 2.** Some servers give a token only to somebody
who signs in, or to an app that shows its own ID and secret. Select a
request that needs such a token and press **Use an OAuth 2 Sign-In** on
its **Auth** tab. If the collection has a sign-in already, the request
sends the token that sign-in keeps. If not, one is added to the top of the
collection with its **Body** tab on **OAuth 2**, for you to fill in:

- the address beside **Send** is the one that gives the token;
- **Token for** says who signs in: a person, in the browser, or the app
  itself, with nobody there;
- **Sign-in page**, **Client ID** and **Scope** come from the server's
  documentation;
- **Client secret** is one of the environment's secret variables, chosen
  by name, so the secret itself is in your keychain and never in the file.
  Many servers want none when a person signs in.

Send it. For a person, API Studio first asks: it names the sign-in page
and the address that would get the code, because whoever wrote the request
chose both. **Don't Send** is the default. Then the browser opens, you sign
in there, and it brings the answer back to this machine. **Cancel** ends
the wait, and so do five minutes without an answer, closing the tab and
opening another project. The token goes to the
**Keep** tab's `{{access_token}}` like any other kept value: in memory, for
this project, until you close it. Run Collection signs in first and uses
what it got. A sign-in you said yes to is not asked about again until you
open another project, as long as nothing in it changes.

Some servers want to be told beforehand where the browser brings the
answer. Tell them `http://127.0.0.1/callback`, or write the address they
have into **Answer address**, such as `http://localhost:8400/callback`; it
has to be on this machine. Both pages must be `https`, except on this
machine, and neither address may have a secret or a kept value in it,
because the question has to show both as they are. When a token runs out, send the sign-in again: it is not renewed
by itself. A `.nmoxapi.json` with a sign-in in it opens read-only in
releases before 3.22.0.

**Sending a form, and files.** On the **Body** tab, switch **Text** to
**Form** and the body becomes rows, each a piece of text or a file: this
is `multipart/form-data`, what a web page sends when it has an upload.
**Choose File…** fills in the path, written from the project's folder,
or from `~` for a file elsewhere in your home folder, so the request
means the same on a teammate's machine. The text you had stays behind
the switch. `{{variables}}` work in names and in text, never in a path.
Files are read as they are sent, so a large one does not have to fit in
memory.

Switch to **File** and the body is one file and nothing round it. That is
how a picture goes to S3-style storage with a signed URL, and what Postman
calls *binary*. The file goes as it is: a `{{variable}}` written inside it
is not filled in. Its name decides the `Content-Type`, unless the Headers
tab has one. Like the other bodies, it goes with POST, PUT and PATCH; with
any other method, Send refuses and says why. A text or a form is left out
with any other method, and a line above the tabs says so before you send.

A path in a request is text somebody else may have written, so **no file
leaves this machine without a yes from you**. The first time a request
would send a file to a host, API Studio asks, and names the host, and
the file by where it really is, with links followed. **Don't Send** is
the default. A yes covers that file at that scheme, host and port, in
this project folder on this machine, and is not asked about again,
whatever the file holds by then. A file that is missing stops the
request before anything is asked, and so does a path on another computer
(`\\server\share`), because only looking at it signs in there with your
account. If the server sends the request on to another address, the file
does not follow, not even from `http` to `https`: put the new address in
the request and send it again. A `.nmoxapi.json` with a form in it opens
read-only in releases before 3.19.0, and one with a whole-file body in
releases before 3.21.0.

Forms come in from `curl -F`, Postman, Insomnia, HAR and `.http` files,
and go out through **Copy curl**, **Copy fetch** and the `.http` export.
A whole file comes in from `curl --data-binary @file`, `-d @file` and
`-T file`, from Postman, Insomnia and `.http`, and goes out the same way.
An OpenAPI operation that takes a picture or a PDF arrives switched to
**File**, and waits for you to choose one.
A browser's recording has the name of a file and not where it was, so
that row waits for **Choose File…**, and the import report says so.

The **Import…** menu reads everything you already have: a pasted curl
command (devtools' "Copy as cURL" — an `Authorization: Bearer/Basic`
header is lifted into the Auth field so the secret lands in your OS
keychain, never the committable workspace file), `.http`/`.rest`
request files (the REST Client dialect — its `{{variables}}` are API
Studio's own syntax, so they import verbatim), OpenAPI 3 JSON or YAML
documents (one request per operation, path templates becoming
`{{variables}}`), **Postman Collections v2.x** (folders keep identity
as "Folder / Request" names, `{{variables}}` verbatim, bearer/basic
auth — request-level, inherited, or typed as an `Authorization`
header — goes keychain-side, OAuth 2 becomes a request that signs in,
and Postman's stock test snippets become
rows on the Tests tab), and **HAR
captures** from the browser's Network tab (only XHR/fetch traffic
imports, session cookies and opaque captured Authorization values are
dropped and counted — recorded credentials never land in a file).
**Copy curl** puts the exact command Send would run on your
clipboard (a secret variable stays `{{name}}`, and the status line says
so), and **Export collection to .http…** writes the whole
collection for any editor or CI runner — with auth deliberately left
in the keychain and a per-request comment saying what to re-add.
Imports refuse what they can't represent (Swagger 2, Postman v1, an auth
type that is not one of the above, any Postman script beyond
the stock checks and plain kept values) instead of importing it wrong, and whatever did not
cross whole is listed in an import report that stays open until you
close it. **Environments…**, beside the environment
selector, adds, renames and deletes environments. See the [migration
tutorial](tutorials/migrating-from-postman.md) for the full walk.

**A variable can be a secret.** **Variables…** is a table, a row per
variable: tick **Secret** on a row and its value moves to your OS
keychain. `.nmoxapi.json` records the name only, so a teammate who
pulls the file gets the name and sets their own value: until then the
row reads *Not set on this machine*. The value is
shown masked until you tick **Show secret values**. `{{name}}` is filled
in from the keychain when you press **Send**, for what the request
really sends: a row that is switched off, or a body a GET leaves out,
asks the keychain nothing. A secret with no value on this machine stops
the send and names what is missing, rather than sending an empty string,
and so does one with a line break in it, which a header cannot carry. Copy curl, Copy fetch, the `.http` export and
History keep `{{name}}` as written. An imported variable whose name
looks like a credential (`api_key`, `authToken`, `DB_PASS`,
`session_id`), or that Postman marks *secret*, is stored as a secret and
the import report lists it, and so is a Postman API key; a secret you
already have is never overwritten by an import, and one that arrives
with no value starts empty here whatever the keychain held under that
name. Unticking **Secret** asks first, because the value goes back into
a file you may commit. A workspace from an earlier version is not
changed when it opens: API Studio says once which plain variables look
like credentials, and you decide. The keychain entry belongs to this
project folder on this machine, so a second checkout of the same
repository asks for the value again; and a workspace that has a secret
variable opens read-only in releases before this one.

**A secret goes only where you agreed to.** `.nmoxapi.json` is a
shared file, so a request can arrive in an import or a teammate's commit
and name a secret you already hold. The first time a request would send
a secret to a host, API Studio stops and asks, naming the secret, the
host, the hosts it has been sent to before, and where the request puts
it: as a credential (a header or the Auth tab), in the URL, where
servers and proxies usually log it, or in the body. A yes covers that
secret, at that host, in the places named; a later request that moves
the same secret from a header into the URL is asked about again. A host
here is the scheme, the name and the port together
(`https://api.example.com:443`), read from the URL after its plain
variables are filled in, whatever the path: a yes to `https` is not a
yes to plain `http` on the same name, and plain `http` to anything but
this machine adds a line saying the secret would travel unencrypted.
**Don't Send** is the default, changes nothing, and is not remembered.
A yes belongs to the value you agreed about: give the variable a
different value, and it is asked about once more at each host.
What is remembered belongs to the project folder on this machine. When
the requests in the folder's file are not the ones this machine knew
there, and a secret being asked about has been sent elsewhere before,
the question adds that another project may have taken the folder over.

Some requests are refused instead of asked about, before the keychain is
read: a secret variable in the scheme, the host or the port (where a
request goes is shown and remembered, so it cannot be secret), one in a
header's *name*, and a URL that is not `http` or `https`. A secret in the
URL box is used exactly as stored, like any variable; when its value has
a character a URL cannot carry, the request is not sent and the status
line says to percent-encode the value, or to move it to a row on the
**Params** tab, which encodes it for you.

**The Auth tab's token is asked about once per host, not once per
request.** A Bearer token or Basic password typed on the Auth tab is
kept in the keychain for this request in this project folder, and API
Studio notes where the request went when you typed it: that is the
token's home. The first time a saved token would go to a host, the
question is asked. A yes is remembered for that token at that host, and
for the folder: any other saved token whose home is the same host goes
there without a question, so a collection of thirty requests to one API
asks once. A token that was typed for one host, or has been sent there,
is asked about before it goes to another; that is what stops a commit
that re-aims a request. That question also says that your yes covers the
folder's other saved tokens that were typed for the first host, or have
been sent there: they may then go to the second one too. So switching
`{{base_url}}` from staging to production asks once, and switching back
asks nothing. Type a different token over the old one and it starts
again: nothing you agreed to for the old value is carried over. A
duplicated request keeps its token's home and where it has been.

**When the keychain gives nothing.** A locked keychain, or an access you
denied, leaves the Auth field empty, and a line under it says that this
request has a saved token and that the keychain did not give it. Unlock
the keychain or allow the access and press **Send** again, or type the
token again; until then the request is not sent. The saved token stays
where it is: it is deleted only when you empty the field yourself, or
delete the request. In the same way, a secret variable whose value the
keychain does not give cannot be renamed until it does.

A token saved by an earlier version was kept under the request's id
alone, and that id comes from the shared file, so it is not read until
you say yes. Until then the Auth field is empty and a line under it says
such a token will be used. A yes covers the folder's other tokens from
an earlier version too, the first time each is sent to that host. After
your yes the token is copied to this folder's own entry, and from then on
it follows the rule above; the older entry is left where it was, because another
checkout may still need it. A token you type goes to this folder's entry
and never over the older one.

A token that arrives *in the file* (a file from a very old release, or
somebody's edit) never replaces one this machine already holds: it is
dropped and a notice names the request. When nothing is held for that
request, the token is moved to the keychain and the notice says it came
from the file, not from you.

**Redirects follow one rule, for every request.** A redirect to the same
host (same scheme, name and port), or from `http` to `https` on the same
name, is followed, up to five in a row, and the status line says how
many. A redirect to another site carries nothing you added. It is
followed only when the request has no secret variable, no Auth-tab
token, no credential in its URL, no header except `Accept`,
`Accept-Language`, `Accept-Encoding`, `Content-Type`, `User-Agent`,
`Cache-Control` and `Pragma`, and no body that would go with it. A 301
or 302 turns a POST into a GET and leaves every other method as it was,
so a DELETE stays a DELETE; a 303 turns everything but a HEAD into a GET;
a 307 or 308 changes nothing. The body goes with a method that is kept. A
redirect from `https` to plain `http` is never followed. Where one is not
followed, the 3xx itself comes back and the status line says why, names
the header if it was one, and says where the server pointed, also when
that cannot be read as an address.

**Where secrets were sent is a small file outside the project.** It holds
names and hosts, never a value, and only a limited number of them. If it
cannot be written, a notice says so once: a host you agree to is then
remembered only while NMOX Studio is open, and a new value that replaces
a saved token or secret variable is not saved in the keychain, so that it
cannot inherit what you agreed to for the old one.

**An edit to a secret is keychain first, then the file,** and nothing
leaves the keychain until the file is written: if `.nmoxapi.json`
changed on disk or cannot be written, the status line says the edit was
not written and where each value is. The one exception is the first
secret of an environment: until the file is written nothing in it names
that environment's keychain entries, so a value set in an edit that was
not written is taken back out, and the notice says to set it again. A
workspace that is read-only here (a merge conflict in the file, a file
from a newer version) refuses a secret edit or an import that brings
secrets, in words, before anything is dropped. **Nothing but you deletes a
value.** A name that leaves the file (another branch, a teammate's
removal, a file that could not be read) keeps its keychain value, and
switching back finds it; a value goes when you remove the variable or
its environment, make it plain, or empty the Auth tab's field or delete
its request. Ticking **Secret** on a variable whose value was already in the file takes the value out of the
file, not out of its past: the notice says the old value stays in the
file's history if it was ever committed, and that the credential should
then be replaced at its provider.

**Explain… and a secret.** A server that echoes a secret back shows it
in the response, as any client would. What **Explain…** sends to the AI
service is another matter, and a server can send a secret back in a form
nothing can recognise. So when the request sent a secret, a secret
variable or the Auth tab's token, Explain by default sends no response
header values and no body: only the method, the URL as written with its
query values and any `user:password@` masked, the status, which of the usual response headers are
present, and how many others there were. **Include the Response…** is the
other choice, never the default: it shows the exact text that would be
sent. The request's secrets are taken out of it as written, in any
letter case, and in their percent-encoded, escaped, hex and base64
forms. That is a search for known forms, not a promise that the text is
clean: look for a secret that came back cut short, masked to its last
characters, reversed, split over two lines or encoded twice before you
send it. Only from that view can it be sent, and it is not offered when a
secret is shorter than eight characters or the response is not text.

And when a `.http` file from your repo is already open in the editor,
right-click it → **Open in API Studio** — it lands as a collection
directly, same import, no chooser.

The left panel is tabbed **Collections | History**: every send leaves
a history row (time, method, the authored `{{var}}` url, status,
duration — failed sends included, capped at 50). An answer that comes after
you opened another project is listed in the one it was sent from. Double-click
a row to
restore it as a request; the auth token deliberately doesn't ride
history, so re-enter it.

The keyboard speaks fluent REST client: **⌘Enter** (Ctrl+Enter on
Linux/Windows) sends from anywhere in the tab — and cancels while a
send is in flight. In the collections tree, right-click for
**Duplicate** (⌘D — the copy lands right after its source with working
auth, under its own keychain id), **Rename…** for collections and
requests alike, and **Delete** (also the Delete key; deleting a
non-empty collection asks first, with No as the default).

When a response is wrong and you don't know why, **Explain with
KVASIR…** sends a redacted picture of it — method, URL with query
values and any user name and password masked, status, headers with credential headers dropped and
counted, capped body — to the same AI that explains rack failures,
after a consent dialog that quotes exactly that list (a request that
sent a secret or a saved token sends less by default: see above). It opens as a
conversation, so you can ask follow-ups. Switching projects clears the
armed response first: Explain can never disclose another project's
traffic.

### DB Studio (⌥⌘7)

![A SQLite connection, one statement, eight rows, and one edited price waiting for Apply](images/db-grid.png)
![A SQLite connection, a query, 8 rows, and the line under the grid giving the reason this one is read-only](images/db-studio.png)

Connect to SQLite, PostgreSQL, MySQL, MariaDB, MongoDB, or CouchDB —
drivers are bundled, nothing to install. Passwords go **only** to your OS
keychain, each for this one project folder and one server. A copy of the
project somewhere else, or the folder after you move it, asks for them
again. If the project's file names another server than the one you typed the
password for, after a `git pull` for example, you are asked before it is
sent there. A password saved before 3.24.8 is used after you say yes, once
for each project, and that question names the server too. **Use TLS** in the connection dialog encrypts the link to a
MySQL, MariaDB or CouchDB server: a cloud
database that requires TLS connects, a local one without it connects in
the clear as before, and a server that offers no TLS says so in plain
words when the box is ticked. CouchDB's certificate is checked before
anything is sent. For MySQL and MariaDB the driver is less strict. If nobody
vouches for the server's certificate, it sends your login first, your user
name and an answer worked out from your password, and keeps the connection
only if the server then proves that it knows the password. MariaDB 11.4 and
later can do that with the certificate it makes for itself. A server in the
middle does not get a connection, but it can try to guess a weak password
from that answer. The dialog says under the password what the
connection will do, and the tree says it in short behind the name. For
PostgreSQL there is nothing to choose: the driver uses TLS only if the
server offers it, does not check the certificate, and goes on in the clear
where the server offers none or refuses the encrypted login. MongoDB is
always in the clear. Three ways connections find you: add one manually, accept the
offer when your project's `.env` carries `DB_*`/`DATABASE_URL`, or accept
the offer when a database container is running in Docker. The console is
kind-aware (SQL kit for SQL engines, JSON commands for Mongo/Couch), runs
multiple statements with per-statement result grids, and keeps history
plus named saved queries. A query that ends after you opened another project
is in the history of the one it was run in. **Edit rows in the grid** — single-table,
primary-keyed results only (the grid tells you *why* when it's
read-only), and Apply shows you the exact UPDATE statements before
touching anything. EXPLAIN is a button. Export any grid to CSV or JSON.
The tree lists a connection's tables first and its views after. A kind
that is not a plain table says so in grey beside its name: a SQLite
full-text or R-Tree table is a *(virtual table)*, and on PostgreSQL a
partitioned table, a foreign table, a temporary table and a materialized
view are each listed as what they are. A view of any kind is read-only
in the grid. MariaDB lists a temporary table too. MySQL keeps its
temporary tables out of every list, so one is not in the tree, and a
query on it still gets a grid you can edit.
An edit is written to the table the rows came from. The server says
which one, by schema on PostgreSQL and by database on MySQL and MariaDB,
so two tables of one name are never confused; when the server does not
say, the grid is read-only and tells you so. A query that puts another
value under the name of one of the table's own columns (`SELECT owner_id
AS id …`, or PostgreSQL's `length(body)` beside a column called
`length`) is read-only too, and names the column: the grid could no
longer tell which value belongs to the table. A backslash you type is
stored as one backslash,
whichever way a MySQL or MariaDB session is set to read them.
**Apply changes exactly one row for each edited row, or it changes
nothing.** The statements you were shown run as one transaction. If one
of them fails, changes no row, or would change more than one row, all of
them are rolled back, the status line says which statement and how many
rows, and your edits stay in the grid. A statement changes no row when
the row was deleted or given another key since the grid loaded, when a
trigger or a rule on the table left it as it was, or when the key as the
grid shows it does not find the row (PostgreSQL row security that lets
you read a row and not change it, for one). The count
is of this table's rows: rows that a trigger or a rule changes elsewhere
are not counted. **Apply does not overwrite another person's edit.**
Before the first statement it reads the cells you edited again. If one of
them no longer holds what the grid showed, nothing runs, and the status
line names the column, the value the grid loaded and the value that is
there now. Your edits stay in the grid; note them, then run the query
again. On PostgreSQL, MySQL and MariaDB the rows are locked from that
reading until the end, so if another session holds one of them, Apply
waits for it, until the server's own limit or until you press **Cancel**.
SQLite locks the whole file and waits up to three seconds for another
program. Only the cells you edited are compared, as the grid shows them: a
change to another column of the same row is left as it is and stops
nothing. MySQL and MariaDB show a `FLOAT` with six digits and may hold
more. Where the row holds a number the grid did not show in full, nothing
runs either, and the status line gives the whole number; change it with an
`UPDATE` in the console. Before anything runs, every statement is read the way
the session reads it (backslashes and quotes included), and one that
does not read as a single UPDATE stops them all.
**What is stored is what you typed, or nothing is.** A database can store
something else and say nothing: `1.5` typed into an `INT` column is
stored as 2, `26` into a `YEAR` as 2026, `10` into a `TIME` as ten
seconds, and a trigger can change any value on its way in. Apply reads
each edited cell back after its statement, and all of them again when the
last statement has run, just before it commits, and compares them with
what you typed; if one differs, everything is rolled back and the message
says what the column would have held. The second reading is for a cell
that a later statement of the same Apply changed, through a trigger or an
`ON UPDATE CASCADE`. On PostgreSQL, constraints and triggers that are put
off to the commit are run before it, and one that refuses the change is
reported in the server's own words. The same value written another way is
not a difference (`1.50` for 1.5, `2026-1-2` for 2026-01-02), and a
`FLOAT` counts as right when it holds the nearest number it can. Text
typed into a MySQL or MariaDB `ENUM` or `SET` must be the column's own
labels, letter case included (for a `SET`, with commas between them);
anything else is refused before a statement runs, and the message lists
the labels. Some kinds of column are not compared, because one value has
many spellings there: JSON (MySQL keeps only the last of two equal keys
in an object), MariaDB's `uuid` and `inet6`, and PostgreSQL's `uuid`,
`inet`, `money`, `bit`, `bytea`, `oid`, `xml`, `tsvector`, ranges, arrays,
geometry, domains, and types an extension adds. For those Apply goes by the server's own errors
and by the warnings MySQL and MariaDB give when they change a value.
**Cancel** is lit for as long as there is something it can end: a Run or
an Apply, and on DB Studio's own SQL connections also a connect, a Test,
and the reading of a tree's tables or a table's columns. It is for the Run
or the Apply first; with neither under way it is for everything being
read. Pressed during an Apply, a statement waiting on another session's
lock included, it rolls the transaction back and nothing is changed.
Pressed during the commit itself it can be too late, and the Apply then
ends in Applied, which is what happened. Pressed during a Run, it stops
the statement that is running and the rest of the script is not run;
pressed while Run is still connecting, nothing is run at all. A connect is
let go of at once. For everything else the limit is ten seconds from the
moment you press it. If the server has not answered the Cancel by then, or
what it was asked has not ended, DB Studio gives the connection up (this
takes up to a second more), runs nothing more on it and says so. A
statement given up that way in the console can still take effect on the
server: look before you run it again. An Apply that ends this way says it
cannot tell whether anything was changed, because nobody was left to ask:
run the query again. Grids that DB Studio had not checked yet when you
pressed Cancel are read-only and say so; the rows are all there, and
running the query again makes them editable. **Disconnect** cancels what is
running first, with the same limit. Reading the tables of a connection that
is stuck holds up no other connection, but there is one Run or Apply at a
time: while one is stuck, **Run** waits until you cancel it.
A PostgreSQL server that takes longer than thirty seconds to let you in is
given up without a press.
Three things are outside that limit. A SQLite statement waiting for another program's
lock gives up at SQLite's own `busy_timeout` (three seconds unless you set
it). A connection of the Services window is shared with the rest of the
IDE, so DB Studio cancels a statement on it and never ends the connection:
if its server has gone silent, close it there. On MongoDB and CouchDB
Cancel stops a command and not the reading of a list.
Pointing DB Studio at another
project, or closing the window, while an Apply runs cancels it first and
waits a few seconds for its report before the connection is closed.
**A grid belongs to the connection it was read on.** Edit that
connection, disconnect it, remove it, point DB Studio at another project,
or lose the session to the server, and every grid read through it stops
taking edits and says that its connection was closed or changed. Run the
query again and the new grid can be edited. Nothing typed into a grid
from staging can reach the database the connection points at now, and a
temporary table that ended with its session is not mistaken for the real
table of the same name.
**A grid also ends with the next statement that could change what it
means.** `DROP`, `CREATE`, `ALTER`, `RENAME`, `USE`, `ATTACH`, `SET`,
`CALL` and the like can give a table's name to another table, or change
how a key reads, so once one has run on the connection, later in the
same script or on its own, the grids read before it are read-only and
ask you to run the query again. These leave a grid editable: `SELECT`
(without `INTO`), `SHOW`, `DESCRIBE`, `EXPLAIN`, `INSERT`, `UPDATE`,
`DELETE`, `REPLACE` and `BEGIN`, when they succeed. A statement that
failed or was cancelled ends the grids before it whatever it was, because
some take the whole transaction back with them (`INSERT OR ROLLBACK` on
SQLite), and so does any statement that ends an open transaction, `COMMIT`
and `ROLLBACK` first of all. So does a name or a text written
with PostgreSQL's `U&"…"` or `U&'…'` escapes, and so does a `SELECT` that
holds both a semicolon inside quotes and a comment, which DB Studio does
not try to tell from two statements. DB Studio cannot see what a function
called inside a `SELECT`, or a trigger, does: if yours changes tables or
settings, run the query again before you edit.
A grid knows its rows by their key and its table by its name. If a later
`UPDATE` in the same script gives a row's key to another row, an edit goes
to the row that has the key now; and if another connection renames the
table and puts a different one in its place, the edit goes to the one that
has the name now. Run the query again after either.
Apply runs only on a connection DB Studio opened itself. A connection
from the Services window is shared with that window and with the SQL
editor, and either of them can end or join a transaction between two of
Apply's statements, so a grid read through one is read-only and says so.
Add the same database as a connection in DB Studio to edit it there;
running queries and browsing the tree on the Services connection work as
before.
Apply does not join a transaction it did not start: if you typed `BEGIN`
in the console it runs nothing and asks you to commit or roll back
first, and if the session has autocommit off it asks for
`SET autocommit=1`. A transaction begun with `XA START` is ended with
`XA END`, and then `XA ROLLBACK` or `XA COMMIT … ONE PHASE`; after
`XA PREPARE`, with `XA ROLLBACK` or `XA COMMIT` alone. The message
says that on MySQL and MariaDB. Run the query again afterwards.
PostgreSQL reports the state with every reply, and
MySQL and MariaDB are asked themselves, with the driver as a second
opinion. When nobody can say whether a transaction is open, Apply runs
nothing and says that it could not tell: it will not commit or roll back
work it may not have started.
DB Studio writes its statements as UTF-8, and reads text the same way. A
MySQL or MariaDB session has four settings that decide this
(`character_set_client`, `character_set_connection`,
`collation_connection`, `character_set_results`), and all four must be
`utf8mb4`: under the older `utf8` an emoji is shown, and sent, as a plain
`?`, which could be another row's key. When one of them is something
else the grid is read-only, names the setting, and gives the statement
that puts it back (`SET NAMES utf8mb4`, then run the query again); Apply
asks once more before it runs anything. On PostgreSQL Apply holds
`client_encoding` to UTF8 the same way.
If a MySQL or
MariaDB session's `sql_mode` changed after the grid loaded without a
`SET` of yours (which ends the grid, as above), Apply runs
nothing and the next Apply shows the statements rewritten for the mode
the session is in now, so what you approve is always what runs.
A row is addressed by its key as the table stores it. A key the grid
shows as a byte count, or cut short because it is very long, is not that
value, so the row is read-only and its tooltip says why; when no row of
a result could be addressed the whole grid says so. A cell that shows a
byte count or a shortened text cannot be edited either.
Some keys are not their text, and two of them can read the same in a
grid. A table is read-only, with the column named, when any column of its
key is an approximate number (`FLOAT`, `REAL`, `DOUBLE`, PostgreSQL's
`real` and `double precision`), a MySQL or MariaDB `TIMESTAMP` (shown in
the session's time zone; `DATETIME` is fine), a MySQL or MariaDB `BIT`,
or a SQLite column declared with no type or as `BOOLEAN`, or one that
holds values of more than one kind, such as the number 1 and the text
`1`. On PostgreSQL
names are matched exactly, capitals included; on any engine a table with
two columns whose names differ only by letter case is read-only, because
an edit could be written to the wrong one. A PostgreSQL table with a
rule that runs in place of an UPDATE is read-only too, and the grid
names the rule. So is a MySQL or MariaDB table on an engine without
transactions (MyISAM, for one): it cannot be locked while Apply compares,
and what was written there cannot be taken back. The grid says so, and an
`UPDATE` in the console still works.
The window says which of six things happened. Applied. Nothing changed,
with your edits kept. Preview again (the `sql_mode` case). Not run,
because the connection this grid was read on is gone. Not run, because
another statement ran after the grid was read. Or stopped
without knowing what changed: the database ran more than the one UPDATE,
the transaction was ended by something other than Apply, the database
stopped saying whether it was still open, a rollback failed, or the
table's engine is not one DB Studio knows to have transactions. That is
InnoDB; when the server does not say which engine a table has, or names
another one DB Studio has not proved, the preview warns that a failed
Apply may not be undone and that a value stored at the same moment may be
overwritten, and no message afterwards claims otherwise.
After any of the last three the grid takes no more edits until you
re-run the query. When the edited table was rolled back
and a trigger had also written a table without transactions, the message
says exactly that: your table is as it was, and the other table may have
kept what was written. When Apply cannot vouch for the state the
connection was left in, DB Studio closes it (the next query opens a new
one, without anything you had `SET` in the old session, and changes you had
not committed there are undone). In-grid editing
is for the SQL engines; a MongoDB or CouchDB grid is read-only.
A MongoDB query reads past the driver's first batch up to the row limit and
says when more remained, and **Cancel** stops the command on the server, so
the connection is ready for the next one.
NetBeans Database Explorer connections (Oracle, Derby, anything with a
JDBC driver) appear in the tree too and run in the same console; their
grids are read-only, for the reason above. NetBeans makes these
connections, from the address you gave the Services window, and the tree
says so behind each. What DB Studio checks for its own is not checked for
them: the TLS mode, and options hidden in the address, such as one that lets
the server ask for your files. The
PostgreSQL driver that explorer offers (**Window ▸ Services ▸ Databases ▸
Drivers**) is the one DB Studio bundles and keeps current, so a connection
made in either place uses the same driver.

A failed statement grows an **Explain…** button under its error
message: KVASIR gets the SQL you ran (including its literal values —
the consent line says so, because the error is usually *about* a
literal), the error message, and the engine kind. Never the
connection details, the password (it is in the keychain, out of reach by
construction), or any rows — a failed statement produced none.

### Contract Studio (⌥⌘6)

![Contract Studio](images/tabs/contract-studio.png)
![Contract Studio connected to a local chain, chain 31337: the escrow contract open in the artifact tree with its EIP-170 size usage, its constructor, functions and events listed under it, and the Deploy form beside it with an account from the chain](images/contract-studio.png)

*Want the full worked example? **[Making a Smart Contract](making-a-smart-contract.md)** builds a real escrow contract — code, tests, gas gate, and the live ANVIL loop.*

Beyond the EVM: the rack's **STELLAR** console builds and tests Soroban
contracts (the quickstart local net is a knob position), **ANCHOR** runs
a real Solana validator with a truthful SERVING gate, **Cairo** is a
full language here (`Scarb.toml` projects — editor, outline, LSP, and
every lane speak scarb), and the **Multi-Chain Bench** preset puts all
three chains on one MONITOR. Deploys and invokes that need identities
are SOLDER one-liners; every chain CLI keeps its own keys — the IDE
never sees them.

Web3 development with a hard safety rule: **the IDE never touches a
private key.** Sends go through your devnet's unlocked accounts only.
Build with Foundry or Hardhat and your compiled contracts appear in the
artifact tree (they re-scan automatically after a FORGE build). Start the
ANVIL device in the rack and the studio connects to the local chain by
itself. **Interact** calls any function from the ABI — decoded returns,
decoded reverts and custom errors, receipts for sends. A struct parameter
shows its fields in the label, `order ([to: address, amount: uint256])`, and
takes its values in order in square brackets: `["0x70997970…79C8", "250"]`
(an array of structs is a list of lists). A struct return reads back with
its field names. **Watch** streams
blocks and decodes event logs live: on a local chain such as ANVIL it
subscribes over WebSocket, and anywhere else, or if the socket drops, it
polls every 2 seconds and says so, without missing or repeating a block. **Oversight** shows the gas report,
EIP-170 size verdicts per contract, and your deployment address book
(persisted to `.nmoxweb3.json`; secret RPC URLs live in the keychain, each
for this one project folder, and never reach the file).

**Import ABI…** (toolbar) makes any deployed contract interactable
with no build at all — paste its ABI from a block explorer or a
teammate, attach by address, and it joins the tree beside your built
artifacts (Remove Imported… is the inverse). **Add Network…** offers
presets for Ethereum mainnet and Sepolia through keyless public
gateways — read-only engagement: calls and watches work immediately,
sends still need a devnet or your own wallet.

Token contracts get a face: an attached artifact that implements the
complete ERC-20 interface shows the **token strip** — name, symbol,
decimals, and total supply read live from the chain, amounts rendered
through the token's own decimals, plus a read-only **Balance of…**
lookup. ERC-721s get their own face — name/symbol on the strip and
an **Owner of…** lookup (ownerOf + tokenURI). On an ERC-20's
transfer/approve/transferFrom, the amount field accepts a human
"1.5" and converts through the token's own decimals — raw integers
pass through, and anything ambiguous is refused, never guessed. An
import that carries its address opens already attached. And **Inspect tx…**
on the Watch tab decodes any transaction hash against your artifacts'
ABIs: the named function with its arguments, decoded event logs, gas,
and **History…** beside it queries past events over a bounded block
range (refused past the cap, never clamped) with decoded rows and a
formula-safe CSV export; the connection chip shows the live gas
price.
and status — unknown selectors shown raw, never guessed.

### Infra Designer (⌥⌘9)

![Infra Designer](images/tabs/infra-designer.png)
![A stack taking shape — DNS, load balancer, a droplet and a volume; the toolbar prices the design live (≈ $28/mo) and stays honest about dry-run mode until you add API tokens](images/infra-designer.png)

Design cloud infrastructure like a Node-RED flow: drag nodes (droplets,
volumes, load balancers, DNS, workers) onto the canvas, wire them, and
see the estimated monthly cost before anything exists. Three providers:
DigitalOcean, Hetzner, Cloudflare — API tokens are stored in your OS
keychain. **Sync** pulls your live resources in; **Refresh** shows drift
between the canvas and reality; **Deploy** creates what's designed (with
cloud-init user data on nodes that take it); **Destroy stack** tears down
with the monthly cost of what you're destroying framed in the confirm
dialog. Right-click a deployed node to copy its ssh command. The design
persists to `.nmoxinfra.json`.

### Ops Hub (⌥⌘U)

![The Ops Hub — this machine, a real host (phoenix) and two simulated servers in the fan, a deploy read back as a service node, the inspector's facts, gauges, relationships and deploy tracker](images/ops-hub.png)

**⌥⌘U** or **Window ▸ Ops Hub** opens it. Where the Infra Designer is what you
want to exist, the Ops Hub is a picture of what does: a DevOps HUD with
this machine on the left and every server you can reach fanned out to
the right. **New Server…** asks DigitalOcean or Hetzner for a server
(the token the Infra Designer uses; **Token…** sets one from here),
prices it in the provider's own currency before you confirm, and the
host appears beside you and glides into place while the feed narrates
each step the Hub observes — accepted, provisioning, active, ssh
answering, cloud-init done. Select a host and press **mosh** or **ssh**
to open a session in the IDE's own Terminal; press **Deploy…** to build
the aimed project's Dockerfile on the host and run it (the dialog shows
the exact remote commands first, with Cancel as the default). Every
reachable host is probed every 15 s while the window shows — load,
memory, disk, the running containers — and each container becomes a
node whose links say how the Hub knows: solid for observed, dashed for inferred,
dotted for declared. **Add Host…** reaches a server you already have
over ssh; **Simulation** is a labeled pretend provider for seeing the
loop without a bill. The Hub keeps its own `known_hosts` under
`~/.nmox/ops/` and never writes yours. Tab into the HUD and use the
arrow keys, Enter and Escape to move without a mouse.

A deploy uploads the project without `node_modules`, `.git`, `.env`
files, links and build output, and without what the project's `.dockerignore`
names. What a `COPY` line in the Dockerfile takes from a build folder does go
along: with `COPY target/*.jar app.jar` the jar is sent and the rest of
`target` stays. A folder called `build`, `dist`, `out`, `target` or
`coverage` counts as build output, except under `src`. If yours holds source,
name it in the Dockerfile: `COPY . .` does not take it along. The ignore
file is applied only where the result is certain: a file with an
exception line (`!keep.me`), or with a `Dockerfile.dockerignore` beside
it, is not applied to the upload at all, and docker applies it on the
host as it always does. The deploy's log says
what stayed home and why.

Move around the picture as you do in the Infra Designer: the wheel
zooms about the pointer, a drag on empty space pans, and **Fit** (or
`0`) frames everything again; `+` and `-` zoom and Shift with an arrow
pans. Until you move it, the picture fits itself to the window.

A container the Hub found is a service node with doors of its own.
**Logs** follows its output (`docker logs -f`; Ctrl+C stops following,
the container keeps running) and **Shell** opens a shell inside it
(`docker exec`), each as a tab in the IDE's Terminal over the same ssh.
On a service that was deployed from here, **Roll back…** asks the host
which earlier images it still holds, shows you the two commands it
would run, and starts the image that ran before — nothing is uploaded
or built, the newer image stays on the host, and Enter answers No. It
says why when it cannot: the service was not deployed from here, the
host holds no earlier image, a deploy is already running.

A host that does not answer says why, in ssh's own words (`Permission
denied (publickey)`, `Connection refused`), on the feed and beside
**problem** in the inspector. Quick Search finds a host by its name,
address or status and a service by its name or its host's, once the Hub
has been opened in the session.

### IRC (⌥⌘3)

![A live Libera.Chat session — join, local echo, and /lastlog answering in place](images/irc-libera.png)

A real IRC client in a tab: networks and channels in a tree on the
left, a styled transcript (mIRC colors, `/me` actions, clickable links
that open in the in-app Browser), the channel's nick list on the right
(away users dimmed), and an input line with **Tab nick completion**
(repeat Tab to cycle), **Up/Down input history**, and **Ctrl+U** to
clear the line (the readline chord — Escape belongs to the window
system in a docked tab and never reaches the input). **Nothing connects
at boot** — the first connection is always your Connect button press.

**Connecting.** freenode ships as the default network (Libera.Chat and
OFTC as presets). Select a network in the tree and press **Connect**,
or `/connect host [port]` for an ad-hoc server. Right-click the tree
for **Add / Edit / Delete Network…** — the form takes host, port, TLS,
nick, SASL account, password, and autojoin channels. The password goes
**to your OS keychain**, never into the list of networks ([where that
is](#where-your-secrets-are-kept)); deleting a
network deletes its keychain entry with it.

**SASL and NickServ.** With a SASL account set, the client
authenticates in-registration (IRCv3 SASL PLAIN — what Libera.Chat
expects); a failure shows an honest transcript line and never retries
your password. Without one, the same keychain password identifies to
NickServ after connect. The client also negotiates `server-time`
(replayed history keeps its real timestamps), `echo-message`,
`multi-prefix`, `away-notify`, `account-notify`, and `message-tags`
when the server offers them.

**Mentions.** A message containing your nick (or any keyword you add to
the config) gets a highlighted background, a red badge count on the
channel's tree row, and — when the IRC tab is hidden — a desktop
notification that clicks through to the channel. **⌘F** opens a find
bar over the transcript (highlight-all, Enter cycles, ⌘F again
closes).

**Logging.** Conversations log to plain text under
`~/.nmox/irc-logs/<network>/<channel>/YYYY-MM-DD.log`, one file per
day. `/log off` and `/log on` toggle it (persisted); NickServ and
ChanServ traffic is **never** written to disk.

**Commands** (`/help` lists these in-app):

| Command | Does |
|---|---|
| `/connect [host [port]]` | connect the selected (or an ad-hoc) network |
| `/join #chan` · `/part [#chan]` | enter / leave a channel |
| `/msg nick text` · `/query nick` | private message / open a query tab |
| `/me action` · `/notice target text` | action line / NOTICE |
| `/nick newnick` · `/topic [text]` | change nick / show or set topic |
| `/whois nick` | a tidy card: user@host, server, channels, idle, account |
| `/list [pattern]` | channel browser — filter, sort, double-click to join |
| `/ignore [nick]` · `/unignore nick` | drop someone's messages silently (per network, persisted) |
| `/away [message]` | mark yourself away / back |
| `/log [on\|off]` | per-channel logging |
| `/ctcp nick VERSION\|PING` | CTCP query |
| `/filter add name #chan\|* regex` | hide matching lines — your own custom filters (`del`/`enable`/`disable`/`list`) |
| `/lastlog text [count]` | the last matching scrollback lines, printed dim in place |
| `/raw LINE` · `/quit [message]` | raw protocol line / disconnect for good |

**Custom filters.** Beyond the smart join/part/quit filter, `/filter
add` takes a name, a scope (`#channel` or `*` for everywhere), and a
case-insensitive regex; matching chat lines and channel notices are
hidden with no signal at all — no unread bold, no mention, no query
tab — while the log on disk keeps every line. Filters persist across
restarts, and a filtered line is tested in its displayed form
(`<nick> body`) so a filter can target a nick, a phrase, or both.

Closing the tab does **not** disconnect — a chat client outlives its
window; reopen the tab and you're still in every channel. Only
Disconnect or `/quit` ends a session.

### The bundled website

**Help ▸ NMOX Studio Website (local)** (or the Welcome footer's
**Website ⇄** link) serves the product's own site — shipped inside the
install — on a free localhost port and opens it in the in-app Browser.
The ⇄ chip names the URL; any browser on your machine can visit it.
It is the dogfood made visible: the site's `a11y.css` and `i18n.js`
are the A11y and I18n Kits' own output (build-gated byte-for-byte),
and the fifteen language buttons — one per language the IDE itself
speaks — ride the kit's `setLocale`.
The same site is deployed publicly at
<https://nmox.github.io/NMOX-Studio/> — identical bytes, different host.

![The product serving its own story — the ⇄ chip on the bundled site](images/site-served.png)

### Browser (⌥⌘4)

The in-app browser is a real WebKit engine (JavaFX WebView, shipped in
the bundled runtime) with the chrome you expect — URL bar (a bare
`example.com` gets `https://`), back/forward, reload/stop, load
progress, zoom buttons — and **developer tools**: the
**DevTools** button in the toolbar opens a bottom pane with seven tabs.
![The Browser with nothing serving: "Nothing is serving yet", the door that starts one, and an empty address bar](images/tabs/browser-to-source.png)

A bare open lands on your project's live dev server when one is
running. When nothing is serving it shows a page of the product's own,
built in-process and fetching nothing from the network — it names what
is empty and the door that starts a server, in your own language. The rack's SCOPE device and every Open-in-Browser
action route here too.

Pages in complex scripts paint shaped: Arabic, Persian, Urdu (Nastaliq
included), Kurdish, Pashto, Sindhi, Uyghur, Syriac, Thaana and N'Ko join
their letters and read in their own order, with numbers in theirs; Hindi and
the other Indic scripts (Bengali, Gurmukhi, Gujarati, Oriya, Tamil, Telugu,
Kannada, Malayalam, Sinhala), Thai, Tibetan, Myanmar and Khmer set their
vowel signs and conjuncts in place; and accents written as separate
characters (as macOS writes file names) sit on their letters. JavaFX's
WebKit does none of this by itself. On macOS and Windows the Browser
switches on WebKit's own complex-text engine, so form fields, bold and
italic phrases, justified paragraphs and selections measure exactly. On
Linux, where that switch does not exist, the Browser shapes the text itself
and fits its width estimates to the fonts your distribution installed, so a
phrase full of conjuncts or set in Nastaliq can sit a few pixels off. Lao
is not shaped: JavaFX's own text drifts its vowels too. Hebrew, Armenian,
Georgian and Ethiopic render correctly on their own, niqqud included.

- **Console** — the page's `console.log/info/warn/error/debug` output
  (the originals still fire), plus `window.onerror` and unhandled
  promise rejections, level-colored with timestamps. The input line at
  the bottom is a REPL: type an expression, see the result (errors
  render red, never a dialog). Entries are bounded — 1000 rows, 8k
  chars each; when older rows are evicted an honest "N older entries
  dropped" line says so.

  A runtime error on a page served from **your**
  project also lands in the editor itself: a squiggle at the failing
  line and an Action Items row with click-to-navigate, cleared on the
  next reload — the console shows every error, the editor only ever
  carries your files. And **Explain error…** beside Clear asks KVASIR
  about the page's last located error, sending the message plus a few
  capped source lines around the failing line under its own consent
  that states literally what leaves.

  ![A page error landing in Action Items with the file and line](images/runtime-error-action-items.png)

  ![The consent names the literal disclosure; Keep Local is the default](images/explain-error-consent.png)

  ![KVASIR's answer to the actual mistake, follow-ups welcome](images/explain-error-answer.png)
- **DOM** — press Refresh for a tree of the live document (bounded:
  depth 30, 5000 nodes, an honest "…N more" row past a cap). Selecting
  a node outlines it in the page and shows its attributes plus a
  curated 15-property computed-style summary. The tab is
  **source-aware**:
  - **Pick element** arms a crosshair in the page — click any element
    and the tree selects it, outlined and detailed, with the click
    swallowed so the page doesn't navigate.
  - **Open Source** (or double-click a tree node) opens the HTML file
    that produced the element, at the line. It only trusts pages it
    can trace to your disk — `file://` pages and anything served by a
    rack serve device — and it refuses honestly otherwise: a remote
    page says "not served from a project here," and an element that
    only exists because a script created it says "likely
    script-generated" instead of jumping somewhere wrong.
  - **Edit Style…** applies a property/value tweak inline in the page
    instantly, then writes it into the source stylesheet — the rule
    chosen by asking the page which selectors matched (the cascade's
    own answer, last match wins), replaced in place or inserted with
    the block's own indentation. The refusals keep it safe: inline
    `<style>` rules, unserved stylesheets, a `.css` with a
    preprocessor sibling ("compiled output — edit the preprocessor
    source instead"), and files with unsaved editor changes all
    decline with the reason on the status bar while the preview stays
    visible. The walkthrough:
    [Browser to Source](tutorials/browser-to-source.md).
- **Motion** — DHTML, reborn as a keyframe timeline. Select
  an element in the DOM tab, then author a real CSS animation on a
  timeline strip: one row per property, a diamond per keyframe — drag
  a diamond to move its stop (it can never pass a neighbor),
  double-click a track to add a stop, double-click a diamond to edit
  its value, drag the ruler to scrub the live page to that exact
  moment (the paused-negative-delay trick — the element really sits
  there). Seven DHTML-classic presets load with one click: marquee,
  pulse, fly-in, bounce, shake, spin, rainbow. **Play** previews in
  the page through a single injected preview style tag;
  **Apply to Source** lands the `@keyframes` block and the
  `animation:` shorthand in the source stylesheet in one atomic write,
  through the same rule-matching and the same refusal ladder as Edit
  Style — and a same-named `@keyframes` block is replaced at its LAST
  occurrence, the one the cascade actually uses.
- **Network** — requests the page makes via `fetch` or
  `XMLHttpRequest` **after** the DevTools instrumentation injects (on
  page load): method, URL, status, duration, size when the response
  declares one. Requests from before the injection are not visible,
  and bodies are deliberately not captured (v1) — the row list is
  bounded at 500.
- **Storage** — a read-only (v1) table of localStorage,
  sessionStorage, and cookies, refreshed on demand, values capped at
  500 chars.
- **Vue** — the component tree of a running **Vue 2 or Vue 3** app:
  select a component to see its props and state and outline its root
  element in the page. No Vue on the page is an honest empty state;
  Angular has its own tab (below); React is not inspected.
- **Svelte** — source mapping for a running **Svelte** app served from
  a dev build (`vite dev`): dev mode stamps every rendered element
  with the `.svelte` file, line, and column that produced it, and the
  pane groups those by file — select a line to outline its element in
  the page. The honest limit, stated plainly: Svelte *compiles
  components away*, so no component instances, props, or state exist
  at runtime for any inspector to walk — file/line source mapping is
  everything dev mode offers, and a production build offers nothing at
  all (the pane says so instead of claiming "no Svelte").
- **Angular** — the component tree of a running **Angular dev build**:
  class names, instance state, and host directives, resolved through
  `window.ng.getComponent` (the debug API Angular exposes in dev
  builds); select a component to see its fields and outline its host
  element in the page. Both misses are honest: a **production build**
  stamps `ng-version` but strips `window.ng`, so the pane says
  "production build, no component tree" (the official Angular DevTools
  is limited the same way) — and a page with no Angular at all says
  that instead.

![The Motion pane playing the marquee preset — the banner caught mid-flight](images/motion-pane.png)

Everything the page hands the tools is treated as untrusted: strings
are capped, lists are bounded, and a hostile page can fill a ring
buffer but never the IDE's memory. A dev build on a plain JDK (no
JavaFX) shows an honest explanation in the tab and routes pages to
your system browser instead.

## 7. Docker

![The Docker Panel](images/tabs/docker-panel.png)

![Engine up, a postgres container running — status dot, ports, and the verb row: start, stop, logs, inspect](images/docker-panel.png)

The Docker tab is a control panel: engine status, containers, images,
volumes, networks — start, stop, logs, prune. The HARBOR rack device
gives you the same at a glance from the rack. The **Dockerize** tab
generates a production-grade `Dockerfile`, `.dockerignore`, and compose
file tuned to your project's toolchain (Node with your own package
manager, Bun, Deno, Go, Rust, Python, PHP-FPM+nginx). It reads what the
project holds: the Rust binary's name from `Cargo.toml`, the start
command from what a Python project depends on, the folder a static build
writes to. Where it cannot tell, the Dockerfile says so in a comment.
A project that already has its own compose file keeps it; Dockerize
writes `compose.nmox.yaml` beside it. Every recipe is built and run on a
CI runner each week.
And as noted above: run a Postgres/MySQL/Mongo container, and DB Studio
offers you a ready-made connection.

## 8. Wizards and kits

All under **File ▸ Add to Project**, all acting on the **aimed** project,
all **idempotent and never-clobbering** — re-running one updates what it
owns and leaves your edits alone; anything it won't overwrite lands as a
`.suggested` sibling.

- **Standards Kit** — `robots.txt`, `sitemap.xml`, web manifest, RFC 9116
  `security.txt`, `humans.txt`, generated from your answers.
- **PWA Kit** — full icon set forged from one source image (including
  maskable variants), a readable service worker (app-shell or
  network-first, your choice), an offline page, and the `index.html`
  wiring to tie it together.
- **A11y Kit** — accessibility as a starting point, not an audit
  afterthought: `a11y.css` (a visible `:focus-visible` ring, a
  `.visually-hidden` utility, skip-link styles, a
  `prefers-reduced-motion` block), `A11Y-NOTES.md` (the keyboard walk
  and the questions automation can't answer, pointing at the DevTools
  WCAG contrast check and the VITALS a11y gate), and idempotent
  `index.html` wiring — `lang`, a skip link, the stylesheet. A
  zoom-disabling viewport is warned about, never rewritten; problems
  the kit can't fix are reported, not touched.

  ![The A11y Kit's report — each outcome named](images/a11y-kit.png)
- **I18n Kit** — translatable from day one, the A11y Kit's sibling:
  `locales/en.json` + `locales/es.json` (one catalog per language,
  same keys), a dependency-free `i18n.js` that applies the catalog to
  `data-i18n` markup (an element's text, and through `data-i18n-alt`,
  `data-i18n-aria-label`, `data-i18n-title` and
  `data-i18n-placeholder` the words a picture or a control is heard
  by), keeps `<html lang>` truthful, and surfaces a
  missing key as itself (never a silent blank), `I18N-NOTES.md` (no
  concatenated fragments, `Intl` for dates and numbers, the RTL walk,
  pseudo-localization), and the idempotent script-tag wiring.

  ![The I18n Kit's report — five artifacts, each outcome named](images/i18n-kit.png)
- **Contract Kit (Web3)** — (new to contracts? read
  [the Beginner's Guide](smart-contracts-beginners-guide.md) first) — pick a chain (Solidity/Foundry, Soroban, Solana,
  CosmWasm, ink!, Cairo, Move, Bitcoin/Miniscript, Clarity on
  Stacks, Cardano/Aiken, or TON/Tact) and a contract name, and the kit scaffolds the live-proven
  starter: manifest, contract, native test, and a CONTRACT-NOTES.md
  naming the rack devices and one-time steps. Keys never touch the
  IDE. (Move projects that name AptosFramework in Move.toml drive
  every lane with `aptos move compile/test` instead of `sui move` —
  the dialect is sniffed, not dialed.)
- **Classic Kit** — extend any codebase with jQuery, MooTools, Prototype,
  Backbone+Underscore, or Knockout, either vendored (pinned versions,
  sha256 recorded in a NOTICE file) or as npm deps; plus webpack, grunt,
  gulp, or bower scaffolds.

## 9. Quick Search, status line, and staying oriented

The **⇄ serving** chip on the status line lists every live server (the IDE's Run, the serve devices, and any command that printed a local address); click it and pick one — it opens in the in-app Browser, or your system browser when the Browser tab cannot take it.

![Live Servers: ⌘I finds whatever is serving right now, and Enter opens it](images/live-servers-search.png)

**⌘I is the universal finder.** One box reaches: your projects (recent
and known), every rack device (jump straight to a device's controls),
**live servers** (anything currently serving — hit Enter to open it in
the browser), API Studio requests, DB connections and tables, contracts,
infra nodes, Task Board cards (the hit names the card's column),
**VS Code's command names** (*Format Document*, *Toggle Terminal*,
*Git: Commit*, *Open Settings* — each listed under *VS Code commands* beside the action that
does the same thing here, so its name here is the one you type next
time), and the aimed project's **npm scripts**: type `dev` or `test` and the hit
reads *Run script: dev — vite*; Enter runs it with the project's own
package manager (npm, yarn or pnpm), exactly as NPM Explorer's
double-click would — Workspace Trust asks first on a project you have
not trusted, the run joins the toolbar ■, and a dev server it prints
lights the ⇄ chip. In a monorepo the scripts are the ones NPM Explorer
shows. A repository that carries `.vscode/tasks.json` lists its tasks the
same way — *Run task: build — make all* — and Enter runs the task behind
the same trust question, in the Output window and under the toolbar ■; a
shell task runs in the shell VS Code would use (your `$SHELL`, a login
shell on macOS; PowerShell on Windows) or the one its `options.shell`
names; the tasks it `dependsOn` run first, `${file}` is the file in the
editor and an `${input:…}` question is asked before anything starts; a
task that needs a value only VS Code can supply says so on the status
line instead of running. A task's `problemMatcher` turns its output into
problems in Action Items and squiggles in the editor, and a task or
debug configuration that depends on a background watcher (`tsc -w`)
starts as soon as the watcher's matcher says a cycle has finished. A
file name, the selection or an answer in a shell task's command line is
quoted for that shell. The repository's `.vscode/launch.json` lists
its configurations beside them — *Debug: Launch Program —
${workspaceFolder}/server.js* — and Enter starts the breakpoint debugger
on that configuration after the same trust question. Both lists are in
the menus too: **Run ▸ Run Task…** and **Debug ▸ Start Debugging…**.

**Find in Projects (⇧⌘F) searches your code, not what the repository
ignores.** In a git repository it skips whatever the repository's own
`.gitignore` files (the root one and any nested ones) and
`.git/info/exclude` ignore, and `.git` itself — so a search for a
function name finds `src/`, not the copies in `node_modules` and `dist/`
that the templates' `.gitignore` lists. It never goes past what git
ignores: a folder your repository tracks is searched, whatever its name.
Outside a repository it also skips the build and package folders every
walk in the product skips (`node_modules`, `dist`, `build`, `out`,
`target`, `coverage`, `.next`, `.nuxt`, `.svelte-kit`, `.angular`,
`.venv`, `__pycache__`). The folders stay in the project tree; only the
search passes them by. To search them anyway, tick **Search in Generated
Sources** in the Find in Projects dialog (it is remembered until you
untick it); Replace in Projects offers no such box and never rewrites
what the repository ignores. Your global git excludes file is not read, so a path only it
ignores is still searched.

**The status line tells you what's alive:** a `⇄ serving N` chip appears
whenever dev servers are up — click it to see URLs and open one. Next to
it: the aimed project and toolchain. While anything the IDE checks has a
problem, a **✕ 2 ⚠ 1** count shows errors and warnings from every
language server and tool; click it to open Action Items.

**The Workbench tab** is home base: current project, open and recent
files, recent projects, and launchers for every tool surface. While
anything runs, a **RUNNING** section leads the page — every command the
product started for you (the ▶'s run, an NPM script, a test, an
install, an `ng generate`) with its address when it announced one and
since when it runs, plus every server a rack device is serving. Each
row has real **Open** and **Stop** buttons (keyboard and screen-reader
reachable), so one run can be stopped without taking the rest down;
a rack device's run appears here too, with the server its device
announced on the same row. Every row's title on the Workbench — open
files, recent files, projects, running commands — is a real button:
Tab reaches it, Enter opens it.
⌘I reaches the same runs: type "stop" or the run's own words and Enter
stops exactly that one. A run you stopped yourself reads *stopped*
wherever its outcome is reported — the wizard's install says "Install
stopped", a stopped test reads "Focused test stopped" — never a
failure.

**Emacs (and Eclipse, IntelliJ) keyboard shortcuts:** Tools ▸ Options ▸
Keymap (on macOS, NMOX Studio ▸ Settings… ▸ Keymap) switches the whole keymap profile — Emacs movement and kill/yank
chords in every editor, or the Eclipse/IDEA sets if those are your
muscle memory. Every NMOX shortcut (the ⌥⌘ window family, ⌘P Go to
File, Emmet's ⌥⌘E, the VS Code chords) is registered in all five
profiles, so switching keymaps never costs you the studio chords. One
exception is deliberate: in the Eclipse profile ⇧⌘E stays Eclipse's
own Switch to Editor, because a user who picked Eclipse expects it.

**The VS Code keymap profile:** choose **VS Code** under the same
Keymap ▸ Profile, or type *Use the VS Code Keymap* into Quick Search, and
VS Code's own chords win wherever this product has the action: F5
starts or continues debugging and ⌘P opens a file, while a chord with
nothing here to match, ⌘B for one, is left unbound. Every NMOX action
keeps a chord in that profile too.

## 10. The safety nets (things you don't have to do anything for)

- **A folder you have not trusted starts nothing.** Open a repository
  somebody else wrote and none of its code runs: no language server that
  executes the project, no git hook, no filter of git's, no task. That covers
  the folder's own saved rack too. A `.nmoxrack.json` that came with the clone mounts
  **at rest**: every switch that starts something by itself (TEMPO's
  clock, REFLEX armed to fire on save, TAIL following a log, a drop-in
  device's own toggle) is left off, and the status line says how many
  were. A notice says it as well, and clicking the notice asks the trust
  question; in a repository that is the git notice, and a folder that is
  not a repository gets one of its own. The
  file is not changed, and pressing a switch asks the trust question
  like any other run. So does every button on a device that starts a
  program, whether or not the device needs a project file: the git
  buttons, PREFLIGHT, a REPL's START and INSTALL, TUNNEL, BENCH, VITALS,
  a static server, and Build Image and Run Container in the Docker
  window. The question is about the folder the program will start in.
  **Check My Work** in a learning space asks the same way: the space can
  be somebody else's folder, and its checks run the programs in it.
  Answer **Keep Safe** and nothing is started. A device's read-out is
  short, so whatever stopped a start is also said in full on the status
  line, with what to do about it, once for each press: `Nothing was
  started in …: you chose Keep Safe. Start it again to be asked again.`
  The answer is remembered until you quit: a clock
  or a cable that would start the same thing again is refused the same
  way without asking, and your own press asks again. MAESTRO's **RUN
  SEQUENCE** is one press on everything it is wired to: it asks once,
  and Keep Safe refuses the whole run in one sentence.
- **Its cables carry nothing either.** The cables of a rack are a
  project file's, and so is the address a PING at the end of one sends
  to. Until the folder is trusted no signal travels down any cable of
  its rack: not a clock's tick, not the FAIL of a run you refused. The
  status line says so once. A button you press yourself still works on
  the device you pressed (you can see the address PING, SCOPE and BEACON
  will use on their faceplates); what that device then says goes
  nowhere. Trust the folder and the cables wake.
- **Two folders are never trusted as a whole: your home folder and the
  default workspace `~/NMOX`.** A yes there would cover every project
  inside, so nobody is asked and a project's tools are not started in
  either folder itself: a device says `NOTHING IS STARTED IN THIS FOLDER
  — OPEN A PROJECT: FILE ▸ NEW PROJECT… OR FILE ▸ OPEN FOLDER…`, and so
  does the Docker window. (HELM, which runs `ssh` and takes nothing from
  the folder, is the one device that starts there.) PREFLIGHT asks about
  the project folder one level down whose checks it would run. A folder
  inside either is asked about like any other. If an earlier version
  stored a yes for your home folder it is no longer used, and a notice
  says so once.
- **A rack kept in one of those two folders opens the way you saved it.**
  The IDE notes what it wrote when you press **Save Patch**. If the file
  is still that, its switches come on and its cables carry. If something
  else changed it, or an earlier version saved it, it opens with
  everything switched off and a notice says why; switch on what you want
  and press **Save Patch**. **Load Patch** on that same file mounts it as
  it was saved, and the status line says to press Save Patch if its
  cables carry nothing yet.
- **One file you open by hand.** Debug File, Debug in Browser, Run
  Focused Test and Format with Prettier start at your own press on one
  file. When that file lies directly in your home folder or directly in
  `~/NMOX`, nothing is asked: it is your own folder and your own press,
  and the tool reads what else lies there, as it would from a terminal.
  A file in any folder below is asked about as part of that folder.
- **Saving formats only with settings you have trusted.** Prettier's
  settings can name a plugin, and a plugin is a program. So on save
  Prettier runs only when you have trusted the project and every folder
  it could take settings from, your own global Prettier included.
  Prettier looks upward, past the project, until it finds a settings
  file or a `package.json` with a `prettier` key, so a project with none
  of its own can meet one in a folder above it. Your home folder itself
  counts as yours: `~/.prettierrc` works. When the settings load code (a
  plugin, a shared configuration, a settings file that is a script), the
  folders above the project where Node would look for that code must be
  trusted too. A version manager's file above the project, such as
  `.tool-versions` or `mise.toml`, holds it as well, because it chooses
  the program that runs. Where one of those folders is not trusted, the file is
  saved as it is and the status line says so once for each folder.
  **Format with Prettier** on the right-click menu asks first and
  formats after a yes. For a folder above the project it asks about the
  files there, as below, and a yes to those is enough for a save too.
- **Git has a rule of its own.** Git runs the programs a repository's
  configuration names, and it decides for itself which repository a
  folder belongs to. So before the IDE runs git in an open folder, or
  any other project tool there, the folder must be one you trusted, and
  then git is asked one question, where the repository is, by a command
  that runs none of the repository's programs. If the folder is part of a larger
  repository (you opened `packages/app` of a clone), you are asked about
  the repository's top folder. If you opened a submodule, you are asked
  about the project it belongs to. If you opened a linked worktree, one
  question names both folders, yours and the main repository's, and one
  yes covers both. If a folder only points at a repository kept somewhere
  else, and that repository does not know the folder, nothing is started
  and the message names that place. A folder whose path has a colon, a
  semicolon or a line break in it cannot be limited this way, and the
  message says which name to change. If git is not installed, no question
  about git is asked and your other tools start. If your home folder is a repository (a
  dotfiles setup) and you open and trust `~/notes`, tools run there and
  your home repository is left alone: the git device says `THIS FOLDER
  HAS NO GIT REPOSITORY OF ITS OWN — THE ONE AROUND IT, AT …, IS NOT USED
  FROM HERE`.
- **Every program the IDE starts carries the same limits on git.** The
  tools you run start git too, so each one is started with git's
  `core.fsmonitor` program switched off and with git told not to look
  for a repository above the folder you trusted. Two things are outside
  this: a tool that switches that program on again in its own git
  command, and the platform's own **Team** menu and
  Terminal window, which are your own use of git.
- **Folders above a project you trusted are asked about by name.** Many
  tools look upward for settings and programs, past the folder you said
  yes to: `npx` runs a program from any `node_modules/.bin` above, Maven
  takes a `.mvn` folder and a parent `pom.xml`, Cargo a
  `.cargo/config.toml` that can name a program to run in place of the
  compiler. So before a tool starts in a trusted folder, the IDE looks at
  each folder above it for the files such tools take programs or
  code-loading settings from. If there are any, one question lists them,
  folder by folder. **Allow These** covers the files listed and nothing
  else: the folder is not trusted, nothing in it starts, and a new kind of
  file there, or a file in another folder, is asked about again. **Keep
  Safe** is the default and starts nothing. A device says it on its
  faceplate, and a language server that waits has a notice of its own.
  Your home folder, `~/NMOX` and everything above your home folder are not
  asked about, so a project made in `~/NMOX` gets no such question. If the
  project is outside your home folder, every folder up to the root of the
  disk is looked at, and if you opened it through a link, so are the
  folders above the link. Not asked, because they take nothing from above: git,
  ssh and the Docker window's builds.
- **You can see what you trusted, and take it back.** Options ▸ NMOX
  Studio ▸ **Trusted Folders** lists every folder you said yes to.
  **Withdraw Trust** takes the chosen ones off the list, **Remove Folders
  That No Longer Exist** clears out the ones you have deleted since (a
  folder on a disk that is not connected stays), and OK or Apply makes it
  so. From then on nothing starts there without asking you again. What the
  IDE had started there is stopped: a dev server, a run, a debugger, a
  language server that runs the project's code. The status line says how
  many programs that was, and says so if one would not end. A folder inside
  another trusted folder stays trusted, and the page tells you which one
  covers it. Not stopped, because the IDE no longer holds them: containers
  a compose file started (the Docker window lists those), a program that
  went into the background by itself, such as Gradle's daemon, and what you
  typed in the Terminal. The files above a project that you allowed are not
  listed; what you allowed is forgotten with the last trusted folder below
  them.
- **What that does not cover.** The IDE knows these files by name, from a
  list. A tool that takes a program from above through a file not on it,
  or a program that your project's own scripts or git hooks start and that
  looks somewhere else, is not held. A yes is about a file's name: if its
  contents change later, you are not asked again, as with a project you
  trusted. Commands you type in the Terminal window are your own.
- **Version read-outs wait too.** Devices that show "installed → latest"
  say **needs trust** where the version would be, because
  the tool they ask (`npm`, `mix`, `cargo`, `composer`) reads the
  folder's own configuration first. Trust the folder once and those
  checks wake up and the notice goes away; the switches that were left
  off stay off until you press them, and the status line says how many.
  The NPM Explorer shows the project you opened and never the
  folder the IDE was started from; with no project it lists your global
  packages.
- **Session resurrection.** The rack snapshots what's running every few
  seconds. Force-quit, crash, `kill -9` — on relaunch a toast offers to
  restart exactly the session you lost, one click.
- **The orphan guarantee.** Quitting the IDE kills every process it
  started — dev servers, REPLs, chains, watchers — TERM first, KILL if
  they resist, descendants included. A force-quit, a crash or `kill -9`
  ends the IDE before it can do that, so what it started may run on. **Stop** does the same for one run:
  its row reads *stopping…* until the process has really exited, a child
  that ignores TERM is killed after three seconds even when its shell has
  already died, and a child that exits cleanly is given those three
  seconds. One shape is not covered: a script that starts a server with
  `&` and then ends leaves that server behind, because nothing links it
  to the run once the script has exited.
- **BLACKBOX** (add it to your rack) is a flight recorder: every launch
  and exit, durations, trends, and "what changed since the last green
  build" when something breaks. A run you stopped yourself reads
  STOPPED — neither a green nor a failure, and never the thing KVASIR
  is asked to explain.
- **SONAR** shows who owns your ports, cross-referenced with Docker, with
  a one-click kill for the squatter on 3000. It asks `lsof` on macOS and
  Linux and `netstat` on Windows; where that program is missing or fails
  it says COULD NOT LOOK, and VIEW says why. A program Windows does not
  name is shown as `?`, and SONAR leaves it alone. Two programs can hold one
  port, each on an address of its own; both are listed.
- **A secret that was not saved.** The keychain can be locked, you can
  answer its question with Deny, or a Linux can have none. When a key,
  token or password you typed was not kept, a notification says so. The
  app uses it until you quit and asks for it again after that.
- **A secret that was not deleted.** The keychain can refuse that as well, or
  be locked. The app does not use the secret any more, until you save a new one.
  Where the keychain shows that the old one is still there, a notification says
  so. Its name begins with `nmox`, if you want to delete it there yourself.
- **Never-clobber files.** Every studio workspace file
  (`.nmoxrack.json`, `.nmoxapi.json`, `.nmoxdb.json`, `.nmoxweb3.json`,
  `.nmoxinfra.json`, `.nmoxtasks.json`, `.nmoxblocks.json`) reloads when
  edited outside the IDE — and before every write the studio checks
  the file is still the one it last read. So a `git pull` with the IDE
  open can never have its result overwritten by your next click.
  A corrupt file is set aside as `.bak` (a second one as `.2.bak`, never
  over the first) and reported, never silently replaced.
- **A teammate's merge is left alone.** When git leaves conflict markers
  in a studio file, the studio opens it read-only and says so. It writes
  nothing over it until you resolve the conflict in git, then reloads on
  its own. A file written by a newer NMOX Studio opens read-only too,
  because an older build would drop the fields it does not know. Your
  own history, your active API environment and the Block Studio component
  you had open are kept outside the project, so they are not what two
  people conflict over. A clock on the Task Board belongs to the person who
  started it.
- **What a project's file could not take is kept.** A connection you added
  or a contract you deployed while `.nmoxdb.json` or `.nmoxweb3.json` could
  not be written stays in the app's own folder. It is shown again when you
  open the project and written as soon as the file can be. If it replaces
  what the file says by then, DB Studio says so. A password is never in it.
- **What went wrong says so.** A server that sends its headers and then
  stops sending is refused with how many bytes arrived. A body still
  arriving slowly is read to the end, not called stopped. A language
  server that crashes puts its last line on the status line. The git
  chip names a merge, rebase, cherry-pick, `git am` or bisect in
  progress, and Checkout… refuses during any of them.
- **TypeScript without a build** — a project whose entry is `index.ts`,
  `main.ts` or `src/index.ts` runs from IGNITION (and the node lane) with
  Node's own type stripping (`--experimental-strip-types`, Node 22.6+; the
  default from 23.6 and 22.18 LTS). An older Node's refusal is translated
  into the sentence that names the floor.
- **Your language** — NMOX Studio speaks fifteen languages: English,
  Español, Français, Deutsch, Русский, Українська, Polski, Português
  (Brasil), Bahasa Indonesia, Filipino, Tiếng Việt, 简体中文, हिन्दी, עברית and
  العربية (both mirror the whole window, right to left: toolbars, the
  studios' sidebars and split panes included; the IDE's own docking at the
  window's edge stays where the window system puts it). Pick
  one in **Options ▸ General ▸ Language** (each listed in its own name, so
  you can always find yours) — though you may never need to, because a
  fresh install already speaks your system's language, and does so from a
  country we never named: Taiwan, Singapore, Portugal and Quebec land on
  their own language rather than on English, because the catalogs are named
  for a language and never for a country;
  the choice is written into your per-user launcher settings
  (`etc/nmoxstudio.conf` under the userdir, as a `--locale` argument; on
  Windows the line repeats the app's own start options, which its launcher
  needs) and takes effect the next time you start the app — the balloon says so.
  What changes: the menus, dialogs, tooltips, status lines, the Welcome
  and Options. What stays: the rack faceplates' panel vocabulary (GO,
  STOP, EXPLAIN — the hardware labels, like a synth's), and the platform's
  own deeper dialogs, which have no bundles in these languages yet.

![NMOX Studio in French: the launchpad reads DÉMARRER, RÉCENTS and OUTILS, and the tabs read Bienvenue, Rack de tâches, Studio de bases de données, Studio de contrats and Concepteur d’infrastructure](images/i18n-welcome-fr.png)

![The same build in Russian: НАЧАЛО, НЕДАВНИЕ and ИНСТРУМЕНТЫ on the Welcome, with Добро пожаловать, Стойка задач, Студия баз данных and Студия контрактов as tabs](images/i18n-welcome-ru.png)

![The same build in Ukrainian: ПОЧАТОК, НЕДАВНІ and ІНСТРУМЕНТИ, with Ласкаво просимо, Стійка задач, Студія баз даних and Конструктор інфраструктури as tabs](images/i18n-welcome-uk.png)

![The same build in Hindi: शुरुआत, हाल के and टूलिंग on the Welcome, with स्वागत, टास्क रैक, डेटाबेस स्टूडियो and कॉन्ट्रैक्ट स्टूडियो as tabs](images/i18n-welcome-hi.png)

![The same build in Spanish: INICIO, RECIENTES and HERRAMIENTAS on the Welcome, with Bienvenida, Rack de tareas, Estudio de bases de datos and Diseñador de infraestructura as tabs](images/i18n-welcome-es.png)

![The same build in German: START, ZULETZT and WERKZEUGE on the Welcome, with Willkommen, Task-Rack, Datenbank-Studio, Smart-Contract-Studio and Infrastruktur-Designer as tabs](images/i18n-welcome-de.png)

![The same build in Polish: START, OSTATNIE and NARZĘDZIA on the Welcome, with Witamy, Stojak zadań, Studio baz danych, Studio kontraktów and Projektant infrastruktury as tabs](images/i18n-welcome-pl.png)

![The same build in Brazilian Portuguese: INÍCIO, RECENTES and FERRAMENTAS on the Welcome, with Bem-vindo, Rack de tarefas, Estúdio de banco de dados, Estúdio de contratos and Designer de infraestrutura as tabs](images/i18n-welcome-pt.png)

![The same build in Indonesian: MULAI, TERBARU and PERKAKAS on the Welcome, with Selamat Datang, Rak Tugas, Studio Basis Data, Studio Kontrak and Perancang Infrastruktur as tabs](images/i18n-welcome-id.png)

![The same build in Filipino: SIMULAN, KAMAKAILAN and MGA KASANGKAPAN on the Welcome, with Maligayang Pagdating, Rack ng Gawain, Studio ng Database, Studio ng Kontrata and Taga-disenyo ng Infrastructure as tabs](images/i18n-welcome-tl.png)

![The same build in Vietnamese: BẮT ĐẦU, GẦN ĐÂY and CÔNG CỤ on the Welcome, with Chào mừng, Giá tác vụ, Studio cơ sở dữ liệu, Studio hợp đồng and Trình thiết kế hạ tầng as tabs](images/i18n-welcome-vi.png)

![The same build in Simplified Chinese: 开始, 最近 and 工具 on the Welcome, with 欢迎, 任务机架, 数据库工作室, 合约工作室 and 基础设施设计器 as tabs](images/i18n-welcome-zh.png)

- **Daily update check** — quiet, once a day; a newer release shows a
  notification whose click opens the Plugin Manager on its Updates tab,
  where the update center installs the new modules in place
  when there's a release. Turn it off in Options ▸ General.

![The daily update check's notification — seen live on a 2.69.2 install the morning 2.69.6 shipped; the link opens the Plugin Manager](images/update-notifier-balloon.png)

## 11. Learning Spaces

**File ▸ New Learning Space…** opens with *Your First Web Page*. It and the
other lessons that are one page need no tool to show it: press **IGNITE** on
IGNITION, and NMOX Studio serves the page and opens it in the Browser tab. The
lesson on indented Sass needs the `sass` compiler, and says how to get it.

Some spaces **check your work**: pick a space with checkpoints (Your
First Web Page, Go, Rust, Playwright today) and **File ▸ Check My
Work** verifies the exercises for real — file claims checked
pure-Java (including *absent* checks, which is how "you changed the
heading" is verifiable: the sample's original text must be gone, and
*atLeast* counts, which is how "you added a third item" is), and
command claims through the space's own toolchain (`cargo test` is the
honest verifier of a Rust exercise). Every ✗ answers with the space's
own hint. Any catalog entry — including your drop-ins below — can
declare its own `checkpoints`.

![Check My Work — the ✗ answers with the space's own hint](images/check-my-work.png)

When checks fail, the report offers **Explain with KVASIR…** — the
failed checkpoints and (for a file check) your own checked file,
capped, under its own consent that names exactly what leaves. The
answer reads like a tutor: what to change, and "re-run the checks."

![A failed check offers the tutor](images/check-explain.png)

![The tutor's answer — steps ending "re-run the checks"](images/check-tutor-answer.png)

You can add your own tutorials: drop a `*.json` file in `~/.nmox/learn-catalog.d/` and it joins the New Learning Space picker (same schema as the built-ins; a matching `slug` overrides a built-in). See [learning-spaces.md](learning-spaces.md) for the schema and a worked example.

Teaching a class? Author by building: make the exercise a normal
project and **File ▸ Export as Learning Space…** emits that drop-in
for you — sample files, your `TUTORIAL.md`, the run driver, and your
`.nmox-checkpoints.json` as Check My Work checkpoints — validated
against the picker's own parser before it's written, so what you hand
your students is exactly what their picker will load.

![The exporter's report — the file your students drop in](images/export-space.png)

*New Learning Space…* offers 93 built-in tutorials — languages (Python,
Rust, Go, Ruby, Lua, Elixir, Clojure, Solidity, …), frameworks, and
libraries. Each generates a small sample project, a walked tutorial, and
a rack pre-wired with a **real REPL device** — you type into the rack and
a live interpreter answers. The REPL's ENGINE knob selects among 37
interpreters; if one isn't installed, the INSTALL button installs it
right there, streaming progress onto the REPL screen. Spaces live in
`~/.nmox/learn`, apart from your real work.

### First Steps, on the Welcome page

A fourth Welcome column lists the three steps of a first session: make a
project, run it, and see your own change on the page. Each is ticked from
what you did: a project in the recent list, a launch in the rack's flight
recorder, and a file of the project saved while its server was live. Every
row is a door: click it and the window or action opens. Hover a step for
its gesture. A tick never un-ticks; the column disappears when the three
are done, or when you press **Hide this list**.

Below them stand three things to try later, which hold nothing open: a
learning space, asking KVASIR about code, and connecting an agent to the
IDE.

### The Help menu's three answers

- **What's New…** — the release notes for the version you run, bundled
  in the build. On the first boot after an update the dialog opens once
  with the releases your install has not seen (newest first, ten at
  most, the rest counted). A fresh install shows nothing — it just
  remembers its version.

![The first boot after an update — What's New opens over the main window with the releases this install had not seen](images/whats-new-first-boot.png)
- **Report a Problem…** — a bug report with the environment (version,
  system, how it was installed, language, the desktop on Linux), the last
  failed run and the last forty lines of the log, with the last error among
  them, redacted (your home path
  becomes `~`, your login `<user>`, a mail address `<email>`, anything
  shaped like a credential `[redacted]`). It cannot know every secret, so
  read it. Edit it, then **Open on GitHub** pre-fills a new issue that you submit, or
  **Copy** it. The product never sends anything itself.
  - **After a crash**, or after the app was killed, the next start says
    *NMOX Studio did not close properly last time*. A click opens the report
    with the end of that session's log, and with the first lines of the file
    that Java writes when it crashes itself. The rest of that file holds your
    environment and is left out.
    After a good end the report has only the last error of the session before.
  - **When an error inside NMOX Studio stops something** and nothing caught
    it, a notice says so, once for each kind and at most five times in a
    session. A click opens the report about it.
- **Ask a Question…** — for everything that is not a defect: how do I,
  is it meant to, can it. It opens the project's question form on GitHub
  in your browser, with nothing about your machine in the address; the
  product sends nothing. An answer there stays findable by the next
  person, which a private message never is. The short answers people
  want first are in [Questions people ask first](faq.md).
- **Keyboard Shortcuts…** — every NMOX chord in your active keymap
  profile plus the global ones (the Welcome's ⌥⌘K / ⇧⌘N / ⇧⌘L doors),
  read from the running keymap through the platform, so it cannot drift
  from what the menus do. Editor-kit chords (Emmet ⌥⌘E, template Go to
  Declaration ⌘B) are documented in chapter 5.

## 12. When something's wrong

- **It does not start**: [INSTALL.md](../INSTALL.md#if-it-does-not-start) has
  the place of the log on each system, how to start it from a terminal, and
  the three causes met so far.
- **Environment Doctor** (Tools menu) live-probes 66 external tools —
  node, npm, docker, forge, composer, gopls, … — showing found versions
  and the install command for anything missing.
- **Missing language server / missing tool**: the IDE tells you the
  command to run (or offers to run it), never a bare failure.
- **An error stays underlined though it is mended**: files that a `git
  checkout`, a generator or an agent changed are told to the language servers
  about two seconds later, and the errors in your open file follow. What lies
  in `node_modules`, a hidden folder, or a `build`, `dist`, `out`, `target` or
  `coverage` outside `src` is not watched, nor is another project's folder. Three
  servers do not listen, Vue's, Astro's and Ruby's Solargraph: close the file
  and open it again.
- **TypeScript 7** (the Go port, and what `npm install typescript`
  gives today) ships no tsserver, so typescript-language-server cannot
  use it. The editor starts TypeScript 7's own language server instead:
  the compiler, run as `tsc --lsp`. Your own TypeScript 7 serves any
  project at once. A project's own compiler, the one in its
  `node_modules`, is the project's code, so it starts once you trust the
  project; until then your own serves it, or the one that comes with the
  app. That server
  reports a file's errors only when asked, and the editor asks for you:
  on open, after an edit, and when a file changed on disk. TypeScript 5
  and 6 are served by typescript-language-server as before. An install
  the IDE runs for you no longer names a TypeScript version into a
  project that has one: Angular 22 needs TypeScript 6, and a pinned 5
  would have rewritten your `package.json`.
- **The TypeScript that comes with the app** (from 3.18.0, in the
  installers for macOS on Apple silicon, Windows x64 and Linux x86-64)
  is TypeScript 7.1.2's own compiler. It serves JavaScript and TypeScript
  where nothing else does, and makes way for your own server or your
  project's compiler as soon as one may start.
  **Tools ▸ Language Servers…** says so under its TypeScript row when
  your copy has it, or names your own TypeScript 7 where that one serves.
  - In a project with TypeScript 7 installed, or none, it reports every
    error. Version 7 refuses some settings that 5 and 6 accept, so in a
    project with TypeScript 6 installed it reports errors until it meets
    such a setting, and with 5 or older it reports none.
    Hover, completion and go-to-definition work in all of them, and a
    notice offers the server that knows your version.
  - What counts is the TypeScript INSTALLED for the project, in its own
    folder or one above it. Before `npm install` there is none, so every
    error is shown, and a notice says so when `package.json` asks for
    another version than the one that checks. When the install brings an
    older version, the server starts again within a few seconds and goes
    by that one.
  - It downloads nothing. TypeScript's own habit of fetching type
    packages for JavaScript projects is switched off in it, so a library
    without types of its own has none here until you install them.
  - The portable zip does not carry it, and neither does a copy that
    updated itself from a version before 3.18.0: install the new version
    over it to have it.
- **"… intelligence is waiting for a trusted workspace"**: click the
  notification and answer **Trust Workspace**. The server it names starts
  for the files you already have open. In a git repository the question
  comes from the git chip, and one answer covers both. In a project you
  have already trusted, the notification names a folder above it whose
  files the server would use, and the answer is **Allow These**.
  - Why it asks: most language servers do more than read. rust-analyzer
    runs the project's `build.rs`, R sources its `.Rprofile`, and a Perl
    server checks syntax with `perl -c`. Since 3.24.3 the servers for C and
    C++, Ada, Fortran, Move, Odin and V wait too: tried on a project made
    to catch them, they ran what it brought, or fetched what it asked for.
  - What starts without asking: servers that only read (JSON, HTML, CSS,
    YAML, TOML, Dockerfiles, shell, Go, PHP with Intelephense,
    Python with Pyright), each tried on such a project, and TypeScript and JavaScript,
    unless the folder or one above it brings its own TypeScript in
    `node_modules`. Until you trust the folder they are kept from the
    network, so a schema that a file takes from an address is not loaded
    and is reported as missing; it loads once you do. (The Dockerfile
    server still asks Docker Hub for an image's tags.) On Windows the
    servers for Go and TOML wait too: a file there can name another
    computer, and opening it would sign in to it as you. So does the
    TypeScript the app carries, where a link in the folder leads to another
    computer.
  - Projects you created here, experiments and learning spaces are
    trusted from the start.
  - A lone file that belongs to no project gets the servers that only
    read, and your own TypeScript or the app's. A lone C file has no
    completion: open its folder as a project.
- **A file opens before its language server is ready.** The server is
  started beside the window, so you can read and type at once; completion
  and errors arrive when it answers. Some build themselves the first time
  and take minutes; one that has said nothing for ten is ended. A single
  file that belongs to no project is different: the window waits for its
  server, for half a minute at most and once.
- **Port already in use**: a balloon names the port. Click it for the table
  of which program holds which port, where you can end that program. SONAR's
  VIEW opens the same table.
- **A device's GO does nothing**: check its LCD — devices explain
  themselves in words, and the GO tooltip shows the exact command it
  would run, so you can try it in a terminal.
- **The app opens to nothing on macOS** (no window, no error, first
  launch after install): on a signed build this should not happen. If it
  does, the copy is damaged or was rewritten after download — check with
  `codesign --verify --deep --strict "/Applications/NMOX Studio.app"`
  and re-download if it fails.
- Logs live under `~/Library/Application Support/nmoxstudio/…/var/log/`
  (macOS) if you need to file an issue.

### Where your secrets are kept

Passwords, tokens, keys and secret addresses that you enter in the fields
made for them are never written into a project file, and never in plain text
anywhere. A secret typed somewhere else, such as a header you add to a
request by hand, is saved as part of that file. Where the others are depends
on your system:

- **macOS:** the Keychain.
- **Linux with a keyring service** (GNOME Keyring, KDE Wallet): that service.
- **Windows:** encrypted in the app's own settings folder, with a key that
  belongs to your Windows account.
- **Linux without a keyring service:** encrypted in the app's own settings
  folder, behind a master password. The IDE asks for it when a secret is first
  needed, and again in every later start that needs one. Nobody can recover it.
  If you cancel, the IDE may ask once more, and then offers to delete all saved
  secrets: choose **Cancel** there to keep them. It works without them until the
  next start. A secret you type in the meantime is not saved, and the one it
  replaces is not used again, so type it once more after the next start. One you
  remove in the meantime is not used again either, but it stays in the settings
  folder, encrypted.

Where this guide or a window says *the keychain*, it means this place.

## Appendix: the files NMOX Studio writes (and what to commit)

Everything the IDE persists for a project is a readable JSON file in the
project root, designed to be shared with your team:

| File | What's in it | Commit it? |
|---|---|---|
| `.nmoxapi.json` | API Studio collections, requests, environments, tests | **Yes** — your teammate gets your whole API workspace |
| `.nmoxdb.json` | DB connection specs, saved queries, history | **Yes** — passwords are *never* in it ([where they are](#where-your-secrets-are-kept)) |
| `.nmoxweb3.json` | Contract Studio networks + deployment address book | **Yes** — secret RPC URLs are *never* in it ([where they are](#where-your-secrets-are-kept)) |
| `.nmoxinfra.json` | The infra canvas: nodes, wiring, properties | **Yes** — API tokens are *never* in it ([where they are](#where-your-secrets-are-kept)) |
| `.nmoxtasks.json` | The Task Board: columns, cards, WIP limits | **Yes** — the team shares one board; leave it ignored to keep it personal |
| `.gas-snapshot` | Foundry per-test gas baselines (GOVERNOR gates on it) | **Yes** — that's how gas regressions get caught in review |
| `.env` | Your environment variables | **No** — that's the whole point of `.env` |
| `.nmoxrack.json`, `.nmoxblocks.json` | The rack patch; Block Studio's components | **Yes** — cables name their devices, so a merge cannot rewire them |
| `*.bak`, `*.2.bak` | A workspace file that failed to parse, kept for you | No — recover what you need, then delete |

Edit any of the `.nmox*.json` files outside the IDE (or pull a
teammate's changes) and the matching studio reloads on its own — unless
you have unsaved changes there, in which case it asks first. A file git
left conflicted is opened read-only until you resolve it. What is only
yours — query and send history, the active environment, the component
you had open — lives in the userdir, never in these files.

Outside the project: `~/NMOX` is the default workspace, experiments live
in `~/.nmox/experiments`, Learning Spaces in `~/.nmox/learn`, and the
IDE's own state (window layout, rack patches, preferences) in the
platform userdir (`~/Library/Application Support/nmoxstudio` on macOS).

---

*NMOX Studio is free and open source (Apache 2.0). Found something this
guide gets wrong, or have an idea? Please
[open an issue](https://github.com/NMOX/NMOX-Studio/issues).*
