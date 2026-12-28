# Signing the update-center NBMs

The in-app update center (Tools ▸ Plugins) installs the product's module
NBMs. Since 3.24.2 it installs only what the release's own key signed.

**Status: ON since v2.42.0, and required since v3.24.2.** The three
repository secrets are set with a self-signed 4096-bit RSA keystore (10-year
validity; certificate published in the repo-root `KEYS` file, password
keychain-only on the release owner's machine, keystore master copy in
`~/.nmox/release-signing/`). Every module NBM in each release is
jarsigner-signed. The *installers* are signed another way, with their own
document: **[release-signing.md](./release-signing.md)**.

## What the app checks

The update centre's address is `nmoxupdate:https://…/updates.xml`, a URL
protocol of the product's own (`ui`, `ReleaseUpdates`):

1. **The list** is signed by nobody, and the platform acts on it while it
   reads it: it writes each licence to a file of the licence's name, with
   `../` in it if the list says so, fetches a licence that has an address, and
   reads a manifest's names without regard to capitals, so that a second
   spelling of the version wins. So the list is made again from the elements
   and attributes in `UpdateCatalog.MAY_SAY`, the ones our own lists have, and
   nothing else is handed on. **An attribute a new release needs has to be in
   there one release earlier.** Names that become files must be plain names.
   Each module's address is led through the same protocol, with the module
   and version the list promised in the fragment. Only https is let through,
   and plain http to this machine when the list came from this machine.
2. **A module** is fetched whole into a temporary file. Every entry must be
   signed by the certificate in the product (`NmoxTrustedCerts`), no name may
   be there twice, and its own `Info/info.xml` must say the module and version
   the list promised. Only then does the platform get its first byte.
3. **Otherwise** the download fails, the log says why, and a window says that
   an update was refused. The platform then speaks of a network problem; that
   text is its own.

It sits in the download because every way into the installer passes there.
Measured on RELEASE310 with modules of a stranger's (2026-12-28), without it:

| Way in | With `trusted` (to 3.24.1) | Without the flag |
|---|---|---|
| The installer's window | installed and run, no question | asks, with a Continue button (read in the bytecode) |
| Run In Background | not measured | asks, with the same window |
| `--modules --install` | installed, no question (v2.43.0, `--update-all`) | installed and run, no question |

So the command line would still take anything. It is not a way to update that
the product offers anybody; the Update gauntlet uses it, and with the check it
refuses like the others.

Only our own centre is checked this way. An update centre a person adds in
**Tools ▸ Plugins ▸ Settings** has an address of its own, and the platform's
rules hold there: its window asks about a stranger's module, its command line
does not (ledger 165).

The flag is written as `false` in the layer and not left out: a user
directory keeps the last value it was given.

The journey `not-ours` (`scripts/journey.sh not-ours <out>`) offers the
assembled app one module signed by a stranger under our name and one signed
by nobody, by all three ways.

## Changing the key

**An installed copy accepts only the certificates it was shipped with.** To
change the key, first ship a release, signed with the old key, whose
`NmoxTrustedCerts` holds both certificates; sign with the new one only after
that. Whoever skips that release has to install by hand. If the old key is
lost, there is no such release, and every copy has to be installed by hand.

A fork that publishes under its own name brings its own key, its own
certificate in `NmoxTrustedCerts` and `KEYS`, and its own address.

## What's already wired

- **Root `pom.xml`** has a `sign-nbms` profile that activates whenever
  `-Dnbm.keystore=<path>` is passed. It hands the keystore, alias, and
  password to the `nbm-maven-plugin`, which signs each module's `.nbm`.
- **`.github/workflows/release.yml`** decodes a base64 keystore secret into
  a file and passes those `-D` properties to the release build. Without the
  secret the release fails (3.24.2): it used to publish unsigned modules with
  a notice, and no installed copy would accept those now.
- **`scripts/release-accepts-its-updates.sh`** runs the product's own check on
  the list and the eleven modules before they are published. 3.0.0, 3.24.0
  and 3.24.1 pass it (measured 2026-12-28).

## One-time setup

### 1. Create a keystore

A self-signed key is all this needs: the product compares certificates and
asks no authority.

```bash
keytool -genkeypair \
  -keystore nmox-signing.jks -storepass 'CHOOSE-A-PASSWORD' \
  -keypass 'CHOOSE-A-PASSWORD' \
  -alias nmox -keyalg RSA -keysize 2048 -validity 3650 \
  -dname "CN=NMOX Studio, O=NMOX, C=US"
```

Keep `nmox-signing.jks` and the password somewhere safe and **out of git**.
Losing the key means that no installed copy can update itself any more (see
*Changing the key*); leaking it lets someone else sign NBMs as you.

### 2. Add three repository secrets

Repository → Settings → Secrets and variables → Actions → *New repository
secret*:

| Secret | Value |
|---|---|
| `NBM_SIGNING_KEYSTORE_BASE64` | `base64 -i nmox-signing.jks` (the whole file, base64-encoded) |
| `NBM_SIGNING_ALIAS` | the `-alias` you chose (`nmox` above) |
| `NBM_SIGNING_PASSWORD` | the store/key password |

On macOS/Linux: `base64 -i nmox-signing.jks | pbcopy` (or `| xclip`) to copy
the encoded keystore straight to the clipboard.

### 3. Tag a release

The next `git tag vX.Y.Z && git push --tags` build detects the secret,
signs every module NBM, and the update-center catalog it publishes carries
signed NBMs. A release without the secret stops at that step.

## Verifying a signed NBM

```bash
jarsigner -verify some-module.nbm      # -> "jar verified."
unzip -l some-module.nbm | grep META-INF   # -> <ALIAS>.SF and <ALIAS>.RSA
```

## Notes

- Only the **linux** release job builds the update-center NBMs, so that's
  the only job that signs. The macOS/Windows installer jobs are unaffected.
- The password reaches Maven as a `-D` property (the plugin's supported
  input). GitHub masks the secret in logs; on the ephemeral runner it is
  briefly visible in the process list, which is the standard trade-off for
  CI signing.
- The signing identity is yours to create and rotate — the pipeline never
  embeds a key, only reads the secret you provide.
