#!/bin/bash
set -eu
d=$(mktemp -d)
trap 'rm -rf "$d"' EXIT
javac -encoding UTF-8 -d "$d" src/local/yaf/studio/{Session,Protocol,Plan}.java tests/Checks.java
java -cp "$d" local.yaf.studio.Checks
