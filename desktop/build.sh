#!/bin/bash
set -euo pipefail
cd "$(dirname "$0")/.."
tmp=$(mktemp -d)
trap 'rm -rf "$tmp"' EXIT
mkdir -p out
dep=${JSON_JAR:-$PWD/out/json.jar}
if [ ! -f "$dep" ];then curl -fsSL https://repo.maven.apache.org/maven2/org/json/json/20250107/json-20250107.jar -o "$dep";fi
echo "85d4c1ab192d3117fd02c7fff1ec0fe63ade45cf56def7fe950ef060cf06e99f  $dep" | sha256sum -c -
javac --release 17 -encoding UTF-8 -cp "$dep" -d "$tmp" desktop/YafApk.java src/local/yaf/studio/{ApkPatch,ApkResources,Workspace,Versions}.java
unzip -oq "$dep" 'org/json/*' 'META-INF/maven/*' -d "$tmp"
cp LICENSE "$tmp/LICENSE"
jar --create --file out/YafApk.jar --main-class local.yaf.studio.YafApk -C "$tmp" .
java -jar out/YafApk.jar help
