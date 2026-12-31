#!/bin/bash
# funnel-report.sh — read the lines scripts/funnel-snapshot.sh kept.
#
#   scripts/funnel-report.sh              # the metrics branch's file
#   scripts/funnel-report.sh <file>       # a file of funnel lines
#
# Two tables, because the two halves of a line are counted differently.
# "Who looked" is GitHub's own count for each day, and the newest line that
# holds a day wins (GitHub goes on counting a day until it is over).
# "What was taken" is the difference between two lines, since a download
# count only ever grows: it is what happened BETWEEN the two snapshots, and
# with a line missing it is several days in one row, which the row says.
#
# "What is left" is the same difference less what machines took: our own
# workflows, counted from their runs, and the one fetch every file of every
# release gets. funnel-snapshot.sh says how both are counted. A row is a dash
# where either was not known, never a guess.
set -euo pipefail

command -v jq >/dev/null 2>&1 || { echo "funnel-report: jq is not on the PATH" >&2; exit 2; }

FILE=${1:-}
if [ -z "$FILE" ]; then
    FILE=$(mktemp)
    trap 'rm -f "$FILE"' EXIT
    git fetch -q origin metrics 2>/dev/null \
        || { echo "funnel-report: there is no metrics branch yet (the Funnel workflow makes it on its first run)" >&2; exit 1; }
    git show FETCH_HEAD:funnel.jsonl > "$FILE" \
        || { echo "funnel-report: the metrics branch has no funnel.jsonl" >&2; exit 1; }
fi
[ -s "$FILE" ] || { echo "funnel-report: $FILE is empty" >&2; exit 1; }

jq -rs '
def pad(n): tostring | (" " * (n - length)) + .;
def days_between(a; b): ((b + "T00:00:00Z" | fromdate) - (a + "T00:00:00Z" | fromdate)) / 86400 | floor;

(sort_by(.day)) as $lines
| ($lines | map(select(.traffic != null))) as $seen
| "Who looked (GitHub counts these; it keeps fourteen days)",
  (if ($seen | length) == 0 then
      "  no line holds traffic: the token that took them may not read it (FUNNEL_TOKEN)"
   else
      "  day          views  visitors  clones  cloners",
      ( [ $seen[] | . as $l
          | ($l.traffic.views.days[]  | {day, v: .count, u: .uniques}),
            ($l.traffic.clones.days[] | {day, c: .count, cu: .uniques}) ]
        | group_by(.day)
        | map(reduce .[] as $e ({}; . + $e))
        | .[]
        | "  \(.day)  \((.v // 0) | pad(6))  \((.u // 0) | pad(8))  \((.c // 0) | pad(6))  \((.cu // 0) | pad(7))" ),
      "",
      "Where they came from, newest line (\($seen[-1].day))",
      ( if ($seen[-1].traffic.referrers | length) == 0 then "  no referrer recorded"
        else ($seen[-1].traffic.referrers[] | "  \(.uniques | pad(5)) visitors  \(.referrer)") end ),
      "",
      "What they read, newest line",
      ( if ($seen[-1].traffic.paths | length) == 0 then "  no page recorded"
        else ($seen[-1].traffic.paths[] | "  \(.uniques | pad(5)) visitors  \(.path)") end )
   end),
  "",
  "What was taken between lines (own workflows included)",
  "  day         days  stars   dmg   exe   deb   tar   zip  catalog",
  ( range(0; $lines | length) as $i
    | $lines[$i] as $l
    | (if $i == 0 then null else $lines[$i - 1] end) as $p
    | def d(k): if $p == null then "-" else (($l.downloads[k] // 0) - ($p.downloads[k] // 0)) end;
      "  \($l.day)  \((if $p == null then "-" else days_between($p.day; $l.day) end) | pad(4))  \($l.repo.stars | pad(5))  \(d("macos_dmg") | pad(4))  \(d("windows_exe") | pad(4))  \(d("linux_deb") | pad(4))  \(d("linux_tar") | pad(4))  \(d("portable_zip") | pad(4))  \(d("updates_xml") | pad(7))" ),
  "",
  "What is left without the machines (our workflows, and the one that takes every file once)",
  "  day         days  releases   dmg   exe   deb   tar   zip  updates",
  ( range(1; $lines | length) as $i
    | $lines[$i] as $l | $lines[$i - 1] as $p
    | ($l.own != null and $l.everyfile != null and $p.everyfile != null) as $known
    | def left(k): if $known | not then "-" else
          (($l.downloads[k] // 0) - ($p.downloads[k] // 0))
          - (($l.everyfile[k] // 0) - ($p.everyfile[k] // 0)) - ($l.own[k] // 0) end;
      "  \($l.day)  \(days_between($p.day; $l.day) | pad(4))  \((if $known then $l.published // 0 else "-" end) | pad(8))  \(left("macos_dmg") | pad(4))  \(left("windows_exe") | pad(4))  \(left("linux_deb") | pad(4))  \(left("linux_tar") | pad(4))  \(left("portable_zip") | pad(4))  \(left("update") | pad(7))" ),
  ($lines[-1] | select(.own == null and .own_refused != null) | "  the newest line: \(.own_refused)"),
  "",
  "One dmg for each release is still the maintainer: post-ship.sh reinstalls the cask.",
  "updates = copies that took a newer release from inside the app.",
  "catalog = fetches of the update catalog: copies asking whether there is a newer release.",
  "It is the nearest thing to copies in use, and it is not that."
' "$FILE"
