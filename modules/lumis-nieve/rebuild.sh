#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")"
[[ "$(tree-sitter --version)" == 'tree-sitter 0.26.9' ]]
work=$(mktemp -d)
trap 'rm -rf -- "$work"' EXIT
mkdir -p "$work/src"
cp grammar/grammar.js "$work/grammar.js"
cp grammar/src/scanner.c "$work/src/scanner.c"
(cd "$work" && tree-sitter generate --abi 14 --js-runtime native && tree-sitter build --wasm --output "$work/nieve.wasm" .)
gzip -n -9 "$work/src/parser.c" "$work/nieve.wasm"
for file in parser.c.gz tree_sitter/alloc.h tree_sitter/array.h tree_sitter/parser.h; do
  cmp "$work/src/$file" "grammar/src/$file"
done
cmp "$work/nieve.wasm.gz" grammar/nieve.wasm.gz
sha256sum -c SHA256SUMS
