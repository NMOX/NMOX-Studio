#!/bin/bash
# measure-footprint.sh — what the app takes from a machine: time to the first
# window, memory at rest, size on disk, number of jars. One line of JSON.
#
#   scripts/measure-footprint.sh <app dir> <version> [installed dir]
#
# <app dir> holds bin/ and platform/. [installed dir] is what the installer
# left in all (the .app on a Mac); without it the app dir is measured.
#
# This is the one home of these numbers. The Installed boot workflow runs it
# on the installed release on three systems and keeps the line on the metrics
# branch (footprint.jsonl); docs/faq.md and CLAUDE.md quote that file, and
# scripts/footprint.sh report prints it.
#
# What each number is:
#   window_s   from the moment the launcher is started to the platform's own
#              "Window system shown" on the console. Three starts, each in a
#              fresh profile; all three are kept. Not from messages.log: the
#              platform writes that file in batches, up to 5 seconds late.
#   window_ms  the same moment by the platform's clock, which begins when its
#              Java code does: the difference is the launcher and the JVM.
#   rest_mb    resident memory 20 seconds after the window, on the Welcome
#              tab, once for each start.
#   size_mb    what the installed files take, in 1024 x 1024 bytes.
#   jars       every jar but the translations (locale/).
set -euo pipefail

APP=${1:?usage: measure-footprint.sh <app dir> <version> [installed dir]}
VERSION=${2:?usage: measure-footprint.sh <app dir> <version> [installed dir]}
WHOLE=${3:-$APP}
STARTS=${FOOTPRINT_STARTS:-3}
REST=${FOOTPRINT_REST:-20}
LIMIT=${FOOTPRINT_LIMIT:-120}

native() { printf '%s' "$1"; }
LAUNCHER="$APP/bin/nmoxstudio"
SYSTEM=$(uname -s)
case "$SYSTEM" in
    MINGW*|MSYS*|CYGWIN*) SYSTEM=Windows; LAUNCHER="$APP/bin/nmoxstudio64.exe"; native() { cygpath -m "$1"; } ;;
    Darwin) SYSTEM=macOS ;;
esac
[ -f "$LAUNCHER" ] || { echo "measure-footprint: no launcher at $LAUNCHER" >&2; exit 2; }

WORK=$(mktemp -d "${TMPDIR:-/tmp}/nmox-footprint.XXXXXX")
# the Java process of this start: the one that was handed this start's own user directory
java_pid() {
    if [ "$SYSTEM" = Windows ]; then
        powershell -NoProfile -Command "Get-CimInstance Win32_Process | Where-Object { \$_.CommandLine -like '*$MARK*' -and \$_.Name -ne 'powershell.exe' } | Sort-Object WorkingSetSize -Descending | Select-Object -First 1 -ExpandProperty ProcessId" | tr -d '\r'
    else
        ps axo pid=,rss=,command= | grep -F -- "$MARK" | grep -v grep | sort -k2 -rn | awk 'NR==1 {print $1}'
    fi
}
memory_mb() {
    if [ "$SYSTEM" = Windows ]; then
        powershell -NoProfile -Command "[int]((Get-Process -Id $1).WorkingSet64 / 1MB)" | tr -d '\r'
    else
        ps -o rss= -p "$1" | awk '{printf "%d", $1 / 1024}'
    fi
}
stop() {
    local pid
    pid=$(java_pid || true)
    [ -n "$pid" ] || return 0
    if [ "$SYSTEM" = Windows ]; then taskkill //F //PID "$pid" >/dev/null 2>&1 || true
    else kill "$pid" 2>/dev/null || true; fi
    for _ in $(seq 1 50); do [ -n "$(java_pid || true)" ] || return 0; sleep 0.2; done
    if [ "$SYSTEM" != Windows ]; then kill -9 "$pid" 2>/dev/null || true; fi
}
MARK=nothing-yet
trap 'stop; rm -rf "$WORK"' EXIT
now() { perl -MTime::HiRes=time -e 'printf "%.2f", time'; }

set --
if [ -n "${JAVA_HOME:-}" ]; then set -- --jdkhome "$(native "$JAVA_HOME")"; fi
SECONDS_TO_WINDOW= PLATFORM= RESTING=
for n in $(seq 1 "$STARTS"); do
    MARK="footprint-$$-$n"
    LOG="$WORK/$MARK/var/log/messages.log"
    # a file for each start: in a shared one the last start's window is still there to be found
    OUT="$WORK/$MARK.out"
    began=$(now)
    "$LAUNCHER" --userdir "$(native "$WORK/$MARK")" --cachedir "$(native "$WORK/$MARK-cache")" "$@" --nosplash \
        -J-Dorg.netbeans.log.startup=print -J-Dnetbeans.logger.console=true -J-Dplugin.manager.check.updates=false > "$OUT" 2>&1 &
    until grep -q 'Window system shown' "$OUT" 2>/dev/null; do
        if [ "$(now | cut -d. -f1)" -gt $(( ${began%.*} + LIMIT )) ]; then
            echo "measure-footprint: no window after ${LIMIT} s, start $n" >&2
            for f in "$LOG" "$OUT"; do echo "--- ${f##*/}" >&2; tail -n 20 "$f" >&2 || true; done
            exit 1
        fi
        sleep 0.05
    done
    took=$(perl -e 'printf "%.1f", $ARGV[1] - $ARGV[0]' "$began" "$(now)")
    clock=$(sed -n 's/^@\([0-9]*\) - Window system shown.*/\1/p' "$OUT" | head -1)
    [ -n "$clock" ] || { echo "measure-footprint: the platform's clock is not in its output" >&2; exit 1; }
    sleep "$REST"
    pid=$(java_pid || true)
    [ -n "$pid" ] || { echo "measure-footprint: the app was gone $REST s after its window, start $n" >&2; exit 1; }
    rest=$(memory_mb "$pid")
    [ "${rest:-0}" -gt 50 ] || { echo "measure-footprint: '$rest' MB is not the app's memory" >&2; exit 1; }
    stop
    echo "measure-footprint: start $n: window after $took s ($clock ms by the platform's clock), $rest MB at rest" >&2
    SECONDS_TO_WINDOW="$SECONDS_TO_WINDOW${SECONDS_TO_WINDOW:+,}$took"
    PLATFORM="$PLATFORM${PLATFORM:+,}$clock"
    RESTING="$RESTING${RESTING:+,}$rest"
done

SIZE=$(du -sk "$WHOLE" | awk '{printf "%d", $1 / 1024}')
JARS=$(find "$APP" -name '*.jar' -not -path '*/locale/*' -not -path '*/jre/*' | wc -l | tr -d ' ')
[ "$JARS" -gt 0 ] || { echo "measure-footprint: no jars under $APP" >&2; exit 1; }
printf '{"version":"%s","day":"%s","system":"%s","processor":"%s","window_s":[%s],"window_ms":[%s],"rest_mb":[%s],"size_mb":%s,"jars":%s}\n' \
    "$VERSION" "$(date -u +%Y-%m-%d)" "$SYSTEM" "$(uname -m)" "$SECONDS_TO_WINDOW" "$PLATFORM" "$RESTING" "$SIZE" "$JARS"
