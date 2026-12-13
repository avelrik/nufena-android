#!/usr/bin/env bash
# Drive the installed Nufena app on the emulator and photograph each step.
# Run from the repository root, next to nufena.apk.
set -x

PKG=com.nufena.app

wait_for_boot() {
  adb wait-for-device
  for _ in $(seq 1 60); do
    if [ "$(adb shell getprop sys.boot_completed 2>/dev/null | tr -d '\r')" = "1" ]; then
      echo "boot completed"
      return 0
    fi
    sleep 5
  done
  echo "BOOT TIMED OUT"
  return 1
}

dump() {
  adb shell uiautomator dump /sdcard/ui.xml > /dev/null 2>&1
  adb pull /sdcard/ui.xml ui.xml > /dev/null 2>&1 || adb shell cat /sdcard/ui.xml > ui.xml 2>/dev/null
  echo "--- ui dump: $(wc -c < ui.xml 2>/dev/null) bytes"
}

tap_text() {
  dump
  coords=$(python3 find_node.py ui.xml "$1")
  echo "tap_text '$1' -> [$coords]"
  if [ -n "$coords" ]; then adb shell input tap $coords; sleep 2; fi
}

shot() {
  adb exec-out screencap -p > "shot-$1.png"
  ls -l "shot-$1.png"
}

wait_for_boot || { shot 00-no-boot; exit 0; }
adb shell wm size
adb install -r nufena.apk || { echo "INSTALL FAILED"; shot 00-install-failed; exit 0; }
adb shell pm list packages | grep -i nufena

adb logcat -c || true
adb shell monkey -p $PKG -c android.intent.category.LAUNCHER 1
sleep 20
shot 01-open
adb shell dumpsys window | grep -E 'mCurrentFocus' || true

tap_text "without an account"
sleep 4
shot 02-chat-screen

tap_text "message box"
sleep 3
adb shell input text "Write%sme%sa%spython%sscript%sthat%sdraws%sa%striangle%sand%ssaves%sit%sas%striangle.png"
sleep 3
shot 03-typed

tap_text "Send"
sleep 30
shot 04-answer
sleep 30
shot 05-answer-more

adb shell input keyevent KEYCODE_BACK
sleep 4
shot 06-after-back
adb shell monkey -p $PKG -c android.intent.category.LAUNCHER 1
sleep 15
shot 07-reopened
adb shell dumpsys window | grep -E 'mCurrentFocus' || true
# What the app actually received, kept next to the pictures: the wire log names the worker's own
# events, and the full log catches a crash the screenshots would only show as a blank screen.
adb logcat -d -v time -s NufenaWire:V AndroidRuntime:E > logcat-wire.txt || true
adb logcat -d -v time -t 20000 > logcat-full.txt || true
wc -l logcat-wire.txt logcat-full.txt || true
echo "DEVICE RUN FINISHED"
