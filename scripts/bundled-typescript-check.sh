#!/bin/bash
# Is the TypeScript an installer brought able to serve on THIS machine
# (3.18.0)? Run on an installed app, by the Installed boot workflow and by
# hand. It starts the program the way the editor does, with no PATH, opens
# one JavaScript file and asks what `describe` is.
#
#   scripts/bundled-typescript-check.sh <cluster-dir> [version]
#
# With a version before 3.18.0 there is nothing to check, and it says so.
#
# Needs python3 for the conversation; every runner and every Mac has one.
set -euo pipefail
CLUSTER="${1:?usage: bundled-typescript-check.sh <cluster-dir>}"
VERSION="${2:-}"; VERSION="${VERSION#v}"
if [ -n "$VERSION" ] && [ "$(printf '%s\n3.18.0\n' "$VERSION" | sort -V | head -1)" != "3.18.0" ]; then
    echo "$VERSION is older than 3.18.0, the first that carries a TypeScript: nothing to check"
    exit 0
fi
EXE="$CLUSTER/nmoxstudio/typescript/lib/tsc"
[ -f "$EXE" ] || EXE="$EXE.exe"
[ -x "$EXE" ] || { echo "FAIL: the app carries no TypeScript at $CLUSTER/nmoxstudio/typescript"; exit 1; }
for f in LICENSE NOTICE.txt package.json; do
    [ -f "$CLUSTER/nmoxstudio/typescript/$f" ] || { echo "FAIL: its $f is missing"; exit 1; }
done
PY=python3; command -v python3 >/dev/null 2>&1 || PY=python
"$PY" -I - "$EXE" <<'PYTHON'
import json, os, pathlib, shutil, subprocess, sys, tempfile, threading
exe = os.path.abspath(sys.argv[1])
work = pathlib.Path(tempfile.mkdtemp()).resolve()
source = 'function describe(o) { return o.id + ""; }\ndescribe({ id: 1 });\n'
(work / "shop.js").write_text(source)
env = {k: v for k, v in os.environ.items() if k.upper() != "PATH"}
env["PATH"] = ""
server = subprocess.Popen([exe, "--lsp", "--stdio"], stdin=subprocess.PIPE, stdout=subprocess.PIPE,
                          stderr=subprocess.DEVNULL, cwd=work, env=env)
threading.Timer(60, server.kill).start()
def send(message):
    body = json.dumps({"jsonrpc": "2.0", **message}).encode()
    server.stdin.write(b"Content-Length: %d\r\n\r\n" % len(body) + body); server.stdin.flush()
def answer(wanted):
    while True:
        length = 0
        while True:
            line = server.stdout.readline()
            if not line: sys.exit("FAIL: the server ended, or said nothing for a minute")
            if line.lower().startswith(b"content-length"): length = int(line.split(b":")[1])
            if line == b"\r\n": break
        message = json.loads(server.stdout.read(length))
        if "method" in message and "id" in message: send({"id": message["id"], "result": None})
        elif message.get("id") == wanted: return message.get("result")
root, file = work.as_uri(), (work / "shop.js").as_uri()
send({"id": 1, "method": "initialize", "params": {"processId": os.getpid(), "rootUri": root, "capabilities": {}}})
answer(1)
send({"method": "initialized", "params": {}})
send({"method": "textDocument/didOpen", "params": {"textDocument": {"uri": file, "languageId": "javascript", "version": 1, "text": source}}})
send({"id": 2, "method": "textDocument/hover", "params": {"textDocument": {"uri": file}, "position": {"line": 1, "character": 2}}})
said = json.dumps(answer(2))
server.kill()
if "function describe" not in said: sys.exit("FAIL: asked what describe is, it answered " + said[:300])
print("the bundled TypeScript answers: " + json.loads(said)["contents"]["value"], flush=True)
shutil.rmtree(work, ignore_errors=True)
os._exit(0)
PYTHON
