#!/usr/bin/env python3
"""Icon thật trên launcher của máy ảo: bản cũ rồi cài đè bản mới. Tên app giữ nguyên, icon đổi, app mở được từ icon.   thu-icon.py cu.apk moi.apk"""
import sys, time
from may import *
chuan_bi(); adb("uninstall", P, ok=False)
def ngan():
    """Mở ngăn ứng dụng, cuộn tới Nhớ Nhanh."""
    sh("input keyevent 3"); time.sleep(2); sh("input swipe 540 1700 540 400 250"); time.sleep(2.5)
    for _ in range(8):
        c = find("Nhớ Nhanh")
        if c: return c
        sh("input swipe 540 1600 540 900 300"); time.sleep(1)
    shot("loi"); raise SystemExit(f"LOI: ngăn ứng dụng không có Nhớ Nhanh: {texts()}")
adb("install", sys.argv[1]); time.sleep(6); note("ghi_nho_cu"); ngan(); shot("ic-1-ban-cu")
adb("install", "-r", sys.argv[2]); time.sleep(10); c = ngan(); shot("ic-2-ban-moi"); say("cài đè xong tên app giữ nguyên, có trong ngăn ứng dụng")
sh(f"input tap {c[0]} {c[1]}"); time.sleep(3)
if find("Bỏ qua"): tap("Bỏ qua")
wait("ghi_nho_cu"); say("mở bằng icon mới, ghi nhớ cũ còn nguyên")
sh(f"am start -a android.settings.APPLICATION_DETAILS_SETTINGS -d package:{P}"); time.sleep(3); shot("ic-3-thong-tin-app"); khong_dung(); adb("uninstall", P); print("ICON: TAT CA DAT")
