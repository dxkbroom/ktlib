"""One quality command surface for local tasks, HK and GitHub Actions."""

import argparse
import os
import shlex
import subprocess
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
RUST = "modules/satteri/rust/Cargo.toml"
RUST_SMOKE = "smoke-consumer/rust-plugin/rust/Cargo.toml"
RUST_LUMIS = "modules/lumis/rust/Cargo.toml"
RUST_NIEVE = "modules/lumis-nieve/rust/Cargo.toml"
RUST_CRATES = (RUST, RUST_SMOKE, RUST_LUMIS, RUST_NIEVE)
CORE = ":modules:satteri"
COMPOSE = ":modules:satteri-compose"
PLAY = ":examples:satteri-playground"
APP = PLAY + ":androidApp"
UIKIT = ":modules:uikit"
LUMIS = ":modules:lumis"
NIEVE = ":modules:lumis-nieve"
CODE = ":modules:code-compose"
EXPLORER = ":modules:code-explorer"
DIFF = ":modules:diff-review"
SATTERI_CODE = ":modules:satteri-code"
CODE_PLAY = ":examples:code-playground"
CODE_APP = CODE_PLAY + ":androidApp"
GALLERY = ":examples:uikit-gallery"
GALLERY_APP = GALLERY + ":androidApp"
RULES = ":tooling:lint-rules"
ADAPTER = ":tooling:detekt-testballoon"
PROJECTS = (CORE, COMPOSE, PLAY, APP, UIKIT, LUMIS, NIEVE, CODE, EXPLORER, DIFF, SATTERI_CODE, CODE_PLAY, CODE_APP, GALLERY, GALLERY_APP, RULES, ADAPTER)
ANDROID_PROJECTS = (CORE, COMPOSE, PLAY, APP, UIKIT, LUMIS, NIEVE, CODE, EXPLORER, DIFF, SATTERI_CODE, CODE_PLAY, CODE_APP, GALLERY, GALLERY_APP)
FULL_TESTS = (
    f"{DIFF}:jvmTest", f"{DIFF}:testAndroidHostTest", f"{DIFF}:wasmJsBrowserTest",
    f"{EXPLORER}:jvmTest", f"{EXPLORER}:testAndroidHostTest", f"{EXPLORER}:wasmJsBrowserTest",
    f"{CODE}:jvmTest", f"{CODE}:testAndroidHostTest", f"{CODE}:wasmJsBrowserTest",
    f"{SATTERI_CODE}:jvmTest", f"{SATTERI_CODE}:testAndroidHostTest", f"{SATTERI_CODE}:wasmJsBrowserTest",
    f"{CODE_PLAY}:desktopTest", f"{CODE_PLAY}:testAndroidHostTest", f"{CODE_APP}:testDebugUnitTest",
    f"{NIEVE}:jvmTest", f"{NIEVE}:testAndroidHostTest", f"{NIEVE}:jsNodeTest", f"{NIEVE}:wasmJsNodeTest", f"{NIEVE}:linuxX64Test",
    f"{LUMIS}:jvmTest", f"{LUMIS}:testAndroidHostTest", f"{LUMIS}:jsNodeTest", f"{LUMIS}:wasmJsNodeTest", f"{LUMIS}:linuxX64Test",
    f"{CORE}:jvmTest", f"{CORE}:jsNodeTest", f"{CORE}:wasmJsNodeTest",
    f"{CORE}:linuxX64Test", f"{CORE}:testAndroidHostTest", f"{COMPOSE}:jvmTest",
    f"{COMPOSE}:testAndroidHostTest", f"{COMPOSE}:wasmJsBrowserTest", f"{PLAY}:desktopTest",
    f"{PLAY}:testAndroidHostTest", f"{PLAY}:wasmJsBrowserTest", f"{APP}:testDebugUnitTest",
    f"{UIKIT}:jvmTest", f"{UIKIT}:testAndroidHostTest", f"{UIKIT}:wasmJsBrowserTest",
    f"{GALLERY}:desktopTest", f"{GALLERY}:testAndroidHostTest", f"{GALLERY}:wasmJsBrowserTest",
    f"{GALLERY_APP}:testDebugUnitTest", f"{RULES}:test", f"{ADAPTER}:test",
    ":tooling:lint-fixtures:verifySemanticLint", ":rust-kmp:test",
)


def run(*command):
    print("+ " + shlex.join(command), flush=True)
    subprocess.run(command, cwd=ROOT, check=True)


def gradle(*tasks):
    if tasks:
        run("./gradlew", "--console=plain", "--warning-mode=fail", *dict.fromkeys(tasks))


def git_paths(base, head, merge_base=True):
    ancestor = subprocess.check_output(["git", "merge-base", base, head], cwd=ROOT, text=True).strip() if merge_base else base
    output = subprocess.check_output(
        ["git", "diff", "--name-only", "--no-renames", "-z", ancestor, head], cwd=ROOT,
    )
    return [path.decode() for path in output.split(b"\0") if path]



def push_paths(lines):
    """Use Git's pre-push refs, including deleted files and new branches."""
    refs = [line.split() for line in lines if line.strip()]
    if not refs:
        return tracked_paths()
    head = subprocess.check_output(["git", "rev-parse", "HEAD"], cwd=ROOT, text=True).strip()
    paths = set()
    for ref in refs:
        if len(ref) != 4:
            raise ValueError("Malformed pre-push ref record")
        local_ref, local_sha, remote_ref, remote_sha = ref
        if not local_sha.strip("0") or local_ref.startswith("refs/tags/"):
            continue
        if local_sha != head:
            raise ValueError(f"Push {local_ref} from its checkout so lint checks the actual pushed source")
        if subprocess.check_output(["git", "status", "--porcelain", "--untracked-files=normal"], cwd=ROOT):
            raise ValueError("Pre-push needs the checked-out commit; commit or temporarily stash local edits first")
        if not remote_sha.strip("0"):
            main = subprocess.run(["git", "rev-parse", "--verify", "origin/main"], cwd=ROOT, capture_output=True, text=True)
            if main.returncode:
                paths.update(tracked_paths())
            else:
                paths.update(git_paths(main.stdout.strip(), local_sha))
        else:
            exists = subprocess.run(["git", "cat-file", "-e", f"{remote_sha}^{{commit}}"], cwd=ROOT, capture_output=True)
            if exists.returncode:
                paths.update(tracked_paths())
            else:
                paths.update(git_paths(remote_sha, local_sha, merge_base=False))
    return sorted(paths)


def tracked_paths():
    output = subprocess.check_output(["git", "ls-files", "-z"], cwd=ROOT)
    return [path.decode() for path in output.split(b"\0") if path]


def scope(paths):
    """Conservative affected-project closure. Markdown-only edits never build Kotlin/Rust."""
    projects = set()
    android = set()
    rust = markdown = tooling = False
    for path in paths:
        path = path.removeprefix("./")
        if path.endswith(".md"):
            markdown = True
        elif path == ".rumdl.toml":
            markdown = True
        elif path.startswith(("modules/satteri/rust/", "smoke-consumer/rust-plugin/rust/")):
            rust = True
            projects.update((CORE, COMPOSE, SATTERI_CODE, PLAY, APP))
            android.update((CORE, COMPOSE, SATTERI_CODE, PLAY, APP))
        elif path.startswith("modules/satteri/"):
            projects.add(CORE)
            if "/src/" not in path or "Test/" not in path and "/test/" not in path:
                projects.update((COMPOSE, SATTERI_CODE, PLAY, APP))
            if "/android" in path.lower() or "/src/common" in path.lower() or "/src/" not in path:
                android.update((CORE, COMPOSE, SATTERI_CODE, PLAY, APP))
        elif path.startswith("modules/satteri-compose/"):
            projects.add(COMPOSE)
            if "/src/" not in path or "Test/" not in path and "/test/" not in path:
                projects.update((SATTERI_CODE, PLAY, APP))
            if "/android" in path.lower() or "/src/common" in path.lower() or "/src/" not in path:
                android.update((COMPOSE, SATTERI_CODE, PLAY, APP))
        elif path.startswith("examples/satteri-playground/androidApp/"):
            projects.add(APP)
            android.add(APP)
        elif path.startswith("examples/satteri-playground/"):
            projects.add(PLAY)
            if "/android" in path.lower() or "/src/common" in path.lower() or "/src/" not in path:
                projects.add(APP)
                android.update((PLAY, APP))
        elif path.startswith("modules/lumis/"):
            projects.update((LUMIS, NIEVE, CODE, EXPLORER, DIFF, SATTERI_CODE, CODE_PLAY, CODE_APP, PLAY, APP))
            android.update((LUMIS, NIEVE, CODE, EXPLORER, DIFF, SATTERI_CODE, CODE_PLAY, CODE_APP, PLAY, APP))
            rust = rust or path.startswith("modules/lumis/rust/")
        elif path.startswith("modules/lumis-nieve/"):
            projects.update((NIEVE, CODE_PLAY, CODE_APP))
            android.update((NIEVE, CODE_PLAY, CODE_APP))
            rust = rust or path.startswith(("modules/lumis-nieve/rust/", "modules/lumis-nieve/grammar/", "modules/lumis-nieve/queries/"))
        elif path.startswith("modules/code-compose/"):
            projects.update((CODE, EXPLORER, DIFF, SATTERI_CODE, CODE_PLAY, CODE_APP, PLAY, APP))
            android.update((CODE, EXPLORER, DIFF, SATTERI_CODE, CODE_PLAY, CODE_APP, PLAY, APP))
        elif path.startswith("modules/code-explorer/"):
            projects.update((EXPLORER, CODE_PLAY, CODE_APP))
            android.update((EXPLORER, CODE_PLAY, CODE_APP))
        elif path.startswith("modules/diff-review/"):
            projects.update((DIFF, CODE_PLAY, CODE_APP))
            android.update((DIFF, CODE_PLAY, CODE_APP))
        elif path.startswith("modules/satteri-code/"):
            projects.update((SATTERI_CODE, PLAY, APP))
            android.update((SATTERI_CODE, PLAY, APP))
        elif path.startswith("examples/code-playground/androidApp/"):
            projects.add(CODE_APP)
            android.add(CODE_APP)
        elif path.startswith("examples/code-playground/"):
            projects.update((CODE_PLAY, CODE_APP))
            android.update((CODE_PLAY, CODE_APP))
        elif path.startswith("modules/uikit/"):
            projects.add(UIKIT)
            if "/src/" not in path or "Test/" not in path and "/test/" not in path:
                projects.update((COMPOSE, PLAY, APP, GALLERY, GALLERY_APP, CODE, EXPLORER, DIFF, SATTERI_CODE, CODE_PLAY, CODE_APP))
            if "/android" in path.lower() or "/src/common" in path.lower() or "/src/" not in path:
                android.update((UIKIT, COMPOSE, PLAY, APP, GALLERY, GALLERY_APP, CODE, EXPLORER, DIFF, SATTERI_CODE, CODE_PLAY, CODE_APP))
        elif path.startswith("examples/uikit-gallery/androidApp/"):
            projects.add(GALLERY_APP)
            android.add(GALLERY_APP)
        elif path.startswith("examples/uikit-gallery/"):
            projects.add(GALLERY)
            if "/android" in path.lower() or "/src/common" in path.lower() or "/src/" not in path:
                projects.add(GALLERY_APP)
                android.update((GALLERY, GALLERY_APP))
        elif path.startswith(("tooling/", "config/detekt/", "smoke-consumer/")):
            projects.update(PROJECTS)
            android.update(ANDROID_PROJECTS)
            tooling = True
        elif path.startswith((".github/", "scripts/", "gradle/", "config/")) or path in {"mise.toml", "tasks.toml", "hk.pkl", "gradlew", "gradle.properties", "build.gradle.kts", "settings.gradle.kts"}:
            projects.update(PROJECTS)
            android.update(ANDROID_PROJECTS)
            rust = markdown = tooling = True
        elif path == "LICENSE" or path.startswith("docs/"):
            continue
        else:
            projects.update(PROJECTS)
            android.update(ANDROID_PROJECTS)
            rust = tooling = True
    return projects, android, rust, markdown, tooling


def project_tasks(projects, android, tooling, lint, test):
    tasks = []
    for project in PROJECTS:
        if project not in projects:
            continue
        if lint:
            tasks.append(f"{project}:detekt")
            if project in (APP, GALLERY_APP, CODE_APP):
                tasks.append(f"{project}:detektDebug")
            elif project in (RULES, ADAPTER):
                tasks.extend((f"{project}:detektMain", f"{project}:detektTest"))
            else:
                suffix = "Desktop" if project in (PLAY, GALLERY, CODE_PLAY) else "Jvm"
                tasks.extend((f"{project}:detektMain{suffix}", f"{project}:detektTest{suffix}"))
                if project in android:
                    tasks.extend((f"{project}:detektMainAndroid", f"{project}:detektHostTestAndroid"))
        if test:
            if project in (APP, GALLERY_APP, CODE_APP):
                tasks.append(f"{project}:testDebugUnitTest")
                if project in (GALLERY_APP, CODE_APP):
                    tasks.append(f"{project}:assemblePreview")
            elif project in (RULES, ADAPTER):
                tasks.append(f"{project}:test")
            else:
                tasks.append(f"{project}:{'desktopTest' if project in (PLAY, GALLERY, CODE_PLAY) else 'jvmTest'}")
                if project in android:
                    tasks.append(f"{project}:testAndroidHostTest")
                if project in (LUMIS, NIEVE):
                    tasks.extend((f"{project}:jsNodeTest", f"{project}:wasmJsNodeTest"))
                if project in (UIKIT, GALLERY, CODE, EXPLORER, DIFF, SATTERI_CODE, CODE_PLAY):
                    tasks.append(f"{project}:compileKotlinWasmJs")
    if tooling and test:
        tasks.extend((":tooling:lint-fixtures:verifySemanticLint", ":rust-kmp:test"))
    return tasks


def rust_environment():
    os.environ.setdefault("CARGO_TARGET_DIR", str(ROOT / "build/ci/cargo-host"))
    os.environ.setdefault("CARGO_PROFILE_DEV_DEBUG", "0")
    os.environ.setdefault("CARGO_PROFILE_TEST_DEBUG", "0")


def rust_lint():
    rust_environment()
    for crate in RUST_CRATES:
        run("cargo", "clippy", "--manifest-path", crate, "--locked", "--features", "jni", "--all-targets", "--", "-D", "warnings")


def rust_test():
    rust_environment()
    run("scripts/ci/native-check.sh")
    for crate in (RUST_SMOKE, RUST_LUMIS, RUST_NIEVE):
        run("cargo", "test", "--manifest-path", crate, "--locked", "--features", "jni")


def format_files(mode, language, paths):
    check = mode == "check"
    if language == "kotlin":
        if paths:
            if check:
                raise ValueError("Scoped Kotlin formatting is only supported in apply mode")
            files = [str((ROOT / path).resolve()) for path in paths if (ROOT / path).is_file()]
            if any("," in file for file in files):
                raise ValueError("Spotless IDE hook cannot represent commas in paths")
            if files:
                gradle("spotlessApply", "-PspotlessIdeHook=" + ",".join(files))
        else:
            gradle("spotlessCheck" if check else "spotlessApply")
    elif language == "rust":
        if paths:
            files = [path for path in paths if path.endswith(".rs") and (ROOT / path).is_file()]
            if files:
                run("rustfmt", "--edition", "2024", "--config", "skip_children=true", *(["--check"] if check else []), *files)
        else:
            for crate in RUST_CRATES:
                run("cargo", "fmt", "--manifest-path", crate, "--all", *(["--", "--check"] if check else []))
    elif language == "markdown":
        run("rumdl", "fmt", *(["--check"] if check else []), *(paths or ["."]))
    else:
        raise ValueError("Choose kotlin, rust or markdown")


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("mode", choices=("format", "check", "lint", "test", "pr"))
    parser.add_argument("--affected", action="store_true")
    parser.add_argument("--release", action="store_true")
    parser.add_argument("--base")
    parser.add_argument("--from-push", action="store_true")
    parser.add_argument("--head", default="HEAD")
    parser.add_argument("paths", nargs="*")
    args = parser.parse_intermixed_args()
    if args.mode in ("format", "check"):
        if not args.paths:
            parser.error("Specify a language")
        format_files(args.mode, args.paths[0], args.paths[1:])
        return
    if args.mode == "lint" and args.paths and args.paths[0] == "markdown" and not args.affected:
        run("rumdl", "check", *(args.paths[1:] or ["."]))
        return
    lint = args.mode in ("lint", "pr")
    test = args.mode in ("test", "pr")
    if args.affected:
        paths = push_paths(sys.stdin) if args.from_push else git_paths(args.base, args.head) if args.base else args.paths
        if not paths:
            print("No affected paths; nothing to run.")
            return
        projects, android, rust, markdown, tooling = scope(paths)
        gradle(*project_tasks(projects, android, tooling, lint, test))
        if test and GALLERY_APP in projects:
            run("python3", "scripts/ci/verify-uikit-apk.py", "examples/uikit-gallery/androidApp/build/outputs/apk/preview/androidApp-preview.apk")
    else:
        rust = markdown = True
        gradle(*(("syntaxLint", "semanticLint") if lint else ()), *(FULL_TESTS if test else ()), *((f"{PLAY}:wasmJsBrowserDevelopmentWebpack", f"{APP}:assembleRelease", f"{GALLERY}:wasmJsBrowserDevelopmentWebpack", f"{GALLERY_APP}:assemblePreview", f"{CODE_PLAY}:wasmJsBrowserDevelopmentWebpack", f"{CODE_APP}:assemblePreview") if args.release else ()))
        if args.release:
            run("python3", "scripts/ci/verify-uikit-apk.py", "examples/uikit-gallery/androidApp/build/outputs/apk/preview/androidApp-preview.apk")
    if lint and rust:
        rust_lint()
    if lint and markdown:
        run("rumdl", "check", ".")
    if test and rust:
        rust_test()


if __name__ == "__main__":
    try:
        main()
    except (ValueError, subprocess.CalledProcessError) as error:
        print(error, file=sys.stderr)
        raise SystemExit(1) from error
