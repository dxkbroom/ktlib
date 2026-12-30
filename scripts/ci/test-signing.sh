#!/usr/bin/env bash
set -euo pipefail
umask 077
work=$(mktemp -d)
trap 'rm -rf -- "$work"' EXIT
: "${ANDROID_HOME:?Android SDK required}"
: "${ANDROID_NDK_HOME:?Android NDK required}"
unsigned=examples/satteri-playground/androidApp/build/outputs/apk/release/androidApp-release-unsigned.apk
gradle=examples/satteri-playground/androidApp/build.gradle.kts
version=$(sed -n 's/^[[:space:]]*versionName = "\([0-9.]*\)"$/\1/p' "$gradle")
code=$(sed -n 's/^[[:space:]]*versionCode = \([0-9]*\)$/\1/p' "$gradle")
export SATTERI_RELEASE_KEYSTORE_PASSWORD
SATTERI_RELEASE_KEYSTORE_PASSWORD=$(openssl rand -hex 32)
keytool -genkeypair -alias satteri-playground -keyalg RSA -keysize 2048 -validity 2 \
  -dname 'CN=Disposable CI signing test' -storetype PKCS12 -keystore "$work/test.p12" \
  -storepass:env SATTERI_RELEASE_KEYSTORE_PASSWORD -keypass:env SATTERI_RELEASE_KEYSTORE_PASSWORD >/dev/null 2>&1
keytool -exportcert -alias satteri-playground -storetype PKCS12 -keystore "$work/test.p12" \
  -storepass:env SATTERI_RELEASE_KEYSTORE_PASSWORD | sha256sum | cut -d ' ' -f 1 > "$work/cert.sha256"
export SATTERI_RELEASE_KEYSTORE_BASE64
SATTERI_RELEASE_KEYSTORE_BASE64=$(base64 -w0 "$work/test.p12")
printf '%064d\n' 0 > "$work/wrong.sha256"
if env -u SATTERI_RELEASE_KEYSTORE_BASE64 -u SATTERI_RELEASE_KEYSTORE_PASSWORD \
  scripts/ci/sign-android.sh "$unsigned" "$work/missing.apk" "$work/cert.sha256" >/dev/null 2>&1; then
  echo 'Missing secrets were accepted' >&2
  exit 1
fi
test ! -e "$work/missing.apk"
if scripts/ci/sign-android.sh "$unsigned" "$work/wrong.apk" "$work/wrong.sha256" >/dev/null 2>&1; then
  echo 'Wrong certificate was accepted' >&2
  exit 1
fi
test ! -e "$work/wrong.apk"
scripts/ci/sign-android.sh "$unsigned" "$work/test.apk" "$work/cert.sha256"
python3 examples/satteri-playground/docs/verify-apk.py "$work/test.apk" \
  --version "$version" --version-code "$code" --certificate-file "$work/cert.sha256"

if scripts/ci/sign-android.sh "$work/test.apk" "$work/resigned.apk" "$work/cert.sha256" >/dev/null 2>&1; then
  echo 'An already-signed APK was accepted' >&2
  exit 1
fi
test ! -e "$work/resigned.apk"
echo 'PASS: valid release signing; missing/wrong signer and pre-signed inputs rejected'
