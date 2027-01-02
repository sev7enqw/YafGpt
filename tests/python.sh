#!/bin/bash
set -eu
d=$(mktemp -d)
trap 'rm -rf "$d"' EXIT
if [ "${1:-}" != --built ]; then bash native/python/build.sh host;fi
jar=${JSON_JAR:?set JSON_JAR to org.json-20250107.jar}
javac -cp "$jar" -encoding UTF-8 -d "$d" src/local/yaf/studio/{Workspace,Versions,LocalProgram,VirtualDisk,RuntimeProbe,YafTools,WasmProgram,X64Guest,YafKernel,ArchiveInfo}.java tests/PythonChecks.java
check_python(){ timeout 9 java -cp "$d:$jar" local.yaf.studio.Sandbox "$@"; }
check_python 'print(sum([n*n for n in range(10)]))' 0 285
check_python 'print("Привет", 6*7)' 0 'Привет 42'
check_python 'import os' 1
check_python 'import socket' 1
check_python 'open("/proc/self/status")' 1
check_python 'import ctypes' 1
check_python 'import micropython' 1
check_python '1/0' 1
check_python 'if :' 1
check_python 'print("A"*40000)' 125
check_python 'x=bytearray(9000000)' 1
check_python 'while True: pass' 124
timeout 30 java -cp "$d:$jar" local.yaf.studio.PythonChecks "$d"
javac -encoding UTF-8 -cp "$d:$jar" -d "$d" src/local/yaf/studio/ColorCurve.java tests/CurveChecks.java
timeout 30 java -Djava.awt.headless=true -cp "$d:$jar" local.yaf.studio.CurveChecks "$d"
