#!/usr/bin/env python3
"""Fails when BookDuet's code breaks, in a common way, a rule of docs/bookduet/ARCHITECTURE.md."""

import re
import sys
from pathlib import Path
from xml.etree import ElementTree

ROOT = Path(__file__).resolve().parents[2]
APP = "android/bookduet"
SERVER = "server/src/bookduet"

# What a module may use of ours. "screen" stands for every module in screen/, and so on.
MAY_USE = {
    "app": {"ui", "nav", "store", "sources", "file", "library", "server", "player", "ratings", "shops", "source", "rating",
            "history", "screen", "sharing"},
    "ui": set(),
    "nav": set(),
    "store": set(),
    "file": set(),
    "sources": {"store"},
    "library": {"store", "sources"},
    "server": {"store", "sources"},
    "ratings": {"library", "server", "sources", "store"},
    "sharing": {"library", "server", "sources", "store"},
    "shops": {"library", "server"},
    "suggestions": {"ui", "nav", "library", "ratings", "server", "sources", "store"},
    "player": {"file", "library", "sources", "store"},
    # "server" for our own: it says where the app's other half is.
    "source": {"sources", "server"},
    "rating": {"ratings", "server", "sources"},
    "history": {"library", "ratings", "server", "sources", "store"},
    "screen": {"ui", "nav", "file", "library", "ratings", "server", "shops", "sources", "store",
               "suggestions"},
    "testing": {"ui", "library", "ratings", "server", "sources", "store", "suggestions"},
}
# Any module named in a build file, however it is written: project(":x"), project(path = ":x"), over several lines.
MODULE = re.compile(r'(\w*)\s*\(\s*project\(\s*(?:path\s*=\s*)?":([\w:-]+)"')
NAMED = re.compile(r'project\(\s*(?:path\s*=\s*)?":')
SOURCE_PACKAGE = re.compile(r"\borg\.bookduet\.(source|rating|history)\.(\w+)")
# Our parts and Material's that show their first text, or a named one.
TEXT = re.compile(
    r'\b(?:Text|SoftText|TopBar|PlainRow|GoRow|SwitchRow|RadioRow|TickRow|ValueRow|LinkText|Heading|Note|MainButton|SoftButton)\(\s*"|\bEmptyScreen\([^")]*"'
    r'|\b(?:text|title|placeholder|contentDescription)\s*=\s*"'
)
# As android/scripts/check-single-http-client.sh does for Lirelle's folders.
CLIENT = re.compile(
    r"OkHttpClient\s*\.\s*Builder\s*\(|OkHttpClient\s*\(\s*\)|import okhttp3\.OkHttpClient\.Builder|\bHttpClient\s*\("
    r"|OkHttpNetworkFetcherFactory\s*\(\s*\)|DefaultHttpDataSource|DefaultDataSourceFactory"
    r"|DefaultDataSource\.Factory\([^,()]*\)|\.openConnection\(|\.openStream\("
)
# These take any type, so that in { it.at ?: 0 } the 0 is an Int, also next to a Long: the app ends when it compares the
# two. Null needs no number, it counts as less than any. sortedBy is safe.
COMPARES = re.compile(r"\b(?:compareBy|compareByDescending|thenBy|thenByDescending|compareValuesBy)\b[^({\n]*(?=[({])")
INT_FOR_NULL = re.compile(r"\?:\s*-?\d[\d_]*\s*\}")
# Android runs tests whose names have only letters, digits, spaces and these.
PHONE_NAME = re.compile(r"fun `([^`\n]*[^\w $`\n-][^`\n]*)`")
IMPORT = re.compile(r"""(?:from|import|require\(|import\()\s*['"]([^'"]+)['"]""")



def files(folder: Path, *patterns: str) -> list[Path]:
    found = (file for pattern in patterns for file in folder.rglob(pattern))
    return sorted(file for file in found if not {"build", "node_modules"} & set(file.relative_to(folder).parts))


def uncommented(file: Path) -> str:
    # Neither "https://x" nor "image/*" starts a comment: only what follows a space or starts a line does.
    text = file.read_text(encoding="utf-8")
    return re.sub(r"(^|\s)//.*", r"\1", re.sub(r"(^|\s)/\*.*?\*/", r"\1", text, flags=re.S | re.M), flags=re.M)


def bracketed(code: str, start: int) -> str:
    """From the bracket at start to the one that closes it, and a lambda right after it."""
    depth = 0
    for at in range(start, len(code)):
        depth += (code[at] in "({") - (code[at] in ")}")
        if depth == 0 and not re.match(r"\s*\{", code[at + 1 :]):
            return code[start : at + 1]
    return code[start:]


def build_problems(build: Path, ours: Path) -> list[str]:
    module = build.parent.relative_to(ours).parts
    if not module or module[0] == "build-logic":
        return []
    text = uncommented(build)
    used = MODULE.findall(text)
    found = []
    # The app joins every area, source and format there is, without naming them.
    if module[0] != "app" and len(used) != len(NAMED.findall(text)):
        found.append(f"{'/'.join(module)}: name modules as implementation(project(\":name\"))")
    for how, path in used:
        area, _, name = path.partition(":")
        if area == "bookduet":
            kind = name.split(":")[0]
            allowed = kind in MAY_USE.get(module[0], set()) or (name == "testing" and "test" in how.lower())
        else:
            # A source of ours may build on Lirelle's; nothing else but the app may know there is one.
            allowed = area != "source" or module[0] in ("app", "source")
        if not allowed:
            found.append(f"{'/'.join(module)} must not use {path}")
    return found


def code_problems(file: Path, ours: Path, names: set[tuple[str, str]]) -> list[str]:
    inside = file.relative_to(ours)
    if {"androidTest", "endToEnd"} & set(inside.parts):
        return [f"{inside}: a phone can't run a test named {name}" for name in PHONE_NAME.findall(uncommented(file))]
    if "main" not in inside.parts or inside.parts[0] in ("build-logic", "testing"):
        return []
    code = uncommented(file)
    found = []
    if TEXT.search(code):
        found.append(f"{inside}: text on screen belongs in strings.xml")
    if any(INT_FOR_NULL.search(bracketed(code, match.end())) for match in COMPARES.finditer(code)):
        found.append(f"{inside}: sort by the value itself, without a number for null")
    # The shared client is made in one place.
    if CLIENT.search(code) and file.name != "DuetApplication.kt":
        found.append(f"{inside}: use the shared HTTP client")
    # One site can be of several kinds, under the same name. Its own folders may say it.
    quoted = {(kind, name) for kind, name in names if f'"{name}"' in code and inside.parts[1:2] != (name,)}
    for kind, name in sorted(quoted | set(SOURCE_PACKAGE.findall(code))):
        if inside.parts[0] != "app" and inside.parts[:2] != (kind, name):
            found.append(f"{inside}: names {kind} {name}")
    return found


def string_problems(ours: Path) -> list[str]:
    """The app has one list of strings: of two with the same name, one module would show the other's text."""
    seen: dict[tuple[str, str], tuple[str, Path]] = {}
    found = []
    for file in files(ours, "strings.xml"):
        inside = file.relative_to(ours)
        if inside.parts[-3:-1] != ("res", "values") or "main" not in inside.parts:
            continue
        for string in ElementTree.parse(file).getroot():
            key = (string.tag, string.get("name", ""))
            text = " ".join("".join(string.itertext()).split())
            first, where = seen.setdefault(key, (text, inside))
            if text != first:
                found.append(f"{inside}: {key[1]} has another text in {where}; give it another name")
    return found


def app_problems(root: Path) -> list[str]:
    ours = root / APP
    names = {(kind, folder.name) for kind in ("source", "rating", "history") for folder in ours.glob(f"{kind}/*") if folder.is_dir()}
    found = []
    for build in files(ours, "build.gradle.kts"):
        found += build_problems(build, ours)
    for file in files(ours, "*.kt"):
        found += code_problems(file, ours, names)
    found += string_problems(ours)
    for build in files(root / "android", "build.gradle.kts"):
        if ours not in build.parents and '":bookduet:' in build.read_text(encoding="utf-8"):
            found.append(f"{build.relative_to(root)}: Lirelle's modules must not use ours")
    return found


def server_problems(root: Path) -> list[str]:
    ours = root / SERVER
    registers = root / "server/src/app.module.ts"
    found = []
    for file in files(root / "server/src", "*.ts"):
        for target in IMPORT.findall(file.read_text(encoding="utf-8")):
            if not target.startswith("."):
                continue
            used = (file.parent / target).resolve()
            to = used.relative_to(ours).parts if ours in used.parents else ()
            if ours in file.parents:
                inside = file.relative_to(ours).parts
                if inside[0] == "info" and to[:1] == ("score",):
                    found.append(f"{'/'.join(inside)}: info returns raw facts, only score makes scores")
                # sources/index lists them all; every other file under sources/ is one source.
                if to[:2] == ("info", "sources") and to[2:] not in ((), ("index",)) and inside[:3] != to[:3]:
                    if inside != ("info", "sources", "index.ts"):
                        found.append(f"{'/'.join(inside)}: names info source {to[2]}")
            elif (to or used == ours) and file != registers:
                found.append(f"{file.relative_to(root)}: BookOrbit's code must not use ours")
    return found


def main() -> int:
    found = app_problems(ROOT) + server_problems(ROOT)
    print("\n".join(found) or "Structure: every rule holds.")
    return 1 if found else 0


if __name__ == "__main__":
    sys.exit(main())
