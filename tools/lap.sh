#!/bin/bash
P=vn.tomtom.nhonhanh.thu; RUN=$P.test/androidx.test.runner.AndroidJUnitRunner; adb shell settings put global window_animation_scale 0
gradle installDebug installDebugAndroidTest --no-daemon -q || exit 1
adb shell pm grant $P android.permission.POST_NOTIFICATIONS
adb shell "for i in 1 2; do (timeout 1500 sh -c 'while :; do :; done' &) ; done"
adb shell am instrument -w -e lap 120 -e class vn.tomtom.nhonhanh.LapTest $RUN > that.txt; cut -c1-300 that.txt | head -30; grep -q "OK (1 test)" that.txt && echo "KQ APP THAT 120 lan: DAT" || echo "KQ APP THAT: HONG"
D=0; H=0
for i in $(seq 1 90); do adb shell am instrument -w -e class vn.tomtom.nhonhanh.GiaoDienTest#moThongBaoKhiDangGoKhongMatChu $RUN > k.txt; if grep -q "OK (1 test)" k.txt; then D=$((D+1)); else H=$((H+1)); echo "HONG lan $i"; cut -c1-220 k.txt | head -14; fi; done
echo "KQ KHUNG THU: dat $D, hong $H"
exit 0
