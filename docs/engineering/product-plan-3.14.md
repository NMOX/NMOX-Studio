# The product plan: ready for company (3.14, end of 2026)

*Written 2026-12-23. The owner is about to put NMOX Studio in front of
developers. This is the product side of that: what the evidence says, what
3.14.0 changed because of it, what is not done, and what waits on a
decision. Where a finding came from a simulated reader and not a
measurement, it says so.*

## 1. Where the product stands

Read on 2026-12-23 from GitHub's own counters.

| | |
|---|---|
| Releases published | 754 |
| Stars, forks | 3, 0 |
| Issues ever opened, discussions | 0, 0 |
| Unique visitors, last 14 days | 5 |
| Installer downloads, each of the last six releases | 10 to 14 |
| of which this repository's own workflows | at least 4 (Installed boot takes three, the update gauntlet one) |
| Update-catalog fetches, each of the last six releases | 6 to 24 |

The product was built deep and has been seen by almost nobody. Every
opinion about users in this repository's history is the maintainer's or a
simulated persona's. The first real cohort is still ahead, which sets the
order of work:

1. **Turn nobody away at the door.** A visitor who cannot start the app
   never files a bug. They leave.
2. **Make every sentence on the front page true.** A launch thread finds
   the false one within the hour.
3. **Be able to hear and to count.** With no telemetry, by promise, the
   only signals are the ones people choose to send and the ones GitHub
   already counts. Both needed a place to land.

Features come fourth. Breadth already exceeds demand by any measure above.

## 2. Who it is for

A proposal. The positioning line is the owner's decision.

- **First:** a web developer who keeps four to six tools open beside the
  editor (an API client, a database client, a Docker window, a terminal
  running scripts) and would rather have one window, with no account and
  nothing synced to anyone's cloud. In fourteen launch threads read for
  this plan, "no account, offline, plain files in git" was praised in all
  three API-client threads, and "what leaves my machine" was asked in nine
  of fourteen.
- **Second:** Angular teams. The owner decided in August to be excellent at
  Angular and to stop investing in React; the editor work since follows
  that.
- **Third:** learners. Ninety-three learning spaces, each a real project
  with a checked tutorial.
- **Not for, and the front page should not pretend otherwise:** someone
  whose work lives in thirty VS Code extensions, and someone who wants an
  agent to write the change. Extensions do not run here. The AI explains
  failures and proposes edits you accept; it is not an agent loop.

The risk in the pitch is breadth. Six of fourteen threads carried "too
much in it". The same threads tolerated breadth inside an IDE and resented
it in a single-purpose tool that grew, so the product leads with the
window, never with the count of things in it.

## 3. The funnel, stage by stage

| Stage | What was wrong | How it was found | In 3.14.0 | How it is counted now |
|---|---|---|---|---|
| See | Counts contradicted each other across the README and the website. Two pictures did not match their captions. No size, memory or network facts anywhere. A shared link previewed blank. The tour recording was four months stale | Simulated sceptical reader, then each claim checked by hand | One number per fact, a facts block, [the questions page](../faq.md), description and preview tags on the site, the recording removed | Visitors and referrers, archived daily because GitHub forgets them after fourteen days |
| Download | No page said which processor an installer was for | Install audit, checked against the release workflow | Processor and size on every download table | Downloads per installer per release |
| Install and start | **On macOS and Linux the installed app refused to start on a machine with no Java 21**, in every release through 3.13.4. An Intel Mac was told to right-click an app that could never start | Read from the launcher, then measured on a runner with every Java removed | Bundled runtime asked first. The installed boot now runs where there is no Java. An Intel Mac is told the truth and started on its own Java when it has one | The installed-boot run after every release |
| First ten minutes | The first hover on a TypeScript file returned nothing, and the only notice on screen was about git. F5 did nothing. One test could not be run from the keyboard | Simulated VS Code switcher, read from source | The one notice names code intelligence, by language, beside git. F5 starts or continues and offers the project's `launch.json` first. One click installs the TypeScript and ESLint servers and starts them for the files already open. Open Folder leaves the file tree in front. Run Focused Test has VS Code's chord | Not countable without telemetry. Questions and reports are the signal |
| Trust | **A cloned folder's own saved rack ran its code before anyone trusted it** | Measured in the assembled app with hostile fixtures | An untrusted folder's rack mounts at rest and probes wait for trust | A gate per rule |
| Migrate | A Postman import put a typed Bearer token in a committable file and dropped scripts, examples and variables without a word | Simulated Postman refugee, confirmed in the importer | The import lifts credentials, keeps variables, and reports every loss in a dialog that stays | Not countable |
| Come back, say something | The only door was a bug report | Read of the Help menu | Help ▸ Ask a Question…, discussion forms, the issue chooser points at both | Discussions and issues opened; update-catalog fetches as the nearest thing to copies in use |

## 4. What is not done, ranked

**Before the link is posted.** None of these is in 3.14.0.

1. **Re-shoot the front-door pictures.** The first picture on the README
   is an idle rack over a Grunt and jQuery demo with a black strip across
   the top, and the editor picture is nine lines of jQuery in an empty
   pane. The product looks older than it is. The cost is honest: the
   staged scene behind those pictures feeds the guide in fifteen
   languages, so changing it is one forge run per language and a read of
   every picture.
2. **Sign the Windows installer.** SmartScreen is the widest wall on the
   widest platform, and winget and Scoop both wait behind it. The lane is
   wired; the certificate is a purchase (ledger 86b).
3. **Post a welcome discussion** that links the questions page and says
   who answers. Public writing under the owner's name is the owner's.
4. **Store `FUNNEL_TOKEN`**, or accept that the daily archive holds
   downloads and stars but not visitors and referrers.

**First quarter of 2027, in order.** Each is a bet with the evidence for
it and the thing that would cancel it. The last column was added on
2026-12-26, at 3.23.1: four of the six shipped before the year ended.

| Bet | Evidence | Cancel it if | Became |
|---|---|---|---|
| TypeScript and JavaScript intelligence with nothing to install | The switcher's session ended at the first hover. 3.14.0 made the install one click that needs no reopen; it is still a global `npm install` the product does not ship, and it still needs Node | The first cohort arrives with servers installed and never mentions it | Shipped in 3.18.0: the installers carry TypeScript 7's compiler, and it needs no Node. The portable zip does not (ledger 151) |
| API Studio: a collection runner, secret variables in the keychain, multipart bodies, OAuth 2, a cookie jar | Each is a measured gap against what a Postman collection can hold. One-step import was praised in three of fourteen threads | Nobody imports a collection in the first month | Shipped: kept values 3.17.0, the runner and forms 3.19.0, the cookie jar 3.20.0, OAuth 2 3.22.0. What each left is in ledgers 152 to 154 |
| Where developers already install from: winget and Scoop after signing, Flathub or the AUR, an Intel Mac and a Linux arm64 build | Asked in six of fourteen threads. Two processors are turned away today with a portable-zip workaround | Downloads stay overwhelmingly on the three built targets | Not done. Signing is not bought, and no channel but Homebrew exists |
| KVASIR against a local or OpenAI-compatible endpoint | Own-model support was a positive trigger in two threads and a first-page question from the sceptical reader | Nobody adds a key at all | Shipped in 3.15.0. No real local server has met it yet (ledger 148) |
| DB Studio: Apply refuses an update that would change more than one row (ledger 146) | A measured defect class, open | Never. This one is correctness | Shipped in 3.16.0. What is left is ledger 149 |
| One feature list on the README, not three | The sceptical reader called it a wall in house voice | A real reader says the opposite | Shipped in 3.15.0 |

## 5. Frozen until a user asks

New contract chains, new rack devices, new languages beyond fifteen, new
studios, IRC features, Block Studio growth. Each was good work. None has a
user asking for more of it, and each new surface is a new claim the front
page has to keep true.

## 6. What to watch

With no telemetry there is no activation number, and this plan does not
invent one. What exists:

- **Copies in use, roughly:** fetches of the update catalog, per release.
  One copy asks about once a week and a person can switch the check off,
  so it is a floor that moves in the right direction.
- **The door:** visitors, referrers and downloads per installer, read as
  differences between days. Subtract the workflows' own downloads.
- **Voice:** discussions and issues opened by someone other than the
  maintainer. The first one is the milestone.
- **The first cohort, by 2027-01-31:** one release with a hundred outside
  downloads, ten pieces of unprompted feedback, one thing made by somebody
  else (a shared rack, a device, a pull request). These are proposals for
  what "it reached people" would mean, not forecasts.

`scripts/funnel-report.sh` prints all of it from the archive.

## 7. The release train

More than seven hundred and fifty releases reads as noise to a stranger, and an
update prompt every day teaches people to ignore it. From the day the link
is posted:

- One feature release a week at most. Defect fixes ship when they are
  ready, as patch releases.
- No feature release in the two days before the link is posted. The front
  page, the pictures and the release they describe should be the same
  thing for a week.
- A defect a newcomer reports is answered the same day and fixed in the
  next patch, with their report linked in the changelog. That is the
  cheapest marketing the product will ever get.

## 8. Decisions waiting on the owner

1. The Windows signing certificate (ledger 86b).
2. The positioning line, from the proposal in section 2.
3. The sentence in the questions page that says how the product is built.
   It is written as fact: most commits carry an AI co-author line. The
   sceptical reader's prediction was that a launch thread finds this in a
   minute and that saying it first is the only good version.
4. Whether to store `FUNNEL_TOKEN`.
5. A welcome discussion, and whether to pin it.
6. An Intel Mac build: a new lane and a second notarized disk image.
7. The date, so the train can stop two days before it.
8. Private vulnerability reporting, which `SECURITY.md` names and the
   repository has switched off. One switch in the repository's settings.
9. The wiki, which is switched on and empty. A stranger who opens it
   finds nothing; switching it off removes the tab.
