#!/usr/bin/env bash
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
curl -s "http://127.0.0.1:8787/__mode?m=trial20"; echo
scroll() { for i in 1 2 3 4; do adb shell input swipe 160 520 160 160 300; sleep 1; done; sleep 1; }
launch() { adb shell am force-stop com.salimtv.app; adb shell am start -n com.salimtv.app/.MainActivity; sleep 15; }
adb shell am start -n com.salimtv.app/.MainActivity
sleep 15
field "رابط السيرفر" "http://10.0.2.2:8080"
field "اسم المستخدم" "demo"
field "كلمة المرور" "demo"
tap_text "دخول" && sleep 20
shot h01-home-trial-20
scroll
shot h01b-home-trial-20-scrolled
curl -s "http://127.0.0.1:8787/__mode?m=trial3"; echo
launch
shot h02-home-trial-3
scroll
shot h02b-home-trial-3-scrolled
curl -s "http://127.0.0.1:8787/__mode?m=trial20"; echo
launch
tap_text "الإعدادات" && sleep 3
tap_text "إدخال كود تفعيل" && sleep 3
tap_text "XXXX-XXXX-XXXX" && sleep 1 && adb shell input text "TEST-CODE-0001" && sleep 1 && adb shell input keyevent KEYCODE_BACK && sleep 1
tap_text "تفعيل" && sleep 5
launch
shot h03-home-activated
scroll
shot h03b-home-activated-scrolled
adb logcat -d -t 3000 > shots-out/logcat.txt || true
grep -E "FATAL EXCEPTION" shots-out/logcat.txt | head -5 || true
