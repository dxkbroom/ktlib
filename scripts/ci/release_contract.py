"""Validate release provenance and version monotonicity before signing anything."""

import argparse
import re
import subprocess
from pathlib import Path

PREFIX = "satteri-playground-v"
MANUAL_PREFIX = "satteri-playground-manual-v"
TAG = re.compile(r"satteri-playground-(?:manual-)?v(0|[1-9]\d*)\.(0|[1-9]\d*)\.(0|[1-9]\d*)\Z")
SHA = re.compile(r"[0-9a-f]{40}\Z")
GRADLE = "examples/satteri-playground/androidApp/build.gradle.kts"
HISTORICAL_GRADLE = {
    "satteri-playground-v0.2.1": "examples/multiplatform/androidApp/build.gradle.kts",
}


def git(*args):
    return subprocess.check_output(["git", *args], text=True, stderr=subprocess.PIPE).strip()


def metadata(revision, path=GRADLE):
    source = git("show", f"{revision}:{path}")
    names = re.findall(r'^\s*versionName\s*=\s*"([0-9]+\.[0-9]+\.[0-9]+)"\s*$', source, re.M)
    codes = re.findall(r"^\s*versionCode\s*=\s*(\d+)\s*$", source, re.M)
    if len(names) != 1 or len(codes) != 1 or int(codes[0]) <= 0:
        raise ValueError("Expected exactly one positive Android versionCode and stable versionName")
    return names[0], int(codes[0])


def tag_prefix(tag):
    return MANUAL_PREFIX if tag.startswith(MANUAL_PREFIX) else PREFIX


def release_tag_list(*extra):
    return git("tag", *extra, "--list", f"{PREFIX}*", f"{MANUAL_PREFIX}*").splitlines()


def resolve(sha, tag_hint=None, trusted_ref="refs/remotes/origin/main", mode="auto"):
    if mode not in {"auto", "manual"}:
        raise ValueError("Invalid release mode")
    if not SHA.fullmatch(sha):
        raise ValueError("Invalid commit SHA")
    sha = git("rev-parse", f"{sha}^{{commit}}")
    tags = [
        name
        for name in release_tag_list("--points-at", sha)
        if TAG.fullmatch(name)
    ]
    if len(tags) != 1:
        raise ValueError("Expected exactly one stable Satteri Playground tag pointing at the build")
    tag = tags[0]
    expected_prefix = MANUAL_PREFIX if mode == "manual" else PREFIX
    if tag_prefix(tag) != expected_prefix:
        raise ValueError(f"Release tag is reserved for {('manual' if mode == 'auto' else 'automatic')} publication")
    if tag_hint and tag_hint.removeprefix("refs/tags/") != tag:
        raise ValueError("Build event ref does not match the actual release tag")
    if git("rev-parse", f"refs/tags/{tag}^{{commit}}") != sha:
        raise ValueError("Release tag moved")
    if subprocess.run(["git", "merge-base", "--is-ancestor", sha, trusted_ref]).returncode:
        raise ValueError("Release commit is not in the trusted main history")
    name, code = metadata(sha)
    if tag != tag_prefix(tag) + name:
        raise ValueError("Tag and Android versionName differ")
    version = tuple(map(int, TAG.fullmatch(tag).groups()))
    for previous in release_tag_list():
        match = TAG.fullmatch(previous)
        if previous == tag or not match:
            continue
        previous_version = tuple(map(int, match.groups()))
        if previous_version >= version:
            raise ValueError("Release is not newer than existing stable tags")
        previous_name, previous_code = metadata(
            f"refs/tags/{previous}^{{commit}}", HISTORICAL_GRADLE.get(previous, GRADLE)
        )
        if previous != tag_prefix(previous) + previous_name:
            raise ValueError("A prior release tag and Android versionName differ")
        if previous_code >= code:
            raise ValueError("Android versionCode must increase")
    notes_path = f"docs/releases/{tag}.md"
    notes = git("show", f"{sha}:{notes_path}")
    if not notes:
        raise ValueError("Missing or empty tag-specific release notes")
    return tag, name, code, notes


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--sha", required=True)
    parser.add_argument("--tag")
    parser.add_argument("--mode", choices=["auto", "manual"], default="auto")
    parser.add_argument("--output", type=Path, required=True)
    parser.add_argument("--notes", type=Path, required=True)
    parser.add_argument("--operations", type=Path, required=True)
    args = parser.parse_args()
    tag, name, code, notes = resolve(args.sha, args.tag, mode=args.mode)
    commit = git("rev-parse", f"{args.sha}^{{commit}}")
    args.output.write_text(f"tag={tag}\nversion={name}\nversion_code={code}\ncommit={commit}\n")
    args.notes.write_text(notes + "\n")
    args.operations.write_text(git("show", f"{commit}:modules/satteri/rust/operations.tsv") + "\n")
    print(f"Verified trusted release {tag}, Android versionCode {code}, {commit}")


if __name__ == "__main__":
    main()
