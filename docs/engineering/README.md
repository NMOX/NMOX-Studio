# Engineering Documentation

Every document here is current; the v0.x-era papers were removed in
3.0.1 (see the end of this page).

## The live documents

- **[plan.md](./plan.md)** — what stands: the newest release and the
  ledger's counts, what is next, how work is done, the house laws and the
  failure patterns. For maintainers: **read this first when deciding what to
  do next.**
- **[journal.md](./journal.md)** — what each release taught, newest
  first, as it was written on the day.
- **[codebase-guide.md](./codebase-guide.md)** — a beginner's walk
  through the codebase: the five NetBeans RCP ideas everything rides on,
  four traced flows, and where each house law came from. **Read this
  first when deciding how something works.**
- **[starter-issues.md](./starter-issues.md)** — six small things to begin
  with, each with its files, what should be true afterwards, and the command
  that shows it. For somebody's first change.
- **[l10n-completion.md](./l10n-completion.md)** — what fifteen-language
  support covers, and every ceiling with the measurement behind it. The
  record that closed the i18n/l10n arc at v2.147.0.
- **[dx-plan-3.1.md](./dx-plan-3.1.md)** — the developer-experience
  plan behind 3.1: what the first-hour, VS Code switcher and contributor
  walks found, and what was built about each.
- **[dx-plan-3.2.md](./dx-plan-3.2.md)** — the plan behind 3.2: the
  second week, where a developer who stayed commits, reviews diffs and
  hands work to a coding agent, and what the walks of that week found.
- **[dx-plan-3.3.md](./dx-plan-3.3.md)** — the plan for 3.3, shipped as 3.3.0: what
  a big repository costs, measured on a 50,000-file fixture, and the units
  already written after 3.2.0.
- **[dx-plan-3.4.md](./dx-plan-3.4.md)** — the plan for 3.4, shipped as 3.4.0: what
  happens when a second developer joins, when something goes wrong, and
  when the IDE is used without a mouse or a screen.
- **[ops-hub.md](./ops-hub.md)** — the Ops Hub (3.11.0): the DevOps HUD's
  rule (a mark is a measurement or it is labeled), what it builds on,
  the architecture, the first slice, what was verified and how, and the
  roadmap.
- **[dx-plan-3.5.md](./dx-plan-3.5.md)** — the plan for 3.5, shipped as 3.5.0: what
  someone who installs the Windows or the Linux build sees, measured by
  booting and photographing the assembled app on both.
- **[product-plan-3.14.md](./product-plan-3.14.md)** — the product reading before the
  first time the product is shown to developers: where it stands, who it is for, each
  stage a newcomer passes through, what is not done in rank order, what waits on the owner.
- **[architecture-plan-3.24.md](./architecture-plan-3.24.md)** — the work
  order after 3.23.1: what the architecture needs next (the record,
  evidence, the pipeline, concentration), as packages with their proofs,
  their order and a status table. Done, except the journeys' promotion,
  which the next paper carries.
- **[work-order-3.25.md](./work-order-3.25.md)** — the work order after
  3.24.8, product and architecture in one: a question belongs to the
  project it was asked in, the front page says what the code does, the
  first hour, the release's waits, the platform's age. Packages with their
  proofs, their order and a status table. Done or held; the three that
  are not done are carried by the next paper.
- **[dx-plan-3.25.md](./dx-plan-3.25.md)** — the work order after
  3.24.27, written from a developer's seat: the first hour on a bare
  machine, the agent's day, the extender's evening, what the door shows,
  the contributor and the report. Packages with their proofs, their order
  and a status table. **Take the next package from here.**
- **[compatibility.md](./compatibility.md)** — everything a user keeps
  from one version to the next: project files, drop-ins, keychain names,
  settings, module names, flags, the Agent Port's tools and the Device
  SPI, with the rule for changing each. **Read this before you change a
  file format or rename anything on it.**
- **[dependencies.md](./dependencies.md)** — every pinned thing the
  product and its build rest on: the version, where the pin is, the gate
  that holds it, whether a bot reads it, and when it last moved. A test
  makes it from the tree, so it cannot fall behind.
- **[tech-debt.md](./tech-debt.md)** — the debt ledger: what is owed,
  what was left over, and what stands by decision, each with one status
  line. **The tables at its top are the short answer.**
- **[tech-debt-closed.md](./tech-debt-closed.md)** — every finished item
  of the ledger with its text unchanged, read by number.
- **[status-history.md](./status-history.md)** — the release-by-release
  status paragraphs and per-version notes that used to sit inside
  `CLAUDE.md`, moved out verbatim when that file outgrew the size at
  which it loads. `CHANGELOG.md` remains the full record.
- **[gates.md](./gates.md)** — every build-failing law test, grouped by
  theme, with the law it holds and where it came from. **Read this when
  your build fails on a test whose name ends in `GateTest` or
  `LedgerTest`.** A test derives the list from the source tree, so it
  cannot fall behind.
- **[signing.md](./signing.md)** — **start here for signing.** The four
  independent systems, what question each one answers, and why none
  substitutes for another: GPG checksums (every asset, every platform),
  NBM signing (self-signed by decision), Apple Developer ID (official
  since v3.0.0) and Windows Authenticode (unpurchased).
- **[nbm-signing.md](./nbm-signing.md)** — how the update
  centre's modules are signed, what the app checks before it installs one,
  and how the key is changed.
- **[release-signing.md](./release-signing.md)** — the installer lanes:
  what Apple Developer ID and Windows Authenticode cost, the accounts and
  secrets to create in one sitting, and — now that macOS has run for real
  — what the first signing run actually took, five releases of it.
- **[futures-2031.md](./futures-2031.md)** and
  **[competitive-lens.md](./competitive-lens.md)** — the two living
  backlogs: the bets argued from trajectories, and the rival's relief
  list.
- **[jdk25-fx26-dossier.md](./jdk25-fx26-dossier.md)** — the bundled-JDK
  decision, measured: JDK 25 LTS + OpenJFX 26 probed live (jlink, boot,
  the Browser's WebKit) before the baseline moved in v1.253.0.
- **[release310-dossier.md](./release310-dossier.md)** — the platform
  upgrade's measured facts (RELEASE300→310): every decompiled assumption
  re-checked, the slf4j placement root cause, the GO call's remainder.
- **[release320-dossier.md](./release320-dossier.md)** — the same for
  RELEASE310→320: measured on runners, what is identical, what moved,
  and the three things for which we wait for NetBeans 33.
- **[angular-parity.md](./angular-parity.md)** — the Angular parity
  scorecard against the reference tooling, kept current as the framework
  bet's honest ledger.
- **[agent-port-execution-dossier.md](./agent-port-execution-dossier.md)**
  — the design (not the decision) for the Agent Port's execution
  verbs: a per-session grant armed at the keyboard, lanes not
  commands, tools that appear only while armed.

Outside this directory, [CLAUDE.md](../../CLAUDE.md) is the maintainers' deep
architecture reference and [the docs index](../README.md) is the way in
for users.

Every document in this directory is current. The v0.x-era papers that
used to sit here — architecture, api-design, performance, scalability,
security, testing-strategy, technical-roadmap, implementation-guide,
team-structure and the rest — were removed in 3.0.1: **git is the
archaeology.** A banner saying "do not believe this" is still something
a reader has to open and dismiss, and a working tree of documents that
are all true is worth more than a shelf of labelled wrong ones.
`git log -- docs/engineering/` has them if you want them.
