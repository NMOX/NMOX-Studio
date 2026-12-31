#!/bin/sh
# Boot smoke test: start the ASSEMBLED application once, headless, from a
# throwaway userdir, and fail if the module system reported any module
# that could not be installed/enabled.
#
# Why this exists: CI builds and packages the app but never booted it, so
# a broken module graph (the commons_codec duplicate-bundle collision that
# rode several releases) stayed green all the way to a tag. This is the
# cheapest check that exercises the real cluster the user runs.
#
# Design notes, each paid for in a past escape:
#   * Runs against application/target/nmoxstudio (the real launcher +
#     cluster), never a maven test harness.
#   * Fresh userdir AND cachedir every run, removed on exit. A stale
#     disable-flag from a prior "Disable Modules and Continue" hides a
#     broken module and fakes a clean boot — never reuse either.
#   * -Dnetbeans.close=true makes the platform quit as soon as the window
#     system is up, so a healthy boot exits on its own in a few seconds.
#   * A broken module graph does NOT exit cleanly: headless, the platform
#     blocks on the "Disable Modules and Continue" dialog nobody can click.
#     So we poll the module log for the failure phrase and fail the moment
#     it appears, and a watchdog kills a boot that hangs for any other
#     reason. Detection reads the authoritative module-system output, not
#     the screen.
#
# Usage: scripts/boot-smoke-test.sh [path-to-nmoxstudio-app-dir]
# Exit:  0 healthy boot, non-zero otherwise (with the offending log lines).
set -eu

APP_DIR="${1:-application/target/nmoxstudio}"
# Windows (3.5, ledger 37): the same test under Git Bash, driving the .exe
# launcher the installer ships. The JVM is handed Windows paths — Git Bash
# would otherwise pass /d/a/... and the launcher would look for a drive "d".
case "$(uname -s)" in
    MINGW*|MSYS*|CYGWIN*)
        LAUNCHER="$APP_DIR/bin/nmoxstudio64.exe"
        native() { cygpath -m "$1"; }
        # the native launcher's own record of the Java it chose and how it
        # started it (--trace, read from apache/netbeans' launcher source):
        # a 3.8.0 installed boot once ran an older Java than the bundled one
        # and sat on its "Cannot run on older versions" dialog, and nothing
        # the run printed could say which Java that was
        TRACE_LAUNCHER=yes
        ;;
    *)
        LAUNCHER="$APP_DIR/bin/nmoxstudio"
        native() { printf '%s' "$1"; }
        ;;
esac
BOOT_TIMEOUT="${BOOT_TIMEOUT:-180}"

# Authoritative failure signals from the NetBeans module system. These are
# the exact message templates org.netbeans.core.startup emits (verified
# against its Bundle.properties), not guesses:
#   MSG_failed_install_new            "could not install some modules:"
#   MSG_failed_install_new_unexpected "could not install module {0}"
#   TEXT_missing_jar_file             "the module {0} could not be found, ignoring"
#   MSG_problem_*_not_found           "was needed and not found" / "could be found"
#   MSG_start_disable_modules         "Turning off modules"  <-- the key one:
#       a HEALTHY boot only ever turns modules ON. The platform turns them
#       OFF only when it is disabling something that failed, so this single
#       phrase catches the whole "a module broke" class regardless of the
#       specific InvalidException wording (ClassNotFound, version mismatch,
#       the commons_codec Netigso "state remains INSTALLED", ...).
# Plus the Netigso/OSGi wording for a module stuck at start.
# Matched case-insensitively and anchored to whole phrases so module
# *names* that merely contain "error" (editor.errorstripe, errorprone) or
# "install" do not trip it.
FAILURE_RE='could not install|could not be found, ignoring|Turning off modules|state remains INSTALLED|the following modules could not be|cannot be installed|was needed and not found|could not be installed due to'

if [ ! -x "$LAUNCHER" ] && [ ! -f "$LAUNCHER" ]; then
    echo "boot-smoke: launcher not found at $LAUNCHER — build the app first" >&2
    echo "  (mvn -B -DskipTests package)" >&2
    exit 2
fi

WORK="$(mktemp -d "${TMPDIR:-/tmp}/nmox-boot.XXXXXX")"
USERDIR="$WORK/userdir"
CACHEDIR="$WORK/cachedir"
LOG="$USERDIR/var/log/messages.log"
cleanup() { rm -rf "$WORK"; }
trap cleanup EXIT INT TERM

# Prefer JAVA_HOME so the check does not lean on the launcher's own JDK
# fallback (the very logic the launcher fix hardened).
# (As positional parameters, so a runtime under "NMOX Studio.app" or
# "Program Files" stays one argument: as a plain string it was split at the
# space and the launcher answered "Cannot find java".)
set --
if [ -n "${JAVA_HOME:-}" ] && [ -x "$JAVA_HOME/bin/java" ]; then
    set -- --jdkhome "$(native "$JAVA_HOME")"
fi
TRACE="$WORK/launcher-trace.log"
if [ "${TRACE_LAUNCHER:-no}" = yes ]; then
    set -- "$@" --trace "$(native "$TRACE")"
fi

# BOOT_SMOKE_COMPUTER="ar SA" starts it as on a computer set to that language
# and country. Java writes numbers in that country's digits where nobody asked
# for a language, and NetBeans 32 could not start its bundles there
# (apache/netbeans#9850). The log must then say that this is where it ran.
COMPUTER="${BOOT_SMOKE_COMPUTER:-}"
if [ -n "$COMPUTER" ]; then
    set -- "$@" "-J-Duser.language=${COMPUTER% *}" "-J-Duser.country=${COMPUTER#* }"
fi

echo "boot-smoke: booting $LAUNCHER${COMPUTER:+ as on a computer in $COMPUTER}"
echo "boot-smoke: userdir  $USERDIR (fresh, removed on exit)"

BOOT_START=$(date +%s)

"$LAUNCHER" \
    --userdir "$(native "$USERDIR")" \
    --cachedir "$(native "$CACHEDIR")" \
    "$@" \
    --nosplash \
    -J-Dnetbeans.close=true \
    > "$WORK/stdout.log" 2>&1 &
APP_PID=$!

fail_with_log() {
    echo "boot-smoke: FAIL — $1" >&2
    if [ -f "$LOG" ]; then
        echo "----- module-system failures -----" >&2
        grep -niE -A4 "$FAILURE_RE" "$LOG" | head -60 >&2 || true
        echo "----- tail of messages.log -----" >&2
        tail -25 "$LOG" >&2
    else
        echo "----- launcher stdout/stderr (no messages.log) -----" >&2
        cat "$WORK/stdout.log" >&2
    fi
    if [ -f "$TRACE" ]; then
        echo "----- launcher trace: the Java it chose and how it started it -----" >&2
        grep -iE 'jdkhome|java|jvm|dll|separate|command line|current dir|registry|key' "$TRACE" | head -80 >&2 || true
    fi
    kill -TERM "$APP_PID" 2>/dev/null || true
    sleep 3
    kill -KILL "$APP_PID" 2>/dev/null || true
    exit 1
}

# Wait for one of: the failure phrase appears in the log (broken graph,
# which hangs headless), the process exits (healthy or crashed), or the
# watchdog timeout.
waited=0
while kill -0 "$APP_PID" 2>/dev/null; do
    if [ -f "$LOG" ] && grep -qiE "$FAILURE_RE" "$LOG"; then
        fail_with_log "the module system reported install/enable failures"
    fi
    if [ "$waited" -ge "$BOOT_TIMEOUT" ]; then
        fail_with_log "boot did not finish within ${BOOT_TIMEOUT}s (hung?)"
    fi
    sleep 2
    waited=$((waited + 2))
done
wait "$APP_PID" 2>/dev/null && APP_EXIT=0 || APP_EXIT=$?

# Process exited on its own — re-check the log (the phrase may have landed
# in the final flush) and confirm a clean, complete boot.
[ -f "$LOG" ] || fail_with_log "no messages.log written; app did not boot far enough"
grep -qiE "$FAILURE_RE" "$LOG" && fail_with_log "the module system reported install/enable failures"
grep -q "Turning on modules" "$LOG" || fail_with_log "module system never started (no 'Turning on modules')"
# NO TELEMETRY IS A PROMISE (3.14.0). The NetBeans Platform ships a module
# that gathers usage statistics and offers to report exceptions (uihandler).
# Its jar is in the cluster, nothing of ours depends on it, and so it stays
# off. docs/faq.md says nothing reports usage, and this is where that is
# held: the list of modules this boot turned on must not contain it.
if grep -qE '^[[:space:]]+org\.netbeans\.(modules|lib)\.uihandler ' "$LOG"; then
    fail_with_log "the platform's usage-statistics module (uihandler) was turned on; the product promises no telemetry"
fi
if [ -n "$COMPUTER" ] && ! grep -q "System Locale; Encoding = ${COMPUTER% *}_${COMPUTER#* } " "$LOG"; then
    fail_with_log "it did not run as on a computer in $COMPUTER, so this start proves nothing about one"
fi
[ "$APP_EXIT" -eq 0 ] || fail_with_log "launcher exited $APP_EXIT (expected a clean shutdown)"

BOOT_SECONDS=$(( $(date +%s) - BOOT_START ))
# Which runtime the app ran on, in the platform's own words. An installed
# app must run on the runtime its installer put beside it, and a check that
# quietly used the runner's JDK would prove nothing about that: so when
# BOOT_SMOKE_EXPECT_RUNTIME names a directory, a boot on any other fails.
# BOOT_SMOKE_KEEP_LOG=<file> keeps messages.log before the userdir goes.
JAVA_HOME_LINE="$(grep -m1 'Java Home' "$LOG" | sed 's/^ *//' || true)"
echo "boot-smoke: ${JAVA_HOME_LINE:-no Java Home line in the log}"
echo "boot-smoke: $(grep -m1 'Java; VM; Vendor' "$LOG" | sed 's/^ *//' || true)"
if [ -n "${BOOT_SMOKE_KEEP_LOG:-}" ]; then
    cp "$LOG" "$BOOT_SMOKE_KEEP_LOG" 2>/dev/null || true
fi
if [ -n "${BOOT_SMOKE_EXPECT_RUNTIME:-}" ]; then
    # compared without regard to slash direction or letter case: Windows
    # prints C:\Users\..., Git Bash hands this script /c/Users/...
    want="$(printf '%s' "$(native "$BOOT_SMOKE_EXPECT_RUNTIME")" | tr 'A-Z\\' 'a-z/')"
    got="$(printf '%s' "$JAVA_HOME_LINE" | tr 'A-Z\\' 'a-z/')"
    case "$got" in
        *"$want"*) echo "boot-smoke: ran on the expected runtime ($BOOT_SMOKE_EXPECT_RUNTIME)" ;;
        *) fail_with_log "the app did not run on $BOOT_SMOKE_EXPECT_RUNTIME" ;;
    esac
fi
echo "boot-smoke: OK — module system came up and quit cleanly (exit 0)"
echo "boot-smoke: no install/enable failures in the module log"
# a trend line CI can watch: boot-to-clean-exit, whole seconds
echo "boot-smoke: boot-to-exit ${BOOT_SECONDS}s"
if [ -f "$TRACE" ]; then
    echo "boot-smoke: launcher chose: $(grep -m1 -E 'Java DLL path|Command line' "$TRACE" | cut -c1-200)"
fi
exit 0
