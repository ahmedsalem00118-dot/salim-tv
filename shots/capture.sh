#!/usr/bin/env bash
# Capture real Salim TV 2.13 screens in the emulator against the local mock.
set -u
mkdir -p shots-out
adb wait-for-device
adb shell settings put global window_animation_scale 0
adb shell settings put global transition_animation_scale 0
adb shell settings put global animator_duration_scale 0

adb install -r app.apk

cat > /tmp/prefs.xml <<'XML'
<?xml version='1.0' encoding='utf-8' standalone='yes' ?>
<map>
    <string name="server">http://10.0.2.2:8080</string>
    <string name="user">demo</string>
    <string name="pass">demo</string>
</map>
XML
adb push /tmp/prefs.xml /data/local/tmp/prefs.xml
adb shell 'run-as com.salimtv.app mkdir -p /data/data/com.salimtv.app/shared_prefs'
adb shell 'run-as com.salimtv.app sh -c "cat /data/local/tmp/prefs.xml > /data/data/com.salimtv.app/shared_prefs/salimtv.xml"'
adb shell 'run-as com.salimtv.app cat /data/data/com.salimtv.app/shared_prefs/salimtv.xml' || echo "PREFS_SEED_FAILED"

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

adb shell am start -n com.salimtv.app/.MainActivity
sleep 25
shot 01-home

tap_text "مباشر" && sleep 10 && shot 02-live

# D-pad demo: move down the sidebar (focus ring + one-line names), then OK
adb shell input keyevent KEYCODE_DPAD_DOWN
sleep 1
adb shell input keyevent KEYCODE_DPAD_DOWN
sleep 3
shot 03-live-sidebar-focus
adb shell input keyevent KEYCODE_DPAD_CENTER
sleep 4
shot 04-live-ok-jumps-to-grid

tap_text "أفلام" && sleep 10 && shot 05-movies
tap_text "مسلسلات" && sleep 10 && shot 06-series
tap_text "راديو" && sleep 6 && shot 07-radio
tap_text "الإعدادات" && sleep 6 && shot 08-settings

ls -la shots-out/
