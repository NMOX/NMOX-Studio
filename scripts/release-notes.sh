#!/bin/sh
# release-notes.sh — what a release page says above its twenty-one files.
#
#   scripts/release-notes.sh <version> [changelog]     (prints Markdown)
#
# Until 3.15.0 a release page was GitHub's generated notes: one line, the
# pull request's title. Under it sat twenty-one assets in alphabetical
# order, five installers scattered among eleven module files named
# "1.0-SNAPSHOT.nbm", and nothing said which one to take. "Download the
# latest release" is the README's answer for everyone who does not use
# Homebrew, so that page was the product's front door with no sign on it.
#
# This prints the sign: which file is for which machine, what the other
# files are for, and what changed, taken from the CHANGELOG's own entry
# for the version (the entry's Proof section stays in the CHANGELOG; the
# page links to it). The Release workflow passes the result as the
# release's body.
#
# It REFUSES rather than publish a page with no notes: a version with no
# CHANGELOG entry, or an entry with nothing in it, exits non-zero and the
# release job stops before it creates anything.
set -eu

VERSION=${1:?usage: release-notes.sh <version> [changelog]}
ROOT=$(cd "$(dirname "$0")/.." && pwd)
CHANGELOG=${2:-"$ROOT/CHANGELOG.md"}

printf '%s' "$VERSION" | grep -Eq '^[0-9]+\.[0-9]+\.[0-9]+$' \
  || { echo "release-notes: '$VERSION' is not a version (X.Y.Z)" >&2; exit 2; }
[ -f "$CHANGELOG" ] || { echo "release-notes: no changelog at $CHANGELOG" >&2; exit 2; }

# The entry: from its "## [X.Y.Z]" heading to the next "## [" heading, and
# no further than its "### Proof" heading or the link definitions at the
# foot of the file. The heading itself is left out; the page has a title.
ENTRY=$(awk -v want="## [$VERSION]" '
  index($0, want) == 1 { inside = 1; next }
  inside && /^## \[/ { exit }
  inside && /^### Proof[[:space:]]*$/ { exit }
  inside && /^\[[0-9]+\.[0-9]+\.[0-9]+\]: / { exit }
  inside { print }
' "$CHANGELOG")

# Something to say: at least one line that is not blank.
printf '%s\n' "$ENTRY" | grep -q '[^[:space:]]' \
  || { echo "release-notes: CHANGELOG.md has no entry for $VERSION, or the entry is empty" >&2; exit 1; }

REPO=https://github.com/NMOX/NMOX-Studio

# The CHANGELOG links to files beside it: [the questions page](docs/faq.md).
# On a release page the same link resolves against /releases/tag/ and is
# dead, so every link whose target is a path in the repository is pointed
# at that file AS TAGGED. A target with a colon in it (https:, mailto:) or
# one that is only an anchor does not match and is left as written.
ENTRY=$(printf '%s\n' "$ENTRY" | sed \
  "s|](\([A-Za-z0-9_.][A-Za-z0-9_./-]*\)\(#[^)]*\)\{0,1\})|]($REPO/blob/v$VERSION/\1\2)|g")

# What the product is comes first: this page is often the first one a
# stranger sees, and until 3.24.33 it opened with a table of files.
cat <<EOF
**NMOX Studio is a desktop IDE for web developers.** Editor, debugger,
browser, database client, API client and a task runner you wire together
like studio hardware, all in one window. Free and open source, on macOS,
Windows and Linux. [What's new, version by version]($REPO/blob/v$VERSION/docs/whats-new.md)

![The Task Rack while a small shop runs](https://raw.githubusercontent.com/NMOX/NMOX-Studio/v$VERSION/ui/src/main/release/website/shots/rack.png)

## Which file

| Your machine | Download |
|---|---|
| macOS 11 or newer, Apple silicon | \`NMOX-Studio-$VERSION-macos.dmg\` |
| Windows 10 or newer, x64 | \`NMOX-Studio-$VERSION-windows-setup.exe\` |
| Debian or Ubuntu, x86-64 | \`nmox-studio_${VERSION}_amd64.deb\` |
| Any other Linux, x86-64 | \`NMOX-Studio-$VERSION-linux.tar.gz\` |
| Anything else that has Java 21 or newer | \`NMOX-Studio-$VERSION-portable.zip\` |

The Windows installer is not signed yet: when SmartScreen stops it, choose
More info, then Run anyway. An Intel Mac and Linux on arm64 take the
portable zip. It brings no Java, no Browser and no TypeScript of its own.

The four installers carry their own Java runtime, so the app needs
nothing else. A plain HTML page runs as it is; a JavaScript project also needs
Node and npm. On a Mac with Homebrew, \`brew install nmox/nmox-studio/nmox-studio\`
installs the same \`.dmg\`; Homebrew asks once whether you trust it. [Installing]($REPO/blob/v$VERSION/INSTALL.md)
has the steps for each, and what the Windows SmartScreen notice means.

You do not need the other files. The \`.nbm\` files, \`updates.xml\` and
\`updates.xml.gz\` are what a copy already installed reads when it
updates itself.
\`SHA256SUMS\` and its signature \`SHA256SUMS.asc\`
[verify a download]($REPO/blob/v$VERSION/INSTALL.md#verifying-what-you-downloaded),
and \`NMOX-Studio-$VERSION-sbom.json\` lists every component inside.

## What changed
EOF
printf '%s\n' "$ENTRY"
cat <<EOF

How each change was proven is in the
[changelog's entry for $VERSION]($REPO/blob/v$VERSION/CHANGELOG.md).
EOF
