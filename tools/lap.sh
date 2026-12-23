#!/bin/bash
P=vn.tomtom.nhonhanh.thu; RUN=$P.test/androidx.test.runner.AndroidJUnitRunner
gradle installDebug installDebugAndroidTest --no-daemon -q || exit 1
adb shell "for i in 1 2; do (timeout 1500 sh -c 'while :; do :; done' &) ; done"
adb shell am instrument -w -e class vn.tomtom.nhonhanh.ManHinhTest#lapGhiAm $RUN | cut -c1-400
adb logcat -d -s NNDO | grep LAPGA | sed 's/.*LAPGA/LAPGA/'
exit 0
