#!/bin/bash
set -eu
bash tests/fixtures.sh
"${GRADLE:-./gradlew}" assembleProbe
adb wait-for-device
adb install --no-incremental -r build/outputs/apk/probe/YafGptStudio-probe.apk
if [ "$(adb shell getprop ro.build.version.sdk | tr -d '\r')" -le 32 ];then
 adb shell pm grant local.yaf.studio.probe android.permission.READ_EXTERNAL_STORAGE
fi
adb shell am start -n local.yaf.studio.probe/local.yaf.studio.Probe
adb logcat -s YafTest AndroidRuntime
