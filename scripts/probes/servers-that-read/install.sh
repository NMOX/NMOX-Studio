#!/bin/bash
# install.sh <dir>: the real servers, on a runner, into <dir>; their folders go on $GITHUB_PATH.
# Newest releases on purpose: what a person installs today is what is measured.
set -uo pipefail
[ -n "${GITHUB_ACTIONS:-}" ] || { echo "install: for a runner; it installs"; exit 2; }
T=${1:?usage: install.sh <dir>}; mkdir -p "$T/bin" "$T/dl"; cd "$T" || exit 2
on() { cygpath -w "$1" 2>/dev/null >> "$GITHUB_PATH" || echo "$1" >> "$GITHUB_PATH"; }
npm install -g vscode-langservers-extracted yaml-language-server dockerfile-language-server-nodejs bash-language-server intelephense pyright svelte-language-server typescript svelte
go install golang.org/x/tools/gopls@latest; on "$(go env GOPATH)/bin"
python3 -m pip install --break-system-packages fortls 2>/dev/null || python -m pip install fortls
release() { mkdir -p "dl/$2"; gh release download --repo "$1" -p "$3" -D "dl/$2" --clobber || gh release list --repo "$1" --limit 3; ls "dl/$2"; }
open() { mkdir -p "$2"; case "$1" in *.zip) if [ -x /c/Windows/System32/tar.exe ]; then /c/Windows/System32/tar.exe -xf "$(cygpath -w "$1")" -C "$(cygpath -w "$2")"; else unzip -qo "$1" -d "$2"; fi ;; *.tar.gz|*.tgz) tar xzf "$1" -C "$2" ;; esac; }
case "$(uname -s)" in
  MINGW*|MSYS*|CYGWIN*) W=1; E=.exe ;;
  *) W=""; E="" ;;
esac
if [ -z "$W" ]; then
  sudo apt-get update -qq; sudo apt-get install -y -qq strace clangd shellcheck shfmt gnat gprbuild >/dev/null
  release tamasfe/taplo taplo 'taplo-linux-x86_64.gz'; gunzip -c dl/taplo/*.gz > bin/taplo
  release AdaCore/ada_language_server ada '*linux-x64.tar.gz'; release DanielGavin/ols ols '*x86_64-unknown-linux-gnu.zip'
  release odin-lang/Odin odin 'odin-linux-amd64*'; release vlang/v v 'v_linux.zip'; release vlang/v-analyzer va '*linux-x86_64.zip'
  release alire-project/alire alr 'alr-*-bin-x86_64-linux.zip'
  gh release download "$(gh release list --repo MystenLabs/sui --limit 30 --json tagName -q '[.[].tagName|select(startswith("testnet"))][0]')" --repo MystenLabs/sui -p '*ubuntu-x86_64.tgz' -D dl/sui
else
  choco install -y --no-progress shellcheck shfmt >/dev/null
  release tamasfe/taplo taplo 'taplo-windows-x86_64.zip'; open dl/taplo/*.zip bin
  release AdaCore/ada_language_server ada '*win32-x64.tar.gz'; release DanielGavin/ols ols '*x86_64-pc-windows-msvc.zip'
  release odin-lang/Odin odin 'odin-windows-amd64*'; release vlang/v v 'v_windows.zip'; release vlang/v-analyzer va '*windows-x86_64.zip'
  release alire-project/alire alr 'alr-*-bin-x86_64-windows.zip'
  gh release download "$(gh release list --repo MystenLabs/sui --limit 30 --json tagName -q '[.[].tagName|select(startswith("testnet"))][0]')" --repo MystenLabs/sui -p '*windows-x86_64.tgz' -D dl/sui
fi
for n in ada ols odin v va alr sui; do for a in dl/$n/*; do [ -f "$a" ] && open "$a" "x/$n"; done; done
# an archive inside the archive (Odin's)
for a in x/odin/*.tar.gz x/odin/*.zip; do [ -f "$a" ] && open "$a" x/odin; done
for want in ada_language_server ols odin v v-analyzer alr move-analyzer; do
  f=$(find x -type f \( -name "$want$E" -o -name "$want-*$E" \) ! -name '*.md' | awk '{print length, $0}' | sort -n | head -1 | cut -d' ' -f2-)
  [ -n "$f" ] || { echo "MISSING $want"; continue; }
  chmod +x "$f"; echo "$want: $f"
  case "$f" in */$want$E) on "$T/$(dirname "$f")" ;; *) cp "$f" "bin/$want$E" ;; esac
done
chmod +x bin/* 2>/dev/null; on "$T/bin"; ls bin
true
