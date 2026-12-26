#!/usr/bin/env python3
"""Người mới: vừa cài app, từ app Tệp của Android chia sẻ ba PDF quét, không tiêu đề, không tag. Serial chỉ ở trang 2 và gần giống nhau.
  thu-pdf.py app.apk"""
import sys, time
from PIL import Image, ImageDraw, ImageFont
from may import *
def t(s): i = Image.new("RGB", (1000, 700), "white"); ImageDraw.Draw(i).text((60, 200), s, fill="black", font=ImageFont.load_default(72)); return i
SE = ("QX778891", "QX778819", "QX7788914")
chuan_bi(); adb("uninstall", P, ok=False)
for n, s in enumerate(SE, 1):
    a = [t("HOA DON BAN HANG"), t(f"Serial {s}"), t("Cam on quy khach")]; a[0].save(f"/tmp/hoa_don_{n}.pdf", save_all=True, append_images=a[1:]); adb("push", f"/tmp/hoa_don_{n}.pdf", f"/sdcard/Download/hoa_don_{n}.pdf")
sh("content call --method scan_volume --uri content://media --arg external_primary"); time.sleep(2); adb("install", sys.argv[1])
def chia_se(ten):
    sh("am force-stop com.google.android.documentsui"); sh("am start -n com.google.android.documentsui/com.android.documentsui.files.FilesActivity"); time.sleep(3)
    if not find(ten):
        tap("Show roots"); time.sleep(1); l = [c for x, d, k, c, _ in nodes() if x == "Downloads"]; sh(f"input tap {l[-1][0]} {l[-1][1]}"); time.sleep(2)
    c = wait(ten); sh(f"input swipe {c[0]} {c[1]} {c[0]} {c[1]} 1000"); time.sleep(1.5); tap("Share"); time.sleep(3); w, h = map(int, re.findall(r"(\d+)x(\d+)", sh("wm size"))[-1])
    for _ in range(4):
        if find("Nhớ Nhanh", False): break
        sh(f"input swipe {w//2} {h*8//10} {w//2} {h*3//10} 300"); time.sleep(1.5)
    shot(f"pdf-chon-app-{ten[8]}"); tap("Nhớ Nhanh", False); wait("Lưu nhanh"); wait(f"Bỏ tệp {ten}"); assert find("1 PDF", False), texts(); shot(f"pdf-nhan-{ten[8]}"); tap("Lưu"); time.sleep(3)
import re
for n in (1, 2, 3): chia_se(f"hoa_don_{n}.pdf")
say("ba PDF vào app chỉ bằng nút Lưu, không điền gì")
def tim(s): home(); tap("Tìm kiếm"); typ(0, s); sh("input keyevent 4"); time.sleep(1.5)
tim(SE[2]); d = time.time()
while not find("hoa_don_3.pdf"):
    if time.time() - d > 180: shot("loi"); raise SystemExit(f"LOI: chưa đọc xong trang 2: {texts()}")
    time.sleep(5); tim(SE[2])
time.sleep(5); tim(SE[0]); l = texts(); shot("pdf-ket-qua"); print("KQ tìm", SE[0], l, flush=True)
assert "hoa_don_1.pdf" in l and "hoa_don_2.pdf" not in l, l; assert "1 kết quả khớp đủ, 1 chỉ trùng một phần" in l and "Chỉ trùng một phần số, mã" in l, l; assert l.index("hoa_don_1.pdf") < l.index("hoa_don_3.pdf"), l
tap("hoa_don_1.pdf"); wait("Trang 2 trên 3"); time.sleep(1); shot("pdf-dung-trang"); say("tìm đúng serial: hóa đơn 1 khớp đủ đứng đầu, hóa đơn 3 có nhãn trùng một phần, hóa đơn 2 không lẫn vào; mở đúng trang 2")
tim(SE[1]); tap("hoa_don_2.pdf"); wait("Trang 2 trên 3"); say("serial gần giống mở đúng tệp của nó, đúng trang 2")
khong_dung(); adb("uninstall", P); print("PDF: TAT CA DAT")
