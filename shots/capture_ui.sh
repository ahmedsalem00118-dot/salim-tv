#!/usr/bin/env bash
set -u
mkdir -p shots-out
adb wait-for-device
adb shell settings put global window_animation_scale 0
adb shell settings put global transition_animation_scale 0
adb shell settings put global animator_duration_scale 0
adb install -r app.apk
shot() { adb exec-out screencap -p > "shots-out/$1.png" && echo "captured $1"; }
dumpui() { rm -f /tmp/uix.xml; adb shell uiautomator dump /sdcard/uix.xml >/dev/null 2>&1 && adb pull /sdcard/uix.xml /tmp/uix.xml >/dev/null 2>&1 && test -s /tmp/uix.xml; }
bar_visible() { dumpui && grep -q 'text="صوت"' /tmp/uix.xml; }
has_text() { dumpui && grep -q "text=\"$1\"" /tmp/uix.xml; }
state() { bar_visible && echo "STATE-$1: visible" || echo "STATE-$1: hidden"; }
show_bar() { local i; if bar_visible; then adb shell input tap 160 180; sleep 0.6; fi; for i in 1 2 3; do bar_visible && return 0; adb shell input tap 160 180; sleep 0.7; done; bar_visible; }
reach_btn() { local r i; for r in 1 2 3; do show_bar || return 1; for i in 1 2 3 4; do adb shell input keyevent KEYCODE_DPAD_RIGHT; sleep 0.4; done; has_text "$1" && return 0; done; echo "REACH_MISS: $1"; return 1; }
tap_text() {
  local want="$1" tries=0 coords=""
  while [ $tries -lt 4 ]; do
    adb shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1
    adb pull /sdcard/ui.xml /tmp/ui.xml >/dev/null 2>&1
    coords=$(python3 shots/tap.py /tmp/ui.xml "$want") && break
    tries=$((tries + 1)); sleep 2
  done
  if [ -z "$coords" ]; then echo "TAP_MISS: $want"; return 1; fi
  echo "TAP_HIT: $want $coords"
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
adb shell input tap 160 180; sleep 2
shot u08-player-controls
adb shell input swipe 250 420 250 250 300; shot u08b-swipe-right-volume
sleep 3
adb shell input swipe 70 420 70 250 300; shot u08c-swipe-left-brightness
show_bar
shot u08cc-bar-cc
dumpui && grep -o 'text="[^"]*"' /tmp/uix.xml | head -50 | sed 's/^/TEXT-DUMP /'
tap_text "⏲" || adb shell input tap 178 618
sleep 1
dumpui && grep -q "مؤقت النوم" /tmp/uix.xml && echo "SLEEPDLG: yes" || echo "SLEEPDLG: no"
shot u08d2-sleep-dialog
tap_text "اكتب الدقائق" ; sleep 1
adb shell input text 7; sleep 1
tap_text "تشغيل" ; sleep 1
shot u08d3-sleep-7min-set
show_bar
tap_text "🔒" || adb shell input tap 82 60
sleep 1
state lock
shot u08e-locked
adb shell input tap 160 180; sleep 1
shot u08f-locked-tap-shows-unlock
adb shell input tap 40 320; sleep 2
# download: tap the bar download button and verify the file lands
show_bar
tap_text "⬇" || { reach_btn "⬇" && tap_text "⬇"; }
sleep 12
adb shell ls -l /sdcard/Download/ 2>&1 | sed 's/^/DL-LIST /'
shot u08g-download-started
# --- tap rule: bar visible -> tap hides only; bar hidden -> tap shows bar only (never pauses)
show_bar
state t01
shot t01-bar-visible
adb shell input tap 160 180; sleep 0.6
state t03
shot t03-first-tap-hides-bar-only
adb shell input tap 160 180; sleep 0.6
state t04
shot t04-second-tap-shows-bar
adb shell screencap -p /sdcard/t4.png; sleep 5; adb shell screencap -p /sdcard/t5.png
adb shell md5sum /sdcard/t4.png /sdcard/t5.png | awk '{print "PLAYING-CHECK " $1}'
sleep 7
state auto
shot t04b-auto-hidden
adb shell screencap -p /sdcard/t6.png; sleep 3; adb shell screencap -p /sdcard/t7.png
adb shell md5sum /sdcard/t6.png /sdcard/t7.png | awk '{print "STILL-PLAYING-CHECK " $1}'
adb pull /sdcard/t6.png shots-out/t06-still-playing-1.png >/dev/null 2>&1
adb pull /sdcard/t7.png shots-out/t07-still-playing-2.png >/dev/null 2>&1
show_bar
adb shell input swipe 40 580 250 580 400; sleep 1
shot t02-after-drag-seek-bar
adb shell input tap 160 180; sleep 0.6
state postdrag1
adb shell input tap 160 180; sleep 3
state postdrag2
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
# 2.21: home Continue Watching row + section default to Continue Watching after playback
# (fresh launch: deterministic home landing, resume data persists in storage)
adb shell am start -n com.salimtv.app/.MainActivity; sleep 10
tap_text "الرئيسية" ; sleep 4
adb shell input swipe 320 220 320 90 400; sleep 1
adb shell input swipe 320 220 320 90 400; sleep 1
adb shell input swipe 320 220 320 90 400; sleep 2
shot u13-home-continue-watching
tap_text "أفلام" && sleep 6
shot u14-movies-default-cont
adb logcat -d -t 3000 > shots-out/logcat.txt || true
grep -E "FATAL EXCEPTION" shots-out/logcat.txt | head -5 || true
