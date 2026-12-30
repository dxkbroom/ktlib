#!/usr/bin/env bash
set -euo pipefail
umask 077

if [[ $# != 3 ]]; then
  printf 'Usage: %s unsigned.apk signed.apk certificate.sha256\n' "$0" >&2
  exit 2
fi
: "${ANDROID_HOME:?Android SDK directory required}"
: "${SATTERI_RELEASE_KEYSTORE_BASE64:?Release keystore is not configured}"
: "${SATTERI_RELEASE_KEYSTORE_PASSWORD:?Release keystore password is not configured}"
input=$1
output=$2
certificate=$3
tools="$ANDROID_HOME/build-tools/36.0.0"
alias=satteri-playground
expected=$(tr -d '\r\n' < "$certificate")
[[ "$expected" =~ ^[0-9a-f]{64}$ ]] || { echo 'Invalid or unprovisioned pinned certificate' >&2; exit 1; }
[[ -f "$input" && ! -L "$input" && ! -e "$output" ]]
work=$(mktemp -d)
trap 'rm -rf -- "$work"' EXIT
printf '%s' "$SATTERI_RELEASE_KEYSTORE_BASE64" | base64 --decode > "$work/release.p12"
actual=$(keytool -exportcert -keystore "$work/release.p12" -storetype PKCS12 \
  -alias "$alias" -storepass:env SATTERI_RELEASE_KEYSTORE_PASSWORD | sha256sum | cut -d ' ' -f 1)
[[ "$actual" == "$expected" ]] || { echo 'Release keystore certificate does not match pinned identity' >&2; exit 1; }
if "$tools/apksigner" verify "$input" >/dev/null 2>&1; then
  echo 'Refusing to replace a pre-existing APK signature' >&2
  exit 1
fi
"$tools/zipalign" -f -P 16 4 "$input" "$work/aligned.apk"
"$tools/apksigner" sign --ks "$work/release.p12" --ks-type PKCS12 \
  --ks-key-alias "$alias" --ks-pass env:SATTERI_RELEASE_KEYSTORE_PASSWORD \
  --key-pass env:SATTERI_RELEASE_KEYSTORE_PASSWORD \
  --v1-signing-enabled false --v2-signing-enabled true \
  --v3-signing-enabled true --v4-signing-enabled false \
  --out "$work/signed.apk" "$work/aligned.apk"
"$tools/apksigner" verify -Werr --verbose --print-certs "$work/signed.apk" > "$work/verification.txt"
grep -Fx 'Number of signers: 1' "$work/verification.txt" >/dev/null
grep -Fx "Signer #1 certificate SHA-256 digest: $expected" "$work/verification.txt" >/dev/null
"$tools/zipalign" -c -P 16 4 "$work/signed.apk"
mv -- "$work/signed.apk" "$output"
printf 'Verified APK signed by pinned certificate %s\n' "$expected"
