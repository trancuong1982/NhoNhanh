#!/bin/bash
# Dựng bản 0.6.2 (cùng mã app với 0.6.2-rc1) và bản hiện tại bằng một khóa tạm của máy build, rồi so trên cùng máy ảo.
export NN_MA_APP=vn.tomtom.nhonhanh PYTHONUNBUFFERED=1; K=/tmp/tam.p12; [ -f ra/moi.apk ] || exit 1
adb shell settings put global window_animation_scale 0
if [ "$VIEC" = widget ]; then python3 tools/thu-widget.py ra/cu.apk ra/moi.apk; R=$?; adb pull /sdcard/nnky || true; exit $R; fi
python3 tools/do-hieu-nang.py ra/cu.apk ra/moi.apk; R=$?; adb pull /sdcard/nnky || true
for v in cu moi cu moi; do
  adb uninstall vn.tomtom.nhonhanh.thu >/dev/null; adb uninstall vn.tomtom.nhonhanh.thu.test >/dev/null; adb install ra/$v-d.apk >/dev/null; adb install ra/$v-t.apk >/dev/null; adb logcat -c
  R1=$(adb shell pm list instrumentation | grep nhonhanh.thu.test | sed "s/instrumentation:\([^ ]*\) .*/\1/")
  for i in 1 2 3 4; do adb shell am instrument -w -e class vn.tomtom.nhonhanh.TienIchTest#muoiNghinGhiNhoVanNhanh $R1 | grep -E "^OK|FAIL"; done; adb logcat -d -s NNDO:I | grep "10000 ghi" | sed "s/.*10000/DO $v 10000/"; adb logcat -c
  for i in 1 2; do adb shell am instrument -w -e class vn.tomtom.nhonhanh.DoThuVienTest $R1 | grep -E "^OK|FAIL"; done; adb logcat -d -s NNDO:I | grep "mở Thư viện" | sed "s/.*mở Thư viện/DO $v mở Thư viện/"
done
exit $R
