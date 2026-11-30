#!/usr/bin/env bash
# Real emulator screens of the 2.15 trial gate against the test license server + mock Xtream.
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
mode() { curl -s "http://127.0.0.1:8787/__mode?m=$1"; echo; }

mode trial3
adb shell am start -n com.salimtv.app/.MainActivity
sleep 15
field "رابط السيرفر" "http://10.0.2.2:8080"
field "اسم المستخدم" "demo"
field "كلمة المرور" "demo"
tap_text "دخول" && sleep 20
shot t01-home-trial-banner
tap_text "تفعيل" && sleep 3
shot t02-activate-screen
adb shell input keyevent KEYCODE_BACK; sleep 1
tap_text "XXXX-XXXX-XXXX" && sleep 1 && adb shell input text "WRONG-CODE-0000" && sleep 1 && adb shell input keyevent KEYCODE_BACK && sleep 1
tap_text "تفعيل" && sleep 4
shot t03-wrong-code
# correct code
tap_text "WRONG" && sleep 1
for i in $(seq 1 15); do adb shell input keyevent KEYCODE_DEL; done
adb shell input text "TEST-CODE-0001"; sleep 1; adb shell input keyevent KEYCODE_BACK; sleep 1
tap_text "تفعيل" && sleep 5
shot t04-activated-home-no-banner
# expired: cached answer is replaced on next start
mode expired
adb shell am force-stop com.salimtv.app
adb shell am start -n com.salimtv.app/.MainActivity
sleep 10
shot t05-trial-ended-lock
# offline with a lock cached: server down
adb shell settings put global airplane_mode_on 1
adb shell am broadcast -a android.intent.action.AIRPLANE_MODE --ez state true
adb shell pm clear com.salimtv.app >/dev/null
adb shell am start -n com.salimtv.app/.MainActivity
sleep 10
shot t06-first-launch-offline
adb shell settings put global airplane_mode_on 0
adb shell am broadcast -a android.intent.action.AIRPLANE_MODE --ez state false
sleep 3
adb logcat -d -t 3000 > shots-out/logcat.txt || true
grep -E "FATAL EXCEPTION|AndroidRuntime" shots-out/logcat.txt | head -20 || true
ls -la shots-out/
