#!/usr/bin/env python3
"""Asks Homebrew, winget, Scoop, Ubuntu, npm and crates.io whether each package
that the product tells people to install is there, and whether each page opens.

Seventeen of the learning spaces' commands named a package that does not exist
when this was first run (3.24.29): a person pasted one and read "No package
found". Two places are read, the table every missing tool is answered from and
the learning spaces' own lines. Needs the network and no account.

    python3 scripts/install-hints.py      exit 1 and a line for each name that is not there
"""
import concurrent.futures
import json
import pathlib
import re
import sys
import time
import urllib.error
import urllib.parse
import urllib.request

ROOT = pathlib.Path(__file__).resolve().parent.parent
TABLE = ROOT / "core/src/main/resources/org/nmox/studio/core/process/install-hints.txt"
CATALOG = ROOT / "rack/src/main/resources/org/nmox/studio/rack/projectstudio/learn-catalog.json"
UBUNTU = "noble"  # 24.04; a name that only a newer one has does not help who runs this one


def ask(url, more=None):
    """(status, body); a server that does not answer is asked three times."""
    for wait in (2, 6, 0):
        try:
            request = urllib.request.Request(url, headers={"User-Agent": "Mozilla/5.0 (install hints)", **(more or {})})
            with urllib.request.urlopen(request, timeout=30) as answer:
                return answer.status, answer.read(40_000_000)
        except urllib.error.HTTPError as said:
            if said.code not in (429, 500, 502, 503, 504):
                return said.code, b""
            status = said.code
        except OSError as silence:
            status = type(silence).__name__
        time.sleep(wait)
    return status, b""


def brew_names():
    """Every formula and cask, its other names too: `brew install python` is an alias."""
    names = set()
    for kind in ("formula", "cask"):
        status, body = ask(f"https://formulae.brew.sh/api/{kind}.json")
        if status != 200:
            sys.exit(f"Homebrew's list did not come: {status}")
        for item in json.loads(body):
            if not item.get("disabled"):
                names.update([item.get("token") or item["name"], *item.get("aliases", []), *item.get("oldnames", [])])
    return names


BREW = None


def brew(name):
    if name.count("/") == 2:
        owner, tap, _ = name.split("/")
        return ask(f"https://github.com/{owner}/homebrew-{tap}")[0] == 200
    return name in BREW


def winget(package):
    where = f"manifests/{package[0].lower()}/{package.replace('.', '/')}"
    return ask(f"https://github.com/microsoft/winget-pkgs/tree/master/{where}")[0] == 200


def scoop(name):
    return any(ask(f"https://raw.githubusercontent.com/ScoopInstaller/{bucket}/master/bucket/{name}.json")[0] == 200
               for bucket in ("Main", "Extras", "Java"))


def apt(name):
    series = f"https://api.launchpad.net/devel/ubuntu/{UBUNTU}/amd64"
    status, body = ask("https://api.launchpad.net/devel/ubuntu/+archive/primary?" + urllib.parse.urlencode({
        "ws.op": "getPublishedBinaries", "binary_name": name, "exact_match": "true", "status": "Published", "distro_arch_series": series}))
    return status == 200 and bool(json.loads(body)["entries"])


def npm(name):
    return ask("https://registry.npmjs.org/" + name.replace("/", "%2F"))[0] == 200


def choco(name):
    return ask(f"https://community.chocolatey.org/packages/{name}")[0] == 200


def page(address):
    # some sites turn away whoever is not a browser; the address is there all the same
    return ask("https://" + address)[0] in (200, 401, 403, 429)


def questions(line):
    """(what to ask, the name) for each package in one line that a person is given."""
    line = re.sub(r"\s{2,}#.*", "", line)
    for part in re.split(r"&&|;|\|", line):
        part = part.strip().strip("'\"")
        for pattern, kind in ((r"winget install (.+)", winget), (r"(?:sudo )?apt(?:-get)? install (?:-y )?(.+)", apt),
                              (r"brew install (?:--cask )?(.+)", brew), (r"scoop install (.+)", scoop), (r"choco install (.+)", choco),
                              (r"(?:sudo )?npm (?:install|i) -g (.+)", npm), (r"see ([\w.-]+\.[a-z]+[\w./-]*)", page)):
            found = re.match(pattern, part)
            if found:
                for name in found[1].split("(")[0].split() if kind is not page else [found[1]]:
                    if name not in ("-e", "--id", "-y", "("):
                        yield kind, name
                break


def main():
    global BREW
    wanted = {}
    for line in TABLE.read_text(encoding="utf-8").splitlines():
        if line and not line.startswith("#"):
            tool, *cells = line.split("\t")
            for cell in cells:
                for question in questions(cell):
                    wanted.setdefault(question, set()).add(tool)
    for space in json.loads(CATALOG.read_text(encoding="utf-8"))["spaces"]:
        for system, line in space["install"].items():
            for question in questions(line):
                wanted.setdefault(question, set()).add(f"{space['slug']} ({system})")
    BREW = brew_names()
    with concurrent.futures.ThreadPoolExecutor(8) as several:
        answers = list(several.map(lambda question: question[0](question[1]), wanted))
    missing = [(kind.__name__, name, who) for ((kind, name), who), there in zip(wanted.items(), answers) if not there]
    for kind, name, who in missing:
        print(f"NOT THERE: {kind} {name}, for {', '.join(sorted(who))}")
    print(f"Names asked: {len(wanted)}, not there: {len(missing)}")
    return 1 if missing or len(wanted) < 150 else 0


if __name__ == "__main__":
    sys.exit(main())
