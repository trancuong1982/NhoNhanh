#!/bin/bash
P=vn.tomtom.nhonhanh.thu; RUN=$P.test/androidx.test.runner.AndroidJUnitRunner
adb shell settings put global hide_error_dialogs 1; adb shell settings put global window_animation_scale 0; adb shell mkdir -p /sdcard/nnshot
gradle installDebug installDebugAndroidTest --no-daemon -q || exit 1
D=0; for k in $(seq 1 60); do timeout 200 adb shell am instrument -w -e class vn.tomtom.nhonhanh.TienIchTest#moLaiDungTrangPdfVaDaXemGanDay $RUN > k.txt; if grep -q "OK (1 test)" k.txt; then D=$((D+1)); else echo "TH $k HONG"; grep -m2 -E "Error|Exception" k.txt | cut -c1-600 | sed 's/^/TH /'; fi; done; echo "TH dat $D/60"
exit 0
