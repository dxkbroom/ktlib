# Satteri Playground Android releases

The permanent signing identity is **not** the development debug key. The
application ID remains `io.github.dxkbroom.examples.satteri.playground`;
the first permanent-key release requires a one-time reinstall of a previously
debug-signed APK. Preserve any local data you need before changing signing
identities. Later releases signed by the same permanent key can update in place.

## CI and release boundaries

- [CI](../.github/workflows/ci.yml) runs format/lint, tests, the optimized
  unsigned ARM64 Android build, and a real disposable-key signing test. It
  never receives permanent signing secrets. Gradle warning mode and an explicit
  diagnostic gate fail on compiler, npm, webpack, Android toolchain and other
  actionable build warnings that Gradle does not treat as errors.
  The deliberately invalid semantic lint fixture still generates its complete
  checked report and enforces exactly the expected findings; duplicate console
  rendering of those negative-test findings is disabled only for that fixture.
- A stable `satteri-playground-vMAJOR.MINOR.PATCH` tag on main starts a
  [secretless package build](../.github/workflows/satteri-android-build.yml).
  VersionName must match the tag; versionCode must increase; notes must exist.
  The immutable 0.2.1 tag predates the launcher directory rename, so its
  actual tagged metadata is read from the original path when checking history.
  The only uploaded artifact is the optimized unsigned APK.
- A second [publication workflow](../.github/workflows/satteri-android-release.yml)
  runs on the default branch after that build. It verifies the run belongs to
  this repository, was a tag push, matches an actual tag in trusted main
  history, and has exactly one expected artifact. It does not execute code
  extracted from an artifact or pass signing secrets into Gradle.
- Configure GitHub environment `satteri-release` with deployment branch
  **main only**, no tag rules. Restrict creation/update/deletion of stable
  release tags to trusted maintainers in repository rules. Do not add
  signing secrets at repository scope or make this environment available to
  feature branches, pull requests or forks.

The production signing step accepts exactly the certificate pinned in
[config/android/satteri-playground-release.sha256](../config/android/satteri-playground-release.sha256).
It fails for missing credentials, a mismatched certificate, an already-signed
input, invalid signature or alignment. The final verifier checks the
application ID, stable version, Android SDK/ABI, manifest, and JNI DEX/ELF
contract. Publication creates the release from the tag's Markdown notes and
attaches a signed APK and `SHA256SUMS`. It does not overwrite existing releases.

## Owner's offline key backup

The dedicated permanent PKCS12 is encrypted with a unique random password.
Both the key and password must survive a workspace reset. Keep an independently
encrypted offline backup; never commit keys or passwords, put them in CI
artifacts, or paste them into chat or command-line arguments.

Use [age](https://github.com/FiloSottile/age) v1.4.0 or later, which supports
post-quantum hybrid recipients by default. On your own machine,
generate your recovery identity and retain it in a secure offline location:

```sh
umask 077
mkdir -p ~/.config/age
age-keygen -o ~/.config/age/ktlib-release.key
age-keygen -y ~/.config/age/ktlib-release.key
```

Share **only** the printed public recipient (`age1...`) with the signer
operator. Never share the file containing the private age identity. The
operator encrypts the recovery tar containing `release.p12` and
`password.txt` to that recipient. Download the encrypted `.tar.age` backup
and retain it separately from your private age identity. Verify that it opens
on your own machine before allowing the operator's temporary recovery copy to
be discarded.

Recover into a private directory on a trusted machine:

```sh
umask 077
mkdir -m 700 ktlib-release-recovery
age --decrypt -i ~/.config/age/ktlib-release.key ktlib-satteri-release.tar.age |
  tar -x -C ktlib-release-recovery
```

Recover the public certificate fingerprint without displaying the password:

```sh
export SATTERI_RELEASE_KEYSTORE_PASSWORD=$(cat ktlib-release-recovery/password.txt)
keytool -exportcert -storetype PKCS12 -keystore ktlib-release-recovery/release.p12 \
  -alias satteri-playground -storepass:env SATTERI_RELEASE_KEYSTORE_PASSWORD |
  sha256sum
unset SATTERI_RELEASE_KEYSTORE_PASSWORD
```

Compare it with the pinned certificate before restoring GitHub environment
secrets. From an authorized GitHub CLI session:

```sh
base64 -w0 ktlib-release-recovery/release.p12 |
  gh secret set SATTERI_RELEASE_KEYSTORE_BASE64 --repo dxkbroom/ktlib --env satteri-release
tr -d '\r\n' < ktlib-release-recovery/password.txt |
  gh secret set SATTERI_RELEASE_KEYSTORE_PASSWORD --repo dxkbroom/ktlib --env satteri-release
```

Never regenerate the key for a subsequent version. A new certificate makes
Android refuse in-place updates. The backup is intentional disaster recovery,
not a general-access artifact.

## Create a release

After a green CI run on trusted main, increment the versionName and versionCode
in the Android launcher Gradle file; write
`docs/releases/satteri-playground-v<VERSION>.md`. Commit and review normally.
Create the matching tag only on the authorized main revision. The two
workflows handle the rest. Confirm both workflows succeed, the release asset
exists, and its downloaded SHA-256 matches the checksum asset.

For local verification, build the unsigned optimized APK and run the same
disposable-key signing smoke as CI:

```sh
./gradlew :examples:satteri-playground:androidApp:assembleRelease
scripts/ci/test-signing.sh
```

The smoke test creates and destroys its own key. It is not a release and must
not be distributed. A release is produced only with the pinned permanent
identity in the restricted environment.
