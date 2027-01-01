#!/bin/bash
set -eu
d=$(mktemp -d)
trap 'rm -rf "$d"' EXIT
javac -encoding UTF-8 -d "$d" src/local/yaf/studio/{Session,Protocol,Plan,Workspace,Versions,ExportStore,LocalProgram}.java tests/Checks.java tests/WorkspaceChecks.java tests/ExportChecks.java
java -cp "$d" local.yaf.studio.Checks
java -cp "$d" local.yaf.studio.WorkspaceChecks "$d"
java -cp "$d" local.yaf.studio.ExportChecks "$d"
javac -encoding UTF-8 -d "$d" src/local/yaf/studio/TextPipeline.java tests/PipelineChecks.java
java -cp "$d" local.yaf.studio.PipelineChecks
javac -encoding UTF-8 -d "$d" src/local/yaf/studio/DispatchGate.java tests/GateChecks.java
java -cp "$d" local.yaf.studio.GateChecks
