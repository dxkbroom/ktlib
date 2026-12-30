# Releasing ktlib

This guide covers validation and both Android Playground release routes. The
published application ID is `io.github.dxkbroom.examples.satteri.playground`.
Keep the permanent signing certificate and application ID unchanged so later
APK releases update in place.

## CI tiers

| Event | What runs |
| --- | --- |
| Push to main | Canonical Kotlin/Gradle (Spotless/ktfmt), owned Rust (rustfmt) and Markdown (rumdl) format checks. |
| Pull request | Same format checks plus real affected Kotlin Detekt, Rust Clippy, Markdown lint and relevant host TestBalloon, Cargo and JNI tests. |
| Manual full validation | All formatting, lint, maintained platform tests, release contracts, optimized unsigned APK and disposable signing verification. No permanent secrets or release. |
| Automated release tag | The same full validation on the exact tagged commit before unsigned artifact upload; protected main-only signing and publication afterwards. |

Markdown changes trigger CI. Superseded regular runs cancel automatically. The main and PR tiers intentionally use
canonical tools rather than substituting lightweight lookalikes. Job safety limits allow cold Gradle and Rust cache
misses; queue time is controlled by GitHub and is not part of the execution timeout. Inspect actual run wall time,
cache state and job duration rather than assuming a fixed runtime. No nightly job is scheduled.

The same Mise tasks run locally, in HK and in CI:

```sh
mise run fmt        # actually format files
mise run fmt:check  # read-only Kotlin/Gradle, Rust and Markdown format checks
mise run lint       # real Detekt, Clippy and rumdl
mise run test       # full maintained tests on demand
```

The affected PR lane follows production dependency edges and includes relevant host tests. Shared build and lint
configuration changes conservatively use the full host scope. The full release gate still covers browser/Wasm,
Linux native and Android packaging, Python release trust contracts, warning/error checks and disposable signing.
Apple device builds require Apple tooling; Linux CI does not claim iOS verification.

Run full validation from Actions → CI → Run workflow → `full`, or with gh:

```sh
gh workflow run ci.yml --ref main -f mode=full --repo dxkbroom/ktlib
gh run list --workflow ci.yml --event workflow_dispatch --repo dxkbroom/ktlib
gh run watch RUN_ID --exit-status --repo dxkbroom/ktlib
```

Select the intended branch/ref, and verify the run's actual head SHA; a
successful run of a different commit is not release evidence. `mode=fast` is
also available for an explicit format-only check. Neither publishes a release.

## 1. Prepare a version

Choose the next stable version. The Android launcher build file,
`examples/satteri-playground/androidApp/build.gradle.kts`, must contain the
matching `versionName` and a strictly greater `versionCode` than every prior
Playground release. Keep the package ID, ARM64 target and pinned certificate.
Make release notes covering the entire delta since the previous release.

| Release mode | Tag and notes filename |
|---|---|
| Automated CI (preferred) | `satteri-playground-vX.Y.Z`, `docs/releases/satteri-playground-vX.Y.Z.md` |
| Deliberate manual publication | `satteri-playground-manual-vX.Y.Z`, `docs/releases/satteri-playground-manual-vX.Y.Z.md` |

Both names share one monotonically increasing version/versionCode sequence:
you cannot publish the same version via both routes. The manual-only prefix
does not trigger the automatic package workflow, avoiding a race with local
publication. Commit the version and matching notes through a normal reviewed
PR to main. Never force-move or reuse an existing release tag.

## 2. Automated CI release (preferred)

After the version commit is on main, optionally run the manual full validation
above for early feedback. The tag build will independently run the full gate
on the exact release commit, even when ordinary main CI was only fast.

From your clean clone, fetch and inspect the trusted main revision:

```sh
git fetch origin main --tags
VERSION=X.Y.Z
TAG="satteri-playground-v$VERSION"
SHA=$(git rev-parse origin/main)
git log -1 --oneline "$SHA"
git show "$SHA:docs/releases/$TAG.md"
test -z "$(git ls-remote --tags origin "refs/tags/$TAG" "refs/tags/$TAG^{}")"
git tag -a "$TAG" "$SHA" -m "Satteri Playground $VERSION"
check=$(mktemp -d)
git worktree add --detach "$check/source" "$SHA"
(cd "$check/source" && python3 scripts/ci/release_contract.py --mode auto \
  --sha "$SHA" --tag "$TAG" --output "$check/release.env" \
  --notes "$check/release-notes.md" --operations "$check/operations.tsv")
git worktree remove "$check/source"
rm -rf -- "$check"
git push origin "refs/tags/$TAG"
```

The secretless package job verifies the real tag, main ancestry, increasing
versionCode, and matching notes, runs `scripts/ci/full-check.sh`, and uploads
only the unsigned optimized APK. The second workflow executes trusted main
code, validates the exact upstream run and tag, signs using the restricted
`satteri-release` environment, checks the public certificate, verifies APK
identity/JNI/alignment, and publishes the signed APK plus `SHA256SUMS` using
the tag's Markdown notes.

```sh
gh run list --workflow satteri-android-build.yml --repo dxkbroom/ktlib
gh run watch PACKAGE_RUN_ID --exit-status --repo dxkbroom/ktlib
gh run list --workflow satteri-android-release.yml --repo dxkbroom/ktlib
gh run watch PUBLISH_RUN_ID --exit-status --repo dxkbroom/ktlib
gh release view "$TAG" --repo dxkbroom/ktlib
```

Download the actual published asset and its checksum to a fresh directory:

```sh
out=$(mktemp -d)
gh release download "$TAG" --repo dxkbroom/ktlib --dir "$out" \
  --pattern "$TAG-arm64.apk" --pattern SHA256SUMS
(cd "$out" && sha256sum -c SHA256SUMS)
```

Inspect both workflow conclusions and logs, and confirm the release is not a
draft and has the expected APK. If a tag build fails, do not bypass validation
or rewrite the tag. A transient failure can be rerun for that same immutable
tag; a source fix requires a new reviewed version. If publication fails after
the build, investigate the protected signing job before retrying.

## 3. Deliberate manual release

Use this only when intentionally building and publishing yourself. Use the
manual-only tag and corresponding notes from section 1. Do not run this
procedure against an automatic tag or while another release is running.

The commands below assume Linux x86_64, the development tools in
[CONTRIBUTING.md](CONTRIBUTING.md) (JDK17, Node24, Rust1.99, pinned Android SDK/
NDK, Chrome/Chromium for browser tests), an authorized GitHub CLI session, and
your already-established encrypted signing backup. Use your own values for
the SDK, age identity and backup paths.

From a clean clone, create a detached worktree for the exact reviewed main
commit. Nothing needs to change in your usual working directory:

```sh
git fetch origin main --tags
VERSION=X.Y.Z
TAG="satteri-playground-manual-v$VERSION"
SHA=$(git rev-parse origin/main)
test -z "$(git ls-remote --tags origin "refs/tags/$TAG" "refs/tags/$TAG^{}")"
git tag -a "$TAG" "$SHA" -m "Satteri Playground $VERSION (manual)"
work=$(mktemp -d)
git worktree add --detach "$work/source" "$SHA"
cd "$work/source"
python3 scripts/ci/release_contract.py --mode manual --sha "$SHA" --tag "$TAG" \
  --output "$work/release.env" --notes "$work/release-notes.md" \
  --operations "$work/operations.tsv"
. "$work/release.env"
```

The contract output contains only validated tag, version, versionCode and
commit (no credentials). Install tools and validate the exact source
**before** loading any permanent signing key:

```sh
mise install
export ANDROID_HOME=/path/to/android-sdk
export RUNNER_TEMP="$work"
scripts/ci/setup-android.sh
export ANDROID_NDK_HOME="$ANDROID_HOME/ndk/29.0.14206865"
export CHROME_BIN="$(command -v chromium || command -v google-chrome)"
unset SATTERI_RELEASE_KEYSTORE_BASE64 SATTERI_RELEASE_KEYSTORE_PASSWORD
mise x -- scripts/ci/full-check.sh
```

Stop if any test, formatting, warning gate or signing smoke fails. The exact
tested unsigned APK is
`examples/satteri-playground/androidApp/build/outputs/apk/release/androidApp-release-unsigned.apk`.
Do not rebuild it after validation. The disposable signing test is never a
distribution APK.

Recover the permanent PKCS12 **locally**, in a short-lived private directory,
only for signing. The backup and age identity remain on your machine:

```sh
mkdir -p "$work/out"
(
  set -euo pipefail
  set +x
  umask 077
  private=$(mktemp -d)
  trap 'rm -rf -- "$private"' EXIT
  age --decrypt -i /path/to/private-age-identity /path/to/ktlib-satteri-release.tar.age |
    tar -x -C "$private"
  export SATTERI_RELEASE_KEYSTORE_BASE64
  SATTERI_RELEASE_KEYSTORE_BASE64=$(base64 -w0 "$private/release.p12")
  export SATTERI_RELEASE_KEYSTORE_PASSWORD
  SATTERI_RELEASE_KEYSTORE_PASSWORD=$(tr -d '\r\n' < "$private/password.txt")
  mise x -- scripts/ci/sign-android.sh \
    examples/satteri-playground/androidApp/build/outputs/apk/release/androidApp-release-unsigned.apk \
    "$work/out/$TAG-arm64.apk" config/android/satteri-playground-release.sha256
)
mise x -- python3 examples/satteri-playground/docs/verify-apk.py "$work/out/$TAG-arm64.apk" \
  --version "$version" --version-code "$version_code" \
  --certificate-file config/android/satteri-playground-release.sha256 \
  --operations "$work/operations.tsv"
(cd "$work/out" && sha256sum "$TAG-arm64.apk" > SHA256SUMS)
```

The signing script refuses missing/mismatched credentials or a pre-signed
input; the verifier treats signature warnings as failures. The temporary
private copy is removed when the subshell exits. Never print passwords or
base64 keystore values, use shell tracing, commit keys, or upload private
material.

Before publishing, fetch the current tags/main and re-check the same immutable
commit and version sequence. Push the local manual tag once without force:

```sh
git fetch origin main --tags
python3 scripts/ci/release_contract.py --mode manual --sha "$SHA" --tag "$TAG" \
  --output "$work/release.env" --notes "$work/release-notes.md" \
  --operations "$work/operations.tsv"
git push origin "refs/tags/$TAG"
test "$(gh api "repos/dxkbroom/ktlib/commits/$TAG" --jq .sha)" = "$SHA"
gh release create "$TAG" "$work/out/$TAG-arm64.apk" "$work/out/SHA256SUMS" \
  --verify-tag --title "Satteri Playground $VERSION" \
  --notes-file "$work/release-notes.md" --repo dxkbroom/ktlib
```

Download and check the published assets exactly as above. The manual prefix
does not run automated publication, so no workflow disabling, cancellation
or duplicate upload is required. If upload fails after tag creation, inspect
the existing release before retrying; never rewrite the tag or overwrite
published assets silently. Remove the temporary worktree and artifacts once
finished (retain your offline encrypted backup).

## 4. Signing identity and recovery

The public certificate is pinned in
[config/android/satteri-playground-release.sha256](config/android/satteri-playground-release.sha256).
The CI environment is restricted to main; permanent key/password secrets are
not accessible to PRs or tag-build jobs. The first transition from the old
debug-signed APK required one reinstall; the established release identity
must not be regenerated for later releases.

For encrypted owner backup, exact certificate recovery and securely restoring
GitHub environment secrets, see
[Android signing boundary and recovery](docs/releasing-android.md).
The private age identity stays on your machine; only the encrypted backup is
portable. Verify the recovered certificate against the pin before restoring
secrets. No private key enters Git or release assets.
