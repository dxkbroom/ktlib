#!/usr/bin/env bash
set -euo pipefail

root=$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")/../.." && pwd)
cd "$root"
work=$(mktemp -d)
trap 'rm -rf -- "$work"' EXIT

ktfmt_version=0.65.1
ktfmt_sha=97caf2a7f78fe4d129e96b53d6df238d00540c2fc35cb930a86548ebfeb36da1
catalog_version=$(sed -n 's/^ktfmt = "\([0-9.]*\)"$/\1/p' gradle/libs.versions.toml)
test "$catalog_version" = "$ktfmt_version" || {
  echo 'Update the fast formatter version and checksum together with the Spotless catalog' >&2
  exit 1
}

curl_options=(--proto '=https' --tlsv1.2 --fail --silent --show-error --location --connect-timeout 10 --max-time 25 --retry 1 --retry-connrefused --retry-max-time 28)
curl "${curl_options[@]}" \
  "https://repo.maven.apache.org/maven2/org/jetbrains/kotlinx/ktfmt/$ktfmt_version/ktfmt-$ktfmt_version-with-dependencies.jar" \
  -o "$work/ktfmt.jar"

printf '%s  %s\n' "$ktfmt_sha" "$work/ktfmt.jar" | sha256sum --check
java=java
if [[ -n "${JAVA_HOME_17_X64:-}" ]]; then
  java="$JAVA_HOME_17_X64/bin/java"
fi
mapfile -d '' -t files < <(git ls-files --cached --others --exclude-standard --deduplicate -z -- \
  ':(glob)modules/**/*.kt' ':(glob)examples/**/*.kt' ':(glob)tooling/**/*.kt' \
  ':(glob)smoke-consumer/**/*.kt' ':(glob)**/*.gradle.kts' \
  ':(exclude,glob)**/build/**' ':(exclude,glob)**/.gradle/**')
test "${#files[@]}" -gt 0
case "${1:-check}" in
  check) mode=(--dry-run --set-exit-if-changed) ;;
  write) mode=() ;;
  *) echo 'Usage: format.sh [check|write]' >&2; exit 2 ;;
esac
"$java" -Xmx768m -jar "$work/ktfmt.jar" --kotlinlang-style "${mode[@]}" "${files[@]}"
printf 'Kotlin/Gradle formatting: %s files.\n' "${#files[@]}"
