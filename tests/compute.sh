#!/bin/bash
set -euo pipefail
d=$(mktemp -d)
trap 'rm -rf "$d"' EXIT
if [ "${1:-}" != --built ];then bash native/wasm/build.sh host;fi
python3 examples/mul.py out/mul.wasm
javac -encoding UTF-8 -d "$d" src/local/yaf/studio/{WasmProgram,Workspace,Versions,LocalProgram,X64Guest,ComputeDiagnostics,ComputeJob,StreamFilter}.java tests/ComputeChecks.java
timeout 60 java -Xmx96m -cp "$d" local.yaf.studio.Sandbox "$d"
if [ -n "${BASELINE_SO:-}" ];then
    timeout 90 java -cp "$d" local.yaf.studio.Sandbox before "$BASELINE_SO"
    timeout 90 java -cp "$d" local.yaf.studio.Sandbox after out/libyafwasm.so
fi
