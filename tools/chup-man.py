#!/usr/bin/env python3
"""Chụp các màn chính từ chính APK đã ký, dữ liệu giả: 360dp và 432dp, sáng và tối.   chup-man.py app.apk"""
import re, sys, time
from may import *
chuan_bi(); sh("mkdir -p /sdcard/nnky /sdcard/Pictures/Screenshots"); adb("uninstall", P, ok=False); adb("push", "/tmp/chu.png", "/sdcard/Pictures/Screenshots/Screenshot_hoa_don.png")
sh("content call --method scan_volume --uri content://media --arg external_primary"); time.sleep(2); adb("install", sys.argv[1]); sh(f"pm grant {P} android.permission.POST_NOTIFICATIONS")
def kho(): sh(f"am force-stop {P}"); sh(f"monkey -p {P} -c android.intent.category.LAUNCHER 1"); time.sleep(4)
CO = ((480, 360), (400, 432))
def che(d, toi): sh(f"wm density {d}"); sh(f"cmd uimode night {'yes' if toi else 'no'}"); time.sleep(3)
# Vừa cài: hướng dẫn hiện đúng một lần.
kho(); wait("Thử lưu ghi nhớ đầu tiên")
for d, w in CO:
    for t in (0, 1): che(d, t); kho(); wait("Thử lưu ghi nhớ đầu tiên"); shot(f"c0-huong-dan-{w}-{'toi' if t else 'sang'}")
tap("Bỏ qua"); wait("Chưa có ghi nhớ nào"); kho(); assert not find("Thử lưu ghi nhớ đầu tiên"); say("hướng dẫn chỉ hiện một lần")
for s in ("Mua_sua_va_banh_mi", "Goi_tho_sua_may_lanh_0903123456", "https://example.com/cong-thuc-pho-bo", "Bao_hanh_tu_lanh_han_25/12/2030_serial_QW778899"): note(s)
i = re.search(r"_id=(\d+)", sh("content query --uri content://media/external/images/media --projection _id"))[1]
sh(f"am start -a android.intent.action.SEND -t image/png --eu android.intent.extra.STREAM content://media/external/images/media/{i} --grant-read-uri-permission -n {P}/vn.tomtom.nhonhanh.ShareActivity"); wait("Screenshot_hoa_don.png"); shot("chia-se-anh"); tap("Lưu"); time.sleep(12)
def xem(w, t):
    n = lambda k: f"{k}-{w}-{'toi' if t else 'sang'}"
    kho(); wait("Bạn muốn tìm lại điều gì?"); shot(n("c1-tong-quan")); tap("Thư viện"); time.sleep(1.5); shot(n("c2-thu-vien"))
    tap("Tìm kiếm"); time.sleep(1.5); shot(n("c3-tim-kiem")); typ(0, "778899"); wait("Chữ trong ảnh", False); sh("input keyevent 4"); time.sleep(1); shot(n("c4-ket-qua")); tap("Bộ lọc"); wait("Loại nội dung"); shot(n("c5-bo-loc"))
    kho(); tap("Nhắc lại"); wait("Nên xem lại"); shot(n("c6-nhac-lai")); kho(); tap("Cài đặt"); time.sleep(1.5); shot(n("c7-cai-dat"))
    kho(); tap("Thư viện"); time.sleep(1); tap("Ảnh chưa đặt tên"); wait("Chia sẻ"); time.sleep(1); shot(n("c8-chi-tiet-anh"))
    kho(); tap("Ghi chú"); wait("Nội dung, mô tả", False); time.sleep(1.5); shot(n("c9-soan"))
for d, w in CO:
    for t in (0, 1): che(d, t); xem(w, t)
sh("wm density reset"); sh("cmd uimode night no"); khong_dung(); adb("uninstall", P); print("CHUP MAN: XONG")
