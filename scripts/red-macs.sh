#!/bin/bash
# The last job of a run whose Macs may be missing (continue-on-error): says
# which jobs did not succeed, and fails when one of them really failed
# (3.24.14). A Mac GitHub never gave is a warning; a Mac that said no is red.
#
#   scripts/red-macs.sh <run id>
set -uo pipefail
RUN=${1:?usage: red-macs.sh <run id>}
HERE=$(cd "$(dirname "$0")" && pwd)
# Without a summary to write to it is said here. Not by opening /dev/stdout: on
# Linux that is the same file with a second place to write at, and what was
# said first is written over.
say() { if [ -n "${GITHUB_STEP_SUMMARY:-}" ]; then cat >> "$GITHUB_STEP_SUMMARY"; else cat; fi; }
BAD=$(gh run view "$RUN" --json jobs \
        --jq '.jobs[] | select(.status == "completed") | select(.conclusion != "success" and .conclusion != "skipped") | .conclusion + ": " + .name') \
  || { echo "::error::the jobs of run $RUN could not be read"; exit 1; }
[ -n "$BAD" ] || { echo "Every job that ran is green." | say; exit 0; }
WORD=$("$HERE/no-runner.sh" "$RUN")
{ echo "Not green ($WORD):"; echo; printf '%s\n' "$BAD" | sed 's/^/- /'; } | say
if [ "$WORD" = no-runner ]; then
  echo "::warning::GitHub had no machine for: $(printf '%s' "$BAD" | tr '\n' ';')"
  exit 0
fi
echo "::error::$(printf '%s' "$BAD" | tr '\n' ';')"
exit 1
