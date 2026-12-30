#!/bin/bash
# The tests you changed, many times over, before they are pushed (work order
# 3.25, P1). A test with a race in it passes most of the time, so one green
# run says little about a new one.
#
# Usage: scripts/soak.sh [N]        N runs, 20 unless you say
#
# It takes the test classes that differ from where this branch left
# origin/main, what is not committed included. A changed helper (a fixture)
# counts for the test classes beside it that name it. Every second run goes
# through the classes in the reverse order. On a Mac the runs also ask what a
# test left open in its temporary folder, which only Windows would refuse to
# delete (config/test-support, NothingLeftOpen).
#
# It stops at the first run that is not green. The last line is the verdict:
#   SOAK: runs=20 of 20 classes=3 tests=57 green
#   SOAK: runs=7 of 20 classes=3 order=alphabetical red: <why>
#   SOAK: no test class changed since <commit>, so nothing was run
# Exit 0 for the first and the last, 1 for a red run, 2 when it could not begin.
#
# It needs a build made before (mvn install -DskipTests), like every other -o
# command here. A changed product class is not its business: name that class's
# test to Maven yourself.
set -u
cd "$(dirname "$0")/.." || exit 2

RUNS=${1:-20}
case "$RUNS" in ''|*[!0-9]*|0*) echo "usage: scripts/soak.sh [how many runs]"; exit 2 ;; esac
FORK=$(git merge-base HEAD origin/main 2>/dev/null) \
  || { echo "SOAK: this repository has no origin/main to compare with"; exit 2; }

CHANGED=$( { git diff --name-only --diff-filter=d "$FORK" -- && git ls-files --others --exclude-standard; } \
  | grep -E '^[^/]+/src/test/java/.*\.java$' | sort -u)

# a helper stands for the test classes of its own folder that name it
tests_of() {
  while read -r FILE; do
    case "$FILE" in
      '') ;;
      *Test.java) echo "$FILE" ;;
      *) grep -lwF -- "$(basename "$FILE" .java)" "$(dirname "$FILE")"/*Test.java 2>/dev/null ;;
    esac
  done
}
CLASSES=$(printf '%s\n' "$CHANGED" | tests_of | sort -u)

# a gate that reads the assembled app has none to read here
PACKAGED=$(sed -n 's:.*<exclude>\*\*/\(.*\)\.java</exclude>.*:\1:p' application/pom.xml 2>/dev/null)
NAMES=''; MODULES=''; REPORTS=''; COUNT=0
for FILE in $CLASSES; do
  NAME=$(basename "$FILE" .java)
  if printf '%s\n' "$PACKAGED" | grep -qxF -- "$NAME"; then
    echo "left out: $NAME reads the assembled app (mvn verify runs it)"
    continue
  fi
  MODULE=${FILE%%/*}
  NAMES="$NAMES,$NAME"
  # surefire's own report on the class, by its full name
  TYPE=${FILE#*/src/test/java/}; TYPE=$(printf '%s' "${TYPE%.java}" | tr '/' '.')
  REPORTS="$REPORTS $MODULE/target/surefire-reports/TEST-$TYPE.xml"
  case ",$MODULES," in *",$MODULE,"*) ;; *) MODULES="$MODULES,$MODULE" ;; esac
  COUNT=$((COUNT + 1))
done
NAMES=${NAMES#,}; MODULES=${MODULES#,}
if [ "$COUNT" -eq 0 ]; then
  echo "SOAK: no test class changed since $(git rev-parse --short "$FORK"), so nothing was run"
  exit 0
fi
echo "$COUNT test class(es) in $MODULES, $RUNS times: $NAMES"

LOG=$(mktemp "${TMPDIR:-/tmp}/nmox-soak.XXXXXX") || exit 2
red() {
  grep -aE '^\[ERROR\]|\[left open\]' "$LOG" | cut -c1-400 | head -40
  echo "the whole run: $LOG"
  echo "SOAK: runs=$RUN of $RUNS classes=$COUNT order=$ORDER red: $1"
  exit 1
}

RUN=0
while [ "$RUN" -lt "$RUNS" ]; do
  RUN=$((RUN + 1))
  ORDER=alphabetical
  [ $((RUN % 2)) -eq 0 ] && ORDER=reversealphabetical
  rm -f $REPORTS
  mvn -o -B test -pl "$MODULES" -am -Dtest="$NAMES" -Dsurefire.failIfNoSpecifiedTests=false \
    -Dsurefire.runOrder="$ORDER" -Dnmox.test.openfiles=true -Dspotbugs.skip=true -Djacoco.skip=true > "$LOG" 2>&1
  EXIT=$?
  [ "$EXIT" -eq 0 ] || red "Maven ended with $EXIT"
  for REPORT in $REPORTS; do
    grep -m 1 '<testsuite ' "$REPORT" 2>/dev/null | grep -q ' tests="[1-9]' || red "$(basename "$REPORT" .xml | sed 's/.*\.//') ran no test"
  done
  # one line a module, without a time: the verdict line, and what it counted
  TESTS=$(sed -nE 's/^\[(INFO|WARNING)\] Tests run: ([0-9]+), Failures: 0, Errors: 0, Skipped: [0-9]+$/\2/p' "$LOG" \
    | awk '{ n += $1 } END { print n + 0 }')
  [ "$TESTS" -gt 0 ] || red "there is no verdict line"
  echo "run $RUN of $RUNS: $TESTS tests, $ORDER, green"
  grep -a '^\[left open\]' "$LOG"
done
rm -f "$LOG"
echo "SOAK: runs=$RUNS of $RUNS classes=$COUNT tests=$TESTS green"
