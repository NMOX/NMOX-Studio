# Your own project templates

Since v1.293.0 the New Project wizard reads user-authored templates
from `~/.nmox/templates.d/`. Drop a JSON file there and it appears in
the wizard beside the built-ins, labelled "· yours" — no IDE build, no
plugin.

Two to copy are in
[`examples/community/templates.d/`](../examples/community/templates.d/): a Node
service with a test, and a static site.

## Schema

One template per file, files read in filename order:

```json
{
  "name": "Team API Starter",
  "description": "fastify + vitest, the way our team starts services",
  "files": {
    "package.json": "{\n  \"name\": \"{{name}}\"\n}\n",
    "src/server.js": "// {{name}} entry\n"
  }
}
```

- `name` (required) and `description` label the wizard entry.
- `files` (required) maps relative paths to file content. All of them are
  written; the order is not promised.
- `{{name}}` in any path or content is replaced with the project name —
  the same variable spelling API Studio and `.http` files use.

An editor that knows JSON Schema reads the rest from
[`docs/schemas/template.schema.json`](schemas/template.schema.json).

**A project that opens wired.** A template may carry a `.nmoxrack.json`, the
file that Save Patch writes. The new project then opens with that rack. What
it runs still asks for trust first.

## Rules

- Paths must stay inside the project: an absolute path, a `..` segment,
  a backslash, or a drive letter disqualifies the whole template (half
  a template is worse than none). So does a path through a `.git` folder,
  however it is spelled: git runs what a repository's configuration names.
  The reason appears on the status line.
- A malformed file is skipped with a status note; the other drop-ins
  still load.
- At most 200 files and 2 MB of content per template.
- Generation writes exactly the declared files — no extra `.gitignore`
  or README is added. The template is the contract.

## Share it

A template is one file too. To offer yours to everybody, put it into
`examples/community/templates.d/`, run
`mvn -pl rack -am test -Dtest=ExampleTemplatesGateTest,FileSchemasGateTest -Dsurefire.failIfNoSpecifiedTests=false`
and open a pull request, or show it first in
[Show and tell](https://github.com/NMOX/NMOX-Studio/discussions/new?category=show-and-tell).

## Trust

A drop-in is data that may have been copied from anywhere, so a custom
template never receives the pre-trust the built-ins get: the first Run
asks the normal Workspace Trust question, and the wizard's optional
dependency install asks it up front. Templates you wrote yourself are
one Trust Workspace click away; templates you did not write deserve the
prompt.

## Rack presets, the same way

Since v1.294.0 the rack's Presets menu reads `~/.nmox/presets.d/` too.
Any `.json` file there appears under the built-ins, named after the
file — and the format is exactly what Save Patch writes
(`.nmoxrack.json`). Capture a wiring you like with Save Patch, copy the
file into the drop-in dir, and it becomes a preset in every project.

## The request library

Since v1.297.0 API Studio's Import… menu reads `~/.nmox/api-library.d/`
too. Any `.http` or `.rest` file there appears under the import formats,
one click from joining the current project's workspace. Export a
collection to .http first — the export deliberately omits auth, and an
Authorization header in a library file is lifted into the OS keychain on
import, so sharing request files never shares secrets.

## Dockerize recipes

Since v1.301.0 the Docker panel's Dockerize tab reads
`~/.nmox/dockerize.d/` too. A JSON file there — `{ "name": …,
"files": { "Dockerfile": …, ".dockerignore": …, "compose.yaml": … } }` —
appears in the tab's recipe picker beside the detected-toolchain
generator, with `{{name}}` replaced by the image name. The same path
rules as templates apply: a file entry that would land outside the
project disqualifies the whole recipe.

## Doctor probes

Since v1.305.0 the Environment Doctor (Tools ▸ Environment Doctor…)
reads `~/.nmox/doctor.d/` too. Each `.json` file there adds one row to
the table, probed live through the same hardened 4-second launcher as
the built-ins and marked `· yours` in the Used-for column:

```json
{
  "tool": "kubectl",
  "purpose": "cluster ops",
  "args": ["version", "--client"],
  "install": "brew install kubectl"
}
```

`tool` and `purpose` are required; `args` defaults to `--version`;
`install` is the hint shown when the tool is missing. Because a probe
is a command the Doctor executes on open, the rules are strict: `tool`
must be a bare binary name resolved on PATH (never a path), `args`
entries must be flag-shaped (`--version`, `-v`, `version` — no paths,
spaces, or shell text), and a tool the product already probes is
skipped so one authoritative row speaks for it. A refused or malformed
file shows up in the table as a `skipped — …` row, never as a silent
absence.
