"""Audit the packaged release on Linux. No APK installation or credential access."""
import os, re, struct, subprocess, sys, zipfile
from pathlib import Path
import xml.etree.ElementTree as ET

apk = Path(sys.argv[1])
tools = Path(os.environ.get("TOOLS", os.environ.get("ANDROID_HOME", "") + "/build-tools/35.0.0"))
def sdk(command, *args):
    return subprocess.check_output([tools/command, *args], text=True)

def certificate(path):
    result = sdk("apksigner", "verify", "--print-certs", path)
    digest = re.findall("certificate SHA-256 digest: ([0-9a-f]{64})", result)
    assert len(digest) == 1, result
    return digest[0]

signature = certificate(apk)
if len(sys.argv)>2:
    assert certificate(Path(sys.argv[2])) == signature, "different signer"
    print("PASS same signer as supplied baseline")
sdk("zipalign","-c","-P","16","4",apk)
manifest = ET.parse("AndroidManifest.xml").getroot()
badging = sdk("aapt", "dump", "badging", apk)
for name in ("versionCode", "versionName"):
    value = manifest.attrib["{http://schemas.android.com/apk/res/android}"+name]
    assert f"{name}='{value}'" in badging
for value in ("name='local.yaf.studio'", "sdkVersion:'29'", "targetSdkVersion:'35'"):
    assert value in badging, value
tree = sdk("aapt", "dump", "xmltree", apk, "AndroidManifest.xml")
assert "local.yaf.studio.Probe" not in tree and "application-debuggable" not in badging
player = tree.split('"local.yaf.studio.PlayerAccess"',1)[1].split('E: intent-filter',1)[0]
assert 'android.permission.BIND_NOTIFICATION_LISTENER_SERVICE' in player
for key in ('enabled','exported'):
    assert re.search(r'android:'+key+r'\([^)]*\)=\(type 0x12\)0x0\s',player), key
print("PASS release package, version, API 29/35, listener disabled and non-exported, signature and ZIP alignment")
with zipfile.ZipFile(apk) as z:
    assert z.testzip() is None
    for abi,machine in (("arm64-v8a",183), ("x86_64",62)):
        for library in ("studio","pythonstudio","yafwasm"):
            path = f"lib/{abi}/lib{library}.so"
            raw = z.read(path)
            assert raw[:6] == b"\x7fELF\x02\x01" and struct.unpack_from("<HH",raw,16)==(3,machine),path
            start, = struct.unpack_from("<Q",raw,32)
            size,count = struct.unpack_from("<HH",raw,54)
            headers = [struct.unpack_from("<IIQQQQQQ",raw,start+i*size) for i in range(count)]
            loads = [h for h in headers if h[0]==1]
            assert loads and all(h[7]>=16384 and (h[3]-h[2])%16384==0 and h[1]&3!=3 for h in loads),path
        print("PASS",abi,"three ELF libraries, 16 KiB alignment, no writable executable LOAD")
with zipfile.ZipFile(apk) as z:
    assert not any(n.startswith("frameworks/android/") and n.endswith(".apk") for n in z.namelist())
    assert "assets/licenses/APK-tools.txt" in z.namelist()
    assert "android.permission.REQUEST_INSTALL_PACKAGES" not in tree
    print("PASS APK tools license, no embedded framework APKs or installer permission")
