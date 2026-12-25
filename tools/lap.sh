#!/bin/bash
# Dựng bản 0.4.2 và bản hiện tại bằng một khóa tạm của máy build, rồi so trên cùng máy ảo.
export NN_MA_APP=vn.tomtom.nhonhanh PYTHONUNBUFFERED=1; K=/tmp/tam.p12; [ -f ra/moi.apk ] || exit 1
adb shell settings put global window_animation_scale 0
if [ "$VIEC" = widget ]; then python3 tools/thu-widget.py ra/cu.apk ra/moi.apk; R=$?; adb pull /sdcard/nnky || true; exit $R; fi
if [ "$VIEC" = khoa ]; then python3 tools/thu-khoa.py ra/cu.apk ra/moi.apk; R=$?; adb pull /sdcard/nnky || true; exit $R; fi
python3 tools/do-hieu-nang.py ra/cu.apk ra/moi.apk; R=$?; adb pull /sdcard/nnky || true
R1=vn.tomtom.nhonhanh.thu.test/androidx.test.runner.AndroidJUnitRunner
for v in cu moi cu moi; do
  adb uninstall vn.tomtom.nhonhanh.thu >/dev/null; adb uninstall vn.tomtom.nhonhanh.thu.test >/dev/null; adb install ra/$v-d.apk >/dev/null; adb install ra/$v-t.apk >/dev/null; adb logcat -c
  for i in 1 2 3 4; do adb shell am instrument -w -e class vn.tomtom.nhonhanh.TienIchTest#muoiNghinGhiNhoVanNhanh $R1 | grep -E "^OK|FAIL"; done; adb logcat -d -s NNDO:I | grep "10000 ghi" | sed "s/.*10000/DO $v 10000/"
done
exit $R
