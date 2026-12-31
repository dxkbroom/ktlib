"""Verify the app packages every UIKit theme resource byte for byte."""

import argparse
import zipfile
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
THEMES = ROOT / "modules/uikit/src/commonMain/composeResources/files/themes"
PREFIX = "assets/composeResources/io.github.dxkbroom.uikit.resources/files/themes/"


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("apk", type=Path)
    args = parser.parse_args()
    themes = sorted(THEMES.glob("*.json"))
    if not themes:
        raise SystemExit("No UIKit theme sources found")
    with zipfile.ZipFile(args.apk) as apk:
        entries = apk.namelist()
        for theme in themes:
            name = PREFIX + theme.name
            if entries.count(name) != 1 or apk.read(name) != theme.read_bytes():
                raise SystemExit(f"Missing or different packaged theme: {theme.name}")
    print(f"Gallery APK contains {len(themes)} verified theme resources")


if __name__ == "__main__":
    main()
