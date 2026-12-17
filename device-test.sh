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

tap 206 1034 3; shot 09a-done
tap 206 1090 3; shot 09b-done
tap 206 980 3; sleep 2; shot 09c-done

tap 400 2023 2
adb shell input text 'What%sis%s17%stimes%s23'
sleep 1
hidekbd
tap 991 2028
sleep 55
shot 10-answer

adb shell am force-stop $PKG
sleep 2
launch
sleep 22
shot 11-after-restart

tap 83 232 3
shot 12-drawer
tap 540 1428 3; shot 13a-signout
tap 540 1500 3; shot 13b-signout
tap 540 1350 3; sleep 2; shot 14-after-signout

adb shell am force-stop $PKG
sleep 2
launch
sleep 20
shot 15-signed-out
tap 990 224 3
tap 190 244 3
shot 16-panel-again
tap 540 386 1
adb shell input text "$USERNAME"; hidekbd
tap 540 519 1
adb shell input text "$PASSWORD"; hidekbd
shot 17-filled
tap 206 650 14
shot 18-signed-in

adb logcat -d -v time -s NufenaWire:V NufenaDoor:V AndroidRuntime:E > logcat-wire.txt || true
adb logcat -d -v time -t 20000 > logcat-full.txt || true
echo "ACCOUNT $USERNAME"
echo "WALK FINISHED"
