#!/bin/bash
P=vn.tomtom.nhonhanh.thu; RUN=$P.test/androidx.test.runner.AndroidJUnitRunner
adb shell settings put global hide_error_dialogs 1; adb shell settings put global window_animation_scale 0; adb shell mkdir -p /sdcard/nnshot; adb logcat -G 8M
gradle installDebug installDebugAndroidTest --no-daemon -q || exit 1
for k in $(seq 1 4); do timeout 600 adb shell am instrument -w -e dai 5000 -e class vn.tomtom.nhonhanh.HuyGiuaChungTest $RUN > k.txt; if grep -q "^OK (" k.txt; then echo "TH $k huy: dat"; else echo "TH $k huy: HONG"; grep -v "^$" k.txt | cut -c1-900 | head -24 | sed 's/^/TH    /'; fi; done
for k in $(seq 1 40); do timeout 200 adb shell am instrument -w -e class vn.tomtom.nhonhanh.TienIchTest#goiYKhiSoanChamMoiNhan,vn.tomtom.nhonhanh.CaBienTest#luuHongGiuNoiDungVaThuLaiDuoc $RUN > k.txt; if ! grep -q "^OK (" k.txt; then echo "TH $k ui HONG"; grep -v "^$" k.txt | cut -c1-260 | head -40 | sed 's/^/TH    /'; fi; done; echo "TH ui xong"
adb logcat -d -s NNDO | grep "HUY GIUA" | sed 's/.*NNDO/TH/'
exit 0
