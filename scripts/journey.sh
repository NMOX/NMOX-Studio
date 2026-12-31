#!/bin/sh
# journey.sh: use the ASSEMBLED app and check, from outside it, what came of it.
#
#   scripts/journey.sh <name|all|installs|debuggers|templates> <output-dir>
#
# "all" needs no network. "installs" fetches real tools from their registries
# into throwaway projects first, so it is for a runner. So is "templates": the
# New Project wizard makes each of its fifteen starters, and what each offers
# of Run, Test and Build is pressed. Three more go by name:
# "mistyped" needs an INSTALLED app, which carries a TypeScript of its own
# (NMOX_JOURNEY_APP names it, NMOX_JOURNEY_OWN_RUNTIME=1 leaves it the runtime
# beside it), "network-folder" needs Windows, and "updated" needs an installed
# app of an OLDER release, which it brings up to date from the real centre.
#
# The boot smoke test starts the app and the platform walk photographs it.
# Neither makes it do anything, and for that reason no lane saw that a tool
# npm had installed could not be started on Windows in any release before
# 3.23.1. A journey opens a project, answers the trust question, presses Run,
# and then somebody else looks: at the page that is served, at the processes,
# at the files.
#
# The journeys are Java (application/src/test/java/.../journey) and are
# compiled here, from source, into a temporary folder: nothing of them is in
# the app that ships. Each runs once, in a home, a user directory and a
# preference store of its own, in English. The last line is the verdict,
# "Journeys run: N, Failures: N"; no such line is a failure.
#
# "talk" in place of a name starts the app and hands it to you, one request a
# line: how a journey is written. The requests are the cases in Agent.answer.
#
# On a developer's machine it needs no network, and says so best when it is
# given none (macOS; loopback is how the journey speaks to the app):
#   sandbox-exec -p '(version 1)(allow default)(deny network*)
#     (allow network-bind network-inbound (local ip "localhost:*"))
#     (allow network-outbound (remote ip "localhost:*"))
#     (allow network* (local unix-socket) (remote unix-socket))' \
#     scripts/journey.sh all journey-out
# Put a curl to an outside address in its place first and see it fail. Until
# 3.24.9 this said (allow network* (local ip "localhost:*") ...), which every
# outgoing connection matches as well, so nothing was denied.
set -eu
cd "$(dirname "$0")/.."

NAME="${1:?usage: journey.sh <name|all|installs|debuggers|templates> <output-dir>}"
OUT="${2:?usage: journey.sh <name|all|installs|debuggers|templates> <output-dir>}"
APP_DIR="${NMOX_JOURNEY_APP:-application/target/nmoxstudio}"
[ -d "$APP_DIR/bin" ] || { echo "journey: no app at $APP_DIR; build it first (mvn clean package -DskipTests)"; exit 2; }
[ -n "${JAVA_HOME:-}" ] || { echo "journey: JAVA_HOME must name a JDK"; exit 2; }

case "$(uname -s)" in
  MINGW*|MSYS*|CYGWIN*) native() { cygpath -m "$1"; } ;;
  *) native() { printf '%s' "$1"; } ;;
esac

RUNTIME="$(native "$JAVA_HOME")"; [ -z "${NMOX_JOURNEY_OWN_RUNTIME:-}" ] || RUNTIME=own
BUILD="$(mktemp -d "${TMPDIR:-/tmp}/nmox-journey-build.XXXXXX")"
trap 'rm -rf "$BUILD"' EXIT INT TERM
SOURCES=application/src/test/java/org/nmox/studio/application/journey
mkdir -p "$BUILD/classes" "$OUT"
set --
for source in "$SOURCES"/*.java; do
  case "$source" in *Test.java) ;; *) set -- "$@" "$source" ;; esac # the gate over them runs in the build
done
"$JAVA_HOME/bin/javac" -encoding UTF-8 -d "$(native "$BUILD/classes")" "$@"
printf 'Premain-Class: org.nmox.studio.application.journey.Agent\n' > "$BUILD/manifest"
"$JAVA_HOME/bin/jar" --create --file "$(native "$BUILD/agent.jar")" --manifest "$(native "$BUILD/manifest")" \
  -C "$(native "$BUILD/classes")" .

"$JAVA_HOME/bin/java" -cp "$(native "$BUILD/agent.jar")" org.nmox.studio.application.journey.Runner \
  "$(native "$APP_DIR")" "$(native "$BUILD/agent.jar")" "$RUNTIME" "$(native "$OUT")" "$NAME"
