#!/bin/bash
P=vn.tomtom.nhonhanh.thu; RUN=$P.test/androidx.test.runner.AndroidJUnitRunner; T=vn.tomtom.nhonhanh.CaBienTest
adb shell settings put global hide_error_dialogs 1
gradle installDebug installDebugAndroidTest --no-daemon -q || exit 1
adb shell am instrument -w -e class vn.tomtom.nhonhanh.ManHinhTest#bamLuuLucBanPhimDangAnHien $RUN | cut -c1-300
adb logcat -d -s NNDO | grep "CHAM THAT" | sed 's/.*CHAM THAT/TH/'
exit 0
