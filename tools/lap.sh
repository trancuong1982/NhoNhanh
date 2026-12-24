#!/bin/bash
P=vn.tomtom.nhonhanh.thu; RUN=$P.test/androidx.test.runner.AndroidJUnitRunner
adb shell settings put global hide_error_dialogs 1; adb shell settings put global window_animation_scale 0; adb shell mkdir -p /sdcard/nnshot
gradle installDebug installDebugAndroidTest --no-daemon -q || exit 1
for k in $(seq 1 8); do for c in CaBienTest TienIchTest GiaoDienTest ManHinhTest LuuGhiAmTest MatKhauTest; do timeout 900 adb shell am instrument -w -e class vn.tomtom.nhonhanh.$c $RUN > k.txt; if grep -q "^OK (" k.txt; then echo "TH $k $c $(grep "^OK (" k.txt)"; else echo "TH $k $c HONG"; grep -E "^[0-9]+\) |AssertionError|Exception" k.txt | cut -c1-420 | head -8 | sed 's/^/TH    /'; fi; done; done
exit 0
