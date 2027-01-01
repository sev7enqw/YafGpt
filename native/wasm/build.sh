#!/bin/bash
set -euo pipefail
cd "$(dirname "$0")/../.."
mkdir -p out
if [[ ! -f out/wamr.tgz ]]; then
    curl -fsSL https://codeload.github.com/bytecodealliance/wasm-micro-runtime/tar.gz/refs/tags/WAMR-2.4.4 -o out/wamr.tgz
fi
echo '03ad51037f06235577b765ee042a462326d8919300107af4546719c35525b298  out/wamr.tgz' | sha256sum -c -
export PATH="${ANDROID_HOME:-/nonexistent}/cmake/3.22.1/bin:$PATH"
tmp=$(mktemp -d)
trap 'rm -rf "$tmp"' EXIT
tar -xzf out/wamr.tgz -C "$tmp" --strip-components=1
build(){
    local abi=$1 dest=$2
    shift 2
    cmake -G Ninja -S native/wasm -B "$tmp/build-$abi" -DWAMR_ROOT_DIR="$tmp" -DCMAKE_BUILD_TYPE=MinSizeRel "$@"
    cmake --build "$tmp/build-$abi" --parallel 3
    mkdir -p "$dest"
    cp "$tmp/build-$abi/libyafwasm.so" "$dest/"
}
if [[ ${1:-} == host ]]; then
    build host out
else
    toolchain="$ANDROID_NDK_HOME/build/cmake/android.toolchain.cmake"
    if [[ ! -f "$toolchain" ]]; then
        echo "Using Android NDK clang directly for WAMR (Linux x86_64, API 29)"
        toolchain="$PWD/native/wasm/ndk-clang.cmake"
    fi
    for abi in arm64-v8a x86_64;do
        build "$abi" "out/libs/$abi" -DCMAKE_TOOLCHAIN_FILE="$toolchain" -DANDROID_ABI="$abi" -DANDROID_PLATFORM=android-29
    done
fi
