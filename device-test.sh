#!/usr/bin/env bash
# A bounded probe: does the live page inside the app respond to a tap at all?
# Coordinates are read off a 728x1578 screenshot of a 1080x2340 device, scale 1080/728 = 1.4835.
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
adb shell monkey -p $PKG -c android.intent.category.LAUNCHER 1
sleep 25
shot() { adb exec-out screencap -p > "shot-$1.png"; ls -l "shot-$1.png"; }
shot 01-open

# 1. A chip on the page: if the composer fills, the WebView is receiving input.
adb shell input tap 383 1012
sleep 3
shot 02-after-chip-tap

# 2. The composer itself, then typing.
adb shell input tap 445 1774
sleep 2
adb shell input text "hello"
sleep 2
shot 03-after-typing

# 3. The account control, tapped twice in case the first lands before the page settles.
adb shell input tap 935 222
sleep 3
shot 04-after-account-tap
adb shell input tap 935 222
sleep 3
shot 05-after-account-tap-2

adb shell dumpsys window | grep -E 'mCurrentFocus' || true
adb logcat -d -v time -t 4000 > logcat-full.txt || true
echo "PROBE FINISHED"
