"""Fail CI on actionable tool warnings that Gradle warning-mode does not cover."""

import argparse
import re
from pathlib import Path

DIAGNOSTIC = re.compile(
    r"^\s*(?:warning[:\[]|warn:|w: |e: |error:|npm warn\b|\[warn\]|\[error\]|"
    r"critical dependency:|unable to strip the following libraries|"
    r"there were [1-9]\d* compiler errors found)",
    re.I,
)
ANSI = re.compile(r"\x1b\[[0-?]*[ -/]*[@-~]")
TASK_PREFIX = re.compile(r"^\[[a-zA-Z][a-zA-Z0-9:_-]*\]\s+")
WEBPACK = re.compile(r"\bwebpack\b.*\bcompiled with [1-9]\d* warnings?\b", re.I)


def diagnostics(text):
    return [
        line
        for line in (ANSI.sub("", source) for source in text.splitlines())
        if DIAGNOSTIC.search(line) or DIAGNOSTIC.search(TASK_PREFIX.sub("", line)) or WEBPACK.search(line)
    ]


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("log", type=Path)
    args = parser.parse_args()
    findings = diagnostics(args.log.read_text(errors="replace"))
    if findings:
        print("Unexpected build diagnostics:")
        print("\n".join(findings))
        raise SystemExit(1)
    print("Build diagnostic gate: zero warnings/errors")


if __name__ == "__main__":
    main()
