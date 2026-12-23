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
#   traffic    views, clones, referrers and paths for the last fourteen
#              days, or null when the token may not read them
#
# What the numbers are NOT. `updates_xml` counts fetches of the update
# catalog, which a running copy makes when it checks for updates: it is the
# nearest thing to "copies in use" and it is not that (one copy checks more
# than once, a person can turn the check off). Every count includes this
# repository's own workflows: Installed boot takes one of each installer per
# release and the update gauntlet takes a catalog. Read differences between
# days, never a day alone.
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

# The public half. A failure here is a failure of the snapshot: a line
# with no downloads in it would read as a day nobody came.
repo=$(gh api "repos/$REPO" --jq '{stars: .stargazers_count, forks: .forks_count, watchers: .subscribers_count, open_issues: .open_issues_count}') \
    || { echo "funnel-snapshot: could not read repos/$REPO" >&2; exit 1; }

releases=$(gh api --paginate "repos/$REPO/releases?per_page=100" \
        --jq '.[] | {tag: .tag_name, draft: .draft, assets: [.assets[] | {name: .name, n: .download_count}]}' \
    | jq -s '.') \
    || { echo "funnel-snapshot: could not read the releases of $REPO" >&2; exit 1; }

# One kind per file a person (or a running copy) takes. The module NBMs,
# the SBOM and the checksums are left out: nobody arrives through them.
KINDS='
def kind:
  if   test("-macos\\.dmg$")           then "macos_dmg"
  elif test("-windows-setup\\.exe$")   then "windows_exe"
  elif test("_amd64\\.deb$")           then "linux_deb"
  elif test("-linux\\.tar\\.gz$")      then "linux_tar"
  elif test("-portable\\.zip$")        then "portable_zip"
  elif . == "updates.xml" or . == "updates.xml.gz" then "updates_xml"
  else null end;
def counts: [.[] | {k: (.name | kind), n: .n} | select(.k != null)]
  | group_by(.k) | map({key: .[0].k, value: (map(.n) | add)}) | from_entries;
'
downloads=$(printf '%s' "$releases" | jq -c "$KINDS"'[.[] | select(.draft | not) | .assets[]] | counts')
latest=$(printf '%s' "$releases" | jq -c "$KINDS"'[.[] | select(.draft | not)][0] | {tag: .tag, downloads: (.assets | counts)}')
count=$(printf '%s' "$releases" | jq '[.[] | select(.draft | not)] | length')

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

line=$(jq -cn --arg day "$day" --arg repo_name "$REPO" --argjson repo "$repo" --argjson releases "$count" \
        --argjson downloads "$downloads" --argjson latest "$latest" --argjson traffic "$traffic" \
        --arg refused "$refused" '
    {day: $day, repository: $repo_name, repo: $repo, releases: $releases,
     downloads: $downloads, latest: $latest, traffic: $traffic}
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
