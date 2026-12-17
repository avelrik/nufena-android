#!/usr/bin/env bash
# Open the door's sign-in panel inside the app and photograph it, so the next step can tap real
# positions instead of guessed ones. Coordinates are device pixels read off a 728x1578 screenshot
# of a 1080x2340 device (scale 1080/728 = 1.4835).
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
adb shell monkey -p $PKG -c android.intent.category.LAUNCHER 1
sleep 25
shot 01-open

# The account control in the site's header opens the drawer.
adb shell input tap 935 222
sleep 3
shot 02-drawer

# "Sign in" at the top of the drawer opens the panel.
adb shell input tap 200 243
sleep 3
shot 03-panel

# Switch to the create tab (right-hand tab in the panel).
adb shell input tap 758 862
sleep 2
shot 04-create-tab

adb shell dumpsys window | grep -E 'mCurrentFocus' || true
adb logcat -d -v time -t 3000 > logcat-full.txt || true
echo "PANEL PROBE FINISHED"
