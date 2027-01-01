#!/bin/bash
set -eu
d=$(mktemp -d)
trap 'rm -rf "$d"' EXIT
repo="${GRADLE_USER_HOME:-$HOME/.gradle}/caches/modules-2/files-2.1"
cp="$(find "$repo" \( -name jsoup-1.18.3.jar -o -name okhttp-4.12.0.jar -o -name okio-jvm-3.6.0.jar -o -name kotlin-stdlib-1.9.10.jar \) |paste -sd:)"
javac -encoding UTF-8 -cp "$cp" -d "$d" src/local/yaf/studio/{Protocol,WebSession,Workspace,Versions,Transfers,ExportStore}.java tests/WebChecks.java
java -cp "$cp:$d" local.yaf.studio.WebChecks "$d" "$@"
