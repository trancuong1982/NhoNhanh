#!/usr/bin/env python3
"""Đếm thao tác thật trên APK đã ký, tính từ Tổng quan. Chỉ đếm cú chạm; gõ một từ khóa tính là một thao tác.
  thu-thao-tac.py app.apk"""
import sys, time
from may import *
chuan_bi(); sh("mkdir -p /sdcard/nnky /sdcard/Pictures/Screenshots"); adb("uninstall", P, ok=False)
adb("push", "/tmp/chu.png", "/sdcard/Pictures/Screenshots/Screenshot_1.png"); adb("push", "/tmp/ho_so.pdf", "/sdcard/Download/ho_so.pdf")
sh("content call --method scan_volume --uri content://media --arg external_primary"); time.sleep(2); adb("install", sys.argv[1])
dem = 0
def cham(s, dung=True, sec=15):
    global dem; tap(s, dung, sec); dem += 1
def het(viec, toi_da):
    global dem; print(f"KQ {viec}: {dem} thao tác, mục tiêu tối đa {toi_da}", flush=True); assert dem <= toi_da, viec; dem = 0

# Người hay lưu ảnh màn hình đặt nút Chọn ảnh lên Tổng quan (làm một lần, không tính).
home(); tap("Cài đặt"); scroll_to("Đổi nút ghi nhanh"); tap("Đổi nút ghi nhanh"); wait("Nút ghi nhanh"); tap("Ghi âm", False); tap("Chọn ảnh", False); tap("Lưu"); time.sleep(1)
home(); cham("Chọn ảnh"); time.sleep(4); shot("tt-1-chon-anh")
a = [c for t, d, k, c, _ in nodes() if "Photo taken" in d or "photo taken" in d.lower()]
assert a, [(t, d) for t, d, *_ in nodes()]
sh(f"input tap {a[0][0]} {a[0][1]}"); dem += 1; wait("Bỏ tệp", False, 20); cham("Lưu"); wait("Đã lưu"); het("lưu một ảnh màn hình", 3)
time.sleep(12)   # để máy đọc xong chữ trong ảnh; đây không phải thao tác của người dùng
home(); cham("Tìm kiếm"); t0 = time.time(); typ(0, "778899"); dem += 1; wait("Chữ trong ảnh", False, 20); cham("Chữ trong ảnh", False); wait("1 trên 1"); shot("tt-2-mo-dung-anh"); het("tìm chữ trong ảnh và mở đúng ảnh", 3)
sh(f"am force-stop {P}"); home(); wait("Đã xem gần đây"); shot("tt-3-da-xem"); y = wait("Đã xem gần đây")[1]
c = min((c for t, d, k, c, _ in nodes() if c[1] > y + 60 and ("ảnh" in t.lower())), key=lambda c: c[1]); sh(f"input tap {c[0]} {c[1]}"); dem += 1; wait("Chia sẻ"); het("mở lại ghi nhớ đã xem sau khi tắt app", 2)
# Bàn phím thật đang mở thì nút Lưu vẫn nằm trên bàn phím và bấm được ngay.
home(); cham("Ghi chú"); wait("Nội dung, mô tả", False); time.sleep(2); assert "mInputShown=true" in sh("dumpsys input_method"), "bấm Ghi chú mà bàn phím chưa mở"
sh("input text ghi_nhanh_khi_ban_phim_mo"); dem += 1; time.sleep(1); shot("tt-4-ban-phim"); assert "mInputShown=true" in sh("dumpsys input_method"); cham("Lưu"); wait("Đã lưu"); wait("Ghi tiếp"); het("ghi một ghi chú chữ", 3)
khong_dung(); adb("uninstall", P); print("THAO TAC: TAT CA DAT")
