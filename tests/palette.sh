#!/bin/bash
set -euo pipefail
tmp=$(mktemp -d)
trap 'rm -rf "$tmp"' EXIT
tools="$ANDROID_HOME/build-tools/35.0.0"
dep=${APKSIG_JAR:-$(find "${GRADLE_USER_HOME:-$HOME/.gradle}/caches/modules-2/files-2.1/com.android.tools.build/apksig/8.8.2" -name 'apksig-8.8.2.jar' -print -quit)}
cp="$dep:${JSON_JAR:?}"
mkdir -p "$tmp/res/values" "$tmp/res/values-night"
echo '<manifest xmlns:android="http://schemas.android.com/apk/res/android" package="test.local.colors"><application android:hasCode="false"/></manifest>' >"$tmp/AndroidManifest.xml"
echo '<resources><color name="accent_test">#112233</color><color name="fixed">#FFCC00</color></resources>' >"$tmp/res/values/colors.xml"
echo '<resources><color name="accent_test">#80445566</color></resources>' >"$tmp/res/values-night/colors.xml"
"$tools/aapt2" compile --dir "$tmp/res" -o "$tmp/res.zip"
"$tools/aapt2" link -I "$ANDROID_HOME/platforms/android-35/android.jar" --manifest "$tmp/AndroidManifest.xml" -o "$tmp/app.apk" "$tmp/res.zip"
keytool -genkeypair -keystore "$tmp/test.p12" -storetype PKCS12 -alias fixture -storepass changeit -keypass changeit -dname CN=Fixture -keyalg RSA -keysize 2048 -validity 1
javac -cp "$cp" -d "$tmp" src/local/yaf/studio/{ApkPalette,ApkSeal,ApkResources,ApkPatch,Workspace,Versions}.java tests/PaletteChecks.java tests/ThemeSetChecks.java
run(){
    java -cp "$cp:$tmp" local.yaf.studio.PaletteChecks "$tmp" "$@"
    "$tools/zipalign" -c -P 16 4 "$tmp/ready.apk"
    "$tools/apksigner" verify --min-sdk-version 29 --verbose "$tmp/ready.apk" | grep 'v2 scheme.*true'
    "$tools/aapt2" dump resources "$tmp/ready.apk" > "$tmp/values"
    grep -i '#ff123456' "$tmp/values"
}
run "$tmp/app.apk"
grep -i '#80abcdef' "$tmp/values"
if [[ $# -eq 1 ]];then run "$1" full;fi
bash tests/theme-fixture.sh
java -cp "$cp:$tmp" local.yaf.studio.ThemeSetChecks "$tmp"
bash tests/verify-theme.sh "$tmp/base-signed.apk" "$tmp/en-signed.apk"
