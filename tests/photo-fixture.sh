#!/bin/bash
set -eu
mkdir -p out/photo-test
day=${1:-$(date -u +%Y:%m)}':15 12:00:00'
# Minimal TIFF IFD with DateTime, DateTimeOriginal and DateTimeDigitized.
printf 'Exif\000\000II\052\000\010\000\000\000\002\000\062\001\002\000\024\000\000\000\104\000\000\000\151\207\004\000\001\000\000\000\046\000\000\000\000\000\000\000\002\000\003\220\002\000\024\000\000\000\104\000\000\000\004\220\002\000\024\000\000\000\104\000\000\000\000\000\000\000%s\000' "$day" >out/photo-test/capture.exif
convert -size 320x240 gradient:navy-orange out/photo-test/base.jpg
{
 printf '\377\330\377\341\000\140'
 cat out/photo-test/capture.exif
 tail -c +3 out/photo-test/base.jpg
} >out/photo-test/StudioFixture.jpg
test "$(identify -format '%[EXIF:DateTimeOriginal]' out/photo-test/StudioFixture.jpg)" = "$day"
echo "$day"
