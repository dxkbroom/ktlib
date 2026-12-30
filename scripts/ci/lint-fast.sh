#!/usr/bin/env bash
set -euo pipefail

root=$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")/../.." && pwd)
cd "$root"
work=$(mktemp -d)
trap 'rm -rf -- "$work"' EXIT

actionlint_version=1.7.12
actionlint_sha=8aca8db96f1b94770f1b0d72b6dddcb1ebb8123cb3712530b08cc387b349a3d8
curl_options=(--proto '=https' --tlsv1.2 --fail --silent --show-error --location --connect-timeout 10 --max-time 25 --retry 1 --retry-connrefused --retry-max-time 28)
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

wait "$actionlint_pid"
printf '%s  %s\n' "$actionlint_sha" "$work/actionlint.tar.gz" | sha256sum --check
tar -xzf "$work/actionlint.tar.gz" -C "$work" actionlint
"$work/actionlint"
echo 'Fast static lint passed: workflow/shell/Python syntax, whitespace and release contracts.'
