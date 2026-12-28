#!/usr/bin/env python3
"""Bấm Thêm tệp khi trình chọn tệp của máy lên chậm: giữ đứng tiến trình của nó để dựng đúng cảnh "lần đầu đứng im, lần sau được".
  thu-them-tep.py cu.apk moi.apk"""
import sys, time
from may import *
chuan_bi(); adb("root"); time.sleep(3); adb("wait-for-device"); adb("push", "/tmp/chu.png", "/sdcard/Download/chu.png"); sh("content call --method scan_volume --uri content://media --arg external_primary")
CHON = next(x for x in ("com.google.android.documentsui", "com.android.documentsui") if f"package:{x}" in sh("pm list packages").split())
def thu(ten, apk, de):
    adb("install", "-r", apk) if de else (adb("uninstall", P, ok=False), adb("install", apk)); sh(f"pm grant {P} android.permission.POST_NOTIFICATIONS", ok=False)
    home(); them_tep(); time.sleep(3); sh("input keyevent 4"); time.sleep(1.5)      # đánh thức trình chọn một lần để có tiến trình
    p = sh(f"pidof {CHON}").split(); assert p, "không thấy tiến trình trình chọn"
    c = find("Thêm tệp") or wait("Thêm tệp"); sh(f"kill -STOP {' '.join(p)}")
    try:
        t = time.time(); sh(f"input tap {c[0]} {c[1]}"); time.sleep(1); shot(f"tep-{ten}-1-vua-bam"); time.sleep(4.2); shot(f"tep-{ten}-2-sau-5-giay"); print(f"KQ {ten}: giữ trình chọn đứng {time.time() - t:.1f}s", flush=True)
    finally: sh(f"kill -CONT {' '.join(p)}")
    time.sleep(3); shot(f"tep-{ten}-3-trinh-chon-len"); tai_xuong("chu.png"); wait("Bỏ tệp chu.png"); shot(f"tep-{ten}-4-da-them"); say(f"{ten}: trình chọn lên lại, tệp vào ghi nhớ"); tap("Lưu"); time.sleep(2)
    # Mở nguội thật: tắt hẳn trình chọn rồi bấm.
    sh(f"am force-stop {CHON}"); home(); soan(); time.sleep(1); t = time.time(); tap("Thêm tệp"); time.sleep(.5); shot(f"tep-{ten}-5-mo-nguoi"); time.sleep(3); tai_xuong("chu.png"); wait("Bỏ tệp chu.png"); tap("Lưu"); time.sleep(1.5); khong_dung(); say(f"{ten}: mở nguội, tệp vào ghi nhớ")
thu("cu", sys.argv[1], False); thu("moi", sys.argv[2], True); print("THEM TEP: TAT CA DAT")
