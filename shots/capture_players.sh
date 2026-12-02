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
# back out until the home screen (with المستشار الذكي) is showing; if BACKs don't get there
# (locked player swallows keys), force-stop and relaunch into a clean home
ensure_home() {
  local i
  for i in 1 2 3; do
    if dumpui && grep -q 'المستشار الذكي' /tmp/uix.xml; then return 0; fi
    adb shell input keyevent KEYCODE_BACK; sleep 2
  done
  adb shell am force-stop com.salimtv.app; sleep 1
  adb shell wm size 1920x1080; adb shell wm density 240
  adb shell am start -n com.salimtv.app/.MainActivity; sleep 10
  dumpui && grep -q 'المستشار الذكي' /tmp/uix.xml
}
curl -s "http://127.0.0.1:8787/__mode?m=trial20"; echo
adb shell settings put system accelerometer_rotation 0
adb shell am start -n com.salimtv.app/.MainActivity
sleep 15
for attempt in 1 2 3 4; do
  field "رابط السيرفر" "http://10.0.2.2:8080"
  field "اسم المستخدم" "demo"
  field "كلمة المرور" "demo"
  tap_text "دخول" && sleep 20
  echo "LOGIN_ATTEMPT $attempt"
  if dumpui && ! grep -q 'text="دخول"' /tmp/uix.xml; then echo "LOGIN_OK"; break; fi
  adb shell am force-stop com.salimtv.app; sleep 1; adb shell am start -n com.salimtv.app/.MainActivity; sleep 15
done
# switch the emulator to a TV-like size (1920x1080, 720dp wide => not a phone)
adb shell wm size 1920x1080; adb shell wm density 240; sleep 6
adb shell am start -n com.salimtv.app/.MainActivity; sleep 12
relaunch() { adb shell am force-stop com.salimtv.app; sleep 1; adb shell wm size 1920x1080; adb shell wm density 240; adb shell am start -n com.salimtv.app/.MainActivity; sleep 12; }
play_shots() {
  # $1 = prefix: wait for playback, show controls (UP), screenshot, then the bar
  sleep 25; shot "$1-playing"
  adb shell input keyevent KEYCODE_DPAD_UP; sleep 1.5; shot "$1-controls"
  adb shell input keyevent KEYCODE_DPAD_DOWN; sleep 1.5; shot "$1-bar"
}
# MOVIE: D-pad focus test of the seek bar
tap_text "أفلام" && sleep 10
adb shell input tap 110 300; sleep 7
tap_text "تشغيل" || { adb shell input keyevent KEYCODE_DPAD_DOWN; adb shell input keyevent KEYCODE_DPAD_CENTER; }
sleep 25
adb shell input keyevent KEYCODE_DPAD_UP; sleep 1.5; shot k1-controls
adb shell input keyevent KEYCODE_DPAD_DOWN; sleep 1.5; shot k2-bottom-row
adb shell input keyevent KEYCODE_DPAD_UP; sleep 1.5; shot k3-up-from-bottom-row
adb shell input keyevent KEYCODE_DPAD_RIGHT; sleep 0.5; adb shell input keyevent KEYCODE_DPAD_RIGHT; sleep 0.5; adb shell input keyevent KEYCODE_DPAD_RIGHT; sleep 1.5; shot k4-right-x3
adb shell input keyevent KEYCODE_DPAD_LEFT; sleep 1.5; shot k5-left-x1
adb shell input keyevent KEYCODE_DPAD_UP; sleep 1.5; shot k6-up-to-pause
adb shell input keyevent KEYCODE_DPAD_DOWN; sleep 1.5; shot k7-down-from-pause
adb shell input keyevent KEYCODE_DPAD_UP; sleep 1.5; shot k8-up-again
# SERIES: same check
adb shell input keyevent KEYCODE_BACK; sleep 2; adb shell input keyevent KEYCODE_BACK; sleep 2
relaunch
tap_text "مسلسلات" && sleep 10
shot s-list
adb shell input tap 110 300; sleep 7
tap_text "حلقة 2" || adb shell input tap 960 700
sleep 20
adb shell input keyevent KEYCODE_DPAD_UP; sleep 1.5
adb shell input keyevent KEYCODE_DPAD_DOWN; sleep 1.5
adb shell input keyevent KEYCODE_DPAD_UP; sleep 1.5; shot k9-series-up-from-bottom
adb shell input keyevent KEYCODE_DPAD_RIGHT; sleep 1.5; shot k10-series-right
