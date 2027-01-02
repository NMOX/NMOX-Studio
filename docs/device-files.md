# Device files — write your own rack device

> **Gallery:** six ready-made devices live in
> [`examples/devices.d/`](../examples/devices.d/) and **ship installed and
> active** — every install's shelf already holds them. Four more are in
> [`examples/community/devices.d/`](../examples/community/devices.d/) and
> are on no shelf until you put them there: Docker Compose, database
> migrations, `make`, and `terraform plan`. Each is parsed and mounted by
> the build on every commit.


*New in 2.0.0.*

A **device file** is a JSON file in `~/.nmox/devices.d/`. Drop one there
and a real device appears on the rack's shelf: draggable, patchable,
undoable, saved into `.nmoxrack.json`, found by ⌘I, and recorded by the
flight recorder — indistinguishable from the fifty-three built in.

No Java, no build, no restart-with-a-plugin. The rack was the last part
of NMOX Studio you could not extend with a text editor; now it isn't.

## The quickest way in

Open the Task Rack and press **New Device…** under the shelf. It writes
`my-device.json` into `~/.nmox/devices.d/`, which works as it is, and opens
it in the editor. Change a line, save, and look at the shelf: it reads the
folder every second while you can see it.

## The shortest device that works

```json
{
  "id": "com.example.hello",
  "title": "HELLO",
  "tagline": "greets the project",
  "category": "AUTOMATE",
  "usage": "GO prints a greeting using the project's own node.\nPatch DONE onward to chain another device after it.",
  "ports": [
    { "id": "done", "label": "DONE", "direction": "OUT", "signal": "TRIGGER" }
  ],
  "buttons": [
    { "label": "GO", "role": "GO", "command": ["node", "-e", "console.log('hello')"], "emit": "done" }
  ]
}
```

Save that as `~/.nmox/devices.d/hello.json`, open the rack, and HELLO is
on the shelf under **Automate**.

## A fuller one

```json
{
  "id": "com.example.deploy",
  "title": "SHIPIT",
  "tagline": "builds and uploads the site",
  "accent": "#E0A458",
  "category": "SHIP",
  "units": 2,
  "usage": "GO builds for the dialled TARGET and uploads it; STOP halts a run in flight.\nPatch DONE into PREFLIGHT's RUN: no release begins after an upload that failed.",
  "knobs": [
    { "key": "target", "label": "TARGET", "options": ["staging", "production"] }
  ],
  "ports": [
    { "id": "go", "label": "GO", "direction": "IN", "signal": "TRIGGER" },
    { "id": "done", "label": "DONE", "direction": "OUT", "signal": "TRIGGER" },
    { "id": "out", "label": "OUT", "direction": "OUT", "signal": "DATA" }
  ],
  "lcd": { "label": "STATUS", "widthPx": 420 },
  "buttons": [
    { "label": "GO", "role": "GO", "command": ["npm", "run", "deploy:{{target}}"],
      "emitOk": "done", "trigger": "go" },
    { "label": "STOP", "role": "STOP" }
  ]
}
```

## Reference

An editor that knows JSON Schema can complete the keys and underline a
mistake. Point it at
[`docs/schemas/device.schema.json`](schemas/device.schema.json), or name the
schema in the file itself:

```text
"$schema": "https://raw.githubusercontent.com/NMOX/NMOX-Studio/main/docs/schemas/device.schema.json"
```

A key that begins with `_` is a remark of yours. Nothing reads it.

### The device

| Key | Required | Meaning |
|-----|----------|---------|
| `id` | yes | Reverse-DNS, must contain a dot. Un-dotted ids belong to the built-in fleet. This is what a saved patch stores. |
| `title` | yes | The faceplate name, in caps by convention. |
| `tagline` | yes | One line, shown on the shelf. |
| `usage` | yes | The How-to-use card. Two lines or more, over 60 characters: what it does, then a patch recipe. |
| `category` | yes | `AUTOMATE`, `VERIFY`, `SERVE`, `FRAMEWORKS`, `OBSERVE`, `SHIP`, or `UTILITY` — which shelf drawer it sits in. |
| `accent` | no | `#RRGGBB` faceplate accent. Defaults to a neutral green. |
| `units` | no | Faceplate height, 1–3. When absent, the shelf picks the smallest height whose face fits — declare it only to reserve extra room. A declared height too small for the controls refuses at load. |
| `lcd` | no | `{ "label": ..., "widthPx": 60–900 }`. Defaults to `STATUS` at 420. |

### Knobs

```json
{ "key": "target", "label": "TARGET", "options": ["staging", "production"] }
```

The `key` is what `{{key}}` substitutes in a command. The first option is
the default; the dialled position is saved with the patch.

### Ports

```json
{ "id": "done", "label": "DONE", "direction": "OUT", "signal": "TRIGGER" }
```

`direction` is `IN` or `OUT`; `signal` is `TRIGGER`, `DATA`, or `GATE`.
A `GATE` output must be labelled `RUNNING`, `SERVING`, or `ENABLE` —
gate outputs speak one vocabulary across the whole rack.

If you declare an `OUT`/`DATA` port, every output line is emitted on it,
so patching it into MONITOR shows the run with no extra wiring.

### Buttons

```json
{ "label": "GO", "role": "GO", "command": ["npm", "run", "{{target}}"],
  "emit": "done", "trigger": "go" }
```

| Key | Meaning |
|-----|---------|
| `label` | Required. Every control is named — that is also its accessible name. |
| `role` | `GO`, `STOP`, `MUTATE`, or `QUERY`. The role picks the colour; you cannot paint a red GO. |
| `command` | Required except on `STOP`: an **argv array**, not a shell line. |
| `emit` | Optional: an OUT `TRIGGER` port that pulses when the command has ended, **whether it worked or not**. |
| `emitOk` | Optional: one that pulses only when it worked. Take this one where the next device must not start after a failure. Since 3.24.32. |
| `emitFail` | Optional: one that pulses only when it failed. Since 3.24.32. |
| `trigger` | Optional: an IN `TRIGGER` port that presses this button by cable. |

A `STOP`-role button stops the running command and must not declare one
of its own. A device runs one command at a time: pressing `GO` or `MUTATE`
ends the one before, and a `QUERY`, which only looks, waits for it and says
which one still runs.

## What a device file cannot do, and why

The file is judged before it reaches the shelf, and **a file that breaks
any rule is skipped whole** — never half-loaded. The shelf shows the file
and the reason at its top; double-click the row and the file opens. Mend
it, save, and the row is gone. The rules exist because a device file names
commands that will really run:

| Refused | Reason |
|---------|--------|
| `"command": ["sh", "a \| b"]`, `;`, `&`, `>`, `<`, `` ` ``, `$(`, newlines, in any argument | A command is argv, never a shell line. It also refuses an address with two parameters, `http://localhost:3000/?a=1&b=2`: put the call into a script and run that. |
| `"command": ["./deploy.sh"]` or `["/usr/local/bin/x"]` | The tool must be a bare name found on PATH, so it is readable before it runs. |
| `"command": ["{{tool}}", …]` | A knob cannot build the tool name — the tool is a literal. |
| `{{nope}}` with no such knob | An unknown variable would run as a literal argument; better to refuse. |
| `"emit": "ghost"`, the same for `emitOk` and `emitFail` | Emit and trigger must name ports the device declares. |
| A one-line or short `usage` | The shelf law: every device explains itself. |
| An un-dotted `id`, or one already taken | Ids are identity; a patch file resolves devices by them. |
| An IN jack `start` or `serve` without one named `stop` | What a cable can start, a cable must be able to stop. |
| More than eight jacks on a side | The back panel has room for no more. |
| A `GATE` out labelled anything but `RUNNING`, `SERVING` or `ENABLE` | Gates speak one vocabulary. |
| No button, or a `STOP` with a `command` | A device does something, and a STOP stops it. |

**What is not refused, and told of all the same.** A key the format does
not know does not stop the file: a file written for a newer version still
has to load. But `emits` for `emit` gives you a cable that carries nothing,
so the shelf says `unknown key "emits" in button "GO"; did you mean
"emit"?`. It also says when two buttons have the same `trigger` (only the
last is pressed) and when something stands after the closing brace.

And the laws the **host** keeps, which no file can opt out of:

- **Workspace trust gates every spawn.** The first time a device file's
  command runs in a project, you get the same trust prompt every other
  runner raises. Declining means no process starts. (A grant covers
  subfolders too — projects under an already-trusted folder, like your
  `~/NMOX` workspace once it has been trusted, run without re-asking.)
- Button colour comes from the role, not the file.
- Ports are capped and validated against the same lexicon as built-ins.

## Living with them

- While the shelf is on screen it looks at the folder every second. Save
  a file and its card is there; delete it and the card goes.
- **A device that is already on the rack stays as it was mounted.** Take it
  off and put it on again to get what the file says now.
- One malformed file never blocks the others, or the built-in fleet.
- Device files are **not** exported to CI (`SOLDER` and the CI export
  cover the built-ins; extensions are deliberately out of that scope).

## Share it

A device is one file: send it, and whoever gets it puts it into
`~/.nmox/devices.d/`. If you share a *rack* that holds your own device, the
Share dialog names the devices that stay behind, so you can send their
files too.

To offer it to everybody:

1. Give it an id in `com.nmox.community.` and put it into
   `examples/community/devices.d/` as `<short-name>.json`.
2. Run `mvn -pl rack -am test -Dtest=ExampleDevicesGateTest,FileSchemasGateTest -Dsurefire.failIfNoSpecifiedTests=false`.
   It mounts your device for real and fails by name if a rule is broken.
3. Open a pull request.

Or show it first: the
[Show and tell](https://github.com/NMOX/NMOX-Studio/discussions/new?category=show-and-tell)
form is for devices and templates as much as for racks.

## See also

- [Write your own device](tutorials/your-own-device.md) — the tutorial
- [devices.md](devices.md) — the fifty-three built in
- [device-spi.md](device-spi.md) — the Java SPI, when a file is not enough
  (polling, long-lived connections, anything with real state; it cannot
  paint its own graphics either)
