#!/usr/bin/env python3
"""Màn Tìm kiếm đang mở, kéo thông báo xuống bấm Hoàn thành, Hoàn tác: kết quả phải theo kịp. Trên APK đã ký, bấm như người dùng.
  thu-tim.py moi.apk"""
import sys, time
from may import *
chuan_bi(); adb("uninstall", P, ok=False); adb("install", sys.argv[1]); sh(f"pm grant {P} android.permission.POST_NOTIFICATIONS"); adb("root"); time.sleep(4); adb("wait-for-device")
sai = []
def kiem(dung, s):
    """Ghi lại mọi điểm sai rồi mới dừng, để một lần chạy thấy đủ."""
    print("DAT:" if dung else "SAI:", s, "" if dung else texts(), flush=True)
    if not dung: sai.append(s)
def luu(b):
    home(); soan(); typ(0, b); sh("input keyevent 4"); time.sleep(1); tap("Lưu & nhắc"); tap("Sau 1 giờ"); tap("Lưu tạm đến khi hoàn thành"); tap("Lưu & nhắc"); wait("Đã lưu, sẽ nhắc", False); time.sleep(1)
def mo_tim(q=None):
    """Tới màn Tìm kiếm mà không buộc dừng app, để thông báo còn nguyên."""
    sh("cmd statusbar collapse"); sh("input keyevent 3"); time.sleep(1); sh(f"am start -n {P}/vn.tomtom.nhonhanh.MainActivity -a android.intent.action.VIEW -d nhonhanh://lam/home"); time.sleep(2.5); wait("Tổng quan"); tap("Tìm kiếm"); wait("Bộ lọc")
    if q: typ(0, q); time.sleep(1)
def ve(): sh("cmd statusbar collapse"); time.sleep(2.5)
def loc(c): tap("Bộ lọc", False); wait("Xem kết quả"); scroll_to(c); tap(c); tap("Xem kết quả"); time.sleep(1.5)
co = lambda s: any(s in t for t in texts())
def ghi_nho(s):
    """Dòng kết quả, không tính ô tìm."""
    return any(s in t and "EditText" not in k for t, d, k, c, _ in nodes())
home(); note("quynh_dai"); luu("quynh_ao"); toi(62); doi_tb("quynh_ao")
mo_tim("quynh"); wait("2 kết quả"); assert ghi_nho("quynh_ao"); sh("input keyevent 4"); time.sleep(1); shot("tk-1-truoc")
nut("Hoàn thành"); ve(); shot("tk-2-sau-hoan-thanh"); kiem(not ghi_nho("quynh_ao") and co("1 kết quả") and ghi_nho("quynh_dai"), "bấm Hoàn thành trên thông báo: kết quả tìm đổi ngay, ghi nhớ khác còn nguyên")
if ghi_nho("quynh_ao"): tap("quynh_ao"); time.sleep(2); shot("tk-3-mo-ket-qua-cu"); kiem(not co("Xóa vĩnh viễn"), "chạm kết quả cũ không mở ghi nhớ trong Thùng rác"); sh("input keyevent 4"); time.sleep(1.5)
nut("Hoàn tác"); ve(); kiem(ghi_nho("quynh_ao") and co("2 kết quả"), "bấm Hoàn tác trên thông báo: kết quả trở lại ngay")
luu("quynh_mua"); toi(62); doi_tb("quynh_mua"); mo_tim(); loc("Tạm"); kiem(co("2 kết quả") and not ghi_nho("quynh_dai"), "lọc Tạm: đúng hai ghi nhớ tạm")
nut("Hoàn thành"); ve(); shot("tk-4-loc-tam"); kiem(co("1 kết quả") and not ghi_nho("quynh_mua") and ghi_nho("quynh_ao"), "đang lọc Tạm, bấm Hoàn thành: ghi nhớ rời danh sách ngay")
nut("Hoàn tác"); ve(); kiem(co("2 kết quả") and ghi_nho("quynh_mua"), "đang lọc Tạm, bấm Hoàn tác: trở lại ngay")
luu("quynh_thu"); toi(62); doi_tb("quynh_thu"); mo_tim(); loc("Lâu dài"); kiem(co("1 kết quả") and ghi_nho("quynh_dai"), "lọc Lâu dài: chỉ có ghi nhớ lâu dài")
nut("Hoàn thành"); ve(); a = co("1 kết quả") and ghi_nho("quynh_dai"); nut("Hoàn tác"); ve(); shot("tk-5-loc-lau-dai"); kiem(a and co("1 kết quả") and not ghi_nho("quynh_thu"), "đang lọc Lâu dài: hoàn thành và hoàn tác ghi nhớ tạm không làm đổi danh sách")
khong_dung()
if sai: raise SystemExit(f"LOI: {len(sai)} điểm sai: {sai}")
print("TIM KIEM KHI HOAN THANH TU THONG BAO: TAT CA DAT")
