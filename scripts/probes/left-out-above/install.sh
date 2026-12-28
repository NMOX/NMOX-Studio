#!/bin/bash
# install.sh <dir>: the tools probe.mjs asks about, on a Linux runner; their folders go on $GITHUB_PATH.
# What the runner's image already has (make, php, composer, rust, dotnet, java) is not brought again.
set -uo pipefail
[ -n "${GITHUB_ACTIONS:-}" ] || { echo "install: for a runner; it installs"; exit 2; }
T=${1:?usage: install.sh <dir>}; mkdir -p "$T/bin" "$T/dl"; cd "$T" || exit 2
get() { mkdir -p "dl/$2"; gh release download ${4:-} --repo "$1" -p "$3" -D "dl/$2" --clobber || gh release list --repo "$1" --limit 3; ls "dl/$2"; }
newest() { gh release list --repo "$1" --limit 60 --json tagName -q "[.[].tagName|select(startswith(\"$2\"))][0]"; }
npm install -g webpack webpack-cli @playwright/test prettier @biomejs/biome bun
sudo apt-get update -qq; sudo apt-get install -y -qq elixir erlang-dev >/dev/null
get erlang/rebar3 rebar rebar3; cp dl/rebar/rebar3 bin/
get sbt/sbt sbt 'sbt-*.tgz'; get crystal-lang/crystal crystal '*linux-x86_64-bundled.tar.gz'
get hirosystems/clarinet clarinet 'clarinet-linux-x64-glibc.tar.gz'; ls dl/clarinet | grep -q . || get stx-labs/clarinet clarinet 'clarinet-linux-x64-glibc.tar.gz'
get MystenLabs/sui sui '*ubuntu-x86_64.tgz' "$(newest MystenLabs/sui testnet)"
get aptos-labs/aptos-core aptos 'aptos-cli-*-Linux-x86_64.zip' "$(newest aptos-labs/aptos-core aptos-cli)"
for n in sbt crystal clarinet sui; do for a in dl/$n/*gz; do [ -f "$a" ] && mkdir -p "x/$n" && tar xzf "$a" -C "x/$n"; done; done
for a in dl/aptos/*.zip; do [ -f "$a" ] && unzip -qo "$a" -d x/aptos; done
for want in sbt shards crystal clarinet sui aptos; do
  f=$(find x \( -type f -o -type l \) -name "$want" -path "*/*" | awk '{print length, $0}' | sort -n | head -1 | cut -d' ' -f2-)
  [ -n "$f" ] || { echo "MISSING $want"; continue; }
  chmod +x "$f"; echo "$want: $f"; echo "$T/$(dirname "$f")" >> "$GITHUB_PATH"
done
chmod +x bin/*; echo "$T/bin" >> "$GITHUB_PATH"
true
