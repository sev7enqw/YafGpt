#!/bin/bash
set -euo pipefail
tmp=$(mktemp -d)
trap 'rm -rf "$tmp"' EXIT
tools="$ANDROID_HOME/build-tools/35.0.0"
mkdir -p "$tmp/res/layout" "$tmp/res/values" "$tmp/res/values-night" "$tmp/res/values-en" out/theme
cat >"$tmp/AndroidManifest.xml" <<'MANIFEST'
<manifest xmlns:android="http://schemas.android.com/apk/res/android" package="local.yaf.fixture.colors" android:versionCode="1">
 <uses-sdk android:minSdkVersion="29" android:targetSdkVersion="35"/>
 <application android:hasCode="false" android:label="Yaf Palette Fixture" android:theme="@style/Fixture">
  <activity android:name="android.app.Activity" android:exported="true">
   <intent-filter><action android:name="android.intent.action.MAIN"/><category android:name="android.intent.category.LAUNCHER"/></intent-filter>
  </activity>
 </application>
</manifest>
MANIFEST
cat >"$tmp/res/values/colors.xml" <<'VALUES'
<resources>
 <color name="surface_test">#112233</color>
 <string name="fixture">Sample</string>
 <style name="Fixture" parent="android:style/Theme.Material.NoActionBar">
   <item name="android:windowBackground">@color/surface_test</item>
 </style>
</resources>
VALUES
echo '<resources><color name="surface_test">#224466</color></resources>' >"$tmp/res/values-night/colors.xml"
echo '<resources><string name="fixture">English</string></resources>' >"$tmp/res/values-en/strings.xml"
echo '<FrameLayout xmlns:android="http://schemas.android.com/apk/res/android" android:layout_width="match_parent" android:layout_height="match_parent" android:background="@color/surface_test"/>' >"$tmp/res/layout/example.xml"
"$tools/aapt2" compile --dir "$tmp/res" -o "$tmp/res.zip"
"$tools/aapt2" link -I "$ANDROID_HOME/platforms/android-35/android.jar" --manifest "$tmp/AndroidManifest.xml" --split "$tmp/en.apk:en" -o "$tmp/base.apk" "$tmp/res.zip"
keytool -genkeypair -keystore "$tmp/test.p12" -storetype PKCS12 -alias fixture -storepass changeit -keypass changeit -dname CN=Fixture -keyalg RSA -keysize 2048 -validity 1
for part in base en;do
 "$tools/apksigner" sign --ks "$tmp/test.p12" --ks-pass pass:changeit --out "out/theme/$part.apk" "$tmp/$part.apk"
done
