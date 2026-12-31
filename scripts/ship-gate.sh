#!/bin/bash
# The hardened ship gate (v2.26.0 semantics, committed to the repo in
# v2.37.8 after a reboot wiped the scratchpad copy): prove the PR's
# checks, merge, then prove docs/main-green/tag against the MERGE SHA
# from the PR record — no worktree access, no version literals to rot
# (the docs-landed check derives from TAG). Run detached:
#   nohup scripts/ship-gate.sh <pr> <vX.Y.Z> > gate.log 2>&1 &
set -u
# where THIS copy of the gate lives, read before the cd below: a gate run
# from a release's own worktree must find the scripts that release adds
# (the main checkout only receives them after that release is published).
HERE=$(cd "$(dirname "$0")" && pwd)
# ... and the repository is the one that copy is in, wherever that is
# (3.24.0; it was one machine's path). Nothing below touches the tree.
ROOT=$(git -C "$HERE" rev-parse --show-toplevel) && cd "$ROOT" || { echo "NO-REPOSITORY: $HERE is in none"; exit 1; }
PR=${1:?usage: ship-gate.sh <pr-number> <vX.Y.Z>}; TAG=${2:?usage: ship-gate.sh <pr-number> <vX.Y.Z>}
PUSH='git -c url.git@github.com:.insteadOf=ssh-bypass: push ssh-bypass:NMOX/NMOX-Studio.git'

# a fail is terminal only when it belongs to the PR's CURRENT head —
# a force-push moments before this gate leaves the rollup showing the
# OLD head's failure until the new run registers (bit twice, v2.36.2
# and v2.39.1: both "failures" were stale reads). The grace: on fail,
# re-read after 20s and only die when the fail persists with nothing
# pending behind it.
FAILS=0
# A check that failed because GitHub had no machine for it is not a
# failure of the change (3.24.0; no-runner.sh tells the two apart). Its
# failed jobs are run again, at most four times, waiting five minutes more
# each time; the lanes that are green stay green. Anything else stops the
# gate as it always did.
NO_RUNNER=0
# prints the runs behind the failed checks when EVERY one had no machine
runs_without_a_machine() {
  local RUNS R RED
  RED=$(gh pr checks $PR 2>/dev/null | /usr/bin/awk -F'	' '$2 == "fail" {print $4}')
  # a red check that is no Actions run (a service's own) had no machine to miss
  printf '%s\n' "$RED" | /usr/bin/grep -qv '/actions/runs/[0-9]' && return 1
  RUNS=$(printf '%s\n' "$RED" | /usr/bin/sed -n 's|.*/actions/runs/\([0-9][0-9]*\)/.*|\1|p' | sort -u)
  [ -n "$RUNS" ] || return 1
  for R in $RUNS; do
    [ "$("$HERE/no-runner.sh" "$R")" = no-runner ] || return 1
  done
  echo "$RUNS"
}
# A run that was run again has to say itself that it succeeded: while its
# new jobs are being made, its old checks can be off the list, and a list
# without them reads as passed.
# The same between two jobs of a first run (3.24.14): the builds are made
# when the job before them has ended, and for a moment that one's pass is the
# whole list. So every run behind the list is asked, not only a repeated one.
RERUNS=""
runs_green() {
  local R SEEN
  SEEN=$(gh pr checks $PR 2>/dev/null | /usr/bin/sed -n 's|.*/actions/runs/\([0-9][0-9]*\)/.*|\1|p')
  [ -n "$SEEN" ] || return 1
  for R in $(printf '%s\n' $SEEN $RERUNS | sort -u); do
    [ "$(gh run view "$R" --json status,conclusion --jq '.status+":"+(.conclusion // "")' 2>/dev/null)" = completed:success ] || return 1
  done
}
# GREEN is the gate's own statement that the loop ENDED on a pass
# (3.5.13). The loop used to fall through after its sixty rounds: a
# queue that kept the checks pending for half an hour walked into the
# merge below with nothing verified, and the tree-identity fast path
# then called that head "green" and tagged it.
# A run somebody started again while the gate waited to do the same is
# running, which is all the gate wanted (ledger 162).
run_again() {
  gh run rerun "$1" --failed && return 0
  case "$(gh run view "$1" --json status --jq .status 2>/dev/null)" in ""|completed) return 1;; esac
  echo "run $1 is running already"
}
GREEN=0
# 150 rounds of thirty seconds: three lanes take 25 to 30 minutes on a
# quiet night and a queued runner adds to that, so sixty rounds (3.5.13
# and before) ran out while the checks were still honestly pending — the
# gate stopped by name, as it should, and had to be started twice for
# 3.5.13 and for 3.6.0. The bound is still a bound.
i=0
while [ $((i+=1)) -le 150 ]; do
  STATE=$(gh pr checks $PR 2>/dev/null | /usr/bin/awk -F'	' '{print $2}' | sort -u | tr '\n' ' ')
  echo "checks: $STATE"
  case "$STATE" in
    *fail*)
      FAILS=$((FAILS+1))
      if [ "$FAILS" -ge 2 ] && [[ "$STATE" != *pending* ]]; then
        IDLE=$(runs_without_a_machine) || { echo "CHECKS-FAILED: $STATE"; exit 1; }
        [ "$NO_RUNNER" -lt 4 ] || { echo "NO-RUNNER: GitHub had no machine, five times; nothing failed"; exit 3; }
        NO_RUNNER=$((NO_RUNNER+1))
        echo "no machine for run $(echo $IDLE); running it again, $NO_RUNNER of 4, in $((NO_RUNNER*5-5)) minutes"
        sleep $((NO_RUNNER*300-300))
        for R in $IDLE; do
          run_again "$R" || { echo "RERUN-REFUSED: $R"; exit 1; }
          RERUNS="$RERUNS $R"
        done
        # the old failure is still what GitHub answers for a moment: ten looks for the new run
        for look in 1 2 3 4 5 6 7 8 9 10; do
          sleep 15
          gh pr checks $PR 2>/dev/null | /usr/bin/grep -q "	pending	" && break
        done
        FAILS=0; i=0
        continue
      fi
      sleep 20; continue;;
  esac
  FAILS=0
  if [[ "$STATE" == *pass* && "$STATE" != *pending* ]] && runs_green; then GREEN=1; break; fi
  sleep 30
done
[ "$GREEN" = 1 ] || { echo "CHECKS-TIMEOUT: the checks never read as passed ($STATE)"; exit 1; }
# the squash commit is named by the PULL REQUEST, stated here (v3.5.9):
# left to GitHub's default, a one-commit request is named after that
# commit instead, and v3.5.8 reached main as "wip: … (#842)". The
# subject is decided by scripts/squash-subject.sh, which refuses an
# empty or working-note title — so the gate stops BEFORE the merge.
PRTITLE=$(gh pr view $PR --json title --jq '.title')
SUBJECT=$("$HERE/squash-subject.sh" "$PRTITLE" "$PR") || { echo "SQUASH-SUBJECT-REFUSED"; exit 1; }
gh pr merge $PR --squash --subject "$SUBJECT" 2>&1 | /usr/bin/tail -1
# the pipe above reports tail's exit, so the merge is READ BACK (3.5.13):
# GitHub can take a moment to say MERGED, hence the three looks
MERGED=""
for i in 1 2 3; do
  MERGED=$(gh pr view $PR --json state --jq '.state' 2>/dev/null)
  [ "$MERGED" = MERGED ] && break
  sleep 5
done
[ "$MERGED" = MERGED ] || { echo "MERGE-FAILED: the pull request reads '$MERGED'"; exit 1; }
# fetch only — NEVER checkout: a gate that switches the working tree
# to main while a unit is mid-flight silently reroutes the developer's
# commits onto local main (bit hard on 2026-08-25, PR 583 shipped
# near-empty). Every proof below reads objects via `git show <sha>:`,
# which needs the fetch, not a checkout.
echo "merged"
SHA=$(gh pr view $PR --json mergeCommit --jq '.mergeCommit.oid')
echo "merge sha: $SHA"
# fetch with retry (v2.38.9): GitHub can take a few seconds to
# materialize a squash commit — `git show` losing that race read as a
# false DOCS-MISSING on 2026-08-26. Three tries, five seconds apart.
for i in 1 2 3; do
  git fetch -q origin main && git cat-file -e "$SHA" 2>/dev/null && break
  sleep 5
done
git cat-file -e "$SHA" || { echo "MERGE-SHA-UNFETCHABLE"; exit 1; }
git show "$SHA:CHANGELOG.md" | grep -Fq "## [${TAG#v}] - " && echo "docs landed" || { echo "DOCS-MISSING"; exit 1; }
# tree-identity fast path (v2.38.9, David: "these waits slow us
# down"): a squash of a GREEN pr head into an unmoved main produces a
# commit with the IDENTICAL TREE the three PR lanes just verified —
# same tree, same verdict, so waiting for main CI to re-verify it
# re-proves a proven thing at five minutes a release. Tag now; main
# CI still runs and its verdict lands in the log for the record.
PRHEAD=$(gh pr view $PR --json headRefOid --jq '.headRefOid')
if [ -n "$PRHEAD" ]    && [ "$(git rev-parse "$SHA^{tree}")" = "$(git rev-parse "$PRHEAD^{tree}" 2>/dev/null)" ]; then
  echo "tree-identical to the green PR head — tagging without the main-CI wait"
else
  echo "tree differs from PR head (main moved) — waiting for main CI"
  RERAN=0; NO_RUNNER=0; i=0
  while [ $((i+=1)) -le 90 ]; do
    R=$(gh run list --workflow build-and-test.yml --branch main --commit "$SHA" --json status,conclusion,databaseId --jq '.[0] | .status+":"+(.conclusion // "")+":"+(.databaseId|tostring)' 2>/dev/null)
    V=${R%:*}
    echo "main: $V::$SHA"
    [[ "$V" == completed:success ]] && break
    # a startup_failure is the workflow failing to LAUNCH, not red
    # tests (seen 2026-08-26, runner-side): one automatic rerun
    # before treating it as terminal
    if [[ "$V" == completed:startup_failure && "$RERAN" == 0 ]]; then
      RERAN=1
      gh run rerun "${R##*:}" 2>&1 | tail -1
      sleep 30
      continue
    fi
    if [[ "$V" == completed:* ]]; then
      [ "$("$HERE/no-runner.sh" "${R##*:}")" = no-runner ] || { echo "MAIN-RED: $V"; exit 1; }
      [ "$NO_RUNNER" -lt 4 ] || { echo "NO-RUNNER: GitHub had no machine for main, five times; nothing failed"; exit 3; }
      NO_RUNNER=$((NO_RUNNER+1))
      echo "no machine for main's run ${R##*:}; running it again, $NO_RUNNER of 4, in $((NO_RUNNER*5-5)) minutes"
      sleep $((NO_RUNNER*300-300))
      run_again "${R##*:}" || { echo "RERUN-REFUSED: ${R##*:}"; exit 1; }
      for look in 1 2 3 4 5 6 7 8 9 10; do
        sleep 15
        [ "$(gh run view "${R##*:}" --json status --jq .status 2>/dev/null)" = completed ] || break
      done
      i=0
      continue
    fi
    sleep 60
  done
  [[ "$V" == completed:success ]] || { echo "MAIN-TIMEOUT"; exit 1; }
  echo "main-green"
fi
git tag -a "$TAG" -m "nmox-studio ${TAG#v}" "$SHA"
eval "$PUSH $TAG" 2>&1 | /usr/bin/tail -1
echo "tagged $TAG"
# Wait for the release, reading the RUN and not just its assets — the
# decision itself lives in release-run-verdict.sh, where it can be run
# and proven; this loop only carries it out. A run that finishes red has
# its failed jobs re-run ONCE (which also revives the homebrew job that
# was skipped behind it), and a second failure stops by name instead of
# sitting out the whole timer, which is what v2.173.0 did. 150 looks a minute
# apart: Apple may take an hour for each of the two files (notarize.sh).
RERAN=0; RERUN_SEEN=0; NO_RUNNER=0
i=0
while [ $((i+=1)) -le 150 ]; do
  N=$(gh release view "$TAG" --json assets --jq '.assets | length' 2>/dev/null || echo 0)
  echo "assets: $N"
  RUN=$(gh run list --workflow release.yml --branch "$TAG" --limit 1 \
          --json databaseId,status,conclusion \
          --jq '.[0] | (.status)+":"+(.conclusion // "")+":"+(.databaseId|tostring)' 2>/dev/null)
  # the last re-run has registered the moment the run reads as running again
  [ -n "${RUN:-}" ] && [[ "$RUN" != completed:* ]] && RERUN_SEEN=1
  WHY=""
  [[ "${RUN:-}" == completed:* && "$RUN" != completed:success:* ]] && WHY=$("$HERE/no-runner.sh" "${RUN##*:}")
  case "$("$HERE/release-run-verdict.sh" "$N" "${RUN:-}" "$RERAN" "$RERUN_SEEN" "$WHY" "$NO_RUNNER")" in
    complete)
      echo "RELEASE-COMPLETE: 21 assets"
      # nudge the canonical tap's self-sync so brew users get the bump
      # now, not at the next half-hour cron (v2.39.6; failure harmless —
      # cron is the backstop)
      gh workflow run sync.yml -R NMOX/homebrew-nmox-studio 2>/dev/null || true
      exit 0;;
    rerun)
      C=${RUN#completed:}; C=${C%:*}
      echo "release run ${RUN##*:} finished $C; re-running its failed jobs once"
      gh run rerun "${RUN##*:}" --failed 2>&1 | /usr/bin/tail -1
      RERAN=1; RERUN_SEEN=0; i=0;;
    again)
      NO_RUNNER=$((NO_RUNNER+1))
      echo "no machine for release run ${RUN##*:}; running it again, $NO_RUNNER of 4, in $((NO_RUNNER*5-5)) minutes"
      sleep $((NO_RUNNER*300-300))
      gh run rerun "${RUN##*:}" --failed 2>&1 | /usr/bin/tail -1
      RERUN_SEEN=0; i=0;;
    no-runner)
      echo "NO-RUNNER: GitHub had no machine for release run ${RUN##*:}, five times; nothing failed ($N assets)"; exit 3;;
    fail)
      echo "RELEASE-RUN-FAILED: ${RUN##*:} failed again after one re-run ($N assets)"; exit 1;;
  esac
  sleep 60
done
echo "ASSETS-TIMEOUT"; exit 1
