# The RELEASE320 dossier

What was measured on 2026-12-31 for package U1 of the
[work order](work-order-3.25.md). RELEASE320 is Apache NetBeans 32. The
product was 3.24.16 with `netbeans.version` changed and nothing else, and
everything ran on GitHub's machines. The version in the pom has not moved.

## Measured, and good

1. **It builds without a change to the source.** The window module of the
   assembled app says it is 32, so the build held what it was meant to hold.
2. **The tests.** Linux ran 11,610 and Windows 11,549. Two failed on each,
   both about the measurement: `DependencyTableGateTest` asks for the page of
   pins to be written again, and `ReleaseSigningLanesGateTest` refused the
   measuring workflow's own unpinned actions. SpotBugs was left out.
3. **It starts and it works.** All eleven journeys pass on macOS, Linux and
   Windows. RELEASE310 passed every test at this point and did not start
   ([its dossier](release310-dossier.md)), so this was the question.
4. **The names we reach by reflection are there.** Thirty platform classes
   were compared, member by member and instruction by instruction. 28 are the
   same, `LSPBindings`, `Refactoring`, `MIMEResolverImpl` and
   `AutoupdateCatalogParser` among them. `TermOptions` and `OutputOptions` have
   the same members and other code inside. Only the outer classes were
   compared; a nested class was not.
5. **The size** of the assembled app is the same, 311 MB on Linux.

## What moved

- **NetBinox is gone**, and with it ten bundles of Eclipse's runtime. The
  bundles are hosted by Felix alone now.
- **Git over SSH changes its client.** `org-eclipse-jgit-ssh-jsch` left and
  `org-eclipse-jgit-ssh-apache` came, with an agent bundle and Apache's sshd.
  This touches people who pull and push from the git window with a key, an
  agent, a passphrase or a line in `~/.ssh/config`.
- **JNA is a module of the platform** and no longer a library inside one.
- **`tomlj` left, Lucene went from 9 to 10** and brought a reader for older
  indexes. The local history and the search index of an existing user
  directory are read by it.
- slf4j 2.0.20, commons-io 2.22, JUnit 5.14.4, TestNG 7.12, asm 9.11, jsvg 1.7.2.

## Still to be looked at, in the change that moves the version

- Git over SSH in the assembled app: a key with and without a passphrase, an
  agent, a host alias, an unknown host, on all three systems. No test of ours
  does this today.
- A user directory of 3.24.16 opened by the new one: windows, options, local
  history, search index.
- The Terminal's colours and the output window's font and background, because
  their two classes changed inside.
- Whether the slf4j line in `application/pom.xml` is still needed.
- The five keymap profiles, key by key.
- The Browser, and a debug session with the Breakpoints window open: ledger
  98 closes when the exception is gone.
- `scripts/update-gauntlet.sh` from 3.24.16. When RELEASE310 came, installed
  copies could not take the new modules and needed an installer once. Expect
  the same, and say so in the release's first lines.
- `scripts/build-update-site.sh`, start to end, and the example device's pom.
