#!/bin/bash
set -euo pipefail
mkdir -p out/x64
for name in hello upper; do
    as --64 examples/x64/$name.s -o out/x64/$name.o
    ld -m elf_x86_64 -static -s -o out/x64/$name out/x64/$name.o
done
javac -encoding UTF-8 -d out/x64 src/local/yaf/studio/X64Guest.java tests/X64Checks.java
timeout 45 java -Xmx128m -cp out/x64 local.yaf.studio.X64Checks
