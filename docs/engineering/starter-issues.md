# Small things to begin with

Each of these is open, useful and small. Each names the files, what should be
true afterwards, and the command that shows it. Commands are run from the
root of a clone with JDK 25; the first run fetches the libraries.

Take one by opening a pull request. If it will take you more than a day, open
an issue first, so that nobody else does it at the same time.

## 1. One word for "debug" in Ukrainian

*For a reader of Ukrainian. No build needed.*

The app says *налагодження* and *налагоджувач*. Its Ukrainian pages mostly
say *зневадження* and *зневаджувач*, so a heading with one word leads to a
menu entry with the other. Decide which one developers use, and use it in
both places.

- Files: `docs/glossary.uk.md`, `docs/coming-from-vscode.uk.md`,
  `docs/user-guide.uk.md`, `docs/quickstart.uk.md`; or the
  `Bundle_uk.properties` files that have the other word.
- Done when: a search for the word you dropped finds nothing in either place.

## 2. Say what `{0}` is

*Java comments only; a good way to learn your way around.*

The build warns "Undocumented format parameter {0}" several hundred times. A
translator who sees `{0}` has to guess whether it is a file, a number or a
name. Above the sentence in `@Messages`, a line `"# {0} - the file's name"`
answers that and ends the warning.

- Files: start with `rack/src/main/java/org/nmox/studio/rack/RackTopComponent.java`.
  One file is enough for a pull request.
- Done when: the file is no longer named in the warnings of
  `mvn -pl rack -am compile`.

## 3. A device for a tool you use

*JSON, no Java.*

A device of the Task Rack can be one file.
[`examples/community/devices.d`](../../examples/community/devices.d) has
Docker Compose, `make`, database migrations and Terraform's plan. `just`, Task
and `pre-commit` are not there, and you may use something better still.

- How: [device-files.md](../device-files.md); New Device… under the shelf
  writes one to start from.
- Done when:
  `mvn -pl rack -am test -Dtest=ExampleDevicesGateTest,FileSchemasGateTest -Dsurefire.failIfNoSpecifiedTests=false`
  ends with `Failures: 0`.

## 4. A rack for your stack

*Made in the app, no code.*

The gallery has ten community racks: Rust, Go, Python, Next.js, Docker Compose
and others. There is none for PHP, Ruby, Java or Elixir.

- How: [rack-files.md](../rack-files.md#contribute-a-rack-to-the-gallery).
- Done when: the two commands on that page end with `Failures: 0`.

## 5. A template for a project you often start

*JSON, no Java.*

A project template can be one file too.
[`examples/community/templates.d`](../../examples/community/templates.d) has a
small Node service and a static site.

- How: [project-templates.md](../project-templates.md).
- Done when:
  `mvn -pl rack -am test -Dtest=ExampleTemplatesGateTest,FileSchemasGateTest -Dsurefire.failIfNoSpecifiedTests=false`
  ends with `Failures: 0`.

## 6. One name for the Output window

*The largest one here: all fourteen languages change together.*

In a translated app the entry in the Window menu is translated and the title
of the window it opens is not (ledger 136, which says what was done for the
debugger's windows and how).

- Files: the overlays under `branding/src/main/nbm-branding`, and each
  sentence of the documents that names the window.
- Done when: `mvn clean verify` is green; `WayfindingVocabularyTest` is the
  test that will speak up.
