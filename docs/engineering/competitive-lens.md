# The Competitive Lens

*Written 2026-08-29 at v2.47.1, from David's directive: read NMOX Studio
as a rival IDE's developer would — find the places where they feel
RELIEF, capture them, and build them until the relief is gone. This is
the persona-lens method (v1.210–v1.215) aimed at the product's
competitive posture instead of a user journey. It is a living document:
each relief item carries its evidence, its response, and its state.*

## Where the rival is already worried (the moat — for context)

Not the subject of this document, but the honest baseline: the task
rack and its 53 devices as a programmable, patchable surface; the six
studios over per-project files with the whole law family (atomic,
healed, keychain-only, bounded); 90 grammars / 93 learning spaces / the
teach-and-check loop; the walk-and-review culture that finds bugs
before users do; the definitive-web3 vertical proven on real mainnet;
a self-updating, self-documenting distribution, notarized on macOS; free and
Apache-2.0. None of that is what a rival copies quickly.

## The relief list

Each item is what the rival's developer says out loud, with the
evidence that makes it true, and what we did about it.

### R1 — "Their AI explains code. It doesn't *write* any." — CLOSED v2.48.0

**Evidence (2026-08-29):** the whole ORACLE family — EXPLAIN on the
device, Explain… in API/DB Studio, Ask ORACLE About Selection, the
checkpoint tutor, Explain error… — was read-only: not one code path
wrote to a document. In 2026 the competitive headline is AI that edits.

**Response:** Edit with ORACLE… (v2.48.0) — selection + instruction →
one gated send → the reply accepted only as exactly one fenced code
block → a BEFORE/AFTER preview → Apply as one undo unit behind a
stale-buffer guard. The laws that make it ours rather than a clone:
over-cap selections REFUSE (a truncated edit deletes the un-sent
tail), ambiguous replies REFUSE (never guess which block), the buffer
is re-verified at apply time, and nothing is sent without the explicit
gesture plus the CODE consent.

### R2 — "No project-wide symbol navigation." — CLOSED v2.49.0

**Evidence (2026-08-29):** the platform's jumpto module shipped in the
cluster and nothing fed it; no `workspace/symbol` consumer existed; ⌘I
reached projects, devices, servers, requests, and infra nodes — never a
function or class by name. Go to Declaration works from a *usage*; there
was no way to jump to a symbol you merely *remember*.

**Response:** Go to Symbol works (v2.49.0) — one SymbolProvider over
the outline-extractor family (the same extractors that feed the
Navigator for 58 mimes) lights up BOTH the platform dialog (Navigate ▸
Go to Symbol…, ⌥⇧⌘O in all five keymap profiles) and its ⌘I bridge.
Bounded walk, heavy dirs skipped, mtime-cached, and the 2,000-file cap
SPEAKS when it trips.

### R3 — "Tests are invisible until they run." — CLOSED v2.50.0

**Evidence (2026-08-29):** VERITAS ran suites and Run Focused Test ran
one file's worth, but no surface LISTED the project's tests.

**Response:** the Tests window (⌥⌘2) — TestIndex discovers with the
focused runner's own per-mime patterns (the window can never list a
test the runner cannot run), bounded caps that SPEAK, and Run rides
the one shared, trust-gated execution path.

### Second pass (2026-08-29, R1–R3 closed) — "their AI can't even
draft a commit message" — CLOSED v2.50.0

The rival's next comfort after the first pass: AI everywhere else in
the product but not at the commit. Draft Commit Message with ORACLE
lives on the git chip — staged diff only, its own git.diff consent
kind, truncation confessed, an editable draft with Copy, and git
commit stays the user's hand.

### R4 — "No ghost-text inline completion." — PARTIAL (on-demand ghost text SHIPPED v2.61.0; always-on stays OPEN BY POSITION)

**Delivered (v2.61.0):** Complete with ORACLE — ⌥⌘G sends the code
around the caret once (clipped window, the CODE consent, keychain key)
and shows the single-fenced reply as VIRTUAL gray text via the
platform's own `virtual-text-prepend` highlight attribute (decompiled
from editor-lib2's view factory); Tab inserts as one undo unit; typing,
Backspace, a caret move or a click dismisses; the document untouched
until Tab. Every word of the
position below still holds: the gesture is the gate.

**The honest state:** true, and deliberate for now. Always-on
completion streams keystrokes to a network service; the house law is
*no network without an explicit gesture, each disclosure kind earns its
own consent, every send bounded and named*. Ask/Edit/Explain are that
law's shape. An inline lane that honors it (local-model or
opt-in-per-project with a visible chip) is a real future unit, not a
denial — recorded so the position is chosen, not drifted into.

### R5 — "No remote development." — OPEN

**Evidence:** no SSH/container/WSL workspaces. HELM (ssh runner), the
Docker panel and the Ops Hub (3.11.0: a server's logs, a shell on it, a
deploy) are adjacent, not remote workspaces. A platform-scale
investment; recorded honestly, no small unit closes it.

### R6 — "No PR or code-review surface." — CLOSED (list v2.51.0; review threads + checkout v2.62.0)

**Evidence:** the Team menu is the platform git suite; PRs lived in
the browser only.

**Response:** Pull Requests… on the git chip (v2.51.0) — the list via
the user's own gh CLI (the auth story that honors keychain-only by
never holding a credential), open-in-Browser per row. Review
threads/checkout stayed honestly open until v2.62.0: Review Threads…
(gh api pulls/N/comments, pure GitReviews — capped, clipped, rendered
as text) and Checkout… (gh pr checkout behind the GitCheckoutGuard
clean-tree refusal and a safe-default confirm). R6 is closed.

### R7 — "The editor lacks minimap / sticky scroll." — CLOSED (minimap v2.59.0; sticky scroll v2.60.0)

**Evidence:** platform editor surface; both are deep-editor
investments. Recorded; the walks have never surfaced a user journey
blocked on either, so they rank below R2/R3.

**Delivered (v2.59.0):** the minimap — a root `Editors/SideBar`
registration (the error stripe's own shape, decompiled: East,
non-scrollable, positioned) so EVERY editor gets the silhouette strip;
pure MinimapModel (fit-never-scroll rows, 120-column bar cap, 40k-line
bounded shape) mutation-pinned; click/drag scrolls; View ▸ Minimap
toggles live.

**Delivered (v2.60.0):** sticky scroll — the same side-bar SPI on the
North axis; pure StickyScope derives item END lines per family (brace
balance with quote-blanking; indentation; next-item) from the
outline's (line, depth) items, so the pinned rows are exactly the
Structure window's names; mutation-pinned ×3; View ▸ Sticky Scroll
toggles live. R7 is closed on both halves.

## The rule this exercise proved

What relieves a rival is never the features you polished — it is the
daily-driver gestures you never built because your own walks kept
working around them. The relief list is therefore a better backlog
than introspection: it ranks by what an outsider would exploit, not by
what an insider finds interesting.
