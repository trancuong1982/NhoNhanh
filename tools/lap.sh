#!/bin/bash
P=vn.tomtom.nhonhanh.thu; RUN=$P.test/androidx.test.runner.AndroidJUnitRunner
adb shell settings put global hide_error_dialogs 1; adb shell settings put global window_animation_scale 0
gradle installDebug installDebugAndroidTest --no-daemon -q || exit 1
adb shell pm grant $P android.permission.POST_NOTIFICATIONS
for k in $(seq 1 12); do adb shell logcat -b all -c; timeout 400 adb shell am instrument -w -e lap 25 -e class vn.tomtom.nhonhanh.LapTest $RUN > k.txt; if grep -q "OK (1 test)" k.txt; then echo "TH $k dat"; else echo "TH $k HONG"; [ -f h$k.png ] || { adb pull /sdcard/Android/data/$P/files/hong.png h$k.png >/dev/null; python3 -c "import base64;d=base64.b64encode(open('h$k.png','rb').read()).decode();[print('B64 $k',d[i:i+4000]) for i in range(0,len(d),4000)]"; }; grep -m1 AssertionError k.txt | cut -c1-1500 | sed 's/^/TH /'; adb logcat -d -b events,main -v time | grep -E "nhonhanh" | grep -vE "nn-db|TestRunner" | tail -2 | cut -c1-220 | sed 's/^/TH   /'; fi; done
exit 0
