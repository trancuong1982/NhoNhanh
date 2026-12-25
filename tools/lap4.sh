adb install -r app/build/outputs/apk/debug/app-debug.apk; adb install -r app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk; adb logcat -G 8M
for k in 1 2 3; do adb shell am instrument -w -e class vn.tomtom.nhonhanh.ChamLuuTest vn.tomtom.nhonhanh.thu.test/androidx.test.runner.AndroidJUnitRunner > k.txt; echo "TH $k $(grep -E '^OK|^Tests run|crashed' k.txt | head -1)"; grep -E -A2 "^[0-9]+\) " k.txt | cut -c1-300 | sed "s/^/TH    /"; done
adb logcat -d -s NNDO | grep CHAM | sed 's/^/TH /'
