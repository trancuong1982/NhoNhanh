#!/bin/bash
adb shell settings put global window_animation_scale 0; adb shell settings put global hide_error_dialogs 1; adb shell mkdir -p /sdcard/nnshot
adb install app/build/outputs/apk/debug/app-debug.apk; adb install app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
R1=$(adb shell pm list instrumentation | grep nhonhanh.thu.test | sed "s/instrumentation:\([^ ]*\) .*/\1/")
for i in $(seq 1 25); do adb logcat -c; adb shell am instrument -w -e class vn.tomtom.nhonhanh.SuaRc2Test#oMauXemDungNguonAnhVaTrangPdf $R1 > o.txt; if grep -q "^OK" o.txt; then echo "DO $i dat"; else echo "DO $i HONG"; grep -vE "^.at (androidx|android|java|org|dalvik|kotlin)" o.txt | head -30 | sed 's/^/DO   /'; adb logcat -d -s NhoNhanh AndroidRuntime | tail -15; fi; done
exit 0
