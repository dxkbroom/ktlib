#!/usr/bin/env bash
set -euo pipefail

root=$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")/../.." && pwd)
cd "$root"
work=$(mktemp -d)
trap 'rm -rf -- "$work"' EXIT

ktfmt_version=0.65.1
ktfmt_sha=97caf2a7f78fe4d129e96b53d6df238d00540c2fc35cb930a86548ebfeb36da1
actionlint_version=1.7.12
actionlint_sha=8aca8db96f1b94770f1b0d72b6dddcb1ebb8123cb3712530b08cc387b349a3d8
catalog_version=$(sed -n 's/^ktfmt = "\([0-9.]*\)"$/\1/p' gradle/libs.versions.toml)
test "$catalog_version" = "$ktfmt_version" || {
  echo 'Update the fast formatter version and checksum together with the Spotless catalog' >&2
  exit 1
}

curl_options=(--proto '=https' --tlsv1.2 --fail --silent --show-error --location --connect-timeout 10 --max-time 25 --retry 1 --retry-connrefused --retry-max-time 28)
curl "${curl_options[@]}" \
  "https://repo.maven.apache.org/maven2/org/jetbrains/kotlinx/ktfmt/$ktfmt_version/ktfmt-$ktfmt_version-with-dependencies.jar" \
  -o "$work/ktfmt.jar" &
formatter_pid=$!
curl "${curl_options[@]}" \
  "https://github.com/rhysd/actionlint/releases/download/v$actionlint_version/actionlint_${actionlint_version}_linux_amd64.tar.gz" \
  -o "$work/actionlint.tar.gz" &
actionlint_pid=$!

if git rev-parse --verify --quiet HEAD^1 >/dev/null; then
  git diff --check HEAD^1 HEAD
else
  git diff-tree --check --root HEAD
fi
git diff --check

while IFS= read -r -d '' script; do
  bash -n "$script"
done < <(git ls-files -z -- '*.sh')
python3 - <<'PY'
import ast
import subprocess
from pathlib import Path

for path in subprocess.check_output(["git", "ls-files", "-z", "--", "*.py"]).split(b"\0"):
    if path:
        file = Path(path.decode())
        ast.parse(file.read_text(), filename=str(file))
PY
python3 -m unittest discover -s scripts/ci -p 'test_*.py'

wait "$formatter_pid"
wait "$actionlint_pid"
printf '%s  %s\n%s  %s\n' "$ktfmt_sha" "$work/ktfmt.jar" "$actionlint_sha" "$work/actionlint.tar.gz" | sha256sum --check
tar -xzf "$work/actionlint.tar.gz" -C "$work" actionlint
"$work/actionlint"

java=java
if [[ -n "${JAVA_HOME_17_X64:-}" ]]; then
  java="$JAVA_HOME_17_X64/bin/java"
fi
mapfile -d '' -t files < <(git ls-files -z -- \
  ':(glob)modules/**/*.kt' ':(glob)examples/**/*.kt' ':(glob)tooling/**/*.kt' \
  ':(glob)smoke-consumer/**/*.kt' ':(glob)**/*.gradle.kts' \
  ':(exclude,glob)**/build/**' ':(exclude,glob)**/.gradle/**')
test "${#files[@]}" -gt 0
"$java" -Xmx768m -jar "$work/ktfmt.jar" --kotlinlang-style --dry-run --set-exit-if-changed "${files[@]}"
printf 'Fast checks passed: %s Kotlin/Gradle files, workflow and script syntax, release contracts.\n' "${#files[@]}"
