#!/usr/bin/env bash
# Drive the installed Nufena app on the emulator and photograph each step.
# The door is the live site page, so this signs up the way a person would, on the page itself.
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

type_into() {
  tap_any "$@" || return 1
  sleep 1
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

# The door is the site itself. Its controls carry aria-labels, and those are the only things the
# page exposes to Android's accessibility tree, so the account control is the way in.
tap_any "Chats, files and settings" "Sign in to keep this chat"
sleep 3
shot 02-account-panel
dump; head -c 3000 ui.xml || true

# Switch the panel to creating an account.
tap_any "Create an account"
sleep 2
shot 03-create-mode

type_into "your username" "Username"
adb shell input text "$USERNAME"
sleep 1
type_into "Your password" "Password"
adb shell input text "$PASSWORD"
sleep 1
shot 04-filled

tap_any "Create account"
sleep 8
shot 05-recovery-code
dump; head -c 2500 ui.xml || true

tap_any "Done"
sleep 6
shot 06-native-chat
dump; head -c 2000 ui.xml || true

# A question, to prove the native chat is the thing running now.
tap_any "message box" "Draw a fox in the snow"
sleep 2
adb shell input text "What%sis%s17%s*%s23"
sleep 2
shot 07-typed
tap_any "Send"
sleep 25
shot 08-answer

# Restart: the session has to survive without the browser page.
adb shell am force-stop $PKG
sleep 2
adb shell monkey -p $PKG -c android.intent.category.LAUNCHER 1
sleep 20
shot 09-reopened
dump; head -c 2000 ui.xml || true

# Sign out, then sign in again on the live page.
tap_any "Menu" "Open navigation menu" "Chats, files and settings"
sleep 2
tap_any "Account"
sleep 2
shot 10-account
tap_any "Sign out"
sleep 5
shot 11-signed-out
tap_any "Open the sign-in page" "Sign in"
sleep 8
shot 12-door-again
type_into "your username" "Username"
adb shell input text "$USERNAME"
sleep 1
type_into "Your password" "Password"
adb shell input text "$PASSWORD"
sleep 1
tap_any "Sign in"
sleep 10
shot 13-signed-in-again
dump; head -c 2000 ui.xml || true

adb logcat -d -v time -s NufenaWire:V AndroidRuntime:E > logcat-wire.txt || true
adb logcat -d -v time -t 20000 > logcat-full.txt || true
wc -l logcat-wire.txt logcat-full.txt || true
echo "ACCOUNT $USERNAME"
echo "DEVICE RUN FINISHED"
