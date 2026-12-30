#!/bin/bash
set -eu
d=$(mktemp -d)
cp -r AndroidManifest.xml build.sh src "$d/"
cp tests/Probe.java "$d/src/"
cd "$d"
sed -i '/<application /a\  <activity android:name=".Probe" android:exported="true"/>\n  <provider android:name=".Probe$Provider" android:authorities="local.yaf.fixture" android:exported="false"/>' AndroidManifest.xml
./build.sh
for n in a b c; do
 ffmpeg -loglevel error -f lavfi -i testsrc2=s=320x240:r=24 -f lavfi -i sine=frequency=440 -t 2 -c:v libx264 -bf 0 -c:a aac "$n.mp4"
done
adb root
adb wait-for-device
until adb shell getprop sys.boot_completed | grep -q 1; do sleep 5; done
adb install --no-incremental -r out/Studio.apk
adb shell am force-stop local.yaf.studio
adb shell input keyevent 82
adb shell mkdir -p /data/data/local.yaf.studio/files
for n in a b c; do adb push "$n.mp4" /data/data/local.yaf.studio/files/; done
adb shell 'cd /data/data/local.yaf.studio; chown $(stat -c %u .) files files/*.mp4; chmod 755 files; chmod 644 files/*.mp4; restorecon -R files'
adb shell am start -n local.yaf.studio/.Probe
