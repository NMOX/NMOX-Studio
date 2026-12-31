#!/bin/bash
# Has a green pull request built this very tree on a Mac already? (3.24.14)
# One word on stdout, yes or no; reads GitHub, changes nothing.
#
#   scripts/already-built-on-a-mac.sh <owner/repo> <commit of main>
#
# A squash of an up-to-date pull request into main is the same tree under a
# new commit, and main built it on a Mac again. GitHub's Macs are short: 113
# of 290 jobs got none in three weeks, and four releases' commits were never
# green on main for no other reason. Linux and Windows are not short and go
# on building every push.
#
# Every doubt is a no: a commit with no pull request, a tree that differs by
# anything, a check that is missing or not green, an answer that did not come.
set -uo pipefail
REPO=${1:?usage: already-built-on-a-mac.sh <owner/repo> <commit>}
SHA=${2:?usage: already-built-on-a-mac.sh <owner/repo> <commit>}
no() { echo "$1" >&2; echo no; exit 0; }

HEAD=$(gh api "repos/$REPO/commits/$SHA/pulls" \
    --jq "[.[] | select(.merge_commit_sha == \"$SHA\" and .base.ref == \"main\") | .head.sha][0] // empty") || no "the pull request could not be read"
[ -n "$HEAD" ] || no "no pull request made $SHA"
HERE=$(gh api "repos/$REPO/git/commits/$SHA" --jq .tree.sha) || no "the tree of $SHA could not be read"
THERE=$(gh api "repos/$REPO/git/commits/$HEAD" --jq .tree.sha) || no "the tree of $HEAD could not be read"
[ -n "$HERE" ] && [ "$HERE" = "$THERE" ] || no "main has another tree than the pull request's $HEAD"
GREEN=$(gh api "repos/$REPO/commits/$HEAD/check-runs?check_name=build%20(macos-latest)&filter=latest" \
    --jq '[.check_runs[] | select(.app.slug == "github-actions") | .conclusion] | if length > 0 and all(. == "success") then "green" else "not green" end') \
    || no "the Mac's check could not be read"
[ "$GREEN" = green ] || no "the pull request's own Mac build is $GREEN"
echo "the pull request's $HEAD is the same tree, and green on a Mac" >&2
echo yes
