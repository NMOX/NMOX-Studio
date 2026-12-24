#!/bin/sh
# conf-bundled-jre.sh <path-to-etc/nmoxstudio.conf>
#
# Tells an installed copy to run on the Java runtime the installer put at
# jre/, by appending to the END of its launcher configuration. A script of
# its own since 3.14.0 so that LauncherJavaSelectionTest can run the REAL
# appender over the REAL conf and then start from the result with no Java on
# the machine: until then the two halves were only ever tested apart, and
# together they refused to start exactly where an installer matters (see the
# conf's own account).
#
# Two readers, and the lines are written for both:
#   * the Windows .exe launcher greps the file for a line that STARTS with
#     `jdkhome=` and takes the rest literally. There must be exactly one such
#     line and it must be the plain literal. (The Windows lane writes its own
#     copy of that line in release.yml; this script is the macOS and Linux
#     lanes'.)
#   * /bin/sh sources the file. The conf's selection block has already run by
#     the time these lines do. Where the bundled runtime runs, the literal is
#     simply right. Where it cannot run (the package's architecture is not
#     the machine's), the block picked a Java of the host's and said so in
#     nmox_bundled_runs, and the last line puts that pick back, so the literal
#     does not point the launcher at a runtime it cannot execute.
#
# Idempotent: a conf that already names a jdkhome (ours from an earlier run,
# or a person's own) is left exactly as it is.
set -eu

CONF=${1:?usage: conf-bundled-jre.sh <path-to-etc/nmoxstudio.conf>}
[ -f "$CONF" ] || { echo "conf-bundled-jre: $CONF is not a file" >&2; exit 1; }

if grep -q '^jdkhome=' "$CONF"; then
    echo "==> etc/nmoxstudio.conf already names a jdkhome; left as it is"
    exit 0
fi
{
    echo ''
    echo '# bundled runtime: the app runs on its own Java, whatever the host has'
    echo 'jdkhome="jre"'
    echo '# unless that runtime cannot run on this machine: then the Java chosen above stands'
    echo 'if [ "${nmox_bundled_runs:-yes}" = no ]; then eval '"'"'jdkhome="$nmox_pick"'"'"'; fi'
} >> "$CONF"
echo "==> jdkhome=\"jre\" written to etc/nmoxstudio.conf"
