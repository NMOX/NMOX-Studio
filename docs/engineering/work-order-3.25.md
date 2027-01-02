# The work order after 3.24.8

Written 2026-12-30, measured at the tree of v3.24.8. This is the product
manager's and the architect's reading in one paper, and it is a work order:
what to do next, in what order, and how each piece is proven. A session can
take one package and finish it without the conversation that produced it.

It follows [architecture-plan-3.24.md](./architecture-plan-3.24.md), whose
packages are done except the promotion of the journeys, which this paper
carries as P3. Three pieces that paper wrote down and never scheduled
(C4a, C4b, C4c and the second half of D5) are packages here, so that
nothing is owed from a table that says `done`.

**How to use it.** Read "The reading" and "Rules for whoever executes
this" once. Then take the first package in the status table whose state is
`todo` and whose dependencies are `done`. When a package ends, change its
row in the same commit. The table is the only place the state of this plan
lives.

## The reading

The numbers are in "Measurements" at the end. They were read by five
readers on 2026-12-30 and nothing was built or run for them. A defect
named below was read in the source and **not reproduced** unless the text
says so.

**Nobody has arrived yet.** In fourteen days the repository had 8 visitors
and no referrer. When the project's own workflows are subtracted, each of
the last twelve releases leaves the same six downloads, which is a machine
and not people. There are 3 stars and no outside issue, discussion or pull
request. Distribution is the owner's work, and nothing here can replace
it. What this plan can do is make sure that the day somebody does arrive,
the front page is true, the first hour holds, and a report can be heard.

**The last plan bought evidence. This one spends it.** The lanes that run
the real product exist now. What the readers found is not a lack of lanes.
It is that the laws those lanes taught were applied where the last
incident was, and nowhere else. The project's own record calls this
pattern 20: a law protected only the code written after it.

Five weaknesses, in the order they should be worked:

1. **A question belongs to the project it was asked in, and only three
   windows know it.** Releases 3.24.6 to 3.24.8 taught the three studios
   that a modal dialog runs the event thread, so the project can change
   under an open question. Seven other surfaces follow the project, ask,
   write, and compare nothing: the Infra Designer, the Docker panel, the
   Task Board, Block Studio, the rack window, the git chip and the GIT
   device. The worst is read as follows. In the Infra Designer a project
   change under the Deploy question refills the graph with the second
   project's design, and the first project's plan then runs over it:
   resources are created at a cloud provider, billed, and their ids are
   kept nowhere. The Docker panel needs no race at all: its previews are
   made once, so after a change of project Write Files puts the first
   project's Dockerfile into the second. Money and files come before
   everything else in this paper.

2. **The front page promises what the code does not hold.** SECURITY.md
   says that breaking one of its promises is a vulnerability. Today the
   README says a cloned repository's code never runs without a yes (ledger
   166 is the exception), that secrets are in the keychain only (ledger
   167 on Linux), that quitting leaves no process (ledger 125), and that
   two requests leave the machine unasked, where the questions page lists
   four. The questions page says a language server fetches schemas "in a
   trusted folder", and the trust table starts the JSON, YAML and TOML
   servers without trust, with the written reason that they fetch the
   schema a file names. If that is so, a file in an untrusted folder can
   make the product ask any address for a page. Nobody has measured the
   network half. The quickstart gives a wrong key for Test Project on
   Windows and Linux and offers a Phoenix template that does not exist, in
   all fifteen languages.

3. **The first hour has small lies in it.** Run is grey in a new Python or
   PHP project and nothing says why. A Go starter named `go` cannot build.
   SONAR says no port is open where it could not look. A dialog says
   TypeScript is missing while the bundled compiler is serving the file.
   Each is small, verified in the source, and blocked by nothing. Beside
   them stand four quiet losses: a keychain that refuses a secret without
   a word, a receipt that lives only in a balloon, a save that replaces a
   linked file, and kits that write under an open editor.

4. **A release mostly waits.** Releases 3.24.0 to 3.24.8 took 22.8 hours
   from pull request to 21 files. 48% of that was waiting for a Mac that
   GitHub did not supply, and 27% was waiting for Apple, because the app
   and the disk image are notarized one after the other. The build itself
   is 12 to 18 minutes and is not the problem. Flaky tests are a class and
   not bad luck: 4 of 27 builds of `main` failed a test and passed on the
   same commit, and 5 of the 14 flaky methods are one fault, a temporary
   folder that could not be deleted because something was still open.

5. **The platform is ageing, and the windows that were not split have no
   room.** NetBeans 32 has been out since November and carries the fix
   ledger 98 waits for. JavaFX has a new major. All 33 classes on the size
   ratchet sit exactly at their ceiling, the five windows of point 1 among
   them, and those windows are outside every coverage floor. A one-line
   fix there has to raise a limit or move code out.

**What this plan does not do.** It adds no feature. The freeze in
[plan.md](./plan.md) stands: no new chains, devices, languages, studios,
IRC or Block Studio pieces until a user asks. It does not catch the
fourteen translated guides up with the English one, and it does not break
the rack's package cycle. Both are under "Held", with the condition that
reopens each.

## Status

Sizes: **S** under half a shift, **M** one shift, **L** more than one and
must be sliced. A shift is the house's eight-hour unit of one release.

| Id | Package | Size | Depends on | State |
|---|---|---|---|---|
| A0 | Land this plan, and the record's small corrections | S | | done, 3.24.9 |
| G1 | Infra Deploy and Docker Write Files act on the project that was shown | M | | done, 3.24.9 |
| H1 | The front page says what the code does | M | | done, 3.24.9 |
| P1 | Flaky tests as a class: open files, and ten builds of one commit | M | | done, 3.24.10 |
| H2 | A language server that only reads, and the address a file names | M | | done, 3.24.11 |
| N1 | The first hour: Run, names, ports, hints | M | | done, 3.24.12 |
| L1 | Nothing typed is lost quietly | M | | done, 3.24.12 |
| G2 | One type and one ledger for "asked in" | M | G1 | done, 3.24.13 |
| G3 | Git: the chip and the GIT device | S | G2 | done, 3.24.13 |
| G4 | The Task Board | L | G2 | done, 3.24.13 |
| G5 | Block Studio | M | G2 | done, 3.24.13 |
| G6 | The rack window, the NPM explorer, and what is left in Infra | M | G2 | done, 3.24.13 |
| T1 | A commit that would run hooks asks first (ledger 166), one day | S | | done, 3.24.14 |
| T2 | The trust rule moves to `core` (D5, part two) | M | | done, 3.24.15 |
| T3 | DB Studio says what a connection does about TLS | S | | done, 3.24.14 |
| P2 | The release's two waits, and a red that reads as green | M | | done, 3.24.14 |
| P3 | The journeys' promotion (B1d of the last plan) | S | ten green nights | carried by [dx-plan-3.25.md](./dx-plan-3.25.md) |
| I1 | Counting that subtracts our own machines, and the report door | S | | done, 3.24.14 |
| N2 | What a runner can show now | L | | done, 3.24.16; 26 with U2 |
| H3 | The pictures at the door | L | G1, N1 | done, 3.24.16 |
| H4 | One feature list on the README | S | H1 | done, 3.24.14 |
| U1 | The platform after RELEASE310 (C4a) | L | G6, NetBeans 33 | held, 2026-12-31; carried by [dx-plan-3.25.md](./dx-plan-3.25.md) |
| U2 | js-debug, with Node 20 and 21 measured (C4c) | M | | done, 3.24.18 |
| U3 | The grammars from a current VS Code tag (C4b) | M | | done, 3.24.19 |
| U4 | JavaFX after U1 | M | U1 | carried by [dx-plan-3.25.md](./dx-plan-3.25.md) |
| U5 | Small pins | S | | done, 3.24.17 |
| S1 | Parts that left a window count, and the thread findings are read | M | G6 | done, 3.24.16 |

**Order.** The first release is G1 with A0 and H1: money, files and true
sentences. P1 runs beside it in its own worktree, because every later gate
pays for a flaky test. Then H2, which is a measurement first. Then N1 and
L1 side by side. Then G2 and the four sweeps behind it. T1 has a limit of
one day and fits anywhere. U1 is the long one and gets a release of its
own after the sweeps, because both touch most modules.

**What may run in parallel** is whatever touches different modules:

| Package | Modules it touches |
|---|---|
| G1 | infra, rack (docker) |
| H1 | documents, application gates |
| P1 | test sources of dbstudio, apiclient, web3, rack; scripts; workflows |
| H2 | editor, core, scripts/probes |
| N1 | tools, rack, ui, editor |
| L1 | core, web3, dbstudio, ui |
| G3 to G6 | rack, ui, tools, infra, one each |

Two full builds never run at once on one machine.

## Rules for whoever executes this

These add to CLAUDE.md and CONTRIBUTING.md. Rules 1 to 7 of the last plan
stand as written there. What is new or sharper:

1. **Recon outranks this plan, and here more than before.** Every defect
   in groups G and H was read by an agent and reproduced by nobody. A
   package starts with a test that fails for the stated reason. If it
   cannot be made to fail, the plan is wrong: correct the package text in
   the same commit, say what was found, and go on.
2. **A package ends at its proof list.** Findings outside it go to the
   ledger with a number.
3. **A sweep fixes the law, not the window's shape.** In G3 to G6 no
   bundle key, accessible name, preference key or file format changes.
   Code that must leave a window to make room leaves it unchanged in
   behaviour, in its own commit, before the fix.
4. **The review limit agreed with the owner stands:** one independent
   review per unit, its probes run again on the fixes, an open serious
   problem goes to the owner, the rest to the ledger.
5. **On the owner's Mac** nothing is downloaded or installed, every probe
   and Maven run goes under `env -i`, real tools run only under
   `sandbox-exec` with the network denied, and a walk removes its own
   grants. A GitHub runner may install what it needs.
6. **Nothing public is written without the owner's yes:** no issue or
   comment at another project, no discussion, no repository setting. The
   private report to Apache is still unanswered, so nothing more is said
   in public about that flaw.
7. **A sentence on the front page is changed only to become true.** The
   positioning line and the pitch are the owner's. H1 and H4 correct and
   remove. They do not sell.
8. **Numbers.** The next version number comes from the CHANGELOG head.

## A. The record

### A0. Land this plan, and the record's small corrections

**Do.**
- This file is linked from `docs/engineering/README.md` and named in
  `plan.md` under "What is next". Check both, and name it in CLAUDE.md's
  document list as the work order in place of the last one.
- Carry the local commit "The DB window's test fixture closes what has
  left the window" into the first release.
- Correct stale ledger text where the readers found it: 134 ("one
  mechanism of forty-four"; the table has 51 that run, 10 that read, 3
  held), 147 (the Windows installer has been per-user since 3.15.0), 157
  (the knob can be worked by a screen reader; the switch cannot), 26 (the
  `debugged` journey stops at a breakpoint every night), 98 (the fix is in
  NetBeans 32; it waits on our own bump, U1), 36 (four kits, not two),
  and `ops-hub.md`'s line that calls the Terminal tab title open.
- Close ledger 131 with its reason, or give it a test of its own: test
  JVMs have used an in-memory preferences store since 3.17.0.
- `RackGalleryDocsTest` writes `docs/racks.md` and is in no line of
  `gates.md`. Add it, and let `GatesIndexGateTest` find a generator by its
  use of `nmox.docs.write` and not by its name's ending.
- CLAUDE.md says a part that leaves a window counts for the coverage
  floor. Four of API Studio's parts are excluded by name (ImportExport,
  Environments, CollectionsPane, ResponsePane). Do not fix it here: S1
  does. Write the true sentence now.

**Proof.** The document gates and the generated tables are green after
`-Dnmox.docs.write=true`. Every corrected ledger line names the file and
line that shows it.

## G. A question belongs to the project it was asked in

The law is in CLAUDE.md under QUESTIONS, and three windows keep it under
three names (`leftSince` twice, `reloadedSince` once). No gate knows the
law, so no gate noticed where it is missing.

### G1. Infra Deploy and Docker Write Files act on the project that was shown

**Why.** These two can cost money and overwrite a file, and the second
needs no unlucky moment.

**Read, not reproduced.**
- `InfraDesignerTopComponent`, Deploy: the plan is built before the
  question. Under the question no operation counts as in flight, so a
  change of project loads the other design into the same graph. On yes,
  `client.execute(plan, graph, …)` runs the first plan over the second
  graph. In the client a step whose node is not in the graph falls back to
  DigitalOcean whatever its provider was, the new id is stored nowhere,
  and the save writes the second project's file.
- The deploy log is written to whichever project is aimed when the
  operation ends. Destroy acts on the captured nodes, as asked, and then
  saves the other project's file, so the first file keeps links to
  resources that are gone. The drift question is posted before its lock
  ends.
- `DockerPanelTopComponent`: the previews are made at first show, by the
  recipe list and by the button, and never when the project changes.
  Write Files takes the folder from the live aim and the text from the
  last preview. It writes on the event thread with `Files.writeString`.
  No test names the class.

**Design.**
- The window takes the project and the graph when it asks, and compares
  when it is answered. An answer for a project that was left writes
  nothing and says so in the status line, in the words the studios use.
- The client refuses a plan step whose node is not in the graph it was
  given, before the first request, and says which step. This guards the
  money whatever a window does, and it is the half to build first.
- An operation carries its project to its end: the log and the save go to
  the project that started it. If that project is no longer shown, the
  ids are still written to its file, by the lane that writes it.
- The Docker panel makes its previews again when the project changes, and
  Write Files compares the project a preview was made for with the one it
  is about to write to. Writes go through `AtomicFiles`, off the event
  thread.

**Traps.** A real cloud API is never called: use a recording client. The
window classes sit at their size ceiling, so move the operation out first
(rule 3). The Docker panel's first test needs a fixture; the docs forge
gives the panel a filtered Docker view, and a test gives it none.

**Proof.** A test per bullet above that fails before the fix, each
through a stub `DialogDisplayer` that changes the project while the
question is open. Mutation: remove the comparison, remove the client's
refusal, each caught by a named test. A walk in the assembled app with the
journey harness's way of opening another project under an open dialog,
with a simulated provider. One review, with money and overwritten files
agreed as what blocks.

### G2. One type and one ledger for "asked in"

**Why.** Three spellings and no gate is how seven surfaces were missed.

**Design.**
- A small type in `core` that holds the project a question was asked in
  and answers whether it has been left. The three studios' methods become
  thin calls to it, with no change in behaviour.
- A ledger test in `application`, in the manner of
  `SpawnSiteTrustLedgerTest`: its population is every class that listens
  to the project aim and also raises a question, a chooser or a balloon
  with a click. Each call site is classed: guarded by the type, safe by
  capture (the project was fixed before the question and passed along),
  display only, or open with a ledger number. A new site with no class
  fails the build.
- The sites G3 to G6 will fix are entered as open, under one new ledger
  item, so the build stays green and the list shrinks in the open.

**Traps.** Derive the population from the source, not from a list of
window names. Give it a control: a site made unguarded on purpose must be
named by the test. Read the five question bodies the reader did not read
(ChainLookups, NetworkDialog, ResultsPane, ResponsePane, FormPanel).

**Proof.** The ledger test fails when a guard is removed from one studio
and when a new unclassed question is added. `gates.md` has its line.

### G3. Git: the chip and the GIT device

**Read.** The pull request list is fetched for one folder and Checkout
reads the aim again, so number N of one project can be checked out in
another. The GIT device runs `git add -A` in the folder taken when the
command began, and the commit asks for the folder again after the message
prompt: staged in one project, committed in the other.

**Design.** The pull requests carry the folder from the press to the last
command. The GIT device cannot: a project change closes its rack and the
device with it, so what is left of the commit is dropped and said. (The
first build carried the folder here too, and passed only over a rack that
stays.) A dialog shows the folder's name with the number or the message.
Found by the review and fixed here: a checkout that failed ran
`git reset --hard`, which deleted what had been changed while the question
was up.

**Proof.** A failing test for each with two repositories in temporary
folders, one of them over the rack the product uses, then the ledger
entries of G2 move out of open.

### G4. The Task Board

**Read.** About fifteen dialogs. `mutate(() -> board.X)` reads the board
and the folder after the answer. Several changes go by position in a list
(delete, rename and limit of a column), so after a reload they change a
different column. The board object handed to the save lane is the live
one, and the event thread may change it while it is written.

**Design.** Slice it. First the write: the lane gets a copy. Then the
changes by position. A column has no id in the file, so a gesture keeps the
column itself and asks the board where it stands. Then the questions,
through G2's type. A pull that reloads the same project's board under a
dialog is the same case as a change of project and gets the same answer. A
reload that says what the board already said is none.

Found while it was built, and fixed here: the file was noted as read before
the board on screen was taken from it, so a change made in that moment wrote
the older board over the pulled one, or was gone from the screen and with
the next change from the file. A menu left open is a question too.

**Proof.** A failing test per slice. The board's file format does not
change, and `ProjectFileCorpusTest` shows it.

### G5. Block Studio

**Read.** Remove acts on the active component of whichever workspace is
loaded after the answer. An import replaces a component of the same tag
in the current project. While a load is under way the folder is already
the new one and the canvas is still the old one, and Save does not look:
one project's component can be written into another's `src/components`.

**Design.** A save is refused while a load is under way, in words. The
newest load wins. Questions go through G2's type.
The old project's components leave the canvas when the other one is opened,
not when it has been read, so nothing can be edited that is saved nowhere.

**Proof.** A failing test for each of the three, the first with a slow
read.

### G6. The rack window, the NPM explorer, and what is left in Infra

**Read.** Load Patch and the presets apply to the current rack after the
confirmation. Mounting a shared rack checks the aim and then asks a second
question with no check behind it. Save's callback marks whichever rack is
current as saved. Export CI overwrites `nmox-rack.yml` unasked and not
atomically. The NPM explorer reads its folder one event later than the
press. In Infra a wire can be drawn between two nodes that are no longer
in the graph.

G2's list added more: Resume after a crash, API Studio's "changed on disk"
balloon, Contract Studio's look-ups, BLACKBOX's export and VERITAS's "Re-run
failed".

**Design.** "Replace the rack?" compares its own answer, so no caller can
forget to. What is read from a file is compared again after the read. A
button in a window that stays open compares the project the window was
opened in. Save marks what it wrote, not what is on screen by then. The
wire is not only a question of the project: a cloud operation can take the
canvas under the chooser. Export CI asks before it replaces a file that says
something else, and replaces only the text the person said yes to. The NPM
explorer has no question, only the folder taken too late.

**Proof.** A failing test per item. After G6 the ledger of G2 has no open
entry, and its ledger item closes.

## H. The front page says what the code does

### H1. The front page says what the code does

**Do.** Each line is a sentence that is false today, and where it is.
- Quickstart, all fifteen languages: Test Project is Alt+F6 on Windows
  and Linux (Ctrl+F6 is Test File). There is no Phoenix template; the
  Elixir one tells the reader to run `mix phx.new`. The fourteen
  translations lack the paragraph on processors and the sentence on a
  folder that holds one script.
- README: "A cloned repo's code never runs without your yes" needs the
  bound that ledger 166 states, until T1 closes it. "Secrets are
  keychain-only" needs what happens on a Linux with no keyring service.
  "Quitting leaves zero orphan processes" needs ledger 125's case. "Two
  GitHub requests" against the questions page's four. The line that dates
  its numbers to 3.13.4.
- Questions page, the table of what leaves the machine: Cloudflare, the
  database connections, the contract watch's WebSocket, BEACON, the IRC
  reconnect, and that opening a trusted Angular project is enough for the
  registry question. The row on language servers waits for H2's answer.
- SmartScreen is named in the README and INSTALL.md only. The quickstart,
  the questions page and the site need the sentence. The site names no
  processor at all.
- The Homebrew cask does not refuse an Intel Mac, which then downloads
  308 MB to be told no. Give the cask's source its processor line.
- Pictures that must go at once, because of what they show and not how
  they look: the editor picture with a home folder in it, and the first
  launch picture that reads "NMOX Studio 1.0". H3 does the rest.

**What the build found that the list above did not have.**
- ⇧⌘N, which the Welcome tab, the guide and the shortcuts sheet name for
  New Project…, was dead since 1.4.0: the mask that frees the chord from
  the platform's wizard hid our own file of the same name.
- The Phoenix template is also offered in the user guide and in the Project
  Studio tutorial, in fifteen languages. The Elixir template does not tell
  the reader to run `mix phx.new`; its README says when one would.
- On Windows no secret is in a keychain: the platform keeps them encrypted
  in its settings, for the Windows account. The Linux without a keyring
  service is the second case, not the only one.
- The Ops Hub asks the provider once a minute and each server every fifteen
  seconds, and a debugger's attach configuration can name another machine.
- No existing picture stands in for the first launch, so that one waits for
  H3. The editor picture was replaced by the guide's own.

**Gates.** `DocsMenuDoorsTest` checks menu names. Give the keys the same:
a chord a newcomer document names is looked up in the keymap for each
system. A template a newcomer document names is in `ProjectTemplates`.
And one ledger of promises: each sentence of the README's facts block,
of SECURITY.md's promises and of the network table is listed with the
gate that holds it or the ledger item that bounds it, and a sentence in
those three places that is not listed fails the build.

**Proof.** The three gates fail on today's text before the correction.
The translated lines are read back by a reader of each language, as the
house does for bundles.

### H2. A language server that only reads, and the address a file names

**Why.** `ServerTrust` classes `vscode-json-language-server`,
`yaml-language-server` and `taplo` as READS, so they start in a folder
nobody trusted. The reason written beside two of them is that they fetch
the schema a file names. The probe that put them in the table used a
local schema. If the fetch works over the network, opening one file of a
cloned repository tells an address of the author's choosing that the file
was opened, and asks any address the machine can reach, the local network
included.

**Design.**
1. Measure first, with the probes under `scripts/probes/servers-that-read`
   and a trap that listens on the loopback: a file that names the trap as
   its schema, in an untrusted folder, on Linux and Windows. The control
   is the same file in a trusted folder, which must reach the trap.
2. If it reaches the trap from the untrusted folder, close it at the
   narrowest place that holds. The product greets servers itself
   (`ServerHello`), so first try telling these servers not to download in
   a folder without trust. If a server has no such switch, or does not
   obey it, the server is held until trust like the others.
3. The trust table's entry for a server says whether it asks the network,
   beside how the row is known.

**Traps.** A server that answered nothing proves nothing: the probe needs
a sign that the server read the file. The trap is the claim, so a second
reader reads the trap. A setting that is sent and ignored looks the same
as one that works until the trap is asked.

**What the measuring changed.** Three servers were suspected and four
asked: gopls fetches the modules a `go.mod` names. On Windows a path can name
another computer too, and no setting of a server's is about that: seven
opened such a path, the shell server through its helper. The switch is not
the narrowest place that holds: one server of the four has one. What a program is started with holds for all (its
proxy points nowhere), and Node loads a file first that refuses such paths.
gopls and taplo are not Node's, so on Windows they are held. Ledger 172 was
the same defect and is closed with it.

**Proof.** The probe's verdict on both systems, with the control. A
journey: an untrusted folder with such a file, and the trap hears
nothing. The questions page's row says what was measured. If step 1 finds
no request, record that and correct only the sentence.

### H3. The pictures at the door

**Why.** It is the first thing the product plan asked for before the link
is posted, and it is still open. The first picture on the README shows
five idle devices and no cable, under text that sells cables. The picture
of KVASIR shows raw `**Diagnosis:**` marks, an empty fix, and a test
device that counts no failure beside a failed test. Block Studio's picture
is an empty canvas. The learning picture is a list of languages.

**Do.** First read the KVASIR picture as a defect report: if the device
shows raw marks and a wrong count in the product, that is a ledger item
and a fix, not a new picture. Then stage the lead scene again: a current
project, the rack with cables and a run under way, the editor on real
code. Run the forge in every language that shows it and read every
picture. No picture shows a home path, a network address or a name.

**Found when the KVASIR picture was read (2026-12-31).** The raw marks and
the empty fix were a defect, mended in 3.15.0; the picture is older. The
count was two things. The forge writes its failed run past the test device,
so that device has nothing to count. And in the product it counted nothing
either where Node is 23 or later, which prints another form: mended in
3.24.15. **Done in 3.24.16:** VERITAS really runs in the picture, and its
count and KVASIR's words are about the same test.

**Traps.** The forge gets the filtered Docker view, always. The staged
scene feeds the guide in fifteen languages. A dialog that is disposed
reads as accepted.

**Proof.** Each picture is read against its caption by someone who did
not stage it.

### H4. One feature list on the README

The README has five lists of features on one page and calls the last one
"the one list of everything". Keep that one, link it from the top, and
remove the other four's repetitions. No sentence is added (rule 7). The
proof is a count, and a gate that holds it. **Found (2026-12-31).** The
one list of everything left out three windows that the others named:
Project Studio, the Ops Hub and the Tests window. They stand in it now.
The counts of devices, grammars, learning spaces, engines and chains stood
in up to four places each and stand in one.

## N. The first hour

### N1. The first hour: Run, names, ports, hints

| Ledger | What a newcomer meets | What to do |
|---|---|---|
| 160 | Run is grey in a new Python or PHP project | Give both a Run where the rack already knows one (`main.py`; the PHP template's own server), or say on the button why there is none |
| 161 | A Go starter named `go`, `cmd` or `___` cannot build | Refuse the name in the wizard, in words |
| 158 | SONAR says no port is open where it could not look | Say "could not look" where the tool is missing or failed; `netstat` on Windows if it is cheap |
| 143 | The Linux hint installs a Node too old for the lesson | Correct the hint in the learning catalogue |
| 139 | The servers dialog says TypeScript is missing while the bundled compiler serves the file | The dialog lists what serves the file |
| 151 | A clone before `npm install` is judged by the bundled compiler, unexplained; the portable zip carries none | Say which compiler is judging; find out why the zip has none and give it one, or say so on the download page |
| 152 | A GET with a text body drops the body in silence | Say so before the send |

**Proof.** The template journeys already make each of the fifteen
templates. Each now presses Run and holds that it starts or that the
refusal names its reason. A test per row. A walk of the quickstart as
written, on the assembled app, key by key.

### N2. What a runner can show now

Each of these waits for a reason that is gone: a runner can do it.

| Ledger | Question | Where |
|---|---|---|
| 85 | Does the Windows launcher read the language from the user's conf? | done, 3.24.15: it did, and never started again; the journey `language` and a step of the Windows installer check |
| 26 | js-debug on Node 20 and 21 | with U2 |
| 140 | Is the Angular template's underline painted? | done, 3.24.16: yes, with Angular's reason in the margin; the Angular starter's journey asks every night on Windows and Linux |
| 147 | Does F5 start what the chord is bound to? | done, 3.24.16: yes, and it goes on from a breakpoint; the journey `debugged` presses it every second time |
| 148 | KVASIR against a real local model server | done, 3.24.16: Ollama and llama.cpp's server, two rows of the live lane. LM Studio is a desktop program and has not been met |
| 142 | A MySQL with a bad certificate is refused in the server's words | done, 3.24.16: a test in the MySQL and MariaDB rows, with the certificate each makes itself. MySQL is refused, MariaDB proves itself and is taken |
| 141 | The `.dockerignore` exceptions beside a real docker | done: `OpsHubLiveTest` has read such files beside a real docker every night since 3.24.4 |
| 163 | 34 tests of Windows behaviour that do not run on Windows | done, 3.24.16: all of them do, and they found four defects in `nmox -w`. A junction is still in no test |

Slice it by lane. Each row ends as a line in a lane that runs nightly, or
as a ledger line that says what was seen.

## L. Nothing typed is lost quietly

### L1. Nothing typed is lost quietly

| Ledger | The loss | Design |
|---|---|---|
| 167 | The keychain can refuse a secret and nobody is told. `saveAndCheck` has two callers, both migrations | First measure on a Linux runner with no keyring service what the platform does. Then every save a person typed is checked, and a refusal is said where the secret was typed |
| 170 | A deployment receipt that cannot be saved is only in a balloon. A held database connection dies with the app | The receipt is held and offered again. Held connections are kept in the personal state |
| 164 | Saving a project file that is a link replaces the link with a file | `AtomicFiles` writes to what the link points at. **Corrected in 3.24.12:** only where that is an existing file of the same name. A repository can carry a link, and one that leads to another kind of file would have let a clone choose which of your files is overwritten |
| 36 | Four kits write `index.html` raw under an open editor | Through the file's `DataObject`, as the house law says |

**Traps.** `Keyring.read` answers null for "refused" and for "nothing
there". A link on Windows needs a right the runner may not have: the test
says why it is left out there, in its annotation.

**Proof.** A failing test per row. A walk on Linux for 167. The
README's sentence on the keychain is then made exact in the same release.

## T. Trust

### T1. A commit that would run hooks asks first (ledger 166), one day

Three things were tried and failed, and the ledger lists them. One was
not: our own question in front of the commit action. Ask only when the
repository has a hook that would run or a hooks folder set, and name the
file. **Limit: one day.**

**Corrected when it was built.** "Wherever it is registered" was wrong. The
Team menu and the context menus make their rows in code, and there are two
doors more than the three this named: the Commit buttons of the Show
Changes and Diff windows, which call the action directly. All five open the
same commit window before anything is committed, so the question stands
there (`CommitHooks`). It holds on every door. What is not a commit (merge,
revert, cherry-pick, rebase, pull and push) asks since 3.24.20, at the place
where JGit looks for a hook (`HookGate`), and so does a transfer that would
start a program the settings name for a remote. What JGit runs besides, a
filter programs of git's settings, asks since 3.24.21 (`FilterGate`, ledgers
187 and 188).

### T2. The trust rule moves to `core` (D5, part two)

The design is in the last plan under D5, "Design, part two". Both of its
dependencies are done. Build it as designed, with no change in what is
asked or when. The proof is the spawn ledger and the journeys, unchanged
and green, and `ModuleTableGateTest` with no new edge.

**Found when it was built.** The last proof said "with fewer edges", and no
edge was there to remove. `core` and `web3` never named `rack`; they reached
the rule through a lookup. `editor`, `tools`, `project` and `ui` name `rack`
for the question, the aim and the runners as well. What went is the lookup
that could answer null, and with it the one place that read a null as a yes
(Contract Studio's `forge`). What the design had wrong is written beside it
in the last plan.

**Found by its review.** The rule had not changed, over 42 stores and 71
folders compared answer by answer. The gates around it had: four of them
looked for the names it used to have, and five classes that broke their
laws passed.

### T3. DB Studio says what a connection does about TLS

Ledger 142. PostgreSQL connects with `prefer`, which is not said
anywhere, and a connection taken from the Services window gets none of
DB Studio's checks. Do not change a default. Say the mode in the
connection dialog and on the tree, and say on a Services connection that
NetBeans made it. Whether the default should change is the owner's.

**Found when it was built.** `prefer` is weaker than its name. The driver
checks no certificate, and when a server that has TLS refuses the encrypted
login, the driver logs in again in the clear by itself (measured with the
bundled 42.7.15). MySQL's and MariaDB's driver sends the login to a server
whose certificate nobody vouches for, and keeps the connection if the server
proves that it knows the password (its review found that). MongoDB is always
in the clear, and the dialog offers nothing for it. All of it is said now;
the ledger item has the measurements for the owner's decision.

## P. The pipeline

### P1. Flaky tests as a class: open files, and ten builds of one commit

**Why.** Fourteen test methods failed and then passed in three weeks.
Five are one fault. The other nine are races in window tests, most of the
shape "waited for the cause, read the effect".

**Design.**
- **Open files.** A temporary folder that cannot be deleted names the
  file and the test, and the fixture that started something ends it. The
  `rack` module ignores such failures by a setting, which hides the leak
  it has. Give every module one answer: the window fixtures of the three
  studios and the rack wait for what they started, and a leak is a
  failure with a name.
- **Ten builds.** A workflow that builds one commit ten times on Linux
  and Windows, where runners are plenty, in normal and in reversed class
  order. It runs weekly on `main` and on a push to `soak/**`. The one time
  this was done by hand it found a product defect.
- **Before a push.** `scripts/soak.sh`: the test classes changed since
  the fork point, twenty times. Two of the last three red builds would
  have been caught by it.
- Two tests have no named cure: `RealJsDebugIntegrationTest`'s attach on
  macOS and `ReplacedConnectionTest` on Windows. Find the cause or say
  what is not known.

**Proof.** A leak made on purpose fails with the file's name on Windows.
The soak workflow's first run is read to the end, and every red in it is
a ledger line or a fix.

### P2. The release's two waits, and a red that reads as green

**Read.**
- The macOS release job takes 45 minutes and 41 of them are two
  notarizations in sequence, the app and then the disk image. A lost
  connection counts as a refusal, and a 60 minute job was done again for
  it.
- A build of `main` asks for a Mac again for a tree the pull request has
  already built on one. 113 of 290 macOS jobs got no machine.
- The gauntlet's macOS jobs may fail without failing the run. 3.24.7's
  run is green over a red Mac.
- Ledger 162: a failed release run with 21 files reads as complete.
  Ledger 165: the signing client is fetched with no hash.

**Design.** Recon first, on a `measure/**` branch and with the release
workflow's dry run: can the disk image go to Apple before the app's
answer is back, or is one of the two tickets not needed for what the
README promises (a first launch with no network)? `release-signing.md`
says the ticket's survival through the copy into the image is assumed and
not measured; measure it. On a lost connection, ask about the same
submission again. Let `main` skip the macOS build when its tree is the
tree a green pull request built. Make a masked red visible in the run's
summary and in `release-run-verdict.sh`.

**Traps.** Never try this on a real tag. A published tag is never moved.
Pushes that touch workflows go over SSH.

**Found (2026-12-31).** The two waits stay in sequence. The image holds the
app with its ticket, so it cannot be made before the app's answer, and its
own ticket is for exactly those bytes. One ticket less would leave the app
without its own, which is what a first launch with no network rests on. The
two waits were 18 and 24 minutes for 3.24.12, and nobody sits through them.
What cost something was the lost connection and the second Mac, and those
are gone. The review found one thing more: between two jobs of a pull
request's run the gate could read one pass as all of them.

**Proof.** One release whose time from merge to 21 files is measured
against the table in "Measurements". A dry run in which a red Mac job is
reported as red.

### P3. The journeys' promotion

This is B1d of the last plan. One green night stood on 2026-12-30; both
red nights before it were Windows. Before the tenth night, decide two
things and write them into `journey.yml`: a red macOS job does not start
the count again while runners are short, and `debugged` and
`network-folder`, which failed on Windows on a measuring branch with no
cure recorded, are either explained or left out of the blocking set.

## I. Hearing and counting

### I1. Counting that subtracts our own machines, and the report door

- `scripts/funnel-report.sh` subtracts what our own workflows download,
  counted from the runs of each release and not from a constant. What is
  left today is the same six files per release: find what takes them.
  **Found (2026-12-31).** One machine takes every file of every release
  once, back to 1.8.3, the checksums and the parts list included; the
  second disk image is the maintainer's own `brew reinstall`
  (`post-ship.sh`). Nothing else is left in 3.24.7 to 3.24.11, and the
  module files say the same of updates from inside the app: 9 fetches, 8
  of them the gauntlet's.
- Read what Help ▸ Report a Problem… and Ask a Question… put into the
  page they open: the version, the system, and nothing private. A report
  that needs three questions back is a report that was not heard.

## U. Upkeep

### U1. The platform after RELEASE310

The design is C4a of the last plan. Three corrections from this reading:
what apache/netbeans#9643 fixes is ledger 98 (the debugger's stack
annotation), and it is in tag 32. Ledger 45 does not close: the client
still has no `registerCapability`. TM4E is still 0.14.1 there, so ledger
130 does not move. Read the fifteen classes we reach by reflection first.
Bring the upstream state of 45, 123, 130 and 138 up to date in the same
pass.

**Measured and held 2026-12-31**, on GitHub's machines, with no version moved:
[release320-dossier.md](release320-dossier.md). It builds, passes the tests and
the journeys on three systems, and the names we reach into are there. It is
held because 32 does not start its bundles on a computer in Saudi Arabia, and
because a key with a passphrase no longer signs in to git. Reopens when
NetBeans 33 is out: measure both again there first. U4 waits with it.

### U2, U3, U4, U5

- **U2** is C4c: js-debug from 1.140.1, with Node 20 and 21 on a runner,
  ledgers 26 and 25, and the early pause of ledger 156.
- **U3** is C4b: the grammars from a current tag, and the eighteen with no
  recorded version (ledger 168).

  Done 2026-12-31. Seventeen of the twenty changed files are from 1.151.1. C++, R
  and YAML keep theirs: the newer file was slower, or lost colours, or is written
  for an Oniguruma that joni is not (`NOTICE-grammars.md`). The old and the new
  colours were compared character by character, the larger languages over real
  files.
- **U4**: JavaFX's new major, after U1, with ledger 99's text widths
  measured again on Linux as that item asks at each bump.
- **U5**: the example device's pom, CycloneDX, and a decision written
  down for jQuery 4 and Inno Setup 7, each of which is a new major.

  Done 2026-12-31. The example has the compiler and jar plugins of our own build,
  CycloneDX is 2.9.3 and jQuery 3.8.0. jQuery 4 waits: it removes what classic
  code calls, and 3.x is still mended (`NOTICE-vendor.md`). Inno Setup stays
  at 6.7.1, the newest that Chocolatey carries (`release.yml`). The enforcer
  plugin stays at 3.7.0, because 3.8.0 asks for Maven 3.9.0 itself. That
  showed that our own floor was wrong: we said Maven 3.6.3, surefire needs
  3.9.0, and Ubuntu 24.04 has 3.8.7. And running Classic Kit again after a
  library was raised put a second copy of it on the page.

## S. Structure

### S1. Parts that left a window count, and the thread findings are read

- After G1 and G4 to G6 the operations of five more windows stand in
  classes of their own. They count for their module's coverage floor, and
  so do API Studio's four parts that are excluded by name today. Where a
  floor then falls, write tests; do not move the floor.
- SpotBugs has its two groups about shared variables off for the whole
  product. The last three releases were about exactly that. Switch them
  on for one module at a time, read every finding, fix what is real, and
  keep an exclusion only by class and with its reason.

## Held, with the condition that reopens each

| Not now | Why | Reopens when |
|---|---|---|
| Catching the fourteen translated guides up with the English one (322 changed lines against 4 since 3.18.0) | Nobody reads them yet, and H1 corrects the newcomer's pages in all fifteen | A visitor or a referrer from another language shows in the funnel, or the owner posts the link in one |
| The rack's seven-package cycle (53,031 of 70,636 lines; about 69 references point backwards, 29 from `model` to `service`) | No user-facing gain, and the sweeps of G change the same files | After G6 and U1. Start with `model` no longer naming `service`, as one package |
| Run Collection's repeats, data files and folders; OAuth refresh (ledgers 152, 154) | Features; the freeze stands | A user asks |
| A public suffix list for the cookie jar (ledger 153) | Same project only, and it needs a refreshed list | A second project can read the jar, or a user reports it |
| The unmeasured rows of the trust tables (ledgers 134, 155) | Each unmeasured row errs toward asking | A row is wanted on the side that does not ask |
| Winget, Scoop, Flathub, the AUR | They wait on signing, or on a decision below | The certificate is bought; find out then whether Scoop needs it at all |
| A native launcher (ledgers 118, 138), process groups (125) | As the last plan held them | As written there |
| Everything else in the last plan's "Held" table | Unchanged | Unchanged |

## Decisions for the owner

None of these blocks a package. The first five cost minutes and change
what a stranger meets. A recommendation stands beside each, and it is
only that.

1. **Private vulnerability reporting is off**, and SECURITY.md sends
   reporters there. One switch. Recommended: on, before anything else.
2. **`FUNNEL_TOKEN` is not stored**, so the daily archive holds no
   visitors and no referrers, and the day the link is posted will not be
   seen. Recommended: store it.
3. **The wiki is on and empty.** Recommended: off.
4. **A welcome discussion** that links the questions page. Public writing
   under the owner's name.
5. **Branch protection on `main`.** Today a script on one machine is what
   blocks. Recommended: on, with macOS not required while runners are
   short.
6. **Windows code signing** (ledger 86b). Still the widest wall on the
   widest system.
7. **The release train.** There are 778 releases, 24 of them in the last
   week, and a stranger sees three in one day. The product plan asks for
   one feature release a week from the day the link is posted.
   Recommended: from now on one release for each group of this plan, and
   a patch at once only for a security defect or a loss.
8. **How the product is built.** The questions page says it. The README
   and the site do not, and a stranger finds it in a minute from the
   commit list. Recommended: one line in the README's facts block.
9. **Report NetBeans' status line defect upstream** (ledger 123): the
   wrong line is still on their main branch and nobody has told them. It
   has nothing to do with the private report. Public writing.
10. **A Linux arm64 build and an Intel Mac build.** Recommended: say on
    the site which processors are served, which H1 does, and decide the
    builds when the funnel shows someone turned away.
11. **Does PostgreSQL's default TLS mode change** (T3)?
12. Still as the earlier plans left them: the launch date, the
    positioning line, the old test grants in the real trust store, credit
    for Gemini's newer model, and a real cloud server, which stays a no.

## Measurements

Read on 2026-12-30. Nothing was built or run for them except read-only
calls to GitHub.

**Outside.** 3 stars, 0 forks, 0 outside issues, discussions or pull
requests. 8 visitors and 17 views in fourteen days, no referrer. The most
visited page is the Postman migration tutorial, with 3 visitors. 778
releases; 24, 3, 0 and 0 in the last four weeks, newest first. Less our
own workflows, each of the last twelve releases leaves 2 disk images, 1
Windows installer, 1 Debian package, 1 tar and 1 zip. (I1 found whose they
are: a machine that takes every file once, and our own cask reinstall.)

**The ledger.** 39 open, 28 standing by decision, 10 closed with a
remainder. 30 of the 39 open rows were checked against the source.

**The lanes, 21 days.** 326 runs. 113 of 290 macOS jobs got no machine;
none of 704 Linux and Windows jobs waited. 4 of 27 builds of `main`
failed a test and passed on the same commit. The commits of 3.23.3,
3.23.4, 3.24.2 and 3.24.5 were never green on `main`, for want of a Mac.
The build takes 12 minutes on Linux, 18 on macOS, 16 on Windows. All 15
rows of the live lane have run and were green on its one night. The
repository is public and its runner minutes are not billed.

| Release | Pull request to merge, min | Merge to 21 files, min | Waiting for a Mac, min | Apple, min |
|---|---|---|---|---|
| 3.24.0 | 55 | 51 | 16 | 45 |
| 3.24.1 | 23 | 56 | 0 | 50 |
| 3.24.2 | 179 | 161 | 263 | 44 |
| 3.24.3 | 117 | 70 | 135 | 23 |
| 3.24.4 | 32 | 50 | 5 | 44 |
| 3.24.5 | 18 | 164 | 113 | 46 |
| 3.24.6 | 32 | 39 | 13 | 33 |
| 3.24.7 | 19 | 136 | 17 | 53 |
| 3.24.8 | 106 | 57 | 88 | 31 |

**Structure.** The size ratchet lists 33 classes and each is at its
ceiling. JaCoCo leaves out 76 patterns, 35,551 of 251,247 main lines:
40% of `infra`, 25% of `ui`, 10% of `rack`. SpotBugs has 41 exclusions,
29 of them for the whole product. 95 tests are left out on a system by
annotation, 34 of them because they were not ported to Windows. No test
is disabled outright.

**Pins.** The platform is RELEASE310 of 2026-08-23; RELEASE320 is of
2026-11-16. JavaFX 26.0.2 against a 27. js-debug 1.140.1 against 1.151.0.
The grammars are from VS Code 1.95.0 against 1.151.1. Dependabot's last
eight pull requests were closed unmerged and their bumps carried by hand.

**The front page.** The README is 333 lines with five lists of features.
The quickstart and four other newcomer pages exist in fifteen languages;
the README, the questions page, INSTALL and SECURITY in one.
