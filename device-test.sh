#!/usr/bin/env bash
# The walk against the page as it serves now: username door, recovery code, restart, sign in again.
set -x

PKG=com.nufena.app
STAMP=$(date +%m%d%H%M)
USERNAME="nufenatest$STAMP"
PASSWORD="NufenaTest2026"

adb wait-for-device
for _ in $(seq 1 60); do
  [ "$(adb shell getprop sys.boot_completed 2>/dev/null | tr -d '\r')" = "1" ] && break
  sleep 5
done
adb shell wm size
adb install -r nufena.apk || { echo "INSTALL FAILED"; exit 0; }
adb logcat -c || true
shot() { adb exec-out screencap -p > "shot-$1.png"; ls -l "shot-$1.png"; }
tap() { echo "tap $1 $2"; adb shell input tap "$1" "$2"; sleep "${3:-2}"; }

adb shell monkey -p $PKG -c android.intent.category.LAUNCHER 1
sleep 25
shot 01-door
tap 935 222 3
shot 02-after-account-tap
tap 200 243 3
shot 03-panel

tap 537 826 1
adb shell input text "$USERNAME"
sleep 1
tap 537 964 1
adb shell input text "$PASSWORD"
sleep 1
shot 04-filled
tap 220 1207 10
shot 05-after-create
tap 220 1207 6
shot 06-after-done
adb shell dumpsys window | grep -E 'mCurrentFocus' || true

adb shell am force-stop $PKG
sleep 2
adb shell monkey -p $PKG -c android.intent.category.LAUNCHER 1
sleep 20
shot 07-after-restart

adb logcat -d -v time -s NufenaWire:V NufenaDoor:V AndroidRuntime:E > logcat-wire.txt || true
adb logcat -d -v time -t 20000 > logcat-full.txt || true
echo "ACCOUNT $USERNAME"
echo "WALK FINISHED"
