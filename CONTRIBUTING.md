# Contributing to NMOX Studio

NMOX Studio is a NetBeans-Platform IDE for doing, learning, and
experimenting with web development: the Task Rack (53 hardware-styled
devices wired with patch cables), a polyglot editor (LSP plus
90 TextMate grammars), seven per-project studios (Task Board, Block, API,
DB, Contract/Web3, Infra, Project), 93 Learning Spaces, experiments
that teach, and installers for all three OSes with an in-app update
center. Apache-2.0. The product even ships its own website — press
**Help ▸ NMOX Studio Website (local)** in a running build, or visit
<https://nmox.github.io/NMOX-Studio/>.

## A small change

You do not have to read this page to the end, learn the house laws or run
the whole build to mend a sentence. Find your row:

| You change | Run on your machine | What the checks on GitHub do |
|---|---|---|
| A document: a typo, a wrong step, a better sentence | Nothing | Run the tests that read the documents, and the rest of them, without the slower analysis |
| A translation | Nothing. [How to find the sentence](docs/i18n/README.md) | The whole build on macOS, Windows and Linux; for a page, the row above |
| An English sentence of the app or the website | Nothing | The whole build. It ends red and prints one line, which says that fourteen translations are behind now. Put that line into [`docs/i18n/behind.txt`](docs/i18n/behind.txt), or leave it to the maintainer |
| A rack, a device file or a project template to share | The one command on its page: [racks](docs/rack-files.md#contribute-a-rack-to-the-gallery), [devices](docs/device-files.md), [templates](docs/project-templates.md) | The same |
| A bug in one module | That module's tests, and your new one: [the inner loop](#the-inner-loop) | The same |
| Anything larger | `mvn clean verify`, and the changed thing tried in the app you built | The same |

The way in is GitHub's ordinary one:

1. **Fork** the repository, and make a branch in your fork.
2. Change it. For a document, GitHub's own editor is enough.
3. Open a pull request against `main`. Its form asks for what it needs; for
   a typo, a document or a translation that is one sentence.

On your first pull request GitHub may wait for the maintainer before it
starts the checks. There is one maintainer, so an answer can take a few
days. If a week has gone by without one, write a line in the pull request.

**Do not edit `CHANGELOG.md`.** Write one sentence for users in the pull
request, and the maintainer files it under the release it goes into.

**What is welcome now:** bug fixes, documents, translations, racks for the
gallery, device files and templates. New chains, devices built into the app,
languages and studios wait until users ask for them, so open an issue before
you build one. Small fixes need no issue first.

Everyone here follows the [Code of Conduct](CODE_OF_CONDUCT.md).

**To read before you change the code:** the first two parts of the
[codebase guide](docs/engineering/codebase-guide.md), then
[the inner loop](#the-inner-loop) below. The rest of `docs/engineering/` is
the maintainers' own: plans, the journal and the ledger of known debt.

## Build and run

- **JDK 25** to build, and **Maven 3.9+**. The root pom refuses an
  older JDK at `validate` with the reason and where to get one, because
  on JDK 21 the failure is otherwise hundreds of misleading
  `cannot find symbol: Bundle` errors in the ui module (OpenJFX 26's
  jars are class-file 68). On macOS: `brew install openjdk@25`, then
  `export JAVA_HOME=/opt/homebrew/opt/openjdk@25/libexec/openjdk.jdk/Contents/Home`;
  anywhere, Temurin 25 or Zulu 25. Building on 25 is not targeting 25:
  the bytecode stays 21 (see the law at `maven.compiler.target` in the
  root pom before you touch it).

```bash
git clone https://github.com/NMOX/NMOX-Studio.git
cd NMOX-Studio
./build.sh             # mvn clean install -DskipTests, after checking the JDK Maven will use
./run.sh               # the assembled app, with its own userdir/ beside the checkout
./build.sh --verify    # the whole gate: tests + SpotBugs + find-sec-bugs + JaCoCo floors
```

A fresh clone builds and boots in well under a minute of your
attention; if it doesn't, that's a bug — file it.

The first build prints several hundred lines that begin with `[WARNING]`,
most of them "Undocumented format parameter". They are known and mean
nothing about your change. What counts is the last word: `BUILD SUCCESS` or
`BUILD FAILURE`.

## The inner loop

The commands you will type a hundred times, and the traps each one has
already sprung on somebody.

**Build once, from the root.** The first build needs the network for
dependencies; after that, `-o` keeps Maven offline and fast.

```bash
mvn install -DskipTests          # first time
mvn -o install -DskipTests       # every time after
```

**Rebuild one module** after changing it. Add `-am` when you also
changed a module it depends on (almost everything depends on `core`).

```bash
mvn -o install -DskipTests -pl editor
```

**Run one test, or a few.**

```bash
mvn -o -pl editor test -Dtest='EmmetTest,EmmetWiringGateTest' \
    -Dsurefire.failIfNoSpecifiedTests=false -Djacoco.skip=true
```

- Separate classes with **commas**, never `+`.
- `-Dsurefire.failIfNoSpecifiedTests=false` lets a filter that matches
  nothing in some module of the reactor pass that module instead of
  failing it (needed with `-am`). It also means a misspelt class name
  runs nothing and says BUILD SUCCESS, which is why the next rule exists.
- **Never `-q`, and read the verdict line**:
  `Tests run: N, Failures: N, Errors: N, Skipped: N`. A missing verdict
  is a failed run, and a quiet run has hidden a failing test here more
  than once.
- `-Djacoco.skip=true` skips coverage instrumentation, which a run of a
  few classes does not need.

**Gates that read the assembled app** (anything in the application
module's `packaged-app-gates` execution: locale parity, typography, the
menu census) need a cluster to read. Build from the root first, then:

```bash
mvn -o -pl application verify -Dtest='LocaleBundleParityTest' \
    -Dsurefire.failIfNoSpecifiedTests=false -Djacoco.skip=true -Dspotbugs.skip=true
```

**Boot the app you just built** with a throwaway user directory, so
your installed copy's settings, window layout and caches never meet a dev
build, and with the update check off, since a dev build's module
versions would be offered the latest release as an "update". (Workspace
Trust grants are the exception: they live in Java's user preferences on
purpose, so they survive a userdir reset, and a dev build shares them with
your installed copy.)

```bash
application/target/nmoxstudio/bin/nmoxstudio --userdir /tmp/nmox-ud --cachedir /tmp/nmox-cd \
    -J-Dplugin.manager.check.updates=false
```

**Always rebuild from the root before booting.** Resuming the reactor
at the application module (`-rf :NMOX-Studio-app`, or `-pl application`
alone) assembles whatever module jars are in `~/.m2`, which are not the
ones you just changed: the app boots, and it is running yesterday's
code. If a fix "does nothing" in the running app, check this first.

**See the app do its work.** The journeys open a project, answer the
trust question, press Run and check the page and the processes from
outside; others debug a script, commit a change, press every door on a
stranger's clone, and offer the app updates that are not ours. They need a build made from the root and no network, and
take about five minutes:

```bash
scripts/journey.sh all journey-out
```

The last line is the verdict, `Journeys run: N, Failures: N`. `installs` in
place of `all` makes the journeys that fetch real tools from npm and
Packagist first, and `templates` makes every starter of the New Project
wizard and presses what it offers of Run, Test and Build; the runners do that each night.
**See it meet a real server.** `scripts/live.sh postgres-18` starts one in
docker, runs its live test with the right password and then with a wrong one,
and removes it. A server without a password is asked for a model it does not
have. `scripts/live.sh names` lists the seventeen it knows. A new
live test, or a new version of a server, is a line in its table.

A new starter needs a journey in `Templates`. A new place
that starts a process needs a door in `Journeys.DOORS`, or a written reason
why it has none; `JourneyGateTest` asks for it. To write a journey, start
`scripts/journey.sh talk <out>` and speak to the app line by line. The
**Journeys** workflow runs them on Windows, Linux and macOS each night and
on a push to a `journey/**` branch; **Template journeys** does the same for
the starters, on Windows and Linux, on `templates/**`.

**Run a new test many times before you push it.** A test with a race in it
is green most of the time. This takes the test classes that differ from
where your branch left `origin/main`, committed or not, and runs them twenty
times, every second time in reverse order:

```bash
scripts/soak.sh          # or scripts/soak.sh 5
```

It stops at the first red run, and its last line is the verdict (`SOAK: ...`).
On a Mac it also looks for what a test left open in its temporary folder,
which only Windows would refuse to delete. A test that fails with "left
something open" is mended by letting the test, or its fixture's `close`, wait
for what it started: on the thing itself, not by posting an empty task to a
lane that runs several at once. The **Soak** workflow builds one commit ten
times on Linux and Windows, each week and on a push to a `soak/**` branch.

**Before you open a PR**, run the whole gate:

```bash
mvn clean verify
```

That is every test, plus SpotBugs, find-sec-bugs and the per-module
JaCoCo floors. A new SpotBugs or find-sec-bugs finding is usually a real
bug: fix it rather than excluding it. CI runs the same verify on
ubuntu, macOS and Windows, all three blocking.

**When a gate fails.** A test whose name ends in `GateTest`,
`LedgerTest`, `ParityTest` or `CensusTest` holds a house law rather than
a feature. [The gates index](docs/engineering/gates.md) says, in one
line each, what law it holds and where it came from, and begins with the ten
you are most likely to meet; the test's own
javadoc tells the rest. A ledger failing on your change usually wants a
decision written down (classify the new site, with its reason), not a
workaround.

## The modules

The repository, module by module:

```
NMOX-Studio/
├── core/                   # Shared SPI facades, the Device SPI, process/IO utilities
├── ui/                     # Main windows, Workbench home base, actions
├── editor/                 # Polyglot editor: TextMate grammars, LSP,
│   │                       #   completion, outline, spellcheck
│   ├── polyglot/          # 70+ language registration
│   ├── grammars/          # TextMate grammar loading via NetBeans CSL
│   ├── lsp/               # Language Server Protocol client
│   ├── javascript/        # Regex-aware JavaScript lexer
│   └── outline/           # Structure navigator (⌘7)
├── rack/                   # The Task Rack: hardware-styled task devices
│   ├── devices/           # The 53 rack devices
│   ├── engine/            # Patch execution (wire OK jacks → run pipeline)
│   ├── docker/            # HARBOR device + Docker panel
│   └── projectstudio/     # Project Studio templates
├── infra/                  # Node-RED-style multi-cloud Infra Designer
│   ├── api/               # Provider abstraction
│   └── model/             # DigitalOcean, Hetzner, Cloudflare resources
├── apiclient/              # API Studio: Postman-style request tab
├── dbstudio/               # DB Studio: SQL + document database suite
│   ├── model/             # Engines, connection specs, schema records
│   ├── engine/            # DbBackend: JDBC + Mongo + CouchDB(HTTP)
│   └── ui/                # The ⌥⌘7 tab: tree, console, results
├── web3/                   # Contract Studio: Web3/EVM development
│   ├── engine/            # Keccak-256, ABI codec, JSON-RPC client
│   └── ui/                # The ⌥⌘6 tab: Interact, Watch, Oversight
├── project/               # Project and resource management
├── tools/                 # Development tools and utilities
├── branding/              # Splash, icons, NMOX Phosphor theme
├── application/           # Main application assembly (the cluster)
├── examples/              # Devices, templates and a plugin to copy (built and read by the gates)
├── packaging/             # macOS DMG, Linux tar.gz/deb, Windows installer
├── build.sh               # Build script
├── run.sh                 # Development run script
└── README.md              # The front page
```

### Module overview

| Module | Description | Key Components |
|--------|-------------|----------------|
| **core** | Shared SPI facades, the public Device SPI, process/IO utilities | `spi` (ProjectAim, LiveServings, TrustQuestion…), `spi.device`, `trust.TrustRule`, `ProcessSupport`, `AtomicFiles`, `BoundedReads` |
| **ui** | Main windows, Workbench home base, actions | `MainWindow`, Workbench, actions |
| **editor** | Polyglot editor — grammars, LSP, completion, outline | `WebFileSupport`, polyglot/grammars/lsp/outline |
| **rack** | The Task Rack — hardware-styled task devices and patch engine | `RackTopComponent`, devices, engine, docker (HARBOR) |
| **infra** | Node-RED-style multi-cloud Infra Designer | `InfraDesignerTopComponent`, provider api/model |
| **apiclient** | API Studio — Postman-style request tab | `ApiClientTopComponent`, engine, `.nmoxapi.json` |
| **dbstudio** | DB Studio — SQL + document database suite | `DbStudioTopComponent`, `DbBackend` (JDBC/Mongo/Couch), Keyring passwords |
| **web3** | Contract Studio — Web3/EVM smart contracts | `Web3StudioTopComponent`, `AbiCodec`/`Keccak256`/`JsonRpcClient`, no-private-keys boundary |
| **project** | Project and resource management | `ProjectExplorerTopComponent` |
| **tools** | Development and debugging tools | Tool windows, utilities |
| **branding** | Splash, icons, NMOX Phosphor theme | Branding resources |
| **application** | Main application assembly (the cluster) | App descriptor, packaging hooks |

### Architecture

NMOX Studio is built on the NetBeans Rich Client Platform, so it inherits the
platform's module system, windowing, and `Lookup`-based service wiring rather
than reinventing them. The application is assembled from the modules listed
above, each a self-contained NetBeans module (NBM) with:
- **Clear Dependencies**: Explicit module dependencies declared in the POM
- **API Separation**: Clean separation between API and implementation
- **Lookup Wiring**: Services and `TopComponent`s registered via NetBeans
  annotations (`@ServiceProvider`, `@TopComponent.Registration`) and resolved
  through the platform `Lookup`
- **Resource Management**: Proper resource bundling and internationalization
- **Testing Support**: Unit and integration tests run headless in CI

## How this house works

These aren't style preferences; each one was paid for by a shipped
bug. The reviews will hold your change to them, so knowing them saves
you a round trip.

### The laws

1. **Refusals speak.** Nothing fails silently, ever. A gesture that
   can't proceed says so where the user is looking (status line,
   dialog, LCD) with the reason — and writes nothing. A silent
   early-return is a bug even when it's "safe."
2. **Secrets live in the OS keychain**, never in a committable file.
   Every studio workspace file (`.nmoxapi.json`, `.nmoxdb.json`, …)
   is designed so a `git add .` can never stage a credential.
3. **Nothing runs a stranger's code without asking.** Every spawn
   that executes project-controlled commands (npm scripts,
   `node_modules/.bin`, build files) goes through Workspace Trust
   BEFORE the spawn. `SpawnSiteTrustLedgerTest` fails the build until
   a new spawn site is classified.
4. **Every read is bounded.** HTTP bodies, process output, file
   prefixes — capped with an honest truncation marker. An unbounded
   read is an OOM handed to a hostile endpoint.
5. **Writes are atomic and never clobber.** Workspace files write
   temp-sibling + `ATOMIC_MOVE`; generators write `.suggested`
   siblings rather than overwrite; corrupt files become `.bak`, never
   silently replaced.
6. **No disk or process work on the EDT.** Off-EDT via a named
   RequestProcessor, newest-wins on re-aims, results applied on the
   EDT. The paint thread walked `$HOME` once; never again.
7. **A result belongs to the workspace that produced it.** Re-aiming
   a project clears anything the old project could leak through
   (armed Explain buttons, stale result tabs, serving entries).
8. **Every runtime invariant over a checked-in file gets a parse-time
   heal** — a git merge can produce states no gesture can, and the
   parser is where they're caught.
9. **Accessibility is a contract test.** Every control on every
   device exposes an accessible name; the build fails otherwise.

### The method

- **Recon first.** Before building against the platform, read what it
  actually does — decompile the class, probe the behavior live, pin
  the evidence in the commit or ledger. Folklore about NetBeans
  internals has burned us more than any other single cause.
- **Tests ship in the same PR as the feature**, and the interesting
  ones are **mutation-proven**: break the code the specific way the
  test exists to catch, watch the named test fail, restore, watch it
  pass. Only full verdict lines count (`Tests run: N, Failures: N`) —
  a missing verdict is a failed run, and a `-q` grep has faked
  survivors before. Commit your work BEFORE mutating; a bare
  `git checkout --` restore has eaten uncommitted fixes three times.
- **Walk it where it ships.** Dev-tree green is not the product. The
  feature is done when it's been driven in the assembled app
  (`application/target/nmoxstudio/bin/nmoxstudio` with a throwaway
  `--userdir`) — most of this project's best finds came from walks,
  not reviews.
- **Fresh code gets a review.** Within a day or two of a feature arc,
  read it again with hostile lenses (what leaks on re-aim? what's
  unbounded? which claim has no test?). The review has found a real
  bug in day-old code almost every time it has run. A comment
  claiming a property IS a test not yet written.
- **Gate the outcome, not the mechanism.** A build gate should derive
  its population from generated artifacts (the layer, the jar, the
  census) so the case you didn't think of fails the build too.
- **Docs tell the truth.** README counts, user-guide claims, and
  CHANGELOG entries are gated (`DocsCountGateTest`, `ImageRefsTest`,
  docs-landed checks read COMMITTED content via `git show HEAD:`). A
  screenshot in the docs was captured from a real run, wired the same
  commit.

### Landing a change

- Branch from `main`; CI runs the full verify on ubuntu + macos +
  windows, all blocking. The windows lane is a real product surface,
  not a formality — it has found product bugs.
- PRs are squash-merged. Write the summary for a teammate who wasn't
  watching: what changed, what proved it. The pull-request template asks
  exactly that, plus whether you walked it in the assembled app and
  which docs you updated. `CHANGELOG.md` is the maintainer's to write.
- The [debt ledger](docs/engineering/tech-debt.md) is the honest
  backlog. The tables at its top say what is open and what stands by
  decision, and each item has its context below. For a first
  contribution, [these are smaller](docs/engineering/starter-issues.md).
- If your change makes a claim ("faster", "covered", "refused"),
  land the proof beside it.

## Where to start

- Run the app, open a Learning Space (**File ▸ New Learning
  Space…**), break something, and follow the error — the loop that
  teaches is the loop that closes.
- `docs/devices.md` (generated, CI-gated) is the rack reference;
  `docs/user-guide.md` walks every surface.
- Questions and proposals: open a GitHub issue. Small fixes need no
  prior discussion.
