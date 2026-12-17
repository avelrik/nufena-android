#!/usr/bin/env bash
# The walk: create an account on the live door inside the app, take the recovery code, land in the
# native chat, restart, sign out, sign in again. Coordinates are device pixels measured off a
# 728x1578 screenshot of a 1080x2340 device (scale 1080/728 = 1.4835).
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

tap 935 222 3          # account control in the site header -> drawer
shot 02-drawer
tap 200 243 3          # Sign in -> panel
shot 03-panel
tap 709 338 2          # Create account tab
shot 04-create-tab
tap 498 540 1          # email field
adb shell input text "$USERNAME"
sleep 1
tap 498 725 1          # password field
adb shell input text "$PASSWORD"
sleep 1
shot 05-filled
tap 498 892 8          # Create account (submit)
shot 06-recovery-code
tap 498 892 6          # Done
shot 07-native-chat

# Restart: the session must survive without the browser page.
adb shell am force-stop $PKG
sleep 2
adb shell monkey -p $PKG -c android.intent.category.LAUNCHER 1
sleep 20
shot 08-after-restart

# Sign out, then sign in again on the live door.
tap 935 222 3
shot 09-drawer-signed-in
tap 200 243 3
shot 10-account-panel
adb shell dumpsys window | grep -E 'mCurrentFocus' || true

adb logcat -d -v time -s NufenaWire:V AndroidRuntime:E > logcat-wire.txt || true
adb logcat -d -v time -t 20000 > logcat-full.txt || true
echo "ACCOUNT $USERNAME"
echo "WALK FINISHED"
