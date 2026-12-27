#!/usr/bin/env python3
"""Cùng một bộ dữ liệu giả như hai mẫu Indigo Clean và Graphite Pro, chụp lần lượt trên hai APK để so trước/sau.   chup-mau.py cu.apk moi.apk"""
import sys, time
from PIL import Image, ImageDraw, ImageFont
from may import *
def t(*s):
    i = Image.new("RGB", (900, 1200), "white"); d = ImageDraw.Draw(i)
    for k, x in enumerate(s): d.text((60, 120 + 160 * k), x, fill="black", font=ImageFont.load_default(76 if k == 0 else 60))
    return i
def pdf(ten, *trang): trang[0].save("/tmp/mau.pdf", save_all=True, append_images=trang[1:]); adb("push", "/tmp/mau.pdf", f"/sdcard/Download/{ten}")
chuan_bi()   # máy ảo phải mở xong bộ nhớ dùng chung thì mới chép tệp vào được
TEP = ("Hóa đơn máy lọc nước.pdf", "Phiếu mua hàng.pdf", "Báo giá mâm Pajero.pdf", "Nội dung cuộc họp.wav", "Tem bảo hành.png")
pdf(TEP[0], t("HOA DON", "May loc nuoc"), t("Chi tiet", "Serial: QX778899"), t("Cam on"))
pdf(TEP[1], t("PHIEU MUA HANG"), t("Chi tiet", "Serial: QX7788994")); pdf(TEP[2], t("BAO GIA", "Mam Pajero 18 inch"))
adb("push", "/tmp/ghi_am.wav", f"/sdcard/Download/{TEP[3]}"); t("TEM BAO HANH", "Tu lanh").save("/tmp/tem.png"); adb("push", "/tmp/tem.png", f"/sdcard/Download/{TEP[4]}")
sh("content call --method scan_volume --uri content://media --arg external_primary"); sh("settings put system accelerometer_rotation 0")
def che(d, toi, f=1.0): sh(f"wm density {d}"); sh(f"settings put system font_scale {f}"); sh(f"cmd uimode night {'yes' if toi else 'no'}"); time.sleep(3)
def tim(s): home(); tap("Tìm kiếm"); time.sleep(1); typ(0, s); time.sleep(2)
def bo(ban, apk, them):
    adb("uninstall", P, ok=False); adb("install", apk); sh(f"pm grant {P} android.permission.POST_NOTIFICATIONS"); che(420, 0)
    for x in TEP: home(); them_tep(); tai_xuong(x); wait(f"Bỏ tệp {x}"); time.sleep(1); tap("Lưu"); time.sleep(3)
    for s in ("Ý tưởng chuyến đi Đà Lạt cuối tháng", "Gọi thợ sửa máy lạnh 0903 123 456"): note(s)
    d = time.time()
    while True:
        tim("QX778899"); l = texts()
        if any("khớp đủ" in x for x in l) and "Chỉ trùng một phần số, mã" in l: break
        if time.time() - d > 240: shot("loi"); raise SystemExit(f"LOI: chưa đọc xong PDF: {l}")
        time.sleep(5)
    sh("input keyevent 4"); time.sleep(1); tap(TEP[0]); time.sleep(3); home(); soan(); typ(0, "Hoi_gia_vo_xe"); time.sleep(2); home()   # để lại một bản nháp cho mục Cần xử lý
    def man(duoi, het):
        n = lambda k: f"mau-{ban}-{duoi}-{k}"
        home(); time.sleep(1); shot(n("1-tong-quan"))
        if het: sh("input swipe 500 1700 500 500 400"); time.sleep(1); shot(n("2-tong-quan-duoi"))
        tim("QX778899"); shot(n("3-dang-go")); sh("input keyevent 4"); time.sleep(1.5); shot(n("4-ket-qua"))
        if not het: return
        tap("Bộ lọc"); wait("Xem kết quả"); shot(n("5-bo-loc")); home(); tap("Tìm kiếm"); time.sleep(1); sh("input keyevent 4"); time.sleep(1); shot(n("6-chua-go"))
        home(); tap("Thư viện"); time.sleep(1.5); shot(n("7-thu-vien")); tap(TEP[0]); wait("Chia sẻ"); time.sleep(1); shot(n("8-chi-tiet"))
        home(); cai_dat(); time.sleep(1); shot(n("9-cai-dat")); home(); soan(); shot(n("a-soan"))
        home(); soan(); typ(0, "Nhac_thu"); sh("input keyevent 4"); time.sleep(1); tap("Lưu & nhắc"); time.sleep(2); shot(n("b-luu-nhac"))
    for toi in (0, 1): che(420, toi); man(f"412-{'toi' if toi else 'sang'}", them)
    if them:
        for d, w, f, toi in ((480, 360, 1.0, 0), (480, 360, 1.3, 1), (480, 360, 2.0, 0), (400, 432, 1.0, 1)): che(d, toi, f); man(f"{w}-{int(f * 100)}", f == 2.0 or f == 1.0 and w == 360)
    che(420, 0); khong_dung()
bo("cu", sys.argv[1], False); bo("moi", sys.argv[2], True)
sh("wm density reset"); print("CHUP MAU: XONG")
