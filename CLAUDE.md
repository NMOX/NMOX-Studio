# CLAUDE.md

This file provides guidance to Claude Code (claude.ai/code) when working with code in this repository.

## Project Overview

NMOX Studio is a NetBeans Platform-based IDE for modern web development, with first-class polyglot support (JS/TS, Java, C/C++, Python, Ruby, Rust, Go, PHP, shell + configs), NPM integration, project templates, and build tools. It's built as a multi-module Maven project with the NetBeans Rich Client Platform (RCP).

**Status**: shipping (v3.24.36) — **What another program wrote is known to the language servers.** Ledger 201 and 193; the packages of `docs/engineering/dx-plan-3.25.md` (2027-01-01) are done but P3, so what is next comes from its held list and the ledger. FILES CHANGED OUTSIDE: `ChangedOutside` (editor) stands between the platform's client and a server and tells it what `FileWatcher` saw; what each server needs to look again was measured (`scripts/probes/servers-that-see`), and one that needs a save is a line of `WHEN_SAVED`. We do not announce that we can watch: a server that hears it stops looking itself. A new server is measured there. A LAUNCHER NEEDS A ROW: every server that `LanguageServers` starts is in `LanguageServerCatalog` with the command that installs it. LESSONS: a space of the kind `page` names no command; the IDE serves it. LOG: the platform writes `messages.log` some seconds late and begins a new one at each start, so whoever reads it calls `LoggedErrors.writeOut()` first, and the session before is read by `LastSession` (`.1`, or `.2` where this one grew past a megabyte). A file `var/nmox-session` lies there while the app runs: still there at the next start, the last one crashed. An error of ours is a SEVERE record whose first frame that is not the JDK's is `org.nmox.`; it is said once for each kind (`LoggedErrors`), so a refusal that the person has been told of is logged as a WARNING. ADDRESS OF A REPORT: no `labels=` in it, GitHub answers a stranger with 404. The journey `crashed` kills the app. CHANGED ENGLISH: a sentence of the app that is reworded is a line of `docs/i18n/behind.txt` (`EnglishMovedLedgerTest` prints it) until its fourteen translations have followed; when they come with it in the same change, run that test with `-Dnmox.docs.write=true` instead, and the same after adding a sentence. CONTRIBUTORS' PAGES: their commands run word for word in a fresh clone and they never send anybody to this file or to plan.md (`ContributorPathGateTest`). FRONT PICTURES: the clip and the pictures of the shop come from the forge (`NMOX_SHOTS_ONLY="demo-shop rack-cables editor"`, then `scripts/make-clip.sh`), need Node 22.18 (`NMOX_SHOTS_NODE`), and a changed picture is a changed row of `pictures.txt`. DEMO: `examples/demo-shop` is walked by the journeys `demo-shop` and `first-cable`; its mistake stays in. INSTALL LINE: one, the same on every page, read from the README by the Installed boot workflow. WHAT IS NEW: a release that lets a person do something new adds a line to `docs/whats-new.md`. WIDTHS: a divider stops at `getMinimumSize`, and a split counts its hidden side too. DEVICE FILES: the shelf looks at `~/.nmox/devices.d` every second while it is shown, off the event thread; what was refused or not read is a `UserDevices.Remark` and a row at its top, never a log line alone; a key `DeviceFile` learns is a word in `DeviceNotes`, a property in `docs/schemas/device.schema.json` and a row on the page (`FileSchemasGateTest`, `DeviceFileDocsTest`), and an unknown key stays a remark, never a refusal. PLUGINS: `scripts/example-plugin-check.sh` builds `examples/uptime-device` in CI against the core jar of the app just assembled, the way `docs/device-spi.md` tells a stranger to; the journey `own-plugin` loads it with `--reload`. EXAMPLES: `examples/devices.d` is on every shelf, `examples/community` is to copy from. MCP: `McpProtocol.VERSIONS` are the revisions the port speaks; one it does not speak is refused with 400 in plain words, never as a JSON-RPC error, because that is how a client of 2026-07-28 knows that it has to begin with `initialize` (ledger 197). The forms of the clients are `AgentClient.ALL`, each read in that client's own documentation with the address and the day in the tutorial's table, and a form that cannot be confirmed is left out; the journey `agent-client` connects with both official clients every night. KVASIR'S KEY: `KvasirKeySetup` is the one form, and a new door to KVASIR asks `whenReady` before it lets anybody type. WHICH KIND: `ProjectInspector.detectKinds` puts a language whose manifest lies in the folder itself before a Node, Bun or Deno one folder down, and Run falls back to that one where the folder's own kind starts nothing; the shapes of real repositories are the table of `RealRepositoriesTest` and the journey `real-repository`. OWN PYTHON: `ProjectPython` (core) puts the project's `.venv` in place of a plain `python`, `pip` or `pytest`, only in a trusted folder; no other program is taken from there. WORKSPACES: `Workspaces.around(dir)` is the repository a package belongs to, and its lock file, its packages and its install are asked there. PLAIN PAGES: a folder with an `index.html` and no script is served by `core.process.PlainServer`, a small program of ours started like any tool (this computer only, nothing outside the folder, no dot file, no request under a name somebody else can own); in the app our classes lie in `jar:file:…!/`, which only a journey shows; nothing of ours asks for Python or `npx` to serve a page except the learning spaces (ledger 193). MISSING TOOLS: what installs a tool is a line of `install-hints.txt` for each system, read through `InstallHints`; `ToolLocator` asks again for a tool it has missed and keeps one it has found, and `-J-Dnmox.tools.list=<file>` names the only folders it may look in (journeys `nothing-installed`, `no-tools`). FIRST EDIT: after Create the file to change is open (`FirstEdit`, from `ExperimentGuide`); First Steps is project, run, change. SURGE announces only an address the server printed, or its port once `LoopbackUrls.answers`; the first line of output is npm's own. WORDS: a window says "open a project", never "aim" (`SaysOpenNotAimGateTest`). PORT IN USE: `PortBusy` (engine) says it, `PortField` (devices) shows who holds it. JOURNEY `saved-and-seen` needs a runtime with JavaFX and is left out without one; an incremental build drops message keys, so a module's tests are run with `clean`. AGENT PORT: whatever leaves through it that a run printed or was started with goes through `SecretShapes` first (`StreamSecrets` for the lines, which come one at a time and are read with those before them), and the files it never reads are one list of names, `TextSearch.SECRET_NAMES`, which the user guide prints and a test compares. FRONT PAGES: a promise of the site, the tour or the features page is a row of `promises.txt` like the README's. MASTER PASSWORD: `NoKeychain.chosen` means that there is no keychain OR that it was not opened, so nothing may be taken for gone on its word: what is removed or replaced then is noted in `StillThere`, and a field that is blank deletes only what it had shown; `-J-Dnetbeans.keyring.no.native=true` brings the platform's window up on any system (journey `master-password`), and its words are ours in `branding` (`keyring-fallback`). LATE EVENT THREAD: `scripts/probes/slow-window` delays it under any module's tests. LINKED FOLDERS: a junction, which npm makes on Windows, is no symbolic link to Java and its walks go through it; `core.util.Trees` is the one place that walks, copies and deletes a folder and the one that is asked `isLink` (`TreeWalkGateTest` counts the compiled calls), a symbolic link is copied as a link, and Windows deletes a read-only file only after the mark is taken off (`deleteOne`); a test makes its link with `LinkedFolder`. LATE ANSWERS: a run or send that ends after its project was left goes to THAT project's personal state (`HistoryPane.recordHistory`, `RunHistory.ran`), and a reading of the project that began before gets it too. LINKS TO ANOTHER COMPUTER: `no-shares.cjs` reads each link on the way of a path, and never opens it; a server that is no program of Node's cannot be kept from one, so the folder and its repository (or the folder above) are looked through first (`LinksElsewhere`, on the side lane of `ServerHello.asked`), and it waits for trust where one is found; both name what may pass (a drive, a volume, the project's own machine), for Windows has more spellings than a list of refusals. REMOVED SECRETS: a keychain that is locked or was told Deny answers a read as if nothing were there, so null never proves that something is gone; `SecretStore.delete` notes the name first (`StillThere`, a fingerprint), nobody is given what lies under a noted name, and only a value saved there and read back (`holds`) ends the note; it waits for the keychain, so never call it on the event thread. RUN ONE FOLDER DOWN: `WebProjectActionProvider.startOf` says what starts and where, and trust is asked about the project AND that folder, which may be a link. TEST HOME: `user.home` of every module's tests but `application`'s is `target/test-home` (root pom, `config/test-home`); a test that needs the person's real home says so. A LINE OF OUTPUT over a cable is `Signal.line(text, err)`, and a listener that has to know the stream is a `CommandExecutor.Lines`. NMOX ON WINDOWS: `nmox.exe` (`packaging/windows/nmox.cs`, built by both workflows with the same step) stands before `nmox.cmd`, reads its raw command line and hands it on in a variable; only the installer brings it, never an in-app update. SAVE PATCH: the rack and its project are taken together by `RackService.toSave()`, null while another project is being opened; `setProjectDir` names the folder before the rack changes, so never read the two one after the other. WHAT IS REFUSED: a late answer a person typed is shown with a copy button (`WhatWasTyped`), and an edit the disk refused stays until it is written. WINDOW AND DISK: what a faceplate shows of the disk is read on a lane of the device (`BlackboxDevice.DISK`): the question is written down with its project, the answer counts only for that question, and the line says what it can without it; a program whose end is waited for elsewhere needs a hook of its own at the app's end, and a REPL is asked to go before it is told to (`InteractiveProcess.stopAllNow`): what a TERM interrupts is lost. PATTERNS: a repeated group may take each character in one way only; `nothingDoubles` times every pattern of every grammar on repeated pieces, and a rewritten pattern is compared with the old one on random lines, place and groups. GIT WINDOW: JGit asks for the settings on its way to a program, and `HookReader` (rack) puts an empty layer there that asks `HookGate` for a hook and `RemotePrograms` for a remote's `uploadpack` or `receivepack`; a No is thrown as an exception the git window knows, with the sentence in it; a repository that cannot be told is a question, never a yes; the gate is put up on a thread of its own (`standSoon`), and `whereProgramsStart` lists every place in JGit that starts a program. FILTERS: `FilterRegistry` stands in front of JGit's map of its own filters and `FilterGate` asks for EVERY filter, the person's own too (Git LFS starts what the repository names; `python3 -m` loads what lies there); after a No the file passes unchanged, because stopping left half-written trees, but a stash stops; where no command of the window runs (a file deleted in the IDE) nobody is asked, and JGit names the repository only at the second step (`FilterGate.filter`, `FilterPasses`). `GitCommand`, `GitAnswer` and `GitQuestion` are shared by hooks, filters and remotes. GRAMMARS: a file from VS Code goes through the four scripts named in `NOTICE-grammars.md`, and joni misreads what it does not refuse, so compare the colours a person sees (`textmate-phosphor-colors.xml`, not scope names), old against new, over real files; C++, R and YAML stay at 1.95.0 on purpose; `.css`, `.scss`, `.less` and `.html` files are the platform's lexers', ours colour blocks inside other files. DEBUGGERS: the platform's client writes a file's name from a file address (`/C:/…` on Windows) and `PlatformPaths` puts it right in both directions; it ends a session only on the word `terminated`, so whoever owns a link says it (`DapProxy`, `ChildRelay`), answers what is still open, and holds no lock and no write while the adapter waits to be stopped. A refused launch is dropped by the client: `onRefused` hands it on, and js-debug's server does not even answer one, it prints the error and hangs up (`JsDebugServer.lastError`). The person's own Python is asked for debugpy on trust, and only its "No module named 'debugpy'" is called missing. The set `debuggers` of `scripts/journey.sh` hits a breakpoint in a real Chrome, Python and Go every night; a test green under Git Bash may be red in Windows' own shell. PICTURES: a scene of `docs-shots.sh` may run its project; its yes goes through `DocsStaging.trust`, which stores in memory or not at all (`ForgeKeepsNoGrantGateTest` reads every `DocsScene`). KVASIR: it is sent at most five lines of either stream, chosen by `ErrorLines` and only when the run has failed, from its beginning and its end; `core.secrets.SecretShapes` runs over each stream as ONE text before a line is chosen or cut (a key lies across lines), and again in `FailureContext`; when what is sent grows, the consent gets a new preference name, the old yes counts for nothing, and the dialog says why it asks again. KITS: a page that loads any version of a library keeps it (`ClassicKit.loadedBy`), so a raised pin never loads a second copy. MAVEN: the floor in the root pom is what the plugins' own descriptors ask for (`ContributorFloorGateTest`); the enforcer stays at 3.7.0. PLATFORM 32 is held for NetBeans 33 (`release320-dossier.md`); a test JVM's shared pool has two threads, so a test that needs more brings its own. THREADS OF THE WINDOW: making a Swing component takes AWT's tree lock, so no lock of ours is held around it (`BuiltOnce`, `TreeLockTest`), and SpotBugs' thread groups are excluded by field or method only (`ThreadExclusionsGateTest`). TOKENS: a token of the lexer that changes shape changes for occurrences and completion too. TRUST RULE: `core.trust.TrustRule` is the one rule and the only way to its store; `WorkspaceTrust` (rack) keeps the question and its words, a module without the rack asks through `core.spi.TrustQuestion`, and `core.process` through `FolderTrust`. A yes is stored, or assumed (`startAssuming`), only by the classes `SpawnSiteTrustLedgerTest` names in full. A preference node is written out as a name, never taken from a class that may move. When code moves, every gate that looks for its old name is run against a violation that uses the new one. LAUNCHER: the Windows launcher takes the last `default_options` line as it stands and expands nothing, so what we write into the user's conf there is whole (`LanguageFile`, ui); a state that stops the start is mended by the setup (`MendLanguageLine`), and what the app writes for its own next start needs a journey that starts it twice (`language`). HOOKS: for a commit the question stands at the platform's commit window (`CommitHooks`, rack), the one way to a commit, and JGit itself is asked what would run; where no trust can be stored (home, `~/NMOX`) or is not known in time it is a question for this one commit and never a refusal; `CommitHooksPlatformTest` holds the platform's names. TLS: what a connection does is `TlsMode` (dbstudio), each value measured against a server of the test's own; a name like `verify-full` is not a measurement. REPORT: a problem report is public, so `SecretShapes` runs over the whole text before anything is cut (`logPart`, `errorPart`), its patterns are linear, and a new service's key shape is a line there and in `nothingGetsThrough`. MACS: `main` skips the Mac when its tree is the green pull request's (`scripts/already-built-on-a-mac.sh`; every doubt builds); a lane with `continue-on-error` ends with `scripts/red-macs.sh`. APPLE: `notarize.sh` hands a file in once and asks about the same submission until there is a verdict. REFUSED SECRETS: `SecretStore.save` waits for the keychain and reads back, so never call it on the event thread; what was refused is held in memory until the end, one memory for the whole app, and said once; whatever is noted about a value (which server a key is for) is written only when the value was kept (`NoKeychain` is how "this system has none" is known; `handOver` is for an owner that tells the person itself). NOT IN THE FILE YET: what a project's file refused is kept in the personal state and taken up at the next open (`PendingConnections`, `PendingDeployments`); keep it before the save that carries it, let it go in the task of the write that landed. LINKS: `AtomicFiles` follows a link only for a `.nmox*` file, to an existing file of the same name. A page a kit changes goes through `KitFiles.rewrite`. RUN: `RunEntry` (rack) is the one table for what Run starts where a tool has no word for it. An install hint in the catalogue is a program and is run two ways, pasted in a terminal and by SOLDER without a shell. NO WAY OUT: a server that starts without trust starts through `NoWayOut` (a proxy that leads nowhere, and on Windows `no-shares.cjs`, which refuses Node any path on another computer and goes with what it starts); a grant ends it and the next one may ask. `ServerTrust.Asks` says what each was seen to ask for, by `scripts/probes/servers-that-ask`: a new server that may start without trust needs a case there; gopls and taplo wait on Windows. An address in a project's file is called only when the person chose it: name and address together (`ChosenNetwork`). LEFT OPEN: a `@TempDir` that cannot be given back fails its test with the file and its holder (`config/test-support`, `NothingLeftOpen`, compiled into every module); mend the test or its fixture's `close`, never the setting. A lane with several places is filled, not asked with one empty task; a wait that reads a window from outside its thread lets one more event pass. SOAK: run `scripts/soak.sh` over changed tests before a push; a push to `soak/**` builds the commit ten times on Linux and Windows, and every red there is a fix or a ledger line. CLOUD: what is billed is made only where its id can be written down: `CloudOperations.deploy` refuses a read-only design and a folder that takes no deploy log, each id goes to the log as it comes, and the client runs only the plan its graph needs now. PROMISES: each sentence of the README's facts and laws, of SECURITY.md's promises and of the FAQ's part on the network is a row of `promises.txt` with the test that holds it or the ledger item that limits it (`PromisesLedgerTest`); a new class that opens a connection is told of in the FAQ. A FENCE is proven by a request that fails against it, before anything runs behind it. A mask in a layer takes every file of its name, ours included. PROJECT SECRETS: a secret whose name comes from a shared project file is kept through `core.secrets.ProjectSecrets`: the folder is in the keychain name, and a database password is one entry with the server it was typed for (`Passwords.server`). `read` gives it out for that server only; a worker calls `PasswordQuestion.settle` (DB Studio) or `OlderAddress.settle` (Contract Studio) before it reads, never inside a lock the event thread takes. A new owner of such a secret goes through `ProjectSecrets` too. QUESTIONS: a modal dialog runs the event thread, so a project change, or a pull that re-reads the same file, goes through under an open question. Either hand what was asked about along from before the question, or compare after it through `core.util.AskedIn` and say it when it was left; a comparison whose verdict is ignored, or whose "asked" is taken after the answer, passes the test and protects nothing. The same for a balloon, a menu, a chooser, a window of our own and a late result. Every question is a row of `asked-in.txt` (`AskedInLedgerTest`). In the product a project change mounts ANOTHER rack and disposes the devices of the old one: test over `new RackService().getRack()`, not only over a bare `new Rack()`. GIT: never `reset --hard` in a person's tree; what a failed attempt staged is taken back with `--merge`, and only when it is exactly what was fetched. WINDOWS IN PARTS: the three studios' windows are split by concern; a gate that reads such a window's source reads it through its module's `WindowSource`, and a new part is a line there. A part that leaves a window counts for the coverage floor, which skips the window; four of API Studio's parts are still left out of it by name (`pom.xml`, `ImportExport` to `ResponsePane`), and package S1 of the work order takes them back in. SECRETS: `core.secrets.SecretStore` is the one class that calls the platform's keyring; a class that owns names holds the names only, and `KeychainNamesTest` pins each. The platform's `Keyring.save` only queues and never reports a refusal, so a plain save means "handed over": before an older copy goes, use `saveAndCheck`. A name two windows write is announced with `writtenElsewhere`. EDGES: `ModuleTableGateTest` lists which module may name which; before adding one, ask whether the class belongs in `core`. A class of core that starts a process is a row of the spawn ledger like any other; only `core.process` hosts the primitives. PINS: `docs/engineering/dependencies.md` is generated; after a pin changes run `-Dtest=DependencyTableGateTest -Dnmox.docs.write=true`. FOOTPRINT: size, memory and start time come from `scripts/footprint.sh report` only (Installed boot writes a row for each release); after a release, quote the new macOS row in the FAQ and here, or leave both. WAITS: a test class that takes the same time in every build is waiting; ask the slow process where it stands (`faulthandler`, `jstack`) before explaining it. "Nothing was started" is proven by a pipe every descendant inherits (`TerminalCommandGateTest.runToTheEnd`), never by a sleep. A server in `scripts/` does not look its own name up, and a wait for a server gives each connect a limit. THREADS: the platform opens a project, and so restores its rack, on its own "Opening projects" thread; a control that a restore and the event thread both touch changes under one lock (`Knob.choosing`) and tells its listeners outside it. LIVE LANE: `scripts/live.sh` holds a table of real servers (databases, Keycloak, an Ubuntu with its own docker); each runs its live test nightly, then again with a wrong credential, which must be refused in the server's own words. A new live test or a new major version is a line there. DEPLOY: what the Dockerfile COPYs out of a build folder travels, and only that (`CopiedSources`); `build`, `dist`, `out`, `target` and `coverage` are source only under `src`. TRUST TABLES: a language server is READS only when `scripts/probes/servers-that-read` has tried it on Linux and Windows (`ServerTrust.Entry` names the measurement); six of sixteen were wrong, clangd among them. A probe proves what its trap holds and no more, needs a control that must say RUNS, and a server that answered nothing proves nothing. A name left out of `FoldersAbove` needs a case in `scripts/probes/left-out-above`. A bare repository has no `.git`: ask `GitFacts.repositoryAround` about trust and `repoRoot` about the working tree. After each journey the census (`Starts`) names who started every process and fails on a stranger. UPDATES: the update centre's address is `nmoxupdate:https://…` (`ui`, `ReleaseUpdates`), and nothing the release's own certificate did not sign reaches the platform; the platform's `trusted` flag means "do not look at the signature" and is written as `false`, never left out (a user directory keeps the last value). A new key needs a release that holds BOTH certificates first (`docs/engineering/nbm-signing.md`). PROJECT FILES: the seven `.nmox*.json` files answer one set of laws (`ProjectFileLawsTest`), one example of each is frozen per release (`ProjectFileCorpusTest`): a new field needs a new version (`docs/engineering/compatibility.md`). A window takes the file's stamp BEFORE it reads. Only the product's OWN files may carry a byte-order mark (`BoundedReads.readOwn`). STRUCTURE: `StructureRatchetGateTest` holds class size, package cycles and sleeps in tests; to raise a line, add `+<lines> <why>` beside its first number. WINDOWS: a test left out on a system says why in its annotation (`LeftOutOnWindowsLedgerTest`), and a program's `PATH` is set with `ProcessSupport.setVariable` only. EVERY START THAT RESTS ON TRUST GOES THROUGH `StartedIn.start` (core): it refuses where trust was taken back; asking `WorkspaceTrust` earlier is not enough. LANGUAGE SERVERS are greeted by the product, beside the platform client's lock (`ServerHello`): a provider that returns null means "not yet", never "missing", and the editors are sent round again only when an answer CHANGES. JOURNEYS: `scripts/journey.sh` drives the assembled app and checks the outcome from outside; a new starter needs a journey, a new spawn site a door in `Journeys.DOORS` or a reason in `NO_DOOR`; informational until ten green nights in a row (B1d). A check is proven by what it turns away, never by a walk that saw nothing. Ledger and plan tables are generated: after a new CHANGELOG heading or a changed status line run `-Dtest='LedgerStatusGateTest,PlanStandsGateTest' -Dnmox.docs.write=true`; a release's lessons go to the top of `journal.md`. THE RULES: one independent review per unit, then the reviewer's probes run again on the fixes; an open blocker goes to the owner; agent probes and Maven run under `env -i`; a unit branch is folded by cherry-pick or as one patch, never squash-merge; a CRLF clone runs the tests before the first push; a walk removes its own grants from the real trust store. Earlier status paragraphs and the per-version history live in `docs/engineering/status-history.md`; `CHANGELOG.md` is the full record.

## Working Method (read before coding — human or AI)

The long-form culture lives in CONTRIBUTING.md ("How this house
works"), docs/engineering/plan.md (what stands: the method, the laws, the failure
patterns), and docs/engineering/codebase-guide.md (the five RCP ideas
+ house laws with their origin incidents). The operational
distillation:

**The unit shape.** Recon first (decompile/probe the platform, never
folklore) → build with tests in the same change → **walk it in the
ASSEMBLED app** (`application/target/nmoxstudio/bin/nmoxstudio`,
throwaway `--userdir`, `-J-Dplugin.manager.check.updates=false`) →
review the fresh code with hostile lenses within a day or two → docs
truth (CHANGELOG + README + user guide in the same ship). Most real
finds come from the walk and the review, not the first write.

**The proof protocol.** Interesting tests are mutation-proven: break
the code the way the test exists to catch, watch the NAMED test fail,
restore, watch it pass. Only full verdict lines count
(`Tests run: N, Failures: N`) — a missing verdict is a failed run.
Commit work BEFORE any mutation; a bare `git checkout --` restore has
eaten uncommitted fixes repeatedly. Test each OR-branch alone;
equivalent mutants get documented and structurally pinned.

**The standing laws** (each paid for by a shipped bug): refusals
speak — nothing fails silently; secrets are keychain-only; no spawn
of project-controlled code without Workspace Trust BEFORE the spawn
(SpawnSiteTrustLedgerTest classifies every site, ServerTrustLedgerTest
every language server: most servers RUN what they analyse); every read bounded;
writes atomic + never-clobber (corrupt files → `.bak`); no disk/process
work on the EDT (named RP, newest-wins, EDT apply); a result belongs
to the workspace that produced it (re-aim clears everything armed);
every runtime invariant over a checked-in file gets a parse-time
heal; every control carries an accessible name (contract-tested).

**Gates gate outcomes, not mechanisms.** Derive gate populations from
generated artifacts (the layer, the jar, the census) so unanticipated
cases fail the build. Docs-landed checks read COMMITTED content
(`git show HEAD:…`), grep -F for literals (regex metachars have faked
green five times), and the next version number comes from the
CHANGELOG head — never from memory.

**Shipping.** Every change rides `mvn clean verify` (tests + SpotBugs
+ find-sec-bugs + JaCoCo floors — a new finding is usually a real
bug, fix it, don't exclude it) → PR → three-OS blocking CI →
squash-merge → tag → the release workflow publishes 21 assets incl.
the update-center catalog and the signed checksums. `scripts/ship-branch.sh` (in-repo since v2.68.1:
rebase from the FORK SHA CAPTURED AT FORK TIME, the docs-collision
resolver, line-anchored marker checks, the title as a quoted argument,
every exit code checked) opens the PR; `scripts/ship-gate.sh` (in-repo,
parameterized; it names the squash commit itself through
`scripts/squash-subject.sh` since v3.5.9) automates PR-to-tag with the stale-rollup grace,
fetch-never-checkout, and the tree-identity fast path; `scripts/post-ship.sh`
(in-repo since v2.68.2) waits for the assets, fast-forwards main, hops the
cask, deletes the merged branch. `scripts/update-gauntlet.sh <from-tag>`
(in-repo since v2.69.2) is the close proof: a stock portable of an older
release updates itself in-app to the newest and boots clean, first-boot
half included. In chained
scripts, guard mvn's exit code EXPLICITLY — `set -e` has let a red
verify through. Never tag unverified; a published tag is never moved. One working
tree, one chain: never run two ship chains (or a chain plus
interactive git) in one checkout — a chain commits onto whatever
branch HEAD points at by then (measured: a docs chain committed onto
a sibling feature branch and pushed an empty one). Chains assert
`git rev-parse --abbrev-ref HEAD` before every commit and push;
parallel releases get separate worktrees. And a multi-line `grep -F`
pattern is an OR of its lines — every enforced literal is ONE line.

## Build and Run Commands

### Prerequisites
- **Java 25+** (the bundled runtime and CI are JDK 25 LTS since v1.253.0; the compiler still TARGETS 21 bytecode on purpose — see the law at maven.compiler.target)
- **Maven 3.9+** (both floors are enforced at `validate`)

**IMPORTANT**: BUILD with JDK 25. JavaFX 26's jars are class-file 68 (JDK 24+),
so the `ui` module cannot be compiled by an older javac — and the failure does not
say so twice: javac reports `bad class file … wrong version 68.0` once, abandons
annotation processing, and every `@Messages`-generated `Bundle` reference in the
module then fails, so a tailed log is hundreds of `cannot find symbol: variable
Bundle` lines pointing at the wrong file. (The compiler still TARGETS 21 — that
law is about the bytecode emitted, not the JDK you build with.)
```bash
# Set Java for build — a JDK 25, which `/usr/libexec/java_home` may not list
export JAVA_HOME=/opt/homebrew/opt/openjdk@25/libexec/openjdk.jdk/Contents/Home
# the installed app ships one too: "/Applications/NMOX Studio.app/Contents/Resources/nmoxstudio/jre"

# Alternative: use --jdkhome when launching IDE
./application/target/nmoxstudio/bin/nmoxstudio --jdkhome "$JAVA_HOME"
```

**Java Module Access**: The IDE is configured to open necessary Java modules for NetBeans Platform compatibility with Java 9+. These flags are automatically included in the default configuration.

### Building

```bash
# Clean build without tests (fastest)
mvn clean package -DskipTests

# Full build with tests
mvn clean test package

# Build specific module
mvn clean package -pl editor

# Build specific module with dependencies
mvn clean package -pl editor -am
```

### Running the IDE

```bash
# Using convenience script
./run.sh

# Or manually after build
cd application/target/nmoxstudio/bin
./nmoxstudio
```

### Testing

```bash
# Run all tests
mvn test

# Run tests for specific module
mvn test -pl tools

# Run specific test class
mvn test -pl tools -Dtest=NpmServiceTest

# Skip tests during build
mvn package -DskipTests

# Generate test coverage report
mvn test jacoco:report
```

### Convenience Scripts

- `./build.sh` - `mvn clean install -DskipTests` after checking the JDK Maven will use (25+); `--verify` runs the full gate
- `./run.sh` - Boots the assembled app with `./userdir`, its own cachedir, update check off
- `scripts/boot-smoke-test.sh` - Headless boot of the assembled app (the CI gate)
- `scripts/platform-walk.sh <out>` - Boots and photographs the assembled app on THIS OS; the **Platform walk** workflow runs it on Windows and Linux, on demand or on a push to a `walk/**` branch (push workflow files over SSH). Read the pictures; walk in a throwaway home, because your own data hides first-launch defects. The app is started with a Docker address nothing listens on (`NMOX_WALK_DOCKER_HOST` names a view for a walk about Docker)
- `scripts/journey.sh <name|all> <out>` - Uses the assembled app and checks the outcome from outside it; five minutes, no network (`installs` and `templates` fetch real tools, for runners). The verdict is `Journeys run: N, Failures: N`
- `scripts/live.sh <name|names>` - Starts one real server in docker and runs its live test with a right and a wrong credential; the verdict is the `LIVE` line. For runners: it pulls images

CONTRIBUTING.md's **The inner loop** is the day-to-day command list
(`-o install`, one-module rebuilds, `-Dtest='A,B'` with commas, never `-q`,
rebuild from the root before booting). The v0.x `gui-test.sh`,
`setup-and-run.sh` and lexer-demo fossils were removed in 3.1.0.

The comprehensive suite is `mvn verify` — tests plus the SpotBugs,
find-sec-bugs, and JaCoCo gates. (The v0.x-era test-everything.sh /
quick-test.sh scripts checked classes that never shipped and were
removed in v1.22.0.)

## Module Structure

The project is organized as a multi-module Maven build using NetBeans Platform:

```
NMOX-Studio/
├── core/                    # Shared plumbing: process/tool/file/HTTP helpers, the SPI seams, the Device SPI
├── editor/                  # File type support, JavaScript lexer, syntax highlighting, completion
├── tools/                   # NPM integration, build tools
├── rack/                    # Reason-style task rack: drag-drop device wiring, control surfaces
├── infra/                   # Node-RED-style multi-cloud infra designer (DO/Hetzner/Cloudflare)
├── apiclient/               # API Studio — Postman-style request/collection/test suite
├── dbstudio/                # DB Studio — SQL + document database suite (6 engines, bundled drivers)
├── web3/                    # Contract Studio — Web3/EVM smart contracts (Keccak/ABI/JSON-RPC cores)
├── project/                 # Project templates, scaffolding, project explorer UI
├── ui/                      # Main windows, actions, welcome screen, startup logic
├── branding/               # Application theming, splash screen, icons
└── application/            # Final packaging and distribution assembly
```

### Active Modules (in build)

| Module | Purpose | Key Components |
|--------|---------|----------------|
| **core** | Cross-cutting platform touches + shared SPI | `TerminalPhosphor` (phosphor Terminal theme on first run); `spi.device` (the frozen public **Device SPI** third-party rack devices implement); `spi` facades (ProjectAim/LiveServings soft-dependency seams); `ProcessSupport`/`ToolLocator`/`AtomicFiles`/`HttpClientFactory` |
| **editor** | File editing and language support | `JavaScriptLexer` (regex-aware), `JavaScriptDataObject`, `TypeScriptDataObject`, `WebFileSupport` (HTML), 90 TextMate grammars incl. HTML/CSS/SCSS/Less + the config layer, JS/HTML/CSS completion providers, LSP providers, `OutlineModel`/`StructureNavigatorPanel` (Navigator outline for 64 mimes), `ConfigFileResolver` (dotfile MIME), `debug/DapDebugAction` + `debug/dap/` (DapFrames/DapProxy/JsDebugServer — flattens js-debug's child-session protocol for the platform's single-session DAP client; adapter vendored at `src/main/release/jsdebug/`) |
| **tools** | Development tools and integrations | `NpmService`, `WebProjectFactory`, `NpmExplorerTopComponent` |
| **rack** | Reason-style virtual task rack + project lifecycle | `RackTopComponent`, `Rack`/`RackDevice` model, 53 devices (incl. WAYPOINT workspace selector, KVASIR (formerly ORACLE) AI error explainer — Claude, ChatGPT or Gemini via `KvasirProvider`, ROSETTA mixed-repo selector, QUORUM lane-join barrier, IGNITION polyglot runtime, INSPECTOR debug launcher, ARTISAN Laravel console, the REPL, ANVIL local EVM chain, GOVERNOR gas gate, DYNAMO Grunt/Gulp runner, HARBOR docker, BLACKBOX flight recorder, SONAR port scanner, PREFLIGHT ship check, PHOSPHOR terminal), cross-lane coordination (QUORUM join, `RackDevice.enableGate` readiness gates on long-runners, REFLEX per-lane GLOB routing), patch-cable wiring, `FileWatcher`, `RackIO` persistence, `RackService`, `ProjectStudioTopComponent` (templates, file CRUD, package.json editor, presets) |
| **apiclient** | API Studio (Postman-style) | `ApiClientTopComponent` tab, collections/requests tree, request builder (params/headers/body/auth/tests), response viewer, `{{var}}` environments, `.nmoxapi.json` per-project persistence; `ApiClient`/`TestRunner`/`WorkspaceIO` engine |
| **dbstudio** | DB Studio (database suite, ⌥⌘7) | `DbStudioTopComponent` (connections+schema tree, kind-aware SQL/JSON console, per-statement result grids + history), `DbBackend.create()` dispatch — `DbClient` JDBC (SQLite/PG/MySQL/MariaDB, bundled drivers), `MongoBackend` (Extended-JSON runCommand), `CouchBackend` (pure HTTP Mango); `SqlSplitter`, `DocumentGrid`, `Passwords` (Keyring-only), `.nmoxdb.json` specs, `DbSearchProvider` (⌘I) |
| **web3** | Contract Studio (⌥⌘6) | `Web3StudioTopComponent` (Interact/Watch/Oversight, network manager, DA-6), `Keccak256`/`AbiCodec` (spec-vector-pinned), `JsonRpcClient` (Transport seam, URL redaction), `ArtifactScanner` (Foundry out/ + Hardhat artifacts/), `GasReportParser`, `ContractSizeCheck` (EIP-170), `Web3WorkspaceIO` (.nmoxweb3.json, secret networks never serialize URLs), `RpcSecrets` (Keyring), `Web3SearchProvider` (⌘I) |
| **infra** | Multi-cloud infra designer (DO/Hetzner/Cloudflare) | `InfraDesignerTopComponent`, `NodeKind` catalog, `FlowCanvas`, `DeployPlanner`, per-provider clients, `CloudTokens` (Keyring), cost estimation, `.nmoxinfra.json` persistence |
| **project** | Project management | `ProjectExplorerTopComponent`, `WebProject`, wizards |
| **ui** | Core UI components | `MainWindow` (the Welcome launchpad), `UpdateCheck`, actions, Options panels |
| **branding** | Application identity | Splash screen, icons, custom branding |
| **application** | Final assembly | Distribution package creation |

## Architecture

### NetBeans Platform Concepts

NMOX Studio leverages the NetBeans Rich Client Platform (RCP):

1. **Module System**: Each module is an OSGi-like bundle (NBM) with explicit dependencies
2. **Lookup System**: Service discovery and dependency injection via `Lookup.getDefault().lookup(Service.class)`
3. **TopComponents**: Dockable window panels for UI
4. **DataObjects**: File type handlers registered via MIME types
5. **Nodes**: Tree/explorer view representations
6. **Actions**: Commands registered via annotations

### Key Architecture Patterns

**Service Registration**:
```java
@ServiceProvider(service = SomeService.class)
public class SomeServiceImpl implements SomeService {
    // Implementation
}
```

**Service Lookup**:
```java
SomeService service = Lookup.getDefault().lookup(SomeService.class);
```

**TopComponent (Window)**:
```java
@TopComponent.Registration(mode = "editor", openAtStartup = false)
public class MyPanel extends TopComponent {
    // UI implementation
}
```

**DataObject (File Type)**:
```java
@MIMEResolver.Registration(displayName = "JavaScript", resource = "mime-resolver.xml")
@DataObject.Registration(mimeType = "text/javascript", ...)
public class JavaScriptDataObject extends MultiDataObject {
    // File handling
}
```

### Module Dependencies

- **core** depends only on base NetBeans APIs (plus its own org.json copy) and exports the `core.spi` seams
- **rack** depends on core; its exports are friend-locked to editor, tools, project and ui
- **editor**, **tools**, **project** and **ui** depend on core + rack (ui also on JavaFX, provided scope)
- **apiclient**, **dbstudio**, **web3** and **infra** depend on core only and reach the rack through `core.spi` lookups (null when absent)
- **application** depends on all active modules
- `ModuleTableGateTest` holds this list: a new edge between two modules is a line there, with its reason

## Development Workflow

### Adding a New Feature

1. Identify the appropriate module (or create new one)
2. Add dependencies to module's `pom.xml`
3. Implement using NetBeans Platform APIs
4. Register services/components via annotations
5. Add unit tests
6. Update layer.xml if adding UI components or actions
7. Walk it in the assembled app (`./run.sh`, or the command in Working Method with a throwaway `--userdir`)

### Common Tasks

**Add a new file type**:
- Create DataObject class in `editor/`
- Add MIME resolver XML
- Implement EditorKit or use existing
- Register with `@DataObject.Registration`

**Add a new tool window**:
- Create TopComponent in appropriate module
- Use `@TopComponent.Registration` annotation
- Implement UI with Swing components

**Add a new service**:
- Define interface in module API
- Implement with `@ServiceProvider`
- Consume via Lookup

**Add NPM functionality**:
- Extend `NpmService` in `tools/`
- Add UI in `NpmExplorerTopComponent`

### Testing

The project uses JUnit Jupiter (the 6.x line; the version is `junit.version` in the root pom) with AssertJ assertions, and Mockito where a seam cannot be driven directly. A real one, from `core`'s `VersionsTest`:

```java
@Test
@DisplayName("extract finds the version inside branded and tagged strings")
void extraction() {
    assertThat(Versions.extract("NMOX Studio 1.24.0")).isEqualTo("1.24.0");
    assertThat(Versions.extract("v1.25.0")).isEqualTo("1.25.0");
    assertThat(Versions.extract("no version here")).isNull();
}
```

Integration tests can use NetBeans Platform test harness in the `test` scope.

## Key Implementation Details

### JavaScript Syntax Highlighting

Location: `editor/src/main/java/org/nmox/studio/editor/javascript/`

The JavaScript lexer (`JavaScriptLexer.java`) provides token-based syntax highlighting using NetBeans Lexer API. Tokens are defined in `JavaScriptTokenId.java` and language hierarchy in `JavaScriptLanguageHierarchy.java`.

**Token categories**: keywords, identifiers, operators, literals, comments, whitespace

**Integration**: the editor kit is registered with `@MimeRegistration` (`JavaScriptEditorKit`); `@LanguageRegistration` is the CSL path the TextMate languages take

### NPM Integration

Location: `tools/src/main/java/org/nmox/studio/tools/npm/`

- **NpmService**: Executes NPM commands, parses package.json
- **WebProject**: A full platform `Project` — its Lookup carries `Sources`, an `ActionProvider` (Run/Build/Test/Clean → `WebProjectCommands` per toolchain, executed via the rack's `CommandExecutor` with a `ProgressHandle`), `RecommendedTemplates`, and a `ProjectOpenedHook` that aims the rack
- **WebProjectFactory**: `@ServiceProvider(ProjectFactory.class)` — recognizes 64 manifest names (package.json, Cargo.toml, go.mod, pom.xml, …) as projects
- **NpmExplorerTopComponent**: UI for browsing and running NPM scripts

Projects are recognized by any supported manifest (package.json and 63 others); the IDE-native Run/Build/Test/Clean and the rack are one mechanism.

### Project Templates

Location: `rack/src/main/java/org/nmox/studio/rack/projectstudio/ProjectTemplates.java`

All 15 project templates (React/Vue/Svelte/Solid via Vite, Angular, vanilla, PHP, Classic Web, …) live in Project Studio's wizard — the one New Project surface (File ▸ New Project… and the Welcome tab both open it). The old platform `@TemplateRegistration` wizard (`WebProjectWizardIterator` + resource templates) was unreachable since the v1.11 chrome pass evicted the platform action, and was deleted in v1.246.0.

## Known Issues and Technical Debt

See the tables at the top of `docs/engineering/tech-debt.md` for what is open. Key items:

1. **Built-in templates live in code** (ProjectTemplates.java) - deliberate since v1.293.0: their pins carry gate-enforced version ceilings. User templates ARE data-driven now: ~/.nmox/templates.d drop-ins join the wizard (see docs/project-templates.md)
2. **Startup** - window in 4.0 to 4.5 s, 511 to 525 MB at rest, 632 MB on disk, 519 jars (3.24.29 on macOS, 2027-01-02, `scripts/footprint.sh report`: GitHub's three-core Mac, launcher and JVM included; the time varies by the machine, 6.8 to 9.1 s for 3.24.27 the same day). ZERO processes spawned at boot; the module system scanning its jars is ~90% of it, the deliberate feature-set price
3. **JS/TS use a custom lexer pipeline** while the other languages ride TextMate+CSL; two code paths to maintain
4. ~~.sass shares the SCSS grammar~~ - CLOSED v2.20.0: indented Sass has its own mime + the canonical indented grammar

## Version History

The per-version history moved to `docs/engineering/status-history.md` (it had grown this file past the size at which it loads). `CHANGELOG.md` is the full record. Tagging vX.Y.Z triggers the release workflow (21 assets: 6 installer/SBOM + updates.xml/.gz + 11 module NBMs for the in-app update center + the GPG-signed SHA256SUMS pair).

**Keep this file small**: each ship REPLACES the status paragraph above with the new release's; the outgoing one goes to the top of `docs/engineering/status-history.md`, never beneath the new one here.

## Documentation

- `docs/user-guide.md` - The user manual: install → first launch → projects → rack → studios → wizards → safety nets. Part of the docs truth pass — keep it accurate every ship
- `docs/making-a-smart-contract.md` - Worked tutorial: a real escrow contract built the Contract Studio way (code, tests, gas gate, live ANVIL loop) — all output real
- `docs/devices.md` - The 53-device reference (GENERATED from DeviceType by DeviceDocsTest; CI fails on drift)
- `docs/engineering/tech-debt.md` - The debt ledger: one status line per item, and generated tables of what is open at the top. Finished items are in `tech-debt-closed.md`, by number
- `docs/engineering/codebase-guide.md` - A beginner's guide to the codebase: the five RCP ideas everything rides on, four traced flows (boot / open-a-file / press-GO / send-a-request) with real file links, and the house laws with their origins — start here before reading code
- `docs/engineering/plan.md` - What stands: the newest release and the ledger's counts, what is next, the working method, the house laws, the numbered failure patterns. Read this first when deciding what to do next
- `docs/engineering/journal.md` - What each release taught, newest first. A ship adds its lessons here, never to plan.md
- `CONTRIBUTING.md` - Contribution guidelines, and **The inner loop**: the build/test/boot commands and their traps
- `docs/quickstart.md`, `docs/glossary.md`, `docs/coming-from-vscode.md` - The newcomer's three pages (3.1.0), in all fifteen languages
- `docs/faq.md` - Questions people ask first: size, memory, what leaves the machine, the AI, processors, removal. Every number measured; keep it true every ship
- `docs/engineering/product-plan-3.14.md` - The product reading before the first launch: the funnel by stage, the ranked not-done list with cancel conditions, the owner's decisions
- `SECURITY.md` - Where a vulnerability is reported, and the five promises whose breaking is one
- `docs/engineering/compatibility.md` - What a user keeps (project files, drop-ins, keychain names, settings, module names, flags) and the rule for changing each; read it before changing a format
- `docs/engineering/gates.md` - Every build-failing law test with its law and origin (held complete by GatesIndexGateTest)
- `docs/engineering/dx-plan-3.1.md` - The 3.1 developer-experience plan: what the first-hour, switcher and contributor walks found
- `docs/engineering/dependencies.md` - Every pinned thing the product and its build rest on: version, where the pin is, the gate that holds it, whether a bot reads it, when it last moved (GENERATED by `DependencyTableGateTest`)
- `docs/engineering/dx-plan-3.25.md` - **The work order**: what a developer meets first, in the first hour, with an agent, as an extender and as a contributor, as packages with their proofs and a status table. Take the next package from there
- `docs/engineering/work-order-3.25.md` - The work order before it: done or held; what is left of it is carried by the new one
- `docs/engineering/architecture-plan-3.24.md` - The one before that: done except the journeys' promotion, which the new one carries. C4a to C4c and D5's second half are designed there
- `docs/engineering/dx-plan-3.5.md` - The 3.5 plan: the first Windows and Linux walks, what they found, and what a runner cannot show
- **Every document under `docs/` is current.** The v0.x-era `hack/`
  and `product/` directories and the early `engineering/` papers were
  removed in 3.0.1 — git is the archaeology, and a banner saying "do
  not believe this" is still a document a reader must open to dismiss.

## Troubleshooting

**Build fails at `validate` naming the JDK, or with "invalid target release"**:
- The build needs JDK 25 (the enforcer says so at `validate`): `java -version`
- Set JAVA_HOME to a JDK 25: `export JAVA_HOME=/opt/homebrew/opt/openjdk@25/libexec/openjdk.jdk/Contents/Home`

**"Cannot run on older versions of Java" error**:
- Use `--jdkhome` flag when launching: `./bin/nmoxstudio --jdkhome /path/to/jdk21`
- Or set in config: edit `application/target/nmoxstudio/etc/nmoxstudio.conf` and set `jdkhome` property
- The launcher requires Java 21+ (the installers bundle their own runtime; only source builds and the portable zip need a host JDK)

**IDE won't start**:
- Check `application/target/nmoxstudio/` exists
- Try rebuilding: `mvn clean package -DskipTests`
- Check logs in `~/Library/Application Support/nmoxstudio/dev/var/log/`
- Verify Java 21+ with: `java -version`

**Java module access errors (InaccessibleObjectException)**:
- Fixed: Java module `--add-opens` flags are now automatically configured
- These are required for NetBeans Platform to work with Java 9+
- Configuration is in `application/src/main/resources/nmoxstudio.conf`

**Tests fail**:
- Build and test with JDK 25 (the root pom's enforcer refuses anything older at `validate`)
- Read the full verdict line; a gate's name says which law it holds - see `docs/engineering/gates.md`

**Module not found errors**:
- Rebuild from root: `mvn clean install`
- Check module is listed in root `pom.xml` `<modules>` section

**"CodeCache is full" warning**:
- Increase code cache size: add `-J-XX:ReservedCodeCacheSize=256m` to `default_options` in conf file
- This is normal for large NetBeans Platform applications

## External Resources

- [NetBeans Platform Developer Guide](https://netbeans.apache.org/kb/docs/platform/)
- [NetBeans API Documentation](https://bits.netbeans.org/22/javadoc/)
- [Maven NetBeans Plugin](https://netbeans.apache.org/wiki/DevFaqActionAddProjectCustomizer)
- [FlatLaf Look and Feel](https://www.formdev.com/flatlaf/)
