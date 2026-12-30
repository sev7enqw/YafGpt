#!/bin/bash
set -eu
: "${ANDROID_NDK_HOME:?}"
tool="$ANDROID_NDK_HOME/toolchains/llvm/prebuilt/linux-x86_64/bin/clang"
mkdir -p out
if [ ! -f out/q.tar.xz ];then
 curl -fsSL https://bellard.org/quickjs/quickjs-2025-09-13-2.tar.xz -o out/q.tar.xz
fi
echo '996c6b5018fc955ad4d06426d0e9cb713685a00c825aa5c0418bd53f7df8b0b4  out/q.tar.xz'|sha256sum -c -
tar xf out/q.tar.xz -C out
q=out/quickjs-2025-09-13
for abi in arm64-v8a x86_64;do
 target=aarch64
 if [ "$abi" = x86_64 ];then target=x86_64;fi
 mkdir -p out/libs/$abi
 "$tool" --target=$target-linux-android29 -Os -fPIC -shared -fvisibility=hidden -Wl,-z,max-page-size=16384 -Wl,--no-undefined -Wl,-z,relro,-z,now -DCONFIG_VERSION='"2025-09-13"' -D_GNU_SOURCE -I"$q" native/runner.c "$q"/{quickjs,cutils,libregexp,libunicode,dtoa}.c -lm -o out/libs/$abi/libstudio.so
done
