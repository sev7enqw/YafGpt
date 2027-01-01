#!/bin/bash
# Run from the repository root on Linux x86_64 with JDK 21, CMake and Ninja.
set -euo pipefail
d=$(mktemp -d)
trap 'rm -rf "$d"' EXIT
base=75dcca572b602981124e43bdf302e435d8c209ba
git archive "$base" native/wasm | tar -xf - -C "$d"
bash native/wasm/build.sh host
mkdir -p "$d/out"
cp out/wamr.tgz "$d/out/"
(cd "$d" && bash native/wasm/build.sh host)
BASELINE_SO="$d/out/libyafwasm.so" bash tests/compute.sh --built
