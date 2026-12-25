#!/bin/bash
# Puts TypeScript 7's compiler inside an NMOX Studio cluster, so JavaScript
# and TypeScript have completion, hover and go-to-definition in an installed
# app with nothing else on the machine: no Node, no npm, no language server
# (3.18.0). Idempotent.
#
#   ./packaging/tools/bundle-typescript.sh <cluster-dir>
#
# Produces <cluster-dir>/nmoxstudio/typescript, which the editor finds with
# InstalledFileLocator (TsNative.bundledExe). The compiler is one program per
# system, 29 MB of it, so it belongs to the INSTALLERS, which are per system
# too, and never to the portable zip or a module NBM, which are not.
#
# One script for all three lanes: the Windows lane runs it in Git's bash. The
# runtime's two copies of one pin (bundle-jre.sh and release.yml) need a test
# to keep them equal; this has one copy.
#
# TO BUMP: change TS_VERSION and the three hashes. Each is the "integrity" of
#   https://registry.npmjs.org/@typescript%2ftypescript-<platform>/<version>
# and the version in NOTICE and in release.yml's SBOM step follows
# (BundledTypeScriptGateTest holds the three together). Then measure again
# what PullDiagnostics and ServerTrust say was measured:
#   scripts/probes/tsc-lsp-trust/run.sh
set -euo pipefail

CLUSTER="${1:?usage: bundle-typescript.sh <cluster-dir>}"
[ -d "$CLUSTER/nmoxstudio" ] || { echo "ERROR: $CLUSTER/nmoxstudio missing"; exit 1; }

TS_VERSION="7.1.2"

# nmox_uname: the seam a test uses to stand on another system
case "${nmox_uname:-$(uname -s)-$(uname -m)}" in
    Darwin-arm64)
        TS_PLATFORM="darwin-arm64"; TS_EXE="tsc"
        TS_INTEGRITY="ROVgh8dtipoZEPF/9iT0KXjmSYYqEvJkE0lZ04hCOXuJM7aaZk/cqorkjTTxTg5flNNmgTkinIMKLso7xsqQAA==" ;;
    Linux-x86_64)
        TS_PLATFORM="linux-x64"; TS_EXE="tsc"
        TS_INTEGRITY="LSv/JtN5OWFCbptROBUlqgGaYF1f7oF8jDCvrZiGIUQJZZEfCWI6QPVzV3L/o8at0PavPSzrjVhfUPdpJvg0cg==" ;;
    MINGW*-x86_64|MSYS*-x86_64)
        TS_PLATFORM="win32-x64"; TS_EXE="tsc.exe"
        TS_INTEGRITY="SNVdGaIOq1Ju3DwgbFp6ZgO3mLjR2Glav8VZkTVcfl3yrVVnU5XXKHLHzSNuuQzh/eB72A/+ekqeJ3vr8ofvgQ==" ;;
    *)
        # a build on a system no installer is made for: the app works, and
        # offers to install TypeScript as it always did
        echo "==> no bundled TypeScript for ${nmox_uname:-$(uname -s)-$(uname -m)}; skipping"
        # on a build machine that would be an installer shipped without it,
        # because a runner changed its processor: said there, not after the release
        [ -z "${CI:-}" ] || { echo "ERROR: an installer built here would carry no TypeScript"; exit 1; }
        exit 0 ;;
esac

TARGET="$CLUSTER/nmoxstudio/typescript"
says_version() {
    [ -f "$1/lib/$TS_EXE" ] && [ "$("$1/lib/$TS_EXE" --version 2>/dev/null | tr -d '\r')" = "Version $TS_VERSION" ]
}
if says_version "$TARGET"; then
    echo "==> bundled TypeScript $TS_VERSION already present"
    exit 0
fi

WORK="$(mktemp -d)"
trap 'rm -rf "$WORK"' EXIT
TS_URL="${nmox_npm_registry:-https://registry.npmjs.org}/@typescript/typescript-$TS_PLATFORM/-/typescript-$TS_PLATFORM-$TS_VERSION.tgz"
echo "==> TypeScript $TS_VERSION for $TS_PLATFORM"
curl -fsSL --retry 5 --retry-delay 3 --retry-all-errors --max-time 300 -o "$WORK/typescript.tgz" "$TS_URL"

# verified BEFORE it is unpacked, let alone run
ACTUAL="$(openssl dgst -sha512 -binary "$WORK/typescript.tgz" | openssl base64 -A)"
[ "$ACTUAL" = "$TS_INTEGRITY" ] || {
    echo "ERROR: TypeScript sha512 mismatch for $TS_PLATFORM"
    echo "  expected $TS_INTEGRITY"
    echo "  actual   $ACTUAL"
    exit 1; }

mkdir "$WORK/unpacked"
tar -xzf "$WORK/typescript.tgz" -C "$WORK/unpacked"
for f in "lib/$TS_EXE" lib/lib.d.ts package.json LICENSE NOTICE.txt; do
    [ -f "$WORK/unpacked/package/$f" ] || { echo "ERROR: the TypeScript package has no $f"; exit 1; }
done
chmod 755 "$WORK/unpacked/package/lib/$TS_EXE"
says_version "$WORK/unpacked/package" || {
    echo "ERROR: the TypeScript compiler does not run here, or is not $TS_VERSION"; exit 1; }

rm -rf "$TARGET"
mv "$WORK/unpacked/package" "$TARGET"
echo "==> bundled TypeScript: $(du -sh "$TARGET" | cut -f1)"
