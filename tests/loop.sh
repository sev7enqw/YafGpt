#!/bin/bash
set -eu
d=$(mktemp -d)
trap 'rm -rf "$d"' EXIT
jar=${JSON_JAR:-$d/json.jar}
if [ ! -f "$jar" ]; then
    curl -fsSL https://repo.maven.apache.org/maven2/org/json/json/20250107/json-20250107.jar -o "$d/json.jar"
    jar="$d/json.jar"
fi
echo "85d4c1ab192d3117fd02c7fff1ec0fe63ade45cf56def7fe950ef060cf06e99f  $jar" | sha256sum -c -
javac -encoding UTF-8 -cp "$jar" -d "$d" src/local/yaf/studio/{BridgeHistory,Playback,AgentOrchestrator,AgentChecklist,AgentBudget,Delivery,Workspace,Versions,TelegramSession,ResponsesStream,Plan,Protocol,PlanProgress}.java tests/LoopChecks.java tests/AutonomyChecks.java tests/AgentRunChecks.java tests/TelegramChecks.java tests/StreamChecks.java tests/PlanChecks.java tests/EvidenceChecks.java tests/DeliveryChecks.java tests/CompletionChecks.java tests/DiagnosticChecks.java src/local/yaf/studio/AgentDiagnostic.java
java -cp "$d:$jar" local.yaf.studio.LoopChecks "$d"
java -cp "$d:$jar" local.yaf.studio.AutonomyChecks
java -cp "$d:$jar" local.yaf.studio.AgentRunChecks "$d"
java -cp "$d:$jar" local.yaf.studio.TelegramChecks
java -cp "$d:$jar" local.yaf.studio.StreamChecks
java -cp "$d:$jar" local.yaf.studio.PlanChecks
java -cp "$d:$jar" local.yaf.studio.EvidenceChecks
java -cp "$d:$jar" local.yaf.studio.DeliveryChecks
java -cp "$d:$jar" local.yaf.studio.CompletionChecks
java -cp "$d:$jar" local.yaf.studio.DiagnosticChecks
javac -encoding UTF-8 -cp "$jar:$d" -d "$d" src/local/yaf/studio/AppFacts.java tests/AppFactsChecks.java
java -cp "$d:$jar" local.yaf.studio.AppFactsChecks "$d"
javac -encoding UTF-8 -cp "$jar:$d" -d "$d" tests/ChatChecks.java
java -cp "$d:$jar" local.yaf.studio.ChatChecks "$d"
javac -encoding UTF-8 -cp "$jar:$d" -d "$d" src/local/yaf/studio/{AutoPolicy,ModelList,ArchiveInfo,PublicSearch}.java tests/AutoChecks.java
java -cp "$d:$jar" local.yaf.studio.AutoChecks "$d"

javac -encoding UTF-8 -cp "$jar:$d" -d "$d" src/local/yaf/studio/{ArtifactLedger,ExportStore}.java tests/LedgerChecks.java
java -cp "$d:$jar" local.yaf.studio.LedgerChecks "$d"

javac -encoding UTF-8 -cp "$jar:$d" -d "$d" src/local/yaf/studio/{VerifiedTransfer,BridgeCatalog}.java tests/BridgeChecks.java
java -cp "$d:$jar" local.yaf.studio.BridgeChecks

javac -encoding UTF-8 -cp "$jar:$d" -d "$d" src/local/yaf/studio/{Experience,LocalProgram}.java tests/ExperienceChecks.java
java -cp "$d:$jar" local.yaf.studio.ExperienceChecks "$d"

javac -encoding UTF-8 -cp "$jar:$d" -d "$d" src/local/yaf/studio/{Agenda,ProviderRetry}.java tests/DeviceChecks.java
java -cp "$d:$jar" local.yaf.studio.DeviceChecks
