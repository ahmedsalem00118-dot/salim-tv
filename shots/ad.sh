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

dump() {
  adb shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1
  adb pull /sdcard/ui.xml /tmp/ui.xml >/dev/null 2>&1
}

tap_text() {
  local want="$1" tries=0 coords=""
  while [ $tries -lt 4 ]; do
    dump
    coords=$(python3 shots/tap.py /tmp/ui.xml "$want") && break
    tries=$((tries + 1)); sleep 2
  done
  if [ -z "$coords" ]; then echo "TAP_MISS: $want"; return 1; fi
  adb shell input tap $coords
}

# Cold start lands on home (saved account auto-logs in; state is on disk).
ensure_app() {
  adb shell am force-stop com.salimtv.app
  sleep 2
  adb shell am start -n com.salimtv.app/.MainActivity >/dev/null
  sleep 14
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
tap_text "دخول" && sleep 30

# 1) home cards (weather pill, prayer card, radio card, tiles)
shot ad-01-home

# Arabic-capable IME for the search shot (no on-screen keyboard UI)
curl -sL -w "adbkb http %{http_code}\n" -o /tmp/adbkb.apk "https://github.com/senzhk/ADBKeyBoard/raw/master/ADBKeyboard.apk" || true
KB=0
if [ "$(stat -c%s /tmp/adbkb.apk 2>/dev/null || echo 0)" -gt 5000 ]; then
  KBOUT=$(adb install -r --bypass-low-target-sdk-block /tmp/adbkb.apk 2>&1)
  echo "adbkb install: $KBOUT"
  if echo "$KBOUT" | grep -q Success; then
    KBIME=$(adb shell ime set com.android.adbkeyboard/.AdbIME 2>&1) && KB=1 || { echo "ime set failed: $KBIME"; adb shell ime list -s; }
  fi
fi
echo "ADBKEYBOARD=$KB"

# --- favorites prep: three distinct movies, re-picked fresh each round
declare -A DONE
DONE_COUNT=0
FIRST=""
for i in 1 2 3 4; do
  [ "$DONE_COUNT" -ge 3 ] && break
  ensure_app
  tap_text "أفلام" && sleep 16
  dump
  CAT=$(python3 shots/pick.py /tmp/ui.xml "أفلام عربية" 1 | head -1)
  if [ -n "$CAT" ]; then tap_text "$CAT" && sleep 5; dump; fi
  grep -q "نسخة كاملة" /tmp/ui.xml || { sleep 8; dump; }
  m=""
  while IFS= read -r t; do
    [ -n "${DONE[$t]:-}" ] && continue
    m="$t"; break
  done < <(python3 shots/pick.py /tmp/ui.xml "نسخة كاملة" 6)
  if [ -z "$m" ]; then echo "NO_MORE_MOVIES round $i"; cp /tmp/ui.xml "shots-out/debug-dump-round$i.xml"; continue; fi
  echo "fav pick: $m"
  if tap_text "$m"; then
    sleep 3
    if tap_text "أضف للمفضلة"; then
      DONE[$m]=1
      DONE_COUNT=$((DONE_COUNT + 1))
      [ -z "$FIRST" ] && FIRST="$m"
    fi
    sleep 1
  fi
done

# --- continue watching: play the first favorite for 20s, then leave
if [ -n "$FIRST" ]; then
  ensure_app
  tap_text "أفلام" && sleep 16
  if tap_text "$FIRST"; then
    sleep 3
    tap_text "تشغيل" && sleep 20
    adb shell input keyevent KEYCODE_BACK; sleep 3
  fi
fi

# 3) favorites + continue watching: movies section, favorites grid selected
ensure_app
tap_text "أفلام" && sleep 10
tap_text "المفضلة" && sleep 4
shot ad-03-favorites-continue

# 2) categories with the section search focused (typed Arabic if the IME worked)
ensure_app
tap_text "مباشر" && sleep 10
if [ "$KB" = 1 ]; then
  tap_text "بحث في الأقسام" && sleep 1
  adb shell am broadcast -a ADB_INPUT_TEXT --es msg 'أطفال'
  sleep 2
else
  tap_text "بحث في الأقسام" && sleep 1
  adb shell input keyevent KEYCODE_BACK
  sleep 1
fi
shot ad-02-categories-search

# 4) player with next/prev: series episode 2 of 3
ensure_app
tap_text "مسلسلات" && sleep 12
dump
SER=$(python3 shots/pick.py /tmp/ui.xml "مسلسل عربي رقم" 1 | head -1)
echo "series: $SER"
if [ -n "$SER" ]; then
  if tap_text "$SER"; then
    sleep 6
    tap_text "الحلقة الثانية" && sleep 18
    adb shell input keyevent KEYCODE_DPAD_UP
    sleep 1
    shot ad-04-player
  fi
else
  echo "NO_SERIES_FOUND"
fi

# 7) radio station list
ensure_app
tap_text "راديو" && sleep 6
shot ad-07-radio

# 5) PIN lock dialog (not completed — just the entry screen)
ensure_app
tap_text "الإعدادات" && sleep 5
if ! tap_text "إنشاء رقم سري"; then
  adb shell input swipe 360 1300 360 500; sleep 2
  tap_text "إنشاء رقم سري" || true
fi
sleep 2
adb shell input keyevent KEYCODE_BACK
sleep 2
shot ad-05-pin-lock
tap_text "إلغاء" || true

# 1b) home again, later in the run: the weather pill has had time to load
ensure_app
sleep 4
shot ad-01-home-late

adb logcat -d -t 2000 > shots-out/logcat.txt || true
grep -E "FATAL EXCEPTION|ANR in com.salimtv|OutOfMemory" shots-out/logcat.txt | head -10 || true
ls -la shots-out/
