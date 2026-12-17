#!/usr/bin/env bash
set -x
PKG=com.nufena.app
STAMP=$(date +%m%d%H%M)
USERNAME="nufena$STAMP"
PASSWORD="NufenaTest2026"
adb wait-for-device
for _ in $(seq 1 60); do
  [ "$(adb shell getprop sys.boot_completed 2>/dev/null | tr -d '\r')" = "1" ] && break
  sleep 5
done
adb install -r nufena.apk || { echo "INSTALL FAILED"; exit 0; }
adb logcat -c || true

shot(){ adb exec-out screencap -p > "shot-$1.png"; }
tap(){ echo "TAP $1 $2"; adb shell input tap "$1" "$2"; sleep "${3:-2}"; }
hidekbd(){ adb shell input keyevent 4; sleep 1; }
launch(){ adb shell monkey -p $PKG -c android.intent.category.LAUNCHER 1; }

if [ -f cap-mode ]; then
  # The 180-second cap: create an account, leave the code on screen, and let the door close itself.
  # Every action is followed by a screenshot before the next one, and nothing here sends BACK.
  launch
  sleep 25
  shot shot-cap-01-app
  tap 990 224 4
  shot shot-cap-02-drawer
  tap 190 244 4
  shot shot-cap-03-gate
  tap 462 650 3
  shot shot-cap-04-create-mode
  tap 540 386 1
  adb shell input text "$USERNAME"; hidekbd
  shot shot-cap-05-username
  tap 540 519 1
  adb shell input text "$PASSWORD"; hidekbd
  shot shot-cap-06-both
  tap 206 759 6
  shot shot-cap-07-code-t0
  sleep 55; shot shot-cap-08-t55
  sleep 55; shot shot-cap-09-t110
  sleep 55; shot shot-cap-10-t165
  sleep 25; shot shot-cap-11-t190
  sleep 20; shot shot-cap-12-t210
  adb logcat -d -v time -s NufenaDoor:V NufenaWire:V AndroidRuntime:E > logcat-wire.txt || true
  adb logcat -d -v time -t 20000 > logcat-full.txt || true
  echo "CAP ACCOUNT $USERNAME"
  echo "CAP FINISHED"
  exit 0
fi

launch
sleep 25
shot 01-app
tap 990 224 3
shot 02-signin-control
tap 190 244 3
shot 03-panel
tap 462 650 3
shot 04-create-mode
tap 540 386 1
adb shell input text "$USERNAME"; hidekbd
shot 05-username
tap 540 519 1
adb shell input text "$PASSWORD"; hidekbd
shot 06-both
tap 206 759
sleep 8
shot 07-recovery-code
sleep 20
shot 08-code-still-there

tap 206 740 4; shot 09a-done
sleep 3; shot 09b-after-done

# Ask through the suggestion chip: no keyboard, no edge gestures, the same question the worker answered before.
tap 540 1025 3
sleep 55
shot 10-answer

adb shell am force-stop $PKG
sleep 2
launch
sleep 22
shot 11-after-restart

# The header's menu control opens the Account panel; Sign out is the text button under Vault.
tap 83 232 4
shot 12-account-panel
tap 140 1147 4; shot 13-signout
sleep 2; shot 14-after-signout

adb shell am force-stop $PKG
sleep 2
launch
sleep 26
shot 15-signed-out
tap 990 224 4
shot 16-drawer
tap 190 244 4
shot 16b-gate
tap 540 386 1
adb shell input text "$USERNAME"; hidekbd
shot 16c-username
tap 540 519 1
adb shell input text "$PASSWORD"; hidekbd
shot 17-filled
tap 206 650 14
shot 18-signed-in

# A session restored on the first relaunch can be a cached render, so relaunch a second time.
adb shell am force-stop $PKG
sleep 2
launch
sleep 26
shot 19-relaunch-again

adb logcat -d -v time -s NufenaWire:V NufenaDoor:V AndroidRuntime:E > logcat-wire.txt || true
adb logcat -d -v time -t 20000 > logcat-full.txt || true
echo "ACCOUNT $USERNAME"
echo "WALK FINISHED"
