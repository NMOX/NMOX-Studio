#!/bin/sh
# memory-preferences.sh <dir>: the journeys' preference store in memory, as a
# jar in <dir>. Prints the two launcher arguments that start the app on it,
# one a line, or says why it cannot and exits 1.
#
# Workspace Trust is kept in java.util.prefs, which is the store of whoever
# runs the script whatever user.home says. A picture of a project that really
# runs needs a grant, and that grant must be gone when the app is. Compiled
# from the journeys' one source, so there is no second copy to drift.
set -eu
DIR="${1:?usage: memory-preferences.sh <dir>}"
SRC="$(cd "$(dirname "$0")/.." && pwd)/application/src/test/java/org/nmox/studio/application/journey/MemoryPreferences.java"
case "$(uname -s)" in
  MINGW*|MSYS*|CYGWIN*) native() { cygpath -m "$1"; } ;;
  *) native() { printf '%s' "$1"; } ;;
esac
TOOLS="${JAVA_HOME:+$JAVA_HOME/bin/}"
mkdir -p "$DIR/memory"
if ! "${TOOLS}javac" --release 21 -d "$(native "$DIR/memory")" "$(native "$SRC")" >&2 \
    || ! "${TOOLS}jar" cf "$(native "$DIR/memory-preferences.jar")" -C "$(native "$DIR/memory")" . >&2; then
  echo "memory-preferences: a JDK's javac and jar are needed" >&2
  exit 1
fi
printf '%s\n' "-J-Xbootclasspath/a:$(native "$DIR/memory-preferences.jar")" \
  "-J-Djava.util.prefs.PreferencesFactory=org.nmox.studio.application.journey.MemoryPreferences"
