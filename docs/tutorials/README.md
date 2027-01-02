# NMOX Studio Tutorials

<!-- languages -->
**English** · [Español](README.es.md) · [Français](README.fr.md) · [Deutsch](README.de.md) · [Русский](README.ru.md) · [Українська](README.uk.md) · [Polski](README.pl.md) · [Português (Brasil)](README.pt.md) · [Bahasa Indonesia](README.id.md) · [Filipino](README.tl.md) · [Tiếng Việt](README.vi.md) · [简体中文](README.zh.md) · [हिन्दी](README.hi.md) · [עברית](README.he.md) · [العربية](README.ar.md)
<!-- /languages -->

Short, do-it-yourself walkthroughs for the systems that make NMOX Studio
different from a generic IDE. Each one is a single sitting — open the
window, follow the steps, and you've used the feature for real.

For the wide reference (install, every menu, every safety net) see the
[User Guide](../user-guide.md). For the full device list see
[devices.md](../devices.md).

## The systems

| Tutorial | What you'll do | Opens with |
|----------|----------------|------------|
| [The Task Rack](the-task-rack.md) | Wire a run→monitor patch and watch it fire | ⌘9 / Task Rack tab |
| [Write your own device](your-own-device.md) | Add a rack device with a text editor — no Java, no restart | `~/.nmox/devices.d/` |
| [Workbench](workbench.md) | Use the home base to jump between projects and tools | ⌥⌘0 |
| [Project Studio](project-studio.md) | Scaffold a project and run it with no terminal | Project Studio tab |
| [API Studio](api-studio.md) | Send a request, assert on it, read the security grade | ⌥⌘8 |
| [DB Studio](db-studio.md) | Connect to SQLite and edit a row in the grid | ⌥⌘7 |
| [Contract Studio](contract-studio.md) | Compile, deploy to a local chain, and call a contract | ⌥⌘6 (Web3) |
| [Infra Designer](infra-designer.md) | Draw a droplet + firewall and dry-run the deploy | ⌥⌘9 |
| [Block Studio](block-studio.md) | Build a Web Component from interlocking blocks | ⌥⌘5 |
| [Polyglot editing & debugging](polyglot-editing-and-debugging.md) | Set a breakpoint in a Node app and hit it | open any project |
| [Browser to Source](browser-to-source.md) | Click an element in the page, land in its source, restyle it from DevTools | ⌥⌘4 → DevTools → DOM |
| [The Agent Port (MCP)](agent-port.md) | Point an AI agent at the IDE's live state — read-only by construction | Tools ▸ Agent Port (MCP)… |
| [The Second Week](the-second-week.md) | Commit, review a diff, resolve a conflict, open a pull request and chase a stack trace — git's own steps, in the window you work in | Team ▸ Use NMOX Studio with Git… |
| [The Docker panel](docker-panel.md) | Inspect containers and dockerize a project | Docker tab |
| [The Task Board and sprints](task-board.md) | Run a kanban with a time clock, a one-click standup, and a sprint burndown from one checked-in file | ⌥⌘1 |
| [Show it to a room](show-it-to-a-room.md) | Present, share, and screenshot from inside the IDE — Presentation Mode through Copy Project Tree as Markdown | View ▸ Presentation Mode |
| [KVASIR](kvasir.md) | Ask the AI why a run failed | Rack → KVASIR |
| [A model on your own computer](local-model.md) | Get answers with no account and no key, from a model that runs here | Settings ▸ Rack & Cloud |
| [Explain anything](explain-anything.md) | Use KVASIR's four faces: runs, code, API responses, DB errors | anywhere something fails |
| [Migrating from Postman](migrating-from-postman.md) | Import your collections, HAR captures, and more — secrets go keychain-side | ⌥⌘8 → Import… |
| [Image Kit (Web)](image-kit.md) | Press a project's images: smaller JPEGs, WebP siblings, honest report | File ▸ Add to Project ▸ Image Kit (Web)… |
| [Learning Spaces](learning-spaces.md) | Spin up a guided sandbox with a live REPL | New Learning Space… |
| [Wizards & Kits](wizards-and-kits.md) | Add a PWA, standards files, or classic-web scaffolds | File ▸ Add to Project |

> **A note on the shortcuts.** The studios live on the `⌥⌘` (Option-
> Command) family on macOS — `⌥⌘6`–`⌥⌘9`, `⌥⌘5`, `⌥⌘0` — because the
> plain `⇧⌘` chords are claimed by the platform. On Linux/Windows the
> modifier is `Alt+`; the menus (Window ▸ …) always work regardless.

A first launch shows three tabs — the Welcome, the Task Rack and the
Browser — with Project Studio, the Workbench and the NPM Explorer docked
beside them. Every other window is one chord away and listed in the
Welcome's TOOLING column.
