# Coming from VS Code

<!-- languages -->
**English** · [Español](coming-from-vscode.es.md) · [Français](coming-from-vscode.fr.md) · [Deutsch](coming-from-vscode.de.md) · [Русский](coming-from-vscode.ru.md) · [Українська](coming-from-vscode.uk.md) · [Polski](coming-from-vscode.pl.md) · [Português (Brasil)](coming-from-vscode.pt.md) · [Bahasa Indonesia](coming-from-vscode.id.md) · [Filipino](coming-from-vscode.tl.md) · [Tiếng Việt](coming-from-vscode.vi.md) · [简体中文](coming-from-vscode.zh.md) · [हिन्दी](coming-from-vscode.hi.md) · [עברית](coming-from-vscode.he.md) · [العربية](coming-from-vscode.ar.md)
<!-- /languages -->

Your hands already know where things are. This page is the map from
those habits to NMOX Studio: the chords first, then where each VS Code
idea lives here, then what is honestly different.

The first four chords a VS Code user presses do what they expect:
**⇧⌘P** opens the command palette, **⇧⌘E** the file tree, **⇧⌘X** the
plugins, and **⌃\`** the terminal. They are registered in all five keymap
profiles the platform ships, and a build gate resolves each one through
the assembled keymap on macOS, Windows and Linux so nothing else fires
in its place.

## The chords

macOS columns use the menu-bar glyphs (⌃ Control, ⌥ Option, ⇧ Shift,
⌘ Command); the Windows and Linux columns are the same chord on a PC
keyboard.

| You want | VS Code, macOS | NMOX, macOS | VS Code, Win/Linux | NMOX, Win/Linux |
|---|---|---|---|---|
| Command palette | ⇧⌘P | **⇧⌘P** (or ⌘I) — Quick Search | Ctrl+Shift+P | **Ctrl+Shift+P** (or Ctrl+I) |
| Open a file by name | ⌘P | **⌘P** — Go to File | Ctrl+P | **Ctrl+P** |
| The file tree | ⇧⌘E | **⇧⌘E** — Project Studio | Ctrl+Shift+E | **Ctrl+Shift+E** |
| Extensions | ⇧⌘X | **⇧⌘X** — Tools ▸ Plugins | Ctrl+Shift+X | **Ctrl+Shift+X** |
| The terminal, in the project folder | ⌃\` | **⌃\`** | Ctrl+\` | **Ctrl+\`** |
| Open a recent project | ⌃R | **⌥⌘P** — Switch Project… | Ctrl+R | **Ctrl+Alt+P** |
| Go to a symbol in the project | ⌘T | **⌥⇧⌘O** | Ctrl+T | **Ctrl+Alt+Shift+O** |
| Go to definition | F12 | **F12** or ⌘B | F12 | **F12** or Ctrl+B |
| Find references | ⇧F12 | **⇧F12** — Find Usages | Shift+F12 | **Shift+F12** |
| Rename a symbol | F2 | **F2** or ⌃R | F2 | **F2** or Ctrl+R |
| Quick fix | ⌘. | **⌘.** or ⌃↩ | Ctrl+. | **Alt+Enter** |
| Go to line | ⌃G | **⌃G** | Ctrl+G | **Ctrl+G** |
| Go back / forward | ⌃- / ⌃⇧- | **⌃- / ⌃⇧-** | Alt+← / Alt+→ | **Alt+← / Alt+→** |
| Toggle line comment | ⌘/ | **⌘/** | Ctrl+/ | **Ctrl+/** |
| Toggle block comment | ⇧⌥A | **⇧⌥A** | Shift+Alt+A (Ctrl+Shift+A on Linux) | **Shift+Alt+A** (and Ctrl+Shift+A on Linux) |
| Toggle word wrap | ⌥Z | **⌥Z** — View ▸ Word Wrap | Alt+Z | **Alt+Z** |
| Show suggestions | ⌃Space | **⌃Space** | Ctrl+Space | **Ctrl+Space** |
| Add the next occurrence to the selection | ⌘D | **⌘D** or ⌘J | Ctrl+D | **Ctrl+D** or Ctrl+J |
| Select every occurrence | ⇧⌘L | **⌃⇧⌘J** | Ctrl+Shift+L | **Ctrl+Alt+Shift+J** |
| Add a cursor above / below | ⌥⌘↑ / ⌥⌘↓ | **⌥⌘↑ / ⌥⌘↓** | Ctrl+Alt+↑ / ↓ | **Alt+Shift+[ / ]** |
| Move the line up / down | ⌥↑ / ⌥↓ | **⌃⇧↑ / ⌃⇧↓** | Alt+↑ / ↓ | **Alt+Shift+↑ / ↓** |
| Copy the line down | ⇧⌥↓ | **⌥⇧↓** | Shift+Alt+↓ | **Ctrl+Shift+↓** |
| Delete the line | ⇧⌘K | **⌘E** | Ctrl+Shift+K | **Ctrl+E** |
| Indent the line | ⌘] | **⌘]** | Ctrl+] | **Alt+Shift+→** |
| Replace | ⌥⌘F | **⌥⌘F** or ⌘R | Ctrl+H | **Ctrl+H** |
| Format the document | ⇧⌥F | **⇧⌥F** or ⌃⇧F | Shift+Alt+F | **Alt+Shift+F** |
| Close the editor tab | ⌘W | **⌘W** | Ctrl+W | **Ctrl+W** |
| Copy the path of the file you are editing | ⌥⌘C | **⌥⌘C** — Edit ▸ Copy Path | Shift+Alt+C | **Ctrl+Alt+C** |
| Copy its relative path | ⇧⌥⌘C | Edit ▸ Copy Relative Path (no chord) | Ctrl+K Ctrl+Shift+Alt+C | Edit ▸ Copy Relative Path (no chord) |
| The Problems panel | ⇧⌘M | **⌘6** — Action Items (⇧⌘M toggles a bookmark here) | Ctrl+Shift+M | **Ctrl+6** |
| Toggle a breakpoint | F9 | **⌘F8** | F9 | **Ctrl+F8** |
| Start debugging | F5 | **F5** — starts a debug run, or continues a paused one | F5 | **F5** |
| Run the test at the cursor | ⌘; C | **⌘; C** — Run Focused Test | Ctrl+; C | **Ctrl+; C** |
| Run without debugging | ⌃F5 | **F6** — Run Project | Ctrl+F5 | **F6** |
| Settings | ⌘, | **⌘,** — NMOX Studio ▸ Settings… | Ctrl+, | Tools ▸ Options (no chord) |

Every NMOX chord in the table was read out of the shipped keymap, not
remembered (⌘, is the macOS app menu's own). A few things the table
cannot say in a cell:

- **F5 starts a debug run, or continues a paused one.** With nothing
  being debugged it lists the configurations of the project's
  `.vscode/launch.json` when it has any, and debugs the project when it
  has none. **⇧⌘F5** (Ctrl+Shift+F5) debugs the file in the editor.
- **⌘; C runs the test at the cursor** in JavaScript, TypeScript, Python,
  Go, Rust, Elixir and PHP files: press ⌘; (Ctrl+;), let go, then C. The
  same row is in the editor's right-click menu, as *Run Focused Test*.
- **⌃R is Rename here**, which is why *Switch Project* lives on ⌥⌘P
  instead of VS Code's Open Recent chord. Rename works where the
  language behind the file supports it.
- **Copy Relative Path has no chord.** VS Code's ⇧⌥⌘C is Ctrl+Alt+Shift+C
  on a PC, which is the platform's Clear Split in every keymap profile;
  the row is in the Edit menu, and ⇧⌘P finds it by VS Code's own title,
  *File: Copy Relative Path of Active File*.
- **Ctrl+, on Windows and Linux** moves back through your edit history,
  as it always has in NetBeans; the settings live under
  Tools ▸ Options (on macOS the app menu's **Settings…**, ⌘,).

**Help ▸ Keyboard Shortcuts…** lists every NMOX chord in your active
keymap, the four VS Code chords included, read from the running keymap so it cannot
drift from what the keys do.

### Every editing chord, measured

The chords a VS Code user's hands reach for while editing, each looked
up in the shipped keymap of the default profile on macOS. Where VS Code's
chord was free here it now does what VS Code does (the rows that say
**The same:**); where it already meant something NetBeans users rely on,
it keeps that meaning and the row says where VS Code's action lives.

| VS Code, macOS | VS Code does | In NMOX Studio |
|---|---|---|
| F12 | Go to Definition | **The same:** Go to Declaration, as ⌘B does |
| ⇧F12 | Go to References | **The same:** Find Usages, as ⌃F7 does |
| F2 | Rename Symbol | **The same:** Rename, as ⌃R does |
| ⌘. | Quick Fix | **The same:** the fixes for the line, as ⌃↩ shows them |
| ⌥↑ / ⌥↓ | Move Line Up / Down | Previous / next marked occurrence; moving the line is ⌃⇧↑ / ⌃⇧↓ |
| ⇧⌥↑ / ⇧⌥↓ | Copy Line Up / Down | The same, as it always was |
| ⇧⌘K | Delete Line | Next Matching Word (completes the word from the file); deleting the line is ⌘E |
| ⌘L | Expand Line Selection | Select Identifier, which keeps the chord in the default keymap; Expand Line Selection is in Quick Search under that name, and on ⌘L itself in the IntelliJ and Emacs keymap profiles, which leave the chord free |
| ⇧⌘L | Select All Occurrences | Paste as Lines in the editor; selecting every occurrence is ⌃⇧⌘J |
| ⌘/ | Toggle Line Comment | The same, as it always was |
| ⇧⌥A | Toggle Block Comment | **The same:** wraps the selection, or the caret's line, in the language's block delimiters, and takes them off again; a selection that already holds a delimiter is refused rather than broken |
| ⌘] | Indent Line | **The same:** Shift Line Right |
| ⌘[ | Outdent Line | Match Brace, as it always was; outdenting is ⇧Tab or ⌃⇧← |
| ⌥Z | Toggle Word Wrap | **The same:** View ▸ Word Wrap. It switches wrap for every editor of the file's language, not for one tab, and the choice is saved |
| ⌘B | Toggle Sidebar | Go to Declaration; ⇧⌘↩ shows only the editor, ⇧Esc maximizes the window you are in |
| ⌘J | Toggle Panel | Adds the next occurrence in the editor (as ⌘D does); the Output window is ⌘4 |
| ⌘\ | Split Editor | Show Code Completion Popup in the editor; splitting the editor is ⌃⇧⌘V |
| ⇧⌘T | Reopen Closed Editor | The same, as it always was: Open Recent File's chord reopens the last closed file |
| ⌃- / ⌃⇧- | Go Back / Go Forward | **The same:** Back and Forward through where you have been editing, as ⌃← / ⌃→ (chords macOS usually keeps for switching desktops) |
| ⌘G / ⇧⌘G | Find Next / Previous | The same, as it always was |
| ⌥⌘F | Replace | **The same:** Replace, as ⌘R does |
| ⇧⌘F | Find in Files | The same, as it always was: Find in Projects |
| ⇧⌘O | Go to Symbol in Editor | Open Project; the file's symbols are in Quick Search: ⌘I, then `@name` as in VS Code (Navigate ▸ Go to Symbol in This File… types the `@` for you), and as a tree in the Navigator (⌘7) |
| ⌘T | Go to Symbol in Workspace | Transpose Letters in the editor; the project's symbols are ⌥⇧⌘O |
| ⌃G | Go to Line | The same, as it always was |
| ⌘K ⌘S | Keyboard Shortcuts | ⌘K is Previous Matching Word; the sheet is **Help ▸ Keyboard Shortcuts…** |
| ⌘, | Settings | The same, as it always was: NMOX Studio ▸ Settings… |
| ⇧⌥F | Format Document | **The same:** Format, as ⌃⇧F does |

The **The same:** chords ride every keymap profile that leaves them
free, and a profile that gives one of them its own meaning keeps it:
F12 in the Eclipse, Emacs and NetBeans 5.5 profiles, F2 in every profile
but the default, ⇧F12 in Emacs and NetBeans 5.5, ⌃- and ⌃⇧- in Emacs
and IntelliJ, ⇧⌥F in IntelliJ. On Windows and Linux F12, ⇧F12 and F2
work the same way; VS Code's other chords are different there, and the
table above gives both.

Toggle Block Comment and Toggle Word Wrap carry their VS Code chords on
Windows and Linux too. Word Wrap is Alt+Z in every profile. Toggle Block
Comment is Shift+Alt+A in the default, Emacs and IntelliJ profiles (the
Eclipse and NetBeans 5.5 profiles keep their own Alt+Shift+A there), and
on Linux it is also Ctrl+Shift+A, VS Code's chord on Linux, in all five.
Expand Line Selection is Ctrl+L on Windows and Linux in the IntelliJ
profile alone; in the Emacs profile Ctrl+L there is still Emacs's own
recenter.

A language with no block comment, Python for one, says so on the status
line. In an HTML, Vue or Svelte file a `<script>` or `<style>` block is
commented as its own language, and so is an Astro component's
frontmatter; a selection that would carry a comment into or out of such
a block is refused by name rather than breaking the file. With no selection the chord toggles the
line; it does not look for a comment that merely surrounds the caret, so
to remove a comment of several lines, select it.

In Quick Search the file's symbols are the category **Symbols in This
File**. Typing `@` alone lists them from the top of the file; `m name`
(the letter, a space, then the name) searches that category and no other.

### The VS Code keymap profile

The tables above are the default profile, where a chord NetBeans users
rely on keeps its meaning. If your hands would rather have VS Code's
keymap whole, switch the profile: type *Use the VS Code Keymap* into
Quick Search (⇧⌘P or ⌘I; the row is *Preferences: Use the VS Code
Keymap*), or choose **VS Code** under Tools ▸ Options ▸ Keymap ▸ Profile
(on macOS, NMOX Studio ▸ Settings… ▸ Keymap ▸ Profile). The status line
says which profile you are in and the way back; nothing ever switches it
for you.
The switch is a menu row too: **Tools ▸ Use the VS Code Keymap**.

In that profile VS Code's default chords do what they do in VS Code, on
macOS and on Windows and Linux alike, wherever this product has the
action: ⌥↑ / ⌥↓ move the line, ⇧⌘K deletes it, ⌘L expands the line
selection, ⇧⌘L selects every occurrence, ⌘[ / ⌘] outdent and indent,
⌘↩ inserts a line below, ⇧⌘\\ jumps to the bracket, ⌥⌘[ / ⌥⌘] fold and
unfold, ⌘K ⌘0 / ⌘K ⌘J fold and unfold everything, ⌘K ⌘X trims trailing
whitespace, ⌘J shows the Output window, ⌘\\ splits the editor, ⌘T and
⇧⌘O go to a symbol in the project and in the file, ⇧⌘M shows Action
Items, ⇧⌘D the debugger's window, ⌘K ⌘S the Keyboard Shortcuts sheet,
⌘K ⌘W closes every editor, ⌘K ⌘O opens a folder, ⌃R opens a recent
project, ⇧⌘B builds, F1 is the command palette, and the debugger's keys
are VS Code's: F5 starts debugging the project or continues a paused
one, ⇧F5 stops, ⌃F5 runs without debugging, F9 toggles a breakpoint, F10,
F11 and ⇧F11 step over, into and out. Every product chord VS Code does not
claim (the ⌥⌘ windows, Emmet's ⌥⌘E, ⌥⌘G) stays where it is.

What is still different in the VS Code profile, by name:

- **No chord at all**, because nothing here is that action: ⌘B (*Toggle
  Primary Side Bar*), ⇧⌘W (*Close Window*), ⇧⌘F5 (*Restart* debugging),
  F8 / ⇧F8 (*Go to Next / Previous Problem in Files*), ⌥F12 (*Peek
  Definition*), ⇧⌘↩ (*Insert Line Above*) and ⌘U (*Cursor Undo*). The
  keys do nothing rather than something else.
- **Save All has no chord on Windows and Linux** (VS Code's Ctrl+K S);
  on macOS it is ⌥⌘S.
- **What VS Code's chords took from NetBeans.** F1 no longer opens help,
  ⌘B no longer goes to the declaration (F12 does), ⌘U's case conversions,
  ⌘K / ⇧⌘K word completion, ⌘T transpose and ⇧⌘D clipboard history have
  no chord in this profile, and neither have Debug File, Toggle Bookmark,
  Show Editor Only and Open Project. The complete list, every OS, is
  `scripts/vscode-keymap/displaced.txt` in the source.


## From the terminal

`code .` is `nmox .`:

```bash
cd ~/code/my-app
nmox .          # open this folder (manifest or not) and aim the IDE at it
nmox src/app.ts # open one file
nmox src/app.ts:42  # open it at line 42 (code -g's form; -g itself is accepted)
nmox            # just start the IDE
```

It returns at once, and a second `nmox` hands its folder to the IDE that
is already running. A column (`src/app.ts:42:7`) is accepted and the
editor opens at the start of the line; a name that is not there is
refused on the terminal instead of starting anything. `-r` is accepted,
`-n` opens in NMOX Studio's single window (there is no second one), and
`-a` and `-v` are refused by name.

`-w` (`--wait`) opens a file and waits until you close its tab, and `-d`
(`--diff`) compares two files side by side, so NMOX Studio can be git's
editor, difftool and mergetool, the way `code --wait` is:

```bash
git config --global core.editor "nmox -w"
git config --global diff.tool nmox
git config --global difftool.nmox.cmd 'nmox -w -d "$LOCAL" "$REMOTE"'
git config --global merge.tool nmox
git config --global mergetool.nmox.cmd 'nmox -w "$MERGED"'
git config --global mergetool.nmox.trustExitCode false
```

`git commit` then opens the message in the IDE; save it and close the tab,
and git carries on. Quitting the IDE while a file is still open also hands
it back, with whatever was saved.
`git mergetool` opens each conflicted file the same way. Where VS Code puts
*Accept Current Change | Accept Incoming Change | Accept Both Changes* above
a conflict, NMOX Studio tints the two sides and puts a warning on the
`<<<<<<<` line; the bulb in the gutter, or Quick Fix with the caret on that
line (⌘. on a Mac, Alt+Enter elsewhere), offers the same three, each one
undoable edit. Save,
close the tab, and git moves to the next file. The tints and the three
choices are there in any file with conflict markers, with or without
`git mergetool`.
**Team ▸ Use NMOX Studio with Git…** sets the same lines for you,
after showing what each one is set to now.
Homebrew, the Windows installer (*Add "nmox" to PATH*) and the Linux
packages put it on your PATH; for a DMG install, the [user guide](user-guide.md#2-first-launch)
shows the one-line link.

## Where each VS Code idea lives

| In VS Code | In NMOX Studio |
|---|---|
| **Explorer** | **Project Studio** (⇧⌘E) — the file tree (right-click a file for Copy Path, Copy Relative Path and Reveal in Finder), templates, and the project's `package.json` editor. The **Workbench** (⌥⌘0) is the home base: open files, recent files, recent projects, and everything running. |
| **Command Palette** | **Quick Search** (⇧⌘P or ⌘I) — actions, files, recent projects, rack devices, live servers, API Studio requests, symbols. VS Code's own command names work too: *Format Document*, *Toggle Terminal*, *Git: Commit* or *Open Settings* lists the action that does the same thing here, under **VS Code commands**, with its own name and chord. |
| **Extensions** | **Tools ▸ Plugins** installs and updates modules, NMOX's own updates included. VS Code extensions do not install here, so **Tools ▸ Recommended VS Code Extensions…** answers the question a repository's `.vscode/extensions.json` raises: for each extension it recommends, what does that job in NMOX Studio — a built-in feature, a window it can open, a rack device, a language server (and whether that server is installed), or nothing — and an extension it does not know is said to be unknown rather than guessed at. Much of what an extension adds in VS Code is a **rack device** here — and you can write one as a JSON file in `~/.nmox/devices.d` ([device files](device-files.md)). |
| **`tasks.json`** | Your repository's `.vscode/tasks.json` is read: type a task's name into Quick Search (⇧⌘P or ⌘I) and Enter on *Run task: build — make all* runs it — or pick it from the list **Run ▸ Run Task…** shows — with Workspace Trust asking first on a project you have not trusted, its output in the Output window and the toolbar ■ to stop it. The tasks it `dependsOn` run first, `${file}` is the file open in the editor, and `${input:…}` asks you before anything starts. A task's `problemMatcher` turns its output into problems in Action Items and squiggles in the editor (`$tsc`, `$eslint-stylish` and VS Code's other built-in matchers by name, or one written inline), and a background watcher such as `tsc -w` is waited for until its matcher says a cycle has finished. Beside it, the project's own scripts run the way they are written: the toolbar's Run / Build / Test (F6, F11, ⌃F6), **Run Script** on a `package.json` scripts line, the **NPM Explorer**, and the **Task Rack** (⌘9), where tasks are devices you wire together. |
| **`launch.json`** | Your repository's `.vscode/launch.json` is read: type a configuration's name into Quick Search (⇧⌘P or ⌘I) and Enter on *Debug: Launch Program — ${workspaceFolder}/server.js* starts the breakpoint debugger on that program — **Debug ▸ Start Debugging…** lists the same configurations — with Workspace Trust asking first. Node (`node`, `pwa-node`) configurations debug their `program` in their `cwd`, with their `args`, their `env` and `envFile`, under their `runtimeExecutable` and `runtimeArgs` — so an `npm run dev`, a `tsx` or an `--experimental-strip-types` configuration starts as it is written — and a Node `"request": "attach"` attaches to a `node --inspect` process on this machine. Python (`python`, `debugpy`) configurations debug their `program` with `args`, `env`, `envFile` and the interpreter their `python` names; Chrome (`chrome`, `pwa-chrome`) configurations open their `url` (or `file`) with their `webRoot`. `"program": "${file}"` debugs the file your editor shows, and a `preLaunchTask` that names a task of your `tasks.json` runs first: the debugger starts when the task has succeeded. Without a `launch.json`, **Debug File** (⇧⌘F5) and the toolbar's debug button work out what to launch from the project itself — the `start` script's entry, `main`, `index.js` — and the **INSPECTOR** rack device launches a debugger as a step in a pipeline. |
| **Integrated terminal** | The **Terminal** window (⌃\`): the first press starts a shell in the project folder, later presses bring it back. |
| **`settings.json`** | Tools ▸ Options (on macOS, NMOX Studio ▸ Settings…). A repository's `.vscode/settings.json` is read too: `editor.tabSize`, `editor.insertSpaces` and `editor.indentSize` set its indentation as you type, `files.trimTrailingWhitespace` and `files.insertFinalNewline` (when `true`) apply when you save, `files.eol` is the line ending files are written with, `"editor.formatOnSave": false` keeps a save from reformatting the file, the first of `editor.rulers` is where the editor draws its right-margin line (an empty list draws none), `editor.wordWrap` `"on"` or `"off"` wraps that project's files or keeps them unwrapped, `files.exclude` hides what it names from the project trees, and **Find in Projects** skips what `files.exclude` and `search.exclude` name; a language block such as `"[typescript]"` overrides them for its language. Where the repository also has an `.editorconfig`, the `.editorconfig` wins wherever both speak. Your own VS Code settings come across once, when you ask: **Tools ▸ Import VS Code Settings…** |
| **Problems panel** | **Action Items** (⌘6), or click the **✕ ⚠** count on the status line: the language servers' errors and warnings, and the lint and type findings from the rack's PURITY and TYPEGUARD devices. As in VS Code, some servers report only on the files you have open; gopls reports on the whole package. |
| **Search view** (`search.useIgnoreFiles`) | **Find in Projects** (⇧⌘F). As in VS Code, it skips what the repository's `.gitignore` files and `.git/info/exclude` ignore, so `node_modules` and `dist/` stay out of the results when the `.gitignore` lists them; outside a repository it skips `node_modules`, `dist`, `build` and the other build folders by name. Tick **Search in Generated Sources** in its dialog to search them too. Your global git excludes file is not read. |
| **Outline** | The **Navigator** (⌘7). |
| **Snippets** (`.vscode/*.code-snippets`) | The snippet files your team committed are read as they are: type a prefix, press ⌃Space, and the snippet is listed as *prefix — Name (description)* with its file beside it, limited to the languages its `scope` names. Accepting it inserts the body with its tab stops, mirrors, variables (`TM_FILENAME`, `CURRENT_YEAR`, `UUID` and the rest) and `/regex/format/` transforms; Tab moves round the stops, and Enter moves on and lands at `$0` after the last one. |
| **Auto Save** (`files.autoSave`) | **File ▸ Autosave** switches it on and off; how often it saves, and whether it also saves when a file loses the focus, are on the Autosave tab of the Editor category in the settings. It is your own preference: a repository's `files.autoSave` is not read. |
| **Markdown preview** | The **Preview** tab at the top of a Markdown editor, beside **Source**. |
| **Timeline** (local history) | The **History** tab at the top of every editor: the versions of the file the IDE kept as you saved, each one comparable with the file as it is now and restorable. |
| **Breadcrumbs** | **View ▸ Show Breadcrumbs**. |
| **Source Control** | The git chip on the status line (branch and changes, one click to history) and the **Team** menu. |
| **Workspace Trust** | The same idea, enforced before anything a repository chose is run: opening a cloned project runs nothing until you trust it. |
| **Keyboard Shortcuts editor** | Tools ▸ Options ▸ Keymap (on macOS, Settings… ▸ Keymap) — edit any chord, or switch the whole profile to VS Code, Eclipse, Emacs or IntelliJ. |

The first time you open a repository that carries `.vscode/tasks.json`,
`launch.json`, `settings.json` or `extensions.json`, a notice says what
was found and where it lives; click it for Quick Search (or, for the
extensions, for the sheet that says what covers each one). It says so
once per project.

## What is honestly different

- **⌘D adds the next occurrence in the default keymap, not in every
  profile.** The Eclipse profile keeps ⌘D as Eclipse's *Delete Line*, the
  NetBeans 5.5 profile as *Shift Line Left* and the Emacs profile as *kill
  word* (and Ctrl+D as *delete character* on Windows and Linux); the
  IntelliJ profile has ⌘D on macOS and keeps Ctrl+D as *Duplicate Line*
  on Windows and Linux. The gesture's other chord differs by profile too:
  ⌘J (Ctrl+J) in the default, ⌃J (Alt+J) in Eclipse and IntelliJ, and none
  in Emacs and NetBeans 5.5, where Keymap can give it one.
- **⌃\` opens and focuses the Terminal; it does not hide it.** And while
  the Terminal has focus, the keys belong to your shell, so the second
  press reaches the shell rather than taking you back to the editor.
- **`launch.json` is read, and what the debugger cannot honour is
  refused.** The debugger here passes a program, its working folder, its
  `args` (a list of strings), its `env` and `envFile`, and the runtime
  that starts it (`runtimeExecutable` and `runtimeArgs` for Node, `python`
  for Python); for Node it also attaches to a process already running. A
  configuration that sets `postDebugTask`, `restart` or any other field
  it has not been taught is listed but not started: Enter names the
  fields on the status line. Starting the program without them
  would debug something other than what the file says. `args` or
  `runtimeArgs` written as one string (VS Code hands that to a shell) and
  an `env` value of `null` (which unsets a variable) are refused the same
  way, and so are a `compounds` entry, a type with no adapter here (`go`,
  `msedge`, `cppdbg` and the rest), an attach of anything but Node, a
  value only VS Code can supply (`${input:…}`, `${command:…}`), and a
  program, working folder or `envFile` outside the project. Fields that
  only shape what the debugger shows — `skipFiles`, `outFiles`,
  `sourceMaps`, `console`, `justMyCode`, `presentation` — are accepted and
  not applied; the program's output goes to the Output window. Five
  things are worth knowing before you press Enter:
  - **A `preLaunchTask` runs first, and has to succeed.** The task is run
    as Enter on it in Quick Search would run it — the tasks it
    `dependsOn`, its questions, its own Output tab — and the debugger
    starts when it has ended with exit code 0; where VS Code asks
    *Debug Anyway?* after a failed task, here the status line says the
    configuration was not started. A `program` the task builds
    (`dist/server.js`) is looked for after the task, not before. A label
    `tasks.json` does not define, a label two tasks share and the object
    form (`{"type": "npm", "script": "build"}`) are refused by name before
    anything runs. A background task (`"isBackground": true`, a watcher
    that never ends) is waited for until its problem matcher reports a
    finished cycle, then keeps running, and pressing Debug again reuses it;
    one with no matcher that can say when it is ready is refused by name.
  - **An `envFile` that is not there is refused**, where VS Code starts
    the program without it. Its variables are added to the environment
    and an `env` entry wins over the file, as in VS Code. The file is read
    as plain `NAME=value` lines (comment lines, `export`, and one pair of
    quotes around a value are fine); a line VS Code would read
    differently — an escape inside double quotes, a `#` after a value, a
    back-tick, and in a Python configuration an `export` or a `${NAME}` —
    is refused naming the file and the line number, never the value.
  - **`${file}`, `${relativeFile}`, `${fileBasename}`,
    `${fileBasenameNoExtension}`, `${fileExtname}`, `${fileDirname}` and
    the other file variables mean the file of the active editor**: the
    tab with the focus when it is an editor, otherwise the tab showing in
    the editor area — the same file a task's `${file}` means. With no file
    open the configuration is refused naming
    the variable, and a `${file}` outside the project is refused like any
    other program there.
  - **A `runtimeExecutable` is a name or an absolute path.** A name
    (`npm`, `tsx`, `nodemon`) is looked up on your PATH and then in the
    project's `node_modules/.bin`; `${workspaceFolder}/node_modules/.bin/tsx`
    must be there; a relative path is refused, because VS Code would look
    it up as a name. When the runtime is the whole command (`npm run dev`
    with no `program`), the script it starts is debugged as a session of
    its own, listed in the Sessions window.
  - **An attach is to this machine.** `port` (9229 unless written) and an
    `address` of `localhost`, `127.0.0.1` or `::1`; any other address is
    refused, because this is not remote development. If nothing is
    listening the status line says so, and ending the session leaves your
    program running.
- **`tasks.json` is read, and what cannot run as written is refused.**
  A task runs with the tasks it `dependsOn` first (together, or one
  after another with `"dependsOrder": "sequence"`), with `${file}`,
  `${relativeFile}`, `${lineNumber}`, `${selectedText}` and the rest of
  that family filled from the file open in the editor, and with its
  `${input:…}` questions (`promptString`, `pickString`) asked before
  anything starts. The whole run is decided first: if one task of it
  cannot run as written, nothing runs, and Enter says which task and why
  on the status line. That covers a `dependsOn` label the file does not
  define, a dependency that is a background task with no problem matcher
  that can say when it is ready, `${file}` with no file
  open, and a question you cancel. A dependency that fails stops the run
  there. Still refused by name: a value only VS Code can supply
  (`${config:…}`, `${command:…}`, an input of `"type": "command"`), a
  dependency written as an object (`{"type": "npm", …}`) instead of a
  label, a task type an extension provides (`gulp`, `typescript`), and a
  working folder outside the project.
- **Snippets are your repository's, and three things differ.** A choice
  (`${1|a,b|}`) starts as its first option, with no list to pick from; a
  placeholder nested inside another's default becomes part of that
  default; and a snippet whose transform cannot be run safely (a regular
  expression Java cannot compile, or one that could run away) is left out
  and named in the log rather than inserted half done. Typing a prefix
  does not open the list by itself: ⌃Space does. Snippets with no
  `prefix`, user-level snippets and `isFileTemplate` are not read.
  Snippet files are read only for files inside the repository that holds
  them, and a snippet that would insert more than a million characters is
  not inserted.
- **A task's `problemMatcher` is read.** Each run replaces that task's
  previous problems, and a clean run clears them. VS Code's built-in
  matchers work by name (`$tsc`, `$tsc-watch`, `$tsgo-watch`,
  `$eslint-stylish`, `$eslint-compact`, `$jshint`, `$jshint-stylish`,
  `$msCompile`, `$lessCompile`, `$gulp-tsc`, `$go`, `$lessc`), and so do
  `$gcc` and `$rustc` from the C/C++ and rust-analyzer extensions; inline
  matchers and `{"base": "$tsc", …}` work too, multi-line patterns with
  `loop` included, with every `fileLocation` except `"search"`. A matcher
  this IDE does not have, or whose regular expression means something
  different here, does not stop the task: it runs, and the status line
  names the matcher that was not applied, once.
- **Format formats JavaScript and TypeScript with the project's
  Prettier.** Source ▸ Format (⇧⌥F) runs the Prettier your project
  configures, asking for Workspace Trust first when that Prettier is the
  project's own; a project with no Prettier configuration says so on the
  status line rather than leaving the file as it was without a word.
- **Your own settings come across once, when you ask.** **Tools ▸ Import
  VS Code Settings…** (or *import vs code settings* in Quick Search) reads
  your personal VS Code `settings.json` — from VS Code, Insiders or
  VSCodium — and lists each setting it recognises with what it becomes
  here: tab size and spaces, word wrap, rulers, whitespace display,
  trimming on save, Format on Save, the minimap, Sticky Scroll and
  autosave. Settings that mean exactly the same here start checked; the
  near ones say how they differ and start unchecked. Apply writes the
  checked ones and they take effect at once; Cancel writes nothing. The
  editor font is set in the Fonts & Colors settings, and keyboard
  shortcuts are the keymap profiles. Anything else in your file — tokens,
  paths, extension settings — is only counted, never shown or copied.
- **`files.associations` is not read.** The platform decides a file's
  type once and keeps it, so a mapping in `settings.json` could not be
  honoured exactly; a conditional exclude (`"when"`), rulers after the
  first and their colours, and wrapping at a column are not read either.
- **A `"type": "shell"` task runs in the shell VS Code would use.** On
  macOS and Linux that is your `$SHELL` with `-c` (a macOS zsh, bash or
  fish starts as a login shell, `-l`, as VS Code's default profiles do);
  on Windows it is PowerShell, `pwsh` when installed. `options.shell`
  is honoured the VS Code way: name an `executable` and it runs with
  exactly the `args` you give, so a bash needs `"args": ["-c"]`. On
  Windows only PowerShell (args ending in `-Command`) and `cmd.exe`
  (args ending in `/c`) are run; any other shell there is refused by
  name rather than handed a command line quoted by guesswork. A file
  name, the selection or an input answer in a shell task's `command` is
  quoted for that shell, so `"command": "python ${file}"` works for any
  file name, a space or a `$` in it included; in `cmd.exe` a value
  holding `%`, `!`, a double quote or a line break is refused by name,
  because no quoting makes those inert there.
- **The tables above describe the default keymap profile.** In the
  **VS Code** profile (see *The VS Code keymap profile* above) VS Code's
  own chords win wherever this product has the action. The four chords
  at the top of this page (⇧⌘P, ⇧⌘E, ⇧⌘X, ⌃\`) work in every profile. One deliberate exception: in the
  **Eclipse** profile ⇧⌘E stays Eclipse's own *Switch to Editor*, and
  inside the editor ⇧⌘P and ⇧⌘X keep Eclipse's meanings (matching
  brace, upper case) — someone who picked Eclipse expects Eclipse.
- **On Linux, Ctrl+\` opens the Terminal, not a window switcher.** The
  switcher is on Ctrl+Tab. On a desktop that takes Ctrl+Tab for itself
  (KDE, for one), **Window ▸ Documents…** lists the open files instead.
- **The Ctrl+Alt chords can collide with AltGr.** On Windows, keyboard
  layouts that type characters with AltGr (Polish, for one) send
  Ctrl+Alt for it. If Ctrl+Alt+P or Ctrl+Alt+K types a character for you,
  move *Switch Project* or the experiment chords under Keymap.
- **VS Code extensions do not install here.** Language intelligence comes
  from the language servers NMOX knows (the Environment Doctor lists
  what is missing and how to install it), from the editor's own grammars,
  and from plugins built for the NetBeans Platform.
