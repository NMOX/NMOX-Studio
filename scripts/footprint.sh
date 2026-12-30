#!/bin/bash
# footprint.sh — keep and read the lines scripts/measure-footprint.sh took.
#
#   scripts/footprint.sh keep <file> <line file>...   # put lines into the file
#   scripts/footprint.sh report [file]                # the metrics branch's file by default
#
# One line is one release on one system. Measured again, the new line takes
# the old one's place, so a rerun never counts twice. A file that is not a
# file of such lines is left as it was.
set -euo pipefail
command -v jq >/dev/null 2>&1 || { echo "footprint: jq is not on the PATH" >&2; exit 2; }

WHOLE='(.version | type == "string") and (.day | type == "string") and (.system | type == "string")
    and ([.window_s, .window_ms, .rest_mb][] | type == "array" and length > 0 and all(type == "number" and . > 0))
    and ([.size_mb, .jars][] | type == "number" and . > 0)'

case "${1:-}" in
keep)
    FILE=${2:?usage: footprint.sh keep <file> <line file>...}
    shift 2
    [ $# -gt 0 ] || { echo "footprint: no line to keep" >&2; exit 2; }
    [ -e "$FILE" ] || : > "$FILE"
    for f in "$FILE" "$@"; do
        [ "$f" = "$FILE" ] && [ ! -s "$f" ] && continue
        # an empty file is a machine that measured nothing, not a line
        jq -es "length > 0 and all($WHOLE)" "$f" >/dev/null 2>&1 \
            || { echo "footprint: $f is not a file of footprint lines; nothing was changed" >&2; exit 1; }
    done
    NEW=$(mktemp "$FILE.XXXXXX")
    trap 'rm -f "$NEW"' EXIT
    jq -cs 'reduce .[] as $l ([]; map(select([.version, .system, .processor] != [$l.version, $l.system, $l.processor])) + [$l]) | .[]' \
        "$FILE" "$@" > "$NEW"
    mv "$NEW" "$FILE"
    ;;
report)
    FILE=${2:-}
    if [ -z "$FILE" ]; then
        FILE=$(mktemp)
        trap 'rm -f "$FILE"' EXIT
        git fetch -q origin metrics && git show FETCH_HEAD:footprint.jsonl > "$FILE" \
            || { echo "footprint: the metrics branch has no footprint.jsonl yet (the Installed boot workflow writes it after a release)" >&2; exit 1; }
    fi
    [ -s "$FILE" ] || { echo "footprint: $FILE is empty" >&2; exit 1; }
    jq -rs 'def pad(n): tostring | . + (" " * ([n - length, 0] | max));
        def all_of: map(tostring) | join(" ");
        "release   day         system   window, seconds   by its own clock, ms   at rest, MB   on disk, MB   jars",
        (.[] | "\(.version | pad(9)) \(.day)  \(.system | pad(8)) \(.window_s | all_of | pad(17)) \(.window_ms | all_of | pad(22)) \(.rest_mb | all_of | pad(13)) \(.size_mb | pad(13)) \(.jars)")' "$FILE"
    ;;
*)
    echo "usage: footprint.sh keep <file> <line file>... | report [file]" >&2; exit 2 ;;
esac
