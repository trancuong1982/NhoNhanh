#!/bin/bash
P=vn.tomtom.nhonhanh.thu; RUN=$P.test/androidx.test.runner.AndroidJUnitRunner; adb shell settings put global hide_error_dialogs 1
gradle installDebug installDebugAndroidTest --no-daemon -q || exit 1
adb shell pm grant $P android.permission.POST_NOTIFICATIONS; adb shell mkdir -p /sdcard/nnshot
adb shell "for i in 1 2 3; do (timeout 2400 sh -c 'while :; do :; done' &) ; done"
adb shell am instrument -w -e lap 100 -e class vn.tomtom.nhonhanh.ChamGoiYTest $RUN | cut -c1-300 | head -20
D=0; H=0
for i in $(seq 1 45); do adb shell am instrument -w -e class vn.tomtom.nhonhanh.HoSoMauTest#dienMauGoiYVaNhacTruocHan $RUN > k.txt; if grep -q "OK (1 test)" k.txt; then D=$((D+1)); else H=$((H+1)); echo "HONG lan $i"; cut -c1-300 k.txt | head -6; fi; done
echo "KQ DIEN MAU: dat $D, hong $H"; adb logcat -d -s NNDO | grep "CHAM GOI Y"; exit 0
