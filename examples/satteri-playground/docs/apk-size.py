#!/usr/bin/env python3
"""Compare on-disk APK sizes and ZIP payload contributions without unpacking entries."""

import argparse
from collections import defaultdict
from pathlib import Path
from zipfile import ZipFile


def category(name):
    if name.startswith("classes") and name.endswith(".dex"):
        return "DEX"
    if name.startswith("lib/"):
        return "Native"
    if name.startswith("res/") or name == "resources.arsc":
        return "Resources"
    if name.startswith("assets/"):
        return "Assets"
    if name.startswith("META-INF/"):
        return "META-INF"
    return "Other"


def inspect(path):
    compressed = defaultdict(int)
    expanded = defaultdict(int)
    with ZipFile(path) as apk:
        for entry in apk.infolist():
            if entry.is_dir():
                continue
            group = category(entry.filename)
            compressed[group] += entry.compress_size
            expanded[group] += entry.file_size
    file_size = path.stat().st_size
    overhead = file_size - sum(compressed.values())
    return file_size, compressed, expanded, overhead


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("debug", type=Path)
    parser.add_argument("release", type=Path)
    args = parser.parse_args()
    debug = inspect(args.debug)
    release = inspect(args.release)

    print("| ZIP payload (compressed bytes) | Debug | Optimized | Reduction |")
    print("|---|---:|---:|---:|")
    for group in sorted(set(debug[1]) | set(release[1])):
        before, after = debug[1][group], release[1][group]
        print(f"| {group} | {before:,} | {after:,} | {before - after:,} |")
    print(f"| ZIP/signature/alignment overhead | {debug[3]:,} | {release[3]:,} | {debug[3] - release[3]:,} |")
    pct = (debug[0] - release[0]) / debug[0] * 100
    print(f"| **APK file** | **{debug[0]:,}** | **{release[0]:,}** | **{debug[0] - release[0]:,} ({pct:.1f}%)** |")
    print()
    print(f"Uncompressed DEX bytes: {debug[2]['DEX']:,} → {release[2]['DEX']:,}")
    print(f"Uncompressed native bytes: {debug[2]['Native']:,} → {release[2]['Native']:,}")


if __name__ == "__main__":
    main()
