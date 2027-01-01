#!/bin/bash
set -eu
d=$(mktemp -d)
trap 'rm -rf "$d"' EXIT
if [ "${1:-}" != --built ]; then bash native/wasm/build.sh host;fi
python3 examples/wasm42.py out/check.wasm
python3 examples/mul.py out/mul.wasm
javac -encoding UTF-8 -cp "$JSON_JAR" -d "$d" src/local/yaf/studio/{WasmProgram,X64Guest,Workspace,Versions,VirtualDisk,LocalProgram,ArchiveInfo,YafKernel}.java tests/WasmChecks.java
for fixture in ok loop trap type mul missing i64 max over;do
    timeout 6 java -cp "$JSON_JAR:$d" local.yaf.studio.Sandbox "$fixture"
done
