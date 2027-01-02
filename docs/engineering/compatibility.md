# What a user keeps, and how it may change

Once somebody has a file, its format is forever. This page lists what
outlives one version of NMOX Studio on somebody's machine or in somebody's
repository, and the rule for changing each. `CompatibilityPageGateTest`
reads the project files, the drop-in folders, the markers, the keychain
names, the modules, the flags and the Agent Port's tools from the source,
and fails until a new one is here. The logs and the preferences are listed
by hand.

**The rule that covers all of it: what an older version wrote is read by
every later one, and what a newer version wrote is never damaged by an older
one.** Nothing here is renamed without the old name being read as well.

## Files in the project

People check these in, and two people on one project may run different
versions.

| File | Written by | Version it writes |
|---|---|---|
| `.nmoxapi.json` | API Studio | 6, or lower: see below |
| `.nmoxdb.json` | DB Studio | 1 |
| `.nmoxweb3.json` | Contract Studio | 1 |
| `.nmoxinfra.json` | Infra Designer | 1 |
| `.nmoxrack.json` | the rack | 1 |
| `.nmoxblocks.json` | Block Studio | 2 |
| `.nmoxtasks.json` | the Task Board | 1 |

What all seven do is held by `ProjectFileLawsTest`:

- A file from a newer version opens read-only and is never written over,
  even where its shape is one this version cannot read at all.
- A broken file is copied aside before anything is written. Where no copy
  can be made, the window is read-only.
- A file with a merge conflict in it, a file over the size limit and a file
  that is not UTF-8 are left as they are.
- Windows line ends and a byte-order mark are read.
- A save replaces the file in one step.
- No password, token, secret address or secret variable is in what it writes.
  A plain API Studio variable is written as it is, whatever it is called;
  the window warns where one looks like a key.

**To change a format:**

1. Add to it; do not rename or reuse a key. A key that has to go is still
   read.
2. Raise the version the file is written with. An older NMOX Studio then
   opens it read-only, where otherwise it would drop the new key on its next
   save and say nothing. API Studio writes the lowest version that loses
   nothing, so there the new field also needs its line in
   `WorkspaceIO.versionFor`; raising `FORMAT_VERSION` alone does nothing.
3. Put something in the new field in `ProjectFile.full()`.
4. Freeze the coming release's examples: run `ProjectFileCorpusTest` with
   `-Dnmox.compat.write=<release>`. It refuses a folder that is there. Never
   edit the folder of a release that is out.

The ids of rack devices, the option order of their knobs, the kinds of infra
nodes and the kinds of Block Studio pieces are part of these files. An id
stays. A knob is stored by position, so a new option goes at the end.

## Files in the home folder

| Folder | Holds | Described in |
|---|---|---|
| `~/.nmox/devices.d` | rack devices | [device-files.md](../device-files.md) |
| `~/.nmox/templates.d` | project templates | [project-templates.md](../project-templates.md) |
| `~/.nmox/doctor.d` | Environment Doctor probes | [project-templates.md](../project-templates.md) |
| `~/.nmox/learn-catalog.d` | learning spaces | [learning-spaces.md](../learning-spaces.md) |
| `~/.nmox/dockerize.d` | Dockerfile recipes | [project-templates.md](../project-templates.md) |
| `~/.nmox/presets.d` | rack presets | [rack-files.md](../rack-files.md) |
| `~/.nmox/api-library.d` | shared `.http` requests | [project-templates.md](../project-templates.md) |

People write these by hand and pass them on, and they carry no version. So
they only ever gain optional fields, and a word the reader does not know is a
remark on the shelf, never a refusal (`emitOk` and `emitFail`, new in 3.24.32,
are such remarks in an older version, which sends no pulse for them). A device and a template have a JSON
Schema in `docs/schemas`; a new field is a property there in the same change. (A preset is a rack file and keeps the
rack's version and rules.) A file that loaded once loads always; the examples
of every release are read back by `ProjectFileCorpusTest`.

API Studio's send history and DB Studio's console history are one person's
own and live in the IDE's user directory. The same rule holds, and they are
in the frozen examples too. Beside them, since 3.24.12, are the connections
and deployments that a project's file could not take
(`dbstudio-unsaved`, `web3-unsaved`): written in the form the project's own
file has, and gone once that file holds them.

## Markers and logs

A marker is a file whose presence means something. Renamed, the folder it
marks is no longer what it was: a learning space stops being one, and an
experiment can no longer be discarded.

| Name | Where | Means |
|---|---|---|
| `.nmox-learn` | a learning space | made from the picker; holds the space's own name |
| `.nmox-checkpoints.json` | a project somebody makes a lesson of | the checks Check My Work will run; written by hand, and Export as Learning Space takes them along |
| `.nmox-experiment` | an experiment | may be discarded whole |

The folders they are kept in stay where they are too: `~/.nmox/learn` and
`~/.nmox/experiments`.

What the IDE writes for a person to read is plain text and has no version:
`~/.nmox/irc-logs`, and in a project `.nmox/deploy-log` and
`.nmox/flight-log.txt`. An old one is never rewritten to suit a new release. `~/.nmox/ops/known_hosts` is
the list of servers a person said yes to, in ssh's own format. Losing it
asks again; nothing but that yes may add to it.

## Names in the keychain

A renamed key is a secret silently gone. These never change. One that must
is read under both names, as `nmox.oracle.apikey` still is.

| Name | Holds |
|---|---|
| `nmox.api.` and the request, or `nmox.api.var.` and the variable | API Studio's credentials |
| `nmox.project.db.`, the project folder's key and the connection | database passwords, each after its server and a line end |
| `nmox.project.web3.`, the project folder's key and the network | secret RPC addresses |
| `nmox.db.` and the connection | database passwords from before 3.24.8; copied after a yes, never written, never removed |
| `nmox.web3.` and the network | secret RPC addresses from before 3.24.8; copied after a yes, never written, never removed |
| `nmox.cloud.` and the provider | cloud tokens |
| `nmox.irc.` and the network | NickServ passwords |
| `nmox.kvasir.apikey`, `nmox.kvasir.openai.apikey`, `nmox.kvasir.google.apikey`, `nmox.kvasir.local.apikey` | KVASIR's keys |
| `nmox.oracle.apikey` | KVASIR's key from before 2.95.0; read, never written |
| `nmox.agentport.token` | the Agent Port's token |

## Preferences

Settings live under the package of the class that keeps them, so moving a
class to another package loses its settings as surely as renaming a key does.
A class that moves keeps reading the old place. The store of trusted folders
is stricter: a grant that is lost asks again, and a grant that is invented
runs a stranger's code, so nothing but the user's own yes may write one. It
lies in `org/nmox/studio/rack/service`, written out in `core`'s `TrustStore`
since the class left that package; `TrustNodeTest` holds the name.

`nmox/secrets/removed` holds a fingerprint of each keychain name whose secret
was removed. What the keychain has under such a name is not used until this
user directory has saved something there, so losing the node can bring a removed
secret back. A version before 3.24.24, or another user directory, does not
know of it: a secret saved there under a removed name has to be typed again here.

## Module names

Installed copies ask the update centre for these eleven by name. A module
that is renamed is never updated again on any machine that has the old one,
and both are then installed. They are not renamed, merged or split without a
design for the update path.

`branding`, `core`, `ui`, `editor`, `project`, `tools`, `rack`, `infra`,
`apiclient`, `dbstudio`, `web3`

## Command line

| Flag | Does |
|---|---|
| `--aim <folder>` | aims the IDE at a folder; the `nmox` command uses it |
| `--nmox-request <folder>` | how the launchers ask for files to be edited; not for people to type |

Scripts and git configurations hold these. A flag may be added. One that is
there keeps its name and what it means.

## Agent Port tools

Agents are configured with these names and allow them one by one.

`ide_context`, `project_state`, `run_history`, `live_servers`, `live_runs`,
`last_failure`, `diagnostics`, `find_symbol`, `outline`, `search_text`,
`editor_state`, `rack_devices`

A tool keeps its name, and what it takes and returns may only gain optional
fields. The port stays read-only; that is a promise to whoever allowed a
tool once.

The port speaks the protocol's revisions 2025-11-25, 2025-06-18 and 2025-03-26
(`McpProtocol.VERSIONS`) and answers in the one the agent asks for. One may be
added. One is taken away only when the specification has taken it away.

## The Device SPI

`org.nmox.studio.core.spi.device` is compiled into other people's plugins.
Nothing in it is removed, renamed or given a new required method;
`DeviceSpiShapeTest` pins its shape. See [device-spi.md](../device-spi.md).
