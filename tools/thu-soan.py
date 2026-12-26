#!/usr/bin/env python3
"""Mở màn soạn nhiều lần ngay sau khi máy ảo khởi động: màn phải ở yên, không tự về Tổng quan.   thu-soan.py app.apk"""
import sys, time
from may import *
chuan_bi(); sh("mkdir -p /sdcard/nnky"); adb("install", "-r", sys.argv[1]); note("ghi_nho_truoc_khi_cai_de"); xau = 0
for i in range(40):
    home(); sh("logcat -b events -c")
    if find("Thêm tệp"): print("LA: vua mo da o man soan", i)
    tap("Ghi nhớ"); wait("Nội dung, mô tả", False); time.sleep(1.5 + i % 3)
    if not find("Thêm tệp"):
        xau += 1; print("HONG lần", i, texts()[:12]); print("\n".join(l for l in sh("logcat -d -b events -v time").splitlines() if P in l)[-5000:], flush=True); print(sh("logcat -d -v time -t 200 | grep -E 'InputDispatcher|nhonhanh|InputMethod|KeyEvent|onBack' | tail -40"))
        sh("logcat -b events -c")
print(f"KQ SOAN: 40 lần, tự về Tổng quan {xau}"); khong_dung()
