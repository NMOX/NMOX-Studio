# Tutorial: API Studio

<!-- languages -->
**English** · [Español](api-studio.es.md) · [Français](api-studio.fr.md) · [Deutsch](api-studio.de.md) · [Русский](api-studio.ru.md) · [Українська](api-studio.uk.md) · [Polski](api-studio.pl.md) · [Português (Brasil)](api-studio.pt.md) · [Bahasa Indonesia](api-studio.id.md) · [Filipino](api-studio.tl.md) · [Tiếng Việt](api-studio.vi.md) · [简体中文](api-studio.zh.md) · [हिन्दी](api-studio.hi.md) · [עברית](api-studio.he.md) · [العربية](api-studio.ar.md)
<!-- /languages -->

API Studio is a Postman-style REST workbench built into the IDE. You
build requests, run assertions against the response, and — uniquely —
every response is graded against the web's security-header standards.

![A live 200 in 331ms — and the Standards tab grading the response's security headers](../images/api-studio.png)

## Open it

`⌥⌘8`, or the **API Studio** row in the Welcome's TOOLING column.

## Steps

1. **Make a request.** In the request builder, set the method to `GET`
   and the URL to `https://httpbin.org/json`. Press **Send**. The
   response body arrives pretty-printed; the status line shows the code,
   time, and size. (A runaway response can't hurt you — bodies stream
   through an 8 MB cap.)

2. **Add an assertion.** On the **Tests** tab add `Status is 200` and
   `Body contains slideshow`. Send again — each assertion shows a green
   ✓ or red ✗ with the actual value.

3. **Read the security grade.** Open the **Standards** tab. API Studio
   grades HSTS, CSP, X-Content-Type-Options, clickjacking protection,
   Referrer-Policy and more, and gives a letter grade — the check a 2026
   web developer runs at securityheaders.com, built into every send.

4. **Use a variable.** Create an environment with `base =
   https://httpbin.org`, then set a request URL to `{{base}}/get`.
   Switch environments to repoint every request at once. If the rack has
   a live dev server, API Studio even offers its URL as `{{baseUrl}}`.

5. **Add auth safely.** On the **Auth** tab pick Bearer or Basic and
   enter a token. The token is **never** written to the committable
   `.nmoxapi.json` — it lives in the OS keychain, keyed to the request.
   A variable can be kept the same way: in **Variables…**, tick
   **Secret** on a row and its value moves to the keychain, while
   `.nmoxapi.json` keeps the name only. The first time a request would
   send a secret variable to a host, API Studio asks whether it belongs
   there and remembers a yes; and a request that carries one does not
   follow a redirect to another site on its own.

6. **Import what you already have.** The **Import…** button reads a
   pasted curl command (browser devtools' "Copy as cURL"), a
   `.http`/`.rest` request file, or an OpenAPI 3 spec (JSON or YAML) — each
   becomes real requests, and an `Authorization` header is lifted
   straight into the keychain-backed Auth field instead of landing in
   your workspace file. **Copy curl** goes the other way: the exact
   command Send would run, on your clipboard.

7. **Ask KVASIR about a bad response.** When a send comes back wrong,
   press **Explain…**. A consent dialog first tells you
   exactly what would leave your machine — method, URL with query
   *values* masked, status, safe headers (credential headers already
   dropped and counted), and a capped body — and nothing is sent until
   you say so. Decline and nothing runs; accept and the explanation
   opens as a conversation you can ask follow-ups in. When the request
   sent a secret variable or a saved token, the response's header values and its body
   stay out unless you choose **Include the Response…**, which shows
   you the exact text first.

## What you just learned

- Requests, environments, and assertions persist per-project in
  `.nmoxapi.json` (secrets excluded).
- The security grade turns "did it work" into "is it safe."
- Sends are cancellable (the Send button becomes **Cancel**) and never
  block the rest of the IDE.

## Next

- Point a request at a running rack server via the `{{baseUrl}}` offer.
- See [DB Studio](db-studio.md) for the database equivalent.
