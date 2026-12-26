#!/usr/bin/env python3
"""Ghi nhớ tạm trên APK đã ký, bấm như người dùng: cài đè từ bản trước, lưu tạm, thông báo, hoàn thành, hoàn tác, khởi động lại, đổi giờ.
  thu-tam.py ban_truoc.apk moi.apk"""
import sys, time
from may import *
chuan_bi(); adb("uninstall", P, ok=False); adb("install", sys.argv[1]); sh(f"pm grant {P} android.permission.POST_NOTIFICATIONS")
home(); note("cu_lau_dai"); adb("install", "-r", sys.argv[2]); adb("root"); time.sleep(4); adb("wait-for-device"); uid = sh(f"stat -c %u /data/data/{P}").strip(); DB = f"/data/data/{P}/databases/nhonhanh.db"
def sql(q): o = sh(f"""su {uid} sqlite3 {DB} "{q}" 2>&1""").strip(); assert "rror" not in o and "denied" not in o, o; return o
def tam(b): return sql(f"SELECT temp FROM note WHERE body='{b}' AND state='saved'")
def rac(b): return sql(f"SELECT deletedAt IS NOT NULL FROM note WHERE body='{b}' AND state='saved'") == "1"
def lich(b): return sql(f"SELECT COUNT(*) FROM reminder r JOIN note n ON n.id=r.noteId WHERE n.body='{b}'") == "1"
def tb(s): return [l for l in sh("dumpsys notification --noredact").splitlines() if s in l and "android.t" in l]
def doi_tb(s, sec=600):
    t = time.time()
    while time.time() - t < sec:
        if tb(s): return
        time.sleep(5)
    raise SystemExit(f"LOI: không có thông báo {s}")
def toi(phut): sh("settings put global auto_time 0"); g = int(sh("date +%s")) + phut * 60; sh(f"su 0 date @{g}")
def keo():
    """Mở khay thông báo và mở rộng thông báo của Nhớ Nhanh để thấy các nút."""
    sh("cmd statusbar collapse"); time.sleep(1); sh("cmd statusbar expand-notifications"); time.sleep(2)
def nut(t):
    keo()
    for _ in range(6):
        c = find(t)
        if c: sh(f"input tap {c[0]} {c[1]}"); time.sleep(2); return
        l = [c for x, d, k, c, _ in nodes() if d == "Expand" or x == "Expand"]
        if l: sh(f"input tap {l[0][0]} {l[0][1]}")
        time.sleep(1.5)
    shot("loi"); raise SystemExit(f"LOI: thông báo không có nút {t}: {texts()}")
home(); assert tam("cu_lau_dai") == "0"; say("cài đè từ bản trước: ghi nhớ cũ là lưu lâu dài")
def mo():
    """Đưa app lên mà không buộc dừng: buộc dừng thì Android gỡ hết thông báo của app."""
    sh("cmd statusbar collapse"); sh("input keyevent 3"); time.sleep(1); sh(f"am start -n {P}/vn.tomtom.nhonhanh.MainActivity -a android.intent.action.VIEW -d nhonhanh://lam/home"); time.sleep(2.5); wait("Tổng quan")
def luu(b, che_do, lap=None):
    home(); soan(); typ(0, b); sh("input keyevent 4"); time.sleep(1); tap("Lưu & nhắc"); tap("Sau 1 giờ")
    if che_do: tap("Lưu tạm đến khi hoàn thành")
    if b == "goi_tho": shot("gt-1-chon-che-do")
    if lap: scroll_to(lap); tap(lap)
    tap("Lưu & nhắc"); wait("Đã lưu, sẽ nhắc", False); time.sleep(1)
luu("goi_tho", True); luu("hop_dong", False); assert tam("goi_tho") == "1" and tam("hop_dong") == "0"; say("Lưu & nhắc: mặc định lâu dài, thêm một lần chạm là lưu tạm")
adb("reboot"); time.sleep(5); adb("wait-for-device")
for _ in range(90):
    if sh("getprop sys.boot_completed").strip() == "1": break
    time.sleep(2)
time.sleep(45); sh("input keyevent 82"); sh("svc power stayon true"); sh("settings put global hide_error_dialogs 1"); adb("root"); time.sleep(4); adb("wait-for-device")
toi(62); doi_tb("goi_tho"); doi_tb("hop_dong"); say("khởi động lại máy, đổi giờ tới lúc hẹn: cả hai cùng báo")
keo(); shot("gt-2-thong-bao"); sh("cmd statusbar collapse")
# Mở từ thông báo, xem rồi thoát: chưa phải hoàn thành.
mo(); tap("Nhắc lại"); wait("Đến hạn"); shot("gt-3-nhac-lai"); assert not rac("goi_tho"); tap("goi_tho"); wait("Đã hoàn thành"); shot("gt-4-chi-tiet"); mo(); assert not rac("goi_tho") and lich("goi_tho"); say("mở xem ghi nhớ tạm: vẫn còn nguyên")
nut("Hoàn thành"); time.sleep(2); assert rac("goi_tho") and not lich("goi_tho") and not rac("hop_dong") and lich("hop_dong"), "hoàn thành sai ghi nhớ"; assert not tb("goi_tho"); say("nút Hoàn thành trên thông báo: đúng ghi nhớ vào Thùng rác, ghi nhớ khác không đổi")
nut("Hoàn tác"); time.sleep(2); assert not rac("goi_tho") and lich("goi_tho") and tam("goi_tho") == "1"; sh("cmd statusbar collapse"); say("nút Hoàn tác trên thông báo: trở lại đủ, vẫn là ghi nhớ tạm")
home(); tap("goi_tho"); tap("Đã hoàn thành"); wait("Đã hoàn thành và chuyển vào Thùng rác"); shot("gt-5-da-xong"); tap("Hoàn tác"); time.sleep(2); assert not rac("goi_tho") and lich("goi_tho"); say("một chạm hoàn thành trong app, một chạm hoàn tác")
home(); tap("goi_tho"); tap("Đã hoàn thành"); time.sleep(2); home(); tap("Tìm kiếm"); typ(0, "goi_tho"); time.sleep(3); assert not find("Ghi chú", False) or not find("goi_tho", True, 1), texts(); assert rac("goi_tho"); say("đã hoàn thành: không còn trong kết quả tìm")
# Lặp mỗi ngày: chưa xong thì hôm sau báo lại, giữ và tắt nhắc thì thôi.
luu("uong_thuoc", True, "Mỗi ngày"); toi(62); doi_tb("uong_thuoc"); nut("Đã xem"); time.sleep(2); assert not rac("uong_thuoc") and lich("uong_thuoc"); sh("cmd statusbar collapse"); toi(24 * 60); doi_tb("uong_thuoc"); say("ghi nhớ tạm lặp mỗi ngày: bấm Đã xem thì hôm sau vẫn nhắc")
home(); tap("uong_thuoc"); tap("Giữ ghi nhớ & tắt nhắc"); time.sleep(2); assert tam("uong_thuoc") == "0" and not rac("uong_thuoc") and not lich("uong_thuoc"); assert not tb("uong_thuoc"); toi(24 * 60); time.sleep(60); assert not tb("uong_thuoc"); say("Giữ ghi nhớ & tắt nhắc: thành lâu dài, hôm sau không nhắc nữa")
khong_dung(); print("GHI NHO TAM: TAT CA DAT")
