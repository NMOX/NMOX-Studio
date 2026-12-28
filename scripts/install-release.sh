#!/bin/bash
# install-release.sh: put a published release on THIS machine as its own
# installer does, and print the folder the app lies in as the last line.
#
#   scripts/install-release.sh <tag vX.Y.Z> <work-dir>
#
# For a runner: it installs. Windows gets the setup program, for this user
# only; Linux the .deb, which root owns; macOS the app copied out of the disk
# image into the work folder. Each brings its own runtime.
set -euo pipefail
TAG=${1:?usage: install-release.sh <tag vX.Y.Z> <work-dir>}
WORK=${2:?usage: install-release.sh <tag vX.Y.Z> <work-dir>}
[ -n "${GITHUB_ACTIONS:-}" ] || { echo "install-release: this installs the app on the machine it runs on; it is for a runner"; exit 2; }
mkdir -p "$WORK/dl"
fetch() { gh release download "$TAG" --repo NMOX/NMOX-Studio -p "$1" -D "$WORK/dl"; }
case "$(uname -s)" in
  MINGW*|MSYS*|CYGWIN*)
    fetch '*-windows-setup.exe'
    MSYS2_ARG_CONV_EXCL='*' "$WORK"/dl/NMOX-Studio-*-windows-setup.exe /VERYSILENT /SUPPRESSMSGBOXES /CURRENTUSER /NORESTART
    APP="$(cygpath -u "$LOCALAPPDATA")/Programs/NMOX Studio"
    test -x "$APP/bin/nmoxstudio64.exe" ;;
  Darwin)
    fetch '*-macos.dmg'
    hdiutil attach "$WORK"/dl/NMOX-Studio-*-macos.dmg -nobrowse -mountpoint "$WORK/dmg" >&2
    mkdir -p "$WORK/Applications"
    cp -R "$WORK/dmg/NMOX Studio.app" "$WORK/Applications/"
    hdiutil detach "$WORK/dmg" >&2
    APP="$WORK/Applications/NMOX Studio.app/Contents/Resources/nmoxstudio"
    test -x "$APP/bin/nmoxstudio" ;;
  *)
    fetch '*_amd64.deb'
    sudo apt-get install -y "$WORK"/dl/nmox-studio_*_amd64.deb >&2
    APP=/opt/nmox-studio
    test -x "$APP/bin/nmoxstudio" ;;
esac
echo "$APP"
