#!/bin/bash
set -euo pipefail
tmp=$(mktemp -d)
trap 'rm -rf "$tmp"' EXIT
jar=${JSON_JAR:-$tmp/json.jar}
if [ ! -f "$jar" ];then curl -fsSL https://repo.maven.apache.org/maven2/org/json/json/20250107/json-20250107.jar -o "$jar";fi
echo "85d4c1ab192d3117fd02c7fff1ec0fe63ade45cf56def7fe950ef060cf06e99f  $jar" | sha256sum -c -
aapt="$ANDROID_HOME/build-tools/35.0.0/aapt2"
mkdir -p "$tmp/assets" "$tmp/res/values"
echo '<manifest xmlns:android="http://schemas.android.com/apk/res/android" package="test.local.fixture"><application android:label="@string/title" android:hasCode="false"/></manifest>' >"$tmp/AndroidManifest.xml"
echo '<resources><string name="title">Sample</string></resources>' >"$tmp/res/values/strings.xml"
echo '{"theme":"light"}' >"$tmp/assets/theme.json"
python3 - "$tmp/assets/icon.png" <<'PY'
import sys,struct,zlib
def chunk(name,data):
    return struct.pack(">I",len(data))+name+data+struct.pack(">I",zlib.crc32(name+data))
open(sys.argv[1],"wb").write(b"\x89PNG\r\n\x1a\n"+chunk(b"IHDR",struct.pack(">IIBBBBB",1,1,8,2,0,0,0))+chunk(b"IDAT",zlib.compress(b"\0\xff\0\0"))+chunk(b"IEND",b""))
PY
if [[ -n ${TEST_FONT:-} ]]; then cp "$TEST_FONT" "$tmp/assets/theme.ttf"; fi
echo 'excluded' >"$tmp/assets/button.9.png"
"$aapt" compile --dir "$tmp/res" -o "$tmp/res.zip"
"$aapt" link -I "$ANDROID_HOME/platforms/android-35/android.jar" --manifest "$tmp/AndroidManifest.xml" -A "$tmp/assets" -o "$tmp/app.apk" "$tmp/res.zip"
tools="$ANDROID_HOME/build-tools/35.0.0"
echo 'public final class Sample { public static int value(){ return 42; } }' >"$tmp/Sample.java"
javac --release 8 "$tmp/Sample.java"
"$tools/d8" --min-api 29 --output "$tmp" "$tmp/Sample.class"
python3 - "$tmp/app.apk" "$tmp/classes.dex" <<'PY'
import sys,zipfile
with zipfile.ZipFile(sys.argv[1],"a") as z:
    z.writestr("META-INF/OLD.RSA",b"old signature fixture")
    z.writestr("META-INF/services/example",b"keep")
    z.write(sys.argv[2],"classes.dex")
PY
javac -cp "$jar" -d "$tmp" src/local/yaf/studio/{ApkResources,ApkPatch,Workspace,Versions}.java tests/ApkChecks.java
java -cp "$tmp:$jar" local.yaf.studio.ApkChecks "$tmp" "$tmp/app.apk" "$@"
"$aapt" dump badging "$tmp/projects/test/out.apk" | grep "^package: name='test.local.fixture'"

"$tools/zipalign" -c -P 16 4 "$tmp/projects/test/out.apk"
"$tools/zipalign" -P 16 4 "$tmp/projects/test/out.apk" "$tmp/aligned.apk"
keytool -genkeypair -keystore "$tmp/test.jks" -alias fixture -storepass changeit -keypass changeit -dname CN=Fixture -keyalg RSA -validity 1
"$tools/apksigner" sign --ks "$tmp/test.jks" --ks-pass pass:changeit --min-sdk-version 29 --out "$tmp/signed.apk" "$tmp/aligned.apk"
"$tools/apksigner" verify --min-sdk-version 29 --verbose "$tmp/signed.apk"
"$tools/zipalign" -c -P 16 4 "$tmp/signed.apk"

if [[ $# -eq 1 ]]; then
    "$tools/zipalign" -c -P 16 4 "$tmp/projects/test/studio-copy.apk"
    "$tools/zipalign" -P 16 4 "$tmp/projects/test/studio-copy.apk" "$tmp/studio.apk"
    "$tools/apksigner" sign --ks "$tmp/test.jks" --ks-pass pass:changeit "$tmp/studio.apk"
    "$tools/apksigner" verify "$tmp/studio.apk"
    "$tools/zipalign" -c -P 16 4 "$tmp/studio.apk"
    "$aapt" dump badging "$tmp/studio.apk" | grep "^package: name='local.yaf.studio"
fi
