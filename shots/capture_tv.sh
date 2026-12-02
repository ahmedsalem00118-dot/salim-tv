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
field "رابط السيرفر" "http://10.0.2.2:8080"
field "اسم المستخدم" "demo"
field "كلمة المرور" "demo"
tap_text "دخول" && sleep 20
# switch the emulator to a TV-like size (1920x1080, 720dp wide => not a phone)
adb shell wm size 1920x1080; adb shell wm density 240; sleep 6
adb shell am start -n com.salimtv.app/.MainActivity; sleep 12
shot tv01-home
tap_text "تحديث المحتوى" && sleep 12
shot tv01c-after-content-refresh
tap_text "أفلام" && sleep 10
shot tv02-movies-category-list
sleep 2
adb shell input tap 110 300; sleep 7
shot tv03-detail
tap_text "تشغيل" || { adb shell input keyevent KEYCODE_DPAD_DOWN; adb shell input keyevent KEYCODE_DPAD_CENTER; }
sleep 25
shot tv04-player-playing
adb shell input keyevent KEYCODE_DPAD_UP; sleep 1.5
state tvA-controls-after-UP
shot tv05-controls-shown
adb shell input keyevent KEYCODE_DPAD_DOWN; sleep 1.5
state tvB-after-DOWN
shot tv06-after-DOWN-focus-on-bar
adb shell input keyevent KEYCODE_DPAD_RIGHT; sleep 1
adb shell input keyevent KEYCODE_DPAD_RIGHT; sleep 1
state tvC-after-RIGHT
shot tv07-bar-focus-moved-right
adb shell input keyevent KEYCODE_DPAD_UP; sleep 1
state tvD-after-UP-back
shot tv08-back-to-orbs
# volume boost button (2.25): tap x1 -> x1.5 and verify the label flips
tap_text "صوت 1x" && sleep 1.5
shot tv08b-boost-x15
dumpui && grep -q 'صوت 1.5x' /tmp/uix.xml && echo "STATE-boost-x15: visible" || echo "STATE-boost-x15: hidden"
adb shell screencap -p /sdcard/t4.png; sleep 4; adb shell screencap -p /sdcard/t5.png
adb shell md5sum /sdcard/t4.png /sdcard/t5.png | awk '{print "PLAYING-CHECK " $1}'
adb shell input keyevent KEYCODE_BACK; sleep 1.5
state tvE-after-BACK-1
adb shell input keyevent KEYCODE_BACK; sleep 3
shot tv09-back-to-detail
adb shell input keyevent KEYCODE_DPAD_CENTER
sleep 8
state tvF-resume-open
shot tv10-resume-dialog-focus
adb shell input keyevent KEYCODE_DPAD_RIGHT; sleep 1
shot tv11-resume-right
adb shell input keyevent KEYCODE_DPAD_LEFT; sleep 1
adb shell input keyevent KEYCODE_DPAD_CENTER; sleep 4
shot tv12-after-resume-OK
dumpui && grep -c 'كنت واقف' /tmp/uix.xml | sed 's/^/RESUME-DIALOG-LEFT-COUNT /'
# 2nd resume + sleep dialog + lock with the remote
adb shell input keyevent KEYCODE_DPAD_UP; sleep 1.5
tap_text "⏲"; sleep 1.5
state tvG-sleep-dialog-open
shot tv13-sleep-dialog
adb shell input keyevent KEYCODE_DPAD_RIGHT; sleep 1
dumpui && grep -c 'text="+10s"' /tmp/uix.xml | sed 's/^/SEEK-LEAK-COUNT /'
shot tv14-sleep-dialog-after-RIGHT
adb shell input keyevent KEYCODE_BACK; sleep 1.5
adb shell input keyevent KEYCODE_DPAD_UP; sleep 1.5
for k in UP UP LEFT RIGHT; do adb shell input keyevent KEYCODE_DPAD_$k; sleep 0.6; done
shot tv14b-focus-on-lock
adb shell input keyevent KEYCODE_DPAD_CENTER; sleep 1.5
state tvH-locked
shot tv15-locked
adb shell input keyevent KEYCODE_DPAD_CENTER; sleep 1.5
shot tv16-locked-OK-shows-unlock
adb shell input keyevent KEYCODE_DPAD_CENTER; sleep 1.5
state tvI-unlocked-controls
shot tv17-unlocked
# --- update flow (2.24) ---
for i in 1 2 3 4; do dumpui && grep -q 'متابعة المشاهدة' /tmp/uix.xml && break; adb shell input keyevent KEYCODE_BACK; sleep 2; done
adb shell am force-stop com.salimtv.app; sleep 2
adb shell am start -n com.salimtv.app/.MainActivity; sleep 14
for i in 1 2 3 4 5 6; do dumpui && grep -q 'متابعة المشاهدة' /tmp/uix.xml && break; sleep 3; done
curl -s "http://127.0.0.1:8080/__updatemode?v=2.24"; echo
tap_text "تحديث" && sleep 5
shot tv18-update-none
dumpui && grep -q 'التطبيق محدث' /tmp/uix.xml && echo "STATE-update-none: visible" || echo "STATE-update-none: hidden"
tap_text "تمام"; sleep 1.5
curl -s "http://127.0.0.1:8080/__updatemode?v=9.99"; echo
tap_text "تحديث" && sleep 5
shot tv19-update-available
dumpui && grep -q 'فيه تحديث جديد' /tmp/uix.xml && echo "STATE-update-available: visible" || echo "STATE-update-available: hidden"
tap_text "تحميل" && sleep 3
shot tv20-update-perm-or-progress
dumpui && grep -q 'محتاج إذن' /tmp/uix.xml && echo "STATE-update-needperm: visible" || echo "STATE-update-needperm: hidden"
adb shell appops set com.salimtv.app REQUEST_INSTALL_PACKAGES allow || true
tap_text "إلغاء"; sleep 1.5
tap_text "تحديث" && sleep 4
tap_text "تحميل" && sleep 4
shot tv21-update-downloading
sleep 6
shot tv22-update-after-download
adb shell input keyevent KEYCODE_BACK; sleep 1
adb shell input keyevent KEYCODE_BACK; sleep 1
# reset the mock update state so a relaunch in ensure_home doesn't pop the update dialog
curl -s "http://127.0.0.1:8080/__updatemode?v=2.24"; echo
# --- smart advisor ---
tap_text "المستشار الذكي" && sleep 3
shot tv23-assistant-open
dumpui && grep -q 'اسأل' /tmp/uix.xml && echo "STATE-assistant-open: visible" || echo "STATE-assistant-open: hidden"
tap_text "اكتب سؤالك…"; sleep 1; adb shell input text "action movie"; sleep 1; adb shell input keyevent KEYCODE_BACK; sleep 1
tap_text "اسأل" && sleep 8
shot tv24-assistant-results
dumpui && grep -q 'أفلام أكشن' /tmp/uix.xml && echo "STATE-assistant-reply: visible" || echo "STATE-assistant-reply: hidden"
dumpui && grep -q 'فيلم عربي' /tmp/uix.xml && echo "STATE-assistant-cards: visible" || echo "STATE-assistant-cards: hidden"
tap_text "فيلم عربي طويل" && sleep 6
shot tv25-assistant-opened
ensure_home
# --- fuzzy/keyword matching: misspelled Arabic ---
tap_text "المستشار الذكي" && sleep 3
tap_text "اكتب سؤالك…"; sleep 1; adb shell input text "typo arabic"; sleep 1; adb shell input keyevent KEYCODE_BACK; sleep 1
tap_text "اسأل" && sleep 8
shot tv26-assistant-fuzzy-ar
dumpui && grep -q 'البحث التقريبي' /tmp/uix.xml && echo "STATE-fuzzy-ar-reply: visible" || echo "STATE-fuzzy-ar-reply: hidden"
dumpui && grep -q 'فيلم عربي' /tmp/uix.xml && echo "STATE-fuzzy-ar-cards: visible" || echo "STATE-fuzzy-ar-cards: hidden"
ensure_home
# --- fuzzy/keyword matching: misspelled English ---
tap_text "المستشار الذكي" && sleep 3
tap_text "اكتب سؤالك…"; sleep 1; adb shell input text "english typo"; sleep 1; adb shell input keyevent KEYCODE_BACK; sleep 1
tap_text "اسأل" && sleep 8
shot tv27-assistant-fuzzy-en
dumpui && grep -q 'Some Very Long English' /tmp/uix.xml && echo "STATE-fuzzy-en-cards: visible" || echo "STATE-fuzzy-en-cards: hidden"
adb shell input keyevent KEYCODE_BACK; sleep 2
adb logcat -d -t 3000 > shots-out/logcat.txt || true
grep -E "FATAL EXCEPTION" shots-out/logcat.txt | head -5 || true
