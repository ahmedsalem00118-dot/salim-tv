launch() { adb shell am force-stop com.salimtv.app; adb shell am start -n com.salimtv.app/.MainActivity; sleep 15; }
adb shell am start -n com.salimtv.app/.MainActivity
sleep 15
field "رابط السيرفر" "http://10.0.2.2:8080"
field "اسم المستخدم" "demo"
field "كلمة المرور" "demo"
tap_text "دخول" && sleep 20
shot h01-home-trial-20
curl -s "http://127.0.0.1:8787/__mode?m=trial3"; echo
launch
shot h02-home-trial-3
curl -s "http://127.0.0.1:8787/__mode?m=trial20"; echo
launch
tap_text "الإعدادات" && sleep 3
tap_text "إدخال كود تفعيل" && sleep 3
tap_text "XXXX-XXXX-XXXX" && sleep 1 && adb shell input text "TEST-CODE-0001" && sleep 1 && adb shell input keyevent KEYCODE_BACK && sleep 1
tap_text "تفعيل" && sleep 5
launch
shot h03-home-activated
adb logcat -d -t 3000 > shots-out/logcat.txt || true
grep -E "FATAL EXCEPTION" shots-out/logcat.txt | head -5 || true
