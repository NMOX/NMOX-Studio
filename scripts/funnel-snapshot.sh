#!/bin/bash
# funnel-snapshot.sh — one line of JSON saying how far people got today.
#
#   scripts/funnel-snapshot.sh                 # prints the line
#   scripts/funnel-snapshot.sh --into <file>   # keeps it: one line per day
#   NMOX_FUNNEL_REPO=owner/name scripts/funnel-snapshot.sh
#
# With --into the line joins a file of such lines, oldest first, and a
# second run on the same day REPLACES that day's line (a rerun must not
# make one day look like two). scripts/funnel-report.sh reads the file.
#
# Why this exists (3.14.0). The product sends nothing home, on purpose, so
# the only numbers there will ever be are the ones GitHub already counts:
# who looked at the repository, who took an installer, and how often a
# running copy asked the update center whether there is a newer one. GitHub
# keeps the first of those for FOURTEEN DAYS and then forgets it. Until
# 3.14.0 nobody wrote any of it down, so every reading of "how is the
# product doing" was a reading of the last fortnight (measured 2026-12-23:
# 5 visitors, and no way to say whether October's 50 had been a trend).
# The first time the product is shown to people is the one fortnight worth
# keeping, and it would have been gone by the middle of the next month.
#
# What a line holds:
#   day        the UTC date the line was taken
#   repo       stars, forks, watchers, open issues (public)
#   downloads  per kind of file, summed over EVERY release, so the number
#              only grows and a day's downloads are today minus yesterday
#   latest     the newest release's tag and its own counts
#   at         the minute it was taken: what our own machines took is counted
#              from the line before this one up to here
#   everyfile  per kind, the one fetch every file of every release gets from
#              a machine that takes them all (see below), summed the same way
#   own        per kind, what our own workflows took since the line before,
#              counted from their runs; null when that cannot be known, and
#              own_refused says why
#   traffic    views, clones, referrers and paths for the last fourteen
#              days, or null when the token may not read them
#
# What the numbers are NOT. `updates_xml` counts fetches of the update
# catalog, which a running copy makes when it checks for updates: it is the
# nearest thing to "copies in use" and it is not that (one copy checks more
# than once, a person can turn the check off). `update` is nearer: fetches of
# one module file, which is what a copy that updates itself takes.
#
# WHOSE THEY ARE. A count says "taken" and not "by a person", and measured on
# 2026-12-31 nearly none of ours were. Two kinds of machine stand in them:
#  - our own workflows. Installed boot takes one of each installer for each
#    release, the update gauntlet installs the release before it and updates
#    it. They are counted step by step from the runs, not assumed, because a
#    lane without a Mac takes no disk image and a repeated run takes two.
#  - somebody who takes EVERY file of every release once, back to 1.8.3, the
#    checksums and the list of parts included. Nobody arrives through those,
#    so their count is the witness for how often a release was taken whole.
# funnel-report.sh subtracts both. What it cannot see is a maintainer's own
# machine: scripts/post-ship.sh reinstalls the cask, one disk image a release.
#
# Traffic needs a token that may read repository administration. The
# workflow's own token may not, so `traffic` is null there unless the owner
# stores one as FUNNEL_TOKEN; storing it is the owner's decision, because
# the line is committed to a branch anyone can read. A refusal is written
# into the line (`traffic_refused`), never swallowed.
set -euo pipefail

REPO=${NMOX_FUNNEL_REPO:-NMOX/NMOX-Studio}
INTO=""
case "${1:-}" in
    "") ;;
    --into)
        INTO=${2:-}
        [ -n "$INTO" ] || { echo "funnel-snapshot: --into needs a file" >&2; exit 2; } ;;
    *) echo "usage: funnel-snapshot.sh [--into <file>]" >&2; exit 2 ;;
esac
command -v gh >/dev/null 2>&1 || { echo "funnel-snapshot: gh is not on the PATH" >&2; exit 2; }
command -v jq >/dev/null 2>&1 || { echo "funnel-snapshot: jq is not on the PATH" >&2; exit 2; }

day=$(date -u +%Y-%m-%d)
at=$(date -u +%Y-%m-%dT%H:%M:%SZ)

# The public half. A failure here is a failure of the snapshot: a line
# with no downloads in it would read as a day nobody came.
repo=$(gh api "repos/$REPO" --jq '{stars: .stargazers_count, forks: .forks_count, watchers: .subscribers_count, open_issues: .open_issues_count}') \
    || { echo "funnel-snapshot: could not read repos/$REPO" >&2; exit 1; }

releases=$(gh api --paginate "repos/$REPO/releases?per_page=100" \
        --jq '.[] | {tag: .tag_name, draft: .draft, published: .published_at, assets: [.assets[] | {name: .name, n: .download_count}]}' \
    | jq -s '.') \
    || { echo "funnel-snapshot: could not read the releases of $REPO" >&2; exit 1; }

# One kind per file a person (or a running copy) takes. Of the module NBMs
# one stands for all: an update takes each of them once. The SBOM and the
# checksums are nobody arriving; they are the witness for `everyfile`.
KINDS='
def kind:
  if   test("-macos\\.dmg$")           then "macos_dmg"
  elif test("-windows-setup\\.exe$")   then "windows_exe"
  elif test("_amd64\\.deb$")           then "linux_deb"
  elif test("-linux\\.tar\\.gz$")      then "linux_tar"
  elif test("-portable\\.zip$")        then "portable_zip"
  elif . == "updates.xml" or . == "updates.xml.gz" then "updates_xml"
  elif test("^NMOX-Studio-core-.*\\.nbm$") then "update"
  else null end;
def counts: [.[] | {k: (.name | kind), n: .n} | select(.k != null)]
  | group_by(.k) | map({key: .[0].k, value: (map(.n) | add)}) | from_entries;
def whole: [.[] | select(.name | test("-sbom\\.json$|^SHA256SUMS")) | .n] | min // 0;
'
downloads=$(printf '%s' "$releases" | jq -c "$KINDS"'[.[] | select(.draft | not) | .assets[]] | counts')
latest=$(printf '%s' "$releases" | jq -c "$KINDS"'[.[] | select(.draft | not)][0] | {tag: .tag, downloads: (.assets | counts)}')
everyfile=$(printf '%s' "$releases" | jq -c "$KINDS"'[.[] | select(.draft | not) | .assets
    | whole as $w | .[] | {name: .name, n: ([.n, $w] | min)}] | counts')
count=$(printf '%s' "$releases" | jq '[.[] | select(.draft | not)] | length')

# What our own workflows took since the line before this one. The step is
# what is counted, by its name and when it ended (FunnelGateTest holds the
# names to the workflows). A dry run's installers come from the run and not
# from a release, and it says so in a step of its own. A repeated run lists
# the jobs it did not repeat again, with the times they had: `unique` counts
# each once (54 installers were counted where 43 had been taken).
OWN='
def took($job; $dry):
  if   . == "Download the installer (Windows)" then "windows_exe"
  elif . == "Download the package (Linux)"     then (if $dry then empty else "linux_deb" end)
  elif . == "Download the disk image (macOS)"  then (if $dry then empty else "macos_dmg" end)
  elif . == "Run the gauntlet under xvfb"      then ("portable_zip", "update")
  elif . == "Install the older release with its own installer" then
    (if ($job | test("windows")) then "windows_exe" elif ($job | test("macos")) then "macos_dmg" else "linux_deb" end)
  elif . == "It updates itself (Linux)" or . == "It updates itself (Windows, macOS)" then "update"
  else empty end;
([.[].steps[]? | select(.name == "A dry run builds no Windows installer" and .conclusion == "success")] | length > 0) as $dry
| [.[] | .name as $job | .steps[]? | select(.conclusion == "success" and .completed_at > $since and .completed_at <= $until)
    | {job: $job, step: .name, ended: .completed_at}]
| unique | .[] | .job as $job | .step | took($job; $dry)
'
own=null
own_refused=""
since=""
if [ -n "$INTO" ] && [ -s "$INTO" ]; then
    since=$(jq -rs --arg day "$day" '[.[] | select(.day != $day)] | last | .at // ""' "$INTO" 2>/dev/null) || since=""
fi
if [ -z "$since" ]; then
    own_refused="there is no line before this one that says when it was taken"
else
    # a run may start before the last line and end after it
    from=$(jq -rn --arg since "$since" '$since | fromdate - 86400 | todate')
    took=""
    for workflow in installed-boot.yml update-gauntlet.yml; do
        runs=$(gh api --paginate "repos/$REPO/actions/workflows/$workflow/runs?per_page=100&created=%3E%3D$from" --jq '.workflow_runs[].id') \
            || { own_refused="the runs of $workflow could not be read"; break; }
        for run in $runs; do
            jobs=$(gh api --paginate "repos/$REPO/actions/runs/$run/jobs?filter=all&per_page=100" --jq '.jobs[]') \
                || { own_refused="the jobs of run $run could not be read"; break 2; }
            took="$took$(printf '%s' "$jobs" | jq -rs --arg since "$since" --arg until "$at" "$OWN")"$'\n'
        done
    done
    if [ -z "$own_refused" ]; then
        own=$(printf '%s' "$took" | jq -cRn '[inputs | select(length > 0)] | group_by(.) | map({key: .[0], value: length}) | from_entries')
    fi
fi
published=$(printf '%s' "$releases" | jq --arg since "$since" --arg until "$at" \
    '[.[] | select((.draft | not) and .published != null and .published > $since and .published <= $until)] | length')

# The half only an administrator's token may read. One refused call
# refuses the lot: half a traffic record would read as a quiet day.
traffic=null
refused=""
if views=$(gh api "repos/$REPO/traffic/views" 2>/dev/null) \
        && clones=$(gh api "repos/$REPO/traffic/clones" 2>/dev/null) \
        && referrers=$(gh api "repos/$REPO/traffic/popular/referrers" 2>/dev/null) \
        && paths=$(gh api "repos/$REPO/traffic/popular/paths" 2>/dev/null); then
    traffic=$(jq -cn --argjson v "$views" --argjson c "$clones" --argjson r "$referrers" --argjson p "$paths" '{
        views:  {count: $v.count, uniques: $v.uniques, days: [$v.views[]  | {day: .timestamp[0:10], count, uniques}]},
        clones: {count: $c.count, uniques: $c.uniques, days: [$c.clones[] | {day: .timestamp[0:10], count, uniques}]},
        referrers: [$r[] | {referrer, count, uniques}],
        paths:     [$p[] | {path, count, uniques}]}')
else
    refused="this token may not read repository traffic"
fi

line=$(jq -cn --arg day "$day" --arg at "$at" --argjson everyfile "$everyfile" --argjson own "$own" \
        --arg own_refused "$own_refused" --argjson published "$published" --arg repo_name "$REPO" --argjson repo "$repo" --argjson releases "$count" \
        --argjson downloads "$downloads" --argjson latest "$latest" --argjson traffic "$traffic" \
        --arg refused "$refused" '
    {day: $day, at: $at, repository: $repo_name, repo: $repo, releases: $releases,
     downloads: $downloads, latest: $latest, everyfile: $everyfile, own: $own, traffic: $traffic}
    + (if $own == null then {own_refused: $own_refused} else {published: $published} end)
    + (if $refused == "" then {} else {traffic_refused: $refused} end)')

if [ -z "$INTO" ]; then
    printf '%s\n' "$line"
    exit 0
fi

# Written beside the file and moved over it, so a run that dies halfway
# leaves yesterday's file and not half of today's.
next="$INTO.next"
if [ -s "$INTO" ]; then
    jq -c --arg day "$day" 'select(.day != $day)' "$INTO" > "$next" \
        || { rm -f "$next"; echo "funnel-snapshot: $INTO is not a file of funnel lines; left as it was" >&2; exit 1; }
else
    : > "$next"
fi
printf '%s\n' "$line" >> "$next"
mv -f "$next" "$INTO"
echo "funnel-snapshot: $day kept in $INTO ($(wc -l < "$INTO" | tr -d ' ') lines)"
