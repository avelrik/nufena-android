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
adb shell wm size
adb install -r nufena.apk || { echo "INSTALL FAILED"; exit 0; }
adb logcat -c || true
shot(){ adb exec-out screencap -p > "shot-$1.png"; }
tap(){ echo "TAP $1 $2"; adb shell input tap "$1" "$2"; sleep "${3:-2}"; }
hidekbd(){ adb shell input keyevent 4; sleep 1; }

adb shell monkey -p $PKG -c android.intent.category.LAUNCHER 1
sleep 25
shot 01-app
tap 990 224 3
shot 02-account-tap
tap 190 244 3
shot 03-panel
tap 462 650 3
shot 04-signup-mode

tap 540 340 1
adb shell input text "$USERNAME"; hidekbd
shot 05-username-typed
tap 540 465 1
adb shell input text "$PASSWORD"; hidekbd
shot 06-both-typed

tap 540 340 1
adb shell input keyevent 66
sleep 10
shot 07-recovery-code

tap 206 815 3; shot 08a-after-done
tap 206 870 3; shot 08b-after-done
tap 206 760 3; sleep 3; shot 09-after-done

tap 400 1780 2
adb shell input text 'What%sis%s17%stimes%s23'
sleep 1
adb shell input keyevent 66
sleep 50
shot 10-answer

adb shell am force-stop $PKG
sleep 2
adb shell monkey -p $PKG -c android.intent.category.LAUNCHER 1
sleep 22
shot 11-after-restart

tap 990 224 3
shot 12-drawer-signedin
tap 190 1480 3; shot 13a-signout
tap 190 1420 3; shot 13b-signout
tap 540 1480 3; sleep 3; shot 14-signed-out

tap 990 224 3
tap 190 244 3
shot 15-panel-again
tap 540 386 1
adb shell input text "$USERNAME"; hidekbd
tap 540 512 1
adb shell input text "$PASSWORD"; hidekbd
shot 16-signin-filled
tap 206 650 12
shot 17-signed-in

adb logcat -d -v time -s NufenaWire:V NufenaDoor:V AndroidRuntime:E > logcat-wire.txt || true
adb logcat -d -v time -t 20000 > logcat-full.txt || true
echo "ACCOUNT $USERNAME"
echo "WALK FINISHED"
