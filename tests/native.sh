#!/bin/bash
set -eu
: "${JAVA_HOME:?}"
d=$(mktemp -d)
trap 'rm -rf "$d"' EXIT
mkdir -p out
if [ ! -f out/q.tar.xz ];then
 curl -fsSL https://bellard.org/quickjs/quickjs-2025-09-13-2.tar.xz -o out/q.tar.xz
fi
echo '996c6b5018fc955ad4d06426d0e9cb713685a00c825aa5c0418bd53f7df8b0b4  out/q.tar.xz'|sha256sum -c -
tar xf out/q.tar.xz -C "$d"
q="$d/quickjs-2025-09-13"
gcc -shared -fPIC -O1 -DCONFIG_VERSION='"2025-09-13"' -D_GNU_SOURCE -I"$JAVA_HOME/include" -I"$JAVA_HOME/include/linux" -I"$q" native/runner.c "$q"/{quickjs,cutils,libregexp,libunicode,dtoa}.c -lm -o "$d/libstudio.so"
javac -encoding UTF-8 -d "$d" src/local/yaf/studio/{Workspace,Versions,ExportStore,LocalProgram,DiskWindow,VirtualDisk}.java tests/NativeChecks.java tests/DiskChecks.java
timeout 45 java -cp "$d" local.yaf.studio.NativeChecks "$d"
unzip -t out/verified-demo.zip
jar=${JSON_JAR:-$d/json.jar}
if [ ! -f "$jar" ];then
    jar="$d/json.jar"
    curl -fsSL https://repo.maven.apache.org/maven2/org/json/json/20250107/json-20250107.jar -o "$jar"
fi
echo "85d4c1ab192d3117fd02c7fff1ec0fe63ade45cf56def7fe950ef060cf06e99f  $jar" | sha256sum -c -
javac -encoding UTF-8 -cp "$jar:$d" -d "$d" src/local/yaf/studio/{BridgeHistory,Playback,AgentOrchestrator,AgentChecklist,Delivery,TaskSpace}.java tests/TaskSpaceChecks.java tests/AgentNativeChecks.java
timeout 45 java -cp "$jar:$d" local.yaf.studio.TaskSpaceChecks "$d"
timeout 45 java -cp "$jar:$d" local.yaf.studio.AgentNativeChecks "$d"
unzip -t out/task-space.zip
javac -encoding UTF-8 -cp "$jar:$d" -d "$d" src/local/yaf/studio/{ArchiveInfo,WasmProgram,X64Guest,YafKernel,RuntimeProbe,YafTools}.java tests/KernelChecks.java
if [ -z "${TEST_APK:-}" ] && [ ! -f out/Studio.apk ]; then TEST_APK=build/outputs/apk/debug/YafGptStudio-debug.apk; fi
timeout 45 java -cp "$jar:$d" local.yaf.studio.KernelChecks "$d" "${TEST_APK:-out/Studio.apk}"
