#!/usr/bin/env bash
set -u
mkdir -p shots-out
adb wait-for-device
adb shell settings put global window_animation_scale 0
adb shell settings put global transition_animation_scale 0
adb shell settings put global animator_duration_scale 0
adb install -r app.apk
shot() { adb exec-out screencap -p > "shots-out/$1.png" && echo "captured $1"; }
bar_visible() {
  adb shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1
  adb pull /sdcard/ui.xml /tmp/ui.xml >/dev/null 2>&1
  grep -q "09:56" /tmp/ui.xml
}
focus_to() {
  local i
  for i in $(seq 1 10); do
    adb shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1
    adb pull /sdcard/ui.xml /tmp/ui.xml >/dev/null 2>&1
    if grep -q "$1" /tmp/ui.xml; then return 0; fi
    adb shell input keyevent KEYCODE_DPAD_RIGHT; sleep 0.5
  done
  echo "FOCUS_MISS: $1"; return 1
}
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
shot u01-home-landscape
adb shell input swipe 320 280 320 60 300; sleep 2
shot u01b-home-landscape-scrolled
adb shell input swipe 320 60 320 280 300; sleep 1
tap_text "أفلام" && sleep 12
shot u02-movies-grid-landscape
sleep 2
shot u02b-movies-grid-2s-later
tap_text "⟳" ; sleep 1
adb shell input keyevent KEYCODE_BACK; sleep 3
tap_text "⟳" && sleep 4
shot u04-home-portrait
tap_text "أفلام" && sleep 10
shot u05-movies-portrait
tap_text "☰" && sleep 3
shot u06-categories-drawer
tap_text "ENGLISH" ; sleep 4
shot u06b-after-category
adb shell input tap 55 250; sleep 8
shot u07-detail
tap_text "تشغيل" || adb shell input tap 160 400; sleep 25
adb shell input tap 160 300; sleep 2
shot u08-player-controls
adb shell input swipe 250 420 250 250 300; shot u08b-swipe-right-volume
sleep 3
adb shell input swipe 70 420 70 250 300; shot u08c-swipe-left-brightness
bar_visible || { adb shell input tap 160 300; sleep 1; }
focus_to "⏲"
shot u08cc-bar-cc
tap_text "⏲" ; sleep 1
shot u08d2-sleep-dialog
tap_text "اكتب الدقائق" ; sleep 1
adb shell input text 7; sleep 1
tap_text "تشغيل" ; sleep 1
shot u08d3-sleep-7min-set
bar_visible && { adb shell input tap 160 300; sleep 1; }
bar_visible || { adb shell input tap 160 300; sleep 1; }
focus_to "🔒"
tap_text "🔒" ; sleep 1
shot u08e-locked
adb shell input tap 160 300; sleep 1
shot u08f-locked-tap-shows-unlock
adb shell input tap 40 320; sleep 2
# --- tap rule: bar visible -> tap hides only; bar hidden -> tap shows bar only (never pauses)
bar_visible || { adb shell input tap 160 300; sleep 1; }
bar_visible && echo "STATE-t01: visible" || echo "STATE-t01: hidden"
shot t01-bar-visible
adb shell input swipe 40 590 250 590 400; sleep 1
shot t02-after-drag-seek-bar
adb shell input tap 160 300; sleep 1
bar_visible && echo "STATE-t03: visible" || echo "STATE-t03: hidden"
shot t03-first-tap-hides-bar-only
sleep 2
adb shell screencap -p /sdcard/t4.png; sleep 3; adb shell screencap -p /sdcard/t5.png
adb shell md5sum /sdcard/t4.png /sdcard/t5.png | awk '{print "PLAYING-CHECK " $1}'
adb shell input tap 160 300; sleep 1
bar_visible && echo "STATE-t04: visible" || echo "STATE-t04: hidden"
shot t04-second-tap-shows-bar
sleep 6
adb shell screencap -p /sdcard/t6.png; sleep 3; adb shell screencap -p /sdcard/t7.png
adb shell md5sum /sdcard/t6.png /sdcard/t7.png | awk '{print "STILL-PLAYING-CHECK " $1}'
adb pull /sdcard/t6.png shots-out/t06-still-playing-1.png >/dev/null 2>&1
adb pull /sdcard/t7.png shots-out/t07-still-playing-2.png >/dev/null 2>&1
adb shell input tap 160 300; sleep 1
adb shell input swipe 150 590 165 590 200; sleep 1
shot t05-small-drag
adb shell input tap 40 320; sleep 2
adb shell input keyevent KEYCODE_BACK; sleep 3
shot u09-back-to-detail
tap_text "تشغيل" || adb shell input tap 160 400; sleep 6
shot u10-resume-dialog
adb shell input keyevent KEYCODE_BACK; sleep 2
adb shell input keyevent KEYCODE_BACK; sleep 2
tap_text "مسلسلات" && sleep 10
tap_text "رقم 151" && sleep 8
shot s01-series-detail-fresh
tap_text "حلقة 3" ; sleep 15
adb shell input keyevent KEYCODE_BACK; sleep 3
shot s02-series-after-watching-ep3
adb shell input swipe 300 280 300 120 300; sleep 1
shot s02b-scrolled
adb shell input swipe 300 120 300 280 300; sleep 1
shot s02c-up
tap_text "⟳" ; sleep 4
shot s03-series-other-orientation
adb logcat -d -t 3000 > shots-out/logcat.txt || true
grep -E "FATAL EXCEPTION" shots-out/logcat.txt | head -5 || true
