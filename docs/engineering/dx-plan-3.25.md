# The developer's path: the work order after 3.24.27

Written 2027-01-01, measured at the tree of v3.24.27 (`1726e81ea`). This
is a developer advocate's reading of the product, and it is a work order:
what to do next, in what order, and how each piece is proven. A session
can take one package and finish it without the conversation that produced
it.

It follows [work-order-3.25.md](./work-order-3.25.md). Of that paper's 27
packages 24 are done. The three that are not (P3, U1, U4) wait on a date
or on NetBeans 33, and this paper carries them, so that the older table
owes nothing.

**How to use it.** Read "The reading" and "Rules for whoever executes
this" once. Then take the first package in the status table whose state is
`todo` and whose dependencies are `done`. When a package ends, change its
row in the same commit. The table is the only place the state of this plan
lives.

## The reading

Six readers walked the product on 2027-01-01, each as one kind of
developer: the stranger at the front page, the newcomer in the first hour,
the developer who works with an AI agent, the one who wants to extend the
rack in an evening, the first-time contributor, and the one who has to
report a problem. Each finding below carries the reader's own label:
**measured** (it was run), **verified** (the code says so at the line
given), **read** (followed through the code, the consequence not run),
**guessed**, or **from memory** (a fact about somebody else's product
that nobody looked up). The app was never started for this reading.

**Nobody has arrived yet, and that is the chance.** In fourteen days the
repository had 9 visitors and no referrer. There are 3 stars, no issue of
any state, no discussion, and no pull request by anybody but the
maintainer and a bot. Distribution is the owner's work. What this plan
does is make the path a developer walks on the day the link is posted
hold from the first screen to the first thing they make. The last two
plans made the product safe and true. This one makes it easy to begin
with, easy to show, and easy to answer back to.

**One path, ten places to fall off it.**

| Stage | What a developer meets today | Label | Packages |
|---|---|---|---|
| See it, 90 seconds | What it is and for whom: yes. Why this and not the editor they have: nowhere on the front page. The rack's one idea is a cable, and the first picture shows none. Nothing moves anywhere | verified | E2 |
| Install it | On macOS the first command is an unfamiliar `brew trust`. Every front page says "nothing else to install", and Node is needed for the first project | verified | E1, E3 |
| First project | No starter runs on a machine without tools. "Vanilla Web, no build step" needs npm; "Classic Web, served as-is" needs Python. A missing npm is reported as a failed download | verified | F1, F2 |
| First change seen | After Create no file opens, and nothing says which file to edit or that saving reloads the page | verified | F3 |
| Their own repository | Django, a Python project with `.venv`, Yarn Plug'n'Play and a package of a hoisted workspace are misread, mostly in words that blame the project | read | F4 |
| Their agent | The copied connection stops working at the next start. The dialog says to paste a live token into a file that teams commit. `diagnostics` answers `index.ts:3` with no folder | measured | M1, M2, M3 |
| AI help in the editor | Without a key the refusal comes after the question was typed and points at a device they do not have | verified | M4 |
| Make a device | The saved file does not appear on the shelf. A refused file is told to the log only. `emits` for `emit` loads and the cable is dead | measured | X1 to X4 |
| Change the product | The pull request template asks for a CHANGELOG entry, and every way to write one turns a gate red. There is no small thing to pick up | read | J1, J2 |
| Say what broke | A report made after a crash holds nothing of the crash. If the app does not start there is no door at all | verified | R1, R2 |

**Three judgements that order the work.**

1. **Secrets first, again.** The Agent Port is the part of the product a
   developer in 2027 will try first, and it is the part that can hand a
   token to git and a key to an agent. That is one small package and it
   ships before anything that makes the port more attractive.
2. **The first hour before the front door.** The pictures and the clip
   should show the product a newcomer will actually get. If the door is
   dressed first, it is photographed twice. E1 (true sentences) goes
   early because it only corrects. E2 and E3 (pictures, the clip, the
   release page) come after group F.
3. **The release page is part of the experience.** 46 releases in
   fourteen days, ten of them on one day, three in a row that open with
   a Security section: to a stranger that reads as a product that leaks
   and deletes. Each sentence there is honest. This plan ships as **one
   release for each group**, and a patch at once only for a security
   defect or a loss (rule 4). Nine releases, not forty.

**What this plan does not do.** The freeze in [plan.md](./plan.md)
stands: no new chains, devices, languages, studios, IRC or Block Studio
pieces until a user asks. What this plan adds are doors and words, and
each is named in its package: a line in the wizard that says what a
template needs, static pages served by the app itself, a "New Device…"
entry on the shelf, a notice that offers the report. It sends nothing
anywhere: "no telemetry, no crash reporting" stands as written. The
Agent Port stays read-only, as
[compatibility.md](./compatibility.md) promises. It writes no pitch: the
positioning line is the owner's.

## Status

Sizes: **S** under half a shift, **M** one shift, **L** more than one and
must be sliced. A shift is the house's eight-hour unit of one release.

| Id | Package | Size | Depends on | State |
|---|---|---|---|---|
| L0 | Land this plan, the two answers of 2027-01-01, and a red night lane | S | | done, 3.24.28 |
| M1 | The Agent Port hands no secret on | S | | done, 3.24.28 |
| E1 | Every front page says the same true thing | S | | done, 3.24.28 |
| F1 | A missing tool is said before Create, and again after it is installed | M | | done, 3.24.29 |
| F2 | A first project that runs with nothing installed | M | F1 | done, 3.24.29 |
| F3 | From "created" to "my change is on the page" | M | F1 | done, 3.24.29 |
| F4 | Ordinary repositories are read right, or told why not | L | F1 | done, 3.24.30 |
| F5 | Empty windows and first errors name the next step | S | | done, 3.24.29 |
| M2 | An agent that still works tomorrow and can act on what it is told | M | M1 | done, 3.24.31 |
| M3 | The port speaks the client's version, and every client has a page | M | M2 | done, 3.24.31 |
| M4 | AI help without a key leads to the key, and the local model has a recipe | S | | done, 3.24.31 |
| X1 | The device loop tells the truth: saved, seen, refused in words | M | | done, 3.24.32 |
| X2 | The extender's pages and examples | M | X1 | done, 3.24.32 |
| X3 | The Java path builds from the page alone | M | | done, 3.24.32 |
| X4 | A door in the app: New Device… | S | X1 | done, 3.24.32 |
| E2 | The door shows the product: pictures, a cable, something that moves | L | F3, M2 | done, 3.24.33 |
| E3 | The install line and the release page | M | E1 | done, 3.24.33 |
| E4 | A project to clone for a demo | M | F3 | done, 3.24.33 |
| J1 | A small change gets in without a fight | M | | done, 3.24.34 |
| J2 | The lanes and lists behind the small change | M | J1 | done, 3.24.34 |
| R1 | A report that holds the crash | M | | done, 3.24.35 |
| R2 | "It does not start" has an answer | S | | done, 3.24.35 |
| P3 | The journeys' promotion (carried) | S | ten green nights | todo, 3 of 10 |
| U1 | The platform after RELEASE310 (carried) | L | NetBeans 33 | held, 2026-12-31 |
| U4 | JavaFX after U1 (carried) | M | U1 | held behind U1 |

**Order and releases.** One release per line:

1. L0, M1, E1. Security, privacy and true sentences. Small, and first.
2. F1, F2, F3, F5. The first hour on a bare machine.
3. F4. Real repositories. Its own release because it changes which kind
   of project wins, and that needs the corpus.
4. M2, M3, M4. The agent's day.
5. X1, X2, X3, X4. The extender's evening.
6. E2, E3, E4. The door, photographed after the rooms are in order.
7. J1, J2. The contributor.
8. R1, R2. The report.
9. P3 on the night it comes due (2027-01-08 at the earliest), inside
   whichever release is open.

Groups M, X, J and R do not depend on F and may be taken earlier if a
person arrives and asks for one of them. That is the only reason to
reorder.

## Rules for whoever executes this

These add to CLAUDE.md and CONTRIBUTING.md. The rules of
[work-order-3.25.md](./work-order-3.25.md) stand as written there. What
is new or sharper:

1. **Recon outranks this plan.** Only what is labelled *measured* was
   run. A package starts with a journey or a test that fails for the
   stated reason. If it cannot be made to fail, the plan is wrong:
   correct the package text in the same commit, say what was found, and
   go on.
2. **A fact about somebody else's product is looked up before it is
   printed.** Everything labelled *from memory* below (Claude Code,
   Cursor, VS Code, Codex, Homebrew, the MCP specification) is read in
   that product's current documentation first. The commit names the
   address and the date. What cannot be confirmed is not printed.
3. **A developer-experience proof is one of three things:** a journey on
   the assembled app, a table test over fixtures, or a docs gate that
   reads committed pages. "A stranger understands it" is not a proof an
   agent can give. Where a package asks for a reader, use a fresh agent
   that is given only the page or the picture and one question, record
   its answer in the commit message, and count it as support, not as
   the proof.
4. **One release for each group** of the order above. A patch at once
   only for a security defect or a loss. The release's first paragraph
   says what a developer can now do, before it says what was wrong.
5. **The promises stand.** Nothing is sent: no ping, no count, no crash,
   not even by opt-in. The Agent Port gets no tool that runs, writes or
   stops. A device file that loaded once loads always, so a new check on
   such a file is a note and never a refusal. A tool's answer gains
   optional fields only.
6. **Changed English is changed in fifteen languages in the same
   change,** under `docs/i18n/conventions.md`. Where a package changes a
   page that `TranslatedNewcomerDocsTest` holds, all fifteen pages move.
7. **Pictures come from the staged forge and show nobody's machine.** No
   home path, no real folder list, no real Docker view
   (`DOCKER_HOST=tcp://127.0.0.1:9`), no address, no mail.
8. **Nothing public is written without the owner's yes:** no issue, no
   discussion, no new repository, no package on a public registry, no
   repository setting. A package that needs one prepares the text as a
   file and names it under "Decisions for the owner".
9. **On the owner's Mac** nothing is downloaded or installed, every
   probe and Maven run goes under `env -i`, real tools run only under
   `sandbox-exec` with the network denied, and a walk removes its own
   grants. The Homebrew check of E3 and every "clean machine" proof run
   on a GitHub runner, never here.
10. **The review limit agreed with the owner stands:** one independent
    review per unit, its probes run again on the fixes, an open serious
    problem goes to the owner, the rest to the ledger.
11. **A sentence on the front page is changed only to become true, or
    moved.** E2 may move sentences the owner already published (the
    questions page's three reasons). It writes no new claim.
12. **Numbers.** The next version number comes from the CHANGELOG head.
    The next free ledger number is 191.

## L. The record

### L0. Land this plan, the two answers of 2027-01-01, and a red night lane

**Do.**
- Link this file from `docs/engineering/README.md` (line 47 names the
  last one), name it in `plan.md` under "What is next" (line 42) and in
  CLAUDE.md's document list (line 372) as the work order. The last one
  stays linked as "the work order before it".
- In `work-order-3.25.md` change nothing but its three open rows: each
  says "carried by dx-plan-3.25.md".
- **The owner answered two questions on 2027-01-01.** Write both where
  the question stands, so that nobody asks again:
  - Ledger 142 and decision 11 of the last work order: *DB Studio does
    not insist on TLS. As a tool it does what the developer tells it.*
    The defaults stay. The setting's words must stay true (T3 did that).
    The general rule goes into `plan.md`'s laws in one line: the product
    offers a choice and says what it does; it does not overrule the
    developer.
  - Ledger 86b and decision 6: *yes, the certificate will be bought, not
    yet.* It is no longer an open question. It waits for the purchase;
    when the owner says ready, look up the offers and prices then and
    finish the signing step.
- `product-plan-3.14.md` line 106 says the one feature list is not done.
  (It was, in 3.15.0.)
  It was done in 3.24.14.
- Two promises of older plans stand in no ledger row. Give each a
  number: results spoken aloud to a screen reader (`dx-plan-3.4.md`,
  line 201; JDK 25 has no call for it), and the larger cap for Go to
  Symbol that was "still to measure" (`dx-plan-3.3.md`, line 87).
- **The live lane is red.** The `llama-server` row failed on 2027-01-01
  with `LIVE llama-server: server=unknown` before any test ran: the
  script found no version in the output of a floating image tag
  (`scripts/live.sh`, lines 47, 126 to 130, 158). Pin the tag or read
  the version another way. That the output changed is a guess; look at
  the run's log first.
- The held condition "a visitor from another language" was looked at:
  the Chinese user guide had one visitor in fourteen days, with no
  referrer. One view is not a reader. The fourteen translated guides
  stay held; the condition is now written as a number (see "Held").

**Proof.** The document gates and the generated tables are green after
`-Dnmox.docs.write=true`. The next nightly `LIVE llama-server` line
names a version.

## M. The developer's agent

The honest sentence for this group, and the one to print: *connecting an
agent to the IDE gives it eyes, not hands.* Short paths below: `MCP` is
`rack/src/main/java/org/nmox/studio/rack/mcp`, `ENG` is `.../rack/engine`,
`TUT` is `docs/tutorials/agent-port.md`.

### M1. The Agent Port hands no secret on

What was measured, on the classes of `rack/target` with a scratch home:

- `search_text` returned lines from `.mcp.json`, `.envrc`, `.dev.vars`,
  `terraform.tfvars`, `service-account.json`, `local.settings.json` and
  `.claude.json`. It skipped `.env`, `app.env` and `.npmrc` rightly. The
  list is `TextSearch.SECRET_NAMES` (`MCP/TextSearch.java`, lines 41 to
  47). The user guide (lines 840 to 842) says "`.env` files,
  package-manager rc files and private keys are never searched", and a
  reader hears "my secrets are safe".
- The dialog and five pages say "Paste this into a `.mcp.json`"
  (`AgentPortAction.java`, line 49; `TUT`, line 38; `user-guide.md`,
  line 836; `kitchen-sink.md`, line 553; `demo-script.md`, line 223). A
  `.mcp.json` at a project root is the file teams share through git
  (*from memory*; rule 2). With Keep on, the token is durable. No page
  warns.
- Read, not run: a run's raw output goes to the agent's log stream
  without `SecretShapes` (`MCP/AgentPort.java`, lines 223 to 224;
  `McpSubscriptions.java`, lines 397 to 406), and so does the command
  text in `run_history` (`McpTools.java`, lines 488 to 499). Only
  `last_failure` is masked. KVASIR masks a key in a command; the port
  next door does not. Same data, two laws.

**Do.**
- Add the measured names to the secret names, and think in classes, not
  in the seven that were tried: files of tools that hold tokens by
  design (`.mcp.json`, `.claude.json`, `.envrc`, `.dev.vars`,
  `*.tfvars`, `*.auto.tfvars`, `terraform.tfstate`, `local.settings.json`,
  `service-account*.json`, `.cursor/mcp.json`, `.vscode/mcp.json`). The
  `diagnostics` filter uses the same list (`McpTools.java`, line 614),
  so it follows.
- Run `core.secrets.SecretShapes` over each stream as one text before a
  line goes to `notifications/message`, and over the command in
  `run_history`. The law is the one KVASIR already answers to.
- The dialog leads with the line for the client's own command, and
  beside every JSON block, in the window and on each page, stands: this
  holds a secret; do not commit it.
- The user guide's sentence says what is skipped as a list that a gate
  reads from `SECRET_NAMES`, so the page cannot fall behind the code.

**Proof.** `TextSearchTest` rows for each name, each failing first. A
test prints a key-shaped string from a run and reads it masked in the
log stream and in `run_history`. A docs gate: every page that names
`.mcp.json` carries the warning in the same section.

### M2. An agent that still works tomorrow and can act on what it is told

| What a developer meets | Where | Label | What to do |
|---|---|---|---|
| "It worked. Next morning the agent cannot connect." Every start takes a new port and token. Keep is unticked, sits below the copy buttons, and the toast says "run it once" | `MCP/AgentPort.java` 78 to 81; `AgentPortKeep.java` 87; `AgentPortAction.java` 60; `TUT` 45 to 52 | verified | On Copy, offer Keep and "start with the IDE" together, or say beside the button "works until NMOX Studio quits". The tutorial explains Keep before the copy |
| A second `claude mcp add` of the same name is refused, and its scope is the folder it ran in | nowhere on our pages | from memory | Look it up (rule 2); print the remove-then-add line and the folder |
| `diagnostics` cannot be acted on: eight errors in eight `src/index.ts` came back as five findings all named `index.ts`, no path, no column. The `file` filter matches a full path the agent is never shown | `MCP/McpTools.java` 616, 623 to 629 | measured | A project-relative `path`, `column`, and an optional `limit`. Additions only |
| "I asked the agent to run the tests, then for the last failure: `failed: false`." The port knows only runs the IDE started | all `RackBus.publish` calls are in `ENG/CommandExecutor.java` | verified | Say it in the tool descriptions and the tutorial |
| `last_failure` and `run_history` name no project; one recorder serves the whole app | `FlightRecorder.java` 88; `McpTools.java` 590 to 603 | read | An optional `project` field, carried by the recorder |
| There is no tool to open a file at a line, but `nmox file:line` does it from the agent's own shell | `McpProtocol` `instructions` | verified | Say so in the server's `instructions` |
| A stale token gets an empty 401; any `Origin` gets an empty 403 | measured | measured | A one-line body that says which it is. Nothing about the token's value |
| Small and wrong: the demo script says press **Start** (there is no such button); the user guide (835) and the Meridian story (169 to 170) never mention Keep | `AgentPortAction.java` 199 to 205 | verified | Correct the three |

**Proof.** A journey `agent-tomorrow`: open the port, copy, quit, start,
and `ping` with the **same** address and token. `McpToolsTest` with two
files of one name: the answer's path opens the right one. A test that
changes the project and reads the `project` field. A gate on the tool
descriptions' words.

### M3. The port speaks the client's version, and every client has a page

- **Measured:** asked for 2024-11-05, 2025-03-26, 2025-11-25 or
  2099-01-01, the server answers `2025-06-18` every time
  (`McpProtocol.java`, line 24), and ignores the `MCP-Protocol-Version`
  header. A client may hang up on a version it does not know, so an
  older client is at risk as much as a newer one.
- **Verified:** README and docs name no client but Claude Code. One
  generic JSON block serves everybody. *From memory:* Cursor takes that
  block in `.cursor/mcp.json`; VS Code wants `servers`, not
  `mcpServers`, in `.vscode/mcp.json`; Codex wants TOML. A client that
  speaks stdio only cannot connect; no bridge ships.
- `scripts/agent-port-walk.mjs` pins the official client at major 1 and
  no workflow runs it.

**Do.**
- Read the current specification's version handshake first (rule 2).
  Negotiate among the versions the code really supports; say in
  `compatibility.md` which they are.
- One table in the tutorial: client, its file, its block. Each row is
  checked against that client's documentation, with the address and the
  date beside it. A client whose form cannot be confirmed is left out.
- A chooser in the window that copies the right form for the chosen
  client. It holds the same warning as M1.
- Run the walk script in the nightly lane against the current official
  client and print the client's version.

**Proof.** A protocol test per supported version and one for an unknown
version. The nightly walk's line. The docs table's dates.

**As built.** Looked up on 2027-01-01, and some of the above is wrong. VS Code calls
`.vscode/mcp.json` deprecated for new configurations; the entry goes into
`~/.copilot/mcp-config.json`. Cursor's and Windsurf's pages lead to pages that no
longer name them, so both are left out. The version 2024-11-05 used another
transport, which this server never had, so it is not among the three. A revision
of 2026-07-28 has no handshake; ledger 197. The walk runs as the journey
`agent-client`, with the client of the handshake and the newer one.

### M4. AI help without a key leads to the key, and the local model has a recipe

- Verified: select code, Ask KVASIR About Selection, type the question,
  OK, and only then "No API key for Claude…" (`ENG/KvasirClient.java`,
  lines 259 to 262; the check runs after the question,
  `AskKvasirAction.java`, lines 83 to 98). Options ▸ Rack & Cloud picks
  the provider but has no key field
  (`RackOptionsPanelController.java`, lines 43, 328 to 330). An editor
  user must mount a rack device to type a key.
- The questions page (lines 155 to 158) says the product "has not yet
  been run against" Ollama or LM Studio. The live lane has run Ollama
  and llama.cpp every night since 3.24.16. LM Studio has no row.
- No page walks the local path from install to the first answer.

**Do.**
- Check for the key before the question is asked. The refusal, in the
  editor and in Options, opens the existing key form
  (`KvasirDevice.java`, line 819). A question already typed survives.
- One recipe page: start a local server, pull a model, the address, the
  model's name as the server lists it, Test Connection, EXPLAIN. The
  questions page names the last green live run, and says of LM Studio
  what is true.
- The guide says that an app started from the Dock does not see a
  shell's variables, if that is confirmed (*from memory*).
- **Not here:** new model ids. The Gemini pair is the oldest of the
  three and its default was due to be rerouted on 2026-12-01 by the
  code's own comment (`ENG/KvasirProvider.java`, lines 53 to 89; ledger
  143). It needs one paid answer per id and waits on credit, which is
  the owner's.

**Proof.** A UI test: no key, Ask, one click reaches the key field, and
the typed question is still there. The recipe's commands are run once on
a runner in the live lane.

**As built.** The sentence about the Dock and a shell's variables is not in the
guide: no page of Apple's that says it was found. With the key form in the editor
and in the settings, fewer people need the variable. The recipe's commands are
those of the live lane, with a larger model for Ollama.

## E. The front door

### E1. Every front page says the same true thing

All S, all corrections. Rule 11 applies.

| What a stranger reads | Where | What is true |
|---|---|---|
| "nothing else to install" | `README.md` 28; `docs/quickstart.md` 36; the release page; the site | JavaScript projects need Node and npm. Only `INSTALL.md` (36, 176) says so. Until F2 ships, say it in one line on each; after F2, say which starters need nothing |
| The first picture of "A Day at Meridian", which the site links twice | `docs/images/story-01-welcome.png`, used at `docs/a-day-at-meridian.md` 16 | **Checked by the planner:** it shows `/Users/david/NMOX`, about twenty of the maintainer's folders and a night report's file name. It also teaches `⇧⌘E` for New Experiment, which is `⌥⌘K` now (`MainWindow.java`, line 56). Replace it from the forge in this release. Part of ledger 148 |
| "Quitting ends what the app started." / "Quit leaves zero orphan processes" / "guaranteed and tested" | site law 5; `docs/tour.md` 317; `docs/features.md` 724 | The README's careful sentence, which 3.24.25 wrote: "except a background child that had already left its script" |
| Secrets: Windows only | site law 2; the tour | Windows and a Linux without a keychain |
| The outline serves 58 types | `docs/tour.md` 46; `docs/user-guide.md` 874, 886 | 64 are registered |
| "a **folder** in `~/.nmox/templates.d/` is a new project template" | `docs/faq.md` 167 to 168 | One JSON **file**. A folder there is ignored without a word (measured) |
| "You cannot ship a process that bypasses Workspace Trust" | `docs/device-spi.md`, first paragraph; the example's README | True of a JSON device and of `DeviceServices.exec`. A plugin is ordinary Java in the same process and can start anything. Say: install a plugin only from people you trust. `SECURITY.md` gets its line on plugins |
| The demo script is "true of 2.93.0" | `docs/demo-script.md` | Walk it on the assembled app and correct it, or say at its top which beats were walked on which release |

**Do also.** Put the site's laws, the tour and the feature page's
promise sentences into `promises.txt` beside the README's rows, so that
the next correction cannot miss them.

**Proof.** `PromisesLedgerTest` with the new rows. A gate: a page that
says "nothing else to install" names Node in the same section. The
replaced picture shows a staged home.

### E2. The door shows the product: pictures, a cable, something that moves

After F3 and M2, so that what is photographed is what a newcomer gets.

- **The editor picture is eight lines of jQuery**
  (`ui/src/main/release/website/shots/editor.png`, staged from
  `classicSite` at `DocsShots.java`, lines 507 and 585). H3 of the last
  order asked for "the editor on real code" and did the rack half.
  Stage a TypeScript or Angular component with a completion or a
  squiggle, and the page beside it.
- **The picture of the one unique idea is last.** The hero shows five
  faceplates and no cable under a caption about cables.
  `docs/images/rack-rear.png` (six cables, a server running) sits in
  the README's last row and is not on the site. Put it on the first
  screen of both.
- **Nothing moves.** No GIF or clip is in the repository or linked. Let
  the forge make a silent clip of 15 to 20 seconds from staged frames:
  TEST is pressed, it fails, the cable lights, the page appears. Beat 4
  of the demo script is the storyboard. It needs no AI key if the cable
  is VERITAS OK to SURGE RUN. A runner may install what encodes it.
- **Why this and not the editor I have** is answered best on the
  questions page ("Three things are different, and if none of them
  matters to you, stay where you are") and nowhere on the front page.
  Move those three reasons under the README's first paragraph and onto
  the site. No new claim (rule 11). A table that names other editors is
  the owner's (decision 15).
- **The quickstart never plugs a cable.** Add one step of a minute:
  open the Task Rack, turn it round, cable OK to RUN, press TEST.
- **Old pictures.** The tour's and the guide's pictures of July
  (`debug-javascript`, `infra-designer`, `quick-search`,
  `docker-panel`) show the older layout; `docs/images/tabs/` has newer
  ones of two of them. `debug-chrome.png` shows no hit breakpoint. In
  `debug-javascript.png` the paused line is light text on light green:
  forge the scene again and look. If it is still unreadable it is a
  defect of the product, with a ledger number, not of the picture.
- **The card.** `og:image` is 1200 by 838; large cards are cut at about
  1.91 to 1 (*guessed*). Make one of 1200 by 630 with the cables.
- **Words that spend the first screen** and may go: "The one list of
  everything is Features, below."; the site's "This page is being
  served to you by the app itself" in the hero; device names before any
  is explained; "a gate holds that" where "a test fails the build
  otherwise" says it to a stranger.

**Proof.** A journey drives exactly the quickstart's steps and sees
SURGE start. A gate: no picture linked from the README, the site or the
newcomer pages is older than a date in a list, and none holds a home
path (the forge's own staging proves the second). The reader of rule 3,
given only the first screen, says what the cables do.

### E3. The install line and the release page

- **The install may be one line on macOS.** Every page opens with
  `brew trust --cask …` (`README.md` 22, 145; `quickstart.md` 17;
  `user-guide.md` 41; `tour.md` 322; `docs/README.md` 96; the site's
  copy button). Homebrew's own source, read at 7.0.25
  (`cmd/install.rb`, lines 492 to 495), trusts a fully named cask
  during `brew install user/tap/name`. **Read, not run.** The release
  page already gives the one line. On a clean macOS runner, run the one
  line without trust, with and without a terminal. If it works, drop
  the first line everywhere, in fifteen languages and in the site's
  `site.hero.note*`. If it does not, the release page is the one to
  mend.
- **The release page is often the first page seen,** and it reads as an
  incident log. `release-notes.sh` prints one constant paragraph first:
  what NMOX Studio is, one picture, a link to what is new. Rule 4 does
  the rest.
- **What is new,** one screen per minor version, by what a person can
  now do: `docs/whats-new.md`, linked from the README and the site in
  place of the raw changelog. Only 3.24.0 and 3.24.14 of the 28
  releases of 3.24 have an "Added" section; the page is short.
- **Where the download happens:** the release page says "More info,
  then Run anyway" for SmartScreen, and names Intel Macs and arm64
  Linux as the portable zip's, with what they lose (the Browser without
  JavaFX, no bundled TypeScript).
- Small: the README's sizes are "release 3.24.8's"; write them at
  release from `scripts/footprint.sh report`, or say "about". The
  site's links go to English pages in every language though fifteen
  exist.

**Proof.** The Installed boot workflow installs with exactly the line
the README prints. A test on `release-notes.sh`'s output. The reader of
rule 3, given only `releases/latest`, says what the product is.

### E4. A project to clone for a demo

The demo script needs the wizard, an install, a language server, a key
and a planted failing test before minute zero. Prepare
`examples/demo-shop/`: a small TypeScript shop, one failing test, a
committed `.nmoxrack.json` with the cables in place, so that opening it
also shows Workspace Trust. A gate loads its rack. Whether it becomes a
public repository of its own is decision 14.

**Proof.** A journey opens the folder, answers the trust question,
presses TEST and sees the cable's target start.

## F. The first hour

Short paths: `RK` is `rack/src/main/java/org/nmox/studio/rack`, `NPM` is
`tools/src/main/java/org/nmox/studio/tools/npm`, `UI` is
`ui/src/main/java/org/nmox/studio/ui`, `CORE` is
`core/src/main/java/org/nmox/studio/core`. Everything in this group was
read in the source; nothing was run.

The path today: Welcome ▸ New Project… ▸ Vanilla Web preselected, "Run
npm install after creating" ticked ▸ Create ▸ wait ▸ ▶ ▸ the page opens
in the Browser ▸ find a file to edit yourself ▸ save. What the person
must already know: that Node is needed, which file to open, and that
saving is enough.

### F1. A missing tool is said before Create, and again after it is installed

| What a newcomer meets | Where | What to do |
|---|---|---|
| "I chose the first template and got an install error." The dialog checks nothing before Create. "Run npm install" is shown for Go and Python too | `RK/projectstudio/NewProjectDialog.java` | The line New Learning Space already has: "requires Node — ✓ found" or "✗ not found · <command for this system>" (`UI/actions/NewLearningSpaceAction.java`, lines 65 to 68), in New Project and New Experiment. Hide the npm box where there is no `package.json` |
| No npm and no network get one dialog: "install didn't finish … only the dependency download failed". Output says "NPM NOT FOUND — install it": npm is not a thing one installs, Node.js is | `NewProjectDialog.java` 64; `RK/engine/CommandExecutor.java` 363; `UI/actions/NewExperimentAction.java` 67 | Three endings: no tool (Node.js, the command for this system, Try again), no network (npm's ENOTFOUND, ETIMEDOUT and proxy errors get a sentence of ours), other. The same dialog for an experiment |
| On Windows, Environment Doctor answers a missing node with `brew install node`. 57 lines say "brew", and the file asks nowhere which system it is on. The Doctor is the named next step of three failures | `RK/projectstudio/EnvironmentDoctor.java` 30 to 60; `UI/actions/EnvironmentDoctorAction.java` 128; also NPM Explorer, "Node too old", `GitPullRequests`, Image Kit, and five language servers in `LanguageServerCatalog.java` 128 to 146 | One table of install hints by system, used by all of these. The learning catalogue already holds mac, linux and windows commands for many of the same tools. The Doctor lists what the open project needs first |
| "I installed Node as you told me, pressed Run, same error." A miss is remembered for the session; only two callers clear it | `CORE/process/ToolLocator.java` 55 to 75, 298 to 309; cleared at `LanguageServerInstaller` 98 and `DapDebugAction` 403 | Forget misses on ▶, on Install and on each Doctor run. Where a restart is really needed (a Mac app from the Dock does not see a new PATH entry; Windows not traced) say it |

An install hint in the catalogue is a program and is run two ways
(CLAUDE.md, RUN). The one table answers that law.

**Proof.** Journey `no-tools`: a PATH without node; New Project; the
dialog says so before Create; then node appears and Run is pressed
again **in the same session**; the page is fetched from outside. A
second run with a registry address that does not answer covers "no
network". A gate renders every hint for Windows and Linux and fails on
"brew". A unit test: miss, create the file, ask again, found.

### F2. A first project that runs with nothing installed

"Classic Web … served as-is" runs `python3 -u -m http.server`
(`NPM/WebProjectCommands.java`, line 181; `RK/devices/RunDevice.java`,
line 264). "Vanilla Web: no build step" runs `http-server` from npm
(`RK/projectstudio/ProjectTemplates.java`, lines 91 to 107). The
template that should need least fails on a bare machine, and the app
already holds two Java servers of its own (`UI/site/SiteServer.java`,
line 29; `RK/blockstudio/BlockPreviewServer.java`, line 25).

**Do.**
- Serve a static folder from the app: Run in a folder with an
  `index.html` and no script of its own starts the built-in server.
  It binds loopback, serves only the project's folder, follows no link
  out of it, and is a row of the spawn and connection ledgers like any
  other starter (it opens a port: the FAQ's network part is told).
- Classic Web uses it. Decide by the corpus whether Vanilla Web does
  too, or whether a sixteenth starter "Plain page, nothing to install"
  stands first in the wizard. Either way **the preselected template
  runs on a machine with no tools.**
- Trust: serving files runs no project code. Say so in the row of the
  ledger, and prove it (a FENCE is proven by a request that fails
  against it).
- After this, E1's sentence becomes: "Nothing else to install for a
  plain page. JavaScript projects need Node."

**Proof.** Journey: an empty tool PATH; the preselected template ▸
Create ▸ Run ▸ the page is fetched from outside. A table test: every
template names its tools, compared with the command Run builds. A
request for a file outside the folder, and one through a link, are
refused.

### F3. From "created" to "my change is on the page"

- After Create no file opens; Project Studio comes forward
  (`UI/actions/NewProjectAction.java`, end). The text that is missing
  exists: `RK/projectstudio/ExperimentGuide.java` has, for each
  template, the file to edit, what to change and what will be seen.
  Only experiments get it, and parts are out of date (for Vanilla it
  says "reload the Browser tab", but the Browser reloads by itself:
  `UI/browser/fx/FxBrowserPanel.java`, `RELOAD_EXTS`).
- First Steps (`UI/gettingstarted/GettingStarted.java`, lines 15 to 26)
  starts with Open Folder…, not New Project, has no "see your change"
  step, and stays until an AI question was asked and the agent port
  was used.
- Welcome's three "New …" links are not told apart: `actionLink` sets
  no tooltip (`UI/MainWindow.java`, line 387).
- **The rack's one payoff gesture opens the wrong browser too early.**
  SURGE announces on its first output line with a guessed address
  (`RK/devices/DevServerDevice.java`, lines 125 to 133). With npm that
  line is npm's echo of the script, before the server listens. READY
  fires once per run (`CommandDevice.java`, lines 769 to 773), so the
  real address never opens. SCOPE's target is the system browser by
  default (`RK/devices/BrowserDevice.java`, line 42), so ▶ opens the
  in-app Browser and the rack opens another. A test pins the first
  line on purpose (`FrameworkDeviceTest`, `devServerReadyOnFirstLine`).
  AUTO also runs a fixed `npm run dev` in pnpm and yarn projects
  (`DevServerDevice.java`, line 109). **The race itself was not run.**

**Do.**
- After Create, open the file to edit and show one line: "Press ▶, then
  change the heading and save." Reuse `ExperimentGuide`, corrected.
- First Steps: 1 New Project, 2 Run, 3 change and save. The AI and
  agent steps stand below as optional and do not hold the list open.
- One line under each of Welcome's start links.
- SURGE announces a printed address, and falls back after a few seconds
  only if the port answers. The starter racks set SCOPE to the in-app
  Browser. The package manager comes from `ProjectInspector`. The
  pinned test changes with its reason.

**Proof.** Journey `saved-and-seen`: New Project ▸ Run ▸ the page in
the in-app Browser ▸ change the heading ▸ save ▸ the Browser shows it.
It is the product's first promise and no test names it today. A test
that every template opens an existing edit file. A server that prints
two lines, waits three seconds and then listens on another port: one
open, the right address.

### F4. Ordinary repositories are read right, or told why not

| Opened | What happens today | Where | Label | Size |
|---|---|---|---|---|
| Django | "Run starts main.py, app.py or src/main.py, and this project has none of the three." `manage.py` is unknown to Run, though the database device uses it | `RK/devices/RunEntry.java` 18; `DatabaseDevice` 116, 148 | verified | M |
| Django with `frontend/package.json` | Run starts the frontend: kinds go in enum order over the root and one level down, NODE before PYTHON | `RK/devices/ProjectInspector.java` 243 to 253 | read | M; it changes which kind wins |
| Any Python with `.venv` | The system `python3` runs it: "No module named django" | no "venv" in rack devices or `NPM` | verified | M |
| Go with `cmd/<name>/main.go` | `go run .` fails in Go's own words | `WebProjectCommands` 47; `RunDevice` 210 | read | S |
| Yarn Plug'n'Play | Run refused for ever: "dependencies that aren't installed", because there is no `node_modules` | `NPM/InstallGuard.java` 50 to 62 | read | S |
| One package of a hoisted workspace | The same refusal; its packages are in the root's `node_modules` | same | read | S |
| A monorepo whose root has no script | "no dev, start or serve script". WAYPOINT reads workspaces but must be found on the shelf first | `RK/devices/Workspaces.java` | verified | M: "this is a workspace: choose a package" |
| Next.js, Nuxt, Astro, SvelteKit | Run works; the starter rack is the generic node one though a device for the framework exists | `RK/projectstudio/StarterRacks.java` 302 to 313 | verified | S |
| A downloaded folder that is no git repository | The rack is at rest with one status line and no click that asks for trust (ledger 147) | ledger | open | S |
| Angular on an old Node | A language server four majors behind, and nothing says why (ledger 140) | ledger | open | S: say it |

Slice it: the refusals that are wrong (Plug'n'Play, hoisted) first; then
Python (`manage.py`, `.venv`); then which kind wins, with the project
file corpus run before and after. Ledger 82 (an Angular template not
named `*.component.html`) stays in the ledger: it is larger than a row.

**What recon corrected.** The notice that asks for trust existed since
3.17.0, and only for a rack with switches left off. A kind has no order of
its own to change: what decides now is whether the manifest lies in the
folder itself, and the frontend runs where the folder's own kind has nothing
to run. The install offered for a package was made in the package, which
leaves the next one without its packages; it is made in the workspace.

**Proof.** A table test over small fixtures of these shapes asserting
Run's command and its words (`RealRepositoriesTest`). Journey `real-repository`: File ▸ Open
Folder… on a Django-with-frontend fixture and a workspace fixture: the
trust question, the install balloon, Run, and the right server answers.

### F5. Empty windows and first errors name the next step

- "Aim a project to list its tests." and "No project aimed — aim the
  rack at a Foundry or Hardhat project first": "aim" is house language.
  Say "open", and give both an Open Folder… link.
- API Studio's sample request goes to `http://localhost:3000/health`, a
  server the person does not have (`ApiModel.java`, lines 397 to 403).
  Say that it expects one.
- The Task Board, NPM Explorer ("(none installed)", Install grey) and
  Project Studio ("(no manifest yet)") name no next step.
- Port in use has a good sentence in Output only, and points to SONAR,
  which is on no starter rack (`CommandExecutor.java`, line 500). A
  balloon with "Show who owns it" that opens the scan.
- The empty rack's hint is white at alpha 30 of 255 on near-black
  (`RackPanel.java`, line 940) and almost unreadable in the project's
  own picture. Give it the contrast the other hints have.
- No failure message of Run or the wizard names KVASIR, and it needs a
  key. Leave it so: do not push AI in the first hour.

**Proof.** A gate reads the empty-state keys of every bundle for "aim".
A contrast test on the hint's colours. A unit test on the balloon.

## X. The extender's evening

The loop to hold: a developer writes one JSON file and has a device on
the rack. All 24 device examples in the docs and the template example
load (measured, headless, on classes compiled from this tree). What
fails is everything around the file.

### X1. The device loop tells the truth: saved, seen, refused in words

- **"I saved the file and nothing appeared."** The shelf is read once,
  when the panel is built (`rack/.../ui/PalettePanel.java`, line 94),
  and again only when somebody types in its search field (lines 124 to
  127). The window opens at startup. **Measured:** a file saved with
  the shelf open was not there five seconds later, and was there after
  one letter in the search field; a file then broken kept its card, and
  the card still mounted. The tutorial's steps 3 and 6,
  `docs/device-files.md` and `examples/devices.d/README.md` ("within a
  second") all say otherwise.
- **"My device is just not there, and nobody tells me why."** A refusal
  is `LOG.log(WARNING)` and nothing else (`UserDevices.java`, lines
  115, 121, 161; `DeviceCatalog.java`, line 98). A template's refusal,
  a learning space's and a doctor probe's all speak. The reasons exist
  and are good: `button "GO" refers to {{target}}, which no knob
  declares`. This is the house law "refusals speak", broken at the
  headline extension.
- **"It loaded, but the cable does nothing."** Measured, one change at
  a time: `emits` for `emit` loads and DONE never fires; `triger` loads
  and GO does nothing; `color` for `accent` loads in default green; two
  buttons on one `trigger` load and the last wins; text after the
  closing brace loads. `DeviceFile.read` never looks at unknown keys
  (`DeviceFile.java`, lines 212 to 425).

**Do.**
- The shelf reads again when its window is shown or activated, or
  watches the folder (the rack has a `FileWatcher`). Not on the event
  thread.
- A file that could not be read is a row on the shelf: the file, the
  reason, Open File. A mended file removes it.
- An unknown key is a **note**, never a refusal (rule 5): "unknown key
  `emits`; did you mean `emit`?", shown in the same place.
- A JSON Schema for the device file and for the template file, so that
  an editor helps too. A test holds each schema against every frozen
  example.
- The pages say what is true of a device already on the rack: it keeps
  the old file's behaviour until it is removed and added again
  (`DeviceCatalog.create()`, lines 303 to 318; read, not run).

**Proof.** A test builds the panel, writes a file, activates the window
without typing and finds the card; the same for a broken file. Each row
of the typo table gives a note naming the key, and every frozen example
still loads without one.

### X2. The extender's pages and examples

- The reference's first device says "Patch DONE onward" and declares no
  port (`docs/device-files.md`, "The shortest device that works";
  repeated in `kitchen-sink.md`). Give it the port.
- Rules met only by hitting them: `&`, `>` and `<` are refused in every
  argument (`DeviceFile.java`, lines 42, 372), so
  `http://localhost:3000/?a=1&b=2` is refused though no shell is
  involved; `start` or `serve` as an IN needs a `stop` IN; eight ports
  a side. One table of refusals on the page, each row read by a test.
  Whether `&` may pass after the first argument is a ledger line, not
  this package.
- Three pages offer the Java SPI for "custom painting";
  `device-spi.md` says extensions cannot paint. Say the second
  everywhere.
- `docs/project-templates.md`: "Declaration order is generation order"
  is false (measured); a path through `.git` refuses the whole
  template and is in no rule. A template may carry its own
  `.nmoxrack.json`, so a new project opens wired: write that down.
- **Examples a newcomer would look for and does not find:**
  `docker compose` up and down, a database migration, a `make` target
  with a knob, Terraform plan. And there is **no example template of
  any kind**. Add four device files and two template files, in a folder
  that is not bundled, under the existing `ExampleDevicesGateTest` and
  a sibling for templates. All six shipped examples are already on
  every shelf, so the tutorial has nothing to drop in and see appear;
  these are that.
- **Sharing.** Racks have Share, Import, a gallery and a documented
  pull request path. Devices and templates have nothing, and no page
  links the Show and tell form that already names them
  (`.github/DISCUSSION_TEMPLATE/show-and-tell.yml`). A "Share it"
  section on both pages. `examples/devices.d` becomes the accepted
  place, with steps like the racks have.
- **A rack with your own device travels broken and the sender is not
  told.** The Share dialog (`sharing/ShareDialog.java`, lines 33 to 47)
  says nothing; the receiver reads "Not in this install" with no hint
  where to get it. One sentence for the sender that names the devices
  which will stay behind.
- What somebody with an NBM can and cannot do, as one table on
  `device-spi.md`: add by hand (yes, with the platform's warning);
  their own update centre (yes); our update centre (no: every entry is
  signed by the release's certificate); automatic updates (their own
  `updates.xml`; show how one is made).

**Proof.** A docs test runs the template page's example, as devices
have (`DeviceFileDocsTest`). A check that jack names in a `usage` text
are declared. Sharing a rack with a `com.example.*` device names it to
the sender.

### X3. The Java path builds from the page alone

- `docs/device-spi.md` shows a dependency on
  `org.nmox:NMOX-Studio-core:1.0-SNAPSHOT` and does not say it is
  published nowhere. Only the example's README says to clone the
  product and `mvn -pl core -am install` with JDK 25.
- The page's promise that the loader refuses "installs too old for
  you" does not hold from a checkout: the tree says
  `<spec.version>1.95.0` (`pom.xml`, line 606) and the real number is
  written only in the release build (`release.yml`, line 110). A
  plugin built as documented asks for core above 1.95.0 and loads in
  any later install. Verified in the files; no NBM was built.
- The snippet says `RELEASE300` (the product is on `RELEASE310`) and
  "the built-in 51" (there are 53).
- `NMOX-Studio-sample/` is in the root build and has no Java source at
  all: a manifest, a bundle of commented keys from 2024, one test.
  CONTRIBUTING and CLAUDE.md call it the module template. A newcomer
  opens it first, by its name.
- `examples/uptime-device/` is the real sample. It compiles against
  today's core (measured with javac). **No build or workflow compiles
  it,** so a change of the SPI could break it in silence. It runs
  `uptime`, which Windows does not have.
- No page says how to run the IDE with your module while developing.

**Do.**
- Remove the fossil from the build and the tree, or replace it by a
  pointer to the example. CLAUDE.md's module list and CONTRIBUTING
  follow.
- CI packages `examples/uptime-device` against the core it just built,
  and reads the NBM's manifest for the release it asks for. The example
  picks a command that exists on three systems.
- Document the path that needs no registry: the core jar that ships
  inside the installed app, installed into the local Maven repository
  with its real version. Tried on 2027-01-01, and it holds, under the
  version `installed`: the NBM asks for the real release.
- A "try it" section: a throwaway `--userdir`, the module loaded, the
  debugger attached.
- Publishing `core` to a public registry is decision 16.

**Proof.** On a runner without the repository's sources, the page's
commands alone end in an `.nbm` whose manifest names the release. The
loop on the page starts a throwaway IDE that shows UPTIME (a journey).

### X4. A door in the app: New Device…

Nothing in the product opens or creates `~/.nmox/devices.d`; the
tutorial's `mkdir -p` has no Windows form. One entry on the shelf, "New
Device…", writes a starter file that is explained by example, opens it
in the editor, and the shelf shows it (X1). This is a door, not a
device: the freeze stands.

**Proof.** A journey: from a fresh home, a device is on the shelf and
on the rack without leaving the app. It is also the storyboard of the
post "your own rack device in a minute".

*Held, not here:* Export as Project Template (today a template is
whole files escaped into JSON by hand, while File ▸ Export as Learning
Space… already does this for lessons). It reopens when somebody makes a
template.

## J. The contributor

Measured offline on an Apple silicon Mac with a warm `~/.m2`: first
build without tests 39 s, `core`'s tests 46 s (754 run), one class 2 s,
a repackage after a one-line UI edit 35 s. CI on a pull request: 18.7 to
31.5 minutes, median 20.5. Words to read before a first change: 8,097.

### J1. A small change gets in without a fight

| What a stranger meets | Where | What to do |
|---|---|---|
| The template says tick CHANGELOG.md. An `[Unreleased]` heading fails `PlanStandsGateTest`; an invented version fails `ChangelogLinkBlockTest`; adding to the top entry edits a release that is out. **Read, not run** | `.github/pull_request_template.md`; CONTRIBUTING 311 | "Do not edit CHANGELOG.md. Write one sentence for users in the pull request; the maintainer files it." Change the box |
| "I fixed a typo. Must I prove mutations and walk the app?" The whole gate is asked of every change. CI has a docs-only lane nobody mentions | CONTRIBUTING; `build-and-test.yml`, `docs_only` | The template's first line: "Typo, docs or translation? Write one sentence, delete the rest, CI does the checking." A table in CONTRIBUTING: kind of change, command to run, what CI does |
| "I want to correct one sentence in my language." No path is written. `docs/i18n/conventions.md` is linked from no page a contributor reads | CONTRIBUTING; `docs/README.md` | `docs/i18n/README.md`: find the string in `Bundle_<lang>.properties`, edit the value, keep `{0}` and the key, CI checks the rest. An issue form "A wrong translation" |
| "I followed the rack guide word for word and it failed in `core`." The command lacks the flag CONTRIBUTING line 69 says `-am` needs. **Not run** | `docs/rack-files.md` 135 | Run both commands in a clean clone; print the ones that end in a verdict line |
| "Which of these 195 gates will my change hit?" | `docs/engineering/gates.md`, 9,852 words by theme | About eight rows at its top: if you changed…, expect…, do…. (a UI key: `LocaleBundleParityTest`, you owe 14 translations or say so; a device's text: `DeviceDocsTest` and its write flag; a newcomer page: fifteen files; a menu row: `DocsMenuDoorsTest`) |
| CONTRIBUTING sends newcomers to "read plan.md first" and to a ledger of 29,978 words for first contributions, and never says new features are frozen | CONTRIBUTING 13, 327; `plan.md` 35 | Reading order: the codebase guide's first two sections, then the inner loop. `plan.md` and CLAUDE.md are marked "for maintainers". The freeze, and what is welcome in spite of it (racks, translations, docs, bugs, device examples) |
| The codebase guide names `OracleAsk`, which no file contains, and still says ORACLE for KVASIR | `codebase-guide.md` 85 | Correct it. A small gate: every class name in backticks in the guide is a file |
| Never the word "fork"; no word on when a review comes; the README (304) says CONTRIBUTING covers conduct and it does not | CONTRIBUTING | Say each. A contact address is decision 17 |
| 887 warnings in a first green build, 705 of them "Undocumented format parameter" | measured | Say in CONTRIBUTING which are normal. Silencing them is a ledger line |

**Proof.** Each row of the "if you changed" table: its gate is tripped
once on purpose and following the row turns it green. The two rack
commands end in verdict lines in a clean clone. No contributor-facing
page links CLAUDE.md.

### J2. The lanes and lists behind the small change

- **A documents-only pull request can merge green and turn the next
  person's red.** The docs lane stops at the `test` phase;
  `DocsMenuDoorsTest` and `NewcomerChordsGateTest` are bound to
  `integration-test` (`application/pom.xml`, lines 342, 386 to 387) and
  are skipped. Run them in the docs lane. The lane's comment says "~2
  minutes" and "without their tests" while the command passes
  `-DskipTests=false`: measure it and write what is true.
- **Changed English leaves fourteen translations stale, and no gate
  notices:** the parity gate compares keys and placeholders, not
  meaning. Let a gate keep a generated list of keys whose English
  changed after their translation last did, so that the debt is at
  least written down and a translator knows where to begin.
- **Something small to do.** There are no open issues. Draft six to ten
  starter issues as one file, `docs/engineering/starter-issues.md`,
  each with the file, the expected result and the command: ledger 121
  (Ukrainian has two words for "debug"), 136 (the Output window has
  two names; the debugger tab's hover text is English), 124's Textual
  diff header, one device example, one wrong picture. Opening them is
  decision 13.
- A faster loop for a UI change (one module's jar into the cluster) is
  *held*: it matters after a second contributor exists.

**Proof.** A docs pull request with an invented menu path goes red in
the docs lane. The stale list is generated and a changed English value
appears in it.

## R. Saying what broke

The product learns nothing when a person says nothing, by promise. So
the one door has to work on the worst day.

### R1. A report that holds the crash

- **"It crashed. I started it again, pressed Report a Problem, and the
  report had nothing about the crash."** The platform moves
  `messages.log` to `.1` at every start (read in the bytecode of
  `MessagesHandler`, RELEASE310); the report reads only `messages.log`
  (`ui/.../report/ReportProblemAction.java`, lines 123 to 145). The
  last failed run is this session's only (lines 76 to 81). The JVM's
  own crash file is not looked for. **Verified by reading, not
  reproduced.**
- The platform's exception notice says "see the messages.log file" and
  never mentions Help ▸ Report a Problem…. No product code joins the
  two.
- After a crash the app offers only to resume the devices that ran
  (`RackService.offerResume`, line 395).
- A report opened from the app arrives without the `bug` label, with a
  title that is only the version (`ProblemReport.java`, lines 246 to
  248).
- Right after a start the last forty lines of the log may be mostly the
  platform's list of modules (*guessed*).

**Do.**
- The report takes the session before as well, marked as such, with the
  same redaction over the whole text before anything is cut (CLAUDE.md,
  REPORT). It looks for the JVM's crash file and says that one exists,
  with its first lines.
- A start after a session that did not end cleanly says so once, and
  offers the report. Nothing is sent; the person reads it and decides.
- A logged exception raises one local notice whose click opens the
  report with that trace. **Ledger 98 must not turn into a notice on
  every repaint:** the platform throws there by itself, so the notice
  is for our own packages and is said once per kind.
- The dialog asks for a title. *Corrected 2027-01-02:* the plan also wanted
  the label in the prefilled address. GitHub answers such an address with a
  404 page for everybody who may not set labels, which is every reporter
  (docs.github.com, "Creating an issue", read that day). The label stays out.
- *Found on the walk:* the platform keeps the last seconds of its log in
  memory, so an error right before a crash never reached the file. An error
  is written out at once now, and the log before a report reads it.
- The module list is not what the forty lines are spent on.

**Proof.** A journey: kill the app after a logged exception, start it,
open the report; the exception is in it, marked "the session before". A
test: a logged exception of ours raises one notice, a second of the
same kind none. `NoTelemetryGateTest` and `promises.txt` unchanged and
green.

### R2. "It does not start" has an answer

- The only report door is inside the app. No user page names the log
  file; its path on three systems stands only in the GitHub bug form.
  README, INSTALL, the questions page and chapter 12 of the guide have
  no "it does not start" part.
- Every door ends at GitHub and no page says an account is needed. The
  Code of Conduct says "contact the project team" and gives no address
  (decision 17).
- `SECURITY.md` names a button that is not there while private
  vulnerability reporting is off (decision 1). Until it is on, every
  security reporter must announce in public that they have a report.

**Do.** One part "If it does not start" in INSTALL and the questions
page: where the log is on each system, how to start from a terminal and
what to copy, the three commonest causes the house has met. One
sentence on needing an account. A launcher that says where its log is,
is *held* with the native launcher.

**Proof.** A gate: the page's log paths for the three systems equal the
bug form's.

## Carried from the last work order

**P3. The journeys' promotion.** Three green nights of ten stood on
2027-01-01 (12-30, 12-31, 01-01; the two before were red on Windows).
With no red, the tenth is the night of 2027-01-08. Before it, write two
rules into `journey.yml`: a red macOS job does not start the count
again while runners are short, and `debugged` and `network-folder` are
explained or left out of the blocking set. The journeys this plan adds
(`no-tools`, `saved-and-seen`, `real-repository`, `agent-tomorrow`)
join as informational and start their own count.

**U1, U4.** As written in [work-order-3.25.md](./work-order-3.25.md)
and `release320-dossier.md`: held until NetBeans 33 is out, then both
measurements are made again.

## Held, with the condition that reopens each

| Not now | Why | Reopens when |
|---|---|---|
| Catching the fourteen translated guides up with the English one | One visitor to the Chinese guide in fourteen days, no referrer | Three visitors to translated pages in one fourteen-day window, a referrer from another language, or the owner posts a link in one |
| The caret and the selection in `editor_state`; the Browser's console as a tool; a run's output by id; the rack's wiring | Additions to a port that first has to be safe and dependable (M1, M2) | The first person connects an agent and asks for one of them |
| `run_lane` and `stop_run` for agents | It clashes with "stays read-only; that is a promise" in `compatibility.md` | The owner decides (decision 18) |
| An `nmox mcp` that prints the kept address or bridges stdio | A product decision; it would take the token out of every config file | A client that speaks only stdio is asked for, or decision 18 |
| Export as Project Template | A feature; nobody has made a template yet | Somebody makes one |
| A faster loop for a UI change | One contributor | A second contributor |
| Carrying device files inside a shared rack | Other people's commands in a file that is passed around | Never without its own trust design |
| A launcher that says where its log is | It belongs to the native launcher (ledgers 118, 138) | As held there |
| Winget, Scoop, Flathub, the AUR | They wait on signing | The certificate is bought |
| Everything in the last work order's "Held" table | Unchanged | Unchanged |

## Decisions for the owner

None of these blocks a package. A recommendation stands beside each,
and it is only that.

**Answered on 2027-01-01, and written down by L0:**
- *Does DB Studio insist on TLS?* No. As a tool it does what the
  developer tells it to do.
- *Windows code signing?* Yes, and not yet. It waits for the purchase.

**Still waiting, from the last order** (its numbers):
1. **Private vulnerability reporting is off,** and SECURITY.md sends
   reporters to its button. One switch. Recommended: on, first.
2. **`FUNNEL_TOKEN` is not stored.** All 8 lines of the daily archive
   have no visitors and no referrer, and GitHub forgets after fourteen
   days. The day the link is posted will not be seen. Recommended:
   store it before posting anything.
3. **The wiki is on and empty.** Recommended: off.
4. **A welcome discussion,** pinned. Public writing.
5. **Branch protection on `main`.** Recommended: on, macOS not
   required while runners are short.
7. **The release train.** 797 releases; 46 in the last fourteen days.
   This plan ships one release per group by its own rule 4. Whether
   that stays the rhythm afterwards is yours.
8. **One line in the README on how the product is built.**
9. **Report NetBeans' status line defect upstream** (ledger 123).
   Public writing; nothing to do with the private report.
10. **A Linux arm64 build and an Intel Mac build.** Recommended: when
    the funnel shows somebody turned away.
12. The launch date, the positioning line, the old test grants in the
    real trust store, credit for Gemini's newer model (M4 names what it
    blocks), and a real cloud server, which stays a no.

**New with this plan:**

13. **Starter issues.** J2 drafts six to ten in a file. Opening them
    under the `good first issue` label is public writing. Recommended:
    yes, on the day the link is posted, not before: an empty list of
    issues and ten starter issues both tell a stranger something.
14. **A public demo repository.** E4 prepares it under `examples/`.
    Recommended: its own small repository, since cloning this one is
    260 MiB.
15. **A table that names other editors** (VS Code, WebStorm, Zed) with
    the rows where this product loses as well: extensions, remote
    development, memory, the Windows signature, several windows. It is
    the strongest thing a front page can hold and it is a pitch, so it
    is yours. E2 only moves the three reasons you already published.
16. **Publishing `core` to a public registry** with its real version,
    so that a plugin builds without cloning the product. It needs an
    account, a namespace and a key. Recommended: when the first person
    asks; X3 documents the way without it.
17. **A contact address** for the Code of Conduct and for somebody
    without a GitHub account.
18. **Should agents ever get hands?** The execution dossier designs
    `run_lane` behind a grant for each session; `compatibility.md`
    promises read-only. Recommended: stay read-only. "Eyes, not hands"
    is a sentence people will repeat, and an agent has a shell of its
    own.
19. **Three posts this plan makes possible,** each with its demo, for
    whenever you post: after M2, "fix what I am looking at" (the agent
    reads the open file and its diagnostics without being told a
    path); after X4, "your own rack device in a minute"; after F2 and
    E2, "a page on screen with nothing installed, and a cable that
    runs it when the tests pass". The clip of E2 is the third one's
    picture.

## Measurements

Read on 2027-01-01 by six readers; GitHub's numbers at about 02:00 UTC
on 2027-01-02. Nothing was built for them but what each line says.

**Outside.** 3 stars, 0 forks, 1 watcher. 0 issues of any state, 0
discussions. 880 pull requests by the maintainer, 33 by Dependabot,
none by anybody else. 9 visitors and 19 views in fourteen days, no
referrer. The most visited tutorial is the Postman migration page, with
3 visitors; the front page had 2. 797 releases: 46 in thirty days, the
same 46 in fourteen, 33 in seven, 10 on 2026-12-31; in the last week a
median of 4.0 hours between two. Less our own workflows the newest
archive line leaves 8 disk images (the cask), 2 Windows installers, 0
Debian packages, 1 tar, 2 zips and minus 3 fetches of `updates.xml`, so
the subtraction is off by a few and two installers prove nobody.

**Switches.** Private vulnerability reporting off. No branch protection
and no rulesets on `main`. Wiki on. Discussions on, six categories.
Pages on, last deployed 2026-12-31.

**Lanes.** Journeys, nightly: red, red (both Windows), green, green,
green. Installed boot, newest 14: 12 green, 2 skipped. Live: red on
2027-01-01 (`llama-server`), green the two nights before. `main`: the
newest 15 builds green.

**The front door.** 7,529 internal links in 425 Markdown files and the
site: none broken (measured). 804 version headings in CHANGELOG.md,
30,094 lines. Only 3.24.0 and 3.24.14 of the 28 releases of 3.24 have
an "Added" section. Steps to a window, counted from the pages: macOS by
Homebrew 4, macOS disk image 5, Windows 8, Debian or Ubuntu 4.

**The first hour.** Actions from a finished install to a page in the
Browser: 5 with a project of one's own and Node present, 5 through New
Project. Templates by need: 8 want Node, npm and the network; 3 want
Python; 4 want a toolchain of their own; none wants nothing. 15
`template-*` journeys use the real dialog every night with all tools
present. No test in `ui` or `application` names save-to-reload.

**Agents.** Twelve tools, all read-only. The server answers protocol
2025-06-18 to every request. Secret-bearing files served by
`search_text`: 6 of 9 tried.

**Extenders.** 24 of 24 documented device examples load; 6 of 6 shipped
example devices; 1 of 1 template example; 0 example template files. 53
devices on the shelf. Typos that load in silence: 6 of 12 tried.

**Contributors.** Clone 260 MiB, 8,028 files. First build 39 s, `core`
tests 46 s, one class 2 s, repackage 35 s, CI median 20.5 minutes.
1,557 test files, 195 of them gates; `gates.md` has 251 entries. 887
warnings in a green build. Words before a first change: 8,097.
