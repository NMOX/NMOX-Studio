#!/bin/bash
# What the ship gate should do while it waits for a tag's release assets
# (v2.174.0). Pure: every input is an argument, the only output is one
# word, and no network or repo is touched — so the decision the gate acts
# on can be proven by running THIS, rather than by reading the gate.
#
# Why it exists: the asset count alone cannot tell a slow upload from a
# dead one. GitHub's own release step fails often enough to matter
# (v2.172.0 once, v2.173.0 four times: "Headers Timeout Error", "Error
# creating asset temp dir", "Error saving asset"), and v2.173.0's gate sat
# out its whole 90-minute timer on a run that had already finished failing
# — leaving a 16-asset draft and the homebrew job skipped behind it.
#
# Usage: release-run-verdict.sh <assets> <status:conclusion:id> <reran> <rerun-seen> [<why> <no-runner tries>]
# <rerun-seen> is about the LAST re-run, whatever it was for. <why> is
# no-runner.sh's word for the run and <no-runner tries> how many re-runs that
# word has had already (3.24.0).
# Echoes one of:
#   complete  the release is whole and its run says so; stop waiting, happily.
#             A run that is still going has the cask to write yet. (Until 3.24.14 the files outranked the run: one
#             that failed after it had published everything, before the cask
#             was written, read as a finished release. Ledger 162.)
#   rerun     the run finished red and has not been re-run yet
#   fail      it finished red AGAIN after its one re-run; stop waiting, by name
#   again     it had no machine and has had fewer than four re-runs for that;
#             these do not count as the one re-run a failure gets
#   no-runner it had no machine, five times; stop waiting, by that name
#   wait      anything else — still running, still uploading, or the re-run
#             has not been seen running yet (that last case is the rollup's
#             own grace one surface over: right after `gh run rerun` the run
#             still reads `completed` for a poll or two, and a stale read
#             must never abort a healthy release)
set -u
ASSETS=${1:?usage: release-run-verdict.sh <assets> <status:conclusion:id> <reran> <rerun-seen>}
RUN=${2-}
RERAN=${3:-0}
SEEN=${4:-0}
WHY=${5:-}
TRIES=${6:-0}

case "$RUN" in
  completed:success:*) [ "$ASSETS" = 21 ] && { echo complete; exit 0; };;
esac

case "$RUN" in
  completed:success:*) echo wait;;
  completed:*)
    if { [ "$RERAN" != 0 ] || [ "$TRIES" != 0 ]; } && [ "$SEEN" != 1 ]; then echo wait
    elif [ "$WHY" = no-runner ] && [ "$TRIES" -lt 4 ]; then echo again
    elif [ "$WHY" = no-runner ]; then echo no-runner
    elif [ "$RERAN" = 0 ]; then echo rerun
    else echo fail
    fi;;
  *) echo wait;;
esac
