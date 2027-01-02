# Installing NMOX Studio

NMOX Studio runs on macOS, Windows and Linux. **The installers bundle
their own Java runtime — you do not need a JDK installed.** That covers
the `.dmg`, the `-setup.exe`, the `.deb` and the `.tar.gz`.

| | Installer | Processor | Download |
|---|---|---|---|
| macOS 11 or newer | `.dmg`, or the Homebrew cask | Apple silicon | 307 MB |
| Windows 10 or newer | `-setup.exe` | x64 | 216 MB |
| Linux | `.deb` | x86-64 | 235 MB |
| Linux | `.tar.gz` | x86-64 | 290 MB |
| Any of them | `-portable.zip`, with your own Java 21+ | whatever your Java runs on | 162 MB |

Sizes are release 3.24.29's. The bundled runtime is built for one
processor: on an Intel Mac or an arm64 Linux machine, use the portable
zip. That path is not tested on every release, and the built-in Browser
needs JavaFX, which a plain JDK does not carry.

The portable zip carries no TypeScript either. The installers bring
TypeScript 7's compiler, so JavaScript and TypeScript have completion,
hover and errors at once; it is one program for each system, and the zip
is one file for all of them. With the zip, install your own:
`npm install -g typescript` is enough, and the editor finds it.

**Releases 3.13.4 and earlier, on macOS and Linux:** the installed app
looked for a Java 21 on the machine before it reached its own, and
refused to start without one. 3.14.0 fixes it. If an older release
answers *NMOX Studio requires Java 21 or newer, and none was found*,
install the current one.

The one exception is `-portable.zip`, which is deliberately
bring-your-own-Java and needs **Java 21 or newer** (set `JAVA_HOME`, have
`java` on the PATH, or pass `--jdkhome /path/to/jdk` at launch).

For the rack devices you will also want **Node.js + npm** and **git** — NMOX Studio finds
them in the standard install locations (Homebrew, nvm, volta, fnm,
asdf) even when launched from a desktop icon. No installer brings them:
the `.deb` names them as suggestions, and installs itself and nothing
else.

Download artifacts from the
[releases page](https://github.com/NMOX/NMOX-Studio/releases).

## macOS

1. Open `NMOX-Studio-<version>-macos.dmg` and drag **NMOX Studio** to
   Applications.
2. Double-click it. The app is signed with an Apple Developer ID and
   notarized by Apple, with the ticket stapled to both the app and the
   DMG, so there is no right-click, no `xattr`, and no network needed for
   the check. The first time, macOS asks whether to open an app downloaded
   from the internet: click **Open**.

## Windows

Run `NMOX-Studio-<version>-windows-setup.exe` and follow the wizard. Its
first question is who to install for: **Install for me only** is the
recommended answer, needs no administrator and raises no elevation
prompt; **Install for all users** is there for a shared machine and asks
for an administrator. A start-menu entry and optional desktop icon point
at the 64-bit launcher.

The installer is not yet Authenticode-signed, so SmartScreen shows
*Windows protected your PC* the first time you run it: click **More
info**, then **Run anyway**. The download can be verified against the
GPG-signed `SHA256SUMS` on the release page (see
[Verifying what you downloaded](#verifying-what-you-downloaded)).

Prefer no installer? The portable zip works on Windows too: extract and
run `bin\nmoxstudio64.exe`.

## Linux

**Debian/Ubuntu**

```bash
sudo apt install ./nmox-studio_<version>_amd64.deb
nmox-studio        # or launch "NMOX Studio" from your app menu
```

**Any distribution**

```bash
tar -xzf NMOX-Studio-<version>-linux.tar.gz
./nmox-studio-<version>/bin/nmoxstudio
```

## From a terminal: `nmox .`

`cd myproject && nmox .` opens the folder you are in, the way `code .`
does; `nmox src/app.js` opens a file and `nmox src/app.js:42` opens it at
line 42. The command returns at once and
hands later folders to the IDE that is already running.

- **macOS, Homebrew:** the cask puts `nmox` on your PATH.
- **macOS, DMG:** link the app's launcher yourself (a link, not a copy):
  `sudo mkdir -p /usr/local/bin && sudo ln -s "/Applications/NMOX Studio.app/Contents/MacOS/nmox-studio" /usr/local/bin/nmox`
- **Windows:** leave the installer's *Add "nmox" to PATH* box ticked (it
  is by default), then open a new terminal. Uninstalling removes it.
- **Linux:** the `.deb` installs `/usr/bin/nmox`. From the tarball:
  `ln -s "$PWD/nmox-studio-<version>/bin/nmox" ~/.local/bin/nmox`

## From the file manager

A folder handed over by the operating system is aimed exactly as `nmox .`
aims it. On macOS the door is `nmox .` (or File ▸ Open Folder…): Finder
and the Dock cannot hand a folder to the app.

- **Linux (`.deb`):** NMOX Studio appears under *Open With* for folders in
  your file manager. It is offered, never made the default.
- **Windows:** tick *Add "Open with NMOX Studio" to the right-click menu of
  folders in Explorer* when installing (unticked by default). Explorer then
  offers **Open with NMOX Studio** on a folder and inside one (Windows 11:
  under *Show more options*). Uninstalling removes it.

## Portable (all platforms)

`NMOX-Studio-<version>-portable.zip` contains the full application:
extract anywhere and run `bin/nmoxstudio` (macOS/Linux) or
`bin\nmoxstudio64.exe` (Windows).

This is the **one artifact that does not bundle a Java runtime** — it
needs Java 21+ on the machine. Every other download brings its own.

## Removing it

- **Homebrew:** `brew uninstall --cask --zap nmox-studio` removes the app,
  its settings and its caches.
- **macOS, from the DMG:** move **NMOX Studio** from Applications to the
  Trash.
- **Windows:** Settings ▸ Apps ▸ Installed apps ▸ NMOX Studio ▸ Uninstall.
- **Debian/Ubuntu:** `sudo apt remove nmox-studio`.
- **tar.gz or portable zip:** delete the extracted folder.

What stays, because it is yours: `~/.nmox/` (your devices, templates and
learning spaces), the settings folder named under
[Troubleshooting](#troubleshooting) unless Homebrew's `--zap` removed it,
the secrets you saved in the operating system's keychain (on Windows they
are in the settings folder, encrypted), the list of
folders you trusted (in Java's per-user preferences, under
`org/nmox/studio`), and the files the studios wrote beside your projects
(`.nmoxrack.json`, `.nmoxapi.json` and their kin). Delete those by hand
for a machine with no trace.

## Verifying what you downloaded

Two checks, because they answer different questions: GPG for *are these the
bytes we published* (every platform, every asset) and `spctl` for *will macOS
vouch for it*. Both are written out, **in fifteen languages**, in the user
guide's [Verifying your download](./docs/user-guide.md#verifying-your-download).

## Building installers from source

```bash
mvn clean package -DskipTests
./packaging/macos/build-dmg.sh 1.2.3        # macOS only
./packaging/linux/build-packages.sh 1.2.3   # tar.gz anywhere, .deb on Debian
iscc /DAppVersion=1.2.3 packaging\windows\nmox-studio.iss   # Windows + Inno Setup 6.3+
```

Releases are produced automatically by `.github/workflows/release.yml`
when a `v*` tag is pushed; all five artifacts land on the GitHub
release.

## If it does not start

**Three causes have been met so far:**

- *NMOX Studio requires Java 21 or newer, and none was found*: this is the
  portable zip, which brings no Java, or release 3.13.4 or older on macOS or
  Linux. For the zip, install a Java 21 or newer, such as Temurin, and set
  `JAVA_HOME` or start with `--jdkhome /path/to/jdk`. Otherwise install the
  newest release.
- *NMOX Studio's own Java runtime could not run on this machine*: the
  installer is for another processor. On an Intel Mac or an arm64 Linux
  machine, use the portable zip with your own Java.
- It stopped starting on Windows after you chose a language: a release before
  3.24.15 did that. The newest setup mends it; for the portable zip, delete
  `%APPDATA%\nmoxstudio\dev\etc\nmoxstudio.conf`.

**If it is none of them**, start it from a terminal and read what it says:

```bash
# macOS
"/Applications/NMOX Studio.app/Contents/Resources/nmoxstudio/bin/nmoxstudio"
# Linux, from the .deb
/opt/nmox-studio/bin/nmoxstudio
# Linux, from the .tar.gz, in the folder you extracted
./bin/nmoxstudio
```

On Windows the program prints nothing, so go to its log. The log of the last
start that found a Java is here, and the one before it lies beside it as
`messages.log.1`:

- macOS: `~/Library/Application Support/nmoxstudio/dev/var/log/messages.log`
- Linux: `~/.nmoxstudio/dev/var/log/messages.log`
- Windows: `%APPDATA%\nmoxstudio\dev\var\log\messages.log`

**Is it your settings?** Start it once with an empty folder for them and one
for its cache. Yours stay as they are:

```bash
"/Applications/NMOX Studio.app/Contents/Resources/nmoxstudio/bin/nmoxstudio" --userdir /tmp/nmox-fresh --cachedir /tmp/nmox-fresh-cache
```

On Linux add the same two to the command above. On Windows the program is
`bin\nmoxstudio64.exe` in the folder you installed it to; give it two folders
that do not exist yet. If it starts now, something in your settings or the
cache stops it. The cache is made again by itself, so delete that one first:
the line *Cache Directory* near the top of the log names it.

**Then tell us**, with the [bug form](https://github.com/NMOX/NMOX-Studio/issues/new?template=bug_report.md):
what the terminal printed and the end of the log. Read them first and take out
what is private. You need a GitHub account for that, which is free; there is
no other way to reach the project yet.

If it starts and then crashes, start it again: it offers you a report that has
the end of the crashed session's log.

## Troubleshooting

- **"Cannot run on older versions of Java than Java 21"** — the portable
  zip found an older Java. Point `--jdkhome` at a newer one rather than
  changing your system default.
- **Devices say "launch failed: Cannot run program npm"** — install
  Node.js; NMOX Studio searches Homebrew, nvm, volta, fnm and asdf
  locations automatically.
- **Settings location** — user data lives under
  `~/Library/Application Support/nmoxstudio` (macOS),
  `%APPDATA%\nmoxstudio` (Windows), `~/.nmoxstudio` (Linux).
