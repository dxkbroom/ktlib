#!/usr/bin/env bash
set -euo pipefail
root=$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")/../.." && pwd)
cd "$root"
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
actionlint
