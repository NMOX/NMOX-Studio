#!/bin/bash
# Builds examples/uptime-device the way docs/device-spi.md says, against the
# core jar of the app that was just assembled, and reads what came out: the
# class is in it, the service is registered, and it asks for the release it was
# built against. A Maven repository of its own stands before the person's, so
# nothing is written there.
#
# Usage: scripts/example-plugin-check.sh     (after `mvn verify` or `package`)
# MAVEN_ARGS is handed on, so an offline run passes `-o`.
set -euo pipefail
cd "$(dirname "$0")/.."

CORE=application/target/nmoxstudio/nmoxstudio/modules/org-nmox-NMOX-Studio-core.jar
[ -f "$CORE" ] || { echo "ERROR: no assembled app ($CORE). Run 'mvn package' first." >&2; exit 1; }

WORK=$(mktemp -d)
trap 'rm -rf "$WORK"' EXIT
cp -R examples/uptime-device "$WORK/plugin"
rm -rf "$WORK/plugin/target"

# Maven on Windows is a program of Windows and wants Windows' names
native() { if command -v cygpath >/dev/null 2>&1; then cygpath -m "$1"; else printf '%s' "$1"; fi; }
HOME_REPO=$(native "$HOME/.m2/repository")
REPO="-Dmaven.repo.local=$(native "$WORK/repo")"
TAIL="-Dmaven.repo.local.tail=$HOME_REPO"

mvn -B "$REPO" "$TAIL" install:install-file "-Dfile=$(native "$PWD/$CORE")" \
    -DgroupId=org.nmox -DartifactId=NMOX-Studio-core -Dversion=installed -Dpackaging=jar
(cd "$WORK/plugin" && mvn -B "$REPO" "$TAIL" package)

NBM="$WORK/plugin/target/uptime-device-1.0.0.nbm"
JAR="$WORK/plugin/target/uptime-device-1.0.0.jar"
[ -f "$NBM" ] && [ -f "$JAR" ] || { echo "ERROR: the example built no plugin" >&2; exit 1; }
mkdir "$WORK/read"
(cd "$WORK/read" && jar xf "$(native "$JAR")")

fail() { echo "ERROR: $1" >&2; exit 1; }
[ -f "$WORK/read/com/example/uptime/UptimeDeviceExtension.class" ] || fail "the plugin holds no class"
grep -rq "com.example.uptime.UptimeDeviceExtension" "$WORK/read/META-INF/services" || fail "the device is not registered"

# a manifest folds its lines after 72 characters
manifest() { tr -d '\r' < "$1" | sed -e ':a' -e 'N' -e '$!ba' -e 's/\n //g'; }
mkdir "$WORK/core"
(cd "$WORK/core" && jar xf "$(native "$OLDPWD/$CORE")" META-INF/MANIFEST.MF)
RELEASE=$(manifest "$WORK/core/META-INF/MANIFEST.MF" | sed -n 's/^OpenIDE-Module-Specification-Version: *//p')
[ -n "$RELEASE" ] || fail "the core jar names no version"
ASKS=$(manifest "$WORK/read/META-INF/MANIFEST.MF" | sed -n 's/^OpenIDE-Module-Module-Dependencies: *//p')
case "$ASKS" in
    *"org.nmox.NMOX.Studio.core > $RELEASE"*) ;;
    *) fail "the plugin asks for \"$ASKS\", not for core > $RELEASE" ;;
esac
echo "EXAMPLE PLUGIN: built against core $RELEASE, and asks for it"
