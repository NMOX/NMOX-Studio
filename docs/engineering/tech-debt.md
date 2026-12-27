# Technical Debt Ledger

The **current** debt record. Rewritten during the v1.22.0 Snow Leopard
sprint, extended by the v1.23.0 completeness sprint, worked through
end-to-end by the v1.26.0 complete-system sprint (2026-07-03), and
re-audited whole by the v1.36.0 senior-review sprint (2026-07-05: a
six-lens read-only architecture audit, then fixes for everything it
proved), and again by the v1.56.0 third senior review (2026-07-12:
five lenses over the v1.40–v1.55 surface; fixes for the proven, items
41–44 added with reasons). Every entry is either open with a reason it was deferred, or
closed with the version that closed it. The v0.x-era debt documents in
this file is the truth.

The v1.26.0 sprint took a rule to the whole ledger: **build every
feature-shaped item; re-examine every refactor-shaped item with fresh
evidence rather than a remembered reason.** The feature items (0a–0f)
all shipped. The refactor items (1–7) were each re-inspected — most
verdicts held and two sharpened into outright won't-fix once the code
was read again rather than recalled. A deferral you can defend after
re-reading the code is a decision; one you only remember making is a
guess. These are decisions.

## Open — added by 3.23.1 (2026-12-25)

### 156. What starting a tool on Windows does not do

Measured on GitHub's `windows-latest` with its own Node, before and after:
`npm` resolved to the Unix script beside `npm.cmd` and ended in
`CreateProcess error=193`. `ToolLocator.isProgram` and `foundIn` are the one
rule now, `BatchCommand` quotes what cmd.exe would read, and
`ProgramLookupLedgerTest` holds every other asker. The independent review
found a blocker in the first version, measured and fixed: an npm language
server that only reads, started in a clone nobody was asked about, ran the
clone's own `node.cmd`. Its other blocker did not hold: an argument with a
space, a character cmd.exe reads and a backslash at its end arrives as it
was given on Java 21 and 25, and its inputs are kept in
`WindowsProgramTest`. What is left:

- **A project on a network folder** (`\\server\share`): cmd.exe cannot
  start there. It says so and runs in the Windows folder instead (measured),
  so an npm tool does not see the project. A `.exe` is not affected.
- **A line break in an argument** ends the command line for cmd.exe, which
  drops the rest and runs none of it (measured). Nothing here sends one on
  purpose.
- **A folder with `&` in its name above a `node_modules`**: npm's own shim
  puts its folder in a variable unquoted, so npm's tools fail there
  (measured with the shim's text). The shim is npm's to fix.
- **A program under a folder named `%NAME%`**, where that variable is set,
  is not found (measured).
- **A tool named by a relative path** is not looked for in the project, so
  PHP's `./vendor/bin/phpunit` (TEST, PREFLIGHT, the project's Test),
  `vendor/bin/pint` and `vendor/bin/phpstan` name Composer's Unix script on
  Windows, where `phpunit.bat` lies beside it. Read, not measured. Run
  Focused Test names the file in full and takes the `.bat`.
- **A batch file that hands its arguments on with `CALL`** has them read
  once more: `%NAME%` is expanded there and `^` is doubled. Elixir's
  `mix.bat` is believed to be one; not measured.
- **A program started by a `.exe`** in a folder nobody was asked about is
  that tool's own affair: the limit on where Windows looks
  (`BatchCommand.looksInFolder`) is set where a batch file is started, and
  its children inherit it.
- **Debugging `npm run dev` can stop once too early.** On Windows the
  script sometimes pauses at its first line ("Paused on debugger
  statement") before it runs on to the breakpoint: 20 of 60 starts, and 4
  of 30 with 3.23.0's own code, so it is not new; none of 30 on a Mac. One
  Continue goes on. The pause is js-debug's, and why it reaches the client
  is not known. `RealJsDebugIntegrationTest` was skipped there while npm
  could not start; it runs now, and goes past that one stop on Windows.
- **Walked by tests, not by hand**: no person opened the assembled app on
  Windows and pressed Run for this.

## Open — added by 3.23.0 (2026-12-25)

### 155. What the look above a trusted project does not see

Before a tool starts in a trusted folder, `FoldersAbove` looks at each
folder above it for a fixed table of names, each with how it is known. The
home folder, `~/NMOX` and everything above home are gone past.

- **The table is a list.** A tool nobody read, or a new version that looks
  for a new name, is not in it. About half the rows were **measured** with
  the tool on a Mac; the rest were **read** in the tool's documentation,
  because it is not installed here: ESLint, Jest, Mocha, gulp, Grunt,
  Angular's `ng`, Hardhat, PostCSS, Babel, Bower, Gradle, Zig, Dune, Stack,
  Alire, spago, Anchor, golangci-lint, asdf and mise. A third group, added
  after the review, is marked **believed**: Next, Vitest, Svelte, GraphQL,
  Nuxt, Parcel, Solhint, Netlify, ReScript, opam, hie-bios, fpm, proto and
  the rbenv family other than plenv.
- **The one independent review** found four blockers, three things to fix
  and a small one, and all were fixed. The blockers: `tsconfig.json` had
  been written off as able to name no program (bun and ts-node each ran
  one it named), other names and spellings were missing, a project opened
  through a link was looked at only by its real path, and a save started
  Prettier past a version manager's file. Its probes are
  `AboveReviewProbeTest`, `AboveReviewEditorProbeTest` and
  `AboveReviewStormProbeTest`.
- **What a tool's own child looks for is not known.** Git is not held, so
  a trusted repository's hook that runs `npx` looks upward like any other
  program. So does a script that changes folder first.
- **A yes is about a name.** The contents can change afterwards with no
  new question, as they can in a trusted project.
- **Folders above home are never looked at.** On Windows a
  `C:\node_modules` is above every home folder, and any account on some
  machines can create it.
- **A cable or a timer can bring up the question** the first time, as it
  can for an untrusted repository. After Keep Safe it asks no more that
  session.
- A stray `package.json` above a project now stops its language servers
  and tools until it is answered for. The list errs toward asking.
- The names allowed are never listed for the person or taken back in the
  app. They are in the preferences node `above`, beside `trusted`.
- The fourteen translated guides describe the older behaviour, and no
  native reader has read the new sentences.
- In Hebrew and Arabic a trust question's text reads right to left and is
  set flush left, as it was before this release.
- Walked in the assembled app on a Mac, in English and Hebrew, with a rack
  device. A language server's own notice was not walked, and nothing was on
  Windows or Linux.

## Open — added by 3.22.0 (2026-12-25)

### 154. What an OAuth 2 sign-in in API Studio does not do

- A token that runs out is not renewed. A refresh token in the answer is
  not kept, and an API's 401 is shown as the 401 it is, with no hint that
  the sign-in should be sent again.
- Two grants only: a person in the browser, with a code and PKCE, and the
  app with its own ID and secret. No device code, no password grant, no
  implicit grant, no client certificate and no signed client assertion.
- The answer's `iss` (RFC 9207) is not checked. What a mixed-up server
  could gain is bounded by the question, which names both addresses.
- No discovery: the two addresses are typed in or come with an import. An
  audience, a resource and Postman's extra parameters are not sent, and the
  import report names them. One more for the browser can stand in the
  sign-in page's address (`?audience=…`); one for the token cannot be said.
- Walked against a server written for the walk, which checks PKCE. **No
  real identity provider was signed in to.**
- The one independent review found four blockers, six things to fix and
  eight small ones, and all were fixed. The blockers: a user name in the
  token address hid the host from the question, long texts were cut there,
  a kept value could move the token's path after the yes, and Explain held
  back the kept token but not the refresh token beside it. Its probes are
  `OAuthReviewTest` and `SignInReviewTest`.

## Open — added by 3.20.0 (2026-12-25)

### 153. What a session in API Studio does not do

- There is no public suffix list. A cookie set for a shared parent domain
  such as `co.uk` is refused only when that name has no dot in it, so two
  sites under one public suffix could read each other's cookie in one
  project. Browsers ship the list; it changes weekly and the app does not.
- Cookies and kept values end with the project or the app. Nothing is
  written, so a long session means logging in again after a restart.
- A Keep row takes one value: a path into JSON or a header. No XML, no
  regular expression and nothing worked out from two values.
- A kept value stands before a plain variable of its name, whichever
  Postman scope the script named. There an environment's variable stands
  before a global or a collection's. An import leaves out a global the
  collection also defines; an environment that defines it later is not
  looked at. The Session tab shows the value and deletes it.
- **Copy curl** leaves a kept value as `{{name}}`, as it does a secret,
  and has no cookies in it.
- The one independent review found two blockers, eight things to fix and
  eight small ones. All but the scope rule above were fixed, and its
  probes are `SessionReviewTest` and `SessionReviewWindowTest`.

## Open — added by 3.19.0 (2026-12-25)

### 152. What Run Collection and form uploads do not do

- A run goes one after the other, with no repeats, no data file and no
  folders inside a collection. (Values carried from one answer to the
  next came in 3.20.0: ledger 153.)
- A yes for a file is for the file at its real path and one origin. It is
  for the path, not for what the file holds: the same path with new
  contents goes without another question. That is how a build artifact is
  uploaded twice a day, and it is written in the guide.
- A form part has no headers of its own beyond the file's type, which is
  taken from its name.
- A part's type that came with an import is sent and not shown; choosing
  another file, or typing another path, drops it.
- Two files in one `curl -F` (`f=@a,b`) become two rows of the same name,
  as a browser sends them. curl nests them in one `multipart/mixed` part.
- A path on another computer (`\\host\share`) is refused by its root
  before it is looked up. The rule is tested on its strings everywhere and
  on real paths by CI's Windows lane; **no real share was tried**.
- On Windows a link put in a file's place in the moment between the last
  look and the read would be followed. Elsewhere it is not.
- (A body that is one whole file came in 3.21.0. A `curl -d @file` has
  its line breaks taken out by curl and not here, and the import says so.
  A body made of a file and more, `-d @a -d b=1`, is refused.)
- A file from `curl -d @f` or `-T f` goes with the type its name says.
  curl says `application/x-www-form-urlencoded` for the first and nothing
  for the second. An imported `-d` text has the same difference.
- Copy curl with **File** chosen and no file named gives a command without
  a body, and does not say so. Send refuses the same request.
- A choice of **Text** with GET still leaves the text out in silence, as it
  always has. A file with GET is refused in words.

## Open — added by 3.18.0 (2026-12-25)

### 151. What the TypeScript the app carries does not do

- The project's version is the one INSTALLED for it, in its folder or one
  above. A clone opened before its `npm install` is taken for a project
  with none, whatever its `package.json` declares, and gets every error
  version 7 has. When the install brings another version the server is
  started again (`StandIns.look`, every 3 seconds while a server that is
  not the project's own runs, acting when two looks agree).
- The platform counts a server that ends within its first minute as a
  failed start and gives up after five. Each hand-over in that minute can
  be one. **Read** in the bytecode, never met.
- A `typescript-language-server` that is already running is not watched:
  a project that goes from TypeScript 5 to 7 under it keeps it until the
  project is opened again.
- The portable zip and a copy updated in the app from before 3.18.0
  have none: the compiler belongs to the installers, which are per
  system, and never to a module, which is not. Linux on ARM and Macs with
  Intel have no installer of ours.
- A JavaScript project gets no automatic type packages from it.
- TypeScript's licence and notices travel in the bundle; a bump follows
  the steps at the top of `packaging/tools/bundle-typescript.sh`.
- No Vue, Svelte or Angular template intelligence comes from it: those
  servers need a TypeScript with a tsserver in it (ledger 139).

## Open — added by 3.17.0 (2026-12-24)

### 150. What the two consent units leave open

Each unit had one independent review, its findings were fixed, and the
fixes were checked by running the reviewer's own probes again on the two
units combined. No second review read them: that limit was agreed with
the owner.

**Workspace Trust, open.**
- ~~Tools read folders above a trusted project (npx, Maven, Cargo, Node's
  tools) and only git and Prettier on save were held.~~ **Closed**: what
  lies above is looked at before every start and asked about by name. What
  that leaves is item 155.
- A tool's own `git -c` overrides the IDE's git limits. `go build` finds
  the repository around it by its own walk, so an untrusted repository
  around a trusted folder is asked about.
- The ops hub's Terminal door cannot remove inherited `GIT_*` variables.
- Language servers classed as readers start untrusted.
- A loose file in the home folder or `~/NMOX` runs with whatever lies
  beside it, unasked, at the person's own press.
- Environment Doctor, Git Setup and New Project's `git init` can open
  Apple's install window on a Mac without the developer tools.
- Load Patch in home or `~/NMOX` puts switches back as saved, and its
  sentence names only the cables.
- A save stops for a trusted package inside an untrusted monorepo when
  its Prettier settings load code. The sentence names the folder.
- After a link is pointed somewhere else, cables can go by the old answer
  for up to two seconds. Starting a program always looks again.
- The spawn census cannot see native code, names built at run time, or
  processes started inside libraries.
- The build machine's real preference store still holds about 3,440 old
  test grants, the owner's to clear. Tests write their own store now.
- The fourteen translated guides describe the older behaviour, and no
  native reader has read the new sentences.
- **Not run:** the walk of the assembled app was on macOS only.

**API Studio's secrets, open by decision.**
- Leftover keychain values are never cleaned up: names that left the
  file, and tokens whose request never reached it. The first cut deleted
  a name unlisted for thirty days, and the review lost a value three ways
  nobody had asked for. A later release could list them for the person to
  clear.
- Token slots from 3.16.0 and earlier (`nmox.api.<requestId>`) are never
  cleaned up, because the id cannot prove whose they are.
- **Copy as curl**, **Copy as fetch** and Duplicate neither carry nor
  mention a token that is only in the older slot.
- A secret variable whose keychain read is denied at Send is reported as
  having no value on this machine.
- An autosave in the middle of typing a token files the half-typed text
  as a value of its own, so the person may be asked once more.
- Explain cannot tell `user:123?a=b@host` from a host and port, nor a
  dotted user name with no colon and a password containing `/` from a
  host and path. Those two are not masked.
- Redaction cannot recognise a secret that is cut short, masked, reversed
  or encoded twice; the preview says so.
- Past the ledger's bounds the least used entries are forgotten, and a
  forgotten token is asked about again.
- **Not run:** the operating system's own keychain. The walk of the
  assembled app used one held in memory, so as not to touch the owner's.
  No native reader has read the new sentences; Vietnamese uses two words
  for the keychain.

**The keyboard on a question's default answer** (`DefaultAnswerFocus`).
A question whose answers are handed over as buttons of its own making is
not covered; the Rack Gallery is the only one, and its default is Close.
On a Mac a plain OK and Cancel still opens on Cancel: moving that to OK
would make a stray space a yes.

## Open — added by 3.16.0 (2026-12-24)

### 149. What the rebuilt Apply does not promise

**In 3.15.0 and every earlier release with in-grid editing**, a script
that reads a table and then creates, drops or renames one of the same
name made Apply write the wrong table. **Measured** by the fourth review,
six of six. Fixed in 3.16.0; written here because the older releases are
still installed.

The fifth review found two more, both in main by its reading and both
fixed in 3.16.0: a statement that makes SQLite roll its transaction back
(`INSERT OR ROLLBACK`, `ON CONFLICT ROLLBACK`, a trigger's
`RAISE(ROLLBACK)`, a cancelled INSERT) took a temporary table away and
Apply wrote the real one, nine of nine; and a trigger or a cascade fired
by a later statement of the same Apply changed a row that had already
been checked, on PostgreSQL and SQLite.

The sixth review found the writing of edits sound (about 9,600 cancelled
rounds, 43 trigger and cascade cases, 206 tables) and Cancel not: with a
server gone silent during a connect, a listing or the questions after a
Run, Cancel did nothing and the window stayed unusable, for every
connection. **Measured** on three servers in the code under review, and
in main by its reading. Fixed in 3.16.0, with a Cancel forgotten while
Run connects, a PostgreSQL login without a limit, and an abort that could
hang over TLS.

The seventh review found two blockers in the new code, never released:
an ordinary Cancel on a healthy MySQL or MariaDB could close the
connection and lose the open transaction (15 of 60 in the window), and
every Apply was refused on a MySQL without `@@transaction_isolation`
(before 5.7.20, simulated). Both were fixed, each with a test. **No
eighth review read those fixes:** the owner chose to publish. Whoever
touches `CancelHook` or `driverTransactionOpen` next starts there.

Open, by what is known:
- **A key that moves is followed.** When the same script gives a row's key
  to another row after the SELECT, or another connection renames tables,
  Apply writes the row and the table that answer to the name now. Measured
  on four engines. The guide says so.
- **False refusals, each safe:** MySQL and MariaDB `TIME` as `101112`,
  `1 10:00:00` or `-0:00`, a `DATETIME` with two spaces, `YEAR` as
  `2026.0`, `DATE` as `26-01-02`; MySQL `DATETIME` ending `+00:00`; SQLite
  ` 5` and `1e5` in numeric columns; `1` or `TRUE` into `BIT(1)`.
  PostgreSQL rounds a seventh fraction digit and Apply accepts it.
- **An edit cannot be put on top of a newer value on purpose.** Since
  3.18.0 Apply refuses to overwrite a value somebody else stored after the
  grid loaded (`AsShown`). The person runs the query again, which drops
  the pending edits, and types them again. A choice to overwrite was left
  out: nobody has asked for one.
- **Where a newer value can still be lost.** On a MySQL or MariaDB table
  without transactions no lock is held, so a value stored between Apply's
  reading and its statement is overwritten (**measured** on MyISAM with a
  slow trigger). A MySQL or MariaDB `FLOAT` is printed with six digits:
  1234567 replaced by 1234571 reads the same and is overwritten
  (**measured**).
- When the reading itself fails, the message says "Statement 1 of 1
  failed", though that statement was not sent.
- A Cancel in the first few milliseconds of an Apply can take the full ten
  seconds and close the connection: 4 of 3,600 (**measured** by the 3.18
  review, with and without the new reading). No table was changed.
- `JdbcApply_zeroRows` says "the row has changed since the grid loaded".
  It appears only when no row was found, so the truth is narrower: the
  row was deleted or given another key.
- The read-back does not compare JSON, nor PostgreSQL's `uuid`, `inet`,
  `money`, `bit`, arrays, geometry and domains.
- A `FLOAT` that keeps fewer digits than were typed, and a session with
  `sql_notes=0`, change a value without a warning. The read-back is the
  only guard there.
- A function called inside a `SELECT`, or a trigger, can change tables or
  settings unseen; the grid stays editable.
- InnoDB is the only MySQL or MariaDB engine proved to roll back. Any
  other gets the "may not be undone" preview.
- A `COMMIT` or `ROLLBACK` that ends an open transaction ends the grid on
  all four engines; a stray `COMMIT` does on PostgreSQL and SQLite only.
- A connection from the Services window is shared, so an unanswered
  Cancel does not close it, and a server gone silent still holds a Run
  there.
- On SQLite a statement waiting for another program's lock comes back at
  its own `busy_timeout` and not at Cancel's limit.
- MongoDB and CouchDB listings cannot be cancelled from the button, and a
  MongoDB server that goes silent during one can hold up Disconnect.
  **Read, not measured.** As in every release.
- A PostgreSQL route that is reset, not silent, is still reported as "did
  not answer the Cancel, or did not stop in time".
- PostgreSQL `timetz` refuses some zone abbreviations (`MSK`, for one).
  Nothing is written.
- MariaDB's driver dials a second connection inside `abort`; it is given
  one second, then its socket is closed through a private field. A test
  checks the field against the shipped jar, and fails when a driver bump
  renames it.
- The fourteen translated guides describe the older Apply.
- Apply has been walked in the assembled app on all four engines since
  3.18.0. The route that goes silent was walked on PostgreSQL only; the
  tests drive it on the others.

**The debug proxy.** The macOS lane (Node 24.24) once left the client
with no reply to `disconnect` and no end. It did not repeat in 100 local
runs on Node 22.9 and 24.24. The proxy now says the end itself when a
link drops; that this was the cause on the runner is **read, not
measured**.

## Open — added by 3.15.0 (2026-12-24)

### 148. What the night after 3.14.0 reviewed, measured and left

Six units were built in one night, each read by fresh hostile reviewers
with their own probes. A unit shipped only when a review found no
blocker. Three shipped in 3.15.0. This item is what the reviews measured
in the code that DID NOT ship, which is the code 3.15.0 still runs, and
what the shipped units left.

**Workspace Trust: CLOSED in 3.17.0.** Until then a tool started in a
trusted folder could run an untrusted repository's git configuration
around it (**measured** with `go build`), a rack at rest still carried
signals down its cables, a yes to home or `~/NMOX` covered every clone
beneath, HELM read a host with a dash as an ssh option, a launch with no
screen answered yes, and the tests wrote the developer's own trust
store. What is left is item 150.

**API Studio's secrets: CLOSED in 3.17.0.** In every release from 1.97.0
to 3.16.0 a saved token lived in a keychain slot named by the request's
id alone, so a file from elsewhere that reused the id was sent it; a
token in the file replaced the saved one; a redirect to another site was
followed with whatever it carried; Explain sent a body that could echo a
credential; and a locked keychain could make a save delete a token. What
is left is item 150.

**DB Studio's in-grid Apply: CLOSED in 3.16.0.** Every item that stood
here is fixed and tested on live servers, the live-test password in
Surefire's reports included (it is read from a file now). What the
rebuilt Apply leaves open is item 149.

**KVASIR's own model server: what is open.**
- Never run against a real Ollama or LM Studio. The Options panel and
  the KEY… dialog were not seen in the assembled app (the screen grant
  had expired and nobody was there to renew it).
- Edit with KVASIR and the commit draft cannot be stopped; a stop needs
  a cancellable progress handle on the status line.
- The device and its VIEW window share one client, so a stop on either
  stops both.
- `CompleteWithKvasirAction`'s newest-wins wiring is not driven by a
  test; only the rule object is.
- The consent prompt names `host:port` while the grant is per scheme.
- `RtlPlaceholderIsolationGateTest` checks arguments only: a bare Latin
  literal that ends in a neutral character, in an Arabic or Hebrew
  value, is caught by nothing.
- No gate holds "never assert on what a key accessor returned"; the
  sweep was by hand.
- The hosted providers' "KVASIR error: …" text does not pass through the
  cleaner the own-server path uses.

**The front door.**
- About twenty-five older English pictures, taken by hand, show a path
  under the author's home folder; three show a LAN address; one shows a
  commit email. A text-recognition pass over all 468 pictures found
  them. Retaking them is the owner's call.
- The 266 translated pictures still carry the black title band and the
  name of whoever ran the forge. Both are fixed in the forge; the
  pictures change when each language is next regenerated (about 76 MB of
  git weight).
- The fourteen translated guides' alt text for the Contract Studio
  picture still describes the old, empty picture.
- The website's editor picture shows a path under the author's home and
  the search chord of an older release. It was kept: it is the better
  picture.
- The `.deb` control file's `Maintainer:` field carries a personal email
  address.
- Windows: the setup is unsigned (86b); the per-user default was
  **measured on a runner**, not on a person's machine.

**The words.**
- `VsCodeLaunchSearchProvider.message`, `VsCodeTaskProblems.message` and
  `VsCodeTaskSearchProvider.message` always format, whatever the value
  holds; the apostrophe gate classes them as formatted, which is true
  today and is not held.
- The branding module's locale jars are outside the apostrophe gate.
- The README spells two counts as words ("six engines", "eleven
  chains"); the website binds its numerals to the enums.
- The fourteen website captions and alts written this release were not
  read by a native reader.

## Open — added by 3.14.0 (ready for company, 2026-12-23)

### 147. What the newcomer's path measured and left

3.14.0 walked each stage a stranger passes through and fixed what turned
people away. These are what it measured or read and did not fix, and what
it did not run. The ranked product reading of the same list is
[product-plan-3.14.md](product-plan-3.14.md), section 4.

**Trust: what still starts or reads in a folder nobody trusted.**
- `HarborDevice` and `SonarDevice` poll the Docker CLI, and `NpmService`
  runs `npm ls`, with the project folder as the working folder and no
  trust question. Read from the spawn ledger, where each is BLESSED for a
  fixed argv. The probes were BLESSED for the same reason and were not
  safe (`npm` obeys the folder's `.npmrc`). **Not measured** for these
  three. To close it: run the hostile fixtures against each, then gate or
  move the working folder.
- `NpmExplorerTopComponent` falls back to the IDE's launch folder
  (`user.dir`) when no project is aimed. Read, not walked.
- `AnchorDevice` and `StellarDevice` show `?` while their probe waits for
  trust. The nine framework devices and GIT say that they wait.
- The Environment Doctor and the language-server presence checks now
  start in the home folder. The tool-level cause was measured
  (`yarn --version`, `python3 -c "import pylsp"`); the same path through
  the IDE, started by `nmox .` in a hostile folder, was **not walked**.
- A folder that is not a git repository and carries a rack gets the
  status-line sentence that its rack arrived at rest, and no notice with
  a click that asks for trust. The git chip's notice is the only one.

**Seen and not seen.**
- After the fix the three hostile fixtures left no marker in the
  assembled app. On the folded build, two of them were opened untrusted
  and read on screen: the status line said "this folder is not trusted
  yet, so nothing in its rack was started. Switches left off: 1. Press
  one to start it.", TEMPO stood at HALT, the git device said WAITS FOR
  TRUST, and the listener saw no request. The version read-out said
  "vite 7.0.0 → trust to ch…", cut by its own width; the text is now
  **needs trust**, which fits. The shorter text was **not seen on
  screen**; a unit test holds it.
- Seen in the same walk: Help ▸ Ask a Question… between Report a Problem…
  and Keyboard Shortcuts…, Tools ▸ Use the VS Code Keymap, API Studio's
  Environments… button, Project Studio in front after a folder is opened.
  **Not pressed:** Ask a Question… (it opens a browser).
- **Not seen:** F5 in any of its four states, the import report dialog,
  the joined TypeScript and ESLint notice, the trust notice that names a
  language (the fixture had git and no TypeScript of its own, and the
  notice read "Git is waiting for a trusted workspace"), Run Focused Test
  by its chord. A background walk cannot press F5, drive a file chooser
  or select a row of the Notifications window. Unit tests and the
  packaged keymap gates hold each.
- Debug ▸ Continue has probably lost its F5 label in the default keymap,
  since F5 now belongs to start-or-continue. Not looked at.
- The user guide's debugging section still gives ⇧⌘F5 as the way to
  start a debug run. True, and no longer the short answer; the quickstart
  and the VS Code page name F5. Fifteen guides to change, not changed.
- The Intel Mac sentence was run through the launcher with a stand-in
  for `file` and `uname`. **No Intel Mac was used.**

**The front door.**
- The README's first picture is an idle rack over a Grunt and jQuery
  demo, and its editor picture is nine lines of jQuery. Both are the
  forge's staged scene, which the guide uses in fifteen languages, so a
  better scene is one forge run per language.
- `docs/faq.md` and `SECURITY.md` are English only.
- The README still carries its feature list three times.
- The website's studio grid and "Read on" list are English in every
  language.
- The memory and start-time figures in the questions page were taken
  while the machine was running a build. They are stated as a range and
  the page says so. **Not remeasured idle.**
- The table of unprompted network requests was read from the source. **No
  traffic capture was taken.**

**Installing.**
- No Intel Mac build and no Linux arm64 build. Both are pointed at the
  portable zip, which is **not tested** on either.
- No winget, Scoop, Flathub or AUR package. The first two wait on a
  signed Windows installer (ledger 86b).
- The Windows installer's mode dialog (all users or just me) was not
  walked; the install audit inferred that it defaults to all users, which
  needs an administrator.
- A reinstall inherits the old trust grants: they live in Java's per-user
  preferences, which no uninstaller removes. Said in `INSTALL.md`; not
  changed.

**API Studio, against what a Postman collection can hold.** (Secret
variables came in 3.17.0, forms and Run Collection in 3.19.0, cookies and
kept values in 3.20.0, a whole file as a body in 3.21.0, OAuth 2 in
3.22.0: ledgers 152 to 154.) The Insomnia,
HAR, `.http` and curl importers still cut request names at 48
characters. The fixtures are hand-written; **no real Postman export was
imported.**

**Listening.**
- Private vulnerability reporting is switched off on the repository, so
  `SECURITY.md` names it and a fallback. Switching it on is the owner's.
- Visitors and referrers are archived only if the owner stores
  `FUNNEL_TOKEN`.
- The repository's wiki is enabled and empty.

## Open — added by 3.13.4 (2026-12-20)

### 146. What the second live database run measured and left

3.13.4 closed ledger 145 against PostgreSQL 16.16, MariaDB 11.8.10,
MySQL 8.4.13 and MongoDB 8.0.40. These are what it measured and did not
fix, and what it did not run.

**A `sql_mode` that changes between the grid and Apply.** The gate
reads `@@SESSION.sql_mode` when it arms an edit, and Apply runs later.
A statement written for `NO_BACKSLASH_ESCAPES` holds no backslash in
any literal and is right in both modes. A statement written for the
default mode and run after the session lost that mode (a `SET` in the
console, a reconnect onto a server default) stores the backslash twice:
one row, nothing else run. `MySqlFamilyLive.aModeThatChangedBeforeApply`
measures both crossings on both servers. Apply reloads the grid, so the
doubled value shows at once. To close it, write the mode-proof form
always, at the cost of the statement Apply shows being harder to read
for every Windows path, or read the mode again inside Apply.

**Apply does not refuse a statement that changed more than one row.**
It treats an update count of 0 as a failure and any other count as
success. Each wrong-table edit 3.13.4 fixed rewrote two rows and Apply
called it done. "Exactly one row or roll back" would have turned every
one of them into a refusal, and would catch the next cause nobody has
thought of. Not built: it needs a transaction around Apply, and a
Services connection's transaction state belongs to the whole IDE. That
wants a design, not a patch.

**The extra questions an edit now costs.** Arming an edit on MySQL or
MariaDB asks the server two more things than before (`SHOW CREATE
TABLE` for the table, `@@SESSION.sql_mode` for the session), and pgJDBC
answers "which table" with a catalog query of its own per result. The
PostgreSQL one is asked only for a single-table SELECT. None is timed
against a slow link.

**Not seen on screen: RUN, a grid edit, the Apply preview.** The walk
of the assembled app (MariaDB 11.8 and PostgreSQL 16, a throwaway
profile, no keychain) connected, showed tables before views, opened
`a_b` with its own two columns beside an `a1b`, and typed into the
console. It could not press RUN. RUN is enabled by a connection selected
in the tree, and from a background session a tree row can be expanded
but not selected: an accessibility press opens the row, a keystroke is
not delivered, and a Quick Search result cannot be activated. So the
*(temporary table)* label, the read-only reasons in the status line and
the statement in the Apply preview were not photographed. The gate, the
statement and the stored value are held by the live tests through the
same calls the window makes. The window's wiring of them is held by the
compiler alone: the form of `EditGate.decide` without the backslash mode
is package-private, so the window cannot call it.

**Not run.** The Services *window* driven by hand against a PostgreSQL:
the backend under it was run through the platform's Database Explorer
API (`PostgresLiveTest.aServicesConnectionBehavesTheSame`), the window
was not. Oracle's own Connector/J registered in Services against a
MySQL: it may report a table's alias as its name, which the gate would
now refuse as "the server did not say which table", a safe answer and
an unmeasured one. MySQL 9, MariaDB 12, PostgreSQL 17 and 18. A
PostgreSQL foreign table that takes writes (`postgres_fdw`) with a key
declared on it: the one in the test is `file_fdw`.

## Closed by 3.13.4 (2026-12-20)

### 145. What the live database run measured and left

**MySQL and MariaDB under `NO_BACKSLASH_ESCAPES` stored an edited
backslash twice.** Closed the way the entry preferred: the gate reads
the session's mode when it arms an edit (`DbBackend.backslashEscapes`),
and `UpdateBuilder` writes a value with a backslash as
`CONCAT('C:', CHAR(92 USING utf8mb4))` when the mode is not the default
one. The default mode's statement is unchanged. What is left is the
mode changing before Apply (ledger 146).

**A MariaDB temporary table is in the tree.** `LOCAL TEMPORARY` is in
`JdbcCore.SHOWN_TYPES`, and a table that is temporary in the session is
read with `SHOW COLUMNS`. The rule held: what the tree lists opens.
MySQL 8.4 lists a temporary table nowhere, so the tree cannot show one;
a query on it gets its columns and its key the same way.

**The "not run" list was run**, and it was the larger half of the work.
Oracle's MySQL 8.4 passes every live test MariaDB passes. MongoDB 8.0
passes the two live tests. A PostgreSQL temporary table takes an edit;
a foreign table is read-only for want of a key. Running an edit on a
temporary table is what showed that the gate chose the table by NAME:
with the name in two schemas, two databases, an attached database, or
under a temporary table, the edit was armed with another table's key
or written to another table. Fixed in 3.13.4 by reading the table from
the result's own metadata (`TableOrigin`, `EditGate.target`). The same
run measured that a table name handed to `getColumns` is a LIKE
pattern (`a_b` was described with `a1b`'s columns), fixed by
`JdbcCore.literalPattern`. The Services window stays not run by hand
(ledger 146).

## Closed by 3.13.3 (2026-12-19)

### 144. What the driver bump did not measure

All three were measured against servers in throwaway containers.

**Which PostgreSQL relations the tree leaves out.** As suspected, and
one more: a partitioned parent, a materialized view, a foreign table,
and a temporary table made in the console. Each is one word in
`JdbcCore.SHOWN_TYPES` now, the tree lists tables before views, and
`TableInfo.isView` makes every kind of view read-only as a view.

**The two live MongoDB tests on driver 5.17.0.** Both pass, against
MongoDB 7.0.50.

**In-grid edits against a PostgreSQL with `standard_conforming_strings`
off.** Worse than the entry guessed. A trailing backslash was a syntax
error; a backslash and a quote closed the literal, dropped the WHERE,
rewrote every row and ran a trailing statement. `UpdateBuilder` writes a
PostgreSQL value that holds a backslash as an `E''` string.
`PostgresLiveTest` holds both settings.

## Open — added by 3.13.0 (the refresh, 2026-11-13)

### 143. What the refresh measured and left

The sprint's rule was *moved only where proven*. These are the things it
measured, could not prove or chose not to move, each with the fact that
would change the answer.

**Pins with a trigger.**

- **KVASIR on Gemini is not moved.** `gemini-2.5-flash` (FAST) is listed
  by Google as deprecated; its requests are rerouted to
  `gemini-3.5-flash-lite` on **2026-12-01**, so it keeps answering.
  `gemini-3.1-pro-preview` (DEEP) is a preview with no date. Google's
  page recommends `gemini-4-hydrogen` for new work and calls
  `gemini-4-carbon` its strongest reasoner, with `gemini-4-argon` between
  them; all three are in the account's model list. None could be asked a
  question: every Gemini request, the two shipped ids included, answered
  `RESOURCE_EXHAUSTED` (prepaid credits spent). The move is a two-line
  change in `KvasirProvider` plus two entries in its retired lists, and
  what it needs first is one answer from each new id through the
  product's own body (`maxOutputTokens` 4096; Argon and Carbon cap output
  at 32,768 and think before they answer). `kvasir.model.google.fast` and
  `.deep` pin an id today.
- **Qwik's learning space rides Vite 7.** `@builder.io/qwik` 1.20.4
  declares `vite >=5 <8`; `@qwik.dev/core` accepts Vite 8 and has only
  release candidates. `ViteSpacePinParityTest` carries the exemption and
  fails once it exempts nothing.
- **Prisma's space is held at ~7.9.1.** Studio in 7.10.0 and 7.10.1
  refuses a `file:` SQLite URL (it splits the URL on `://`), and Studio
  is the space's RUN. Prisma 8 is a release candidate.
- **Python in the generators stays 3.14** (the reason is at the pin).

**Node floors a learner can fall under.** Astro 7 requires Node 22.23.4
or newer, SvelteKit 3.2 requires 22.17, Vite 8 requires 22.12; each
tutorial names its floor. The Linux install hint for the Node spaces is
still `apt-get install nodejs npm`, which on many distributions installs
less. Ubuntu 22.04's `python3` (3.10) can no longer install the Django
pin. The install hints were not rewritten in this release.

**Seen while proving the spaces, not fixed.**

- ~~The Gleam space's tutorial calls the test lane "already wired" and the
  space ships no test: `gleam test` exits 1.~~ Closed by 3.13.1: the space
  ships `test/hello_test.gleam` and gleeunit; `1 passed, no failures` on
  gleam 1.19.2.
- `scarb cairo-test` is deprecated in favour of `snforge`, which was not
  on the machine; the Cairo space passes with a warning.
- The Preact blurb says "3 kB" in fifteen languages; Preact 11's size was
  not measured.
- ~~`npx playwright install chromium` downloads 595 MB on a learner's
  first run of the Playwright space. The tutorial does not say so.~~
  Closed by 3.13.1: it says so, and the install line stopped fetching
  Firefox and WebKit, which the space's tests never used. SPECTER's
  BROWSERS button still installs every browser, and the tutorial says
  that too.
- NIMBUS DIAG on a Nuxt 4 project with no type checker exits 1 with
  Nuxt's own instruction. It speaks; it could speak in our words.

**Dockerize, after the nine.** ~~`deno cache main.ts` and
`CMD ["deno", "task", "start"]` still assume their entry. A Rust crate
with only a `[lib]` gets a recipe that cannot start. Yarn Berry gets no
production-only install.~~ Those three closed by 3.13.1, and measuring
the third found a fourth that was worse: a Yarn Plug'n'Play project,
which is Yarn 2+'s default, got an image that could not start at all
(`MODULE_NOT_FOUND`; fixed, and in the runner proof). What 3.13.1 left:

- Yarn 2 and 3 still carry devDependencies (`workspaces focus` is a
  plugin there, measured on 3.8.7 and 2.4.3).
- A `.yarnrc.yml` with no `packageManager` pin and no `yarnPath` gets
  whatever yarn corepack defaults to, which is 1.x: the berry flags in
  its file are then wrong. Not built.
- A zero-install project (a committed `.yarn/cache`) has that cache kept
  out of the image by the new `.dockerignore` lines and fetches again.
  Not built.
- `nodeLinker` set through `YARN_NODE_LINKER` in the environment rather
  than in `.yarnrc.yml` reads as Plug'n'Play.
- A Deno start that falls back to the entry file is given
  `--allow-net --allow-env --allow-read`; a program that writes will be
  refused by Deno, in Deno's words.

An existing `compose.yaml` that Dockerize did
not write is protected only by the overwrite question (it cannot be told
from our own). Bun's frozen-lockfile path and the dockerized LEMP stack
under `compose.nmox.yaml` are unit-tested and not in the runner proof.
The corepack lines for pnpm and yarn were proven on a runner, on
`node:26-alpine`.

**~~Two gates read Arabic overlays as Latin-1.~~ Closed the same day.**
124 of the 2,159 overlay files under `nbm-branding` were raw UTF-8 (102
of them Arabic), and a dozen gates read overlays with
`Properties.load(InputStream)`, which is ISO-8859-1: they judged those
files as mojibake and their laws held on them by accident. The platform
reads raw UTF-8 correctly (walked in Spanish), so nothing was wrong on
screen. Every overlay is escaped ASCII now, and
`BundleEncodingGateTest.overlaysAreEscapedAscii` holds it, counted in
bytes: a first count by a regex over code points found six files and
missed every Arabic one.

**TypeScript 7's folds.** With TypeScript 7's own server running, the
platform's client folds a single-line destructuring (`const {...} =
require(…)`) and a call's argument list, and draws both as `{...}`.
Seen in the 3.13.0 walk; they are the server's ranges, not
`JsFoldManager`'s.

**Not walked.** The Classic Kit's MooTools box greyed under npm
delivery, and the HUD's zoom, pan and Fit: a dialog opened from the menu
bar of the background test copy took no accessibility presses, and no
background tool delivers a wheel or a drag to the canvas. Both are held
by unit tests. The Welcome's columns are each as wide as their own rows
now; a window narrower than their sum still cuts the last column, since
the launchpad does not scroll.

## Open — added by the review of 3.9.0's DB Studio (2026-11-13)

### 142. What the hostile read of DB Studio's connection URL found and left

Fixed in the review (tests `LoopbackRuleTest`, `HostileSpecUrlTest`,
`HumanizeScopeTest`, `NotificationDetailIsPlainTest`): a host NAMED
`127.0.0.1.evil.example` counted as the loopback; a database or host
holding `?` or `/` carried driver options past the stated modes; a SQLite
path could switch extension loading on; the TLS sentences answered ordinary
query errors; the failure balloon was a markup sink. Left, each for a
reason:

- ~~**MongoDB and CouchDB build their addresses the same way and were not
  probed.**~~ **Probed and closed by 3.13.1** (`HostileDocumentHostTest`):
  the hypothesis held on both. A MongoDB host of
  `h/?proxyHost=elsewhere&x=` set a SOCKS proxy and dropped both
  timeouts, `h/admin?authMechanism=PLAIN&x=` put the password on the
  wire, and a CouchDB host of `h@elsewhere` sent the Basic credentials to
  `elsewhere`. One host rule holds every server engine now, with `@` in
  it. What this entry said before: `MongoBackend.connectionString` concatenates the host into
  `mongodb://host:port/?…` and `CouchBackend.baseUrl` into
  `http(s)://host:port`. A host holding `/?tls=false&x=` or `user@elsewhere`
  is the same class as the JDBC one. Not measured against the MongoDB
  driver's own parser, so not changed: a hypothesis, to be probed the way
  `HostileSpecUrlTest` probes the JDBC drivers.
- **A Services-window connection gets none of these protections.** (Its
  refusals no longer name a box it does not have: 3.13.1 gives them the
  driver's own words, `ServicesBackendTest`. The rest of this item
  stands.) As written: The URL is the user's own and
  NetBeans opens the connection: no stated `sslMode`, no loopback rule, no
  local-infile refusal, no option check. `ServicesBackend.open` still runs
  the driver's failure through `JdbcCore.humanize`, so a MariaDB driver the
  user registered there, refused for TLS, is told to untick *Use TLS* —
  and a Services entry has no such box (Edit is disabled for it). Read from
  the code, not reproduced: it needs a registered MySQL-family driver that
  fails with those words. The user guide says the Services connections
  "run in the same console" and says nothing of what they do not get.
- **The third TLS rule is still loose where it applies, less so since
  3.13.1.** The named false positive is closed by measurement: a refused
  login arrives with SQLSTATE 28000 on mysql:8.4 and mariadb:11, and
  that state now passes through as the server's verdict
  (`HumanizeScopeTest.aRefusedLoginIsNotATlsRefusal`). mysql:8.4's own
  self-signed certificate under *Use TLS* answers *Cannot use
  authentication plugin caching_sha2_password with a Self signed
  certificates* (state 42000), which keeps the sentence. Still not
  produced: a hostname mismatch and an untrusted CA chain, which need a
  certificate signed for another name. As written: For a MySQL or
  MariaDB connect failure, any message holding "ssl" or "tls" beside
  "certificate", "hostname", "pkix" or "handshake" becomes the certificate
  sentence: *Access denied for user 'tls_certificate_bot'* would. The
  driver's words are kept after the sentence, so the cause is not hidden.
  Tightening it needs the real refusals of a live server with a bad
  certificate, which this review had no way to produce.
- **`"secure": 1` and `"secure": "yes"` read as off** (`SecureFlagReadTest`
  records it). For MySQL/MariaDB off is a cleartext connection. The dialog
  shows the box unticked, so it is visible; whether a present value this
  version cannot read should lean to TLS (a wrong "on" only refuses, and
  says so) is a decision, not a defect a test can name.
- **PostgreSQL states no TLS mode at all**, by the 3.9.0 decision (pgJDBC's
  `sslmode=prefer`, which an active attacker can downgrade). Unchanged and
  out of this review's scope; with the option check a spec can no longer
  set `sslmode` either, in either direction, short of the Services window.
- **A comma in the host is left alone** (`h1,h2`): both drivers read it as
  a list of hosts, the field shows it as typed, and it never counts as the
  loopback. pgJDBC will try the second host when the first is down.

## Open — added by 3.11.0, narrowed by 3.12.0

### 141. The Ops Hub: what it does not do yet

3.11.0 shipped Create → watch → connect → deploy → observe. 3.12.0 took
four items off this list (the camera David asked about on 2026-11-07,
the logs door with a shell beside it, rollback, Quick Search's reach)
and a hostile review of the first slice took sixteen defects out of it;
three walks of the new build took out a dozen more
(`docs/engineering/ops-hub.md` carries both tables). What is still
open, each with its door, none built:

- *Note, 2026-11-13:* a hostile review of 3.12.0's own additions (the
  doors, rollback, the camera, the search, the inspector column) fixed
  three defects — an unbounded read of the host's image list, a rollback
  offered on a container the deploy did not name, an arrow key that
  moved an untouched camera — and left three hypotheses unproven
  (`ops-hub.md`, "What the review of the second slice found"): the
  Terminal tab title's markup, a non-finite camera target, a host gone
  during the rollback confirm.
- **No live DigitalOcean create has been run.** `DigitalOceanOpsTest`
  proves the request body (tag, keys, cloud-init, monitoring), the
  paged listing, the 404-is-gone read and the destroy against
  documented shapes. The first live walk is one click in the Hub once
  David decides to spend the cents; expect the first real difference to
  be a shape the documentation did not show.
- **No real docker has been deployed to.** The deploy, the rollback and
  the service doors are proven against recording runners, the
  simulation, and — over real ssh and a real pty — a STUB docker on a
  throwaway sshd (3.12.0's walk; the stub prints docker's shapes and is
  not docker). A daemon was not running on the machine that walked.
- **Two providers, one of them never run.** `HetznerOps` is the second
  `OpsProvider` (found through Lookup, as predicted) and no Hetzner
  server was created or listed live: a server bills, a listing needs the
  owner's token. It is proven against a fake API in the shapes of
  Hetzner's published OpenAPI document, which is not the running API.
  The prediction "the dialog, the watch and the HUD need nothing new" was
  wrong in three places, each fixed with it: the ENGINE compared a
  status with DigitalOcean's word `new` (a provider now hands over a
  `HostRecord.Phase`), the price strings printed `$` whatever the
  currency (the sign is an argument, and Hetzner's price list says EUR),
  and the toolbar chip named DigitalOcean alone. Still open: the Hub's
  own **Token…** sets only DigitalOcean's token — Hetzner's is set in the
  Infra Designer's **Tokens…**, which the button's tooltip already names
  — and the "no provider is configured" sentence names only
  DigitalOcean; the listing shows a project's servers, and a Hetzner
  token belongs to ONE project, so an account's other projects are not
  on the Hub; a size's price is the server type plus the public IPv4 and
  leaves out traffic past the included amount and backups; Hetzner's
  firewalls, networks and placement groups are not asked for; and an
  arm server type is offered beside x86 ones with the image chosen by
  name (the document says a name is resolved; that it resolves to the
  type's architecture was not observed).
- **Service telemetry is a probe, not a stream.** Load, memory and disk
  come from one ssh round trip every 15 s; containers from `docker ps`.
  No `docker stats`, no traffic delta — so a pulse on a link means the
  host answered the HUB (a probe, a deploy step), never that users did.
- **A rollback leaves the folder behind.** It starts the earlier IMAGE;
  `/srv/nmox/<app>/src` stays the newer source until the next deploy,
  and nothing prunes old images. Both are said in the design document;
  neither is a button.
- ~~**No chord.**~~ Closed in 3.13.0: `⌥⌘U`. Every `⌥⌘` digit was a
  window already, so the Hub took a letter, measured free in the
  assembled cluster's layers under every modifier spelling and in all six
  keymap profiles (S is VS Code's Save All; H and D belong to macOS).
  Not pressed in a walk: the background tools deliver no ⌥⌘ chord (the
  3.6.0 law); the Window menu's row and its accelerator were read.
- **Quick Search finds nothing until the Hub has been opened once in the
  session.** By design (a keystroke never makes the engine), and the
  Infra Designer's provider behaves the same; a saved host is therefore
  not findable on a fresh start.
- **The Infra Designer and the Hub do not know each other.** A designed
  wire should be a DECLARED edge on the Hub, and a droplet the Designer
  created should carry the Hub's tag; today each is right about its own
  half.
- **`.dockerignore` is applied to the upload only where it is certain.**
  3.12.0 applies it (`DockerIgnore`): names and paths anchored at the
  context root, `*` and `?` within a segment, `**` across segments. A
  file with ANY exception line (`!x`) is not applied at all, nor is one
  beside a `Dockerfile.dockerignore`, and a line with a character
  class, an escape or one of `+ ( ) | { } ^` is passed over; the log
  says so and the server's `docker build` applies the whole file as
  before. The class was reviewed against moby's reader from memory of
  its source, not against a running docker: the rules it keeps are the
  ones where being wrong leaves out LESS. The
  consequence is the old one for those projects: a whitelist-style
  ignore file (`*` then `!src`) uploads everything and can still meet
  the caps. Applying exceptions needs docker's own matcher, tested
  against docker, and no daemon ran on the machine that built this.
- **The deploy's LOG is English.** "refused: more than 20000 files",
  "skipped data/ (.dockerignore)", "12 files, 40 KB" are lines of a log
  beside docker's own English output, and stay so by the ledger-106
  rule (a parser's or a tool's own words belong in the log). What
  reaches the FEED as a reason is worded in the reader's language.
- **`/srv/nmox` is the only place an app lives.** A host whose ssh user
  cannot write there refuses the upload — now in the host's own words
  ("mkdir: … Permission denied") — and there is no field to say
  somewhere else.
- **Opening the Terminal container opens the platform's own local shell
  tab beside ours.** The container's own `componentOpened` does that;
  the Hub's tab is the second one. Ours is brought forward (walked: it
  had opened BEHIND that tab), by selecting it again when its process
  starts and once more 1.2 s later — a timer where an event belongs,
  because the platform's tab announces nothing when it selects itself.
- **A crowded fan can still put a service under a neighbour's caption.**
  Services stand beside their host three to a column, and the layout
  holds two laws by test: no service on its OWN host's caption, however
  many, and no FIRST column on anybody's. A second column of a host in
  a crowded fan (five hosts with six services each) can reach under the
  host above it. The camera and the host view are the answer today.
- **The zoom and pan KEYS and Quick Search's row were not pressed in a
  walk.** The background tools deliver neither a typed `0`/`+`/`-` nor a
  Shift+arrow to a Swing canvas, and they cannot drive the Quick Search
  popup (the 3.6.0 walk law). The wheel, Fit, the buttons and the
  dialogs were walked; the keys are held by tests that fire the
  canvas's own named actions, the search by tests of the provider and
  by the layer entry read out of the built jar.
- **The Hub's ssh obeys the user's own ssh configuration.** That is the
  design ("ssh does everything after"), and it has a consequence found
  in the walk: with `ControlMaster` in `~/.ssh/config`, a connection
  that reuses an existing master checks no host key, so the Hub's own
  `known_hosts` is not consulted or written for it. Nothing to fix
  without overriding the user's ssh; written down so a missing line
  there is not read as a defect.
- **The Simulation's own data is English.** Its region is "Simulated
  region 1", its account's key is "this machine (simulated)", its build
  output is scripted English. The Simulation's NAME is translated
  (3.12.0); what it pretends a provider said is not, as a real
  provider's region name would not be.
- **A `reaches` edge says more than it knows, from either end.** It is
  inferred from two services sharing a docker network, which makes each
  reachable from the other; the rows say "reaches" under one and
  "reached by" under the other, by whichever the engine listed first.
  The row's evidence word says "inferred", which is the honest half.
- **`created` is the only provider fact the inspector formats.** A
  provider's other facts (a size slug, a region's name) are shown as the
  provider wrote them, which is right; a new provider that reports
  another instant will show it raw until it is added to
  `InspectorPanel.factValue`.
- **A forgotten manual host keeps its known_hosts line.** Keys are pruned
  when a provider's host is destroyed or stops being listed; a host
  added by hand and forgotten keeps its line. Harmless (a changed key is
  still refused), but the file grows.
- **Two of the review's lesser finds were left**: the window's
  first-ever token and PATH questions are asked on a worker, but nothing
  GATES a new caller from asking on the event thread; and the inspector's
  facts and edges are still rebuilt on every probe (labels, so no focus
  is lost — only the action row had to be stable).

## Open — added by 3.10.0

### 139. What TypeScript 7's own server leaves undone

(3.18.0 puts that compiler in the installers: ledger 151.)

3.10.0 starts TypeScript 7's language server (`tsc --lsp`) where 2.85.0
offered a downgrade. Measured on 7.0.2 and walked in the assembled app
(errors on open, after an edit, after a file changed on disk; the
trusted and the untrusted leg; no process left behind). What it does
not do, each measured or read, none built:

- **Angular on TypeScript 7 has no template intelligence.** ngserver
  loads `tsserverlibrary.js`, which TypeScript 6.0.3 ships and 7 does
  not. Angular 22 itself requires TypeScript `>=6.0 <6.1`, so a correct
  Angular 22 workspace is not on 7 and is unaffected; a workspace forced
  to 7 gets TypeScript's errors from the native server and nothing in
  templates. Upstream's to change. Trigger: `@angular/language-server`
  naming TypeScript 7 in its peer range.
- **A Vue project that declares TypeScript 7 gets the notice again each
  session.** Vue's server (the pinned 2.x line) needs a tsdk with
  tsserver in it. The door no longer installs a TypeScript over the
  declared one, so there is nothing for it to do but say so. Same
  trigger, `@vue/language-server`.
  Re-measured 2026-11-13 from the published tarballs. 3.3.14 (the
  current `latest`) still sends `tsserver/request` and waits for
  `tsserver/response` (`lib/server.js`), so the reason for the `@2` pin
  holds and the pin stays. 4.0.0-alpha.3 has neither: its README states
  a contract for editors other than VS Code, on TypeScript 7 only. The
  client starts `tsc --lsp --stdio` with `initializationOptions:
  { runExternalCode: true }` and answers one request,
  `vue/typescriptApiConnection`, by forwarding
  `custom/initializeAPISession` to that server and returning its pipe.
  Read from the README, not run against the server: it looks buildable
  beside `TsNative`, with one thing to settle first. `runExternalCode`
  makes the compiler load the `contentMappers` a project's tsconfig
  names, which is the project's code, so by the 3.5.6 law that server
  would wait for Workspace Trust however the compiler was found.
  Trigger, sharpened: `@vue/language-server` 4.0.0 under the `latest` tag.
- **The bridge that asks for problems is on for `tsc` only.** Any other
  server that reports only when asked would show nothing here, exactly
  as TypeScript 7 did. Only `tsc` was measured for it; the other launched servers have
  shown their problems through the client's own push for as long as
  they have shipped, which is evidence and not a measurement. Turning the bridge on for a
  server is one argument at its launch; it should be measured per
  server first, since a server that pushes AND answers pulls would be
  painted twice.
- **A `tsconfig.json`'s own problems arrive under a lower-cased path**
  on a case-insensitive file system (the server pushes them itself, and
  spells the path its own way). They reach Action Items; whether the
  editor paints them on the open `tsconfig.json` was not walked.
- **Tools ▸ Language Servers counts TypeScript as installed only when
  typescript-language-server is.** A machine with TypeScript 7 alone
  has working TypeScript intelligence and a row that says missing. The
  Environment Doctor's `tsc` row says what serves which version.
- **Debug File was not driven in the walk** (the menu row was disabled
  for the background tools), so nothing here says how the debugger and
  the native server share a file. They share nothing by design: the
  debugger is js-debug.

*Addendum, 2026-11-13: the hostile review of 3.10.0.* `PullDiagnostics`
was fed hostile frames through its two streams and then driven, with its
real timer, against TypeScript 7.0.2. Five defects were fixed with a
failing test each (a storm of refresh requests, a pass per key with more
documents open than one pass asks about, a related document's spelling
and its ordering, a refusal logged where nobody reads, a question written
after shutdown). Found and deliberately left, none of them reachable with
7.0.2 as measured:

- **A related document that is NOT open, and differs only by case from
  one that is, is still filed under the open one.** Right on a file
  system that ignores case, which is why the fold exists, and wrong on
  one that does not. Telling the two apart is a question for the disk,
  on the client's reader thread. Measured: 7.0.2 sent no
  `relatedDocuments` at all, on open, on an edit that changed another
  file's errors, or under four hundred files written to the project.
- **A closed document comes back through a related report.** Closing
  publishes it empty; an open document's later answer that relates it
  publishes it again. That is what a client that pulls does elsewhere,
  and it is how a file nobody opened reaches Action Items, so it stays;
  it is not what "gone when the file closes" says.
- **An answer to one of the bridge's own questions over 16 MiB passes to
  the client unread**, as a response to a request the client never made.
- **`"error":null` beside a `result` drops the answer**, and a full
  report whose `items` is not an array publishes the document empty.
  Neither is what this server writes.
- **The client's frames are held whole, whatever their size.** The
  16 MiB bound is on what is parsed, not on what is held until the frame
  is complete; the client is the platform's own.
- **After the framing is lost on one stream, a frame the lane had
  already taken can be written between two pieces of a client frame.**
  One pass wide, and only on a stream that is already unreadable.
- **The lane is two threads for every server.** A server that stops
  reading its input holds one of them for as long as it does.
- **Seen, not ours:** on `exit` after `shutdown`, 7.0.2 logs
  `error handling method 'exit': EOF` as an error and ends with code 1.
  The line is an error by its own type, so the log filter passes it.
  What the platform's client does with it at shutdown was not walked.

### 140. The project templates: moved to the current lines on 2026-11-13, and what the move did not prove

**What the entry said (2026-11-06).** The Angular template pinned `~21.2`
with TypeScript `~5.9` while Angular was 22.2 on TypeScript 6, and the Vite
templates pinned `^6` while Vite was 8. Both ceilings had reasons written
at the pins: the editor needed tsserver, and Vite 7+ refused a Node below
22.12. The first reason went away in 3.10.0. The second depended on what
Node a newcomer has.

**What was measured (2026-11-13).** The Node lines in support and their
current patches: 22.23.5, 24.22.3, 26.13.1 (Node 20's newest release is
from March 2026). The registry, with the Node each package declares:

| Package | Latest | Declares |
| --- | --- | --- |
| vite | 8.3.8 | `^20.19.0 \|\| >=22.12.0` |
| vitest | 5.1.0 | `^22.12.0 \|\| ^24.0.0 \|\| >=26.0.0`, peers on vite `^6.4 \|\| ^7 \|\| ^8` |
| @vitejs/plugin-react | 6.3.0 | peers on vite `^8` |
| @vitejs/plugin-vue | 6.0.11 | peers on vite `^5` to `^8` |
| @sveltejs/vite-plugin-svelte | 7.3.1 | peers on vite `^8`, svelte `^5.46.4` |
| vite-plugin-solid | 2.11.16 | peers on vite `^3` to `^9` |
| @angular/core, cli, build | 22.2.6 / 22.2.7 | `^22.22.3 \|\| ^24.15.0 \|\| >=26.0.0`; build and compiler-cli peer on typescript `>=6.0 <6.1` |
| typescript | 7.0.2 (6.0.3 is the last 6) | `>=16.20.0` |
| eslint | 10.14.0 | `^20.19.0 \|\| ^22.13.0 \|\| >=24` (already the templates' pin) |
| jsdom | 31.0.1 (`ng new` 22.2 writes `^30.0.0`) | 30 and 31: `^22.22.2 \|\| ^24.15.0 \|\| >=26.0.0` |

Every floor in that table is met by the current patch of every supported
Node line, which is the test a starter has to pass: it must run on an
up-to-date Node, and a Node that was installed and never updated gets the
tool's own refusal, translated at the `CommandExecutor` pump and named in
the template's README.

**What moved.** Each template below was generated by the real generator
(`ProjectTemplates.generate`, the catalog's own files for the learning
space) into an empty directory and run with nothing else in it.

| Template | Was | Is | `npm install` / build / test on Node 22.23.5 (npm 10.9.9) | Same on Node 24.20.0 (npm 11.19.0) |
| --- | --- | --- | --- | --- |
| Vite + React | vite `^6`, vitest `^3`, plugin-react `^5` | vite `^8`, vitest `^5`, plugin-react `^6` | 0 / 0 / 0, `eslint .` 0 | 0 / 0 / 0 |
| Vite + Vue | vite `^6`, vitest `^3`, plugin-vue `^5.2` | vite `^8`, vitest `^5`, plugin-vue `^6` | 0 / 0 / 0, `eslint .` 0 | 0 / 0 / 0 |
| Vite + Solid | vite `^6`, vitest `^3` | vite `^8`, vitest `^5`, `test.environment: 'node'` | 0 / 0 / 0, `eslint .` 0 | 0 / 0 / 0 |
| Vite + Svelte | vite `^6`, vitest `^3`, vite-plugin-svelte `^5`, svelte `^5.0` | vite `^8`, vitest `^5`, vite-plugin-svelte `^7`, svelte `^5.46.4` | 0 / 0 / 0, `eslint .` 0 | 0 / 0 / 0 |
| TypeScript Library | typescript `^5.5.4`, vitest `^3` | typescript `^7`, vitest `^5`, `rootDir`, `vitest.config.ts` | 0 / 0 (`dist/index.js` and `.d.ts` present) / 0, `tsc --noEmit` 0, `prepublishOnly` 0 | 0 / 0 / 0 |
| Angular (standalone) | `~21.2`, typescript `~5.9` | `~22.2`, typescript `~6.0`, vitest `^5`, jsdom `^30`, `tsconfig.spec.json` | 0 / 0 / 0, `ng generate component widget` 0 and it wrote `widget.component.*` | 0 / 0 / 0 |
| Angular learning space | `~21.2`, typescript `~5.9` | `~22.2`, typescript `~6.0` | 0 / 0 (it has no test script) | 0 / 0 |

Installs on 22.23.5 printed no engine warning. What resolved: vite 8.3.8,
vitest 5.1.0, typescript 7.0.2 (library) and 6.0.3 (Angular), Angular
22.2.6 with CLI and build 22.2.7, svelte 5.57.3, vue 3.5.45, react 19.3.1,
solid-js 1.9.19. Express API and Vanilla Web needed no pin moved (their
majors are current); both were installed on the same Node as a control
(Express: install 0, `npm test` 0, `eslint .` 0; Vanilla: install 0,
`eslint .` 0).

**Three things the proof found that were not version numbers.**

- *Vite + Solid's `npm test` never ran.* `vite-plugin-solid` points Vitest
  at jsdom unless the config names an environment, the starter installs no
  jsdom, and the script exited 1 with `Cannot find package 'jsdom'` on the
  old pins as well as the new. The August proof was install and build. The
  config names `node` now, as the other three Vite templates run.
- *The Angular template's `npm test` never ran either.* `ng test` is the
  unit-test builder, which needs vitest, a DOM package and a spec tsconfig
  naming `vitest/globals`. The template shipped none of the three and the
  script exited 1 on `~21.2` too. It ships what `ng new` 22.2 writes.
- *TypeScript 6 and 7 refuse the library's old tsconfig.* An `outDir`
  without a `rootDir` is error TS5011 (`tsc` exit 2), and what it emitted
  went to `dist/src/`, not where `"main"` points. Vitest 4 and later also
  stopped skipping `dist/`, so a build followed by a test ran every test
  twice. Both are fixed in the template and held by a test.

**The Node floor, measured on a stale Node (22.9.0, this machine's default).**
Vite 8.3.8 prints *"You are using Node.js 22.9.0. Vite requires Node.js
version 20.19+ or 22.12+."* and then builds and tests with exit 0; the
August record says it failed outright there. Angular 22's CLI prints *"The Angular CLI
requires a minimum Node.js version of v22.22.3 or v24.15.0 or v26.0.0."*
and exits 3. Both lines still match `looksLikeNodeTooOld`.

**The language servers, headlessly, on the generated projects (Node 22.23.5).**
`tsc --lsp --stdio` from the library's own TypeScript 7.0.2 returned 1
problem for a planted type error when asked (and pushed none, the shape
3.10.0's bridge exists for). The catalog's own install
(`npm install --save-dev @angular/language-server @angular/language-service`)
in the Angular 22 project brought 22.2.6 of both, left the project's
`typescript` at `~6.0` (6.0.3), `ng build` still exited 0, and `ngserver`
pushed 1 diagnostic for a misspelled member in `app.component.html`.

**Held by.** `ProjectTemplatesTest.viteTemplatesObeyTheCeilings`,
`angularObeysItsCeilings`, `viteSolidTestsRunWithoutADom`,
`tsLibraryBuildsWhereItsManifestPoints`, and `AngularSpacePinParityTest`
(which now compares the CLI, build and compiler-cli pins too). Nine
mutants, each killed by name: vite `^9`, vitest `^3`, the README floor
removed, TypeScript `^7` in the Angular template, jsdom removed, `rootDir`
removed, Solid's environment line removed, and the learning space's
`@angular/core` or `typescript` moved alone.

**Not done, and still open.**

- **One machine.** Every proof above ran on macOS arm64. CI runs the Java
  tests on three systems and installs nothing from npm, so Windows and
  Linux have not installed or built these templates.
- **Not walked in the IDE.** The assembled app was not built or opened.
  The wizard creating each project, the first Run, the rack's devices on
  the new versions and the painted squiggle in an Angular template are
  unverified; the server half of the squiggle is the headless probe above.
- **The wizard still says "Angular 21".** The description is a translated
  string (`TemplateDesc_ANGULAR` in fourteen bundles, the English in the
  enum) and this change touched no user-visible string. `docs/tour.md` and
  `docs/demo-script.md` say "Angular 21" as well.
- **Run Focused Test does not work in an Angular 21 or 22 workspace.**
  Measured on the generated project: with vitest declared (as `ng new`
  now declares it) the action picks `npx vitest run -t <name> <spec>`,
  which exits 1 (`SyntaxError`, a raw Vitest cannot compile an Angular
  spec); the `ng` route it would otherwise take passes
  `--browsers=ChromeHeadless`, which the unit-test builder refuses without
  a Vitest browser provider (exit 1). What works is
  `ng test --watch=false --include=<spec>` (exit 0). The old template was
  no better off: its `npm test` exited 1 for want of vitest, and the
  action's `ng` route runs the same builder (that exact command was not
  run on the old pins). `RunFocusedTestActionTest` pins both old choices.
- **A stale Node gets an Angular language server four majors behind.** On Node
  22.9.0 with npm 11.21.2 the same catalog install wrote
  `@angular/language-server ^18.1.2` and `@angular/language-service
  ^19.2.25` into the project: npm picks the newest version whose `engines`
  accept the running Node, and says nothing. That server pushed no
  diagnostic in 12 seconds. True of the 21.2 line too (its server declares
  Node 22.12).
- **Left where they were.** PHP Web (phpunit is 13.4.7 and needs PHP 8.4.1;
  the template pins `^11` on PHP `>=8.2`; no composer on this machine to
  prove a move), Go, Rust, Python, Elixir and the two classic templates
  (floors and vendored files, not registry pins). The other learning
  spaces carried `vite ^5.4` and `svelte ^4.2` pins when this was
  written; they moved the same day, and `ViteSpacePinParityTest` holds
  them to the templates' majors (ledger 143 has what was left).

**The generators, the same day.** Node 26 is the Active LTS (26.13.1);
24.22.3 and 22.23.5 are in maintenance. Dockerize's base is
`node:26-alpine` and Export CI installs 26 (tags and action inputs
checked against the registries, nothing built). The templates above were
proven on 22 and 24; see the changelog for what ran on 26.

## Open — added by 3.8.2

### 138. On Windows, a launcher that cannot read its conf runs whatever Java it finds

**Seen once, then reproduced on purpose.** The installed-boot check of the
3.8.0 Windows installer ran twice on the same file. On runner image
win25 20261021 it booted on the bundled Java 25 in 13 s. On image 20261007
it printed *"Cannot run on older versions of Java than Java 21"* and sat
until the 180 s limit, with the bundled `jre\bin\java.exe` installed (the
install step checks for it).

**The mechanism, read from the platform's launcher source (RELEASE310) and
then measured.** The installed app finds its runtime through one line the
release workflow appends to `etc\nmoxstudio.conf`: `jdkhome="jre"`.
`NbLauncher` reads that file with `parseConfigFile(...)` and ignores its
result (`nb/ide.launcher/windows/nblauncher.cpp`), so a conf it cannot open
is the same as a conf with nothing in it. With no `jdkhome`,
`PlatformLauncher` asks `JvmLauncher` for any Java of version **1.8** or
newer: the registry, then `JAVA_HOME`, then `javac` on `PATH`.
`org.netbeans.Main` then reads the RUNNING JVM's version, and below 21 it
prints that sentence and shows a modal dialog, which is the "hang".

The `installed/launcher-trace` probe held the installed conf open with no
sharing while the app started, beside a control on the same image:

- control: booted on `NMOX Studio\jre\bin\server\jvm.dll`, clean;
- conf held: the exact 3.8.0 failure. The launcher's own trace: the
  registry lookups fail, `JAVA_HOME` is not set, `PATH` yields the runner's
  `Temurin-Hotspot_jdk\17.0.20-101`, the JVM is created with **"JVM
  options:" empty**, and the bootstrap refuses Java 17;
- conf held and `--jdkhome` to the bundled runtime on the command line:
  the right Java 25, still no JVM options, and the module system never
  turns on (the log stops after netbinox's install area).

So the conf carries two things the app cannot start without, the runtime
AND the options (`--add-opens`, memory, the native-access grant), and a
moment in which the file cannot be opened loses both, silently. What held
it on the 20261007 image is not known. On a user's machine the same
moment could come from a scanner, an indexer or a sync client at first
launch, and the user would see a dialog about an old Java we do not ship,
or, with no other Java at all, *"Cannot find Java 1.8 or higher"*.

**Why it is not fixed here.** The defect is in the platform's launcher,
which this product ships as built (`bin\nmoxstudio64.exe`,
`platform\lib\nbexec64.dll`). A shortcut passing `--jdkhome` was measured
above and is not enough; passing every option as well would give the
options a second home on the command line, beside the conf, for a failure
seen once in eleven runs.

**What would fix it.** Upstream: `NbLauncher` should retry a conf it cannot
open (a sharing violation is momentary) and refuse to start, saying so,
rather than continue without it. In this product, if that does not come:
a launcher of our own, which is ledger 118's native-launcher idea from the
Windows side.

**What 3.8.2 changed.** `scripts/boot-smoke-test.sh` passes the launcher's
`--trace` on Windows, prints the Java it chose on every boot and the trace
lines when a boot fails. The next time this happens on a runner, the run
says which Java it was, without a probe.

**Filed upstream** on 2026-10-23 as
[apache/netbeans#9743](https://github.com/apache/netbeans/issues/9743),
every claim checked against the launcher source and the probe logs first
(the draft had said the JVM started with no options at all; the trace
shows it kept the launcher's own `-Djava.class.path` and `-Dnetbeans.dirs`
and lost everything the conf carried). The two ways to close it are
unchanged: the launcher retries or refuses, or the product ships its own
(ledger 118).

## Open — added by 3.6.0 (the VS Code repository release)

### 136. The debugger's windows have two names in a translated build — narrowed after 3.12.0: the seven debugger windows done, the Output window measured and open

Found by the 3.6.0 translators, three of them independently. Since
v2.143.0 the Window ▸ Debugging rows are translated (`CTL_SessionsAction`
reads *Sitzungen*, *Sesiones*, *会话*), and the windows those rows open
keep the platform's English titles: `CTL_Sessions_view`,
`CTL_Breakpoints_view`, `CTL_Call_stack_view`, `CTL_Variables_view`,
`CTL_Watches_view`, `CTL_Threads_view`, `CTL_Sources_view` in
`org/netbeans/modules/debugger/ui/views/Bundle.properties` have no
overlay. A German reader presses *Sitzungen* and gets a tab titled
*Sessions*: the v2.118.0 defect, one window with two names, in fourteen
languages and seven windows. The Output window is the same shape
(`IOWindow` is overlaid for the menu row; the window's own title is not).

**Why it is not fixed in the release that found it.** The documents and
the bundles name these windows in English ON PURPOSE:
`WayfindingVocabularyTest` holds "Output", "Sessions", "Breakpoints" as
the names a translated build paints, and every guide and every hint in
fourteen languages says so. Overlaying the titles is seven keys times
fourteen languages; the sweep that must ride with it is every sentence
that names one of those windows, and the vocabulary the gate derives.
That is a unit of its own, not a rider on a feature release.

**The fix, when it is taken:** overlay the `views` bundle with each
language's own menu-row word (no mnemonic), move those windows out of the
gate's untranslated list in the same commit, and let the gate name every
sentence that still says the English word.

**Taken for the seven debugger windows (after 3.12.0).** Recon first:
`View.getName()` is `NbBundle.getMessage(View.class, displayNameResource)`
and the seven factory methods (`getSessionsView`, `getBreakpointsView`, …)
hand it exactly the seven `_view` keys, read from the RELEASE310 class. The
overlay is fourteen files beside the menu rows' own
(`branding/…/org-netbeans-spi-debugger-ui.jar/org/netbeans/modules/debugger/ui/views/Bundle_<lang>.properties`),
and no value in them is a translation of its own: each is that language's
`CTL_…Action` value with the mnemonic removed (`&Sitzungen` gives
*Sitzungen*, `会话(&N)` gives *会话*), written by a script from the rows.

Held three ways. The seven keys joined `main-window-chrome.txt`, so
`MainWindowChromeSpeaksTest` fails when a platform upgrade renames or
rewords one, or a language is missing. `WayfindingVocabularyTest` gained
the law itself, *a debugger window's tab carries the name its Window-menu
row carries, in every language*: it reads the platform's jar and each
language's overlay jar out of the assembled cluster, and the English half
(the row minus its mnemonic equals the tab) keeps the hand-kept pairing
honest. And the English name may no longer stand for the window: no
translated product string (same gate), and no translated document
(`DocsMenuDoorsTest`), may say `Sessions` where the build's tab reads
*Sitzungen*; a language whose word is the English one (French *Sessions*,
Spanish *Variables*) has nothing to tell apart.

**An eighth window, which this entry never listed.** Window ▸ Debugging
▸ Debugging is a row of the same submenu and opens a tab titled from
`CTL_Debugging_view`, one package down in `…/debugger/ui/views/debugging`
(`DebuggingViewComponent.getName()`, read from the class). It took the same
fix in a commit of its own, and the tab law holds it to its row. Its name
is not held in prose: "Debugging" is also the submenu, half of *Start
Debugging…* and a word VS Code's commands use.

**This entry was wrong about its own subject in two places**, which is
why the sweep was a fraction of what it feared. `WayfindingVocabularyTest`
never held "Sessions" or "Breakpoints": its untranslated list is `Output`,
`IDE Tools` and `Services`, so there was nothing to move out of it. And no
hint in any bundle names a debugger window: measured on the assembled
cluster, no English product string does, in any module. The sentences were
thirteen, one in each `docs/coming-from-vscode.<lang>.md` but the French
("listed in the Sessions window"), and the new document law named every
one of them on its first run.

Proven on a clean build: every gate of the application module, read
against the freshly assembled cluster (`Tests run: 535, Failures: 0,
Errors: 0`). Four mutants, each killed by name in one run: the German
`CTL_Sessions_view` put back to `Sessions` (the tab law: *the tab reads
"Sessions" and the row that opens it "Sitzungen"*); the Ukrainian overlay
of the eighth window deleted (the tab law, and
`MainWindowChromeSpeaksTest`: *paints "Debugging" in English*); the Russian
guide put back to `в окне Sessions` (the document law); and `Breakpoints`
written into a Russian product string (*says "Breakpoints" where this
build's window reads "Точки останова"*). NOT walked: a branding overlay applies
only inside the assembled app, so the picture is owed. Window ▸ Debugging
▸ Sessions in a German build (*Fenster ▸ Debugging ▸ Sitzungen*) must open
a tab titled *Sitzungen*.

**Left open, each measured.**

- *The Output window.* Its row is overlaid (`IOWindow`, German *Ausgabe*)
  and its tab, `LBL_IO_WINDOW` in `org/netbeans/core/io/ui`, is not (the
  key was found by value and has not been confirmed from the class). The
  sweep that must ride with it is 298 sentences in fourteen languages: 142
  bundle values (twelve keys; ten per language, twelve in Filipino) and 156
  lines of documents (ten to twelve per language). The three largest homes
  are `docs/coming-from-vscode.<lang>.md` (70),
  `docs/tutorials/show-it-to-a-room.<lang>.md` (56) and the bundles of
  `tools/…/vscode` (42). `Output` leaves `ENGLISH_BY_CONSTRUCTION` in the
  same commit as its overlay, and that gate then names the bundle half.
- *The hover text of the seven tabs* (`CTL_Sessions_view_tooltip`, "Sessions
  View", and six siblings; `View.getToolTipText()`). No row carries a word
  for it, so overlaying it would be a new translation, not a copied one.

### 137. A narrow-pane hint is budgeted in characters, and a character is not a width

The Hebrew walk on Windows and Linux (3.5.13's code, the Platform walk
workflow with `--locale he`) showed Contract Studio's empty-tree hint
cut at the pane's edge, and on Linux DB Studio's hint the same, each
with a horizontal scrollbar under it. Both values are inside their
budgets (`NarrowPaneHintBudgetTest`: 48 characters against 68). The
budget was measured in the macOS font; the Windows and Linux fonts set
Hebrew wider. English fits on all three.

Not fixed: the honest fix measures pixels against the fonts each OS
ships, which the gate cannot do on one machine, or stops putting a
sentence in a tree row. Recorded with ledger 129's reading: *what a
runner shows that a gate on one machine cannot.*

### 127, addendum (3.6.0): the mirrored panes, seen on Windows and Linux

3.5.13's opt-in mirror was walked in Hebrew on both runners
(`walk/he-splits`, the Platform walk workflow with `NMOX_WALK_ARGS:
--locale he`): DB Studio's connection tree, API Studio's collections and
Contract Studio's tree stand on the right at their authored widths, on
Windows and on Linux, with zero SEVERE lines in either log. The branch
and its worktree are deleted; the recipe is this paragraph.

## Open — added by 3.5.0 (the Windows and Linux release)

### 127. ~~Should a horizontal split mirror for a right-to-left reader?~~ — DECIDED by 3.5.12: yes; CORRECTED by 3.5.13: the product's own panes only

The runtime the product bundles (JDK 25.0.4) answers yes on its own:
`JSplitPane.setComponentOrientation` exchanges the two children when the
direction becomes right-to-left. It does so for vertical splits as well,
which puts DB Studio's results above its console; it leaves
`getLeftComponent()` answering null for a component that is in the pane; and
a switch back to a left-to-right language does not undo it. 3.5.0 takes
split panes out of that code's hands (`SplitShapes`): every pane keeps the
children and the divider its author gave it, in every language, which is
also what the Hebrew and Arabic pictures in the documentation show.

**Sharper since 3.5.3.** Everything else in a window now mirrors: toolbars
hug the reader's edge, and a sidebar placed by a border layout (the Infra
Designer's palette, the Browser's navigation) changes sides. A sidebar
placed by a split pane does not, so in Hebrew the Infra Designer's palette
is on the right and DB Studio's connection tree is still on the left.

**Open, as a design question:** in a mirrored window the connection tree
arguably belongs on the right. Doing that deliberately means exchanging the
children of HORIZONTAL splits only, mirroring the divider
(`width - location - dividerSize`), flipping the resize weight, undoing all
three on a live switch back, and repainting the Hebrew and Arabic pictures.
None of it is hard; it should be decided by a right-to-left reader looking
at both layouts, not by a patch release of the runtime.

**Both layouts, to look at (3.5.11).** The Hebrew build, photographed twice
by `scripts/platform-walk.sh` in a throwaway home: as shipped in 3.5.11,
and with an experimental patch applied (`SplitShapes.restore` exchanging a
horizontal split's two sides, mirroring the divider and flipping the
resize weight). That patch became the product in 3.5.12, below.

DB Studio. As shipped until 3.5.11, the connection tree is left of the console:

![DB Studio in Hebrew as shipped: the connection tree on the left of the console](../images/engineering/split-rtl-db-studio-shipped.png)

Mirrored, it is on the right, where a right-to-left line begins:

![DB Studio in Hebrew with horizontal splits mirrored: the connection tree on the right](../images/engineering/split-rtl-db-studio-mirrored.png)

API Studio, as shipped until 3.5.11 and mirrored (the collections list changes sides):

![API Studio in Hebrew as shipped: collections on the left of the request](../images/engineering/split-rtl-api-studio-shipped.png)

![API Studio in Hebrew with horizontal splits mirrored: collections on the right](../images/engineering/split-rtl-api-studio-mirrored.png)

What the pictures also show, and a reader should weigh: the platform's own
docking (Project Studio, the Workbench and NPM Explorer on the left edge)
stays on the left in both, because the window system places its modes
itself. Mirroring the studios' splits puts their sidebars on the far right
while the platform's sits on the far left. Mirroring that too is a
different and larger piece of work (the window system's layout, not a
split pane).

**Decided, 3.5.12: mirrored.** Two readers were asked independently, one
of Hebrew and one of Arabic, each shown the four pictures with no hint of
a preferred answer. Both preferred the mirrored layout for both studios,
and for the same reasons: the tabs, toolbars and labels already start at
the right edge, so the list a person starts from belongs there; and as
shipped, the platform's file tree and the studio's own list stood side by
side on the left "as one crowded sidebar, with the work squeezed to the
right". Both would like the platform's docking mirrored too, both knew it
could not be, and both called the mirrored studio the lesser evil beside
an unmirrored dock. Both said they would notice within a minute and
mention it in a review, and neither would leave over it.

So `SplitShapes.restore` now exchanges a horizontal split's sides for a
right-to-left orientation, mirrors its divider (from the other edge, the
author's width kept) and flips its resize weight, and undoes all three on
a sweep back to a left-to-right language; a pane oriented before it has a
width takes its mirrored divider when it is first sized. Vertical splits
are never touched. Walked in Hebrew and Arabic (DB Studio, API Studio,
Contract Studio, Block Studio's three panes in reading order) and the
documentation's pictures in both languages repainted. The experiment's
patch is gone; the pictures above stay as the record of what was chosen
between. What is still not mirrored is the window system's own docking,
the explorer modes on the window's left edge: a different and larger
piece of work, and a separate question.

**Corrected, 3.5.13: 3.5.12 mirrored too much, and broke the platform's
own panes in Hebrew and Arabic.** The decision above was about the
studios; the code exchanged every horizontal `JSplitPane` in the JVM. The
platform addresses a side by its slot, and a hostile review of 3.5.12,
hours after it shipped, replayed the platform's own calls against the
shipped class: Find in Projects switches its preview off with
`setRightComponent(null)`, which removed the results tree and kept the
preview; the refactoring preview replaced the list of usages on every
selection; the diff view draws its connectors from the two editors by
identity, so base stood right of a divider that still drew it on the left;
and a divider the platform saves and applies again (search results,
refactoring, the git repository browser) flipped sides on each use and
carried the flipped number into the next left-to-right session. None of
it was reachable in the walks 3.5.12 took, which opened the studios and
no platform dialog.

Mirroring is a MARK now (`TextDirection.sidesFollowReader`), on the
fourteen horizontal panes the product builds, and
`SplitSidesDecidedGateTest` reads every `new JSplitPane(` in the product's
sources so that each is marked, vertical, or says why it stays. An
unmarked pane is put back as it was built, as in 3.5.0 to 3.5.11. The same
review found the mirror itself fragile: the divider was computed once, at
whatever width the pane had, and came out hundreds of pixels wrong for a
pane mirrored before its final size (a tab never shown, a window still
opening); a sweep back before the first resize left a listener that
mirrored a left-to-right pane; and the leading side's share of new space
was lost whenever the split-pane UI fell back to absolute locations. A
mirrored pane now has one controller that holds the leading side's WIDTH
and derives the divider from it on every resize, tells a drag from the
UI's own arithmetic, and is removed on the way back. Not fixed, and small:
a pane mirrored before it has any width is laid out once with its author's
divider read from the left, until its first resize (a nested pane whose
divider nobody set can take a squeezed width from that one pass).

*A decision about the studios was implemented as a rule about a class, and
the class has other owners. The walk proved the panes it opened.*

### 128. ~~AltGr and the Ctrl+Alt chords, on a keyboard nobody here has~~ — CLOSED by 3.5.1, by measurement

Most window chords are Ctrl+Alt+digit on Windows and Linux. On German,
French, Polish and other layouts AltGr+digit types `{ [ ] }` and friends,
and Windows presents AltGr as Left Ctrl + Right Alt. 3.5.0 recorded the
worry and a reading of the code; 3.5.1 measured it.

`scripts/probes/AltGrProbe.java`, run by the **Keyboard probe** workflow on
a Windows runner (Windows Server 2025, Java 25.0.4): a text field binds an
action to Ctrl+Alt+7 the way a keymap does, and a robot presses the keys.
With the runner's US layout as the control, then with the German layout
loaded (confirmed by the probe: the field's input locale reads `de_DE` and
Shift+7 types `/`):

| Keys | Stroke Swing derives | Bound Ctrl+Alt+7 action | Typed |
| --- | --- | --- | --- |
| Ctrl+Alt+7 | `ctrl alt pressed 7` | ran once | `{` |
| AltGr+7 | `ctrl alt altGraph pressed 7` | did not run | `{` |

So AltGr carries its own modifier, the stroke is not the chord's, and a
German keyboard types its brace. The platform matches the same way
(`ShortcutAndMenuKeyEventProcessor.processShortcut` asks the keymap for
exactly `KeyStroke.getKeyStrokeForEvent`, read from its bytecode). On Linux
AltGr is a level-3 shift and never arrives as Ctrl+Alt at all.

**One thing the table shows that nobody asked:** on that layout the chord
itself, pressed with the real Ctrl and Alt keys, also produces a typed `{`,
because Windows composes the character from Ctrl+Alt whichever keys made it.
The probe's bare text field inserted it. The platform's processor has a
`skipNextTyped` flag for exactly this, so in the product the character
should be swallowed after the chord runs; that half is read, not measured.
If someone on such a keyboard sees a stray `{` after Ctrl+Alt+7, that is
where to look.

### 129. What the 3.5 walks saw and did not change

- **Linux without a Secret Service** — **decided, 3.5.12: left as it is.**
  The master-password dialog is the platform's honest answer on a desktop
  with no keyring service, it protects the tokens it guards, and it
  appears exactly when the product first touches the secret store, which
  for the Infra Designer is when it opens, because which clouds have a
  token is the first thing its toolbar says. Reading the tokens later
  instead would hide an indicator from every user to spare one desktop a
  dialog it would meet on its first deploy anyway. The original note
  follows.
- **Linux without a Secret Service.** On the runner the platform's keyring
  fell back to master-password encryption, and the first window that reads
  a secret raised the platform's Master Password dialog: the walk
  photographed it where the learning-space picker should have been, and the
  Infra Designer's token indicator stayed blank behind it, because its
  first read waits on that prompt. Nothing at boot asks the keyring; a
  first launch's three tabs do not meet the dialog, and opening the Infra
  Designer, connecting DB Studio or giving KVASIR a key does. A desktop
  with GNOME Keyring or KWallet does not take this path at all. Whether
  "choose a master password" is an acceptable answer to "open the Infra
  Designer" on a machine without either is a question for someone using
  one.
- ~~**Unresolved includes in vendored grammars.**~~ **Closed by 3.5.4.**
  This entry called them "a per-language reading of the upstream history,
  not a sweep". They were a sweep: a rule that is included and defined
  nowhere matches nothing, so a stub that matches nothing changes nothing
  but the warning. Thirty-two names in sixteen grammars
  (`scripts/stub-dangling-grammar-includes.py`, `DanglingIncludesGateTest`).
  The javadoc line was a different defect, the engine's (ledger 130).
- ~~**The Workbench's tooling subtitles are cut at 38 characters** whatever
  the panel's width.~~ **Closed by 3.5.2**: `core.util.FitLabel`, and the
  page now follows a narrow dock's width so that there is something to fit
  to. The same label cuts an empty section's hint.
- **What a staged walk leaves in the log** (3.5.4: 8 warning lines, down
  from 17, no SEVERE): the platform's `Invalid shortcut:
  …Actions/Help/master-help.xml` and two module deprecation notices; joni's
  `character class has ']' without escape` for three patterns, one in the
  platform's Markdown grammar and two in vendored ones, each of which means
  what it says; and three scenes a runner cannot stage, each saying so
  (KVASIR has no key, the Docker Panel no labelled container, Contract
  Studio no `forge`). 3.5.2 wrote "none ours to fix" under the seventeen.
  Nine were.
- **An annotation already painted keeps its pastel colour** in an editor
  that was open before `ProfileAnnotationColors` ran, until that editor is
  reopened. It runs when the main window shows, so this is a file restored
  from the last session and annotated within the first second. Nothing has
  shown it; the setters that would repaint also rewrite files (3.5.2).
- **What a runner cannot show:** a HiDPI screen, ClearType on a real panel,
  the fonts a user has installed, a tiling window manager, Wayland. The
  walks ran on the runners' stock fonts at 1920×1080.

### 130. The text engine is not the one the grammars were written for (3.5.4)

The grammars are VS Code's; the engine is TM4E 0.14.1 over joni 2.2.6, as
the platform ships it. 3.5.4 measured two differences over everything
registered and gated both. What is recorded here is what was not fixed.

- **TM4E's dependency walk is wrong upstream.** Filed on 2026-10-02 as
  [eclipse-tm4e/tm4e#1068](https://github.com/eclipse-tm4e/tm4e/issues/1068),
  with a four-grammar reproduction; the code on their `main` read the same
  that day. When a platform release carries the fix,
  `GrammarDependenciesLoadGateTest.theHoleInLookalikeRules` fails and says
  which loader rules can go.
  `ScopeDependencyProcessor$ExternalReferenceCollector.visitedRule` is a
  `HashSet<IRawRule>` and `RawRule` extends a `HashMap`, so rules are
  compared by content: a relative include (`#comments`, `$self`) in one
  grammar is skipped when another grammar walked in the same round has a
  rule that reads the same. `vscode-textmate` uses a `Set` of object
  identities. The fixture in `GrammarDependenciesLoadGateTest` is a
  five-file reproduction that could go into a report as it stands. The
  other hole, includes inside `captures`, is the upstream design in both
  engines.
- **The rewrites are bounded where the originals were not.** A function
  piped into behind five or more spaces is coloured as a name, not a call
  (Elixir); the same bound holds for PureScript's constructors, and
  Haskell's foreign names allow two characters behind a keyword and eight
  of indentation. `await` and `using` must be one character apart. Haxe's
  fallback return-type rule is off. A formatter writes none of the shapes
  that lose.
- **joni's notices.** Compiling every registered pattern logs 86 remarks
  that are not failures: an unescaped `]` or `-` in a character class, a
  nested repeat joni simplifies (`(?:\s+)?` in C++, 25 times), `\N` and
  `\R` in Less. A session logged one per compile, 1,088 lines for one C++
  file. **3.5.5** starts that logger at SEVERE (`EngineNotices`); the
  patterns are unchanged, and
  `-J-Dorg.eclipse.tm4e.core.internal.oniguruma.OnigRegExp.level=WARNING`
  brings the remarks back for someone bumping a grammar.
- **What is tokenized is one line per grammar and a sample of each.** 3.5.5
  runs 210 files (the learning catalogue's 187 and 23 written for the
  purpose) through all 76 grammars a file's extension can reach. A pattern
  joni accepts and matches differently from Oniguruma passes every gate
  here unless a sample shows it; the samples are small, and the embed-only
  grammars are compiled, not run.

### 131. A test of the real preferences store failed once (3.5.3)

`GeneralOptionsPanelControllerTest.updateLoadsStoredValue` failed once in a
full verify of the 3.5.3 branch: after `remove("updateCheck")` the toggle
read the stored `false` instead of the default. It passed alone three times
and on the rerun. The test writes `NbPreferences.root().node("nmox/ui")`,
whose flush is asynchronous. Not reproduced, not fixed; if it fails again
the controller needs a preferences seam and the test its own node.

### 132. ~~What hangs the installed app on a macOS runner is not known~~ — CLOSED by 3.5.5

**Closed.** The third and fourth hangs, on a Windows and a Linux runner an
hour after 3.5.4 gave the walk a leash and a thread dump, carried the
answer: a class-initialization
deadlock between the event thread (`JFXPanel.addNotify`, which begins with
`NodeHelper`) and the JavaFX thread (`FxBrowserPanel.initFx`, which begins
with `javafx.scene.Node`). The two classes initialize each other. On the
bundled runtime the pair deadlocks in 40 of 40 fresh JVMs when begun from
two threads at once and in none when Node is initialized first, which is
what `FxClassOrder.nodeFirst()` now does before the Browser queues
anything. The entry's guess, "a runner whose graphics differ", was wrong;
it was written as a guess.

What stays true: the installed-boot job for 3.5.2 and 3.5.3 was green on
its rerun both times, and a green rerun of a hang proved nothing.

### 133. A language server's error for a file in no project is logged SEVERE (3.5.5)

Seen in the seventy-file walk, with the servers this machine happens to
have: `file not found` (rust-analyzer, for a `.rs` beside no `Cargo.toml`),
`trying to compute folding ranges for non-added document`, `No language
service for 'file:///…'`, each thrown out of the platform's
`FoldManagerImpl` through `Utils.handleBindings` to
`Exceptions.printStackTrace`, and one `UnsupportedOperationException` from
`LanguageClient.registerCapability` (ledger 45). The files were loose
samples in a scratch folder; inside a project of their kind the same files
are served. A person who opens a single source file from a download folder
gets the same. The catch is the platform's. What this product could do is
decline to start a server for a file that has no project, and that would
take away the servers that do answer for a loose file (gopls does).
Not decided.

**Decided in 3.5.10: left.** Declining to start a server for a file in no
project would take gopls and the other reading servers away from a lone
file to quiet a log line, and these answers are real refusals: a server
saying it does not serve this file.

**One kind was not a refusal, and is fixed (3.5.10).** The protocol has three
answers that mean a request was overtaken: `ContentModified`,
`RequestCancelled`, `ServerCancelled`. The platform logged those at SEVERE
too, with the red mark on the status line. Measured on a scratch Cargo
project, inside a project and with nothing wrong: open a Rust file, press
Run while rust-analyzer is loading, and `cargo run` writing `Cargo.lock`
makes the server answer `content modified` to a request in flight. A
filter on the logger `Exceptions` writes to drops exactly those three codes
(`SilentServerErrors`); walked with the filter's note switched on, the
same steps logged the note and no SEVERE.

**Narrower since 3.5.6:** a server that runs project code no longer starts
for a file in no project, so `file not found` from rust-analyzer is gone
with it. gopls and the other reading servers still answer a lone file,
and their errors are still logged this way.

Also seen and left: R and Julia take the 3.5.5 probe on the strength of
their documented exit codes, with neither installed on the machine that
wrote it.

### 134. What the language-server trust gate costs, and what it rests on (3.5.6)

Decided in 3.5.6 and written here so that each can be decided again.

- **Changed in 3.5.10:** pyright is READS, by measurement (below); a grant
  starts the servers for the files already open, so nothing has to be
  reopened; and in a git repository the notice is the git chip's, once,
  for both (ledger 135).
- **A file in no project gets only the servers that read.** There is no
  folder to trust, the launch is not told which file it is for (the
  platform hands a provider the project and nothing else), and a server
  that runs code would run the file's own compile-time code or whatever
  configuration it finds above the file. So a lone Python script gets no
  pyright, a lone Ruby script no ruby-lsp. This is the v1.234.0 decision
  for ESLint, made for everything. It could be narrowed per server the
  way TypeScript's was, by asking what the server would actually load
  for a file with no workspace; that needs each server measured, and none
  was.
- ~~**pyright is listed as RUNS** because it runs the interpreter of an
  environment that `pyrightconfig.json` or `pyproject.toml` can name.~~
  **Measured in 3.5.10, and that reading was wrong.** A configuration file
  names a venv for pyright to READ; the interpreter it runs is the one the
  CLIENT names, or the user's own from `PATH`, on a script of pyright's own
  that takes the working directory off the import path first. The
  platform's client answers every configuration request with null.
  `scripts/probes/pyright-trust/run.sh` builds four projects full of files
  that write a marker if anything runs them (`sitecustomize.py`, a
  `json.py`, `.venv/bin/python`, a `.pth`), with and without a
  configuration and as a lone file: no marker. Its control names the
  `.venv` interpreter the way only a client can, and the marker appears,
  so the empty results are results. pyright 1.1.414, Python 3.10.4. A lone
  Python script gets its server again. *The predicate this entry proposed
  would have gated a server that needed no gate: measure before narrowing.*
- **One mechanism of forty-four was measured** (rust-analyzer and
  `build.rs`), and one server was measured out of the list (pyright). The rest are from each server's documentation and from how
  its language builds. A server listed as READS that in fact runs
  something is a hole this gate does not close: gopls and clangd are the
  two whose READS rests on an argument (cgo's flag allowlist, no
  `--query-driver`) and not on a measurement.
- **Three are HELD** (gleam, serve-d, prisma-language-server) and wait for
  trust like the ones that run. Establishing any of them as READS frees
  it.
- **The notification's click was not driven.** The untrusted and trusted
  states were both walked; the row in the Notifications list that opens
  the prompt cannot be pressed by the tools available, and its handler
  (`ServerTrust.ask`: the prompt, then one status message) is read, not
  walked.
- **ESLint's and stylelint's own gates stay silent.** They decline for an
  untrusted project without the notification, because announcing a linter
  to a project that does not use it is noise, and the project's main
  server says it for the folder.
- ~~**After the click, the file has to be reopened.**~~ **Closed by
  3.5.10.** The platform's client keeps a method that sends every open
  editor to its servers again
  (`TextDocumentSyncServerCapabilityHandler.refreshOpenedFilesInServers`,
  which it calls when a server is connected by hand), and a provider that
  returned no server is not counted as a failed start. `ServerTrust.granted`
  calls it when a folder is trusted, whichever door the grant came through.
  Walked: Rust file open in an untrusted project, trust granted at the Run
  prompt, rust-analyzer running under the IDE thirty seconds later with the
  file never reopened. The class is reached by name; a test fails the build
  if a platform bump moves it, and at run time a miss falls back to the old
  sentence.

- **3.5.13.** eslint's and stylelint's servers had kept gates of their own
  that returned before joining the waiters, so a grant did not start them
  for the files already open (they started on the next edit); they ask
  `ServerTrust` now, after the check that the project has a configuration
  at all. **pyright's READS verdict is measured on macOS only**: on
  Windows a bare `python` is looked for in the working directory before
  PATH, and whether pyright has moved its working directory by then has
  not been measured here. A `python.exe` committed to a repository's root
  is the case to try on a Windows runner before calling it closed there.
- **Not bounded, and the platform's own exposure too:** the restart a
  grant asks for runs on one lane and calls the client's own method, which
  waits for a server's `initialize` answer for as long as the process
  lives. A server that starts and never answers holds that lane, and the
  client's class monitor with it, exactly as it would for a file opened by
  hand.

### 135. Git and trust: what 3.5.7 gated and what it left (3.5.7)

- **Gated:** the status-line chip's nine spawns (`git status`, `gh`), line
  blame, the Standup's `git log`. Each runs only when the repository's
  root folder is trusted.
- **Not gated, by what they are:** the GIT rack device (a GO is already
  behind Workspace Trust), `GitSetup` (the user's global config, at a
  gesture, outside any repository), the New Project wizard's `git init`
  and commit (in a folder it just wrote).
- **Not ours:** the platform's git module (Team menu, the Favorites
  annotation `[main]`) is JGit, which runs no fsmonitor and no external
  programs for status. Not measured here beyond that the scratch
  repository's marker was never written while only the platform's
  annotation was showing.
- **A user's own repository waits too** until it is trusted once: the
  count, ahead and behind, and blame are absent in a repository opened
  from disk and never run. **Since 3.5.10 it says so when it is opened**:
  one notification per repository per session, whose click is the trust
  question for that repository. A notification and not VS Code's dialog,
  decided: a dialog on every folder teaches the hand to press Trust. The
  cost: it is shown again in each session for a repository deliberately
  left untrusted, and at start-up when the last project was one.
- **A grant reaches everything that waits** (3.5.10): `WorkspaceTrust`
  tells its listeners, so trusting at the Run prompt gives the chip its
  count at once, where it used to wait for the next poll.
- **The menu row, the tooltip and the notification's click were not
  driven** in the walks (a popup menu, a hover and a row of the
  Notifications list are out of reach of the tools available). The 3.5.10
  walk saw the notification in the list, and answered the same question
  at the Run prompt; the click's handler is one line and is read, not
  walked.

## Open — added by 3.4.0 (the second developer, things going wrong, no mouse)

- **3.5.13, a review's corrections.** The Standup asked whether the
  board's own folder was trusted, not the repository's root, so a trusted
  project inside an untrusted repository still ran `git log` under that
  repository's config: all three sites now ask one question,
  `WorkspaceTrust.gitMayRun`, anchored at the root. A repository rooted at
  the home folder or above it (dotfiles kept in git) is the user's own,
  as `~/.gitconfig` is: without that rule every non-repository folder
  under home resolved to it, each start asked for trust in the whole home
  folder, and a yes would have trusted every clone beneath. And the
  notice for a folder no longer silences a different repository nested
  under it.

### 126. ~~The Services window's rows are spoken with their markup~~ — CLOSED by 3.5.1, for trees

**Closed** the way the entry proposed. `ui.a11y.SpokenTreeRows` meets every
window as it opens or comes forward and wraps the renderer of each tree
still using the platform's own node renderer; the wrapper paints nothing
differently and names the row with its words. Walked with a control: a git
project with one modified and one new file, the platform's Files window
open, the accessibility tree read by process id. The 3.5.0 build names three
rows `<b>demo</b>`, `<font color="#1ab8ff">a.txt</font>…`,
`<font color="#49d249">b.txt</font>…`; the 3.5.1 build names them `demo`,
`a.txt [-/M]`, `b.txt [-/A]`.

The unit test for this, and the one 3.4.0 wrote for Project Studio's tree,
both painted their fixture as `<html>…`. Swing names an `<html>` label in
words by itself, so both tests passed with the wrapper naming nothing; the
mutant said so. The platform's renderer paints markup with no `<html>`
prefix, and both fixtures do now.

**Still open:** the explorer's table-shaped views (`OutlineView`,
`TreeTableView`) and `ListView` paint through other renderers and were not
read. The entry as written:


Seen in the 3.4.1 walk, through the accessibility tree VoiceOver reads: a
connection row in **Window ▸ Services ▸ Databases** has the accessible name
`<b>jdbc:postgresql://127.0.0.1:55001/postgres [postgres on public]</b>`.
The node's HTML display name reaches the row unrendered. 3.4.0 fixed exactly
this in Project Studio's file tree (`SpokenRows`, a renderer wrapper that
gives the row its words), and that fix lives in our own panel. The Services
window is the platform's, and so is every other explorer view it opens.

Deferred, with the design: one seam that wraps the renderer of every
explorer tree the JVM shows, the way `WindowTabsAccessibility` reaches every
tab container, and a census of platform tree views to prove what it reached.
It belongs with the Windows and Linux walk, which will read the same trees.

### 125. A background child that outlives its script is not stopped

A run is a process tree, and Stop ends the tree it can see: the root and,
since 3.4, every descendant snapshotted at the moment of the kill — so a
child that ignores SIGTERM no longer keeps its port after its shell died
(bf077b310, with the grace a cleanly-exiting child needs). What is **not**
covered: a script that ends with `server &` exits a millisecond after the
fork, the server is reparented to launchd/init, and from then on nothing
links it to the run — not Stop, not quitting the IDE, not the JVM reaper.

3.4 built a sampler for it and took it out again. Measured by the hostile
review of the build: the common shape got a row in **0 of 8** runs (the
root is gone between samples), a double fork `(server &)` was missed 2 of
3 times, and the bounded set filled with dead processes so a later server
was never tracked. The rule was also wrong at its edge: sampling cannot
tell a forgotten server from something a run starts on purpose to outlive
it — the browser a dev server's `--open` launches, `gpg-agent` from a
signed commit, an ssh ControlPersist master, a Gradle or Nx daemon the
user's terminal shares — and Stop or quitting the IDE would have killed
them. *A feature that sometimes kills the user's browser and usually
misses the server it was for is worse than an honest gap.*

**The design that would work:** start each run's root in its own process
group (POSIX `setsid`/`setpgid`, a job object on Windows) and signal the
group. A shell's `&` child stays in the group and is ended with it; a
program that detaches deliberately calls `setsid` itself and leaves the
group, so it is spared by construction. Java cannot set a child's process
group, so it needs a spawn wrapper per platform — `setsid` exists on Linux,
macOS has no such command — and the wrapper must never put the IDE's own
group in reach. Deferred for that reason: it is a spawn-path change under
every lane, and it needs walking on all three systems.

**Decided, 3.5.12: not built; the gap stays and is written here.** The
only correct design needs a native spawn wrapper per platform (macOS ships
no `setsid` command; Windows needs a job object), under every lane the
product has, and the sampler that was tried killed the user's browser. A
`server &` at the end of a script is a shape the product's own templates
and devices never write, and no report of an orphaned server has reached
the project. What reopens this is such a report, or a wrapper that can be
proven on all three systems in a walk.

## Open — added by 3.2.0 (the second-week release)

### 122. ~~Russian and Ukrainian menu mnemonics do nothing~~ — CLOSED after 3.2.0

**Closed.** The platform's `org.openide.awt.Mnemonics`
gives a key only to `A–Z` and `0–9` and looks any other letter up with a
plain `ResourceBundle.getBundle("org.openide.awt.Mnemonics")`, which finds a
table only in an UNBRANDED locale jar (`org-openide-awt_ru.jar`). The entry
called that jar impossible because the branding goal writes
`org-openide-awt_nmoxstudio_ru.jar`; read from the mojo, it names a jar
`brandingToken + "_" + the file's locale`, so a second `nbm:branding`
execution whose token IS the locale, over a file with no locale suffix,
writes exactly the platform's name. `branding/src/main/nbm-mnemonics` holds
the two tables (each letter on a letter key to the Latin letter on that key
in the ЙЦУКЕН layout; letters on punctuation keys deliberately have no entry,
because an open menu ignores a typed character that is not a letter or digit,
so a mnemonic there would underline a key that does nothing); they ride the
cluster, the branding NBM and its `update_tracking`, so an update-center
install gets them too. Measured on the assembled app under `--locale ru`:
241 "Mapping from a non-Latin character" refusals at boot without the table,
0 with it (and 0 under `uk`). With the letters live, fourteen of them turned
out to press a key another row of the same menu already claimed (`Другая
&VCS` and `От&менить` both V) or kept an appended Latin letter though a
letter of their own was free; the mnemonic laws now compare the KEY a
mnemonic presses (the letter comparison, as a control, passed the collision
silently) and the fourteen were moved. The hostile review of that change
found 26 more values underlining a letter on a punctuation key (`Со&хранить`,
`З&берегти як…`), which the first tables mapped to the key code and which an
open menu cannot select; they moved to letter keys. What stays true of every
Cyrillic mnemonic, and is Swing's (`BasicPopupMenuUI` compares the typed
CHARACTER inside an open menu): an item is selected there only while a Latin
layout is active; Alt+letter on the menu bar and on a dialog's buttons goes by
key code and works under either layout. `TranslatedMnemonicsTest` runs the
platform's own `Mnemonics` over every Russian and Ukrainian value in the
cluster.

**The rest of the entry, closed the same way.** The eight languages written
in Latin letters ship one generated table each (every precomposed Latin
letter to its base letter's key: `&Édition` presses E, `&Đóng` D, `Zwi&ń`
N), so the accented mnemonics work where the translators put them; a
French boot logged one refusal (the É) without it and none with it. Hindi
needed no table and got none: its convention appends a Latin letter, and
25 values (its whole top menu bar among them) underlined Devanagari
instead; they now append the letter the other appending languages use
(`फ़ाइल(&F)`, the Refactor menu `(&G)`). The top menu bar gained its
uniqueness law, measured through the platform's own `Mnemonics`, and it
found clashes in four languages, not just the French one this entry
recorded: French (A three times, N twice), Spanish (E, A, V), German (A
three times, D) and Russian (three, visible only once its letters had
keys). `TranslatedMnemonicsTest` holds all of it for every translated
language.

### 123. The platform status line can drop a message (upstream)

**Open, upstream's.** `NbStatusDisplayer.add` reads the FIRST message of
its list where it means the current one, so once a message nobody holds a
reference to has been garbage-collected at the head, the next plain
`setStatusText` lands behind an older live one and is not shown (probed on
RELEASE310 in 3.2.0: "second", a dropped message, "third" still reads
"second"). Found because two ui tests read each other's status lines;
the tests no longer share it (`EditRequestWatcher.status` is a seam, and
`PointAnAgentActionTest` reads once first). The product shares the
exposure; v2.183.0 already holds its one long-lived message in a field.

### 124. The 3.2.0 review's LOW remainder

**Open, deliberately small.** The hostile reviews of the night's code found
forty-five problems; every proven one was fixed before 3.2.0 shipped (a `/dev/zero`
link read to exhaustion, two backtracking patterns, the macOS newline guard,
a trailing newline naming another file, git's `/dev/null`, a selected file
counting as open, Windows sh). What is left:

- **Ctrl-C at `nmox -w` on Windows** leaves its `%TEMP%\nmox-request.*`
  folder: cmd has no trap. The folder is private and small.
- **A Linux file name that is not UTF-8** is refused ("the request could
  not be read") rather than opened; the request file is read as UTF-8.
- **Team ▸ Use NMOX Studio with Git…** asks whether the IDE can find
  `nmox` (the product's tool lookup, which also searches Homebrew's
  folders), not whether git's shell can; a GUI-launched IDE and a
  terminal can see different PATHs.
- **The diff view's Textual tab** writes its patch header ("# This patch
  file was generated by NetBeans IDE") in code, not a bundle, so it stays
  English.
- **A stray `<<<<<<<` earlier in a file** (a documentation snippet, say)
  leaves the merge-conflict parser inside an unclosed block, so a real
  conflict after it reads as nested and gets no tint and no hint. The parser
  refuses nesting on purpose (it cannot tell a recursive merge's markers from
  prose); restarting at a later marker would guess. The file still opens and
  git still owns the merge.
- **One unreadable negation turns a repository's search back to
  everything.** `core.util.GitIgnore` cannot read a POSIX class
  (`![[:digit:]]*.log`); rather than guess what it re-includes, the file
  becomes doubtful and no path beneath it is answered "ignored" — so
  `node_modules` is searched again in that repository. The under-matching
  side, by design: a wrong "ignored" is remembered by the git module and
  hides the file from Commit.
- **The first read of a `.gitignore` can land on the EDT.** The versioning
  module asks the sharability query for each top-level child while it
  decides whether a Team action is enabled; each answer is a few stats,
  but a changed `.gitignore` (at most 1 MiB) is read there once.
- **Ctrl+Alt+letter chords and AltGr (Windows).** ⌥⌘C is Ctrl+Alt+C off
  macOS, and on a Polish layout AltGr+C types "ć"; the platform's shortcut
  processor has no AltGr case (its bytecode read in 3.2), so if the JDK
  reports AltGr as Ctrl+Alt without the AltGraph flag the chord could fire
  on the letter. The ⌥⌘ family has been in the product since v1.38.1
  (⌥⌘O Open Folder, ⌥⌘E Emmet, ⌥⌘P), so this is one question for the whole
  family, answerable only on Windows with a Polish (Programmers) layout.
- **The incremental file watcher's accepted edges** (after 3.2.0). The
  Project Studio tree stats its files only every 10th poll, so an edit
  made in place (an append, `eslint --fix` rewriting a file without
  renaming) reaches the tree up to 15 s late; open editors have the
  platform's own native watchers (`masterfs-*`, not walked). A directory
  at the twelfth level is no longer tracked as a file of the level above.
  A change the incremental poll misses on a coarse-grained filesystem
  (FAT, SMB, HFS+) waits for the 20-second reconcile. Four consumers share
  the engine: the tree, the manifest pulse and REFLEX. From its second review, proven
  and accepted: past the file cap a reconcile can report files that did
  not change (which files fit under the cap follows walk order); a
  project root that is itself a symlink leaves the watcher blind (as the
  old one was); a directory made unreadable reports its files deleted,
  then the reconcile reports them back; the racily-clean rule covers
  directories, not files, so two edits in one second on a 1 s-grained
  filesystem can hide the second. (It also found DB Studio walking the
  whole project to watch its one `.nmoxdb.json`; that watch is core's
  single-file `FilePulse` now.)
- **Find in Projects' results split is healed once per split.** If a
  results tab already healed is later laid out narrow (a sliding
  minimised window), Swing clamps it again and the platform saves the
  clamp; the next search opens at the platform's 250 again.
- **Find in Projects on a network mount.** Every question re-reads what it
  rests on (about 40 µs a file, seven levels deep, on local APFS); a mount
  where a stat costs a millisecond makes a 20,000-file search pay seconds.
  Measured locally only.
- **A `.gitignore` with a modification time in the future** (a tarball,
  `rsync -t`, a skewed network mount) is never "settled", so it is re-read
  on every question — correct, and about a millisecond a time for a 1 MiB
  file. A mount whose clock runs BEHIND makes fresh files look settled at
  once, and an in-place edit that restores both the time and the size is
  not seen; both are recorded, neither measured on a real mount.
- ~~**Quick Search's *Terminal: Create New Terminal*** fires ⌃`'s action,
  which brings an open terminal forward rather than always starting one.~~
  Closed after 3.2.0: the row fires *New Terminal in Project*
  (`ProjectTerminalNew`), which always starts a shell through
  `ProjectTerminal.openNew`, the Terminal button's own rule.
- **Copy Path from a diff pane or a history revision** may copy the
  platform's temporary file for that side. Plausible, not walked.
- **The grouped-DataObject rules guard nothing today.** `EditedFile` and
  `EditorTabs` name the file a document or tab holds when one DataObject
  owns several; this platform's properties loader forms no such group
  (`nestedView` is false and nothing sets it), so the rules, their gate and
  the group branches of Annotate and the Workbench are exercised only by
  tests. Kept because the rule is right for any DataObject of several
  files; if a platform bump turns grouping on, the table editor and a tab
  not shown yet name the group's primary, a renamed group's open editor
  names nothing until reopened, and a group's modified flag is the group's.
- **Action Items' project scopes see nothing in a folder with no
  manifest.** Check Markdown Links… (and every other finding) reaches the
  platform's Action Items through its scanner, whose "current project" and
  "open projects" scopes ask the platform for a project; a folder aimed
  with `nmox .` that has no manifest is no project to it, so the window
  reads "no current project" and lists nothing. The squiggles, the ✕/⚠
  count and the status line's sentence still speak, and the window's
  current-file scope lists them (walked in 3.2: nothing under the project
  scope, three rows under current file, all three again once a
  `package.json` made the folder a project).
- ~~**A git folder not named `.git`** (`--separate-git-dir`, a bare
  repository) is not recognised by the left-over-message sweep, so a
  restored `COMMIT_EDITMSG` there reopens as before.~~ Closed after 3.2.0:
  `GitRequestFiles` also recognises git's own shape (a `HEAD` beside
  `objects` and `refs`, or a linked worktree's `HEAD` beside `commondir`),
  tested against folders real git made; the sweep reads that on a lane.
- **If git's `nmox -w` starts the IDE and the restore also brings back a
  tab on the same message**, the request waits until both are closed.
  Plausible from the code, not walked.
- **The action census** still cannot read `Actions . forID(` with spaces
  around the dot, and reads the last of two same-named constants in one
  file. No source spells either.
- **The census pins are keyed by a file's simple name** (the action census's
  helpers, the edited-file blessings): two sources of one name in two
  modules would share a pin. None do today.
- **`nmox -d` refuses two binaries over 16 MiB** although their
  comparison runs off the EDT.
- **The diff view still reads both files on the EDT.** After 3.2.0 our part
  moved: the 8,000-byte binary sniff and every DataObject lookup run on a
  lane, then the request is opened and tracked in one EDT turn. But the
  platform's `EditableDiffView` sets its two sources in an `invokeLater`
  and reads each whole file there (its bytecode, read after the review
  said so), and a line-positioned open can load the document on the EDT
  too. Neither is ours to move; a large file compared with `nmox -d`
  pauses the window for as long as that read takes.

## Open — added by 3.1.0 (the developer-experience release)

### 118. macOS: Finder's Open With and the Dock cannot hand the IDE a folder

**Open, deliberately.** A folder reaches NMOX Studio on macOS through
`nmox .` and File ▸ Open Folder…; on Linux and Windows the file manager
offers it too (3.1.0).

AWT answers open-documents events only when the process's main bundle
declares `CFBundleDocumentTypes`. The JVM is a child of the platform's
`nbexec` script, so CoreFoundation takes the runtime's own embedded
Info.plist as the main bundle (`com.azul.zulu.java`), and the event never
reaches Java. Exporting `CFProcessPath` naming the bundle's executable
fixes that **under an ad-hoc signed runtime and not under ours**: measured
on the notarized 3.1.0 dry run, one small AWT program reads
`org.nmox.studio` under Homebrew's ad-hoc `java` and `com.azul.zulu.java`
under the release's hardened one. CoreFoundation ignores the variable in a
restricted process, and the only entitlement that lifts the restriction,
`com.apple.security.cs.allow-dyld-environment-variables`, also re-opens
DYLD injection into a notarized app. That trade is not worth a folder drop.
3.1.0 shipped the change and took it out the same night, before release,
because a declared folder type would list the app under Open With and then
do nothing.

**What would close it:** a native Mach-O launcher that starts the JVM
in-process through JLI (the shape `jpackage` builds), so the bundle's own
executable is the process and its Info.plist the main bundle, with no
environment variable at all. That replaces the shell launcher and its
Gatekeeper-proven `exec /bin/sh` path, so it needs its own notarized dry
run. `OpenFolderFromOsGateTest` holds the absence until then.

### 119. The menu-doors gate checks only paths that start at a real menu

**Closed in 3.2.0.** Tonight's translators found three guides naming the Edit menu wrongly (es `Editar ▸`, vi `Sửa ▸`, id `Sunting ▸` where the menus read Edición, Chỉnh sửa and Edit), and the gate had passed all three. It now also reads a path whose first segment is not a menu: when the next segment is a row some menu has (two words or more), the path names the wrong door — unless the segment before the arrow is itself a row (a dialog's tab after a leaf, `Options ▸ Keyboard Shortcuts`), the macOS `Settings…`, the menu with a joined conjunction (Arabic و, Hebrew ו), or a right-click. The reintroduced `Editar ▸ Copiar como Markdown` fails it by name. What follows is the entry as it stood:

**Was open, deliberately.** `DocsMenuDoorsTest` walks a `▸` path only when its
first segment is a top-level menu of the document's language. A translated
guide that writes a menu that does not exist (`Werkzeuge ▸` where German
reads `Extras ▸`, `Ver ▸` where Portuguese reads `Exibir ▸`) is therefore
never checked. The 3.1.0 translators found and fixed every instance they met
by reading the bundles, which is how the class was found. A census of the
translated docs' path roots shows a small set, but the legitimate non-menu
roots (the Options dialog and its tabs, the Plugin Manager's tabs, the macOS
app menu) are not derivable from the layers, so a strict rule would need a
hand-kept allow-list per language — the shape `PlatformDialogLedgerTest`
keeps for dialogs. Worth building when a translation next changes many
paths; until then, a translation brief names the bundles as the only source
of a door's name.

### 120. The 3.1.0 review's LOW remainder

**Open, deliberately small.** A hostile review of the night's code found 21
problems; the proven ones and every MED were fixed before 3.1.0 shipped (the
`.editorconfig` glob backtracking, the Agent Port's secret files, the
diagnostics tap's framing and its end/record race, recents on the EDT, the
`nmox` refusals, the tasks.json shell). What is left, each suspected rather
than proven:

- ~~**The terminal after a re-aim.**~~ **Closed in 3.2.0**: ⌃\` after a
  re-aim starts a shell in the new project (`ProjectTerminal.decide`), and
  the Terminal button's shell counts as the project's too.
- ~~**A terminal that could not start in the project**~~ **Closed in
  3.2.0**: the fallback says so on the status line.
- **The problem count's click** does nothing if the platform's Action Items
  action is missing, which only a trimmed cluster could cause.
- **`ToolbarAccessibleNames`** adds a container listener per toolbar-pool
  change to any non-`JComponent` container inside a toolbar; none exist
  in the shipped toolbars.
- **The save-time settings lookup** (the second review): each save now
  also walks up for a `.vscode/settings.json` (bounded, stat-only until a
  file is found) on the thread the platform saves on, beside the
  `.editorconfig` walk that already ran there. Accepted as recorded; if a
  profile ever shows it, the answer is the code-style provider's cache.

### 121. Two translation questions the 3.1.0 translators raised

**Open, for a language owner.** Neither is a defect a gate can decide.

- **Ukrainian "debug".** The shipped Ukrainian bundles say *налагодження /
  налагоджувач / Налагодити*; the Ukrainian documents mostly say
  *зневадження / зневаджувач*, so a section titled with one leads into a
  menu label with the other. The menu labels quoted in the docs match the
  bundles; the running prose is the question. `glossary.json` has no entry
  for "debug" either way.
- **Home paths in right-to-left prose.** conventions.md asks for an LRM
  before a dotfile's leading dot after a right-to-left word (done across
  the newcomer documents in 3.1.0). A path starting `~/` begins with a
  neutral too, and about thirty such paths in the Hebrew and Arabic docs
  carry no LRM. Whether the rule should say "a path beginning with a
  neutral character" is the decision; the sweep after it is mechanical.
  **Decided in 3.2.0, by measurement:** `java.text.Bidi` in a
  right-to-left paragraph draws `שלום ~/NMOX/app` as `NMOX/app/~` (and
  `./`, `../`, `/usr`, `.env`, `*.json` the same way, a trailing `/` or
  `.` detaching to the far side too), so conventions.md now asks for an
  LRM before a path beginning with a neutral and after one ending with
  one, 163 marks were added across the Hebrew and Arabic documents, and
  `RtlDocsPathDirectionGateTest` derives the population and pins the
  measurement.

## Closed by v2.186.0 — every "Decided, not done" item, done

Recorded by v2.184.0's senior-developer pass; all seven closed in v2.186.0.

**Seven of these carried the phrase "Decided, not done" — the decision taken,
the work postponed for size.** That is the most expensive shape a ledger entry
can have: the thinking is already paid for and none of the benefit is banked,
so the entry has to be re-read by every future author while the defect it
describes goes on shipping. Closing them found **nine live defects** nobody was
looking for, including a four-month-old `NullPointerException` on the IGNITE
button, two files destroyed by a read failure (measured at 9,437,184 bytes
going to 550 and to 48), a write that followed a symlink out of the project,
and four Options controls that left Apply permanently grey.

**It also found that six of these entries were wrong about their own subject**,
and those corrections are recorded in place below, because a corrected claim is
worth more than a fix applied to nothing.

A read-only survey of the 910 product files across three dimensions — one
fact with two homes, work that was never finished, and shape that makes the
next change expensive. Everything it found is here: fixed in v2.184.0 and
marked so, or open with a decision attached. A finding without a decision
is just a list.

**Two claims in those surveys did not survive checking, and are recorded
because a corrected claim is worth more than a fix applied to nothing.**
The missing `.cmd` suffix in `CommandDevice.toolOnPath` was reported as a
live Windows bug affecting "every console whose tool is an npm shim"; the
three callers probe `slither`, `stellar` and `anchor`, which are real
binaries, so it is a latent trap in a shared base class and nothing more.
And `LearningSpace.resolveInside` was reported as returning an
un-canonicalised path; it does, and that is worth fixing, but no caller
today reaches it with a symlinked segment.

### 110. ~~Nine different answers to "which directories does a walk skip"~~ — CLOSED v2.186.0

Twelve declarations across four modules, nine distinct sets. Only
`node_modules`, `.git`, `dist`, `build` and `coverage` appear in all twelve.
`target` and `out` appear in eleven — **the exception being
`core.util.HeavyDirs`, the class whose javadoc calls itself "one home … so
the file tree and every later walk elide the same names"**, and which only
two callers use. The sharpest instance: `editor/fullstack/Routes.java`
privately re-declares a set byte-identical to the `public`
`BoundedWalk.SKIP_DIRS` in the same package, and never references it.

**Decided, not done.** The right home is `HeavyDirs`, widened, with each
caller adding its own extras (`.nmox` for the two that must not descend into
the IDE's own state, `.idea` for the file watcher) — several differences are
legitimate and must survive the merge. It is not in v2.184.0 because
choosing WHICH of the nine sets is correct changes what a dozen scans see,
and that wants its own release with its own walk. What is not deferred is
the reason it grew: nothing derives or gates this population, so a
thirteenth copy can land tomorrow. The gate comes with the fix.

**Closed v2.186.0, and the entry was wrong about its own census four ways.**
`HeavyDirs` is the one home, widened from 5 names to 13, with `plus(String...)`
so a caller differs by ADDING. The merge was verified MONOTONE — every one of
the declarations now skips a strict superset of what it skipped before, nothing
narrowed. `HeavyDirsLedgerTest` derives its population from **911 files** and
fails on a new declaration.

The corrections: there are **thirteen** declarations and **ten** distinct
answers, not twelve and nine — the thirteenth is `Workspaces.walk`'s inline
`"node_modules".equals(dir.getName())`, which the entry's own set-literal census
could not see. *The entry written to close a blind spot contained that blind
spot*, so the gate's population is now FILES NAMING the directory, not set
literals. Across all thirteen the universal intersection is `node_modules`
ALONE, not five names. And the list of legitimate extras missed `vendor` (six
callers) — the one union name that could not be promoted, because the Classic
Kit WRITES `vendor/jquery-3.7.1.min.js` into the project and wires a script tag
at it, so a file tree refusing to expand it would hide files the IDE itself just
put there. `.cache` was missed beside `.idea` too.

Two live bugs fell out: `Workspaces` offered `dist/my-lib/package.json` (an
Angular library build's own output) to WAYPOINT as a package to dial, and
`ProjectInspector` read Next.js standalone output's `package.json` as a nested
Node project nobody wrote.

### 111. ~~Four canonical-containment guards, three of which call themselves the canonical one~~ — CLOSED v2.186.0

`LearningSpace.resolveInside` canonicalises both sides then returns the
UNRESOLVED path, so a caller that passes the check still reads through the
link. `SiteServer.resolveInside` accepts root-equals-root where
`LearningSpace` refuses it. `PageSourceResolver.insideOnly` canonicalises
only the target, then does a string prefix test against a canonical root.
And `DockerRecipes.resolveInside` — **a write path** — is `normalize()`
only, no canonicalisation at all, under a javadoc presenting it as the
structural resolution of the v1.290.0 guard lesson.

**Decided, not done.** One home in `core.util`, with the symlink policy and
the root-equals-root policy each decided once. Held back deliberately:
tightening a containment guard changes what is refused, and this family
guards writes and a served docroot. It belongs in a release that can walk
each refusal, not folded into twenty other changes. No instance is
exploitable today — checked — so this is a hardening, not an incident.

**Closed v2.186.0.** One home, `core.util.Containment`, with both policies
decided once and written in its javadoc. **Symlink policy: the guard returns the
CANONICAL resolved path** — the check and the read must name the same file, which
is the `LearningSpace` defect exactly. **Root-equals-root: REFUSED** — every
caller asks "which FILE?" (three call `isFile()`, the fourth writes bytes) and
`SiteServer` appends `index.html` before calling, so accepting the root only
defers the refusal into a silent `isFile()` false or a raw "Is a directory" from
the OS, a refusal that no longer names containment.

**The write path was the live one**: `DockerRecipes.resolveInside` was
`normalize()` only, so a symlinked segment leaving the project was FOLLOWED and
written through. It refuses now. Each surface keeps its own refusal sentence, and
each is walked with a real symlink through the real caller path (`SiteServer`'s
over a raw socket, because the JDK's `HttpClient` normalises `..` away before the
request leaves).

Three more instances outside the named four — `DebugEntries` (Path-based,
returning the unresolved file, on a debug-launch path), `DocsStaging` and
`NgSchematic` — were found in the same pass and swept in the same release.

### 112. ~~Four hand-maintained mirrors of one kind-to-token vocabulary~~ — CLOSED v2.186.0

`RunDevice` carries the target tokens three times (an append-only knob
array, `ProjectKind -> String`, and its inverse) plus a third switch in
`buildCommand`; `TestDevice` repeats the shape with its own vocabulary. The
four currently AGREE — that is the finding. They agree by discipline, and
both `default` arms answer `NODE`, so a missed arm compiles, ships, and
mislabels instead of greying honestly. Two producible tokens are already
absent from the knob arrays.

**Decided, not done.** `ProjectKind` already declares its own facts where it
is declared — v2.184.0 added `manifests()` for exactly that reason — so
`runTarget()` / `testRunner()` belong beside them, with the inverse derived
by streaming `values()` and `default` yielding null so the existing honest-
grey path takes over. Adding a language is the most repeated change in this
repository and today it costs six switch edits with no compiler help. Left
out of v2.184.0 only for size; it is the next one worth doing.

**Closed v2.186.0, and the entry's central claim was false.** It said *"The four
currently AGREE — that is the finding."* They did not: `gradle` had no
`commandDir` arm, so it fell to `default -> NODE` and ran `gradle test` **in the
Node lane's directory instead of beside `build.gradle`**. The disagreement the
entry described as hypothetical was already shipping.

`runTarget()`/`testRunner()` now live on `ProjectKind`, the inverse is derived,
and `default -> NODE` is gone, so FOUNDRY, LEARN and NONE grey honestly instead
of inventing a node command. The two missing tokens were `webpack` (IGNITION) and
`gradle` (VERITAS), both appended so the knob's on-disk index contract holds.
`VeritasRunnerMatrixTest`'s own mirror had drifted too — it stopped at `aiken`
and never learned the `node` position v1.252.0 appended.

**And a four-month-old NullPointerException**: `RunDevice.primaryAction()` ran
`cmd.contains("webpack")` where `cmd` is null for Tact and ReScript, so pressing
IGNITE threw before reaching the refusal three lines below. The honest grey those
arms promised since v1.161.0 was **unreachable from the button**, because no test
had ever pressed it on a null.

### 113. ~~Contract Studio's Watch engine lives in a TopComponent and no CI run tests it~~ — CLOSED v2.186.0

About 400 lines of non-UI orchestration inside `Web3StudioTopComponent`:
subscribe-or-poll selection, scheduled polling, head-gap backfill, two-lane
dedup and decode, and a coalescer. Every COLLABORATOR has its own tested
class — `WatchReconciler`, `WatchSocket`, `WatchFeed`, `WatchRows`,
`WatchCursor`, `WatchEndpoint` — and the only test of the orchestration is
`WatchStreamAnvilLiveTest`, whose javadoc says it is skipped when `anvil` is
absent, which is every CI runner. So the socket-vs-poll choice, the gap
fill, and the generation guard that stops a dying tick tearing a new
session's cursors are verified on no CI run, in the most concurrency-dense
code in the module.

**Decided, not done.** Extract `engine/WatchRunner` taking a client
supplier, the feed, and a three-method UI callback; the tab and its
callbacks stay where they are. The existing fake WebSocket server in the
test tree can drive it headlessly. Deferred for size, not for doubt.

**Closed v2.186.0.** `engine/WatchRunner` takes a client supplier, the feed and a
UI callback; the TopComponent lost 410 lines and holds only Swing. The callback
has **four** methods, not the sketched three — the original had two distinct row
signals (`watchAdvanced` for table-plus-chip, and a coalesced table-only refresh
for streamed logs), and folding them would have either dropped the coalescing or
marched the chip backwards on a late log.

All four unverified behaviours are now tested headlessly against the existing
fake WebSocket server: socket-vs-poll selection, a cut socket resuming with no
duplicate and no gap, head-gap backfill, and the generation guard.

**The finding is about testability, and it is this arc's recurring law**:
`WatchFeed.addBlock` dedupes by hash itself, so a duplicate block fetch is
INVISIBLE in the feed. An assertion written against the feed alone — the obvious
thing to write — passes while a real duplicate-fetch regression ships. The test
asserts on the transport's recorded fetches as well.

### 114. ~~Half-built, and each half is visible~~ — CLOSED (three in v2.186.0; the LSP providers had already shipped in v2.184.0)

Four places where the plumbing for a feature was written and the feature
was not. Each is small; together they are a pattern worth naming, because
every one of them reads as complete from the outside.

- **`TEMPLATE_EXPRESSION`** — a JavaScript token id, a lexer state, AND a
  registered colour in `syntax-colors.xml`, wired into the live dark profile.
  Nothing ever emits it: `finishTemplateLiteral` counts `${`/`}` depth and
  swallows the interpolation into one string token. The depth counting is
  already there. **Decision: finish it** — the colour is authored and the
  arithmetic exists; a `${user.name}` inside a template literal should lex as
  JavaScript.
- **Cairo and Move in the LSP catalog** — two rows the Language Servers panel
  renders with status and a runnable install, and no `LanguageServerProvider`
  anywhere launches either binary. 41 of the catalog's 43 have one. The
  changelog claims both (v1.134.0 "scarb serves the LSP", v1.137.0
  "move-analyzer LSP"), which makes this the v1.189.0 law: a claim the code
  does not back. **Decision: add the two providers**, in the shape the other
  65 use, and say plainly that neither has been live-verified.
- **Emmet's `count`** — a repeat total threaded through five call sites and
  never read; the shape of `$@` reverse numbering, declared and not built.
  **Decision: delete it.** The javadoc promises only `$` and `$$`, both of
  which work without it.
- **`GhostText.armed()`** — public, zero readers. Written for a guard that was
  never added; `arm()` already calls `dismiss("")` first, so re-arming is
  correct without it. **Decision: delete it.**

**Closed.** `TEMPLATE_EXPRESSION` is emitted — `` `a${b.c}d` `` now lexes as
TEMPLATE_STRING / TEMPLATE_EXPRESSION / IDENTIFIER / DELIMITER / IDENTIFIER /
TEMPLATE_EXPRESSION / TEMPLATE_STRING, with the brace-depth and backslash-escape
arms each killed by their own named mutant. Emmet's `count` and
`GhostText.armed()` are deleted.

**The entry was stale about its own second sub-item.** `CairoServer` and
`MoveServer` were added in **v2.184.0 itself** — the release that wrote this
entry — as nested classes in `LanguageServers`, each single-mime, each with the
honest limit in its javadoc (*"has NOT been verified against a real scarb
install"*). The decision was recorded as pending for work that had already
shipped. That is a staleness the ledger's own honesty gate cannot catch: it
checks whether a SECTION headed Open holds open work, not whether an item's
sub-decision was quietly delivered.

### 116. ~~The read-failure clobber has two more homes~~ — CLOSED v2.186.0

v2.184.0 fixed the class in the three files it was briefed for — the task
board, the database workspace and the contract workspace — and the agent
that fixed it found two more while reading. Both throw correctly at the IO
layer and both consumers swallow it:

- `apiclient/.../api/WorkspaceIO.java` — `ApiClientTopComponent.readWorkspace`
  catches `Exception` and falls back to `starterWorkspace()`.
- `infra/.../model/GraphIO.java` — `InfraDesignerTopComponent` catches
  `Exception`, calls `graph.clear()`, and stamps `designSync.recordOwn(...)`
  in a **`finally`**, so the file is marked as ours on the catch path too.

**Decided, not done, and the reason is scope rather than doubt.** The fix is
exactly the one that shipped: a typed read failure the caller binds
read-only, no ownership stamp for a file that was never read. It was left
out of v2.184.0 to keep a data-loss change inside the surface that had been
probed and measured — the three that shipped were each proven destroying a
9.4 MB file before a line was changed, and the same proof is owed here. It
is the next thing to do in this family.

**Closed v2.186.0, with the destroy measured on the shipped code first, as owed.**
Driven through the real windows' own load and save, not a replayed sequence:
apiclient's `.nmoxapi.json` went **9,437,184 bytes to 550**, infra's
`.nmoxinfra.json` **9,437,184 to 48**. Both survive intact now.

Infra was the worse of the two exactly as recorded: `DesignSync` answered NONE
for the file's real stamp, because `recordOwn` in the `finally` ran on the catch
path — **the never-clobber guard was disarmed by the very failure it exists
for**. Three cases are kept distinct: ABSENT takes the starter, UNPARSEABLE keeps
the v1.36.0 `.bak` law, UNREADABLE binds read-only, writes nothing, stamps
nothing and says so in fifteen languages.

The mutation that matters most removed the save guard while still withholding the
stamp: the file is still lost, which proves the two halves are independently
load-bearing rather than one masking the other. A find from reading the fix back:
a read-only bind records no stamp, so infra's next check saw an unknown version
and announced *"Reloaded — the file changed outside the designer"* when nothing
had changed and nothing had been read.

### 115. ~~Two gates whose population or path is smaller than their claim~~ — CLOSED v2.186.0

- **`GrammarBundleTest`** filters by filename `*Grammar.java`, so
  `EmbeddedScopeGrammars.java` (49 registrations) and `NgTemplateGrammars.java`
  (6, including every Angular-template grammar) are invisible — **55 of 131
  registrations outside a gate whose stated purpose is that a typo would
  silently kill a language's highlighting**. All 55 resolve today, so this is
  an unguarded surface rather than a live defect. **Decision: derive from the
  generated layer**, as its sibling already does, with a non-empty floor.
- **`SassCompilerTest.argvPinned`** puts its assertions inside
  `if (outcome == COMPILED)`, and `SassCompiler.compile` resolves the binary
  BEFORE the injected fake runner — so on any machine without dart-sass, which
  is all three CI lanes, the test asserts only that the compiler did nothing.
  The argv it is named for is never checked. **Decision: inject the binary
  resolution too**, so the fake runner is always reached.

**Closed v2.186.0 — and 115a's stated failure mode does not exist.** The entry
said *"a typo would silently kill a language's highlighting"*. Planting that exact
typo (`yaml.tmLanguage.json` -> `yaml.tmLanguag.json`) makes **javac fail**: the
platform's `CreateRegistrationProcessor` calls `LayerBuilder.validateResource` and
then READS the grammar to extract its `scopeName`. So widening the gate by
filename would have been decorative — it could never have caught the named defect,
in the old population or the new.

The widening happened anyway, from the generated layer (**76 -> 131**
registrations across 88 files, with a floor), and it now holds three laws the
compiler does NOT prove — including `EmbeddedScopeGrammars`' own prose rule that
an embed-only mime is a scope for TM4E's registry and not an editor, which was
load-bearing and enforced by nothing.

**115b's mutant genuinely lived before**, and that was proven rather than
asserted: modelling the CI condition (no dart-sass, so the resolver answers
`null`) against the shipped test body with `--no-source-map` deleted gave
`Tests run: 1, Failures: 0` and BUILD SUCCESS. The test named for an argv
asserted nothing on all three lanes. The binary resolution is a seam now, so the
fake runner is always reached.

## Closed by v2.184.0 and v2.186.0 — the shaping arc's review items

### 100. ~~A width fit is computed per SIZED font, not per font~~ — CLOSED v2.186.0

**What it is.** `ComplexTextShaping.fits` keys on the `WCFont` instance,
which WebKit creates one of per family *and size and weight and style*.
The fitted parameter is a ratio of widths measured at one size, so it is
dimensionless and identical across those — but a page using one family at
`h1`, `h2`, `body`, `strong` and `em` pays the whole corpus fit five times
instead of once. Each fit is 21–29 laid-out words plus one advance per
distinct letter, roughly 60–90 fresh JavaFX layouts, and it runs on
whichever thread holds WebKit's page lock — the FX application thread
during layout, the render thread during paint. So the cost lands on a
frame, not on a background lane.

**The key is DECIDED: the `FontResource`, not the family.** A bold face is a
different file with different metrics, so "per family" would share a fit
between faces that can legitimately disagree about it — the cache would be
faster and sometimes wrong, which is worse than slow. That question is
answerable from the code and does not need a machine to answer it, so it is
answered here; what still needs a machine is whether the win is worth the
change at all.

**What remains deferred, and why.** The measurement: how much a fit actually costs on a real page
(the repaint budget the v2.171.0 cache was built against was ~12 ms p90),
and whether two `WCFont`s of one family can ever disagree about the fit —
a bold face is a different file, so "per family" may be too coarse and
"per `FontResource`" the right key. Measuring that belongs with the next
Linux run, where the fit matters and the fonts vary.

**Where it bites.** Only where the fit runs at all: the repaired simple
path, which since v2.174.0 means Linux and unknown builds. macOS and
Windows take WebKit's own path and never fit.

**Closed v2.186.0.** Re-keyed to the `FontResource` via the already-open
reflective `PGFont.getFontResource()`, falling back to the `WCFont` when the
resource cannot be obtained (both paths tested). Five sized fonts of one face now
pay the corpus fit ONCE; a second face pays a second. Asserted through a
`fitsComputed()` seam, never a clock — a timing assertion on a shared runner is
the v2.99.1 flake.

Both halves of "what remains deferred" turned out moot: the key was already
decided in v2.184.0, and the measurement question ("is the win worth it") is
answered by the argument — re-keying is a strict coarsening WITHIN one face, so
it cannot increase the fit count and cannot change an answer. Only the key's
identity could be wrong, and that is what the test pins.

### 101. ~~The Browser's first-load waits are per-open and serialized~~ — CLOSED v2.184.0

**What it is.** `WebBrowserTopComponent.loadWhenShaped` posts each first
load to a throughput-1 `RequestProcessor` and blocks up to 2,500 ms for
shaping to install. Closing and reopening the Browser tab posts another,
which cannot begin its own wait until the previous one's has elapsed. On
an update-center install whose conf lacks the attach flags — the case the
`ShapingAttach` helper exists for, with a 30 s leash — a second open can
show a blank pane for about five seconds, a third for seven and a half,
and the `browser == first` guard means the delay lands on exactly the page
the user is waiting for.

**Decided without the walk, because one of the two shapes is right under
any measurement.** Shaping installs ONCE per JVM — `install()` is
synchronized and memoizes its outcome — so the deadline belongs to the JVM
and not to the tab, and a reopen should not start a fresh budget. That is
true whatever a walk would have shown; the walk would only have told us how
long the stall was. `ShapingDeadline` is armed by the first open and every
later one waits the remainder.

**The fix contains a landmine the obvious version steps on.** Read from the
platform's own bytecode, `Task.waitFinished(0)` does NOT return at once: it
logs "infinite wait, again" and loops on an untimed `Object.wait()`. So
"wait whatever is left" with the remainder rounded down to zero would turn a
2.5-second bound into no bound at all, on the lane holding the user's first
page. Zero means DO NOT WAIT, the caller honours that literally, and a live
deadline never answers zero. The clock is an argument, so every rule is a
test rather than a sleep.

## Closed by v2.180.0 and v2.186.0 (the rack ecosystem release's walk debts)

### 103. ~~The v2.176–v2.179 edges never walked in the app~~ — CLOSED v2.186.0

**The three RACK edges are now walked** (v2.180.0, in the shipped 2.179.1 with
a throwaway userdir *and* a throwaway home):

- **Import from Clipboard, end to end** — a prepared rack on the clipboard,
  the manifest read, Mount pressed, TAIL and TEMPO mounted with `~/logs/app.log`
  expanded to the RECEIVER's home and TEMPO's CLOCK reading HALT. The at-rest
  law seen rather than asserted.
- **The final mount of a prepared file.** v2.179.0 recorded the replace
  question's Yes as out of the background tools' reach; that was true only of
  the KEYBOARD. `Yes` is exposed as an `AXButton` and `AXPress` presses it —
  the Web Pipeline preset replaced a non-empty rack. *The walk tools' limit was
  the input method, not the dialog.*
- **Remove from My Racks** — Share → Keep in My Racks wrote
  `~/.nmox/presets.d/shop.nmoxrack.json` with no `/Users/` in it and the entry
  appeared in the Presets menu as `shop · yours`; Remove is enabled only for a
  rack that is yours, confirms with the safe default, and removed the file
  while the project's own `.nmoxrack.json.bak` stayed untouched.

Zero SEVERE across the session, zero orphans.

**What is still owed.** The v2.178.0 re-aim refusal (proven behaviourally, and
its code re-read this night: every import door captures the aim and re-checks
it after the modal), and v2.177.0's ⌃Space translation-key completion and
⌘-click to the catalog line. Those two need a real completion popup and a real
modifier-click: a screen walk with full control, or a person.


**Closed v2.186.0, without the screen walk it was waiting for.** The entry said
these two "need a real completion popup and a real modifier-click: a screen walk
with full control, or a person." That framing was wrong, and this repo had
already answered it twice — v2.145.0 asked the platform's own
`BuildPopupMenuAction` to BUILD a context menu and read every row with no gesture
at all, and v2.58.1 found a real completion defect through a probe cluster rather
than by driving a popup. **A popup is a rendering of an answer the provider
already gave; the answer is the thing under test.**

So both are proven at the provider, through the platform's own query path:
`I18nCompletionQuery` constructs the real `CompletionResultSetImpl` and reads
back the items the popup would render, across all six call shapes with their
`en/common.json · "Home"` provenance; the jump drives the real
`HyperlinkProviderExt` to a resolved **file and line**.

**The open question came back negative, which is the good answer**: the i18n
provider does NOT mask out `COMPLETION_ALL` — it was written after v2.58.1 and
inherited the fix — and a census of all twelve `CompletionProvider` files
confirms `CompletionAllQueryGateTest`'s derived population has no blind spot. The
gap that WAS closed: under a wrong-line mutant the pre-existing
`I18nKeyHyperlinkTest` stayed green, because it tested the pure resolver rather
than what the click does with it.

**The ceiling is written into both test classes**: this proves the provider
ANSWERS — which items, what each says, which file and line — not that the popup
PAINTS or that a held modifier draws a link. No instrument here can deliver
either gesture (v1.291.0 measured three `MOUSE_MOVED` events for an entire
session). A stated ceiling is a decision; an unstated one is a gap.

## Closed by v2.186.0 (the rack debt night's last open measurement)


### 107. ~~A house typography decision the JDK bypasses, under French~~ — CLOSED v2.186.0 (all three platforms)

`docs/i18n/conventions.md` states it plainly: *"French typography uses a narrow
no-break space (U+202F)… We use U+00A0 everywhere because not every Swing font
carries U+202F, and a box in place of a space is worse than a space slightly
too wide."* That rule governs the text this product WRITES.

It does not govern the text the JDK writes. A bare numeric `{1}` in a
MessageFormat is grouped by the platform, and **French's group separator on
JDK 25.0.4.1 is U+202F** — measured, beside `.` for es/de/pt and `,` for
en/hi/tl/zh. So a written, measured house decision is bypassed below the bundle
layer, where no bundle gate can see it, and it reaches **every bare numeric
argument in the product under French**, not one key.

**Found by a translator**, on `RackService_patchTooLarge`, while checking what
its own rendering actually contained rather than reading it.

#### Measured 2026-09-18 — Linux closed, and the macOS clearance withdrawn

**The separator is the JDK's data, not the platform's.** The same probe run on
Linux (Zulu 25.0.4.1, `debian:trixie-slim`) and macOS (25.0.4.1) gives
byte-identical answers over the exact fifteen tags `UiLocale.SUPPORTED` ships:
`fr` is U+202F on both, `ru`/`uk`/`pl` are U+00A0 (the house character already),
`es`/`de`/`pt`/`id`/`vi` `.`, and `en`/`tl`/`zh`/`hi`/`he`/`ar` `,`. Two
controls worth keeping: **`fr-CA` is U+00A0, so this is `fr` specifically**, and
`ar` reports zero digit U+0030 with a comma on this JDK, so
`UiLocale.readableDigits` — written in v2.152.0 against a CLDR that gave `ar`
Arabic-Indic digits — is a correct no-op here rather than a live rewrite.

**`canDisplay` was the wrong question, and it is what cleared macOS above.** A
font can carry U+202F at **zero advance**: `canDisplay` returns true, nothing is
drawn, and no width is reserved, so the separator does not look wrong — it
disappears. The probe therefore asks three things per font: the glyph, the
advance in px, and the count of dark pixels painted at 64pt beside a control
character (U+E000) that is guaranteed absent.

**Linux: clean, on every realistic font set — CLOSED.** Measured in the
v2.173.0 probe-kit shape (`debian:trixie-slim` + `fontconfig` + a Zulu 25
copied in), on **both arm64 and amd64**, under a generated `fr_FR.UTF-8`
(`sun.jnu.encoding=UTF-8`, not the C-locale default that would have faked the
result):

- Every logical family (`Dialog`, `DialogInput`, `SansSerif`, `Serif`,
  `Monospaced`) paints U+202F with **no ink** and a real narrow advance
  (10.62px against a 16.64px space at 64pt, Noto), while the control paints a
  396px box. The rendered PNG shows `1 234 567` above a control line of
  `1□234□567` — two instruments agreeing.
- 188 of the 199 families in `fonts-noto-core` lack the glyph, but they are
  script fonts; `Monospaced`'s own slot 0 (`Noto Mono`) lacks it too and the
  composite answers from slot 1 (`Noto Sans Mono`). Fallback, working.
- The thin set is **not** a risk and the "no fonts at all" case is unreachable:
  `fontconfig-config` *depends* on one of `fonts-dejavu-core | fonts-liberation |
  fonts-croscore | fonts-freefont-otf | fonts-freefont-ttf | fonts-urw-base35 |
  fonts-texgyre`, so a Debian box with fontconfig always has one of those seven.
  DejaVu alone: all three families carry U+202F, no ink, 12.78px.
- **The desktop-font case is the one that could have bitten, and does not.**
  `FlatLaf.LinuxFontPolicy` (decompiled from the shipped `flatlaf-3.7.2.jar`)
  takes the session's own font name — GNOME `gnome.Gtk/FontName`, KDE
  `kdeglobals [General] font=` — and builds it with `FlatLaf.createCompositeFont`,
  which is `StyleContext.getDefaultStyleContext().getFont(…)`. That wrapping is
  load-bearing and was measured, not assumed: through `new Font(name,…)`
  **Open Sans, Cousine and Liberation Mono paint a 312–396px BOX** and Cantarell,
  Nimbus Sans and Nimbus Mono PS paint nothing at all; through `StyleContext`
  every one of them becomes a COMPOSITE, answers `canDisplay` true, paints no
  ink, and gets the 10.62px narrow advance. Cantarell — the GNOME default, which
  does not carry the glyph — renders `1 234 567` correctly, visibly narrower
  than the U+00A0 line.

**macOS: the chrome is right, the logical family is not.** On the shipped
bundled runtime (Azul 25.0.4+7, `/Applications/NMOX Studio.app/…/jre`) with
`FlatDarkLaf` installed as the conf does, every UI key — `defaultFont`,
`Label.font`, `TextField.font`, `Table.font`, `ToolTip.font`, `MenuItem.font`,
`TextArea.font` and a bare `new JLabel().getFont()` — resolves to **Helvetica
Neue**, whose U+202F advances 8.90px against a 17.79px space and paints no ink.
So the status line, dialogs and every platform label are correct. But
**`Dialog`, `SansSerif`, `Lucida Grande`, `Geneva` and `SF Pro` advance U+202F
by 0.00px**: painted, the French number is `1234567`, pixel-identical to the
same digits with no separator at all. `Serif` (12.81px), `Monospaced` and
`Menlo` (38.53px) are fine.

That is **latent, not shipped**: 22 sites in 8 files build their own
`new Font(Font.SANS_SERIF, …)` (`MainWindow`'s Welcome, `RackStyle`'s
faceplates, `IconForge`, `ProjectExplorerTopComponent`, four infra panels), and
none of them formats a number — infra's money strings go through
`Numbers.display` into confirm dialogs and text areas, which are FlatLaf chrome.
The hazard is that the next counted sentence painted on one of those surfaces
loses its separator under French, silently, on the maintainer's own platform.

**Windows: still unmeasured. Exactly what to measure, and where.** The
`windows-installer-check` workflow already runs `windows-latest` with
`setup-java` Zulu 25 and Maven, and its `webkit-text-path` job is the precedent
for a targeted measurement job, so a third job (or a step) could carry this: it
needs a JVM and no linked runtime. Three questions, in order:

1. `DecimalFormatSymbols.getInstance(Locale.FRANCE).getGroupingSeparator()` —
   expected U+202F, since this is CLDR data and both measured platforms agree,
   but it is one line and must not be inferred.
2. Segoe UI's own U+202F **advance and ink**, not `canDisplay` — macOS is the
   proof that the third answer differs from the first two.
3. **Whether the composite wrap happens at all.** On Windows FlatLaf reads
   `win.defaultGUI.font` / `win.messagebox.font` (decompiled) and builds it
   through the same `StyleContext.getFont`, but that method only wraps when
   `FontUtilities.fontSupportsDefaultEncoding` is false. On Linux, under
   `fr_FR.UTF-8`, it wrapped. A Windows `sun.jnu.encoding` follows the OS ANSI
   codepage, so the answer may differ — and if it does not wrap, Segoe UI's own
   metrics govern and question 2 becomes the whole answer.

Honest limit of that job: a `windows-latest` runner is Windows Server under an
en-US codepage. It can answer 1 and 2 faithfully (Segoe UI is a core OS font)
and 3 only for its own codepage; a non-Western Windows install stays unknown
until someone runs it there.

**The decision, stated rather than assumed.** Do **not** substitute U+00A0 for
the JDK's French separator. U+202F is correct French typography, the platform's
own data, and it is measured to render correctly in the font the product
actually paints chrome with on both measured platforms; overriding it would
make the product wrong on purpose everywhere in order to protect a surface that
is not currently exposed. The conventions file's rule stands where it was
written — for text the product AUTHORS — and its stated reason ("a box in place
of a space") turns out not to apply here anyway: on Linux fallback prevents the
box, and on macOS the failure mode is a vanishing space, not a box.

**What remains**: the Windows measurement above, and a decision on the macOS
`Font.SANS_SERIF` zero-width case the day a counted sentence is painted on a
self-painted surface — at which point the fix is that surface asking for the
chrome font rather than a logical family, not a rewrite of the separator.

**The law worth keeping**: *`canDisplay` answers whether a glyph exists, not
whether it has width or ink. A font can carry a space at zero advance, which
passes every existence check and deletes the character from the screen — ask
the pixels.*

**Repeating the probe**: build `debian:trixie-slim` with `fontconfig` plus the
font set under test, copy a Zulu 25 in from `azul/zulu-openjdk-debian:25`,
generate `fr_FR.UTF-8` (a slim image has no locales, and without one
`sun.jnu.encoding` is ASCII and the composite wrap fires for the wrong reason),
then for each font print the glyph code, the advance, and the dark-pixel count
at 64pt beside a U+E000 control — and render the real
`NumberFormat.getIntegerInstance(Locale.FRANCE).format(1234567)` to a PNG and
look at it.

**Closed v2.186.0, and not the way the entry expected.** It assumed the Windows
measurement needed a new job on `windows-installer-check`. It does not:
`build-and-test.yml` has run the full `mvn verify` on a `windows-latest` matrix
leg as a BLOCKING gate since v1.42.0. So the measurement is two plain JUnit tests
in `core`, which turns a one-off reading into a standing law checked on every PR,
on all three platforms.

`GroupSeparatorLedgerTest` derives its population from `UiLocale.SUPPORTED` and
pins every shipped locale's separator with both controls (`fr-CA` is U+00A0;
`ar`'s zero digit is U+0030, so `readableDigits` is a correct no-op on this JDK).
`NarrowNoBreakSpaceInkTest` asks the glyph, the ADVANCE and the INK — never
`canDisplay` — asserts that the chrome font reserves width and paints nothing,
and RECORDS the logical families rather than asserting them, because macOS's
0.00px `Dialog`/`SansSerif` is a known accepted state. It prints its whole report
on pass, fail and stand-down, so a green Windows leg still answers all three
questions.

**A measurement trap worth keeping**: an unresolvable font name silently becomes
`Dialog` — the zero-advance family — so a probe that does not check
`getFamily()` matches what it asked for measures the logical fallback and calls
it chrome.

The latent macOS hazard the entry left standing is now gated:
`PaintedNumberSeparatorGateTest` derives the 22 sites in 8 files that build their
own zero-advance logical family and refuses a grouped number painted on one.
`Numbers.display` is not banned — it formats `"%.Nf"`, which takes no grouping
separator — and **the gate READS that fact from `Numbers.java` instead of
restating it**, so the day `display` grows a grouping flag its callers on those
surfaces fail by name.

## Closed by v2.181.0

**Decided (v2.184.0): the Windows half rides `windows-installer-check`.**
That job already links a real bundled runtime the way the release does, on
a real Windows runner — it is the only lane in this project that can answer
the question at all, and the probe is a font-metric read, not a UI test. The
macOS half was measured and its clearance withdrawn; Linux measured clean.
What is owed is the probe itself in that job, not another decision.


### 108. An RTL value's PLACEHOLDER can strand a leading dot or a trailing slash — CLOSED

A dotfile that arrives as `{0}` after an RTL word lays out as
`[nmoxrack.json][.]` — the leading dot detaches and draws AFTER the name. That
is the defect `docs/i18n/conventions.md` already describes for literals, and
the gate that holds it, `NativeTypographyGateTest`, matches a **literal** dot
followed by a Latin letter. A dotfile arriving as an argument has no dot in the
bundle value, so there is nothing to match. **Ledger 88's shape, one layer
over**: the defect enters through an argument, below where the gate looks.

**Found by a translator**, in its own committed work from the same night, by
laying the strings out through `java.text.Bidi` rather than reading them.

**Measured** (v2.180.0, all eleven modules' `Bundle_ar` / `Bundle_he`, with
`\uXXXX` decoded first because the branding overlays are escaped):

- 2,871 placeholders in ar/he values; **1,841 unguarded with an RTL character
  last before them**, collapsing to **927 distinct (package, key, argument)
  pairs** — ui 401, rack 267, editor 154, web3/infra 127 each, apiclient 119,
  dbstudio 94, branding 58, tools 15, project 10.
- Of those 927: **115 can lead with a neutral** (a dotfile, path, glob, flag,
  `.bak`) — the real risk; 128 carry a number and 181 a bare Latin word, both
  measured correct bare; **503 are undetermined**, because the call site is
  `ex.getMessage()` or `node.label` and **only 1 of the 927 keys carries the
  `# {0} - …` comment** the house convention provides for exactly this.
- Twelve real shipped values laid out with real arguments: **six read wrongly
  today**, including `ApiClientTopComponent_couldNotRead`,
  `DbStudioTopComponent_reloaded` and `RackTopComponent_noPatchInProject`.

**The defect tracks the runtime VALUE, not the key.** `ApiClientTopComponent_savedFile`
is correct for `response.json` and breaks the moment a user saves a dotfile, so
the population cannot be split into safe and unsafe keys by inspection.

**Two things the measurement settles.** First, the guard is **provably inert
where it is unnecessary**: for a number, RTL text, a bare Latin word and a Latin
phrase, the rendering with a guard is byte-identical to bare — because the guard
is a zero-width strong-L character and only changes behaviour for a neutral
adjacent to the placeholder's content. Second, **LRM alone is not enough**: it
fixes a leading neutral and cannot fix a trailing one, so
`http://localhost:8080/` renders with its slash at the front either way. A sweep
must ISOLATE the placeholder — `LRI…PDI` (U+2066…U+2069) over `LRE…PDF`, because
isolates do not leak into neighbouring text.

**The decision, executed in v2.181.0.** Take the strong form: require every
RTL-context placeholder to be isolated, with the population DERIVED (walk back
from each `{n}` to the first strong directional character; flag it if that
character is RTL). No literal matching and no hand-kept list, and a new
translated value with an unguarded placeholder fails on the commit that adds it.
The ledger shape (classify each of the 927) is the right answer when guarding
has a cost — here it has none, and it would ask 503 questions nobody can
currently answer.

**WALKED in Hebrew (the ceiling the Bidi proof could not close).** The
assembled build with the sweep, booted `--locale he` on a project with a
corrupt patch: the refusal painted with `.nmoxrack.json` reading dot-first,
photographed. The control settles that the guard is what does it — with the
isolates stripped, the leading dot **detaches and lands at the opposite end of
the sentence** (`…הראק ריק: .`) and the name renders bare. *A containment
assertion could not tell these apart* — `contains(".nmoxrack.json")` passes on
the broken control, because `.nmoxrack.json.bak` contains that substring; only
reading the visual order did. Zero SEVERE, zero orphans.

**Shipped in v2.181.0**: 2,198 arguments isolated across 1,583 values in 120
files, with `RtlPlaceholderIsolationGateTest` deriving both populations. The
639 at value start were measured rather than swept blind — **194 are genuinely
safe and deliberately left bare**, because their values contain no RTL letter
at all, so Swing draws them in logical order and an isolate would assert
something untrue about the value; the other 435 are guarded, and 6 are
`{0,choice,…}` at value start, skipped because a left-to-right isolate around a
choice element would lay its RTL branch text out backwards.

**Where the sweep would have been wrong** — it met resistance nine times and
only THREE were caught by a test: it wrote a literal newline into a properties
file, it nested `⁦{1}⁦⁩{2}⁩` for adjacent arguments which **MessageFormat parses
happily**, its own first gate cut was vacuous (it read the context beside an
element rather than before its guard, so `checked` was 0), it would have put an
invisible character inside a CSS declaration, and 108 of 360 files are
escaped-ASCII where a raw U+2066 would have shipped mojibake. *A large
mechanical change that meets no resistance anywhere is one nobody checked.*

## Closed by v2.182.0 and CORRECTED by v2.183.0

### 109. The aim's refusal vanished before it could be read — CLOSED (v2.182.0 was WRONG; v2.183.0 closes it)

Ledger 104 gave the aim-time patch refusal a voice on the status line, and the
Hebrew walk of the RTL sweep found what that voice is worth: **the sentence is
painted and then replaced within roughly two seconds**, while the project is
still opening. It was captured only by firing the aim and photographing without
waiting; every capture taken four seconds later found the strip empty.

**Diagnosed (v2.181.0), and the suspect recorded above was wrong.** Nothing
overwrites it. `org.netbeans.core.NbStatusDisplayer.setStatusText(String)`
reads, in bytecode:

```
add(text, 0);
MessageImpl.clear(SURVIVING_TIME);
```

with `SURVIVING_TIME = Integer.getInteger("org.openide.awt.StatusDisplayer.DISPLAY_TIME", 5000)`.
**A plain status message is designed to clear itself after five seconds.** The
entry above guessed at the platform's project-open progress; that guess is
withdrawn — no other writer is involved, and none of our own `setStatusText`
callers sits on an aim path (checked: palette, CI export, Docker, Agent Port,
the two search providers and KVASIR are all user gestures).

**Why five seconds is still not enough here.** The clock starts when the rack
loads the patch, which is *during* project opening — before the window has
settled and while the reader's attention is anywhere but the status strip. The
sentence is correct and translated fifteen times and can still be missed
entirely.

**What closed it.** The `Message` overload, with both numbers made laws:
importance **100** (above zero, which is the entire point — zero is the branch
that schedules its own deletion — and well under the platform's own 700–1000
family, so an editor annotation or a find still wins the strip) and a linger of
**15 s**, bounded by the returned `Message`'s own `clear`.

**The cost is written where it is paid.** An importance above zero outranks
every plain `setStatusText`, so while the refusal shows it also HIDES ordinary
status text. During a project open that traffic is progress noise and a
sentence explaining an empty rack matters more — but that is exactly why the
linger is bounded rather than "until something replaces it". Three mutants by
name: `theImportanceIsAboveZero`, `theLingerIsLongerThanTheDefaultAndStillBounded`,
`theHelperKeepsTheMessageAliveAndBoundsIt`.

**v2.182.0 CLAIMED fifteen seconds and did not deliver them.** It was walked
AFTER the tag, and in a clean instance with a single refusal the sentence was
present at T+2 s and gone by T+9 s — twice. The three tests asserted
`PATCH_REFUSAL_IMPORTANCE == 100` and `PATCH_REFUSAL_LINGER_MS == 15_000`; not
one of them asserted the sentence was still on screen. *A check that answers an
easier question passes* — the lesson this arc had already written down, shipped
as an instance of itself.

**What was actually wrong (v2.183.0).** `NbStatusDisplayer` keeps only a
`WeakReference` to each message **and** gives `MessageImpl` a `finalize()` that
calls `run()`, which removes it from the strip. A message nobody holds dies at
the first garbage collection — and a project opening allocates heavily, which
is precisely when this one is set. v2.182.0 assigned the returned `Message` to
a **local** and reasoned that `clear(ms)`'s pending RequestProcessor task would
keep it alive. It did not check. The same commit's javadoc named the hazard
("the list holds only a WeakReference, so a message set and dropped can vanish
at a GC") and the code walked past it.

The `Message` is held in a field now. Re-walked on the same fixture: **still on
screen at T+9 s**, where it had died, and gone after its bound. The new test
pins the FIELD, and reverting to v2.182.0's local kills it by name
(`theMessageIsHeldSoAGarbageCollectionCannotTakeIt`).

**Not done, and honest about it:** the rack's own placard is still the better
home for this sentence — it is where the reader is already looking when they
wonder why the rack is empty. This is the fix that could ship today, not the
one that ends the question.

**Why it matters.** This is the refusal the user did not ask for: it explains
an empty rack they are about to wonder about. A sentence that is correct,
translated into fifteen languages and gone before it can be read is the
v2.85.0 class (*a copy notice ERASED the response verdict*), one surface over.

**What would close it**: identify what writes the status line after the aim,
then give this sentence a surface that outlives it — the rack's own placard is
the obvious candidate, since an empty rack is exactly what the sentence is
about, and the reader is looking at it.

**What is already proven and is NOT in question:** the sentence's content
(`PatchNotLoadedSpeaksTest`), that the catch reaches the status line at all,
and that it renders correctly in Hebrew — photographed live.

## Closed by v2.180.0 (the rack debt night)

### 106. A refusal's REASON reaches a translated build in English — CLOSED

`RackService.patchNotLoadedText` renders ledger 104's new sentence in the
reader's language and then splices `failure.getMessage()` into it as `{1}` —
and that message comes from `RackIO` in English ("Corrupt rack patch X (kept
as .bak): …", "…is 9216 KiB, over the 8 MiB cap — not read"), or, when the
failure carries no message, from `getClass().getSimpleName()`, which is a Java
class name. So a Vietnamese reader gets a Vietnamese sentence ending in
English or in `JSONException`.

**And the file name is printed twice.** `{0}` is `patch.getName()`, while the
engine's message already opens with `"Corrupt rack patch " + file.getName()`,
so the sentence renders `…so the rack is empty: .nmoxrack.json — Corrupt rack
patch .nmoxrack.json (kept as .bak): …`. That half is wrong in ENGLISH too,
and it was invisible to `PatchNotLoadedSpeaksTest` because the test asserts
`contains(".nmoxrack.json")` on a hand-written message — which passes whether
the name appears once or twice. *An assertion that a string is present cannot
see that it is present twice.*

**Found by the translators**, three times, independently: the European group,
the no-plural group and the Slavic/RTL group each reported the English splice
without seeing the others' work, and the Slavic group found the duplication
on top of it by rendering the sentence with a real exception rather than
reading it. No gate can
see it — every bundle is complete, the parity gate is green, and the English
enters BELOW the bundles as an argument. That is exactly ledger 88's shape
(`LiveRuns.since()` splicing the word "since"), one layer down.

**What closed it.** The house answer, taken the same night the translators
found it: **an argument is data** (v2.100.0). `RackIO`'s two refusals a reader
can act on became typed outcomes carrying their facts — `PatchTooLargeException`
the measured size, a new `CorruptPatchException` the name the bytes were kept
under — and `RackService` renders each in the reader's own key. Both halves of
the defect close at once: the file is named once because the sentence names it,
and no English crosses because there is none left to cross.

**The parser's own complaint stays English, in the log.** org.json's
"Expected a ',' or ']' at 97" is a parser's technical text, not prose this
product can translate, so it goes where it already went — the WARNING — and
never reaches the status line. An unexpected failure still falls back to the
engine's sentence, which is English and says so here.

**Scope note, still open:** the same question should be asked of every other
place a caught exception's message is SHOWN to a user rather than logged. That
population was not measured, and this entry is the reason to measure it.

### 102. A plugin device's KNOB also runs plugin code when a rack mounts — CLOSED

**What it was.** Restoring a saved value fired the plugin's `onChange`
Runnable, which holds `DeviceServices` and can reach `exec`. v2.179.0 answered
the SWITCH half by switching every plugin toggle off on import; a knob has no
"off", so the mount ran plugin code for a value the user never touched.

**What closed it.** The answer the deferral asked for, taken from the other
end: the callbacks are not suppressed by the caller, the device knows it is
restoring. `RackDevice.applyState` raises a flag for the length of the restore
and `ExtensionDevice` wraps every plugin `onChange` so it does not run while it
is set — for knobs and toggles alike. **A restore is not a gesture.** The
plugin is then told once, after the whole state is in, through a new
`DeviceLogic.onStateRestored(services)` default method: additive to the frozen
SPI, and the hook `onAttached` could never be (a device is racked BEFORE its
state is applied, so `onAttached` fires with the defaults still in place).
`ExtensionSelfStartTest` proves all three legs — the callback does not run
during a restore, the plugin is told after it, and an ordinary press still
runs it. Its predecessor had been written to PROVE the hole existed, as the
justification for switching every plugin toggle off; it is inverted now, and
the switch-off stays as the second defence for a plugin that reaches `exec`
from something other than a knob callback.

### 104. An oversize or corrupt rack patch on AIM only logs — CLOSED

**What it was.** `RackService.autoLoadPatch` caught the load failure and wrote
a WARNING; the reader got an empty rack and no sentence. Every other refusal
in the product speaks — this was the one the user did not ask for.

**What closed it.** It says so on the status line, where the rest of the aim
already speaks, naming the file and carrying the engine's own reason (which
already distinguishes "kept as .bak" from "over the 8 MiB cap — not read").
The surface the deferral wanted a running app to choose turned out to be the
one already in use for everything else about aiming. `PatchNotLoadedSpeaksTest`
holds the sentence and reads `autoLoadPatch`'s catch to prove the call site
exists — a message with green tests and no call site is a payload without a
gate.

### 105. "1 devices, 1 cables": three rack sentences count without a plural — CLOSED

**What it was.** `importSummary` (v2.176.0), `leavingSummary` and
`leavingNothing` (v2.179.0) rendered `{0} devices, {1} cables` at every count.
Found by the translators, who had quietly dodged it in Polish, Russian and
Ukrainian by writing the count after a label.

**What closed it.** All three take `{n,choice,…}` branches, and the at-rest
clause — which used to be fused into `importSummary` as "{2} were saved armed
or running", a sentence about nothing on every rack that had none — is its own
key, said only when there is one. The ChoiceFormat trap bit during the fix and
is worth keeping: a value BELOW the first limit takes the FIRST branch, so
`{0,choice,1#…|1<…}` renders 0 as the singular; every count carries an explicit
`0#`. `RackCountsReadRightTest` reads each sentence at 0, 1 and many.

**What it uncovered.** `PluralCopyGateTest` has held the plural law since
v2.85.0 and could not see this: its population is a hand-kept list of five
nouns, matched only in Java string concatenation, so a count living inside a
message value was invisible to it — the v2.147.0 shape, a gate whose population
is a SHAPE rather than the thing it is about. A census of every English message
value across the ten modules found 33 further candidates behind 41 verbs
wrongly matched (`{0} installs into the project`) and 14 keys correctly using
the house's own `…One`/`…Many` idiom.


## Closed by v2.165.0 (the Browser shapes complex scripts)

### 99. The in-app Browser paints Arabic letters unjoined — CLOSED

**What it was.** Recorded by v2.164.0 as seen but unexplained. Measured
since: OpenJFX's WebKit never shapes complex scripts, on any release —
the same page paints unjoined Arabic and unreordered Devanagari on 17,
21, 24 and 26. The port paints every run through WebKit's simple text
path, whose shaping hook (`Font::applyTransforms`) is a no-op outside
CoreText and HarfBuzz builds, and 25 onward also hard-code
`s_codePath = Simple` for the Java platform. A glyph-logging agent on
`WCGraphicsPrismContext.drawString` proved it: the painted glyphs were
each character's plain cmap glyph, reversed into visual order, while
the same font shaped correctly in every JavaFX control. Page CSS
(`text-rendering`, `font-feature-settings`, a system Arabic font)
changes nothing.

**How it closed** (David chose the in-memory agent over shipping a
patched `javafx.web` or reporting upstream only). The Browser attaches
its own agent to its own process on first open (`ComplexTextShaping`,
enabled by `-Djdk.attach.allowAttachSelf=true` and
`-XX:+EnableDynamicAgentLoading` in the launcher conf), opens the JavaFX
packages it reads, defines a one-method hook inside `javafx.web`, and
rewrites that one draw method with ASM so it hands its glyphs to
`ComplexScripts`: runs of Arabic or Indic glyphs are mapped back to text,
shaped by JavaFX's own text layout, and written back in place. No
OpenJFX file changes. Every refusal leaves the page painting as before.

**The trade-off v2.165.0 left, and how v2.166.0 narrowed it.** WebKit
measured the unshaped glyphs, so a shaped word was narrower than its box and
an Arabic phrase inside an English line sat apart from its neighbours.
v2.166.0 rewrites `WCFontImpl.getGlyphWidth` as well, so WebKit measures
marks at zero, Arabic letters a quarter of the way from medial to final form and Indic
letters at 0.72 of their width (both measured on running text), and each
shaped run keeps its reading edge. What remains is a few pixels per word at
the run's far end; exact widths need context WebKit does not pass, which
only a native change could give.

**What checking Persian and Urdu found (v2.167.0).** Three defects the
Arabic and Hindi pictures had not exercised. Digits were reversed with the
letters around them (`١٢٣` painted `٣٢١`), so only letters and marks are shaped
now. Vowelled text lost its marks' vertical offsets and its advances were read
in logical order; the installer also rewrites the advances-only glyph-run build
in `TextUtilities.createGlyphList`, so a shaped run is drawn from x/y positions
and may take more glyphs than it had characters, and JavaFX's upside-down y on
macOS is detected from where a kasra lands. Nastaliq, which that made
renderable, estimates its widths at half way from medial to final and misses by
9-10px a word; that looseness is the recorded remainder.

**Kurdish, Pashto, Sindhi and Uyghur (v2.168.0).** Letter forms, marks and
digits were already right; long right-to-left lines were not. The estimate's
per-word error added up across a paint call and went to its far edge, eating
the space before the next run. Now, in right-to-left runs, spaces between words absorb up to
half their width of it and spaces at the kept edge stay as measured (Indic
runs keep the old rule, their per-word miss being about a whole space); what remains still
reaches the far edge, where a comma or phrase can sit close to its neighbour on
a line of many words measured short.

**The other Indic scripts (v2.169.0).** Bengali, Gurmukhi, Gujarati, Oriya,
Tamil, Telugu, Kannada and Malayalam shape correctly. Their widths had all been
measured at Hindi's 0.72, itself calibrated against a measure the bridge does
not take; each script now has a share measured in the Browser from WebKit's own
fonts, and an Indic run's spaces take on up to half, give up at most a quarter,
of what its words miss. Remainder: per-word misses of 5-11px, so conjunct-heavy
phrases sit a little apart and Kannada/Malayalam phrases a little close.
Vietnamese written with combining accents (NFD) placed its accents beside the
letters in the unpatched WebView too; v2.170.0 shapes a letter and its combining
marks into the precomposed glyph and measures the marks at zero, so
decomposed Vietnamese, French, German, Greek and Cyrillic read as precomposed.

**More scripts, the update-center gap, the cost (v2.171.0).** Sinhala, Thai,
Tibetan, Myanmar and Khmer painted unshaped too and are shaped now, each at a
share measured in the Browser; Syriac, Thaana and N'Ko shape right to left, and
Syriac and N'Ko join only since a paint holding a new composite-font fallback
slot rebuilds the glyph table once for that slot. Armenian, Georgian and
Ethiopic were already right. CLOSED: installs updated in-app, whose conf lacks
the attach flags, attach from a helper process (the IDE's runtime and its own
`ShapingAttach`), proven on a runtime started without them. The repaint p90 of
21-30ms (11-12 unshaped) is back to about 12 with a per-font laid-out-word
cache. Remainder: Lao is excluded because JavaFX's own text drifts it; Khmer
words miss by 12px on average.

**WebKit's own path (v2.172.0).** The estimates were near their ceiling (an
offline fit of per-font parameters moved nothing; a virama term took Hindi from
4.1 to 3.5px). OpenJFX's WebKit has a working complex path that the Java port
starts switched off (`FontCascade.cpp`: `#if PLATFORM(JAVA) s_codePath =
CodePath::Simple`). For the bundled OpenJFX 26.0.2 libraries on macOS arm64 and
Windows x64, identified by SHA-256 and tied to the release lanes' jmods pins,
`WebKitTextPath` calls WebKit's own setter with `Auto` (guarded by reading
`Simple` first), and `getTextRuns` strips the length the native glue appends
(`makeString(characters, characters.size())`). Remainder: Linux keeps the
repaired simple path (its library reads no such byte near its font code); macOS
x64 is not in the table (not a shipped installer); every JavaFX bump must
re-measure the offsets, which the gate enforces. Both OpenJFX defects belong
upstream.

**Windows (v2.173.0).** v2.172.0's Windows entry named `bin/jfxwebkit.dll`; a
linked image carries `bin/javafx/jfxwebkit.dll` (jlink drops the jmod entry's
first segment, then files a `.dll` under `bin`), so Windows silently kept the
repaired path. Fixed, with a missing library now logged, the setter's target byte
re-derived from the shipped DLL, and `WebKitTextPathLiveTest` run on a linked
runtime by a `windows-installer-check` job (macOS runs it on the installed app's
runtime).

**Linux (v2.173.0).** Checked in a container on the release's Linux WebKit:
no data switch exists (each candidate byte flipped, no change), so the repaired
path stays. Its constants, measured on macOS fonts, were far off on Linux's
(Tamil 20px a word); `FontFit` fits the share or Arabic blend to each font from
a word corpus, used only when clearly better (held-out mean 5.99 → 4.46px).
Remainder: the per-word spread a context-free estimate cannot remove (4–8px);
JavaFX's own Linux layout draws Tamil `பொ` with a dotted circle and ZWNJ as a
box (font/JavaFX, not the Browser).

## Closed by v2.187.0 (the containment sweep finished)

### 117. ~~Three more containment guards, named by the derivation that unified the other four~~ — CLOSED v2.187.0

Closing ledger 111 put the four named guards in one home and then **derived** a
census across all ten modules — comment-stripped source carrying the resolve
shape, plus every caller of the guard. The derivation immediately found three
copies nobody had named, which is the point of deriving rather than listing:

- **`McpSubscriptions`** — the Agent Port's subscribe path.
- **`UserTemplates.generate`** — **lexical only**: the v1.293.0 path law refuses
  absolute, `..`, backslash and drive-letter spellings by disqualifying the whole
  template, but a **symlinked segment passes it**, and this is a WRITE path.
- **`SymbolIndexProvider`** — editor.

`ContainmentLedgerTest` classifies all three by name with the walk each still
needs, so none can hide and a new one fails the build (census 13: 9 routed, 4
classified, floored at 8 so an empty derivation cannot pass; the classified half
is an exact-set match, so a stale entry fails too). `GitFacts` is classified as a
genuine distinction rather than a miss — ledger 43 asks "inside *a* `.git` dir",
which for a worktree is deliberately outside the repo root.

**Deferred deliberately, and for ledger 111's own stated reason**: tightening a
containment guard changes what is refused, each of these refusals is a spoken
message on a different surface, and each needs its own refusal walk. Folding three
more into a release that already lands eighteen units would be the scope mistake
111 was held back to avoid. `UserTemplates` is the one to do first — it writes.

**Closed one at a time (v2.187.0), which is what the deferral above asked for.**
`McpSubscriptions` is routed: it was the closest of the three to the policy and
loses nothing, because its refusals are one protocol sentence (the Agent Port's
`-32002`, *not found*) that the guard's single null cannot blur. The existence
test it needs stays at the CALL SITE rather than being inherited — `Containment`
deliberately answers for a leaf that does not exist yet, since the write paths
need that. `UserTemplates.generate` is routed too, and **the escape the bullet
above names did not reproduce through it**: the lexical guard really does accept
a symlinked segment, but never-clobber proves the target empty two lines earlier
and a planted link IS an entry, so the write is refused before the guard is
reached — defence in depth, not a demonstrated escape. The same lexical spelling
had caused two REAL defects nobody had named, both reproduced: it left the BASE
un-normalized while the target was normalized, so a location carrying a `..`
segment (the wizard's location field is free text) refused EVERY file of a
perfectly ordinary template as an escape; and a path resolving to the project
root reached `writeString` and came back as the operating system's raw *"Is a
directory"*, a refusal naming no template. `SymbolIndexProvider` is **not** swept
and now says so permanently, measured: the Agent Port hands agents ABSOLUTE paths
of its own — `EditorState` reports every open tab as `getAbsolutePath()`, so
`ide_context.activeFile` is absolute and *"outline what I am editing"* is the
next call an agent makes — and `Containment` JOINS an absolute-looking name under
the root by its own deliberate, test-pinned policy, so routing would answer *"no
such file"* about a path this same server had just emitted. `DebugEntries` went
the joining way in v2.186.0 because npm's spec makes `main` relative; that reason
does not reach a string the product itself wrote. So the census sentence above —
*"the walk each still needs"* — is spent: two are counted by their CALL, and the
third carries that reason inside the gate, where a person can disagree with it.

**CORRECTION (v2.187.0): what v2.186.0 recorded here as a "ceiling" was a LIVE
WRITE-ESCAPE, and the entry was wrong in both directions.** It is left in place
below, struck through, because a wrong claim is worth more corrected than
deleted.

The hazard as recorded — a link followed out *"if that target were later
created"* — is the case the guard **already handled**: once the target exists
the link resolves, canonicalization walks it, and the verdict flips from
contained to null. The real hazard was the reverse and **immediate**. A dangling
link as the **final** component was answered *contained*, and `Files.writeString`
opens with `CREATE`, **which follows a dangling link and creates its target**.
Measured on the shipped guard: with `proj/Dockerfile -> OUTSIDE/pwned.txt`
(absent), the guard said contained and the write created `OUTSIDE/pwned.txt`
holding the caller's bytes. No waiting, and the link never resolved.

So `DockerRecipes` — the one caller that writes into a directory it did not
create, which a `git clone` fills — could escape, and v2.186.0 filed it as *"not
believed exploitable today"*. That judgement was mine and it was wrong; the
measurement is what corrected it.

**The fix is not the rule v2.186.0 proposed, either.** "Refuse when the
canonicalized ancestor is itself still a symlink" also refuses a dangling link
pointing back **inside** the root — which is contained, and which `Containment`'s
own symlink policy promises to accept. What shipped reads the link's RECORDED
target (`readSymbolicLink`), resolves it against the link's own directory, and
re-asks containment of that: chains are followed under a bound, and a cycle
exhausts the bound and refuses.

**One outcome class changed, and only one.** Every READ caller
(`SiteServer`, `PageSourceResolver`, `DebugEntries`, `NgSchematic`,
`Checkpoints`, `CheckDisclosure`) asks `isFile()`/`isDirectory()` within a line
or two, and that FOLLOWS links — so an escaping dangling link was already
refused there, one step later. `UserTemplates` is unchanged because
never-clobber proves the target empty first and a link is an entry. The rule
changes exactly one thing: **a write that would have escaped now refuses.**

~~**A second containment ceiling, recorded rather than taken (v2.186.0).** A path
through a **broken** symlink is judged on its spelling, because no platform can
resolve one. So a link inside the root pointing at a target that does not exist
YET would be followed out if that target were later created. This is
pre-existing and byte-identical before and after this release's guard rewrite —
verified by a 30-input differential probe. Closing it means refusing when the
canonicalized ancestor is ITSELF still a symlink, which is arguably just the
stated symlink policy made true; it is left undone because it is a NEW refusal
rule, it cannot be tested on Windows from this bench, and adding one to a
release that already lands twenty units is the scope mistake ledger 111 was held
back to avoid.~~

**The Windows half of this family was a live hole, found by CI (v2.186.0).**
`Containment.resolve` canonicalized the WHOLE target path, and on Windows
canonicalization cannot resolve a symlinked ancestor when the FINAL component
does not exist — so a not-yet-existing file behind a link inside the root came
back spelled as-is and passed containment. On POSIX the same call resolves it,
which is why every local run was green: *the platform was doing the work, not
the code.* That mattered most on the WRITE paths, where an absent leaf is the
normal case rather than an edge — `DockerRecipes`, `LearningSpace` and
`DocsStaging` all name files that do not exist yet. The guard now canonicalizes
the deepest EXISTING ancestor and re-appends the tail, so the answer no longer
depends on the leaf existing, and the test states exactly that as a
platform-independent property. The helper that created the symlinks was also
returning early instead of skipping, so the whole test body vanished under a
green tick on any platform that refuses them — the same defect as 115b's
`argvPinned`, in the test written to catch this one.

**CORRECTION (v2.187.0): the verdict below acquitted a FAMILY on one MEMBER's
measurement, and two escapes have since been found in the family it acquitted.**
It is struck through rather than deleted, for the same reason as the ceiling
above.

The measurement inside it is sound and still stands, exactly as far as it goes:
restoring the old `DebugEntries` code left the escape assertion PASSING, because
that guard canonicalised before deciding. That is a fact about `DebugEntries`.
What does not stand is the scope — *"what these leave … not an escape"* is a
verdict over every site in this entry, resting on one site answering one
question. It was already contradicted by the paragraph directly above it, in the
same release: the Windows half is called **a live hole** there, and what passed
containment through it was a not-yet-existing file behind a symlinked ancestor —
which is precisely the shape `DockerRecipes` writes. A file created outside the
project is an escape, not a TOCTOU-shaped residue. The dangling-link write
corrected at the top of this entry is the second one, on POSIX as well, reachable
with no waiting and no link ever resolving.

The honest verdict for this family is therefore **two escapes, both measured,
both now refused** — and the sentence below is its own best evidence for the
lesson: *"not believed" is a belief, and a belief written where a measurement
belongs will be read as a measurement.* A verdict must not outrun the scope of
what was measured; where it cannot cover the family, name the member that was
measured and stop there.

~~**Not believed exploitable today**, and that is measured for the one that
mattered most rather than assumed: restoring the old `DebugEntries` code, the
escape assertion still PASSED, because that guard canonicalised before deciding.
What these leave is the same TOCTOU-shaped residue — the check and the use naming
different paths — not an escape.~~

## Upstream — filed, not ours (added v2.156.0, the multi-session walk)

Carried here so a walk that meets it knows what it is looking at, not because
it is work this project owes. **Decided v2.186.0**: a patched copy of a
platform module would be a second home for platform code, which this repo
refuses on principle, so the only lever is the issue — and it is filed. The
entry stays until the fix lands upstream and the platform bump picks it up.

### 98. The platform's Breakpoints window throws on every repaint while a DAP session is stopped — UPSTREAM, filed
Found by the v2.156.0 walk, read from bytecode, not ours: in the RELEASE310
lsp-client, `breakpoints/BreakpointModel.getIconBase` (line 90) calls
`DAPStackTraceAnnotationHolder.contains(debugger.getCurrentLine(), bp.getLine())`
— a `Line` as the first argument — and `contains(Object, Line)` (line 102)
opens with `checkcast [Lorg/openide/text/Annotatable;`. Two platform classes
disagree about one parameter's type, so whenever the Breakpoints window paints
a breakpoint row while ANY DAP session is stopped (`getCurrentLine()` non-null),
the renderer throws `ClassCastException: EditorSupportLineSet$SupportLine
cannot be cast to [Lorg.openide.text.Annotatable;`, logged SEVERE once per
repaint (eight in a two-minute walk). Visible cost: the "breakpoint hit" icon
never paints (the plain one does — the rows list fine) and the status bar's
error badge lights. One session or ten, the same; unrelated to the proxy.
**Deferred**: the fix is a one-line change in NetBeans (`contains` should
accept the `Line`, or the model should pass the holder's annotations), which
belongs upstream; a patched copy of a platform module would be a second home
for platform code. Worth an Apache NetBeans issue with the two line numbers
above. Until then the walk law: an error badge that appears the moment the
Breakpoints window opens on a stopped session is this, not the debugger.
**Filed upstream 2026-09-15** as
[apache/netbeans#9621](https://github.com/apache/netbeans/issues/9621), in
their bug-report form with the two line numbers and the stack head.

## Open — deferred deliberately, with reasons (added v2.19.4, the deps split)

### 97. ~~The learning-space catalog speaks English in every translated build~~ — CLOSED v2.133.0

Photographed during the German walk that closed the dialog-button class: the
New Learning Space picker's chrome is German (`Lernen durch Tun — wählen Sie
eine Sprache, ein Framework oder eine Bibliothek:`, `benötigt npx — ✓
gefunden`, `Abbrechen`), and every one of the 93 entries inside it is
English — `Your First Web Page`, "Never written HTML before? Start here —
build a real page, see it in the browser, and change it live."

This is not the same class as the chrome. Those were keys in bundles; these
are **authored prose in a data file** (`learn-catalog.json`, plus whatever a
user drops in `~/.nmox/learn-catalog.d`), and each blurb is a sentence
someone wrote to persuade a learner. 93 titles + 93 blurbs × twelve
languages is 2,232 pieces of persuasion — a translator pass, not an author
with a dictionary (the ledger-89 rule, which was right about 72 values and
is more right about 2,232).

Two further reasons to decide rather than default:

- **The drop-in half has no home for a translation.** A user's own catalog
  file carries one `title` and one `blurb`. Giving the built-ins twelve
  languages while a drop-in has one means the picker mixes languages on the
  same list, which reads worse than a consistent English list — the same
  argument that held two thirds of a toolbar back in v2.101.1 until v2.102.0
  could do all of it.
- **The tutorials behind them are longer than the catalog.** Each space
  generates a `TUTORIAL.md`. Translating the picker and not the tutorial
  sends a German speaker from German prose into an English document at the
  exact moment they start learning.

The honest shape, when it is taken: a `blurb.<lang>` sibling in the catalog
schema so built-ins and drop-ins are described by the same mechanism, a
parity gate deriving its population from the catalog itself, and the
tutorials in the same pass or not at all.

**v2.133.0 took that shape, and re-decided the last clause.** The schema
gained `name.<lang>`, `blurb.<lang>` and `tutorial.<lang>` siblings — one
mechanism for built-ins and drop-ins alike, a language added by adding a
line, a catalogue written before this release parsing unchanged. 93 blurbs
× twelve languages are written (1,116 values), plus the three names that
were prose rather than technology names, plus the picker's grouping words
(four categories and thirty prose families × twelve, in a bundle beside the
picker that renders them — the v2.132.0 placement law; the fourteen
families that are NAMES carry no key and survive translation intact).
`LearningCatalogSpeaksTest` derives its population from the catalogue the
assembled cluster ships, so a space added tomorrow — or a fourteenth
language — fails the build until it speaks.

The tutorials did not ride along, and that is now a written decision rather
than a reason to hold everything. Measured: 130,863 characters of authored
English across the 93 spaces, about 1.57 million characters in twelve
languages. The argument that stopped v2.101.1 shipping two thirds of a
toolbar does not transfer, because the two halves are read at different
moments: the picker is a catalogue you scan to choose, the tutorial is a
document you open after choosing. A German reader now chooses in German and
then opens an English document — the same boundary every other IDE's docs
have — instead of never seeing German at all. **A surface with nowhere to
put a translation is unfinished; a surface with the slot open and the size
written down is a decision.** The slot is `tutorial.<lang>`, it is read by
the same parser, and a drop-in author can fill it today.

### 96. ~~The first-launch surface~~ — CLOSED: (a) v2.118.0, (b)+(c) v2.184.0

Three things the first-time walk measured but did not change on its own,
because each reverses a decision the owner made by name. Numbers first, so
the call could be made on evidence rather than taste. David read them and
took (a) the same day; (b) and (c) stand as recorded.

**a. Thirteen windows open before the user has done anything — CLOSED
(David's call, same day).** Ten in the editor area (Welcome, Task Rack, DB
Studio, Contract Studio, Infra Designer, API Studio, Browser, IRC, Task
Board, Docker Panel) and three docked (Project Studio, Workbench, NPM
Explorer). Opening an ordinary Node/Express project, **four of the ten were
for technologies the project cannot use** — DB Studio with no database,
Contract Studio announcing "0 contract artifacts" for a bakery API, the
Infra Designer, the Docker Panel with no Dockerfile — a fifth was a chat
client, and a sixth an empty kanban board whose first touch writes
`.nmoxtasks.json` into someone else's repository. They consumed 56% of the
tab strip at the forge's 1600 px window before a single file was opened,
and the editor tab for the file the user came to read arrived eleventh.

The counter-argument was on the record: v1.29.0 chose "every major surface
one click away from minute one", and `DiscoveryTabsGateTest` pinned the
Browser and IRC as *"David's call"*. What settled it was that **discovery
already has three surfaces that cost nothing** — the Welcome's TOOLING
column lists every window with its chord, on screen at first launch; the
Window menu lists them again; the ⌥⌘ chords open them directly. The tab
strip was the fourth copy, and the only one with a price.

Seven closed: DB Studio, Contract Studio, Infra Designer, API Studio, IRC,
Task Board, Docker Panel. A first launch is Welcome → Task Rack → Browser,
plus the three docked panes. The Browser stayed because a Run arms
OpenOnServe and the served page lands there. `openAtStartup` seeds only a
userdir with no saved layout, so no existing install's arrangement moved.

`FirstLaunchWindowsLedgerTest` now derives the population from every
`@TopComponent.Registration` in the product's sources: a new window fails
the build until it states, with a reason, whether a newcomer meets it, and
a second assertion pins the editor strip at exactly three. The decision is
no longer whatever each window chose on the day it was written.

**b. ~~The in-app Browser's bare home is a news site~~ — DECIDED and CLOSED
v2.184.0.** Replaced with a local start page. The principle settles it
without needing a preference: an IDE should not make an outbound request the
user did not ask for, and opening a pane to look at your OWN running app is
about as clear a case as there is. The request is also a small disclosure —
it tells someone else's server that this machine started an IDE, and when.
`StartPage` is built in-process, rendered through `loadContent` so there is
no temp file and no misleading address bar, translated like any chrome, and
`StartPageTest` holds what "fetches nothing" means: no absolute or
protocol-relative URL anywhere in the document, and no remote address left
in the component to fall back to. Nothing else moved — a live serving still
wins, and SCOPE- or Run-routed opens still land on their own URL. The
original text follows.

**b (the original entry). The in-app Browser's bare home is a news site.** With nothing serving,
`⌥⌘4` loads `https://news.ycombinator.com/` and the tab renames itself
"Hacker News" — an outbound request and a third-party page inside a work
IDE, sitting between API Studio and IRC in the tab strip. The logic is
already half right (a live serving wins, v1.204.0/v1.212.0); only the
no-serving case is a stranger's website. A local start page naming the
project's servings would be the honest empty state. Deferred: HOME_URL is
recorded as "David's pick".

**c. ~~The Tools menu's two NMOX groups are split by seven platform rows~~ —
DECIDED and CLOSED v2.184.0, and the entry was wrong about the count.**

Read out of the assembled cluster's own layers rather than from memory,
there is exactly ONE platform row between the two groups — `ToolsAction` at
100 — not seven. The seven (Variables, Libraries, Server Manager, Cloud
Manager, Templates, XML Catalog) come AFTER our second group, past a
separator. The entry also never mentioned a THIRD NMOX row: Language Servers
at 1450.

The deferral's reason has expired. It was "repositioning into the platform's
own range is how v2.104.0 found a real collision" — and what v2.104.0 built
in response was `LayerPositionCensusTest`, which now reads the platform, ide,
java and extra clusters for every folder we write into. The risk that
justified waiting is the thing that is now gated: a collision fails the
build. The capture family moved to 96–99 (free across the whole assembled
cluster, checked), leaving one contiguous block at 90–99 ahead of the
platform's row.

**Language Servers stays at 1450, deliberately.** Grouping by author would
put a diagnostics row among screenshot actions; grouping by FUNCTION puts it
beside Plugin Manager, where both answer "what is installed". The complaint
was never really that two groups had one author — it was that a family had
been split by drift. That is fixed; this one is not drift.


### 87. Two stop registries, two populations — BLESSED (2026-09-05, v2.72.0; amended v2.74.0: the ■ is TOTAL)

*Amendment (v2.74.0):* the rack's device runs joined `LiveRuns` too —
every `RackDevice.exec` registers under the device's title and an
outside stop routes through `CommandDevice.stopByUser` so the verdict
reads STOPPED. "Stop every running command" now means every one; the
faceplate STOP and the rack's Stop All stay. The platform's Run menu
population is unchanged (project actions only). The ledger test's
RackDevice exemption is withdrawn.

The toolbar ■ stops everything registered with `core.spi.LiveRuns`
(the ▶'s runs, NPM Explorer scripts, Focused Test / Tests-window runs,
`ng generate`, the setup installs, the language-server installer;
LiveRunsLedgerTest keeps the population complete). The platform's own
**Run ▸ Stop Build/Run** lists only `BuildExecutionSupport` items —
the ▶'s runs and the NPM lane — because that menu's contract is
PROJECT ACTIONS with a Repeat, and an install or a schematic is neither.
The asymmetry is deliberate: the ■ is the product's stop, the menu is
the platform's, and a run that belongs on both is registered on both
(before the spawn, v2.71.0). Likewise the Focused Test lane keeps ONE
"Focused Test" output tab while the ▶ and the NPM lane name tabs per
run: a test runner's tab is a place you return to, a dev server's tab
is the run's own.

### 86a. ~~Apple Developer ID + notarization~~ — CLOSED v2.188.4, shipped in v3.0.0

**Bought and proven 2026-09-20.** David enrolled (Individual, Team
`GVEU23Q6RB`) and set five repository secrets; **no code change turned the lane
on**. Verified on the published artifact rather than inferred from the lane's
design: `spctl --assess` answers **accepted, source=Notarized Developer ID** for
both the DMG and the app, `stapler validate` passes on both, the app carries
`flags=0x10000(runtime)`, the JVM binary carries all three entitlements, and the
app boots `RC=0` with zero SEVERE.

**It took five tags to get there, and every failure was a real defect in a lane
that had never executed** — recorded because the pattern matters more than the
fixes: AMFI rejects the XML comments the entitlements plist carries by house law
(and `plutil -lint` calls the file fine); `notarytool submit --wait` **exits 0 on
a rejection**, so the guard never fired and the run died two steps later in
`stapler`; making the clusters read-only before signing blocked `codesign`, which
writes *into* the binaries; and Apple's own log finally named ten Mach-O
libraries inside five jars that `codesign` can never reach. A scan of mine had
reported ZERO of those, because `for j in $(find …)` word-splits on the space in
`NMOX Studio.app`.

**The in-place updater would have unsigned it.** v1.298.0 guessed in a
parenthetical that `/Applications` would not be writable; measured, it is (owned
by whoever dragged the app there), so the updater wrote inside the bundle. A/B on
a real 2.187.0 → 2.187.1 update: writable cluster → 1,068 files inside the bundle
and `codesign --verify` **exit 1**; read-only → 0 inside, 955 jars in the
USERDIR, boot RC=0 at 2.187.1 while the bundle stayed 2.187.0, `codesign`
**exit 0**. The signed path now drops write permission after sealing.

### 86b. Windows Authenticode — a purchase; decided 3.5.12: not now

**Decided (2026-10-02): not purchased now.** The lane is written, gated and
inert without its secrets. Authenticode buys less than notarization did
(SmartScreen softens with reputation; it does not refuse the way Gatekeeper
did), no Windows user has reported the warning as a blocker, and the
individual path needs a US or Canadian legal identity on an Azure billing
account — a purchase and an identity, as 86 said. What reopens this is a
Windows user blocked by SmartScreen, or a budget that names it. The
original notes follow.


Microsoft **renamed Trusted Signing to Artifact Signing**
(<https://learn.microsoft.com/en-us/azure/artifact-signing/quickstart>). Before
paying, note what the current docs require for the individual path: Public Trust
for **individuals is US/Canada only**, the Azure **billing account must be
Account Type = Individual** with legal name and address matching the
government-issued ID, the *Artifact Signing Identity Verifier* role is needed,
and `Microsoft.CodeSigning` must be registered on the subscription. Our earlier
worry about a three-year-history requirement does **not** appear there for
individuals. The lane is written and gated; `packaging/windows/authenticode-sign.ps1`
pins the NuGet client at 1.0.60 against a current 1.0.95 and should be bumped
with the first real run. Authenticode buys less than notarization did —
SmartScreen softens as reputation accrues rather than flipping a refusal.

### 86. ~~Official release signing — a v3.0 milestone~~ — macOS CLOSED; see 86a/86b (David's decision, 2026-08-27)

**Re-read v2.184.0 during the senior pass and deliberately NOT decided.**
This is not engineering debt with a deferred answer; it is a purchase and an
identity. Apple Developer ID costs about $99 a year and requires David to
enrol personally, and Windows Authenticode is a monthly subscription — no
principle about code quality settles whether to spend someone else's money
or use their legal identity. The engineering half is already done and
waiting: NBM signing rides a secrets-gated release profile (v2.42.0), the
certificate ships in-product at TRUST level (v2.43.0), and the release lane
publishes a GPG-signed SHA256SUMS pair. If the accounts appear, the lane
takes them; until then the self-signed chain is a deliberate position, not a
gap. The entry stays open because the decision is outstanding, not because
the work is.

Until v3.0, the trust chain is deliberately SELF-SIGNED (v2.42.0):
every module NBM jarsigner-signed with a self-signed 4096-bit RSA
keystore, and every release carrying a GPG-signed SHA256SUMS manifest
(key + certificate published in the repo-root KEYS file; private
material keychain-only + repo secrets). What v3.0 buys, in order of
user-visible weight:

- **Apple Developer ID + notarization** (~$99/yr, requires David to
  enroll): deletes the cask's consented quarantine-clear entirely.
  Upstream NetBeans does this manually per release with the ASF's
  Developer ID (altool-era steps in their wiki); ours should ride the
  release lane via secrets instead. JVM apps need hardened-runtime
  entitlements (JIT, unsigned executable memory) — the one fiddly part.
- **Windows Authenticode** (Azure Trusted Signing ~$10/mo): signs the
  .exe launchers + installer.
- ~~NBM TRUSTED bless~~ — DELIVERED v2.43.0: recon found the
  platform SPI (KeyStoreProvider, Lookup-collected, TrustLevel.TRUST
  for exact-cert trust; Utilities.verifyCertificates consumes it) and
  NmoxTrustedCerts now ships the certificate in-product,
  KEYS-parity-gated. ~~Remainder: the GUI TRUSTED label observed on the
  first post-2.43.0 update walk.~~ CLOSED v2.154.0: there is no label to
  photograph — the Plugin Installer's `InstallStep` opens its *Verify
  Certificate* panel only for plugins that are NOT `isTrusted`. The platform's
  own decision (`Utilities.verifyCertificates`, which `verifyNbm` feeds) run on
  the published 2.153.1 core NBM with a portable's cluster on the classpath:
  1 TRUST certificate, 1 signer, **TRUSTED**; the no-certificate control says
  SIGNATURE_UNVERIFIED. `scripts/nbm-trust-probe.sh <tag>` repeats it for any
  release.

### 94. macOS cannot set the app's language, and saying it could would be a lie — DECIDED: won't do (v2.186.0)

Measured 2026-09-10 while looking for the last monolingual surfaces. The
bundle's `Info.plist` carries no `CFBundleLocalizations`, so macOS treats
NMOX Studio as an English-only application and it does not appear under
**System Settings ▸ General ▸ Language & Region ▸ Applications**.

The tempting fix is to declare the key. **Do not** — it would advertise a
control that does nothing.

The probe, kept because the conclusion is not obvious: a minimal `.app`
bundle declaring `CFBundleLocalizations` for `en`/`uk`/`de`, whose executable
is a shell script that execs `java` exactly the way our launcher does, was
given a per-app language the way System Settings sets one:

```
defaults write org.nmox.locprobe AppleLanguages -array uk
open -W Probe.app
```

The JVM reported `Locale.getDefault() = en_US`, `user.language = en` — with
and without the preference set, byte-identical. macOS passes the choice as
an `-AppleLanguages` argument to the bundle's own executable and exposes it
through that application's `CFPreferences`; a shell wrapper drops the
argument, and the `java` child process is a different application as far as
`CFPreferences` is concerned. Declaring the key would put a language menu in
System Settings that the IDE ignores.

**What closing it would take**, if anyone wants it: the launcher reads the
per-app preference itself and translates it into the `--locale` the platform
already understands — `defaults read org.nmox.studio AppleLanguages`, first
entry, accepted only when it names one of `UiLocale.SUPPORTED`, and only when
the user has NOT pinned a language in Options (the conf block must keep
winning; an explicit choice outranks an ambient one). It is macOS-only, it is
shell-quoting-sensitive in a launcher that already sources a conf, and the
product already offers the same control in Options with a live switch — so
the value is convenience, not capability.

**Decided v2.186.0: won't do, and the reason is a house law rather than
effort.** Closing it means the launcher reading an AMBIENT preference for a
fact that already has one explicit home with a live switch — Options ▸
General ▸ Language, which since v2.103.0 applies without a restart. A second
home for one fact is the exact defect v2.131.0 and v2.136.0 each spent a
release removing, and this one would be the worse kind: the two homes could
disagree, so the rule "an explicit choice outranks an ambient one" would have
to be written, tested and kept true forever. The gain on the other side of
that is a language menu in System Settings for a control the product already
offers, on one operating system.

The cost is also badly placed. The change lands in the launcher's conf
sourcing, which is the highest blast radius in the product: the Windows `.exe`
GREPS that file instead of sourcing it, so two assignments have no defined
winner (v1.256.0), and the same release watched a `sed` rewrite the
explanatory comment beside the line it was editing and ship prose that
contradicted its own code. A convenience feature does not buy a change there.

The measurement is kept, because it is the part with lasting value: it stops
the next author adding the plist key on the reasonable-sounding assumption
that it works. A comment sits at the `Info.plist` heredoc in
`packaging/macos/build-dmg.sh` pointing here. Revisit only if macOS gains a
way to pass the choice to a JVM child process, which is the thing that is
actually missing.

### 90. ~~The platform toolbar is English in every translated build~~ — CLOSED v2.102.0

Found by walking shipped 2.101.0 in Ukrainian and read out of the main
window's accessibility tree: our own actions were translated, the
platform's toolbar buttons were not — `&New File...`, `Save &All`,
`&Run Main Project`, `Profile the Application`.

**This entry's first version was wrong, and the way it was wrong is the
point.** It claimed the four Main Project verbs were "composed at runtime"
and existed in no bundle, so only eight of twelve could be overlaid — and
concluded that two thirds of a toolbar reads worse than a consistent one.
Every part of that was reasoning built on a search that had not been
finished. The keys exist:

```
LBL_RunMainProjectAction_Name = &Run {0,choice,-1#Main Project|0#Project|1#Project ({1})|1<{0} Projects}
```

The composition lives INSIDE the value, which an overlay replaces
wholesale. The earlier search missed them because it filtered values to
under sixty characters and these are longer. **A search with a filter in
it has not proved an absence** — and a conclusion resting on one is an
argument, not a finding. The pattern to watch for: when the reasoning
sounds principled and the measurement was cheap to redo, redo the
measurement.

**Closed:** 144 overlay values across five platform jars in twelve
languages, plus Save All in three more. Eleven of the twelve toolbar
controls now speak the user's language, verified by relaunching and
reading the accessibility tree, not by inspecting the files:
`&Створити файл...`, `Зберегти &все`, `&Скасувати`, `&Повернути`,
`&Зібрати головний проєкт`, `&Очистити та зібрати головний проєкт`,
`&Запустити головний проєкт`, `&Налагодити головний проєкт`,
`Профілювати застосунок`. The verbs are taken from the menu overlays we
already ship, so the toolbar and the menu agree. Slavic carries the extra
2/5 branches; the platform's own `-1` branch — what a fresh start shows —
is the one that used to read English.

**The walk found the second mistake too.** `Save &All` did not change on
the first pass, because the overlay went to `versioning-util`'s
`LBL_SaveAll`, which belongs to a diff dialog. Four jars hold that string;
all three plausible ones are overlaid now.

**The honest remainder, this time actually measured:** the toolbar's
project-configuration combo still reads `Set Project Configuration`. That
string is absent from *every entry of every one of the 520 jars* — not
just the properties files, and not filtered by length — so it is built
programmatically and no overlay can reach it. One control.

### 89. ~~The ■ tooltip and its status line are English in every language~~ — CLOSED v2.101.0

Closed the day it was opened, on David's call: *don't half-do things.*

The rendering left `core.spi` entirely. A pure core has no bundle and can
have none — it is the seam every module depends on, below the UI — so a
sentence written there is a sentence no translation can reach. `LiveRuns`
returns the data now and `tools.npm.StopRunText` renders it, which is the
house pattern already written down: **the law is the string that reaches
the label.**

Six keys, twelve languages, 72 values. What made that defensible without a
translator pass, where v2.99.0 and v2.100.0 had drawn the line, is that
almost none of it was new prose: `CTL_StopRun` already carried the singular
sentence in every language, `LiveRunSearchProvider_stopped` already carried
"Stopped: {0}", the NPM marker carried the "running" verb, and v2.100.0 had
just landed each language's word for "since". Only "nothing is running" and
the plural noun were authored, and both are built from vocabulary sitting
in the same bundles.

The plural is real, not imitated. Polish, Russian and Ukrainian inflect
across 1 / 2–4 / 5+ and carry the four-branch `choice` this codebase uses
everywhere (`Zatrzymaj 3 działające polecenia` → `Zatrzymaj 5 działających
poleceń`); Indonesian, Filipino, Vietnamese and Chinese say the same words
in every branch, on purpose.

**The gate is upstream of the sink, because that is where this class
lives.** `ChromeLiteralRatchetTest` watches literals AT a Swing sink and
could never have seen these — they were two modules away inside a helper
and arrived at the sink as a variable. `SpiHoldsNoProseTest` bans sentences
from `core.spi` at all, wherever they were headed, with exactly one blessed
exception written down: KVASIR's neutral default question is the payload of
a request, not chrome.

**Two lessons, both from mutants that survived.** The plural assertion
first asked whether `2 działające polecenia` equals `5 działające
polecenia` — never true, because the digit differs — so Polish could have
stopped inflecting and the test would have passed; it normalises the digit
and compares the words now. And the incremental-build trap: `tools.npm`
keeps a hand-written `Bundle.properties`, the annotation processor MERGES
into it at compile time, and a bare `mvn test` re-copies the hand file
without recompiling — so a mutation proof in this package must run `clean`
or it measures the copy, not the code.

*The original entry, kept as the diagnosis it was:*

Found while closing 88 (v2.100.0), by reading the same call site one layer
out. `core.spi.LiveRuns` does not just leak a word — `tooltip(List<Run>)`
and `stoppedMessage(List<Run>)` assemble whole English sentences in a pure
core and hand them straight to a Swing sink: "Stop the running command: ",
"Stop 3 running commands: ", "Stop Running Command — nothing is running",
"Nothing is running", "Stopped: ". `StopRunAction` sets the first as the
toolbar ■'s `SHORT_DESCRIPTION` and the second on the status line, so a
Ukrainian user hovering the ■ reads English, in a build where every bundle
is complete.

Not taken inside v2.100.0, and the reason is the boundary that release was
about. Ledger 88 was a preposition per language inserted into a phrase a
translator had already written — grounded in reviewed vocabulary. This is
roughly six new keys carrying real sentences, ~72 values, and plural forms
(«Stop {0} running commands» inflects in Polish, Russian and Ukrainian and
does not exist in Indonesian, Filipino, Vietnamese or Chinese — the
v2.99.0 plural rules apply). That wants a translator pass, not an author
with a dictionary. *(Closed the same day: the vocabulary turned out to be
already in the bundles — see the close above.)*

The shape of the fix is known: the pure core returns the DATA (the runs and
their times) and the consumer renders with its own bundle, which is the
house pattern everywhere else — the law is the string that reaches the
label. `ChromeLiteralRatchetTest` now sees the `putValue` sink, so a
regression here is caught the moment the prose moves to a literal; what it
still cannot see is prose assembled in a helper, which is what this is.

### 88. ~~An English word reaches every translated build through an ARGUMENT~~ — CLOSED v2.100.0

`LiveRuns.since()` is gone; `sinceTime()` returns the bare `HH:mm` and the
word that introduces it lives in each language's own key. Twelve languages
read correctly, and the fix is gated three ways: the time is data
(`LiveRunsTest.sinceTimeIsDataNotProse`, over four zones and every hour),
no production source can call the prose form again, and each language's
value must carry its own reviewed since-word
(`BundleArgumentIsDataTest`). All four mutants die by name.

**What the closing found that the opening did not.** Hindi was not just
also-broken — it was broken the OTHER way. Its translator had already read
`{0}` as a bare time and supplied the postposition (`{0} से चल रहा है`), so
Hindi rendered the preposition twice («since 14:32 से चल रहा है») while the
other eleven rendered an English word. The two halves of one ambiguity, in
one key, shipped together for seven releases. **When translators disagree
about what an argument is, the code never told them** — and the answer is
always that an argument is data.

The class remains worth watching: prose assembled in a helper and handed to
a sink is invisible to a gate that reads literals at the sink. Ledger 89 is
the standing instance.

*The original entry (v2.99.0), kept as the diagnosis it was:*

Found by a Chinese translator agent reading the call site rather than the
string (v2.99.0). `core.spi.LiveRuns.since(id)` returns the literal
`"since " + HH:mm`, and three user-visible surfaces splice that whole
phrase in as `{0}`: the Workbench's RUNNING row
(`WorkbenchRunning_runningSince=running {0}`), the ⌘I live-run result
(`LiveRunSearchProvider_stop`), and the NPM Explorer's marker — plus,
the closing found, the served row's address suffix and the agent-facing
`live_runs` JSON field. So a
Ukrainian, Chinese or Polish user reads «виконується since 14:32»,
「正在运行 since 14:32」, "działa since 14:32". Shipped since v2.73.0 and
invisible to every gate here, because the bundles are all correct — the
English enters BELOW them, as data.

The fix is small but crosses twelve languages: add `LiveRuns.sinceTime`
returning the bare `HH:mm`, move the word "since" into each of the three
keys' English text, and have the translators supply the three phrases per
language. Deliberately NOT done inside v2.99.0: authoring 36 strings in
languages without a translator pass would be exactly the shortcut this
arc has avoided. It is its own unit, and the fourth member of the
argument-carries-untranslated-text class worth a gate — any string handed
to a bundle as `{0}` should be data (a name, a path, a number), never
prose.

### 85. ~~IDE string localization — English by construction~~ — OPENED as the l10n arc, v2.97.0

v2.98.0 (2026-09-08) added UKRAINIAN as the seventh language on the road
v2.97.0 built: one entry in `UiLocale.SUPPORTED`, one in the parity gate's
locale list, 2,830 translated keys across the same 71 packages, and a
seventh set of branding+locale overlays for the platform menu bar. The
cost of a language is now the translation and nothing else — which was
the point of the mechanism. Ukrainian also closed the MessageFormat
apostrophe hazard by construction: its values use `’` (U+2019), correct
typography and inert to the format parser.

v2.97.0 (2026-09-07, David's ask: EN/FR/RU/HI/ES/DE) shipped the
mechanism and the first tranche: Options ▸ General ▸ Language writes a
shell-safe `--locale` block into the per-user launcher conf (restart to
apply), the product's own chrome strings moved into NetBeans bundles
with five translations each, the platform's top-menu names localized
through branding+locale overlay jars, and `LocaleBundleParityTest`
holding the assembled cluster to five-locale parity. STILL OPEN, by
decision: the rack faceplate vocabulary (GO/STOP/EXPLAIN, knob names,
LCD lines) stays English — the hardware panel, sized by the fit law;
and every platform string beyond the top menus stays English until the
community bundles for these languages exist. Windows launcher reading of
the userdir conf is unverified — still true at v2.98.0, and the same
remainder now applies to Ukrainian. The original measurement follows.


Measured v2.37.5 (the i18n pass): 51 of 697 main-source files touch
Bundle/@Messages — mostly action display names the platform
registration requires — and every dialog, status line, and report
string is an English literal. The shipped platform cluster carries no
non-English locale bundles either, so module-side externalization
alone would produce a mixed-language UI. Full l10n = externalize
~650 files' strings + platform locale bundles + a translation
pipeline: a dossier-first project on the RELEASE310 model, not a
sweep. What v2.37.5 DID ship is the half with defects in it: the
Turkish-I sweep (55 bare case-folds → Locale.ROOT,
CaseFoldLocaleGateTest the law) — matching now works for every user
regardless of their locale, even though the words stay English.

### 84. ~~The NetBeans Platform upgrade (RELEASE300 → RELEASE310+)~~ — CLOSED v2.35.0 (shipped, boundary observed v2.35.1)

Dependabot's 2026-08-20 grouped PR carried netbeans.version
RELEASE300→RELEASE310 beside routine junit/org.json/mongodb bumps —
refused structurally (the v1.243.0 OpenJFX class, platform-sized):
the release assembles the ENTIRE platform cluster at this version,
and the codebase carries decompiled-behavior assumptions pinned
against RELEASE300 jars: LSPBindings' instance-keyed server reuse +
MultiMime registration semantics (ledger 83, v2.19.0/v2.19.1), the
rename refactoring collecting every binding's edits (ledger 81), the
autoupdate catalog's pre-redirect URL resolution (v1.51.0),
FileElement$Type.accept mime-resolver composition (v1.217.0), the
LanguageIdResolver fallback (v1.218.0). The upgrade is a dossier-first
project on the JDK-25 model (v1.250.0): re-read each decompiled
assumption against the new jars, recompile + full verify, boot laws,
browser + update-center + toolchain gauntlets, then David's call.
dependabot.yml now ignores org.netbeans.{api,modules,cluster} with
the reason written in place, so the group PR stays mergeable without
smuggling the platform. The measured half is DONE same-day
(docs/engineering/release310-dossier.md, v2.19.6): all four decompiled
assumptions byte-identical 300→310, artifacts on Central, full reactor
test-compile AND full verify GREEN under -Dnetbeans.version=RELEASE310
with every floor holding. The runtime probe (same day)
came back RED: the assembled RELEASE310 app fails to start
org.eclipse.jgit under Netigso (identical bundle bytes, identical
cluster census — the host regressed) and wedges before module
turn-on. Root-caused same day (v2.21.6): the host was innocent —
jgit's org.slf4j [1.7.0,3.0.0) OSGi import lost its provider to a
cluster-placement change (slf4j-api stopped being auto-wrapped as a
bundle); one explicit application-pom dependency pins the placement
and the 310 assembly boots clean. GO-READY; remaining gauntlets ride
the bump PR. CLOSED by v2.35.0 (David's GO, 2026-08-23): property
flipped, full verify green, and every dossier GO item measured on the
assembled RELEASE310 app - boot laws (6s, 0 spawns, 0 SEVERE), the
browser gauntlet (https + plain-http + DevTools DOM on FX 26), all
nine chords, the update-site dry run (11 NBMs), the example SPI
plugin against the new core. The update boundary measured: 2.35.0
modules carry RELEASE310 dependency floors one spec above what a
2.34.5 cluster provides, so older installs are held back honestly
(refuse-by-range, v1.47.0) and cross via installers per the v1.256.0
timing law. The boundary OBSERVED post-tag (v2.35.1): a stock 2.34.5
against the real 2.35.0 catalog — the Plugin Manager OFFERS all 11
pre-checked, and the Plugin Installer wizard then names the exact
missing platform specs ("Utilities API >= 9.42 but only 9.41 was
found") and refuses to advance (three Next activations + Return, no
state change, nothing downloaded, jars byte-identical, 0 SEVERE) —
the graceful hold, measured not assumed. CAVEAT: the headless
`--modules --update-all` CLI does NOT run that check — it installed
all 11 in place and every product module then failed enable (the
refuse-by-range cascade), originals in update/backup. The gauntlet
law: never script --update-all across a platform boundary.

## Closed — every item here was delivered (added v1.356.0, the toolchain walks)

### 83. ~~One LSP server process per mime per project~~ — CLOSED v2.19.0 (the senior-RCP pass)

The v1.356.0 measurement (two `deno lsp` for one .ts+.js workspace;
two typescript-language-server in any mixed JS/TS project; two
ngserver in an Angular project with a component and its template open)
is fixed with the platform's OWN seam, found by the recon this entry
demanded: `MultiMimeLanguageServerProvider` (in our RELEASE300
lsp-client) makes `LSPBindings.buildBindings` file a started server
under EVERY declared mime, so the second mime reuses the live
bindings. The recon's two decisive facts, from the platform source:

- **Teardown fear unfounded**: shutdown is GC-driven (`LSPReference`
  on the active reference queue) behind a 10-minute keep-alive — NOT
  editor-close based. Sharing across mimes is what the mechanism is
  for.
- **The trap is instance identity**: the reuse map is keyed by
  provider INSTANCE, and a class-level `@MimeRegistration` puts one
  `.instance` file in each mime folder — each instantiated separately,
  so the second mime presents a different instance and a second server
  starts anyway. The cure: registrations moved to static SINGLETON
  FACTORY methods (`methodvalue` in the generated layer), so every
  mime folder resolves the same object. `MultiMimeSingletonGateTest`
  pins both laws against the generated layer (parity: registrations ==
  `getMimeTypes()`; no class-instance backdoor), mutation-proven.

Converted: DenoServer, EslintServer, StylelintServer (5 mimes),
AngularServer, ClangdServer. The tsserver pair is the interesting one:
its ts/js split is workspace-CONDITIONAL (ledger 81 — ngserver alone
owns .ts in Angular workspaces while .js keeps tsserver) and
`getMimeTypes()` is static, so a naive merge would rebind tsserver
beside ngserver — the proven double-rename. The pair now partitions by
WORKSPACE KIND instead of mime: `TypeScriptServer` (multi-mime ts+js,
starts only in plain workspaces — one shared process) and
`AngularJavaScriptTsServer` (single-mime js, Angular workspaces only);
exactly one returns non-null for any (workspace, mime), pinned by
`TsServerAngularSuppressionTest`. The same-night review (v2.19.1)
found the conversion had missed CssServer (three-mime class
registration) because the gate checked the MECHANISM (classes
implementing MultiMime) instead of the OUTCOME (any multi-mime
registration in the generated layer) — the gate now derives its
population from the layer itself, failing-first proven.

## Closed — every item here was delivered (added v1.283.0, the Task Rack walk)

### 76. ~~Tooltips never reach an LCD on a rack faceplate~~ — CLOSED 2026-08-11 (the bisect with David)
The bug was in the VERDICT, not the code. A property-gated probe
(`-Dnmox.tooltip.probe`) in the running app, with David at a real
mouse, traced every link live: `addNotify` registration ✓, mouse
events delivered to the LCD ✓, `ToolTipManager` querying
`getToolTipText(MouseEvent)` and receiving the full non-null string on
thirteen consecutive moves ✓ — and the tip window SHOWED ✓ (David's
eyes). The tooltip has worked at least since v1.283.0's registration
fix. Three live checks said "never fires" because of two compounding
observation failures:

- **Synthesized hovers can never see a tooltip.** `ToolTipManager`
  restarts its 750 ms timer on every `mouseMoved`; a tip appears only
  after the pointer holds completely still. Automation that glides and
  clicks never dwells. (The recipe that CAN verify tooltips from
  automation: one move onto the target, then wait > 750 ms without
  moving.)
- **The tip was camouflaged.** The LAF's default tooltip is near-black
  with plain text — over the rack's near-black faceplate it is
  functionally invisible, so even human spot-checks looked through it.

The second failure was the real product defect, and it is fixed:
`RackStyle.phosphorTip` styles rack tips like the LCDs they sit beside
(phosphor green on glass black, visible bezel line, LCD font), wired
via `createToolTip()` on `LcdDisplay`, `RackButton`, and `RackDevice`
only — never through `UIManager`, which would restyle the whole IDE.
Seam + wiring pinned by `PhosphorTipTest` (the v1.321.0 two-proof
law).

### 79. CLOSED same day — ngserver never attempted because the file's OWNER project is src/ (the v1.223.0 class)
The ALS gauntlet on ~/NMOX/ngdemo found the whole chain silently inert:
across three sessions (incl. fresh JVMs), on both text/typescript and
text/x-ng-template panes, with EVERY externally-checkable precondition
met — angular.json present, workspace trusted (Run spawns with no
prompt), typescript/lib/tsserverlibrary.js present, and (after install)
node_modules/.bin/ngserver executable — no ngserver process ever
started, no "intelligence unavailable" notification fired, and the log
carries no LSP attempt. typescript-language-server started fine in the
same sessions, so the provider chain itself runs. Consequences: the
one-click install NOTIFICATION entry point can never fire for ngserver
(the Tools ▸ Language Servers panel path works — live-proven installing
@angular/language-server@18.1.2 into the project, trust-gated, exit 0),
and Refactor ▸ Rename over ngserver is untestable. Template
intelligence was last live-proven in v1.218.0. Next step is a
property-gated probe bisect of AngularServer.startServer's five decline
points in a dev build — external observation is exhausted.
RESOLUTION (same day, one probe round): projectDir(lookup) returns the
file's OWNER project — and Angular's src/index.html is a STATIC-kind
manifest, so that owner is ngdemo/src, where src/angular.json does not
exist → silent decline (the v1.223.0 class, second consumer). Fix:
AngularServer resolves the workspace by walking UP for angular.json
itself (angularRootAbove, the v1.223.0 cure). Live-proven post-fix:
ngserver started with the project's own probe locations, and the
platform rename dialog reached the TEMPLATE ({{ title }} → {{ heading }}
rewritten across files). The property-gated -Dnmox.ng.probe probes stay.

### 81. CLOSED v1.349.0 — LSP rename double-apply: ngserver owns text/typescript in Angular workspaces
With tsserver AND ngserver both bound to text/typescript, Refactor ▸
Rename (⌃R) collected BOTH servers' edit sets and applied both: the
class declaration became `headingheading` while the template usage
(ngserver's edit alone) renamed correctly. CLOSED the structural way:
the "filter rename capability" option was BUILT and REFUTED live — a
stream filter that verifiably stripped tsserver's renameProvider from
its initialize response changed nothing, because the platform's
RenameRefactoringPlugin queries EVERY binding on the mime with an
always-true capability predicate (decompiled: lambda$prepare$6 is
iconst_1; ireturn — renameProvider never consulted). The only lever
the platform leaves is WHICH servers are bound, so tsserver now yields
text/typescript to ngserver in Angular workspaces (ngserver wraps the
TypeScript language service; .ts intelligence stays) while plain .js
keeps its own unsuppressed registration. Live-proven: title→heading
applied ONCE at the declaration, {{ title }} rewritten in the
template; TsServerAngularSuppressionTest gates it, mutation-proven.

### 80. ~~Popup position 95 collision on ng-template panes~~ — CLOSED v2.36.4 (structurally)
The recorded pair had already been moved (goto-component sits at 96
with the ledger comment), but the class was alive: the new
PopupPositionUniquenessTest — derived from the GENERATED layer, the
v2.19.1 outcome-gate idiom — named FIVE collisions on its first run,
all Emmet's popupPosition 95 against the v1.313 switcher's 95 across
x-ng-template/typescript/css/scss/less. Emmet moved to 94 everywhere;
any future collision fails the build, not the boot log.

### 77. CLOSED v1.349.0 — the bisect: content-resolved panes never existed
A file claimed by the PROGRAMMATIC NgTemplateContentResolver (suffixless
`usage.html`) gets text/x-ng-template for LEXING — the Angular grammar
paints — but its editor pane does not dispatch the mime's Keybindings:
⌥⌘E and ⌥⌘B are dead there, while the SAME chords in the SAME session
work on a declaratively-resolved `.component.html` pane (differential
proven live, both directions). Suffixless templates therefore have
colors and completion but not chord gestures. Suspected split-brain
between the document's lexer mime and the editor-kit/keybinding mime
for .instance-resolved files; needs a dedicated bisect of the platform's
kit-selection path. The popup-menu entries still work everywhere.
The bisect landed at the bytecode: MIMESupport$CachedFileObject.
getResolvers() builds its chain as declarativeResolvers() FIRST — a
walk of Services/MIMEResolver taking only .xml children — then appends
Lookup-provided instances, so the platform's declarative ext=html
claim answers before ANY .instance resolver regardless of its position
attribute (position orders only within the declarative group). The
programmatic resolver never won in any session; the "session
dependence" was misattributed observation. Reproduced deterministically
(usage.html = plain html in a fresh dev userdir, unchanged after
touch+reopen). The keybinding half is therefore moot — no
content-resolved pane can exist. The inert resolver is deleted with a
tombstone gate (SuffixlessAngularGateTest); the GOAL reopens as 82.

### 82. ~~Suffixless template MIME recognition~~ — DELIVERED v2.37.8 (editor surface; ALS remainder recorded)
David's call stands — the Angular bet means ALL Angular repos, and
Angular 21's CLI generates suffixless widget.html files — but the
v1.346.0 content resolver could never run (see 77: declarative XML
resolvers always precede Lookup-provided ones in decompiled
MIMESupport, so the platform's ext=html claim wins first). Candidate
mechanisms, none free: (a) a DECLARATIVE resolver before html's
position using <pattern> content rules — only catches templates
carrying Angular-only syntax (*ngIf=, @if () — a partial, mushy match
that risks claiming other frameworks' files; refused for now under the
wrong-guess-mutates law), (b) an upstream MIMESupport change letting
positioned instances interleave, (c) rerouting at the editor layer
(DataObject/kit) instead of MIME. The four-file switcher, Run Focused
Test, and ng generate all already handle suffixless sets by their own
file logic — this ledger is ONLY the mime/coloring/chords surface.

**Mechanism (c) measured VIABLE (2026-08-25, decompiled):**
`CloneableEditorSupport.setMIMEType(String)` is PUBLIC — the editor
support carries its own `mimeType` field consulted by `cesKit()`, so
a DataObject can force the editor content type independently of the
FileObject's resolver-assigned mime. The candidate shape: a
DataLoader positioned before the platform html loader claiming an
.html file on TWO structural signals (a same-basename `.ts` sibling
carrying `@Component`, inside an `angular.json` ancestry — the
v1.314.0 two-signals rule; no content sniffing of the template
itself, so the wrong-guess-mutates law holds), whose
DataEditorSupport calls `setMIMEType("text/x-ng-template")`. Open
questions for the probe build: the LSP client's binding follows the
DOCUMENT mime or the FileObject mime (decides whether ALS rides
along), and loader-order parity with the platform html loader.
The probe is its own unit; this entry is the mechanism dossier.

**DELIVERED v2.37.8, both halves measured live:** `registerEditor`
alone reroutes only the multiview registry (the first walk opened an
EMPTY editor — the ng mime registers no MultiViewElement — and after
the plain-editor fix the popup/breadcrumb STAYED html); adding the
public `CloneableEditorSupport.setMIMEType` pinned the document mime
and the full template surface followed — Angular coloring (@if as a
block), the ng popup (Go to Declaration ⌘B, Open Component Class, Go
to Component), and the component jump, all live-proven on a
suffixless widget.html/widget.ts pair, with plain.html walked as the
control (html multiview + html popup, untouched). The honest
remainder: the platform LSP client binds by the FILE mime, so the
Angular Language Service does not attach to suffixless templates —
the html LSP toast fired instead.

**The ALS half CONCLUDED structurally blocked (v2.38.6, the night
research):** decompiled `LSPBindings` keys server bindings per
PROJECT × MIME — never per file — so every route to attaching
ngserver here fails the same way: a provider registered under
`text/html` (even a workspace-guarded one) binds ngserver beside the
html LS for EVERY html file in the project, and the platform rename
collects edits from every bound server — the ledger-81 double-rename
class reborn, the exact hazard v2.38.0's research refused. Per-file
discrimination inside a provider is impossible at this seam
(startServer has no file), and rerouting the FILE mime was mechanism
(a)/(b), refused under the wrong-guess-mutates law. The remainder
therefore joins ledger 83's recorded direction: safe per-file LSP
binding needs a PLATFORM change (bindings consulting the document
mime, or per-file provider consultation) or an LSP multiplexer that
owns the fan-out — either is its own project, not a patch. Suffixless
templates keep the full editor surface (coloring, popup, ⌘B, the
component jump); template type-checking arrives when one of those
lands.

**The ALS half researched further (v2.38.0):** the tempting route —
registering ngserver for text/html in Angular workspaces via the
ledger-83 MultiMime singleton — is REFUSED for now: the platform
binds every provider on a mime (v1.213.0's lookupAll design), so
ngserver would sit beside vscode-html-language-server on EVERY html
file in the workspace, and the platform rename collects edits from
every binding (ledger 81, decompiled) — the double-rename class
v2.19.0 killed, reborn. A safe attach needs either a per-FILE veto in
the provider SPI (upstream) or the mime-suppression surgery ledger 81
used for typescript, scoped to html — its own unit with A/B proofs,
not a batch rider.


### 78. CLOSED v1.349.0 — ⌘B on templates: tags AND identifiers
The bisect landed: the chord was never shadowed — on CSL panes ⌘B is
CSL's OWN Go to Declaration, which consults the language's
DeclarationFinder and silently no-ops when there is none (so the
v1.219.0 mime action never saw the key; its era of "working" was
likely always the popup). The ng-template language now registers a
snapshot-only Parser + NgSelectorDeclarationFinder, and the native ⌘B
jumps <app-hero> → its component (live-proven, caret on the selector
line). The identifier half closed v1.349.0: NgSelectorDeclarationFinder
claims identifier spans (only when an LSP hyperlink provider exists)
and routes them to the platform LSP client's performClickAction —
CSL stays quiet on the returned NONE while ngserver answers the
definition. Live-proven: ⌘B on `heading` inside {{ heading }} in
app.component.html landed the caret on the class property (12:3).

## Closed — every item here was delivered (added v1.243.0, the deps housekeeping)

### 74. ~~The OpenJFX major upgrade is chained to a bundled-JDK decision~~ — CLOSED v1.253.0
David's call, 2026-08-03: advance. The product baseline moved to
**JDK 25 LTS + OpenJFX 26**, all pins in lockstep, with the full
gauntlet green: `mvn verify` (tests + SpotBugs + find-sec-bugs +
JaCoCo floors, all ten modules) passes on JDK 25 with zero errors —
the dossier's biggest unknown; a workflow-identical ALL-MODULE-PATH
jlink over the complete FX 26 jmods dir (incubator modules included)
builds clean; the app boots on that runtime with zero SEVERE; and the
Browser renders https, loads plain http through the v1.226.0
h2c-flagged loader, and answers DevTools DOM reads on FX 26's WebKit.
The one thing that does NOT move: `maven.compiler.target` stays 21 —
see the law at the property in the root pom (the update center ships
modules, not runtimes).

## Closed by v1.273.0 (the ledger-75 layout pass)

### 75. ~~The narrow-width clip class — both instances~~ — CLOSED v1.273.0
The deferral's trigger was "a layout pass"; the second instance
(v1.271.0's Infra walk) supplied it. DB Studio's console toolbar now
installs `core.util.WrapLayout` — a FlowLayout whose
preferredLayoutSize reports the WRAPPED height for the container's
current width, so at narrow widths the bar flows onto a second row
and Save…/saved-queries stay reachable while RUN/EXPLAIN/Cancel keep
their one-click place (plain FlowLayout wraps at layout time but lies
one-row in preferred size, which is exactly what clipped the second
row invisible). The Infra property form became a Scrollable that
tracks the viewport width, so GridBag squeezes the weightx=1 editor
column instead of growing a horizontal scrollbar over clipped
Name/Size values. WrapLayoutTest (3 behavior tests incl. the one-row
lie), PropertyPanelLayoutTest, and ConsoleBarLayoutGateTest pin all
three; mutation-proven ×3.

## Closed — every item here was delivered (added v1.241.0, the Angular truth release)

### 73. ~~Suffixless Angular templates are invisible to the template intelligence~~ — CLOSED 2026-08-11 (David's call: invest)
The programmatic resolver the deferral asked for exists:
`NgTemplateContentResolver` claims `text/x-ng-template` for an
`.html` whose same-basename `.ts` sibling carries `@Component`
(`NgTemplates`: capped 8 KB sniff, verdicts cached by mtime+size,
ONE sibling stat for ordinary html — the per-file-open cost the
deferral weighed). Registered as an `.instance` IN the ordered
`Services/MIMEResolver` layer folder at position 260 — the one
channel that beats the platform's declarative html claim (the
v1.217.0 ServiceProvider lesson, this time proven live POSITIVELY:
a suffixless `hero.html` opened wearing the Angular grammar). The
four-file switcher was already suffix-agnostic and is now pinned by
`SuffixlessAngularGateTest`; index.html has no `.ts` twin and stays
plain. Our own generators keep pinning the suffix regardless.

## Closed by v2.186.0 (the ambient-selection release)

### 72. ~~API Studio, Contract Studio and the Infra Designer stay selection-less~~ — CLOSED v2.186.0
v1.235.0 gave six suite windows (Welcome, Browser, IRC, Docker Panel,
Block Studio, DB Studio) the aimed project as their ambient selection
via `rack.service.AimFollower`, so Test Project (^F6), the Team menu
and every project-sensitive action work while those windows are
focused. The remaining three CANNOT ride the same helper: apiclient,
web3 and infra dropped their rack Maven dependency on purpose in the
v1.46.0 soft-dependency surgery, and reaching AimFollower would
re-add it. The honest route is a small aim-node facade in core.spi
(the ProjectAim idiom: rack publishes an @ServiceProvider adapter
exposing the resolved node or its Lookup, the three modules consume
it null-safely). Deferred until the facade earns a second consumer
beyond selection — the three studios have their own re-aim machinery
already, and their users' project-sensitive gestures (Team menu from
INSIDE API Studio) are rare enough that no journey has hit the gap
yet. Wire it when one does, or when core.spi grows the facade for
another reason.

**Closed v2.186.0, and the deferral's premise was wrong.** It waited for "a small
aim-node facade in core.spi" to earn a second consumer, assuming the facade was
the cost. There was no facade to build: `core.spi.ProjectAim` has carried
`projectDir()` and aim-change listeners since v1.46.0, and `core/pom.xml` already
declared `org-openide-nodes` AND `org-openide-loaders`. **The entire fix was an
address change.**

`AimFollower` and `AimNodePublisher` MOVED to `core.util` — not copied, no
delegate left in rack, one implementation for all nine windows — rebuilt on
`ProjectAim` instead of `Rack.Listener`. The three studios consume it with the
lookup-and-null-branch living INSIDE the follower, so the idiom has one home
instead of three. None regained a rack dependency: `RackSoftDependencyTest` is
green in all three, `dependency:tree` shows no rack artifact, and the generated
NBM manifests read `rack: False | nodes: True`.

**A concurrency fix came out of a surviving mutant.** The moved class carried
three gates for one law — a volatile `showing` flag, a plain `attachedTo`
reference, and a null check — so the publish-while-hidden mutant hid behind the
other two. The plain reference was the wrong kind of gate anyway, since
`ProjectAim` fires on the AIMER's thread where a non-volatile field has no
visibility guarantee. Collapsed to one volatile reference; `hidden()` clears it
BEFORE unsubscribing, so an event already in flight finds null and is refused —
the case an unsubscribe alone cannot cover. *A surviving mutant is a finding
about the code, not about the test.*

## Open — deferred deliberately, with reasons (added v1.216.0, the v1.209–v1.215 arc review)

### 63. CLOSED v1.262.0 — arrow-target URLs are mapping destinations, not servings
The deferral's own condition was met: a live repro pinned the exact
line shapes. **http-proxy-middleware 2.0.9** (the CRA-era stack)
prints `[HPM] Proxy created: /  -> http://localhost:3001` BEFORE the
server's own banner — the hazard was real; **HPM 4.2.0 and
webpack-dev-server 5** print no proxy line at all — modern stacks
were never exposed. The general rule the deferral said didn't exist
fell out of the corpus: no banner (vite `Local:`, wds `Loopback:`,
CRA, `started server on`, artisan, `php -S`) puts an arrow before its
own URL — **arrows point at destinations**. `ServeUrls.firstLocalUrl`
now skips a URL immediately preceded by `->` or `→` and keeps
scanning; a pure proxy line yields null and the real banner registers
on a later line, which is the correct order. Both consumers (the
serve devices and the ide Run lane) share the one scan.
Mutation-proven; the captured lines are pinned verbatim in
`ServingDevicesTest.arrowTargetsAreNotServings`.

### 64. ~~OpenOnServe's listener attaches after the arm's registry snapshot~~ — CLOSED v2.68.0 (one synthetic rescan after the attach; seam-tested)
A serving registered in the microseconds between `urlsBefore` and
`addListener` is neither suppressed as pre-existing nor delivered as an
event. Unreachable by the armed project's own server (its process spawns
after `arm()` returns) — it needs an unrelated device announcing the
same project's URL in that instant, and the next registry event re-scans
anyway. Deferred as measured-harmless; noting it so the window is a
recorded decision, not an unknown.

### 65. A present-but-broken LSP server binary can be relaunched per file open (re-blessed v2.68.0: the platform's retry policy; a per-open spawn probe taxes every healthy install)
The platform LSP client retries a server that dies at startup. The
Angular provider declines deterministically detectable breakage
(TypeScript 7's missing tsserverlibrary); a binary broken for
environmental reasons (wrong node, half-installed package) is not
cheaply detectable before spawn, for eslint or any other server.
Deferred: a spawn-probe per file-open would cost every healthy install
to guard a broken one; the platform's retry policy is the platform's.

### 66. ~~IRC messages during a closed tab are neither rendered nor logged~~ — CLOSED v1.322.0 (the logging half)
Logging moved from the window's Bridge to the engine: `IrcLogTap` is a
second `IrcClient.Listener` attached at CLIENT creation, so it lives as
long as the connection does — an enabled log keeps recording while the
tab is closed. It keeps its own minimal channel-membership map
(353-seeded, JOIN/PART/KICK/NICK-maintained) because QUIT names no
channels; the Bridge renders only and no longer logs inbound traffic
(one writer per line), and the send path's existing
`!capEnabled("echo-message")` guard composes so echo-capable servers
log the echoed copy via the tap instead. The RENDERING half (transcript
backfill into a reopened window) stays out by design — the transcripts
are window furniture; the durable record is the log. Mutation-proven ×2
(353 seeding deleted → the seeded-quit test errors; a Bridge event log
restored → the wiring gate fails by name).
By design the connections outlive the window (v1.204.0), but ALL
transcript and log writes ride the window's Bridge — so with logging
enabled and the tab closed, traffic in that window-closed period is
lost to the log files the user turned on. Pre-dates the arc (recorded
by its review). Fixing it means moving logging from the UI bridge to
the engine layer — a real design change, its own release.

### 67. ~~"compose" ranks Laravel/CRATE above HARBOR in device search~~ — CLOSED v2.68.0 (SearchTerms.score; exact hits first, membership unchanged)
`composer` (the PHP tool, correctly in two vocabularies) prefix-matches
the query "compose", and shelf order puts those devices first. All hits
are true matches; the strongest-intent device just isn't first. Ranking
is a different feature from matching — deferred until search results
carry scores.

### 68. "Workspace" carries four meanings in UI strings — BLESSED (David, 2026-08-01)
The word names (a) Workspace Trust, (b) npm/pnpm monorepo workspaces
(WAYPOINT), (c) the per-studio `.nmox*.json` workspace files, and (d)
Angular workspaces (`angular.json`). The v1.215.0 IA pass flagged that
two of these are industry terms we must keep and two are our own
coinage that could rename. David's call: keep all four as-is — each is
the natural word in its context, and a rename would trade familiar
local vocabulary for global consistency nobody asked for. Revisit only
if a real user confuses two of them in the same surface.

### 69. `mvn verify` wipes the developer's real Workspace Trust prefs — CLOSED v1.225.0
Fixed: the first `clearForTest()` call flips `WorkspaceTrust` into
test mode for the rest of the JVM — the in-memory set clears and every
subsequent write lands in a scratch child node, leaving the real
grants untouched. Production never calls it. Regression test seeds a
sentinel in the real node and proves it survives clearForTest AND
test-mode writes. (Original entry kept below for the record.)

### 69-original. ~~`mvn verify` wipes the developer's real Workspace Trust prefs~~ — superseded by 69, CLOSED v1.225.0 (kept for the original wording)
`WorkspaceTrust` stores grants in `java.util.prefs` userRoot
(`org/nmox/studio/rack/service/trusted`, one entry per path — the
v1.27.0 8KB-cap fix), and its tests call `clearForTest` against the
REAL userRoot, so a local `mvn verify` deletes the developer's own
trust grants. Bit this session twice: after each verify the dev app's
LSP servers (which are trust-gated since v1.216.0) silently stopped
launching until trust was re-granted. Not a shipping concern (users
don't run our test suite), but a real dev-loop footgun. Fix shape:
point the tests at a scratch prefs node (system-property override in
`WorkspaceTrust`, the OracleKeys `env`-seam idiom). Deferred: touches
a security-sensitive class for a dev-only annoyance; do it as part of
the next trust-surface release, not as a drive-by.

### 70. The Angular CLI's esbuild dev server hangs the JavaFX WebView — CLOSED v1.226.0
ROOT CAUSE FOUND, fixed in the product. JavaFX WebKit sends the RFC
7540 §3.2 cleartext-upgrade probe (`Upgrade: h2c` +
`Connection: Upgrade, HTTP2-Settings`) on every plain-HTTP request;
Angular's esbuild dev server accepts such a connection and never
responds. Proven headlessly: capture the WebView's exact request with
a socket logger, replay it with curl — hangs with the header, 200 in
5 ms without it, and a plain static server answers 200 either way (so
the fault is the dev server's, not the header's). Fix:
`FxAvailability` sets `com.sun.webkit.useHTTP2Loader=false` before any
WebKit class loads (respecting an explicit -D). Costs nothing — h2c
is essentially never accepted in practice and https:// still gets
HTTP/2 via ALPN — and `ng serve` now loads in the Browser, with the
DevTools Angular pane reading its live component tree. Original
entry below.

### 71. The platform CSS parser flags modern color syntax as warnings — LOW, blocked externally; MITIGATED v1.232.0 (stylelint-lsp ships — the "modern linter" half of the future-fixes list is done; the grammar-refresh half remains upstream work)
Measured live (2026-08-02, v1.231.0 gauntlet): `color-mix(in oklch,
tomato 40%, white)` and space-separated `hsl(210 60% 40%)` draw
"Unexpected character(s) … found" warnings from the ide cluster's
css.lib ANTLR grammar, which predates CSS Color 4 and native nesting
era value syntax. Three removal routes were tried and are all blocked
from outside the platform module:
- `CssPreferences.disabledErrorChecks` (the Alt-Enter machinery) was
  pre-seeded with every key the producer can emit (`PARSING`, `LEXING`,
  `AST`) in a live userdir — the warnings persisted; the mechanism is
  inert for these errors in this build.
- `csl.spi.ErrorFilter` unions the outputs of ALL registered factories
  (decompiled `ErrorFilterQuery`): an error kept by the css module's
  own filter survives no matter what ours returns.
- `css.lib.api.ErrorsProvider` is additive-only — it can contribute
  diagnostics, never remove another provider's.
What shipped instead (v1.231.0): the swatch layer moved to the TOP
rack so the modern color literals paint over the warning background —
the color always shows, the warning stays as squiggle + gutter badge.
Honest future fixes: upstream a css.lib grammar refresh to Apache
NetBeans, or ship stylelint as an LSP so a modern linter carries CSS
correctness and users can Alt-Enter the legacy check off per file.

### 70-original. ~~The Angular CLI's esbuild dev server hangs the JavaFX WebView~~ — superseded by 70, CLOSED v1.226.0 (kept for the original wording)
Measured live (2026-08-01, v1.222.0 gauntlet): navigating the in-app
Browser to a running `ng serve` (Angular 18, the esbuild-based
`@angular/build` dev server) starts a load that never commits — the
tab title clears, no error fires, and the previous page stays
rendered. The same dev bundle built with
`ng build --configuration development` and served by a plain static
server (python `http.server`) loads instantly, as do example.com,
Hacker News, and every other server tried; the dev server's GET
response is properly framed (`Content-Length` present), so the
malformed-response theory is out. Something in the esbuild dev
server ↔ JFX WebKit interplay (keep-alive handling is the leading
suspect) needs its own instrumented investigation. Workaround for
Angular DevTools work: build dev, serve static. Affects any workflow
that points the in-app Browser at `ng serve`; SCOPE auto-follow of
HALO's serving URL will hit this too.

## Decided — the v1.192.0 decisions pass (2026-07-27)

The changelog's three longest-standing "deferred with a reason" items
were each converted into a written decision, so nothing in this ledger
is waiting on an answer nobody scheduled:

### Ledger 29 remainder (Kit-action context registration) — CLOSED AS DECIDED
Always-enabled IS the correct behavior, not debt. Every kit acts on the
AIMED project (the rack's `getProjectDir()`), never the window
selection — so selection/focus-keyed enablement would grey a valid
action whenever focus sat in an editor. The runtime "Aim the studio at
a project first" guard is the honest gate at the only moment the answer
is knowable. Decision written at the code site (PwaKitAction, the
family exemplar). Ledger 29 is fully closed.

### Ledger 33 (studios in the `editor` wsmode) — DECIDED: won't-move
The interleaving is the v1.29.0 discovery design working as designed;
a custom wsmode would churn every user's persisted layout for an
aesthetic separation with zero user-visible defects on record across
160+ releases. Re-open only with BOTH a reported user pain and a
layout-migration story.

### Ledger 38/40 (Windows Job Objects) — DECIDED: conditional won't-fix
The guarantees that matter hold on every OS today (Stop leaves zero
orphans; runBounded returns bounded; no shipping path spawns through an
MSYS shell). The JNA/FFM sprint is built only when a trigger fires:
(a) a Windows user reports an orphaned grandchild in the wild, or
(b) the product gains a feature that launches via Git-Bash. Until then
this is a solved-enough boundary, not open work.

Also closed in the same pass: the v1.182.0 "Dele" toolbar-clip
observation — fixed structurally (a 2×2 grid cannot clip; Delete also
gained the tree context menu and the Delete/Backspace keys, which made
the new safe-default confirm on non-empty collections load-bearing).

## Closed — the v1.141.0 debt sprint (2026-07-24)

Three real duplications/reach-ins, each fixed with a test; plus a new
cross-home drift gate. No feature work — debt only.

### The kit write-law lived in three copies — CLOSED (v1.141.0)
`ClassicKit` and `ContractKit` each inlined the never-clobber
`.suggested` logic (the HttpBodies-class debt from v1.124.0). Extracted
to `KitFiles.writeNeverClobber` — the one home every kit generator now
calls; `KitFilesTest` pins the four outcomes, mutation-proven.

### `AnchorDevice` reached into `StellarDevice.toolOnPath` — CLOSED (v1.141.0)
A console borrowing a sibling device's static PATH probe was a reach-in.
The helper moved home to `CommandDevice` (the shared base every console
extends); the cross-device call is gone.

### `ContractKit.Chain.tool` was a dead field — CLOSED (v1.141.0)
Added but never read. Now drives an honest "`<tool>` isn't on your PATH
yet" hint in the wizard's report — the field earns its place.

### Kit and catalog pins drifted freely — GATED (v1.141.0)
The Contract Kit's templates and the learning-catalog spaces carry the
SAME live-proven starters, so the same dependency pins (soroban-sdk,
cosmwasm-std, ink, solana-program, miniscript) lived in two places with
nothing tying them. `KitCatalogParityTest` now fails the build the
moment they disagree — the soroban-sdk "23" pin-rot lesson made
structural. Mutation-proven (kit→26 vs catalog→27 fails loud).

## Closed — every item here was delivered (added v1.76.0, the fourth review)

### 46. CiExporter emits no setup step for the post-v1.59 toolchains — CLOSED (v1.79.0)
Closed in the v1.79.0 debt sprint: every kind an exported lane can speak
now gets its ecosystem's setup action (setup-beam/gleam, setup-julia,
setup-v, setup-fpm, setup-alire, setup-nim, setup-dlang, setup-racket,
setup-zig, setup-dart, setup-dotnet, haskell setup, setup-ocaml,
install-crystal; the npm-riding functional web dedupes to one
setup-node) or an honest `# NOTE:` comment in the workflow (scala/swift).
Test-pinned incl. the dedup. The paragraph below is the original record.

`CiExporter.setupSteps()` provisions node/bun/deno/rust/go/python/
maven/gradle/beam/ruby/php on the runner; gleam, julia, nim, dlang,
racket, elm, purescript, v, fpm, and alr get no setup-action, so an
exported workflow with one of their lanes fails on command-not-found.
Deferred: each needs its own setup-action research (several have none —
a `run: |` install block per tool), and CI export is an advanced
feature with a visible failure mode. Fix when a user hits it or when
the next CI-export sprint runs.

### 47. INSPECTOR's AUTO falls to the node lane for undebuggable kinds — CLOSED (v1.77.1)

Closed exactly per the fix shape: AUTO keeps the node default only for
the web family (NODE/BUN/DENO/WEBPACK/GRUNT/GULP/BOWER/STATIC/NONE),
maps the six wired debuggers as before, and returns null for everything
else — ATTACH shows "NO DEBUGGER FOR <KIND> — DIAL TARGET" on the LCD,
spawns nothing, raises no gate. An explicit knob position still always
resolves (dialing node on a Rust project is the user's call).
DebugDeviceGreyTest pins all three behaviors, mutation-proven (reverting
the default to node fails the grey assertion).

## Closed — every item here was delivered (added v1.102.0, the first editor review)

### 56. Unify the seven capped HTTP-read sites into one core helper — CLOSED (v1.124.0)

The unbounded-`ofString` bug was fixed across seven sites in four
releases (apiclient v1.99.0, web3 v1.100.0, dbstudio v1.101.0, and
rack×2 + infra + ui v1.104.0), each inlining its own
`ofInputStream` + `readNBytes(cap)`. The pattern is now stable enough
to extract: a `core.http` helper (e.g. `HttpBodies.readCapped`) would
DRY all seven and give one place to hold the cap constant. Deferred
because it touches core's spec version + every consumer's dep, and the
inlined versions are correct and tested. A source-gate ("no
`BodyHandlers.ofString()` in main sources") is the standing regression
guard until then.

Closed in v1.124.0: `core.http.HttpBodies` (`read`/`readUtf8` →
`Capped(text, byteLength, truncated)`) owns the mechanics — read at most
the cap, probe ONE byte for the truncation bit, decode; a gigabyte body
costs the cap, not the gigabyte (counting-stream proven, cap mutation
fatal). Truncation POLICY deliberately stays at the call sites, where
the seven genuinely differ: API Studio flags it, JSON-RPC and CouchDB
refuse it, the display-only consoles shrug. All seven sites migrated;
the three per-module v1.104.0 source gates now pin routing through
HttpBodies, and a cross-module gate in core fails the build if any site
re-inlines `readNBytes` or reverts to `ofString`. With this — and 55
closed in v1.123.0 — the ledger holds NO actionable open items; 51 and
45 remain deferred with standing reasons (additive-when-a-plugin-needs-it
/ waits-on-platform).

## Closed — every item here was delivered (added v1.106.0, the first core review)

The v1.106.0 core-module review's HIGH finding — `ProcessSupport.runBounded`'s
uncapped output accumulator (an OOM vector on a runaway child, and the
primitive every module's spawns route through) — was fixed in that
release (4 M-char ceiling, keep-draining-to-EOF, `truncated` flag,
20 MB-flood mutation proof). Its three LOW findings are deferred:

### 57. `AtomicFiles.writeString` narrows file perms to 0600 on rewrite — CLOSED (v1.113.0)

`Files.createTempFile` makes the temp owner-only, and the `ATOMIC_MOVE`
carries those perms onto the target — so atomically rewriting a `0644`
workspace file (`.nmoxapi.json`, `.nmoxweb3.json`, …) leaves it
`rw-------`. Not a security problem (tighter is safer, and consistent
with the keyring-only secrets posture), just a silent behavior change
vs. `Files.writeString`, which honors umask. LOW: no functional impact —
the owner always reads their own workspace files. Fix by re-applying the
target's/umask perms after the move if a shared-perms need ever appears.

### 58. `Versions.compare` throws on non-normalized public input — CLOSED (v1.113.0)

`Integer.parseInt` on a version segment throws `NumberFormatException`
on any non-numeric part (`compare("1.24.0-rc1", "1.24.0")`) or an
overflowing segment. All internal callers feed it `extract()`-normalized
strings, so no live path throws; the risk is a future caller passing a
raw/suffixed version. LOW/latent. Fix by parsing defensively or
documenting the `extract()`-normalized precondition on the public method.

### 59. `GitFacts.readFirstLine` reads a whole `.git` file to get one line — CLOSED (v1.113.0)

`Files.readString` slurps the entire file before taking the first line.
For real `.git/HEAD` and `gitdir:` pointers this is a few bytes, but the
class already treats a crafted `.git` FILE as adversarial input (the
gitdir confinement) — a deliberately huge one would be read fully into
memory first. LOW: the threat model is a file inside the user's own
aimed project, and the chip's git spawn is already bounded elsewhere.
Fix by reading a bounded prefix (`BufferedReader.readLine()` or a capped
`readNBytes`) instead of the whole file.

## Closed — every item here was delivered (added v1.107.0, the first rack-engine review)

The v1.107.0 rack-engine review's two MED findings were fixed in that
release (FlightRecorder journal I/O off the singleton monitor onto
JOURNAL_RP; RackIO.load `.bak`s a corrupt patch + resets to known-empty).
Its one LOW finding is deferred:

### 60. `CommandExecutor.pumpStream` reads lines with no per-line cap — CLOSED (v1.112.0)

Closed: `readLineBounded` replaces `readLine()` in the pump — same
terminator handling (`\n`, `\r`, `\r\n`), but a line past 200k chars is
returned truncated with an honest ` …[line truncated]` marker and the
remainder of that physical line is drained and discarded, so the child
keeps writing into a moving pipe (no deadlock) while the IDE's memory
stays capped (~400 KB worst case per pump). Terminator parity,
flood truncation, post-flood continuation, and the \r\n boundary all
test-pinned in `BoundedLineReadTest`.

### 61. A hung mount can wedge the Workbench's single-thread detection lane — CLOSED (v1.118.0)

`WorkbenchDetect.detectAsync` walks project directories on the explorer's
single-thread `detector` RP with no reachable timeout. One project dir on
a hung network mount blocks that task indefinitely, and every queued
detection (one per project row) starves behind it — toolchain chips stay
"detecting…" for the session. LOW: off-EDT, so no UI hang — a degraded
feature, not a freeze (the same hung-mount input can no longer touch the
EDT at all since v1.111.0 moved the recent-files stats off it). Fix by
bounding the walk (interrupt/timeout) or isolating rows so one hung dir
can't wedge the lane. From the first dedicated project-module review.

### 62. tools-module LOWs: wizard EDT scaffolding, display-name read, install-path probes — CLOSED (v1.115.0)

From the first full tools review (v1.114.0 fixed its HIGH+2 MED): (a)
WebProjectWizardIterator.instantiate runs its ~8 small file writes on the
EDT at wizard Finish — implement AsynchronousInstantiatingIterator; (b)
WebProject.Info.getDisplayName reads package.json per call during Projects-
window painting — cache or delegate to the mtime-cached ProjectInspector;
(c) NpmExplorer's install/run path does lockfile isFile probes + a
package.json read on the EDT before handing off. All LOW: small local
reads, no storms. Fix together as a tools EDT-polish pass.

### The RCE spawn-gate class — CLOSED across editor (v1.102.0) + tools (v1.103.0)

The systemic finding of the module-review arc: the IDE spawned a
cloned repo's project-controlled code with NO Workspace Trust gate.
`CommandExecutor.run` and `ProcessSupport.builder` are deliberately
un-gated primitives — trust is the CALLER's responsibility, honored by
the rack devices (CommandDevice/ExtensionDevice) and the debug actions
but skipped by four call sites. All four now gated: LSP `launchNpm` +
Prettier `resolveBinary` (v1.102.0, silent isTrusted — auto-firing),
WebProjectActionProvider Run/Build/Test/Clean + NpmService.runCommand
(v1.103.0, prompt-once requestTrust — user-initiated). **The rule for
any new spawn site: gate at the call site; never assume the primitive
is safe.**

### 55. Editor: proxy socket leak + Prettier kill-tree + probe-port binding — CLOSED (v1.123.0)

The 2026-07-20 dedicated editor review shipped its three HIGH findings
in v1.102.0 (LSP + Prettier trust gates closing RCE-on-open/save, DAP
frame cap closing the OOM) and deferred the lower-severity remainder.
All six closed in v1.123.0: **M1** the loopback pair is reaped when the
client pump hits clean EOF (the client has closed — nothing unread can
be discarded, so the half-close law holds; `clientPairClosed` probe,
mutation-proven); **M2** the Prettier timeout runs `killTreeAndWait`,
the drain is a daemon reading a capped prefix then discarding to EOF,
and output past 8 MB is REFUSED outright — a truncated format result
written into the document would destroy the file's tail (cap refusal
mutation-proven); **L1** `freePort` binds loopback; **L3** the child
configuration is parsed BEFORE the success ack, so a malformed
`startDebugging` gets an honest failure response (mutation-proven);
**L4** the completion identifier harvest lexes a 200k-char window
around the caret instead of the whole file; **L5** live Chrome profile
dirs ride a shutdown-hook live-set (the JsDebugServer reaper idiom) so
a force-quit no longer leaks them. The original findings, for the
record:

- **M1 (MED):** `DapProxy.close()` is never called in production
  (`DapDebugAction.debugNode`/`BrowserDebugAction.debugChrome` create
  the proxy as a local and only `endSession` runs on teardown, which
  half-closes `proxySideClient` but never fully closes it). One
  `proxySideClient` FD leaks per debug session. Fix: hold the proxy
  and call `close()` in the onClosed cleanup, or fully close
  `proxySideClient` in `endSession` after the reader drains.
- **M2 (MED):** `PrettierFormatter`'s timeout path uses
  `destroyForcibly()` (not `ProcessSupport.killTree`) — a node wrapper's
  grandchild can survive; the stdout drain thread is non-daemon and
  unbounded (`readAllBytes`). Fix: `killTreeAndWait`, daemon drain,
  cap the drained bytes.
- **L1 (LOW):** `DapDebugAction.freePort` binds `new ServerSocket(0)`
  to all interfaces (vs the loopback-bound `JsDebugServer.freePort`).
  Fix: bind `InetAddress.getLoopbackAddress()`.
- **L3 (LOW):** the `startDebugging` reverse request is ACKed before
  its config is parsed; a malformed config leaves the parent believing
  a child launched. Fix: parse before responding success.
- **L4 (LOW):** `JavaScriptCompletionProvider.addDocumentIdentifiers`
  re-lexes the whole document per completion (O(file size) per query,
  off-EDT). The 1MB-file cost path. Fix: cache/limit the scan window.
- **L5 (LOW):** the shutdown-hook reaper kills adapters but does not
  run `BrowserDebugAction`'s Chrome-profile cleanup, so a throwaway
  profile dir leaks on IDE force-quit (disk-only, best-effort).

## Open — deferred deliberately, with reasons (added v1.95.2, the seventh review)

### 54. DB Studio remainder — FULLY CLOSED (M4/L4 v1.116.0, L3/L5 v1.117.0, M5 v1.119.0, L2 v1.122.0)

The 2026-07-20 dedicated dbstudio review shipped seven fixes in
v1.101.0 (backslash quoting, CouchBackend cap, both dialog defaults,
EXPLAIN single-statement gate, Apply 0-row guard, CSV formula
injection) and deferred the lower-severity remainder:

- **M5 (MED): CLOSED (v1.119.0).** `reloadWorkspace` posts the save-lane
  drain + file read + own-write stamp to RP and marshals the parsed
  workspace back with a newest-wins `reloadSeq` (the web3 v1.100.0
  idiom; teardown waits for the read so the tab never shows an empty
  in-between). `offerEnvConnection` keeps its once-per-project guard on
  the EDT and reads `.env` on RP. `ReloadOffEdtGateTest` pins both
  structurally (mutation-proven).
- **M4 (MED): CLOSED (v1.116.0).** `JdbcCore.cell` caps each cell at
  64k chars; CLOB/NCLOB read only a capped prefix via `getSubString`,
  BLOB/binary render as `[N bytes]` (never stringified), oversize text
  gets an honest `…[N chars, truncated]` marker — a giant LOB can no
  longer OOM the IDE. Live SQLite test-pinned.
- **L2 (LOW): CLOSED (v1.122.0).** `ConnectionSpec` gains a `secure`
  flag (delegating 8-arg constructor keeps every old call site; absent
  key in a pre-v1.122.0 `.nmoxdb.json` loads as false — the cleartext
  behavior those files always had, no migration). The connection dialog
  shows "Use TLS (https)" for CouchDB only; `CouchBackend.baseUrl`
  picks the scheme from it. Round-trip + old-file + scheme test-pinned.
- **L3 (LOW): CLOSED (v1.117.0).** MySQL/MariaDB connects set
  `allowLoadLocalInfile=false` + `allowLocalInfile=false`, so a
  malicious/compromised server can't answer a query with a
  `LOAD DATA LOCAL INFILE` request to read a client file. Test-pinned.
- **L4 (LOW): CLOSED (v1.116.0).** `PeekQueries.consoleTextFor` builds
  the Mongo `find` name via `JSONObject.quote`, so a collection name
  with `"`/`\` yields valid JSON (parse-round-trip test-pinned).
- **L5 (LOW): CLOSED (v1.117.0).** `DbClient.close()` zeroes its
  password clone (close is disposal — the backend is discarded from
  the caller's map, so no reopen re-reads it). Test-pinned.


### 53. Infra Designer: mid-op canvas + re-aim + CME + drift-404 — FULLY CLOSED (v1.98.0/v1.120.0/v1.121.0)

The 2026-07-20 dedicated infra review (its first) found five MED
sharp edges around real paid cloud resources. **(a) CLOSED (v1.98.0):**
Destroy Stack / Destroy Resource / Deploy dialogs defaulted their
Enter/Space button to the destructive option — `NotifyDescriptor.
Confirmation` sets `initialValue = OK_OPTION` and `setValue` never
writes `defaultValue`; both confirms now use the full constructor with
NO_OPTION, and Deploy the DialogDescriptor constructor with Cancel as
initialValue; DialogSafetyTest source-gates it, mutation-proven.
**(c)/(d)/(e) CLOSED (v1.120.0):** (c) the designer's debounced save
binds to `boundDesignFile` at load (the apiclient v1.35.1 idiom) and a
re-aim force-saves the pending window to the OLD project's file before
loading the new — the last-second edit loss AND the old-graph-into-new-
project clobber are both dead, source-gated; (d) every cloud-worker
model mutation (deploy id/ip, drift ip/doId-clear, import placement,
destroy's doId-clear) crosses to the EDT via `onModel` (invokeAndWait —
sequencing preserved), so `GraphIO.toJson`'s autosave iteration can no
longer race a worker `putAll` into a CME; (e) `deletedInCloud` matches
the `HTTP 404:` status PREFIX — impostor 404s (proxy pages, resource
names, retry-afters) no longer sever the deploy linkage; all
test-pinned. **(b) CLOSED (v1.121.0):** the full structural lock. `runExclusive` —
the one choke point every cloud op (deploy / sync / refresh / destroy)
already rode — now arms `opInFlight` + `FlowCanvas.setLocked(true)` and
disables every op button before posting; the canvas refuses delete,
wire, and palette-drop while locked (painted as an unmistakable red
banner; property edits stay live — not structural, cannot orphan), and
a rack re-aim DEFERS (`pendingReaim`) instead of loading another
project's graph mid-operation, honored the moment the op finishes.
Source-gated. Ledger 53 is fully closed. Tokens,
persistence atomicity, FlowCanvas loops, and listener lifecycle all
CLEAN. The dialog-default fix (a) is the highest-value and cheapest —
next infra release. Full report in the 2026-07-20 review.

### 52. API Studio: response robustness + close-save + grader multi-value — CLOSED (v1.99.0)

All four deferred findings from the 2026-07-20 dedicated apiclient
review shipped in v1.99.0: (a) capped streaming body read (8 MB, abort
past the cap, charset honored, truncation flagged) + `prettyForDisplay`
(size gate + StackOverflowError degrade) computed on the send worker,
never the EDT; (b) sends on a dedicated INTERRUPTIBLE
`RequestProcessor("API Studio Send", 4, true)` with a real Cancel
(Send button toggles; interrupt → grey "cancelled" verdict) — the
shared two-slot housekeeping RP can no longer be wedged by hung sends;
(c) `componentClosed` saves only when the debounce says dirty (the
`onProjectReaimed` idiom; the v1.97.0 token migration keeps its own
direct save); (d) CSP graded over the union of all header values,
HSTS deliberately first-field-wins (RFC 6797 §8.1). Fixture-server +
mutation proofs throughout. One honest sliver remains: a body read
that stalls mid-stream has no automatic timer — the user's Cancel
(thread interrupt) is the unblock, and it no longer starves anything
else.

### 51. Device SPI exec has no launched-for-real signal

The frozen `core.spi.device` `DeviceServices.exec` refuses an untrusted
workspace by firing `onExit.accept(-1)` — there is no boolean return
like `CommandDevice.launch()` gained in v1.93.0, so a third-party
device that raises a gate via `emitGate` before calling `exec` can
still lie through the trust prompt (the exact bug class v1.93.0 killed
for the built-ins). The exit(-1) contract lets a well-behaved plugin
self-correct, and the SPI is frozen — the fix is an ADDITIVE overload
(e.g. `boolean tryExec(...)` or an exec returning a handle), added the
day a real plugin author needs it, not speculatively. Found by the
v1.95.2 review's gate lens.

**Re-checked 2026-09-15 (v2.158.0), deferral stands.** The only
third-party-shaped devices that exist — the v2.0.0 JSON device format and
the six bundled gallery devices — cannot commit this lie:
`JsonDeviceExtension` raises no gate before `exec` (an LED the −1 exit
contract corrects, and a TRIGGER only after exit), and the host now says
"UNTRUSTED WORKSPACE — EXECUTION REFUSED" on the refused line. A Java SPI
plugin that calls `emitGate` before `exec` would still be exposed, and none
has been written. Same condition, same answer.

## Closed — every item here was delivered (added v1.89.0, the fifth review)

### 50. Console in-jacks STOP/ENABLE are inert across the family — CLOSED (v1.90.0)

VELOCITY/COSMOS/NIMBUS/KINETIC/SPECTER now override receive() with the
NEXUS shape (serve → dev, stop → stopProcess, enable → enableGate);
SPECTER's gate runs the suite while high, so VELOCITY SERVING →
SPECTER ENABLE kills the E2E run with the dev server.
ConsoleJackContractTest pins the law catalog-wide (any declared
stop/enable IN jack with a base-class receive fails the build by name;
proven failing-first on VELOCITY and NIMBUS). The v1.89.0 review's
blessing stands: SPECTER's serving=false on non-serving verbs is a
deduping-consumer no-op; symmetric-gate consumers wire REPORT only.

## Open — deferred deliberately, with reasons (added v1.82.0, the Block Studio review)

### 48. The block canvas is not keyboard-operable — CLOSED (v1.83.0)
Shipped as its own release, as sized: Up/Down walk the pieces in layout
order, Left/Right walk the tree, Alt+Up/Down reorder within the parent
(riding the v1.82.0-corrected move semantics), Enter opens a legal-kinds
menu inserting a child, Shift+Enter a sibling after, F2 edits params,
Delete removes, Escape clears — all through the same doc paths as the
mouse gestures, so undo/persist/regenerate see no difference. Pieces are
accessible children now: LIST role on the canvas, one LIST_ITEM per row
with kind + face summary, level, position, and live SELECTED state; the
accessible description names every key. BlockCanvasKeyboardTest drives
the handler with synthesized events (4 tests).

### 49. Preview server: no deregister on app exit — BLESSED (residue; cannot outlive the JVM)
On app exit with the tab open, componentClosed never runs (window-system
persistence keeps it "open"), so the serving-registry entry and the server
die with the JVM instead of deregistering. The server's threads are daemon
(v1.82.0) and loopback-only, the platform exits via System.exit, and the
registry is in-process — so the entry cannot outlive anything. Revisit
only if an @OnStop seam ever lands (ledger 35). Two behavior notes blessed
with it: the workspace pulse reloads behind a hidden tab (post-show only,
cheap, keeps the canvas honest for the next show), and a foreign
same-project edit stops a running preview (conservative; the live
suppliers would have served the reload, but a stop is never a lie).

## Open — deferred deliberately, with reasons (added v1.56.0, the third senior review)

### 41. `RackDevice.exec` forks + reads dotenv on the EDT — CLOSED (v1.57.0)
The systemic threading item the v1.56 review's concurrency lens flagged as
"the only one with real teeth" — and pre-existing, older than the review
window. Every built-in command device wires its RUN button straight to
`launch()` on the EDT; the path reaches `RackDevice.exec` (`rack/.../model/RackDevice.java`),
which calls `EnvFiles.load` (file reads) then `CommandExecutor.run` →
`ProcessBuilder.start()` — the fork itself — synchronously on the caller.
On a wedged or network-mounted project dir that stalls the EDT, the same
class the boot law guards against, just on the button path. The v1.55 SPI
host (`ExtensionDevice.Services.exec`) faithfully inherits the shape and
adds nothing worse; the trust dialog on the EDT is fine (it pumps a nested
loop). **Deferred, not dismissed:** the fix (hop `EnvFiles.load` +
`CommandExecutor.run` off the EDT inside `RackDevice.exec`, keeping only
the modal trust dialog on the EDT) clears it for all 46 devices at once,
but it changes the threading contract of the hottest path in the rack —
callers that read `isProcessRunning()` right after `exec` would need
auditing — and that is exactly the kind of change the v1.33.x storms
taught us to give its own focused release with live verification, not a
rider on a review sprint. **Closed v1.57.0** its own way: dotenv loads
and the fork ride a RequestProcessor lane, while a synchronous
`PendingHandle` keeps the whole observable contract unchanged —
isProcessRunning()/isLive() answer true the instant exec returns (so
enableGate can't double-launch), a second exec cancels the first,
stop-before-spawn means no process is ever created, panic() stays
bounded on an unspawned run, and the exit callback fires exactly once in
every phase. AsyncExecTest (7, lane-seam stepped) pins each phase;
live-verified a real SOLDER echo ran to OK with the UI responsive and
the trust gate firing on the EDT before the deferred spawn. The three
small sibling EDT touches went with it: the learning-space picker's
drop-in scan, the rack's Save Patch write (the last workspace writer off
the SaveLane), and ORACLE's keychain peek.

### 42. Third-party `descriptor()`/`build()` can run at session restore — DECIDED: accepted, with a revisit condition
The security lens noted the zero-boot-cost law is not enforced *by
construction* for the SPI: if the rack window was open last session and the
aimed project's patch references an installed extension, that plugin's
`descriptor()` (via the palette's `DeviceCatalog.all()`) and `build()` (via
`RackIO` autoload) run during startup, on the EDT, with no user gesture.
**Accepted:** restoring a saved patch legitimately instantiates its
devices — that is what restore *is* — and the security boundary holds
because `exec` stays trust-gated, so a boot-time plugin `exec` prompts
rather than silently spawning. The cost is startup latency proportional to
what the user themselves put in the patch, not an attacker. Revisit only if
a plugin-heavy patch measurably hurts boot.

### 43. `GitFacts` follows an attacker-controlled `gitdir:` pointer — CLOSED (v1.58.0)
Closed by canonicalizing the `gitdir:` pointer and confining it to a
`.git` directory (worktrees/submodules still resolve, arbitrary paths
refused), mutation-proven. The paragraph below is the original record.
A crafted `.git` *file* in an opened project can carry `gitdir: /abs/path`,
and `GitFacts.branch()` reads `<that>/HEAD`'s first line into the chip. The
disclosure is a narrow oracle (surfaces text only when the first line is
`ref: refs/heads/…` or a hex SHA), no process is spawned on that path, and
opening a hostile repo already runs its hooks under the platform's own git.
Low; a canonicalize/confinement pass is the fix if worktree support ever
needs the indirection widened.

### 44. `MissingDevice` can produce a dead-click "Resume last session?" balloon — CLOSED (v1.58.0)
Closed: a `MissingDevice` never matches session-resume, killing the
dead-click balloon; mutation-proven. The paragraph below is the
original record.
If a plugin device was live at a crash and its plugin is uninstalled before
restart, `SessionState.matchAgainst` matches the `MissingDevice` now at
that index by typeId and offers to resume it; the click calls the
placeholder's no-op `resume()`. Capture is correctly gated (a placeholder
is never itself captured), so this is only the reverse edge sequence —
cosmetic, low priority.

## Open — deferred deliberately, with reasons

### 1. Rack faceplate boilerplate (~250–300 LOC across 25+ devices)
Every CommandDevice subclass hand-places its transport cluster (GO/STOP
buttons, tool knobs, status LCD). Re-examined in v1.26.0: the devices
do **not** place that cluster at shared coordinates — TAIL puts FOLLOW
at x366, TEMPO puts CLOCK at x124, others differ by faceplate width and
label. A single base helper can only serve them by taking (label, x, y)
per call, which is barely shorter than the explicit `place(new
RackButton(...), x, y)` it would replace. So the "duplication" is a
repeated *idiom*, not repeated *values* — and the 241-assertion
DeviceContractTest exists precisely because that geometry is load-bearing
and per-device. Consolidating would touch 25+ constructors to save ~2
LOC each while risking the exact regressions the contract test guards.
**Verdict: won't fix as boilerplate.** If it's ever done, it's a
visual-QA sprint with before/after screenshots per device, not a
mechanical extraction. (Re-audited v1.26.0.)

### 2. Build/Test/Run toolchain switches (~60–80 LOC across three devices)
BuildDevice, TestDevice, and RunDevice each carry a ProjectKind switch.
Re-examined in v1.26.0 by reading all three: they map the **same enum
to three different verbs** — build commands, test commands, run targets
— with no command string shared between them. There is no cross-device
duplication to remove; each device owns its own verb's commands and
nothing else. The repeated `case RUST/GO/BUN/...` skeleton is the
compiler enforcing exhaustiveness, which is the feature that guarantees
a new language can't be added to one verb and silently forgotten in the
others. A `ToolchainCommands` class would relocate three unrelated
methods into one file and dedupe nothing. **Verdict: won't fix — the
premise (shared command logic) does not survive reading the code.**
(Re-audited v1.26.0; superseded the v1.22.0 "consolidate when the next
language lands" note, which assumed a duplication that isn't there.)

### 3. JSON persistence boilerplate (RackIO / GraphIO / WorkspaceIO)
Same save/load *shape* three times. NOT consolidated into core on
purpose: each NBM module wraps its own org.json copy, so a shared helper
returning JSONObject would pass org.json types across module
classloaders — ClassCastException territory. The String-only helpers
that were safe to share already moved (JsonUtil, closed below). What's
left is per-module glue that must stay per-module. Re-confirmed against
the module classloader boundary in v1.26.0. **Verdict: won't fix —
architectural constraint, not laziness.**

### 4. ~~Hardcoded project templates (ProjectTemplates.java)~~ — CLOSED v1.293.0 (currency pass v2.153.1)
The feature this entry waited for shipped: user templates are data, read from
`~/.nmox/templates.d` (`UserTemplates`), and join the wizard beside the built-ins.
The built-ins stay in code on purpose, because their pins carry gate-enforced
version ceilings. The original entry:

Templates live as Java string literals; data-driven templates (resources
+ substitution) would open the door to *user* templates. Big refactor,
zero user-visible payoff until user templates are a roadmapped feature.
Wait for the feature — the refactor is that feature's first task, not a
standalone debt item.

### 5. JS/TS ride a custom lexer; everything else rides TextMate+CSL
Two editor pipelines to maintain. Unifying JS/TS onto TextMate would
delete the custom lexer but lose its regex-awareness (the reason it
exists) unless carefully matched. Architectural change; needs its own
sprint with fixture-based before/after highlighting comparisons across a
JS/TS corpus. Not mechanical, not blind.

### 6. ~~.sass (indented dialect) shares the SCSS grammar~~ — CLOSED v2.20.0 (currency pass v2.153.1)
Indented Sass has its own mime, `text/x-sass`, with the canonical indented
grammar; see the v2.20.0 CHANGELOG entry for what follows the dialect and what
stays out. The original entry:

Approximate highlighting for the indented dialect. The correct fix is a
dedicated indented-sass TextMate grammar (a curated upstream fetch +
scope-mapping pass), not a code change here. Demand has not justified
the grammar-sourcing work.

### 7. Startup: rack UI construction (~200–400ms EDT during restore)
*Numbers superseded (currency pass v2.153.1): the shelf holds 53 built-in devices
now, and v1.38.0 measured the window at 1.4–2.7 s with zero processes spawned
at boot, about 90% of it the module system scanning the cluster. The won't-fix
verdict below still holds; its figures are from v1.26.0.*

The palette builds all 39 device entries during window-system restore.
**Measured in v1.26.0**: `scripts/boot-smoke-test.sh` reports a 7-second
cold boot-to-exit on a fresh userdir — dominated by JVM warm-up and
first-run module install/enable, not by the palette. The rack shelf's
~0.3s is under 5% of cold boot and sits inside platform window restore.
Deferring shelf population to first paint would shave a fraction of a
second off a 7s boot in exchange for lazy-init complexity and real
regression risk. **Verdict: won't fix until a profiler names the palette
specifically** — the boot-smoke number says it isn't the bottleneck.

## Open — deferred deliberately, with reasons (added v1.39.0)

The v1.39.0 idiom review put five senior-RCP lenses on the codebase (Lookup/
services/actions, window system, FileSystems/DataObjects, threading/platform
utilities, module wiring). Twelve cheap-and-clearly-right fixes shipped; what
follows is what the review *deliberately did not fix*.

### 29. The rack IS the context system — not OpenProjects/actionsGlobalContext — CLOSED v1.45.0, remainder DECIDED v1.192.0
The platform models "the current project" as `OpenProjects` plus selection via
`Utilities.actionsGlobalContext()`; NMOX models it as ONE globally aimed rack
(`RackService.getRack().getProjectDir()`), read directly by every module.
**Worked as its own release in v1.45.0** — the core of the migration shipped:
a real aim now publishes to `OpenProjects` (the bridge in RackService:
findProject → open + setMainProject on a background lane, with a re-entrancy
flag so WebProjectOpenedHook's echo terminates on OUR guard, passive aims —
fresh-boot ~/NMOX, persisted window state, the follower — provably never
resolving platform projects, and a never-close law source-gated); the three
aim-owning windows (Task Rack, Project Studio, Workbench) publish the aimed
directory's DataFolder node via `setActivatedNodes` (AimNodePublisher:
off-EDT resolve, EDT delivery, equality-guarded, componentShowing-gated so
hidden boot tabs resolve nothing); and the git chip's Show Changes / Diff /
Annotate returned as `createContextAwareInstance` invocations against that
same node, with an honest Team-menu fallback. **v1.48.0 took two more
remainders**: Project Studio's file tree publishes the selected FILE's
DataObject node (AimNodePublisher generalized to files; selection refines
the aim node, cleared selection falls back to it, distinct-target storms
coalesce on the single lane — never an emptied-out selection), and
NpmExplorer publishes the found Node project's node (null opinion when no
project, so the registry keeps the last real selection; its hand-read
registry fallback stays — it serves aims with no Node project, a case the
publish can't cover — now skipping our own published node so a re-aim
away from a project can't echo it back). **Still open, deliberately —
Kit actions only**: context-sensitive action registrations (PWA Kit,
Standards Kit, Classic Kit still always-enabled and scolding at runtime),
because focus-keyed enablement would disable them while the editor is
focused — a UX regression masquerading as idiom.

### 32. DiagnosticsBus duplicates the platform's editor-hints/task-list plumbing — CLOSED (v1.49.0)
The v1.49.0 recon corrected the item's premise before a line was written:
`RackSquiggler` never drew its own squiggles — it has rendered via
`HintsController.setErrors` (Document overload, ERROR/WARNING severities,
"[tool] " hover prefix) since it shipped, so the editor-hints half was
already platform plumbing and stays byte-identical (its subscription
lifecycle was audited clean in v1.36.0). The REAL gap was the Task List
half: findings for files no editor had open were invisible, and nothing
was listable. Closed by `RackFindingsTaskScanner` (editor/diagnostics), a
`PushTaskScanner` layer-registered under `TaskList/Scanners` so the Task
List framework instantiates it lazily on first scan — zero boot cost, and
the bus's late-subscriber replay catches it up. Severity rides the
platform's own `nb-tasklist-error`/`nb-tasklist-warning` groups (a custom
group would erase the window's severity axis); the tool name rides the
task text, matching the squiggle hover exactly; `File`→`FileObject` via
the house `FileUtil.toFileObject(FileUtil.normalizeFile(f))`. The
replace-per-run semantics live in a pure core (`RackFindings`: a fresh
batch returns every file the OLD batch touched, empty list = clear, and
one tool going clean never erases another tool's rows on the same file) —
extracted because the SPI's `Callback` is final with a package-private
constructor, so the clear logic had to live where a plain test can reach
it. DiagnosticsBus itself STAYS: it is the transport, storm-law-tested,
and both renderers are subscribers. Evidence: `RackFindingsTest` (8,
clear-on-rerun mutation-proven — deleting the old-batch union fails 3
tests) + `RackDiagnosticsWiringTest` (4 source-gates: HintsController
pinned with no Annotation path, layer registration pinned, no-EDT pinned,
headless factory + null-scope deactivation contract).

### 33. All seven studios live in the `editor` mode — DECIDED v1.192.0: won't move (see plan.md)
Documents opened later interleave with seven permanently-open tool tabs in one
tab well; idiomatic RCP reserves `editor` for documents and docks tool windows
in their own modes. A custom `studios` wsmode (plus a TopComponentGroup for
the Docker/DB/Contract runtime cluster, and a look at whether three default-
open explorer-side trees are two too many) is the direction. **Deferred**: the
suite-tabs-first layout IS the discovery design (v1.29.0), and moving modes
churns every user's persisted layout — do it deliberately, with migration,
or not at all.

### 34. ProgressHandle gaps — CLOSED (v1.44.0, last sliver v1.48.0)
DB Studio connect and infra cloud sync run under finally-guarded
ProgressHandles (per-provider ticks on sync) since v1.44.0; the last
sliver — the web3 artifact walk — closed in v1.48.0 (scanWithProgress:
one indeterminate finally-guarded handle both rescan paths route
through, source-gate-tested so a bare scan call can't sneak back). No
cancel wiring anywhere, deliberately — none of the three ops has an
interrupt seam (DB cancel aborts statements, not connects; the artifact
walk is one uninterruptible Files.walk; commented at each site). The
debounce half closed with #16.

### 35. No @OnStop seam — all shutdown work rides JVM hooks
Blessed for what we use it for: process reaping must survive System.exit and
SIGTERM, which skip @OnStop, so hooks strictly dominate there. But any FUTURE
teardown that needs platform APIs still alive (flushing through NetBeans IO,
keyring handles) has no home today. **Noted so the first such need adds a
ModuleInstall/@OnStop rather than misusing a hook.**

### 36. FileTreePanel remains a raw JTree over java.io.File — CLOSED v1.64.0
The tree half is done: `FileTreePanel` is now an `ExplorerManager.Provider`
over a `BeanTreeView` on the root's `DataFolder` node delegate. It gained
what the ledger asked for — real DataObject file-type icons, the full
platform node menu (Open/Cut/Copy/Delete/Rename/Tools/Properties, a superset
of the old custom menu), git branch annotation, and lazy off-EDT children —
at ~230 fewer lines, live-verified end to end. The visual-regression risk the
deferral cited was retired by the click-through, not assumed away. Laws kept
with their incidents: root resolve OFF the EDT with newer-aim-wins (the
v1.33.1 TCC storm, `RootResolver` seam test-pinned); heavy dirs childless (no
100k-file misclick storm); external edits via `FileUtil.refreshFor`.
**Still open here** (smaller, unrelated): kit wizards still raw-write
possibly-open `index.html` (bounded — wire-in flows on files rarely open at
that moment), and three mtime pollers (FileWatcher/ArtifactPulse/
WorkspaceFilePulse) share a shape a `StampPoller` seam could unify.
*(v2.154.0: WorkspaceFilePulse became `core.util.FilePulse` in v2.7.0, and
`ArtifactPulse` now drives a FilePulse for `.nmoxweb3.json` instead of copying
its stamp diff, keeping only the artifact-tree diff a single-file pulse cannot
express. `FileWatcher` stays separate on purpose: it is a debounced recursive
tree watcher with skip-dirs, not a file stamp.)*

## Closed — every item here was delivered (added v1.38.1)

### 27. ~~The Breakpoints window never lists DAP breakpoints~~ — CLOSED v2.154.0: it lists them; a filter hid them
**Re-walked 2026-09-14 on the 2.153.0 portable (RELEASE310).** One DAP
breakpoint was seeded through the platform's own persistence
(`debugger.breakpoints.dap` in `config/Services/org-netbeans-modules-debugger-Settings.properties`,
read by lsp-client's `BreakpointsReader`), because a gutter click cannot be
delivered from the background. With the folder AIMED, the window listed
`app.js:3` with its enabled checkbox. With the same breakpoint and the file
opened on its own, the window was empty while the gutter still marked line 3.
The cause is spi-debugger-ui's `BreakpointGroup.createGroups`, which reads
`Breakpoints.fromOpenProjects` (default **true**) and skips a breakpoint whose
`GroupProperties.getProjects()` are not open. The v1.38.1 walk predates the
v1.45.0 OpenProjects bridge, so its project was never "open". Not a platform
defect: the user guide now says what the window shows and names the
**From Opened Projects Only** toggle under *Breakpoint Groups*. The original entry:

Found by the v1.38.1 DX pass: set a JS breakpoint, hit it inside a live HTTP
request — Window ▸ Debugging ▸ Breakpoints stays empty, during and after the
session. Reproduced identically with a **Python** breakpoint, which runs
entirely on the platform's own DAP path and touches none of our code, so this
is not an NMOX regression. The machinery all appears present: spi-debugger-ui
registers BreakpointsTreeModel/NodeModel under `Debugger/BreakpointsView`, and
lsp-client registers its own `BreakpointModel` there plus a
`DAPBreakpointActionProvider` that calls `DebuggerManager.addBreakpoint`. Yet
the view shows nothing. Consequence for users: the editor gutter is the only
breakpoint manager — no disable, no conditions, no delete-all, no overview.
**Deferred**: fixing it means either finding the upstream defect (a day of
platform archaeology in a view-model chain we don't own) or shipping our own
TreeModel/NodeModel for DAPLineBreakpoint — a real sprint, and one that would
fork behaviour from stock NetBeans. Worth reporting upstream first. The user
guide now says plainly that breakpoints are managed in the gutter, because a
silently empty window is worse than a documented limit.

## Open — deferred deliberately, with reasons (added v1.43.0)

### 39. ~~Browser debugging: a page's Web Workers sit paused, not undebugged~~ — CLOSED v2.156.0: each worker is a session of its own
**Closed 2026-09-15 with item 25, by the same mechanism.** The platform's
DAP client has a door for exactly this: `DAPDebugger.attachedChildSession`
is a `@JsonRequest` the adapter side sends with a `config` holding
`__jsDebugChildServer` (a port) and `name`; the client dials the port and
starts a NEW debug session with `initialize` + a bare `attach`. `DapProxy`
now answers every `startDebugging` after the first with that request, on
the link the target was raised on, each backed by a one-shot loopback relay
that dials the adapter, translates the bare `attach` into the target's
`launch` (its `__pendingTargetId` configuration) and maps the answer back.
`RealChromeIntegrationTest.shouldDebugWebWorkerAsItsOwnSession` proves it
against real headless Chrome: `app.js` starts `new Worker('worker.js')`,
the offer arrives on the root client, and worker.js:2 hits inside the
worker's session. The original entry follows for the record.

Recon-proven (v1.43.0 transcripts): for `pwa-chrome` the page target's
`startDebugging` arrives on the parent link and `DapProxy` splices it —
but Web Worker targets arrive as further `startDebugging` reverse
requests on the CHILD link, and a worker whose request is answered but
never attached **never starts running** (verified live: zero worker
messages in 8s, whether the proxy answers success or failure — there is
no browser-side equivalent of `autoAttachChildProcesses: false` to
suppress the target). Node children at least run undebugged (item 25);
browser workers stall. Consequence: a page whose core logic lives in a
worker will appear hung under "Debug in Chrome (breakpoints)". Same root
cause as item 25 — the platform's single-session DAP client — and the
same fix: the N-session client/multiplexer sprint. Recorded so the first
"my page hangs in the debugger" report finds its reason.

### 40. On Windows, only the product's Stop reaps the browser — not disconnect
The v1.43.0 recon pinned that a DAP `disconnect` alone reaps the whole
browser via js-debug's `cleanUp: wholeBrowser` default (zero Chrome procs
3s after disconnect). That holds on macOS and Linux; the Windows CI lane
proved it does NOT hold there. js-debug renames the launched browser
process, which snaps the parent-PID chain its forceful cleanup — and our
own `descendants()` walk — relies on (the same MSYS/rename genealogy break
recorded in item 38), so Chrome's detached tree outlives `disconnect`.
This is **not** a product bug: `BrowserDebugAction`'s session cleanup runs
`JsDebugServer.stop() -> ProcessSupport.killTreeAndWait` on every teardown
path, so Stop leaves zero orphans on Windows too. The debt is that the
platform reaper, not js-debug, is load-bearing on Windows — a real fix for
the underlying rename-breaks-the-tree problem needs Job Objects (outside
pure Java), tracked jointly with item 38. `RealChromeIntegrationTest` pins
the honest split: mac/Linux prove disconnect-alone; every OS proves Stop.

## Open — deferred deliberately, with reasons (added v1.42.0)

### 37. ~~Windows runs the tests, not the assembled-app probes~~ — CLOSED by 3.5.0 (the boot half)
**Closed for the boot smoke test.** `scripts/boot-smoke-test.sh` drives
`nmoxstudio64.exe` under Git Bash and the Windows lane of `build-and-test`
runs it on every pull request; the walk workflow ran it first (exit 0, no
install or enable failures in the module log, boot to exit in 10 s). The
rendering probe stays on Linux and macOS: what it guards, the editor's
resolved colours, is the same Java code on every OS, and the 3.5 walks'
pictures show the dark scheme on Windows. The entry as written:

The boot smoke test and rendering probe run on Linux (xvfb) and macOS
only. Windows would need the .exe launcher path in boot-smoke-test.sh
(it drives bin/nmoxstudio, a POSIX script) and an answer for the
runner's non-interactive desktop. The windows-installer-check workflow
already byte-verifies the installer; the missing piece is booting the
assembled cluster. **Deferred**: the test suite is the payload of the
Windows lane; the launcher work is its own small sprint.

### 38. killTree cannot see through Git Bash's process genealogy
On Windows, MSYS breaks the parent-PID chain at exec, so a grandchild
spawned via Git Bash sh is invisible to ProcessHandle.descendants() —
the same reason taskkill /T fails on such trees. Proven on the runner
(evidence in each carve-out's comment: ProcessSupportTest's disable
since v1.42.0, and the POSIX-only exit halves of NpmRunLaneTest,
DeviceRunsJoinTheStopTest and StopAllReadsStoppedTest).
runBounded still returns bounded (worst case the drain tail waits
2×5s). The real fix is Windows Job Objects via JNA/FFM. **Deferred**:
matters only if rack/SOLDER-style Git-Bash commands run under
runBounded timeouts on Windows; no such path ships today. Documented
in killTree's javadoc so nobody trusts the sweep there.

A second cost, closed rather than deferred: those three fixtures each
spawned a `sleep` and then aborted on the assumption, so on Windows an
unreachable grandchild outlived the method holding its `@TempDir` as a
working directory — Windows will not remove a directory that is a live
process's cwd, and JUnit failed the method with "Failed to close
extension context". An intermittent red on a green sha, one full CI
cycle each time. The fixtures now hold themselves alive on a shell
builtin and spawn nothing, so the abort has nothing to strand; the
kill's blindness is unchanged.

## Closed — every item here was delivered (added v1.37.0)

### 25. ~~One debug session per run: child processes run undebugged~~ — CLOSED v2.156.0: every child process and worker is a session of its own
**Closed 2026-09-15.** The "platform change" this entry waited on already
existed one module over: the RELEASE310 lsp-client's `DAPDebugger` answers
an `attachedChildSession` request by opening a further session on a port.
`DapProxy` keeps the first target spliced flat (unchanged) and offers every
further `startDebugging` — a `child_process.fork`, a `worker_threads`
Worker, a grandchild raised on a child's link — through that door via a
one-shot `ChildRelay`; `DapDebugAction` no longer sets
`autoAttachChildProcesses: false`. `RealJsDebugIntegrationTest.shouldDebugChildProcessesAndWorkersAsSessions`
runs the real adapter over `parent.js` → fork `child.js` → `new Worker(worker.js)`
and sees breakpoints hit at parent.js:3, child.js:2 and worker.js:2, each
in its own session; `DapProxyTest` pins the relay, the grandchild link and
teardown with three mutants by name. Item 39 (browser workers) closed with
it. One honest ceiling (v2.160.0 review): the GRANDCHILD shape — a worker of
a forked child, offered on the child's own relay link — is pinned by
`DapProxyTest` against a fake platform only; both E2Es saw the worker raised
on the root link (the program starts it), so no real `DAPDebugger` has yet
answered an offer arriving on a child session. The original entry follows
for the record.

js-debug is a *multi-session* adapter: after `launch` it sends a
`startDebugging` reverse request per debug target, expecting the client
to open another socket. The platform's `DAPConfiguration` is
single-session and cannot dial a second one, so `DapProxy` splices
exactly **one** child session onto the client's connection and the
launch config sets `autoAttachChildProcesses: false`. Consequence: a
script that forks (a worker, a `child_process.spawn`) debugs the parent
only — the children run at full speed instead of stopping at a
breakpoint. This is the honest failure: the alternative (leaving
auto-attach on) makes js-debug ask for sessions the client can't open,
and the debuggee pauses forever waiting for an attach that never comes.
Fixing it properly means either a platform change (a DAP client that
accepts N sessions) or the proxy synthesizing multiple pseudo-clients
and multiplexing their UIs — the second is a sprint, not a patch.
**Deferred**: single-target debugging is the overwhelmingly common case,
and the current behaviour is "children don't break" rather than "the
session hangs." Browser/Chrome debugging shipped in v1.43.0 on the same
one-child splice; it hits the same ceiling, with the harsher worker
consequence recorded as item 39.

## Open — deferred deliberately, with reasons (added v1.36.0)

The v1.36.0 senior review fixed everything cheap-and-clearly-right its
six audit lenses confirmed (see CHANGELOG). What follows is what the
audit found and the sprint *deliberately did not fix*, each with the
reason it can wait.

### 18. CommandExecutor exit detection — still unreproduced (the stale-run half was fixed in v2.186.0)
Two hardening ideas from the lifecycle audit: drive exit from
`process.onExit()` with a bounded drain (today a forcibly-killed
process whose pipes linger can delay `onFinished`), and a per-launch
generation counter so a stale run's `onFinished` can't drop the gate of
the run that replaced it. Both are engine-core changes under the
device-contract tests; neither has a reproduced failure in the wild.
Queued behind a reproduction or the next engine sprint.

**The second half was real, and it was not narrow.** The entry queued both ideas
behind "a reproduction or the next engine sprint", and the reproduction came back
positive on the first try: **press a serve device's DEV twice.**

`RackDevice.exec` guarded only the half it owned (`if (running == pending)
running = null;`) and then called `onExit.accept(code)` UNCONDITIONALLY. Because
`exec` ends the previous run with `Handle.kill()` — which TERMs a tree and returns
ASYNCHRONOUSLY — the replaced run's exit lands after `exec` has returned and after
the replacement has raised its gates. The `PendingHandle`'s second-exec-cancels-
first contract (v1.57.0) is honoured, but "cancelled" only stops the SPAWN: the
cancelled run still reports, and the device acts on the report.

**On a serve device the damage is permanent.** `ViteDevice.dev()` raises `serving`
once, right after `launch()` returns, and `onFinished` is the only thing that
lowers it — so a stale exit leaves the gate LOW for the entire life of a dev
server that is up, and with it the `ServingRegistry` entry: the ⇄ chip, ⌘I Live
Servers, VITALS and BEACON targeting. That is v1.93.0's law ("the serving gate
never lies") failing from the other direction, which is the shape the entry
itself predicted.

**The fix is not at the choke point, deliberately.** Swallowing a replaced run's
exit inside `exec` would reverse a shipped decision — `AsyncExecTest.secondExec
CancelsFirstPending` pins that a replaced run still reports, and the frozen Device
SPI relies on it — and would strand chains. So `exec` gained a `RunExit` form that
tells a completing run whether a later launch replaced it; the plain `IntConsumer`
form is untouched. The generation (`RackDevice.launchSeq`) is opened BEFORE the
kill, not after, and that ordering is pinned by a device that fires the replaced
run's exit from INSIDE the kill that replaces it — deterministic, rather than
documented as an equivalent mutant.

**The first half stays open and stays unreproduced**, and the reproduction never
led into it: driving exit from `process.onExit()` with a bounded drain would
SHORTEN this window but could not close it, because the window is created by
`kill()` returning before the process dies.

### 19. Rack polish cluster: undo across presets, trigger bookkeeping — CLOSED (v1.50.0)
See "Closed by v1.50.0" below.

### 21. Platform autoupdate modules ship with no update center — CLOSED (v1.51.0)
See "Closed by v1.51.0" below.

### 23. org.json rides in 8 module copies (~710 KB total) — CLOSED (v1.50.0)
See "Closed by v1.50.0" below.

### 24. ~~i18n: ~450 user-visible strings are hardcoded~~ — CLOSED by the l10n arc, v2.97.0–v2.153.0 (currency pass v2.153.1)
The product speaks fifteen languages; `docs/engineering/l10n-completion.md` records
every covered surface with its gate and every ceiling with its measurement.
Ledger 85 opened the arc. The original entry:

The house style is deliberate English-only UI (Bundle.properties exists
only where the platform requires it). Recording the reality: NMOX
Studio is not localizable today, and making it so is a dedicated
sprint's worth of @Messages migration, not incremental cleanup.

## Open — deferred deliberately, with reasons (added v1.35.0)

### 14. Connections: what the corpus callosum deliberately doesn't carry
v1.35.0 wired the parts together (ServingRegistry, ManifestPulse, studio
auto-reload, Docker→DB offers); v1.35.1 closed its three small IOUs
(php -S serving registration, SelfWriteTracker→core, API Studio re-aim
following). Still deferred, with reasons:
- **A public plugin-facing event API** — the registry and pulse stay
  module-internal until an external consumer exists. *(v2.153.1: the first
  external consumer arrived as an agent, not a plugin. The Agent Port (MCP)
  reads servings and runs since v2.54.0 and pushes their changes since v2.84.0,
  read-only. A Java event API for Device SPI plugins still waits for a plugin
  author who needs one.)*
- **Docker offers beyond databases** (redis/rabbitmq/…) — DB engines
  only; other services have no studio to offer into yet.
- **WebSocket/live push** — polling registries are honest and simple;
  revisit only if a real lag complaint appears.

## Open — deferred deliberately, with reasons (added v1.34.0)

### 13. Classic web: the second shelf stays deferred
v1.34.0 made jQuery/MooTools/Prototype/Backbone/Knockout, Webpack/Grunt/
Gulp/Bower, CoffeeScript, and manifest-less script-tag sites first-class.
Deliberately NOT built, with reasons:
- **YUI / Dojo / ExtJS completion + kit entries** — genuinely rarer in
  surviving codebases, and ExtJS licensing complicates bundling; the
  script-tag detection still names them in no way that misleads (they
  simply aren't badged). Add per demand, one catalog JSON block each.
- **Dedicated AngularJS 1.x tooling** — such projects open fine via the
  script-tag/bower/grunt support; HALO stays Angular 2+. A 1.x-specific
  device would imply migration tooling we don't have.
- **RequireJS / Browserify build lanes** — in the wild these run via
  package.json scripts, which FORGE already executes; a dedicated lane
  would duplicate the npm-script path for near-zero reach.
- **jQuery 1.x→3.x migration assistant** — the EOL chip is honest
  awareness; automated rewriting (deprecated API scan + jquery-migrate
  wiring) is a real feature for a future sprint, not a checkbox.
- **Literate CoffeeScript (.litcoffee)** — rides the source.coffee
  grammar approximately (the .sass/SCSS-style honesty note applies).

## Open — deferred deliberately, with reasons (added v1.33.0)

### 12. Contract Studio never signs — and that's the design, not the debt
No private-key handling of any kind: sends/deploys work only against a
devnet's unlocked accounts (eth_sendTransaction); remote networks are
read-only in the Studio. Revisit only with a hardware-wallet story
where the key still never enters the IDE. What IS deferred:
- ~~**Tuple/struct ABI parameters**~~ — CLOSED v2.154.0: encode, decode and
  events through a type tree (`AbiType`), a strict square-bracket literal
  (`AbiLiteral`) whose refusals name the component and position, the money
  law inside structs, bounded decode. Walked on Anvil: `place` with a struct
  mined, `orderAt(0)` decoded with field names, `cast call` agreeing. The
  original entry: parsed (functions list fine) but
  refused at encode time with a pointer to `cast`. Build when a real
  project needs it; the encoding is mechanical but the form UX isn't.
- ~~**eth_subscribe websockets**~~ — CLOSED v2.155.0: the JDK's HttpClient
  does ship a WebSocket builder. Watch subscribes to `newHeads` and `logs`
  where the network has a WS endpoint (an explicit `wsUrl` in
  `.nmoxweb3.json`, or a loopback `http(s)` RPC read as `ws(s)` on the same
  port, which covers anvil); remote gateways and secret networks keep polling
  because their WS paths are not guessed. One `WatchReconciler` session owns
  the cursors both lanes share, generation-guarded; a dropped socket falls back
  to the 2 s poller after the last streamed block, logs de-duplicated by
  transaction hash and log index; each message capped at 1 MB. Live-proven
  against anvil 1.8.1 through a proxy cut mid-stream: blocks 2–4 streamed,
  5–6 polled, every block and log exactly once. Remainder: the network dialog
  has no `wsUrl` field (set it in the workspace file). The original entry: the
  Watch pane polls at 2s, honest and simple; the shared HttpClient has no WS.
  Revisit if devnet watching ever feels laggy.
- ~~**Vyper / non-EVM chains (Solana, Move, ink!)**~~ — CLOSED v2.155.0 for
  Vyper: the toolchain now exists (Foundry compiles `.vy` when `vyper` is
  installed, and the artifact tree reads `out/`), so `.vy`/`.vyi` are editor
  citizens — the tintinweb grammar (MIT, sha256-pinned), `#` comments,
  decorator completion, a Navigator outline, a Doctor probe. No Vyper language
  server or project kind: Foundry carries the build. The original entry:
  grammar-only support would mislead without a toolchain behind it. *(v2.153.1:
  the non-EVM half shipped WITH toolchains — STELLAR and ANCHOR on the rack,
  Cairo and Move verticals, and eleven chains in the Contract Kit, v1.130.0–
  v1.153.0.)*
- ~~**slither as a rack lane**~~ — CLOSED v2.155.0: PURITY's LINTER knob gains
  `slither` (appended, position 8; AUTO picks it on a Foundry project). The
  Python-env story is refusal, not installation: without slither on PATH the
  lane greys with the Doctor's own hint and spawns nothing, and slither's
  missing-compiler traceback becomes one sentence. Findings come from slither's
  `--json` report (a file, because one stdout line would pass the pump's line
  cap), read capped at 8 MB, into DiagnosticsBus. The original entry: Doctor
  probes it and hints the install; running it well needs a Python-env story.
  TYPEGUARD's solhint lane covers day-to-day linting.
- **Foundry project template** — `forge init` does it better (pulls
  forge-std, sets remappings); a wizard shelling out to it is a later
  nicety. *(v2.153.1: covered since v1.139.0 — File ▸ Add to Project ▸
  Contract Kit scaffolds a Foundry project with its test and notes. A
  wizard that runs `forge init` itself still does not exist.)*

## Open — deferred deliberately, with reasons (added v1.29.0)

### 10. ~~DB Studio: Mongo cancel is a no-op; cursors read firstBatch only~~ — CLOSED v2.155.0
Cursors follow `getMore` up to the row cap (`MongoCursorPager`), mark the
result truncated when more remained, and release abandoned cursors with
`killCursors`. Cancel is a server-side kill: the 5.11 driver ignores a thread
interrupt mid-read (measured: the first live cancel waited out a 20 s scan),
so each backend carries a unique application name and Cancel ends its own
operations found by `currentOp {$ownOps, appName}` with `killOp`. Proven on a
real `mongo:7` (250 documents paged; a cap of 150 left zero open cursors; a
slow query stopped 38 ms after Cancel with the connection still answering).
An uncapped read is bounded at 1,000,000 documents. The original entry:

Driver-level operation kill and `getMore` continuation are real work with
a small v1 audience; both are documented in the backend javadoc and the
UI truncation flag is honest about partial reads.

### 11. DB Studio: no live Mongo/Couch integration tests
The parse/command/flatten logic is seam-tested against canned responses
(the DigitalOceanClient idiom); SQLite carries the real end-to-end JDBC
burden in CI. Live-server tests would need containers in CI — revisit if
a regression ever slips through the seams.

## Open — deferred deliberately, with reasons (added v1.28.0)

### 8. No MySQL/MariaDB learning space
Learning-space REPLs launch a local interpreter the user types into;
`mysql`/`mariadb` clients need a live server to connect to, which breaks
the zero-setup type-in-and-learn model. The SQLite space already teaches
SQL against a real engine, and the Database Explorer (ships in the box)
covers working with live MySQL. Revisit only if a self-contained embedded
option (e.g. a bundled mariadb --no-defaults sandbox) proves practical.

### 45. Tailwind CSS language server — blocked on the platform LSP client (v1.62.0 recon)

Built, live-tested, and PULLED before ship. The platform binds multiple
LanguageServerProviders per mime (verified in LSPBindings bytecode:
project2MimeType2Server keys ServerDescriptions per provider), so the
registration side works — the server started, detected the fixture's
Tailwind v4 project ("Using bundled version of tailwindcss: v4.1.15"),
and built its selectors. But tailwindcss-language-server then calls
`client/registerCapability`, and the platform's LanguageClientImpl
throws `java.lang.UnsupportedOperationException` at
`org.eclipse.lsp4j.services.LanguageClient.registerCapability` — the
server logs "Unhandled rejection ... Internal error" and never answers
a completion request ("No suggestions" in a class attribute, two SEVERE
stacks per session). A server that spawns but cannot answer is worse
than none, so the feature waits on the platform client growing dynamic
capability registration (same waits-on-platform family as ledger 25/39).
Re-test on each NetBeans platform bump: the working detection gate +
tests lived at editor/lsp (v1.62.0 sprint branch history) and can be
restored verbatim.

**Re-checked for RELEASE310 (v2.153.1, 2026-09-14), the bump v2.35.0 made:**
`javap -p` on `org.netbeans.modules.lsp.client.bindings.LanguageClientImpl` in
`org-netbeans-modules-lsp-client-RELEASE310.jar` declares no `registerCapability`,
so lsp4j's default method still throws. The deferral holds; check again on
the next platform bump.

## Closed by v1.70.0 (the functional web)

- **Elm/ReScript/PureScript verticals**; detection honesty (NODE outranks
  them beside a package.json) test-pinned.
- Two live-drive bugs fixed with tests: InteractiveProcess never stripped
  ANSI (masked until a color-emitting REPL arrived); the Elm learning
  space pinned the user's compiler version (a space must never).
- js-debug readiness deadline 10s→30s — a real cold-machine fix a windows
  docs-gate surfaced, not a CI-only widening.

## Closed by v1.69.0 (the indie stacks)

- **Julia's half-support finished**: the grammar/outline/LSP/space half had
  shipped long ago with no ProjectKind and no lanes; now complete.
- **Nim/D/Racket verticals** on the Gleam recipe; `globDir` extracted so the
  next extension-detected manifest is one predicate, not a copied walker.
- Odin evaluated and skipped with a reason (no manifest to detect); D's
  learning space skipped with a reason (no standard REPL).

## Closed by the v1.63.0–v1.67.0 runs (workspaces + the platform tree + the console family)

- **Ledger 36 tree half (v1.64.0)**: FileTreePanel rewritten as an
  ExplorerManager.Provider over BeanTreeView on the real DataFolder node;
  the deferral's visual-regression premise retired by live click-through.
  Review-hardened in v1.65.1 (reopen survives; VELOCITY serving parity).
- **WAYPOINT workspaces (v1.63.0)** + the knob pending-selection restore
  (v1.63.1) + export portability (v1.63.2) + preset discoverability
  (v1.63.3).
- **The framework-console family completed (v1.65.0–v1.67.0)**: VELOCITY
  (Vite), COSMOS (Astro), KINETIC (SvelteKit), NIMBUS (Nuxt) — 50 devices.

## Closed by the v1.59.0–v1.62.0 overnight run (the web-toolchain sweep)

- **Node package-manager truth (v1.60.0)**: every AUTO lane (CRATE,
  NPM-9000, IDE Run/Build/Test/Clean, NPM Explorer, the New Project
  wizard's install) resolves npm/yarn/pnpm from the corepack
  `packageManager` pin, then the lockfile — never npm-in-a-pnpm-repo.
  pnpm-lock.yaml/yarn.lock joined ManifestPulse (18 names).
- **Biome lanes (v1.61.0)**: biome.json flips PURITY (appended `auto`
  LINTER default) and GLOSS to biome with honest `--write` fix spelling,
  `[biome]` diagnostics, and LCD counts; PREFLIGHT counts it as a lint
  config.
- **Gleam vertical + Doctor backfill + docs truth (v1.59.0)**; **journey
  polish (v1.62.0)**: one ~/NMOX workspace, manager-aware wizard install
  with the pre-trust blessing written in place.
- Item 45 (Tailwind LSP, waits-on-platform) was OPENED by this run with
  live evidence and a restore path — see above.
- **Workspaces vertical (v1.63.0–v1.63.2, same night)**: WAYPOINT (46th
  device) + Workspaces core + Rack.workspaceOverride; the Knob
  pendingSelection fix (saved dynamic selections survive reload — latent
  since v1.0); CI export forward-slash portability (found by the review
  pass's composition pin on the windows lane).

## Closed by v1.51.0 (the update center)

### 21. Platform autoupdate modules ship with no update center — CLOSED
The autoupdate stack (services/ui/cli) always shipped in our platform
cluster; what was missing was a provider for it to read. v1.51.0 wires
both ends:

- **App side** (`ui/layer.xml`): a classic
  `Services/AutoupdateType/*.instance` registration
  (`AutoupdateCatalogFactory.createUpdateProvider` — attribute names
  `url`/`enabled`/`category`/`trusted` verified against the shipped
  autoupdate-services jar, not folklore). "NMOX Studio Updates" is
  enabled, STANDARD, and points at
  `https://github.com/NMOX/NMOX-Studio/releases/latest/download/updates.xml`.
- **The /latest/ redirect trick**: GitHub 302s
  `releases/latest/download/<asset>` to the newest release's asset
  (curl-verified, survives the factory's appended query params), so a
  shipped app follows every future release with no code change. Inside
  the catalog, though, each NBM URL is ABSOLUTE and pinned to its own
  tag (`releases/download/v<version>/<module>.nbm`): the platform
  resolves relative distribution URLs against the *pre-redirect*
  catalog URI (AutoupdateCatalogParser bytecode — it never sees the 302
  target), so relative URLs would let a cached older catalog download
  newer "latest" NBM bytes and fail its own SHA-512 digests.
- **Release side**: the linux lane runs `scripts/build-update-site.sh`
  (`nbm:autoupdate` + gates: exactly the 11 product modules, the
  never-shipped sample template pruned — the aggregator walks
  `session.getAllProjects()`, which ignores `-pl`, and its
  `updateSiteIncludes` filter only applies to nbm-application projects,
  both verified against the 14.5 mojo) and uploads `updates.xml`(+.gz)
  and the 11 NBMs as ADDITIONAL release assets; the six existing asset
  names are untouched. NBM spec versions ride the ledger-20 scheme
  (root `<spec.version>`, stamped from the tag), which is what makes an
  update *offer* meaningful at all.
- **No boot fetch**: the registration is inert layer XML; the platform
  checks on user action (Tools ▸ Plugins, Help ▸ Check for Updates) or
  its own schedule — default `EVERY_WEEK`, evaluated ~500 ms after the
  UI is ready and re-evaluated daily (decompiled
  AutoupdateCheckScheduler/AutoupdateSettings; user-tunable in Plugins ▸
  Settings). Zero-boot-spawns law untouched. Dev builds carry real spec
  versions, so a same-version catalog offers nothing — no special-casing.
- Gated by `UpdateCenterTest` (ui, 5 tests: registration shape + exact
  URL, Bundle display name, workflow ships catalog + NBMs
  (line-anchored — `updates.xml.gz` masks a substring check, found by
  mutation), script pins absolute URLs, catalog-shape when a local site
  exists) — URL and workflow mutations proven to fail it — plus the
  script's own runtime gates on every release.

**NBM signing** (v1.58.0): a `sign-nbms` root-pom profile activates on
`-Dnbm.keystore`, and the release workflow decodes a base64 keystore secret
to sign every module NBM — OFF by default (no secret → unsigned, the
historical behavior), turned on by adding three repo secrets
(docs/engineering/nbm-signing.md); the signing mechanism is
jarsigner-verified with a throwaway keystore. Still manual: the vendored
js-debug adapter still rides full-app releases only (ledger 26). The
Plugins UI can now also install third-party NBMs, which is new surface
we deliberately do not gate.

## Closed by v1.50.0 (the housekeeping release)

### 19. Rack polish cluster: undo across presets, trigger bookkeeping — CLOSED
The three sub-bugs in the one undo/presets neighborhood, each with a test
that fails on the pre-fix code:

- **Undo bled across a preset/patch load** (the load-bearing one).
  Loading a preset or patch replaced the rack's contents while undo
  capture was ON, so the pre-load removals and additions stayed on the
  stack — ⌘Z after a load peeled the just-loaded patch apart device by
  device and, past that, resurrected the PREVIOUS patch's structure (undo
  edits that predate the current patch). Fixed at THE single choke point
  every load routes through: `RackIO.fromJson` clears the undo history
  after replacing the contents, so the Presets menu
  (`RackTopComponent` → `fromJson`), the Load Patch button and
  RackService's project-switch autoload (both via `RackIO.load` →
  `fromJson`) are all covered. RackService keeps its own
  `clearUndoHistory()` after a project switch with no patch file — that
  path never reaches `fromJson`. Test: load patch A, edit, load preset B,
  assert ⌘Z cannot cross B's load (`RackUndoTest.presetLoadClearsUndoHistory`;
  mutation-proven — removing the clear fails it).
- **`lastTriggerAt` entries survived device removal.** `disconnect()` and
  `removeCable()` dropped a severed cable's trigger-cooldown entry, but
  `removeDevice` severed cables in bulk and left their entries in the map
  for the life of the rack. `removeDevice` now drops each dead cable's
  entry; undo re-adds the same cable objects verbatim (no stale
  cooldown). Test: trigger a cable, remove its source device, assert the
  map no longer tracks it (`RackUndoTest.removeDeviceDropsTriggerBookkeeping`;
  mutation-proven via a `tracksTrigger` test seam).
- **TAIL/TEMPO showed stale displays on undo re-attach.** Undo of a
  removal re-attaches the SAME instance, but `dispose()` had stopped the
  follow poll / transport clock while leaving the FOLLOW switch, EYE led,
  CLOCK switch and tick LCD untouched — the faceplate read "armed" while
  nothing ran. Both devices now re-run their existing display/timer sync
  (`sync()` / `syncTimer()`) from an `onAttached()` override, which fires
  on every (re-)attach and is a no-op on a fresh switch-off add. Test:
  arm, remove, undo — the timer must be running again
  (`RackReattachSyncTest`; mutation-proven). All fixes stayed rack-local
  and did not regress the v1.44.0 listener-symmetry / async-panic tests.

### 23. org.json rides in 8 module copies (~710 KB total) — CLOSED
The eight module copies STAY — module classloaders make a shared org.json
wrapper ClassCastException territory (ledger item 3, re-confirmed). What
centralized is only the VERSION STRING: a single `<orgjson.version>` in
the root pom, referenced by all eight module poms (`core`, `rack`,
`tools`, `editor`, `apiclient`, `dbstudio`, `web3`, `infra`), so
Dependabot bumps every copy in one PR. Byte-verified after the build: all
eight resolve to `org.json:json:20260522`. `OrgJsonVersionGateTest`
(application) fails if any module declares a hardcoded org.json version
instead of the property, or if the root property goes missing. What did
NOT change: the number of copies, the actual version, and the per-module
`RackIO`/`GraphIO`/`WorkspaceIO` glue (ledger 3 — per-module by
necessity).

## Closed by v1.47.0 (spec versions)

### 20. Module spec versions are frozen at 1.0 — CLOSED
Every module manifest now carries the product version (1.47.0, not the
pom-derived 1.0) as its `OpenIDE-Module-Specification-Version`, and it
tracks a single root property. Design chosen — and the two rejected
candidates, with evidence: **(a) reactor version bump** (all 13 poms or
`${revision}` CI-friendly versions) was rejected because the release
flow is deliberately `versions:set`-free — the tag is the only version
source, stamped at build time, and the gated pipeline's local `mvn
install` steps would hit `${revision}`-in-parent resolution edge cases
for zero extra benefit; **(b) jar-plugin `manifestEntries`** was tried
first and *does not work*: maven-archiver lets the `<manifestFile>`
(the nbm-generated manifest, which always contains the pom-derived
spec version) win over configured entries on conflicting keys — tested
on a real build, the jar stayed 1.0. (Rack's ledger-31 Friends entry
still rides `manifestEntries` fine because nbm:manifest never emits
that key — merge vs. override.) What shipped is **(c) the plugin's own
seam**: `nbm:manifest` keeps source-manifest entries verbatim
(`conditionallyAddAttribute`), so every module's
`src/main/nbm/manifest.mf` declares
`OpenIDE-Module-Specification-Version: ${spec.version}`, a root
`filter-nbm-source-manifest` resources execution interpolates it into
`target/nbm-manifest/manifest.mf`, and the root pluginManagement points
`<sourceManifestFile>` there. One property (`<spec.version>` in the
root pom) moves all 12 manifests; the release workflow stamps the
tag's version over it in the same three per-OS steps that stamp
branding's `currentVersion` (branding's committed "NMOX Studio 1.0"
stays — `Versions.extract` treats 1.0 as a dev build and that gate
keeps dev launches out of the update check). The payoff beyond
cosmetics: because the reactor packages each module before its
dependents' `nbm:manifest` runs, the generated
`OpenIDE-Module-Module-Dependencies` now read the real version off the
dependency jar — `org.nmox.NMOX.Studio.core > 1.47.0` — so a module
jar dropped into an older install is **refused by the module loader**
instead of surfacing as LinkageError at call time (the ledger-30
hardening this item was always waiting on). Byte-verified in all 11
shipped module jars; `SpecVersionGateTest` (application) pins the
mechanism both ways — every module manifest on the app's classpath
equals the injected `${spec.version}`, and every source manifest
carries the literal placeholder (never a hardcoded number) — so a
future release cannot half-bump.

## Closed by v1.46.0 (the soft-dependency release)

### 30. `catch (LinkageError)` as the soft-dependency mechanism — CLOSED
The idiomatic shape shipped: core exports `org.nmox.studio.core.spi`
with two small facades — `ProjectAim` (projectDir/aim/recentProjects,
projectChanged listeners, manifest listeners) and `LiveServings`
(snapshot + coarse listeners, the Serving record) — and rack publishes
thin `@ServiceProvider` adapters (`RackProjectAim`, `RackLiveServings`;
no logic moved, listener wrappers mapped so add/remove stay symmetric
and a double-add never double-delivers). 31 of the ~55 catch sites
converted to `find()`-and-branch-on-null (apiclient 6, web3 6,
dbstudio 5, project 6, tools 4, infra 2, ui 1 — plus ServingBridge/
BaseUrlOffer/ChainAutoConnect retyped to the facade); **apiclient,
web3 and infra dropped their rack Maven dependency entirely** (pinned
by RackSoftDependencyTest in each: lookups null, rack classes not even
loadable). What stayed, with reasons at each site: dbstudio keeps the
rack dep for `FileWatcher` and `DockerClient` (no core facade — their
two guards are marked KEPT), project keeps it for the Workbench's rack
UI surface (AimNodePublisher/NewProjectDialog/DockerPanel/FileLink/
LegacyWeb; 4 KEPT guards on window-system-touching classes), tools for
CommandExecutor/ProjectInspector, editor/ui hard-depend as before; and
every catch guarding genuinely-optional PLATFORM modules (Keyring in
CloudTokens/Passwords/RpcSecrets, NotificationDisplayer, editor kits,
ConnectionManager, core's terminal-emulator probe, rack's own platform
guards) is legitimate and untouched. `SoftDependencyGateTest` (core)
pins per-file catch counts — zero at converted sites, exact counts at
mixed files — and walks apiclient/web3/infra asserting no main source
names a rack package; mutation-proven (re-adding a catch fails it).
TrustGate was deliberately NOT facaded: editor's rack dependency must
stay for CommandExecutor/DiagnosticsBus regardless, so a trust facade
would remove neither the idiom nor a dependency. The spec-vs-
implementation-version hardening rides with ledger #20 as before.

### 31. rack's public packages have no OpenIDE-Module-Friends — CLOSED
`OpenIDE-Module-Friends: org.nmox.NMOX.Studio.editor, …tools,
…project, …ui, …dbstudio` — exactly the five first-party modules that
still compile against rack after #30 (apiclient/web3/infra no longer
do, so they're not friends). nbm-maven-plugin has no friends
parameter; the entry rides maven-jar-plugin `manifestEntries`, the
same mechanism as the layer entry, and was byte-verified in the built
jar's manifest alongside the unchanged Public-Packages. The module
system now refuses any non-listed dependent, so no external plugin can
grow a claim on rack internals. **The SDK story shipped in v1.55.0**
(the Device SPI, `core.spi.device`): it validated exactly this design —
plugins extend through a small frozen contract in *core*, never through
rack internals, and rack stays friend-locked. `rack.model` stays
exported: the friends list makes narrowing it non-urgent, and
Rack/RackDevice types appear in `rack.service` signatures anyway. Core
deliberately stays friend-less — its exports (process/util/http, the
`spi` soft-dependency facades, and now the `spi.device` Device SPI) ARE
the intended public surface, blessed by the v1.36 and v1.56 audits.

## Closed by v1.44.0 (the debt sweep)

### 15. panic() blocked the EDT on Stop All and the switch guard — CLOSED
Interactive stops now run on `RequestProcessor("Rack Stop", 4)` via
`Rack.stopAllAsync`/`stopAsync`; completion marshals to the EDT, the
switch swap proceeds only in the callback (dialog unchanged), Stop All
disables while a pass is in flight, and the status line says "Stopping
N tools…". The old path held the EDT 1,513ms per SIGTERM-proof device —
measured by the regression test, which fails on the synchronous code.
The shutdown reaper's panics stay synchronous, source-gate-pinned.

### 16. Studio workspace saves ran on the EDT debounce — CLOSED
The one careful pass: all four studios snapshot workspace JSON on the
EDT and write on a dedicated single-throughput SaveLane; write+stamp
are one lane task and every foreign-vs-own verdict rides the same lane
behind pending writes, so a poll can never see a write without its
stamp; componentClosed and every workspace read drain the lane
(bounded ms). No existing module RP was safe (throughput >1, or shared
with multi-second cloud ops) — hence the named lanes. DbWorkspaceIO,
the last non-atomic workspace writer, went AtomicFiles in passing.
(The ledger text was imprecise: dbstudio/web3 had no debounce timers —
they saved synchronously per action; same treatment.) 4× SaveLaneTest
storm/EDT/close-flush tests + 4× wiring source gates.

### 17. RackPanel / RackTopComponent constructor-wired listeners — CLOSED
Attach moved to addNotify/componentOpened with a rebuild/re-label
re-sync, detach to removeNotify/componentClosed (the v1.35 symmetry
idiom); lifecycle tests in the Workbench shape prove open/close/reopen
keeps exactly one registration and a preset loaded into a closed
window renders on reopen. Mutation-proven against the ctor wiring.

### 22. netbeans.default_userdir_root boot warning — CLOSED
Launcher-free fix: an @OnStart setter (UpdateCheck) derives the value
from Places.getUserDirectory().getParent() before any autoupdate
consumer touches it. Both conf attempts word-split on "Application
Support"; code sidesteps every launcher parser on all three OSes.

### 26. Vendored js-debug invisible to the SBOM — CLOSED
The release workflow appends a hand-written CycloneDX component (purl,
MIT, the NOTICE's sha256) to the aggregate BOM. Still invisible to
Dependabot — bumps stay manual per NOTICE — but the SBOM no longer has
a blind spot. Bump the workflow constant and the NOTICE together.

**2026-11-13: the adapter moved from v1.117.0 to v1.140.1** (upstream's
security release for CVE-2026-70094). What was done, what proved it and
what did not:

- *The tree.* `js-debug-dap-v1.140.1.tar.gz` (1,249,566 bytes, sha256
  `c72fab31…927faf`, checked against the digest GitHub publishes for the
  asset before unpacking), extracted verbatim as v1.117.0 was. The old
  tree was byte-identical to its own tarball; the two tarballs hold the
  same 60 files and nine differ.
- *The protocol.* Nothing this product leans on moved. Upstream's source
  between the tags does not touch the DAP server's entry point, the
  session binder, `startDebugging`, output capture or termination; the
  command line and the READY line read the same in both bundles. Every
  real-adapter test gave the same verdict on both adapters with nothing
  skipped (Node 22.9.0, Google Chrome): `RealJsDebugIntegrationTest` 7,
  `RealChromeIntegrationTest` 2, and the 84 tests of the debug package.
- *The Node floor rose, and that is the user-visible change.* The new
  bundle does not load under Node 18.20.8 (`SyntaxError: Invalid flags
  supplied to RegExp constructor 'v'`, from the `@sindresorhus/is` that
  got 16 brings; got moved 11 → 16 upstream); v1.117.0 started there.
  `JsDebugServer.MIN_NODE_MAJOR` (20, the release that brought the `v`
  flag) refuses an older Node by name before the adapter is spawned, in
  fifteen languages, where the user used to read "js-debug exited
  immediately (exit 1) — is the debug adapter installed?". got 16
  declares Node 22 and the user guide says 22. **Node 20 and 21 were not
  measured** (neither is on the machine that did the bump): they pass
  the refusal, and whether attach's `/json/version` fetch works there is
  unknown. Raising the constant to 22 is a one-line decision.
- *The CVE.* The advisory's defect is VS Code's startup auto-attach
  reading `debug.javascript.terminalOptions` from an untrusted
  workspace; the fix marks that setting restricted in the extension's
  generated `package.json`. The DAP-server tarball has no `package.json`
  and `terminalOptions` is in no script of either tarball (only as a
  label key in `package.nls.json`), so that half was never in what we
  ship. The release's second fix IS in the bundle:
  the diagnostics report (`createDiagnostics`, a js-debug custom
  request) wrote unescaped launch-configuration JSON into a `<script>`
  in an HTML file under the temp dir. Nothing in this product sends that
  request (no occurrence in our source; the platform's DAP client was
  not decompiled to prove it never does), so it is believed unreachable
  here, and v1.140.1 closes it either way.
- *The SBOM row said the wrong license.* The v1.207.0 relicense swept
  the hand-written js-debug row from MIT to Apache-2.0, and
  `LicenseConsistencyGateTest` then pinned that literal as "the SBOM
  says Apache-2.0" — the only license id in `release.yml`. The row says
  MIT again and the gate holds it to the adapter's own LICENSE, and the
  row's version and sha256 to the NOTICE. Nothing asserts the PRODUCT's
  license in the published SBOM, and nothing did: the root pom has no
  `<licenses>` element for CycloneDX to read. Open, small.
- *Not proven.* No breakpoint was walked in the assembled app, and the
  refusal was never seen on a status line. The two walks that matter
  most: **Debug File on a Node script that forks a child** (a breakpoint
  in each; two sessions in the Sessions window, the Output tab showing
  the program's lines, zero `node` left after Stop), and **Debug in
  Chrome on a served page** (breakpoint hits, Stop closes the browser
  and leaves no Chrome). Also unrun: the Windows and Linux lanes, the
  cluster's language gates over the fourteen new translations of the
  refusal, and `mvn verify` (SpotBugs, JaCoCo floors).

### 28. Window-menu items showed no accelerator — CLOSED
Every advertised chord now has a Keymaps/NetBeans shadow invoking the
same action as its Shortcuts registration, so Window-menu (and Open
Folder's File-menu) items show their accelerators. WindowShortcutsTest
pins each shadow's chord AND target instance against the source
registration — the two mechanisms can no longer drift (the v1.38.1
failure class, now structurally impossible for our windows).

## Closed by v1.36.0 (the senior review sprint)

A six-lens read-only audit (platform/module shape, device/process
lifecycle, listener symmetry, timers, EDT & process hygiene, API
quality & house laws) followed by fixes for everything it proved. The
audit's strongest result was negative space: the orphan-process
guarantee, the storm laws, the Keyring boundaries, and the v1.35
listener-symmetry pass all **held** under adversarial reading. What it
caught clustered in the two oldest surfaces and in the *mutation* half
of code whose read half was fixed in earlier wars. Highlights (full
list in CHANGELOG 1.36.0):

- ~~Infra Designer attached its listeners in the constructor and removed
  them on close — one close/reopen killed auto-save, disabled the
  never-clobber dirty guard, and could write project A's design into
  project B's `.nmoxinfra.json`~~ — listeners attach per-open, reopen
  re-loads, close flushes the debounce, save failures warn once.
- ~~DockerClient read stdout to EOF before starting its 15s timeout —
  a wedged daemon pinned all four pool threads forever and silently
  bricked every Docker feature until restart~~ — drain threads + real
  timeout (regression test fails on the old code). The same
  read-before-timeout idiom died at four more sites via the new
  `ProcessSupport.runBounded` (PortScanner was eating commonPool
  threads app-wide; CommandProbe, ProjectTemplates, NpmService).
- ~~New Project ran template writes + four git spawns on the EDT;
  Experiments discard/promote ran recursive deletes and git on the
  EDT; file-tree delete could beachball for minutes on node_modules~~
  — all on RequestProcessors with the dialogs honestly locked.
- ~~A corrupt studio workspace file loaded as empty and the first edit
  autosaved emptiness over the user's original (sharpest case: web3's
  deployment address book)~~ — all four studios keep a `.bak` of the
  unreadable original and say so.
- ~~Infra cloud API tokens lived in plaintext Preferences while every
  sibling secret rode the OS keychain~~ — Keyring with a migration
  that deletes the pref only after the keychain save succeeds.
- ~~The editor layer.xml's hand-written JS loader actions collided with
  the annotation-generated set (three same-position warnings, Tools/
  Properties rendered mid-menu); duplicate `Editors` folders; a dead
  type-mismatched editor-kit entry; four ⌘I category position
  collisions~~ — annotations own loader wiring; one merged folder;
  renumbered categories.
- ~~Dead code shipped: the never-consumed `tools.build` service (with a
  latent pipe deadlock), v0.x `CodeIndexService` (two executors, a
  watch loop that died on first exception), the sample module in the
  product, a dead `deployment`/update-site profile, a wildcard ui
  export, a dead ui→tools dependency~~ — all deleted; net −3,000 lines.
- ~~A deleted-mid-serve device could leave a ghost ⇄ serving entry, and
  a queued signal could launch a process into a disposed device~~ —
  dispose deregisters; a disposed flag (cleared on undo re-attach)
  guards the router and exec.
- ~~The v1.22 JOptionPane eviction missed exactly one; 15
  printStackTrace sites could pop the red exception dialog for routine
  races (worst: a malformed package.json the user is mid-edit on)~~ —
  DialogDisplayer / named-logger INFO/FINE, with the 11 identical
  completion bodies collapsed into one tested helper.

Also closed here: **v1.33's REPL-INSTALL item** (the argv-split entry
below the classic-web section) was actually fixed in v1.35.1 — compound
catalog commands run via `/bin/sh -lc`; SOLDER keeps its no-shell
stance for user-typed commands. Removed from the open list where it had
lingered.

## Closed by v1.32.0 (DB Studio 2, the working-DBA sprint)

### 9. DB Studio results are read-only — CLOSED
Built as its own sprint, exactly as the deferral prescribed. The
primary-key plumbing is `EditGate` (single-table SELECT parse +
column-metadata PK check, off-EDT, with an honest reason string for
every refusal); the dirty-state UX is `EditSession`/`EditableResultsModel`
(tinted cells, pending-edits chip, Revert); the write path is
`UpdateBuilder` (dialect-quoted, PK-addressed UPDATEs shown verbatim in
an Apply preview before running, stop-on-first-failure, re-run-for-truth
after). Document engines stay read-only by design — the gate says so in
words rather than silently refusing. Deliberate v1 limits, recorded
here: PK cells are not editable (the key addresses the row), NULL PK
originals are refused (grid can't distinguish SQL NULL from a 'NULL'
string), typing `NULL` into a cell means SQL NULL, and INSERT/DELETE
remain console work.

## Closed by v1.27.0 (the coverage sprint)

- ~~Thin/absent test coverage in several modules (ui at 0.4%, project at
  12%, tools at 21%) and no coverage floor at all on ui/project~~ — ~320
  new unit tests raised every module's testable-surface coverage; all
  eight code modules now carry an enforced JaCoCo floor. Coverage is now
  measured on the **testable surface**: pure-Swing windows/dialogs/canvases
  are excluded at the root pom, each a named class with a written reason
  (see the `<excludes>` block and [[coverage-measured-on-testable-surface]]).
- ~~`WorkspaceTrust` persisted all trusted paths as one joined preference
  value that could exceed java.util.prefs' 8 KB per-value cap and break
  trust on a long-lived install~~ — **v1.27.0**, rewritten to one entry
  per path (hash key + path value) with legacy-key migration; regression
  test trusts 200 long paths without overflow. Invisible on CI (fresh
  prefs each run); surfaced only once the local suite accumulated enough
  trusted paths.

## Closed by v1.26.0 (the complete-system sprint)

- ~~**0a.** Quick Search didn't index API Studio requests or infra
  nodes~~ — ⌘I now finds both: `ApiRequestSearchProvider` walks every
  collection's requests (method + name) and opens the request in API
  Studio; `InfraNodeSearchProvider` finds infra nodes by name/kind and
  selects them on the canvas. Registered via each module's layer.xml
  QuickSearch category. Cross-tab search is real now, not deferred.
- ~~**0b.** "Sync from DigitalOcean" was DO-only~~ — now **"Sync from
  cloud"**, multi-provider: DigitalOcean (13 endpoints), Hetzner Cloud
  (servers/networks/load-balancers/volumes/firewalls/floating-ips), and
  Cloudflare (zones → DNS records). Per-provider failure isolation —
  one cloud's outage or bad token never aborts the others; outcomes
  surface honestly per provider. Dedupe-by-id refreshes existing nodes
  in place rather than stacking duplicates. R2 buckets stay out (no
  addressable id), consistent with v1.23.
- ~~**0c (SOLDER half).** CI export covered step devices but not
  SOLDER~~ — SOLDER (CMD) now exports as a GitHub Actions `run:` step.
  PREFLIGHT deliberately stays out: it's the local ship-gate, and in CI
  the workflow *is* the gate — exporting it would be a check auditing
  itself. That half is a decision, written here, not an omission.
- ~~**0d.** TAIL and TEMPO didn't resurrect~~ — both now report
  `isResumable()` from their arm switch (FOLLOW / CLOCK) and re-arm on
  `resume()`. They resurrect after a crash without reporting `isLive()`
  (which stays process-only, so the status line's "running" count never
  swells with timers). SessionState.capture() now snapshots
  `isResumable()` devices, not just live processes.
- ~~**0e.** Outline coverage stopped at 35 mimes~~ — added heuristic
  outline extraction for Haskell, OCaml, R, Perl, Julia, F#, Crystal,
  and Zig. Navigator (⌘7) now populates for 43 mimes.
- ~~**0f.** The update check's opt-out had no Options UI~~ — Tools >
  Options > NMOX Studio now has a "Check for updates on startup"
  checkbox bound to the `updateCheck` preference. No more hidden pref.

Plus one capability that wasn't on the ledger but belonged in a
complete system:

- **Rack undo/redo** — every structural rack edit (add/remove/move
  device, connect/disconnect cable) is now reversible. ⌘Z / ⇧⌘Z, a
  100-deep bounded history, inverse ops that restore a removed device
  *with its cables re-patched*. Bulk operations (default-rack load,
  patch autoload) are explicitly non-undoable so the history starts
  clean. Guarded by RackUndoTest.

## Closed by v1.22.0 (Snow Leopard)

- ~~UTF-8 charsets implicit at 12 I/O sites (session state, CI export,
  package.json parsing)~~ — explicit everywhere.
- ~~Wizard disk I/O + PNG encoding on the EDT~~ — RequestProcessor +
  EDT hop for the report.
- ~~API Studio autosave failed silently (chronic failure = silent data
  loss)~~ — warns once per failure streak + logs.
- ~~Status-line and session-snapshot timers never stopped~~ —
  lifecycle-bound.
- ~~Command relaunch skewed a running command's elapsed readout~~ —
  per-launch capture.
- ~~PING held 50 uncapped response bodies (~3.5MB worst case)~~ —
  capped at record time.
- ~~FlightRecorder journal read+parsed synchronously at boot~~ —
  deferred off the startup path.
- ~~JOptionPane in 12 rack files (26 sites) bypassing platform theming;
  raw ex.getMessage() shown to users~~ — DialogDisplayer everywhere
  with task-oriented messages.
- ~~ProcessSupport/ToolLocator lived in rack; editor depended on rack
  for process launching; tools used raw ProcessBuilder (no PATH
  augmentation — npm "missing" when launched from Finder)~~ — promoted
  to core.process, adopted in tools; the Windows-breaking hardcoded
  /dev/null in ProjectTemplates died with it.
- ~~Four HttpClient pools; looksJson/pretty duplicated three times~~ —
  core.http.HttpClientFactory + core.util.JsonUtil.
- ~~core/ui/tools/project effectively untested; apiclient engine
  half-tested~~ — backfill + floors (see module poms).
- ~~CLAUDE.md four releases stale; ~30 v0.x aspirational docs posing as
  current; three test scripts checking classes that never existed~~ —
  truth pass: banners, updates, deletions.
