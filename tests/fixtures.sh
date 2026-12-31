#!/bin/bash
set -eu
mkdir -p out/fixtures
ffmpeg -y -loglevel error -f lavfi -i testsrc2=s=320x180:r=${FPS:-24} -f lavfi -i sine=frequency=440 -t 11 -c:v libx264 -bf 0 -c:a aac out/fixtures/sample.mp4
python3 - <<'PY'
import zipfile
with zipfile.ZipFile("out/fixtures/demo.zip","w") as z:
 z.writestr("main.js","function add(a,b){return a-b;}\nif(add(3,2)!==5)throw Error('wrong');\nprint('PASS',add(3,2));")
 z.writestr("README.md","Bug in addition")
PY
