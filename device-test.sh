#!/usr/bin/env bash
# The walk, with the submit button at the position the filled form actually shows.
set -x

PKG=com.nufena.app
STAMP=$(date +%m%d%H%M)
USERNAME="nufenatest$STAMP"
# The live form's create mode asks for an email address and refuses a bare username, so the walk
# needs an address the form will accept. Set DOOR_EMAIL to run the full walk.
EMAIL="${DOOR_EMAIL:-}"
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
shot 02-drawer
tap 200 243 3
shot 03-panel
tap 709 338 2
shot 04-create-tab
tap 498 540 1
adb shell input text "${EMAIL:-$USERNAME}"
sleep 1
tap 498 725 1
adb shell input text "$PASSWORD"
sleep 1
shot 05-filled
tap 498 1086 10        # Create account, at the position the filled form shows it
shot 06-after-create
tap 498 1086 6         # Done on the recovery-code panel
shot 07-after-done
adb shell dumpsys window | grep -E 'mCurrentFocus' || true

adb shell am force-stop $PKG
sleep 2
adb shell monkey -p $PKG -c android.intent.category.LAUNCHER 1
sleep 20
shot 08-after-restart
tap 935 222 3
shot 09-drawer-after-restart

adb logcat -d -v time -s NufenaWire:V AndroidRuntime:E > logcat-wire.txt || true
adb logcat -d -v time -t 20000 > logcat-full.txt || true
echo "ACCOUNT $USERNAME"
echo "WALK FINISHED"
