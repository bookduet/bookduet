#!/usr/bin/env python3
"""Fails when BookDuet's docs name a file that isn't there, or when a page grows too long to be read."""

import os
import re
import subprocess
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
MAX_LINES = 200
# Folders whose names, written in backticks, are paths of this repository.
ROOTS = ("android/", "server/", "docs/", "scripts/", "client/", "packages/", "workers/", ".github/")
LINK = re.compile(r"\]\((?!https?:|mailto:|#)([^)#]+)")
CODE = re.compile(r"`([^`\n]+)`")


def tracked(root: Path) -> set[Path]:
    """Files in git and their folders: a file only this machine has would pass here and fail elsewhere."""
    listed = subprocess.run(["git", "ls-files", "-z"], cwd=root, check=True, capture_output=True, text=True).stdout
    files = {root / name for name in listed.split("\0") if name}
    return files | {folder for file in files for folder in file.parents}


def problems(page: Path, root: Path = ROOT) -> list[str]:
    text = page.read_text(encoding="utf-8")
    there = tracked(root)
    found = []
    lines = text.count("\n")
    if lines > MAX_LINES:
        found.append(f"{lines} lines, at most {MAX_LINES}")
    for target in LINK.findall(text):
        if Path(os.path.normpath(page.parent / target.replace("%20", " "))) not in there:
            found.append(f"link to {target}, which doesn't exist")
    for name in CODE.findall(text):
        # A placeholder such as source/<name> is not a path, nor is a command with arguments.
        if name.startswith(ROOTS) and not re.search(r"[<>*{}\s]", name) and root / name not in there:
            found.append(f"path {name}, which doesn't exist")
    return found


def pages(root: Path = ROOT) -> list[Path]:
    return [root / "FORK.md", root / ".github" / "pull_request_template.md", *sorted((root / "docs" / "bookduet").glob("*.md"))]


def main() -> int:
    failed = [f"{page.relative_to(ROOT)}: {what}" for page in pages() for what in problems(page)]
    print("\n".join(failed) or f"{len(pages())} pages: every path exists.")
    return 1 if failed else 0


if __name__ == "__main__":
    sys.exit(main())
