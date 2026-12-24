#!/bin/bash
P=vn.tomtom.nhonhanh.thu; RUN=$P.test/androidx.test.runner.AndroidJUnitRunner
adb shell settings put global hide_error_dialogs 1; adb shell settings put global window_animation_scale 0
gradle installDebug installDebugAndroidTest --no-daemon -q || exit 1
adb shell pm grant $P android.permission.POST_NOTIFICATIONS
echo "TH CPU $(grep -m1 "model name" /proc/cpuinfo | cut -d: -f2)"; for k in $(seq 1 12); do T0=$(date +%s); adb shell logcat -b all -c; timeout 400 adb shell am instrument -w -e lap 25 -e class vn.tomtom.nhonhanh.LapTest $RUN > k.txt; if grep -q "OK (1 test)" k.txt; then echo "TH $k dat $(($(date +%s)-T0))s"; else echo "TH $k HONG $(($(date +%s)-T0))s"; grep -m1 AssertionError k.txt | cut -c1-1500 | sed 's/^/TH /'; adb logcat -d -b events,main -v time | grep -E "nhonhanh" | grep -vE "nn-db|TestRunner" | tail -1 | cut -c1-220 | sed 's/^/TH   /'; fi; done
exit 0
