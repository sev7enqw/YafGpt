#!/bin/bash
# Verify files exported from the offline Probe theme test. No installation or device changes.
set -euo pipefail
tools="$ANDROID_HOME/build-tools/35.0.0"
if [[ $# != 2 ]]; then echo "Usage: bash tests/verify-theme.sh base.apk en.apk";exit 2;fi
tmp=$(mktemp -d)
trap 'rm -rf "$tmp"' EXIT
cert(){
    "$tools/apksigner" verify --min-sdk-version 29 --verbose --print-certs "$1" > "$tmp/cert"
    grep -q 'v2 scheme.*true' "$tmp/cert"
    grep -q 'Number of signers: 1' "$tmp/cert"
    sed -n 's/^Signer #1 certificate SHA-256 digest: //p' "$tmp/cert"
}
a=$(cert "$1")
b=$(cert "$2")
original=$(cert out/theme/base.apk)
[[ -n "$a" && "$a" == "$b" && "$a" != "$original" ]]
for apk in "$1" "$2"; do "$tools/zipalign" -c -P 16 4 "$apk";done
"$tools/aapt2" dump resources "$1" > "$tmp/table"
grep -i '#ff15775c' "$tmp/table"
grep -i '#ff224466' "$tmp/table"
python3 - "$1" "$2" <<'PY'
import sys,zipfile
for i,name in enumerate(("base","en")):
    with zipfile.ZipFile("out/theme/"+name+".apk") as src,zipfile.ZipFile(sys.argv[i+1]) as dst:
        def entries(z):return {e.filename for e in z.infolist() if not e.is_dir() and not e.filename.startswith("META-INF/")}
        assert entries(src)==entries(dst)
        changed={n for n in entries(src) if src.read(n)!=dst.read(n)}
        assert changed==({"resources.arsc"} if i==0 else set()),changed
print("PASS v2, one new certificate for both parts, alignment, day change, night preserved, unchanged configuration split")
PY
