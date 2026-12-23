#!/bin/bash
# Chạy trên máy ảo CI: kiểm thử đầy đủ, rồi thử cài đè từ 0.2.0 (tham số: đường dẫn bản cũ, có thể trống)
adb shell settings put global window_animation_scale 0; adb shell mkdir -p /sdcard/nnshot
gradle connectedDebugAndroidTest --no-daemon; R=$?
adb pull /sdcard/nnshot || true
if [ -n "$1" ] && [ $R = 0 ]; then
  P=vn.tomtom.nhonhanh.thu; RUN=$P.test/androidx.test.runner.AndroidJUnitRunner
  adb uninstall $P; adb uninstall $P.test
  adb install $1/app/build/outputs/apk/debug/app-debug.apk && adb install $1/app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
  adb shell am instrument -w -e class vn.tomtom.nhonhanh.ManHinhTest#chiaSeNhieuAnhLuuMotBanGhi $RUN | tee cu.txt; grep -q "OK (1 test)" cu.txt || R=1
  adb install -r app/build/outputs/apk/debug/app-debug.apk && adb install -r app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk || R=1
  adb shell am instrument -w -e caide 1 -e class vn.tomtom.nhonhanh.CaiDeTest $RUN | tee moi.txt; grep -q "OK (1 test)" moi.txt || { echo "CaiDe FAILED"; R=1; }
fi
adb logcat -d -s NNDO
exit $R
