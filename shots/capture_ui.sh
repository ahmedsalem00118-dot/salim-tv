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
adb shell settings put system accelerometer_rotation 0
adb shell am start -n com.salimtv.app/.MainActivity
sleep 15
field "رابط السيرفر" "http://10.0.2.2:8080"
field "اسم المستخدم" "demo"
field "كلمة المرور" "demo"
tap_text "دخول" && sleep 20
shot u01-home-first
adb shell dumpsys window | grep -i "mCurrentRotation\|cur=" | head -3 > shots-out/rotation.txt
W=$(adb shell wm size | grep -o '[0-9]*x[0-9]*' | tail -1 | cut -dx -f1); H=$(adb shell wm size | grep -o '[0-9]*x[0-9]*' | tail -1 | cut -dx -f2)
echo "size $W x $H" >> shots-out/rotation.txt
tap_text "الأفلام" && sleep 12
shot u02-movies-grid
sleep 2
shot u02b-movies-grid-2s-later
tap_text "قنوات" ; sleep 1
adb shell input keyevent KEYCODE_BACK; sleep 3
shot u03-after-back
tap_text "⟳" && sleep 4
shot u04-rotated
tap_text "الأفلام" && sleep 10
shot u05-movies-other-orientation
tap_text "☰" && sleep 3
shot u06-categories-drawer
adb shell input keyevent KEYCODE_BACK; sleep 2
# play first poster
adb shell input tap $((W/4)) $((H*45/100)); sleep 8
shot u07-detail-or-player
adb shell input tap $((W/2)) $((H/2)); sleep 2
shot u08-player-controls
adb shell input tap $((W/2)) $((H/2)); sleep 2
shot u08b-player-controls-2
adb shell input keyevent KEYCODE_BACK; sleep 2
adb shell input keyevent KEYCODE_BACK; sleep 2
shot u09-back
adb logcat -d -t 3000 > shots-out/logcat.txt || true
grep -E "FATAL EXCEPTION" shots-out/logcat.txt | head -5 || true
