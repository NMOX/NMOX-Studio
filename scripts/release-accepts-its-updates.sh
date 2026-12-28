#!/bin/bash
# Does the product accept the updates this release is about to publish?
#
# Since 3.24.2 the app installs a module from its update centre only when the
# release's own certificate signed it and it is the module, at the version,
# that the list says (org.nmox.studio.ui.update.ReleaseUpdates). A release
# signed with another key, or not at all, would be refused by every copy that
# is out there, so the release asks the same code first.
#
# Usage: scripts/release-accepts-its-updates.sh <folder with updates.xml and the NBMs> [assembled app]
set -eu
SITE=$(cd "${1:?usage: release-accepts-its-updates.sh <folder> [assembled app]}" && pwd)
HERE=$(cd "$(dirname "$0")" && pwd)
APP=${2:-$HERE/../application/target/nmoxstudio}
[ -f "$SITE/updates.xml" ] || { echo "no updates.xml in $SITE" >&2; exit 2; }
CP=$(find "$APP/platform" "$APP/nmoxstudio" -name '*.jar' | grep -vE '/locale/|/ext/' | paste -sd: -)
[ -n "$CP" ] || { echo "no assembled app at $APP" >&2; exit 2; }
OUT=$(mktemp -d)
trap 'rm -rf "$OUT"' EXIT
JAVA=${JAVA_HOME:+$JAVA_HOME/bin/}
"${JAVA}javac" -proc:none -nowarn -d "$OUT" -cp "$CP" "$HERE/release-accepts-its-updates/AcceptsItsUpdates.java"
"${JAVA}java" -cp "$OUT:$CP" org.nmox.studio.ui.update.AcceptsItsUpdates "$SITE"
