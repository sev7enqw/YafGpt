#!/usr/bin/env bash
# Run only against an explicitly selected emulator with a disposable lab package.
set -euo pipefail
serial=${ANDROID_SERIAL:?set ANDROID_SERIAL to the test emulator serial}
[[ "$serial" == emulator-[0-9]* ]] || exit 2
device(){ adb -s "$serial" "$@"; }
[[ "$(device shell getprop ro.kernel.qemu | tr -d '\r')" == 1 ]] || exit 2
package=local.yaf.studio.lab
if device shell pm path "$package" | grep -q '^package:'; then
    echo "Use a clean emulator without a previous $package installation." >&2
    exit 2
fi
apk=build/outputs/apk/probe/YafGptStudio-probe.apk
[[ "$(aapt dump badging "$apk" | awk -F"'" '/^package:/{print $2}')" == "$package" ]] || exit 2
device install "$apk"
trap 'device uninstall "$package" >/dev/null' EXIT
mkdir -p out/lab
run(){
    local suite=$1 marker=$2 log="out/lab/$1.log" pid
    device shell am force-stop "$package"
    device shell pm clear "$package" | grep -q Success
    device shell am start -W -n "$package/local.yaf.studio.Probe" --es suite "$suite" >/dev/null
    pid=$(device shell pidof "$package" | tr -d '\r')
    [[ "$pid" =~ ^[0-9]+$ ]] || return 1
    for ((i=0;i<120;i++)); do
        device logcat -d --pid="$pid" -s YafTest AndroidRuntime >"$log"
        if grep -Eq 'YafTest.*failed|FATAL EXCEPTION' "$log"; then cat "$log"; return 1; fi
        if grep -F "$marker" "$log"; then return 0; fi
        sleep 2
    done
    echo "Timeout: $suite" >&2
    return 1
}
run agent 'PASS agent SQLite resume and replay protection'
run background_agent 'PASS background agent:'
run wasm 'PASS isolated WAMR 1024, x86-64 echo, stream'
run curve 'PASS curve PNG'
run python 'PASS isolated MicroPython'
run slides 'PASS background slideshow'
