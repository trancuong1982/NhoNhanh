#!/bin/bash
# Dựng bản 0.5.0 và bản hiện tại bằng một khóa tạm của máy build, rồi so trên cùng máy ảo.
export NN_MA_APP=vn.tomtom.nhonhanh PYTHONUNBUFFERED=1; K=/tmp/tam.p12; [ -f ra/moi.apk ] || exit 1
adb shell settings put global window_animation_scale 0
if [ "$VIEC" = widget ]; then python3 tools/thu-widget.py ra/cu.apk ra/moi.apk; R=$?; adb pull /sdcard/nnky || true; exit $R; fi
CHI_DOC=1 python3 tools/do-hieu-nang.py ra/cu.apk ra/moi.apk; R=$?; adb pull /sdcard/nnky || true
exit $R
