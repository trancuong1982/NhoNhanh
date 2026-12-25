#!/usr/bin/env python3
"""Nút Kiểm tra bản mới trên APK thật, hỏi GitHub thật.   thu-cap-nhat.py app.apk [số bản mới phải thấy]"""
import sys, time
from may import *
moi = sys.argv[2] if len(sys.argv) > 2 else None
chuan_bi(); adb("uninstall", P, ok=False); adb("install", sys.argv[1]); note("ghi_nho_de_do")
def vao():
    # Từ 0.5.0 mục Cập nhật nằm dưới: cuộn tới nơi, rồi cuộn thêm một chút cho cả thẻ kết quả vào màn hình.
    home(); tap("Cài đặt"); wait("Ghi nhớ"); scroll_to("Kiểm tra bản mới"); sh("input swipe 500 1300 500 900 400"); time.sleep(1); wait("Kiểm tra bản mới")
sh("svc wifi disable; svc data disable"); time.sleep(4); vao(); shot("cn-1-cai-dat"); tap("Kiểm tra bản mới"); wait("Không kết nối được", False, 60); shot("cn-2-mat-mang"); say("mất mạng: báo rõ, không treo")
sh("svc wifi enable; svc data enable")
# Máy ảo có mạng lại sau bao lâu là việc của máy ảo. Đo bằng công cụ của hệ thống, không qua app, rồi mới thử app.
for giay in range(0, 180, 5):
    if "1 received" in sh("ping -c 1 -W 3 api.github.com") or "VALIDATED" in "".join(l for l in sh("dumpsys connectivity").splitlines() if "NetworkAgentInfo" in l): break
    time.sleep(5)
print(f"KQ máy ảo có mạng lại sau khoảng {giay} giây", flush=True); time.sleep(3); vao()
for lan in range(4):
    tap("Kiểm tra bản mới"); time.sleep(8); l = texts()
    if any("bản mới nhất" in x or "Có bản mới" in x for x in l): break
    print("KQ lần", lan, [x for x in l if "nối" in x or "GitHub" in x]); time.sleep(10)
shot("cn-3-ket-qua")
if moi:
    wait(f"Có bản mới {moi}"); home(); wait(f"Có bản mới {moi}"); shot("cn-4-tong-quan"); say(f"thấy bản {moi}, Tổng quan hiện nút")
    tap("Tải bản chính"); time.sleep(6); shot("cn-5-mo-trinh-duyet"); print("KQ mở:", [x for x in sh("dumpsys activity activities | grep -E 'ResumedActivity|dat=https' | head -5").splitlines()])
else: wait("Đang dùng bản mới nhất", False); assert not find("Cập nhật") or find("Kiểm tra bản mới"); home(); assert not find("Có bản mới", False); say("đang dùng bản mới nhất: không mời cập nhật")
khong_dung(); adb("uninstall", P); print("CAP NHAT: TAT CA DAT")
