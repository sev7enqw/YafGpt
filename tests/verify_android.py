"""Check the saved API 29 probe evidence without executing code from the ZIP."""
import re
import sys
import zipfile
from pathlib import Path

log = Path(sys.argv[1]).read_text(encoding="utf-8")
calls = re.findall(r"Инструмент • (\w+) • ([a-f0-9-]+)", log)
expected = "list unpack tree run read patch diff run analyze write pack".split()
if [name for name, _ in calls] != expected or len(set(uid for _, uid in calls)) != 11:
    raise RuntimeError("Unexpected call sequence or repeated ID")
for mark in ["exit 1 •", "stderr: Error: wrong", "+function add(a,b){return a+b;}",
             "exit 0 •", "PASS 5", "PROBE PASS 11", "• COMPLETED"]:
    if mark not in log:
        raise RuntimeError("No confirmation of " + mark)
with zipfile.ZipFile(sys.argv[2]) as archive:
    if sorted(archive.namelist()) != ["demo/README.md", "demo/main.js"]:
        raise RuntimeError("Unexpected ZIP contents")
    if any(entry.file_size > 8192 for entry in archive.infolist()) or archive.testzip():
        raise RuntimeError("Invalid fixture archive")
    if b"function add(a,b){return a+b;}" not in archive.read("demo/main.js"):
        raise RuntimeError("Wrong addition")
    if archive.read("demo/README.md") != b"Verified addition 3+2=5":
        raise RuntimeError("README not updated")
print("PASS Android scripted provider, 11 unique tool calls and recovered archive")
