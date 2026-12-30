#!/bin/bash
# What the ten builds of the Soak workflow say, for a script and for a person
# (work order 3.25, P1).
#
# Usage:
#   scripts/soak-report.sh verdict <system> <run> <order> <Maven's exit> <log>
#       after a build, from the repository's root. Reads every module's
#       surefire reports and prints one line, and under it one line for each
#       test that failed and for each folder that was waited for:
#         SOAK system=windows-latest run=3 order=alphabetical build=0 tests=11035 failed=1 skipped=155 waited=2 red
#         FAILED windows-latest 3 dbstudio ReplacedConnectionTest.everyWayOutTakesTheGridsWithIt
#         WAITED windows-latest 3 [left open] for 120 ms after ...
#       The last word is green only when Maven ended with 0, tests ran, none
#       failed, and every module that has tests wrote reports.
#       Exit 0 for green, 1 for red.
#   scripts/soak-report.sh summary <folder> <runs> <system>...
#       over the files those lines were kept in: Markdown, with every test that
#       failed in any run, and a line for each run that left no verdict. A run
#       that is missing is never counted as green.
#       Exit 0 when every run of every system is there and green, 1 otherwise.
set -u

# the tests of one report that failed or broke, as Class.method; the program's own output is not read
failed() {
  awk '
    /<system-(out|err)>/ { inside = 1 }
    !inside && /<testcase / {
      name = $0; sub(/.*<testcase ([^>]* )?name="/, "", name); sub(/".*/, "", name)
      type = $0; sub(/.*classname="/, "", type); sub(/".*/, "", type); sub(/.*\./, "", type)
      said = 0
    }
    !inside && !said && /<(failure|error)[ >]/ { print (name == "" ? type : type "." name); said = 1 }
    /<\/system-(out|err)>/ { inside = 0 }
  ' "$1"
}

number() { n=$(sed -n "s/.* $2=\"\([0-9]*\)\".*/\1/p" "$1" | head -1); echo "${n:-0}"; }

verdict() {
  [ $# -eq 5 ] || { echo "usage: scripts/soak-report.sh verdict <system> <run> <order> <exit> <log>"; exit 2; }
  SYSTEM=$1; RUN=$2; ORDER=$3; BUILD=$4; LOG=$5
  TESTS=0; SKIPPED=0; FAILED=''; SILENT=''
  for POM in */pom.xml; do
    MODULE=${POM%/pom.xml}
    [ -n "$(find "$MODULE/src/test" -name '*Test.java' 2>/dev/null | head -1)" ] || continue
    RAN=0
    for REPORT in "$MODULE"/target/surefire-reports/TEST-*.xml; do
      [ -f "$REPORT" ] || continue
      SUITE=$(mktemp); grep -m 1 '<testsuite ' "$REPORT" > "$SUITE"
      N=$(number "$SUITE" tests); RAN=$((RAN + N)); SKIPPED=$((SKIPPED + $(number "$SUITE" skipped)))
      if [ "$(($(number "$SUITE" failures) + $(number "$SUITE" errors)))" -gt 0 ]; then
        FAILED="$FAILED$(failed "$REPORT" | sed "s/^/$MODULE /")
"
      fi
      rm -f "$SUITE"
    done
    [ "$RAN" -gt 0 ] || SILENT="$SILENT $MODULE"
    TESTS=$((TESTS + RAN))
  done
  FAILED=$(printf '%s' "$FAILED" | grep . | sort)
  COUNT=$(printf '%s' "$FAILED" | grep -c .)
  WAITED=$(grep -a '^\[left open\]' "$LOG" 2>/dev/null | tr -d '\r')
  WORD=green
  { [ "$BUILD" = 0 ] && [ "$TESTS" -gt 0 ] && [ "$COUNT" -eq 0 ] && [ -z "$SILENT" ]; } || WORD=red
  echo "SOAK system=$SYSTEM run=$RUN order=$ORDER build=$BUILD tests=$TESTS failed=$COUNT skipped=$SKIPPED waited=$(printf '%s' "$WAITED" | grep -c .) $WORD"
  [ -z "$FAILED" ] || printf '%s\n' "$FAILED" | sed "s/^/FAILED $SYSTEM $RUN /"
  [ -z "$WAITED" ] || printf '%s\n' "$WAITED" | sed "s/^/WAITED $SYSTEM $RUN /"
  for MODULE in $SILENT; do echo "SILENT $SYSTEM $RUN $MODULE ran no test"; done
  [ "$WORD" = green ]
}

summary() {
  [ $# -ge 3 ] || { echo "usage: scripts/soak-report.sh summary <folder> <runs> <system>..."; exit 2; }
  FOLDER=$1; RUNS=$2; shift 2
  ALL=$(find "$FOLDER" -type f -name '*.txt' -exec cat {} + 2>/dev/null | tr -d '\r')
  GOOD=yes
  echo "| System | Green | Red | No verdict | Tests in each run |"
  echo "|---|---|---|---|---|"
  MISSING=''
  for SYSTEM in "$@"; do
    LINES=$(printf '%s\n' "$ALL" | grep "^SOAK system=$SYSTEM ")
    GREEN=$(printf '%s\n' "$LINES" | grep -c ' green$')
    RED=$(printf '%s\n' "$LINES" | grep -c ' red$')
    GONE=''
    for RUN in $(seq "$RUNS"); do
      printf '%s\n' "$LINES" | grep -q " run=$RUN " || GONE="$GONE $RUN"
    done
    COUNTS=$(printf '%s\n' "$LINES" | sed -n 's/.* tests=\([0-9]*\) .*/\1/p' | sort -n | uniq -c | awk '{ printf "%s%s (%s runs)", (NR > 1 ? ", " : ""), $2, $1 }')
    echo "| $SYSTEM | $GREEN | $RED | $(echo "${GONE:-none}" | sed 's/^ //') | $COUNTS |"
    [ "$GREEN" -eq "$RUNS" ] && [ -z "$GONE" ] || GOOD=no
    [ -z "$GONE" ] || MISSING="$MISSING- $SYSTEM: run$GONE left no verdict (no machine, a time limit, or a build that never came to its tests)
"
  done
  echo
  # one test a line: how many runs, and which, in their order (a folder on Linux lists its files in none)
  FAILED=$(printf '%s\n' "$ALL" | sort -k3,3n | awk '$1 == "FAILED" {
      key = $5 " (" $4 ", " $2 ")"; count[key]++; runs[key] = runs[key] " " $3
    } END { for (k in count) printf "- %s of the runs: %s, run%s\n", count[k], k, runs[k] }' | sort -t' ' -k2,2nr -k6)
  if [ -n "$FAILED" ]; then echo "Failed in at least one run:"; echo; printf '%s\n' "$FAILED"; else echo "No test failed in any run."; fi
  printf '%s\n' "$ALL" | awk '$1 == "SILENT" { $1 = "-"; print }'
  [ -z "$MISSING" ] || printf '%s' "$MISSING"
  # a wait is no failure; what is waited for in most runs is the next leak
  WAITED=$(printf '%s\n' "$ALL" | sed -nE 's/^WAITED ([^ ]+) [0-9]+ \[left open\] for ([0-9]+) ms after ([^:]+): .*/\3 (\1) \2/p' \
    | awk '{ key = $1 " " $2; count[key]++; if ($3 > most[key]) most[key] = $3 }
        END { for (k in count) printf "- %d times: %s, at most %d ms\n", count[k], k, most[k] }' | sort -t' ' -k2,2nr -k4 | head -40)
  [ -z "$WAITED" ] || { echo; echo "Temporary folders that had to be waited for (no failure):"; echo; printf '%s\n' "$WAITED"; }
  echo
  [ "$GOOD" = yes ] && echo "SOAK summary: green" || echo "SOAK summary: red"
  [ "$GOOD" = yes ]
}

case "${1:-}" in
  verdict) shift; verdict "$@" ;;
  summary) shift; summary "$@" ;;
  *) echo "usage: scripts/soak-report.sh verdict|summary ..."; exit 2 ;;
esac
