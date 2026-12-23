#!/usr/bin/env python3
"""Thử chính APK đã thu gọn và ký, bằng thao tác thật trên màn hình: cài, dùng, cài đè, sao lưu, gỡ, cài lại, khôi phục, quay lại, khóa.
Dùng: thu-ban-ky.py ban1.apk ban2.apk   (cùng khóa, ban2 có versionCode lớn hơn)"""
import re, sys, time
from may import *
a1, a2 = sys.argv[1:3]

chuan_bi()
adb("install", "-r", a1); note("ghi_nho_truoc_khi_cai_de")
# Ảnh thật có chữ: thử thư viện đọc chữ trong bản thu gọn
adb("push", "/tmp/chu.png", "/sdcard/Download/chu.png"); sh("content call --method scan_volume --uri content://media --arg external_primary"); time.sleep(2)
home(); tap("Thêm tệp"); tap("PDF, âm thanh, tệp khác"); tai_xuong("chu.png"); wait("Bỏ tệp chu.png"); tap("Lưu"); time.sleep(3)
home(); wait("Nhớ Nhanh"); tap("Tìm kiếm"); time.sleep(8); typ(0, "778899"); wait("Chữ trong ảnh", False); say("đọc chữ trong ảnh, tìm ra (bản thu gọn)")
adb("install", "-r", a2); home(); wait("ghi_nho_truoc_khi_cai_de"); say("cài đè giữa hai APK đã ký, dữ liệu còn nguyên")

backup_screen(); tap("Sao lưu có mật khẩu"); wait("Đặt mật khẩu sao lưu"); typ(0, "matkhau2027"); typ(1, "matkhau2027"); tap("Tiếp tục")
time.sleep(3); shot("1-chon-noi-luu"); (tap("SAVE", sec=8) if find("SAVE") else tap("Save")); wait("Đã sao lưu đủ và kiểm lại", sec=90); shot("2-da-sao-luu"); say("sao lưu có mật khẩu qua trình chọn tệp của Android"); tap("Đóng")

adb("uninstall", P); adb("install", a2); note("chi_co_sau_khi_cai_lai")
backup_screen(); pick(); typ(0, "saibet123"); tap("Tiếp tục"); wait("Sai mật khẩu", False, 60); tap("Đóng"); say("sai mật khẩu bị từ chối")
pick(); typ(0, "matkhau2027"); tap("Tiếp tục"); wait("Bản đầy đủ", False, 90); shot("3-xem-truoc"); tap("Không"); wait("Sao lưu có mật khẩu"); home(); wait("chi_co_sau_khi_cai_lai"); say("bấm Không thì không đổi gì")
backup_screen(); pick(); typ(0, "matkhau2027"); tap("Tiếp tục"); wait("Bản đầy đủ", False, 90); tap("Thay dữ liệu"); wait("Đã kiểm lại từng tệp", False, 60); shot("4-sau-khoi-phuc"); tap("Đóng")
home(); wait("ghi_nho_truoc_khi_cai_de"); assert not find("chi_co_sau_khi_cai_lai"); tap("Tìm kiếm"); typ(0, "778899"); wait("Chữ trong ảnh", False); say("gỡ app, cài lại, khôi phục: đủ ghi nhớ, ảnh và chữ đã đọc")
backup_screen(); time.sleep(1)
c = [c for t, d, k, c, _ in nodes() if t == "Quay lại"]; sh(f"input tap {c[-1][0]} {c[-1][1]}"); time.sleep(1); wait("Quay lại dữ liệu", False); c = [c for t, d, k, c, _ in nodes() if t == "Quay lại"]; sh(f"input tap {c[-1][0]} {c[-1][1]}")
wait("Đã quay lại sổ trước", False, 60); tap("Đóng"); home(); wait("chi_co_sau_khi_cai_lai"); say("quay lại sổ trước khi khôi phục")

# Khóa bằng mã PIN thật của hệ thống
sh("locksettings set-pin 2580"); home(); tap("Cài đặt"); scroll_to("Khóa app"); c = [c for t, d, k, c, ck in nodes() if k.endswith("Switch") or ck == "false" and "Khóa app" in (t + d)]
y = scroll_to("Khóa app"); w = int(re.search(r"(\d+)x", sh("wm size"))[1]); sh(f"input tap {w-90} {y[1]+60}"); time.sleep(2)
def pin(): sh("input text 2580"); sh("input keyevent 66"); time.sleep(2)
pin(); wait("Khóa ngay"); tap("Khóa ngay"); shot("5-da-bat-khoa") ; say("bật khóa app bằng mã PIN của máy")
home(); time.sleep(2); assert not find("chi_co_sau_khi_cai_lai"), "lộ nội dung khi khóa"
for _ in range(4):  # Back đầu tiên có thể chỉ đóng bàn phím số
    if find("Nhớ Nhanh đang khóa"): break
    sh("input keyevent 4"); time.sleep(1.5)
wait("Nhớ Nhanh đang khóa"); assert not find("chi_co_sau_khi_cai_lai"); say("hủy xác thực vẫn khóa")
tap("Mở khóa"); time.sleep(1.5); pin(); wait("chi_co_sau_khi_cai_lai"); say("đúng PIN thì mở")
sh("locksettings clear --old 2580"); home(); wait("Mở cài đặt bảo mật"); assert not find("chi_co_sau_khi_cai_lai"); say("máy mất khóa màn hình: app không tự mở")
# Tệp sao lưu do chính bản 0.3.0 tạo phải khôi phục được vào bản này
if len(sys.argv) > 3:
    sh("rm -f /sdcard/Download/NhoNhanh-*"); adb("uninstall", P); adb("install", sys.argv[3]); note("ghi_nho_tu_ban_030")
    home(); tap("Thêm tệp"); tap("PDF, âm thanh, tệp khác"); tai_xuong("chu.png"); wait("Bỏ tệp chu.png"); tap("Lưu"); time.sleep(3)
    home(); tap("Tìm kiếm"); time.sleep(8); typ(0, "778899"); wait("Chữ trong ảnh", False)
    backup_screen(); tap("Sao lưu có mật khẩu"); wait("Mật khẩu"); typ(0, "matkhau2027"); typ(1, "matkhau2027"); tap("Tiếp tục"); time.sleep(3)
    (tap("SAVE", sec=8) if find("SAVE") else tap("Save")); wait("Đã sao lưu và kiểm lại", sec=90)
    adb("uninstall", P); adb("install", a2); backup_screen(); pick(); typ(0, "matkhau2027"); tap("Tiếp tục"); wait("Bản đầy đủ", False, 90); tap("Thay dữ liệu"); wait("Đã kiểm lại từng tệp", False, 60); tap("Đóng")
    home(); wait("ghi_nho_tu_ban_030"); tap("Tìm kiếm"); typ(0, "778899"); wait("Chữ trong ảnh", False); say("khôi phục tệp sao lưu của 0.3.0: đủ ghi nhớ, ảnh và chữ đã đọc")

khong_dung(); say("app không dừng hay treo lần nào trong cả chuỗi")
print("BAN KY: TAT CA DAT")
