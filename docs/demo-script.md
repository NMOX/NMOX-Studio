# The five-minute demo

A script for showing NMOX Studio to a room or on a call. Seven beats,
timed, each with what to click, what the audience sees, and one line to say.
Beats 2 to 4 are a journey that the assembled app walks every night
(`demo-shop`, 3.24.33), and beat 6 was walked on 3.24.28. Walk the others once
before you stand in front of people; where a label differs, the
[user guide](user-guide.md) is right. Chords are macOS: ⌘ command, ⌥ option,
⇧ shift, ⌃ control.

The shape of it: you open a folder that somebody else wrote, and nothing of it
runs until you say so. A test fails, and the server stays off. You mend one
character and save, and the cable does the rest. It needs no key, no install and
no network. Nothing in the five minutes is a mockup.

---

## Before you start

Do all of this before the audience is watching. Two minutes, once.

- [ ] **Node 22.18 or newer** is on this machine (`node --version`). That is
      all the shop asks for.
- [ ] **You have a copy of the shop**, in a folder that this IDE has not been
      told to trust: see *The demo project* below. The question about trust is
      a part of beat 3, and it is asked once for each folder.
- [ ] **Port 4173 is free.** The shop listens there.
- [ ] **View ▸ Presentation Mode** is on. Every open editor +10 pt, the
      in-app Browser's page at 150%, the Output window and every open
      Terminal grown with them — and all of it back exactly when you
      toggle off; nothing is written to your settings.
- [ ] **View ▸ Show Keystrokes** is on. The chord you press appears in a
      pill at the bottom of the window; typed text never does, so a
      password cannot end up on the projector.
- [ ] **The Welcome tab is frontmost** — that is beat 1's opening shot.
- [ ] **Wifi:** nothing here needs it. Only the extra at the end of beat 3
      asks an AI, and that is a real call to the provider you chose.
- [ ] **Have a chat window open** (Slack, a Zoom chat, anything that
      pastes an image) for the close.

## The demo project

[`examples/demo-shop`](../examples/demo-shop/README.md) in this repository: four
things to buy, a cart, and five tests, one of which fails on purpose. Its rack
is a file beside the code, so the devices and their cables are there when the
folder opens.

Copy the folder out of a clone, to a new place for each time you show it:

```bash
cp -R examples/demo-shop ~/shop-for-tonight
```

A new copy brings the mistake back, and the IDE asks about trust again. Open
`src/cart.ts` once yourself before the room is watching: the mistake is on the
line with `quantity > ENOUGH`, and it should be `>=`.

---

## The beat sheet

| Time | Beat | Click | See | Say |
|---|---|---|---|---|
| 0:00 | 1 · Welcome and First Steps | The Welcome tab | START, FIRST STEPS, TOOLING columns; an empty checklist | "This is an IDE that keeps records — and grades itself on them." |
| 0:30 | 2 · A folder from somebody else | **Open Folder…**, ⌘9 | The Task Rack with the devices that came with the folder | "Opening it ran nothing at all." |
| 1:15 | 3 · It fails, and stays off | Tab, Tab, **TEST**, **Trust Workspace** | The cable from OK to RUN; the question; `P:4 F:1`; no server | "No green tests, no signal. No signal, no server." |
| 2:15 | 4 · One character | **WATCH**, mend `src/cart.ts`, ⌘S | The tests run by themselves, pass, and the page opens | "I saved a file. The cable did the rest." |
| 3:15 | 5 · Stand up | ⌥⌘1, **Standup…** | Today's report, written from the board's own records | "One click, and the standup is already written." |
| 3:45 | 6 · Point an agent at it | Tools ▸ **Agent Port (MCP)…**, one curl | Live IDE state as JSON; the ⌁ chip | "Read-only by construction — the build fails otherwise." |
| 4:30 | 7 · The close | Tools ▸ **Copy Editor Screenshot**, paste | A crisp 2x image of the editor tab in the chat | "Everything you saw is in the product. Go press the buttons." |

The rest of this document is the same seven beats, spelled out.

### 0:00 — Beat 1: the Welcome and First Steps

**Click:** nothing yet. The Welcome tab is already frontmost.

**See:** three columns. **START** leads with *New Experiment… ⌥⌘K*,
then *New Project…*, *New Learning Space…*, *Open Folder…*. **FIRST
STEPS** is a checklist that ticks itself from records the product keeps
— a recent project, a run, a file saved while its server is live — and
every row is a door: click it and the thing happens. **TOOLING** opens each window with its real chord. The footer
carries the version.

**Say:** "Nothing on this page is a tutorial you read. Every row is a
door, and the checklist checks itself from what you actually did."

Point at the FIRST STEPS row "Run something" — it is unticked. It will
tick itself when the tests run in beat 3, and that is worth a glance back.

### 0:30 — Beat 2: a folder that somebody else wrote

**Click:** **Open Folder…** on the Welcome tab, and choose your copy of the
shop. Then the Task Rack (⌘9).

**See:** the devices are there already: REFLEX, which watches files, VERITAS,
which runs tests, SURGE, which runs the server, and MONITOR, which shows what
they print. They came with the folder, as `.nmoxrack.json`. Nothing has run.

**Say:** "I cloned a stranger's project. Its tasks are a rack, and the rack is a
file in git. Opening it ran nothing at all."

### 1:15 — Beat 3: a test fails, and the server stays off

**Click:** **Tab**, and the rack turns round. Show the cable from the **OK** of
VERITAS to the **RUN** of SURGE. **Tab** again, and press **TEST** on VERITAS.

**See:** the question whether you trust this folder, for now its code would
run. Choose **Trust Workspace**. The tests run, and VERITAS reads `P:4 F:1`.
**FAILURES** names the one: ten mugs should cost a tenth less. SURGE stays dark.

**Say:** "It asked before the first line of their code ran. And look at the
server: no green tests, no signal. No signal, no server."

*If you have a key and a network:* drag **KVASIR** onto the rack, press
**KEY…** and then **EXPLAIN** once before the room comes in, and answer what it
asks. On the rear, click the **FAIL** of VERITAS and then the **EXPLAIN** of
KVASIR. A failing test then explains itself, and with a cable nobody presses
anything.

### 2:15 — Beat 4: one character

**Click:** **WATCH** on REFLEX. Open `src/cart.ts` (⌘P), change
`quantity > ENOUGH` to `quantity >= ENOUGH`, and press ⌘S.

**See:** REFLEX saw the save, VERITAS runs again and reads `P:5`, SURGE starts,
the **⇄ serving** chip lights, and the shop's page opens with the cart: ten
enamel mugs for €81.00.

**Say:** "I saved a file, and that is all I did. The save ran the tests, the
tests let the signal through, and the cable started the shop."

The switch is off at first on purpose. A rack that came with a folder brings its
switches off, and trusting the folder leaves them off.

### 3:15 — Beat 5: the Task Board standup in one click

**Click:** ⌥⌘1. If the board is empty, make two cards and drag one to
Doing (the demo project is fresh; a board you prepared in the
checklist reads better). Press **Standup…**.

**See:** a report in markdown, written from the board's own records —
Yesterday and Today from the cards' done stamps and clocked time,
Blockers from the register, Commits since yesterday from `git log`.
Sections with nothing to say are simply absent. One button copies it
for Slack or a PR; the status line says "Standup copied".

**Say:** "The board lives in a JSON file beside your code, so the team
shares it through git. The standup is not a form you fill in — it is
the records you already made, read back."

### 3:45 — Beat 6: the Agent Port — Tools ▸ Agent Port (MCP)… and one curl

**Click:** Tools ▸ **Agent Port (MCP)…**. Choosing it starts the port. The
dialog shows the endpoint, a per-start bearer token, and a ready-made
client config. **Copy for Claude Code** is the line Claude Code takes;
**Copy Config** puts the JSON on the clipboard for another client's
`.mcp.json`, and it holds the token, so do not commit it. For the room, one curl is the better story. Put the URL
and token in shell variables from the dialog (never on a command line
you would paste anywhere), then:

```bash
curl -s -X POST "$URL" -H "Authorization: Bearer $TOKEN" \
  -H "Content-Type: application/json" -H "Accept: application/json" \
  -d '{"jsonrpc":"2.0","id":1,"method":"tools/call","params":{"name":"ide_context","arguments":{}}}'
```

**See:** one JSON answer carrying the aimed project with its toolchain
and package manager, everything serving (the shop), everything
running with when it started, the file you are editing, the last
failure (the test from beat 3), a diagnostics count — and a line saying
Presentation Mode is on. On the status line, **⌁ agent port :N** for as
long as it listens; the chip's tooltip counts streaming agents and
names when the last request came.

**Say:** "This is the same record every other surface reads, offered to
an agent over MCP. It is read-only by construction: the build fails if
any class in that package so much as names a way to spawn a process,
write a file, or stop a run. A port that can read your IDE is never
invisible — that chip stays lit."

Close the dialog with **Stop Agent Port** when you are done, or leave
it: it dies with the IDE, and the token was never written anywhere.

### 4:30 — Beat 7: the close — Copy Editor Screenshot into the chat

**Click:** click into the editor tab with `src/cart.ts`, then Tools ▸ **Copy Editor Screenshot**. Switch to
the chat window and paste.

**See:** a crisp 2x image of the editor tab alone — toolbar, gutter,
code, minimap, no IDE chrome — landing in the chat as a picture. No
file chooser, nothing written to disk (**Save Editor Screenshot…** is
the sibling that does).

**Say:** "Everything you saw is in the shipped product, and this is how
I'll send you the code we just looked at. The install is one line; the
first experiment is one keystroke. Go press the buttons."

Then toggle View ▸ Presentation Mode off and watch every editor, the
Browser page, the Output window and the Terminal come back to exactly
where they were.

---

## When something goes wrong

**No test passes.** VERITAS reads `P:0`, and MONITOR says that this Node does
not run TypeScript. The shop's code is TypeScript and nothing translates it, so
it needs Node 22.18 or newer. Tools ▸ Environment Doctor says which Node the IDE
has found.

**The save ran nothing.** **WATCH** on REFLEX is off. Switch it on and save once
more.

**The port is busy.** SURGE and the Output say it in words: port 4173 is in use
by another program. Stop that one and press **START**. ■ (⌥⌘.) stops everything that this IDE started; if
something else has the port, SONAR in the rack names it.

**KVASIR has no answer**, if you chose the extra of beat 3. Its display says
why: no key, no network, or a consent that was not given yet. Read it out loud
and go on; the cable and the page need none of it.

**The question about trust does not come.** This folder was trusted before:
Options ▸ NMOX Studio ▸ Trusted Folders lists them. Use a new copy of the
shop.

**The Browser did not open on Run.** The server has not printed a local
address yet, or it printed one the product did not recognize. Wait for
the ⇄ chip; click it and pick Open. If there is no chip at all, read
the Output tab — a run that could not start says so on the status line
and raises a balloon whose click opens the Environment Doctor.

**The Standup is empty.** Sections with nothing to say are omitted, and
a fresh board with no done stamps, no clock and no commits has nothing
to say. Prepare the board in the checklist: two cards, one dragged to
Done, one clocked in for a minute.

## Longer versions

- **Twenty minutes, every surface:** the [Kitchen Sink](kitchen-sink.md)
  is twenty-six do/see stations across the whole product — the
  studios, the kits, the learning loop, the rack's presets and
  resurrection, and station 25, *Show it to a room*, which is this
  script's presenting family in one sitting.
- **A story, not a tour:** [A Day at Meridian](a-day-at-meridian.md)
  follows one build through every area with screenshots captured live,
  and reads well aloud.
- **The Agent Port in depth:** the [Agent Port tutorial](tutorials/agent-port.md)
  walks every primitive — tools, resources, prompts, the event stream
  and log levels — by hand with curl and with the official SDK.
- **Every feature on one page:** the [visual tour](tour.md).

---

![The shop beside its code: cart.ts with one line underlined, its structure in the Navigator, and the page of Harbour Goods on the right](images/editor.png)

![Pick element — the page, the DOM tree and the styles agree on one element](images/story-06-devtools-pick.png)
