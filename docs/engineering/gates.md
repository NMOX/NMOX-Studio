# The gates

A gate is a test that holds a house law rather than a feature: it fails the
build when a change breaks a rule that was paid for by a shipped bug. This
page lists every one, grouped by theme, with the law it holds and where the
law came from. When your build fails on a test named here, read its line
first, then the test's own javadoc, which tells the whole story.

**Every test whose name ends in `GateTest`, `LedgerTest`, `ParityTest` or
`CensusTest` is listed here, and `GatesIndexGateTest` fails the build
when one is missing.** That test derives the list from the
source tree rather than from memory, so a new gate cannot ship without its
line on this page.

A few shapes recur, and knowing them makes a failure quicker to read:

- **A ledger** classifies every member of a derived population (every spawn
  site, every whole-file read, every clock) and fails on an unclassified
  one. The fix is a decision, written down with its reason, not a
  suppression.
- **A parity test** holds two homes of one fact together, such as the
  checked-in cask and the workflow that regenerates it.
- **A census** reads the assembled cluster or a generated artifact, so it
  sees what actually ships rather than what the source intended. Those run
  in the `packaged-app-gates` execution after `package`, so build from the
  root first.
- **A source gate** reads code because the behaviour lives in Swing wiring
  a headless test cannot drive. It is the weakest shape, so it usually pairs
  with a behavioural test of the seam it guards.

The house laws themselves, with the incidents behind them, are in
[CONTRIBUTING.md](../../CONTRIBUTING.md#how-this-house-works) and the
[codebase guide](codebase-guide.md).

## Security and trust

Nothing runs a stranger's code, leaks a secret, or paints a stranger's markup.

- [`SpawnSiteTrustLedgerTest`](../../application/src/test/java/org/nmox/studio/application/SpawnSiteTrustLedgerTest.java): Every `CommandExecutor.run` and `ProcessBuilder` spawn site is classified: gated by Workspace Trust before the spawn, gated by its caller, or blessed in writing because its argv is not project-controlled. Born v1.224.0, after Run Focused Test spawned project runners ungated for ~190 releases.
- [`ServerTrustLedgerTest`](../../editor/src/test/java/org/nmox/studio/editor/lsp/ServerTrustLedgerTest.java): no language server that runs a project's code starts before the project is trusted, and every launched binary is written down as one that RUNS, READS or is HELD. Opening a Rust file ran the project's `build.rs` with no question asked (3.5.6).
- [`GitStatusNoLocksGateTest`](../../rack/src/test/java/org/nmox/studio/rack/service/GitStatusNoLocksGateTest.java): Every `git status` the product spawns carries `--no-optional-locks`, so a status killed on its leash can never strand `index.lock` (3.4, after the chip's five-second SIGKILL made the user's next `git add` fail with "File exists").
- [`SpawnTrustGateTest`](../../tools/src/test/java/org/nmox/studio/tools/npm/SpawnTrustGateTest.java): Run/Build/Test/Clean and the NPM Explorer ask for trust before they spawn project code (v1.103.0, an RCE found by review).
- [`DebugTrustGateTest`](../../editor/src/test/java/org/nmox/studio/editor/debug/DebugTrustGateTest.java): The debug actions consult Workspace Trust before launching anything, against the project root rather than the file's folder (v1.37.0).
- [`LspFormatTrustGateTest`](../../editor/src/test/java/org/nmox/studio/editor/lsp/LspFormatTrustGateTest.java): A project's own `node_modules/.bin` language server or Prettier is used only when the workspace is trusted, via the silent check (v1.102.0: opening a file was RCE).
- [`RackTrustGateTest`](../../rack/src/test/java/org/nmox/studio/rack/service/RackTrustGateTest.java): `TrustGate.find()` resolves to the rack's adapter, so the forge buttons in Contract Studio stay gated without a rack dependency (v1.224.0).
- [`McpReadOnlyLedgerTest`](../../rack/src/test/java/org/nmox/studio/rack/mcp/McpReadOnlyLedgerTest.java): No Agent Port class names a spawn, write or trust primitive: the port is read-only by construction (v2.54.0).
- [`RackKvasirAskGateTest`](../../rack/src/test/java/org/nmox/studio/rack/service/RackKvasirAskGateTest.java): KVASIR asks consent before its conversation window opens, and a decline opens nothing (v1.173.0, caught live).
- [`ContainmentLedgerTest`](../../application/src/test/java/org/nmox/studio/application/ContainmentLedgerTest.java): Every "which file inside this root?" decision routes through `core.util.Containment` or is classified (v2.186.0–v2.187.0: two measured write-escapes).
- [`SelfStartingLedgerTest`](../../rack/src/test/java/org/nmox/studio/rack/devices/SelfStartingLedgerTest.java): Every persisted switch in the fleet is classified as a setting or self-starting, so an imported rack really arrives at rest (v2.179.0: TAIL started polling a sender-chosen path).
- [`BundleHeadGateTest`](../../application/src/test/java/org/nmox/studio/application/BundleHeadGateTest.java): A bundle value that begins with a placeholder is never painted straight into a Swing sink, since the argument could begin with `<html>` (v2.97.0).
- [`PlainLabelGateTest`](../../application/src/test/java/org/nmox/studio/application/PlainLabelGateTest.java): A label built from non-literal text guards it with `PlainText.plain`, because Swing renders a leading `<html>` (v2.86.0).
- [`PlainButtonGateTest`](../../application/src/test/java/org/nmox/studio/application/PlainButtonGateTest.java): The same law for buttons and menu items (v2.86.0; the live walk found the button sink a label-only census missed).
- [`PlainTooltipGateTest`](../../application/src/test/java/org/nmox/studio/application/PlainTooltipGateTest.java): The same law for tooltips, which Swing builds fresh per hover so the component property never reaches them (v2.86.0). Since 3.14 it also holds every `return` of every `getToolTipText` override, found by scanning the sources: the rack LCD answered the hover itself with a model's answer as written, and an answer beginning `<html><img …>` was rendered and its picture fetched.
- [`PlainMessageGateTest`](../../application/src/test/java/org/nmox/studio/application/PlainMessageGateTest.java): External text reaches a dialog only through `PlainDialogs` (v2.86.0).
- [`PlainStatusGateTest`](../../application/src/test/java/org/nmox/studio/application/PlainStatusGateTest.java): Every status-line text begins with our own literal or rides `PlainStatus.text` (v2.86.0).
- [`PlainTableGateTest`](../../application/src/test/java/org/nmox/studio/application/PlainTableGateTest.java): Every production table and tree references `PlainTables`, so a cell starting `<html><img src=…>` cannot make the IDE fetch a URL (v1.306.0).
- [`LazyHydrationGateTest`](../../apiclient/src/test/java/org/nmox/studio/apiclient/ui/LazyHydrationGateTest.java): API Studio never bulk-reads the keychain at tab open; each request hydrates its own token on first use (v1.201.0, after a macOS prompt storm).
- [`DeleteHygieneGateTest`](../../apiclient/src/test/java/org/nmox/studio/apiclient/ui/DeleteHygieneGateTest.java): Deleting an API Studio request forgets its keychain secret, and clearing the response refreshes the find bar (v1.200.0).

## Bounded, off the EDT, and never orphaned

Every read has a ceiling, the paint thread does no disk or process work, and every thread and process can be accounted for.

- [`BoundedReadLedgerTest`](../../application/src/test/java/org/nmox/studio/application/BoundedReadLedgerTest.java): Every whole-file read goes through `BoundedReads` or is classified (v2.180.0: 73 unguarded reads, most on files a `git clone` brings).
- [`BoundedCompletionReadGateTest`](../../editor/src/test/java/org/nmox/studio/editor/ghost/BoundedCompletionReadGateTest.java): Complete with KVASIR reads a capped window around the caret, never the whole document (v2.61.1).
- [`HeavyDirsLedgerTest`](../../application/src/test/java/org/nmox/studio/application/HeavyDirsLedgerTest.java): Every walk's skip set is `HeavyDirs` or is classified (v2.186.0: twelve skip sets holding nine different answers).
- [`DaemonThreadGateTest`](../../application/src/test/java/org/nmox/studio/application/DaemonThreadGateTest.java): `new Thread(` appears only in `core.util.Threads` or on a named shutdown-hook line (v2.63.0).
- [`LiveRunsLedgerTest`](../../application/src/test/java/org/nmox/studio/application/LiveRunsLedgerTest.java): Every spawn registers with `LiveRuns` so the toolbar ■ can stop it, or carries a written exemption (v2.71.0).
- [`SpawnThreadGateTest`](../../tools/src/test/java/org/nmox/studio/tools/npm/SpawnThreadGateTest.java): The ▶ asks for trust on the EDT and then forks on a named lane, never on the menu thread (v2.70.0).
- [`SendLaneAndCloseGateTest`](../../apiclient/src/test/java/org/nmox/studio/apiclient/api/SendLaneAndCloseGateTest.java): API Studio sends ride their own interruptible lane, the pretty-print runs off the EDT, and close saves only when dirty (v1.99.0).
- [`ReloadOffEdtGateTest`](../../dbstudio/src/test/java/org/nmox/studio/dbstudio/ui/ReloadOffEdtGateTest.java): DB Studio's workspace reload and `.env` offer read disk on the RequestProcessor, never the EDT (v1.119.0).
- [`StudioSafetyGateTest`](../../web3/src/test/java/org/nmox/studio/web3/engine/StudioSafetyGateTest.java): Contract Studio confirms before broadcasting off-loopback with the safe button default, reloads off the EDT, and a stopped watch revokes its cursors (v1.100.0).
- [`Ledger55GateTest`](../../editor/src/test/java/org/nmox/studio/editor/debug/Ledger55GateTest.java): Prettier's timeout kills the whole process tree, the debug port probe binds loopback, the completion harvest is windowed, and interrupted Chrome profiles are reaped (v1.123.0).
- [`McpTransportGateTest`](../../rack/src/test/java/org/nmox/studio/rack/mcp/McpTransportGateTest.java): The Agent Port answers JSON-RPC -32603 on a throw instead of dropping the connection (v2.56.1).
- [`StaleRunGateTest`](../../rack/src/test/java/org/nmox/studio/rack/model/StaleRunGateTest.java): A replaced run's exit cannot drop the SERVING gate of the run that replaced it: press DEV twice (v2.186.0).

## Boot costs nothing

A window open at startup takes a note; the work waits until someone can see it (the v1.38.0 startup measurement).

- [`BootGateTest`](../../rack/src/test/java/org/nmox/studio/rack/BootGateTest.java): Project Studio syncs once per boot and the Docker panel generates its previews on first show, not at boot (v1.38.0).
- [`NpmExplorerBootGateTest`](../../tools/src/test/java/org/nmox/studio/tools/npm/NpmExplorerBootGateTest.java): The NPM Explorer never spawns `npm ls -g` at boot; it was the only boot-time process in the IDE (v1.38.0).
- [`ProjectExplorerBootGateTest`](../../project/src/test/java/org/nmox/studio/project/ProjectExplorerBootGateTest.java): The toolchain-detect walk runs once per boot, owned by `componentOpened` (v1.38.0).
- [`Web3BootGateTest`](../../web3/src/test/java/org/nmox/studio/web3/ui/Web3BootGateTest.java): A hidden Contract Studio tab never walks the artifact tree (v1.38.0).
- [`ApiStudioLifecycleGateTest`](../../apiclient/src/test/java/org/nmox/studio/apiclient/ui/ApiStudioLifecycleGateTest.java): API Studio's constructor never loads the workspace, background work rides the module RequestProcessor, and a re-aim clears what Explain could disclose (v1.39.0, v1.172.0).
- [`DbStudioLifecycleGateTest`](../../dbstudio/src/test/java/org/nmox/studio/dbstudio/ui/DbStudioLifecycleGateTest.java): DB Studio's constructor never loads the workspace; `componentOpened` loads it exactly once (v1.39.0).
- [`DiscoveryTabsGateTest`](../../ui/src/test/java/org/nmox/studio/ui/DiscoveryTabsGateTest.java): The Browser opens on first launch and IRC does not; neither builds in `componentOpened`, and IRC never auto-connects (v2.118.0).
- [`FirstLaunchWindowsLedgerTest`](../../application/src/test/java/org/nmox/studio/application/FirstLaunchWindowsLedgerTest.java): Every window states whether it opens on a first launch, and a newcomer meets three editor tabs rather than ten (v2.118.0).

## Platform idioms

The NetBeans Platform's own mechanisms, used the way the platform reads them.

- [`SoftDependencyGateTest`](../../core/src/test/java/org/nmox/studio/core/spi/SoftDependencyGateTest.java): Soft dependencies on the rack ride the `core.spi` lookups, never a caught `LinkageError`; apiclient, web3 and infra name no rack package (v1.46.0).
- [`LayerPositionCensusTest`](../../application/src/test/java/org/nmox/studio/application/LayerPositionCensusTest.java): No layer folder mixes positioned and unpositioned rows and no two rows share a position, read across the assembled cluster (v2.69.7).
- [`KeymapProfileParityTest`](../../ui/src/test/java/org/nmox/studio/ui/KeymapProfileParityTest.java): Every NMOX chord is registered in all five keymap profiles (v2.3.0), and keeps a key in the generated VS Code profile.
- [`VsCodeKeymapProfileGateTest`](../../application/src/test/java/org/nmox/studio/application/VsCodeKeymapProfileGateTest.java): The VS Code keymap profile is exactly what `scripts/generate-vscode-keymap.sh` makes of the cluster's default profile and `scripts/vscode-keymap/chords.txt` (a new profile inherits nothing, so it is generated, and a platform upgrade that moves the default profile fails here).
- [`CompletionAllQueryGateTest`](../../editor/src/test/java/org/nmox/studio/editor/completion/CompletionAllQueryGateTest.java): Every completion provider answers the second Ctrl+Space (`COMPLETION_ALL`) like the first (v2.58.1: the second press wiped every NMOX item).
- [`LexerIdiomGateTest`](../../editor/src/test/java/org/nmox/studio/editor/languages/LexerIdiomGateTest.java): Every CSL language config finds its lexer through the recursion-guarded `Lexers.find` (v1.110.0: a stack overflow that poisoned the platform logger).
- [`MultiMimeSingletonGateTest`](../../editor/src/test/java/org/nmox/studio/editor/lsp/MultiMimeSingletonGateTest.java): A language server registered under two or more mimes is a single multi-mime instance, derived from the generated layer (v2.19.0–v2.19.1: two servers per project).
- [`OutlineNavigatorGateTest`](../../editor/src/test/java/org/nmox/studio/editor/outline/OutlineNavigatorGateTest.java): Every language the outline model understands is registered on the Navigator panel (v1.76.0: ten outlines were built and unreachable).
- [`MarkupFamilyParityTest`](../../editor/src/test/java/org/nmox/studio/editor/design/MarkupFamilyParityTest.java): Every design surface (swatches, picker, `var(` completion and jump) registers every markup-family mime (v2.25.0).
- [`BlockCommentLedgerTest`](../../editor/src/test/java/org/nmox/studio/editor/editing/BlockCommentLedgerTest.java): Every language the editor serves has a block-comment pair or is written down as having none: Toggle Block Comment is one action for every editor, so its delimiter table is the only place a language added later can go missing.
- [`EditedFileGateTest`](../../application/src/test/java/org/nmox/studio/application/EditedFileGateTest.java): Code that names the file being edited, from a document or from a tab and in every module (Copy Path, GitHub links, line blame, the on-save formatters, the Agent Port, Annotate, the Workbench, Save Editor Screenshot) reads `EditedFile` or `EditorTabs`, never a DataObject's primary file (3.2.0: read from the properties editor's bytecode as a locale bundle naming its base; the platform's loader forms no such group, so this holds a rule for any DataObject of several files).
- [`SuffixlessAngularGateTest`](../../editor/src/test/java/org/nmox/studio/editor/angular/SuffixlessAngularGateTest.java): The dead `.instance` MIME-resolver channel stays dead, and the four-file Angular switcher speaks suffixless names (v2.37.8).
- [`ProductVersionGateTest`](../../application/src/test/java/org/nmox/studio/application/ProductVersionGateTest.java): The product version is read in one place, `ProductVersion`; a module classloader cannot see the branded bundle (v2.67.0).
- [`PopupTargetGateTest`](../../application/src/test/java/org/nmox/studio/application/PopupTargetGateTest.java): Every context menu acts on the clicked item, not the selected one (v1.270.0: Delete removed the wrong request).
- [`InputClearGateTest`](../../ui/src/test/java/org/nmox/studio/ui/irc/InputClearGateTest.java): IRC's clear-line chord is Ctrl+U because Escape never reaches a docked window, and window-level bindings die there too (v1.205.0, v2.2.1).
- [`CssTokenWiringGateTest`](../../editor/src/test/java/org/nmox/studio/editor/design/CssTokenWiringGateTest.java): The design-token seams are called where they are used: the two-proof seam law (v1.321.0).
- [`EmmetWiringGateTest`](../../editor/src/test/java/org/nmox/studio/editor/emmet/EmmetWiringGateTest.java): The Emmet action is registered and bound under every mime that claims it (v1.321.0 law, v1.329.0 feature).
- [`MotionGuardWiringGateTest`](../../ui/src/test/java/org/nmox/studio/ui/browser/fx/MotionGuardWiringGateTest.java): Play, Scrub and Stop in the Motion pane all consult the target guard (v2.16.0).
- [`ProbedPortWiringGateTest`](../../rack/src/test/java/org/nmox/studio/rack/devices/ProbedPortWiringGateTest.java): The static lanes probe a free port at the spawn and announce the port the server's banner names (v1.320.0–v1.321.0).
- [`SeamRestoreGateTest`](../../rack/src/test/java/org/nmox/studio/rack/model/SeamRestoreGateTest.java): A test that swaps a production seam restores it through the seam's own reset (v2.184.0: a test invented its own "production" lane).
- [`RuleLocalRepositoriesGateTest`](../../editor/src/test/java/org/nmox/studio/editor/grammars/RuleLocalRepositoriesGateTest.java): No shipped TextMate grammar keeps a repository inside a rule, which TM4E cannot resolve; Ruby's percent literals are tokenized through the real engine (3.5.0).
- [`DanglingIncludesGateTest`](../../editor/src/test/java/org/nmox/studio/editor/grammars/DanglingIncludesGateTest.java): every rule a shipped grammar includes is defined somewhere. Upstream grammars rename rules and leave the includes behind; the engine logged a warning for each, seven in every session that opened a Markdown file (3.5.4).
- [`GrammarDependenciesLoadGateTest`](../../editor/src/test/java/org/nmox/studio/editor/grammars/GrammarDependenciesLoadGateTest.java): the engine loads every registered grammar a registered grammar reaches. TM4E's dependency walk skips includes inside captures and behind a rule that reads the same as one in another grammar; an `exec` line's shell and CoffeeScript's embedded JavaScript were never coloured (3.5.4).
- [`GrammarRegexesCompileGateTest`](../../editor/src/test/java/org/nmox/studio/editor/grammars/GrammarRegexesCompileGateTest.java): every pattern of every registered grammar compiles in joni. Eighteen look-behinds did not, and every Elixir and Haxe file threw on its first line (3.5.4).
- [`ShippedSamplesTokenizeGateTest`](../../editor/src/test/java/org/nmox/studio/editor/grammars/ShippedSamplesTokenizeGateTest.java): every sample file in the learning catalogue, and a small real file for each grammar the catalogue lacks, is tokenized whole by the grammar bound to its extension; no extension-bound grammar is without a sample, and none opens as plain text because its extension is registered in another case. No walk had opened an Elixir file; the R space's `hello.R` matched nothing on macOS and Linux (3.5.5).


## Accessibility

Every control speaks its name; a screen reader hears the thing, not the role.

- [`WindowNameLawCensusTest`](../../application/src/test/java/org/nmox/studio/application/WindowNameLawCensusTest.java): Every registered window is under an accessibility name contract or exempt in writing (v2.77.0).
- [`InputsNamedGateTest`](../../application/src/test/java/org/nmox/studio/application/InputsNamedGateTest.java): Every text field, password field, combo and spinner is named or labelled (v2.85.0: 46 were not).
- [`TextAreasNamedGateTest`](../../application/src/test/java/org/nmox/studio/application/TextAreasNamedGateTest.java): Every text area carries an accessible name (v2.85.0).
- [`CollectionsNamedGateTest`](../../application/src/test/java/org/nmox/studio/application/CollectionsNamedGateTest.java): Every table, list and tree is named or labelled (v2.85.0).
- [`RenderersNamedGateTest`](../../application/src/test/java/org/nmox/studio/application/RenderersNamedGateTest.java): Every cell renderer not built on a label names itself with the words it paints, so a row is never read as blank (3.4.0: the Task Board's cards were empty text fields to VoiceOver).
- [`A11yInputNamesGateTest`](../../application/src/test/java/org/nmox/studio/application/A11yInputNamesGateTest.java): No studio adds an input without also naming one (v2.38.0).
- [`LabelNamesAreTheirTextGateTest`](../../ui/src/test/java/org/nmox/studio/ui/actions/LabelNamesAreTheirTextGateTest.java): A label with text is named by its text, not by a constant a screen reader would read instead (v2.85.0).
- [`MacChordsReachOnlyMacsGateTest`](../../application/src/test/java/org/nmox/studio/application/MacChordsReachOnlyMacsGateTest.java): A string that names a chord in Mac notation is shown through `Chords.forThisOs`, so Windows and Linux read their own keys; the population is every shipped bundle value and source literal carrying ⌘ ⌥ ⇧ ⌃ (3.5.0).

## Localization

Fifteen languages, each written in its own conventions, with the English entering nowhere below the gates. The long record is [l10n-completion.md](l10n-completion.md).

- [`LocaleBundleParityTest`](../../application/src/test/java/org/nmox/studio/application/LocaleBundleParityTest.java): Every localized package carries every shipped language with the English key set and the same placeholders, read from the assembled cluster (v2.97.0).
- [`NativeTypographyGateTest`](../../application/src/test/java/org/nmox/studio/application/NativeTypographyGateTest.java): Each translation follows its own typography: quotation marks, ellipsis, apostrophe, form of address, right-to-left marks (v2.150.0).
- [`BundleApostropheGateTest`](../../application/src/test/java/org/nmox/studio/application/BundleApostropheGateTest.java): An apostrophe is written for whoever reads the value: no `''` where nothing formats it, no single `'` except around a brace where MessageFormat does, and a hand-written lookup passes arguments exactly when its value takes them (v3.15.0).
- [`RtlPlaceholderIsolationGateTest`](../../application/src/test/java/org/nmox/studio/application/RtlPlaceholderIsolationGateTest.java): An argument landing in a right-to-left sentence is isolated so a dotfile keeps its dot (v2.181.0).
- [`RtlDocsPathDirectionGateTest`](../../application/src/test/java/org/nmox/studio/application/RtlDocsPathDirectionGateTest.java): In every Hebrew and Arabic document a path beginning with `.` `~` `/` (or a glob's `*`) after a right-to-left word carries an LRM before it, one ending with `/` carries one after it, and the mark sits outside the code span; the bidi measurement that decided it is pinned in the same class (3.2.0, ledger 121).
- [`BundleEncodingGateTest`](../../application/src/test/java/org/nmox/studio/application/BundleEncodingGateTest.java): No shipped bundle value is UTF-8 decoded twice (v2.150.1), and none prints its own line break as a backslash and a letter (3.12.0).
- [`CaseFoldLocaleGateTest`](../../application/src/test/java/org/nmox/studio/application/CaseFoldLocaleGateTest.java): Every case-fold names its locale: the Turkish-I law (v2.37.5).
- [`CatalogueProseLedgerTest`](../../application/src/test/java/org/nmox/studio/application/CatalogueProseLedgerTest.java): Every enum that carries words is classified as translated or as machine text (v2.134.0).
- [`ClockSiteLedgerTest`](../../application/src/test/java/org/nmox/studio/application/ClockSiteLedgerTest.java): Every date pattern is `Clocks` (read by a person) or a named stable site (read by a machine) (v2.104.0).
- [`SortSiteLedgerTest`](../../application/src/test/java/org/nmox/studio/application/SortSiteLedgerTest.java): Every string sort is `Collate` or a named stable site (v2.104.0).
- [`NumberSiteLedgerTest`](../../application/src/test/java/org/nmox/studio/application/NumberSiteLedgerTest.java): Every locale-sensitive number format goes through `Numbers` or names its locale (v2.105.0).
- [`GroupSeparatorLedgerTest`](../../core/src/test/java/org/nmox/studio/core/util/GroupSeparatorLedgerTest.java): Each language's digit-group separator is the one that was measured on this JDK (ledger 107).
- [`PaintedNumberSeparatorGateTest`](../../application/src/test/java/org/nmox/studio/application/PaintedNumberSeparatorGateTest.java): No surface built on a zero-advance logical font paints a grouped number (ledger 107).
- [`WordBoundaryLedgerTest`](../../application/src/test/java/org/nmox/studio/application/WordBoundaryLedgerTest.java): Every place the product decides where a word ends says whose word it is (v2.115.0: Devanagari search was cut into letters).
- [`SearchSurfaceLedgerTest`](../../application/src/test/java/org/nmox/studio/application/SearchSurfaceLedgerTest.java): Every search surface goes through the one matcher, `SearchTerms` (v2.106.0).
- [`OptionalKeyLookupGateTest`](../../application/src/test/java/org/nmox/studio/application/OptionalKeyLookupGateTest.java): A key allowed to be missing is looked up, never caught as an exception (v2.135.0: twelve times slower for English readers).
- [`HalfTranslatedRowGateTest`](../../application/src/test/java/org/nmox/studio/application/HalfTranslatedRowGateTest.java): No row is translated on one line and English on the next (v2.137.0).
- [`OwnScriptGateTest`](../../application/src/test/java/org/nmox/studio/application/OwnScriptGateTest.java): In Russian, Ukrainian, Chinese and Hindi an English word is a written decision (v2.138.0).
- [`PluralCopyGateTest`](../../application/src/test/java/org/nmox/studio/application/PluralCopyGateTest.java): A counted sentence branches its plural (v2.85.0, widened v2.180.0).
- [`DialogChromeOverlayGateTest`](../../application/src/test/java/org/nmox/studio/application/DialogChromeOverlayGateTest.java): The platform's dialog and wizard buttons speak every language, choice branches and mnemonics included (v2.127.0).
- [`ToolbarOverlayGateTest`](../../application/src/test/java/org/nmox/studio/application/ToolbarOverlayGateTest.java): The platform toolbar's overlays exist in every language and every choice pattern renders (v2.102.0). Since 3.2.0 its population is DERIVED: every `Toolbars/<toolbar>/<item>` button of every toolbar a shipped configuration shows, its tooltip key read from the layer (generic factories) or from the checked `main-toolbar.txt` ledger (actions built in code), and every key translated in every shipped language (3.2.0: a German main toolbar read New File..., Open Project... and Pause I/O Checks in English — the buttons paint the action's SHORT_DESCRIPTION, not the menu row's key).
- [`PlatformDialogLedgerTest`](../../application/src/test/java/org/nmox/studio/application/PlatformDialogLedgerTest.java): Every platform dialog a walk found is overlaid or recorded with a reason; this population cannot be derived (v2.142.0).
- [`DiffViewOverlayLedgerTest`](../../application/src/test/java/org/nmox/studio/application/DiffViewOverlayLedgerTest.java): Every key the platform's diff view names in its shipped bytecode is overlaid in every language or recorded with a reason, and each still says the English the ledger records (3.2.0: `nmox -d` and `git difftool` opened it in English).
- [`PaintedSurfaceLedgerTest`](../../application/src/test/java/org/nmox/studio/application/PaintedSurfaceLedgerTest.java): Every self-painting component is classified as geometry or as mirrored for right-to-left (v2.148.0).
- [`ReaderSidesGateTest`](../../application/src/test/java/org/nmox/studio/application/ReaderSidesGateTest.java): No layout names a side of the screen (`FlowLayout.LEFT`, `BorderLayout.WEST`, `BoxLayout.X_AXIS`, a margin with different left and right): those stay put when a window mirrors for Hebrew and Arabic. 107 of them had (3.5.3).
- [`SplitSidesDecidedGateTest`](../../application/src/test/java/org/nmox/studio/application/SplitSidesDecidedGateTest.java): Every `new JSplitPane(` the product builds is marked `TextDirection.sidesFollowReader`, is vertical, or says `// SPLIT-STAYS: reason`. 3.5.12 exchanged the sides of every horizontal pane in the JVM for a right-to-left reader and broke the platform's own, which address a side by slot (3.5.13).
- [`TextInputsChooseADirectionTest`](../../application/src/test/java/org/nmox/studio/application/TextInputsChooseADirectionTest.java): Every text field, area, pane and password field is marked at its constructor as prose (`TextDirection.followsReader`) or machine text (`TextDirection.keepLeftToRight`): a path, an address or a command mirrored for Hebrew reads wrong (3.5.3).
- [`TranslatedNewcomerDocsTest`](../../application/src/test/java/org/nmox/studio/application/TranslatedNewcomerDocsTest.java): The quickstart, the glossary and Coming from VS Code exist in every language the chrome speaks, each with the full language bar, the English sections in order under the English anchors, and every code block byte for byte the English one (3.1.0).
- [`TranslatedGuideGateTest`](../../application/src/test/java/org/nmox/studio/application/TranslatedGuideGateTest.java): The user guide exists in every language, every topic of every chapter included (v2.104.0, v3.0.1).
- [`TranslatedTutorialsGateTest`](../../application/src/test/java/org/nmox/studio/application/TranslatedTutorialsGateTest.java): Every tutorial exists in every language with the English commands, headings and screenshots (v2.153.0).
- [`TranslatedShotsGateTest`](../../application/src/test/java/org/nmox/studio/application/TranslatedShotsGateTest.java): A translated document is illustrated in its own language (v2.161.0).
- [`ForgeFixturesGateTest`](../../application/src/test/java/org/nmox/studio/application/ForgeFixturesGateTest.java): Every translated guide's language has its own scene content for the screenshot forge (v2.163.0).

## Docs tell the truth

A number, a link or a picture in the docs is a claim, so it has a test.

- [`DocsCountGateTest`](../../application/src/test/java/org/nmox/studio/application/DocsCountGateTest.java): Every count a live doc quotes (devices, spaces, manifests, grammars, languages) equals the product's (v1.362.0).
- [`ClaudeMdSizeGateTest`](../../application/src/test/java/org/nmox/studio/application/ClaudeMdSizeGateTest.java): `CLAUDE.md` stays under a budget far below the 150,000 characters at which it stops loading, and holds one status paragraph that a ship replaces (after 3.13.0: it had reached 626,700, each release stacked above the last).
- [`UiCountLiteralGateTest`](../../application/src/test/java/org/nmox/studio/application/UiCountLiteralGateTest.java): No user-visible string literal carries a hand-typed count (v2.85.0: a button promised 92 spaces while 93 shipped).
- [`DocsIndexGateTest`](../../application/src/test/java/org/nmox/studio/application/DocsIndexGateTest.java): Every document beside an index is linked from it, including every live engineering document (v2.90.0).
- [`DocsContentsGateTest`](../../application/src/test/java/org/nmox/studio/application/DocsContentsGateTest.java): The long documents' contents blocks are derived from their own headings (v2.89.0).
- [`DocsDockerViewGateTest`](../../application/src/test/java/org/nmox/studio/application/DocsDockerViewGateTest.java): The screenshot forge's Docker view shows only the docs container and forwards no write (v2.164.0).
- [`DocsForgeDockerViewGateTest`](../../application/src/test/java/org/nmox/studio/application/DocsForgeDockerViewGateTest.java): Every run of the screenshot forge, plain or staged, hands the app that filtered view or an address nothing listens on, never the developer's daemon; the gate runs the script's dry run (3.5, after a container's name reached two README pictures).
- [`JuniorDocsGateTest`](../../application/src/test/java/org/nmox/studio/application/JuniorDocsGateTest.java): Every public type has a class javadoc and the onboarding packages keep their `package-info` maps (v2.7.1).
- [`ConflictMarkerGateTest`](../../application/src/test/java/org/nmox/studio/application/ConflictMarkerGateTest.java): No tracked file carries a VCS conflict marker (v1.314.0: one rode CHANGELOG.md for six releases).
- [`CheckpointParityTest`](../../rack/src/test/java/org/nmox/studio/rack/projectstudio/CheckpointParityTest.java): A learning space's Check My Work claims name files and tools the space really ships, and a task fails on the untouched seed (v2.39.1, v2.85.0).
- [`ExperimentGuideParityTest`](../../rack/src/test/java/org/nmox/studio/rack/projectstudio/ExperimentGuideParityTest.java): An experiment's walkthrough names a file its template really writes (v2.36.0).
- [`ExampleDevicesGateTest`](../../rack/src/test/java/org/nmox/studio/rack/devices/ExampleDevicesGateTest.java): Every example JSON device parses and mounts through the real load path (v2.0.1).
- [`DebBringsNothingElseGateTest`](../../application/src/test/java/org/nmox/studio/application/DebBringsNothingElseGateTest.java): Installing the Debian package installs one package: the control file recommends nothing, and the Installed boot lane asks apt for the count before installing and fails unless it is one (v3.15.0).
- [`ReleaseNotesGateTest`](../../application/src/test/java/org/nmox/studio/application/ReleaseNotesGateTest.java): A release page says which file is for which machine and carries the CHANGELOG entry for its version: a row for every installer the release publishes, every other file named, links that work from the page, and a tag with nothing to say refused before anything is built (v3.15.0).
- [`WindowsInstallDefaultGateTest`](../../application/src/test/java/org/nmox/studio/application/WindowsInstallDefaultGateTest.java): The Windows setup installs for the person running it by default, writes nowhere a per-user install may not, and every silent install on a runner names that same mode: the default path is the tested path (v3.15.0).
- [`GatesIndexGateTest`](../../application/src/test/java/org/nmox/studio/application/GatesIndexGateTest.java): This page lists every gate, ledger, parity and census test in the tree, and names nothing that is not there (v3.1.0).

## Release, packaging and dependencies

What ships is what was built, and every version has one home.

- [`ContributorFloorGateTest`](../../application/src/test/java/org/nmox/studio/application/ContributorFloorGateTest.java): The root pom enforces the build JDK at `validate`, every CI `setup-java` installs at least that JDK under a name that says so, and `build.sh` refuses below the same floor (v3.1.0: four places held four different answers).
- [`CoverageFloorGateTest`](../../application/src/test/java/org/nmox/studio/application/CoverageFloorGateTest.java): The JaCoCo floor stands down when the tests do: `jacoco.skip` follows `skipTests` in the root pom and no module re-decides it (v3.2.0: CONTRIBUTING's everyday `mvn -o install -DskipTests` failed on the leftovers of a focused test run).
- [`SpecVersionGateTest`](../../application/src/test/java/org/nmox/studio/application/SpecVersionGateTest.java): Every module's OpenIDE spec version is the release train's, never the frozen 1.0 (v1.47.0).
- [`OrgJsonVersionGateTest`](../../application/src/test/java/org/nmox/studio/application/OrgJsonVersionGateTest.java): org.json's version lives in one root property across every module copy (v1.50.0).
- [`ShippedLibraryVersionGateTest`](../../application/src/test/java/org/nmox/studio/application/ShippedLibraryVersionGateTest.java): A module pom names a library the product ships only at the version it ships; the population is the assembled cluster's third-party jars (3.4.1).
- [`OnePostgresDriverGateTest`](../../application/src/test/java/org/nmox/studio/application/OnePostgresDriverGateTest.java): The product carries one PostgreSQL driver, the one DB Studio keeps current, and the Services window is offered that one (3.4.1).
- [`WindowIconBrandingGateTest`](../../application/src/test/java/org/nmox/studio/application/WindowIconBrandingGateTest.java): Every frame icon and splash in the platform's `core.jar`, dark twins and large sizes included, has an NMOX twin in the branding jar (3.5.0).
- [`CaskGeneratorParityTest`](../../application/src/test/java/org/nmox/studio/application/CaskGeneratorParityTest.java): The checked-in Homebrew cask is byte-identical to what the release workflow regenerates, with no deprecated stanza (v2.149.0).
- [`BundledRuntimeGateTest`](../../application/src/test/java/org/nmox/studio/application/BundledRuntimeGateTest.java): Every jlink site pins OpenJFX by hash and gates `javafx.web` into the image (v1.199.0).
- [`PackagedConfGateTest`](../../application/src/test/java/org/nmox/studio/application/PackagedConfGateTest.java): The assembled app's conf opens every module the platform reflects into and grants native access, on one `default_options` line (v1.195.1, v1.256.0).
- [`PackagedLicenseGateTest`](../../application/src/test/java/org/nmox/studio/application/PackagedLicenseGateTest.java): The assembled app and the portable zip carry LICENSE and NOTICE (v1.208.0).
- [`PackagedSiteGateTest`](../../application/src/test/java/org/nmox/studio/application/PackagedSiteGateTest.java): The assembled cluster carries the bundled website byte for byte (v2.40.0).
- [`LicenseConsistencyGateTest`](../../application/src/test/java/org/nmox/studio/application/LicenseConsistencyGateTest.java): LICENSE, README and the NBM metadata all say Apache-2.0 (v1.207.0); the SBOM row for the vendored js-debug adapter keeps js-debug's own license and agrees with the adapter's NOTICE on version and sha256.
- [`OpenFolderFromOsGateTest`](../../application/src/test/java/org/nmox/studio/application/OpenFolderFromOsGateTest.java): A folder handed over by the operating system is aimed on Linux and Windows, and macOS offers no door that cannot open: the bundle declares no document types and the launcher sets no `CFProcessPath` (the hardened runtime ignores it, measured on the notarized dry run); the Linux entry claims `inode/directory` and runs `nmox`, and the Windows folder verbs run `--aim "%V\."`, speak every installer language and leave on uninstall (v3.1.0).
- [`ReleaseSigningLanesGateTest`](../../application/src/test/java/org/nmox/studio/application/ReleaseSigningLanesGateTest.java): Every signing step waits for its own secret, and the macOS lane signs, notarizes and staples app and DMG, jars' natives included (v2.186.0–v3.0.0).
- [`TerminalCommandGateTest`](../../application/src/test/java/org/nmox/studio/application/TerminalCommandGateTest.java): `nmox` works on all three OSes: the macOS launcher and the Linux command run for real through chains of links, aim folders, open files and return at once, refuse a missing path on stderr with exit 2 before anything starts, the two Unix rules stay identical, `nmox.cmd` never expands an argument twice, and the Windows PATH task has a message for every installer language and never writes a leading separator (v3.1.0).
- [`ShipScriptsGateTest`](../../application/src/test/java/org/nmox/studio/application/ShipScriptsGateTest.java): Every script in `scripts/` parses, the pipeline scripts set `pipefail`, CI runs the update gauntlet (v2.68.1–v2.69.5), and the release gate names a squash commit by its pull request's title through `scripts/squash-subject.sh`, never by GitHub's one-commit default (v3.5.9).
- [`WalkKeepsItsOwnTimeGateTest`](../../application/src/test/java/org/nmox/studio/application/WalkKeepsItsOwnTimeGateTest.java): `scripts/platform-walk.sh` stops a walk that outlives its limit, with everything it started, where there is no `timeout(1)`: the installed 3.5.2 app hung on a macOS runner and the job came back with no log (3.5.4).
- [`WalkSeesNoDockerGateTest`](../../application/src/test/java/org/nmox/studio/application/WalkSeesNoDockerGateTest.java): `platform-walk.sh` starts the app with a Docker address nothing listens on, whatever the walker's own `DOCKER_HOST` says; a walk on a developer's machine had photographed DB Studio's balloon naming one of their containers (3.5.11).
- [`DockerizeProofGateTest`](../../application/src/test/java/org/nmox/studio/application/DockerizeProofGateTest.java): `scripts/dockerize-proof.sh`, which builds and runs every generated Dockerfile on a runner, removes only the containers, images and compose stacks of its own run and never prunes, refuses by name without a daemon, and gives one verdict line per recipe; its workflow runs on demand, weekly and on a `proof/**` push, never on a pull request, and no release waits for it. Run against a stand-in `docker` that already holds a neighbour's container (3.13.0).
- [`InstalledBootHasNoJavaGateTest`](../../application/src/test/java/org/nmox/studio/application/InstalledBootHasNoJavaGateTest.java): The Installed boot workflow takes every Java off the Linux and macOS runner, and proves none answers, before it boots what an installer left. Until 3.14.0 it only unset `JAVA_HOME` on machines that carry JDKs everywhere a launcher looks, and stayed green while a macOS or Linux install could not start on a machine with no Java: the conf gave up before it reached its own bundled runtime (measured on 3.13.4). The launcher's own decisions are held by `LauncherJavaSelectionTest`, which runs the real appender over the real conf (3.14.0).
- [`FunnelGateTest`](../../application/src/test/java/org/nmox/studio/application/FunnelGateTest.java): `scripts/funnel-snapshot.sh` and `scripts/funnel-report.sh`, which write down how many people reached the product because GitHub forgets traffic after fourteen days and the product sends nothing home. A count is summed over every published release by the kind of file a person takes; a token that may not read traffic gives a line that says so and an unreadable repository gives no line; one day is one line; the report subtracts; the workflow runs daily and on demand, writes to the `metrics` branch only, reads traffic with the owner's token only if the owner stored one, and nothing waits for it. Run against a stand-in `gh` (3.14.0).
- [`NoTelemetryGateTest`](../../application/src/test/java/org/nmox/studio/application/NoTelemetryGateTest.java): the front page says nothing reports usage, so no file under any module's `src/main` names an analytics or crash-reporting service, and the boot check refuses a start whose turned-on modules include the platform's own usage-statistics module. Origin: 3.14.0, the question every launch thread asks first; the platform ships that module's jar, and only its being off was true, with nothing holding it.
- [`MacLauncherProcessorTest`](../../application/src/test/java/org/nmox/studio/application/MacLauncherProcessorTest.java): on a Mac whose processor the bundled runtime was not built for, the launcher says so and starts on the person's own Java 21 when there is one; it never blames Gatekeeper for it. Origin: 3.14.0, an Intel Mac was told to right-click an app that could never start that way, because every download carries the quarantine attribute.
- [`CommandProbeTrustTest`](../../rack/src/test/java/org/nmox/studio/rack/devices/CommandProbeTrustTest.java), [`UntrustedRackArrivesAtRestTest`](../../rack/src/test/java/org/nmox/studio/rack/service/UntrustedRackArrivesAtRestTest.java): a folder nobody trusted has no tool started in it and nothing in its own saved rack started. Origin: 3.14.0, measured in the assembled 3.13.4 app: a clone's rack mounted devices whose version probes evaluated its `mix.exs`, asked the registry its `.npmrc` named and ran its `core.fsmonitor`, and a TEMPO saved running sent a request every five seconds. The probe's ledger entry had read BLESSED, fixed argv; the argv was fixed and the folder was not.
- [`ToolStartsInTheHomeFolderTest`](../../core/src/test/java/org/nmox/studio/core/process/ToolStartsInTheHomeFolderTest.java): a tool whose caller names no folder starts in the home folder, never in the folder the IDE was launched from. Origin: 3.14.0, `nmox` keeps the terminal's folder, and `yarn --version` there ran the program the folder's `.yarnrc.yml` named.
- [`AngularSpacePinParityTest`](../../rack/src/test/java/org/nmox/studio/rack/projectstudio/AngularSpacePinParityTest.java): The Angular template and the Angular learning space pin the same Angular line (v1.241.0).
- [`KitCatalogParityTest`](../../rack/src/test/java/org/nmox/studio/rack/projectstudio/KitCatalogParityTest.java): The Contract Kit's starters and the learning catalogue pin the same dependency versions (v1.141.0), on every manifest line of every shared chain and not one pin per chain (3.13.0).
- [`ViteSpacePinParityTest`](../../rack/src/test/java/org/nmox/studio/rack/projectstudio/ViteSpacePinParityTest.java): A Vite learning space rides the majors the Vite project templates write, both populations derived from what the generators emit; an exemption names a slug, a package and a reason, and fails once it exempts nothing. The spaces sat on Vite 5 while the templates moved to Vite 8 (3.13.0).
- [`ExpressSpacePinParityTest`](../../rack/src/test/java/org/nmox/studio/rack/projectstudio/ExpressSpacePinParityTest.java): The Express learning space and the Express project template write the same Express major; the template had moved to 5 and the space taught 4 (3.13.0).
- [`PreflightLaneParityTest`](../../tools/src/test/java/org/nmox/studio/tools/npm/PreflightLaneParityTest.java): Every toolchain the IDE lanes speak keeps a same-tool check in the PREFLIGHT ship gate (v1.163.0).

## The rack and the studios

Wiring laws for specific surfaces, each pinned because it would fail silently if unwired.

- [`KindVocabularyGateTest`](../../rack/src/test/java/org/nmox/studio/rack/devices/KindVocabularyGateTest.java): One vocabulary for which toolchain runs and tests how, and a kind with no run target greys instead of running node (v2.186.0).
- [`ServingAnnounceOrderGateTest`](../../rack/src/test/java/org/nmox/studio/rack/devices/ServingAnnounceOrderGateTest.java): Every serving device announces URL before READY through one method (v2.176.0).
- [`CommunityRacksGateTest`](../../rack/src/test/java/org/nmox/studio/rack/gallery/CommunityRacksGateTest.java): Every community rack file is indexed, passes the judge and mounts at rest (v2.179.0).
- [`BlockParityTest`](../../rack/src/test/java/org/nmox/studio/rack/blockstudio/BlockParityTest.java): Block Studio honours the external-edit pulse and ⌘I laws like every other studio (v1.79.0).
- [`MultiCloudParityTest`](../../infra/src/test/java/org/nmox/studio/infra/api/MultiCloudParityTest.java): Hetzner and Cloudflare nodes get the drift, destroy and cloud-init treatment DigitalOcean nodes have (v1.23.0).
- [`DbStudioSafetyGateTest`](../../dbstudio/src/test/java/org/nmox/studio/dbstudio/engine/DbStudioSafetyGateTest.java): DB Studio's destructive dialogs default to Cancel, and a 0-row UPDATE is a failure (v1.101.0).
- [`ConsoleBarLayoutGateTest`](../../dbstudio/src/test/java/org/nmox/studio/dbstudio/ui/ConsoleBarLayoutGateTest.java): DB Studio's console toolbar wraps instead of clipping (v1.273.0).
- [`OrganizeGesturesGateTest`](../../web3/src/test/java/org/nmox/studio/web3/ui/OrganizeGesturesGateTest.java): Contract Studio's Remove Network and Forget Deployment refuse the built-in, default to No, and drop the keychain entry off the EDT (v1.269.0).
- [`TasksLawsGateTest`](../../ui/src/test/java/org/nmox/studio/ui/tasks/TasksLawsGateTest.java): The Task Board renders plain text, targets the clicked card and defaults its confirms to No (v1.323.0).
- [`ShelfButtonsGateTest`](../../ui/src/test/java/org/nmox/studio/ui/actions/ShelfButtonsGateTest.java): While a shelf worker moves or deletes a tree, every button on the shelf greys (v2.184.0).
- [`FilterWiringGateTest`](../../ui/src/test/java/org/nmox/studio/ui/irc/FilterWiringGateTest.java): Every place an IRC line reaches a transcript consults the user's filters, local echo included (v2.10.2).
- [`NgSchematicParityGateTest`](../../ui/src/test/java/org/nmox/studio/ui/actions/NgSchematicParityGateTest.java): File ▸ New Angular Schematic offers exactly HALO's schematics, in order (v1.240.0).

## Named like a gate, testing a feature

These match the naming pattern this page is held to, but the "gate" in their name is a product feature, not a build law. They are listed so the index stays complete.

- [`EditGateTest`](../../dbstudio/src/test/java/org/nmox/studio/dbstudio/engine/EditGateTest.java): DB Studio's grid-editability gate: which result sets may be edited, and why not.
- [`TempoGateTest`](../../rack/src/test/java/org/nmox/studio/rack/devices/TempoGateTest.java): TEMPO's ENABLE jack runs the clock exactly while the gate is high.
- [`AutoUrlGateTest`](../../rack/src/test/java/org/nmox/studio/rack/devices/AutoUrlGateTest.java): VITALS and BEACON aim at the live web server when their URL is blank, and an explicit URL wins.

## Laws under other names

House laws whose class names do not end in one of the four suffixes. This section is curated rather than derived, but every name in it must still exist.

- [`DeviceContractTest`](../../rack/src/test/java/org/nmox/studio/rack/devices/DeviceContractTest.java): Every device in the catalogue has unique labelled ports, round-trips its state, fits its faceplate without overlap, and names every control (v1.41.0, v2.163.0).
- [`A11yContractTest`](../../rack/src/test/java/org/nmox/studio/rack/ui/controls/A11yContractTest.java): Every rack widget reports its role, name and value and works from the keyboard (v1.41.0).
- [`ConsoleJackContractTest`](../../rack/src/test/java/org/nmox/studio/rack/devices/ConsoleJackContractTest.java): Every device declaring a STOP or ENABLE jack handles it, and rear jacks never collide (v1.90.0).
- [`DeviceDocsTest`](../../rack/src/test/java/org/nmox/studio/rack/devices/DeviceDocsTest.java): `docs/devices.md` is generated from the catalogue and fails on drift.
- [`PluginVersionSingleHomeTest`](../../application/src/test/java/org/nmox/studio/application/PluginVersionSingleHomeTest.java): A build-plugin version lives only in the root pom's `pluginManagement` (v2.131.0).
- [`FxPinLockstepTest`](../../application/src/test/java/org/nmox/studio/application/FxPinLockstepTest.java): The OpenJFX version's four homes move together (v1.249.0).
- [`CiExportPinCurrencyTest`](../../rack/src/test/java/org/nmox/studio/rack/projectstudio/CiExportPinCurrencyTest.java): Export CI's action pins equal our own workflows' pins (v1.236.0).
- [`BrandingVersionStampTest`](../../application/src/test/java/org/nmox/studio/application/BrandingVersionStampTest.java): The committed branding version is the dev sentinel and every release job stamps it (v2.143.0).
- [`UpdateCenterTest`](../../ui/src/test/java/org/nmox/studio/ui/UpdateCenterTest.java): The update center's registration, catalog URL and release assets agree (v1.51.0).
- [`WindowShortcutsTest`](../../ui/src/test/java/org/nmox/studio/ui/WindowShortcutsTest.java): No window claims a chord the platform already owns, and every window chord shows in the menu (v1.38.1).
- [`ActionIdsResolveTest`](../../application/src/test/java/org/nmox/studio/application/ActionIdsResolveTest.java): Every `Actions.forID` the product calls names an action the assembled cluster registers (v3.1.0: the Terminal button asked for an id that never existed, so its "in the project" branch never ran from 1.212.0).
- [`CloneRepositoryReflectionTest`](../../application/src/test/java/org/nmox/studio/application/CloneRepositoryReflectionTest.java): The git classes the Welcome's Clone link names by reflection exist in the cluster with the constructor it calls (v3.1.0).
- [`DeadDoorsTest`](../../application/src/test/java/org/nmox/studio/application/DeadDoorsTest.java): Every menu row, chord and toolbar button of the connector-less bug-tracking module is hidden, derived from the assembled cluster (v3.1.0: "Find Tasks..." and "Report Task..." sat disabled on the Team menu).
- [`OpenedProjectsGroupTest`](../../application/src/test/java/org/nmox/studio/application/OpenedProjectsGroupTest.java): Opening a project opens the Navigator and no other platform explorer; the group's members are derived from the assembled cluster (v3.1.0: four duplicate file trees crowded the left dock).
- [`WindowMenuIsUnambiguousTest`](../../application/src/test/java/org/nmox/studio/application/WindowMenuIsUnambiguousTest.java): No two Window-menu rows share a name in any language, and every window is reachable there (v2.118.0).
- [`WayfindingVocabularyTest`](../../application/src/test/java/org/nmox/studio/application/WayfindingVocabularyTest.java): A menu path the product tells the user names a door that exists in the reader's language (v2.118.0).
- [`DocsMenuDoorsTest`](../../application/src/test/java/org/nmox/studio/application/DocsMenuDoorsTest.java): A menu path in the docs names a door that exists, in that document's language (v2.153.0).
- [`DocsLinksResolveTest`](../../application/src/test/java/org/nmox/studio/application/DocsLinksResolveTest.java): Every relative link and `#anchor` in the live docs lands, anchors computed by GitHub's own rule (v3.1.0: two anchors into the user guide had died when its chapters were renumbered).
- [`TimelessGuideTest`](../../application/src/test/java/org/nmox/studio/application/TimelessGuideTest.java): The user guide and the newcomer pages name no `vX.Y.Z` release tag; history lives in CHANGELOG.md (v3.1.0: forty had grown into the English guide).
- [`ImageRefsTest`](../../application/src/test/java/org/nmox/studio/application/ImageRefsTest.java): Every image a live doc references exists and every image is referenced (v2.32.0).
- [`MarkdownTableShapeTest`](../../application/src/test/java/org/nmox/studio/application/MarkdownTableShapeTest.java): No live doc glues a paragraph to a table or strands a row (v2.26.1).
- [`ChangelogLinkBlockTest`](../../application/src/test/java/org/nmox/studio/application/ChangelogLinkBlockTest.java): Every released version in the changelog has its compare link (v2.104.0).
- [`MenuRowsSpeakTest`](../../application/src/test/java/org/nmox/studio/application/MenuRowsSpeakTest.java): Every platform menu row is translated, with no mnemonic collision (v2.143.0); a collision is two rows pressing the same KEY, so `&Файл` and `(&A)` collide once the Russian table maps Ф to A (after 3.2.0).
- [`TranslatedMnemonicsTest`](../../application/src/test/java/org/nmox/studio/application/TranslatedMnemonicsTest.java): Every translated mnemonic reaches a key and no two top menu bar entries press the same one: the platform's own `Mnemonics`, loaded from the cluster beside the language's shipped `org-openide-awt_<lang>.jar` table, is run over every value that underlines a non-ASCII letter, and a language with no table may underline none (after 3.2.0, ledger 122: about 340 values each in Russian and Ukrainian reached no key, Hindi underlined Devanagari on its whole top bar, and four top bars clashed).
- [`ModuleDescriptorsSpeakTest`](../../application/src/test/java/org/nmox/studio/application/ModuleDescriptorsSpeakTest.java): Every module names itself through a localizing bundle, in every language (v2.140.0).
- [`MainWindowChromeSpeaksTest`](../../application/src/test/java/org/nmox/studio/application/MainWindowChromeSpeaksTest.java): Every editor tab and Quick Search category the cluster's layers declare speaks every language, and so does a checked ledger of code-named main-window chrome (Favorites, the Quick Search field, the status line) (3.2.0: a German walk read Source, History, Favorites and the Quick Search hint in English). The same gate holds the editor toolbar: every button DERIVED from `Editors/**/Toolbars/Default`, its tooltip key derived from the action's layer `ShortDescription` or named in the checked `editor-toolbar.txt` ledger, and every key overlaid in every language (3.2.0: every button above an editor, the SQL and XML ones included, read its tooltip in English).
- [`SpiHoldsNoProseTest`](../../core/src/test/java/org/nmox/studio/core/spi/SpiHoldsNoProseTest.java): No sentence lives in `core.spi`, which has no bundle (v2.101.0).
- [`SeedNamesAreNotLiteralsTest`](../../application/src/test/java/org/nmox/studio/application/SeedNamesAreNotLiteralsTest.java): Seed data a user first sees comes from a bundle (v2.130.0).
- [`ChromeLiteralRatchetTest`](../../application/src/test/java/org/nmox/studio/application/ChromeLiteralRatchetTest.java): No module grows its count of Swing sinks fed a bare English literal (v2.97.0).
- [`NarrowPaneHintBudgetTest`](../../application/src/test/java/org/nmox/studio/application/NarrowPaneHintBudgetTest.java): A hint in a narrow pane fits its budget in every language (v2.123.0).
- [`QuickSearchLabelsEscapedTest`](../../application/src/test/java/org/nmox/studio/application/QuickSearchLabelsEscapedTest.java): Every Quick Search result label is escaped where it reaches the platform's HTML renderer (v3.1.0: Block Studio's `<my-card>` was eaten as a tag).
- [`AuthoredMarkupIsNotGuardedTest`](../../application/src/test/java/org/nmox/studio/application/AuthoredMarkupIsNotGuardedTest.java): Markup the product authors is rendered, not guarded into literal tags (v2.128.0).
- [`InjectedJsPurityTest`](../../ui/src/test/java/org/nmox/studio/ui/browser/devtools/InjectedJsPurityTest.java): JavaScript injected into a page carries no Java-ism (v2.38.3).
- [`GeneratedJsPurityTest`](../../rack/src/test/java/org/nmox/studio/rack/projectstudio/GeneratedJsPurityTest.java): JavaScript the kits generate carries no Java-ism (v2.38.4).
- [`IdeWorkspaceFilesTest`](../../core/src/test/java/org/nmox/studio/core/util/IdeWorkspaceFilesTest.java): Every studio workspace file follows the naming convention REFLEX ignores (v1.281.0).
- [`LoadingGuardShapeTest`](../../apiclient/src/test/java/org/nmox/studio/apiclient/LoadingGuardShapeTest.java): API Studio's loading flag is raised only above a `try` and dropped only in a `finally` (v1.265.0).
- [`DialogSafetyTest`](../../infra/src/test/java/org/nmox/studio/infra/DialogSafetyTest.java): The Infra Designer's destroy and deploy dialogs default to the safe button (v1.98.0).
- [`LayerFolderDuplicateTest`](../../editor/src/test/java/org/nmox/studio/editor/LayerFolderDuplicateTest.java): No folder is declared twice in the editor layer (v2.18.0).
- [`PositionedRegistrationsTest`](../../editor/src/test/java/org/nmox/studio/editor/PositionedRegistrationsTest.java): Every completion and hyperlink registration carries a position (v2.28.0).
- [`PopupPositionUniquenessTest`](../../editor/src/test/java/org/nmox/studio/editor/PopupPositionUniquenessTest.java): No two popup entries share a position in one folder (v2.36.4).
