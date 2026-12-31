#!/bin/bash
# setup.sh <dir>: on a runner, the names under nmox-probe.test that lead to this
# machine, a share on Windows, and the servers that start without trust.
set -uo pipefail
[ -n "${GITHUB_ACTIONS:-}" ] || { echo "setup: for a runner; it installs, and it changes the machine's names"; exit 2; }
T=${1:?usage: setup.sh <dir>}; mkdir -p "$T/bin" "$T/dl"
# with ONLY (see probe.mjs) just what those cases need
want() { [ -z "${ONLY:-}" ] || echo "$1" | grep -qE "$ONLY"; }
names() { for i in $(seq 0 399); do echo "127.0.0.1 c$i.nmox-probe.test"; done; echo "127.0.0.1 control.nmox-probe.test"; }
case "$(uname -s)" in
  MINGW*|MSYS*|CYGWIN*)
    names >> /c/Windows/System32/drivers/etc/hosts
    mkdir -p /c/probe/other; echo '{"type":"object","properties":{"a":{"type":"boolean"}}}' > /c/probe/s.json
    echo 'shared() { echo x; }' > /c/probe/lib.sh; echo 'x = 1' > /c/probe/x.py; echo '<?php' > /c/probe/a.php; echo '$c: red;' > /c/probe/_b.scss
    printf 'module example.com/other\n' > /c/probe/other/go.mod; printf 'package other\n\nfunc X() {}\n' > /c/probe/other/o.go
    powershell -NoProfile -Command 'New-SmbShare -Name probe -Path C:\probe -FullAccess Everyone | Out-Null
      New-ItemProperty HKLM:\SYSTEM\CurrentControlSet\Control\Lsa -Name DisableLoopbackCheck -Value 1 -PropertyType DWORD -Force | Out-Null
      New-ItemProperty HKLM:\SYSTEM\CurrentControlSet\Services\LanmanServer\Parameters -Name DisableStrictNameChecking -Value 1 -PropertyType DWORD -Force | Out-Null
      Restart-Service LanmanServer -Force'
    # the control of the shares: read by hand, the name has to be on the list
    powershell -NoProfile -Command 'Get-Content \\control.nmox-probe.test\probe\s.json; (Get-SmbConnection).ServerName'
    want shell && choco install -y --no-progress shellcheck shfmt >/dev/null
    want toml && gh release download --repo tamasfe/taplo -p 'taplo-windows-x86_64.zip' -D "$T/dl" && /c/Windows/System32/tar.exe -xf "$(cygpath -w "$T"/dl/*.zip)" -C "$(cygpath -w "$T/bin")"
    cygpath -w "$T/bin" >> "$GITHUB_PATH"; cygpath -w "$(go env GOPATH)/bin" >> "$GITHUB_PATH" ;;
  *)
    names | sudo tee -a /etc/hosts >/dev/null; sudo sysctl -qw net.ipv4.ip_unprivileged_port_start=0
    sudo apt-get install -y -qq strace shellcheck shfmt >/dev/null 2>&1 || { sudo apt-get update -qq; sudo apt-get install -y -qq strace shellcheck shfmt >/dev/null; }
    want toml && gh release download --repo tamasfe/taplo -p 'taplo-linux-x86_64.gz' -D "$T/dl" && gunzip -c "$T"/dl/*.gz > "$T/bin/taplo" && chmod +x "$T/bin/taplo"
    echo "$T/bin" >> "$GITHUB_PATH"; echo "$(go env GOPATH)/bin" >> "$GITHUB_PATH" ;;
esac
PACKAGES=()
add() { want "$1" && PACKAGES+=("${@:2}"); }
add 'json html scss' vscode-langservers-extracted; add yaml yaml-language-server; add dockerfile dockerfile-language-server-nodejs
add shell bash-language-server; add php intelephense; add python pyright; add 'typescript extends files import reference addresses' typescript-language-server typescript@5
[ ${#PACKAGES[@]} -eq 0 ] || npm install -g "${PACKAGES[@]}" 2>&1 | tail -2
want 'go.mod go.work' && go install golang.org/x/tools/gopls@latest
# TypeScript 7, the one the app brings: its libraries lie beside it, so it is run where it is
mkdir -p "$T/app/nmoxstudio"
"$(dirname "$0")/../../../packaging/tools/bundle-typescript.sh" "$T/app"
TSC="$T/app/nmoxstudio/typescript/lib/tsc"
case "$(uname -s)" in MINGW*|MSYS*|CYGWIN*) TSC=$(cygpath -w "$TSC.exe") ;; esac; echo "NMOX_TSC=$TSC" >> "$GITHUB_ENV"
npm ls -g --depth 0; go version
