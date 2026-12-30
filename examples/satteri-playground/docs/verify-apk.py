#!/usr/bin/env python3
"""Verify the example APK's signature, metadata, alignment, JNI DEX and native exports."""

import argparse
import hashlib
import os
import re
import subprocess
import sys
import tempfile
from pathlib import Path
from zipfile import ZipFile

CLASS = "io.github.dxkbroom.satteri.internal.NativeSatteri"
CLASS_DESCRIPTOR = f"L{CLASS.replace('.', '/')};"
JNI_PREFIX = "Java_" + CLASS.replace(".", "_") + "_"
NATIVE_LIBRARY = "lib/arm64-v8a/libktlib_satteri.so"
PACKAGE = "io.github.dxkbroom.examples.satteri.playground"


def run(command, *, report=True):
    result = subprocess.run(
        [str(part) for part in command], check=True, capture_output=True, encoding="utf-8", errors="replace"
    )
    if result.stderr.strip():
        print(result.stderr.strip(), file=sys.stderr)
    if report:
        print(result.stdout.strip())
    return result.stdout


def expected_methods(descriptor):
    result = {}
    lines = descriptor.read_text().splitlines()
    assert lines.pop(0) == "name\targs"
    for line in lines:
        name, args = line.split("\t")
        # Named JVM static functions use the same camelCase conversion as bindings.
        name = re.sub(r"_([a-z])", lambda m: m[1].upper(), name)
        signature = "".join("[B" if arg in {"input", "options"} else "I" for arg in args.split(","))
        assert name not in result
        result[name] = f"({signature})[B"
    return result


def dex_native_methods(dump):
    native = {}
    inside = False
    name = signature = None
    for line in dump.splitlines():
        class_match = re.match(r"\s*Class descriptor\s*:\s*'([^']+)'", line)
        if class_match:
            inside = class_match[1] == CLASS_DESCRIPTOR
            name = signature = None
            continue
        if not inside:
            continue
        match = re.match(r"\s*name\s*:\s*'([^']+)'", line)
        if match:
            name, signature = match[1], None
        match = re.match(r"\s*type\s*:\s*'([^']+)'", line)
        if match:
            signature = match[1]
        match = re.match(r"\s*access\s*:\s*0x[0-9a-fA-F]+\s*\(([^)]+)\)", line)
        if match and "NATIVE" in match[1].split():
            assert name and signature
            assert "STATIC" in match[1].split(), f"{name} must remain static"
            native[name] = signature
    return native


def verify(apk_path, tools, readelf, expected, directory, version, version_code, expected_cert):
    print(f"\n== {apk_path.name}: {apk_path.stat().st_size:,} bytes ==")
    with apk_path.open("rb") as stream:
        print(f"APK SHA-256: {hashlib.file_digest(stream, 'sha256').hexdigest()}")
    signature = run([tools / "apksigner", "verify", "-Werr", "--verbose", "--print-certs", apk_path])
    assert re.search(r"Signer #1 certificate SHA-256 digest: [0-9a-fA-F]+", signature)
    cert = re.search(r"Signer #1 certificate SHA-256 digest: ([0-9a-fA-F]+)", signature)[1]
    assert re.search(r"^Number of signers: 1$", signature, re.M)
    assert cert.lower() == expected_cert, "APK signer is not the pinned release identity"
    run([tools / "zipalign", "-c", "-P", "16", "4", apk_path], report=False)
    print("zipalign: 16 KiB native page + 4-byte ZIP alignment PASS")
    badging = run([tools / "aapt", "dump", "badging", apk_path], report=False)
    for line in badging.splitlines():
        if line.startswith(("package:", "sdkVersion:", "targetSdkVersion:", "native-code:")):
            print(line)
    assert f"name='{PACKAGE}'" in badging
    assert "application-label:'Satteri Playground'" in badging
    assert re.search(r"^application-icon-\d+:'[^']+'", badging, re.MULTILINE), "Missing launcher icon"
    assert f"versionCode='{version_code}'" in badging and f"versionName='{version}'" in badging
    assert "sdkVersion:'28'" in badging and "targetSdkVersion:'36'" in badging
    assert "compileSdkVersion:'37'" in badging or "compileSdkVersion='37'" in badging
    abi_line = next(line for line in badging.splitlines() if line.startswith("native-code:"))
    assert re.findall(r"'([^']+)'", abi_line) == ["arm64-v8a"], abi_line

    if version_code >= 4:
        manifest = run([tools / "aapt", "dump", "xmltree", apk_path, "AndroidManifest.xml"], report=False)
        assert "android.permission.INTERNET" in manifest
        assert "android.intent.action.SEND" in manifest
        assert "android.intent.category.DEFAULT" in manifest
        assert "text/plain" in manifest
        assert re.search(r"android:launchMode[^=]*=\(type 0x10\)0x1\b", manifest), "Activity must be singleTop"
        assert "android.intent.action.VIEW" not in manifest, "Do not hijack ordinary web links"
        print("Manifest: INTERNET, SEND text/plain DEFAULT, singleTop, no VIEW PASS")

    with ZipFile(apk_path) as archive:
        dex_entries = [entry for entry in archive.infolist() if re.fullmatch(r"classes\d*\.dex", entry.filename)]
        assert dex_entries, "APK has no DEX"
        actual = {}
        for entry in dex_entries:
            dex = directory / entry.filename
            dex.write_bytes(archive.read(entry))
            actual.update(dex_native_methods(run([tools / "dexdump", dex], report=False)))
        assert expected == actual, f"JNI DEX descriptors differ: expected {expected}, found {actual}"
        print(f"DEX: {CLASS} ({len(actual)} exact static native descriptors)")
        for name, descriptor in sorted(actual.items()):
            print(f"  {name}{descriptor}")

        libraries = [entry for entry in archive.infolist() if entry.filename.startswith("lib/") and entry.filename.endswith(".so")]
        for entry in libraries:
            print(f"Native {entry.filename}: {entry.file_size:,} B expanded, {entry.compress_size:,} B compressed")
        library = archive.getinfo(NATIVE_LIBRARY)
        elf = directory / "libktlib_satteri.so"
        elf.write_bytes(archive.read(library))
        print(f"Native Satteri SHA-256: {hashlib.sha256(elf.read_bytes()).hexdigest()}")
        header = run([readelf, "--file-header", elf], report=False)
        assert re.search(r"Machine:\s*AArch64", header), header
        symbols = run([readelf, "--dyn-syms", "--wide", elf], report=False)
        actual_symbols = set(re.findall(r"\b" + re.escape(JNI_PREFIX) + r"([A-Za-z0-9_]+)\b", symbols))
        assert actual_symbols == set(expected), f"JNI ELF symbols differ: {actual_symbols}"
        print(f"ELF: AArch64; {len(actual_symbols)} exact JNI exports PASS")
    return cert


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("apk", type=Path)
    parser.add_argument("--version", required=True)
    parser.add_argument("--version-code", type=int, required=True)
    parser.add_argument("--certificate-file", type=Path, required=True)
    parser.add_argument("--sdk", type=Path, default=os.environ.get("ANDROID_HOME"))
    parser.add_argument("--ndk", type=Path, default=os.environ.get("ANDROID_NDK_HOME"))
    repo = Path(__file__).resolve().parents[3]
    parser.add_argument("--operations", type=Path, default=repo / "modules/satteri/rust/operations.tsv")
    args = parser.parse_args()
    assert args.sdk and args.ndk, "Set ANDROID_HOME and ANDROID_NDK_HOME or pass --sdk/--ndk"
    expected_cert = args.certificate_file.read_text().strip()
    assert re.fullmatch(r"[0-9a-f]{64}", expected_cert), "Invalid or unprovisioned pinned certificate"
    tools = args.sdk / "build-tools/36.0.0"
    readelf = args.ndk / "toolchains/llvm/prebuilt/linux-x86_64/bin/llvm-readelf"
    expected = expected_methods(args.operations)
    with tempfile.TemporaryDirectory(prefix="ktlib-apk-verification-") as temp:
        verify(args.apk, tools, readelf, expected, Path(temp), args.version, args.version_code, expected_cert)
    print(f"\nPASS: signed, aligned, version {args.version}, ARM64, all {len(expected)} JNI methods and exports.")
    print("Static artifact verification only; device launch not tested.")


if __name__ == "__main__":
    main()
