#!/usr/bin/env bash
# Which door rendered: the live page or the packaged fallback? The app logs it, and this captures it
# next to a picture of what the panel actually shows.
set -x

PKG=com.nufena.app
adb wait-for-device
for _ in $(seq 1 60); do
  [ "$(adb shell getprop sys.boot_completed 2>/dev/null | tr -d '\r')" = "1" ] && break
  sleep 5
done
adb shell wm size
adb install -r nufena.apk || { echo "INSTALL FAILED"; exit 0; }
adb logcat -c || true
shot() { adb exec-out screencap -p > "shot-$1.png"; ls -l "shot-$1.png"; }
tap() { adb shell input tap "$1" "$2"; sleep "${3:-2}"; }

adb shell monkey -p $PKG -c android.intent.category.LAUNCHER 1
sleep 25
shot 01-door
tap 935 222 3
shot 02-drawer
tap 200 243 3
shot 03-panel

adb logcat -d -v time -s NufenaDoor:V AndroidRuntime:E > logcat-door.txt || true
adb logcat -d -v time -t 8000 > logcat-full.txt || true
cat logcat-door.txt || true
echo "DOOR PROBE FINISHED"
