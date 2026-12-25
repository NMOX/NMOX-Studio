# Tutorial: Migrating from Postman (and Insomnia, and the browser)

<!-- languages -->
**English** · [Español](migrating-from-postman.es.md) · [Français](migrating-from-postman.fr.md) · [Deutsch](migrating-from-postman.de.md) · [Русский](migrating-from-postman.ru.md) · [Українська](migrating-from-postman.uk.md) · [Polski](migrating-from-postman.pl.md) · [Português (Brasil)](migrating-from-postman.pt.md) · [Bahasa Indonesia](migrating-from-postman.id.md) · [Filipino](migrating-from-postman.tl.md) · [Tiếng Việt](migrating-from-postman.vi.md) · [简体中文](migrating-from-postman.zh.md) · [हिन्दी](migrating-from-postman.hi.md) · [עברית](migrating-from-postman.he.md) · [العربية](migrating-from-postman.ar.md)
<!-- /languages -->

API Studio reads the files you already have: a Postman collection or
environment, an Insomnia v4 export (workspace structure and
`{{ _.templates }}` translated), a devtools HAR capture, a curl
command, a `.http` file, an OpenAPI spec.
This walk takes a real Postman export end to end, and says plainly what
crosses and what does not. The one thing NMOX Studio does differently on
purpose: **a credential the import recognises goes to your OS keychain,
not into a file you commit** — and whatever did not cross whole is listed
in an import report that stays open until you close it.

![API Studio, where imports land: the collection tree, a sent request, and its security-headers grade](../images/api-studio.png)

## Before you start

[Install NMOX Studio](../quickstart.md#1-install-one-minute) if you have
not yet: one minute, on macOS, Windows or Linux.

Export your collection from Postman: collection ▸ … ▸ Export ▸
**Collection v2.1**. (A v1 export is refused with the fix spelled
out — re-export as v2.1.) Environments export separately and import
via **Import… ▸ Postman Environment…** — plain values come in, the
environment is selected as soon as it lands, same-name imports merge
without clobbering what you already set, and a value Postman marks
*secret*, or one whose name looks like a credential, becomes a secret
variable: its value goes to your OS keychain, and the committable
`.nmoxapi.json` keeps its name only.

## Steps

1. **Open your repository first** ([how](../quickstart.md#2-open-your-project-one-minute)).
   API Studio keeps its workspace in one file, `.nmoxapi.json`, at the
   top of the project that is open, so it travels with the repository.
   With no project open, the file is `.nmoxapi.json` in your home
   folder — a different workspace from the one you see once a project
   is open. So import after you open the repository, not before.

2. **Open API Studio** (⌥⌘8 on macOS, Ctrl+Alt+8 on Windows and Linux)
   and press **Import… ▸ Postman Collection…**. Pick your exported
   `.json`.

3. **Read the import report.** If anything did not cross whole, a
   dialog lists it, one line each, and stays until you close it;
   **Copy** puts the list on your clipboard.

4. **Check what arrived.** Folders keep their identity as
   "Folder / Request" names, however long. Postman's `{{variables}}`
   import *verbatim* — they are API Studio's own syntax. Collection
   variables join your active environment. If that environment already
   gives one of those names a different value (a new workspace starts
   with `base_url` set to `http://localhost:3000`), nothing is
   overwritten: the collection's variables go into an environment of
   their own, named after the collection and selected, and the report
   says so. `:id` path variables become `{{id}}`, with the value
   Postman held for them.

5. **Look at the Auth tab of a request that had a bearer token.** The
   token is *there* — but it came in through the keychain-backed Auth
   field, not a header row, whether Postman kept it on its
   Authorization tab or as an `Authorization: Bearer …` or `Basic …`
   header. That token is not in `.nmoxapi.json`. An API key is not in
   it either: Postman's API-key auth comes in as a header or query row
   that sends a secret variable, with the key itself in the keychain.
   One kind of credential still is in the file, and the report names
   it: an `Authorization` header in a scheme other than Bearer or Basic
   stays a plain row. A variable whose name looks like a credential
   (`api_key`, `authToken`) does not stay in the file: it becomes a
   secret variable, its value in the keychain and only its name in
   `.nmoxapi.json`, and the report lists those too. **Variables…**
   shows them masked, with a **Secret** checkbox on each row. Read the
   report before you commit the file. The first time a request would
   send a secret variable to a host, API Studio asks whether it belongs
   there, and remembers a yes for that host.

6. **Look at the Tests tab.** Postman's stock checks — the status code
   is N, the response time is below N, a header is present, the body
   contains a string — become rows there, and run on every Send. No
   other script is run: there is no Postman sandbox here. The report
   says how many checks were translated and names each request whose
   script was not. A line that keeps a plain value of the answer for
   later requests, such as `pm.environment.set("token", json.token)`,
   becomes a row on the **Keep** tab.

7. **Import a browser capture.** In devtools' Network tab, "Save all
   as HAR", then **Import… ▸ HAR capture…**. Only your XHR/fetch
   traffic imports (page assets are counted out loud), session
   cookies are dropped — a captured cookie is a credential — and a
   recorded `Authorization` either moves to the keychain
   (Bearer/Basic) or is dropped and counted (anything opaque).

8. **Send one.** Pick an imported request and press **Send** — and
   read the security-header grade on the Standards tab while you're
   there. To aim the same requests at another server, **Environments…
   ▸ New Environment…** adds an environment, and the selector beside
   it switches between them.

9. **Go the other way.** **Import… ▸ Export collection to .http…**
   writes the whole collection in the REST Client dialect for any
   editor or CI runner. Auth is deliberately not in the file; each
   authed request carries a comment naming what to re-add.

## What you just learned

- Migration is one menu: curl / `.http` / OpenAPI / Postman / Insomnia /
  HAR in, `.http` out.
- A Bearer or Basic credential goes to the keychain at import, and so
  does the value of a variable whose name looks like a credential. An
  API key becomes a secret variable as well. An `Authorization` header
  in any other scheme stays a row in `.nmoxapi.json`, and the import
  report names it, so you decide before you commit.
- OAuth 2 becomes one request, first in the collection, that signs in.
  Send it once, and the requests that need its token send it.
- Refused, and said: every auth type except Bearer, Basic, API key and
  OAuth 2; any script beyond
  the stock checks and plain kept values. Saved response examples and
  descriptions do not import, and the report counts them.
- The import report lists what did not
  cross, and it stays until you close it.
