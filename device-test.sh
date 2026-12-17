#!/usr/bin/env bash
# Drive the installed Nufena app on the emulator and photograph each step.
# Run from the repository root, next to nufena.apk.
set -x

PKG=com.nufena.app
STAMP=$(date +%m%d%H%M)
USERNAME="nufenatest$STAMP"
PASSWORD="NufenaTest2026"

wait_for_boot() {
  adb wait-for-device
  for _ in $(seq 1 60); do
    if [ "$(adb shell getprop sys.boot_completed 2>/dev/null | tr -d '\r')" = "1" ]; then
      echo "boot completed"; return 0
    fi
    sleep 5
  done
  echo "BOOT TIMED OUT"; return 1
}

dump() {
  adb shell uiautomator dump /sdcard/ui.xml > /dev/null 2>&1
  adb pull /sdcard/ui.xml ui.xml > /dev/null 2>&1 || adb shell cat /sdcard/ui.xml > ui.xml 2>/dev/null
  echo "--- ui dump: $(wc -c < ui.xml 2>/dev/null) bytes"
}

# Tap the centre of the first node whose text or content-desc contains any of the given phrases.
tap_any() {
  dump
  for phrase in "$@"; do
    coords=$(python3 find_node.py ui.xml "$phrase")
    if [ -n "$coords" ]; then
      echo "tap_any matched '$phrase' -> [$coords]"
      adb shell input tap $coords
      sleep 2
      return 0
    fi
  done
  echo "tap_any: no match for $*"
  return 1
}

shot() { adb exec-out screencap -p > "shot-$1.png"; ls -l "shot-$1.png"; }

wait_for_boot || { shot 00-no-boot; exit 0; }
adb shell wm size
adb install -r nufena.apk || { echo "INSTALL FAILED"; shot 00-install-failed; exit 0; }
adb shell pm list packages | grep -i nufena

adb logcat -c || true
adb shell monkey -p $PKG -c android.intent.category.LAUNCHER 1
sleep 25
shot 01-door-live-page
adb shell dumpsys window | grep -E 'mCurrentFocus' || true
dump; head -c 3000 ui.xml || true

# The form is the live site: a username, a password, Create account, and the Google button.
tap_any "Username" "username" "Type your username"
sleep 1
adb shell input text "$USERNAME"
sleep 1
tap_any "Password" "password" "Type your password"
sleep 1
adb shell input text "$PASSWORD"
sleep 1
shot 02-filled
tap_any "Create account" "Create" "Sign up"
sleep 6
shot 03-after-create
dump; head -c 3000 ui.xml || true

# The recovery code is shown once; Done is the only way out of it.
tap_any "Done" "done"
sleep 5
shot 04-after-done
dump; head -c 2000 ui.xml || true

# Signed in: the native chat, not the site.
tap_any "message box" "Ask Nufena anything"
sleep 2
adb shell input text "What%sist%s17%s*%s23"
sleep 2
shot 05-typed
tap_any "Send"
sleep 25
shot 06-answer

# Restart with the app's own storage: the session has to survive without the browser.
adb shell am force-stop $PKG
sleep 2
adb shell monkey -p $PKG -c android.intent.category.LAUNCHER 1
sleep 18
shot 07-reopened
dump; head -c 2000 ui.xml || true

# Sign out, then sign in again with the same account.
tap_any "Menu" "Open navigation menu"
sleep 2
tap_any "Account"
sleep 2
shot 08-account
tap_any "Sign out"
sleep 4
shot 09-signed-out
tap_any "Open the sign-in page" "Sign in"
sleep 8
shot 10-door-again
tap_any "Username" "username" "Type your username"
sleep 1
adb shell input text "$USERNAME"
sleep 1
tap_any "Password" "password" "Type your password"
sleep 1
adb shell input text "$PASSWORD"
sleep 1
tap_any "Sign in" "Log in"
sleep 8
shot 11-signed-in-again
dump; head -c 2000 ui.xml || true

adb logcat -d -v time -s NufenaWire:V AndroidRuntime:E > logcat-wire.txt || true
adb logcat -d -v time -t 20000 > logcat-full.txt || true
wc -l logcat-wire.txt logcat-full.txt || true
echo "ACCOUNT $USERNAME"
echo "DEVICE RUN FINISHED"
