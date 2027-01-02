#!/bin/bash
# install.sh <dir>: the real servers, on a Linux runner; their folders go on $GITHUB_PATH.
# Newest releases on purpose: what a person installs today is what is measured.
set -uo pipefail
[ -n "${GITHUB_ACTIONS:-}" ] || { echo "install: for a runner; it installs"; exit 2; }
T=${1:?usage: install.sh <dir>}; mkdir -p "$T/bin" "$T/dl"; cd "$T" || exit 2
on() { echo "$1" >> "$GITHUB_PATH"; }
release() { mkdir -p "dl/$2"; gh release download --repo "$1" -p "$3" -D "dl/$2" --clobber || gh release list --repo "$1" --limit 3; ls "dl/$2"; }
npm install -g typescript-language-server pyright intelephense svelte-language-server svelte @vue/language-server@2 @vue/typescript-plugin@2 @astrojs/language-server
mkdir -p ts6 ts7
(cd ts6 && npm init -y >/dev/null && npm install typescript@5.9) & (cd ts7 && npm init -y >/dev/null && npm install typescript@7) & wait
go install golang.org/x/tools/gopls@latest; on "$(go env GOPATH)/bin"
rustup component add rust-analyzer clippy
sudo apt-get update -qq; sudo apt-get install -y -qq clangd >/dev/null
sudo apt-get install -y -qq ruby-dev build-essential >/dev/null; sudo gem install --no-document ruby-lsp solargraph 2>&1 | tail -2
release denoland/deno deno 'deno-x86_64-unknown-linux-gnu.zip'; unzip -qo dl/deno/*.zip -d bin
release LuaLS/lua-language-server lua '*linux-x64.tar.gz'; mkdir -p lua && tar xzf dl/lua/*.tar.gz -C lua; on "$T/lua/bin"
mkdir -p jdtls && curl -fsSL https://download.eclipse.org/jdtls/snapshots/jdt-language-server-latest.tar.gz | tar xz -C jdtls; on "$T/jdtls/bin"
chmod +x bin/*; on "$T/bin"; ls bin
true
