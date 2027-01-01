#!/bin/bash
# What do the tests do when the event thread is late? (3.24.27, ledger 175)
#
#   scripts/probes/slow-window/run.sh <share> <ms> <seed> <modules> [maven args]
#
# Before an event is dispatched, the given share of them waits up to <ms>
# milliseconds. SlowWindow.java does it from the class path of the test JVM;
# nothing of the product or its tests is changed. Its log lines say that the
# run stayed headless and how many events were late: a run without them
# measured nothing, and an earlier one was void for want of them.
#
# Control, on the day: a test that posts an event and looks after 60 ms
# failed 5 times of 20 with 0.3 and 200, and never without.
#
# Measured 2027-01-01, no failure:
#   0.3  200 ms  core, apiclient, dbstudio, infra, ui, tools, project, editor
#   0.3  120 ms  web3
#   0.02 300 ms  rack (217,216 events, 4,315 late, eleven minutes of waiting)
#
# The modules are built from clean: an incremental build loses generated
# Bundle texts and fakes failures.
set -eu
cd "$(dirname "$0")/../../.."
SHARE="${1:?usage: run.sh <share> <ms> <seed> <modules> [maven args]}"; MS="${2:?ms}"; SEED="${3:?seed}"; MODULES="${4:?modules}"; shift 4
M2="${HOME}/.m2/repository"
VERSION="$(sed -n 's/.*<junit.version>\(.*\)<\/junit.version>.*/\1/p' pom.xml)"
OUT="$(mktemp -d "${TMPDIR:-/tmp}/nmox-slow-window.XXXXXX")"
trap 'rm -rf "$OUT"' EXIT INT TERM
CP="$(find "$M2/org/junit/platform" "$M2/org/apiguardian" "$M2/org/jspecify" "$M2/org/opentest4j" -name '*.jar' \
  | grep -E "/junit-platform-[a-z]+-${VERSION}\.jar|apiguardian|jspecify|opentest4j" | tr '\n' ':')"
mkdir -p "$OUT/classes/META-INF/services"
"${JAVA_HOME:?JAVA_HOME must name a JDK}/bin/javac" -proc:none -cp "$CP" -d "$OUT/classes" scripts/probes/slow-window/SlowWindow.java
echo SlowWindow > "$OUT/classes/META-INF/services/org.junit.platform.launcher.TestExecutionListener"
"$JAVA_HOME/bin/jar" cf "$OUT/slow.jar" -C "$OUT/classes" .
mvn -B clean test -pl "$MODULES" -am -fae -Dmaven.test.failure.ignore=true \
  -Dmaven.test.additionalClasspath="$OUT/slow.jar" -Dslow.p="$SHARE" -Dslow.ms="$MS" -Dslow.seed="$SEED" "$@" 2>&1 \
  | grep -aE 'SLOWWINDOW|Tests run: [0-9]+, .*[0-9]$|<<< (FAIL|ERR)|BUILD'
