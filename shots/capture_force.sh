#!/usr/bin/env bash
# 2.33 forced-update screens against the test license server (signs with the test key, NOT production).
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
field() { tap_text "$1" || return 1; sleep 1; adb shell input text "$2"; sleep 1; adb shell input keyevent KEYCODE_BACK; sleep 1; }
curl -s "http://127.0.0.1:8787/__mode?m=active"; echo
curl -s "http://127.0.0.1:8787/__force?on=0"; echo
curl -s "http://127.0.0.1:8080/__updatemode?v=2.34"; echo
adb shell am start -n com.salimtv.app/.MainActivity
sleep 15
field "رابط السيرفر" "http://10.0.2.2:8080"
field "اسم المستخدم" "demo"
field "كلمة المرور" "demo"
tap_text "دخول" && sleep 20
shot f01-normal-start-no-force
# the server now flags this device: next app start must show the blocking screen
curl -s "http://127.0.0.1:8787/__force?on=1"; echo
adb shell am force-stop com.salimtv.app
adb shell am start -n com.salimtv.app/.MainActivity
sleep 12
shot f02-force-screen
adb shell input keyevent KEYCODE_BACK; sleep 2
adb shell input keyevent KEYCODE_ESCAPE; sleep 2
shot f03-after-back-still-blocked
# offline start with the cached flagged answer: still blocked
adb shell am force-stop com.salimtv.app
adb shell am start -n com.salimtv.app/.MainActivity
sleep 10
shot f04-restart-still-blocked
# flag removed on the server: next start goes through
curl -s "http://127.0.0.1:8787/__force?on=0"; echo
adb shell am force-stop com.salimtv.app
adb shell am start -n com.salimtv.app/.MainActivity
sleep 15
shot f05-flag-off-normal
echo "--- licence server saw:"; curl -s "http://127.0.0.1:8787/__log"; echo
adb logcat -d -t 3000 > shots-out/logcat.txt || true
grep -E "FATAL EXCEPTION|AndroidRuntime" shots-out/logcat.txt | head -20 || true
ls -la shots-out/
