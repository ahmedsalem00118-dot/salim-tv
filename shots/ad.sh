#!/usr/bin/env bash
# Capture 8 clean ad screenshots of Salim TV 2.14 against the local mock
# (invented names only — no credentials, server URLs or real channels).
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

login_field() {
  tap_text "$1" || return 1
  sleep 1
  adb shell input text "$2"
  sleep 1
  adb shell input keyevent KEYCODE_BACK
  sleep 1
}

# 8) logo/splash: the login screen before anything is typed (no credentials)
adb shell am start -n com.salimtv.app/.MainActivity
sleep 14
shot ad-08-logo

login_field "رابط السيرفر" "http://10.0.2.2:8080"
login_field "اسم المستخدم" "demo"
login_field "كلمة المرور" "demo"
tap_text "دخول" && sleep 25

# 1) home cards (weather pill, prayer card, radio card, tiles)
shot ad-01-home

# --- favorites prep: favorite three movies, then play one 40s (continue watching)
tap_text "أفلام" && sleep 14
tap_text "نسخة كاملة" && sleep 3 && tap_text "أضف للمفضلة" && sleep 1 && tap_text "رجوع" && sleep 2
tap_text "Extended Cut" && sleep 3 && tap_text "أضف للمفضلة" && sleep 1 && tap_text "رجوع" && sleep 2
adb shell input swipe 540 1900 540 700; sleep 2
tap_text "نسخة كاملة" && sleep 3 && tap_text "أضف للمفضلة" && sleep 1 && tap_text "رجوع" && sleep 2
adb shell input swipe 540 1900 540 700; sleep 2
tap_text "Extended Cut" && sleep 3 && tap_text "تشغيل" && sleep 40
adb shell input keyevent KEYCODE_BACK; sleep 3
tap_text "رجوع" || true; sleep 2

# 3) favorites + continue watching rows on home
tap_text "الرئيسية" && sleep 5
adb shell input swipe 540 1900 540 700; sleep 2
shot ad-03-favorites-continue

# 2) categories with section search typed in Arabic
tap_text "مباشر" && sleep 10
curl -sL -o /tmp/adbkb.apk "https://github.com/senzhk/ADBKeyBoard/raw/master/ADBKeyboard.apk" || true
if adb install -r /tmp/adbkb.apk 2>/dev/null | grep -q Success; then
  adb shell ime set com.android.adbkeyboard/.AdbIME
  tap_text "بحث في الأقسام" && sleep 1
  adb shell am broadcast -a ADB_INPUT_TEXT --es msg 'أطفال'
  sleep 2
else
  tap_text "بحث في الأقسام" || true
fi
shot ad-02-categories-search

# 4) player with next/prev: series episode 2 of 3
tap_text "مسلسلات" && sleep 12
tap_text "مسلسل عربي رقم 25" && sleep 5
tap_text "الحلقة الثانية" && sleep 20
adb shell input keyevent KEYCODE_DPAD_UP
sleep 1
shot ad-04-player
adb shell input keyevent KEYCODE_BACK; sleep 3
adb shell input keyevent KEYCODE_BACK; sleep 2

# 7) radio station list
tap_text "راديو" && sleep 6
shot ad-07-radio

# 5) PIN lock dialog (not completed — just the entry screen)
tap_text "الإعدادات" && sleep 5
tap_text "إنشاء رقم سري" && sleep 3
shot ad-05-pin-lock
tap_text "إلغاء" || true

adb logcat -d -t 2000 > shots-out/logcat.txt || true
grep -E "FATAL EXCEPTION|ANR in com.salimtv|OutOfMemory" shots-out/logcat.txt | head -10 || true
ls -la shots-out/
