#!/bin/bash
set -euo pipefail
cd "$(dirname "$0")/.."
SDK=${ANDROID_HOME:?}
tools=${TOOLS:-$SDK/build-tools/35.0.0}
platform=$SDK/platforms/android-35/android.jar
repo="${GRADLE_USER_HOME:-$HOME/.gradle}/caches/modules-2/files-2.1"
arsc=$(find "$repo" -name ARSCLib-1.4.0.jar -print -quit)
sign=$(find "$repo" -name apksig-8.8.2.jar -print -quit)
echo "c070ed1394629d74641aa0906f60b2ffa1ee77e6366a1f93437f59717b1aeb89  $sign"|sha256sum -c -
echo "0cc95b160ba4c731a5cadb455f32b79f4e64b4160bc5ec3e5183ea3676b385ce  $arsc"|sha256sum -c -
cp="$arsc:$sign:${JSON_JAR:?}"
d=$(mktemp -d)
trap 'rm -rf "$d"' EXIT
mkdir -p "$d"/{res/values,res/values-night,res/font,bin,classes,projects/Demo}
cp "${FONT_BEFORE:-/usr/share/fonts/truetype/dejavu/DejaVuSans.ttf}" "$d/res/font/body.ttf"
cp "${FONT_AFTER:-/usr/share/fonts/truetype/dejavu/DejaVuSerif.ttf}" "$d/projects/Demo/new.ttf"
cat >"$d/AndroidManifest.xml" <<'XML'
<manifest xmlns:android="http://schemas.android.com/apk/res/android" package="local.yaf.palette" android:versionCode="1" android:versionName="1.0">
 <uses-sdk android:minSdkVersion="29" android:targetSdkVersion="35"/>
 <application android:label="Palette Lab" android:theme="@android:style/Theme.Material.NoActionBar">
  <activity android:name="local.yaf.palette.Palette" android:exported="true">
   <intent-filter><action android:name="android.intent.action.MAIN"/><category android:name="android.intent.category.LAUNCHER"/></intent-filter>
  </activity>
 </application>
</manifest>
XML
echo '<resources><color name="surface">#ffeeee</color><color name="title">#222222</color></resources>' >"$d/res/values/colors.xml"
echo '<resources><color name="surface">#443333</color></resources>' >"$d/res/values-night/colors.xml"
cat >"$d/Palette.java" <<'JAVA'
package local.yaf.palette;
public class Palette extends android.app.Activity {
 protected void onCreate(android.os.Bundle state){
  super.onCreate(state);
  android.widget.TextView label=new android.widget.TextView(this);
  label.setText("Palette Lab");label.setGravity(17);label.setTextSize(34);
  label.setTextColor(getColor(R.color.title));label.setBackgroundColor(getColor(R.color.surface));
  label.setTypeface(getResources().getFont(R.font.body));setContentView(label);
 }
}
JAVA
"$tools/aapt2" compile --dir "$d/res" -o "$d/flat.zip"
"$tools/aapt2" link -I "$platform" --manifest "$d/AndroidManifest.xml" --java "$d" -o "$d/input.apk" "$d/flat.zip"
javac --release 8 -cp "$platform" -d "$d/classes" "$d/Palette.java" "$d/local/yaf/palette/R.java"
"$tools/d8" --min-api 29 --lib "$platform" --output "$d" "$d/classes/local/yaf/palette/"*.class
(cd "$d" && zip -q input.apk classes.dex)
sed '/<uses-sdk/a\ <uses-permission android:name="android.permission.INTERNET"/>' "$d/AndroidManifest.xml" >"$d/permission.xml"
"$tools/aapt2" link -I "$platform" --manifest "$d/permission.xml" -o "$d/permission.apk" "$d/flat.zip"
(cd "$d" && zip -q permission.apk classes.dex)
for key in test source;do
keytool -genkeypair -storetype PKCS12 -keystore "$d/$key.p12" -alias lab -storepass labonly -keyalg RSA -keysize 2048 -validity 30 -dname CN=Fixture >/dev/null
done
"$tools/apksigner" sign --ks "$d/source.p12" --ks-pass pass:labonly "$d/input.apk"
sha256sum "$d/input.apk" >"$d/checksum"
javac -encoding UTF-8 -cp "$cp" -d "$d/bin" src/local/yaf/studio/{ApkTheme,ApkBuilder,Workspace,Versions}.java tests/ApkThemeChecks.java
timeout 90 java -Xmx192m -cp "$cp:$d/bin" local.yaf.studio.ApkThemeChecks "$d"
sha256sum -c "$d/checksum"
"$tools/apksigner" verify --min-sdk-version 29 "$d/preview.apk"
"$tools/aapt" dump badging "$d/preview.apk" >"$d/badging.txt"
grep -F "package: name='local.yaf.palette.yafpreview'" "$d/badging.txt"
grep -F "launchable-activity: name='local.yaf.palette.Palette'" "$d/badging.txt"
cmp <(unzip -p "$d/input.apk" classes.dex) <(unzip -p "$d/preview.apk" classes.dex)
"$tools/apksigner" verify --verbose --min-sdk-version 29 "$d/styled.apk"
"$tools/zipalign" -c -P 16 4 "$d/styled.apk"
"$tools/aapt2" dump resources "$d/styled.apk" >"$d/resources.txt"
grep -iE 'surface|title|night|#ff|body.ttf' "$d/resources.txt"
grep -qi '#ff112233' "$d/resources.txt"
grep -qi '#ff443333' "$d/resources.txt"
cmp <(unzip -p "$d/input.apk" classes.dex) <(unzip -p "$d/styled.apk" classes.dex)
cmp <(unzip -p "$d/input.apk" AndroidManifest.xml) <(unzip -p "$d/styled.apk" AndroidManifest.xml)
cmp "$d/projects/Demo/new.ttf" <(unzip -p "$d/styled.apk" res/font/body.ttf)
for name in input styled;do
    "$tools/apksigner" verify --print-certs "$d/$name.apk"|grep 'certificate SHA-256 digest' >"$d/$name.cert"
done
test "$(cat "$d/input.cert")" != "$(cat "$d/styled.cert")"
echo 'PASS customized APK uses different fixture signing key'
echo "PASS Android build-tools signature, alignment, colors, exact font, unchanged input, DEX and manifest"
if [ -n "${APK_EVIDENCE:-}" ];then mkdir -p "$APK_EVIDENCE"; cp "$d"/{input.apk,styled.apk,preview.apk,resources.txt,badging.txt,input.cert,styled.cert} "$APK_EVIDENCE/";fi
