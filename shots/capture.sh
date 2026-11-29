#!/usr/bin/env bash
# Capture real Salim TV 2.13 screens in the emulator against the local mock.
set -u
mkdir -p shots-out
adb wait-for-device
adb shell settings put global window_animation_scale 0
adb shell settings put global transition_animation_scale 0
adb shell settings put global animator_duration_scale 0

adb install -r app.apk

shot() { adb exec-out screencap -p > "shots-out/$1.png" && echo "captured $1"; }

tap_text() {
  local want="$1" tries=0 coords=""
  while [ $tries -lt 4 ]; do
    adb shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1
    adb pull /sdcard/ui.xml /tmp/ui.xml >/dev/null 2>&1
    coords=$(python3 shots/tap.py /tmp/ui.xml "$want") && break
    tries=$((tries + 1)); sleep 2
  done
  if [ -z "$coords" ]; then echo "TAP_MISS: $want"; return 1; fi
  adb shell input tap $coords
}

adb shell am start -n com.salimtv.app/.MainActivity
sleep 20

# Release APK is not debuggable, so log in through the UI against the local mock.
login_field() {
  tap_text "$1" || return 1
  sleep 1
  adb shell input text "$2"
  sleep 1
  adb shell input keyevent KEYCODE_BACK
  sleep 1
}
login_field "رابط السيرفر" "http://10.0.2.2:8080"
login_field "اسم المستخدم" "demo"
login_field "كلمة المرور" "demo"
tap_text "دخول" && sleep 25
shot 01-home

tap_text "مباشر" && sleep 10 && shot 02-live

# D-pad demo: move down the sidebar (focus ring + one-line names), then OK
adb shell input keyevent KEYCODE_DPAD_DOWN
sleep 1
adb shell input keyevent KEYCODE_DPAD_DOWN
sleep 3
shot 03-live-sidebar-focus
adb shell input keyevent KEYCODE_DPAD_CENTER
sleep 4
shot 04-live-ok-jumps-to-grid

# exit the player if the D-pad demo opened it
adb shell input keyevent KEYCODE_BACK
sleep 3
adb shell input keyevent KEYCODE_BACK
sleep 3
tap_text "أفلام" && sleep 12 && shot 05-movies
# Crash repro: open the "الكل" row with a 16k-movie catalog, then check the app is alive
tap_text "الكل" && sleep 25 && shot 05b-movies-all
adb shell pidof com.salimtv.app > /tmp/pid.txt || true
echo "APP_PID=$(cat /tmp/pid.txt)"
adb logcat -d -t 4000 > shots-out/logcat.txt || true
grep -E "FATAL EXCEPTION|AndroidRuntime|ANR in com.salimtv|OutOfMemory" shots-out/logcat.txt | head -30 || true

ls -la shots-out/
