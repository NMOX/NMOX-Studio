# The RELEASE320 dossier

What was measured on 2026-12-31 for package U1 of the
[work order](work-order-3.25.md). RELEASE320 is Apache NetBeans 32. The
product was 3.24.16 with `netbeans.version` changed and nothing else, and
everything ran on GitHub's machines. The version in the pom has not moved.

**The verdict: we wait for NetBeans 33.** The product builds, passes its tests
and works on 32, and three things a person would meet are worse there. The
first is mended for 33 already; the other two stand in the development branch
as they stand in 32 (read on 2026-12-31). Nothing is known to be broken by
staying.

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

## What stands against it

1. **It does not start its bundles on a computer that writes its own digits.**
   Felix 7 puts Java's number into a version with the digits of the computer's
   language, and then cannot read it: Arabic in Saudi Arabia and Egypt,
   Persian and Marathi among them. JGit is one of the bundles that stay out.
   It is [apache/netbeans#9850](https://github.com/apache/netbeans/issues/9850),
   mended by Felix 8.1 in 33. RELEASE310 is not touched, because NetBinox hosts
   the bundles there: 3.24.16 was started as on a computer in each of
   `ar_SA`, `ar_EG`, `fa_IR`, `mr_IN`, `hi_IN` and `ar`. The build starts the
   app as `ar_SA` on every system since (`BOOT_SMOKE_COMPUTER`), so a platform
   with this defect is red.
2. **A key with a passphrase does not sign in.** The new client asks for the
   passphrase as for a password (`CredentialItem.Password`), and the git
   window's `CredentialsCallback` has a password only for a sign-in by
   password: for a key it answers nothing, and the sign-in is given up.
   Measured with an Ed25519 and an RSA key; both sign in on RELEASE310.
3. **What the client says about a server does not all reach the person.**
   The details go to Apache first and are not in this file.

Git over SSH was measured by a program that fetches as the git window does,
from a server of its own, on Linux, with the machine's own git as the control
before each case. The same on both: keys without a passphrase chosen by hand
(Ed25519, RSA in both file formats, ECDSA), an unknown server refused, a key
the server does not know, and a server that takes `rsa-sha2` only. On neither
did the program sign in with a key it was not given: the usual files in
`~/.ssh`, an agent, a host alias. The alias's address is found on 32 and not
on 31. The git window asks for a key in those cases, so what a person sees
there is still to be walked.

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

- Points 2 and 3 above, again, in the version we would move to. Then git over
  SSH in the assembled app, on macOS and Windows too. No test of ours does
  this today.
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
