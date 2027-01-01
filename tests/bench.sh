#!/bin/bash
set -eu
d=$(mktemp -d)
trap 'rm -rf "$d"' EXIT
jar=${JSON_JAR:?set JSON_JAR to org.json 20250107}
echo "85d4c1ab192d3117fd02c7fff1ec0fe63ade45cf56def7fe950ef060cf06e99f  $jar" | sha256sum -c -
for mode in single batch;do
    mkdir "$d/$mode"
    for f in AgentOrchestrator Workspace; do
        src="src/local/yaf/studio/$f.java"
        if [ "$mode" = single ];then
            git show 77b4b6a9a18e1dcc679b8223d77273a99204fccb:"$src" > "$d/$mode/$f.java"
        else cp "$src" "$d/$mode/";fi
    done
    if [ "$mode" = batch ];then cp src/local/yaf/studio/{Versions,BridgeHistory,Playback,AgentChecklist,Delivery}.java "$d/$mode/";fi
    javac -encoding UTF-8 -cp "$jar" -d "$d/$mode" "$d/$mode/"*.java tests/ReadBench.java
    java -cp "$jar:$d/$mode" local.yaf.studio.ReadBench "$d/$mode" "$mode"
done
