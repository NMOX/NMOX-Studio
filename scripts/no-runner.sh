#!/bin/bash
# Did a workflow run end because GitHub had no machine for it, or because
# something failed? (3.24.0) One word on stdout; reads GitHub, changes
# nothing.
#
# Why it exists: between 2026-12-24 and 2026-12-27 GitHub had no macOS
# machine for fifteen of forty runs. Such a job is cancelled after fifteen
# minutes with no step run, the check reads "fail", and the ship gate
# stopped as it does for a red test. It is told apart by the job's own
# annotation and by nothing else: a job a person cancelled, one that timed
# out and one that failed are all still failures.
#
# Usage: no-runner.sh <run id>
# A job still running has said nothing and is left out: the last job of a run
# may ask about the ones before it (update-gauntlet.yml, journey.yml).
# Echoes one of:
#   no-runner  every job that did not succeed was never given a machine
#   failed     at least one job ended any other way
#   unread     GitHub did not say: no answer, or no job that did not succeed
set -u
RUN=${1:?usage: no-runner.sh <run id>}
SENTENCE="The job was not acquired by Runner of type hosted even after multiple attempts"

BAD=$(gh run view "$RUN" --json jobs \
        --jq '.jobs[] | select(.status == "completed") | select(.conclusion != "success" and .conclusion != "skipped") | (.databaseId | tostring) + " " + .name') \
  || { echo unread; exit 0; }
[ -n "$BAD" ] || { echo unread; exit 0; }
while read -r ID NAME; do
  SAID=$(gh api "repos/{owner}/{repo}/check-runs/$ID/annotations" --jq '.[].message') || { echo unread; exit 0; }
  printf '%s\n' "$SAID" | /usr/bin/grep -Fxq "$SENTENCE" || { echo failed; exit 0; }
  echo "no machine for: $NAME" >&2
done <<< "$BAD"
echo no-runner
