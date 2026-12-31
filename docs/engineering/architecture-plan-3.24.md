# The architecture plan after 3.23.1

Written 2026-12-26, measured at `082951bdc` (the tree of v3.23.1). This is
a work order. It says what the architecture needs next, in what order, and
how each piece is proven. It is written so that a session can pick up one
package and finish it without the conversation that produced it.

**How to use it.** Read "The reading" and "Rules for whoever executes
this" once. Then take the first package in the status table whose state is
`todo` and whose dependencies are `done`. Each package is one unit in the
house sense (CLAUDE.md, Working Method): recon, build with tests, walk,
one review, docs, one full verify. When a package ends, change its row in
the status table in the same commit. The table is the only place the state
of this plan lives.

## The reading

The numbers behind this section are in "Measurements" at the end.

The product has more capability than it has evidence. 246,000 lines of
main code and 250,000 of tests, twelve modules, 173 law tests, fifteen
languages, three operating systems, and a release train that shipped
twelve releases in a week. And still: no tool that npm installs could
start on Windows in any release before 3.23.1, every lane was green the
whole time, and nobody has yet opened the Windows build and pressed Run.

That is the pattern the project's own record names most often. A lane or a
list that was never executed is wrong when first run (seven recorded
cases). The environment did the product's work (five). A gate's population
was a hand-kept shape instead of the thing it guards (nine). The answer to
all three is the same kind of work, and it is not more features.

Four weaknesses, in the order they should be worked:

1. **The record.** The builders of this product are sessions that start
   with no memory except what is written down. The ledger has 6,174 lines
   and no status field: 39 items are open, 18 stand by verdict, 10 are
   closed with a live remainder, and eight statements filed as open are
   contradicted by the source. `plan.md` has 7,211 lines and its standing
   sections describe v1.318.0 and call the ledger empty. Every later
   package reads these files first. Fixing them is cheap and pays on every
   session after.

2. **Evidence.** The list of things never run is long and specific: the
   assembled app doing real work on Windows or Linux, Ops Hub against a
   real docker, OAuth against a real identity provider, half of the table
   that decides which files above a project are harmless, and most of
   the 16 language servers classed as only reading. Trust, the first promise in
   SECURITY.md, rests on three hand-kept tables. The fix is structural: a
   lane where the assembled app does the work and a program checks the
   outcome, and tables whose rows say how they are known.

3. **The pipeline.** macOS runners were not supplied for 44% of attempts
   since 2026-12-24, and the scripts that cope with that live in a
   temporary folder. `main` has no branch protection. A release job
   downloads and runs a program with no hash check. NBM signing is
   optional in the release. The update proof covers one system and one
   version hop. None of this is hard; all of it matters more once other
   people's machines depend on a release.

4. **Concentration.** Three studio windows of 3,400 to 5,200 lines each
   mix Swing, persistence, secrets and background work. They are where the
   reviews of 3.17 to 3.22 kept finding consent and redaction defects.
   `rack` is a hub with a seven-package cycle. Seven keyring wrappers
   repeat one policy six times. This is worked by ratchet first (nothing
   may get worse), then by one extraction that proves a recipe.

What the architecture does **not** need now is listed under "Held, with
the condition that reopens each". The feature freeze in
`product-plan-3.14.md` stands: no new chains, devices, languages, studios,
IRC features or Block Studio growth until a user asks.

## Status

Sizes: **S** under half a shift, **M** one shift, **L** more than one and
must be sliced. "Shift" is the house's eight-hour unit of one release.

| Id | Package | Size | Depends on | State |
|---|---|---|---|---|
| A1 | Land this plan | S | | done |
| A2 | The ledger says what is open | M | A1 | done |
| A3 | `plan.md` becomes the standing plan; stale documents corrected | M | A1 | done |
| B1 | Journey lane, slice 1: the assembled app works, asserted, on three systems | L | | done |
| B1b | Journey lane, slice 2: real installs, the debugger, a commit, the installed compiler | M | B1 | done |
| B1c | Journey lane, slice 3: the fifteen templates | M | B1b | done |
| B1d | The promotion into `build-and-test` | S | B1, ten green nights | todo |
| B2 | What Windows skips: 487 tests classed | S | | done |
| B3 | The update path proven where it can fail, slice 1: the app refuses what the release did not sign | M | | done |
| B3b | The update path, slice 2: the gauntlet on Windows and macOS, and from an old release | S | B3 | done |
| B4 | DB Apply: the review it is owed, and tables without transactions | M | | done |
| B5 | Trust tables say how each row is known | L | B1 (slice 1) | done |
| B6 | Trust can be seen and taken back | M | | done |
| B7 | Live lane: real counterparts on the Linux runner | M | | done |
| C1 | The ship scripts survive a missing runner and another machine | S | | done |
| C2 | The slow macOS gates and the named flaky tests | M | | done |
| C3 | One home for footprint numbers | S | | done |
| C4 | Dependency age is a table, and three refreshes are scheduled | M | | done |
| D1 | Structure ratchets | M | | done |
| D2 | One secret store | M | D1 | done |
| D3 | Workspace files: a contract kit and a corpus | M | | done |
| D4 | API Studio's window, split | L | D1 | done |
| D5 | DB Studio leaves `rack`; the trust rule's move, designed | M | B5, B6 | done |
| D6 | Contract Studio's and DB Studio's windows | L each | D4 | done |

**Order.** A first, alone, as one docs release. Then B1 is the long pole;
start it at once and run B4, B6 and C1 beside it in their own worktrees
(they touch dbstudio, rack with ui, and scripts: no overlap). Fold what is
finished into one release per shift. D1 can go into any release. D4 waits
for D1. D5 waits until B5 and B6 have stopped changing the trust code.

**What may run in parallel** is whatever touches different modules. Two
full builds never run at once on one machine
(`DocsForgeDockerViewGateTest` holds port 23750).

## Rules for whoever executes this

These add to CLAUDE.md and CONTRIBUTING.md; they replace nothing there.

1. **Recon outranks this plan.** Every package below states facts measured
   by reading on 2026-12-26. Verify the ones you rely on before building.
   Where the tree disagrees with the plan, the tree is right: correct the
   package text in the same commit and go on. Two of the three inputs came
   from agents; the project's record says an agent's finding recorded as
   fact has cost it seven times.
2. **A package ends at its proof list.** Not before, and not with more.
   Findings outside the package go to the ledger.
3. **No behaviour change in a structure package** (D1, D2, D4, D5, D6). No
   bundle key renamed, no accessible name changed, no preference key or
   keychain name moved. If a defect is found on the way, it is fixed in
   its own commit with its own test.
4. **The review limit agreed with the owner stands:** one independent
   review per unit, its probes run again on the fixes, an open serious
   problem goes to the owner, the rest to the ledger.
5. **On the owner's Mac:** nothing is downloaded or installed, every probe
   and Maven run goes under `env -i`, real tools run only under
   `sandbox-exec` with the network denied, a walk removes its own grants.
   A GitHub runner is not his Mac: there a workflow may install what it
   needs.
6. **What needs the owner's yes** is listed under "Decisions for the
   owner". Do not act on any of them without it. Do everything that does
   not depend on the answer.
7. **Numbers.** The next version number comes from the CHANGELOG head.
   This plan names no release numbers on purpose.

## A. The record

### A1. Land this plan

Done: this file is in the repository, `docs/engineering/README.md` lists
it, and the Documentation list in `CLAUDE.md` names it. It ships with A2
and A3 as one docs release.

The three measurement files this plan was written from are outside the
repository, in the folder `arch-recon-2026-12-26` beside the notes that
Claude Code keeps for this project (`ledger.md`, `structure.md`,
`build.md`). They are inputs, not documents: do not commit them. A "memory
file" named below is one of those notes. Both are a help and not a need:
whoever has neither works from the package's own text and measures.

### A2. The ledger says what is open

**Why.** `docs/engineering/tech-debt.md` has no status field. Section
headings say "Open" over closed items. `LedgerSectionsAreHonestTest`
checks only that a section headed Open holds one open item. A reader
cannot count what is owed without reading 6,174 lines, and three rounds of
correcting entries (v2.153.1, v2.183.0, and the round that wrote that
test) did not remove the reason they go stale.

**Design.**
- Every numbered item gets one line directly under its heading:
  `Status: open`, `Status: standing (reopens when: …)`,
  `Status: closed vX.Y.Z`, or `Status: closed vX.Y.Z, remainder open: …`.
  Numbers never change.
- A table at the top of the file, "Open now", is generated from those
  lines: number, one-line statement, category. A test regenerates it and
  fails on drift, the way `DeviceDocsTest` holds `docs/devices.md`.
- A new `LedgerStatusGateTest` (application): every item has exactly one
  legal status line; a `closed` item names a version that exists in
  `CHANGELOG.md`; a `standing` item states its reopen condition.
- Closed items with no remainder move, verbatim, to
  `docs/engineering/tech-debt-closed.md` (listed in the index). The open
  file should end under about 1,500 lines. Before moving anything, find
  every reference to a ledger number or to the file
  (`/usr/bin/grep -rn 'ledger [0-9]'`, `gates.md`,
  `LedgerSectionsAreHonestTest`, `BundleLocalizationsTest`,
  `ExtensionEquivalents.java`, `packaging/macos/build-dmg.sh`) and keep
  each one resolvable.
- `LedgerSectionsAreHonestTest` is replaced by the stronger gate, not kept
  beside it.

**Input.** `ledger.md` sections 1 and 6 hold a first classification
(39 open, 18 standing, 10 closed with remainder) and eight stale
statements in items 140, 146 and 147, each with the source line that
contradicts it. Check every row against the source before writing its
status. Items 129 and 135 are ambiguous; 38 and 40 sit under Open but were
decided; item 5 has its verdict in `plan.md`, not in the ledger. Decide
each and write the decision into the item.

**Proof.** The gate fails when a status line is removed, when an item is
given two, and when the generated table is edited by hand (three mutants,
each watched failing by name). The count of open items in the table equals
the count of `Status: open` lines.

**As built.** The status line also names a kind and says in one sentence
what is open, because the table is made from it:
`Status: open [kind] …`, `Status: standing [kind] … Reopens when: …`, and
in the closed file `Status: closed vX.Y.Z`. An item that was closed and
left something has a short entry in the open file and its whole record in
the closed one, under the same number. Read against the source, 29 items
are open, 28 stand and 9 left something; the recon had 39, 18 and 10, and
ten of its open ones had a clear condition. The open file has about 2,600
lines and not 1,500: the text of an open item is what the next person needs,
and the tables spare everybody else. The gate's first run found that
`CHANGELOG.md` had lost the headings of 1.56.0 and 1.57.0 in a merge in
July; they are back.

### A3. `plan.md` becomes the standing plan; stale documents corrected

**Why.** `plan.md` is 7,211 lines. Lines 4528 to 5068 are the standing
sections and describe v1.318.0 ("deferred ledger is EMPTY", "19 release
assets", "80-grammar"). The rest is about seventy dated addenda. A session
told to "read the plan first" pays for all of it and is misled by the part
that claims to be the summary.

**Design.**
- `plan.md` keeps only what stands: where the project is (short, and
  pointing at the status paragraph in CLAUDE.md for the release), the
  method, the failure patterns, and "what is next", which is a pointer to
  this file's status table. Target: under 600 lines.
- The failure patterns become one numbered list. `ledger.md` section 5 has
  fifteen with the versions where each recurred; merge them with the list
  already in `plan.md`, one line each, no duplicates.
- The addenda move verbatim, newest first, to
  `docs/engineering/journal.md` (listed in the index). From then on a
  release's lessons go there.
- Check what reads `plan.md` before moving text: the ship scripts did not
  name it on 2026-12-26 (`/usr/bin/grep -n 'plan\.md' scripts/*.sh`), but
  CLAUDE.md, CONTRIBUTING.md and `docs/engineering/README.md` describe it.
  Update those descriptions in the same commit.
- Correct the stale lines listed in `ledger.md` section 6 under "Other
  documents": `competitive-lens.md` 15, 18, 97; `futures-2031.md` 89, 119,
  126; `angular-parity.md` 21, 51, 60; `dx-plan-3.5.md` 92 to 100;
  `release-signing.md` 22, 167; `nbm-signing.md` 18; `l10n-completion.md`
  18; CLAUDE.md Known Issues 4 ("86 grammars"). Verify each first.
- `product-plan-3.14.md`: mark which of its six bets shipped (four did)
  and which did not (package channels, the single feature list).

**Proof.** No gate reads the moved text (full verify green). A reader who
opens only `plan.md` learns the current release, the open count, and where
the work order is. Add a small gate if it is cheap:
`plan.md` stays under a line ceiling, the way CLAUDE.md does.

**As built.** `plan.md` has about 270 lines. `PlanStandsGateTest` holds it
under 400, refuses anything dated in it, and writes the line that names the
release and the ledger's counts. The journal began with 181 entries, every line of
the old addenda is in it, and the ones without a heading were given one.
The four standing sections were replaced and not moved; they are in the
history of the file at v3.23.1.

## B. Evidence

### B1. Journey lane: the assembled app works, asserted, on three systems

**Why.** CI boots the assembled app on three systems and photographs it.
Nothing in CI makes it do work and checks the result. That is how the
Windows start defect lived through every release: 10,471 tests, none of
which started a tool npm had installed. Ledger 156 still says no person
pressed Run on Windows. Ledger 140 says the fifteen templates were proven
on macOS arm64 only.

**Design.** A journey is a scripted use of the assembled app with an
outcome a program checks from outside the app where it can.

- **Driver.** An in-process Java agent, built from test sources and never
  shipped, started with `-J-javaagent:`. The recipe that already worked is
  in the session memory file `walk-by-java-agent.md` and its neighbours
  (`walk-aim-by-open-handshake.md`, `walk-without-clicks.md`,
  `walk-git-editor-env.md`); read them first. Home for the code:
  `application/src/test/java/org/nmox/studio/application/journey/`,
  packaged as its own jar with a `Premain-Class`. It posts to the EDT,
  finds windows and actions the way a person reaches them (action ids
  from the generated layer, `--open <dir>` to aim), and writes one line
  per step to a result file.
- **Runner.** `scripts/journey.sh <name|all> <out>`: throwaway `--userdir`
  and `--cachedir`, update check off, `DOCKER_HOST=tcp://127.0.0.1:9`,
  open-on-serve off so no real browser opens, `env -u GIT_EDITOR`, the
  in-memory trust store or a clean-up of its own grants. It ends with one
  verdict line in the shape the house trusts:
  `Journeys run: N, Failures: N`. A missing verdict is a failure.
- **Outcomes are checked from outside**: an HTTP GET to the served port, a
  marker file written by the project's own script, the process list
  before and after, the file's bytes after a format. The agent's own
  "I pressed it" is never the proof.
- **Workflow.** `.github/workflows/journey.yml`: manual, `journey/**`
  branches, nightly. Windows and Ubuntu (under `xvfb`) must pass; macOS is
  best effort while runners are short. Informational at first. **Promotion
  rule:** after ten green nights in a row, the slice-1 journeys join
  `build-and-test` after the boot smoke.

**As built (3.23.3, 2026-12-27), where it differs.** The logic is in the
runner, a process of its own; the agent inside the app only presses, types,
answers and reports, over a loopback socket. The project is aimed with
`--aim`, which works on a cold start. What the app started is read from the
JVM's own events (`jdk.ProcessStart`), because two snapshots of the process
list miss whatever lived between them; the process list and the clone's
canaries are the other two witnesses. J2 is two journeys, `untrusted-unasked`
(the clone is read, typed in and saved, and nobody is asked) and
`untrusted-refused` (every door is pressed and refused). `Journeys.DOORS` is
held against the trust ledger by `JourneyGateTest`, which gives B5 its list.
`Journeys.RACK_ASKS` names every button of the rack that must ask, and
`Fixtures.STAND_INS` puts a harmless program first on the path for each tool
and each language server that may not start, so that a machine without the
tool proves as much as one with it. Four devices never get to ask in this
clone and are named with the reason: SOLDER, DYNAMO, HELM and KVASIR.

**Slice 2, as built (3.23.4, 2026-12-27).** Three sets. `all` needs no
network and has two more journeys, `debugged` and `committed`; `installs`
has `formatted` and `tested-php` and runs on Windows and Linux; two are made
by name, `network-folder` on Windows and `mistyped` in Installed boot, on
the installed app and its own runtime. PHP on Windows was measured red
first and is fixed; so was a yes to a project on a network folder, which
the plan did not know about. npm in such a folder still fails, by Windows'
own rule, and stays in ledger 156. The debugger's early stop has not been
seen in the app so far; the count is in each night's `debugged/steps.txt`,
any on a Mac or on Linux fails the journey, and so do ten of ten on Windows.

**Slice 3, as built (3.23.5, 2026-12-27).** `Templates` makes each starter
with the real wizard; `JourneyGateTest` holds its list against
`ProjectTemplates`, so a new starter needs a journey. It is a workflow of its
own, `template-journeys.yml`, because its fifteen installs follow the npm
registry and Packagist: a red night there must not restart B1d's count. Not
every starter has a build, so "finished" is what it offers of Run, Test and
Build, which the journey also checks. The runner image adds a `python3.exe`
that no person's Windows has; the workflow takes it away.

**Slices.** Slice 1 is B1, slice 2 is B1b, slice 3 is B1c; all are done.
The promotion waits for ten green nights and is B1d. The count has not begun:
the first night on `main`, 2026-12-28, was red on Windows, where the journey
`withdrawn` did not see the editor show its file within 30 seconds.
1. Harness plus two journeys that need no network anywhere, so they also
   run on the owner's Mac under the sandbox:
   - **J1 start.** A fixture project whose `package.json` has
     `"dev": "node server.js"` and no dependencies. Open it, answer the
     trust question yes, press Run, see the lane running, GET the page,
     stop, see the process gone. This is the 3.23.1 defect as a permanent
     check on all three systems.
   - **J2 untrusted.** The same folder, trust answered no (and a second
     time never asked). Every door that could start something is pressed.
     The process list shows no child of the app that was not there before,
     and the project's canary script wrote no marker. This is SECURITY.md's
     first promise measured end to end, including on Windows.
2. On runners, with real installs: format on save with the project's own
   Prettier; a TypeScript error shown by the bundled compiler (this one
   belongs in `installed-boot`, which has the installers); `npm run dev`
   under the debugger with the count of early stops recorded (ledger 156
   says 20 of 60 on Windows); a git commit from the IDE; PHP
   `vendor/bin/phpunit` on Windows (ledger 156, read but not measured); a
   project opened by a UNC path through the runner's own admin share, if
   the runner allows it.
3. Nightly and slow: each of the fifteen templates from wizard to a
   finished build (ledger 140).

**Traps.** An incremental `mvn package` drops `@Messages` keys; journeys
run against a clean build. The trust store is the real user store even
with `-Duser.home`. Hebrew and Arabic locales change where things are;
journeys run in English and say so. Do not let a journey's own retries
hide a flake: one attempt, and a failure keeps its screenshots.

**Proof.** Mutants in the product, each watched failing the named journey:
`ToolLocator.foundIn` returns the extensionless file on Windows (J1 red on
Windows only); the trust check before a spawn removed at one site (J2
red). Slice 1 green on Windows and Linux runners, and locally.

### B2. What Windows skips: 487 tests classed

**Why.** Of 3.24.0's tests the Windows lane skipped 487 (469 when this was
written; Linux 133, macOS 128). 117 of them are database tests skipped
everywhere. Some of the rest are right (a POSIX permission has no Windows
meaning). Some are a product path nobody ported, and a skipped test reads
as green. Reading them found a third kind that carries no annotation:
eleven tests, a real `npm install` among them, said "npm not installed" on
a machine that has npm, because they looked for a file without `.cmd`.

**Design.** A census test in the house style
(`LeftOutOnWindowsLedgerTest`): every `@DisabledOnOs`/`@EnabledOnOs` use
says why in its own `disabledReason`, which begins with a word of a closed
set: `LAW_DOES_NOT_APPLY`, `NEEDS_TOOL_ABSENT_ON_RUNNER`,
`COVERED_BY(Test#method)`, whose test must exist, be a test and run there (that it holds
the same law is for a reader), or
`NOT_PORTED(163)`, the ledger item that names them by product path. The
last are counted, in tests and not in annotations, and the count may only
fall. An assumption or a bare early return that asks which system it is,
is refused, and so is a test that looks for a tool on the PATH by itself,
one that takes a permission away and gives up where it cannot, and one that
asks for the system through another of JUnit's conditions.
The cheap ones are ported: a Java child (`JavaChild`) or a batch file in
place of `/bin/sh`.

**Proof.** A new disabled test with no reason fails the census, and so does
one more `NOT_PORTED`. The ported tests pass on a Windows runner. (Done: two of the ported ones
found that every tool was started there with both `Path` and `PATH`, which
broke `git submodule`.)

### B3. The update path proven where it can fail

**Why.** SECURITY.md's fifth promise is that updates are the release's
own. The measurements found: the release job ships NBMs unsigned with a
notice if the keystore secret is missing; `rcedit` is downloaded and run
in the release job with no hash check; Inno Setup is whatever Chocolatey
serves; actions are pinned by tag, not commit; the platform's headless
`--update-all` installed NBMs signed by an unknown certificate without
asking when measured at v2.43.0, and the gauntlet uses that path; the
gauntlet covers the Linux portable zip and one hop; the release dry run
skips Windows.

**What the recon found (2026-12-28).** Worse than the measurements said. The
update centre was registered with the platform's `trusted` flag, which means
that a module whose checksum agrees with the list is installed and its
signature is not looked at. So neither the signing (v2.42.0) nor
`NmoxTrustedCerts` (v2.43.0) had any effect, and a stranger's module, offered
by a list with the right checksums, was installed and run with no question.
Without the flag the platform still only asks, and its command line does not
even do that. "The in-app path must refuse both" was therefore something to
build and not something to measure.

**Slice 1, done.**
- The product checks every download itself, before the platform has a byte of
  it (`ReleaseUpdates`; [nbm-signing.md](./nbm-signing.md) says how), and makes
  the list again from what the platform needs, because the platform writes a
  list's licences wherever their names lead (found by the review).
- The journey `not-ours` offers the assembled app a module signed by a
  stranger and one signed by nobody: in the window, sent to the background,
  and on the command line. It fails when the check is emptied, and when the
  flag is put back. (The first text asked for a mutant that empties
  `NmoxTrustedCerts`. That one refuses everything now; a unit test holds it.)
- A release without the module key fails, and asks the product about its own
  updates before it publishes them. `rcedit` has its sha256, Inno Setup its
  version, every action its commit. The dry run builds Windows too; what
  keeps it from publishing is a condition on the release job.

**Slice 2, B3b, done (2026-12-28).**
- The gauntlet used the platform's command line, which nobody else does. A
  second job installs the older release with its own installer, on each
  system, and has it update from the window: Plugins, Update, the licence,
  Restart Now (the journey `updated`). The restart is where the systems
  differ: the launcher runs the platform's updater between the two starts,
  because Windows cannot replace a module that is in use.
- The oldest release that can still update is v2.35.0, and it is measured:
  on Linux by command line, on Windows and Linux from the window, straight
  to 3.24.1. 2.35.0 moved the platform, which only an installer brings. It is
  a permanent starting point beside the previous release. When the product
  is first shown to people, that release becomes a third.
- 3.24.2 is the first release that checks. The gauntlet from it to the next
  one is the first that proves the check lets the release through, on a
  user's own way. Until then the proof is the one made for 3.24.2: a build of
  this tree updated itself to the published 3.24.1 on three systems.

### B4. DB Apply: the review it is owed, and tables without transactions

**Why.** Ledger 149: the last two blocker fixes of 3.16.0 (the cancel hook
and the open-transaction check) shipped with no review because the owner
cut the loop to publish. The agreed limit owes that unit exactly one. And
a newer value can still be lost on MySQL and MariaDB tables whose engine
has no transactions, and on `FLOAT` columns. This is the one open item
filed as data loss.

**Design.** One independent review of `JdbcApply` and `JdbcCore`'s cancel
and transaction paths, with the brief the earlier rounds used
(`…/scratchpad` is gone; write a fresh brief from ledger 149). Then the
rule: **Apply needs a transaction. Where the table's engine has none,
Apply refuses and says why.** Read the engine from
`information_schema.TABLES`. For `FLOAT`, read ledger 149's own analysis
first; refuse where equality cannot be decided. Live proof in throwaway
`nmox-probe-*` containers (the owner's standing yes for database checks;
see the memory file `docker-start-allowed.md` for its exact limits).

**Proof.** A MyISAM table: Apply refuses, the grid still shows the value,
nothing was written. Mutant: the engine check removed, the named test
fails. The reviewer's probes pass on the fixes.

**As built.** The engine is asked for last, after the locked reading of
the rows: the review found that an `ALTER … ENGINE=MyISAM` still copying is
waited for by that reading, so an engine asked for earlier is the old one.
A table on an engine DB Studio does not know is still edited, with the
preview's warning. A `FLOAT` is compared with all of its digits, and one
the grid could not show in full is refused. What the review measured and
left is in ledger 149.

### B5. Trust tables say how each row is known

**Why.** Three tables decide what may run in a folder nobody has trusted:
the spawn-site ledger (`SpawnSiteTrustLedgerTest`: 11 executor callers, 38
builder sites in 25 classes, 3 raw sites), the language-server table
(`ServerTrust.java`: 64 servers, RUNS 45, READS 16, HELD 3) and the
look-above table of ledger 155. The record says 1 of 44 RUNS mechanisms
was measured, gopls and clangd are READS by argument, pyright's verdict is
macOS only, and about half the look-above table was read or believed.
Ledger 150 says the spawn census is blind to spawns from native code,
from libraries and at run time.

The error is not symmetric. A row wrongly marked dangerous costs one
question. A row wrongly marked harmless runs a stranger's code. So the
rows to measure first are the harmless ones.

**Design.**
- Each row of the three tables gains an evidence value:
  `MEASURED(probe, systems)`, `READ(source reference)` or `BELIEVED`.
- A gate: a row on the harmless side (a READS server, a look-above name
  said to name no program) that is not `MEASURED` is counted, and the
  count is a ratchet that may only fall. A new harmless row must arrive
  measured. On the dangerous side, evidence is recorded but not required.
- **Probes** live in `scripts/probes/` (the folder exists). A probe is a
  canary project whose configuration would start a marker program if the
  tool runs what it reads, in the folder and in each folder above it. Run
  against the real tool. On the owner's Mac: only tools already present,
  under the sandbox with the network denied. On runners, in the journey
  workflow, on Windows and Linux too, tools installed freely.
- **What cannot be measured moves to the asking side.** That is the
  house's default of doubt, applied.
- **A run-time spawn census.** The journey agent (B1) instruments process
  starts and records each with its stack. The journey fails when a spawn's
  stack has no ledgered class in it. This derives the population from the
  running product instead of from source text, and it is the first check
  that can see a library's or a reflective spawn.

**Slices.** (1) evidence values and the ratchet, with today's knowledge
written in honestly; (2) probes for the 16 READS servers; (3) the
look-above rows; (4) the run-time census.

**Proof.** Changing one READS row's evidence to `BELIEVED` fails the
ratchet. A probe is itself mutation-proven: point it at a tool known to
run what it reads (the record names two from the 3.23.0 review) and watch
it say RUNS.

**As built (3.24.3, 2026-12-28).** The count of harmless rows that are not
measured was to be a ratchet; it is zero, so it is a rule. Six of the
sixteen readers were wrong and wait for trust now
(`scripts/probes/servers-that-read`, on Linux and Windows, with two controls
that must say RUNS). The sixth, clangd, was found by the independent review:
the first trap had not held the one compiler flag that names a program. The
review also found that a bare repository above a trusted project was not
seen, and that a commit from the git window runs a repository's hooks (ledger
166, which no package has yet). The sixteen names left out of the look above were tried
with their tools and were all rightly left out
(`scripts/probes/left-out-above`). `ServerTrust.Entry` says how each server
is known; a reader cannot be written down without naming its measurement.
The look-above table keeps its MEASURED, READ and BELIEVED in words, because
every row in it asks. The spawn ledger's rows got no evidence value: each is
about this repository's own source, which its test reads, and the census is
its measurement. It found two starts of the platform's own that no ledger
could see: JGit looking for git, and `ldconfig` on Linux. `Starts.PLATFORM`
names both, by their commands.

### B6. Trust can be seen and taken back

**Why.** Ledger 155: grants cannot be listed or withdrawn in the app. A
permission system without a way to see or revoke what was granted is
incomplete, and the owner's own store holds about 3,440 grants for test
folders that no longer exist.

**Design.** A "Trusted folders" list in Options (the existing panels are
in `ui`): each granted folder, Withdraw for one, and "Remove folders that
no longer exist". Withdrawal has to mean something: what the grant started
for that folder is stopped (language servers classed RUNS, anything
armed), the same way a re-aim clears what was armed. The store is
`java.util.prefs` under the package of
`rack/…/service/WorkspaceTrust.java`, one entry per grant, keys hashed;
read that class's own comments before touching it, and never the real
store from a test (`TestPreferencesGateTest`). New sentences go to all
fifteen languages by the house's translator method. Every control gets an
accessible name.

This also lets the owner clear his test grants himself, which closes one
of his open decisions without anyone else touching his store.

**Proof.** Walk in the assembled app with the in-memory store: grant,
see it listed, withdraw, see the folder's language server stop and the
next Run ask again. Mutant: Withdraw removes the row but not the grant.

**As built.** The page is in `rack/options`, beside the store it shows, and
the walk is the journey `withdrawn`, which runs every night. What runs is
known by its folder (`StartedIn`, in core). The review showed that asking
early is not enough: a yes given a moment before, a task that waits for
another, a debugger still starting. So every start that rests on trust goes
through one door, `StartedIn.start`, which refuses where trust was taken
back, before the start and again once the program is on the list.
`SpawnSiteTrustLedgerTest` holds the starters to it.

### B7. Live lane: real counterparts on the Linux runner

**Why.** Several things have only ever met a fake: OAuth 2 and an identity
provider (ledger 154), Ops Hub deploy and rollback and a docker (ledger
141), MongoDB and CouchDB in CI (ledger 11), newer database versions
(ledger 146). A GitHub Linux runner has Docker. None of these needs a
bill or the owner's machine.

**Design.** `.github/workflows/live.yml`, nightly and manual, Ubuntu,
informational. Containers on the runner: Keycloak for the two OAuth
grants; an `sshd` container as the "server" Ops Hub deploys to and rolls
back on (no cloud API is called: creating a server stays unproven and
stays labelled so); MySQL 9, MariaDB 12, PostgreSQL 17 and 18, MongoDB,
CouchDB behind the existing `-Dnmox.*.live` switches (memory file
`live-db-run-3.13.3.md` has the container recipe). Each finding becomes a
fix or a ledger line; each "never run" line in the ledger that this lane
runs is struck.

**Proof.** The lane's verdict lines per engine. One deliberate break per
counterpart (wrong client secret, wrong ssh key) shows the test can fail.

**As built (3.24.4, 2026-12-28).** `scripts/live.sh` holds a table: a name,
an image, a test class, and the words a wrong credential is told.
`live.yml` takes its jobs from it, so a new version is one line. The break is
part of every run, not made once: each counterpart is asked a second time
with a wrong password, secret or key, and the night is red unless it is
refused for that reason. PostgreSQL 16 and 19, MySQL 8.4, MariaDB 11 and 13
and MongoDB 7 and 9 were added to the list above, because they cost a line
each. The first night found one defect in the product, in what a deploy
uploads, and two databases that had changed under the tests. When a database
publishes a new major version, add its line.

## C. The pipeline

### C1. The ship scripts survive a missing runner and another machine

**Why.** "The job was not acquired by Runner" hit 15 of the last 40 CI
runs (23 jobs, all macOS, all since 2026-12-24) and release runs as well.
`ship-gate.sh` reads it as a failed check. The two scripts that rerun only
on that exact annotation were written in a temporary folder and are gone
after a restart. `ship-gate.sh` also changes directory to a hard-coded
path of the owner's checkout.

**Design.** Fold the retry into `scripts/ship-gate.sh` and
`scripts/release-run-verdict.sh`: when a job's conclusion is `cancelled`
and its annotation is exactly that sentence, rerun the failed jobs, at
most four times, with a growing wait; any other failure stops as today.
The log says which it was. Replace the hard-coded path with the
repository root the script finds itself. Scripts keep the house rules:
every exit code checked, no `set -e` trust, branch asserted before a
commit or push.

**Proof.** A test double for `gh` (a script on PATH in a temp folder)
plays three cases: capacity then green; capacity five times; a real
failure. The gate reruns, gives up, and stops, in that order.

**As built.** `scripts/no-runner.sh <run>` says `no-runner`, `failed` or
`unread`, and the gate asks it at all three of its waits: the pull
request's checks, main's own run when main has moved, and the release run.
The annotation decides, whole line, for every job that did not succeed; the
conclusion does not, because the checks read `fail` for a job GitHub calls
cancelled. Exit code 3 and the words `NO-RUNNER` mean nothing failed and
the gate can be started again. `ShipGateNoRunnerTest` runs the real scripts
in a repository of its own. After a re-run the gate waits for the run's own
word that it succeeded: the review found that a lane still missing from the
list of checks read as green.

### C2. The slow macOS gates and the named flaky tests

**Why.** On macOS runners three application classes take about 370
seconds of a 20-minute job: `DocsForgeDockerViewGateTest` 216 s (6 s
locally), `TerminalCommandGateTest` 81 s, `DocsDockerViewGateTest` 73 s.
macOS finishes last in 30 of 31 runs, so this is the pipeline's length.
Separately, 10 of the last 40 runs had real test failures; two passed on a
rerun of the same commit. The tests named in those logs include
`StuckConnectionWindowTest`, `RackAtRestNoticeTest`, `SignInReviewTest`,
`RealJsDebugIntegrationTest` (twice), `SpokenRefusalTest`. The house law
is that a flake is a real race until shown otherwise.

**Design.** For the slow three: find the wait (the memory file
`flaky-tests-3.23.1.md` records that a connect to a closed port hangs on
macOS runners where it refuses elsewhere; start there). No check is
dropped or weakened to save time. For the flaky ones: each gets a root
cause and a fix, or a ledger line that says what was tried. Do not add
retries.

**Proof.** macOS job median under 16 minutes over ten runs. Each fixed
flake: the race made deterministic in a test first, then fixed.

**As built (3.24.5, 2026-12-29).** The three waits had two causes, and the
closed port was neither. Python's `HTTPServer` looks up the name of the
address it binds. On a macOS runner that took 35.04 seconds, measured, and
then nothing until the answer was forgotten; a first probe on another runner
got it in 0.04 seconds, so a stack trace of the slow process was needed to
settle it. The terminal class slept 1.5 seconds in each of 46 cases to see
that nothing had been started, and now waits for the end of everything that
holds the command's output, with one look a second and a half after the last
case for a program that let go of it. Six smaller waits went the same way,
and the secret census no longer disassembles the same class three times. The
closed port is real too: a Mac leaves a connect to a port that is bound and
not yet listening hanging, so a wait for a server gives each try a limit.
**Measured:** the macOS job's median was 22.8 minutes over the ten runs
before, and is 15.6 over twelve builds of this unit (13.8 to 17.2; the
rendering probe's ten seconds, which the measuring job left out, are added).
A thirteenth failed, and is told below. Eighteen more
requests never got a machine. What is left is work: real git, real
browsers, SpotBugs for three minutes.

Of the tests named above none is still a flake. Each was read against today's
code: `StuckConnectionWindowTest` had found a defect in the product (fixed in
3.16.0), `RackAtRestNoticeTest` and `SpokenRefusalTest` shared one status line
(3.17.0), `SignInReviewTest` was a runner's refusal of a port (3.23.1), and
`RealJsDebugIntegrationTest` was an adapter that hung up without a word,
which `DapProxyTest.aSilentHangUpIsStillAnEnd` has made deterministic since
3.16.0. One new one turned up: a night of the journeys failed on Windows,
because the journey's own agent had left its `java -version` running.
`JourneyGateTest.theAgentLeavesNothingRunning` holds that.
The ten measuring builds then met one nobody had named:
`WaypointDeviceTest.patchLoadOrderRestoresSelection`, once. It was a defect in
the product. The platform opens a project, and so restores its rack, on its
own thread, and a dial whose options came from the event thread in that moment
lost its saved choice. `KnobWishRaceTest` lost 66 of 20,000 before the fix.

### C3. One home for footprint numbers

**Why.** `docs/faq.md` says the first window takes about 6 seconds.
CLAUDE.md says 1.4 to 2.7. Both were true of different versions and
conditions. The 519-jar count is from v1.38.0.

**Design.** `scripts/measure-footprint.sh`: time to first window from the
startup log's phases (memory file `startup-measurement-method.md`), idle
memory, installed size, jar count. Run it in `installed-boot` on three
systems after each release and append the row to a file on the existing
`metrics` branch. The docs quote that file's latest row and say which
system. No gate yet: a trend first, a ceiling when there are ten rows.

**As built.** `scripts/measure-footprint.sh` measures,
`scripts/footprint.sh` keeps and prints. The window's time is given twice:
from the start of the launcher, which is what a person waits, and by the
platform's own clock, which starts later. The old 1.4 to 2.7 seconds were
the second kind, the old 6 the first. A run on an `installed/**` branch
measures and keeps nothing.

**Proof.** The two documents agree and cite the same row
(`FootprintGateTest`).

### C4. Dependency age is a table, and three refreshes are scheduled

**Why.** Dependabot covers the poms the root pom leads to, and the
actions. It is told to ignore the NetBeans platform (RELEASE310, pinned
2026-08-23), JavaFX (26.0.2) and slf4j, each for a stated reason. Outside
its sight: js-debug 1.140.1, the bundled TypeScript 7.1.2, the JavaFX
jmods, `rcedit` (by sha256), Inno Setup (by version), the Azure signing
client, the CycloneDX plugin the release names on a command line, the live
lane's images, the example device's own pom, eight classic JavaScript
libraries, and the grammars: 35 from VS Code 1.95.0 and 55 from other
projects. The record's lesson from 3.13: the age is in what no bot reads.

**Design.** [dependencies.md](./dependencies.md), generated: every pinned
thing, its version, where the pin lives, the gate that holds it, whether a
bot reads it, when it last moved. `DependencyTableGateTest` builds it from
the poms, the workflows, the scripts, the live lane's images and the NOTICE
files, and fails on drift. Then three refresh units, C4a to C4c, each its
own package when scheduled, each with a dossier in the style of
`release310-dossier.md`.

**What is behind, read on 2026-12-29.** From public pages; nothing was
downloaded. A row that is not here was not looked up.

| Pinned | Newest | Read at |
|---|---|---|
| NetBeans platform RELEASE310 | RELEASE320, 2026-11-16 | [Maven Central](https://repo1.maven.org/maven2/org/netbeans/cluster/platform/maven-metadata.xml), [download page](https://netbeans.apache.org/front/main/download/index.html) |
| Grammars of VS Code 1.95.0 | 1.151.1 | [releases](https://github.com/microsoft/vscode/releases/latest) |
| js-debug 1.140.1 | 1.151.0 | [releases](https://github.com/microsoft/vscode-js-debug/releases) |
| JavaFX 26.0.2 (the newest 26) | 27.0.1.1, November 2026 | [Gluon](https://gluonhq.com/products/javafx/) |
| Inno Setup 6.7.1 | 6.7.4 in its line, 7.1.1 newest | [releases](https://github.com/jrsoftware/issrc/releases) |
| CycloneDX plugin 2.9.1 | 2.9.3 | [Maven Central](https://repo1.maven.org/maven2/org/cyclonedx/cyclonedx-maven-plugin/maven-metadata.xml) |
| Azure signing client 1.0.60 | 1.0.95 shown, and marked as unlisted by its owner: find out what replaces it | [NuGet](https://www.nuget.org/packages/Microsoft.Trusted.Signing.Client) |
| jQuery 3.7.1 | 4.1.0, a new major | [npm](https://registry.npmjs.org/jquery/latest) |
| Alpine.js 3.17.5 | 3.17.6 | [npm](https://registry.npmjs.org/alpinejs/latest) |
| Underscore 1.13.8 | 1.13.9 | [npm](https://registry.npmjs.org/underscore/latest) |

At their newest that day: TypeScript 7.1.2, rcedit 2.0.0, htmx 2.0.11,
Knockout 3.5.3, Backbone 1.6.1.

#### C4a. The platform after RELEASE310

**Why.** RELEASE320 is out and the product is one release behind. Nothing
is known to be broken by staying.

**Check first.**
1. The fifteen classes that reach into platform or JDK internals by
   reflection. Each asks for a name that no compiler checks, and most go
   quiet when it is gone. Into the platform: `TerminalPhosphor` (core);
   `OutputFont`, `ServerHello`, `ServerRestart`, `SilentServerErrors`,
   `ProductHomes` (editor); `TerminalDoor` (infra); `GitStatusLine` (rack);
   `PopupCensus`, `CloneRepository`, `KeymapProfiles` (ui). Into the JDK and
   JavaFX: `WindowTabsAccessibility`, `ComplexTextShaping`,
   `WebKitTextPath`, `ShapingAttach` (ui). Look each name up in the new jars
   before the version is changed.
2. The [release notes](https://github.com/apache/netbeans/releases/tag/32).
   They name changes in the language client's edits and completion filter
   (#9633, #9643), which `ServerHello` and the rename path stand on; a
   renamed key for the output window's background (#9520); and JGit 7.7.1
   with NetBinox removed and JNA made an OSGi bundle (#9483, #9576). The
   last is where the slf4j pin lives: read its comment in
   `.github/dependabot.yml`, then boot.
3. The four assumptions that the same file lists for the platform, with
   ledger items 81, 83 and 84.
4. The Java floor. NetBeans 32
   [runs on 21, 25 and 27](https://netbeans.apache.org/front/main/download/nb32/index.html),
   so the bytecode target can stay.

**Proof.** A dossier with one line per class and assumption, each looked up
in the new jars. The assembled app boots, every journey passes, and
`scripts/update-gauntlet.sh` takes an older release to it. The example
device's pom moves in the same change.

#### C4b. The grammars from a current VS Code tag

**Why.** 35 grammars are from tag 1.95.0 and the editor is at 1.151.1. New
syntax in those languages is coloured wrong or not at all.

**Check first.**
1. `NOTICE-grammars.md`, whole. It says what was changed in the vendored
   files because TM4E is not VS Code's engine: rules hoisted, dangling
   includes stubbed, dependencies named, look-behinds rewritten. A fresh
   copy undoes all of it. Run the four scripts again on the new files, each
   as the NOTICE describes: `hoist-grammar-repositories.py`,
   `stub-dangling-grammar-includes.py`, `name-grammar-dependencies.py`,
   `rewrite-grammar-lookbehinds.py`.
2. The `cgmanifest.json` beside each grammar at the new tag: origin and
   licence can have changed. Grammars have moved between repositories.
3. A commit for each of the 18 grammars from other projects whose NOTICE row
   records no version. Their age cannot be told until there is one.

**Proof.** `GrammarRegexesCompileGateTest`, `DanglingIncludesGateTest`,
`RuleLocalRepositoriesGateTest`, `GrammarDependenciesLoadGateTest` and
`ShippedSamplesTokenizeGateTest`. Then one real file per language, before
and after, looked at: a gate shows that a grammar loads and not that its
colours are right.

#### C4c. js-debug, with Node 20 and 21 measured

**Why.** The pin is 1.140.1 and 1.151.0 is out. The last bump left
work (ledger 26): Node 20 and 21 were never measured, and no breakpoint was
walked. `JsDebugServer.MIN_NODE_MAJOR` is 20 because the bundle needs a
regular expression flag that came with Node 20, not because it was run there.

**Check first.**
1. The adapter as it is, under Node 20 and Node 21, before anything is
   bumped. If one fails, the floor is wrong today and that is a fix of its
   own.
2. The new version under the same two and under 22. Its
   [package.json](https://raw.githubusercontent.com/microsoft/vscode-js-debug/v1.151.0/package.json)
   says `node >=10`. The one we ship did not load under 18, so the field
   proves nothing.
3. The release notes from 1.140.1 on, for changes to child sessions:
   `DapProxy` flattens them for the platform's client.

**Proof.** The five steps in `jsdebug/NOTICE`, with
`RealJsDebugIntegrationTest` and `RealChromeIntegrationTest` run and not
skipped. A breakpoint hit in the assembled app, in Node and in Chrome. The
`MIN_NODE_MAJOR` comment names the versions that were measured.

## D. Structure

### D1. Structure ratchets

**Why.** 33 main classes exceed 1,000 lines. `rack` has seven packages in
one dependency cycle, and eleven smaller cycles stand beside it. Tests
sleep 248 times, 102 of them in `rack` (counted again on 3.24.0, with every
`.sleep(` and `parkNanos`). Several
classes name other modules' classes, actions and windows as strings that
no compiler checks (`ExtensionDoors`, 12 names;
`VsCodeCommandSearchProvider`, 73 ids, 24 of them ours). The ids handed to
`Actions.forID` have been held to the assembled app since 3.1.0 by
`ActionIdsResolveTest`; window ids and the names loaded by reflection were
not. None of this is an emergency. All of it gets worse by default.

**Design.** Two gate classes in `application`, populations derived from the
tree: `StructureRatchetGateTest` reads the sources, and
`NamesAsStringsGateTest` reads the assembled app, so it runs with the
packaged-app gates.
- **Class size.** A checked-in list of every main class over 1,000 lines
  with its ceiling. A listed class may not pass its ceiling; a class not
  listed may not pass 1,000. Lowering a ceiling is a one-line edit.
  Raising one is possible and visible: the line carries a reason, and the
  failure message says so. A security fix is never blocked by this gate;
  it raises the number and says why.
- **Package cycles.** Computed from imports and from names written in
  full in the code. The recorded cycles (`package-cycles.txt`) may not
  gain a package; no new cycle may appear.
- **Sleeps in tests.** Per-module counts that may only fall, or be raised
  with a reason like a class's ceiling.
- **Names as strings.** Each class name, action id and window id that a
  compiled class of ours keeps as a string resolves in the assembled app:
  the two classes above, `LaunchFailure`, `DocsShots` and every other. A
  window lookup whose id the gate cannot read is listed with where its ids
  come from.
- **Dead code.** `FileOps` in `rack`'s `projectstudio` package was used
  only by its own test: both are removed.

**Proof.** One mutant per ratchet: a line added to
`ApiClientTopComponent`, an import that closes a new cycle, a new sleep, a
misspelled class name in `ExtensionDoors`.

### D2. One secret store

**Why.** Seven classes wrap the platform keyring (1,569 lines). Six carry
their own copy of the same two decisions: what to do when the keyring is
unavailable, and how to say so once. Ledger 150 records that leftover
keychain values are never cleaned and that the first attempt to clean them
"lost a value three ways". One policy written six times is six chances to
differ.

**Design.** `core` gets a small `SecretStore`: read, save, delete, with
the one policy (keyring unavailable: say it once, never fall back to
disk; never on the EDT). The seven wrappers stay as the owners of their
key names and become thin. **Step one, before any code moves:** a test
that pins every key name each wrapper produces today, as literal strings.
A changed key name is a user's secret silently gone. The leftover rule is
written once: deleting an item deletes its secret; a sweep may list
orphans and removes one only when a person asks. `KvasirKeys` keeps its
environment fallback as its own concern. Tests never touch the real
keychain.

**As built.** `core.secrets.SecretStore`. The leftover rule stands in its
class comment. Two things the design did not know. The platform's
`Keyring.save` only queues: a keychain that refuses is logged by the
platform and never reported, so a plain save means "handed over". And two
wrappers gave up an older copy on the strength of such a save; they now
read the value back first (`saveAndCheck`).

**Proof.** The key-name test (`KeychainNamesTest`) fails when one prefix
changes. Each wrapper's existing tests pass unchanged. SpotBugs clean.

### D3. Workspace files: a contract kit and a corpus

**Why.** Seven classes read and write the files a project keeps
(`.nmoxapi.json`, `.nmoxdb.json`, `.nmoxweb3.json`, `.nmoxinfra.json`, the
rack's patches and others; 3,127 lines). Each already stamps a version,
and at least API Studio and DB Studio open a newer version read-only.
They share helpers but no test says all seven keep the same laws. These
files are checked in and shared between people on different versions.
Once there are users, a format is forever.

**Design.**
- **A contract kit**: one test in `application`, where every module's jar
  is on one flat class path, asked of an enum of the seven files (corrected
  while building: an abstract class each module's test extends would need a
  test jar, and seven chances to forget one). The laws: a bounded read; a
  corrupt file goes to `.bak` and the refusal speaks; the write is atomic
  and never clobbers; a newer version is opened read-only and never saved
  over; no secret appears in the bytes written, given a workspace with
  every secret-bearing field filled; CRLF and a byte-order mark are
  tolerated. Recon first: list which law each of the seven already tests.
  The gaps are the findings.
- **A corpus**: one rich file per format as the released product writes
  it, frozen under `application/src/test/resources/compat/<version>/`. A
  gate loads every file of every folder in the current build and checks
  nothing was lost. Start with the current release; add a folder whenever
  a format's version moves. Include the drop-in formats (devices,
  templates, doctor).
- **One page**, `docs/engineering/compatibility.md`: everything a user
  keeps (project files, drop-ins, preferences, keychain names, the eleven
  module names in the update catalogue, command-line flags, Agent Port
  tool names, the Device SPI) and the rule for changing each.

**Proof.** Removing a field's reader fails the corpus gate. Each of the
seven passes the kit, or its failure is fixed in this package.

### D4. API Studio's window, split

**Why.** `ApiClientTopComponent` is 5,181 lines, 212 methods and 11 nested
types: the window, the workspace file, import and export, secrets, the
send path and the AI glue in one class. API Studio is also where 3.17 to
3.22 added the most (runner, cookies, OAuth) and where reviews found the
most. The module has 987 tests, which is what makes this safe to do now.

**Design.** A strangler, not a rewrite.
1. Recon: every method, grouped by concern; every test that reaches into
   the window by name.
2. Extract by least Swing first, one extraction per commit, the module's
   whole suite after each: the workspace session (load, save, heal, the
   newer-version state); import and export; the send path, behind a small
   `Questions` interface the window implements, so that what a person is
   asked stays testable without a window; the AI glue.
3. Targets: the window at or under 2,000 lines; nothing extracted over
   800; the D1 ceilings lowered in the same commits.

Recon found two limits. The write half of the workspace file and the token
slots stay in the window: five gates read those methods by their
declaration, `private` included, and both have several callers there. And
those four concerns are too few to reach the target, so the panes (answer,
tree, history, Auth, the bar), the runner, the environments and the copies
go out as well. The gates that read the window's source read it with its
parts (`WindowSource`).

**The risk is consent.** The record's pattern: a question is for what was
shown. The review brief for this package is exactly that: after the
split, is any question asked with different text, from a different
thread, or before the value it covers was final?

**Proof.** No test changed except by a moved import. The module suite and
the application gates green after every commit. The docs forge's API
Studio pictures identical before and after. A walk: send, run a
collection, import a file, the OAuth dialog.

**As built (3.24.7, 2026-12-30).** 1,987 lines in the window and no part over
800. The gates that read the window's source follow the code into the parts
through one helper, `WindowSource`, which names every part; a part it
does not know fails the test. Splitting it brought out two defects that were
older than the split, each fixed in a commit of its own: an edit typed while
another project was being read was lost, and the event thread waited for the
keychain.

### D5. DB Studio leaves `rack`; the trust rule's move, designed

**Why.** `dbstudio` depends on all of `rack` for one class,
`rack.docker.DockerClient` (five references). `rack.service` takes 136
references from sibling modules, and the trust rule
(`WorkspaceTrust`, 1,437 lines: the rule, the store, path identity and
the texts) lives there, reached by `core` and `web3` through a lookup that
is null when `rack` is absent.

**Design, part one (build).** `DockerClient` moves to `core`. `dbstudio`
drops its dependency on `rack` and leaves its friend list. The filtered
Docker view the docs forge uses must move with it and still hold
(`DocsForgeDockerViewGateTest`): the owner's containers never appear in a
picture.

**Design, part two (built in 3.24.15).** A design note in this
file for moving the trust rule and store into `core`, leaving the dialogs
in `rack`. The known trap: the store is
`Preferences.userNodeForPackage(WorkspaceTrust.class)`, so the node's path
is the class's package. Moving the class moves the node and forgets every
grant with no error. The node path must first become a literal pinned by
a test. Build this only when B5 and B6 are done.

**What moving it takes (written 2026-12-29, corrected as it was
built).** Read from the source: `WorkspaceTrust` (1,508 lines) held four
things in one class: the store, the rule, the wording and the dialogs.

1. **Pin the node first, in a commit of its own.** Four classes of
   `rack.service` call `Preferences.userNodeForPackage`: `WorkspaceTrust`
   and `FoldersAbove` for the grants (children `trusted` and `above`),
   `KvasirConsent` and `AskKvasirModel` for the assistant. All four
   land on `/org/nmox/studio/rack/service`. The two that move take
   `Preferences.userRoot().node("org/nmox/studio/rack/service")` through one
   constant (`TrustStore.NODE`). The assistant's two stay where they are, and
   so does their node. `TrustNodeTest` writes the old store by hand and has a
   freshly loaded rule read it. The path keeps the word `rack` for good: it
   is a name on people's machines, like a keychain name.
2. **Split before moving.** The rule and the store (`isTrusted`, `trust`,
   `withdraw`, `start`, `startHere`, `mayStart`, `trustedRoot`,
   `neverOffered`, the caches) become `core.trust.TrustRule`, over a
   `TrustStore` that nobody outside the package sees. They need
   `OwnFolders`, `FoldersAbove`, `GitWhere`, `GitProgram` and
   `KeptElsewhere`, so these go along, seen by nobody either. The words, the
   three dialogs, `folderFor`'s question and the notices stay in `rack` as
   `WorkspaceTrust`, which keeps its public methods and hands them on: 48
   source files name it. The ones that name its nested types (`Start`, `Above`,
   `StartAnswer`, `Git`), which the rule returns, change with the types; the
   others do not. `CommitHooks` (3.24.14) stays in `rack`: it asks, with
   `WorkspaceTrust`'s question and in its words. No text moved, so no bundle
   did.
3. **One seam back.** The rule tells grant listeners, and whoever keeps a
   record of what it has said (`SpokenRefusal`) when that is worth nothing
   any more (`whenForgotten`). It does not ask for the open folder, as this
   note once said: only the question's words name it. The question itself
   goes through `TrustQuestion` in `core.spi`, which `rack` implements.
   With no `rack` there is nobody to ask, and the answer is no. Four
   callers of `TrustGate.find()` read a null: git's ceiling, the batch
   files and Contract Studio's stored address took it for a no already; its `forge` buttons
   took it for a yes and do not now.
4. **Then `TrustGate` goes.** `web3` calls the rule itself. `core.process`
   cannot: the rule starts git through `core.process`, and two packages that
   name each other are a circle `package-cycles.txt` does not take. It asks
   through `core.process.FolderTrust`, which `core.trust` answers from the
   same module; where nothing answers (a test's own lookup), no folder is
   trusted.
5. **Who may write.** `rack`'s exports were locked to four friends. `core`
   has none, so `TrustRule.trust` can be reached from every module.
   `SpawnSiteTrustLedgerTest` names each class that stores a yes or takes
   one back, and a new one fails there.

**Traps.** The ledgers name classes by package (`SpawnSiteTrustLedgerTest`,
`Starts`, `SpawnSiteTrustLedgerTest.NOT_ENDED_WITH_TRUST`). The translated
texts are the bundles of `rack.service` in fourteen languages and must not
move. `GitWhere` starts git, so its row moves into `core` as
`DockerClient`'s did. The tests' own scratch node (`trusted-test`) must
move with the store, or the tests write the person's real one.

**Proof, when it is built.** A grant made by the release before it is
still a grant; a build without `rack` starts nothing in an untrusted
folder; the two trust ledgers are green with only package names changed.

**Proof of part one.** `dbstudio` compiles and its tests pass with no
`rack` on its classpath. This package adds the table of which module may name which
sibling, as a test (`ModuleTableGateTest`), and in it `dbstudio` names only
`core`.

### D6. Contract Studio's and DB Studio's windows

`Web3StudioTopComponent` (3,689 lines) and `DbStudioTopComponent` (3,405),
by D4's recipe, one package each, only after D4 has shown the recipe
holds. `Web3StudioTopComponent` also starts processes and makes trust
decisions; its review brief adds the spawn laws.

Recon for Contract Studio. Seven parts went out by concern: deploy, call and
send with the question before a broadcast (`InteractPane`), the Watch tab,
the token line, the lookups, the imported ABIs, the size and gas tables, and
`ForgeRuns`, the only class of the window that starts a process, so the
spawn ledger, the census and the journeys name it and nothing else moved.
The one write and the reload stay, as in D4, and so do both scans, the
networks with their secret addresses, the tree and the address book: the
tests read those by their declaration, and the target was met without them.
The module's coverage floor counts every class but the window, so a part
that leaves it needs tests of its own: `StudioFixture` drives the window
with a chain made of a map and a person made of a queue of answers.

**DB Studio.** Recon found a limit like D4's. The connections and what ends
them stay in the window: the backends and their lanes, Connect, Test,
Cancel, every way a connection leaves, the gestures that add, edit and
remove one, and both halves of the workspace file. Gates read those methods
by their declaration, `private` included, and all of them meet in `retire`.
What goes out is `StatementRuns` (Run, EXPLAIN and Apply), `ResultsPane`,
`ConnectionsTree`, `SavedQueries`, `RunHistory`, `ConnectionOffers` (what
`.env` and Docker name) and `PendingConnections` (confirmed, and not in the
file yet).

The risk here is a person's rows. The review brief: after the split, does
the question before an Apply still name the very statements that are run, on
the connection the grid was read on, and is anything but Apply still a no?

**As built (3.24.7, 2026-12-30).** Contract Studio's window has 1,820 lines
and DB Studio's 1,642. The review of Contract Studio found that a dialog runs
the event thread, so a project change goes through while a question is open
and the answer then met the next project. The same was true of the other two
windows, and all three now take the project when they ask and compare it when
they are answered (`leftSince`, `reloadedSince`). It is a rule for every new
question in a window that follows the project. The review of DB Studio then
showed that the question is only half of it: what is read or run after the
answer, and a balloon pressed later, need the same look when they land.

## Held, with the condition that reopens each

These were considered and are deliberately not in the plan. Most carry a
verdict in the ledger already; the plan agrees with it.

| Not now | Why | Reopens when |
|---|---|---|
| One lexer pipeline for JavaScript and the rest | The custom path is 2,994 lines and regex-aware; outline and LSP are already shared | A fixture comparison across a corpus shows TextMate is equal |
| One JSON library copy | Nine module copies exist because a shared one breaks across classloaders | The classloader limit goes |
| Renaming or merging modules (`project` is six classes) | Module names are in the update catalogue users' copies read | Never without an update-path design |
| Own LSP client | The platform's lacks `registerCapability` and binds per project and MIME; two proxies cover today's needs | A third proxy is needed, or a user needs Tailwind's server |
| Native launcher (ledgers 118, 138) | Replaces a notarised, proven start path | Finder hand-over is asked for, or the Windows launcher defect is seen again |
| Process groups and Job Objects (ledgers 125, 38, 40) | A native wrapper per system; the last attempt killed a browser | An orphan is reported |
| Splitting `RackDevice` and breaking the rack cycle | 53 devices ride on it; the ratchet holds it | After D4 and D6, if the recipe held |
| Parallel Maven in CI | Tests write real preferences and hold fixed ports | Those two are removed first |
| Remote development, always-on completion, Agent Port execution | Features; the freeze stands | A user asks, and the owner decides |
| Creating a real cloud server | Bills the owner | The owner says yes; until then the docs say create is unproven |

## Decisions for the owner

None of these blocks the packages above. Each changes what is true of the
product on other people's machines.

1. **Windows code signing.** Still the largest gap before showing the
   product: an unsigned installer meets SmartScreen, and winget and Scoop
   wait on it. Deferred at 3.5.12, ranked second in the product plan.
2. **Branch protection on `main`.** Today only a script on one machine
   enforces the checks. A repository setting; needs a yes. Best turned on
   after C1, with the macOS job not required while runners are short.
3. **The macOS lane when GitHub has no runner.** The full verify already
   runs on a Mac before every push. Should a recorded local verdict for
   the identical tree count when GitHub cannot supply a runner after four
   tries? This would weaken a rule; it is the owner's to decide.
4. **Private vulnerability reporting.** SECURITY.md names it; it was
   recorded as off on 2026-12-23.
5. **About 25 pictures** that show a home path, a LAN address or an email
   address.
6. **Intel Mac and Linux arm64** builds, and the package channels of the
   product plan's third bet.
7. **The Apple Developer ID is one person's.** A lapsed agreement held
   3.13.0 for six days. Worth knowing; nothing to do unless that changes.
8. The launch date, the positioning line and the sentence on how the
   product is built stay where `product-plan-3.14.md` left them.

## Measurements

Taken by reading on 2026-12-26 at `082951bdc`. Nothing was built or run
for them except read-only `gh` calls. Line counts are physical lines.

| What | Value |
|---|---|
| Main code | 1,202 files, 246,159 lines |
| Test code | 1,457 files, 249,894 lines; 1,410 test classes |
| Largest modules, main lines | rack 70,480; editor 51,340; ui 32,429; apiclient 21,403; dbstudio 18,599 |
| Main classes over 1,000 lines | 33 (over 500: 99) |
| Largest classes | `ApiClientTopComponent` 5,181; `Web3StudioTopComponent` 3,689; `DbStudioTopComponent` 3,405; `JdbcCore` 2,402; `IrcTopComponent` 2,372 |
| Law tests (gate, ledger, census, contract) | 173, of which 93 in `application` |
| Tests run in CI | 10,471; skipped: Windows 469, Linux 133, macOS 128 |
| `Thread.sleep` in tests | 220 (rack 101) |
| Process starts | 4 `new ProcessBuilder` sites in 3 files; everything else through `ProcessSupport` |
| HTTP clients built outside `HttpClientFactory` | 0 |
| Keyring wrappers | 7 classes, 1,569 lines |
| Workspace IO classes | 7 classes, 3,127 lines |
| References into `rack` from siblings | ui 108, editor 82, tools 43, project 12, dbstudio 5 |
| Ledger | 39 open, 18 standing by verdict, 10 closed with a live remainder |
| Localisation | about 4,295 English keys, 14 other languages, 88,269 translated lines, 378 translated documents |
| CI wall time, clean runs | median 22.4 min; macOS 20.3, Windows 13.8, Linux 12.1 |
| CI runs losing a macOS runner | 15 of the last 40; 23 of 52 macOS attempts since 2026-12-24 |
| CI runs with a real test failure | 10 of the last 40; 2 passed on rerun |
| Release wall time | median 43 min, of which the two notary submissions about 38 |
| Release | 21 assets, 11 NBMs; installers 216 to 307 MB |

What was not measured: a full local build time, coverage beyond the
configured floors, whether newer upstream versions exist, and anything
that needs the app running.
