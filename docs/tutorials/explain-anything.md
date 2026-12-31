# Tutorial: Explain anything with KVASIR

<!-- languages -->
**English** · [Español](explain-anything.es.md) · [Français](explain-anything.fr.md) · [Deutsch](explain-anything.de.md) · [Русский](explain-anything.ru.md) · [Українська](explain-anything.uk.md) · [Polski](explain-anything.pl.md) · [Português (Brasil)](explain-anything.pt.md) · [Bahasa Indonesia](explain-anything.id.md) · [Filipino](explain-anything.tl.md) · [Tiếng Việt](explain-anything.vi.md) · [简体中文](explain-anything.zh.md) · [हिन्दी](explain-anything.hi.md) · [עברית](explain-anything.he.md) · [العربية](explain-anything.ar.md)
<!-- /languages -->

KVASIR started as a rack device that explains failed runs. It now
reaches four places — the rack, the editor, API Studio, and DB Studio —
and every face follows the same three laws: **you see exactly what
would leave your machine before anything does**, **each surface earns
its own consent** (saying yes to build errors never authorizes sending
code or SQL), and **secrets can't ride along by construction** (the
disclosure is assembled by the studio that owns the data, with
credential headers dropped and passwords never in reach).

![KVASIR explaining a real failed run](../images/kvasir-explain.png)

## Before you start

One key covers all four faces — from whichever provider you choose:
Claude (Anthropic), ChatGPT (OpenAI) or Gemini (Google). Press **KEY…**
on the KVASIR faceplate to pick the provider and store its key in your
OS keychain, or export `ANTHROPIC_API_KEY`, `OPENAI_API_KEY` or
`GEMINI_API_KEY`. No key, no call — every face says so honestly. The
same **KEY…** dialog also takes a model server of your own (Ollama, LM
Studio, any OpenAI-compatible address) in place of a hosted provider;
the user guide's KVASIR section has the details.

## The four faces

1. **A failed run (the rack).** Mount KVASIR, run something that fails,
   press **EXPLAIN**. What's sent: the command, exit code, and up to
   five lines of the output that say what went wrong. See [the KVASIR
   tutorial](kvasir.md) for the full walk, including the cable that
   auto-explains a VERITAS failure hands-free.

2. **Your code (the editor).** Select code in any language →
   right-click → **Ask KVASIR About Selection…** and type a question.
   What's sent: the capped selection, file name, and language —
   nothing else from your project. This face has its *own* consent
   gate, because the failure-flow consent explicitly promises source
   never leaves the machine.

3. **An API response (API Studio).** After a send, press **Explain…**. What's sent: method, URL with query values masked,
   status, headers with credentials dropped-and-counted, and a capped
   body. Useful the moment a 401 or an odd CORS header shows up.

4. **A database error (DB Studio).** A failed statement grows an
   **Explain…** button under its error message. What's sent: the SQL
   you ran — *including its literal values, and the consent line says
   so*, because the error is usually about a literal — plus the error
   message and engine kind. Never the connection, password, or rows.

Every face opens a conversation window: ask follow-ups, and the model
sees the full history of that exchange (capped at ten exchanges, said
in the transcript). The **Fast/Deep** choice (the chosen provider's quick and strong
model) is remembered, and fixed per conversation so the transcript never lies
about who answered.

## Try it in two minutes

DB Studio is the quickest face to demo: open ⌥⌘7, make a SQLite
connection, run `SELECT * FROM user;` against a database whose table
is `users`, and press **Explain…** on the error. Read the consent
dialog before accepting — it's the product's promise, in one sentence.

## What you just learned

- Four surfaces, one seam: each studio assembles its own disclosure
  and the consent dialog quotes it verbatim.
- Declining is honored silently and completely — no window, no call.
- A result belongs to the workspace that produced it: switching
  projects clears responses and result tabs, so Explain can never
  disclose a previous project's data.
