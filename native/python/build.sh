#!/bin/bash
set -eu
cd "$(dirname "$0")/../.."
base=$PWD
mkdir -p out
if [ ! -f out/micropython.tar.gz ]; then
 curl -fsSL https://codeload.github.com/micropython/micropython/tar.gz/refs/tags/v1.30.0 -o out/micropython.tar.gz
fi
echo '486ffc62d446bea359a531936497f16d0c860798e645f287a412834702d4148c  out/micropython.tar.gz' | sha256sum -c -
tmp=$(mktemp -d "${YAF_TMP:-/tmp}/yaf-python.XXXXXXXX")
trap 'rm -rf "$tmp"' EXIT
tar xf out/micropython.tar.gz -C "$tmp" --strip-components=1
cd "$tmp/examples/embedding"
cp "$base/native/python/mpconfigport.h" .
make -f micropython_embed.mk
m=micropython_embed
flags=(-Os -DNDEBUG -fPIC -shared -fvisibility=hidden -I. -I$m -I$m/port -Wl,--no-undefined -Wl,-z,relro,-z,now)
sources=("$base/native/python/bridge.c" $m/py/*.c $m/shared/runtime/*.c $m/port/embed_util.c)
if [ "${1:-}" = host ]; then
 gcc "${flags[@]}" -I"$JAVA_HOME/include" -I"$JAVA_HOME/include/linux" "${sources[@]}" -lm -o "$base/out/libpythonstudio.so"
else
 for abi in arm64-v8a x86_64; do
  target=aarch64
  if [ "$abi" = x86_64 ];then target=x86_64;fi
  mkdir -p "$base/out/libs/$abi"
  "$ANDROID_NDK_HOME/toolchains/llvm/prebuilt/linux-x86_64/bin/clang" --target=$target-linux-android29 "${flags[@]}" -Wl,-z,max-page-size=16384 "${sources[@]}" -lm -o "$base/out/libs/$abi/libpythonstudio.so"
 done
fi
