#!/bin/bash
# Gives one file to Apple's notary service and waits for the verdict.
#
#   packaging/macos/notarize.sh <file> <notarytool's credentials…>
#
# Exit 0 only for `status: Accepted`. A refusal prints Apple's own log, which
# names the file: the verdict alone never says why.
#
# notarytool's exit code reports whether the round trip worked and NOT what
# Apple decided. MEASURED: v2.188.1 came back `status: Invalid` with exit 0,
# the run sailed into `stapler` and failed there two steps later with a
# CloudKit "Record not found". The verdict is read from `notarytool info`.
#
# A LOST CONNECTION IS NOT A REFUSAL (3.24.14). Until then handing in and
# waiting were one call, `submit --wait`: when the line broke after twenty
# minutes there was no verdict in the output, the release failed, and an hour
# of a Mac was spent again on a file Apple already had. Now it is handed in
# once, and the same submission is asked about until there is a verdict or the
# time is up. Only a file that never arrived is handed in again.
set -uo pipefail
FILE=${1:?usage: notarize.sh <file> <notarytool credentials…>}
shift
LIMIT=${NOTARIZE_LIMIT_SECONDS:-3600}

field() { awk -v name="$1:" '$1 == name { print $2; exit }'; }

echo "==> Notarizing $(basename "$FILE") (Apple's queue decides how long this takes)"
ID=""
for TRY in 1 2 3; do
    # exit 0 is "all of it arrived"; an id alone is not: it is given before the upload
    if OUT=$(xcrun notarytool submit "$FILE" "$@" --no-progress 2>&1); then
        ID=$(printf '%s\n' "$OUT" | field id)
    fi
    printf '%s\n' "$OUT"
    [ -n "$ID" ] && break
    echo "    not handed in ($TRY of 3)"
    [ "$TRY" = 3 ] || sleep 30
done
[ -n "$ID" ] || { echo "ERROR: $FILE could not be handed in to Apple; it was not judged"; exit 1; }

STATUS=""
while [ "$SECONDS" -lt "$LIMIT" ]; do
    xcrun notarytool wait "$ID" "$@" --no-progress --timeout "$((LIMIT - SECONDS))s" 2>&1 \
        || echo "    the wait for $ID ended early; asking about the same submission"
    STATUS=$(xcrun notarytool info "$ID" "$@" 2>&1 | field status)
    case "$STATUS" in
        Accepted) echo "==> Accepted by Apple after $((SECONDS / 60)) minutes: $ID"; exit 0;;
        Invalid|Rejected) break;;
    esac
    sleep 30
done
if [ "$STATUS" = Invalid ] || [ "$STATUS" = Rejected ]; then
    echo "ERROR: notarization was refused for $FILE (status: $STATUS)"
    echo "==> Apple's notary log for submission $ID"
    xcrun notarytool log "$ID" "$@" || echo "       (could not fetch the log for $ID)"
else
    echo "ERROR: no verdict from Apple on $FILE within $((LIMIT / 60)) minutes (submission $ID, last status: ${STATUS:-none})"
fi
exit 1
